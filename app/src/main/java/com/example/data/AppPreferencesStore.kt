package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.ActivityCodeOverride
import com.example.model.AttendanceMarkingSettings
import com.example.model.AttendanceReminderConfig
import com.example.model.CustomAttendanceActivity
import com.example.model.ExpenseReceiptPhoto
import com.example.model.HoistReportDefaults
import com.example.model.OvertimePolicy
import com.example.model.UserAttendanceMarkingSetting
import com.example.model.WorkspaceCodeCatalog
import com.example.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale

private val Context.appPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
  name = "avance_wtg_prefs"
)

data class PendingTelegramMessage(
  val id: String,
  val htmlText: String,
  val createdAtMillis: Long,
  val opType: String = OP_SEND,
  val targetMessageId: Long = 0L,
  val projectId: String = "",
  val recordIds: List<String> = emptyList(),
  val isEntry: Boolean = true,
) {
  companion object {
    const val OP_SEND = "SEND"
    const val OP_EDIT = "EDIT"
    const val OP_DELETE = "DELETE"
  }
}

data class PendingApprovalAction(
  val requestId: String,
  val projectId: String,
  val projectName: String = "",
  val action: String, // "APPROVED" | "REJECTED"
  val reason: String = "",
  val queuedAtMillis: Long,
  val actorEmail: String = "",
  val actorName: String = "",
) {
  companion object {
    const val ACTION_APPROVE = "APPROVED"
    const val ACTION_REJECT = "REJECTED"
  }
}

class AppPreferencesStore(context: Context) {
  private val dataStore = context.applicationContext.appPreferencesDataStore

  val themeMode: Flow<ThemeMode> = dataStore.data.map { prefs ->
    ThemeMode.fromRaw(prefs[KEY_THEME_MODE])
  }

  val lastAutoBackupMillis: Flow<Long> = dataStore.data.map { prefs ->
    prefs[KEY_LAST_AUTO_BACKUP_MS] ?: 0L
  }

  val hideCertifiedProjectIds: Flow<Set<String>> = dataStore.data.map { prefs ->
    prefs[KEY_HIDE_CERTIFIED_PROJECTS] ?: emptySet()
  }

  val hoistSortNewestProjectIds: Flow<Set<String>> = dataStore.data.map { prefs ->
    prefs[KEY_HOIST_SORT_NEWEST_PROJECTS] ?: emptySet()
  }

  val collapsedTaskIds: Flow<Set<String>> = dataStore.data.map { prefs ->
    prefs[KEY_COLLAPSED_TASK_IDS] ?: emptySet()
  }

  val collapsedAttendanceSections: Flow<Set<String>> = dataStore.data.map { prefs ->
    prefs[KEY_COLLAPSED_ATTENDANCE_SECTIONS] ?: emptySet()
  }

  val lastAttendanceProjectId: Flow<String?> = dataStore.data.map { prefs ->
    prefs[KEY_LAST_ATTENDANCE_PROJECT_ID]
  }

  val lastAttendanceViewMode: Flow<String?> = dataStore.data.map { prefs ->
    prefs[KEY_LAST_ATTENDANCE_VIEW_MODE]
  }

  val lastOverviewTypeFilter: Flow<String?> = dataStore.data.map { prefs ->
    prefs[KEY_LAST_OVERVIEW_TYPE_FILTER]
  }

  val overtimePolicy: Flow<OvertimePolicy> = dataStore.data.map { prefs ->
    val hasSavedMode = prefs.contains(KEY_USE_DAILY_SCHEDULE)
    if (!hasSavedMode) {
      OvertimePolicy.defaultSchedulePolicy()
    } else {
      OvertimePolicy(
        useDailySchedule = prefs[KEY_USE_DAILY_SCHEDULE] ?: true,
        weeklyStandardHours = (prefs[KEY_WEEKLY_STANDARD_HOURS] ?: 42).coerceIn(20, 60),
        monMinutes = (prefs[KEY_MON_MINUTES] ?: 540).coerceIn(0, 14 * 60),
        tueMinutes = (prefs[KEY_TUE_MINUTES] ?: 540).coerceIn(0, 14 * 60),
        wedMinutes = (prefs[KEY_WED_MINUTES] ?: 540).coerceIn(0, 14 * 60),
        thuMinutes = (prefs[KEY_THU_MINUTES] ?: 540).coerceIn(0, 14 * 60),
        friMinutes = (prefs[KEY_FRI_MINUTES] ?: 300).coerceIn(0, 14 * 60),
        satMinutes = (prefs[KEY_SAT_MINUTES] ?: 0).coerceIn(0, 14 * 60),
        sunMinutes = (prefs[KEY_SUN_MINUTES] ?: 0).coerceIn(0, 14 * 60),
        monWindow = prefs[KEY_MON_WINDOW] ?: "08:00-18:00",
        tueWindow = prefs[KEY_TUE_WINDOW] ?: "08:00-18:00",
        wedWindow = prefs[KEY_WED_WINDOW] ?: "08:00-18:00",
        thuWindow = prefs[KEY_THU_WINDOW] ?: "08:00-18:00",
        friWindow = prefs[KEY_FRI_WINDOW] ?: "08:00-13:00",
        satWindow = prefs[KEY_SAT_WINDOW].orEmpty(),
        sunWindow = prefs[KEY_SUN_WINDOW].orEmpty(),
        saturday50 = prefs[KEY_SATURDAY_50] ?: true,
        sunday50 = prefs[KEY_SUNDAY_50] ?: true,
        saturday100 = prefs[KEY_SATURDAY_100] ?: false,
        sunday100 = prefs[KEY_SUNDAY_100] ?: false,
        holiday100 = prefs[KEY_HOLIDAY_100] ?: true,
      )
    }
  }

  val overtimePolicyByProject: Flow<Map<String, OvertimePolicy>> = dataStore.data.map { prefs ->
    parseProjectPoliciesJson(prefs[KEY_PROJECT_OVERTIME_POLICIES_JSON])
  }

  val acknowledgedApprovalKeys: Flow<Set<String>> = dataStore.data.map { prefs ->
    prefs[KEY_ACK_APPROVAL_KEYS] ?: emptySet()
  }

  val notifiedApprovalKeys: Flow<Set<String>> = dataStore.data.map { prefs ->
    prefs[KEY_NOTIFIED_APPROVAL_KEYS] ?: emptySet()
  }

