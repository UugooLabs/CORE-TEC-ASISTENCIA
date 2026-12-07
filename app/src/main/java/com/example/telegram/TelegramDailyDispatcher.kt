package com.example.telegram

import android.app.job.JobInfo
import android.app.job.JobScheduler
import android.content.ComponentName
import android.content.Context
import com.example.data.AppPreferencesStore
import com.example.data.BackupCodec
import com.example.data.PendingTelegramMessage
import com.example.data.TurbineWorkRepository
import com.example.export.AttendanceExcelExporter
import com.example.model.AttendanceApprovalRequest
import com.example.model.AttendanceRecord
import com.example.model.OvertimePolicy
import com.example.model.Project
import com.example.model.WorkerProfile
import com.example.model.WorkspaceCodeCatalog
import com.example.model.shouldTriggerDailyTelegramDispatch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

object TelegramDailyDispatcher {

  private const val JOB_ID_DAILY_22H = 2210

  private val queueMutex = Mutex()
  private val dailyMutex = Mutex()

  suspend fun flushPendingMessages(
    preferencesStore: AppPreferencesStore,
    isOnline: Boolean,
    onSentWithMessageId: suspend (PendingTelegramMessage, Long) -> Unit = { _, _ -> },
  ): Int = queueMutex.withLock {
    if (!isOnline || !TelegramBotClient.isConfigured()) return@withLock 0
    val pending = preferencesStore.pendingTelegramQueue.first()
    if (pending.isEmpty()) return@withLock 0
    var sentCount = 0
    for (item in pending) {
      when (item.opType) {
        PendingTelegramMessage.OP_EDIT -> {
          val res = TelegramBotClient.editHtmlMessage(item.targetMessageId, item.htmlText)
          if (res.isSuccess) {
            preferencesStore.removePendingTelegramMessage(item.id)
            sentCount++
          } else if (TelegramBotClient.isRetryableNetworkFailure(res.exceptionOrNull())) {
            break
          } else {
            preferencesStore.removePendingTelegramMessage(item.id)
          }
        }
        PendingTelegramMessage.OP_DELETE -> {
          val res = TelegramBotClient.deleteMessage(item.targetMessageId)
          if (res.isSuccess) {
            preferencesStore.removePendingTelegramMessage(item.id)
            sentCount++
          } else if (TelegramBotClient.isRetryableNetworkFailure(res.exceptionOrNull())) {
            break
          } else {
            preferencesStore.removePendingTelegramMessage(item.id)
          }
        }
        else -> {
          val res = TelegramBotClient.sendHtmlMessage(item.htmlText)
          if (res.isSuccess) {
            val messageId = res.getOrDefault(0L)
            if (messageId > 0L) {
              runCatching { onSentWithMessageId(item, messageId) }
            }
            preferencesStore.removePendingTelegramMessage(item.id)
            sentCount++
          } else if (TelegramBotClient.isRetryableNetworkFailure(res.exceptionOrNull())) {
            break
          }
        }
      }
    }
    sentCount
  }

