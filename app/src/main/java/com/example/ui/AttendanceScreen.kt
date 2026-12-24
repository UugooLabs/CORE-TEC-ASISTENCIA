package com.example.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditCalendar
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FreeBreakfast
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.export.AttendanceExcelExporter
import com.example.export.BitacoraExcelExporter
import com.example.location.DeviceCoordinates
import com.example.location.DeviceLocationHelper
import com.example.model.ApprovalRequestType
import com.example.model.ApprovalStatus
import com.example.model.AttendanceApprovalRequest
import com.example.model.AttendanceHistoryGroup
import com.example.model.AttendanceModality
import com.example.model.AttendanceOvertimeBreakdown
import com.example.model.AttendanceRecord
import com.example.model.AttendanceWorkType
import com.example.model.CrewMember
import com.example.model.GeneralAttendanceDayOverview
import com.example.model.GeneralCalendarDaySummary
import com.example.model.GeneralCalendarMemberStatus
import com.example.model.OvertimePolicy
import com.example.model.Project
import com.example.model.STANDALONE_BODEGA_PROJECT_ID
import com.example.model.STANDALONE_OFICINA_PROJECT_ID
import com.example.model.WorkerProfile
import com.example.model.currentTodayDateKey
import com.example.model.WorkspaceCodeCatalog
import com.example.model.approvalNotificationKey
import com.example.model.buildGeneralAttendanceDayOverview
import com.example.model.buildGeneralCalendarMonthSummary
import com.example.model.computeMonthlyAttendanceSummary
import com.example.model.computeUserMonthlyProfileStats
import com.example.model.filterMyAndMarkedAttendanceRecords
import com.example.model.formatCoordinatesLabel
import com.example.model.formatIsoDateShortDisplay
import com.example.model.formatLunchWindow
import com.example.model.formatRecordLocationSummary
import com.example.model.groupAttendanceRecordsForHistory
import com.example.model.isOfficialBodegueroMember
import com.example.model.isStandaloneAttendanceProjectId
import com.example.model.parseDateKeyCalendar
import com.example.model.resolveAssignedProjectForAttendanceMember
import com.example.model.resolveProfileDisplayName
import com.example.model.resolveWorkerProfileForIdentity
import com.example.ui.components.ManualTimePickerDialog
import com.example.ui.components.ProjectTypeBadge
import com.example.ui.components.UserAvatar
import com.example.ui.theme.CasaAccentDark
import com.example.ui.theme.CasaAccentLight
import com.example.ui.theme.CompleteGreenDark
import com.example.ui.theme.CompleteGreenLight
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.SafetyAmber
import com.example.ui.theme.SafetyAmberDark
import com.example.ui.theme.StandbyAccentDark
import com.example.ui.theme.StandbyAccentLight
import com.example.ui.theme.StandbyBgDark
import com.example.ui.theme.StandbyBgLight
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.launch

private enum class TodayClockTarget { ENTRY, EXIT }

private data class CrewConfirmRequest(
  val isEntry: Boolean,
  val initialTimeHhMm: String,
  val isManualTime: Boolean = false,
)

private data class RecordTimeEditTarget(
  val record: AttendanceRecord,
  val project: Project,
  val isEntry: Boolean,
)

private data class LinkMemberTarget(
  val legacyKey: String,
  val legacyName: String,
)

