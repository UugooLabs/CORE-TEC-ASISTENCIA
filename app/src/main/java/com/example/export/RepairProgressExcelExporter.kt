package com.example.export

import android.content.Context
import com.example.model.Project
import com.example.model.ProjectTask
import com.example.model.TaskStage
import com.example.model.computeProjectSummary
import com.example.model.ddMmYyyySortKey
import com.example.model.normalizeStageWorkDays
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

data class RepairTimelineEntry(
  val task: ProjectTask,
  val stageIndex: Int,
  val stage: TaskStage,
  val statusLabel: String,
  val dateDisplay: String,
  val workedDaysSummary: String,
  val cumulativePercentOrNull: Double?,
  val progressDisplayLabel: String,
  val observationsSummary: String,
  val nextStepsSummary: String,
  val styleCode: Int,
)

data class RepairCalendarLogEntry(
  val date: String,
  val dateSortKey: String,
  val entryKind: String,
  val taskTitle: String,
  val taskSubtitle: String,
  val stageName: String,
  val taskProgressRatio: Double,
  val note: String,
  val styleCode: Int,
)

object RepairProgressExcelExporter {

  const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

  private data class SheetSpec(
    val sheetName: String,
    val xmlContent: String,
  )

  // Style IDs matching buildStylesXml()
  private const val STYLE_BODY = 0
  private const val STYLE_BODY_WRAP = 1
  private const val STYLE_BODY_CENTER = 2
  private const val STYLE_TITLE_BANNER = 3
  private const val STYLE_SUBTITLE_BANNER = 4
  private const val STYLE_HEADER = 5
  private const val STYLE_KPI_LABEL = 6
  private const val STYLE_KPI_VALUE = 7
  private const val STYLE_KPI_PERCENT = 8
  private const val STYLE_TOTAL_LABEL = 9
  private const val STYLE_TOTAL_INT = 10
  private const val STYLE_TOTAL_PERCENT = 11
  private const val STYLE_DONE_TEXT = 12
  private const val STYLE_DONE_CENTER = 13
  private const val STYLE_DONE_PERCENT = 14
  private const val STYLE_PROGRESS_TEXT = 15
  private const val STYLE_PROGRESS_CENTER = 16
  private const val STYLE_PROGRESS_PERCENT = 17
  private const val STYLE_PLANNED_TEXT = 18
  private const val STYLE_PLANNED_CENTER = 19
  private const val STYLE_PLANNED_PERCENT = 20
  private const val STYLE_PENDING_TEXT = 21
  private const val STYLE_PENDING_CENTER = 22
  private const val STYLE_PENDING_PERCENT = 23

  fun defaultExportFileName(projectName: String): String {
    val cleanSlug = projectName.trim()
      .replace(Regex("[^A-Za-z0-9]+"), "_")
      .trim('_')
      .take(36)
      .ifBlank { "Reparacion" }
    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
    return "Avance_${cleanSlug}_$stamp.xlsx"
  }

  fun writeWorkbookToCache(
    context: Context,
    project: Project,
    tasks: List<ProjectTask>,
    includeFutureDates: Boolean = false,
    fileName: String = defaultExportFileName(project.name),
  ): File {
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val outFile = File(exportsDir, fileName)
    val bytes = buildWorkbookBytes(
      project = project,
      tasks = tasks,
      includeFutureDates = includeFutureDates,
    )
    outFile.writeBytes(bytes)
    return outFile
  }