  val hoistReportDefaultsByProject: Flow<Map<String, HoistReportDefaults>> = dataStore.data.map { prefs ->
    parseHoistReportDefaultsJson(prefs[KEY_HOIST_REPORT_DEFAULTS_JSON])
  }

  val savedReportProcedures: Flow<List<String>> = dataStore.data.map { prefs ->
    parseProceduresJson(prefs[KEY_REPORT_PROCEDURES_JSON])
  }

  val workspaceCodeCatalog: Flow<WorkspaceCodeCatalog> = dataStore.data.map { prefs ->
    parseWorkspaceCodeCatalogJson(prefs[KEY_WORKSPACE_CODES_JSON])
  }

  val attendanceMarkingSettings: Flow<AttendanceMarkingSettings> = dataStore.data.map { prefs ->
    AttendanceMarkingSettings(
      showViaje = prefs[KEY_ATT_SHOW_VIAJE] ?: true,
      showCongreso = prefs[KEY_ATT_SHOW_CONGRESO] ?: true,
      showCurso = prefs[KEY_ATT_SHOW_CURSO] ?: true,
      showOficina = prefs[KEY_ATT_SHOW_OFICINA] ?: true,
      userSettings = parseAttendanceUserSettingsJson(prefs[KEY_ATT_USER_SETTINGS_JSON]),
    )
  }

  val lastTelegramDailyDateKey: Flow<String> = dataStore.data.map { prefs ->
    prefs[KEY_LAST_TELEGRAM_DAILY_DATE_KEY].orEmpty()
  }

  val pendingTelegramQueue: Flow<List<PendingTelegramMessage>> = dataStore.data.map { prefs ->
    parsePendingTelegramQueueJson(prefs[KEY_PENDING_TELEGRAM_QUEUE_JSON])
  }

  val pendingApprovalQueue: Flow<List<PendingApprovalAction>> = dataStore.data.map { prefs ->
    parsePendingApprovalQueueJson(prefs[KEY_PENDING_APPROVAL_QUEUE_JSON])
  }

  val attendanceReminderConfig: Flow<AttendanceReminderConfig> = dataStore.data.map { prefs ->
    AttendanceReminderConfig(
      enabled = prefs[KEY_REMINDER_ENABLED] ?: true,
      entryBeforeMinutes = prefs[KEY_REMINDER_ENTRY_BEFORE_MIN] ?: 10,
      entryAfterMinutes = prefs[KEY_REMINDER_ENTRY_AFTER_MIN] ?: 5,
      entryAfterRepeatMinutes = prefs[KEY_REMINDER_ENTRY_AFTER_REPEAT_MIN] ?: 0,
      exitBeforeMinutes = prefs[KEY_REMINDER_EXIT_BEFORE_MIN] ?: 10,
      exitAfterRepeatMinutes = prefs[KEY_REMINDER_EXIT_AFTER_REPEAT_MIN] ?: 20,
      mutedProjectIds = prefs[KEY_REMINDER_MUTED_PROJECT_IDS] ?: emptySet(),
    ).normalized()
  }

  val dismissedAppReleaseKey: Flow<String> = dataStore.data.map { prefs ->
    prefs[KEY_DISMISSED_APP_RELEASE_KEY].orEmpty()
  }

  val completedAppReleaseKey: Flow<String> = dataStore.data.map { prefs ->
    prefs[KEY_COMPLETED_APP_RELEASE_KEY].orEmpty()
  }

  val pendingUpdateInstallReleaseKey: Flow<String> = dataStore.data.map { prefs ->
    prefs[KEY_PENDING_UPDATE_RELEASE_KEY].orEmpty()
  }

  val pendingUpdateInstallPrevUpdateTime: Flow<Long> = dataStore.data.map { prefs ->
    prefs[KEY_PENDING_UPDATE_PREV_LAST_UPDATE_MS] ?: 0L
  }

  suspend fun setDismissedAppReleaseKey(key: String) {
    dataStore.edit { prefs ->
      prefs[KEY_DISMISSED_APP_RELEASE_KEY] = key.trim().take(600)
    }
  }

  suspend fun setCompletedAppReleaseKey(key: String) {
    dataStore.edit { prefs ->
      prefs[KEY_COMPLETED_APP_RELEASE_KEY] = key.trim().take(600)
      prefs.remove(KEY_PENDING_UPDATE_RELEASE_KEY)
      prefs.remove(KEY_PENDING_UPDATE_PREV_LAST_UPDATE_MS)
    }
  }

  suspend fun setPendingUpdateInstall(releaseKey: String, prevPackageLastUpdateTimeMillis: Long) {
    dataStore.edit { prefs ->
      prefs[KEY_PENDING_UPDATE_RELEASE_KEY] = releaseKey.trim().take(600)
      prefs[KEY_PENDING_UPDATE_PREV_LAST_UPDATE_MS] = prevPackageLastUpdateTimeMillis.coerceAtLeast(0L)
    }
  }

  suspend fun clearPendingUpdateInstall() {
    dataStore.edit { prefs ->
      prefs.remove(KEY_PENDING_UPDATE_RELEASE_KEY)
      prefs.remove(KEY_PENDING_UPDATE_PREV_LAST_UPDATE_MS)
    }
  }

  suspend fun saveAttendanceReminderConfig(config: AttendanceReminderConfig) {
    val clean = config.normalized()
    dataStore.edit { prefs ->
      prefs[KEY_REMINDER_ENABLED] = clean.enabled
      prefs[KEY_REMINDER_ENTRY_BEFORE_MIN] = clean.entryBeforeMinutes
      prefs[KEY_REMINDER_ENTRY_AFTER_MIN] = clean.entryAfterMinutes
      prefs[KEY_REMINDER_ENTRY_AFTER_REPEAT_MIN] = clean.entryAfterRepeatMinutes
      prefs[KEY_REMINDER_EXIT_BEFORE_MIN] = clean.exitBeforeMinutes
      prefs[KEY_REMINDER_EXIT_AFTER_REPEAT_MIN] = clean.exitAfterRepeatMinutes
      prefs[KEY_REMINDER_MUTED_PROJECT_IDS] = clean.mutedProjectIds
    }
  }

  suspend fun setThemeMode(mode: ThemeMode) {
    dataStore.edit { prefs ->
      prefs[KEY_THEME_MODE] = mode.name
    }
  }

