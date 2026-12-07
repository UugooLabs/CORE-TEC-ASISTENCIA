package com.example.model

import java.util.Calendar
import java.util.Locale

data class HoistReportDefaults(
  val managerName: String = "",
  val recipientEmail: String = "",
  val ccEmails: String = "",
)

data class HoistEmailReport(
  val subject: String,
  val body: String,
  val htmlBody: String,
  val workDateDdMmYyyy: String,
  val nextDateDdMmYyyy: String,
  val workedCount: Int,
  val autoObservations: List<String>,
)

data class CleaningSuggestionGroup(
  val task: ProjectTask,
  val missingStages: List<TaskStage>,
  val isPartialResume: Boolean,
)

data class RepairSuggestionGroup(
  val task: ProjectTask,
  val pendingStages: List<TaskStage>,
  val isInProgress: Boolean,
)

data class LegacyCompletedStageItem(
  val task: ProjectTask,
  val stage: TaskStage,
) {
  val key: String get() = "${task.id}::${stage.stageId}"
}

object HoistReportFormatter {
  private val spanishLocale = Locale("es", "ES")

  private val weekdayNamesEs = mapOf(
    Calendar.MONDAY to "lunes",
    Calendar.TUESDAY to "martes",
    Calendar.WEDNESDAY to "miércoles",
    Calendar.THURSDAY to "jueves",
    Calendar.FRIDAY to "viernes",
    Calendar.SATURDAY to "sábado",
    Calendar.SUNDAY to "domingo",
  )

  val AVANCE_HIGHLIGHT_REGEX = Regex(
    """((?:Avance total|Avance al|Avance aproximado)\s+[0-9]+(?:[.,][0-9]+)?%\.?)""",
    RegexOption.IGNORE_CASE,
  )

  fun stageSelectionKey(taskId: String, stageId: String): String = "$taskId::$stageId"

  fun parseEmailList(raw: String): List<String> =
    raw
      .split(',', ';', '\n', ' ')
      .map { it.trim() }
      .filter { it.contains('@') && it.indexOf('@') in 1 until it.lastIndex }
      .distinct()

  fun parseDdMmYyyyParts(dateStr: String): Triple<Int, Int, Int>? {
    val parts = dateStr.trim().split("/")
    if (parts.size != 3) return null
    val day = parts[0].toIntOrNull() ?: return null
    val month = parts[1].toIntOrNull() ?: return null
    val year = parts[2].toIntOrNull() ?: return null
    if (day !in 1..31 || month !in 1..12 || year !in 1900..2999) return null
    val cal = Calendar.getInstance().apply {
      isLenient = false
      clear()
      set(year, month - 1, day)
    }
    return try {
      val resolvedYear = cal.get(Calendar.YEAR)
      val resolvedMonth = cal.get(Calendar.MONTH) + 1
      val resolvedDay = cal.get(Calendar.DAY_OF_MONTH)
      Triple(resolvedDay, resolvedMonth, resolvedYear)
    } catch (_: Exception) {
      null
    }
  }

  fun toCalendar(dateStr: String): Calendar? {
    val (day, month, year) = parseDdMmYyyyParts(dateStr) ?: return null
    return Calendar.getInstance().apply {
      clear()
      set(year, month - 1, day)
    }
  }

  fun formatCalendarDdMmYyyy(cal: Calendar): String =
    String.format(
      Locale.US,
      "%02d/%02d/%04d",
      cal.get(Calendar.DAY_OF_MONTH),
      cal.get(Calendar.MONTH) + 1,
      cal.get(Calendar.YEAR),
    )

  fun formatDdMmYy(dateStr: String): String {
    val (day, month, year) = parseDdMmYyyyParts(dateStr) ?: return dateStr.trim()
    val yy = year % 100
    return String.format(Locale.US, "%02d/%02d/%02d", day, month, yy)
  }

