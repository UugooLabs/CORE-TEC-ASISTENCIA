package com.example.export

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import com.example.model.InventoryArea
import com.example.model.InventoryCategory
import com.example.model.InventoryCondition
import com.example.model.InventoryControlReason
import com.example.model.InventoryControlType
import com.example.model.InventoryExcelParseResult
import com.example.model.InventoryExcelParsedRow
import com.example.model.InventoryExcelRowIssue
import com.example.model.InventoryItem
import com.example.model.InventoryUnit
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.text.Normalizer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import kotlin.math.round

object InventoryExcelImporter {

  private const val MAX_FILE_BYTES = 16 * 1024 * 1024 // 16 MB safety cap

  private enum class ExcelColumnField(val displayLabel: String) {
    NAME("Descripción"),
    CATEGORY("Categoría"),
    UNIT("Unidad"),
    CONTROL_TYPE("Nivel de Control"),
    LOCATION("Ubicación"),
    BRAND("Marca"),
    CODE("N° Serie / Lote"),
    MFG_DATE("F. Fabricación"),
    EXP_DATE("F. Vencimiento"),
    QUANTITY("Stock Inicial"),
    MIN_STOCK("Stock Mínimo"),
    GROUP_NAME("Grupo"),
    NOTES("Notas"),
  }

  private data class SheetTable(
    val sheetName: String,
    val rows: List<List<String>>,
  )

  private data class HeaderDetectionResult(
    val headerRowIndex: Int,
    val columnMap: Map<ExcelColumnField, Int>,
    val score: Int,
  )

