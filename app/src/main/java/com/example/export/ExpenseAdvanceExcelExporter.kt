package com.example.export

import android.content.Context
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAdvanceStatus
import com.example.model.formatClpCurrency
import com.example.model.formatIsoDateToDashDdMmYyyy
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object ExpenseAdvanceExcelExporter {

  const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

  // Style indices matching CORE-TEC ADM-FO-04 v02 Corporate Green design
  private const val S_DEFAULT = 0
  private const val S_LOGO_BOX = 1
  private const val S_TITLE_GREEN = 2
  private const val S_DOC_META_BOX = 3
  private const val S_INSTRUCTION = 4
  private const val S_HEADER_LABEL = 5
  private const val S_INPUT_TEXT = 6
  private const val S_INPUT_CLP = 7
  private const val S_FOLIO_NUM = 8
  private const val S_SECTION_TITLE = 9
  private const val S_TABLE_HEADER = 10
  private const val S_TABLE_HEADER_LEFT = 11
  private const val S_SIGN_BOX = 12
  private const val S_SIGN_LINE = 13
  private const val S_RESULT_TEXT = 14
  private const val S_RESULT_OK = 15
  private const val S_FOOTER = 16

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

  fun defaultExportFileName(advance: ExpenseAdvanceRequest): String {
    val workerSlug = advance.requesterName.trim()
      .ifBlank { advance.requesterEmail.substringBefore("@") }
      .replace(Regex("[^A-Za-z0-9]+"), "_")
      .trim('_')
      .take(24)
      .ifBlank { "Trabajador" }
    val folio = advance.id.trim()
      .replace(Regex("[^A-Za-z0-9-]+"), "")
      .take(14)
      .ifBlank { "Anticipo" }
    return "ADM-FO-06_Anticipo_${workerSlug}_$folio.xlsx"
  }

  fun writeWorkbookToCache(
    context: Context,
    advance: ExpenseAdvanceRequest,
    fileName: String = defaultExportFileName(advance),
  ): File {
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val outFile = File(exportsDir, fileName)
    outFile.writeBytes(buildWorkbookBytes(advance))
    return outFile
  }

  fun buildWorkbookBytes(advance: ExpenseAdvanceRequest): ByteArray {
    val logoBytes = CoreTecLogoAsset.LOGO_PNG_BYTES?.takeIf { it.isNotEmpty() }
    val reqSig = ExpenseReportExcelExporter.decodePngDataUrl(advance.requesterSignatureDataUrl)
    val supSig = ExpenseReportExcelExporter.decodePngDataUrl(advance.approverSignatureDataUrl)
    val finSig = ExpenseReportExcelExporter.decodePngDataUrl(advance.financeSignatureDataUrl)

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
            fromColOff = 380000L,
            fromRow0 = 0,
            fromRowOff = 38100L,
            toCol0 = 0,
            toColOff = 1000000L,
            toRow0 = 0,
            toRowOff = 546100L,
            extCx = 620000L,
            extCy = 508000L,
            pngBytes = logoBytes,
          )
        )
        idx += 1
      }
      if (reqSig != null) {
        add(
          EmbeddedPic(
            rId = "rId$idx",
            mediaFileName = "image$idx.png",
            picId = idx + 1,
            picName = "FirmaSolicitante",
            fromCol0 = 0,
            fromColOff = 114300L,
            fromRow0 = 12,
            fromRowOff = 19050L,
            toCol0 = 2,
            toColOff = 0L,
            toRow0 = 15,
            toRowOff = 0L,
            extCx = 1905000L,
            extCy = 685800L,
            pngBytes = reqSig,
          )
        )
        idx += 1
      }
      if (supSig != null) {
        add(
          EmbeddedPic(
            rId = "rId$idx",
            mediaFileName = "image$idx.png",
            picId = idx + 1,
            picName = "FirmaSupervisor",
            fromCol0 = 2,
            fromColOff = 114300L,
            fromRow0 = 12,
            fromRowOff = 19050L,
            toCol0 = 5,
            toColOff = 0L,
            toRow0 = 15,
            toRowOff = 0L,
            extCx = 1905000L,
            extCy = 685800L,
            pngBytes = supSig,
          )
        )
        idx += 1
      }
      if (finSig != null) {
        add(
          EmbeddedPic(
            rId = "rId$idx",
            mediaFileName = "image$idx.png",
            picId = idx + 1,
            picName = "FirmaFinanzas",
            fromCol0 = 5,
            fromColOff = 114300L,
            fromRow0 = 12,
            fromRowOff = 19050L,
            toCol0 = 7,
            toColOff = 0L,
            toRow0 = 15,
            toRowOff = 0L,
            extCx = 1905000L,
            extCy = 685800L,
            pngBytes = finSig,
          )
        )
      }
    }

    val sheetXml = buildSheetXml(advance, embeddedPics.isNotEmpty())
    val baos = ByteArrayOutputStream(24_576)
    ZipOutputStream(baos).use { zip ->
      writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml(embeddedPics.isNotEmpty()))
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
    return baos.toByteArray()
  }

  private fun buildSheetXml(advance: ExpenseAdvanceRequest, hasDrawing: Boolean): String {
    val merges = mutableListOf(
      "B1:E1",
      "F1:G1",
      "A2:G2",
      "B4:D4",
      "F4:G4",
      "B5:D5",
      "F5:G5",
      "B6:D6",
      "F6:G6",
      "B7:D7",
      "F7:G7",
      "A8:A9",
      "B8:G9",
      "A11:G11",
      "A12:B12",
      "C12:E12",
      "F12:G12",
      "A13:B15",
      "C13:E15",
      "F13:G15",
      "A16:B16",
      "C16:E16",
      "F16:G16",
      "A18:G18",
      "B19:D19",
      "F19:G19",
      "A20:G20",
    )

    val reqDateStr = SimpleDateFormat("dd-MM-yyyy", Locale.US).format(
      Date(if (advance.requestedAtMillis > 0L) advance.requestedAtMillis else System.currentTimeMillis()),
    )
    val supDateStr = formatIsoDateToDashDdMmYyyy(advance.supervisorResolvedDateIso).ifBlank { "Pendiente" }
    val finDateStr = formatIsoDateToDashDdMmYyyy(advance.financeResolvedDateIso).ifBlank { "Pendiente" }
    val accDateStr = formatIsoDateToDashDdMmYyyy(advance.accountingResolvedDateIso).ifBlank { "Pendiente" }
    val isRejected = advance.resolvedStatus.isRejected
    val isCredited = advance.walletCredited || advance.resolvedStatus == ExpenseAdvanceStatus.CONTABILIZADA_APROBADA
    val statusChecks = when {
      isCredited -> "☑ Aprobada y acreditada   ☐ En revisión   ☐ Rechazada"
      isRejected -> "☐ Aprobada y acreditada   ☐ En revisión   ☑ Rechazada"
      else -> "☐ Aprobada y acreditada   ☑ En revisión   ☐ Rechazada"
    }

    val rows = StringBuilder()
    // Row 1: 3-box CORE-TEC corporate header
    rows.append("""<row r="1" ht="46" customHeight="1">""")
    rows.append(emptyStyledCell(1, 1, S_LOGO_BOX))
    rows.append(inlineStrCell(2, 1, "SOLICITUD DE ANTICIPO DE GASTOS", S_TITLE_GREEN))
    rows.append(emptyStyledCell(3, 1, S_TITLE_GREEN))
    rows.append(emptyStyledCell(4, 1, S_TITLE_GREEN))
    rows.append(emptyStyledCell(5, 1, S_TITLE_GREEN))
    rows.append(inlineStrCell(6, 1, "Versión: 02\nCódigo: ADM-FO-06\nClasificación: Reservado", S_DOC_META_BOX))
    rows.append(emptyStyledCell(7, 1, S_DOC_META_BOX))
    rows.append("</row>")

    // Row 2: Instruction bar
    rows.append("""<row r="2" ht="24" customHeight="1">""")
    rows.append(inlineStrCell(1, 2, "Complete los datos del anticipo (celdas amarillas, texto azul). Flujo secuencial CORE-TEC: Trabajador → Supervisor → Jefatura de Finanzas → Jefatura de Contabilidad (ADM-PR-02).", S_INSTRUCTION))
    rows.append("</row>")

    rows.append("""<row r="3" ht="8" customHeight="1"/>""")

    // Row 4
    rows.append("""<row r="4" ht="22" customHeight="1">""")
    rows.append(inlineStrCell(1, 4, "Folio de solicitud", S_HEADER_LABEL))
    rows.append(inlineStrCell(2, 4, advance.id.ifBlank { "SIN FOLIO" }, S_FOLIO_NUM))
    rows.append(emptyStyledCell(3, 4, S_FOLIO_NUM))
    rows.append(emptyStyledCell(4, 4, S_FOLIO_NUM))
    rows.append(inlineStrCell(5, 4, "Fecha de solicitud", S_HEADER_LABEL))
    rows.append(inlineStrCell(6, 4, reqDateStr, S_INPUT_TEXT))
    rows.append(emptyStyledCell(7, 4, S_INPUT_TEXT))
    rows.append("</row>")

    // Row 5
    rows.append("""<row r="5" ht="22" customHeight="1">""")
    rows.append(inlineStrCell(1, 5, "Nombre del trabajador", S_HEADER_LABEL))
    rows.append(inlineStrCell(2, 5, advance.requesterName.ifBlank { advance.requesterEmail }, S_INPUT_TEXT))
    rows.append(emptyStyledCell(3, 5, S_INPUT_TEXT))
    rows.append(emptyStyledCell(4, 5, S_INPUT_TEXT))
    rows.append(inlineStrCell(5, 5, "RUT / Cargo", S_HEADER_LABEL))
    val rutRole = listOf(advance.requesterRut, advance.requesterRole).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "—" }
    rows.append(inlineStrCell(6, 5, rutRole, S_INPUT_TEXT))
    rows.append(emptyStyledCell(7, 5, S_INPUT_TEXT))
    rows.append("</row>")

    // Row 6
    rows.append("""<row r="6" ht="22" customHeight="1">""")
    rows.append(inlineStrCell(1, 6, "Correo del trabajador", S_HEADER_LABEL))
    rows.append(inlineStrCell(2, 6, advance.requesterEmail, S_INPUT_TEXT))
    rows.append(emptyStyledCell(3, 6, S_INPUT_TEXT))
    rows.append(emptyStyledCell(4, 6, S_INPUT_TEXT))
    rows.append(inlineStrCell(5, 6, "Proyecto / Centro de costo", S_HEADER_LABEL))
    rows.append(inlineStrCell(6, 6, advance.projectName.ifBlank { "General / Sin proyecto" }, S_INPUT_TEXT))
    rows.append(emptyStyledCell(7, 6, S_INPUT_TEXT))
    rows.append("</row>")

    // Row 7
    rows.append("""<row r="7" ht="24" customHeight="1">""")
    rows.append(inlineStrCell(1, 7, "Monto solicitado ($)", S_HEADER_LABEL))
    rows.append(numberCell(2, 7, advance.amount, S_INPUT_CLP))
    rows.append(emptyStyledCell(3, 7, S_INPUT_CLP))
    rows.append(emptyStyledCell(4, 7, S_INPUT_CLP))
    rows.append(inlineStrCell(5, 7, "Estado del flujo", S_HEADER_LABEL))
    rows.append(inlineStrCell(6, 7, advance.resolvedStatus.label, S_INPUT_TEXT))
    rows.append(emptyStyledCell(7, 7, S_INPUT_TEXT))
    rows.append("</row>")

    // Row 8-9: Motivo
    rows.append("""<row r="8" ht="24" customHeight="1">""")
    rows.append(inlineStrCell(1, 8, "Motivo del anticipo", S_HEADER_LABEL))
    rows.append(inlineStrCell(2, 8, advance.reason, S_INPUT_TEXT))
    for (c in 3..7) rows.append(emptyStyledCell(c, 8, S_INPUT_TEXT))
    rows.append("</row>")
    rows.append("""<row r="9" ht="24" customHeight="1">""")
    rows.append(emptyStyledCell(1, 9, S_HEADER_LABEL))
    for (c in 2..7) rows.append(emptyStyledCell(c, 9, S_INPUT_TEXT))
    rows.append("</row>")

    rows.append("""<row r="10" ht="10" customHeight="1"/>""")

    // Row 11: Section header
    rows.append("""<row r="11" ht="20" customHeight="1">""")
    rows.append(inlineStrCell(1, 11, "CADENA DE FIRMAS Y AUTORIZACIONES", S_SECTION_TITLE))
    rows.append("</row>")

    // Row 12: Signature column headers (full width A..G)
    rows.append("""<row r="12" ht="22" customHeight="1">""")
    rows.append(inlineStrCell(1, 12, "1. Firma del trabajador", S_TABLE_HEADER))
    rows.append(emptyStyledCell(2, 12, S_TABLE_HEADER))
    rows.append(inlineStrCell(3, 12, "2. V°B° Supervisor del proyecto", S_TABLE_HEADER))
    rows.append(emptyStyledCell(4, 12, S_TABLE_HEADER))
    rows.append(emptyStyledCell(5, 12, S_TABLE_HEADER))
    rows.append(inlineStrCell(6, 12, "3. Autorización Jefatura Finanzas", S_TABLE_HEADER))
    rows.append(emptyStyledCell(7, 12, S_TABLE_HEADER))
    rows.append("</row>")

    // Rows 13..15: Signature drawing area
    for (r in 13..15) {
      rows.append("""<row r="$r" ht="24" customHeight="1">""")
      for (c in 1..7) rows.append(emptyStyledCell(c, r, S_SIGN_BOX))
      rows.append("</row>")
    }

    // Row 16: Signer names & dates
    rows.append("""<row r="16" ht="30" customHeight="1">""")
    rows.append(inlineStrCell(1, 16, "${advance.requesterName.ifBlank { advance.requesterEmail }}\nFecha: $reqDateStr", S_SIGN_LINE))
    rows.append(emptyStyledCell(2, 16, S_SIGN_LINE))
    rows.append(inlineStrCell(3, 16, "${advance.approverName.ifBlank { advance.approverEmail.ifBlank { "Supervisor" } }}\nFecha: $supDateStr", S_SIGN_LINE))
    rows.append(emptyStyledCell(4, 16, S_SIGN_LINE))
    rows.append(emptyStyledCell(5, 16, S_SIGN_LINE))
    rows.append(inlineStrCell(6, 16, "${advance.financeHeadName.ifBlank { advance.financeHeadEmail.ifBlank { "Jefatura Finanzas" } }}\nFecha: $finDateStr", S_SIGN_LINE))
    rows.append(emptyStyledCell(7, 16, S_SIGN_LINE))
    rows.append("</row>")

    rows.append("""<row r="17" ht="10" customHeight="1"/>""")

    // Row 18-20: Contabilidad block
    rows.append("""<row r="18" ht="22" customHeight="1">""")
    rows.append(inlineStrCell(1, 18, "RESOLUCIÓN CONTABILIDAD Y BILLETERA", S_TABLE_HEADER_LEFT))
    for (c in 2..7) rows.append(emptyStyledCell(c, 18, S_TABLE_HEADER_LEFT))
    rows.append("</row>")

    rows.append("""<row r="19" ht="24" customHeight="1">""")
    rows.append(inlineStrCell(1, 19, "Recepción Contabilidad", S_HEADER_LABEL))
    val accActor = advance.accountingHeadName.ifBlank { advance.accountingHeadEmail.ifBlank { "Jefatura Contabilidad" } }
    rows.append(inlineStrCell(2, 19, "$accActor ($accDateStr)", S_RESULT_TEXT))
    rows.append(emptyStyledCell(3, 19, S_RESULT_TEXT))
    rows.append(emptyStyledCell(4, 19, S_RESULT_TEXT))
    rows.append(inlineStrCell(5, 19, "Abono Billetera", S_HEADER_LABEL))
    val creditLabel = if (isCredited) {
      "✔ ACREDITADO (+${formatClpCurrency(advance.amount)})"
    } else {
      "Pendiente de acreditación"
    }
    val creditStyle = if (isCredited) S_RESULT_OK else S_RESULT_TEXT
    rows.append(inlineStrCell(6, 19, creditLabel, creditStyle))
    rows.append(emptyStyledCell(7, 19, creditStyle))
    rows.append("</row>")

    val accDateDisplay = if (accDateStr == "Pendiente") "____ / ____ / ________" else accDateStr
    rows.append("""<row r="20" ht="20" customHeight="1">""")
    rows.append(inlineStrCell(1, 20, "Fecha recepción Contabilidad: $accDateDisplay     Estado: $statusChecks", S_FOOTER))
    rows.append("</row>")

    if (advance.rejectionComment.isNotBlank()) {
      merges += "B21:G21"
      rows.append("""<row r="21" ht="26" customHeight="1">""")
      rows.append(inlineStrCell(1, 21, "Observación / Rechazo", S_HEADER_LABEL))
      rows.append(inlineStrCell(2, 21, "${advance.rejectedByName}: ${advance.rejectionComment}", S_INPUT_TEXT))
      for (c in 3..7) rows.append(emptyStyledCell(c, 21, S_INPUT_TEXT))
      rows.append("</row>")
    }

    return buildString {
      append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
      append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
      append("""<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>""")
      append("""<sheetViews><sheetView workbookViewId="0"/></sheetViews>""")
      append("""<sheetFormatPr defaultRowHeight="20"/>""")
      append("<cols>")
      append("""<col min="1" max="1" width="22" customWidth="1"/>""")
      append("""<col min="2" max="2" width="20" customWidth="1"/>""")
      append("""<col min="3" max="3" width="15" customWidth="1"/>""")
      append("""<col min="4" max="4" width="15" customWidth="1"/>""")
      append("""<col min="5" max="5" width="20" customWidth="1"/>""")
      append("""<col min="6" max="6" width="20" customWidth="1"/>""")
      append("""<col min="7" max="7" width="20" customWidth="1"/>""")
      append("</cols>")
      append("<sheetData>")
      append(rows)
      append("</sheetData>")
      append("""<mergeCells count="${merges.size}">""")
      merges.forEach { m -> append("""<mergeCell ref="$m"/>""") }
      append("</mergeCells>")
      append("""<pageMargins left="0.4" right="0.4" top="0.55" bottom="0.55" header="0.25" footer="0.25"/>""")
      append("""<pageSetup paperSize="9" orientation="portrait" fitToWidth="1" fitToHeight="0"/>""")
      append("<headerFooter>")
      append("""<oddHeader>&amp;LADM-FO-06 Solicitud de Anticipo de Gastos · Versión 02&amp;RClasificación: Reservado</oddHeader>""")
      append("""<oddFooter>&amp;LCORE-TEC: Precision. Safety. Wind Performance.&amp;Cwww.core-tec.cl&amp;RPágina &amp;P de &amp;N</oddFooter>""")
      append("</headerFooter>")
      if (hasDrawing) append("""<drawing r:id="rId1"/>""")
      append("</worksheet>")
    }
  }

  private fun buildContentTypesXml(hasDrawing: Boolean): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
    append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
    append("""<Default Extension="xml" ContentType="application/xml"/>""")
    if (hasDrawing) append("""<Default Extension="png" ContentType="image/png"/>""")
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
      """<dc:creator>CORE-TEC · Avance WTG</dc:creator><cp:lastModifiedBy>CORE-TEC · Avance WTG</cp:lastModifiedBy>""" +
      """<dcterms:created xsi:type="dcterms:W3CDTF">$isoNow</dcterms:created>""" +
      """<dcterms:modified xsi:type="dcterms:W3CDTF">$isoNow</dcterms:modified>""" +
      """</cp:coreProperties>"""
  }

  private fun buildAppPropsXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">""" +
      """<Application>Microsoft Excel</Application><DocSecurity>0</DocSecurity><ScaleCrop>false</ScaleCrop>""" +
      """<HeadingPairs><vt:vector size="2" baseType="variant"><vt:variant><vt:lpstr>Hojas de cálculo</vt:lpstr></vt:variant><vt:variant><vt:i4>1</vt:i4></vt:variant></vt:vector></HeadingPairs>""" +
      """<TitlesOfParts><vt:vector size="1" baseType="lpstr"><vt:lpstr>Solicitud de Anticipo</vt:lpstr></vt:vector></TitlesOfParts>""" +
      """<LinksUpToDate>false</LinksUpToDate><SharedDoc>false</SharedDoc><HyperlinksChanged>false</HyperlinksChanged><AppVersion>16.0300</AppVersion>""" +
      """</Properties>"""

  private fun buildWorkbookXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""" +
      """<bookViews><workbookView xWindow="0" yWindow="0" windowWidth="28800" windowHeight="17400"/></bookViews>""" +
      """<sheets><sheet name="Solicitud de Anticipo" sheetId="1" r:id="rId1"/></sheets>""" +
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
      append("""</xdr:pic><xdr:clientData/></xdr:twoCellAnchor>""")
    }
    append("</xdr:wsDr>")
  }

  private fun buildStylesXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
      """<numFmts count="1"><numFmt numFmtId="164" formatCode="&quot;$&quot;#,##0;-&quot;$&quot;#,##0;&quot;-&quot;"/></numFmts>""" +
      """<fonts count="9">""" +
      """<font><sz val="10"/><color rgb="FF1F2937"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="14"/><color rgb="FF2E6B3E"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
      """<font><i/><sz val="8.5"/><color rgb="FF374151"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10"/><color rgb="FF111827"/><name val="Calibri"/></font>""" +
      """<font><sz val="10"/><color rgb="FF0B3D91"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10.5"/><color rgb="FF0B3D91"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="10"/><color rgb="FF2E6B3E"/><name val="Calibri"/></font>""" +
      """<font><sz val="8.5"/><color rgb="FF1F2937"/><name val="Calibri"/></font>""" +
      """</fonts>""" +
      """<fills count="5">""" +
      """<fill><patternFill patternType="none"/></fill>""" +
      """<fill><patternFill patternType="gray125"/></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FF2E6B3E"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFE2EFDA"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFFF9C4"/><bgColor indexed="64"/></patternFill></fill>""" +
      """</fills>""" +
      """<borders count="3">""" +
      """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
      """<border><left style="thin"><color rgb="FF9CA3AF"/></left><right style="thin"><color rgb="FF9CA3AF"/></right><top style="thin"><color rgb="FF9CA3AF"/></top><bottom style="thin"><color rgb="FF9CA3AF"/></bottom><diagonal/></border>""" +
      """<border><left style="thin"><color rgb="FF9CA3AF"/></left><right style="thin"><color rgb="FF9CA3AF"/></right><top style="medium"><color rgb="FF2E6B3E"/></top><bottom style="thin"><color rgb="FF9CA3AF"/></bottom><diagonal/></border>""" +
      """</borders>""" +
      """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
      """<cellXfs count="17">""" +
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>""" +
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="1" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="8" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="4" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="5" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="164" fontId="6" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="6" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="4" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>""" +
      """<xf numFmtId="0" fontId="4" fillId="3" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="7" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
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

  private fun numberCell(col: Int, row: Int, value: Double, style: Int): String {
    val safe = if (value.isFinite()) Math.round(value) else 0L
    return """<c r="${cellRef(col, row)}" s="$style"><v>$safe</v></c>"""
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
    writeZipBytes(zip, entryName, content.toByteArray(Charsets.UTF_8))
  }

  private fun writeZipBytes(zip: ZipOutputStream, entryName: String, data: ByteArray) {
    zip.putNextEntry(ZipEntry(entryName))
    zip.write(data)
    zip.closeEntry()
  }
}
