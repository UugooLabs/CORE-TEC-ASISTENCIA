package com.example.export

import android.content.Context
import com.example.model.Project
import com.example.model.ProjectTask
import com.example.model.TaskStage
import com.example.model.computeProjectSummary
import com.example.model.ddMmYyyySortKey
import com.example.model.normalizeOptionalPercent
import com.example.model.normalizeStageWorkDays
import com.example.model.resolvedRepairDateCalibratedPercent
import com.example.model.resolvedRepairReportedPercent
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.math.roundToInt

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

data class ChecklistBladeCell(
  val taskId: String,
  val applicable: Boolean,
  val completed: Boolean,
  val isPreRepair: Boolean,
  val hasWorkActivity: Boolean,
  val displayText: String,
  val centerStyle: Int,
)

data class ChecklistMatrixRow(
  val stepNumber: Int,
  val stepName: String,
  val isPreRepairRow: Boolean,
  val cells: List<ChecklistBladeCell>,
  val doneCount: Int,
  val applicableCount: Int,
  val cumulativeRatio: Double?,
  val cumulativeIsEstimated: Boolean,
  val cumulativeDisplay: String,
  val observations: String,
)

object RepairProgressExcelExporter {

  const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

  private data class SheetSpec(
    val sheetName: String,
    val xmlContent: String,
  )

  private data class CanonicalStepKey(
    val key: String,
    val displayName: String,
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
  private const val STYLE_BAR_DONE = 24
  private const val STYLE_BAR_BODY = 25
  private const val STYLE_GANTT_DONE = 26
  private const val STYLE_GANTT_SPAN = 27
  private const val STYLE_GANTT_WORK = 28
  private const val STYLE_GANTT_PRE = 29
  private const val STYLE_GANTT_PLAN = 30
  private const val STYLE_GANTT_PLAN_SPAN = 31
  private const val STYLE_HEADER_MONTH = 32

  private val SPANISH_MONTHS_SHORT = listOf(
    "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
    "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
  )

  private fun fmtPct1(value: Double): String = String.format(Locale.US, "%.1f%%", value)

  private fun renderVisualBar(ratio: Double): String {
    val clamped = ratio.coerceIn(0.0, 1.0)
    val filled = (clamped * 10.0).roundToInt().coerceIn(0, 10)
    val pctInt = (clamped * 100.0).roundToInt().coerceIn(0, 100)
    return "${"█".repeat(filled)}${"░".repeat(10 - filled)}  $pctInt%"
  }

  private fun normalizeStepKey(name: String): String =
    name.trim().lowercase(Locale.ROOT).replace(Regex("\\s+"), " ")

  private fun monthYearTitle(ddMmYyyy: String): String {
    val parts = ddMmYyyy.split("/")
    if (parts.size != 3) return "Calendario"
    val m = parts[1].toIntOrNull() ?: return "Calendario"
    val y = parts[2].toIntOrNull() ?: return "Calendario"
    val mName = SPANISH_MONTHS_SHORT.getOrNull(m - 1) ?: return "Calendario"
    return "$mName $y"
  }

  private fun shortDayMonth(ddMmYyyy: String): String {
    val parts = ddMmYyyy.split("/")
    return if (parts.size >= 2) "${parts[0]}/${parts[1]}" else ddMmYyyy
  }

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
    includeNextSteps: Boolean = true,
    includeGanttSheet: Boolean = true,
    includeCalendarSheet: Boolean = true,
    includePreRepair: Boolean = true,
    includeObservations: Boolean = true,
    fileName: String = defaultExportFileName(project.name),
  ): File {
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val outFile = File(exportsDir, fileName)
    val bytes = buildWorkbookBytes(
      project = project,
      tasks = tasks,
      includeFutureDates = includeFutureDates,
      includeNextSteps = includeNextSteps,
      includeGanttSheet = includeGanttSheet,
      includeCalendarSheet = includeCalendarSheet,
      includePreRepair = includePreRepair,
      includeObservations = includeObservations,
    )
    outFile.writeBytes(bytes)
    return outFile
  }

  private data class StageCumulativeSnapshot(
    val ratio: Double?,
    val isEstimated: Boolean,
  )

  private fun computeTaskStageCumulatives(
    task: ProjectTask,
    includeFutureDates: Boolean,
  ): Map<String, StageCumulativeSnapshot> {
    val stages = task.stages
    val total = stages.size.coerceAtLeast(1)
    val unitCal = normalizeOptionalPercent(task.calibratedProgressPercent)
    val lastCompletedIdx = stages.indexOfLast { it.completed }
    var completedSoFar = 0
    var projectedSoFar = 0
    val map = linkedMapOf<String, StageCumulativeSnapshot>()

    stages.forEachIndexed { idx, stage ->
      val workDays = normalizeStageWorkDays(stage.workDays)
      val hasPlannedFuture = includeFutureDates && !stage.completed && stage.plannedDate.isNotBlank()
      if (stage.completed) {
        completedSoFar += 1
        projectedSoFar += 1
      } else if (hasPlannedFuture) {
        projectedSoFar += 1
      }
      val stageCal = normalizeOptionalPercent(stage.calibratedPercent)
      val latestDayCal = workDays.lastOrNull { normalizeOptionalPercent(it.calibratedPercent) != null }
        ?.let { normalizeOptionalPercent(it.calibratedPercent) }

      val snap = when {
        stage.completed -> {
          val chosen = stageCal ?: latestDayCal ?: (if (idx == lastCompletedIdx) unitCal else null)
          val ratio = ((chosen ?: ((completedSoFar.toDouble() * 100.0) / total.toDouble())) / 100.0).coerceIn(0.0, 1.0)
          StageCumulativeSnapshot(ratio = ratio, isEstimated = false)
        }
        hasPlannedFuture -> {
          val chosen = stageCal ?: latestDayCal
          val ratio = ((chosen ?: ((projectedSoFar.toDouble() * 100.0) / total.toDouble())) / 100.0).coerceIn(0.0, 1.0)
          StageCumulativeSnapshot(ratio = ratio, isEstimated = true)
        }
        (stageCal ?: latestDayCal) != null -> {
          val chosen = (stageCal ?: latestDayCal)!!
          StageCumulativeSnapshot(ratio = (chosen / 100.0).coerceIn(0.0, 1.0), isEstimated = false)
        }
        else -> StageCumulativeSnapshot(ratio = null, isEstimated = false)
      }
      map[normalizeStepKey(stage.name)] = snap
    }
    return map
  }