  fun spanishWeekdayName(dateStr: String): String {
    val cal = toCalendar(dateStr) ?: return ""
    return weekdayNamesEs[cal.get(Calendar.DAY_OF_WEEK)].orEmpty()
  }

  fun formatSpanishDayAndShortDate(dateStr: String): String {
    val weekday = spanishWeekdayName(dateStr)
    val shortDate = formatDdMmYy(dateStr)
    return if (weekday.isNotBlank()) "$weekday $shortDate" else shortDate
  }

  fun resolveYearForReport(
    workDateDdMmYyyy: String,
    fallbackYear: Int = Calendar.getInstance().get(Calendar.YEAR),
  ): Int = parseDdMmYyyyParts(workDateDdMmYyyy)?.third ?: fallbackYear

  fun resolveLatestHoistWorkDate(
    tasks: List<ProjectTask>,
    fallbackTodayDdMmYyyy: String,
  ): String {
    var bestKey = 0L
    var bestDate = ""
    tasks.filter { !it.deleted }.forEach { task ->
      listOf(task.firstPartDate, task.secondPartDate).forEach { raw ->
        val clean = raw.trim()
        val key = parseDdMmYyyyToComparableKey(clean)
        if (key > bestKey && parseDdMmYyyyParts(clean) != null) {
          bestKey = key
          bestDate = clean
        }
      }
    }
    return bestDate.ifBlank { fallbackTodayDdMmYyyy }
  }

  fun resolveLatestStageWorkDate(
    tasks: List<ProjectTask>,
    fallbackTodayDdMmYyyy: String,
  ): String {
    var bestKey = 0L
    var bestDate = ""
    tasks.filter { !it.deleted }.forEach { task ->
      task.stages.forEach { stage ->
        if (stage.completed) {
          val clean = stage.completedDate.trim()
          val key = parseDdMmYyyyToComparableKey(clean)
          if (key > bestKey && parseDdMmYyyyParts(clean) != null) {
            bestKey = key
            bestDate = clean
          }
        }
      }
    }
    return bestDate.ifBlank { fallbackTodayDdMmYyyy }
  }

  fun resolveLatestProjectWorkDate(
    projectType: ProjectType,
    tasks: List<ProjectTask>,
    fallbackTodayDdMmYyyy: String,
  ): String = when (projectType) {
    ProjectType.POLIPASTO -> resolveLatestHoistWorkDate(tasks, fallbackTodayDdMmYyyy)
    ProjectType.LIMPIEZA, ProjectType.REPARACION -> resolveLatestStageWorkDate(tasks, fallbackTodayDdMmYyyy)
  }

  fun addDaysToDdMmYyyy(dateStr: String, days: Int): String {
    val cal = toCalendar(dateStr) ?: Calendar.getInstance()
    cal.add(Calendar.DAY_OF_MONTH, days)
    return formatCalendarDdMmYyyy(cal)
  }

  fun suggestNextHoistWorkDate(lastWorkDateDdMmYyyy: String): String {
    val cal = toCalendar(lastWorkDateDdMmYyyy) ?: return addDaysToDdMmYyyy(lastWorkDateDdMmYyyy, 1)
    val daysToAdd = if (cal.get(Calendar.DAY_OF_WEEK) == Calendar.FRIDAY) 3 else 1
    cal.add(Calendar.DAY_OF_MONTH, daysToAdd)
    return formatCalendarDdMmYyyy(cal)
  }

  fun daysBetween(fromDdMmYyyy: String, toDdMmYyyy: String): Long? {
    val fromCal = toCalendar(fromDdMmYyyy) ?: return null
    val toCal = toCalendar(toDdMmYyyy) ?: return null
    val diffMs = toCal.timeInMillis - fromCal.timeInMillis
    return kotlin.math.round(diffMs.toDouble() / 86_400_000.0).toLong()
  }

