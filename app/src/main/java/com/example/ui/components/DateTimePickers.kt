package com.example.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualDatePickerDialog(
  title: String,
  initialDateDdMmYyyy: String?,
  onDismiss: () -> Unit,
  onConfirmDdMmYyyy: (String) -> Unit,
) {
  val initialUtcMillis = remember(initialDateDdMmYyyy) {
    parseDdMmYyyyToUtcMillis(initialDateDdMmYyyy) ?: todayUtcMillis()
  }
  val state = rememberDatePickerState(initialSelectedDateMillis = initialUtcMillis)

  DatePickerDialog(
    onDismissRequest = onDismiss,
    confirmButton = {
      TextButton(
        onClick = {
          val millis = state.selectedDateMillis ?: initialUtcMillis
          onConfirmDdMmYyyy(formatUtcMillisToDdMmYyyy(millis))
        },
      ) {
        Text("Guardar fecha")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  ) {
    DatePicker(
      state = state,
      title = {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
        )
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualDateMillisPickerDialog(
  title: String,
  initialUtcMillis: Long?,
  onDismiss: () -> Unit,
  onConfirmUtcMillis: (Long) -> Unit,
) {
  val fallbackMillis = remember(initialUtcMillis) { initialUtcMillis ?: todayUtcMillis() }
  val state = rememberDatePickerState(initialSelectedDateMillis = fallbackMillis)

  DatePickerDialog(
    onDismissRequest = onDismiss,
    confirmButton = {
      TextButton(
        onClick = {
          onConfirmUtcMillis(state.selectedDateMillis ?: fallbackMillis)
        },
      ) {
        Text("Seleccionar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  ) {
    DatePicker(
      state = state,
      title = {
        Text(
          text = title,
          style = MaterialTheme.typography.titleMedium,
          modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp),
        )
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ManualTimePickerDialog(
  title: String,
  initialTimeHhMm: String?,
  onDismiss: () -> Unit,
  onConfirmHhMm: (String) -> Unit,
) {
  val (initHour, initMinute) = remember(initialTimeHhMm) {
    val parts = initialTimeHhMm?.trim()?.split(":")
    val parsedH = parts?.getOrNull(0)?.toIntOrNull()?.takeIf { it in 0..23 }
    val parsedM = parts?.getOrNull(1)?.toIntOrNull()?.takeIf { it in 0..59 }
    if (parsedH != null && parsedM != null) {
      parsedH to parsedM
    } else {
      val now = Calendar.getInstance()
      now.get(Calendar.HOUR_OF_DAY) to now.get(Calendar.MINUTE)
    }
  }

  val timeState = rememberTimePickerState(
    initialHour = initHour,
    initialMinute = initMinute,
    is24Hour = true,
  )
  var useKeyboardInput by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.titleLarge,
          modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { useKeyboardInput = !useKeyboardInput }) {
          Icon(
            imageVector = if (useKeyboardInput) Icons.Rounded.Schedule else Icons.Rounded.Keyboard,
            contentDescription = if (useKeyboardInput) "Usar reloj" else "Escribir hora",
          )
        }
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
      ) {
        if (useKeyboardInput) {
          TimeInput(state = timeState)
        } else {
          TimePicker(state = timeState)
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          val formatted = "${timeState.hour.toString().padStart(2, '0')}:${timeState.minute.toString().padStart(2, '0')}"
          onConfirmHhMm(formatted)
        },
      ) {
        Text("Guardar hora")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )
}

fun todayUtcMillis(): Long {
  val local = Calendar.getInstance()
  return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
    clear()
    set(local.get(Calendar.YEAR), local.get(Calendar.MONTH), local.get(Calendar.DAY_OF_MONTH))
  }.timeInMillis
}

fun formatUtcMillisToDdMmYyyy(utcMillis: Long): String {
  val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)
  fmt.timeZone = TimeZone.getTimeZone("UTC")
  return fmt.format(Date(utcMillis))
}

private fun parseDdMmYyyyToUtcMillis(raw: String?): Long? {
  if (raw.isNullOrBlank()) return null
  return try {
    val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)
    fmt.timeZone = TimeZone.getTimeZone("UTC")
    fmt.parse(raw.trim())?.time
  } catch (_: Exception) {
    null
  }
}

fun formatUtcMillisToIsoDateKey(utcMillis: Long): String {
  val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
  fmt.timeZone = TimeZone.getTimeZone("UTC")
  return fmt.format(Date(utcMillis))
}

fun isoDateKeyToUtcMillis(isoDateKey: String?): Long? {
  if (isoDateKey.isNullOrBlank()) return null
  return try {
    val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
      isLenient = false
      timeZone = TimeZone.getTimeZone("UTC")
    }
    fmt.parse(isoDateKey.trim())?.time
  } catch (_: Exception) {
    null
  }
}

@Composable
fun AttendanceCalendarPickerDialog(
  title: String,
  initialUtcMillis: Long?,
  registeredDateKeys: Set<String>,
  holidayDateKeys: Set<String> = emptySet(),
  onDismiss: () -> Unit,
  onConfirmUtcMillis: (Long) -> Unit,
) {
  val utc = remember { TimeZone.getTimeZone("UTC") }
  val initMillis = remember(initialUtcMillis) { initialUtcMillis ?: todayUtcMillis() }

  var selectedUtcMillis by remember(initMillis) {
    androidx.compose.runtime.mutableLongStateOf(initMillis)
  }
  var displayedMonthCal by remember(initMillis) {
    mutableStateOf(
      Calendar.getInstance(utc).apply {
        timeInMillis = initMillis
        set(Calendar.DAY_OF_MONTH, 1)
      }
    )
  }

  val selectedDateKey = remember(selectedUtcMillis) {
    SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utc }.format(Date(selectedUtcMillis))
  }
  val selectedDisplayDate = remember(selectedUtcMillis) {
    formatUtcMillisToDdMmYyyy(selectedUtcMillis)
  }
  val isSelectedRegistered = selectedDateKey in registeredDateKeys

  val year = displayedMonthCal.get(Calendar.YEAR)
  val monthZeroBased = displayedMonthCal.get(Calendar.MONTH)
  val monthNames = remember {
    listOf(
      "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
      "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
    )
  }
  val firstDayOffset = remember(year, monthZeroBased) {
    val first = Calendar.getInstance(utc).apply {
      clear()
      set(year, monthZeroBased, 1)
    }
    val dow = first.get(Calendar.DAY_OF_WEEK) // Sun=1, Mon=2..Sat=7
    (dow - Calendar.MONDAY + 7) % 7
  }
  val daysInMonth = remember(year, monthZeroBased) {
    Calendar.getInstance(utc).apply {
      clear()
      set(year, monthZeroBased, 1)
    }.getActualMaximum(Calendar.DAY_OF_MONTH)
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(text = title, style = MaterialTheme.typography.titleLarge)
        Text(
          text = if (isSelectedRegistered) {
            "$selectedDisplayDate · Ya tiene registro"
          } else {
            selectedDisplayDate
          },
          style = MaterialTheme.typography.labelMedium,
          color = if (isSelectedRegistered) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        // Month navigation row
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          TextButton(
            onClick = {
              displayedMonthCal = (displayedMonthCal.clone() as Calendar).apply {
                add(Calendar.MONTH, -1)
                set(Calendar.DAY_OF_MONTH, 1)
              }
            },
          ) {
            Text("< Ant")
          }
          Text(
            text = "${monthNames.getOrElse(monthZeroBased) { "" }} $year",
            style = MaterialTheme.typography.titleSmall,
          )
          TextButton(
            onClick = {
              displayedMonthCal = (displayedMonthCal.clone() as Calendar).apply {
                add(Calendar.MONTH, 1)
                set(Calendar.DAY_OF_MONTH, 1)
              }
            },
          ) {
            Text("Sig >")
          }
        }

        // Weekday headers
        Row(modifier = Modifier.fillMaxWidth()) {
          listOf("L", "M", "X", "J", "V", "S", "D").forEach { dayLabel ->
            androidx.compose.foundation.layout.Box(
              modifier = Modifier.weight(1f),
              contentAlignment = Alignment.Center,
            ) {
              Text(
                text = dayLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        // Calendar grid
        val totalCells = firstDayOffset + daysInMonth
        val rows = (totalCells + 6) / 7
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          for (rowIdx in 0 until rows) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              for (colIdx in 0 until 7) {
                val cellIndex = rowIdx * 7 + colIdx
                val dayNum = cellIndex - firstDayOffset + 1
                if (dayNum !in 1..daysInMonth) {
                  androidx.compose.foundation.layout.Spacer(modifier = Modifier.weight(1f))
                } else {
                  val cellKey = "%04d-%02d-%02d".format(Locale.US, year, monthZeroBased + 1, dayNum)
                  val cellMillis = Calendar.getInstance(utc).apply {
                    clear()
                    set(year, monthZeroBased, dayNum)
                  }.timeInMillis
                  val isSelected = cellKey == selectedDateKey
                  val isRegistered = cellKey in registeredDateKeys
                  val isHoliday = cellKey in holidayDateKeys

                  val bgColor = when {
                    isSelected -> MaterialTheme.colorScheme.primary
                    isRegistered -> MaterialTheme.colorScheme.primaryContainer
                    isHoliday -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f)
                    else -> androidx.compose.ui.graphics.Color.Transparent
                  }
                  val contentColor = when {
                    isSelected -> MaterialTheme.colorScheme.onPrimary
                    isRegistered -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurface
                  }
                  val borderStroke = when {
                    isSelected -> null
                    isRegistered -> androidx.compose.foundation.BorderStroke(
                      1.5.dp,
                      MaterialTheme.colorScheme.primary,
                    )
                    isHoliday -> androidx.compose.foundation.BorderStroke(
                      1.dp,
                      MaterialTheme.colorScheme.tertiary,
                    )
                    else -> null
                  }

                  androidx.compose.material3.Surface(
                    onClick = { selectedUtcMillis = cellMillis },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(10.dp),
                    color = bgColor,
                    border = borderStroke,
                    modifier = Modifier
                      .weight(1f)
                      .padding(vertical = 1.dp),
                  ) {
                    Column(
                      modifier = Modifier.padding(vertical = 7.dp),
                      horizontalAlignment = Alignment.CenterHorizontally,
                      verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                      Text(
                        text = dayNum.toString(),
                        style = MaterialTheme.typography.bodySmall,
                        color = contentColor,
                      )
                      androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                          .padding(top = 1.dp),
                      ) {
                        if (isRegistered) {
                          androidx.compose.material3.Surface(
                            modifier = Modifier.padding(0.dp),
                            shape = androidx.compose.foundation.shape.CircleShape,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                          ) {
                            androidx.compose.foundation.layout.Spacer(
                              modifier = Modifier
                                .padding(2.5.dp),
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

        // Legend
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(12.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            androidx.compose.material3.Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
              shape = androidx.compose.foundation.shape.CircleShape,
            ) {
              androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(5.dp))
            }
            Text(
              text = "Ya registrado",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            androidx.compose.material3.Surface(
              color = MaterialTheme.colorScheme.primary,
              shape = androidx.compose.foundation.shape.CircleShape,
            ) {
              androidx.compose.foundation.layout.Spacer(modifier = Modifier.padding(5.dp))
            }
            Text(
              text = "Seleccionado",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = { onConfirmUtcMillis(selectedUtcMillis) },
      ) {
        Text(if (isSelectedRegistered) "Cargar registro" else "Seleccionar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )
}
