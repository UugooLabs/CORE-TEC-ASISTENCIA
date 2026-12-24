package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FreeBreakfast
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.location.DeviceCoordinates
import com.example.model.ApprovalRequestType
import com.example.model.ApprovalStatus
import com.example.model.AttendanceApprovalRequest
import com.example.model.AttendanceCrew
import com.example.model.AttendanceMarkingSettings
import com.example.model.AttendanceModality
import com.example.model.AttendanceOvertimeBreakdown
import com.example.model.AttendanceRecord
import com.example.model.AttendanceWorkType
import com.example.model.CollaboratorDirectoryEntry
import com.example.model.CrewMember
import com.example.model.CustomAttendanceActivity
import com.example.model.OvertimePolicy
import com.example.model.PersonMonthlyAttendance
import com.example.model.Project
import com.example.model.UserAttendanceMarkingSetting
import com.example.model.WorkerProfile
import com.example.model.WorkspaceCodeCatalog
import com.example.model.formatCoordinatesLabel
import com.example.model.formatLunchWindow
import com.example.model.formatRecordLocationSummary
import com.example.model.formatScheduleWindow
import com.example.model.isAttendanceLateOver10Min
import com.example.model.isOfficialBodegueroMember
import com.example.model.isStandaloneAttendanceProjectId
import com.example.model.normalizeUserCode
import com.example.model.parseScheduleWindow
import com.example.model.policyProjectKeyForRecord
import com.example.model.resolveConciseCargoLabel
import com.example.model.resolveProfileDisplayName
import com.example.model.resolveWorkerProfileForIdentity
import com.example.model.scheduledStartMinutesForDate
import com.example.model.suggestCrewFromPreviousDay
import com.example.ui.components.AttendanceCalendarPickerDialog
import com.example.ui.components.ManualTimePickerDialog
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatUtcMillisToDdMmYyyy
import com.example.ui.components.todayUtcMillis
import com.example.ui.theme.BodegaAccentDark
import com.example.ui.theme.BodegaAccentLight
import com.example.ui.theme.BodegaBgDark
import com.example.ui.theme.BodegaBgLight
import com.example.ui.theme.CasaAccentDark
import com.example.ui.theme.CasaAccentLight
import com.example.ui.theme.CasaBgDark
import com.example.ui.theme.CasaBgLight
import com.example.ui.theme.CompleteGreenDark
import com.example.ui.theme.CompleteGreenLight
import com.example.ui.theme.CongresoAccentDark
import com.example.ui.theme.CongresoAccentLight
import com.example.ui.theme.CongresoBgDark
import com.example.ui.theme.CongresoBgLight
import com.example.ui.theme.CursoAccentDark
import com.example.ui.theme.CursoAccentLight
import com.example.ui.theme.CursoBgDark
import com.example.ui.theme.CursoBgLight
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.OficinaAccentDark
import com.example.ui.theme.OficinaAccentLight
import com.example.ui.theme.OficinaBgDark
import com.example.ui.theme.OficinaBgLight
import com.example.ui.theme.SafetyAmber
import com.example.ui.theme.SafetyAmberDark
import com.example.ui.theme.StandbyAccentDark
import com.example.ui.theme.StandbyAccentLight
import com.example.ui.theme.StandbyBgDark
import com.example.ui.theme.StandbyBgLight
import com.example.ui.theme.ViajeAccentDark
import com.example.ui.theme.ViajeAccentLight
import com.example.ui.theme.ViajeBgDark
import com.example.ui.theme.ViajeBgLight
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@Composable
fun workTypeVisualColors(workType: AttendanceWorkType, isDark: Boolean): Pair<Color, Color> = when (workType) {
  AttendanceWorkType.PROYECTO -> {
    val fg = if (isDark) CompleteGreenDark else CompleteGreenLight
    fg.copy(alpha = 0.14f) to fg
  }
  AttendanceWorkType.OFICINA -> (if (isDark) OficinaBgDark else OficinaBgLight) to (if (isDark) OficinaAccentDark else OficinaAccentLight)
  AttendanceWorkType.BODEGA -> (if (isDark) BodegaBgDark else BodegaBgLight) to (if (isDark) BodegaAccentDark else BodegaAccentLight)
  AttendanceWorkType.VIAJE -> (if (isDark) ViajeBgDark else ViajeBgLight) to (if (isDark) ViajeAccentDark else ViajeAccentLight)
  AttendanceWorkType.CURSO -> (if (isDark) CursoBgDark else CursoBgLight) to (if (isDark) CursoAccentDark else CursoAccentLight)
  AttendanceWorkType.CONGRESO -> (if (isDark) CongresoBgDark else CongresoBgLight) to (if (isDark) CongresoAccentDark else CongresoAccentLight)
  AttendanceWorkType.CASA -> (if (isDark) CasaBgDark else CasaBgLight) to (if (isDark) CasaAccentDark else CasaAccentLight)
  AttendanceWorkType.CUSTOM -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.secondary
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttendanceStatusLegendBar(modifier: Modifier = Modifier) {
  val isDark = LocalIsDarkTheme.current
  val greenColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val yellowColor = if (isDark) SafetyAmberDark else SafetyAmber
  val grayColor = MaterialTheme.colorScheme.outline
  Surface(
    color = MaterialTheme.colorScheme.surface,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = modifier
      .fillMaxWidth()
      .testTag("attendance_status_legend_bar"),
  ) {
    FlowRow(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      horizontalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterHorizontally),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      LegendDotItem(label = "Marcó", color = greenColor)
      LegendDotItem(label = "Solo ingreso", color = yellowColor)
      LegendDotItem(label = "Sin marcar", color = grayColor)
    }
  }
}

private fun formatTodayHeadlineEs(date: Date = Date()): String {
  val es = Locale("es", "ES")
  val raw = SimpleDateFormat("EEEE d 'de' MMMM", es).format(date)
  val cap = raw.replaceFirstChar { if (it.isLowerCase()) it.titlecase(es) else it.toString() }
  return "Hoy: $cap"
}

@Composable
private fun LegendDotItem(label: String, color: Color) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Box(
      modifier = Modifier
        .size(10.dp)
        .clip(CircleShape)
        .background(color),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = MaterialTheme.colorScheme.onSurface,
    )
  }
}

