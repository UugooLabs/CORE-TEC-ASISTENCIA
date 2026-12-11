package com.example.notifications

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.example.model.AttendanceReminderConfig
import com.example.model.AttendanceReminderKind
import com.example.model.evaluateAttendanceRemindersForDay
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

class AttendanceReminderReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent?) {
    AttendanceReminderManager.evaluateAndNotifyAndScheduleNext(context.applicationContext)
  }
}

object AttendanceReminderManager {
  private const val PREFS_NAME = "avance_wtg_reminder_state"
  private const val KEY_ENABLED = "enabled"
  private const val KEY_ENTRY_BEFORE = "entry_before_min"
  private const val KEY_ENTRY_AFTER = "entry_after_min"
  private const val KEY_ENTRY_AFTER_REPEAT = "entry_after_repeat_min"
  private const val KEY_EXIT_BEFORE = "exit_before_min"
  private const val KEY_EXIT_AFTER_REPEAT = "exit_after_repeat_min"
  private const val KEY_DATE_KEY = "date_key"
  private const val KEY_PROJECT_LABEL = "project_label"
  private const val KEY_HAS_WINDOW = "has_window"
  private const val KEY_START_MIN = "start_min"
  private const val KEY_END_MIN = "end_min"
  private const val KEY_HAS_TOMORROW_WINDOW = "has_tomorrow_window"
  private const val KEY_TOMORROW_START_MIN = "tomorrow_start_min"
  private const val KEY_TOMORROW_END_MIN = "tomorrow_end_min"
  private const val KEY_HAS_ENTRY = "has_entry"
  private const val KEY_HAS_EXIT = "has_exit"
  private const val KEY_FIRED_DATE = "fired_date_key"
  private const val KEY_FIRED_KEYS = "fired_keys"

  private const val ALARM_REQUEST_CODE = 44011
  private const val NOTIF_ID_ENTRY = 44021
  private const val NOTIF_ID_EXIT = 44022

