package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableView
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.Project
import com.example.model.ProjectTask
import com.example.model.TaskStage
import com.example.model.TaskStageWorkDay
import com.example.model.boundsForRepairDatePercent
import com.example.model.ddMmYyyySortKey
import com.example.model.normalizeDdMmYyyyOrEmpty
import com.example.model.normalizeOptionalPercent
import com.example.model.normalizeStageWorkDays
import com.example.model.todayDdMmYyyy
import com.example.model.validateMonotonicRepairTaskPercents
import java.io.File
import java.util.Calendar
import java.util.Locale

private val SPANISH_MONTH_NAMES = listOf(
  "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
  "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
)

private fun parseDdMmYyyyTriple(raw: String): Triple<Int, Int, Int>? {
  val norm = normalizeDdMmYyyyOrEmpty(raw)
  val parts = norm.split("/")
  if (parts.size != 3) return null
  val d = parts[0].toIntOrNull() ?: return null
  val m = parts[1].toIntOrNull() ?: return null
  val y = parts[2].toIntOrNull() ?: return null
  if (y !in 2000..2100 || m !in 1..12 || d !in 1..31) return null
  return Triple(y, m, d)
}

private fun formatTripleDdMmYyyy(year: Int, month1to12: Int, day: Int): String =
  "%02d/%02d/%04d".format(Locale.US, day, month1to12, year)

private fun formatOptionalPercentInput(value: Double?): String {
  val norm = normalizeOptionalPercent(value) ?: return ""
  return if (norm % 1.0 == 0.0) {
    norm.toInt().toString()
  } else {
    String.format(Locale.US, "%.2f", norm).trimEnd('0').trimEnd('.')
  }
}