  fun buildChecklistMatrix(
    tasks: List<ProjectTask>,
    includeFutureDates: Boolean,
    includeNextSteps: Boolean = true,
    includePreRepair: Boolean = true,
    includeObservations: Boolean = true,
  ): List<ChecklistMatrixRow> {
    val activeTasks = tasks
      .filter { !it.deleted }
      .sortedWith(compareBy<ProjectTask> { it.sortOrder }.thenBy { it.title })
    if (activeTasks.isEmpty()) return emptyList()

    val rows = mutableListOf<ChecklistMatrixRow>()

    // Row 0: Pre-repair worked days (optional, 1 row per date)
    val anyPreRepair = includePreRepair && activeTasks.any { normalizeStageWorkDays(it.preRepairWorkDays).isNotEmpty() }
    if (anyPreRepair) {
      val preDaysByTaskId = activeTasks.associate { it.id to normalizeStageWorkDays(it.preRepairWorkDays) }
      val allPreDates = preDaysByTaskId.values
        .flatten()
        .map { it.date }
        .filter { it.isNotBlank() }
        .distinct()
        .sortedBy { ddMmYyyySortKey(it) }

      allPreDates.forEach { dateStr ->
        val obsList = mutableListOf<String>()
        val preCalRatios = mutableListOf<Double>()
        var preDoneCount = 0
        val preCells = activeTasks.map { task ->
          val wd = preDaysByTaskId[task.id].orEmpty().firstOrNull { it.date == dateStr }
          if (wd == null) {
            ChecklistBladeCell(
              taskId = task.id,
              applicable = true,
              completed = false,
              isPreRepair = true,
              hasWorkActivity = false,
              displayText = "—",
              centerStyle = STYLE_PENDING_CENTER,
            )
          } else {
            preDoneCount += 1
            val dayCal = normalizeOptionalPercent(wd.calibratedPercent)
            if (dayCal != null) {
              preCalRatios.add((dayCal / 100.0).coerceIn(0.0, 1.0))
            }
            if (includeObservations && wd.note.isNotBlank()) {
              obsList.add("${task.title}: ${wd.note}")
            }
            ChecklistBladeCell(
              taskId = task.id,
              applicable = true,
              completed = true,
              isPreRepair = true,
              hasWorkActivity = true,
              displayText = "◆ $dateStr",
              centerStyle = STYLE_PROGRESS_CENTER,
            )
          }
        }
        val preRatio = if (preCalRatios.isNotEmpty()) preCalRatios.average().coerceIn(0.0, 1.0) else null
        rows.add(
          ChecklistMatrixRow(
            stepNumber = 0,
            stepName = "Trabajos previos a la reparación",
            isPreRepairRow = true,
            cells = preCells,
            doneCount = preDoneCount,
            applicableCount = activeTasks.size,
            cumulativeRatio = preRatio,
            cumulativeIsEstimated = false,
            cumulativeDisplay = preRatio?.let { fmtPct1(it * 100.0) } ?: "Previo",
            observations = if (includeObservations) obsList.take(4).joinToString(" | ").ifBlank { "—" } else "—",
          )
        )
      }
    }

    val stageCumulativesByTaskId = activeTasks.associate { it.id to computeTaskStageCumulatives(it, includeFutureDates) }

    // Collect canonical ordered procedures across all blades
    val orderedSteps = mutableListOf<CanonicalStepKey>()
    val seenKeys = mutableSetOf<String>()
    activeTasks.forEach { task ->
      task.stages.forEach { stage ->
        val k = normalizeStepKey(stage.name)
        if (k.isNotEmpty() && seenKeys.add(k)) {
          orderedSteps.add(CanonicalStepKey(key = k, displayName = stage.name.trim()))
        }
      }
    }

    var displayStepNum = 1
    orderedSteps.forEach { canon ->
      val matchedByTaskId = activeTasks.associate { it.id to it.stages.firstOrNull { st -> normalizeStepKey(st.name) == canon.key } }
      val applicableCount = matchedByTaskId.values.count { it != null }.coerceAtLeast(1)
      var hasAnyActivity = false
      var hasAnyFuturePlan = false
      val dateSet = linkedSetOf<String>()
      var hasDatelessCompleted = false

      activeTasks.forEach { task ->
        val matched = matchedByTaskId[task.id] ?: return@forEach
        val workDays = normalizeStageWorkDays(matched.workDays)
        val planned = matched.plannedDate.trim()
        val hasFuture = includeFutureDates && !matched.completed && planned.isNotBlank()
        val stepCal = normalizeOptionalPercent(matched.calibratedPercent)
        if (matched.completed || workDays.isNotEmpty() || stepCal != null) {
          hasAnyActivity = true
        }
        if (hasFuture) {
          hasAnyFuturePlan = true
        }
        workDays.forEach { wd ->
          if (wd.date.isNotBlank()) dateSet.add(wd.date)
        }
        if (matched.completed) {
          val compDate = matched.completedDate.trim()
          if (compDate.isNotBlank()) dateSet.add(compDate) else hasDatelessCompleted = true
        }
        if (hasFuture) {
          dateSet.add(planned)
        }
      }

      if (!includeNextSteps && !hasAnyActivity && !hasAnyFuturePlan) {
        return@forEach
      }

      val stepNumberForRows = displayStepNum++
      val sortedDates = dateSet.sortedBy { ddMmYyyySortKey(it) }

      if (sortedDates.isEmpty()) {
        val actualRatios = mutableListOf<Double>()
        var doneCount = 0
        val bladeCells = activeTasks.map { task ->
          val matched = matchedByTaskId[task.id]
          when {
            matched == null -> ChecklistBladeCell(
              taskId = task.id,
              applicable = false,
              completed = false,
              isPreRepair = false,
              hasWorkActivity = false,
              displayText = "N/A",
              centerStyle = STYLE_PENDING_CENTER,
            )
            matched.completed -> {
              doneCount += 1
              val snap = stageCumulativesByTaskId[task.id]?.get(canon.key)
              if (snap?.ratio != null && !snap.isEstimated) actualRatios.add(snap.ratio)
              ChecklistBladeCell(
                taskId = task.id,
                applicable = true,
                completed = true,
                isPreRepair = false,
                hasWorkActivity = true,
                displayText = "✓ Cumplido",
                centerStyle = STYLE_DONE_CENTER,
              )
            }
            else -> {
              val snap = stageCumulativesByTaskId[task.id]?.get(canon.key)
              if (snap?.ratio != null && !snap.isEstimated) actualRatios.add(snap.ratio)
              ChecklistBladeCell(
                taskId = task.id,
                applicable = true,
                completed = false,
                isPreRepair = false,
                hasWorkActivity = false,
                displayText = "[ ] Pendiente",
                centerStyle = STYLE_PENDING_CENTER,
              )
            }
          }
        }
        val cumRatio = if (actualRatios.isNotEmpty()) actualRatios.average().coerceIn(0.0, 1.0) else null
        rows.add(
          ChecklistMatrixRow(
            stepNumber = stepNumberForRows,
            stepName = canon.displayName,
            isPreRepairRow = false,
            cells = bladeCells,
            doneCount = doneCount,
            applicableCount = applicableCount,
            cumulativeRatio = cumRatio,
            cumulativeIsEstimated = false,
            cumulativeDisplay = cumRatio?.let { fmtPct1(it * 100.0) } ?: "—",
            observations = "—",
          )
        )
      } else {
        sortedDates.forEach { dateStr ->
          val obsParts = mutableListOf<String>()
          var doneCount = 0
          val actualRatios = mutableListOf<Double>()
          val estimatedRatios = mutableListOf<Double>()

          val bladeCells = activeTasks.map { task ->
            val matched = matchedByTaskId[task.id]
            if (matched == null) {
              ChecklistBladeCell(
                taskId = task.id,
                applicable = false,
                completed = false,
                isPreRepair = false,
                hasWorkActivity = false,
                displayText = "N/A",
                centerStyle = STYLE_PENDING_CENTER,
              )
            } else {
              val workDays = normalizeStageWorkDays(matched.workDays)
              val wdOnD = workDays.firstOrNull { it.date == dateStr }
              val compDate = if (matched.completed) matched.completedDate.trim() else ""
              val planned = matched.plannedDate.trim()
              val isCompOnD = matched.completed && compDate == dateStr
              val isPlannedOnD = includeFutureDates && !matched.completed && planned == dateStr

              if (includeObservations && wdOnD != null && wdOnD.note.isNotBlank()) {
                obsParts.add("${task.title}: ${wdOnD.note}")
              }

              when {
                isCompOnD -> {
                  doneCount += 1
                  val dayRatio = normalizeOptionalPercent(wdOnD?.calibratedPercent)?.div(100.0)
                  val snapRatio = stageCumulativesByTaskId[task.id]?.get(canon.key)?.ratio
                  val chosenRatio = (dayRatio ?: snapRatio)?.coerceIn(0.0, 1.0)
                  if (chosenRatio != null) actualRatios.add(chosenRatio)
                  ChecklistBladeCell(
                    taskId = task.id,
                    applicable = true,
                    completed = true,
                    isPreRepair = false,
                    hasWorkActivity = true,
                    displayText = "✓ $dateStr",
                    centerStyle = STYLE_DONE_CENTER,
                  )
                }
                wdOnD != null -> {
                  val dayRatio = normalizeOptionalPercent(wdOnD.calibratedPercent)?.div(100.0)?.coerceIn(0.0, 1.0)
                  if (dayRatio != null) actualRatios.add(dayRatio)
                  ChecklistBladeCell(
                    taskId = task.id,
                    applicable = true,
                    completed = false,
                    isPreRepair = false,
                    hasWorkActivity = true,
                    displayText = "◷ $dateStr",
                    centerStyle = STYLE_PROGRESS_CENTER,
                  )
                }
                isPlannedOnD -> {
                  val snapRatio = stageCumulativesByTaskId[task.id]?.get(canon.key)?.ratio
                  if (snapRatio != null) estimatedRatios.add(snapRatio.coerceIn(0.0, 1.0))
                  ChecklistBladeCell(
                    taskId = task.id,
                    applicable = true,
                    completed = false,
                    isPreRepair = false,
                    hasWorkActivity = false,
                    displayText = "◌ Tent. $dateStr",
                    centerStyle = STYLE_PLANNED_CENTER,
                  )
                }
                else -> ChecklistBladeCell(
                  taskId = task.id,
                  applicable = true,
                  completed = false,
                  isPreRepair = false,
                  hasWorkActivity = false,
                  displayText = "—",
                  centerStyle = STYLE_PENDING_CENTER,
                )
              }
            }
          }

          val cumRatio: Double?
          val cumEst: Boolean
          val cumDisp: String
          when {
            actualRatios.isNotEmpty() -> {
              cumRatio = actualRatios.average().coerceIn(0.0, 1.0)
              cumEst = false
              cumDisp = fmtPct1(cumRatio * 100.0)
            }
            estimatedRatios.isNotEmpty() -> {
              cumRatio = estimatedRatios.average().coerceIn(0.0, 1.0)
              cumEst = true
              cumDisp = "${fmtPct1(cumRatio * 100.0)} (est.)"
            }
            else -> {
              cumRatio = null
              cumEst = false
              cumDisp = "—"
            }
          }

          rows.add(
            ChecklistMatrixRow(
              stepNumber = stepNumberForRows,
              stepName = canon.displayName,
              isPreRepairRow = false,
              cells = bladeCells,
              doneCount = doneCount,
              applicableCount = applicableCount,
              cumulativeRatio = cumRatio,
              cumulativeIsEstimated = cumEst,
              cumulativeDisplay = cumDisp,
              observations = if (includeObservations) obsParts.take(4).joinToString(" | ").ifBlank { "—" } else "—",
            )
          )
        }

        if (hasDatelessCompleted) {
          val actualRatios = mutableListOf<Double>()
          var doneCount = 0
          val datelessCells = activeTasks.map { task ->
            val matched = matchedByTaskId[task.id]
            if (matched != null && matched.completed && matched.completedDate.trim().isBlank()) {
              doneCount += 1
              val snap = stageCumulativesByTaskId[task.id]?.get(canon.key)
              if (snap?.ratio != null && !snap.isEstimated) actualRatios.add(snap.ratio)
              ChecklistBladeCell(
                taskId = task.id,
                applicable = true,
                completed = true,
                isPreRepair = false,
                hasWorkActivity = true,
                displayText = "✓ Cumplido",
                centerStyle = STYLE_DONE_CENTER,
              )
            } else {
              ChecklistBladeCell(
                taskId = task.id,
                applicable = matched != null,
                completed = false,
                isPreRepair = false,
                hasWorkActivity = false,
                displayText = if (matched == null) "N/A" else "—",
                centerStyle = STYLE_PENDING_CENTER,
              )
            }
          }
          val cumRatio = if (actualRatios.isNotEmpty()) actualRatios.average().coerceIn(0.0, 1.0) else null
          rows.add(
            ChecklistMatrixRow(
              stepNumber = stepNumberForRows,
              stepName = canon.displayName,
              isPreRepairRow = false,
              cells = datelessCells,
              doneCount = doneCount,
              applicableCount = applicableCount,
              cumulativeRatio = cumRatio,
              cumulativeIsEstimated = false,
              cumulativeDisplay = cumRatio?.let { fmtPct1(it * 100.0) } ?: "—",
              observations = "—",
            )
          )
        }
      }
    }

    return rows
  }

