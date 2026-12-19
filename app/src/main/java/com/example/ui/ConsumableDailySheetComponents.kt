package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.LibraryAdd
import androidx.compose.material.icons.rounded.Notes
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE
import com.example.model.ConsumableAssignableScope
import com.example.model.ConsumableDailyDraftInput
import com.example.model.ConsumableList
import com.example.model.ConsumableListLineItem
import com.example.model.ConsumableTemplate
import com.example.model.ConsumableTemplateItem
import com.example.model.InventoryItem
import com.example.model.InventoryUnit
import com.example.model.ProjectInventoryItem
import com.example.model.formatInventoryQuantity
import com.example.model.parseQuickConsumableTextLines
import com.example.ui.theme.MonoMetricStyle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.round

private fun todayIsoAndDisp(): Pair<String, String> {
  val cal = Calendar.getInstance()
  val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
  val dispFmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)
  return isoFmt.format(cal.time) to dispFmt.format(cal.time)
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConsumableDailySheetView(
  list: ConsumableList,
  orderedLines: List<ConsumableListLineItem>,
  assignableScope: ConsumableAssignableScope,
  inventoryById: Map<String, InventoryItem>,
  projectStockByInvId: Map<String, ProjectInventoryItem>,
  canEdit: Boolean,
  isMutating: Boolean,
  onSaveBatch: (
    dateKey: String,
    displayDate: String,
    defaultProcessName: String,
    draftInputs: List<ConsumableDailyDraftInput>,
    onCleared: () -> Unit,
  ) -> Unit,
  onQuickAddMaterial: (
    name: String,
    unit: InventoryUnit,
    initialQty: Double?,
    dateKey: String,
    displayDate: String,
    processName: String,
    note: String,
    assignedStages: List<String>,
    onDone: () -> Unit,
  ) -> Unit,
  onAssignLineStages: (ConsumableListLineItem) -> Unit,
  onOpenTemplatesDialog: () -> Unit,
  onOpenPickFromWarehouse: () -> Unit,
  onChangeUnit: (ConsumableListLineItem) -> Unit,
  onEditListMeta: () -> Unit,
  onPromoteToStock: () -> Unit,
) {
  val (todayIso, todayDisp) = remember { todayIsoAndDisp() }
  var selectedDateKey by remember(list.id) { mutableStateOf(todayIso) }
  var selectedDisplayDate by remember(list.id) { mutableStateOf(todayDisp) }
  var showDatePicker by remember { mutableStateOf(false) }

  var selectedBatchStages by remember(list.id) { mutableStateOf<List<String>>(emptyList()) }
  var defaultProcess by remember(list.id) { mutableStateOf("") }
  var searchQuery by remember(list.id) { mutableStateOf("") }
  var onlyWithQty by remember(list.id) { mutableStateOf(false) }

  val stageOptions = remember(assignableScope, orderedLines) {
    (assignableScope.options + orderedLines.flatMap { it.resolvedAssignedStages })
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .distinctBy { it.lowercase(Locale.ROOT) }
  }

  val qtyDraftByLineId = remember(list.id) { mutableStateMapOf<String, String>() }
  val noteDraftByLineId = remember(list.id) { mutableStateMapOf<String, String>() }
  var expandedNoteLineIds by remember(list.id) { mutableStateOf<Set<String>>(emptySet()) }

  // Bottom quick add bar state
  var quickName by remember(list.id) { mutableStateOf("") }
  var quickUnit by remember(list.id) { mutableStateOf(InventoryUnit.UNID) }
  var quickQtyText by remember(list.id) { mutableStateOf("") }
  var showQuickUnitMenu by remember { mutableStateOf(false) }

  val effectiveBatchProcess = remember(defaultProcess, selectedBatchStages) {
    defaultProcess.trim().ifBlank { selectedBatchStages.joinToString(" · ") }.take(80)
  }

  val draftInputs = remember(
    qtyDraftByLineId.toMap(),
    noteDraftByLineId.toMap(),
    selectedBatchStages,
    effectiveBatchProcess,
    orderedLines,
  ) {
    orderedLines.mapNotNull { line ->
      val q = qtyDraftByLineId[line.id]?.replace(',', '.')?.toDoubleOrNull() ?: 0.0
      if (q > 0.0) {
        val stagesForEntry = if (selectedBatchStages.isNotEmpty()) {
          selectedBatchStages
        } else {
          line.resolvedAssignedStages
        }
        val procForEntry = defaultProcess.trim().ifBlank { stagesForEntry.joinToString(" · ") }.take(80)
        ConsumableDailyDraftInput(
          lineItemId = line.id,
          quantity = round(q * 100.0) / 100.0,
          processName = procForEntry,
          assignedStages = stagesForEntry,
          note = noteDraftByLineId[line.id]?.trim().orEmpty(),
        )
      } else {
        null
      }
    }
  }

  val visibleLines = remember(orderedLines, searchQuery, onlyWithQty, qtyDraftByLineId.toMap()) {
    val q = searchQuery.trim().lowercase(Locale.ROOT)
    orderedLines.filter { line ->
      val qMatch = q.isBlank() ||
        line.name.lowercase(Locale.ROOT).contains(q) ||
        line.code.lowercase(Locale.ROOT).contains(q) ||
        line.brand.lowercase(Locale.ROOT).contains(q) ||
        line.resolvedAssignedStages.any { it.lowercase(Locale.ROOT).contains(q) }
      val qtyVal = qtyDraftByLineId[line.id]?.replace(',', '.')?.toDoubleOrNull() ?: 0.0
      val qtyMatch = !onlyWithQty || qtyVal > 0.0
      qMatch && qtyMatch
    }
  }

  Column(modifier = Modifier.fillMaxSize()) {
    LazyColumn(
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth(),
      contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 18.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      item {
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            // Mode badge + Turbine + Date row
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                onClick = { showDatePicker = true },
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("daily_sheet_date_btn"),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp))
                  Text(
                    text = if (selectedDateKey == todayIso) "Hoy $selectedDisplayDate" else selectedDisplayDate,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                  )
                }
              }

              Surface(
                onClick = { if (canEdit) onEditListMeta() },
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                shape = RoundedCornerShape(10.dp),
              ) {
                Text(
                  text = if (list.turbineNumber.isNotBlank()) "WTG ${list.turbineNumber}" else "+ Turbina",
                  style = MonoMetricStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Bold),
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                )
              }

              Spacer(modifier = Modifier.weight(1f))

              Surface(
                onClick = { if (list.draft && canEdit) onPromoteToStock() },
                color = if (list.draft) Color(0xFF0284C7).copy(alpha = 0.14f) else Color(0xFF059669).copy(alpha = 0.14f),
                shape = RoundedCornerShape(999.dp),
              ) {
                Text(
                  text = if (list.draft) "Control en Terreno" else "Descuenta Stock",
                  style = MaterialTheme.typography.labelSmall,
                  fontWeight = FontWeight.Bold,
                  color = if (list.draft) Color(0xFF0284C7) else Color(0xFF059669),
                  modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp),
                )
              }
            }

            if (canEdit) {
              Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                  text = "${assignableScope.categoryTitle} (selección múltiple opcional)",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.SemiBold,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  stageOptions.forEach { preset ->
                    val isSelected = selectedBatchStages.any { it.equals(preset, ignoreCase = true) }
                    FilterChip(
                      selected = isSelected,
                      onClick = {
                        selectedBatchStages = if (isSelected) {
                          selectedBatchStages.filterNot { it.equals(preset, ignoreCase = true) }
                        } else {
                          selectedBatchStages + preset
                        }
                      },
                      label = { Text(preset, maxLines = 1) },
                      modifier = Modifier.testTag("daily_stage_chip_$preset"),
                    )
                  }
                }
              }
              OutlinedTextField(
                value = defaultProcess,
                onValueChange = { defaultProcess = it.take(80) },
                label = { Text("Nota / detalle de etapa o parte (opc.)") },
                placeholder = {
                  Text(
                    if (assignableScope.categoryTitle.contains("Partes", ignoreCase = true)) {
                      "Ej. Lavado Pala A y Hub"
                    } else {
                      "Ej. Laminación Pala A"
                    }
                  )
                },
                singleLine = true,
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("daily_sheet_process_input"),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it.take(50) },
                placeholder = { Text("Buscar material o etapa...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                trailingIcon = {
                  if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                      Icon(Icons.Rounded.Close, contentDescription = "Limpiar")
                    }
                  }
                },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              FilterChip(
                selected = onlyWithQty,
                onClick = { onlyWithQty = !onlyWithQty },
                label = { Text("Con cant. (${draftInputs.size})") },
              )
            }

            if (canEdit) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                FilledTonalButton(
                  onClick = onOpenTemplatesDialog,
                  modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("daily_sheet_templates_button"),
                  shape = RoundedCornerShape(10.dp),
                  contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                  Icon(Icons.Rounded.LibraryAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Plantilla / Pegar", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OutlinedButton(
                  onClick = onOpenPickFromWarehouse,
                  modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("daily_sheet_pick_warehouse_button"),
                  shape = RoundedCornerShape(10.dp),
                  contentPadding = PaddingValues(horizontal = 10.dp),
                ) {
                  Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Desde Bodega", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
              }
            }
          }
        }
      }

      if (visibleLines.isEmpty()) {
        item {
          Card(
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(Icons.Rounded.Widgets, contentDescription = null, tint = Color(0xFF059669), modifier = Modifier.size(36.dp))
              Text(
                text = if (orderedLines.isEmpty()) "Planilla sin materiales aún" else "Sin resultados con este filtro",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
              )
              if (orderedLines.isEmpty() && canEdit) {
                Text(
                  text = "Carga una plantilla, agrega desde Bodega o escribe materiales abajo.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
                Button(
                  onClick = onOpenTemplatesDialog,
                  colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                ) {
                  Icon(Icons.Rounded.LibraryAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Cargar Plantilla / Pegar Lista")
                }
              }
            }
          }
        }
      } else {
        items(visibleLines, key = { "daily_${it.id}" }) { line ->
          val liveInv = inventoryById[line.inventoryItemId]
          val projInv = projectStockByInvId[line.inventoryItemId]
          val currentStock = projInv?.quantity ?: liveInv?.quantity
          val todayTotal = remember(line.logs, selectedDateKey) {
            line.logs.filter { it.dateKey == selectedDateKey }.sumOf { it.quantity }
          }
          val qtyText = qtyDraftByLineId[line.id].orEmpty()
          val parsedQty = qtyText.replace(',', '.').toDoubleOrNull() ?: 0.0
          val showNote = line.id in expandedNoteLineIds
          val lineStages = line.resolvedAssignedStages

          Surface(
            color = if (parsedQty > 0.0) {
              Color(0xFF059669).copy(alpha = 0.09f)
            } else {
              MaterialTheme.colorScheme.surface
            },
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(
              1.dp,
              if (parsedQty > 0.0) Color(0xFF059669).copy(alpha = 0.55f) else MaterialTheme.colorScheme.outlineVariant,
            ),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("daily_row_${line.id}"),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Surface(
                  color = Color(0xFF059669).copy(alpha = 0.14f),
                  shape = CircleShape,
                  modifier = Modifier.size(26.dp),
                ) {
                  Box(contentAlignment = Alignment.Center) {
                    Text(
                      text = "${line.seqOrder}",
                      style = MonoMetricStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Bold),
                      color = Color(0xFF059669),
                    )
                  }
                }

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(
                    text = line.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Surface(
                      onClick = { if (canEdit) onChangeUnit(line) },
                      color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                      shape = RoundedCornerShape(6.dp),
                      modifier = if (canEdit) Modifier.minimumInteractiveComponentSize() else Modifier,
                    ) {
                      Text(
                        text = line.resolvedUnit.shortLabel,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                      )
                    }
                    if (currentStock != null) {
                      Text(
                        text = "Disp: ${formatInventoryQuantity(currentStock)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (currentStock <= 0.0) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    if (line.totalConsumed > 0.0) {
                      Text(
                        text = "Acum: ${formatInventoryQuantity(line.totalConsumed)}",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFF059669),
                      )
                    }
                    if (todayTotal > 0.0) {
                      Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        shape = RoundedCornerShape(6.dp),
                      ) {
                        Text(
                          text = "Hoy: ${formatInventoryQuantity(todayTotal)}",
                          style = MaterialTheme.typography.labelSmall,
                          fontWeight = FontWeight.Bold,
                          color = MaterialTheme.colorScheme.onPrimaryContainer,
                          modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                      }
                    }
                  }
                }

                if (canEdit) {
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                  ) {
                    IconButton(
                      onClick = {
                        val next = max(0.0, parsedQty - 1.0)
                        if (next <= 0.0) qtyDraftByLineId.remove(line.id)
                        else qtyDraftByLineId[line.id] = formatInventoryQuantity(next)
                      },
                    ) {
                      Icon(Icons.Rounded.Remove, contentDescription = "Restar", modifier = Modifier.size(18.dp))
                    }

                    OutlinedTextField(
                      value = qtyText,
                      onValueChange = { raw ->
                        val clean = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
                        if (clean.count { it == '.' } <= 1 && clean.length <= 8) {
                          if (clean.isEmpty()) qtyDraftByLineId.remove(line.id)
                          else qtyDraftByLineId[line.id] = clean
                        }
                      },
                      placeholder = { Text("0") },
                      singleLine = true,
                      keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                      modifier = Modifier
                        .width(64.dp)
                        .testTag("daily_qty_${line.id}"),
                    )

                    IconButton(
                      onClick = {
                        val next = parsedQty + 1.0
                        qtyDraftByLineId[line.id] = formatInventoryQuantity(next)
                      },
                    ) {
                      Icon(Icons.Rounded.Add, contentDescription = "Sumar", modifier = Modifier.size(18.dp))
                    }

                    IconButton(
                      onClick = {
                        expandedNoteLineIds = if (showNote) {
                          expandedNoteLineIds - line.id
                        } else {
                          expandedNoteLineIds + line.id
                        }
                      },
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.Notes,
                        contentDescription = "Nota",
                        tint = if (noteDraftByLineId[line.id].isNullOrBlank()) {
                          MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                          MaterialTheme.colorScheme.primary
                        },
                        modifier = Modifier.size(18.dp),
                      )
                    }
                  }
                }
              }

              // Assigned repair stages / turbine cleaning parts row
              if (lineStages.isNotEmpty() || canEdit) {
                FlowRow(
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  lineStages.forEach { st ->
                    Surface(
                      color = Color(0xFF0D9488).copy(alpha = 0.14f),
                      shape = RoundedCornerShape(999.dp),
                      border = BorderStroke(1.dp, Color(0xFF0D9488).copy(alpha = 0.35f)),
                    ) {
                      Text(
                        text = st,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color(0xFF0F766E),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                      )
                    }
                  }
                  if (canEdit) {
                    Surface(
                      onClick = { onAssignLineStages(line) },
                      color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                      shape = RoundedCornerShape(999.dp),
                      modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("daily_assign_stages_${line.id}"),
                    ) {
                      Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                      ) {
                        Icon(Icons.Rounded.Label, contentDescription = null, modifier = Modifier.size(13.dp))
                        Text(
                          text = if (lineStages.isEmpty()) {
                            "Asignar ${assignableScope.itemSingular.lowercase()}"
                          } else {
                            "Editar ${assignableScope.categoryTitle.lowercase()}"
                          },
                          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        )
                      }
                    }
                  }
                }
              }

              AnimatedVisibility(visible = canEdit && showNote) {
                OutlinedTextField(
                  value = noteDraftByLineId[line.id].orEmpty(),
                  onValueChange = { v ->
                    if (v.isEmpty()) noteDraftByLineId.remove(line.id)
                    else noteDraftByLineId[line.id] = v.take(160)
                  },
                  label = { Text("Comentario / Observación (opc.)") },
                  singleLine = true,
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }
        }
      }
    }

    if (canEdit) {
      Surface(
        tonalElevation = 3.dp,
        shadowElevation = 6.dp,
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          // Bottom inline quick add bar
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            OutlinedTextField(
              value = quickName,
              onValueChange = { quickName = it.take(80) },
              placeholder = { Text("+ Material rápido...") },
              singleLine = true,
              modifier = Modifier
                .weight(1f)
                .testTag("daily_quick_add_name"),
            )
            Box {
              OutlinedButton(
                onClick = { showQuickUnitMenu = true },
                contentPadding = PaddingValues(horizontal = 8.dp),
                modifier = Modifier.height(48.dp),
              ) {
                Text(quickUnit.shortLabel, maxLines = 1)
              }
              DropdownMenu(
                expanded = showQuickUnitMenu,
                onDismissRequest = { showQuickUnitMenu = false },
              ) {
                InventoryUnit.entries.forEach { u ->
                  DropdownMenuItem(
                    text = { Text(u.label) },
                    onClick = {
                      quickUnit = u
                      showQuickUnitMenu = false
                    },
                  )
                }
              }
            }
            OutlinedTextField(
              value = quickQtyText,
              onValueChange = { raw ->
                val clean = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
                if (clean.count { it == '.' } <= 1 && clean.length <= 7) quickQtyText = clean
              },
              placeholder = { Text("Cant") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
              modifier = Modifier
                .width(66.dp)
                .testTag("daily_quick_add_qty"),
            )
            Button(
              onClick = {
                val cleanName = quickName.trim()
                if (cleanName.isNotEmpty()) {
                  val qtyVal = quickQtyText.replace(',', '.').toDoubleOrNull()?.takeIf { it > 0.0 }
                  onQuickAddMaterial(
                    cleanName,
                    quickUnit,
                    qtyVal,
                    selectedDateKey,
                    selectedDisplayDate,
                    effectiveBatchProcess,
                    "",
                    selectedBatchStages,
                  ) {
                    quickName = ""
                    quickQtyText = ""
                  }
                }
              },
              enabled = !isMutating && quickName.trim().isNotEmpty(),
              colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
              contentPadding = PaddingValues(horizontal = 10.dp),
              modifier = Modifier
                .height(48.dp)
                .testTag("daily_quick_add_submit"),
            ) {
              Icon(Icons.Rounded.Add, contentDescription = "Agregar material rápido")
            }
          }

          if (draftInputs.isNotEmpty()) {
            Button(
              onClick = {
                onSaveBatch(
                  selectedDateKey,
                  selectedDisplayDate,
                  effectiveBatchProcess,
                  draftInputs,
                ) {
                  qtyDraftByLineId.clear()
                  noteDraftByLineId.clear()
                  expandedNoteLineIds = emptySet()
                }
              },
              enabled = !isMutating,
              colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("daily_sheet_save_batch_button"),
            ) {
              Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Guardar consumos (${draftInputs.size})")
            }
          }
        }
      }
    }
  }

  if (showDatePicker) {
    val pickerState = rememberDatePickerState()
    DatePickerDialog(
      onDismissRequest = { showDatePicker = false },
      confirmButton = {
        TextButton(
          onClick = {
            val millis = pickerState.selectedDateMillis
            if (millis != null) {
              val fmtIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
              }
              val fmtDisp = SimpleDateFormat("dd/MM/yyyy", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
              }
              val d = Date(millis)
              selectedDateKey = fmtIso.format(d)
              selectedDisplayDate = fmtDisp.format(d)
            }
            showDatePicker = false
          },
        ) { Text("Usar fecha") }
      },
      dismissButton = {
        TextButton(onClick = { showDatePicker = false }) { Text("Cancelar") }
      },
    ) {
      DatePicker(state = pickerState)
    }
  }
}