  fun formatNextWorkPhrase(
    workDateDdMmYyyy: String,
    nextDateDdMmYyyy: String,
  ): String {
    val nextCal = toCalendar(nextDateDdMmYyyy)
    val diff = daysBetween(workDateDdMmYyyy, nextDateDdMmYyyy)
    val weekday = spanishWeekdayName(nextDateDdMmYyyy)
    val shortDate = formatDdMmYy(nextDateDdMmYyyy)
    return when {
      diff == 1L && weekday.isNotBlank() -> "mañana $weekday $shortDate"
      nextCal != null && nextCal.get(Calendar.DAY_OF_WEEK) == Calendar.MONDAY && diff in 2L..3L ->
        "el lunes $shortDate"
      weekday.isNotBlank() -> "el $weekday $shortDate"
      else -> shortDate
    }
  }

  fun resolveWorkedTasksForDate(
    tasks: List<ProjectTask>,
    workDateDdMmYyyy: String,
  ): List<ProjectTask> {
    val targetKey = parseDdMmYyyyToComparableKey(workDateDdMmYyyy)
    if (targetKey == 0L) return emptyList()
    return tasks
      .filter { task ->
        !task.deleted &&
          (parseDdMmYyyyToComparableKey(task.firstPartDate) == targetKey ||
            parseDdMmYyyyToComparableKey(task.secondPartDate) == targetKey)
      }
      .sortedWith(
        compareBy<ProjectTask> { task ->
          val p1Same = parseDdMmYyyyToComparableKey(task.firstPartDate) == targetKey
          val p2Same = parseDdMmYyyyToComparableKey(task.secondPartDate) == targetKey
          when {
            p2Same && !p1Same -> 0
            p2Same && p1Same -> 1
            else -> 2
          }
        }.thenBy { it.sortOrder }.thenBy { it.title.lowercase(spanishLocale) }
      )
  }

  fun resolveChecklistWorkedStagesForDate(
    tasks: List<ProjectTask>,
    workDateDdMmYyyy: String,
    selectedLegacyKeys: Set<String> = emptySet(),
  ): List<Pair<ProjectTask, List<TaskStage>>> {
    val targetKey = parseDdMmYyyyToComparableKey(workDateDdMmYyyy)
    return tasks
      .filter { !it.deleted }
      .sortedWith(compareBy<ProjectTask> { it.sortOrder }.thenBy { it.title.lowercase(spanishLocale) })
      .mapNotNull { task ->
        val matched = task.stages.filter { stage ->
          if (!stage.completed) return@filter false
          val dateMatch = targetKey != 0L && parseDdMmYyyyToComparableKey(stage.completedDate) == targetKey
          val legacyMatch = stage.completedDate.isBlank() &&
            stageSelectionKey(task.id, stage.stageId) in selectedLegacyKeys
          dateMatch || legacyMatch
        }
        if (matched.isEmpty()) null else task to matched
      }
  }

  fun resolveLegacyCompletedStages(tasks: List<ProjectTask>): List<LegacyCompletedStageItem> =
    tasks
      .filter { !it.deleted }
      .sortedWith(compareBy<ProjectTask> { it.sortOrder }.thenBy { it.title.lowercase(spanishLocale) })
      .flatMap { task ->
        task.stages
          .filter { it.completed && it.completedDate.isBlank() }
          .map { stage -> LegacyCompletedStageItem(task, stage) }
      }

  fun resolvePendingNextCandidates(tasks: List<ProjectTask>): List<ProjectTask> =
    tasks
      .filter { !it.deleted && !it.isHoistCompleted }
      .sortedWith(
        compareByDescending<ProjectTask> { it.firstPartDate.isNotBlank() }
          .thenBy { it.sortOrder }
          .thenBy { it.title.lowercase(spanishLocale) }
      )