  suspend fun setLastAutoBackupMillis(millis: Long) {
    dataStore.edit { prefs ->
      prefs[KEY_LAST_AUTO_BACKUP_MS] = millis
    }
  }

  suspend fun toggleHideCertifiedForProject(projectId: String) {
    dataStore.edit { prefs ->
      val current = prefs[KEY_HIDE_CERTIFIED_PROJECTS] ?: emptySet()
      prefs[KEY_HIDE_CERTIFIED_PROJECTS] =
        if (projectId in current) current - projectId else current + projectId
    }
  }

  suspend fun toggleHoistSortNewestForProject(projectId: String) {
    dataStore.edit { prefs ->
      val current = prefs[KEY_HOIST_SORT_NEWEST_PROJECTS] ?: emptySet()
      prefs[KEY_HOIST_SORT_NEWEST_PROJECTS] =
        if (projectId in current) current - projectId else current + projectId
    }
  }

  suspend fun toggleTaskCollapsed(taskId: String) {
    dataStore.edit { prefs ->
      val current = prefs[KEY_COLLAPSED_TASK_IDS] ?: emptySet()
      prefs[KEY_COLLAPSED_TASK_IDS] =
        if (taskId in current) current - taskId else current + taskId
    }
  }

  suspend fun toggleAttendanceSectionCollapsed(sectionKey: String) {
    dataStore.edit { prefs ->
      val current = prefs[KEY_COLLAPSED_ATTENDANCE_SECTIONS] ?: emptySet()
      prefs[KEY_COLLAPSED_ATTENDANCE_SECTIONS] =
        if (sectionKey in current) current - sectionKey else current + sectionKey
    }
  }

  suspend fun setLastAttendanceProjectId(projectId: String) {
    dataStore.edit { prefs ->
      prefs[KEY_LAST_ATTENDANCE_PROJECT_ID] = projectId
    }
  }

  suspend fun setLastAttendanceViewMode(modeName: String) {
    dataStore.edit { prefs ->
      prefs[KEY_LAST_ATTENDANCE_VIEW_MODE] = modeName
    }
  }

  suspend fun setLastOverviewTypeFilter(typeName: String?) {
    dataStore.edit { prefs ->
      if (typeName == null) {
        prefs.remove(KEY_LAST_OVERVIEW_TYPE_FILTER)
      } else {
        prefs[KEY_LAST_OVERVIEW_TYPE_FILTER] = typeName
      }
    }
  }

  suspend fun saveOvertimePolicy(policy: OvertimePolicy) {
    dataStore.edit { prefs ->
      prefs[KEY_USE_DAILY_SCHEDULE] = policy.useDailySchedule
      prefs[KEY_WEEKLY_STANDARD_HOURS] = policy.weeklyStandardHours.coerceIn(20, 60)
      prefs[KEY_MON_MINUTES] = policy.monMinutes.coerceIn(0, 14 * 60)
      prefs[KEY_TUE_MINUTES] = policy.tueMinutes.coerceIn(0, 14 * 60)
      prefs[KEY_WED_MINUTES] = policy.wedMinutes.coerceIn(0, 14 * 60)
      prefs[KEY_THU_MINUTES] = policy.thuMinutes.coerceIn(0, 14 * 60)
      prefs[KEY_FRI_MINUTES] = policy.friMinutes.coerceIn(0, 14 * 60)
      prefs[KEY_SAT_MINUTES] = policy.satMinutes.coerceIn(0, 14 * 60)
      prefs[KEY_SUN_MINUTES] = policy.sunMinutes.coerceIn(0, 14 * 60)
      prefs[KEY_MON_WINDOW] = policy.monWindow.take(15)
      prefs[KEY_TUE_WINDOW] = policy.tueWindow.take(15)
      prefs[KEY_WED_WINDOW] = policy.wedWindow.take(15)
      prefs[KEY_THU_WINDOW] = policy.thuWindow.take(15)
      prefs[KEY_FRI_WINDOW] = policy.friWindow.take(15)
      prefs[KEY_SAT_WINDOW] = policy.satWindow.take(15)
      prefs[KEY_SUN_WINDOW] = policy.sunWindow.take(15)
      prefs[KEY_SATURDAY_50] = policy.saturday50
      prefs[KEY_SUNDAY_50] = policy.sunday50
      prefs[KEY_SATURDAY_100] = policy.saturday100
      prefs[KEY_SUNDAY_100] = policy.sunday100
      prefs[KEY_HOLIDAY_100] = policy.holiday100
    }
  }

  suspend fun saveOvertimePolicyForProject(projectId: String, policy: OvertimePolicy) {
    if (projectId.isBlank()) return
    dataStore.edit { prefs ->
      val current = parseProjectPoliciesJson(prefs[KEY_PROJECT_OVERTIME_POLICIES_JSON]).toMutableMap()
      current[projectId] = policy
      prefs[KEY_PROJECT_OVERTIME_POLICIES_JSON] = encodeProjectPoliciesJson(current)
    }
  }

  suspend fun acknowledgeApprovalKeys(keys: Set<String>) {
    val clean = keys.filter { it.isNotBlank() }
    if (clean.isEmpty()) return
    dataStore.edit { prefs ->
      val current = (prefs[KEY_ACK_APPROVAL_KEYS] ?: emptySet()).toMutableList()
      clean.forEach { k ->
        if (k !in current) current.add(k)
      }
      prefs[KEY_ACK_APPROVAL_KEYS] = current.takeLast(250).toSet()
    }
  }

  suspend fun markApprovalKeysNotified(keys: Set<String>) {
    val clean = keys.filter { it.isNotBlank() }
    if (clean.isEmpty()) return
    dataStore.edit { prefs ->
      val current = (prefs[KEY_NOTIFIED_APPROVAL_KEYS] ?: emptySet()).toMutableList()
      clean.forEach { k ->
        if (k !in current) current.add(k)
      }
      prefs[KEY_NOTIFIED_APPROVAL_KEYS] = current.takeLast(250).toSet()
    }
  }

