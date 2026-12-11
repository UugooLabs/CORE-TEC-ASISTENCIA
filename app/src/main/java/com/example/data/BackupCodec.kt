package com.example.data

import com.example.model.AdminTier
import com.example.model.AttendanceCrew
import com.example.model.AttendanceModality
import com.example.model.AttendanceRecord
import com.example.model.AttendanceWorkType
import com.example.model.CollaboratorRole
import com.example.model.CrewMember
import com.example.model.OvertimePolicy
import com.example.model.Project
import com.example.model.ProjectTask
import com.example.model.ProjectType
import com.example.model.TaskStage
import com.example.model.WorkerProfile
import com.example.model.WorkerProjectAssignment
import com.example.model.computeProjectSummary
import com.example.model.sanitizeIsoDateKey
import java.util.Locale
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

enum class BackupRestoreMode(
  val title: String,
  val subtitle: String,
) {
  RESTORE_IN_PLACE(
    title = "Restaurar originales",
    subtitle = "Recupera proyectos eliminados con su ID original y actualiza los que administras.",
  ),
  RESTORE_AS_COPIES(
    title = "Recuperar como copias nuevas",
    subtitle = "Crea proyectos nuevos con toda su información sin sobrescribir los actuales.",
  ),
}

data class BackupRestoreSummary(
  val projectCount: Int,
  val taskCount: Int,
  val attendanceCount: Int,
  val crewCount: Int,
  val workerProfileCount: Int,
)

data class ProjectBackupEntry(
  val originalProjectId: String = "",
  val name: String = "",
  val code: String = "",
  val siteName: String = "",
  val projectType: String = ProjectType.POLIPASTO.name,
  val displaced: Boolean = false,
  val startDate: String = "",
  val endDate: String = "",
  val overtimePolicy: OvertimePolicy? = null,
  val reportManagerName: String = "",
  val reportRecipientEmail: String = "",
  val reportCcEmails: String = "",
  val attendanceExemptEmails: List<String> = emptyList(),
  val crewRoster: List<CrewMember> = emptyList(),
  val tasks: List<ProjectTask> = emptyList(),
  val attendance: List<AttendanceRecord> = emptyList(),
  val crews: List<AttendanceCrew> = emptyList(),
)

data class BackupBundle(
  val format: String = BackupCodec.FORMAT_ID,
  val version: Int = BackupCodec.CURRENT_VERSION,
  val exportedAtMillis: Long = System.currentTimeMillis(),
  val exportedByEmail: String = "",
  val projects: List<ProjectBackupEntry> = emptyList(),
  val workerProfiles: List<WorkerProfile> = emptyList(),
) {
  fun summary(): BackupRestoreSummary = BackupRestoreSummary(
    projectCount = projects.size,
    taskCount = projects.sumOf { it.tasks.size },
    attendanceCount = projects.sumOf { it.attendance.size },
    crewCount = projects.sumOf { it.crews.size },
    workerProfileCount = workerProfiles.size,
  )
}

object BackupCodec {
  const val FORMAT_ID = "avance_wtg_backup"
  const val CURRENT_VERSION = 1

  private val DATE_KEY_REGEX = Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$")
  private val MONTH_KEY_REGEX = Regex("^[0-9]{4}-[0-9]{2}$")
  private val TIME_HH_MM_REGEX = Regex("^[0-2][0-9]:[0-5][0-9]$")
  private val EMAIL_REGEX = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
  private val VALID_ID_REGEX = Regex("^[a-zA-Z0-9_-]{4,128}$")

  fun isValidFirestoreId(id: String): Boolean = VALID_ID_REGEX.matches(id)

  fun sanitizeTimeOrEmpty(raw: String?): String {
    val clean = raw?.trim().orEmpty()
    return if (clean.isEmpty() || TIME_HH_MM_REGEX.matches(clean)) clean else ""
  }

  fun sanitizeDisplayDate(rawDisplay: String?, dateKey: String): String {
    val clean = rawDisplay?.trim().orEmpty()
    if (clean.length in 8..20) return clean
    if (DATE_KEY_REGEX.matches(dateKey)) {
      val parts = dateKey.split("-")
      return "${parts[2]}/${parts[1]}/${parts[0]}"
    }
    return "01/01/2026"
  }

  fun sanitizeMonthKey(rawMonth: String?, dateKey: String): String {
    val clean = rawMonth?.trim().orEmpty()
    if (MONTH_KEY_REGEX.matches(clean)) return clean
    return if (DATE_KEY_REGEX.matches(dateKey)) dateKey.take(7) else "2026-01"
  }

  fun sanitizeHoistResult(raw: String?): String = when (raw?.trim()) {
    ProjectTask.HOIST_RESULT_CERTIFIED -> ProjectTask.HOIST_RESULT_CERTIFIED
    ProjectTask.HOIST_RESULT_FAILED -> ProjectTask.HOIST_RESULT_FAILED
    else -> ""
  }

