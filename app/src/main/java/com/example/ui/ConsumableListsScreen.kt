package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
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
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.ConsumableList
import com.example.model.ConsumableListLineItem
import com.example.model.ConsumableUsageEntry
import com.example.model.InventoryCategory
import com.example.model.InventoryItem
import com.example.model.InventoryUnit
import com.example.model.Project
import com.example.model.ProjectInventoryItem
import com.example.model.formatInventoryQuantity
import com.example.ui.theme.MonoMetricStyle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max

private val DEFAULT_PROCESS_SUGGESTIONS = listOf(
  "Laminación de Pala",
  "Inspección y lijado",
  "Masilla y perfilado",
  "Pintura / Gelcoat",
  "Limpieza",
  "Mantenimiento",
)

private fun currentIsoAndDisplayDates(offsetDays: Int = 0): Pair<String, String> {
  val cal = Calendar.getInstance()
  if (offsetDays != 0) cal.add(Calendar.DAY_OF_YEAR, offsetDays)
  val isoFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
  val dispFmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)
  return isoFmt.format(cal.time) to dispFmt.format(cal.time)
}

private fun isoDateToDisplayDate(iso: String): String = runCatching {
  val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(iso)
  if (parsed != null) SimpleDateFormat("dd/MM/yyyy", Locale.US).format(parsed) else iso
}.getOrDefault(iso)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConsumableListsScreen(
  viewModel: ProjectsViewModel,
  eligibleProjects: List<Project>,
  currentUserEmail: String,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val lists by viewModel.consumableListsState.collectAsStateWithLifecycle()
  val inventoryItems by viewModel.inventoryItemsState.collectAsStateWithLifecycle()
  val projectInventoryItems by viewModel.projectInventoryState.collectAsStateWithLifecycle()
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  var selectedProjectFilterId by remember { mutableStateOf("") }
  var selectedListId by remember { mutableStateOf<String?>(null) }
  var showCreateEditDialog by remember { mutableStateOf(false) }
  var editingMetaList by remember { mutableStateOf<ConsumableList?>(null) }
  var listToDelete by remember { mutableStateOf<ConsumableList?>(null) }
  var showPickConsumablesDialog by remember { mutableStateOf(false) }
  var lineForUsageDialog by remember { mutableStateOf<ConsumableListLineItem?>(null) }
  var lineForUnitDialog by remember { mutableStateOf<ConsumableListLineItem?>(null) }
  var logPendingDelete by remember { mutableStateOf<Pair<ConsumableListLineItem, ConsumableUsageEntry>?>(null) }

  val selectedList = remember(lists, selectedListId) {
    selectedListId?.let { target -> lists.firstOrNull { it.id == target } }
  }
  val inventoryById = remember(inventoryItems) { inventoryItems.associateBy { it.id } }
  val projectStockByInvId = remember(projectInventoryItems, selectedList?.projectId) {
    val pid = selectedList?.projectId.orEmpty()
    if (pid.isBlank()) emptyMap()
    else projectInventoryItems.filter { it.projectId == pid }.associateBy { it.inventoryItemId }
  }

  LaunchedEffect(feedback) {
    val msg = feedback ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearFeedback()
  }

  BackHandler(enabled = selectedList != null) {
    selectedListId = null
  }

  val visibleLists = remember(lists, selectedProjectFilterId) {
    if (selectedProjectFilterId.isBlank()) lists
    else lists.filter { it.projectId == selectedProjectFilterId }
  }

  Scaffold(
    modifier = modifier,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(
            onClick = {
              if (selectedList != null) {
                selectedListId = null
              } else {
                onNavigateBack()
              }
            },
            modifier = Modifier
              .size(48.dp)
              .testTag("consumable_lists_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = if (selectedList != null) "Volver a listas" else "Volver a Inventario",
            )
          }
        },
        title = {
          Column {
            Text(
              text = selectedList?.name ?: "Lista de consumibles",
              style = MaterialTheme.typography.titleLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = if (selectedList != null) {
                buildString {
                  if (selectedList.projectCode.isNotBlank()) append("${selectedList.projectCode} · ")
                  append(selectedList.projectName)
                  if (selectedList.turbineNumber.isNotBlank()) append(" · WTG ${selectedList.turbineNumber}")
                }
              } else {
                "${visibleLists.size} ${if (visibleLists.size == 1) "lista" else "listas"} por proyecto"
              },
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        actions = {
          if (selectedList != null) {
            IconButton(
              onClick = {
                editingMetaList = selectedList
                showCreateEditDialog = true
              },
              modifier = Modifier.testTag("edit_consumable_list_meta_button"),
            ) {
              Icon(Icons.Rounded.Edit, contentDescription = "Editar nombre o turbina")
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
    floatingActionButton = {
      if (selectedList == null && eligibleProjects.isNotEmpty()) {
        ExtendedFloatingActionButton(
          onClick = {
            editingMetaList = null
            showCreateEditDialog = true
          },
          icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
          text = { Text("Nueva lista") },
          containerColor = Color(0xFF059669),
          contentColor = Color.White,
          modifier = Modifier.testTag("create_consumable_list_fab"),
        )
      } else if (selectedList != null) {
        ExtendedFloatingActionButton(
          onClick = { showPickConsumablesDialog = true },
          icon = { Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null) },
          text = { Text("Agregar consumible") },
          containerColor = Color(0xFF059669),
          contentColor = Color.White,
          modifier = Modifier.testTag("add_consumable_to_list_fab"),
        )
      }
    },
  ) { innerPadding ->
    if (selectedList == null) {
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (eligibleProjects.size > 1) {
          item {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FilterChip(
                selected = selectedProjectFilterId.isBlank(),
                onClick = { selectedProjectFilterId = "" },
                label = { Text("Todos (${lists.size})") },
              )
              eligibleProjects.forEach { proj ->
                val count = lists.count { it.projectId == proj.id }
                val label = if (proj.code.isNotBlank()) "${proj.code} · ${proj.name} ($count)" else "${proj.name} ($count)"
                FilterChip(
                  selected = selectedProjectFilterId == proj.id,
                  onClick = { selectedProjectFilterId = proj.id },
                  label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
              }
            }
          }
        }

        if (eligibleProjects.isEmpty()) {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.PlaylistAddCheck,
                  contentDescription = null,
                  tint = Color(0xFF059669),
                  modifier = Modifier.size(40.dp),
                )
                Text(
                  text = "Sin proyectos asignados",
                  style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = "Cuando estés asignado a un proyecto como Técnico, Bodeguero, Supervisor o Administrativo Gold/Platinum podrás crear listas de consumibles.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
              }
            }
          }
        } else if (visibleLists.isEmpty()) {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.PlaylistAddCheck,
                  contentDescription = null,
                  tint = Color(0xFF059669),
                  modifier = Modifier.size(42.dp),
                )
                Text(
                  text = "Aún no hay listas de consumibles",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = "Crea una o varias listas para registrar los consumos diarios por proyecto, turbina o proceso.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
                Button(
                  onClick = {
                    editingMetaList = null
                    showCreateEditDialog = true
                  },
                  colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                ) {
                  Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Crear primera lista")
                }
              }
            }
          }
        } else {
          items(visibleLists, key = { it.id }) { list ->
            val proj = eligibleProjects.firstOrNull { it.id == list.projectId }
            val canDelete = list.createdByEmail.equals(currentUserEmail, ignoreCase = true) ||
              (proj?.isAdmin(currentUserEmail, "") == true)
            ConsumableListSummaryCard(
              list = list,
              canDelete = canDelete,
              onOpen = { selectedListId = list.id },
              onEdit = {
                editingMetaList = list
                showCreateEditDialog = true
              },
              onDelete = { listToDelete = list },
            )
          }
        }
      }
    } else {
      val orderedLines = remember(selectedList.items) {
        selectedList.items.sortedBy { it.seqOrder }.mapIndexed { idx, line ->
          line.copy(seqOrder = idx + 1)
        }
      }
      LazyColumn(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          FilledTonalButton(
            onClick = { showPickConsumablesDialog = true },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("pick_consumables_top_button"),
            shape = RoundedCornerShape(14.dp),
          ) {
            Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Elegir consumibles de Bodega / Inventario")
          }
        }

        if (orderedLines.isEmpty()) {
          item {
            Card(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Widgets,
                  contentDescription = null,
                  tint = Color(0xFF059669),
                  modifier = Modifier.size(40.dp),
                )
                Text(
                  text = "Lista vacía",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = "Toca \"Elegir consumibles\" para añadir los materiales que controlarás diariamente en esta lista.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
              }
            }
          }
        } else {
          items(orderedLines, key = { it.id }) { line ->
            val liveInv = inventoryById[line.inventoryItemId]
            val projInv = projectStockByInvId[line.inventoryItemId]
            ConsumableListLineCard(
              line = line,
              liveInventoryItem = liveInv,
              projectInventoryItem = projInv,
              onRecordUsage = { lineForUsageDialog = line },
              onChangeUnit = { lineForUnitDialog = line },
              onRemoveLine = { viewModel.removeItemFromConsumableList(selectedList, line.id) },
              onRequestDeleteLog = { entry -> logPendingDelete = line to entry },
            )
          }
        }
      }
    }
  }

  if (showCreateEditDialog) {
    CreateOrEditConsumableListDialog(
      initialList = editingMetaList,
      eligibleProjects = eligibleProjects,
      defaultProjectId = selectedProjectFilterId,
      isMutating = isMutating,
      onDismiss = {
        showCreateEditDialog = false
        editingMetaList = null
      },
      onSave = { project, name, turbine ->
        val editing = editingMetaList
        if (editing == null && project != null) {
          viewModel.createConsumableList(project, name, turbine) { createdId ->
            showCreateEditDialog = false
            editingMetaList = null
            selectedListId = createdId
          }
        } else if (editing != null) {
          viewModel.updateConsumableListMeta(editing.projectId, editing.id, name, turbine) {
            showCreateEditDialog = false
            editingMetaList = null
          }
        }
      },
    )
  }

  listToDelete?.let { target ->
    AlertDialog(
      onDismissRequest = { listToDelete = null },
      title = { Text("Eliminar lista") },
      text = { Text("¿Eliminar la lista \"${target.name}\"? El stock ya descontado en Bodega no se modificará.") },
      confirmButton = {
        Button(
          onClick = {
            viewModel.deleteConsumableList(target.projectId, target.id, target.name) {
              if (selectedListId == target.id) selectedListId = null
            }
            listToDelete = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) { Text("Eliminar") }
      },
      dismissButton = {
        TextButton(onClick = { listToDelete = null }) { Text("Cancelar") }
      },
    )
  }

  if (showPickConsumablesDialog && selectedList != null) {
    PickConsumablesForListDialog(
      inventoryItems = inventoryItems,
      alreadyAddedInventoryIds = selectedList.items.map { it.inventoryItemId }.toSet(),
      isMutating = isMutating,
      onDismiss = { showPickConsumablesDialog = false },
      onConfirmAdd = { chosen ->
        viewModel.addItemsToConsumableList(selectedList, chosen) {
          showPickConsumablesDialog = false
        }
      },
    )
  }

  val usageTarget = lineForUsageDialog
  if (usageTarget != null && selectedList != null) {
    val liveInv = inventoryById[usageTarget.inventoryItemId]
    val projInv = projectStockByInvId[usageTarget.inventoryItemId]
    val existingProcesses = remember(selectedList) {
      selectedList.items
        .flatMap { it.logs }
        .mapNotNull { it.processName.trim().takeIf { p -> p.isNotBlank() } }
        .distinct()
    }
    RecordConsumableUsageDialog(
      line = usageTarget,
      liveInventoryItem = liveInv,
      projectInventoryItem = projInv,
      recentProcesses = existingProcesses,
      isMutating = isMutating,
      onDismiss = { lineForUsageDialog = null },
      onSave = { dateKey, displayDate, qty, unit, processName ->
        viewModel.recordConsumableUsage(
          list = selectedList,
          lineItemId = usageTarget.id,
          dateKey = dateKey,
          displayDate = displayDate,
          quantity = qty,
          unit = unit,
          processName = processName,
          currentInventoryQtyHint = projInv?.quantity ?: liveInv?.quantity,
        ) {
          lineForUsageDialog = null
        }
      },
    )
  }

  val unitTarget = lineForUnitDialog
  if (unitTarget != null && selectedList != null) {
    AlertDialog(
      onDismissRequest = { lineForUnitDialog = null },
      title = { Text("Unidad de medida · ${unitTarget.name}") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "El cambio se aplicará en esta lista y en Inventario / Bodega.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          InventoryUnit.entries.forEach { u ->
            val selected = unitTarget.resolvedUnit == u
            Surface(
              onClick = {
                viewModel.changeConsumableLineUnit(selectedList, unitTarget.id, u)
                lineForUnitDialog = null
              },
              color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
              shape = RoundedCornerShape(12.dp),
              border = if (selected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = u.label,
                  style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                  ),
                )
                if (selected) {
                  Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(onClick = { lineForUnitDialog = null }) { Text("Cerrar") }
      },
    )
  }

  val pendingLogPair = logPendingDelete
  if (pendingLogPair != null && selectedList != null) {
    val (line, entry) = pendingLogPair
    AlertDialog(
      onDismissRequest = { logPendingDelete = null },
      title = { Text("Eliminar registro de consumo") },
      text = {
        Text(
          "¿Quitar el registro de ${formatInventoryQuantity(entry.quantity)} ${entry.resolvedUnit.shortLabel} (${entry.displayDate}) y devolver esa cantidad al stock de Bodega?"
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.deleteConsumableUsageLog(selectedList, line.id, entry.id, restoreStock = true)
            logPendingDelete = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) { Text("Eliminar y devolver stock") }
      },
      dismissButton = {
        TextButton(onClick = { logPendingDelete = null }) { Text("Cancelar") }
      },
    )
  }
}

@Composable
private fun ConsumableListSummaryCard(
  list: ConsumableList,
  canDelete: Boolean,
  onOpen: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val totalLogs = list.items.sumOf { it.logs.size }
  Card(
    onClick = onOpen,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("consumable_list_card_${list.id}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, Color(0xFF059669).copy(alpha = 0.3f)),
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
          Text(
            text = list.name,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Surface(
              color = Color(0xFF059669).copy(alpha = 0.14f),
              shape = RoundedCornerShape(8.dp),
            ) {
              Text(
                text = if (list.projectCode.isNotBlank()) "${list.projectCode} · ${list.projectName}" else list.projectName,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color(0xFF059669),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (list.turbineNumber.isNotBlank()) {
              Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(
                  text = "WTG ${list.turbineNumber}",
                  style = MonoMetricStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  maxLines = 1,
                )
              }
            }
          }
        }
        Row {
          IconButton(onClick = onEdit, modifier = Modifier.size(40.dp)) {
            Icon(Icons.Rounded.Edit, contentDescription = "Editar lista", modifier = Modifier.size(18.dp))
          }
          if (canDelete) {
            IconButton(onClick = onDelete, modifier = Modifier.size(40.dp)) {
              Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar lista", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
            }
          }
        }
      }
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "${list.items.size} consumibles · $totalLogs registros",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = "Abrir lista →",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
          color = Color(0xFF059669),
        )
      }
    }
  }
}

