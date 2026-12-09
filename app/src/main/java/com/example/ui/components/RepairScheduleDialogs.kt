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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableView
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.Project
import com.example.model.ProjectTask
import com.example.model.TaskStage
import com.example.model.TaskStageWorkDay
import com.example.model.ddMmYyyySortKey
import com.example.model.normalizeDdMmYyyyOrEmpty
import com.example.model.normalizeStageWorkDays
import com.example.model.todayDdMmYyyy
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

  val workDaysMap = remember(stage.stageId) {
    mutableStateMapOf<String, String>().apply {
      normalizeStageWorkDays(stage.workDays).forEach { wd ->
        put(wd.date, wd.note)
      }
    }
  }

  val isSelectedWorked = selectedDate in workDaysMap
  val selectedDayNote = workDaysMap[selectedDate].orEmpty()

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
                  IconButton(
                    onClick = {
                      if (displayMonth == 1) {
                        displayMonth = 12
                        displayYear -= 1
                      } else {
                        displayMonth -= 1
                      }
                    },
                    modifier = Modifier.size(48.dp),
                  ) {
                    Icon(Icons.Rounded.ChevronLeft, contentDescription = "Mes anterior")
                  }
                  Text(
                    text = "${SPANISH_MONTH_NAMES[displayMonth - 1]} $displayYear",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                  )
                  IconButton(
                    onClick = {
                      if (displayMonth == 12) {
                        displayMonth = 1
                        displayYear += 1
                      } else {
                        displayMonth += 1
                      }
                    },
                    modifier = Modifier.size(48.dp),
                  ) {
                    Icon(Icons.Rounded.ChevronRight, contentDescription = "Mes siguiente")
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

            // Logged Work Days Chips
            if (workDaysMap.isNotEmpty()) {
              val sortedEntries = workDaysMap.entries
                .sortedBy { ddMmYyyySortKey(it.key) }
              Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                  text = "Días registrados en calendario (${sortedEntries.size})",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.SemiBold,
                )
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  sortedEntries.forEach { (dateKey, note) ->
                    Surface(
                      shape = RoundedCornerShape(10.dp),
                      color = if (dateKey == selectedDate) {
                        MaterialTheme.colorScheme.primaryContainer
                      } else {
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)
                      },
                      border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                      modifier = Modifier.clickable {
                        selectedDate = dateKey
                        parseDdMmYyyyTriple(dateKey)?.let { (y, m, _) ->
                          displayYear = y
                          displayMonth = m
                        }
                      },
                    ) {
                      Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                      ) {
                        Text(
                          text = if (note.isNotBlank()) "$dateKey · ${note.take(18)}" else dateKey,
                          style = MaterialTheme.typography.labelMedium,
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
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
              onClick = {
                val finalCompletedDate = if (completed) completedDate.ifBlank { todayStr } else ""
                val finalPlannedDate = if (!completed && enablePlannedFuture) plannedDate.ifBlank { selectedDate } else ""
                val finalWorkDays = workDaysMap.entries.map { TaskStageWorkDay(date = it.key, note = it.value) }
                onSave(
                  completed,
                  finalCompletedDate,
                  finalPlannedDate,
                  normalizeStageWorkDays(finalWorkDays),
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
  onGenerate: (includeFutureDates: Boolean) -> Unit,
  onShareFile: (File) -> Unit,
  onSaveFileToDevice: (File) -> Unit,
) {
  var includeFutureDates by remember { mutableStateOf(false) }

  val totalStages = remember(tasks) { tasks.sumOf { it.stages.size } }
  val completedStages = remember(tasks) { tasks.sumOf { t -> t.stages.count { it.completed } } }
  val workedDaysTotal = remember(tasks) {
    tasks.sumOf { t -> t.stages.sumOf { normalizeStageWorkDays(it.workDays).size } }
  }
  val futurePlannedTotal = remember(tasks) {
    tasks.sumOf { t -> t.stages.count { !it.completed && it.plannedDate.isNotBlank() } }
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
                  text = "Contenido del reporte Excel (3 hojas)",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.Bold,
                )
                Text(
                  text = "• Resumen Ejecutivo: KPIs globales, avance por pala y próximos pasos.",
                  style = MaterialTheme.typography.bodySmall,
                )
                Text(
                  text = "• Avance y Cronograma: Procedimiento por procedimiento, fecha cumplida, % avance acumulado hasta ese punto, observaciones y pasos siguientes ($completedStages/$totalStages cumplidas).",
                  style = MaterialTheme.typography.bodySmall,
                )
                Text(
                  text = "• Calendario y Notas: Bitácora cronológica de $workedDaysTotal días trabajados y observaciones diarias.",
                  style = MaterialTheme.typography.bodySmall,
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

            Button(
              onClick = { onGenerate(includeFutureDates) },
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