private const val SECTION_RECORDS = "records"

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttendanceScreen(
  viewModel: ProjectsViewModel,
  currentUserId: String,
  currentUserEmail: String,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
  val allRecords by viewModel.allAttendanceState.collectAsStateWithLifecycle()
  val allCrews by viewModel.allCrewsState.collectAsStateWithLifecycle()
  val allApprovalRequests by viewModel.allApprovalRequestsState.collectAsStateWithLifecycle()
  val pendingApprovalQueue by viewModel.pendingApprovalQueue.collectAsStateWithLifecycle()
  val acknowledgedApprovalKeys by viewModel.acknowledgedApprovalKeys.collectAsStateWithLifecycle()
  val workerProfiles by viewModel.workerProfilesState.collectAsStateWithLifecycle()
  val collaboratorDirectory by viewModel.collaboratorDirectory.collectAsStateWithLifecycle()
  val collapsedSections by viewModel.collapsedAttendanceSections.collectAsStateWithLifecycle()
  val manualCrewMap by viewModel.manualCrewSelectionByProject.collectAsStateWithLifecycle()
  val extraMembersMap by viewModel.extraCrewMembersByProject.collectAsStateWithLifecycle()
  val selectedProjectId by viewModel.selectedAttendanceProjectId.collectAsStateWithLifecycle()
  val overtimePolicy by viewModel.overtimePolicy.collectAsStateWithLifecycle()
  val overtimePolicyByProject by viewModel.overtimePolicyByProject.collectAsStateWithLifecycle()
  val attendanceMarkingSettings by viewModel.attendanceMarkingSettings.collectAsStateWithLifecycle()
  val workspaceCodeCatalog by viewModel.workspaceCodeCatalog.collectAsStateWithLifecycle()
  val selectedMonth by viewModel.selectedAttendanceMonth.collectAsStateWithLifecycle()
  val capabilities by viewModel.effectiveCapabilities.collectAsStateWithLifecycle()
  val isAttendanceAdvancedMode by viewModel.isAttendanceAdvancedMode.collectAsStateWithLifecycle()
  val attendanceBitacoras by viewModel.attendanceBitacorasState.collectAsStateWithLifecycle()
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
  var bitacoraSelectedDateKey by remember { mutableStateOf(currentTodayDateKey()) }
  var showPlatinumGpsMap by remember { mutableStateOf(false) }

  BackHandler(enabled = showPlatinumGpsMap && capabilities.isPlatinumEffective) {
    showPlatinumGpsMap = false
  }

  BackHandler(enabled = !showPlatinumGpsMap && isAttendanceAdvancedMode && capabilities.isPlatinumEffective) {
    viewModel.setAttendanceAdvancedMode(false)
  }

  val queuedApprovalKeys = remember(pendingApprovalQueue) {
    pendingApprovalQueue.map { "${it.projectId}_${it.requestId}" }.toSet()
  }

  val unreadApprovalConfirmations = remember(allApprovalRequests, acknowledgedApprovalKeys, currentUserEmail) {
    val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    if (cleanEmail.isBlank()) emptyList()
    else allApprovalRequests.filter { req ->
      req.requesterEmail.equals(cleanEmail, ignoreCase = true) &&
        req.resolvedStatus != ApprovalStatus.PENDING &&
        approvalNotificationKey(req) !in acknowledgedApprovalKeys
    }.sortedByDescending { it.resolvedAtMillis.coerceAtLeast(it.requestedAtMillis) }
  }

  val myPendingApprovalRequests = remember(allApprovalRequests, currentUserEmail) {
    val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
    if (cleanEmail.isBlank()) emptyList()
    else allApprovalRequests.filter { req ->
      req.resolvedStatus == ApprovalStatus.PENDING &&
        (req.requesterEmail.equals(cleanEmail, ignoreCase = true) ||
          req.targetUserEmail.equals(cleanEmail, ignoreCase = true))
    }.sortedByDescending { it.requestedAtMillis }
  }

  val snackbarHostState = remember { SnackbarHostState() }
  val scope = rememberCoroutineScope()
  val activeProjects = (projectsState as? UiState.Success)?.data ?: emptyList()
  val projectsById = remember(activeProjects) { activeProjects.associateBy { it.id } }

  val selectedProject = remember(activeProjects, selectedProjectId) {
    activeProjects.firstOrNull { it.id == selectedProjectId } ?: activeProjects.firstOrNull()
  }
  val selectedProjectPolicy = remember(selectedProject, overtimePolicyByProject, overtimePolicy) {
    viewModel.policyForProject(selectedProject?.id, overtimePolicyByProject, overtimePolicy)
  }

  val isAdminPlatinumOrGold = capabilities.isNonCorporateAdmin
  val isCorporateSolo = capabilities.isCorporateSolo
  val isBodegueroSolo = capabilities.isBodegueroSolo
  val isSoloRestricted = capabilities.isSoloRestrictedAttendance
  val standaloneClockProject = remember(
    isCorporateSolo,
    isBodegueroSolo,
    currentUserEmail,
    workerProfiles,
    projectsState,
  ) {
    if (isSoloRestricted) {
      viewModel.standaloneProjectForCurrentUser(isCorporate = isCorporateSolo)
    } else null
  }
  val effectiveClockProject = if (isSoloRestricted) standaloneClockProject else selectedProject

  var todayManualTarget by remember { mutableStateOf<TodayClockTarget?>(null) }
  var crewConfirmRequest by remember { mutableStateOf<CrewConfirmRequest?>(null) }
  var selectedTodayWorkType by remember {
    mutableStateOf(
      when {
        isCorporateSolo -> AttendanceWorkType.OFICINA
        isBodegueroSolo -> AttendanceWorkType.BODEGA
        else -> AttendanceWorkType.PROYECTO
      }
    )
  }
  var selectedTodayCustomActivityId by remember { mutableStateOf("") }
  var selectedTodayModality by remember { mutableStateOf(AttendanceModality.NORMAL) }

  LaunchedEffect(isCorporateSolo, isBodegueroSolo, isAdminPlatinumOrGold, attendanceMarkingSettings, currentUserEmail) {
    val allowed = AttendanceWorkType.selectableTypesFor(
      isCorporateSolo = isCorporateSolo,
      isBodegueroSolo = isBodegueroSolo,
      includeProyecto = !isSoloRestricted,
      markingSettings = attendanceMarkingSettings,
      userEmail = currentUserEmail,
      includeOficina = isAdminPlatinumOrGold,
    )
    if (selectedTodayWorkType != AttendanceWorkType.CUSTOM && selectedTodayWorkType !in allowed) {
      selectedTodayWorkType = allowed.firstOrNull() ?: AttendanceWorkType.PROYECTO
    }
    if (isSoloRestricted) {
      selectedTodayModality = AttendanceModality.NORMAL
    }
  }
  val lazyListState = rememberLazyListState()
  var showTodayLunchDialog by remember { mutableStateOf(false) }
  var showCustomTodayLunchPicker by remember { mutableStateOf(false) }
  var showPastAttendanceDialog by remember { mutableStateOf(false) }
  var pastDialogInitialDateKey by remember { mutableStateOf<String?>(null) }
  var pastDialogInitialMembers by remember { mutableStateOf<List<CrewMember>?>(null) }
  var pastDialogTargetProject by remember { mutableStateOf<Project?>(null) }
  var pastDialogWorkTypeOverride by remember { mutableStateOf<AttendanceWorkType?>(null) }
  var pastDialogCustomActivityIdOverride by remember { mutableStateOf<String?>(null) }
  var pastDialogModalityOverride by remember { mutableStateOf<AttendanceModality?>(null) }
  var pastDialogExistingRecord by remember { mutableStateOf<AttendanceRecord?>(null) }
  var pastDialogIsModifyMode by remember { mutableStateOf(false) }
  var showAddFichaMemberDialog by remember { mutableStateOf(false) }
  var showOvertimeConfigDialog by remember { mutableStateOf(false) }
  var exportedExcelFile by remember { mutableStateOf<File?>(null) }
  var recordEditTarget by remember { mutableStateOf<RecordTimeEditTarget?>(null) }
  var recordLunchEditTarget by remember { mutableStateOf<Pair<AttendanceRecord, Project>?>(null) }
  var showCustomRecordLunchPicker by remember { mutableStateOf(false) }
  var recordToDelete by remember { mutableStateOf<AttendanceRecord?>(null) }
  var linkMemberTarget by remember { mutableStateOf<LinkMemberTarget?>(null) }
  var profileStatsTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
  var approverPendingExpanded by remember { mutableStateOf(true) }
  var attendanceRejectTarget by remember { mutableStateOf<AttendanceApprovalRequest?>(null) }
  var attendanceRejectReason by remember { mutableStateOf("") }

  var currentCoords by remember { mutableStateOf<DeviceCoordinates?>(null) }
  var isLocatingLocation by remember { mutableStateOf(false) }
  var hasLocationPermission by remember {
    mutableStateOf(DeviceLocationHelper.hasLocationPermission(context))
  }
  var isLocationServiceEnabled by remember {
    mutableStateOf(DeviceLocationHelper.isLocationServiceEnabled(context))
  }
  var locationAttemptSeq by remember { mutableStateOf(0) }

  val refreshLocationOnly: () -> Unit = {
    if (!isLocatingLocation) {
      scope.launch {
        isLocationServiceEnabled = DeviceLocationHelper.isLocationServiceEnabled(context)
        isLocatingLocation = true
        val coords = DeviceLocationHelper.fetchBestCurrentLocation(context)
        if (coords != null) {
          currentCoords = coords
        }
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
    if (granted) {
      refreshLocationOnly()
    } else {
      locationAttemptSeq += 1
    }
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

  LaunchedEffect(Unit) {
    if (DeviceLocationHelper.hasLocationPermission(context)) {
      refreshLocationOnly()
    }
  }

  val saveExcelLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument(AttendanceExcelExporter.XLSX_MIME_TYPE),
  ) { destUri ->
    val srcFile = exportedExcelFile ?: return@rememberLauncherForActivityResult
    if (destUri != null) {
      runCatching {
        context.contentResolver.openOutputStream(destUri)?.use { out ->
          srcFile.inputStream().use { input -> input.copyTo(out) }
        } ?: error("No se pudo abrir la ubicación elegida")
      }.onSuccess {
        Toast.makeText(context, "Excel guardado correctamente", Toast.LENGTH_SHORT).show()
        exportedExcelFile = null
      }.onFailure { err ->
        Toast.makeText(context, err.localizedMessage ?: "No se pudo guardar el Excel", Toast.LENGTH_SHORT).show()
      }
    }
  }

  LaunchedEffect(feedback) {
    val msg = feedback ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearFeedback()
  }

  val personalSummary = remember(
    allRecords,
    selectedMonth,
    currentUserId,
    currentUserEmail,
    overtimePolicy,
    overtimePolicyByProject,
    workerProfiles,
  ) {
    computeMonthlyAttendanceSummary(
      records = allRecords,
      monthKey = selectedMonth,
      filterUserId = currentUserId,
      filterUserEmail = currentUserEmail,
      overtimePolicy = overtimePolicy,
      policyByProject = overtimePolicyByProject,
      workerProfiles = workerProfiles,
    )
  }

  val myAndMarkedMonthRecords = remember(allRecords, selectedMonth, currentUserId, currentUserEmail, workerProfiles) {
    filterMyAndMarkedAttendanceRecords(
      records = allRecords,
      monthKey = selectedMonth,
      currentUserId = currentUserId,
      currentUserEmail = currentUserEmail,
      workerProfiles = workerProfiles,
    )
  }
  val groupedHistoryRecords = remember(myAndMarkedMonthRecords) {
    groupAttendanceRecordsForHistory(myAndMarkedMonthRecords)
  }

  val todayKey = viewModel.todayDateKey()
  var generalMonthKey by remember { mutableStateOf(todayKey.take(7)) }
  var generalSelectedDateKey by remember { mutableStateOf(todayKey) }
  LaunchedEffect(todayKey) {
    if (generalSelectedDateKey < todayKey && generalMonthKey == generalSelectedDateKey.take(7)) {
      generalSelectedDateKey = todayKey
      generalMonthKey = todayKey.take(7)
    }
  }

  val generalCalendarMonthMap = remember(
    isAdminPlatinumOrGold,
    generalMonthKey,
    workerProfiles,
    activeProjects,
    allRecords,
    allApprovalRequests,
    workspaceCodeCatalog,
  ) {
    if (!isAdminPlatinumOrGold) {
      emptyMap()
    } else {
      buildGeneralCalendarMonthSummary(
        monthKey = generalMonthKey,
        workerProfiles = workerProfiles,
        projects = activeProjects,
        allRecords = allRecords,
        allApprovalRequests = allApprovalRequests,
        codeCatalog = workspaceCodeCatalog,
      )
    }
  }

  val generalDayOverview = remember(
    isAdminPlatinumOrGold,
    generalSelectedDateKey,
    workerProfiles,
    activeProjects,
    allRecords,
    allApprovalRequests,
    workspaceCodeCatalog,
  ) {
    if (!isAdminPlatinumOrGold) {
      GeneralAttendanceDayOverview(
        dateKey = generalSelectedDateKey,
        displayDate = formatIsoDateShortDisplay(generalSelectedDateKey),
        markingMembers = emptyList(),
        unmarkedMembers = emptyList(),
      )
    } else {
      buildGeneralAttendanceDayOverview(
        dateKey = generalSelectedDateKey,
        workerProfiles = workerProfiles,
        projects = activeProjects,
        allRecords = allRecords,
        allApprovalRequests = allApprovalRequests,
        codeCatalog = workspaceCodeCatalog,
      )
    }
  }

  val todayRecordsForSelected = remember(allRecords, effectiveClockProject, todayKey, isSoloRestricted, currentUserId, currentUserEmail, workerProfiles) {
    effectiveClockProject?.let { proj ->
      allRecords.filter {
        it.projectId == proj.id &&
          it.dateKey == todayKey &&
          (!isSoloRestricted || it.belongsToUser(currentUserId, currentUserEmail, workerProfiles = workerProfiles))
      }
    } ?: emptyList()
  }
  val todayPendingForSelected = remember(allApprovalRequests, effectiveClockProject, todayKey, isSoloRestricted, currentUserEmail, workerProfiles) {
    effectiveClockProject?.let { proj ->
      val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
      allApprovalRequests.filter { req ->
        req.projectId == proj.id &&
          req.dateKey == todayKey &&
          req.resolvedStatus == ApprovalStatus.PENDING &&
          (
            !isSoloRestricted ||
              req.requesterEmail.equals(cleanEmail, ignoreCase = true) ||
              req.targetUserEmail.equals(cleanEmail, ignoreCase = true)
          )
      }
    } ?: emptyList()
  }
  val pendingUploadCountToday = remember(allRecords, myPendingApprovalRequests) {
    allRecords.count { it.hasPendingWrites } +
      myPendingApprovalRequests.count { it.hasPendingWrites }
  }

  val isActivityCrewAllowed = selectedTodayWorkType.allowsCrewSelection
  val effectiveSoloForSelection = isSoloRestricted || !isActivityCrewAllowed

  val (activeCrew, _) = remember(
    effectiveClockProject,
    effectiveSoloForSelection,
    manualCrewMap,
    extraMembersMap,
    allRecords,
    todayKey,
    workerProfiles,
  ) {
    when {
      effectiveSoloForSelection -> listOf(viewModel.defaultSelfCrewMember()) to false
      effectiveClockProject != null ->
        viewModel.resolvedCrewForDate(effectiveClockProject, todayKey, manualCrewMap, allRecords, workerProfiles)
      else -> emptyList<CrewMember>() to false
    }
  }

  val predefinedMembers = remember(
    effectiveClockProject,
    effectiveSoloForSelection,
    extraMembersMap,
    workerProfiles,
  ) {
    when {
      effectiveSoloForSelection -> listOf(viewModel.defaultSelfCrewMember())
      effectiveClockProject != null -> viewModel.predefinedMembersForProject(
        project = effectiveClockProject,
        extraMembers = extraMembersMap[effectiveClockProject.id].orEmpty(),
        workerProfiles = workerProfiles,
      )
      else -> emptyList()
    }
  }

  val isRecordsCollapsed = SECTION_RECORDS in collapsedSections
  val actionablePendingApprovals = remember(
    allApprovalRequests,
    activeProjects,
    capabilities.activePreview,
    capabilities.canApproveSupervisorInbox,
    queuedApprovalKeys,
  ) {
    if (!capabilities.canApproveSupervisorInbox) emptyList()
    else allApprovalRequests.filter { req ->
      req.isPending &&
        "${req.projectId}_${req.id}" !in queuedApprovalKeys &&
        run {
          val proj = viewModel.resolveProjectForRecordOrRequest(req.projectId, req.adminEmails)
          proj != null && viewModel.effectiveIsApproverAdmin(proj, capabilities.activePreview)
        }
    }.sortedByDescending { it.requestedAtMillis }
  }

  Scaffold(
    modifier = modifier,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = if (isAttendanceAdvancedMode && capabilities.isPlatinumEffective) "Asistencia · Avanzado" else "Asistencia",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        actions = {
          if (capabilities.isPlatinumEffective) {
            FilledTonalButton(
              onClick = { viewModel.setAttendanceAdvancedMode(!isAttendanceAdvancedMode) },
              contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
              shape = RoundedCornerShape(12.dp),
              colors = ButtonDefaults.filledTonalButtonColors(
                containerColor = if (isAttendanceAdvancedMode) {
                  MaterialTheme.colorScheme.primary
                } else {
                  MaterialTheme.colorScheme.primaryContainer
                },
                contentColor = if (isAttendanceAdvancedMode) {
                  MaterialTheme.colorScheme.onPrimary
                } else {
                  MaterialTheme.colorScheme.onPrimaryContainer
                },
              ),
              modifier = Modifier
                .padding(end = 10.dp)
                .heightIn(min = 48.dp)
                .testTag("attendance_advanced_mode_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = if (isAttendanceAdvancedMode) "Modo Clásico" else "Modo Avanzado",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
              )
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
      val todayClockSlot: @Composable () -> Unit = {
        if (effectiveClockProject == null) {
          Card(
            modifier = Modifier
              .fillMaxWidth()
              .testTag("today_clock_card"),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Text(
              text = "Sin proyectos asignados.",
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(18.dp),
            )
          }
        } else {
          TodayClockCard(
            projects = if (isSoloRestricted) emptyList() else activeProjects,
            selectedProject = effectiveClockProject,
            selectedWorkType = selectedTodayWorkType,
            selectedCustomActivityId = selectedTodayCustomActivityId,
            selectedModality = if (isSoloRestricted) AttendanceModality.NORMAL else selectedTodayModality,
            todayRecordsForProject = todayRecordsForSelected,
            todayPendingRequestsForSelected = todayPendingForSelected,
            isMutating = isMutating,
            pendingUploadCountToday = pendingUploadCountToday,
            isCorporateSolo = isCorporateSolo,
            isBodegueroSolo = isBodegueroSolo,
            includeOficina = isAdminPlatinumOrGold,
            isAttendanceExempt = !isSoloRestricted && effectiveClockProject.isAttendanceExempt(currentUserEmail),
            isApproverForSelected = viewModel.effectiveIsApproverAdmin(effectiveClockProject, capabilities.activePreview),
            currentUserEmail = currentUserEmail,
            markingSettings = attendanceMarkingSettings,
            codeCatalog = workspaceCodeCatalog,
            onSelectProject = { proj ->
              if (!isSoloRestricted) {
                selectedTodayWorkType = AttendanceWorkType.PROYECTO
                selectedTodayCustomActivityId = ""
                viewModel.selectAttendanceProject(proj.id)
              }
            },
            onSelectFixedWorkType = { wt ->
              selectedTodayWorkType = wt
              selectedTodayCustomActivityId = ""
              selectedTodayModality = AttendanceModality.NORMAL
            },
            onSelectCustomActivity = { custom ->
              selectedTodayWorkType = AttendanceWorkType.CUSTOM
              selectedTodayCustomActivityId = custom.id
              selectedTodayModality = AttendanceModality.NORMAL
            },
            onSelectModality = { mod ->
              selectedTodayModality = if (!isSoloRestricted && selectedTodayWorkType == AttendanceWorkType.PROYECTO) {
                mod
              } else {
                AttendanceModality.NORMAL
              }
            },
            onTapEntry = {
              if (!viewModel.isValidAttendanceActor(workerProfiles)) {
                Toast.makeText(
                  context,
                  "Tu ficha de personal debe tener correo y código asignado para registrar asistencia",
                  Toast.LENGTH_LONG,
                ).show()
              } else {
                requestOrRefreshLocation()
                val nowStr = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                crewConfirmRequest = CrewConfirmRequest(isEntry = true, initialTimeHhMm = nowStr)
              }
            },
            onLongPressEntry = {
              if (!viewModel.isValidAttendanceActor(workerProfiles)) {
                Toast.makeText(
                  context,
                  "Tu ficha de personal debe tener correo y código asignado para registrar asistencia",
                  Toast.LENGTH_LONG,
                ).show()
              } else {
                requestOrRefreshLocation()
                todayManualTarget = TodayClockTarget.ENTRY
              }
            },
            onTapLunch = {
              if (!viewModel.isValidAttendanceActor(workerProfiles)) {
                Toast.makeText(
                  context,
                  "Tu ficha de personal debe tener correo y código asignado para registrar almuerzo",
                  Toast.LENGTH_LONG,
                ).show()
              } else {
                showTodayLunchDialog = true
              }
            },
            onTapExit = {
              if (!viewModel.isValidAttendanceActor(workerProfiles)) {
                Toast.makeText(
                  context,
                  "Tu ficha de personal debe tener correo y código asignado para marcar salida",
                  Toast.LENGTH_LONG,
                ).show()
                return@TodayClockCard
              }
              viewModel.prepareCrewSelectionForExit(
                project = effectiveClockProject,
                dateKey = todayKey,
                workType = selectedTodayWorkType,
                customActivityId = selectedTodayCustomActivityId,
              )
              requestOrRefreshLocation()
              val nowStr = SimpleDateFormat("HH:mm", Locale.US).format(Date())
              crewConfirmRequest = CrewConfirmRequest(isEntry = false, initialTimeHhMm = nowStr)
            },
            onLongPressExit = {
              if (!viewModel.isValidAttendanceActor(workerProfiles)) {
                Toast.makeText(
                  context,
                  "Tu ficha de personal debe tener correo y código asignado para marcar salida",
                  Toast.LENGTH_LONG,
                ).show()
                return@TodayClockCard
              }
              viewModel.prepareCrewSelectionForExit(
                project = effectiveClockProject,
                dateKey = todayKey,
                workType = selectedTodayWorkType,
                customActivityId = selectedTodayCustomActivityId,
              )
              requestOrRefreshLocation()
              todayManualTarget = TodayClockTarget.EXIT
            },
            onOpenPastDialog = {
              if (!viewModel.isValidAttendanceActor(workerProfiles)) {
                Toast.makeText(
                  context,
                  "Tu ficha de personal debe tener correo y código asignado para registrar fechas",
                  Toast.LENGTH_LONG,
                ).show()
              } else {
                pastDialogInitialDateKey = null
                pastDialogInitialMembers = null
                pastDialogTargetProject = null
                pastDialogWorkTypeOverride = null
                pastDialogCustomActivityIdOverride = null
                pastDialogModalityOverride = null
                pastDialogExistingRecord = null
                pastDialogIsModifyMode = false
                requestOrRefreshLocation()
                showPastAttendanceDialog = true
              }
            },
          )
        }
      }

      if (showPlatinumGpsMap && capabilities.isPlatinumEffective) {
        AttendanceGpsMapScreen(
          activeProjects = activeProjects,
          allRecords = allRecords,
          workerProfiles = workerProfiles,
          initialProjectId = selectedProjectId ?: effectiveClockProject?.id,
          onBack = { showPlatinumGpsMap = false },
          modifier = Modifier.widthIn(max = 840.dp).fillMaxSize(),
        )
      } else if (isAttendanceAdvancedMode && capabilities.isPlatinumEffective) {
        AttendanceBitacoraView(
          activeProjects = activeProjects,
          selectedProject = effectiveClockProject,
          workerProfiles = workerProfiles,
          allRecords = allRecords,
          bitacoras = attendanceBitacoras,
          selfMember = viewModel.defaultSelfCrewMember(),
          currentCoords = currentCoords,
          onSelectDateKey = { bitacoraSelectedDateKey = it },
          selectedDateKey = bitacoraSelectedDateKey,
          onSaveSegments = { member, dateKey, displayDate, monthKey, segments, fallbackProj, feedbackLabel ->
            viewModel.saveBitacoraSegmentsAndSyncClassic(
              member = member,
              dateKey = dateKey,
              displayDate = displayDate,
              monthKey = monthKey,
              segments = segments,
              fallbackProject = fallbackProj,
              latitude = currentCoords?.latitude,
              longitude = currentCoords?.longitude,
              feedbackLabel = feedbackLabel,
            )
          },
          onExportBitacoraExcel = { exportMonthKey ->
            runCatching {
              BitacoraExcelExporter.writeWorkbookToCache(
                context = context,
                bitacoras = attendanceBitacoras,
                monthKey = exportMonthKey,
              )
            }.onSuccess { file ->
              exportedExcelFile = file
            }.onFailure { err ->
              Toast.makeText(
                context,
                err.localizedMessage ?: "Error al generar Excel Hoja Ingreso",
                Toast.LENGTH_SHORT,
              ).show()
            }
          },
          onExitAdvancedMode = { viewModel.setAttendanceAdvancedMode(false) },
          todayClockCardContent = todayClockSlot,
        )
      } else {
        LazyColumn(
          state = lazyListState,
          modifier = Modifier
            .widthIn(max = 760.dp)
            .fillMaxSize(),
          contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        if (unreadApprovalConfirmations.isNotEmpty()) {
          item {
            AttendanceResolutionBanner(
              resolutions = unreadApprovalConfirmations,
              onDismissAll = {
                viewModel.acknowledgeApprovalNotifications(
                  unreadApprovalConfirmations.map(::approvalNotificationKey),
                )
              },
            )
          }
        }

        // 1. Marcar asistencia de hoy (estático, siempre visible arriba)
        item {
          todayClockSlot()
        }

        if (myPendingApprovalRequests.isNotEmpty()) {
          item {
            val isDark = LocalIsDarkTheme.current
            val amberColor = if (isDark) SafetyAmberDark else SafetyAmber
            Card(
              modifier = Modifier
                .fillMaxWidth()
                .testTag("my_pending_requests_card"),
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = "Mis solicitudes pendientes (${myPendingApprovalRequests.size})",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                myPendingApprovalRequests.take(5).forEach { req ->
                  val isSyncPending = req.hasPendingWrites
                  val statusLabel = if (isSyncPending) "Auto-sync" else "Pendiente"
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                      ) {
                        Text(
                          text = "${req.displayDate.ifBlank { req.dateKey }} · ${req.targetUserName.ifBlank { req.targetUserEmail }}",
                          style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                          text = req.projectName,
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        if (req.entryTime.isNotBlank() || req.exitTime.isNotBlank()) {
                          HighlightedEntryExitRow(
                            entryTime = req.entryTime,
                            exitTime = req.exitTime,
                          )
                        } else {
                          Text(
                            text = req.resolvedWorkType.label,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                          )
                        }
                      }
                      Spacer(modifier = Modifier.width(8.dp))
                      Surface(
                        color = amberColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp),
                      ) {
                        Text(
                          text = statusLabel,
                          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                          color = amberColor,
                          modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        )
                      }
                    }
                  }
                }
              }
            }
          }
        }

        if (capabilities.canApproveSupervisorInbox) {
          item {
            AttendancePendingApprovalsCard(
              pendingRequests = actionablePendingApprovals,
              todayDateKey = todayKey,
              offlineQueuedCount = pendingApprovalQueue.size,
              expanded = approverPendingExpanded,
              onToggleExpanded = { approverPendingExpanded = !approverPendingExpanded },
              isMutating = isMutating,
              onApprove = { viewModel.approveAttendanceRequest(it) },
              onReject = { req ->
                attendanceRejectReason = ""
                attendanceRejectTarget = req
              },
            )
          }
        }

        // 1.5 Solo Administrativo Platinum: Mapa GPS de Marcaciones por Proyecto y Bodega
        if (capabilities.isPlatinumEffective) {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.LocationOn,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(26.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Mapa GPS de Marcaciones",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = "Por proyecto y bodega · Diario / Semanal / Mensual",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Button(
                  onClick = { showPlatinumGpsMap = true },
                  modifier = Modifier
                    .height(48.dp)
                    .testTag("open_platinum_gps_map_button"),
                  shape = RoundedCornerShape(12.dp),
                ) {
                  Text("Abrir")
                }
              }
            }
          }
        }

        // 2. Solo Administrativo Platinum y Gold: Reporte Excel + Calendario General
        if (isAdminPlatinumOrGold) {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Description,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(26.dp),
                )
                Text(
                  text = "Reporte Mensual (Excel)",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  modifier = Modifier.weight(1f),
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                OutlinedButton(
                  onClick = {
                    runCatching {
                      AttendanceExcelExporter.writeWorkbookToCache(
                        context = context,
                        records = allRecords,
                        policyByProject = overtimePolicyByProject,
                        defaultPolicy = overtimePolicy,
                        projects = activeProjects,
                        workerProfiles = workerProfiles,
                        approvalRequests = allApprovalRequests,
                        codeCatalog = workspaceCodeCatalog,
                      )
                    }.onSuccess { file ->
                      exportedExcelFile = file
                    }.onFailure { err ->
                      Toast.makeText(
                        context,
                        err.localizedMessage ?: "Error al generar Excel",
                        Toast.LENGTH_SHORT,
                      ).show()
                    }
                  },
                  modifier = Modifier
                    .height(48.dp)
                    .testTag("export_excel_button"),
                  shape = RoundedCornerShape(12.dp),
                ) {
                  Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Descargar")
                }
              }
            }
          }

          item {
            AttendanceStatusLegendBar()
          }

          item {
            fun handleGeneralCalendarMemberClick(status: GeneralCalendarMemberStatus) {
              if (generalSelectedDateKey > todayKey) {
                Toast.makeText(
                  context,
                  "No puedes registrar horas en fechas futuras",
                  Toast.LENGTH_SHORT,
                ).show()
                generalMonthKey = todayKey.take(7)
                generalSelectedDateKey = todayKey
                return
              }
              val targetProjId = status.assignedProjectId.ifBlank {
                resolveAssignedProjectForAttendanceMember(
                  memberEmail = status.email,
                  preferredProjectId = "",
                  activeProjects = activeProjects,
                  workerProfiles = workerProfiles,
                )
              }
              val crewMember = CrewMember(
                email = status.email,
                displayName = status.displayName,
                userCode = status.userCode,
              )
              val resolvedProject: Project? = when (targetProjId) {
                STANDALONE_OFICINA_PROJECT_ID -> viewModel.standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID)
                STANDALONE_BODEGA_PROJECT_ID -> viewModel.standaloneScheduleTarget(STANDALONE_BODEGA_PROJECT_ID)
                else -> projectsById[targetProjId] ?: activeProjects.firstOrNull()
              }
              val resolvedWorkType = when (targetProjId) {
                STANDALONE_OFICINA_PROJECT_ID -> AttendanceWorkType.OFICINA
                STANDALONE_BODEGA_PROJECT_ID -> AttendanceWorkType.BODEGA
                else -> AttendanceWorkType.PROYECTO
              }
              val existingRec = allRecords.firstOrNull { rec ->
                !rec.id.startsWith("auto_") &&
                  rec.dateKey == generalSelectedDateKey &&
                  rec.belongsToUser("", status.email, status.userCode, workerProfiles) &&
                  (rec.entryTime.isNotBlank() || rec.exitTime.isNotBlank() || rec.resolvedWorkType == AttendanceWorkType.CASA)
              }
              val modalProject = existingRec?.let { rec ->
                projectsById[rec.projectId]
                  ?: viewModel.resolveProjectForRecordOrRequest(rec.projectId, rec.adminEmails)
                  ?: if (isStandaloneAttendanceProjectId(rec.projectId)) {
                    viewModel.standaloneScheduleTarget(rec.projectId)
                  } else null
              } ?: resolvedProject ?: effectiveClockProject ?: activeProjects.firstOrNull()

              pastDialogTargetProject = modalProject
              pastDialogInitialDateKey = generalSelectedDateKey
              pastDialogInitialMembers = listOf(crewMember)
              pastDialogExistingRecord = existingRec
              pastDialogIsModifyMode = existingRec != null
              pastDialogWorkTypeOverride = existingRec?.resolvedWorkType ?: resolvedWorkType
              pastDialogCustomActivityIdOverride = existingRec?.customActivityId ?: ""
              pastDialogModalityOverride = existingRec?.resolvedModality ?: AttendanceModality.NORMAL
              requestOrRefreshLocation()
              showPastAttendanceDialog = true
            }

            GeneralAttendanceCalendarCard(
              monthKey = generalMonthKey,
              selectedDateKey = generalSelectedDateKey,
              todayKey = todayKey,
              monthSummary = generalCalendarMonthMap,
              dayOverview = generalDayOverview,
              onPrevMonth = {
                generalMonthKey = shiftMonthKey(generalMonthKey, -1)
              },
              onNextMonth = {
                generalMonthKey = shiftMonthKey(generalMonthKey, 1)
              },
              onJumpToToday = {
                generalMonthKey = todayKey.take(7)
                generalSelectedDateKey = todayKey
              },
              onSelectDate = { dk -> generalSelectedDateKey = dk },
              onRegisterHoursForSelectedDate = {
                pastDialogInitialDateKey = generalSelectedDateKey
                pastDialogInitialMembers = null
                pastDialogTargetProject = null
                pastDialogWorkTypeOverride = null
                pastDialogCustomActivityIdOverride = null
                pastDialogModalityOverride = null
                pastDialogExistingRecord = null
                pastDialogIsModifyMode = false
                requestOrRefreshLocation()
                showPastAttendanceDialog = true
              },
              onClickMarkingMember = { status -> handleGeneralCalendarMemberClick(status) },
              onClickUnmarkedMember = { status -> handleGeneralCalendarMemberClick(status) },
            )
          }
        }

        // 3. Para todos: Calendario inline de ficha laboral (usuarios estándar) o acceso rápido (Gold/Platinum)
        if (!isAdminPlatinumOrGold) {
          item {
            val selfMember = remember(workerProfiles, currentUserEmail) {
              viewModel.defaultSelfCrewMember()
            }
            val selfStats = remember(
              allRecords,
              selectedMonth,
              currentUserId,
              currentUserEmail,
              overtimePolicy,
              overtimePolicyByProject,
              activeProjects,
              workerProfiles,
              selfMember,
            ) {
              computeUserMonthlyProfileStats(
                allRecords = allRecords,
                monthKey = selectedMonth,
                targetUserId = currentUserId,
                targetUserEmail = currentUserEmail,
                targetDisplayName = selfMember.bestLabel(),
                defaultPolicy = overtimePolicy,
                policyByProject = overtimePolicyByProject,
                projects = activeProjects,
                workerProfiles = workerProfiles,
                targetUserCode = selfMember.userCode,
              )
            }
            Card(
              modifier = Modifier
                .fillMaxWidth()
                .testTag("inline_user_calendar_card"),
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                UserMonthlyProfileContent(
                  stats = selfStats,
                  monthTitle = formatMonthTitle(selectedMonth),
                  onPrevMonth = { viewModel.shiftAttendanceMonth(-1) },
                  onNextMonth = { viewModel.shiftAttendanceMonth(1) },
                  showMonthHeader = true,
                  workerProfiles = workerProfiles,
                  projects = activeProjects,
                  todayKey = todayKey,
                  showLocationSummary = isAdminPlatinumOrGold,
                  onRegisterHoursForDate = { dk ->
                    val assignedId = if (isCorporateSolo) {
                      STANDALONE_OFICINA_PROJECT_ID
                    } else {
                      resolveAssignedProjectForAttendanceMember(
                        memberEmail = currentUserEmail,
                        preferredProjectId = effectiveClockProject?.id ?: "",
                        activeProjects = activeProjects,
                        workerProfiles = workerProfiles,
                      )
                    }
                    val assignedProj = when (assignedId) {
                      STANDALONE_OFICINA_PROJECT_ID -> viewModel.standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID)
                      STANDALONE_BODEGA_PROJECT_ID -> viewModel.standaloneScheduleTarget(STANDALONE_BODEGA_PROJECT_ID)
                      else -> projectsById[assignedId] ?: effectiveClockProject ?: activeProjects.firstOrNull()
                    }
                    val assignedWt = when (assignedId) {
                      STANDALONE_OFICINA_PROJECT_ID -> AttendanceWorkType.OFICINA
                      STANDALONE_BODEGA_PROJECT_ID -> AttendanceWorkType.BODEGA
                      else -> if (isCorporateSolo) AttendanceWorkType.OFICINA else AttendanceWorkType.PROYECTO
                    }
                    pastDialogTargetProject = assignedProj
                    pastDialogWorkTypeOverride = assignedWt
                    pastDialogCustomActivityIdOverride = ""
                    pastDialogModalityOverride = AttendanceModality.NORMAL
                    pastDialogExistingRecord = null
                    pastDialogIsModifyMode = false
                    pastDialogInitialDateKey = dk
                    pastDialogInitialMembers = if (currentUserEmail.isNotBlank()) listOf(selfMember) else null
                    requestOrRefreshLocation()
                    showPastAttendanceDialog = true
                  },
                  onModifyDateHours = { day ->
                    val existingRec = day.records.firstOrNull {
                      !it.id.startsWith("auto_") &&
                        (it.entryTime.isNotBlank() || it.exitTime.isNotBlank() || it.resolvedWorkType == AttendanceWorkType.CASA)
                    }
                    if (existingRec != null) {
                      val clampedToOficina = isCorporateSolo && existingRec.resolvedWorkType == AttendanceWorkType.PROYECTO
                      val targetProj = if (clampedToOficina) {
                        standaloneClockProject ?: viewModel.standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID)
                      } else {
                        projectsById[existingRec.projectId]
                          ?: viewModel.resolveProjectForRecordOrRequest(existingRec.projectId, existingRec.adminEmails)
                          ?: if (isStandaloneAttendanceProjectId(existingRec.projectId)) {
                            viewModel.standaloneScheduleTarget(existingRec.projectId)
                          } else null
                      }
                      pastDialogTargetProject = targetProj
                      pastDialogWorkTypeOverride = if (clampedToOficina) AttendanceWorkType.OFICINA else existingRec.resolvedWorkType
                      pastDialogCustomActivityIdOverride = existingRec.customActivityId
                      pastDialogModalityOverride = if (clampedToOficina) AttendanceModality.NORMAL else existingRec.resolvedModality
                      pastDialogExistingRecord = existingRec
                      pastDialogIsModifyMode = true
                      pastDialogInitialDateKey = day.dateKey
                      pastDialogInitialMembers = if (currentUserEmail.isNotBlank()) listOf(selfMember) else null
                      requestOrRefreshLocation()
                      showPastAttendanceDialog = true
                    }
                  },
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.End,
                ) {
                  TextButton(
                    onClick = {
                      profileStatsTarget = selfMember.normalizedEmail to selfMember.bestLabel()
                    },
                    modifier = Modifier.testTag("open_my_profile_stats_button"),
                  ) {
                    Text("Ver mi ficha completa")
                  }
                }
              }
            }
          }
        } else {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(16.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  IconButton(
                    onClick = { viewModel.shiftAttendanceMonth(-1) },
                    modifier = Modifier
                      .size(48.dp)
                      .testTag("prev_month_button"),
                  ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Mes anterior")
                  }
                  Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f),
                  ) {
                    Text(
                      text = formatMonthTitle(selectedMonth),
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "${personalSummary.uniqueDaysCount} ${if (personalSummary.uniqueDaysCount == 1) "día" else "días"}",
                      style = MonoMetricStyle.copy(
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.primary,
                      ),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  IconButton(
                    onClick = { viewModel.shiftAttendanceMonth(1) },
                    modifier = Modifier
                      .size(48.dp)
                      .testTag("next_month_button"),
                  ) {
                    Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Mes siguiente")
                  }
                }

                Button(
                  onClick = {
                    val selfMember = viewModel.defaultSelfCrewMember()
                    profileStatsTarget = selfMember.normalizedEmail to selfMember.bestLabel()
                  },
                  shape = RoundedCornerShape(12.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("open_my_profile_stats_button"),
                ) {
                  Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(8.dp))
                  Text(
                    text = "Ver mi ficha y calendario",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
          }
        }

        // 4. Para todos: Mis registros del mes (propios + integrantes que el usuario registró)
        item {
          Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
              .fillMaxWidth()
              .clickable { viewModel.toggleAttendanceSection(SECTION_RECORDS) }
              .testTag("toggle_records_section"),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
              ) {
                Icon(
                  imageVector = Icons.Rounded.History,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = "Mis registros de ${formatMonthTitle(selectedMonth)} (${groupedHistoryRecords.size})",
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              Icon(
                imageVector = if (isRecordsCollapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                contentDescription = if (isRecordsCollapsed) "Desplegar registros" else "Plegar registros",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        if (!isRecordsCollapsed) {
          if (groupedHistoryRecords.isEmpty()) {
            item {
              Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = "Sin registros en ${formatMonthTitle(selectedMonth)}.",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(16.dp),
                )
              }
            }
          } else {
            items(groupedHistoryRecords, key = { it.groupKey }) { group ->
              val proj = projectsById[group.projectId]
                ?: viewModel.resolveProjectForRecordOrRequest(group.projectId, group.records.firstOrNull()?.adminEmails ?: emptyList())
              if (!group.isGroup) {
                val record = group.records.first()
                val canEditTimes = proj != null && record.resolvedWorkType != AttendanceWorkType.CASA
                val isAdminForRecord = proj != null && viewModel.effectiveIsApproverAdmin(proj, capabilities.activePreview)
                val isOwnRecord = record.belongsToUser(currentUserId, currentUserEmail, workerProfiles = workerProfiles)
                val isMarkedByOtherByMe = !isOwnRecord &&
                  currentUserEmail.isNotBlank() &&
                  record.markedByEmail.equals(currentUserEmail, ignoreCase = true)
                val canDeleteRecord = proj != null && (isOwnRecord || isMarkedByOtherByMe || isAdminForRecord)
                val isUnlinkedNameOnly = !record.normalizedEmail.contains("@")
                AttendanceHistoryCard(
                  record = record,
                  project = proj,
                  overtimePolicy = overtimePolicy,
                  breakdown = null,
                  canEditTimes = canEditTimes,
                  canDelete = canDeleteRecord,
                  showMemberName = true,
                  showLocationSummary = isAdminPlatinumOrGold,
                  isOwnRecord = isOwnRecord,
                  isMarkedByOtherByMe = isMarkedByOtherByMe,
                  workerProfiles = workerProfiles,
                  allProjects = activeProjects,
                  codeCatalog = workspaceCodeCatalog,
                  onLinkEmail = if (isUnlinkedNameOnly) {
                    {
                      linkMemberTarget = LinkMemberTarget(
                        legacyKey = record.normalizedEmail,
                        legacyName = record.userName.ifBlank { record.normalizedEmail },
                      )
                    }
                  } else null,
                  onEditEntryTime = {
                    if (proj != null && canEditTimes) {
                      recordEditTarget = RecordTimeEditTarget(record, proj, isEntry = true)
                    }
                  },
                  onEditLunchTime = {
                    if (proj != null && canEditTimes) {
                      recordLunchEditTarget = record to proj
                    }
                  },
                  onEditExitTime = {
                    if (proj != null && canEditTimes) {
                      recordEditTarget = RecordTimeEditTarget(record, proj, isEntry = false)
                    }
                  },
                  onToggleModality = if (proj != null && !isSoloRestricted && canEditTimes && record.resolvedWorkType == AttendanceWorkType.PROYECTO) {
                    {
                      val next = if (record.resolvedModality == AttendanceModality.STANDBY) {
                        AttendanceModality.NORMAL
                      } else {
                        AttendanceModality.STANDBY
                      }
                      viewModel.updateAttendanceModality(record, proj, next)
                    }
                  } else null,
                  onDelete = { recordToDelete = record },
                )
              } else {
                val isAdminForRecord = proj != null && viewModel.effectiveIsApproverAdmin(proj, capabilities.activePreview)
                GroupedAttendanceHistoryCard(
                  group = group,
                  project = proj,
                  currentUserId = currentUserId,
                  currentUserEmail = currentUserEmail,
                  isAdminForRecord = isAdminForRecord,
                  isSoloRestricted = isSoloRestricted,
                  showLocationSummary = isAdminPlatinumOrGold,
                  workerProfiles = workerProfiles,
                  allProjects = activeProjects,
                  codeCatalog = workspaceCodeCatalog,
                  onLinkEmail = { rec ->
                    linkMemberTarget = LinkMemberTarget(
                      legacyKey = rec.normalizedEmail,
                      legacyName = rec.userName.ifBlank { rec.normalizedEmail },
                    )
                  },
                  onEditEntryTime = { rec ->
                    if (proj != null && rec.resolvedWorkType != AttendanceWorkType.CASA) {
                      recordEditTarget = RecordTimeEditTarget(rec, proj, isEntry = true)
                    }
                  },
                  onEditLunchTime = { rec ->
                    if (proj != null && rec.resolvedWorkType != AttendanceWorkType.CASA) {
                      recordLunchEditTarget = rec to proj
                    }
                  },
                  onEditExitTime = { rec ->
                    if (proj != null && rec.resolvedWorkType != AttendanceWorkType.CASA) {
                      recordEditTarget = RecordTimeEditTarget(rec, proj, isEntry = false)
                    }
                  },
                  onToggleModality = { rec ->
                    if (proj != null && !isSoloRestricted && rec.resolvedWorkType == AttendanceWorkType.PROYECTO) {
                      val next = if (rec.resolvedModality == AttendanceModality.STANDBY) {
                        AttendanceModality.NORMAL
                      } else {
                        AttendanceModality.STANDBY
                      }
                      viewModel.updateAttendanceModality(rec, proj, next)
                    }
                  },
                  onDeleteRecord = { rec -> recordToDelete = rec },
                )
              }
            }
          }
        }

        // 5. Botón Ajustes generales asistencias al último
        if (isAdminPlatinumOrGold) {
          item {
            OutlinedButton(
              onClick = { showOvertimeConfigDialog = true },
              enabled = true,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("general_attendance_settings_button"),
              contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Tune,
                contentDescription = null,
                modifier = Modifier.size(20.dp),
              )
              Spacer(modifier = Modifier.width(10.dp))
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Ajustes generales asistencias",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = selectedProject?.name?.takeIf { it.isNotBlank() }?.let { "Marcado · Horario · $it" } ?: "Marcado · Horario",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }
      }
    }
  }

  // Long-press Today Entry/Exit -> Manual Time Picker -> opens CrewConfirmAndShareDialog
  todayManualTarget?.let { target ->
    val proj = effectiveClockProject
    if (proj != null) {
      val initialTime = if (target == TodayClockTarget.ENTRY) {
        todayRecordsForSelected.firstOrNull { it.entryTime.isNotBlank() }?.entryTime
          ?: todayPendingForSelected.firstOrNull { it.entryTime.isNotBlank() }?.entryTime
      } else {
        todayRecordsForSelected.firstOrNull { it.exitTime.isNotBlank() }?.exitTime
          ?: todayPendingForSelected.firstOrNull { it.exitTime.isNotBlank() }?.exitTime
      }
      ManualTimePickerDialog(
        title = if (target == TodayClockTarget.ENTRY) {
          "Hora manual de ingreso"
        } else {
          "Hora manual de salida"
        },
        initialTimeHhMm = initialTime,
        onDismiss = { todayManualTarget = null },
        onConfirmHhMm = { timeStr ->
          crewConfirmRequest = CrewConfirmRequest(
            isEntry = target == TodayClockTarget.ENTRY,
            initialTimeHhMm = timeStr,
            isManualTime = true,
          )
          todayManualTarget = null
        },
      )
    }
  }

  // Today Lunch (1h) quick dialog
  if (showTodayLunchDialog && effectiveClockProject != null) {
    val existingTodayLunch = todayRecordsForSelected
      .firstOrNull { it.resolvedWorkType == selectedTodayWorkType && it.lunchTime.isNotBlank() }
      ?.lunchTime
      .orEmpty()
    AlertDialog(
      onDismissRequest = { showTodayLunchDialog = false },
      title = { Text("Hora de almuerzo (1 hora)") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = if (effectiveSoloForSelection) {
              "Registra tu hora de almuerzo de hoy."
            } else {
              "Registra la hora de almuerzo para la cuadrilla seleccionada (${activeCrew.size} ${if (activeCrew.size == 1) "integrante" else "integrantes"})."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          if (existingTodayLunch.isNotBlank()) {
            Text(
              text = "Registrado hoy: ${formatLunchWindow(existingTodayLunch)}",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.primary,
            )
          }
          Button(
            onClick = {
              val lunchDefault = existingTodayLunch.ifBlank { "13:00" }
              viewModel.markTodayLunch(
                project = effectiveClockProject,
                members = activeCrew,
                lunchTimeHhMm = lunchDefault,
                workType = selectedTodayWorkType,
                modality = selectedTodayModality,
                customActivityId = selectedTodayCustomActivityId,
              )
              showTodayLunchDialog = false
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("confirm_default_lunch_button"),
          ) {
            Icon(Icons.Rounded.FreeBreakfast, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Marcar 1h (${formatLunchWindow(existingTodayLunch.ifBlank { "13:00" })})")
          }
          OutlinedButton(
            onClick = {
              showTodayLunchDialog = false
              showCustomTodayLunchPicker = true
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("pick_custom_lunch_button"),
          ) {
            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Elegir otra hora de inicio")
          }
          if (existingTodayLunch.isNotBlank()) {
            TextButton(
              onClick = {
                viewModel.markTodayLunch(
                  project = effectiveClockProject,
                  members = activeCrew,
                  lunchTimeHhMm = "",
                  workType = selectedTodayWorkType,
                  modality = selectedTodayModality,
                  customActivityId = selectedTodayCustomActivityId,
                )
                showTodayLunchDialog = false
              },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Quitar almuerzo de hoy", color = MaterialTheme.colorScheme.error)
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { showTodayLunchDialog = false }) {
          Text("Cerrar")
        }
      },
    )
  }

  if (showCustomTodayLunchPicker && effectiveClockProject != null) {
    val existingTodayLunch = todayRecordsForSelected
      .firstOrNull { it.resolvedWorkType == selectedTodayWorkType && it.lunchTime.isNotBlank() }
      ?.lunchTime
      ?.ifBlank { "13:00" } ?: "13:00"
    ManualTimePickerDialog(
      title = "Inicio de almuerzo (dura 1h)",
      initialTimeHhMm = existingTodayLunch,
      onDismiss = { showCustomTodayLunchPicker = false },
      onConfirmHhMm = { timeStr ->
        viewModel.markTodayLunch(
          project = effectiveClockProject,
          members = activeCrew,
          lunchTimeHhMm = timeStr,
          workType = selectedTodayWorkType,
          modality = selectedTodayModality,
          customActivityId = selectedTodayCustomActivityId,
        )
        showCustomTodayLunchPicker = false
      },
    )
  }

  // Cleaned Crew confirmation modal -> dispatches automatically to Telegram (or upon approval)
  crewConfirmRequest?.let { req ->
    val proj = effectiveClockProject
    if (proj != null) {
      val existingTodayLunch = todayRecordsForSelected
        .firstOrNull { it.resolvedWorkType == selectedTodayWorkType && it.lunchTime.isNotBlank() }
        ?.lunchTime
        .orEmpty()
      val isProjApproverAdmin = viewModel.effectiveIsApproverAdmin(proj, capabilities.activePreview)
      val isApproverUser = isProjApproverAdmin
      CrewConfirmAndShareDialog(
        isEntry = req.isEntry,
        project = proj,
        initialTimeHhMm = req.initialTimeHhMm,
        initialIsManualTime = req.isManualTime,
        isApproverUser = isApproverUser,
        initialWorkType = selectedTodayWorkType,
        initialCustomActivityId = selectedTodayCustomActivityId,
        initialModality = if (isSoloRestricted) AttendanceModality.NORMAL else selectedTodayModality,
        todayDateKey = todayKey,
        policyForWorkType = { wt ->
          when (wt) {
            AttendanceWorkType.OFICINA ->
              overtimePolicyByProject[STANDALONE_OFICINA_PROJECT_ID] ?: overtimePolicy
            AttendanceWorkType.BODEGA ->
              overtimePolicyByProject[STANDALONE_BODEGA_PROJECT_ID] ?: overtimePolicy
            else ->
              overtimePolicyByProject[proj.id] ?: overtimePolicy
          }
        },
        isSoloRestricted = effectiveSoloForSelection,
        codeCatalog = workspaceCodeCatalog,
        predefinedMembers = predefinedMembers,
        activeCrew = activeCrew,
        isMutating = isMutating,
        todayRecordsForProject = todayRecordsForSelected,
        pendingRequestsForProjectToday = todayPendingForSelected,
        hasLocationPermission = hasLocationPermission,
        isLocatingLocation = isLocatingLocation,
        isLocationServiceEnabled = isLocationServiceEnabled,
        locationAttemptSeq = locationAttemptSeq,
        currentCoords = currentCoords,
        onRequestOrRefreshLocation = requestOrRefreshLocation,
        onToggleMember = { if (!effectiveSoloForSelection) viewModel.toggleTodayCrewMember(proj, it) },
        onOpenAddFichaMemberDialog = { showAddFichaMemberDialog = true },
        workerProfiles = workerProfiles,
        defaultSelfMember = viewModel.defaultSelfCrewMember(),
        onSelectOnlyEnteredForExit = {
          viewModel.prepareCrewSelectionForExit(
            project = proj,
            dateKey = todayKey,
            workType = selectedTodayWorkType,
            customActivityId = selectedTodayCustomActivityId,
          )
        },
        onSelectSoloSelfForExit = {
          viewModel.setTodayCrewSelection(proj, listOf(viewModel.defaultSelfCrewMember()))
        },
        onDismiss = { crewConfirmRequest = null },
        onConfirm = { finalTime, workType, customActivityId, modality, isManualPicked, comment ->
          selectedTodayWorkType = workType
          selectedTodayCustomActivityId = customActivityId
          selectedTodayModality = modality
          val lat = currentCoords?.latitude
          val lon = currentCoords?.longitude
          val lunchToSave = existingTodayLunch.takeIf { it.isNotBlank() }
          if (req.isEntry) {
            viewModel.markTodayEntry(
              project = proj,
              members = activeCrew,
              manualTime = finalTime,
              isManualClock = isManualPicked,
              isHoliday = false,
              workType = workType,
              modality = modality,
              lunchTime = lunchToSave,
              latitude = lat,
              longitude = lon,
              customActivityId = customActivityId,
              note = comment,
            )
            if (isAttendanceAdvancedMode && capabilities.isPlatinumEffective) {
              viewModel.seedBitacoraOnClassicEntry(
                project = proj,
                members = activeCrew,
                entryTimeHhMm = finalTime,
                workType = workType,
                modality = modality,
              )
            }
          } else {
            viewModel.markTodayExit(
              project = proj,
              members = activeCrew,
              manualTime = finalTime,
              isManualClock = isManualPicked,
              isHoliday = false,
              workType = workType,
              modality = modality,
              lunchTime = lunchToSave,
              latitude = lat,
              longitude = lon,
              customActivityId = customActivityId,
              note = comment,
            )
          }
          crewConfirmRequest = null
        },
      )
    }
  }

  // Long-press or tap existing record's Entry/Exit -> Manual Time Picker
  recordEditTarget?.let { target ->
    val isAdminForEdit = viewModel.effectiveIsApproverAdmin(target.project, capabilities.activePreview)
    ManualTimePickerDialog(
      title = when {
        isAdminForEdit && target.isEntry -> "Editar ingreso · ${target.record.displayDate}"
        isAdminForEdit -> "Editar salida · ${target.record.displayDate}"
        target.isEntry -> "Solicitar cambio de ingreso · ${target.record.displayDate}"
        else -> "Solicitar cambio de salida · ${target.record.displayDate}"
      },
      initialTimeHhMm = if (target.isEntry) target.record.entryTime else target.record.exitTime,
      onDismiss = { recordEditTarget = null },
      onConfirmHhMm = { newTime ->
        viewModel.updateAttendanceTime(target.record, target.project, target.isEntry, newTime)
        recordEditTarget = null
      },
    )
  }

  // Edit existing record's 1h Lunch
  recordLunchEditTarget?.let { (rec, proj) ->
    AlertDialog(
      onDismissRequest = { recordLunchEditTarget = null },
      title = { Text("Almuerzo (1h) · ${rec.displayDate}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = if (rec.lunchTime.isNotBlank()) {
              "Actual: ${formatLunchWindow(rec.lunchTime)}."
            } else {
              "Sin hora de almuerzo marcada."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = {
              val lunchVal = rec.lunchTime.ifBlank { "13:00" }
              viewModel.updateAttendanceLunch(rec, proj, lunchVal)
              recordLunchEditTarget = null
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
          ) {
            Icon(Icons.Rounded.FreeBreakfast, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Marcar 1h (${formatLunchWindow(rec.lunchTime.ifBlank { "13:00" })})")
          }
          OutlinedButton(
            onClick = { showCustomRecordLunchPicker = true },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
          ) {
            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Elegir otra hora")
          }
          if (rec.lunchTime.isNotBlank()) {
            TextButton(
              onClick = {
                viewModel.updateAttendanceLunch(rec, proj, "")
                recordLunchEditTarget = null
              },
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text("Quitar almuerzo", color = MaterialTheme.colorScheme.error)
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { recordLunchEditTarget = null }) {
          Text("Cerrar")
        }
      },
    )
  }

  if (showCustomRecordLunchPicker) {
    val pair = recordLunchEditTarget
    if (pair != null) {
      val (rec, proj) = pair
      ManualTimePickerDialog(
        title = "Almuerzo (1h) · ${rec.displayDate}",
        initialTimeHhMm = rec.lunchTime.ifBlank { "13:00" },
        onDismiss = { showCustomRecordLunchPicker = false },
        onConfirmHhMm = { newTime ->
          viewModel.updateAttendanceLunch(rec, proj, newTime)
          showCustomRecordLunchPicker = false
          recordLunchEditTarget = null
        },
      )
    }
  }

  // Register Past Date Dialog (inherits main page activity/modality/project; supports calendar pre-fill & Modify mode)
  val rawPastDialogProject = pastDialogTargetProject ?: effectiveClockProject ?: activeProjects.firstOrNull()
  val pastDialogProject = if (isCorporateSolo && rawPastDialogProject != null && !isStandaloneAttendanceProjectId(rawPastDialogProject.id)) {
    standaloneClockProject ?: viewModel.standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID)
  } else {
    rawPastDialogProject
  }
  val pastDialogPredefinedMembers = remember(pastDialogProject, predefinedMembers, extraMembersMap, workerProfiles, isSoloRestricted) {
    val proj = pastDialogProject
    when {
      proj == null -> emptyList()
      proj.id == effectiveClockProject?.id -> predefinedMembers
      isSoloRestricted -> listOf(viewModel.defaultSelfCrewMember())
      else -> viewModel.predefinedMembersForProject(
        project = proj,
        extraMembers = extraMembersMap[proj.id].orEmpty(),
        workerProfiles = workerProfiles,
      )
    }
  }
  if (showPastAttendanceDialog && pastDialogProject != null) {
    val rawWorkTypeForPast = pastDialogWorkTypeOverride ?: selectedTodayWorkType
    val resolvedWorkTypeForPast = if (isCorporateSolo && rawWorkTypeForPast == AttendanceWorkType.PROYECTO) {
      AttendanceWorkType.OFICINA
    } else {
      rawWorkTypeForPast
    }
    val resolvedCustomIdForPast = pastDialogCustomActivityIdOverride ?: selectedTodayCustomActivityId
    val resolvedModalityForPast = if (isSoloRestricted || resolvedWorkTypeForPast != AttendanceWorkType.PROYECTO) {
      AttendanceModality.NORMAL
    } else {
      pastDialogModalityOverride ?: selectedTodayModality
    }
    AddPastAttendanceDialog(
      project = pastDialogProject,
      inheritedWorkType = resolvedWorkTypeForPast,
      inheritedCustomActivityId = resolvedCustomIdForPast,
      inheritedModality = resolvedModalityForPast,
      predefinedMembers = pastDialogPredefinedMembers,
      allRecords = allRecords,
      workerProfiles = workerProfiles,
      defaultSelf = viewModel.defaultSelfCrewMember(),
      isSoloRestricted = isSoloRestricted,
      initialDateKey = pastDialogInitialDateKey,
      initialSelectedMembers = pastDialogInitialMembers,
      initialExistingRecord = pastDialogExistingRecord,
      isModifyMode = pastDialogIsModifyMode,
      codeCatalog = workspaceCodeCatalog,
      availableProjects = activeProjects,
      markingSettings = attendanceMarkingSettings,
      currentUserEmail = currentUserEmail,
      isCorporateSolo = isCorporateSolo,
      isBodegueroSolo = isBodegueroSolo,
      isNonCorporateAdmin = capabilities.isNonCorporateAdmin,
      isPlatinumAdmin = capabilities.isPlatinumEffective,
      approvalNoticeForProject = { chosenProj, _ ->
        val isProjApproverAdmin = viewModel.effectiveIsApproverAdmin(chosenProj, capabilities.activePreview)
        if (isProjApproverAdmin) null else "Requiere autorización Gold/Platinum"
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
      onDismiss = {
        showPastAttendanceDialog = false
        pastDialogInitialDateKey = null
        pastDialogInitialMembers = null
        pastDialogTargetProject = null
        pastDialogWorkTypeOverride = null
        pastDialogCustomActivityIdOverride = null
        pastDialogModalityOverride = null
        pastDialogExistingRecord = null
        pastDialogIsModifyMode = false
      },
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
          previousRecordToReplace = pastDialogExistingRecord,
        )
        showPastAttendanceDialog = false
        pastDialogInitialDateKey = null
        pastDialogInitialMembers = null
        pastDialogTargetProject = null
        pastDialogWorkTypeOverride = null
        pastDialogCustomActivityIdOverride = null
        pastDialogModalityOverride = null
        pastDialogExistingRecord = null
        pastDialogIsModifyMode = false
      },
    )
  }

  // General Attendance Settings Dialog (Tab 1: Marking Settings, Tab 2: Work Schedule)
  if (showOvertimeConfigDialog) {
    val scheduleTargets = remember(activeProjects, workerProfiles, projectsState) {
      activeProjects + listOf(
        viewModel.standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID),
        viewModel.standaloneScheduleTarget(STANDALONE_BODEGA_PROJECT_ID),
      )
    }
    GeneralAttendanceSettingsDialog(
      projects = scheduleTargets,
      initialProject = selectedProject ?: scheduleTargets.firstOrNull(),
      policiesByProject = overtimePolicyByProject,
      fallbackPolicy = overtimePolicy,
      initialMarkingSettings = attendanceMarkingSettings,
      workerProfiles = workerProfiles,
      onDismiss = { showOvertimeConfigDialog = false },
      onSaveMarkingSettings = { settings ->
        viewModel.saveAttendanceMarkingSettings(settings)
        showOvertimeConfigDialog = false
      },
      onSaveForProject = { proj, policy ->
        viewModel.saveOvertimePolicyForProject(proj, policy)
        showOvertimeConfigDialog = false
      },
    )
  }

  // Illustrative User Monthly Profile Dialog
  profileStatsTarget?.let { (targetEmail, targetName) ->
    val stats = remember(
      allRecords,
      selectedMonth,
      targetEmail,
      targetName,
      overtimePolicy,
      overtimePolicyByProject,
      currentUserId,
      currentUserEmail,
      activeProjects,
      workerProfiles,
    ) {
      val uid = if (targetEmail.equals(currentUserEmail, ignoreCase = true)) currentUserId else ""
      val resolvedTargetFicha = resolveWorkerProfileForIdentity(
        workerProfiles = workerProfiles,
        email = targetEmail,
        uid = uid,
      )
      computeUserMonthlyProfileStats(
        allRecords = allRecords,
        monthKey = selectedMonth,
        targetUserId = uid,
        targetUserEmail = targetEmail,
        targetDisplayName = targetName,
        defaultPolicy = overtimePolicy,
        policyByProject = overtimePolicyByProject,
        projects = activeProjects,
        workerProfiles = workerProfiles,
        targetUserCode = resolvedTargetFicha?.userCode.orEmpty(),
      )
    }
    UserMonthlyProfileDialog(
      stats = stats,
      monthTitle = formatMonthTitle(selectedMonth),
      onPrevMonth = { viewModel.shiftAttendanceMonth(-1) },
      onNextMonth = { viewModel.shiftAttendanceMonth(1) },
      onDismiss = { profileStatsTarget = null },
      workerProfiles = workerProfiles,
      projects = activeProjects,
      todayKey = todayKey,
      showLocationSummary = isAdminPlatinumOrGold,
      onRegisterHoursForDate = { dk ->
        val ficha = resolveWorkerProfileForIdentity(workerProfiles, targetEmail)
        val isTargetCorporate = ficha?.role.equals("ADMIN", ignoreCase = true) &&
          ficha?.adminTier.equals("CORPORATE", ignoreCase = true)
        val prefilled = CrewMember(
          email = targetEmail,
          displayName = targetName,
          userCode = ficha?.userCode.orEmpty(),
        )
        val assignedId = if (isTargetCorporate) {
          STANDALONE_OFICINA_PROJECT_ID
        } else {
          resolveAssignedProjectForAttendanceMember(
            memberEmail = targetEmail,
            preferredProjectId = "",
            activeProjects = activeProjects,
            workerProfiles = workerProfiles,
          )
        }
        val assignedProj = when (assignedId) {
          STANDALONE_OFICINA_PROJECT_ID -> viewModel.standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID)
          STANDALONE_BODEGA_PROJECT_ID -> viewModel.standaloneScheduleTarget(STANDALONE_BODEGA_PROJECT_ID)
          else -> projectsById[assignedId]
        }
        val assignedWt = when (assignedId) {
          STANDALONE_OFICINA_PROJECT_ID -> AttendanceWorkType.OFICINA
          STANDALONE_BODEGA_PROJECT_ID -> AttendanceWorkType.BODEGA
          else -> if (isTargetCorporate) AttendanceWorkType.OFICINA else null
        }
        profileStatsTarget = null
        pastDialogTargetProject = assignedProj
        pastDialogWorkTypeOverride = assignedWt
        pastDialogCustomActivityIdOverride = null
        pastDialogModalityOverride = null
        pastDialogExistingRecord = null
        pastDialogIsModifyMode = false
        pastDialogInitialDateKey = dk
        pastDialogInitialMembers = if (targetEmail.isNotBlank()) listOf(prefilled) else null
        requestOrRefreshLocation()
        showPastAttendanceDialog = true
      },
      onModifyDateHours = { day ->
        val existingRec = day.records.firstOrNull {
          !it.id.startsWith("auto_") &&
            (it.entryTime.isNotBlank() || it.exitTime.isNotBlank() || it.resolvedWorkType == AttendanceWorkType.CASA)
        }
        if (existingRec != null) {
          val ficha = resolveWorkerProfileForIdentity(workerProfiles, targetEmail)
          val isTargetCorporate = ficha?.role.equals("ADMIN", ignoreCase = true) &&
            ficha?.adminTier.equals("CORPORATE", ignoreCase = true)
          val clampedToOficina = isTargetCorporate && existingRec.resolvedWorkType == AttendanceWorkType.PROYECTO
          val prefilled = CrewMember(
            email = targetEmail,
            displayName = targetName,
            userCode = ficha?.userCode.orEmpty(),
          )
          val targetProj = if (clampedToOficina) {
            viewModel.standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID)
          } else {
            projectsById[existingRec.projectId]
              ?: viewModel.resolveProjectForRecordOrRequest(existingRec.projectId, existingRec.adminEmails)
              ?: if (isStandaloneAttendanceProjectId(existingRec.projectId)) {
                viewModel.standaloneScheduleTarget(existingRec.projectId)
              } else null
          }
          profileStatsTarget = null
          pastDialogTargetProject = targetProj
          pastDialogWorkTypeOverride = if (clampedToOficina) AttendanceWorkType.OFICINA else existingRec.resolvedWorkType
          pastDialogCustomActivityIdOverride = existingRec.customActivityId
          pastDialogModalityOverride = if (clampedToOficina) AttendanceModality.NORMAL else existingRec.resolvedModality
          pastDialogExistingRecord = existingRec
          pastDialogIsModifyMode = true
          pastDialogInitialDateKey = day.dateKey
          pastDialogInitialMembers = if (targetEmail.isNotBlank()) listOf(prefilled) else null
          requestOrRefreshLocation()
          showPastAttendanceDialog = true
        }
      },
    )
  }

  // Generated Excel Export Actions Dialog (Save or Share via FileProvider)
  exportedExcelFile?.let { file ->
    val monthsExported = allRecords
      .filter {
        it.monthKey.isNotBlank() &&
          (it.entryTime.isNotBlank() || it.exitTime.isNotBlank() || it.resolvedWorkType == AttendanceWorkType.CASA)
      }
      .map { it.monthKey }
      .distinct()
      .size
      .coerceAtLeast(1)
    AlertDialog(
      onDismissRequest = { exportedExcelFile = null },
      title = { Text("Excel listo para exportar") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Se generó ${file.name} con $monthsExported ${if (monthsExported == 1) "hoja mensual" else "hojas mensuales"} (incluyendo días en casa automáticos, auditoría, GPS) y fichas individuales con calendario por integrante.",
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
                  type = AttendanceExcelExporter.XLSX_MIME_TYPE
                  putExtra(Intent.EXTRA_STREAM, uri)
                  putExtra(Intent.EXTRA_SUBJECT, file.name)
                  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Compartir reporte Excel"))
              }.onFailure {
                Toast.makeText(context, "No se pudo compartir el archivo", Toast.LENGTH_SHORT).show()
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("share_excel_button"),
          ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Compartir / Abrir en Excel")
          }
          OutlinedButton(
            onClick = { saveExcelLauncher.launch(file.name) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("save_excel_device_button"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Guardar en dispositivo")
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { exportedExcelFile = null }) {
          Text("Cerrar")
        }
      },
    )
  }

  // Pick Worker Ficha Dialog (only users with created WorkerProfile)
  if (!isSoloRestricted && showAddFichaMemberDialog && effectiveClockProject != null) {
    SelectWorkerFichaDialog(
      workerProfiles = workerProfiles,
      alreadySelectedEmails = activeCrew.map { it.normalizedEmail }.toSet(),
      onDismiss = { showAddFichaMemberDialog = false },
      onSelectFicha = { profile ->
        viewModel.addFichaCrewMember(effectiveClockProject, profile)
        showAddFichaMemberDialog = false
      },
    )
  }

  // Link legacy name-only person to a Google email
  linkMemberTarget?.let { target ->
    LinkMemberEmailDialog(
      legacyName = target.legacyName,
      collaborators = collaboratorDirectory,
      isMutating = isMutating,
      onDismiss = { linkMemberTarget = null },
      onConfirm = { email, displayName ->
        viewModel.linkAttendanceNameToEmail(target.legacyKey, email, displayName)
        linkMemberTarget = null
      },
    )
  }

  recordToDelete?.let { rec ->
    val proj = projectsById[rec.projectId]
      ?: viewModel.resolveProjectForRecordOrRequest(rec.projectId, rec.adminEmails)
    val isAdminForRecord = proj?.let { viewModel.effectiveIsApproverAdmin(it, capabilities.activePreview) }
      ?: capabilities.canApproveAllAttendanceRequests
    val isLegacyUnlinked = !rec.normalizedEmail.contains("@")
    val canDeleteDirectly = isAdminForRecord || isLegacyUnlinked
    AlertDialog(
      onDismissRequest = { recordToDelete = null },
      title = {
        Text(if (canDeleteDirectly) "Confirmar eliminación de registro" else "Solicitar eliminación de registro")
      },
      text = {
        Text(
          if (canDeleteDirectly) {
            "¿Seguro que deseas borrar la asistencia registrada de ${rec.userName.ifBlank { rec.userEmail }} el ${rec.displayDate} en ${rec.projectName} (${rec.entryTime.ifBlank { "—" }} a ${rec.exitTime.ifBlank { "—" }})? Esta acción no se puede deshacer."
          } else {
            "Solo un Administrativo puede borrar una fecha ya marcada. ¿Enviar solicitud para eliminar la asistencia de ${rec.userName.ifBlank { rec.userEmail }} el ${rec.displayDate} en ${rec.projectName}?"
          }
        )
      },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.deleteAttendanceRecord(rec)
            recordToDelete = null
          },
          modifier = Modifier.testTag("confirm_delete_attendance_button"),
        ) {
          Text(
            text = if (canDeleteDirectly) "Sí, eliminar" else "Enviar solicitud",
            color = if (canDeleteDirectly) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
          )
        }
      },
      dismissButton = {
        TextButton(onClick = { recordToDelete = null }) {
          Text("Cancelar")
        }
      },
    )
  }

  attendanceRejectTarget?.let { targetReq ->
    AlertDialog(
      onDismissRequest = { attendanceRejectTarget = null },
      title = { Text("Rechazar solicitud") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "${targetReq.resolvedType.label} · ${targetReq.targetUserName.ifBlank { targetReq.targetUserEmail }} · ${targetReq.displayDate}",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
          )
          OutlinedTextField(
            value = attendanceRejectReason,
            onValueChange = { if (it.length <= 150) attendanceRejectReason = it },
            label = { Text("Motivo del rechazo (opcional)") },
            placeholder = { Text("Ej. Horario fuera de turno o parque incorrecto") },
            maxLines = 3,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("attendance_reject_reason_input"),
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.rejectAttendanceRequest(targetReq, attendanceRejectReason)
            attendanceRejectTarget = null
            attendanceRejectReason = ""
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("attendance_confirm_reject_button"),
        ) {
          Text("Confirmar rechazo")
        }
      },
      dismissButton = {
        TextButton(onClick = { attendanceRejectTarget = null }) {
          Text("Cancelar")
        }
      },
    )
  }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun AttendanceHistoryCard(
  record: AttendanceRecord,
  project: Project?,
  overtimePolicy: OvertimePolicy,
  breakdown: AttendanceOvertimeBreakdown?,
  canEditTimes: Boolean,
  canDelete: Boolean,
  showMemberName: Boolean,
  showLocationSummary: Boolean = false,
  isOwnRecord: Boolean = false,
  isMarkedByOtherByMe: Boolean = false,
  workerProfiles: List<WorkerProfile> = emptyList(),
  allProjects: List<Project> = emptyList(),
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  onLinkEmail: (() -> Unit)? = null,
  onEditEntryTime: () -> Unit,
  onEditLunchTime: () -> Unit,
  onEditExitTime: () -> Unit,
  onToggleModality: (() -> Unit)? = null,
  onDelete: () -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val completeColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val exitColor = if (isDark) SafetyAmberDark else SafetyAmber
  val extra100Color = MaterialTheme.colorScheme.tertiary
  val casaColor = if (isDark) CasaAccentDark else CasaAccentLight
  val standbyAccent = if (isDark) StandbyAccentDark else StandbyAccentLight
  val standbyBg = if (isDark) StandbyBgDark else StandbyBgLight
  val projectsMap = remember(allProjects, project) {
    buildMap {
      allProjects.forEach { put(it.id, it) }
      if (project != null) put(project.id, project)
    }
  }
  val workType = record.resolvedWorkType
  val modality = if (workType == AttendanceWorkType.PROYECTO) record.resolvedModality else AttendanceModality.NORMAL
  val isStandby = modality == AttendanceModality.STANDBY && workType == AttendanceWorkType.PROYECTO
  val isCasa = workType == AttendanceWorkType.CASA
  val (wtBg, wtFg) = workTypeVisualColors(workType, isDark)
  val durationMin = record.durationMinutes
  val resolvedCode = record.resolvedCode(projectsMap, codeCatalog)
  val resolvedPlace = record.resolvedPlaceName(projectsMap, codeCatalog)
  val markerLabel = resolveMarkerLabel(record, project, workerProfiles)
  val auditTime = remember(record.resolvedMarkedAtMillis) {
    record.resolvedMarkedAtMillis
      .takeIf { it > 0L }
      ?.let { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(it)) }
  }
  val locationSummary = formatRecordLocationSummary(record)
  val rateChipText = when {
    isCasa -> "En casa"
    isStandby -> "Standby"
    else -> null
  }
  val rateChipColor = when {
    isCasa -> casaColor
    isStandby -> standbyAccent
    else -> exitColor
  }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(
      containerColor = when {
        isStandby -> standbyBg.copy(alpha = 0.22f)
        workType.isFixedActivity && workType != AttendanceWorkType.CASA -> wtBg.copy(alpha = 0.25f)
        else -> MaterialTheme.colorScheme.surface
      },
    ),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = record.displayDate,
              style = MonoMetricStyle.copy(
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface,
              ),
            )
            if (resolvedCode.isNotBlank()) {
              Surface(
                color = wtBg,
                shape = RoundedCornerShape(6.dp),
              ) {
                Text(
                  text = resolvedCode,
                  style = MonoMetricStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                  color = wtFg,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
            if (workType == AttendanceWorkType.PROYECTO && project != null) {
              ProjectTypeBadge(type = project.resolvedType)
            } else if (workType != AttendanceWorkType.PROYECTO) {
              Surface(
                color = wtBg,
                shape = RoundedCornerShape(6.dp),
              ) {
                Text(
                  text = codeCatalog.labelFor(workType, record.customActivityId),
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = wtFg,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
            if (rateChipText != null) {
              Surface(
                color = rateChipColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(6.dp),
              ) {
                Text(
                  text = rateChipText,
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = rateChipColor,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
            if (record.hasPendingWrites) {
              Surface(
                color = exitColor.copy(alpha = 0.16f),
                shape = RoundedCornerShape(6.dp),
              ) {
                Text(
                  text = "Pendiente de carga",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = exitColor,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
          Text(
            text = if (resolvedCode.isNotBlank()) "[$resolvedCode] $resolvedPlace" else resolvedPlace,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (showMemberName) {
            FlowRow(
              verticalArrangement = Arrangement.spacedBy(4.dp),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = resolveProfileDisplayName(
                  email = record.normalizedEmail.ifBlank { record.userId },
                  fallbackName = record.userName,
                  workerProfiles = workerProfiles,
                  projects = allProjects.ifEmpty { listOfNotNull(project) },
                ),
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
              )
              if (isOwnRecord) {
                Surface(
                  color = MaterialTheme.colorScheme.primaryContainer,
                  shape = RoundedCornerShape(6.dp),
                ) {
                  Text(
                    text = "Tú",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              } else if (isMarkedByOtherByMe) {
                Surface(
                  color = MaterialTheme.colorScheme.secondaryContainer,
                  shape = RoundedCornerShape(6.dp),
                ) {
                  Text(
                    text = "Registrado por ti",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                  )
                }
              }
              if (onLinkEmail != null) {
                Surface(
                  color = MaterialTheme.colorScheme.secondaryContainer,
                  shape = RoundedCornerShape(6.dp),
                  modifier = Modifier.clickable(onClick = onLinkEmail),
                ) {
                  Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                  ) {
                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(12.dp))
                    Text(
                      text = "Vincular correo",
                      style = MaterialTheme.typography.labelSmall,
                    )
                  }
                }
              }
            }
          }
          if (markerLabel != null || auditTime != null) {
            Text(
              text = buildString {
                if (markerLabel != null) append(markerLabel)
                if (auditTime != null) {
                  if (isNotEmpty()) append(" · ")
                  append(auditTime)
                }
              },
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (showLocationSummary && locationSummary.isNotBlank()) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.LocationOn,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(13.dp),
              )
              Text(
                text = locationSummary,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }

        if (canDelete) {
          IconButton(
            onClick = onDelete,
            modifier = Modifier.size(48.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = "Eliminar asistencia",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      if (isCasa) {
        Surface(
          color = casaColor.copy(alpha = 0.12f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, casaColor.copy(alpha = 0.35f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(Icons.Rounded.Home, contentDescription = null, tint = casaColor, modifier = Modifier.size(18.dp))
            Text(
              text = "En casa",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = casaColor,
            )
          }
        }
      } else {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .then(
                if (canEditTimes) {
                  Modifier.combinedClickable(
                    onClick = onEditEntryTime,
                    onLongClick = onEditEntryTime,
                  )
                } else Modifier
              ),
            shape = RoundedCornerShape(10.dp),
            color = completeColor.copy(alpha = if (record.entryTime.isNotBlank()) 0.12f else 0.04f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(Icons.Rounded.Login, contentDescription = null, tint = completeColor, modifier = Modifier.size(16.dp))
              Text(
                text = "Ing: ${record.entryTime.ifBlank { "—" }}",
                style = MonoMetricStyle.copy(
                  fontSize = 13.sp,
                  fontWeight = FontWeight.Bold,
                  color = if (record.entryTime.isNotBlank()) completeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
              )
            }
          }

          Surface(
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .then(
                if (canEditTimes) {
                  Modifier.combinedClickable(
                    onClick = onEditExitTime,
                    onLongClick = onEditExitTime,
                  )
                } else Modifier
              ),
            shape = RoundedCornerShape(10.dp),
            color = exitColor.copy(alpha = if (record.exitTime.isNotBlank()) 0.12f else 0.04f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(Icons.Rounded.Logout, contentDescription = null, tint = exitColor, modifier = Modifier.size(16.dp))
              Text(
                text = "Sal: ${record.exitTime.ifBlank { "—" }}",
                style = MonoMetricStyle.copy(
                  fontSize = 13.sp,
                  fontWeight = FontWeight.Bold,
                  color = if (record.exitTime.isNotBlank()) exitColor else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
              )
            }
          }
        }

        // Lunch (1h) + Standby Modality controls row
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          val hasLunch = record.lunchTime.isNotBlank()
          Surface(
            modifier = Modifier
              .weight(1.25f)
              .height(48.dp)
              .then(if (canEditTimes) Modifier.clickable(onClick = onEditLunchTime) else Modifier),
            shape = RoundedCornerShape(10.dp),
            color = if (hasLunch) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.FreeBreakfast,
                contentDescription = null,
                tint = if (hasLunch) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = if (hasLunch) {
                  formatLunchWindow(record.lunchTime)
                } else {
                  "Almuerzo"
                },
                style = MonoMetricStyle.copy(
                  fontSize = 12.sp,
                  color = if (hasLunch) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          Surface(
            modifier = Modifier
              .weight(0.75f)
              .height(48.dp)
              .then(if (canEditTimes && onToggleModality != null) Modifier.clickable(onClick = onToggleModality) else Modifier),
            shape = RoundedCornerShape(10.dp),
            color = if (isStandby) standbyBg else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
            border = BorderStroke(
              1.dp,
              if (isStandby) standbyAccent else MaterialTheme.colorScheme.outlineVariant,
            ),
          ) {
            Box(
              contentAlignment = Alignment.Center,
              modifier = Modifier.padding(horizontal = 8.dp),
            ) {
              Text(
                text = modality.label,
                style = MaterialTheme.typography.labelMedium.copy(
                  fontWeight = if (isStandby) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (isStandby) standbyAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          }
        }
      }

      if (record.note.isNotBlank()) {
        Text(
          text = record.note,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GeneralAttendanceCalendarCard(
  monthKey: String,
  selectedDateKey: String,
  todayKey: String,
  monthSummary: Map<String, GeneralCalendarDaySummary>,
  dayOverview: GeneralAttendanceDayOverview,
  onPrevMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onJumpToToday: () -> Unit,
  onSelectDate: (String) -> Unit,
  onRegisterHoursForSelectedDate: () -> Unit,
  onClickMarkingMember: (GeneralCalendarMemberStatus) -> Unit,
  onClickUnmarkedMember: (GeneralCalendarMemberStatus) -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val greenColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val amberColor = if (isDark) SafetyAmberDark else SafetyAmber
  val casaColor = if (isDark) CasaAccentDark else CasaAccentLight

  val firstCal = remember(monthKey) { parseDateKeyCalendar("$monthKey-01") }
  val maxDays = remember(firstCal) { firstCal?.getActualMaximum(Calendar.DAY_OF_MONTH) ?: 30 }
  val firstDow = remember(firstCal) {
    val raw = firstCal?.get(Calendar.DAY_OF_WEEK) ?: Calendar.MONDAY
    ((raw - Calendar.MONDAY + 7) % 7) + 1
  }
  val dayKeys = remember(monthKey, maxDays) {
    (1..maxDays).map { d -> "$monthKey-${d.toString().padStart(2, '0')}" }
  }
  val paddedCells = remember(dayKeys, firstDow) {
    val leading = List(firstDow - 1) { null as String? }
    val raw = leading + dayKeys
    val trailing = (7 - (raw.size % 7)) % 7
    raw + List(trailing) { null }
  }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("general_attendance_calendar_card"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Calendario general · ${formatMonthTitle(monthKey)}",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = if (selectedDateKey == todayKey) {
              "Hoy · ${formatIsoDateShortDisplay(selectedDateKey)}"
            } else {
              formatIsoDateShortDisplay(selectedDateKey)
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
          )
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
          if (selectedDateKey != todayKey || monthKey != todayKey.take(7)) {
            TextButton(
              onClick = onJumpToToday,
              modifier = Modifier.testTag("general_calendar_today_button"),
            ) {
              Text("Hoy")
            }
          }
          IconButton(
            onClick = onPrevMonth,
            modifier = Modifier
              .size(48.dp)
              .testTag("general_cal_prev_month"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Mes anterior calendario general")
          }
          IconButton(
            onClick = onNextMonth,
            modifier = Modifier
              .size(48.dp)
              .testTag("general_cal_next_month"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Mes siguiente calendario general")
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        listOf("Lun", "Mar", "Mié", "Jue", "Vie", "Sáb", "Dom").forEach { dow ->
          Text(
            text = dow,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
          )
        }
      }

      paddedCells.chunked(7).forEach { week ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          week.forEach { dk ->
            if (dk == null) {
              Spacer(modifier = Modifier.weight(1f).height(48.dp))
            } else {
              val dayNum = dk.substringAfterLast("-").toIntOrNull() ?: 1
              val summary = monthSummary[dk]
              val markingCount = summary?.markingCount ?: 0
              val pendingOnlyCount = summary?.pendingCount ?: 0
              val hasOnlyPending = markingCount > 0 && markingCount == pendingOnlyCount
              val isSelected = dk == selectedDateKey
              val isToday = dk == todayKey
              val cellBg = when {
                isSelected -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                markingCount > 0 && hasOnlyPending -> amberColor.copy(alpha = 0.14f)
                markingCount > 0 -> greenColor.copy(alpha = 0.14f)
                else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f)
              }
              val cellBorderColor = when {
                isSelected -> MaterialTheme.colorScheme.primary
                isToday -> MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
                else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)
              }
              Surface(
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .clickable { onSelectDate(dk) }
                  .testTag("general_cal_day_$dk"),
                shape = RoundedCornerShape(10.dp),
                color = cellBg,
                border = BorderStroke(if (isSelected || isToday) 1.75.dp else 0.75.dp, cellBorderColor),
              ) {
                Column(
                  modifier = Modifier
                    .fillMaxSize()
                    .padding(2.dp),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.Center,
                ) {
                  Text(
                    text = dayNum.toString(),
                    style = MaterialTheme.typography.labelMedium.copy(
                      fontWeight = if (isSelected || isToday) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                  )
                  if (markingCount > 0) {
                    Text(
                      text = markingCount.toString(),
                      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp, fontWeight = FontWeight.Bold),
                      color = if (hasOnlyPending) amberColor else greenColor,
                      maxLines = 1,
                    )
                  }
                }
              }
            }
          }
        }
      }

      if (selectedDateKey <= todayKey) {
        OutlinedButton(
          onClick = onRegisterHoursForSelectedDate,
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("general_calendar_register_hours_button"),
        ) {
          Icon(Icons.Rounded.EditCalendar, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Registrar horas (${dayOverview.displayDate})")
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      // Circular icons: Marking attendance (including requests)
      Text(
        text = "Marcando asistencia (${dayOverview.markingMembers.size})",
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = greenColor,
      )
      if (dayOverview.markingMembers.isEmpty()) {
        Text(
          text = "Sin marcaciones",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          dayOverview.markingMembers.forEach { member ->
            val dotColor = when {
              member.hasPendingRequest && !member.hasRealRecord -> amberColor
              member.hasRealRecord && member.workType != AttendanceWorkType.CASA &&
                member.entryTime.isNotBlank() && member.exitTime.isBlank() -> amberColor
              member.workType == AttendanceWorkType.CASA -> casaColor
              else -> greenColor
            }
            val subHint = when {
              member.hasPendingRequest && !member.hasRealRecord -> "Solic."
              member.hasRealRecord && member.workType != AttendanceWorkType.CASA &&
                member.entryTime.isNotBlank() && member.exitTime.isBlank() -> "${member.entryTime} (ing)"
              member.entryTime.isNotBlank() -> member.entryTime
              else -> member.workType.excelLabel
            }
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(3.dp),
              modifier = Modifier
                .width(68.dp)
                .heightIn(min = 68.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { onClickMarkingMember(member) }
                .padding(vertical = 4.dp, horizontal = 2.dp)
                .testTag("general_cal_marking_${member.email}"),
            ) {
              Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                UserAvatar(
                  photoUrl = member.photoUrl,
                  displayName = member.displayName,
                  email = member.email,
                  size = 44.dp,
                )
                Box(
                  modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                )
              }
              Text(
                text = member.displayName.trim().substringBefore(" ").ifBlank { member.displayName },
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
              )
              Text(
                text = subHint,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = dotColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
              )
            }
          }
        }
      }

      // Circular icons: Unmarked collaborators
      Text(
        text = "Sin marcar (${dayOverview.unmarkedMembers.size})",
        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (dayOverview.unmarkedMembers.isEmpty()) {
        Text(
          text = "Todos marcados",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          dayOverview.unmarkedMembers.forEach { member ->
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(3.dp),
              modifier = Modifier
                .width(68.dp)
                .heightIn(min = 68.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { onClickUnmarkedMember(member) }
                .padding(vertical = 4.dp, horizontal = 2.dp)
                .testTag("general_cal_unmarked_${member.email}"),
            ) {
              Box(modifier = Modifier.size(48.dp), contentAlignment = Alignment.Center) {
                UserAvatar(
                  photoUrl = member.photoUrl,
                  displayName = member.displayName,
                  email = member.email,
                  size = 44.dp,
                )
                Box(
                  modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(13.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outline)
                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                )
              }
              Text(
                text = member.displayName.trim().substringBefore(" ").ifBlank { member.displayName },
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
              )
              Text(
                text = "Sin marcar",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
              )
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun GroupedAttendanceHistoryCard(
  group: AttendanceHistoryGroup,
  project: Project?,
  currentUserId: String,
  currentUserEmail: String,
  isAdminForRecord: Boolean,
  isSoloRestricted: Boolean,
  showLocationSummary: Boolean,
  workerProfiles: List<WorkerProfile>,
  allProjects: List<Project>,
  codeCatalog: WorkspaceCodeCatalog,
  onLinkEmail: (AttendanceRecord) -> Unit,
  onEditEntryTime: (AttendanceRecord) -> Unit,
  onEditLunchTime: (AttendanceRecord) -> Unit,
  onEditExitTime: (AttendanceRecord) -> Unit,
  onToggleModality: (AttendanceRecord) -> Unit,
  onDeleteRecord: (AttendanceRecord) -> Unit,
) {
  var membersExpanded by remember(group.groupKey) { mutableStateOf(false) }
  val isDark = LocalIsDarkTheme.current
  val completeColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val exitColor = if (isDark) SafetyAmberDark else SafetyAmber
  val standbyAccent = if (isDark) StandbyAccentDark else StandbyAccentLight
  val standbyBg = if (isDark) StandbyBgDark else StandbyBgLight
  val projectsMap = remember(allProjects, project) {
    buildMap {
      allProjects.forEach { put(it.id, it) }
      if (project != null) put(project.id, project)
    }
  }
  val lead = group.records.first()
  val workType = group.workType
  val isStandby = group.modality == AttendanceModality.STANDBY && workType == AttendanceWorkType.PROYECTO
  val isCasa = workType == AttendanceWorkType.CASA
  val (wtBg, wtFg) = workTypeVisualColors(workType, isDark)
  val resolvedCode = lead.resolvedCode(projectsMap, codeCatalog)
  val resolvedPlace = lead.resolvedPlaceName(projectsMap, codeCatalog)
  val markerLabel = resolveMarkerLabel(lead, project, workerProfiles)
  val hasPendingWrites = group.records.any { it.hasPendingWrites }
  val canEditAny = project != null && !isCasa

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("grouped_attendance_card_${group.dateKey}"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(
      containerColor = if (isStandby) standbyBg.copy(alpha = 0.22f) else MaterialTheme.colorScheme.surface,
    ),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text = group.displayDate,
              style = MonoMetricStyle.copy(fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurface),
            )
            if (resolvedCode.isNotBlank()) {
              Surface(color = wtBg, shape = RoundedCornerShape(6.dp)) {
                Text(
                  text = resolvedCode,
                  style = MonoMetricStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                  color = wtFg,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
            if (workType == AttendanceWorkType.PROYECTO && project != null) {
              ProjectTypeBadge(type = project.resolvedType)
            }
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(
                text = "Grupo (${group.records.size})",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
            if (isStandby) {
              Surface(color = standbyAccent.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                Text(
                  text = "Standby",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = standbyAccent,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
            if (hasPendingWrites) {
              Surface(color = exitColor.copy(alpha = 0.16f), shape = RoundedCornerShape(6.dp)) {
                Text(
                  text = "Pendiente de carga",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = exitColor,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                )
              }
            }
          }
          Text(
            text = if (resolvedCode.isNotBlank()) "[$resolvedCode] $resolvedPlace" else resolvedPlace,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          if (markerLabel != null) {
            Text(
              text = markerLabel,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (showLocationSummary && (!group.entryCoordsLabel.isNullOrBlank() || !group.exitCoordsLabel.isNullOrBlank())) {
            val locText = listOfNotNull(
              group.entryCoordsLabel?.let { "Ing: $it" },
              group.exitCoordsLabel?.let { "Sal: $it" },
            ).joinToString(" | ")
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
              Icon(Icons.Rounded.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(13.dp))
              Text(text = locText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
            }
          }
        }
      }

      // Shared Entry / Exit / Lunch summary
      if (!isCasa) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Surface(
            modifier = Modifier.weight(1f).height(44.dp),
            shape = RoundedCornerShape(10.dp),
            color = completeColor.copy(alpha = if (group.entryTime.isNotBlank()) 0.12f else 0.04f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(Icons.Rounded.Login, contentDescription = null, tint = completeColor, modifier = Modifier.size(16.dp))
              Text(
                text = "Ing: ${group.entryTime.ifBlank { "—" }}",
                style = MonoMetricStyle.copy(
                  fontSize = 13.sp,
                  fontWeight = FontWeight.Bold,
                  color = if (group.entryTime.isNotBlank()) completeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
              )
            }
          }
          Surface(
            modifier = Modifier.weight(1f).height(44.dp),
            shape = RoundedCornerShape(10.dp),
            color = exitColor.copy(alpha = if (group.exitTime.isNotBlank()) 0.12f else 0.04f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(Icons.Rounded.Logout, contentDescription = null, tint = exitColor, modifier = Modifier.size(16.dp))
              Text(
                text = "Sal: ${group.exitTime.ifBlank { "—" }}",
                style = MonoMetricStyle.copy(
                  fontSize = 13.sp,
                  fontWeight = FontWeight.Bold,
                  color = if (group.exitTime.isNotBlank()) exitColor else MaterialTheme.colorScheme.onSurfaceVariant,
                ),
              )
            }
          }
        }
        if (group.lunchTime.isNotBlank()) {
          Text(
            text = "Almuerzo: ${formatLunchWindow(group.lunchTime)}",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Members chips
      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        group.records.forEach { rec ->
          val isOwn = rec.belongsToUser(currentUserId, currentUserEmail, workerProfiles = workerProfiles)
          val name = resolveProfileDisplayName(
            email = rec.normalizedEmail.ifBlank { rec.userId },
            fallbackName = rec.userName,
            workerProfiles = workerProfiles,
            projects = allProjects.ifEmpty { listOfNotNull(project) },
          )
          val isBodTag = workType == AttendanceWorkType.PROYECTO &&
            !isStandaloneAttendanceProjectId(rec.projectId) &&
            rec.resolvedWorkType == AttendanceWorkType.BODEGA
          val chipText = buildString {
            append(name)
            if (isOwn) append(" (Tú)")
            if (isBodTag) append(" · Bodega")
          }
          Surface(
            color = if (isOwn) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Text(
              text = chipText,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = if (isOwn) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
      }

      // Expandable per-member actions
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(min = 48.dp)
          .clip(RoundedCornerShape(10.dp))
          .clickable { membersExpanded = !membersExpanded }
          .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(Icons.Rounded.Groups, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
          Text(
            text = if (membersExpanded) "Ocultar integrantes" else "Integrantes (${group.records.size})",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
          )
        }
        Icon(
          imageVector = if (membersExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          contentDescription = if (membersExpanded) "Ocultar integrantes" else "Mostrar integrantes",
          tint = MaterialTheme.colorScheme.primary,
        )
      }

      if (membersExpanded) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          group.records.forEach { rec ->
            val memberName = resolveProfileDisplayName(
              email = rec.normalizedEmail.ifBlank { rec.userId },
              fallbackName = rec.userName,
              workerProfiles = workerProfiles,
              projects = allProjects.ifEmpty { listOfNotNull(project) },
            )
            val isOwn = rec.belongsToUser(currentUserId, currentUserEmail, workerProfiles = workerProfiles)
            val isMarkedByMe = !isOwn && currentUserEmail.isNotBlank() && rec.markedByEmail.equals(currentUserEmail, ignoreCase = true)
            val canDelete = project != null && (isOwn || isMarkedByMe || isAdminForRecord)
            val isUnlinked = !rec.normalizedEmail.contains("@")
            val isBodRec = workType == AttendanceWorkType.PROYECTO &&
              !isStandaloneAttendanceProjectId(rec.projectId) &&
              rec.resolvedWorkType == AttendanceWorkType.BODEGA
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = if (isBodRec) "$memberName · Bodega" else memberName,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (canDelete) {
                    IconButton(
                      onClick = { onDeleteRecord(rec) },
                      modifier = Modifier.size(48.dp),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Eliminar asistencia de $memberName",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  }
                }
                if (isUnlinked) {
                  TextButton(onClick = { onLinkEmail(rec) }) {
                    Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Vincular correo")
                  }
                }
                if (canEditAny && rec.resolvedWorkType != AttendanceWorkType.CASA) {
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    OutlinedButton(
                      onClick = { onEditEntryTime(rec) },
                      modifier = Modifier.heightIn(min = 48.dp),
                      colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                        containerColor = completeColor.copy(alpha = if (rec.entryTime.isNotBlank()) 0.14f else 0.04f),
                        contentColor = if (rec.entryTime.isNotBlank()) completeColor else MaterialTheme.colorScheme.onSurfaceVariant,
                      ),
                      border = BorderStroke(1.dp, completeColor.copy(alpha = if (rec.entryTime.isNotBlank()) 0.45f else 0.25f)),
                    ) {
                      Icon(Icons.Rounded.Login, contentDescription = null, modifier = Modifier.size(14.dp))
                      Spacer(modifier = Modifier.width(4.dp))
                      Text(
                        text = "Ing: ${rec.entryTime.ifBlank { "—" }}",
                        style = MonoMetricStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                      )
                    }
                    OutlinedButton(
                      onClick = { onEditExitTime(rec) },
                      modifier = Modifier.heightIn(min = 48.dp),
                      colors = androidx.compose.material3.ButtonDefaults.outlinedButtonColors(
                        containerColor = exitColor.copy(alpha = if (rec.exitTime.isNotBlank()) 0.14f else 0.04f),
                        contentColor = if (rec.exitTime.isNotBlank()) exitColor else MaterialTheme.colorScheme.onSurfaceVariant,
                      ),
                      border = BorderStroke(1.dp, exitColor.copy(alpha = if (rec.exitTime.isNotBlank()) 0.45f else 0.25f)),
                    ) {
                      Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(14.dp))
                      Spacer(modifier = Modifier.width(4.dp))
                      Text(
                        text = "Sal: ${rec.exitTime.ifBlank { "—" }}",
                        style = MonoMetricStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                      )
                    }
                    OutlinedButton(
                      onClick = { onEditLunchTime(rec) },
                      modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                      Text(if (rec.lunchTime.isNotBlank()) "Alm: ${rec.lunchTime}" else "Almuerzo")
                    }
                    if (!isSoloRestricted && rec.resolvedWorkType == AttendanceWorkType.PROYECTO) {
                      OutlinedButton(
                        onClick = { onToggleModality(rec) },
                        modifier = Modifier.heightIn(min = 48.dp),
                      ) {
                        Text(rec.resolvedModality.label)
                      }
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}

private fun shiftMonthKey(monthKey: String, deltaMonths: Int): String {
  val parts = monthKey.split("-")
  val year = parts.getOrNull(0)?.toIntOrNull() ?: return monthKey
  val month = parts.getOrNull(1)?.toIntOrNull() ?: return monthKey
  val cal = Calendar.getInstance().apply {
    clear()
    set(Calendar.YEAR, year)
    set(Calendar.MONTH, month - 1)
    set(Calendar.DAY_OF_MONTH, 1)
    add(Calendar.MONTH, deltaMonths)
  }
  return "%04d-%02d".format(Locale.US, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1)
}

private fun formatMonthTitle(monthKey: String): String {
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

@Composable
private fun AttendanceResolutionBanner(
  resolutions: List<AttendanceApprovalRequest>,
  onDismissAll: () -> Unit,
) {
  val latest = resolutions.firstOrNull() ?: return
  val hasRejected = resolutions.any { it.resolvedStatus == ApprovalStatus.REJECTED }
  val allRejected = resolutions.all { it.resolvedStatus == ApprovalStatus.REJECTED }
  val accentColor = if (allRejected || hasRejected) {
    MaterialTheme.colorScheme.error
  } else {
    MaterialTheme.colorScheme.primary
  }
  val containerColor = if (allRejected || hasRejected) {
    MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
  } else {
    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
  }
  Surface(
    color = containerColor,
    shape = RoundedCornerShape(16.dp),
    border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("attendance_resolution_banner"),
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
            text = if (resolutions.size == 1) {
              "Solicitud ${latest.resolvedStatus.label.lowercase(Locale.ROOT)}"
            } else {
              "${resolutions.size} confirmaciones de solicitudes"
            },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            color = accentColor,
          )
        }
        TextButton(
          onClick = onDismissAll,
          modifier = Modifier.testTag("dismiss_attendance_resolution_banner"),
        ) {
          Text("Entendido")
        }
      }
      resolutions.take(3).forEach { req ->
        val approved = req.resolvedStatus == ApprovalStatus.APPROVED
        val badgeColor = if (approved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
        val roleSuffix = req.resolvedByRoleLabel.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
        val byText = req.resolvedByName.takeIf { it.isNotBlank() }?.let { " · por $it$roleSuffix" }.orEmpty()
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            imageVector = if (approved) Icons.Rounded.Check else Icons.Rounded.Close,
            contentDescription = null,
            tint = badgeColor,
            modifier = Modifier.size(16.dp),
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
private fun AttendancePendingApprovalsCard(
  pendingRequests: List<AttendanceApprovalRequest>,
  todayDateKey: String,
  offlineQueuedCount: Int,
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  isMutating: Boolean,
  onApprove: (AttendanceApprovalRequest) -> Unit,
  onReject: (AttendanceApprovalRequest) -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val amberColor = if (isDark) SafetyAmberDark else SafetyAmber
  val pastDateCount = pendingRequests.count { it.dateKey.isNotBlank() && it.dateKey < todayDateKey }
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("attendance_pending_approvals_card"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      width = if (pendingRequests.isNotEmpty()) 1.5.dp else 1.dp,
      color = if (pendingRequests.isNotEmpty()) MaterialTheme.colorScheme.primary.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outlineVariant,
    ),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clickable(onClick = onToggleExpanded)
          .testTag("toggle_attendance_pending_approvals"),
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
            text = "Solicitudes por aprobar (${pendingRequests.size})",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (pastDateCount > 0) {
            Surface(
              color = amberColor.copy(alpha = 0.16f),
              shape = RoundedCornerShape(8.dp),
            ) {
              Text(
                text = "$pastDateCount ant.",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = amberColor,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
              )
            }
          }
          Icon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (expanded) "Plegar solicitudes por aprobar" else "Desplegar solicitudes por aprobar",
          )
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          if (offlineQueuedCount > 0) {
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
            Text(
              text = "Sin solicitudes pendientes por aprobar.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          } else {
            pendingRequests.forEach { req ->
              val isPastDate = req.dateKey.isNotBlank() && req.dateKey < todayDateKey
              val isEditOrDelete = req.resolvedType.requiresAdminOnly
              val gpsLabel = formatCoordinatesLabel(req.latitude, req.longitude)
              val projLabel = listOfNotNull(
                req.projectCode.takeIf { it.isNotBlank() },
                req.projectName.takeIf { it.isNotBlank() },
              ).joinToString(" · ")
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("attendance_pending_request_${req.id}"),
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
                          text = req.resolvedType.label,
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
                      text = req.displayDate.ifBlank { req.dateKey },
                      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    )
                  }
                  Text(
                    text = "${req.targetUserName.ifBlank { req.targetUserEmail }} · $projLabel",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  if (req.resolvedWorkType == AttendanceWorkType.CASA) {
                    Text(
                      text = "001 · En casa",
                      style = MaterialTheme.typography.bodySmall,
                    )
                  } else {
                    HighlightedEntryExitRow(
                      entryTime = req.entryTime,
                      exitTime = req.exitTime,
                      lunchTime = req.lunchTime,
                    )
                  }
                  if (req.originalSummary.isNotBlank()) {
                    Text(
                      text = req.originalSummary,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.primary,
                    )
                  }
                  if (req.note.isNotBlank()) {
                    Text(
                      text = req.note,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Text(
                    text = buildString {
                      append("${req.requesterName.ifBlank { req.requesterEmail }} (${req.resolvedRequesterRole.shortLabel})")
                      if (gpsLabel != null) append(" · GPS: $gpsLabel")
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    OutlinedButton(
                      onClick = { onReject(req) },
                      enabled = !isMutating,
                      colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                      modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("attendance_reject_request_${req.id}"),
                    ) {
                      Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("Rechazar")
                    }
                    Button(
                      onClick = { onApprove(req) },
                      enabled = !isMutating,
                      modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("attendance_approve_request_${req.id}"),
                    ) {
                      Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(modifier = Modifier.width(4.dp))
                      Text("Aprobar")
                    }
                  }
                }
              }
            }
          }
        }
      }
    }
  }
}