@Composable
private fun ConsumableListLineCard(
  line: ConsumableListLineItem,
  liveInventoryItem: InventoryItem?,
  projectInventoryItem: ProjectInventoryItem?,
  onRecordUsage: () -> Unit,
  onChangeUnit: () -> Unit,
  onRemoveLine: () -> Unit,
  onRequestDeleteLog: (ConsumableUsageEntry) -> Unit,
) {
  val effectivePhoto = projectInventoryItem?.photoUrl?.takeIf { it.isNotBlank() }
    ?: liveInventoryItem?.photoUrl?.takeIf { it.isNotBlank() }
    ?: line.photoUrl
  val effectiveName = projectInventoryItem?.name?.takeIf { it.isNotBlank() }
    ?: liveInventoryItem?.name?.takeIf { it.isNotBlank() }
    ?: line.name
  val effectiveCode = projectInventoryItem?.code?.takeIf { it.isNotBlank() }
    ?: liveInventoryItem?.code?.takeIf { it.isNotBlank() }
    ?: line.code
  val effectiveBrand = projectInventoryItem?.brand?.takeIf { it.isNotBlank() }
    ?: liveInventoryItem?.brand?.takeIf { it.isNotBlank() }
    ?: line.brand
  val currentStock = projectInventoryItem?.quantity ?: liveInventoryItem?.quantity
  val stockSourceLabel = if (projectInventoryItem != null) "Proyecto" else "Bodega"
  val unitMeta = line.resolvedUnit
  val groupedDays = remember(line.logs) {
    line.logs
      .groupBy { it.dateKey.ifBlank { "sin-fecha" } }
      .entries
      .sortedByDescending { it.key }
  }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("consumable_line_${line.id}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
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
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          color = Color(0xFF059669).copy(alpha = 0.16f),
          shape = CircleShape,
          modifier = Modifier.size(30.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Text(
              text = "${line.seqOrder}",
              style = MonoMetricStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.ExtraBold),
              color = Color(0xFF059669),
            )
          }
        }

        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.size(44.dp),
        ) {
          InventoryPhotoView(
            photoUrl = effectivePhoto,
            contentDescription = effectiveName,
            fallbackIcon = Icons.Rounded.Widgets,
            fallbackTint = Color(0xFF0D9488),
            modifier = Modifier
              .fillMaxSize()
              .clip(RoundedCornerShape(10.dp)),
          )
        }

        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = effectiveName,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          val metaParts = listOfNotNull(
            effectiveBrand.takeIf { it.isNotBlank() },
            effectiveCode.takeIf { it.isNotBlank() }?.let { "Cód. $it" },
          )
          if (metaParts.isNotEmpty()) {
            Text(
              text = metaParts.joinToString(" · "),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        IconButton(onClick = onRemoveLine, modifier = Modifier.size(36.dp)) {
          Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = "Quitar de la lista",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(18.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(
          onClick = onChangeUnit,
          color = MaterialTheme.colorScheme.secondaryContainer,
          shape = RoundedCornerShape(999.dp),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(Icons.Rounded.SwapHoriz, contentDescription = null, modifier = Modifier.size(14.dp))
            Text(
              text = "Unidad: ${unitMeta.label}",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            )
          }
        }

        if (currentStock != null) {
          Surface(
            color = if (currentStock <= 0.0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(999.dp),
          ) {
            Text(
              text = "$stockSourceLabel: ${formatInventoryQuantity(currentStock)} ${unitMeta.shortLabel}",
              style = MonoMetricStyle.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = if (currentStock <= 0.0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
              ),
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }
      }

      if (groupedDays.isNotEmpty()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = "Consumo por día",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "Total acumulado: ${formatInventoryQuantity(line.totalConsumed)} ${unitMeta.shortLabel}",
              style = MonoMetricStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
              color = Color(0xFF059669),
            )
          }
          groupedDays.forEach { (dateKey, dayEntries) ->
            val dayTotal = dayEntries.sumOf { it.quantity }
            val dayLabel = dayEntries.firstOrNull()?.displayDate?.takeIf { it.isNotBlank() } ?: isoDateToDisplayDate(dateKey)
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
              shape = RoundedCornerShape(12.dp),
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
                    text = dayLabel,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                  )
                  Text(
                    text = "${formatInventoryQuantity(dayTotal)} ${unitMeta.shortLabel}",
                    style = MonoMetricStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                    color = Color(0xFF059669),
                  )
                }
                dayEntries.forEach { entry ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                  ) {
                    val desc = buildString {
                      append("• ${formatInventoryQuantity(entry.quantity)} ${entry.resolvedUnit.shortLabel}")
                      if (entry.processName.isNotBlank()) append(" · ${entry.processName}")
                      if (entry.recordedByName.isNotBlank()) append(" (${entry.recordedByName})")
                    }
                    Text(
                      text = desc,
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.weight(1f),
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(
                      onClick = { onRequestDeleteLog(entry) },
                      modifier = Modifier.size(28.dp),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Eliminar registro",
                        modifier = Modifier.size(14.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }

      Button(
        onClick = onRecordUsage,
        modifier = Modifier
          .fillMaxWidth()
          .height(44.dp)
          .testTag("record_usage_button_${line.id}"),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Registrar consumo del día")
      }
    }
  }
}

@Composable
private fun CreateOrEditConsumableListDialog(
  initialList: ConsumableList?,
  eligibleProjects: List<Project>,
  defaultProjectId: String,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onSave: (Project?, String, String) -> Unit,
) {
  val isEditing = initialList != null
  var name by remember(initialList?.id) { mutableStateOf(initialList?.name.orEmpty()) }
  var turbineNumber by remember(initialList?.id) { mutableStateOf(initialList?.turbineNumber.orEmpty()) }
  var selectedProjectId by remember(initialList?.id, defaultProjectId) {
    mutableStateOf(
      initialList?.projectId
        ?: defaultProjectId.takeIf { id -> eligibleProjects.any { it.id == id } }
        ?: eligibleProjects.firstOrNull()?.id.orEmpty()
    )
  }
  val selectedProject = eligibleProjects.firstOrNull { it.id == selectedProjectId }
  val canSave = !isMutating && name.trim().isNotEmpty() && (isEditing || selectedProject != null)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (isEditing) "Editar lista" else "Nueva lista de consumibles") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = { if (it.length <= 100) name = it },
          label = { Text("Nombre de la lista *") },
          placeholder = { Text("Ej. Laminación Pala A") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("consumable_list_name_input"),
        )

        if (!isEditing) {
          Text(
            text = "Proyecto asignado *",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            eligibleProjects.forEach { proj ->
              val isSelected = proj.id == selectedProjectId
              val label = if (proj.code.isNotBlank()) "${proj.code} · ${proj.name}" else proj.name
              FilterChip(
                selected = isSelected,
                onClick = { selectedProjectId = proj.id },
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        } else {
          Text(
            text = "Proyecto: ${initialList?.projectName.orEmpty()}",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        OutlinedTextField(
          value = turbineNumber,
          onValueChange = { if (it.length <= 60) turbineNumber = it },
          label = { Text("Número de turbina (Opcional)") },
          placeholder = { Text("Ej. WTG-04") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("consumable_list_turbine_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(selectedProject, name.trim(), turbineNumber.trim()) },
        enabled = canSave,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
        modifier = Modifier.testTag("consumable_list_save_button"),
      ) {
        Text(if (isEditing) "Guardar" else "Crear lista")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@Composable
private fun PickConsumablesForListDialog(
  inventoryItems: List<InventoryItem>,
  alreadyAddedInventoryIds: Set<String>,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onConfirmAdd: (List<InventoryItem>) -> Unit,
) {
  var searchQuery by remember { mutableStateOf("") }
  val hasConsumiblesCategory = remember(inventoryItems, alreadyAddedInventoryIds) {
    inventoryItems.any { it.resolvedCategory == InventoryCategory.CONSUMIBLES && it.id !in alreadyAddedInventoryIds }
  }
  var showAllCategories by remember(hasConsumiblesCategory) { mutableStateOf(!hasConsumiblesCategory) }
  var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }

  val filtered = remember(inventoryItems, alreadyAddedInventoryIds, searchQuery, showAllCategories) {
    val cleanQuery = searchQuery.trim().lowercase(Locale.ROOT)
    inventoryItems.filter { item ->
      item.id.isNotBlank() &&
        item.id !in alreadyAddedInventoryIds &&
        (showAllCategories || item.resolvedCategory == InventoryCategory.CONSUMIBLES) &&
        (
          cleanQuery.isBlank() ||
            item.name.lowercase(Locale.ROOT).contains(cleanQuery) ||
            item.code.lowercase(Locale.ROOT).contains(cleanQuery) ||
            item.brand.lowercase(Locale.ROOT).contains(cleanQuery)
          )
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Elegir consumibles") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = searchQuery,
          onValueChange = { searchQuery = it },
          placeholder = { Text("Buscar por nombre, código o marca...") },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = !showAllCategories,
            onClick = { showAllCategories = false },
            label = { Text("Consumibles") },
          )
          FilterChip(
            selected = showAllCategories,
            onClick = { showAllCategories = true },
            label = { Text("Todo el inventario") },
          )
        }
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .height(290.dp)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (filtered.isEmpty()) {
            Text(
              text = "No hay artículos disponibles para agregar con este filtro.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(12.dp),
            )
          } else {
            filtered.forEach { item ->
              val checked = item.id in selectedIds
              Surface(
                onClick = {
                  selectedIds = if (checked) selectedIds - item.id else selectedIds + item.id
                },
                color = if (checked) Color(0xFF059669).copy(alpha = 0.12f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                border = if (checked) BorderStroke(1.dp, Color(0xFF059669)) else null,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Checkbox(
                    checked = checked,
                    onCheckedChange = {
                      selectedIds = if (checked) selectedIds - item.id else selectedIds + item.id
                    },
                  )
                  Surface(
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.size(34.dp),
                    color = MaterialTheme.colorScheme.surface,
                  ) {
                    InventoryPhotoView(
                      photoUrl = item.photoUrl,
                      contentDescription = item.name,
                      fallbackIcon = Icons.Rounded.Widgets,
                      fallbackTint = Color(0xFF0D9488),
                      modifier = Modifier.fillMaxSize(),
                    )
                  }
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = item.name,
                      style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                      text = "Stock: ${formatInventoryQuantity(item.quantity)} ${item.resolvedUnit.shortLabel}" +
                        (if (item.brand.isNotBlank()) " · ${item.brand}" else "") +
                        (if (item.code.isNotBlank()) " · Cód. ${item.code}" else ""),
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
    },
    confirmButton = {
      val chosen = inventoryItems.filter { it.id in selectedIds }
      Button(
        onClick = { onConfirmAdd(chosen) },
        enabled = !isMutating && chosen.isNotEmpty(),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
      ) {
        Text("Agregar (${chosen.size})")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RecordConsumableUsageDialog(
  line: ConsumableListLineItem,
  liveInventoryItem: InventoryItem?,
  projectInventoryItem: ProjectInventoryItem?,
  recentProcesses: List<String>,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onSave: (dateKey: String, displayDate: String, qty: Double, unit: InventoryUnit, processName: String) -> Unit,
) {
  val (todayIso, todayDisplay) = remember { currentIsoAndDisplayDates(0) }
  var dateKey by remember(line.id) { mutableStateOf(todayIso) }
  var displayDate by remember(line.id) { mutableStateOf(todayDisplay) }
  var showDatePicker by remember { mutableStateOf(false) }

  var qtyText by remember(line.id) { mutableStateOf("1") }
  var selectedUnit by remember(line.id) { mutableStateOf(line.resolvedUnit) }
  var processName by remember(line.id) { mutableStateOf("") }

  val parsedQty = qtyText.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
  val currentStock = projectInventoryItem?.quantity ?: liveInventoryItem?.quantity
  val stockScopeLabel = if (projectInventoryItem != null) "en Proyecto" else "en Bodega"
  val processSuggestions = remember(recentProcesses) {
    (recentProcesses + DEFAULT_PROCESS_SUGGESTIONS).distinct()
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Registrar consumo · ${line.name}") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Fecha de consumo",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = dateKey == todayIso,
            onClick = {
              dateKey = todayIso
              displayDate = todayDisplay
            },
            label = { Text("Hoy ($todayDisplay)") },
          )
          OutlinedButton(
            onClick = { showDatePicker = true },
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp),
            modifier = Modifier.height(32.dp),
          ) {
            Icon(Icons.Rounded.CalendarToday, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (dateKey != todayIso) displayDate else "Otra fecha", style = MaterialTheme.typography.labelMedium)
          }
        }

        OutlinedTextField(
          value = qtyText,
          onValueChange = { raw ->
            val sanitized = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
            if (sanitized.count { it == '.' } <= 1 && sanitized.length <= 10) {
              qtyText = sanitized
            }
          },
          label = { Text("Cantidad consumida *") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("usage_quantity_input"),
        )

        Text(
          text = "Unidad de medida (puedes cambiarla aquí)",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          InventoryUnit.entries.forEach { u ->
            FilterChip(
              selected = selectedUnit == u,
              onClick = { selectedUnit = u },
              label = { Text(u.label) },
            )
          }
        }

        OutlinedTextField(
          value = processName,
          onValueChange = { if (it.length <= 80) processName = it },
          label = { Text("Proceso / etapa (opcional)") },
          placeholder = { Text("Ej. Laminación de Pala") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("usage_process_input"),
        )

        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          processSuggestions.forEach { proc ->
            FilterChip(
              selected = processName.equals(proc, ignoreCase = true),
              onClick = { processName = if (processName.equals(proc, ignoreCase = true)) "" else proc },
              label = { Text(proc) },
            )
          }
        }

        if (currentStock != null) {
          val remaining = max(0.0, currentStock - parsedQty)
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Stock $stockScopeLabel: ${formatInventoryQuantity(currentStock)} ${selectedUnit.shortLabel} → Quedará en: ${formatInventoryQuantity(remaining)} ${selectedUnit.shortLabel}",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(dateKey, displayDate, parsedQty, selectedUnit, processName.trim()) },
        enabled = !isMutating && parsedQty > 0.0,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
        modifier = Modifier.testTag("confirm_record_usage_button"),
      ) {
        Text("Descontar y guardar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )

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
              dateKey = fmtIso.format(d)
              displayDate = fmtDisp.format(d)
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