@Composable
fun ConsumableTemplatesSheetDialog(
  customTemplates: List<ConsumableTemplate>,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onApplyTemplateItems: (List<ConsumableTemplateItem>) -> Unit,
  onSaveCustomTemplate: (name: String, description: String, categoryLabel: String, items: List<ConsumableTemplateItem>) -> Unit,
  onDeleteCustomTemplate: (ConsumableTemplate) -> Unit,
) {
  var activeTab by remember { mutableStateOf(0) } // 0 = Templates, 1 = Paste lines
  var pasteText by remember { mutableStateOf("") }
  var saveAsTemplateName by remember { mutableStateOf("") }
  val parsedItems = remember(pasteText) { parseQuickConsumableTextLines(pasteText) }
  val allTemplates = remember(customTemplates) {
    listOf(BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE) + customTemplates
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Plantillas y Carga Rápida") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = activeTab == 0,
            onClick = { activeTab = 0 },
            label = { Text("Plantillas (${allTemplates.size})") },
            modifier = Modifier.weight(1f),
          )
          FilterChip(
            selected = activeTab == 1,
            onClick = { activeTab = 1 },
            label = { Text("Pegar lista") },
            modifier = Modifier.weight(1f),
          )
        }

        if (activeTab == 0) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .height(310.dp)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            allTemplates.forEach { tpl ->
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(
                  1.dp,
                  if (tpl.isBuiltIn) Color(0xFF059669).copy(alpha = 0.5f) else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(
                  modifier = Modifier.padding(10.dp),
                  verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                  ) {
                    Column(modifier = Modifier.weight(1f)) {
                      Text(
                        text = tpl.name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                      )
                      Text(
                        text = "${tpl.items.size} ítems${if (tpl.categoryLabel.isNotBlank()) " · ${tpl.categoryLabel}" else ""}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                    if (!tpl.isBuiltIn) {
                      IconButton(
                        onClick = { onDeleteCustomTemplate(tpl) },
                        modifier = Modifier.size(32.dp),
                      ) {
                        Icon(
                          Icons.Rounded.DeleteOutline,
                          contentDescription = "Eliminar plantilla",
                          tint = MaterialTheme.colorScheme.error,
                          modifier = Modifier.size(18.dp),
                        )
                      }
                    }
                  }
                  if (tpl.description.isNotBlank()) {
                    Text(
                      text = tpl.description,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Button(
                    onClick = { onApplyTemplateItems(tpl.items) },
                    enabled = !isMutating && tpl.items.isNotEmpty(),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(40.dp)
                      .testTag("apply_template_${tpl.id}"),
                  ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Aplicar a planilla (${tpl.items.size})")
                  }
                }
              }
            }
          }
        } else {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .height(310.dp)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = "Pega 1 material por línea. Formato opcional: Nombre | Unidad (ej: Peel ply 450mm | m)",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            OutlinedTextField(
              value = pasteText,
              onValueChange = { pasteText = it.take(8000) },
              placeholder = { Text("Peel ply 450mm | m\nRodillos aireadores | Unid\nGuantes nitrilo | Caja") },
              minLines = 4,
              maxLines = 7,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("paste_consumables_textarea"),
            )
            if (parsedItems.isNotEmpty()) {
              Surface(
                color = Color(0xFF059669).copy(alpha = 0.12f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = "Detectados ${parsedItems.size} materiales listos para agregar",
                  style = MaterialTheme.typography.labelMedium,
                  fontWeight = FontWeight.Bold,
                  color = Color(0xFF059669),
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
              }
              Button(
                onClick = { onApplyTemplateItems(parsedItems) },
                enabled = !isMutating,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Agregar ${parsedItems.size} materiales a la planilla")
              }
              HorizontalDivider()
              OutlinedTextField(
                value = saveAsTemplateName,
                onValueChange = { saveAsTemplateName = it.take(80) },
                label = { Text("Guardar también como plantilla (opc.)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
              )
              OutlinedButton(
                onClick = {
                  if (saveAsTemplateName.isNotBlank()) {
                    onSaveCustomTemplate(saveAsTemplateName.trim(), "", "Personalizada", parsedItems)
                    saveAsTemplateName = ""
                  }
                },
                enabled = !isMutating && saveAsTemplateName.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text("Guardar plantilla en la nube")
              }
            }
          }
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss) { Text("Cerrar") }
    },
  )
}