  fun buildTimelineRows(
    tasks: List<ProjectTask>,
    includeFutureDates: Boolean,
  ): List<RepairTimelineEntry> {
    val activeTasks = tasks
      .filter { !it.deleted }
      .sortedWith(compareBy<ProjectTask> { it.sortOrder }.thenBy { it.title })

    val rows = mutableListOf<RepairTimelineEntry>()
    activeTasks.forEach { task ->
      val stages = task.stages
      val total = stages.size.coerceAtLeast(1)
      var completedSoFar = 0
      var projectedSoFar = 0

      stages.forEachIndexed { idx, stage ->
        val workDays = normalizeStageWorkDays(stage.workDays)
        val hasPlannedFuture = includeFutureDates && !stage.completed && stage.plannedDate.isNotBlank()
        if (stage.completed) {
          completedSoFar += 1
          projectedSoFar += 1
        } else if (hasPlannedFuture) {
          projectedSoFar += 1
        }

        val statusLabel = when {
          stage.completed -> "Cumplido"
          hasPlannedFuture -> "Planificado (Tentativo)"
          workDays.isNotEmpty() -> "En proceso (Calendario)"
          else -> "Pendiente"
        }

        val dateDisplay = when {
          stage.completed && stage.completedDate.isNotBlank() -> stage.completedDate
          stage.completed -> "Cumplido"
          hasPlannedFuture -> "${stage.plannedDate} (Tentativo)"
          else -> "Sin fecha"
        }

        val workedDaysSummary = if (workDays.isEmpty()) {
          "—"
        } else {
          workDays.joinToString("\n") { wd ->
            if (wd.note.isNotBlank()) "• ${wd.date}: ${wd.note}" else "• ${wd.date}"
          }
        }

        val pctRatio: Double?
        val pctLabel: String
        when {
          stage.completed -> {
            pctRatio = (completedSoFar.toDouble() / total.toDouble()).coerceIn(0.0, 1.0)
            pctLabel = String.format(Locale.US, "%.1f%%", pctRatio * 100.0)
          }
          hasPlannedFuture -> {
            pctRatio = (projectedSoFar.toDouble() / total.toDouble()).coerceIn(0.0, 1.0)
            pctLabel = String.format(Locale.US, "%.1f%% (est.)", pctRatio * 100.0)
          }
          else -> {
            pctRatio = null
            val stepPct = 100.0 / total.toDouble()
            pctLabel = "Pendiente (+${String.format(Locale.US, "%.1f", stepPct)}%)"
          }
        }

        val obsParts = mutableListOf<String>()
        workDays.forEach { wd ->
          if (wd.note.isNotBlank()) obsParts.add("${wd.date}: ${wd.note}")
        }
        if (idx == stages.lastIndex && task.observation.isNotBlank()) {
          obsParts.add("Obs. pala: ${task.observation}")
        }
        val observationsSummary = obsParts.joinToString("\n").ifBlank { "—" }

        val remainingAfter = stages.drop(idx + 1).filter { !it.completed }
        val nextStepsSummary = if (remainingAfter.isEmpty()) {
          if (stage.completed) "Última etapa de esta unidad" else "Etapa final pendiente"
        } else {
          remainingAfter.take(4).joinToString(" → ") { nextSt ->
            if (includeFutureDates && nextSt.plannedDate.isNotBlank()) {
              "${nextSt.name} (${nextSt.plannedDate})"
            } else {
              nextSt.name
            }
          } + if (remainingAfter.size > 4) " (+${remainingAfter.size - 4} más)" else ""
        }

        val rowStyle = when {
          stage.completed -> STYLE_DONE_TEXT
          hasPlannedFuture -> STYLE_PLANNED_TEXT
          workDays.isNotEmpty() -> STYLE_PROGRESS_TEXT
          else -> STYLE_PENDING_TEXT
        }

        rows.add(
          RepairTimelineEntry(
            task = task,
            stageIndex = idx,
            stage = stage,
            statusLabel = statusLabel,
            dateDisplay = dateDisplay,
            workedDaysSummary = workedDaysSummary,
            cumulativePercentOrNull = pctRatio,
            progressDisplayLabel = pctLabel,
            observationsSummary = observationsSummary,
            nextStepsSummary = nextStepsSummary,
            styleCode = rowStyle,
          )
        )
      }
    }
    return rows
  }

  fun buildCalendarLogEntries(
    tasks: List<ProjectTask>,
    includeFutureDates: Boolean,
  ): List<RepairCalendarLogEntry> {
    val activeTasks = tasks
      .filter { !it.deleted }
      .sortedWith(compareBy<ProjectTask> { it.sortOrder }.thenBy { it.title })
    val logs = mutableListOf<RepairCalendarLogEntry>()

    activeTasks.forEach { task ->
      val ratio = (task.progressPercent.toDouble() / 100.0).coerceIn(0.0, 1.0)
      task.stages.forEach { stage ->
        val workDays = normalizeStageWorkDays(stage.workDays)
        val loggedDates = workDays.map { it.date }.toSet()
        workDays.forEach { wd ->
          val isCompSameDay = stage.completed && stage.completedDate == wd.date
          val kind = if (isCompSameDay) "Día trabajado · Cumplido" else "Día trabajado"
          logs.add(
            RepairCalendarLogEntry(
              date = wd.date,
              dateSortKey = ddMmYyyySortKey(wd.date),
              entryKind = kind,
              taskTitle = task.title,
              taskSubtitle = task.subtitle,
              stageName = stage.name,
              taskProgressRatio = ratio,
              note = wd.note.ifBlank { task.observation.ifBlank { "Avance en procedimiento" } },
              styleCode = if (isCompSameDay) STYLE_DONE_TEXT else STYLE_PROGRESS_TEXT,
            )
          )
        }
        if (stage.completed && stage.completedDate.isNotBlank() && stage.completedDate !in loggedDates) {
          logs.add(
            RepairCalendarLogEntry(
              date = stage.completedDate,
              dateSortKey = ddMmYyyySortKey(stage.completedDate),
              entryKind = "Procedimiento cumplido",
              taskTitle = task.title,
              taskSubtitle = task.subtitle,
              stageName = stage.name,
              taskProgressRatio = ratio,
              note = task.observation.ifBlank { "Etapa marcada como cumplida" },
              styleCode = STYLE_DONE_TEXT,
            )
          )
        }
        if (includeFutureDates && !stage.completed && stage.plannedDate.isNotBlank()) {
          logs.add(
            RepairCalendarLogEntry(
              date = stage.plannedDate,
              dateSortKey = ddMmYyyySortKey(stage.plannedDate),
              entryKind = "Planificado (Tentativo)",
              taskTitle = task.title,
              taskSubtitle = task.subtitle,
              stageName = stage.name,
              taskProgressRatio = ratio,
              note = "Fecha tentativa opcional (no confirmada)",
              styleCode = STYLE_PLANNED_TEXT,
            )
          )
        }
      }
    }

    return logs.sortedWith(
      compareBy<RepairCalendarLogEntry> { it.dateSortKey }
        .thenBy { it.taskTitle }
        .thenBy { it.stageName }
    )
  }