private fun parseOptionalPercentInput(raw: String): Double? {
  val clean = raw.trim().replace(',', '.')
  if (clean.isEmpty()) return null
  return normalizeOptionalPercent(clean.toDoubleOrNull())
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepairStageScheduleDialog(
  task: ProjectTask,
  stage: TaskStage,
  onDismiss: () -> Unit,
  onSave: (
    completed: Boolean,
    completedDate: String,
    plannedDate: String,
    workDays: List<TaskStageWorkDay>,
    stageCalibratedPercent: Double?,
  ) -> Unit,
) {
  val todayStr = remember { todayDdMmYyyy() }
  val initialTriple = remember(stage.stageId) {
    parseDdMmYyyyTriple(stage.completedDate)
      ?: normalizeStageWorkDays(stage.workDays).lastOrNull()?.date?.let { parseDdMmYyyyTriple(it) }
      ?: parseDdMmYyyyTriple(stage.plannedDate)
      ?: parseDdMmYyyyTriple(todayStr)
      ?: Triple(2026, 12, 1)
  }

  var displayYear by remember { mutableIntStateOf(initialTriple.first) }
  var displayMonth by remember { mutableIntStateOf(initialTriple.second) } // 1..12
  var selectedDate by remember {
    mutableStateOf(
      formatTripleDdMmYyyy(initialTriple.first, initialTriple.second, initialTriple.third)
    )
  }

  var completed by remember { mutableStateOf(stage.completed) }
  var completedDate by remember { mutableStateOf(normalizeDdMmYyyyOrEmpty(stage.completedDate)) }
  var enablePlannedFuture by remember { mutableStateOf(!stage.completed && stage.plannedDate.isNotBlank()) }
  var plannedDate by remember { mutableStateOf(normalizeDdMmYyyyOrEmpty(stage.plannedDate)) }
  var stageCalibratedText by remember(stage.stageId) {
    mutableStateOf(formatOptionalPercentInput(stage.calibratedPercent))
  }

  val workDaysMap = remember(stage.stageId) {
    mutableStateMapOf<String, String>().apply {
      normalizeStageWorkDays(stage.workDays).forEach { wd ->
        put(wd.date, wd.note)
      }
    }
  }
  val workDaysPercentMap = remember(stage.stageId) {
    mutableStateMapOf<String, String>().apply {
      normalizeStageWorkDays(stage.workDays).forEach { wd ->
        val fmt = formatOptionalPercentInput(wd.calibratedPercent)
        if (fmt.isNotEmpty()) put(wd.date, fmt)
      }
    }
  }

  val isSelectedWorked = selectedDate in workDaysMap
  val selectedDayNote = workDaysMap[selectedDate].orEmpty()
  val selectedDayPercentText = workDaysPercentMap[selectedDate].orEmpty()

  val stageIdx = remember(task.id, stage.stageId) {
    task.stages.indexOfFirst { it.stageId == stage.stageId }.coerceAtLeast(0)
  }
  val candidateWorkDays = normalizeStageWorkDays(
    workDaysMap.entries.map { (dateKey, noteVal) ->
      TaskStageWorkDay(
        date = dateKey,
        note = noteVal,
        calibratedPercent = parseOptionalPercentInput(workDaysPercentMap[dateKey].orEmpty()),
      )
    }
  )
  val candidateStages = task.stages.map { st ->
    if (st.stageId == stage.stageId) {
      st.copy(
        completed = completed,
        completedDate = if (completed) completedDate.ifBlank { todayStr } else "",
        plannedDate = if (!completed && enablePlannedFuture) plannedDate.ifBlank { selectedDate } else "",
        workDays = candidateWorkDays,
        calibratedPercent = parseOptionalPercentInput(stageCalibratedText),
      )
    } else {
      st
    }
  }
  val selectedDateBounds = boundsForRepairDatePercent(
    targetDate = selectedDate,
    targetStageIndex = stageIdx,
    preRepairWorkDays = task.preRepairWorkDays,
    stages = candidateStages,
  )
  val monotonicError = validateMonotonicRepairTaskPercents(
    preRepairWorkDays = task.preRepairWorkDays,
    stages = candidateStages,
  )

  val daysInDisplayMonth = remember(displayYear, displayMonth) {
    val cal = Calendar.getInstance(Locale.US).apply {
      clear()
      set(displayYear, displayMonth - 1, 1)
    }
    cal.getActualMaximum(Calendar.DAY_OF_MONTH)
  }

  // Monday = 0 .. Sunday = 6
  val leadingBlankCells = remember(displayYear, displayMonth) {
    val cal = Calendar.getInstance(Locale.US).apply {
      clear()
      set(displayYear, displayMonth - 1, 1)
    }
    val dow = cal.get(Calendar.DAY_OF_WEEK) // Sun=1, Mon=2..Sat=7
    (dow + 5) % 7
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxWidth()
        .systemBarsPadding()
        .imePadding()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      contentAlignment = Alignment.Center,
    ) {
      val dialogMaxHeight = maxHeight * 0.92f
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 540.dp)
          .heightIn(max = dialogMaxHeight),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          // Header
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.CalendarMonth,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = stage.name,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "${task.title} · Calendario y fechas",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.size(48.dp),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
            }
          }

          HorizontalDivider()

          // Scrollable Body
          Column(
            modifier = Modifier
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            // Completion State & Manual Completion Date
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (completed) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
              },
              border = BorderStroke(
                1.dp,
                if (completed) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
              ),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Procedimiento cumplido",
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                      text = if (completed) {
                        "Cumplido el ${completedDate.ifBlank { todayStr }}"
                      } else {
                        "Aún pendiente de finalizar"
                      },
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Switch(
                    checked = completed,
                    onCheckedChange = { checked ->
                      completed = checked
                      if (checked && completedDate.isBlank()) {
                        completedDate = selectedDate
                      } else if (!checked) {
                        completedDate = ""
                      }
                    },
                    modifier = Modifier.testTag("repair_stage_completed_switch"),
                  )
                }

                if (completed) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    OutlinedButton(
                      onClick = { completedDate = selectedDate },
                      modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("repair_set_completed_selected_day"),
                    ) {
                      Icon(Icons.Rounded.EventAvailable, contentDescription = null, modifier = Modifier.size(16.dp))
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("Usar $selectedDate", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                      onClick = { completedDate = todayStr },
                      modifier = Modifier.height(48.dp),
                    ) {
                      Text("Hoy")
                    }
                  }
                }

                OutlinedTextField(
                  value = stageCalibratedText,
                  onValueChange = { next ->
                    if (next.length <= 8) stageCalibratedText = next
                  },
                  label = { Text("% Calibrado en este procedimiento (opcional, 0-100)") },
                  placeholder = { Text("Ej. 18.5 (vacío = automático)") },
                  supportingText = {
                    Text("Útil para alinear el % de avance acumulado (incluso menor al cálculo matemático).")
                  },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("repair_stage_calibrated_percent_input"),
                )
              }
            }

            // Interactive Month Calendar Grid
            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                      onClick = { if (displayYear > 2000) displayYear -= 1 },
                      modifier = Modifier.size(40.dp),
                    ) {
                      Icon(Icons.Rounded.FastRewind, contentDescription = "Año anterior")
                    }
                    IconButton(
                      onClick = {
                        if (displayMonth == 1) {
                          displayMonth = 12
                          displayYear -= 1
                        } else {
                          displayMonth -= 1
                        }
                      },
                      modifier = Modifier.size(44.dp),
                    ) {
                      Icon(Icons.Rounded.ChevronLeft, contentDescription = "Mes anterior")
                    }
                  }
                  Text(
                    text = "${SPANISH_MONTH_NAMES[displayMonth - 1]} $displayYear",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                  )
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                      onClick = {
                        if (displayMonth == 12) {
                          displayMonth = 1
                          displayYear += 1
                        } else {
                          displayMonth += 1
                        }
                      },
                      modifier = Modifier.size(44.dp),
                    ) {
                      Icon(Icons.Rounded.ChevronRight, contentDescription = "Mes siguiente")
                    }
                    IconButton(
                      onClick = { if (displayYear < 2100) displayYear += 1 },
                      modifier = Modifier.size(40.dp),
                    ) {
                      Icon(Icons.Rounded.FastForward, contentDescription = "Año siguiente")
                    }
                  }
                }

                // Weekday headers
                Row(modifier = Modifier.fillMaxWidth()) {
                  listOf("L", "M", "X", "J", "V", "S", "D").forEach { wd ->
                    Text(
                      text = wd,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      fontWeight = FontWeight.Bold,
                      textAlign = TextAlign.Center,
                      modifier = Modifier.weight(1f),
                    )
                  }
                }

                val totalCells = leadingBlankCells + daysInDisplayMonth
                val rowCount = (totalCells + 6) / 7
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  for (r in 0 until rowCount) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      for (c in 0 until 7) {
                        val cellIdx = r * 7 + c
                        val dayNum = cellIdx - leadingBlankCells + 1
                        if (dayNum < 1 || dayNum > daysInDisplayMonth) {
                          Spacer(modifier = Modifier.weight(1f).height(44.dp))
                        } else {
                          val dateStr = formatTripleDdMmYyyy(displayYear, displayMonth, dayNum)
                          val isSelected = selectedDate == dateStr
                          val isWorked = dateStr in workDaysMap
                          val hasNote = !workDaysMap[dateStr].isNullOrBlank()
                          val isCompDay = completed && completedDate == dateStr
                          val isPlannedDay = !completed && enablePlannedFuture && plannedDate == dateStr
                          val isToday = dateStr == todayStr

                          val cellBg = when {
                            isCompDay -> MaterialTheme.colorScheme.primaryContainer
                            isWorked -> MaterialTheme.colorScheme.secondaryContainer
                            isPlannedDay -> MaterialTheme.colorScheme.tertiaryContainer
                            else -> MaterialTheme.colorScheme.surface
                          }
                          val cellFg = when {
                            isCompDay -> MaterialTheme.colorScheme.onPrimaryContainer
                            isWorked -> MaterialTheme.colorScheme.onSecondaryContainer
                            isPlannedDay -> MaterialTheme.colorScheme.onTertiaryContainer
                            else -> MaterialTheme.colorScheme.onSurface
                          }
                          val borderColor = when {
                            isSelected -> MaterialTheme.colorScheme.primary
                            isToday -> MaterialTheme.colorScheme.outline
                            else -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                          }
                          val borderWidth = if (isSelected) 2.dp else 1.dp

                          Box(
                            modifier = Modifier
                              .weight(1f)
                              .height(44.dp)
                              .clip(RoundedCornerShape(10.dp))
                              .background(cellBg)
                              .border(borderWidth, borderColor, RoundedCornerShape(10.dp))
                              .clickable { selectedDate = dateStr }
                              .testTag("repair_cal_day_${displayMonth}_${dayNum}"),
                            contentAlignment = Alignment.Center,
                          ) {
                            Column(
                              horizontalAlignment = Alignment.CenterHorizontally,
                              verticalArrangement = Arrangement.Center,
                            ) {
                              Text(
                                text = dayNum.toString(),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (isSelected || isCompDay || isWorked) FontWeight.Bold else FontWeight.Medium,
                                color = cellFg,
                              )
                              if (isCompDay || isWorked || isPlannedDay) {
                                Box(
                                  modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(if (hasNote) 6.dp else 4.dp)
                                    .clip(CircleShape)
                                    .background(
                                      when {
                                        isCompDay -> MaterialTheme.colorScheme.primary
                                        isWorked -> MaterialTheme.colorScheme.secondary
                                        else -> MaterialTheme.colorScheme.tertiary
                                      }
                                    ),
                                )
                              }
                            }
                          }
                        }
                      }
                    }
                  }
                }

                // Legend row
                FlowRow(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  CalendarLegendPill(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    label = "Día trabajado",
                  )
                  CalendarLegendPill(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    label = "Cumplido",
                  )
                  CalendarLegendPill(
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    label = "Tentativo futuro",
                  )
                }
              }
            }

            // Selected Day Editor Card
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Día seleccionado: $selectedDate",
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "Marca si se trabajó este procedimiento y agrega observación del día",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Switch(
                    checked = isSelectedWorked,
                    onCheckedChange = { worked ->
                      if (worked) {
                        if (selectedDate !in workDaysMap) {
                          workDaysMap[selectedDate] = ""
                        }
                      } else {
                        workDaysMap.remove(selectedDate)
                        workDaysPercentMap.remove(selectedDate)
                      }
                    },
                    modifier = Modifier.testTag("repair_day_worked_switch"),
                  )
                }

                OutlinedTextField(
                  value = selectedDayNote,
                  onValueChange = { next ->
                    val clamped = next.take(200)
                    if (clamped.isNotEmpty() || selectedDate in workDaysMap) {
                      workDaysMap[selectedDate] = clamped
                    }
                  },
                  label = { Text("Observación del $selectedDate (opcional)") },
                  placeholder = { Text("Ej. Lijado borde de ataque y preparación fibra") },
                  minLines = 2,
                  maxLines = 4,
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("repair_day_note_input"),
                )

                val selectedDayBoundsHint = buildList {
                  selectedDateBounds.minPercent?.let {
                    add("Mín. desde ${selectedDateBounds.minDate}: ${formatOptionalPercentInput(it)}%")
                  }
                  selectedDateBounds.maxPercent?.let {
                    add("Máx. por fecha posterior (${selectedDateBounds.maxDate}): ${formatOptionalPercentInput(it)}%")
                  }
                }.joinToString(" · ").ifBlank {
                  "Regla: no puede ser menor al % de una fecha anterior."
                }
                val selectedDayPctParsed = parseOptionalPercentInput(selectedDayPercentText)
                val selectedDayPctError = selectedDayPctParsed != null && (
                  (selectedDateBounds.minPercent != null && selectedDayPctParsed + 1e-6 < selectedDateBounds.minPercent!!) ||
                    (selectedDateBounds.maxPercent != null && selectedDayPctParsed - 1e-6 > selectedDateBounds.maxPercent!!)
                  )

                OutlinedTextField(
                  value = selectedDayPercentText,
                  onValueChange = { next ->
                    if (next.length <= 8) {
                      if (next.isNotBlank()) {
                        workDaysPercentMap[selectedDate] = next
                        if (selectedDate !in workDaysMap) workDaysMap[selectedDate] = ""
                      } else {
                        workDaysPercentMap.remove(selectedDate)
                      }
                    }
                  },
                  label = { Text("% Calibrado para el $selectedDate (opcional, 0-100)") },
                  placeholder = { Text("Ej. 15.0") },
                  supportingText = { Text(selectedDayBoundsHint) },
                  isError = selectedDayPctError,
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("repair_day_calibrated_percent_input"),
                )

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  OutlinedButton(
                    onClick = {
                      completed = true
                      completedDate = selectedDate
                    },
                    modifier = Modifier
                      .weight(1f)
                      .height(48.dp)
                      .testTag("repair_mark_done_this_day_button"),
                  ) {
                    Text("Cumplido este día", maxLines = 1, overflow = TextOverflow.Ellipsis)
                  }
                  if (!completed && enablePlannedFuture) {
                    OutlinedButton(
                      onClick = { plannedDate = selectedDate },
                      modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("repair_set_planned_this_day_button"),
                    ) {
                      Text("Fijar tentativa", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                  }
                }
              }
            }

            // Logged Work Days List with Direct Per-Date % Editing
            if (workDaysMap.isNotEmpty()) {
              val sortedEntries = workDaysMap.entries
                .sortedBy { ddMmYyyySortKey(it.key) }
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = "Fechas registradas y % por fecha (${sortedEntries.size})",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.SemiBold,
                )
                sortedEntries.forEach { (dateKey, note) ->
                  val rowPctText = workDaysPercentMap[dateKey].orEmpty()
                  val rowPctVal = parseOptionalPercentInput(rowPctText)
                  val rowBounds = boundsForRepairDatePercent(
                    targetDate = dateKey,
                    targetStageIndex = stageIdx,
                    preRepairWorkDays = task.preRepairWorkDays,
                    stages = candidateStages,
                  )
                  val rowHasError = rowPctVal != null && (
                    (rowBounds.minPercent != null && rowPctVal + 1e-6 < rowBounds.minPercent!!) ||
                      (rowBounds.maxPercent != null && rowPctVal - 1e-6 > rowBounds.maxPercent!!)
                    )
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (dateKey == selectedDate) {
                      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                      MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    },
                    border = BorderStroke(
                      1.dp,
                      if (rowHasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Column(
                        modifier = Modifier
                          .weight(1f)
                          .clickable {
                            selectedDate = dateKey
                            parseDdMmYyyyTriple(dateKey)?.let { (y, m, _) ->
                              displayYear = y
                              displayMonth = m
                            }
                          },
                      ) {
                        Text(
                          text = if (completed && completedDate == dateKey) "$dateKey · Cumplido" else dateKey,
                          style = MaterialTheme.typography.labelLarge,
                          fontWeight = FontWeight.Bold,
                        )
                        val minHint = rowBounds.minPercent?.let { "Mín ${formatOptionalPercentInput(it)}%" }
                        val subText = listOfNotNull(
                          note.takeIf { it.isNotBlank() }?.take(28),
                          minHint,
                        ).joinToString(" · ").ifBlank { "Toca para ver en calendario" }
                        Text(
                          text = subText,
                          style = MaterialTheme.typography.bodySmall,
                          color = if (rowHasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                      OutlinedTextField(
                        value = rowPctText,
                        onValueChange = { next ->
                          if (next.length <= 8) {
                            if (next.isNotBlank()) workDaysPercentMap[dateKey] = next
                            else workDaysPercentMap.remove(dateKey)
                          }
                        },
                        label = { Text("%") },
                        placeholder = { Text("0-100") },
                        singleLine = true,
                        isError = rowHasError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                          .width(96.dp)
                          .testTag("repair_date_row_pct_$dateKey"),
                      )
                    }
                  }
                }
              }
            }

            // Optional Future Date Toggle (only relevant if pending or planning ahead)
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = if (enablePlannedFuture && !completed) 0.45f else 0.2f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Fecha tentativa futura (opcional)",
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                      text = if (completed) {
                        "Este procedimiento ya figura como cumplido."
                      } else if (enablePlannedFuture) {
                        "Tentativa asignada: ${plannedDate.ifBlank { selectedDate }} (no confirmada)."
                      } else {
                        "Desactivado: sin fecha futura comprometida."
                      },
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Switch(
                    checked = enablePlannedFuture && !completed,
                    enabled = !completed,
                    onCheckedChange = { checked ->
                      enablePlannedFuture = checked
                      if (checked && plannedDate.isBlank()) {
                        plannedDate = selectedDate
                      } else if (!checked) {
                        plannedDate = ""
                      }
                    },
                    modifier = Modifier.testTag("repair_planned_future_switch"),
                  )
                }
              }
            }
          }

          if (monotonicError != null) {
            Surface(
              color = MaterialTheme.colorScheme.errorContainer,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("repair_schedule_monotonic_error"),
            ) {
              Text(
                text = monotonicError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              )
            }
          }

          HorizontalDivider()

          // Sticky Footer
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(
              onClick = onDismiss,
              modifier = Modifier.height(48.dp),
            ) {
              Text("Cancelar")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
              enabled = monotonicError == null,
              onClick = {
                val finalCompletedDate = if (completed) completedDate.ifBlank { todayStr } else ""
                val finalPlannedDate = if (!completed && enablePlannedFuture) plannedDate.ifBlank { selectedDate } else ""
                onSave(
                  completed,
                  finalCompletedDate,
                  finalPlannedDate,
                  candidateWorkDays,
                  parseOptionalPercentInput(stageCalibratedText),
                )
              },
              modifier = Modifier
                .height(48.dp)
                .testTag("repair_schedule_save_button"),
            ) {
              Text("Guardar cambios")
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RepairPreWorkAndCalibrationDialog(
  task: ProjectTask,
  onDismiss: () -> Unit,
  onSave: (
    preRepairWorkDays: List<TaskStageWorkDay>,
    calibratedProgressPercent: Double?,
  ) -> Unit,
) {
  val todayStr = remember { todayDdMmYyyy() }
  val initialTriple = remember(task.id) {
    normalizeStageWorkDays(task.preRepairWorkDays).firstOrNull()?.date?.let { parseDdMmYyyyTriple(it) }
      ?: task.stages.firstNotNullOfOrNull { st ->
        normalizeStageWorkDays(st.workDays).firstOrNull()?.date?.let { parseDdMmYyyyTriple(it) }
          ?: parseDdMmYyyyTriple(st.completedDate)
      }
      ?: parseDdMmYyyyTriple(todayStr)
      ?: Triple(2026, 12, 1)
  }

  var displayYear by remember { mutableIntStateOf(initialTriple.first) }
  var displayMonth by remember { mutableIntStateOf(initialTriple.second) }
  var selectedDate by remember {
    mutableStateOf(
      formatTripleDdMmYyyy(initialTriple.first, initialTriple.second, initialTriple.third)
    )
  }
  var unitCalibratedText by remember(task.id) {
    mutableStateOf(formatOptionalPercentInput(task.calibratedProgressPercent))
  }

  val preWorkNotesMap = remember(task.id) {
    mutableStateMapOf<String, String>().apply {
      normalizeStageWorkDays(task.preRepairWorkDays).forEach { wd ->
        put(wd.date, wd.note)
      }
    }
  }
  val preWorkPercentMap = remember(task.id) {
    mutableStateMapOf<String, String>().apply {
      normalizeStageWorkDays(task.preRepairWorkDays).forEach { wd ->
        val fmt = formatOptionalPercentInput(wd.calibratedPercent)
        if (fmt.isNotEmpty()) put(wd.date, fmt)
      }
    }
  }

  val isSelectedPreWorked = selectedDate in preWorkNotesMap
  val selectedDayNote = preWorkNotesMap[selectedDate].orEmpty()
  val selectedDayPercentText = preWorkPercentMap[selectedDate].orEmpty()
  val doneCount = task.stages.count { it.completed }
  val candidatePreDays = normalizeStageWorkDays(
    preWorkNotesMap.entries.map { (dk, note) ->
      TaskStageWorkDay(
        date = dk,
        note = note,
        calibratedPercent = parseOptionalPercentInput(preWorkPercentMap[dk].orEmpty()),
      )
    }
  )
  val preSelectedBounds = boundsForRepairDatePercent(
    targetDate = selectedDate,
    targetStageIndex = -1,
    preRepairWorkDays = candidatePreDays,
    stages = task.stages,
  )
  val preMonotonicError = validateMonotonicRepairTaskPercents(
    preRepairWorkDays = candidatePreDays,
    stages = task.stages,
  )

  val daysInDisplayMonth = remember(displayYear, displayMonth) {
    val cal = Calendar.getInstance(Locale.US).apply {
      clear()
      set(displayYear, displayMonth - 1, 1)
    }
    cal.getActualMaximum(Calendar.DAY_OF_MONTH)
  }
  val leadingBlankCells = remember(displayYear, displayMonth) {
    val cal = Calendar.getInstance(Locale.US).apply {
      clear()
      set(displayYear, displayMonth - 1, 1)
    }
    (cal.get(Calendar.DAY_OF_WEEK) + 5) % 7
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxWidth()
        .systemBarsPadding()
        .imePadding()
        .padding(horizontal = 14.dp, vertical = 12.dp),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 540.dp)
          .heightIn(max = maxHeight * 0.92f),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.Tune,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Trabajos previos y calibración %",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = "${task.title} · Solo Platinum / Gold",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.size(48.dp),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
            }
          }

          HorizontalDivider()

          Column(
            modifier = Modifier
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState())
              .padding(horizontal = 18.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = "Calibración de % reportado de ${task.title}",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = "Cálculo automático actual: ${task.progressPercent}% ($doneCount/${task.stages.size} etapas). Puedes ingresar un porcentaje inferior o calibrado para alinearlo con informes enviados por correo y conservar margen.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                  value = unitCalibratedText,
                  onValueChange = { if (it.length <= 8) unitCalibratedText = it },
                  label = { Text("% Calibrado de la unidad (opcional, 0-100)") },
                  placeholder = { Text("Vacío = usar ${task.progressPercent}% automático") },
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("repair_unit_calibrated_percent_input"),
                )
                if (unitCalibratedText.isNotBlank()) {
                  TextButton(
                    onClick = { unitCalibratedText = "" },
                    modifier = Modifier.testTag("repair_unit_clear_calibration_btn"),
                  ) {
                    Text("Restablecer a cálculo automático (${task.progressPercent}%)")
                  }
                }
              }
            }

            Surface(
              shape = RoundedCornerShape(16.dp),
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Text(
                  text = "Trabajos previos a la primera reparación",
                  style = MaterialTheme.typography.titleSmall,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = "Selecciona cualquier fecha anterior (sin restricción) para registrar jornadas previas y observaciones.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                      onClick = { if (displayYear > 2000) displayYear -= 1 },
                      modifier = Modifier.size(40.dp),
                    ) {
                      Icon(Icons.Rounded.FastRewind, contentDescription = "Año anterior")
                    }
                    IconButton(
                      onClick = {
                        if (displayMonth == 1) {
                          displayMonth = 12
                          displayYear -= 1
                        } else {
                          displayMonth -= 1
                        }
                      },
                      modifier = Modifier.size(44.dp),
                    ) {
                      Icon(Icons.Rounded.ChevronLeft, contentDescription = "Mes anterior")
                    }
                  }
                  Text(
                    text = "${SPANISH_MONTH_NAMES[displayMonth - 1]} $displayYear",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                  )
                  Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                      onClick = {
                        if (displayMonth == 12) {
                          displayMonth = 1
                          displayYear += 1
                        } else {
                          displayMonth += 1
                        }
                      },
                      modifier = Modifier.size(44.dp),
                    ) {
                      Icon(Icons.Rounded.ChevronRight, contentDescription = "Mes siguiente")
                    }
                    IconButton(
                      onClick = { if (displayYear < 2100) displayYear += 1 },
                      modifier = Modifier.size(40.dp),
                    ) {
                      Icon(Icons.Rounded.FastForward, contentDescription = "Año siguiente")
                    }
                  }
                }

                Row(modifier = Modifier.fillMaxWidth()) {
                  listOf("L", "M", "X", "J", "V", "S", "D").forEach { wd ->
                    Text(
                      text = wd,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      fontWeight = FontWeight.Bold,
                      textAlign = TextAlign.Center,
                      modifier = Modifier.weight(1f),
                    )
                  }
                }

                val totalCells = leadingBlankCells + daysInDisplayMonth
                val rowCount = (totalCells + 6) / 7
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  for (r in 0 until rowCount) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                      for (c in 0 until 7) {
                        val cellIdx = r * 7 + c
                        val dayNum = cellIdx - leadingBlankCells + 1
                        if (dayNum < 1 || dayNum > daysInDisplayMonth) {
                          Spacer(modifier = Modifier.weight(1f).height(42.dp))
                        } else {
                          val dateStr = formatTripleDdMmYyyy(displayYear, displayMonth, dayNum)
                          val isSelected = selectedDate == dateStr
                          val isPreWorked = dateStr in preWorkNotesMap
                          val hasNote = !preWorkNotesMap[dateStr].isNullOrBlank()
                          Box(
                            modifier = Modifier
                              .weight(1f)
                              .height(42.dp)
                              .clip(RoundedCornerShape(10.dp))
                              .background(
                                if (isPreWorked) MaterialTheme.colorScheme.secondaryContainer
                                else MaterialTheme.colorScheme.surface
                              )
                              .border(
                                width = if (isSelected) 2.dp else 1.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                                shape = RoundedCornerShape(10.dp),
                              )
                              .clickable { selectedDate = dateStr },
                            contentAlignment = Alignment.Center,
                          ) {
                            Column(
                              horizontalAlignment = Alignment.CenterHorizontally,
                              verticalArrangement = Arrangement.Center,
                            ) {
                              Text(
                                text = dayNum.toString(),
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = if (isSelected || isPreWorked) FontWeight.Bold else FontWeight.Medium,
                                color = if (isPreWorked) MaterialTheme.colorScheme.onSecondaryContainer else MaterialTheme.colorScheme.onSurface,
                              )
                              if (isPreWorked) {
                                Box(
                                  modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(if (hasNote) 6.dp else 4.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.secondary),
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

            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Fecha previa: $selectedDate",
                      style = MaterialTheme.typography.titleSmall,
                      fontWeight = FontWeight.Bold,
                    )
                    Text(
                      text = "Activa para registrar trabajos previos a la primera reparación",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Switch(
                    checked = isSelectedPreWorked,
                    onCheckedChange = { checked ->
                      if (checked) {
                        if (selectedDate !in preWorkNotesMap) preWorkNotesMap[selectedDate] = ""
                      } else {
                        preWorkNotesMap.remove(selectedDate)
                        preWorkPercentMap.remove(selectedDate)
                      }
                    },
                    modifier = Modifier.testTag("pre_repair_day_worked_switch"),
                  )
                }

                OutlinedTextField(
                  value = selectedDayNote,
                  onValueChange = { next ->
                    val clamped = next.take(200)
                    if (clamped.isNotEmpty() || selectedDate in preWorkNotesMap) {
                      preWorkNotesMap[selectedDate] = clamped
                    }
                  },
                  label = { Text("Observación de trabajos previos ($selectedDate)") },
                  placeholder = { Text("Ej. Inspección inicial, limpieza de zona y acceso") },
                  minLines = 2,
                  maxLines = 4,
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pre_repair_day_note_input"),
                )

                val preBoundsHint = buildList {
                  preSelectedBounds.minPercent?.let {
                    add("Mín. desde ${preSelectedBounds.minDate}: ${formatOptionalPercentInput(it)}%")
                  }
                  preSelectedBounds.maxPercent?.let {
                    add("Máx. por fecha posterior (${preSelectedBounds.maxDate}): ${formatOptionalPercentInput(it)}%")
                  }
                }.joinToString(" · ").ifBlank {
                  "Regla: no puede ser menor al % de una fecha anterior."
                }
                val preDayPctParsed = parseOptionalPercentInput(selectedDayPercentText)
                val preDayPctError = preDayPctParsed != null && (
                  (preSelectedBounds.minPercent != null && preDayPctParsed + 1e-6 < preSelectedBounds.minPercent!!) ||
                    (preSelectedBounds.maxPercent != null && preDayPctParsed - 1e-6 > preSelectedBounds.maxPercent!!)
                  )

                OutlinedTextField(
                  value = selectedDayPercentText,
                  onValueChange = { next ->
                    if (next.length <= 8) {
                      if (next.isNotBlank()) {
                        preWorkPercentMap[selectedDate] = next
                        if (selectedDate !in preWorkNotesMap) preWorkNotesMap[selectedDate] = ""
                      } else {
                        preWorkPercentMap.remove(selectedDate)
                      }
                    }
                  },
                  label = { Text("% Calibrado en esta fecha previa (opcional, 0-100)") },
                  placeholder = { Text("Ej. 5.0") },
                  supportingText = { Text(preBoundsHint) },
                  isError = preDayPctError,
                  singleLine = true,
                  keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pre_repair_day_percent_input"),
                )
              }
            }

            if (preWorkNotesMap.isNotEmpty()) {
              val sortedPre = preWorkNotesMap.entries.sortedBy { ddMmYyyySortKey(it.key) }
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = "Trabajos previos registrados y % (${sortedPre.size})",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.SemiBold,
                )
                sortedPre.forEach { (dk, note) ->
                  val rowPctText = preWorkPercentMap[dk].orEmpty()
                  val rowPctVal = parseOptionalPercentInput(rowPctText)
                  val rowBounds = boundsForRepairDatePercent(
                    targetDate = dk,
                    targetStageIndex = -1,
                    preRepairWorkDays = candidatePreDays,
                    stages = task.stages,
                  )
                  val rowHasError = rowPctVal != null && (
                    (rowBounds.minPercent != null && rowPctVal + 1e-6 < rowBounds.minPercent!!) ||
                      (rowBounds.maxPercent != null && rowPctVal - 1e-6 > rowBounds.maxPercent!!)
                    )
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (dk == selectedDate) {
                      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    } else {
                      MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
                    },
                    border = BorderStroke(
                      1.dp,
                      if (rowHasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outlineVariant,
                    ),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Column(
                        modifier = Modifier
                          .weight(1f)
                          .clickable {
                            selectedDate = dk
                            parseDdMmYyyyTriple(dk)?.let { (y, m, _) ->
                              displayYear = y
                              displayMonth = m
                            }
                          },
                      ) {
                        Text(
                          text = dk,
                          style = MaterialTheme.typography.labelLarge,
                          fontWeight = FontWeight.Bold,
                        )
                        val minHint = rowBounds.minPercent?.let { "Mín ${formatOptionalPercentInput(it)}%" }
                        val subText = listOfNotNull(
                          note.takeIf { it.isNotBlank() }?.take(28),
                          minHint,
                        ).joinToString(" · ").ifBlank { "Toca para ver en calendario" }
                        Text(
                          text = subText,
                          style = MaterialTheme.typography.bodySmall,
                          color = if (rowHasError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                      OutlinedTextField(
                        value = rowPctText,
                        onValueChange = { next ->
                          if (next.length <= 8) {
                            if (next.isNotBlank()) preWorkPercentMap[dk] = next
                            else preWorkPercentMap.remove(dk)
                          }
                        },
                        label = { Text("%") },
                        placeholder = { Text("0-100") },
                        singleLine = true,
                        isError = rowHasError,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                          .width(96.dp)
                          .testTag("pre_repair_date_row_pct_$dk"),
                      )
                    }
                  }
                }
              }
            }
          }

          if (preMonotonicError != null) {
            Surface(
              color = MaterialTheme.colorScheme.errorContainer,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .testTag("pre_repair_monotonic_error"),
            ) {
              Text(
                text = preMonotonicError,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
              )
            }
          }

          HorizontalDivider()

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            TextButton(
              onClick = onDismiss,
              modifier = Modifier.height(48.dp),
            ) {
              Text("Cancelar")
            }
            Spacer(modifier = Modifier.width(8.dp))
            Button(
              enabled = preMonotonicError == null,
              onClick = {
                onSave(
                  candidatePreDays,
                  parseOptionalPercentInput(unitCalibratedText),
                )
              },
              modifier = Modifier
                .height(48.dp)
                .testTag("pre_repair_calibration_save_button"),
            ) {
              Text("Guardar calibración")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun CalendarLegendPill(
  color: androidx.compose.ui.graphics.Color,
  label: String,
) {
  Row(
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(5.dp),
  ) {
    Box(
      modifier = Modifier
        .size(12.dp)
        .clip(RoundedCornerShape(3.dp))
        .background(color)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(3.dp)),
    )
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
  }
}

@Composable
fun RepairProgressExcelDialog(
  project: Project,
  tasks: List<ProjectTask>,
  generatedFile: File?,
  onDismiss: () -> Unit,
  onGenerate: (
    includeFutureDates: Boolean,
    includeNextSteps: Boolean,
    includeGanttSheet: Boolean,
    includeCalendarSheet: Boolean,
    includePreRepair: Boolean,
    includeObservations: Boolean,
  ) -> Unit,
  onShareFile: (File) -> Unit,
  onSaveFileToDevice: (File) -> Unit,
) {
  var includeFutureDates by remember { mutableStateOf(false) }
  var includeNextSteps by remember { mutableStateOf(true) }
  var includeGanttSheet by remember { mutableStateOf(true) }
  var includeCalendarSheet by remember { mutableStateOf(true) }
  var includePreRepair by remember { mutableStateOf(true) }
  var includeObservations by remember { mutableStateOf(true) }

  val totalStages = remember(tasks) { tasks.sumOf { it.stages.size } }
  val completedStages = remember(tasks) { tasks.sumOf { t -> t.stages.count { it.completed } } }
  val preWorkDaysTotal = remember(tasks) {
    tasks.sumOf { normalizeStageWorkDays(it.preRepairWorkDays).size }
  }
  val workedDaysTotal = remember(tasks) {
    tasks.sumOf { t ->
      normalizeStageWorkDays(t.preRepairWorkDays).size +
        t.stages.sumOf { normalizeStageWorkDays(it.workDays).size }
    }
  }
  val futurePlannedTotal = remember(tasks) {
    tasks.sumOf { t -> t.stages.count { !it.completed && it.plannedDate.isNotBlank() } }
  }
  val activeSheetCount = 1 + (if (includeGanttSheet) 1 else 0) + (if (includeCalendarSheet) 1 else 0)

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false),
  ) {
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxWidth()
        .systemBarsPadding()
        .imePadding()
        .padding(horizontal = 16.dp, vertical = 14.dp),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 500.dp)
          .heightIn(max = maxHeight * 0.9f),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 20.dp, end = 12.dp, top = 16.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(
              imageVector = Icons.Rounded.TableView,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Excel de Avance · Reparación",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
              )
              Text(
                text = project.name,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.size(48.dp),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
            }
          }

          HorizontalDivider()

          Column(
            modifier = Modifier
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState())
              .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(14.dp),
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = "Estructura del libro Excel ($activeSheetCount ${if (activeSheetCount == 1) "hoja" else "hojas"})",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = "• Checklist (Fija): Matriz comparativa (procedimientos en filas × palas en columnas), avance acumulado a la fecha y porcentaje oficial ($completedStages/$totalStages cumplidas).",
                  style = MaterialTheme.typography.bodySmall,
                )
                if (includeGanttSheet) {
                  Text(
                    text = "• Cronograma Gantt (Opcional): Diagrama temporal por fechas con trabajos previos, días trabajados y cierres.",
                    style = MaterialTheme.typography.bodySmall,
                  )
                }
                if (includeCalendarSheet) {
                  Text(
                    text = "• Bitácora Diaria (Opcional): Registro cronológico de $workedDaysTotal días en calendario y observaciones.",
                    style = MaterialTheme.typography.bodySmall,
                  )
                }
              }
            }

            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (includeGanttSheet) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
              },
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Incluir hoja Cronograma Gantt",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = "Agrega una pestaña con barras de fechas y secuencia por procedimiento.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                  checked = includeGanttSheet,
                  onCheckedChange = { includeGanttSheet = it },
                  modifier = Modifier.testTag("repair_excel_gantt_switch"),
                )
              }
            }

            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (includeCalendarSheet) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
              },
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Incluir hoja Bitácora Diaria",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = "Agrega la pestaña cronológica día por día con trabajos previos y notas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                  checked = includeCalendarSheet,
                  onCheckedChange = { includeCalendarSheet = it },
                  modifier = Modifier.testTag("repair_excel_calendar_switch"),
                )
              }
            }

            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (includeNextSteps) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
              },
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Incluir procedimientos siguientes",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = if (includeNextSteps) {
                      "Incluye procedimientos pendientes/siguientes en Checklist y Gantt."
                    } else {
                      "Muestra solo trabajos previos, procedimientos cumplidos y en curso."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                  checked = includeNextSteps,
                  onCheckedChange = { includeNextSteps = it },
                  modifier = Modifier.testTag("repair_excel_next_steps_switch"),
                )
              }
            }

            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (includeFutureDates) {
                MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.4f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
              },
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Incluir fechas tentativas de procedimientos futuros",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = if (futurePlannedTotal > 0) {
                      "Hay $futurePlannedTotal procedimientos futuros con fecha tentativa. Actívalo solo si deseas mostrar proyección."
                    } else {
                      "Opcional: muestra las fechas tentativas asignadas a procedimientos pendientes."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                  checked = includeFutureDates,
                  onCheckedChange = { includeFutureDates = it },
                  modifier = Modifier.testTag("repair_excel_future_dates_switch"),
                )
              }
            }

            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (includePreRepair) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
              },
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Incluir trabajos previos a la reparación",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = if (preWorkDaysTotal > 0) {
                      "Hay $preWorkDaysTotal días previos registrados. Opcional en Checklist, Gantt y Bitácora."
                    } else {
                      "Opcional: incluye actividades previas a la primera reparación."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                  checked = includePreRepair,
                  onCheckedChange = { includePreRepair = it },
                  modifier = Modifier.testTag("repair_excel_prerepair_switch"),
                )
              }
            }

            Surface(
              shape = RoundedCornerShape(14.dp),
              color = if (includeObservations) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f)
              } else {
                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
              },
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Incluir observaciones",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                  )
                  Text(
                    text = "Opcional: muestra la columna de observaciones y notas en las hojas seleccionadas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Switch(
                  checked = includeObservations,
                  onCheckedChange = { includeObservations = it },
                  modifier = Modifier.testTag("repair_excel_observations_switch"),
                )
              }
            }

            Button(
              onClick = {
                onGenerate(
                  includeFutureDates,
                  includeNextSteps,
                  includeGanttSheet,
                  includeCalendarSheet,
                  includePreRepair,
                  includeObservations,
                )
              },
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("generate_repair_excel_button"),
            ) {
              Icon(Icons.Rounded.TableView, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text(if (generatedFile == null) "Generar Excel de Avance" else "Regenerar Excel")
            }

            if (generatedFile != null) {
              HorizontalDivider()
              Text(
                text = "Archivo listo: ${generatedFile.name}",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
              )
              Button(
                onClick = { onShareFile(generatedFile) },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .testTag("share_repair_excel_button"),
              ) {
                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Compartir / Abrir en Excel")
              }
              OutlinedButton(
                onClick = { onSaveFileToDevice(generatedFile) },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .testTag("save_repair_excel_device_button"),
              ) {
                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Guardar en dispositivo")
              }
            }
          }

          HorizontalDivider()

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.End,
          ) {
            TextButton(
              onClick = onDismiss,
              modifier = Modifier.height(48.dp),
            ) {
              Text("Cerrar")
            }
          }
        }
      }
    }
  }
}