  fun readDisplayFileName(contentResolver: ContentResolver, uri: Uri): String {
    runCatching {
      contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) {
          val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
          if (idx >= 0) {
            val name = cursor.getString(idx).orEmpty().trim()
            if (name.isNotBlank()) return name
          }
        }
      }
    }
    return uri.lastPathSegment?.substringAfterLast('/')?.trim().orEmpty().ifBlank { "Inventario.xlsx" }
  }

  fun parseFromUri(contentResolver: ContentResolver, uri: Uri): Result<InventoryExcelParseResult> = runCatching {
    val fileName = readDisplayFileName(contentResolver, uri)
    val bytes = contentResolver.openInputStream(uri)?.use { stream ->
      val raw = stream.readBytes()
      require(raw.isNotEmpty()) { "El archivo seleccionado está vacío." }
      require(raw.size <= MAX_FILE_BYTES) { "El archivo supera el límite de 16 MB." }
      raw
    } ?: error("No se pudo abrir el archivo seleccionado.")
    parseBytes(bytes, fileName).getOrThrow()
  }

  fun parseBytes(bytes: ByteArray, fileName: String = "Inventario.xlsx"): Result<InventoryExcelParseResult> = runCatching {
    require(bytes.isNotEmpty()) { "El archivo está vacío." }
    val isZipXlsx = bytes.size >= 4 &&
      bytes[0] == 0x50.toByte() &&
      bytes[1] == 0x4B.toByte() &&
      bytes[2] == 0x03.toByte() &&
      bytes[3] == 0x04.toByte()

    val tables = if (isZipXlsx) {
      parseXlsxWorkbook(bytes)
    } else {
      parseCsvText(bytes, fileName)
    }
    require(tables.isNotEmpty()) { "No se encontraron hojas con datos en el archivo." }

    var bestSheet: SheetTable? = null
    var bestDetection: HeaderDetectionResult? = null
    for ((idx, table) in tables.withIndex()) {
      val detection = detectHeaderRow(table.rows) ?: continue
      val sheetBonus = computeSheetNameBonus(table.sheetName, idx)
      val totalScore = detection.score + sheetBonus
      val currentBestScore = bestDetection?.let {
        val prevIdx = tables.indexOf(bestSheet).coerceAtLeast(0)
        it.score + computeSheetNameBonus(bestSheet?.sheetName.orEmpty(), prevIdx)
      } ?: Int.MIN_VALUE
      if (totalScore > currentBestScore) {
        bestSheet = table
        bestDetection = detection
      }
    }

    val selectedSheet = bestSheet
      ?: error("No se detectaron columnas de inventario válidas (Descripción, Categoría, Stock, etc.).")
    val header = bestDetection!!
    val colMap = header.columnMap
    require(ExcelColumnField.NAME in colMap) {
      "Falta la columna obligatoria 'Descripción' o 'Nombre' en la hoja \"${selectedSheet.sheetName}\"."
    }

    val parsedRows = mutableListOf<InventoryExcelParsedRow>()
    val issues = mutableListOf<InventoryExcelRowIssue>()
    val brandsMap = linkedMapOf<String, String>() // lower -> original

    val rows = selectedSheet.rows
    for (r in (header.headerRowIndex + 1) until rows.size) {
      val row = rows[r]
      val excelRowNum = r + 1
      val nonBlankCells = row.count { it.isNotBlank() }
      if (nonBlankCells == 0) continue

      val rawName = cellAt(row, colMap[ExcelColumnField.NAME]).trim()
      val rawCode = cellAt(row, colMap[ExcelColumnField.CODE]).trim()
      val rawBrand = cellAt(row, colMap[ExcelColumnField.BRAND]).trim()
      val rawLocation = cellAt(row, colMap[ExcelColumnField.LOCATION]).trim()
      val rawCat = cellAt(row, colMap[ExcelColumnField.CATEGORY]).trim()
      val rawUnit = cellAt(row, colMap[ExcelColumnField.UNIT]).trim()
      val rawControl = cellAt(row, colMap[ExcelColumnField.CONTROL_TYPE]).trim()
      val rawMfg = cellAt(row, colMap[ExcelColumnField.MFG_DATE]).trim()
      val rawExp = cellAt(row, colMap[ExcelColumnField.EXP_DATE]).trim()
      val rawQty = cellAt(row, colMap[ExcelColumnField.QUANTITY]).trim()
      val rawMinStock = cellAt(row, colMap[ExcelColumnField.MIN_STOCK]).trim()
      val rawGroup = cellAt(row, colMap[ExcelColumnField.GROUP_NAME]).trim()
      val rawNotes = cellAt(row, colMap[ExcelColumnField.NOTES]).trim()

      // Skip summary/total rows without item description
      if (rawName.isBlank()) {
        val hasNumericData = rawQty.isNotBlank() || rawCode.isNotBlank() || rawBrand.isNotBlank()
        if (hasNumericData) {
          issues.add(
            InventoryExcelRowIssue(
              rowNumber = excelRowNum,
              severity = "ERROR",
              itemName = rawCode.ifBlank { "(Sin descripción)" },
              message = "Fila omitida: falta Descripción/Nombre del ítem.",
            )
          )
        }
        continue
      }

      val normNameCheck = normalizeToken(rawName)
      if (normNameCheck == "total" || normNameCheck == "totales" || normNameCheck == "resumen") {
        continue
      }

      val rowWarnings = mutableListOf<String>()
      val cleanName = rawName.replace(Regex("\\s+"), " ").trim().take(80)
      val cleanCode = normalizeSerialOrCode(rawCode).take(40)
      val cleanBrand = rawBrand.replace(Regex("\\s+"), " ").trim().take(60)
      val cleanLocation = rawLocation.replace(Regex("\\s+"), " ").trim().take(60)
      val cleanGroup = rawGroup.replace(Regex("\\s+"), " ").trim().take(80)
      val cleanNotes = rawNotes.replace(Regex("\\s+"), " ").trim().take(200)

      val (resolvedCategory, catWarn) = normalizeCategory(rawCat)
      if (catWarn != null) rowWarnings.add(catWarn)

      val (resolvedUnit, unitWarn) = normalizeUnit(rawUnit)
      if (unitWarn != null) rowWarnings.add(unitWarn)

      val (qtyVal, qtyWarn, qtyFatal) = parseNumericStock(rawQty, fieldLabel = "Stock Inicial")
      if (qtyFatal != null) {
        issues.add(
          InventoryExcelRowIssue(
            rowNumber = excelRowNum,
            severity = "ERROR",
            itemName = cleanName,
            message = qtyFatal,
          )
        )
        continue
      }
      if (qtyWarn != null) rowWarnings.add(qtyWarn)

      val (minStockVal, minWarn, minFatal) = parseNumericStock(rawMinStock, fieldLabel = "Stock Mínimo")
      if (minFatal != null) {
        rowWarnings.add("$minFatal (se usará 0)")
      } else if (minWarn != null) {
        rowWarnings.add(minWarn)
      }
      val safeMinStock = if (minFatal != null) 0.0 else minStockVal

      val (mfgIso, mfgWarn) = parseExcelOrTextDate(rawMfg, "F. Fabricación")
      if (mfgWarn != null) rowWarnings.add(mfgWarn)

      val (expIso, expWarn) = parseExcelOrTextDate(rawExp, "F. Vencimiento")
      if (expWarn != null) rowWarnings.add(expWarn)

      val controlType = resolveControlType(rawControl)
      val controlReason = if (controlType == InventoryControlType.CONTROLADO) {
        when {
          safeMinStock > 0.0 && expIso.isNotBlank() -> InventoryControlReason.BOTH.rawValue
          expIso.isNotBlank() -> InventoryControlReason.BOTH.rawValue
          else -> InventoryControlReason.STOCK.rawValue
        }
      } else {
        ""
      }
      val condition = if (resolvedCategory == InventoryCategory.CONSUMIBLES) {
        ""
      } else {
        InventoryCondition.BUENO.rawValue
      }

      if (cleanBrand.isNotBlank()) {
        val bLower = cleanBrand.lowercase(Locale.ROOT)
        if (bLower !in brandsMap) {
          brandsMap[bLower] = cleanBrand
        }
      }

      rowWarnings.forEach { warnMsg ->
        issues.add(
          InventoryExcelRowIssue(
            rowNumber = excelRowNum,
            severity = "WARN",
            itemName = cleanName,
            message = warnMsg,
          )
        )
      }

      val item = InventoryItem(
        name = cleanName,
        code = cleanCode,
        category = resolvedCategory.name,
        quantity = qtyVal,
        unit = resolvedUnit.code,
        brand = cleanBrand,
        area = InventoryArea.BODEGA.rawValue,
        location = cleanLocation,
        groupName = cleanGroup,
        condition = condition,
        controlType = controlType.rawValue,
        controlReason = controlReason,
        minStock = safeMinStock,
        manufacturingDate = mfgIso,
        expiryDate = expIso,
        expiryAlertDays = 30,
        photoUrl = "",
        notes = cleanNotes,
      )
      parsedRows.add(InventoryExcelParsedRow(rowNumber = excelRowNum, item = item, warnings = rowWarnings))
    }

    require(parsedRows.isNotEmpty()) {
      "La hoja \"${selectedSheet.sheetName}\" no contiene filas válidas para importar."
    }

    val mappedColumnsDisplay = linkedMapOf<String, String>()
    for ((field, idx) in colMap) {
      val rawHeader = selectedSheet.rows[header.headerRowIndex].getOrNull(idx).orEmpty()
        .replace('\n', ' ')
        .replace(Regex("\\s+"), " ")
        .trim()
      mappedColumnsDisplay[field.displayLabel] = rawHeader
    }

    InventoryExcelParseResult(
      fileName = fileName.take(160),
      sheetName = selectedSheet.sheetName,
      allSheetNames = tables.map { it.sheetName },
      headerRowNumber = header.headerRowIndex + 1,
      mappedColumns = mappedColumnsDisplay,
      parsedRows = parsedRows,
      issues = issues,
      uniqueBrands = brandsMap.values.sortedBy { it.lowercase(Locale.ROOT) },
    )
  }

  private fun computeSheetNameBonus(sheetName: String, sheetIndex: Int): Int {
    val norm = normalizeToken(sheetName)
    var bonus = if (sheetIndex == 0) 2 else 0
    if (norm.contains("inventario") || norm.contains("bodega") || norm.contains("stock") || norm.contains("extraido")) {
      bonus += 8
    }
    if (norm.contains("resumen") || norm.contains("summary") || norm.contains("dashboard") || norm.contains("grafico")) {
      bonus -= 6
    }
    return bonus
  }

  private fun detectHeaderRow(rows: List<List<String>>): HeaderDetectionResult? {
    val maxScan = minOf(rows.size, 30)
    var best: HeaderDetectionResult? = null
    for (r in 0 until maxScan) {
      val row = rows[r]
      if (row.count { it.isNotBlank() } < 2) continue
      val matchedCols = linkedMapOf<ExcelColumnField, Int>()
      for (c in row.indices) {
        val rawCell = row[c]
        if (rawCell.isBlank()) continue
        val field = matchHeaderField(rawCell) ?: continue
        if (field !in matchedCols) {
          matchedCols[field] = c
        }
      }
      val hasName = ExcelColumnField.NAME in matchedCols
      val score = matchedCols.size * 10 + (if (hasName) 15 else 0)
      if (hasName && matchedCols.size >= 2) {
        if (best == null || score > best.score) {
          best = HeaderDetectionResult(
            headerRowIndex = r,
            columnMap = matchedCols,
            score = score,
          )
        }
      }
    }
    return best
  }

  private fun matchHeaderField(rawHeader: String): ExcelColumnField? {
    val norm = normalizeToken(rawHeader)
    if (norm.isBlank()) return null

    // Specific multi-word checks first to prevent ambiguity
    if (norm.contains("stock min") || norm.contains("minimo de alerta") || (norm.contains("minimo") && !norm.contains("inicial"))) {
      return ExcelColumnField.MIN_STOCK
    }
    if (norm.contains("stock inicial") || norm.contains("ingreso inicial") || norm.contains("cantidad inicial") || norm == "stock" || norm == "cantidad" || norm.contains("stock actual") || norm == "saldo") {
      return ExcelColumnField.QUANTITY
    }
    if (norm.contains("fabricac") || norm.contains("fabrica")) {
      return ExcelColumnField.MFG_DATE
    }
    if (norm.contains("vencimiento") || norm.contains("caducidad") || norm.contains("expirac") || norm == "vence") {
      return ExcelColumnField.EXP_DATE
    }
    if (norm.contains("serie") || norm.contains("lote") || norm.contains("codigo") || norm == "cod" || norm == "sku") {
      return ExcelColumnField.CODE
    }
    if (norm.contains("ubicac") || norm.contains("estante") || norm.contains("rack") || norm.contains("pasillo") || norm.contains("posicion") || norm == "sector") {
      return ExcelColumnField.LOCATION
    }
    if (norm.contains("control")) {
      return ExcelColumnField.CONTROL_TYPE
    }
    if (norm.contains("unidad") || norm == "um" || norm == "u m" || norm == "unid" || norm.contains("medida")) {
      return ExcelColumnField.UNIT
    }
    if (norm.contains("categor") || norm == "rubro" || norm == "familia") {
      return ExcelColumnField.CATEGORY
    }
    if (norm.contains("marca") || norm == "fabricante" || norm == "brand") {
      return ExcelColumnField.BRAND
    }
    if (norm.contains("descrip") || norm.contains("nombre") || norm.contains("articul") || norm == "item" || norm == "producto" || norm == "material") {
      return ExcelColumnField.NAME
    }
    if (norm == "grupo" || norm.contains("agrupac")) {
      return ExcelColumnField.GROUP_NAME
    }
    if (norm.contains("nota") || norm.contains("observac") || norm.contains("detalle")) {
      return ExcelColumnField.NOTES
    }
    return null
  }

  private fun normalizeToken(raw: String): String {
    val decomposed = Normalizer.normalize(raw, Normalizer.Form.NFD)
    val ascii = decomposed.replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
    return ascii
      .lowercase(Locale.ROOT)
      .replace(Regex("[\\r\\n/._-]+"), " ")
      .replace(Regex("[^a-z0-9\\s]"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()
  }

  private fun cellAt(row: List<String>, index: Int?): String {
    if (index == null || index < 0 || index >= row.size) return ""
    return row[index]
  }

  private fun normalizeSerialOrCode(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.matches(Regex("^\\d+\\.0+$"))) {
      return trimmed.substringBefore('.')
    }
    return trimmed
  }

  private fun normalizeCategory(raw: String): Pair<InventoryCategory, String?> {
    if (raw.isBlank()) {
      return InventoryCategory.CONSUMIBLES to null
    }
    val norm = normalizeToken(raw)
    return when {
      norm.contains("consumib") || norm.contains("insumo") || norm.contains("pintura") || norm.contains("adhesiv") || norm.contains("fibra") ->
        InventoryCategory.CONSUMIBLES to null
      norm.contains("herramient") || norm.contains("tool") ->
        InventoryCategory.HERRAMIENTAS to null
      norm.contains("accesor") || norm.contains("mosquet") || norm.contains("esling") || norm.contains("aparej") ->
        InventoryCategory.ACCESORIOS to null
      norm == "epp" || norm.contains("epps") || norm.contains("seguridad") || norm.contains("protecc") ->
        InventoryCategory.EPP to null
      norm.contains("comput") || norm.contains("informatic") || norm == "ti" || norm.contains("laptop") ->
        InventoryCategory.EQUIPO_COMPUTACIONAL to null
      norm.contains("repuesto") || norm.contains("otro") ->
        InventoryCategory.REPUESTO_OTRO to null
      else ->
        InventoryCategory.REPUESTO_OTRO to "Categoría \"$raw\" asignada a Repuesto/Otro"
    }
  }

  private fun normalizeUnit(raw: String): Pair<InventoryUnit, String?> {
    if (raw.isBlank()) return InventoryUnit.UNID to null
    val norm = normalizeToken(raw)
    return when {
      norm in setOf("unid", "unidad", "unidades", "und", "u", "ud", "uds", "pza", "pieza", "piezas", "ea") ->
        InventoryUnit.UNID to null
      norm in setOf("par", "pares", "pr") ->
        InventoryUnit.PAR to null
      norm in setOf("caja", "cajas", "cj", "box") ->
        InventoryUnit.CAJA to null
      norm in setOf("rollo", "rollos", "rl") ->
        InventoryUnit.ROLLO to null
      norm in setOf("kg", "kilo", "kilos", "kilogramo", "kilogramos") ->
        InventoryUnit.KG to null
      norm in setOf("lt", "lts", "l", "litro", "litros") ->
        InventoryUnit.LT to null
      norm in setOf("m2", "m 2", "mt2", "metro cuadrado", "metros cuadrados") ->
        InventoryUnit.M2 to null
      norm in setOf("m", "mt", "mts", "metro", "metros") ->
        InventoryUnit.M to null
      norm in setOf("set", "kit", "juego", "juegos") ->
        InventoryUnit.SET to null
      else ->
        InventoryUnit.UNID to "Unidad \"$raw\" normalizada a Unid"
    }
  }

  private fun resolveControlType(raw: String): InventoryControlType {
    val norm = normalizeToken(raw)
    return if (norm.contains("control")) InventoryControlType.CONTROLADO else InventoryControlType.NORMAL
  }

  private data class ParsedStockResult(
    val value: Double,
    val warning: String?,
    val fatalError: String?,
  )

  private fun parseNumericStock(raw: String, fieldLabel: String): ParsedStockResult {
    if (raw.isBlank()) return ParsedStockResult(0.0, null, null)
    val cleaned = raw.trim().replace(" ", "")
    // Handle thousand-separated integers like "1,100" / "1,500" vs decimal comma "12,5"
    val normalized = when {
      cleaned.matches(Regex("^-?\\d{1,3}(,\\d{3})+$")) -> cleaned.replace(",", "")
      cleaned.matches(Regex("^-?\\d{1,3}(\\.\\d{3})+,\\d+$")) -> cleaned.replace(".", "").replace(',', '.')
      cleaned.matches(Regex("^-?\\d+(,\\d{1,2})$")) -> cleaned.replace(',', '.')
      cleaned.contains(",") && cleaned.contains(".") -> cleaned.replace(",", "")
      else -> cleaned.replace(',', '.')
    }
    val numeric = normalized.toDoubleOrNull()
      ?: return ParsedStockResult(0.0, null, "$fieldLabel inválido: \"$raw\"")
    if (numeric < 0.0) {
      return ParsedStockResult(0.0, "$fieldLabel negativo ($raw) ajustado a 0", null)
    }
    if (numeric > 1_000_000.0) {
      return ParsedStockResult(1_000_000.0, "$fieldLabel excede el máximo (ajustado a 1,000,000)", null)
    }
    return ParsedStockResult(round(numeric * 100.0) / 100.0, null, null)
  }

  private fun parseExcelOrTextDate(raw: String, fieldLabel: String): Pair<String, String?> {
    if (raw.isBlank()) return "" to null
    val trimmed = raw.trim()

    // ISO YYYY-MM-DD or YYYY/MM/DD (optionally with timestamp tail)
    Regex("^(\\d{4})[-/](\\d{1,2})[-/](\\d{1,2})").find(trimmed)?.let { m ->
      val y = m.groupValues[1].toIntOrNull() ?: 0
      val mo = m.groupValues[2].toIntOrNull() ?: 0
      val d = m.groupValues[3].toIntOrNull() ?: 0
      if (y in 1950..2100 && mo in 1..12 && d in 1..31) {
        return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d) to null
      }
    }

    // DD/MM/YYYY or DD-MM-YYYY
    Regex("^(\\d{1,2})[/-](\\d{1,2})[/-](\\d{4})$").find(trimmed)?.let { m ->
      val d = m.groupValues[1].toIntOrNull() ?: 0
      val mo = m.groupValues[2].toIntOrNull() ?: 0
      val y = m.groupValues[3].toIntOrNull() ?: 0
      if (y in 1950..2100 && mo in 1..12 && d in 1..31) {
        return String.format(Locale.US, "%04d-%02d-%02d", y, mo, d) to null
      }
    }

    // Excel 1900 serial date (e.g. 45658 or 45658.0)
    trimmed.replace(',', '.').toDoubleOrNull()?.let { serial ->
      if (serial in 1000.0..100000.0) {
        val wholeDays = serial.toLong()
        // Excel leap-year 1900 epoch base: 1899-12-30 UTC
        val utcBaseMillis = -2209161600000L // Date.UTC(1899, 11, 30)
        val dateMillis = utcBaseMillis + wholeDays * 86_400_000L
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
          timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(dateMillis)) to null
      }
    }

    return "" to "$fieldLabel con formato no reconocido: \"$trimmed\" (se omitió)"
  }

  private fun parseXlsxWorkbook(bytes: ByteArray): List<SheetTable> {
    val entries = linkedMapOf<String, ByteArray>()
    ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
      while (true) {
        val entry = zis.nextEntry ?: break
        if (!entry.isDirectory) {
          val normalizedPath = entry.name.trimStart('/')
          entries[normalizedPath] = zis.readBytes()
        }
        zis.closeEntry()
      }
    }

    val sharedStrings = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
    val relsTargets = entries["xl/_rels/workbook.xml.rels"]?.let { parseWorkbookRels(it) } ?: emptyMap()
    val sheetRefs = entries["xl/workbook.xml"]?.let { parseWorkbookSheets(it, relsTargets) }
      ?.takeIf { it.isNotEmpty() }
      ?: entries.keys
        .filter { it.startsWith("xl/worksheets/sheet") && it.endsWith(".xml") }
        .sorted()
        .mapIndexed { idx, path -> "Hoja ${idx + 1}" to path }

    val result = mutableListOf<SheetTable>()
    for ((sheetName, sheetPath) in sheetRefs) {
      val sheetBytes = entries[sheetPath]
        ?: entries[sheetPath.lowercase(Locale.ROOT)]
        ?: continue
      val rows = parseWorksheetXml(sheetBytes, sharedStrings)
      if (rows.isNotEmpty()) {
        result.add(SheetTable(sheetName = sheetName, rows = rows))
      }
    }
    return result
  }

  private fun newSecureXmlBuilder(): javax.xml.parsers.DocumentBuilder {
    val factory = DocumentBuilderFactory.newInstance().apply {
      isNamespaceAware = false
      runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
      runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
      runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
      isExpandEntityReferences = false
    }
    return factory.newDocumentBuilder()
  }

  private fun parseSharedStrings(xmlBytes: ByteArray): List<String> {
    val doc = newSecureXmlBuilder().parse(ByteArrayInputStream(xmlBytes))
    val siNodes = doc.getElementsByTagName("si")
    val out = ArrayList<String>(siNodes.length)
    for (i in 0 until siNodes.length) {
      val si = siNodes.item(i)
      val sb = StringBuilder()
      collectTextNodes(si, "t", sb)
      out.add(sb.toString())
    }
    return out
  }

  private fun collectTextNodes(node: Node, targetTag: String, sb: StringBuilder) {
    if (node.nodeType == Node.ELEMENT_NODE) {
      val local = node.nodeName.substringAfter(':')
      if (local == targetTag) {
        sb.append(node.textContent ?: "")
        return
      }
    }
    val children = node.childNodes
    for (i in 0 until children.length) {
      collectTextNodes(children.item(i), targetTag, sb)
    }
  }

  private fun parseWorkbookRels(xmlBytes: ByteArray): Map<String, String> {
    val doc = newSecureXmlBuilder().parse(ByteArrayInputStream(xmlBytes))
    val relNodes = doc.getElementsByTagName("Relationship")
    val map = linkedMapOf<String, String>()
    for (i in 0 until relNodes.length) {
      val el = relNodes.item(i) as? Element ?: continue
      val id = el.getAttribute("Id")
      val target = el.getAttribute("Target").trimStart('/')
      if (id.isNotBlank() && target.isNotBlank()) {
        val fullTarget = if (target.startsWith("xl/")) target else "xl/$target"
        map[id] = fullTarget
      }
    }
    return map
  }

  private fun parseWorkbookSheets(xmlBytes: ByteArray, rels: Map<String, String>): List<Pair<String, String>> {
    val doc = newSecureXmlBuilder().parse(ByteArrayInputStream(xmlBytes))
    val sheetNodes = doc.getElementsByTagName("sheet")
    val list = mutableListOf<Pair<String, String>>()
    for (i in 0 until sheetNodes.length) {
      val el = sheetNodes.item(i) as? Element ?: continue
      val name = el.getAttribute("name").ifBlank { "Hoja ${i + 1}" }
      val rId = el.getAttribute("r:id").ifBlank { el.getAttribute("id") }
      val target = rels[rId] ?: "xl/worksheets/sheet${i + 1}.xml"
      list.add(name to target)
    }
    return list
  }

  private fun parseWorksheetXml(xmlBytes: ByteArray, sharedStrings: List<String>): List<List<String>> {
    val doc = newSecureXmlBuilder().parse(ByteArrayInputStream(xmlBytes))
    val rowNodes = doc.getElementsByTagName("row")
    if (rowNodes.length == 0) return emptyList()

    val parsedRowsByIdx = linkedMapOf<Int, MutableMap<Int, String>>()
    var maxRowIdx = -1
    var maxColIdx = 0

    for (i in 0 until rowNodes.length) {
      val rowEl = rowNodes.item(i) as? Element ?: continue
      val rAttr = rowEl.getAttribute("r").toIntOrNull()
      val rowIdx = if (rAttr != null && rAttr >= 1) rAttr - 1 else (maxRowIdx + 1)
      if (rowIdx > maxRowIdx) maxRowIdx = rowIdx
      val cellMap = parsedRowsByIdx.getOrPut(rowIdx) { linkedMapOf() }

      var fallbackCol = 0
      val children = rowEl.childNodes
      for (j in 0 until children.length) {
        val cellEl = children.item(j) as? Element ?: continue
        if (cellEl.nodeName.substringAfter(':') != "c") continue

        val ref = cellEl.getAttribute("r")
        val colIdx = if (ref.isNotBlank()) columnIndexFromRef(ref) else fallbackCol
        fallbackCol = colIdx + 1
        if (colIdx > maxColIdx) maxColIdx = colIdx

        val cellType = cellEl.getAttribute("t")
        val valueStr = extractCellValue(cellEl, cellType, sharedStrings)
        cellMap[colIdx] = valueStr
      }
    }

    if (maxRowIdx < 0) return emptyList()
    val colCount = maxColIdx + 1
    val out = ArrayList<List<String>>(maxRowIdx + 1)
    for (r in 0..maxRowIdx) {
      val cellMap = parsedRowsByIdx[r]
      if (cellMap.isNullOrEmpty()) {
        out.add(emptyList())
      } else {
        val rowList = MutableList(colCount) { "" }
        for ((c, v) in cellMap) {
          if (c in rowList.indices) rowList[c] = v
        }
        out.add(rowList)
      }
    }
    return out
  }

  private fun extractCellValue(cellEl: Element, cellType: String, sharedStrings: List<String>): String {
    val children = cellEl.childNodes
    var vText = ""
    var isText = ""
    for (k in 0 until children.length) {
      val child = children.item(k) as? Element ?: continue
      when (child.nodeName.substringAfter(':')) {
        "v" -> vText = child.textContent ?: ""
        "is" -> {
          val sb = StringBuilder()
          collectTextNodes(child, "t", sb)
          isText = sb.toString()
        }
      }
    }
    return when (cellType) {
      "s" -> {
        val idx = vText.trim().toIntOrNull()
        if (idx != null && idx in sharedStrings.indices) sharedStrings[idx] else ""
      }
      "inlineStr" -> isText
      "b" -> if (vText.trim() == "1") "TRUE" else "FALSE"
      "e" -> ""
      else -> vText
    }
  }

  private fun columnIndexFromRef(ref: String): Int {
    var col = 0
    for (ch in ref) {
      if (ch in 'A'..'Z') {
        col = col * 26 + (ch - 'A' + 1)
      } else if (ch in 'a'..'z') {
        col = col * 26 + (ch - 'a' + 1)
      } else {
        break
      }
    }
    return (col - 1).coerceAtLeast(0)
  }

  private fun parseCsvText(bytes: ByteArray, fileName: String): List<SheetTable> {
    var text = bytes.toString(Charsets.UTF_8)
    if (text.startsWith("\uFEFF")) text = text.substring(1)
    val lines = text.lineSequence().take(5).filter { it.isNotBlank() }.toList()
    if (lines.isEmpty()) return emptyList()

    val delimiter = listOf(';', ',', '\t').maxByOrNull { delim ->
      lines.sumOf { line -> line.count { it == delim } }
    } ?: ','

    val rows = mutableListOf<List<String>>()
    val currentRow = mutableListOf<String>()
    val cell = StringBuilder()
    var inQuotes = false
    var i = 0
    while (i < text.length) {
      val ch = text[i]
      if (inQuotes) {
        if (ch == '"') {
          if (i + 1 < text.length && text[i + 1] == '"') {
            cell.append('"')
            i += 2
            continue
          }
          inQuotes = false
        } else {
          cell.append(ch)
        }
      } else {
        when (ch) {
          '"' -> inQuotes = true
          delimiter -> {
            currentRow.add(cell.toString())
            cell.setLength(0)
          }
          '\r' -> {
            if (i + 1 < text.length && text[i + 1] == '\n') i++
            currentRow.add(cell.toString())
            cell.setLength(0)
            rows.add(currentRow.toList())
            currentRow.clear()
          }
          '\n' -> {
            currentRow.add(cell.toString())
            cell.setLength(0)
            rows.add(currentRow.toList())
            currentRow.clear()
          }
          else -> cell.append(ch)
        }
      }
      i++
    }
    if (cell.isNotEmpty() || currentRow.isNotEmpty()) {
      currentRow.add(cell.toString())
      rows.add(currentRow.toList())
    }
    return listOf(SheetTable(sheetName = fileName.substringBeforeLast('.').ifBlank { "CSV" }, rows = rows))
  }
}
