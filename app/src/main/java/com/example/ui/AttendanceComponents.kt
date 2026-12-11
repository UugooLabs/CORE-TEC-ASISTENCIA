package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FreeBreakfast
import androidx.compose.material.icons.rounded.Hotel
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Login
import androidx.compose.material.icons.rounded.Logout
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.location.DeviceCoordinates
import com.example.model.ApprovalRequestType
import com.example.model.ApprovalStatus
import com.example.model.AttendanceApprovalRequest
import com.example.model.AttendanceCrew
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
import com.example.model.WorkerProfile
import com.example.model.WorkspaceCodeCatalog
import com.example.model.dayRateLabelForRecord
import com.example.model.formatCoordinatesLabel
import com.example.model.formatDurationMinutes
import com.example.model.formatHoursDecimal
import com.example.model.formatLunchWindow
import com.example.model.formatRecordLocationSummary
import com.example.model.formatScheduleWindow
import com.example.model.formatShortHoursMinutes
import com.example.model.isAttendanceLateOver10Min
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
fun TodayClockCard(
  projects: List<Project>,
  selectedProject: Project,
  selectedWorkType: AttendanceWorkType,
  selectedCustomActivityId: String = "",
  selectedModality: AttendanceModality,
  todayRecordsForProject: List<AttendanceRecord>,
  todayPendingRequestsForSelected: List<AttendanceApprovalRequest> = emptyList(),
  isTodayHoliday: Boolean,
  isMutating: Boolean,
  pendingUploadCountToday: Int = 0,
  isCorporateSolo: Boolean = false,
  isBodegueroSolo: Boolean = false,
  isAttendanceExempt: Boolean = false,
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
  onToggleTodayHoliday: () -> Unit,
  onOpenPastDialog: () -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val isSoloRestricted = isCorporateSolo || isBodegueroSolo
  val selectableTypes = remember(isCorporateSolo, isBodegueroSolo) {
    AttendanceWorkType.selectableTypesFor(
      isCorporateSolo = isCorporateSolo,
      isBodegueroSolo = isBodegueroSolo,
      includeProyecto = false,
    )
  }
  val completeColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val exitColor = if (isDark) SafetyAmberDark else SafetyAmber
  val standbyBg = if (isDark) StandbyBgDark else StandbyBgLight
  val standbyAccent = if (isDark) StandbyAccentDark else StandbyAccentLight
  val todayDisplay = remember { SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Calendar.getInstance().time) }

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
  val canMarkExit = selectedWorkType == AttendanceWorkType.CASA || markedEntries.isNotEmpty() || scopedPendingEntries.isNotEmpty()
  val entryLabelText = when {
    markedEntries.isNotEmpty() -> "${markedEntries.size} reg. · ${markedEntries.last().entryTime}"
    scopedPendingEntries.isNotEmpty() -> "Pend. · ${scopedPendingEntries.first().entryTime}"
    else -> "Marcar ahora"
  }
  val exitLabelText = when {
    markedExits.isNotEmpty() -> "${markedExits.size} reg. · ${markedExits.last().exitTime}"
    scopedPendingExits.isNotEmpty() -> "Pend. · ${scopedPendingExits.first().exitTime}"
    !canMarkExit -> "Marca ingreso primero"
    else -> "Marcar ahora"
  }
  val activeDestinationTitle = if (!isSoloRestricted && selectedWorkType == AttendanceWorkType.PROYECTO) {
    val codePrefix = selectedProject.code.trim().takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
    "$codePrefix${selectedProject.name}"
  } else {
    codeCatalog.pillLabelFor(selectedWorkType, selectedCustomActivityId)
  }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("today_clock_card"),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Column(modifier = Modifier.fillMaxWidth()) {
        Text(
          text = "Marcar asistencia de hoy",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
        Text(
          text = "$todayDisplay · $activeDestinationTitle",
          style = MonoMetricStyle.copy(
            fontSize = 12.sp,
            color = MaterialTheme.colorScheme.primary,
          ),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (isAttendanceExempt && !isSoloRestricted && selectedWorkType == AttendanceWorkType.PROYECTO) {
          Spacer(modifier = Modifier.height(4.dp))
          Surface(
            color = standbyBg,
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = "Exento de asistencia en este proyecto (solo gestión)",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = standbyAccent,
              modifier = Modifier
                .padding(horizontal = 8.dp, vertical = 2.dp)
                .testTag("attendance_exempt_notice"),
            )
          }
        }
        if (pendingUploadCountToday > 0) {
          Spacer(modifier = Modifier.height(4.dp))
          Surface(
            color = exitColor.copy(alpha = 0.16f),
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = "$pendingUploadCountToday pendiente(s) de carga · Auto-sync",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = exitColor,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
            )
          }
        }
      }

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

          // Modality Selector: Normal vs Standby (solo disponible con En proyecto, oculto para Bodeguero/Corporativo)
          if (!isSoloRestricted && selectedWorkType == AttendanceWorkType.PROYECTO) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "Modalidad:",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              FilterChip(
                selected = selectedModality == AttendanceModality.NORMAL,
                onClick = { onSelectModality(AttendanceModality.NORMAL) },
                label = { Text("Normal") },
                modifier = Modifier.testTag("today_modality_normal_chip"),
              )
              FilterChip(
                selected = selectedModality == AttendanceModality.STANDBY,
                onClick = { onSelectModality(AttendanceModality.STANDBY) },
                leadingIcon = {
                  Icon(Icons.Rounded.Hotel, contentDescription = null, modifier = Modifier.size(16.dp))
                },
                colors = FilterChipDefaults.filterChipColors(
                  selectedContainerColor = standbyBg,
                  selectedLabelColor = standbyAccent,
                  selectedLeadingIconColor = standbyAccent,
                ),
                label = { Text("Standby") },
                modifier = Modifier.testTag("today_modality_standby_chip"),
              )
            }
          }

          // Entry / Exit Clock Buttons
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            val activityNameLower = codeCatalog.labelFor(selectedWorkType, selectedCustomActivityId).lowercase(Locale.ROOT)
            val entryTitle = when (selectedWorkType) {
              AttendanceWorkType.PROYECTO -> "Ingreso parque"
              else -> "Inicio $activityNameLower"
            }
            val exitTitle = when (selectedWorkType) {
              AttendanceWorkType.PROYECTO -> "Salida parque"
              else -> "Fin $activityNameLower"
            }
            ClockMarkButton(
              label = entryTitle,
              timeText = entryLabelText,
              isMarked = markedEntries.isNotEmpty() || scopedPendingEntries.isNotEmpty(),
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
              timeText = exitLabelText,
              isMarked = markedExits.isNotEmpty() || scopedPendingExits.isNotEmpty(),
              isBlocked = !canMarkExit,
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

          // 1-Hour Lunch Break button + Holiday toggle button
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            val lunchActive = markedLunches.isNotEmpty()
            val lunchText = if (lunchActive) {
              "Almuerzo: ${markedLunches.last().lunchTime} (1h)"
            } else {
              "Hora de almuerzo (1h)"
            }
            OutlinedButton(
              onClick = onTapLunch,
              enabled = !isMutating,
              shape = RoundedCornerShape(12.dp),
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
                contentDescription = "Marcar hora de almuerzo",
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

            FilterChip(
              selected = isTodayHoliday,
              onClick = onToggleTodayHoliday,
              enabled = !isMutating,
              leadingIcon = {
                Icon(
                  imageVector = Icons.Rounded.EventAvailable,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              },
              label = {
                Text(
                  text = if (isTodayHoliday) "Feriado 100%" else "Feriado",
                  maxLines = 1,
                )
              },
              modifier = Modifier
                .height(48.dp)
                .testTag("toggle_today_holiday_button"),
            )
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
          } else {
            Text(
              text = "Toca Ingreso o Salida para confirmar y enviar a Telegram · El almuerzo queda registrado sin descontar horas · Mantén presionado para hora manual",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          OutlinedButton(
            onClick = onOpenPastDialog,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("add_past_attendance_button"),
            shape = RoundedCornerShape(12.dp),
          ) {
            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Registrar fecha anterior")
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
  val modality = initialModality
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
      req.resolvedStatus == ApprovalStatus.PENDING &&
        (req.resolvedType == ApprovalRequestType.ENTRY || req.resolvedType == ApprovalRequestType.MANUAL_ENTRY) &&
        req.resolvedWorkType == workType &&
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
            "$codePrefix${project.name}"
          } else {
            codeCatalog.pillLabelFor(workType, customActivityId)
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
        if (membersWithoutEntry.isNotEmpty()) {
          Surface(
            color = MaterialTheme.colorScheme.errorContainer,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("missing_entry_for_exit_warning"),
          ) {
            Text(
              text = "Sin ingreso previo: ${membersWithoutEntry.joinToString(", ") { it.bestLabel() }}. Deben marcar ingreso antes de poder marcar la salida.",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        } else if (usingPendingEntryNotice) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.68f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("pending_entry_exit_attach_notice"),
          ) {
            Text(
              text = "Tu ingreso de hoy sigue pendiente de confirmación o sincronización. La salida se guardará adjunta a esa misma solicitud.",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        }

        // Predefined project members + "Añadir" (solo ficha creada)
        val effectiveSoloConfirm = isSoloRestricted || !workType.allowsCrewSelection
        if (effectiveSoloConfirm) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            val soloReason = if (!workType.allowsCrewSelection) {
              "Registro individual (${codeCatalog.labelFor(workType, customActivityId)})"
            } else {
              "Registro individual"
            }
            Text(
              text = "$soloReason: ${activeCrew.firstOrNull()?.bestLabel().orEmpty()}",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        } else {
          Text(
            text = "Integrantes predefinidos (${activeCrew.size})",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          )
          if (predefinedMembers.isEmpty()) {
            Text(
              text = "Sin integrantes predefinidos en el proyecto. Usa Añadir para seleccionar una ficha.",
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
                    text = member.bestLabel(),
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
                  label = { Text("Solo con ingreso hoy", maxLines = 1) },
                  modifier = Modifier.testTag("solo_entered_exit_chip"),
                )
              }
            }
          }
        }

        // Below members: button to set time manually
        if (workType != AttendanceWorkType.CASA) {
          OutlinedButton(
            onClick = { showTimePicker = true },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("crew_dialog_time_button"),
          ) {
            Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = if (isManualTimeSelected) {
                "Hora manual: $timeHhMm · $todayDisplay (cambiar)"
              } else {
                "Colocar hora manualmente ($timeHhMm)"
              },
            )
          }
        }

        // Manual time authorization notice (Supervisor / Admin)
        if (isManualTimeSelected) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("manual_time_approval_notice"),
          ) {
            Text(
              text = if (!isApproverUser) {
                "Aviso: Un Administrador o Supervisor debe autorizar este registro con hora manual ($timeHhMm). Al autorizarse, se notificará automáticamente por Telegram."
              } else {
                "Aviso: Registro con hora manual ($timeHhMm). Requiere autorización de Administrador o Supervisor; al confirmar con tu cargo quedará autorizado y se enviará a Telegram."
              },
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        }

        // If >10 minutes after scheduled start time on entry, allow leaving a comment
        if (isLateOver10Min) {
          Text(
            text = "Ingreso mayor a 10 min del horario ($scheduledStartLabel). Puedes dejar un comentario:",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.tertiary,
          )
          OutlinedTextField(
            value = lateComment,
            onValueChange = { if (it.length <= 150) lateComment = it },
            label = { Text("Comentario (opcional)") },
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
        enabled = !isMutating && !pendingAutoConfirm && activeCrew.isNotEmpty() && membersWithoutEntry.isEmpty(),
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
  icon: ImageVector,
  accentColor: Color,
  enabled: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val contentAlpha = if (isBlocked && !isMarked) 0.55f else 1f
  Surface(
    modifier = modifier
      .height(64.dp)
      .combinedClickable(
        enabled = enabled,
        onClick = onClick,
        onLongClick = onLongClick,
      ),
    shape = RoundedCornerShape(14.dp),
    color = when {
      isMarked -> accentColor.copy(alpha = 0.14f)
      isBlocked -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
      else -> MaterialTheme.colorScheme.surfaceVariant
    },
    border = BorderStroke(
      width = if (isMarked) 1.5.dp else 1.dp,
      color = when {
        isMarked -> accentColor
        isBlocked -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        else -> MaterialTheme.colorScheme.outlineVariant
      },
    ),
  ) {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Icon(
        imageVector = icon,
        contentDescription = label,
        tint = if (isMarked) accentColor else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
        modifier = Modifier.size(20.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = contentAlpha),
          maxLines = 1,
        )
        Text(
          text = timeText,
          style = if (isMarked) {
            MonoMetricStyle.copy(fontSize = 14.sp, color = accentColor)
          } else {
            MaterialTheme.typography.titleSmall.copy(
              fontWeight = if (isBlocked) FontWeight.Normal else FontWeight.SemiBold,
              color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            )
          },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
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

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          Surface(
            color = accentColor.copy(alpha = 0.14f),
            shape = RoundedCornerShape(10.dp),
          ) {
            Column(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              horizontalAlignment = Alignment.End,
            ) {
              Text(
                text = formatDurationMinutes(person.totalMinutes),
                style = MonoMetricStyle.copy(fontSize = 13.sp, color = accentColor),
              )
              Text(
                text = formatHoursDecimal(person.totalMinutes),
                style = MonoMetricStyle.copy(fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant),
              )
            }
          }
          Icon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (expanded) "Contraer fechas" else "Ver fechas",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      // Overtime + Standby breakdown strip per person (explicitly shown in HOURS)
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        OvertimeMiniChip(
          label = "Normales",
          value = "${formatDurationMinutes(person.normalMinutes)}\n${formatHoursDecimal(person.normalMinutes)}",
          accent = MaterialTheme.colorScheme.onSurface,
          container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          modifier = Modifier.weight(1f),
        )
        OvertimeMiniChip(
          label = "50%",
          value = "${formatDurationMinutes(person.overtime50Minutes)}\n${formatHoursDecimal(person.overtime50Minutes)}",
          accent = if (person.overtime50Minutes > 0) extra50Color else MaterialTheme.colorScheme.onSurfaceVariant,
          container = if (person.overtime50Minutes > 0) extra50Color.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
          modifier = Modifier.weight(1f),
        )
        OvertimeMiniChip(
          label = "100%",
          value = "${formatDurationMinutes(person.overtime100Minutes)}\n${formatHoursDecimal(person.overtime100Minutes)}",
          accent = if (person.overtime100Minutes > 0) extra100Color else MaterialTheme.colorScheme.onSurfaceVariant,
          container = if (person.overtime100Minutes > 0) extra100Color.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
          modifier = Modifier.weight(1f),
        )
        OvertimeMiniChip(
          label = "Standby",
          value = "${formatDurationMinutes(person.standbyMinutes)}\n${formatHoursDecimal(person.standbyMinutes)}",
          accent = if (person.standbyMinutes > 0) standbyAccent else MaterialTheme.colorScheme.onSurfaceVariant,
          container = if (person.standbyMinutes > 0) standbyBg.copy(alpha = 0.7f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
          modifier = Modifier.weight(1f),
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
            val recBreakdown = overtimeByRecordKey[rec.uniqueRecordKey]
            val recPolicy = policyByProject[policyProjectKeyForRecord(rec)] ?: policyByProject[rec.projectId] ?: defaultPolicy
            val specialDayLabel = dayRateLabelForRecord(rec, recPolicy)
            val rateBadgeText = when {
              workType == AttendanceWorkType.CASA -> "001 · Casa"
              isStandby -> "Standby"
              recBreakdown != null && recBreakdown.overtime100Minutes > 0 ->
                specialDayLabel ?: "100%: ${formatDurationMinutes(recBreakdown.overtime100Minutes)}"
              recBreakdown != null && recBreakdown.overtime50Minutes > 0 ->
                "Extra 50%: ${formatDurationMinutes(recBreakdown.overtime50Minutes)}"
              specialDayLabel != null -> specialDayLabel
              rec.durationMinutes > 0 -> "Normal"
              else -> null
            }
            val rateBadgeColor = when {
              workType == AttendanceWorkType.CASA -> casaColor
              isStandby -> standbyAccent
              recBreakdown != null && recBreakdown.overtime100Minutes > 0 -> extra100Color
              recBreakdown != null && recBreakdown.overtime50Minutes > 0 -> extra50Color
              specialDayLabel != null -> extra100Color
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
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = "${rec.displayDate} · $titlePrefix$placeTitle",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  Text(
                    text = when {
                      workType == AttendanceWorkType.CASA -> "0.00 h"
                      rec.durationMinutes > 0 -> "${formatDurationMinutes(rec.durationMinutes)} (${formatHoursDecimal(rec.durationMinutes)})"
                      else -> "Sin salida"
                    },
                    style = MonoMetricStyle.copy(
                      fontSize = 12.sp,
                      color = when {
                        workType == AttendanceWorkType.CASA -> casaColor
                        isStandby -> standbyAccent
                        rec.durationMinutes > 0 -> accentColor
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                      },
                    ),
                  )
                }
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  val lunchSegment = if (rec.lunchTime.isNotBlank()) " · Alm: ${rec.lunchTime} (1h)" else ""
                  Text(
                    text = if (workType == AttendanceWorkType.CASA) {
                      "Código 001 · En casa"
                    } else {
                      "Ing: ${rec.entryTime.ifBlank { "—" }}$lunchSegment · Sal: ${rec.exitTime.ifBlank { "—" }}"
                    },
                    style = MonoMetricStyle.copy(
                      fontSize = 11.sp,
                      color = if (workType != AttendanceWorkType.PROYECTO) wtFg else MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier.weight(1f),
                  )
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    if (rateBadgeText != null) {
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
                    if (onToggleRecordHoliday != null && workType != AttendanceWorkType.CASA) {
                      Surface(
                        color = if (rec.holiday) extra100Color.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, if (rec.holiday) extra100Color else MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.clickable { onToggleRecordHoliday(rec) },
                      ) {
                        Text(
                          text = if (rec.holiday) "Feriado ✓" else "Feriado",
                          style = MaterialTheme.typography.labelSmall,
                          color = if (rec.holiday) extra100Color else MaterialTheme.colorScheme.onSurfaceVariant,
                          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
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
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
                if (locationSummary.isNotBlank()) {
                  Text(
                    text = "GPS: $locationSummary",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun OvertimeMiniChip(
  label: String,
  value: String,
  accent: Color,
  container: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    color = container,
    shape = RoundedCornerShape(10.dp),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
      verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
      )
      Text(
        text = value,
        style = MonoMetricStyle.copy(fontSize = 11.sp, color = accent),
        maxLines = 2,
      )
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
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  approvalNoticeForProject: (Project, Boolean) -> String? = { _, _ -> null },
  hasLocationPermission: Boolean = true,
  isLocatingLocation: Boolean = false,
  isLocationServiceEnabled: Boolean = true,
  locationAttemptSeq: Int = 0,
  currentCoords: DeviceCoordinates? = null,
  onRequestOrRefreshLocation: () -> Unit = {},
  isMutating: Boolean,
  onAddFichaMember: (Project, WorkerProfile) -> CrewMember?,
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
  val hasValidLocation = hasLocationPermission && currentCoords != null
  var pendingAutoSave by remember { mutableStateOf(false) }
  var pendingSinceSeq by remember { mutableIntStateOf(locationAttemptSeq) }
  var showLastResortLocationDialog by remember { mutableStateOf(false) }
  val utc = remember { TimeZone.getTimeZone("UTC") }
  val workType = inheritedWorkType
  val customActivityId = if (workType == AttendanceWorkType.CUSTOM) inheritedCustomActivityId else ""
  val modality = if (isSoloRestricted || workType != AttendanceWorkType.PROYECTO) {
    AttendanceModality.NORMAL
  } else {
    inheritedModality
  }

  val effectivePastSolo = isSoloRestricted || !workType.allowsCrewSelection
  var selectedUtcMillis by remember { mutableLongStateOf(todayUtcMillis()) }
  var entryTime by remember { mutableStateOf("08:00") }
  var exitTime by remember { mutableStateOf("18:00") }
  var isHoliday by remember { mutableStateOf(false) }
  var preservedLunchTime by remember { mutableStateOf("") }
  var localExtraMembers by remember { mutableStateOf<List<CrewMember>>(emptyList()) }
  var selectedMembers by remember {
    mutableStateOf(
      if (effectivePastSolo) listOf(defaultSelf) else predefinedMembers.ifEmpty { listOf(defaultSelf) }
    )
  }
  var showAddMemberDialog by remember { mutableStateOf(false) }

  val selectedDateKey = remember(selectedUtcMillis) {
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utc }.format(Date(selectedUtcMillis))
  }

  val registeredDateKeys = remember(allRecords, project.id) {
    allRecords
      .filter { it.projectId == project.id && (it.entryTime.isNotBlank() || it.exitTime.isNotBlank()) }
      .map { it.dateKey }
      .toSet()
  }

  val holidayDateKeys = remember(allRecords, project.id) {
    allRecords
      .filter { it.projectId == project.id && it.holiday }
      .map { it.dateKey }
      .toSet()
  }

  val existingForDate = remember(allRecords, project.id, selectedDateKey) {
    allRecords.filter { it.projectId == project.id && it.dateKey == selectedDateKey }
  }

  // Load saved entry/exit/holiday/members when selecting a registered date while preserving main page selection
  LaunchedEffect(project.id, selectedDateKey, effectivePastSolo) {
    if (existingForDate.isNotEmpty()) {
      entryTime = existingForDate.firstOrNull { it.entryTime.isNotBlank() }?.entryTime ?: "08:00"
      exitTime = existingForDate.firstOrNull { it.exitTime.isNotBlank() }?.exitTime.orEmpty()
      preservedLunchTime = existingForDate.firstOrNull { it.lunchTime.isNotBlank() }?.lunchTime.orEmpty()
      isHoliday = existingForDate.any { it.holiday }
      selectedMembers = if (effectivePastSolo) {
        listOf(defaultSelf)
      } else {
        existingForDate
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
      isHoliday = false
      selectedMembers = if (effectivePastSolo) {
        listOf(defaultSelf)
      } else {
        predefinedMembers.ifEmpty { listOf(defaultSelf) }
      }
    }
  }

  val existingEntrySnapshot = existingForDate.firstOrNull { it.entryTime.isNotBlank() }?.entryTime.orEmpty()
  val existingExitSnapshot = existingForDate.firstOrNull { it.exitTime.isNotBlank() }?.exitTime.orEmpty()
  val existingHolidaySnapshot = existingForDate.any { it.holiday }
  val existingWorkTypeSnapshot = existingForDate.firstOrNull()?.resolvedWorkType ?: AttendanceWorkType.PROYECTO
  val existingCustomIdSnapshot = existingForDate.firstOrNull()?.customActivityId.orEmpty()
  val existingModalitySnapshot = existingForDate.firstOrNull()?.resolvedModality ?: AttendanceModality.NORMAL
  val existingMemberEmails = existingForDate.map { it.normalizedEmail.ifBlank { it.userId } }.toSet()
  val selectedMemberEmails = selectedMembers.map { it.normalizedEmail }.toSet()
  val isAlreadyRegistered = existingForDate.isNotEmpty()
  val isExactDuplicate = isAlreadyRegistered &&
    workType == existingWorkTypeSnapshot &&
    (workType != AttendanceWorkType.CUSTOM || customActivityId == existingCustomIdSnapshot) &&
    modality == existingModalitySnapshot &&
    (workType == AttendanceWorkType.CASA ||
      (entryTime.trim() == existingEntrySnapshot && exitTime.trim() == existingExitSnapshot)) &&
    isHoliday == existingHolidaySnapshot &&
    selectedMemberEmails == existingMemberEmails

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
  val inheritedPlaceLabel = remember(project, workType, customActivityId, modality, codeCatalog) {
    val base = if (workType == AttendanceWorkType.PROYECTO) {
      val codePrefix = project.code.trim().takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
      "$codePrefix${project.name}"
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
          text = "Registrar fecha anterior",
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
        val pastNotice = approvalNoticeForProject(project, isAlreadyRegistered)
        if (!pastNotice.isNullOrBlank()) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = pastNotice,
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        }

        if (isAlreadyRegistered) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Fecha ya registrada (${existingEntrySnapshot.ifBlank { "—" }} a ${existingExitSnapshot.ifBlank { "—" }}).",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(10.dp),
            )
          }
        }

        // 1. Integrantes predefinidos + botón Añadir (ficha creada)
        if (effectivePastSolo) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            val pastSoloReason = if (!workType.allowsCrewSelection) {
              "Registro individual (${codeCatalog.labelFor(workType, customActivityId)})"
            } else {
              "Registro individual"
            }
            Text(
              text = "$pastSoloReason: ${defaultSelf.bestLabel()}",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        } else {
          Text(
            text = "Integrantes predefinidos (${selectedMembers.size})",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          )
          if (chipMembers.isEmpty()) {
            Text(
              text = "Sin integrantes predefinidos. Usa Añadir para seleccionar una ficha.",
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
                label = { Text(member.bestLabel(), maxLines = 1, overflow = TextOverflow.Ellipsis) },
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

        // 2. Dos botones para marcar Ingreso y Salida
        if (workType != AttendanceWorkType.CASA) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = { showEntryPicker = true },
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("past_entry_time_button"),
            ) {
              Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = "Ingreso: $entryTime",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            OutlinedButton(
              onClick = { showExitPicker = true },
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("past_exit_time_button"),
            ) {
              Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = "Salida: ${exitTime.ifBlank { "—" }}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        // 3. Debajo: Botón para abrir el calendario y marcar la fecha
        OutlinedButton(
          onClick = { showDatePicker = true },
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("past_calendar_date_button"),
        ) {
          Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Fecha: $displayDate")
        }

        // 4. Debajo del calendario: Botón para marcar si era feriado en esa fecha
        if (workType != AttendanceWorkType.CASA) {
          FilledTonalButton(
            onClick = { isHoliday = !isHoliday },
            colors = if (isHoliday) {
              ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
              )
            } else {
              ButtonDefaults.filledTonalButtonColors(
                containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("past_holiday_toggle_button"),
          ) {
            Icon(
              imageVector = if (isHoliday) Icons.Rounded.Check else Icons.Rounded.EventAvailable,
              contentDescription = null,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(if (isHoliday) "Feriado marcado (100%)" else "Marcar como feriado (100%)")
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (hasValidLocation) {
            onSave(
              project,
              selectedUtcMillis,
              selectedMembers,
              entryTime,
              exitTime,
              if (workType == AttendanceWorkType.CASA) "" else preservedLunchTime,
              isHoliday,
              "",
              workType,
              customActivityId,
              modality,
              currentCoords?.latitude,
              currentCoords?.longitude,
            )
          } else {
            pendingSinceSeq = locationAttemptSeq
            pendingAutoSave = true
            onRequestOrRefreshLocation()
          }
        },
        enabled = !isMutating &&
          !pendingAutoSave &&
          (workType == AttendanceWorkType.CASA || entryTime.isNotBlank()) &&
          selectedMembers.isNotEmpty() &&
          !isExactDuplicate,
        modifier = Modifier.testTag("save_past_attendance_button"),
      ) {
        Text(
          when {
            pendingAutoSave -> "Confirmando…"
            isExactDuplicate -> "Ya registrada"
            isAlreadyRegistered -> "Actualizar fecha"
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

  LaunchedEffect(locationAttemptSeq, hasLocationPermission, currentCoords, pendingAutoSave) {
    if (!pendingAutoSave) return@LaunchedEffect
    if (hasLocationPermission && currentCoords != null) {
      pendingAutoSave = false
      showLastResortLocationDialog = false
      onSave(
        project,
        selectedUtcMillis,
        selectedMembers,
        entryTime,
        exitTime,
        if (workType == AttendanceWorkType.CASA) "" else preservedLunchTime,
        isHoliday,
        "",
        workType,
        customActivityId,
        modality,
        currentCoords.latitude,
        currentCoords.longitude,
      )
    } else if (locationAttemptSeq > pendingSinceSeq && !isLocatingLocation) {
      pendingAutoSave = false
      showLastResortLocationDialog = true
    }
  }

  if (showLastResortLocationDialog) {
    LocationRequiredLastResortDialog(
      hasLocationPermission = hasLocationPermission,
      isLocationServiceEnabled = isLocationServiceEnabled,
      onRetry = {
        showLastResortLocationDialog = false
        pendingSinceSeq = locationAttemptSeq
        pendingAutoSave = true
        onRequestOrRefreshLocation()
      },
      onDismiss = { showLastResortLocationDialog = false },
    )
  }

  if (showAddMemberDialog) {
    SelectWorkerFichaDialog(
      workerProfiles = workerProfiles,
      alreadySelectedEmails = selectedMembers.map { it.normalizedEmail }.toSet(),
      onDismiss = { showAddMemberDialog = false },
      onSelectFicha = { profile ->
        val created = onAddFichaMember(project, profile)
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
      holidayDateKeys = holidayDateKeys,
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
fun OvertimeConfigDialog(
  projects: List<Project>,
  initialProject: Project?,
  policiesByProject: Map<String, OvertimePolicy>,
  fallbackPolicy: OvertimePolicy,
  onDismiss: () -> Unit,
  onSaveForProject: (Project, OvertimePolicy) -> Unit,
) {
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

  var useDailySchedule by remember(editingProject?.id, currentPolicy) { mutableStateOf(currentPolicy.useDailySchedule) }
  var weeklyHours by remember(editingProject?.id, currentPolicy) { mutableIntStateOf(currentPolicy.weeklyStandardHours) }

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
  var satWindow by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(resolveInitialScheduleWindow(currentPolicy.satWindow, currentPolicy.satMinutes))
  }
  var sunWindow by remember(editingProject?.id, currentPolicy) {
    mutableStateOf(resolveInitialScheduleWindow(currentPolicy.sunWindow, currentPolicy.sunMinutes))
  }

  var saturday50 by remember(editingProject?.id, currentPolicy) { mutableStateOf(currentPolicy.saturday50) }
  var sunday50 by remember(editingProject?.id, currentPolicy) { mutableStateOf(currentPolicy.sunday50) }
  var saturday100 by remember(editingProject?.id, currentPolicy) { mutableStateOf(currentPolicy.saturday100) }
  var sunday100 by remember(editingProject?.id, currentPolicy) { mutableStateOf(currentPolicy.sunday100) }
  var holiday100 by remember(editingProject?.id, currentPolicy) { mutableStateOf(currentPolicy.holiday100) }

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
  val satMinutes = if (saturday50 || saturday100) 0 else windowDurationOrFallback(satWindow, currentPolicy.satMinutes)
  val sunMinutes = if (sunday50 || sunday100) 0 else windowDurationOrFallback(sunWindow, currentPolicy.sunMinutes)

  val draftPolicy = OvertimePolicy(
    useDailySchedule = useDailySchedule,
    weeklyStandardHours = weeklyHours,
    monMinutes = monMinutes,
    tueMinutes = tueMinutes,
    wedMinutes = wedMinutes,
    thuMinutes = thuMinutes,
    friMinutes = friMinutes,
    satMinutes = satMinutes,
    sunMinutes = sunMinutes,
    monWindow = monWindow,
    tueWindow = tueWindow,
    wedWindow = wedWindow,
    thuWindow = thuWindow,
    friWindow = friWindow,
    satWindow = if (saturday50 || saturday100) "" else satWindow,
    sunWindow = if (sunday50 || sunday100) "" else sunWindow,
    saturday50 = saturday50,
    sunday50 = sunday50,
    saturday100 = saturday100,
    sunday100 = sunday100,
    holiday100 = holiday100,
  )

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Horario laboral y horas extra")
        if (editingProject != null) {
          Text(
            text = "Configuración independiente: ${editingProject.name}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.primary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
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
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          FilterChip(
            selected = useDailySchedule,
            onClick = { useDailySchedule = true },
            label = { Text("Por horario (Lun–Vie)") },
            modifier = Modifier.testTag("overtime_mode_daily_chip"),
          )
          FilterChip(
            selected = !useDailySchedule,
            onClick = { useDailySchedule = false },
            label = { Text("Total semanal") },
            modifier = Modifier.testTag("overtime_mode_weekly_chip"),
          )
        }

        if (useDailySchedule) {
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
              durationMinutes = monMinutes,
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
              durationMinutes = monMinutes,
              onPickStart = { timeTarget = ScheduleTimeTarget("mon", "Lunes", true, monWindow) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("mon", "Lunes", false, monWindow) },
              testTagPrefix = "mon",
            )
            DayScheduleWindowRow(
              label = "Martes",
              window = tueWindow,
              durationMinutes = tueMinutes,
              onPickStart = { timeTarget = ScheduleTimeTarget("tue", "Martes", true, tueWindow) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("tue", "Martes", false, tueWindow) },
              testTagPrefix = "tue",
            )
            DayScheduleWindowRow(
              label = "Miércoles",
              window = wedWindow,
              durationMinutes = wedMinutes,
              onPickStart = { timeTarget = ScheduleTimeTarget("wed", "Miércoles", true, wedWindow) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("wed", "Miércoles", false, wedWindow) },
              testTagPrefix = "wed",
            )
            DayScheduleWindowRow(
              label = "Jueves",
              window = thuWindow,
              durationMinutes = thuMinutes,
              onPickStart = { timeTarget = ScheduleTimeTarget("thu", "Jueves", true, thuWindow) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("thu", "Jueves", false, thuWindow) },
              testTagPrefix = "thu",
            )
          }

          DayScheduleWindowRow(
            label = "Viernes",
            window = friWindow,
            durationMinutes = friMinutes,
            onPickStart = { timeTarget = ScheduleTimeTarget("fri", "Viernes", true, friWindow) },
            onPickEnd = { timeTarget = ScheduleTimeTarget("fri", "Viernes", false, friWindow) },
            testTagPrefix = "fri",
          )

          if (!saturday50 && !saturday100) {
            DayScheduleWindowRow(
              label = "Sábado",
              window = satWindow.ifBlank { "08:00-13:00" },
              durationMinutes = windowDurationOrFallback(satWindow.ifBlank { "08:00-13:00" }, 300),
              onPickStart = { timeTarget = ScheduleTimeTarget("sat", "Sábado", true, satWindow.ifBlank { "08:00-13:00" }) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("sat", "Sábado", false, satWindow.ifBlank { "08:00-13:00" }) },
              testTagPrefix = "sat",
            )
          }
          if (!sunday50 && !sunday100) {
            DayScheduleWindowRow(
              label = "Domingo",
              window = sunWindow.ifBlank { "08:00-13:00" },
              durationMinutes = windowDurationOrFallback(sunWindow.ifBlank { "08:00-13:00" }, 300),
              onPickStart = { timeTarget = ScheduleTimeTarget("sun", "Domingo", true, sunWindow.ifBlank { "08:00-13:00" }) },
              onPickEnd = { timeTarget = ScheduleTimeTarget("sun", "Domingo", false, sunWindow.ifBlank { "08:00-13:00" }) },
              testTagPrefix = "sun",
            )
          }

          Surface(
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Total horario semanal: ${formatDurationMinutes(draftPolicy.configuredWeeklyScheduleMinutes)}",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            )
          }
        } else {
          Text(
            text = "Jornada ordinaria semanal",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            IconButton(
              onClick = { if (weeklyHours > 20) weeklyHours-- },
              modifier = Modifier
                .size(48.dp)
                .testTag("decrease_weekly_hours_button"),
            ) {
              Icon(Icons.Rounded.Remove, contentDescription = "Restar hora semanal")
            }
            Text(
              text = "$weeklyHours h / semana",
              style = MonoMetricStyle.copy(
                fontSize = 18.sp,
                color = MaterialTheme.colorScheme.primary,
              ),
            )
            IconButton(
              onClick = { if (weeklyHours < 60) weeklyHours++ },
              modifier = Modifier
                .size(48.dp)
                .testTag("increase_weekly_hours_button"),
            ) {
              Icon(Icons.Rounded.Add, contentDescription = "Sumar hora semanal")
            }
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Text(
          text = "Reglas de recargo (50% y 100%)",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable {
              val next = !saturday50
              saturday50 = next
              if (next) saturday100 = false
            },
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Sábados al 50% (extra)", style = MaterialTheme.typography.bodyMedium)
          Switch(
            checked = saturday50,
            onCheckedChange = {
              saturday50 = it
              if (it) saturday100 = false
            },
          )
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable {
              val next = !sunday50
              sunday50 = next
              if (next) sunday100 = false
            },
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Domingos al 50% (extra)", style = MaterialTheme.typography.bodyMedium)
          Switch(
            checked = sunday50,
            onCheckedChange = {
              sunday50 = it
              if (it) sunday100 = false
            },
          )
        }

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { holiday100 = !holiday100 },
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          Text("Feriados al 100% (doble)", style = MaterialTheme.typography.bodyMedium)
          Switch(checked = holiday100, onCheckedChange = { holiday100 = it })
        }

        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = if (useDailySchedule) {
              "Cualquier hora trabajada fuera del horario configurado pasa a Extra 50%. Sábados y domingos cuentan al 50%; solo los feriados van directo a Extra 100%."
            } else {
              "Las horas en días hábiles que excedan ${weeklyHours}h en la semana pasan a Extra 50%. Sábados y domingos al 50%; feriados al 100%."
            },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(10.dp),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (editingProject != null) {
            onSaveForProject(editingProject, draftPolicy)
          }
        },
        enabled = editingProject != null,
        modifier = Modifier.testTag("save_overtime_policy_button"),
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
private fun DayScheduleWindowRow(
  label: String,
  window: String,
  durationMinutes: Int,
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
    Column(modifier = Modifier.weight(1f)) {
      Text(
        text = label,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      Text(
        text = formatShortHoursMinutes(durationMinutes),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
    Surface(
      color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
      shape = RoundedCornerShape(10.dp),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      modifier = Modifier
        .height(44.dp)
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
        .height(44.dp)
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
  onDismiss: () -> Unit,
) {
  val helperLine = when {
    !hasLocationPermission ->
      "Concede el permiso de ubicación para poder registrar tu asistencia."
    !isLocationServiceEnabled ->
      "Activa el GPS / Ubicación del teléfono e intenta nuevamente."
    else ->
      "No pudimos confirmar tu ubicación actual. Verifica que el GPS esté activo e inténtalo otra vez."
  }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Ubicación requerida") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Por favor activa la ubicación para marcar asistencia.",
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
      Button(
        onClick = onRetry,
        modifier = Modifier.testTag("last_resort_location_retry_button"),
      ) {
        Text("Activar / Reintentar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cerrar")
      }
    },
  )
}