  fun encodeBundleToJson(bundle: BackupBundle): String {
    val root = JSONObject()
    root.put("format", FORMAT_ID)
    root.put("version", CURRENT_VERSION)
    root.put("exportedAtMillis", bundle.exportedAtMillis)
    root.put("exportedByEmail", bundle.exportedByEmail.trim().lowercase(Locale.ROOT))

    val projectsArr = JSONArray()
    bundle.projects.forEach { entry ->
      val pObj = JSONObject()
      pObj.put("originalProjectId", entry.originalProjectId)
      pObj.put("name", entry.name.trim().ifBlank { "Proyecto" }.take(80))
      pObj.put("code", entry.code.trim().take(30))
      pObj.put("siteName", entry.siteName.trim().take(80))
      pObj.put("projectType", ProjectType.fromRaw(entry.projectType).name)
      pObj.put("displaced", entry.displaced)
      if (entry.startDate.isNotBlank()) pObj.put("startDate", sanitizeIsoDateKey(entry.startDate))
      if (entry.endDate.isNotBlank()) pObj.put("endDate", sanitizeIsoDateKey(entry.endDate))
      pObj.put("reportManagerName", entry.reportManagerName.trim().take(80))
      pObj.put("reportRecipientEmail", entry.reportRecipientEmail.trim().take(300))
      pObj.put("reportCcEmails", entry.reportCcEmails.trim().take(500))
      if (entry.attendanceExemptEmails.isNotEmpty()) {
        pObj.put(
          "attendanceExemptEmails",
          JSONArray(entry.attendanceExemptEmails.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.distinct().take(30))
        )
      }
      entry.overtimePolicy?.let { pObj.put("overtimePolicy", mapToJsonObject(it.toMap())) }

      val rosterArr = JSONArray()
      entry.crewRoster.take(60).forEach { m ->
        rosterArr.put(
          JSONObject()
            .put("email", m.normalizedEmail.take(120))
            .put("displayName", m.displayName.trim().take(100))
        )
      }
      pObj.put("crewRoster", rosterArr)

      val tasksArr = JSONArray()
      entry.tasks.take(500).forEach { t ->
        val tObj = JSONObject()
        tObj.put("taskId", t.id.ifBlank { UUID.randomUUID().toString() })
        tObj.put("title", t.title.trim().ifBlank { "WTG" }.take(100))
        tObj.put("subtitle", t.subtitle.trim().take(100))
        tObj.put("sortOrder", t.sortOrder.coerceIn(0L, 1_000_000L))
        tObj.put("progressPercent", t.progressPercent.coerceIn(0L, 100L))
        tObj.put("firstPartDate", t.firstPartDate.trim().take(32))
        tObj.put("secondPartDate", t.secondPartDate.trim().take(32))
        tObj.put("hoistResult", sanitizeHoistResult(t.hoistResult))
        tObj.put("observation", t.observation.trim().take(150))
        com.example.model.normalizeOptionalPercent(t.calibratedProgressPercent)?.let {
          tObj.put("calibratedProgressPercent", it)
        }
        val preList = com.example.model.normalizeStageWorkDays(t.preRepairWorkDays)
        if (preList.isNotEmpty()) {
          val preArr = JSONArray()
          preList.forEach { wd ->
            val wObj = JSONObject().put("date", wd.date).put("note", wd.note)
            wd.calibratedPercent?.let { wObj.put("calibratedPercent", it) }
            preArr.put(wObj)
          }
          tObj.put("preRepairWorkDays", preArr)
        }
        val stArr = JSONArray()
        t.stages.take(30).forEach { st ->
          val stObj = JSONObject()
            .put("stageId", st.stageId.ifBlank { UUID.randomUUID().toString().take(12) }.take(64))
            .put("name", st.name.trim().ifBlank { "Etapa" }.take(80))
            .put("completed", st.completed)
            .put("completedDate", if (st.completed) st.completedDate.trim().take(32) else "")
          val cleanPlanned = st.plannedDate.trim().take(32)
          if (cleanPlanned.isNotEmpty()) stObj.put("plannedDate", cleanPlanned)
          com.example.model.normalizeOptionalPercent(st.calibratedPercent)?.let {
            stObj.put("calibratedPercent", it)
          }
          val wdList = com.example.model.normalizeStageWorkDays(st.workDays)
          if (wdList.isNotEmpty()) {
            val wdArr = JSONArray()
            wdList.forEach { wd ->
              val wObj = JSONObject().put("date", wd.date).put("note", wd.note)
              wd.calibratedPercent?.let { wObj.put("calibratedPercent", it) }
              wdArr.put(wObj)
            }
            stObj.put("workDays", wdArr)
          }
          stArr.put(stObj)
        }
        tObj.put("stages", stArr)
        tasksArr.put(tObj)
      }
      pObj.put("tasks", tasksArr)

      val attArr = JSONArray()
      entry.attendance.forEach { rec ->
        if (!DATE_KEY_REGEX.matches(rec.dateKey)) return@forEach
        val aObj = JSONObject()
        aObj.put("recordId", rec.id)
        aObj.put("userId", rec.userId.take(128))
        aObj.put("userEmail", rec.normalizedEmail.ifBlank { rec.userId }.take(120))
        aObj.put("userName", rec.userName.trim().take(100))
        if (rec.normalizedUserCode.isNotBlank()) aObj.put("userCode", rec.normalizedUserCode)
        aObj.put("markedByEmail", rec.markedByEmail.trim().lowercase(Locale.ROOT).take(120))
        aObj.put("markedByName", rec.markedByName.trim().take(100))
        aObj.put("markedAtMillis", rec.markedAtMillis.coerceAtLeast(0L))
        aObj.put("projectName", rec.projectName.trim().ifBlank { entry.name }.take(80))
        aObj.put("projectCode", rec.projectCode.trim().take(30))
        aObj.put("workType", rec.resolvedWorkType.name)
        aObj.put("modality", rec.resolvedModality.name)
        aObj.put("dateKey", rec.dateKey)
        aObj.put("displayDate", sanitizeDisplayDate(rec.displayDate, rec.dateKey))
        aObj.put("monthKey", sanitizeMonthKey(rec.monthKey, rec.dateKey))
        aObj.put("entryTime", sanitizeTimeOrEmpty(rec.entryTime))
        aObj.put("lunchTime", sanitizeTimeOrEmpty(rec.lunchTime))
        aObj.put("exitTime", sanitizeTimeOrEmpty(rec.exitTime))
        rec.entryLat?.let { aObj.put("entryLat", it) }
        rec.entryLon?.let { aObj.put("entryLon", it) }
        rec.exitLat?.let { aObj.put("exitLat", it) }
        rec.exitLon?.let { aObj.put("exitLon", it) }
        aObj.put("holiday", rec.holiday)
        aObj.put("manualTime", rec.manualTime)
        if (rec.telegramEntryMessageId > 0L) aObj.put("telegramEntryMessageId", rec.telegramEntryMessageId)
        if (rec.telegramExitMessageId > 0L) aObj.put("telegramExitMessageId", rec.telegramExitMessageId)
        aObj.put("note", rec.note.trim().take(150))
        attArr.put(aObj)
      }
      pObj.put("attendance", attArr)

      val crewsArr = JSONArray()
      entry.crews.forEach { crew ->
        if (crew.name.isBlank() || crew.members.isEmpty()) return@forEach
        val cObj = JSONObject()
        cObj.put("crewId", crew.id)
        cObj.put("name", crew.name.trim().take(60))
        val memArr = JSONArray()
        crew.members.take(30).forEach { m ->
          val mObj = JSONObject()
            .put("email", m.normalizedEmail.ifBlank { m.displayName.lowercase(Locale.ROOT) }.take(120))
            .put("displayName", m.displayName.trim().take(100))
          if (m.normalizedUserCode.isNotBlank()) mObj.put("userCode", m.normalizedUserCode)
          memArr.put(mObj)
        }
        cObj.put("members", memArr)
        crewsArr.put(cObj)
      }
      pObj.put("crews", crewsArr)

      projectsArr.put(pObj)
    }
    root.put("projects", projectsArr)

    val workersArr = JSONArray()
    bundle.workerProfiles.forEach { wp ->
      val cleanEmail = wp.normalizedEmail
      if (!EMAIL_REGEX.matches(cleanEmail)) return@forEach
      val projAssignArr = JSONArray()
      wp.projectAssignments.take(40).forEach { assign ->
        if (assign.projectId.isBlank()) return@forEach
        projAssignArr.put(
          JSONObject()
            .put("projectId", assign.projectId.trim().take(128))
            .put("startDate", sanitizeIsoDateKey(assign.startDate))
            .put("endDate", sanitizeIsoDateKey(assign.endDate))
        )
      }
      workersArr.put(
        JSONObject()
          .put("email", cleanEmail.take(120))
          .put("displayName", wp.bestDisplayName().take(100))
          .put("photoUrl", wp.photoUrl.trim().take(80_000))
          .put("role", wp.resolvedRole.name)
          .put("adminTier", wp.resolvedAdminTier.name)
          .put("userCode", wp.userCode.trim().take(30))
          .put("temporaryWarehouseKeeper", wp.temporaryWarehouseKeeper)
          .put("irataLevel", wp.irataLevel.trim().take(40))
          .put("irataRenewalDate", wp.irataRenewalDate.trim().take(32))
          .put("gwoCert", wp.gwoCert.trim().take(80))
          .put("gwoRenewalDate", wp.gwoRenewalDate.trim().take(32))
          .put("driverLicense", wp.driverLicense.trim().take(40))
          .put("contractEndDate", sanitizeIsoDateKey(wp.contractEndDate))
          .put("projectAssignments", projAssignArr)
          .put("notes", wp.notes.trim().take(200))
      )
    }
    root.put("workerProfiles", workersArr)

    return root.toString(2)
  }