  fun resolveCleaningNextSuggestions(tasks: List<ProjectTask>): List<CleaningSuggestionGroup> =
    tasks
      .filter { !it.deleted && it.stages.any { st -> !st.completed } }
      .map { task ->
        val missing = task.stages.filter { !it.completed }
        val hasCompleted = task.stages.any { it.completed }
        CleaningSuggestionGroup(
          task = task,
          missingStages = missing,
          isPartialResume = hasCompleted,
        )
      }
      .sortedWith(
        compareByDescending<CleaningSuggestionGroup> { it.isPartialResume }
          .thenBy { it.task.sortOrder }
          .thenBy { it.task.title.lowercase(spanishLocale) }
      )

  fun defaultCleaningNextSelection(tasks: List<ProjectTask>): Set<String> {
    val suggestions = resolveCleaningNextSuggestions(tasks)
    if (suggestions.isEmpty()) return emptySet()
    val partials = suggestions.filter { it.isPartialResume }
    return if (partials.isNotEmpty()) {
      partials.flatMap { g -> g.missingStages.map { st -> stageSelectionKey(g.task.id, st.stageId) } }.toSet()
    } else {
      val firstPending = suggestions.first()
      firstPending.missingStages.map { st -> stageSelectionKey(firstPending.task.id, st.stageId) }.toSet()
    }
  }

  fun resolveRepairNextSuggestions(tasks: List<ProjectTask>): List<RepairSuggestionGroup> =
    tasks
      .filter { !it.deleted && it.stages.any { st -> !st.completed } }
      .map { task ->
        val pending = task.stages.filter { !it.completed }
        val inProg = task.stages.any { it.completed }
        RepairSuggestionGroup(
          task = task,
          pendingStages = pending,
          isInProgress = inProg,
        )
      }
      .sortedWith(
        compareByDescending<RepairSuggestionGroup> { it.isInProgress }
          .thenBy { it.task.sortOrder }
          .thenBy { it.task.title.lowercase(spanishLocale) }
      )

  fun defaultRepairNextSelection(tasks: List<ProjectTask>): Set<String> {
    val suggestions = resolveRepairNextSuggestions(tasks)
    if (suggestions.isEmpty()) return emptySet()
    val inProgress = suggestions.filter { it.isInProgress }
    return if (inProgress.isNotEmpty()) {
      inProgress.mapNotNull { g ->
        g.pendingStages.firstOrNull()?.let { st -> stageSelectionKey(g.task.id, st.stageId) }
      }.toSet()
    } else {
      val first = suggestions.first()
      listOfNotNull(first.pendingStages.firstOrNull()?.let { st -> stageSelectionKey(first.task.id, st.stageId) }).toSet()
    }
  }

  fun extractAutoObservationsForDate(
    tasks: List<ProjectTask>,
    workDateDdMmYyyy: String,
    projectType: ProjectType = ProjectType.POLIPASTO,
    selectedLegacyKeys: Set<String> = emptySet(),
  ): List<String> {
    val worked = when (projectType) {
      ProjectType.POLIPASTO -> resolveWorkedTasksForDate(tasks, workDateDdMmYyyy)
      ProjectType.LIMPIEZA, ProjectType.REPARACION -> {
        val workedToday = resolveChecklistWorkedStagesForDate(tasks, workDateDdMmYyyy, selectedLegacyKeys)
          .map { it.first }
        workedToday.ifEmpty {
          tasks.filter { !it.deleted && it.observation.isNotBlank() }
        }
      }
    }
    return worked.mapNotNull { task ->
      val obs = task.observation.trim()
      if (obs.isBlank()) {
        null
      } else if (obs.contains(task.title.trim(), ignoreCase = true)) {
        obs
      } else {
        "${task.title.trim()}: $obs"
      }
    }.distinct()
  }

