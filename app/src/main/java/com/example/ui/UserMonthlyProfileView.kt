package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.AttendanceModality
import com.example.model.AttendanceWorkType
import com.example.model.CalendarDayCategory
import com.example.model.CalendarDayEntry
import com.example.model.Project
import com.example.model.UserMonthlyProfileStats
import com.example.model.WorkerProfile
import com.example.model.formatDurationMinutes
import com.example.model.formatHoursDecimal
import com.example.model.formatLunchWindow
import com.example.model.formatRecordLocationSummary
import com.example.model.resolveProfileDisplayName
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
import com.example.ui.theme.HoistBgDark
import com.example.ui.theme.HoistBgLight
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.OficinaAccentDark
import com.example.ui.theme.OficinaAccentLight
import com.example.ui.theme.OficinaBgDark
import com.example.ui.theme.OficinaBgLight
import com.example.ui.theme.RepairBgDark
import com.example.ui.theme.RepairBgLight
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
import java.util.Date
import java.util.Locale

@Composable
fun UserMonthlyProfileDialog(
  stats: UserMonthlyProfileStats,
  monthTitle: String,
  onPrevMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onDismiss: () -> Unit,
  workerProfiles: List<WorkerProfile> = emptyList(),
  projects: List<Project> = emptyList(),
) {
  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxWidth()
        .systemBarsPadding()
        .imePadding()
        .padding(horizontal = 10.dp, vertical = 10.dp),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 580.dp)
          .heightIn(max = maxHeight),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Ficha Laboral · ${stats.displayName}",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              if (stats.memberKey.contains("@")) {
                Text(
                  text = stats.memberKey,
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier
                .size(48.dp)
                .testTag("close_user_profile_dialog"),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = "Cerrar ficha")
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          Column(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState())
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            UserMonthlyProfileContent(
              stats = stats,
              monthTitle = monthTitle,
              onPrevMonth = onPrevMonth,
              onNextMonth = onNextMonth,
              showMonthHeader = true,
              workerProfiles = workerProfiles,
              projects = projects,
            )
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.End,
          ) {
            TextButton(onClick = onDismiss) {
              Text("Cerrar")
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun UserMonthlyProfileContent(
  stats: UserMonthlyProfileStats,
  monthTitle: String,
  onPrevMonth: () -> Unit,
  onNextMonth: () -> Unit,
  showMonthHeader: Boolean = true,
  workerProfiles: List<WorkerProfile> = emptyList(),
  projects: List<Project> = emptyList(),
) {
  val isDark = LocalIsDarkTheme.current
  val projColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val projBg = if (isDark) RepairBgDark else RepairBgLight
  val oficinaColor = if (isDark) OficinaAccentDark else OficinaAccentLight
  val oficinaBg = if (isDark) OficinaBgDark else OficinaBgLight
  val bodColor = if (isDark) BodegaAccentDark else BodegaAccentLight
  val bodBg = if (isDark) BodegaBgDark else BodegaBgLight
  val viajeColor = if (isDark) ViajeAccentDark else ViajeAccentLight
  val viajeBg = if (isDark) ViajeBgDark else ViajeBgLight
  val cursoColor = if (isDark) CursoAccentDark else CursoAccentLight
  val cursoBg = if (isDark) CursoBgDark else CursoBgLight
  val congresoColor = if (isDark) CongresoAccentDark else CongresoAccentLight
  val congresoBg = if (isDark) CongresoBgDark else CongresoBgLight
  val standbyColor = if (isDark) StandbyAccentDark else StandbyAccentLight
  val standbyBg = if (isDark) StandbyBgDark else StandbyBgLight
  val work100Color = if (isDark) SafetyAmberDark else SafetyAmber
  val work100Bg = if (isDark) HoistBgDark else HoistBgLight
  val casaColor = if (isDark) CasaAccentDark else CasaAccentLight
  val casaBg = if (isDark) CasaBgDark else CasaBgLight
  val oficinaDaysCount = remember(stats.calendarDays) {
    stats.calendarDays.count { it.category == CalendarDayCategory.OFICINA }
  }

  var selectedDay by remember(stats.monthKey, stats.memberKey) { mutableStateOf<CalendarDayEntry?>(null) }

  Column(
    modifier = Modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    if (showMonthHeader) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        IconButton(
          onClick = onPrevMonth,
          modifier = Modifier
            .size(48.dp)
            .testTag("profile_prev_month"),
        ) {
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Mes anterior")
        }
        Text(
          text = monthTitle,
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
        IconButton(
          onClick = onNextMonth,
          modifier = Modifier
            .size(48.dp)
            .testTag("profile_next_month"),
        ) {
          Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Mes siguiente")
        }
      }
    }

    // Monthly Hour Totals (clearly shown in hours)
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      ProfileStatBox(
        label = "Total mes",
        primary = formatDurationMinutes(stats.totalMinutes),
        secondary = formatHoursDecimal(stats.totalMinutes),
        accent = projColor,
        container = projBg.copy(alpha = 0.45f),
        modifier = Modifier.weight(1f),
      )
      ProfileStatBox(
        label = "Normales",
        primary = formatDurationMinutes(stats.normalMinutes),
        secondary = formatHoursDecimal(stats.normalMinutes),
        accent = MaterialTheme.colorScheme.onSurface,
        container = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        modifier = Modifier.weight(1f),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      ProfileStatBox(
        label = "Extra 50% (h)",
        primary = formatDurationMinutes(stats.overtime50Minutes),
        secondary = formatHoursDecimal(stats.overtime50Minutes),
        accent = work100Color,
        container = work100Bg.copy(alpha = 0.4f),
        modifier = Modifier.weight(1f),
      )
      ProfileStatBox(
        label = "Extra 100% (h)",
        primary = formatDurationMinutes(stats.overtime100Minutes),
        secondary = formatHoursDecimal(stats.overtime100Minutes),
        accent = MaterialTheme.colorScheme.tertiary,
        container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
        modifier = Modifier.weight(1f),
      )
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      ProfileStatBox(
        label = "Standby (h)",
        primary = formatDurationMinutes(stats.standbyMinutes),
        secondary = formatHoursDecimal(stats.standbyMinutes),
        accent = standbyColor,
        container = standbyBg.copy(alpha = 0.6f),
        modifier = Modifier.weight(1f),
      )
      ProfileStatBox(
        label = "Días en casa",
        primary = "${stats.casaDaysCount} d",
        secondary = "Cód. 001",
        accent = casaColor,
        container = casaBg.copy(alpha = 0.7f),
        modifier = Modifier.weight(1f),
      )
    }

    // Day distribution chips
    FlowRow(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      DayDistributionPill(
        icon = Icons.Rounded.WorkOutline,
        label = "Proyecto: ${stats.projectDaysCount} d",
        accent = projColor,
        container = projBg.copy(alpha = 0.65f),
      )
      if (oficinaDaysCount > 0) {
        DayDistributionPill(
          icon = Icons.Rounded.WorkOutline,
          label = "Oficina 005: $oficinaDaysCount d",
          accent = oficinaColor,
          container = oficinaBg.copy(alpha = 0.75f),
        )
      }
      DayDistributionPill(
        icon = Icons.Rounded.Warehouse,
        label = "Bodega 002: ${stats.bodegaDaysCount} d",
        accent = bodColor,
        container = bodBg.copy(alpha = 0.65f),
      )
      if (stats.viajeDaysCount > 0) {
        DayDistributionPill(
          icon = Icons.Rounded.WorkOutline,
          label = "Viaje 003: ${stats.viajeDaysCount} d",
          accent = viajeColor,
          container = viajeBg.copy(alpha = 0.8f),
        )
      }
      if (stats.cursoDaysCount > 0) {
        DayDistributionPill(
          icon = Icons.Rounded.WorkOutline,
          label = "Curso 004: ${stats.cursoDaysCount} d",
          accent = cursoColor,
          container = cursoBg.copy(alpha = 0.8f),
        )
      }
      if (stats.congresoDaysCount > 0) {
        DayDistributionPill(
          icon = Icons.Rounded.WorkOutline,
          label = "Congreso 006: ${stats.congresoDaysCount} d",
          accent = congresoColor,
          container = congresoBg.copy(alpha = 0.8f),
        )
      }
      DayDistributionPill(
        icon = Icons.Rounded.Home,
        label = "Casa 001: ${stats.casaDaysCount} d",
        accent = casaColor,
        container = casaBg.copy(alpha = 0.8f),
      )
      if (stats.extra100DaysCount > 0) {
        DayDistributionPill(
          icon = Icons.Rounded.WorkOutline,
          label = "Días 100%: ${stats.extra100DaysCount} d",
          accent = work100Color,
          container = work100Bg.copy(alpha = 0.7f),
        )
      }
    }

    // Color-coded Monthly Calendar
    Card(
      modifier = Modifier.fillMaxWidth(),
      shape = RoundedCornerShape(16.dp),
      colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Calendario del mes (toca un día para ver detalle)",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        )

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          CalendarLegendDot("Proyecto", projBg, projColor)
          CalendarLegendDot("Oficina", oficinaBg, oficinaColor)
          CalendarLegendDot("Bodega", bodBg, bodColor)
          CalendarLegendDot("Viaje", viajeBg, viajeColor)
          CalendarLegendDot("Curso", cursoBg, cursoColor)
          CalendarLegendDot("Congreso", congresoBg, congresoColor)
          CalendarLegendDot("Standby", standbyBg, standbyColor)
          CalendarLegendDot("100% Extra", work100Bg, work100Color)
          CalendarLegendDot("Casa", casaBg, casaColor)
        }

        // Day-of-week header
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

        val firstDow = stats.calendarDays.firstOrNull()?.dayOfWeekMondayFirst ?: 1
        val leadingEmpty = List(firstDow - 1) { null as CalendarDayEntry? }
        val rawCells = leadingEmpty + stats.calendarDays
        val trailingEmpty = (7 - (rawCells.size % 7)) % 7
        val gridCells = rawCells + List(trailingEmpty) { null }

        gridCells.chunked(7).forEach { week ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            week.forEach { day ->
              if (day == null) {
                Spacer(modifier = Modifier.weight(1f).height(46.dp))
              } else {
                val (bg, fg) = when (day.category) {
                  CalendarDayCategory.PROJECT -> projBg to projColor
                  CalendarDayCategory.OFICINA -> oficinaBg to oficinaColor
                  CalendarDayCategory.BODEGA -> bodBg to bodColor
                  CalendarDayCategory.VIAJE -> viajeBg to viajeColor
                  CalendarDayCategory.CURSO -> cursoBg to cursoColor
                  CalendarDayCategory.CONGRESO -> congresoBg to congresoColor
                  CalendarDayCategory.STANDBY -> standbyBg to standbyColor
                  CalendarDayCategory.WORK_100 -> work100Bg to work100Color
                  CalendarDayCategory.CASA -> casaBg to casaColor
                  CalendarDayCategory.FUTURE -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.25f) to MaterialTheme.colorScheme.onSurfaceVariant
                }
                val isSelected = selectedDay?.dateKey == day.dateKey
                Surface(
                  modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .clickable { selectedDay = if (isSelected) null else day }
                    .testTag("calendar_day_${day.dateKey}"),
                  shape = RoundedCornerShape(10.dp),
                  color = bg,
                  border = BorderStroke(
                    width = if (isSelected) 2.dp else 0.75.dp,
                    color = if (isSelected) MaterialTheme.colorScheme.primary else fg.copy(alpha = 0.35f),
                  ),
                ) {
                  Column(
                    modifier = Modifier.padding(2.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                  ) {
                    Text(
                      text = day.dayOfMonth.toString(),
                      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                      color = fg,
                    )
                    if (day.totalMinutes > 0) {
                      Text(
                        text = String.format(Locale.US, "%.1fh", day.totalMinutes / 60.0),
                        style = MonoMetricStyle.copy(fontSize = 9.sp, color = fg),
                        maxLines = 1,
                      )
                    } else if (day.category == CalendarDayCategory.CASA) {
                      Text(
                        text = "Casa",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                        color = fg,
                        maxLines = 1,
                      )
                    }
                  }
                }
              }
            }
          }
        }

        selectedDay?.let { day ->
          SelectedCalendarDayDetail(
            day = day,
            workerProfiles = workerProfiles,
            projects = projects,
          )
        }
      }
    }

    // Weekly Breakdown Table
    if (stats.weeklyBreakdown.isNotEmpty()) {
      Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "Horas trabajadas por semana",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
          stats.weeklyBreakdown.forEach { wk ->
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              shape = RoundedCornerShape(10.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Text(
                    text = wk.weekLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                  )
                  Text(
                    text = "${formatDurationMinutes(wk.totalMinutes)} (${formatHoursDecimal(wk.totalMinutes)})",
                    style = MonoMetricStyle.copy(fontSize = 12.sp, color = projColor),
                  )
                }
                Text(
                  text = "Proy: ${wk.projectDays} d · Bod: ${wk.bodegaDays} d · Casa: ${wk.casaDays} d · Norm: ${formatHoursDecimal(wk.normalMinutes)} · 50%: ${formatHoursDecimal(wk.overtime50Minutes)} · 100%: ${formatHoursDecimal(wk.overtime100Minutes)} · Standby: ${formatHoursDecimal(wk.standbyMinutes)}",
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

@Composable
private fun SelectedCalendarDayDetail(
  day: CalendarDayEntry,
  workerProfiles: List<WorkerProfile> = emptyList(),
  projects: List<Project> = emptyList(),
) {
  val auditFmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US) }
  Surface(
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
    shape = RoundedCornerShape(12.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${day.displayDate} · ${day.category.label}",
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
        )
        Text(
          text = if (day.totalMinutes > 0) formatHoursDecimal(day.totalMinutes) else "0.00 h",
          style = MonoMetricStyle.copy(fontSize = 12.sp, color = MaterialTheme.colorScheme.primary),
        )
      }
      if (day.records.isEmpty()) {
        Text(
          text = if (day.category == CalendarDayCategory.FUTURE) "Día futuro sin marcación aún." else "Día en casa sin ingreso.",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        val projectsById = remember(projects) { projects.associateBy { it.id } }
        day.records.forEach { rec ->
          val locSummary = formatRecordLocationSummary(rec)
          val code = rec.resolvedCode(projectsById)
          val placeLabel = rec.resolvedPlaceName(projectsById)
          val place = if (code.isNotBlank()) "[$code] $placeLabel" else placeLabel
          val marker = if (rec.markedByEmail.equals("sistema", ignoreCase = true)) {
            rec.markedByName.ifBlank { "Automático (sin ingreso)" }
          } else if (rec.markedByEmail.isNotBlank() || rec.markedByName.isNotBlank()) {
            resolveProfileDisplayName(
              email = rec.markedByEmail,
              fallbackName = rec.markedByName,
              workerProfiles = workerProfiles,
              projects = projects,
            )
          } else {
            ""
          }
          val timeStamp = rec.resolvedMarkedAtMillis.takeIf { it > 0L }?.let { auditFmt.format(Date(it)) }
          val lunchSegment = if (rec.lunchTime.isNotBlank() && rec.resolvedWorkType != AttendanceWorkType.CASA) {
            " · Almuerzo ${formatLunchWindow(rec.lunchTime)}"
          } else {
            ""
          }
          val modalitySegment = if (rec.resolvedModality == AttendanceModality.STANDBY && rec.resolvedWorkType == AttendanceWorkType.PROYECTO) {
            " [Standby]"
          } else {
            ""
          }
          Text(
            text = if (rec.resolvedWorkType == AttendanceWorkType.CASA) {
              "$place · ${rec.note.ifBlank { "Sin marca de ingreso" }}"
            } else {
              "$place$modalitySegment · ${rec.entryTime.ifBlank { "—" }} a ${rec.exitTime.ifBlank { "—" }}$lunchSegment"
            },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          )
          if (marker.isNotBlank() || timeStamp != null) {
            Text(
              text = buildString {
                if (marker.isNotBlank()) append("Registrado por $marker")
                if (timeStamp != null) {
                  if (isNotEmpty()) append(" · ")
                  append(timeStamp)
                }
              },
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          if (locSummary.isNotBlank()) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.LocationOn,
                contentDescription = null,
                modifier = Modifier.size(13.dp),
                tint = MaterialTheme.colorScheme.primary,
              )
              Text(
                text = locSummary,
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

@Composable
private fun ProfileStatBox(
  label: String,
  primary: String,
  secondary: String,
  accent: Color,
  container: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    color = container,
    shape = RoundedCornerShape(12.dp),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      Text(
        text = primary,
        style = MonoMetricStyle.copy(fontSize = 15.sp, color = accent),
        maxLines = 1,
      )
      Text(
        text = secondary,
        style = MonoMetricStyle.copy(fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant),
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun DayDistributionPill(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  accent: Color,
  container: Color,
) {
  Surface(
    color = container,
    shape = RoundedCornerShape(10.dp),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
        color = accent,
      )
    }
  }
}

@Composable
private fun CalendarLegendDot(
  label: String,
  bg: Color,
  accent: Color,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    Surface(
      modifier = Modifier.size(12.dp),
      shape = CircleShape,
      color = bg,
      border = BorderStroke(1.dp, accent),
    ) {}
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}