  fun buildWorkbookBytes(
    project: Project,
    tasks: List<ProjectTask>,
    includeFutureDates: Boolean = false,
  ): ByteArray {
    val activeTasks = tasks
      .filter { !it.deleted }
      .sortedWith(compareBy<ProjectTask> { it.sortOrder }.thenBy { it.title })

    val timelineRows = buildTimelineRows(activeTasks, includeFutureDates)
    val calendarLogs = buildCalendarLogEntries(activeTasks, includeFutureDates)

    val sheets = listOf(
      SheetSpec(
        sheetName = "Resumen Ejecutivo",
        xmlContent = buildExecutiveSummarySheetXml(project, activeTasks, calendarLogs, includeFutureDates),
      ),
      SheetSpec(
        sheetName = "Avance y Cronograma",
        xmlContent = buildTimelineSheetXml(project, timelineRows, includeFutureDates),
      ),
      SheetSpec(
        sheetName = "Calendario y Notas",
        xmlContent = buildCalendarSheetXml(project, calendarLogs, includeFutureDates),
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
      sheets.forEachIndexed { idx, spec ->
        writeZipEntry(zip, "xl/worksheets/sheet${idx + 1}.xml", spec.xmlContent)
      }
    }
    return baos.toByteArray()
  }

  private fun buildExecutiveSummarySheetXml(
    project: Project,
    tasks: List<ProjectTask>,
    calendarLogs: List<RepairCalendarLogEntry>,
    includeFutureDates: Boolean,
  ): String {
    val summary = computeProjectSummary(tasks, project.resolvedType)
    val generatedStamp = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date())
    val workedDaysCount = calendarLogs.count { !it.entryKind.startsWith("Planificado") }
    val plannedCount = calendarLogs.count { it.entryKind.startsWith("Planificado") }
    val pendingStepsCount = (summary.totalSteps - summary.completedSteps).coerceAtLeast(0L)

    val sb = StringBuilder()
    sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="8" topLeftCell="A9" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
    sb.append("<cols>")
    val widths = listOf(22.0, 22.0, 15.0, 14.0, 14.0, 18.0, 18.0, 34.0, 38.0)
    widths.forEachIndexed { idx, w ->
      val col = idx + 1
      sb.append("""<col min="$col" max="$col" width="$w" customWidth="1"/>""")
    }
    sb.append("</cols>")
    sb.append("<sheetData>")

    // Row 1: Title Banner
    sb.append("""<row r="1" ht="30" customHeight="1">""")
    sb.append(inlineStrCell(1, 1, "REPORTE EJECUTIVO DE AVANCE — ${project.name}", STYLE_TITLE_BANNER))
    for (c in 2..9) sb.append(inlineStrCell(c, 1, "", STYLE_TITLE_BANNER))
    sb.append("</row>")

    // Row 2: Subtitle Metadata
    val futureNote = if (includeFutureDates) "Incluidas (tentativas)" else "Omitidas (solo avance real)"
    val subtitleText = listOfNotNull(
      project.siteName.takeIf { it.isNotBlank() }?.let { "Parque: $it" },
      project.code.takeIf { it.isNotBlank() }?.let { "Código: $it" },
      "Generado: $generatedStamp",
      "Fechas futuras: $futureNote",
    ).joinToString("   |   ")
    sb.append("""<row r="2" ht="22" customHeight="1">""")
    sb.append(inlineStrCell(1, 2, subtitleText, STYLE_SUBTITLE_BANNER))
    for (c in 2..9) sb.append(inlineStrCell(c, 2, "", STYLE_SUBTITLE_BANNER))
    sb.append("</row>")

    // Row 3: Blank spacer
    sb.append("""<row r="3" ht="10" customHeight="1"/>""")

    // Row 4 & 5: KPI Summary Cards
    sb.append("""<row r="4" ht="20" customHeight="1">""")
    val kpiLabels = listOf(
      "AVANCE GLOBAL",
      "TOTAL PALAS / UNIDADES",
      "COMPLETADAS (100%)",
      "EN PROGRESO",
      "PENDIENTES",
      "ETAPAS CUMPLIDAS",
      "ETAPAS PENDIENTES",
      "DÍAS EN CALENDARIO",
      if (includeFutureDates) "HITOS FUTUROS (TENT.)" else "PROYECCIÓN FUTURA",
    )
    kpiLabels.forEachIndexed { idx, lbl ->
      sb.append(inlineStrCell(idx + 1, 4, lbl, STYLE_KPI_LABEL))
    }
    sb.append("</row>")

    sb.append("""<row r="5" ht="26" customHeight="1">""")
    val globalRatio = (summary.progressPercent / 100.0).coerceIn(0.0, 1.0)
    sb.append(numberCell(1, 5, globalRatio, STYLE_KPI_PERCENT, decimals = 4))
    sb.append(integerCell(2, 5, summary.totalTasks.toInt(), STYLE_KPI_VALUE))
    sb.append(integerCell(3, 5, summary.completedTasks.toInt(), STYLE_KPI_VALUE))
    sb.append(integerCell(4, 5, summary.partialTasks.toInt(), STYLE_KPI_VALUE))
    val pendingTasks = (summary.totalTasks - summary.completedTasks - summary.partialTasks).coerceAtLeast(0L).toInt()
    sb.append(integerCell(5, 5, pendingTasks, STYLE_KPI_VALUE))
    sb.append(integerCell(6, 5, summary.completedSteps.toInt(), STYLE_KPI_VALUE))
    sb.append(integerCell(7, 5, pendingStepsCount.toInt(), STYLE_KPI_VALUE))
    sb.append(integerCell(8, 5, workedDaysCount, STYLE_KPI_VALUE))
    if (includeFutureDates) {
      sb.append(integerCell(9, 5, plannedCount, STYLE_KPI_VALUE))
    } else {
      sb.append(inlineStrCell(9, 5, "No incluida", STYLE_KPI_VALUE))
    }
    sb.append("</row>")

    // Row 6-7 spacer & section label
    sb.append("""<row r="6" ht="10" customHeight="1"/>""")
    sb.append("""<row r="7" ht="22" customHeight="1">""")
    sb.append(inlineStrCell(1, 7, "RESUMEN POR PALA / UNIDAD DE REPARACIÓN", STYLE_KPI_LABEL))
    for (c in 2..9) sb.append(inlineStrCell(c, 7, "", STYLE_KPI_LABEL))
    sb.append("</row>")

    // Row 8: Table headers
    val headers = listOf(
      "Pala / Unidad",
      "Turbina / Referencia",
      "Etapas Cumplidas",
      "Total Etapas",
      "% Avance",
      "Estado Actual",
      "Última Fecha Registrada",
      "Próximo Paso a Completar",
      "Observación General / Notas",
    )
    sb.append("""<row r="8" ht="28" customHeight="1">""")
    headers.forEachIndexed { idx, h ->
      sb.append(inlineStrCell(idx + 1, 8, h, STYLE_HEADER))
    }
    sb.append("</row>")

    val firstDataRow = 9
    var rowNum = firstDataRow
    tasks.forEach { task ->
      val doneCount = task.stages.count { it.completed }
      val totalCount = task.stages.size
      val pctRatio = if (totalCount > 0) doneCount.toDouble() / totalCount.toDouble() else 0.0

      val allDoneDates = buildList {
        task.stages.forEach { st ->
          if (st.completed && st.completedDate.isNotBlank()) add(st.completedDate)
          st.workDays.forEach { if (it.date.isNotBlank()) add(it.date) }
        }
      }
      val latestDate = allDoneDates.maxByOrNull { ddMmYyyySortKey(it) } ?: "—"

      val nextStage = task.stages.firstOrNull { !it.completed }
      val nextStepText = when {
        totalCount == 0 -> "Sin etapas definidas"
        nextStage == null -> "Todas las etapas completadas"
        includeFutureDates && nextStage.plannedDate.isNotBlank() ->
          "${nextStage.name} (Tent: ${nextStage.plannedDate})"
        else -> nextStage.name
      }

      val statusText = when {
        totalCount > 0 && doneCount == totalCount -> "Completada"
        doneCount > 0 || task.stages.any { it.workDays.isNotEmpty() } -> "En Progreso"
        includeFutureDates && task.stages.any { it.plannedDate.isNotBlank() } -> "Planificada (Tent.)"
        else -> "Pendiente"
      }

      val (textStyle, centerStyle, pctStyle) = when (statusText) {
        "Completada" -> Triple(STYLE_DONE_TEXT, STYLE_DONE_CENTER, STYLE_DONE_PERCENT)
        "En Progreso" -> Triple(STYLE_PROGRESS_TEXT, STYLE_PROGRESS_CENTER, STYLE_PROGRESS_PERCENT)
        "Planificada (Tent.)" -> Triple(STYLE_PLANNED_TEXT, STYLE_PLANNED_CENTER, STYLE_PLANNED_PERCENT)
        else -> Triple(STYLE_PENDING_TEXT, STYLE_PENDING_CENTER, STYLE_PENDING_PERCENT)
      }

      val noteNotes = task.stages.flatMap { st ->
        normalizeStageWorkDays(st.workDays).filter { it.note.isNotBlank() }.map { "${st.name} (${it.date}): ${it.note}" }
      }
      val combinedObs = buildList {
        if (task.observation.isNotBlank()) add(task.observation)
        noteNotes.take(3).forEach { add(it) }
      }.joinToString("\n").ifBlank { "—" }

      val lineCount = maxOf(1, combinedObs.count { it == '\n' } + 1, (nextStepText.length / 30) + 1)
      val rowHeight = (lineCount * 16 + 8).coerceIn(22, 96)

      sb.append("""<row r="$rowNum" ht="$rowHeight" customHeight="1">""")
      sb.append(inlineStrCell(1, rowNum, task.title, textStyle))
      sb.append(inlineStrCell(2, rowNum, task.subtitle.ifBlank { "—" }, textStyle))
      sb.append(integerCell(3, rowNum, doneCount, centerStyle))
      sb.append(integerCell(4, rowNum, totalCount, centerStyle))
      sb.append(formulaNumberCell(5, rowNum, "IF(D$rowNum>0,C$rowNum/D$rowNum,0)", pctRatio, pctStyle, decimals = 4))
      sb.append(inlineStrCell(6, rowNum, statusText, centerStyle))
      sb.append(inlineStrCell(7, rowNum, latestDate, centerStyle))
      sb.append(inlineStrCell(8, rowNum, nextStepText, textStyle))
      sb.append(inlineStrCell(9, rowNum, combinedObs, textStyle))
      sb.append("</row>")
      rowNum++
    }

    if (tasks.isNotEmpty()) {
      val lastDataRow = rowNum - 1
      sb.append("""<row r="$rowNum" ht="26" customHeight="1">""")
      sb.append(inlineStrCell(1, rowNum, "TOTAL GENERAL", STYLE_TOTAL_LABEL))
      sb.append(inlineStrCell(2, rowNum, "${tasks.size} unidades", STYLE_TOTAL_LABEL))
      sb.append(formulaIntegerCell(3, rowNum, "SUM(C$firstDataRow:C$lastDataRow)", summary.completedSteps.toInt(), STYLE_TOTAL_INT))
      sb.append(formulaIntegerCell(4, rowNum, "SUM(D$firstDataRow:D$lastDataRow)", summary.totalSteps.toInt(), STYLE_TOTAL_INT))
      val totalRatio = if (summary.totalSteps > 0) summary.completedSteps.toDouble() / summary.totalSteps.toDouble() else 0.0
      sb.append(formulaNumberCell(5, rowNum, "IF(D$rowNum>0,C$rowNum/D$rowNum,0)", totalRatio, STYLE_TOTAL_PERCENT, decimals = 4))
      sb.append(inlineStrCell(6, rowNum, if (totalRatio >= 0.999) "Finalizado" else "Activo", STYLE_TOTAL_LABEL))
      sb.append(inlineStrCell(7, rowNum, "", STYLE_TOTAL_LABEL))
      sb.append(inlineStrCell(8, rowNum, "$pendingStepsCount etapas restantes", STYLE_TOTAL_LABEL))
      sb.append(inlineStrCell(9, rowNum, "", STYLE_TOTAL_LABEL))
      sb.append("</row>")
    }

    sb.append("</sheetData>")
    sb.append("""<mergeCells count="3">""")
    sb.append("""<mergeCell ref="A1:I1"/>""")
    sb.append("""<mergeCell ref="A2:I2"/>""")
    sb.append("""<mergeCell ref="A7:I7"/>""")
    sb.append("""</mergeCells>""")
    sb.append("</worksheet>")
    return sb.toString()
  }

