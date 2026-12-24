package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.location.DeviceCoordinates
import com.example.model.AttendanceRecord
import com.example.model.BitacoraCatalog
import com.example.model.BitacoraCodeSpec
import com.example.model.BitacoraContextualAction
import com.example.model.BitacoraFamily
import com.example.model.BitacoraHourType
import com.example.model.BitacoraSegment
import com.example.model.CrewMember
import com.example.model.DailyBitacora
import com.example.model.Project
import com.example.model.buildTemplateSegments
import com.example.model.computeBitacoraDayTotals
import com.example.model.computeClassicAttendanceSyncSummary
import com.example.model.currentTodayDateKey
import com.example.model.formatHoursCommaDecimal
import com.example.model.formatIsoDateShortDisplay
import com.example.model.nextContextualActionsFor
import com.example.model.normalizeTimeHhMm
import com.example.model.parseDateKeyCalendar
import com.example.model.parseTimeToMinutes
import com.example.model.snapHhMmToQuarterHour
import com.example.model.sortBitacoraSegments
import com.example.model.stepQuarterHour
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AttendanceBitacoraView(
  activeProjects: List<Project>,
  selectedProject: Project?,
  workerProfiles: List<com.example.model.WorkerProfile>,
  allRecords: List<AttendanceRecord>,
  bitacoras: List<DailyBitacora>,
  selfMember: CrewMember,
  currentCoords: DeviceCoordinates?,
  onSelectDateKey: (String) -> Unit,
  selectedDateKey: String,
  onSaveSegments: (
    member: CrewMember,
    dateKey: String,
    displayDate: String,
    monthKey: String,
    segments: List<BitacoraSegment>,
    fallbackProject: Project?,
    feedbackLabel: String?,
  ) -> Unit,
  onExportBitacoraExcel: (monthKey: String) -> Unit,
  onExitAdvancedMode: () -> Unit,
  todayClockCardContent: @Composable () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var nowMillis by remember { mutableLongStateOf(System.currentTimeMillis()) }
  LaunchedEffect(Unit) {
    while (true) {
      delay(15_000L)
      nowMillis = System.currentTimeMillis()
    }
  }

  val memberCandidates = remember(workerProfiles, selfMember) {
    val fromFichas = workerProfiles
      .filter { it.hasValidAttendanceFicha }
      .map {
        CrewMember(
          email = it.normalizedEmail,
          displayName = it.displayName,
          userCode = it.userCode,
        )
      }
    (listOf(selfMember) + fromFichas)
      .filter { it.normalizedEmail.isNotBlank() }
      .distinctBy { it.normalizedEmail }
  }

  var activeMemberEmail by remember(selfMember.normalizedEmail) {
    mutableStateOf(selfMember.normalizedEmail)
  }
  val activeMember = remember(memberCandidates, activeMemberEmail, selfMember) {
    memberCandidates.firstOrNull { it.normalizedEmail == activeMemberEmail } ?: selfMember
  }

  var activeProjectId by remember(selectedProject?.id) {
    mutableStateOf(selectedProject?.id.orEmpty())
  }
  val contextProject = remember(activeProjects, activeProjectId, selectedProject) {
    activeProjects.firstOrNull { it.id == activeProjectId } ?: selectedProject ?: activeProjects.firstOrNull()
  }
  var defaultWtg by remember { mutableStateOf("WTG 01") }
  var defaultOt by remember { mutableStateOf("OT-001") }

  val currentBitacora = remember(bitacoras, selectedDateKey, activeMember.normalizedEmail) {
    bitacoras.firstOrNull {
      it.dateKey == selectedDateKey && it.normalizedEmail == activeMember.normalizedEmail
    }
  }
  val segments = remember(currentBitacora) {
    sortBitacoraSegments(currentBitacora?.entries.orEmpty())
  }
  val totals = remember(segments) { computeBitacoraDayTotals(segments) }
  val classicSync = remember(segments, contextProject?.id) {
    computeClassicAttendanceSyncSummary(segments, contextProject?.id.orEmpty())
  }
  val contextualActions = remember(segments) { nextContextualActionsFor(segments) }

  val existingClassicDayRecord = remember(allRecords, selectedDateKey, activeMember.normalizedEmail) {
    allRecords.firstOrNull {
      it.dateKey == selectedDateKey && it.normalizedEmail == activeMember.normalizedEmail
    }
  }

  var inspectedSegmentId by remember(selectedDateKey, activeMember.normalizedEmail) {
    mutableStateOf<String?>(null)
  }
  val inspectedSegment = remember(segments, inspectedSegmentId) {
    segments.firstOrNull { it.id == inspectedSegmentId }
  }

  var familyPickerTarget by remember { mutableStateOf<BitacoraFamily?>(null) }
  var editorDraft by remember { mutableStateOf<Pair<BitacoraSegment, Boolean>?>(null) }
  var pendingDayTransition by remember { mutableStateOf<BitacoraContextualAction?>(null) }
  var showTemplatesDialog by remember { mutableStateOf(false) }
  var showExitConfirmDialog by remember { mutableStateOf(false) }

  val displayDate = remember(selectedDateKey) { formatIsoDateShortDisplay(selectedDateKey) }
  val monthKey = remember(selectedDateKey) { selectedDateKey.take(7) }
  val currentTimeSnapped = remember(nowMillis) {
    val hhmm = SimpleDateFormat("HH:mm", Locale.US).format(Date(nowMillis))
    snapHhMmToQuarterHour(hhmm)
  }

  fun openNewSegmentEditorForCode(spec: BitacoraCodeSpec, devCode: String = "") {
    val lastSeg = segments.lastOrNull()
    val suggestedStart = lastSeg?.let { seg ->
      if (seg.isActive) currentTimeSnapped else normalizeTimeHhMm(seg.endTime).ifBlank { currentTimeSnapped }
    } ?: existingClassicDayRecord?.entryTime?.takeIf { it.isNotBlank() } ?: currentTimeSnapped

    val draft = BitacoraSegment(
      id = "seg_${System.currentTimeMillis()}",
      activityCode = spec.code,
      deviationCode = if (spec.code == "1100") devCode else "",
      hourType = when {
        spec.code == "4100" -> BitacoraHourType.ALMUERZO.id
        spec.code == "4200" -> BitacoraHourType.STANDBY.id
        totals.effectiveMinutes >= 8 * 60 && !totals.isBodegaNoHeLocked -> BitacoraHourType.HE50.id
        else -> BitacoraHourType.NORMAL.id
      },
      projectId = contextProject?.id.orEmpty(),
      projectName = contextProject?.name.orEmpty(),
      costCenter = contextProject?.code?.ifBlank { contextProject.name }.orEmpty(),
      wtg = if (spec.requiresCostCenter || spec.code.startsWith("3")) "" else defaultWtg,
      ot = if (spec.requiresCostCenter || spec.code.startsWith("3")) "" else defaultOt,
      startTime = suggestedStart,
      endTime = if (spec.code.startsWith("3")) suggestedStart else "",
      isActive = !spec.code.startsWith("3"),
      description = "",
      templateLockedNoHe = totals.isBodegaNoHeLocked,
    )
    editorDraft = draft to false
  }

  fun commitSegmentSave(savedSeg: BitacoraSegment, isEditing: Boolean) {
    val updatedList = if (savedSeg.isAbsence) {
      // Sección 12: La ausencia reemplaza toda la jornada del día
      listOf(savedSeg.copy(isActive = false))
    } else if (isEditing) {
      segments.map { if (it.id == savedSeg.id) savedSeg else it }
    } else {
      val closeTime = normalizeTimeHhMm(savedSeg.startTime).ifBlank { currentTimeSnapped }
      val closedPrev = segments.map { prev ->
        if (prev.isAbsence) prev
        else if (prev.isActive) prev.copy(
          isActive = false,
          endTime = normalizeTimeHhMm(prev.endTime).ifBlank {
            if ((parseTimeToMinutes(closeTime) ?: 0) >= (parseTimeToMinutes(prev.startTime) ?: 0)) closeTime
            else prev.startTime
          },
        ) else prev
      }.filterNot { it.isAbsence }
      closedPrev + savedSeg
    }
    onSaveSegments(
      activeMember,
      selectedDateKey,
      displayDate,
      monthKey,
      updatedList,
      contextProject,
      "${savedSeg.activityCode} ${savedSeg.spec.label}",
    )
  }

  fun handleContextualAction(action: BitacoraContextualAction) {
    if (action.closesDay && action.includesReturnTransfer) {
      val closeAt = currentTimeSnapped
      val active = segments.lastOrNull { it.isActive } ?: segments.lastOrNull()
      val closedPrev = segments.map { seg ->
        if (seg.id == active?.id || seg.isActive) {
          val endTarget = if ((parseTimeToMinutes(closeAt) ?: 0) > (parseTimeToMinutes(seg.startTime) ?: 0)) closeAt
          else stepQuarterHour(seg.startTime, 1)
          seg.copy(isActive = false, endTime = seg.endTime.ifBlank { endTarget })
        } else seg
      }
      val anchorEnd = closedPrev.lastOrNull()?.endTime?.ifBlank { closeAt } ?: closeAt
      val returnEnd = stepQuarterHour(anchorEnd, 2)
      val desmovEnd = stepQuarterHour(returnEnd, 2)
      val nextSegs = closedPrev + listOf(
        BitacoraSegment(
          id = "seg_ret_${System.currentTimeMillis()}",
          activityCode = "1010",
          hourType = BitacoraHourType.NORMAL.id,
          projectId = contextProject?.id.orEmpty(),
          projectName = contextProject?.name.orEmpty(),
          wtg = defaultWtg,
          ot = defaultOt,
          startTime = anchorEnd,
          endTime = returnEnd,
          isActive = false,
          description = "Regreso desde $defaultWtg",
        ),
        BitacoraSegment(
          id = "seg_end_${System.currentTimeMillis() + 1}",
          activityCode = "1900",
          hourType = BitacoraHourType.NORMAL.id,
          projectId = contextProject?.id.orEmpty(),
          projectName = contextProject?.name.orEmpty(),
          wtg = defaultWtg,
          ot = defaultOt,
          startTime = returnEnd,
          endTime = desmovEnd,
          isActive = false,
          description = "Desmovilización y orden",
        ),
      )
      onSaveSegments(
        activeMember,
        selectedDateKey,
        displayDate,
        monthKey,
        nextSegs,
        contextProject,
        "Jornada cerrada (1010 + 1900)",
      )
      return
    }
    if (action.closesDay) {
      val closeAt = currentTimeSnapped
      val active = segments.lastOrNull { it.isActive } ?: segments.lastOrNull()
      if (active != null && active.activityCode == "1900" && !active.isActive) {
        onSaveSegments(
          activeMember,
          selectedDateKey,
          displayDate,
          monthKey,
          segments,
          contextProject,
          "Jornada cerrada",
        )
        return
      }
      val spec = BitacoraCatalog.findCode("1900") ?: BitacoraCatalog.allCodes.first()
      openNewSegmentEditorForCode(spec)
      return
    }
    val spec = BitacoraCatalog.findCode(action.code) ?: BitacoraCatalog.allCodes.first()
    openNewSegmentEditorForCode(spec, devCode = action.deviationCode)
  }

  Box(
    modifier = modifier.fillMaxSize(),
    contentAlignment = Alignment.TopCenter,
  ) {
    LazyColumn(
      modifier = Modifier
        .widthIn(max = 780.dp)
        .fillMaxSize()
        .testTag("attendance_bitacora_list"),
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // 1. Platinum Trial + Live Classic Sync Pill
      item {
        Surface(
          shape = RoundedCornerShape(16.dp),
          color = Color(0xFF0D1612),
          border = BorderStroke(1.dp, Color(0xFF2E7D54)),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Modo Avanzado · Bitácora CT-MAN-002",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  color = Color(0xFF6BCB8B),
                )
                Text(
                  text = "Prueba Platinum: Entrada, Almuerzo y Salida van directo al Excel Clásico",
                  style = MaterialTheme.typography.bodySmall,
                  color = Color(0xFFD5E6DC),
                )
              }
              TextButton(
                onClick = onExitAdvancedMode,
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text("Clásico", color = Color(0xFF6BCB8B))
              }
            }
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = Color(0xFF15271F),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Sync,
                  contentDescription = null,
                  tint = Color(0xFF6BCB8B),
                  modifier = Modifier.size(18.dp),
                )
                val syncLabel = when {
                  totals.isFullDayAbsence -> "Asistencia Clásica: Ausencia (${totals.absenceCode})"
                  classicSync.entryTime.isBlank() -> "Asistencia Clásica: Sin tramos hoy todavía"
                  classicSync.isOpenShift ->
                    "Sincronizado Clásico: Ingreso ${classicSync.entryTime} · En curso"
                  else ->
                    "Sincronizado Clásico: ${classicSync.entryTime} → ${classicSync.exitTime}" +
                      if (classicSync.lunchTime.isNotBlank()) " · Alm ${classicSync.lunchTime}" else ""
                }
                Text(
                  text = syncLabel,
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                  color = Color(0xFFEAF3ED),
                )
              }
            }
          }
        }
      }

      // 2. Date, Technician & Park Context Bar
      item {
        Card(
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
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(onClick = { onSelectDateKey(shiftIsoDate(selectedDateKey, -1)) }) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Día anterior")
              }
              Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                  text = formatHeadlineSpanish(selectedDateKey),
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = if (selectedDateKey == currentTodayDateKey()) "Hoy ($displayDate)" else displayDate,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              IconButton(onClick = { onSelectDateKey(shiftIsoDate(selectedDateKey, 1)) }) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Día siguiente")
              }
            }

            if (memberCandidates.size > 1) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                memberCandidates.forEach { member ->
                  FilterChip(
                    selected = member.normalizedEmail == activeMember.normalizedEmail,
                    onClick = { activeMemberEmail = member.normalizedEmail },
                    label = { Text(member.bestLabel()) },
                  )
                }
              }
            }

            if (activeProjects.isNotEmpty()) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                activeProjects.forEach { proj ->
                  FilterChip(
                    selected = proj.id == contextProject?.id,
                    onClick = { activeProjectId = proj.id },
                    label = { Text(if (proj.code.isNotBlank()) "${proj.code} · ${proj.name}" else proj.name) },
                  )
                }
              }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = defaultWtg,
                onValueChange = { defaultWtg = it },
                label = { Text("WTG activa") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = defaultOt,
                onValueChange = { defaultOt = it },
                label = { Text("OT activa") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
            }

            if (segments.isEmpty() && existingClassicDayRecord != null && existingClassicDayRecord.entryTime.isNotBlank() && existingClassicDayRecord.exitTime.isBlank()) {
              OutlinedButton(
                onClick = {
                  val startSnapped = snapHhMmToQuarterHour(existingClassicDayRecord.entryTime)
                  val seed = BitacoraSegment(
                    id = "seg_seed_${System.currentTimeMillis()}",
                    activityCode = "1000",
                    hourType = BitacoraHourType.NORMAL.id,
                    projectId = contextProject?.id.orEmpty(),
                    projectName = contextProject?.name.orEmpty(),
                    wtg = defaultWtg,
                    ot = defaultOt,
                    startTime = startSnapped,
                    endTime = "",
                    isActive = true,
                    description = "Ingreso adoptado desde asistencia clásica",
                  )
                  onSaveSegments(
                    activeMember,
                    selectedDateKey,
                    displayDate,
                    monthKey,
                    listOf(seed),
                    contextProject,
                    "Ingreso clásico ${existingClassicDayRecord.entryTime} adoptado",
                  )
                },
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 48.dp),
              ) {
                Text("Ingreso clásico ${existingClassicDayRecord.entryTime} activo · Iniciar 1er tramo")
              }
            }
          }
        }
      }

      val hasOpenClassicEntry = existingClassicDayRecord != null &&
        existingClassicDayRecord.entryTime.isNotBlank() &&
        existingClassicDayRecord.exitTime.isBlank()
      val hasStartedShift = segments.isNotEmpty() || hasOpenClassicEntry
      val isShiftOpen = segments.any { it.isActive } ||
        (segments.isNotEmpty() && !totals.isFullDayAbsence && classicSync.exitTime.isBlank()) ||
        (segments.isEmpty() && hasOpenClassicEntry)

      if (!hasStartedShift) {
        // Antes de marcar Ingreso: mostrar exactamente la misma tarjeta de marcado (Ingreso, Salida, Almuerzo...)
        item {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            todayClockCardContent()
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "Al marcar Ingreso arriba, esta sección se transformará automáticamente en la Bitácora por tramos y mostrará el botón rojo de Salida.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
              )
            }
          }
        }
      } else {
        // 3. Propuesta A: Cápsula Tubular Comprimida + Inspección Táctil (desplegada tras Ingreso)
        item {
        val capsuleBorderColor = if (totals.isOverStandard8h) Color(0xFFF59E0B) else Color(0xFF2E7D54)
        Surface(
          shape = RoundedCornerShape(18.dp),
          color = Color(0xFF0D1612),
          border = BorderStroke(if (totals.isOverStandard8h) 2.dp else 1.dp, capsuleBorderColor),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("bitacora_tubular_capsule"),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Acumulado: ${formatHoursCommaDecimal(totals.effectiveMinutes)} h",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = Color.White,
              )
              if (totals.isOverStandard8h) {
                Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFFF59E0B)) {
                  Text(
                    text = "HE50 / HE100",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color(0xFF1F1600),
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  )
                }
              }
            }

            // Cápsula tubular comprimida hacia la izquierda
            val activeSeg = segments.lastOrNull { it.isActive }
            val closedSegs = if (activeSeg != null) segments.filter { it.id != activeSeg.id } else segments

            Surface(
              shape = RoundedCornerShape(999.dp),
              color = Color(0xFF15221C),
              border = BorderStroke(1.dp, Color(0xFF2A3E34)),
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp),
            ) {
              if (segments.isEmpty()) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                  contentAlignment = Alignment.CenterStart,
                ) {
                  Text(
                    text = "Sin tramos todavía · elige una acción o carga una jornada tipo",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF9FB0A5),
                  )
                }
              } else {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(4.dp),
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  closedSegs.forEach { seg ->
                    val pillColor = Color(seg.spec.colorHex)
                    val isSelected = seg.id == inspectedSegmentId
                    val hasDev = seg.hasDeviation
                    Box(
                      modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(pillColor)
                        .then(
                          if (hasDev) {
                            Modifier.drawBehind {
                              val stripeColor = Color(0xFFF59E0B)
                              var x = -size.height
                              while (x < size.width + size.height) {
                                drawLine(
                                  color = stripeColor,
                                  start = Offset(x, size.height),
                                  end = Offset(x + size.height, 0f),
                                  strokeWidth = 5f,
                                )
                                x += 14f
                              }
                            }
                          } else Modifier
                        )
                        .then(
                          if (isSelected) Modifier.border(2.dp, Color.White, RoundedCornerShape(999.dp))
                          else Modifier
                        )
                        .clickable {
                          inspectedSegmentId = if (inspectedSegmentId == seg.id) null else seg.id
                        }
                        .padding(horizontal = 10.dp, vertical = 10.dp)
                        .testTag("capsule_block_${seg.id}"),
                      contentAlignment = Alignment.Center,
                    ) {
                      Text(
                        text = seg.effectiveCapsuleCode,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                        color = Color.White,
                      )
                    }
                  }
                  if (activeSeg != null) {
                    val activeColor = if (activeSeg.hasDeviation) Color(0xFFD97706) else Color(activeSeg.spec.colorHex)
                    Box(
                      modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(activeColor)
                        .clickable {
                          inspectedSegmentId = if (inspectedSegmentId == activeSeg.id) null else activeSeg.id
                        }
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                        .testTag("capsule_active_block"),
                      contentAlignment = Alignment.CenterStart,
                    ) {
                      Text(
                        text = "${activeSeg.activityCode} · ${activeSeg.spec.label} (${activeSeg.startTime} → Ahora)",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                  }
                }
              }
            }

            if (totals.deviationWarning1h45) {
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFFF59E0B).copy(alpha = 0.20f),
                border = BorderStroke(1.dp, Color(0xFFF59E0B)),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = Color(0xFFFBBF24))
                  Text(
                    text = if (totals.deviationReached2hCap) {
                      "Desviación 0020/0030 alcanzó 2,00 h (${formatHoursCommaDecimal(totals.deviationMinutes)} h). Reasigna a 2020 Bodega o activa 4200 Stand by."
                    } else {
                      "Alerta 1h45 de desviación (${formatHoursCommaDecimal(totals.deviationMinutes)} h). Tope máximo: 2,00 h."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFEF3C7),
                  )
                }
              }
            }

            // Inspección táctil (Popover) del bloque tocado
            if (inspectedSegment != null) {
              val spec = inspectedSegment.spec
              Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color(0xFF17261F),
                border = BorderStroke(1.dp, Color(spec.colorHex)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(12.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Text(
                      text = "${inspectedSegment.activityCode} ${spec.label} · ${inspectedSegment.startTime}–${inspectedSegment.endTime.ifBlank { "Ahora" }} (${formatHoursCommaDecimal(inspectedSegment.rawDurationMinutes)} h)",
                      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                      color = Color.White,
                      modifier = Modifier.weight(1f),
                    )
                    TextButton(
                      onClick = { editorDraft = inspectedSegment to true },
                      modifier = Modifier.heightIn(min = 48.dp),
                    ) {
                      Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp), tint = Color(0xFF6BCB8B))
                      Spacer(Modifier.width(4.dp))
                      Text("Editar", color = Color(0xFF6BCB8B))
                    }
                    IconButton(
                      onClick = {
                        val remaining = segments.filterNot { it.id == inspectedSegment.id }
                        inspectedSegmentId = null
                        onSaveSegments(
                          activeMember,
                          selectedDateKey,
                          displayDate,
                          monthKey,
                          remaining,
                          contextProject,
                          "Tramo eliminado",
                        )
                      },
                    ) {
                      Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar tramo", tint = Color(0xFFFCA5A5))
                    }
                  }
                  Text(
                    text = buildString {
                      if (inspectedSegment.wtg.isNotBlank()) append("${inspectedSegment.wtg} · ")
                      if (inspectedSegment.ot.isNotBlank()) append("OT ${inspectedSegment.ot} · ")
                      append(inspectedSegment.resolvedHourType.excelCode)
                      if (inspectedSegment.hasDeviation) append(" · Desv. ${inspectedSegment.deviationCode}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFBBD0C3),
                  )
                  if (inspectedSegment.description.isNotBlank()) {
                    Text(
                      text = inspectedSegment.description,
                      style = MaterialTheme.typography.bodySmall,
                      color = Color(0xFFEAF3ED),
                    )
                  }
                  val bmp = remember(inspectedSegment.backupPhotoDataUrl) {
                    decodeDataUrlBitmap(inspectedSegment.backupPhotoDataUrl)
                  }
                  if (bmp != null) {
                    Image(
                      bitmap = bmp.asImageBitmap(),
                      contentDescription = "Foto respaldo",
                      contentScale = ContentScale.Crop,
                      modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    )
                  }
                }
              }
            }

            // Máquina de estados (máx. 4 botones contextuales)
            if (contextualActions.isNotEmpty()) {
              Text(
                text = "Siguiente acción sugerida (cierra tramo actual):",
                style = MaterialTheme.typography.labelMedium,
                color = Color(0xFF9FB0A5),
              )
              Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                contextualActions.chunked(2).forEach { pair ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    pair.forEach { act ->
                      val bg = Color(act.colorHex)
                      Surface(
                        modifier = Modifier
                          .weight(1f)
                          .minimumInteractiveComponentSize()
                          .heightIn(min = 56.dp)
                          .clip(RoundedCornerShape(14.dp))
                          .clickable { handleContextualAction(act) }
                          .testTag("bitacora_ctx_${act.id}"),
                        shape = RoundedCornerShape(14.dp),
                        color = bg.copy(alpha = 0.22f),
                        border = BorderStroke(1.dp, bg.copy(alpha = 0.75f)),
                      ) {
                        Column(
                          modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                          verticalArrangement = Arrangement.Center,
                        ) {
                          Text(
                            text = act.title,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                          )
                          Text(
                            text = act.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFFD5E6DC),
                          )
                        }
                      }
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                  }
                }
              }
            } else if (totals.isFullDayAbsence) {
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color(0xFF334155),
              ) {
                Text(
                  text = "Día marcado como ausencia (${totals.absenceCode}). Secc. 12: botones de terreno ocultos.",
                  style = MaterialTheme.typography.bodySmall,
                  color = Color.White,
                  modifier = Modifier.padding(12.dp),
                )
              }
            }
          }
        }
      }

      // 4. Propuesta B: Regla proporcional 8h/HE + Selector Rápido 4 Familias
      item {
        val barBorder = if (totals.isOverStandard8h) Color(0xFFF59E0B) else MaterialTheme.colorScheme.outlineVariant
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(if (totals.isOverStandard8h) 2.dp else 1.dp, barBorder),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "Jornada: ${formatHoursCommaDecimal(totals.normalMinutes)} / 8,00 h",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              )
              Text(
                text = "HE50: ${formatHoursCommaDecimal(totals.overtime50Minutes)} h",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (totals.overtime50Minutes > 0) Color(0xFFD97706) else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            // Regla proporcional 08:00 - 17:00
            val closedOrTimed = segments.filter { !it.isAbsence && it.rawDurationMinutes > 0 }
            val totalSpan = closedOrTimed.sumOf { it.rawDurationMinutes }.coerceAtLeast(1)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .height(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .border(1.dp, barBorder, RoundedCornerShape(10.dp))
                .padding(3.dp),
              horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              if (closedOrTimed.isEmpty()) {
                Box(
                  modifier = Modifier.fillMaxSize(),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = "Línea proporcional 08:00 → 17:00",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              } else {
                closedOrTimed.forEach { seg ->
                  val weight = (seg.rawDurationMinutes.toFloat() / totalSpan.toFloat()).coerceAtLeast(0.06f)
                  Box(
                    modifier = Modifier
                      .weight(weight)
                      .fillMaxSize()
                      .clip(RoundedCornerShape(7.dp))
                      .background(Color(seg.spec.colorHex))
                      .clickable { inspectedSegmentId = seg.id },
                    contentAlignment = Alignment.Center,
                  ) {
                    Text(
                      text = "${seg.effectiveCapsuleCode} (${formatHoursCommaDecimal(seg.rawDurationMinutes)})",
                      style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                      color = Color.White,
                      maxLines = 1,
                    )
                  }
                }
              }
            }

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
              listOf("08:00", "11:00", "14:00", "17:00").forEach { tick ->
                Text(
                  text = tick,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }

            Text(
              text = "Nuevo Tramo (selección en 2 toques por familia):",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              listOf(
                BitacoraFamily.TERRENO_1XXX,
                BitacoraFamily.PAUSAS_4XXX,
                BitacoraFamily.INTERNAS_2XXX,
                BitacoraFamily.AUSENCIAS_3XXX,
              ).forEach { fam ->
                val famColor = Color(fam.colorHex)
                Surface(
                  modifier = Modifier
                    .weight(1f)
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 54.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { familyPickerTarget = fam }
                    .testTag("bitacora_family_${fam.codePrefix}"),
                  shape = RoundedCornerShape(12.dp),
                  color = famColor.copy(alpha = 0.14f),
                  border = BorderStroke(1.dp, famColor.copy(alpha = 0.55f)),
                ) {
                  Column(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                  ) {
                    Text(
                      text = fam.codePrefix,
                      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                      color = famColor,
                    )
                    Text(
                      text = fam.shortLabel.substringAfter(" "),
                      style = MaterialTheme.typography.labelSmall,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                }
              }
            }

            // Botón largo rojo para marcar Salida debajo de los 4 botones de familias
            if (isShiftOpen) {
              Spacer(Modifier.height(4.dp))
              Button(
                onClick = { showExitConfirmDialog = true },
                colors = ButtonDefaults.buttonColors(
                  containerColor = Color(0xFFDC2626),
                  contentColor = Color.White,
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                  .fillMaxWidth()
                  .heightIn(min = 54.dp)
                  .testTag("bitacora_long_red_exit_button"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                  text = "Marcar Salida",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
                )
              }
            } else if (!totals.isFullDayAbsence && classicSync.exitTime.isNotBlank()) {
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Icon(Icons.Rounded.CheckCircleOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                  Text(
                    text = "Salida marcada a las ${classicSync.exitTime} · Sincronizada con Excel Clásico",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
              }
            }
          }
        }
      }
      }

      // 5. Propuesta C (Plantillas) + Segundo Excel ("Hoja Ingreso")
      item {
        Card(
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
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedButton(
                onClick = { showTemplatesDialog = true },
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("bitacora_load_template_button"),
              ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Cargar Jornada Tipo", maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
              Button(
                onClick = { onExportBitacoraExcel(monthKey) },
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                modifier = Modifier
                  .weight(1f)
                  .heightIn(min = 48.dp)
                  .testTag("bitacora_export_excel_button"),
              ) {
                Icon(Icons.Rounded.Download, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Excel Hoja Ingreso", maxLines = 1, overflow = TextOverflow.Ellipsis)
              }
            }
            Text(
              text = "Este botón genera el 2° Excel con todos los tramos CT-MAN-002 (Hoja Ingreso + Resumen). El Excel Clásico de Asistencia sigue recibiendo tu Ingreso, Almuerzo y Salida automáticamente.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }

      // 6. Lista cronológica de tramos del día
      item {
        Card(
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
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Rounded.PlaylistAddCheck, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                  text = "Tramos del día (${segments.size})",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
              }
              Text(
                text = "${formatHoursCommaDecimal(totals.effectiveMinutes)} h",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
              )
            }
            if (segments.isEmpty()) {
              Text(
                text = "Aún no hay tramos registrados para $displayDate.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              segments.forEachIndexed { idx, seg ->
                if (idx > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .clickable { editorDraft = seg to true }
                    .padding(vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Surface(shape = RoundedCornerShape(8.dp), color = Color(seg.spec.colorHex)) {
                    Text(
                      text = seg.activityCode,
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                      color = Color.White,
                      modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                    )
                  }
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "${seg.spec.label}${if (seg.hasDeviation) " · Desv ${seg.deviationCode}" else ""}",
                      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                      text = buildString {
                        append("${seg.startTime}–${seg.endTime.ifBlank { "Ahora" }}")
                        append(" · ${if (seg.isLunch) "0,00" else formatHoursCommaDecimal(seg.rawDurationMinutes)} h")
                        append(" · ${seg.resolvedHourType.excelCode}")
                        if (seg.wtg.isNotBlank()) append(" · ${seg.wtg}")
                        if (seg.ot.isNotBlank()) append(" · OT ${seg.ot}")
                      },
                      style = MaterialTheme.typography.bodySmall,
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

  familyPickerTarget?.let { fam ->
    BitacoraFamilyCodesDialog(
      family = fam,
      onDismiss = { familyPickerTarget = null },
      onSelectCode = { spec ->
        familyPickerTarget = null
        openNewSegmentEditorForCode(spec)
      },
    )
  }

  editorDraft?.let { (draft, isEditing) ->
    val otherEffective = segments
      .filter { it.id != draft.id }
      .sumOf { it.effectiveBillableMinutes }
    val otherDev = segments
      .filter { it.id != draft.id && it.hasDeviation }
      .sumOf { it.rawDurationMinutes }
    BitacoraSegmentEditorDialog(
      initialSegment = draft,
      isEditingExisting = isEditing,
      activeProjects = activeProjects,
      existingOtherEffectiveMinutes = otherEffective,
      existingOtherDeviationMinutes = otherDev,
      isBodegaNoHeLocked = totals.isBodegaNoHeLocked,
      defaultSupervisorName = "",
      onDismiss = { editorDraft = null },
      onSave = { saved ->
        editorDraft = null
        if (saved.wtg.isNotBlank()) defaultWtg = saved.wtg
        if (saved.ot.isNotBlank()) defaultOt = saved.ot
        commitSegmentSave(saved, isEditing)
      },
    )
  }

  if (showTemplatesDialog) {
    BitacoraQuickTemplateDialog(
      initialProject = contextProject,
      initialWtg = defaultWtg,
      initialOt = defaultOt,
      onDismiss = { showTemplatesDialog = false },
      onApplyTemplate = { tpl, w1, o1, w2, o2, desc ->
        showTemplatesDialog = false
        defaultWtg = w1
        defaultOt = o1
        val built = buildTemplateSegments(
          template = tpl,
          projectId = contextProject?.id.orEmpty(),
          projectName = contextProject?.name.orEmpty(),
          wtg1 = w1,
          ot1 = o1,
          wtg2 = w2,
          ot2 = o2,
          repairDescription = desc,
        )
        onSaveSegments(
          activeMember,
          selectedDateKey,
          displayDate,
          monthKey,
          built,
          contextProject,
          "Plantilla ${tpl.title}",
        )
      },
    )
  }

  if (showExitConfirmDialog) {
    var exitTimeStr by remember(showExitConfirmDialog, currentTimeSnapped) {
      mutableStateOf(currentTimeSnapped)
    }
    var appendReturnAndDemob by remember(showExitConfirmDialog, segments) {
      mutableStateOf(false)
    }
    AlertDialog(
      onDismissRequest = { showExitConfirmDialog = false },
      title = { Text("Marcar Salida · ${activeMember.bestLabel()}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Se cerrará tu tramo activo a la hora indicada y se sincronizará tu Salida automáticamente en Asistencia Clásica y Hoja Ingreso.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            OutlinedButton(
              onClick = { exitTimeStr = stepQuarterHour(exitTimeStr, -1) },
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text("-15m")
            }
            OutlinedTextField(
              value = exitTimeStr,
              onValueChange = { exitTimeStr = it },
              label = { Text("Hora de Salida") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedButton(
              onClick = { exitTimeStr = stepQuarterHour(exitTimeStr, 1) },
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Text("+15m")
            }
          }
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { appendReturnAndDemob = !appendReturnAndDemob }
              .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(
              checked = appendReturnAndDemob,
              onCheckedChange = { appendReturnAndDemob = it },
            )
            Spacer(Modifier.width(6.dp))
            Text(
              text = "Agregar tramos de cierre (1010 Traslado + 1900 Desmovilización)",
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val cleanExit = snapHhMmToQuarterHour(normalizeTimeHhMm(exitTimeStr).ifBlank { currentTimeSnapped })
            val nextSegs = if (segments.isEmpty()) {
              val seedStart = snapHhMmToQuarterHour(
                existingClassicDayRecord?.entryTime?.takeIf { it.isNotBlank() } ?: stepQuarterHour(cleanExit, -4),
              )
              listOf(
                BitacoraSegment(
                  id = "seg_close_${System.currentTimeMillis()}",
                  activityCode = "1100",
                  hourType = BitacoraHourType.NORMAL.id,
                  projectId = contextProject?.id.orEmpty(),
                  projectName = contextProject?.name.orEmpty(),
                  costCenter = contextProject?.code?.ifBlank { contextProject.name }.orEmpty(),
                  wtg = defaultWtg,
                  ot = defaultOt,
                  startTime = seedStart,
                  endTime = if ((parseTimeToMinutes(cleanExit) ?: 0) >= (parseTimeToMinutes(seedStart) ?: 0)) cleanExit else seedStart,
                  isActive = false,
                  description = "Jornada completada",
                ),
              )
            } else if (appendReturnAndDemob) {
              val retStart = stepQuarterHour(cleanExit, -4)
              val demobStart = stepQuarterHour(cleanExit, -2)
              val closedPrev = segments.map { seg ->
                if (seg.isActive || seg.endTime.isBlank()) {
                  val e = if ((parseTimeToMinutes(retStart) ?: 0) >= (parseTimeToMinutes(seg.startTime) ?: 0)) retStart else seg.startTime
                  seg.copy(isActive = false, endTime = e)
                } else seg
              }
              val last = closedPrev.lastOrNull()
              closedPrev + listOf(
                BitacoraSegment(
                  id = "seg_ret_${System.currentTimeMillis()}",
                  activityCode = "1010",
                  hourType = BitacoraHourType.NORMAL.id,
                  projectId = contextProject?.id.orEmpty(),
                  projectName = contextProject?.name.orEmpty(),
                  wtg = last?.wtg?.ifBlank { defaultWtg } ?: defaultWtg,
                  ot = last?.ot?.ifBlank { defaultOt } ?: defaultOt,
                  startTime = retStart,
                  endTime = demobStart,
                  isActive = false,
                  description = "Traslado de regreso",
                ),
                BitacoraSegment(
                  id = "seg_end_${System.currentTimeMillis() + 1}",
                  activityCode = "1900",
                  hourType = BitacoraHourType.NORMAL.id,
                  projectId = contextProject?.id.orEmpty(),
                  projectName = contextProject?.name.orEmpty(),
                  wtg = last?.wtg?.ifBlank { defaultWtg } ?: defaultWtg,
                  ot = last?.ot?.ifBlank { defaultOt } ?: defaultOt,
                  startTime = demobStart,
                  endTime = cleanExit,
                  isActive = false,
                  description = "Desmovilización y cierre",
                ),
              )
            } else {
              segments.mapIndexed { idx, seg ->
                if (seg.isActive || seg.endTime.isBlank() || idx == segments.lastIndex) {
                  val e = if ((parseTimeToMinutes(cleanExit) ?: 0) >= (parseTimeToMinutes(seg.startTime) ?: 0)) cleanExit else seg.startTime
                  seg.copy(isActive = false, endTime = e)
                } else seg
              }
            }
            showExitConfirmDialog = false
            onSaveSegments(
              activeMember,
              selectedDateKey,
              displayDate,
              monthKey,
              nextSegs,
              contextProject,
              "Salida marcada $cleanExit",
            )
          },
          colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFDC2626), contentColor = Color.White),
        ) {
          Text("Confirmar Salida")
        }
      },
      dismissButton = {
        TextButton(onClick = { showExitConfirmDialog = false }) {
          Text("Cancelar")
        }
      },
    )
  }
}

private fun shiftIsoDate(dateKey: String, deltaDays: Int): String {
  val cal = parseDateKeyCalendar(dateKey) ?: Calendar.getInstance()
  cal.add(Calendar.DAY_OF_MONTH, deltaDays)
  return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(cal.time)
}

private fun formatHeadlineSpanish(dateKey: String): String {
  val cal = parseDateKeyCalendar(dateKey) ?: return dateKey
  val weekdays = listOf("Domingo", "Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado")
  val months = listOf("ene", "feb", "mar", "abr", "may", "jun", "jul", "ago", "sep", "oct", "nov", "dic")
  val wd = weekdays.getOrElse(cal.get(Calendar.DAY_OF_WEEK) - 1) { "" }
  val day = cal.get(Calendar.DAY_OF_MONTH)
  val mo = months.getOrElse(cal.get(Calendar.MONTH)) { "" }
  return "$wd $day $mo"
}
