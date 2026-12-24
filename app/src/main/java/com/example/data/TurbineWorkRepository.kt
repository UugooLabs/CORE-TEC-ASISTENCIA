package com.example.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.example.R
import com.example.model.ActivityCodeOverride
import com.example.model.AdminTier
import com.example.model.AppReleaseInfo
import com.example.model.ApprovalRequestType
import com.example.model.ApprovalStatus
import com.example.model.AttendanceApprovalRequest
import com.example.model.AttendanceCrew
import com.example.model.AttendanceMarkingSettings
import com.example.model.AttendanceModality
import com.example.model.AttendanceRecord
import com.example.model.AttendanceWorkType
import com.example.model.BackupRecord
import com.example.model.BitacoraSegment
import com.example.model.CollaboratorRole
import com.example.model.DailyBitacora
import com.example.model.EmailDispatchServerRecord
import com.example.model.applySection11TransferOtRules
import com.example.model.bitacoraDocId
import com.example.model.computeBitacoraDayTotals
import com.example.model.formatRendicionNumber
import com.example.model.isExpenseItemFutureMonth
import com.example.model.resolveRendicionYearFromIso
import com.example.model.sortBitacoraSegments
import com.example.model.ConsumableDailyDraftInput
import com.example.model.ConsumableList
import com.example.model.ConsumableListLineItem
import com.example.model.ConsumablePromotionResult
import com.example.model.ConsumableTemplate
import com.example.model.ConsumableTemplateItem
import com.example.model.ConsumableUsageEntry
import com.example.model.CrewMember
import com.example.model.CustomAttendanceActivity
import com.example.model.DeletedTaskEntry
import com.example.model.InventoryArea
import com.example.model.InventoryBackupRecord
import com.example.model.InventoryBrand
import com.example.model.InventoryCategory
import com.example.model.InventoryCondition
import com.example.model.InventoryControlReason
import com.example.model.InventoryControlType
import com.example.model.InventoryDestinationType
import com.example.model.InventoryEgresoReason
import com.example.model.InventoryExcelImportReport
import com.example.model.InventoryExcelParseResult
import com.example.model.InventoryExcelRowIssue
import com.example.model.InventoryIngresoReason
import com.example.model.InventoryItem
import com.example.model.InventoryMovement
import com.example.model.InventoryMovementType
import com.example.model.InventoryRequest
import com.example.model.InventoryRequestLine
import com.example.model.InventoryRequestStatus
import com.example.model.InventoryUnit
import com.example.model.MemberProfile
import com.example.model.NewTaskSpec
import com.example.model.OvertimePolicy
import com.example.model.Project
import com.example.model.ProjectInventoryItem
import com.example.model.ProjectInventoryOrigin
import com.example.model.ProjectSummaryMetrics
import com.example.model.ProjectTask
import com.example.model.ProjectType
import com.example.model.TaskStage
import com.example.model.TaskVoiceNote
import com.example.model.UserAttendanceMarkingSetting
import com.example.model.WorkerProfile
import com.example.model.WorkerProjectAssignment
import com.example.model.CloudExpenseReceiptPhoto
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAdvanceStatus
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseAuthorizationStatus
import com.example.model.ExpenseCategory
import com.example.model.ExpenseDocumentType
import com.example.model.ExpenseReceiptPhoto
import com.example.model.ExpenseReport
import com.example.model.ExpenseReportItem
import com.example.model.ExpenseReportStatus
import com.example.model.ExpenseWallet
import com.example.model.ExpenseWalletTransaction
import com.example.model.ExpenseWalletTransactionType
import com.example.model.UserExpenseProfile
import com.example.model.WorkspaceAdminsConfig
import com.example.model.WorkspaceCodeCatalog
import com.example.model.WorkspaceExpenseSettings
import com.example.model.buildAdvanceChainEmails
import com.example.model.currentTodayDateKey
import com.example.model.deduplicateExpenseAuthorizations
import com.example.model.attendanceDocId
import com.example.model.attendanceMemberKeyId
import com.example.model.calculateHoistPercent
import com.example.model.calculateStagesProgress
import com.example.model.computeProjectSummary
import com.example.model.formatInventoryQuantity
import com.example.model.isOfficialBodegueroMember
import com.example.model.isStandaloneAttendanceProjectId
import com.example.model.normalizeConsumableAssignedStages
import com.example.model.normalizePersonNameForDedup
import com.example.model.normalizeTaskStagesForSave
import com.example.model.normalizeTimeHhMm
import com.example.model.normalizeUserCode
import com.example.model.resolveWorkerProfileForIdentity
import com.example.model.sanitizeIsoDateKey
import com.example.model.STANDALONE_BODEGA_PROJECT_ID
import com.example.model.STANDALONE_OFICINA_PROJECT_ID
import com.example.model.workerProfileDocId
import com.google.android.gms.tasks.Task
import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.snapshots
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

import com.example.model.ApprovalResolutionStatus

data class ApprovedAttendanceOutcome(
  val upsertedRecords: List<AttendanceRecord> = emptyList(),
  val deletedRecord: AttendanceRecord? = null,
  val status: ApprovalResolutionStatus = ApprovalResolutionStatus.RESOLVED,
  val resolvedByEmail: String = "",
  val resolvedByName: String = "",
  val existingStatusLabel: String = "",
)

data class RejectAttendanceOutcome(
  val status: ApprovalResolutionStatus = ApprovalResolutionStatus.RESOLVED,
  val resolvedByEmail: String = "",
  val resolvedByName: String = "",
  val existingStatusLabel: String = "",
)

class TurbineWorkRepository(
  private val db: FirebaseFirestore,
  private val auth: FirebaseAuth = Firebase.auth,
) {
  constructor(context: Context) : this(
    FirebaseFirestore.getInstance(
      context.applicationContext.getString(R.string.firestore_database_id)
    )
  )

  private var lastSyncedWorkerPhotoKey: String? = null

  private fun isDeviceOnline(): Boolean = runCatching {
    val cm = db.app.applicationContext.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
      ?: return@runCatching true
    val network = cm.activeNetwork ?: return@runCatching false
    val caps = cm.getNetworkCapabilities(network) ?: return@runCatching false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
      (
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) ||
          caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) ||
          caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) ||
          caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
        )
  }.getOrDefault(true)

  fun isDeviceOnlineNow(): Boolean = isDeviceOnline()

  fun isTransientOfflineException(error: Throwable): Boolean = isOfflineFirestoreError(error)

  private fun isOfflineFirestoreError(error: Throwable): Boolean {
    var cursor: Throwable? = error
    while (cursor != null) {
      if (cursor is FirebaseFirestoreException) {
        when (cursor.code) {
          FirebaseFirestoreException.Code.UNAVAILABLE,
          FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
          FirebaseFirestoreException.Code.ABORTED -> return true
          else -> Unit
        }
      }
      val msg = cursor.message.orEmpty().lowercase(Locale.ROOT)
      if (
        msg.contains("offline") ||
        msg.contains("unavailable") ||
        msg.contains("failed to get document") ||
        msg.contains("network")
      ) {
        return true
      }
      cursor = cursor.cause
    }
    return false
  }

  private suspend fun getDocumentCacheFirstOrNull(
    docRef: DocumentReference,
    serverTimeoutMs: Long = 1500L,
  ): DocumentSnapshot? {
    val cached = runCatching { docRef.get(Source.CACHE).await() }.getOrNull()
    if (cached != null && cached.exists()) return cached
    if (!isDeviceOnline()) return null
    return runCatching {
      withTimeoutOrNull(serverTimeoutMs) { docRef.get(Source.DEFAULT).await() }
    }.getOrNull()
  }

  private suspend fun getDocumentsCacheFirst(
    query: Query,
    serverTimeoutMs: Long = 1500L,
  ): List<DocumentSnapshot> {
    if (isDeviceOnline()) {
      val live = runCatching {
        withTimeoutOrNull(serverTimeoutMs) { query.get(Source.DEFAULT).await().documents }
      }.getOrNull()
      if (live != null) return live
    }
    return runCatching { query.get(Source.CACHE).await().documents }.getOrDefault(emptyList())
  }

  private suspend fun <T> Task<T>.awaitQueued(timeoutMs: Long = 1500L) {
    if (!isDeviceOnline()) {
      try {
        withTimeoutOrNull(250L) { await() }
      } catch (e: CancellationException) {
        throw e
      } catch (e: Exception) {
        if (!isOfflineFirestoreError(e)) throw e
      }
      return
    }
    try {
      withTimeoutOrNull(timeoutMs) { await() }
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      if (!isOfflineFirestoreError(e)) throw e
    }
  }

  private fun requireUserId(): String =
    auth.currentUser?.uid
      ?: throw IllegalStateException("Debes iniciar sesión con Google para continuar.")

  private fun requireUserEmail(): String =
    auth.currentUser?.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
      ?: throw IllegalStateException("Tu cuenta de Google no tiene un correo verificado.")

  private fun currentUserProfile(role: CollaboratorRole): MemberProfile {
    val user = auth.currentUser
    val email = user?.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
    val name = user?.displayName?.trim().orEmpty()
    val photo = user?.photoUrl?.toString().orEmpty()
    return MemberProfile(
      email = email,
      displayName = name,
      photoUrl = photo,
      role = role.name,
    )
  }

  private fun projectsCollection() = db.collection("projects")
  private fun tasksCollection(projectId: String) = projectsCollection().document(projectId).collection("tasks")
  private fun taskVoiceNotesCollection(projectId: String, taskId: String) =
    tasksCollection(projectId).document(taskId).collection("voiceNotes")
  private fun standaloneAttendanceCollection() = db.collection("standaloneAttendance")
  private fun standaloneApprovalsCollection() = db.collection("standaloneApprovals")
  private fun standaloneAttendanceEventsCollection() = db.collection("standaloneAttendanceEvents")
  private fun workspaceConfigCollection() = db.collection("workspaceConfig")
  private fun attendanceCollection(projectId: String) =
    if (isStandaloneAttendanceProjectId(projectId)) standaloneAttendanceCollection()
    else projectsCollection().document(projectId).collection("attendance")
  private fun attendanceEventsCollection(projectId: String) =
    if (isStandaloneAttendanceProjectId(projectId)) standaloneAttendanceEventsCollection()
    else projectsCollection().document(projectId).collection("attendanceEvents")
  private fun crewsCollection(projectId: String) = projectsCollection().document(projectId).collection("crews")
  private fun approvalsCollection(projectId: String) =
    if (isStandaloneAttendanceProjectId(projectId)) standaloneApprovalsCollection()
    else projectsCollection().document(projectId).collection("approvalRequests")
  private fun workerProfilesCollection() = db.collection("workerProfiles")
  private fun inventoryItemsCollection() = db.collection("inventoryItems")
  private fun inventoryBackupsCollection() = db.collection("inventoryBackups")
  private fun inventoryBrandsCollection() = db.collection("inventoryBrands")
  private fun inventoryMovementsCollection() = db.collection("inventoryMovements")
  private fun inventoryRequestsCollection() = db.collection("inventoryRequests")
  private fun projectInventoryCollection(projectId: String) = projectsCollection().document(projectId).collection("projectInventory")
  private fun consumableListsCollection(projectId: String) = projectsCollection().document(projectId).collection("consumableLists")
  private fun consumableTemplatesCollection() = db.collection("consumableTemplates")
  private fun backupsCollection(uid: String) = db.collection("users").document(uid).collection("backups")

  fun observeProjects(userId: String, userEmail: String): Flow<List<Project>> = flow {
    val uid = userId.takeIf { it.isNotBlank() } ?: requireUserId()
    val emailLower = userEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: requireUserEmail()
    val path = "projects"
    emitAll(
      projectsCollection()
        .whereArrayContains("memberEmails", emailLower)
        .snapshots()
        .map { snapshot ->
          snapshot
            .toObjects(Project::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, uid)
          throw error
        }
    )
  }

  fun observeProject(userId: String, projectId: String): Flow<Project?> = flow {
    val uid = userId.takeIf { it.isNotBlank() } ?: requireUserId()
    val path = "projects/$projectId"
    emitAll(
      projectsCollection()
        .document(projectId)
        .snapshots()
        .map { snapshot ->
          if (snapshot.exists()) {
            snapshot.toObject(Project::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          } else {
            null
          }
        }
        .catch { error ->
          logFlowError(error, OperationType.GET, path, uid)
          throw error
        }
    )
  }

  fun observeTasks(userId: String, userEmail: String, projectId: String): Flow<List<ProjectTask>> = flow {
    val uid = userId.takeIf { it.isNotBlank() } ?: requireUserId()
    val emailLower = userEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: requireUserEmail()
    val path = "projects/$projectId/tasks"
    emitAll(
      tasksCollection(projectId)
        .whereArrayContains("memberEmails", emailLower)
        .snapshots(MetadataChanges.INCLUDE)
        .map { snapshot ->
          snapshot.documents
            .mapNotNull { doc ->
              doc.toObject(ProjectTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
            }
            .sortedWith(compareBy<ProjectTask> { it.sortOrder }.thenBy { it.title })
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, uid)
          throw error
        }
    )
  }

  fun observeProjectTaskVoiceNotes(
    userId: String,
    userEmail: String,
    projectId: String,
    tasks: List<ProjectTask>,
  ): Flow<Map<String, List<TaskVoiceNote>>> = flow {
    val uid = userId.takeIf { it.isNotBlank() } ?: requireUserId()
    val emailLower = userEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: requireUserEmail()
    val activeTaskIds = tasks.filter { !it.deleted && it.id.isNotBlank() }.map { it.id }.distinct()
    if (projectId.isBlank() || activeTaskIds.isEmpty()) {
      emit(emptyMap())
      return@flow
    }
    val taskFlows = activeTaskIds.map { taskId ->
      val path = "projects/$projectId/tasks/$taskId/voiceNotes"
      taskVoiceNotesCollection(projectId, taskId)
        .snapshots(MetadataChanges.INCLUDE)
        .map { snapshot ->
          val list = snapshot.documents
            .mapNotNull { doc ->
              doc.toObject(TaskVoiceNote::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
            }
            .filter { !it.deleted }
            .sortedByDescending { it.createdAtMillis }
          taskId to list
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, uid)
          emit(taskId to emptyList())
        }
    }
    emitAll(combine(taskFlows) { pairs -> pairs.toMap() })
  }

  fun observeBackups(userId: String): Flow<List<BackupRecord>> = flow {
    val uid = userId.takeIf { it.isNotBlank() } ?: requireUserId()
    val path = "users/$uid/backups"
    emitAll(
      backupsCollection(uid)
        .snapshots()
        .map { snapshot ->
          snapshot
            .toObjects(BackupRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedByDescending { it.createdAtMillis }
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, uid)
          throw error
        }
    )
  }

  private fun collectWorkspacePlatinumAdmins(
    projects: List<Project>,
    fichas: List<WorkerProfile> = emptyList(),
  ): List<String> {
    val out = LinkedHashSet<String>()
    projects.filter { !it.deleted }.forEach { proj ->
      proj.ownerEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let { out.add(it) }
      proj.resolvedAdminEmails().forEach { em ->
        val clean = em.trim().lowercase(Locale.ROOT)
        if (clean.isNotBlank() && proj.adminTierForEmail(clean) == AdminTier.PLATINUM) {
          out.add(clean)
        }
      }
      proj.adminTiers.forEach { (email, rawTier) ->
        val clean = email.trim().lowercase(Locale.ROOT)
        if (clean.isNotBlank() && AdminTier.fromRaw(rawTier) == AdminTier.PLATINUM) {
          out.add(clean)
        }
      }
    }
    fichas.forEach { wp ->
      val clean = wp.normalizedEmail
      if (clean.isNotBlank() && wp.resolvedRole.isAdminRole && wp.resolvedAdminTier == AdminTier.PLATINUM) {
        out.add(clean)
      }
    }
    return out.toList().take(30)
  }

  private fun collectWorkspaceBodegueros(
    projects: List<Project>,
    fichas: List<WorkerProfile> = emptyList(),
  ): List<String> {
    val out = LinkedHashSet<String>()
    projects.filter { !it.deleted }.forEach { proj ->
      proj.bodegueroEmails.forEach { em ->
        val clean = em.trim().lowercase(Locale.ROOT)
        if (clean.contains("@")) out.add(clean)
      }
      proj.memberProfiles.forEach { mp ->
        val clean = mp.email.trim().lowercase(Locale.ROOT)
        if (clean.contains("@") && CollaboratorRole.fromRaw(mp.role) == CollaboratorRole.BODEGUERO) {
          out.add(clean)
        }
      }
    }
    fichas.forEach { wp ->
      val clean = wp.normalizedEmail
      if (clean.contains("@") && (wp.resolvedRole == CollaboratorRole.BODEGUERO || wp.temporaryWarehouseKeeper)) {
        out.add(clean)
      }
    }
    return out.toList().sorted().take(60)
  }

  private fun computeViewerEmailsForProfile(
    targetEmail: String,
    projects: List<Project>,
    adminEmails: List<String>,
    existingViewerEmails: List<String> = emptyList(),
  ): List<String> {
    val out = LinkedHashSet<String>()
    targetEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let { out.add(it) }
    adminEmails.forEach { em ->
      em.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let { out.add(it) }
    }
    projects.filter { !it.deleted }.forEach { proj ->
      proj.ownerEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let { out.add(it) }
      proj.memberEmails.forEach { em ->
        em.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let { out.add(it) }
      }
      proj.resolvedAdminEmails().forEach { em ->
        em.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let { out.add(it) }
      }
    }
    existingViewerEmails.forEach { em ->
      em.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() }?.let { out.add(it) }
    }
    return out.toList().take(100)
  }

  fun observeWorkerProfiles(
    userEmail: String,
    includeAdminManaged: Boolean = true,
  ): Flow<List<WorkerProfile>> = flow {
    val uid = auth.currentUser?.uid
    val cleanEmail = userEmail.trim().lowercase(Locale.ROOT)
    if (uid == null || cleanEmail.isBlank()) {
      emit(emptyList())
      return@flow
    }
    @Suppress("UNUSED_VARIABLE")
    val unusedFlag = includeAdminManaged
    val path = "workerProfiles"
    val selfDocId = workerProfileDocId(cleanEmail)

    val selfDocFlow: Flow<WorkerProfile?> = workerProfilesCollection()
      .document(selfDocId)
      .snapshots()
      .map { snap -> snap.toObject(WorkerProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
      .catch { error ->
        logFlowError(error, OperationType.GET, "$path/$selfDocId", uid)
        emit(null)
      }

    val byEmailFlow: Flow<List<WorkerProfile>> = workerProfilesCollection()
      .whereEqualTo("email", cleanEmail)
      .snapshots()
      .map { snap -> snap.toObjects(WorkerProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }

    val byViewerFlow: Flow<List<WorkerProfile>> = workerProfilesCollection()
      .whereArrayContains("viewerEmails", cleanEmail)
      .snapshots()
      .map { snap -> snap.toObjects(WorkerProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }

    val byAdminFlow: Flow<List<WorkerProfile>> = workerProfilesCollection()
      .whereArrayContains("adminEmails", cleanEmail)
      .snapshots()
      .map { snap -> snap.toObjects(WorkerProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }

    val allFlow: Flow<List<WorkerProfile>> = workerProfilesCollection()
      .snapshots()
      .map { snap -> snap.toObjects(WorkerProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }

    emitAll(
      combine(selfDocFlow, byEmailFlow, byViewerFlow, byAdminFlow, allFlow) { selfDoc, byEmail, byViewer, byAdmin, byAll ->
        val mergedByEmail = linkedMapOf<String, WorkerProfile>()
        val candidates = buildList {
          if (selfDoc != null) add(selfDoc)
          addAll(byEmail)
          addAll(byViewer)
          addAll(byAdmin)
          addAll(byAll)
        }
        candidates.forEach { wp ->
          val email = wp.normalizedEmail
          if (email.isBlank() || !email.contains("@")) return@forEach
          val canonicalId = workerProfileDocId(email)
          val existing = mergedByEmail[email]
          if (existing == null ||
            (existing.id.isBlank() && wp.id.isNotBlank()) ||
            (existing.id != canonicalId && wp.id == canonicalId) ||
            (existing.displayName.isBlank() && wp.displayName.isNotBlank())
          ) {
            mergedByEmail[email] = wp
          }
        }
        mergedByEmail.values.sortedBy { it.bestDisplayName().lowercase(Locale.ROOT) }
      }
    )
  }

  suspend fun upsertWorkerProfile(
    profile: WorkerProfile,
    adminProjects: List<Project>,
    assignedProjectIds: Set<String>? = null,
    previousEmail: String = "",
    knownFichas: List<WorkerProfile> = emptyList(),
  ): Result<String> {
    val path = "workerProfiles"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val eligibleAdminProjects = adminProjects.filter { !it.deleted && it.isAdmin(actorEmail, uid) }
      require(eligibleAdminProjects.isNotEmpty()) {
        "Solo un Administrativo de un proyecto puede crear o modificar fichas de perfil."
      }
      val cleanAssignedIds = assignedProjectIds
        ?.filter { id -> eligibleAdminProjects.any { it.id == id } }
        ?.toSet()
      val preferredSourceId = profile.sourceProjectId
        .takeIf { id -> eligibleAdminProjects.any { it.id == id } }
        ?: cleanAssignedIds?.firstOrNull()
        ?: eligibleAdminProjects.first().id
      val sourceProject = eligibleAdminProjects.firstOrNull { it.id == preferredSourceId }
        ?: eligibleAdminProjects.first()

      val cleanEmail = profile.email.trim().lowercase(Locale.ROOT)
      require(cleanEmail.contains("@") && cleanEmail.length in 5..120) {
        "Ingresa un correo de Google válido para acoplar la ficha."
      }
      val cleanPrevEmail = previousEmail.trim().lowercase(Locale.ROOT)
      val isEmailMigration = cleanPrevEmail.contains("@") && cleanPrevEmail != cleanEmail

      val cleanName = profile.displayName.trim().take(100)
      require(cleanName.isNotEmpty()) {
        "El nombre del integrante es obligatorio."
      }
      val rawUserCode = profile.userCode.trim().take(30)
      val cleanNormCode = normalizeUserCode(rawUserCode)
      if (cleanNormCode.isNotBlank()) {
        val collidingFicha = knownFichas.firstOrNull { wp ->
          wp.normalizedUserCode == cleanNormCode &&
            wp.normalizedEmail != cleanEmail &&
            (cleanPrevEmail.isBlank() || wp.normalizedEmail != cleanPrevEmail) &&
            (profile.id.isBlank() || wp.id != profile.id)
        }
        require(collidingFicha == null) {
          "El código \"$rawUserCode\" ya está asignado a ${collidingFicha?.bestDisplayName()}."
        }
      }

      // Auto-resolve Google profile photo from project members or signed-in user when photo is blank
      val autoGooglePhoto = if (cleanEmail == actorEmail) {
        auth.currentUser?.photoUrl?.toString().orEmpty()
      } else {
        adminProjects
          .asSequence()
          .flatMap { it.memberProfiles.asSequence() }
          .firstOrNull { it.email.equals(cleanEmail, ignoreCase = true) && it.photoUrl.isNotBlank() }
          ?.photoUrl
          .orEmpty()
      }
      val cleanPhoto = profile.photoUrl.trim().ifBlank { autoGooglePhoto }.take(80_000)

      val docId = if (isEmailMigration) {
        workerProfileDocId(cleanEmail)
      } else {
        profile.id.trim().takeIf { it.isNotBlank() } ?: workerProfileDocId(cleanEmail)
      }
      val docRef = workerProfilesCollection().document(docId)
      val existingSnap = getDocumentCacheFirstOrNull(docRef)
      @Suppress("UNCHECKED_CAST")
      val existingAdminEmails = (existingSnap?.get("adminEmails") as? List<String>).orEmpty()
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
      @Suppress("UNCHECKED_CAST")
      val existingViewerEmails = (existingSnap?.get("viewerEmails") as? List<String>).orEmpty()
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }

      val targetRole = CollaboratorRole.fromRaw(profile.role).let {
        if (it == CollaboratorRole.OWNER) CollaboratorRole.ADMIN else it
      }
      val targetAdminTier = profile.resolvedAdminTier
      val workspacePlatinumAdmins = collectWorkspacePlatinumAdmins(adminProjects, knownFichas)
      val rawAdminEmails = (
        listOf(actorEmail) +
          workspacePlatinumAdmins +
          eligibleAdminProjects.flatMap { it.resolvedAdminEmails() } +
          existingAdminEmails +
          profile.adminEmails.map { it.trim().lowercase(Locale.ROOT) }
        )
        .filter { it.isNotBlank() }
      val mergedAdminEmails = (
        if (isEmailMigration) {
          rawAdminEmails.map { em ->
            if (em == cleanPrevEmail && targetRole.isAdminRole) cleanEmail else em
          }.filterNot { em ->
            em == cleanPrevEmail && !targetRole.isAdminRole
          }
        } else {
          rawAdminEmails
        }
        )
        .distinct()
        .take(30)
        .ifEmpty { listOf(actorEmail) }

      val cleanContractEndDate = sanitizeIsoDateKey(profile.contractEndDate)
      val cleanProjectAssignments = profile.projectAssignments
        .mapNotNull { entry ->
          val pid = entry.projectId.trim().take(128)
          if (pid.isBlank()) null
          else WorkerProjectAssignment(
            projectId = pid,
            startDate = sanitizeIsoDateKey(entry.startDate),
            endDate = sanitizeIsoDateKey(entry.endDate),
          )
        }
        .distinctBy { it.projectId }
        .take(40)
      val rawViewerEmails = computeViewerEmailsForProfile(
        targetEmail = cleanEmail,
        projects = adminProjects,
        adminEmails = mergedAdminEmails,
        existingViewerEmails = existingViewerEmails + profile.viewerEmails,
      )
      val mergedViewerEmails = (
        if (isEmailMigration) {
          replaceEmailInList(rawViewerEmails, cleanPrevEmail, cleanEmail, maxSize = 100)
        } else {
          rawViewerEmails
        }
        )
        .distinct()
        .take(100)

      var updatedProjectsAfterMigration = eligibleAdminProjects
      if (isEmailMigration) {
        updatedProjectsAfterMigration = performEmailMigrationPreProjectPasses(
          uid = uid,
          actorEmail = actorEmail,
          oldEmail = cleanPrevEmail,
          newEmail = cleanEmail,
          newDisplayName = cleanName,
          newUserCode = rawUserCode,
          oldProfileId = profile.id.trim(),
          newProfileDocId = docId,
          eligibleAdminProjects = eligibleAdminProjects,
        )
      }

      val isActorPlatinum = eligibleAdminProjects.any { proj ->
        proj.ownerId == uid ||
          proj.ownerEmail.equals(actorEmail, ignoreCase = true) ||
          proj.adminTierForEmail(actorEmail) == AdminTier.PLATINUM
      } || knownFichas.firstOrNull { it.normalizedEmail == actorEmail }?.let { wp ->
        wp.resolvedRole.isAdminRole && wp.resolvedAdminTier == AdminTier.PLATINUM
      } == true
      val existingCanApprove = existingSnap?.getBoolean("canApproveAttendance") ?: true
      val resolvedCanApproveForSave = when {
        !targetRole.isAdminRole || targetAdminTier == AdminTier.CORPORATE -> true
        isActorPlatinum -> profile.canApproveAttendance
        else -> existingCanApprove
      }

      if (existingSnap?.exists() != true) {
        val payload = mapOf(
          "ownerId" to uid,
          "sourceProjectId" to sourceProject.id,
          "adminEmails" to mergedAdminEmails,
          "viewerEmails" to mergedViewerEmails,
          "email" to cleanEmail,
          "displayName" to cleanName,
          "photoUrl" to cleanPhoto,
          "role" to targetRole.name,
          "adminTier" to targetAdminTier.name,
          "temporaryWarehouseKeeper" to profile.temporaryWarehouseKeeper,
          "canApproveAttendance" to resolvedCanApproveForSave,
          "userCode" to rawUserCode,
          "irataLevel" to profile.irataLevel.trim().take(40),
          "irataRenewalDate" to profile.irataRenewalDate.trim().take(32),
          "gwoCert" to profile.gwoCert.trim().take(80),
          "gwoRenewalDate" to profile.gwoRenewalDate.trim().take(32),
          "driverLicense" to profile.driverLicense.trim().take(40),
          "contractEndDate" to cleanContractEndDate,
          "projectAssignments" to cleanProjectAssignments.map { it.toMap() },
          "notes" to profile.notes.trim().take(200),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.set(payload).awaitQueued()
      } else {
        val updates = mapOf(
          "sourceProjectId" to sourceProject.id,
          "adminEmails" to mergedAdminEmails,
          "viewerEmails" to mergedViewerEmails,
          "email" to cleanEmail,
          "displayName" to cleanName,
          "photoUrl" to cleanPhoto,
          "role" to targetRole.name,
          "adminTier" to targetAdminTier.name,
          "temporaryWarehouseKeeper" to profile.temporaryWarehouseKeeper,
          "canApproveAttendance" to resolvedCanApproveForSave,
          "userCode" to rawUserCode,
          "irataLevel" to profile.irataLevel.trim().take(40),
          "irataRenewalDate" to profile.irataRenewalDate.trim().take(32),
          "gwoCert" to profile.gwoCert.trim().take(80),
          "gwoRenewalDate" to profile.gwoRenewalDate.trim().take(32),
          "driverLicense" to profile.driverLicense.trim().take(40),
          "contractEndDate" to cleanContractEndDate,
          "projectAssignments" to cleanProjectAssignments.map { it.toMap() },
          "notes" to profile.notes.trim().take(200),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.update(updates).awaitQueued()
      }

      if (isEmailMigration) {
        val oldWpIdToDelete = profile.id.trim().takeIf { it.isNotBlank() && it != docId }
          ?: workerProfileDocId(cleanPrevEmail).takeIf { it != docId }
        if (!oldWpIdToDelete.isNullOrBlank()) {
          runCatching { workerProfilesCollection().document(oldWpIdToDelete).delete().await() }
        }
        performEmailMigrationProjectPasses(
          uid = uid,
          actorEmail = actorEmail,
          oldEmail = cleanPrevEmail,
          newEmail = cleanEmail,
          newDisplayName = cleanName,
          newUserCode = rawUserCode,
          projects = updatedProjectsAfterMigration,
        )
      } else {
        propagateWorkerIdentityUpdates(
          actorEmail = actorEmail,
          targetEmail = cleanEmail,
          newDisplayName = cleanName,
          newUserCode = rawUserCode,
          projects = eligibleAdminProjects,
        )
      }

      // Refresh adminProjects snapshot in memory if email was migrated before team-sync
      val effectiveSyncProjects = if (isEmailMigration) {
        updatedProjectsAfterMigration.map { proj -> replaceEmailInProjectModel(proj, uid, cleanPrevEmail, cleanEmail, cleanName) }
      } else {
        eligibleAdminProjects
      }

      // Sync membership, role, tier, displayName, photoUrl and crewRoster onto assigned/existing admin projects
      val safeProjectPhoto = if (cleanPhoto.startsWith("https://", ignoreCase = true) && cleanPhoto.length <= 500) {
        cleanPhoto
      } else {
        ""
      }
      val projectsToSync = effectiveSyncProjects.filter { proj ->
        val isMember = proj.memberEmails.any { it.equals(cleanEmail, ignoreCase = true) }
        val isExplicit = cleanAssignedIds?.contains(proj.id) == true
        if (cleanAssignedIds == null) isMember else isExplicit
      }
      val projectsToUnassign = if (cleanAssignedIds != null) {
        effectiveSyncProjects.filter { proj ->
          val isMember = proj.memberEmails.any { it.equals(cleanEmail, ignoreCase = true) }
          val isProjOwner = cleanEmail.equals(proj.ownerEmail, ignoreCase = true)
          isMember && !cleanAssignedIds.contains(proj.id) && !isProjOwner && !cleanEmail.equals(actorEmail, ignoreCase = true)
        }
      } else {
        emptyList()
      }

      projectsToSync.forEach { proj ->
        val isProjOwner = cleanEmail.equals(proj.ownerEmail, ignoreCase = true)
        val alreadyMember = proj.memberEmails.any { it.equals(cleanEmail, ignoreCase = true) }
        if (!alreadyMember && proj.memberEmails.size >= 30) {
          return@forEach
        }
        val effectiveProjRole = if (isProjOwner) CollaboratorRole.OWNER else targetRole
        val existingMember = proj.memberProfiles.firstOrNull { it.email.equals(cleanEmail, ignoreCase = true) }
        val resolvedPhotoForMember = safeProjectPhoto.ifBlank { existingMember?.photoUrl.orEmpty() }.take(500)
        val updatedMember = MemberProfile(
          email = cleanEmail,
          displayName = cleanName,
          photoUrl = resolvedPhotoForMember,
          role = effectiveProjRole.name,
        )
        val updatedProfiles = proj.memberProfiles
          .filterNot { it.email.equals(cleanEmail, ignoreCase = true) } + updatedMember
        val updatedCrewRoster = (
          proj.crewRoster.filterNot { it.normalizedEmail == cleanEmail } +
            CrewMember(email = cleanEmail, displayName = cleanName, userCode = rawUserCode)
          ).take(60)

        val newMembers = if (alreadyMember) {
          proj.memberEmails
        } else {
          (proj.memberEmails + cleanEmail).distinct().take(30)
        }
        val newEditors = if (effectiveProjRole.canEditContent) {
          (proj.editorEmails + cleanEmail).distinct()
        } else {
          proj.editorEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
        }
        val newSupervisors = if (effectiveProjRole == CollaboratorRole.SUPERVISOR) {
          (proj.supervisorEmails + cleanEmail).distinct()
        } else {
          proj.supervisorEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
        }
        val newBodegueros = if (effectiveProjRole == CollaboratorRole.BODEGUERO) {
          (proj.bodegueroEmails + cleanEmail).distinct()
        } else {
          proj.bodegueroEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
        }
        val baseAdmins = proj.resolvedAdminEmails()
        val newAdmins = if (effectiveProjRole.isAdminRole) {
          (baseAdmins + cleanEmail).distinct()
        } else {
          baseAdmins.filterNot { it.equals(cleanEmail, ignoreCase = true) }
        }
        val newAdminTiers = proj.adminTiers.toMutableMap().apply {
          val ownerLower = proj.ownerEmail.trim().lowercase(Locale.ROOT)
          if (ownerLower.isNotBlank() && !containsKey(ownerLower)) {
            put(ownerLower, AdminTier.PLATINUM.name)
          }
          if (isProjOwner) {
            put(cleanEmail, AdminTier.PLATINUM.name)
          } else if (effectiveProjRole.isAdminRole) {
            put(cleanEmail, targetAdminTier.name)
          } else {
            remove(cleanEmail)
          }
        }

        runCatching {
          commitTeamChange(
            projectId = proj.id,
            memberEmails = newMembers,
            editorEmails = newEditors,
            bodegueroEmails = newBodegueros,
            supervisorEmails = newSupervisors,
            adminEmails = newAdmins,
            adminTiers = newAdminTiers,
            memberProfiles = updatedProfiles,
            crewRoster = updatedCrewRoster,
            skipWorkerProfileSync = true,
          )
        }
      }

      projectsToUnassign.forEach { proj ->
        val emailsToRemove = buildSet {
          add(cleanEmail)
          if (isEmailMigration && cleanPrevEmail.isNotBlank()) add(cleanPrevEmail)
        }
        runCatching {
          commitTeamChange(
            projectId = proj.id,
            memberEmails = proj.memberEmails.filterNot { it.trim().lowercase(Locale.ROOT) in emailsToRemove },
            editorEmails = proj.editorEmails.filterNot { it.trim().lowercase(Locale.ROOT) in emailsToRemove },
            bodegueroEmails = proj.bodegueroEmails.filterNot { it.trim().lowercase(Locale.ROOT) in emailsToRemove },
            supervisorEmails = proj.supervisorEmails.filterNot { it.trim().lowercase(Locale.ROOT) in emailsToRemove },
            adminEmails = proj.resolvedAdminEmails().filterNot { it.trim().lowercase(Locale.ROOT) in emailsToRemove },
            adminTiers = proj.adminTiers.filterKeys { it.trim().lowercase(Locale.ROOT) !in emailsToRemove },
            memberProfiles = proj.memberProfiles.filterNot { it.email.trim().lowercase(Locale.ROOT) in emailsToRemove },
            crewRoster = proj.crewRoster.filterNot { it.normalizedEmail in emailsToRemove },
            skipWorkerProfileSync = true,
          )
        }
      }

      val savedFichaSnapshot = profile.copy(
        id = docId,
        sourceProjectId = sourceProject.id,
        adminEmails = mergedAdminEmails,
        viewerEmails = mergedViewerEmails,
        email = cleanEmail,
        displayName = cleanName,
        photoUrl = cleanPhoto,
        role = targetRole.name,
        adminTier = targetAdminTier.name,
        temporaryWarehouseKeeper = profile.temporaryWarehouseKeeper,
        canApproveAttendance = resolvedCanApproveForSave,
        userCode = rawUserCode,
        contractEndDate = cleanContractEndDate,
        projectAssignments = cleanProjectAssignments,
      )
      val mergedFichasForAdminsSync = knownFichas
        .filterNot { wp ->
          wp.id == docId ||
            wp.normalizedEmail == cleanEmail ||
            (isEmailMigration && cleanPrevEmail.isNotBlank() && wp.normalizedEmail == cleanPrevEmail)
        } + savedFichaSnapshot
      lastSyncedWorkspaceAdminsSignature = null
      runCatching {
        syncWorkspaceAdminsConfig(effectiveSyncProjects, mergedFichasForAdminsSync)
      }

      Result.success(docId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  private val cleanedProjectOrphanSignature = mutableMapOf<String, String>()

  suspend fun syncAdminFichasAccess(
    adminProjects: List<Project>,
    currentFichas: List<WorkerProfile>,
  ) {
    val uid = auth.currentUser?.uid ?: return
    val actorEmail = auth.currentUser?.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return
    if (currentFichas.isEmpty()) return
    val eligibleAdminProjects = adminProjects.filter { !it.deleted && it.isAdmin(actorEmail, uid) }
    if (eligibleAdminProjects.isEmpty()) return

    syncWorkspaceAdminsConfig(adminProjects, currentFichas)

    val workspacePlatinumAdmins = collectWorkspacePlatinumAdmins(adminProjects, currentFichas)
    val expectedAdmins = (listOf(actorEmail) + workspacePlatinumAdmins + eligibleAdminProjects.flatMap { it.resolvedAdminEmails() })
      .map { it.trim().lowercase(Locale.ROOT) }
      .filter { it.isNotBlank() }
      .distinct()
      .take(30)
    val baseViewerEmails = computeViewerEmailsForProfile(
      targetEmail = "",
      projects = adminProjects,
      adminEmails = expectedAdmins,
    )

    val fallbackProjectId = eligibleAdminProjects.first().id
    val adminProjectIds = eligibleAdminProjects.map { it.id }.toSet()

    currentFichas.forEach { wp ->
      if (wp.id.isBlank()) return@forEach
      val currentAdmins = wp.adminEmails.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }
      if (actorEmail !in currentAdmins && wp.sourceProjectId !in adminProjectIds) return@forEach
      val currentAdminSet = currentAdmins.toSet()
      val missingAdmin = expectedAdmins.any { it !in currentAdminSet }
      val expectedViewersForWp = (
        listOf(wp.normalizedEmail).filter { it.isNotBlank() } +
          baseViewerEmails
        ).distinct().take(100)
      val currentViewerSet = wp.viewerEmails.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.toSet()
      val missingViewer = expectedViewersForWp.any { it !in currentViewerSet }
      val validSourceId = if (wp.sourceProjectId in adminProjectIds) wp.sourceProjectId else fallbackProjectId
      if (!missingAdmin && !missingViewer && validSourceId == wp.sourceProjectId) return@forEach
      val mergedAdmins = (currentAdmins + expectedAdmins).distinct().take(30)
      val mergedViewers = (wp.viewerEmails.map { it.trim().lowercase(Locale.ROOT) } + expectedViewersForWp)
        .filter { it.isNotBlank() }
        .distinct()
        .take(100)
      runCatching {
        workerProfilesCollection().document(wp.id).update(
          mapOf(
            "sourceProjectId" to validSourceId,
            "adminEmails" to mergedAdmins,
            "viewerEmails" to mergedViewers,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      }
    }

    // Auto-clean stale pre-migration orphan emails left on managed projects when their displayName
    // uniquely matches a current active ficha under a different canonical email.
    val fichasByEmail = currentFichas
      .filter { it.normalizedEmail.contains("@") }
      .associateBy { it.normalizedEmail }
    val uniqueFichaByNormName = currentFichas
      .filter { it.normalizedEmail.contains("@") && it.bestDisplayName().isNotBlank() }
      .groupBy { normalizePersonNameForDedup(it.bestDisplayName()) }
      .filterKeys { it.isNotBlank() }
      .mapValues { (_, list) -> list.singleOrNull() }
      .filterValues { it != null }
      .mapValues { (_, wp) -> wp!! }

    if (fichasByEmail.isEmpty() || uniqueFichaByNormName.isEmpty()) return

    eligibleAdminProjects.forEach { proj ->
      val ownerLower = proj.ownerEmail.trim().lowercase(Locale.ROOT)
      val allEmailsInProj = (
        proj.memberEmails +
          proj.editorEmails +
          proj.supervisorEmails +
          proj.bodegueroEmails +
          proj.resolvedAdminEmails() +
          proj.adminTiers.keys +
          proj.memberProfiles.map { it.email } +
          proj.crewRoster.map { it.normalizedEmail }
        )
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.contains("@") }
        .distinct()

      val orphanMap = linkedMapOf<String, WorkerProfile>()
      allEmailsInProj.forEach { em ->
        if (em in fichasByEmail || em == ownerLower || em == actorEmail) return@forEach
        val candidateName = proj.memberProfiles.firstOrNull { it.email.equals(em, ignoreCase = true) }?.displayName?.trim()
          ?.ifBlank { null }
          ?: proj.crewRoster.firstOrNull { it.normalizedEmail == em }?.displayName?.trim()?.ifBlank { null }
          ?: ""
        val normName = normalizePersonNameForDedup(candidateName)
        if (normName.isBlank()) return@forEach
        val canonicalFicha = uniqueFichaByNormName[normName] ?: return@forEach
        if (canonicalFicha.normalizedEmail != em) {
          orphanMap[em] = canonicalFicha
        }
      }
      if (orphanMap.isEmpty()) return@forEach

      val signature = orphanMap.entries.sortedBy { it.key }.joinToString("|") { "${it.key}->${it.value.normalizedEmail}" }
      if (cleanedProjectOrphanSignature[proj.id] == signature) return@forEach
      cleanedProjectOrphanSignature[proj.id] = signature

      var reconciledProj = proj
      orphanMap.forEach { (oldOrphan, canonicalWp) ->
        reconciledProj = replaceEmailInProjectModel(
          proj = reconciledProj,
          uid = uid,
          oldEmail = oldOrphan,
          newEmail = canonicalWp.normalizedEmail,
          newDisplayName = canonicalWp.bestDisplayName(),
        )
      }
      runCatching {
        commitTeamChange(
          projectId = proj.id,
          memberEmails = reconciledProj.memberEmails,
          editorEmails = reconciledProj.editorEmails,
          bodegueroEmails = reconciledProj.bodegueroEmails,
          supervisorEmails = reconciledProj.supervisorEmails,
          adminEmails = reconciledProj.resolvedAdminEmails(),
          adminTiers = reconciledProj.adminTiers,
          memberProfiles = reconciledProj.memberProfiles,
          crewRoster = reconciledProj.crewRoster,
          skipWorkerProfileSync = true,
        )
      }
    }
  }

  suspend fun syncCurrentUserGooglePhotoInWorkerProfile(fichas: List<WorkerProfile>) {
    val user = auth.currentUser ?: return
    val emailLower = user.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return
    val googlePhoto = user.photoUrl?.toString()?.trim().orEmpty().take(500)
    if (googlePhoto.isBlank()) return

    val selfFicha = fichas.firstOrNull { it.normalizedEmail == emailLower && it.id.isNotBlank() } ?: return
    val existingPhoto = selfFicha.photoUrl.trim()
    val shouldUpdate = existingPhoto.isBlank() ||
      (existingPhoto.startsWith("https://", ignoreCase = true) && existingPhoto != googlePhoto)
    if (!shouldUpdate) return

    val cacheKey = "${selfFicha.id}|$googlePhoto"
    if (lastSyncedWorkerPhotoKey == cacheKey) return
    lastSyncedWorkerPhotoKey = cacheKey

    runCatching {
      workerProfilesCollection().document(selfFicha.id).update(
        mapOf(
          "photoUrl" to googlePhoto,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
    }.onFailure { error ->
      lastSyncedWorkerPhotoKey = null
      handleFirestoreError(error, OperationType.UPDATE, "workerProfiles/${selfFicha.id}")
    }
  }

  suspend fun updateOwnWorkerProfilePhoto(
    existingProfile: WorkerProfile?,
    newPhotoUrl: String,
    memberProjects: List<Project>,
    fallbackDisplayName: String,
  ): Result<Unit> {
    val actorEmail = auth.currentUser?.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
      ?: return Result.failure(IllegalStateException("Tu cuenta de Google no tiene un correo verificado."))
    val path = existingProfile?.id?.takeIf { it.isNotBlank() }?.let { "workerProfiles/$it" } ?: "workerProfiles"
    return try {
      val uid = requireUserId()
      val googlePhoto = auth.currentUser?.photoUrl?.toString().orEmpty()
      val cleanPhoto = newPhotoUrl.trim().ifBlank { googlePhoto }.take(80_000)

      if (existingProfile != null && existingProfile.id.isNotBlank()) {
        workerProfilesCollection().document(existingProfile.id).update(
          mapOf(
            "photoUrl" to cleanPhoto,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      } else {
        val docId = workerProfileDocId(actorEmail)
        val docRef = workerProfilesCollection().document(docId)
        val snap = getDocumentCacheFirstOrNull(docRef)
        if (snap?.exists() == true) {
          docRef.update(
            mapOf(
              "photoUrl" to cleanPhoto,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          ).awaitQueued()
        } else {
          val activeProjects = memberProjects.filter { !it.deleted }
          val sourceProject = activeProjects.firstOrNull()
            ?: return Result.failure(IllegalStateException("Debes participar en al menos un proyecto o tener ficha creada para guardar tu foto."))
          val cleanName = fallbackDisplayName.trim()
            .ifBlank { auth.currentUser?.displayName?.trim().orEmpty() }
            .ifBlank { actorEmail.substringBefore("@") }
            .take(100)
          val adminEmails = (
            sourceProject.resolvedAdminEmails() +
              activeProjects.flatMap { it.resolvedAdminEmails() }
            )
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(30)
          val viewerEmails = computeViewerEmailsForProfile(
            targetEmail = actorEmail,
            projects = activeProjects,
            adminEmails = adminEmails,
          )
          val selfRole = sourceProject.roleFor(actorEmail, uid).let {
            if (it == CollaboratorRole.OWNER) CollaboratorRole.ADMIN else it
          }
          val selfTier = sourceProject.adminTierForEmail(actorEmail) ?: AdminTier.NORMAL
          val payload = mapOf(
            "ownerId" to uid,
            "sourceProjectId" to sourceProject.id,
            "adminEmails" to adminEmails,
            "viewerEmails" to viewerEmails,
            "email" to actorEmail,
            "displayName" to cleanName,
            "photoUrl" to cleanPhoto,
            "role" to selfRole.name,
            "adminTier" to selfTier.name,
            "userCode" to "",
            "irataLevel" to "",
            "irataRenewalDate" to "",
            "gwoCert" to "",
            "gwoRenewalDate" to "",
            "driverLicense" to "",
            "notes" to "",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          docRef.set(payload).awaitQueued()
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun updateOwnWorkerCertificationsAndLicense(
    existingProfile: WorkerProfile?,
    irataLevel: String,
    irataRenewalDate: String,
    gwoCert: String,
    gwoRenewalDate: String,
    driverLicense: String,
    memberProjects: List<Project>,
    fallbackDisplayName: String,
  ): Result<Unit> {
    val actorEmail = auth.currentUser?.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() }
      ?: return Result.failure(IllegalStateException("Tu cuenta de Google no tiene un correo verificado."))
    val path = existingProfile?.id?.takeIf { it.isNotBlank() }?.let { "workerProfiles/$it" } ?: "workerProfiles"
    return try {
      val uid = requireUserId()
      val cleanIrata = irataLevel.trim().take(40)
      val cleanIrataDate = irataRenewalDate.trim().take(32)
      val cleanGwo = gwoCert.trim().take(80)
      val cleanGwoDate = gwoRenewalDate.trim().take(32)
      val cleanLicense = driverLicense.trim().take(40)

      val patch = mapOf(
        "irataLevel" to cleanIrata,
        "irataRenewalDate" to cleanIrataDate,
        "gwoCert" to cleanGwo,
        "gwoRenewalDate" to cleanGwoDate,
        "driverLicense" to cleanLicense,
        "updatedAt" to FieldValue.serverTimestamp(),
      )

      if (existingProfile != null && existingProfile.id.isNotBlank()) {
        workerProfilesCollection().document(existingProfile.id).update(patch).awaitQueued()
      } else {
        val docId = workerProfileDocId(actorEmail)
        val docRef = workerProfilesCollection().document(docId)
        val snap = getDocumentCacheFirstOrNull(docRef)
        if (snap?.exists() == true) {
          docRef.update(patch).awaitQueued()
        } else {
          val activeProjects = memberProjects.filter { !it.deleted }
          val sourceProject = activeProjects.firstOrNull()
            ?: return Result.failure(IllegalStateException("Debes participar en al menos un proyecto o tener ficha creada para guardar tus certificaciones."))
          val cleanName = fallbackDisplayName.trim()
            .ifBlank { auth.currentUser?.displayName?.trim().orEmpty() }
            .ifBlank { actorEmail.substringBefore("@") }
            .take(100)
          val adminEmails = (
            sourceProject.resolvedAdminEmails() +
              activeProjects.flatMap { it.resolvedAdminEmails() }
            )
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(30)
          val viewerEmails = computeViewerEmailsForProfile(
            targetEmail = actorEmail,
            projects = activeProjects,
            adminEmails = adminEmails,
          )
          val selfRole = sourceProject.roleFor(actorEmail, uid).let {
            if (it == CollaboratorRole.OWNER || it.isAdminRole) CollaboratorRole.EDITOR else it
          }
          val googlePhoto = auth.currentUser?.photoUrl?.toString()?.trim().orEmpty().take(500)
          val payload = mapOf(
            "ownerId" to uid,
            "sourceProjectId" to sourceProject.id,
            "adminEmails" to adminEmails,
            "viewerEmails" to viewerEmails,
            "email" to actorEmail,
            "displayName" to cleanName,
            "photoUrl" to googlePhoto,
            "role" to selfRole.name,
            "adminTier" to AdminTier.NORMAL.name,
            "userCode" to "",
            "irataLevel" to cleanIrata,
            "irataRenewalDate" to cleanIrataDate,
            "gwoCert" to cleanGwo,
            "gwoRenewalDate" to cleanGwoDate,
            "driverLicense" to cleanLicense,
            "notes" to "",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          docRef.set(payload).awaitQueued()
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteWorkerProfile(profileId: String): Result<Unit> {
    val path = "workerProfiles/$profileId"
    return try {
      requireUserId()
      require(profileId.isNotBlank())
      workerProfilesCollection().document(profileId).delete().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  private fun replaceEmailInList(
    list: List<String>,
    oldEmail: String,
    newEmail: String,
    maxSize: Int = 30,
  ): List<String> = list
    .map { if (it.equals(oldEmail, ignoreCase = true)) newEmail else it.trim().lowercase(Locale.ROOT) }
    .filter { it.isNotBlank() }
    .distinct()
    .take(maxSize)

  private fun replaceEmailInProjectModel(
    proj: Project,
    uid: String,
    oldEmail: String,
    newEmail: String,
    newDisplayName: String,
  ): Project {
    val newOwnerEmail = if (proj.ownerId == uid && proj.ownerEmail.equals(oldEmail, ignoreCase = true)) {
      newEmail
    } else {
      proj.ownerEmail
    }
    val newMembers = replaceEmailInList(proj.memberEmails, oldEmail, newEmail)
    val newEditors = replaceEmailInList(proj.editorEmails, oldEmail, newEmail)
    val newBodegueros = replaceEmailInList(proj.bodegueroEmails, oldEmail, newEmail)
    val newSupervisors = replaceEmailInList(proj.supervisorEmails, oldEmail, newEmail)
    val newAdmins = replaceEmailInList(proj.resolvedAdminEmails(), oldEmail, newEmail)
    val newTiers = proj.adminTiers.entries.associate { (k, v) ->
      (if (k.equals(oldEmail, ignoreCase = true)) newEmail else k.trim().lowercase(Locale.ROOT)) to v
    }
    val newProfiles = proj.memberProfiles.map { mp ->
      if (mp.email.equals(oldEmail, ignoreCase = true)) {
        mp.copy(email = newEmail, displayName = newDisplayName.ifBlank { mp.displayName }.take(100))
      } else {
        mp
      }
    }.distinctBy { it.email.trim().lowercase(Locale.ROOT) }
    val newRoster = proj.crewRoster.map { cm ->
      if (cm.normalizedEmail == oldEmail) {
        CrewMember(
          email = newEmail,
          displayName = newDisplayName.ifBlank { cm.displayName }.take(100),
          userCode = cm.userCode,
        )
      } else {
        cm
      }
    }.distinctBy { it.normalizedEmail }.take(60)
    return proj.copy(
      ownerEmail = newOwnerEmail,
      memberEmails = newMembers,
      editorEmails = newEditors,
      bodegueroEmails = newBodegueros,
      supervisorEmails = newSupervisors,
      adminEmails = newAdmins,
      adminTiers = newTiers,
      memberProfiles = newProfiles,
      crewRoster = newRoster,
    )
  }

  private suspend fun migrateAttendanceRecordDoc(
    col: com.google.firebase.firestore.CollectionReference,
    oldRec: AttendanceRecord,
    newDocId: String,
    newEmail: String,
    newUserId: String,
    newUserName: String,
    oldEmail: String,
    parentMemberEmails: List<String>,
    parentEditorEmails: List<String>,
    parentBodegueroEmails: List<String>,
    parentSupervisorEmails: List<String>,
    parentAdminEmails: List<String>,
    parentAdminTiers: Map<String, String>? = null,
    isStandalone: Boolean,
    newUserCode: String = "",
  ) {
    val newDocRef = col.document(newDocId)
    val existingTarget = runCatching { newDocRef.get().await() }.getOrNull()
    val migratedMarkedByEmail = if (oldRec.markedByEmail.equals(oldEmail, ignoreCase = true)) {
      newEmail
    } else {
      oldRec.markedByEmail
    }
    val migratedMarkedByName = if (oldRec.markedByEmail.equals(oldEmail, ignoreCase = true) && newUserName.isNotBlank()) {
      newUserName
    } else {
      oldRec.markedByName
    }
    val resolvedCode = newUserCode.trim().ifBlank { oldRec.userCode.trim() }.take(30)
    if (existingTarget?.exists() != true) {
      val payload = buildMap<String, Any> {
        put("ownerId", oldRec.ownerId)
        put("userId", newUserId)
        put("userEmail", newEmail)
        put("userCode", resolvedCode)
        put("userName", newUserName.ifBlank { oldRec.userName }.take(100))
        if (migratedMarkedByEmail.isNotBlank()) put("markedByEmail", migratedMarkedByEmail)
        if (migratedMarkedByName.isNotBlank()) put("markedByName", migratedMarkedByName)
        if (oldRec.markedAtMillis > 0L) put("markedAtMillis", oldRec.markedAtMillis)
        put("projectId", oldRec.projectId)
        if (oldRec.projectCode.isNotBlank()) put("projectCode", oldRec.projectCode.take(30))
        put("projectName", oldRec.projectName.ifBlank { if (isStandalone) "Oficina" else "Proyecto" }.take(80))
        if (oldRec.workType.isNotBlank()) put("workType", oldRec.workType)
        put("modality", if (isStandalone) "NORMAL" else oldRec.resolvedModality.name)
        put("memberEmails", parentMemberEmails)
        put("editorEmails", parentEditorEmails)
        if (parentBodegueroEmails.isNotEmpty()) put("bodegueroEmails", parentBodegueroEmails)
        if (parentSupervisorEmails.isNotEmpty()) put("supervisorEmails", parentSupervisorEmails)
        if (parentAdminEmails.isNotEmpty()) put("adminEmails", parentAdminEmails)
        if (isStandalone && !parentAdminTiers.isNullOrEmpty()) put("adminTiers", parentAdminTiers)
        put("dateKey", oldRec.dateKey)
        put("displayDate", oldRec.displayDate.take(20))
        put("monthKey", oldRec.monthKey)
        put("entryTime", oldRec.entryTime)
        if (oldRec.lunchTime.isNotBlank()) put("lunchTime", oldRec.lunchTime.take(16))
        put("exitTime", oldRec.exitTime)
        oldRec.entryLat?.let { put("entryLat", it) }
        oldRec.entryLon?.let { put("entryLon", it) }
        oldRec.exitLat?.let { put("exitLat", it) }
        oldRec.exitLon?.let { put("exitLon", it) }
        put("holiday", oldRec.holiday)
        put("manualTime", oldRec.manualTime)
        if (oldRec.telegramEntryMessageId > 0L) put("telegramEntryMessageId", oldRec.telegramEntryMessageId)
        if (oldRec.telegramExitMessageId > 0L) put("telegramExitMessageId", oldRec.telegramExitMessageId)
        put("note", oldRec.note.take(150))
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }
      newDocRef.set(payload).await()
    } else {
      val updates = mutableMapOf<String, Any>(
        "userName" to newUserName.ifBlank { existingTarget.getString("userName").orEmpty() }.take(100),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      if (resolvedCode.isNotBlank()) {
        updates["userCode"] = resolvedCode
      }
      if (existingTarget.getString("entryTime").orEmpty().isBlank() && oldRec.entryTime.isNotBlank()) {
        updates["entryTime"] = oldRec.entryTime
      }
      if (existingTarget.getString("lunchTime").orEmpty().isBlank() && oldRec.lunchTime.isNotBlank()) {
        updates["lunchTime"] = oldRec.lunchTime.take(16)
      }
      if (existingTarget.getString("exitTime").orEmpty().isBlank() && oldRec.exitTime.isNotBlank()) {
        updates["exitTime"] = oldRec.exitTime
      }
      if (existingTarget.getString("note").orEmpty().isBlank() && oldRec.note.isNotBlank()) {
        updates["note"] = oldRec.note.take(150)
      }
      if (oldRec.holiday && existingTarget.getBoolean("holiday") != true) {
        updates["holiday"] = true
      }
      newDocRef.update(updates).await()
    }
    if (oldRec.id != newDocId && oldRec.id.isNotBlank()) {
      runCatching { col.document(oldRec.id).delete().await() }
    }
  }

  private suspend fun performEmailMigrationPreProjectPasses(
    uid: String,
    actorEmail: String,
    oldEmail: String,
    newEmail: String,
    newDisplayName: String,
    newUserCode: String = "",
    oldProfileId: String,
    newProfileDocId: String,
    eligibleAdminProjects: List<Project>,
  ): List<Project> {
    val migratedName = newDisplayName.trim().ifBlank { newEmail.substringBefore("@") }.take(100)
    val newUserId = if (newEmail == actorEmail) uid else attendanceMemberKeyId(newEmail)

    // Pass 1: Recreate per-project attendance docs belonging to oldEmail while parent project still authorizes actorEmail
    eligibleAdminProjects.forEach { proj ->
      runCatching {
        val col = attendanceCollection(proj.id)
        val records = col
          .whereArrayContains("memberEmails", actorEmail)
          .get()
          .await()
          .toObjects(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        records.filter { it.normalizedEmail == oldEmail }.forEach { oldRec ->
          val newDocId = attendanceDocId(newEmail, oldRec.dateKey)
          runCatching {
            migrateAttendanceRecordDoc(
              col = col,
              oldRec = oldRec,
              newDocId = newDocId,
              newEmail = newEmail,
              newUserId = newUserId,
              newUserName = migratedName,
              oldEmail = oldEmail,
              parentMemberEmails = proj.memberEmails,
              parentEditorEmails = proj.editorEmails,
              parentBodegueroEmails = proj.bodegueroEmails,
              parentSupervisorEmails = proj.supervisorEmails,
              parentAdminEmails = proj.resolvedAdminEmails(),
              isStandalone = false,
              newUserCode = newUserCode,
            )
          }
        }
      }
    }

    // Pass 2: Migrate standaloneAttendance & standaloneApprovals
    runCatching {
      val sAttSnap = standaloneAttendanceCollection()
        .whereArrayContains("adminEmails", actorEmail)
        .get()
        .await()
      val sAttDocs = sAttSnap.documents.mapNotNull { doc ->
        doc.toObject(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
      }
      sAttDocs.filter { it.normalizedEmail == oldEmail }.forEach { oldRec ->
        val newDocId = "sa_${attendanceDocId(newEmail, oldRec.dateKey)}"
        val replacedAdmins = replaceEmailInList(oldRec.adminEmails, oldEmail, newEmail)
        val replacedMembers = replaceEmailInList(oldRec.memberEmails, oldEmail, newEmail)
        val replacedEditors = replaceEmailInList(oldRec.editorEmails, oldEmail, newEmail)
        @Suppress("UNCHECKED_CAST")
        val rawTiers = (sAttSnap.documents.firstOrNull { it.id == oldRec.id }?.get("adminTiers") as? Map<String, String>).orEmpty()
        val replacedTiers = rawTiers.entries.associate { (k, v) ->
          (if (k.equals(oldEmail, ignoreCase = true)) newEmail else k.trim().lowercase(Locale.ROOT)) to v
        }
        runCatching {
          migrateAttendanceRecordDoc(
            col = standaloneAttendanceCollection(),
            oldRec = oldRec,
            newDocId = newDocId,
            newEmail = newEmail,
            newUserId = newUserId,
            newUserName = migratedName,
            oldEmail = oldEmail,
            parentMemberEmails = replacedMembers,
            parentEditorEmails = replacedEditors,
            parentBodegueroEmails = replaceEmailInList(oldRec.bodegueroEmails, oldEmail, newEmail),
            parentSupervisorEmails = replaceEmailInList(oldRec.supervisorEmails, oldEmail, newEmail),
            parentAdminEmails = replacedAdmins,
            parentAdminTiers = replacedTiers,
            isStandalone = true,
            newUserCode = newUserCode,
          )
        }
      }

      // Sync remaining standaloneAttendance records referencing oldEmail in team/marker fields
      sAttSnap.documents.filter { d ->
        val uEmail = (d.getString("userEmail") ?: "").trim().lowercase(Locale.ROOT)
        uEmail != oldEmail
      }.forEach { doc ->
        @Suppress("UNCHECKED_CAST")
        val members = (doc.get("memberEmails") as? List<String>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val editors = (doc.get("editorEmails") as? List<String>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val bodegueros = (doc.get("bodegueroEmails") as? List<String>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val supervisors = (doc.get("supervisorEmails") as? List<String>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val admins = (doc.get("adminEmails") as? List<String>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val tiers = (doc.get("adminTiers") as? Map<String, String>).orEmpty()
        val markedBy = (doc.getString("markedByEmail") ?: "").trim().lowercase(Locale.ROOT)
        val touchesOld = markedBy == oldEmail ||
          (members + editors + bodegueros + supervisors + admins).any { it.equals(oldEmail, ignoreCase = true) } ||
          tiers.keys.any { it.equals(oldEmail, ignoreCase = true) }
        if (touchesOld) {
          val updates = mutableMapOf<String, Any>(
            "memberEmails" to replaceEmailInList(members, oldEmail, newEmail),
            "editorEmails" to replaceEmailInList(editors, oldEmail, newEmail),
            "bodegueroEmails" to replaceEmailInList(bodegueros, oldEmail, newEmail),
            "supervisorEmails" to replaceEmailInList(supervisors, oldEmail, newEmail),
            "adminEmails" to replaceEmailInList(admins, oldEmail, newEmail),
            "adminTiers" to tiers.entries.associate { (k, v) ->
              (if (k.equals(oldEmail, ignoreCase = true)) newEmail else k.trim().lowercase(Locale.ROOT)) to v
            },
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (markedBy == oldEmail) {
            updates["markedByEmail"] = newEmail
            updates["markedByName"] = migratedName
          }
          runCatching { doc.reference.update(updates).await() }
        }
      }
    }

    runCatching {
      val sAppSnap = standaloneApprovalsCollection()
        .whereArrayContains("adminEmails", actorEmail)
        .get()
        .await()
      sAppSnap.documents.forEach { doc ->
        val reqEmail = (doc.getString("requesterEmail") ?: "").trim().lowercase(Locale.ROOT)
        val tgtEmail = (doc.getString("targetUserEmail") ?: "").trim().lowercase(Locale.ROOT)
        val resEmail = (doc.getString("resolvedByEmail") ?: "").trim().lowercase(Locale.ROOT)
        @Suppress("UNCHECKED_CAST")
        val members = (doc.get("memberEmails") as? List<String>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val editors = (doc.get("editorEmails") as? List<String>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val bodegueros = (doc.get("bodegueroEmails") as? List<String>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val supervisors = (doc.get("supervisorEmails") as? List<String>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val admins = (doc.get("adminEmails") as? List<String>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val tiers = (doc.get("adminTiers") as? Map<String, String>).orEmpty()
        val touchesOld = reqEmail == oldEmail || tgtEmail == oldEmail || resEmail == oldEmail ||
          (members + editors + bodegueros + supervisors + admins).any { it.equals(oldEmail, ignoreCase = true) } ||
          tiers.keys.any { it.equals(oldEmail, ignoreCase = true) }
        if (touchesOld) {
          val updates = mutableMapOf<String, Any>(
            "memberEmails" to replaceEmailInList(members, oldEmail, newEmail),
            "editorEmails" to replaceEmailInList(editors, oldEmail, newEmail),
            "bodegueroEmails" to replaceEmailInList(bodegueros, oldEmail, newEmail),
            "supervisorEmails" to replaceEmailInList(supervisors, oldEmail, newEmail),
            "adminEmails" to replaceEmailInList(admins, oldEmail, newEmail),
            "adminTiers" to tiers.entries.associate { (k, v) ->
              (if (k.equals(oldEmail, ignoreCase = true)) newEmail else k.trim().lowercase(Locale.ROOT)) to v
            },
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (reqEmail == oldEmail) {
            updates["requesterEmail"] = newEmail
            updates["requesterName"] = migratedName
          }
          if (tgtEmail == oldEmail) {
            updates["targetUserEmail"] = newEmail
            updates["targetUserName"] = migratedName
          }
          if (resEmail == oldEmail) {
            updates["resolvedByEmail"] = newEmail
            updates["resolvedByName"] = migratedName
          }
          runCatching { doc.reference.update(updates).await() }
        }
      }
    }

    // Pass 3: If an admin's email changed, update adminEmails on other managed workerProfiles while project still authorizes actorEmail
    runCatching {
      val managedFichas = workerProfilesCollection()
        .whereArrayContains("adminEmails", actorEmail)
        .get()
        .await()
        .documents
      managedFichas.forEach { doc ->
        if (doc.id == oldProfileId || doc.id == newProfileDocId) return@forEach
        @Suppress("UNCHECKED_CAST")
        val admins = (doc.get("adminEmails") as? List<String>).orEmpty()
        @Suppress("UNCHECKED_CAST")
        val viewers = (doc.get("viewerEmails") as? List<String>).orEmpty()
        val adminChanged = admins.any { it.equals(oldEmail, ignoreCase = true) }
        val viewerChanged = viewers.any { it.equals(oldEmail, ignoreCase = true) }
        if (adminChanged || viewerChanged) {
          val updates = mutableMapOf<String, Any>(
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (adminChanged) updates["adminEmails"] = replaceEmailInList(admins, oldEmail, newEmail)
          if (viewerChanged) updates["viewerEmails"] = replaceEmailInList(viewers, oldEmail, newEmail, maxSize = 100)
          runCatching {
            doc.reference.update(updates).await()
          }
        }
      }
    }

    return eligibleAdminProjects
  }

  private suspend fun performEmailMigrationProjectPasses(
    uid: String,
    actorEmail: String,
    oldEmail: String,
    newEmail: String,
    newDisplayName: String,
    newUserCode: String = "",
    projects: List<Project>,
  ) {
    val migratedName = newDisplayName.trim().ifBlank { newEmail.substringBefore("@") }.take(100)
    val cleanNewCode = newUserCode.trim().take(30)
    projects.forEach { proj ->
      val touchesProject = proj.ownerEmail.equals(oldEmail, ignoreCase = true) ||
        proj.memberEmails.any { it.equals(oldEmail, ignoreCase = true) } ||
        proj.editorEmails.any { it.equals(oldEmail, ignoreCase = true) } ||
        proj.bodegueroEmails.any { it.equals(oldEmail, ignoreCase = true) } ||
        proj.supervisorEmails.any { it.equals(oldEmail, ignoreCase = true) } ||
        proj.resolvedAdminEmails().any { it.equals(oldEmail, ignoreCase = true) } ||
        proj.adminTiers.keys.any { it.equals(oldEmail, ignoreCase = true) } ||
        proj.memberProfiles.any { it.email.equals(oldEmail, ignoreCase = true) } ||
        proj.crewRoster.any { it.normalizedEmail == oldEmail }
      if (!touchesProject) return@forEach

      val replacedProj = replaceEmailInProjectModel(proj, uid, oldEmail, newEmail, migratedName)
      val projectRef = projectsCollection().document(proj.id)
      val projectAdmins = replacedProj.resolvedAdminEmails()

      // Child docs FIRST while parent project doc still authorizes actorEmail (critical for Gold self-migration)
      runCatching {
        val taskDocs = tasksCollection(proj.id).whereArrayContains("memberEmails", actorEmail).get().await().documents
        taskDocs.chunked(350).forEach { chunk ->
          val batch = db.batch()
          chunk.forEach { d ->
            batch.update(
              d.reference,
              mapOf(
                "memberEmails" to replacedProj.memberEmails,
                "editorEmails" to replacedProj.editorEmails,
                "bodegueroEmails" to replacedProj.bodegueroEmails,
                "supervisorEmails" to replacedProj.supervisorEmails,
                "adminEmails" to projectAdmins,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            )
          }
          batch.commit().await()
        }
        taskDocs.forEach { tDoc ->
          runCatching {
            val vnDocs = taskVoiceNotesCollection(proj.id, tDoc.id)
              .whereArrayContains("memberEmails", actorEmail)
              .get()
              .await()
              .documents
            vnDocs.chunked(350).forEach { chunk ->
              val batch = db.batch()
              chunk.forEach { d ->
                val author = (d.getString("authorEmail") ?: "").trim().lowercase(Locale.ROOT)
                val updates = mutableMapOf<String, Any>(
                  "memberEmails" to replacedProj.memberEmails,
                  "editorEmails" to replacedProj.editorEmails,
                  "bodegueroEmails" to replacedProj.bodegueroEmails,
                  "supervisorEmails" to replacedProj.supervisorEmails,
                  "adminEmails" to projectAdmins,
                  "updatedAt" to FieldValue.serverTimestamp(),
                )
                if (author == oldEmail) {
                  updates["authorEmail"] = newEmail
                  updates["authorName"] = migratedName
                }
                batch.update(d.reference, updates)
              }
              batch.commit().await()
            }
          }
        }
      }

      runCatching {
        val attDocs = attendanceCollection(proj.id).whereArrayContains("memberEmails", actorEmail).get().await().documents
        attDocs.chunked(350).forEach { chunk ->
          val batch = db.batch()
          chunk.forEach { d ->
            val markedBy = (d.getString("markedByEmail") ?: "").trim().lowercase(Locale.ROOT)
            val updates = mutableMapOf<String, Any>(
              "memberEmails" to replacedProj.memberEmails,
              "editorEmails" to replacedProj.editorEmails,
              "bodegueroEmails" to replacedProj.bodegueroEmails,
              "supervisorEmails" to replacedProj.supervisorEmails,
              "adminEmails" to projectAdmins,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (markedBy == oldEmail) {
              updates["markedByEmail"] = newEmail
              updates["markedByName"] = migratedName
            }
            batch.update(d.reference, updates)
          }
          batch.commit().await()
        }
      }

      runCatching {
        val crewDocs = crewsCollection(proj.id).whereArrayContains("memberEmails", actorEmail).get().await().documents
        crewDocs.chunked(350).forEach { chunk ->
          val batch = db.batch()
          chunk.forEach { d ->
            val createdBy = (d.getString("createdByEmail") ?: "").trim().lowercase(Locale.ROOT)
            @Suppress("UNCHECKED_CAST")
            val rawMembers = (d.get("members") as? List<Map<String, Any?>>).orEmpty()
            val updatedMembers = rawMembers.map { entry ->
              val em = (entry["email"] as? String).orEmpty().trim().lowercase(Locale.ROOT)
              val dn = (entry["displayName"] as? String).orEmpty()
              val uc = (entry["userCode"] as? String).orEmpty()
              if (em == oldEmail) {
                buildMap<String, Any> {
                  put("email", newEmail)
                  put("displayName", migratedName.ifBlank { dn })
                  val resolvedCode = cleanNewCode.ifBlank { uc }
                  if (resolvedCode.isNotBlank()) put("userCode", resolvedCode)
                }
              } else {
                buildMap<String, Any> {
                  put("email", em)
                  put("displayName", dn)
                  if (uc.isNotBlank()) put("userCode", uc)
                }
              }
            }
            val updates = mutableMapOf<String, Any>(
              "members" to updatedMembers,
              "memberEmails" to replacedProj.memberEmails,
              "editorEmails" to replacedProj.editorEmails,
              "bodegueroEmails" to replacedProj.bodegueroEmails,
              "supervisorEmails" to replacedProj.supervisorEmails,
              "adminEmails" to projectAdmins,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (createdBy == oldEmail) {
              updates["createdByEmail"] = newEmail
            }
            batch.update(d.reference, updates)
          }
          batch.commit().await()
        }
      }

      runCatching {
        val consumableDocs = consumableListsCollection(proj.id).whereArrayContains("memberEmails", actorEmail).get().await().documents
        consumableDocs.chunked(350).forEach { chunk ->
          val batch = db.batch()
          chunk.forEach { d ->
            val createdBy = (d.getString("createdByEmail") ?: "").trim().lowercase(Locale.ROOT)
            val updates = mutableMapOf<String, Any>(
              "memberEmails" to replacedProj.memberEmails,
              "editorEmails" to replacedProj.editorEmails,
              "bodegueroEmails" to replacedProj.bodegueroEmails,
              "supervisorEmails" to replacedProj.supervisorEmails,
              "adminEmails" to projectAdmins,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (createdBy == oldEmail) {
              updates["createdByEmail"] = newEmail
            }
            batch.update(d.reference, updates)
          }
          batch.commit().await()
        }
      }

      runCatching {
        val appDocs = approvalsCollection(proj.id).whereArrayContains("memberEmails", actorEmail).get().await().documents
        appDocs.chunked(350).forEach { chunk ->
          val batch = db.batch()
          chunk.forEach { d ->
            val reqEmail = (d.getString("requesterEmail") ?: "").trim().lowercase(Locale.ROOT)
            val tgtEmail = (d.getString("targetUserEmail") ?: "").trim().lowercase(Locale.ROOT)
            val resEmail = (d.getString("resolvedByEmail") ?: "").trim().lowercase(Locale.ROOT)
            val updates = mutableMapOf<String, Any>(
              "memberEmails" to replacedProj.memberEmails,
              "editorEmails" to replacedProj.editorEmails,
              "bodegueroEmails" to replacedProj.bodegueroEmails,
              "supervisorEmails" to replacedProj.supervisorEmails,
              "adminEmails" to projectAdmins,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (reqEmail == oldEmail) {
              updates["requesterEmail"] = newEmail
              updates["requesterName"] = migratedName
            }
            if (tgtEmail == oldEmail) {
              updates["targetUserEmail"] = newEmail
              updates["targetUserName"] = migratedName
            }
            if (resEmail == oldEmail) {
              updates["resolvedByEmail"] = newEmail
              updates["resolvedByName"] = migratedName
            }
            batch.update(d.reference, updates)
          }
          batch.commit().awaitQueued()
        }
      }

      runCatching {
        val projInvDocs = projectInventoryCollection(proj.id).whereArrayContains("memberEmails", actorEmail).get().await().documents
        projInvDocs.chunked(350).forEach { chunk ->
          val batch = db.batch()
          chunk.forEach { d ->
            batch.update(
              d.reference,
              mapOf(
                "memberEmails" to replacedProj.memberEmails,
                "editorEmails" to replacedProj.editorEmails,
                "bodegueroEmails" to replacedProj.bodegueroEmails,
                "supervisorEmails" to replacedProj.supervisorEmails,
                "adminEmails" to projectAdmins,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            )
          }
          batch.commit().awaitQueued()
        }
      }

      runCatching {
        val invReqDocs = inventoryRequestsCollection().whereArrayContains("memberEmails", actorEmail).get().await().documents
          .filter { it.getString("projectId") == proj.id }
        invReqDocs.chunked(350).forEach { chunk ->
          val batch = db.batch()
          chunk.forEach { d ->
            batch.update(
              d.reference,
              mapOf(
                "memberEmails" to replacedProj.memberEmails,
                "editorEmails" to replacedProj.editorEmails,
                "bodegueroEmails" to replacedProj.bodegueroEmails,
                "supervisorEmails" to replacedProj.supervisorEmails,
                "adminEmails" to projectAdmins,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            )
          }
          batch.commit().awaitQueued()
        }
      }

      // Parent project doc LAST
      runCatching {
        val projUpdates = buildMap<String, Any> {
          if (replacedProj.ownerEmail != proj.ownerEmail) {
            put("ownerEmail", replacedProj.ownerEmail)
          }
          put("memberEmails", replacedProj.memberEmails)
          put("editorEmails", replacedProj.editorEmails)
          put("bodegueroEmails", replacedProj.bodegueroEmails)
          put("supervisorEmails", replacedProj.supervisorEmails)
          put("adminEmails", projectAdmins)
          put("adminTiers", replacedProj.adminTiers)
          put("memberProfiles", replacedProj.memberProfiles.map { it.toMap() })
          put("crewRoster", replacedProj.crewRoster.map { it.toMap() })
          put("updatedAt", FieldValue.serverTimestamp())
        }
        projectRef.update(projUpdates).awaitQueued()
      }
    }
  }

  private suspend fun propagateWorkerIdentityUpdates(
    actorEmail: String,
    targetEmail: String,
    newDisplayName: String,
    newUserCode: String,
    projects: List<Project>,
  ) {
    val cleanEmail = targetEmail.trim().lowercase(Locale.ROOT)
    val cleanName = newDisplayName.trim().take(100)
    val rawCode = newUserCode.trim().take(30)
    val cleanNormCode = normalizeUserCode(rawCode)
    if (cleanEmail.isBlank() || cleanName.isBlank()) return

    projects.forEach { proj ->
      val hasIdentityMatch =
        proj.memberEmails.any { it.equals(cleanEmail, ignoreCase = true) } ||
          proj.memberProfiles.any { it.email.equals(cleanEmail, ignoreCase = true) } ||
          proj.crewRoster.any {
            it.normalizedEmail == cleanEmail ||
              (cleanNormCode.isNotBlank() && it.normalizedUserCode == cleanNormCode)
          }
      if (!hasIdentityMatch) return@forEach

      runCatching {
        val attDocs = attendanceCollection(proj.id)
          .whereArrayContains("memberEmails", actorEmail)
          .get()
          .await()
          .documents
        attDocs.filter { d ->
          val uEmail = (d.getString("userEmail") ?: "").trim().lowercase(Locale.ROOT)
          val uCode = normalizeUserCode(d.getString("userCode") ?: "")
          uEmail == cleanEmail || (cleanNormCode.isNotBlank() && uCode == cleanNormCode)
        }.chunked(350).forEach { chunk ->
          val batch = db.batch()
          chunk.forEach { d ->
            val uEmail = (d.getString("userEmail") ?: "").trim().lowercase(Locale.ROOT)
            val mEmail = (d.getString("markedByEmail") ?: "").trim().lowercase(Locale.ROOT)
            val updates = mutableMapOf<String, Any>(
              "userName" to cleanName,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (rawCode.isNotBlank() && uEmail == cleanEmail) updates["userCode"] = rawCode
            if (mEmail == cleanEmail) updates["markedByName"] = cleanName
            batch.update(d.reference, updates)
          }
          batch.commit().await()
        }
      }

      runCatching {
        val crewDocs = crewsCollection(proj.id)
          .whereArrayContains("memberEmails", actorEmail)
          .get()
          .await()
          .documents
        crewDocs.chunked(350).forEach { chunk ->
          val batch = db.batch()
          var dirty = false
          chunk.forEach { d ->
            @Suppress("UNCHECKED_CAST")
            val rawMembers = (d.get("members") as? List<Map<String, Any?>>).orEmpty()
            var memberChanged = false
            val updatedMembers = rawMembers.map { entry ->
              val em = (entry["email"] as? String).orEmpty().trim().lowercase(Locale.ROOT)
              val dn = (entry["displayName"] as? String).orEmpty()
              val uc = (entry["userCode"] as? String).orEmpty()
              val isMatch = em == cleanEmail || (cleanNormCode.isNotBlank() && normalizeUserCode(uc) == cleanNormCode)
              if (isMatch && (dn != cleanName || (rawCode.isNotBlank() && uc != rawCode))) {
                memberChanged = true
                buildMap<String, Any> {
                  put("email", em.ifBlank { cleanEmail })
                  put("displayName", cleanName)
                  val nextCode = rawCode.ifBlank { uc }
                  if (nextCode.isNotBlank()) put("userCode", nextCode)
                }
              } else {
                buildMap<String, Any> {
                  put("email", em)
                  put("displayName", dn)
                  if (uc.isNotBlank()) put("userCode", uc)
                }
              }
            }
            if (memberChanged) {
              dirty = true
              batch.update(
                d.reference,
                mapOf(
                  "members" to updatedMembers,
                  "updatedAt" to FieldValue.serverTimestamp(),
                ),
              )
            }
          }
          if (dirty) batch.commit().await()
        }
      }

      runCatching {
        val appDocs = approvalsCollection(proj.id)
          .whereArrayContains("memberEmails", actorEmail)
          .get()
          .await()
          .documents
        appDocs.filter { d ->
          val tgtEmail = (d.getString("targetUserEmail") ?: "").trim().lowercase(Locale.ROOT)
          val tgtCode = normalizeUserCode(d.getString("userCode") ?: d.getString("targetUserCode") ?: "")
          val reqEmail = (d.getString("requesterEmail") ?: "").trim().lowercase(Locale.ROOT)
          tgtEmail == cleanEmail || reqEmail == cleanEmail || (cleanNormCode.isNotBlank() && tgtCode == cleanNormCode)
        }.chunked(350).forEach { chunk ->
          val batch = db.batch()
          chunk.forEach { d ->
            val tgtEmail = (d.getString("targetUserEmail") ?: "").trim().lowercase(Locale.ROOT)
            val tgtCode = normalizeUserCode(d.getString("userCode") ?: d.getString("targetUserCode") ?: "")
            val reqEmail = (d.getString("requesterEmail") ?: "").trim().lowercase(Locale.ROOT)
            val updates = mutableMapOf<String, Any>(
              "updatedAt" to FieldValue.serverTimestamp(),
            )
            if (tgtEmail == cleanEmail || (cleanNormCode.isNotBlank() && tgtCode == cleanNormCode)) {
              updates["targetUserName"] = cleanName
              if (rawCode.isNotBlank()) updates["userCode"] = rawCode
            }
            if (reqEmail == cleanEmail) updates["requesterName"] = cleanName
            batch.update(d.reference, updates)
          }
          batch.commit().await()
        }
      }
    }

    runCatching {
      val sAttDocs = standaloneAttendanceCollection()
        .whereArrayContains("adminEmails", actorEmail)
        .get()
        .await()
        .documents
      sAttDocs.filter { d ->
        val uEmail = (d.getString("userEmail") ?: "").trim().lowercase(Locale.ROOT)
        val uCode = normalizeUserCode(d.getString("userCode") ?: "")
        uEmail == cleanEmail || (cleanNormCode.isNotBlank() && uCode == cleanNormCode)
      }.chunked(350).forEach { chunk ->
        val batch = db.batch()
        chunk.forEach { d ->
          val updates = mutableMapOf<String, Any>(
            "userName" to cleanName,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (rawCode.isNotBlank()) updates["userCode"] = rawCode
          batch.update(d.reference, updates)
        }
        batch.commit().await()
      }
    }

    runCatching {
      val sAppDocs = standaloneApprovalsCollection()
        .whereArrayContains("adminEmails", actorEmail)
        .get()
        .await()
        .documents
      sAppDocs.filter { d ->
        val tgtEmail = (d.getString("targetUserEmail") ?: "").trim().lowercase(Locale.ROOT)
        val tgtCode = normalizeUserCode(d.getString("userCode") ?: d.getString("targetUserCode") ?: "")
        val reqEmail = (d.getString("requesterEmail") ?: "").trim().lowercase(Locale.ROOT)
        tgtEmail == cleanEmail || reqEmail == cleanEmail || (cleanNormCode.isNotBlank() && tgtCode == cleanNormCode)
      }.chunked(350).forEach { chunk ->
        val batch = db.batch()
        chunk.forEach { d ->
          val tgtEmail = (d.getString("targetUserEmail") ?: "").trim().lowercase(Locale.ROOT)
          val tgtCode = normalizeUserCode(d.getString("userCode") ?: d.getString("targetUserCode") ?: "")
          val reqEmail = (d.getString("requesterEmail") ?: "").trim().lowercase(Locale.ROOT)
          val updates = mutableMapOf<String, Any>(
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (tgtEmail == cleanEmail || (cleanNormCode.isNotBlank() && tgtCode == cleanNormCode)) {
            updates["targetUserName"] = cleanName
            if (rawCode.isNotBlank()) updates["userCode"] = rawCode
          }
          if (reqEmail == cleanEmail) updates["requesterName"] = cleanName
          batch.update(d.reference, updates)
        }
        batch.commit().await()
      }
    }
  }

  suspend fun createProject(
    name: String,
    siteName: String,
    code: String,
    projectType: ProjectType,
    displaced: Boolean = false,
    startDate: String = "",
    endDate: String = "",
  ): Result<String> {
    var docPath = "projects"
    return try {
      val uid = requireUserId()
      val emailLower = requireUserEmail()
      val cleanName = name.trim().take(80)
      require(cleanName.isNotEmpty()) { "El nombre del proyecto es obligatorio." }
      val cleanCode = code.trim().take(30)
      require(cleanCode.isNotEmpty()) { "El código del proyecto es obligatorio." }
      val cleanSite = siteName.trim().take(80)
      val cleanStart = sanitizeIsoDateKey(startDate)
      val cleanEnd = sanitizeIsoDateKey(endDate)
      val ownerProfile = currentUserProfile(CollaboratorRole.OWNER)

      val docRef = projectsCollection().document()
      docPath = docRef.path
      val payload = mapOf(
        "ownerId" to uid,
        "ownerEmail" to emailLower,
        "name" to cleanName,
        "code" to cleanCode,
        "siteName" to cleanSite,
        "projectType" to projectType.name,
        "displaced" to displaced,
        "startDate" to cleanStart,
        "endDate" to cleanEnd,
        "overtimePolicy" to OvertimePolicy.defaultSchedulePolicy().toMap(),
        "totalTasks" to 0L,
        "completedTasks" to 0L,
        "partialTasks" to 0L,
        "totalSteps" to 0L,
        "completedSteps" to 0L,
        "progressPercent" to 0.0,
        "memberEmails" to listOf(emailLower),
        "editorEmails" to listOf(emailLower),
        "bodegueroEmails" to emptyList<String>(),
        "supervisorEmails" to emptyList<String>(),
        "adminEmails" to listOf(emailLower),
        "adminTiers" to mapOf(emailLower to AdminTier.PLATINUM.name),
        "attendanceExemptEmails" to emptyList<String>(),
        "memberProfiles" to listOf(ownerProfile.toMap()),
        "deleted" to false,
        "deletedAtMillis" to 0L,
        "deletedByEmail" to "",
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      docRef.set(payload).await()
      Result.success(docRef.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun renameProject(
    projectId: String,
    name: String,
    siteName: String,
    code: String = "",
    displaced: Boolean? = null,
    startDate: String? = null,
    endDate: String? = null,
  ): Result<Unit> {
    val docPath = "projects/$projectId"
    return try {
      requireUserId()
      val cleanName = name.trim().take(80)
      require(projectId.isNotBlank())
      require(cleanName.isNotEmpty()) { "El nombre del proyecto es obligatorio." }
      val updates = mutableMapOf<String, Any>(
        "name" to cleanName,
        "siteName" to siteName.trim().take(80),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      val cleanCode = code.trim().take(30)
      if (cleanCode.isNotEmpty()) {
        updates["code"] = cleanCode
      }
      if (displaced != null) {
        updates["displaced"] = displaced
      }
      if (startDate != null) {
        updates["startDate"] = sanitizeIsoDateKey(startDate)
      }
      if (endDate != null) {
        updates["endDate"] = sanitizeIsoDateKey(endDate)
      }
      projectsCollection().document(projectId).update(updates).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun moveProjectToTrash(projectId: String): Result<Unit> {
    val docPath = "projects/$projectId"
    return try {
      requireUserId()
      val emailLower = requireUserEmail()
      projectsCollection().document(projectId).update(
        mapOf(
          "deleted" to true,
          "deletedAtMillis" to System.currentTimeMillis(),
          "deletedByEmail" to emailLower,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun restoreProjectFromTrash(projectId: String): Result<Unit> {
    val docPath = "projects/$projectId"
    return try {
      requireUserId()
      projectsCollection().document(projectId).update(
        mapOf(
          "deleted" to false,
          "deletedAtMillis" to 0L,
          "deletedByEmail" to "",
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun permanentlyDeleteProject(projectId: String): Result<Unit> {
    val docPath = "projects/$projectId"
    return try {
      requireUserId()
      val emailLower = requireUserEmail()
      require(projectId.isNotBlank())
      val projectRef = projectsCollection().document(projectId)
      val taskDocs = tasksCollection(projectId)
        .whereArrayContains("memberEmails", emailLower)
        .get()
        .await()
        .documents
      val attDocs = attendanceCollection(projectId)
        .whereArrayContains("memberEmails", emailLower)
        .get()
        .await()
        .documents
      val crewDocs = crewsCollection(projectId)
        .whereArrayContains("memberEmails", emailLower)
        .get()
        .await()
        .documents
      val approvalDocs = approvalsCollection(projectId)
        .whereArrayContains("memberEmails", emailLower)
        .get()
        .await()
        .documents
      val voiceNoteDocs = taskDocs.flatMap { tDoc ->
        runCatching {
          taskVoiceNotesCollection(projectId, tDoc.id)
            .get()
            .await()
            .documents
        }.getOrDefault(emptyList())
      }
      (taskDocs + attDocs + crewDocs + approvalDocs + voiceNoteDocs).chunked(400).forEach { chunk ->
        val batch = db.batch()
        chunk.forEach { batch.delete(it.reference) }
        batch.commit().await()
      }
      projectRef.delete().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, docPath)
      Result.failure(e)
    }
  }

  suspend fun inviteCollaborator(
    project: Project,
    inviteEmail: String,
    role: CollaboratorRole,
    memberDisplayName: String = "",
    memberPhotoUrl: String = "",
    adminTier: AdminTier = AdminTier.NORMAL,
  ): Result<Unit> {
    val docPath = "projects/${project.id}"
    return try {
      val uid = requireUserId()
      val currentEmail = requireUserEmail()
      require(project.isAdmin(currentEmail, uid)) { "Solo un Administrativo puede invitar colaboradores." }
      val cleanEmail = inviteEmail.trim().lowercase(Locale.ROOT)
      require(cleanEmail.contains("@") && cleanEmail.length in 5..120) {
        "Ingresa un correo de Google válido."
      }
      require(!cleanEmail.equals(project.ownerEmail, ignoreCase = true)) {
        "El creador siempre mantiene rango Administrativo."
      }
      require(project.memberEmails.size < 30 || project.memberEmails.contains(cleanEmail)) {
        "Máximo 30 colaboradores por proyecto."
      }

      val targetRole = if (role == CollaboratorRole.OWNER) CollaboratorRole.ADMIN else role
      val newMembers = (project.memberEmails + cleanEmail).distinct()
      val newEditors = if (targetRole.canEditContent) {
        (project.editorEmails + cleanEmail).distinct()
      } else {
        project.editorEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      }
      val newSupervisors = if (targetRole == CollaboratorRole.SUPERVISOR) {
        (project.supervisorEmails + cleanEmail).distinct()
      } else {
        project.supervisorEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      }
      val newBodegueros = if (targetRole == CollaboratorRole.BODEGUERO) {
        (project.bodegueroEmails + cleanEmail).distinct()
      } else {
        project.bodegueroEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      }
      val baseAdmins = project.resolvedAdminEmails()
      val newAdmins = if (targetRole.isAdminRole) {
        (baseAdmins + cleanEmail).distinct()
      } else {
        baseAdmins.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      }
      val newAdminTiers = project.adminTiers.toMutableMap().apply {
        val ownerLower = project.ownerEmail.trim().lowercase(Locale.ROOT)
        if (ownerLower.isNotBlank() && !containsKey(ownerLower)) {
          put(ownerLower, AdminTier.PLATINUM.name)
        }
        if (targetRole.isAdminRole) {
          put(cleanEmail, adminTier.name)
        } else {
          remove(cleanEmail)
        }
      }

      val existingProfile = project.memberProfiles.firstOrNull { it.email.equals(cleanEmail, ignoreCase = true) }
      val existingRosterMember = project.crewRoster.firstOrNull { it.normalizedEmail == cleanEmail }
      val fetchedFicha = runCatching {
        workerProfilesCollection()
          .whereEqualTo("email", cleanEmail)
          .limit(1)
          .get()
          .await()
          .toObjects(WorkerProfile::class.java)
          .firstOrNull()
      }.getOrNull()

      val safePhoto = memberPhotoUrl.trim()
        .ifBlank {
          fetchedFicha?.photoUrl?.trim()
            ?.takeIf { it.startsWith("https://", ignoreCase = true) && it.length <= 500 }
            .orEmpty()
        }
        .takeIf { it.startsWith("https://", ignoreCase = true) && it.length <= 500 }
        .orEmpty()
      val resolvedDisplayName = memberDisplayName.trim()
        .ifBlank { existingProfile?.displayName.orEmpty() }
        .ifBlank { fetchedFicha?.displayName.orEmpty() }
        .ifBlank { existingRosterMember?.displayName.orEmpty() }
        .take(100)
      val updatedProfile = (existingProfile ?: MemberProfile(email = cleanEmail)).copy(
        email = cleanEmail,
        displayName = resolvedDisplayName,
        photoUrl = safePhoto.ifBlank { existingProfile?.photoUrl.orEmpty() }.take(500),
        role = targetRole.name,
      )
      val newProfiles = project.memberProfiles
        .filterNot { it.email.equals(cleanEmail, ignoreCase = true) } + updatedProfile
      val rosterLabel = resolvedDisplayName.ifBlank { cleanEmail.substringBefore("@") }
      val newCrewRoster = (
        project.crewRoster.filterNot { it.normalizedEmail == cleanEmail } +
          CrewMember(email = cleanEmail, displayName = rosterLabel)
        ).take(60)

      commitTeamChange(
        projectId = project.id,
        memberEmails = newMembers,
        editorEmails = newEditors,
        bodegueroEmails = newBodegueros,
        supervisorEmails = newSupervisors,
        adminEmails = newAdmins,
        adminTiers = newAdminTiers,
        memberProfiles = newProfiles,
        crewRoster = newCrewRoster,
        changedMemberEmail = cleanEmail,
        changedMemberRole = targetRole,
        changedMemberAdminTier = adminTier,
      )
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun setCollaboratorRole(
    project: Project,
    targetEmail: String,
    role: CollaboratorRole,
    adminTier: AdminTier = AdminTier.NORMAL,
  ): Result<Unit> {
    val docPath = "projects/${project.id}"
    return try {
      val uid = requireUserId()
      val currentEmail = requireUserEmail()
      require(project.isAdmin(currentEmail, uid)) { "Solo un Administrativo puede cambiar rangos." }
      val cleanEmail = targetEmail.trim().lowercase(Locale.ROOT)
      require(!cleanEmail.equals(project.ownerEmail, ignoreCase = true)) {
        "El creador del proyecto siempre mantiene rango Administrativo."
      }

      val targetRole = if (role == CollaboratorRole.OWNER) CollaboratorRole.ADMIN else role
      val newEditors = if (targetRole.canEditContent) {
        (project.editorEmails + cleanEmail).distinct()
      } else {
        project.editorEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      }
      val newSupervisors = if (targetRole == CollaboratorRole.SUPERVISOR) {
        (project.supervisorEmails + cleanEmail).distinct()
      } else {
        project.supervisorEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      }
      val newBodegueros = if (targetRole == CollaboratorRole.BODEGUERO) {
        (project.bodegueroEmails + cleanEmail).distinct()
      } else {
        project.bodegueroEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      }
      val baseAdmins = project.resolvedAdminEmails()
      val newAdmins = if (targetRole.isAdminRole) {
        (baseAdmins + cleanEmail).distinct()
      } else {
        baseAdmins.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      }
      val newAdminTiers = project.adminTiers.toMutableMap().apply {
        val ownerLower = project.ownerEmail.trim().lowercase(Locale.ROOT)
        if (ownerLower.isNotBlank() && !containsKey(ownerLower)) {
          put(ownerLower, AdminTier.PLATINUM.name)
        }
        if (targetRole.isAdminRole) {
          put(cleanEmail, adminTier.name)
        } else {
          remove(cleanEmail)
        }
      }
      val newProfiles = project.memberProfiles.map { profile ->
        if (profile.email.equals(cleanEmail, ignoreCase = true)) {
          profile.copy(role = targetRole.name)
        } else {
          profile
        }
      }
      val resolvedRosterName = project.memberProfiles
        .firstOrNull { it.email.equals(cleanEmail, ignoreCase = true) }
        ?.displayName
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?: project.crewRoster.firstOrNull { it.normalizedEmail == cleanEmail }
          ?.displayName
          ?.trim()
          ?.takeIf { it.isNotBlank() }
        ?: cleanEmail.substringBefore("@")
      val newCrewRoster = (
        project.crewRoster.filterNot { it.normalizedEmail == cleanEmail } +
          CrewMember(email = cleanEmail, displayName = resolvedRosterName)
        ).take(60)
      commitTeamChange(
        projectId = project.id,
        memberEmails = project.memberEmails,
        editorEmails = newEditors,
        bodegueroEmails = newBodegueros,
        supervisorEmails = newSupervisors,
        adminEmails = newAdmins,
        adminTiers = newAdminTiers,
        memberProfiles = newProfiles,
        crewRoster = newCrewRoster,
        changedMemberEmail = cleanEmail,
        changedMemberRole = targetRole,
        changedMemberAdminTier = adminTier,
      )
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun removeCollaborator(
    project: Project,
    targetEmail: String,
  ): Result<Unit> {
    val docPath = "projects/${project.id}"
    return try {
      val uid = requireUserId()
      val currentEmail = requireUserEmail()
      require(project.isAdmin(currentEmail, uid)) { "Solo un Administrativo puede quitar colaboradores." }
      val cleanEmail = targetEmail.trim().lowercase(Locale.ROOT)
      require(!cleanEmail.equals(project.ownerEmail, ignoreCase = true)) {
        "No se puede quitar al creador del proyecto."
      }

      val newMembers = project.memberEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      val newEditors = project.editorEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      val newBodegueros = project.bodegueroEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      val newSupervisors = project.supervisorEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      val newAdmins = project.resolvedAdminEmails().filterNot { it.equals(cleanEmail, ignoreCase = true) }
      val newAdminTiers = project.adminTiers.filterKeys { !it.equals(cleanEmail, ignoreCase = true) }
      val newExempt = project.attendanceExemptEmails.filterNot { it.equals(cleanEmail, ignoreCase = true) }
      val newProfiles = project.memberProfiles.filterNot { it.email.equals(cleanEmail, ignoreCase = true) }
      val newCrewRoster = project.crewRoster.filterNot { it.normalizedEmail == cleanEmail }

      commitTeamChange(
        projectId = project.id,
        memberEmails = newMembers,
        editorEmails = newEditors,
        bodegueroEmails = newBodegueros,
        supervisorEmails = newSupervisors,
        adminEmails = newAdmins,
        adminTiers = newAdminTiers,
        attendanceExemptEmails = newExempt,
        memberProfiles = newProfiles,
        crewRoster = newCrewRoster,
      )
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun setCollaboratorAttendanceExempt(
    project: Project,
    targetEmail: String,
    exempt: Boolean,
  ): Result<Unit> {
    val docPath = "projects/${project.id}"
    return try {
      val uid = requireUserId()
      val currentEmail = requireUserEmail()
      require(project.isAdmin(currentEmail, uid)) { "Solo un Administrativo puede configurar exenciones de asistencia." }
      val cleanEmail = targetEmail.trim().lowercase(Locale.ROOT)
      require(cleanEmail.contains("@") && cleanEmail.length in 5..120) { "Correo inválido." }
      val isMember = cleanEmail.equals(project.ownerEmail, ignoreCase = true) ||
        project.memberEmails.any { it.equals(cleanEmail, ignoreCase = true) }
      require(isMember) { "El usuario no pertenece a este proyecto." }

      val base = project.attendanceExemptEmails
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() && it != cleanEmail }
        .distinct()
      val updated = if (exempt) (base + cleanEmail).distinct().take(30) else base.take(30)
      projectsCollection().document(project.id).update(
        mapOf(
          "attendanceExemptEmails" to updated,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  private suspend fun commitTeamChange(
    projectId: String,
    memberEmails: List<String>,
    editorEmails: List<String>,
    bodegueroEmails: List<String>,
    supervisorEmails: List<String>,
    adminEmails: List<String>,
    adminTiers: Map<String, String>,
    memberProfiles: List<MemberProfile>,
    attendanceExemptEmails: List<String>? = null,
    crewRoster: List<CrewMember>? = null,
    changedMemberEmail: String? = null,
    changedMemberRole: CollaboratorRole? = null,
    changedMemberAdminTier: AdminTier? = null,
    skipWorkerProfileSync: Boolean = false,
  ) {
    val uid = requireUserId()
    val actorEmail = requireUserEmail()
    val taskDocs = tasksCollection(projectId)
      .whereArrayContains("memberEmails", actorEmail)
      .get()
      .await()
      .documents
    val attDocs = attendanceCollection(projectId)
      .whereArrayContains("memberEmails", actorEmail)
      .get()
      .await()
      .documents
    val crewDocs = crewsCollection(projectId)
      .whereArrayContains("memberEmails", actorEmail)
      .get()
      .await()
      .documents
    val approvalDocs = approvalsCollection(projectId)
      .whereArrayContains("memberEmails", actorEmail)
      .get()
      .await()
      .documents
    val consumableDocs = runCatching {
      consumableListsCollection(projectId)
        .whereArrayContains("memberEmails", actorEmail)
        .get()
        .await()
        .documents
    }.getOrDefault(emptyList())
    val projInvDocs = runCatching {
      projectInventoryCollection(projectId)
        .whereArrayContains("memberEmails", actorEmail)
        .get()
        .await()
        .documents
    }.getOrDefault(emptyList())
    val invReqDocs = runCatching {
      inventoryRequestsCollection()
        .whereArrayContains("memberEmails", actorEmail)
        .get()
        .await()
        .documents
        .filter { it.getString("projectId") == projectId }
    }.getOrDefault(emptyList())
    val voiceNoteDocs = taskDocs.flatMap { tDoc ->
      runCatching {
        taskVoiceNotesCollection(projectId, tDoc.id)
          .get()
          .await()
          .documents
      }.getOrDefault(emptyList())
    }
    val childDocs = taskDocs + attDocs + crewDocs + approvalDocs + consumableDocs + projInvDocs + invReqDocs + voiceNoteDocs

    val projectRef = projectsCollection().document(projectId)
    val projectUpdate = buildMap<String, Any> {
      put("memberEmails", memberEmails)
      put("editorEmails", editorEmails)
      put("bodegueroEmails", bodegueroEmails)
      put("supervisorEmails", supervisorEmails)
      put("adminEmails", adminEmails)
      put("adminTiers", adminTiers)
      put("memberProfiles", memberProfiles.map { it.toMap() })
      if (attendanceExemptEmails != null) {
        put(
          "attendanceExemptEmails",
          attendanceExemptEmails.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.distinct().take(30)
        )
      }
      if (crewRoster != null) {
        put("crewRoster", crewRoster.take(60).map { it.toMap() })
      }
      put("updatedAt", FieldValue.serverTimestamp())
    }

    if (childDocs.isEmpty()) {
      projectRef.update(projectUpdate).await()
    } else {
      val chunks = childDocs.chunked(350)
      chunks.forEachIndexed { idx, chunk ->
        val batch = db.batch()
        if (idx == 0) {
          batch.update(projectRef, projectUpdate)
        }
        chunk.forEach { doc ->
          batch.update(
            doc.reference,
            mapOf(
              "memberEmails" to memberEmails,
              "editorEmails" to editorEmails,
              "bodegueroEmails" to bodegueroEmails,
              "supervisorEmails" to supervisorEmails,
              "adminEmails" to adminEmails,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
        }
        batch.commit().await()
      }
    }

    if (!skipWorkerProfileSync) {
      runCatching {
        val actorAdminProjects = projectsCollection()
          .whereArrayContains("memberEmails", actorEmail)
          .get()
          .await()
          .toObjects(Project::class.java)
          .filter { !it.deleted && (it.id == projectId || it.isAdmin(actorEmail, uid)) }
        val allAdminEmailsAcrossWorkspace = (
          listOf(actorEmail) +
            adminEmails +
            actorAdminProjects
              .filter { it.id != projectId }
              .flatMap { it.resolvedAdminEmails() }
          )
          .map { it.trim().lowercase(Locale.ROOT) }
          .filter { it.isNotBlank() }
          .distinct()
          .take(30)
        val validAdminProjectIds = actorAdminProjects.map { it.id }.toSet() + projectId

        val managedFichas = workerProfilesCollection()
          .whereArrayContains("adminEmails", actorEmail)
          .get()
          .await()
          .documents
        val mergedViewerEmails = computeViewerEmailsForProfile(
          targetEmail = "",
          projects = actorAdminProjects,
          adminEmails = allAdminEmailsAcrossWorkspace,
          existingViewerEmails = memberEmails + adminEmails,
        )

        managedFichas.forEach { doc ->
          val wpEmail = (doc.getString("email") ?: "").trim().lowercase(Locale.ROOT)
          val currentWpSource = doc.getString("sourceProjectId").orEmpty()
          val nextSource = if (currentWpSource in validAdminProjectIds) currentWpSource else projectId
          val wpUpdates = mutableMapOf<String, Any>(
            "sourceProjectId" to nextSource,
            "adminEmails" to allAdminEmailsAcrossWorkspace,
            "viewerEmails" to (listOf(wpEmail).filter { it.isNotBlank() } + mergedViewerEmails).distinct().take(100),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (changedMemberEmail != null &&
            changedMemberRole != null &&
            wpEmail == changedMemberEmail.trim().lowercase(Locale.ROOT)
          ) {
            val safeRole = if (changedMemberRole == CollaboratorRole.OWNER) CollaboratorRole.ADMIN else changedMemberRole
            wpUpdates["role"] = safeRole.name
            if (safeRole.isAdminRole && changedMemberAdminTier != null) {
              wpUpdates["adminTier"] = changedMemberAdminTier.name
            }
          }
          runCatching {
            doc.reference.update(wpUpdates).await()
          }
        }
      }
    }
  }

  suspend fun updateProjectReportDefaults(
    projectId: String,
    managerName: String,
    recipientEmail: String,
    ccEmails: String,
  ): Result<Unit> {
    val docPath = "projects/$projectId"
    return try {
      requireUserId()
      requireUserEmail()
      projectsCollection().document(projectId).update(
        mapOf(
          "reportManagerName" to managerName.trim().take(80),
          "reportRecipientEmail" to recipientEmail.trim().take(300),
          "reportCcEmails" to ccEmails.trim().take(500),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, docPath)
      Result.failure(e)
    }
  }

  suspend fun syncCurrentUserProfileInProjects(projects: List<Project>) {
    val user = auth.currentUser ?: return
    val emailLower = user.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return
    val displayName = user.displayName?.trim().orEmpty().take(100)
    val photoUrl = user.photoUrl?.toString().orEmpty().take(500)

    projects.forEach { project ->
      val existing = project.memberProfiles.firstOrNull { it.email.equals(emailLower, ignoreCase = true) }
      val expectedRole = project.roleFor(emailLower, user.uid)
      val effectiveName = displayName.ifBlank { existing?.displayName.orEmpty() }.take(100)
      val effectivePhoto = photoUrl.ifBlank { existing?.photoUrl.orEmpty() }.take(500)
      val existingRoster = project.crewRoster.firstOrNull { it.normalizedEmail == emailLower }
      val fallbackPrefix = emailLower.substringBefore("@")
      val rosterNeedsUpdate = effectiveName.isNotBlank() && (
        existingRoster == null ||
          existingRoster.displayName.isBlank() ||
          existingRoster.displayName.equals(fallbackPrefix, ignoreCase = true)
        )
      val profileNeedsUpdate = existing == null ||
        (displayName.isNotBlank() && existing.displayName != displayName) ||
        (photoUrl.isNotBlank() && existing.photoUrl != photoUrl) ||
        existing.resolvedRole != expectedRole
      if (profileNeedsUpdate || rosterNeedsUpdate) {
        try {
          val updatedList = project.memberProfiles
            .filterNot { it.email.equals(emailLower, ignoreCase = true) } +
            MemberProfile(
              email = emailLower,
              displayName = effectiveName,
              photoUrl = effectivePhoto,
              role = expectedRole.name,
            )
          val updates = mutableMapOf<String, Any>(
            "memberProfiles" to updatedList.map { it.toMap() },
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (rosterNeedsUpdate) {
            val updatedRoster = (
              project.crewRoster.filterNot { it.normalizedEmail == emailLower } +
                CrewMember(email = emailLower, displayName = effectiveName)
              ).take(60)
            updates["crewRoster"] = updatedRoster.map { it.toMap() }
          }
          projectsCollection().document(project.id).update(updates).awaitQueued()
        } catch (e: CancellationException) {
          throw e
        } catch (e: Exception) {
          handleFirestoreError(e, OperationType.UPDATE, "projects/${project.id}")
        }
      }
    }
  }

  suspend fun addTasksBatch(
    project: Project,
    specs: List<NewTaskSpec>,
    existingTasks: List<ProjectTask>,
  ): Result<Unit> {
    var path = "projects/${project.id}/tasks"
    return try {
      requireUserId()
      require(project.id.isNotBlank())
      val validSpecs = specs.filter { it.title.trim().isNotEmpty() }.take(200)
      if (validSpecs.isEmpty()) return Result.success(Unit)

      val baseOrder = (existingTasks.maxOfOrNull { it.sortOrder } ?: -1L) + 1L
      val createdTaskModels = mutableListOf<ProjectTask>()
      val taskPayloads = validSpecs.mapIndexed { idx, spec ->
        val cleanTitle = spec.title.trim().take(100)
        val cleanSubtitle = spec.subtitle.trim().take(100)
        val cleanStages = normalizeTaskStagesForSave(spec.stages)
        val order = (baseOrder + idx).coerceIn(0L, 1_000_000L)
        val initialProgress = calculateStagesProgress(cleanStages)
        val taskRef = tasksCollection(project.id).document()
        val projectAdmins = project.resolvedAdminEmails()
        createdTaskModels.add(
          ProjectTask(
            id = taskRef.id,
            ownerId = project.ownerId,
            projectId = project.id,
            memberEmails = project.memberEmails,
            editorEmails = project.editorEmails,
            bodegueroEmails = project.bodegueroEmails,
            supervisorEmails = project.supervisorEmails,
            adminEmails = projectAdmins,
            title = cleanTitle,
            subtitle = cleanSubtitle,
            sortOrder = order,
            progressPercent = initialProgress,
            stages = cleanStages,
          )
        )
        val payload = mapOf(
          "ownerId" to project.ownerId,
          "projectId" to project.id,
          "memberEmails" to project.memberEmails,
          "editorEmails" to project.editorEmails,
          "bodegueroEmails" to project.bodegueroEmails,
          "supervisorEmails" to project.supervisorEmails,
          "adminEmails" to projectAdmins,
          "title" to cleanTitle,
          "subtitle" to cleanSubtitle,
          "sortOrder" to order,
          "progressPercent" to initialProgress,
          "stages" to cleanStages.map { it.toMap() },
          "firstPartDate" to "",
          "secondPartDate" to "",
          "hoistResult" to "",
          "observation" to "",
          "deleted" to false,
          "deletedAtMillis" to 0L,
          "deletedByEmail" to "",
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        taskRef to payload
      }

      val updatedSummary = computeProjectSummary(existingTasks + createdTaskModels, project.resolvedType)
      val projectRef = projectsCollection().document(project.id)
      path = projectRef.path

      val chunks = taskPayloads.chunked(400)
      chunks.forEachIndexed { chunkIndex, chunk ->
        val batch = db.batch()
        chunk.forEach { (ref, data) -> batch.set(ref, data) }
        if (chunkIndex == chunks.lastIndex) {
          batch.update(projectRef, summaryUpdateMap(updatedSummary))
        }
        batch.commit().awaitQueued()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun updateHoistDates(
    project: Project,
    taskId: String,
    firstPartDate: String,
    secondPartDate: String,
    hoistResult: String,
    allTasks: List<ProjectTask>,
  ): Result<Unit> {
    var path = "projects/${project.id}/tasks/$taskId"
    return try {
      requireUserId()
      require(project.id.isNotBlank() && taskId.isNotBlank())
      val cleanFirst = firstPartDate.trim().take(32)
      val cleanSecond = secondPartDate.trim().take(32)
      val cleanResult = if (cleanSecond.isBlank()) "" else hoistResult.trim()
      val newPercent = calculateHoistPercent(cleanFirst, cleanSecond, cleanResult)

      val taskRef = tasksCollection(project.id).document(taskId)
      val projectRef = projectsCollection().document(project.id)
      path = taskRef.path

      val projectedTasks = allTasks.map {
        if (it.id == taskId) {
          it.copy(
            firstPartDate = cleanFirst,
            secondPartDate = cleanSecond,
            hoistResult = cleanResult,
            progressPercent = newPercent,
          )
        } else {
          it
        }
      }
      val summary = computeProjectSummary(projectedTasks, ProjectType.POLIPASTO)

      val batch = db.batch()
      batch.update(
        taskRef,
        mapOf(
          "firstPartDate" to cleanFirst,
          "secondPartDate" to cleanSecond,
          "hoistResult" to cleanResult,
          "progressPercent" to newPercent,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      batch.update(projectRef, summaryUpdateMap(summary))
      batch.commit().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateHoistObservation(
    projectId: String,
    taskId: String,
    observation: String,
  ): Result<Unit> {
    val path = "projects/$projectId/tasks/$taskId"
    return try {
      requireUserId()
      require(projectId.isNotBlank() && taskId.isNotBlank())
      val cleanObs = observation.trim().take(150)
      tasksCollection(projectId).document(taskId).update(
        mapOf(
          "observation" to cleanObs,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun addTaskVoiceNote(
    project: Project,
    task: ProjectTask,
    mimeType: String,
    audioBase64: String,
    durationMs: Long,
    knownWorkerProfiles: List<WorkerProfile> = emptyList(),
  ): Result<String> {
    var path = "projects/${project.id}/tasks/${task.id}/voiceNotes"
    return try {
      val uid = requireUserId()
      val email = requireUserEmail()
      val cleanB64 = audioBase64.trim()
      require(project.id.isNotBlank() && task.id.isNotBlank()) { "Proyecto o turbina inválido" }
      require(cleanB64.length in 16..700_000) {
        "La nota de voz supera el límite permitido (máx. 700 KB Base64)."
      }
      val allowedMimes = setOf("audio/mp4", "audio/webm", "audio/webm;codecs=opus", "audio/ogg", "audio/aac")
      val safeMime = mimeType.trim().lowercase(Locale.ROOT).let {
        if (it in allowedMimes) it else "audio/mp4"
      }
      val safeDuration = durationMs.coerceIn(0L, 180_000L)
      val matchedFicha = resolveWorkerProfileForIdentity(knownWorkerProfiles, email = email)
      val authorName = (
        matchedFicha?.displayName?.takeIf { it.isNotBlank() }
          ?: auth.currentUser?.displayName?.trim()?.takeIf { it.isNotBlank() }
          ?: email.substringBefore("@")
        ).take(100)

      val docRef = taskVoiceNotesCollection(project.id, task.id).document()
      path = docRef.path
      val ownerValue = project.ownerId.ifBlank { uid }
      val memberEmails = (listOf(email, project.ownerEmail) + project.memberEmails + project.resolvedAdminEmails())
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
        .distinct()
        .take(30)
      val editorEmails = (project.editorEmails + project.ownerEmail)
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
        .distinct()
        .take(30)
      val bodegueroEmails = project.bodegueroEmails
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
        .distinct()
        .take(30)
      val supervisorEmails = project.supervisorEmails
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
        .distinct()
        .take(30)
      val adminEmails = project.resolvedAdminEmails()
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
        .distinct()
        .take(30)

      docRef.set(
        mapOf(
          "ownerId" to ownerValue,
          "projectId" to project.id,
          "taskId" to task.id,
          "memberEmails" to memberEmails,
          "editorEmails" to editorEmails,
          "bodegueroEmails" to bodegueroEmails,
          "supervisorEmails" to supervisorEmails,
          "adminEmails" to adminEmails,
          "authorEmail" to email,
          "authorName" to authorName.take(100),
          "mimeType" to safeMime,
          "audioBase64" to cleanB64,
          "durationMs" to safeDuration,
          "createdAtMillis" to System.currentTimeMillis(),
          "deleted" to false,
          "deletedAtMillis" to 0L,
          "deletedByEmail" to "",
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(docRef.id)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteTaskVoiceNote(
    projectId: String,
    taskId: String,
    noteId: String,
  ): Result<Unit> {
    val path = "projects/$projectId/tasks/$taskId/voiceNotes/$noteId"
    return try {
      requireUserId()
      val email = requireUserEmail()
      require(projectId.isNotBlank() && taskId.isNotBlank() && noteId.isNotBlank())
      taskVoiceNotesCollection(projectId, taskId).document(noteId).update(
        mapOf(
          "deleted" to true,
          "deletedAtMillis" to System.currentTimeMillis(),
          "deletedByEmail" to email,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateTaskStages(
    project: Project,
    task: ProjectTask,
    newStages: List<TaskStage>,
    allTasks: List<ProjectTask>,
    preRepairWorkDays: List<com.example.model.TaskStageWorkDay>? = null,
    calibratedProgressPercent: Double? = null,
    updateCalibrationAndPreWork: Boolean = false,
  ): Result<Unit> {
    var path = "projects/${project.id}/tasks/${task.id}"
    return try {
      requireUserId()
      require(project.id.isNotBlank() && task.id.isNotBlank())
      val cleanStages = normalizeTaskStagesForSave(newStages)
      val newPercent = calculateStagesProgress(cleanStages)
      val cleanPreRepair = if (updateCalibrationAndPreWork) {
        com.example.model.normalizeStageWorkDays(preRepairWorkDays.orEmpty())
      } else {
        task.preRepairWorkDays
      }
      val cleanCalibrated = if (updateCalibrationAndPreWork) {
        com.example.model.normalizeOptionalPercent(calibratedProgressPercent)
      } else {
        task.calibratedProgressPercent
      }
      if (project.resolvedType == ProjectType.REPARACION) {
        val monotonicError = com.example.model.validateMonotonicRepairTaskPercents(cleanPreRepair, cleanStages)
        if (monotonicError != null) {
          return Result.failure(IllegalArgumentException(monotonicError))
        }
      }

      val taskRef = tasksCollection(project.id).document(task.id)
      val projectRef = projectsCollection().document(project.id)
      path = taskRef.path

      val projectedTasks = allTasks.map {
        if (it.id == task.id) {
          it.copy(
            stages = cleanStages,
            progressPercent = newPercent,
            preRepairWorkDays = cleanPreRepair,
            calibratedProgressPercent = cleanCalibrated,
          )
        } else {
          it
        }
      }
      val summary = computeProjectSummary(projectedTasks, project.resolvedType)

      val updatePayload = mutableMapOf<String, Any>(
        "stages" to cleanStages.map { it.toMap() },
        "progressPercent" to newPercent,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      if (updateCalibrationAndPreWork) {
        updatePayload["preRepairWorkDays"] = cleanPreRepair.map { it.toMap() }
        updatePayload["calibratedProgressPercent"] = cleanCalibrated ?: FieldValue.delete()
      }

      val batch = db.batch()
      batch.update(taskRef, updatePayload)
      batch.update(projectRef, summaryUpdateMap(summary))
      batch.commit().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateRepairBladeDetails(
    project: Project,
    task: ProjectTask,
    title: String,
    subtitle: String,
    sortOrder: Long,
    observation: String,
    newStages: List<TaskStage>,
    allTasks: List<ProjectTask>,
  ): Result<Unit> {
    var path = "projects/${project.id}/tasks/${task.id}"
    return try {
      requireUserId()
      require(project.id.isNotBlank() && task.id.isNotBlank())
      val cleanTitle = title.trim().take(100)
      require(cleanTitle.isNotEmpty()) { "El nombre de la pala no puede estar vacío" }
      val cleanSubtitle = subtitle.trim().take(100)
      val cleanSortOrder = sortOrder.coerceIn(0L, 1_000_000L)
      val cleanObs = observation.trim().take(150)
      val cleanStages = normalizeTaskStagesForSave(newStages)
      require(cleanStages.isNotEmpty()) { "La pala debe conservar al menos un procedimiento" }
      val newPercent = calculateStagesProgress(cleanStages)

      val taskRef = tasksCollection(project.id).document(task.id)
      val projectRef = projectsCollection().document(project.id)
      path = taskRef.path

      val projectedTasks = allTasks.map {
        if (it.id == task.id) {
          it.copy(
            title = cleanTitle,
            subtitle = cleanSubtitle,
            sortOrder = cleanSortOrder,
            observation = cleanObs,
            stages = cleanStages,
            progressPercent = newPercent,
          )
        } else {
          it
        }
      }
      val summary = computeProjectSummary(projectedTasks, project.resolvedType)

      val batch = db.batch()
      batch.update(
        taskRef,
        mapOf(
          "title" to cleanTitle,
          "subtitle" to cleanSubtitle,
          "sortOrder" to cleanSortOrder,
          "observation" to cleanObs,
          "stages" to cleanStages.map { it.toMap() },
          "progressPercent" to newPercent,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      batch.update(projectRef, summaryUpdateMap(summary))
      batch.commit().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun moveTaskToTrash(
    project: Project,
    taskId: String,
    allTasks: List<ProjectTask>,
  ): Result<Unit> {
    var path = "projects/${project.id}/tasks/$taskId"
    return try {
      requireUserId()
      val emailLower = requireUserEmail()
      val taskRef = tasksCollection(project.id).document(taskId)
      val projectRef = projectsCollection().document(project.id)
      path = taskRef.path

      val projected = allTasks.map {
        if (it.id == taskId) it.copy(deleted = true) else it
      }
      val summary = computeProjectSummary(projected, project.resolvedType)

      val batch = db.batch()
      batch.update(
        taskRef,
        mapOf(
          "deleted" to true,
          "deletedAtMillis" to System.currentTimeMillis(),
          "deletedByEmail" to emailLower,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      batch.update(projectRef, summaryUpdateMap(summary))
      batch.commit().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun restoreTaskFromTrash(
    project: Project,
    taskId: String,
  ): Result<Unit> {
    var path = "projects/${project.id}/tasks/$taskId"
    return try {
      requireUserId()
      val emailLower = requireUserEmail()
      val taskRef = tasksCollection(project.id).document(taskId)
      val projectRef = projectsCollection().document(project.id)
      path = taskRef.path

      val allTasks = tasksCollection(project.id)
        .whereArrayContains("memberEmails", emailLower)
        .get()
        .await()
        .toObjects(ProjectTask::class.java)

      val projected = allTasks.map {
        if (it.id == taskId) it.copy(deleted = false) else it
      }
      val summary = computeProjectSummary(projected, project.resolvedType)

      val batch = db.batch()
      batch.update(
        taskRef,
        mapOf(
          "deleted" to false,
          "deletedAtMillis" to 0L,
          "deletedByEmail" to "",
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      batch.update(projectRef, summaryUpdateMap(summary))
      batch.commit().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun permanentlyDeleteTask(
    project: Project,
    taskId: String,
  ): Result<Unit> {
    val path = "projects/${project.id}/tasks/$taskId"
    return try {
      requireUserId()
      val emailLower = requireUserEmail()
      val taskRef = tasksCollection(project.id).document(taskId)
      val projectRef = projectsCollection().document(project.id)

      val allTasks = tasksCollection(project.id)
        .whereArrayContains("memberEmails", emailLower)
        .get()
        .await()
        .toObjects(ProjectTask::class.java)
      val remaining = allTasks.filterNot { it.id == taskId }
      val summary = computeProjectSummary(remaining, project.resolvedType)

      val batch = db.batch()
      batch.delete(taskRef)
      batch.update(projectRef, summaryUpdateMap(summary))
      batch.commit().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun loadDeletedTasksAcrossProjects(projects: List<Project>): Result<List<DeletedTaskEntry>> {
    return try {
      requireUserId()
      val emailLower = requireUserEmail()
      val entries = mutableListOf<DeletedTaskEntry>()
      projects.filter { !it.deleted }.forEach { project ->
        val deletedTasks = tasksCollection(project.id)
          .whereArrayContains("memberEmails", emailLower)
          .get()
          .await()
          .toObjects(ProjectTask::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
          .filter { it.deleted }
        deletedTasks.forEach { task ->
          entries.add(DeletedTaskEntry(project = project, task = task))
        }
      }
      entries.sortByDescending { it.task.deletedAtMillis }
      Result.success(entries)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.LIST, "projects/*/tasks")
      Result.failure(e)
    }
  }

  suspend fun buildBackupBundle(
    projects: List<Project>,
    includeLargePhotos: Boolean = true,
  ): Result<BackupBundle> {
    val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sin sesión"))
    val emailLower = requireUserEmail()
    return try {
      val activeProjects = projects.filter { !it.deleted }
      val entries = mutableListOf<ProjectBackupEntry>()

      activeProjects.forEach { project ->
        val tasks = tasksCollection(project.id)
          .whereArrayContains("memberEmails", emailLower)
          .get()
          .await()
          .toObjects(ProjectTask::class.java)
          .filter { !it.deleted }
          .take(500)

        val attendance = runCatching {
          attendanceCollection(project.id)
            .whereArrayContains("memberEmails", emailLower)
            .get()
            .await()
            .toObjects(AttendanceRecord::class.java)
            .sortedWith(compareByDescending<AttendanceRecord> { it.dateKey }.thenBy { it.userName })
        }.getOrDefault(emptyList())

        val crews = runCatching {
          crewsCollection(project.id)
            .whereArrayContains("memberEmails", emailLower)
            .get()
            .await()
            .toObjects(AttendanceCrew::class.java)
        }.getOrDefault(emptyList())

        entries.add(
          ProjectBackupEntry(
            originalProjectId = project.id,
            name = project.name,
            code = project.code,
            siteName = project.siteName,
            projectType = project.projectType,
            displaced = project.displaced,
            overtimePolicy = project.overtimePolicy,
            reportManagerName = project.reportManagerName,
            reportRecipientEmail = project.reportRecipientEmail,
            reportCcEmails = project.reportCcEmails,
            attendanceExemptEmails = project.attendanceExemptEmails,
            crewRoster = project.crewRoster,
            tasks = tasks,
            attendance = attendance,
            crews = crews,
          )
        )
      }

      val workersMap = linkedMapOf<String, WorkerProfile>()
      runCatching {
        workerProfilesCollection()
          .whereEqualTo("email", emailLower)
          .get()
          .await()
          .toObjects(WorkerProfile::class.java)
          .forEach { wp -> workersMap[wp.normalizedEmail] = wp }
      }
      runCatching {
        workerProfilesCollection()
          .whereArrayContains("adminEmails", emailLower)
          .get()
          .await()
          .toObjects(WorkerProfile::class.java)
          .forEach { wp -> workersMap[wp.normalizedEmail] = wp }
      }

      val cleanWorkers = workersMap.values.map { wp ->
        if (includeLargePhotos || wp.photoUrl.length <= 500) wp else wp.copy(photoUrl = "")
      }

      Result.success(
        BackupBundle(
          exportedAtMillis = System.currentTimeMillis(),
          exportedByEmail = emailLower,
          projects = entries,
          workerProfiles = cleanWorkers,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.LIST, "users/$uid/backups")
      Result.failure(e)
    }
  }

  suspend fun createBackup(
    triggerType: String,
    projects: List<Project>,
  ): Result<BackupRecord> {
    val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sin sesión"))
    val backupRef = backupsCollection(uid).document()
    return try {
      val bundle = buildBackupBundle(projects, includeLargePhotos = false).getOrThrow()
      val nowMillis = System.currentTimeMillis()
      val formatter = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
      val prefixLabel = if (triggerType == "AUTO_24H") "Auto 24h" else "Manual"
      val label = "$prefixLabel · ${formatter.format(Date(nowMillis))}"

      val totalTaskCount = bundle.projects.sumOf { it.tasks.size.toLong() }
      val snapshotPayloads = bundle.projects.mapIndexed { idx, entry ->
        val projectMap = BackupCodec.projectEntryToSnapshotProjectMap(
          entry = entry,
          workerProfilesSummary = if (idx == 0) bundle.workerProfiles else emptyList(),
        )
        val tasksList = entry.tasks.take(500).map { t ->
          mapOf(
            "taskId" to t.id,
            "title" to t.title.take(100),
            "subtitle" to t.subtitle.take(100),
            "sortOrder" to t.sortOrder,
            "progressPercent" to t.progressPercent,
            "firstPartDate" to t.firstPartDate.take(32),
            "secondPartDate" to t.secondPartDate.take(32),
            "hoistResult" to BackupCodec.sanitizeHoistResult(t.hoistResult),
            "observation" to t.observation.take(150),
            "stages" to t.stages.take(30).map { it.toMap() },
          )
        }
        entry.originalProjectId to mapOf(
          "userId" to uid,
          "originalProjectId" to entry.originalProjectId,
          "projectData" to projectMap,
          "tasksData" to tasksList,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      }

      val recordMap = mapOf(
        "userId" to uid,
        "triggerType" to triggerType,
        "createdAtMillis" to nowMillis,
        "projectCount" to bundle.projects.size.toLong().coerceIn(0L, 500L),
        "taskCount" to totalTaskCount.coerceIn(0L, 10_000L),
        "label" to label.take(120),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )

      val headBatch = db.batch()
      headBatch.set(backupRef, recordMap)
      snapshotPayloads.take(350).forEach { (projId, snapMap) ->
        headBatch.set(backupRef.collection("snapshots").document(projId), snapMap)
      }
      headBatch.commit().await()

      if (snapshotPayloads.size > 350) {
        snapshotPayloads.drop(350).chunked(350).forEach { chunk ->
          val extraBatch = db.batch()
          chunk.forEach { (projId, snapMap) ->
            extraBatch.set(backupRef.collection("snapshots").document(projId), snapMap)
          }
          extraBatch.commit().await()
        }
      }

      pruneOldAutoBackups(uid)

      Result.success(
        BackupRecord(
          id = backupRef.id,
          userId = uid,
          triggerType = triggerType,
          createdAtMillis = nowMillis,
          projectCount = bundle.projects.size.toLong(),
          taskCount = totalTaskCount,
          label = label,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, backupRef.path)
      Result.failure(e)
    }
  }

  private suspend fun pruneOldAutoBackups(uid: String) {
    try {
      val autoBackups = backupsCollection(uid)
        .get()
        .await()
        .toObjects(BackupRecord::class.java)
        .filter { it.triggerType == "AUTO_24H" }
        .sortedByDescending { it.createdAtMillis }
      if (autoBackups.size > 10) {
        autoBackups.drop(10).forEach { old ->
          deleteBackup(old.id)
        }
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // Best-effort pruning
    }
  }

  suspend fun loadCloudBackupBundle(backupId: String): Result<BackupBundle> {
    val uid = requireUserId()
    val emailLower = requireUserEmail()
    val backupRef = backupsCollection(uid).document(backupId)
    return try {
      val backupDoc = backupRef.get().await()
      val createdMillis = backupDoc.getLong("createdAtMillis") ?: System.currentTimeMillis()
      val snapshots = backupRef.collection("snapshots").get().await().documents
      val entries = mutableListOf<ProjectBackupEntry>()
      val workerMap = linkedMapOf<String, WorkerProfile>()

      snapshots.forEach { snapDoc ->
        val origProjId = snapDoc.getString("originalProjectId") ?: snapDoc.id
        @Suppress("UNCHECKED_CAST")
        val pData = snapDoc.get("projectData") as? Map<String, Any?> ?: return@forEach
        @Suppress("UNCHECKED_CAST")
        val tList = snapDoc.get("tasksData") as? List<Map<String, Any?>> ?: emptyList()
        val (entry, workers) = BackupCodec.snapshotDocToProjectEntry(origProjId, pData, tList)
        entries.add(entry)
        workers.forEach { wp -> workerMap[wp.normalizedEmail] = wp }
      }

      Result.success(
        BackupBundle(
          exportedAtMillis = createdMillis,
          exportedByEmail = emailLower,
          projects = entries,
          workerProfiles = workerMap.values.toList(),
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.GET, backupRef.path)
      Result.failure(e)
    }
  }

  suspend fun restoreBackup(
    backupId: String,
    mode: BackupRestoreMode = BackupRestoreMode.RESTORE_IN_PLACE,
  ): Result<BackupRestoreSummary> {
    return loadCloudBackupBundle(backupId).fold(
      onSuccess = { bundle -> restoreBackupBundle(bundle, mode) },
      onFailure = { Result.failure(it) },
    )
  }

  suspend fun restoreBackupBundle(
    bundle: BackupBundle,
    mode: BackupRestoreMode = BackupRestoreMode.RESTORE_IN_PLACE,
  ): Result<BackupRestoreSummary> {
    val uid = requireUserId()
    val emailLower = requireUserEmail()
    val actorName = auth.currentUser?.displayName?.trim()?.takeIf { it.isNotBlank() }
      ?: emailLower.substringBefore("@")
    val ownerProfile = currentUserProfile(CollaboratorRole.OWNER)

    return try {
      var restoredProjects = 0
      var restoredTasks = 0
      var restoredAttendance = 0
      var restoredCrews = 0
      var restoredWorkers = 0
      var firstAdminProjectId: String? = null
      var firstAdminList: List<String> = listOf(emailLower)

      for (entry in bundle.projects) {
        val candidateExistingSnap = if (
          mode == BackupRestoreMode.RESTORE_IN_PLACE &&
          BackupCodec.isValidFirestoreId(entry.originalProjectId)
        ) {
          runCatching { projectsCollection().document(entry.originalProjectId).get().await() }.getOrNull()
        } else {
          null
        }

        val existingObj = candidateExistingSnap?.takeIf { it.exists() }?.toObject(Project::class.java)
        val canUpdateInPlace = existingObj != null && existingObj.isAdmin(emailLower, uid)

        val targetProjRef = when {
          mode == BackupRestoreMode.RESTORE_AS_COPIES -> projectsCollection().document()
          candidateExistingSnap != null && !candidateExistingSnap.exists() ->
            projectsCollection().document(entry.originalProjectId)
          canUpdateInPlace -> candidateExistingSnap!!.reference
          else -> projectsCollection().document()
        }
        val creatingNewProject = existingObj == null || !canUpdateInPlace

        val members = if (!creatingNewProject && existingObj != null) {
          (existingObj.memberEmails + emailLower).map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.distinct().take(30)
        } else {
          listOf(emailLower)
        }
        val editors = if (!creatingNewProject && existingObj != null) {
          (existingObj.editorEmails + emailLower).map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.distinct().take(30)
        } else {
          listOf(emailLower)
        }
        val bodegueros = if (!creatingNewProject && existingObj != null) existingObj.bodegueroEmails.distinct().take(30) else emptyList()
        val supervisors = if (!creatingNewProject && existingObj != null) existingObj.supervisorEmails.distinct().take(30) else emptyList()
        val admins = if (!creatingNewProject && existingObj != null) existingObj.resolvedAdminEmails().take(30) else listOf(emailLower)
        val isApproverAdmin = creatingNewProject || (existingObj != null && existingObj.adminTierForEmail(emailLower) != AdminTier.CORPORATE)
        val ownerId = if (!creatingNewProject && existingObj != null) existingObj.ownerId.ifBlank { uid } else uid
        val ownerEmail = if (!creatingNewProject && existingObj != null) existingObj.ownerEmail.ifBlank { emailLower } else emailLower

        if (firstAdminProjectId == null) {
          firstAdminProjectId = targetProjRef.id
          firstAdminList = admins
        }

        val projType = ProjectType.fromRaw(entry.projectType)
        val summary = computeProjectSummary(entry.tasks, projType)
        val restoredName = if (mode == BackupRestoreMode.RESTORE_AS_COPIES && !entry.name.endsWith("(Copia)")) {
          "${entry.name.trim().take(71)} (Copia)"
        } else {
          entry.name.trim().ifBlank { "Proyecto restaurado" }.take(80)
        }

        val childOps = mutableListOf<(com.google.firebase.firestore.WriteBatch) -> Unit>()

        entry.tasks.take(500).forEach { task ->
          val cleanStages = normalizeTaskStagesForSave(task.stages.filter { it.name.trim().isNotEmpty() }).map { it.toMap() }
          val cleanPreRepair = com.example.model.normalizeStageWorkDays(task.preRepairWorkDays).map { it.toMap() }
          val cleanCalibrated = com.example.model.normalizeOptionalPercent(task.calibratedProgressPercent)
          val useTaskId = !creatingNewProject && BackupCodec.isValidFirestoreId(task.id)
          val targetTaskRef = if (useTaskId) {
            targetProjRef.collection("tasks").document(task.id)
          } else {
            targetProjRef.collection("tasks").document()
          }
          val existingTaskSnap = if (useTaskId) runCatching { targetTaskRef.get().await() }.getOrNull() else null
          if (existingTaskSnap == null || !existingTaskSnap.exists()) {
            childOps.add { b ->
              val payload = buildMap<String, Any> {
                put("ownerId", ownerId)
                put("projectId", targetProjRef.id)
                put("memberEmails", members)
                put("editorEmails", editors)
                if (bodegueros.isNotEmpty()) put("bodegueroEmails", bodegueros)
                if (supervisors.isNotEmpty()) put("supervisorEmails", supervisors)
                put("adminEmails", admins)
                put("title", task.title.trim().ifBlank { "WTG" }.take(100))
                put("subtitle", task.subtitle.trim().take(100))
                put("sortOrder", task.sortOrder.coerceIn(0L, 1_000_000L))
                put("progressPercent", task.progressPercent.coerceIn(0L, 100L))
                put("stages", cleanStages)
                if (cleanPreRepair.isNotEmpty()) put("preRepairWorkDays", cleanPreRepair)
                if (cleanCalibrated != null) put("calibratedProgressPercent", cleanCalibrated)
                put("firstPartDate", task.firstPartDate.trim().take(32))
                put("secondPartDate", task.secondPartDate.trim().take(32))
                put("hoistResult", BackupCodec.sanitizeHoistResult(task.hoistResult))
                put("observation", task.observation.trim().take(150))
                put("deleted", false)
                put("deletedAtMillis", 0L)
                put("deletedByEmail", "")
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
              }
              b.set(targetTaskRef, payload)
            }
          } else {
            childOps.add { b ->
              val updatePayload = mutableMapOf<String, Any>(
                "title" to task.title.trim().ifBlank { "WTG" }.take(100),
                "subtitle" to task.subtitle.trim().take(100),
                "sortOrder" to task.sortOrder.coerceIn(0L, 1_000_000L),
                "progressPercent" to task.progressPercent.coerceIn(0L, 100L),
                "stages" to cleanStages,
                "preRepairWorkDays" to cleanPreRepair,
                "calibratedProgressPercent" to (cleanCalibrated ?: FieldValue.delete()),
                "firstPartDate" to task.firstPartDate.trim().take(32),
                "secondPartDate" to task.secondPartDate.trim().take(32),
                "hoistResult" to BackupCodec.sanitizeHoistResult(task.hoistResult),
                "observation" to task.observation.trim().take(150),
                "deleted" to false,
                "deletedAtMillis" to 0L,
                "deletedByEmail" to "",
                "updatedAt" to FieldValue.serverTimestamp(),
              )
              b.update(targetTaskRef, updatePayload)
            }
          }
          restoredTasks++
        }

        entry.attendance.forEach { rec ->
          val cleanUserEmail = rec.normalizedEmail.ifBlank { emailLower }.take(120)
          val docId = if (!creatingNewProject && BackupCodec.isValidFirestoreId(rec.id)) {
            rec.id
          } else {
            attendanceDocId(cleanUserEmail, rec.dateKey)
          }
          val targetAttRef = targetProjRef.collection("attendance").document(docId)
          val existingAttSnap = if (!creatingNewProject) {
            runCatching { targetAttRef.get().await() }.getOrNull()
          } else {
            null
          }

          val resolvedWt = rec.resolvedWorkType
          val resolvedMod = if (resolvedWt == AttendanceWorkType.PROYECTO) rec.resolvedModality else AttendanceModality.NORMAL
          val resolvedPlace = when (resolvedWt) {
            AttendanceWorkType.PROYECTO -> restoredName
            AttendanceWorkType.CASA -> "En casa"
            else -> resolvedWt.excelLabel
          }.take(80)
          val resolvedCode = if (resolvedWt.fixedCode.isNotBlank()) {
            resolvedWt.fixedCode
          } else {
            rec.projectCode.ifBlank { entry.code }.trim().take(30)
          }

          if (existingAttSnap == null || !existingAttSnap.exists()) {
            childOps.add { b ->
              val payload = buildMap<String, Any> {
                put("ownerId", ownerId)
                put("userId", rec.userId.takeIf { it.isNotBlank() } ?: if (cleanUserEmail == emailLower) uid else attendanceMemberKeyId(cleanUserEmail))
                put("userEmail", cleanUserEmail)
                put("userName", rec.userName.trim().ifBlank { cleanUserEmail.substringBefore("@") }.take(100))
                put("markedByEmail", rec.markedByEmail.trim().lowercase(Locale.ROOT).ifBlank { emailLower }.take(120))
                put("markedByName", rec.markedByName.trim().ifBlank { actorName }.take(100))
                put("markedAtMillis", rec.markedAtMillis.coerceAtLeast(0L))
                put("projectId", targetProjRef.id)
                put("projectName", resolvedPlace)
                put("projectCode", resolvedCode)
                put("workType", resolvedWt.name)
                put("modality", resolvedMod.name)
                put("memberEmails", members)
                put("editorEmails", editors)
                if (bodegueros.isNotEmpty()) put("bodegueroEmails", bodegueros)
                if (supervisors.isNotEmpty()) put("supervisorEmails", supervisors)
                put("adminEmails", admins)
                put("dateKey", rec.dateKey)
                put("displayDate", BackupCodec.sanitizeDisplayDate(rec.displayDate, rec.dateKey))
                put("monthKey", BackupCodec.sanitizeMonthKey(rec.monthKey, rec.dateKey))
                put("entryTime", BackupCodec.sanitizeTimeOrEmpty(rec.entryTime))
                put("lunchTime", BackupCodec.sanitizeTimeOrEmpty(rec.lunchTime))
                put("exitTime", BackupCodec.sanitizeTimeOrEmpty(rec.exitTime))
                rec.entryLat?.let { put("entryLat", it) }
                rec.entryLon?.let { put("entryLon", it) }
                rec.exitLat?.let { put("exitLat", it) }
                rec.exitLon?.let { put("exitLon", it) }
                put("holiday", if (resolvedWt == AttendanceWorkType.CASA) false else rec.holiday)
                put("note", rec.note.trim().take(150))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
              }
              b.set(targetAttRef, payload)
            }
            restoredAttendance++
          } else if (isApproverAdmin) {
            childOps.add { b ->
              b.update(
                targetAttRef,
                mapOf(
                  "userName" to rec.userName.trim().ifBlank { cleanUserEmail.substringBefore("@") }.take(100),
                  "markedByEmail" to rec.markedByEmail.trim().lowercase(Locale.ROOT).ifBlank { emailLower }.take(120),
                  "markedByName" to rec.markedByName.trim().ifBlank { actorName }.take(100),
                  "markedAtMillis" to rec.markedAtMillis.coerceAtLeast(0L),
                  "projectName" to resolvedPlace,
                  "projectCode" to resolvedCode,
                  "workType" to resolvedWt.name,
                  "modality" to resolvedMod.name,
                  "dateKey" to rec.dateKey,
                  "displayDate" to BackupCodec.sanitizeDisplayDate(rec.displayDate, rec.dateKey),
                  "monthKey" to BackupCodec.sanitizeMonthKey(rec.monthKey, rec.dateKey),
                  "entryTime" to BackupCodec.sanitizeTimeOrEmpty(rec.entryTime),
                  "lunchTime" to BackupCodec.sanitizeTimeOrEmpty(rec.lunchTime),
                  "exitTime" to BackupCodec.sanitizeTimeOrEmpty(rec.exitTime),
                  "holiday" to (if (resolvedWt == AttendanceWorkType.CASA) false else rec.holiday),
                  "note" to rec.note.trim().take(150),
                  "updatedAt" to FieldValue.serverTimestamp(),
                )
              )
            }
            restoredAttendance++
          }
        }

        entry.crews.take(50).forEach { crew ->
          val cleanMembers = crew.members.take(30).filter { it.normalizedEmail.isNotBlank() || it.displayName.isNotBlank() }
          if (crew.name.isBlank() || cleanMembers.isEmpty()) return@forEach
          val targetCrewRef = if (!creatingNewProject && BackupCodec.isValidFirestoreId(crew.id)) {
            targetProjRef.collection("crews").document(crew.id)
          } else {
            targetProjRef.collection("crews").document()
          }
          val existingCrew = if (!creatingNewProject && BackupCodec.isValidFirestoreId(crew.id)) {
            runCatching { targetCrewRef.get().await() }.getOrNull()
          } else {
            null
          }
          if (existingCrew == null || !existingCrew.exists()) {
            childOps.add { b ->
              val payload = buildMap<String, Any> {
                put("ownerId", ownerId)
                put("projectId", targetProjRef.id)
                put("name", crew.name.trim().take(60))
                put("memberEmails", members)
                put("editorEmails", editors)
                if (bodegueros.isNotEmpty()) put("bodegueroEmails", bodegueros)
                if (supervisors.isNotEmpty()) put("supervisorEmails", supervisors)
                put("adminEmails", admins)
                put(
                  "members",
                  cleanMembers.map { m ->
                    mapOf(
                      "email" to m.normalizedEmail.ifBlank { m.displayName.lowercase(Locale.ROOT) }.take(120),
                      "displayName" to m.bestLabel().take(100),
                    )
                  }
                )
                put("createdByEmail", emailLower)
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
              }
              b.set(targetCrewRef, payload)
            }
            restoredCrews++
          }
        }

        // First batch MUST write targetProjRef so subsequent child creates satisfy existsAfter(...) rules
        val firstChunk = childOps.take(350)
        val headBatch = db.batch()
        if (creatingNewProject) {
          val createProjPayload = buildMap<String, Any> {
            put("ownerId", ownerId)
            put("ownerEmail", ownerEmail)
            put("name", restoredName)
            put("code", entry.code.trim().take(30))
            put("siteName", entry.siteName.trim().take(80))
            put("projectType", projType.name)
            put("displaced", entry.displaced)
            put("totalTasks", summary.totalTasks.coerceIn(0L, 1000L))
            put("completedTasks", summary.completedTasks.coerceIn(0L, 1000L))
            put("partialTasks", summary.partialTasks.coerceIn(0L, 1000L))
            put("totalSteps", summary.totalSteps.coerceIn(0L, 10_000L))
            put("completedSteps", summary.completedSteps.coerceIn(0L, 10_000L))
            put("progressPercent", summary.progressPercent.coerceIn(0.0, 100.0))
            put("memberEmails", members)
            put("editorEmails", editors)
            put("bodegueroEmails", bodegueros)
            put("supervisorEmails", supervisors)
            put("adminEmails", admins)
            put("adminTiers", mapOf(ownerEmail.trim().lowercase(Locale.ROOT) to AdminTier.PLATINUM.name))
            val filteredExempt = entry.attendanceExemptEmails
              .map { it.trim().lowercase(Locale.ROOT) }
              .filter { e -> members.any { it.equals(e, ignoreCase = true) } }
              .distinct()
              .take(30)
            if (filteredExempt.isNotEmpty()) {
              put("attendanceExemptEmails", filteredExempt)
            }
            put("memberProfiles", listOf(ownerProfile.toMap()))
            put("reportManagerName", entry.reportManagerName.trim().take(80))
            put("reportRecipientEmail", entry.reportRecipientEmail.trim().take(300))
            put("reportCcEmails", entry.reportCcEmails.trim().take(500))
            if (entry.crewRoster.isNotEmpty()) {
              put("crewRoster", entry.crewRoster.take(60).map { it.toMap() })
            }
            entry.overtimePolicy?.let { put("overtimePolicy", it.toMap()) }
            put("deleted", false)
            put("deletedAtMillis", 0L)
            put("deletedByEmail", "")
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
          }
          headBatch.set(targetProjRef, createProjPayload)
        } else {
          val updateProjPayload = buildMap<String, Any> {
            put("name", restoredName)
            put("code", entry.code.trim().take(30))
            put("siteName", entry.siteName.trim().take(80))
            put("displaced", entry.displaced)
            put("totalTasks", summary.totalTasks.coerceIn(0L, 1000L))
            put("completedTasks", summary.completedTasks.coerceIn(0L, 1000L))
            put("partialTasks", summary.partialTasks.coerceIn(0L, 1000L))
            put("totalSteps", summary.totalSteps.coerceIn(0L, 10_000L))
            put("completedSteps", summary.completedSteps.coerceIn(0L, 10_000L))
            put("progressPercent", summary.progressPercent.coerceIn(0.0, 100.0))
            put("reportManagerName", entry.reportManagerName.trim().take(80))
            put("reportRecipientEmail", entry.reportRecipientEmail.trim().take(300))
            put("reportCcEmails", entry.reportCcEmails.trim().take(500))
            if (entry.attendanceExemptEmails.isNotEmpty()) {
              put("attendanceExemptEmails", entry.attendanceExemptEmails.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.distinct().take(30))
            }
            if (entry.crewRoster.isNotEmpty()) {
              put("crewRoster", entry.crewRoster.take(60).map { it.toMap() })
            }
            entry.overtimePolicy?.let { put("overtimePolicy", it.toMap()) }
            put("deleted", false)
            put("deletedAtMillis", 0L)
            put("deletedByEmail", "")
            put("updatedAt", FieldValue.serverTimestamp())
          }
          headBatch.update(targetProjRef, updateProjPayload)
        }
        firstChunk.forEach { op -> op(headBatch) }
        headBatch.commit().await()

        if (childOps.size > 350) {
          childOps.drop(350).chunked(350).forEach { chunk ->
            val nextBatch = db.batch()
            chunk.forEach { op -> op(nextBatch) }
            nextBatch.commit().await()
          }
        }
        restoredProjects++
      }

      // Restore Worker Profiles using the first restored admin project as sourceProjectId
      val srcProjId = firstAdminProjectId
      if (!srcProjId.isNullOrBlank() && bundle.workerProfiles.isNotEmpty()) {
        for (wp in bundle.workerProfiles) {
          val cleanEmail = wp.normalizedEmail
          if (!cleanEmail.contains("@")) continue
          val docId = workerProfileDocId(cleanEmail)
          val wpRef = workerProfilesCollection().document(docId)
          val existingSnap = runCatching { wpRef.get().await() }.getOrNull()
          val mergedAdmins = (firstAdminList + emailLower).distinct().take(30)
          val restoredViewers = computeViewerEmailsForProfile(
            targetEmail = cleanEmail,
            projects = emptyList(),
            adminEmails = mergedAdmins,
            existingViewerEmails = wp.viewerEmails,
          )
          val cleanContractEndDate = sanitizeIsoDateKey(wp.contractEndDate)
          val cleanProjectAssignments = wp.projectAssignments
            .mapNotNull { entry ->
              val pid = entry.projectId.trim().take(128)
              if (pid.isBlank()) null
              else WorkerProjectAssignment(
                projectId = pid,
                startDate = sanitizeIsoDateKey(entry.startDate),
                endDate = sanitizeIsoDateKey(entry.endDate),
              ).toMap()
            }
            .distinctBy { it["projectId"] }
            .take(40)
          if (existingSnap == null) continue
          if (!existingSnap.exists()) {
            val payload = mapOf(
              "ownerId" to uid,
              "sourceProjectId" to srcProjId,
              "adminEmails" to mergedAdmins,
              "viewerEmails" to restoredViewers,
              "email" to cleanEmail.take(120),
              "displayName" to wp.bestDisplayName().take(100),
              "photoUrl" to wp.photoUrl.trim().take(80_000),
              "role" to wp.resolvedRole.name,
              "adminTier" to wp.resolvedAdminTier.name,
              "temporaryWarehouseKeeper" to wp.temporaryWarehouseKeeper,
              "userCode" to wp.userCode.trim().take(30),
              "irataLevel" to wp.irataLevel.trim().take(40),
              "irataRenewalDate" to wp.irataRenewalDate.trim().take(32),
              "gwoCert" to wp.gwoCert.trim().take(80),
              "gwoRenewalDate" to wp.gwoRenewalDate.trim().take(32),
              "driverLicense" to wp.driverLicense.trim().take(40),
              "contractEndDate" to cleanContractEndDate,
              "projectAssignments" to cleanProjectAssignments,
              "notes" to wp.notes.trim().take(200),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
            runCatching {
              wpRef.set(payload).await()
              restoredWorkers++
            }
          } else {
            @Suppress("UNCHECKED_CAST")
            val existingAdmins = (existingSnap.get("adminEmails") as? List<String>).orEmpty()
              .map { it.trim().lowercase(Locale.ROOT) }
            @Suppress("UNCHECKED_CAST")
            val existingViewers = (existingSnap.get("viewerEmails") as? List<String>).orEmpty()
              .map { it.trim().lowercase(Locale.ROOT) }
            if (emailLower in existingAdmins) {
              val updatePayload = mapOf(
                "sourceProjectId" to srcProjId,
                "adminEmails" to (existingAdmins + mergedAdmins).distinct().take(30),
                "viewerEmails" to (existingViewers + restoredViewers).distinct().take(100),
                "email" to cleanEmail.take(120),
                "displayName" to wp.bestDisplayName().take(100),
                "photoUrl" to wp.photoUrl.trim().take(80_000),
                "role" to wp.resolvedRole.name,
                "adminTier" to wp.resolvedAdminTier.name,
                "temporaryWarehouseKeeper" to wp.temporaryWarehouseKeeper,
                "userCode" to wp.userCode.trim().take(30),
                "irataLevel" to wp.irataLevel.trim().take(40),
                "irataRenewalDate" to wp.irataRenewalDate.trim().take(32),
                "gwoCert" to wp.gwoCert.trim().take(80),
                "gwoRenewalDate" to wp.gwoRenewalDate.trim().take(32),
                "driverLicense" to wp.driverLicense.trim().take(40),
                "contractEndDate" to cleanContractEndDate,
                "projectAssignments" to cleanProjectAssignments,
                "notes" to wp.notes.trim().take(200),
                "updatedAt" to FieldValue.serverTimestamp(),
              )
              runCatching {
                wpRef.update(updatePayload).await()
                restoredWorkers++
              }
            }
          }
        }
      }

      Result.success(
        BackupRestoreSummary(
          projectCount = restoredProjects,
          taskCount = restoredTasks,
          attendanceCount = restoredAttendance,
          crewCount = restoredCrews,
          workerProfileCount = restoredWorkers,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "projects")
      Result.failure(e)
    }
  }

  suspend fun deleteBackup(backupId: String): Result<Unit> {
    val uid = auth.currentUser?.uid ?: return Result.failure(IllegalStateException("Sin sesión"))
    val backupRef = backupsCollection(uid).document(backupId)
    return try {
      val snaps = backupRef.collection("snapshots").get().await().documents
      val batch = db.batch()
      snaps.forEach { batch.delete(it.reference) }
      batch.delete(backupRef)
      batch.commit().await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, backupRef.path)
      Result.failure(e)
    }
  }

  suspend fun migrateLegacyProjectsIfNeeded() {
    val uid = auth.currentUser?.uid ?: return
    val emailLower = auth.currentUser?.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return
    try {
      val legacyDocs = db.collection("users").document(uid).collection("projects").get().await().documents
      if (legacyDocs.isEmpty()) return
      val ownerProfile = currentUserProfile(CollaboratorRole.OWNER)
      legacyDocs.forEach { legacyProj ->
        val targetProjRef = projectsCollection().document(legacyProj.id)
        val batch = db.batch()
        batch.set(
          targetProjRef,
          mapOf(
            "ownerId" to uid,
            "ownerEmail" to emailLower,
            "name" to (legacyProj.getString("name") ?: "Proyecto").take(80),
            "siteName" to (legacyProj.getString("siteName") ?: "").take(80),
            "projectType" to (legacyProj.getString("projectType") ?: ProjectType.POLIPASTO.name),
            "totalTasks" to ((legacyProj.get("totalTasks") as? Number)?.toLong() ?: 0L),
            "completedTasks" to ((legacyProj.get("completedTasks") as? Number)?.toLong() ?: 0L),
            "partialTasks" to ((legacyProj.get("partialTasks") as? Number)?.toLong() ?: 0L),
            "totalSteps" to ((legacyProj.get("totalSteps") as? Number)?.toLong() ?: 0L),
            "completedSteps" to ((legacyProj.get("completedSteps") as? Number)?.toLong() ?: 0L),
            "progressPercent" to ((legacyProj.get("progressPercent") as? Number)?.toDouble() ?: 0.0),
            "memberEmails" to listOf(emailLower),
            "editorEmails" to listOf(emailLower),
            "bodegueroEmails" to emptyList<String>(),
            "supervisorEmails" to emptyList<String>(),
            "adminEmails" to listOf(emailLower),
            "adminTiers" to mapOf(emailLower to AdminTier.PLATINUM.name),
            "memberProfiles" to listOf(ownerProfile.toMap()),
            "deleted" to false,
            "deletedAtMillis" to 0L,
            "deletedByEmail" to "",
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        val legacyTasks = legacyProj.reference.collection("tasks").get().await().documents
        legacyTasks.forEach { legacyTask ->
          val targetTaskRef = targetProjRef.collection("tasks").document(legacyTask.id)
          @Suppress("UNCHECKED_CAST")
          val stagesRaw = (legacyTask.get("stages") as? List<Map<String, Any?>>).orEmpty()
          val cleanStages = stagesRaw.mapNotNull { st ->
            val sid = (st["stageId"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val sName = (st["name"] as? String)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val sComp = st["completed"] as? Boolean ?: false
            val sDate = if (sComp) ((st["completedDate"] as? String) ?: "").trim().take(32) else ""
            mapOf("stageId" to sid, "name" to sName.take(80), "completed" to sComp, "completedDate" to sDate)
          }
          batch.set(
            targetTaskRef,
            mapOf(
              "ownerId" to uid,
              "projectId" to legacyProj.id,
              "memberEmails" to listOf(emailLower),
              "editorEmails" to listOf(emailLower),
              "bodegueroEmails" to emptyList<String>(),
              "supervisorEmails" to emptyList<String>(),
              "adminEmails" to listOf(emailLower),
              "title" to (legacyTask.getString("title") ?: "WTG").take(100),
              "subtitle" to (legacyTask.getString("subtitle") ?: "").take(100),
              "sortOrder" to ((legacyTask.get("sortOrder") as? Number)?.toLong() ?: 0L),
              "progressPercent" to ((legacyTask.get("progressPercent") as? Number)?.toLong() ?: 0L),
              "stages" to cleanStages,
              "firstPartDate" to (legacyTask.getString("firstPartDate") ?: "").take(32),
              "secondPartDate" to (legacyTask.getString("secondPartDate") ?: "").take(32),
              "hoistResult" to "",
              "observation" to (legacyTask.getString("observation") ?: "").take(150),
              "deleted" to false,
              "deletedAtMillis" to 0L,
              "deletedByEmail" to "",
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          batch.delete(legacyTask.reference)
        }
        batch.delete(legacyProj.reference)
        batch.commit().await()
      }
    } catch (e: CancellationException) {
      throw e
    } catch (_: Exception) {
      // Non-fatal legacy migration
    }
  }

  fun observeProjectAttendance(projectId: String, userEmail: String): Flow<List<AttendanceRecord>> = flow {
    val uid = requireUserId()
    val emailLower = userEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: requireUserEmail()
    val path = "projects/$projectId/attendance"
    val memberFlow = attendanceCollection(projectId)
      .whereArrayContains("memberEmails", emailLower)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
        }
      }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }
    val selfFlow = attendanceCollection(projectId)
      .whereEqualTo("userEmail", emailLower)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
        }
      }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }
    emitAll(
      combine(memberFlow, selfFlow) { memberDocs, selfDocs ->
        (memberDocs + selfDocs)
          .distinctBy { it.id.ifBlank { it.uniqueRecordKey } }
          .sortedByDescending { it.dateKey }
      }
    )
  }

  fun observeAllProjectsAttendance(projects: List<Project>, userEmail: String): Flow<List<AttendanceRecord>> {
    val active = projects.filter { !it.deleted }
    if (active.isEmpty()) return flowOf(emptyList())
    val perProjectFlows = active.map { project ->
      observeProjectAttendance(project.id, userEmail)
    }
    return combine(perProjectFlows) { arrays ->
      arrays.flatMap { it }.sortedWith(
        compareByDescending<AttendanceRecord> { it.dateKey }.thenBy { it.projectName }
      )
    }
  }

  fun observeStandaloneAttendance(
    userEmail: String,
    includeAdminManaged: Boolean,
    includeWorkspaceUnfiltered: Boolean = false,
  ): Flow<List<AttendanceRecord>> = flow {
    val uid = auth.currentUser?.uid
    if (uid == null) {
      emit(emptyList())
      return@flow
    }
    val emailLower = userEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: requireUserEmail()
    val path = "standaloneAttendance"

    val selfFlow = standaloneAttendanceCollection()
      .whereEqualTo("userEmail", emailLower)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
        }
      }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }

    if (!includeAdminManaged) {
      emitAll(selfFlow.map { it.sortedByDescending { rec -> rec.dateKey } })
    } else {
      val adminFlow = standaloneAttendanceCollection()
        .whereArrayContains("adminEmails", emailLower)
        .snapshots(MetadataChanges.INCLUDE)
        .map { snapshot ->
          snapshot.documents.mapNotNull { doc ->
            doc.toObject(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
          }
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, uid)
          emit(emptyList())
        }
      if (!includeWorkspaceUnfiltered) {
        emitAll(
          combine(selfFlow, adminFlow) { mine, managed ->
            (managed + mine)
              .distinctBy { it.id.ifBlank { it.uniqueRecordKey } }
              .sortedWith(compareByDescending<AttendanceRecord> { it.dateKey }.thenBy { it.userName })
          }
        )
      } else {
        val unfilteredFlow = standaloneAttendanceCollection()
          .snapshots(MetadataChanges.INCLUDE)
          .map { snapshot ->
            snapshot.documents.mapNotNull { doc ->
              doc.toObject(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
            }
          }
          .catch { error ->
            logFlowError(error, OperationType.LIST, path, uid)
            emit(emptyList())
          }
        emitAll(
          combine(selfFlow, adminFlow, unfilteredFlow) { mine, managed, unfiltered ->
            (unfiltered + managed + mine)
              .distinctBy { it.id.ifBlank { it.uniqueRecordKey } }
              .sortedWith(compareByDescending<AttendanceRecord> { it.dateKey }.thenBy { it.userName })
          }
        )
      }
    }
  }

  fun observeWorkspaceSchedules(): Flow<Map<String, OvertimePolicy>> = flow {
    val uid = auth.currentUser?.uid
    if (uid == null) {
      emit(emptyMap())
      return@flow
    }
    val path = "workspaceConfig/schedules"
    emitAll(
      workspaceConfigCollection()
        .document("schedules")
        .snapshots()
        .map { snapshot ->
          if (!snapshot.exists()) {
            emptyMap()
          } else {
            val out = LinkedHashMap<String, OvertimePolicy>(2)
            @Suppress("UNCHECKED_CAST")
            val oficinaRaw = snapshot.get("oficinaPolicy") as? Map<String, Any?>
            if (oficinaRaw != null) {
              out[STANDALONE_OFICINA_PROJECT_ID] = BackupCodec.policyFromMap(oficinaRaw)
            }
            @Suppress("UNCHECKED_CAST")
            val bodegaRaw = snapshot.get("bodegaPolicy") as? Map<String, Any?>
            if (bodegaRaw != null) {
              out[STANDALONE_BODEGA_PROJECT_ID] = BackupCodec.policyFromMap(bodegaRaw)
            }
            out
          }
        }
        .catch { error ->
          logFlowError(error, OperationType.GET, path, uid)
          emit(emptyMap())
        }
    )
  }

  suspend fun updateWorkspaceSchedulePolicy(
    targetId: String,
    policy: OvertimePolicy,
    adminProjects: List<Project>,
  ): Result<Unit> {
    val path = "workspaceConfig/schedules"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      require(isStandaloneAttendanceProjectId(targetId)) { "Destino de jornada inválido." }
      val sourceProject = adminProjects.firstOrNull { proj ->
        !proj.deleted &&
          proj.isAdmin(actorEmail, uid) &&
          proj.adminTierForEmail(actorEmail) != AdminTier.CORPORATE
      } ?: return Result.failure(
        IllegalStateException("Necesitas al menos un proyecto administrado por Platinum/Gold para sincronizar horarios globales.")
      )

      val fieldName = if (targetId == STANDALONE_OFICINA_PROJECT_ID) "oficinaPolicy" else "bodegaPolicy"
      val docRef = workspaceConfigCollection().document("schedules")
      val existing = getDocumentCacheFirstOrNull(docRef)
      if (existing?.exists() != true) {
        val payload = buildMap<String, Any> {
          put("ownerId", uid)
          put("sourceProjectId", sourceProject.id)
          put(fieldName, policy.toMap())
          put("updatedByEmail", actorEmail)
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.set(payload).awaitQueued()
      } else {
        docRef.update(
          mapOf(
            "sourceProjectId" to sourceProject.id,
            fieldName to policy.toMap(),
            "updatedByEmail" to actorEmail,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  fun observeWorkspaceCodeCatalog(): Flow<WorkspaceCodeCatalog> = flow {
    val uid = auth.currentUser?.uid
    if (uid == null) {
      emit(WorkspaceCodeCatalog())
      return@flow
    }
    val path = "workspaceConfig/codes"
    emitAll(
      workspaceConfigCollection()
        .document("codes")
        .snapshots()
        .map { snapshot ->
          if (!snapshot.exists()) {
            WorkspaceCodeCatalog()
          } else {
            @Suppress("UNCHECKED_CAST")
            val rawOverrides = snapshot.get("activityCodes") as? Map<String, Any?> ?: emptyMap()
            val overrides = LinkedHashMap<String, ActivityCodeOverride>()
            rawOverrides.forEach { (key, value) ->
              @Suppress("UNCHECKED_CAST")
              val entry = value as? Map<String, Any?> ?: return@forEach
              overrides[key] = ActivityCodeOverride(
                code = (entry["code"] as? String).orEmpty().trim(),
                label = (entry["label"] as? String).orEmpty().trim(),
              )
            }
            @Suppress("UNCHECKED_CAST")
            val rawCustoms = snapshot.get("customActivities") as? List<Map<String, Any?>> ?: emptyList()
            val customs = rawCustoms.mapNotNull { entry ->
              val id = (entry["id"] as? String).orEmpty().trim()
              val label = (entry["label"] as? String).orEmpty().trim()
              if (id.isBlank() || label.isBlank()) null
              else CustomAttendanceActivity(
                id = id,
                code = (entry["code"] as? String).orEmpty().trim(),
                label = label,
              )
            }
            WorkspaceCodeCatalog(activityCodes = overrides, customActivities = customs)
          }
        }
        .catch { error ->
          logFlowError(error, OperationType.GET, path, uid)
          emit(WorkspaceCodeCatalog())
        }
    )
  }

  suspend fun updateWorkspaceCodeCatalog(
    catalog: WorkspaceCodeCatalog,
    adminProjects: List<Project>,
  ): Result<Unit> {
    val path = "workspaceConfig/codes"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val sourceProject = adminProjects.firstOrNull { proj ->
        !proj.deleted &&
          proj.isAdmin(actorEmail, uid) &&
          proj.adminTierForEmail(actorEmail) != AdminTier.CORPORATE
      } ?: return Result.failure(
        IllegalStateException("Necesitas al menos un proyecto administrado por Platinum/Gold para sincronizar los códigos globales.")
      )

      val docRef = workspaceConfigCollection().document("codes")
      val existing = getDocumentCacheFirstOrNull(docRef)
      val cleanMap = catalog.toFirestoreMap()
      if (existing?.exists() != true) {
        val payload = buildMap<String, Any> {
          put("ownerId", uid)
          put("sourceProjectId", sourceProject.id)
          putAll(cleanMap)
          put("updatedByEmail", actorEmail)
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.set(payload).awaitQueued()
      } else {
        val updates = buildMap<String, Any> {
          put("sourceProjectId", sourceProject.id)
          putAll(cleanMap)
          put("updatedByEmail", actorEmail)
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.update(updates).awaitQueued()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  fun observeWorkspaceAttendanceSettings(): Flow<AttendanceMarkingSettings?> = flow {
    val uid = auth.currentUser?.uid
    if (uid == null) {
      emit(null)
      return@flow
    }
    val path = "workspaceConfig/attendanceSettings"
    emitAll(
      workspaceConfigCollection()
        .document("attendanceSettings")
        .snapshots()
        .map { snapshot ->
          if (!snapshot.exists()) {
            null
          } else {
            val rawUserSettings = snapshot.get("userSettings") as? Map<*, *>
            val parsedUserSettings = buildMap<String, UserAttendanceMarkingSetting> {
              rawUserSettings?.forEach { (k, v) ->
                val email = (k as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
                val m = v as? Map<*, *>
                if (email.isNotBlank() && m != null) {
                  put(
                    email,
                    UserAttendanceMarkingSetting(
                      showViaje = (m["showViaje"] as? Boolean) ?: true,
                      showCongreso = (m["showCongreso"] as? Boolean) ?: true,
                      showCurso = (m["showCurso"] as? Boolean) ?: true,
                      showOficina = (m["showOficina"] as? Boolean) ?: true,
                    ),
                  )
                }
              }
            }
            AttendanceMarkingSettings(
              showViaje = snapshot.getBoolean("showViaje") ?: true,
              showCongreso = snapshot.getBoolean("showCongreso") ?: true,
              showCurso = snapshot.getBoolean("showCurso") ?: true,
              showOficina = snapshot.getBoolean("showOficina") ?: true,
              userSettings = parsedUserSettings,
            )
          }
        }
        .catch { error ->
          logFlowError(error, OperationType.GET, path, uid)
          emit(null)
        }
    )
  }

  suspend fun updateWorkspaceAttendanceSettings(
    settings: AttendanceMarkingSettings,
    adminProjects: List<Project>,
  ): Result<Unit> {
    val path = "workspaceConfig/attendanceSettings"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val sourceProject = adminProjects.firstOrNull { proj ->
        !proj.deleted &&
          proj.isAdmin(actorEmail, uid) &&
          proj.adminTierForEmail(actorEmail) != AdminTier.CORPORATE
      } ?: run {
        val adminsSnap = if (isDeviceOnline()) {
          runCatching { withTimeoutOrNull(4000L) { workspaceConfigCollection().document("admins").get(Source.SERVER).await() } }.getOrNull()
        } else null
        val fallbackSnap = adminsSnap ?: getDocumentCacheFirstOrNull(workspaceConfigCollection().document("admins"))
        @Suppress("UNCHECKED_CAST")
        val approvers = (fallbackSnap?.get("approverEmails") as? List<*>)
          ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT) }
          ?.toSet()
          ?: emptySet()
        if (actorEmail in approvers) {
          adminProjects.firstOrNull { !it.deleted }
        } else {
          null
        }
      } ?: return Result.failure(
        IllegalStateException("Necesitas al menos un proyecto administrado por Platinum/Gold para guardar ajustes de marcado.")
      )

      val cleanUserSettings = settings.userSettings.entries
        .mapNotNull { (rawEmail, s) ->
          val clean = rawEmail.trim().lowercase(Locale.ROOT)
          if (clean.isBlank()) null else clean to s.toFirestoreMap()
        }
        .toMap()

      val docRef = workspaceConfigCollection().document("attendanceSettings")
      val serverExisting = if (isDeviceOnline()) {
        runCatching { withTimeoutOrNull(6000L) { docRef.get(Source.SERVER).await() } }.getOrNull()
      } else {
        null
      }
      val existing = serverExisting ?: getDocumentCacheFirstOrNull(docRef)
      val updates = buildMap<String, Any> {
        put("sourceProjectId", sourceProject.id)
        put("showViaje", settings.showViaje)
        put("showCongreso", settings.showCongreso)
        put("showCurso", settings.showCurso)
        put("showOficina", settings.showOficina)
        put("userSettings", cleanUserSettings)
        put("updatedByEmail", actorEmail)
        put("updatedAt", FieldValue.serverTimestamp())
      }
      if (existing?.exists() != true) {
        val payload = buildMap<String, Any> {
          put("ownerId", uid)
          putAll(updates)
          put("createdAt", FieldValue.serverTimestamp())
        }
        try {
          if (isDeviceOnline()) {
            kotlinx.coroutines.withTimeout(10000L) { docRef.set(payload).await() }
          } else {
            docRef.set(payload).awaitQueued()
          }
        } catch (e: Exception) {
          if (e is CancellationException) throw e
          val retryServerSnap = if (isDeviceOnline()) {
            runCatching { withTimeoutOrNull(5000L) { docRef.get(Source.SERVER).await() } }.getOrNull()
          } else null
          if (retryServerSnap?.exists() == true) {
            kotlinx.coroutines.withTimeout(10000L) { docRef.update(updates).await() }
          } else {
            throw e
          }
        }
      } else {
        if (isDeviceOnline()) {
          kotlinx.coroutines.withTimeout(10000L) { docRef.update(updates).await() }
        } else {
          docRef.update(updates).awaitQueued()
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun getTelegramDailyLastSentDateKey(): String {
    if (auth.currentUser?.uid == null) return ""
    return runCatching {
      val doc = workspaceConfigCollection().document("telegramDaily").get().await()
      doc.getString("lastSentDateKey").orEmpty().trim()
    }.getOrDefault("")
  }

  suspend fun markTelegramDailySent(
    dateKey: String,
    adminProjects: List<Project>,
  ): Result<Unit> {
    val path = "workspaceConfig/telegramDaily"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val sourceProject = adminProjects.firstOrNull { proj ->
        !proj.deleted &&
          proj.isAdmin(actorEmail, uid) &&
          proj.adminTierForEmail(actorEmail) != AdminTier.CORPORATE
      } ?: return Result.success(Unit)

      val docRef = workspaceConfigCollection().document("telegramDaily")
      val existing = getDocumentCacheFirstOrNull(docRef)
      val nowMillis = System.currentTimeMillis()
      if (existing?.exists() != true) {
        val payload = buildMap<String, Any> {
          put("ownerId", uid)
          put("sourceProjectId", sourceProject.id)
          put("lastSentDateKey", dateKey.trim().take(10))
          put("sentAtMillis", nowMillis)
          put("sentByEmail", actorEmail)
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        docRef.set(payload).awaitQueued()
      } else {
        docRef.update(
          mapOf(
            "sourceProjectId" to sourceProject.id,
            "lastSentDateKey" to dateKey.trim().take(10),
            "sentAtMillis" to nowMillis,
            "sentByEmail" to actorEmail,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  fun observeAppReleaseConfig(): Flow<AppReleaseInfo?> = flow {
    val uid = auth.currentUser?.uid ?: run {
      emit(null)
      return@flow
    }
    val path = "workspaceConfig/appRelease"
    emitAll(
      workspaceConfigCollection()
        .document("appRelease")
        .snapshots()
        .map { snapshot ->
          if (!snapshot.exists()) {
            null
          } else {
            val code = (snapshot.get("latestVersionCode") as? Number)?.toInt() ?: 0
            val name = snapshot.getString("latestVersionName").orEmpty().trim()
            val url = snapshot.getString("apkDownloadUrl").orEmpty().trim()
            if (code <= 0 || name.isBlank() || !url.startsWith("https://")) {
              null
            } else {
              AppReleaseInfo(
                latestVersionCode = code,
                latestVersionName = name,
                apkDownloadUrl = url,
                releaseNotes = snapshot.getString("releaseNotes").orEmpty().trim(),
                mandatory = snapshot.getBoolean("mandatory") ?: false,
                notificationsEnabled = snapshot.getBoolean("notificationsEnabled") ?: true,
                publishedAtMillis = (snapshot.get("publishedAtMillis") as? Number)?.toLong() ?: 0L,
                publishedByEmail = snapshot.getString("publishedByEmail").orEmpty().trim(),
              )
            }
          }
        }
        .catch { error ->
          logFlowError(error, OperationType.GET, path, uid)
          emit(null)
        }
    )
  }

  suspend fun publishAppReleaseConfig(
    release: AppReleaseInfo,
    adminProjects: List<Project>,
  ): Result<AppReleaseInfo> {
    val path = "workspaceConfig/appRelease"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val sourceProject = adminProjects.firstOrNull { proj ->
        !proj.deleted && (
          proj.ownerId == uid ||
            proj.ownerEmail.equals(actorEmail, ignoreCase = true) ||
            proj.adminTierForEmail(actorEmail) == AdminTier.PLATINUM
          )
      } ?: return Result.failure(
        IllegalStateException("Solo Administrativo Platinum con proyecto activo puede publicar actualizaciones APK.")
      )

      val cleanCode = release.latestVersionCode
      if (cleanCode !in 1..1_000_000) {
        return Result.failure(IllegalArgumentException("El código de versión debe estar entre 1 y 1.000.000."))
      }
      val cleanName = release.latestVersionName.trim().take(40)
      if (cleanName.isBlank()) {
        return Result.failure(IllegalArgumentException("Ingresa el nombre de versión (ej. 1.1)."))
      }
      val cleanUrl = release.apkDownloadUrl.trim().take(500)
      if (cleanUrl.length < 10 || !cleanUrl.startsWith("https://") || cleanUrl.any(Char::isWhitespace)) {
        return Result.failure(IllegalArgumentException("Ingresa un enlace HTTPS válido para descargar el APK."))
      }
      val cleanNotes = release.releaseNotes.trim().take(400)
      val nowMillis = System.currentTimeMillis()
      val docRef = workspaceConfigCollection().document("appRelease")
      val existing = getDocumentCacheFirstOrNull(docRef)
      if (existing?.exists() != true) {
        val payload = mapOf(
          "ownerId" to uid,
          "sourceProjectId" to sourceProject.id,
          "latestVersionCode" to cleanCode,
          "latestVersionName" to cleanName,
          "apkDownloadUrl" to cleanUrl,
          "releaseNotes" to cleanNotes,
          "mandatory" to release.mandatory,
          "notificationsEnabled" to true,
          "publishedAtMillis" to nowMillis,
          "publishedByEmail" to actorEmail.take(120),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.set(payload).awaitQueued()
      } else {
        val updates = mapOf(
          "sourceProjectId" to sourceProject.id,
          "latestVersionCode" to cleanCode,
          "latestVersionName" to cleanName,
          "apkDownloadUrl" to cleanUrl,
          "releaseNotes" to cleanNotes,
          "mandatory" to release.mandatory,
          "notificationsEnabled" to true,
          "publishedAtMillis" to nowMillis,
          "publishedByEmail" to actorEmail.take(120),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.update(updates).awaitQueued()
      }
      Result.success(
        AppReleaseInfo(
          latestVersionCode = cleanCode,
          latestVersionName = cleanName,
          apkDownloadUrl = cleanUrl,
          releaseNotes = cleanNotes,
          mandatory = release.mandatory,
          notificationsEnabled = true,
          publishedAtMillis = nowMillis,
          publishedByEmail = actorEmail.take(120),
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun setAppReleaseNotificationsEnabled(
    enabled: Boolean,
    adminProjects: List<Project>,
  ): Result<AppReleaseInfo> {
    val path = "workspaceConfig/appRelease"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val sourceProject = adminProjects.firstOrNull { proj ->
        !proj.deleted && (
          proj.ownerId == uid ||
            proj.ownerEmail.equals(actorEmail, ignoreCase = true) ||
            proj.adminTierForEmail(actorEmail) == AdminTier.PLATINUM
          )
      } ?: return Result.failure(
        IllegalStateException("Solo Administrativo Platinum con proyecto activo puede cambiar notificaciones de actualización.")
      )
      val docRef = workspaceConfigCollection().document("appRelease")
      val existing = getDocumentCacheFirstOrNull(docRef)
      if (existing?.exists() != true) {
        return Result.failure(IllegalStateException("Aún no hay ninguna actualización APK publicada."))
      }
      val code = (existing.get("latestVersionCode") as? Number)?.toInt() ?: 0
      val name = existing.getString("latestVersionName").orEmpty().trim()
      val url = existing.getString("apkDownloadUrl").orEmpty().trim()
      if (code <= 0 || name.isBlank() || !url.startsWith("https://")) {
        return Result.failure(IllegalStateException("La actualización APK publicada no es válida."))
      }
      val updates = mapOf(
        "sourceProjectId" to sourceProject.id,
        "notificationsEnabled" to enabled,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      docRef.update(updates).awaitQueued()
      Result.success(
        AppReleaseInfo(
          latestVersionCode = code,
          latestVersionName = name,
          apkDownloadUrl = url,
          releaseNotes = existing.getString("releaseNotes").orEmpty().trim(),
          mandatory = existing.getBoolean("mandatory") ?: false,
          notificationsEnabled = enabled,
          publishedAtMillis = (existing.get("publishedAtMillis") as? Number)?.toLong() ?: 0L,
          publishedByEmail = existing.getString("publishedByEmail").orEmpty().trim(),
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  private var lastSyncedWorkspaceAdminsSignature: String? = null

  fun observeWorkspaceAdmins(): Flow<WorkspaceAdminsConfig> = flow {
    val uid = auth.currentUser?.uid ?: run {
      emit(WorkspaceAdminsConfig())
      return@flow
    }
    val path = "workspaceConfig/admins"
    emitAll(
      workspaceConfigCollection()
        .document("admins")
        .snapshots()
        .map { snapshot ->
          if (!snapshot.exists()) {
            WorkspaceAdminsConfig()
          } else {
            @Suppress("UNCHECKED_CAST")
            val approvers = (snapshot.get("approverEmails") as? List<*>)
              ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank) }
              ?.distinct()
              ?: emptyList()
            @Suppress("UNCHECKED_CAST")
            val platinums = (snapshot.get("platinumEmails") as? List<*>)
              ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank) }
              ?.distinct()
              ?: emptyList()
            @Suppress("UNCHECKED_CAST")
            val bodegueros = (snapshot.get("bodegueroEmails") as? List<*>)
              ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank) }
              ?.distinct()
              ?: emptyList()
            @Suppress("UNCHECKED_CAST")
            val disabledAttendanceApprovers = (snapshot.get("disabledAttendanceApproverEmails") as? List<*>)
              ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank) }
              ?.distinct()
              ?: emptyList()
            WorkspaceAdminsConfig(
              approverEmails = approvers,
              platinumEmails = platinums,
              bodegueroEmails = bodegueros,
              disabledAttendanceApproverEmails = disabledAttendanceApprovers,
              sourceProjectId = snapshot.getString("sourceProjectId").orEmpty().trim(),
            )
          }
        }
        .catch { error ->
          logFlowError(error, OperationType.GET, path, uid)
          emit(WorkspaceAdminsConfig())
        }
    )
  }

  suspend fun syncWorkspaceAdminsConfig(
    adminProjects: List<Project>,
    currentFichas: List<WorkerProfile> = emptyList(),
  ) {
    if (!isDeviceOnlineNow()) return
    val uid = auth.currentUser?.uid ?: return
    val actorEmail = auth.currentUser?.email?.trim()?.lowercase(Locale.ROOT)?.takeIf { it.isNotBlank() } ?: return
    val sourceProject = adminProjects.firstOrNull { proj ->
      !proj.deleted &&
        proj.isAdmin(actorEmail, uid) &&
        proj.adminTierForEmail(actorEmail) != AdminTier.CORPORATE
    } ?: return

    val isActorPlatinum = adminProjects.any { proj ->
      !proj.deleted && (
        proj.ownerId == uid ||
          proj.ownerEmail.equals(actorEmail, ignoreCase = true) ||
          proj.adminTierForEmail(actorEmail) == AdminTier.PLATINUM
        )
    } || currentFichas.firstOrNull { it.normalizedEmail == actorEmail }?.let { wp ->
      wp.resolvedRole.isAdminRole && wp.resolvedAdminTier == AdminTier.PLATINUM
    } == true

    val platinumAdmins = collectWorkspacePlatinumAdmins(adminProjects, currentFichas)
    val computedBodegueros = collectWorkspaceBodegueros(adminProjects, currentFichas)
    val computedApprovers = buildSet {
      add(actorEmail)
      addAll(platinumAdmins)
      adminProjects.filter { !it.deleted }.forEach { proj ->
        proj.resolvedAdminEmails().forEach { em ->
          val clean = em.trim().lowercase(Locale.ROOT)
          if (clean.contains("@") && proj.adminTierForEmail(clean) != AdminTier.CORPORATE) {
            add(clean)
          }
        }
      }
      currentFichas.forEach { wp ->
        val clean = wp.normalizedEmail
        if (clean.contains("@") && wp.resolvedRole.isAdminRole && wp.resolvedAdminTier != AdminTier.CORPORATE) {
          add(clean)
        }
      }
    }.toList().sorted().take(60)
    if (computedApprovers.isEmpty()) return

    val computedPlatinums = platinumAdmins
      .map { it.trim().lowercase(Locale.ROOT) }
      .filter { it.contains("@") }
      .distinct()
      .sorted()
      .take(50)
    val computedDisabledAttendanceApprovers = currentFichas
      .filter { wp ->
        wp.normalizedEmail.contains("@") &&
          wp.isEligibleAttendanceApprover &&
          !wp.canApproveAttendance
      }
      .map { it.normalizedEmail }
      .distinct()
      .sorted()
      .take(60)
    val signature = "${sourceProject.id}|${computedApprovers.joinToString(",")}|${computedPlatinums.joinToString(",")}|${computedBodegueros.joinToString(",")}|${computedDisabledAttendanceApprovers.joinToString(",")}|$isActorPlatinum"
    if (lastSyncedWorkspaceAdminsSignature == signature) return

    val path = "workspaceConfig/admins"
    runCatching {
      val docRef = workspaceConfigCollection().document("admins")
      val existing = runCatching { docRef.get().await() }.getOrNull()
        ?: getDocumentCacheFirstOrNull(docRef)
      if (existing?.exists() == true) {
        @Suppress("UNCHECKED_CAST")
        val existingApprovers = (existing.get("approverEmails") as? List<*>)
          ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT) }
          ?.filter { it.contains("@") }
          ?.distinct()
          ?.sorted()
          ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val existingPlatinums = (existing.get("platinumEmails") as? List<*>)
          ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT) }
          ?.filter { it.contains("@") }
          ?.distinct()
          ?.sorted()
          ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val existingBodegueros = (existing.get("bodegueroEmails") as? List<*>)
          ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT) }
          ?.filter { it.contains("@") }
          ?.distinct()
          ?.sorted()
          ?: emptyList()
        @Suppress("UNCHECKED_CAST")
        val existingDisabledAttendanceApprovers = (existing.get("disabledAttendanceApproverEmails") as? List<*>)
          ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT) }
          ?.filter { it.contains("@") }
          ?.distinct()
          ?.sorted()
          ?: emptyList()
        val finalApprovers = if (isActorPlatinum) {
          computedApprovers
        } else {
          (existingApprovers + computedApprovers).distinct().sorted().take(60)
        }
        val finalPlatinums = if (isActorPlatinum) {
          computedPlatinums
        } else {
          (existingPlatinums + computedPlatinums).distinct().sorted().take(50)
        }
        val finalBodegueros = if (isActorPlatinum) {
          computedBodegueros
        } else {
          (existingBodegueros + computedBodegueros).distinct().sorted().take(60)
        }
        val finalDisabledAttendanceApprovers = if (isActorPlatinum) {
          computedDisabledAttendanceApprovers
        } else {
          existingDisabledAttendanceApprovers
        }
        val existingSource = existing.getString("sourceProjectId").orEmpty().trim()
        if (existingApprovers == finalApprovers &&
          existingPlatinums == finalPlatinums &&
          existingBodegueros == finalBodegueros &&
          existingDisabledAttendanceApprovers == finalDisabledAttendanceApprovers &&
          existingSource == sourceProject.id
        ) {
          lastSyncedWorkspaceAdminsSignature = signature
          return
        }
        docRef.update(
          mapOf(
            "sourceProjectId" to sourceProject.id,
            "approverEmails" to finalApprovers,
            "platinumEmails" to finalPlatinums,
            "bodegueroEmails" to finalBodegueros,
            "disabledAttendanceApproverEmails" to finalDisabledAttendanceApprovers,
            "updatedByEmail" to actorEmail.take(120),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      } else {
        docRef.set(
          mapOf(
            "ownerId" to uid,
            "sourceProjectId" to sourceProject.id,
            "approverEmails" to computedApprovers,
            "platinumEmails" to computedPlatinums,
            "bodegueroEmails" to computedBodegueros,
            "disabledAttendanceApproverEmails" to if (isActorPlatinum) computedDisabledAttendanceApprovers else emptyList(),
            "updatedByEmail" to actorEmail.take(120),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      }
      lastSyncedWorkspaceAdminsSignature = signature
    }.onFailure { error ->
      logFlowError(error, OperationType.WRITE, path, uid)
    }
  }

  fun observeInventoryItems(): Flow<List<InventoryItem>> = flow {
    val uid = auth.currentUser?.uid ?: run {
      emit(emptyList())
      return@flow
    }
    val path = "inventoryItems"
    emitAll(
      inventoryItemsCollection()
        .snapshots(MetadataChanges.INCLUDE)
        .map { snapshot ->
          snapshot.documents.mapNotNull { doc ->
            doc.toObject(InventoryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(id = doc.id)
          }.sortedWith(
            compareBy<InventoryItem> { it.resolvedCategory.ordinal }
              .thenBy { it.name.lowercase(Locale.ROOT) }
          )
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, uid)
          emit(emptyList())
        }
    )
  }

  fun observeInventoryBrands(): Flow<List<InventoryBrand>> = flow {
    val uid = auth.currentUser?.uid ?: run {
      emit(emptyList())
      return@flow
    }
    val path = "inventoryBrands"
    emitAll(
      inventoryBrandsCollection()
        .snapshots(MetadataChanges.INCLUDE)
        .map { snapshot ->
          snapshot.documents.mapNotNull { doc ->
            doc.toObject(InventoryBrand::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(id = doc.id)
          }.sortedBy { it.name.lowercase(Locale.ROOT) }
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, uid)
          emit(emptyList())
        }
    )
  }

  private suspend fun saveInventoryBrandInternal(brandName: String, uid: String, actorEmail: String) {
    val cleanBrand = brandName.trim().take(60)
    if (cleanBrand.isBlank()) return
    val nameLower = cleanBrand.lowercase(Locale.ROOT)
    val slug = nameLower.replace(Regex("[^a-z0-9_-]"), "_").take(80).ifBlank { "brand" }
    val brandId = "br_$slug"
    val ref = inventoryBrandsCollection().document(brandId)
    val existing = getDocumentCacheFirstOrNull(ref)
    if (existing == null || !existing.exists()) {
      runCatching {
        ref.set(
          mapOf(
            "ownerId" to uid,
            "name" to cleanBrand,
            "nameLower" to nameLower,
            "createdByEmail" to actorEmail.take(120),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      }
    }
  }

  private fun roundQty2(q: Double): Double =
    (kotlin.math.round(q.coerceIn(0.0, 1_000_000.0) * 100.0) / 100.0)

  private fun resolveConditionForCategory(rawCondition: String?, category: InventoryCategory): String {
    if (category == InventoryCategory.CONSUMIBLES) return ""
    return (InventoryCondition.fromRaw(rawCondition) ?: InventoryCondition.BUENO).rawValue
  }

  private fun normalizeExpiryAlertDays(rawDays: Int): Int =
    rawDays.coerceIn(1, 365)

  suspend fun saveInventoryItem(
    item: InventoryItem,
    actorName: String = "",
  ): Result<String> {
    val cleanId = item.id.trim().take(64).ifBlank { UUID.randomUUID().toString().replace("-", "").take(20) }
    val path = "inventoryItems/$cleanId"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val cleanName = item.name.trim().take(80)
      require(cleanName.isNotEmpty()) { "El nombre del ítem es obligatorio." }
      val cleanCode = item.code.trim().take(40)
      val catEnum = item.resolvedCategory
      val cleanCategory = catEnum.name
      val cleanQuantity = roundQty2(item.quantity)
      val cleanUnit = InventoryUnit.fromRaw(item.unit).code
      val cleanBrand = item.brand.trim().take(60)
      val cleanArea = InventoryArea.fromRaw(item.area).rawValue
      val cleanLocation = item.location.trim().take(60)
      val cleanGroupName = item.groupName.trim().take(80)
      val cleanCondition = resolveConditionForCategory(item.condition, catEnum)
      val cleanControlType = item.resolvedControlType.rawValue
      val cleanControlReason = item.resolvedControlReason.rawValue
      val cleanMinStock = roundQty2(item.minStock)
      val cleanMfgDate = sanitizeIsoDateKey(item.manufacturingDate)
      val cleanExpDate = sanitizeIsoDateKey(item.expiryDate)
      val cleanAlertDays = normalizeExpiryAlertDays(item.expiryAlertDays)
      val cleanPhoto = item.photoUrl.trim().take(450_000)
      val cleanNotes = item.notes.trim().take(200)

      val docRef = inventoryItemsCollection().document(cleanId)
      val existing = if (item.id.isNotBlank()) getDocumentCacheFirstOrNull(docRef) else null
      if (existing?.exists() == true) {
        docRef.update(
          mapOf(
            "name" to cleanName,
            "code" to cleanCode,
            "category" to cleanCategory,
            "quantity" to cleanQuantity,
            "unit" to cleanUnit,
            "brand" to cleanBrand,
            "area" to cleanArea,
            "location" to cleanLocation,
            "groupName" to cleanGroupName,
            "condition" to cleanCondition,
            "controlType" to cleanControlType,
            "controlReason" to cleanControlReason,
            "minStock" to cleanMinStock,
            "manufacturingDate" to cleanMfgDate,
            "expiryDate" to cleanExpDate,
            "expiryAlertDays" to cleanAlertDays,
            "photoUrl" to cleanPhoto,
            "notes" to cleanNotes,
            "updatedByEmail" to actorEmail.take(120),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      } else {
        val batch = db.batch()
        batch.set(
          docRef,
          mapOf(
            "ownerId" to uid,
            "name" to cleanName,
            "code" to cleanCode,
            "category" to cleanCategory,
            "quantity" to cleanQuantity,
            "unit" to cleanUnit,
            "brand" to cleanBrand,
            "area" to cleanArea,
            "location" to cleanLocation,
            "groupName" to cleanGroupName,
            "condition" to cleanCondition,
            "controlType" to cleanControlType,
            "controlReason" to cleanControlReason,
            "minStock" to cleanMinStock,
            "manufacturingDate" to cleanMfgDate,
            "expiryDate" to cleanExpDate,
            "expiryAlertDays" to cleanAlertDays,
            "photoUrl" to cleanPhoto,
            "notes" to cleanNotes,
            "createdByEmail" to actorEmail.take(120),
            "updatedByEmail" to actorEmail.take(120),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
        if (cleanQuantity > 0.0) {
          val movId = "mov_${UUID.randomUUID().toString().replace("-", "").take(16)}"
          val cleanActorName = actorName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100)
          batch.set(
            inventoryMovementsCollection().document(movId),
            mapOf(
              "ownerId" to uid,
              "movementType" to InventoryMovementType.INGRESO.rawValue,
              "inventoryItemId" to cleanId,
              "itemName" to cleanName,
              "itemCode" to cleanCode,
              "itemCategory" to cleanCategory,
              "unit" to cleanUnit,
              "brand" to cleanBrand,
              "quantity" to cleanQuantity,
              "destinationType" to InventoryDestinationType.BODEGA.rawValue,
              "projectId" to "",
              "projectName" to "",
              "projectCode" to "",
              "destinationDetail" to cleanArea,
              "returnToTarget" to "",
              "previousCondition" to "",
              "newCondition" to cleanCondition,
              "relatedRequestId" to "",
              "notes" to (cleanNotes.ifBlank { "Ingreso inicial al catálogo de Bodega" }).take(240),
              "performedByEmail" to actorEmail.take(120),
              "performedByName" to cleanActorName,
              "createdAtMillis" to System.currentTimeMillis(),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
        }
        batch.commit().awaitQueued()
      }
      if (cleanBrand.isNotBlank()) {
        saveInventoryBrandInternal(cleanBrand, uid, actorEmail)
      }
      Result.success(cleanId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun updateInventoryQuantity(itemId: String, newQuantity: Double): Result<Unit> {
    val cleanId = itemId.trim()
    val path = "inventoryItems/$cleanId"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      require(cleanId.isNotBlank()) { "Ítem inválido." }
      val clamped = roundQty2(newQuantity)
      inventoryItemsCollection().document(cleanId).update(
        mapOf(
          "quantity" to clamped,
          "updatedByEmail" to actorEmail.take(120),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteInventoryItem(itemId: String): Result<Unit> {
    val cleanId = itemId.trim()
    val path = "inventoryItems/$cleanId"
    return try {
      requireUserId()
      require(cleanId.isNotBlank()) { "Ítem inválido." }
      inventoryItemsCollection().document(cleanId).delete().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  fun observeInventoryMovements(): Flow<List<InventoryMovement>> = flow {
    val uid = auth.currentUser?.uid ?: run {
      emit(emptyList())
      return@flow
    }
    val path = "inventoryMovements"
    emitAll(
      inventoryMovementsCollection()
        .snapshots(MetadataChanges.INCLUDE)
        .map { snapshot ->
          snapshot.documents.mapNotNull { doc ->
            doc.toObject(InventoryMovement::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(id = doc.id)
          }.sortedByDescending { it.createdAtMillis }
            .take(300)
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, uid)
          emit(emptyList())
        }
    )
  }

  fun observeProjectInventory(
    projectId: String,
    userEmail: String,
    includeAllWarehouse: Boolean,
  ): Flow<List<ProjectInventoryItem>> = flow {
    val uid = requireUserId()
    val emailLower = userEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: requireUserEmail()
    val path = "projects/$projectId/projectInventory"
    val baseQuery = if (includeAllWarehouse) {
      projectInventoryCollection(projectId)
    } else {
      projectInventoryCollection(projectId).whereArrayContains("memberEmails", emailLower)
    }
    emitAll(
      baseQuery
        .snapshots(MetadataChanges.INCLUDE)
        .map { snapshot ->
          snapshot.documents.mapNotNull { doc ->
            doc.toObject(ProjectInventoryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(id = doc.id, hasPendingWrites = doc.metadata.hasPendingWrites())
          }.filter { it.quantity > 0.0 || it.resolvedCategory != InventoryCategory.CONSUMIBLES }
            .sortedBy { it.name.lowercase(Locale.ROOT) }
        }
        .catch { error ->
          if (includeAllWarehouse) {
            emitAll(
              projectInventoryCollection(projectId)
                .whereArrayContains("memberEmails", emailLower)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                  snapshot.documents.mapNotNull { doc ->
                    doc.toObject(ProjectInventoryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                      ?.copy(id = doc.id, hasPendingWrites = doc.metadata.hasPendingWrites())
                  }.sortedBy { it.name.lowercase(Locale.ROOT) }
                }
                .catch { fallbackErr ->
                  logFlowError(fallbackErr, OperationType.LIST, path, uid)
                  emit(emptyList())
                }
            )
          } else {
            logFlowError(error, OperationType.LIST, path, uid)
            emit(emptyList())
          }
        }
    )
  }

  fun observeAllProjectsInventory(
    projects: List<Project>,
    userEmail: String,
    includeAllWarehouse: Boolean,
  ): Flow<List<ProjectInventoryItem>> {
    val active = projects.filter { !it.deleted }
    if (active.isEmpty()) return flowOf(emptyList())
    val perProject = active.map { proj ->
      observeProjectInventory(proj.id, userEmail, includeAllWarehouse)
    }
    return combine(perProject) { arrays ->
      arrays.flatMap { it }
        .sortedWith(compareBy<ProjectInventoryItem> { it.projectName.lowercase(Locale.ROOT) }.thenBy { it.name.lowercase(Locale.ROOT) })
    }
  }

  fun observeInventoryRequests(
    userEmail: String,
    includeAllWarehouse: Boolean,
  ): Flow<List<InventoryRequest>> = flow {
    val uid = auth.currentUser?.uid ?: run {
      emit(emptyList())
      return@flow
    }
    val cleanEmail = userEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: run {
      emit(emptyList())
      return@flow
    }
    val path = "inventoryRequests"
    val ownFlow = inventoryRequestsCollection()
      .whereEqualTo("requesterEmail", cleanEmail)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snap ->
        snap.documents.mapNotNull { doc ->
          doc.toObject(InventoryRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.copy(id = doc.id, hasPendingWrites = doc.metadata.hasPendingWrites())
        }
      }
      .catch { err ->
        logFlowError(err, OperationType.LIST, path, uid)
        emit(emptyList())
      }

    val memberFlow = inventoryRequestsCollection()
      .whereArrayContains("memberEmails", cleanEmail)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snap ->
        snap.documents.mapNotNull { doc ->
          doc.toObject(InventoryRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.copy(id = doc.id, hasPendingWrites = doc.metadata.hasPendingWrites())
        }
      }
      .catch { err ->
        logFlowError(err, OperationType.LIST, path, uid)
        emit(emptyList())
      }

    val allFlow = if (includeAllWarehouse) {
      inventoryRequestsCollection()
        .snapshots(MetadataChanges.INCLUDE)
        .map { snap ->
          snap.documents.mapNotNull { doc ->
            doc.toObject(InventoryRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(id = doc.id, hasPendingWrites = doc.metadata.hasPendingWrites())
          }
        }
        .catch { err ->
          logFlowError(err, OperationType.LIST, path, uid)
          emit(emptyList())
        }
    } else {
      flowOf(emptyList())
    }

    emitAll(
      combine(ownFlow, memberFlow, allFlow) { own, member, all ->
        (all + member + own)
          .distinctBy { it.id }
          .sortedByDescending { it.requestedAtMillis }
      }
    )
  }

  private fun buildProjectInventoryPayloadMap(
    uid: String,
    project: Project,
    invId: String,
    name: String,
    code: String,
    category: InventoryCategory,
    quantity: Double,
    unit: InventoryUnit,
    brand: String,
    photoUrl: String,
    condition: String,
    controlType: InventoryControlType,
    controlReason: InventoryControlReason,
    manufacturingDate: String,
    expiryDate: String,
    expiryAlertDays: Int,
    notes: String,
    movementId: String,
    actorEmail: String,
    originType: ProjectInventoryOrigin = ProjectInventoryOrigin.BODEGA_DESPACHO,
    documentRef: String = "",
    supplierName: String = "",
    reconciledWithWarehouse: Boolean = true,
    existingOwnerId: String? = null,
    includeCreatedAt: Boolean = true,
  ): Map<String, Any> = buildMap {
    put("ownerId", existingOwnerId?.takeIf { it.isNotBlank() } ?: project.ownerId.ifBlank { uid })
    put("projectId", project.id)
    put("projectName", project.name.trim().ifBlank { "Proyecto" }.take(120))
    put("projectCode", project.code.trim().take(30))
    put("inventoryItemId", invId)
    put("name", name.trim().take(80))
    put("code", code.trim().take(40))
    put("category", category.name)
    put("quantity", roundQty2(quantity))
    put("unit", unit.code)
    put("brand", brand.trim().take(60))
    put("photoUrl", photoUrl.trim().take(450_000))
    put("condition", resolveConditionForCategory(condition, category))
    put("controlType", controlType.rawValue)
    put("controlReason", controlReason.rawValue)
    put("manufacturingDate", sanitizeIsoDateKey(manufacturingDate))
    put("expiryDate", sanitizeIsoDateKey(expiryDate))
    put("expiryAlertDays", normalizeExpiryAlertDays(expiryAlertDays))
    put("notes", notes.trim().take(200))
    put("originType", originType.rawValue)
    put("documentRef", documentRef.trim().take(80))
    put("supplierName", supplierName.trim().take(100))
    put("reconciledWithWarehouse", reconciledWithWarehouse)
    put("memberEmails", project.memberEmails.ifEmpty { listOf(actorEmail) })
    put("editorEmails", project.editorEmails.ifEmpty { listOf(actorEmail) })
    if (project.bodegueroEmails.isNotEmpty()) put("bodegueroEmails", project.bodegueroEmails)
    if (project.supervisorEmails.isNotEmpty()) put("supervisorEmails", project.supervisorEmails)
    val admins = project.resolvedAdminEmails()
    if (admins.isNotEmpty()) put("adminEmails", admins)
    put("lastMovementId", movementId.take(128))
    put("updatedByEmail", actorEmail.take(120))
    if (includeCreatedAt) {
      put("createdAt", FieldValue.serverTimestamp())
    }
    put("updatedAt", FieldValue.serverTimestamp())
  }

  suspend fun registerWarehouseIngreso(
    item: InventoryItem,
    addQuantity: Double,
    newCondition: InventoryCondition? = null,
    reason: InventoryIngresoReason = InventoryIngresoReason.COMPRA,
    documentRef: String = "",
    counterparty: String = "",
    notes: String = "",
    actorName: String = "",
  ): Result<Unit> {
    val path = "inventoryItems/${item.id}"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val cleanAdd = roundQty2(addQuantity)
      require(item.id.isNotBlank()) { "Ítem inválido." }
      require(cleanAdd > 0.0) { "La cantidad de ingreso debe ser mayor a cero." }

      val docRef = inventoryItemsCollection().document(item.id)
      val snap = getDocumentCacheFirstOrNull(docRef)
      val currentQty = snap?.getDouble("quantity") ?: item.quantity
      val nextQty = roundQty2(currentQty + cleanAdd)
      val catEnum = item.resolvedCategory
      val prevCond = if (catEnum == InventoryCategory.CONSUMIBLES) {
        ""
      } else {
        resolveConditionForCategory(snap?.getString("condition") ?: item.condition, catEnum)
      }
      val nextCond = if (catEnum == InventoryCategory.CONSUMIBLES) {
        ""
      } else {
        resolveConditionForCategory(newCondition?.rawValue ?: prevCond, catEnum)
      }

      val movId = "mov_${UUID.randomUUID().toString().replace("-", "").take(16)}"
      val cleanActorName = actorName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100)
      val batch = db.batch()
      batch.update(
        docRef,
        mapOf(
          "quantity" to nextQty,
          "condition" to nextCond,
          "updatedByEmail" to actorEmail.take(120),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      batch.set(
        inventoryMovementsCollection().document(movId),
        mapOf(
          "ownerId" to uid,
          "movementType" to InventoryMovementType.INGRESO.rawValue,
          "movementReason" to reason.rawValue,
          "originType" to "BODEGA_CENTRAL",
          "affectWarehouseStock" to true,
          "documentRef" to documentRef.trim().take(80),
          "counterparty" to counterparty.trim().take(100),
          "inventoryItemId" to item.id,
          "itemName" to item.name.trim().take(80),
          "itemCode" to item.code.trim().take(40),
          "itemCategory" to catEnum.name,
          "unit" to item.resolvedUnit.code,
          "brand" to item.brand.trim().take(60),
          "quantity" to cleanAdd,
          "destinationType" to InventoryDestinationType.BODEGA.rawValue,
          "projectId" to "",
          "projectName" to "",
          "projectCode" to "",
          "destinationDetail" to item.resolvedArea.rawValue,
          "returnToTarget" to "",
          "previousCondition" to prevCond,
          "newCondition" to nextCond,
          "relatedRequestId" to "",
          "notes" to notes.trim().ifBlank { reason.label }.take(240),
          "performedByEmail" to actorEmail.take(120),
          "performedByName" to cleanActorName,
          "createdAtMillis" to System.currentTimeMillis(),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      batch.commit().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun registerWarehouseEgreso(
    item: InventoryItem,
    project: Project?,
    destinationType: InventoryDestinationType,
    destinationDetail: String = "",
    outQuantity: Double,
    reason: InventoryEgresoReason = if (destinationType == InventoryDestinationType.PROYECTO) InventoryEgresoReason.DESPACHO_PROYECTO else InventoryEgresoReason.OTRO,
    documentRef: String = "",
    counterparty: String = "",
    notes: String = "",
    actorName: String = "",
  ): Result<Unit> {
    val path = "inventoryItems/${item.id}"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val cleanOut = roundQty2(outQuantity)
      require(item.id.isNotBlank()) { "Ítem inválido." }
      require(cleanOut > 0.0) { "La cantidad de egreso debe ser mayor a cero." }
      if (destinationType == InventoryDestinationType.PROYECTO) {
        require(project != null) { "Selecciona el proyecto destino del egreso." }
      }

      val docRef = inventoryItemsCollection().document(item.id)
      val snap = getDocumentCacheFirstOrNull(docRef)
      val currentQty = (snap?.getDouble("quantity") ?: item.quantity).coerceAtLeast(0.0)
      require(cleanOut <= currentQty + 1e-6) {
        "Stock insuficiente en Bodega (disponible: ${formatInventoryQuantity(currentQty)} ${item.resolvedUnit.shortLabel})."
      }
      val nextBodegaQty = roundQty2((currentQty - cleanOut).coerceAtLeast(0.0))
      val catEnum = item.resolvedCategory
      val cleanCond = resolveConditionForCategory(snap?.getString("condition") ?: item.condition, catEnum)
      val movId = "mov_${UUID.randomUUID().toString().replace("-", "").take(16)}"
      val cleanActorName = actorName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100)

      val batch = db.batch()
      batch.update(
        docRef,
        mapOf(
          "quantity" to nextBodegaQty,
          "updatedByEmail" to actorEmail.take(120),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )

      if (destinationType == InventoryDestinationType.PROYECTO && project != null) {
        val projInvRef = projectInventoryCollection(project.id).document(item.id)
        val projSnap = getDocumentCacheFirstOrNull(projInvRef)
        val existingProjQty = projSnap?.getDouble("quantity")?.coerceAtLeast(0.0) ?: 0.0
        val nextProjQty = roundQty2(existingProjQty + cleanOut)
        val existingProjOwner = projSnap?.getString("ownerId").orEmpty()
        val payload = buildProjectInventoryPayloadMap(
          uid = uid,
          project = project,
          invId = item.id,
          name = item.name,
          code = item.code,
          category = catEnum,
          quantity = nextProjQty,
          unit = item.resolvedUnit,
          brand = item.brand,
          photoUrl = item.photoUrl,
          condition = cleanCond,
          controlType = item.resolvedControlType,
          controlReason = item.resolvedControlReason,
          manufacturingDate = item.manufacturingDate,
          expiryDate = item.expiryDate,
          expiryAlertDays = item.expiryAlertDays,
          notes = notes.trim().ifBlank { item.notes },
          movementId = movId,
          actorEmail = actorEmail,
          originType = ProjectInventoryOrigin.BODEGA_DESPACHO,
          documentRef = documentRef,
          supplierName = counterparty,
          reconciledWithWarehouse = true,
          existingOwnerId = existingProjOwner,
          includeCreatedAt = projSnap?.exists() != true,
        )
        if (projSnap?.exists() == true) {
          batch.update(projInvRef, payload)
        } else {
          batch.set(projInvRef, payload)
        }
      }

      val destLabel = when (destinationType) {
        InventoryDestinationType.PROYECTO -> project?.name.orEmpty().trim().take(120)
        InventoryDestinationType.OTRO -> destinationDetail.trim().ifBlank {
          counterparty.trim().ifBlank { reason.label }
        }.take(120)
        InventoryDestinationType.BODEGA -> "Bodega"
      }
      batch.set(
        inventoryMovementsCollection().document(movId),
        mapOf(
          "ownerId" to uid,
          "movementType" to InventoryMovementType.EGRESO.rawValue,
          "movementReason" to reason.rawValue,
          "originType" to "BODEGA_CENTRAL",
          "affectWarehouseStock" to true,
          "documentRef" to documentRef.trim().take(80),
          "counterparty" to counterparty.trim().take(100),
          "inventoryItemId" to item.id,
          "itemName" to item.name.trim().take(80),
          "itemCode" to item.code.trim().take(40),
          "itemCategory" to catEnum.name,
          "unit" to item.resolvedUnit.code,
          "brand" to item.brand.trim().take(60),
          "quantity" to cleanOut,
          "destinationType" to destinationType.rawValue,
          "projectId" to (project?.id.orEmpty().take(128)),
          "projectName" to (project?.name.orEmpty().trim().take(120)),
          "projectCode" to (project?.code.orEmpty().trim().take(30)),
          "destinationDetail" to destLabel,
          "returnToTarget" to "",
          "previousCondition" to cleanCond,
          "newCondition" to cleanCond,
          "relatedRequestId" to "",
          "notes" to notes.trim().take(240),
          "performedByEmail" to actorEmail.take(120),
          "performedByName" to cleanActorName,
          "createdAtMillis" to System.currentTimeMillis(),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      batch.commit().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun registerDirectProjectInventoryEntry(
    project: Project,
    catalogItem: InventoryItem? = null,
    name: String,
    code: String = "",
    category: InventoryCategory = InventoryCategory.CONSUMIBLES,
    quantity: Double,
    unit: InventoryUnit = InventoryUnit.UNID,
    brand: String = "",
    condition: String = "",
    originType: ProjectInventoryOrigin = ProjectInventoryOrigin.BODEGA_SIN_DESCUENTO,
    documentRef: String = "",
    supplierName: String = "",
    notes: String = "",
    actorName: String = "",
  ): Result<Unit> {
    val path = "projects/${project.id}/projectInventory"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val cleanQty = roundQty2(quantity)
      require(cleanQty > 0.0) { "La cantidad de ingreso debe ser mayor a cero." }
      val effOrigin = if (originType == ProjectInventoryOrigin.COMPRA_DIRECTA) {
        ProjectInventoryOrigin.COMPRA_DIRECTA
      } else {
        ProjectInventoryOrigin.BODEGA_SIN_DESCUENTO
      }
      val finalCat = catalogItem?.resolvedCategory ?: category
      val finalUnit = catalogItem?.resolvedUnit ?: unit
      val finalName = catalogItem?.name?.trim()?.ifBlank { name.trim() } ?: name.trim()
      require(finalName.isNotBlank()) { "Ingresa el nombre del material o ítem." }
      val invId = catalogItem?.id?.takeIf { it.isNotBlank() }
        ?: "dir_${UUID.randomUUID().toString().replace("-", "").take(16)}"
      val cleanCode = (catalogItem?.code ?: code).trim().take(40)
      val cleanBrand = (catalogItem?.brand ?: brand).trim().take(60)
      val cleanCond = resolveConditionForCategory(
        condition.ifBlank { catalogItem?.condition.orEmpty() },
        finalCat
      )
      val movId = "mov_${UUID.randomUUID().toString().replace("-", "").take(16)}"
      val cleanActorName = actorName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100)
      val projInvRef = projectInventoryCollection(project.id).document(invId)
      val projSnap = getDocumentCacheFirstOrNull(projInvRef)
      val existingQty = projSnap?.getDouble("quantity")?.coerceAtLeast(0.0) ?: 0.0
      val nextQty = roundQty2(existingQty + cleanQty)
      val existingOwner = projSnap?.getString("ownerId").orEmpty()
      val reconciled = effOrigin == ProjectInventoryOrigin.COMPRA_DIRECTA

      val payload = buildProjectInventoryPayloadMap(
        uid = uid,
        project = project,
        invId = invId,
        name = finalName,
        code = cleanCode,
        category = finalCat,
        quantity = nextQty,
        unit = finalUnit,
        brand = cleanBrand,
        photoUrl = catalogItem?.photoUrl.orEmpty(),
        condition = cleanCond,
        controlType = catalogItem?.resolvedControlType ?: InventoryControlType.NORMAL,
        controlReason = catalogItem?.resolvedControlReason ?: InventoryControlReason.NONE,
        manufacturingDate = catalogItem?.manufacturingDate.orEmpty(),
        expiryDate = catalogItem?.expiryDate.orEmpty(),
        expiryAlertDays = catalogItem?.expiryAlertDays ?: 30,
        notes = notes.trim().ifBlank { effOrigin.label },
        movementId = movId,
        actorEmail = actorEmail,
        originType = effOrigin,
        documentRef = documentRef,
        supplierName = supplierName,
        reconciledWithWarehouse = reconciled,
        existingOwnerId = existingOwner,
        includeCreatedAt = projSnap?.exists() != true,
      )

      val batch = db.batch()
      if (projSnap?.exists() == true) {
        batch.update(projInvRef, payload)
      } else {
        batch.set(projInvRef, payload)
      }

      val movReason = if (effOrigin == ProjectInventoryOrigin.COMPRA_DIRECTA) {
        "COMPRA_DIRECTA_PROYECTO"
      } else {
        "BODEGA_SIN_DESCUENTO"
      }
      val counterpartyValue = supplierName.trim().ifBlank {
        if (effOrigin == ProjectInventoryOrigin.BODEGA_SIN_DESCUENTO) "Bodega Central (s/desc)" else "Proveedor directo"
      }.take(100)
      batch.set(
        inventoryMovementsCollection().document(movId),
        mapOf(
          "ownerId" to uid,
          "movementType" to InventoryMovementType.INGRESO.rawValue,
          "movementReason" to movReason,
          "originType" to effOrigin.rawValue,
          "affectWarehouseStock" to false,
          "documentRef" to documentRef.trim().take(80),
          "counterparty" to counterpartyValue,
          "inventoryItemId" to invId,
          "itemName" to finalName.take(80),
          "itemCode" to cleanCode,
          "itemCategory" to finalCat.name,
          "unit" to finalUnit.code,
          "brand" to cleanBrand,
          "quantity" to cleanQty,
          "destinationType" to InventoryDestinationType.PROYECTO.rawValue,
          "projectId" to project.id.take(128),
          "projectName" to project.name.trim().take(120),
          "projectCode" to project.code.trim().take(30),
          "destinationDetail" to "${project.name.trim()} (${effOrigin.shortBadge})".take(120),
          "returnToTarget" to "",
          "previousCondition" to "",
          "newCondition" to cleanCond,
          "relatedRequestId" to "",
          "notes" to notes.trim().ifBlank { effOrigin.label }.take(240),
          "performedByEmail" to actorEmail.take(120),
          "performedByName" to cleanActorName,
          "createdAtMillis" to System.currentTimeMillis(),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      batch.commit().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun toggleProjectInventoryReconciled(
    projectId: String,
    inventoryItemId: String,
    reconciled: Boolean,
  ): Result<Unit> {
    val path = "projects/$projectId/projectInventory/$inventoryItemId"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      projectInventoryCollection(projectId).document(inventoryItemId).update(
        mapOf(
          "reconciledWithWarehouse" to reconciled,
          "updatedByEmail" to actorEmail.take(120),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun registerWarehouseDevolucion(
    item: InventoryItem?,
    project: Project?,
    projectInvItem: ProjectInventoryItem?,
    returnQuantity: Double,
    returnToTarget: String,
    newCondition: InventoryCondition? = null,
    notes: String = "",
    actorName: String = "",
  ): Result<Unit> {
    val invId = item?.id?.takeIf { it.isNotBlank() } ?: projectInvItem?.inventoryItemId.orEmpty()
    val path = "inventoryItems/$invId"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      require(invId.isNotBlank()) { "Ítem inválido para devolución." }
      val cleanQty = roundQty2(returnQuantity)
      require(cleanQty > 0.0) { "La cantidad de devolución debe ser mayor a cero." }
      val normalizedTarget = if (returnToTarget.trim().uppercase(Locale.ROOT) == "PROYECTO") "PROYECTO" else "BODEGA"
      if (normalizedTarget == "PROYECTO") {
        require(project != null) { "Selecciona el proyecto donde queda el ítem." }
      }

      val catEnum = item?.resolvedCategory ?: projectInvItem?.resolvedCategory ?: InventoryCategory.REPUESTO_OTRO
      val supportsCond = catEnum != InventoryCategory.CONSUMIBLES
      val prevCond = if (!supportsCond) "" else resolveConditionForCategory(
        projectInvItem?.condition?.ifBlank { item?.condition } ?: item?.condition,
        catEnum
      )
      val resolvedNewCond = if (!supportsCond) "" else resolveConditionForCategory(
        newCondition?.rawValue ?: prevCond,
        catEnum
      )

      val itemName = (item?.name ?: projectInvItem?.name.orEmpty()).trim().take(80)
      val itemCode = (item?.code ?: projectInvItem?.code.orEmpty()).trim().take(40)
      val itemUnit = item?.resolvedUnit ?: projectInvItem?.resolvedUnit ?: InventoryUnit.UNID
      val itemBrand = (item?.brand ?: projectInvItem?.brand.orEmpty()).trim().take(60)
      val movId = "mov_${UUID.randomUUID().toString().replace("-", "").take(16)}"
      val cleanActorName = actorName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100)

      val batch = db.batch()
      if (normalizedTarget == "BODEGA") {
        val invRef = inventoryItemsCollection().document(invId)
        val invSnap = getDocumentCacheFirstOrNull(invRef)
        if (invSnap?.exists() == true) {
          val baseQty = (invSnap.getDouble("quantity") ?: item?.quantity ?: 0.0).coerceAtLeast(0.0)
          batch.update(
            invRef,
            mapOf(
              "quantity" to roundQty2(baseQty + cleanQty),
              "condition" to resolvedNewCond,
              "updatedByEmail" to actorEmail.take(120),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
        }
        if (project != null && projectInvItem != null) {
          val projInvRef = projectInventoryCollection(project.id).document(invId)
          val projSnap = getDocumentCacheFirstOrNull(projInvRef)
          val currentProjQty = (projSnap?.getDouble("quantity") ?: projectInvItem.quantity).coerceAtLeast(0.0)
          val nextProjQty = roundQty2((currentProjQty - cleanQty).coerceAtLeast(0.0))
          if (projSnap?.exists() == true) {
            if (nextProjQty <= 0.0001) {
              batch.delete(projInvRef)
            } else {
              batch.update(
                projInvRef,
                mapOf(
                  "quantity" to nextProjQty,
                  "lastMovementId" to movId,
                  "updatedByEmail" to actorEmail.take(120),
                  "updatedAt" to FieldValue.serverTimestamp(),
                )
              )
            }
          }
        }
      } else if (project != null) {
        val projInvRef = projectInventoryCollection(project.id).document(invId)
        val projSnap = getDocumentCacheFirstOrNull(projInvRef)
        val existingQty = projSnap?.getDouble("quantity")?.coerceAtLeast(0.0)
          ?: projectInvItem?.quantity?.coerceAtLeast(0.0)
          ?: cleanQty
        val finalProjQty = if (existingQty > 0.0) existingQty else cleanQty
        val payload = buildProjectInventoryPayloadMap(
          uid = uid,
          project = project,
          invId = invId,
          name = itemName,
          code = itemCode,
          category = catEnum,
          quantity = finalProjQty,
          unit = itemUnit,
          brand = itemBrand,
          photoUrl = item?.photoUrl ?: projectInvItem?.photoUrl.orEmpty(),
          condition = resolvedNewCond,
          controlType = item?.resolvedControlType ?: projectInvItem?.resolvedControlType ?: InventoryControlType.NORMAL,
          controlReason = item?.resolvedControlReason ?: InventoryControlReason.NONE,
          manufacturingDate = item?.manufacturingDate ?: projectInvItem?.manufacturingDate.orEmpty(),
          expiryDate = item?.expiryDate ?: projectInvItem?.expiryDate.orEmpty(),
          expiryAlertDays = item?.expiryAlertDays ?: projectInvItem?.expiryAlertDays ?: 30,
          notes = notes.trim().ifBlank { projectInvItem?.notes ?: item?.notes.orEmpty() },
          movementId = movId,
          actorEmail = actorEmail,
          originType = projectInvItem?.resolvedOrigin ?: ProjectInventoryOrigin.BODEGA_DESPACHO,
          documentRef = projectInvItem?.documentRef.orEmpty(),
          supplierName = projectInvItem?.supplierName.orEmpty(),
          reconciledWithWarehouse = projectInvItem?.reconciledWithWarehouse ?: true,
          existingOwnerId = projSnap?.getString("ownerId"),
          includeCreatedAt = projSnap?.exists() != true,
        )
        if (projSnap?.exists() == true) {
          batch.update(projInvRef, payload)
        } else {
          batch.set(projInvRef, payload)
        }
      }

      val destType = if (normalizedTarget == "BODEGA") InventoryDestinationType.BODEGA else InventoryDestinationType.PROYECTO
      batch.set(
        inventoryMovementsCollection().document(movId),
        mapOf(
          "ownerId" to uid,
          "movementType" to InventoryMovementType.DEVOLUCION.rawValue,
          "movementReason" to "DEVOLUCION_PROYECTO",
          "originType" to "PROYECTO",
          "affectWarehouseStock" to (normalizedTarget == "BODEGA"),
          "documentRef" to "",
          "counterparty" to project?.name.orEmpty().trim().take(100),
          "inventoryItemId" to invId,
          "itemName" to itemName,
          "itemCode" to itemCode,
          "itemCategory" to catEnum.name,
          "unit" to itemUnit.code,
          "brand" to itemBrand,
          "quantity" to cleanQty,
          "destinationType" to destType.rawValue,
          "projectId" to (project?.id.orEmpty().take(128)),
          "projectName" to (project?.name.orEmpty().trim().take(120)),
          "projectCode" to (project?.code.orEmpty().trim().take(30)),
          "destinationDetail" to if (normalizedTarget == "BODEGA") "Vuelve a Bodega" else "Queda en Proyecto (${project?.name.orEmpty()})",
          "returnToTarget" to normalizedTarget,
          "previousCondition" to prevCond,
          "newCondition" to resolvedNewCond,
          "relatedRequestId" to "",
          "notes" to notes.trim().take(240),
          "performedByEmail" to actorEmail.take(120),
          "performedByName" to cleanActorName,
          "createdAtMillis" to System.currentTimeMillis(),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      batch.commit().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun submitInventoryCartRequest(
    project: Project,
    turbineNumber: String,
    lines: List<InventoryRequestLine>,
    notes: String,
    requesterName: String,
    requesterRole: String,
  ): Result<String> {
    val cleanId = "req_${UUID.randomUUID().toString().replace("-", "").take(16)}"
    val path = "inventoryRequests/$cleanId"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val validLines = lines
        .filter { it.name.trim().isNotEmpty() && it.requestedQty > 0.0 }
        .take(50)
      require(validLines.isNotEmpty()) { "El carrito no tiene ítems válidos." }

      val cleanName = requesterName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100)
      val payload = buildMap<String, Any> {
        put("ownerId", uid)
        put("projectId", project.id)
        put("projectName", project.name.trim().ifBlank { "Proyecto" }.take(120))
        put("projectCode", project.code.trim().take(30))
        put("turbineNumber", turbineNumber.trim().take(60))
        put("memberEmails", project.memberEmails.ifEmpty { listOf(actorEmail) })
        put("editorEmails", project.editorEmails.ifEmpty { listOf(actorEmail) })
        if (project.bodegueroEmails.isNotEmpty()) put("bodegueroEmails", project.bodegueroEmails)
        if (project.supervisorEmails.isNotEmpty()) put("supervisorEmails", project.supervisorEmails)
        val admins = project.resolvedAdminEmails()
        if (admins.isNotEmpty()) put("adminEmails", admins)
        put("requesterEmail", actorEmail.take(120))
        put("requesterName", cleanName)
        put("requesterRole", requesterRole.trim().take(30))
        put("status", InventoryRequestStatus.PENDING.rawValue)
        put("lines", validLines.map { it.copy(approvedQty = 0.0).toMap() })
        put("notes", notes.trim().take(300))
        put("resolvedByEmail", "")
        put("resolvedByName", "")
        put("resolvedByRole", "")
        put("resolutionNote", "")
        put("requestedAtMillis", System.currentTimeMillis())
        put("resolvedAtMillis", 0L)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }
      inventoryRequestsCollection().document(cleanId).set(payload).awaitQueued()
      Result.success(cleanId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  suspend fun cancelInventoryCartRequest(requestId: String): Result<Unit> {
    val cleanId = requestId.trim()
    val path = "inventoryRequests/$cleanId"
    return try {
      requireUserId()
      require(cleanId.isNotBlank()) { "Solicitud inválida." }
      inventoryRequestsCollection().document(cleanId).delete().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun resolveInventoryCartRequest(
    request: InventoryRequest,
    approvedQtyByLineId: Map<String, Double>,
    rejectRequest: Boolean,
    resolutionNote: String,
    actorName: String,
    actorRole: String,
    currentCatalog: List<InventoryItem>,
    activeProjects: List<Project>,
  ): Result<Unit> {
    val path = "inventoryRequests/${request.id}"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      require(request.id.isNotBlank()) { "Solicitud inválida." }
      val cleanActorName = actorName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100)
      val cleanResNote = resolutionNote.trim().take(300)
      val nowMillis = System.currentTimeMillis()

      if (rejectRequest) {
        inventoryRequestsCollection().document(request.id).update(
          mapOf(
            "status" to InventoryRequestStatus.REJECTED.rawValue,
            "lines" to request.lines.map { it.copy(approvedQty = 0.0).toMap() },
            "resolvedByEmail" to actorEmail.take(120),
            "resolvedByName" to cleanActorName,
            "resolvedByRole" to actorRole.trim().take(30),
            "resolutionNote" to cleanResNote,
            "resolvedAtMillis" to nowMillis,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
        return Result.success(Unit)
      }

      val targetProject = activeProjects.firstOrNull { it.id == request.projectId }
        ?: getDocumentCacheFirstOrNull(projectsCollection().document(request.projectId))
          ?.toObject(Project::class.java)
        ?: Project(
          id = request.projectId,
          ownerId = request.ownerId,
          name = request.projectName,
          code = request.projectCode,
          memberEmails = request.memberEmails,
          editorEmails = request.editorEmails,
          bodegueroEmails = request.bodegueroEmails,
          supervisorEmails = request.supervisorEmails,
          adminEmails = request.adminEmails,
        )

      val batch = db.batch()
      val updatedLines = mutableListOf<InventoryRequestLine>()
      var anyDispatched = false
      var anyShortfall = false

      for (line in request.lines) {
        val desiredQty = roundQty2(approvedQtyByLineId[line.id] ?: line.requestedQty)
        if (desiredQty <= 0.0) {
          updatedLines.add(line.copy(approvedQty = 0.0))
          if (line.requestedQty > 0.0) anyShortfall = true
          continue
        }

        if (line.isNewItemRequest) {
          val newInvId = UUID.randomUUID().toString().replace("-", "").take(20)
          val catEnum = line.resolvedCategory
          val unitEnum = line.resolvedUnit
          val cleanCond = resolveConditionForCategory(InventoryCondition.NUEVO.rawValue, catEnum)
          val invRef = inventoryItemsCollection().document(newInvId)
          batch.set(
            invRef,
            mapOf(
              "ownerId" to uid,
              "name" to line.name.trim().take(80),
              "code" to line.code.trim().take(40),
              "category" to catEnum.name,
              "quantity" to 0.0,
              "unit" to unitEnum.code,
              "brand" to line.brand.trim().take(60),
              "area" to InventoryArea.BODEGA.rawValue,
              "condition" to cleanCond,
              "controlType" to InventoryControlType.NORMAL.rawValue,
              "controlReason" to "",
              "minStock" to 0.0,
              "manufacturingDate" to "",
              "expiryDate" to "",
              "expiryAlertDays" to 30,
              "photoUrl" to "",
              "notes" to line.notes.trim().ifBlank { "Alta desde solicitud de proyecto" }.take(200),
              "createdByEmail" to actorEmail.take(120),
              "updatedByEmail" to actorEmail.take(120),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )

          val ingMovId = "mov_${UUID.randomUUID().toString().replace("-", "").take(16)}"
          batch.set(
            inventoryMovementsCollection().document(ingMovId),
            mapOf(
              "ownerId" to uid,
              "movementType" to InventoryMovementType.INGRESO.rawValue,
              "inventoryItemId" to newInvId,
              "itemName" to line.name.trim().take(80),
              "itemCode" to line.code.trim().take(40),
              "itemCategory" to catEnum.name,
              "unit" to unitEnum.code,
              "brand" to line.brand.trim().take(60),
              "quantity" to desiredQty,
              "destinationType" to InventoryDestinationType.BODEGA.rawValue,
              "projectId" to "",
              "projectName" to "",
              "projectCode" to "",
              "destinationDetail" to "Alta por solicitud de proyecto",
              "returnToTarget" to "",
              "previousCondition" to "",
              "newCondition" to cleanCond,
              "relatedRequestId" to request.id,
              "notes" to cleanResNote.ifBlank { "Ingreso de nuevo ítem solicitado" }.take(240),
              "performedByEmail" to actorEmail.take(120),
              "performedByName" to cleanActorName,
              "createdAtMillis" to nowMillis,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )

          val egrMovId = "mov_${UUID.randomUUID().toString().replace("-", "").take(16)}"
          val projInvRef = projectInventoryCollection(targetProject.id).document(newInvId)
          batch.set(
            projInvRef,
            buildProjectInventoryPayloadMap(
              uid = uid,
              project = targetProject,
              invId = newInvId,
              name = line.name,
              code = line.code,
              category = catEnum,
              quantity = desiredQty,
              unit = unitEnum,
              brand = line.brand,
              photoUrl = "",
              condition = cleanCond,
              controlType = InventoryControlType.NORMAL,
              controlReason = InventoryControlReason.NONE,
              manufacturingDate = "",
              expiryDate = "",
              expiryAlertDays = 30,
              notes = line.notes,
              movementId = egrMovId,
              actorEmail = actorEmail,
              includeCreatedAt = true,
            )
          )
          batch.set(
            inventoryMovementsCollection().document(egrMovId),
            mapOf(
              "ownerId" to uid,
              "movementType" to InventoryMovementType.EGRESO.rawValue,
              "inventoryItemId" to newInvId,
              "itemName" to line.name.trim().take(80),
              "itemCode" to line.code.trim().take(40),
              "itemCategory" to catEnum.name,
              "unit" to unitEnum.code,
              "brand" to line.brand.trim().take(60),
              "quantity" to desiredQty,
              "destinationType" to InventoryDestinationType.PROYECTO.rawValue,
              "projectId" to targetProject.id,
              "projectName" to targetProject.name.trim().take(120),
              "projectCode" to targetProject.code.trim().take(30),
              "destinationDetail" to targetProject.name.trim().take(120),
              "returnToTarget" to "",
              "previousCondition" to cleanCond,
              "newCondition" to cleanCond,
              "relatedRequestId" to request.id,
              "notes" to cleanResNote.ifBlank { "Despacho de carrito aprobado" }.take(240),
              "performedByEmail" to actorEmail.take(120),
              "performedByName" to cleanActorName,
              "createdAtMillis" to (nowMillis + 1L),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          anyDispatched = true
          if (desiredQty + 1e-6 < line.requestedQty) anyShortfall = true
          updatedLines.add(line.copy(inventoryItemId = newInvId, approvedQty = desiredQty))
        } else {
          val invId = line.inventoryItemId.trim()
          val catalogMatch = currentCatalog.firstOrNull { it.id == invId }
          val invRef = inventoryItemsCollection().document(invId)
          val invSnap = getDocumentCacheFirstOrNull(invRef)
          val currentStock = (invSnap?.getDouble("quantity") ?: catalogMatch?.quantity ?: 0.0).coerceAtLeast(0.0)
          val dispatchQty = roundQty2(minOf(desiredQty, currentStock))
          if (dispatchQty <= 0.0) {
            updatedLines.add(line.copy(approvedQty = 0.0))
            anyShortfall = true
            continue
          }
          val catEnum = catalogMatch?.resolvedCategory ?: line.resolvedCategory
          val unitEnum = catalogMatch?.resolvedUnit ?: line.resolvedUnit
          val cleanCond = resolveConditionForCategory(
            invSnap?.getString("condition") ?: catalogMatch?.condition,
            catEnum
          )
          val nextBodegaQty = roundQty2((currentStock - dispatchQty).coerceAtLeast(0.0))
          batch.update(
            invRef,
            mapOf(
              "quantity" to nextBodegaQty,
              "updatedByEmail" to actorEmail.take(120),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )

          val egrMovId = "mov_${UUID.randomUUID().toString().replace("-", "").take(16)}"
          val projInvRef = projectInventoryCollection(targetProject.id).document(invId)
          val projSnap = getDocumentCacheFirstOrNull(projInvRef)
          val existingProjQty = projSnap?.getDouble("quantity")?.coerceAtLeast(0.0) ?: 0.0
          val nextProjQty = roundQty2(existingProjQty + dispatchQty)
          val projPayload = buildProjectInventoryPayloadMap(
            uid = uid,
            project = targetProject,
            invId = invId,
            name = catalogMatch?.name?.ifBlank { line.name } ?: line.name,
            code = catalogMatch?.code ?: line.code,
            category = catEnum,
            quantity = nextProjQty,
            unit = unitEnum,
            brand = catalogMatch?.brand ?: line.brand,
            photoUrl = catalogMatch?.photoUrl.orEmpty(),
            condition = cleanCond,
            controlType = catalogMatch?.resolvedControlType ?: InventoryControlType.NORMAL,
            controlReason = catalogMatch?.resolvedControlReason ?: InventoryControlReason.NONE,
            manufacturingDate = catalogMatch?.manufacturingDate.orEmpty(),
            expiryDate = catalogMatch?.expiryDate.orEmpty(),
            expiryAlertDays = catalogMatch?.expiryAlertDays ?: 30,
            notes = catalogMatch?.notes ?: line.notes,
            movementId = egrMovId,
            actorEmail = actorEmail,
            existingOwnerId = projSnap?.getString("ownerId"),
            includeCreatedAt = projSnap?.exists() != true,
          )
          if (projSnap?.exists() == true) {
            batch.update(projInvRef, projPayload)
          } else {
            batch.set(projInvRef, projPayload)
          }

          batch.set(
            inventoryMovementsCollection().document(egrMovId),
            mapOf(
              "ownerId" to uid,
              "movementType" to InventoryMovementType.EGRESO.rawValue,
              "inventoryItemId" to invId,
              "itemName" to (catalogMatch?.name ?: line.name).trim().take(80),
              "itemCode" to (catalogMatch?.code ?: line.code).trim().take(40),
              "itemCategory" to catEnum.name,
              "unit" to unitEnum.code,
              "brand" to (catalogMatch?.brand ?: line.brand).trim().take(60),
              "quantity" to dispatchQty,
              "destinationType" to InventoryDestinationType.PROYECTO.rawValue,
              "projectId" to targetProject.id,
              "projectName" to targetProject.name.trim().take(120),
              "projectCode" to targetProject.code.trim().take(30),
              "destinationDetail" to targetProject.name.trim().take(120),
              "returnToTarget" to "",
              "previousCondition" to cleanCond,
              "newCondition" to cleanCond,
              "relatedRequestId" to request.id,
              "notes" to cleanResNote.ifBlank { "Despacho de carrito aprobado" }.take(240),
              "performedByEmail" to actorEmail.take(120),
              "performedByName" to cleanActorName,
              "createdAtMillis" to nowMillis,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
          anyDispatched = true
          if (dispatchQty + 1e-6 < line.requestedQty) anyShortfall = true
          updatedLines.add(line.copy(approvedQty = dispatchQty))
        }
      }

      require(anyDispatched) {
        "No hay stock disponible ni cantidades aprobadas mayores a cero para despachar."
      }

      val finalStatus = if (anyShortfall) {
        InventoryRequestStatus.PARTIAL_DISPATCHED.rawValue
      } else {
        InventoryRequestStatus.APPROVED_DISPATCHED.rawValue
      }

      batch.update(
        inventoryRequestsCollection().document(request.id),
        mapOf(
          "status" to finalStatus,
          "lines" to updatedLines.map { it.toMap() },
          "resolvedByEmail" to actorEmail.take(120),
          "resolvedByName" to cleanActorName,
          "resolvedByRole" to actorRole.trim().take(30),
          "resolutionNote" to cleanResNote,
          "resolvedAtMillis" to nowMillis,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      )
      batch.commit().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  fun observeProjectConsumableLists(
    projectId: String,
    userEmail: String,
    includeAllWarehouse: Boolean = false,
  ): Flow<List<ConsumableList>> = flow {
    val uid = requireUserId()
    val emailLower = userEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: requireUserEmail()
    val path = "projects/$projectId/consumableLists"
    val baseQuery = if (includeAllWarehouse) {
      consumableListsCollection(projectId)
    } else {
      consumableListsCollection(projectId).whereArrayContains("memberEmails", emailLower)
    }
    emitAll(
      baseQuery
        .snapshots(MetadataChanges.INCLUDE)
        .map { snapshot ->
          snapshot.documents.mapNotNull { doc ->
            doc.toObject(ConsumableList::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(id = doc.id, hasPendingWrites = doc.metadata.hasPendingWrites())
          }.filter { !it.deleted }
            .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
        }
        .catch { error ->
          if (includeAllWarehouse) {
            emitAll(
              consumableListsCollection(projectId)
                .whereArrayContains("memberEmails", emailLower)
                .snapshots(MetadataChanges.INCLUDE)
                .map { snapshot ->
                  snapshot.documents.mapNotNull { doc ->
                    doc.toObject(ConsumableList::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                      ?.copy(id = doc.id, hasPendingWrites = doc.metadata.hasPendingWrites())
                  }.filter { !it.deleted }
                    .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
                }
                .catch { fallbackErr ->
                  logFlowError(fallbackErr, OperationType.LIST, path, uid)
                  emit(emptyList())
                }
            )
          } else {
            logFlowError(error, OperationType.LIST, path, uid)
            emit(emptyList())
          }
        }
    )
  }

  fun observeAllProjectsConsumableLists(
    projects: List<Project>,
    userEmail: String,
    includeAllWarehouse: Boolean = false,
  ): Flow<List<ConsumableList>> {
    val active = projects.filter { !it.deleted }
    if (active.isEmpty()) return flowOf(emptyList())
    val perProjectFlows = active.map { project ->
      observeProjectConsumableLists(project.id, userEmail, includeAllWarehouse)
    }
    return combine(perProjectFlows) { arrays ->
      arrays.flatMap { it }
        .sortedByDescending { it.updatedAt ?: it.createdAt ?: Timestamp(0, 0) }
    }
  }

  suspend fun createConsumableList(
    project: Project,
    name: String,
    turbineNumber: String = "",
    draft: Boolean = false,
  ): Result<String> {
    val uid = auth.currentUser?.uid
      ?: return Result.failure(IllegalStateException("Debes iniciar sesión con Google para continuar."))
    val cleanId = UUID.randomUUID().toString().replace("-", "").take(20)
    val docRef = consumableListsCollection(project.id).document(cleanId)
    return try {
      val actorEmail = requireUserEmail()
      val cleanName = name.trim().take(100)
      require(cleanName.isNotEmpty()) { "Ingresa un nombre para la lista." }
      val cleanTurbine = turbineNumber.trim().take(60)
      val payload = buildMap<String, Any> {
        put("ownerId", project.ownerId.ifBlank { uid })
        put("projectId", project.id)
        put("projectName", project.name.trim().take(120))
        put("projectCode", project.code.trim().take(30))
        put("turbineNumber", cleanTurbine)
        put("name", cleanName)
        put("memberEmails", project.memberEmails)
        put("editorEmails", project.editorEmails)
        if (project.bodegueroEmails.isNotEmpty()) put("bodegueroEmails", project.bodegueroEmails)
        if (project.supervisorEmails.isNotEmpty()) put("supervisorEmails", project.supervisorEmails)
        val admins = project.resolvedAdminEmails()
        if (admins.isNotEmpty()) put("adminEmails", admins)
        put("items", emptyList<Map<String, Any>>())
        put("draft", draft)
        put("deleted", false)
        put("createdByEmail", actorEmail)
        put("updatedByEmail", actorEmail)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }
      docRef.set(payload).awaitQueued()
      Result.success(cleanId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docRef.path)
      Result.failure(e)
    }
  }

  suspend fun updateConsumableListMeta(
    projectId: String,
    listId: String,
    name: String,
    turbineNumber: String,
  ): Result<Unit> {
    val path = "projects/$projectId/consumableLists/$listId"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      val cleanName = name.trim().take(100)
      require(cleanName.isNotEmpty()) { "Ingresa un nombre para la lista." }
      consumableListsCollection(projectId).document(listId).update(
        mapOf(
          "name" to cleanName,
          "turbineNumber" to turbineNumber.trim().take(60),
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteConsumableList(projectId: String, listId: String): Result<Unit> {
    val path = "projects/$projectId/consumableLists/$listId"
    return try {
      requireUserId()
      consumableListsCollection(projectId).document(listId).delete().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun addItemsToConsumableList(
    list: ConsumableList,
    selectedItems: List<InventoryItem>,
    assignedStages: List<String> = emptyList(),
  ): Result<Unit> {
    val path = "projects/${list.projectId}/consumableLists/${list.id}"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      val cleanStages = normalizeConsumableAssignedStages(assignedStages)
      val existingInvIds = list.items.map { it.inventoryItemId }.toSet()
      val additions = selectedItems
        .filter { it.id.isNotBlank() && it.id !in existingInvIds }
        .map { inv ->
          val compactPhoto = inv.photoUrl.trim().let { raw ->
            when {
              raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> raw.take(500)
              raw.length <= 15_000 -> raw
              else -> ""
            }
          }
          ConsumableListLineItem(
            id = UUID.randomUUID().toString().replace("-", "").take(16),
            seqOrder = 1,
            inventoryItemId = inv.id,
            name = inv.name.trim().take(80),
            code = inv.code.trim().take(40),
            brand = inv.brand.trim().take(60),
            photoUrl = compactPhoto,
            unit = inv.resolvedUnit.code,
            assignedStages = cleanStages,
            logs = emptyList(),
          )
        }
      if (additions.isEmpty()) return Result.success(Unit)
      val merged = (list.items + additions).take(120).mapIndexed { index, line ->
        line.copy(seqOrder = index + 1)
      }
      consumableListsCollection(list.projectId).document(list.id).update(
        mapOf(
          "items" to merged.map { it.toMap() },
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun addManualItemToConsumableList(
    list: ConsumableList,
    name: String,
    code: String = "",
    brand: String = "",
    unit: InventoryUnit = InventoryUnit.UNID,
    assignedStages: List<String> = emptyList(),
  ): Result<Unit> {
    val path = "projects/${list.projectId}/consumableLists/${list.id}"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      val cleanName = name.trim().take(80)
      require(cleanName.isNotEmpty()) { "Ingresa el nombre del material o consumible." }
      val cleanStages = normalizeConsumableAssignedStages(assignedStages)
      val newLine = ConsumableListLineItem(
        id = UUID.randomUUID().toString().replace("-", "").take(16),
        seqOrder = list.items.size + 1,
        inventoryItemId = "",
        name = cleanName,
        code = code.trim().take(40),
        brand = brand.trim().take(60),
        photoUrl = "",
        unit = unit.code,
        assignedStages = cleanStages,
        logs = emptyList(),
      )
      val merged = (list.items + newLine).take(120).mapIndexed { index, line ->
        line.copy(seqOrder = index + 1)
      }
      consumableListsCollection(list.projectId).document(list.id).update(
        mapOf(
          "items" to merged.map { it.toMap() },
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun removeItemFromConsumableList(
    list: ConsumableList,
    lineItemId: String,
  ): Result<Unit> {
    val path = "projects/${list.projectId}/consumableLists/${list.id}"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      val updated = list.items
        .filterNot { it.id == lineItemId }
        .mapIndexed { index, line -> line.copy(seqOrder = index + 1) }
      consumableListsCollection(list.projectId).document(list.id).update(
        mapOf(
          "items" to updated.map { it.toMap() },
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun changeConsumableLineUnit(
    list: ConsumableList,
    lineItemId: String,
    newUnit: InventoryUnit,
  ): Result<Unit> {
    val path = "projects/${list.projectId}/consumableLists/${list.id}"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      var targetInvId = ""
      val updated = list.items.mapIndexed { index, line ->
        if (line.id == lineItemId) {
          targetInvId = line.inventoryItemId
          line.copy(seqOrder = index + 1, unit = newUnit.code)
        } else {
          line.copy(seqOrder = index + 1)
        }
      }
      consumableListsCollection(list.projectId).document(list.id).update(
        mapOf(
          "items" to updated.map { it.toMap() },
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      if (targetInvId.isNotBlank()) {
        val projInvRef = projectInventoryCollection(list.projectId).document(targetInvId)
        val projSnap = getDocumentCacheFirstOrNull(projInvRef)
        if (projSnap?.exists() == true) {
          runCatching {
            projInvRef.update(
              mapOf(
                "unit" to newUnit.code,
                "updatedByEmail" to actorEmail,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            ).awaitQueued()
          }
        } else {
          val invRef = inventoryItemsCollection().document(targetInvId)
          val snap = getDocumentCacheFirstOrNull(invRef)
          if (snap?.exists() == true) {
            runCatching {
              invRef.update(
                mapOf(
                  "unit" to newUnit.code,
                  "updatedByEmail" to actorEmail,
                  "updatedAt" to FieldValue.serverTimestamp(),
                )
              ).awaitQueued()
            }
          }
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateConsumableLineAssignedStages(
    list: ConsumableList,
    lineItemId: String,
    assignedStages: List<String>,
  ): Result<Unit> {
    val path = "projects/${list.projectId}/consumableLists/${list.id}"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      val cleanStages = normalizeConsumableAssignedStages(assignedStages)
      val updated = list.items.mapIndexed { index, line ->
        if (line.id == lineItemId) {
          line.copy(seqOrder = index + 1, assignedStages = cleanStages)
        } else {
          line.copy(seqOrder = index + 1)
        }
      }
      consumableListsCollection(list.projectId).document(list.id).update(
        mapOf(
          "items" to updated.map { it.toMap() },
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun recordConsumableUsage(
    list: ConsumableList,
    lineItemId: String,
    dateKey: String,
    displayDate: String,
    quantity: Double,
    unit: InventoryUnit,
    processName: String,
    actorName: String,
    currentInventoryQtyHint: Double? = null,
    assignedStages: List<String> = emptyList(),
  ): Result<Unit> {
    val path = "projects/${list.projectId}/consumableLists/${list.id}"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      val cleanQty = roundQty2(quantity)
      require(cleanQty > 0.0) { "Ingresa una cantidad mayor a cero." }
      val cleanDateKey = sanitizeIsoDateKey(dateKey)
      require(cleanDateKey.isNotBlank()) { "Fecha inválida." }
      val targetLine = list.items.firstOrNull { it.id == lineItemId }
      val effectiveStages = normalizeConsumableAssignedStages(
        assignedStages.ifEmpty { targetLine?.assignedStages.orEmpty() }
      )
      val effectiveProcessName = processName.trim()
        .ifBlank { effectiveStages.joinToString(" · ") }
        .take(80)
      val entry = ConsumableUsageEntry(
        id = UUID.randomUUID().toString().replace("-", "").take(16),
        dateKey = cleanDateKey,
        displayDate = displayDate.trim().ifBlank { cleanDateKey }.take(24),
        quantity = cleanQty,
        unit = unit.code,
        processName = effectiveProcessName,
        assignedStages = effectiveStages,
        recordedByEmail = actorEmail,
        recordedByName = actorName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100),
        createdAtMillis = System.currentTimeMillis(),
      )
      var targetInvId = ""
      val updatedItems = list.items.mapIndexed { index, line ->
        if (line.id == lineItemId) {
          targetInvId = line.inventoryItemId
          line.copy(
            seqOrder = index + 1,
            unit = unit.code,
            logs = (line.logs + entry).take(250),
          )
        } else {
          line.copy(seqOrder = index + 1)
        }
      }
      consumableListsCollection(list.projectId).document(list.id).update(
        mapOf(
          "items" to updatedItems.map { it.toMap() },
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()

      if (!list.draft && targetInvId.isNotBlank()) {
        val projInvRef = projectInventoryCollection(list.projectId).document(targetInvId)
        val projSnap = getDocumentCacheFirstOrNull(projInvRef)
        if (projSnap?.exists() == true) {
          val baseStock = (projSnap.getDouble("quantity") ?: currentInventoryQtyHint ?: 0.0).coerceAtLeast(0.0)
          val nextStock = roundQty2((baseStock - cleanQty).coerceAtLeast(0.0))
          runCatching {
            projInvRef.update(
              mapOf(
                "quantity" to nextStock,
                "unit" to unit.code,
                "updatedByEmail" to actorEmail,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            ).awaitQueued()
          }
        } else {
          val invRef = inventoryItemsCollection().document(targetInvId)
          val snap = getDocumentCacheFirstOrNull(invRef)
          if (snap?.exists() == true) {
            val baseStock = (snap.getDouble("quantity") ?: currentInventoryQtyHint ?: 0.0).coerceAtLeast(0.0)
            val nextStock = roundQty2((baseStock - cleanQty).coerceAtLeast(0.0))
            runCatching {
              invRef.update(
                mapOf(
                  "quantity" to nextStock,
                  "unit" to unit.code,
                  "updatedByEmail" to actorEmail,
                  "updatedAt" to FieldValue.serverTimestamp(),
                )
              ).awaitQueued()
            }
          }
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteConsumableUsageLog(
    list: ConsumableList,
    lineItemId: String,
    logId: String,
    restoreInventoryStock: Boolean = true,
  ): Result<Unit> {
    val path = "projects/${list.projectId}/consumableLists/${list.id}"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      var targetInvId = ""
      var restoredQty = 0.0
      val updatedItems = list.items.mapIndexed { index, line ->
        if (line.id == lineItemId) {
          targetInvId = line.inventoryItemId
          val removed = line.logs.firstOrNull { it.id == logId }
          if (removed != null) restoredQty = removed.quantity.coerceAtLeast(0.0)
          line.copy(
            seqOrder = index + 1,
            logs = line.logs.filterNot { it.id == logId },
          )
        } else {
          line.copy(seqOrder = index + 1)
        }
      }
      consumableListsCollection(list.projectId).document(list.id).update(
        mapOf(
          "items" to updatedItems.map { it.toMap() },
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()

      if (!list.draft && restoreInventoryStock && restoredQty > 0.0 && targetInvId.isNotBlank()) {
        val projInvRef = projectInventoryCollection(list.projectId).document(targetInvId)
        val projSnap = getDocumentCacheFirstOrNull(projInvRef)
        if (projSnap?.exists() == true) {
          val baseStock = (projSnap.getDouble("quantity") ?: 0.0).coerceAtLeast(0.0)
          val nextStock = roundQty2(baseStock + restoredQty)
          runCatching {
            projInvRef.update(
              mapOf(
                "quantity" to nextStock,
                "updatedByEmail" to actorEmail,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            ).awaitQueued()
          }
        } else {
          val invRef = inventoryItemsCollection().document(targetInvId)
          val snap = getDocumentCacheFirstOrNull(invRef)
          if (snap?.exists() == true) {
            val baseStock = (snap.getDouble("quantity") ?: 0.0).coerceAtLeast(0.0)
            val nextStock = roundQty2(baseStock + restoredQty)
            runCatching {
              invRef.update(
                mapOf(
                  "quantity" to nextStock,
                  "updatedByEmail" to actorEmail,
                  "updatedAt" to FieldValue.serverTimestamp(),
                )
              ).awaitQueued()
            }
          }
        }
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun promoteConsumableListToOriginal(
    list: ConsumableList,
    resolvedLinksByLineId: Map<String, String>,
    inventoryById: Map<String, InventoryItem>,
  ): Result<ConsumablePromotionResult> {
    val path = "projects/${list.projectId}/consumableLists/${list.id}"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      require(list.draft) { "Esta lista ya está en modo Original." }

      var linkedCount = 0
      var unlinkedCount = 0
      val qtyByInvId = linkedMapOf<String, Pair<Double, String>>()

      val updatedItems = list.items.mapIndexed { index, line ->
        val chosenInvId = resolvedLinksByLineId[line.id]?.trim().takeUnless { it.isNullOrBlank() }
          ?: line.inventoryItemId.trim()
        val matchedInv = chosenInvId.takeIf { it.isNotBlank() }?.let { inventoryById[it] }
        val finalInvId = if (matchedInv != null) matchedInv.id else chosenInvId
        if (finalInvId.isNotBlank()) {
          linkedCount++
          val consumed = roundQty2(line.totalConsumed)
          if (consumed > 0.0) {
            val prev = qtyByInvId[finalInvId]
            val unitCode = matchedInv?.resolvedUnit?.code ?: line.resolvedUnit.code
            qtyByInvId[finalInvId] = roundQty2((prev?.first ?: 0.0) + consumed) to unitCode
          }
        } else {
          unlinkedCount++
        }
        val compactPhoto = line.photoUrl.ifBlank {
          matchedInv?.photoUrl?.trim()?.let { raw ->
            when {
              raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> raw.take(500)
              raw.length <= 15_000 -> raw
              else -> ""
            }
          }.orEmpty()
        }
        line.copy(
          seqOrder = index + 1,
          inventoryItemId = finalInvId,
          code = line.code.ifBlank { matchedInv?.code.orEmpty() },
          brand = line.brand.ifBlank { matchedInv?.brand.orEmpty() },
          photoUrl = compactPhoto,
        )
      }

      consumableListsCollection(list.projectId).document(list.id).update(
        mapOf(
          "draft" to false,
          "items" to updatedItems.map { it.toMap() },
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()

      var deductedLinesCount = 0
      var totalDeducted = 0.0
      qtyByInvId.forEach { (invId, qtyUnitPair) ->
        val (deductQty, unitCode) = qtyUnitPair
        if (deductQty <= 0.0) return@forEach
        val projInvRef = projectInventoryCollection(list.projectId).document(invId)
        val projSnap = getDocumentCacheFirstOrNull(projInvRef)
        if (projSnap?.exists() == true) {
          val baseStock = (projSnap.getDouble("quantity") ?: 0.0).coerceAtLeast(0.0)
          val nextStock = roundQty2((baseStock - deductQty).coerceAtLeast(0.0))
          runCatching {
            projInvRef.update(
              mapOf(
                "quantity" to nextStock,
                "unit" to unitCode,
                "updatedByEmail" to actorEmail,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            ).awaitQueued()
          }.onSuccess {
            deductedLinesCount++
            totalDeducted = roundQty2(totalDeducted + deductQty)
          }
        } else {
          val invRef = inventoryItemsCollection().document(invId)
          val snap = getDocumentCacheFirstOrNull(invRef)
          if (snap?.exists() == true) {
            val baseStock = (snap.getDouble("quantity") ?: 0.0).coerceAtLeast(0.0)
            val nextStock = roundQty2((baseStock - deductQty).coerceAtLeast(0.0))
            runCatching {
              invRef.update(
                mapOf(
                  "quantity" to nextStock,
                  "unit" to unitCode,
                  "updatedByEmail" to actorEmail,
                  "updatedAt" to FieldValue.serverTimestamp(),
                )
              ).awaitQueued()
            }.onSuccess {
              deductedLinesCount++
              totalDeducted = roundQty2(totalDeducted + deductQty)
            }
          }
        }
      }

      Result.success(
        ConsumablePromotionResult(
          listName = list.name,
          linkedLinesCount = linkedCount,
          deductedLinesCount = deductedLinesCount,
          unlinkedLinesCount = unlinkedCount,
          totalUnitsDeducted = totalDeducted,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun bulkAddConsumableLines(
    list: ConsumableList,
    templateItems: List<ConsumableTemplateItem>,
    catalogItems: List<InventoryItem> = emptyList(),
    assignedStages: List<String> = emptyList(),
  ): Result<Int> {
    val path = "projects/${list.projectId}/consumableLists/${list.id}"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      val cleanStages = normalizeConsumableAssignedStages(assignedStages)
      val existingNames = list.items.map { it.name.trim().lowercase(Locale.ROOT) }.toMutableSet()
      val catalogByName = catalogItems
        .filter { it.id.isNotBlank() && it.name.isNotBlank() }
        .associateBy { it.name.trim().lowercase(Locale.ROOT) }
      val remainingSlots = (120 - list.items.size).coerceAtLeast(0)
      if (remainingSlots == 0) return Result.success(0)

      val additions = mutableListOf<ConsumableListLineItem>()
      for (t in templateItems) {
        if (additions.size >= remainingSlots) break
        val cleanName = t.name.trim().take(80)
        if (cleanName.isBlank()) continue
        val key = cleanName.lowercase(Locale.ROOT)
        if (!existingNames.add(key)) continue
        val matched = catalogByName[key]
        val compactPhoto = matched?.photoUrl?.trim()?.let { raw ->
          when {
            raw.startsWith("http://", ignoreCase = true) || raw.startsWith("https://", ignoreCase = true) -> raw.take(500)
            raw.length <= 15_000 -> raw
            else -> ""
          }
        }.orEmpty()
        additions.add(
          ConsumableListLineItem(
            id = UUID.randomUUID().toString().replace("-", "").take(16),
            seqOrder = list.items.size + additions.size + 1,
            inventoryItemId = matched?.id.orEmpty(),
            name = cleanName,
            code = t.code.ifBlank { matched?.code.orEmpty() }.trim().take(40),
            brand = t.brand.ifBlank { matched?.brand.orEmpty() }.trim().take(60),
            photoUrl = compactPhoto,
            unit = t.resolvedUnit.code,
            assignedStages = cleanStages,
            logs = emptyList(),
          )
        )
      }
      if (additions.isEmpty()) return Result.success(0)
      val merged = (list.items + additions).take(120).mapIndexed { index, line ->
        line.copy(seqOrder = index + 1)
      }
      consumableListsCollection(list.projectId).document(list.id).update(
        mapOf(
          "items" to merged.map { it.toMap() },
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(additions.size)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun recordConsumableUsageBatch(
    list: ConsumableList,
    dateKey: String,
    displayDate: String,
    defaultProcessName: String,
    draftInputs: List<ConsumableDailyDraftInput>,
    actorName: String,
  ): Result<Int> {
    val path = "projects/${list.projectId}/consumableLists/${list.id}"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      val cleanDateKey = sanitizeIsoDateKey(dateKey)
      require(cleanDateKey.isNotBlank()) { "Fecha inválida." }
      val validByLineId = draftInputs
        .mapNotNull { input ->
          val q = roundQty2(input.quantity)
          if (q > 0.0 && input.lineItemId.isNotBlank()) input.copy(quantity = q) else null
        }
        .associateBy { it.lineItemId }
      require(validByLineId.isNotEmpty()) { "Ingresa al menos una cantidad mayor a cero." }

      val nowMillis = System.currentTimeMillis()
      val cleanActorName = actorName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100)
      val cleanDisplayDate = displayDate.trim().ifBlank { cleanDateKey }.take(24)
      val qtyByInvId = linkedMapOf<String, Pair<Double, String>>()
      var recordedCount = 0

      val updatedItems = list.items.mapIndexed { index, line ->
        val draft = validByLineId[line.id]
        if (draft == null) {
          line.copy(seqOrder = index + 1)
        } else {
          recordedCount++
          val effectiveStages = normalizeConsumableAssignedStages(
            draft.assignedStages.ifEmpty { line.assignedStages }
          )
          val effectiveProcess = draft.processName.trim()
            .ifBlank { defaultProcessName.trim() }
            .ifBlank { effectiveStages.joinToString(" · ") }
            .take(80)
          val entry = ConsumableUsageEntry(
            id = UUID.randomUUID().toString().replace("-", "").take(16),
            dateKey = cleanDateKey,
            displayDate = cleanDisplayDate,
            quantity = draft.quantity,
            unit = line.resolvedUnit.code,
            processName = effectiveProcess,
            assignedStages = effectiveStages,
            note = draft.note.trim().take(160),
            recordedByEmail = actorEmail,
            recordedByName = cleanActorName,
            createdAtMillis = nowMillis,
          )
          val invId = line.inventoryItemId.trim()
          if (!list.draft && invId.isNotBlank()) {
            val prev = qtyByInvId[invId]
            qtyByInvId[invId] = roundQty2((prev?.first ?: 0.0) + draft.quantity) to line.resolvedUnit.code
          }
          line.copy(
            seqOrder = index + 1,
            logs = (line.logs + entry).takeLast(250),
          )
        }
      }
      require(recordedCount > 0) { "No se encontraron líneas válidas para registrar." }

      consumableListsCollection(list.projectId).document(list.id).update(
        mapOf(
          "items" to updatedItems.map { it.toMap() },
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()

      if (!list.draft && qtyByInvId.isNotEmpty()) {
        qtyByInvId.forEach { (invId, qtyUnitPair) ->
          val (deductQty, unitCode) = qtyUnitPair
          if (deductQty <= 0.0) return@forEach
          val projInvRef = projectInventoryCollection(list.projectId).document(invId)
          val projSnap = getDocumentCacheFirstOrNull(projInvRef)
          if (projSnap?.exists() == true) {
            val baseStock = (projSnap.getDouble("quantity") ?: 0.0).coerceAtLeast(0.0)
            val nextStock = roundQty2((baseStock - deductQty).coerceAtLeast(0.0))
            runCatching {
              projInvRef.update(
                mapOf(
                  "quantity" to nextStock,
                  "unit" to unitCode,
                  "updatedByEmail" to actorEmail,
                  "updatedAt" to FieldValue.serverTimestamp(),
                )
              ).awaitQueued()
            }
          } else {
            val invRef = inventoryItemsCollection().document(invId)
            val snap = getDocumentCacheFirstOrNull(invRef)
            if (snap?.exists() == true) {
              val baseStock = (snap.getDouble("quantity") ?: 0.0).coerceAtLeast(0.0)
              val nextStock = roundQty2((baseStock - deductQty).coerceAtLeast(0.0))
              runCatching {
                invRef.update(
                  mapOf(
                    "quantity" to nextStock,
                    "unit" to unitCode,
                    "updatedByEmail" to actorEmail,
                    "updatedAt" to FieldValue.serverTimestamp(),
                  )
                ).awaitQueued()
              }
            }
          }
        }
      }
      Result.success(recordedCount)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun quickAddConsumableLineAndMaybeRecord(
    list: ConsumableList,
    name: String,
    unit: InventoryUnit,
    initialQuantity: Double? = null,
    dateKey: String = "",
    displayDate: String = "",
    processName: String = "",
    note: String = "",
    actorName: String = "",
    assignedStages: List<String> = emptyList(),
  ): Result<Unit> {
    val path = "projects/${list.projectId}/consumableLists/${list.id}"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail()
      val cleanName = name.trim().take(80)
      require(cleanName.isNotEmpty()) { "Ingresa el nombre del material." }
      val cleanStages = normalizeConsumableAssignedStages(assignedStages)
      val effectiveProcess = processName.trim().ifBlank { cleanStages.joinToString(" · ") }.take(80)
      val cleanQty = initialQuantity?.let { roundQty2(it) } ?: 0.0
      val logs = if (cleanQty > 0.0) {
        val cleanDate = sanitizeIsoDateKey(dateKey).ifBlank { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }
        listOf(
          ConsumableUsageEntry(
            id = UUID.randomUUID().toString().replace("-", "").take(16),
            dateKey = cleanDate,
            displayDate = displayDate.trim().ifBlank { cleanDate }.take(24),
            quantity = cleanQty,
            unit = unit.code,
            processName = effectiveProcess,
            assignedStages = cleanStages,
            note = note.trim().take(160),
            recordedByEmail = actorEmail,
            recordedByName = actorName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100),
            createdAtMillis = System.currentTimeMillis(),
          )
        )
      } else {
        emptyList()
      }
      val newLine = ConsumableListLineItem(
        id = UUID.randomUUID().toString().replace("-", "").take(16),
        seqOrder = list.items.size + 1,
        inventoryItemId = "",
        name = cleanName,
        code = "",
        brand = "",
        photoUrl = "",
        unit = unit.code,
        assignedStages = cleanStages,
        logs = logs,
      )
      val merged = (list.items + newLine).take(120).mapIndexed { index, line ->
        line.copy(seqOrder = index + 1)
      }
      consumableListsCollection(list.projectId).document(list.id).update(
        mapOf(
          "items" to merged.map { it.toMap() },
          "updatedByEmail" to actorEmail,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  fun observeConsumableTemplates(): Flow<List<ConsumableTemplate>> = flow {
    val uid = auth.currentUser?.uid ?: run {
      emit(emptyList())
      return@flow
    }
    val path = "consumableTemplates"
    emitAll(
      consumableTemplatesCollection()
        .snapshots(MetadataChanges.INCLUDE)
        .map { snap ->
          snap.documents.mapNotNull { doc ->
            doc.toObject(ConsumableTemplate::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(id = doc.id, isBuiltIn = false)
          }.sortedBy { it.name.lowercase(Locale.ROOT) }
        }
        .catch { err ->
          logFlowError(err, OperationType.LIST, path, uid)
          emit(emptyList())
        }
    )
  }

  suspend fun saveConsumableTemplate(
    templateId: String = "",
    name: String,
    description: String = "",
    categoryLabel: String = "",
    items: List<ConsumableTemplateItem>,
  ): Result<String> {
    val path = "consumableTemplates"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val cleanName = name.trim().take(100)
      require(cleanName.isNotEmpty()) { "Ingresa un nombre para la plantilla." }
      val cleanItems = items
        .filter { it.name.isNotBlank() }
        .distinctBy { it.name.trim().lowercase(Locale.ROOT) }
        .take(80)
      require(cleanItems.isNotEmpty()) { "La plantilla debe incluir al menos un material." }

      val cleanId = templateId.trim().takeIf { it.isNotBlank() && !it.startsWith("builtin_") }
      if (cleanId != null) {
        val ref = consumableTemplatesCollection().document(cleanId)
        val snap = getDocumentCacheFirstOrNull(ref)
        if (snap?.exists() == true) {
          ref.update(
            mapOf(
              "name" to cleanName,
              "description" to description.trim().take(200),
              "categoryLabel" to categoryLabel.trim().take(60),
              "items" to cleanItems.map { it.toMap() },
              "updatedByEmail" to actorEmail.take(120),
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          ).awaitQueued()
          return Result.success(cleanId)
        }
      }
      val newId = "tpl_${UUID.randomUUID().toString().replace("-", "").take(16)}"
      consumableTemplatesCollection().document(newId).set(
        mapOf(
          "ownerId" to uid,
          "name" to cleanName,
          "description" to description.trim().take(200),
          "categoryLabel" to categoryLabel.trim().take(60),
          "items" to cleanItems.map { it.toMap() },
          "createdByEmail" to actorEmail.take(120),
          "updatedByEmail" to actorEmail.take(120),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(newId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteConsumableTemplate(templateId: String): Result<Unit> {
    val cleanId = templateId.trim()
    val path = "consumableTemplates/$cleanId"
    return try {
      requireUserId()
      require(cleanId.isNotBlank() && !cleanId.startsWith("builtin_")) { "Plantilla inválida." }
      consumableTemplatesCollection().document(cleanId).delete().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  fun observeInventoryBackups(): Flow<List<InventoryBackupRecord>> = flow {
    val uid = auth.currentUser?.uid ?: run {
      emit(emptyList())
      return@flow
    }
    val path = "inventoryBackups"
    emitAll(
      inventoryBackupsCollection()
        .snapshots(MetadataChanges.INCLUDE)
        .map { snapshot ->
          snapshot.documents.mapNotNull { doc ->
            doc.toObject(InventoryBackupRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(id = doc.id)
          }.sortedByDescending { it.createdAtMillis }.take(15)
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, uid)
          emit(emptyList())
        }
    )
  }

  suspend fun assignInventoryItemsGroup(
    itemIds: List<String>,
    groupName: String,
  ): Result<Int> {
    val path = "inventoryItems"
    return try {
      requireUserId()
      val actorEmail = requireUserEmail().take(120)
      val cleanGroup = groupName.trim().take(80)
      val uniqueIds = itemIds.map { it.trim() }.filter { it.isNotBlank() }.distinct()
      require(uniqueIds.isNotEmpty()) { "Selecciona al menos un ítem para agrupar." }

      var updated = 0
      for (chunk in uniqueIds.chunked(350)) {
        val batch = db.batch()
        for (id in chunk) {
          batch.update(
            inventoryItemsCollection().document(id),
            mapOf(
              "groupName" to cleanGroup,
              "updatedByEmail" to actorEmail,
              "updatedAt" to FieldValue.serverTimestamp(),
            )
          )
        }
        batch.commit().awaitQueued()
        updated += chunk.size
      }
      Result.success(updated)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  private fun serializeBackupItem(item: InventoryItem): Map<String, Any> = mapOf(
    "id" to item.id.trim().take(128),
    "name" to item.name.trim().take(80),
    "code" to item.code.trim().take(40),
    "category" to item.resolvedCategory.name,
    "quantity" to roundQty2(item.quantity),
    "unit" to InventoryUnit.fromRaw(item.unit).code,
    "brand" to item.brand.trim().take(60),
    "area" to InventoryArea.fromRaw(item.area).rawValue,
    "location" to item.location.trim().take(60),
    "groupName" to item.groupName.trim().take(80),
    "condition" to resolveConditionForCategory(item.condition, item.resolvedCategory),
    "controlType" to item.resolvedControlType.rawValue,
    "controlReason" to item.resolvedControlReason.rawValue,
    "minStock" to roundQty2(item.minStock),
    "manufacturingDate" to sanitizeIsoDateKey(item.manufacturingDate),
    "expiryDate" to sanitizeIsoDateKey(item.expiryDate),
    "expiryAlertDays" to normalizeExpiryAlertDays(item.expiryAlertDays),
    "photoUrl" to item.photoUrl.trim().take(450_000),
    "notes" to item.notes.trim().take(200),
  )

  private fun estimateBackupItemWeight(item: InventoryItem): Int =
    600 + item.photoUrl.length + item.name.length + item.notes.length

  private fun buildBackupItemChunks(items: List<InventoryItem>): List<List<Map<String, Any>>> {
    if (items.isEmpty()) return listOf(emptyList())
    val chunks = mutableListOf<List<Map<String, Any>>>()
    var current = mutableListOf<Map<String, Any>>()
    var currentWeight = 0
    for (item in items) {
      val w = estimateBackupItemWeight(item)
      if (current.isNotEmpty() && (current.size >= 35 || currentWeight + w > 420_000)) {
        chunks.add(current)
        current = mutableListOf()
        currentWeight = 0
      }
      current.add(serializeBackupItem(item))
      currentWeight += w
    }
    if (current.isNotEmpty()) chunks.add(current)
    return chunks
  }

  private suspend fun createPreImportInventoryBackupInternal(
    sourceFileName: String,
    replaceExisting: Boolean,
    actorName: String,
    uid: String,
    actorEmail: String,
  ): Pair<String, List<InventoryItem>> {
    val itemsSnap = inventoryItemsCollection().get().await()
    val currentItems = itemsSnap.documents.mapNotNull { doc ->
      doc.toObject(InventoryItem::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
        ?.copy(id = doc.id)
    }
    val brandsSnap = inventoryBrandsCollection().get().await()
    val currentBrands = brandsSnap.documents.mapNotNull { doc ->
      val name = doc.getString("name")?.trim().orEmpty()
      if (name.isBlank()) null
      else mapOf("name" to name.take(60), "nameLower" to name.lowercase(Locale.ROOT).take(60))
    }

    val backupId = "bkp_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(8)}"
    val itemChunks = buildBackupItemChunks(currentItems)
    val backupRef = inventoryBackupsCollection().document(backupId)
    val cleanActorName = actorName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100)

    // Write backup header first so chunk rules' existsAfter check succeeds seamlessly
    backupRef.set(
      mapOf(
        "ownerId" to uid,
        "sourceFileName" to sourceFileName.trim().ifBlank { "Inventario.xlsx" }.take(160),
        "itemCount" to currentItems.size,
        "brandCount" to currentBrands.size,
        "chunkCount" to itemChunks.size,
        "replaceExisting" to replaceExisting,
        "restoredAtMillis" to 0L,
        "createdByEmail" to actorEmail.take(120),
        "createdByName" to cleanActorName,
        "createdAtMillis" to System.currentTimeMillis(),
        "createdAt" to FieldValue.serverTimestamp(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
    ).awaitQueued()

    itemChunks.forEachIndexed { idx, chunkItems ->
      backupRef.collection("chunks").document("chunk_$idx").set(
        mapOf(
          "ownerId" to uid,
          "backupId" to backupId,
          "chunkIndex" to idx,
          "items" to chunkItems,
          "brands" to if (idx == 0) currentBrands.take(500) else emptyList<Map<String, Any>>(),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
    }

    return backupId to currentItems
  }

  suspend fun importExcelInventoryWithBackup(
    parseResult: InventoryExcelParseResult,
    replaceExisting: Boolean,
    actorName: String = "",
  ): Result<InventoryExcelImportReport> {
    val path = "inventoryItems"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail().take(120)
      val cleanActorName = actorName.trim().ifBlank { actorEmail.substringBefore("@") }.take(100)

      // 1. Mandatory verified cloud backup BEFORE modifying inventory
      val (backupId, preImportItems) = try {
        createPreImportInventoryBackupInternal(
          sourceFileName = parseResult.fileName,
          replaceExisting = replaceExisting,
          actorName = cleanActorName,
          uid = uid,
          actorEmail = actorEmail,
        )
      } catch (e: Exception) {
        return Result.success(
          InventoryExcelImportReport(
            sourceFileName = parseResult.fileName,
            totalDetectedRows = parseResult.parsedRows.size + parseResult.issues.count { it.severity == "ERROR" },
            fatalError = "No se pudo guardar el Backup previo, por lo que no se cargó ningún dato: ${e.localizedMessage ?: "Error desconocido"}",
          )
        )
      }

      // 2. Optionally clear existing inventory items (restorable via backup!)
      var replacedCount = 0
      if (replaceExisting && preImportItems.isNotEmpty()) {
        for (delChunk in preImportItems.chunked(350)) {
          val delBatch = db.batch()
          for (oldItem in delChunk) {
            if (oldItem.id.isNotBlank()) {
              delBatch.delete(inventoryItemsCollection().document(oldItem.id))
            }
          }
          delBatch.commit().awaitQueued()
          replacedCount += delChunk.size
        }
      }

      // 3. Register all unique brands from Excel
      var brandsRegistered = 0
      for (brand in parseResult.uniqueBrands) {
        runCatching {
          saveInventoryBrandInternal(brand, uid, actorEmail)
          brandsRegistered++
        }
      }

      // 4. Write parsed inventory items + INGRESO movements in batches (fallback per-row on batch error)
      val failedRows = parseResult.issues.filter { it.severity == "ERROR" }.toMutableList()
      val warnings = parseResult.issues.filter { it.severity == "WARN" }.toMutableList()
      var importedCount = 0
      var movementsCreated = 0
      val nowMillis = System.currentTimeMillis()

      fun buildItemAndMovementPair(rowItem: InventoryItem): Pair<Map<String, Any>, Map<String, Any>?> {
        val itemId = "imp_${UUID.randomUUID().toString().replace("-", "").take(18)}"
        val catEnum = rowItem.resolvedCategory
        val cleanName = rowItem.name.trim().take(80)
        val cleanCode = rowItem.code.trim().take(40)
        val cleanUnit = InventoryUnit.fromRaw(rowItem.unit).code
        val cleanBrand = rowItem.brand.trim().take(60)
        val cleanArea = InventoryArea.fromRaw(rowItem.area).rawValue
        val cleanLocation = rowItem.location.trim().take(60)
        val cleanGroup = rowItem.groupName.trim().take(80)
        val cleanCond = resolveConditionForCategory(rowItem.condition, catEnum)
        val cleanQty = roundQty2(rowItem.quantity)
        val cleanMinStock = roundQty2(rowItem.minStock)
        val cleanNotes = rowItem.notes.trim().take(200)

        val itemMap = mapOf(
          "ownerId" to uid,
          "name" to cleanName,
          "code" to cleanCode,
          "category" to catEnum.name,
          "quantity" to cleanQty,
          "unit" to cleanUnit,
          "brand" to cleanBrand,
          "area" to cleanArea,
          "location" to cleanLocation,
          "groupName" to cleanGroup,
          "condition" to cleanCond,
          "controlType" to rowItem.resolvedControlType.rawValue,
          "controlReason" to rowItem.resolvedControlReason.rawValue,
          "minStock" to cleanMinStock,
          "manufacturingDate" to sanitizeIsoDateKey(rowItem.manufacturingDate),
          "expiryDate" to sanitizeIsoDateKey(rowItem.expiryDate),
          "expiryAlertDays" to normalizeExpiryAlertDays(rowItem.expiryAlertDays),
          "photoUrl" to "",
          "notes" to cleanNotes,
          "createdByEmail" to actorEmail,
          "updatedByEmail" to actorEmail,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        val movMap = if (cleanQty > 0.0) {
          mapOf(
            "ownerId" to uid,
            "movementType" to InventoryMovementType.INGRESO.rawValue,
            "inventoryItemId" to itemId,
            "itemName" to cleanName,
            "itemCode" to cleanCode,
            "itemCategory" to catEnum.name,
            "unit" to cleanUnit,
            "brand" to cleanBrand,
            "quantity" to cleanQty,
            "destinationType" to InventoryDestinationType.BODEGA.rawValue,
            "projectId" to "",
            "projectName" to "",
            "projectCode" to "",
            "destinationDetail" to cleanLocation.ifBlank { cleanArea },
            "returnToTarget" to "",
            "previousCondition" to "",
            "newCondition" to cleanCond,
            "relatedRequestId" to "",
            "notes" to ("Carga Excel: ${parseResult.fileName}".take(240)),
            "performedByEmail" to actorEmail,
            "performedByName" to cleanActorName,
            "createdAtMillis" to nowMillis,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        } else null
        return (itemMap + ("__id" to itemId)) to movMap
      }

      for (chunk in parseResult.parsedRows.chunked(120)) {
        val batch = db.batch()
        val staged = chunk.map { parsed -> parsed to buildItemAndMovementPair(parsed.item) }
        for ((_, pair) in staged) {
          val (itemWithId, movMap) = pair
          val itemId = itemWithId["__id"] as String
          val itemPayload = itemWithId.filterKeys { it != "__id" }
          batch.set(inventoryItemsCollection().document(itemId), itemPayload)
          if (movMap != null) {
            val movId = "mov_${UUID.randomUUID().toString().replace("-", "").take(16)}"
            batch.set(inventoryMovementsCollection().document(movId), movMap)
          }
        }
        val batchAttempt = runCatching { batch.commit().awaitQueued() }
        if (batchAttempt.isSuccess) {
          importedCount += staged.size
          movementsCreated += staged.count { it.second.second != null }
        } else {
          // Retry row-by-row so exact failing rows get reported accurately
          for ((parsed, pair) in staged) {
            val (itemWithId, movMap) = pair
            val itemId = itemWithId["__id"] as String
            val itemPayload = itemWithId.filterKeys { it != "__id" }
            val singleAttempt = runCatching {
              val singleBatch = db.batch()
              singleBatch.set(inventoryItemsCollection().document(itemId), itemPayload)
              if (movMap != null) {
                val movId = "mov_${UUID.randomUUID().toString().replace("-", "").take(16)}"
                singleBatch.set(inventoryMovementsCollection().document(movId), movMap)
              }
              singleBatch.commit().awaitQueued()
            }
            if (singleAttempt.isSuccess) {
              importedCount++
              if (movMap != null) movementsCreated++
            } else {
              failedRows.add(
                InventoryExcelRowIssue(
                  rowNumber = parsed.rowNumber,
                  severity = "ERROR",
                  itemName = parsed.item.name,
                  message = singleAttempt.exceptionOrNull()?.localizedMessage ?: "Error al guardar en Firestore",
                )
              )
            }
          }
        }
      }

      Result.success(
        InventoryExcelImportReport(
          backupId = backupId,
          sourceFileName = parseResult.fileName,
          totalDetectedRows = parseResult.parsedRows.size + parseResult.issues.count { it.severity == "ERROR" },
          importedCount = importedCount,
          movementsCreated = movementsCreated,
          brandsRegistered = brandsRegistered,
          replacedPreviousCount = replacedCount,
          failedRows = failedRows,
          warnings = warnings,
          fatalError = null,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun restoreInventoryBackup(backupId: String): Result<Int> {
    val cleanBackupId = backupId.trim()
    val path = "inventoryBackups/$cleanBackupId"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail().take(120)
      require(cleanBackupId.isNotBlank()) { "Respaldo inválido." }

      val backupRef = inventoryBackupsCollection().document(cleanBackupId)
      val chunksSnap = backupRef.collection("chunks").get().await()
      val orderedChunks = chunksSnap.documents.sortedBy { it.getLong("chunkIndex") ?: 0L }
      require(orderedChunks.isNotEmpty()) { "El respaldo seleccionado no contiene datos de ítems." }

      val restoredItems = mutableListOf<Map<String, Any?>>()
      val restoredBrands = mutableListOf<String>()
      for (chunkDoc in orderedChunks) {
        @Suppress("UNCHECKED_CAST")
        val itemsList = chunkDoc.get("items") as? List<Map<String, Any?>> ?: emptyList()
        restoredItems.addAll(itemsList)
        @Suppress("UNCHECKED_CAST")
        val brandsList = chunkDoc.get("brands") as? List<Map<String, Any?>> ?: emptyList()
        brandsList.forEach { b ->
          val bName = (b["name"] as? String)?.trim().orEmpty()
          if (bName.isNotBlank()) restoredBrands.add(bName)
        }
      }

      val restoredIds = restoredItems.mapNotNull { (it["id"] as? String)?.trim()?.takeIf { id -> id.isNotBlank() } }.toSet()
      val currentSnap = inventoryItemsCollection().get().await()
      val currentById = currentSnap.documents.associateBy { it.id }

      // 1. Delete items added after the backup
      val toDeleteIds = currentById.keys.filter { it !in restoredIds }
      for (delChunk in toDeleteIds.chunked(350)) {
        val batch = db.batch()
        delChunk.forEach { id -> batch.delete(inventoryItemsCollection().document(id)) }
        batch.commit().awaitQueued()
      }

      // 2. Restore all backed-up items (update if doc still exists, create if previously removed)
      for (chunk in restoredItems.chunked(180)) {
        val batch = db.batch()
        for (rawItem in chunk) {
          val rawId = (rawItem["id"] as? String)?.trim().orEmpty()
          val docId = rawId.ifBlank { UUID.randomUUID().toString().replace("-", "").take(20) }
          val catEnum = InventoryCategory.fromRaw((rawItem["category"] as? String).orEmpty())
          val qty = roundQty2((rawItem["quantity"] as? Number)?.toDouble() ?: 0.0)
          val minStock = roundQty2((rawItem["minStock"] as? Number)?.toDouble() ?: 0.0)
          val alertDays = normalizeExpiryAlertDays(((rawItem["expiryAlertDays"] as? Number)?.toInt()) ?: 30)
          val payload = mapOf(
            "name" to ((rawItem["name"] as? String)?.trim().orEmpty().ifBlank { "Ítem" }.take(80)),
            "code" to ((rawItem["code"] as? String)?.trim().orEmpty().take(40)),
            "category" to catEnum.name,
            "quantity" to qty,
            "unit" to InventoryUnit.fromRaw(rawItem["unit"] as? String).code,
            "brand" to ((rawItem["brand"] as? String)?.trim().orEmpty().take(60)),
            "area" to InventoryArea.fromRaw(rawItem["area"] as? String).rawValue,
            "location" to ((rawItem["location"] as? String)?.trim().orEmpty().take(60)),
            "groupName" to ((rawItem["groupName"] as? String)?.trim().orEmpty().take(80)),
            "condition" to resolveConditionForCategory(rawItem["condition"] as? String, catEnum),
            "controlType" to InventoryControlType.fromRaw(rawItem["controlType"] as? String).rawValue,
            "controlReason" to InventoryControlReason.fromRaw(rawItem["controlReason"] as? String).rawValue,
            "minStock" to minStock,
            "manufacturingDate" to sanitizeIsoDateKey((rawItem["manufacturingDate"] as? String).orEmpty()),
            "expiryDate" to sanitizeIsoDateKey((rawItem["expiryDate"] as? String).orEmpty()),
            "expiryAlertDays" to alertDays,
            "photoUrl" to ((rawItem["photoUrl"] as? String)?.trim().orEmpty().take(450_000)),
            "notes" to ((rawItem["notes"] as? String)?.trim().orEmpty().take(200)),
            "updatedByEmail" to actorEmail,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          val docRef = inventoryItemsCollection().document(docId)
          if (docId in currentById) {
            batch.update(docRef, payload)
          } else {
            batch.set(
              docRef,
              payload + mapOf(
                "ownerId" to uid,
                "createdByEmail" to actorEmail,
                "createdAt" to FieldValue.serverTimestamp(),
              )
            )
          }
        }
        batch.commit().awaitQueued()
      }

      // 3. Re-ensure backed-up brands exist
      for (bName in restoredBrands.distinct()) {
        runCatching { saveInventoryBrandInternal(bName, uid, actorEmail) }
      }

      // 4. Stamp restoredAtMillis on the backup metadata
      runCatching {
        backupRef.update(
          mapOf(
            "restoredAtMillis" to System.currentTimeMillis(),
            "restoredByEmail" to actorEmail,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      }

      Result.success(restoredItems.size)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  fun observeProjectCrews(projectId: String, userEmail: String): Flow<List<AttendanceCrew>> = flow {
    val uid = requireUserId()
    val emailLower = userEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: requireUserEmail()
    val path = "projects/$projectId/crews"
    emitAll(
      crewsCollection(projectId)
        .whereArrayContains("memberEmails", emailLower)
        .snapshots()
        .map { snapshot ->
          snapshot
            .toObjects(AttendanceCrew::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            .sortedBy { it.name.lowercase(Locale.ROOT) }
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, uid)
          emit(emptyList())
        }
    )
  }

  fun observeAllProjectsCrews(projects: List<Project>, userEmail: String): Flow<List<AttendanceCrew>> {
    val active = projects.filter { !it.deleted }
    if (active.isEmpty()) return flowOf(emptyList())
    val perProjectFlows = active.map { project ->
      observeProjectCrews(project.id, userEmail)
    }
    return combine(perProjectFlows) { arrays ->
      arrays.flatMap { it }.sortedBy { it.name.lowercase(Locale.ROOT) }
    }
  }

  suspend fun saveAttendanceCrew(
    project: Project,
    name: String,
    members: List<CrewMember>,
    knownWorkerProfiles: List<WorkerProfile> = emptyList(),
  ): Result<Unit> {
    val uid = auth.currentUser?.uid
      ?: return Result.failure(IllegalStateException("Debes iniciar sesión con Google para continuar."))
    val docRef = crewsCollection(project.id).document()
    return try {
      val actorEmail = requireUserEmail()
      val cleanName = name.trim().take(60)
      require(cleanName.isNotEmpty()) { "Ingresa un nombre para el equipo." }
      val enforceFicha = knownWorkerProfiles.isNotEmpty()
      val cleanMembers = members
        .mapNotNull { member ->
          val rawEmail = member.normalizedEmail.ifBlank { member.displayName.trim().lowercase(Locale.ROOT) }.take(120)
          val rawCode = member.userCode.trim().take(30)
          val matchedWp = resolveWorkerProfileForIdentity(knownWorkerProfiles, rawEmail, rawCode)
          if (enforceFicha && (matchedWp == null || !matchedWp.hasValidAttendanceFicha)) {
            return@mapNotNull null
          }
          val cleanEmail = (matchedWp?.normalizedEmail?.ifBlank { rawEmail } ?: rawEmail).take(120)
          val cleanLabel = (matchedWp?.bestDisplayName()
            ?: member.displayName.trim().ifBlank { cleanEmail.substringBefore("@") }).take(100)
          val cleanCode = (matchedWp?.normalizedUserCode?.ifBlank { rawCode } ?: rawCode).take(30)
          CrewMember(email = cleanEmail, displayName = cleanLabel, userCode = cleanCode)
        }
        .filter { it.email.isNotBlank() }
        .distinctBy { it.email }
        .take(30)
      require(cleanMembers.isNotEmpty()) {
        if (enforceFicha) "Solo puedes guardar integrantes que tengan ficha con correo y código."
        else "Selecciona al menos un integrante para guardar el equipo."
      }

      val payload = buildMap<String, Any> {
        put("ownerId", project.ownerId)
        put("projectId", project.id)
        put("name", cleanName)
        put("memberEmails", project.memberEmails)
        put("editorEmails", project.editorEmails)
        if (project.bodegueroEmails.isNotEmpty()) {
          put("bodegueroEmails", project.bodegueroEmails)
        }
        if (project.supervisorEmails.isNotEmpty()) {
          put("supervisorEmails", project.supervisorEmails)
        }
        if (project.adminEmails.isNotEmpty()) {
          put("adminEmails", project.adminEmails)
        }
        put("members", cleanMembers.map { it.toMap() })
        put("createdByEmail", actorEmail)
        put("createdAt", FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }
      docRef.set(payload).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, docRef.path)
      Result.failure(e)
    }
  }

  suspend fun addCrewMembersToProjectRoster(
    project: Project,
    newMembers: List<CrewMember>,
    knownWorkerProfiles: List<WorkerProfile> = emptyList(),
  ): Result<Unit> {
    val path = "projects/${project.id}"
    return try {
      requireUserId()
      val enforceFicha = knownWorkerProfiles.isNotEmpty()
      val merged = LinkedHashMap<String, CrewMember>()
      fun putEligible(m: CrewMember) {
        val rawEmail = m.normalizedEmail.ifBlank { m.displayName.trim().lowercase(Locale.ROOT) }.take(120)
        val rawCode = m.userCode.trim().take(30)
        val matchedWp = resolveWorkerProfileForIdentity(knownWorkerProfiles, rawEmail, rawCode)
        if (enforceFicha && (matchedWp == null || !matchedWp.hasValidAttendanceFicha)) return
        val key = (matchedWp?.normalizedEmail?.ifBlank { rawEmail } ?: rawEmail).take(120)
        val label = (matchedWp?.bestDisplayName() ?: m.displayName.trim().ifBlank { key.substringBefore("@") }).take(100)
        val code = (matchedWp?.normalizedUserCode?.ifBlank { rawCode } ?: rawCode).take(30)
        if (key.isNotBlank() && !merged.containsKey(key)) {
          merged[key] = CrewMember(email = key, displayName = label, userCode = code)
        }
      }
      project.crewRoster.forEach(::putEligible)
      newMembers.forEach(::putEligible)
      val finalList = merged.values.take(60)
      if (finalList == project.crewRoster) return Result.success(Unit)
      projectsCollection().document(project.id).update(
        mapOf(
          "crewRoster" to finalList.map { it.toMap() },
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun updateProjectOvertimePolicy(
    projectId: String,
    policy: OvertimePolicy,
  ): Result<Unit> {
    val path = "projects/$projectId"
    return try {
      requireUserId()
      require(projectId.isNotBlank())
      projectsCollection().document(projectId).update(
        mapOf(
          "overtimePolicy" to policy.toMap(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteAttendanceCrew(projectId: String, crewId: String): Result<Unit> {
    val path = "projects/$projectId/crews/$crewId"
    return try {
      requireUserId()
      crewsCollection(projectId).document(crewId).delete().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun upsertAttendance(
    project: Project,
    dateKey: String,
    displayDate: String,
    monthKey: String,
    entryTime: String?,
    exitTime: String?,
    note: String? = null,
  ): Result<Unit> {
    val emailLower = auth.currentUser?.email?.trim()?.lowercase(Locale.ROOT).orEmpty()
    val userName = auth.currentUser?.displayName?.trim().orEmpty().take(100)
    return upsertAttendanceBatch(
      project = project,
      members = listOf(CrewMember(email = emailLower, displayName = userName)),
      dateKey = dateKey,
      displayDate = displayDate,
      monthKey = monthKey,
      entryTime = entryTime,
      exitTime = exitTime,
      note = note,
    ).map { Unit }
  }

  private fun resolveActorProfileName(
    actorEmail: String,
    project: Project?,
    knownWorkerProfiles: List<WorkerProfile>,
  ): String {
    val fichaName = knownWorkerProfiles
      .firstOrNull { it.normalizedEmail == actorEmail }
      ?.displayName
      ?.trim()
      ?.takeIf { it.isNotBlank() && !it.contains("@") }
    val memberName = project?.memberProfiles
      ?.firstOrNull { it.email.equals(actorEmail, ignoreCase = true) }
      ?.displayName
      ?.trim()
      ?.takeIf { it.isNotBlank() && !it.contains("@") }
    val googleName = auth.currentUser?.displayName
      ?.trim()
      ?.takeIf { it.isNotBlank() && !it.contains("@") }
    return (fichaName ?: memberName ?: googleName ?: actorEmail.substringBefore("@"))
      .trim()
      .take(100)
  }

  private fun isOfflineFirestoreException(err: Throwable): Boolean {
    val firestoreErr = generateSequence(err) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
    if (firestoreErr != null && (
        firestoreErr.code == FirebaseFirestoreException.Code.UNAVAILABLE ||
        firestoreErr.code == FirebaseFirestoreException.Code.DEADLINE_EXCEEDED
      )
    ) {
      return true
    }
    val msg = err.message.orEmpty().lowercase(Locale.ROOT)
    return msg.contains("offline") || msg.contains("unavailable") || msg.contains("failed to get document")
  }

  private suspend fun writeAttendanceEventsBestEffort(
    project: Project,
    records: List<AttendanceRecord>,
    action: String,
    source: String,
    actorEmail: String,
    actorName: String,
    actorUid: String,
    latitude: Double?,
    longitude: Double?,
    note: String?,
  ) {
    if (records.isEmpty()) return
    val isStandalone = isStandaloneAttendanceProjectId(project.id)
    val eventsCol = attendanceEventsCollection(project.id)
    val validLat = latitude?.takeIf { it.isFinite() && it in -90.0..90.0 }
    val validLon = longitude?.takeIf { it.isFinite() && it in -180.0..180.0 }
    val effectiveAdmins = project.adminEmails
      .map { it.trim().lowercase(Locale.ROOT) }
      .filter { it.isNotBlank() }
      .distinct()
      .take(30)
    records.forEach { rec ->
      runCatching {
        val timeHhMm = when (action) {
          "ENTRY" -> rec.entryTime
          "EXIT" -> rec.exitTime
          "LUNCH" -> rec.lunchTime
          "CASA" -> ""
          else -> rec.entryTime.ifBlank { rec.exitTime }
        }
        val eventMembers = if (isStandalone) {
          (listOf(actorEmail, rec.normalizedEmail) + effectiveAdmins)
            .filter { it.isNotBlank() }
            .distinct()
            .take(30)
        } else {
          (project.memberEmails.map { it.trim().lowercase(Locale.ROOT) } + actorEmail + rec.normalizedEmail)
            .filter { it.isNotBlank() }
            .distinct()
            .take(30)
        }
        val payload = buildMap<String, Any> {
          put("ownerId", if (isStandalone) actorUid else project.ownerId.ifBlank { actorUid })
          put("projectId", project.id)
          put("recordId", rec.id.ifBlank { attendanceDocId(rec.normalizedEmail, rec.dateKey) }.take(160))
          put("actorEmail", actorEmail.take(120))
          put("actorName", actorName.take(100))
          put("targetUserEmail", rec.normalizedEmail.ifBlank { actorEmail }.take(120))
          if (rec.userCode.isNotBlank()) {
            put("targetUserCode", rec.userCode.trim().take(30))
          }
          put("targetUserName", rec.userName.take(100))
          put("action", action)
          put("timeHhMm", normalizeTimeHhMm(timeHhMm))
          if (rec.lunchTime.isNotBlank()) {
            put("lunchTime", normalizeTimeHhMm(rec.lunchTime))
          }
          put("dateKey", rec.dateKey)
          put("displayDate", rec.displayDate.ifBlank { rec.dateKey }.take(20))
          put("monthKey", rec.monthKey)
          put("workType", rec.resolvedWorkType.name)
          put("source", source)
          put("holiday", rec.holiday)
          put("manualTime", rec.manualTime)
          if (validLat != null && validLon != null) {
            put("latitude", validLat)
            put("longitude", validLon)
          }
          note?.trim()?.takeIf { it.isNotBlank() }?.let { put("note", it.take(200)) }
          put("memberEmails", eventMembers)
          if (effectiveAdmins.isNotEmpty()) {
            put("adminEmails", effectiveAdmins)
          }
          put("createdAtMillis", System.currentTimeMillis())
        }
        eventsCol.document().set(payload).awaitQueued()
      }
    }
  }

  private sealed class AttendanceMemberMutation {
    data class Create(val payload: Map<String, Any>, val record: AttendanceRecord) : AttendanceMemberMutation()
    data class Update(val updates: Map<String, Any>, val record: AttendanceRecord) : AttendanceMemberMutation()
  }

  suspend fun upsertAttendanceBatch(
    project: Project,
    members: List<CrewMember>,
    dateKey: String,
    displayDate: String,
    monthKey: String,
    entryTime: String?,
    exitTime: String?,
    lunchTime: String? = null,
    workType: AttendanceWorkType = AttendanceWorkType.PROYECTO,
    modality: AttendanceModality? = null,
    latitude: Double? = null,
    longitude: Double? = null,
    holiday: Boolean? = null,
    note: String? = null,
    existingRecordsForDate: List<AttendanceRecord> = emptyList(),
    knownWorkerProfiles: List<WorkerProfile> = emptyList(),
    customActivityId: String = "",
    codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
    manualTime: Boolean = false,
  ): Result<List<AttendanceRecord>> {
    val uid = auth.currentUser?.uid
      ?: return Result.failure(IllegalStateException("Debes iniciar sesión con Google para continuar."))
    val basePath = "projects/${project.id}/attendance"
    return try {
      val actorEmail = requireUserEmail()
      val actorName = resolveActorProfileName(actorEmail, project, knownWorkerProfiles)
      val markedAtMillis = System.currentTimeMillis()
      val validLat = latitude?.takeIf { it.isFinite() && it in -90.0..90.0 }
      val validLon = longitude?.takeIf { it.isFinite() && it in -180.0..180.0 }
      val cleanCustomId = if (workType == AttendanceWorkType.CUSTOM) customActivityId.trim().take(64) else ""
      val customItem = if (cleanCustomId.isNotBlank()) codeCatalog.findCustom(cleanCustomId) else null
      val resolvedCode = when {
        workType == AttendanceWorkType.CUSTOM -> (customItem?.code ?: project.code).trim().take(30)
        workType.fixedCode.isNotBlank() -> codeCatalog.codeFor(workType).take(30)
        else -> project.code.trim().take(30)
      }
      val resolvedPlaceName = when {
        workType == AttendanceWorkType.CUSTOM -> (customItem?.label ?: project.name).trim().ifBlank { "Personalizada" }.take(80)
        workType.isFixedActivity -> codeCatalog.labelFor(workType).take(80)
        else -> project.name.ifBlank { "Proyecto" }.take(80)
      }
      val enforceFicha = knownWorkerProfiles.isNotEmpty()
      val cleanMembers = members
        .mapNotNull { member ->
          val targetEmail = member.normalizedEmail
            .ifBlank { member.displayName.trim().lowercase(Locale.ROOT) }
            .take(120)
          val matchedWp = resolveWorkerProfileForIdentity(knownWorkerProfiles, targetEmail, member.userCode)
          if (enforceFicha && (matchedWp == null || !matchedWp.hasValidAttendanceFicha)) {
            return@mapNotNull null
          }
          CrewMember(
            email = matchedWp?.normalizedEmail?.ifBlank { targetEmail } ?: targetEmail,
            displayName = member.displayName.trim().take(100),
            userCode = matchedWp?.userCode?.trim()?.ifBlank { member.userCode.trim() }?.take(30) ?: member.userCode.trim().take(30),
          )
        }
        .filter { it.email.isNotBlank() }
        .distinctBy { it.email }
        .take(100)
        .let { list ->
          if (list.isNotEmpty()) {
            list
          } else if (members.isNotEmpty() && enforceFicha) {
            throw IllegalStateException("Los integrantes deben tener ficha con correo y código válido.")
          } else {
            val selfWp = resolveWorkerProfileForIdentity(knownWorkerProfiles, actorEmail)
            if (enforceFicha && (selfWp == null || !selfWp.hasValidAttendanceFicha)) {
              throw IllegalStateException("Tu ficha de personal debe tener correo y código asignado.")
            }
            listOf(CrewMember(email = actorEmail, displayName = actorName, userCode = selfWp?.userCode?.trim().orEmpty().take(30)))
          }
        }

      val isStandaloneAtt = isStandaloneAttendanceProjectId(project.id)
      val effectiveAdmins = project.adminEmails
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
        .distinct()
        .take(100)
      val isApproverAdmin = project.isAdmin(actorEmail, uid) &&
        project.adminTierForEmail(actorEmail) != AdminTier.CORPORATE
      val cleanEntry = if (workType == AttendanceWorkType.CASA) "" else normalizeTimeHhMm(entryTime.orEmpty())
      val cleanExit = if (workType == AttendanceWorkType.CASA) "" else normalizeTimeHhMm(exitTime.orEmpty())
      val cleanLunch = if (workType == AttendanceWorkType.CASA) "" else normalizeTimeHhMm(lunchTime.orEmpty())
      val resolvedModality = if (workType == AttendanceWorkType.PROYECTO) {
        modality ?: AttendanceModality.NORMAL
      } else {
        AttendanceModality.NORMAL
      }

      fun buildMutationForMember(
        member: CrewMember,
        docId: String,
        snap: DocumentSnapshot?,
        existingRec: AttendanceRecord?,
        trustSnapExistsOnly: Boolean,
      ): AttendanceMemberMutation {
        val targetEmail = member.email
        val targetCode = member.userCode.trim().take(30)
        val matchedFicha = resolveWorkerProfileForIdentity(knownWorkerProfiles, targetEmail, targetCode)
        val fichaName = matchedFicha
          ?.displayName
          ?.trim()
          ?.takeIf { it.isNotBlank() && !it.contains("@") }
        val profileName = project.memberProfiles
          .firstOrNull { it.email.equals(targetEmail, ignoreCase = true) }
          ?.displayName
          ?.trim()
          ?.takeIf { it.isNotBlank() && !it.contains("@") }
        val resolvedName = (fichaName
          ?: profileName
          ?: member.displayName.takeIf { it.isNotBlank() && !it.contains("@") }
          ?: if (targetEmail == actorEmail) actorName else targetEmail.substringBefore("@"))
          .trim()
          .take(100)
        val resolvedMemberUserCode = targetCode
          .ifBlank { matchedFicha?.userCode?.trim().orEmpty() }
          .take(30)

        val docExists = if (trustSnapExistsOnly) (snap?.exists() == true) else ((snap?.exists() == true) || existingRec != null)
        val existingEntry = (snap?.getString("entryTime")?.trim().orEmpty())
          .ifBlank { if (!trustSnapExistsOnly) existingRec?.entryTime?.trim().orEmpty() else "" }
        val existingLunch = (snap?.getString("lunchTime")?.trim().orEmpty())
          .ifBlank { if (!trustSnapExistsOnly) existingRec?.lunchTime?.trim().orEmpty() else "" }
        val existingExit = (snap?.getString("exitTime")?.trim().orEmpty())
          .ifBlank { if (!trustSnapExistsOnly) existingRec?.exitTime?.trim().orEmpty() else "" }
        val existingManualTime = (snap?.getBoolean("manualTime") == true) || (!trustSnapExistsOnly && existingRec?.manualTime == true)
        val existingTelegramEntryId = snap?.getLong("telegramEntryMessageId") ?: existingRec?.telegramEntryMessageId ?: 0L
        val existingTelegramExitId = snap?.getLong("telegramExitMessageId") ?: existingRec?.telegramExitMessageId ?: 0L
        val existingHoliday = snap?.getBoolean("holiday") ?: (if (!trustSnapExistsOnly) existingRec?.holiday else null) ?: false
        val existingNote = snap?.getString("note") ?: (if (!trustSnapExistsOnly) existingRec?.note else null).orEmpty()
        val existingEntryLat = snap?.getDouble("entryLat") ?: existingRec?.entryLat
        val existingEntryLon = snap?.getDouble("entryLon") ?: existingRec?.entryLon
        val existingExitLat = snap?.getDouble("exitLat") ?: existingRec?.exitLat
        val existingExitLon = snap?.getDouble("exitLon") ?: existingRec?.exitLon

        val effectiveEntry = if (entryTime != null && (!docExists || isApproverAdmin || existingEntry.isBlank())) {
          cleanEntry
        } else {
          existingEntry.ifBlank { cleanEntry }
        }

        val effectiveMembers = if (isStandaloneAtt) {
          (listOf(actorEmail, targetEmail) + effectiveAdmins).filter { it.isNotBlank() }.distinct().take(100)
        } else {
          project.memberEmails.ifEmpty { listOf(targetEmail) }
        }
        val effectiveEditors = if (isStandaloneAtt) {
          (project.editorEmails + targetEmail).filter { it.isNotBlank() }.distinct().take(100)
        } else {
          project.editorEmails.ifEmpty { listOf(targetEmail) }
        }
        val targetUserId = if (targetEmail == actorEmail) {
          uid
        } else {
          snap?.getString("userId")?.takeIf { it.isNotBlank() }
            ?: existingRec?.userId?.takeIf { it.isNotBlank() }
            ?: attendanceMemberKeyId(targetEmail)
        }

        val isOfficialBodOverride = !isStandaloneAtt &&
          workType == AttendanceWorkType.PROYECTO &&
          isOfficialBodegueroMember(project, targetEmail, knownWorkerProfiles)
        val memberWorkType = if (isOfficialBodOverride) AttendanceWorkType.BODEGA else workType
        val memberCustomId = if (isOfficialBodOverride) "" else cleanCustomId
        val memberResolvedCode = if (isOfficialBodOverride) {
          codeCatalog.codeFor(AttendanceWorkType.BODEGA).take(30)
        } else {
          resolvedCode
        }
        val memberPlaceName = if (isOfficialBodOverride) {
          codeCatalog.labelFor(AttendanceWorkType.BODEGA).take(80)
        } else {
          resolvedPlaceName
        }
        val memberModality = if (isOfficialBodOverride) AttendanceModality.NORMAL else resolvedModality

        if (!docExists) {
          val resultingManualTime = if (memberWorkType == AttendanceWorkType.CASA) false else manualTime
          val resultingHoliday = if (memberWorkType == AttendanceWorkType.CASA) false else (holiday ?: false)
          val resultingNote = note?.trim()?.take(150).orEmpty()
          val hasEntryMarker = (entryTime != null && cleanEntry.isNotBlank()) || memberWorkType == AttendanceWorkType.CASA
          val resEntryLat = if (hasEntryMarker && validLat != null && validLon != null) validLat else null
          val resEntryLon = if (hasEntryMarker && validLat != null && validLon != null) validLon else null
          val resExitLat = if (exitTime != null && cleanExit.isNotBlank() && memberWorkType != AttendanceWorkType.CASA && validLat != null && validLon != null) validLat else null
          val resExitLon = if (exitTime != null && cleanExit.isNotBlank() && memberWorkType != AttendanceWorkType.CASA && validLat != null && validLon != null) validLon else null
          val payload = buildMap<String, Any> {
            put("ownerId", if (isStandaloneAtt) uid else project.ownerId.ifBlank { uid })
            put("userId", targetUserId)
            put("userEmail", targetEmail)
            if (resolvedMemberUserCode.isNotBlank()) {
              put("userCode", resolvedMemberUserCode)
            }
            put("userName", resolvedName)
            put("markedByEmail", actorEmail)
            put("markedByName", actorName)
            put("markedAtMillis", markedAtMillis)
            put("projectId", project.id)
            put("projectCode", memberResolvedCode)
            put("projectName", memberPlaceName)
            put("workType", memberWorkType.name)
            if (memberCustomId.isNotBlank()) {
              put("customActivityId", memberCustomId)
            }
            put("modality", memberModality.name)
            put("memberEmails", effectiveMembers)
            put("editorEmails", effectiveEditors)
            if (project.bodegueroEmails.isNotEmpty()) {
              put("bodegueroEmails", project.bodegueroEmails)
            }
            if (project.supervisorEmails.isNotEmpty()) {
              put("supervisorEmails", project.supervisorEmails)
            }
            if (effectiveAdmins.isNotEmpty()) {
              put("adminEmails", effectiveAdmins)
            }
            if (isStandaloneAtt && project.adminTiers.isNotEmpty()) {
              put("adminTiers", project.adminTiers)
            }
            put("dateKey", dateKey)
            put("displayDate", displayDate.take(20))
            put("monthKey", monthKey)
            put("entryTime", cleanEntry)
            put("lunchTime", cleanLunch)
            put("exitTime", cleanExit)
            resEntryLat?.let { put("entryLat", it) }
            resEntryLon?.let { put("entryLon", it) }
            resExitLat?.let { put("exitLat", it) }
            resExitLon?.let { put("exitLon", it) }
            put("holiday", resultingHoliday)
            put("manualTime", resultingManualTime)
            put("note", resultingNote)
            put("createdAt", FieldValue.serverTimestamp())
            put("updatedAt", FieldValue.serverTimestamp())
          }
          val rec = AttendanceRecord(
            id = docId,
            ownerId = project.ownerId.ifBlank { uid },
            userId = targetUserId,
            userEmail = targetEmail,
            userCode = resolvedMemberUserCode,
            userName = resolvedName,
            markedByEmail = actorEmail,
            markedByName = actorName,
            markedAtMillis = markedAtMillis,
            projectId = project.id,
            projectCode = memberResolvedCode,
            projectName = memberPlaceName,
            customActivityId = memberCustomId,
            workType = memberWorkType.name,
            modality = memberModality.name,
            memberEmails = effectiveMembers,
            editorEmails = effectiveEditors,
            bodegueroEmails = project.bodegueroEmails,
            supervisorEmails = project.supervisorEmails,
            adminEmails = effectiveAdmins,
            dateKey = dateKey,
            displayDate = displayDate.take(20),
            monthKey = monthKey,
            entryTime = cleanEntry,
            lunchTime = cleanLunch,
            exitTime = cleanExit,
            entryLat = resEntryLat,
            entryLon = resEntryLon,
            exitLat = resExitLat,
            exitLon = resExitLon,
            holiday = resultingHoliday,
            manualTime = resultingManualTime,
            telegramEntryMessageId = 0L,
            telegramExitMessageId = 0L,
            note = resultingNote,
          )
          return AttendanceMemberMutation.Create(payload, rec)
        } else {
          if (!isApproverAdmin && existingExit.isNotEmpty()) {
            throw IllegalStateException("La jornada de $resolvedName ($displayDate) ya está cerrada; envía una solicitud de edición.")
          }
          val existingName = snap?.getString("userName") ?: existingRec?.userName.orEmpty()
          val isOpenShiftUpdateOnly = !isApproverAdmin && existingExit.isEmpty()
          val nameToStore = (fichaName ?: profileName ?: existingName.takeIf { it.isNotBlank() && !it.contains("@") } ?: resolvedName).trim().take(100)
          val updates = mutableMapOf<String, Any>(
            "userName" to nameToStore,
            "markedByEmail" to actorEmail,
            "markedByName" to actorName,
            "markedAtMillis" to markedAtMillis,
            "projectCode" to memberResolvedCode,
            "projectName" to memberPlaceName,
            "displayDate" to displayDate.take(20),
            "monthKey" to monthKey,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
          if (resolvedMemberUserCode.isNotBlank()) {
            updates["userCode"] = resolvedMemberUserCode
          }
          if (!isOpenShiftUpdateOnly) {
            updates["workType"] = memberWorkType.name
            updates["customActivityId"] = memberCustomId
            updates["dateKey"] = dateKey
          }
          var resEntry = existingEntry
          var resLunch = existingLunch
          var resExit = existingExit
          var resModality = existingRec?.resolvedModality ?: AttendanceModality.NORMAL
          var resHoliday = existingHoliday
          var resManualTime = existingManualTime
          var resEntryLat = existingEntryLat
          var resEntryLon = existingEntryLon
          var resExitLat = existingExitLat
          var resExitLon = existingExitLon
          val resultingWorkTypeName = if (!isOpenShiftUpdateOnly) memberWorkType.name else (snap?.getString("workType") ?: existingRec?.workType ?: memberWorkType.name)
          val resultingCustomId = if (!isOpenShiftUpdateOnly) memberCustomId else (snap?.getString("customActivityId") ?: existingRec?.customActivityId.orEmpty())

          if (memberWorkType == AttendanceWorkType.CASA && !isOpenShiftUpdateOnly) {
            resEntry = ""
            resLunch = ""
            resExit = ""
            resModality = AttendanceModality.NORMAL
            resHoliday = false
            resManualTime = false
            updates["entryTime"] = ""
            updates["lunchTime"] = ""
            updates["exitTime"] = ""
            updates["modality"] = AttendanceModality.NORMAL.name
            updates["holiday"] = false
            updates["manualTime"] = false
            if (validLat != null && validLon != null) {
              resEntryLat = validLat
              resEntryLon = validLon
              updates["entryLat"] = validLat
              updates["entryLon"] = validLon
            }
          } else {
            if (entryTime != null && !isOpenShiftUpdateOnly) {
              resEntry = cleanEntry
              updates["entryTime"] = cleanEntry
              if (validLat != null && validLon != null) {
                resEntryLat = validLat
                resEntryLon = validLon
                updates["entryLat"] = validLat
                updates["entryLon"] = validLon
              }
            }
            if (lunchTime != null) {
              resLunch = cleanLunch
              updates["lunchTime"] = cleanLunch
            }
            if (exitTime != null) {
              resExit = cleanExit
              updates["exitTime"] = cleanExit
              if (validLat != null && validLon != null) {
                resExitLat = validLat
                resExitLon = validLon
                updates["exitLat"] = validLat
                updates["exitLon"] = validLon
              }
            }
            val activeModalityWorkType = if (!isOpenShiftUpdateOnly) {
              memberWorkType.name
            } else {
              snap?.getString("workType") ?: existingRec?.workType ?: memberWorkType.name
            }
            val existingModality = runCatching {
              AttendanceModality.valueOf(
                (snap?.getString("modality") ?: existingRec?.modality ?: AttendanceModality.NORMAL.name)
                  .trim()
                  .uppercase(Locale.ROOT)
              )
            }.getOrDefault(AttendanceModality.NORMAL)
            if (activeModalityWorkType != AttendanceWorkType.PROYECTO.name) {
              resModality = AttendanceModality.NORMAL
              updates["modality"] = AttendanceModality.NORMAL.name
            } else if (modality != null) {
              // Exit-only / lunch-only updates (entryTime == null) must never downgrade an existing STANDBY shift back to NORMAL
              val effectiveMod = if (
                entryTime == null &&
                existingModality == AttendanceModality.STANDBY &&
                modality == AttendanceModality.NORMAL
              ) {
                AttendanceModality.STANDBY
              } else {
                modality
              }
              resModality = effectiveMod
              updates["modality"] = effectiveMod.name
            }
            if (holiday != null) {
              resHoliday = holiday
              updates["holiday"] = holiday
            }
            resManualTime = if (!isOpenShiftUpdateOnly && entryTime != null && isApproverAdmin) {
              manualTime
            } else {
              existingManualTime || manualTime
            }
            if (!isOpenShiftUpdateOnly || manualTime) {
              updates["manualTime"] = resManualTime
            }
          }
          val resNote = if (note != null) note.trim().take(150) else existingNote
          if (note != null) updates["note"] = resNote
          val rec = AttendanceRecord(
            id = docId,
            ownerId = project.ownerId.ifBlank { uid },
            userId = targetUserId,
            userEmail = targetEmail,
            userCode = resolvedMemberUserCode.ifBlank { existingRec?.userCode.orEmpty() },
            userName = nameToStore,
            markedByEmail = actorEmail,
            markedByName = actorName,
            markedAtMillis = markedAtMillis,
            projectId = project.id,
            projectCode = memberResolvedCode,
            projectName = memberPlaceName,
            customActivityId = resultingCustomId,
            workType = resultingWorkTypeName,
            modality = resModality.name,
            memberEmails = effectiveMembers,
            editorEmails = effectiveEditors,
            bodegueroEmails = project.bodegueroEmails,
            supervisorEmails = project.supervisorEmails,
            adminEmails = effectiveAdmins,
            dateKey = if (!isOpenShiftUpdateOnly) dateKey else (snap?.getString("dateKey") ?: existingRec?.dateKey ?: dateKey),
            displayDate = displayDate.take(20),
            monthKey = monthKey,
            entryTime = resEntry,
            lunchTime = resLunch,
            exitTime = resExit,
            entryLat = resEntryLat,
            entryLon = resEntryLon,
            exitLat = resExitLat,
            exitLon = resExitLon,
            holiday = resHoliday,
            manualTime = resManualTime,
            telegramEntryMessageId = existingTelegramEntryId,
            telegramExitMessageId = existingTelegramExitId,
            note = resNote,
          )
          return AttendanceMemberMutation.Update(updates, rec)
        }
      }

      val resultingRecords = ArrayList<AttendanceRecord>(cleanMembers.size)
      val fallbackPendingMembers = ArrayList<CrewMember>()
      var firstMemberError: Exception? = null
      var usedOfflineFallback = !isDeviceOnline()

      for (member in cleanMembers) {
        val targetEmail = member.email
        val targetCode = member.userCode.trim().take(30)
        val matchedFicha = resolveWorkerProfileForIdentity(knownWorkerProfiles, targetEmail, targetCode)
        val resolvedMemberUserCode = targetCode.ifBlank { matchedFicha?.userCode?.trim().orEmpty() }.take(30)
        val uidForMember = if (targetEmail == actorEmail) uid else ""
        val existingRec = existingRecordsForDate
          .filter { rec ->
            rec.projectId == project.id &&
              rec.dateKey == dateKey &&
              rec.belongsToUser(uidForMember, targetEmail, resolvedMemberUserCode, knownWorkerProfiles)
          }
          .sortedByDescending { it.entryTime.isNotBlank() && it.exitTime.isBlank() }
          .firstOrNull()
        val docId = existingRec?.id?.takeIf { it.isNotBlank() } ?: attendanceDocId(targetEmail, dateKey)
        val docRef = attendanceCollection(project.id).document(docId)

        var handledViaTx = false
        if (isDeviceOnline()) {
          try {
            val savedRec = withTimeoutOrNull(3500L) {
              db.runTransaction { tx ->
                val serverSnap = tx.get(docRef)
                when (val mutation = buildMutationForMember(member, docId, serverSnap, existingRec, trustSnapExistsOnly = true)) {
                  is AttendanceMemberMutation.Create -> {
                    tx.set(docRef, mutation.payload)
                    mutation.record
                  }
                  is AttendanceMemberMutation.Update -> {
                    tx.update(docRef, mutation.updates)
                    mutation.record
                  }
                }
              }.await()
            }
            if (savedRec != null) {
              resultingRecords += savedRec
              handledViaTx = true
            } else {
              usedOfflineFallback = true
            }
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            if (isOfflineFirestoreException(e)) {
              usedOfflineFallback = true
            } else {
              if (firstMemberError == null) firstMemberError = e
              handledViaTx = true // Business/permission rejection: don't mask with offline fallback
            }
          }
        }

        if (!handledViaTx) {
          try {
            val cachedSnap = getDocumentCacheFirstOrNull(docRef)
            val mutation = buildMutationForMember(member, docId, cachedSnap, existingRec, trustSnapExistsOnly = false)
            when (mutation) {
              is AttendanceMemberMutation.Create -> {
                if (entryTime == null && (cleanExit.isNotBlank() || cleanLunch.isNotBlank())) {
                  // Offline/weak-signal exit or lunch without a cached morning record: route safely via random-ID ApprovalRequest
                  // so reconnecting never collides on createdAt or wipes a server-side morning entry.
                  fallbackPendingMembers += member
                } else {
                  docRef.set(mutation.payload).awaitQueued()
                  resultingRecords += mutation.record
                }
              }
              is AttendanceMemberMutation.Update -> {
                docRef.update(mutation.updates).awaitQueued()
                resultingRecords += mutation.record
              }
            }
          } catch (e: CancellationException) {
            throw e
          } catch (e: Exception) {
            if (firstMemberError == null) firstMemberError = e
          }
        }
      }

      if (fallbackPendingMembers.isNotEmpty()) {
        val safeReqType = if (manualTime) ApprovalRequestType.MANUAL_ENTRY else ApprovalRequestType.ENTRY
        val reqRes = submitAttendanceApprovalRequests(
          project = project,
          requestType = safeReqType,
          members = fallbackPendingMembers,
          workType = workType,
          modality = resolvedModality,
          dateKey = dateKey,
          displayDate = displayDate,
          monthKey = monthKey,
          entryTime = "",
          lunchTime = cleanLunch,
          exitTime = cleanExit,
          holiday = holiday ?: false,
          latitude = validLat,
          longitude = validLon,
          note = note?.trim()?.take(200).orEmpty().ifBlank { "Sin señal ni ingreso local" },
          requesterRole = if (isApproverAdmin) CollaboratorRole.ADMIN else CollaboratorRole.EDITOR,
          knownWorkerProfiles = knownWorkerProfiles,
          customActivityId = cleanCustomId,
          codeCatalog = codeCatalog,
          manualTime = manualTime,
        )
        reqRes.onFailure { err ->
          if (firstMemberError == null) {
            firstMemberError = (err as? Exception) ?: IllegalStateException(err.message)
          }
        }
      }

      if (resultingRecords.isEmpty() && fallbackPendingMembers.isEmpty()) {
        val err = firstMemberError ?: IllegalStateException("No se pudo registrar la asistencia.")
        handleFirestoreError(err, OperationType.WRITE, basePath)
        return Result.failure(err)
      }

      val eventAction = when {
        workType == AttendanceWorkType.CASA -> "CASA"
        entryTime != null && exitTime != null -> "EDIT"
        entryTime != null -> "ENTRY"
        exitTime != null -> "EXIT"
        else -> "LUNCH"
      }
      val eventSource = if (usedOfflineFallback) "OFFLINE_QUEUE" else "DIRECT"
      if (resultingRecords.isNotEmpty()) {
        writeAttendanceEventsBestEffort(
          project = project,
          records = resultingRecords,
          action = eventAction,
          source = eventSource,
          actorEmail = actorEmail,
          actorName = actorName,
          actorUid = uid,
          latitude = validLat,
          longitude = validLon,
          note = note,
        )
      }

      // Best-effort sync of any newly used members into shared project crewRoster
      if (!isStandaloneAttendanceProjectId(project.id)) {
        val knownKeys = (project.memberEmails.map { it.trim().lowercase(Locale.ROOT) } +
          project.crewRoster.map { it.normalizedEmail }).toSet()
        val newRosterMembers = cleanMembers.filter { it.email !in knownKeys }
        if (newRosterMembers.isNotEmpty()) {
          runCatching { addCrewMembersToProjectRoster(project, newRosterMembers, knownWorkerProfiles) }
        }
      }
      Result.success(resultingRecords.toList())
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, basePath)
      Result.failure(e)
    }
  }

  suspend fun updateAttendanceTelegramMessageIds(
    projectId: String,
    recordIds: List<String>,
    isEntry: Boolean,
    messageId: Long,
    setBothEntryAndExit: Boolean = false,
  ): Result<Unit> {
    if (projectId.isBlank() || messageId <= 0L || recordIds.isEmpty()) return Result.success(Unit)
    val path = "projects/$projectId/attendance"
    return try {
      requireUserId()
      val fieldName = if (isEntry) "telegramEntryMessageId" else "telegramExitMessageId"
      val col = attendanceCollection(projectId)
      recordIds
        .map { it.trim() }
        .filter { it.isNotBlank() }
        .distinct()
        .chunked(350)
        .forEach { chunk ->
          val batch = db.batch()
          chunk.forEach { docId ->
            val payload = if (setBothEntryAndExit) {
              mapOf(
                "telegramEntryMessageId" to messageId,
                "telegramExitMessageId" to messageId,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            } else {
              mapOf(
                fieldName to messageId,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            }
            batch.update(col.document(docId), payload)
          }
          batch.commit().awaitQueued()
        }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun setAttendanceModalityForDate(
    projectId: String,
    recordsForDate: List<AttendanceRecord>,
    modality: AttendanceModality,
    project: Project? = null,
    knownWorkerProfiles: List<WorkerProfile> = emptyList(),
  ): Result<Int> {
    val path = "projects/$projectId/attendance"
    return try {
      val actorEmail = requireUserEmail()
      val actorName = resolveActorProfileName(actorEmail, project, knownWorkerProfiles)
      val markedAtMillis = System.currentTimeMillis()
      if (recordsForDate.isEmpty()) return Result.success(0)
      require(modality != AttendanceModality.STANDBY || recordsForDate.all { it.resolvedWorkType == AttendanceWorkType.PROYECTO }) {
        "Standby solo puede marcarse con la opción En proyecto."
      }
      val batch = db.batch()
      recordsForDate.forEach { rec ->
        val effectiveModality = if (rec.resolvedWorkType == AttendanceWorkType.PROYECTO) modality else AttendanceModality.NORMAL
        val ref = attendanceCollection(projectId).document(rec.id)
        batch.update(
          ref,
          mapOf(
            "modality" to effectiveModality.name,
            "markedByEmail" to actorEmail,
            "markedByName" to actorName,
            "markedAtMillis" to markedAtMillis,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
      }
      batch.commit().awaitQueued()
      Result.success(recordsForDate.size)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun setAttendanceHolidayForDate(
    projectId: String,
    recordsForDate: List<AttendanceRecord>,
    holiday: Boolean,
    project: Project? = null,
    knownWorkerProfiles: List<WorkerProfile> = emptyList(),
  ): Result<Int> {
    val path = "projects/$projectId/attendance"
    return try {
      val actorEmail = requireUserEmail()
      val actorName = resolveActorProfileName(actorEmail, project, knownWorkerProfiles)
      val markedAtMillis = System.currentTimeMillis()
      if (recordsForDate.isEmpty()) return Result.success(0)
      val batch = db.batch()
      recordsForDate.forEach { rec ->
        val ref = attendanceCollection(projectId).document(rec.id)
        batch.update(
          ref,
          mapOf(
            "holiday" to holiday,
            "markedByEmail" to actorEmail,
            "markedByName" to actorName,
            "markedAtMillis" to markedAtMillis,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        )
      }
      batch.commit().awaitQueued()
      Result.success(recordsForDate.size)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteAttendance(projectId: String, attendanceId: String): Result<Unit> {
    val path = "projects/$projectId/attendance/$attendanceId"
    return try {
      requireUserId()
      attendanceCollection(projectId).document(attendanceId).delete().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun linkAttendanceNameToEmail(
    projects: List<Project>,
    legacyKeyOrName: String,
    targetEmail: String,
    targetDisplayName: String,
  ): Result<Int> {
    val uid = auth.currentUser?.uid
      ?: return Result.failure(IllegalStateException("Debes iniciar sesión con Google para continuar."))
    return try {
      val actorEmail = requireUserEmail()
      val cleanLegacy = legacyKeyOrName.trim().lowercase(Locale.ROOT)
      val cleanTargetEmail = targetEmail.trim().lowercase(Locale.ROOT)
      require(cleanLegacy.isNotBlank()) { "Nombre de origen inválido." }
      require(cleanTargetEmail.contains("@") && cleanTargetEmail.length in 5..120) {
        "Ingresa un correo de Google válido."
      }

      var migratedRecordsCount = 0
      projects.filter { !it.deleted }.forEach { project ->
        val profileName = project.memberProfiles
          .firstOrNull { it.email.equals(cleanTargetEmail, ignoreCase = true) }
          ?.displayName
          ?.takeIf { it.isNotBlank() }
        val resolvedName = (targetDisplayName.trim().takeIf { it.isNotBlank() }
          ?: profileName
          ?: cleanTargetEmail.substringBefore("@"))
          .take(100)

        val projectRecords = attendanceCollection(project.id)
          .whereArrayContains("memberEmails", actorEmail)
          .get()
          .await()
          .toObjects(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

        val legacyRecords = projectRecords.filter { rec ->
          !rec.normalizedEmail.contains("@") &&
            (rec.normalizedEmail == cleanLegacy ||
              rec.userName.trim().equals(legacyKeyOrName.trim(), ignoreCase = true))
        }

        val projectCrews = crewsCollection(project.id)
          .whereArrayContains("memberEmails", actorEmail)
          .get()
          .await()
          .toObjects(AttendanceCrew::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)

        val matchingCrews = projectCrews.filter { crew ->
          crew.members.any { m ->
            !m.normalizedEmail.contains("@") &&
              (m.normalizedEmail == cleanLegacy ||
                m.displayName.trim().equals(legacyKeyOrName.trim(), ignoreCase = true))
          }
        }

        if (legacyRecords.isNotEmpty() || matchingCrews.isNotEmpty()) {
          val batch = db.batch()
          legacyRecords.forEach { oldRec ->
            val newDocId = attendanceDocId(cleanTargetEmail, oldRec.dateKey)
            val newDocRef = attendanceCollection(project.id).document(newDocId)
            val existingTarget = getDocumentCacheFirstOrNull(newDocRef)

            val actorName = auth.currentUser?.displayName?.trim().orEmpty()
              .ifBlank { actorEmail.substringBefore("@") }
              .take(100)
            val resolvedMarkedAt = oldRec.resolvedMarkedAtMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
            if (existingTarget?.exists() != true) {
              val targetUserId = if (cleanTargetEmail == actorEmail) {
                uid
              } else {
                attendanceMemberKeyId(cleanTargetEmail)
              }
              val payload = buildMap<String, Any> {
                put("ownerId", project.ownerId)
                put("userId", targetUserId)
                put("userEmail", cleanTargetEmail)
                put("userName", resolvedName)
                put("markedByEmail", oldRec.markedByEmail.ifBlank { actorEmail })
                put("markedByName", oldRec.markedByName.ifBlank { actorName })
                put("markedAtMillis", resolvedMarkedAt)
                put("projectId", project.id)
                put("projectCode", oldRec.resolvedCode(mapOf(project.id to project)).take(30))
                put("projectName", oldRec.resolvedPlaceName(mapOf(project.id to project)).take(80))
                val linkedModality = if (oldRec.resolvedWorkType == AttendanceWorkType.PROYECTO) {
                  oldRec.resolvedModality
                } else {
                  AttendanceModality.NORMAL
                }
                put("workType", oldRec.resolvedWorkType.name)
                put("modality", linkedModality.name)
                put("memberEmails", project.memberEmails)
                put("editorEmails", project.editorEmails)
                if (project.bodegueroEmails.isNotEmpty()) {
                  put("bodegueroEmails", project.bodegueroEmails)
                }
                if (project.supervisorEmails.isNotEmpty()) {
                  put("supervisorEmails", project.supervisorEmails)
                }
                if (project.adminEmails.isNotEmpty()) {
                  put("adminEmails", project.adminEmails)
                }
                put("dateKey", oldRec.dateKey)
                put("displayDate", oldRec.displayDate.take(20))
                put("monthKey", oldRec.monthKey)
                put("entryTime", oldRec.entryTime)
                put("lunchTime", oldRec.lunchTime.take(16))
                put("exitTime", oldRec.exitTime)
                oldRec.entryLat?.let { put("entryLat", it) }
                oldRec.entryLon?.let { put("entryLon", it) }
                oldRec.exitLat?.let { put("exitLat", it) }
                oldRec.exitLon?.let { put("exitLon", it) }
                put("holiday", oldRec.holiday)
                put("note", oldRec.note.take(150))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
              }
              batch.set(newDocRef, payload)
            } else {
              val existingEntry = existingTarget.getString("entryTime").orEmpty()
              val existingLunch = existingTarget.getString("lunchTime").orEmpty()
              val existingExit = existingTarget.getString("exitTime").orEmpty()
              val existingModality = existingTarget.getString("modality").orEmpty()
              val existingHoliday = existingTarget.getBoolean("holiday") ?: false
              val existingNote = existingTarget.getString("note").orEmpty()
              val updates = mutableMapOf<String, Any>(
                "userName" to resolvedName,
                "markedByEmail" to actorEmail,
                "markedByName" to actorName,
                "markedAtMillis" to System.currentTimeMillis(),
                "updatedAt" to FieldValue.serverTimestamp(),
              )
              if (existingEntry.isBlank() && oldRec.entryTime.isNotBlank()) {
                updates["entryTime"] = oldRec.entryTime
              }
              if (existingLunch.isBlank() && oldRec.lunchTime.isNotBlank()) {
                updates["lunchTime"] = oldRec.lunchTime.take(16)
              }
              if (existingExit.isBlank() && oldRec.exitTime.isNotBlank()) {
                updates["exitTime"] = oldRec.exitTime
              }
              if (existingModality.isBlank() && oldRec.modality.isNotBlank()) {
                updates["modality"] = oldRec.resolvedModality.name
              }
              if (!existingHoliday && oldRec.holiday) {
                updates["holiday"] = true
              }
              if (existingNote.isBlank() && oldRec.note.isNotBlank()) {
                updates["note"] = oldRec.note.take(150)
              }
              batch.update(newDocRef, updates)
            }

            if (oldRec.id != newDocId) {
              batch.delete(attendanceCollection(project.id).document(oldRec.id))
            }
            migratedRecordsCount++
          }

          matchingCrews.forEach { crew ->
            val updatedMembers = crew.members
              .map { member ->
                val matches = !member.normalizedEmail.contains("@") &&
                  (member.normalizedEmail == cleanLegacy ||
                    member.displayName.trim().equals(legacyKeyOrName.trim(), ignoreCase = true))
                if (matches) {
                  CrewMember(email = cleanTargetEmail, displayName = resolvedName)
                } else {
                  member
                }
              }
              .distinctBy { it.normalizedEmail }
            batch.update(
              crewsCollection(project.id).document(crew.id),
              mapOf(
                "members" to updatedMembers.map { it.toMap() },
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            )
          }

          batch.commit().awaitQueued()
        }

        // Also migrate legacy name-only entries inside project.crewRoster
        val hasLegacyInRoster = project.crewRoster.any { m ->
          !m.normalizedEmail.contains("@") &&
            (m.normalizedEmail == cleanLegacy ||
              m.displayName.trim().equals(legacyKeyOrName.trim(), ignoreCase = true))
        }
        if (hasLegacyInRoster) {
          val updatedRoster = project.crewRoster
            .map { m ->
              val matches = !m.normalizedEmail.contains("@") &&
                (m.normalizedEmail == cleanLegacy ||
                  m.displayName.trim().equals(legacyKeyOrName.trim(), ignoreCase = true))
              if (matches) CrewMember(email = cleanTargetEmail, displayName = resolvedName) else m
            }
            .distinctBy { it.normalizedEmail }
            .take(60)
          runCatching {
            projectsCollection().document(project.id).update(
              mapOf(
                "crewRoster" to updatedRoster.map { it.toMap() },
                "updatedAt" to FieldValue.serverTimestamp(),
              )
            ).awaitQueued()
          }
        }
      }
      Result.success(migratedRecordsCount)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, "projects/*/attendance")
      Result.failure(e)
    }
  }

  fun observeProjectApprovalRequests(
    projectId: String,
    userEmail: String,
  ): Flow<List<AttendanceApprovalRequest>> = flow {
    val uid = requireUserId()
    val emailLower = userEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: requireUserEmail()
    val path = "projects/$projectId/approvalRequests"
    val memberFlow = approvalsCollection(projectId)
      .whereArrayContains("memberEmails", emailLower)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(AttendanceApprovalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
        }
      }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }
    val targetFlow = approvalsCollection(projectId)
      .whereEqualTo("targetUserEmail", emailLower)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(AttendanceApprovalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
        }
      }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }
    val requesterFlow = approvalsCollection(projectId)
      .whereEqualTo("requesterEmail", emailLower)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(AttendanceApprovalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
        }
      }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }
    emitAll(
      combine(memberFlow, targetFlow, requesterFlow) { mDocs, tDocs, rDocs ->
        (mDocs + tDocs + rDocs)
          .distinctBy { it.id }
          .sortedByDescending { it.requestedAtMillis }
      }
    )
  }

  fun observeAllProjectsApprovalRequests(
    projects: List<Project>,
    userEmail: String,
  ): Flow<List<AttendanceApprovalRequest>> {
    val active = projects.filter { !it.deleted }
    if (active.isEmpty()) return flowOf(emptyList())
    val perProjectFlows = active.map { project ->
      observeProjectApprovalRequests(project.id, userEmail)
    }
    return combine(perProjectFlows) { arrays ->
      arrays.flatMap { it }.sortedByDescending { it.requestedAtMillis }
    }
  }

  fun observeStandaloneApprovalRequests(
    userEmail: String,
    includeAdminManaged: Boolean,
    includeWorkspaceUnfiltered: Boolean = false,
  ): Flow<List<AttendanceApprovalRequest>> = flow {
    val uid = auth.currentUser?.uid
    if (uid == null) {
      emit(emptyList())
      return@flow
    }
    val emailLower = userEmail.trim().lowercase(Locale.ROOT).takeIf { it.isNotBlank() } ?: requireUserEmail()
    val path = "standaloneApprovals"

    val requesterFlow = standaloneApprovalsCollection()
      .whereEqualTo("requesterEmail", emailLower)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(AttendanceApprovalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
        }
      }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }

    val targetFlow = standaloneApprovalsCollection()
      .whereEqualTo("targetUserEmail", emailLower)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snapshot ->
        snapshot.documents.mapNotNull { doc ->
          doc.toObject(AttendanceApprovalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
            ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
        }
      }
      .catch { error ->
        logFlowError(error, OperationType.LIST, path, uid)
        emit(emptyList())
      }

    val selfFlow = combine(requesterFlow, targetFlow) { reqs, targeted ->
      (reqs + targeted).distinctBy { it.id }
    }

    if (!includeAdminManaged) {
      emitAll(selfFlow.map { it.sortedByDescending { req -> req.requestedAtMillis } })
    } else {
      val adminFlow = standaloneApprovalsCollection()
        .whereArrayContains("adminEmails", emailLower)
        .snapshots(MetadataChanges.INCLUDE)
        .map { snapshot ->
          snapshot.documents.mapNotNull { doc ->
            doc.toObject(AttendanceApprovalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
          }
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, uid)
          emit(emptyList())
        }
      if (!includeWorkspaceUnfiltered) {
        emitAll(
          combine(selfFlow, adminFlow) { mine, managed ->
            (managed + mine)
              .distinctBy { it.id }
              .sortedByDescending { it.requestedAtMillis }
          }
        )
      } else {
        val unfilteredFlow = standaloneApprovalsCollection()
          .snapshots(MetadataChanges.INCLUDE)
          .map { snapshot ->
            snapshot.documents.mapNotNull { doc ->
              doc.toObject(AttendanceApprovalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.copy(hasPendingWrites = doc.metadata.hasPendingWrites())
            }
          }
          .catch { error ->
            logFlowError(error, OperationType.LIST, path, uid)
            emit(emptyList())
          }
        emitAll(
          combine(selfFlow, adminFlow, unfilteredFlow) { mine, managed, unfiltered ->
            (unfiltered + managed + mine)
              .distinctBy { it.id }
              .sortedByDescending { it.requestedAtMillis }
          }
        )
      }
    }
  }

  suspend fun submitAttendanceApprovalRequests(
    project: Project,
    requestType: ApprovalRequestType,
    members: List<CrewMember>,
    workType: AttendanceWorkType = AttendanceWorkType.PROYECTO,
    modality: AttendanceModality = AttendanceModality.NORMAL,
    dateKey: String,
    displayDate: String,
    monthKey: String,
    entryTime: String = "",
    lunchTime: String = "",
    exitTime: String = "",
    holiday: Boolean = false,
    latitude: Double? = null,
    longitude: Double? = null,
    note: String = "",
    targetRecordId: String = "",
    originalSummary: String = "",
    requesterRole: CollaboratorRole = CollaboratorRole.EDITOR,
    knownWorkerProfiles: List<WorkerProfile> = emptyList(),
    customActivityId: String = "",
    codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
    manualTime: Boolean = false,
  ): Result<Int> {
    val uid = auth.currentUser?.uid
      ?: return Result.failure(IllegalStateException("Debes iniciar sesión con Google para continuar."))
    val isStandalone = isStandaloneAttendanceProjectId(project.id)
    val basePath = if (isStandalone) "standaloneApprovals" else "projects/${project.id}/approvalRequests"
    return try {
      val actorEmail = requireUserEmail()
      val actorName = resolveActorProfileName(actorEmail, project, knownWorkerProfiles)
      val nowMillis = System.currentTimeMillis()
      val validLat = latitude?.takeIf { it.isFinite() && it in -90.0..90.0 }
      val validLon = longitude?.takeIf { it.isFinite() && it in -180.0..180.0 }
      val cleanCustomId = if (workType == AttendanceWorkType.CUSTOM) customActivityId.trim().take(64) else ""
      val customItem = if (cleanCustomId.isNotBlank()) codeCatalog.findCustom(cleanCustomId) else null
      val resolvedCode = when {
        workType == AttendanceWorkType.CUSTOM -> (customItem?.code ?: project.code).trim().take(30)
        workType.fixedCode.isNotBlank() -> codeCatalog.codeFor(workType).take(30)
        else -> project.code.trim().take(30)
      }
      val resolvedPlaceName = when {
        workType == AttendanceWorkType.CUSTOM -> (customItem?.label ?: project.name).trim().ifBlank { "Personalizada" }.take(80)
        workType.isFixedActivity -> codeCatalog.labelFor(workType).take(80)
        else -> project.name.ifBlank { "Proyecto" }.take(80)
      }

      val enforceFicha = knownWorkerProfiles.isNotEmpty()
      val cleanMembers = members
        .mapNotNull { member ->
          val targetEmail = member.normalizedEmail
            .ifBlank { member.displayName.trim().lowercase(Locale.ROOT) }
            .take(120)
          val matchedWp = resolveWorkerProfileForIdentity(knownWorkerProfiles, targetEmail, member.userCode)
          if (enforceFicha && (matchedWp == null || !matchedWp.hasValidAttendanceFicha)) {
            return@mapNotNull null
          }
          CrewMember(
            email = matchedWp?.normalizedEmail?.ifBlank { targetEmail } ?: targetEmail,
            displayName = member.displayName.trim().take(100),
            userCode = matchedWp?.userCode?.trim()?.ifBlank { member.userCode.trim() }?.take(30) ?: member.userCode.trim().take(30),
          )
        }
        .filter { it.email.isNotBlank() }
        .distinctBy { it.email }
        .take(100)
        .let { list ->
          if (list.isNotEmpty()) {
            list
          } else if (members.isNotEmpty() && enforceFicha) {
            throw IllegalStateException("Los integrantes deben tener ficha con correo y código válido.")
          } else {
            val selfWp = resolveWorkerProfileForIdentity(knownWorkerProfiles, actorEmail)
            if (enforceFicha && (selfWp == null || !selfWp.hasValidAttendanceFicha)) {
              throw IllegalStateException("Tu ficha de personal debe tener correo y código asignado.")
            }
            listOf(CrewMember(email = actorEmail, displayName = actorName, userCode = selfWp?.userCode?.trim().orEmpty().take(30)))
          }
        }

      val normalizedEntry = if (workType == AttendanceWorkType.CASA) "" else normalizeTimeHhMm(entryTime)
      val normalizedLunch = if (workType == AttendanceWorkType.CASA) "" else normalizeTimeHhMm(lunchTime)
      val normalizedExit = if (workType == AttendanceWorkType.CASA) "" else normalizeTimeHhMm(exitTime)

      // Deduplicate/merge concurrent PENDING ENTRY / MANUAL_ENTRY requests for the same target on the same date & activity
      // CRITICAL: Never silently drop an offline EXIT or LUNCH request when a PENDING ENTRY already exists on the server.
      val existingPendingSameDate = if (requestType == ApprovalRequestType.ENTRY || requestType == ApprovalRequestType.MANUAL_ENTRY) {
        runCatching {
          getDocumentsCacheFirst(
            approvalsCollection(project.id)
              .whereEqualTo("dateKey", dateKey.take(20))
              .whereEqualTo("status", ApprovalStatus.PENDING.name)
          ).mapNotNull { doc: DocumentSnapshot ->
            doc.toObject(AttendanceApprovalRequest::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
              ?.copy(id = doc.id)
          }.filter { req: AttendanceApprovalRequest ->
            val matchesActivity = req.resolvedWorkType == workType ||
              (!isStandalone && workType == AttendanceWorkType.PROYECTO && req.resolvedWorkType == AttendanceWorkType.BODEGA)
            (req.resolvedType == ApprovalRequestType.ENTRY || req.resolvedType == ApprovalRequestType.MANUAL_ENTRY) &&
              matchesActivity &&
              (workType != AttendanceWorkType.CUSTOM || req.customActivityId == cleanCustomId)
          }
        }.getOrDefault(emptyList())
      } else {
        emptyList()
      }

      val pendingRequestsToAttach = mutableListOf<AttendanceApprovalRequest>()
      var alreadyExactMatchCount = 0
      val membersToSubmit = if (existingPendingSameDate.isEmpty()) {
        cleanMembers
      } else {
        cleanMembers.filterNot { member ->
          val targetEmail = member.email
          val targetCode = normalizeUserCode(member.userCode)
          val matchingReqs = existingPendingSameDate.filter { req ->
            val reqTarget = req.targetUserEmail.trim().lowercase(Locale.ROOT)
            val reqCode = normalizeUserCode(req.userCode)
            (targetEmail.isNotBlank() && reqTarget == targetEmail) ||
              (targetCode.isNotBlank() && reqCode.isNotBlank() && reqCode == targetCode) ||
              resolveWorkerProfileForIdentity(knownWorkerProfiles, reqTarget, reqCode)?.let { wp ->
                wp.normalizedEmail == targetEmail || (targetCode.isNotBlank() && wp.normalizedUserCode == targetCode)
              } == true
          }
          if (matchingReqs.isEmpty()) {
            false
          } else {
            val isOfficialBodOverride = !isStandalone &&
              workType == AttendanceWorkType.PROYECTO &&
              isOfficialBodegueroMember(project, targetEmail, knownWorkerProfiles)
            val memberEffectiveModality = if (isOfficialBodOverride || isStandalone || workType != AttendanceWorkType.PROYECTO) {
              AttendanceModality.NORMAL
            } else {
              modality
            }
            val openForAttach = matchingReqs.firstOrNull { req ->
              (normalizedExit.isNotBlank() && req.exitTime.isBlank()) ||
                (normalizedEntry.isBlank() && normalizedLunch.isNotBlank() && req.lunchTime.isBlank()) ||
                (!isStandalone &&
                  req.resolvedWorkType == AttendanceWorkType.PROYECTO &&
                  memberEffectiveModality == AttendanceModality.STANDBY &&
                  req.resolvedModality != AttendanceModality.STANDBY)
            }
            val exactDuplicate = matchingReqs.any { req ->
              req.entryTime.trim() == normalizedEntry &&
                req.exitTime.trim() == normalizedExit &&
                req.lunchTime.trim() == normalizedLunch &&
                req.resolvedModality == memberEffectiveModality
            }
            when {
              openForAttach != null && openForAttach.id.isNotBlank() -> {
                pendingRequestsToAttach += openForAttach
                true
              }
              exactDuplicate -> {
                alreadyExactMatchCount++
                true
              }
              // Incoming submission carries different exit/manual override or Standby upgrade -> allow submitting rather than dropping
              normalizedExit.isNotBlank() || memberEffectiveModality == AttendanceModality.STANDBY -> false
              else -> true
            }
          }
        }
      }

      var attachedCount = 0
      if (pendingRequestsToAttach.isNotEmpty()) {
        for (req in pendingRequestsToAttach) {
          val isOfficialBodOverride = !isStandalone &&
            workType == AttendanceWorkType.PROYECTO &&
            isOfficialBodegueroMember(project, req.targetUserEmail, knownWorkerProfiles)
          val attachModality = if (isOfficialBodOverride || isStandalone || workType != AttendanceWorkType.PROYECTO) {
            AttendanceModality.NORMAL
          } else {
            modality
          }
          val attachRes = attachExitToPendingApprovalRequest(
            project = project,
            request = req,
            exitTime = normalizedExit,
            lunchTime = normalizedLunch,
            modality = attachModality,
            holiday = holiday,
            manualTime = manualTime,
            latitude = validLat,
            longitude = validLon,
            note = note,
          )
          if (attachRes.isSuccess) {
            attachedCount++
          }
        }
      }

      if (membersToSubmit.isEmpty()) {
        return Result.success(attachedCount)
      }

      val effectiveAdmins = project.adminEmails
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.isNotBlank() }
        .distinct()
        .take(100)
      val effectiveMembers = if (isStandalone) {
        (listOf(actorEmail) + effectiveAdmins).filter { it.isNotBlank() }.distinct().take(100)
      } else {
        project.memberEmails.ifEmpty { listOf(actorEmail) }
      }
      val effectiveEditors = if (isStandalone) {
        (project.editorEmails + actorEmail).filter { it.isNotBlank() }.distinct().take(100)
      } else {
        project.editorEmails.ifEmpty { listOf(actorEmail) }
      }

      val batch = db.batch()
      membersToSubmit.forEach { member ->
        val targetEmail = member.email
        val targetCode = member.userCode.trim().take(30)
        val matchedFicha = resolveWorkerProfileForIdentity(knownWorkerProfiles, targetEmail, targetCode)
        val fichaName = matchedFicha
          ?.displayName
          ?.trim()
          ?.takeIf { it.isNotBlank() && !it.contains("@") }
        val profileName = project.memberProfiles
          .firstOrNull { it.email.equals(targetEmail, ignoreCase = true) }
          ?.displayName
          ?.trim()
          ?.takeIf { it.isNotBlank() && !it.contains("@") }
        val resolvedTargetName = (fichaName
          ?: profileName
          ?: member.displayName.takeIf { it.isNotBlank() && !it.contains("@") }
          ?: if (targetEmail == actorEmail) actorName else targetEmail.substringBefore("@"))
          .trim()
          .take(100)
        val resolvedTargetCode = targetCode.ifBlank { matchedFicha?.userCode?.trim().orEmpty() }.take(30)

        val isOfficialBodOverride = !isStandalone &&
          workType == AttendanceWorkType.PROYECTO &&
          isOfficialBodegueroMember(project, targetEmail, knownWorkerProfiles)
        val memberWorkType = if (isOfficialBodOverride) AttendanceWorkType.BODEGA else workType
        val memberCustomId = if (isOfficialBodOverride) "" else cleanCustomId
        val memberCode = if (isOfficialBodOverride) {
          codeCatalog.codeFor(AttendanceWorkType.BODEGA).take(30)
        } else {
          resolvedCode
        }
        val memberPlaceName = if (isOfficialBodOverride) {
          codeCatalog.labelFor(AttendanceWorkType.BODEGA).take(80)
        } else {
          resolvedPlaceName
        }

        val docRef = approvalsCollection(project.id).document()
        val payload = buildMap<String, Any> {
          put("ownerId", if (isStandalone) uid else project.ownerId.ifBlank { uid })
          put("projectId", project.id)
          put("projectName", memberPlaceName)
          put("projectCode", memberCode)
          val effectiveModality = if (memberWorkType == AttendanceWorkType.PROYECTO && !isStandalone) modality else AttendanceModality.NORMAL
          put("memberEmails", effectiveMembers)
          put("editorEmails", effectiveEditors)
          if (project.bodegueroEmails.isNotEmpty()) {
            put("bodegueroEmails", project.bodegueroEmails)
          }
          if (project.supervisorEmails.isNotEmpty()) {
            put("supervisorEmails", project.supervisorEmails)
          }
          if (effectiveAdmins.isNotEmpty()) {
            put("adminEmails", effectiveAdmins)
          }
          if (isStandalone && project.adminTiers.isNotEmpty()) {
            put("adminTiers", project.adminTiers)
          }
          put("requestType", requestType.name)
          put("status", ApprovalStatus.PENDING.name)
          put("requesterEmail", actorEmail)
          put("requesterName", actorName)
          put("requesterRole", requesterRole.name)
          put("targetRecordId", targetRecordId.take(160))
          put("targetUserEmail", targetEmail)
          if (resolvedTargetCode.isNotBlank()) {
            put("targetUserCode", resolvedTargetCode)
          }
          put("targetUserName", resolvedTargetName)
          put("workType", memberWorkType.name)
          if (memberCustomId.isNotBlank()) {
            put("customActivityId", memberCustomId)
          }
          put("modality", effectiveModality.name)
          put("dateKey", dateKey.take(20))
          put("displayDate", displayDate.take(20))
          put("monthKey", monthKey.take(20))
          put("entryTime", normalizedEntry)
          put("lunchTime", normalizedLunch)
          put("exitTime", normalizedExit)
          put("originalSummary", originalSummary.trim().take(180))
          put("holiday", holiday)
          put("manualTime", manualTime)
          if (validLat != null && validLon != null) {
            put("latitude", validLat)
            put("longitude", validLon)
          }
          put("note", note.trim().take(200))
          put("resolvedByEmail", "")
          put("resolvedByName", "")
          put("resolvedByRole", "")
          put("resolutionNote", "")
          put("requestedAtMillis", nowMillis)
          put("resolvedAtMillis", 0L)
          put("createdAt", FieldValue.serverTimestamp())
          put("updatedAt", FieldValue.serverTimestamp())
        }
        batch.set(docRef, payload)
      }
      batch.commit().awaitQueued()
      Result.success(membersToSubmit.size + attachedCount)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, basePath)
      Result.failure(e)
    }
  }

  suspend fun attachExitToPendingApprovalRequest(
    project: Project,
    request: AttendanceApprovalRequest,
    exitTime: String = "",
    lunchTime: String = "",
    modality: AttendanceModality? = null,
    holiday: Boolean? = null,
    manualTime: Boolean = false,
    latitude: Double? = null,
    longitude: Double? = null,
    note: String = "",
  ): Result<Unit> {
    val isStandalone = isStandaloneAttendanceProjectId(project.id)
    val path = "${if (isStandalone) "standaloneApprovals" else "projects/${project.id}/approvalRequests"}/${request.id}"
    return try {
      requireUserId()
      requireUserEmail()
      require(request.id.isNotBlank()) { "Solicitud pendiente inválida." }
      val cleanExit = normalizeTimeHhMm(exitTime)
      val cleanLunchInput = normalizeTimeHhMm(lunchTime)
      val shouldUpgradeStandby = !isStandalone &&
        request.resolvedWorkType == AttendanceWorkType.PROYECTO &&
        modality == AttendanceModality.STANDBY &&
        request.resolvedModality != AttendanceModality.STANDBY
      require(cleanExit.isNotBlank() || cleanLunchInput.isNotBlank() || shouldUpgradeStandby) {
        "Hora de salida o almuerzo inválida."
      }
      val reqRef = approvalsCollection(project.id).document(request.id)
      val cleanLunch = cleanLunchInput.ifBlank { normalizeTimeHhMm(request.lunchTime) }
      val effectiveHoliday = holiday ?: request.holiday
      val effectiveManual = request.manualTime || manualTime
      val effectiveNote = note.trim().take(200).ifBlank { request.note.trim().take(200) }
      val validLat = latitude?.takeIf { it.isFinite() && it in -90.0..90.0 }
      val validLon = longitude?.takeIf { it.isFinite() && it in -180.0..180.0 }
      val updates = buildMap<String, Any> {
        if (cleanExit.isNotBlank()) {
          put("exitTime", cleanExit)
        }
        if (cleanLunch.isNotBlank() || cleanLunchInput.isNotBlank()) {
          put("lunchTime", cleanLunch)
        }
        if (shouldUpgradeStandby) {
          put("modality", AttendanceModality.STANDBY.name)
        }
        put("holiday", effectiveHoliday)
        put("manualTime", effectiveManual)
        if (validLat != null && validLon != null) {
          put("latitude", validLat)
          put("longitude", validLon)
        }
        put("note", effectiveNote)
        put("updatedAt", FieldValue.serverTimestamp())
      }
      reqRef.update(updates).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun approveAttendanceRequest(
    project: Project,
    request: AttendanceApprovalRequest,
    knownWorkerProfiles: List<WorkerProfile> = emptyList(),
  ): Result<ApprovedAttendanceOutcome> {
    val uid = auth.currentUser?.uid
      ?: return Result.failure(IllegalStateException("Debes iniciar sesión con Google para continuar."))
    val path = "projects/${project.id}/approvalRequests/${request.id}"
    return try {
      val actorEmail = requireUserEmail()
      val actorName = resolveActorProfileName(actorEmail, project, knownWorkerProfiles)
      val type = request.resolvedType
      val isAdmin = project.isAdmin(actorEmail, uid)
      val isCorporateAdmin = isAdmin && project.adminTierForEmail(actorEmail) == AdminTier.CORPORATE
      require(!isCorporateAdmin) {
        "El Administrativo Corporativo no aprueba solicitudes; solo recibe confirmaciones de las suyas."
      }
      val isApproverAdmin = isAdmin && !isCorporateAdmin
      require(isApproverAdmin) {
        "Solo Administrativo Gold o Platinum puede autorizar esta solicitud."
      }
      require(request.id.isNotBlank()) { "Solicitud inválida." }
      val resolvedByRole = CollaboratorRole.ADMIN.name

      val reqRef = approvalsCollection(project.id).document(request.id)
      val nowMillis = System.currentTimeMillis()
      val approvalUpdates = mapOf(
        "status" to ApprovalStatus.APPROVED.name,
        "resolvedByEmail" to actorEmail,
        "resolvedByName" to actorName,
        "resolvedByRole" to resolvedByRole,
        "resolutionNote" to "",
        "resolvedAtMillis" to nowMillis,
        "updatedAt" to FieldValue.serverTimestamp(),
      )

      val outcome = when (type) {
        ApprovalRequestType.DELETE_ATTENDANCE -> {
          val targetId = request.targetRecordId.trim()
          val attRef = targetId.takeIf { it.isNotBlank() }?.let { attendanceCollection(project.id).document(it) }
          withTimeoutOrNull(5000L) {
            db.runTransaction { tx ->
              val reqSnap = tx.get(reqRef)
              val attSnap = attRef?.let { tx.get(it) }
              val currentStatus = reqSnap.getString("status").orEmpty().trim().uppercase(Locale.ROOT)
              if (!reqSnap.exists() || currentStatus != ApprovalStatus.PENDING.name) {
                return@runTransaction ApprovedAttendanceOutcome(
                  status = ApprovalResolutionStatus.ALREADY_RESOLVED,
                  resolvedByEmail = reqSnap.getString("resolvedByEmail").orEmpty(),
                  resolvedByName = reqSnap.getString("resolvedByName").orEmpty(),
                  existingStatusLabel = if (!reqSnap.exists()) {
                    "eliminada o ya procesada"
                  } else {
                    ApprovalStatus.fromRaw(currentStatus).label
                  },
                )
              }
              val deletedRecord = attSnap
                ?.takeIf { it.exists() }
                ?.toObject(AttendanceRecord::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                ?.copy(id = targetId, projectId = project.id)
              if (attRef != null && attSnap?.exists() == true) {
                tx.delete(attRef)
              }
              tx.update(reqRef, approvalUpdates)
              ApprovedAttendanceOutcome(deletedRecord = deletedRecord)
            }.await()
          } ?: throw FirebaseFirestoreException(
            "Tiempo de espera agotado al sincronizar aprobación",
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
          )
        }

        ApprovalRequestType.EDIT_ATTENDANCE,
        ApprovalRequestType.ENTRY,
        ApprovalRequestType.MANUAL_ENTRY,
        ApprovalRequestType.PAST_DATE -> {
          val targetEmail = request.targetUserEmail.trim().lowercase(Locale.ROOT)
            .ifBlank { request.requesterEmail.trim().lowercase(Locale.ROOT) }
          val docId = request.targetRecordId.trim().takeIf { it.isNotBlank() }
            ?: attendanceDocId(targetEmail, request.dateKey)
          val attRef = attendanceCollection(project.id).document(docId)

          val wt = request.resolvedWorkType
          val cleanCustomId = if (wt == AttendanceWorkType.CUSTOM) request.customActivityId.trim().take(64) else ""
          val resolvedCode = when {
            wt == AttendanceWorkType.CUSTOM -> request.projectCode.trim().take(30)
            wt.fixedCode.isNotBlank() -> request.projectCode.trim().ifBlank { wt.fixedCode }.take(30)
            else -> project.code.trim().take(30)
          }
          val resolvedPlaceName = when {
            wt == AttendanceWorkType.CUSTOM -> request.projectName.trim().ifBlank { "Personalizada" }.take(80)
            wt.isFixedActivity -> request.projectName.trim().ifBlank { wt.excelLabel }.take(80)
            else -> project.name.ifBlank { "Proyecto" }.take(80)
          }
          val cleanEntry = if (wt == AttendanceWorkType.CASA) "" else normalizeTimeHhMm(request.entryTime)
          val cleanLunch = if (wt == AttendanceWorkType.CASA) "" else normalizeTimeHhMm(request.lunchTime)
          val cleanExit = if (wt == AttendanceWorkType.CASA) "" else normalizeTimeHhMm(request.exitTime)
          val resolvedModality = if (wt == AttendanceWorkType.PROYECTO) request.resolvedModality else AttendanceModality.NORMAL
          val resolvedHoliday = if (wt == AttendanceWorkType.CASA) false else request.holiday
          val resolvedTargetName = resolveWorkerProfileForIdentity(
            knownWorkerProfiles,
            targetEmail,
            request.userCode,
          )?.bestDisplayName()?.takeIf { it.isNotBlank() }
            ?: request.targetUserName.trim().ifBlank { targetEmail.substringBefore("@") }.take(100)
          val resolvedTargetCode = request.userCode.trim()
            .ifBlank {
              resolveWorkerProfileForIdentity(knownWorkerProfiles, targetEmail, request.userCode)
                ?.userCode?.trim().orEmpty()
            }
            .take(30)
          val markerEmail = request.requesterEmail.trim().lowercase(Locale.ROOT).ifBlank { actorEmail }
          val markerName = request.requesterName.trim().ifBlank { actorName }.take(100)
          val isStandalone = isStandaloneAttendanceProjectId(project.id)
          val effectiveAdmins = project.adminEmails
            .map { it.trim().lowercase(Locale.ROOT) }
            .filter { it.isNotBlank() }
            .distinct()
            .take(100)
          val effectiveMembers = if (isStandalone) {
            (listOf(targetEmail) + effectiveAdmins).filter { it.isNotBlank() }.distinct().take(100)
          } else {
            project.memberEmails.ifEmpty { listOf(targetEmail) }
          }
          val effectiveEditors = if (isStandalone) {
            (project.editorEmails + targetEmail).filter { it.isNotBlank() }.distinct().take(100)
          } else {
            project.editorEmails.ifEmpty { listOf(targetEmail) }
          }

          val txOutcome = withTimeoutOrNull(5000L) {
            db.runTransaction { tx ->
            val reqSnap = tx.get(reqRef)
            val snap = tx.get(attRef)
            val currentStatus = reqSnap.getString("status").orEmpty().trim().uppercase(Locale.ROOT)
            if (!reqSnap.exists() || currentStatus != ApprovalStatus.PENDING.name) {
              return@runTransaction ApprovedAttendanceOutcome(
                status = ApprovalResolutionStatus.ALREADY_RESOLVED,
                resolvedByEmail = reqSnap.getString("resolvedByEmail").orEmpty(),
                resolvedByName = reqSnap.getString("resolvedByName").orEmpty(),
                existingStatusLabel = if (!reqSnap.exists()) {
                  "eliminada o ya procesada"
                } else {
                  ApprovalStatus.fromRaw(currentStatus).label
                },
              )
            }

            val existingManualTime = snap.getBoolean("manualTime") == true
            val effectiveManualTime = if (wt == AttendanceWorkType.CASA) {
              false
            } else {
              request.manualTime || type == ApprovalRequestType.MANUAL_ENTRY || existingManualTime
            }
            val existingTelegramEntryId = snap.getLong("telegramEntryMessageId") ?: 0L
            val existingTelegramExitId = snap.getLong("telegramExitMessageId") ?: 0L
            val targetUid = snap.getString("userId")?.takeIf { it.isNotBlank() }
              ?: if (targetEmail == actorEmail) uid else attendanceMemberKeyId(targetEmail)

            val resEntry: String
            val resLunch: String
            val resExit: String
            var resEntryLat = snap.getDouble("entryLat")
            var resEntryLon = snap.getDouble("entryLon")
            var resExitLat = snap.getDouble("exitLat")
            var resExitLon = snap.getDouble("exitLon")

            if (!snap.exists()) {
              resEntry = cleanEntry
              resLunch = cleanLunch
              resExit = cleanExit
              val isExitOnlyReq = cleanEntry.isBlank() && cleanExit.isNotBlank() && wt != AttendanceWorkType.CASA
              request.latitude?.let { lat ->
                request.longitude?.let { lon ->
                  if (isExitOnlyReq) {
                    resExitLat = lat
                    resExitLon = lon
                  } else {
                    resEntryLat = lat
                    resEntryLon = lon
                  }
                }
              }
              val attPayload = buildMap<String, Any> {
                put("ownerId", if (isStandalone) request.ownerId.ifBlank { project.ownerId.ifBlank { uid } } else project.ownerId.ifBlank { uid })
                put("userId", targetUid)
                put("userEmail", targetEmail)
                if (resolvedTargetCode.isNotBlank()) {
                  put("userCode", resolvedTargetCode)
                }
                put("userName", resolvedTargetName)
                put("markedByEmail", markerEmail)
                put("markedByName", markerName)
                put("markedAtMillis", nowMillis)
                put("approvedByEmail", actorEmail)
                put("approvedByName", actorName)
                put("projectId", project.id)
                put("projectCode", resolvedCode)
                put("projectName", resolvedPlaceName)
                put("workType", wt.name)
                if (cleanCustomId.isNotBlank()) {
                  put("customActivityId", cleanCustomId)
                }
                put("modality", resolvedModality.name)
                put("memberEmails", effectiveMembers)
                put("editorEmails", effectiveEditors)
                if (project.bodegueroEmails.isNotEmpty()) {
                  put("bodegueroEmails", project.bodegueroEmails)
                }
                if (project.supervisorEmails.isNotEmpty()) {
                  put("supervisorEmails", project.supervisorEmails)
                }
                if (effectiveAdmins.isNotEmpty()) {
                  put("adminEmails", effectiveAdmins)
                }
                if (isStandalone && project.adminTiers.isNotEmpty()) {
                  put("adminTiers", project.adminTiers)
                }
                put("dateKey", request.dateKey)
                put("displayDate", request.displayDate.take(20))
                put("monthKey", request.monthKey)
                put("entryTime", cleanEntry)
                put("lunchTime", cleanLunch)
                put("exitTime", cleanExit)
                request.latitude?.let { lat ->
                  request.longitude?.let { lon ->
                    if (isExitOnlyReq) {
                      put("exitLat", lat)
                      put("exitLon", lon)
                    } else {
                      put("entryLat", lat)
                      put("entryLon", lon)
                    }
                  }
                }
                put("holiday", resolvedHoliday)
                put("manualTime", effectiveManualTime)
                put("note", request.note.trim().take(150))
                put("createdAt", FieldValue.serverTimestamp())
                put("updatedAt", FieldValue.serverTimestamp())
              }
              tx.set(attRef, attPayload)
            } else {
              val attUpdates = mutableMapOf<String, Any>(
                "userName" to resolvedTargetName,
                "markedByEmail" to markerEmail,
                "markedByName" to markerName,
                "markedAtMillis" to nowMillis,
                "approvedByEmail" to actorEmail,
                "approvedByName" to actorName,
                "projectCode" to resolvedCode,
                "projectName" to resolvedPlaceName,
                "workType" to wt.name,
                "customActivityId" to cleanCustomId,
                "modality" to resolvedModality.name,
                "holiday" to resolvedHoliday,
                "manualTime" to effectiveManualTime,
                "updatedAt" to FieldValue.serverTimestamp(),
              )
              if (resolvedTargetCode.isNotBlank()) {
                attUpdates["userCode"] = resolvedTargetCode
              }
              if (wt == AttendanceWorkType.CASA) {
                resEntry = ""
                resLunch = ""
                resExit = ""
                attUpdates["entryTime"] = ""
                attUpdates["lunchTime"] = ""
                attUpdates["exitTime"] = ""
              } else {
                if (type == ApprovalRequestType.EDIT_ATTENDANCE) {
                  resEntry = cleanEntry
                  resLunch = cleanLunch
                  resExit = cleanExit
                  attUpdates["entryTime"] = cleanEntry
                  attUpdates["lunchTime"] = cleanLunch
                  attUpdates["exitTime"] = cleanExit
                } else {
                  resEntry = cleanEntry.ifBlank { snap.getString("entryTime").orEmpty() }
                  resLunch = cleanLunch.ifBlank { snap.getString("lunchTime").orEmpty() }
                  resExit = cleanExit.ifBlank { snap.getString("exitTime").orEmpty() }
                  if (cleanEntry.isNotBlank()) attUpdates["entryTime"] = cleanEntry
                  if (cleanLunch.isNotBlank()) attUpdates["lunchTime"] = cleanLunch
                  if (cleanExit.isNotBlank()) attUpdates["exitTime"] = cleanExit
                }
                request.latitude?.let { lat ->
                  request.longitude?.let { lon ->
                    if (cleanExit.isNotBlank()) {
                      resExitLat = lat
                      resExitLon = lon
                      attUpdates["exitLat"] = lat
                      attUpdates["exitLon"] = lon
                    } else {
                      resEntryLat = lat
                      resEntryLon = lon
                      attUpdates["entryLat"] = lat
                      attUpdates["entryLon"] = lon
                    }
                  }
                }
              }
              if (request.note.isNotBlank()) {
                attUpdates["note"] = request.note.trim().take(150)
              }
              tx.update(attRef, attUpdates)
            }
            tx.update(reqRef, approvalUpdates)

            val resultingRecord = AttendanceRecord(
              id = docId,
              ownerId = project.ownerId.ifBlank { uid },
              userId = targetUid,
              userEmail = targetEmail,
              userName = resolvedTargetName,
              markedByEmail = markerEmail,
              markedByName = markerName,
              markedAtMillis = nowMillis,
              approvedByEmail = actorEmail,
              approvedByName = actorName,
              projectId = project.id,
              projectCode = resolvedCode,
              projectName = resolvedPlaceName,
              customActivityId = cleanCustomId,
              workType = wt.name,
              modality = resolvedModality.name,
              memberEmails = effectiveMembers,
              editorEmails = effectiveEditors,
              bodegueroEmails = project.bodegueroEmails,
              supervisorEmails = project.supervisorEmails,
              adminEmails = effectiveAdmins,
              dateKey = request.dateKey,
              displayDate = request.displayDate.take(20),
              monthKey = request.monthKey,
              entryTime = resEntry,
              lunchTime = resLunch,
              exitTime = resExit,
              entryLat = resEntryLat,
              entryLon = resEntryLon,
              exitLat = resExitLat,
              exitLon = resExitLon,
              holiday = resolvedHoliday,
              manualTime = effectiveManualTime,
              telegramEntryMessageId = existingTelegramEntryId,
              telegramExitMessageId = existingTelegramExitId,
              note = request.note.trim().take(150).ifBlank { snap.getString("note").orEmpty() },
            )
            ApprovedAttendanceOutcome(upsertedRecords = listOf(resultingRecord))
            }.await()
          } ?: throw FirebaseFirestoreException(
            "Tiempo de espera agotado al sincronizar aprobación",
            FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
          )

          if (txOutcome.status == ApprovalResolutionStatus.RESOLVED && !isStandaloneAttendanceProjectId(project.id)) {
            val knownKeys = (project.memberEmails.map { it.trim().lowercase(Locale.ROOT) } +
              project.crewRoster.map { it.normalizedEmail }).toSet()
            if (targetEmail.isNotBlank() && targetEmail !in knownKeys) {
              runCatching {
                addCrewMembersToProjectRoster(project, listOf(CrewMember(email = targetEmail, displayName = resolvedTargetName)))
              }
            }
          }
          txOutcome
        }
      }

      Result.success(outcome)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun rejectAttendanceRequest(
    project: Project,
    request: AttendanceApprovalRequest,
    reason: String = "",
    knownWorkerProfiles: List<WorkerProfile> = emptyList(),
  ): Result<RejectAttendanceOutcome> {
    val uid = auth.currentUser?.uid
      ?: return Result.failure(IllegalStateException("Debes iniciar sesión con Google para continuar."))
    val path = "projects/${project.id}/approvalRequests/${request.id}"
    return try {
      val actorEmail = requireUserEmail()
      val actorName = resolveActorProfileName(actorEmail, project, knownWorkerProfiles)
      val isAdmin = project.isAdmin(actorEmail, uid)
      val isCorporateAdmin = isAdmin && project.adminTierForEmail(actorEmail) == AdminTier.CORPORATE
      require(!isCorporateAdmin) {
        "El Administrativo Corporativo no rechaza solicitudes; solo recibe confirmaciones de las suyas."
      }
      val isApproverAdmin = isAdmin && !isCorporateAdmin
      require(isApproverAdmin) {
        "Solo Administrativo Gold o Platinum puede gestionar esta solicitud."
      }
      require(request.id.isNotBlank()) { "Solicitud inválida." }
      val resolvedByRole = CollaboratorRole.ADMIN.name
      val reqRef = approvalsCollection(project.id).document(request.id)
      val updates = mapOf(
        "status" to ApprovalStatus.REJECTED.name,
        "resolvedByEmail" to actorEmail,
        "resolvedByName" to actorName,
        "resolvedByRole" to resolvedByRole,
        "resolutionNote" to reason.trim().take(150),
        "resolvedAtMillis" to System.currentTimeMillis(),
        "updatedAt" to FieldValue.serverTimestamp(),
      )

      val outcome = withTimeoutOrNull(5000L) {
        db.runTransaction { tx ->
          val reqSnap = tx.get(reqRef)
          val currentStatus = reqSnap.getString("status").orEmpty().trim().uppercase(Locale.ROOT)
          if (!reqSnap.exists() || currentStatus != ApprovalStatus.PENDING.name) {
            return@runTransaction RejectAttendanceOutcome(
              status = ApprovalResolutionStatus.ALREADY_RESOLVED,
              resolvedByEmail = reqSnap.getString("resolvedByEmail").orEmpty(),
              resolvedByName = reqSnap.getString("resolvedByName").orEmpty(),
              existingStatusLabel = if (!reqSnap.exists()) {
                "eliminada o ya procesada"
              } else {
                ApprovalStatus.fromRaw(currentStatus).label
              },
            )
          }
          tx.update(reqRef, updates)
          RejectAttendanceOutcome(status = ApprovalResolutionStatus.RESOLVED)
        }.await()
      } ?: throw FirebaseFirestoreException(
        "Tiempo de espera agotado al sincronizar rechazo",
        FirebaseFirestoreException.Code.DEADLINE_EXCEEDED,
      )
      Result.success(outcome)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun syncProjectSummaryIfNeeded(
    project: Project,
    tasks: List<ProjectTask>,
  ): Result<Unit> {
    val computed = computeProjectSummary(tasks, project.resolvedType)
    val needsSync =
      project.totalTasks != computed.totalTasks ||
        project.completedTasks != computed.completedTasks ||
        project.partialTasks != computed.partialTasks ||
        project.totalSteps != computed.totalSteps ||
        project.completedSteps != computed.completedSteps ||
        kotlin.math.abs(project.progressPercent - computed.progressPercent) > 0.05

    if (!needsSync) return Result.success(Unit)

    val path = "projects/${project.id}"
    return try {
      requireUserId()
      projectsCollection().document(project.id).update(summaryUpdateMap(computed)).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  private fun summaryUpdateMap(summary: ProjectSummaryMetrics): Map<String, Any> = mapOf(
    "totalTasks" to summary.totalTasks,
    "completedTasks" to summary.completedTasks,
    "partialTasks" to summary.partialTasks,
    "totalSteps" to summary.totalSteps,
    "completedSteps" to summary.completedSteps,
    "progressPercent" to summary.progressPercent,
    "updatedAt" to FieldValue.serverTimestamp(),
  )

  private fun userExpenseProfileDoc(uid: String) =
    db.collection("users").document(uid).collection("expenseProfile").document("default")

  private fun userExpenseReportsCollection(uid: String) =
    db.collection("users").document(uid).collection("expenseReports")

  private fun userExpenseReportPhotosCollection(uid: String, reportId: String) =
    userExpenseReportsCollection(uid).document(reportId).collection("photos")

  private fun expenseAuthorizationsCollection() =
    db.collection("expenseAuthorizations")

  private fun expenseAdvancesCollection() =
    db.collection("expenseAdvances")

  private fun expenseWalletsCollection() =
    db.collection("expenseWallets")

  private fun expenseWalletDoc(uid: String) =
    expenseWalletsCollection().document(uid)

  private fun expenseWalletTransactionsCollection(uid: String) =
    expenseWalletDoc(uid).collection("transactions")

  fun observeWorkspaceExpenseSettings(): Flow<WorkspaceExpenseSettings> = flow {
    val uid = auth.currentUser?.uid
    if (uid.isNullOrBlank()) {
      emit(WorkspaceExpenseSettings())
      return@flow
    }
    val path = "workspaceConfig/expenseSettings"
    emitAll(
      workspaceConfigCollection()
        .document("expenseSettings")
        .snapshots()
        .map { snapshot ->
          if (!snapshot.exists()) {
            WorkspaceExpenseSettings()
          } else {
            val rawByUser = snapshot.get("expenseEnabledByUser") as? Map<*, *>
            val parsedByUser = buildMap<String, Boolean> {
              rawByUser?.forEach { (k, v) ->
                val cleanEmail = (k as? String)?.trim()?.lowercase(Locale.ROOT).orEmpty()
                val flag = v as? Boolean
                if (cleanEmail.isNotBlank() && flag != null) {
                  put(cleanEmail, flag)
                }
              }
            }
            WorkspaceExpenseSettings(
              defaultRecipientEmail = snapshot.getString("defaultRecipientEmail").orEmpty().trim(),
              defaultCcEmails = snapshot.getString("defaultCcEmails").orEmpty().trim(),
              defaultSubjectPrefix = snapshot.getString("defaultSubjectPrefix").orEmpty().trim()
                .ifBlank { "Rendición de Gastos" },
              showDocNumberInForm = snapshot.getBoolean("showDocNumberInForm") ?: true,
              expenseSectionEnabled = snapshot.getBoolean("expenseSectionEnabled") ?: true,
              expenseEnabledByUser = parsedByUser,
              financeHeadEmail = snapshot.getString("financeHeadEmail").orEmpty().trim().lowercase(Locale.ROOT),
              accountingHeadEmail = snapshot.getString("accountingHeadEmail").orEmpty().trim().lowercase(Locale.ROOT),
              ownerHeadEmail = snapshot.getString("ownerHeadEmail").orEmpty().trim().lowercase(Locale.ROOT),
              updatedByEmail = snapshot.getString("updatedByEmail").orEmpty().trim(),
            )
          }
        }
        .catch { error ->
          logFlowError(error, OperationType.GET, path, uid)
          emit(WorkspaceExpenseSettings())
        }
    )
  }

  suspend fun updateWorkspaceExpenseSettings(
    settings: WorkspaceExpenseSettings,
    adminProjects: List<Project>,
  ): Result<WorkspaceExpenseSettings> {
    val path = "workspaceConfig/expenseSettings"
    return try {
      val uid = requireUserId()
      val actorEmail = requireUserEmail()
      val sourceProject = adminProjects.firstOrNull { proj ->
        !proj.deleted && (
          proj.ownerId == uid ||
            proj.ownerEmail.equals(actorEmail, ignoreCase = true) ||
            proj.adminTierForEmail(actorEmail) == AdminTier.PLATINUM
          )
      } ?: adminProjects.firstOrNull { !it.deleted }
        ?: return Result.failure(
          IllegalStateException("Solo Administrativo Platinum con proyecto activo puede guardar el correo por defecto.")
        )

      val cleanRecipient = settings.defaultRecipientEmail.trim().lowercase(Locale.ROOT).take(120)
      if (cleanRecipient.isNotEmpty() && (!cleanRecipient.contains("@") || cleanRecipient.any(Char::isWhitespace))) {
        return Result.failure(IllegalArgumentException("Ingresa un correo destinatario válido."))
      }
      val cleanFinanceHead = settings.financeHeadEmail.trim().lowercase(Locale.ROOT).take(120)
      if (cleanFinanceHead.isNotEmpty() && (!cleanFinanceHead.contains("@") || cleanFinanceHead.any(Char::isWhitespace))) {
        return Result.failure(IllegalArgumentException("Ingresa un correo válido para Jefa de Finanzas."))
      }
      val cleanAccountingHead = settings.accountingHeadEmail.trim().lowercase(Locale.ROOT).take(120)
      if (cleanAccountingHead.isNotEmpty() && (!cleanAccountingHead.contains("@") || cleanAccountingHead.any(Char::isWhitespace))) {
        return Result.failure(IllegalArgumentException("Ingresa un correo válido para Jefa de Contabilidad."))
      }
      val cleanOwnerHead = settings.ownerHeadEmail.trim().lowercase(Locale.ROOT).take(120)
      if (cleanOwnerHead.isNotEmpty() && (!cleanOwnerHead.contains("@") || cleanOwnerHead.any(Char::isWhitespace))) {
        return Result.failure(IllegalArgumentException("Ingresa un correo válido para Jefe / Dueño (Sección 5)."))
      }
      val cleanCc = settings.defaultCcEmails.trim().take(300)
      val cleanPrefix = settings.defaultSubjectPrefix.trim().take(80).ifBlank { "Rendición de Gastos" }
      val cleanByUser = settings.expenseEnabledByUser.entries
        .mapNotNull { (rawEmail, flag) ->
          val clean = rawEmail.trim().lowercase(Locale.ROOT)
          if (clean.isBlank()) null else clean to flag
        }
        .toMap()

      val docRef = workspaceConfigCollection().document("expenseSettings")
      val existing = getDocumentCacheFirstOrNull(docRef)
      if (existing?.exists() != true) {
        val payload = mapOf(
          "ownerId" to uid,
          "sourceProjectId" to sourceProject.id,
          "defaultRecipientEmail" to cleanRecipient,
          "defaultCcEmails" to cleanCc,
          "defaultSubjectPrefix" to cleanPrefix,
          "showDocNumberInForm" to settings.showDocNumberInForm,
          "expenseSectionEnabled" to settings.expenseSectionEnabled,
          "expenseEnabledByUser" to cleanByUser,
          "financeHeadEmail" to cleanFinanceHead,
          "accountingHeadEmail" to cleanAccountingHead,
          "ownerHeadEmail" to cleanOwnerHead,
          "updatedByEmail" to actorEmail.take(120),
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.set(payload).awaitQueued()
      } else {
        val updates = mapOf(
          "sourceProjectId" to sourceProject.id,
          "defaultRecipientEmail" to cleanRecipient,
          "defaultCcEmails" to cleanCc,
          "defaultSubjectPrefix" to cleanPrefix,
          "showDocNumberInForm" to settings.showDocNumberInForm,
          "expenseSectionEnabled" to settings.expenseSectionEnabled,
          "expenseEnabledByUser" to cleanByUser,
          "financeHeadEmail" to cleanFinanceHead,
          "accountingHeadEmail" to cleanAccountingHead,
          "ownerHeadEmail" to cleanOwnerHead,
          "updatedByEmail" to actorEmail.take(120),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.update(updates).awaitQueued()
      }
      Result.success(
        WorkspaceExpenseSettings(
          defaultRecipientEmail = cleanRecipient,
          defaultCcEmails = cleanCc,
          defaultSubjectPrefix = cleanPrefix,
          showDocNumberInForm = settings.showDocNumberInForm,
          expenseSectionEnabled = settings.expenseSectionEnabled,
          expenseEnabledByUser = cleanByUser,
          financeHeadEmail = cleanFinanceHead,
          accountingHeadEmail = cleanAccountingHead,
          ownerHeadEmail = cleanOwnerHead,
          updatedByEmail = actorEmail.take(120),
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  fun observeUserExpenseProfile(uid: String): Flow<UserExpenseProfile> = flow {
    val cleanUid = uid.trim()
    if (cleanUid.isBlank() || auth.currentUser?.uid != cleanUid) {
      emit(UserExpenseProfile())
      return@flow
    }
    val path = "users/$cleanUid/expenseProfile/default"
    emitAll(
      userExpenseProfileDoc(cleanUid)
        .snapshots()
        .map { snapshot ->
          if (!snapshot.exists()) {
            UserExpenseProfile(userId = cleanUid)
          } else {
            UserExpenseProfile(
              userId = cleanUid,
              workerName = snapshot.getString("workerName").orEmpty(),
              workerRut = snapshot.getString("workerRut").orEmpty(),
              workerRole = snapshot.getString("workerRole").orEmpty(),
              signatureDataUrl = snapshot.getString("signatureDataUrl").orEmpty(),
              updatedAtMillis = (snapshot.get("updatedAtMillis") as? Number)?.toLong() ?: 0L,
              createdAt = snapshot.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
              updatedAt = snapshot.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
            )
          }
        }
        .catch { error ->
          logFlowError(error, OperationType.GET, path, cleanUid)
          emit(UserExpenseProfile(userId = cleanUid))
        }
    )
  }

  suspend fun saveUserExpenseProfile(
    workerName: String,
    workerRut: String,
    workerRole: String,
    signatureDataUrl: String,
  ): Result<UserExpenseProfile> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val path = "users/$uid/expenseProfile/default"
    return try {
      val cleanName = workerName.trim().take(100)
      val cleanRut = workerRut.trim().take(30)
      val cleanRole = workerRole.trim().take(80)
      val cleanSig = signatureDataUrl.trim().take(350_000)
      val nowMs = System.currentTimeMillis()
      val docRef = userExpenseProfileDoc(uid)
      val existing = getDocumentCacheFirstOrNull(docRef)
      if (existing?.exists() != true) {
        val payload = mapOf(
          "userId" to uid,
          "workerName" to cleanName,
          "workerRut" to cleanRut,
          "workerRole" to cleanRole,
          "signatureDataUrl" to cleanSig,
          "updatedAtMillis" to nowMs,
          "createdAt" to FieldValue.serverTimestamp(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.set(payload).awaitQueued()
      } else {
        val updates = mapOf(
          "workerName" to cleanName,
          "workerRut" to cleanRut,
          "workerRole" to cleanRole,
          "signatureDataUrl" to cleanSig,
          "updatedAtMillis" to nowMs,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.update(updates).awaitQueued()
      }
      Result.success(
        UserExpenseProfile(
          userId = uid,
          workerName = cleanName,
          workerRut = cleanRut,
          workerRole = cleanRole,
          signatureDataUrl = cleanSig,
          updatedAtMillis = nowMs,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  fun observeUserExpenseReports(uid: String): Flow<List<ExpenseReport>> = flow {
    val cleanUid = uid.trim()
    if (cleanUid.isBlank() || auth.currentUser?.uid != cleanUid) {
      emit(emptyList())
      return@flow
    }
    val path = "users/$cleanUid/expenseReports"
    emitAll(
      userExpenseReportsCollection(cleanUid)
        .snapshots(MetadataChanges.INCLUDE)
        .map { snapshot ->
          snapshot.documents.mapNotNull { doc ->
            runCatching {
              @Suppress("UNCHECKED_CAST")
              val rawItems = (doc.get("items") as? List<*>) ?: emptyList<Any>()
              val parsedItems = rawItems.mapNotNull { entry ->
                val map = entry as? Map<*, *> ?: return@mapNotNull null
                ExpenseReportItem(
                  id = (map["id"] as? String).orEmpty().ifBlank { UUID.randomUUID().toString().take(12) },
                  date = (map["date"] as? String).orEmpty(),
                  docType = ExpenseDocumentType.fromRaw((map["docType"] as? String).orEmpty()).label,
                  docNumber = (map["docNumber"] as? String).orEmpty(),
                  vendor = (map["vendor"] as? String).orEmpty(),
                  category = ExpenseCategory.fromRaw((map["category"] as? String).orEmpty()).label,
                  description = (map["description"] as? String).orEmpty(),
                  amount = (map["amount"] as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
                  hasReceipt = (map["hasReceipt"] as? Boolean) ?: true,
                  isSwornDeclaration = (map["isSwornDeclaration"] as? Boolean) ?: !((map["hasReceipt"] as? Boolean) ?: true),
                )
              }
              ExpenseReport(
                id = doc.id,
                userId = doc.getString("userId").orEmpty().ifBlank { cleanUid },
                userEmail = doc.getString("userEmail").orEmpty(),
                workerName = doc.getString("workerName").orEmpty(),
                workerRut = doc.getString("workerRut").orEmpty(),
                workerRole = doc.getString("workerRole").orEmpty(),
                projectId = doc.getString("projectId").orEmpty(),
                projectName = doc.getString("projectName").orEmpty(),
                periodFrom = doc.getString("periodFrom").orEmpty(),
                periodTo = doc.getString("periodTo").orEmpty(),
                submissionDate = doc.getString("submissionDate").orEmpty(),
                advanceAmount = (doc.get("advanceAmount") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
                items = parsedItems,
                includeSignature = doc.getBoolean("includeSignature") ?: true,
                totalAmount = (doc.get("totalAmount") as? Number)?.toDouble()?.coerceAtLeast(0.0)
                  ?: parsedItems.sumOf { it.amount },
                itemCount = (doc.get("itemCount") as? Number)?.toInt() ?: parsedItems.size,
                status = ExpenseReportStatus.fromRaw(doc.getString("status").orEmpty()).name,
                sentToEmail = doc.getString("sentToEmail").orEmpty(),
                sentAtMillis = (doc.get("sentAtMillis") as? Number)?.toLong() ?: 0L,
                authorizationId = doc.getString("authorizationId").orEmpty(),
                approverEmail = doc.getString("approverEmail").orEmpty(),
                rendicionNumber = doc.getString("rendicionNumber").orEmpty().trim(),
                createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                hasPendingWrites = doc.metadata.hasPendingWrites(),
              )
            }.getOrNull()
          }.sortedByDescending { rep ->
            rep.updatedAt?.toDate()?.time ?: rep.sentAtMillis
          }
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, cleanUid)
          emit(emptyList())
        }
    )
  }

  suspend fun saveExpenseReport(report: ExpenseReport): Result<String> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
    val docId = report.id.trim().take(128).ifBlank { "exp_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}" }
    val path = "users/$uid/expenseReports/$docId"
    return try {
      val cleanItems = report.items.take(100)
      val cleanPeriodFrom = sanitizeIsoDateKey(report.periodFrom)
      val cleanPeriodTo = sanitizeIsoDateKey(report.periodTo)
      if (cleanItems.any { isExpenseItemFutureMonth(it.date, cleanPeriodFrom, cleanPeriodTo) }) {
        return Result.failure(
          IllegalArgumentException("No puedes guardar boletas de meses posteriores al mes de la rendición."),
        )
      }
      val total = cleanItems.sumOf { it.amount.coerceIn(0.0, 1_000_000_000.0) }
      val advance = report.advanceAmount.coerceIn(0.0, 1_000_000_000.0)
      val docRef = userExpenseReportsCollection(uid).document(docId)
      val existing = if (report.id.isNotBlank()) getDocumentCacheFirstOrNull(docRef) else null
      val preservedRen = report.rendicionNumber.trim().ifBlank {
        existing?.getString("rendicionNumber")?.trim().orEmpty()
      }

      val baseFields = mapOf(
        "userId" to uid,
        "userEmail" to actorEmail.take(120),
        "workerName" to report.workerName.trim().take(100),
        "workerRut" to report.workerRut.trim().take(30),
        "workerRole" to report.workerRole.trim().take(80),
        "projectId" to report.projectId.trim().take(128),
        "projectName" to report.projectName.trim().take(120),
        "periodFrom" to cleanPeriodFrom,
        "periodTo" to cleanPeriodTo,
        "submissionDate" to sanitizeIsoDateKey(report.submissionDate),
        "advanceAmount" to advance,
        "items" to cleanItems.map { it.toMap() },
        "includeSignature" to report.includeSignature,
        "totalAmount" to total,
        "itemCount" to cleanItems.size,
        "status" to report.resolvedStatus.name,
        "sentToEmail" to report.sentToEmail.trim().take(120),
        "sentAtMillis" to report.sentAtMillis.coerceAtLeast(0L),
        "authorizationId" to report.authorizationId.trim().take(128),
        "approverEmail" to report.approverEmail.trim().lowercase(Locale.ROOT).take(120),
        "rendicionNumber" to preservedRen.take(40),
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      if (existing?.exists() != true) {
        docRef.set(baseFields + ("createdAt" to FieldValue.serverTimestamp())).awaitQueued()
      } else {
        docRef.update(baseFields).awaitQueued()
      }
      Result.success(docId)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteExpenseReport(reportId: String): Result<Unit> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val cleanId = reportId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("ID de rendición inválido."))
    val path = "users/$uid/expenseReports/$cleanId"
    return try {
      runCatching {
        val photosSnap = userExpenseReportPhotosCollection(uid, cleanId).get().await()
        photosSnap.documents.forEach { d -> d.reference.delete().awaitQueued() }
      }
      userExpenseReportsCollection(uid).document(cleanId).delete().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun saveExpenseReceiptPhotoToCloud(
    reportId: String,
    photo: ExpenseReceiptPhoto,
    imageBase64: String,
  ): Result<Unit> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val cleanReportId = reportId.trim().take(128)
    val cleanPhotoId = photo.id.trim().take(128)
    if (cleanReportId.isBlank() || cleanPhotoId.isBlank()) {
      return Result.failure(IllegalArgumentException("Identificador de foto o rendición inválido."))
    }
    if (imageBase64.length !in 20..800_000) {
      return Result.failure(IllegalArgumentException("La imagen comprimida excede el límite permitido."))
    }
    val path = "users/$uid/expenseReports/$cleanReportId/photos/$cleanPhotoId"
    return try {
      val docRef = userExpenseReportPhotosCollection(uid, cleanReportId).document(cleanPhotoId)
      val existing = getDocumentCacheFirstOrNull(docRef)
      if (existing?.exists() == true) {
        docRef.update(
          mapOf(
            "id" to cleanPhotoId,
            "reportId" to cleanReportId,
            "itemNumber" to photo.itemNumber.coerceIn(1, 999),
            "fileName" to photo.fileName.trim().ifBlank { "Comprobante_N${photo.itemNumber}.jpg" }.take(180),
            "imageBase64" to imageBase64,
            "capturedAtMillis" to photo.capturedAtMillis.coerceAtLeast(0L),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      } else {
        docRef.set(
          mapOf(
            "id" to cleanPhotoId,
            "reportId" to cleanReportId,
            "itemNumber" to photo.itemNumber.coerceIn(1, 999),
            "fileName" to photo.fileName.trim().ifBlank { "Comprobante_N${photo.itemNumber}.jpg" }.take(180),
            "imageBase64" to imageBase64,
            "capturedAtMillis" to photo.capturedAtMillis.coerceAtLeast(0L),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteExpenseReceiptPhotoFromCloud(
    reportId: String,
    photoId: String,
  ): Result<Unit> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val cleanReportId = reportId.trim().take(128)
    val cleanPhotoId = photoId.trim().take(128)
    if (cleanReportId.isBlank() || cleanPhotoId.isBlank()) return Result.success(Unit)
    val path = "users/$uid/expenseReports/$cleanReportId/photos/$cleanPhotoId"
    return try {
      userExpenseReportPhotosCollection(uid, cleanReportId).document(cleanPhotoId).delete().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  suspend fun fetchExpenseReceiptPhotosFromCloud(
    reportId: String,
    ownerUid: String = "",
  ): Result<List<CloudExpenseReceiptPhoto>> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val cleanOwner = ownerUid.trim()
    if (cleanOwner.isNotBlank() && cleanOwner != uid) {
      return Result.success(emptyList())
    }
    val cleanReportId = reportId.trim().take(128)
    if (cleanReportId.isBlank()) return Result.success(emptyList())
    val path = "users/$uid/expenseReports/$cleanReportId/photos"
    return try {
      val colRef = userExpenseReportPhotosCollection(uid, cleanReportId)
      val snap = runCatching { colRef.get().await() }.getOrNull()
        ?: runCatching { colRef.get(com.google.firebase.firestore.Source.CACHE).await() }.getOrNull()
      val items = (snap?.documents ?: emptyList()).mapNotNull { doc ->
        val b64 = doc.getString("imageBase64").orEmpty()
        if (b64.length < 20) return@mapNotNull null
        CloudExpenseReceiptPhoto(
          id = doc.getString("id").orEmpty().ifBlank { doc.id },
          reportId = doc.getString("reportId").orEmpty().ifBlank { cleanReportId },
          itemNumber = (doc.get("itemNumber") as? Number)?.toInt()?.coerceIn(1, 999) ?: 1,
          fileName = doc.getString("fileName").orEmpty().ifBlank { "Comprobante.jpg" },
          imageBase64 = b64,
          capturedAtMillis = (doc.get("capturedAtMillis") as? Number)?.toLong() ?: 0L,
        )
      }.sortedWith(compareBy<CloudExpenseReceiptPhoto> { it.itemNumber }.thenBy { it.capturedAtMillis })
      Result.success(items)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.LIST, path)
      Result.failure(e)
    }
  }

  private fun parseExpenseAuthorizationSnapshot(doc: DocumentSnapshot): ExpenseAuthorizationRequest? =
    runCatching {
      @Suppress("UNCHECKED_CAST")
      val rawItems = (doc.get("items") as? List<*>) ?: emptyList<Any>()
      val parsedItems = rawItems.mapNotNull { entry ->
        val map = entry as? Map<*, *> ?: return@mapNotNull null
        ExpenseReportItem(
          id = (map["id"] as? String).orEmpty().ifBlank { UUID.randomUUID().toString().take(12) },
          date = (map["date"] as? String).orEmpty(),
          docType = ExpenseDocumentType.fromRaw((map["docType"] as? String).orEmpty()).label,
          docNumber = (map["docNumber"] as? String).orEmpty(),
          vendor = (map["vendor"] as? String).orEmpty(),
          category = ExpenseCategory.fromRaw((map["category"] as? String).orEmpty()).label,
          description = (map["description"] as? String).orEmpty(),
          amount = (map["amount"] as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
          hasReceipt = (map["hasReceipt"] as? Boolean) ?: true,
          isSwornDeclaration = (map["isSwornDeclaration"] as? Boolean) ?: !((map["hasReceipt"] as? Boolean) ?: true),
        )
      }
      ExpenseAuthorizationRequest(
        id = doc.id,
        reportId = doc.getString("reportId").orEmpty(),
        requesterUid = doc.getString("requesterUid").orEmpty(),
        requesterEmail = doc.getString("requesterEmail").orEmpty(),
        requesterName = doc.getString("requesterName").orEmpty(),
        requesterRole = doc.getString("requesterRole").orEmpty(),
        projectId = doc.getString("projectId").orEmpty(),
        projectName = doc.getString("projectName").orEmpty(),
        periodFrom = doc.getString("periodFrom").orEmpty(),
        periodTo = doc.getString("periodTo").orEmpty(),
        submissionDate = doc.getString("submissionDate").orEmpty(),
        totalAmount = (doc.get("totalAmount") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
        advanceAmountSnapshot = (doc.get("advanceAmountSnapshot") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
        itemCount = (doc.get("itemCount") as? Number)?.toInt() ?: parsedItems.size,
        items = parsedItems,
        approverEmail = doc.getString("approverEmail").orEmpty(),
        approverUid = doc.getString("approverUid").orEmpty(),
        approverName = doc.getString("approverName").orEmpty(),
        approverRole = doc.getString("approverRole").orEmpty(),
        status = ExpenseAuthorizationStatus.fromRaw(doc.getString("status").orEmpty()).name,
        approverSignatureDataUrl = doc.getString("approverSignatureDataUrl").orEmpty(),
        resolvedDateIso = doc.getString("resolvedDateIso").orEmpty(),
        resolutionComment = doc.getString("resolutionComment").orEmpty(),
        requestedAtMillis = (doc.get("requestedAtMillis") as? Number)?.toLong() ?: 0L,
        resolvedAtMillis = (doc.get("resolvedAtMillis") as? Number)?.toLong() ?: 0L,
        walletDebited = doc.getBoolean("walletDebited") ?: false,
        debitedAmount = (doc.get("debitedAmount") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
        rendicionNumber = doc.getString("rendicionNumber").orEmpty().trim(),
        accountingStatus = doc.getString("accountingStatus").orEmpty().trim(),
        accountingHeadEmail = doc.getString("accountingHeadEmail").orEmpty().trim().lowercase(Locale.ROOT),
        accountingHeadName = doc.getString("accountingHeadName").orEmpty(),
        accountingSignatureDataUrl = doc.getString("accountingSignatureDataUrl").orEmpty(),
        accountingResolvedDateIso = doc.getString("accountingResolvedDateIso").orEmpty(),
        accountingComment = doc.getString("accountingComment").orEmpty(),
        accountingApprovedAtMillis = (doc.get("accountingApprovedAtMillis") as? Number)?.toLong() ?: 0L,
        financeStatus = doc.getString("financeStatus").orEmpty().trim(),
        financeHeadEmail = doc.getString("financeHeadEmail").orEmpty().trim().lowercase(Locale.ROOT),
        financeHeadName = doc.getString("financeHeadName").orEmpty(),
        financeSignatureDataUrl = doc.getString("financeSignatureDataUrl").orEmpty(),
        financeResolvedDateIso = doc.getString("financeResolvedDateIso").orEmpty(),
        financeComment = doc.getString("financeComment").orEmpty(),
        financeApprovedAtMillis = (doc.get("financeApprovedAtMillis") as? Number)?.toLong() ?: 0L,
        settlementType = doc.getString("settlementType").orEmpty().trim(),
        settlementAmount = (doc.get("settlementAmount") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
        reimbursementReceiptDataUrl = doc.getString("reimbursementReceiptDataUrl").orEmpty(),
        reimbursementAmount = (doc.get("reimbursementAmount") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
        reimbursementDateIso = doc.getString("reimbursementDateIso").orEmpty(),
        returnStatus = doc.getString("returnStatus").orEmpty().trim(),
        returnWorkerSignatureDataUrl = doc.getString("returnWorkerSignatureDataUrl").orEmpty(),
        returnReceiptDataUrl = doc.getString("returnReceiptDataUrl").orEmpty(),
        returnSubmittedAtMillis = (doc.get("returnSubmittedAtMillis") as? Number)?.toLong() ?: 0L,
        returnComment = doc.getString("returnComment").orEmpty(),
        accountingArchiveStatus = doc.getString("accountingArchiveStatus").orEmpty().trim(),
        accountingArchivedAtMillis = (doc.get("accountingArchivedAtMillis") as? Number)?.toLong() ?: 0L,
        accountingArchiveComment = doc.getString("accountingArchiveComment").orEmpty(),
        createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        hasPendingWrites = doc.metadata.hasPendingWrites(),
      )
    }.getOrNull()

  fun observeExpenseAuthorizations(
    uid: String,
    email: String,
    includeAccountingTray: Boolean = false,
    includeFullTray: Boolean = false,
  ): Flow<List<ExpenseAuthorizationRequest>> {
    val cleanUid = uid.trim()
    val cleanEmail = email.trim().lowercase(Locale.ROOT)
    if (cleanUid.isBlank() || cleanEmail.isBlank() || auth.currentUser?.uid != cleanUid) {
      return flow { emit(emptyList()) }
    }
    val sentFlow = expenseAuthorizationsCollection()
      .whereEqualTo("requesterUid", cleanUid)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snap -> snap.documents.mapNotNull(::parseExpenseAuthorizationSnapshot) }
      .catch { error ->
        logFlowError(error, OperationType.LIST, "expenseAuthorizations(sent)", cleanUid)
        emit(emptyList())
      }

    val incomingFlow = expenseAuthorizationsCollection()
      .whereEqualTo("approverEmail", cleanEmail)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snap -> snap.documents.mapNotNull(::parseExpenseAuthorizationSnapshot) }
      .catch { error ->
        logFlowError(error, OperationType.LIST, "expenseAuthorizations(incoming)", cleanUid)
        emit(emptyList())
      }

    val accountingFlow = if (includeAccountingTray || includeFullTray) {
      expenseAuthorizationsCollection()
        .snapshots(MetadataChanges.INCLUDE)
        .map { snap -> snap.documents.mapNotNull(::parseExpenseAuthorizationSnapshot) }
        .catch { error ->
          logFlowError(error, OperationType.LIST, "expenseAuthorizations(accounting)", cleanUid)
          emit(emptyList())
        }
    } else {
      flow { emit(emptyList()) }
    }

    return combine(sentFlow, incomingFlow, accountingFlow) { sent, incoming, accounting ->
      deduplicateExpenseAuthorizations(accounting + incoming + sent)
    }
  }

  private fun isValidProofDataUrl(raw: String): Boolean {
    val s = raw.trim()
    return s.length in 41..800_000 && (
      s.startsWith("data:image/png;base64,", ignoreCase = true) ||
        s.startsWith("data:image/jpeg;base64,", ignoreCase = true) ||
        s.startsWith("data:image/jpg;base64,", ignoreCase = true)
      )
  }

  suspend fun sendExpenseAuthorizationRequest(
    report: ExpenseReport,
    approverEmail: String,
    approverName: String,
    approverRole: String,
    photoCount: Int? = null,
  ): Result<ExpenseAuthorizationRequest> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val targetEmail = approverEmail.trim().lowercase(Locale.ROOT)
    if (!targetEmail.contains("@")) {
      return Result.failure(IllegalArgumentException("Selecciona un superior válido con correo."))
    }
    if (targetEmail == actorEmail) {
      return Result.failure(IllegalArgumentException("No puedes seleccionarte a ti mismo para autorizar."))
    }
    val cleanItems = report.items.take(100)
    if (cleanItems.isEmpty()) {
      return Result.failure(IllegalArgumentException("Agrega al menos un gasto antes de enviar la rendición."))
    }
    val cleanPeriodFrom = sanitizeIsoDateKey(report.periodFrom)
    val cleanPeriodTo = sanitizeIsoDateKey(report.periodTo)
    if (cleanItems.any { isExpenseItemFutureMonth(it.date, cleanPeriodFrom, cleanPeriodTo) }) {
      return Result.failure(
        IllegalArgumentException("No puedes incluir boletas de meses posteriores al mes de la rendición."),
      )
    }
    if (photoCount != null && photoCount < cleanItems.size) {
      return Result.failure(
        IllegalArgumentException(
          "Debes adjuntar una imagen de respaldo por cada ítem de gasto ($photoCount/${cleanItems.size}).",
        ),
      )
    }

    val savedReportId = if (report.id.isNotBlank()) {
      report.id.trim().take(128)
    } else {
      val saveRes = saveExpenseReport(report.copy(approverEmail = targetEmail))
      saveRes.getOrElse { return Result.failure(it) }
    }

    val authId = "expauth_${savedReportId.take(80)}"
    val path = "expenseAuthorizations/$authId"
    return try {
      val legacyDocs = runCatching {
        expenseAuthorizationsCollection()
          .whereEqualTo("requesterUid", uid)
          .whereEqualTo("reportId", savedReportId)
          .get()
          .await()
          .documents
      }.getOrDefault(emptyList())
      if (legacyDocs.any { d ->
          d.getBoolean("walletDebited") == true ||
            d.getString("financeStatus").orEmpty().equals("APROBADA_FINANZAS", ignoreCase = true)
        }
      ) {
        return Result.failure(IllegalStateException("Esta rendición ya fue aprobada por Finanzas y no requiere reenvío."))
      }
      legacyDocs.filter { it.id != authId }.forEach { legacyDoc ->
        runCatching { legacyDoc.reference.delete().awaitQueued() }
      }

      val docRef = expenseAuthorizationsCollection().document(authId)
      val total = cleanItems.sumOf { it.amount.coerceIn(0.0, 1_000_000_000.0) }
      val advanceSnap = report.advanceAmount.coerceIn(0.0, 1_000_000_000.0)
      val nowMs = System.currentTimeMillis()
      val cleanSubDate = sanitizeIsoDateKey(report.submissionDate)
      val yearNum = resolveRendicionYearFromIso(cleanPeriodFrom.ifBlank { cleanSubDate.ifBlank { currentTodayDateKey() } })
      var assignedNumber = ""

      db.runTransaction { tx ->
        val existingMainSnap = tx.get(docRef)
        val existsAuth = existingMainSnap.exists()
        if (existsAuth) {
          val finSt = existingMainSnap.getString("financeStatus").orEmpty().uppercase(Locale.ROOT)
          val debited = existingMainSnap.getBoolean("walletDebited") == true
          if (finSt == "APROBADA_FINANZAS" || debited) {
            throw IllegalStateException("Esta rendición ya fue aprobada por Finanzas y no requiere reenvío.")
          }
          val supSt = existingMainSnap.getString("status").orEmpty().uppercase(Locale.ROOT)
          val accSt = existingMainSnap.getString("accountingStatus").orEmpty().uppercase(Locale.ROOT)
          val canResubmit = supSt in setOf("PENDIENTE", "OBSERVADA", "RECHAZADA") ||
            accSt in setOf("OBSERVADA_CONTABILIDAD", "RECHAZADA_CONTABILIDAD") ||
            finSt in setOf("OBSERVADA_FINANZAS", "RECHAZADA_FINANZAS")
          if (supSt == "APROBADA" && !canResubmit) {
            throw IllegalStateException("Esta rendición ya está aprobada en curso y no requiere reenvío.")
          }
        }

        val existingRen = if (existsAuth) {
          existingMainSnap.getString("rendicionNumber").orEmpty().trim()
        } else {
          ""
        }.ifBlank { report.rendicionNumber.trim() }

        val counterRef = db.collection("expenseCounters").document("rendicion_$yearNum")
        if (existingRen.isNotBlank()) {
          assignedNumber = existingRen
        } else {
          val counterSnap = tx.get(counterRef)
          val prevSeq = if (counterSnap.exists()) {
            ((counterSnap.get("lastSequence") as? Number)?.toInt() ?: 0).coerceAtLeast(0)
          } else {
            0
          }
          val nextSeq = prevSeq + 1
          assignedNumber = formatRendicionNumber(yearNum, nextSeq)
          if (counterSnap.exists()) {
            tx.update(
              counterRef,
              mapOf(
                "year" to yearNum,
                "lastSequence" to nextSeq,
                "lastRendicionNumber" to assignedNumber,
                "lastAuthId" to authId,
                "updatedByEmail" to actorEmail.take(120),
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          } else {
            tx.set(
              counterRef,
              mapOf(
                "year" to yearNum,
                "lastSequence" to nextSeq,
                "lastRendicionNumber" to assignedNumber,
                "lastAuthId" to authId,
                "updatedByEmail" to actorEmail.take(120),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
              ),
            )
          }
        }

        val baseFields = mapOf(
          "reportId" to savedReportId,
          "requesterUid" to uid,
          "requesterEmail" to actorEmail.take(120),
          "requesterName" to report.workerName.trim().take(100),
          "requesterRole" to report.workerRole.trim().take(80),
          "projectId" to report.projectId.trim().take(128),
          "projectName" to report.projectName.trim().take(120),
          "periodFrom" to cleanPeriodFrom,
          "periodTo" to cleanPeriodTo,
          "submissionDate" to cleanSubDate,
          "totalAmount" to total,
          "advanceAmountSnapshot" to advanceSnap,
          "itemCount" to cleanItems.size,
          "items" to cleanItems.map { it.toMap() },
          "approverEmail" to targetEmail.take(120),
          "approverUid" to "",
          "approverName" to approverName.trim().take(100),
          "approverRole" to approverRole.trim().take(80),
          "status" to ExpenseAuthorizationStatus.PENDIENTE.name,
          "approverSignatureDataUrl" to "",
          "resolvedDateIso" to "",
          "resolutionComment" to "",
          "requestedAtMillis" to nowMs,
          "resolvedAtMillis" to 0L,
          "walletDebited" to false,
          "debitedAmount" to 0.0,
          "rendicionNumber" to assignedNumber,
          "accountingStatus" to "",
          "accountingSignatureDataUrl" to "",
          "financeStatus" to "",
          "financeSignatureDataUrl" to "",
          "settlementType" to "",
          "settlementAmount" to 0.0,
          "reimbursementReceiptDataUrl" to "",
          "reimbursementAmount" to 0.0,
          "reimbursementDateIso" to "",
          "returnStatus" to "",
          "returnWorkerSignatureDataUrl" to "",
          "returnReceiptDataUrl" to "",
          "returnSubmittedAtMillis" to 0L,
          "returnComment" to "",
          "accountingArchiveStatus" to "",
          "accountingArchivedAtMillis" to 0L,
          "accountingArchiveComment" to "",
          "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (existsAuth) {
          tx.update(docRef, baseFields)
        } else {
          tx.set(docRef, baseFields + ("createdAt" to FieldValue.serverTimestamp()))
        }
      }.await()

      val reportDocRef = userExpenseReportsCollection(uid).document(savedReportId)
      val repExisting = getDocumentCacheFirstOrNull(reportDocRef)
      if (repExisting?.exists() == true) {
        reportDocRef.update(
          mapOf(
            "authorizationId" to authId,
            "approverEmail" to targetEmail.take(120),
            "rendicionNumber" to assignedNumber,
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      }
      Result.success(
        ExpenseAuthorizationRequest(
          id = authId,
          reportId = savedReportId,
          requesterUid = uid,
          requesterEmail = actorEmail,
          requesterName = report.workerName.trim(),
          requesterRole = report.workerRole.trim(),
          projectId = report.projectId.trim(),
          projectName = report.projectName.trim(),
          periodFrom = cleanPeriodFrom,
          periodTo = cleanPeriodTo,
          submissionDate = cleanSubDate,
          totalAmount = total,
          advanceAmountSnapshot = advanceSnap,
          itemCount = cleanItems.size,
          items = cleanItems,
          approverEmail = targetEmail,
          approverName = approverName.trim(),
          approverRole = approverRole.trim(),
          status = ExpenseAuthorizationStatus.PENDIENTE.name,
          rendicionNumber = assignedNumber,
          requestedAtMillis = nowMs,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  // Stage 2: Supervisor V°B° (NO debits wallet — ADM-PR-02 passes to Contabilidad Stage 5)
  suspend fun resolveExpenseAuthorization(
    authorizationId: String,
    status: ExpenseAuthorizationStatus,
    approverSignatureDataUrl: String,
    resolutionComment: String,
    approverName: String,
    approverRole: String,
  ): Result<Unit> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanId = authorizationId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Solicitud inválida."))
    if (status == ExpenseAuthorizationStatus.PENDIENTE) {
      return Result.failure(IllegalArgumentException("Selecciona Aprobada, Observada o Rechazada."))
    }
    val cleanSig = approverSignatureDataUrl.trim().take(350_000)
    if (!cleanSig.startsWith("data:image/png;base64,") || cleanSig.length <= 40) {
      return Result.failure(IllegalArgumentException("Se requiere la firma del superior para autorizar."))
    }
    val cleanComment = resolutionComment.trim().take(400)
    if ((status == ExpenseAuthorizationStatus.OBSERVADA || status == ExpenseAuthorizationStatus.RECHAZADA) &&
      cleanComment.isBlank()
    ) {
      return Result.failure(IllegalArgumentException("Ingresa un comentario al observar o rechazar."))
    }

    val path = "expenseAuthorizations/$cleanId"
    return try {
      val docRef = expenseAuthorizationsCollection().document(cleanId)
      val snap = getDocumentCacheFirstOrNull(docRef)
        ?: return Result.failure(IllegalStateException("La solicitud de rendición ya no existe."))
      val existingApprover = snap.getString("approverEmail")?.trim()?.lowercase(Locale.ROOT).orEmpty()
      if (existingApprover.isNotBlank() && existingApprover != actorEmail) {
        return Result.failure(IllegalStateException("Solo el superior asignado puede firmar esta autorización."))
      }
      if (snap.getString("financeStatus").orEmpty().equals("APROBADA_FINANZAS", ignoreCase = true)) {
        return Result.failure(IllegalStateException("Esta rendición ya fue aprobada por Finanzas."))
      }

      val todayIso = currentTodayDateKey()
      val nowMs = System.currentTimeMillis()
      val updates = mapOf(
        "approverUid" to uid,
        "approverName" to approverName.trim().take(100),
        "approverRole" to approverRole.trim().take(80),
        "status" to status.name,
        "accountingStatus" to if (status == ExpenseAuthorizationStatus.APROBADA) "PENDIENTE_CONTABILIDAD" else "",
        "financeStatus" to "",
        "approverSignatureDataUrl" to cleanSig,
        "resolvedDateIso" to todayIso,
        "resolutionComment" to cleanComment,
        "resolvedAtMillis" to nowMs,
        "walletDebited" to false,
        "debitedAmount" to 0.0,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      docRef.update(updates).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  // Stage 5: Contabilidad validates documents & Declaraciones Juradas + 3ra firma -> Stage 6 Finanzas
  suspend fun finalizeExpenseAuthorizationAsAccounting(
    authorizationId: String,
    approve: Boolean,
    accountingHeadName: String = "",
    accountingSignatureDataUrl: String = "",
    comment: String = "",
    observeOnly: Boolean = false,
  ): Result<String> {
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanId = authorizationId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Rendición inválida."))
    val cleanName = accountingHeadName.trim().ifBlank { actorEmail }.take(100)
    val cleanComment = comment.trim().take(400)
    val cleanSig = accountingSignatureDataUrl.trim().take(350_000)
    if (approve && (!cleanSig.startsWith("data:image/png;base64,") || cleanSig.length <= 40)) {
      return Result.failure(IllegalArgumentException("Se requiere la 3ra firma de Contabilidad para dar conformidad."))
    }
    val todayIso = currentTodayDateKey()
    val nowMs = System.currentTimeMillis()
    val authRef = expenseAuthorizationsCollection().document(cleanId)
    val path = "expenseAuthorizations/$cleanId"

    return try {
      if (!approve) {
        if (cleanComment.isBlank()) {
          return Result.failure(IllegalArgumentException("Ingresa un motivo u observación para Contabilidad."))
        }
        val targetStatus = if (observeOnly) "OBSERVADA_CONTABILIDAD" else "RECHAZADA_CONTABILIDAD"
        authRef.update(
          mapOf(
            "accountingStatus" to targetStatus,
            "accountingHeadEmail" to actorEmail.take(120),
            "accountingHeadName" to cleanName,
            "accountingSignatureDataUrl" to "",
            "accountingResolvedDateIso" to todayIso,
            "accountingComment" to cleanComment,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).awaitQueued()
        return Result.success("")
      }

      var assignedNumber = ""
      db.runTransaction { tx ->
        val authSnap = tx.get(authRef)
        if (!authSnap.exists()) {
          throw IllegalStateException("La rendición ya no existe.")
        }
        val curStatus = ExpenseAuthorizationStatus.fromRaw(authSnap.getString("status").orEmpty())
        if (curStatus != ExpenseAuthorizationStatus.APROBADA) {
          throw IllegalStateException("La rendición debe estar aprobada por Supervisor antes de validarse en Contabilidad.")
        }
        val existingNumber = authSnap.getString("rendicionNumber").orEmpty().trim()
        if (existingNumber.isNotBlank()) {
          assignedNumber = existingNumber
          tx.update(
            authRef,
            mapOf(
              "accountingStatus" to "CONFORME_CONTABILIDAD",
              "financeStatus" to authSnap.getString("financeStatus").orEmpty().ifBlank { "PENDIENTE_FINANZAS" },
              "accountingHeadEmail" to actorEmail.take(120),
              "accountingHeadName" to cleanName,
              "accountingSignatureDataUrl" to cleanSig,
              "accountingResolvedDateIso" to todayIso,
              "accountingComment" to cleanComment,
              "accountingApprovedAtMillis" to nowMs,
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
          return@runTransaction
        }

        val yearNum = resolveRendicionYearFromIso(todayIso)
        val counterRef = db.collection("expenseCounters").document("rendicion_$yearNum")
        val counterSnap = tx.get(counterRef)
        val prevSeq = if (counterSnap.exists()) {
          ((counterSnap.get("lastSequence") as? Number)?.toInt() ?: 0).coerceAtLeast(0)
        } else {
          0
        }
        val nextSeq = prevSeq + 1
        assignedNumber = formatRendicionNumber(yearNum, nextSeq)

        if (counterSnap.exists()) {
          tx.update(
            counterRef,
            mapOf(
              "year" to yearNum,
              "lastSequence" to nextSeq,
              "lastRendicionNumber" to assignedNumber,
              "lastAuthId" to cleanId,
              "updatedByEmail" to actorEmail.take(120),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        } else {
          tx.set(
            counterRef,
            mapOf(
              "year" to yearNum,
              "lastSequence" to nextSeq,
              "lastRendicionNumber" to assignedNumber,
              "lastAuthId" to cleanId,
              "updatedByEmail" to actorEmail.take(120),
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }

        tx.update(
          authRef,
          mapOf(
            "rendicionNumber" to assignedNumber,
            "accountingStatus" to "CONFORME_CONTABILIDAD",
            "financeStatus" to "PENDIENTE_FINANZAS",
            "accountingHeadEmail" to actorEmail.take(120),
            "accountingHeadName" to cleanName,
            "accountingSignatureDataUrl" to cleanSig,
            "accountingResolvedDateIso" to todayIso,
            "accountingComment" to cleanComment,
            "accountingApprovedAtMillis" to nowMs,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      }.await()
      Result.success(assignedNumber)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  // Stages 6 & 7: Jefa de Finanzas Final Approval + Atomic Wallet Debit + Reembolso / Devolución / Mantener en Billetera
  suspend fun resolveExpenseAuthorizationAsFinance(
    authorizationId: String,
    decision: String = "APROBADA_FINANZAS",
    settlementType: String = "",
    reimbursementReceiptDataUrl: String = "",
    reimbursementAmount: Double = 0.0,
    reimbursementDateIso: String = "",
    comment: String = "",
    financeHeadName: String = "",
    financeSignatureDataUrl: String = "",
  ): Result<ExpenseAuthorizationRequest> {
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanId = authorizationId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Rendición inválida."))
    val cleanDecision = decision.trim().uppercase(Locale.ROOT)
    if (cleanDecision !in listOf("APROBADA_FINANZAS", "OBSERVADA_FINANZAS", "RECHAZADA_FINANZAS")) {
      return Result.failure(IllegalArgumentException("Resolución de Finanzas inválida."))
    }
    val cleanName = financeHeadName.trim().ifBlank { actorEmail }.take(100)
    val cleanComment = comment.trim().take(400)
    val cleanSig = "" // Finanzas no firma documentos PDF
    val todayIso = currentTodayDateKey()
    val nowMs = System.currentTimeMillis()
    val authRef = expenseAuthorizationsCollection().document(cleanId)
    val path = "expenseAuthorizations/$cleanId"

    return try {
      if (cleanDecision != "APROBADA_FINANZAS") {
        if (cleanComment.isBlank()) {
          return Result.failure(IllegalArgumentException("Ingresa un motivo u observación para Finanzas."))
        }
        authRef.update(
          mapOf(
            "financeStatus" to cleanDecision,
            "financeHeadEmail" to actorEmail.take(120),
            "financeHeadName" to cleanName,
            "financeSignatureDataUrl" to cleanSig,
            "financeResolvedDateIso" to todayIso,
            "financeComment" to cleanComment,
            "walletDebited" to false,
            "debitedAmount" to 0.0,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).awaitQueued()
        val snap = getDocumentCacheFirstOrNull(authRef)
        val parsed = snap?.let(::parseExpenseAuthorizationSnapshot) ?: ExpenseAuthorizationRequest(
          id = cleanId,
          financeStatus = cleanDecision,
          financeHeadEmail = actorEmail,
          financeHeadName = cleanName,
          financeResolvedDateIso = todayIso,
          financeComment = cleanComment,
        )
        return Result.success(parsed)
      }

      var resultAuth = ExpenseAuthorizationRequest(id = cleanId)
      db.runTransaction { tx ->
        val authSnap = tx.get(authRef)
        if (!authSnap.exists()) throw IllegalStateException("La rendición ya no existe.")
        val baseAuth = parseExpenseAuthorizationSnapshot(authSnap)
          ?: throw IllegalStateException("Error leyendo datos de la rendición.")
        if (baseAuth.resolvedStatus != ExpenseAuthorizationStatus.APROBADA || !baseAuth.isAccountingApproved) {
          throw IllegalStateException("Contabilidad debe validar la rendición (N° REN) antes de pasar a Finanzas.")
        }

        val requesterUid = baseAuth.requesterUid.trim()
        val reportTotal = baseAuth.totalAmount.coerceAtLeast(0.0)
        val advanceSnap = baseAuth.advanceAmountSnapshot.coerceAtLeast(0.0)
        val projectName = baseAuth.projectName.trim().take(120)

        var debitAmount = baseAuth.debitedAmount
        var walletRefToUpdate: DocumentReference? = null
        var nextWalletBalance = 0.0
        var nextTotalDebited = 0.0

        if (requesterUid.isNotBlank() && !baseAuth.walletDebited) {
          val wRef = expenseWalletDoc(requesterUid)
          val wSnap = tx.get(wRef)
          if (wSnap.exists()) {
            val curBal = (wSnap.get("balanceClp") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0
            val curDeb = (wSnap.get("totalDebitedClp") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0
            debitAmount = minOf(curBal, reportTotal)
            if (debitAmount > 0.0) {
              walletRefToUpdate = wRef
              nextWalletBalance = (curBal - debitAmount).coerceAtLeast(0.0)
              nextTotalDebited = curDeb + debitAmount
            }
          } else {
            debitAmount = 0.0
          }
        }

        val diff = reportTotal - advanceSnap
        var finalSettlementType = "SIN_DIFERENCIA"
        var finalSettlementAmount = 0.0
        var nextReturnStatus = ""
        var nextArchiveStatus = "PENDIENTE_ARCHIVO"
        var finalReimbReceipt = ""
        var finalReimbAmount = 0.0
        var finalReimbDate = ""

        if (diff > 0.5) {
          finalSettlementType = "REEMBOLSO"
          finalSettlementAmount = kotlin.math.round(diff)
          val cleanProof = reimbursementReceiptDataUrl.trim().take(800_000)
          if (!isValidProofDataUrl(cleanProof)) {
            throw IllegalArgumentException("Debes adjuntar el comprobante bancario del reembolso al trabajador.")
          }
          finalReimbReceipt = cleanProof
          finalReimbAmount = if (reimbursementAmount > 0.5) reimbursementAmount else finalSettlementAmount
          finalReimbDate = sanitizeIsoDateKey(reimbursementDateIso).ifBlank { todayIso }
          nextArchiveStatus = "PENDIENTE_ARCHIVO"
        } else if (diff < -0.5) {
          val chosen = settlementType.trim().uppercase(Locale.ROOT)
          finalSettlementType = if (chosen == "MANTENER_EN_BILLETERA") "MANTENER_EN_BILLETERA" else "DEVOLUCION"
          finalSettlementAmount = kotlin.math.round(kotlin.math.abs(diff))
          if (finalSettlementType == "DEVOLUCION") {
            nextReturnStatus = "PENDIENTE_TRABAJADOR"
            nextArchiveStatus = ""
          } else {
            nextReturnStatus = ""
            nextArchiveStatus = "PENDIENTE_ARCHIVO"
          }
        }

        val txId = "deb_$cleanId"
        tx.update(
          authRef,
          mapOf(
            "financeStatus" to "APROBADA_FINANZAS",
            "financeHeadEmail" to actorEmail.take(120),
            "financeHeadName" to cleanName,
            "financeSignatureDataUrl" to cleanSig,
            "financeResolvedDateIso" to todayIso,
            "financeComment" to cleanComment,
            "financeApprovedAtMillis" to nowMs,
            "walletDebited" to true,
            "debitedAmount" to debitAmount,
            "settlementType" to finalSettlementType,
            "settlementAmount" to finalSettlementAmount,
            "reimbursementReceiptDataUrl" to finalReimbReceipt,
            "reimbursementAmount" to finalReimbAmount,
            "reimbursementDateIso" to finalReimbDate,
            "returnStatus" to nextReturnStatus,
            "accountingArchiveStatus" to nextArchiveStatus,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )

        if (walletRefToUpdate != null && debitAmount > 0.0 && !baseAuth.walletDebited) {
          tx.update(
            walletRefToUpdate,
            mapOf(
              "balanceClp" to nextWalletBalance,
              "totalDebitedClp" to nextTotalDebited,
              "lastAuthId" to cleanId,
              "lastTxId" to txId,
              "lastMovementAtMillis" to nowMs,
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
          val txRef = expenseWalletTransactionsCollection(requesterUid).document(txId)
          tx.set(
            txRef,
            mapOf(
              "id" to txId,
              "walletUid" to requesterUid,
              "type" to ExpenseWalletTransactionType.RENDICION_APROBADA.name,
              "amountClp" to debitAmount,
              "balanceAfterClp" to nextWalletBalance,
              "referenceId" to cleanId,
              "projectName" to projectName,
              "note" to "Descuento aprobado por Finanzas (${baseAuth.rendicionNumber.ifBlank { cleanId }})",
              "actorEmail" to actorEmail.take(120),
              "createdAtMillis" to nowMs,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }

        resultAuth = baseAuth.copy(
          financeStatus = "APROBADA_FINANZAS",
          financeHeadEmail = actorEmail,
          financeHeadName = cleanName,
          financeSignatureDataUrl = cleanSig,
          financeResolvedDateIso = todayIso,
          financeComment = cleanComment,
          financeApprovedAtMillis = nowMs,
          walletDebited = true,
          debitedAmount = debitAmount,
          settlementType = finalSettlementType,
          settlementAmount = finalSettlementAmount,
          reimbursementReceiptDataUrl = finalReimbReceipt,
          reimbursementAmount = finalReimbAmount,
          reimbursementDateIso = finalReimbDate,
          returnStatus = nextReturnStatus,
          accountingArchiveStatus = nextArchiveStatus,
        )
      }.await()
      Result.success(resultAuth)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  // Stage 7b: Trabajador uploads bank transfer receipt + signature for Devolución
  suspend fun submitAuthorizationReturnProof(
    authorizationId: String,
    workerSignatureDataUrl: String,
    returnReceiptDataUrl: String,
    comment: String = "",
  ): Result<Unit> {
    runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val cleanId = authorizationId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Rendición inválida."))
    val cleanSig = workerSignatureDataUrl.trim().take(350_000)
    if (!cleanSig.startsWith("data:image/png;base64,") || cleanSig.length <= 40) {
      return Result.failure(IllegalArgumentException("Se requiere tu firma para respaldar la devolución."))
    }
    val cleanProof = returnReceiptDataUrl.trim().take(800_000)
    if (!isValidProofDataUrl(cleanProof)) {
      return Result.failure(IllegalArgumentException("Debes adjuntar el comprobante bancario de la devolución."))
    }
    val path = "expenseAuthorizations/$cleanId"
    return try {
      expenseAuthorizationsCollection().document(cleanId).update(
        mapOf(
          "returnStatus" to "DEVOLUCION_ENVIADA",
          "accountingArchiveStatus" to "PENDIENTE_ARCHIVO",
          "returnWorkerSignatureDataUrl" to cleanSig,
          "returnReceiptDataUrl" to cleanProof,
          "returnSubmittedAtMillis" to System.currentTimeMillis(),
          "returnComment" to comment.trim().take(400),
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  // Stage 7c: Finanzas validates Devolución & marks PENDIENTE_ARCHIVO for Contabilidad
  suspend fun validateAuthorizationReturnAndSendToArchive(
    authorizationId: String,
    comment: String = "",
  ): Result<Unit> {
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanId = authorizationId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Rendición inválida."))
    val path = "expenseAuthorizations/$cleanId"
    return try {
      val docRef = expenseAuthorizationsCollection().document(cleanId)
      val snap = getDocumentCacheFirstOrNull(docRef)
        ?: return Result.failure(IllegalStateException("La rendición ya no existe."))
      val existingComment = snap.getString("financeComment").orEmpty()
      docRef.update(
        mapOf(
          "returnStatus" to "DEVOLUCION_VALIDADA",
          "accountingArchiveStatus" to "PENDIENTE_ARCHIVO",
          "financeComment" to comment.trim().take(400).ifBlank { existingComment.ifBlank { "Devolución validada por $actorEmail" } },
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  // Stage 8: Contabilidad Archive & Close (ARCHIVADA_CERRADA)
  suspend fun archiveAndCloseExpenseAuthorization(
    authorizationId: String,
    comment: String = "",
    accountingHeadName: String = "",
  ): Result<Unit> {
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanId = authorizationId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Rendición inválida."))
    val cleanComment = comment.trim().take(400).ifBlank {
      "Archivada y cerrada por ${accountingHeadName.ifBlank { actorEmail }}"
    }
    val path = "expenseAuthorizations/$cleanId"
    return try {
      expenseAuthorizationsCollection().document(cleanId).update(
        mapOf(
          "accountingArchiveStatus" to "ARCHIVADA_CERRADA",
          "accountingArchivedAtMillis" to System.currentTimeMillis(),
          "accountingArchiveComment" to cleanComment,
          "updatedAt" to FieldValue.serverTimestamp(),
        ),
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteExpenseAuthorization(authorizationId: String): Result<Unit> {
    runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val cleanId = authorizationId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("ID inválido."))
    val path = "expenseAuthorizations/$cleanId"
    return try {
      expenseAuthorizationsCollection().document(cleanId).delete().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  private fun parseExpenseWalletSnapshot(doc: DocumentSnapshot, fallbackUid: String): ExpenseWallet {
    if (!doc.exists()) {
      return ExpenseWallet(id = fallbackUid, userId = fallbackUid)
    }
    return ExpenseWallet(
      id = doc.id,
      userId = doc.getString("userId").orEmpty().ifBlank { fallbackUid },
      userEmail = doc.getString("userEmail").orEmpty().trim().lowercase(Locale.ROOT),
      balanceClp = (doc.get("balanceClp") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
      totalCreditedClp = (doc.get("totalCreditedClp") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
      totalDebitedClp = (doc.get("totalDebitedClp") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
      lastAdvanceId = doc.getString("lastAdvanceId").orEmpty(),
      lastAuthId = doc.getString("lastAuthId").orEmpty(),
      lastTxId = doc.getString("lastTxId").orEmpty(),
      lastMovementAtMillis = (doc.get("lastMovementAtMillis") as? Number)?.toLong() ?: 0L,
      createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
      updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
    )
  }

  fun observeExpenseWallet(uid: String): Flow<ExpenseWallet> = flow {
    val cleanUid = uid.trim()
    if (cleanUid.isBlank() || auth.currentUser?.uid != cleanUid) {
      emit(ExpenseWallet())
      return@flow
    }
    val path = "expenseWallets/$cleanUid"
    emitAll(
      expenseWalletDoc(cleanUid)
        .snapshots(MetadataChanges.INCLUDE)
        .map { doc -> parseExpenseWalletSnapshot(doc, cleanUid) }
        .catch { error ->
          logFlowError(error, OperationType.GET, path, cleanUid)
          emit(ExpenseWallet(id = cleanUid, userId = cleanUid))
        }
    )
  }

  suspend fun ensureZeroExpenseWalletInitialized(uid: String, email: String): Result<Unit> {
    val authUid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val cleanUid = uid.trim()
    val cleanEmail = email.trim().lowercase(Locale.ROOT).take(120)
    if (cleanUid.isBlank() || cleanUid != authUid || !cleanEmail.contains("@")) {
      return Result.success(Unit)
    }
    val path = "expenseWallets/$cleanUid"
    return try {
      val docRef = expenseWalletDoc(cleanUid)
      val snap = getDocumentCacheFirstOrNull(docRef)
      if (snap?.exists() != true) {
        docRef.set(
          mapOf(
            "userId" to cleanUid,
            "userEmail" to cleanEmail,
            "balanceClp" to 0.0,
            "totalCreditedClp" to 0.0,
            "totalDebitedClp" to 0.0,
            "lastAdvanceId" to "",
            "lastAuthId" to "",
            "lastTxId" to "",
            "lastMovementAtMillis" to 0L,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
      }
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.CREATE, path)
      Result.failure(e)
    }
  }

  fun observeExpenseWalletTransactions(uid: String): Flow<List<ExpenseWalletTransaction>> = flow {
    val cleanUid = uid.trim()
    if (cleanUid.isBlank() || auth.currentUser?.uid != cleanUid) {
      emit(emptyList())
      return@flow
    }
    val path = "expenseWallets/$cleanUid/transactions"
    emitAll(
      expenseWalletTransactionsCollection(cleanUid)
        .snapshots(MetadataChanges.INCLUDE)
        .map { snap ->
          snap.documents.mapNotNull { doc ->
            runCatching {
              ExpenseWalletTransaction(
                docId = doc.id,
                id = doc.getString("id").orEmpty().ifBlank { doc.id },
                walletUid = doc.getString("walletUid").orEmpty().ifBlank { cleanUid },
                type = ExpenseWalletTransactionType.fromRaw(doc.getString("type").orEmpty()).name,
                amountClp = (doc.get("amountClp") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
                balanceAfterClp = (doc.get("balanceAfterClp") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
                referenceId = doc.getString("referenceId").orEmpty(),
                projectName = doc.getString("projectName").orEmpty(),
                note = doc.getString("note").orEmpty(),
                actorEmail = doc.getString("actorEmail").orEmpty(),
                createdAtMillis = (doc.get("createdAtMillis") as? Number)?.toLong() ?: 0L,
                createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
                updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
              )
            }.getOrNull()
          }.sortedByDescending { it.createdAtMillis }
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, path, cleanUid)
          emit(emptyList())
        }
    )
  }

  private fun parseExpenseAdvanceSnapshot(doc: DocumentSnapshot): ExpenseAdvanceRequest? =
    runCatching {
      @Suppress("UNCHECKED_CAST")
      val rawChain = (doc.get("chainEmails") as? List<*>)
        ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank) }
        .orEmpty()
      @Suppress("UNCHECKED_CAST")
      val rawUnread = (doc.get("unreadRejectionForEmails") as? List<*>)
        ?.mapNotNull { (it as? String)?.trim()?.lowercase(Locale.ROOT)?.takeIf(String::isNotBlank) }
        .orEmpty()
      ExpenseAdvanceRequest(
        id = doc.id,
        requesterUid = doc.getString("requesterUid").orEmpty(),
        requesterEmail = doc.getString("requesterEmail").orEmpty().trim().lowercase(Locale.ROOT),
        requesterName = doc.getString("requesterName").orEmpty(),
        requesterRut = doc.getString("requesterRut").orEmpty(),
        requesterRole = doc.getString("requesterRole").orEmpty(),
        projectId = doc.getString("projectId").orEmpty(),
        projectName = doc.getString("projectName").orEmpty(),
        amount = (doc.get("amount") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0,
        reason = doc.getString("reason").orEmpty(),
        status = ExpenseAdvanceStatus.fromRaw(doc.getString("status").orEmpty()).name,
        requesterSignatureDataUrl = doc.getString("requesterSignatureDataUrl").orEmpty(),
        approverEmail = doc.getString("approverEmail").orEmpty().trim().lowercase(Locale.ROOT),
        approverUid = doc.getString("approverUid").orEmpty(),
        approverName = doc.getString("approverName").orEmpty(),
        approverRole = doc.getString("approverRole").orEmpty(),
        approverSignatureDataUrl = doc.getString("approverSignatureDataUrl").orEmpty(),
        supervisorResolvedDateIso = doc.getString("supervisorResolvedDateIso").orEmpty(),
        supervisorComment = doc.getString("supervisorComment").orEmpty(),
        supervisorApprovedAtMillis = (doc.get("supervisorApprovedAtMillis") as? Number)?.toLong() ?: 0L,
        sentToFinanceAtMillis = (doc.get("sentToFinanceAtMillis") as? Number)?.toLong() ?: 0L,
        sentToFinanceByEmail = doc.getString("sentToFinanceByEmail").orEmpty(),
        financeHeadEmail = doc.getString("financeHeadEmail").orEmpty().trim().lowercase(Locale.ROOT),
        financeHeadName = doc.getString("financeHeadName").orEmpty(),
        financeSignatureDataUrl = doc.getString("financeSignatureDataUrl").orEmpty(),
        financeResolvedDateIso = doc.getString("financeResolvedDateIso").orEmpty(),
        financeComment = doc.getString("financeComment").orEmpty(),
        financeApprovedAtMillis = (doc.get("financeApprovedAtMillis") as? Number)?.toLong() ?: 0L,
        sentToAccountingAtMillis = (doc.get("sentToAccountingAtMillis") as? Number)?.toLong() ?: 0L,
        sentToAccountingByEmail = doc.getString("sentToAccountingByEmail").orEmpty(),
        accountingHeadEmail = doc.getString("accountingHeadEmail").orEmpty().trim().lowercase(Locale.ROOT),
        accountingHeadName = doc.getString("accountingHeadName").orEmpty(),
        accountingSignatureDataUrl = doc.getString("accountingSignatureDataUrl").orEmpty(),
        accountingResolvedDateIso = doc.getString("accountingResolvedDateIso").orEmpty(),
        accountingComment = doc.getString("accountingComment").orEmpty(),
        accountingApprovedAtMillis = (doc.get("accountingApprovedAtMillis") as? Number)?.toLong() ?: 0L,
        transferReceiptDataUrl = doc.getString("transferReceiptDataUrl").orEmpty(),
        transferDateIso = doc.getString("transferDateIso").orEmpty(),
        transferNote = doc.getString("transferNote").orEmpty(),
        rejectedByRole = doc.getString("rejectedByRole").orEmpty(),
        rejectedByName = doc.getString("rejectedByName").orEmpty(),
        rejectionComment = doc.getString("rejectionComment").orEmpty(),
        chainEmails = rawChain,
        unreadRejectionForEmails = rawUnread,
        walletCredited = doc.getBoolean("walletCredited") ?: false,
        walletTransactionId = doc.getString("walletTransactionId").orEmpty(),
        requestedAtMillis = (doc.get("requestedAtMillis") as? Number)?.toLong() ?: 0L,
        createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
        hasPendingWrites = doc.metadata.hasPendingWrites(),
      )
    }.getOrNull()

  fun observeExpenseAdvancesForActor(
    uid: String,
    email: String,
    isFinanceHead: Boolean,
    isAccountingHead: Boolean,
    isPlatinum: Boolean,
  ): Flow<List<ExpenseAdvanceRequest>> {
    val cleanUid = uid.trim()
    val cleanEmail = email.trim().lowercase(Locale.ROOT)
    if (cleanUid.isBlank() || cleanEmail.isBlank() || auth.currentUser?.uid != cleanUid) {
      return flow { emit(emptyList()) }
    }
    if (isFinanceHead || isAccountingHead || isPlatinum) {
      return expenseAdvancesCollection()
        .snapshots(MetadataChanges.INCLUDE)
        .map { snap ->
          snap.documents.mapNotNull(::parseExpenseAdvanceSnapshot)
            .sortedByDescending {
              maxOf(
                it.requestedAtMillis,
                it.supervisorApprovedAtMillis,
                it.sentToFinanceAtMillis,
                it.financeApprovedAtMillis,
                it.sentToAccountingAtMillis,
                it.accountingApprovedAtMillis,
              )
            }
        }
        .catch { error ->
          logFlowError(error, OperationType.LIST, "expenseAdvances(roleAll)", cleanUid)
          emit(emptyList())
        }
    }

    val mineFlow = expenseAdvancesCollection()
      .whereEqualTo("requesterUid", cleanUid)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snap -> snap.documents.mapNotNull(::parseExpenseAdvanceSnapshot) }
      .catch { error ->
        logFlowError(error, OperationType.LIST, "expenseAdvances(mine)", cleanUid)
        emit(emptyList())
      }

    val approverFlow = expenseAdvancesCollection()
      .whereEqualTo("approverEmail", cleanEmail)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snap -> snap.documents.mapNotNull(::parseExpenseAdvanceSnapshot) }
      .catch { error ->
        logFlowError(error, OperationType.LIST, "expenseAdvances(approver)", cleanUid)
        emit(emptyList())
      }

    val chainFlow = expenseAdvancesCollection()
      .whereArrayContains("chainEmails", cleanEmail)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snap -> snap.documents.mapNotNull(::parseExpenseAdvanceSnapshot) }
      .catch { error ->
        logFlowError(error, OperationType.LIST, "expenseAdvances(chain)", cleanUid)
        emit(emptyList())
      }

    return combine(mineFlow, approverFlow, chainFlow) { mine, incoming, chain ->
      (mine + incoming + chain)
        .distinctBy { it.id }
        .sortedByDescending {
          maxOf(
            it.requestedAtMillis,
            it.supervisorApprovedAtMillis,
            it.sentToFinanceAtMillis,
            it.financeApprovedAtMillis,
            it.sentToAccountingAtMillis,
            it.accountingApprovedAtMillis,
          )
        }
    }
  }

  suspend fun submitOrResubmitExpenseAdvance(
    existingAdvanceId: String = "",
    requesterName: String,
    requesterRut: String,
    requesterRole: String,
    projectId: String,
    projectName: String,
    amount: Double,
    reason: String,
    requesterSignatureDataUrl: String,
    approverEmail: String,
    approverName: String,
    approverRole: String,
    financeHeadEmail: String,
    accountingHeadEmail: String,
  ): Result<ExpenseAdvanceRequest> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val targetApprover = approverEmail.trim().lowercase(Locale.ROOT)
    if (!targetApprover.contains("@")) {
      return Result.failure(IllegalArgumentException("Selecciona un supervisor o superior válido."))
    }
    if (targetApprover == actorEmail) {
      return Result.failure(IllegalArgumentException("No puedes seleccionarte a ti mismo para autorizar el anticipo."))
    }
    if (amount <= 0.0 || amount > 1_000_000_000.0) {
      return Result.failure(IllegalArgumentException("Ingresa un monto válido mayor a $0."))
    }
    val cleanReason = reason.trim().take(500)
    if (cleanReason.isBlank()) {
      return Result.failure(IllegalArgumentException("Ingresa el motivo del anticipo."))
    }
    val cleanSig = requesterSignatureDataUrl.trim().take(350_000)
    if (!cleanSig.startsWith("data:image/png;base64,") || cleanSig.length <= 40) {
      return Result.failure(IllegalArgumentException("Se requiere tu firma para enviar la solicitud de anticipo."))
    }

    val cleanFin = financeHeadEmail.trim().lowercase(Locale.ROOT).take(120)
    val cleanAcc = accountingHeadEmail.trim().lowercase(Locale.ROOT).take(120)
    val chain = buildAdvanceChainEmails(actorEmail, targetApprover, cleanFin, cleanAcc)
    val nowMs = System.currentTimeMillis()
    val docId = existingAdvanceId.trim().take(128).ifBlank {
      "expadv_${nowMs}_${UUID.randomUUID().toString().take(6)}"
    }
    val path = "expenseAdvances/$docId"
    return try {
      val docRef = expenseAdvancesCollection().document(docId)
      val existingSnap = if (existingAdvanceId.isNotBlank()) getDocumentCacheFirstOrNull(docRef) else null
      val fields = mapOf(
        "requesterUid" to uid,
        "requesterEmail" to actorEmail.take(120),
        "requesterName" to requesterName.trim().take(100),
        "requesterRut" to requesterRut.trim().take(30),
        "requesterRole" to requesterRole.trim().take(80),
        "projectId" to projectId.trim().take(128),
        "projectName" to projectName.trim().take(120),
        "amount" to amount,
        "reason" to cleanReason,
        "status" to ExpenseAdvanceStatus.PENDIENTE_SUPERVISOR.name,
        "requesterSignatureDataUrl" to cleanSig,
        "approverEmail" to targetApprover.take(120),
        "approverUid" to "",
        "approverName" to approverName.trim().take(100),
        "approverRole" to approverRole.trim().take(80),
        "approverSignatureDataUrl" to "",
        "supervisorResolvedDateIso" to "",
        "supervisorComment" to "",
        "supervisorApprovedAtMillis" to 0L,
        "sentToFinanceAtMillis" to 0L,
        "sentToFinanceByEmail" to "",
        "financeHeadEmail" to cleanFin,
        "financeHeadName" to "",
        "financeSignatureDataUrl" to "",
        "financeResolvedDateIso" to "",
        "financeComment" to "",
        "financeApprovedAtMillis" to 0L,
        "sentToAccountingAtMillis" to 0L,
        "sentToAccountingByEmail" to "",
        "accountingHeadEmail" to cleanAcc,
        "accountingHeadName" to "",
        "accountingSignatureDataUrl" to "",
        "accountingResolvedDateIso" to "",
        "accountingComment" to "",
        "accountingApprovedAtMillis" to 0L,
        "transferReceiptDataUrl" to "",
        "transferDateIso" to "",
        "transferNote" to "",
        "rejectedByRole" to "",
        "rejectedByName" to "",
        "rejectionComment" to "",
        "chainEmails" to chain,
        "unreadRejectionForEmails" to emptyList<String>(),
        "walletCredited" to false,
        "walletTransactionId" to "",
        "requestedAtMillis" to nowMs,
        "updatedAt" to FieldValue.serverTimestamp(),
      )
      if (existingSnap?.exists() == true) {
        docRef.update(fields).awaitQueued()
      } else {
        docRef.set(fields + ("createdAt" to FieldValue.serverTimestamp())).awaitQueued()
      }
      Result.success(
        ExpenseAdvanceRequest(
          id = docId,
          requesterUid = uid,
          requesterEmail = actorEmail,
          requesterName = requesterName.trim(),
          requesterRut = requesterRut.trim(),
          requesterRole = requesterRole.trim(),
          projectId = projectId.trim(),
          projectName = projectName.trim(),
          amount = amount,
          reason = cleanReason,
          status = ExpenseAdvanceStatus.PENDIENTE_SUPERVISOR.name,
          requesterSignatureDataUrl = cleanSig,
          approverEmail = targetApprover,
          approverName = approverName.trim(),
          approverRole = approverRole.trim(),
          financeHeadEmail = cleanFin,
          accountingHeadEmail = cleanAcc,
          chainEmails = chain,
          requestedAtMillis = nowMs,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun resolveAdvanceAsSupervisor(
    advanceId: String,
    approve: Boolean,
    signatureDataUrl: String,
    comment: String,
    approverName: String,
    approverRole: String,
    financeHeadEmail: String,
    accountingHeadEmail: String,
  ): Result<Unit> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanId = advanceId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Solicitud inválida."))
    val cleanComment = comment.trim().take(400)
    val cleanSig = signatureDataUrl.trim().take(350_000)
    if (approve && (!cleanSig.startsWith("data:image/png;base64,") || cleanSig.length <= 40)) {
      return Result.failure(IllegalArgumentException("Se requiere tu firma para aprobar el anticipo."))
    }
    if (!approve && cleanComment.isBlank()) {
      return Result.failure(IllegalArgumentException("Ingresa el motivo del rechazo."))
    }
    val path = "expenseAdvances/$cleanId"
    return try {
      val docRef = expenseAdvancesCollection().document(cleanId)
      val snap = getDocumentCacheFirstOrNull(docRef)
        ?: return Result.failure(IllegalStateException("No se encontró la solicitud."))
      @Suppress("UNCHECKED_CAST")
      val existingChain = (snap.get("chainEmails") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
      val reqEmail = snap.getString("requesterEmail").orEmpty()
      val finEmail = financeHeadEmail.trim().lowercase(Locale.ROOT).ifBlank {
        snap.getString("financeHeadEmail").orEmpty()
      }
      val accEmail = accountingHeadEmail.trim().lowercase(Locale.ROOT).ifBlank {
        snap.getString("accountingHeadEmail").orEmpty()
      }
      val updatedChain = buildAdvanceChainEmails(
        *(existingChain + listOf(reqEmail, actorEmail, finEmail, accEmail)).toTypedArray(),
      )
      val nowMs = System.currentTimeMillis()
      val todayIso = currentTodayDateKey()
      val cleanName = approverName.trim().ifBlank { actorEmail }.take(100)
      val cleanRole = approverRole.trim().ifBlank { "Supervisor" }.take(80)

      val updates = if (approve) {
        mapOf(
          "approverUid" to uid,
          "approverName" to cleanName,
          "approverRole" to cleanRole,
          "approverSignatureDataUrl" to cleanSig,
          "supervisorResolvedDateIso" to todayIso,
          "supervisorComment" to cleanComment,
          "supervisorApprovedAtMillis" to nowMs,
          "financeHeadEmail" to finEmail.take(120),
          "accountingHeadEmail" to accEmail.take(120),
          "status" to ExpenseAdvanceStatus.APROBADA_SUPERVISOR_POR_ENVIAR.name,
          "chainEmails" to updatedChain,
          "unreadRejectionForEmails" to emptyList<String>(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      } else {
        val notifyEmails = updatedChain.filter { it != actorEmail }.ifEmpty {
          listOf(reqEmail.trim().lowercase(Locale.ROOT)).filter { it.isNotBlank() }
        }
        mapOf(
          "approverUid" to uid,
          "approverName" to cleanName,
          "approverRole" to cleanRole,
          "supervisorResolvedDateIso" to todayIso,
          "supervisorComment" to cleanComment,
          "rejectedByRole" to "Supervisor",
          "rejectedByName" to cleanName,
          "rejectionComment" to cleanComment,
          "status" to ExpenseAdvanceStatus.RECHAZADA_SUPERVISOR.name,
          "chainEmails" to updatedChain,
          "unreadRejectionForEmails" to notifyEmails,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      }
      docRef.update(updates).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun confirmAdvanceSentToFinance(
    advanceId: String,
    financeHeadEmail: String,
  ): Result<Unit> {
    runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanId = advanceId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Solicitud inválida."))
    val path = "expenseAdvances/$cleanId"
    return try {
      val docRef = expenseAdvancesCollection().document(cleanId)
      val snap = getDocumentCacheFirstOrNull(docRef)
        ?: return Result.failure(IllegalStateException("No se encontró la solicitud."))
      @Suppress("UNCHECKED_CAST")
      val existingChain = (snap.get("chainEmails") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
      val finEmail = financeHeadEmail.trim().lowercase(Locale.ROOT).ifBlank {
        snap.getString("financeHeadEmail").orEmpty()
      }.take(120)
      val updatedChain = buildAdvanceChainEmails(*(existingChain + listOf(actorEmail, finEmail)).toTypedArray())
      docRef.update(
        mapOf(
          "status" to ExpenseAdvanceStatus.ENVIADA_A_FINANZAS.name,
          "sentToFinanceAtMillis" to System.currentTimeMillis(),
          "sentToFinanceByEmail" to actorEmail.take(120),
          "financeHeadEmail" to finEmail,
          "chainEmails" to updatedChain,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun resolveAdvanceAsFinance(
    advanceId: String,
    approve: Boolean,
    transferReceiptDataUrl: String = "",
    transferDateIso: String = "",
    transferNote: String = "",
    comment: String = "",
    financeHeadName: String = "",
    accountingHeadEmail: String = "",
  ): Result<Unit> {
    runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanId = advanceId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Solicitud inválida."))
    val cleanComment = comment.trim().take(400)
    val cleanReceipt = transferReceiptDataUrl.trim().take(800_000)
    if (approve && !isValidProofDataUrl(cleanReceipt)) {
      return Result.failure(IllegalArgumentException("Debes adjuntar el comprobante bancario del depósito antes de aprobar el anticipo."))
    }
    if (!approve && cleanComment.isBlank()) {
      return Result.failure(IllegalArgumentException("Ingresa el motivo del rechazo."))
    }
    val path = "expenseAdvances/$cleanId"
    return try {
      val advRef = expenseAdvancesCollection().document(cleanId)
      val nowMs = System.currentTimeMillis()
      val todayIso = currentTodayDateKey()
      val cleanName = financeHeadName.trim().ifBlank { actorEmail }.take(100)
      val cleanTransferDate = sanitizeIsoDateKey(transferDateIso).ifBlank { todayIso }
      val cleanTransferNote = transferNote.trim().take(300)

      if (!approve) {
        val snap = getDocumentCacheFirstOrNull(advRef)
          ?: return Result.failure(IllegalStateException("No se encontró la solicitud."))
        @Suppress("UNCHECKED_CAST")
        val existingChain = (snap.get("chainEmails") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        val reqEmail = snap.getString("requesterEmail").orEmpty()
        val supEmail = snap.getString("approverEmail").orEmpty()
        val accEmail = accountingHeadEmail.trim().lowercase(Locale.ROOT).ifBlank {
          snap.getString("accountingHeadEmail").orEmpty()
        }.take(120)
        val updatedChain = buildAdvanceChainEmails(
          *(existingChain + listOf(reqEmail, supEmail, actorEmail, accEmail)).toTypedArray(),
        )
        val notifyEmails = updatedChain.filter { it != actorEmail }.ifEmpty {
          buildAdvanceChainEmails(reqEmail, supEmail)
        }
        advRef.update(
          mapOf(
            "financeHeadEmail" to actorEmail.take(120),
            "financeHeadName" to cleanName,
            "financeSignatureDataUrl" to "",
            "financeResolvedDateIso" to todayIso,
            "financeComment" to cleanComment,
            "rejectedByRole" to "Jefa de Finanzas",
            "rejectedByName" to cleanName,
            "rejectionComment" to cleanComment,
            "status" to ExpenseAdvanceStatus.RECHAZADA_FINANZAS.name,
            "chainEmails" to updatedChain,
            "unreadRejectionForEmails" to notifyEmails,
            "walletCredited" to false,
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        ).awaitQueued()
        return Result.success(Unit)
      }

      db.runTransaction { tx ->
        val advSnap = tx.get(advRef)
        if (!advSnap.exists()) {
          throw IllegalStateException("No se encontró la solicitud.")
        }
        val curStatus = ExpenseAdvanceStatus.fromRaw(advSnap.getString("status").orEmpty())
        if (curStatus == ExpenseAdvanceStatus.APROBADA_FINANZAS_POR_ENVIAR &&
          advSnap.getBoolean("walletCredited") == true
        ) {
          return@runTransaction
        }
        if (curStatus != ExpenseAdvanceStatus.ENVIADA_A_FINANZAS) {
          throw IllegalStateException("El anticipo debe estar en bandeja de Finanzas para aprobarse y depositarse.")
        }
        val requesterUid = advSnap.getString("requesterUid").orEmpty().trim()
        val requesterEmail = advSnap.getString("requesterEmail").orEmpty().trim().lowercase(Locale.ROOT)
        if (requesterUid.isBlank() || requesterEmail.isBlank()) {
          throw IllegalStateException("El anticipo no tiene usuario solicitante válido.")
        }
        val amount = (advSnap.get("amount") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0
        if (amount <= 0.0) {
          throw IllegalStateException("El monto del anticipo debe ser mayor a $0.")
        }
        val projectName = advSnap.getString("projectName").orEmpty().trim().take(120)
        val reasonText = advSnap.getString("reason").orEmpty().trim().take(200)
        val txId = "cred_$cleanId"
        val walletRef = expenseWalletDoc(requesterUid)
        val txRef = expenseWalletTransactionsCollection(requesterUid).document(txId)

        val walletSnap = tx.get(walletRef)
        val existingTxSnap = tx.get(txRef)
        if (existingTxSnap.exists()) {
          throw IllegalStateException("Este anticipo ya fue acreditado anteriormente.")
        }

        val curBal = if (walletSnap.exists()) {
          (walletSnap.get("balanceClp") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0
        } else 0.0
        val curCred = if (walletSnap.exists()) {
          (walletSnap.get("totalCreditedClp") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0
        } else 0.0
        val curDeb = if (walletSnap.exists()) {
          (walletSnap.get("totalDebitedClp") as? Number)?.toDouble()?.coerceAtLeast(0.0) ?: 0.0
        } else 0.0

        val nextBal = curBal + amount
        val nextCred = curCred + amount

        @Suppress("UNCHECKED_CAST")
        val existingChain = (advSnap.get("chainEmails") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
        val supEmail = advSnap.getString("approverEmail").orEmpty()
        val accEmail = accountingHeadEmail.trim().lowercase(Locale.ROOT).ifBlank {
          advSnap.getString("accountingHeadEmail").orEmpty()
        }.take(120)
        val updatedChain = buildAdvanceChainEmails(
          *(existingChain + listOf(requesterEmail, supEmail, actorEmail, accEmail)).toTypedArray(),
        )

        tx.update(
          advRef,
          mapOf(
            "financeHeadEmail" to actorEmail.take(120),
            "financeHeadName" to cleanName,
            "financeSignatureDataUrl" to "",
            "financeResolvedDateIso" to todayIso,
            "financeComment" to cleanComment,
            "financeApprovedAtMillis" to nowMs,
            "accountingHeadEmail" to accEmail,
            "transferReceiptDataUrl" to cleanReceipt,
            "transferDateIso" to cleanTransferDate,
            "transferNote" to cleanTransferNote,
            "status" to ExpenseAdvanceStatus.APROBADA_FINANZAS_POR_ENVIAR.name,
            "walletCredited" to true,
            "walletTransactionId" to txId,
            "chainEmails" to updatedChain,
            "unreadRejectionForEmails" to emptyList<String>(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )

        if (walletSnap.exists()) {
          tx.update(
            walletRef,
            mapOf(
              "balanceClp" to nextBal,
              "totalCreditedClp" to nextCred,
              "lastAdvanceId" to cleanId,
              "lastTxId" to txId,
              "lastMovementAtMillis" to nowMs,
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        } else {
          tx.set(
            walletRef,
            mapOf(
              "userId" to requesterUid,
              "userEmail" to requesterEmail.take(120),
              "balanceClp" to nextBal,
              "totalCreditedClp" to nextCred,
              "totalDebitedClp" to curDeb,
              "lastAdvanceId" to cleanId,
              "lastAuthId" to "",
              "lastTxId" to txId,
              "lastMovementAtMillis" to nowMs,
              "createdAt" to FieldValue.serverTimestamp(),
              "updatedAt" to FieldValue.serverTimestamp(),
            ),
          )
        }

        tx.set(
          txRef,
          mapOf(
            "id" to txId,
            "walletUid" to requesterUid,
            "type" to ExpenseWalletTransactionType.ANTICIPO_APROBADO.name,
            "amountClp" to amount,
            "balanceAfterClp" to nextBal,
            "referenceId" to cleanId,
            "projectName" to projectName,
            "note" to reasonText.ifBlank { "Anticipo depositado y abonado por Finanzas" },
            "actorEmail" to actorEmail.take(120),
            "createdAtMillis" to nowMs,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
          ),
        )
      }.await()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun confirmAdvanceSentToAccounting(
    advanceId: String,
    accountingHeadEmail: String,
  ): Result<Unit> {
    runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanId = advanceId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Solicitud inválida."))
    val path = "expenseAdvances/$cleanId"
    return try {
      val docRef = expenseAdvancesCollection().document(cleanId)
      val snap = getDocumentCacheFirstOrNull(docRef)
        ?: return Result.failure(IllegalStateException("No se encontró la solicitud."))
      @Suppress("UNCHECKED_CAST")
      val existingChain = (snap.get("chainEmails") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
      val accEmail = accountingHeadEmail.trim().lowercase(Locale.ROOT).ifBlank {
        snap.getString("accountingHeadEmail").orEmpty()
      }.take(120)
      val updatedChain = buildAdvanceChainEmails(*(existingChain + listOf(actorEmail, accEmail)).toTypedArray())
      docRef.update(
        mapOf(
          "status" to ExpenseAdvanceStatus.ENVIADA_A_CONTABILIDAD.name,
          "sentToAccountingAtMillis" to System.currentTimeMillis(),
          "sentToAccountingByEmail" to actorEmail.take(120),
          "accountingHeadEmail" to accEmail,
          "chainEmails" to updatedChain,
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun finalizeAdvanceAsAccounting(
    advanceId: String,
    approve: Boolean,
    accountingSignatureDataUrl: String = "",
    comment: String = "",
    accountingHeadName: String = "",
  ): Result<Unit> {
    runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanId = advanceId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("Solicitud inválida."))
    val cleanComment = comment.trim().take(400)
    if (!approve && cleanComment.isBlank()) {
      return Result.failure(IllegalArgumentException("Ingresa el motivo del rechazo."))
    }
    val cleanSig = accountingSignatureDataUrl.trim().take(350_000)
    if (approve && (!cleanSig.startsWith("data:image/png;base64,") || cleanSig.length <= 40)) {
      return Result.failure(IllegalArgumentException("Se requiere la 3ra firma de Contabilidad para cerrar el anticipo."))
    }
    val path = "expenseAdvances/$cleanId"
    return try {
      val advRef = expenseAdvancesCollection().document(cleanId)
      val snap = getDocumentCacheFirstOrNull(advRef)
        ?: return Result.failure(IllegalStateException("No se encontró la solicitud."))
      val nowMs = System.currentTimeMillis()
      val todayIso = currentTodayDateKey()
      val cleanAccName = accountingHeadName.trim().ifBlank { actorEmail }.take(100)

      @Suppress("UNCHECKED_CAST")
      val existingChain = (snap.get("chainEmails") as? List<*>)?.mapNotNull { it as? String }.orEmpty()
      val reqEmail = snap.getString("requesterEmail").orEmpty()
      val supEmail = snap.getString("approverEmail").orEmpty()
      val finEmail = snap.getString("financeHeadEmail").orEmpty()
      val updatedChain = buildAdvanceChainEmails(
        *(existingChain + listOf(reqEmail, supEmail, finEmail, actorEmail)).toTypedArray(),
      )

      if (!approve) {
        val notifyEmails = updatedChain.filter { it != actorEmail }.ifEmpty {
          buildAdvanceChainEmails(reqEmail, supEmail, finEmail)
        }
        advRef.update(
          mapOf(
            "accountingHeadEmail" to actorEmail.take(120),
            "accountingHeadName" to cleanAccName,
            "accountingSignatureDataUrl" to "",
            "accountingResolvedDateIso" to todayIso,
            "accountingComment" to cleanComment,
            "rejectedByRole" to "Jefa de Contabilidad",
            "rejectedByName" to cleanAccName,
            "rejectionComment" to cleanComment,
            "status" to ExpenseAdvanceStatus.RECHAZADA_CONTABILIDAD.name,
            "chainEmails" to updatedChain,
            "unreadRejectionForEmails" to notifyEmails,
            "walletCredited" to (snap.getBoolean("walletCredited") ?: false),
            "updatedAt" to FieldValue.serverTimestamp(),
          )
        ).awaitQueued()
        return Result.success(Unit)
      }

      val curStatus = ExpenseAdvanceStatus.fromRaw(snap.getString("status").orEmpty())
      if (curStatus == ExpenseAdvanceStatus.CONTABILIZADA_APROBADA && snap.getBoolean("walletCredited") == true) {
        return Result.success(Unit)
      }
      if (curStatus != ExpenseAdvanceStatus.ENVIADA_A_CONTABILIDAD) {
        return Result.failure(IllegalStateException("El anticipo debe estar en bandeja de Contabilidad para firmarse y archivarse."))
      }
      if (snap.getBoolean("walletCredited") != true || !isValidProofDataUrl(snap.getString("transferReceiptDataUrl").orEmpty())) {
        return Result.failure(IllegalStateException("El anticipo aún no cuenta con el comprobante de depósito acreditado por Finanzas."))
      }

      advRef.update(
        mapOf(
          "accountingHeadEmail" to actorEmail.take(120),
          "accountingHeadName" to cleanAccName,
          "accountingSignatureDataUrl" to cleanSig,
          "accountingResolvedDateIso" to todayIso,
          "accountingComment" to cleanComment,
          "accountingApprovedAtMillis" to nowMs,
          "status" to ExpenseAdvanceStatus.CONTABILIZADA_APROBADA.name,
          "chainEmails" to updatedChain,
          "unreadRejectionForEmails" to emptyList<String>(),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  suspend fun acknowledgeAdvanceRejection(advanceId: String): Result<Unit> {
    runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanId = advanceId.trim()
    if (cleanId.isBlank() || actorEmail.isBlank()) return Result.success(Unit)
    val path = "expenseAdvances/$cleanId"
    return try {
      expenseAdvancesCollection().document(cleanId).update(
        mapOf(
          "unreadRejectionForEmails" to FieldValue.arrayRemove(actorEmail),
          "updatedAt" to FieldValue.serverTimestamp(),
        )
      ).awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.UPDATE, path)
      Result.failure(e)
    }
  }

  private fun attendanceBitacorasCollection() = db.collection("attendanceBitacoras")

  private fun parseAttendanceBitacoraSnapshot(doc: DocumentSnapshot): DailyBitacora? = runCatching {
    val rawEntries = (doc.get("entries") as? List<*>)
      ?.mapNotNull { (it as? Map<*, *>)?.let(BitacoraSegment::fromMap) }
      .orEmpty()
    DailyBitacora(
      id = doc.id,
      ownerId = doc.getString("ownerId").orEmpty(),
      sourceProjectId = doc.getString("sourceProjectId").orEmpty(),
      userId = doc.getString("userId").orEmpty(),
      userEmail = doc.getString("userEmail").orEmpty().trim().lowercase(Locale.ROOT),
      userName = doc.getString("userName").orEmpty(),
      userCode = doc.getString("userCode").orEmpty(),
      dateKey = doc.getString("dateKey").orEmpty(),
      displayDate = doc.getString("displayDate").orEmpty(),
      monthKey = doc.getString("monthKey").orEmpty(),
      primaryProjectId = doc.getString("primaryProjectId").orEmpty(),
      primaryProjectName = doc.getString("primaryProjectName").orEmpty(),
      primaryCostCenter = doc.getString("primaryCostCenter").orEmpty(),
      entryTime = doc.getString("entryTime").orEmpty(),
      lunchTime = doc.getString("lunchTime").orEmpty(),
      exitTime = doc.getString("exitTime").orEmpty(),
      totalEffectiveMinutes = (doc.get("totalEffectiveMinutes") as? Number)?.toInt() ?: 0,
      deviationMinutes = (doc.get("deviationMinutes") as? Number)?.toInt() ?: 0,
      standbyMinutes = (doc.get("standbyMinutes") as? Number)?.toInt() ?: 0,
      overtime50Minutes = (doc.get("overtime50Minutes") as? Number)?.toInt() ?: 0,
      overtime100Minutes = (doc.get("overtime100Minutes") as? Number)?.toInt() ?: 0,
      isFullDayAbsence = doc.getBoolean("isFullDayAbsence") ?: false,
      absenceCode = doc.getString("absenceCode").orEmpty(),
      syncedWorkType = doc.getString("syncedWorkType").orEmpty().ifBlank { AttendanceWorkType.PROYECTO.name },
      syncedModality = doc.getString("syncedModality").orEmpty().ifBlank { AttendanceModality.NORMAL.name },
      markedByEmail = doc.getString("markedByEmail").orEmpty(),
      markedByName = doc.getString("markedByName").orEmpty(),
      approvedByEmail = doc.getString("approvedByEmail").orEmpty(),
      approvedByName = doc.getString("approvedByName").orEmpty(),
      updatedAtMillis = (doc.get("updatedAtMillis") as? Number)?.toLong() ?: 0L,
      entries = sortBitacoraSegments(rawEntries),
      createdAt = doc.getTimestamp("createdAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
      updatedAt = doc.getTimestamp("updatedAt", DocumentSnapshot.ServerTimestampBehavior.ESTIMATE),
    )
  }.getOrNull()

  fun observeAttendanceBitacoras(
    userEmail: String,
    isWorkspacePlatinum: Boolean,
  ): Flow<List<DailyBitacora>> = flow {
    val uid = auth.currentUser?.uid
    val cleanEmail = userEmail.trim().lowercase(Locale.ROOT)
    if (uid == null || cleanEmail.isBlank()) {
      emit(emptyList())
      return@flow
    }
    val ownerFlow = attendanceBitacorasCollection()
      .whereEqualTo("ownerId", uid)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snap -> snap.documents.mapNotNull(::parseAttendanceBitacoraSnapshot) }
      .catch { error ->
        logFlowError(error, OperationType.LIST, "attendanceBitacoras(owner)", uid)
        emit(emptyList())
      }

    val selfFlow = attendanceBitacorasCollection()
      .whereEqualTo("userEmail", cleanEmail)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snap -> snap.documents.mapNotNull(::parseAttendanceBitacoraSnapshot) }
      .catch { error ->
        logFlowError(error, OperationType.LIST, "attendanceBitacoras(self)", uid)
        emit(emptyList())
      }

    val baseFlow = combine(ownerFlow, selfFlow) { mineOwned, mineEmail ->
      (mineOwned + mineEmail).distinctBy { it.id.ifBlank { "${it.dateKey}_${it.normalizedEmail}" } }
    }

    if (!isWorkspacePlatinum) {
      emitAll(
        baseFlow.map { list ->
          list.sortedWith(compareByDescending<DailyBitacora> { it.dateKey }.thenBy { it.userName })
        }
      )
    } else {
      val allFlow = attendanceBitacorasCollection()
        .snapshots(MetadataChanges.INCLUDE)
        .map { snap -> snap.documents.mapNotNull(::parseAttendanceBitacoraSnapshot) }
        .catch { error ->
          logFlowError(error, OperationType.LIST, "attendanceBitacoras(all)", uid)
          emit(emptyList())
        }
      emitAll(
        combine(baseFlow, allFlow) { mine, all ->
          (all + mine)
            .distinctBy { it.id.ifBlank { "${it.dateKey}_${it.normalizedEmail}" } }
            .sortedWith(compareByDescending<DailyBitacora> { it.dateKey }.thenBy { it.userName })
        }
      )
    }
  }

  suspend fun saveDailyBitacora(
    bitacora: DailyBitacora,
    fallbackSourceProjectId: String = STANDALONE_OFICINA_PROJECT_ID,
  ): Result<DailyBitacora> {
    val uid = runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val actorEmail = runCatching { requireUserEmail() }.getOrElse { return Result.failure(it) }
      .trim().lowercase(Locale.ROOT)
    val cleanDateKey = sanitizeIsoDateKey(bitacora.dateKey).ifBlank { currentTodayDateKey() }
    val cleanMonthKey = bitacora.monthKey.trim().take(7).ifBlank { cleanDateKey.take(7) }
    val cleanDisplayDate = bitacora.displayDate.trim().take(20).ifBlank {
      val parts = cleanDateKey.split("-")
      if (parts.size == 3) "${parts[2]}/${parts[1]}/${parts[0]}" else cleanDateKey
    }
    val targetEmail = bitacora.userEmail.trim().lowercase(Locale.ROOT).ifBlank { actorEmail }.take(120)
    val targetName = bitacora.userName.trim().ifBlank { targetEmail.substringBefore("@") }.take(100)
    val targetUserId = bitacora.userId.trim().ifBlank {
      if (targetEmail == actorEmail) uid else attendanceMemberKeyId(targetEmail)
    }.take(128)
    val normalizedEntries = applySection11TransferOtRules(bitacora.entries).take(40)
    val totals = computeBitacoraDayTotals(normalizedEntries)
    val resolvedSourceProj = bitacora.sourceProjectId.trim().takeIf { it.isNotBlank() }
      ?: fallbackSourceProjectId.trim().takeIf { it.isNotBlank() }
      ?: STANDALONE_OFICINA_PROJECT_ID
    val docId = bitacora.id.trim().ifBlank { bitacoraDocId(cleanDateKey, targetEmail) }.take(128)
    val docRef = attendanceBitacorasCollection().document(docId)
    val path = "attendanceBitacoras/$docId"

    return try {
      val existingSnap = getDocumentCacheFirstOrNull(docRef)
      val existingCreatedAt = existingSnap?.getTimestamp("createdAt")
      val ownerToStore = existingSnap?.getString("ownerId")?.takeIf { it.isNotBlank() } ?: uid
      val nowMs = System.currentTimeMillis()
      val payload = buildMap<String, Any> {
        put("ownerId", ownerToStore)
        put("sourceProjectId", resolvedSourceProj.take(128))
        put("userId", targetUserId)
        put("userEmail", targetEmail)
        put("userName", targetName)
        if (bitacora.userCode.isNotBlank()) put("userCode", bitacora.userCode.trim().take(30))
        put("dateKey", cleanDateKey)
        put("displayDate", cleanDisplayDate)
        put("monthKey", cleanMonthKey)
        put("primaryProjectId", bitacora.primaryProjectId.trim().take(128))
        put("primaryProjectName", bitacora.primaryProjectName.trim().take(120))
        put("primaryCostCenter", bitacora.primaryCostCenter.trim().take(120))
        put("entryTime", normalizeTimeHhMm(bitacora.entryTime))
        put("lunchTime", normalizeTimeHhMm(bitacora.lunchTime))
        put("exitTime", normalizeTimeHhMm(bitacora.exitTime))
        put("totalEffectiveMinutes", totals.effectiveMinutes.coerceIn(0, 1440))
        put("deviationMinutes", totals.deviationMinutes.coerceIn(0, 1440))
        put("standbyMinutes", totals.standbyMinutes.coerceIn(0, 1440))
        put("overtime50Minutes", totals.overtime50Minutes.coerceIn(0, 1440))
        put("overtime100Minutes", totals.overtime100Minutes.coerceIn(0, 1440))
        put("isFullDayAbsence", totals.isFullDayAbsence)
        put("absenceCode", totals.absenceCode.take(10))
        put("syncedWorkType", bitacora.syncedWorkType.ifBlank { AttendanceWorkType.PROYECTO.name })
        put("syncedModality", bitacora.syncedModality.ifBlank { AttendanceModality.NORMAL.name })
        put("markedByEmail", actorEmail.take(120))
        put("markedByName", bitacora.markedByName.trim().ifBlank { targetName }.take(100))
        put("approvedByEmail", bitacora.approvedByEmail.trim().lowercase(Locale.ROOT).take(120))
        put("approvedByName", bitacora.approvedByName.trim().take(100))
        put("updatedAtMillis", nowMs)
        put("entries", normalizedEntries.map { it.toMap() })
        put("createdAt", existingCreatedAt ?: FieldValue.serverTimestamp())
        put("updatedAt", FieldValue.serverTimestamp())
      }
      if (existingSnap?.exists() == true) {
        val updateMap = payload.toMutableMap().apply {
          remove("ownerId")
          remove("userEmail")
          remove("dateKey")
          remove("createdAt")
        }
        docRef.update(updateMap).awaitQueued()
      } else {
        docRef.set(payload).awaitQueued()
      }
      Result.success(
        bitacora.copy(
          id = docId,
          ownerId = ownerToStore,
          sourceProjectId = resolvedSourceProj,
          userId = targetUserId,
          userEmail = targetEmail,
          userName = targetName,
          dateKey = cleanDateKey,
          displayDate = cleanDisplayDate,
          monthKey = cleanMonthKey,
          totalEffectiveMinutes = totals.effectiveMinutes,
          deviationMinutes = totals.deviationMinutes,
          standbyMinutes = totals.standbyMinutes,
          overtime50Minutes = totals.overtime50Minutes,
          overtime100Minutes = totals.overtime100Minutes,
          isFullDayAbsence = totals.isFullDayAbsence,
          absenceCode = totals.absenceCode,
          updatedAtMillis = nowMs,
          entries = normalizedEntries,
        )
      )
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.WRITE, path)
      Result.failure(e)
    }
  }

  suspend fun deleteDailyBitacora(bitacoraId: String): Result<Unit> {
    runCatching { requireUserId() }.getOrElse { return Result.failure(it) }
    val cleanId = bitacoraId.trim()
    if (cleanId.isBlank()) return Result.failure(IllegalArgumentException("ID de bitácora inválido."))
    val path = "attendanceBitacoras/$cleanId"
    return try {
      attendanceBitacorasCollection().document(cleanId).delete().awaitQueued()
      Result.success(Unit)
    } catch (e: CancellationException) {
      throw e
    } catch (e: Exception) {
      handleFirestoreError(e, OperationType.DELETE, path)
      Result.failure(e)
    }
  }

  fun observeEmailDispatches(uid: String): Flow<List<EmailDispatchServerRecord>> {
    val cleanUid = uid.trim()
    if (cleanUid.isBlank() || auth.currentUser?.uid != cleanUid) {
      return flow { emit(emptyList()) }
    }
    return db.collection("rendiciones_envios")
      .whereEqualTo("requesterUid", cleanUid)
      .snapshots(MetadataChanges.INCLUDE)
      .map { snap ->
        snap.documents.mapNotNull { doc ->
          runCatching {
            doc.toObject(EmailDispatchServerRecord::class.java)?.let { rec ->
              if (rec.idRendicion.isBlank()) rec.copy(idRendicion = doc.id) else rec
            }
          }.getOrNull()
        }.sortedByDescending { maxOf(it.fechaEnvioMillis, it.updatedAtMillis) }
      }
      .catch { error ->
        logFlowError(error, OperationType.LIST, "rendiciones_envios", cleanUid)
        emit(emptyList())
      }
  }

  private fun logFlowError(
    error: Throwable,
    op: OperationType,
    path: String,
    uid: String,
  ) {
    val firestoreError = generateSequence(error) { it.cause }
      .filterIsInstance<FirebaseFirestoreException>()
      .firstOrNull()
    if (firestoreError == null && error is CancellationException) return
    val exceptionToLog = firestoreError ?: (error as? Exception)
    if (exceptionToLog != null && auth.currentUser?.uid == uid) {
      handleFirestoreError(exceptionToLog, op, path)
    }
  }
}