  suspend fun saveHoistReportDefaultsForProject(
    projectId: String,
    managerName: String,
    recipientEmail: String = "",
    ccEmails: String = "",
  ) {
    if (projectId.isBlank()) return
    dataStore.edit { prefs ->
      val current = parseHoistReportDefaultsJson(prefs[KEY_HOIST_REPORT_DEFAULTS_JSON]).toMutableMap()
      current[projectId] = HoistReportDefaults(
        managerName = managerName.trim().take(80),
        recipientEmail = recipientEmail.trim().take(300),
        ccEmails = ccEmails.trim().take(500),
      )
      prefs[KEY_HOIST_REPORT_DEFAULTS_JSON] = encodeHoistReportDefaultsJson(current)
    }
  }

  suspend fun addReportProcedure(rawProcedure: String) {
    val clean = rawProcedure.trim().take(160)
    if (clean.isEmpty()) return
    dataStore.edit { prefs ->
      val current = parseProceduresJson(prefs[KEY_REPORT_PROCEDURES_JSON]).toMutableList()
      if (current.none { it.equals(clean, ignoreCase = true) }) {
        current.add(0, clean)
      }
      prefs[KEY_REPORT_PROCEDURES_JSON] = encodeProceduresJson(current.take(60))
    }
  }

  suspend fun removeReportProcedure(procedure: String) {
    dataStore.edit { prefs ->
      val current = parseProceduresJson(prefs[KEY_REPORT_PROCEDURES_JSON])
        .filterNot { it.equals(procedure.trim(), ignoreCase = true) }
      prefs[KEY_REPORT_PROCEDURES_JSON] = encodeProceduresJson(current)
    }
  }

  suspend fun saveWorkspaceCodeCatalog(catalog: WorkspaceCodeCatalog) {
    dataStore.edit { prefs ->
      prefs[KEY_WORKSPACE_CODES_JSON] = encodeWorkspaceCodeCatalogJson(catalog)
    }
  }

  suspend fun saveAttendanceMarkingSettings(settings: AttendanceMarkingSettings) {
    dataStore.edit { prefs ->
      prefs[KEY_ATT_SHOW_VIAJE] = settings.showViaje
      prefs[KEY_ATT_SHOW_CONGRESO] = settings.showCongreso
      prefs[KEY_ATT_SHOW_CURSO] = settings.showCurso
      prefs[KEY_ATT_SHOW_OFICINA] = settings.showOficina
      prefs[KEY_ATT_USER_SETTINGS_JSON] = encodeAttendanceUserSettingsJson(settings.userSettings)
    }
  }

  suspend fun setLastTelegramDailyDateKey(dateKey: String) {
    dataStore.edit { prefs ->
      prefs[KEY_LAST_TELEGRAM_DAILY_DATE_KEY] = dateKey.trim()
    }
  }

  suspend fun enqueuePendingTelegramMessage(
    htmlText: String,
    projectId: String = "",
    recordIds: List<String> = emptyList(),
    isEntry: Boolean = true,
  ) {
    val clean = htmlText.trim().take(4090)
    if (clean.isBlank()) return
    dataStore.edit { prefs ->
      val current = parsePendingTelegramQueueJson(prefs[KEY_PENDING_TELEGRAM_QUEUE_JSON]).toMutableList()
      if (current.any { it.opType == PendingTelegramMessage.OP_SEND && it.htmlText == clean }) return@edit
      current.add(
        PendingTelegramMessage(
          id = "${System.currentTimeMillis()}_${current.size}",
          htmlText = clean,
          createdAtMillis = System.currentTimeMillis(),
          opType = PendingTelegramMessage.OP_SEND,
          targetMessageId = 0L,
          projectId = projectId.trim(),
          recordIds = recordIds.filter { it.isNotBlank() },
          isEntry = isEntry,
        )
      )
      prefs[KEY_PENDING_TELEGRAM_QUEUE_JSON] = encodePendingTelegramQueueJson(current.takeLast(50))
    }
  }

  suspend fun enqueuePendingTelegramEdit(
    targetMessageId: Long,
    htmlText: String,
  ) {
    val clean = htmlText.trim().take(4090)
    if (targetMessageId <= 0L || clean.isBlank()) return
    dataStore.edit { prefs ->
      val current = parsePendingTelegramQueueJson(prefs[KEY_PENDING_TELEGRAM_QUEUE_JSON])
        .filterNot { it.opType == PendingTelegramMessage.OP_EDIT && it.targetMessageId == targetMessageId }
        .toMutableList()
      current.add(
        PendingTelegramMessage(
          id = "edit_${targetMessageId}_${System.currentTimeMillis()}",
          htmlText = clean,
          createdAtMillis = System.currentTimeMillis(),
          opType = PendingTelegramMessage.OP_EDIT,
          targetMessageId = targetMessageId,
        )
      )
      prefs[KEY_PENDING_TELEGRAM_QUEUE_JSON] = encodePendingTelegramQueueJson(current.takeLast(50))
    }
  }

  suspend fun enqueuePendingTelegramDelete(
    targetMessageId: Long,
  ) {
    if (targetMessageId <= 0L) return
    dataStore.edit { prefs ->
      val current = parsePendingTelegramQueueJson(prefs[KEY_PENDING_TELEGRAM_QUEUE_JSON])
        .filterNot {
          (it.opType == PendingTelegramMessage.OP_EDIT || it.opType == PendingTelegramMessage.OP_DELETE) &&
            it.targetMessageId == targetMessageId
        }
        .toMutableList()
      current.add(
        PendingTelegramMessage(
          id = "del_${targetMessageId}_${System.currentTimeMillis()}",
          htmlText = "",
          createdAtMillis = System.currentTimeMillis(),
          opType = PendingTelegramMessage.OP_DELETE,
          targetMessageId = targetMessageId,
        )
      )
      prefs[KEY_PENDING_TELEGRAM_QUEUE_JSON] = encodePendingTelegramQueueJson(current.takeLast(50))
    }
  }

  suspend fun removePendingTelegramMessage(id: String) {
    dataStore.edit { prefs ->
      val current = parsePendingTelegramQueueJson(prefs[KEY_PENDING_TELEGRAM_QUEUE_JSON])
        .filterNot { it.id == id }
      prefs[KEY_PENDING_TELEGRAM_QUEUE_JSON] = encodePendingTelegramQueueJson(current)
    }
  }