  fun buildTimelineRows(
    tasks: List<ProjectTask>,
    includeFutureDates: Boolean,
    includeNextSteps: Boolean = true,
    includePreRepair: Boolean = true,
  ): List<RepairTimelineEntry> {
    val activeTasks = tasks
      .filter { !it.deleted }
      .sortedWith(compareBy<ProjectTask> { it.sortOrder }.thenBy { it.title })

    val rows = mutableListOf<RepairTimelineEntry>()
    activeTasks.forEach { task ->
      val stages = task.stages
      val total = stages.size.coerceAtLeast(1)
      val preWorkDays = if (includePreRepair) normalizeStageWorkDays(task.preRepairWorkDays) else emptyList()
      val unitCal = normalizeOptionalPercent(task.calibratedProgressPercent)
      val pendingAllStagesSummary = stages.filter { !it.completed }.let { pending ->
        if (pending.isEmpty()) {
          "Todas las etapas completadas"
        } else {
          pending.take(4).joinToString(" → ") { st ->
            if (includeFutureDates && st.plannedDate.isNotBlank()) "${st.name} (${st.plannedDate})" else st.name
          } + if (pending.size > 4) " (+${pending.size - 4} más)" else ""
        }
      }

      // 1) Pre-repair worked days (before Stage 1)
      preWorkDays.forEach { wd ->
        val dayCal = normalizeOptionalPercent(wd.calibratedPercent)
        val calTag = dayCal?.let { " [${fmtPct1(it)}]" }.orEmpty()
        val bullet = buildString {
          append("• ")
          append(wd.date)
          append(calTag)
          if (wd.note.isNotBlank()) append(": ${wd.note}")
        }
        rows.add(
          RepairTimelineEntry(
            task = task,
            stageIndex = -1,
            stage = TaskStage(
              stageId = "pre_${wd.date}",
              name = "Trabajos previos a la reparación",
              completed = false,
              workDays = listOf(wd),
              calibratedPercent = dayCal,
            ),
            statusLabel = "Trabajo previo",
            dateDisplay = wd.date,
            workedDaysSummary = bullet,
            cumulativePercentOrNull = dayCal?.let { (it / 100.0).coerceIn(0.0, 1.0) },
            progressDisplayLabel = dayCal?.let { fmtPct1(it) } ?: "Previo",
            observationsSummary = wd.note.ifBlank { "Trabajos previos a la primera reparación" },
            nextStepsSummary = if (includeNextSteps) pendingAllStagesSummary else "",
            styleCode = STYLE_PROGRESS_TEXT,
          )
        )
      }

      // 2) Stages
      val lastCompletedIdx = stages.indexOfLast { it.completed }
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

        if (!includeNextSteps && !stage.completed && workDays.isEmpty() && !hasPlannedFuture) {
          return@forEachIndexed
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
            val calTag = normalizeOptionalPercent(wd.calibratedPercent)?.let { " [${fmtPct1(it)}]" }.orEmpty()
            if (wd.note.isNotBlank()) "• ${wd.date}$calTag: ${wd.note}" else "• ${wd.date}$calTag"
          }
        }

        val stageCal = normalizeOptionalPercent(stage.calibratedPercent)
        val latestDayCal = workDays.lastOrNull { normalizeOptionalPercent(it.calibratedPercent) != null }
          ?.let { normalizeOptionalPercent(it.calibratedPercent) }

        val pctRatio: Double?
        val pctLabel: String
        when {
          stage.completed -> {
            val chosenPct = stageCal ?: latestDayCal ?: (if (idx == lastCompletedIdx) unitCal else null)
            pctRatio = ((chosenPct ?: ((completedSoFar.toDouble() * 100.0) / total.toDouble())) / 100.0).coerceIn(0.0, 1.0)
            pctLabel = fmtPct1(pctRatio * 100.0)
          }
          hasPlannedFuture -> {
            val chosenPct = stageCal ?: latestDayCal
            pctRatio = ((chosenPct ?: ((projectedSoFar.toDouble() * 100.0) / total.toDouble())) / 100.0).coerceIn(0.0, 1.0)
            pctLabel = "${fmtPct1(pctRatio * 100.0)} (est.)"
          }
          (stageCal ?: latestDayCal) != null -> {
            val chosenPct = (stageCal ?: latestDayCal)!!
            pctRatio = (chosenPct / 100.0).coerceIn(0.0, 1.0)
            pctLabel = fmtPct1(chosenPct)
          }
          else -> {
            pctRatio = null
            pctLabel = "Pendiente"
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

        val nextStepsSummary = if (!includeNextSteps) {
          ""
        } else {
          val remainingAfter = stages.drop(idx + 1).filter { !it.completed }
          if (remainingAfter.isEmpty()) {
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
    includePreRepair: Boolean = true,
  ): List<RepairCalendarLogEntry> {
    val activeTasks = tasks
      .filter { !it.deleted }
      .sortedWith(compareBy<ProjectTask> { it.sortOrder }.thenBy { it.title })
    val logs = mutableListOf<RepairCalendarLogEntry>()

    activeTasks.forEach { task ->
      val unitRatio = (resolvedRepairReportedPercent(task) / 100.0).coerceIn(0.0, 1.0)
      val preWorkDays = if (includePreRepair) normalizeStageWorkDays(task.preRepairWorkDays) else emptyList()
      preWorkDays.forEach { wd ->
        val dayRatio = normalizeOptionalPercent(wd.calibratedPercent)?.let { (it / 100.0).coerceIn(0.0, 1.0) } ?: unitRatio
        logs.add(
          RepairCalendarLogEntry(
            date = wd.date,
            dateSortKey = ddMmYyyySortKey(wd.date),
            entryKind = "Trabajos previos",
            taskTitle = task.title,
            taskSubtitle = task.subtitle,
            stageName = "Trabajos previos a la reparación",
            taskProgressRatio = dayRatio,
            note = wd.note.ifBlank { task.observation.ifBlank { "Trabajos previos a la reparación" } },
            styleCode = STYLE_PROGRESS_TEXT,
          )
        )
      }

      task.stages.forEach { stage ->
        val stageRatio = normalizeOptionalPercent(stage.calibratedPercent)?.let { (it / 100.0).coerceIn(0.0, 1.0) }
        val workDays = normalizeStageWorkDays(stage.workDays)
        val loggedDates = workDays.map { it.date }.toSet()
        workDays.forEach { wd ->
          val isCompSameDay = stage.completed && stage.completedDate == wd.date
          val kind = if (isCompSameDay) "Día trabajado · Cumplido" else "Día trabajado"
          val dayRatio = normalizeOptionalPercent(wd.calibratedPercent)?.let { (it / 100.0).coerceIn(0.0, 1.0) }
            ?: stageRatio
            ?: unitRatio
          logs.add(
            RepairCalendarLogEntry(
              date = wd.date,
              dateSortKey = ddMmYyyySortKey(wd.date),
              entryKind = kind,
              taskTitle = task.title,
              taskSubtitle = task.subtitle,
              stageName = stage.name,
              taskProgressRatio = dayRatio,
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
              taskProgressRatio = stageRatio ?: unitRatio,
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
              taskProgressRatio = stageRatio ?: unitRatio,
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
    includeNextSteps: Boolean = true,
    includeGanttSheet: Boolean = true,
    includeCalendarSheet: Boolean = true,
    includePreRepair: Boolean = true,
    includeObservations: Boolean = true,
  ): ByteArray {
    val activeTasks = tasks
      .filter { !it.deleted }
      .sortedWith(compareBy<ProjectTask> { it.sortOrder }.thenBy { it.title })

    val checklistRows = buildChecklistMatrix(
      tasks = activeTasks,
      includeFutureDates = includeFutureDates,
      includeNextSteps = includeNextSteps,
      includePreRepair = includePreRepair,
      includeObservations = includeObservations,
    )
    val timelineRows = buildTimelineRows(
      tasks = activeTasks,
      includeFutureDates = includeFutureDates,
      includeNextSteps = includeNextSteps,
      includePreRepair = includePreRepair,
    )
    val calendarLogs = buildCalendarLogEntries(
      tasks = activeTasks,
      includeFutureDates = includeFutureDates,
      includePreRepair = includePreRepair,
    )

    val sheets = buildList {
      add(
        SheetSpec(
          sheetName = "Checklist",
          xmlContent = buildChecklistMatrixSheetXml(
            project = project,
            tasks = activeTasks,
            checklistRows = checklistRows,
            includeFutureDates = includeFutureDates,
            includeNextSteps = includeNextSteps,
            includePreRepair = includePreRepair,
            includeObservations = includeObservations,
          ),
        )
      )
      if (includeGanttSheet) {
        add(
          SheetSpec(
            sheetName = "Cronograma Gantt",
            xmlContent = buildGanttSheetXml(
              project = project,
              entries = timelineRows,
              includeFutureDates = includeFutureDates,
              includeNextSteps = includeNextSteps,
              includeObservations = includeObservations,
            ),
          )
        )
      }
      if (includeCalendarSheet) {
        add(
          SheetSpec(
            sheetName = "Bitácora Diaria",
            xmlContent = buildCalendarSheetXml(
              project = project,
              logs = calendarLogs,
              includeFutureDates = includeFutureDates,
              includePreRepair = includePreRepair,
              includeObservations = includeObservations,
            ),
          )
        )
      }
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
      sheets.forEachIndexed { idx, spec ->
        writeZipEntry(zip, "xl/worksheets/sheet${idx + 1}.xml", spec.xmlContent)
      }
    }
    return baos.toByteArray()
  }

  private fun buildChecklistMatrixSheetXml(
    project: Project,
    tasks: List<ProjectTask>,
    checklistRows: List<ChecklistMatrixRow>,
    includeFutureDates: Boolean,
    includeNextSteps: Boolean,
    includePreRepair: Boolean,
    includeObservations: Boolean,
  ): String {
    val summary = computeProjectSummary(tasks, project.resolvedType)
    val preWorkDaysCount = if (includePreRepair) tasks.sumOf { normalizeStageWorkDays(it.preRepairWorkDays).size } else 0
    val pendingStepsCount = (summary.totalSteps - summary.completedSteps).coerceAtLeast(0L)
    val hasAnyCalibratedUnit = tasks.any {
      normalizeOptionalPercent(it.calibratedProgressPercent) != null ||
        resolvedRepairDateCalibratedPercent(it) != null
    }

    // Blade columns start at col 3 (C). Right columns: % Avance a la Fecha, and optionally Observaciones del Paso
    val bladeCount = tasks.size
    val matrixColCount = 2 + bladeCount + 1 + (if (includeObservations) 1 else 0)
    val totalCols = maxOf(8, matrixColCount)
    val lastColLetter = colLetters(totalCols)

    val widths = (1..totalCols).map { col ->
      when {
        col == 1 -> 20.0
        col == 2 -> 32.0
        col == 6 && totalCols == 8 && bladeCount < 4 -> 22.0
        col <= 2 + bladeCount -> 22.0
        col == 2 + bladeCount + 1 -> 18.0 // % Avance a la Fecha
        includeObservations && col == 2 + bladeCount + 2 -> 36.0 // Observaciones
        col == 6 -> 22.0 // Barra Visual de Avance in Section 2
        else -> 18.0
      }
    }

    val merges = mutableListOf<String>()
    val sb = StringBuilder()
    sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="2" topLeftCell="A3" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
    sb.append("<cols>")
    widths.forEachIndexed { idx, w ->
      val col = idx + 1
      sb.append("""<col min="$col" max="$col" width="$w" customWidth="1"/>""")
    }
    sb.append("</cols>")
    sb.append("<sheetData>")

    // Row 1: Title Banner
    sb.append("""<row r="1" ht="30" customHeight="1">""")
    sb.append(inlineStrCell(1, 1, "CHECKLIST DE REPARACIÓN — ${project.name}", STYLE_TITLE_BANNER))
    for (c in 2..totalCols) sb.append(inlineStrCell(c, 1, "", STYLE_TITLE_BANNER))
    sb.append("</row>")
    merges.add("A1:${lastColLetter}1")

    // Row 2: Subtitle Metadata
    val futureNote = if (includeFutureDates) "Incluye proyección tentativa" else "Solo avance real"
    val nextStepsNote = if (includeNextSteps) "Incluye pendientes" else "Solo cumplidos/en proceso"
    val subtitleText = listOfNotNull(
      project.siteName.takeIf { it.isNotBlank() }?.let { "Parque: $it" },
      project.code.takeIf { it.isNotBlank() }?.let { "Código: $it" },
      nextStepsNote,
      futureNote,
    ).joinToString("   |   ")
    sb.append("""<row r="2" ht="22" customHeight="1">""")
    sb.append(inlineStrCell(1, 2, subtitleText, STYLE_SUBTITLE_BANNER))
    for (c in 2..totalCols) sb.append(inlineStrCell(c, 2, "", STYLE_SUBTITLE_BANNER))
    sb.append("</row>")
    merges.add("A2:${lastColLetter}2")

    // Row 3: Blank spacer
    sb.append("""<row r="3" ht="10" customHeight="1"/>""")

    // Rows 4-5: KPI Summary Cards (Días Calendario removed; Trabajos Previos optional)
    val kpiLabels = buildList {
      add("AVANCE OFICIAL")
      add("PALAS / UNIDADES")
      add("COMPLETADAS (100%)")
      add("EN PROGRESO")
      add("ETAPAS CUMPLIDAS")
      add("ETAPAS PENDIENTES")
      if (includePreRepair) add("TRABAJOS PREVIOS")
    }
    sb.append("""<row r="4" ht="20" customHeight="1">""")
    kpiLabels.forEachIndexed { idx, lbl ->
      sb.append(inlineStrCell(idx + 1, 4, lbl, STYLE_KPI_LABEL))
    }
    sb.append("</row>")

    val globalRatio = if (hasAnyCalibratedUnit && tasks.isNotEmpty()) {
      (tasks.sumOf { resolvedRepairReportedPercent(it) / 100.0 } / tasks.size.toDouble()).coerceIn(0.0, 1.0)
    } else {
      (summary.progressPercent / 100.0).coerceIn(0.0, 1.0)
    }
    sb.append("""<row r="5" ht="26" customHeight="1">""")
    sb.append(numberCell(1, 5, globalRatio, STYLE_KPI_PERCENT, decimals = 4))
    sb.append(integerCell(2, 5, summary.totalTasks.toInt(), STYLE_KPI_VALUE))
    sb.append(integerCell(3, 5, summary.completedTasks.toInt(), STYLE_KPI_VALUE))
    sb.append(integerCell(4, 5, summary.partialTasks.toInt(), STYLE_KPI_VALUE))
    sb.append(integerCell(5, 5, summary.completedSteps.toInt(), STYLE_KPI_VALUE))
    sb.append(integerCell(6, 5, pendingStepsCount.toInt(), STYLE_KPI_VALUE))
    if (includePreRepair) {
      sb.append(integerCell(7, 5, preWorkDaysCount, STYLE_KPI_VALUE))
    }
    sb.append("</row>")

    // Row 6: Spacer
    sb.append("""<row r="6" ht="10" customHeight="1"/>""")

    // Row 7: Section 2 Banner (Per-blade official summary + REPT progress bars)
    sb.append("""<row r="7" ht="22" customHeight="1">""")
    sb.append(inlineStrCell(1, 7, "RESUMEN OFICIAL POR PALA / UNIDAD", STYLE_KPI_LABEL))
    for (c in 2..8) sb.append(inlineStrCell(c, 7, "", STYLE_KPI_LABEL))
    sb.append("</row>")
    merges.add("A7:H7")

    // Row 8: Section 2 Table Headers
    val bladeSummaryHeaders = listOf(
      "Pala / Unidad",
      "Turbina / Referencia",
      "Etapas Cumplidas",
      "Total Etapas",
      "% Oficial",
      "Barra Visual de Avance",
      "Estado Actual",
      "Última Fecha",
    )
    sb.append("""<row r="8" ht="26" customHeight="1">""")
    bladeSummaryHeaders.forEachIndexed { idx, h ->
      sb.append(inlineStrCell(idx + 1, 8, h, STYLE_HEADER))
    }
    sb.append("</row>")

    var rowNum = 9
    val summaryRowByTaskId = linkedMapOf<String, Int>()
    val firstSummaryDataRow = rowNum
    tasks.forEach { task ->
      summaryRowByTaskId[task.id] = rowNum
      val doneCount = task.stages.count { it.completed }
      val totalCount = task.stages.size
      val calUnitPct = normalizeOptionalPercent(task.calibratedProgressPercent) ?: resolvedRepairDateCalibratedPercent(task)
      val officialRatio = (resolvedRepairReportedPercent(task) / 100.0).coerceIn(0.0, 1.0)
      val preDays = if (includePreRepair) normalizeStageWorkDays(task.preRepairWorkDays) else emptyList()
      val allDoneDates = buildList {
        preDays.forEach { if (it.date.isNotBlank()) add(it.date) }
        task.stages.forEach { st ->
          if (st.completed && st.completedDate.isNotBlank()) add(st.completedDate)
          st.workDays.forEach { if (it.date.isNotBlank()) add(it.date) }
        }
      }
      val latestDate = allDoneDates.maxByOrNull { ddMmYyyySortKey(it) } ?: "—"
      val statusText = when {
        totalCount > 0 && doneCount == totalCount -> "Completada"
        doneCount > 0 || preDays.isNotEmpty() || task.stages.any { it.workDays.isNotEmpty() } -> "En Progreso"
        includeFutureDates && task.stages.any { it.plannedDate.isNotBlank() } -> "Planificada (Tent.)"
        else -> "Pendiente"
      }
      val (textStyle, centerStyle, pctStyle) = when (statusText) {
        "Completada" -> Triple(STYLE_DONE_TEXT, STYLE_DONE_CENTER, STYLE_DONE_PERCENT)
        "En Progreso" -> Triple(STYLE_PROGRESS_TEXT, STYLE_PROGRESS_CENTER, STYLE_PROGRESS_PERCENT)
        "Planificada (Tent.)" -> Triple(STYLE_PLANNED_TEXT, STYLE_PLANNED_CENTER, STYLE_PLANNED_PERCENT)
        else -> Triple(STYLE_PENDING_TEXT, STYLE_PENDING_CENTER, STYLE_PENDING_PERCENT)
      }

      sb.append("""<row r="$rowNum" ht="23" customHeight="1">""")
      sb.append(inlineStrCell(1, rowNum, task.title, textStyle))
      sb.append(inlineStrCell(2, rowNum, task.subtitle.ifBlank { "—" }, textStyle))
      sb.append(integerCell(3, rowNum, doneCount, centerStyle))
      sb.append(integerCell(4, rowNum, totalCount, centerStyle))
      if (calUnitPct != null) {
        sb.append(numberCell(5, rowNum, officialRatio, pctStyle, decimals = 4))
      } else {
        sb.append(formulaNumberCell(5, rowNum, "IF(D$rowNum>0,C$rowNum/D$rowNum,0)", officialRatio, pctStyle, decimals = 4))
      }
      val barFormula = """REPT("█",MAX(0,MIN(10,ROUND(E$rowNum*10,0))))&REPT("░",10-MAX(0,MIN(10,ROUND(E$rowNum*10,0))))&"  "&ROUND(E$rowNum*100,0)&"%""""
      sb.append(formulaStrCell(6, rowNum, barFormula, renderVisualBar(officialRatio), STYLE_BAR_DONE))
      sb.append(inlineStrCell(7, rowNum, statusText, centerStyle))
      sb.append(inlineStrCell(8, rowNum, latestDate, centerStyle))
      sb.append("</row>")
      rowNum++
    }

    if (tasks.isNotEmpty()) {
      val lastSummaryRow = rowNum - 1
      val totalRatio = if (hasAnyCalibratedUnit) {
        (tasks.sumOf { resolvedRepairReportedPercent(it) / 100.0 } / tasks.size.toDouble()).coerceIn(0.0, 1.0)
      } else if (summary.totalSteps > 0) {
        (summary.completedSteps.toDouble() / summary.totalSteps.toDouble()).coerceIn(0.0, 1.0)
      } else {
        0.0
      }
      sb.append("""<row r="$rowNum" ht="25" customHeight="1">""")
      sb.append(inlineStrCell(1, rowNum, "PROMEDIO / TOTAL PARQUE", STYLE_TOTAL_LABEL))
      sb.append(inlineStrCell(2, rowNum, "${tasks.size} unidades", STYLE_TOTAL_LABEL))
      sb.append(formulaIntegerCell(3, rowNum, "SUM(C$firstSummaryDataRow:C$lastSummaryRow)", summary.completedSteps.toInt(), STYLE_TOTAL_INT))
      sb.append(formulaIntegerCell(4, rowNum, "SUM(D$firstSummaryDataRow:D$lastSummaryRow)", summary.totalSteps.toInt(), STYLE_TOTAL_INT))
      if (hasAnyCalibratedUnit) {
        sb.append(formulaNumberCell(5, rowNum, "AVERAGE(E$firstSummaryDataRow:E$lastSummaryRow)", totalRatio, STYLE_TOTAL_PERCENT, decimals = 4))
      } else {
        sb.append(formulaNumberCell(5, rowNum, "IF(D$rowNum>0,C$rowNum/D$rowNum,0)", totalRatio, STYLE_TOTAL_PERCENT, decimals = 4))
      }
      val totalBarFormula = """REPT("█",MAX(0,MIN(10,ROUND(E$rowNum*10,0))))&REPT("░",10-MAX(0,MIN(10,ROUND(E$rowNum*10,0))))&"  "&ROUND(E$rowNum*100,0)&"%""""
      sb.append(formulaStrCell(6, rowNum, totalBarFormula, renderVisualBar(totalRatio), STYLE_BAR_DONE))
      sb.append(inlineStrCell(7, rowNum, if (totalRatio >= 0.999) "Finalizado" else "Activo", STYLE_TOTAL_INT))
      sb.append(inlineStrCell(8, rowNum, "", STYLE_TOTAL_LABEL))
      sb.append("</row>")
      rowNum++
    }

    // Blank spacer before Section 3 Matrix
    sb.append("""<row r="$rowNum" ht="12" customHeight="1"/>""")
    rowNum++

    // Section 3: Checklist Matrix Banner
    val matrixLastColLetter = colLetters(matrixColCount)
    sb.append("""<row r="$rowNum" ht="24" customHeight="1">""")
    sb.append(inlineStrCell(1, rowNum, "MATRIZ CHECKLIST DE PROCEDIMIENTOS (PASOS DESGLOSADOS POR PALA)", STYLE_KPI_LABEL))
    for (c in 2..matrixColCount) sb.append(inlineStrCell(c, rowNum, "", STYLE_KPI_LABEL))
    sb.append("</row>")
    merges.add("A$rowNum:$matrixLastColLetter$rowNum")
    rowNum++

    // Section 3 Legend row
    val legendText = buildString {
      append("Estados:   ✓ Cumplido con fecha   |   ◷ En proceso")
      if (includePreRepair) append("   |   ◆ Trabajo previo")
      if (includeFutureDates) append("   |   ◌ Tentativo futuro")
      append("   |   [ ] Pendiente")
    }
    sb.append("""<row r="$rowNum" ht="20" customHeight="1">""")
    sb.append(inlineStrCell(1, rowNum, legendText, STYLE_SUBTITLE_BANNER))
    for (c in 2..matrixColCount) sb.append(inlineStrCell(c, rowNum, "", STYLE_SUBTITLE_BANNER))
    sb.append("</row>")
    merges.add("A$rowNum:$matrixLastColLetter$rowNum")
    rowNum++

    // Section 3 Matrix Table Header Row
    val matrixHeaderRow = rowNum
    sb.append("""<row r="$matrixHeaderRow" ht="32" customHeight="1">""")
    sb.append(inlineStrCell(1, matrixHeaderRow, "# Paso", STYLE_HEADER))
    sb.append(inlineStrCell(2, matrixHeaderRow, "Procedimiento / Etapa", STYLE_HEADER))
    tasks.forEachIndexed { idx, task ->
      val bladeHeader = if (task.subtitle.isNotBlank()) "${task.title}\n${task.subtitle}" else task.title
      sb.append(inlineStrCell(3 + idx, matrixHeaderRow, bladeHeader, STYLE_HEADER))
    }
    val colAcumulado = 3 + bladeCount
    val colObsPaso = colAcumulado + 1
    sb.append(inlineStrCell(colAcumulado, matrixHeaderRow, "% Avance a la Fecha", STYLE_HEADER))
    if (includeObservations) {
      sb.append(inlineStrCell(colObsPaso, matrixHeaderRow, "Observaciones del Paso", STYLE_HEADER))
    }
    sb.append("</row>")
    rowNum++

    if (tasks.isEmpty() || checklistRows.isEmpty()) {
      sb.append("""<row r="$rowNum" ht="24" customHeight="1">""")
      sb.append(inlineStrCell(1, rowNum, "Sin procedimientos registrados para mostrar.", STYLE_BODY_WRAP))
      for (c in 2..matrixColCount) sb.append(inlineStrCell(c, rowNum, "", STYLE_BODY_WRAP))
      sb.append("</row>")
      merges.add("A$rowNum:$matrixLastColLetter$rowNum")
    } else {
      val firstStepRow = rowNum

      checklistRows.forEach { mRow ->
        val maxCellLines = mRow.cells.maxOfOrNull { c -> c.displayText.count { it == '\n' } + 1 } ?: 1
        val obsLines = if (includeObservations) (mRow.observations.length / 34) + 1 else 1
        val rowHeight = (maxOf(maxCellLines, obsLines) * 15 + 10).coerceIn(24, 180)
        sb.append("""<row r="$rowNum" ht="$rowHeight" customHeight="1">""")
        sb.append(integerCell(1, rowNum, mRow.stepNumber, STYLE_BODY_CENTER))
        sb.append(inlineStrCell(2, rowNum, mRow.stepName, STYLE_BODY_WRAP))
        mRow.cells.forEachIndexed { bIdx, cell ->
          sb.append(inlineStrCell(3 + bIdx, rowNum, cell.displayText, cell.centerStyle))
        }

        if (mRow.cumulativeRatio != null && !mRow.cumulativeIsEstimated) {
          sb.append(numberCell(colAcumulado, rowNum, mRow.cumulativeRatio, STYLE_KPI_PERCENT, decimals = 4))
        } else {
          sb.append(inlineStrCell(colAcumulado, rowNum, mRow.cumulativeDisplay, STYLE_BODY_CENTER))
        }

        if (includeObservations) {
          sb.append(inlineStrCell(colObsPaso, rowNum, mRow.observations, STYLE_BODY_WRAP))
        }
        sb.append("</row>")
        rowNum++
      }

      val lastStepRow = rowNum - 1
      val firstNonPreRow = if (checklistRows.first().isPreRepairRow && firstStepRow < lastStepRow) {
        firstStepRow + 1
      } else {
        firstStepRow
      }

      // Footer 1: Completed procedures count per blade via COUNTIF
      sb.append("""<row r="$rowNum" ht="24" customHeight="1">""")
      sb.append(inlineStrCell(1, rowNum, "✓", STYLE_TOTAL_INT))
      sb.append(inlineStrCell(2, rowNum, "ETAPAS CUMPLIDAS POR PALA", STYLE_TOTAL_LABEL))
      tasks.forEachIndexed { bIdx, task ->
        val cCol = colLetters(3 + bIdx)
        val bladeDone = task.stages.count { it.completed }
        val bladeTotal = task.stages.size
        val countF = """COUNTIF($cCol$firstNonPreRow:$cCol$lastStepRow,"✓*")&" / $bladeTotal""""
        sb.append(formulaStrCell(3 + bIdx, rowNum, countF, "$bladeDone / $bladeTotal", STYLE_TOTAL_INT))
      }
      sb.append(inlineStrCell(colAcumulado, rowNum, "${summary.completedSteps} / ${summary.totalSteps}", STYLE_TOTAL_INT))
      if (includeObservations) {
        sb.append(inlineStrCell(colObsPaso, rowNum, "", STYLE_TOTAL_LABEL))
      }
      sb.append("</row>")
      rowNum++

      // Footer 2: Official % reported per blade linked directly to Summary table
      sb.append("""<row r="$rowNum" ht="24" customHeight="1">""")
      sb.append(inlineStrCell(1, rowNum, "%", STYLE_TOTAL_INT))
      sb.append(inlineStrCell(2, rowNum, "% AVANCE OFICIAL REPORTADO", STYLE_TOTAL_LABEL))
      tasks.forEachIndexed { bIdx, task ->
        val sumRow = summaryRowByTaskId[task.id] ?: firstSummaryDataRow
        val bladeRatio = (resolvedRepairReportedPercent(task) / 100.0).coerceIn(0.0, 1.0)
        sb.append(formulaNumberCell(3 + bIdx, rowNum, "E$sumRow", bladeRatio, STYLE_TOTAL_PERCENT, decimals = 4))
      }
      sb.append(formulaNumberCell(colAcumulado, rowNum, "A5", globalRatio, STYLE_TOTAL_PERCENT, decimals = 4))
      if (includeObservations) {
        sb.append(inlineStrCell(colObsPaso, rowNum, "", STYLE_TOTAL_LABEL))
      }
      sb.append("</row>")
    }

    val dataBars = mutableListOf<Pair<String, Int>>()
    if (tasks.isNotEmpty()) {
      dataBars.add("E$firstSummaryDataRow:E${firstSummaryDataRow + tasks.size - 1}" to 1)
    }
    if (tasks.isNotEmpty() && checklistRows.isNotEmpty()) {
      val matrixFirstRow = matrixHeaderRow + 1
      val matrixLastRow = matrixFirstRow + checklistRows.size - 1
      val colAcumLtr = colLetters(colAcumulado)
      dataBars.add("$colAcumLtr$matrixFirstRow:$colAcumLtr$matrixLastRow" to 2)
    }

    sb.append("</sheetData>")
    if (merges.isNotEmpty()) {
      sb.append("""<mergeCells count="${merges.size}">""")
      merges.forEach { ref -> sb.append("""<mergeCell ref="$ref"/>""") }
      sb.append("</mergeCells>")
    }
    dataBars.forEach { (sqref, prio) ->
      sb.append("""<conditionalFormatting sqref="$sqref"><cfRule type="dataBar" priority="$prio"><dataBar minLength="0" maxLength="100" showValue="1"><cfvo type="num" val="0"/><cfvo type="num" val="1"/><color rgb="FF2D6A4F"/></dataBar></cfRule></conditionalFormatting>""")
    }
    sb.append("</worksheet>")
    return sb.toString()
  }

  private fun buildGanttSheetXml(
    project: Project,
    entries: List<RepairTimelineEntry>,
    includeFutureDates: Boolean,
    includeNextSteps: Boolean,
    includeObservations: Boolean,
  ): String {
    // Collect unique chronological dates for Gantt timeline columns
    val dateSet = linkedSetOf<String>()
    entries.forEach { e ->
      if (e.stageIndex < 0) {
        if (e.dateDisplay.isNotBlank()) dateSet.add(e.dateDisplay)
      } else {
        normalizeStageWorkDays(e.stage.workDays).forEach { wd ->
          if (wd.date.isNotBlank()) dateSet.add(wd.date)
        }
        if (e.stage.completed && e.stage.completedDate.isNotBlank()) {
          dateSet.add(e.stage.completedDate)
        }
        if (includeFutureDates && !e.stage.completed && e.stage.plannedDate.isNotBlank()) {
          dateSet.add(e.stage.plannedDate)
        }
      }
    }
    val timelineDates = dateSet
      .sortedBy { ddMmYyyySortKey(it) }
      .takeLast(90)

    val fixedColsCount = 6 // A: Pala, B: #, C: Procedimiento, D: Estado, E: % Oficial, F: Barra
    val dateStartCol = fixedColsCount + 1
    val lastDateCol = dateStartCol + maxOf(1, timelineDates.size) - 1
    val obsCol = if (includeObservations) lastDateCol + 1 else -1
    val totalCols = if (includeObservations) obsCol else lastDateCol
    val lastColLetter = colLetters(totalCols)

    val widths = buildList {
      add(20.0) // A Pala
      add(6.5)  // B #
      add(30.0) // C Procedimiento
      add(20.0) // D Estado
      add(12.0) // E % Oficial
      add(19.0) // F Barra
      if (timelineDates.isEmpty()) {
        add(14.0)
      } else {
        repeat(timelineDates.size) { add(6.8) }
      }
      if (includeObservations) {
        add(38.0) // Obs
      }
    }

    val merges = mutableListOf<String>()
    val sb = StringBuilder()
    sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    sb.append("""<sheetViews><sheetView workbookViewId="0"><pane xSplit="$fixedColsCount" ySplit="5" topLeftCell="${colLetters(dateStartCol)}6" activePane="bottomRight" state="frozen"/></sheetView></sheetViews>""")
    sb.append("<cols>")
    widths.forEachIndexed { idx, w ->
      val col = idx + 1
      sb.append("""<col min="$col" max="$col" width="$w" customWidth="1"/>""")
    }
    sb.append("</cols>")
    sb.append("<sheetData>")

    // Row 1: Title Banner
    sb.append("""<row r="1" ht="30" customHeight="1">""")
    sb.append(inlineStrCell(1, 1, "CRONOGRAMA GANTT DE REPARACIÓN — ${project.name}", STYLE_TITLE_BANNER))
    for (c in 2..totalCols) sb.append(inlineStrCell(c, 1, "", STYLE_TITLE_BANNER))
    sb.append("</row>")
    merges.add("A1:${lastColLetter}1")

    // Row 2: Subtitle & Scope
    val futurePart = if (includeFutureDates) "Incluye fechas tentativas futuras" else "Solo avance real y días trabajados"
    val nextPart = if (includeNextSteps) "Incluye próximos pasos" else "Solo pasos cumplidos o en curso"
    val subtitle = "Diagrama temporal por fechas · $futurePart · $nextPart"
    sb.append("""<row r="2" ht="20" customHeight="1">""")
    sb.append(inlineStrCell(1, 2, subtitle, STYLE_SUBTITLE_BANNER))
    for (c in 2..totalCols) sb.append(inlineStrCell(c, 2, "", STYLE_SUBTITLE_BANNER))
    sb.append("</row>")
    merges.add("A2:${lastColLetter}2")

    // Row 3: Gantt Symbol Legend
    val legend = "Leyenda Gantt:   ◆ Trabajo previo   |   ■ Día trabajado   |   ─ Continuidad   |   ✓ Cumplimiento oficial   |   ◌ Tentativo futuro"
    sb.append("""<row r="3" ht="20" customHeight="1">""")
    sb.append(inlineStrCell(1, 3, legend, STYLE_KPI_LABEL))
    for (c in 2..totalCols) sb.append(inlineStrCell(c, 3, "", STYLE_KPI_LABEL))
    sb.append("</row>")
    merges.add("A3:${lastColLetter}3")

    // Row 4: Month Group Headers across timeline date columns
    sb.append("""<row r="4" ht="20" customHeight="1">""")
    sb.append(inlineStrCell(1, 4, "IDENTIFICACIÓN DEL PROCEDIMIENTO", STYLE_HEADER_MONTH))
    for (c in 2..fixedColsCount) sb.append(inlineStrCell(c, 4, "", STYLE_HEADER_MONTH))
    merges.add("A4:${colLetters(fixedColsCount)}4")

    if (timelineDates.isEmpty()) {
      sb.append(inlineStrCell(dateStartCol, 4, "CALENDARIO", STYLE_HEADER_MONTH))
    } else {
      val dateMonths = timelineDates.map { monthYearTitle(it) }
      var spanStart = 0
      while (spanStart < dateMonths.size) {
        val mLabel = dateMonths[spanStart]
        var spanEnd = spanStart
        while (spanEnd + 1 < dateMonths.size && dateMonths[spanEnd + 1] == mLabel) {
          spanEnd++
        }
        val cStart = dateStartCol + spanStart
        val cEnd = dateStartCol + spanEnd
        sb.append(inlineStrCell(cStart, 4, mLabel.uppercase(Locale.ROOT), STYLE_HEADER_MONTH))
        for (c in (cStart + 1)..cEnd) sb.append(inlineStrCell(c, 4, "", STYLE_HEADER_MONTH))
        if (cEnd > cStart) {
          merges.add("${colLetters(cStart)}4:${colLetters(cEnd)}4")
        }
        spanStart = spanEnd + 1
      }
    }
    if (includeObservations) {
      sb.append(inlineStrCell(obsCol, 4, "NOTAS", STYLE_HEADER_MONTH))
    }
    sb.append("</row>")

    // Row 5: Column Headers
    sb.append("""<row r="5" ht="28" customHeight="1">""")
    sb.append(inlineStrCell(1, 5, "Pala / Unidad", STYLE_HEADER))
    sb.append(inlineStrCell(2, 5, "#", STYLE_HEADER))
    sb.append(inlineStrCell(3, 5, "Procedimiento / Etapa", STYLE_HEADER))
    sb.append(inlineStrCell(4, 5, "Estado", STYLE_HEADER))
    sb.append(inlineStrCell(5, 5, "% Oficial", STYLE_HEADER))
    sb.append(inlineStrCell(6, 5, "Barra", STYLE_HEADER))
    if (timelineDates.isEmpty()) {
      sb.append(inlineStrCell(dateStartCol, 5, "Sin fechas", STYLE_HEADER))
    } else {
      timelineDates.forEachIndexed { idx, dt ->
        sb.append(inlineStrCell(dateStartCol + idx, 5, shortDayMonth(dt), STYLE_HEADER))
      }
    }
    if (includeObservations) {
      sb.append(inlineStrCell(obsCol, 5, "Observaciones y Días", STYLE_HEADER))
    }
    sb.append("</row>")

    var rowNum = 6
    if (entries.isEmpty()) {
      sb.append("""<row r="$rowNum" ht="24" customHeight="1">""")
      sb.append(inlineStrCell(1, rowNum, "Sin procedimientos registrados todavía.", STYLE_BODY_WRAP))
      for (c in 2..totalCols) sb.append(inlineStrCell(c, rowNum, "", STYLE_BODY_WRAP))
      sb.append("</row>")
      merges.add("A$rowNum:${lastColLetter}$rowNum")
    } else {
      entries.forEach { entry ->
        val (textStyle, centerStyle, pctStyle) = when (entry.styleCode) {
          STYLE_DONE_TEXT -> Triple(STYLE_DONE_TEXT, STYLE_DONE_CENTER, STYLE_DONE_PERCENT)
          STYLE_PLANNED_TEXT -> Triple(STYLE_PLANNED_TEXT, STYLE_PLANNED_CENTER, STYLE_PLANNED_PERCENT)
          STYLE_PROGRESS_TEXT -> Triple(STYLE_PROGRESS_TEXT, STYLE_PROGRESS_CENTER, STYLE_PROGRESS_PERCENT)
          else -> Triple(STYLE_PENDING_TEXT, STYLE_PENDING_CENTER, STYLE_PENDING_PERCENT)
        }
        val obsFull = if (includeObservations) {
          buildList {
            if (entry.dateDisplay != "Sin fecha" && entry.dateDisplay != "Cumplido") {
              add("Fecha: ${entry.dateDisplay}")
            }
            if (entry.workedDaysSummary != "—") add(entry.workedDaysSummary)
            if (entry.observationsSummary != "—" && entry.observationsSummary != entry.workedDaysSummary) {
              add(entry.observationsSummary)
            }
            if (includeNextSteps && entry.nextStepsSummary.isNotBlank()) {
              add("Siguientes: ${entry.nextStepsSummary}")
            }
          }.distinct().joinToString("\n").ifBlank { "—" }
        } else {
          ""
        }

        val lines = if (includeObservations) maxOf(1, obsFull.count { it == '\n' } + 1) else 1
        val rowHeight = if (includeObservations) (lines * 15 + 8).coerceIn(22, 110) else 24

        sb.append("""<row r="$rowNum" ht="$rowHeight" customHeight="1">""")
        sb.append(inlineStrCell(1, rowNum, entry.task.title, textStyle))
        sb.append(integerCell(2, rowNum, if (entry.stageIndex < 0) 0 else entry.stageIndex + 1, centerStyle))
        sb.append(inlineStrCell(3, rowNum, entry.stage.name, textStyle))
        sb.append(inlineStrCell(4, rowNum, entry.statusLabel, centerStyle))

        val pctRatio = entry.cumulativePercentOrNull
        if (pctRatio != null && !entry.progressDisplayLabel.contains("(est.)")) {
          sb.append(numberCell(5, rowNum, pctRatio, pctStyle, decimals = 4))
          sb.append(formulaStrCell(6, rowNum, """REPT("█",MAX(0,MIN(10,ROUND(E$rowNum*10,0))))&REPT("░",10-MAX(0,MIN(10,ROUND(E$rowNum*10,0))))&"  "&ROUND(E$rowNum*100,0)&"%"""", renderVisualBar(pctRatio), STYLE_BAR_BODY))
        } else {
          sb.append(inlineStrCell(5, rowNum, entry.progressDisplayLabel, centerStyle))
          val barTxt = if (pctRatio != null) renderVisualBar(pctRatio) else "░░░░░░░░░░  0%"
          sb.append(inlineStrCell(6, rowNum, barTxt, STYLE_BAR_BODY))
        }

        // Paint Gantt timeline cells
        if (timelineDates.isEmpty()) {
          sb.append(inlineStrCell(dateStartCol, rowNum, "", STYLE_BODY))
        } else {
          val workedSet = normalizeStageWorkDays(entry.stage.workDays).map { it.date }.toSet()
          val compDate = if (entry.stageIndex >= 0 && entry.stage.completed) entry.stage.completedDate.trim() else ""
          val planDate = if (includeFutureDates && entry.stageIndex >= 0 && !entry.stage.completed) entry.stage.plannedDate.trim() else ""
          val activeKeys = buildList {
            workedSet.forEach { if (it.isNotBlank()) add(ddMmYyyySortKey(it)) }
            if (compDate.isNotBlank()) add(ddMmYyyySortKey(compDate))
          }.filter { it.isNotBlank() }
          val minActiveKey = activeKeys.minOrNull()
          val compKey = compDate.takeIf { it.isNotBlank() }?.let { ddMmYyyySortKey(it) }
          val planKey = planDate.takeIf { it.isNotBlank() }?.let { ddMmYyyySortKey(it) }

          timelineDates.forEachIndexed { dIdx, dStr ->
            val col = dateStartCol + dIdx
            val dKey = ddMmYyyySortKey(dStr)
            when {
              entry.stageIndex < 0 && dStr in workedSet -> {
                sb.append(inlineStrCell(col, rowNum, "◆", STYLE_GANTT_PRE))
              }
              compDate.isNotBlank() && dStr == compDate -> {
                sb.append(inlineStrCell(col, rowNum, "✓", STYLE_GANTT_DONE))
              }
              dStr in workedSet -> {
                sb.append(inlineStrCell(col, rowNum, "■", STYLE_GANTT_WORK))
              }
              planDate.isNotBlank() && dStr == planDate -> {
                sb.append(inlineStrCell(col, rowNum, "◌", STYLE_GANTT_PLAN))
              }
              minActiveKey != null && compKey != null && dKey > minActiveKey && dKey < compKey -> {
                sb.append(inlineStrCell(col, rowNum, "─", STYLE_GANTT_SPAN))
              }
              minActiveKey != null && planKey != null && dKey > minActiveKey && dKey < planKey -> {
                sb.append(inlineStrCell(col, rowNum, "┄", STYLE_GANTT_PLAN_SPAN))
              }
              else -> {
                sb.append(inlineStrCell(col, rowNum, "", STYLE_BODY))
              }
            }
          }
        }

        if (includeObservations) {
          sb.append(inlineStrCell(obsCol, rowNum, obsFull, textStyle))
        }
        sb.append("</row>")
        rowNum++
      }
    }

    sb.append("</sheetData>")
    if (entries.isNotEmpty()) {
      val lastRow = rowNum - 1
      sb.append("""<autoFilter ref="A5:${lastColLetter}$lastRow"/>""")
    }
    if (merges.isNotEmpty()) {
      sb.append("""<mergeCells count="${merges.size}">""")
      merges.forEach { ref -> sb.append("""<mergeCell ref="$ref"/>""") }
      sb.append("</mergeCells>")
    }
    if (entries.isNotEmpty()) {
      val lastRow = rowNum - 1
      sb.append("""<conditionalFormatting sqref="E6:E$lastRow"><cfRule type="dataBar" priority="1"><dataBar minLength="0" maxLength="100" showValue="1"><cfvo type="num" val="0"/><cfvo type="num" val="1"/><color rgb="FF2D6A4F"/></dataBar></cfRule></conditionalFormatting>""")
    }
    sb.append("</worksheet>")
    return sb.toString()
  }

  private fun buildCalendarSheetXml(
    project: Project,
    logs: List<RepairCalendarLogEntry>,
    includeFutureDates: Boolean,
    includePreRepair: Boolean,
    includeObservations: Boolean,
  ): String {
    val widths = buildList {
      add(16.0)
      add(24.0)
      add(20.0)
      add(20.0)
      add(32.0)
      add(18.0)
      if (includeObservations) add(48.0)
    }
    val totalCols = widths.size
    val lastColLetter = colLetters(totalCols)

    val sb = StringBuilder()
    sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    sb.append("""<sheetViews><sheetView workbookViewId="0"><pane ySplit="4" topLeftCell="A5" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>""")
    sb.append("<cols>")
    widths.forEachIndexed { idx, w ->
      val col = idx + 1
      sb.append("""<col min="$col" max="$col" width="$w" customWidth="1"/>""")
    }
    sb.append("</cols>")
    sb.append("<sheetData>")

    sb.append("""<row r="1" ht="30" customHeight="1">""")
    sb.append(inlineStrCell(1, 1, "BITÁCORA DIARIA — ${project.name}", STYLE_TITLE_BANNER))
    for (c in 2..totalCols) sb.append(inlineStrCell(c, 1, "", STYLE_TITLE_BANNER))
    sb.append("</row>")

    val sub = buildString {
      append("Registro cronológico por día trabajado")
      if (includePreRepair) append(", trabajos previos")
      append(" y fechas de cumplimiento")
      if (includeFutureDates) append(" (incluye fechas tentativas)")
    }
    sb.append("""<row r="2" ht="22" customHeight="1">""")
    sb.append(inlineStrCell(1, 2, sub, STYLE_SUBTITLE_BANNER))
    for (c in 2..totalCols) sb.append(inlineStrCell(c, 2, "", STYLE_SUBTITLE_BANNER))
    sb.append("</row>")
    sb.append("""<row r="3" ht="8" customHeight="1"/>""")

    val headers = buildList {
      add("Fecha")
      add("Tipo de Registro")
      add("Pala / Unidad")
      add("Turbina / Ref.")
      add("Procedimiento")
      add("% Oficial Reportado")
      if (includeObservations) add("Observación del Día")
    }
    sb.append("""<row r="4" ht="28" customHeight="1">""")
    headers.forEachIndexed { idx, h ->
      sb.append(inlineStrCell(idx + 1, 4, h, STYLE_HEADER))
    }
    sb.append("</row>")

    var rowNum = 5
    if (logs.isEmpty()) {
      sb.append("""<row r="$rowNum" ht="24" customHeight="1">""")
      sb.append(inlineStrCell(1, rowNum, "Sin días registrados en calendario todavía. Usa el icono de calendario en cada procedimiento.", STYLE_BODY_WRAP))
      for (c in 2..totalCols) sb.append(inlineStrCell(c, rowNum, "", STYLE_BODY_WRAP))
      sb.append("</row>")
    } else {
      logs.forEach { log ->
        val (textStyle, centerStyle, pctStyle) = when (log.styleCode) {
          STYLE_DONE_TEXT -> Triple(STYLE_DONE_TEXT, STYLE_DONE_CENTER, STYLE_DONE_PERCENT)
          STYLE_PLANNED_TEXT -> Triple(STYLE_PLANNED_TEXT, STYLE_PLANNED_CENTER, STYLE_PLANNED_PERCENT)
          STYLE_PROGRESS_TEXT -> Triple(STYLE_PROGRESS_TEXT, STYLE_PROGRESS_CENTER, STYLE_PROGRESS_PERCENT)
          else -> Triple(STYLE_PENDING_TEXT, STYLE_PENDING_CENTER, STYLE_PENDING_PERCENT)
        }
        val lineCount = if (includeObservations) maxOf(1, (log.note.length / 42) + 1) else 1
        val rowHeight = if (includeObservations) (lineCount * 15 + 8).coerceIn(22, 96) else 22

        sb.append("""<row r="$rowNum" ht="$rowHeight" customHeight="1">""")
        sb.append(inlineStrCell(1, rowNum, log.date, centerStyle))
        sb.append(inlineStrCell(2, rowNum, log.entryKind, centerStyle))
        sb.append(inlineStrCell(3, rowNum, log.taskTitle, textStyle))
        sb.append(inlineStrCell(4, rowNum, log.taskSubtitle.ifBlank { "—" }, textStyle))
        sb.append(inlineStrCell(5, rowNum, log.stageName, textStyle))
        sb.append(numberCell(6, rowNum, log.taskProgressRatio, pctStyle, decimals = 4))
        if (includeObservations) {
          sb.append(inlineStrCell(7, rowNum, log.note, textStyle))
        }
        sb.append("</row>")
        rowNum++
      }
    }

    sb.append("</sheetData>")
    if (logs.isNotEmpty()) {
      val lastRow = rowNum - 1
      sb.append("""<autoFilter ref="A4:$lastColLetter$lastRow"/>""")
    }
    sb.append("""<mergeCells count="2">""")
    sb.append("""<mergeCell ref="A1:${lastColLetter}1"/>""")
    sb.append("""<mergeCell ref="A2:${lastColLetter}2"/>""")
    sb.append("""</mergeCells>""")
    sb.append("</worksheet>")
    return sb.toString()
  }

  private fun buildContentTypesXml(sheetCount: Int): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
    append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>""")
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
      """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/package/2006/relationships/extended-properties" Target="docProps/app.xml"/>""" +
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
      """<fonts count="10">""" +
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
      // 8: White bold 10 (Gantt markers & Month banner)
      """<font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
      // 9: Monospace bold dark green (Progress bars)
      """<font><b/><sz val="10"/><color rgb="FF1B4332"/><name val="Consolas"/></font>""" +
      """</fonts>""" +
      """<fills count="13">""" +
      """<fill><patternFill patternType="none"/></fill>""" +
      """<fill><patternFill patternType="gray125"/></fill>""" +
      // 2: Dark emerald title banner
      """<fill><patternFill patternType="solid"><fgColor rgb="FF1B4332"/><bgColor indexed="64"/></patternFill></fill>""" +
      // 3: Medium emerald header & Gantt completion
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
      // 9: Gantt worked blue (#2563EB)
      """<fill><patternFill patternType="solid"><fgColor rgb="FF2563EB"/><bgColor indexed="64"/></patternFill></fill>""" +
      // 10: Gantt pre-repair sky (#9EC5FE)
      """<fill><patternFill patternType="solid"><fgColor rgb="FF9EC5FE"/><bgColor indexed="64"/></patternFill></fill>""" +
      // 11: Gantt planned amber (#FFE69C)
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFFE69C"/><bgColor indexed="64"/></patternFill></fill>""" +
      // 12: Gantt planned span (#FFF8E1)
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFFF8E1"/><bgColor indexed="64"/></patternFill></fill>""" +
      """</fills>""" +
      """<borders count="2">""" +
      """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
      """<border><left style="thin"><color rgb="FFCBD5CE"/></left><right style="thin"><color rgb="FFCBD5CE"/></right><top style="thin"><color rgb="FFCBD5CE"/></top><bottom style="thin"><color rgb="FFCBD5CE"/></bottom><diagonal/></border>""" +
      """</borders>""" +
      """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
      """<cellXfs count="33">""" +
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
      // 24: STYLE_BAR_DONE
      """<xf numFmtId="0" fontId="9" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      // 25: STYLE_BAR_BODY
      """<xf numFmtId="0" fontId="9" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>""" +
      // 26: STYLE_GANTT_DONE
      """<xf numFmtId="0" fontId="8" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 27: STYLE_GANTT_SPAN
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 28: STYLE_GANTT_WORK
      """<xf numFmtId="0" fontId="8" fillId="9" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 29: STYLE_GANTT_PRE
      """<xf numFmtId="0" fontId="5" fillId="10" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 30: STYLE_GANTT_PLAN
      """<xf numFmtId="0" fontId="6" fillId="11" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 31: STYLE_GANTT_PLAN_SPAN
      """<xf numFmtId="0" fontId="6" fillId="12" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 32: STYLE_HEADER_MONTH
      """<xf numFmtId="0" fontId="8" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      """</cellXfs>""" +
      """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""" +
      """<dxfs count="0"/>""" +
      """<tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>""" +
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

  private fun formulaStrCell(
    col: Int,
    row: Int,
    formula: String,
    cached: String,
    style: Int,
  ): String =
    """<c r="${cellRef(col, row)}" s="$style" t="str"><f>${escapeXml(formula)}</f><v>${escapeXml(cached)}</v></c>"""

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
