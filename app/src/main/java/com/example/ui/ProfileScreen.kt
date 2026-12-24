package com.example.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.auth.signOut
import com.example.data.BackupBundle
import com.example.data.BackupRestoreMode
import com.example.data.BackupRestoreSummary
import com.example.BuildConfig
import com.example.location.DeviceCoordinates
import com.example.location.DeviceLocationHelper
import com.example.model.ATTENDANCE_REMINDER_PRESETS
import com.example.model.AdminTier
import com.example.model.AppReleaseInfo
import com.example.model.ApprovalStatus
import com.example.model.AttendanceApprovalRequest
import com.example.model.AttendanceModality
import com.example.model.AttendanceRecord
import com.example.model.AttendanceReminderConfig
import com.example.model.AttendanceWorkType
import com.example.model.BackupRecord
import com.example.model.CalendarDayEntry
import com.example.model.ActivityCodeOverride
import com.example.model.CollaboratorDirectoryEntry
import com.example.model.CollaboratorRole
import com.example.model.CrewMember
import com.example.model.CustomAttendanceActivity
import com.example.model.Project
import com.example.model.ProjectType
import com.example.model.RolePreviewOption
import com.example.model.STANDALONE_BODEGA_PROJECT_ID
import com.example.model.STANDALONE_OFICINA_PROJECT_ID
import com.example.model.WorkerProfile
import com.example.model.WorkspaceCodeCatalog
import com.example.model.approvalNotificationKey
import com.example.model.computeUserMonthlyProfileStats
import com.example.model.currentTodayDateKey
import com.example.model.formatCoordinatesLabel
import com.example.model.formatIsoDateShortDisplay
import com.example.model.isStandaloneAttendanceProjectId
import com.example.model.resolveConciseCargoLabel
import com.example.model.resolveWorkerProfileForIdentity
import com.example.notifications.AttendanceNotificationHelper
import com.example.telegram.TelegramBotClient
import com.example.ui.components.CollaboratorFichaDetailCard
import com.example.ui.components.CreateProjectSheet
import com.example.ui.components.EditSelfCertificationsDialog
import com.example.ui.components.EditWorkerProfileDialog
import com.example.ui.components.ManualDateMillisPickerDialog
import com.example.ui.components.UserAvatar
import com.example.ui.components.WorkerProfileDetailDialog
import com.example.ui.components.formatUtcMillisToIsoDateKey
import com.example.ui.components.isoDateKeyToUtcMillis
import com.example.ui.components.roleVisualColors
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.SafetyAmber
import com.example.ui.theme.SafetyAmberDark
import com.example.ui.theme.ThemeMode
import com.example.update.ApkDownloadState
import com.example.update.ApkUpdateDownloader
import com.example.update.formatApkBytesMb
import com.example.update.readInstalledAppPackageInfo
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.launch