  fun decodeJsonToBundle(rawJson: String): Result<BackupBundle> = runCatching {
    val trimmed = rawJson.trim()
    require(trimmed.startsWith("{")) { "El archivo no tiene formato JSON válido." }
    val root = JSONObject(trimmed)
    val format = root.optString("format", "")
    require(format == FORMAT_ID || root.has("projects")) {
      "El archivo seleccionado no corresponde a un respaldo de Avance WTG."
    }

    val projectsArr = root.optJSONArray("projects") ?: JSONArray()
    val parsedProjects = mutableListOf<ProjectBackupEntry>()
    for (i in 0 until projectsArr.length()) {
      val pObj = projectsArr.optJSONObject(i) ?: continue
      val rawName = pObj.optString("name", "").trim()
      if (rawName.isBlank()) continue
      val projType = ProjectType.fromRaw(pObj.optString("projectType", ProjectType.POLIPASTO.name))
      val origId = pObj.optString("originalProjectId", "").trim()

      val policy = pObj.optJSONObject("overtimePolicy")?.let { policyFromMap(jsonObjectToMap(it)) }
      val roster = parseCrewMembers(pObj.optJSONArray("crewRoster")).take(60)

      val tasksArr = pObj.optJSONArray("tasks") ?: JSONArray()
      val parsedTasks = mutableListOf<ProjectTask>()
      for (tIdx in 0 until tasksArr.length()) {
        val tObj = tasksArr.optJSONObject(tIdx) ?: continue
        val title = tObj.optString("title", "").trim().ifBlank { "WTG ${tIdx + 1}" }.take(100)
        val stArr = tObj.optJSONArray("stages") ?: JSONArray()
        val parsedStages = mutableListOf<TaskStage>()
        for (sIdx in 0 until stArr.length()) {
          val sObj = stArr.optJSONObject(sIdx) ?: continue
          val sName = sObj.optString("name", "").trim().take(80)
          if (sName.isBlank()) continue
          val completed = sObj.optBoolean("completed", false)
          val wdArr = sObj.optJSONArray("workDays")
          val parsedWorkDays = mutableListOf<com.example.model.TaskStageWorkDay>()
          if (wdArr != null) {
            for (wIdx in 0 until wdArr.length()) {
              val wObj = wdArr.optJSONObject(wIdx) ?: continue
              val wDate = wObj.optString("date", "").trim().take(32)
              if (wDate.isNotEmpty()) {
                val calVal = if (wObj.has("calibratedPercent") && !wObj.isNull("calibratedPercent")) {
                  com.example.model.normalizeOptionalPercent(wObj.optDouble("calibratedPercent", Double.NaN))
                } else null
                parsedWorkDays.add(
                  com.example.model.TaskStageWorkDay(
                    date = wDate,
                    note = wObj.optString("note", "").trim().take(200),
                    calibratedPercent = calVal,
                  )
                )
              }
            }
          }
          val stageCal = if (sObj.has("calibratedPercent") && !sObj.isNull("calibratedPercent")) {
            com.example.model.normalizeOptionalPercent(sObj.optDouble("calibratedPercent", Double.NaN))
          } else null
          parsedStages.add(
            TaskStage(
              stageId = sObj.optString("stageId", "").ifBlank { "st_${i}_${tIdx}_$sIdx" }.take(64),
              name = sName,
              completed = completed,
              completedDate = if (completed) sObj.optString("completedDate", "").trim().take(32) else "",
              plannedDate = sObj.optString("plannedDate", "").trim().take(32),
              workDays = com.example.model.normalizeStageWorkDays(parsedWorkDays),
              calibratedPercent = stageCal,
            )
          )
        }
        val preArr = tObj.optJSONArray("preRepairWorkDays")
        val parsedPreWorkDays = mutableListOf<com.example.model.TaskStageWorkDay>()
        if (preArr != null) {
          for (pIdx in 0 until preArr.length()) {
            val wObj = preArr.optJSONObject(pIdx) ?: continue
            val wDate = wObj.optString("date", "").trim().take(32)
            if (wDate.isNotEmpty()) {
              val calVal = if (wObj.has("calibratedPercent") && !wObj.isNull("calibratedPercent")) {
                com.example.model.normalizeOptionalPercent(wObj.optDouble("calibratedPercent", Double.NaN))
              } else null
              parsedPreWorkDays.add(
                com.example.model.TaskStageWorkDay(
                  date = wDate,
                  note = wObj.optString("note", "").trim().take(200),
                  calibratedPercent = calVal,
                )
              )
            }
          }
        }
        val taskCal = if (tObj.has("calibratedProgressPercent") && !tObj.isNull("calibratedProgressPercent")) {
          com.example.model.normalizeOptionalPercent(tObj.optDouble("calibratedProgressPercent", Double.NaN))
        } else null
        parsedTasks.add(
          ProjectTask(
            id = tObj.optString("taskId", "").trim(),
            title = title,
            subtitle = tObj.optString("subtitle", "").trim().take(100),
            sortOrder = tObj.optLong("sortOrder", tIdx.toLong()).coerceIn(0L, 1_000_000L),
            progressPercent = tObj.optLong("progressPercent", 0L).coerceIn(0L, 100L),
            firstPartDate = tObj.optString("firstPartDate", "").trim().take(32),
            secondPartDate = tObj.optString("secondPartDate", "").trim().take(32),
            hoistResult = sanitizeHoistResult(tObj.optString("hoistResult", "")),
            observation = tObj.optString("observation", "").trim().take(150),
            preRepairWorkDays = com.example.model.normalizeStageWorkDays(parsedPreWorkDays),
            calibratedProgressPercent = taskCal,
            stages = parsedStages.take(30),
          )
        )
      }

      val attArr = pObj.optJSONArray("attendance") ?: JSONArray()
      val parsedAtt = mutableListOf<AttendanceRecord>()
      for (aIdx in 0 until attArr.length()) {
        val aObj = attArr.optJSONObject(aIdx) ?: continue
        val dateKey = aObj.optString("dateKey", "").trim()
        if (!DATE_KEY_REGEX.matches(dateKey)) continue
        val wt = AttendanceWorkType.fromRaw(aObj.optString("workType", AttendanceWorkType.PROYECTO.name))
        val mod = if (wt == AttendanceWorkType.PROYECTO) {
          AttendanceModality.fromRaw(aObj.optString("modality", AttendanceModality.NORMAL.name))
        } else {
          AttendanceModality.NORMAL
        }
        val email = aObj.optString("userEmail", "").trim().lowercase(Locale.ROOT).take(120)
        if (email.isBlank()) continue
        parsedAtt.add(
          AttendanceRecord(
            id = aObj.optString("recordId", "").trim(),
            userId = aObj.optString("userId", "").trim().take(128),
            userEmail = email,
            userName = aObj.optString("userName", "").trim().take(100),
            userCode = aObj.optString("userCode", "").trim().uppercase(Locale.ROOT).take(30),
            markedByEmail = aObj.optString("markedByEmail", "").trim().lowercase(Locale.ROOT).take(120),
            markedByName = aObj.optString("markedByName", "").trim().take(100),
            markedAtMillis = aObj.optLong("markedAtMillis", 0L).coerceAtLeast(0L),
            projectName = aObj.optString("projectName", rawName).trim().ifBlank { rawName }.take(80),
            projectCode = aObj.optString("projectCode", "").trim().take(30),
            workType = wt.name,
            modality = mod.name,
            dateKey = dateKey,
            displayDate = sanitizeDisplayDate(aObj.optString("displayDate", ""), dateKey),
            monthKey = sanitizeMonthKey(aObj.optString("monthKey", ""), dateKey),
            entryTime = sanitizeTimeOrEmpty(aObj.optString("entryTime", "")),
            lunchTime = sanitizeTimeOrEmpty(aObj.optString("lunchTime", "")),
            exitTime = sanitizeTimeOrEmpty(aObj.optString("exitTime", "")),
            entryLat = if (aObj.has("entryLat") && !aObj.isNull("entryLat")) aObj.optDouble("entryLat") else null,
            entryLon = if (aObj.has("entryLon") && !aObj.isNull("entryLon")) aObj.optDouble("entryLon") else null,
            exitLat = if (aObj.has("exitLat") && !aObj.isNull("exitLat")) aObj.optDouble("exitLat") else null,
            exitLon = if (aObj.has("exitLon") && !aObj.isNull("exitLon")) aObj.optDouble("exitLon") else null,
            holiday = aObj.optBoolean("holiday", false),
            manualTime = aObj.optBoolean("manualTime", false),
            telegramEntryMessageId = aObj.optLong("telegramEntryMessageId", 0L).coerceAtLeast(0L),
            telegramExitMessageId = aObj.optLong("telegramExitMessageId", 0L).coerceAtLeast(0L),
            note = aObj.optString("note", "").trim().take(150),
          )
        )
      }

      val crewsArr = pObj.optJSONArray("crews") ?: JSONArray()
      val parsedCrews = mutableListOf<AttendanceCrew>()
      for (cIdx in 0 until crewsArr.length()) {
        val cObj = crewsArr.optJSONObject(cIdx) ?: continue
        val crewName = cObj.optString("name", "").trim().take(60)
        val members = parseCrewMembers(cObj.optJSONArray("members")).take(30)
        if (crewName.isBlank() || members.isEmpty()) continue
        parsedCrews.add(
          AttendanceCrew(
            id = cObj.optString("crewId", "").trim(),
            name = crewName,
            members = members,
          )
        )
      }

      parsedProjects.add(
        ProjectBackupEntry(
          originalProjectId = origId,
          name = rawName.take(80),
          code = pObj.optString("code", "").trim().take(30),
          siteName = pObj.optString("siteName", "").trim().take(80),
          projectType = projType.name,
          displaced = pObj.optBoolean("displaced", false),
          startDate = sanitizeIsoDateKey(pObj.optString("startDate", "")),
          endDate = sanitizeIsoDateKey(pObj.optString("endDate", "")),
          overtimePolicy = policy,
          reportManagerName = pObj.optString("reportManagerName", "").trim().take(80),
          reportRecipientEmail = pObj.optString("reportRecipientEmail", "").trim().take(300),
          reportCcEmails = pObj.optString("reportCcEmails", "").trim().take(500),
          attendanceExemptEmails = buildList {
            val arr = pObj.optJSONArray("attendanceExemptEmails")
            if (arr != null) {
              for (k in 0 until arr.length()) {
                val em = arr.optString(k, "").trim().lowercase(Locale.ROOT)
                if (EMAIL_REGEX.matches(em)) add(em)
              }
            }
          }.distinct().take(30),
          crewRoster = roster,
          tasks = parsedTasks.take(500),
          attendance = parsedAtt,
          crews = parsedCrews,
        )
      )
    }

    val workersArr = root.optJSONArray("workerProfiles") ?: JSONArray()
    val parsedWorkers = mutableListOf<WorkerProfile>()
    for (wIdx in 0 until workersArr.length()) {
      val wObj = workersArr.optJSONObject(wIdx) ?: continue
      val cleanEmail = wObj.optString("email", "").trim().lowercase(Locale.ROOT)
      if (!EMAIL_REGEX.matches(cleanEmail) || cleanEmail.length > 120) continue
      val dispName = wObj.optString("displayName", "").trim()
        .ifBlank { cleanEmail.substringBefore("@") }
        .take(100)
      val assignArr = wObj.optJSONArray("projectAssignments")
      val parsedAssigns = mutableListOf<WorkerProjectAssignment>()
      if (assignArr != null) {
        for (aIdx in 0 until minOf(assignArr.length(), 40)) {
          val aObj = assignArr.optJSONObject(aIdx) ?: continue
          val pid = aObj.optString("projectId", "").trim().take(128)
          if (pid.isBlank()) continue
          parsedAssigns.add(
            WorkerProjectAssignment(
              projectId = pid,
              startDate = sanitizeIsoDateKey(aObj.optString("startDate", "")),
              endDate = sanitizeIsoDateKey(aObj.optString("endDate", "")),
            )
          )
        }
      }
      parsedWorkers.add(
        WorkerProfile(
          email = cleanEmail,
          displayName = dispName,
          photoUrl = wObj.optString("photoUrl", "").trim().take(80_000),
          role = CollaboratorRole.fromRaw(wObj.optString("role", CollaboratorRole.EDITOR.name)).name,
          adminTier = AdminTier.fromRaw(wObj.optString("adminTier", AdminTier.NORMAL.name)).name,
          userCode = wObj.optString("userCode", "").trim().take(30),
          temporaryWarehouseKeeper = wObj.optBoolean("temporaryWarehouseKeeper", false),
          irataLevel = wObj.optString("irataLevel", "").trim().take(40),
          irataRenewalDate = wObj.optString("irataRenewalDate", "").trim().take(32),
          gwoCert = wObj.optString("gwoCert", "").trim().take(80),
          gwoRenewalDate = wObj.optString("gwoRenewalDate", "").trim().take(32),
          driverLicense = wObj.optString("driverLicense", "").trim().take(40),
          contractEndDate = sanitizeIsoDateKey(wObj.optString("contractEndDate", "")),
          projectAssignments = parsedAssigns,
          notes = wObj.optString("notes", "").trim().take(200),
        )
      )
    }

    require(parsedProjects.isNotEmpty() || parsedWorkers.isNotEmpty()) {
      "El archivo de respaldo no contiene proyectos ni fichas para recuperar."
    }

    BackupBundle(
      format = format.ifBlank { FORMAT_ID },
      version = root.optInt("version", CURRENT_VERSION),
      exportedAtMillis = root.optLong("exportedAtMillis", 0L),
      exportedByEmail = root.optString("exportedByEmail", "").trim().lowercase(Locale.ROOT),
      projects = parsedProjects,
      workerProfiles = parsedWorkers,
    )
  }