  suspend fun enqueuePendingApprovalAction(item: PendingApprovalAction) {
    val cleanReqId = item.requestId.trim()
    val cleanProjId = item.projectId.trim()
    if (cleanReqId.isBlank() || cleanProjId.isBlank()) return
    dataStore.edit { prefs ->
      val current = parsePendingApprovalQueueJson(prefs[KEY_PENDING_APPROVAL_QUEUE_JSON])
        .filterNot { it.requestId == cleanReqId && it.projectId == cleanProjId }
        .toMutableList()
      current.add(
        item.copy(
          requestId = cleanReqId,
          projectId = cleanProjId,
          projectName = item.projectName.trim().take(80),
          reason = item.reason.trim().take(150),
          actorEmail = item.actorEmail.trim().lowercase(Locale.ROOT).take(120),
          actorName = item.actorName.trim().take(100),
        )
      )
      prefs[KEY_PENDING_APPROVAL_QUEUE_JSON] = encodePendingApprovalQueueJson(current.takeLast(80))
    }
  }

  suspend fun removePendingApprovalAction(projectId: String, requestId: String) {
    val cleanReqId = requestId.trim()
    val cleanProjId = projectId.trim()
    dataStore.edit { prefs ->
      val current = parsePendingApprovalQueueJson(prefs[KEY_PENDING_APPROVAL_QUEUE_JSON])
        .filterNot { it.requestId == cleanReqId && it.projectId == cleanProjId }
      prefs[KEY_PENDING_APPROVAL_QUEUE_JSON] = encodePendingApprovalQueueJson(current)
    }
  }