  private fun todayDateKey(): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Calendar.getInstance().time)

  fun updateSnapshotAndEvaluate(
    context: Context,
    config: AttendanceReminderConfig,
    dateKey: String,
    projectLabel: String,
    scheduledWindow: Pair<Int, Int>?,
    tomorrowScheduledWindow: Pair<Int, Int>?,
    hasEntryMarked: Boolean,
    hasExitMarked: Boolean,
  ) {
    val appCtx = context.applicationContext
    val cfg = config.normalized()
    val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val prevFiredDate = prefs.getString(KEY_FIRED_DATE, "").orEmpty()
    val existingFired = if (prevFiredDate == dateKey) {
      prefs.getStringSet(KEY_FIRED_KEYS, emptySet())?.toSet() ?: emptySet()
    } else {
      emptySet()
    }

    prefs.edit().apply {
      putBoolean(KEY_ENABLED, cfg.enabled)
      putInt(KEY_ENTRY_BEFORE, cfg.entryBeforeMinutes)
      putInt(KEY_ENTRY_AFTER, cfg.entryAfterMinutes)
      putInt(KEY_ENTRY_AFTER_REPEAT, cfg.entryAfterRepeatMinutes)
      putInt(KEY_EXIT_BEFORE, cfg.exitBeforeMinutes)
      putInt(KEY_EXIT_AFTER_REPEAT, cfg.exitAfterRepeatMinutes)
      putString(KEY_DATE_KEY, dateKey)
      putString(KEY_PROJECT_LABEL, projectLabel)
      putBoolean(KEY_HAS_WINDOW, scheduledWindow != null)
      if (scheduledWindow != null) {
        putInt(KEY_START_MIN, scheduledWindow.first)
        putInt(KEY_END_MIN, scheduledWindow.second)
      }
      putBoolean(KEY_HAS_TOMORROW_WINDOW, tomorrowScheduledWindow != null)
      if (tomorrowScheduledWindow != null) {
        putInt(KEY_TOMORROW_START_MIN, tomorrowScheduledWindow.first)
        putInt(KEY_TOMORROW_END_MIN, tomorrowScheduledWindow.second)
      }
      putBoolean(KEY_HAS_ENTRY, hasEntryMarked)
      putBoolean(KEY_HAS_EXIT, hasExitMarked)
      putString(KEY_FIRED_DATE, dateKey)
      putStringSet(KEY_FIRED_KEYS, existingFired)
    }.apply()

    if (hasEntryMarked) {
      AttendanceNotificationHelper.cancelShiftReminder(appCtx, NOTIF_ID_ENTRY)
    }
    if (hasExitMarked) {
      AttendanceNotificationHelper.cancelShiftReminder(appCtx, NOTIF_ID_EXIT)
    }

    evaluateAndNotifyAndScheduleNext(appCtx)
  }

  fun evaluateAndNotifyAndScheduleNext(context: Context) {
    val appCtx = context.applicationContext
    val prefs = appCtx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    val enabled = prefs.getBoolean(KEY_ENABLED, true)
    if (!enabled) {
      cancelScheduledAlarm(appCtx)
      return
    }

    val cfg = AttendanceReminderConfig(
      enabled = true,
      entryBeforeMinutes = prefs.getInt(KEY_ENTRY_BEFORE, 10),
      entryAfterMinutes = prefs.getInt(KEY_ENTRY_AFTER, 5),
      entryAfterRepeatMinutes = prefs.getInt(KEY_ENTRY_AFTER_REPEAT, 0),
      exitBeforeMinutes = prefs.getInt(KEY_EXIT_BEFORE, 10),
      exitAfterRepeatMinutes = prefs.getInt(KEY_EXIT_AFTER_REPEAT, 20),
    ).normalized()

    val nowCal = Calendar.getInstance()
    val todayKey = todayDateKey()
    val nowMinute = nowCal.get(Calendar.HOUR_OF_DAY) * 60 + nowCal.get(Calendar.MINUTE)

    val savedDate = prefs.getString(KEY_DATE_KEY, "").orEmpty()
    val isSameDaySnapshot = savedDate == todayKey
    val hasWindow = if (isSameDaySnapshot) {
      prefs.getBoolean(KEY_HAS_WINDOW, false)
    } else {
      prefs.getBoolean(KEY_HAS_TOMORROW_WINDOW, false)
    }
    val startMin = if (isSameDaySnapshot) prefs.getInt(KEY_START_MIN, 8 * 60) else prefs.getInt(KEY_TOMORROW_START_MIN, 8 * 60)
    val endMin = if (isSameDaySnapshot) prefs.getInt(KEY_END_MIN, 18 * 60) else prefs.getInt(KEY_TOMORROW_END_MIN, 18 * 60)
    val window: Pair<Int, Int>? = if (hasWindow && endMin > startMin) startMin to endMin else null
    val hasEntry = if (isSameDaySnapshot) prefs.getBoolean(KEY_HAS_ENTRY, false) else false
    val hasExit = if (isSameDaySnapshot) prefs.getBoolean(KEY_HAS_EXIT, false) else false
    val projectLabel = prefs.getString(KEY_PROJECT_LABEL, "Asistencia").orEmpty()

    val firedDate = prefs.getString(KEY_FIRED_DATE, "").orEmpty()
    val firedKeys = if (firedDate == todayKey) {
      (prefs.getStringSet(KEY_FIRED_KEYS, emptySet()) ?: emptySet()).toMutableSet()
    } else {
      mutableSetOf()
    }

    val eval = evaluateAttendanceRemindersForDay(
      dateKey = todayKey,
      nowMinuteOfDay = nowMinute,
      scheduledWindow = window,
      hasEntryMarked = hasEntry,
      hasExitMarked = hasExit,
      config = cfg,
      firedOccurrenceKeys = firedKeys,
      projectLabel = projectLabel,
    )

    if (eval.dueNotifications.isNotEmpty() && AttendanceNotificationHelper.hasNotificationPermission(appCtx)) {
      eval.dueNotifications.forEach { due ->
        val notifId = when (due.kind) {
          AttendanceReminderKind.ENTRY_BEFORE,
          AttendanceReminderKind.ENTRY_AFTER,
          AttendanceReminderKind.ENTRY_AFTER_REPEAT -> NOTIF_ID_ENTRY
          AttendanceReminderKind.EXIT_BEFORE,
          AttendanceReminderKind.EXIT_AFTER_REPEAT -> NOTIF_ID_EXIT
        }
        AttendanceNotificationHelper.notifyShiftReminder(
          context = appCtx,
          notificationId = notifId,
          title = due.title,
          body = due.body,
        )
        firedKeys.add(due.occurrenceKey)
      }
      prefs.edit()
        .putString(KEY_FIRED_DATE, todayKey)
        .putStringSet(KEY_FIRED_KEYS, firedKeys)
        .apply()
    }

    val nextMinToday = eval.nextTriggerMinuteToday
    if (nextMinToday != null) {
      val cal = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, nextMinToday / 60)
        set(Calendar.MINUTE, nextMinToday % 60)
        set(Calendar.SECOND, 5)
        set(Calendar.MILLISECOND, 0)
      }
      scheduleWakeup(appCtx, cal.timeInMillis)
    } else if (prefs.getBoolean(KEY_HAS_TOMORROW_WINDOW, false)) {
      val tomorrowStart = prefs.getInt(KEY_TOMORROW_START_MIN, 8 * 60)
      val lead = if (cfg.entryBeforeMinutes > 0) cfg.entryBeforeMinutes else 0
      val tomorrowTriggerMin = (tomorrowStart - lead).coerceIn(0, 23 * 60 + 59)
      val cal = Calendar.getInstance().apply {
        add(Calendar.DAY_OF_YEAR, 1)
        set(Calendar.HOUR_OF_DAY, tomorrowTriggerMin / 60)
        set(Calendar.MINUTE, tomorrowTriggerMin % 60)
        set(Calendar.SECOND, 5)
        set(Calendar.MILLISECOND, 0)
      }
      scheduleWakeup(appCtx, cal.timeInMillis)
    } else {
      cancelScheduledAlarm(appCtx)
    }
  }

  private fun reminderPendingIntent(context: Context): PendingIntent {
    val intent = Intent(context, AttendanceReminderReceiver::class.java)
    return PendingIntent.getBroadcast(
      context,
      ALARM_REQUEST_CODE,
      intent,
      PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
  }

  private fun scheduleWakeup(context: Context, triggerAtMillis: Long) {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    val pi = reminderPendingIntent(context)
    val safeMillis = maxOf(triggerAtMillis, System.currentTimeMillis() + 5_000L)
    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, safeMillis, pi)
  }

  private fun cancelScheduledAlarm(context: Context) {
    val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
    alarmManager.cancel(reminderPendingIntent(context))
  }
}
