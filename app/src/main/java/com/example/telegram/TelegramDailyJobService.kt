package com.example.telegram

import android.app.job.JobParameters
import android.app.job.JobService
import com.example.R
import com.example.data.AppPreferencesStore
import com.example.data.TurbineWorkRepository
import com.example.model.AdminTier
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class TelegramDailyJobService : JobService() {

  private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onStartJob(params: JobParameters?): Boolean {
    serviceScope.launch {
      var needsReschedule = false
      try {
        val prefs = AppPreferencesStore(applicationContext)
        val user = Firebase.auth.currentUser
        val uid = user?.uid.orEmpty()
        val email = user?.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (uid.isNotBlank() && email.isNotBlank() && TelegramBotClient.isConfigured()) {
          val db = FirebaseFirestore.getInstance(getString(R.string.firestore_database_id))
          val repo = TurbineWorkRepository(db)
          if (repo.isDeviceOnlineNow()) {
            TelegramDailyDispatcher.flushPendingMessages(
              preferencesStore = prefs,
              isOnline = true,
              onSentWithMessageId = { msg, msgId ->
                if (msgId > 0L && msg.projectId.isNotBlank() && msg.recordIds.isNotEmpty()) {
                  repo.updateAttendanceTelegramMessageIds(
                    projectId = msg.projectId,
                    recordIds = msg.recordIds,
                    isEntry = msg.isEntry,
                    messageId = msgId,
                  )
                }
              },
            )

            val activeProjects = withTimeoutOrNull(12_000L) {
              repo.observeProjects(uid, email).first()
            }.orEmpty().filter { !it.deleted }

            val isApproverAdmin = activeProjects.any { proj ->
              proj.isAdmin(email, uid) && proj.adminTierForEmail(email) != AdminTier.CORPORATE
            }

            if (isApproverAdmin && activeProjects.isNotEmpty()) {
              val attendance = withTimeoutOrNull(15_000L) {
                repo.observeAllProjectsAttendance(activeProjects, email).first()
              }.orEmpty()
              val standalone = withTimeoutOrNull(10_000L) {
                repo.observeStandaloneAttendance(
                  email,
                  includeAdminManaged = true,
                  includeWorkspaceUnfiltered = true,
                ).first()
              }.orEmpty()
              val combinedAttendance = (attendance + standalone)
                .distinctBy { "${it.projectId}_${it.id}" }

              val profiles = withTimeoutOrNull(12_000L) {
                repo.observeWorkerProfiles(email, includeAdminManaged = true).first()
              }.orEmpty()
              val projectApprovals = withTimeoutOrNull(12_000L) {
                repo.observeAllProjectsApprovalRequests(activeProjects, email).first()
              }.orEmpty()
              val standaloneApprovals = withTimeoutOrNull(10_000L) {
                repo.observeStandaloneApprovalRequests(
                  email,
                  includeAdminManaged = true,
                  includeWorkspaceUnfiltered = true,
                ).first()
              }.orEmpty()
              val approvals = (projectApprovals + standaloneApprovals)
                .distinctBy { "${it.projectId}_${it.id}" }
              val schedulePolicies = withTimeoutOrNull(8_000L) {
                repo.observeWorkspaceSchedules().first()
              }.orEmpty()
              val codeCatalog = withTimeoutOrNull(8_000L) {
                repo.observeWorkspaceCodeCatalog().first()
              } ?: prefs.workspaceCodeCatalog.first()
              val localPolicies = prefs.overtimePolicyByProject.first()
              val defaultPolicy = prefs.overtimePolicy.first()
              val mergedPolicies = buildMap {
                putAll(localPolicies)
                activeProjects.forEach { proj ->
                  proj.overtimePolicy?.let { put(proj.id, it) }
                }
                putAll(schedulePolicies)
              }

              val dispatchResult = TelegramDailyDispatcher.runDailyBackupAndExcelIfDue(
                repository = repo,
                preferencesStore = prefs,
                activeProjects = activeProjects,
                records = combinedAttendance,
                policyByProject = mergedPolicies,
                defaultPolicy = defaultPolicy,
                workerProfiles = profiles,
                approvalRequests = approvals,
                codeCatalog = codeCatalog,
                isApproverAdmin = true,
              )
              if (dispatchResult.isFailure) {
                needsReschedule = true
              }
            }
          } else {
            needsReschedule = true
          }
        }
        val todayKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val sentToday = AppPreferencesStore(applicationContext).lastTelegramDailyDateKey.first() == todayKey
        TelegramDailyDispatcher.scheduleNext22hJob(applicationContext, alreadySentToday = sentToday)
      } catch (_: Exception) {
        needsReschedule = true
      } finally {
        jobFinished(params, needsReschedule)
      }
    }
    return true
  }

  override fun onStopJob(params: JobParameters?): Boolean {
    serviceScope.cancel()
    return true
  }
}