  private fun parsePendingApprovalQueueJson(raw: String?): List<PendingApprovalAction> {
    if (raw.isNullOrBlank()) return emptyList()
    return try {
      val arr = JSONArray(raw)
      val out = mutableListOf<PendingApprovalAction>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val reqId = obj.optString("requestId", "").trim()
        val projId = obj.optString("projectId", "").trim()
        val action = obj.optString("action", "").trim().uppercase(Locale.ROOT)
        if (reqId.isBlank() || projId.isBlank() || action !in setOf("APPROVED", "REJECTED")) continue
        out.add(
          PendingApprovalAction(
            requestId = reqId,
            projectId = projId,
            projectName = obj.optString("projectName", "").trim(),
            action = action,
            reason = obj.optString("reason", "").trim(),
            queuedAtMillis = obj.optLong("queuedAtMillis", 0L),
            actorEmail = obj.optString("actorEmail", "").trim(),
            actorName = obj.optString("actorName", "").trim(),
          )
        )
      }
      out
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun encodePendingApprovalQueueJson(items: List<PendingApprovalAction>): String {
    val arr = JSONArray()
    items.forEach { item ->
      arr.put(
        JSONObject().apply {
          put("requestId", item.requestId)
          put("projectId", item.projectId)
          if (item.projectName.isNotBlank()) put("projectName", item.projectName)
          put("action", item.action)
          if (item.reason.isNotBlank()) put("reason", item.reason)
          put("queuedAtMillis", item.queuedAtMillis)
          if (item.actorEmail.isNotBlank()) put("actorEmail", item.actorEmail)
          if (item.actorName.isNotBlank()) put("actorName", item.actorName)
        }
      )
    }
    return arr.toString()
  }

  private fun parsePendingTelegramQueueJson(raw: String?): List<PendingTelegramMessage> {
    if (raw.isNullOrBlank()) return emptyList()
    return try {
      val arr = JSONArray(raw)
      val out = mutableListOf<PendingTelegramMessage>()
      for (i in 0 until arr.length()) {
        val obj = arr.optJSONObject(i) ?: continue
        val id = obj.optString("id", "").trim()
        val opType = obj.optString("opType", PendingTelegramMessage.OP_SEND).trim().ifBlank { PendingTelegramMessage.OP_SEND }
        val targetMsgId = obj.optLong("targetMessageId", 0L).coerceAtLeast(0L)
        val html = obj.optString("htmlText", "").trim()
        val valid = when (opType) {
          PendingTelegramMessage.OP_DELETE -> id.isNotBlank() && targetMsgId > 0L
          PendingTelegramMessage.OP_EDIT -> id.isNotBlank() && targetMsgId > 0L && html.isNotBlank()
          else -> id.isNotBlank() && html.isNotBlank()
        }
        if (valid) {
          val recArr = obj.optJSONArray("recordIds")
          val recIds = mutableListOf<String>()
          if (recArr != null) {
            for (rIdx in 0 until recArr.length()) {
              val rid = recArr.optString(rIdx, "").trim()
              if (rid.isNotBlank()) recIds.add(rid)
            }
          }
          out.add(
            PendingTelegramMessage(
              id = id,
              htmlText = html,
              createdAtMillis = obj.optLong("createdAtMillis", 0L),
              opType = opType,
              targetMessageId = targetMsgId,
              projectId = obj.optString("projectId", "").trim(),
              recordIds = recIds,
              isEntry = obj.optBoolean("isEntry", true),
            )
          )
        }
      }
      out
    } catch (_: Exception) {
      emptyList()
    }
  }

  private fun encodePendingTelegramQueueJson(items: List<PendingTelegramMessage>): String {
    val arr = JSONArray()
    items.forEach { item ->
      arr.put(
        JSONObject().apply {
          put("id", item.id)
          put("htmlText", item.htmlText)
          put("createdAtMillis", item.createdAtMillis)
          put("opType", item.opType)
          if (item.targetMessageId > 0L) put("targetMessageId", item.targetMessageId)
          if (item.projectId.isNotBlank()) put("projectId", item.projectId)
          if (item.recordIds.isNotEmpty()) {
            put("recordIds", JSONArray(item.recordIds))
          }
          put("isEntry", item.isEntry)
        }
      )
    }
    return arr.toString()
  }

  private fun parseWorkspaceCodeCatalogJson(raw: String?): WorkspaceCodeCatalog {
    if (raw.isNullOrBlank()) return WorkspaceCodeCatalog()
    return try {
      val root = JSONObject(raw)
      val overrides = LinkedHashMap<String, ActivityCodeOverride>()
      val actObj = root.optJSONObject("activityCodes")
      if (actObj != null) {
        val keys = actObj.keys()
        while (keys.hasNext()) {
          val k = keys.next()
          val entry = actObj.optJSONObject(k) ?: continue
          overrides[k] = ActivityCodeOverride(
            code = entry.optString("code", ""),
            label = entry.optString("label", ""),
          )
        }
      }
      val customArr = root.optJSONArray("customActivities")
      val customs = mutableListOf<CustomAttendanceActivity>()
      if (customArr != null) {
        for (i in 0 until customArr.length()) {
          val obj = customArr.optJSONObject(i) ?: continue
          val id = obj.optString("id", "").trim()
          val label = obj.optString("label", "").trim()
          if (id.isNotBlank() && label.isNotBlank()) {
            customs.add(
              CustomAttendanceActivity(
                id = id,
                code = obj.optString("code", "").trim(),
                label = label,
              )
            )
          }
        }
      }
      WorkspaceCodeCatalog(activityCodes = overrides, customActivities = customs)
    } catch (_: Exception) {
      WorkspaceCodeCatalog()
    }
  }

  private fun encodeWorkspaceCodeCatalogJson(catalog: WorkspaceCodeCatalog): String {
    val root = JSONObject()
    val actObj = JSONObject()
    catalog.activityCodes.forEach { (k, v) ->
      actObj.put(
        k,
        JSONObject().apply {
          put("code", v.code.trim().take(30))
          put("label", v.label.trim().take(60))
        }
      )
    }
    root.put("activityCodes", actObj)
    val customArr = JSONArray()
    catalog.customActivities.filter { it.label.trim().isNotBlank() }.take(30).forEach { item ->
      customArr.put(
        JSONObject().apply {
          put("id", item.id.trim().take(64))
          put("code", item.code.trim().take(30))
          put("label", item.label.trim().take(60))
        }
      )
    }
    root.put("customActivities", customArr)
    return root.toString()
  }

  private fun parseAttendanceUserSettingsJson(raw: String?): Map<String, UserAttendanceMarkingSetting> {
    if (raw.isNullOrBlank()) return emptyMap()
    return try {
      val obj = JSONObject(raw)
      val out = LinkedHashMap<String, UserAttendanceMarkingSetting>()
      val keys = obj.keys()
      while (keys.hasNext()) {
        val rawKey = keys.next()
        val email = rawKey.trim().lowercase(Locale.ROOT)
        if (email.isBlank()) continue
        val entry = obj.optJSONObject(rawKey) ?: continue
        out[email] = UserAttendanceMarkingSetting(
          showViaje = entry.optBoolean("showViaje", true),
          showCongreso = entry.optBoolean("showCongreso", true),
          showCurso = entry.optBoolean("showCurso", true),
          showOficina = entry.optBoolean("showOficina", true),
        )
      }
      out
    } catch (_: Exception) {
      emptyMap()
    }
  }

  private fun encodeAttendanceUserSettingsJson(map: Map<String, UserAttendanceMarkingSetting>): String {
    val root = JSONObject()
    map.forEach { (rawEmail, s) ->
      val email = rawEmail.trim().lowercase(Locale.ROOT)
      if (email.isNotBlank()) {
        root.put(
          email,
          JSONObject().apply {
            put("showViaje", s.showViaje)
            put("showCongreso", s.showCongreso)
            put("showCurso", s.showCurso)
            put("showOficina", s.showOficina)
          }
        )
      }
    }
    return root.toString()
  }

  private fun parseProceduresJson(raw: String?): List<String> {
    if (raw == null) return DEFAULT_REPORT_PROCEDURES
    return try {
      val arr = JSONArray(raw)
      val out = mutableListOf<String>()
      for (i in 0 until arr.length()) {
        val item = arr.optString(i, "").trim()
        if (item.isNotEmpty() && out.none { it.equals(item, ignoreCase = true) }) {
          out.add(item)
        }
      }
      out
    } catch (_: Exception) {
      DEFAULT_REPORT_PROCEDURES
    }
  }

  private fun encodeProceduresJson(items: List<String>): String {
    val arr = JSONArray()
    items.forEach { arr.put(it) }
    return arr.toString()
  }

  private fun parseHoistReportDefaultsJson(raw: String?): Map<String, HoistReportDefaults> {
    if (raw.isNullOrBlank()) return emptyMap()
    return try {
      val root = JSONObject(raw)
      val out = LinkedHashMap<String, HoistReportDefaults>()
      val keys = root.keys()
      while (keys.hasNext()) {
        val projId = keys.next()
        val obj = root.optJSONObject(projId) ?: continue
        out[projId] = HoistReportDefaults(
          managerName = obj.optString("managerName", ""),
          recipientEmail = obj.optString("recipientEmail", ""),
          ccEmails = obj.optString("ccEmails", ""),
        )
      }
      out
    } catch (_: Exception) {
      emptyMap()
    }
  }

  private fun encodeHoistReportDefaultsJson(map: Map<String, HoistReportDefaults>): String {
    val root = JSONObject()
    map.forEach { (projId, d) ->
      val obj = JSONObject().apply {
        put("managerName", d.managerName)
        put("recipientEmail", d.recipientEmail)
        put("ccEmails", d.ccEmails)
      }
      root.put(projId, obj)
    }
    return root.toString()
  }

  private fun parseProjectPoliciesJson(raw: String?): Map<String, OvertimePolicy> {
    if (raw.isNullOrBlank()) return emptyMap()
    return try {
      val root = JSONObject(raw)
      val out = LinkedHashMap<String, OvertimePolicy>()
      val keys = root.keys()
      while (keys.hasNext()) {
        val projId = keys.next()
        val obj = root.optJSONObject(projId) ?: continue
        val useDaily = obj.optBoolean("useDailySchedule", true)
        out[projId] = OvertimePolicy(
          useDailySchedule = useDaily,
          weeklyStandardHours = obj.optInt("weeklyStandardHours", 42).coerceIn(20, 60),
          monMinutes = obj.optInt("monMinutes", 540).coerceIn(0, 14 * 60),
          tueMinutes = obj.optInt("tueMinutes", 540).coerceIn(0, 14 * 60),
          wedMinutes = obj.optInt("wedMinutes", 540).coerceIn(0, 14 * 60),
          thuMinutes = obj.optInt("thuMinutes", 540).coerceIn(0, 14 * 60),
          friMinutes = obj.optInt("friMinutes", 300).coerceIn(0, 14 * 60),
          satMinutes = obj.optInt("satMinutes", 0).coerceIn(0, 14 * 60),
          sunMinutes = obj.optInt("sunMinutes", 0).coerceIn(0, 14 * 60),
          monWindow = if (obj.has("monWindow")) obj.optString("monWindow", "") else if (useDaily) "08:00-18:00" else "",
          tueWindow = if (obj.has("tueWindow")) obj.optString("tueWindow", "") else if (useDaily) "08:00-18:00" else "",
          wedWindow = if (obj.has("wedWindow")) obj.optString("wedWindow", "") else if (useDaily) "08:00-18:00" else "",
          thuWindow = if (obj.has("thuWindow")) obj.optString("thuWindow", "") else if (useDaily) "08:00-18:00" else "",
          friWindow = if (obj.has("friWindow")) obj.optString("friWindow", "") else if (useDaily) "08:00-13:00" else "",
          satWindow = obj.optString("satWindow", ""),
          sunWindow = obj.optString("sunWindow", ""),
          saturday50 = obj.optBoolean("saturday50", true),
          sunday50 = obj.optBoolean("sunday50", true),
          saturday100 = obj.optBoolean("saturday100", false),
          sunday100 = obj.optBoolean("sunday100", false),
          holiday100 = obj.optBoolean("holiday100", true),
        )
      }
      out
    } catch (_: Exception) {
      emptyMap()
    }
  }

  private fun encodeProjectPoliciesJson(map: Map<String, OvertimePolicy>): String {
    val root = JSONObject()
    map.forEach { (projId, p) ->
      val obj = JSONObject().apply {
        put("useDailySchedule", p.useDailySchedule)
        put("weeklyStandardHours", p.weeklyStandardHours)
        put("monMinutes", p.monMinutes)
        put("tueMinutes", p.tueMinutes)
        put("wedMinutes", p.wedMinutes)
        put("thuMinutes", p.thuMinutes)
        put("friMinutes", p.friMinutes)
        put("satMinutes", p.satMinutes)
        put("sunMinutes", p.sunMinutes)
        put("monWindow", p.monWindow)
        put("tueWindow", p.tueWindow)
        put("wedWindow", p.wedWindow)
        put("thuWindow", p.thuWindow)
        put("friWindow", p.friWindow)
        put("satWindow", p.satWindow)
        put("sunWindow", p.sunWindow)
        put("saturday50", p.saturday50)
        put("sunday50", p.sunday50)
        put("saturday100", p.saturday100)
        put("sunday100", p.sunday100)
        put("holiday100", p.holiday100)
      }
      root.put(projId, obj)
    }
    return root.toString()
  }

  val expenseReceiptPhotosByReport: Flow<Map<String, List<ExpenseReceiptPhoto>>> = dataStore.data.map { prefs ->
    parseExpenseReceiptPhotosJson(prefs[KEY_EXPENSE_RECEIPT_PHOTOS_JSON].orEmpty())
  }

  suspend fun saveExpenseReceiptPhotosForReport(reportKey: String, photos: List<ExpenseReceiptPhoto>) {
    val cleanKey = reportKey.trim()
    if (cleanKey.isBlank()) return
    dataStore.edit { prefs ->
      val current = parseExpenseReceiptPhotosJson(prefs[KEY_EXPENSE_RECEIPT_PHOTOS_JSON].orEmpty()).toMutableMap()
      if (photos.isEmpty()) {
        current.remove(cleanKey)
      } else {
        current[cleanKey] = photos.sortedWith(
          compareBy<ExpenseReceiptPhoto> { it.itemNumber }.thenBy { it.capturedAtMillis }
        )
      }
      prefs[KEY_EXPENSE_RECEIPT_PHOTOS_JSON] = encodeExpenseReceiptPhotosJson(current)
    }
  }

  suspend fun migrateExpenseReceiptPhotos(fromKey: String, toKey: String) {
    val src = fromKey.trim()
    val dst = toKey.trim()
    if (src.isBlank() || dst.isBlank() || src == dst) return
    dataStore.edit { prefs ->
      val current = parseExpenseReceiptPhotosJson(prefs[KEY_EXPENSE_RECEIPT_PHOTOS_JSON].orEmpty()).toMutableMap()
      val existingSrc = current.remove(src)
      if (!existingSrc.isNullOrEmpty()) {
        val merged = ((current[dst] ?: emptyList()) + existingSrc)
          .distinctBy { it.id }
          .sortedWith(compareBy<ExpenseReceiptPhoto> { it.itemNumber }.thenBy { it.capturedAtMillis })
        current[dst] = merged
        prefs[KEY_EXPENSE_RECEIPT_PHOTOS_JSON] = encodeExpenseReceiptPhotosJson(current)
      }
    }
  }

  private fun parseExpenseReceiptPhotosJson(raw: String): Map<String, List<ExpenseReceiptPhoto>> {
    if (raw.isBlank()) return emptyMap()
    return runCatching {
      val root = JSONObject(raw)
      val out = linkedMapOf<String, List<ExpenseReceiptPhoto>>()
      val keys = root.keys()
      while (keys.hasNext()) {
        val reportKey = keys.next()
        val arr = root.optJSONArray(reportKey) ?: continue
        val list = buildList {
          for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val path = obj.optString("filePath", "").trim()
            if (path.isNotBlank()) {
              add(
                ExpenseReceiptPhoto(
                  id = obj.optString("id", "").ifBlank { "ph_$i" },
                  itemNumber = obj.optInt("itemNumber", 1).coerceIn(1, 999),
                  filePath = path,
                  fileName = obj.optString("fileName", ""),
                  capturedAtMillis = obj.optLong("capturedAtMillis", 0L),
                )
              )
            }
          }
        }
        if (list.isNotEmpty()) out[reportKey] = list
      }
      out
    }.getOrDefault(emptyMap())
  }