  fun projectEntryToSnapshotProjectMap(
    entry: ProjectBackupEntry,
    workerProfilesSummary: List<WorkerProfile> = emptyList(),
  ): Map<String, Any> {
    val summary = computeProjectSummary(entry.tasks, ProjectType.fromRaw(entry.projectType))
    return buildMap {
      put("name", entry.name.trim().ifBlank { "Proyecto" }.take(80))
      put("code", entry.code.trim().take(30))
      put("siteName", entry.siteName.trim().take(80))
      put("projectType", ProjectType.fromRaw(entry.projectType).name)
      put("displaced", entry.displaced)
      if (entry.startDate.isNotBlank()) put("startDate", sanitizeIsoDateKey(entry.startDate))
      if (entry.endDate.isNotBlank()) put("endDate", sanitizeIsoDateKey(entry.endDate))
      put("totalTasks", summary.totalTasks)
      put("completedTasks", summary.completedTasks)
      put("partialTasks", summary.partialTasks)
      put("totalSteps", summary.totalSteps)
      put("completedSteps", summary.completedSteps)
      put("progressPercent", summary.progressPercent)
      put("reportManagerName", entry.reportManagerName.trim().take(80))
      put("reportRecipientEmail", entry.reportRecipientEmail.trim().take(300))
      put("reportCcEmails", entry.reportCcEmails.trim().take(500))
      entry.overtimePolicy?.let { put("overtimePolicy", it.toMap()) }
      if (entry.crewRoster.isNotEmpty()) {
        put("crewRoster", entry.crewRoster.take(60).map { it.toMap() })
      }
      if (entry.attendance.isNotEmpty()) {
        put(
          "attendanceData",
          entry.attendance.take(400).map { rec ->
            buildMap<String, Any> {
              put("recordId", rec.id)
              put("userId", rec.userId.take(128))
              put("userEmail", rec.normalizedEmail.ifBlank { rec.userId }.take(120))
              put("userName", rec.userName.trim().take(100))
              if (rec.normalizedUserCode.isNotBlank()) put("userCode", rec.normalizedUserCode)
              put("markedByEmail", rec.markedByEmail.trim().lowercase(Locale.ROOT).take(120))
              put("markedByName", rec.markedByName.trim().take(100))
              put("markedAtMillis", rec.markedAtMillis.coerceAtLeast(0L))
              put("projectName", rec.projectName.trim().take(80))
              put("projectCode", rec.projectCode.trim().take(30))
              put("workType", rec.resolvedWorkType.name)
              put("modality", rec.resolvedModality.name)
              put("dateKey", rec.dateKey)
              put("displayDate", sanitizeDisplayDate(rec.displayDate, rec.dateKey))
              put("monthKey", sanitizeMonthKey(rec.monthKey, rec.dateKey))
              put("entryTime", sanitizeTimeOrEmpty(rec.entryTime))
              put("lunchTime", sanitizeTimeOrEmpty(rec.lunchTime))
              put("exitTime", sanitizeTimeOrEmpty(rec.exitTime))
              rec.entryLat?.let { put("entryLat", it) }
              rec.entryLon?.let { put("entryLon", it) }
              rec.exitLat?.let { put("exitLat", it) }
              rec.exitLon?.let { put("exitLon", it) }
              put("holiday", rec.holiday)
              put("manualTime", rec.manualTime)
              if (rec.telegramEntryMessageId > 0L) put("telegramEntryMessageId", rec.telegramEntryMessageId)
              if (rec.telegramExitMessageId > 0L) put("telegramExitMessageId", rec.telegramExitMessageId)
              put("note", rec.note.trim().take(150))
            }
          }
        )
      }
      if (entry.crews.isNotEmpty()) {
        put(
          "crewsData",
          entry.crews.take(50).map { crew ->
            mapOf(
              "crewId" to crew.id,
              "name" to crew.name.trim().take(60),
              "members" to crew.members.take(30).map { it.toMap() },
            )
          }
        )
      }
      if (workerProfilesSummary.isNotEmpty()) {
        put(
          "workerProfilesData",
          workerProfilesSummary.take(80).map { wp ->
            mapOf(
              "email" to wp.normalizedEmail.take(120),
              "displayName" to wp.bestDisplayName().take(100),
              // Keep cloud snapshots compact (<1MB Firestore limit) by omitting huge inline base64 strings
              "photoUrl" to if (wp.photoUrl.length <= 500) wp.photoUrl.trim() else "",
              "role" to wp.resolvedRole.name,
              "adminTier" to wp.resolvedAdminTier.name,
              "userCode" to wp.userCode.trim().take(30),
              "temporaryWarehouseKeeper" to wp.temporaryWarehouseKeeper,
              "irataLevel" to wp.irataLevel.trim().take(40),
              "irataRenewalDate" to wp.irataRenewalDate.trim().take(32),
              "gwoCert" to wp.gwoCert.trim().take(80),
              "gwoRenewalDate" to wp.gwoRenewalDate.trim().take(32),
              "driverLicense" to wp.driverLicense.trim().take(40),
              "contractEndDate" to sanitizeIsoDateKey(wp.contractEndDate),
              "projectAssignments" to wp.projectAssignments.take(40).map { it.toMap() },
              "notes" to wp.notes.trim().take(200),
            )
          }
        )
      }
    }
  }

