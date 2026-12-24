package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppPreferencesStore
import com.example.data.BackupBundle
import com.example.data.BackupCodec
import com.example.data.BackupRestoreMode
import com.example.data.BackupRestoreSummary
import com.example.data.ExpenseDispatchOutbox
import com.example.data.PendingApprovalAction
import com.example.data.TurbineWorkRepository
import com.example.export.ExpensePdfExporter
import com.example.export.ExpensePhotoHelper
import com.example.model.AdminTier
import com.example.model.AppReleaseInfo
import com.example.model.ApprovalRequestType
import com.example.model.ApprovalResolutionStatus
import com.example.model.ApprovalStatus
import com.example.model.AttendanceApprovalRequest
import com.example.model.AttendanceCrew
import com.example.model.AttendanceMarkingSettings
import com.example.model.AttendanceModality
import com.example.model.AttendanceRecord
import com.example.model.AttendanceReminderConfig
import com.example.model.AttendanceWorkType
import com.example.model.BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE
import com.example.model.BackupRecord
import com.example.model.BitacoraCatalog
import com.example.model.BitacoraHourType
import com.example.model.BitacoraSegment
import com.example.model.DailyBitacora
import com.example.model.applySection11TransferOtRules
import com.example.model.bitacoraDocId
import com.example.model.computeBitacoraDayTotals
import com.example.model.computeClassicAttendanceSyncSummary
import com.example.model.initialActivityCodeForWorkType
import com.example.model.snapHhMmToQuarterHour
import com.example.model.sortBitacoraSegments
import com.example.model.CollaboratorDirectoryEntry
import com.example.model.CollaboratorRole
import com.example.model.ConsumableDailyDraftInput
import com.example.model.ConsumableList
import com.example.model.ConsumableTemplate
import com.example.model.ConsumableTemplateItem
import com.example.model.CrewMember
import com.example.model.CustomAttendanceActivity
import com.example.model.DeletedTaskEntry
import com.example.model.EffectiveUserCapabilities
import com.example.model.EmailDispatchServerRecord
import com.example.model.EmailDispatchStatus
import com.example.model.InventoryBackupRecord
import com.example.model.InventoryBrand
import com.example.model.InventoryCategory
import com.example.model.InventoryCondition
import com.example.model.InventoryDestinationType
import com.example.model.InventoryEgresoReason
import com.example.model.InventoryExcelImportReport
import com.example.model.InventoryExcelParseResult
import com.example.model.InventoryIngresoReason
import com.example.model.InventoryItem
import com.example.model.InventoryMovement
import com.example.model.InventoryRequest
import com.example.model.InventoryRequestLine
import com.example.model.InventoryUnit
import com.example.model.OvertimePolicy
import com.example.model.Project
import com.example.model.ProjectInventoryItem
import com.example.model.ProjectInventoryOrigin
import com.example.model.ProjectTask
import com.example.model.ProjectType
import com.example.model.RolePreviewOption
import com.example.model.STANDALONE_BODEGA_PROJECT_ID
import com.example.model.STANDALONE_OFICINA_PROJECT_ID
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseAuthorizationStatus
import com.example.model.ExpenseReceiptPhoto
import com.example.model.ExpenseReport
import com.example.model.ExpenseWallet
import com.example.model.ExpenseWalletTransaction
import com.example.model.OFFLINE_DISPATCH_SAVED_NOTICE
import com.example.model.OutboxDispatchItem
import com.example.model.UserExpenseProfile
import com.example.model.buildExpenseReportEmailSubject
import com.example.model.currentTodayDateKey
import com.example.model.formatClpCurrency
import com.example.model.generateUniqueDispatchId
import com.example.model.WorkerProfile
import com.example.model.WorkspaceAdminsConfig
import com.example.model.WorkspaceCodeCatalog
import com.example.model.WorkspaceExpenseSettings
import com.example.model.allowsCrewSelection
import com.example.model.buildAppReleaseTelegramHtmlMessage
import com.example.model.buildAttendanceTelegramHtmlMessage
import com.example.model.canDirectProjectEntryOnProject
import com.example.model.createStandaloneAttendanceProject
import com.example.model.deduplicateCrewMembersByEmailAndName
import com.example.model.eligibleConsumableProjectsForUser
import com.example.model.formatLunchWindow
import com.example.model.isAttendanceEligibleIdentity
import com.example.model.isOfficialBodegueroMember
import com.example.model.isStandaloneAttendanceProjectId
import com.example.model.normalizeUserCode
import com.example.model.predefinedProjectCrewMembers
import com.example.model.resolveAttendanceDayReminderMarkStatus
import com.example.model.resolveWorkerProfileForIdentity
import com.example.model.scheduledWindowForPolicyDate
import com.example.model.suggestCrewFromPreviousDay
import com.example.notifications.AttendanceReminderManager
import com.example.telegram.TelegramBotClient
import com.example.telegram.TelegramDailyDispatcher
import com.example.update.ApkDownloadState
import com.example.update.ApkUpdateDownloader
import com.example.update.readInstalledAppPackageInfo
import java.lang.ref.WeakReference
import com.example.ui.theme.ThemeMode
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestoreException
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectsViewModel(
  private val repository: TurbineWorkRepository,
  private val preferencesStore: AppPreferencesStore,
  private val currentUserId: String,
  private val currentUserEmail: String,
  private val currentUserDisplayName: String = "",
) : ViewModel() {

  private val projectsReloadTrigger = MutableStateFlow(0)

  private val rawProjectsState: StateFlow<UiState<List<Project>>> =
    projectsReloadTrigger
      .flatMapLatest {
        repository.observeProjects(currentUserId, currentUserEmail)
          .map<List<Project>, UiState<List<Project>>> { UiState.Success(it) }
          .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
              .filterIsInstance<FirebaseFirestoreException>()
              .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w(TAG, "Error observing projects", rootError)
            emit(UiState.Error(rootError.localizedMessage ?: "No se pudieron cargar los proyectos."))
          }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  fun retryProjectsSync() {
    viewModelScope.launch {
      runCatching { Firebase.auth.currentUser?.getIdToken(true)?.await() }
      projectsReloadTrigger.value += 1
    }
  }

  val projectsState: StateFlow<UiState<List<Project>>> =
    rawProjectsState
      .map { state ->
        when (state) {
          is UiState.Loading -> UiState.Loading
          is UiState.Error -> state
          is UiState.Success -> UiState.Success(state.data.filter { !it.deleted })
        }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  val trashedProjectsState: StateFlow<List<Project>> =
    rawProjectsState
      .map { state ->
        (state as? UiState.Success)?.data
          ?.filter { it.deleted }
          ?.sortedByDescending { it.deletedAtMillis }
          ?: emptyList()
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val isAnyProjectAdmin: StateFlow<Boolean> =
    projectsState
      .map { state ->
        val activeProjects = (state as? UiState.Success)?.data ?: emptyList()
        activeProjects.any { it.isAdmin(currentUserEmail, currentUserId) }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = false,
      )

  val rawWorkerProfilesState: StateFlow<UiState<List<WorkerProfile>>> =
    projectsReloadTrigger
      .flatMapLatest {
        repository.observeWorkerProfiles(currentUserEmail, includeAdminManaged = true)
          .map<List<WorkerProfile>, UiState<List<WorkerProfile>>> { UiState.Success(it) }
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UiState.Loading,
      )

  val workerProfilesState: StateFlow<List<WorkerProfile>> =
    rawWorkerProfilesState
      .map { (it as? UiState.Success)?.data ?: emptyList() }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val workerProfilesLoaded: StateFlow<Boolean> =
    rawWorkerProfilesState
      .map { it is UiState.Success }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = false,
      )

  val workspaceAdminsConfig: StateFlow<WorkspaceAdminsConfig> =
    repository.observeWorkspaceAdmins()
      .catch { error ->
        Log.w(TAG, "Error observing workspace admins", error)
        emit(WorkspaceAdminsConfig())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = WorkspaceAdminsConfig(),
      )

  val inventoryItemsState: StateFlow<List<InventoryItem>> =
    repository.observeInventoryItems()
      .catch { error ->
        Log.w(TAG, "Error observing inventory items", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val inventoryBrandsState: StateFlow<List<InventoryBrand>> =
    repository.observeInventoryBrands()
      .catch { error ->
        Log.w(TAG, "Error observing inventory brands", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val inventoryMovementsState: StateFlow<List<InventoryMovement>> =
    repository.observeInventoryMovements()
      .catch { error ->
        Log.w(TAG, "Error observing inventory movements", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val inventoryBackupsState: StateFlow<List<InventoryBackupRecord>> =
    repository.observeInventoryBackups()
      .catch { error ->
        Log.w(TAG, "Error observing inventory backups", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  private val _inventoryCartLines = MutableStateFlow<List<InventoryRequestLine>>(emptyList())
  val inventoryCartLines: StateFlow<List<InventoryRequestLine>> = _inventoryCartLines.asStateFlow()

  private val _consumableProjectTasksId = MutableStateFlow("")

  fun setConsumableProjectTasksProjectId(projectId: String) {
    val clean = projectId.trim()
    if (_consumableProjectTasksId.value != clean) {
      _consumableProjectTasksId.value = clean
    }
  }

  val consumableProjectTasksState: StateFlow<List<ProjectTask>> =
    _consumableProjectTasksId
      .flatMapLatest { pid ->
        if (pid.isBlank()) flowOf(emptyList())
        else repository.observeTasks(currentUserId, currentUserEmail, pid)
      }
      .catch { error ->
        Log.w(TAG, "Error observing consumable project tasks", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  private val approvalInboxRefreshTrigger = MutableStateFlow(0)

  fun refreshApprovalInboxListeners() {
    approvalInboxRefreshTrigger.value += 1
  }

  private data class ApprovalSubscriptionKey(
    val isAdminManaged: Boolean,
    val isWorkspaceUnfiltered: Boolean,
    val canApprove: Boolean,
    val isDisabledInWorkspace: Boolean,
    val refreshSeq: Int,
  )

  private val approvalSubscriptionKey: StateFlow<ApprovalSubscriptionKey> =
    combine(
      projectsState,
      workerProfilesState,
      workspaceAdminsConfig,
      approvalInboxRefreshTrigger,
    ) { state, fichas, adminsCfg, refreshSeq ->
      val activeProjects = (state as? UiState.Success)?.data ?: emptyList()
      val cleanSelf = currentUserEmail.trim().lowercase(Locale.ROOT)
      val selfFicha = fichas.firstOrNull { it.normalizedEmail == cleanSelf }
      val isProjNonCorpAdmin = activeProjects.any {
        it.isAdmin(currentUserEmail, currentUserId) &&
          it.adminTierForEmail(currentUserEmail) != AdminTier.CORPORATE
      }
      val isFichaApprover = selfFicha != null &&
        selfFicha.resolvedRole.isAdminRole &&
        selfFicha.resolvedAdminTier != AdminTier.CORPORATE
      val isListedInWorkspace = cleanSelf.isNotBlank() &&
        (cleanSelf in adminsCfg.approverEmails || cleanSelf in adminsCfg.platinumEmails)
      val isDisabledInWorkspace = cleanSelf.isNotBlank() &&
        cleanSelf in adminsCfg.disabledAttendanceApproverEmails
      val canApproveSelf = (selfFicha?.canApproveAttendance != false) && !isDisabledInWorkspace
      ApprovalSubscriptionKey(
        isAdminManaged = isProjNonCorpAdmin || isFichaApprover || isListedInWorkspace,
        isWorkspaceUnfiltered = isListedInWorkspace && canApproveSelf,
        canApprove = canApproveSelf,
        isDisabledInWorkspace = isDisabledInWorkspace,
        refreshSeq = refreshSeq,
      )
    }
      .distinctUntilChanged()
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = ApprovalSubscriptionKey(
          isAdminManaged = false,
          isWorkspaceUnfiltered = false,
          canApprove = true,
          isDisabledInWorkspace = false,
          refreshSeq = 0,
        ),
      )

  val allAttendanceState: StateFlow<List<AttendanceRecord>> =
    combine(
      combine(
        projectsState,
        approvalSubscriptionKey.map { it.canApprove to it.refreshSeq }.distinctUntilChanged(),
      ) { state, refreshTuple ->
        val activeProjects = (state as? UiState.Success)?.data ?: emptyList()
        activeProjects to refreshTuple
      }.flatMapLatest { (activeProjects, _) ->
        if (activeProjects.isEmpty()) flowOf(emptyList())
        else repository.observeAllProjectsAttendance(activeProjects, currentUserEmail)
      },
      approvalSubscriptionKey.flatMapLatest { key ->
        repository.observeStandaloneAttendance(
          userEmail = currentUserEmail,
          includeAdminManaged = key.isAdminManaged || key.isWorkspaceUnfiltered,
          includeWorkspaceUnfiltered = key.isWorkspaceUnfiltered,
        )
      },
    ) { projectRecords, standaloneRecords ->
      (projectRecords + standaloneRecords)
        .distinctBy { it.uniqueRecordKey }
        .sortedByDescending { it.dateKey }
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val allCrewsState: StateFlow<List<AttendanceCrew>> =
    projectsState
      .flatMapLatest { state ->
        val activeProjects = (state as? UiState.Success)?.data ?: emptyList()
        if (activeProjects.isEmpty()) flowOf(emptyList())
        else repository.observeAllProjectsCrews(activeProjects, currentUserEmail)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val allApprovalRequestsState: StateFlow<List<AttendanceApprovalRequest>> =
    combine(
      combine(
        projectsState,
        approvalSubscriptionKey.map { it.canApprove to it.refreshSeq }.distinctUntilChanged(),
      ) { state, refreshTuple ->
        val activeProjects = (state as? UiState.Success)?.data ?: emptyList()
        activeProjects to refreshTuple
      }.flatMapLatest { (activeProjects, _) ->
        if (activeProjects.isEmpty()) flowOf(emptyList())
        else repository.observeAllProjectsApprovalRequests(activeProjects, currentUserEmail)
      },
      approvalSubscriptionKey.flatMapLatest { key ->
        repository.observeStandaloneApprovalRequests(
          userEmail = currentUserEmail,
          includeAdminManaged = key.isAdminManaged || key.isWorkspaceUnfiltered,
          includeWorkspaceUnfiltered = key.isWorkspaceUnfiltered,
        )
      },
    ) { projectReqs, standaloneReqs ->
      (projectReqs + standaloneReqs)
        .distinctBy { "${it.projectId}_${it.id}" }
        .sortedByDescending { it.requestedAtMillis }
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val backupsState: StateFlow<List<BackupRecord>> =
    repository.observeBackups(currentUserId)
      .catch { error ->
        Log.w(TAG, "Error observing backups", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val appReleaseInfo: StateFlow<AppReleaseInfo?> =
    repository.observeAppReleaseConfig()
      .catch { error ->
        Log.w(TAG, "Error observing app release config", error)
        emit(null)
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null,
      )

  val workspaceExpenseSettings: StateFlow<WorkspaceExpenseSettings> =
    repository.observeWorkspaceExpenseSettings()
      .catch { error ->
        Log.w(TAG, "Error observing expense settings", error)
        emit(WorkspaceExpenseSettings())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = WorkspaceExpenseSettings(),
      )

  val userExpenseProfileState: StateFlow<UserExpenseProfile> =
    repository.observeUserExpenseProfile(currentUserId)
      .catch { error ->
        Log.w(TAG, "Error observing user expense profile", error)
        emit(UserExpenseProfile(userId = currentUserId))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = UserExpenseProfile(userId = currentUserId),
      )

  val expenseReportsState: StateFlow<List<ExpenseReport>> =
    repository.observeUserExpenseReports(currentUserId)
      .catch { error ->
        Log.w(TAG, "Error observing expense reports", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val expenseReceiptPhotosState: StateFlow<Map<String, List<ExpenseReceiptPhoto>>> =
    preferencesStore.expenseReceiptPhotosByReport
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyMap(),
      )

  val expenseWalletState: StateFlow<ExpenseWallet> =
    repository.observeExpenseWallet(currentUserId)
      .catch { error ->
        Log.w(TAG, "Error observing expense wallet", error)
        emit(ExpenseWallet(id = currentUserId, userId = currentUserId))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = ExpenseWallet(id = currentUserId, userId = currentUserId),
      )

  val expenseWalletTransactionsState: StateFlow<List<ExpenseWalletTransaction>> =
    repository.observeExpenseWalletTransactions(currentUserId)
      .catch { error ->
        Log.w(TAG, "Error observing expense wallet transactions", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  private val _rolePreviewOption = MutableStateFlow<RolePreviewOption?>(null)
  val rolePreviewOption: StateFlow<RolePreviewOption?> = _rolePreviewOption.asStateFlow()

  val effectiveCapabilities: StateFlow<EffectiveUserCapabilities> =
    combine(
      rawProjectsState,
      rawWorkerProfilesState,
      backupsState,
      _rolePreviewOption,
      workspaceAdminsConfig,
    ) { rawProj, rawFichas, backups, preview, adminsCfg ->
      val allProjects = (rawProj as? UiState.Success)?.data ?: emptyList()
      val activeProjects = allProjects.filter { !it.deleted }
      val fichas = (rawFichas as? UiState.Success)?.data ?: emptyList()
      val isLoading = rawProj is UiState.Loading || rawFichas is UiState.Loading
      val cleanSelfEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
      val selfFicha = fichas.firstOrNull { it.normalizedEmail == cleanSelfEmail }
      val hasSelfFicha = cleanSelfEmail.isNotBlank() && selfFicha != null
      val hasAccess = allProjects.isNotEmpty() || backups.isNotEmpty() || hasSelfFicha

      val realTier = computeRealAdminTier(activeProjects, fichas)
      val realIsAdmin = activeProjects.any { it.isAdmin(currentUserEmail, currentUserId) } || realTier != null
      val isRealPlatinum = realTier == AdminTier.PLATINUM
      val activePreview = if (isRealPlatinum) preview else null
      val realIsSupervisor = activeProjects.any { it.isSupervisor(currentUserEmail) } ||
        selfFicha?.resolvedRole == CollaboratorRole.SUPERVISOR
      val realIsOfficialBodeguero = selfFicha?.resolvedRole == CollaboratorRole.BODEGUERO ||
        (activeProjects.any { it.isBodeguero(currentUserEmail) } &&
          selfFicha?.resolvedRole != CollaboratorRole.EDITOR &&
          selfFicha?.resolvedRole != CollaboratorRole.VIEWER)
      val realIsTempBodeguero = selfFicha?.temporaryWarehouseKeeper == true

      val effectiveAdmin = when {
        activePreview != null -> activePreview.simulatedRole.isAdminRole
        else -> realIsAdmin
      }
      val effectiveSupervisor = when {
        activePreview != null -> activePreview.simulatedRole == CollaboratorRole.SUPERVISOR
        else -> realIsSupervisor
      }
      val effectiveOfficialBodeguero = when {
        activePreview != null -> activePreview.simulatedRole == CollaboratorRole.BODEGUERO
        else -> realIsOfficialBodeguero
      }
      val effectiveTempBodeguero = when {
        activePreview != null -> false
        else -> realIsTempBodeguero
      }
      val effectiveBodeguero = effectiveOfficialBodeguero || effectiveTempBodeguero
      val effectiveTier = when {
        activePreview != null -> activePreview.simulatedAdminTier
        else -> realTier
      }
      val realCanApproveAttendance = realIsAdmin &&
        realTier != AdminTier.CORPORATE &&
        (selfFicha?.canApproveAttendance != false) &&
        cleanSelfEmail !in adminsCfg.disabledAttendanceApproverEmails
      val effectiveCanApproveAttendance = when {
        activePreview != null ->
          activePreview.simulatedRole.isAdminRole && activePreview.simulatedAdminTier != AdminTier.CORPORATE
        else -> realCanApproveAttendance
      }
      EffectiveUserCapabilities(
        isRealPlatinum = isRealPlatinum,
        realAdminTier = realTier,
        activePreview = activePreview,
        isAnyAdminReal = realIsAdmin,
        isAnyAdminEffective = effectiveAdmin,
        isAnySupervisorEffective = effectiveSupervisor,
        effectiveAdminTier = effectiveTier,
        isWorkspaceLoading = isLoading,
        hasWorkspaceAccess = if (rawProj is UiState.Error) true else hasAccess,
        isBodegueroEffective = effectiveBodeguero,
        isTemporaryBodeguero = effectiveTempBodeguero,
        isOfficialBodeguero = effectiveOfficialBodeguero,
        canApproveAttendance = effectiveCanApproveAttendance,
      )
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
      initialValue = EffectiveUserCapabilities(isWorkspaceLoading = true, hasWorkspaceAccess = false),
    )

  val expenseAdvancesState: StateFlow<List<ExpenseAdvanceRequest>> =
    combine(workspaceExpenseSettings, effectiveCapabilities) { settings, caps ->
      Triple(
        settings.isFinanceHead(currentUserEmail),
        settings.isAccountingHead(currentUserEmail),
        caps.isPlatinumEffective,
      )
    }
      .distinctUntilChanged()
      .flatMapLatest { (isFin, isAcc, isPlat) ->
        repository.observeExpenseAdvancesForActor(
          uid = currentUserId,
          email = currentUserEmail,
          isFinanceHead = isFin,
          isAccountingHead = isAcc,
          isPlatinum = isPlat,
        )
      }
      .catch { error ->
        Log.w(TAG, "Error observing expense advances", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val expenseAuthorizationsState: StateFlow<List<ExpenseAuthorizationRequest>> =
    combine(workspaceExpenseSettings, effectiveCapabilities) { settings, caps ->
      settings.isAccountingHead(currentUserEmail) ||
        settings.isFinanceHead(currentUserEmail) ||
        settings.isOwnerHead(currentUserEmail) ||
        caps.isPlatinumEffective
    }
      .distinctUntilChanged()
      .flatMapLatest { includeFull ->
        repository.observeExpenseAuthorizations(
          uid = currentUserId,
          email = currentUserEmail,
          includeAccountingTray = includeFull,
          includeFullTray = includeFull,
        )
      }
      .catch { error ->
        Log.w(TAG, "Error observing expense authorizations", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val outboxDispatchesState: StateFlow<List<OutboxDispatchItem>> = ExpenseDispatchOutbox.items

  val serverEmailDispatchesState: StateFlow<List<EmailDispatchServerRecord>> =
    projectsReloadTrigger
      .flatMapLatest {
        repository.observeEmailDispatches(currentUserId)
      }
      .catch { error ->
        Log.w(TAG, "Error observing rendiciones_envios", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val inventoryRequestsState: StateFlow<List<InventoryRequest>> =
    effectiveCapabilities
      .map { caps -> caps.isBodegueroEffective || (caps.effectiveAdminTier != AdminTier.CORPORATE && caps.isPlatinumEffective) }
      .distinctUntilChanged()
      .flatMapLatest { includeAll ->
        repository.observeInventoryRequests(currentUserEmail, includeAllWarehouse = includeAll)
      }
      .catch { error ->
        Log.w(TAG, "Error observing inventory requests", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val projectInventoryState: StateFlow<List<ProjectInventoryItem>> =
    combine(
      projectsState,
      effectiveCapabilities.map { caps ->
        caps.isBodegueroEffective || (caps.effectiveAdminTier != AdminTier.CORPORATE && caps.isPlatinumEffective)
      }.distinctUntilChanged(),
    ) { state, includeAll ->
      val activeProjects = (state as? UiState.Success)?.data ?: emptyList()
      activeProjects to includeAll
    }
      .flatMapLatest { (activeProjects, includeAll) ->
        if (activeProjects.isEmpty()) flowOf(emptyList())
        else repository.observeAllProjectsInventory(activeProjects, currentUserEmail, includeAllWarehouse = includeAll)
      }
      .catch { error ->
        Log.w(TAG, "Error observing project inventory", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val consumableListsState: StateFlow<List<ConsumableList>> =
    combine(
      projectsState,
      effectiveCapabilities.map { caps ->
        caps.isBodegueroEffective || (caps.effectiveAdminTier != AdminTier.CORPORATE && caps.isPlatinumEffective)
      }.distinctUntilChanged(),
    ) { state, includeAll ->
      val activeProjects = (state as? UiState.Success)?.data ?: emptyList()
      activeProjects to includeAll
    }
      .flatMapLatest { (activeProjects, includeAll) ->
        if (activeProjects.isEmpty()) flowOf(emptyList())
        else repository.observeAllProjectsConsumableLists(activeProjects, currentUserEmail, includeAllWarehouse = includeAll)
      }
      .catch { error ->
        Log.w(TAG, "Error observing consumable lists", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val consumableTemplatesState: StateFlow<List<ConsumableTemplate>> =
    repository.observeConsumableTemplates()
      .map { remote -> listOf(BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE) + remote }
      .catch { error ->
        Log.w(TAG, "Error observing consumable templates", error)
        emit(listOf(BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE))
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = listOf(BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE),
      )

  val collaboratorDirectory: StateFlow<List<CollaboratorDirectoryEntry>> =
    combine(projectsState, workerProfilesState) { state, fichas ->
      val activeProjects = (state as? UiState.Success)?.data ?: emptyList()
      buildCollaboratorDirectory(activeProjects, fichas)
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val themeMode: StateFlow<ThemeMode> =
    preferencesStore.themeMode
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = ThemeMode.SYSTEM,
      )

  val lastAutoBackupMillis: StateFlow<Long> =
    preferencesStore.lastAutoBackupMillis
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = 0L,
      )

  val collapsedAttendanceSections: StateFlow<Set<String>> =
    preferencesStore.collapsedAttendanceSections
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptySet(),
      )

  val selectedTypeFilter: StateFlow<ProjectType?> =
    preferencesStore.lastOverviewTypeFilter
      .map { raw -> raw?.let { name -> ProjectType.entries.firstOrNull { it.name == name } } }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null,
      )

  val selectedAttendanceProjectId: StateFlow<String?> =
    preferencesStore.lastAttendanceProjectId
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null,
      )

  val selectedAttendanceViewModeName: StateFlow<String?> =
    preferencesStore.lastAttendanceViewMode
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = null,
      )

  private val _isAttendanceAdvancedMode = MutableStateFlow(false)
  val isAttendanceAdvancedMode: StateFlow<Boolean> =
    combine(_isAttendanceAdvancedMode, effectiveCapabilities) { requested, caps ->
      requested && caps.isPlatinumEffective
    }.stateIn(
      scope = viewModelScope,
      started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
      initialValue = false,
    )

  fun setAttendanceAdvancedMode(enabled: Boolean) {
    if (enabled && !effectiveCapabilities.value.isPlatinumEffective) {
      _isAttendanceAdvancedMode.value = false
      _feedbackMessage.value = "El Modo Avanzado está habilitado únicamente para Administrativo Platinum."
      return
    }
    _isAttendanceAdvancedMode.value = enabled
  }

  val attendanceBitacorasState: StateFlow<List<DailyBitacora>> =
    combine(effectiveCapabilities, workspaceAdminsConfig) { caps, adminsCfg ->
      val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
      caps.isPlatinumEffective to (cleanEmail.isNotBlank() && cleanEmail in adminsCfg.platinumEmails)
    }
      .distinctUntilChanged()
      .flatMapLatest { (isPlatEffective, isWsPlat) ->
        if (!isPlatEffective) flowOf(emptyList())
        else repository.observeAttendanceBitacoras(currentUserEmail, isWorkspacePlatinum = isWsPlat)
      }
      .catch { error ->
        Log.w(TAG, "Error observing attendance bitacoras", error)
        emit(emptyList())
      }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val overtimePolicy: StateFlow<OvertimePolicy> =
    preferencesStore.overtimePolicy
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = OvertimePolicy.defaultSchedulePolicy(),
      )

  val acknowledgedApprovalKeys: StateFlow<Set<String>> =
    preferencesStore.acknowledgedApprovalKeys
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptySet(),
      )

  val notifiedApprovalKeys: StateFlow<Set<String>> =
    preferencesStore.notifiedApprovalKeys
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptySet(),
      )

  val pendingApprovalQueue: StateFlow<List<PendingApprovalAction>> =
    preferencesStore.pendingApprovalQueue
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyList(),
      )

  val overtimePolicyByProject: StateFlow<Map<String, OvertimePolicy>> =
    combine(
      projectsState,
      repository.observeWorkspaceSchedules(),
      preferencesStore.overtimePolicyByProject,
      preferencesStore.overtimePolicy,
    ) { state, workspaceSchedules, localMap, fallbackPolicy ->
      val projects = (state as? UiState.Success)?.data ?: emptyList()
      val merged = HashMap<String, OvertimePolicy>(projects.size + localMap.size + 4)
      merged.putAll(localMap)
      merged[STANDALONE_OFICINA_PROJECT_ID] =
        workspaceSchedules[STANDALONE_OFICINA_PROJECT_ID]
          ?: localMap[STANDALONE_OFICINA_PROJECT_ID]
          ?: fallbackPolicy
      merged[STANDALONE_BODEGA_PROJECT_ID] =
        workspaceSchedules[STANDALONE_BODEGA_PROJECT_ID]
          ?: localMap[STANDALONE_BODEGA_PROJECT_ID]
          ?: fallbackPolicy
      projects.forEach { proj ->
        merged[proj.id] = proj.overtimePolicy ?: localMap[proj.id] ?: fallbackPolicy
      }
      merged
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = emptyMap(),
      )

  val workspaceCodeCatalog: StateFlow<WorkspaceCodeCatalog> =
    combine(
      repository.observeWorkspaceCodeCatalog(),
      preferencesStore.workspaceCodeCatalog,
    ) { remoteCatalog, localCatalog ->
      val hasRemote = remoteCatalog.activityCodes.isNotEmpty() || remoteCatalog.customActivities.isNotEmpty()
      if (hasRemote) remoteCatalog else localCatalog
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = WorkspaceCodeCatalog(),
      )

  val attendanceMarkingSettings: StateFlow<AttendanceMarkingSettings> =
    combine(
      repository.observeWorkspaceAttendanceSettings(),
      preferencesStore.attendanceMarkingSettings,
    ) { remoteSettings, localSettings ->
      remoteSettings ?: localSettings
    }
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = AttendanceMarkingSettings(),
      )

  val attendanceReminderConfig: StateFlow<AttendanceReminderConfig> =
    preferencesStore.attendanceReminderConfig
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = AttendanceReminderConfig(),
      )

  val dismissedAppReleaseKey: StateFlow<String> =
    preferencesStore.dismissedAppReleaseKey
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = "",
      )

  val completedAppReleaseKey: StateFlow<String> =
    preferencesStore.completedAppReleaseKey
      .stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MILLIS),
        initialValue = "",
      )

  fun dismissAppRelease(release: AppReleaseInfo) {
    val key = release.releaseKey()
    if (key.isBlank()) return
    viewModelScope.launch {
      preferencesStore.setDismissedAppReleaseKey(key)
    }
  }

  fun noteUpdateInstallInitiated(context: Context, release: AppReleaseInfo) {
    val appCtx = context.applicationContext
    appContextRef = WeakReference(appCtx)
    val installedInfo = readInstalledAppPackageInfo(appCtx)
    val relKey = release.releaseKey()
    if (relKey.isBlank()) return
    viewModelScope.launch {
      preferencesStore.setPendingUpdateInstall(
        releaseKey = relKey,
        prevPackageLastUpdateTimeMillis = installedInfo.lastUpdateTimeMillis,
      )
    }
  }

  fun markAppReleaseCompleted(release: AppReleaseInfo) {
    val relKey = release.releaseKey()
    if (relKey.isBlank()) return
    viewModelScope.launch {
      preferencesStore.setCompletedAppReleaseKey(relKey)
      appContextRef?.get()?.let { ApkUpdateDownloader.clearCachedUpdates(it) }
      ApkUpdateDownloader.reset()
      _feedbackMessage.value = "Actualización v${release.latestVersionName} marcada como instalada"
    }
  }

  fun syncInstalledAppUpdateStatus(context: Context) {
    val appCtx = context.applicationContext
    appContextRef = WeakReference(appCtx)
    val installedInfo = readInstalledAppPackageInfo(appCtx)
    viewModelScope.launch {
      val pendingKey = preferencesStore.pendingUpdateInstallReleaseKey.first()
      val prevUpdateMs = preferencesStore.pendingUpdateInstallPrevUpdateTime.first()
      val currentRelease = appReleaseInfo.value
      val pendingMatchesCurrent = currentRelease == null ||
        pendingKey == currentRelease.releaseKey() ||
        pendingKey == currentRelease.legacyReleaseKey()
      if (pendingKey.isNotBlank() &&
        pendingMatchesCurrent &&
        prevUpdateMs > 0L &&
        installedInfo.lastUpdateTimeMillis > prevUpdateMs
      ) {
        preferencesStore.setCompletedAppReleaseKey(pendingKey)
        ApkUpdateDownloader.clearCachedUpdates(appCtx)
        ApkUpdateDownloader.reset()
        _feedbackMessage.value = "Aplicación actualizada correctamente"
      } else if (currentRelease != null &&
        !currentRelease.hasUpdateFor(installedInfo.versionCode, installedInfo.versionName)
      ) {
        if (pendingKey.isNotBlank()) {
          preferencesStore.clearPendingUpdateInstall()
        }
        if (ApkUpdateDownloader.state.value is ApkDownloadState.Completed) {
          ApkUpdateDownloader.clearCachedUpdates(appCtx)
          ApkUpdateDownloader.reset()
        }
      } else if (pendingKey.isNotBlank() && !pendingMatchesCurrent) {
        preferencesStore.clearPendingUpdateInstall()
      }
    }
  }

  private val _selectedAttendanceMonth = MutableStateFlow(currentMonthKey())
  val selectedAttendanceMonth: StateFlow<String> = _selectedAttendanceMonth.asStateFlow()

  private val _feedbackMessage = MutableStateFlow<String?>(null)
  val feedbackMessage: StateFlow<String?> = _feedbackMessage.asStateFlow()

  private val _isMutating = MutableStateFlow(false)
  val isMutating: StateFlow<Boolean> = _isMutating.asStateFlow()

  private val _deletedTasks = MutableStateFlow<List<DeletedTaskEntry>>(emptyList())
  val deletedTasks: StateFlow<List<DeletedTaskEntry>> = _deletedTasks.asStateFlow()

  private val _isLoadingDeletedTasks = MutableStateFlow(false)
  val isLoadingDeletedTasks: StateFlow<Boolean> = _isLoadingDeletedTasks.asStateFlow()

  private val _manualCrewSelectionByProject = MutableStateFlow<Map<String, List<CrewMember>>>(emptyMap())
  val manualCrewSelectionByProject: StateFlow<Map<String, List<CrewMember>>> =
    _manualCrewSelectionByProject.asStateFlow()

  private val _extraCrewMembersByProject = MutableStateFlow<Map<String, List<CrewMember>>>(emptyMap())
  val extraCrewMembersByProject: StateFlow<Map<String, List<CrewMember>>> =
    _extraCrewMembersByProject.asStateFlow()

  private val _todayHolidayOverrideByProject = MutableStateFlow<Map<String, Boolean>>(emptyMap())
  val todayHolidayOverrideByProject: StateFlow<Map<String, Boolean>> =
    _todayHolidayOverrideByProject.asStateFlow()

  private var autoBackupAttempted = false
  private var appContextRef: WeakReference<Context>? = null

  init {
    viewModelScope.launch {
      repository.migrateLegacyProjectsIfNeeded()
    }
    viewModelScope.launch {
      projectsState.collect { state ->
        val activeProjects = (state as? UiState.Success)?.data ?: return@collect
        if (activeProjects.isNotEmpty()) {
          repository.syncCurrentUserProfileInProjects(activeProjects)
          maybeRunDailyAutoBackup(activeProjects)
          flushPendingTelegramQueue()
          flushPendingApprovalQueue()
          maybeRunDailyTelegramDispatch(activeProjects)
        }
      }
    }
    viewModelScope.launch {
      combine(allApprovalRequestsState, pendingApprovalQueue) { reqs, queue ->
        reqs.isNotEmpty() && queue.isNotEmpty()
      }.distinctUntilChanged().collect { readyToFlush ->
        if (readyToFlush && repository.isDeviceOnlineNow()) {
          flushPendingApprovalQueue()
        }
      }
    }
    viewModelScope.launch {
      while (isActive) {
        delay(60_000L)
        appContextRef?.get()?.let { ctx ->
          syncAttendanceReminders(ctx)
        }
        if (repository.isDeviceOnlineNow()) {
          flushPendingTelegramQueue()
          flushPendingApprovalQueue()
          val activeProjects = (projectsState.value as? UiState.Success)?.data
          if (!activeProjects.isNullOrEmpty()) {
            maybeRunDailyTelegramDispatch(activeProjects)
          }
        }
      }
    }
    viewModelScope.launch {
      combine(rawProjectsState, rawWorkerProfilesState) { projState, fichasState ->
        Triple(
          (projState as? UiState.Success)?.data?.filter { !it.deleted } ?: emptyList(),
          fichasState is UiState.Success,
          (fichasState as? UiState.Success)?.data ?: emptyList(),
        )
      }.collect { (activeProjects, fichasLoaded, fichas) ->
        if (fichasLoaded && fichas.isNotEmpty()) {
          repository.syncCurrentUserGooglePhotoInWorkerProfile(fichas)
        }
        if (activeProjects.isNotEmpty() && fichasLoaded) {
          repository.syncWorkspaceAdminsConfig(activeProjects, fichas)
          if (fichas.isNotEmpty()) {
            repository.syncAdminFichasAccess(activeProjects, fichas)
          }
        }
      }
    }
    viewModelScope.launch {
      combine(
        allAttendanceState,
        allApprovalRequestsState,
        projectsState,
        workerProfilesState,
      ) { records, requests, projState, profiles ->
        val todayKey = todayDateKey()
        val todayRecordsSig = records
          .asSequence()
          .filter { it.dateKey == todayKey }
          .map { "${it.id}|${it.projectId}|${it.entryTime}|${it.exitTime}|${it.workType}|${it.userId}|${it.userEmail}" }
          .sorted()
          .joinToString(";")
        val todayPendingSig = requests
          .asSequence()
          .filter { it.dateKey == todayKey && it.resolvedStatus == ApprovalStatus.PENDING }
          .map {
            "${it.id}|${it.projectId}|${it.requestType}|${it.entryTime}|${it.exitTime}|${it.workType}|${it.targetUserEmail}|${it.userCode}|${it.requesterEmail}"
          }
          .sorted()
          .joinToString(";")
        val projectsSig = ((projState as? UiState.Success)?.data ?: emptyList())
          .asSequence()
          .map { "${it.id}|${it.attendanceExemptEmails.joinToString(",")}" }
          .sorted()
          .joinToString(";")
        listOf(todayKey, todayRecordsSig, todayPendingSig, projectsSig, profiles.size.toString())
      }.distinctUntilChanged().collect {
        appContextRef?.get()?.let { ctx ->
          syncAttendanceReminders(ctx)
        }
      }
    }
  }

  private suspend fun flushPendingTelegramQueue() {
    if (!repository.isDeviceOnlineNow()) return
    TelegramDailyDispatcher.flushPendingMessages(
      preferencesStore = preferencesStore,
      isOnline = true,
      onSentWithMessageId = { msg, msgId ->
        if (msgId > 0L && msg.projectId.isNotBlank() && msg.recordIds.isNotEmpty()) {
          repository.updateAttendanceTelegramMessageIds(
            projectId = msg.projectId,
            recordIds = msg.recordIds,
            isEntry = msg.isEntry,
            messageId = msgId,
          )
        }
      },
    )
  }

  private suspend fun maybeRunDailyAutoBackup(activeProjects: List<Project>) {
    if (autoBackupAttempted) return
    val lastBackup = preferencesStore.lastAutoBackupMillis.first()
    val now = System.currentTimeMillis()
    if (now - lastBackup >= TWENTY_FOUR_HOURS_MILLIS) {
      autoBackupAttempted = true
      val result = repository.createBackup("AUTO_24H", activeProjects)
      if (result.isSuccess) {
        preferencesStore.setLastAutoBackupMillis(now)
      } else {
        autoBackupAttempted = false
      }
    } else {
      autoBackupAttempted = true
    }
  }

  private suspend fun maybeRunDailyTelegramDispatch(activeProjects: List<Project>) {
    val realTier = computeRealAdminTier(activeProjects, workerProfilesState.value)
    val isRealApproverAdmin = realTier != null && realTier != AdminTier.CORPORATE
    if (!isRealApproverAdmin) return
    TelegramDailyDispatcher.runDailyBackupAndExcelIfDue(
      repository = repository,
      preferencesStore = preferencesStore,
      activeProjects = activeProjects,
      records = allAttendanceState.value,
      policyByProject = overtimePolicyByProject.value,
      defaultPolicy = overtimePolicy.value,
      workerProfiles = workerProfilesState.value,
      approvalRequests = allApprovalRequestsState.value,
      codeCatalog = workspaceCodeCatalog.value,
      isApproverAdmin = true,
    )
  }

  private fun buildCollaboratorDirectory(
    activeProjects: List<Project>,
    fichas: List<WorkerProfile> = emptyList(),
  ): List<CollaboratorDirectoryEntry> {
    val map = linkedMapOf<String, MutableList<Pair<Project, CollaboratorRole>>>()
    val names = mutableMapOf<String, String>()
    val photos = mutableMapOf<String, String>()

    activeProjects.forEach { project ->
      project.memberProfiles.forEach { profile ->
        val email = profile.email.trim().lowercase(Locale.ROOT)
        if (email.isNotBlank()) {
          if (profile.displayName.isNotBlank()) names[email] = profile.displayName
          if (profile.photoUrl.isNotBlank()) photos[email] = profile.photoUrl
        }
      }
      project.memberEmails.forEach { rawEmail ->
        val email = rawEmail.trim().lowercase(Locale.ROOT)
        if (email.isNotBlank()) {
          val role = project.roleForEmail(email)
          map.getOrPut(email) { mutableListOf() }.add(project to role)
        }
      }
    }

    fichas.forEach { ficha ->
      val email = ficha.normalizedEmail
      if (email.isNotBlank() && email.contains("@")) {
        if (ficha.displayName.isNotBlank()) names[email] = ficha.displayName
        if (ficha.photoUrl.isNotBlank()) photos[email] = ficha.photoUrl
        map.getOrPut(email) { mutableListOf() }
      }
    }

    return map.entries.map { (email, assignments) ->
      CollaboratorDirectoryEntry(
        email = email,
        displayName = names[email].orEmpty(),
        photoUrl = photos[email].orEmpty(),
        projectAssignments = assignments,
      )
    }.sortedWith(
      compareByDescending<CollaboratorDirectoryEntry> {
        it.email.equals(currentUserEmail, ignoreCase = true)
      }.thenBy {
        it.displayName.ifBlank { it.email }.lowercase(Locale.ROOT)
      }
    )
  }

  private fun computeRealAdminTier(
    activeProjects: List<Project>,
    fichas: List<WorkerProfile>,
  ): AdminTier? {
    val cleanSelfEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    val selfProfileTier = fichas
      .firstOrNull { it.normalizedEmail == cleanSelfEmail }
      ?.takeIf { it.resolvedRole.isAdminRole }
      ?.resolvedAdminTier
    val adminProjects = activeProjects.filter { it.isAdmin(currentUserEmail, currentUserId) }
    if (adminProjects.isEmpty()) {
      return selfProfileTier
    }
    val explicitProjectTiers = adminProjects.mapNotNull { proj ->
      proj.adminTiers.entries
        .firstOrNull { it.key.equals(currentUserEmail, ignoreCase = true) }
        ?.value
        ?.let { AdminTier.fromRaw(it) }
    }
    val isOwnerAnywhere = adminProjects.any {
      it.ownerId == currentUserId || it.ownerEmail.equals(currentUserEmail, ignoreCase = true)
    }
    if (isOwnerAnywhere || explicitProjectTiers.any { it == AdminTier.PLATINUM }) {
      return AdminTier.PLATINUM
    }
    if (selfProfileTier == AdminTier.CORPORATE) {
      return AdminTier.CORPORATE
    }
    if (explicitProjectTiers.isNotEmpty()) {
      return explicitProjectTiers.maxBy { it.priorityRank }
    }
    if (selfProfileTier != null) return selfProfileTier
    return AdminTier.NORMAL
  }

  fun setRolePreview(option: RolePreviewOption?) {
    val caps = effectiveCapabilities.value
    if (!caps.canRotateRoles) {
      _rolePreviewOption.value = null
      _feedbackMessage.value = "Solo el Administrativo Platinum puede rotar roles"
      return
    }
    _rolePreviewOption.value = option
    _feedbackMessage.value = if (option == null) {
      "Modo Administrativo Platinum restaurado"
    } else {
      "Vista previa activa: ${option.label}"
    }
  }

  fun cycleRolePreview() {
    val current = effectiveCapabilities.value.activePreview
    val next = current?.next() ?: RolePreviewOption.ADMIN_CORPORATE
    setRolePreview(if (next == RolePreviewOption.ADMIN_PLATINUM) null else next)
  }

  fun effectiveRoleFor(
    project: Project,
    preview: RolePreviewOption? = effectiveCapabilities.value.activePreview,
  ): CollaboratorRole {
    if (preview != null) return preview.simulatedRole
    if (isStandaloneAttendanceProjectId(project.id)) {
      val caps = effectiveCapabilities.value
      return when {
        caps.isAnyAdminEffective -> CollaboratorRole.ADMIN
        caps.isAnySupervisorEffective -> CollaboratorRole.SUPERVISOR
        caps.isBodegueroEffective -> CollaboratorRole.BODEGUERO
        else -> CollaboratorRole.EDITOR
      }
    }
    return project.roleFor(currentUserEmail, currentUserId)
  }

  fun effectiveIsAdmin(
    project: Project,
    preview: RolePreviewOption? = effectiveCapabilities.value.activePreview,
  ): Boolean =
    if (preview != null) preview.simulatedRole.isAdminRole
    else if (isStandaloneAttendanceProjectId(project.id)) effectiveCapabilities.value.isAnyAdminEffective
    else project.isAdmin(currentUserEmail, currentUserId)

  fun effectiveIsApproverAdmin(
    project: Project,
    preview: RolePreviewOption? = effectiveCapabilities.value.activePreview,
  ): Boolean =
    if (preview != null) {
      preview.simulatedRole.isAdminRole && preview.simulatedAdminTier != AdminTier.CORPORATE
    } else if (isStandaloneAttendanceProjectId(project.id)) {
      effectiveCapabilities.value.canApproveAllAttendanceRequests
    } else {
      project.isAdmin(currentUserEmail, currentUserId) &&
        project.adminTierForEmail(currentUserEmail) != AdminTier.CORPORATE &&
        effectiveCapabilities.value.canApproveAttendance
    }

  fun effectiveIsSupervisor(
    project: Project,
    preview: RolePreviewOption? = effectiveCapabilities.value.activePreview,
  ): Boolean =
    if (preview != null) preview.simulatedRole == CollaboratorRole.SUPERVISOR
    else if (isStandaloneAttendanceProjectId(project.id)) false
    else project.isSupervisor(currentUserEmail)

  fun effectiveCanEditProject(
    project: Project,
    preview: RolePreviewOption? = effectiveCapabilities.value.activePreview,
  ): Boolean =
    if (preview != null) preview.simulatedRole.canEditContent
    else if (isStandaloneAttendanceProjectId(project.id)) true
    else project.canEdit(currentUserEmail, currentUserId)

  fun acknowledgeApprovalNotifications(keys: Collection<String>) {
    val clean = keys.filter { it.isNotBlank() }.toSet()
    if (clean.isEmpty()) return
    viewModelScope.launch {
      preferencesStore.acknowledgeApprovalKeys(clean)
    }
  }

  fun markApprovalNotificationsDispatched(keys: Collection<String>) {
    val clean = keys.filter { it.isNotBlank() }.toSet()
    if (clean.isEmpty()) return
    viewModelScope.launch {
      preferencesStore.markApprovalKeysNotified(clean)
    }
  }

  fun updateMyProfilePhoto(newPhotoUrl: String) {
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    val existingSelf = workerProfilesState.value.firstOrNull { it.normalizedEmail == cleanEmail }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.updateOwnWorkerProfilePhoto(
        existingProfile = existingSelf,
        newPhotoUrl = newPhotoUrl,
        memberProjects = activeProjects,
        fallbackDisplayName = currentUserDisplayName,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = if (newPhotoUrl.isBlank()) {
            "Foto restaurada desde cuenta Google"
          } else {
            "Foto de ficha actualizada"
          }
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo actualizar la foto"
        }
    }
  }

  fun updateMyCertificationsAndLicense(
    irataLevel: String,
    irataRenewalDate: String,
    gwoCert: String,
    gwoRenewalDate: String,
    driverLicense: String,
    onSaved: () -> Unit = {},
  ) {
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    val existingSelf = workerProfilesState.value.firstOrNull { it.normalizedEmail == cleanEmail }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.updateOwnWorkerCertificationsAndLicense(
        existingProfile = existingSelf,
        irataLevel = irataLevel,
        irataRenewalDate = irataRenewalDate,
        gwoCert = gwoCert,
        gwoRenewalDate = gwoRenewalDate,
        driverLicense = driverLicense,
        memberProjects = activeProjects,
        fallbackDisplayName = currentUserDisplayName,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Certificaciones y licencia actualizadas"
          onSaved()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudieron actualizar las certificaciones"
        }
    }
  }

  fun saveWorkerProfile(
    profile: WorkerProfile,
    assignedProjectIds: Set<String>? = null,
    previousEmail: String = "",
    onSaved: () -> Unit = {},
  ) {
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    if (!effectiveCapabilities.value.canManageWorkerProfiles) {
      _feedbackMessage.value = "Solo un Administrativo Platinum o Gold puede crear o modificar fichas de perfil"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.upsertWorkerProfile(
        profile = profile,
        adminProjects = activeProjects,
        assignedProjectIds = assignedProjectIds,
        previousEmail = previousEmail,
        knownFichas = workerProfilesState.value,
      )
      _isMutating.value = false
      result
        .onSuccess {
          val migrated = previousEmail.trim().lowercase(Locale.ROOT) != profile.normalizedEmail &&
            previousEmail.trim().contains("@")
          _feedbackMessage.value = if (migrated) {
            "Correo actualizado y datos migrados a ${profile.normalizedEmail}"
          } else {
            "Ficha de ${profile.bestDisplayName()} guardada"
          }
          refreshApprovalInboxListeners()
          onSaved()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo guardar la ficha"
        }
    }
  }

  fun migrateOwnAccountEmail(
    newEmail: String,
    currentSelfProfile: WorkerProfile,
    onMigrated: () -> Unit = {},
  ) {
    val cleanNew = newEmail.trim().lowercase(Locale.ROOT)
    val cleanOld = currentUserEmail.trim().lowercase(Locale.ROOT)
    if (!effectiveCapabilities.value.canManageWorkerProfiles) {
      _feedbackMessage.value = "Solo un Administrativo Platinum o Gold puede transferir datos entre cuentas"
      return
    }
    if (!cleanNew.contains("@") || cleanNew.length < 5) {
      _feedbackMessage.value = "Ingresa un correo de Google válido"
      return
    }
    if (cleanNew == cleanOld) {
      _feedbackMessage.value = "El correo nuevo es igual al actual"
      return
    }
    saveWorkerProfile(
      profile = currentSelfProfile.copy(email = cleanNew),
      assignedProjectIds = null,
      previousEmail = cleanOld,
      onSaved = onMigrated,
    )
  }

  fun deleteWorkerProfile(profile: WorkerProfile) {
    if (!effectiveCapabilities.value.canManageWorkerProfiles) {
      _feedbackMessage.value = "Solo un Administrativo Platinum o Gold puede eliminar fichas de perfil"
      return
    }
    if (profile.id.isBlank()) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.deleteWorkerProfile(profile.id)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Ficha de ${profile.bestDisplayName()} eliminada" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al eliminar ficha"
        }
    }
  }

  fun setTypeFilter(type: ProjectType?) {
    viewModelScope.launch {
      preferencesStore.setLastOverviewTypeFilter(type?.name)
    }
  }

  fun clearFeedback() {
    _feedbackMessage.value = null
  }

  fun setThemeMode(mode: ThemeMode) {
    viewModelScope.launch {
      preferencesStore.setThemeMode(mode)
    }
  }

  fun toggleLightDark(currentlyDark: Boolean) {
    val next = if (currentlyDark) ThemeMode.LIGHT else ThemeMode.DARK
    setThemeMode(next)
  }

  fun createProject(
    name: String,
    siteName: String,
    code: String,
    projectType: ProjectType,
    displaced: Boolean = false,
    startDate: String = "",
    endDate: String = "",
    onCreated: (String) -> Unit = {},
  ) {
    if (!effectiveCapabilities.value.isPlatinumEffective) {
      _feedbackMessage.value = "Solo el Administrativo Platinum puede crear nuevos proyectos"
      return
    }
    if (_isMutating.value) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.createProject(name, siteName, code, projectType, displaced, startDate, endDate)
      _isMutating.value = false
      result
        .onSuccess { projectId ->
          _feedbackMessage.value = "Proyecto creado"
          onCreated(projectId)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al crear proyecto"
        }
    }
  }

  private fun findProject(projectId: String): Project? =
    (rawProjectsState.value as? UiState.Success)?.data?.firstOrNull { it.id == projectId }

  fun standaloneAdminEmails(): List<String> {
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    val fichas = workerProfilesState.value
    val platinumAdmins = (
      workspaceAdminsConfig.value.platinumEmails +
        activeProjects.flatMap { proj ->
          proj.resolvedAdminEmails().filter { em -> proj.adminTierForEmail(em) == AdminTier.PLATINUM } +
            listOf(proj.ownerEmail)
        } +
        fichas
          .filter { it.resolvedRole.isAdminRole && it.resolvedAdminTier == AdminTier.PLATINUM }
          .map { it.normalizedEmail }
      )
    val workspaceApprovers = workspaceAdminsConfig.value.approverEmails
    val projectNonCorporateAdmins = activeProjects.flatMap { proj ->
      proj.resolvedAdminEmails().filter { em ->
        proj.adminTierForEmail(em) != AdminTier.CORPORATE
      }
    }
    val fichaNonCorporateAdmins = fichas
      .filter { it.resolvedRole.isAdminRole && it.resolvedAdminTier != AdminTier.CORPORATE }
      .map { it.normalizedEmail }
    val corporateProjectAdmins = activeProjects.flatMap { proj ->
      proj.resolvedAdminEmails().filter { em ->
        proj.adminTierForEmail(em) == AdminTier.CORPORATE
      }
    }
    val referencedAdmins = fichas.flatMap { it.adminEmails }
    return (
      platinumAdmins +
        workspaceApprovers +
        projectNonCorporateAdmins +
        fichaNonCorporateAdmins +
        referencedAdmins +
        corporateProjectAdmins
      )
      .map { it.trim().lowercase(Locale.ROOT) }
      .filter { it.contains("@") }
      .distinct()
      .take(30)
  }

  private fun standaloneAdminTiers(isCorporate: Boolean): Map<String, String> {
    val cleanSelf = currentUserEmail.trim().lowercase(Locale.ROOT)
    return if (isCorporate && cleanSelf.contains("@")) {
      mapOf(cleanSelf to AdminTier.CORPORATE.name)
    } else {
      emptyMap()
    }
  }

  fun standaloneProjectForCurrentUser(isCorporate: Boolean = effectiveCapabilities.value.isCorporateSolo): Project =
    createStandaloneAttendanceProject(
      isCorporate = isCorporate,
      ownerId = currentUserId,
      ownerEmail = currentUserEmail,
      adminEmails = standaloneAdminEmails(),
      adminTiers = standaloneAdminTiers(isCorporate),
      codeCatalog = workspaceCodeCatalog.value,
    )

  fun standaloneScheduleTarget(targetId: String): Project {
    val isCorp = targetId == STANDALONE_OFICINA_PROJECT_ID
    return createStandaloneAttendanceProject(
      isCorporate = isCorp,
      ownerId = currentUserId,
      ownerEmail = currentUserEmail,
      adminEmails = standaloneAdminEmails(),
      adminTiers = standaloneAdminTiers(isCorp),
      codeCatalog = workspaceCodeCatalog.value,
    )
  }

  fun resolveProjectForRecordOrRequest(
    projectId: String,
    extraAdminEmails: List<String> = emptyList(),
  ): Project? =
    findProject(projectId) ?: if (isStandaloneAttendanceProjectId(projectId)) {
      val cleanExtra = extraAdminEmails
        .map { it.trim().lowercase(Locale.ROOT) }
        .filter { it.contains("@") }
      createStandaloneAttendanceProject(
        isCorporate = projectId == STANDALONE_OFICINA_PROJECT_ID,
        ownerId = currentUserId,
        ownerEmail = currentUserEmail,
        adminEmails = (standaloneAdminEmails() + cleanExtra).distinct().take(30),
        codeCatalog = workspaceCodeCatalog.value,
      )
    } else {
      null
    }

  fun renameProject(
    projectId: String,
    name: String,
    siteName: String,
    code: String = "",
    displaced: Boolean? = null,
    startDate: String? = null,
    endDate: String? = null,
  ) {
    val proj = findProject(projectId)
    if (proj != null && !proj.isAdmin(currentUserEmail, currentUserId)) {
      _feedbackMessage.value = "Solo un Administrativo puede editar el proyecto"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.renameProject(projectId, name, siteName, code, displaced, startDate, endDate)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Proyecto actualizado" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al actualizar"
        }
    }
  }

  fun moveProjectToTrash(projectId: String) {
    if (!effectiveCapabilities.value.isPlatinumEffective) {
      _feedbackMessage.value = "Solo el Administrativo Platinum puede mover proyectos a la papelera"
      return
    }
    val proj = findProject(projectId)
    if (proj != null && !proj.isAdmin(currentUserEmail, currentUserId)) {
      _feedbackMessage.value = "Solo un Administrativo Platinum puede borrar"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.moveProjectToTrash(projectId)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Proyecto movido a la papelera" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al mover a la papelera"
        }
    }
  }

  fun restoreProject(projectId: String) {
    if (!effectiveCapabilities.value.isPlatinumEffective) {
      _feedbackMessage.value = "Solo el Administrativo Platinum puede restaurar proyectos"
      return
    }
    val proj = findProject(projectId)
    if (proj != null && !proj.isAdmin(currentUserEmail, currentUserId)) {
      _feedbackMessage.value = "Solo un Administrativo Platinum puede restaurar proyectos"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.restoreProjectFromTrash(projectId)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Proyecto restaurado" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al restaurar proyecto"
        }
    }
  }

  fun permanentlyDeleteProject(projectId: String) {
    if (!effectiveCapabilities.value.isPlatinumEffective) {
      _feedbackMessage.value = "Solo el Administrativo Platinum puede eliminar proyectos"
      return
    }
    val proj = findProject(projectId)
    if (proj != null && !proj.isAdmin(currentUserEmail, currentUserId)) {
      _feedbackMessage.value = "Solo un Administrativo Platinum puede borrar"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.permanentlyDeleteProject(projectId)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Proyecto eliminado definitivamente" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al eliminar proyecto"
        }
    }
  }

  fun refreshDeletedTasks() {
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: return
    viewModelScope.launch {
      _isLoadingDeletedTasks.value = true
      val result = repository.loadDeletedTasksAcrossProjects(activeProjects)
      _isLoadingDeletedTasks.value = false
      result
        .onSuccess { _deletedTasks.value = it }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudieron cargar elementos de papelera"
        }
    }
  }

  fun restoreTask(entry: DeletedTaskEntry) {
    if (!effectiveCapabilities.value.isPlatinumEffective || !entry.project.isAdmin(currentUserEmail, currentUserId)) {
      _feedbackMessage.value = "Solo un Administrativo Platinum puede restaurar elementos"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.restoreTaskFromTrash(entry.project, entry.task.id)
      _isMutating.value = false
      result
        .onSuccess {
          _deletedTasks.value = _deletedTasks.value.filterNot { it.task.id == entry.task.id }
          _feedbackMessage.value = "${entry.task.title} restaurado"
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al restaurar"
        }
    }
  }

  fun permanentlyDeleteTask(entry: DeletedTaskEntry) {
    if (!effectiveCapabilities.value.isPlatinumEffective || !entry.project.isAdmin(currentUserEmail, currentUserId)) {
      _feedbackMessage.value = "Solo un Administrativo Platinum puede borrar"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.permanentlyDeleteTask(entry.project, entry.task.id)
      _isMutating.value = false
      result
        .onSuccess {
          _deletedTasks.value = _deletedTasks.value.filterNot { it.task.id == entry.task.id }
          _feedbackMessage.value = "${entry.task.title} eliminado definitivamente"
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al eliminar"
        }
    }
  }

  fun inviteCollaborator(
    project: Project,
    email: String,
    role: CollaboratorRole,
    memberDisplayName: String = "",
    memberPhotoUrl: String = "",
    adminTier: AdminTier = AdminTier.NORMAL,
  ) {
    if (!effectiveIsAdmin(project)) {
      _feedbackMessage.value = "Solo un Administrativo puede invitar colaboradores"
      return
    }
    val cleanEmail = email.trim().lowercase(Locale.ROOT)
    val matchingFicha = workerProfilesState.value.firstOrNull { it.normalizedEmail == cleanEmail }
    val resolvedName = memberDisplayName.trim().ifBlank { matchingFicha?.displayName.orEmpty() }
    val resolvedPhoto = memberPhotoUrl.trim().ifBlank { matchingFicha?.photoUrl.orEmpty() }
    val resolvedTier = if (role.isAdminRole) adminTier else AdminTier.NORMAL
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.inviteCollaborator(
        project = project,
        inviteEmail = email,
        role = role,
        memberDisplayName = resolvedName,
        memberPhotoUrl = resolvedPhoto,
        adminTier = resolvedTier,
      )
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Colaborador agregado (${role.shortLabel})" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo invitar"
        }
    }
  }

  fun setCollaboratorRole(
    project: Project,
    targetEmail: String,
    role: CollaboratorRole,
    adminTier: AdminTier = AdminTier.NORMAL,
  ) {
    if (!effectiveIsAdmin(project)) {
      _feedbackMessage.value = "Solo un Administrativo puede cambiar rangos"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.setCollaboratorRole(project, targetEmail, role, adminTier)
      _isMutating.value = false
      result
        .onSuccess {
          val suffix = if (role == CollaboratorRole.ADMIN) " · ${adminTier.shortLabel}" else ""
          _feedbackMessage.value = "Rango actualizado: ${role.label}$suffix"
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudieron cambiar permisos"
        }
    }
  }

  fun removeCollaborator(project: Project, targetEmail: String) {
    if (!effectiveIsAdmin(project)) {
      _feedbackMessage.value = "Solo un Administrativo puede quitar colaboradores"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.removeCollaborator(project, targetEmail)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Colaborador quitado" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al quitar colaborador"
        }
    }
  }

  fun setCollaboratorAttendanceExempt(
    project: Project,
    targetEmail: String,
    exempt: Boolean,
  ) {
    if (!effectiveIsAdmin(project)) {
      _feedbackMessage.value = "Solo un Administrativo puede configurar exenciones"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.setCollaboratorAttendanceExempt(project, targetEmail, exempt)
      _isMutating.value = false
      result
        .onSuccess {
          appContextRef?.get()?.let { syncAttendanceReminders(it) }
          _feedbackMessage.value = if (exempt) {
            "Integrante exento de asistencia en este proyecto"
          } else {
            "Asistencia reactivada para este integrante"
          }
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo actualizar exención"
        }
    }
  }

  fun createManualBackup() {
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    if (activeProjects.isEmpty()) {
      _feedbackMessage.value = "No hay proyectos activos para respaldar"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.createBackup("MANUAL", activeProjects)
      _isMutating.value = false
      result
        .onSuccess {
          preferencesStore.setLastAutoBackupMillis(System.currentTimeMillis())
          _feedbackMessage.value = "Copia de respaldo creada"
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al crear copia de respaldo"
        }
    }
  }

  fun restoreBackup(
    backupId: String,
    mode: BackupRestoreMode = BackupRestoreMode.RESTORE_IN_PLACE,
  ) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.restoreBackup(backupId, mode)
      _isMutating.value = false
      result
        .onSuccess { summary ->
          _feedbackMessage.value = formatRestoreSummaryMessage(summary)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al restaurar respaldo"
        }
    }
  }

  fun parseBackupJsonForPreview(rawJson: String): Result<BackupBundle> =
    BackupCodec.decodeJsonToBundle(rawJson)

  fun restoreBackupBundle(
    bundle: BackupBundle,
    mode: BackupRestoreMode,
    onSuccess: () -> Unit = {},
  ) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.restoreBackupBundle(bundle, mode)
      _isMutating.value = false
      result
        .onSuccess { summary ->
          _feedbackMessage.value = formatRestoreSummaryMessage(summary)
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al recuperar respaldo"
        }
    }
  }

  fun exportBackupJsonToCache(
    context: Context,
    backupId: String? = null,
    onReady: (File, BackupRestoreSummary) -> Unit,
  ) {
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    if (backupId == null && activeProjects.isEmpty()) {
      _feedbackMessage.value = "No hay proyectos activos para exportar"
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val bundleResult = if (backupId != null) {
        repository.loadCloudBackupBundle(backupId)
      } else {
        repository.buildBackupBundle(activeProjects, includeLargePhotos = true)
      }
      bundleResult
        .onSuccess { bundle ->
          val writeResult = runCatching {
            withContext(Dispatchers.IO) {
              val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
              val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
              val outFile = File(exportsDir, "avance_wtg_respaldo_$stamp.json")
              outFile.writeText(BackupCodec.encodeBundleToJson(bundle), Charsets.UTF_8)
              outFile
            }
          }
          _isMutating.value = false
          writeResult
            .onSuccess { file -> onReady(file, bundle.summary()) }
            .onFailure { err ->
              _feedbackMessage.value = err.localizedMessage ?: "No se pudo guardar el archivo de respaldo"
            }
        }
        .onFailure { error ->
          _isMutating.value = false
          _feedbackMessage.value = error.localizedMessage ?: "Error al preparar el respaldo"
        }
    }
  }

  private fun formatRestoreSummaryMessage(summary: BackupRestoreSummary): String {
    val parts = buildList {
      add("${summary.projectCount} proy.")
      if (summary.taskCount > 0) add("${summary.taskCount} elem.")
      if (summary.attendanceCount > 0) add("${summary.attendanceCount} asist.")
      if (summary.crewCount > 0) add("${summary.crewCount} cuadrillas")
      if (summary.workerProfileCount > 0) add("${summary.workerProfileCount} fichas")
    }
    return "Respaldo recuperado (${parts.joinToString(" · ")})"
  }

  fun deleteBackup(backupId: String) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.deleteBackup(backupId)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Respaldo eliminado" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al eliminar respaldo"
        }
    }
  }

  fun selectAttendanceProject(projectId: String) {
    viewModelScope.launch {
      preferencesStore.setLastAttendanceProjectId(projectId)
    }
  }

  fun setAttendanceViewMode(modeName: String) {
    viewModelScope.launch {
      preferencesStore.setLastAttendanceViewMode(modeName)
    }
  }

  fun policyForProject(
    projectId: String?,
    policiesByProject: Map<String, OvertimePolicy> = overtimePolicyByProject.value,
    fallback: OvertimePolicy = overtimePolicy.value,
  ): OvertimePolicy =
    if (projectId.isNullOrBlank()) fallback else policiesByProject[projectId] ?: fallback

  fun saveOvertimePolicyForProject(project: Project, policy: OvertimePolicy) {
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    viewModelScope.launch {
      preferencesStore.saveOvertimePolicyForProject(project.id, policy)
      if (isStandaloneAttendanceProjectId(project.id)) {
        if (effectiveCapabilities.value.isNonCorporateAdmin) {
          val result = repository.updateWorkspaceSchedulePolicy(
            targetId = project.id,
            policy = policy,
            adminProjects = activeProjects,
          )
          result
            .onSuccess {
              _feedbackMessage.value = "Jornada de ${project.name} guardada para todo el equipo"
            }
            .onFailure { error ->
              _feedbackMessage.value = error.localizedMessage ?: "Horario guardado localmente"
            }
        } else {
          _feedbackMessage.value = "Jornada de ${project.name} guardada en este dispositivo"
        }
        return@launch
      }
      if (project.canEdit(currentUserEmail, currentUserId)) {
        val result = repository.updateProjectOvertimePolicy(project.id, policy)
        result
          .onSuccess {
            _feedbackMessage.value = "Jornada de ${project.name} guardada para todo el equipo"
          }
          .onFailure { error ->
            _feedbackMessage.value = error.localizedMessage ?: "Horario guardado localmente"
          }
      } else {
        _feedbackMessage.value = "Jornada de ${project.name} guardada en este dispositivo"
      }
    }
  }

  fun saveWorkspaceCodeCatalog(catalog: WorkspaceCodeCatalog) {
    if (!effectiveCapabilities.value.isNonCorporateAdmin) {
      _feedbackMessage.value = "Solo Administrativo Platinum o Gold puede modificar códigos"
      return
    }
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    viewModelScope.launch {
      _isMutating.value = true
      preferencesStore.saveWorkspaceCodeCatalog(catalog)
      val result = repository.updateWorkspaceCodeCatalog(catalog, activeProjects)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Catálogo de códigos actualizado" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Códigos guardados localmente"
        }
    }
  }

  fun saveAttendanceMarkingSettings(settings: AttendanceMarkingSettings) {
    if (!effectiveCapabilities.value.isNonCorporateAdmin) {
      _feedbackMessage.value = "Solo Administrativo Platinum o Gold puede modificar ajustes de marcado"
      return
    }
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.updateWorkspaceAttendanceSettings(settings, activeProjects)
      _isMutating.value = false
      result
        .onSuccess {
          preferencesStore.saveAttendanceMarkingSettings(settings)
          _feedbackMessage.value = "Ajustes de marcado guardados"
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudieron sincronizar los ajustes de marcado"
        }
    }
  }

  fun saveAttendanceReminderConfig(context: Context, config: AttendanceReminderConfig) {
    val clean = config.normalized()
    viewModelScope.launch {
      preferencesStore.saveAttendanceReminderConfig(clean)
      syncAttendanceReminders(context, explicitConfig = clean)
      _feedbackMessage.value = if (clean.enabled) {
        "Recordatorios de jornada actualizados"
      } else {
        "Recordatorios de jornada desactivados"
      }
    }
  }

  fun syncAttendanceReminders(
    context: Context,
    explicitConfig: AttendanceReminderConfig? = null,
  ) {
    val appCtx = context.applicationContext
    appContextRef = WeakReference(appCtx)
    val caps = effectiveCapabilities.value
    if (!caps.hasWorkspaceAccess || caps.isWorkspaceLoading) return

    val cfg = (explicitConfig ?: attendanceReminderConfig.value).normalized()
    val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    val eligibleProjects = activeProjects.filter { p ->
      !cfg.isProjectMuted(p.id) && !p.isAttendanceExempt(cleanEmail)
    }
    val policyMap = overtimePolicyByProject.value
    val fallbackPolicy = overtimePolicy.value
    val targetProjId = when {
      caps.isCorporateSolo -> STANDALONE_OFICINA_PROJECT_ID
      caps.isBodegueroSolo -> STANDALONE_BODEGA_PROJECT_ID
      else -> {
        val chosenId = selectedAttendanceProjectId.value
        eligibleProjects.firstOrNull { it.id == chosenId }?.id
          ?: eligibleProjects.firstOrNull()?.id
          ?: ""
      }
    }
    val projectLabel = when (targetProjId) {
      STANDALONE_OFICINA_PROJECT_ID -> "Oficina"
      STANDALONE_BODEGA_PROJECT_ID -> "Bodega"
      else -> activeProjects.firstOrNull { it.id == targetProjId }?.name?.ifBlank { "Parque" } ?: "Parque"
    }

    val todayKey = todayDateKey()
    val calTomorrow = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, 1) }
    val tomorrowKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calTomorrow.time)
    val markStatus = resolveAttendanceDayReminderMarkStatus(
      dateKey = todayKey,
      userId = currentUserId,
      userEmail = cleanEmail,
      allRecords = allAttendanceState.value,
      allApprovalRequests = allApprovalRequestsState.value,
      workerProfiles = workerProfilesState.value,
    )
    val hasEntry = markStatus.hasEntryMarked
    val hasExit = markStatus.hasExitMarked

    val effectivePolicyId = when {
      caps.isCorporateSolo || markStatus.isOfficeToday -> STANDALONE_OFICINA_PROJECT_ID
      caps.isBodegueroSolo || markStatus.isWarehouseToday -> STANDALONE_BODEGA_PROJECT_ID
      else -> markStatus.matchedRecordProjectId.ifBlank {
        markStatus.matchedPendingProjectId.ifBlank { targetProjId }
      }
    }
    val matchedProj = activeProjects.firstOrNull { it.id == effectivePolicyId }
    val isSuppressed = effectivePolicyId.isBlank() ||
      cfg.isProjectMuted(effectivePolicyId) ||
      (matchedProj != null && matchedProj.isAttendanceExempt(cleanEmail)) ||
      (!isStandaloneAttendanceProjectId(effectivePolicyId) && eligibleProjects.isEmpty())

    val activePolicy = policyForProject(effectivePolicyId, policyMap, fallbackPolicy)
    val scheduledToday = if (isSuppressed) null else scheduledWindowForPolicyDate(activePolicy, todayKey)
    val scheduledTomorrow = if (isSuppressed) null else scheduledWindowForPolicyDate(activePolicy, tomorrowKey)

    AttendanceReminderManager.updateSnapshotAndEvaluate(
      context = appCtx,
      config = cfg,
      dateKey = todayKey,
      projectLabel = projectLabel,
      scheduledWindow = scheduledToday,
      tomorrowScheduledWindow = scheduledTomorrow,
      hasEntryMarked = hasEntry,
      hasExitMarked = hasExit,
    )
  }

  fun shiftAttendanceMonth(deltaMonths: Int) {
    val parts = _selectedAttendanceMonth.value.split("-")
    val year = parts.getOrNull(0)?.toIntOrNull() ?: return
    val month = parts.getOrNull(1)?.toIntOrNull() ?: return
    val cal = Calendar.getInstance().apply {
      set(Calendar.YEAR, year)
      set(Calendar.MONTH, (month - 1).coerceIn(0, 11))
      set(Calendar.DAY_OF_MONTH, 1)
      add(Calendar.MONTH, deltaMonths)
    }
    _selectedAttendanceMonth.value = SimpleDateFormat("yyyy-MM", Locale.US).format(cal.time)
  }

  fun todayDateKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

  fun isValidAttendanceActor(workerProfiles: List<WorkerProfile> = workerProfilesState.value): Boolean {
    if (rawWorkerProfilesState.value !is UiState.Success) return true
    return isAttendanceEligibleIdentity(
      workerProfiles = workerProfiles,
      email = currentUserEmail,
      uid = currentUserId,
    )
  }

  private fun canonicalizeCrewMemberWithFicha(
    member: CrewMember,
    workerProfiles: List<WorkerProfile>,
    requireValidFichaCode: Boolean,
  ): CrewMember? {
    val cleanEmail = member.normalizedEmail
    val cleanCode = member.userCode.trim()
    val matchedFicha = resolveWorkerProfileForIdentity(workerProfiles, cleanEmail, cleanCode)
    if (requireValidFichaCode) {
      if (matchedFicha == null || !matchedFicha.hasValidAttendanceFicha) return null
      return CrewMember(
        email = matchedFicha.normalizedEmail,
        displayName = matchedFicha.bestDisplayName(),
        userCode = matchedFicha.normalizedUserCode.take(30),
      )
    }
    if (matchedFicha != null) {
      return CrewMember(
        email = matchedFicha.normalizedEmail.ifBlank { cleanEmail },
        displayName = matchedFicha.bestDisplayName().ifBlank { member.displayName },
        userCode = matchedFicha.normalizedUserCode.ifBlank { cleanCode }.take(30),
      )
    }
    if (cleanEmail.isBlank() || !cleanEmail.contains("@")) return null
    return member.copy(
      email = cleanEmail,
      displayName = member.displayName.trim().ifBlank { cleanEmail.substringBefore("@") }.take(100),
      userCode = cleanCode.take(30),
    )
  }

  private fun filterEligibleCrewMembers(
    members: List<CrewMember>,
    workerProfiles: List<WorkerProfile> = workerProfilesState.value,
  ): List<CrewMember> {
    val requireFichaCode = rawWorkerProfilesState.value is UiState.Success
    return deduplicateCrewMembersByEmailAndName(
      members.mapNotNull { canonicalizeCrewMemberWithFicha(it, workerProfiles, requireFichaCode) }
    )
  }

  fun defaultSelfCrewMember(): CrewMember {
    val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    val selfFicha = resolveWorkerProfileForIdentity(workerProfilesState.value, cleanEmail, uid = currentUserId)
    val fichaName = selfFicha
      ?.displayName
      ?.trim()
      ?.takeIf { it.isNotBlank() }
    return CrewMember(
      email = selfFicha?.normalizedEmail?.ifBlank { cleanEmail } ?: cleanEmail,
      displayName = fichaName ?: currentUserDisplayName.trim().ifBlank {
        currentUserEmail.substringBefore("@").ifBlank { "Yo" }
      },
      userCode = selfFicha?.normalizedUserCode.orEmpty().take(30),
    )
  }

  fun predefinedMembersForProject(
    project: Project,
    extraMembers: List<CrewMember> = _extraCrewMembersByProject.value[project.id].orEmpty(),
    workerProfiles: List<WorkerProfile> = workerProfilesState.value,
  ): List<CrewMember> {
    if (isStandaloneAttendanceProjectId(project.id) || effectiveCapabilities.value.isSoloRestrictedAttendance) {
      return if (isValidAttendanceActor(workerProfiles)) listOf(defaultSelfCrewMember()) else emptyList()
    }
    return predefinedProjectCrewMembers(
      project = project,
      extraMembers = extraMembers,
      workerProfiles = workerProfiles,
      currentUserEmail = currentUserEmail,
      currentUserDisplayName = currentUserDisplayName,
      requireValidFichaCode = rawWorkerProfilesState.value is UiState.Success,
    )
  }

  fun addFichaCrewMember(project: Project, profile: WorkerProfile): CrewMember? {
    if (!profile.hasValidAttendanceFicha) {
      _feedbackMessage.value = "Esta ficha debe tener correo y código asignado para usarse en asistencia"
      return null
    }
    val cleanEmail = profile.normalizedEmail
    val member = CrewMember(
      email = cleanEmail,
      displayName = profile.bestDisplayName(),
      userCode = profile.normalizedUserCode.take(30),
    )
    val existingExtras = _extraCrewMembersByProject.value[project.id].orEmpty()
    if (existingExtras.none { it.normalizedEmail == cleanEmail }) {
      _extraCrewMembersByProject.value =
        _extraCrewMembersByProject.value + (project.id to (existingExtras + member))
    }
    val current = resolvedCrewForDate(project, todayDateKey()).first
    if (current.none { it.normalizedEmail == cleanEmail }) {
      _manualCrewSelectionByProject.value =
        _manualCrewSelectionByProject.value + (project.id to (current + member))
    }
    _feedbackMessage.value = "${member.bestLabel()} añadido a la confirmación"
    return member
  }

  fun availableProjectCrewMembers(
    project: Project,
    extraMembers: List<CrewMember> = _extraCrewMembersByProject.value[project.id].orEmpty(),
    previousRecords: List<AttendanceRecord> = allAttendanceState.value,
    projectCrews: List<AttendanceCrew> = allCrewsState.value,
    workerProfiles: List<WorkerProfile> = workerProfilesState.value,
  ): List<CrewMember> {
    if (isStandaloneAttendanceProjectId(project.id) || effectiveCapabilities.value.isSoloRestrictedAttendance) {
      return if (isValidAttendanceActor(workerProfiles)) listOf(defaultSelfCrewMember()) else emptyList()
    }
    val requireFichaCode = rawWorkerProfilesState.value is UiState.Success
    val byEmail = linkedMapOf<String, CrewMember>()
    fun putIfAbsentOrEnrich(member: CrewMember, preferOverride: Boolean = false) {
      val canonical = canonicalizeCrewMemberWithFicha(member, workerProfiles, requireFichaCode) ?: return
      val email = canonical.normalizedEmail
      if (email.isBlank()) return
      val existing = byEmail[email]
      if (existing == null) {
        byEmail[email] = canonical
      } else if (
        (preferOverride && canonical.displayName.isNotBlank()) ||
        (existing.displayName.isBlank() && canonical.displayName.isNotBlank())
      ) {
        byEmail[email] = canonical
      }
    }

    workerProfiles
      .filter { !requireFichaCode || it.hasValidAttendanceFicha }
      .forEach { ficha ->
        val email = ficha.normalizedEmail
        if (email.isNotBlank()) {
          putIfAbsentOrEnrich(
            CrewMember(email = email, displayName = ficha.bestDisplayName(), userCode = ficha.normalizedUserCode.take(30)),
            preferOverride = true,
          )
        }
      }
    project.memberProfiles.forEach { prof ->
      val email = prof.email.trim().lowercase(Locale.ROOT)
      if (email.isNotBlank()) {
        putIfAbsentOrEnrich(
          CrewMember(
            email = email,
            displayName = prof.displayName.ifBlank { email.substringBefore("@") },
          )
        )
      }
    }
    project.memberEmails.forEach { raw ->
      val email = raw.trim().lowercase(Locale.ROOT)
      if (email.isNotBlank()) {
        val label = if (email.equals(currentUserEmail, ignoreCase = true) && currentUserDisplayName.isNotBlank()) {
          currentUserDisplayName
        } else {
          email.substringBefore("@")
        }
        putIfAbsentOrEnrich(CrewMember(email = email, displayName = label))
      }
    }
    project.crewRoster.forEach { member ->
      putIfAbsentOrEnrich(member)
    }
    projectCrews
      .filter { it.projectId == project.id }
      .flatMap { it.members }
      .forEach { member ->
        putIfAbsentOrEnrich(member)
      }
    previousRecords
      .filter { it.projectId == project.id }
      .forEach { rec ->
        val email = rec.normalizedEmail
        if (email.isNotBlank()) {
          putIfAbsentOrEnrich(
            CrewMember(
              email = email,
              displayName = rec.userName.ifBlank { email.substringBefore("@") },
              userCode = rec.userCode,
            )
          )
        }
      }
    extraMembers.forEach { member ->
      putIfAbsentOrEnrich(member)
    }
    return deduplicateCrewMembersByEmailAndName(byEmail.values.toList())
  }

  fun resolvedCrewForDate(
    project: Project,
    targetDateKey: String,
    manualSelection: Map<String, List<CrewMember>> = _manualCrewSelectionByProject.value,
    records: List<AttendanceRecord> = allAttendanceState.value,
    workerProfiles: List<WorkerProfile> = workerProfilesState.value,
  ): Pair<List<CrewMember>, Boolean> {
    if (isStandaloneAttendanceProjectId(project.id) || effectiveCapabilities.value.isSoloRestrictedAttendance) {
      return (if (isValidAttendanceActor(workerProfiles)) listOf(defaultSelfCrewMember()) else emptyList()) to false
    }
    val requireFichaCode = rawWorkerProfilesState.value is UiState.Success
    val predefined = predefinedMembersForProject(
      project = project,
      extraMembers = _extraCrewMembersByProject.value[project.id].orEmpty(),
      workerProfiles = workerProfiles,
    )
    val predefinedByEmail = predefined.associateBy { it.normalizedEmail }
    val predefinedEmails = predefinedByEmail.keys
    fun resolveEligible(member: CrewMember): CrewMember? {
      val canonical = canonicalizeCrewMemberWithFicha(member, workerProfiles, requireFichaCode) ?: return null
      if (project.isAttendanceExempt(canonical.normalizedEmail)) return null
      val fichaName = resolveWorkerProfileForIdentity(workerProfiles, canonical.normalizedEmail, canonical.userCode)
        ?.displayName
        ?.trim()
        ?.takeIf { it.isNotBlank() }
      val profileName = project.memberProfiles
        .firstOrNull { it.email.equals(canonical.normalizedEmail, ignoreCase = true) }
        ?.displayName
        ?.trim()
        ?.takeIf { it.isNotBlank() }
      val resolved = fichaName ?: profileName
      return if (resolved != null) canonical.copy(displayName = resolved) else canonical
    }

    val override = manualSelection[project.id]
    if (override != null) {
      val scoped = override.mapNotNull(::resolveEligible).let { list ->
        if (predefinedEmails.isEmpty()) list else list.filter { it.normalizedEmail in predefinedEmails }
      }
      if (scoped.isNotEmpty() || override.isEmpty() || predefined.isEmpty()) {
        return deduplicateCrewMembersByEmailAndName(scoped) to false
      }
    }

    val sameDayExisting = records
      .filter { it.projectId == project.id && it.dateKey == targetDateKey }
      .mapNotNull { rec ->
        resolveEligible(
          CrewMember(
            email = rec.normalizedEmail.ifBlank { rec.userId },
            displayName = rec.userName.ifBlank { rec.normalizedEmail.substringBefore("@") },
            userCode = rec.userCode,
          )
        )
      }
      .let { list ->
        if (predefinedEmails.isEmpty()) list else list.filter { it.normalizedEmail in predefinedEmails }
      }
    if (sameDayExisting.isNotEmpty()) {
      return deduplicateCrewMembersByEmailAndName(sameDayExisting) to false
    }

    val suggested = suggestCrewFromPreviousDay(records, project.id, targetDateKey)
      .mapNotNull(::resolveEligible)
      .let { list ->
        if (predefinedEmails.isEmpty()) list else list.filter { it.normalizedEmail in predefinedEmails }
      }
    if (suggested.isNotEmpty()) {
      return deduplicateCrewMembersByEmailAndName(suggested) to true
    }

    val selfDefault = defaultSelfCrewMember()
    val isSelfExempt = project.isAttendanceExempt(selfDefault.normalizedEmail)
    if (!requireFichaCode || isValidAttendanceActor(workerProfiles)) {
      if ((predefinedEmails.isEmpty() && !isSelfExempt) || selfDefault.normalizedEmail in predefinedEmails) {
        return listOf(selfDefault) to false
      }
    }
    return deduplicateCrewMembersByEmailAndName(predefined.take(1)) to false
  }

  fun setTodayCrewSelection(project: Project, members: List<CrewMember>) {
    val clean = filterEligibleCrewMembers(members, workerProfilesState.value)
    _manualCrewSelectionByProject.value = _manualCrewSelectionByProject.value + (project.id to clean)
  }

  fun prepareCrewSelectionForExit(
    project: Project,
    dateKey: String,
    workType: AttendanceWorkType,
    customActivityId: String = "",
  ) {
    if (isStandaloneAttendanceProjectId(project.id) ||
      effectiveCapabilities.value.isSoloRestrictedAttendance ||
      !allowsCrewSelection(workType) ||
      workType == AttendanceWorkType.CASA
    ) {
      return
    }
    val profiles = workerProfilesState.value
    val requireFichaCode = rawWorkerProfilesState.value is UiState.Success
    val current = resolvedCrewForDate(project, dateKey).first
    val pool = availableProjectCrewMembers(project, workerProfiles = profiles)
    val todayRecords = allAttendanceState.value.filter { it.projectId == project.id && it.dateKey == dateKey }
    val todayPending = allApprovalRequestsState.value.filter { req ->
      val reqType = req.resolvedType
      val targetEm = req.targetUserEmail.trim().lowercase(Locale.ROOT)
        .ifBlank { req.requesterEmail.trim().lowercase(Locale.ROOT) }
      val allowBodMatch = workType == AttendanceWorkType.PROYECTO &&
        req.resolvedWorkType == AttendanceWorkType.BODEGA &&
        isOfficialBodegueroMember(project, targetEm, profiles)
      req.projectId == project.id &&
        req.dateKey == dateKey &&
        req.resolvedStatus == ApprovalStatus.PENDING &&
        (reqType == ApprovalRequestType.ENTRY || reqType == ApprovalRequestType.MANUAL_ENTRY) &&
        req.entryTime.isNotBlank() &&
        ((req.resolvedWorkType == workType && (workType != AttendanceWorkType.CUSTOM || req.customActivityId == customActivityId)) || allowBodMatch)
    }
    val enteredFromRecords = todayRecords
      .filter { it.entryTime.isNotBlank() }
      .mapNotNull { rec ->
        canonicalizeCrewMemberWithFicha(
          CrewMember(
            email = rec.normalizedEmail.ifBlank { rec.userId },
            displayName = rec.userName.ifBlank { rec.normalizedEmail.substringBefore("@") },
            userCode = rec.userCode,
          ),
          profiles,
          requireFichaCode,
        )
      }
    val enteredFromPending = todayPending.mapNotNull { req ->
      val targetEm = req.targetUserEmail.trim().lowercase(Locale.ROOT).ifBlank { req.requesterEmail.trim().lowercase(Locale.ROOT) }
      canonicalizeCrewMemberWithFicha(
        CrewMember(
          email = targetEm,
          displayName = req.targetUserName.ifBlank { req.requesterName },
          userCode = req.userCode,
        ),
        profiles,
        requireFichaCode,
      )
    }
    val enteredAll = deduplicateCrewMembersByEmailAndName(enteredFromRecords + enteredFromPending + pool.filter { member ->
      val rec = findExistingRecordForMember(project.id, dateKey, member)
      val pend = findPendingEntryApprovalForMember(project.id, dateKey, member, workType, customActivityId)
      (rec != null && rec.entryTime.isNotBlank()) || pend != null
    })
    val enteredKeys = enteredAll.map { it.normalizedEmail }.toSet()
    val filteredCurrent = current.filter { it.normalizedEmail in enteredKeys }
    val self = defaultSelfCrewMember()
    val nextSelection = when {
      filteredCurrent.isNotEmpty() -> filteredCurrent
      self.normalizedEmail in enteredKeys -> listOf(self)
      enteredAll.isNotEmpty() -> enteredAll
      else -> return
    }
    // Ensure entered members appear in extraCrewMembersByProject so FlowRow chips remain visible
    val predefinedEmails = predefinedMembersForProject(project).map { it.normalizedEmail }.toSet()
    val missingInPredefined = nextSelection.filter { it.normalizedEmail !in predefinedEmails }
    if (missingInPredefined.isNotEmpty()) {
      val existingExtras = _extraCrewMembersByProject.value[project.id].orEmpty()
      _extraCrewMembersByProject.value = _extraCrewMembersByProject.value + (
        project.id to deduplicateCrewMembersByEmailAndName(existingExtras + missingInPredefined)
        )
    }
    _manualCrewSelectionByProject.value = _manualCrewSelectionByProject.value + (project.id to nextSelection)
  }

  fun toggleTodayCrewMember(project: Project, member: CrewMember) {
    val current = resolvedCrewForDate(project, todayDateKey()).first
    val targetEmail = member.normalizedEmail
    val exists = current.any { it.normalizedEmail == targetEmail }
    val updated = if (exists) {
      current.filterNot { it.normalizedEmail == targetEmail }
    } else {
      val eligible = canonicalizeCrewMemberWithFicha(
        member = member,
        workerProfiles = workerProfilesState.value,
        requireValidFichaCode = rawWorkerProfilesState.value is UiState.Success,
      )
      if (eligible == null) {
        _feedbackMessage.value = "El integrante debe tener correo y código válido en su ficha"
        return
      }
      current + eligible
    }
    _manualCrewSelectionByProject.value = _manualCrewSelectionByProject.value + (project.id to updated)
  }

  fun addCustomCrewMember(project: Project, rawInput: String): CrewMember? {
    val clean = rawInput.trim().take(100)
    if (clean.isBlank()) return null
    val cleanLower = clean.lowercase(Locale.ROOT)
    val requireFichaCode = rawWorkerProfilesState.value is UiState.Success
    val matchedFicha = workerProfilesState.value.firstOrNull { ficha ->
      (!requireFichaCode || ficha.hasValidAttendanceFicha) && (
        ficha.normalizedEmail == cleanLower ||
          (ficha.normalizedUserCode.isNotBlank() && ficha.normalizedUserCode == normalizeUserCode(clean)) ||
          ficha.bestDisplayName().equals(clean, ignoreCase = true)
        )
    }
    if (requireFichaCode && matchedFicha == null) {
      _feedbackMessage.value = "Solo puedes añadir usuarios cuya ficha tenga correo y código asignado."
      return null
    }
    val memberToUse = if (matchedFicha != null) {
      CrewMember(
        email = matchedFicha.normalizedEmail,
        displayName = matchedFicha.bestDisplayName(),
        userCode = matchedFicha.normalizedUserCode.take(30),
      )
    } else {
      val existingPool = availableProjectCrewMembers(project)
      existingPool.firstOrNull { member ->
        member.normalizedEmail == cleanLower || member.bestLabel().equals(clean, ignoreCase = true)
      } ?: run {
        if (!clean.contains("@")) {
          _feedbackMessage.value = "Selecciona una ficha con correo y código válido."
          return null
        }
        CrewMember(email = cleanLower, displayName = cleanLower.substringBefore("@"))
      }
    }

    val existingExtras = _extraCrewMembersByProject.value[project.id].orEmpty()
    if (existingExtras.none { it.normalizedEmail == memberToUse.normalizedEmail }) {
      _extraCrewMembersByProject.value =
        _extraCrewMembersByProject.value + (project.id to (existingExtras + memberToUse))
      viewModelScope.launch {
        val result = repository.addCrewMembersToProjectRoster(
          project = project,
          newMembers = listOf(memberToUse),
          knownWorkerProfiles = workerProfilesState.value,
        )
        result
          .onSuccess {
            _feedbackMessage.value = "${memberToUse.bestLabel()} agregado al equipo del proyecto"
          }
          .onFailure { error ->
            _feedbackMessage.value = error.localizedMessage ?: "Integrante agregado localmente"
          }
      }
    } else {
      _feedbackMessage.value = "${memberToUse.bestLabel()} ya existe en el equipo y fue seleccionado"
    }

    val current = resolvedCrewForDate(project, todayDateKey()).first
    if (current.none { it.normalizedEmail == memberToUse.normalizedEmail }) {
      _manualCrewSelectionByProject.value =
        _manualCrewSelectionByProject.value + (project.id to (current + memberToUse))
    }
    return memberToUse
  }

  fun applyPresetCrew(project: Project, crew: AttendanceCrew) {
    val cleanPresetMembers = filterEligibleCrewMembers(crew.members, workerProfilesState.value)
    if (cleanPresetMembers.isEmpty()) {
      _feedbackMessage.value = "El equipo no contiene integrantes con correo y código válido en su ficha."
      return
    }
    val existingExtras = _extraCrewMembersByProject.value[project.id].orEmpty().toMutableList()
    cleanPresetMembers.forEach { member ->
      val key = member.normalizedEmail
      if (key.isNotBlank() &&
        project.memberEmails.none { it.equals(key, ignoreCase = true) } &&
        existingExtras.none { it.normalizedEmail == key }
      ) {
        existingExtras.add(member)
      }
    }
    _extraCrewMembersByProject.value = _extraCrewMembersByProject.value + (project.id to existingExtras)
    _manualCrewSelectionByProject.value = _manualCrewSelectionByProject.value + (project.id to cleanPresetMembers)
    _feedbackMessage.value = "Equipo \"${crew.name}\" seleccionado (${cleanPresetMembers.size})"
  }

  fun selectAllProjectMembersForCrew(project: Project) {
    val all = availableProjectCrewMembers(project)
    _manualCrewSelectionByProject.value = _manualCrewSelectionByProject.value + (project.id to all)
  }

  fun resetCrewToPreviousDaySuggestion(project: Project) {
    _manualCrewSelectionByProject.value = _manualCrewSelectionByProject.value - project.id
  }

  fun savePresetCrew(project: Project, crewName: String, members: List<CrewMember>) {
    if (_isMutating.value) return
    val cleanMembers = filterEligibleCrewMembers(members, workerProfilesState.value)
    if (cleanMembers.isEmpty()) {
      _feedbackMessage.value = "Solo puedes guardar integrantes que tengan ficha con correo y código."
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.saveAttendanceCrew(
        project = project,
        name = crewName,
        members = cleanMembers,
        knownWorkerProfiles = workerProfilesState.value,
      )
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Equipo \"$crewName\" guardado" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al guardar equipo"
        }
    }
  }

  fun deletePresetCrew(crew: AttendanceCrew) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.deleteAttendanceCrew(crew.projectId, crew.id)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Equipo \"${crew.name}\" eliminado" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al eliminar equipo"
        }
    }
  }

  private fun findExistingRecordForMember(
    projectId: String,
    dateKey: String,
    member: CrewMember,
  ): AttendanceRecord? {
    val cleanEmail = member.normalizedEmail
    val uidForMember = if (cleanEmail.equals(currentUserEmail, ignoreCase = true)) currentUserId else ""
    val memberCode = member.userCode.trim().ifBlank {
      resolveWorkerProfileForIdentity(workerProfilesState.value, cleanEmail)?.userCode.orEmpty()
    }
    return allAttendanceState.value
      .filter { rec ->
        rec.projectId == projectId &&
          rec.dateKey == dateKey &&
          rec.belongsToUser(uidForMember, cleanEmail, memberCode, workerProfilesState.value)
      }
      .sortedByDescending { it.entryTime.isNotBlank() && it.exitTime.isBlank() }
      .firstOrNull()
  }

  private fun findPendingEntryApprovalForMember(
    projectId: String,
    dateKey: String,
    member: CrewMember,
    workType: AttendanceWorkType,
    customActivityId: String,
  ): AttendanceApprovalRequest? {
    val cleanEmail = member.normalizedEmail
    val memberCode = normalizeUserCode(
      member.userCode.trim().ifBlank {
        resolveWorkerProfileForIdentity(workerProfilesState.value, cleanEmail)?.userCode.orEmpty()
      }
    )
    val project = resolveProjectForRecordOrRequest(projectId)
    val isOfficialBodOnProyecto = workType == AttendanceWorkType.PROYECTO &&
      !isStandaloneAttendanceProjectId(projectId) &&
      project != null &&
      isOfficialBodegueroMember(project, cleanEmail, workerProfilesState.value)
    return allApprovalRequestsState.value
      .filter { req ->
        val reqType = req.resolvedType
        val matchesWt = (req.resolvedWorkType == workType && (workType != AttendanceWorkType.CUSTOM || req.customActivityId == customActivityId)) ||
          (isOfficialBodOnProyecto && req.resolvedWorkType == AttendanceWorkType.BODEGA)
        req.projectId == projectId &&
          req.dateKey == dateKey &&
          req.resolvedStatus == ApprovalStatus.PENDING &&
          (reqType == ApprovalRequestType.ENTRY || reqType == ApprovalRequestType.MANUAL_ENTRY) &&
          req.entryTime.isNotBlank() &&
          matchesWt
      }
      .firstOrNull { req ->
        val reqTargetEmail = req.targetUserEmail.trim().lowercase(Locale.ROOT)
        val reqTargetCode = normalizeUserCode(req.userCode)
        (cleanEmail.isNotBlank() && reqTargetEmail == cleanEmail) ||
          (memberCode.isNotBlank() && reqTargetCode.isNotBlank() && reqTargetCode == memberCode) ||
          (cleanEmail.isNotBlank() &&
            resolveWorkerProfileForIdentity(workerProfilesState.value, reqTargetEmail, reqTargetCode)?.let { wp ->
              wp.normalizedEmail == cleanEmail || (memberCode.isNotBlank() && wp.normalizedUserCode == memberCode)
            } == true)
      }
  }

  private fun isRecordAlreadyMarked(rec: AttendanceRecord?): Boolean =
    rec != null && (
      rec.entryTime.isNotBlank() ||
        rec.exitTime.isNotBlank() ||
        rec.resolvedWorkType == AttendanceWorkType.CASA
      )

  private fun submitApprovalRequestsBatch(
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
    successMessage: String,
    customActivityId: String = "",
    manualTime: Boolean = false,
  ) {
    val requesterRole = effectiveRoleFor(project)
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.submitAttendanceApprovalRequests(
        project = project,
        requestType = requestType,
        members = members,
        workType = workType,
        modality = modality,
        dateKey = dateKey,
        displayDate = displayDate,
        monthKey = monthKey,
        entryTime = entryTime,
        lunchTime = lunchTime,
        exitTime = exitTime,
        holiday = holiday,
        latitude = latitude,
        longitude = longitude,
        note = note,
        targetRecordId = targetRecordId,
        originalSummary = originalSummary,
        requesterRole = requesterRole,
        knownWorkerProfiles = workerProfilesState.value,
        customActivityId = customActivityId,
        codeCatalog = workspaceCodeCatalog.value,
        manualTime = manualTime,
      )
      _isMutating.value = false
      result
        .onSuccess {
          val offlineSuffix = if (!repository.isDeviceOnlineNow() && !successMessage.contains("Sin conexión", ignoreCase = true)) {
            " · Sin conexión: guardado en Pendiente de carga (se subirá al recuperar señal)"
          } else {
            ""
          }
          _feedbackMessage.value = "$successMessage$offlineSuffix"
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al enviar solicitud de aprobación"
        }
    }
  }

  private fun clampModalityForWorkType(
    workType: AttendanceWorkType,
    modality: AttendanceModality,
  ): AttendanceModality =
    if (workType == AttendanceWorkType.PROYECTO) modality else AttendanceModality.NORMAL

  private var isFlushingApprovalQueue = false

  private fun currentApproverDisplayName(): String =
    workerProfilesState.value
      .firstOrNull { it.normalizedEmail == currentUserEmail.trim().lowercase(Locale.ROOT) }
      ?.bestDisplayName()
      ?.takeIf { it.isNotBlank() }
      ?: currentUserDisplayName.ifBlank { currentUserEmail.substringBefore("@") }

  private fun dispatchTelegramForApprovedAttendance(
    project: Project,
    request: AttendanceApprovalRequest,
    outcome: com.example.data.ApprovedAttendanceOutcome,
  ) {
    val approverName = currentApproverDisplayName()
    if (request.resolvedType == ApprovalRequestType.DELETE_ATTENDANCE) {
      outcome.deletedRecord?.let { deleted ->
        syncTelegramOnAttendanceDeleted(project, deleted)
      }
      return
    }
    val upsertedRec = outcome.upsertedRecords.firstOrNull()
    val hasStoredTelegramId = upsertedRec != null &&
      (upsertedRec.telegramEntryMessageId > 0L || upsertedRec.telegramExitMessageId > 0L)
    if (request.resolvedType == ApprovalRequestType.EDIT_ATTENDANCE && hasStoredTelegramId) {
      syncTelegramMessagesForUpdatedRecords(
        project = project,
        updatedRecords = outcome.upsertedRecords,
        approvedByName = approverName,
      )
      return
    }
    val targetEmail = request.targetUserEmail.trim().lowercase(Locale.ROOT)
      .ifBlank { request.requesterEmail.trim().lowercase(Locale.ROOT) }
    val resolvedName = request.targetUserName.trim().ifBlank { targetEmail.substringBefore("@") }
    val wt = request.resolvedWorkType
    val isManualExitApproval = request.resolvedType == ApprovalRequestType.MANUAL_ENTRY &&
      request.exitTime.isNotBlank() &&
      request.targetRecordId.isNotBlank()
    val hasEntryAndExit = !isManualExitApproval &&
      request.entryTime.isNotBlank() &&
      request.exitTime.isNotBlank()
    val isEntryMsg = !isManualExitApproval && request.exitTime.isBlank()
    val primaryTime = when {
      wt == AttendanceWorkType.CASA -> ""
      isManualExitApproval -> request.exitTime
      hasEntryAndExit -> request.entryTime
      request.exitTime.isNotBlank() -> request.exitTime
      else -> request.entryTime
    }
    val effectiveManualFlag = upsertedRec?.manualTime == true ||
      request.manualTime ||
      request.resolvedType == ApprovalRequestType.MANUAL_ENTRY
    launchAttendanceTelegramDispatch(
      isEntry = if (hasEntryAndExit) true else isEntryMsg,
      project = project,
      displayDate = request.displayDate,
      timeHhMm = primaryTime,
      members = listOf(CrewMember(email = targetEmail, displayName = resolvedName)),
      isHoliday = false,
      exitTimeHhMm = if (hasEntryAndExit) request.exitTime else null,
      workType = wt,
      latitude = request.latitude,
      longitude = request.longitude,
      lunchTimeHhMm = if (isManualExitApproval || hasEntryAndExit) request.lunchTime else "",
      modality = request.resolvedModality,
      customActivityId = request.customActivityId,
      note = request.note,
      approvedByName = approverName,
      isManualTime = effectiveManualFlag,
      projectIdForMessageId = project.id,
      recordIdsForMessageId = outcome.upsertedRecords.map { it.id },
    )
  }

  private suspend fun flushPendingApprovalQueue() {
    if (isFlushingApprovalQueue || !repository.isDeviceOnlineNow()) return
    isFlushingApprovalQueue = true
    try {
      val queue = preferencesStore.pendingApprovalQueue.first()
      if (queue.isEmpty()) return
      val allReqs = allApprovalRequestsState.value
      for (item in queue) {
        if (!repository.isDeviceOnlineNow()) break
        val req = allReqs.firstOrNull { it.id == item.requestId && it.projectId == item.projectId } ?: continue
        if (!req.isPending) {
          preferencesStore.removePendingApprovalAction(item.requestId, item.projectId)
          val resolver = req.resolvedByName.ifBlank { req.resolvedByEmail }.ifBlank { "otro administrador" }
          _feedbackMessage.value = "Solicitud (${req.displayDate}) ya fue ${req.resolvedStatus.label.lowercase(Locale.ROOT)} por $resolver"
          continue
        }
        val project = resolveProjectForRecordOrRequest(req.projectId, req.adminEmails)
        if (project == null) {
          preferencesStore.removePendingApprovalAction(item.requestId, item.projectId)
          continue
        }
        if (!effectiveIsApproverAdmin(project)) {
          preferencesStore.removePendingApprovalAction(item.requestId, item.projectId)
          continue
        }
        if (item.action == PendingApprovalAction.ACTION_REJECT) {
          val res = repository.rejectAttendanceRequest(
            project = project,
            request = req,
            reason = item.reason,
            knownWorkerProfiles = workerProfilesState.value,
          )
          res.onSuccess { outcome ->
            preferencesStore.removePendingApprovalAction(item.requestId, item.projectId)
            if (outcome.status == ApprovalResolutionStatus.ALREADY_RESOLVED) {
              val resolver = outcome.resolvedByName.ifBlank { outcome.resolvedByEmail }.ifBlank { "otro administrador" }
              _feedbackMessage.value = "Solicitud (${req.displayDate}) ya fue ${outcome.existingStatusLabel.lowercase(Locale.ROOT)} por $resolver"
            } else {
              _feedbackMessage.value = "Rechazo offline sincronizado: ${req.targetUserName} (${req.displayDate})"
            }
          }.onFailure { err ->
            if (repository.isTransientOfflineException(err) || !repository.isDeviceOnlineNow()) {
              return
            }
            preferencesStore.removePendingApprovalAction(item.requestId, item.projectId)
          }
        } else {
          val res = repository.approveAttendanceRequest(
            project = project,
            request = req,
            knownWorkerProfiles = workerProfilesState.value,
          )
          res.onSuccess { outcome ->
            preferencesStore.removePendingApprovalAction(item.requestId, item.projectId)
            if (outcome.status == ApprovalResolutionStatus.ALREADY_RESOLVED) {
              val resolver = outcome.resolvedByName.ifBlank { outcome.resolvedByEmail }.ifBlank { "otro administrador" }
              _feedbackMessage.value = "Solicitud (${req.displayDate}) ya fue ${outcome.existingStatusLabel.lowercase(Locale.ROOT)} por $resolver"
            } else {
              dispatchTelegramForApprovedAttendance(project, req, outcome)
              _feedbackMessage.value = "Aprobación offline sincronizada: ${req.targetUserName} (${req.displayDate})"
            }
          }.onFailure { err ->
            if (repository.isTransientOfflineException(err) || !repository.isDeviceOnlineNow()) {
              return
            }
            preferencesStore.removePendingApprovalAction(item.requestId, item.projectId)
          }
        }
      }
    } finally {
      isFlushingApprovalQueue = false
    }
  }

  fun approveAttendanceRequest(request: AttendanceApprovalRequest) {
    val project = resolveProjectForRecordOrRequest(request.projectId, request.adminEmails)
    if (project == null) {
      _feedbackMessage.value = "Proyecto de la solicitud no disponible"
      return
    }
    val canApprove = effectiveIsApproverAdmin(project)
    if (!canApprove) {
      _feedbackMessage.value = if (effectiveIsAdmin(project)) {
        "El Administrativo Corporativo no aprueba solicitudes; solo recibe confirmaciones de las suyas"
      } else {
        "Solo un Administrativo Gold o Platinum autorizado puede aprobar esta solicitud"
      }
      return
    }
    viewModelScope.launch {
      if (!repository.isDeviceOnlineNow()) {
        preferencesStore.enqueuePendingApprovalAction(
          PendingApprovalAction(
            requestId = request.id,
            projectId = request.projectId,
            projectName = project.name.ifBlank { request.projectName },
            action = PendingApprovalAction.ACTION_APPROVE,
            queuedAtMillis = System.currentTimeMillis(),
            actorEmail = currentUserEmail.trim().lowercase(Locale.ROOT),
            actorName = currentApproverDisplayName(),
          )
        )
        _feedbackMessage.value = "Sin conexión · Aprobación guardada en cola offline (prevalecerá quien resuelva primero con red)"
        return@launch
      }
      _isMutating.value = true
      val result = repository.approveAttendanceRequest(
        project = project,
        request = request,
        knownWorkerProfiles = workerProfilesState.value,
      )
      _isMutating.value = false
      result
        .onSuccess { outcome ->
          if (outcome.status == ApprovalResolutionStatus.ALREADY_RESOLVED) {
            val resolver = outcome.resolvedByName.ifBlank { outcome.resolvedByEmail }.ifBlank { "otro administrador" }
            _feedbackMessage.value = "Ya fue ${outcome.existingStatusLabel.lowercase(Locale.ROOT)} por $resolver"
          } else {
            _feedbackMessage.value = "Solicitud aprobada: ${request.targetUserName} (${request.displayDate})"
            dispatchTelegramForApprovedAttendance(project, request, outcome)
          }
        }
        .onFailure { error ->
          if (repository.isTransientOfflineException(error) || !repository.isDeviceOnlineNow()) {
            preferencesStore.enqueuePendingApprovalAction(
              PendingApprovalAction(
                requestId = request.id,
                projectId = request.projectId,
                projectName = project.name.ifBlank { request.projectName },
                action = PendingApprovalAction.ACTION_APPROVE,
                queuedAtMillis = System.currentTimeMillis(),
                actorEmail = currentUserEmail.trim().lowercase(Locale.ROOT),
                actorName = currentApproverDisplayName(),
              )
            )
            _feedbackMessage.value = "Sin conexión · Aprobación guardada en cola offline (prevalecerá quien resuelva primero con red)"
          } else {
            _feedbackMessage.value = error.localizedMessage ?: "No se pudo aprobar la solicitud"
          }
        }
    }
  }

  fun rejectAttendanceRequest(request: AttendanceApprovalRequest, reason: String = "") {
    val project = resolveProjectForRecordOrRequest(request.projectId, request.adminEmails)
    if (project == null) {
      _feedbackMessage.value = "Proyecto de la solicitud no disponible"
      return
    }
    val canReject = effectiveIsApproverAdmin(project)
    if (!canReject) {
      _feedbackMessage.value = if (effectiveIsAdmin(project)) {
        "El Administrativo Corporativo no rechaza solicitudes; solo recibe confirmaciones de las suyas"
      } else {
        "Solo un Administrativo Gold o Platinum autorizado puede rechazar esta solicitud"
      }
      return
    }
    viewModelScope.launch {
      if (!repository.isDeviceOnlineNow()) {
        preferencesStore.enqueuePendingApprovalAction(
          PendingApprovalAction(
            requestId = request.id,
            projectId = request.projectId,
            projectName = project.name.ifBlank { request.projectName },
            action = PendingApprovalAction.ACTION_REJECT,
            reason = reason.trim().take(150),
            queuedAtMillis = System.currentTimeMillis(),
            actorEmail = currentUserEmail.trim().lowercase(Locale.ROOT),
            actorName = currentApproverDisplayName(),
          )
        )
        _feedbackMessage.value = "Sin conexión · Rechazo guardado en cola offline (prevalecerá quien resuelva primero con red)"
        return@launch
      }
      _isMutating.value = true
      val result = repository.rejectAttendanceRequest(
        project = project,
        request = request,
        reason = reason,
        knownWorkerProfiles = workerProfilesState.value,
      )
      _isMutating.value = false
      result
        .onSuccess { outcome ->
          if (outcome.status == ApprovalResolutionStatus.ALREADY_RESOLVED) {
            val resolver = outcome.resolvedByName.ifBlank { outcome.resolvedByEmail }.ifBlank { "otro administrador" }
            _feedbackMessage.value = "Ya fue ${outcome.existingStatusLabel.lowercase(Locale.ROOT)} por $resolver"
          } else {
            _feedbackMessage.value = "Solicitud rechazada"
          }
        }
        .onFailure { error ->
          if (repository.isTransientOfflineException(error) || !repository.isDeviceOnlineNow()) {
            preferencesStore.enqueuePendingApprovalAction(
              PendingApprovalAction(
                requestId = request.id,
                projectId = request.projectId,
                projectName = project.name.ifBlank { request.projectName },
                action = PendingApprovalAction.ACTION_REJECT,
                reason = reason.trim().take(150),
                queuedAtMillis = System.currentTimeMillis(),
                actorEmail = currentUserEmail.trim().lowercase(Locale.ROOT),
                actorName = currentApproverDisplayName(),
              )
            )
            _feedbackMessage.value = "Sin conexión · Rechazo guardado en cola offline (prevalecerá quien resuelva primero con red)"
          } else {
            _feedbackMessage.value = error.localizedMessage ?: "No se pudo rechazar la solicitud"
          }
        }
    }
  }

  fun toggleTodayHoliday(
    project: Project,
    currentIsHoliday: Boolean,
    todayRecordsForProject: List<AttendanceRecord>,
  ) {
    val nextHoliday = !currentIsHoliday
    if (todayRecordsForProject.isEmpty()) {
      _todayHolidayOverrideByProject.value =
        _todayHolidayOverrideByProject.value + (project.id to nextHoliday)
      _feedbackMessage.value = if (nextHoliday) {
        "Hoy marcado como feriado (100%)"
      } else {
        "Feriado de hoy desactivado"
      }
      return
    }
    if (!effectiveIsApproverAdmin(project)) {
      val firstRec = todayRecordsForProject.first()
      val member = CrewMember(
        email = firstRec.normalizedEmail.ifBlank { firstRec.userId },
        displayName = firstRec.userName,
      )
      submitApprovalRequestsBatch(
        project = project,
        requestType = ApprovalRequestType.EDIT_ATTENDANCE,
        members = listOf(member),
        workType = firstRec.resolvedWorkType,
        modality = firstRec.resolvedModality,
        dateKey = firstRec.dateKey,
        displayDate = firstRec.displayDate,
        monthKey = firstRec.monthKey,
        entryTime = firstRec.entryTime,
        lunchTime = firstRec.lunchTime,
        exitTime = firstRec.exitTime,
        holiday = nextHoliday,
        note = firstRec.note,
        targetRecordId = firstRec.id,
        originalSummary = "Feriado: ${if (firstRec.holiday) "Sí" else "No"} -> ${if (nextHoliday) "Sí" else "No"}",
        successMessage = "Cambio de feriado enviado a Administrativo para aprobación",
      )
      return
    }
    _todayHolidayOverrideByProject.value =
      _todayHolidayOverrideByProject.value + (project.id to nextHoliday)
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.setAttendanceHolidayForDate(
        projectId = project.id,
        recordsForDate = todayRecordsForProject,
        holiday = nextHoliday,
        project = project,
        knownWorkerProfiles = workerProfilesState.value,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = if (nextHoliday) {
            "Hoy marcado como feriado (pago 100%)"
          } else {
            "Feriado de hoy desactivado"
          }
          syncTelegramMessagesForUpdatedRecords(
            project = project,
            updatedRecords = todayRecordsForProject.map { it.copy(holiday = nextHoliday) },
          )
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al actualizar feriado"
        }
    }
  }

  fun toggleRecordHoliday(record: AttendanceRecord) {
    val nextHoliday = !record.holiday
    val project = resolveProjectForRecordOrRequest(record.projectId, record.adminEmails)
    if (project != null && !effectiveIsApproverAdmin(project)) {
      val member = CrewMember(
        email = record.normalizedEmail.ifBlank { record.userId },
        displayName = record.userName,
      )
      submitApprovalRequestsBatch(
        project = project,
        requestType = ApprovalRequestType.EDIT_ATTENDANCE,
        members = listOf(member),
        workType = record.resolvedWorkType,
        modality = record.resolvedModality,
        dateKey = record.dateKey,
        displayDate = record.displayDate,
        monthKey = record.monthKey,
        entryTime = record.entryTime,
        lunchTime = record.lunchTime,
        exitTime = record.exitTime,
        holiday = nextHoliday,
        note = record.note,
        targetRecordId = record.id,
        originalSummary = "Feriado ${record.displayDate}: ${if (record.holiday) "Sí" else "No"} -> ${if (nextHoliday) "Sí" else "No"}",
        successMessage = "Solicitud de cambio de feriado (${record.displayDate}) enviada a Administrativo",
      )
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.setAttendanceHolidayForDate(
        projectId = record.projectId,
        recordsForDate = listOf(record),
        holiday = nextHoliday,
        project = project,
        knownWorkerProfiles = workerProfilesState.value,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = if (nextHoliday) {
            "Día ${record.displayDate} marcado como feriado (100%)"
          } else {
            "Feriado quitado de ${record.displayDate}"
          }
          if (project != null) {
            syncTelegramMessagesForUpdatedRecords(
              project = project,
              updatedRecords = listOf(record.copy(holiday = nextHoliday)),
            )
          }
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al actualizar feriado"
        }
    }
  }

  fun markTodayEntry(
    project: Project,
    members: List<CrewMember>,
    manualTime: String? = null,
    isManualClock: Boolean = manualTime != null,
    isHoliday: Boolean? = null,
    workType: AttendanceWorkType = AttendanceWorkType.PROYECTO,
    modality: AttendanceModality = AttendanceModality.NORMAL,
    lunchTime: String? = null,
    latitude: Double? = null,
    longitude: Double? = null,
    customActivityId: String = "",
    note: String = "",
  ) {
    if (!isValidAttendanceActor()) {
      _feedbackMessage.value = "Tu ficha de personal debe tener correo y código asignado para marcar asistencia"
      return
    }
    val rawMembers = if (!allowsCrewSelection(workType) || effectiveCapabilities.value.isSoloRestrictedAttendance) {
      listOf(defaultSelfCrewMember())
    } else {
      members
    }
    val effectiveMembers = filterEligibleCrewMembers(rawMembers)
    if (effectiveMembers.isEmpty()) {
      _feedbackMessage.value = if (rawMembers.isEmpty()) {
        "Selecciona al menos un integrante"
      } else {
        "Los integrantes deben tener ficha con correo y código válido"
      }
      return
    }
    val now = Date()
    val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
    val displayDate = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(now)
    val monthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(now)
    val time = if (workType == AttendanceWorkType.CASA) {
      ""
    } else {
      manualTime ?: SimpleDateFormat("HH:mm", Locale.US).format(now)
    }
    val effectiveHoliday = false
    val resolvedModality = clampModalityForWorkType(workType, modality)
    val cleanNote = note.trim().take(150)
    val isAdmin = effectiveIsApproverAdmin(project)

    if (!isAdmin) {
      val alreadyMarkedMembers = effectiveMembers.filter { m ->
        isRecordAlreadyMarked(findExistingRecordForMember(project.id, dateKey, m))
      }
      val unmarkedMembers = effectiveMembers.filterNot { m ->
        isRecordAlreadyMarked(findExistingRecordForMember(project.id, dateKey, m))
      }

      if (alreadyMarkedMembers.isNotEmpty()) {
        alreadyMarkedMembers.forEach { member ->
          val ex = findExistingRecordForMember(project.id, dateKey, member)
          submitApprovalRequestsBatch(
            project = project,
            requestType = ApprovalRequestType.EDIT_ATTENDANCE,
            members = listOf(member),
            workType = workType,
            modality = resolvedModality,
            dateKey = dateKey,
            displayDate = displayDate,
            monthKey = monthKey,
            entryTime = time,
            lunchTime = lunchTime ?: ex?.lunchTime.orEmpty(),
            exitTime = ex?.exitTime.orEmpty(),
            holiday = effectiveHoliday ?: ex?.holiday ?: false,
            latitude = latitude,
            longitude = longitude,
            note = cleanNote.ifBlank { ex?.note.orEmpty() },
            targetRecordId = ex?.id.orEmpty(),
            originalSummary = "Ingreso previo: ${ex?.entryTime?.ifBlank { "--:--" } ?: "--:--"}",
            successMessage = "Ya existía registro hoy: solicitud de edición enviada a Administrativo Gold o Platinum",
            customActivityId = customActivityId,
            manualTime = isManualClock,
          )
        }
        if (unmarkedMembers.isEmpty()) return
      }

      val reqType = if (isManualClock) ApprovalRequestType.MANUAL_ENTRY else ApprovalRequestType.ENTRY
      val label = if (isManualClock) "hora manual" else "ingreso"
      submitApprovalRequestsBatch(
        project = project,
        requestType = reqType,
        members = unmarkedMembers,
        workType = workType,
        modality = resolvedModality,
        dateKey = dateKey,
        displayDate = displayDate,
        monthKey = monthKey,
        entryTime = time,
        lunchTime = lunchTime.orEmpty(),
        holiday = effectiveHoliday ?: false,
        latitude = latitude,
        longitude = longitude,
        note = cleanNote,
        successMessage = "Solicitud de $label enviada para autorización de Administrativo Gold o Platinum",
        customActivityId = customActivityId,
        manualTime = isManualClock,
      )
      return
    }

    saveAttendanceBatchEntryExit(
      project = project,
      members = effectiveMembers,
      dateKey = dateKey,
      displayDate = displayDate,
      monthKey = monthKey,
      entryTime = time,
      exitTime = null,
      lunchTime = lunchTime,
      workType = workType,
      modality = resolvedModality,
      latitude = latitude,
      longitude = longitude,
      holiday = effectiveHoliday,
      note = cleanNote.takeIf { it.isNotBlank() },
      customActivityId = customActivityId,
      notifyTelegram = true,
      manualTime = isManualClock,
    )
  }

  fun markTodayExit(
    project: Project,
    members: List<CrewMember>,
    manualTime: String? = null,
    isManualClock: Boolean = manualTime != null,
    isHoliday: Boolean? = null,
    workType: AttendanceWorkType = AttendanceWorkType.PROYECTO,
    modality: AttendanceModality = AttendanceModality.NORMAL,
    lunchTime: String? = null,
    latitude: Double? = null,
    longitude: Double? = null,
    customActivityId: String = "",
    note: String = "",
  ) {
    if (!isValidAttendanceActor()) {
      _feedbackMessage.value = "Tu ficha de personal debe tener correo y código asignado para marcar salida"
      return
    }
    val rawMembers = if (!allowsCrewSelection(workType) || effectiveCapabilities.value.isSoloRestrictedAttendance) {
      listOf(defaultSelfCrewMember())
    } else {
      members
    }
    val effectiveMembers = filterEligibleCrewMembers(rawMembers)
    if (effectiveMembers.isEmpty()) {
      _feedbackMessage.value = if (rawMembers.isEmpty()) {
        "Selecciona al menos un integrante"
      } else {
        "Los integrantes deben tener ficha con correo y código válido"
      }
      return
    }
    val now = Date()
    val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
    val displayDate = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(now)
    val monthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(now)
    val time = if (workType == AttendanceWorkType.CASA) {
      ""
    } else {
      manualTime ?: SimpleDateFormat("HH:mm", Locale.US).format(now)
    }
    val effectiveHoliday = false
    val pendingEntryByEmail = effectiveMembers.associate { m ->
      m.normalizedEmail to findPendingEntryApprovalForMember(project.id, dateKey, m, workType, customActivityId)
    }

    val resolvedModality = clampModalityForWorkType(workType, modality)
    val cleanNote = note.trim().take(150)
    val isAdmin = effectiveIsApproverAdmin(project)

    if (!isAdmin) {
      val closedMembers = effectiveMembers.filter { m ->
        val ex = findExistingRecordForMember(project.id, dateKey, m)
        ex != null && ex.exitTime.isNotBlank()
      }
      if (closedMembers.isNotEmpty()) {
        closedMembers.forEach { member ->
          val ex = findExistingRecordForMember(project.id, dateKey, member)!!
          submitApprovalRequestsBatch(
            project = project,
            requestType = ApprovalRequestType.EDIT_ATTENDANCE,
            members = listOf(member),
            workType = workType,
            modality = if (workType == AttendanceWorkType.PROYECTO && (ex.resolvedModality == AttendanceModality.STANDBY || resolvedModality == AttendanceModality.STANDBY)) {
              AttendanceModality.STANDBY
            } else {
              resolvedModality
            },
            dateKey = dateKey,
            displayDate = displayDate,
            monthKey = monthKey,
            entryTime = ex.entryTime,
            lunchTime = lunchTime ?: ex.lunchTime,
            exitTime = time,
            holiday = effectiveHoliday,
            latitude = latitude,
            longitude = longitude,
            note = cleanNote.ifBlank { ex.note },
            targetRecordId = ex.id,
            originalSummary = "Salida previa: ${ex.exitTime}",
            successMessage = "Salida ya marcada: solicitud de edición enviada a Administrativo Gold o Platinum",
            customActivityId = customActivityId,
            manualTime = isManualClock,
          )
        }
      }
      val pendingOnlyMembers = (effectiveMembers - closedMembers.toSet()).filter { m ->
        val ex = findExistingRecordForMember(project.id, dateKey, m)
        (ex == null || ex.entryTime.isBlank()) && pendingEntryByEmail[m.normalizedEmail] != null
      }
      if (pendingOnlyMembers.isNotEmpty()) {
        viewModelScope.launch {
          _isMutating.value = true
          var lastError: Throwable? = null
          pendingOnlyMembers.forEach { member ->
            val req = pendingEntryByEmail[member.normalizedEmail] ?: return@forEach
            val res = repository.attachExitToPendingApprovalRequest(
              project = project,
              request = req,
              exitTime = time,
              lunchTime = lunchTime.orEmpty(),
              modality = resolvedModality,
              holiday = effectiveHoliday,
              manualTime = isManualClock,
              latitude = latitude,
              longitude = longitude,
              note = cleanNote,
            )
            res.onFailure { lastError = it }
          }
          _isMutating.value = false
          val err = lastError
          if (err == null) {
            val online = repository.isDeviceOnlineNow()
            _feedbackMessage.value = if (online) {
              "Salida ($time) agregada a tu solicitud pendiente de confirmación"
            } else {
              "Sin conexión: salida ($time) guardada junto a tu ingreso pendiente · Auto-sync"
            }
          } else {
            _feedbackMessage.value = err.localizedMessage ?: "Error al registrar salida en solicitud pendiente"
          }
        }
      }
      val openShiftMembers = (effectiveMembers - closedMembers.toSet() - pendingOnlyMembers.toSet()).filter { m ->
        val ex = findExistingRecordForMember(project.id, dateKey, m)
        ex != null && ex.entryTime.isNotBlank() && ex.exitTime.isBlank()
      }
      if (openShiftMembers.isNotEmpty()) {
        if (isManualClock) {
          openShiftMembers.forEach { member ->
            val ex = findExistingRecordForMember(project.id, dateKey, member)!!
            submitApprovalRequestsBatch(
              project = project,
              requestType = ApprovalRequestType.MANUAL_ENTRY,
              members = listOf(member),
              workType = workType,
              modality = if (workType == AttendanceWorkType.PROYECTO && (ex.resolvedModality == AttendanceModality.STANDBY || resolvedModality == AttendanceModality.STANDBY)) {
                AttendanceModality.STANDBY
              } else {
                resolvedModality
              },
              dateKey = dateKey,
              displayDate = displayDate,
              monthKey = monthKey,
              entryTime = ex.entryTime,
              lunchTime = lunchTime ?: ex.lunchTime,
              exitTime = time,
              holiday = effectiveHoliday,
              latitude = latitude,
              longitude = longitude,
              note = cleanNote.ifBlank { ex.note },
              targetRecordId = ex.id,
              originalSummary = "Salida con hora manual: $time",
              successMessage = "Solicitud de salida manual enviada para autorización de Administrativo Gold o Platinum",
              customActivityId = customActivityId,
              manualTime = true,
            )
          }
        } else {
          saveAttendanceBatchEntryExit(
            project = project,
            members = openShiftMembers,
            dateKey = dateKey,
            displayDate = displayDate,
            monthKey = monthKey,
            entryTime = null,
            exitTime = time,
            lunchTime = lunchTime,
            workType = workType,
            modality = resolvedModality,
            latitude = latitude,
            longitude = longitude,
            holiday = effectiveHoliday,
            note = cleanNote.takeIf { it.isNotBlank() },
            customActivityId = customActivityId,
            notifyTelegram = true,
            manualTime = isManualClock,
          )
        }
      }
      val unrecordedExitMembers = effectiveMembers - closedMembers.toSet() - pendingOnlyMembers.toSet() - openShiftMembers.toSet()
      if (unrecordedExitMembers.isNotEmpty()) {
        if (workType == AttendanceWorkType.CASA) {
          saveAttendanceBatchEntryExit(
            project = project,
            members = unrecordedExitMembers,
            dateKey = dateKey,
            displayDate = displayDate,
            monthKey = monthKey,
            entryTime = "",
            exitTime = "",
            workType = workType,
            modality = resolvedModality,
            latitude = latitude,
            longitude = longitude,
            holiday = effectiveHoliday,
            note = cleanNote.takeIf { it.isNotBlank() },
            customActivityId = customActivityId,
            notifyTelegram = true,
            manualTime = false,
          )
        } else {
          submitApprovalRequestsBatch(
            project = project,
            requestType = if (isManualClock) ApprovalRequestType.MANUAL_ENTRY else ApprovalRequestType.ENTRY,
            members = unrecordedExitMembers,
            workType = workType,
            modality = resolvedModality,
            dateKey = dateKey,
            displayDate = displayDate,
            monthKey = monthKey,
            entryTime = "",
            lunchTime = lunchTime.orEmpty(),
            exitTime = time,
            holiday = effectiveHoliday,
            latitude = latitude,
            longitude = longitude,
            note = cleanNote.ifBlank { "Salida marcada sin ingreso local visible" },
            originalSummary = "Salida sin ingreso local: $time",
            successMessage = "Salida ($time) guardada para aprobación (sin ingreso local visible)",
            customActivityId = customActivityId,
            manualTime = isManualClock,
          )
        }
      }
      return
    }

    val directWithExisting = effectiveMembers.filter { m ->
      findExistingRecordForMember(project.id, dateKey, m) != null
    }
    val directFromPending = (effectiveMembers - directWithExisting.toSet()).filter { m ->
      pendingEntryByEmail[m.normalizedEmail] != null
    }
    val directWithoutLocalEntry = effectiveMembers - directWithExisting.toSet() - directFromPending.toSet()

    if (directWithExisting.isNotEmpty()) {
      saveAttendanceBatchEntryExit(
        project = project,
        members = directWithExisting,
        dateKey = dateKey,
        displayDate = displayDate,
        monthKey = monthKey,
        entryTime = null,
        exitTime = time,
        lunchTime = lunchTime,
        workType = workType,
        modality = resolvedModality,
        latitude = latitude,
        longitude = longitude,
        holiday = effectiveHoliday,
        note = cleanNote.takeIf { it.isNotBlank() },
        customActivityId = customActivityId,
        notifyTelegram = true,
        manualTime = isManualClock,
      )
    }
    directFromPending.forEach { member ->
      val pendingReq = pendingEntryByEmail[member.normalizedEmail]
      if (!repository.isDeviceOnlineNow() && pendingReq != null) {
        viewModelScope.launch {
          _isMutating.value = true
          val res = repository.attachExitToPendingApprovalRequest(
            project = project,
            request = pendingReq,
            exitTime = time,
            lunchTime = lunchTime.orEmpty(),
            modality = resolvedModality,
            holiday = effectiveHoliday,
            manualTime = isManualClock,
            latitude = latitude,
            longitude = longitude,
            note = cleanNote,
          )
          _isMutating.value = false
          res
            .onSuccess {
              _feedbackMessage.value = "Sin conexión: salida ($time) agregada a solicitud pendiente · Auto-sync"
            }
            .onFailure { err ->
              _feedbackMessage.value = err.localizedMessage ?: "Error al guardar salida offline"
            }
        }
      } else {
        val mergedPendingModality = if (
          workType == AttendanceWorkType.PROYECTO &&
          (pendingReq?.resolvedModality == AttendanceModality.STANDBY || resolvedModality == AttendanceModality.STANDBY)
        ) {
          AttendanceModality.STANDBY
        } else {
          resolvedModality
        }
        saveAttendanceBatchEntryExit(
          project = project,
          members = listOf(member),
          dateKey = dateKey,
          displayDate = displayDate,
          monthKey = monthKey,
          entryTime = pendingReq?.entryTime?.takeIf { it.isNotBlank() },
          exitTime = time,
          lunchTime = lunchTime ?: pendingReq?.lunchTime?.takeIf { it.isNotBlank() },
          workType = workType,
          modality = mergedPendingModality,
          latitude = latitude,
          longitude = longitude,
          holiday = effectiveHoliday,
          note = cleanNote.takeIf { it.isNotBlank() },
          customActivityId = customActivityId,
          notifyTelegram = true,
          manualTime = isManualClock,
        )
      }
    }
    if (directWithoutLocalEntry.isNotEmpty()) {
      saveAttendanceBatchEntryExit(
        project = project,
        members = directWithoutLocalEntry,
        dateKey = dateKey,
        displayDate = displayDate,
        monthKey = monthKey,
        entryTime = if (workType == AttendanceWorkType.CASA) "" else null,
        exitTime = time,
        lunchTime = lunchTime,
        workType = workType,
        modality = resolvedModality,
        latitude = latitude,
        longitude = longitude,
        holiday = effectiveHoliday,
        note = cleanNote.takeIf { it.isNotBlank() },
        customActivityId = customActivityId,
        notifyTelegram = true,
        manualTime = isManualClock,
      )
    }
  }

  fun markTodayLunch(
    project: Project,
    members: List<CrewMember>,
    lunchTimeHhMm: String,
    workType: AttendanceWorkType = AttendanceWorkType.PROYECTO,
    modality: AttendanceModality = AttendanceModality.NORMAL,
    customActivityId: String = "",
  ) {
    if (!isValidAttendanceActor()) {
      _feedbackMessage.value = "Tu ficha de personal debe tener correo y código asignado para registrar almuerzo"
      return
    }
    val rawMembers = if (!allowsCrewSelection(workType) || effectiveCapabilities.value.isSoloRestrictedAttendance) {
      listOf(defaultSelfCrewMember())
    } else {
      members
    }
    val effectiveMembers = filterEligibleCrewMembers(rawMembers)
    if (effectiveMembers.isEmpty()) {
      _feedbackMessage.value = if (rawMembers.isEmpty()) {
        "Selecciona al menos un integrante"
      } else {
        "Los integrantes deben tener ficha con correo y código válido"
      }
      return
    }
    if (workType == AttendanceWorkType.CASA) return
    val now = Date()
    val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
    val displayDate = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(now)
    val monthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(now)
    val resolvedModality = clampModalityForWorkType(workType, modality)
    val isAdmin = effectiveIsApproverAdmin(project)

    if (!isAdmin) {
      val needsAdminApproval = effectiveMembers.filter { m ->
        val ex = findExistingRecordForMember(project.id, dateKey, m)
        ex != null && (ex.lunchTime.isNotBlank() || ex.exitTime.isNotBlank())
      }
      if (needsAdminApproval.isNotEmpty()) {
        needsAdminApproval.forEach { member ->
          val ex = findExistingRecordForMember(project.id, dateKey, member)!!
          submitApprovalRequestsBatch(
            project = project,
            requestType = ApprovalRequestType.EDIT_ATTENDANCE,
            members = listOf(member),
            workType = ex.resolvedWorkType,
            modality = ex.resolvedModality,
            dateKey = dateKey,
            displayDate = displayDate,
            monthKey = monthKey,
            entryTime = ex.entryTime,
            lunchTime = lunchTimeHhMm.trim(),
            exitTime = ex.exitTime,
            holiday = ex.holiday,
            targetRecordId = ex.id,
            originalSummary = "Almuerzo previo: ${ex.lunchTime.ifBlank { "Sin registro" }}",
            successMessage = "Edición de almuerzo enviada a Administrativo para aprobación",
            customActivityId = ex.customActivityId,
          )
        }
      }
      val remaining = effectiveMembers - needsAdminApproval.toSet()
      val openRecordMembers = remaining.filter { m ->
        val ex = findExistingRecordForMember(project.id, dateKey, m)
        ex != null && ex.lunchTime.isBlank() && ex.exitTime.isBlank()
      }
      if (openRecordMembers.isNotEmpty()) {
        saveAttendanceBatchEntryExit(
          project = project,
          members = openRecordMembers,
          dateKey = dateKey,
          displayDate = displayDate,
          monthKey = monthKey,
          entryTime = null,
          exitTime = null,
          lunchTime = lunchTimeHhMm.trim(),
          workType = workType,
          modality = resolvedModality,
          customActivityId = customActivityId,
        )
      }
      val withoutRecordMembers = remaining - openRecordMembers.toSet()
      val withPending = withoutRecordMembers.mapNotNull { m ->
        val req = findPendingEntryApprovalForMember(project.id, dateKey, m, workType, customActivityId)
        if (req != null && lunchTimeHhMm.trim().isNotBlank()) m to req else null
      }
      if (withPending.isNotEmpty()) {
        viewModelScope.launch {
          _isMutating.value = true
          withPending.forEach { (_, req) ->
            repository.attachExitToPendingApprovalRequest(
              project = project,
              request = req,
              exitTime = "",
              lunchTime = lunchTimeHhMm.trim(),
              modality = resolvedModality,
            )
          }
          _isMutating.value = false
          _feedbackMessage.value = "Almuerzo agregado a solicitud pendiente (${formatLunchWindow(lunchTimeHhMm.trim())})"
        }
      }
      val trulyUnrecorded = withoutRecordMembers - withPending.map { it.first }.toSet()
      if (trulyUnrecorded.isNotEmpty() && lunchTimeHhMm.trim().isNotBlank()) {
        submitApprovalRequestsBatch(
          project = project,
          requestType = ApprovalRequestType.ENTRY,
          members = trulyUnrecorded,
          workType = workType,
          modality = resolvedModality,
          dateKey = dateKey,
          displayDate = displayDate,
          monthKey = monthKey,
          entryTime = "",
          lunchTime = lunchTimeHhMm.trim(),
          exitTime = "",
          holiday = false,
          note = "Almuerzo marcado sin ingreso local visible",
          originalSummary = "Almuerzo: ${formatLunchWindow(lunchTimeHhMm.trim())}",
          successMessage = "Almuerzo (${formatLunchWindow(lunchTimeHhMm.trim())}) guardado para aprobación",
          customActivityId = customActivityId,
        )
      }
      return
    }

    saveAttendanceBatchEntryExit(
      project = project,
      members = effectiveMembers,
      dateKey = dateKey,
      displayDate = displayDate,
      monthKey = monthKey,
      entryTime = null,
      exitTime = null,
      lunchTime = lunchTimeHhMm.trim(),
      workType = workType,
      modality = resolvedModality,
      customActivityId = customActivityId,
    )
  }

  private fun launchAttendanceTelegramDispatch(
    isEntry: Boolean,
    project: Project,
    displayDate: String,
    timeHhMm: String,
    members: List<CrewMember>,
    isHoliday: Boolean = false,
    exitTimeHhMm: String? = null,
    workType: AttendanceWorkType = AttendanceWorkType.PROYECTO,
    latitude: Double? = null,
    longitude: Double? = null,
    lunchTimeHhMm: String = "",
    modality: AttendanceModality = AttendanceModality.NORMAL,
    customActivityId: String = "",
    note: String = "",
    approvedByName: String = "",
    isManualTime: Boolean = false,
    projectIdForMessageId: String = project.id,
    recordIdsForMessageId: List<String> = emptyList(),
  ) {
    if (!TelegramBotClient.isConfigured()) return
    val catalog = workspaceCodeCatalog.value
    val resolvedCode = when (workType) {
      AttendanceWorkType.PROYECTO -> project.code
      AttendanceWorkType.CUSTOM -> catalog.codeFor(AttendanceWorkType.CUSTOM, customActivityId)
      else -> catalog.codeFor(workType)
    }
    val resolvedPlace = when (workType) {
      AttendanceWorkType.PROYECTO -> project.name
      AttendanceWorkType.CUSTOM -> catalog.labelFor(AttendanceWorkType.CUSTOM, customActivityId)
      else -> catalog.labelFor(workType)
    }
    val hasCombinedExit = workType != AttendanceWorkType.CASA && !exitTimeHhMm.isNullOrBlank()
    val html = buildAttendanceTelegramHtmlMessage(
      isEntry = isEntry,
      projectName = resolvedPlace,
      displayDate = displayDate,
      timeHhMm = timeHhMm,
      members = members,
      isHoliday = if (workType == AttendanceWorkType.CASA) false else isHoliday,
      exitTimeHhMm = if (workType == AttendanceWorkType.CASA) null else exitTimeHhMm,
      workType = workType,
      latitude = latitude,
      longitude = longitude,
      projectCode = resolvedCode,
      lunchTimeHhMm = if (workType == AttendanceWorkType.CASA) "" else lunchTimeHhMm,
      modality = if (workType == AttendanceWorkType.PROYECTO) modality else AttendanceModality.NORMAL,
      customActivityLabel = if (workType == AttendanceWorkType.CUSTOM) resolvedPlace else "",
      codeCatalog = catalog,
      note = note,
      approvedByName = approvedByName,
      isManualTime = isManualTime,
    )
    viewModelScope.launch {
      if (!repository.isDeviceOnlineNow()) {
        preferencesStore.enqueuePendingTelegramMessage(
          htmlText = html,
          projectId = projectIdForMessageId,
          recordIds = recordIdsForMessageId,
          isEntry = isEntry,
        )
        return@launch
      }
      val sendRes = TelegramBotClient.sendHtmlMessage(html)
      if (sendRes.isSuccess) {
        val messageId = sendRes.getOrDefault(0L)
        if (messageId > 0L && projectIdForMessageId.isNotBlank() && recordIdsForMessageId.isNotEmpty()) {
          repository.updateAttendanceTelegramMessageIds(
            projectId = projectIdForMessageId,
            recordIds = recordIdsForMessageId,
            isEntry = isEntry,
            messageId = messageId,
            setBothEntryAndExit = hasCombinedExit,
          )
        }
        flushPendingTelegramQueue()
      } else {
        val err = sendRes.exceptionOrNull()
        Log.w(TAG, "Telegram attendance dispatch failed: ${err?.message}")
        if (TelegramBotClient.isRetryableNetworkFailure(err)) {
          preferencesStore.enqueuePendingTelegramMessage(
            htmlText = html,
            projectId = projectIdForMessageId,
            recordIds = recordIdsForMessageId,
            isEntry = isEntry,
          )
        }
      }
    }
  }

  private fun buildTelegramHtmlForRecordGroup(
    project: Project,
    group: List<AttendanceRecord>,
    isEntry: Boolean,
    isCombined: Boolean,
    approvedByName: String = "",
  ): String? {
    if (group.isEmpty()) return null
    val rep = group.firstOrNull {
      if (isEntry) it.entryTime.isNotBlank() || it.resolvedWorkType == AttendanceWorkType.CASA
      else it.exitTime.isNotBlank()
    } ?: group.first()
    val wt = rep.resolvedWorkType
    val catalog = workspaceCodeCatalog.value
    val resolvedCode = when (wt) {
      AttendanceWorkType.PROYECTO -> project.code.ifBlank { rep.projectCode }
      AttendanceWorkType.CUSTOM -> catalog.codeFor(AttendanceWorkType.CUSTOM, rep.customActivityId).ifBlank { rep.projectCode }
      else -> catalog.codeFor(wt).ifBlank { rep.projectCode }
    }
    val resolvedPlace = when (wt) {
      AttendanceWorkType.PROYECTO -> project.name.ifBlank { rep.projectName }
      AttendanceWorkType.CUSTOM -> catalog.labelFor(AttendanceWorkType.CUSTOM, rep.customActivityId).ifBlank { rep.projectName }
      else -> catalog.labelFor(wt).ifBlank { rep.projectName }
    }
    val members = group.map { rec ->
      CrewMember(
        email = rec.normalizedEmail.ifBlank { rec.userId },
        displayName = rec.userName.ifBlank { rec.normalizedEmail.substringBefore("@") },
      )
    }.distinctBy { it.normalizedEmail.ifBlank { it.displayName } }

    return buildAttendanceTelegramHtmlMessage(
      isEntry = isEntry,
      projectName = resolvedPlace,
      displayDate = rep.displayDate,
      timeHhMm = when {
        wt == AttendanceWorkType.CASA -> ""
        isEntry -> rep.entryTime
        else -> rep.exitTime
      },
      members = members,
      isHoliday = false,
      exitTimeHhMm = if (isCombined && wt != AttendanceWorkType.CASA) rep.exitTime.takeIf { it.isNotBlank() } else null,
      workType = wt,
      latitude = if (isEntry) rep.entryLat else (rep.exitLat ?: rep.entryLat),
      longitude = if (isEntry) rep.entryLon else (rep.exitLon ?: rep.entryLon),
      projectCode = resolvedCode,
      lunchTimeHhMm = if (wt == AttendanceWorkType.CASA || (isEntry && !isCombined)) "" else rep.lunchTime,
      modality = if (wt == AttendanceWorkType.PROYECTO) rep.resolvedModality else AttendanceModality.NORMAL,
      customActivityLabel = if (wt == AttendanceWorkType.CUSTOM) resolvedPlace else "",
      codeCatalog = catalog,
      note = group.mapNotNull { it.note.trim().takeIf { n -> n.isNotBlank() } }.firstOrNull().orEmpty(),
      approvedByName = approvedByName,
      isManualTime = group.any { it.manualTime },
    )
  }

  private fun editTelegramMessageOrEnqueue(messageId: Long, htmlText: String) {
    if (messageId <= 0L || htmlText.isBlank() || !TelegramBotClient.isConfigured()) return
    viewModelScope.launch {
      if (!repository.isDeviceOnlineNow()) {
        preferencesStore.enqueuePendingTelegramEdit(messageId, htmlText)
        return@launch
      }
      val res = TelegramBotClient.editHtmlMessage(messageId, htmlText)
      if (res.isFailure) {
        val err = res.exceptionOrNull()
        Log.w(TAG, "Telegram edit message failed: ${err?.message}")
        if (TelegramBotClient.isRetryableNetworkFailure(err)) {
          preferencesStore.enqueuePendingTelegramEdit(messageId, htmlText)
        }
      }
    }
  }

  private fun deleteTelegramMessageOrEnqueue(messageId: Long) {
    if (messageId <= 0L || !TelegramBotClient.isConfigured()) return
    viewModelScope.launch {
      if (!repository.isDeviceOnlineNow()) {
        preferencesStore.enqueuePendingTelegramDelete(messageId)
        return@launch
      }
      val res = TelegramBotClient.deleteMessage(messageId)
      if (res.isFailure) {
        val err = res.exceptionOrNull()
        Log.w(TAG, "Telegram delete message failed: ${err?.message}")
        if (TelegramBotClient.isRetryableNetworkFailure(err)) {
          preferencesStore.enqueuePendingTelegramDelete(messageId)
        }
      }
    }
  }

  private fun syncTelegramMessagesForUpdatedRecords(
    project: Project,
    updatedRecords: List<AttendanceRecord>,
    approvedByName: String = "",
  ) {
    if (!TelegramBotClient.isConfigured() || updatedRecords.isEmpty()) return
    val mergedInProject = LinkedHashMap<String, AttendanceRecord>().apply {
      allAttendanceState.value
        .filter { it.projectId == project.id }
        .forEach { put(it.id, it) }
      updatedRecords.forEach { put(it.id, it) }
    }.values.toList()

    val handledCombinedIds = mutableSetOf<Long>()
    val entryMsgIds = updatedRecords.map { it.telegramEntryMessageId }.filter { it > 0L }.distinct()
    entryMsgIds.forEach { entryMsgId ->
      val group = mergedInProject.filter { it.telegramEntryMessageId == entryMsgId }
      val isCombined = group.any { it.telegramExitMessageId == entryMsgId && it.exitTime.isNotBlank() }
      if (isCombined) handledCombinedIds.add(entryMsgId)
      val html = buildTelegramHtmlForRecordGroup(
        project = project,
        group = group,
        isEntry = true,
        isCombined = isCombined,
        approvedByName = approvedByName,
      )
      if (!html.isNullOrBlank()) {
        editTelegramMessageOrEnqueue(entryMsgId, html)
      }
    }

    val exitMsgIds = updatedRecords.map { it.telegramExitMessageId }.filter { it > 0L && it !in handledCombinedIds }.distinct()
    exitMsgIds.forEach { exitMsgId ->
      val group = mergedInProject.filter { it.telegramExitMessageId == exitMsgId }
      val html = buildTelegramHtmlForRecordGroup(
        project = project,
        group = group,
        isEntry = false,
        isCombined = false,
        approvedByName = approvedByName,
      )
      if (!html.isNullOrBlank()) {
        editTelegramMessageOrEnqueue(exitMsgId, html)
      }
    }
  }

  private fun syncTelegramOnAttendanceDeleted(
    project: Project?,
    deletedRecord: AttendanceRecord,
  ) {
    if (!TelegramBotClient.isConfigured()) return
    val remainingInProject = allAttendanceState.value.filter {
      it.projectId == deletedRecord.projectId && it.id != deletedRecord.id
    }
    val entryMsgId = deletedRecord.telegramEntryMessageId
    if (entryMsgId > 0L) {
      val remainingGroup = remainingInProject.filter { it.telegramEntryMessageId == entryMsgId }
      if (remainingGroup.isEmpty() || project == null) {
        deleteTelegramMessageOrEnqueue(entryMsgId)
      } else {
        val isCombined = remainingGroup.any { it.telegramExitMessageId == entryMsgId && it.exitTime.isNotBlank() }
        val html = buildTelegramHtmlForRecordGroup(
          project = project,
          group = remainingGroup,
          isEntry = true,
          isCombined = isCombined,
        )
        if (!html.isNullOrBlank()) {
          editTelegramMessageOrEnqueue(entryMsgId, html)
        }
      }
    }
    val exitMsgId = deletedRecord.telegramExitMessageId
    if (exitMsgId > 0L && exitMsgId != entryMsgId) {
      val remainingGroup = remainingInProject.filter { it.telegramExitMessageId == exitMsgId }
      if (remainingGroup.isEmpty() || project == null) {
        deleteTelegramMessageOrEnqueue(exitMsgId)
      } else {
        val html = buildTelegramHtmlForRecordGroup(
          project = project,
          group = remainingGroup,
          isEntry = false,
          isCombined = false,
        )
        if (!html.isNullOrBlank()) {
          editTelegramMessageOrEnqueue(exitMsgId, html)
        }
      }
    }
  }

  private fun saveAttendanceBatchEntryExit(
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
    existingOverride: List<AttendanceRecord>? = null,
    customActivityId: String = "",
    notifyTelegram: Boolean = false,
    manualTime: Boolean = false,
  ) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.upsertAttendanceBatch(
        project = project,
        members = members,
        dateKey = dateKey,
        displayDate = displayDate,
        monthKey = monthKey,
        entryTime = entryTime,
        exitTime = exitTime,
        lunchTime = lunchTime,
        workType = workType,
        modality = modality,
        latitude = latitude,
        longitude = longitude,
        holiday = holiday,
        note = note,
        existingRecordsForDate = existingOverride ?: allAttendanceState.value,
        knownWorkerProfiles = workerProfilesState.value,
        customActivityId = customActivityId,
        codeCatalog = workspaceCodeCatalog.value,
        manualTime = manualTime,
      )
      _isMutating.value = false
      result
        .onSuccess { savedRecords ->
          val count = savedRecords.size
          if (count == 0) {
            _feedbackMessage.value =
              "Sin conexión ni ingreso local: guardado como solicitud pendiente ($displayDate) · Auto-sync"
            return@onSuccess
          }
          val who = if (count > 1) "$count integrantes" else members.firstOrNull()?.bestLabel().orEmpty()
          val msg = when {
            workType == AttendanceWorkType.CASA -> "Registrado en casa para $who ($displayDate)"
            entryTime != null && exitTime != null -> "Asistencia guardada para $who ($displayDate)"
            entryTime != null -> "Ingreso marcado para $who: $entryTime ($displayDate)"
            exitTime != null -> "Salida marcada para $who: $exitTime ($displayDate)"
            lunchTime != null -> {
              if (lunchTime.isBlank()) "Hora de almuerzo quitada para $who ($displayDate)"
              else "Almuerzo (1h) marcado para $who: ${formatLunchWindow(lunchTime)} ($displayDate)"
            }
            else -> "Asistencia actualizada"
          }
          val offlineSuffix = if (!repository.isDeviceOnlineNow()) {
            " · Sin conexión: guardado en Pendiente de carga (se subirá al recuperar señal)"
          } else {
            ""
          }
          _feedbackMessage.value = "$msg$offlineSuffix"
          if (notifyTelegram && (entryTime != null || exitTime != null || workType == AttendanceWorkType.CASA)) {
            val resolvedIsEntry = entryTime != null || workType == AttendanceWorkType.CASA
            val hasCombinedExit = entryTime != null && !exitTime.isNullOrBlank()
            val primaryTime = if (resolvedIsEntry) entryTime.orEmpty() else exitTime.orEmpty()
            val memberByEmail = members.associateBy { it.normalizedEmail }
            val recordGroups = if (!isStandaloneAttendanceProjectId(project.id) && workType == AttendanceWorkType.PROYECTO && savedRecords.isNotEmpty()) {
              savedRecords.groupBy { rec ->
                Triple(rec.resolvedWorkType, rec.customActivityId, rec.resolvedModality)
              }
            } else {
              mapOf(Triple(workType, customActivityId, modality ?: AttendanceModality.NORMAL) to savedRecords)
            }
            recordGroups.forEach { (groupKey, groupRecords) ->
              val (groupWt, groupCustomId, groupModality) = groupKey
              val groupMembers = if (groupRecords.isNotEmpty() && recordGroups.size > 1) {
                groupRecords.map { rec ->
                  memberByEmail[rec.normalizedEmail] ?: CrewMember(
                    email = rec.normalizedEmail,
                    displayName = rec.userName,
                    userCode = rec.userCode,
                  )
                }
              } else {
                members
              }
              val anyManual = manualTime || groupRecords.any { it.manualTime }
              launchAttendanceTelegramDispatch(
                isEntry = resolvedIsEntry,
                project = project,
                displayDate = displayDate,
                timeHhMm = primaryTime,
                members = groupMembers,
                isHoliday = false,
                exitTimeHhMm = if (hasCombinedExit) exitTime else null,
                workType = groupWt,
                latitude = latitude,
                longitude = longitude,
                lunchTimeHhMm = lunchTime.orEmpty(),
                modality = groupModality,
                customActivityId = groupCustomId,
                note = note.orEmpty(),
                isManualTime = anyManual,
                projectIdForMessageId = project.id,
                recordIdsForMessageId = groupRecords.map { it.id },
              )
            }
          } else if (!notifyTelegram && existingOverride != null) {
            syncTelegramMessagesForUpdatedRecords(
              project = project,
              updatedRecords = savedRecords,
            )
          }
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al registrar asistencia"
        }
    }
  }

  fun savePastAttendance(
    project: Project,
    utcDateMillis: Long,
    members: List<CrewMember>,
    entryTime: String,
    exitTime: String,
    lunchTime: String = "",
    holiday: Boolean,
    note: String,
    workType: AttendanceWorkType = AttendanceWorkType.PROYECTO,
    modality: AttendanceModality = AttendanceModality.NORMAL,
    latitude: Double? = null,
    longitude: Double? = null,
    customActivityId: String = "",
    previousRecordToReplace: AttendanceRecord? = null,
  ) {
    if (!isValidAttendanceActor()) {
      _feedbackMessage.value = "Tu ficha de personal debe tener correo y código asignado para registrar fechas"
      return
    }
    val rawMembers = if (
      (!allowsCrewSelection(workType) && !effectiveCapabilities.value.isPlatinumEffective) ||
      (effectiveCapabilities.value.isSoloRestrictedAttendance && !effectiveCapabilities.value.isPlatinumEffective)
    ) {
      listOf(defaultSelfCrewMember())
    } else {
      members
    }
    val effectiveMembers = filterEligibleCrewMembers(rawMembers)
    if (effectiveMembers.isEmpty()) {
      _feedbackMessage.value = if (rawMembers.isEmpty()) {
        "Selecciona al menos un integrante"
      } else {
        "Los integrantes deben tener ficha con correo y código válido"
      }
      return
    }
    val utc = TimeZone.getTimeZone("UTC")
    val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utc }.format(Date(utcDateMillis))
    val displayDate = SimpleDateFormat("dd/MM/yyyy", Locale.US).apply { timeZone = utc }.format(Date(utcDateMillis))
    val monthKey = SimpleDateFormat("yyyy-MM", Locale.US).apply { timeZone = utc }.format(Date(utcDateMillis))

    val cleanEntry = if (workType == AttendanceWorkType.CASA) "" else entryTime.trim()
    val cleanExit = if (workType == AttendanceWorkType.CASA) "" else exitTime.trim()
    val cleanLunch = if (workType == AttendanceWorkType.CASA) "" else lunchTime.trim()
    val resolvedModality = if (isStandaloneAttendanceProjectId(project.id)) {
      AttendanceModality.NORMAL
    } else {
      clampModalityForWorkType(workType, modality)
    }
    val resolvedHoliday = false

    val isAdmin = effectiveIsApproverAdmin(project) || effectiveCapabilities.value.isPlatinumEffective
    val movedProject = previousRecordToReplace != null &&
      previousRecordToReplace.id.isNotBlank() &&
      !previousRecordToReplace.id.startsWith("auto_") &&
      previousRecordToReplace.projectId.isNotBlank() &&
      previousRecordToReplace.projectId != project.id

    if (!isAdmin) {
      val alreadyMarkedMembers = if (movedProject) {
        emptyList()
      } else {
        effectiveMembers.filter { m ->
          isRecordAlreadyMarked(findExistingRecordForMember(project.id, dateKey, m))
        }
      }
      val unmarkedMembers = effectiveMembers.filterNot { m -> alreadyMarkedMembers.contains(m) }

      if (alreadyMarkedMembers.isNotEmpty()) {
        alreadyMarkedMembers.forEach { member ->
          val ex = findExistingRecordForMember(project.id, dateKey, member)!!
          submitApprovalRequestsBatch(
            project = project,
            requestType = ApprovalRequestType.EDIT_ATTENDANCE,
            members = listOf(member),
            workType = workType,
            modality = resolvedModality,
            dateKey = dateKey,
            displayDate = displayDate,
            monthKey = monthKey,
            entryTime = cleanEntry,
            lunchTime = cleanLunch,
            exitTime = cleanExit,
            holiday = resolvedHoliday,
            latitude = latitude,
            longitude = longitude,
            note = note.trim(),
            targetRecordId = ex.id,
            originalSummary = "Previo: ${ex.entryTime.ifBlank { "--:--" }} - ${ex.exitTime.ifBlank { "--:--" }}",
            successMessage = "Fecha ya marcada ($displayDate): solicitud de edición enviada a Administrativo Gold o Platinum",
            customActivityId = customActivityId,
          )
        }
        if (unmarkedMembers.isEmpty()) {
          _selectedAttendanceMonth.value = monthKey
          return
        }
      }

      val moveSummary = if (movedProject && previousRecordToReplace != null) {
        "Cambio desde ${previousRecordToReplace.resolvedPlaceName()} · ${previousRecordToReplace.entryTime.ifBlank { "--:--" }} - ${previousRecordToReplace.exitTime.ifBlank { "--:--" }}"
      } else {
        ""
      }
      submitApprovalRequestsBatch(
        project = project,
        requestType = ApprovalRequestType.PAST_DATE,
        members = unmarkedMembers,
        workType = workType,
        modality = resolvedModality,
        dateKey = dateKey,
        displayDate = displayDate,
        monthKey = monthKey,
        entryTime = cleanEntry,
        lunchTime = cleanLunch,
        exitTime = cleanExit,
        holiday = resolvedHoliday,
        latitude = latitude,
        longitude = longitude,
        note = note.trim(),
        originalSummary = moveSummary,
        successMessage = if (movedProject) {
          "Solicitud de modificación ($displayDate) enviada para aprobación de Administrativo Gold o Platinum"
        } else {
          "Solicitud de fecha anterior ($displayDate) enviada para aprobación de Administrativo Gold o Platinum"
        },
        customActivityId = customActivityId,
      )
      _selectedAttendanceMonth.value = monthKey
      return
    }

    saveAttendanceBatchEntryExit(
      project = project,
      members = effectiveMembers,
      dateKey = dateKey,
      displayDate = displayDate,
      monthKey = monthKey,
      entryTime = cleanEntry,
      exitTime = cleanExit,
      lunchTime = cleanLunch,
      workType = workType,
      modality = resolvedModality,
      latitude = latitude,
      longitude = longitude,
      holiday = resolvedHoliday,
      note = note.trim(),
      customActivityId = customActivityId,
      notifyTelegram = true,
      existingOverride = if (!movedProject && previousRecordToReplace != null && previousRecordToReplace.dateKey == dateKey) {
        listOf(previousRecordToReplace)
      } else {
        null
      },
    )
    if (movedProject && previousRecordToReplace != null) {
      viewModelScope.launch {
        repository.deleteAttendance(previousRecordToReplace.projectId, previousRecordToReplace.id)
      }
    }
    _selectedAttendanceMonth.value = monthKey
  }

  fun updateAttendanceTime(
    record: AttendanceRecord,
    project: Project,
    isEntry: Boolean,
    newTime: String,
  ) {
    val member = CrewMember(
      email = record.normalizedEmail.ifBlank { record.userId },
      displayName = record.userName.ifBlank { record.normalizedEmail.substringBefore("@") },
    )
    if (!effectiveIsApproverAdmin(project)) {
      val prevValue = if (isEntry) record.entryTime.ifBlank { "--:--" } else record.exitTime.ifBlank { "--:--" }
      val fieldLabel = if (isEntry) "Entrada" else "Salida"
      submitApprovalRequestsBatch(
        project = project,
        requestType = ApprovalRequestType.EDIT_ATTENDANCE,
        members = listOf(member),
        workType = record.resolvedWorkType,
        modality = record.resolvedModality,
        dateKey = record.dateKey,
        displayDate = record.displayDate,
        monthKey = record.monthKey,
        entryTime = if (isEntry) newTime.trim() else record.entryTime,
        lunchTime = record.lunchTime,
        exitTime = if (!isEntry) newTime.trim() else record.exitTime,
        holiday = record.holiday,
        note = record.note,
        targetRecordId = record.id,
        originalSummary = "$fieldLabel ${record.displayDate}: $prevValue -> ${newTime.ifBlank { "Vacío" }}",
        successMessage = "Solicitud de edición de hora enviada a Administrativo",
      )
      return
    }
    saveAttendanceBatchEntryExit(
      project = project,
      members = listOf(member),
      dateKey = record.dateKey,
      displayDate = record.displayDate,
      monthKey = record.monthKey,
      entryTime = if (isEntry) newTime else null,
      exitTime = if (!isEntry) newTime else null,
      lunchTime = null,
      workType = record.resolvedWorkType,
      modality = null,
      existingOverride = listOf(record),
    )
  }

  fun updateAttendanceLunch(
    record: AttendanceRecord,
    project: Project,
    newLunchTime: String,
  ) {
    val member = CrewMember(
      email = record.normalizedEmail.ifBlank { record.userId },
      displayName = record.userName.ifBlank { record.normalizedEmail.substringBefore("@") },
    )
    if (!effectiveIsApproverAdmin(project)) {
      submitApprovalRequestsBatch(
        project = project,
        requestType = ApprovalRequestType.EDIT_ATTENDANCE,
        members = listOf(member),
        workType = record.resolvedWorkType,
        modality = record.resolvedModality,
        dateKey = record.dateKey,
        displayDate = record.displayDate,
        monthKey = record.monthKey,
        entryTime = record.entryTime,
        lunchTime = newLunchTime.trim(),
        exitTime = record.exitTime,
        holiday = record.holiday,
        note = record.note,
        targetRecordId = record.id,
        originalSummary = "Almuerzo ${record.displayDate}: ${record.lunchTime.ifBlank { "Sin almuerzo" }} -> ${newLunchTime.ifBlank { "Sin almuerzo" }}",
        successMessage = "Solicitud de edición de almuerzo enviada a Administrativo",
      )
      return
    }
    saveAttendanceBatchEntryExit(
      project = project,
      members = listOf(member),
      dateKey = record.dateKey,
      displayDate = record.displayDate,
      monthKey = record.monthKey,
      entryTime = null,
      exitTime = null,
      lunchTime = newLunchTime.trim(),
      workType = record.resolvedWorkType,
      modality = null,
      existingOverride = listOf(record),
    )
  }

  fun updateAttendanceModality(
    record: AttendanceRecord,
    project: Project,
    newModality: AttendanceModality,
  ) {
    if (record.resolvedWorkType != AttendanceWorkType.PROYECTO && newModality == AttendanceModality.STANDBY) {
      _feedbackMessage.value = "Standby solo puede marcarse con la opción En proyecto"
      return
    }
    if (!effectiveIsApproverAdmin(project)) {
      val member = CrewMember(
        email = record.normalizedEmail.ifBlank { record.userId },
        displayName = record.userName.ifBlank { record.normalizedEmail.substringBefore("@") },
      )
      submitApprovalRequestsBatch(
        project = project,
        requestType = ApprovalRequestType.EDIT_ATTENDANCE,
        members = listOf(member),
        workType = record.resolvedWorkType,
        modality = newModality,
        dateKey = record.dateKey,
        displayDate = record.displayDate,
        monthKey = record.monthKey,
        entryTime = record.entryTime,
        lunchTime = record.lunchTime,
        exitTime = record.exitTime,
        holiday = record.holiday,
        note = record.note,
        targetRecordId = record.id,
        originalSummary = "Modalidad ${record.displayDate}: ${record.resolvedModality.label} -> ${newModality.label}",
        successMessage = "Solicitud de cambio de modalidad enviada a Administrativo",
      )
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.setAttendanceModalityForDate(
        projectId = record.projectId,
        recordsForDate = listOf(record),
        modality = newModality,
        project = project,
        knownWorkerProfiles = workerProfilesState.value,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Modalidad de ${record.displayDate}: ${newModality.label}"
          syncTelegramMessagesForUpdatedRecords(
            project = project,
            updatedRecords = listOf(record.copy(modality = newModality.name)),
          )
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al cambiar modalidad"
        }
    }
  }

  fun deleteAttendanceRecord(record: AttendanceRecord) {
    val project = resolveProjectForRecordOrRequest(record.projectId, record.adminEmails)
    val isLegacyUnlinked = !record.normalizedEmail.contains("@")
    if (project != null && !effectiveIsApproverAdmin(project) && !isLegacyUnlinked) {
      val member = CrewMember(
        email = record.normalizedEmail.ifBlank { record.userId },
        displayName = record.userName.ifBlank { record.normalizedEmail.substringBefore("@") },
      )
      submitApprovalRequestsBatch(
        project = project,
        requestType = ApprovalRequestType.DELETE_ATTENDANCE,
        members = listOf(member),
        workType = record.resolvedWorkType,
        modality = record.resolvedModality,
        dateKey = record.dateKey,
        displayDate = record.displayDate,
        monthKey = record.monthKey,
        entryTime = record.entryTime,
        lunchTime = record.lunchTime,
        exitTime = record.exitTime,
        holiday = record.holiday,
        note = record.note,
        targetRecordId = record.id,
        originalSummary = "${record.resolvedPlaceName()} · ${record.entryTime.ifBlank { "--:--" }} - ${record.exitTime.ifBlank { "--:--" }}",
        successMessage = "Solicitud de eliminación (${record.displayDate}) enviada a Administrativo",
      )
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.deleteAttendance(record.projectId, record.id)
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Registro de asistencia eliminado"
          syncTelegramOnAttendanceDeleted(project, record)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al eliminar asistencia"
        }
    }
  }

  fun toggleAttendanceSection(sectionKey: String) {
    viewModelScope.launch {
      preferencesStore.toggleAttendanceSectionCollapsed(sectionKey)
    }
  }

  fun linkAttendanceNameToEmail(
    legacyKeyOrName: String,
    targetEmail: String,
    targetDisplayName: String,
  ) {
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    if (activeProjects.isEmpty()) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.linkAttendanceNameToEmail(
        projects = activeProjects,
        legacyKeyOrName = legacyKeyOrName,
        targetEmail = targetEmail,
        targetDisplayName = targetDisplayName,
      )
      _isMutating.value = false
      result
        .onSuccess { count ->
          val cleanTarget = targetEmail.trim().lowercase(Locale.ROOT)
          val cleanLegacy = legacyKeyOrName.trim().lowercase(Locale.ROOT)
          val nameToShow = targetDisplayName.trim().ifBlank { cleanTarget.substringBefore("@") }
          _extraCrewMembersByProject.value = _extraCrewMembersByProject.value.mapValues { (_, list) ->
            list.map { m ->
              if (m.normalizedEmail == cleanLegacy) CrewMember(cleanTarget, nameToShow) else m
            }.distinctBy { it.normalizedEmail }
          }
          _manualCrewSelectionByProject.value = _manualCrewSelectionByProject.value.mapValues { (_, list) ->
            list.map { m ->
              if (m.normalizedEmail == cleanLegacy) CrewMember(cleanTarget, nameToShow) else m
            }.distinctBy { it.normalizedEmail }
          }
          _feedbackMessage.value = if (count > 0) {
            "Vinculados $count registros de \"$legacyKeyOrName\" a $cleanTarget"
          } else {
            "Equipos actualizados con $cleanTarget"
          }
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al vincular con correo"
        }
    }
  }

  fun publishAppRelease(
    versionCode: Int,
    versionName: String,
    apkDownloadUrl: String,
    releaseNotes: String,
    mandatory: Boolean,
    notifyTelegram: Boolean,
    markSelfInstalled: Boolean = false,
    onSuccess: () -> Unit = {},
  ) {
    if (!effectiveCapabilities.value.isPlatinumEffective) {
      _feedbackMessage.value = "Solo Administrativo Platinum puede publicar actualizaciones APK."
      return
    }
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    val cleanCode = versionCode
    val cleanName = versionName.trim().take(40)
    val cleanUrl = apkDownloadUrl.trim().take(500)
    val cleanNotes = releaseNotes.trim().take(400)
    val cleanSelfEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    val publisherLabel = workerProfilesState.value
      .firstOrNull { it.normalizedEmail == cleanSelfEmail }
      ?.displayName
      ?.trim()
      .orEmpty()
      .ifBlank { currentUserDisplayName.trim().ifBlank { currentUserEmail } }

    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.publishAppReleaseConfig(
        release = AppReleaseInfo(
          latestVersionCode = cleanCode,
          latestVersionName = cleanName,
          apkDownloadUrl = cleanUrl,
          releaseNotes = cleanNotes,
          mandatory = mandatory,
        ),
        adminProjects = activeProjects,
      )
      _isMutating.value = false
      result
        .onSuccess { savedRelease ->
          if (markSelfInstalled) {
            preferencesStore.setCompletedAppReleaseKey(savedRelease.releaseKey())
          }
          var telegramDispatched = false
          var telegramQueued = false
          if (notifyTelegram && TelegramBotClient.isConfigured()) {
            val html = buildAppReleaseTelegramHtmlMessage(
              versionCode = cleanCode,
              versionName = cleanName,
              apkDownloadUrl = cleanUrl,
              releaseNotes = cleanNotes,
              mandatory = mandatory,
              publishedByLabel = publisherLabel,
            )
            if (!repository.isDeviceOnlineNow()) {
              preferencesStore.enqueuePendingTelegramMessage(htmlText = html)
              telegramQueued = true
            } else {
              val tgRes = TelegramBotClient.sendHtmlMessage(html)
              if (tgRes.isSuccess) {
                telegramDispatched = true
                flushPendingTelegramQueue()
              } else if (TelegramBotClient.isRetryableNetworkFailure(tgRes.exceptionOrNull())) {
                preferencesStore.enqueuePendingTelegramMessage(htmlText = html)
                telegramQueued = true
              }
            }
          }
          _feedbackMessage.value = when {
            telegramDispatched -> "Actualización v$cleanName publicada y avisada en Telegram"
            telegramQueued -> "Actualización v$cleanName publicada (aviso de Telegram en cola offline)"
            notifyTelegram && !TelegramBotClient.isConfigured() ->
              "Actualización v$cleanName publicada (configura Secrets de Telegram para aviso automático)"
            else -> "Actualización v$cleanName publicada"
          }
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "Error al publicar actualización APK"
        }
    }
  }

  fun setAppReleaseNotificationsEnabled(
    enabled: Boolean,
    onSuccess: () -> Unit = {},
  ) {
    if (!effectiveCapabilities.value.isPlatinumEffective) {
      _feedbackMessage.value = "Solo Administrativo Platinum puede gestionar notificaciones de actualización."
      return
    }
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.setAppReleaseNotificationsEnabled(
        enabled = enabled,
        adminProjects = activeProjects,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = if (enabled) {
            "Notificación de actualización APK reactivada"
          } else {
            "Notificación de actualización APK desactivada para todos"
          }
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo cambiar la notificación de actualización"
        }
    }
  }

  private fun currentActorLabelAndRole(): Pair<String, String> {
    val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    val actorName = workerProfilesState.value
      .firstOrNull { it.normalizedEmail == cleanEmail }
      ?.bestDisplayName()
      ?.takeIf { it.isNotBlank() }
      ?: currentUserDisplayName.trim().ifBlank { cleanEmail.substringBefore("@") }
    val caps = effectiveCapabilities.value
    val roleLabel = when {
      caps.isPlatinumEffective -> "Admin Platinum"
      caps.isBodegueroEffective -> "Bodeguero"
      caps.effectiveAdminTier == AdminTier.NORMAL -> "Admin Gold"
      caps.isAnySupervisorEffective -> "Supervisor"
      else -> "Técnico"
    }
    return actorName to roleLabel
  }

  fun saveInventoryItem(
    item: InventoryItem,
    onSaved: () -> Unit = {},
  ) {
    val (actorName, _) = currentActorLabelAndRole()
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.saveInventoryItem(item, actorName = actorName)
      _isMutating.value = false
      result
        .onSuccess {
          val offlineSuffix = if (!repository.isDeviceOnlineNow()) " · Guardado en cola offline" else ""
          _feedbackMessage.value = "Ítem \"${item.name.trim()}\" guardado$offlineSuffix"
          onSaved()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo guardar el ítem de inventario"
        }
    }
  }

  fun adjustInventoryQuantity(item: InventoryItem, delta: Double) {
    val nextQty = (kotlin.math.round((item.quantity + delta).coerceIn(0.0, 1_000_000.0) * 100.0) / 100.0)
    if (kotlin.math.abs(nextQty - item.quantity) < 1e-6 || item.id.isBlank()) return
    viewModelScope.launch {
      val result = repository.updateInventoryQuantity(item.id, nextQty)
      result.onFailure { error ->
        _feedbackMessage.value = error.localizedMessage ?: "No se pudo actualizar el stock"
      }
    }
  }

  fun deleteInventoryItem(item: InventoryItem) {
    if (item.id.isBlank()) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.deleteInventoryItem(item.id)
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Ítem \"${item.name}\" eliminado"
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo eliminar el ítem"
        }
    }
  }

  fun registerWarehouseIngreso(
    item: InventoryItem,
    addQuantity: Double,
    newCondition: InventoryCondition? = null,
    reason: InventoryIngresoReason = InventoryIngresoReason.COMPRA,
    documentRef: String = "",
    counterparty: String = "",
    notes: String = "",
    onSuccess: () -> Unit = {},
  ) {
    val (actorName, _) = currentActorLabelAndRole()
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.registerWarehouseIngreso(
        item = item,
        addQuantity = addQuantity,
        newCondition = newCondition,
        reason = reason,
        documentRef = documentRef,
        counterparty = counterparty,
        notes = notes,
        actorName = actorName,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Ingreso registrado en Bodega (${reason.label})"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo registrar el ingreso"
        }
    }
  }

  fun registerWarehouseEgreso(
    item: InventoryItem,
    project: Project?,
    destinationType: InventoryDestinationType,
    destinationDetail: String,
    outQuantity: Double,
    reason: InventoryEgresoReason = if (destinationType == InventoryDestinationType.PROYECTO) InventoryEgresoReason.DESPACHO_PROYECTO else InventoryEgresoReason.OTRO,
    documentRef: String = "",
    counterparty: String = "",
    notes: String = "",
    onSuccess: () -> Unit = {},
  ) {
    val (actorName, _) = currentActorLabelAndRole()
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.registerWarehouseEgreso(
        item = item,
        project = project,
        destinationType = destinationType,
        destinationDetail = destinationDetail,
        outQuantity = outQuantity,
        reason = reason,
        documentRef = documentRef,
        counterparty = counterparty,
        notes = notes,
        actorName = actorName,
      )
      _isMutating.value = false
      result
        .onSuccess {
          val targetLabel = if (destinationType == InventoryDestinationType.PROYECTO && project != null) {
            " hacia ${project.name}"
          } else {
            " (${reason.label})"
          }
          _feedbackMessage.value = "Egreso registrado$targetLabel"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo registrar el egreso"
        }
    }
  }

  fun registerDirectProjectInventoryEntry(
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
    onSuccess: () -> Unit = {},
  ) {
    val caps = effectiveCapabilities.value
    if (!canDirectProjectEntryOnProject(project, caps, currentUserEmail, currentUserId)) {
      _feedbackMessage.value = "Solo Bodeguero, Admin Platinum y Admin Gold pueden registrar ingresos directos a proyecto"
      return
    }
    val (actorName, _) = currentActorLabelAndRole()
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.registerDirectProjectInventoryEntry(
        project = project,
        catalogItem = catalogItem,
        name = name,
        code = code,
        category = category,
        quantity = quantity,
        unit = unit,
        brand = brand,
        condition = condition,
        originType = originType,
        documentRef = documentRef,
        supplierName = supplierName,
        notes = notes,
        actorName = actorName,
      )
      _isMutating.value = false
      result
        .onSuccess {
          val offlineSuffix = if (!repository.isDeviceOnlineNow()) " · En cola offline" else ""
          _feedbackMessage.value = "Ingreso directo guardado en ${project.name} (${originType.shortBadge})$offlineSuffix"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo registrar el ingreso directo"
        }
    }
  }

  fun toggleProjectInventoryReconciled(
    projectId: String,
    inventoryItemId: String,
    reconciled: Boolean,
  ) {
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    val project = activeProjects.firstOrNull { it.id == projectId }
    if (!canDirectProjectEntryOnProject(project, effectiveCapabilities.value, currentUserEmail, currentUserId)) {
      _feedbackMessage.value = "Solo Bodeguero, Platinum o Gold puede conciliar stock en proyecto"
      return
    }
    viewModelScope.launch {
      val result = repository.toggleProjectInventoryReconciled(projectId, inventoryItemId, reconciled)
      result
        .onSuccess {
          _feedbackMessage.value = if (reconciled) "Marcado como conciliado" else "Marcado como pendiente de conciliar"
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo actualizar estado de conciliación"
        }
    }
  }

  fun registerWarehouseDevolucion(
    item: InventoryItem?,
    project: Project?,
    projectInvItem: ProjectInventoryItem?,
    returnQuantity: Double,
    returnToTarget: String,
    newCondition: InventoryCondition? = null,
    notes: String = "",
    onSuccess: () -> Unit = {},
  ) {
    val (actorName, _) = currentActorLabelAndRole()
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.registerWarehouseDevolucion(
        item = item,
        project = project,
        projectInvItem = projectInvItem,
        returnQuantity = returnQuantity,
        returnToTarget = returnToTarget,
        newCondition = newCondition,
        notes = notes,
        actorName = actorName,
      )
      _isMutating.value = false
      result
        .onSuccess {
          val dest = if (returnToTarget.equals("PROYECTO", ignoreCase = true)) {
            "y quedó en Proyecto"
          } else {
            "y volvió a Bodega"
          }
          _feedbackMessage.value = "Devolución registrada ($dest)"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo registrar la devolución"
        }
    }
  }

  fun importExcelInventory(
    parseResult: InventoryExcelParseResult,
    replaceExisting: Boolean,
    onReport: (InventoryExcelImportReport) -> Unit,
  ) {
    val (actorName, _) = currentActorLabelAndRole()
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.importExcelInventoryWithBackup(
        parseResult = parseResult,
        replaceExisting = replaceExisting,
        actorName = actorName,
      )
      _isMutating.value = false
      result
        .onSuccess { report ->
          if (report.fatalError != null) {
            _feedbackMessage.value = report.fatalError
          } else {
            _feedbackMessage.value = "Excel cargado: ${report.importedCount} ítems y ${report.brandsRegistered} marcas"
          }
          onReport(report)
        }
        .onFailure { error ->
          val msg = error.localizedMessage ?: "Error al importar el inventario desde Excel"
          _feedbackMessage.value = msg
          onReport(
            InventoryExcelImportReport(
              sourceFileName = parseResult.fileName,
              totalDetectedRows = parseResult.parsedRows.size,
              fatalError = msg,
            )
          )
        }
    }
  }

  fun restoreInventoryBackup(
    backupId: String,
    onSuccess: (Int) -> Unit = {},
  ) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.restoreInventoryBackup(backupId)
      _isMutating.value = false
      result
        .onSuccess { restoredCount ->
          _feedbackMessage.value = "Inventario restaurado ($restoredCount ítems previos recuperados)"
          onSuccess(restoredCount)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo restaurar el respaldo de Bodega"
        }
    }
  }

  fun assignInventoryItemsGroup(
    itemIds: List<String>,
    groupName: String,
    onSuccess: () -> Unit = {},
  ) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.assignInventoryItemsGroup(itemIds, groupName)
      _isMutating.value = false
      result
        .onSuccess { count ->
          _feedbackMessage.value = if (groupName.isBlank()) {
            "Grupo quitado de $count ítem(s)"
          } else {
            "$count ítem(s) agrupados en \"${groupName.trim()}\""
          }
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudieron agrupar los ítems"
        }
    }
  }

  fun addCatalogItemToCart(item: InventoryItem, qty: Double = 1.0) {
    val cleanQty = (kotlin.math.round(qty.coerceIn(0.01, 1_000_000.0) * 100.0) / 100.0)
    val current = _inventoryCartLines.value.toMutableList()
    val existingIdx = current.indexOfFirst { !it.isNewItemRequest && it.inventoryItemId == item.id }
    if (existingIdx >= 0) {
      val prev = current[existingIdx]
      val sumQty = (kotlin.math.round((prev.requestedQty + cleanQty).coerceIn(0.01, 1_000_000.0) * 100.0) / 100.0)
      current[existingIdx] = prev.copy(requestedQty = sumQty)
    } else {
      current.add(
        InventoryRequestLine(
          id = "line_${java.util.UUID.randomUUID().toString().replace("-", "").take(12)}",
          isNewItemRequest = false,
          inventoryItemId = item.id,
          name = item.name.trim().take(80),
          code = item.code.trim().take(40),
          category = item.resolvedCategory.name,
          unit = item.resolvedUnit.code,
          brand = item.brand.trim().take(60),
          requestedQty = cleanQty,
          approvedQty = 0.0,
          notes = "",
        )
      )
    }
    _inventoryCartLines.value = current.take(50)
    _feedbackMessage.value = "\"${item.name.trim()}\" agregado al carrito"
  }

  fun addNewItemSuggestionToCart(
    name: String,
    code: String,
    category: InventoryCategory,
    unit: InventoryUnit,
    brand: String,
    requestedQty: Double,
    notes: String,
  ) {
    val cleanName = name.trim().take(80)
    if (cleanName.isBlank()) return
    val cleanQty = (kotlin.math.round(requestedQty.coerceIn(0.01, 1_000_000.0) * 100.0) / 100.0)
    val newLine = InventoryRequestLine(
      id = "line_${java.util.UUID.randomUUID().toString().replace("-", "").take(12)}",
      isNewItemRequest = true,
      inventoryItemId = "",
      name = cleanName,
      code = code.trim().take(40),
      category = category.name,
      unit = unit.code,
      brand = brand.trim().take(60),
      requestedQty = cleanQty,
      approvedQty = 0.0,
      notes = notes.trim().take(200),
    )
    _inventoryCartLines.value = (_inventoryCartLines.value + newLine).take(50)
    _feedbackMessage.value = "Solicitud de ítem nuevo \"$cleanName\" agregada al carrito"
  }

  fun updateCartLineQuantity(lineId: String, nextQty: Double) {
    val clamped = kotlin.math.round(nextQty.coerceAtLeast(0.0) * 100.0) / 100.0
    if (clamped <= 0.0) {
      removeCartLine(lineId)
      return
    }
    _inventoryCartLines.value = _inventoryCartLines.value.map { line ->
      if (line.id == lineId) line.copy(requestedQty = clamped) else line
    }
  }

  fun removeCartLine(lineId: String) {
    _inventoryCartLines.value = _inventoryCartLines.value.filterNot { it.id == lineId }
  }

  fun clearInventoryCart() {
    _inventoryCartLines.value = emptyList()
  }

  fun submitInventoryCart(
    project: Project,
    turbineNumber: String,
    notes: String,
    onSuccess: () -> Unit = {},
  ) {
    val lines = _inventoryCartLines.value
    if (lines.isEmpty()) {
      _feedbackMessage.value = "Agrega al menos un ítem al carrito"
      return
    }
    val (actorName, actorRole) = currentActorLabelAndRole()
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.submitInventoryCartRequest(
        project = project,
        turbineNumber = turbineNumber,
        lines = lines,
        notes = notes,
        requesterName = actorName,
        requesterRole = actorRole,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _inventoryCartLines.value = emptyList()
          val offlineSuffix = if (!repository.isDeviceOnlineNow()) " · En cola offline" else ""
          _feedbackMessage.value = "Solicitud enviada a Bodega$offlineSuffix"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo enviar la solicitud"
        }
    }
  }

  fun cancelInventoryCartRequest(requestId: String) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.cancelInventoryCartRequest(requestId)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Solicitud cancelada" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo cancelar la solicitud"
        }
    }
  }

  fun resolveInventoryCartRequest(
    request: InventoryRequest,
    approvedQtyByLineId: Map<String, Double>,
    rejectRequest: Boolean,
    resolutionNote: String,
    onSuccess: () -> Unit = {},
  ) {
    val (actorName, actorRole) = currentActorLabelAndRole()
    val activeProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    val currentCatalog = inventoryItemsState.value
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.resolveInventoryCartRequest(
        request = request,
        approvedQtyByLineId = approvedQtyByLineId,
        rejectRequest = rejectRequest,
        resolutionNote = resolutionNote,
        actorName = actorName,
        actorRole = actorRole,
        currentCatalog = currentCatalog,
        activeProjects = activeProjects,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = if (rejectRequest) {
            "Solicitud rechazada"
          } else {
            "Solicitud aprobada y despachada al proyecto"
          }
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo procesar la solicitud"
        }
    }
  }

  private fun ensureCanEditConsumableList(projectId: String): Boolean {
    val caps = effectiveCapabilities.value
    if (caps.isOfficialBodegueroOnly) {
      _feedbackMessage.value = "El Bodeguero solo tiene acceso de lectura en listas de consumibles"
      return false
    }
    val allProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    val eligible = eligibleConsumableProjectsForUser(allProjects, caps, currentUserEmail, currentUserId)
    if (eligible.none { it.id == projectId }) {
      _feedbackMessage.value = "Solo puedes modificar listas de consumibles de proyectos asignados"
      return false
    }
    return true
  }

  fun createConsumableList(
    project: Project,
    name: String,
    turbineNumber: String,
    draft: Boolean = false,
    onCreated: (String) -> Unit = {},
  ) {
    if (!ensureCanEditConsumableList(project.id)) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.createConsumableList(project, name, turbineNumber, draft = draft)
      _isMutating.value = false
      result
        .onSuccess { createdId ->
          val offlineSuffix = if (!repository.isDeviceOnlineNow()) " · Guardado offline" else ""
          val modeLabel = if (draft) "Borrador" else "Lista"
          _feedbackMessage.value = "$modeLabel \"${name.trim()}\" creada$offlineSuffix"
          onCreated(createdId)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo crear la lista"
        }
    }
  }

  fun updateConsumableListMeta(
    projectId: String,
    listId: String,
    name: String,
    turbineNumber: String,
    onSuccess: () -> Unit = {},
  ) {
    if (!ensureCanEditConsumableList(projectId)) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.updateConsumableListMeta(projectId, listId, name, turbineNumber)
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Lista actualizada"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo actualizar la lista"
        }
    }
  }

  fun deleteConsumableList(
    projectId: String,
    listId: String,
    listName: String,
    onSuccess: () -> Unit = {},
  ) {
    if (!ensureCanEditConsumableList(projectId)) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.deleteConsumableList(projectId, listId)
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Lista \"$listName\" eliminada"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo eliminar la lista"
        }
    }
  }

  fun addItemsToConsumableList(
    list: ConsumableList,
    selectedItems: List<InventoryItem>,
    assignedStages: List<String> = emptyList(),
    onSuccess: () -> Unit = {},
  ) {
    if (!ensureCanEditConsumableList(list.projectId)) return
    if (selectedItems.isEmpty()) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.addItemsToConsumableList(list, selectedItems, assignedStages)
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "${selectedItems.size} ítem(s) agregado(s) a la lista"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudieron agregar los consumibles"
        }
    }
  }

  fun addManualItemToConsumableList(
    list: ConsumableList,
    name: String,
    code: String,
    brand: String,
    unit: InventoryUnit,
    assignedStages: List<String> = emptyList(),
    onSuccess: () -> Unit = {},
  ) {
    if (!ensureCanEditConsumableList(list.projectId)) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.addManualItemToConsumableList(list, name, code, brand, unit, assignedStages)
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Material \"${name.trim()}\" agregado a la planilla"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo agregar el material"
        }
    }
  }

  fun updateConsumableLineAssignedStages(
    list: ConsumableList,
    lineItemId: String,
    assignedStages: List<String>,
    onSuccess: () -> Unit = {},
  ) {
    if (!ensureCanEditConsumableList(list.projectId)) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.updateConsumableLineAssignedStages(list, lineItemId, assignedStages)
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Asignación actualizada"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo actualizar la asignación"
        }
    }
  }

  fun removeItemFromConsumableList(list: ConsumableList, lineItemId: String) {
    if (!ensureCanEditConsumableList(list.projectId)) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.removeItemFromConsumableList(list, lineItemId)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Ítem quitado de la planilla" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo quitar el consumible"
        }
    }
  }

  fun changeConsumableLineUnit(list: ConsumableList, lineItemId: String, newUnit: InventoryUnit) {
    if (!ensureCanEditConsumableList(list.projectId)) return
    viewModelScope.launch {
      val result = repository.changeConsumableLineUnit(list, lineItemId, newUnit)
      result
        .onSuccess { _feedbackMessage.value = "Unidad cambiada a ${newUnit.label}" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo cambiar la unidad"
        }
    }
  }

  fun recordConsumableUsage(
    list: ConsumableList,
    lineItemId: String,
    dateKey: String,
    displayDate: String,
    quantity: Double,
    unit: InventoryUnit,
    processName: String,
    currentInventoryQtyHint: Double?,
    assignedStages: List<String> = emptyList(),
    onSuccess: () -> Unit = {},
  ) {
    if (!ensureCanEditConsumableList(list.projectId)) return
    val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    val actorName = workerProfilesState.value
      .firstOrNull { it.normalizedEmail == cleanEmail }
      ?.bestDisplayName()
      ?: cleanEmail.substringBefore("@")
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.recordConsumableUsage(
        list = list,
        lineItemId = lineItemId,
        dateKey = dateKey,
        displayDate = displayDate,
        quantity = quantity,
        unit = unit,
        processName = processName,
        actorName = actorName,
        currentInventoryQtyHint = currentInventoryQtyHint,
        assignedStages = assignedStages,
      )
      _isMutating.value = false
      result
        .onSuccess {
          val offlineSuffix = if (!repository.isDeviceOnlineNow()) " · En cola offline" else ""
          _feedbackMessage.value = if (list.draft) {
            "Consumo guardado (solo control en terreno)$offlineSuffix"
          } else {
            "Consumo guardado y descontado de stock$offlineSuffix"
          }
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo registrar el consumo"
        }
    }
  }

  fun recordConsumableUsageBatch(
    list: ConsumableList,
    dateKey: String,
    displayDate: String,
    defaultProcessName: String,
    draftInputs: List<ConsumableDailyDraftInput>,
    onSuccess: (Int) -> Unit = {},
  ) {
    if (!ensureCanEditConsumableList(list.projectId)) return
    val (actorName, _) = currentActorLabelAndRole()
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.recordConsumableUsageBatch(
        list = list,
        dateKey = dateKey,
        displayDate = displayDate,
        defaultProcessName = defaultProcessName,
        draftInputs = draftInputs,
        actorName = actorName,
      )
      _isMutating.value = false
      result
        .onSuccess { count ->
          val offlineSuffix = if (!repository.isDeviceOnlineNow()) " · En cola offline" else ""
          _feedbackMessage.value = if (list.draft) {
            "Planilla guardada ($count ítem${if (count == 1) "" else "s"})$offlineSuffix"
          } else {
            "$count consumo${if (count == 1) "" else "s"} guardados y descontados$offlineSuffix"
          }
          onSuccess(count)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo guardar la planilla del día"
        }
    }
  }

  fun bulkAddConsumableLines(
    list: ConsumableList,
    templateItems: List<ConsumableTemplateItem>,
    assignedStages: List<String> = emptyList(),
    onSuccess: (Int) -> Unit = {},
  ) {
    if (!ensureCanEditConsumableList(list.projectId)) return
    val catalog = inventoryItemsState.value
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.bulkAddConsumableLines(list, templateItems, catalog, assignedStages)
      _isMutating.value = false
      result
        .onSuccess { added ->
          _feedbackMessage.value = if (added > 0) {
            "$added material${if (added == 1) "" else "es"} agregado${if (added == 1) "" else "s"} a la planilla"
          } else {
            "Todos los materiales seleccionados ya estaban en la planilla"
          }
          onSuccess(added)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudieron cargar los materiales"
        }
    }
  }

  fun quickAddConsumableLineAndMaybeRecord(
    list: ConsumableList,
    name: String,
    unit: InventoryUnit,
    initialQuantity: Double? = null,
    dateKey: String = "",
    displayDate: String = "",
    processName: String = "",
    note: String = "",
    assignedStages: List<String> = emptyList(),
    onSuccess: () -> Unit = {},
  ) {
    if (!ensureCanEditConsumableList(list.projectId)) return
    val (actorName, _) = currentActorLabelAndRole()
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.quickAddConsumableLineAndMaybeRecord(
        list = list,
        name = name,
        unit = unit,
        initialQuantity = initialQuantity,
        dateKey = dateKey,
        displayDate = displayDate,
        processName = processName,
        note = note,
        actorName = actorName,
        assignedStages = assignedStages,
      )
      _isMutating.value = false
      result
        .onSuccess {
          val qtySuffix = if ((initialQuantity ?: 0.0) > 0.0) " con consumo del día" else ""
          _feedbackMessage.value = "\"${name.trim()}\" agregado$qtySuffix"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo agregar el material"
        }
    }
  }

  fun saveConsumableTemplate(
    templateId: String = "",
    name: String,
    description: String = "",
    categoryLabel: String = "",
    items: List<ConsumableTemplateItem>,
    onSuccess: (String) -> Unit = {},
  ) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.saveConsumableTemplate(templateId, name, description, categoryLabel, items)
      _isMutating.value = false
      result
        .onSuccess { id ->
          _feedbackMessage.value = "Plantilla \"${name.trim()}\" guardada"
          onSuccess(id)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo guardar la plantilla"
        }
    }
  }

  fun deleteConsumableTemplate(templateId: String, templateName: String) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.deleteConsumableTemplate(templateId)
      _isMutating.value = false
      result
        .onSuccess { _feedbackMessage.value = "Plantilla \"$templateName\" eliminada" }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo eliminar la plantilla"
        }
    }
  }

  fun deleteConsumableUsageLog(
    list: ConsumableList,
    lineItemId: String,
    logId: String,
    restoreStock: Boolean = true,
  ) {
    if (!ensureCanEditConsumableList(list.projectId)) return
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.deleteConsumableUsageLog(list, lineItemId, logId, restoreStock)
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = if (!list.draft && restoreStock) {
            "Registro eliminado y stock devuelto"
          } else {
            "Registro eliminado"
          }
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo eliminar el registro"
        }
    }
  }

  fun promoteConsumableListToOriginal(
    list: ConsumableList,
    resolvedLinksByLineId: Map<String, String>,
    onSuccess: (com.example.model.ConsumablePromotionResult) -> Unit = {},
  ) {
    if (!ensureCanEditConsumableList(list.projectId)) return
    val invById = inventoryItemsState.value.associateBy { it.id }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.promoteConsumableListToOriginal(list, resolvedLinksByLineId, invById)
      _isMutating.value = false
      result
        .onSuccess { summary ->
          val msg = buildString {
            append("Planilla vinculada a stock")
            if (summary.deductedLinesCount > 0) {
              append(" · ${summary.deductedLinesCount} ítem(s) descontados")
            }
            if (summary.unlinkedLinesCount > 0) {
              append(" · ${summary.unlinkedLinesCount} sin vínculo")
            }
          }
          _feedbackMessage.value = msg
          onSuccess(summary)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo vincular la planilla al stock"
        }
    }
  }

  fun saveWorkspaceExpenseSettings(
    defaultRecipientEmail: String,
    defaultCcEmails: String,
    defaultSubjectPrefix: String,
    showDocNumberInForm: Boolean,
    financeHeadEmail: String = workspaceExpenseSettings.value.financeHeadEmail,
    accountingHeadEmail: String = workspaceExpenseSettings.value.accountingHeadEmail,
    ownerHeadEmail: String = workspaceExpenseSettings.value.ownerHeadEmail,
    onSuccess: () -> Unit = {},
  ) {
    if (!effectiveCapabilities.value.isPlatinumEffective) {
      _feedbackMessage.value = "Solo Administrativo Platinum puede configurar estas opciones."
      return
    }
    val allProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    val current = workspaceExpenseSettings.value
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.updateWorkspaceExpenseSettings(
        settings = current.copy(
          defaultRecipientEmail = defaultRecipientEmail,
          defaultCcEmails = defaultCcEmails,
          defaultSubjectPrefix = defaultSubjectPrefix,
          showDocNumberInForm = showDocNumberInForm,
          financeHeadEmail = financeHeadEmail,
          accountingHeadEmail = accountingHeadEmail,
          ownerHeadEmail = ownerHeadEmail,
        ),
        adminProjects = allProjects,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Configuración de rendiciones guardada"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo guardar la configuración"
        }
    }
  }

  fun saveWorkspaceExpenseVisibilitySettings(
    visibilitySettings: WorkspaceExpenseSettings,
    onSuccess: () -> Unit = {},
  ) {
    if (!effectiveCapabilities.value.isPlatinumEffective) {
      _feedbackMessage.value = "Solo Administrativo Platinum puede cambiar la visibilidad de Rendición de Gastos."
      return
    }
    val allProjects = (projectsState.value as? UiState.Success)?.data ?: emptyList()
    val current = workspaceExpenseSettings.value
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.updateWorkspaceExpenseSettings(
        settings = current.copy(
          expenseSectionEnabled = visibilitySettings.expenseSectionEnabled,
          expenseEnabledByUser = visibilitySettings.expenseEnabledByUser,
        ),
        adminProjects = allProjects,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Visibilidad de Rendición de Gastos guardada"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo guardar la visibilidad"
        }
    }
  }

  fun saveUserExpenseProfile(
    workerName: String,
    workerRut: String,
    workerRole: String,
    signatureDataUrl: String,
    feedbackLabel: String = "Firma y datos guardados",
    onSuccess: () -> Unit = {},
  ) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.saveUserExpenseProfile(
        workerName = workerName,
        workerRut = workerRut,
        workerRole = workerRole,
        signatureDataUrl = signatureDataUrl,
      )
      _isMutating.value = false
      result
        .onSuccess {
          if (feedbackLabel.isNotBlank()) _feedbackMessage.value = feedbackLabel
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo guardar la firma"
        }
    }
  }

  fun saveExpenseReport(
    report: ExpenseReport,
    showFeedback: Boolean = true,
    onSuccess: (String) -> Unit = {},
  ) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.saveExpenseReport(report)
      _isMutating.value = false
      result
        .onSuccess { id ->
          if (showFeedback) _feedbackMessage.value = "Rendición guardada"
          onSuccess(id)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo guardar la rendición"
        }
    }
  }

  fun deleteExpenseReport(reportId: String) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.deleteExpenseReport(reportId)
      _isMutating.value = false
      result
        .onSuccess {
          val photosToRemove = expenseReceiptPhotosState.value[reportId].orEmpty()
          preferencesStore.saveExpenseReceiptPhotosForReport(reportId, emptyList())
          withContext(Dispatchers.IO) {
            photosToRemove.forEach { ph ->
              runCatching { java.io.File(ph.filePath).delete() }
            }
          }
          _feedbackMessage.value = "Rendición eliminada"
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo eliminar la rendición"
        }
    }
  }

  fun sendExpenseAuthorizationRequest(
    report: ExpenseReport,
    approverEmail: String,
    approverName: String,
    approverRole: String,
    localPhotoKey: String = "",
    context: Context? = null,
    onSuccess: (ExpenseAuthorizationRequest) -> Unit = {},
  ) {
    val photoKey = localPhotoKey.ifBlank { report.id }.trim()
    val attachedCount = if (photoKey.isNotBlank()) expenseReceiptPhotosState.value[photoKey]?.size else null
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.sendExpenseAuthorizationRequest(
        report = report,
        approverEmail = approverEmail,
        approverName = approverName,
        approverRole = approverRole,
        photoCount = attachedCount,
      )
      _isMutating.value = false
      result
        .onSuccess { created ->
          if (localPhotoKey.isNotBlank() && created.reportId.isNotBlank()) {
            migrateAndSyncExpenseReceiptPhotos(context, localPhotoKey, created.reportId)
          }
          val renTag = created.rendicionNumber.takeIf { it.isNotBlank() }?.let { " · N° $it" }.orEmpty()
          _feedbackMessage.value = "Solicitud enviada a ${created.approverName.ifBlank { created.approverEmail }}$renTag"
          onSuccess(created)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo enviar la solicitud de autorización"
        }
    }
  }

  fun resolveExpenseAuthorization(
    authorizationId: String,
    status: ExpenseAuthorizationStatus,
    approverSignatureDataUrl: String,
    resolutionComment: String,
    onSuccess: () -> Unit = {},
  ) {
    val profile = userExpenseProfileState.value
    val resolvedName = profile.workerName.ifBlank { currentUserDisplayName }
    val resolvedRole = profile.workerRole.ifBlank { effectiveCapabilities.value.statusLabel.ifBlank { "Supervisor" } }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.resolveExpenseAuthorization(
        authorizationId = authorizationId,
        status = status,
        approverSignatureDataUrl = approverSignatureDataUrl,
        resolutionComment = resolutionComment,
        approverName = resolvedName,
        approverRole = resolvedRole,
      )
      _isMutating.value = false
      result
        .onSuccess {
          val msg = when (status) {
            ExpenseAuthorizationStatus.APROBADA ->
              "V°B° Supervisor firmado · Pasó a revisión de Contabilidad"
            ExpenseAuthorizationStatus.OBSERVADA -> "Rendición marcada con observaciones"
            ExpenseAuthorizationStatus.RECHAZADA -> "Rendición rechazada"
            ExpenseAuthorizationStatus.PENDIENTE -> "Rendición actualizada"
          }
          _feedbackMessage.value = msg
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo registrar la autorización"
        }
    }
  }

  fun saveExpenseReceiptPhotos(
    reportKey: String,
    photos: List<ExpenseReceiptPhoto>,
    reportIdForCloud: String = "",
    newlyAddedPhoto: ExpenseReceiptPhoto? = null,
  ) {
    viewModelScope.launch {
      preferencesStore.saveExpenseReceiptPhotosForReport(reportKey, photos)
      val cloudId = reportIdForCloud.trim()
      if (cloudId.isNotBlank() && newlyAddedPhoto != null) {
        val b64 = withContext(Dispatchers.IO) {
          ExpensePhotoHelper.encodePhotoFileToCloudBase64(java.io.File(newlyAddedPhoto.filePath))
        }
        if (!b64.isNullOrBlank()) {
          repository.saveExpenseReceiptPhotoToCloud(cloudId, newlyAddedPhoto, b64)
        }
      }
    }
  }

  fun deleteExpenseReceiptPhoto(
    reportKey: String,
    reportIdForCloud: String,
    photoToDelete: ExpenseReceiptPhoto,
    remainingPhotos: List<ExpenseReceiptPhoto>,
  ) {
    viewModelScope.launch {
      preferencesStore.saveExpenseReceiptPhotosForReport(reportKey, remainingPhotos)
      withContext(Dispatchers.IO) {
        runCatching { java.io.File(photoToDelete.filePath).delete() }
      }
      val cloudId = reportIdForCloud.trim()
      if (cloudId.isNotBlank()) {
        repository.deleteExpenseReceiptPhotoFromCloud(cloudId, photoToDelete.id)
      }
    }
  }

  fun migrateAndSyncExpenseReceiptPhotos(
    context: Context?,
    fromKey: String,
    toReportId: String,
  ) {
    viewModelScope.launch {
      val srcPhotos = expenseReceiptPhotosState.value[fromKey].orEmpty()
      preferencesStore.migrateExpenseReceiptPhotos(fromKey, toReportId)
      val cleanId = toReportId.trim()
      if (cleanId.isNotBlank() && srcPhotos.isNotEmpty()) {
        srcPhotos.forEach { ph ->
          val b64 = withContext(Dispatchers.IO) {
            ExpensePhotoHelper.encodePhotoFileToCloudBase64(java.io.File(ph.filePath))
          }
          if (!b64.isNullOrBlank()) {
            repository.saveExpenseReceiptPhotoToCloud(cleanId, ph, b64)
          }
        }
      }
      if (context != null && cleanId.isNotBlank()) {
        syncExpenseReceiptPhotosForReport(context, cleanId)
      }
    }
  }

  fun syncExpenseReceiptPhotosForReport(
    context: Context,
    reportId: String,
  ) {
    val cleanId = reportId.trim()
    if (cleanId.isBlank()) return
    viewModelScope.launch {
      val localExisting = expenseReceiptPhotosState.value[cleanId].orEmpty()
      val cloudList = repository.fetchExpenseReceiptPhotosFromCloud(cleanId).getOrNull() ?: emptyList()

      val byId = linkedMapOf<String, ExpenseReceiptPhoto>()
      localExisting.forEach { ph ->
        val f = java.io.File(ph.filePath)
        if (f.exists() && f.length() > 0L) {
          byId[ph.id] = ph
        }
      }

      var materializedAny = false
      withContext(Dispatchers.IO) {
        cloudList.forEach { cloudPh ->
          val localMatch = byId[cloudPh.id]
          if (localMatch == null || !java.io.File(localMatch.filePath).exists()) {
            val mat = ExpensePhotoHelper.materializeCloudPhotoToFilesDir(context, cloudPh)
            if (mat != null) {
              byId[mat.id] = mat
              materializedAny = true
            }
          }
        }
      }

      val cloudIds = cloudList.map { it.id }.toSet()
      // Backfill any local-only photos up to Firestore
      byId.values.filter { it.id !in cloudIds }.forEach { localPh ->
        val b64 = withContext(Dispatchers.IO) {
          ExpensePhotoHelper.encodePhotoFileToCloudBase64(java.io.File(localPh.filePath))
        }
        if (!b64.isNullOrBlank()) {
          repository.saveExpenseReceiptPhotoToCloud(cleanId, localPh, b64)
        }
      }

      if (materializedAny || byId.size != localExisting.size) {
        val merged = byId.values
          .sortedWith(compareBy<ExpenseReceiptPhoto> { it.itemNumber }.thenBy { it.capturedAtMillis })
        preferencesStore.saveExpenseReceiptPhotosForReport(cleanId, merged)
      }
    }
  }

  fun ensureZeroExpenseWalletInitialized() {
    if (currentUserId.isBlank() || currentUserEmail.isBlank()) return
    viewModelScope.launch {
      repository.ensureZeroExpenseWalletInitialized(currentUserId, currentUserEmail)
    }
  }

  fun submitOrResubmitExpenseAdvance(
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
    onSuccess: (ExpenseAdvanceRequest) -> Unit = {},
  ) {
    val settings = workspaceExpenseSettings.value
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.submitOrResubmitExpenseAdvance(
        existingAdvanceId = existingAdvanceId,
        requesterName = requesterName,
        requesterRut = requesterRut,
        requesterRole = requesterRole,
        projectId = projectId,
        projectName = projectName,
        amount = amount,
        reason = reason,
        requesterSignatureDataUrl = requesterSignatureDataUrl,
        approverEmail = approverEmail,
        approverName = approverName,
        approverRole = approverRole,
        financeHeadEmail = settings.financeHeadEmail,
        accountingHeadEmail = settings.accountingHeadEmail,
      )
      _isMutating.value = false
      result
        .onSuccess { created ->
          _feedbackMessage.value = "Solicitud de anticipo enviada a ${created.approverName.ifBlank { created.approverEmail }}"
          onSuccess(created)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo enviar la solicitud de anticipo"
        }
    }
  }

  fun resolveAdvanceAsSupervisor(
    advanceId: String,
    approve: Boolean,
    signatureDataUrl: String,
    comment: String,
    onSuccess: () -> Unit = {},
  ) {
    val profile = userExpenseProfileState.value
    val resolvedName = profile.workerName.ifBlank { currentUserDisplayName }
    val resolvedRole = profile.workerRole.ifBlank { effectiveCapabilities.value.statusLabel.ifBlank { "Supervisor" } }
    val settings = workspaceExpenseSettings.value
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.resolveAdvanceAsSupervisor(
        advanceId = advanceId,
        approve = approve,
        signatureDataUrl = signatureDataUrl,
        comment = comment,
        approverName = resolvedName,
        approverRole = resolvedRole,
        financeHeadEmail = settings.financeHeadEmail,
        accountingHeadEmail = settings.accountingHeadEmail,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = if (approve) {
            "Anticipo firmado. Ahora puedes enviarlo por correo a Finanzas."
          } else {
            "Anticipo rechazado y devuelto al trabajador"
          }
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo resolver el anticipo"
        }
    }
  }

  fun confirmAdvanceSentToFinance(
    advanceId: String,
    onSuccess: () -> Unit = {},
  ) {
    val finEmail = workspaceExpenseSettings.value.financeHeadEmail
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.confirmAdvanceSentToFinance(advanceId, finEmail)
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Anticipo enviado a la bandeja de Finanzas"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo mover a la bandeja de Finanzas"
        }
    }
  }

  fun resolveAdvanceAsFinance(
    advanceId: String,
    approve: Boolean,
    transferReceiptDataUrl: String = "",
    transferDateIso: String = "",
    transferNote: String = "",
    comment: String = "",
    onSuccess: () -> Unit = {},
  ) {
    val profile = userExpenseProfileState.value
    val resolvedName = profile.workerName.ifBlank { currentUserDisplayName }
    val accEmail = workspaceExpenseSettings.value.accountingHeadEmail
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.resolveAdvanceAsFinance(
        advanceId = advanceId,
        approve = approve,
        transferReceiptDataUrl = transferReceiptDataUrl,
        transferDateIso = transferDateIso,
        transferNote = transferNote,
        comment = comment,
        financeHeadName = resolvedName,
        accountingHeadEmail = accEmail,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = if (approve) {
            "Anticipo aprobado con depósito y abonado a la Billetera. Envíalo por correo a Contabilidad."
          } else {
            "Anticipo rechazado y notificado a toda la cadena"
          }
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo resolver el anticipo en Finanzas"
        }
    }
  }

  fun confirmAdvanceSentToAccounting(
    advanceId: String,
    onSuccess: () -> Unit = {},
  ) {
    val accEmail = workspaceExpenseSettings.value.accountingHeadEmail
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.confirmAdvanceSentToAccounting(advanceId, accEmail)
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Anticipo enviado a la bandeja de Contabilidad"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo mover a la bandeja de Contabilidad"
        }
    }
  }

  fun finalizeAdvanceAsAccounting(
    advanceId: String,
    approve: Boolean,
    accountingSignatureDataUrl: String = "",
    comment: String = "",
    onSuccess: () -> Unit = {},
  ) {
    val profile = userExpenseProfileState.value
    val resolvedName = profile.workerName.ifBlank { currentUserDisplayName }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.finalizeAdvanceAsAccounting(
        advanceId = advanceId,
        approve = approve,
        accountingSignatureDataUrl = accountingSignatureDataUrl,
        comment = comment,
        accountingHeadName = resolvedName,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = if (approve) {
            "Anticipo firmado (3ra firma Contabilidad) y archivado"
          } else {
            "Anticipo rechazado por Contabilidad y notificado a toda la cadena"
          }
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo finalizar el anticipo"
        }
    }
  }

  fun finalizeExpenseAuthorizationAsAccounting(
    authorizationId: String,
    approve: Boolean,
    accountingSignatureDataUrl: String = "",
    comment: String = "",
    observeOnly: Boolean = false,
    onSuccess: (String) -> Unit = {},
  ) {
    val profile = userExpenseProfileState.value
    val resolvedName = profile.workerName.ifBlank { currentUserDisplayName }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.finalizeExpenseAuthorizationAsAccounting(
        authorizationId = authorizationId,
        approve = approve,
        accountingHeadName = resolvedName,
        accountingSignatureDataUrl = accountingSignatureDataUrl,
        comment = comment,
        observeOnly = observeOnly,
      )
      _isMutating.value = false
      result
        .onSuccess { assignedNum ->
          val renTag = assignedNum.takeIf { it.isNotBlank() }?.let { " · $it" }.orEmpty()
          _feedbackMessage.value = if (approve) {
            "Conforme Contabilidad (3ra firma)$renTag · Pasa a Finanzas"
          } else if (observeOnly) {
            "Rendición marcada como observada por Contabilidad"
          } else {
            "Rendición rechazada por Contabilidad"
          }
          onSuccess(assignedNum)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo resolver la rendición en Contabilidad"
        }
    }
  }

  fun resolveExpenseAuthorizationAsFinance(
    authorizationId: String,
    decision: String = "APROBADA_FINANZAS",
    settlementType: String = "",
    reimbursementReceiptDataUrl: String = "",
    reimbursementAmount: Double = 0.0,
    reimbursementDateIso: String = "",
    comment: String = "",
    onSuccess: (ExpenseAuthorizationRequest) -> Unit = {},
  ) {
    val profile = userExpenseProfileState.value
    val resolvedName = profile.workerName.ifBlank { currentUserDisplayName }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.resolveExpenseAuthorizationAsFinance(
        authorizationId = authorizationId,
        decision = decision,
        settlementType = settlementType,
        reimbursementReceiptDataUrl = reimbursementReceiptDataUrl,
        reimbursementAmount = reimbursementAmount,
        reimbursementDateIso = reimbursementDateIso,
        comment = comment,
        financeHeadName = resolvedName,
      )
      _isMutating.value = false
      result
        .onSuccess { updated ->
          _feedbackMessage.value = when (updated.financeStatus) {
            "APROBADA_FINANZAS" -> when (updated.settlementType) {
              "DEVOLUCION" -> "Aprobada por Finanzas · Descuento aplicado · Solicitud de devolución enviada al trabajador"
              "REEMBOLSO" -> "Aprobada por Finanzas · Descuento aplicado · Reembolso registrado con comprobante"
              "MANTENER_EN_BILLETERA" -> "Aprobada por Finanzas · Saldo mantenido en Billetera · Listo para Contabilidad"
              else -> "Aprobada por Finanzas · Descuento aplicado · Listo para archivo Contabilidad"
            }
            "OBSERVADA_FINANZAS" -> "Rendición observada por Finanzas"
            else -> "Rendición rechazada por Finanzas"
          }
          onSuccess(updated)
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo resolver la rendición en Finanzas"
        }
    }
  }

  fun submitAuthorizationReturnProof(
    authorizationId: String,
    workerSignatureDataUrl: String,
    returnReceiptDataUrl: String,
    comment: String = "",
    context: Context? = null,
    onSuccess: () -> Unit = {},
  ) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.submitAuthorizationReturnProof(
        authorizationId = authorizationId,
        workerSignatureDataUrl = workerSignatureDataUrl,
        returnReceiptDataUrl = returnReceiptDataUrl,
        comment = comment,
      )
      _isMutating.value = false
      result
        .onSuccess {
          val baseAuth = expenseAuthorizationsState.value.firstOrNull { it.id == authorizationId }
          val settings = workspaceExpenseSettings.value
          if (context != null && baseAuth != null) {
            val updatedAuth = baseAuth.copy(
              returnStatus = "DEVOLUCION_ENVIADA",
              accountingArchiveStatus = "PENDIENTE_ARCHIVO",
              returnWorkerSignatureDataUrl = workerSignatureDataUrl,
              returnReceiptDataUrl = returnReceiptDataUrl,
              returnSubmittedAtMillis = System.currentTimeMillis(),
              returnComment = comment,
            )
            val savedRep = expenseReportsState.value.firstOrNull {
              (updatedAuth.reportId.isNotBlank() && it.id == updatedAuth.reportId) ||
                (updatedAuth.id.isNotBlank() && it.authorizationId == updatedAuth.id)
            } ?: ExpenseReport(
              id = updatedAuth.reportId,
              userId = updatedAuth.requesterUid,
              userEmail = updatedAuth.requesterEmail,
              workerName = updatedAuth.requesterName,
              workerRole = updatedAuth.requesterRole,
              projectId = updatedAuth.projectId,
              projectName = updatedAuth.projectName,
              periodFrom = updatedAuth.periodFrom,
              periodTo = updatedAuth.periodTo,
              submissionDate = updatedAuth.submissionDate.ifBlank { currentTodayDateKey() },
              advanceAmount = updatedAuth.advanceAmountSnapshot,
              items = updatedAuth.items,
              totalAmount = updatedAuth.totalAmount,
              itemCount = updatedAuth.itemCount,
              authorizationId = updatedAuth.id,
              approverEmail = updatedAuth.approverEmail,
              rendicionNumber = updatedAuth.rendicionNumber,
            )
            val reportForArchive = if (updatedAuth.rendicionNumber.isNotBlank() && savedRep.rendicionNumber.isBlank()) {
              savedRep.copy(rendicionNumber = updatedAuth.rendicionNumber)
            } else {
              savedRep
            }
            val accEmail = settings.accountingHeadEmail.ifBlank { updatedAuth.accountingHeadEmail }.trim()
            val finEmail = settings.financeHeadEmail.ifBlank { updatedAuth.financeHeadEmail }.trim()
            if (accEmail.contains("@")) {
              val pdfFiles = withContext(Dispatchers.IO) {
                val workerSig = ExpensePhotoHelper.decodeDataUrlImageBytes(userExpenseProfileState.value.signatureDataUrl)
                val supSig = ExpensePhotoHelper.decodeDataUrlImageBytes(updatedAuth.approverSignatureDataUrl)
                val accSig = ExpensePhotoHelper.decodeDataUrlImageBytes(updatedAuth.accountingSignatureDataUrl)
                val primaryPdfs = ExpensePdfExporter.writeRendicionPdfPackage(
                  context = context,
                  report = reportForArchive,
                  authorization = updatedAuth,
                  photos = expenseReceiptPhotosState.value[reportForArchive.id].orEmpty(),
                  workerSignaturePngBytes = workerSig,
                  supervisorSignaturePngBytes = supSig,
                  accountingSignaturePngBytes = accSig,
                )
                ExpensePdfExporter.writeMonthlyArchivePdfPackage(
                  context = context,
                  primaryReport = reportForArchive,
                  primaryAuth = updatedAuth,
                  primaryPdfFiles = primaryPdfs,
                  allAuthorizations = expenseAuthorizationsState.value,
                  allAdvances = expenseAdvancesState.value,
                  photosByReportId = expenseReceiptPhotosState.value,
                  workerSignaturePngBytes = workerSig,
                )
              }
              if (pdfFiles.isNotEmpty()) {
                val ccList = listOf(finEmail, settings.defaultCcEmails)
                  .filter { it.isNotBlank() }
                  .distinct()
                  .joinToString(", ")
                enqueueExpenseReportEmail(
                  context = context.applicationContext,
                  report = reportForArchive,
                  pdfFiles = pdfFiles.map { it.file },
                  rendicionStage = "worker_return",
                  settlementType = "DEVOLUCION",
                  toEmail = accEmail,
                  ccEmails = ccList,
                  subject = buildExpenseReportEmailSubject(
                    reportForArchive,
                    "Devolución",
                    updatedAuth.rendicionNumber,
                  ),
                  customMessage = "Devolución firmada por el trabajador (${formatClpCurrency(updatedAuth.settlementAmount)}). Se adjunta comprobante y expediente mensual completo directo para archivo de Contabilidad con copia a Finanzas.",
                  workerCopyEmail = updatedAuth.requesterEmail.ifBlank { currentUserEmail },
                )
              }
            }
          }
          _feedbackMessage.value = "Comprobante y firma de devolución enviados directo a Contabilidad (c/c Finanzas)"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo enviar la devolución"
        }
    }
  }

  fun validateAuthorizationReturnAndSendToArchive(
    authorizationId: String,
    comment: String = "",
    onSuccess: () -> Unit = {},
  ) {
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.validateAuthorizationReturnAndSendToArchive(
        authorizationId = authorizationId,
        comment = comment,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Devolución validada · Rendición lista para archivo de Contabilidad"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo validar la devolución"
        }
    }
  }

  fun archiveAndCloseExpenseAuthorization(
    authorizationId: String,
    comment: String = "",
    onSuccess: () -> Unit = {},
  ) {
    val profile = userExpenseProfileState.value
    val resolvedName = profile.workerName.ifBlank { currentUserDisplayName }
    viewModelScope.launch {
      _isMutating.value = true
      val result = repository.archiveAndCloseExpenseAuthorization(
        authorizationId = authorizationId,
        comment = comment,
        accountingHeadName = resolvedName,
      )
      _isMutating.value = false
      result
        .onSuccess {
          _feedbackMessage.value = "Rendición archivada y cerrada (Etapa 8 ADM-PR-02)"
          onSuccess()
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo archivar la rendición"
        }
    }
  }

  fun acknowledgeAdvanceRejection(advanceId: String) {
    viewModelScope.launch {
      repository.acknowledgeAdvanceRejection(advanceId)
    }
  }

  fun saveBitacoraSegmentsAndSyncClassic(
    member: CrewMember,
    dateKey: String,
    displayDate: String,
    monthKey: String,
    segments: List<BitacoraSegment>,
    fallbackProject: Project?,
    latitude: Double? = null,
    longitude: Double? = null,
    feedbackLabel: String? = null,
  ) {
    if (!effectiveCapabilities.value.isPlatinumEffective) {
      _feedbackMessage.value = "Solo Administrativo Platinum puede operar el Modo Avanzado."
      return
    }
    val activeProjects = (projectsState.value as? UiState.Success)?.data.orEmpty()
    val cleanEmail = member.normalizedEmail.ifBlank { currentUserEmail.trim().lowercase(Locale.ROOT) }
    val cleanName = member.bestLabel().ifBlank { currentUserDisplayName.ifBlank { cleanEmail.substringBefore("@") } }
    val normalizedEntries = applySection11TransferOtRules(segments)
    val totals = computeBitacoraDayTotals(normalizedEntries)

    val fallbackProjId = fallbackProject?.id?.trim().orEmpty()
    val syncSummary = computeClassicAttendanceSyncSummary(
      segments = normalizedEntries,
      fallbackProjectId = fallbackProjId,
    )

    val matchedProject = activeProjects.firstOrNull { it.id == syncSummary.projectId }
      ?: fallbackProject?.takeIf { !isStandaloneAttendanceProjectId(it.id) }
      ?: activeProjects.firstOrNull {
        it.adminTierForEmail(currentUserEmail) == AdminTier.PLATINUM || it.isAdmin(currentUserEmail, currentUserId)
      }

    val targetClassicProject = when (syncSummary.workType) {
      AttendanceWorkType.PROYECTO,
      AttendanceWorkType.CASA -> matchedProject ?: standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID)
      AttendanceWorkType.BODEGA -> matchedProject ?: standaloneScheduleTarget(STANDALONE_BODEGA_PROJECT_ID)
      else -> matchedProject ?: standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID)
    }

    val platinumSourceProjectId = activeProjects.firstOrNull {
      !isStandaloneAttendanceProjectId(it.id) && (
        it.adminTierForEmail(currentUserEmail) == AdminTier.PLATINUM ||
          it.ownerId == currentUserId ||
          it.ownerEmail.equals(currentUserEmail, ignoreCase = true)
      )
    }?.id
      ?: matchedProject?.id
      ?: targetClassicProject.id.ifBlank { STANDALONE_OFICINA_PROJECT_ID }

    val primaryFieldSeg = normalizedEntries.firstOrNull { it.activityCode == "1100" }
      ?: normalizedEntries.firstOrNull { it.projectId.isNotBlank() || it.projectName.isNotBlank() }
    val primaryProj = activeProjects.firstOrNull { it.id == primaryFieldSeg?.projectId } ?: matchedProject
    val primaryProjectName = primaryFieldSeg?.projectName?.takeIf { it.isNotBlank() }
      ?: primaryProj?.name
      ?: targetClassicProject.name
    val primaryCostCenter = primaryFieldSeg?.costCenter?.takeIf { it.isNotBlank() }
      ?: primaryProj?.code
      ?: primaryProjectName

    val existingRecordsForMemberDay = allAttendanceState.value.filter {
      it.dateKey == dateKey &&
        (it.normalizedEmail == cleanEmail ||
          (member.userCode.isNotBlank() && it.userCode.equals(member.userCode, ignoreCase = true)))
    }
    val existingClassicRecord = existingRecordsForMemberDay.firstOrNull()
    val effectiveClassicProject = existingClassicRecord?.let { rec ->
      activeProjects.firstOrNull { it.id == rec.projectId }
        ?: if (isStandaloneAttendanceProjectId(rec.projectId)) standaloneScheduleTarget(rec.projectId) else null
    } ?: targetClassicProject

    val bitacora = DailyBitacora(
      id = bitacoraDocId(dateKey, cleanEmail),
      sourceProjectId = platinumSourceProjectId,
      userId = if (cleanEmail == currentUserEmail.trim().lowercase(Locale.ROOT)) currentUserId else "",
      userEmail = cleanEmail,
      userName = cleanName,
      userCode = member.userCode.trim(),
      dateKey = dateKey,
      displayDate = displayDate,
      monthKey = monthKey,
      primaryProjectId = primaryProj?.id ?: primaryFieldSeg?.projectId.orEmpty(),
      primaryProjectName = primaryProjectName,
      primaryCostCenter = primaryCostCenter,
      entryTime = syncSummary.entryTime,
      lunchTime = syncSummary.lunchTime,
      exitTime = syncSummary.exitTime,
      totalEffectiveMinutes = totals.effectiveMinutes,
      deviationMinutes = totals.deviationMinutes,
      standbyMinutes = totals.standbyMinutes,
      overtime50Minutes = totals.overtime50Minutes,
      overtime100Minutes = totals.overtime100Minutes,
      isFullDayAbsence = totals.isFullDayAbsence,
      absenceCode = totals.absenceCode,
      syncedWorkType = syncSummary.workType.name,
      syncedModality = syncSummary.modality.name,
      markedByEmail = currentUserEmail.trim().lowercase(Locale.ROOT),
      markedByName = currentUserDisplayName.ifBlank { currentUserEmail.substringBefore("@") },
      entries = normalizedEntries,
    )

    viewModelScope.launch {
      _isMutating.value = true
      val bitacoraResult = repository.saveDailyBitacora(
        bitacora = bitacora,
        fallbackSourceProjectId = platinumSourceProjectId,
      )
      var syncOk = false
      var syncErrorMsg: String? = null
      if (bitacoraResult.isSuccess && (normalizedEntries.isNotEmpty() || existingClassicRecord != null)) {
        val isStandaloneClassic = isStandaloneAttendanceProjectId(effectiveClassicProject.id)
        val safeClassicWorkType = if (isStandaloneClassic && syncSummary.workType == AttendanceWorkType.PROYECTO) {
          AttendanceWorkType.OFICINA
        } else {
          syncSummary.workType
        }
        val safeClassicModality = if (isStandaloneClassic) AttendanceModality.NORMAL else syncSummary.modality
        val syncResult = repository.upsertAttendanceBatch(
          project = effectiveClassicProject,
          members = listOf(CrewMember(email = cleanEmail, displayName = cleanName, userCode = member.userCode)),
          dateKey = dateKey,
          displayDate = displayDate,
          monthKey = monthKey,
          entryTime = syncSummary.entryTime,
          exitTime = syncSummary.exitTime,
          lunchTime = syncSummary.lunchTime,
          workType = safeClassicWorkType,
          modality = safeClassicModality,
          latitude = latitude,
          longitude = longitude,
          note = syncSummary.absenceNote.ifBlank { null },
          existingRecordsForDate = allAttendanceState.value,
          knownWorkerProfiles = workerProfilesState.value,
          codeCatalog = workspaceCodeCatalog.value,
          manualTime = true,
        )
        syncOk = syncResult.isSuccess
        syncErrorMsg = syncResult.exceptionOrNull()?.localizedMessage
      }
      _isMutating.value = false

      bitacoraResult
        .onSuccess {
          val suffix = when {
            normalizedEntries.isEmpty() -> "Bitácora actualizada"
            syncOk -> "Sincronizado con Asistencia Clásica (${syncSummary.entryTime.ifBlank { "--:--" }} → ${syncSummary.exitTime.ifBlank { "En curso" }})"
            syncErrorMsg != null -> "Bitácora guardada (aviso sync clásico: $syncErrorMsg)"
            else -> "Bitácora guardada"
          }
          _feedbackMessage.value = if (!feedbackLabel.isNullOrBlank()) "$feedbackLabel · $suffix" else suffix
        }
        .onFailure { error ->
          _feedbackMessage.value = error.localizedMessage ?: "No se pudo guardar la bitácora"
        }
    }
  }

  fun seedBitacoraOnClassicEntry(
    project: Project,
    members: List<CrewMember>,
    entryTimeHhMm: String,
    workType: AttendanceWorkType,
    modality: AttendanceModality,
    wtg: String = "WTG 01",
    ot: String = "OT-001",
  ) {
    if (!effectiveCapabilities.value.isPlatinumEffective) return
    val activeProjects = (projectsState.value as? UiState.Success)?.data.orEmpty()
    val rawMembers = if (!allowsCrewSelection(workType) || effectiveCapabilities.value.isSoloRestrictedAttendance) {
      listOf(defaultSelfCrewMember())
    } else {
      members
    }
    val effectiveMembers = filterEligibleCrewMembers(rawMembers)
    if (effectiveMembers.isEmpty()) return

    val now = Date()
    val dateKey = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(now)
    val displayDate = SimpleDateFormat("dd/MM/yyyy", Locale.US).format(now)
    val monthKey = SimpleDateFormat("yyyy-MM", Locale.US).format(now)
    val snappedStart = snapHhMmToQuarterHour(entryTimeHhMm)
    val code = initialActivityCodeForWorkType(workType, modality)
    val spec = BitacoraCatalog.findCode(code) ?: BitacoraCatalog.allCodes.first()
    val isBodegaLock = code == "2020"
    val platinumSourceProjectId = activeProjects.firstOrNull {
      !isStandaloneAttendanceProjectId(it.id) && (
        it.adminTierForEmail(currentUserEmail) == AdminTier.PLATINUM ||
          it.ownerId == currentUserId ||
          it.ownerEmail.equals(currentUserEmail, ignoreCase = true)
      )
    }?.id ?: project.id.ifBlank { STANDALONE_OFICINA_PROJECT_ID }
    val actorEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    val actorName = currentUserDisplayName.ifBlank { actorEmail.substringBefore("@") }

    viewModelScope.launch {
      effectiveMembers.forEach { member ->
        val cleanEmail = member.normalizedEmail.ifBlank { actorEmail }
        val existingBit = attendanceBitacorasState.value.firstOrNull {
          it.dateKey == dateKey && it.normalizedEmail == cleanEmail
        }
        if (existingBit == null || existingBit.entries.isEmpty()) {
          val seedSeg = BitacoraSegment(
            id = "seg_${System.currentTimeMillis()}_$code",
            activityCode = code,
            hourType = when (code) {
              "4200" -> BitacoraHourType.STANDBY.id
              else -> BitacoraHourType.NORMAL.id
            },
            projectId = project.id,
            projectName = project.name,
            costCenter = project.code.ifBlank { project.name },
            wtg = if (code.startsWith("2")) "" else wtg,
            ot = if (code.startsWith("2")) "" else ot,
            startTime = snappedStart,
            endTime = "",
            isActive = true,
            description = "${spec.label} (inicio jornada)",
            templateLockedNoHe = isBodegaLock,
          )
          val totals = computeBitacoraDayTotals(listOf(seedSeg))
          val bitacora = DailyBitacora(
            id = bitacoraDocId(dateKey, cleanEmail),
            sourceProjectId = platinumSourceProjectId,
            userId = if (cleanEmail == actorEmail) currentUserId else "",
            userEmail = cleanEmail,
            userName = member.bestLabel().ifBlank { cleanEmail.substringBefore("@") },
            userCode = member.userCode.trim(),
            dateKey = dateKey,
            displayDate = displayDate,
            monthKey = monthKey,
            primaryProjectId = project.id,
            primaryProjectName = project.name,
            primaryCostCenter = project.code.ifBlank { project.name },
            entryTime = snappedStart,
            lunchTime = "",
            exitTime = "",
            totalEffectiveMinutes = totals.effectiveMinutes,
            deviationMinutes = totals.deviationMinutes,
            standbyMinutes = totals.standbyMinutes,
            overtime50Minutes = totals.overtime50Minutes,
            overtime100Minutes = totals.overtime100Minutes,
            isFullDayAbsence = false,
            absenceCode = "",
            syncedWorkType = workType.name,
            syncedModality = modality.name,
            markedByEmail = actorEmail,
            markedByName = actorName,
            entries = listOf(seedSeg),
          )
          repository.saveDailyBitacora(
            bitacora = bitacora,
            fallbackSourceProjectId = platinumSourceProjectId,
          )
        }
      }
    }
  }

  fun deleteDailyBitacora(bitacoraId: String) {
    if (!effectiveCapabilities.value.isPlatinumEffective) return
    viewModelScope.launch {
      _isMutating.value = true
      val res = repository.deleteDailyBitacora(bitacoraId)
      _isMutating.value = false
      res
        .onSuccess { _feedbackMessage.value = "Bitácora del día eliminada" }
        .onFailure { e -> _feedbackMessage.value = e.localizedMessage ?: "No se pudo eliminar la bitácora" }
    }
  }

  fun ensureEmailOutboxInitialized(context: Context) {
    val appCtx = context.applicationContext
    ExpenseDispatchOutbox.initialize(appCtx)
    val pendingCount = ExpenseDispatchOutbox.items.value.count {
      (it.requesterUid.isBlank() || it.requesterUid == currentUserId) &&
        (it.estado == EmailDispatchStatus.EN_COLA || it.estado == EmailDispatchStatus.ERROR)
    }
    if (pendingCount > 0 && ExpenseDispatchOutbox.isNetworkOnline(appCtx)) {
      viewModelScope.launch {
        val sent = ExpenseDispatchOutbox.procesarColaPendiente(appCtx, currentUserId)
        if (sent > 0) {
          _feedbackMessage.value =
            if (sent == 1) "Envío pendiente completado con copia a tu correo"
            else "$sent envíos pendientes completados con copia a tu correo"
        }
      }
    }
  }

  fun retryEmailOutboxDispatch(context: Context) {
    val appCtx = context.applicationContext
    viewModelScope.launch {
      ExpenseDispatchOutbox.markItemsRetryable(appCtx, currentUserId)
      if (!ExpenseDispatchOutbox.isNetworkOnline(appCtx)) {
        _feedbackMessage.value = OFFLINE_DISPATCH_SAVED_NOTICE
        return@launch
      }
      _feedbackMessage.value = "Reintentando envío en segundo plano..."
      val sent = ExpenseDispatchOutbox.procesarColaPendiente(appCtx, currentUserId)
      if (sent > 0) {
        _feedbackMessage.value =
          if (sent == 1) "Correo enviado con copia al trabajador"
          else "$sent correos enviados correctamente"
      } else {
        val latestErr = ExpenseDispatchOutbox.items.value
          .firstOrNull { it.requesterUid == currentUserId && it.estado == EmailDispatchStatus.ERROR }
          ?.errorMessage
        if (!latestErr.isNullOrBlank()) {
          _feedbackMessage.value = latestErr
        }
      }
    }
  }

  fun enqueueExpenseReportEmail(
    context: Context,
    report: ExpenseReport,
    pdfFiles: List<File> = emptyList(),
    excelFile: File? = null,
    photoFiles: List<File> = emptyList(),
    rendicionStage: String = "",
    settlementType: String = "",
    toEmail: String,
    ccEmails: String,
    subject: String,
    customMessage: String,
    workerCopyEmail: String,
    onEnqueued: (idRendicion: String, savedReportId: String) -> Unit = { _, _ -> },
  ) {
    val appCtx = context.applicationContext
    val cleanTo = toEmail.trim().lowercase(Locale.ROOT)
    val cleanWorkerCopy = workerCopyEmail.trim().ifBlank { currentUserEmail }.lowercase(Locale.ROOT)
    if (!cleanTo.contains("@")) {
      _feedbackMessage.value = "Ingresa un correo de destino válido."
      return
    }
    val validPdfs = pdfFiles.filter { it.exists() && it.length() > 0L }
    if (validPdfs.isEmpty() && (excelFile == null || !excelFile.exists() || excelFile.length() <= 0L)) {
      _feedbackMessage.value = "No se encontró el documento PDF generado."
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val savedId = if (report.id.isNotBlank()) {
        repository.saveExpenseReport(report).getOrNull() ?: report.id
      } else {
        val saveRes = repository.saveExpenseReport(report)
        saveRes.getOrNull() ?: java.util.UUID.randomUUID().toString()
      }
      val idRendicion = generateUniqueDispatchId("RENDICION")
      val itemsJson = JSONArray().apply {
        report.items.take(60).forEach { item ->
          put(
            JSONObject().apply {
              put("date", item.date)
              put("vendor", item.vendor)
              put("docType", item.resolvedDocType.label)
              put("category", item.resolvedCategory.label)
              put("description", item.description)
              put("amount", item.amount)
              put("isSwornDeclaration", item.effectiveSwornDeclaration)
            },
          )
        }
      }
      val diffAmount = report.computedTotal - report.advanceAmount
      val diffLabel = when {
        diffAmount > 0.5 -> "Saldo a reembolsar al trabajador"
        diffAmount < -0.5 -> "Saldo a devolver por el trabajador"
        else -> "Sin diferencia"
      }
      val resumenJson = JSONObject().apply {
        put("rendicionNumber", report.rendicionNumber)
        put("totalAmount", report.computedTotal)
        put("advanceAmount", report.advanceAmount)
        put("differenceAmount", diffAmount)
        put("differenceLabel", diffLabel)
        if (settlementType.isNotBlank()) put("settlementType", settlementType)
        put("itemCount", report.items.size)
        put("periodFrom", report.periodFrom)
        put("periodTo", report.periodTo)
        put("submissionDate", report.submissionDate)
        put("workerRut", report.workerRut)
        put("workerRole", report.workerRole)
        put("customMessage", customMessage.trim())
        put("items", itemsJson)
      }.toString()

      ExpenseDispatchOutbox.enqueue(
        context = appCtx,
        idRendicion = idRendicion,
        docType = "RENDICION",
        advanceStage = "",
        rendicionStage = rendicionStage.trim().lowercase(Locale.ROOT),
        sourceRecordId = savedId,
        requesterUid = currentUserId,
        nombreTrabajador = report.workerName.ifBlank { currentUserDisplayName },
        correoTrabajador = cleanWorkerCopy,
        proyecto = report.projectName,
        correoDestino = cleanTo,
        ccEmails = ccEmails.trim(),
        asunto = subject.trim().ifBlank { "[$idRendicion] Rendición de cuentas" },
        resumenJson = resumenJson,
        excelSourceFile = excelFile,
        pdfSourceFiles = validPdfs,
        photoSourceFiles = photoFiles,
      )
      _isMutating.value = false
      onEnqueued(idRendicion, savedId)

      if (!ExpenseDispatchOutbox.isNetworkOnline(appCtx)) {
        _feedbackMessage.value = OFFLINE_DISPATCH_SAVED_NOTICE
        return@launch
      }

      _feedbackMessage.value = "Enviando rendición PDF ($idRendicion) con copia a $cleanWorkerCopy..."
      val sent = ExpenseDispatchOutbox.procesarColaPendiente(appCtx, currentUserId)
      if (sent > 0) {
        _feedbackMessage.value = "Rendición PDF enviada correctamente con copia a $cleanWorkerCopy"
      } else {
        val errMsg = ExpenseDispatchOutbox.items.value
          .firstOrNull { it.idRendicion == idRendicion && it.estado == EmailDispatchStatus.ERROR }
          ?.errorMessage
        if (!errMsg.isNullOrBlank()) {
          _feedbackMessage.value = errMsg
        }
      }
    }
  }

  fun enqueueAdvanceEmail(
    context: Context,
    advance: ExpenseAdvanceRequest,
    stage: String,
    pdfFiles: List<File> = emptyList(),
    excelFile: File? = null,
    toEmail: String,
    ccEmails: String,
    subject: String,
    customMessage: String,
    workerCopyEmail: String,
    onEnqueued: (idRendicion: String) -> Unit = {},
  ) {
    val appCtx = context.applicationContext
    val cleanTo = toEmail.trim().lowercase(Locale.ROOT)
    val cleanWorkerCopy = workerCopyEmail.trim().ifBlank { currentUserEmail }.lowercase(Locale.ROOT)
    if (!cleanTo.contains("@")) {
      _feedbackMessage.value = "Ingresa un correo de destino válido."
      return
    }
    val validPdfs = pdfFiles.filter { it.exists() && it.length() > 0L }
    if (validPdfs.isEmpty() && (excelFile == null || !excelFile.exists() || excelFile.length() <= 0L)) {
      _feedbackMessage.value = "No se encontró el archivo PDF del anticipo."
      return
    }
    viewModelScope.launch {
      _isMutating.value = true
      val idRendicion = generateUniqueDispatchId("ANTICIPO")
      val resumenJson = JSONObject().apply {
        put("amount", advance.amount)
        put("totalAmount", advance.amount)
        put("reason", advance.reason)
        put("workerRut", advance.requesterRut)
        put("workerRole", advance.requesterRole)
        put("customMessage", customMessage.trim())
      }.toString()

      ExpenseDispatchOutbox.enqueue(
        context = appCtx,
        idRendicion = idRendicion,
        docType = "ANTICIPO",
        advanceStage = stage.trim().lowercase(Locale.ROOT),
        rendicionStage = "",
        sourceRecordId = advance.id,
        requesterUid = currentUserId,
        nombreTrabajador = advance.requesterName.ifBlank { currentUserDisplayName },
        correoTrabajador = cleanWorkerCopy,
        proyecto = advance.projectName.ifBlank { "General / Operacional" },
        correoDestino = cleanTo,
        ccEmails = ccEmails.trim(),
        asunto = subject.trim().ifBlank { "[$idRendicion] Solicitud de Anticipo" },
        resumenJson = resumenJson,
        excelSourceFile = excelFile,
        pdfSourceFiles = validPdfs,
        photoSourceFiles = emptyList(),
      )
      _isMutating.value = false
      onEnqueued(idRendicion)

      if (!ExpenseDispatchOutbox.isNetworkOnline(appCtx)) {
        _feedbackMessage.value = OFFLINE_DISPATCH_SAVED_NOTICE
        return@launch
      }

      val destLabel = if (stage.equals("accounting", ignoreCase = true)) "Contabilidad" else "Finanzas"
      _feedbackMessage.value = "Enviando anticipo PDF a $destLabel ($idRendicion) con copia a $cleanWorkerCopy..."
      val sent = ExpenseDispatchOutbox.procesarColaPendiente(appCtx, currentUserId)
      if (sent > 0) {
        _feedbackMessage.value = "Anticipo PDF enviado a $destLabel con copia a $cleanWorkerCopy"
      } else {
        val errMsg = ExpenseDispatchOutbox.items.value
          .firstOrNull { it.idRendicion == idRendicion && it.estado == EmailDispatchStatus.ERROR }
          ?.errorMessage
        if (!errMsg.isNullOrBlank()) {
          _feedbackMessage.value = errMsg
        }
      }
    }
  }

  private fun currentMonthKey(): String =
    SimpleDateFormat("yyyy-MM", Locale.US).format(Date())

  private companion object {
    const val TAG = "ProjectsVM"
    const val STOP_TIMEOUT_MILLIS = 5000L
    const val TWENTY_FOUR_HOURS_MILLIS = 24L * 60L * 60L * 1000L
  }
}
