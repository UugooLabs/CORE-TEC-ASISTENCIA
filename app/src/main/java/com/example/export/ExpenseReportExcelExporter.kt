package com.example.export

import android.content.Context
import com.example.model.ExpenseCategory
import com.example.model.ExpenseDocumentType
import com.example.model.ExpenseReport
import com.example.model.formatIsoDateToDashDdMmYyyy
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToLong

object ExpenseReportExcelExporter {

  const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

  // Style indices matching buildStylesXml() — ADM-FO-04 v02 CORE-TEC Corporate Green
  private const val S_DEFAULT = 0
  private const val S_LOGO_BOX = 1
  private const val S_TITLE_GREEN = 2
  private const val S_DOC_META_BOX = 3
  private const val S_INSTRUCTION = 4
  private const val S_HEADER_LABEL = 5
  private const val S_INPUT_TEXT = 6
  private const val S_INPUT_CENTER = 7
  private const val S_INPUT_CLP = 8
  private const val S_RENDICION_NUM = 9
  private const val S_RENDICION_NOTE = 10
  private const val S_SECTION_TITLE = 11
  private const val S_TABLE_HEADER = 12
  private const val S_EXAMPLE_CENTER = 13
  private const val S_EXAMPLE_TEXT = 14
  private const val S_EXAMPLE_CLP = 15
  private const val S_ROW_INDEX = 16
  private const val S_TOTAL_LABEL = 17
  private const val S_TOTAL_CLP = 18
  private const val S_SUBTOTAL_LABEL = 19
  private const val S_SUBTOTAL_CLP = 20
  private const val S_SUBTOTAL_INT = 21
  private const val S_CAT_HEADER_LEFT = 22
  private const val S_CAT_HEADER_RIGHT = 23
  private const val S_CAT_LABEL = 24
  private const val S_CAT_CLP = 25
  private const val S_CHECK_OK = 26
  private const val S_SIGN_LINE = 27
  private const val S_FOOTER = 28
  private const val S_PLAIN_WHITE = 29

  fun defaultExportFileName(report: ExpenseReport, rendicionNumberOverride: String = ""): String {
    val renNum = rendicionNumberOverride.trim()
      .ifBlank { report.rendicionNumber.trim() }
      .replace(Regex("[^A-Za-z0-9-]+"), "")
      .take(24)
    val workerSlug = report.workerName.trim()
      .replace(Regex("[^A-Za-z0-9]+"), "_")
      .trim('_')
      .take(24)
      .ifBlank { "Trabajador" }
    if (renNum.isNotBlank()) {
      return "ADM-FO-04_${renNum}_$workerSlug.xlsx"
    }
    val dateSlug = report.submissionDate.trim()
      .replace(Regex("[^0-9]+"), "")
      .take(8)
      .ifBlank { SimpleDateFormat("yyyyMMdd", Locale.US).format(Date()) }
    return "ADM-FO-04_Rendicion_${workerSlug}_$dateSlug.xlsx"
  }

  fun writeWorkbookToCache(
    context: Context,
    report: ExpenseReport,
    signaturePngBytes: ByteArray? = null,
    supervisorSignaturePngBytes: ByteArray? = null,
    financeSignaturePngBytes: ByteArray? = null,
    authorizationStatus: String = "",
    authorizationDateIso: String = "",
    authorizationComment: String = "",
    approverName: String = "",
    rendicionNumberOverride: String = "",
    fileName: String = defaultExportFileName(report, rendicionNumberOverride),
  ): File {
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val outFile = File(exportsDir, fileName)
    val effectiveReport = if (rendicionNumberOverride.isNotBlank()) {
      report.copy(rendicionNumber = rendicionNumberOverride.trim())
    } else {
      report
    }
    val bytes = buildWorkbookBytes(
      report = effectiveReport,
      signaturePngBytes = if (effectiveReport.includeSignature) signaturePngBytes else null,
      supervisorSignaturePngBytes = supervisorSignaturePngBytes,
      financeSignaturePngBytes = financeSignaturePngBytes,
      authorizationStatus = authorizationStatus,
      authorizationDateIso = authorizationDateIso,
      authorizationComment = authorizationComment,
      approverName = approverName,
    )
    outFile.writeBytes(bytes)
    return outFile
  }

  fun decodePngDataUrl(dataUrl: String?): ByteArray? {
    val raw = dataUrl?.trim().orEmpty()
    if (!raw.startsWith("data:image/png;base64,", ignoreCase = true)) return null
    val b64 = raw.substringAfter("base64,", "").trim()
    if (b64.isEmpty()) return null
    val bytes = decodeBase64Pure(b64) ?: return null
    if (bytes.size < 8 ||
      bytes[0] != 0x89.toByte() ||
      bytes[1] != 0x50.toByte() ||
      bytes[2] != 0x4E.toByte() ||
      bytes[3] != 0x47.toByte()
    ) {
      return null
    }
    return bytes
  }

  private fun isValidPng(bytes: ByteArray?): Boolean =
    bytes != null &&
      bytes.size >= 8 &&
      bytes[0] == 0x89.toByte() &&
      bytes[1] == 0x50.toByte() &&
      bytes[2] == 0x4E.toByte() &&
      bytes[3] == 0x47.toByte()

  private data class EmbeddedPic(
    val rId: String,
    val mediaFileName: String,
    val picId: Int,
    val picName: String,
    val fromCol0: Int,
    val fromColOff: Long,
    val fromRow0: Int,
    val fromRowOff: Long,
    val toCol0: Int,
    val toColOff: Long,
    val toRow0: Int,
    val toRowOff: Long,
    val extCx: Long,
    val extCy: Long,
    val pngBytes: ByteArray,
  )