  private fun buildTimelineSheetXml(
    project: Project,
    entries: List<RepairTimelineEntry>,
    includeFutureDates: Boolean,
  ): String {
    val sb = StringBuilder()
    sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="4" topLeftCell="A5" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
    sb.append("<cols>")
    val widths = listOf(20.0, 9.0, 32.0, 22.0, 20.0, 28.0, 22.0, 42.0, 38.0)
    widths.forEachIndexed { idx, w ->
      val col = idx + 1
      sb.append("""<col min="$col" max="$col" width="$w" customWidth="1"/>""")
    }
    sb.append("</cols>")
    sb.append("<sheetData>")

    sb.append("""<row r="1" ht="30" customHeight="1">""")
    sb.append(inlineStrCell(1, 1, "CRONOGRAMA DE PROCEDIMIENTOS Y AVANCE ACUMULADO — ${project.name}", STYLE_TITLE_BANNER))
    for (c in 2..9) sb.append(inlineStrCell(c, 1, "", STYLE_TITLE_BANNER))
    sb.append("</row>")

    val subtitle = if (includeFutureDates) {
      "Detalle paso a paso · Incluye fechas tentativas para procedimientos futuros (sujeto a confirmación)"
    } else {
      "Detalle paso a paso · Solo avance real y días trabajados registrados"
    }
    sb.append("""<row r="2" ht="22" customHeight="1">""")
    sb.append(inlineStrCell(1, 2, subtitle, STYLE_SUBTITLE_BANNER))
    for (c in 2..9) sb.append(inlineStrCell(c, 2, "", STYLE_SUBTITLE_BANNER))
    sb.append("</row>")
    sb.append("""<row r="3" ht="8" customHeight="1"/>""")

    val headers = listOf(
      "Pala / Unidad",
      "# Paso",
      "Procedimiento / Etapa",
      "Estado",
      if (includeFutureDates) "Fecha Cumplida / Tentativa" else "Fecha Cumplida",
      "Días Calendario Trabajados",
      "% Avance Hasta Este Punto",
      "Observaciones (Días / Pala)",
      "Siguientes Pasos a Completar",
    )
    sb.append("""<row r="4" ht="28" customHeight="1">""")
    headers.forEachIndexed { idx, h ->
      sb.append(inlineStrCell(idx + 1, 4, h, STYLE_HEADER))
    }
    sb.append("</row>")

    var rowNum = 5
    if (entries.isEmpty()) {
      sb.append("""<row r="$rowNum" ht="24" customHeight="1">""")
      sb.append(inlineStrCell(1, rowNum, "Sin procedimientos registrados todavía.", STYLE_BODY_WRAP))
      for (c in 2..9) sb.append(inlineStrCell(c, rowNum, "", STYLE_BODY_WRAP))
      sb.append("</row>")
    } else {
      entries.forEach { entry ->
        val (textStyle, centerStyle, pctStyle) = when (entry.styleCode) {
          STYLE_DONE_TEXT -> Triple(STYLE_DONE_TEXT, STYLE_DONE_CENTER, STYLE_DONE_PERCENT)
          STYLE_PLANNED_TEXT -> Triple(STYLE_PLANNED_TEXT, STYLE_PLANNED_CENTER, STYLE_PLANNED_PERCENT)
          STYLE_PROGRESS_TEXT -> Triple(STYLE_PROGRESS_TEXT, STYLE_PROGRESS_CENTER, STYLE_PROGRESS_PERCENT)
          else -> Triple(STYLE_PENDING_TEXT, STYLE_PENDING_CENTER, STYLE_PENDING_PERCENT)
        }

        val lines = maxOf(
          1,
          entry.workedDaysSummary.count { it == '\n' } + 1,
          entry.observationsSummary.count { it == '\n' } + 1,
          (entry.nextStepsSummary.length / 34) + 1,
        )
        val rowHeight = (lines * 15 + 8).coerceIn(22, 120)

        sb.append("""<row r="$rowNum" ht="$rowHeight" customHeight="1">""")
        sb.append(inlineStrCell(1, rowNum, entry.task.title, textStyle))
        sb.append(integerCell(2, rowNum, entry.stageIndex + 1, centerStyle))
        sb.append(inlineStrCell(3, rowNum, entry.stage.name, textStyle))
        sb.append(inlineStrCell(4, rowNum, entry.statusLabel, centerStyle))
        sb.append(inlineStrCell(5, rowNum, entry.dateDisplay, centerStyle))
        sb.append(inlineStrCell(6, rowNum, entry.workedDaysSummary, textStyle))
        if (entry.cumulativePercentOrNull != null && !entry.progressDisplayLabel.contains("(est.)")) {
          sb.append(numberCell(7, rowNum, entry.cumulativePercentOrNull, pctStyle, decimals = 4))
        } else {
          sb.append(inlineStrCell(7, rowNum, entry.progressDisplayLabel, centerStyle))
        }
        sb.append(inlineStrCell(8, rowNum, entry.observationsSummary, textStyle))
        sb.append(inlineStrCell(9, rowNum, entry.nextStepsSummary, textStyle))
        sb.append("</row>")
        rowNum++
      }
    }

    sb.append("</sheetData>")
    sb.append("""<mergeCells count="2">""")
    sb.append("""<mergeCell ref="A1:I1"/>""")
    sb.append("""<mergeCell ref="A2:I2"/>""")
    sb.append("""</mergeCells>""")
    sb.append("</worksheet>")
    return sb.toString()
  }