  fun formatWorkedLine(
    task: ProjectTask,
    workDateDdMmYyyy: String,
  ): String {
    val targetKey = parseDdMmYyyyToComparableKey(workDateDdMmYyyy)
    val p1Same = parseDdMmYyyyToComparableKey(task.firstPartDate) == targetKey
    val p2Same = parseDdMmYyyyToComparableKey(task.secondPartDate) == targetKey
    val failedSuffix = if (task.hoistResult == ProjectTask.HOIST_RESULT_FAILED) " (No certificado)" else ""
    return when {
      p2Same && !p1Same ->
        "Se finaliza certificación de polipasto en ${task.title.trim()}$failedSuffix."
      p2Same && p1Same ->
        "Se realiza certificación de polipasto en ${task.title.trim()}$failedSuffix."
      else ->
        "Se inicia certificación de polipasto en ${task.title.trim()} (avance al 50%)."
    }
  }

  fun ensureSentenceEnd(raw: String): String {
    val clean = raw.trim().removePrefix("•").removePrefix("-").trim()
    if (clean.isEmpty()) return ""
    return if (clean.endsWith('.') || clean.endsWith('!') || clean.endsWith('?')) clean else "$clean."
  }

  fun joinSpanishList(items: List<String>): String =
    when (items.size) {
      0 -> ""
      1 -> items[0]
      2 -> "${items[0]} y ${items[1]}"
      else -> items.dropLast(1).joinToString(", ") + " y " + items.last()
    }

  fun buildHoistEmailSubject(year: Int): String =
    "Reporte diario de Avance - Certificación Anual de Polipastos $year"

  fun buildProjectEmailSubject(
    projectType: ProjectType,
    projectName: String,
    siteName: String,
    year: Int,
  ): String {
    val siteOrName = siteName.trim().ifBlank { projectName.trim() }
    return when (projectType) {
      ProjectType.POLIPASTO -> buildHoistEmailSubject(year)
      ProjectType.LIMPIEZA -> if (siteOrName.isNotBlank()) {
        "Reporte Diario Limpieza de turbinas $siteOrName $year."
      } else {
        "Reporte Diario Limpieza de turbinas $year."
      }
      ProjectType.REPARACION -> if (siteOrName.isNotBlank()) {
        "Reporte diario de Avance - Reparación de Palas $siteOrName $year"
      } else {
        "Reporte diario de Avance - Reparación de Palas $year"
      }
    }
  }

  fun escapeHtml(text: String): String =
    text
      .replace("&", "&amp;")
      .replace("<", "&lt;")
      .replace(">", "&gt;")
      .replace("\"", "&quot;")

  fun isSectionHeading(line: String): Boolean {
    val trimmed = line.trim()
    return trimmed.startsWith("Trabajos realizados", ignoreCase = true) ||
      trimmed.startsWith("Trabajos a realizar", ignoreCase = true) ||
      trimmed.equals("Observaciones.", ignoreCase = true) ||
      trimmed.equals("Observaciones", ignoreCase = true)
  }

  fun plainBodyToHtml(plainBody: String): String {
    val lines = plainBody.lines()
    val sb = StringBuilder()
    sb.append("<div style=\"font-family:Arial,Helvetica,sans-serif;font-size:14px;line-height:1.45;\">")
    var inList = false

    fun closeList() {
      if (inList) {
        sb.append("</ul>")
        inList = false
      }
    }

    lines.forEach { rawLine ->
      val trimmed = rawLine.trim()
      when {
        trimmed.isEmpty() -> {
          closeList()
          sb.append("<br/>")
        }
        trimmed.startsWith("•") || trimmed.startsWith("- ") -> {
          if (!inList) {
            sb.append("<ul style=\"margin:6px 0 12px 20px;padding-left:16px;\">")
            inList = true
          }
          val itemText = trimmed.removePrefix("•").removePrefix("-").trim()
          sb.append("<li style=\"margin:3px 0;\">${escapeHtml(itemText)}</li>")
        }
        isSectionHeading(trimmed) -> {
          closeList()
          sb.append("<p style=\"margin:10px 0 4px 0;\"><u><b>${escapeHtml(trimmed)}</b></u></p>")
        }
        trimmed.startsWith("Comparto ", ignoreCase = true) -> {
          closeList()
          val escaped = escapeHtml(trimmed)
          val highlighted = AVANCE_HIGHLIGHT_REGEX.replace(escaped) { match ->
            "<span style=\"background-color:#0F6E6E;color:#FFFFFF;font-weight:bold;padding:1px 4px;\">${match.value}</span>"
          }
          sb.append("<p style=\"margin:0 0 10px 18px;\">$highlighted</p>")
        }
        else -> {
          closeList()
          sb.append("<p style=\"margin:0 0 8px 0;\">${escapeHtml(trimmed)}</p>")
        }
      }
    }
    closeList()
    sb.append("</div>")
    return sb.toString()
  }

