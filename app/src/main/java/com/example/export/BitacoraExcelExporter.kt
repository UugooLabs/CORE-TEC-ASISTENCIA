package com.example.export

import android.content.Context
import com.example.model.BitacoraHourType
import com.example.model.BitacoraSegment
import com.example.model.DailyBitacora
import com.example.model.formatExcelDateDash
import com.example.model.sortBitacoraSegments
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object BitacoraExcelExporter {

  const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

  private data class SheetSpec(
    val sheetName: String,
    val xmlContent: String,
  )

  fun defaultExportFileName(): String {
    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
    return "Bitacora_Horas_WTG_$stamp.xlsx"
  }

  fun writeWorkbookToCache(
    context: Context,
    bitacoras: List<DailyBitacora>,
    monthKey: String = "",
    fileName: String = defaultExportFileName(),
  ): File {
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val outFile = File(exportsDir, fileName)
    outFile.writeBytes(buildWorkbookBytes(bitacoras = bitacoras, monthKey = monthKey))
    return outFile
  }

  fun buildWorkbookBytes(
    bitacoras: List<DailyBitacora>,
    monthKey: String = "",
  ): ByteArray {
    val filtered = if (monthKey.isNotBlank()) {
      bitacoras.filter { it.monthKey == monthKey || it.dateKey.startsWith(monthKey) }
    } else {
      bitacoras
    }.sortedWith(compareBy<DailyBitacora> { it.dateKey }.thenBy { it.userName })

    val sheets = listOf(
      SheetSpec(
        sheetName = "Ingreso",
        xmlContent = buildIngresoSheetXml(filtered, monthKey),
      ),
      SheetSpec(
        sheetName = "Resumen Mensual",
        xmlContent = buildResumenSheetXml(filtered, monthKey),
      ),
    )

    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zip ->
      writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml(sheets.size))
      writeZipEntry(zip, "_rels/.rels", buildRootRelsXml())
      writeZipEntry(zip, "docProps/core.xml", buildCorePropsXml())
      writeZipEntry(zip, "docProps/app.xml", buildAppPropsXml(sheets))
      writeZipEntry(zip, "xl/workbook.xml", buildWorkbookXml(sheets))
      writeZipEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(sheets.size))
      writeZipEntry(zip, "xl/styles.xml", buildStylesXml())
      sheets.forEachIndexed { idx, sheet ->
        writeZipEntry(zip, "xl/worksheets/sheet${idx + 1}.xml", sheet.xmlContent)
      }
    }
    return baos.toByteArray()
  }

  private fun segmentExportHours(seg: BitacoraSegment): Double {
    if (seg.isLunch || seg.isAbsence) return 0.0
    return (seg.rawDurationMinutes.coerceAtLeast(0)) / 60.0
  }

  private fun rowStyleForSegment(seg: BitacoraSegment): Int = when {
    seg.isAbsence -> 9
    seg.activityCode == "4200" -> 19
    seg.hasDeviation -> 24
    seg.activityCode.startsWith("2") -> 15
    seg.activityCode == "4100" -> 10
    else -> 0
  }

  private fun hourStyleForSegment(seg: BitacoraSegment): Int = when {
    seg.isAbsence -> 21
    seg.activityCode == "4200" -> 20
    seg.activityCode.startsWith("2") -> 16
    else -> 3
  }

  private fun buildIngresoSheetXml(
    bitacoras: List<DailyBitacora>,
    monthKey: String,
  ): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    append("<cols>")
    val widths = listOf(14, 24, 26, 13, 14, 10, 10, 11, 16, 13, 17, 42)
    widths.forEachIndexed { idx, w ->
      append("""<col min="${idx + 1}" max="${idx + 1}" width="$w" customWidth="1"/>""")
    }
    append("</cols><sheetData>")

    var rowIndex = 1
    val titleSuffix = if (monthKey.isNotBlank()) " · $monthKey" else ""
    append(rowXml(rowIndex) {
      inlineStrCell(1, rowIndex, "CORE-TEC · Hoja Ingreso CT-MAN-002$titleSuffix", 1)
    })
    rowIndex += 2

    val headers = listOf(
      "Fecha",
      "Técnico",
      "Proyecto / Centro de Costo",
      "WTG",
      "OT",
      "Inicio",
      "Término",
      "Horas",
      "Código Actividad",
      "Tipo Hora",
      "Código Desviación",
      "Descripción",
    )
    append(rowXml(rowIndex) {
      headers.mapIndexed { i, h -> inlineStrCell(i + 1, rowIndex, h, 2) }.joinToString("")
    })
    rowIndex++

    val dataStartRow = rowIndex
    var totalHoursCached = 0.0
    var wroteRows = 0

    bitacoras.forEach { day ->
      val ordered = sortBitacoraSegments(day.entries)
      val dateLabel = formatExcelDateDash(day.displayDate, day.dateKey)
      ordered.forEach { seg ->
        val r = rowIndex++
        wroteRows++
        val hrs = segmentExportHours(seg)
        totalHoursCached += hrs
        val projectOrCc = when {
          seg.activityCode.startsWith("2") ->
            seg.costCenter.ifBlank { seg.projectName }.ifBlank { day.primaryCostCenter.ifBlank { day.primaryProjectName } }
          else ->
            seg.projectName.ifBlank { day.primaryProjectName }.ifBlank { seg.costCenter }
        }.ifBlank { "—" }
        val wtgLabel = if (seg.activityCode.startsWith("2") || seg.isAbsence) "—" else seg.wtg.ifBlank { "—" }
        val otLabel = if (seg.activityCode.startsWith("2") || seg.isAbsence) "—" else seg.ot.ifBlank { "—" }
        val descLabel = buildString {
          append(seg.description.ifBlank { seg.spec.label })
          if (seg.backupNote.isNotBlank()) {
            append(" [Respaldo: ").append(seg.backupNote).append("]")
          }
          if (seg.supervisorAuthName.isNotBlank()) {
            append(" [Aut: ").append(seg.supervisorAuthName).append("]")
          }
        }
        val ts = rowStyleForSegment(seg)
        val hs = hourStyleForSegment(seg)
        append(rowXml(r) {
          inlineStrCell(1, r, dateLabel, ts) +
            inlineStrCell(2, r, day.userName.ifBlank { day.userEmail }, ts) +
            inlineStrCell(3, r, projectOrCc, ts) +
            inlineStrCell(4, r, wtgLabel, ts) +
            inlineStrCell(5, r, otLabel, ts) +
            inlineStrCell(6, r, seg.startTime.ifBlank { "—" }, ts) +
            inlineStrCell(7, r, seg.endTime.ifBlank { if (seg.isActive) "En curso" else "—" }, ts) +
            numberCell(8, r, hrs, hs) +
            inlineStrCell(9, r, seg.excelActivityCode, ts) +
            inlineStrCell(10, r, seg.resolvedHourType.excelCode, ts) +
            inlineStrCell(11, r, seg.deviationCode, ts) +
            inlineStrCell(12, r, descLabel, ts)
        })
      }
    }

    if (wroteRows == 0) {
      val r = rowIndex++
      append(rowXml(r) {
        inlineStrCell(1, r, "No hay tramos de bitácora registrados en este período", 0)
      })
    } else {
      val totalRow = rowIndex++
      val dataEndRow = totalRow - 1
      append(rowXml(totalRow) {
        inlineStrCell(1, totalRow, "Total Horas Efectivas", 5) +
          (2..7).joinToString("") { col -> inlineStrCell(col, totalRow, "", 5) } +
          formulaNumberCell(8, totalRow, "SUM(H$dataStartRow:H$dataEndRow)", totalHoursCached, 4) +
          (9..12).joinToString("") { col -> inlineStrCell(col, totalRow, "", 5) }
      })
    }

    append("</sheetData></worksheet>")
  }

  private data class TechSummary(
    val name: String,
    val dates: MutableSet<String> = linkedSetOf(),
    var normalMin: Int = 0,
    var he50Min: Int = 0,
    var he100Min: Int = 0,
    var standbyMin: Int = 0,
    var devMin: Int = 0,
    var lunchMin: Int = 0,
  ) {
    val effectiveHours: Double get() = (normalMin + he50Min + he100Min + standbyMin) / 60.0
  }

  private fun buildResumenSheetXml(
    bitacoras: List<DailyBitacora>,
    monthKey: String,
  ): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    append("<cols>")
    listOf(26, 15, 16, 13, 13, 13, 16, 18, 18).forEachIndexed { idx, w ->
      append("""<col min="${idx + 1}" max="${idx + 1}" width="$w" customWidth="1"/>""")
    }
    append("</cols><sheetData>")

    var rowIndex = 1
    val titleSuffix = if (monthKey.isNotBlank()) " · $monthKey" else ""
    append(rowXml(rowIndex) {
      inlineStrCell(1, rowIndex, "Resumen Bitácora por Técnico$titleSuffix", 1)
    })
    rowIndex += 2

    val headers = listOf(
      "Técnico",
      "Días",
      "Horas Normales",
      "HE 50%",
      "HE 100%",
      "Stand by",
      "Desviación 0xxx",
      "Almuerzo (0h)",
      "Total Efectivas",
    )
    append(rowXml(rowIndex) {
      headers.mapIndexed { i, h -> inlineStrCell(i + 1, rowIndex, h, 2) }.joinToString("")
    })
    rowIndex++

    val byTech = linkedMapOf<String, TechSummary>()
    bitacoras.forEach { day ->
      val key = day.normalizedEmail.ifBlank { day.userName }
      val summary = byTech.getOrPut(key) {
        TechSummary(name = day.userName.ifBlank { day.userEmail })
      }
      if (day.dateKey.isNotBlank()) summary.dates.add(day.dateKey)
      day.entries.forEach { seg ->
        val mins = seg.rawDurationMinutes
        if (seg.isLunch) {
          summary.lunchMin += mins
        } else if (!seg.isAbsence) {
          if (seg.hasDeviation) summary.devMin += mins
          when (seg.resolvedHourType) {
            BitacoraHourType.HE50 -> summary.he50Min += mins
            BitacoraHourType.HE100 -> summary.he100Min += mins
            BitacoraHourType.STANDBY -> summary.standbyMin += mins
            BitacoraHourType.NORMAL -> summary.normalMin += mins
            BitacoraHourType.ALMUERZO -> Unit
          }
        }
      }
    }

    if (byTech.isEmpty()) {
      val r = rowIndex++
      append(rowXml(r) { inlineStrCell(1, r, "Sin datos de bitácora", 0) })
    } else {
      byTech.values.sortedBy { it.name }.forEach { ts ->
        val r = rowIndex++
        append(rowXml(r) {
          inlineStrCell(1, r, ts.name, 0) +
            integerCell(2, r, ts.dates.size, 0) +
            numberCell(3, r, ts.normalMin / 60.0, 3) +
            numberCell(4, r, ts.he50Min / 60.0, 3) +
            numberCell(5, r, ts.he100Min / 60.0, 3) +
            numberCell(6, r, ts.standbyMin / 60.0, 3) +
            numberCell(7, r, ts.devMin / 60.0, 3) +
            numberCell(8, r, ts.lunchMin / 60.0, 3) +
            numberCell(9, r, ts.effectiveHours, 4)
        })
      }
    }

    append("</sheetData></worksheet>")
  }

  private fun buildContentTypesXml(sheetCount: Int): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
    append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/>""")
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
    sheets.forEach { append("""<vt:lpstr>${escapeXml(it.sheetName)}</vt:lpstr>""") }
    append("""</vt:vector></TitlesOfParts>""")
    append("""<LinksUpToDate>false</LinksUpToDate><SharedDoc>false</SharedDoc><HyperlinksChanged>false</HyperlinksChanged><AppVersion>16.0300</AppVersion>""")
    append("""</Properties>""")
  }

  private fun buildWorkbookXml(sheets: List<SheetSpec>): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
    append("""<bookViews><workbookView xWindow="0" yWindow="0" windowWidth="28800" windowHeight="17400"/></bookViews>""")
    append("<sheets>")
    sheets.forEachIndexed { idx, sheet ->
      append("""<sheet name="${escapeXml(sheet.sheetName)}" sheetId="${idx + 1}" r:id="rId${idx + 1}"/>""")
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
      """<numFmts count="1"><numFmt numFmtId="164" formatCode="0.00&quot; h&quot;"/></numFmts>""" +
      """<fonts count="13">""" +
      """<font><sz val="11"/><color rgb="FF1A1C19"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="14"/><color rgb="FF1B4332"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF1B4332"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF084298"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF7A4100"/><name val="Calibri"/></font>""" +
      """<font><sz val="10"/><color rgb="FF495057"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF0C5460"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF4A148C"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF7B1F43"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF795500"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF842029"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF283593"/><name val="Calibri"/></font>""" +
      """</fonts>""" +
      """<fills count="14">""" +
      """<fill><patternFill patternType="none"/></fill>""" +
      """<fill><patternFill patternType="gray125"/></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FF2D6A4F"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFD8F3DC"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFCFE2FF"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFFE5B4"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFEAE6F3"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFF5F7F6"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFD6F3FA"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFEADCF8"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFADCE8"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFFF1C7"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFF8D7DA"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFE0E5FA"/><bgColor indexed="64"/></patternFill></fill>""" +
      """</fills>""" +
      """<borders count="2">""" +
      """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
      """<border><left style="thin"><color rgb="FFCBD5CE"/></left><right style="thin"><color rgb="FFCBD5CE"/></right><top style="thin"><color rgb="FFCBD5CE"/></top><bottom style="thin"><color rgb="FFCBD5CE"/></bottom><diagonal/></border>""" +
      """</borders>""" +
      """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
      """<cellXfs count="31">""" +
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>""" +
      """<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>""" +
      """<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>""" +
      """<xf numFmtId="164" fontId="3" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="5" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="6" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="164" fontId="7" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="0" fontId="8" fillId="9" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="164" fontId="8" fillId="9" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="0" fontId="9" fillId="10" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="164" fontId="9" fillId="10" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="0" fontId="10" fillId="11" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="164" fontId="10" fillId="11" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="164" fontId="6" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="8" fillId="9" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="9" fillId="10" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="10" fillId="11" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="11" fillId="12" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      """<xf numFmtId="0" fontId="12" fillId="13" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      """<xf numFmtId="0" fontId="12" fillId="13" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """<xf numFmtId="164" fontId="12" fillId="13" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """</cellXfs>""" +
      """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""" +
      """<dxfs count="0"/><tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>""" +
      """</styleSheet>"""

  private inline fun rowXml(rowNumber: Int, content: () -> String): String =
    """<row r="$rowNumber">${content()}</row>"""

  private fun cellRef(col: Int, row: Int): String {
    var n = col
    val letters = StringBuilder()
    while (n > 0) {
      val rem = (n - 1) % 26
      letters.append(('A'.code + rem).toChar())
      n = (n - 1) / 26
    }
    return "${letters.reverse()}$row"
  }

  private fun inlineStrCell(col: Int, row: Int, value: String, style: Int): String {
    val safeVal = escapeXml(value)
    val spaceAttr = if (safeVal.isNotEmpty()) """ xml:space="preserve"""" else ""
    return """<c r="${cellRef(col, row)}" s="$style" t="inlineStr"><is><t$spaceAttr>$safeVal</t></is></c>"""
  }

  private fun integerCell(col: Int, row: Int, value: Int, style: Int): String =
    """<c r="${cellRef(col, row)}" s="$style"><v>$value</v></c>"""

  private fun numberCell(col: Int, row: Int, value: Double, style: Int): String {
    val safe = if (value.isFinite()) value else 0.0
    val formatted = String.format(Locale.US, "%.2f", safe)
    return """<c r="${cellRef(col, row)}" s="$style"><v>$formatted</v></c>"""
  }

  private fun formulaNumberCell(col: Int, row: Int, formula: String, cached: Double, style: Int): String {
    val safe = if (cached.isFinite()) cached else 0.0
    val formatted = String.format(Locale.US, "%.2f", safe)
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