@Composable
fun HighlightedTimePill(
  label: String,
  time: String,
  isEntry: Boolean,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val accent = if (isEntry) {
    if (isDark) CompleteGreenDark else CompleteGreenLight
  } else {
    if (isDark) SafetyAmberDark else SafetyAmber
  }
  val hasTime = time.isNotBlank() && time != "—" && time != "--:--"
  Surface(
    color = accent.copy(alpha = if (hasTime) 0.14f else 0.05f),
    shape = RoundedCornerShape(8.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = if (hasTime) 0.42f else 0.2f)),
    modifier = modifier,
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(
        imageVector = if (isEntry) Icons.Rounded.Login else Icons.Rounded.Logout,
        contentDescription = null,
        tint = if (hasTime) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(13.dp),
      )
      Text(
        text = "$label ${time.ifBlank { "—" }}",
        style = MonoMetricStyle.copy(
          fontSize = 11.5.sp,
          fontWeight = FontWeight.Bold,
          color = if (hasTime) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        maxLines = 1,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HighlightedEntryExitRow(
  entryTime: String,
  exitTime: String,
  lunchTime: String = "",
  modifier: Modifier = Modifier,
) {
  FlowRow(
    modifier = modifier,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    HighlightedTimePill(label = "Ing", time = entryTime, isEntry = true)
    HighlightedTimePill(label = "Sal", time = exitTime, isEntry = false)
    if (lunchTime.isNotBlank()) {
      Surface(
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        shape = RoundedCornerShape(8.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.FreeBreakfast,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(13.dp),
          )
          Text(
            text = formatLunchWindow(lunchTime),
            style = MonoMetricStyle.copy(
              fontSize = 11.5.sp,
              fontWeight = FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
            maxLines = 1,
          )
        }
      }
    }
  }
}

@Composable
private fun ModalTimeTile(
  label: String,
  timeText: String,
  isEntry: Boolean,
  subtitle: String = "",
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val accent = if (isEntry) {
    if (isDark) CompleteGreenDark else CompleteGreenLight
  } else {
    if (isDark) SafetyAmberDark else SafetyAmber
  }
  val hasTime = timeText.isNotBlank() && timeText != "—"
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(14.dp),
    color = accent.copy(alpha = if (hasTime) 0.14f else 0.06f),
    border = BorderStroke(1.25.dp, accent.copy(alpha = if (hasTime) 0.65f else 0.28f)),
    modifier = modifier.heightIn(min = 64.dp),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Icon(
          imageVector = if (isEntry) Icons.Rounded.Login else Icons.Rounded.Logout,
          contentDescription = null,
          tint = accent,
          modifier = Modifier.size(15.dp),
        )
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = accent,
          maxLines = 1,
        )
      }
      Text(
        text = timeText.ifBlank { "—" },
        style = MonoMetricStyle.copy(
          fontSize = 19.sp,
          fontWeight = FontWeight.Bold,
          color = if (hasTime) accent else MaterialTheme.colorScheme.onSurfaceVariant,
        ),
        maxLines = 1,
      )
      if (subtitle.isNotBlank()) {
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodayClockCard(
  projects: List<Project>,
  selectedProject: Project,
  selectedWorkType: AttendanceWorkType,
  selectedCustomActivityId: String = "",
  selectedModality: AttendanceModality,
  todayRecordsForProject: List<AttendanceRecord>,
  todayPendingRequestsForSelected: List<AttendanceApprovalRequest> = emptyList(),
  isMutating: Boolean,
  pendingUploadCountToday: Int = 0,
  isCorporateSolo: Boolean = false,
  isBodegueroSolo: Boolean = false,
  includeOficina: Boolean = false,
  isAttendanceExempt: Boolean = false,
  isApproverForSelected: Boolean = true,
  currentUserEmail: String = "",
  markingSettings: AttendanceMarkingSettings = AttendanceMarkingSettings(),
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  onSelectProject: (Project) -> Unit,
  onSelectFixedWorkType: (AttendanceWorkType) -> Unit,
  onSelectCustomActivity: (CustomAttendanceActivity) -> Unit = {},
  onSelectModality: (AttendanceModality) -> Unit,
  onTapEntry: () -> Unit,
  onLongPressEntry: () -> Unit,
  onTapLunch: () -> Unit,
  onTapExit: () -> Unit,
  onLongPressExit: () -> Unit,
  onOpenPastDialog: () -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val isSoloRestricted = isCorporateSolo || isBodegueroSolo
  val selectableTypes = remember(isCorporateSolo, isBodegueroSolo, includeOficina, markingSettings, currentUserEmail) {
    AttendanceWorkType.selectableTypesFor(
      isCorporateSolo = isCorporateSolo,
      isBodegueroSolo = isBodegueroSolo,
      includeProyecto = false,
      markingSettings = markingSettings,
      userEmail = currentUserEmail,
      includeOficina = includeOficina,
    )
  }
  val completeColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val exitColor = if (isDark) SafetyAmberDark else SafetyAmber
  val standbyBg = if (isDark) StandbyBgDark else StandbyBgLight
  val standbyAccent = if (isDark) StandbyAccentDark else StandbyAccentLight
  val todayHeadline = remember { formatTodayHeadlineEs() }

  val scopedRecords = remember(todayRecordsForProject, selectedWorkType, selectedCustomActivityId) {
    todayRecordsForProject.filter {
      it.resolvedWorkType == selectedWorkType &&
        (selectedWorkType != AttendanceWorkType.CUSTOM || it.customActivityId == selectedCustomActivityId)
    }
  }
  val scopedPendingEntries = remember(todayPendingRequestsForSelected, selectedWorkType, selectedCustomActivityId) {
    todayPendingRequestsForSelected.filter { req ->
      req.resolvedStatus == ApprovalStatus.PENDING &&
        (req.resolvedType == ApprovalRequestType.ENTRY || req.resolvedType == ApprovalRequestType.MANUAL_ENTRY) &&
        req.resolvedWorkType == selectedWorkType &&
        (selectedWorkType != AttendanceWorkType.CUSTOM || req.customActivityId == selectedCustomActivityId) &&
        req.entryTime.isNotBlank()
    }
  }
  val scopedPendingExits = remember(todayPendingRequestsForSelected, selectedWorkType, selectedCustomActivityId) {
    todayPendingRequestsForSelected.filter { req ->
      req.resolvedStatus == ApprovalStatus.PENDING &&
        req.resolvedWorkType == selectedWorkType &&
        (selectedWorkType != AttendanceWorkType.CUSTOM || req.customActivityId == selectedCustomActivityId) &&
        req.exitTime.isNotBlank()
    }
  }
  val markedEntries = scopedRecords.filter { it.entryTime.isNotBlank() }
  val markedLunches = scopedRecords.filter { it.lunchTime.isNotBlank() }
  val markedExits = scopedRecords.filter { it.exitTime.isNotBlank() }
  val canMarkExit = true
  val activitySubLower = codeCatalog.labelFor(selectedWorkType, selectedCustomActivityId).lowercase(Locale.ROOT)
  val entrySubtitleText = when {
    markedEntries.isNotEmpty() -> "${markedEntries.size} reg. · ${markedEntries.last().entryTime}"
    scopedPendingEntries.isNotEmpty() -> "Pend. · ${scopedPendingEntries.first().entryTime}"
    selectedWorkType == AttendanceWorkType.PROYECTO -> "Ingreso parque"
    else -> "Inicio $activitySubLower"
  }
  val exitSubtitleText = when {
    markedExits.isNotEmpty() -> "${markedExits.size} reg. · ${markedExits.last().exitTime}"
    scopedPendingExits.isNotEmpty() -> "Pend. · ${scopedPendingExits.first().exitTime}"
    selectedWorkType == AttendanceWorkType.PROYECTO -> "Salida parque"
    else -> "Fin $activitySubLower"
  }

  val haptic = LocalHapticFeedback.current
  val hasAnyPendingReq = scopedPendingEntries.isNotEmpty() || scopedPendingExits.isNotEmpty()
  val hasApprovedFull = markedEntries.isNotEmpty() && markedExits.isNotEmpty()
  val hasApprovedPartial = markedEntries.isNotEmpty() xor markedExits.isNotEmpty()
  val dayStatusLabel: String? = when {
    hasApprovedFull -> "Aprobado · Jornada completa"
    hasApprovedPartial && hasAnyPendingReq -> "Parcial + Pendiente"
    hasApprovedPartial -> if (markedEntries.isNotEmpty()) "Ingreso aprobado" else "Salida registrada"
    hasAnyPendingReq -> "Pendiente de aprobación"
    !isApproverForSelected && !isAttendanceExempt -> "Requiere aprobación"
    else -> null
  }
  val dayStatusColor by animateColorAsState(
    targetValue = when {
      hasApprovedFull -> completeColor
      hasAnyPendingReq || !isApproverForSelected -> exitColor
      hasApprovedPartial -> MaterialTheme.colorScheme.primary
      else -> MaterialTheme.colorScheme.onSurfaceVariant
    },
    animationSpec = tween(220),
    label = "today_status_color",
  )

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("today_clock_card"),
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      if ((isAttendanceExempt && !isSoloRestricted && selectedWorkType == AttendanceWorkType.PROYECTO) ||
        pendingUploadCountToday > 0 ||
        dayStatusLabel != null
      ) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (dayStatusLabel != null) {
            Surface(
              color = dayStatusColor.copy(alpha = 0.14f),
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, dayStatusColor.copy(alpha = 0.42f)),
            ) {
              AnimatedContent(
                targetState = dayStatusLabel,
                transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
                label = "today_status_pill",
              ) { label ->
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                  modifier = Modifier
                    .padding(horizontal = 10.dp, vertical = 4.dp)
                    .testTag("today_attendance_status_pill"),
                ) {
                  Icon(
                    imageVector = when {
                      hasApprovedFull -> Icons.Rounded.Check
                      hasAnyPendingReq || !isApproverForSelected -> Icons.Rounded.Schedule
                      else -> Icons.Rounded.Info
                    },
                    contentDescription = null,
                    tint = dayStatusColor,
                    modifier = Modifier.size(14.dp),
                  )
                  Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = dayStatusColor,
                  )
                }
              }
            }
          }
          if (isAttendanceExempt && !isSoloRestricted && selectedWorkType == AttendanceWorkType.PROYECTO) {
            Surface(
              color = standbyBg,
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, standbyAccent.copy(alpha = 0.35f)),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                  .padding(horizontal = 10.dp, vertical = 4.dp)
                  .testTag("attendance_exempt_notice"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Info,
                  contentDescription = null,
                  tint = standbyAccent,
                  modifier = Modifier.size(14.dp),
                )
                Text(
                  text = "Solo Gestión",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = standbyAccent,
                )
              }
            }
          }
          if (pendingUploadCountToday > 0) {
            Surface(
              color = exitColor.copy(alpha = 0.16f),
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, exitColor.copy(alpha = 0.45f)),
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                  .padding(horizontal = 9.dp, vertical = 4.dp)
                  .testTag("pending_upload_sync_badge"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Sync,
                  contentDescription = null,
                  tint = exitColor,
                  modifier = Modifier.size(14.dp),
                )
                Text(
                  text = "$pendingUploadCountToday por subir · Auto-sync",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = exitColor,
                )
              }
            }
          }
        }
      }

      Text(
        text = todayHeadline,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )

      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          // Project Pills (hidden for Bodeguero & Corporativo solo) + Fixed Code Activity Pills
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (!isSoloRestricted) {
              projects.forEach { proj ->
                val isProjSelected = selectedWorkType == AttendanceWorkType.PROYECTO && proj.id == selectedProject.id
                val labelText = if (proj.code.isNotBlank()) "${proj.code} · ${proj.name}" else proj.name
                FilterChip(
                  selected = isProjSelected,
                  onClick = { onSelectProject(proj) },
                  label = {
                    Text(
                      text = labelText,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  modifier = Modifier.testTag("attendance_proj_${proj.id}"),
                )
              }
            }

            selectableTypes.forEach { fixedType ->
              val isSelected = selectedWorkType == fixedType
              val (bg, fg) = workTypeVisualColors(fixedType, isDark)
              FilterChip(
                selected = isSelected,
                onClick = { onSelectFixedWorkType(fixedType) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = bg,
                  selectedLabelColor = fg,
                  containerColor = bg.copy(alpha = 0.32f),
                  labelColor = fg,
                ),
                border = FilterChipDefaults.filterChipBorder(
                  enabled = true,
                  selected = isSelected,
                  borderColor = fg.copy(alpha = 0.45f),
                  selectedBorderColor = fg,
                  borderWidth = 1.dp,
                  selectedBorderWidth = 1.5.dp,
                ),
                label = {
                  Text(
                    text = codeCatalog.pillLabelFor(fixedType),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                  )
                },
                modifier = Modifier.testTag("attendance_fixed_${fixedType.name.lowercase()}"),
              )
            }

            codeCatalog.customActivities.forEach { custom ->
              val isSelected = selectedWorkType == AttendanceWorkType.CUSTOM && selectedCustomActivityId == custom.id
              val (bg, fg) = workTypeVisualColors(AttendanceWorkType.CUSTOM, isDark)
              FilterChip(
                selected = isSelected,
                onClick = { onSelectCustomActivity(custom) },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = bg,
                  selectedLabelColor = fg,
                  containerColor = bg.copy(alpha = 0.32f),
                  labelColor = fg,
                ),
                border = FilterChipDefaults.filterChipBorder(
                  enabled = true,
                  selected = isSelected,
                  borderColor = fg.copy(alpha = 0.45f),
                  selectedBorderColor = fg,
                  borderWidth = 1.dp,
                  selectedBorderWidth = 1.5.dp,
                ),
                label = {
                  Text(
                    text = codeCatalog.pillLabelFor(AttendanceWorkType.CUSTOM, custom.id),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                  )
                },
                modifier = Modifier.testTag("attendance_custom_${custom.id}"),
              )
            }
          }

          // Modality Selector: Normal vs Standby (segmented pill container)
          if (!isSoloRestricted && selectedWorkType == AttendanceWorkType.PROYECTO) {
            Column(
              modifier = Modifier.fillMaxWidth(),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "Modalidad:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  val isNormalSel = selectedModality == AttendanceModality.NORMAL
                  val isStandbySel = selectedModality == AttendanceModality.STANDBY
                  Surface(
                    onClick = { onSelectModality(AttendanceModality.NORMAL) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isNormalSel) MaterialTheme.colorScheme.surface else Color.Transparent,
                    border = if (isNormalSel) BorderStroke(1.dp, MaterialTheme.colorScheme.outline) else null,
                    modifier = Modifier
                      .weight(1f)
                      .height(48.dp)
                      .testTag("today_modality_normal_chip"),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxSize(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.Bolt,
                        contentDescription = null,
                        tint = if (isNormalSel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                      )
                      Text(
                        text = "Normal",
                        style = MaterialTheme.typography.labelLarge.copy(
                          fontWeight = if (isNormalSel) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (isNormalSel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                  Surface(
                    onClick = { onSelectModality(AttendanceModality.STANDBY) },
                    shape = RoundedCornerShape(10.dp),
                    color = if (isStandbySel) standbyBg else Color.Transparent,
                    border = if (isStandbySel) BorderStroke(1.dp, standbyAccent.copy(alpha = 0.7f)) else null,
                    modifier = Modifier
                      .weight(1f)
                      .height(48.dp)
                      .testTag("today_modality_standby_chip"),
                  ) {
                    Row(
                      modifier = Modifier.fillMaxSize(),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.Hotel,
                        contentDescription = null,
                        tint = if (isStandbySel) standbyAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                      )
                      Text(
                        text = "Standby",
                        style = MaterialTheme.typography.labelLarge.copy(
                          fontWeight = if (isStandbySel) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = if (isStandbySel) standbyAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }
          }

          // Entry / Exit Prominent Clock Tiles
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            val entryTitle = if (selectedWorkType == AttendanceWorkType.PROYECTO) "Entrada" else "Inicio"
            val exitTitle = if (selectedWorkType == AttendanceWorkType.PROYECTO) "Salida" else "Fin"
            ClockMarkButton(
              label = entryTitle,
              timeText = entrySubtitleText,
              isMarked = markedEntries.isNotEmpty() || scopedPendingEntries.isNotEmpty(),
              emphasizePrimary = true,
              icon = Icons.Rounded.Login,
              accentColor = completeColor,
              enabled = !isMutating,
              onClick = onTapEntry,
              onLongClick = onLongPressEntry,
              modifier = Modifier
                .weight(1f)
                .testTag("mark_today_entry_button"),
            )
            ClockMarkButton(
              label = exitTitle,
              timeText = exitSubtitleText,
              isMarked = markedExits.isNotEmpty() || scopedPendingExits.isNotEmpty(),
              isBlocked = !canMarkExit,
              emphasizePrimary = false,
              icon = Icons.Rounded.Logout,
              accentColor = exitColor,
              enabled = !isMutating,
              onClick = onTapExit,
              onLongClick = onLongPressExit,
              modifier = Modifier
                .weight(1f)
                .testTag("mark_today_exit_button"),
            )
          }

          // 2-Column Compact Row: Almuerzo (1h) + Fecha anterior
          val lunchActive = markedLunches.isNotEmpty()
          val lunchText = if (lunchActive) {
            "Almuerzo · ${markedLunches.last().lunchTime}"
          } else {
            "Almuerzo (1h)"
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = onTapLunch,
              enabled = !isMutating,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(
                width = if (lunchActive) 1.5.dp else 1.dp,
                color = if (lunchActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
              ),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("mark_today_lunch_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.FreeBreakfast,
                contentDescription = "Almuerzo",
                modifier = Modifier.size(16.dp),
              )
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = lunchText,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            OutlinedButton(
              onClick = onOpenPastDialog,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("add_past_attendance_button"),
            ) {
              Icon(Icons.Rounded.CalendarMonth, contentDescription = "Fecha anterior", modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = "Fecha anterior",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }

          if (scopedRecords.isNotEmpty()) {
            val namesPreview = scopedRecords
              .take(4)
              .joinToString(", ") { it.userName.ifBlank { it.normalizedEmail.substringBefore("@") } }
            val extraCount = (scopedRecords.size - 4).coerceAtLeast(0)
            Text(
              text = "Hoy (${scopedRecords.size}): $namesPreview" +
                if (extraCount > 0) " +$extraCount más" else "",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CrewConfirmAndShareDialog(
  isEntry: Boolean,
  project: Project,
  initialTimeHhMm: String,
  initialIsManualTime: Boolean = false,
  isApproverUser: Boolean = true,
  initialWorkType: AttendanceWorkType = AttendanceWorkType.PROYECTO,
  initialCustomActivityId: String = "",
  initialModality: AttendanceModality = AttendanceModality.NORMAL,
  todayDateKey: String,
  policyForWorkType: (AttendanceWorkType) -> OvertimePolicy,
  isSoloRestricted: Boolean = false,
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  predefinedMembers: List<CrewMember>,
  activeCrew: List<CrewMember>,
  isMutating: Boolean,
  todayRecordsForProject: List<AttendanceRecord> = emptyList(),
  pendingRequestsForProjectToday: List<AttendanceApprovalRequest> = emptyList(),
  hasLocationPermission: Boolean = true,
  isLocatingLocation: Boolean = false,
  isLocationServiceEnabled: Boolean = true,
  locationAttemptSeq: Int = 0,
  currentCoords: DeviceCoordinates? = null,
  onRequestOrRefreshLocation: () -> Unit = {},
  onToggleMember: (CrewMember) -> Unit,
  onOpenAddFichaMemberDialog: () -> Unit,
  workerProfiles: List<WorkerProfile> = emptyList(),
  defaultSelfMember: CrewMember? = null,
  onSelectOnlyEnteredForExit: (() -> Unit)? = null,
  onSelectSoloSelfForExit: (() -> Unit)? = null,
  onDismiss: () -> Unit,
  onConfirm: (
    finalTimeHhMm: String,
    workType: AttendanceWorkType,
    customActivityId: String,
    modality: AttendanceModality,
    isManualTimeSelected: Boolean,
    comment: String,
  ) -> Unit,
) {
  LaunchedEffect(Unit) {
    if (!hasLocationPermission || currentCoords == null) {
      onRequestOrRefreshLocation()
    }
  }
  val hasValidLocation = hasLocationPermission && currentCoords != null
  var pendingAutoConfirm by remember { mutableStateOf(false) }
  var pendingSinceSeq by remember { mutableIntStateOf(locationAttemptSeq) }
  var showLastResortLocationDialog by remember { mutableStateOf(false) }
  var timeHhMm by remember(initialTimeHhMm) { mutableStateOf(initialTimeHhMm) }
  var isManualTimeSelected by remember(initialIsManualTime) { mutableStateOf(initialIsManualTime) }
  val workType = initialWorkType
  val customActivityId = initialCustomActivityId
  var modality by remember(initialModality, workType, isSoloRestricted) {
    mutableStateOf(
      if (isSoloRestricted || workType != AttendanceWorkType.PROYECTO) {
        AttendanceModality.NORMAL
      } else {
        initialModality
      }
    )
  }
  var lateComment by remember { mutableStateOf("") }
  var showTimePicker by remember { mutableStateOf(false) }

  val todayDisplay = remember { SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date()) }
  val activeEmails = remember(activeCrew) { activeCrew.map { it.normalizedEmail }.toSet() }
  fun memberHasRecordEntry(member: CrewMember): Boolean {
    val em = member.normalizedEmail
    val code = member.userCode.trim()
    return todayRecordsForProject.any { rec ->
      rec.entryTime.isNotBlank() &&
        (rec.belongsToUser("", em, code, workerProfiles) || rec.userId == em)
    }
  }
  fun memberHasPendingEntry(member: CrewMember): Boolean {
    val em = member.normalizedEmail
    val code = normalizeUserCode(
      member.userCode.trim().ifBlank {
        resolveWorkerProfileForIdentity(workerProfiles, em)?.userCode.orEmpty()
      }
    )
    return pendingRequestsForProjectToday.any { req ->
      val reqTargetEmail = req.targetUserEmail.trim().lowercase(Locale.ROOT)
      val reqEffectiveTarget = reqTargetEmail.ifBlank { req.requesterEmail.trim().lowercase(Locale.ROOT) }
      val reqTargetCode = normalizeUserCode(req.userCode)
      val reqMatchesIdentity =
        (em.isNotBlank() && reqEffectiveTarget == em) ||
          (code.isNotBlank() && reqTargetCode.isNotBlank() && reqTargetCode == code) ||
          (em.isNotBlank() &&
            resolveWorkerProfileForIdentity(workerProfiles, reqEffectiveTarget, reqTargetCode)?.let { wp ->
              wp.normalizedEmail == em || (code.isNotBlank() && wp.normalizedUserCode == code)
            } == true)
      val isOfficialBodUnderProyecto = workType == AttendanceWorkType.PROYECTO &&
        !isStandaloneAttendanceProjectId(project.id) &&
        isOfficialBodegueroMember(project, em, workerProfiles)
      val workTypeMatches = req.resolvedWorkType == workType ||
        (isOfficialBodUnderProyecto && req.resolvedWorkType == AttendanceWorkType.BODEGA)
      req.resolvedStatus == ApprovalStatus.PENDING &&
        (req.resolvedType == ApprovalRequestType.ENTRY || req.resolvedType == ApprovalRequestType.MANUAL_ENTRY) &&
        workTypeMatches &&
        (workType != AttendanceWorkType.CUSTOM || req.customActivityId == customActivityId) &&
        req.entryTime.isNotBlank() &&
        reqMatchesIdentity
    }
  }
  val membersWithoutEntry = remember(isEntry, workType, customActivityId, activeCrew, todayRecordsForProject, pendingRequestsForProjectToday, workerProfiles) {
    if (isEntry || workType == AttendanceWorkType.CASA) {
      emptyList()
    } else {
      activeCrew.filter { member ->
        !memberHasRecordEntry(member) && !memberHasPendingEntry(member)
      }
    }
  }
  val usingPendingEntryNotice = remember(isEntry, workType, customActivityId, activeCrew, todayRecordsForProject, pendingRequestsForProjectToday, membersWithoutEntry, workerProfiles) {
    !isEntry &&
      workType != AttendanceWorkType.CASA &&
      membersWithoutEntry.isEmpty() &&
      activeCrew.any { member ->
        !memberHasRecordEntry(member) && memberHasPendingEntry(member)
      }
  }
  val activePolicy = remember(workType, policyForWorkType) { policyForWorkType(workType) }
  val scheduledStartMins = remember(activePolicy, todayDateKey) {
    scheduledStartMinutesForDate(activePolicy, todayDateKey)
  }
  val scheduledStartLabel = remember(scheduledStartMins) {
    String.format(Locale.US, "%02d:%02d", scheduledStartMins / 60, scheduledStartMins % 60)
  }
  val isLateOver10Min = remember(isEntry, workType, timeHhMm, activePolicy, todayDateKey) {
    isEntry && workType != AttendanceWorkType.CASA &&
      isAttendanceLateOver10Min(timeHhMm, activePolicy, todayDateKey)
  }

  LaunchedEffect(locationAttemptSeq, hasLocationPermission, currentCoords, pendingAutoConfirm) {
    if (!pendingAutoConfirm) return@LaunchedEffect
    if (hasLocationPermission && currentCoords != null) {
      pendingAutoConfirm = false
      showLastResortLocationDialog = false
      onConfirm(
        timeHhMm,
        workType,
        if (workType == AttendanceWorkType.CUSTOM) customActivityId else "",
        if (workType == AttendanceWorkType.PROYECTO) modality else AttendanceModality.NORMAL,
        isManualTimeSelected,
        if (isLateOver10Min) lateComment.trim() else "",
      )
    } else if (locationAttemptSeq > pendingSinceSeq && !isLocatingLocation) {
      pendingAutoConfirm = false
      showLastResortLocationDialog = true
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = when {
            workType == AttendanceWorkType.CASA -> "Registrar día en casa"
            isEntry -> "Confirmar ingreso"
            else -> "Confirmar salida"
          },
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          text = if (workType == AttendanceWorkType.PROYECTO) {
            val codePrefix = project.code.trim().takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
            "$codePrefix${project.name} · ${modality.label}"
          } else {
            codeCatalog.pillLabelFor(workType, customActivityId)
          },
          style = MaterialTheme.typography.labelMedium,
          color = if (workType == AttendanceWorkType.PROYECTO && modality == AttendanceModality.STANDBY) {
            MaterialTheme.colorScheme.tertiary
          } else {
            MaterialTheme.colorScheme.primary
          },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        val effectiveSoloForModality = isSoloRestricted || !workType.allowsCrewSelection
        if (workType == AttendanceWorkType.PROYECTO && !effectiveSoloForModality) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilterChip(
              selected = modality == AttendanceModality.NORMAL,
              onClick = { modality = AttendanceModality.NORMAL },
              leadingIcon = if (modality == AttendanceModality.NORMAL) {
                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
              } else null,
              label = { Text("Normal") },
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("crew_dialog_modality_normal"),
            )
            FilterChip(
              selected = modality == AttendanceModality.STANDBY,
              onClick = { modality = AttendanceModality.STANDBY },
              leadingIcon = if (modality == AttendanceModality.STANDBY) {
                { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
              } else null,
              label = { Text("Standby") },
              modifier = Modifier
                .weight(1f)
                .heightIn(min = 48.dp)
                .testTag("crew_dialog_modality_standby"),
            )
          }
          if (modality == AttendanceModality.STANDBY && activeCrew.isNotEmpty()) {
            Surface(
              color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("crew_dialog_standby_group_notice"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Info,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.tertiary,
                  modifier = Modifier.size(15.dp),
                )
                Text(
                  text = if (activeCrew.size == 1) {
                    "Standby se aplicará a 1 integrante seleccionado"
                  } else {
                    "Standby se aplicará a los ${activeCrew.size} integrantes seleccionados"
                  },
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                )
              }
            }
          }
        }
        if (membersWithoutEntry.isNotEmpty()) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.68f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("missing_entry_for_exit_warning"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "Sin ingreso local (${membersWithoutEntry.joinToString(", ") { it.bestLabel() }}): se registrará la salida de todas formas",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
          }
        } else if (usingPendingEntryNotice) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("pending_entry_exit_attach_notice"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Schedule,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = "Se adjuntará al ingreso pendiente",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
          }
        }

        // Crew chips or solo person badge
        val effectiveSoloConfirm = isSoloRestricted || !workType.allowsCrewSelection
        if (effectiveSoloConfirm) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = activeCrew.firstOrNull()?.bestLabel().orEmpty(),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        } else {
          Text(
            text = "Equipo (${activeCrew.size})",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          )
          if (predefinedMembers.isEmpty()) {
            Text(
              text = "Sin integrantes · usa Añadir",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            predefinedMembers.forEach { member ->
              val selected = member.normalizedEmail in activeEmails
              val isBodMember = workType == AttendanceWorkType.PROYECTO &&
                !isStandaloneAttendanceProjectId(project.id) &&
                isOfficialBodegueroMember(project, member.normalizedEmail, workerProfiles)
              val chipLabel = if (isBodMember) "${member.bestLabel()} · Bodega" else member.bestLabel()
              FilterChip(
                selected = selected,
                onClick = { onToggleMember(member) },
                leadingIcon = if (selected) {
                  {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                  }
                } else null,
                label = {
                  Text(
                    text = chipLabel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
                modifier = Modifier.testTag("crew_member_${member.normalizedEmail}"),
              )
            }

            AssistChip(
              onClick = onOpenAddFichaMemberDialog,
              leadingIcon = {
                Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
              },
              label = { Text("Añadir") },
              modifier = Modifier.testTag("add_custom_crew_member_button"),
            )
          }

          if (!isEntry && workType != AttendanceWorkType.CASA &&
            (onSelectSoloSelfForExit != null || onSelectOnlyEnteredForExit != null)
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              if (onSelectSoloSelfForExit != null && defaultSelfMember != null &&
                (memberHasRecordEntry(defaultSelfMember) || memberHasPendingEntry(defaultSelfMember))
              ) {
                AssistChip(
                  onClick = onSelectSoloSelfForExit,
                  leadingIcon = {
                    Icon(Icons.Rounded.Logout, contentDescription = null, modifier = Modifier.size(15.dp))
                  },
                  label = { Text("Solo mi salida", maxLines = 1) },
                  modifier = Modifier.testTag("solo_self_exit_chip"),
                )
              }
              if (onSelectOnlyEnteredForExit != null && membersWithoutEntry.isNotEmpty()) {
                AssistChip(
                  onClick = onSelectOnlyEnteredForExit,
                  leadingIcon = {
                    Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                  },
                  label = { Text("Solo con ingreso", maxLines = 1) },
                  modifier = Modifier.testTag("solo_entered_exit_chip"),
                )
              }
            }
          }
        }

        // Tactile green/amber time tile
        if (workType != AttendanceWorkType.CASA) {
          ModalTimeTile(
            label = if (isEntry) "Hora de ingreso" else "Hora de salida",
            timeText = timeHhMm,
            isEntry = isEntry,
            subtitle = if (isManualTimeSelected) "Manual · $todayDisplay" else "Actual · $todayDisplay · tocar para editar",
            onClick = { showTimePicker = true },
            modifier = Modifier
              .fillMaxWidth()
              .testTag("crew_dialog_time_button"),
          )
        }

        // Crisp 1-line manual time authorization chip
        if (isManualTimeSelected) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("manual_time_approval_notice"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = if (isApproverUser) Icons.Rounded.Check else Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp),
              )
              Text(
                text = if (!isApproverUser) "Hora manual · requiere autorización" else "Hora manual · aprobación directa",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
          }
        }

        // If >10 minutes after scheduled start time on entry, allow leaving a comment
        if (isLateOver10Min) {
          OutlinedTextField(
            value = lateComment,
            onValueChange = { if (it.length <= 150) lateComment = it },
            label = { Text("Motivo atraso (>$scheduledStartLabel)") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("late_entry_comment_input"),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (hasValidLocation) {
            onConfirm(
              timeHhMm,
              workType,
              if (workType == AttendanceWorkType.CUSTOM) customActivityId else "",
              if (workType == AttendanceWorkType.PROYECTO) modality else AttendanceModality.NORMAL,
              isManualTimeSelected,
              if (isLateOver10Min) lateComment.trim() else "",
            )
          } else {
            pendingSinceSeq = locationAttemptSeq
            pendingAutoConfirm = true
            onRequestOrRefreshLocation()
          }
        },
        enabled = !isMutating && !pendingAutoConfirm && activeCrew.isNotEmpty(),
        modifier = Modifier.testTag("confirm_crew_and_share_button"),
      ) {
        Text(if (pendingAutoConfirm) "Confirmando…" else "Confirmar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )

  if (showLastResortLocationDialog) {
    LocationRequiredLastResortDialog(
      hasLocationPermission = hasLocationPermission,
      isLocationServiceEnabled = isLocationServiceEnabled,
      onRetry = {
        showLastResortLocationDialog = false
        pendingSinceSeq = locationAttemptSeq
        pendingAutoConfirm = true
        onRequestOrRefreshLocation()
      },
      onProceedWithoutLocation = {
        showLastResortLocationDialog = false
        pendingAutoConfirm = false
        onConfirm(
          timeHhMm,
          workType,
          if (workType == AttendanceWorkType.CUSTOM) customActivityId else "",
          if (workType == AttendanceWorkType.PROYECTO) modality else AttendanceModality.NORMAL,
          isManualTimeSelected,
          if (isLateOver10Min) lateComment.trim() else "",
        )
      },
      onDismiss = { showLastResortLocationDialog = false },
    )
  }

  if (showTimePicker) {
    ManualTimePickerDialog(
      title = if (isEntry) "Hora de ingreso" else "Hora de salida",
      initialTimeHhMm = timeHhMm,
      onDismiss = { showTimePicker = false },
      onConfirmHhMm = { newTime ->
        timeHhMm = newTime
        isManualTimeSelected = true
        showTimePicker = false
      },
    )
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ClockMarkButton(
  label: String,
  timeText: String,
  isMarked: Boolean,
  isBlocked: Boolean = false,
  emphasizePrimary: Boolean = false,
  icon: ImageVector,
  accentColor: Color,
  enabled: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val haptic = LocalHapticFeedback.current
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val scale by animateFloatAsState(
    targetValue = if (isPressed && enabled) 0.96f else 1f,
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioMediumBouncy),
    label = "clock_btn_scale",
  )
  val contentAlpha = if (isBlocked && !isMarked && !emphasizePrimary) 0.58f else 1f
  val showTintedSurface = isMarked || emphasizePrimary
  val targetBgColor = when {
    isMarked -> accentColor.copy(alpha = 0.22f)
    emphasizePrimary -> accentColor.copy(alpha = 0.16f)
    isBlocked -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.72f)
  }
  val targetBorderColor = when {
    showTintedSurface -> accentColor.copy(alpha = if (isMarked) 1f else 0.78f)
    isBlocked -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
    else -> MaterialTheme.colorScheme.outlineVariant
  }
  val animatedBg by animateColorAsState(targetValue = targetBgColor, animationSpec = tween(200), label = "clock_bg")
  val animatedBorder by animateColorAsState(targetValue = targetBorderColor, animationSpec = tween(200), label = "clock_border")

  Surface(
    modifier = modifier
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      }
      .heightIn(min = 112.dp)
      .combinedClickable(
        interactionSource = interactionSource,
        indication = androidx.compose.foundation.LocalIndication.current,
        enabled = enabled,
        onClick = {
          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onClick()
        },
        onLongClick = {
          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          onLongClick()
        },
      ),
    shape = RoundedCornerShape(18.dp),
    color = animatedBg,
    border = BorderStroke(
      width = if (showTintedSurface) 1.5.dp else 1.dp,
      color = animatedBorder,
    ),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 10.dp, vertical = 14.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterVertically),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (showTintedSurface) accentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
        modifier = Modifier.size(28.dp),
      )
      Text(
        text = label,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
      )
      Text(
        text = timeText,
        style = if (isMarked) {
          MonoMetricStyle.copy(fontSize = 12.sp, color = accentColor)
        } else {
          MaterialTheme.typography.labelSmall.copy(
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
          )
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
      )
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PersonAttendanceDetailsCard(
  person: PersonMonthlyAttendance,
  isCurrentUser: Boolean,
  projectsById: Map<String, Project>,
  defaultPolicy: OvertimePolicy,
  policyByProject: Map<String, OvertimePolicy> = emptyMap(),
  overtimeByRecordKey: Map<String, AttendanceOvertimeBreakdown>,
  initiallyExpanded: Boolean = isCurrentUser,
  showLocationSummary: Boolean = false,
  workerProfiles: List<WorkerProfile> = emptyList(),
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  onOpenProfileStats: () -> Unit = {},
  onLinkEmail: (() -> Unit)? = null,
  onToggleRecordHoliday: ((AttendanceRecord) -> Unit)? = null,
) {
  var expanded by remember(person.email, initiallyExpanded) { mutableStateOf(initiallyExpanded) }
  val isDark = LocalIsDarkTheme.current
  val accentColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val extra50Color = if (isDark) SafetyAmberDark else SafetyAmber
  val extra100Color = MaterialTheme.colorScheme.tertiary
  val standbyAccent = if (isDark) StandbyAccentDark else StandbyAccentLight
  val standbyBg = if (isDark) StandbyBgDark else StandbyBgLight
  val casaColor = if (isDark) CasaAccentDark else CasaAccentLight
  val auditFmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US) }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("person_detail_card_${person.email}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      width = if (isCurrentUser) 1.5.dp else 1.dp,
      color = if (isCurrentUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
    ),
    onClick = { expanded = !expanded },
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
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = person.displayName,
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (isCurrentUser) {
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
            }
          }
          if (person.email.contains("@")) {
            Text(
              text = person.email,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          } else if (onLinkEmail != null) {
            AssistChip(
              onClick = onLinkEmail,
              leadingIcon = {
                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
              },
              label = { Text("Vincular correo Google") },
              modifier = Modifier.testTag("link_email_chip_${person.email}"),
            )
          }
          Text(
            text = "${person.projectDaysCount}d proy · ${person.bodegaDaysCount}d bod · ${person.casaDaysCount}d casa",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        Icon(
          imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
          contentDescription = if (expanded) "Contraer fechas" else "Ver fechas",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        if (person.projectNames.isNotEmpty()) {
          FlowRow(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            person.projectNames.forEach { projName ->
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(
                  text = projName,
                  style = MaterialTheme.typography.labelSmall,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }
          }
        } else {
          Spacer(modifier = Modifier.weight(1f))
        }
        AssistChip(
          onClick = onOpenProfileStats,
          leadingIcon = {
            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
          },
          label = { Text("Ver ficha y calendario") },
          modifier = Modifier.testTag("open_profile_stats_${person.email}"),
        )
      }

      if (expanded) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          person.records.forEach { rec ->
            val proj = projectsById[rec.projectId]
            val workType = rec.resolvedWorkType
            val modality = rec.resolvedModality
            val isStandby = modality == AttendanceModality.STANDBY && workType != AttendanceWorkType.CASA
            val (wtBg, wtFg) = workTypeVisualColors(workType, isDark)
            val markerLabel = resolveMarkerLabel(rec, proj, workerProfiles)
            val rateBadgeText = when {
              workType == AttendanceWorkType.CASA -> "001 · Casa"
              isStandby -> "Standby"
              else -> "Normal"
            }
            val rateBadgeColor = when {
              workType == AttendanceWorkType.CASA -> casaColor
              isStandby -> standbyAccent
              else -> accentColor
            }
            val auditTime = rec.resolvedMarkedAtMillis
              .takeIf { it > 0L }
              ?.let { auditFmt.format(Date(it)) }
            val locationSummary = formatRecordLocationSummary(rec)
            val codeText = rec.resolvedCode(projectsById, codeCatalog)
            val titlePrefix = if (codeText.isNotBlank()) "[$codeText] " else ""
            val placeTitle = rec.resolvedPlaceName(projectsById, codeCatalog)

            Surface(
              color = if (isStandby) {
                standbyBg.copy(alpha = 0.45f)
              } else if (workType != AttendanceWorkType.PROYECTO && workType != AttendanceWorkType.CASA) {
                wtBg.copy(alpha = 0.45f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
              },
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = "${rec.displayDate} · $titlePrefix$placeTitle",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  if (workType == AttendanceWorkType.CASA) {
                    Text(
                      text = "001 · En casa",
                      style = MonoMetricStyle.copy(
                        fontSize = 11.5.sp,
                        color = casaColor,
                      ),
                      modifier = Modifier.weight(1f),
                    )
                  } else {
                    HighlightedEntryExitRow(
                      entryTime = rec.entryTime,
                      exitTime = rec.exitTime,
                      lunchTime = rec.lunchTime,
                      modifier = Modifier.weight(1f),
                    )
                  }
                  Spacer(modifier = Modifier.width(6.dp))
                  Surface(
                    color = rateBadgeColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(6.dp),
                  ) {
                    Text(
                      text = rateBadgeText,
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                      color = rateBadgeColor,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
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
                  Text(
                    text = "GPS: $locationSummary",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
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

fun resolveMarkerLabel(
  record: AttendanceRecord,
  project: Project?,
  workerProfiles: List<WorkerProfile> = emptyList(),
): String? {
  val marker = record.markedByEmail.trim().lowercase(Locale.ROOT)
  if (marker == "sistema") return record.markedByName.ifBlank { "Automático (sin ingreso)" }
  val rawName = record.markedByName.trim()
  if (marker.isBlank() && rawName.isBlank()) return null
  return resolveProfileDisplayName(
    email = marker,
    fallbackName = rawName,
    workerProfiles = workerProfiles,
    projects = listOfNotNull(project),
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddPastAttendanceDialog(
  project: Project,
  inheritedWorkType: AttendanceWorkType,
  inheritedCustomActivityId: String,
  inheritedModality: AttendanceModality,
  predefinedMembers: List<CrewMember>,
  allRecords: List<AttendanceRecord>,
  workerProfiles: List<WorkerProfile> = emptyList(),
  defaultSelf: CrewMember,
  isSoloRestricted: Boolean = false,
  initialDateKey: String? = null,
  initialSelectedMembers: List<CrewMember>? = null,
  initialExistingRecord: AttendanceRecord? = null,
  isModifyMode: Boolean = false,
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  availableProjects: List<Project> = listOf(project),
  markingSettings: AttendanceMarkingSettings = AttendanceMarkingSettings(),
  currentUserEmail: String = "",
  isCorporateSolo: Boolean = false,
  isBodegueroSolo: Boolean = false,
  isNonCorporateAdmin: Boolean = false,
  isPlatinumAdmin: Boolean = false,
  approvalNoticeForProject: (Project, Boolean) -> String? = { _, _ -> null },
  hasLocationPermission: Boolean = true,
  isLocatingLocation: Boolean = false,
  isLocationServiceEnabled: Boolean = true,
  locationAttemptSeq: Int = 0,
  currentCoords: DeviceCoordinates? = null,
  onRequestOrRefreshLocation: () -> Unit = {},
  isMutating: Boolean,
  onAddFichaMember: (Project, WorkerProfile) -> CrewMember?,
  onDeleteRecord: ((AttendanceRecord) -> Unit)? = null,
  onDismiss: () -> Unit,
  onSave: (
    project: Project,
    utcMillis: Long,
    members: List<CrewMember>,
    entryTime: String,
    exitTime: String,
    lunchTime: String,
    holiday: Boolean,
    note: String,
    workType: AttendanceWorkType,
    customActivityId: String,
    modality: AttendanceModality,
    latitude: Double?,
    longitude: Double?,
  ) -> Unit,
) {
  LaunchedEffect(Unit) {
    if (!hasLocationPermission || currentCoords == null) {
      onRequestOrRefreshLocation()
    }
  }
  val utc = remember { TimeZone.getTimeZone("UTC") }
  val activeRealProjects = remember(availableProjects, project, isPlatinumAdmin, currentUserEmail) {
    val base = availableProjects.filter {
      !it.deleted &&
        !isStandaloneAttendanceProjectId(it.id) &&
        (isPlatinumAdmin || !it.isAttendanceExempt(currentUserEmail))
    }
    if (!isStandaloneAttendanceProjectId(project.id) && base.none { it.id == project.id }) {
      listOf(project) + base
    } else {
      base
    }
  }
  val hasRealProjects = activeRealProjects.isNotEmpty()
  val allowedWorkTypes = remember(
    isPlatinumAdmin,
    isCorporateSolo,
    isBodegueroSolo,
    hasRealProjects,
    markingSettings,
    currentUserEmail,
    isNonCorporateAdmin,
    inheritedWorkType,
  ) {
    val base = if (isPlatinumAdmin) {
      listOf(
        AttendanceWorkType.PROYECTO,
        AttendanceWorkType.BODEGA,
        AttendanceWorkType.OFICINA,
        AttendanceWorkType.VIAJE,
        AttendanceWorkType.CURSO,
        AttendanceWorkType.CONGRESO,
        AttendanceWorkType.CASA,
      ).filter { it != AttendanceWorkType.PROYECTO || hasRealProjects }
    } else {
      AttendanceWorkType.selectableTypesFor(
        isCorporateSolo = isCorporateSolo,
        isBodegueroSolo = isBodegueroSolo,
        includeProyecto = hasRealProjects && !isCorporateSolo && !isBodegueroSolo,
        markingSettings = markingSettings,
        userEmail = currentUserEmail,
        includeOficina = isNonCorporateAdmin,
      )
    }
    val merged = linkedSetOf<AttendanceWorkType>()
    merged.addAll(base)
    if (inheritedWorkType != AttendanceWorkType.CUSTOM &&
      (inheritedWorkType != AttendanceWorkType.PROYECTO || hasRealProjects)
    ) {
      merged.add(inheritedWorkType)
    }
    merged.toList().ifEmpty { listOf(AttendanceWorkType.OFICINA) }
  }
  val customActivities = codeCatalog.customActivities

  var selectedRealProject by remember(project.id, activeRealProjects) {
    mutableStateOf(
      if (!isStandaloneAttendanceProjectId(project.id)) {
        activeRealProjects.firstOrNull { it.id == project.id } ?: project
      } else {
        activeRealProjects.firstOrNull()
      }
    )
  }
  var workType by remember(inheritedWorkType, allowedWorkTypes) {
    mutableStateOf(
      if (inheritedWorkType == AttendanceWorkType.CUSTOM &&
        customActivities.any { it.id == inheritedCustomActivityId }
      ) {
        AttendanceWorkType.CUSTOM
      } else if (inheritedWorkType in allowedWorkTypes) {
        inheritedWorkType
      } else {
        allowedWorkTypes.first()
      }
    )
  }
  var customActivityId by remember(inheritedCustomActivityId, workType) {
    mutableStateOf(if (workType == AttendanceWorkType.CUSTOM) inheritedCustomActivityId else "")
  }
  var modality by remember(inheritedModality, workType, isSoloRestricted, isPlatinumAdmin) {
    mutableStateOf(
      if ((isSoloRestricted && !isPlatinumAdmin) || workType != AttendanceWorkType.PROYECTO) {
        AttendanceModality.NORMAL
      } else {
        inheritedModality
      }
    )
  }
  val effectiveProject = remember(workType, selectedRealProject, project) {
    if (workType == AttendanceWorkType.PROYECTO) {
      selectedRealProject ?: project
    } else if (selectedRealProject != null && !isStandaloneAttendanceProjectId(project.id)) {
      selectedRealProject!!
    } else {
      project
    }
  }

  val effectivePastSolo = (isSoloRestricted && !isPlatinumAdmin) ||
    (!isPlatinumAdmin && !workType.allowsCrewSelection) ||
    (isModifyMode && initialSelectedMembers?.size == 1)
  val lockedSoloMember = remember(initialSelectedMembers, defaultSelf) {
    initialSelectedMembers?.firstOrNull() ?: defaultSelf
  }
  val resolvedInitialUtcMillis = remember(initialDateKey) {
    val clean = initialDateKey?.trim().orEmpty()
    val parts = clean.split("-")
    if (parts.size == 3) {
      val y = parts[0].toIntOrNull()
      val m = parts[1].toIntOrNull()
      val d = parts[2].toIntOrNull()
      if (y != null && m != null && d != null && m in 1..12 && d in 1..31) {
        Calendar.getInstance(utc).apply {
          clear()
          set(Calendar.YEAR, y)
          set(Calendar.MONTH, m - 1)
          set(Calendar.DAY_OF_MONTH, d)
        }.timeInMillis
      } else {
        todayUtcMillis()
      }
    } else {
      todayUtcMillis()
    }
  }
  var selectedUtcMillis by remember(resolvedInitialUtcMillis) { mutableLongStateOf(resolvedInitialUtcMillis) }
  var appliedInitialMembers by remember(initialDateKey, initialSelectedMembers) { mutableStateOf(false) }
  var entryTime by remember { mutableStateOf(initialExistingRecord?.entryTime?.takeIf { it.isNotBlank() } ?: "08:00") }
  var exitTime by remember { mutableStateOf(initialExistingRecord?.exitTime ?: "18:00") }
  var preservedLunchTime by remember { mutableStateOf(initialExistingRecord?.lunchTime.orEmpty()) }
  var localExtraMembers by remember { mutableStateOf<List<CrewMember>>(emptyList()) }
  var selectedMembers by remember {
    mutableStateOf(
      when {
        effectivePastSolo -> listOf(lockedSoloMember)
        !initialSelectedMembers.isNullOrEmpty() -> initialSelectedMembers
        else -> predefinedMembers.ifEmpty { listOf(defaultSelf) }
      }
    )
  }
  var showAddMemberDialog by remember { mutableStateOf(false) }
  var showWorkTypeMenu by remember { mutableStateOf(false) }
  var showProjectMenu by remember { mutableStateOf(false) }
  var showDeleteConfirmDialog by remember { mutableStateOf(false) }

  val selectedDateKey = remember(selectedUtcMillis) {
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utc }.format(Date(selectedUtcMillis))
  }

  val registeredDateKeys = remember(allRecords, effectiveProject.id) {
    allRecords
      .filter { it.projectId == effectiveProject.id && (it.entryTime.isNotBlank() || it.exitTime.isNotBlank()) }
      .map { it.dateKey }
      .toSet()
  }

  val existingForDate = remember(allRecords, project.id, effectiveProject.id, selectedDateKey, initialExistingRecord) {
    val matches = allRecords.filter {
      (it.projectId == effectiveProject.id || it.projectId == project.id) &&
        it.dateKey == selectedDateKey &&
        !it.id.startsWith("auto_")
    }
    if (initialExistingRecord != null &&
      initialExistingRecord.dateKey == selectedDateKey &&
      !initialExistingRecord.id.startsWith("auto_")
    ) {
      if (matches.any { it.id == initialExistingRecord.id }) matches else listOf(initialExistingRecord) + matches
    } else {
      matches
    }
  }

  // Load saved entry/exit/members when selecting a registered date while preserving initial preselection if provided
  LaunchedEffect(project.id, selectedDateKey, effectivePastSolo, initialExistingRecord?.id) {
    val preserveInitial = !appliedInitialMembers &&
      !effectivePastSolo &&
      !initialSelectedMembers.isNullOrEmpty() &&
      (initialDateKey.isNullOrBlank() || selectedDateKey == initialDateKey)
    if (preserveInitial) {
      appliedInitialMembers = true
    }
    if (existingForDate.isNotEmpty()) {
      val preferred = existingForDate.firstOrNull { initialExistingRecord != null && it.id == initialExistingRecord.id }
        ?: existingForDate.firstOrNull()
      entryTime = preferred?.entryTime?.takeIf { it.isNotBlank() }
        ?: existingForDate.firstOrNull { it.entryTime.isNotBlank() }?.entryTime
        ?: "08:00"
      exitTime = preferred?.exitTime?.takeIf { it.isNotBlank() }
        ?: existingForDate.firstOrNull { it.exitTime.isNotBlank() }?.exitTime.orEmpty()
      preservedLunchTime = preferred?.lunchTime?.takeIf { it.isNotBlank() }
        ?: existingForDate.firstOrNull { it.lunchTime.isNotBlank() }?.lunchTime.orEmpty()
      selectedMembers = when {
        effectivePastSolo -> listOf(lockedSoloMember)
        preserveInitial -> initialSelectedMembers.orEmpty()
        else -> existingForDate
          .distinctBy { it.normalizedEmail.ifBlank { it.userId } }
          .map { rec ->
            CrewMember(
              email = rec.normalizedEmail.ifBlank { rec.userId },
              displayName = rec.userName.ifBlank { rec.normalizedEmail.substringBefore("@") },
            )
          }
      }
    } else {
      entryTime = "08:00"
      exitTime = "18:00"
      preservedLunchTime = ""
      selectedMembers = when {
        effectivePastSolo -> listOf(lockedSoloMember)
        preserveInitial -> initialSelectedMembers.orEmpty()
        else -> predefinedMembers.ifEmpty { listOf(defaultSelf) }
      }
    }
  }

  val preferredExisting = existingForDate.firstOrNull { initialExistingRecord != null && it.id == initialExistingRecord.id }
    ?: existingForDate.firstOrNull()
  val existingEntrySnapshot = preferredExisting?.entryTime?.takeIf { it.isNotBlank() }
    ?: existingForDate.firstOrNull { it.entryTime.isNotBlank() }?.entryTime.orEmpty()
  val existingExitSnapshot = preferredExisting?.exitTime?.takeIf { it.isNotBlank() }
    ?: existingForDate.firstOrNull { it.exitTime.isNotBlank() }?.exitTime.orEmpty()
  val existingProjectIdSnapshot = preferredExisting?.projectId.orEmpty()
  val existingWorkTypeSnapshot = preferredExisting?.resolvedWorkType ?: AttendanceWorkType.PROYECTO
  val existingCustomIdSnapshot = preferredExisting?.customActivityId.orEmpty()
  val existingModalitySnapshot = preferredExisting?.resolvedModality ?: AttendanceModality.NORMAL
  val existingMemberEmails = existingForDate.map { it.normalizedEmail.ifBlank { it.userId } }.toSet()
  val selectedMemberEmails = selectedMembers.map { it.normalizedEmail }.toSet()
  val isAlreadyRegistered = existingForDate.isNotEmpty()
  val isExactDuplicate = isAlreadyRegistered &&
    (existingProjectIdSnapshot.isBlank() || effectiveProject.id == existingProjectIdSnapshot) &&
    workType == existingWorkTypeSnapshot &&
    (workType != AttendanceWorkType.CUSTOM || customActivityId == existingCustomIdSnapshot) &&
    modality == existingModalitySnapshot &&
    (workType == AttendanceWorkType.CASA ||
      (entryTime.trim() == existingEntrySnapshot && exitTime.trim() == existingExitSnapshot)) &&
    selectedMemberEmails == existingMemberEmails
  val canPlatinumDelete = isPlatinumAdmin &&
    onDeleteRecord != null &&
    preferredExisting != null &&
    preferredExisting.id.isNotBlank() &&
    !preferredExisting.id.startsWith("auto_")

  val chipMembers = remember(predefinedMembers, localExtraMembers, selectedMembers, defaultSelf) {
    val byEmail = linkedMapOf<String, CrewMember>()
    fun put(m: CrewMember) {
      val em = m.normalizedEmail
      if (em.isBlank()) return
      if (!byEmail.containsKey(em)) byEmail[em] = m
    }
    predefinedMembers.forEach(::put)
    localExtraMembers.forEach(::put)
    selectedMembers.forEach(::put)
    if (byEmail.isEmpty() && defaultSelf.normalizedEmail.isNotBlank()) put(defaultSelf)
    byEmail.values.toList()
  }

  val displayDate = remember(selectedUtcMillis) { formatUtcMillisToDdMmYyyy(selectedUtcMillis) }
  val inheritedPlaceLabel = remember(effectiveProject, workType, customActivityId, modality, codeCatalog) {
    val base = if (workType == AttendanceWorkType.PROYECTO) {
      val codePrefix = effectiveProject.code.trim().takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
      "$codePrefix${effectiveProject.name}"
    } else {
      codeCatalog.pillLabelFor(workType, customActivityId)
    }
    val modSuffix = if (workType == AttendanceWorkType.PROYECTO && modality == AttendanceModality.STANDBY) {
      " · Standby"
    } else if (workType == AttendanceWorkType.PROYECTO) {
      " · Normal"
    } else {
      ""
    }
    "$base$modSuffix"
  }

  var showDatePicker by remember { mutableStateOf(false) }
  var showEntryPicker by remember { mutableStateOf(false) }
  var showExitPicker by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = if (isModifyMode || isAlreadyRegistered) "Modificar fecha" else "Registrar fecha anterior",
          style = MaterialTheme.typography.titleLarge,
        )
        Text(
          text = inheritedPlaceLabel,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        val pastNotice = if (isPlatinumAdmin) null else approvalNoticeForProject(effectiveProject, isAlreadyRegistered)
        if (!pastNotice.isNullOrBlank()) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp),
              )
              Text(
                text = "Requiere autorización Gold/Platinum",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
          }
        }

        if (isAlreadyRegistered) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "Registrada anteriormente",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
              if (existingWorkTypeSnapshot != AttendanceWorkType.CASA) {
                HighlightedEntryExitRow(
                  entryTime = existingEntrySnapshot,
                  exitTime = existingExitSnapshot,
                )
              }
            }
          }
        }

        // Categoría / Actividad selector
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          Text(
            text = "Categoría / Actividad",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Box(modifier = Modifier.fillMaxWidth()) {
            OutlinedButton(
              onClick = { showWorkTypeMenu = true },
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("past_worktype_selector"),
            ) {
              Text(
                text = codeCatalog.pillLabelFor(workType, customActivityId),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
              Icon(
                imageVector = if (showWorkTypeMenu) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = "Elegir categoría",
                modifier = Modifier.size(18.dp),
              )
            }
            DropdownMenu(
              expanded = showWorkTypeMenu,
              onDismissRequest = { showWorkTypeMenu = false },
            ) {
              allowedWorkTypes.forEach { wt ->
                DropdownMenuItem(
                  text = { Text(codeCatalog.pillLabelFor(wt)) },
                  onClick = {
                    workType = wt
                    customActivityId = ""
                    if (wt != AttendanceWorkType.PROYECTO) {
                      modality = AttendanceModality.NORMAL
                    } else if (selectedRealProject == null && activeRealProjects.isNotEmpty()) {
                      selectedRealProject = activeRealProjects.first()
                    }
                    showWorkTypeMenu = false
                  },
                )
              }
              customActivities.forEach { act ->
                val actLabel = if (act.code.isNotBlank()) "${act.code} · ${act.label}" else act.label
                DropdownMenuItem(
                  text = { Text(actLabel) },
                  onClick = {
                    workType = AttendanceWorkType.CUSTOM
                    customActivityId = act.id
                    modality = AttendanceModality.NORMAL
                    showWorkTypeMenu = false
                  },
                )
              }
            }
          }
        }

        // Proyecto selector (when workType == PROYECTO and real projects exist)
        if (workType == AttendanceWorkType.PROYECTO && hasRealProjects) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Proyecto",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Box(modifier = Modifier.fillMaxWidth()) {
              val currentProjLabel = effectiveProject.let { p ->
                val cp = p.code.trim().takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
                "$cp${p.name}"
              }
              OutlinedButton(
                onClick = { showProjectMenu = true },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 48.dp)
                  .testTag("past_project_selector"),
              ) {
                Text(
                  text = currentProjLabel,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Icon(
                  imageVector = if (showProjectMenu) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                  contentDescription = "Elegir proyecto",
                  modifier = Modifier.size(18.dp),
                )
              }
              DropdownMenu(
                expanded = showProjectMenu,
                onDismissRequest = { showProjectMenu = false },
              ) {
                activeRealProjects.forEach { p ->
                  val pLabel = p.code.trim().takeIf { it.isNotBlank() }?.let { "$it · ${p.name}" } ?: p.name
                  DropdownMenuItem(
                    text = { Text(pLabel) },
                    onClick = {
                      selectedRealProject = p
                      showProjectMenu = false
                    },
                  )
                }
              }
            }
          }
        }

        // Modalidad selector (Normal / Standby) when PROYECTO
        if (workType == AttendanceWorkType.PROYECTO && (!isSoloRestricted || isPlatinumAdmin)) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Modalidad",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilterChip(
                selected = modality == AttendanceModality.NORMAL,
                onClick = { modality = AttendanceModality.NORMAL },
                leadingIcon = if (modality == AttendanceModality.NORMAL) {
                  { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null,
                label = { Text("Normal") },
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("past_modality_normal"),
              )
              FilterChip(
                selected = modality == AttendanceModality.STANDBY,
                onClick = { modality = AttendanceModality.STANDBY },
                leadingIcon = if (modality == AttendanceModality.STANDBY) {
                  { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null,
                label = { Text("Standby") },
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("past_modality_standby"),
              )
            }
          }
        }

        // 1. Integrantes o registro individual
        if (effectivePastSolo) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Person,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = lockedSoloMember.bestLabel(),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        } else {
          Text(
            text = "Equipo (${selectedMembers.size})",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          )
          if (chipMembers.isEmpty()) {
            Text(
              text = "Sin integrantes · usa Añadir",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            chipMembers.forEach { member ->
              val isSelected = selectedMembers.any { it.normalizedEmail == member.normalizedEmail }
              val isBodMember = workType == AttendanceWorkType.PROYECTO &&
                !isStandaloneAttendanceProjectId(effectiveProject.id) &&
                isOfficialBodegueroMember(effectiveProject, member.normalizedEmail, workerProfiles)
              val chipLabel = if (isBodMember) "${member.bestLabel()} · Bodega" else member.bestLabel()
              FilterChip(
                selected = isSelected,
                onClick = {
                  selectedMembers = if (isSelected) {
                    selectedMembers.filterNot { it.normalizedEmail == member.normalizedEmail }
                  } else {
                    selectedMembers + member
                  }
                },
                leadingIcon = if (isSelected) {
                  { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                } else null,
                label = { Text(chipLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("past_crew_member_${member.normalizedEmail}"),
              )
            }

            AssistChip(
              onClick = { showAddMemberDialog = true },
              leadingIcon = {
                Icon(Icons.Rounded.PersonAdd, contentDescription = null, modifier = Modifier.size(16.dp))
              },
              label = { Text("Añadir") },
              modifier = Modifier.testTag("past_add_custom_crew_member_button"),
            )
          }
        }

        // 2. Dos tarjetas táctiles (verde Ingreso / ámbar Salida)
        if (workType != AttendanceWorkType.CASA) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            ModalTimeTile(
              label = "Ingreso",
              timeText = entryTime,
              isEntry = true,
              onClick = { showEntryPicker = true },
              modifier = Modifier
                .weight(1f)
                .testTag("past_entry_time_button"),
            )
            ModalTimeTile(
              label = "Salida",
              timeText = exitTime,
              isEntry = false,
              onClick = { showExitPicker = true },
              modifier = Modifier
                .weight(1f)
                .testTag("past_exit_time_button"),
            )
          }
        }

        // 3. Fecha
        OutlinedButton(
          onClick = { showDatePicker = true },
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("past_calendar_date_button"),
        ) {
          Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = displayDate,
            style = MonoMetricStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.Bold),
          )
        }

        // 4. Botón destructivo exclusivo Admin Platinum: Borrar marcación
        if (canPlatinumDelete) {
          OutlinedButton(
            onClick = { showDeleteConfirmDialog = true },
            enabled = !isMutating,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error),
            colors = ButtonDefaults.outlinedButtonColors(
              contentColor = MaterialTheme.colorScheme.error,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("past_delete_attendance_button"),
          ) {
            Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Borrar marcación",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(
            effectiveProject,
            selectedUtcMillis,
            selectedMembers,
            entryTime,
            exitTime,
            if (workType == AttendanceWorkType.CASA) "" else preservedLunchTime,
            false,
            "",
            workType,
            if (workType == AttendanceWorkType.CUSTOM) customActivityId else "",
            if (workType == AttendanceWorkType.PROYECTO && !isStandaloneAttendanceProjectId(effectiveProject.id)) {
              modality
            } else {
              AttendanceModality.NORMAL
            },
            currentCoords?.latitude,
            currentCoords?.longitude,
          )
        },
        enabled = !isMutating &&
          (workType == AttendanceWorkType.CASA || entryTime.isNotBlank() || exitTime.isNotBlank()) &&
          selectedMembers.isNotEmpty() &&
          !isExactDuplicate,
        modifier = Modifier.testTag("save_past_attendance_button"),
      ) {
        Text(
          when {
            isExactDuplicate -> "Ya registrada"
            isModifyMode || isAlreadyRegistered -> "Modificar fecha"
            else -> "Confirmar"
          }
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )

  if (showDeleteConfirmDialog && preferredExisting != null && onDeleteRecord != null) {
    AlertDialog(
      onDismissRequest = { showDeleteConfirmDialog = false },
      title = { Text("Borrar marcación") },
      text = {
        Text(
          "¿Eliminar la marcación de ${preferredExisting.userName.ifBlank { preferredExisting.userEmail }} del ${preferredExisting.displayDate.ifBlank { displayDate }}? Esta acción no se puede deshacer."
        )
      },
      confirmButton = {
        Button(
          onClick = {
            showDeleteConfirmDialog = false
            onDeleteRecord(preferredExisting)
            onDismiss()
          },
          colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.error,
            contentColor = MaterialTheme.colorScheme.onError,
          ),
          modifier = Modifier.testTag("confirm_delete_past_attendance_button"),
        ) {
          Text("Borrar")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteConfirmDialog = false }) {
          Text("Cancelar")
        }
      },
    )
  }

  if (showAddMemberDialog) {
    SelectWorkerFichaDialog(
      workerProfiles = workerProfiles,
      alreadySelectedEmails = selectedMembers.map { it.normalizedEmail }.toSet(),
      onDismiss = { showAddMemberDialog = false },
      onSelectFicha = { profile ->
        val created = onAddFichaMember(effectiveProject, profile)
        if (created != null) {
          if (localExtraMembers.none { it.normalizedEmail == created.normalizedEmail }) {
            localExtraMembers = localExtraMembers + created
          }
          if (selectedMembers.none { it.normalizedEmail == created.normalizedEmail }) {
            selectedMembers = selectedMembers + created
          }
        }
        showAddMemberDialog = false
      },
    )
  }

  if (showDatePicker) {
    AttendanceCalendarPickerDialog(
      title = "Fecha de asistencia",
      initialUtcMillis = selectedUtcMillis,
      registeredDateKeys = registeredDateKeys,
      onDismiss = { showDatePicker = false },
      onConfirmUtcMillis = { millis ->
        selectedUtcMillis = millis
        showDatePicker = false
      },
    )
  }

  if (showEntryPicker) {
    ManualTimePickerDialog(
      title = "Hora de ingreso",
      initialTimeHhMm = entryTime,
      onDismiss = { showEntryPicker = false },
      onConfirmHhMm = {
        entryTime = it
        showEntryPicker = false
      },
    )
  }

  if (showExitPicker) {
    ManualTimePickerDialog(
      title = "Hora de salida",
      initialTimeHhMm = exitTime.ifBlank { "18:00" },
      onDismiss = { showExitPicker = false },
      onConfirmHhMm = {
        exitTime = it
        showExitPicker = false
      },
    )
  }
}

@Composable
fun SavePresetCrewDialog(
  projectName: String,
  members: List<CrewMember>,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var crewName by remember { mutableStateOf("Cuadrilla ${members.size} técnicos") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Guardar equipo predeterminado") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "Proyecto: $projectName · ${members.size} integrantes",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = crewName,
          onValueChange = { if (it.length <= 60) crewName = it },
          label = { Text("Nombre del equipo") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("crew_name_input"),
        )
        Text(
          text = members.joinToString(" · ") { it.bestLabel() },
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(crewName) },
        enabled = !isMutating && crewName.trim().isNotEmpty() && members.isNotEmpty(),
      ) {
        Text("Guardar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )
}

@Composable
fun SelectWorkerFichaDialog(
  workerProfiles: List<WorkerProfile>,
  alreadySelectedEmails: Set<String> = emptySet(),
  onDismiss: () -> Unit,
  onSelectFicha: (WorkerProfile) -> Unit,
) {
  var query by remember { mutableStateOf("") }
  val normalizedQuery = query.trim().lowercase(Locale.ROOT)
  val validProfiles = remember(workerProfiles) {
    workerProfiles
      .filter { it.hasValidAttendanceFicha }
      .distinctBy { it.normalizedEmail }
      .sortedBy { it.bestDisplayName().lowercase(Locale.ROOT) }
  }
  val filtered = remember(validProfiles, normalizedQuery) {
    if (normalizedQuery.isBlank()) {
      validProfiles
    } else {
      validProfiles.filter { prof ->
        prof.bestDisplayName().lowercase(Locale.ROOT).contains(normalizedQuery) ||
          prof.normalizedEmail.contains(normalizedQuery) ||
          prof.userCode.lowercase(Locale.ROOT).contains(normalizedQuery)
      }
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Añadir integrante con ficha") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Solo aparecen usuarios cuya ficha tiene correo y código asignado.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = query,
          onValueChange = { if (it.length <= 80) query = it },
          label = { Text("Buscar por nombre, código o correo") },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("ficha_picker_search_input"),
        )
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 280.dp)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (filtered.isEmpty()) {
            Text(
              text = if (validProfiles.isEmpty()) {
                "No hay fichas válidas con correo y código asignado."
              } else {
                "Sin coincidencias para \"$query\"."
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(vertical = 8.dp),
            )
          } else {
            filtered.forEach { prof ->
              val email = prof.normalizedEmail
              val alreadyAdded = email in alreadySelectedEmails
              val cargo = resolveConciseCargoLabel(
                email = email,
                projectAssignments = emptyList(),
                workerProfiles = listOf(prof),
              )
              val codePrefix = prof.userCode.trim().takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
              Surface(
                color = if (alreadyAdded) {
                  MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                } else {
                  MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                },
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                  1.dp,
                  if (alreadyAdded) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { onSelectFicha(prof) }
                  .testTag("ficha_picker_item_$email"),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "$codePrefix${prof.bestDisplayName()}",
                      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "$cargo · $email",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  if (alreadyAdded) {
                    Icon(
                      imageVector = Icons.Rounded.Check,
                      contentDescription = "Ya seleccionado",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp),
                    )
                  } else {
                    Icon(
                      imageVector = Icons.Rounded.Add,
                      contentDescription = "Añadir ${prof.bestDisplayName()}",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cerrar")
      }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LinkMemberEmailDialog(
  legacyName: String,
  collaborators: List<CollaboratorDirectoryEntry>,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (targetEmail: String, targetDisplayName: String) -> Unit,
) {
  var emailInput by remember { mutableStateOf("") }
  var displayNameInput by remember { mutableStateOf(legacyName) }
  val cleanEmail = emailInput.trim().lowercase(Locale.ROOT)
  val isEmailValid = cleanEmail.contains("@") && cleanEmail.contains(".") && !cleanEmail.contains(" ")

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Vincular correo Google") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Se actualizarán todas las asistencias históricas y cuadrillas guardadas de \"$legacyName\" para asociarlas a su cuenta Google.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (collaborators.isNotEmpty()) {
          Text(
            text = "Colaboradores ya invitados:",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            collaborators.forEach { collab ->
              val selected = cleanEmail == collab.email.trim().lowercase(Locale.ROOT)
              FilterChip(
                selected = selected,
                onClick = {
                  emailInput = collab.email
                  if (collab.displayName.isNotBlank()) {
                    displayNameInput = collab.displayName
                  }
                },
                label = {
                  Text(
                    text = collab.displayName.ifBlank { collab.email.substringBefore("@") },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                },
              )
            }
          }
        }

        OutlinedTextField(
          value = emailInput,
          onValueChange = { if (it.length <= 120) emailInput = it },
          label = { Text("Correo de Google") },
          placeholder = { Text("tecnico@gmail.com") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("link_member_email_input"),
        )

        OutlinedTextField(
          value = displayNameInput,
          onValueChange = { if (it.length <= 100) displayNameInput = it },
          label = { Text("Nombre visible") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("link_member_name_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(cleanEmail, displayNameInput.trim().ifBlank { legacyName })
        },
        enabled = !isMutating && isEmailValid,
        modifier = Modifier.testTag("confirm_link_email_button"),
      ) {
        Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Vincular")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )
}

private data class ScheduleTimeTarget(
  val dayKey: String,
  val dayLabel: String,
  val isStart: Boolean,
  val currentWindow: String,
)

private fun resolveInitialScheduleWindow(rawWindow: String, minutes: Int): String {
  if (parseScheduleWindow(rawWindow) != null) return rawWindow
  if (minutes <= 0) return ""
  val startMin = 8 * 60
  val endMin = (startMin + minutes).coerceAtMost(23 * 60 + 45)
  val endStr = "${(endMin / 60).toString().padStart(2, '0')}:${(endMin % 60).toString().padStart(2, '0')}"
  return "08:00-$endStr"
}

private fun windowDurationOrFallback(window: String, fallbackMinutes: Int): Int {
  val parsed = parseScheduleWindow(window)
  return if (parsed != null) (parsed.second - parsed.first).coerceAtLeast(0) else fallbackMinutes
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GeneralAttendanceSettingsDialog(
  projects: List<Project>,
  initialProject: Project?,
  policiesByProject: Map<String, OvertimePolicy>,
  fallbackPolicy: OvertimePolicy,
  initialMarkingSettings: AttendanceMarkingSettings,
  workerProfiles: List<WorkerProfile> = emptyList(),
  onDismiss: () -> Unit,
  onSaveMarkingSettings: (AttendanceMarkingSettings) -> Unit,
  onSaveForProject: (Project, OvertimePolicy) -> Unit,
) {
  var selectedTab by remember { mutableIntStateOf(0) }
  var draftSettings by remember(initialMarkingSettings) { mutableStateOf(initialMarkingSettings) }
  var selectedMarkingTargetEmail by remember { mutableStateOf<String?>(null) }

  val profileTargets = remember(workerProfiles) {
    workerProfiles
      .filter { it.normalizedEmail.contains("@") }
      .distinctBy { it.normalizedEmail }
      .sortedBy { it.bestDisplayName().lowercase(Locale.ROOT) }
  }

  var editingProjectId by remember(initialProject?.id, projects) {
    mutableStateOf(initialProject?.id ?: projects.firstOrNull()?.id.orEmpty())
  }
  val editingProject = remember(projects, editingProjectId, initialProject) {
    projects.firstOrNull { it.id == editingProjectId } ?: initialProject ?: projects.firstOrNull()
  }
  val currentPolicy = remember(editingProject?.id, policiesByProject, fallbackPolicy) {
    val id = editingProject?.id
    if (id.isNullOrBlank()) fallbackPolicy else policiesByProject[id] ?: fallbackPolicy
  }

  var monWindow by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(resolveInitialScheduleWindow(currentPolicy.monWindow, currentPolicy.monMinutes).ifBlank { "08:00-18:00" })
  }
  var tueWindow by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(resolveInitialScheduleWindow(currentPolicy.tueWindow, currentPolicy.tueMinutes).ifBlank { "08:00-18:00" })
  }
  var wedWindow by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(resolveInitialScheduleWindow(currentPolicy.wedWindow, currentPolicy.wedMinutes).ifBlank { "08:00-18:00" })
  }
  var thuWindow by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(resolveInitialScheduleWindow(currentPolicy.thuWindow, currentPolicy.thuMinutes).ifBlank { "08:00-18:00" })
  }
  var friWindow by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(resolveInitialScheduleWindow(currentPolicy.friWindow, currentPolicy.friMinutes).ifBlank { "08:00-13:00" })
  }
  var satEnabled by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(
      resolveInitialScheduleWindow(currentPolicy.satWindow, currentPolicy.satMinutes).isNotBlank() &&
        !currentPolicy.saturday50 && !currentPolicy.saturday100
    )
  }
  var sunEnabled by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(
      resolveInitialScheduleWindow(currentPolicy.sunWindow, currentPolicy.sunMinutes).isNotBlank() &&
        !currentPolicy.sunday50 && !currentPolicy.sunday100
    )
  }
  var satWindow by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(resolveInitialScheduleWindow(currentPolicy.satWindow, currentPolicy.satMinutes).ifBlank { "08:00-13:00" })
  }
  var sunWindow by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(resolveInitialScheduleWindow(currentPolicy.sunWindow, currentPolicy.sunMinutes).ifBlank { "08:00-13:00" })
  }

  var customizeMonToThu by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(
      !(monWindow == tueWindow && tueWindow == wedWindow && wedWindow == thuWindow)
    )
  }
  var timeTarget by remember { mutableStateOf<ScheduleTimeTarget?>(null) }

  val monMinutes = windowDurationOrFallback(monWindow, currentPolicy.monMinutes)
  val tueMinutes = windowDurationOrFallback(tueWindow, currentPolicy.tueMinutes)
  val wedMinutes = windowDurationOrFallback(wedWindow, currentPolicy.wedMinutes)
  val thuMinutes = windowDurationOrFallback(thuWindow, currentPolicy.thuMinutes)
  val friMinutes = windowDurationOrFallback(friWindow, currentPolicy.friMinutes)
  val effectiveSatWindow = if (satEnabled) satWindow else ""
  val effectiveSunWindow = if (sunEnabled) sunWindow else ""

  val draftPolicy = OvertimePolicy(
    useDailySchedule = true,
    weeklyStandardHours = currentPolicy.weeklyStandardHours,
    monMinutes = monMinutes,
    tueMinutes = tueMinutes,
    wedMinutes = wedMinutes,
    thuMinutes = thuMinutes,
    friMinutes = friMinutes,
    satMinutes = if (satEnabled) windowDurationOrFallback(effectiveSatWindow, 300) else 0,
    sunMinutes = if (sunEnabled) windowDurationOrFallback(effectiveSunWindow, 300) else 0,
    monWindow = monWindow,
    tueWindow = tueWindow,
    wedWindow = wedWindow,
    thuWindow = thuWindow,
    friWindow = friWindow,
    satWindow = effectiveSatWindow,
    sunWindow = effectiveSunWindow,
    saturday50 = !satEnabled,
    sunday50 = !sunEnabled,
    saturday100 = false,
    sunday100 = false,
    holiday100 = false,
  )

  val selectedUserProfile = remember(selectedMarkingTargetEmail, profileTargets) {
    val em = selectedMarkingTargetEmail ?: return@remember null
    profileTargets.firstOrNull { it.normalizedEmail == em }
  }
  val activeSettingForTarget = remember(draftSettings, selectedMarkingTargetEmail) {
    val em = selectedMarkingTargetEmail
    if (em.isNullOrBlank()) {
      UserAttendanceMarkingSetting(
        showViaje = draftSettings.showViaje,
        showCongreso = draftSettings.showCongreso,
        showCurso = draftSettings.showCurso,
        showOficina = draftSettings.showOficina,
      )
    } else {
      draftSettings.forUser(em)
    }
  }
  fun updateActiveTargetSetting(transform: (UserAttendanceMarkingSetting) -> UserAttendanceMarkingSetting) {
    val em = selectedMarkingTargetEmail
    if (em.isNullOrBlank()) {
      val updated = transform(
        UserAttendanceMarkingSetting(
          showViaje = draftSettings.showViaje,
          showCongreso = draftSettings.showCongreso,
          showCurso = draftSettings.showCurso,
          showOficina = draftSettings.showOficina,
        )
      )
      draftSettings = draftSettings.withUserSetting("", updated)
    } else {
      val current = draftSettings.forUser(em)
      draftSettings = draftSettings.withUserSetting(em, transform(current))
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Ajustes generales asistencias")
        Text(
          text = if (selectedTab == 0) {
            selectedUserProfile?.bestDisplayName() ?: "Todos"
          } else {
            editingProject?.name ?: "Horario"
          },
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        TabRow(selectedTabIndex = selectedTab) {
          Tab(
            selected = selectedTab == 0,
            onClick = { selectedTab = 0 },
            text = { Text("Marcado", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.testTag("settings_tab_marking"),
          )
          Tab(
            selected = selectedTab == 1,
            onClick = { selectedTab = 1 },
            text = { Text("Horario", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier.testTag("settings_tab_schedule"),
          )
        }

        if (selectedTab == 0) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            val isAllSelected = selectedMarkingTargetEmail == null
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(3.dp),
              modifier = Modifier
                .width(64.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { selectedMarkingTargetEmail = null }
                .padding(vertical = 4.dp, horizontal = 2.dp)
                .testTag("marking_profile_all"),
            ) {
              Surface(
                shape = CircleShape,
                color = if (isAllSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                  width = if (isAllSelected) 2.dp else 1.dp,
                  color = if (isAllSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.size(44.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(
                    text = "Todos",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isAllSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              Text(
                text = "Global",
                style = MaterialTheme.typography.labelSmall.copy(
                  fontWeight = if (isAllSelected) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (isAllSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }

            profileTargets.forEach { wp ->
              val em = wp.normalizedEmail
              val isSel = selectedMarkingTargetEmail == em
              val eff = draftSettings.forUser(em)
              val hasAnyDisabled = !eff.showViaje || !eff.showCongreso || !eff.showCurso || !eff.showOficina
              val isAllOff = !eff.showViaje && !eff.showCongreso && !eff.showCurso && !eff.showOficina
              val dotColor = when {
                isAllOff -> MaterialTheme.colorScheme.error
                hasAnyDisabled -> MaterialTheme.colorScheme.tertiary
                else -> MaterialTheme.colorScheme.primary
              }
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier
                  .width(64.dp)
                  .clip(RoundedCornerShape(12.dp))
                  .clickable { selectedMarkingTargetEmail = em }
                  .padding(vertical = 4.dp, horizontal = 2.dp)
                  .testTag("marking_profile_$em"),
              ) {
                Box(
                  modifier = Modifier
                    .size(48.dp)
                    .then(
                      if (isSel) {
                        Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                      } else Modifier
                    ),
                  contentAlignment = Alignment.Center,
                ) {
                  UserAvatar(
                    photoUrl = wp.photoUrl,
                    displayName = wp.bestDisplayName(),
                    email = em,
                    size = 42.dp,
                  )
                  Box(
                    modifier = Modifier
                      .align(Alignment.BottomEnd)
                      .size(12.dp)
                      .clip(CircleShape)
                      .background(dotColor)
                      .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                  )
                }
                Text(
                  text = wp.bestDisplayName().substringBefore(" ").ifBlank { em.substringBefore("@") },
                  style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                  ),
                  color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  textAlign = TextAlign.Center,
                )
              }
            }
          }

          val isDark = LocalIsDarkTheme.current
          MarkingSettingSwitchRow(
            code = "003",
            title = "Viaje",
            workType = AttendanceWorkType.VIAJE,
            isDark = isDark,
            checked = activeSettingForTarget.showViaje,
            onCheckedChange = { checked -> updateActiveTargetSetting { it.copy(showViaje = checked) } },
            testTag = "toggle_marking_viaje",
          )
          MarkingSettingSwitchRow(
            code = "006",
            title = "Congreso",
            workType = AttendanceWorkType.CONGRESO,
            isDark = isDark,
            checked = activeSettingForTarget.showCongreso,
            onCheckedChange = { checked -> updateActiveTargetSetting { it.copy(showCongreso = checked) } },
            testTag = "toggle_marking_congreso",
          )
          MarkingSettingSwitchRow(
            code = "004",
            title = "Curso",
            workType = AttendanceWorkType.CURSO,
            isDark = isDark,
            checked = activeSettingForTarget.showCurso,
            onCheckedChange = { checked -> updateActiveTargetSetting { it.copy(showCurso = checked) } },
            testTag = "toggle_marking_curso",
          )
          MarkingSettingSwitchRow(
            code = "005",
            title = "Oficina (Admin · Gold · Platinum)",
            workType = AttendanceWorkType.OFICINA,
            isDark = isDark,
            checked = activeSettingForTarget.showOficina,
            onCheckedChange = { checked -> updateActiveTargetSetting { it.copy(showOficina = checked) } },
            testTag = "toggle_marking_oficina",
          )

          OutlinedButton(
            onClick = {
              draftSettings = draftSettings.disabledForAll(profileTargets.map { it.normalizedEmail })
            },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("disable_marking_for_all_button"),
          ) {
            Text("Desactivar para todos")
          }
        } else {
          if (projects.size > 1) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              projects.forEach { proj ->
                FilterChip(
                  selected = proj.id == editingProject?.id,
                  onClick = { editingProjectId = proj.id },
                  label = { Text(proj.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  modifier = Modifier.testTag("overtime_project_chip_${proj.id}"),
                )
              }
            }
          }

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                val next = !customizeMonToThu
                customizeMonToThu = next
                if (!next) {
                  tueWindow = monWindow
                  wedWindow = monWindow
                  thuWindow = monWindow
                }
              },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Personalizar L, M, X, J por separado",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Switch(
              checked = customizeMonToThu,
              onCheckedChange = { next ->
                customizeMonToThu = next
                if (!next) {
                  tueWindow = monWindow
                  wedWindow = monWindow
                  thuWindow = monWindow
                }
              },
            )
          }

          if (!customizeMonToThu) {
            DayScheduleWindowRow(
              label = "Lunes a Jueves",
              window = monWindow,
              onPickStart = {
                timeTarget = ScheduleTimeTarget("mon_thu", "Lunes a Jueves", true, monWindow)
              },
              onPickEnd = {
                timeTarget = ScheduleTimeTarget("mon_thu", "Lunes a Jueves", false, monWindow)
              },
              testTagPrefix = "mon_thu",
            )
          } else {
            DayScheduleWindowRow(
              label = "Lunes",
              window = monWindow,
              onPickStart = { timeTarget = ScheduleTimeTarget("mon", "Lunes", true, monWindow) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("mon", "Lunes", false, monWindow) },
              testTagPrefix = "mon",
            )
            DayScheduleWindowRow(
              label = "Martes",
              window = tueWindow,
              onPickStart = { timeTarget = ScheduleTimeTarget("tue", "Martes", true, tueWindow) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("tue", "Martes", false, tueWindow) },
              testTagPrefix = "tue",
            )
            DayScheduleWindowRow(
              label = "Miércoles",
              window = wedWindow,
              onPickStart = { timeTarget = ScheduleTimeTarget("wed", "Miércoles", true, wedWindow) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("wed", "Miércoles", false, wedWindow) },
              testTagPrefix = "wed",
            )
            DayScheduleWindowRow(
              label = "Jueves",
              window = thuWindow,
              onPickStart = { timeTarget = ScheduleTimeTarget("thu", "Jueves", true, thuWindow) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("thu", "Jueves", false, thuWindow) },
              testTagPrefix = "thu",
            )
          }

          DayScheduleWindowRow(
            label = "Viernes",
            window = friWindow,
            onPickStart = { timeTarget = ScheduleTimeTarget("fri", "Viernes", true, friWindow) },
            onPickEnd = { timeTarget = ScheduleTimeTarget("fri", "Viernes", false, friWindow) },
            testTagPrefix = "fri",
          )

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { satEnabled = !satEnabled },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Incluir Sábado", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = satEnabled, onCheckedChange = { satEnabled = it })
          }
          if (satEnabled) {
            DayScheduleWindowRow(
              label = "Sábado",
              window = satWindow,
              onPickStart = { timeTarget = ScheduleTimeTarget("sat", "Sábado", true, satWindow) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("sat", "Sábado", false, satWindow) },
              testTagPrefix = "sat",
            )
          }

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { sunEnabled = !sunEnabled },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text("Incluir Domingo", style = MaterialTheme.typography.bodyMedium)
            Switch(checked = sunEnabled, onCheckedChange = { sunEnabled = it })
          }
          if (sunEnabled) {
            DayScheduleWindowRow(
              label = "Domingo",
              window = sunWindow,
              onPickStart = { timeTarget = ScheduleTimeTarget("sun", "Domingo", true, sunWindow) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("sun", "Domingo", false, sunWindow) },
              testTagPrefix = "sun",
            )
          }
        }
      }
    },
    confirmButton = {
      if (selectedTab == 0) {
        Button(
          onClick = {
            onSaveMarkingSettings(draftSettings)
          },
          modifier = Modifier.testTag("save_marking_settings_button"),
        ) {
          Text("Guardar ajustes")
        }
      } else {
        Button(
          onClick = {
            if (editingProject != null) {
              onSaveForProject(editingProject, draftPolicy)
            }
          },
          enabled = editingProject != null,
          modifier = Modifier.testTag("save_overtime_policy_button"),
        ) {
          Text("Guardar horario")
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )

  timeTarget?.let { target ->
    val parts = target.currentWindow.split("-")
    val currentStart = parts.getOrNull(0)?.takeIf { it.contains(":") } ?: "08:00"
    val currentEnd = parts.getOrNull(1)?.takeIf { it.contains(":") } ?: "18:00"
    ManualTimePickerDialog(
      title = if (target.isStart) {
        "Inicio horario · ${target.dayLabel}"
      } else {
        "Fin horario · ${target.dayLabel}"
      },
      initialTimeHhMm = if (target.isStart) currentStart else currentEnd,
      onDismiss = { timeTarget = null },
      onConfirmHhMm = { picked ->
        val nextWindow = if (target.isStart) {
          formatScheduleWindow(picked, currentEnd)
        } else {
          formatScheduleWindow(currentStart, picked)
        }
        if (nextWindow.isNotBlank()) {
          when (target.dayKey) {
            "mon_thu" -> {
              monWindow = nextWindow; tueWindow = nextWindow
              wedWindow = nextWindow; thuWindow = nextWindow
            }
            "mon" -> monWindow = nextWindow
            "tue" -> tueWindow = nextWindow
            "wed" -> wedWindow = nextWindow
            "thu" -> thuWindow = nextWindow
            "fri" -> friWindow = nextWindow
            "sat" -> satWindow = nextWindow
            "sun" -> sunWindow = nextWindow
          }
        }
        timeTarget = null
      },
    )
  }
}

@Composable
private fun MarkingSettingSwitchRow(
  code: String,
  title: String,
  workType: AttendanceWorkType,
  isDark: Boolean,
  checked: Boolean,
  onCheckedChange: (Boolean) -> Unit,
  testTag: String,
) {
  val (wtBg, wtFg) = workTypeVisualColors(workType, isDark)
  Surface(
    color = if (checked) wtBg.copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, if (checked) wtFg.copy(alpha = 0.45f) else MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier
      .fillMaxWidth()
      .heightIn(min = 54.dp)
      .clickable { onCheckedChange(!checked) }
      .testTag(testTag),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        color = wtBg,
        shape = RoundedCornerShape(8.dp),
      ) {
        Text(
          text = code,
          style = MonoMetricStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Bold),
          color = wtFg,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
      Text(
        text = title,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
        modifier = Modifier.weight(1f),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
      )
    }
  }
}

@Composable
private fun DayScheduleWindowRow(
  label: String,
  window: String,
  onPickStart: () -> Unit,
  onPickEnd: () -> Unit,
  testTagPrefix: String,
) {
  val parts = window.split("-")
  val startStr = parts.getOrNull(0)?.takeIf { it.contains(":") } ?: "08:00"
  val endStr = parts.getOrNull(1)?.takeIf { it.contains(":") } ?: "18:00"
  Row(
    modifier = Modifier.fillMaxWidth(),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    Text(
      text = label,
      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
      modifier = Modifier.weight(1f),
    )
    Surface(
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
      shape = RoundedCornerShape(10.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier
        .height(48.dp)
        .clickable(onClick = onPickStart)
        .testTag("${testTagPrefix}_start_button"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = startStr,
          style = MonoMetricStyle.copy(fontSize = 13.sp, color = MaterialTheme.colorScheme.primary),
        )
      }
    }
    Text("a", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Surface(
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
      shape = RoundedCornerShape(10.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier
        .height(48.dp)
        .clickable(onClick = onPickEnd)
        .testTag("${testTagPrefix}_end_button"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = endStr,
          style = MonoMetricStyle.copy(fontSize = 13.sp, color = MaterialTheme.colorScheme.primary),
        )
      }
    }
  }
}

@Composable
private fun LocationRequiredLastResortDialog(
  hasLocationPermission: Boolean,
  isLocationServiceEnabled: Boolean,
  onRetry: () -> Unit,
  onProceedWithoutLocation: (() -> Unit)? = null,
  onDismiss: () -> Unit,
) {
  val helperLine = when {
    !hasLocationPermission ->
      "No tienes el permiso de ubicación concedido. Puedes activarlo o marcar sin ubicación."
    !isLocationServiceEnabled ->
      "El GPS / Ubicación del teléfono está desactivado. Puedes activarlo o marcar sin ubicación."
    else ->
      "No pudimos obtener tu ubicación en este momento. Puedes reintentar o marcar sin ubicación."
  }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Ubicación no disponible") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Puedes reintentar el GPS o registrar tu asistencia sin ubicación.",
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Text(
          text = helperLine,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    confirmButton = {
      Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        horizontalAlignment = Alignment.End,
      ) {
        if (onProceedWithoutLocation != null) {
          Button(
            onClick = onProceedWithoutLocation,
            modifier = Modifier.testTag("last_resort_proceed_without_location_button"),
          ) {
            Text("Marcar sin ubicación")
          }
        }
        OutlinedButton(
          onClick = onRetry,
          modifier = Modifier.testTag("last_resort_location_retry_button"),
        ) {
          Text("Reintentar GPS")
        }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cerrar")
      }
    },
  )
}