  private fun buildCalendarSheetXml(
    project: Project,
    logs: List<RepairCalendarLogEntry>,
    includeFutureDates: Boolean,
  ): String {
    val sb = StringBuilder()
    sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="4" topLeftCell="A5" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
    sb.append("<cols>")
    val widths = listOf(16.0, 24.0, 20.0, 20.0, 32.0, 16.0, 48.0)
    widths.forEachIndexed { idx, w ->
      val col = idx + 1
      sb.append("""<col min="$col" max="$col" width="$w" customWidth="1"/>""")
    }
    sb.append("</cols>")
    sb.append("<sheetData>")

    sb.append("""<row r="1" ht="30" customHeight="1">""")
    sb.append(inlineStrCell(1, 1, "BITÁCORA DE CALENDARIO Y OBSERVACIONES DIARIAS — ${project.name}", STYLE_TITLE_BANNER))
    for (c in 2..7) sb.append(inlineStrCell(c, 1, "", STYLE_TITLE_BANNER))
    sb.append("</row>")

    val sub = if (includeFutureDates) {
      "Registro cronológico por día de intervención (incluye fechas futuras tentativas activadas)"
    } else {
      "Registro cronológico por día trabajado y fechas de cumplimiento"
    }
    sb.append("""<row r="2" ht="22" customHeight="1">""")
    sb.append(inlineStrCell(1, 2, sub, STYLE_SUBTITLE_BANNER))
    for (c in 2..7) sb.append(inlineStrCell(c, 2, "", STYLE_SUBTITLE_BANNER))
    sb.append("</row>")
    sb.append("""<row r="3" ht="8" customHeight="1"/>""")

    val headers = listOf(
      "Fecha",
      "Tipo de Registro",
      "Pala / Unidad",
      "Turbina / Ref.",
      "Procedimiento",
      "% Unidad Actual",
      "Observación del Día",
    )
    sb.append("""<row r="4" ht="28" customHeight="1">""")
    headers.forEachIndexed { idx, h ->
      sb.append(inlineStrCell(idx + 1, 4, h, STYLE_HEADER))
    }
    sb.append("</row>")

    var rowNum = 5
    if (logs.isEmpty()) {
      sb.append("""<row r="$rowNum" ht="24" customHeight="1">""")
      sb.append(inlineStrCell(1, rowNum, "Sin días registrados en calendario todavía. Usa el icono de calendario en cada procedimiento.", STYLE_BODY_WRAP))
      for (c in 2..7) sb.append(inlineStrCell(c, rowNum, "", STYLE_BODY_WRAP))
      sb.append("</row>")
    } else {
      logs.forEach { log ->
        val (textStyle, centerStyle, pctStyle) = when (log.styleCode) {
          STYLE_DONE_TEXT -> Triple(STYLE_DONE_TEXT, STYLE_DONE_CENTER, STYLE_DONE_PERCENT)
          STYLE_PLANNED_TEXT -> Triple(STYLE_PLANNED_TEXT, STYLE_PLANNED_CENTER, STYLE_PLANNED_PERCENT)
          STYLE_PROGRESS_TEXT -> Triple(STYLE_PROGRESS_TEXT, STYLE_PROGRESS_CENTER, STYLE_PROGRESS_PERCENT)
          else -> Triple(STYLE_PENDING_TEXT, STYLE_PENDING_CENTER, STYLE_PENDING_PERCENT)
        }
        val lineCount = maxOf(1, (log.note.length / 42) + 1)
        val rowHeight = (lineCount * 15 + 8).coerceIn(22, 96)

        sb.append("""<row r="$rowNum" ht="$rowHeight" customHeight="1">""")
        sb.append(inlineStrCell(1, rowNum, log.date, centerStyle))
        sb.append(inlineStrCell(2, rowNum, log.entryKind, centerStyle))
        sb.append(inlineStrCell(3, rowNum, log.taskTitle, textStyle))
        sb.append(inlineStrCell(4, rowNum, log.taskSubtitle.ifBlank { "—" }, textStyle))
        sb.append(inlineStrCell(5, rowNum, log.stageName, textStyle))
        sb.append(numberCell(6, rowNum, log.taskProgressRatio, pctStyle, decimals = 4))
        sb.append(inlineStrCell(7, rowNum, log.note, textStyle))
        sb.append("</row>")
        rowNum++
      }
    }

    sb.append("</sheetData>")
    sb.append("""<mergeCells count="2">""")
    sb.append("""<mergeCell ref="A1:G1"/>""")
    sb.append("""<mergeCell ref="A2:G2"/>""")
    sb.append("""</mergeCells>""")
    sb.append("</worksheet>")
    return sb.toString()
  }