  private fun encodeExpenseReceiptPhotosJson(map: Map<String, List<ExpenseReceiptPhoto>>): String {
    val root = JSONObject()
    map.forEach { (reportKey, photos) ->
      val arr = JSONArray()
      photos.forEach { p ->
        arr.put(
          JSONObject().apply {
            put("id", p.id)
            put("itemNumber", p.itemNumber)
            put("filePath", p.filePath)
            put("fileName", p.fileName)
            put("capturedAtMillis", p.capturedAtMillis)
          }
        )
      }
      root.put(reportKey, arr)
    }
    return root.toString()
  }

  private companion object {
    val KEY_THEME_MODE = stringPreferencesKey("theme_mode")
    val KEY_LAST_AUTO_BACKUP_MS = longPreferencesKey("last_auto_backup_ms")
    val KEY_HIDE_CERTIFIED_PROJECTS = stringSetPreferencesKey("hide_certified_projects")
    val KEY_HOIST_SORT_NEWEST_PROJECTS = stringSetPreferencesKey("hoist_sort_newest_projects")
    val KEY_COLLAPSED_TASK_IDS = stringSetPreferencesKey("collapsed_task_ids")
    val KEY_COLLAPSED_ATTENDANCE_SECTIONS = stringSetPreferencesKey("collapsed_attendance_sections")
    val KEY_LAST_ATTENDANCE_PROJECT_ID = stringPreferencesKey("last_attendance_project_id")
    val KEY_LAST_ATTENDANCE_VIEW_MODE = stringPreferencesKey("last_attendance_view_mode")
    val KEY_LAST_OVERVIEW_TYPE_FILTER = stringPreferencesKey("last_overview_type_filter")
    val KEY_USE_DAILY_SCHEDULE = booleanPreferencesKey("overtime_use_daily_schedule")
    val KEY_WEEKLY_STANDARD_HOURS = intPreferencesKey("overtime_weekly_standard_hours")
    val KEY_MON_MINUTES = intPreferencesKey("overtime_mon_minutes")
    val KEY_TUE_MINUTES = intPreferencesKey("overtime_tue_minutes")
    val KEY_WED_MINUTES = intPreferencesKey("overtime_wed_minutes")
    val KEY_THU_MINUTES = intPreferencesKey("overtime_thu_minutes")
    val KEY_FRI_MINUTES = intPreferencesKey("overtime_fri_minutes")
    val KEY_SAT_MINUTES = intPreferencesKey("overtime_sat_minutes")
    val KEY_SUN_MINUTES = intPreferencesKey("overtime_sun_minutes")
    val KEY_MON_WINDOW = stringPreferencesKey("overtime_mon_window")
    val KEY_TUE_WINDOW = stringPreferencesKey("overtime_tue_window")
    val KEY_WED_WINDOW = stringPreferencesKey("overtime_wed_window")
    val KEY_THU_WINDOW = stringPreferencesKey("overtime_thu_window")
    val KEY_FRI_WINDOW = stringPreferencesKey("overtime_fri_window")
    val KEY_SAT_WINDOW = stringPreferencesKey("overtime_sat_window")
    val KEY_SUN_WINDOW = stringPreferencesKey("overtime_sun_window")
    val KEY_SATURDAY_50 = booleanPreferencesKey("overtime_saturday_50")
    val KEY_SUNDAY_50 = booleanPreferencesKey("overtime_sunday_50")
    val KEY_SATURDAY_100 = booleanPreferencesKey("overtime_saturday_100")
    val KEY_SUNDAY_100 = booleanPreferencesKey("overtime_sunday_100")
    val KEY_HOLIDAY_100 = booleanPreferencesKey("overtime_holiday_100")
    val KEY_PROJECT_OVERTIME_POLICIES_JSON = stringPreferencesKey("overtime_policies_by_project_json")
    val KEY_ACK_APPROVAL_KEYS = stringSetPreferencesKey("ack_approval_notification_keys")
    val KEY_NOTIFIED_APPROVAL_KEYS = stringSetPreferencesKey("notified_approval_keys")
    val KEY_HOIST_REPORT_DEFAULTS_JSON = stringPreferencesKey("hoist_report_defaults_by_project_json")
    val KEY_REPORT_PROCEDURES_JSON = stringPreferencesKey("report_saved_procedures_json")
    val KEY_WORKSPACE_CODES_JSON = stringPreferencesKey("workspace_codes_catalog_json")
    val KEY_ATT_SHOW_VIAJE = booleanPreferencesKey("attendance_show_viaje")
    val KEY_ATT_SHOW_CONGRESO = booleanPreferencesKey("attendance_show_congreso")
    val KEY_ATT_SHOW_CURSO = booleanPreferencesKey("attendance_show_curso")
    val KEY_ATT_SHOW_OFICINA = booleanPreferencesKey("attendance_show_oficina")
    val KEY_ATT_USER_SETTINGS_JSON = stringPreferencesKey("attendance_user_settings_json")
    val KEY_LAST_TELEGRAM_DAILY_DATE_KEY = stringPreferencesKey("last_telegram_daily_date_key")
    val KEY_PENDING_TELEGRAM_QUEUE_JSON = stringPreferencesKey("pending_telegram_queue_json")
    val KEY_PENDING_APPROVAL_QUEUE_JSON = stringPreferencesKey("pending_approval_queue_json")
    val KEY_REMINDER_ENABLED = booleanPreferencesKey("attendance_reminder_enabled")
    val KEY_REMINDER_ENTRY_BEFORE_MIN = intPreferencesKey("attendance_reminder_entry_before_min")
    val KEY_REMINDER_ENTRY_AFTER_MIN = intPreferencesKey("attendance_reminder_entry_after_min")
    val KEY_REMINDER_ENTRY_AFTER_REPEAT_MIN = intPreferencesKey("attendance_reminder_entry_after_repeat_min")
    val KEY_REMINDER_EXIT_BEFORE_MIN = intPreferencesKey("attendance_reminder_exit_before_min")
    val KEY_REMINDER_EXIT_AFTER_REPEAT_MIN = intPreferencesKey("attendance_reminder_exit_after_repeat_min")
    val KEY_REMINDER_MUTED_PROJECT_IDS = stringSetPreferencesKey("attendance_reminder_muted_project_ids")
    val KEY_DISMISSED_APP_RELEASE_KEY = stringPreferencesKey("dismissed_app_release_key")
    val KEY_COMPLETED_APP_RELEASE_KEY = stringPreferencesKey("completed_app_release_key")
    val KEY_PENDING_UPDATE_RELEASE_KEY = stringPreferencesKey("pending_update_release_key")
    val KEY_PENDING_UPDATE_PREV_LAST_UPDATE_MS = longPreferencesKey("pending_update_prev_last_update_ms")
    val KEY_EXPENSE_RECEIPT_PHOTOS_JSON = stringPreferencesKey("expense_receipt_photos_by_report_json")

    val DEFAULT_REPORT_PROCEDURES = listOf(
      "Se realiza inducción de parque.",
      "Traslado de materiales",
      "Izaje de materiales",
      "Traslado de hidrolavadora",
      "Izaje de manguera hidrolavadora",
      "Instalación de cuerdas",
    )
  }
}