  suspend fun runDailyBackupAndExcelIfDue(
    repository: TurbineWorkRepository,
    preferencesStore: AppPreferencesStore,
    activeProjects: List<Project>,
    records: List<AttendanceRecord>,
    policyByProject: Map<String, OvertimePolicy>,
    defaultPolicy: OvertimePolicy,
    workerProfiles: List<WorkerProfile>,
    approvalRequests: List<AttendanceApprovalRequest>,
    codeCatalog: WorkspaceCodeCatalog,
    isApproverAdmin: Boolean,
    nowCal: Calendar = Calendar.getInstance(),
  ): Result<Boolean> = dailyMutex.withLock {
    if (!isApproverAdmin || activeProjects.isEmpty()) return@withLock Result.success(false)
    if (!TelegramBotClient.isConfigured()) return@withLock Result.success(false)
    if (!repository.isDeviceOnlineNow()) return@withLock Result.success(false)

    val nowDate = nowCal.time
    val todayDateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(nowDate)
    val todayDisplay = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(nowDate)
    val currentHour = nowCal.get(Calendar.HOUR_OF_DAY)
    val localLast = preferencesStore.lastTelegramDailyDateKey.first()
    if (!shouldTriggerDailyTelegramDispatch(currentHour, todayDateKey, localLast)) {
      return@withLock Result.success(false)
    }

    val remoteLast = repository.getTelegramDailyLastSentDateKey()
    if (remoteLast == todayDateKey) {
      preferencesStore.setLastTelegramDailyDateKey(todayDateKey)
      return@withLock Result.success(false)
    }

    val bundle = repository.buildBackupBundle(activeProjects, includeLargePhotos = true)
      .getOrElse { return@withLock Result.failure(it) }
    val jsonBytes = BackupCodec.encodeBundleToJson(bundle).toByteArray(Charsets.UTF_8)
    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
    val backupSend = TelegramBotClient.sendDocument(
      fileName = "avance_wtg_respaldo_$stamp.json",
      mimeType = "application/json",
      bytes = jsonBytes,
      caption = "Copia de seguridad diaria · $todayDisplay",
    )
    backupSend.getOrElse { return@withLock Result.failure(it) }

    val excelBytes = AttendanceExcelExporter.buildWorkbookBytes(
      records = records,
      policyByProject = policyByProject,
      defaultPolicy = defaultPolicy,
      projects = activeProjects,
      workerProfiles = workerProfiles,
      approvalRequests = approvalRequests,
      asOfDateKey = todayDateKey,
      codeCatalog = codeCatalog,
    )
    val excelSend = TelegramBotClient.sendDocument(
      fileName = "Reporte_General_Asistencia_$todayDateKey.xlsx",
      mimeType = AttendanceExcelExporter.XLSX_MIME_TYPE,
      bytes = excelBytes,
      caption = "Reporte general de asistencia · $todayDisplay",
    )
    excelSend.getOrElse { return@withLock Result.failure(it) }

    preferencesStore.setLastTelegramDailyDateKey(todayDateKey)
    repository.markTelegramDailySent(todayDateKey, activeProjects)
    Result.success(true)
  }

  fun computeDelayMillisUntilNext22h05(
    nowCal: Calendar = Calendar.getInstance(),
    alreadySentToday: Boolean = false,
  ): Long {
    val target = (nowCal.clone() as Calendar).apply {
      set(Calendar.HOUR_OF_DAY, 22)
      set(Calendar.MINUTE, 5)
      set(Calendar.SECOND, 0)
      set(Calendar.MILLISECOND, 0)
    }
    if (nowCal.get(Calendar.HOUR_OF_DAY) >= 22) {
      return if (alreadySentToday) {
        target.add(Calendar.DAY_OF_YEAR, 1)
        (target.timeInMillis - nowCal.timeInMillis).coerceAtLeast(60_000L)
      } else {
        15_000L
      }
    }
    return (target.timeInMillis - nowCal.timeInMillis).coerceAtLeast(60_000L)
  }

  fun scheduleNext22hJob(
    context: Context,
    alreadySentToday: Boolean = false,
  ) {
    runCatching {
      val scheduler = context.getSystemService(Context.JOB_SCHEDULER_SERVICE) as? JobScheduler ?: return
      val delayMs = computeDelayMillisUntilNext22h05(alreadySentToday = alreadySentToday)
      val component = ComponentName(context, TelegramDailyJobService::class.java)
      val jobInfo = JobInfo.Builder(JOB_ID_DAILY_22H, component)
        .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
        .setMinimumLatency(delayMs)
        .setOverrideDeadline(delayMs + 4L * 60L * 60L * 1000L)
        .setBackoffCriteria(15 * 60_000L, JobInfo.BACKOFF_POLICY_EXPONENTIAL)
        .build()
      scheduler.schedule(jobInfo)
    }
  }
}