  fun buildHoistEmailReport(
    managerName: String,
    year: Int,
    progressPercentText: String,
    workDateDdMmYyyy: String,
    tasks: List<ProjectTask>,
    nextDateDdMmYyyy: String,
    selectedNextTaskIds: Set<String>,
    extraManualObservations: String = "",
    customAutoObservations: List<String>? = null,
    selectedTodayProcedures: List<String> = emptyList(),
    selectedNextProcedures: List<String> = emptyList(),
  ): HoistEmailReport = buildProjectEmailReport(
    projectType = ProjectType.POLIPASTO,
    projectName = "",
    siteName = "",
    managerName = managerName,
    year = year,
    progressPercentText = progressPercentText,
    workDateDdMmYyyy = workDateDdMmYyyy,
    tasks = tasks,
    nextDateDdMmYyyy = nextDateDdMmYyyy,
    selectedNextHoistTaskIds = selectedNextTaskIds,
    extraManualObservations = extraManualObservations,
    customAutoObservations = customAutoObservations,
    selectedTodayProcedures = selectedTodayProcedures,
    selectedNextProcedures = selectedNextProcedures,
  )

  fun buildProjectEmailReport(
    projectType: ProjectType,
    projectName: String,
    siteName: String,
    managerName: String,
    year: Int,
    progressPercentText: String,
    workDateDdMmYyyy: String,
    tasks: List<ProjectTask>,
    nextDateDdMmYyyy: String,
    selectedNextHoistTaskIds: Set<String> = emptySet(),
    selectedNextStageKeys: Set<String> = emptySet(),
    selectedLegacyWorkedStageKeys: Set<String> = emptySet(),
    selectedTodayProcedures: List<String> = emptyList(),
    selectedNextProcedures: List<String> = emptyList(),
    extraManualObservations: String = "",
    customAutoObservations: List<String>? = null,
  ): HoistEmailReport {
    val cleanManager = managerName.trim()
    val greeting = if (cleanManager.isNotBlank()) "Buenas tardes $cleanManager:" else "Buenas tardes:"
    val pctClean = progressPercentText.trim().let { if (it.endsWith("%")) it else "$it%" }
    val placeLabel = siteName.trim().ifBlank { projectName.trim() }.ifBlank { "parque eólico" }

    val autoObservations = customAutoObservations
      ?: extractAutoObservationsForDate(tasks, workDateDdMmYyyy, projectType, selectedLegacyWorkedStageKeys)

    val manualObsLines = extraManualObservations
      .lines()
      .map { it.trim().removePrefix("•").removePrefix("-").trim() }
      .filter { it.isNotBlank() }

    val allObservations = (autoObservations + manualObsLines).distinct()
    val todayProcs = selectedTodayProcedures.map(::ensureSentenceEnd).filter { it.isNotBlank() }
    val nextProcs = selectedNextProcedures.map(::ensureSentenceEnd).filter { it.isNotBlank() }

    var workedUnitsCount = 0
    val workedBullets = mutableListOf<String>()
    val nextBullets = mutableListOf<String>()

    when (projectType) {
      ProjectType.POLIPASTO -> {
        val workedTasks = resolveWorkedTasksForDate(tasks, workDateDdMmYyyy)
        workedUnitsCount = workedTasks.size
        workedTasks.forEach { task ->
          workedBullets.add(formatWorkedLine(task, workDateDdMmYyyy))
        }
        workedBullets.addAll(todayProcs)

        val selectedNextTasks = resolvePendingNextCandidates(tasks).filter { it.id in selectedNextHoistTaskIds }
        val nextFinishTasks = selectedNextTasks.filter { it.firstPartDate.isNotBlank() && it.secondPartDate.isBlank() }
        val nextNewTasks = selectedNextTasks.filter { it.firstPartDate.isBlank() }
        nextFinishTasks.forEach { task ->
          nextBullets.add("Término de certificación de polipasto en ${task.title.trim()}.")
        }
        if (nextNewTasks.isNotEmpty()) {
          val joined = joinSpanishList(nextNewTasks.map { it.title.trim() })
          nextBullets.add("Trabajos de certificación de polipasto en $joined.")
        }
        nextBullets.addAll(nextProcs)
      }

      ProjectType.LIMPIEZA -> {
        val workedGroups = resolveChecklistWorkedStagesForDate(tasks, workDateDdMmYyyy, selectedLegacyWorkedStageKeys)
        workedUnitsCount = workedGroups.size
        workedBullets.addAll(todayProcs)
        workedGroups.forEach { (task, stagesDone) ->
          val title = task.title.trim()
          val allCompleted = task.stages.isNotEmpty() && task.stages.all { it.completed }
          if (allCompleted && stagesDone.size == task.stages.size) {
            workedBullets.add("Se realiza limpieza completa en $title.")
          } else if (allCompleted) {
            workedBullets.add("Se finaliza limpieza en $title (${joinSpanishList(stagesDone.map { it.name.trim() })}).")
          } else {
            workedBullets.add("Limpieza en $title: ${joinSpanishList(stagesDone.map { it.name.trim() })}.")
          }
        }

        val cleaningSuggestions = resolveCleaningNextSuggestions(tasks)
        val resumeLines = mutableListOf<String>()
        val startNewTitles = mutableListOf<String>()
        cleaningSuggestions.forEach { group ->
          val pickedMissing = group.missingStages.filter { st ->
            stageSelectionKey(group.task.id, st.stageId) in selectedNextStageKeys
          }
          if (pickedMissing.isNotEmpty()) {
            val title = group.task.title.trim()
            if (group.isPartialResume) {
              val allMissingPicked = pickedMissing.size == group.missingStages.size
              if (allMissingPicked) {
                resumeLines.add(
                  "Continuar y finalizar limpieza en $title (pendiente: ${joinSpanishList(pickedMissing.map { it.name.trim() })})."
                )
              } else {
                resumeLines.add(
                  "Limpieza en $title: ${joinSpanishList(pickedMissing.map { it.name.trim() })}."
                )
              }
            } else if (pickedMissing.size == group.missingStages.size) {
              startNewTitles.add(title)
            } else {
              resumeLines.add(
                "Iniciar limpieza en $title (${joinSpanishList(pickedMissing.map { it.name.trim() })})."
              )
            }
          }
        }
        nextBullets.addAll(nextProcs)
        nextBullets.addAll(resumeLines)
        if (startNewTitles.isNotEmpty()) {
          nextBullets.add("Comienzo de limpieza en ${joinSpanishList(startNewTitles)}.")
        }
      }

      ProjectType.REPARACION -> {
        val workedGroups = resolveChecklistWorkedStagesForDate(tasks, workDateDdMmYyyy, selectedLegacyWorkedStageKeys)
        workedUnitsCount = workedGroups.sumOf { it.second.size }
        val activeTaskCount = tasks.count { !it.deleted }
        workedBullets.addAll(todayProcs)
        workedGroups.forEach { (task, stagesDone) ->
          val labelPrefix = task.subtitle.trim().let { sub ->
            if (sub.isNotBlank()) "${task.title.trim()} ($sub)" else task.title.trim()
          }
          stagesDone.forEach { st ->
            if (activeTaskCount > 1) {
              workedBullets.add("$labelPrefix: ${ensureSentenceEnd(st.name)}")
            } else {
              workedBullets.add(ensureSentenceEnd(st.name))
            }
          }
        }

        val repairSuggestions = resolveRepairNextSuggestions(tasks)
        nextBullets.addAll(nextProcs)
        repairSuggestions.forEach { group ->
          val picked = group.pendingStages.filter { st ->
            stageSelectionKey(group.task.id, st.stageId) in selectedNextStageKeys
          }
          val labelPrefix = group.task.subtitle.trim().let { sub ->
            if (sub.isNotBlank()) "${group.task.title.trim()} ($sub)" else group.task.title.trim()
          }
          picked.forEach { st ->
            val verb = if (group.isInProgress) "Continuar con ${st.name.trim()}" else st.name.trim()
            if (activeTaskCount > 1) {
              nextBullets.add("$labelPrefix: ${ensureSentenceEnd(verb)}")
            } else {
              nextBullets.add(ensureSentenceEnd(verb))
            }
          }
        }
      }
    }

    val activeTaskList = tasks.filter { !it.deleted }
    val introLine = when (projectType) {
      ProjectType.POLIPASTO ->
        "Comparto con usted el avance de certificación anual polipastos $year. Avance total $pctClean."
      ProjectType.LIMPIEZA ->
        "Comparto reporte de avance de limpieza de aerogeneradores correspondiente a $placeLabel. Avance al $pctClean."
      ProjectType.REPARACION -> {
        val targetPhrase = if (activeTaskList.size == 1) {
          val onlyTask = activeTaskList.first()
          val bladeInfo = onlyTask.subtitle.trim().let { if (it.isNotBlank()) " ($it)" else "" }
          "${onlyTask.title.trim()}$bladeInfo"
        } else {
          placeLabel
        }
        "Comparto con usted el reporte diario correspondiente al avance de reparación en $targetPhrase. Avance aproximado $pctClean."
      }
    }

    val emptyWorkedFallback = when (projectType) {
      ProjectType.POLIPASTO -> "• Sin certificaciones registradas en esta fecha."
      ProjectType.LIMPIEZA -> "• Sin limpiezas ni procedimientos registrados en esta fecha."
      ProjectType.REPARACION -> "• Sin etapas de reparación registradas en esta fecha."
    }

    val body = buildString {
      appendLine(greeting)
      appendLine()
      appendLine(introLine)
      appendLine()
      appendLine("Trabajos realizados el día ${formatSpanishDayAndShortDate(workDateDdMmYyyy)}")
      if (workedBullets.isEmpty()) {
        appendLine(emptyWorkedFallback)
      } else {
        workedBullets.forEach { appendLine("• ${ensureSentenceEnd(it)}") }
      }
      appendLine()
      appendLine("Trabajos a realizar ${formatNextWorkPhrase(workDateDdMmYyyy, nextDateDdMmYyyy)}.")
      if (nextBullets.isEmpty()) {
        appendLine("• Por definir según planificación en sitio.")
      } else {
        nextBullets.forEach { appendLine("• ${ensureSentenceEnd(it)}") }
      }
      appendLine()
      appendLine("Observaciones.")
      if (allObservations.isEmpty()) {
        appendLine("• Sin observaciones.")
      } else {
        allObservations.forEach { obs ->
          appendLine("• $obs")
        }
      }
    }.trimEnd()

    return HoistEmailReport(
      subject = buildProjectEmailSubject(projectType, projectName, siteName, year),
      body = body,
      htmlBody = plainBodyToHtml(body),
      workDateDdMmYyyy = workDateDdMmYyyy,
      nextDateDdMmYyyy = nextDateDdMmYyyy,
      workedCount = workedUnitsCount,
      autoObservations = autoObservations,
    )
  }
}