  private fun buildContentTypesXml(sheetCount: Int): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
    append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/>""")
    append("""<Default Extension="xml" ContentType="application/xml"/>""")
    append("""<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
    append("""<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""")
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
      """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>""" +
      """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>""" +
      """</Relationships>"""

  private fun buildCorePropsXml(): String {
    val isoNow = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
      timeZone = java.util.TimeZone.getTimeZone("UTC")
    }.format(Date())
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
    append("""<Application>Microsoft Excel</Application>""")
    append("""<DocSecurity>0</DocSecurity>""")
    append("""<ScaleCrop>false</ScaleCrop>""")
    append("""<HeadingPairs><vt:vector size="2" baseType="variant"><vt:variant><vt:lpstr>Hojas de cálculo</vt:lpstr></vt:variant><vt:variant><vt:i4>${sheets.size}</vt:i4></vt:variant></vt:vector></HeadingPairs>""")
    append("""<TitlesOfParts><vt:vector size="${sheets.size}" baseType="lpstr">""")
    sheets.forEach { spec ->
      append("""<vt:lpstr>${escapeXml(spec.sheetName)}</vt:lpstr>""")
    }
    append("""</vt:vector></TitlesOfParts>""")
    append("""<LinksUpToDate>false</LinksUpToDate>""")
    append("""<SharedDoc>false</SharedDoc>""")
    append("""<HyperlinksChanged>false</HyperlinksChanged>""")
    append("""<AppVersion>16.0300</AppVersion>""")
    append("""</Properties>""")
  }

  private fun buildWorkbookXml(sheets: List<SheetSpec>): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
    append("""<bookViews><workbookView xWindow="0" yWindow="0" windowWidth="28800" windowHeight="17400"/></bookViews>""")
    append("<sheets>")
    sheets.forEachIndexed { index, spec ->
      val idx = index + 1
      append("""<sheet name="${escapeXml(spec.sheetName)}" sheetId="$idx" r:id="rId$idx"/>""")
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
    val styleId = sheetCount + 1
    append("""<Relationship Id="rId$styleId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
    append("</Relationships>")
  }

  private fun buildStylesXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
      """<numFmts count="1">""" +
      """<numFmt numFmtId="164" formatCode="0.0%"/>""" +
      """</numFmts>""" +
      """<fonts count="8">""" +
      // 0: Body
      """<font><sz val="10"/><color rgb="FF1A1C19"/><name val="Calibri"/></font>""" +
      // 1: White bold title 14
      """<font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
      // 2: White bold header 11
      """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
      // 3: Subtitle slate 10 italic
      """<font><i/><sz val="10"/><color rgb="FF1B4332"/><name val="Calibri"/></font>""" +
      // 4: Bold dark green (KPI / Done / Totals)
      """<font><b/><sz val="10"/><color rgb="FF1B4332"/><name val="Calibri"/></font>""" +
      // 5: Bold blue (In Progress)
      """<font><b/><sz val="10"/><color rgb="FF084298"/><name val="Calibri"/></font>""" +
      // 6: Bold amber (Planned Future)
      """<font><b/><sz val="10"/><color rgb="FF795500"/><name val="Calibri"/></font>""" +
      // 7: Muted slate (Pending)
      """<font><sz val="10"/><color rgb="FF495057"/><name val="Calibri"/></font>""" +
      """</fonts>""" +
      """<fills count="9">""" +
      """<fill><patternFill patternType="none"/></fill>""" +
      """<fill><patternFill patternType="gray125"/></fill>""" +
      // 2: Dark emerald title banner
      """<fill><patternFill patternType="solid"><fgColor rgb="FF1B4332"/><bgColor indexed="64"/></patternFill></fill>""" +
      // 3: Medium emerald header
      """<fill><patternFill patternType="solid"><fgColor rgb="FF2D6A4F"/><bgColor indexed="64"/></patternFill></fill>""" +
      // 4: Soft green subtitle / KPI / done
      """<fill><patternFill patternType="solid"><fgColor rgb="FFD8F3DC"/><bgColor indexed="64"/></patternFill></fill>""" +
      // 5: Very soft mint KPI value / subtitle
      """<fill><patternFill patternType="solid"><fgColor rgb="FFEBF7EE"/><bgColor indexed="64"/></patternFill></fill>""" +
      // 6: Soft blue (In progress)
      """<fill><patternFill patternType="solid"><fgColor rgb="FFCFE2FF"/><bgColor indexed="64"/></patternFill></fill>""" +
      // 7: Soft amber (Planned tentative)
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFFF1C7"/><bgColor indexed="64"/></patternFill></fill>""" +
      // 8: Neutral pending
      """<fill><patternFill patternType="solid"><fgColor rgb="FFF5F7F6"/><bgColor indexed="64"/></patternFill></fill>""" +
      """</fills>""" +
      """<borders count="2">""" +
      """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
      """<border><left style="thin"><color rgb="FFCBD5CE"/></left><right style="thin"><color rgb="FFCBD5CE"/></right><top style="thin"><color rgb="FFCBD5CE"/></top><bottom style="thin"><color rgb="FFCBD5CE"/></bottom><diagonal/></border>""" +
      """</borders>""" +
      """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
      """<cellXfs count="24">""" +
      // 0: STYLE_BODY
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>""" +
      // 1: STYLE_BODY_WRAP
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>""" +
      // 2: STYLE_BODY_CENTER
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 3: STYLE_TITLE_BANNER
      """<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      // 4: STYLE_SUBTITLE_BANNER
      """<xf numFmtId="0" fontId="3" fillId="5" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      // 5: STYLE_HEADER
      """<xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 6: STYLE_KPI_LABEL
      """<xf numFmtId="0" fontId="4" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 7: STYLE_KPI_VALUE
      """<xf numFmtId="0" fontId="4" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 8: STYLE_KPI_PERCENT
      """<xf numFmtId="164" fontId="4" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 9: STYLE_TOTAL_LABEL
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>""" +
      // 10: STYLE_TOTAL_INT
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 11: STYLE_TOTAL_PERCENT
      """<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 12: STYLE_DONE_TEXT
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>""" +
      // 13: STYLE_DONE_CENTER
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 14: STYLE_DONE_PERCENT
      """<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 15: STYLE_PROGRESS_TEXT
      """<xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>""" +
      // 16: STYLE_PROGRESS_CENTER
      """<xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 17: STYLE_PROGRESS_PERCENT
      """<xf numFmtId="164" fontId="5" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 18: STYLE_PLANNED_TEXT
      """<xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>""" +
      // 19: STYLE_PLANNED_CENTER
      """<xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 20: STYLE_PLANNED_PERCENT
      """<xf numFmtId="164" fontId="6" fillId="7" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 21: STYLE_PENDING_TEXT
      """<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>""" +
      // 22: STYLE_PENDING_CENTER
      """<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 23: STYLE_PENDING_PERCENT
      """<xf numFmtId="164" fontId="7" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      """</cellXfs>""" +
      """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""" +
      """<dxfs count="0"/>""" +
      """<tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>""" +
      """</styleSheet>"""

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

  private fun numberCell(col: Int, row: Int, value: Double, style: Int, decimals: Int = 2): String {
    val safe = if (value.isFinite()) value else 0.0
    val formatted = String.format(Locale.US, "%.${decimals}f", safe)
    return """<c r="${cellRef(col, row)}" s="$style"><v>$formatted</v></c>"""
  }

  private fun formulaIntegerCell(col: Int, row: Int, formula: String, cached: Int, style: Int): String =
    """<c r="${cellRef(col, row)}" s="$style"><f>${escapeXml(formula)}</f><v>$cached</v></c>"""

  private fun formulaNumberCell(
    col: Int,
    row: Int,
    formula: String,
    cached: Double,
    style: Int,
    decimals: Int = 2,
  ): String {
    val safe = if (cached.isFinite()) cached else 0.0
    val formatted = String.format(Locale.US, "%.${decimals}f", safe)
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
