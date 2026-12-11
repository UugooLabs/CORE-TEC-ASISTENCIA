package com.example.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FreeBreakfast
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.export.AttendanceExcelExporter
import com.example.location.DeviceCoordinates
import com.example.location.DeviceLocationHelper
import com.example.model.ApprovalRequestType
import com.example.model.ApprovalStatus
import com.example.model.AttendanceApprovalRequest
import com.example.model.AttendanceCrew
import com.example.model.AttendanceDetailGroupKind
import com.example.model.AttendanceModality
import com.example.model.AttendanceOvertimeBreakdown
import com.example.model.AttendanceRecord
import com.example.model.AttendanceWorkType
import com.example.model.CrewMember
import com.example.model.OvertimePolicy
import com.example.model.Project
import com.example.model.STANDALONE_BODEGA_PROJECT_ID
import com.example.model.STANDALONE_OFICINA_PROJECT_ID
import com.example.model.WorkerProfile
import com.example.model.WorkspaceCodeCatalog
import com.example.model.approvalNotificationKey
import com.example.model.buildAttendanceMemberDetailGroups
import com.example.model.computeMonthlyAttendanceSummary
import com.example.model.computeUserMonthlyProfileStats
import com.example.model.dayRateLabelForRecord
import com.example.model.filterMyAndMarkedAttendanceRecords
import com.example.model.formatDurationMinutes
import com.example.model.formatLunchWindow
import com.example.model.formatRecordLocationSummary
import com.example.model.policyProjectKeyForRecord
import com.example.model.resolveProfileDisplayName
import com.example.ui.components.ManualTimePickerDialog
import com.example.ui.components.ProjectTypeBadge
import com.example.ui.components.formatUtcMillisToDdMmYyyy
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
private const val SECTION_DETAILS = "details"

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
  val acknowledgedApprovalKeys by viewModel.acknowledgedApprovalKeys.collectAsStateWithLifecycle()
  val workerProfiles by viewModel.workerProfilesState.collectAsStateWithLifecycle()
  val collaboratorDirectory by viewModel.collaboratorDirectory.collectAsStateWithLifecycle()
  val collapsedSections by viewModel.collapsedAttendanceSections.collectAsStateWithLifecycle()
  val manualCrewMap by viewModel.manualCrewSelectionByProject.collectAsStateWithLifecycle()
  val extraMembersMap by viewModel.extraCrewMembersByProject.collectAsStateWithLifecycle()
  val todayHolidayOverrideMap by viewModel.todayHolidayOverrideByProject.collectAsStateWithLifecycle()
  val selectedProjectId by viewModel.selectedAttendanceProjectId.collectAsStateWithLifecycle()
  val overtimePolicy by viewModel.overtimePolicy.collectAsStateWithLifecycle()
  val overtimePolicyByProject by viewModel.overtimePolicyByProject.collectAsStateWithLifecycle()
  val workspaceCodeCatalog by viewModel.workspaceCodeCatalog.collectAsStateWithLifecycle()
  val selectedMonth by viewModel.selectedAttendanceMonth.collectAsStateWithLifecycle()
  val capabilities by viewModel.effectiveCapabilities.collectAsStateWithLifecycle()
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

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

  val isAdminPlatinumOrGold = capabilities.canApproveAllAttendanceRequests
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

  LaunchedEffect(isCorporateSolo, isBodegueroSolo) {
    val allowed = AttendanceWorkType.selectableTypesFor(
      isCorporateSolo = isCorporateSolo,
      isBodegueroSolo = isBodegueroSolo,
      includeProyecto = !isSoloRestricted,
    )
    if (selectedTodayWorkType != AttendanceWorkType.CUSTOM && selectedTodayWorkType !in allowed) {
      selectedTodayWorkType = allowed.firstOrNull() ?: AttendanceWorkType.PROYECTO
    }
    if (isSoloRestricted) {
      selectedTodayModality = AttendanceModality.NORMAL
    }
  }
  var showTodayLunchDialog by remember { mutableStateOf(false) }
  var showCustomTodayLunchPicker by remember { mutableStateOf(false) }
  var showPastAttendanceDialog by remember { mutableStateOf(false) }
  var showAddFichaMemberDialog by remember { mutableStateOf(false) }
  var showOvertimeConfigDialog by remember { mutableStateOf(false) }
  var exportedExcelFile by remember { mutableStateOf<File?>(null) }
  var recordEditTarget by remember { mutableStateOf<RecordTimeEditTarget?>(null) }
  var recordLunchEditTarget by remember { mutableStateOf<Pair<AttendanceRecord, Project>?>(null) }
  var showCustomRecordLunchPicker by remember { mutableStateOf(false) }
  var recordToDelete by remember { mutableStateOf<AttendanceRecord?>(null) }
  var linkMemberTarget by remember { mutableStateOf<LinkMemberTarget?>(null) }
  var profileStatsTarget by remember { mutableStateOf<Pair<String, String>?>(null) }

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

  val teamSummary = remember(allRecords, selectedMonth, overtimePolicy, overtimePolicyByProject, workerProfiles) {
    computeMonthlyAttendanceSummary(
      records = allRecords,
      monthKey = selectedMonth,
      filterUserId = null,
      filterUserEmail = null,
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

  val detailGroups = remember(
    activeProjects,
    workerProfiles,
    teamSummary,
    selectedMonth,
    isAdminPlatinumOrGold,
  ) {
    if (!isAdminPlatinumOrGold) {
      emptyList()
    } else {
      buildAttendanceMemberDetailGroups(
        activeProjects = activeProjects,
        workerProfiles = workerProfiles,
        teamSummary = teamSummary,
        monthKey = selectedMonth,
      )
    }
  }
  var collapsedDetailGroupIds by remember { mutableStateOf(emptySet<String>()) }

  val todayKey = remember { viewModel.todayDateKey() }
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
  val pendingUploadCountToday = remember(todayRecordsForSelected, myPendingApprovalRequests, todayKey) {
    todayRecordsForSelected.count { it.hasPendingWrites } +
      myPendingApprovalRequests.count { it.dateKey == todayKey && it.hasPendingWrites }
  }

  val isTodayHoliday = remember(effectiveClockProject, todayRecordsForSelected, todayHolidayOverrideMap) {
    effectiveClockProject?.let { proj ->
      if (todayRecordsForSelected.isNotEmpty()) {
        todayRecordsForSelected.any { it.holiday }
      } else {
        todayHolidayOverrideMap[proj.id] ?: false
      }
    } ?: false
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
  val isDetailsCollapsed = SECTION_DETAILS in collapsedSections

  Scaffold(
    modifier = modifier,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Column {
            Text(
              text = "Asistencia a Proyectos",
              style = MaterialTheme.typography.titleLarge,
            )
            Text(
              text = "Cuadrillas · Ingreso y salida de parque · Cómputo mensual",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
                text = "Tu perfil ya está activo. Cuando te asignen o crees un proyecto podrás registrar asistencia diaria aquí.",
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
              isTodayHoliday = isTodayHoliday,
              isMutating = isMutating,
              pendingUploadCountToday = pendingUploadCountToday,
              isCorporateSolo = isCorporateSolo,
              isBodegueroSolo = isBodegueroSolo,
              isAttendanceExempt = !isSoloRestricted && effectiveClockProject.isAttendanceExempt(currentUserEmail),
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
                val hasEntryToday = selectedTodayWorkType == AttendanceWorkType.CASA ||
                  todayRecordsForSelected.any {
                    it.resolvedWorkType == selectedTodayWorkType &&
                      (selectedTodayWorkType != AttendanceWorkType.CUSTOM || it.customActivityId == selectedTodayCustomActivityId) &&
                      it.entryTime.isNotBlank()
                  } ||
                  todayPendingForSelected.any { req ->
                    (req.resolvedType == ApprovalRequestType.ENTRY || req.resolvedType == ApprovalRequestType.MANUAL_ENTRY) &&
                      req.resolvedWorkType == selectedTodayWorkType &&
                      (selectedTodayWorkType != AttendanceWorkType.CUSTOM || req.customActivityId == selectedTodayCustomActivityId) &&
                      req.entryTime.isNotBlank()
                  }
                if (!hasEntryToday) {
                  Toast.makeText(
                    context,
                    "Debes registrar primero un ingreso antes de marcar la salida",
                    Toast.LENGTH_SHORT,
                  ).show()
                } else {
                  viewModel.prepareCrewSelectionForExit(
                    project = effectiveClockProject,
                    dateKey = todayKey,
                    workType = selectedTodayWorkType,
                    customActivityId = selectedTodayCustomActivityId,
                  )
                  requestOrRefreshLocation()
                  val nowStr = SimpleDateFormat("HH:mm", Locale.US).format(Date())
                  crewConfirmRequest = CrewConfirmRequest(isEntry = false, initialTimeHhMm = nowStr)
                }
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
                val hasEntryToday = selectedTodayWorkType == AttendanceWorkType.CASA ||
                  todayRecordsForSelected.any {
                    it.resolvedWorkType == selectedTodayWorkType &&
                      (selectedTodayWorkType != AttendanceWorkType.CUSTOM || it.customActivityId == selectedTodayCustomActivityId) &&
                      it.entryTime.isNotBlank()
                  } ||
                  todayPendingForSelected.any { req ->
                    (req.resolvedType == ApprovalRequestType.ENTRY || req.resolvedType == ApprovalRequestType.MANUAL_ENTRY) &&
                      req.resolvedWorkType == selectedTodayWorkType &&
                      (selectedTodayWorkType != AttendanceWorkType.CUSTOM || req.customActivityId == selectedTodayCustomActivityId) &&
                      req.entryTime.isNotBlank()
                  }
                if (!hasEntryToday) {
                  Toast.makeText(
                    context,
                    "Debes registrar primero un ingreso antes de marcar la salida",
                    Toast.LENGTH_SHORT,
                  ).show()
                } else {
                  viewModel.prepareCrewSelectionForExit(
                    project = effectiveClockProject,
                    dateKey = todayKey,
                    workType = selectedTodayWorkType,
                    customActivityId = selectedTodayCustomActivityId,
                  )
                  requestOrRefreshLocation()
                  todayManualTarget = TodayClockTarget.EXIT
                }
              },
              onToggleTodayHoliday = {
                viewModel.toggleTodayHoliday(
                  project = effectiveClockProject,
                  currentIsHoliday = isTodayHoliday,
                  todayRecordsForProject = todayRecordsForSelected,
                )
              },
              onOpenPastDialog = {
                if (!viewModel.isValidAttendanceActor(workerProfiles)) {
                  Toast.makeText(
                    context,
                    "Tu ficha de personal debe tener correo y código asignado para registrar fechas",
                    Toast.LENGTH_LONG,
                  ).show()
                } else {
                  requestOrRefreshLocation()
                  showPastAttendanceDialog = true
                }
              },
            )
          }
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
                  val statusLabel = if (req.hasPendingWrites) {
                    "Pendiente de carga · Auto-sync"
                  } else {
                    "Esperando aprobación"
                  }
                  val hoursText = buildString {
                    if (req.entryTime.isNotBlank()) append("Ing ${req.entryTime}")
                    if (req.exitTime.isNotBlank()) {
                      if (isNotEmpty()) append(" · ")
                      append("Sal ${req.exitTime}")
                    }
                  }.ifBlank { req.resolvedWorkType.label }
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
                      Column(modifier = Modifier.weight(1f)) {
                        Text(
                          text = "${req.displayDate.ifBlank { req.dateKey }} · ${req.targetUserName.ifBlank { req.targetUserEmail }}",
                          style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                          text = "${req.projectName} · $hoursText",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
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

        // 2. Solo Administrativo Platinum y Gold: Reporte general Excel + Configuración de jornada laboral
        if (isAdminPlatinumOrGold) {
          item {
            val exportMonthsCount = remember(allRecords) {
              allRecords
                .filter {
                  it.monthKey.isNotBlank() &&
                    (it.entryTime.isNotBlank() || it.exitTime.isNotBlank() || it.resolvedWorkType == AttendanceWorkType.CASA)
                }
                .map { it.monthKey }
                .distinct()
                .size
            }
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
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Description,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(28.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Reporte general en Excel (.xlsx)",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  )
                  Text(
                    text = if (exportMonthsCount > 0) {
                      "$exportMonthsCount ${if (exportMonthsCount == 1) "hoja mensual" else "hojas mensuales"} · Fichas, GPS y días en casa"
                    } else {
                      "Genera libro por mes con horas, fichas y calendario"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Button(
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
                  Text("Excel")
                }
              }
            }
          }

          item {
            val halfDays = buildList {
              if (selectedProjectPolicy.saturday50 && !selectedProjectPolicy.saturday100) add("Sáb")
              if (selectedProjectPolicy.sunday50 && !selectedProjectPolicy.sunday100) add("Dom")
            }.joinToString("/")
            val specialDays = buildList {
              if (selectedProjectPolicy.saturday100) add("Sáb")
              if (selectedProjectPolicy.sunday100) add("Dom")
              if (selectedProjectPolicy.holiday100) add("Fer")
            }.joinToString("/").ifBlank { "Sin 100%" }
            val prefixProj = selectedProject?.name?.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
            val halfSegment = if (halfDays.isNotBlank()) " · 50%: $halfDays" else ""
            OutlinedButton(
              onClick = { showOvertimeConfigDialog = true },
              enabled = true,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("configure_overtime_policy_button"),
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
                  text = "Configuración de jornada laboral",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = if (activeProjects.isNotEmpty()) {
                    "$prefixProj${selectedProjectPolicy.summaryScheduleLabel()}$halfSegment · 100%: $specialDays (incluye Oficina y Bodega)"
                  } else {
                    "Oficina y Bodega · ${selectedProjectPolicy.summaryScheduleLabel()}$halfSegment · 100%: $specialDays"
                  },
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }

        // 3. Para todos: Selector de mes + Ver mi ficha y calendario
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
                    text = "${personalSummary.uniqueDaysCount} d trabajados · ${formatDurationMinutes(personalSummary.totalMinutes)}",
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
                  text = "Mis registros de ${formatMonthTitle(selectedMonth)} (${myAndMarkedMonthRecords.size})",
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
          if (myAndMarkedMonthRecords.isEmpty()) {
            item {
              Surface(
                color = MaterialTheme.colorScheme.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = "Sin registros tuyos ni marcados para integrantes en ${formatMonthTitle(selectedMonth)}. Toca Ingreso o Salida arriba, o usa \"Registrar fecha anterior\".",
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(16.dp),
                )
              }
            }
          } else {
            items(myAndMarkedMonthRecords, key = { "${it.projectId}_${it.id}" }) { record ->
              val proj = projectsById[record.projectId]
                ?: viewModel.resolveProjectForRecordOrRequest(record.projectId, record.adminEmails)
              val canEditTimes = proj != null && record.resolvedWorkType != AttendanceWorkType.CASA
              val isAdminForRecord = proj != null && viewModel.effectiveIsApproverAdmin(proj, capabilities.activePreview)
              val isOwnRecord = record.belongsToUser(currentUserId, currentUserEmail, workerProfiles = workerProfiles)
              val isMarkedByOtherByMe = !isOwnRecord &&
                currentUserEmail.isNotBlank() &&
                record.markedByEmail.equals(currentUserEmail, ignoreCase = true)
              val canDeleteRecord = proj != null && (isOwnRecord || isMarkedByOtherByMe || isAdminForRecord)
              val isUnlinkedNameOnly = !record.normalizedEmail.contains("@")
              val recBreakdown = teamSummary.overtimeByRecordKey[record.uniqueRecordKey]
              AttendanceHistoryCard(
                record = record,
                project = proj,
                overtimePolicy = overtimePolicyByProject[policyProjectKeyForRecord(record)]
                  ?: overtimePolicyByProject[record.projectId]
                  ?: overtimePolicy,
                breakdown = recBreakdown,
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
            }
          }
        }

        // 5. Por último, solo para Administrativo Platinum y Gold: Detalle por integrante separado por grupo
        if (isAdminPlatinumOrGold) {
          item {
            Surface(
              color = MaterialTheme.colorScheme.surface,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier
                .fillMaxWidth()
                .clickable { viewModel.toggleAttendanceSection(SECTION_DETAILS) }
                .testTag("toggle_details_section"),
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
                    imageVector = Icons.Rounded.Groups,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                  )
                  Column {
                    Text(
                      text = "Detalle por integrante · ${formatMonthTitle(selectedMonth)}",
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "${detailGroups.size} ${if (detailGroups.size == 1) "grupo" else "grupos"} · Proyectos, Corporativo y Bodeguero",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
                Icon(
                  imageVector = if (isDetailsCollapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                  contentDescription = if (isDetailsCollapsed) "Desplegar detalle por integrante" else "Plegar detalle por integrante",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }

          if (!isDetailsCollapsed) {
            if (detailGroups.isEmpty()) {
              item {
                Surface(
                  color = MaterialTheme.colorScheme.surface,
                  shape = RoundedCornerShape(16.dp),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = "Sin proyectos ni grupos registrados para mostrar en ${formatMonthTitle(selectedMonth)}.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                  )
                }
              }
            } else {
              detailGroups.forEach { group ->
                val isGroupCollapsed = group.id in collapsedDetailGroupIds
                val groupIcon = when (group.kind) {
                  AttendanceDetailGroupKind.PROJECT -> Icons.Rounded.Groups
                  AttendanceDetailGroupKind.CORPORATE -> Icons.Rounded.Badge
                  AttendanceDetailGroupKind.BODEGUERO -> Icons.Rounded.Warehouse
                  AttendanceDetailGroupKind.UNASSIGNED -> Icons.Rounded.Person
                }
                item(key = "header_${group.id}") {
                  Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                      .fillMaxWidth()
                      .clickable {
                        collapsedDetailGroupIds = if (isGroupCollapsed) {
                          collapsedDetailGroupIds - group.id
                        } else {
                          collapsedDetailGroupIds + group.id
                        }
                      }
                      .testTag("detail_group_header_${group.id}"),
                  ) {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                      Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f),
                      ) {
                        Icon(
                          imageVector = groupIcon,
                          contentDescription = null,
                          tint = MaterialTheme.colorScheme.primary,
                          modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                          Text(
                            text = group.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                          Text(
                            text = "${group.members.size} ${if (group.members.size == 1) "integrante" else "integrantes"} · ${formatDurationMinutes(group.totalMinutes)}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                      }
                      Icon(
                        imageVector = if (isGroupCollapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                        contentDescription = if (isGroupCollapsed) "Desplegar ${group.title}" else "Plegar ${group.title}",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }

                if (!isGroupCollapsed) {
                  if (group.members.isEmpty()) {
                    item(key = "empty_${group.id}") {
                      Surface(
                        color = MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                      ) {
                        Text(
                          text = "Sin integrantes asignados en este grupo.",
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.padding(14.dp),
                        )
                      }
                    }
                  } else {
                    items(group.members, key = { "${group.id}_${it.email}" }) { person ->
                      val isSelf = person.email.equals(currentUserEmail, ignoreCase = true)
                      PersonAttendanceDetailsCard(
                        person = person,
                        isCurrentUser = isSelf,
                        projectsById = projectsById,
                        defaultPolicy = overtimePolicy,
                        policyByProject = overtimePolicyByProject,
                        overtimeByRecordKey = teamSummary.overtimeByRecordKey,
                        initiallyExpanded = false,
                        workerProfiles = workerProfiles,
                        codeCatalog = workspaceCodeCatalog,
                        onOpenProfileStats = { profileStatsTarget = person.email to person.displayName },
                        onLinkEmail = if (!person.email.contains("@")) {
                          {
                            linkMemberTarget = LinkMemberTarget(
                              legacyKey = person.email,
                              legacyName = person.displayName,
                            )
                          }
                        } else null,
                        onToggleRecordHoliday = { rec -> viewModel.toggleRecordHoliday(rec) },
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
              "Registra tu hora de almuerzo de hoy (no descuenta horas del total del día)."
            } else {
              "Registra la hora de almuerzo para la cuadrilla seleccionada (${activeCrew.size} ${if (activeCrew.size == 1) "integrante" else "integrantes"}; no descuenta horas del total del día)."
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
      val isProjSupervisor = viewModel.effectiveIsSupervisor(proj, capabilities.activePreview)
      val isApproverUser = isProjApproverAdmin || isProjSupervisor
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
              isHoliday = isTodayHoliday,
              workType = workType,
              modality = modality,
              lunchTime = lunchToSave,
              latitude = lat,
              longitude = lon,
              customActivityId = customActivityId,
              note = comment,
            )
          } else {
            viewModel.markTodayExit(
              project = proj,
              members = activeCrew,
              manualTime = finalTime,
              isManualClock = isManualPicked,
              isHoliday = isTodayHoliday,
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
              "Actual: ${formatLunchWindow(rec.lunchTime)} (no descuenta horas del total)."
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

  // Register Past Date Dialog (inherits main page activity/modality/project; mirrors Confirmar ingreso + 2 times + calendar + feriado)
  if (showPastAttendanceDialog && effectiveClockProject != null) {
    AddPastAttendanceDialog(
      project = effectiveClockProject,
      inheritedWorkType = selectedTodayWorkType,
      inheritedCustomActivityId = selectedTodayCustomActivityId,
      inheritedModality = if (isSoloRestricted) AttendanceModality.NORMAL else selectedTodayModality,
      predefinedMembers = predefinedMembers,
      allRecords = allRecords,
      workerProfiles = workerProfiles,
      defaultSelf = viewModel.defaultSelfCrewMember(),
      isSoloRestricted = isSoloRestricted,
      codeCatalog = workspaceCodeCatalog,
      approvalNoticeForProject = { chosenProj, alreadyRegistered ->
        val isProjApproverAdmin = viewModel.effectiveIsApproverAdmin(chosenProj, capabilities.activePreview)
        val isProjAdminAny = viewModel.effectiveIsAdmin(chosenProj, capabilities.activePreview)
        val isProjSupervisor = viewModel.effectiveIsSupervisor(chosenProj, capabilities.activePreview)
        when {
          isProjApproverAdmin -> null
          isProjAdminAny -> "Como Administrativo Corporativo registrar o editar fechas anteriores se envía a aprobación."
          alreadyRegistered -> "Esta fecha ya está marcada: modificarla enviará una solicitud al Administrativo."
          isProjSupervisor -> "Como Supervisor puedes registrar fechas anteriores nuevas; editar fechas ya marcadas requiere Administrativo."
          else -> "Registrar una fecha anterior enviará una solicitud para autorización de Supervisor o Administrativo."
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
      onDismiss = { showPastAttendanceDialog = false },
      onSave = { proj, utcMillis, members, entry, exit, lunchTime, holiday, note, workType, customActivityId, modality, lat, lon ->
        viewModel.savePastAttendance(
          project = proj,
          utcDateMillis = utcMillis,
          members = members,
          entryTime = entry,
          exitTime = exit,
          lunchTime = lunchTime,
          holiday = holiday,
          note = note,
          workType = workType,
          modality = modality,
          latitude = lat,
          longitude = lon,
          customActivityId = customActivityId,
        )
        showPastAttendanceDialog = false
      },
    )
  }

  // Per-Project + Oficina/Bodega Overtime Policy Config Dialog
  if (showOvertimeConfigDialog) {
    val scheduleTargets = remember(activeProjects, workerProfiles, projectsState) {
      activeProjects + listOf(
        viewModel.standaloneScheduleTarget(STANDALONE_OFICINA_PROJECT_ID),
        viewModel.standaloneScheduleTarget(STANDALONE_BODEGA_PROJECT_ID),
      )
    }
    OvertimeConfigDialog(
      projects = scheduleTargets,
      initialProject = selectedProject ?: scheduleTargets.firstOrNull(),
      policiesByProject = overtimePolicyByProject,
      fallbackPolicy = overtimePolicy,
      onDismiss = { showOvertimeConfigDialog = false },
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
      val resolvedTargetFicha = com.example.model.resolveWorkerProfileForIdentity(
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
    val isAdminForRecord = proj == null || viewModel.effectiveIsApproverAdmin(proj, capabilities.activePreview)
    val isLegacyUnlinked = !rec.normalizedEmail.contains("@")
    val canDeleteDirectly = isAdminForRecord || isLegacyUnlinked
    AlertDialog(
      onDismissRequest = { recordToDelete = null },
      title = {
        Text(if (canDeleteDirectly) "Confirmar eliminación de horas" else "Solicitar eliminación de horas")
      },
      text = {
        Text(
          if (canDeleteDirectly) {
            "¿Seguro que deseas borrar las horas registradas de ${rec.userName.ifBlank { rec.userEmail }} el ${rec.displayDate} en ${rec.projectName} (${rec.entryTime.ifBlank { "—" }} a ${rec.exitTime.ifBlank { "—" }})? Esta acción no se puede deshacer."
          } else {
            "Solo un Administrativo puede borrar una fecha ya marcada. ¿Enviar solicitud para eliminar las horas de ${rec.userName.ifBlank { rec.userEmail }} el ${rec.displayDate} en ${rec.projectName}?"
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
  val specialRateLabel = dayRateLabelForRecord(record, overtimePolicy)
  val rateChipText = when {
    isCasa -> "En casa"
    isStandby -> "Standby"
    breakdown != null && breakdown.overtime100Minutes > 0 ->
      specialRateLabel ?: "100%: ${formatDurationMinutes(breakdown.overtime100Minutes)}"
    breakdown != null && breakdown.overtime50Minutes > 0 ->
      "+50%: ${formatDurationMinutes(breakdown.overtime50Minutes)}"
    specialRateLabel != null -> specialRateLabel
    else -> null
  }
  val rateChipColor = when {
    isCasa -> casaColor
    isStandby -> standbyAccent
    breakdown?.overtime100Minutes ?: 0 > 0 || specialRateLabel != null -> extra100Color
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
                if (markerLabel != null) append("Registrado por $markerLabel")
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

        if (durationMin > 0) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(8.dp),
          ) {
            Text(
              text = formatDurationMinutes(durationMin),
              style = MonoMetricStyle.copy(
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              ),
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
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
              text = "Modalidad: En casa · 0.00 h",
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
                text = "Ingreso: ${record.entryTime.ifBlank { "—" }}",
                style = MonoMetricStyle.copy(
                  fontSize = 13.sp,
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
                text = "Salida: ${record.exitTime.ifBlank { "—" }}",
                style = MonoMetricStyle.copy(
                  fontSize = 13.sp,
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
                  "Almuerzo: ${formatLunchWindow(record.lunchTime)}"
                } else if (canEditTimes) {
                  "Almuerzo (1h): Marcar"
                } else {
                  "Almuerzo: —"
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