  fun snapshotDocToProjectEntry(
    origProjId: String,
    pData: Map<String, Any?>,
    tList: List<Map<String, Any?>>,
  ): Pair<ProjectBackupEntry, List<WorkerProfile>> {
    val name = (pData["name"] as? String)?.trim()?.ifBlank { "Proyecto restaurado" } ?: "Proyecto restaurado"
    @Suppress("UNCHECKED_CAST")
    val policy = (pData["overtimePolicy"] as? Map<String, Any?>)?.let { policyFromMap(it) }
    @Suppress("UNCHECKED_CAST")
    val rosterRaw = pData["crewRoster"] as? List<Map<String, Any?>> ?: emptyList()
    val roster = rosterRaw.mapNotNull { m ->
      val em = (m["email"] as? String)?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
      CrewMember(
        email = em.take(120),
        displayName = ((m["displayName"] as? String) ?: em.substringBefore("@")).trim().take(100),
        userCode = ((m["userCode"] as? String) ?: "").trim().uppercase(Locale.ROOT).take(30),
      )
    }

    val tasks = tList.mapIndexedNotNull { idx, tMap ->
      val tid = (tMap["taskId"] as? String)?.takeIf { it.isNotBlank() } ?: "task_$idx"
      @Suppress("UNCHECKED_CAST")
      val stagesRaw = (tMap["stages"] as? List<Map<String, Any?>>).orEmpty()
      val stages = stagesRaw.mapNotNull { st ->
        val sid = (st["stageId"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val sName = (st["name"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        val completed = st["completed"] as? Boolean ?: false
        @Suppress("UNCHECKED_CAST")
        val rawWd = (st["workDays"] as? List<Map<String, Any?>>).orEmpty()
        val parsedWd = rawWd.mapNotNull { w ->
          val wdDate = ((w["date"] as? String) ?: "").trim().take(32)
          if (wdDate.isBlank()) null
          else com.example.model.TaskStageWorkDay(
            date = wdDate,
            note = ((w["note"] as? String) ?: "").trim().take(200),
            calibratedPercent = com.example.model.normalizeOptionalPercent((w["calibratedPercent"] as? Number)?.toDouble()),
          )
        }
        TaskStage(
          stageId = sid.take(64),
          name = sName.take(80),
          completed = completed,
          completedDate = if (completed) ((st["completedDate"] as? String) ?: "").trim().take(32) else "",
          plannedDate = ((st["plannedDate"] as? String) ?: "").trim().take(32),
          workDays = com.example.model.normalizeStageWorkDays(parsedWd),
          calibratedPercent = com.example.model.normalizeOptionalPercent((st["calibratedPercent"] as? Number)?.toDouble()),
        )
      }
      @Suppress("UNCHECKED_CAST")
      val rawPre = (tMap["preRepairWorkDays"] as? List<Map<String, Any?>>).orEmpty()
      val parsedPre = rawPre.mapNotNull { w ->
        val wdDate = ((w["date"] as? String) ?: "").trim().take(32)
        if (wdDate.isBlank()) null
        else com.example.model.TaskStageWorkDay(
          date = wdDate,
          note = ((w["note"] as? String) ?: "").trim().take(200),
          calibratedPercent = com.example.model.normalizeOptionalPercent((w["calibratedPercent"] as? Number)?.toDouble()),
        )
      }
      ProjectTask(
        id = tid,
        title = ((tMap["title"] as? String) ?: "WTG").trim().ifBlank { "WTG" }.take(100),
        subtitle = ((tMap["subtitle"] as? String) ?: "").trim().take(100),
        sortOrder = ((tMap["sortOrder"] as? Number)?.toLong() ?: idx.toLong()).coerceIn(0L, 1_000_000L),
        progressPercent = ((tMap["progressPercent"] as? Number)?.toLong() ?: 0L).coerceIn(0L, 100L),
        stages = stages.take(30),
        firstPartDate = ((tMap["firstPartDate"] as? String) ?: "").trim().take(32),
        secondPartDate = ((tMap["secondPartDate"] as? String) ?: "").trim().take(32),
        hoistResult = sanitizeHoistResult(tMap["hoistResult"] as? String),
        observation = ((tMap["observation"] as? String) ?: "").trim().take(150),
        preRepairWorkDays = com.example.model.normalizeStageWorkDays(parsedPre),
        calibratedProgressPercent = com.example.model.normalizeOptionalPercent((tMap["calibratedProgressPercent"] as? Number)?.toDouble()),
      )
    }

    @Suppress("UNCHECKED_CAST")
    val attRaw = pData["attendanceData"] as? List<Map<String, Any?>> ?: emptyList()
    val attendance = attRaw.mapNotNull { a ->
      val dateKey = (a["dateKey"] as? String)?.trim() ?: return@mapNotNull null
      if (!DATE_KEY_REGEX.matches(dateKey)) return@mapNotNull null
      val email = (a["userEmail"] as? String)?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
      val wt = AttendanceWorkType.fromRaw((a["workType"] as? String).orEmpty())
      val mod = if (wt == AttendanceWorkType.PROYECTO) {
        AttendanceModality.fromRaw((a["modality"] as? String).orEmpty())
      } else {
        AttendanceModality.NORMAL
      }
      AttendanceRecord(
        id = (a["recordId"] as? String)?.trim().orEmpty(),
        userId = (a["userId"] as? String)?.trim().orEmpty().take(128),
        userEmail = email.take(120),
        userName = ((a["userName"] as? String) ?: "").trim().take(100),
        userCode = ((a["userCode"] as? String) ?: "").trim().uppercase(Locale.ROOT).take(30),
        markedByEmail = ((a["markedByEmail"] as? String) ?: "").trim().lowercase(Locale.ROOT).take(120),
        markedByName = ((a["markedByName"] as? String) ?: "").trim().take(100),
        markedAtMillis = (a["markedAtMillis"] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L,
        projectName = ((a["projectName"] as? String) ?: name).trim().ifBlank { name }.take(80),
        projectCode = ((a["projectCode"] as? String) ?: "").trim().take(30),
        workType = wt.name,
        modality = mod.name,
        dateKey = dateKey,
        displayDate = sanitizeDisplayDate(a["displayDate"] as? String, dateKey),
        monthKey = sanitizeMonthKey(a["monthKey"] as? String, dateKey),
        entryTime = sanitizeTimeOrEmpty(a["entryTime"] as? String),
        lunchTime = sanitizeTimeOrEmpty(a["lunchTime"] as? String),
        exitTime = sanitizeTimeOrEmpty(a["exitTime"] as? String),
        entryLat = (a["entryLat"] as? Number)?.toDouble(),
        entryLon = (a["entryLon"] as? Number)?.toDouble(),
        exitLat = (a["exitLat"] as? Number)?.toDouble(),
        exitLon = (a["exitLon"] as? Number)?.toDouble(),
        holiday = a["holiday"] as? Boolean ?: false,
        manualTime = a["manualTime"] as? Boolean ?: false,
        telegramEntryMessageId = (a["telegramEntryMessageId"] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L,
        telegramExitMessageId = (a["telegramExitMessageId"] as? Number)?.toLong()?.coerceAtLeast(0L) ?: 0L,
        note = ((a["note"] as? String) ?: "").trim().take(150),
      )
    }

    @Suppress("UNCHECKED_CAST")
    val crewsRaw = pData["crewsData"] as? List<Map<String, Any?>> ?: emptyList()
    val crews = crewsRaw.mapNotNull { c ->
      val cname = (c["name"] as? String)?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
      @Suppress("UNCHECKED_CAST")
      val memRaw = c["members"] as? List<Map<String, Any?>> ?: emptyList()
      val members = memRaw.mapNotNull { m ->
        val em = (m["email"] as? String)?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
        CrewMember(
          email = em.take(120),
          displayName = ((m["displayName"] as? String) ?: em.substringBefore("@")).trim().take(100),
          userCode = ((m["userCode"] as? String) ?: "").trim().uppercase(Locale.ROOT).take(30),
        )
      }
      if (members.isEmpty()) return@mapNotNull null
      AttendanceCrew(
        id = (c["crewId"] as? String)?.trim().orEmpty(),
        name = cname.take(60),
        members = members.take(30),
      )
    }

    @Suppress("UNCHECKED_CAST")
    val wpRaw = pData["workerProfilesData"] as? List<Map<String, Any?>> ?: emptyList()
    val workers = wpRaw.mapNotNull { w ->
      val em = (w["email"] as? String)?.trim()?.lowercase(Locale.ROOT) ?: return@mapNotNull null
      if (!EMAIL_REGEX.matches(em)) return@mapNotNull null
      val dn = ((w["displayName"] as? String) ?: "").trim().ifBlank { em.substringBefore("@") }.take(100)
      @Suppress("UNCHECKED_CAST")
      val assignRaw = w["projectAssignments"] as? List<Map<String, Any?>> ?: emptyList()
      val assigns = assignRaw.mapNotNull { aMap ->
        val pid = (aMap["projectId"] as? String)?.trim()?.take(128).orEmpty()
        if (pid.isBlank()) return@mapNotNull null
        WorkerProjectAssignment(
          projectId = pid,
          startDate = sanitizeIsoDateKey((aMap["startDate"] as? String).orEmpty()),
          endDate = sanitizeIsoDateKey((aMap["endDate"] as? String).orEmpty()),
        )
      }
      WorkerProfile(
        email = em.take(120),
        displayName = dn,
        photoUrl = ((w["photoUrl"] as? String) ?: "").trim().take(80_000),
        role = CollaboratorRole.fromRaw((w["role"] as? String).orEmpty()).name,
        adminTier = AdminTier.fromRaw((w["adminTier"] as? String).orEmpty()).name,
        userCode = ((w["userCode"] as? String) ?: "").trim().take(30),
        temporaryWarehouseKeeper = w["temporaryWarehouseKeeper"] as? Boolean ?: false,
        irataLevel = ((w["irataLevel"] as? String) ?: "").trim().take(40),
        irataRenewalDate = ((w["irataRenewalDate"] as? String) ?: "").trim().take(32),
        gwoCert = ((w["gwoCert"] as? String) ?: "").trim().take(80),
        gwoRenewalDate = ((w["gwoRenewalDate"] as? String) ?: "").trim().take(32),
        driverLicense = ((w["driverLicense"] as? String) ?: "").trim().take(40),
        contractEndDate = sanitizeIsoDateKey((w["contractEndDate"] as? String).orEmpty()),
        projectAssignments = assigns.take(40),
        notes = ((w["notes"] as? String) ?: "").trim().take(200),
      )
    }

    return ProjectBackupEntry(
      originalProjectId = origProjId,
      name = name.take(80),
      code = ((pData["code"] as? String) ?: "").trim().take(30),
      siteName = ((pData["siteName"] as? String) ?: "").trim().take(80),
      projectType = ProjectType.fromRaw((pData["projectType"] as? String).orEmpty()).name,
      displaced = pData["displaced"] as? Boolean ?: false,
      startDate = sanitizeIsoDateKey((pData["startDate"] as? String).orEmpty()),
      endDate = sanitizeIsoDateKey((pData["endDate"] as? String).orEmpty()),
      overtimePolicy = policy,
      reportManagerName = ((pData["reportManagerName"] as? String) ?: "").trim().take(80),
      reportRecipientEmail = ((pData["reportRecipientEmail"] as? String) ?: "").trim().take(300),
      reportCcEmails = ((pData["reportCcEmails"] as? String) ?: "").trim().take(500),
      crewRoster = roster,
      tasks = tasks,
      attendance = attendance,
      crews = crews,
    ) to workers
  }

  fun policyFromMap(m: Map<String, Any?>): OvertimePolicy {
    val useDaily = m["useDailySchedule"] as? Boolean ?: true
    return OvertimePolicy(
      useDailySchedule = useDaily,
      weeklyStandardHours = (m["weeklyStandardHours"] as? Number)?.toInt()?.coerceIn(1, 80) ?: 42,
      monMinutes = (m["monMinutes"] as? Number)?.toInt()?.coerceIn(0, 1440) ?: 540,
      tueMinutes = (m["tueMinutes"] as? Number)?.toInt()?.coerceIn(0, 1440) ?: 540,
      wedMinutes = (m["wedMinutes"] as? Number)?.toInt()?.coerceIn(0, 1440) ?: 540,
      thuMinutes = (m["thuMinutes"] as? Number)?.toInt()?.coerceIn(0, 1440) ?: 540,
      friMinutes = (m["friMinutes"] as? Number)?.toInt()?.coerceIn(0, 1440) ?: 300,
      satMinutes = (m["satMinutes"] as? Number)?.toInt()?.coerceIn(0, 1440) ?: 0,
      sunMinutes = (m["sunMinutes"] as? Number)?.toInt()?.coerceIn(0, 1440) ?: 0,
      monWindow = ((m["monWindow"] as? String) ?: if (useDaily) "08:00-18:00" else "").take(15),
      tueWindow = ((m["tueWindow"] as? String) ?: if (useDaily) "08:00-18:00" else "").take(15),
      wedWindow = ((m["wedWindow"] as? String) ?: if (useDaily) "08:00-18:00" else "").take(15),
      thuWindow = ((m["thuWindow"] as? String) ?: if (useDaily) "08:00-18:00" else "").take(15),
      friWindow = ((m["friWindow"] as? String) ?: if (useDaily) "08:00-13:00" else "").take(15),
      satWindow = (m["satWindow"] as? String).orEmpty().take(15),
      sunWindow = (m["sunWindow"] as? String).orEmpty().take(15),
      saturday50 = m["saturday50"] as? Boolean ?: true,
      sunday50 = m["sunday50"] as? Boolean ?: true,
      saturday100 = m["saturday100"] as? Boolean ?: false,
      sunday100 = m["sunday100"] as? Boolean ?: false,
      holiday100 = m["holiday100"] as? Boolean ?: true,
    )
  }

  private fun parseCrewMembers(arr: JSONArray?): List<CrewMember> {
    if (arr == null) return emptyList()
    val list = mutableListOf<CrewMember>()
    for (i in 0 until arr.length()) {
      val obj = arr.optJSONObject(i) ?: continue
      val em = obj.optString("email", "").trim().lowercase(Locale.ROOT)
      val dn = obj.optString("displayName", "").trim()
      val key = em.ifBlank { dn.lowercase(Locale.ROOT) }
      if (key.isBlank()) continue
      list.add(
        CrewMember(
          email = key.take(120),
          displayName = dn.ifBlank { key.substringBefore("@") }.take(100),
          userCode = obj.optString("userCode", "").trim().uppercase(Locale.ROOT).take(30),
        )
      )
    }
    return list
  }

  private fun mapToJsonObject(map: Map<String, Any>): JSONObject {
    val obj = JSONObject()
    map.forEach { (k, v) -> obj.put(k, v) }
    return obj
  }

  private fun jsonObjectToMap(obj: JSONObject): Map<String, Any?> {
    val map = LinkedHashMap<String, Any?>()
    val keys = obj.keys()
    while (keys.hasNext()) {
      val key = keys.next()
      val value = obj.opt(key)
      map[key] = if (value == JSONObject.NULL) null else value
    }
    return map
  }
}
