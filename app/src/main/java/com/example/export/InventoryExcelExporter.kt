package com.example.export

import android.content.Context
import com.example.model.ConsumableList
import com.example.model.InventoryCategory
import com.example.model.InventoryEgresoReason
import com.example.model.InventoryExcelExportOptions
import com.example.model.InventoryItem
import com.example.model.InventoryMovement
import com.example.model.InventoryMovementType
import com.example.model.Project
import com.example.model.ProjectInventoryItem
import com.example.model.ProjectInventoryOrigin
import com.example.model.evaluateInventoryItemAlerts
import com.example.model.formatInventoryQuantity
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object InventoryExcelExporter {

  const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

  private data class SheetSpec(
    val sheetName: String,
    val xmlContent: String,
  )

  // Style IDs matching buildStylesXml()
  private const val STYLE_BODY = 0
  private const val STYLE_BODY_WRAP = 1
  private const val STYLE_BODY_CENTER = 2
  private const val STYLE_BODY_NUM = 3
  private const val STYLE_TITLE_BANNER = 4
  private const val STYLE_SUBTITLE_BANNER = 5
  private const val STYLE_HEADER = 6
  private const val STYLE_KPI_LABEL = 7
  private const val STYLE_KPI_VALUE = 8
  private const val STYLE_KPI_NUM = 9
  private const val STYLE_TOTAL_LABEL = 10
  private const val STYLE_TOTAL_INT = 11
  private const val STYLE_TOTAL_NUM = 12
  private const val STYLE_GOOD_TEXT = 13
  private const val STYLE_GOOD_CENTER = 14
  private const val STYLE_GOOD_NUM = 15
  private const val STYLE_WARN_TEXT = 16
  private const val STYLE_WARN_CENTER = 17
  private const val STYLE_WARN_NUM = 18
  private const val STYLE_DANGER_TEXT = 19
  private const val STYLE_DANGER_CENTER = 20
  private const val STYLE_DANGER_NUM = 21
  private const val STYLE_INFO_TEXT = 22
  private const val STYLE_INFO_CENTER = 23
  private const val STYLE_INFO_NUM = 24
  private const val STYLE_SECTION_HDR = 25

  fun defaultExportFileName(projectName: String = ""): String {
    val cleanSlug = projectName.trim()
      .replace(Regex("[^A-Za-z0-9]+"), "_")
      .trim('_')
      .take(28)
    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
    return if (cleanSlug.isNotBlank()) {
      "Inventario_${cleanSlug}_$stamp.xlsx"
    } else {
      "Inventario_Bodega_WTG_$stamp.xlsx"
    }
  }

  fun writeWorkbookToCache(
    context: Context,
    inventoryItems: List<InventoryItem>,
    inventoryMovements: List<InventoryMovement>,
    projectInventoryItems: List<ProjectInventoryItem>,
    consumableLists: List<ConsumableList>,
    projects: List<Project>,
    options: InventoryExcelExportOptions = InventoryExcelExportOptions(),
    fileName: String = defaultExportFileName(
      projects.firstOrNull { it.id == options.selectedProjectId }?.name.orEmpty()
    ),
  ): File {
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val outFile = File(exportsDir, fileName)
    val bytes = buildWorkbookBytes(
      inventoryItems = inventoryItems,
      inventoryMovements = inventoryMovements,
      projectInventoryItems = projectInventoryItems,
      consumableLists = consumableLists,
      projects = projects,
      options = options,
    )
    outFile.writeBytes(bytes)
    return outFile
  }

  fun buildWorkbookBytes(
    inventoryItems: List<InventoryItem>,
    inventoryMovements: List<InventoryMovement>,
    projectInventoryItems: List<ProjectInventoryItem>,
    consumableLists: List<ConsumableList>,
    projects: List<Project>,
    options: InventoryExcelExportOptions = InventoryExcelExportOptions(),
    nowMillis: Long = System.currentTimeMillis(),
  ): ByteArray {
    val safeOpts = if (options.hasAnySectionSelected) options else options.copy(includeSummary = true)
    val selectedProjId = safeOpts.selectedProjectId.trim()
    val projectsById = projects.filter { !it.deleted }.associateBy { it.id }
    val scopeProjectName = if (selectedProjId.isNotBlank()) {
      projectsById[selectedProjId]?.name?.ifBlank { "Proyecto seleccionado" } ?: "Proyecto seleccionado"
    } else {
      "Todos los proyectos"
    }
    val generatedLabel = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(nowMillis))

    val filteredWarehouseItems = inventoryItems
      .filter { safeOpts.includeZeroStockItems || it.quantity > 0.0 }
      .sortedWith(
        compareBy<InventoryItem> { it.resolvedCategory.ordinal }
          .thenBy { it.name.lowercase(Locale.ROOT) }
      )

    val cutoff30dMillis = nowMillis - 30L * 86_400_000L
    val filteredMovements = inventoryMovements
      .filter { mov ->
        val matchesProj = selectedProjId.isBlank() || mov.projectId == selectedProjId
        val movTime = when {
          mov.createdAtMillis > 0L -> mov.createdAtMillis
          mov.createdAt != null -> mov.createdAt.toDate().time
          else -> 0L
        }
        val matchesRange = !safeOpts.movementsLast30DaysOnly || movTime <= 0L || movTime >= cutoff30dMillis
        matchesProj && matchesRange
      }
      .sortedByDescending { mov ->
        when {
          mov.createdAtMillis > 0L -> mov.createdAtMillis
          mov.createdAt != null -> mov.createdAt.toDate().time
          else -> 0L
        }
      }

    val filteredProjectItems = projectInventoryItems
      .filter { selectedProjId.isBlank() || it.projectId == selectedProjId }
      .sortedWith(
        compareBy<ProjectInventoryItem> { it.projectName.lowercase(Locale.ROOT) }
          .thenBy { it.resolvedCategory.ordinal }
          .thenBy { it.name.lowercase(Locale.ROOT) }
      )

    val filteredConsumableLists = consumableLists
      .filter { !it.deleted && (selectedProjId.isBlank() || it.projectId == selectedProjId) }
      .sortedWith(
        compareBy<ConsumableList> { it.projectName.lowercase(Locale.ROOT) }
          .thenBy { it.turbineNumber.lowercase(Locale.ROOT) }
          .thenBy { it.name.lowercase(Locale.ROOT) }
      )

    val usedNames = linkedSetOf<String>()
    val sheets = mutableListOf<SheetSpec>()

    if (safeOpts.includeSummary) {
      sheets += SheetSpec(
        sheetName = uniqueSheetName("Resumen Ejecutivo", usedNames),
        xmlContent = buildSummaryWorksheetXml(
          scopeLabel = scopeProjectName,
          generatedLabel = generatedLabel,
          allWarehouseItems = inventoryItems,
          filteredMovements = filteredMovements,
          filteredProjectItems = filteredProjectItems,
          filteredConsumableLists = filteredConsumableLists,
          movementsLast30DaysOnly = safeOpts.movementsLast30DaysOnly,
        ),
      )
    }

    if (safeOpts.includeWarehouseStock) {
      sheets += SheetSpec(
        sheetName = uniqueSheetName("Bodega Central", usedNames),
        xmlContent = buildWarehouseStockWorksheetXml(
          items = filteredWarehouseItems,
          includeZeroStock = safeOpts.includeZeroStockItems,
          generatedLabel = generatedLabel,
        ),
      )
    }

    if (safeOpts.includeMovements) {
      sheets += SheetSpec(
        sheetName = uniqueSheetName("Movimientos", usedNames),
        xmlContent = buildMovementsWorksheetXml(
          movements = filteredMovements,
          projectsById = projectsById,
          scopeLabel = scopeProjectName,
          last30DaysOnly = safeOpts.movementsLast30DaysOnly,
          generatedLabel = generatedLabel,
        ),
      )
    }

    if (safeOpts.includeProjectInventory) {
      sheets += SheetSpec(
        sheetName = uniqueSheetName("Inventario Proyectos", usedNames),
        xmlContent = buildProjectInventoryWorksheetXml(
          items = filteredProjectItems,
          projectsById = projectsById,
          scopeLabel = scopeProjectName,
          generatedLabel = generatedLabel,
        ),
      )
    }

    if (safeOpts.includeConsumables) {
      sheets += SheetSpec(
        sheetName = uniqueSheetName("Planilla Consumibles", usedNames),
        xmlContent = buildConsumablesWorksheetXml(
          lists = filteredConsumableLists,
          projectsById = projectsById,
          scopeLabel = scopeProjectName,
          generatedLabel = generatedLabel,
        ),
      )
    }

    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zip ->
      writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml(sheets.size))
      writeZipEntry(zip, "_rels/.rels", buildRootRelsXml())
      writeZipEntry(zip, "docProps/core.xml", buildCorePropsXml())
      writeZipEntry(zip, "docProps/app.xml", buildAppPropsXml(sheets))
      writeZipEntry(zip, "xl/workbook.xml", buildWorkbookXml(sheets))
      writeZipEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(sheets.size))
      writeZipEntry(zip, "xl/styles.xml", buildStylesXml())
      sheets.forEachIndexed { index, spec ->
        writeZipEntry(zip, "xl/worksheets/sheet${index + 1}.xml", spec.xmlContent)
      }
    }
    return baos.toByteArray()
  }

  private fun buildSummaryWorksheetXml(
    scopeLabel: String,
    generatedLabel: String,
    allWarehouseItems: List<InventoryItem>,
    filteredMovements: List<InventoryMovement>,
    filteredProjectItems: List<ProjectInventoryItem>,
    filteredConsumableLists: List<ConsumableList>,
    movementsLast30DaysOnly: Boolean,
  ): String {
    val rowsXml = StringBuilder()
    var r = 1

    fun addBannerRow(text: String, style: Int, height: Int) {
      rowsXml.append("""<row r="$r" ht="$height" customHeight="1">""")
      rowsXml.append(inlineStrCell(1, r, text, style))
      for (c in 2..5) rowsXml.append(inlineStrCell(c, r, "", style))
      rowsXml.append("</row>")
      r++
    }

    fun addSectionRow(title: String) {
      rowsXml.append("""<row r="$r" ht="22" customHeight="1">""")
      rowsXml.append(inlineStrCell(1, r, title, STYLE_SECTION_HDR))
      for (c in 2..5) rowsXml.append(inlineStrCell(c, r, "", STYLE_SECTION_HDR))
      rowsXml.append("</row>")
      r++
    }

    fun addMetricRow(label: String, countOrQtyText: String, valueNum: Double?, unitOrNote: String, statusStyle: Int = STYLE_BODY) {
      rowsXml.append("""<row r="$r" ht="20" customHeight="1">""")
      rowsXml.append(inlineStrCell(1, r, label, STYLE_KPI_LABEL))
      rowsXml.append(inlineStrCell(2, r, countOrQtyText, STYLE_BODY_CENTER))
      if (valueNum != null) {
        rowsXml.append(numberCell(3, r, valueNum, STYLE_KPI_NUM))
      } else {
        rowsXml.append(inlineStrCell(3, r, "—", STYLE_BODY_CENTER))
      }
      rowsXml.append(inlineStrCell(4, r, unitOrNote, statusStyle))
      rowsXml.append(inlineStrCell(5, r, scopeLabel, STYLE_BODY_CENTER))
      rowsXml.append("</row>")
      r++
    }

    addBannerRow("BODEGA & INVENTARIO WTG · RESUMEN EJECUTIVO", STYLE_TITLE_BANNER, 28)
    addBannerRow("Alcance: $scopeLabel · Generado: $generatedLabel", STYLE_SUBTITLE_BANNER, 20)
    r++ // spacer

    val totalCentralUnits = allWarehouseItems.sumOf { it.quantity.coerceAtLeast(0.0) }
    val alerts = allWarehouseItems.map { it to evaluateInventoryItemAlerts(it) }
    val zeroCount = alerts.count { it.second.isOutOfStock }
    val lowStockCount = alerts.count { it.second.isLowStock }
    val expiryCount = alerts.count { it.second.isExpired || it.second.isExpiringSoon }
    val damagedCount = alerts.count { it.second.needsAttentionCondition }

    addSectionRow("1. ESTADO BODEGA CENTRAL")
    rowsXml.append("""<row r="$r" ht="22" customHeight="1">""")
    listOf("Indicador", "Conteo", "Cantidad / Total", "Estado / Detalle", "Alcance").forEachIndexed { idx, h ->
      rowsXml.append(inlineStrCell(idx + 1, r, h, STYLE_HEADER))
    }
    rowsXml.append("</row>")
    r++
    addMetricRow("Ítems en catálogo central", "${allWarehouseItems.size} ítems", totalCentralUnits, "Unidades totales en bodega", STYLE_GOOD_CENTER)
    addMetricRow("Ítems sin stock (0)", "$zeroCount ítems", zeroCount.toDouble(), if (zeroCount > 0) "Requiere reposición" else "Sin quiebres", if (zeroCount > 0) STYLE_DANGER_CENTER else STYLE_GOOD_CENTER)
    addMetricRow("Stock bajo (<= mínimo)", "$lowStockCount ítems", lowStockCount.toDouble(), if (lowStockCount > 0) "Atención stock mínimo" else "Normal", if (lowStockCount > 0) STYLE_WARN_CENTER else STYLE_GOOD_CENTER)
    addMetricRow("Vencidos o próximos a vencer", "$expiryCount ítems", expiryCount.toDouble(), if (expiryCount > 0) "Revisar fechas" else "Vigentes", if (expiryCount > 0) STYLE_WARN_CENTER else STYLE_GOOD_CENTER)
    addMetricRow("Con daño u observación", "$damagedCount ítems", damagedCount.toDouble(), if (damagedCount > 0) "Revisar condición" else "Óptimo estado", if (damagedCount > 0) STYLE_DANGER_CENTER else STYLE_GOOD_CENTER)
    r++

    val ingresos = filteredMovements.filter { it.resolvedMovementType == InventoryMovementType.INGRESO }
    val egresosVenta = filteredMovements.filter {
      it.resolvedMovementType == InventoryMovementType.EGRESO &&
        it.movementReason.equals(InventoryEgresoReason.VENTA.rawValue, ignoreCase = true)
    }
    val egresosDespacho = filteredMovements.filter {
      it.resolvedMovementType == InventoryMovementType.EGRESO &&
        (it.movementReason.equals(InventoryEgresoReason.DESPACHO_PROYECTO.rawValue, ignoreCase = true) ||
          (it.movementReason.isBlank() && it.projectId.isNotBlank()))
    }
    val egresosOtros = filteredMovements.filter {
      it.resolvedMovementType == InventoryMovementType.EGRESO && it !in egresosVenta && it !in egresosDespacho
    }
    val directEntries = filteredMovements.filter { !it.affectWarehouseStock }
    val movScopeNote = if (movementsLast30DaysOnly) "Últimos 30 días" else "Histórico completo"

    addSectionRow("2. MOVIMIENTOS ($movScopeNote)")
    rowsXml.append("""<row r="$r" ht="22" customHeight="1">""")
    listOf("Tipo / Clasificación", "Registros", "Unidades movidas", "Impacto en Bodega", "Alcance").forEachIndexed { idx, h ->
      rowsXml.append(inlineStrCell(idx + 1, r, h, STYLE_HEADER))
    }
    rowsXml.append("</row>")
    r++
    addMetricRow("Ingresos a Bodega Central", "${ingresos.size} movs", ingresos.sumOf { it.quantity }, "Aumenta stock central", STYLE_GOOD_CENTER)
    addMetricRow("Despachos a Proyecto", "${egresosDespacho.size} movs", egresosDespacho.sumOf { it.quantity }, "Descuenta central -> suma proyecto", STYLE_INFO_CENTER)
    addMetricRow("Salidas por Venta", "${egresosVenta.size} movs", egresosVenta.sumOf { it.quantity }, "Egreso externo comercial", STYLE_WARN_CENTER)
    addMetricRow("Otras salidas (Prov. / Baja / Otro)", "${egresosOtros.size} movs", egresosOtros.sumOf { it.quantity }, "Descuenta central", STYLE_BODY_CENTER)
    addMetricRow("Ingresos directos a proyecto", "${directEntries.size} movs", directEntries.sumOf { it.quantity }, "Sin descontar Bodega Central", STYLE_INFO_CENTER)
    r++

    val projBodega = filteredProjectItems.filter { it.resolvedOrigin == ProjectInventoryOrigin.BODEGA_DESPACHO }
    val projSinDesc = filteredProjectItems.filter { it.resolvedOrigin == ProjectInventoryOrigin.BODEGA_SIN_DESCUENTO }
    val projDirecta = filteredProjectItems.filter { it.resolvedOrigin == ProjectInventoryOrigin.COMPRA_DIRECTA }
    val projPendingRec = filteredProjectItems.count { !it.reconciledWithWarehouse && it.resolvedOrigin != ProjectInventoryOrigin.BODEGA_DESPACHO }

    addSectionRow("3. INVENTARIO EN PROYECTO & CONSUMIBLES")
    rowsXml.append("""<row r="$r" ht="22" customHeight="1">""")
    listOf("Concepto", "Registros", "Unidades", "Detalle", "Alcance").forEachIndexed { idx, h ->
      rowsXml.append(inlineStrCell(idx + 1, r, h, STYLE_HEADER))
    }
    rowsXml.append("</row>")
    r++
    addMetricRow("Stock en proyectos (Despacho Bodega)", "${projBodega.size} ítems", projBodega.sumOf { it.quantity }, "Trazabilidad completa", STYLE_GOOD_CENTER)
    addMetricRow("Stock proyecto (Bodega s/descuento)", "${projSinDesc.size} ítems", projSinDesc.sumOf { it.quantity }, "$projPendingRec pendiente(s) conciliar", if (projPendingRec > 0) STYLE_WARN_CENTER else STYLE_GOOD_CENTER)
    addMetricRow("Stock proyecto (Compra directa)", "${projDirecta.size} ítems", projDirecta.sumOf { it.quantity }, "Comprado directo para terreno", STYLE_INFO_CENTER)

    val totalLogs = filteredConsumableLists.sumOf { l -> l.items.sumOf { it.logs.size } }
    val totalConsumed = filteredConsumableLists.sumOf { l -> l.items.sumOf { it.totalConsumed } }
    addMetricRow("Planillas de consumibles", "${filteredConsumableLists.size} planillas", totalConsumed, "$totalLogs registros diarios", STYLE_BODY_CENTER)
    r++

    addSectionRow("4. DESGLOSE POR CATEGORÍA")
    rowsXml.append("""<row r="$r" ht="22" customHeight="1">""")
    listOf("Categoría", "Ítems Central", "Stock Central", "Ítems en Proyectos", "Stock Proyectos").forEachIndexed { idx, h ->
      rowsXml.append(inlineStrCell(idx + 1, r, h, STYLE_HEADER))
    }
    rowsXml.append("</row>")
    r++
    InventoryCategory.entries.forEach { cat ->
      val centralCat = allWarehouseItems.filter { it.resolvedCategory == cat }
      val projCat = filteredProjectItems.filter { it.resolvedCategory == cat }
      rowsXml.append("""<row r="$r" ht="20" customHeight="1">""")
      rowsXml.append(inlineStrCell(1, r, cat.label, STYLE_BODY))
      rowsXml.append(integerCell(2, r, centralCat.size, STYLE_BODY_CENTER))
      rowsXml.append(numberCell(3, r, centralCat.sumOf { it.quantity }, STYLE_BODY_NUM))
      rowsXml.append(integerCell(4, r, projCat.size, STYLE_BODY_CENTER))
      rowsXml.append(numberCell(5, r, projCat.sumOf { it.quantity }, STYLE_BODY_NUM))
      rowsXml.append("</row>")
      r++
    }

    val colWidths = listOf(34, 18, 20, 32, 24)
    val merges = listOf("A1:E1", "A2:E2")
    return wrapWorksheetXml(rowsXml.toString(), colWidths, merges, freezeHeader = false)
  }

  private fun buildWarehouseStockWorksheetXml(
    items: List<InventoryItem>,
    includeZeroStock: Boolean,
    generatedLabel: String,
  ): String {
    val rowsXml = StringBuilder()
    var r = 1
    val headers = listOf(
      "Categoría", "Código", "Ítem / Material", "Marca", "Cantidad",
      "Unidad", "Stock Mín.", "Área", "Ubicación", "Estado Físico",
      "Control", "Vencimiento", "Alertas", "Notas",
    )
    val colCount = headers.size

    rowsXml.append("""<row r="$r" ht="26" customHeight="1">""")
    rowsXml.append(inlineStrCell(1, r, "STOCK BODEGA CENTRAL · AVANCE WTG", STYLE_TITLE_BANNER))
    for (c in 2..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_TITLE_BANNER))
    rowsXml.append("</row>")
    r++

    val zeroLabel = if (includeZeroStock) "Incluye stock 0" else "Solo con stock > 0"
    rowsXml.append("""<row r="$r" ht="19" customHeight="1">""")
    rowsXml.append(inlineStrCell(1, r, "${items.size} ítems · $zeroLabel · Generado: $generatedLabel", STYLE_SUBTITLE_BANNER))
    for (c in 2..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_SUBTITLE_BANNER))
    rowsXml.append("</row>")
    r++

    val headerRow = r
    rowsXml.append("""<row r="$r" ht="24" customHeight="1">""")
    headers.forEachIndexed { idx, h ->
      rowsXml.append(inlineStrCell(idx + 1, r, h, STYLE_HEADER))
    }
    rowsXml.append("</row>")
    r++

    val firstDataRow = r
    items.forEach { item ->
      val alerts = evaluateInventoryItemAlerts(item)
      val alertTexts = buildList {
        if (alerts.isOutOfStock) add("Sin stock")
        if (alerts.isLowStock) add("Stock bajo")
        if (alerts.isExpired) add("Vencido")
        if (alerts.isExpiringSoon) add("Por vencer (${alerts.daysUntilExpiry ?: 0}d)")
        if (alerts.needsAttentionCondition) add(item.resolvedCondition?.label ?: "Revisar estado")
      }
      val rowStyleText = when {
        alerts.isOutOfStock || alerts.isExpired || alerts.isDamaged -> STYLE_DANGER_TEXT
        alerts.isLowStock || alerts.isExpiringSoon || alerts.needsAttentionCondition -> STYLE_WARN_TEXT
        else -> STYLE_BODY_WRAP
      }
      val rowStyleCenter = when {
        alerts.isOutOfStock || alerts.isExpired || alerts.isDamaged -> STYLE_DANGER_CENTER
        alerts.isLowStock || alerts.isExpiringSoon || alerts.needsAttentionCondition -> STYLE_WARN_CENTER
        else -> STYLE_BODY_CENTER
      }
      val rowStyleNum = when {
        alerts.isOutOfStock || alerts.isExpired || alerts.isDamaged -> STYLE_DANGER_NUM
        alerts.isLowStock || alerts.isExpiringSoon || alerts.needsAttentionCondition -> STYLE_WARN_NUM
        else -> STYLE_BODY_NUM
      }

      rowsXml.append("""<row r="$r" ht="21" customHeight="1">""")
      rowsXml.append(inlineStrCell(1, r, item.resolvedCategory.shortLabel, rowStyleCenter))
      rowsXml.append(inlineStrCell(2, r, item.code.ifBlank { "—" }, rowStyleCenter))
      rowsXml.append(inlineStrCell(3, r, item.name, rowStyleText))
      rowsXml.append(inlineStrCell(4, r, item.brand.ifBlank { "—" }, rowStyleCenter))
      rowsXml.append(numberCell(5, r, item.quantity, rowStyleNum))
      rowsXml.append(inlineStrCell(6, r, item.resolvedUnit.shortLabel, rowStyleCenter))
      rowsXml.append(numberCell(7, r, item.minStock, rowStyleNum))
      rowsXml.append(inlineStrCell(8, r, item.resolvedArea.label, rowStyleCenter))
      rowsXml.append(inlineStrCell(9, r, item.location.ifBlank { "—" }, rowStyleText))
      rowsXml.append(inlineStrCell(10, r, item.resolvedCondition?.label ?: "N/A", rowStyleCenter))
      rowsXml.append(inlineStrCell(11, r, item.resolvedControlType.label, rowStyleCenter))
      rowsXml.append(inlineStrCell(12, r, item.expiryDate.ifBlank { "—" }, rowStyleCenter))
      rowsXml.append(inlineStrCell(13, r, if (alertTexts.isEmpty()) "OK" else alertTexts.joinToString(" · "), if (alertTexts.isEmpty()) STYLE_GOOD_CENTER else rowStyleCenter))
      rowsXml.append(inlineStrCell(14, r, item.notes, rowStyleText))
      rowsXml.append("</row>")
      r++
    }

    if (items.isNotEmpty()) {
      val lastDataRow = r - 1
      val sumFormula = "SUM(${cellRef(5, firstDataRow)}:${cellRef(5, lastDataRow)})"
      val totalQty = items.sumOf { it.quantity }
      rowsXml.append("""<row r="$r" ht="22" customHeight="1">""")
      rowsXml.append(inlineStrCell(1, r, "TOTAL (${items.size} ítems)", STYLE_TOTAL_LABEL))
      for (c in 2..4) rowsXml.append(inlineStrCell(c, r, "", STYLE_TOTAL_LABEL))
      rowsXml.append(formulaNumberCell(5, r, sumFormula, totalQty, STYLE_TOTAL_NUM))
      for (c in 6..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_TOTAL_LABEL))
      rowsXml.append("</row>")
    }

    val colWidths = listOf(15, 13, 30, 16, 12, 10, 12, 16, 18, 15, 13, 14, 24, 28)
    val merges = listOf("A1:${colLetters(colCount)}1", "A2:${colLetters(colCount)}2")
    return wrapWorksheetXml(
      rowsXml.toString(),
      colWidths,
      merges,
      freezeHeader = true,
      splitRow = headerRow,
      autoFilterRef = "A$headerRow:${colLetters(colCount)}${maxOf(headerRow, r)}",
    )
  }

  private fun buildMovementsWorksheetXml(
    movements: List<InventoryMovement>,
    projectsById: Map<String, Project>,
    scopeLabel: String,
    last30DaysOnly: Boolean,
    generatedLabel: String,
  ): String {
    val rowsXml = StringBuilder()
    var r = 1
    val headers = listOf(
      "Fecha / Hora", "Tipo", "Motivo", "Origen", "Afecta Central",
      "Ítem / Material", "Código", "Marca", "Cantidad", "Unidad",
      "Proyecto / Destino", "N° Documento", "Proveedor / Contraparte", "Responsable", "Notas",
    )
    val colCount = headers.size
    val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US)

    rowsXml.append("""<row r="$r" ht="26" customHeight="1">""")
    rowsXml.append(inlineStrCell(1, r, "REGISTRO DE MOVIMIENTOS · BODEGA & PROYECTOS", STYLE_TITLE_BANNER))
    for (c in 2..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_TITLE_BANNER))
    rowsXml.append("</row>")
    r++

    val rangeLabel = if (last30DaysOnly) "Últimos 30 días" else "Histórico completo"
    rowsXml.append("""<row r="$r" ht="19" customHeight="1">""")
    rowsXml.append(inlineStrCell(1, r, "Alcance: $scopeLabel · $rangeLabel · ${movements.size} movimientos · $generatedLabel", STYLE_SUBTITLE_BANNER))
    for (c in 2..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_SUBTITLE_BANNER))
    rowsXml.append("</row>")
    r++

    val headerRow = r
    rowsXml.append("""<row r="$r" ht="24" customHeight="1">""")
    headers.forEachIndexed { idx, h ->
      rowsXml.append(inlineStrCell(idx + 1, r, h, STYLE_HEADER))
    }
    rowsXml.append("</row>")
    r++

    val firstDataRow = r
    movements.forEach { mov ->
      val ts = when {
        mov.createdAtMillis > 0L -> mov.createdAtMillis
        mov.createdAt != null -> mov.createdAt.toDate().time
        else -> 0L
      }
      val dateStr = if (ts > 0L) fmt.format(Date(ts)) else "—"
      val projLabel = mov.projectName.ifBlank { projectsById[mov.projectId]?.name.orEmpty() }
      val destLabel = projLabel.ifBlank { mov.destinationDetail.ifBlank { mov.resolvedDestinationType.label } }
      val originLabel = if (mov.originType.isNotBlank()) {
        ProjectInventoryOrigin.fromRaw(mov.originType).shortBadge
      } else {
        "Bodega Central"
      }
      val affectsLabel = if (mov.affectWarehouseStock) "Sí" else "No (Solo proyecto)"

      val (textSt, centerSt, numSt) = when (mov.resolvedMovementType) {
        InventoryMovementType.INGRESO -> Triple(STYLE_GOOD_TEXT, STYLE_GOOD_CENTER, STYLE_GOOD_NUM)
        InventoryMovementType.EGRESO -> {
          if (mov.movementReason.equals(InventoryEgresoReason.VENTA.rawValue, ignoreCase = true)) {
            Triple(STYLE_INFO_TEXT, STYLE_INFO_CENTER, STYLE_INFO_NUM)
          } else {
            Triple(STYLE_WARN_TEXT, STYLE_WARN_CENTER, STYLE_WARN_NUM)
          }
        }
        InventoryMovementType.DEVOLUCION -> Triple(STYLE_INFO_TEXT, STYLE_INFO_CENTER, STYLE_INFO_NUM)
      }

      rowsXml.append("""<row r="$r" ht="21" customHeight="1">""")
      rowsXml.append(inlineStrCell(1, r, dateStr, STYLE_BODY_CENTER))
      rowsXml.append(inlineStrCell(2, r, mov.resolvedMovementType.label, centerSt))
      rowsXml.append(inlineStrCell(3, r, mov.resolvedReasonLabel, centerSt))
      rowsXml.append(inlineStrCell(4, r, originLabel, STYLE_BODY_CENTER))
      rowsXml.append(inlineStrCell(5, r, affectsLabel, if (mov.affectWarehouseStock) STYLE_BODY_CENTER else STYLE_WARN_CENTER))
      rowsXml.append(inlineStrCell(6, r, mov.itemName, STYLE_BODY_WRAP))
      rowsXml.append(inlineStrCell(7, r, mov.itemCode.ifBlank { "—" }, STYLE_BODY_CENTER))
      rowsXml.append(inlineStrCell(8, r, mov.brand.ifBlank { "—" }, STYLE_BODY_CENTER))
      rowsXml.append(numberCell(9, r, mov.quantity, numSt))
      rowsXml.append(inlineStrCell(10, r, mov.resolvedUnit.shortLabel, STYLE_BODY_CENTER))
      rowsXml.append(inlineStrCell(11, r, destLabel, textSt))
      rowsXml.append(inlineStrCell(12, r, mov.documentRef.ifBlank { "—" }, STYLE_BODY_CENTER))
      rowsXml.append(inlineStrCell(13, r, mov.counterparty.ifBlank { "—" }, STYLE_BODY_WRAP))
      rowsXml.append(inlineStrCell(14, r, mov.performedByName.ifBlank { mov.performedByEmail }, STYLE_BODY_WRAP))
      rowsXml.append(inlineStrCell(15, r, mov.notes, STYLE_BODY_WRAP))
      rowsXml.append("</row>")
      r++
    }

    if (movements.isNotEmpty()) {
      val lastDataRow = r - 1
      val sumFormula = "SUM(${cellRef(9, firstDataRow)}:${cellRef(9, lastDataRow)})"
      rowsXml.append("""<row r="$r" ht="22" customHeight="1">""")
      rowsXml.append(inlineStrCell(1, r, "TOTAL (${movements.size} movs)", STYLE_TOTAL_LABEL))
      for (c in 2..8) rowsXml.append(inlineStrCell(c, r, "", STYLE_TOTAL_LABEL))
      rowsXml.append(formulaNumberCell(9, r, sumFormula, movements.sumOf { it.quantity }, STYLE_TOTAL_NUM))
      for (c in 10..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_TOTAL_LABEL))
      rowsXml.append("</row>")
    }

    val colWidths = listOf(17, 13, 21, 16, 17, 28, 12, 15, 12, 10, 24, 16, 22, 20, 28)
    val merges = listOf("A1:${colLetters(colCount)}1", "A2:${colLetters(colCount)}2")
    return wrapWorksheetXml(
      rowsXml.toString(),
      colWidths,
      merges,
      freezeHeader = true,
      splitRow = headerRow,
      autoFilterRef = "A$headerRow:${colLetters(colCount)}${maxOf(headerRow, r)}",
    )
  }

  private fun buildProjectInventoryWorksheetXml(
    items: List<ProjectInventoryItem>,
    projectsById: Map<String, Project>,
    scopeLabel: String,
    generatedLabel: String,
  ): String {
    val rowsXml = StringBuilder()
    var r = 1
    val headers = listOf(
      "Proyecto", "Categoría", "Ítem / Material", "Código", "Marca",
      "Cantidad", "Unidad", "Origen", "N° Documento", "Proveedor / Origen",
      "Estado Físico", "Control", "Conciliado Bodega", "Actualizado por",
    )
    val colCount = headers.size

    rowsXml.append("""<row r="$r" ht="26" customHeight="1">""")
    rowsXml.append(inlineStrCell(1, r, "INVENTARIO EN PROYECTOS · CONTROL TERRENO", STYLE_TITLE_BANNER))
    for (c in 2..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_TITLE_BANNER))
    rowsXml.append("</row>")
    r++

    rowsXml.append("""<row r="$r" ht="19" customHeight="1">""")
    rowsXml.append(inlineStrCell(1, r, "Alcance: $scopeLabel · ${items.size} registros · $generatedLabel", STYLE_SUBTITLE_BANNER))
    for (c in 2..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_SUBTITLE_BANNER))
    rowsXml.append("</row>")
    r++

    val headerRow = r
    rowsXml.append("""<row r="$r" ht="24" customHeight="1">""")
    headers.forEachIndexed { idx, h ->
      rowsXml.append(inlineStrCell(idx + 1, r, h, STYLE_HEADER))
    }
    rowsXml.append("</row>")
    r++

    val firstDataRow = r
    items.forEach { item ->
      val pName = item.projectName.ifBlank { projectsById[item.projectId]?.name ?: item.projectId }
      val origin = item.resolvedOrigin
      val originStyle = when (origin) {
        ProjectInventoryOrigin.BODEGA_DESPACHO -> STYLE_GOOD_CENTER
        ProjectInventoryOrigin.BODEGA_SIN_DESCUENTO -> STYLE_WARN_CENTER
        ProjectInventoryOrigin.COMPRA_DIRECTA -> STYLE_INFO_CENTER
      }
      val recLabel = when {
        origin == ProjectInventoryOrigin.BODEGA_DESPACHO -> "Descontado al emitir"
        item.reconciledWithWarehouse -> "Sí · Conciliado"
        else -> "Pendiente conciliar"
      }
      val recStyle = when {
        origin == ProjectInventoryOrigin.BODEGA_DESPACHO || item.reconciledWithWarehouse -> STYLE_GOOD_CENTER
        else -> STYLE_WARN_CENTER
      }

      rowsXml.append("""<row r="$r" ht="21" customHeight="1">""")
      rowsXml.append(inlineStrCell(1, r, pName, STYLE_BODY_WRAP))
      rowsXml.append(inlineStrCell(2, r, item.resolvedCategory.shortLabel, STYLE_BODY_CENTER))
      rowsXml.append(inlineStrCell(3, r, item.name, STYLE_BODY_WRAP))
      rowsXml.append(inlineStrCell(4, r, item.code.ifBlank { "—" }, STYLE_BODY_CENTER))
      rowsXml.append(inlineStrCell(5, r, item.brand.ifBlank { "—" }, STYLE_BODY_CENTER))
      rowsXml.append(numberCell(6, r, item.quantity, STYLE_BODY_NUM))
      rowsXml.append(inlineStrCell(7, r, item.resolvedUnit.shortLabel, STYLE_BODY_CENTER))
      rowsXml.append(inlineStrCell(8, r, origin.shortBadge, originStyle))
      rowsXml.append(inlineStrCell(9, r, item.documentRef.ifBlank { "—" }, STYLE_BODY_CENTER))
      rowsXml.append(inlineStrCell(10, r, item.supplierName.ifBlank { "—" }, STYLE_BODY_WRAP))
      rowsXml.append(inlineStrCell(11, r, item.resolvedCondition?.label ?: "N/A", STYLE_BODY_CENTER))
      rowsXml.append(inlineStrCell(12, r, item.resolvedControlType.label, STYLE_BODY_CENTER))
      rowsXml.append(inlineStrCell(13, r, recLabel, recStyle))
      rowsXml.append(inlineStrCell(14, r, item.updatedByEmail.ifBlank { "—" }, STYLE_BODY_WRAP))
      rowsXml.append("</row>")
      r++
    }

    if (items.isNotEmpty()) {
      val lastDataRow = r - 1
      val sumFormula = "SUM(${cellRef(6, firstDataRow)}:${cellRef(6, lastDataRow)})"
      rowsXml.append("""<row r="$r" ht="22" customHeight="1">""")
      rowsXml.append(inlineStrCell(1, r, "TOTAL (${items.size} ítems)", STYLE_TOTAL_LABEL))
      for (c in 2..5) rowsXml.append(inlineStrCell(c, r, "", STYLE_TOTAL_LABEL))
      rowsXml.append(formulaNumberCell(6, r, sumFormula, items.sumOf { it.quantity }, STYLE_TOTAL_NUM))
      for (c in 7..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_TOTAL_LABEL))
      rowsXml.append("</row>")
    }

    val colWidths = listOf(24, 15, 30, 12, 15, 12, 10, 18, 16, 22, 14, 12, 20, 22)
    val merges = listOf("A1:${colLetters(colCount)}1", "A2:${colLetters(colCount)}2")
    return wrapWorksheetXml(
      rowsXml.toString(),
      colWidths,
      merges,
      freezeHeader = true,
      splitRow = headerRow,
      autoFilterRef = "A$headerRow:${colLetters(colCount)}${maxOf(headerRow, r)}",
    )
  }

  private fun buildConsumablesWorksheetXml(
    lists: List<ConsumableList>,
    projectsById: Map<String, Project>,
    scopeLabel: String,
    generatedLabel: String,
  ): String {
    val rowsXml = StringBuilder()
    var r = 1
    val headers = listOf(
      "Parque / Proyecto", "N° Turbina", "Planilla", "Modalidad",
      "Ítem #", "Descripción Material", "Unidad", "Fecha", "Cantidad",
      "Etapa / Parte (Proceso)", "Comentario", "Registrado por",
    )
    val colCount = headers.size

    rowsXml.append("""<row r="$r" ht="26" customHeight="1">""")
    rowsXml.append(inlineStrCell(1, r, "CONSUMOS DE MATERIALES · PLANILLAS DIARIAS", STYLE_TITLE_BANNER))
    for (c in 2..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_TITLE_BANNER))
    rowsXml.append("</row>")
    r++

    val totalLogsCount = lists.sumOf { l -> l.items.sumOf { it.logs.size } }
    rowsXml.append("""<row r="$r" ht="19" customHeight="1">""")
    rowsXml.append(inlineStrCell(1, r, "Alcance: $scopeLabel · ${lists.size} planilla(s) · $totalLogsCount registro(s) · $generatedLabel", STYLE_SUBTITLE_BANNER))
    for (c in 2..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_SUBTITLE_BANNER))
    rowsXml.append("</row>")
    r++

    val headerRow = r
    rowsXml.append("""<row r="$r" ht="24" customHeight="1">""")
    headers.forEachIndexed { idx, h ->
      rowsXml.append(inlineStrCell(idx + 1, r, h, STYLE_HEADER))
    }
    rowsXml.append("</row>")
    r++

    val firstDataRow = r
    var rowCount = 0
    var totalQty = 0.0

    lists.forEach { list ->
      val pName = list.projectName.ifBlank { projectsById[list.projectId]?.name ?: list.projectId }
      val modeLabel = if (list.draft) "Control en terreno" else "Descontado stock"
      val modeStyle = if (list.draft) STYLE_INFO_CENTER else STYLE_GOOD_CENTER

      list.items.sortedBy { it.seqOrder }.forEach { line ->
        val lineStagesLabel = line.resolvedAssignedStages.joinToString(" · ")
        if (line.logs.isEmpty()) {
          rowsXml.append("""<row r="$r" ht="20" customHeight="1">""")
          rowsXml.append(inlineStrCell(1, r, pName, STYLE_BODY_WRAP))
          rowsXml.append(inlineStrCell(2, r, list.turbineNumber.ifBlank { "—" }, STYLE_BODY_CENTER))
          rowsXml.append(inlineStrCell(3, r, list.name, STYLE_BODY_WRAP))
          rowsXml.append(inlineStrCell(4, r, modeLabel, modeStyle))
          rowsXml.append(integerCell(5, r, line.seqOrder, STYLE_BODY_CENTER))
          rowsXml.append(inlineStrCell(6, r, line.name, STYLE_BODY_WRAP))
          rowsXml.append(inlineStrCell(7, r, line.resolvedUnit.shortLabel, STYLE_BODY_CENTER))
          rowsXml.append(inlineStrCell(8, r, "Sin registros", STYLE_BODY_CENTER))
          rowsXml.append(numberCell(9, r, 0.0, STYLE_BODY_NUM))
          rowsXml.append(inlineStrCell(10, r, lineStagesLabel.ifBlank { "—" }, STYLE_BODY_CENTER))
          rowsXml.append(inlineStrCell(11, r, "", STYLE_BODY_WRAP))
          rowsXml.append(inlineStrCell(12, r, "—", STYLE_BODY_CENTER))
          rowsXml.append("</row>")
          r++
          rowCount++
        } else {
          line.logs.sortedByDescending { it.dateKey }.forEach { entry ->
            totalQty += entry.quantity.coerceAtLeast(0.0)
            val entryStageLabel = entry.processName.trim()
              .ifBlank { entry.resolvedAssignedLabels.joinToString(" · ") }
              .ifBlank { lineStagesLabel }
              .ifBlank { "General" }
            rowsXml.append("""<row r="$r" ht="21" customHeight="1">""")
            rowsXml.append(inlineStrCell(1, r, pName, STYLE_BODY_WRAP))
            rowsXml.append(inlineStrCell(2, r, list.turbineNumber.ifBlank { "—" }, STYLE_BODY_CENTER))
            rowsXml.append(inlineStrCell(3, r, list.name, STYLE_BODY_WRAP))
            rowsXml.append(inlineStrCell(4, r, modeLabel, modeStyle))
            rowsXml.append(integerCell(5, r, line.seqOrder, STYLE_BODY_CENTER))
            rowsXml.append(inlineStrCell(6, r, line.name, STYLE_BODY_WRAP))
            rowsXml.append(inlineStrCell(7, r, entry.resolvedUnit.shortLabel, STYLE_BODY_CENTER))
            rowsXml.append(inlineStrCell(8, r, entry.displayDate.ifBlank { entry.dateKey }, STYLE_BODY_CENTER))
            rowsXml.append(numberCell(9, r, entry.quantity, STYLE_GOOD_NUM))
            rowsXml.append(inlineStrCell(10, r, entryStageLabel, STYLE_BODY_CENTER))
            rowsXml.append(inlineStrCell(11, r, entry.note, STYLE_BODY_WRAP))
            rowsXml.append(inlineStrCell(12, r, entry.recordedByName.ifBlank { entry.recordedByEmail }, STYLE_BODY_WRAP))
            rowsXml.append("</row>")
            r++
            rowCount++
          }
        }
      }
    }

    if (rowCount > 0) {
      val lastDataRow = r - 1
      val sumFormula = "SUM(${cellRef(9, firstDataRow)}:${cellRef(9, lastDataRow)})"
      rowsXml.append("""<row r="$r" ht="22" customHeight="1">""")
      rowsXml.append(inlineStrCell(1, r, "TOTAL CONSUMIDO", STYLE_TOTAL_LABEL))
      for (c in 2..8) rowsXml.append(inlineStrCell(c, r, "", STYLE_TOTAL_LABEL))
      rowsXml.append(formulaNumberCell(9, r, sumFormula, totalQty, STYLE_TOTAL_NUM))
      for (c in 10..colCount) rowsXml.append(inlineStrCell(c, r, "", STYLE_TOTAL_LABEL))
      rowsXml.append("</row>")
    }

    val colWidths = listOf(24, 14, 22, 18, 8, 30, 10, 14, 12, 18, 28, 20)
    val merges = listOf("A1:${colLetters(colCount)}1", "A2:${colLetters(colCount)}2")
    return wrapWorksheetXml(
      rowsXml.toString(),
      colWidths,
      merges,
      freezeHeader = true,
      splitRow = headerRow,
      autoFilterRef = "A$headerRow:${colLetters(colCount)}${maxOf(headerRow, r)}",
    )
  }

  private fun wrapWorksheetXml(
    sheetRowsXml: String,
    colWidths: List<Int>,
    mergedRefs: List<String>,
    freezeHeader: Boolean,
    splitRow: Int = 3,
    autoFilterRef: String = "",
  ): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    append("""<sheetViews><sheetView workbookViewId="0">""")
    if (freezeHeader && splitRow > 0) {
      append("""<pane ySplit="$splitRow" topLeftCell="A${splitRow + 1}" activePane="bottomLeft" state="frozen"/>""")
    }
    append("""</sheetView></sheetViews>""")
    append("""<sheetFormatPr defaultRowHeight="20"/>""")
    append("<cols>")
    colWidths.forEachIndexed { idx, w ->
      val colIdx = idx + 1
      append("""<col min="$colIdx" max="$colIdx" width="$w" customWidth="1"/>""")
    }
    append("</cols>")
    append("<sheetData>$sheetRowsXml</sheetData>")
    if (autoFilterRef.isNotBlank()) {
      append("""<autoFilter ref="$autoFilterRef"/>""")
    }
    if (mergedRefs.isNotEmpty()) {
      append("""<mergeCells count="${mergedRefs.size}">""")
      mergedRefs.forEach { ref -> append("""<mergeCell ref="$ref"/>""") }
      append("</mergeCells>")
    }
    append("""<pageSetup orientation="landscape" paperSize="9"/>""")
    append("</worksheet>")
  }

  private fun uniqueSheetName(raw: String, usedLower: MutableSet<String>): String {
    val cleaned = raw
      .replace(Regex("[:\\\\/?*\\[\\]]"), " ")
      .replace(Regex("\\s+"), " ")
      .trim()
      .trim('\'')
      .take(31)
      .trimEnd('\'')
      .ifBlank { "Hoja" }
    var candidate = if (cleaned.equals("history", ignoreCase = true)) "Historial" else cleaned
    var counter = 2
    while (candidate.lowercase(Locale.ROOT) in usedLower) {
      val suffix = " ($counter)"
      counter++
      val base = cleaned.take(31 - suffix.length).trimEnd('\'')
      candidate = "$base$suffix".ifBlank { "Hoja$counter" }
    }
    usedLower.add(candidate.lowercase(Locale.ROOT))
    return candidate
  }

  private fun buildContentTypesXml(sheetCount: Int): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
    append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
    append("""<Default Extension="xml" ContentType="application/xml"/>""")
    append("""<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
    append("""<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-package.extended-properties+xml"/>""")
    append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
    append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
    for (i in 1..sheetCount) {
      append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
    }
    append("</Types>")
  }

  private fun buildRootRelsXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
      """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
      """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>""" +
      """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>""" +
      """</Relationships>"""

  private fun buildCorePropsXml(): String {
    val isoNow = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date())
    return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">""" +
      """<dc:creator>Avance WTG</dc:creator>""" +
      """<cp:lastModifiedBy>Avance WTG</cp:lastModifiedBy>""" +
      """<dcterms:created xsi:type="dcterms:W3CDTF">$isoNow</dcterms:created>""" +
      """<dcterms:modified xsi:type="dcterms:W3CDTF">$isoNow</dcterms:modified>""" +
      """</cp:coreProperties>"""
  }

  private fun buildAppPropsXml(sheets: List<SheetSpec>): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">""")
    append("""<Application>Microsoft Excel</Application><DocSecurity>0</DocSecurity><ScaleCrop>false</ScaleCrop>""")
    append("""<HeadingPairs><vt:vector size="2" baseType="variant"><vt:variant><vt:lpstr>Hojas de cálculo</vt:lpstr></vt:variant><vt:variant><vt:i4>${sheets.size}</vt:i4></vt:variant></vt:vector></HeadingPairs>""")
    append("""<TitlesOfParts><vt:vector size="${sheets.size}" baseType="lpstr">""")
    sheets.forEach { spec -> append("""<vt:lpstr>${escapeXml(spec.sheetName)}</vt:lpstr>""") }
    append("""</vt:vector></TitlesOfParts>""")
    append("""<LinksUpToDate>false</LinksUpToDate><SharedDoc>false</SharedDoc><HyperlinksChanged>false</HyperlinksChanged><AppVersion>16.0300</AppVersion>""")
    append("""</Properties>""")
  }

  private fun buildWorkbookXml(sheets: List<SheetSpec>): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
    append("""<bookViews><workbookView xWindow="0" yWindow="0" windowWidth="28800" windowHeight="17400"/></bookViews>""")
    append("<sheets>")
    sheets.forEachIndexed { idx, spec ->
      val sid = idx + 1
      append("""<sheet name="${escapeXml(spec.sheetName)}" sheetId="$sid" r:id="rId$sid"/>""")
    }
    append("</sheets>")
    append("""<calcPr calcId="191029" fullCalcOnLoad="1"/>""")
    append("</workbook>")
  }

  private fun buildWorkbookRelsXml(sheetCount: Int): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
    for (i in 1..sheetCount) {
      append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
    }
    append("""<Relationship Id="rId${sheetCount + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
    append("</Relationships>")
  }

  private fun buildStylesXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
      """<numFmts count="1"><numFmt numFmtId="164" formatCode="#,##0.##"/></numFmts>""" +
      """<fonts count="8">""" +
      """<font><sz val="10"/><color rgb="FF1A1C19"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="13"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
      """<font><i/><sz val="10"/><color rgb="FF1B4332"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10"/><color rgb="FF1B4332"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10"/><color rgb="FF795500"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10"/><color rgb="FF842029"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10"/><color rgb="FF084298"/><name val="Calibri"/></font>""" +
      """</fonts>""" +
      """<fills count="9">""" +
      """<fill><patternFill patternType="none"/></fill>""" +
      """<fill><patternFill patternType="gray125"/></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FF1B4332"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FF2D6A4F"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFD8F3DC"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFEBF7EE"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFFF1C7"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFF8D7DA"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFCFE2FF"/><bgColor indexed="64"/></patternFill></fill>""" +
      """</fills>""" +
      """<borders count="2">""" +
      """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
      """<border><left style="thin"><color rgb="FFCBD5CE"/></left><right style="thin"><color rgb="FFCBD5CE"/></right><top style="thin"><color rgb="FFCBD5CE"/></top><bottom style="thin"><color rgb="FFCBD5CE"/></bottom><diagonal/></border>""" +
      """</borders>""" +
      """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
      """<cellXfs count="26">""" +
      // 0: STYLE_BODY
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>""" +
      // 1: STYLE_BODY_WRAP
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>""" +
      // 2: STYLE_BODY_CENTER
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 3: STYLE_BODY_NUM
      """<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      // 4: STYLE_TITLE_BANNER
      """<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      // 5: STYLE_SUBTITLE_BANNER
      """<xf numFmtId="0" fontId="3" fillId="5" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      // 6: STYLE_HEADER
      """<xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 7: STYLE_KPI_LABEL
      """<xf numFmtId="0" fontId="4" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      // 8: STYLE_KPI_VALUE
      """<xf numFmtId="0" fontId="4" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 9: STYLE_KPI_NUM
      """<xf numFmtId="164" fontId="4" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      // 10: STYLE_TOTAL_LABEL
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>""" +
      // 11: STYLE_TOTAL_INT
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 12: STYLE_TOTAL_NUM
      """<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      // 13: STYLE_GOOD_TEXT
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>""" +
      // 14: STYLE_GOOD_CENTER
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 15: STYLE_GOOD_NUM
      """<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      // 16: STYLE_WARN_TEXT
      """<xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>""" +
      // 17: STYLE_WARN_CENTER
      """<xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 18: STYLE_WARN_NUM
      """<xf numFmtId="164" fontId="5" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      // 19: STYLE_DANGER_TEXT
      """<xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>""" +
      // 20: STYLE_DANGER_CENTER
      """<xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 21: STYLE_DANGER_NUM
      """<xf numFmtId="164" fontId="6" fillId="7" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      // 22: STYLE_INFO_TEXT
      """<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>""" +
      // 23: STYLE_INFO_CENTER
      """<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 24: STYLE_INFO_NUM
      """<xf numFmtId="164" fontId="7" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      // 25: STYLE_SECTION_HDR
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      """</cellXfs>""" +
      """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""" +
      """<dxfs count="0"/><tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>""" +
      """</styleSheet>"""

  private fun colLetters(col: Int): String {
    var n = col
    val letters = StringBuilder()
    while (n > 0) {
      val rem = (n - 1) % 26
      letters.append(('A'.code + rem).toChar())
      n = (n - 1) / 26
    }
    return letters.reverse().toString()
  }

  private fun cellRef(col: Int, row: Int): String = "${colLetters(col)}$row"

  private fun inlineStrCell(col: Int, row: Int, value: String, style: Int): String {
    val safeVal = escapeXml(value)
    val spaceAttr = if (safeVal.isNotEmpty()) """ xml:space="preserve"""" else ""
    return """<c r="${cellRef(col, row)}" s="$style" t="inlineStr"><is><t$spaceAttr>$safeVal</t></is></c>"""
  }

  private fun integerCell(col: Int, row: Int, value: Int, style: Int): String =
    """<c r="${cellRef(col, row)}" s="$style"><v>$value</v></c>"""

  private fun numberCell(col: Int, row: Int, value: Double, style: Int): String {
    val safe = if (value.isFinite()) value else 0.0
    val formatted = formatInventoryQuantity(safe)
    return """<c r="${cellRef(col, row)}" s="$style"><v>$formatted</v></c>"""
  }

  private fun formulaNumberCell(
    col: Int,
    row: Int,
    formula: String,
    cached: Double,
    style: Int,
  ): String {
    val safe = if (cached.isFinite()) cached else 0.0
    val formatted = formatInventoryQuantity(safe)
    return """<c r="${cellRef(col, row)}" s="$style"><f>${escapeXml(formula)}</f><v>$formatted</v></c>"""
  }

  private fun escapeXml(raw: String): String = buildString(raw.length + 8) {
    var i = 0
    while (i < raw.length) {
      val cp = raw.codePointAt(i)
      i += Character.charCount(cp)
      when (cp) {
        '&'.code -> append("&amp;")
        '<'.code -> append("&lt;")
        '>'.code -> append("&gt;")
        '"'.code -> append("&quot;")
        '\''.code -> append("&apos;")
        else -> {
          val validXmlChar = cp == 0x9 || cp == 0xA || cp == 0xD ||
            (cp in 0x20..0xD7FF) ||
            (cp in 0xE000..0xFFFD) ||
            (cp in 0x10000..0x10FFFF)
          if (validXmlChar) appendCodePoint(cp)
        }
      }
    }
  }

  private fun writeZipEntry(zip: ZipOutputStream, entryName: String, content: String) {
    zip.putNextEntry(ZipEntry(entryName))
    zip.write(content.toByteArray(Charsets.UTF_8))
    zip.closeEntry()
  }
}