  fun buildWorkbookBytes(
    report: ExpenseReport,
    signaturePngBytes: ByteArray? = null,
    supervisorSignaturePngBytes: ByteArray? = null,
    financeSignaturePngBytes: ByteArray? = null,
    authorizationStatus: String = "",
    authorizationDateIso: String = "",
    authorizationComment: String = "",
    approverName: String = "",
    rendicionNumberOverride: String = "",
  ): ByteArray {
    val logoBytes = CoreTecLogoAsset.LOGO_PNG_BYTES?.takeIf { isValidPng(it) }
    val validWorkerSigBytes = signaturePngBytes?.takeIf { isValidPng(it) }
    val validSupSigBytes = supervisorSignaturePngBytes?.takeIf { isValidPng(it) }
    val validFinSigBytes = financeSignaturePngBytes?.takeIf { isValidPng(it) }

    val effectiveRendicionNumber = rendicionNumberOverride.trim()
      .ifBlank { report.rendicionNumber.trim() }

    val rowCount = maxOf(25, report.items.size)
    val firstItemRow = 12
    val lastItemRow = firstItemRow + rowCount - 1
    val rowTotal = lastItemRow + 1
    val rowAdvance = lastItemRow + 2
    val rowDiff = lastItemRow + 3
    val rowDocCount = lastItemRow + 4
    val rowSpacerCat = lastItemRow + 5
    val rowCatHeader = lastItemRow + 6
    val rowCatFirst = rowCatHeader + 1
    val rowCatLast = rowCatFirst + ExpenseCategory.entries.size - 1
    val rowCatTotal = rowCatLast + 1
    val rowCatCheck = rowCatLast + 2
    val rowSigStart = rowCatCheck + 1
    val rowSigEnd = rowCatCheck + 3
    val rowSignLine = rowCatCheck + 4
    val rowFooter = rowCatCheck + 5

    val embeddedPics = buildList {
      var idx = 1
      if (logoBytes != null) {
        add(
          EmbeddedPic(
            rId = "rId$idx",
            mediaFileName = "image$idx.png",
            picId = idx + 1,
            picName = "LogoCoreTec",
            fromCol0 = 0,
            fromColOff = 260000L,
            fromRow0 = 0,
            fromRowOff = 38100L,
            toCol0 = 2,
            toColOff = 0L,
            toRow0 = 1,
            toRowOff = 0L,
            extCx = 660000L,
            extCy = 610000L,
            pngBytes = logoBytes,
          )
        )
        idx += 1
      }
      if (report.includeSignature && validWorkerSigBytes != null) {
        add(
          EmbeddedPic(
            rId = "rId$idx",
            mediaFileName = "image$idx.png",
            picId = idx + 1,
            picName = "FirmaTrabajador",
            fromCol0 = 0,
            fromColOff = 95250L,
            fromRow0 = rowSigStart - 1,
            fromRowOff = 19050L,
            toCol0 = 3,
            toColOff = 0L,
            toRow0 = rowSignLine - 1,
            toRowOff = 0L,
            extCx = 1905000L,
            extCy = 685800L,
            pngBytes = validWorkerSigBytes,
          )
        )
        idx += 1
      }
      if (validSupSigBytes != null) {
        add(
          EmbeddedPic(
            rId = "rId$idx",
            mediaFileName = "image$idx.png",
            picId = idx + 1,
            picName = "FirmaSupervisor",
            fromCol0 = 4,
            fromColOff = 95250L,
            fromRow0 = rowSigStart - 1,
            fromRowOff = 19050L,
            toCol0 = 6,
            toColOff = 0L,
            toRow0 = rowSignLine - 1,
            toRowOff = 0L,
            extCx = 1905000L,
            extCy = 685800L,
            pngBytes = validSupSigBytes,
          )
        )
        idx += 1
      }
      if (validFinSigBytes != null) {
        add(
          EmbeddedPic(
            rId = "rId$idx",
            mediaFileName = "image$idx.png",
            picId = idx + 1,
            picName = "FirmaFinanzas",
            fromCol0 = 7,
            fromColOff = 95250L,
            fromRow0 = rowSigStart - 1,
            fromRowOff = 19050L,
            toCol0 = 9,
            toColOff = 0L,
            toRow0 = rowSignLine - 1,
            toRowOff = 0L,
            extCx = 1905000L,
            extCy = 685800L,
            pngBytes = validFinSigBytes,
          )
        )
      }
    }
    val hasDrawing = embeddedPics.isNotEmpty()

    val sheetXml = buildWorksheetXml(
      report = report,
      effectiveRendicionNumber = effectiveRendicionNumber,
      hasLogo = logoBytes != null,
      rowCount = rowCount,
      firstItemRow = firstItemRow,
      lastItemRow = lastItemRow,
      rowTotal = rowTotal,
      rowAdvance = rowAdvance,
      rowDiff = rowDiff,
      rowDocCount = rowDocCount,
      rowSpacerCat = rowSpacerCat,
      rowCatHeader = rowCatHeader,
      rowCatFirst = rowCatFirst,
      rowCatLast = rowCatLast,
      rowCatTotal = rowCatTotal,
      rowCatCheck = rowCatCheck,
      rowSigStart = rowSigStart,
      rowSigEnd = rowSigEnd,
      rowSignLine = rowSignLine,
      rowFooter = rowFooter,
      hasDrawing = hasDrawing,
      hasFinanceSignature = validFinSigBytes != null,
      authorizationStatus = authorizationStatus,
      authorizationDateIso = authorizationDateIso,
      authorizationComment = authorizationComment,
      approverName = approverName,
    )

    val out = ByteArrayOutputStream()
    ZipOutputStream(out).use { zip ->
      writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml(hasDrawing))
      writeZipEntry(zip, "_rels/.rels", buildRootRelsXml())
      writeZipEntry(zip, "docProps/core.xml", buildCorePropsXml())
      writeZipEntry(zip, "docProps/app.xml", buildAppPropsXml())
      writeZipEntry(zip, "xl/workbook.xml", buildWorkbookXml())
      writeZipEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml())
      writeZipEntry(zip, "xl/styles.xml", buildStylesXml())
      writeZipEntry(zip, "xl/worksheets/sheet1.xml", sheetXml)
      if (embeddedPics.isNotEmpty()) {
        writeZipEntry(zip, "xl/worksheets/_rels/sheet1.xml.rels", buildSheetRelsXml())
        writeZipEntry(zip, "xl/drawings/drawing1.xml", buildDrawingXml(embeddedPics))
        writeZipEntry(zip, "xl/drawings/_rels/drawing1.xml.rels", buildDrawingRelsXml(embeddedPics))
        embeddedPics.forEach { pic ->
          writeZipBytes(zip, "xl/media/${pic.mediaFileName}", pic.pngBytes)
        }
      }
    }
    return out.toByteArray()
  }

  private fun buildWorksheetXml(
    report: ExpenseReport,
    effectiveRendicionNumber: String,
    hasLogo: Boolean,
    rowCount: Int,
    firstItemRow: Int,
    lastItemRow: Int,
    rowTotal: Int,
    rowAdvance: Int,
    rowDiff: Int,
    rowDocCount: Int,
    rowSpacerCat: Int,
    rowCatHeader: Int,
    rowCatFirst: Int,
    rowCatLast: Int,
    rowCatTotal: Int,
    rowCatCheck: Int,
    rowSigStart: Int,
    rowSigEnd: Int,
    rowSignLine: Int,
    rowFooter: Int,
    hasDrawing: Boolean,
    hasFinanceSignature: Boolean = false,
    authorizationStatus: String = "",
    authorizationDateIso: String = "",
    authorizationComment: String = "",
    approverName: String = "",
  ): String {
    val merges = mutableListOf<String>()
    val rows = StringBuilder()

    // Row 1: Official 3-column CORE-TEC ADM-FO-04 v02 header block
    merges += "A1:B1"
    merges += "C1:G1"
    merges += "H1:I1"
    rows.append("""<row r="1" ht="52" customHeight="1">""")
    rows.append(inlineStrCell(1, 1, if (hasLogo) "" else "CORE-TEC", S_LOGO_BOX))
    rows.append(emptyStyledCell(2, 1, S_LOGO_BOX))
    rows.append(inlineStrCell(3, 1, "PLANILLA DE RENDICIÓN DE BOLETAS", S_TITLE_GREEN))
    for (c in 4..7) rows.append(emptyStyledCell(c, 1, S_TITLE_GREEN))
    rows.append(inlineStrCell(8, 1, "Versión: 02\nCódigo: ADM-FO-04\nClasificación: Reservado", S_DOC_META_BOX))
    rows.append(emptyStyledCell(9, 1, S_DOC_META_BOX))
    rows.append("</row>")

    // Row 2: Official ADM-PR-02 instructions
    merges += "A2:I2"
    rows.append("""<row r="2" ht="30" customHeight="1">""")
    rows.append(
      inlineStrCell(
        1,
        2,
        "Complete solo las celdas con fondo amarillo (texto azul). Los totales se calculan solos. Un documento tributario por fila. Firme la planilla, guárdela en PDF y envíela al supervisor del proyecto junto con un PDF con todos los documentos tributarios, en el orden de las filas, a más tardar el día 03 del mes siguiente (ADM-PR-02).",
        S_INSTRUCTION,
      )
    )
    for (c in 2..9) rows.append(emptyStyledCell(c, 2, S_INSTRUCTION))
    rows.append("</row>")

    // Row 3: N° de rendición (correlative REN-AAAA-NNN assigned by Contabilidad)
    merges += "A3:B3"
    merges += "C3:E3"
    merges += "F3:I3"
    rows.append("""<row r="3" ht="22" customHeight="1">""")
    rows.append(inlineStrCell(1, 3, "N° de rendición", S_HEADER_LABEL))
    rows.append(emptyStyledCell(2, 3, S_HEADER_LABEL))
    rows.append(
      inlineStrCell(
        3,
        3,
        effectiveRendicionNumber.ifBlank { "Pendiente (asigna Contabilidad)" },
        S_RENDICION_NUM,
      )
    )
    rows.append(emptyStyledCell(4, 3, S_RENDICION_NUM))
    rows.append(emptyStyledCell(5, 3, S_RENDICION_NUM))
    rows.append(
      inlineStrCell(
        6,
        3,
        "Formato REN-AAAA-NNN. Lo asigna Contabilidad al recibir la rendición y lo registra en ADM-FO-05.",
        S_RENDICION_NOTE,
      )
    )
    for (c in 7..9) rows.append(emptyStyledCell(c, 3, S_RENDICION_NOTE))
    rows.append("</row>")

    // Header info rows 4..7
    fun appendHeaderPairRow(
      rowNum: Int,
      leftLabel: String,
      leftValue: String,
      rightLabel: String,
      rightValue: String,
      rightIsCurrency: Boolean = false,
      rightCurrencyAmount: Double = 0.0,
    ) {
      merges += "A$rowNum:B$rowNum"
      merges += "C$rowNum:E$rowNum"
      merges += "G$rowNum:I$rowNum"
      rows.append("""<row r="$rowNum" ht="23" customHeight="1">""")
      rows.append(inlineStrCell(1, rowNum, leftLabel, S_HEADER_LABEL))
      rows.append(emptyStyledCell(2, rowNum, S_HEADER_LABEL))
      rows.append(inlineStrCell(3, rowNum, leftValue, S_INPUT_TEXT))
      rows.append(emptyStyledCell(4, rowNum, S_INPUT_TEXT))
      rows.append(emptyStyledCell(5, rowNum, S_INPUT_TEXT))
      rows.append(inlineStrCell(6, rowNum, rightLabel, S_HEADER_LABEL))
      if (rightIsCurrency) {
        rows.append(numberCell(7, rowNum, rightCurrencyAmount, S_INPUT_CLP))
        rows.append(emptyStyledCell(8, rowNum, S_INPUT_CLP))
        rows.append(emptyStyledCell(9, rowNum, S_INPUT_CLP))
      } else {
        rows.append(inlineStrCell(7, rowNum, rightValue, S_INPUT_TEXT))
        rows.append(emptyStyledCell(8, rowNum, S_INPUT_TEXT))
        rows.append(emptyStyledCell(9, rowNum, S_INPUT_TEXT))
      }
      rows.append("</row>")
    }

    appendHeaderPairRow(
      rowNum = 4,
      leftLabel = "Nombre del trabajador",
      leftValue = report.workerName.trim(),
      rightLabel = "RUT",
      rightValue = report.workerRut.trim(),
    )
    appendHeaderPairRow(
      rowNum = 5,
      leftLabel = "Cargo",
      leftValue = report.workerRole.trim(),
      rightLabel = "Proyecto / Centro de costo",
      rightValue = report.projectName.trim(),
    )
    appendHeaderPairRow(
      rowNum = 6,
      leftLabel = "Período desde",
      leftValue = formatIsoDateToDashDdMmYyyy(report.periodFrom),
      rightLabel = "Período hasta",
      rightValue = formatIsoDateToDashDdMmYyyy(report.periodTo),
    )
    appendHeaderPairRow(
      rowNum = 7,
      leftLabel = "Fecha de rendición",
      leftValue = formatIsoDateToDashDdMmYyyy(report.submissionDate),
      rightLabel = "Anticipo / fondo recibido ($)",
      rightValue = "",
      rightIsCurrency = true,
      rightCurrencyAmount = report.advanceAmount.coerceAtLeast(0.0),
    )

    // Row 8: Spacer
    rows.append("""<row r="8" ht="10" customHeight="1"/>""")

    // Row 9: Section title
    merges += "A9:I9"
    rows.append("""<row r="9" ht="20" customHeight="1">""")
    rows.append(
      inlineStrCell(
        1,
        9,
        "DETALLE DE DOCUMENTOS  (la fila gris es solo un ejemplo y no se suma)",
        S_SECTION_TITLE,
      )
    )
    rows.append("</row>")

    // Row 10: Forest-green detail table header
    val headers = listOf(
      "N°",
      "Fecha",
      "Tipo de documento",
      "N° de documento",
      "Proveedor / Comercio",
      "Categoría",
      "Descripción / Motivo del gasto",
      "Monto ($)",
      "¿Adjunta respaldo?",
    )
    rows.append("""<row r="10" ht="26" customHeight="1">""")
    headers.forEachIndexed { idx, title ->
      rows.append(inlineStrCell(idx + 1, 10, title, S_TABLE_HEADER))
    }
    rows.append("</row>")

    // Row 11: Gray example row (excluded from SUM)
    rows.append("""<row r="11" ht="20" customHeight="1">""")
    rows.append(inlineStrCell(1, 11, "Ej.", S_EXAMPLE_CENTER))
    rows.append(inlineStrCell(2, 11, "18-11-2026", S_EXAMPLE_CENTER))
    rows.append(inlineStrCell(3, 11, "Boleta", S_EXAMPLE_CENTER))
    rows.append(inlineStrCell(4, 11, "123456", S_EXAMPLE_CENTER))
    rows.append(inlineStrCell(5, 11, "Copec Ruta 5 Sur", S_EXAMPLE_TEXT))
    rows.append(inlineStrCell(6, 11, "Combustible", S_EXAMPLE_TEXT))
    rows.append(inlineStrCell(7, 11, "Combustible camioneta, traslado a faena", S_EXAMPLE_TEXT))
    rows.append(numberCell(8, 11, 45000.0, S_EXAMPLE_CLP))
    rows.append(inlineStrCell(9, 11, "Sí", S_EXAMPLE_CENTER))
    rows.append("</row>")

    // Rows 12..(11+rowCount): Detail input rows
    for (idx in 0 until rowCount) {
      val rowNum = firstItemRow + idx
      val item = report.items.getOrNull(idx)
      rows.append("""<row r="$rowNum" ht="20" customHeight="1">""")
      rows.append(integerCell(1, rowNum, idx + 1, S_ROW_INDEX))
      if (item != null) {
        rows.append(inlineStrCell(2, rowNum, formatIsoDateToDashDdMmYyyy(item.date), S_INPUT_CENTER))
        rows.append(inlineStrCell(3, rowNum, item.resolvedDocType.label, S_INPUT_CENTER))
        rows.append(inlineStrCell(4, rowNum, item.docNumber.trim(), S_INPUT_CENTER))
        rows.append(inlineStrCell(5, rowNum, item.vendor.trim(), S_INPUT_TEXT))
        rows.append(inlineStrCell(6, rowNum, item.resolvedCategory.label, S_INPUT_TEXT))
        rows.append(inlineStrCell(7, rowNum, item.description.trim(), S_INPUT_TEXT))
        rows.append(numberCell(8, rowNum, item.amount.coerceAtLeast(0.0), S_INPUT_CLP))
        rows.append(inlineStrCell(9, rowNum, if (item.hasReceipt) "Sí" else "No", S_INPUT_CENTER))
      } else {
        rows.append(emptyStyledCell(2, rowNum, S_INPUT_CENTER))
        rows.append(emptyStyledCell(3, rowNum, S_INPUT_CENTER))
        rows.append(emptyStyledCell(4, rowNum, S_INPUT_CENTER))
        rows.append(emptyStyledCell(5, rowNum, S_INPUT_TEXT))
        rows.append(emptyStyledCell(6, rowNum, S_INPUT_TEXT))
        rows.append(emptyStyledCell(7, rowNum, S_INPUT_TEXT))
        rows.append(emptyStyledCell(8, rowNum, S_INPUT_CLP))
        rows.append(emptyStyledCell(9, rowNum, S_INPUT_CENTER))
      }
      rows.append("</row>")
    }

    val totalAmount = report.computedTotal
    val advanceAmount = report.advanceAmount.coerceAtLeast(0.0)
    val diffAmount = totalAmount - advanceAmount
    val docCount = report.items.size
    val catTotals = report.categoryTotals()
    val sumCatTotals = catTotals.values.sum()

    // Row: TOTAL RENDIDO
    merges += "A$rowTotal:G$rowTotal"
    merges += "H$rowTotal:I$rowTotal"
    rows.append("""<row r="$rowTotal" ht="22" customHeight="1">""")
    rows.append(inlineStrCell(1, rowTotal, "TOTAL RENDIDO", S_TOTAL_LABEL))
    for (c in 2..7) rows.append(emptyStyledCell(c, rowTotal, S_TOTAL_LABEL))
    rows.append(formulaNumberCell(8, rowTotal, "SUM(H$firstItemRow:H$lastItemRow)", totalAmount, S_TOTAL_CLP))
    rows.append(emptyStyledCell(9, rowTotal, S_TOTAL_CLP))
    rows.append("</row>")

    // Row: Anticipo / fondo recibido
    merges += "A$rowAdvance:G$rowAdvance"
    merges += "H$rowAdvance:I$rowAdvance"
    rows.append("""<row r="$rowAdvance" ht="20" customHeight="1">""")
    rows.append(inlineStrCell(1, rowAdvance, "Anticipo / fondo recibido", S_SUBTOTAL_LABEL))
    for (c in 2..7) rows.append(emptyStyledCell(c, rowAdvance, S_SUBTOTAL_LABEL))
    rows.append(formulaNumberCell(8, rowAdvance, "G7", advanceAmount, S_SUBTOTAL_CLP))
    rows.append(emptyStyledCell(9, rowAdvance, S_SUBTOTAL_CLP))
    rows.append("</row>")

    // Row: Diferencia
    merges += "A$rowDiff:G$rowDiff"
    merges += "H$rowDiff:I$rowDiff"
    rows.append("""<row r="$rowDiff" ht="22" customHeight="1">""")
    rows.append(
      formulaStringCell(
        col = 1,
        row = rowDiff,
        formula = """IF(ROUND(H$rowTotal,0)=ROUND(H$rowAdvance,0),"Sin diferencia",IF(H$rowTotal>H$rowAdvance,"Saldo a reembolsar al trabajador","Saldo a devolver por el trabajador"))""",
        cached = report.differenceLabel,
        style = S_TOTAL_LABEL,
      )
    )
    for (c in 2..7) rows.append(emptyStyledCell(c, rowDiff, S_TOTAL_LABEL))
    rows.append(formulaNumberCell(8, rowDiff, "H$rowTotal-H$rowAdvance", diffAmount, S_TOTAL_CLP))
    rows.append(emptyStyledCell(9, rowDiff, S_TOTAL_CLP))
    rows.append("</row>")

    // Row: N° de documentos rendidos
    merges += "A$rowDocCount:G$rowDocCount"
    merges += "H$rowDocCount:I$rowDocCount"
    rows.append("""<row r="$rowDocCount" ht="20" customHeight="1">""")
    rows.append(inlineStrCell(1, rowDocCount, "N° de documentos rendidos", S_SUBTOTAL_LABEL))
    for (c in 2..7) rows.append(emptyStyledCell(c, rowDocCount, S_SUBTOTAL_LABEL))
    rows.append(formulaIntCell(8, rowDocCount, "COUNT(H$firstItemRow:H$lastItemRow)", docCount, S_SUBTOTAL_INT))
    rows.append(emptyStyledCell(9, rowDocCount, S_SUBTOTAL_INT))
    rows.append("</row>")

    // Spacer
    rows.append("""<row r="$rowSpacerCat" ht="10" customHeight="1"/>""")

    // Row: RESUMEN POR CATEGORÍA header
    merges += "A$rowCatHeader:G$rowCatHeader"
    merges += "H$rowCatHeader:I$rowCatHeader"
    rows.append("""<row r="$rowCatHeader" ht="22" customHeight="1">""")
    rows.append(inlineStrCell(1, rowCatHeader, "RESUMEN POR CATEGORÍA", S_CAT_HEADER_LEFT))
    for (c in 2..7) rows.append(emptyStyledCell(c, rowCatHeader, S_CAT_HEADER_LEFT))
    rows.append(inlineStrCell(8, rowCatHeader, "Monto ($)", S_CAT_HEADER_RIGHT))
    rows.append(emptyStyledCell(9, rowCatHeader, S_CAT_HEADER_RIGHT))
    rows.append("</row>")

    // 8 Category rows
    ExpenseCategory.entries.forEachIndexed { idx, category ->
      val r = rowCatFirst + idx
      merges += "A$r:G$r"
      merges += "H$r:I$r"
      val catSum = catTotals[category] ?: 0.0
      rows.append("""<row r="$r" ht="20" customHeight="1">""")
      rows.append(inlineStrCell(1, r, category.label, S_CAT_LABEL))
      for (c in 2..7) rows.append(emptyStyledCell(c, r, S_CAT_LABEL))
      rows.append(
        formulaNumberCell(
          col = 8,
          row = r,
          formula = """SUMIF(${'$'}F${'$'}$firstItemRow:${'$'}F${'$'}$lastItemRow,A$r,${'$'}H${'$'}$firstItemRow:${'$'}H${'$'}$lastItemRow)""",
          cached = catSum,
          style = S_CAT_CLP,
        )
      )
      rows.append(emptyStyledCell(9, r, S_CAT_CLP))
      rows.append("</row>")
    }

    // Row: Total por categorías
    merges += "A$rowCatTotal:G$rowCatTotal"
    merges += "H$rowCatTotal:I$rowCatTotal"
    rows.append("""<row r="$rowCatTotal" ht="22" customHeight="1">""")
    rows.append(inlineStrCell(1, rowCatTotal, "Total por categorías (debe coincidir con el total rendido)", S_TOTAL_LABEL))
    for (c in 2..7) rows.append(emptyStyledCell(c, rowCatTotal, S_TOTAL_LABEL))
    rows.append(formulaNumberCell(8, rowCatTotal, "SUM(H$rowCatFirst:H$rowCatLast)", sumCatTotals, S_TOTAL_CLP))
    rows.append(emptyStyledCell(9, rowCatTotal, S_TOTAL_CLP))
    rows.append("</row>")

    // Row: Cuadratura check
    merges += "A$rowCatCheck:I$rowCatCheck"
    val matches = sumCatTotals.roundToLong() == totalAmount.roundToLong()
    val checkCached = if (matches) "✔ Cuadra con el total rendido" else "⚠ Revisar diferencia en categorías"
    rows.append("""<row r="$rowCatCheck" ht="20" customHeight="1">""")
    rows.append(
      formulaStringCell(
        col = 1,
        row = rowCatCheck,
        formula = """IF(ROUND(H$rowCatTotal,0)=ROUND(H$rowTotal,0),"✔ Cuadra con el total rendido","⚠ Revisar diferencia en categorías")""",
        cached = checkCached,
        style = S_CHECK_OK,
      )
    )
    rows.append("</row>")

    // Signature vertical space (3 rows)
    for (r in rowSigStart..rowSigEnd) {
      rows.append("""<row r="$r" ht="20" customHeight="1"/>""")
    }

    // Row: Signature lines
    merges += "A$rowSignLine:C$rowSignLine"
    merges += "E$rowSignLine:F$rowSignLine"
    merges += "H$rowSignLine:I$rowSignLine"
    rows.append("""<row r="$rowSignLine" ht="22" customHeight="1">""")
    rows.append(inlineStrCell(1, rowSignLine, "Firma del trabajador", S_SIGN_LINE))
    rows.append(emptyStyledCell(2, rowSignLine, S_SIGN_LINE))
    rows.append(emptyStyledCell(3, rowSignLine, S_SIGN_LINE))
    rows.append(emptyStyledCell(4, rowSignLine, S_PLAIN_WHITE))
    rows.append(inlineStrCell(5, rowSignLine, "V°B° Supervisor del proyecto", S_SIGN_LINE))
    rows.append(emptyStyledCell(6, rowSignLine, S_SIGN_LINE))
    rows.append(emptyStyledCell(7, rowSignLine, S_PLAIN_WHITE))
    rows.append(
      inlineStrCell(
        8,
        rowSignLine,
        if (hasFinanceSignature) "Finanzas / Contabilidad" else "Recepción Contabilidad",
        S_SIGN_LINE,
      )
    )
    rows.append(emptyStyledCell(9, rowSignLine, S_SIGN_LINE))
    rows.append("</row>")

    // Row: Reception date & status checkboxes
    val normAuthStatus = authorizationStatus.trim().uppercase(Locale.ROOT)
    val isObservedStatus = normAuthStatus == "OBSERVADA" || normAuthStatus == "OBSERVADA_CONTABILIDAD"
    val isRejectedStatus = normAuthStatus == "RECHAZADA" || normAuthStatus.startsWith("RECHAZADA_")
    val isApprovedStatus = effectiveRendicionNumber.isNotBlank() ||
      normAuthStatus == "APROBADA" ||
      normAuthStatus.startsWith("APROBADA_") ||
      normAuthStatus == "CONTABILIZADA_APROBADA" ||
      normAuthStatus == "ENVIADA_A_FINANZAS" ||
      normAuthStatus == "ENVIADA_A_CONTABILIDAD"
    val boxAprobada = if (isApprovedStatus && !isObservedStatus && !isRejectedStatus) "☑" else "☐"
    val boxObservada = if (isObservedStatus) "☑" else "☐"
    val boxRechazada = if (isRejectedStatus) "☑" else "☐"
    val rawFormattedAuthDate = formatIsoDateToDashDdMmYyyy(authorizationDateIso)
    val authDateText = if (rawFormattedAuthDate.contains("-")) {
      rawFormattedAuthDate.replace("-", " / ")
    } else {
      "____ / ____ / ________"
    }
    merges += "A$rowFooter:I$rowFooter"
    rows.append("""<row r="$rowFooter" ht="22" customHeight="1">""")
    rows.append(
      inlineStrCell(
        1,
        rowFooter,
        "Fecha de recepción: $authDateText        Estado:  $boxAprobada Aprobada   $boxObservada Observada   $boxRechazada Rechazada",
        S_FOOTER,
      )
    )
    rows.append("</row>")

    val cleanComment = authorizationComment.trim()
    if ((isObservedStatus || isRejectedStatus) && cleanComment.isNotEmpty()) {
      val rowComment = rowFooter + 1
      val reviewerSuffix = approverName.trim().takeIf { it.isNotEmpty() }?.let { " ($it)" }.orEmpty()
      merges += "A$rowComment:I$rowComment"
      rows.append("""<row r="$rowComment" ht="26" customHeight="1">""")
      rows.append(
        inlineStrCell(
          1,
          rowComment,
          "Observación / Comentario$reviewerSuffix: $cleanComment",
          S_FOOTER,
        )
      )
      rows.append("</row>")
    }

    val docTypesList = ExpenseDocumentType.entries.joinToString(",") { it.label }
    val categoriesList = ExpenseCategory.entries.joinToString(",") { it.label }

    return buildString {
      append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
      append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
      append("""<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>""")
      append("""<sheetViews><sheetView workbookViewId="0"/></sheetViews>""")
      append("""<sheetFormatPr defaultRowHeight="20"/>""")
      append("<cols>")
      append("""<col min="1" max="1" width="6" customWidth="1"/>""")
      append("""<col min="2" max="2" width="13" customWidth="1"/>""")
      append("""<col min="3" max="3" width="16" customWidth="1"/>""")
      append("""<col min="4" max="4" width="14" customWidth="1"/>""")
      append("""<col min="5" max="5" width="24" customWidth="1"/>""")
      append("""<col min="6" max="6" width="24" customWidth="1"/>""")
      append("""<col min="7" max="7" width="34" customWidth="1"/>""")
      append("""<col min="8" max="8" width="15" customWidth="1"/>""")
      append("""<col min="9" max="9" width="14" customWidth="1"/>""")
      append("</cols>")
      append("<sheetData>")
      append(rows)
      append("</sheetData>")
      append("""<mergeCells count="${merges.size}">""")
      merges.forEach { m -> append("""<mergeCell ref="$m"/>""") }
      append("</mergeCells>")
      append("""<dataValidations count="3">""")
      append("""<dataValidation type="list" allowBlank="1" showDropDown="0" sqref="C$firstItemRow:C$lastItemRow"><formula1>&quot;${escapeXml(docTypesList)}&quot;</formula1></dataValidation>""")
      append("""<dataValidation type="list" allowBlank="1" showDropDown="0" sqref="F$firstItemRow:F$lastItemRow"><formula1>&quot;${escapeXml(categoriesList)}&quot;</formula1></dataValidation>""")
      append("""<dataValidation type="list" allowBlank="1" showDropDown="0" sqref="I$firstItemRow:I$lastItemRow"><formula1>&quot;Sí,No&quot;</formula1></dataValidation>""")
      append("</dataValidations>")
      append("""<pageMargins left="0.4" right="0.4" top="0.55" bottom="0.55" header="0.25" footer="0.25"/>""")
      append("""<pageSetup paperSize="9" orientation="portrait" fitToWidth="1" fitToHeight="0"/>""")
      append("<headerFooter>")
      append("<oddHeader>&amp;LADM-FO-04 Planilla de Rendición de Boletas · Versión 02&amp;RClasificación: Reservado</oddHeader>")
      append("<oddFooter>&amp;LCORE-TEC: Precision. Safety. Wind Performance.&amp;Cwww.core-tec.cl&amp;RPágina &amp;P de &amp;N</oddFooter>")
      append("</headerFooter>")
      if (hasDrawing) {
        append("""<drawing r:id="rId1"/>""")
      }
      append("</worksheet>")
    }
  }

  private fun buildContentTypesXml(hasDrawing: Boolean): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
    append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
    append("""<Default Extension="xml" ContentType="application/xml"/>""")
    if (hasDrawing) {
      append("""<Default Extension="png" ContentType="image/png"/>""")
    }
    append("""<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
    append("""<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""")
    append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
    append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
    append("""<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
    if (hasDrawing) {
      append("""<Override PartName="/xl/drawings/drawing1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>""")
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
      """<dc:creator>CORE-TEC · Avance WTG</dc:creator>""" +
      """<cp:lastModifiedBy>CORE-TEC · Avance WTG</cp:lastModifiedBy>""" +
      """<dcterms:created xsi:type="dcterms:W3CDTF">$isoNow</dcterms:created>""" +
      """<dcterms:modified xsi:type="dcterms:W3CDTF">$isoNow</dcterms:modified>""" +
      """</cp:coreProperties>"""
  }

  private fun buildAppPropsXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">""" +
      """<Application>Microsoft Excel</Application><DocSecurity>0</DocSecurity><ScaleCrop>false</ScaleCrop>""" +
      """<HeadingPairs><vt:vector size="2" baseType="variant"><vt:variant><vt:lpstr>Hojas de cálculo</vt:lpstr></vt:variant><vt:variant><vt:i4>1</vt:i4></vt:variant></vt:vector></HeadingPairs>""" +
      """<TitlesOfParts><vt:vector size="1" baseType="lpstr"><vt:lpstr>Rendición de Gastos</vt:lpstr></vt:vector></TitlesOfParts>""" +
      """<LinksUpToDate>false</LinksUpToDate><SharedDoc>false</SharedDoc><HyperlinksChanged>false</HyperlinksChanged><AppVersion>16.0300</AppVersion>""" +
      """</Properties>"""

  private fun buildWorkbookXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
      """<bookViews><workbookView xWindow="0" yWindow="0" windowWidth="28800" windowHeight="17400"/></bookViews>""" +
      """<sheets><sheet name="Rendición de Gastos" sheetId="1" r:id="rId1"/></sheets>""" +
      """<calcPr calcId="191029" fullCalcOnLoad="1"/>""" +
      """</workbook>"""

  private fun buildWorkbookRelsXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
      """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>""" +
      """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""" +
      """</Relationships>"""

  private fun buildSheetRelsXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
      """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing1.xml"/>""" +
      """</Relationships>"""

  private fun buildDrawingRelsXml(pics: List<EmbeddedPic>): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
    pics.forEach { pic ->
      append("""<Relationship Id="${pic.rId}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/${pic.mediaFileName}"/>""")
    }
    append("</Relationships>")
  }

  private fun buildDrawingXml(pics: List<EmbeddedPic>): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
    pics.forEach { pic ->
      append("""<xdr:twoCellAnchor editAs="oneCell">""")
      append("""<xdr:from><xdr:col>${pic.fromCol0}</xdr:col><xdr:colOff>${pic.fromColOff}</xdr:colOff><xdr:row>${pic.fromRow0}</xdr:row><xdr:rowOff>${pic.fromRowOff}</xdr:rowOff></xdr:from>""")
      append("""<xdr:to><xdr:col>${pic.toCol0}</xdr:col><xdr:colOff>${pic.toColOff}</xdr:colOff><xdr:row>${pic.toRow0}</xdr:row><xdr:rowOff>${pic.toRowOff}</xdr:rowOff></xdr:to>""")
      append("""<xdr:pic>""")
      append("""<xdr:nvPicPr><xdr:cNvPr id="${pic.picId}" name="${pic.picName}"/><xdr:cNvPicPr><a:picLocks noChangeAspect="1"/></xdr:cNvPicPr></xdr:nvPicPr>""")
      append("""<xdr:blipFill><a:blip r:embed="${pic.rId}"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill>""")
      append("""<xdr:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="${pic.extCx}" cy="${pic.extCy}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></xdr:spPr>""")
      append("""</xdr:pic>""")
      append("""<xdr:clientData/>""")
      append("""</xdr:twoCellAnchor>""")
    }
    append("</xdr:wsDr>")
  }

  private fun buildStylesXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
      """<numFmts count="2">""" +
      """<numFmt numFmtId="164" formatCode="&quot;$&quot;#,##0;-&quot;$&quot;#,##0;&quot;-&quot;"/>""" +
      """<numFmt numFmtId="165" formatCode="0"/>""" +
      """</numFmts>""" +
      """<fonts count="10">""" +
      """<font><sz val="10"/><color rgb="FF1F2937"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="14"/><color rgb="FF2E6B3E"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
      """<font><i/><sz val="8.5"/><color rgb="FF374151"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10"/><color rgb="FF111827"/><name val="Calibri"/></font>""" +
      """<font><sz val="10"/><color rgb="FF0B3D91"/><name val="Calibri"/></font>""" +
      """<font><i/><sz val="10"/><color rgb="FF4B5563"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="9.5"/><color rgb="FF2E6B3E"/><name val="Calibri"/></font>""" +
      """<font><sz val="8.5"/><color rgb="FF1F2937"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10.5"/><color rgb="FF0B3D91"/><name val="Calibri"/></font>""" +
      """</fonts>""" +
      """<fills count="6">""" +
      """<fill><patternFill patternType="none"/></fill>""" +
      """<fill><patternFill patternType="gray125"/></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FF2E6B3E"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFE2EFDA"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFFF9C4"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFEAECEF"/><bgColor indexed="64"/></patternFill></fill>""" +
      """</fills>""" +
      """<borders count="4">""" +
      """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
      """<border><left style="thin"><color rgb="FF9CA3AF"/></left><right style="thin"><color rgb="FF9CA3AF"/></right><top style="thin"><color rgb="FF9CA3AF"/></top><bottom style="thin"><color rgb="FF9CA3AF"/></bottom><diagonal/></border>""" +
      """<border><left/><right/><top style="medium"><color rgb="FF2E6B3E"/></top><bottom/><diagonal/></border>""" +
      """<border><left style="thin"><color rgb="FF6B7280"/></left><right style="thin"><color rgb="FF6B7280"/></right><top style="thin"><color rgb="FF6B7280"/></top><bottom style="thin"><color rgb="FF6B7280"/></bottom><diagonal/></border>""" +
      """</borders>""" +
      """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
      """<cellXfs count="30">""" +
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
      """<xf numFmtId="0" fontId="7" fillId="0" borderId="3" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="bottom"/></xf>""" +
      """<xf numFmtId="0" fontId="1" fillId="0" borderId="3" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="8" fillId="0" borderId="3" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="4" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="5" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="5" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="164" fontId="5" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="9" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="3" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="4" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="6" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="6" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="164" fontId="6" fillId="5" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      """<xf numFmtId="165" fontId="0" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="4" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      """<xf numFmtId="164" fontId="4" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      """<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      """<xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      """<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="7" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="4" fillId="0" borderId="2" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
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

  private fun emptyStyledCell(col: Int, row: Int, style: Int): String =
    """<c r="${cellRef(col, row)}" s="$style"/>"""

  private fun inlineStrCell(col: Int, row: Int, value: String, style: Int): String {
    val safeVal = escapeXml(value)
    val spaceAttr = if (safeVal.isNotEmpty()) """ xml:space="preserve"""" else ""
    return """<c r="${cellRef(col, row)}" s="$style" t="inlineStr"><is><t$spaceAttr>$safeVal</t></is></c>"""
  }

  private fun integerCell(col: Int, row: Int, value: Int, style: Int): String =
    """<c r="${cellRef(col, row)}" s="$style"><v>$value</v></c>"""

  private fun numberCell(col: Int, row: Int, value: Double, style: Int): String {
    val safe = if (value.isFinite()) value.roundToLong() else 0L
    return """<c r="${cellRef(col, row)}" s="$style"><v>$safe</v></c>"""
  }

  private fun formulaNumberCell(
    col: Int,
    row: Int,
    formula: String,
    cached: Double,
    style: Int,
  ): String {
    val safe = if (cached.isFinite()) cached.roundToLong() else 0L
    return """<c r="${cellRef(col, row)}" s="$style"><f>${escapeXml(formula)}</f><v>$safe</v></c>"""
  }

  private fun formulaIntCell(
    col: Int,
    row: Int,
    formula: String,
    cached: Int,
    style: Int,
  ): String = """<c r="${cellRef(col, row)}" s="$style"><f>${escapeXml(formula)}</f><v>$cached</v></c>"""

  private fun formulaStringCell(
    col: Int,
    row: Int,
    formula: String,
    cached: String,
    style: Int,
  ): String = """<c r="${cellRef(col, row)}" s="$style" t="str"><f>${escapeXml(formula)}</f><v>${escapeXml(cached)}</v></c>"""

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
    writeZipBytes(zip, entryName, content.toByteArray(Charsets.UTF_8))
  }

  private fun writeZipBytes(zip: ZipOutputStream, entryName: String, data: ByteArray) {
    zip.putNextEntry(ZipEntry(entryName))
    zip.write(data)
    zip.closeEntry()
  }

  private fun decodeBase64Pure(input: String): ByteArray? {
    val clean = input.filter { !it.isWhitespace() }
    if (clean.isEmpty()) return null
    val table = IntArray(128) { -1 }
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"
    for (i in alphabet.indices) table[alphabet[i].code] = i
    val out = ByteArrayOutputStream((clean.length * 3) / 4)
    var buffer = 0
    var bitsLeft = 0
    for (ch in clean) {
      if (ch == '=') break
      val code = ch.code
      if (code >= 128 || table[code] < 0) return null
      buffer = (buffer shl 6) or table[code]
      bitsLeft += 6
      if (bitsLeft >= 8) {
        bitsLeft -= 8
        out.write((buffer shr bitsLeft) and 0xFF)
      }
    }
    return out.toByteArray()
  }
}