private data class ProfileCalendarPastRequest(
  val dateKey: String,
  val targetEmail: String,
  val targetName: String,
  val targetUserCode: String,
  val project: Project,
  val workType: AttendanceWorkType,
  val customActivityId: String,
  val modality: AttendanceModality,
  val existingRecord: AttendanceRecord?,
  val isModifyMode: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ProfileScreen(
  viewModel: ProjectsViewModel,
  userDisplayName: String,
  userEmail: String,
  userPhotoUrl: String,
  modifier: Modifier = Modifier,
  userId: String = "",
  onOpenTrash: () -> Unit = {},
  onOpenExpenseReports: () -> Unit = {},
) {
  val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
  val allProjects = (projectsState as? UiState.Success)?.data ?: emptyList()
  val trashedProjects by viewModel.trashedProjectsState.collectAsStateWithLifecycle()
  val projectsById = remember(allProjects) { allProjects.associateBy { it.id } }
  val capabilities by viewModel.effectiveCapabilities.collectAsStateWithLifecycle()
  val isAnyAdmin = capabilities.canManageWorkerProfiles
  val workerProfiles by viewModel.workerProfilesState.collectAsStateWithLifecycle()
  val allApprovalRequests by viewModel.allApprovalRequestsState.collectAsStateWithLifecycle()
  val acknowledgedApprovalKeys by viewModel.acknowledgedApprovalKeys.collectAsStateWithLifecycle()
  val collaborators by viewModel.collaboratorDirectory.collectAsStateWithLifecycle()
  val backups by viewModel.backupsState.collectAsStateWithLifecycle()
  val themeMode by viewModel.themeMode.collectAsStateWithLifecycle()
  val lastAutoBackupMillis by viewModel.lastAutoBackupMillis.collectAsStateWithLifecycle()
  val allAttendance by viewModel.allAttendanceState.collectAsStateWithLifecycle()
  val selectedMonth by viewModel.selectedAttendanceMonth.collectAsStateWithLifecycle()
  val overtimePolicy by viewModel.overtimePolicy.collectAsStateWithLifecycle()
  val overtimePolicyByProject by viewModel.overtimePolicyByProject.collectAsStateWithLifecycle()
  val workspaceCodeCatalog by viewModel.workspaceCodeCatalog.collectAsStateWithLifecycle()
  val attendanceMarkingSettings by viewModel.attendanceMarkingSettings.collectAsStateWithLifecycle()
  val attendanceReminderConfig by viewModel.attendanceReminderConfig.collectAsStateWithLifecycle()
  val appReleaseInfo by viewModel.appReleaseInfo.collectAsStateWithLifecycle()
  val dismissedReleaseKey by viewModel.dismissedAppReleaseKey.collectAsStateWithLifecycle()
  val completedReleaseKey by viewModel.completedAppReleaseKey.collectAsStateWithLifecycle()
  val apkDownloadState by ApkUpdateDownloader.state.collectAsStateWithLifecycle()
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
  val savedExpenseReports by viewModel.expenseReportsState.collectAsStateWithLifecycle()
  val userExpenseProfile by viewModel.userExpenseProfileState.collectAsStateWithLifecycle()
  val workspaceExpenseSettings by viewModel.workspaceExpenseSettings.collectAsStateWithLifecycle()
  val expenseAuthorizations by viewModel.expenseAuthorizationsState.collectAsStateWithLifecycle()
  val expenseWallet by viewModel.expenseWalletState.collectAsStateWithLifecycle()
  val expenseAdvances by viewModel.expenseAdvancesState.collectAsStateWithLifecycle()
  val pendingExpenseAuthCount = remember(expenseAuthorizations, expenseAdvances, workspaceExpenseSettings, userEmail) {
    com.example.model.countPendingExpenseTabBadges(
      userEmail = userEmail,
      settings = workspaceExpenseSettings,
      authorizations = expenseAuthorizations,
      advances = expenseAdvances,
    )
  }

  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  var installedAppInfo by remember { mutableStateOf(readInstalledAppPackageInfo(context)) }
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  val snackbarHostState = remember { SnackbarHostState() }

  DisposableEffect(lifecycleOwner, viewModel, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        installedAppInfo = readInstalledAppPackageInfo(context)
        viewModel.syncInstalledAppUpdateStatus(context)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(appReleaseInfo) {
    installedAppInfo = readInstalledAppPackageInfo(context)
    viewModel.syncInstalledAppUpdateStatus(context)
  }

  var hasNotificationPermission by remember {
    mutableStateOf(AttendanceNotificationHelper.hasNotificationPermission(context))
  }
  val notificationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    hasNotificationPermission = granted || AttendanceNotificationHelper.hasNotificationPermission(context)
  }

  var backupToRestore by remember { mutableStateOf<BackupRecord?>(null) }
  var selectedRestoreMode by remember { mutableStateOf(BackupRestoreMode.RESTORE_IN_PLACE) }
  var exportedBackupState by remember { mutableStateOf<Pair<File, BackupRestoreSummary>?>(null) }
  var importedBackupBundle by remember { mutableStateOf<BackupBundle?>(null) }
  var importedRestoreMode by remember { mutableStateOf(BackupRestoreMode.RESTORE_IN_PLACE) }
  var showSignOutConfirm by remember { mutableStateOf(false) }
  var profileFichaExpanded by remember { mutableStateOf(false) }
  var fichasExpanded by remember { mutableStateOf(false) }
  var ajustesExpanded by remember { mutableStateOf(false) }
  var remindersExpanded by remember { mutableStateOf(false) }
  var backupsExpanded by remember { mutableStateOf(false) }
  var releasePublisherExpanded by remember { mutableStateOf(false) }
  var showPublishReleaseDialog by remember { mutableStateOf(false) }
  var showExpenseVisibilityDialog by remember { mutableStateOf(false) }
  var inboxExpanded by remember { mutableStateOf(false) }
  var inboxHistoryExpanded by remember { mutableStateOf(false) }
  var selectedFichaEmail by remember { mutableStateOf<String?>(null) }
  var showEditFichaDialog by remember { mutableStateOf(false) }
  var showEditSelfCertsDialog by remember { mutableStateOf(false) }
  var fichaToEdit by remember { mutableStateOf<WorkerProfile?>(null) }
  var showChangeEmailDialog by remember { mutableStateOf(false) }
  var newEmailInput by remember { mutableStateOf("") }
  var rejectTarget by remember { mutableStateOf<AttendanceApprovalRequest?>(null) }
  var rejectReasonText by remember { mutableStateOf("") }
  var editingBuiltInCodeType by remember { mutableStateOf<AttendanceWorkType?>(null) }
  var editingCustomActivity by remember { mutableStateOf<CustomAttendanceActivity?>(null) }
  var showCreateCustomActivityDialog by remember { mutableStateOf(false) }
  var projectToEditInSettings by remember { mutableStateOf<Project?>(null) }
  var showCreateProjectInSettings by remember { mutableStateOf(false) }
  var calendarPastRequest by remember { mutableStateOf<ProfileCalendarPastRequest?>(null) }

  var currentCoords by remember { mutableStateOf<DeviceCoordinates?>(null) }
  var isLocatingLocation by remember { mutableStateOf(false) }
  var hasLocationPermission by remember {
    mutableStateOf(DeviceLocationHelper.hasLocationPermission(context))
  }
  var isLocationServiceEnabled by remember {
    mutableStateOf(DeviceLocationHelper.isLocationServiceEnabled(context))
  }
  var locationAttemptSeq by remember { mutableIntStateOf(0) }

  val refreshLocationOnly: () -> Unit = {
    if (!isLocatingLocation) {
      scope.launch {
        isLocationServiceEnabled = DeviceLocationHelper.isLocationServiceEnabled(context)
        isLocatingLocation = true
        val coords = DeviceLocationHelper.fetchBestCurrentLocation(context)
        if (coords != null) currentCoords = coords
        isLocationServiceEnabled = DeviceLocationHelper.isLocationServiceEnabled(context)
        isLocatingLocation = false
        locationAttemptSeq += 1
      }
    }
  }

  val locationPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestMultiplePermissions(),
  ) { results ->
    val granted = results.values.any { it } || DeviceLocationHelper.hasLocationPermission(context)
    hasLocationPermission = granted
    isLocationServiceEnabled = DeviceLocationHelper.isLocationServiceEnabled(context)
    if (granted) refreshLocationOnly() else locationAttemptSeq += 1
  }

  val requestOrRefreshLocation: () -> Unit = {
    hasLocationPermission = DeviceLocationHelper.hasLocationPermission(context)
    isLocationServiceEnabled = DeviceLocationHelper.isLocationServiceEnabled(context)
    if (hasLocationPermission) {
      refreshLocationOnly()
    } else {
      locationPermissionLauncher.launch(DeviceLocationHelper.locationPermissions)
    }
  }

  val todayKey = remember { currentTodayDateKey() }

  fun openCalendarRegisterDialog(dateKey: String, targetEmail: String, targetName: String) {
    if (!viewModel.isValidAttendanceActor(workerProfiles)) {
      Toast.makeText(
        context,
        "Tu ficha de personal debe tener correo y código asignado para registrar fechas",
        Toast.LENGTH_LONG,
      ).show()
      return
    }
    val ficha = resolveWorkerProfileForIdentity(workerProfiles, targetEmail)
    val isCorporate = capabilities.isCorporateSolo ||
      (ficha?.resolvedRole == CollaboratorRole.ADMIN && AdminTier.fromRaw(ficha.adminTier) == AdminTier.CORPORATE)
    val isBodeguero = capabilities.isBodegueroSolo
    val isSolo = capabilities.isSoloRestrictedAttendance || isCorporate
    val defaultProj = when {
      isCorporate -> viewModel.standaloneProjectForCurrentUser(true)
      isSolo -> viewModel.standaloneProjectForCurrentUser(false)
      else -> allProjects.firstOrNull { !it.deleted && it.memberEmails.any { m -> m.equals(targetEmail, ignoreCase = true) } }
        ?: allProjects.firstOrNull { !it.deleted }
        ?: viewModel.standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID)
    }
    val defaultWorkType = when {
      isCorporate || defaultProj.id == STANDALONE_OFICINA_PROJECT_ID -> AttendanceWorkType.OFICINA
      isBodeguero || defaultProj.id == STANDALONE_BODEGA_PROJECT_ID -> AttendanceWorkType.BODEGA
      else -> AttendanceWorkType.PROYECTO
    }
    selectedFichaEmail = null
    requestOrRefreshLocation()
    calendarPastRequest = ProfileCalendarPastRequest(
      dateKey = dateKey,
      targetEmail = targetEmail,
      targetName = targetName,
      targetUserCode = ficha?.userCode.orEmpty(),
      project = defaultProj,
      workType = defaultWorkType,
      customActivityId = "",
      modality = AttendanceModality.NORMAL,
      existingRecord = null,
      isModifyMode = false,
    )
  }

  fun openCalendarModifyDialog(day: CalendarDayEntry, targetEmail: String, targetName: String) {
    if (!viewModel.isValidAttendanceActor(workerProfiles)) {
      Toast.makeText(
        context,
        "Tu ficha de personal debe tener correo y código asignado para modificar fechas",
        Toast.LENGTH_LONG,
      ).show()
      return
    }
    val existingRec = day.records.firstOrNull {
      !it.id.startsWith("auto_") &&
        (it.entryTime.isNotBlank() || it.exitTime.isNotBlank() || it.resolvedWorkType == AttendanceWorkType.CASA)
    } ?: return
    val ficha = resolveWorkerProfileForIdentity(workerProfiles, targetEmail)
    val targetProj = projectsById[existingRec.projectId]
      ?: viewModel.resolveProjectForRecordOrRequest(existingRec.projectId, existingRec.adminEmails)
      ?: if (isStandaloneAttendanceProjectId(existingRec.projectId)) {
        viewModel.standaloneScheduleTarget(existingRec.projectId)
      } else null
      ?: viewModel.standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID)
    selectedFichaEmail = null
    requestOrRefreshLocation()
    calendarPastRequest = ProfileCalendarPastRequest(
      dateKey = day.dateKey,
      targetEmail = targetEmail,
      targetName = targetName,
      targetUserCode = ficha?.userCode.orEmpty(),
      project = targetProj,
      workType = existingRec.resolvedWorkType,
      customActivityId = existingRec.customActivityId,
      modality = existingRec.resolvedModality,
      existingRecord = existingRec,
      isModifyMode = true,
    )
  }

  val saveBackupJsonLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/json"),
  ) { uri ->
    val file = exportedBackupState?.first
    if (uri != null && file != null && file.exists()) {
      runCatching {
        context.contentResolver.openOutputStream(uri)?.use { out ->
          file.inputStream().use { input -> input.copyTo(out) }
        }
      }.onSuccess {
        Toast.makeText(context, "Respaldo guardado en el dispositivo", Toast.LENGTH_SHORT).show()
      }.onFailure {
        Toast.makeText(context, "No se pudo guardar el respaldo", Toast.LENGTH_SHORT).show()
      }
    }
  }

  val importBackupJsonLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    runCatching {
      context.contentResolver.openInputStream(uri)?.use { input ->
        input.bufferedReader(Charsets.UTF_8).readText()
      } ?: error("No se pudo leer el archivo seleccionado")
    }.onSuccess { rawJson ->
      viewModel.parseBackupJsonForPreview(rawJson)
        .onSuccess { bundle ->
          importedRestoreMode = BackupRestoreMode.RESTORE_IN_PLACE
          importedBackupBundle = bundle
        }
        .onFailure { err ->
          scope.launch {
            snackbarHostState.showSnackbar(err.localizedMessage ?: "Archivo de respaldo inválido")
          }
        }
    }.onFailure { err ->
      scope.launch {
        snackbarHostState.showSnackbar(err.localizedMessage ?: "No se pudo abrir el archivo")
      }
    }
  }

  val cleanUserEmail = remember(userEmail) { userEmail.trim().lowercase(Locale.ROOT) }

  val visibleFichas = remember(workerProfiles, cleanUserEmail, userDisplayName, userPhotoUrl, allProjects, capabilities.activePreview) {
    val base = workerProfiles
    val hasSelf = base.any { it.normalizedEmail == cleanUserEmail }
    val withSelfFallback = if (hasSelf || cleanUserEmail.isBlank()) {
      base
    } else {
      val selfRole = capabilities.activePreview?.simulatedRole ?: when {
        allProjects.any { it.isAdmin(cleanUserEmail, userId) } -> CollaboratorRole.ADMIN
        allProjects.any { it.isSupervisor(cleanUserEmail) } -> CollaboratorRole.SUPERVISOR
        allProjects.any { it.isBodeguero(cleanUserEmail) } -> CollaboratorRole.BODEGUERO
        allProjects.any { it.canEdit(cleanUserEmail, userId) } -> CollaboratorRole.EDITOR
        else -> CollaboratorRole.VIEWER
      }
      listOf(
        WorkerProfile(
          id = "",
          email = cleanUserEmail,
          displayName = userDisplayName.ifBlank { cleanUserEmail.substringBefore("@") },
          photoUrl = userPhotoUrl,
          role = selfRole.name,
        )
      ) + base
    }
    withSelfFallback.sortedWith(
      compareByDescending<WorkerProfile> { it.normalizedEmail == cleanUserEmail }
        .thenBy { it.bestDisplayName().lowercase(Locale.ROOT) }
    )
  }

  val selectedFichaProfile = remember(selectedFichaEmail, visibleFichas, collaborators) {
    val key = selectedFichaEmail ?: return@remember null
    visibleFichas.firstOrNull { it.normalizedEmail == key }
      ?: collaborators.firstOrNull { it.email.equals(key, ignoreCase = true) }?.let { entry ->
        val highestRole = when {
          entry.projectAssignments.any { it.second.isAdminRole } -> CollaboratorRole.ADMIN
          entry.projectAssignments.any { it.second == CollaboratorRole.SUPERVISOR } -> CollaboratorRole.SUPERVISOR
          entry.projectAssignments.any { it.second == CollaboratorRole.BODEGUERO } -> CollaboratorRole.BODEGUERO
          entry.projectAssignments.any { it.second == CollaboratorRole.EDITOR } -> CollaboratorRole.EDITOR
          else -> CollaboratorRole.VIEWER
        }
        WorkerProfile(
          email = entry.email.lowercase(Locale.ROOT),
          displayName = entry.displayName.ifBlank { entry.email.substringBefore("@") },
          photoUrl = entry.photoUrl,
          role = highestRole.name,
        )
      }
  }

  val mySelfFicha = remember(visibleFichas, cleanUserEmail) {
    visibleFichas.firstOrNull { it.normalizedEmail == cleanUserEmail }
  }

  val otherFichas = remember(visibleFichas, cleanUserEmail) {
    visibleFichas.filterNot { it.normalizedEmail == cleanUserEmail }
  }

  val pendingApprovalQueue by viewModel.pendingApprovalQueue.collectAsStateWithLifecycle()
  val queuedApprovalKeys = remember(pendingApprovalQueue) {
    pendingApprovalQueue.map { "${it.projectId}_${it.requestId}" }.toSet()
  }

  val inboxPendingRequests = remember(
    allApprovalRequests,
    projectsById,
    capabilities.activePreview,
    capabilities.canApproveSupervisorInbox,
    cleanUserEmail,
    userId,
    queuedApprovalKeys,
  ) {
    if (!capabilities.canApproveSupervisorInbox) emptyList()
    else allApprovalRequests.filter { req ->
      "${req.projectId}_${req.id}" !in queuedApprovalKeys &&
        run {
          val proj = viewModel.resolveProjectForRecordOrRequest(req.projectId, req.adminEmails)
            ?: return@run false
          val managesInbox = viewModel.effectiveIsApproverAdmin(proj, capabilities.activePreview)
          managesInbox && req.isPending
        }
    }.sortedByDescending { it.requestedAtMillis }
  }

  val inboxHistoryRequests = remember(
    allApprovalRequests,
    projectsById,
    capabilities.activePreview,
    capabilities.canApproveSupervisorInbox,
    cleanUserEmail,
    userId,
  ) {
    if (!capabilities.canApproveSupervisorInbox) emptyList()
    else allApprovalRequests.filter { req ->
      val proj = viewModel.resolveProjectForRecordOrRequest(req.projectId, req.adminEmails)
        ?: return@filter false
      val managesInbox = viewModel.effectiveIsApproverAdmin(proj, capabilities.activePreview)
      managesInbox && !req.isPending
    }.sortedByDescending { it.resolvedAtMillis.coerceAtLeast(it.requestedAtMillis) }
  }

  val mySubmittedRequests = remember(allApprovalRequests, cleanUserEmail) {
    if (cleanUserEmail.isBlank()) emptyList()
    else allApprovalRequests.filter { it.requesterEmail.equals(cleanUserEmail, ignoreCase = true) }
      .sortedByDescending { it.resolvedAtMillis.coerceAtLeast(it.requestedAtMillis) }
      .take(25)
  }

  val unreadMyConfirmations = remember(mySubmittedRequests, acknowledgedApprovalKeys) {
    mySubmittedRequests.filter { req ->
      req.resolvedStatus != ApprovalStatus.PENDING &&
        approvalNotificationKey(req) !in acknowledgedApprovalKeys
    }
  }

  val myMonthlyStats = remember(
    allAttendance,
    selectedMonth,
    userId,
    userEmail,
    userDisplayName,
    mySelfFicha,
    overtimePolicy,
    overtimePolicyByProject,
    allProjects,
    workerProfiles,
  ) {
    computeUserMonthlyProfileStats(
      allRecords = allAttendance,
      monthKey = selectedMonth,
      targetUserId = userId,
      targetUserEmail = userEmail,
      targetDisplayName = mySelfFicha?.displayName?.ifBlank { userDisplayName } ?: userDisplayName,
      defaultPolicy = overtimePolicy,
      policyByProject = overtimePolicyByProject,
      projects = allProjects,
      workerProfiles = workerProfiles,
    )
  }

  LaunchedEffect(feedback) {
    val msg = feedback ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearFeedback()
  }

  Scaffold(
    modifier = modifier,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "Perfil",
              style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            if (capabilities.isPlatinumEffective) {
              Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(999.dp),
              ) {
                Text(
                  text = "Respaldos 24h",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      LazyColumn(
        modifier = Modifier
          .widthIn(max = 760.dp)
          .fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // 0A. Notification permission / Unread confirmation alerts
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !hasNotificationPermission) {
          item {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
              shape = RoundedCornerShape(16.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.NotificationsActive,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = "Activar notificaciones",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  modifier = Modifier.weight(1f),
                )
                TextButton(
                  onClick = { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                ) {
                  Text("Activar")
                }
              }
            }
          }
        }

        val currentUpdate = appReleaseInfo?.takeIf {
          it.shouldShowPrompt(
            installedVersionCode = installedAppInfo.versionCode,
            installedVersionName = installedAppInfo.versionName,
            completedReleaseKey = completedReleaseKey,
            dismissedReleaseKey = dismissedReleaseKey,
            ignoreDismissed = true,
          )
        }
        if (currentUpdate != null) {
          item {
            AppUpdateAvailableCard(
              release = currentUpdate,
              installedVersionName = installedAppInfo.versionName,
              installedVersionCode = installedAppInfo.versionCode,
              downloadState = apkDownloadState,
              onDownload = {
                viewModel.noteUpdateInstallInitiated(context, currentUpdate)
                ApkUpdateDownloader.startDownload(
                  context = context,
                  url = currentUpdate.apkDownloadUrl,
                  versionName = currentUpdate.latestVersionName,
                  releaseKey = currentUpdate.releaseKey(),
                )
              },
              onInstallApk = { file ->
                viewModel.noteUpdateInstallInitiated(context, currentUpdate)
                ApkUpdateDownloader.installApk(context, file)
              },
              onOpenDownloads = {
                viewModel.noteUpdateInstallInitiated(context, currentUpdate)
                ApkUpdateDownloader.openDownloads(context)
              },
              onOpenFallbackLink = {
                viewModel.noteUpdateInstallInitiated(context, currentUpdate)
                ApkUpdateDownloader.openInBrowser(context, currentUpdate.apkDownloadUrl)
              },
              onMarkInstalled = {
                viewModel.markAppReleaseCompleted(currentUpdate)
              },
            )
          }
        }

        if (unreadMyConfirmations.isNotEmpty()) {
          item {
            ProfileUnreadConfirmationsCard(
              confirmations = unreadMyConfirmations,
              onDismissAll = {
                viewModel.acknowledgeApprovalNotifications(
                  unreadMyConfirmations.map(::approvalNotificationKey),
                )
              },
            )
          }
        }

        // 0B. Bandeja de Solicitudes PROMOVIDA PRIMERO solo si hay solicitudes pendientes por aprobar
        val hasInboxContent = capabilities.canApproveSupervisorInbox ||
          capabilities.effectiveAdminTier == AdminTier.CORPORATE ||
          mySubmittedRequests.isNotEmpty()
        val hasPendingApprovals = inboxPendingRequests.isNotEmpty() || pendingApprovalQueue.isNotEmpty()

        if (hasInboxContent && hasPendingApprovals) {
          item {
            ApprovalInboxCard(
              pendingRequests = inboxPendingRequests,
              historyRequests = inboxHistoryRequests,
              mySubmittedRequests = mySubmittedRequests,
              canManageInbox = capabilities.canApproveSupervisorInbox,
              isCorporateAdminOnly = capabilities.effectiveAdminTier == AdminTier.CORPORATE,
              isAdminForProject = { projId ->
                val proj = viewModel.resolveProjectForRecordOrRequest(projId)
                proj != null && viewModel.effectiveIsApproverAdmin(proj, capabilities.activePreview)
              },
              todayDateKey = todayKey,
              offlineQueuedCount = pendingApprovalQueue.size,
              expanded = inboxExpanded,
              onToggleExpanded = { inboxExpanded = !inboxExpanded },
              historyExpanded = inboxHistoryExpanded,
              onToggleHistory = { inboxHistoryExpanded = !inboxHistoryExpanded },
              showLocationSummary = capabilities.isNonCorporateAdmin,
              isMutating = isMutating,
              onApprove = { viewModel.approveAttendanceRequest(it) },
              onReject = { req ->
                rejectReasonText = ""
                rejectTarget = req
              },
            )
          }
        }

        // 1. Ficha / Perfil unificado del usuario (clic para abrir ficha; sin los 3 botones repetidos)
        item {
          val resolvedSelf = mySelfFicha ?: WorkerProfile(
            email = cleanUserEmail,
            displayName = userDisplayName.ifBlank { cleanUserEmail.substringBefore("@") },
            photoUrl = userPhotoUrl,
            role = (capabilities.activePreview?.simulatedRole ?: CollaboratorRole.VIEWER).name,
            adminTier = (capabilities.effectiveAdminTier ?: AdminTier.NORMAL).name,
          )
          val selfAssignments = remember(allProjects, cleanUserEmail) {
            allProjects
              .filter { !it.deleted && it.memberEmails.any { m -> m.equals(cleanUserEmail, ignoreCase = true) } }
              .map { proj -> proj to proj.roleForEmail(cleanUserEmail) }
          }
          val selfCollabPhoto = collaborators.firstOrNull {
            it.email.equals(cleanUserEmail, ignoreCase = true)
          }?.photoUrl.orEmpty()
          SelfProfileFichaCard(
            profile = resolvedSelf,
            userDisplayName = userDisplayName,
            userEmail = userEmail,
            googlePhotoFallback = userPhotoUrl.ifBlank { selfCollabPhoto },
            conciseCargo = resolveConciseCargoLabel(cleanUserEmail, selfAssignments, workerProfiles),
            adminTier = capabilities.effectiveAdminTier ?: AdminTier.NORMAL,
            projectAssignments = selfAssignments,
            monthlyStats = myMonthlyStats,
            monthTitle = formatProfileMonthTitle(selectedMonth),
            fichaLaboralExpanded = profileFichaExpanded,
            onToggleFichaLaboral = { profileFichaExpanded = !profileFichaExpanded },
            onPrevMonth = { viewModel.shiftAttendanceMonth(-1) },
            onNextMonth = { viewModel.shiftAttendanceMonth(1) },
            onOpenDetailFicha = { selectedFichaEmail = cleanUserEmail },
            workerProfiles = workerProfiles,
            allProjects = allProjects,
            todayKey = todayKey,
            showLocationSummary = capabilities.isNonCorporateAdmin,
            onRegisterHoursForDate = { dk ->
              openCalendarRegisterDialog(dk, cleanUserEmail, resolvedSelf.bestDisplayName())
            },
            onModifyDateHours = { day ->
              openCalendarModifyDialog(day, cleanUserEmail, resolvedSelf.bestDisplayName())
            },
          )
        }

        // 1b. Rendición de Gastos – Billetera y Documentos (siempre visible para Finanzas/Contabilidad o cuando esté activo)
        if (workspaceExpenseSettings.canAccessExpenseModuleFor(cleanUserEmail)) {
          item {
            Card(
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
              modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onOpenExpenseReports)
                .testTag("profile_expense_reports_card"),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.size(42.dp),
                  ) {
                    Box(contentAlignment = Alignment.Center) {
                      Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                      )
                    }
                  }
                  Column(modifier = Modifier.weight(1f)) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Text(
                        text = "Billetera y Rendición de Gastos",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                      )
                      if (pendingExpenseAuthCount > 0) {
                        Surface(
                          shape = RoundedCornerShape(999.dp),
                          color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                          Text(
                            text = "$pendingExpenseAuthCount pend.",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                          )
                        }
                      }
                    }
                    val summaryParts = listOfNotNull(
                      "Saldo ${com.example.model.formatClpCurrency(expenseWallet.balanceClp)}",
                      "${savedExpenseReports.size} rendición(es)",
                      if (userExpenseProfile.hasSignature) "Con firma" else "Sin firma",
                    )
                    Text(
                      text = summaryParts.joinToString(" · "),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                FilledTonalButton(
                  onClick = onOpenExpenseReports,
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("profile_open_expense_reports_button"),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(8.dp))
                  Text("Abrir Billetera y Gastos")
                }
              }
            }
          }
        }

        // 2. Bandeja de Solicitudes en posición normal (cuando no hay pendientes)
        if (hasInboxContent && !hasPendingApprovals) {
          item {
            ApprovalInboxCard(
              pendingRequests = inboxPendingRequests,
              historyRequests = inboxHistoryRequests,
              mySubmittedRequests = mySubmittedRequests,
              canManageInbox = capabilities.canApproveSupervisorInbox,
              isCorporateAdminOnly = capabilities.effectiveAdminTier == AdminTier.CORPORATE,
              isAdminForProject = { projId ->
                val proj = viewModel.resolveProjectForRecordOrRequest(projId)
                proj != null && viewModel.effectiveIsApproverAdmin(proj, capabilities.activePreview)
              },
              todayDateKey = todayKey,
              offlineQueuedCount = pendingApprovalQueue.size,
              expanded = inboxExpanded,
              onToggleExpanded = { inboxExpanded = !inboxExpanded },
              historyExpanded = inboxHistoryExpanded,
              onToggleHistory = { inboxHistoryExpanded = !inboxHistoryExpanded },
              showLocationSummary = capabilities.isNonCorporateAdmin,
              isMutating = isMutating,
              onApprove = { viewModel.approveAttendanceRequest(it) },
              onReject = { req ->
                rejectReasonText = ""
                rejectTarget = req
              },
            )
          }
        }

        // 3. Fichas de Colaboradores (Plegado por defecto para Administrativos Platinum y Gold)
        if (isAnyAdmin) {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(20.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable { fichasExpanded = !fichasExpanded }
                    .testTag("toggle_fichas_colaboradores_card"),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Badge,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                  )
                  Text(
                    text = "Fichas (${otherFichas.size})",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  Icon(
                    imageVector = if (fichasExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (fichasExpanded) "Plegar fichas de colaboradores" else "Desplegar fichas de colaboradores",
                  )
                }

                AnimatedVisibility(visible = fichasExpanded) {
                  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    FilledTonalButton(
                      onClick = {
                        fichaToEdit = null
                        showEditFichaDialog = true
                      },
                      modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("new_worker_profile_button"),
                    ) {
                      Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("Nueva ficha")
                    }
                    if (otherFichas.isEmpty()) {
                      Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                      ) {
                        Text(
                          text = "Sin fichas registradas.",
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.padding(14.dp),
                        )
                      }
                    } else {
                      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        otherFichas.forEach { ficha ->
                          val collabPhoto = collaborators.firstOrNull {
                            it.email.equals(ficha.normalizedEmail, ignoreCase = true)
                          }?.photoUrl.orEmpty()
                          val fichaProjects = allProjects
                            .filter { !it.deleted && it.memberEmails.any { m -> m.equals(ficha.normalizedEmail, ignoreCase = true) } }
                            .map { proj -> proj to proj.roleForEmail(ficha.normalizedEmail) }
                          CollaboratorFichaDetailCard(
                            profile = ficha,
                            participatedProjects = fichaProjects,
                            googlePhotoFallback = collabPhoto,
                            onClick = { selectedFichaEmail = ficha.normalizedEmail },
                          )
                        }
                      }
                    }
                  }
                }
              }
            }
          }
        }

        // 4. Colaboradores en tus proyectos (Grid 3 columnas de tarjetas 3x4 · tocable para TODOS los perfiles)
        item {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Group,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "Equipo (${collaborators.size})",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
          }
        }

        if (collaborators.isEmpty()) {
          item {
            Surface(
              color = MaterialTheme.colorScheme.surface,
              shape = RoundedCornerShape(16.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Text(
                text = "Sin colaboradores registrados.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(16.dp),
              )
            }
          }
        } else {
          items(
            items = collaborators.chunked(3),
            key = { row -> "collab_row_${row.joinToString("_") { it.email }}" },
          ) { rowEntries ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              rowEntries.forEach { entry ->
                val isSelfEntry = entry.email.equals(userEmail, ignoreCase = true)
                val fichaMatch = workerProfiles.firstOrNull {
                  it.normalizedEmail.equals(entry.email, ignoreCase = true)
                }
                val resolvedPhoto = fichaMatch?.photoUrl?.ifBlank { entry.photoUrl } ?: entry.photoUrl
                val resolvedName = fichaMatch?.bestDisplayName()?.ifBlank { entry.displayName }
                  ?: entry.displayName.ifBlank { entry.email.substringBefore("@") }
                val conciseCargo = resolveConciseCargoLabel(
                  email = entry.email,
                  projectAssignments = entry.projectAssignments,
                  workerProfiles = workerProfiles,
                )
                CollaboratorGridTile3x4(
                  email = entry.email,
                  displayName = resolvedName,
                  photoUrl = resolvedPhoto,
                  conciseCargo = conciseCargo,
                  isSelf = isSelfEntry,
                  onClick = { selectedFichaEmail = entry.email.lowercase(Locale.ROOT) },
                  modifier = Modifier.weight(1f),
                )
              }
              repeat((3 - rowEntries.size).coerceAtLeast(0)) {
                Spacer(modifier = Modifier.weight(1f))
              }
            }
          }
        }

        // 5. Ajustes · Códigos y Proyectos (Platinum & Gold)
        if (isAnyAdmin) {
          item {
            SettingsCodesAndProjectsCard(
              expanded = ajustesExpanded,
              codeCatalog = workspaceCodeCatalog,
              projects = allProjects,
              trashedProjectsCount = trashedProjects.size,
              canCreateProjects = capabilities.isPlatinumEffective,
              isMutating = isMutating,
              onToggle = { ajustesExpanded = !ajustesExpanded },
              onEditBuiltInCode = { editingBuiltInCodeType = it },
              onAddCustomActivity = { showCreateCustomActivityDialog = true },
              onEditCustomActivity = { editingCustomActivity = it },
              onDeleteCustomActivity = { target ->
                val next = workspaceCodeCatalog.copy(
                  customActivities = workspaceCodeCatalog.customActivities.filterNot { it.id == target.id }
                )
                viewModel.saveWorkspaceCodeCatalog(next)
              },
              onEditProject = { projectToEditInSettings = it },
              onCreateProject = { showCreateProjectInSettings = true },
              onOpenTrash = onOpenTrash,
            )
          }
        }

        // 5b. Notificaciones de jornada (frecuencia configurable y silencio por proyecto)
        item {
          AttendanceReminderSettingsCard(
            expanded = remindersExpanded,
            config = attendanceReminderConfig,
            projects = allProjects,
            userEmail = cleanUserEmail,
            hasNotificationPermission = hasNotificationPermission,
            onRequestPermission = {
              if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
              }
            },
            onToggle = { remindersExpanded = !remindersExpanded },
            onSave = { nextConfig ->
              viewModel.saveAttendanceReminderConfig(context, nextConfig)
            },
          )
        }

        // 6. Copias de respaldo y recuperación (exclusivo Administrativo Platinum, plegable y cerrado por defecto)
        if (capabilities.isPlatinumEffective) {
          item {
            BackupRecoveryExpandableCard(
              backups = backups,
              lastAutoBackupMillis = lastAutoBackupMillis,
              expanded = backupsExpanded,
              isMutating = isMutating,
              onToggle = { backupsExpanded = !backupsExpanded },
              onCreateBackup = { viewModel.createManualBackup() },
              onExportJson = {
                viewModel.exportBackupJsonToCache(context) { file, summary ->
                  exportedBackupState = file to summary
                }
              },
              onImportJson = {
                importBackupJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
              },
              onRestoreCloudBackup = { backup ->
                selectedRestoreMode = BackupRestoreMode.RESTORE_IN_PLACE
                backupToRestore = backup
              },
              onExportCloudBackup = { backup ->
                viewModel.exportBackupJsonToCache(context, backupId = backup.id) { file, summary ->
                  exportedBackupState = file to summary
                }
              },
              onDeleteCloudBackup = { backup ->
                viewModel.deleteBackup(backup.id)
              },
            )
          }
        }

        // 6B. Publicación de actualizaciones APK (exclusivo Administrativo Platinum)
        if (capabilities.isPlatinumEffective) {
          item {
            AppReleasePublisherCard(
              currentRelease = appReleaseInfo,
              installedVersionCode = installedAppInfo.versionCode,
              installedVersionName = installedAppInfo.versionName,
              expanded = releasePublisherExpanded,
              telegramConfigured = TelegramBotClient.isConfigured(),
              isMutating = isMutating,
              onToggle = { releasePublisherExpanded = !releasePublisherExpanded },
              onOpenPublishDialog = { showPublishReleaseDialog = true },
              onToggleNotificationsEnabled = { enabled ->
                viewModel.setAppReleaseNotificationsEnabled(enabled)
              },
              onTestDownload = { url ->
                runCatching {
                  val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url.trim())).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                  }
                  context.startActivity(intent)
                }.onFailure {
                  Toast.makeText(context, "No se pudo abrir el enlace de descarga", Toast.LENGTH_SHORT).show()
                }
              },
            )
          }

          // 6C. Visibilidad de Rendición de Gastos (exclusivo Administrativo Platinum)
          item {
            ExpenseVisibilitySettingsCard(
              settings = workspaceExpenseSettings,
              isMutating = isMutating,
              onOpenConfigure = { showExpenseVisibilityDialog = true },
            )
          }
        }

        // 7. Apariencia (Claro / Oscuro)
        item {
          Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text(
                text = "Apariencia (Claro / Oscuro)",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              )
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ThemeMode.entries.forEachIndexed { index, mode ->
                  val icon = when (mode) {
                    ThemeMode.SYSTEM -> Icons.Rounded.PhoneAndroid
                    ThemeMode.LIGHT -> Icons.Rounded.LightMode
                    ThemeMode.DARK -> Icons.Rounded.DarkMode
                  }
                  SegmentedButton(
                    selected = themeMode == mode,
                    onClick = { viewModel.setThemeMode(mode) },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = ThemeMode.entries.size),
                    icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("theme_mode_${mode.name}"),
                  ) {
                    Text(mode.label)
                  }
                }
              }
            }
          }
        }

        // 8. Rotación de Roles (Platinum) — abajo justo encima de Cerrar sesión
        if (capabilities.canRotateRoles) {
          item {
            RoleRotationCard(
              activePreview = capabilities.activePreview,
              onSelectPreview = { viewModel.setRolePreview(it) },
            )
          }
        }

        // 9. Cerrar sesión — al final de todo
        item {
          Spacer(modifier = Modifier.height(4.dp))
          OutlinedButton(
            onClick = { showSignOutConfirm = true },
            modifier = Modifier
              .fillMaxWidth()
              .height(50.dp)
              .testTag("profile_sign_out_button"),
            shape = RoundedCornerShape(14.dp),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.Logout,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.error,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Cerrar sesión", color = MaterialTheme.colorScheme.error)
          }
          Spacer(modifier = Modifier.height(16.dp))
        }
      }
    }
  }

  if (showPublishReleaseDialog) {
    PublishAppReleaseDialog(
      currentRelease = appReleaseInfo,
      installedVersionCode = installedAppInfo.versionCode,
      isMutating = isMutating,
      onDismiss = { showPublishReleaseDialog = false },
      onPublish = { code, name, url, notes, mandatory, notifyTelegram, markSelfInstalled ->
        viewModel.publishAppRelease(
          versionCode = code,
          versionName = name,
          apkDownloadUrl = url,
          releaseNotes = notes,
          mandatory = mandatory,
          notifyTelegram = notifyTelegram,
          markSelfInstalled = markSelfInstalled,
          onSuccess = { showPublishReleaseDialog = false },
        )
      },
    )
  }

  if (showExpenseVisibilityDialog && capabilities.isPlatinumEffective) {
    ExpenseVisibilitySettingsDialog(
      initialSettings = workspaceExpenseSettings,
      workerProfiles = workerProfiles,
      collaborators = collaborators,
      isMutating = isMutating,
      onDismiss = { showExpenseVisibilityDialog = false },
      onSave = { nextSettings ->
        viewModel.saveWorkspaceExpenseVisibilitySettings(
          visibilitySettings = nextSettings,
          onSuccess = { showExpenseVisibilityDialog = false },
        )
      },
    )
  }

  backupToRestore?.let { backup ->
    AlertDialog(
      onDismissRequest = { backupToRestore = null },
      title = { Text("Recuperar respaldo en la nube") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "${backup.projectCount} proyectos · ${backup.taskCount} turbinas/palas desde \"${backup.label}\". También recupera asistencias, cuadrillas, horarios y fichas incluidas.",
            style = MaterialTheme.typography.bodySmall,
          )
          BackupRestoreModeSelector(
            selected = selectedRestoreMode,
            onSelect = { selectedRestoreMode = it },
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.restoreBackup(backup.id, selectedRestoreMode)
            backupToRestore = null
          },
          modifier = Modifier.testTag("confirm_restore_cloud_backup"),
        ) {
          Text("Recuperar")
        }
      },
      dismissButton = {
        TextButton(onClick = { backupToRestore = null }) {
          Text("Cancelar")
        }
      },
    )
  }

  exportedBackupState?.let { (file, summary) ->
    AlertDialog(
      onDismissRequest = { exportedBackupState = null },
      title = { Text("Respaldo portátil listo (.json)") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Archivo ${file.name} con ${summary.projectCount} proyectos, ${summary.taskCount} turbinas/palas, ${summary.attendanceCount} asistencias, ${summary.crewCount} cuadrillas y ${summary.workerProfileCount} fichas.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = {
              runCatching {
                val uri = FileProvider.getUriForFile(
                  context,
                  "${context.packageName}.fileprovider",
                  file,
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                  type = "application/json"
                  putExtra(Intent.EXTRA_STREAM, uri)
                  putExtra(Intent.EXTRA_SUBJECT, file.name)
                  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Compartir respaldo JSON"))
              }.onFailure {
                Toast.makeText(context, "No se pudo compartir el archivo", Toast.LENGTH_SHORT).show()
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("share_backup_json_button"),
          ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Compartir respaldo (.json)")
          }
          OutlinedButton(
            onClick = { saveBackupJsonLauncher.launch(file.name) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("save_backup_json_button"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Guardar en descargas / Drive")
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { exportedBackupState = null }) {
          Text("Cerrar")
        }
      },
    )
  }

  importedBackupBundle?.let { bundle ->
    val summary = remember(bundle) { bundle.summary() }
    val dateLabel = remember(bundle.exportedAtMillis) {
      if (bundle.exportedAtMillis > 0L) formatBackupDate(bundle.exportedAtMillis) else "Fecha desconocida"
    }
    AlertDialog(
      onDismissRequest = { importedBackupBundle = null },
      title = { Text("Recuperar desde archivo") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Respaldo del $dateLabel${if (bundle.exportedByEmail.isNotBlank()) " (${bundle.exportedByEmail})" else ""}:",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
          )
          Text(
            text = "${summary.projectCount} proyectos · ${summary.taskCount} turbinas/palas · ${summary.attendanceCount} asistencias · ${summary.crewCount} cuadrillas · ${summary.workerProfileCount} fichas",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
          if (bundle.projects.isNotEmpty()) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              shape = RoundedCornerShape(12.dp),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                bundle.projects.take(4).forEach { p ->
                  Text(
                    text = "• ${if (p.code.isNotBlank()) "${p.code} · " else ""}${p.name} (${p.tasks.size} elem.)",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                if (bundle.projects.size > 4) {
                  Text(
                    text = "...y ${bundle.projects.size - 4} proyectos más",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
          BackupRestoreModeSelector(
            selected = importedRestoreMode,
            onSelect = { importedRestoreMode = it },
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.restoreBackupBundle(bundle, importedRestoreMode) {
              importedBackupBundle = null
            }
          },
          enabled = !isMutating,
          modifier = Modifier.testTag("confirm_import_backup_button"),
        ) {
          Text(if (isMutating) "Recuperando..." else "Recuperar ahora")
        }
      },
      dismissButton = {
        TextButton(onClick = { importedBackupBundle = null }) {
          Text("Cancelar")
        }
      },
    )
  }

  if (showSignOutConfirm) {
    AlertDialog(
      onDismissRequest = { showSignOutConfirm = false },
      title = { Text("Cerrar sesión") },
      text = { Text("Tu progreso y respaldos permanecerán seguros en tu cuenta Google.") },
      confirmButton = {
        TextButton(
          onClick = {
            showSignOutConfirm = false
            signOut(credentialManager, scope)
          },
        ) {
          Text("Cerrar sesión")
        }
      },
      dismissButton = {
        TextButton(onClick = { showSignOutConfirm = false }) {
          Text("Cancelar")
        }
      },
    )
  }

  selectedFichaProfile?.let { detailProfile ->
    val isSelfProfile = detailProfile.normalizedEmail == cleanUserEmail
    val collabPhoto = collaborators.firstOrNull {
      it.email.equals(detailProfile.normalizedEmail, ignoreCase = true)
    }?.photoUrl.orEmpty()
    WorkerProfileDetailDialog(
      profile = detailProfile,
      allProjects = allProjects,
      allAttendance = allAttendance,
      allWorkerProfiles = workerProfiles,
      selectedMonth = selectedMonth,
      monthTitle = formatProfileMonthTitle(selectedMonth),
      overtimePolicy = overtimePolicy,
      overtimePolicyByProject = overtimePolicyByProject,
      isAnyAdmin = isAnyAdmin,
      isSelf = isSelfProfile,
      showMonthlyStats = isSelfProfile || isAnyAdmin,
      showLocationSummary = capabilities.isNonCorporateAdmin,
      googlePhotoFallback = if (isSelfProfile) userPhotoUrl.ifBlank { collabPhoto } else collabPhoto,
      isMutating = isMutating,
      onPrevMonth = { viewModel.shiftAttendanceMonth(-1) },
      onNextMonth = { viewModel.shiftAttendanceMonth(1) },
      onUpdatePhoto = { newDataUri ->
        if (isSelfProfile && (!isAnyAdmin || detailProfile.id.isBlank())) {
          viewModel.updateMyProfilePhoto(newDataUri)
        } else {
          viewModel.saveWorkerProfile(detailProfile.copy(photoUrl = newDataUri))
        }
      },
      onRequestChangeEmail = if (isSelfProfile && capabilities.isPlatinumEffective) {
        {
          selectedFichaEmail = null
          newEmailInput = ""
          showChangeEmailDialog = true
        }
      } else null,
      onEdit = {
        fichaToEdit = detailProfile
        showEditFichaDialog = true
      },
      onEditSelfCertifications = if (isSelfProfile && !isAnyAdmin) {
        { showEditSelfCertsDialog = true }
      } else null,
      onDelete = {
        viewModel.deleteWorkerProfile(detailProfile)
        selectedFichaEmail = null
      },
      onDismiss = { selectedFichaEmail = null },
      onRegisterHoursForDate = { dk ->
        openCalendarRegisterDialog(dk, detailProfile.normalizedEmail, detailProfile.bestDisplayName())
      },
      onModifyDateHours = { day ->
        openCalendarModifyDialog(day, detailProfile.normalizedEmail, detailProfile.bestDisplayName())
      },
    )
  }

  if (showEditSelfCertsDialog) {
    EditSelfCertificationsDialog(
      initialProfile = mySelfFicha ?: selectedFichaProfile?.takeIf { it.normalizedEmail == cleanUserEmail },
      isSaving = isMutating,
      onSave = { irataLevel, irataDate, gwoCert, gwoDate, driverLic ->
        viewModel.updateMyCertificationsAndLicense(
          irataLevel = irataLevel,
          irataRenewalDate = irataDate,
          gwoCert = gwoCert,
          gwoRenewalDate = gwoDate,
          driverLicense = driverLic,
        ) {
          showEditSelfCertsDialog = false
        }
      },
      onDismiss = { showEditSelfCertsDialog = false },
    )
  }

  if (showEditFichaDialog && isAnyAdmin) {
    val activeAdminProjects = remember(allProjects, userEmail, userId) {
      allProjects.filter { it.isAdmin(userEmail, userId) }
    }
    EditWorkerProfileDialog(
      initialProfile = fichaToEdit,
      collaborators = collaborators,
      existingFichas = workerProfiles,
      activeAdminProjects = activeAdminProjects,
      signedInUserEmail = userEmail,
      signedInUserPhotoUrl = userPhotoUrl,
      canEditAttendanceApprover = capabilities.isPlatinumEffective,
      isSaving = isMutating,
      onSave = { updated, assignedIds ->
        viewModel.saveWorkerProfile(
          profile = updated,
          assignedProjectIds = assignedIds,
          previousEmail = fichaToEdit?.normalizedEmail.orEmpty(),
        ) {
          showEditFichaDialog = false
          selectedFichaEmail = updated.normalizedEmail
          fichaToEdit = null
        }
      },
      onDismiss = {
        showEditFichaDialog = false
        fichaToEdit = null
      },
    )
  }

  if (showChangeEmailDialog && capabilities.isPlatinumEffective) {
    val resolvedSelfForMigration = mySelfFicha ?: WorkerProfile(
      email = cleanUserEmail,
      displayName = userDisplayName.ifBlank { cleanUserEmail.substringBefore("@") },
      photoUrl = userPhotoUrl,
      role = CollaboratorRole.ADMIN.name,
      adminTier = AdminTier.PLATINUM.name,
    )
    val cleanTargetInput = newEmailInput.trim().lowercase(Locale.ROOT)
    val isValidTargetInput = cleanTargetInput.contains("@") &&
      cleanTargetInput.length >= 5 &&
      cleanTargetInput != cleanUserEmail
    AlertDialog(
      onDismissRequest = { showChangeEmailDialog = false },
      title = { Text("Actualizar / Cambiar correo") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Cuenta actual: $userEmail",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Text(
            text = "Transfiere tu ficha, proyectos y asistencias al nuevo correo.",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = newEmailInput,
            onValueChange = { newEmailInput = it },
            label = { Text("Nuevo correo Google *") },
            placeholder = { Text("nuevo.correo@gmail.com") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("change_account_email_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.migrateOwnAccountEmail(
              newEmail = newEmailInput,
              currentSelfProfile = resolvedSelfForMigration,
            ) {
              showChangeEmailDialog = false
              newEmailInput = ""
            }
          },
          enabled = isValidTargetInput && !isMutating,
          modifier = Modifier.testTag("confirm_change_account_email_button"),
        ) {
          Text(if (isMutating) "Migrando..." else "Migrar cuenta")
        }
      },
      dismissButton = {
        TextButton(onClick = { showChangeEmailDialog = false }) {
          Text("Cancelar")
        }
      },
    )
  }

  rejectTarget?.let { targetReq ->
    AlertDialog(
      onDismissRequest = { rejectTarget = null },
      title = { Text("Rechazar solicitud") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "${targetReq.resolvedType.label} · ${targetReq.targetUserName.ifBlank { targetReq.targetUserEmail }} · ${targetReq.displayDate}",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
          )
          OutlinedTextField(
            value = rejectReasonText,
            onValueChange = { if (it.length <= 150) rejectReasonText = it },
            label = { Text("Motivo del rechazo (opcional)") },
            placeholder = { Text("Ej. Horario fuera de turno o parque incorrecto") },
            maxLines = 3,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("reject_reason_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.rejectAttendanceRequest(targetReq, rejectReasonText)
            rejectTarget = null
            rejectReasonText = ""
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_reject_request_button"),
        ) {
          Text("Confirmar rechazo")
        }
      },
      dismissButton = {
        TextButton(onClick = { rejectTarget = null }) {
          Text("Cancelar")
        }
      },
    )
  }

  editingBuiltInCodeType?.let { targetType ->
    var codeInput by remember(targetType, workspaceCodeCatalog) {
      mutableStateOf(workspaceCodeCatalog.codeFor(targetType))
    }
    var labelInput by remember(targetType, workspaceCodeCatalog) {
      mutableStateOf(workspaceCodeCatalog.labelFor(targetType))
    }
    AlertDialog(
      onDismissRequest = { editingBuiltInCodeType = null },
      title = { Text("Editar código · ${targetType.label}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = codeInput,
            onValueChange = { if (it.length <= 30) codeInput = it },
            label = { Text("Código *") },
            placeholder = { Text(targetType.fixedCode) },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("edit_builtin_code_input"),
          )
          OutlinedTextField(
            value = labelInput,
            onValueChange = { if (it.length <= 60) labelInput = it },
            label = { Text("Nombre de actividad *") },
            placeholder = { Text(targetType.excelLabel) },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("edit_builtin_label_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val nextOverrides = workspaceCodeCatalog.activityCodes + (
              targetType.name to ActivityCodeOverride(
                code = codeInput.trim().ifBlank { targetType.fixedCode },
                label = labelInput.trim().ifBlank { targetType.excelLabel },
              )
            )
            viewModel.saveWorkspaceCodeCatalog(workspaceCodeCatalog.copy(activityCodes = nextOverrides))
            editingBuiltInCodeType = null
          },
          enabled = codeInput.trim().isNotEmpty() && labelInput.trim().isNotEmpty() && !isMutating,
          modifier = Modifier.testTag("confirm_edit_builtin_code_button"),
        ) {
          Text("Guardar")
        }
      },
      dismissButton = {
        TextButton(onClick = { editingBuiltInCodeType = null }) {
          Text("Cancelar")
        }
      },
    )
  }

  if (showCreateCustomActivityDialog || editingCustomActivity != null) {
    val initialCustom = editingCustomActivity
    var customCode by remember(initialCustom) { mutableStateOf(initialCustom?.code.orEmpty()) }
    var customLabel by remember(initialCustom) { mutableStateOf(initialCustom?.label.orEmpty()) }
    AlertDialog(
      onDismissRequest = {
        showCreateCustomActivityDialog = false
        editingCustomActivity = null
      },
      title = {
        Text(if (initialCustom != null) "Editar código personalizado" else "Nuevo código personalizado")
      },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          OutlinedTextField(
            value = customCode,
            onValueChange = { if (it.length <= 30) customCode = it },
            label = { Text("Código *") },
            placeholder = { Text("Ej. 007") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("custom_activity_code_input"),
          )
          OutlinedTextField(
            value = customLabel,
            onValueChange = { if (it.length <= 60) customLabel = it },
            label = { Text("Nombre de actividad *") },
            placeholder = { Text("Ej. Traslado / Inspección") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("custom_activity_label_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val cleanCode = customCode.trim()
            val cleanLabel = customLabel.trim()
            val updatedList = if (initialCustom != null) {
              workspaceCodeCatalog.customActivities.map {
                if (it.id == initialCustom.id) it.copy(code = cleanCode, label = cleanLabel) else it
              }
            } else {
              workspaceCodeCatalog.customActivities + CustomAttendanceActivity(
                id = UUID.randomUUID().toString().take(12),
                code = cleanCode,
                label = cleanLabel,
              )
            }
            viewModel.saveWorkspaceCodeCatalog(workspaceCodeCatalog.copy(customActivities = updatedList))
            showCreateCustomActivityDialog = false
            editingCustomActivity = null
          },
          enabled = customCode.trim().isNotEmpty() && customLabel.trim().isNotEmpty() && !isMutating,
          modifier = Modifier.testTag("confirm_save_custom_activity_button"),
        ) {
          Text("Guardar")
        }
      },
      dismissButton = {
        TextButton(
          onClick = {
            showCreateCustomActivityDialog = false
            editingCustomActivity = null
          },
        ) {
          Text("Cancelar")
        }
      },
    )
  }

  projectToEditInSettings?.let { proj ->
    var projName by remember(proj) { mutableStateOf(proj.name) }
    var projCode by remember(proj) { mutableStateOf(proj.code) }
    var projSite by remember(proj) { mutableStateOf(proj.siteName) }
    var projDisplaced by remember(proj) { mutableStateOf(proj.displaced) }
    var projStartDate by remember(proj) { mutableStateOf(proj.startDate) }
    var projEndDate by remember(proj) { mutableStateOf(proj.endDate) }
    var pickingDateTarget by remember { mutableStateOf<String?>(null) }
    AlertDialog(
      onDismissRequest = { projectToEditInSettings = null },
      title = { Text("Editar código y proyecto") },
      text = {
        Column(
          modifier = Modifier.verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedTextField(
            value = projName,
            onValueChange = { if (it.length <= 80) projName = it },
            label = { Text("Nombre del proyecto *") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("settings_edit_project_name_input"),
          )
          OutlinedTextField(
            value = projCode,
            onValueChange = { if (it.length <= 30) projCode = it },
            label = { Text("Código del proyecto *") },
            placeholder = { Text("Ej. 103") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("settings_edit_project_code_input"),
          )
          OutlinedTextField(
            value = projSite,
            onValueChange = { if (it.length <= 80) projSite = it },
            label = { Text("Parque / Zona (opcional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { projDisplaced = !projDisplaced },
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(
              width = if (projDisplaced) 1.5.dp else 1.dp,
              color = if (projDisplaced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            ),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Desplazado (fuera de casa)",
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                  text = "Días sin marcación contarán como proyecto con 0:00.",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = projDisplaced,
                onCheckedChange = { projDisplaced = it },
                modifier = Modifier.testTag("settings_edit_project_displaced_switch"),
              )
            }
          }
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Vigencia del proyecto (opcional)",
              style = MaterialTheme.typography.labelLarge,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              OutlinedButton(
                onClick = { pickingDateTarget = "START" },
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("settings_edit_project_start_date_button"),
              ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  if (projStartDate.isBlank()) "Fecha inicio"
                  else "Inicio: ${formatIsoDateShortDisplay(projStartDate)}"
                )
              }
              if (projStartDate.isNotBlank()) {
                IconButton(
                  onClick = { projStartDate = "" },
                  modifier = Modifier
                    .size(48.dp)
                    .testTag("clear_settings_edit_project_start_date_button"),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "Limpiar fecha inicio")
                }
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              OutlinedButton(
                onClick = { pickingDateTarget = "END" },
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("settings_edit_project_end_date_button"),
              ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  if (projEndDate.isBlank()) "Fecha fin"
                  else "Fin: ${formatIsoDateShortDisplay(projEndDate)}"
                )
              }
              if (projEndDate.isNotBlank()) {
                IconButton(
                  onClick = { projEndDate = "" },
                  modifier = Modifier
                    .size(48.dp)
                    .testTag("clear_settings_edit_project_end_date_button"),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "Limpiar fecha fin")
                }
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.renameProject(proj.id, projName, projSite, projCode, projDisplaced, projStartDate, projEndDate)
            projectToEditInSettings = null
          },
          enabled = projName.trim().isNotEmpty() && projCode.trim().isNotEmpty() && !isMutating,
          modifier = Modifier.testTag("confirm_settings_edit_project_button"),
        ) {
          Text("Guardar")
        }
      },
      dismissButton = {
        TextButton(onClick = { projectToEditInSettings = null }) {
          Text("Cancelar")
        }
      },
    )

    pickingDateTarget?.let { target ->
      ManualDateMillisPickerDialog(
        title = if (target == "START") "Fecha inicio del proyecto" else "Fecha término del proyecto",
        initialUtcMillis = isoDateKeyToUtcMillis(if (target == "START") projStartDate else projEndDate),
        onDismiss = { pickingDateTarget = null },
        onConfirmUtcMillis = { millis ->
          val iso = formatUtcMillisToIsoDateKey(millis)
          if (target == "START") {
            projStartDate = iso
          } else {
            projEndDate = iso
          }
          pickingDateTarget = null
        },
      )
    }
  }

  if (showCreateProjectInSettings && capabilities.isPlatinumEffective) {
    CreateProjectSheet(
      initialType = ProjectType.POLIPASTO,
      isSaving = isMutating,
      onDismiss = { showCreateProjectInSettings = false },
      onCreate = { name, site, code, type, displaced, startDate, endDate ->
        viewModel.createProject(name, site, code, type, displaced, startDate, endDate) {
          showCreateProjectInSettings = false
        }
      },
    )
  }

  calendarPastRequest?.let { req ->
    val isSolo = capabilities.isSoloRestrictedAttendance
    val extraMembersMap by viewModel.extraCrewMembersByProject.collectAsStateWithLifecycle()
    val dialogPredefinedMembers = remember(req.project, extraMembersMap, workerProfiles, isSolo) {
      if (isSolo || isStandaloneAttendanceProjectId(req.project.id)) {
        listOf(viewModel.defaultSelfCrewMember())
      } else {
        viewModel.predefinedMembersForProject(
          project = req.project,
          extraMembers = extraMembersMap[req.project.id].orEmpty(),
          workerProfiles = workerProfiles,
        )
      }
    }
    val prefilled = CrewMember(
      email = req.targetEmail,
      displayName = req.targetName,
      userCode = req.targetUserCode,
    )
    AddPastAttendanceDialog(
      project = req.project,
      inheritedWorkType = req.workType,
      inheritedCustomActivityId = req.customActivityId,
      inheritedModality = req.modality,
      predefinedMembers = dialogPredefinedMembers,
      allRecords = allAttendance,
      workerProfiles = workerProfiles,
      defaultSelf = viewModel.defaultSelfCrewMember(),
      isSoloRestricted = isSolo,
      initialDateKey = req.dateKey,
      initialSelectedMembers = if (req.targetEmail.isNotBlank()) listOf(prefilled) else null,
      initialExistingRecord = req.existingRecord,
      isModifyMode = req.isModifyMode,
      codeCatalog = workspaceCodeCatalog,
      availableProjects = allProjects,
      markingSettings = attendanceMarkingSettings,
      currentUserEmail = userEmail,
      isCorporateSolo = capabilities.isCorporateSolo,
      isBodegueroSolo = capabilities.isBodegueroSolo,
      isNonCorporateAdmin = capabilities.isNonCorporateAdmin,
      isPlatinumAdmin = capabilities.isPlatinumEffective,
      approvalNoticeForProject = { chosenProj, alreadyRegistered ->
        val isProjApproverAdmin = viewModel.effectiveIsApproverAdmin(chosenProj, capabilities.activePreview)
        when {
          isProjApproverAdmin -> null
          alreadyRegistered || req.isModifyMode ->
            "Esta fecha ya está marcada: modificarla enviará una solicitud al Administrativo Gold o Platinum."
          else ->
            "Registrar una fecha anterior enviará una solicitud para autorización de Administrativo Gold o Platinum."
        }
      },
      hasLocationPermission = hasLocationPermission,
      isLocatingLocation = isLocatingLocation,
      isLocationServiceEnabled = isLocationServiceEnabled,
      locationAttemptSeq = locationAttemptSeq,
      currentCoords = currentCoords,
      onRequestOrRefreshLocation = requestOrRefreshLocation,
      isMutating = isMutating,
      onAddFichaMember = { proj, prof -> viewModel.addFichaCrewMember(proj, prof) },
      onDeleteRecord = if (capabilities.isPlatinumEffective) {
        { rec -> viewModel.deleteAttendanceRecord(rec) }
      } else null,
      onDismiss = { calendarPastRequest = null },
      onSave = { proj, utcMillis, members, entry, exit, lunchTime, _, note, workType, customActivityId, modality, lat, lon ->
        viewModel.savePastAttendance(
          project = proj,
          utcDateMillis = utcMillis,
          members = members,
          entryTime = entry,
          exitTime = exit,
          lunchTime = lunchTime,
          holiday = false,
          note = note,
          workType = workType,
          modality = modality,
          latitude = lat,
          longitude = lon,
          customActivityId = customActivityId,
          previousRecordToReplace = req.existingRecord,
        )
        calendarPastRequest = null
      },
    )
  }
}

@Composable
internal fun BackupRestoreModeSelector(
  selected: BackupRestoreMode,
  onSelect: (BackupRestoreMode) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    BackupRestoreMode.entries.forEach { mode ->
      val isSelected = selected == mode
      Surface(
        onClick = { onSelect(mode) },
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) {
          MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
          MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
        },
        border = BorderStroke(
          1.dp,
          if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("restore_mode_${mode.name}"),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          RadioButton(selected = isSelected, onClick = null)
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = mode.title,
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = mode.subtitle,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun BackupRowCard(
  backup: BackupRecord,
  isMutating: Boolean,
  onRestore: () -> Unit,
  onExport: () -> Unit,
  onDelete: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = backup.label.ifBlank { formatBackupDate(backup.createdAtMillis) },
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        )
        Text(
          text = "${backup.projectCount} proyectos · ${backup.taskCount} turbinas/palas",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      OutlinedButton(
        onClick = onRestore,
        enabled = !isMutating,
        modifier = Modifier
          .height(48.dp)
          .testTag("restore_cloud_backup_${backup.id}"),
      ) {
        Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("Recuperar")
      }
      IconButton(
        onClick = onExport,
        enabled = !isMutating,
        modifier = Modifier
          .size(48.dp)
          .testTag("export_cloud_backup_${backup.id}"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Download,
          contentDescription = "Exportar respaldo a archivo JSON",
          tint = MaterialTheme.colorScheme.primary,
        )
      }
      IconButton(
        onClick = onDelete,
        enabled = !isMutating,
        modifier = Modifier
          .size(48.dp)
          .testTag("delete_cloud_backup_${backup.id}"),
      ) {
        Icon(
          imageVector = Icons.Rounded.DeleteOutline,
          contentDescription = "Eliminar respaldo",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SelfProfileFichaCard(
  profile: WorkerProfile,
  userDisplayName: String,
  userEmail: String,
  googlePhotoFallback: String,
  conciseCargo: String,
  adminTier: AdminTier,
  projectAssignments: List<Pair<Project, CollaboratorRole>>,
  monthlyStats: com.example.model.UserMonthlyProfileStats,
  monthTitle: String,
  fichaLaboralExpanded: Boolean,
  onToggleFichaLaboral: () -> Unit,
  onPrevMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onOpenDetailFicha: () -> Unit,
  workerProfiles: List<WorkerProfile>,
  allProjects: List<Project>,
  todayKey: String = currentTodayDateKey(),
  showLocationSummary: Boolean = false,
  onRegisterHoursForDate: ((String) -> Unit)? = null,
  onModifyDateHours: ((CalendarDayEntry) -> Unit)? = null,
) {
  val isDark = LocalIsDarkTheme.current
  val effectiveRole = remember(profile, projectAssignments) {
    when {
      projectAssignments.any { it.second.isAdminRole } -> CollaboratorRole.ADMIN
      projectAssignments.any { it.second == CollaboratorRole.SUPERVISOR } -> CollaboratorRole.SUPERVISOR
      projectAssignments.any { it.second == CollaboratorRole.BODEGUERO } -> CollaboratorRole.BODEGUERO
      projectAssignments.any { it.second == CollaboratorRole.EDITOR } -> CollaboratorRole.EDITOR
      profile.role.isNotBlank() -> profile.resolvedRole
      else -> CollaboratorRole.VIEWER
    }
  }
  val roleColors = roleVisualColors(effectiveRole, isDark)
  val displayedName = profile.displayName.ifBlank {
    userDisplayName.ifBlank { userEmail.substringBefore("@") }
  }
  val displayedPhoto = profile.photoUrl.ifBlank { googlePhotoFallback }
  val detailedRoleBadge = if (conciseCargo == "Administrativo") {
    "Administrativo · ${adminTier.shortLabel}"
  } else {
    conciseCargo
  }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("self_profile_ficha_card"),
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.5.dp, roleColors.accent.copy(alpha = 0.55f)),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .clickable(onClick = onOpenDetailFicha)
          .testTag("open_self_ficha_header"),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Surface(
            shape = CircleShape,
            border = BorderStroke(2.5.dp, roleColors.accent),
            color = roleColors.container,
          ) {
            UserAvatar(
              photoUrl = displayedPhoto,
              displayName = displayedName,
              email = userEmail,
              size = 68.dp,
              modifier = Modifier.padding(2.dp),
            )
          }
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = displayedName,
              style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = userEmail,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
              modifier = Modifier.padding(top = 2.dp),
            ) {
              Surface(
                color = roleColors.container,
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, roleColors.accent.copy(alpha = 0.4f)),
              ) {
                Text(
                  text = detailedRoleBadge,
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = roleColors.accent,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
              if (profile.userCode.isNotBlank()) {
                Surface(
                  color = MaterialTheme.colorScheme.secondaryContainer,
                  shape = RoundedCornerShape(8.dp),
                ) {
                  Text(
                    text = "Cód. ${profile.userCode}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
            }
          }
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
            contentDescription = "Abrir mi ficha de perfil",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        // Summary of personal certifications & projects
        val hasCerts = profile.irataLevel.isNotBlank() ||
          profile.gwoCert.isNotBlank() ||
          profile.driverLicense.isNotBlank()
        if (hasCerts || projectAssignments.isNotEmpty()) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (profile.irataLevel.isNotBlank()) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(8.dp),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                  Text(
                    text = if (profile.irataRenewalDate.isNotBlank()) "${profile.irataLevel} (${profile.irataRenewalDate})" else profile.irataLevel,
                    style = MaterialTheme.typography.labelSmall,
                  )
                }
              }
            }
            if (profile.gwoCert.isNotBlank()) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(8.dp),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                  Text(
                    text = if (profile.gwoRenewalDate.isNotBlank()) "${profile.gwoCert} (${profile.gwoRenewalDate})" else profile.gwoCert,
                    style = MaterialTheme.typography.labelSmall,
                  )
                }
              }
            }
            if (profile.driverLicense.isNotBlank()) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                shape = RoundedCornerShape(8.dp),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(Icons.Rounded.DirectionsCar, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                  Text(
                    text = "Lic. ${profile.driverLicense}",
                    style = MaterialTheme.typography.labelSmall,
                  )
                }
              }
            }
            if (projectAssignments.isNotEmpty()) {
              Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                shape = RoundedCornerShape(8.dp),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(Icons.Rounded.WorkOutline, contentDescription = null, modifier = Modifier.size(13.dp), tint = MaterialTheme.colorScheme.primary)
                  Text(
                    text = "${projectAssignments.size} proyecto${if (projectAssignments.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                  )
                }
              }
            }
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Docked Mi Ficha Laboral (collapsible)
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .clickable(onClick = onToggleFichaLaboral)
          .testTag("toggle_profile_ficha_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.CalendarMonth,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Column {
            Text(
              text = "Mi Ficha Laboral · $monthTitle",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "Proy ${monthlyStats.projectDaysCount}d · Bod ${monthlyStats.bodegaDaysCount}d · Casa ${monthlyStats.casaDaysCount}d",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Icon(
          imageVector = if (fichaLaboralExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          contentDescription = if (fichaLaboralExpanded) "Plegar ficha laboral" else "Desplegar ficha laboral",
        )
      }

      AnimatedVisibility(visible = fichaLaboralExpanded) {
        UserMonthlyProfileContent(
          stats = monthlyStats,
          monthTitle = monthTitle,
          onPrevMonth = onPrevMonth,
          onNextMonth = onNextMonth,
          showMonthHeader = true,
          workerProfiles = workerProfiles,
          projects = allProjects,
          todayKey = todayKey,
          showLocationSummary = showLocationSummary,
          onRegisterHoursForDate = onRegisterHoursForDate,
          onModifyDateHours = onModifyDateHours,
        )
      }
    }
  }
}

@Composable
private fun BackupRecoveryExpandableCard(
  backups: List<BackupRecord>,
  lastAutoBackupMillis: Long,
  expanded: Boolean,
  isMutating: Boolean,
  onToggle: () -> Unit,
  onCreateBackup: () -> Unit,
  onExportJson: () -> Unit,
  onImportJson: () -> Unit,
  onRestoreCloudBackup: (BackupRecord) -> Unit,
  onExportCloudBackup: (BackupRecord) -> Unit,
  onDeleteCloudBackup: (BackupRecord) -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clickable(onClick = onToggle)
          .testTag("toggle_backups_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Backup,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Copias de respaldo y recuperación",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = buildString {
              if (lastAutoBackupMillis > 0L) {
                append("Último: ${formatBackupDate(lastAutoBackupMillis)}")
              } else {
                append("Auto cada 24h · Archivo .json")
              }
              append(" · ${backups.size} en nube")
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Icon(
          imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          contentDescription = if (expanded) "Plegar copias de respaldo" else "Desplegar copias de respaldo",
        )
      }

      AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          Button(
            onClick = onCreateBackup,
            enabled = !isMutating,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("create_manual_backup_button"),
          ) {
            Icon(Icons.Rounded.Backup, contentDescription = null)
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (isMutating) "Procesando..." else "Crear respaldo en la nube ahora")
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilledTonalButton(
              onClick = onExportJson,
              enabled = !isMutating,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("export_backup_json_button"),
            ) {
              Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Exportar .json", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }

            OutlinedButton(
              onClick = onImportJson,
              enabled = !isMutating,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("import_backup_json_button"),
            ) {
              Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Recuperar .json", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }

          if (backups.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              backups.take(12).forEach { backup ->
                BackupRowCard(
                  backup = backup,
                  isMutating = isMutating,
                  onRestore = { onRestoreCloudBackup(backup) },
                  onExport = { onExportCloudBackup(backup) },
                  onDelete = { onDeleteCloudBackup(backup) },
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CollaboratorGridTile3x4(
  email: String,
  displayName: String,
  photoUrl: String,
  conciseCargo: String,
  isSelf: Boolean,
  onClick: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val visualRole = when (conciseCargo) {
    "Administrativo", "Corporativo" -> CollaboratorRole.ADMIN
    "Supervisor" -> CollaboratorRole.SUPERVISOR
    "Bodeguero" -> CollaboratorRole.BODEGUERO
    "Técnico" -> CollaboratorRole.EDITOR
    else -> CollaboratorRole.VIEWER
  }
  val roleColors = roleVisualColors(visualRole, isDark)
  val cardModifier = modifier
    .aspectRatio(0.75f)
    .testTag("collaborator_tile_3x4_${email.lowercase(Locale.ROOT)}")
    .let { base -> if (onClick != null) base.clickable(onClick = onClick) else base }

  Card(
    modifier = cardModifier,
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      width = if (isSelf) 1.5.dp else 1.dp,
      color = if (isSelf) roleColors.accent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
    ),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 8.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.SpaceBetween,
    ) {
      Surface(
        shape = CircleShape,
        border = BorderStroke(2.dp, roleColors.accent.copy(alpha = 0.65f)),
        color = roleColors.container,
      ) {
        UserAvatar(
          photoUrl = photoUrl,
          displayName = displayName,
          email = email,
          size = 48.dp,
          modifier = Modifier.padding(2.dp),
        )
      }

      Text(
        text = if (isSelf) "$displayName (Tú)" else displayName,
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth(),
      )

      Surface(
        color = roleColors.container,
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, roleColors.accent.copy(alpha = 0.35f)),
      ) {
        Text(
          text = conciseCargo,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = roleColors.accent,
          textAlign = TextAlign.Center,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoleRotationCard(
  activePreview: RolePreviewOption?,
  onSelectPreview: (RolePreviewOption?) -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("platinum_role_rotation_card"),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      width = if (activePreview != null) 1.5.dp else 1.dp,
      color = if (activePreview != null) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outlineVariant,
    ),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.SwapHoriz,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.tertiary,
          )
          Column {
            Text(
              text = "Rotación de Roles",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            activePreview?.let {
              Text(
                text = "Vista: ${it.label}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }
        if (activePreview != null) {
          TextButton(
            onClick = { onSelectPreview(null) },
            modifier = Modifier.testTag("restore_platinum_role_button"),
          ) {
            Text("Restaurar")
          }
        }
      }

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        RolePreviewOption.entries.forEach { option ->
          val isSelected = if (activePreview == null) {
            option == RolePreviewOption.ADMIN_PLATINUM
          } else {
            activePreview == option
          }
          FilterChip(
            selected = isSelected,
            onClick = {
              onSelectPreview(if (option == RolePreviewOption.ADMIN_PLATINUM) null else option)
            },
            label = { Text(option.shortLabel) },
            modifier = Modifier.testTag("role_preview_chip_${option.name.lowercase()}"),
          )
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ApprovalInboxCard(
  pendingRequests: List<AttendanceApprovalRequest>,
  historyRequests: List<AttendanceApprovalRequest>,
  mySubmittedRequests: List<AttendanceApprovalRequest>,
  canManageInbox: Boolean,
  isCorporateAdminOnly: Boolean,
  isAdminForProject: (String) -> Boolean,
  todayDateKey: String = "",
  offlineQueuedCount: Int = 0,
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  historyExpanded: Boolean,
  onToggleHistory: () -> Unit,
  showLocationSummary: Boolean = false,
  isMutating: Boolean,
  onApprove: (AttendanceApprovalRequest) -> Unit,
  onReject: (AttendanceApprovalRequest) -> Unit,
) {
  var historyScopeFilter by remember { mutableStateOf("ALL") }
  val filteredHistoryRequests = remember(historyRequests, historyScopeFilter) {
    val base = when (historyScopeFilter) {
      "PROYECTO" -> historyRequests.filter { req ->
        !isStandaloneAttendanceProjectId(req.projectId) &&
          req.resolvedWorkType != AttendanceWorkType.OFICINA &&
          req.resolvedWorkType != AttendanceWorkType.BODEGA
      }
      "OFICINA" -> historyRequests.filter { req ->
        req.projectId == com.example.model.STANDALONE_OFICINA_PROJECT_ID ||
          req.resolvedWorkType == AttendanceWorkType.OFICINA
      }
      "BODEGA" -> historyRequests.filter { req ->
        req.projectId == com.example.model.STANDALONE_BODEGA_PROJECT_ID ||
          req.resolvedWorkType == AttendanceWorkType.BODEGA
      }
      else -> historyRequests
    }
    base.take(25)
  }
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("approval_inbox_card"),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      width = if (pendingRequests.isNotEmpty()) 1.5.dp else 1.dp,
      color = if (pendingRequests.isNotEmpty()) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
    ),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clickable(onClick = onToggleExpanded)
          .testTag("toggle_approval_inbox_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.Inbox,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = when {
              canManageInbox -> "Bandeja (${pendingRequests.size})"
              isCorporateAdminOnly -> "Mis Confirmaciones (${mySubmittedRequests.size})"
              else -> "Mis Solicitudes (${mySubmittedRequests.size})"
            },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (pendingRequests.isNotEmpty()) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(10.dp),
            ) {
              Text(
                text = "${pendingRequests.size} pend.",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
          Icon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (expanded) "Plegar bandeja" else "Desplegar bandeja",
          )
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      if (canManageInbox) {
        if (offlineQueuedCount > 0) {
          val isDark = LocalIsDarkTheme.current
          val amberColor = if (isDark) SafetyAmberDark else SafetyAmber
          Surface(
            color = amberColor.copy(alpha = 0.14f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, amberColor.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "$offlineQueuedCount resolución(es) en cola offline · prevalecerá quien apruebe primero con red",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
              color = amberColor,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        }
        if (pendingRequests.isEmpty()) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Sin solicitudes pendientes.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(12.dp),
            )
          }
        } else {
          pendingRequests.forEach { req ->
            val canResolve = isAdminForProject(req.projectId)
            val isPastDate = todayDateKey.isNotBlank() && req.dateKey.isNotBlank() && req.dateKey < todayDateKey
            ApprovalRequestRow(
              request = req,
              canResolve = canResolve,
              isPastDate = isPastDate,
              showLocationSummary = showLocationSummary,
              isMutating = isMutating,
              onApprove = { onApprove(req) },
              onReject = { onReject(req) },
            )
          }
        }

        if (historyRequests.isNotEmpty()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable(onClick = onToggleHistory)
              .padding(top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Historial reciente (${filteredHistoryRequests.size})",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Icon(
              imageVector = if (historyExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
              contentDescription = if (historyExpanded) "Ocultar historial" else "Mostrar historial",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          AnimatedVisibility(visible = historyExpanded) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                listOf(
                  "ALL" to "Todos",
                  "PROYECTO" to "Proyecto",
                  "OFICINA" to "Oficina",
                  "BODEGA" to "Bodega",
                ).forEach { (key, label) ->
                  FilterChip(
                    selected = historyScopeFilter == key,
                    onClick = { historyScopeFilter = key },
                    label = { Text(label) },
                    modifier = Modifier.testTag("inbox_history_filter_${key.lowercase()}"),
                  )
                }
              }
              if (filteredHistoryRequests.isEmpty()) {
                Text(
                  text = "Sin solicitudes resueltas en este filtro.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(vertical = 4.dp),
                )
              } else {
                filteredHistoryRequests.forEach { req ->
                  ApprovalRequestStatusRow(request = req)
                }
              }
            }
          }
        }
      }

      if (mySubmittedRequests.isEmpty() && !canManageInbox) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = if (isCorporateAdminOnly) {
              "Sin confirmaciones."
            } else {
              "Sin solicitudes."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(12.dp),
          )
        }
      } else if (mySubmittedRequests.isNotEmpty() && !canManageInbox) {
        mySubmittedRequests.forEach { req ->
          ApprovalRequestStatusRow(request = req)
        }
      } else if (mySubmittedRequests.isNotEmpty() && mySubmittedRequests.any { it.resolvedType.requiresAdminOnly && !isAdminForProject(it.projectId) }) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Text(
          text = "Mis solicitudes para Administrativo",
          style = MaterialTheme.typography.labelLarge,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        mySubmittedRequests
          .filter { it.resolvedType.requiresAdminOnly && !isAdminForProject(it.projectId) }
          .forEach { req -> ApprovalRequestStatusRow(request = req) }
      }
        }
      }
    }
  }
}

@Composable
private fun ApprovalRequestRow(
  request: AttendanceApprovalRequest,
  canResolve: Boolean,
  isPastDate: Boolean = false,
  showLocationSummary: Boolean = false,
  isMutating: Boolean,
  onApprove: () -> Unit,
  onReject: () -> Unit,
) {
  val isEditOrDelete = request.resolvedType.requiresAdminOnly
  val gpsLabel = if (showLocationSummary) formatCoordinatesLabel(request.latitude, request.longitude) else null
  val isDark = LocalIsDarkTheme.current
  val amberColor = if (isDark) SafetyAmberDark else SafetyAmber

  Surface(
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("approval_request_${request.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            color = if (isEditOrDelete) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = request.resolvedType.label,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = if (isEditOrDelete) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
          if (isPastDate) {
            Surface(
              color = amberColor.copy(alpha = 0.16f),
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(
                text = "Fecha anterior",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = amberColor,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
              )
            }
          }
        }
        Text(
          text = request.displayDate,
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        )
      }

      val projLabel = listOfNotNull(
        request.projectCode.takeIf { it.isNotBlank() },
        request.projectName.takeIf { it.isNotBlank() },
      ).joinToString(" · ")
      Text(
        text = "${request.targetUserName.ifBlank { request.targetUserEmail }} · $projLabel",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (request.resolvedWorkType == AttendanceWorkType.CASA) {
        Text(
          text = "001 · En casa",
          style = MaterialTheme.typography.bodySmall,
        )
      } else {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          HighlightedEntryExitRow(
            entryTime = request.entryTime,
            exitTime = request.exitTime,
            lunchTime = request.lunchTime,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (request.resolvedWorkType == AttendanceWorkType.PROYECTO && request.resolvedModality == AttendanceModality.STANDBY) {
            Text(
              text = "Standby",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.tertiary,
            )
          }
        }
      }
      if (request.originalSummary.isNotBlank()) {
        Text(
          text = request.originalSummary,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
      if (request.note.isNotBlank()) {
        Text(
          text = request.note,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Text(
        text = buildString {
          append("${request.requesterName.ifBlank { request.requesterEmail }} (${request.resolvedRequesterRole.shortLabel})")
          if (gpsLabel != null) append(" · GPS: $gpsLabel")
        },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (canResolve) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onReject,
            enabled = !isMutating,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("reject_request_${request.id}"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Rechazar")
          }
          Button(
            onClick = onApprove,
            enabled = !isMutating,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("approve_request_${request.id}"),
          ) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Aprobar")
          }
        }
      } else {
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
              text = "Requiere Administrativo",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ApprovalRequestStatusRow(
  request: AttendanceApprovalRequest,
) {
  val status = request.resolvedStatus
  val statusColor = when (status) {
    ApprovalStatus.APPROVED -> MaterialTheme.colorScheme.primary
    ApprovalStatus.REJECTED -> MaterialTheme.colorScheme.error
    ApprovalStatus.PENDING -> MaterialTheme.colorScheme.tertiary
  }
  val resolverText = remember(request.resolvedByName, request.resolvedByEmail, request.resolvedByRole, request.resolvedAtMillis, status) {
    if (status == ApprovalStatus.PENDING) ""
    else {
      val actor = request.resolvedByName.ifBlank { request.resolvedByEmail.substringBefore("@") }
      val roleSuffix = request.resolvedByRoleLabel.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
      val timeSuffix = request.resolvedAtMillis.takeIf { it > 0L }?.let { " · ${formatBackupDate(it)}" }.orEmpty()
      val action = if (status == ApprovalStatus.APPROVED) "Aprobado" else "Rechazado"
      if (actor.isNotBlank()) "$action por $actor$roleSuffix$timeSuffix" else ""
    }
  }
  Surface(
    color = if (status == ApprovalStatus.REJECTED) {
      MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    },
    shape = RoundedCornerShape(12.dp),
    border = if (status == ApprovalStatus.REJECTED) {
      BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
    } else null,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("approval_history_${request.id}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = "${request.resolvedType.label} · ${request.displayDate}",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${request.targetUserName.ifBlank { request.targetUserEmail }} · ${request.projectName}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (resolverText.isNotBlank()) {
          Text(
            text = resolverText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (status == ApprovalStatus.REJECTED && request.resolutionNote.isNotBlank()) {
          Text(
            text = "Motivo: ${request.resolutionNote}",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
      Surface(
        color = statusColor.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp),
      ) {
        Text(
          text = status.label,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = statusColor,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
  }
}

@Composable
private fun ProfileUnreadConfirmationsCard(
  confirmations: List<AttendanceApprovalRequest>,
  onDismissAll: () -> Unit,
) {
  val hasRejected = confirmations.any { it.resolvedStatus == ApprovalStatus.REJECTED }
  val accentColor = if (hasRejected) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
  Surface(
    color = if (hasRejected) {
      MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.48f)
    } else {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
    },
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("profile_unread_confirmations_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.NotificationsActive,
            contentDescription = null,
            tint = accentColor,
          )
          Text(
            text = "Confirmaciones recientes (${confirmations.size})",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = accentColor,
          )
        }
        TextButton(
          onClick = onDismissAll,
          modifier = Modifier.testTag("acknowledge_profile_confirmations_button"),
        ) {
          Text("Entendido")
        }
      }
      confirmations.take(4).forEach { req ->
        val approved = req.resolvedStatus == ApprovalStatus.APPROVED
        val badgeColor = if (approved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        val roleSuffix = req.resolvedByRoleLabel.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        val byText = req.resolvedByName.takeIf { it.isNotBlank() }?.let { " · por $it$roleSuffix" }.orEmpty()
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = if (approved) Icons.Rounded.Check else Icons.Rounded.Close,
            contentDescription = null,
            tint = badgeColor,
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "${req.resolvedStatus.label}: ${req.resolvedType.label} · ${req.displayDate} · ${req.projectName}$byText",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
            )
            if (!approved && req.resolutionNote.isNotBlank()) {
              Text(
                text = "Motivo: ${req.resolutionNote}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun SettingsCodesAndProjectsCard(
  expanded: Boolean,
  codeCatalog: WorkspaceCodeCatalog,
  projects: List<Project>,
  trashedProjectsCount: Int = 0,
  canCreateProjects: Boolean,
  isMutating: Boolean,
  onToggle: () -> Unit,
  onEditBuiltInCode: (AttendanceWorkType) -> Unit,
  onAddCustomActivity: () -> Unit,
  onEditCustomActivity: (CustomAttendanceActivity) -> Unit,
  onDeleteCustomActivity: (CustomAttendanceActivity) -> Unit,
  onEditProject: (Project) -> Unit,
  onCreateProject: () -> Unit,
  onOpenTrash: () -> Unit = {},
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("settings_codes_projects_card"),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clickable(onClick = onToggle)
          .testTag("toggle_settings_codes_projects_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.Tune,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Ajustes · Códigos y Proyectos",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${WorkspaceCodeCatalog.editableBuiltInTypes.size + codeCatalog.customActivities.size} códigos · ${projects.size} proyectos",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Icon(
          imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          contentDescription = if (expanded) "Plegar ajustes" else "Desplegar ajustes",
        )
      }

      AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          Text(
            text = "Códigos de actividad",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            WorkspaceCodeCatalog.editableBuiltInTypes.forEach { wt ->
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = codeCatalog.pillLabelFor(wt),
                      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "Código base (${wt.fixedCode})",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  IconButton(
                    onClick = { onEditBuiltInCode(wt) },
                    enabled = !isMutating,
                    modifier = Modifier
                      .size(48.dp)
                      .testTag("edit_builtin_code_${wt.name.lowercase()}"),
                  ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Editar ${codeCatalog.labelFor(wt)}")
                  }
                }
              }
            }

            codeCatalog.customActivities.forEach { custom ->
              Surface(
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "${custom.code} · ${custom.label}",
                      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "Actividad personalizada",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Row {
                    IconButton(
                      onClick = { onEditCustomActivity(custom) },
                      enabled = !isMutating,
                      modifier = Modifier
                        .size(48.dp)
                        .testTag("edit_custom_activity_${custom.id}"),
                    ) {
                      Icon(Icons.Rounded.Edit, contentDescription = "Editar ${custom.label}")
                    }
                    IconButton(
                      onClick = { onDeleteCustomActivity(custom) },
                      enabled = !isMutating,
                      modifier = Modifier
                        .size(48.dp)
                        .testTag("delete_custom_activity_${custom.id}"),
                    ) {
                      Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Eliminar ${custom.label}",
                        tint = MaterialTheme.colorScheme.error,
                      )
                    }
                  }
                }
              }
            }
          }

          OutlinedButton(
            onClick = onAddCustomActivity,
            enabled = !isMutating,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("add_custom_activity_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Agregar código personalizado")
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          Text(
            text = "Proyectos y códigos",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
          if (projects.isEmpty()) {
            Text(
              text = "Sin proyectos activos registrados.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              projects.forEach { proj ->
                Surface(
                  color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                      modifier = Modifier.weight(1f),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                      )
                      Column {
                        Text(
                          text = if (proj.code.isNotBlank()) "${proj.code} · ${proj.name}" else proj.name,
                          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        val dateRangeLabel = listOfNotNull(
                          formatIsoDateShortDisplay(proj.startDate).takeIf { it.isNotBlank() }?.let { "Desde $it" },
                          formatIsoDateShortDisplay(proj.endDate).takeIf { it.isNotBlank() }?.let { "Hasta $it" },
                        ).joinToString(" · ")
                        if (proj.siteName.isNotBlank() || proj.displaced || dateRangeLabel.isNotBlank()) {
                          val subtitle = listOfNotNull(
                            proj.siteName.takeIf { it.isNotBlank() },
                            if (proj.displaced) "Desplazado (fuera de casa)" else null,
                            dateRangeLabel.takeIf { it.isNotBlank() },
                          ).joinToString(" · ")
                          Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (proj.displaced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                      }
                    }
                    IconButton(
                      onClick = { onEditProject(proj) },
                      enabled = !isMutating,
                      modifier = Modifier
                        .size(48.dp)
                        .testTag("settings_edit_project_${proj.id}"),
                    ) {
                      Icon(Icons.Rounded.Edit, contentDescription = "Editar ${proj.name}")
                    }
                  }
                }
              }
            }
          }

          if (canCreateProjects) {
            FilledTonalButton(
              onClick = onCreateProject,
              enabled = !isMutating,
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("settings_new_project_button"),
            ) {
              Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Nuevo proyecto")
            }
            OutlinedButton(
              onClick = onOpenTrash,
              enabled = !isMutating,
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("settings_open_trash_button"),
            ) {
              Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Papelera de proyectos ($trashedProjectsCount)")
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttendanceReminderSettingsCard(
  expanded: Boolean,
  config: AttendanceReminderConfig,
  projects: List<Project>,
  userEmail: String,
  hasNotificationPermission: Boolean,
  onRequestPermission: () -> Unit,
  onToggle: () -> Unit,
  onSave: (AttendanceReminderConfig) -> Unit,
) {
  var enabled by remember(config) { mutableStateOf(config.enabled) }
  var entryBeforeText by remember(config) { mutableStateOf(config.entryBeforeMinutes.toString()) }
  var entryAfterText by remember(config) { mutableStateOf(config.entryAfterMinutes.toString()) }
  var entryAfterRepeatText by remember(config) { mutableStateOf(config.entryAfterRepeatMinutes.toString()) }
  var exitBeforeText by remember(config) { mutableStateOf(config.exitBeforeMinutes.toString()) }
  var exitRepeatText by remember(config) { mutableStateOf(config.exitAfterRepeatMinutes.toString()) }
  var mutedIds by remember(config) { mutableStateOf(config.mutedProjectIds) }

  val cleanEmail = userEmail.trim().lowercase(Locale.ROOT)
  val activeProjects = remember(projects) { projects.filter { !it.deleted } }

  fun currentDraftConfig(): AttendanceReminderConfig = AttendanceReminderConfig(
    enabled = enabled,
    entryBeforeMinutes = entryBeforeText.toIntOrNull() ?: 0,
    entryAfterMinutes = entryAfterText.toIntOrNull() ?: 0,
    entryAfterRepeatMinutes = entryAfterRepeatText.toIntOrNull() ?: 0,
    exitBeforeMinutes = exitBeforeText.toIntOrNull() ?: 0,
    exitAfterRepeatMinutes = exitRepeatText.toIntOrNull() ?: 0,
    mutedProjectIds = mutedIds,
  ).normalized()

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("attendance_reminder_settings_card"),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clickable(onClick = onToggle)
          .testTag("toggle_attendance_reminder_settings_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.NotificationsActive,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Notificaciones de jornada",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = config.summaryLabel(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Icon(
          imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          contentDescription = if (expanded) "Plegar notificaciones" else "Desplegar notificaciones",
        )
      }

      AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          if (!hasNotificationPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            Surface(
              color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "Activa el permiso para recibir recordatorios",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.weight(1f),
                )
                TextButton(
                  onClick = onRequestPermission,
                  modifier = Modifier.testTag("request_reminder_permission_button"),
                ) {
                  Text("Permitir")
                }
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Recordatorios de ingreso y salida",
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
              modifier = Modifier.weight(1f),
            )
            Switch(
              checked = enabled,
              onCheckedChange = { enabled = it },
              modifier = Modifier.testTag("reminder_enabled_switch"),
            )
          }

          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Frecuencia rápida",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            val currentPresetId = currentDraftConfig().matchingPresetId()
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              ATTENDANCE_REMINDER_PRESETS.forEach { preset ->
                FilterChip(
                  selected = currentPresetId == preset.id,
                  onClick = {
                    val updated = currentDraftConfig().withFrequencyPreset(preset)
                    enabled = updated.enabled
                    entryBeforeText = updated.entryBeforeMinutes.toString()
                    entryAfterText = updated.entryAfterMinutes.toString()
                    entryAfterRepeatText = updated.entryAfterRepeatMinutes.toString()
                    exitBeforeText = updated.exitBeforeMinutes.toString()
                    exitRepeatText = updated.exitAfterRepeatMinutes.toString()
                    onSave(updated)
                  },
                  label = { Text(preset.label) },
                  modifier = Modifier.testTag("reminder_preset_chip_${preset.id}"),
                )
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = entryBeforeText,
              onValueChange = { raw -> entryBeforeText = raw.filter(Char::isDigit).take(3) },
              label = { Text("Antes ingreso (min)") },
              singleLine = true,
              enabled = enabled,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier
                .weight(1f)
                .testTag("reminder_entry_before_input"),
            )
            OutlinedTextField(
              value = entryAfterText,
              onValueChange = { raw -> entryAfterText = raw.filter(Char::isDigit).take(3) },
              label = { Text("Tras ingreso (min)") },
              singleLine = true,
              enabled = enabled,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier
                .weight(1f)
                .testTag("reminder_entry_after_input"),
            )
          }

          OutlinedTextField(
            value = entryAfterRepeatText,
            onValueChange = { raw -> entryAfterRepeatText = raw.filter(Char::isDigit).take(3) },
            label = { Text("Repetir ingreso si no marca (cada N min)") },
            singleLine = true,
            enabled = enabled,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("reminder_entry_repeat_input"),
          )

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = exitBeforeText,
              onValueChange = { raw -> exitBeforeText = raw.filter(Char::isDigit).take(3) },
              label = { Text("Antes salida (min)") },
              singleLine = true,
              enabled = enabled,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier
                .weight(1f)
                .testTag("reminder_exit_before_input"),
            )
            OutlinedTextField(
              value = exitRepeatText,
              onValueChange = { raw -> exitRepeatText = raw.filter(Char::isDigit).take(3) },
              label = { Text("Repetir salida (min)") },
              singleLine = true,
              enabled = enabled,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              modifier = Modifier
                .weight(1f)
                .testTag("reminder_exit_repeat_input"),
            )
          }

          if (activeProjects.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = "Silenciar por proyecto",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                activeProjects.forEach { proj ->
                  val isMuted = proj.id in mutedIds
                  val isExempt = proj.isAttendanceExempt(cleanEmail)
                  val title = buildString {
                    if (proj.code.isNotBlank()) append("${proj.code} · ")
                    append(proj.name)
                    if (isExempt) append(" (No marca)")
                  }
                  FilterChip(
                    selected = isMuted,
                    onClick = {
                      mutedIds = if (isMuted) mutedIds - proj.id else mutedIds + proj.id
                    },
                    label = {
                      Text(
                        text = title,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    modifier = Modifier.testTag("reminder_mute_project_${proj.id}"),
                  )
                }
              }
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = {
                val defaults = AttendanceReminderConfig(mutedProjectIds = mutedIds)
                enabled = defaults.enabled
                entryBeforeText = defaults.entryBeforeMinutes.toString()
                entryAfterText = defaults.entryAfterMinutes.toString()
                entryAfterRepeatText = defaults.entryAfterRepeatMinutes.toString()
                exitBeforeText = defaults.exitBeforeMinutes.toString()
                exitRepeatText = defaults.exitAfterRepeatMinutes.toString()
                onSave(defaults)
              },
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("reset_reminder_config_button"),
            ) {
              Text("Por defecto", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Button(
              onClick = { onSave(currentDraftConfig()) },
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("save_reminder_config_button"),
            ) {
              Text("Guardar", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
      }
    }
  }
}

@Composable
private fun AppUpdateAvailableCard(
  release: AppReleaseInfo,
  installedVersionName: String,
  installedVersionCode: Int,
  downloadState: ApkDownloadState,
  onDownload: () -> Unit,
  onInstallApk: (File) -> Unit,
  onOpenDownloads: () -> Unit,
  onOpenFallbackLink: () -> Unit,
  onMarkInstalled: () -> Unit,
) {
  Surface(
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
    shape = RoundedCornerShape(18.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("profile_update_available_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.SystemUpdate,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
        )
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = if (release.mandatory) {
              "Actualización obligatoria · v${release.latestVersionName}"
            } else {
              "Nueva versión disponible · v${release.latestVersionName}"
            },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
          )
          Text(
            text = "Instalada: v$installedVersionName (código $installedVersionCode) → Nueva: código ${release.latestVersionCode}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
          )
        }
      }
      if (release.releaseNotes.isNotBlank()) {
        Text(
          text = release.releaseNotes,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
      }
      when (downloadState) {
        is ApkDownloadState.Downloading -> {
          val pct = downloadState.progressPercent
          if (pct != null) {
            LinearProgressIndicator(
              progress = { (pct / 100f).coerceIn(0f, 1f) },
              modifier = Modifier.fillMaxWidth(),
            )
          } else {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
          }
          val bytesText = buildString {
            if (downloadState.downloadedBytes > 0L) append(formatApkBytesMb(downloadState.downloadedBytes))
            if (downloadState.totalBytes > 0L) append(" / ${formatApkBytesMb(downloadState.totalBytes)}")
          }
          Text(
            text = listOfNotNull(
              pct?.let { "Descargando: $it%" } ?: "Descargando actualización…",
              bytesText.takeIf { it.isNotBlank() },
            ).joinToString(" · "),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
          )
          OutlinedButton(
            onClick = onOpenFallbackLink,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("profile_update_downloading_button"),
            shape = RoundedCornerShape(12.dp),
          ) {
            Text("Abrir enlace externo")
          }
        }
        is ApkDownloadState.Completed -> {
          if (downloadState.packageMismatch) {
            Text(
              text = "El APK descargado corresponde a otro paquete distinto y no coincide con esta aplicación.",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.error,
            )
          }
          Text(
            text = downloadState.archiveVersionCode?.let { code ->
              val vLabel = downloadState.archiveVersionName.ifBlank { release.latestVersionName }
              "APK descargado: v$vLabel (código $code). Si el instalador no se abrió, toca Instalar APK."
            } ?: "Descarga completa. Si el instalador no se abrió automáticamente, toca Instalar APK.",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = { onInstallApk(downloadState.file) },
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("profile_update_install_button"),
              shape = RoundedCornerShape(12.dp),
            ) {
              Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Instalar APK")
            }
            OutlinedButton(
              onClick = onOpenDownloads,
              modifier = Modifier
                .height(48.dp)
                .testTag("profile_update_open_downloads_button"),
              shape = RoundedCornerShape(12.dp),
            ) {
              Text("Descargas")
            }
            OutlinedButton(
              onClick = onOpenFallbackLink,
              modifier = Modifier.height(48.dp),
              shape = RoundedCornerShape(12.dp),
            ) {
              Text("Enlace")
            }
          }
        }
        is ApkDownloadState.Failed -> {
          Text(
            text = downloadState.reason,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = onDownload,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("profile_update_download_button"),
              shape = RoundedCornerShape(12.dp),
            ) {
              Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Reintentar")
            }
            OutlinedButton(
              onClick = onOpenFallbackLink,
              modifier = Modifier.height(48.dp),
              shape = RoundedCornerShape(12.dp),
            ) {
              Text("Navegador")
            }
          }
        }
        ApkDownloadState.Idle -> {
          Button(
            onClick = onDownload,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("profile_update_download_button"),
            shape = RoundedCornerShape(12.dp),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Descargar APK v${release.latestVersionName}")
          }
        }
      }
      TextButton(
        onClick = onMarkInstalled,
        modifier = Modifier
          .align(Alignment.End)
          .height(48.dp)
          .testTag("profile_update_mark_installed_button"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text("Ya tengo esta versión instalada")
      }
    }
  }
}

@Composable
private fun AppReleasePublisherCard(
  currentRelease: AppReleaseInfo?,
  installedVersionCode: Int,
  installedVersionName: String,
  expanded: Boolean,
  telegramConfigured: Boolean,
  isMutating: Boolean,
  onToggle: () -> Unit,
  onOpenPublishDialog: () -> Unit,
  onToggleNotificationsEnabled: (Boolean) -> Unit,
  onTestDownload: (String) -> Unit,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("app_release_publisher_card"),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable(onClick = onToggle),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.SystemUpdate,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Column {
            Text(
              text = "Actualización APK (Platinum)",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = if (currentRelease != null) {
                val notifSuffix = if (!currentRelease.notificationsEnabled) " · Notif. desactivada" else ""
                "Publicada: v${currentRelease.latestVersionName} (cód. ${currentRelease.latestVersionCode}) · App: v$installedVersionName$notifSuffix"
              } else {
                "Sin versión publicada · App instalada: v$installedVersionName ($installedVersionCode)"
              },
              style = MaterialTheme.typography.labelSmall,
              color = if (currentRelease != null && !currentRelease.notificationsEnabled) {
                MaterialTheme.colorScheme.error
              } else {
                MaterialTheme.colorScheme.onSurfaceVariant
              },
            )
          }
        }
        Icon(
          imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          contentDescription = if (expanded) "Contraer" else "Expandir",
        )
      }

      AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          HorizontalDivider()
          if (currentRelease != null) {
            if (!currentRelease.notificationsEnabled) {
              Surface(
                color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = "Notificación desactivada: los usuarios ya no verán el aviso para actualizar a esta versión.",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.onErrorContainer,
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
              }
            }
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = "Última publicación: v${currentRelease.latestVersionName} (código ${currentRelease.latestVersionCode})${if (currentRelease.mandatory) " · Obligatoria" else ""}",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = currentRelease.apkDownloadUrl,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.primary,
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                if (currentRelease.releaseNotes.isNotBlank()) {
                  Text(
                    text = currentRelease.releaseNotes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                if (currentRelease.publishedAtMillis > 0L) {
                  Text(
                    text = "${formatBackupDate(currentRelease.publishedAtMillis)} · ${currentRelease.publishedByEmail}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                TextButton(
                  onClick = { onTestDownload(currentRelease.apkDownloadUrl) },
                  contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp),
                ) {
                  Text("Probar enlace de descarga")
                }
              }
            }
            OutlinedButton(
              onClick = { onToggleNotificationsEnabled(!currentRelease.notificationsEnabled) },
              enabled = !isMutating,
              colors = ButtonDefaults.outlinedButtonColors(
                contentColor = if (currentRelease.notificationsEnabled) {
                  MaterialTheme.colorScheme.error
                } else {
                  MaterialTheme.colorScheme.primary
                },
              ),
              border = BorderStroke(
                width = 1.dp,
                color = if (currentRelease.notificationsEnabled) {
                  MaterialTheme.colorScheme.error.copy(alpha = 0.6f)
                } else {
                  MaterialTheme.colorScheme.primary.copy(alpha = 0.6f)
                },
              ),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("toggle_app_release_notifications_button"),
              shape = RoundedCornerShape(12.dp),
            ) {
              Icon(
                imageVector = if (currentRelease.notificationsEnabled) {
                  Icons.Rounded.NotificationsOff
                } else {
                  Icons.Rounded.NotificationsActive
                },
                contentDescription = null,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                if (currentRelease.notificationsEnabled) {
                  "Desactivar notificación de actualización"
                } else {
                  "Reactivar notificación de actualización"
                }
              )
            }
          }
          Button(
            onClick = onOpenPublishDialog,
            enabled = !isMutating,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("open_publish_release_dialog_button"),
            shape = RoundedCornerShape(12.dp),
          ) {
            Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (currentRelease == null) "Publicar actualización APK" else "Publicar nueva versión")
          }
          if (!telegramConfigured) {
            Text(
              text = "Telegram no configurado en Secrets",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun PublishAppReleaseDialog(
  currentRelease: AppReleaseInfo?,
  installedVersionCode: Int,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onPublish: (
    versionCode: Int,
    versionName: String,
    apkDownloadUrl: String,
    releaseNotes: String,
    mandatory: Boolean,
    notifyTelegram: Boolean,
    markSelfInstalled: Boolean,
  ) -> Unit,
) {
  val suggestedCode = maxOf(
    installedVersionCode + 1,
    (currentRelease?.latestVersionCode ?: installedVersionCode) + 1,
  )
  var versionCodeText by remember(currentRelease) { mutableStateOf(suggestedCode.toString()) }
  var versionNameText by remember(currentRelease) {
    mutableStateOf(
      currentRelease?.latestVersionName?.takeIf { it.isNotBlank() } ?: "1.$suggestedCode",
    )
  }
  var urlText by remember(currentRelease) { mutableStateOf(currentRelease?.apkDownloadUrl.orEmpty()) }
  var notesText by remember(currentRelease) { mutableStateOf(currentRelease?.releaseNotes.orEmpty()) }
  var mandatory by remember(currentRelease) { mutableStateOf(currentRelease?.mandatory ?: false) }
  var notifyTelegram by remember { mutableStateOf(true) }
  var markSelfInstalled by remember { mutableStateOf(false) }
  var validationError by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = { if (!isMutating) onDismiss() },
    title = { Text("Publicar actualización APK") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Versión actual instalada en este teléfono: código $installedVersionCode.",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = versionCodeText,
            onValueChange = { raw ->
              versionCodeText = raw.filter(Char::isDigit).take(7)
              validationError = null
            },
            label = { Text("Código *") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
              .weight(1f)
              .testTag("release_version_code_input"),
          )
          OutlinedTextField(
            value = versionNameText,
            onValueChange = {
              versionNameText = it.take(40)
              validationError = null
            },
            label = { Text("Versión *") },
            placeholder = { Text("1.1") },
            singleLine = true,
            modifier = Modifier
              .weight(1.2f)
              .testTag("release_version_name_input"),
          )
        }
        OutlinedTextField(
          value = urlText,
          onValueChange = {
            urlText = it.take(500)
            validationError = null
          },
          label = { Text("Enlace HTTPS del APK *") },
          placeholder = { Text("https://github.com/.../AvanceWTG.apk") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("release_url_input"),
        )
        OutlinedTextField(
          value = notesText,
          onValueChange = { notesText = it.take(400) },
          label = { Text("Novedades / notas (opcional)") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("release_notes_input"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Actualización obligatoria",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.weight(1f),
          )
          Switch(checked = mandatory, onCheckedChange = { mandatory = it })
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Avisar por Telegram",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.weight(1f),
          )
          Switch(checked = notifyTelegram, onCheckedChange = { notifyTelegram = it })
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text(
            text = "Ya tengo esta versión instalada en este teléfono",
            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.weight(1f),
          )
          Switch(
            checked = markSelfInstalled,
            onCheckedChange = { markSelfInstalled = it },
            modifier = Modifier.testTag("release_mark_self_installed_switch"),
          )
        }
        validationError?.let { err ->
          Text(
            text = err,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
    },
    confirmButton = {
      Button(
        enabled = !isMutating,
        onClick = {
          val code = versionCodeText.toIntOrNull()
          val cleanName = versionNameText.trim()
          val cleanUrl = urlText.trim()
          when {
            code == null || code !in 1..1_000_000 ->
              validationError = "Ingresa un código entero válido (1 a 1.000.000)."
            cleanName.isBlank() ->
              validationError = "Ingresa el nombre de versión (ej. 1.1)."
            cleanUrl.length < 10 || !cleanUrl.startsWith("https://") || cleanUrl.any(Char::isWhitespace) ->
              validationError = "Ingresa una URL HTTPS válida sin espacios."
            else -> onPublish(
              code,
              cleanName,
              cleanUrl,
              notesText.trim(),
              mandatory,
              notifyTelegram,
              markSelfInstalled,
            )
          }
        },
        modifier = Modifier.testTag("publish_release_confirm_button"),
      ) {
        Text(if (isMutating) "Publicando..." else "Publicar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !isMutating) {
        Text("Cancelar")
      }
    },
  )
}

private fun formatBackupDate(millis: Long): String {
  val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
  return fmt.format(Date(millis))
}

private fun formatProfileMonthTitle(monthKey: String): String {
  val parts = monthKey.split("-")
  val year = parts.getOrNull(0)?.toIntOrNull() ?: return monthKey
  val month = parts.getOrNull(1)?.toIntOrNull() ?: return monthKey
  val months = listOf(
    "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
    "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
  )
  val name = months.getOrElse(month - 1) { monthKey }
  return "$name $year"
}
