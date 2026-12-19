@file:OptIn(ExperimentalLayoutApi::class)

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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatListBulleted
import androidx.compose.material.icons.rounded.Label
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
import androidx.compose.material3.minimumInteractiveComponentSize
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
import com.example.model.ConsumableAssignableScope
import com.example.model.ConsumableList
import com.example.model.ConsumableListLineItem
import com.example.model.ConsumableUsageEntry
import com.example.model.InventoryCategory
import com.example.model.InventoryItem
import com.example.model.InventoryUnit
import com.example.model.Project
import com.example.model.ProjectInventoryItem
import com.example.model.autoMatchConsumableLineToInventory
import com.example.model.formatInventoryQuantity
import com.example.model.normalizeConsumableAssignedStages
import com.example.model.resolveConsumableAssignableScope
import com.example.ui.theme.MonoMetricStyle
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max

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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ConsumableListsScreen(
  viewModel: ProjectsViewModel,
  eligibleProjects: List<Project>,
  currentUserEmail: String,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
  viewableProjects: List<Project> = eligibleProjects,
  isReadOnlyRole: Boolean = false,
) {
  val lists by viewModel.consumableListsState.collectAsStateWithLifecycle()
  val inventoryItems by viewModel.inventoryItemsState.collectAsStateWithLifecycle()
  val inventoryMovements by viewModel.inventoryMovementsState.collectAsStateWithLifecycle()
  val projectInventoryItems by viewModel.projectInventoryState.collectAsStateWithLifecycle()
  val customTemplates by viewModel.consumableTemplatesState.collectAsStateWithLifecycle()
  val projectTasks by viewModel.consumableProjectTasksState.collectAsStateWithLifecycle()
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
  val snackbarHostState = remember { SnackbarHostState() }

  var selectedProjectFilterId by remember { mutableStateOf("") }
  var selectedListId by remember { mutableStateOf<String?>(null) }
  var detailTab by remember(selectedListId) { mutableStateOf(0) } // 0 = Modo Lista, 1 = Modo Agregar
  var selectedStageFilter by remember(selectedListId) { mutableStateOf("") }
  var showCreateEditDialog by remember { mutableStateOf(false) }
  var editingMetaList by remember { mutableStateOf<ConsumableList?>(null) }
  var listToDelete by remember { mutableStateOf<ConsumableList?>(null) }
  var showPickConsumablesDialog by remember { mutableStateOf(false) }
  var showTemplatesDialog by remember { mutableStateOf(false) }
  var showExcelExportDialog by remember { mutableStateOf(false) }
  var showAddManualLineDialog by remember { mutableStateOf(false) }
  var showPromoteDraftDialog by remember { mutableStateOf(false) }
  var lineForUsageDialog by remember { mutableStateOf<ConsumableListLineItem?>(null) }
  var lineForUnitDialog by remember { mutableStateOf<ConsumableListLineItem?>(null) }
  var lineForStagesDialog by remember { mutableStateOf<ConsumableListLineItem?>(null) }
  var logPendingDelete by remember { mutableStateOf<Pair<ConsumableListLineItem, ConsumableUsageEntry>?>(null) }

  val editableProjectIds = remember(eligibleProjects, isReadOnlyRole) {
    if (isReadOnlyRole) emptySet() else eligibleProjects.map { it.id }.toSet()
  }
  val viewableProjectIds = remember(viewableProjects, eligibleProjects) {
    (viewableProjects + eligibleProjects).map { it.id }.toSet()
  }
  val canCreateLists = !isReadOnlyRole && eligibleProjects.isNotEmpty()

  val selectedList = remember(lists, selectedListId) {
    selectedListId?.let { target -> lists.firstOrNull { it.id == target } }
  }
  val listProject = remember(selectedList?.projectId, viewableProjects, eligibleProjects) {
    val pid = selectedList?.projectId.orEmpty()
    if (pid.isBlank()) null
    else (viewableProjects + eligibleProjects).firstOrNull { it.id == pid }
  }
  val assignableScope = remember(listProject, projectTasks) {
    resolveConsumableAssignableScope(listProject, projectTasks)
  }
  LaunchedEffect(selectedList?.projectId) {
    viewModel.setConsumableProjectTasksProjectId(selectedList?.projectId.orEmpty())
  }

  val canEditSelectedList = selectedList != null && !isReadOnlyRole && selectedList.projectId in editableProjectIds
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

  val scopedLists = remember(lists, viewableProjectIds) {
    lists.filter { it.projectId in viewableProjectIds }
  }
  val visibleLists = remember(scopedLists, selectedProjectFilterId) {
    if (selectedProjectFilterId.isBlank()) scopedLists
    else scopedLists.filter { it.projectId == selectedProjectFilterId }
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
          IconButton(
            onClick = { showExcelExportDialog = true },
            modifier = Modifier
              .size(48.dp)
              .testTag("consumables_export_excel_button"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = "Exportar a Excel")
          }
          if (selectedList != null && canEditSelectedList) {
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
      if (selectedList == null && canCreateLists) {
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
        if (isReadOnlyRole) {
          item {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer,
              shape = RoundedCornerShape(14.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier
                .fillMaxWidth()
                .testTag("consumable_bodeguero_readonly_banner"),
            ) {
              Text(
                text = "Modo solo lectura (Bodeguero): puedes consultar listas y consumos, pero solo Técnicos, Supervisores y Admin asignados al proyecto pueden crear listas o marcar consumos.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(12.dp),
              )
            }
          }
        }
        val filterProjects = if (isReadOnlyRole) viewableProjects else eligibleProjects
        if (filterProjects.size > 1) {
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
                label = { Text("Todos (${scopedLists.size})") },
              )
              filterProjects.forEach { proj ->
                val count = scopedLists.count { it.projectId == proj.id }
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

        if (!isReadOnlyRole && eligibleProjects.isEmpty()) {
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
                  text = "Cuando estés asignado a un proyecto como Técnico, Bodeguero temporal, Supervisor o Administrativo Gold/Platinum podrás crear listas de consumibles.",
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
                  text = if (isReadOnlyRole) {
                    "Cuando los equipos de proyecto creen listas y registren consumos, podrás consultarlos aquí en modo lectura."
                  } else {
                    "Crea una o varias listas para registrar los consumos diarios por proyecto, turbina o proceso."
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  textAlign = TextAlign.Center,
                )
                if (canCreateLists) {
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
          }
        } else {
          items(visibleLists, key = { it.id }) { list ->
            val canEditCard = !isReadOnlyRole && list.projectId in editableProjectIds
            val proj = eligibleProjects.firstOrNull { it.id == list.projectId }
            val canDelete = canEditCard && (
              list.createdByEmail.equals(currentUserEmail, ignoreCase = true) ||
                (proj?.isAdmin(currentUserEmail, "") == true)
              )
            ConsumableListSummaryCard(
              list = list,
              canEdit = canEditCard,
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
      val totalLogsCount = remember(orderedLines) { orderedLines.sumOf { it.logs.size } }
      val consumedItemsCount = remember(orderedLines) { orderedLines.count { it.totalConsumed > 0.0 } }
      val totalsByUnit = remember(orderedLines) {
        orderedLines
          .filter { it.totalConsumed > 0.0 }
          .groupBy { it.resolvedUnit.shortLabel }
          .mapValues { (_, group) -> group.sumOf { it.totalConsumed } }
      }
      val filterStageOptions = remember(assignableScope, orderedLines) {
        (orderedLines.flatMap { it.resolvedAssignedStages } + assignableScope.options)
          .map { it.trim() }
          .filter { it.isNotBlank() }
          .distinctBy { it.lowercase(Locale.ROOT) }
      }
      val unassignedCount = remember(orderedLines) {
        orderedLines.count { it.resolvedAssignedStages.isEmpty() }
      }
      val filteredListLines = remember(orderedLines, selectedStageFilter) {
        when {
          selectedStageFilter.isBlank() -> orderedLines
          selectedStageFilter == "__UNASSIGNED__" -> orderedLines.filter { it.resolvedAssignedStages.isEmpty() }
          else -> orderedLines.filter { line ->
            line.resolvedAssignedStages.any { it.equals(selectedStageFilter, ignoreCase = true) }
          }
        }
      }

      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = detailTab == 0,
            onClick = { detailTab = 0 },
            leadingIcon = {
              Icon(Icons.Rounded.FormatListBulleted, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            label = { Text("Modo Lista (${orderedLines.size})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier
              .weight(1f)
              .testTag("consumable_mode_list"),
          )
          FilterChip(
            selected = detailTab == 1,
            onClick = { detailTab = 1 },
            leadingIcon = {
              Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(16.dp))
            },
            label = { Text("Modo Agregar", maxLines = 1, overflow = TextOverflow.Ellipsis) },
            modifier = Modifier
              .weight(1f)
              .testTag("consumable_mode_add"),
          )
        }

        if (detailTab == 0) {
          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            // Consolidated totals summary card
            item {
              Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, Color(0xFF059669).copy(alpha = 0.35f)),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("consumable_list_totals_summary"),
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
                    Text(
                      text = "Totales consumidos hasta el momento",
                      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    )
                    Surface(
                      color = if (selectedList.draft) Color(0xFFD97706).copy(alpha = 0.14f) else Color(0xFF059669).copy(alpha = 0.14f),
                      shape = RoundedCornerShape(999.dp),
                    ) {
                      Text(
                        text = if (selectedList.draft) "En terreno" else "Con stock",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (selectedList.draft) Color(0xFFB45309) else Color(0xFF059669),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                      )
                    }
                  }
                  Text(
                    text = "${orderedLines.size} ítems · $consumedItemsCount con consumo · $totalLogsCount registro(s)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  if (totalsByUnit.isNotEmpty()) {
                    FlowRow(
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                      verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      totalsByUnit.forEach { (unitLbl, sum) ->
                        Surface(
                          color = Color(0xFF059669).copy(alpha = 0.12f),
                          shape = RoundedCornerShape(8.dp),
                          border = BorderStroke(1.dp, Color(0xFF059669).copy(alpha = 0.3f)),
                        ) {
                          Text(
                            text = "${formatInventoryQuantity(sum)} $unitLbl",
                            style = MonoMetricStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.ExtraBold),
                            color = Color(0xFF059669),
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                          )
                        }
                      }
                    }
                  }
                  if (selectedList.draft && canEditSelectedList) {
                    Button(
                      onClick = { showPromoteDraftDialog = true },
                      enabled = !isMutating,
                      colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706), contentColor = Color.White),
                      shape = RoundedCornerShape(12.dp),
                      modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("promote_draft_consumable_list_button"),
                    ) {
                      Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("Vincular con stock de Bodega")
                    }
                  }
                }
              }
            }

            if (!canEditSelectedList) {
              item {
                Surface(
                  color = MaterialTheme.colorScheme.secondaryContainer,
                  shape = RoundedCornerShape(14.dp),
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = "Modo solo lectura: el Bodeguero puede consultar los totales y etapas asignadas sin modificar consumos.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(12.dp),
                  )
                }
              }
            }

            if (orderedLines.isNotEmpty()) {
              item {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                  Text(
                    text = "Filtrar por ${assignableScope.categoryTitle.lowercase()}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                  ) {
                    FilterChip(
                      selected = selectedStageFilter.isBlank(),
                      onClick = { selectedStageFilter = "" },
                      label = { Text("Todos (${orderedLines.size})") },
                    )
                    filterStageOptions.forEach { st ->
                      val count = orderedLines.count { line ->
                        line.resolvedAssignedStages.any { it.equals(st, ignoreCase = true) }
                      }
                      if (count > 0 || assignableScope.options.any { it.equals(st, ignoreCase = true) }) {
                        FilterChip(
                          selected = selectedStageFilter.equals(st, ignoreCase = true),
                          onClick = {
                            selectedStageFilter = if (selectedStageFilter.equals(st, ignoreCase = true)) "" else st
                          },
                          label = { Text(if (count > 0) "$st ($count)" else st, maxLines = 1) },
                        )
                      }
                    }
                    if (unassignedCount > 0) {
                      FilterChip(
                        selected = selectedStageFilter == "__UNASSIGNED__",
                        onClick = {
                          selectedStageFilter = if (selectedStageFilter == "__UNASSIGNED__") "" else "__UNASSIGNED__"
                        },
                        label = { Text("Sin asignar ($unassignedCount)") },
                      )
                    }
                  }
                }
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
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Widgets,
                      contentDescription = null,
                      tint = Color(0xFF059669),
                      modifier = Modifier.size(40.dp),
                    )
                    Text(
                      text = "Sin consumibles registrados todavía",
                      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                      text = "Cambia a Modo Agregar para incorporar materiales y registrar consumos.",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      textAlign = TextAlign.Center,
                    )
                    if (canEditSelectedList) {
                      Button(
                        onClick = { detailTab = 1 },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
                        modifier = Modifier.height(48.dp),
                      ) {
                        Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ir a Modo Agregar")
                      }
                    }
                  }
                }
              }
            } else if (filteredListLines.isEmpty()) {
              item {
                Surface(
                  color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                  shape = RoundedCornerShape(14.dp),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Text(
                    text = "Ningún consumible coincide con el filtro seleccionado.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(16.dp),
                  )
                }
              }
            } else {
              items(filteredListLines, key = { it.id }) { line ->
                val liveInv = inventoryById[line.inventoryItemId]
                val projInv = projectStockByInvId[line.inventoryItemId]
                ConsumableListLineCard(
                  line = line,
                  assignableScope = assignableScope,
                  isDraftList = selectedList.draft,
                  liveInventoryItem = liveInv,
                  projectInventoryItem = projInv,
                  canEdit = canEditSelectedList,
                  onAssignStages = { lineForStagesDialog = line },
                  onRecordUsage = { lineForUsageDialog = line },
                  onChangeUnit = { lineForUnitDialog = line },
                  onRemoveLine = { viewModel.removeItemFromConsumableList(selectedList, line.id) },
                  onRequestDeleteLog = { entry -> logPendingDelete = line to entry },
                )
              }
            }
          }
        } else {
          ConsumableDailySheetView(
            list = selectedList,
            orderedLines = orderedLines,
            assignableScope = assignableScope,
            inventoryById = inventoryById,
            projectStockByInvId = projectStockByInvId,
            canEdit = canEditSelectedList,
            isMutating = isMutating,
            onSaveBatch = { dateKey, displayDate, defaultProcessName, draftInputs, onCleared ->
              viewModel.recordConsumableUsageBatch(
                list = selectedList,
                dateKey = dateKey,
                displayDate = displayDate,
                defaultProcessName = defaultProcessName,
                draftInputs = draftInputs,
              ) {
                onCleared()
              }
            },
            onQuickAddMaterial = { name, unit, initialQty, dateKey, displayDate, processName, note, stages, onDone ->
              viewModel.quickAddConsumableLineAndMaybeRecord(
                list = selectedList,
                name = name,
                unit = unit,
                initialQuantity = initialQty,
                dateKey = dateKey,
                displayDate = displayDate,
                processName = processName,
                note = note,
                assignedStages = stages,
              ) {
                onDone()
              }
            },
            onAssignLineStages = { line -> lineForStagesDialog = line },
            onOpenTemplatesDialog = { showTemplatesDialog = true },
            onOpenPickFromWarehouse = { showPickConsumablesDialog = true },
            onChangeUnit = { line -> lineForUnitDialog = line },
            onEditListMeta = {
              editingMetaList = selectedList
              showCreateEditDialog = true
            },
            onPromoteToStock = { showPromoteDraftDialog = true },
          )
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
      onSave = { project, name, turbine, isDraft ->
        val editing = editingMetaList
        if (editing == null && project != null) {
          viewModel.createConsumableList(project, name, turbine, draft = isDraft) { createdId ->
            showCreateEditDialog = false
            editingMetaList = null
            selectedListId = createdId
            detailTab = 1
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
      assignableScope = assignableScope,
      isMutating = isMutating,
      onDismiss = { showPickConsumablesDialog = false },
      onConfirmAdd = { chosen, chosenStages ->
        viewModel.addItemsToConsumableList(selectedList, chosen, chosenStages) {
          showPickConsumablesDialog = false
        }
      },
    )
  }

  val usageTarget = lineForUsageDialog
  if (usageTarget != null && selectedList != null) {
    val liveInv = inventoryById[usageTarget.inventoryItemId]
    val projInv = projectStockByInvId[usageTarget.inventoryItemId]
    RecordConsumableUsageDialog(
      line = usageTarget,
      assignableScope = assignableScope,
      isDraftList = selectedList.draft,
      liveInventoryItem = liveInv,
      projectInventoryItem = projInv,
      isMutating = isMutating,
      onDismiss = { lineForUsageDialog = null },
      onSave = { dateKey, displayDate, qty, unit, processName, chosenStages ->
        viewModel.recordConsumableUsage(
          list = selectedList,
          lineItemId = usageTarget.id,
          dateKey = dateKey,
          displayDate = displayDate,
          quantity = qty,
          unit = unit,
          processName = processName,
          currentInventoryQtyHint = projInv?.quantity ?: liveInv?.quantity,
          assignedStages = chosenStages,
        ) {
          lineForUsageDialog = null
        }
      },
    )
  }

  val stageAssignTarget = lineForStagesDialog
  if (stageAssignTarget != null && selectedList != null) {
    AssignConsumableStagesDialog(
      line = stageAssignTarget,
      assignableScope = assignableScope,
      isMutating = isMutating,
      onDismiss = { lineForStagesDialog = null },
      onSave = { nextStages ->
        viewModel.updateConsumableLineAssignedStages(selectedList, stageAssignTarget.id, nextStages) {
          lineForStagesDialog = null
        }
      },
    )
  }

  if (showAddManualLineDialog && selectedList != null) {
    AddManualConsumableLineDialog(
      assignableScope = assignableScope,
      isMutating = isMutating,
      onDismiss = { showAddManualLineDialog = false },
      onAdd = { name, code, brand, unit, chosenStages ->
        viewModel.addManualItemToConsumableList(selectedList, name, code, brand, unit, chosenStages) {
          showAddManualLineDialog = false
        }
      },
    )
  }

  if (showPromoteDraftDialog && selectedList != null && selectedList.draft) {
    PromoteDraftConsumableListDialog(
      list = selectedList,
      inventoryItems = inventoryItems,
      projectInventoryItems = projectInventoryItems.filter { it.projectId == selectedList.projectId },
      isMutating = isMutating,
      onDismiss = { showPromoteDraftDialog = false },
      onConfirmPromote = { resolvedLinks ->
        viewModel.promoteConsumableListToOriginal(selectedList, resolvedLinks) {
          showPromoteDraftDialog = false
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
    val shouldRestore = !selectedList.draft && line.inventoryItemId.isNotBlank()
    AlertDialog(
      onDismissRequest = { logPendingDelete = null },
      title = { Text("Eliminar registro de consumo") },
      text = {
        Text(
          if (shouldRestore) {
            "¿Quitar el registro de ${formatInventoryQuantity(entry.quantity)} ${entry.resolvedUnit.shortLabel} (${entry.displayDate}) y devolver esa cantidad al stock de Bodega?"
          } else {
            "¿Quitar el registro de ${formatInventoryQuantity(entry.quantity)} ${entry.resolvedUnit.shortLabel} (${entry.displayDate}) de esta planilla?"
          }
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.deleteConsumableUsageLog(selectedList, line.id, entry.id, restoreStock = shouldRestore)
            logPendingDelete = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) { Text(if (shouldRestore) "Eliminar y devolver stock" else "Eliminar") }
      },
      dismissButton = {
        TextButton(onClick = { logPendingDelete = null }) { Text("Cancelar") }
      },
    )
  }

  if (showTemplatesDialog && selectedList != null) {
    ConsumableTemplatesSheetDialog(
      customTemplates = customTemplates,
      isMutating = isMutating,
      onDismiss = { showTemplatesDialog = false },
      onApplyTemplateItems = { itemsToAdd ->
        viewModel.bulkAddConsumableLines(selectedList, itemsToAdd) {
          showTemplatesDialog = false
        }
      },
      onSaveCustomTemplate = { tplName, desc, catLbl, itemsToSave ->
        viewModel.saveConsumableTemplate(
          name = tplName,
          description = desc,
          categoryLabel = catLbl,
          items = itemsToSave,
        )
      },
      onDeleteCustomTemplate = { tpl ->
        viewModel.deleteConsumableTemplate(tpl.id, tpl.name)
      },
    )
  }

  if (showExcelExportDialog) {
    InventoryExcelExportDialog(
      initialProjectId = selectedList?.projectId ?: selectedProjectFilterId,
      projects = viewableProjects.ifEmpty { eligibleProjects },
      inventoryItems = inventoryItems,
      inventoryMovements = inventoryMovements,
      projectInventoryItems = projectInventoryItems,
      consumableLists = lists,
      onDismiss = { showExcelExportDialog = false },
    )
  }
}

@Composable
private fun ConsumableListSummaryCard(
  list: ConsumableList,
  canEdit: Boolean,
  canDelete: Boolean,
  onOpen: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
) {
  val totalLogs = list.items.sumOf { it.logs.size }
  val accentColor = if (list.draft) Color(0xFFD97706) else Color(0xFF059669)
  Card(
    onClick = onOpen,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("consumable_list_card_${list.id}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, accentColor.copy(alpha = if (list.draft) 0.5f else 0.3f)),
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
              color = accentColor.copy(alpha = 0.14f),
              shape = RoundedCornerShape(8.dp),
            ) {
              Text(
                text = if (list.projectCode.isNotBlank()) "${list.projectCode} · ${list.projectName}" else list.projectName,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = accentColor,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (list.draft) {
              Surface(
                color = Color(0xFFF59E0B).copy(alpha = 0.18f),
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(
                  text = "Control en terreno",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.ExtraBold),
                  color = Color(0xFFB45309),
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                  maxLines = 1,
                )
              }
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
        if (canEdit || canDelete) {
          Row {
            if (canEdit) {
              IconButton(onClick = onEdit) {
                Icon(Icons.Rounded.Edit, contentDescription = "Editar lista", modifier = Modifier.size(18.dp))
              }
            }
            if (canDelete) {
              IconButton(onClick = onDelete) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar lista", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(18.dp))
              }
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ConsumableListLineCard(
  line: ConsumableListLineItem,
  assignableScope: ConsumableAssignableScope,
  isDraftList: Boolean,
  liveInventoryItem: InventoryItem?,
  projectInventoryItem: ProjectInventoryItem?,
  canEdit: Boolean,
  onAssignStages: () -> Unit,
  onRecordUsage: () -> Unit,
  onChangeUnit: () -> Unit,
  onRemoveLine: () -> Unit,
  onRequestDeleteLog: (ConsumableUsageEntry) -> Unit,
) {
  var showDailyDetails by remember(line.id) { mutableStateOf(false) }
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
  val lineStages = line.resolvedAssignedStages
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
    border = BorderStroke(
      1.dp,
      if (line.totalConsumed > 0.0) Color(0xFF059669).copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant,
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
          modifier = Modifier.size(42.dp),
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

        // Total consumed metric badge
        Surface(
          color = if (line.totalConsumed > 0.0) {
            Color(0xFF059669).copy(alpha = 0.14f)
          } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
          },
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(
            1.dp,
            if (line.totalConsumed > 0.0) Color(0xFF059669).copy(alpha = 0.4f) else MaterialTheme.colorScheme.outlineVariant,
          ),
        ) {
          Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.End,
          ) {
            Text(
              text = "${formatInventoryQuantity(line.totalConsumed)} ${unitMeta.shortLabel}",
              style = MonoMetricStyle.copy(fontSize = 14.sp, fontWeight = FontWeight.ExtraBold),
              color = if (line.totalConsumed > 0.0) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "Total consumido",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        if (canEdit) {
          IconButton(onClick = onRemoveLine) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = "Quitar de la lista",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (canEdit) {
          Surface(
            onClick = onChangeUnit,
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier.minimumInteractiveComponentSize(),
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
        } else {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(999.dp),
          ) {
            Text(
              text = "Unidad: ${unitMeta.label}",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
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
        } else if (line.inventoryItemId.isBlank()) {
          Surface(
            color = Color(0xFFF59E0B).copy(alpha = 0.16f),
            shape = RoundedCornerShape(999.dp),
          ) {
            Text(
              text = "Provisional (sin vínculo en Bodega)",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = Color(0xFFB45309),
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }
      }

      // Assigned repair stages / turbine cleaning parts section
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "${assignableScope.categoryTitle}:",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (lineStages.isEmpty()) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "Sin asignar",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
              )
            }
          } else {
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
                  modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                )
              }
            }
          }
          if (canEdit) {
            Surface(
              onClick = onAssignStages,
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
              shape = RoundedCornerShape(999.dp),
              modifier = Modifier
                .minimumInteractiveComponentSize()
                .testTag("assign_stages_button_${line.id}"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(Icons.Rounded.Label, contentDescription = null, modifier = Modifier.size(13.dp))
                Text(
                  text = if (lineStages.isEmpty()) "Asignar" else "Editar",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                )
              }
            }
          }
        }
      }

      if (groupedDays.isNotEmpty()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(8.dp))
            .clickable { showDailyDetails = !showDailyDetails }
            .padding(horizontal = 4.dp, vertical = 4.dp),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Detalle por día (${line.logs.size} registro${if (line.logs.size == 1) "" else "s"})",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Icon(
            imageVector = if (showDailyDetails) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (showDailyDetails) "Ocultar detalle" else "Ver detalle",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
          )
        }
        if (showDailyDetails) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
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
                      val stageLabel = entry.processName.trim().ifBlank { entry.resolvedAssignedLabels.joinToString(" · ") }
                      val desc = buildString {
                        append("• ${formatInventoryQuantity(entry.quantity)} ${entry.resolvedUnit.shortLabel}")
                        if (stageLabel.isNotBlank()) append(" · $stageLabel")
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
                      if (canEdit) {
                        IconButton(onClick = { onRequestDeleteLog(entry) }) {
                          Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Eliminar registro",
                            modifier = Modifier.size(16.dp),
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
        }
      }

      if (canEdit) {
        OutlinedButton(
          onClick = onRecordUsage,
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("record_usage_button_${line.id}"),
          shape = RoundedCornerShape(12.dp),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (isDraftList) "Registrar consumo rápido" else "Registrar consumo y descontar")
        }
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
  onSave: (Project?, String, String, Boolean) -> Unit,
) {
  val isEditing = initialList != null
  var name by remember(initialList?.id) { mutableStateOf(initialList?.name.orEmpty()) }
  var turbineNumber by remember(initialList?.id) { mutableStateOf(initialList?.turbineNumber.orEmpty()) }
  var isDraftMode by remember(initialList?.id) { mutableStateOf(initialList?.draft == true) }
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

        if (!isEditing) {
          Text(
            text = "Modo de lista",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilterChip(
              selected = !isDraftMode,
              onClick = { isDraftMode = false },
              label = { Text("Descontar de Stock") },
              modifier = Modifier
                .weight(1f)
                .testTag("consumable_list_mode_original"),
            )
            FilterChip(
              selected = isDraftMode,
              onClick = { isDraftMode = true },
              label = { Text("Control en terreno") },
              modifier = Modifier
                .weight(1f)
                .testTag("consumable_list_mode_draft"),
            )
          }
          Text(
            text = if (isDraftMode) {
              "Modo Control en terreno: registra consumos diarios sin descontar inventario, y luego vincúlalo cuando cargues el stock."
            } else {
              "Descontar de Stock: cada consumo diario descuenta automáticamente del stock en Proyecto o Bodega."
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(selectedProject, name.trim(), turbineNumber.trim(), isDraftMode) },
        enabled = canSave,
        colors = ButtonDefaults.buttonColors(
          containerColor = if (isDraftMode && !isEditing) Color(0xFFD97706) else Color(0xFF059669),
        ),
        modifier = Modifier.testTag("consumable_list_save_button"),
      ) {
        Text(
          when {
            isEditing -> "Guardar"
            isDraftMode -> "Crear planilla"
            else -> "Crear lista"
          }
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssignConsumableStagesDialog(
  line: ConsumableListLineItem,
  assignableScope: ConsumableAssignableScope,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onSave: (List<String>) -> Unit,
) {
  var selectedStages by remember(line.id) { mutableStateOf(line.resolvedAssignedStages) }
  var customStageInput by remember(line.id) { mutableStateOf("") }
  val allOptions = remember(assignableScope, selectedStages) {
    (assignableScope.options + selectedStages)
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .distinctBy { it.lowercase(Locale.ROOT) }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(assignableScope.categoryTitle)
        Text(
          text = line.name,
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
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Marca una o varias opciones donde se utiliza este consumible:",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        allOptions.forEach { option ->
          val checked = selectedStages.any { it.equals(option, ignoreCase = true) }
          Surface(
            onClick = {
              selectedStages = if (checked) {
                selectedStages.filterNot { it.equals(option, ignoreCase = true) }
              } else {
                normalizeConsumableAssignedStages(selectedStages + option)
              }
            },
            color = if (checked) Color(0xFF0D9488).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            shape = RoundedCornerShape(10.dp),
            border = if (checked) BorderStroke(1.dp, Color(0xFF0D9488)) else null,
            modifier = Modifier
              .fillMaxWidth()
              .minimumInteractiveComponentSize(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Checkbox(
                checked = checked,
                onCheckedChange = {
                  selectedStages = if (checked) {
                    selectedStages.filterNot { it.equals(option, ignoreCase = true) }
                  } else {
                    normalizeConsumableAssignedStages(selectedStages + option)
                  }
                },
              )
              Text(
                text = option,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          OutlinedTextField(
            value = customStageInput,
            onValueChange = { customStageInput = it.take(80) },
            label = { Text("Agregar otra ${assignableScope.itemSingular.lowercase()}") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          FilledTonalButton(
            onClick = {
              val clean = customStageInput.trim()
              if (clean.isNotBlank()) {
                selectedStages = normalizeConsumableAssignedStages(selectedStages + clean)
                customStageInput = ""
              }
            },
            enabled = customStageInput.trim().isNotBlank(),
            modifier = Modifier.height(48.dp),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "Añadir")
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(selectedStages) },
        enabled = !isMutating,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
        modifier = Modifier.testTag("confirm_assign_stages_button"),
      ) {
        Text("Guardar (${selectedStages.size})")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PickConsumablesForListDialog(
  inventoryItems: List<InventoryItem>,
  alreadyAddedInventoryIds: Set<String>,
  assignableScope: ConsumableAssignableScope,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onConfirmAdd: (List<InventoryItem>, List<String>) -> Unit,
) {
  var searchQuery by remember { mutableStateOf("") }
  val hasConsumiblesCategory = remember(inventoryItems, alreadyAddedInventoryIds) {
    inventoryItems.any { it.resolvedCategory == InventoryCategory.CONSUMIBLES && it.id !in alreadyAddedInventoryIds }
  }
  var showAllCategories by remember(hasConsumiblesCategory) { mutableStateOf(!hasConsumiblesCategory) }
  var selectedIds by remember { mutableStateOf<Set<String>>(emptySet()) }
  var selectedStages by remember { mutableStateOf<List<String>>(emptyList()) }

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
        Text(
          text = "Asignar a ${assignableScope.categoryTitle.lowercase()} (opcional):",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          assignableScope.options.forEach { st ->
            val checked = selectedStages.any { it.equals(st, ignoreCase = true) }
            FilterChip(
              selected = checked,
              onClick = {
                selectedStages = if (checked) {
                  selectedStages.filterNot { it.equals(st, ignoreCase = true) }
                } else {
                  selectedStages + st
                }
              },
              label = { Text(st, maxLines = 1) },
            )
          }
        }
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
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
        onClick = { onConfirmAdd(chosen, selectedStages) },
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun RecordConsumableUsageDialog(
  line: ConsumableListLineItem,
  assignableScope: ConsumableAssignableScope,
  isDraftList: Boolean,
  liveInventoryItem: InventoryItem?,
  projectInventoryItem: ProjectInventoryItem?,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onSave: (
    dateKey: String,
    displayDate: String,
    qty: Double,
    unit: InventoryUnit,
    processName: String,
    assignedStages: List<String>,
  ) -> Unit,
) {
  val (todayIso, todayDisplay) = remember { currentIsoAndDisplayDates(0) }
  var dateKey by remember(line.id) { mutableStateOf(todayIso) }
  var displayDate by remember(line.id) { mutableStateOf(todayDisplay) }
  var showDatePicker by remember { mutableStateOf(false) }

  var qtyText by remember(line.id) { mutableStateOf("1") }
  var selectedUnit by remember(line.id) { mutableStateOf(line.resolvedUnit) }
  var selectedStages by remember(line.id) { mutableStateOf(line.resolvedAssignedStages) }
  var processName by remember(line.id) { mutableStateOf("") }

  val parsedQty = qtyText.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
  val currentStock = projectInventoryItem?.quantity ?: liveInventoryItem?.quantity
  val stockScopeLabel = if (projectInventoryItem != null) "en Proyecto" else "en Bodega"
  val stageOptions = remember(assignableScope, selectedStages) {
    (assignableScope.options + selectedStages)
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .distinctBy { it.lowercase(Locale.ROOT) }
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
            modifier = Modifier.height(48.dp),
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

        Text(
          text = "${assignableScope.categoryTitle} (selección múltiple)",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        FlowRow(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          stageOptions.forEach { st ->
            val checked = selectedStages.any { it.equals(st, ignoreCase = true) }
            FilterChip(
              selected = checked,
              onClick = {
                selectedStages = if (checked) {
                  selectedStages.filterNot { it.equals(st, ignoreCase = true) }
                } else {
                  selectedStages + st
                }
              },
              label = { Text(st) },
            )
          }
        }

        OutlinedTextField(
          value = processName,
          onValueChange = { if (it.length <= 80) processName = it },
          label = { Text("Detalle / observación de etapa (opcional)") },
          placeholder = { Text(selectedStages.joinToString(" · ").ifBlank { "Ej. Pala A" }) },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("usage_process_input"),
        )

        if (isDraftList) {
          Surface(
            color = Color(0xFFF59E0B).copy(alpha = 0.16f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Modo Borrador: este registro se guardará sin descontar stock hasta que pases la lista a Original.",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = Color(0xFFB45309),
              modifier = Modifier.padding(10.dp),
            )
          }
        } else if (currentStock != null) {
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
        onClick = {
          val finalProc = processName.trim().ifBlank { selectedStages.joinToString(" · ") }.take(80)
          onSave(dateKey, displayDate, parsedQty, selectedUnit, finalProc, selectedStages)
        },
        enabled = !isMutating && parsedQty > 0.0,
        colors = ButtonDefaults.buttonColors(
          containerColor = if (isDraftList) Color(0xFFD97706) else Color(0xFF059669),
        ),
        modifier = Modifier.testTag("confirm_record_usage_button"),
      ) {
        Text(if (isDraftList) "Guardar en Borrador" else "Descontar y guardar")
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

@Composable
private fun AddManualConsumableLineDialog(
  assignableScope: ConsumableAssignableScope,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onAdd: (name: String, code: String, brand: String, unit: InventoryUnit, assignedStages: List<String>) -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var brand by remember { mutableStateOf("") }
  var code by remember { mutableStateOf("") }
  var unit by remember { mutableStateOf(InventoryUnit.UNID) }
  var selectedStages by remember { mutableStateOf<List<String>>(emptyList()) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Agregar ítem provisional (Borrador)") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Úsalo mientras cargas este material en Bodega. Luego podrás vincularlo automáticamente al pasar a Original.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = name,
          onValueChange = { if (it.length <= 80) name = it },
          label = { Text("Nombre del material *") },
          placeholder = { Text("Ej. SikaForce 800 Red") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("manual_consumable_name_input"),
        )
        OutlinedTextField(
          value = brand,
          onValueChange = { if (it.length <= 60) brand = it },
          label = { Text("Marca (opcional)") },
          placeholder = { Text("Ej. Sika") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = code,
          onValueChange = { if (it.length <= 40) code = it },
          label = { Text("Código / Lote (opcional)") },
          placeholder = { Text("Ej. 523149") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Text(
          text = "Unidad de medida",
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
              selected = unit == u,
              onClick = { unit = u },
              label = { Text(u.label) },
            )
          }
        }
        Text(
          text = "${assignableScope.categoryTitle} (opcional)",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          assignableScope.options.forEach { st ->
            val checked = selectedStages.any { it.equals(st, ignoreCase = true) }
            FilterChip(
              selected = checked,
              onClick = {
                selectedStages = if (checked) {
                  selectedStages.filterNot { it.equals(st, ignoreCase = true) }
                } else {
                  selectedStages + st
                }
              },
              label = { Text(st) },
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onAdd(name.trim(), code.trim(), brand.trim(), unit, selectedStages) },
        enabled = !isMutating && name.trim().isNotEmpty(),
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFD97706)),
        modifier = Modifier.testTag("confirm_add_manual_consumable_button"),
      ) {
        Text("Agregar al Borrador")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@Composable
private fun PromoteDraftConsumableListDialog(
  list: ConsumableList,
  inventoryItems: List<InventoryItem>,
  projectInventoryItems: List<ProjectInventoryItem>,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onConfirmPromote: (Map<String, String>) -> Unit,
) {
  val inventoryById = remember(inventoryItems) { inventoryItems.associateBy { it.id } }
  var resolvedLinks by remember(list.id, inventoryItems) {
    mutableStateOf(
      list.items.associate { line ->
        line.id to autoMatchConsumableLineToInventory(line, inventoryItems, projectInventoryItems)
      }
    )
  }
  var pickingLine by remember { mutableStateOf<ConsumableListLineItem?>(null) }

  val linkedLinesCount = list.items.count { !resolvedLinks[it.id].isNullOrBlank() }
  val linesToDeductCount = list.items.count { !resolvedLinks[it.id].isNullOrBlank() && it.totalConsumed > 0.0 }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Pasar a Original y descontar") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Revisa los vínculos de cada material con Bodega. Al confirmar, la lista pasará a Original y descontará el total acumulado de los ítems vinculados.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f),
          shape = RoundedCornerShape(10.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "$linkedLinesCount/${list.items.size} vinculados · $linesToDeductCount con consumo a descontar",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          )
        }
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .height(270.dp)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          list.items.forEach { line ->
            val matchedId = resolvedLinks[line.id].orEmpty()
            val matchedInv = matchedId.takeIf { it.isNotBlank() }?.let { inventoryById[it] }
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(
                1.dp,
                if (matchedInv != null) Color(0xFF059669).copy(alpha = 0.5f) else Color(0xFFD97706).copy(alpha = 0.45f),
              ),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = line.name,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = "Consumo acumulado: ${formatInventoryQuantity(line.totalConsumed)} ${line.resolvedUnit.shortLabel}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = if (matchedInv != null) {
                      "Vínculo: ${matchedInv.name}${if (matchedInv.brand.isNotBlank()) " · ${matchedInv.brand}" else ""}"
                    } else {
                      "Sin vínculo en Bodega (no descuenta)"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = if (matchedInv != null) Color(0xFF059669) else Color(0xFFB45309),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                OutlinedButton(
                  onClick = { pickingLine = line },
                  contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                  modifier = Modifier.height(36.dp),
                ) {
                  Text(if (matchedInv != null) "Cambiar" else "Vincular")
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirmPromote(resolvedLinks) },
        enabled = !isMutating,
        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF059669)),
        modifier = Modifier.testTag("confirm_promote_draft_button"),
      ) {
        Text("Pasar a Original")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )

  val targetLine = pickingLine
  if (targetLine != null) {
    var search by remember(targetLine.id) { mutableStateOf("") }
    val candidates = remember(inventoryItems, search) {
      val q = search.trim().lowercase(Locale.ROOT)
      inventoryItems
        .filter { it.id.isNotBlank() }
        .filter { item ->
          q.isBlank() ||
            item.name.lowercase(Locale.ROOT).contains(q) ||
            item.brand.lowercase(Locale.ROOT).contains(q) ||
            item.code.lowercase(Locale.ROOT).contains(q)
        }
        .sortedBy { it.name.lowercase(Locale.ROOT) }
    }
    AlertDialog(
      onDismissRequest = { pickingLine = null },
      title = { Text("Vincular · ${targetLine.name}") },
      text = {
        Column(
          modifier = Modifier.fillMaxWidth(),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = search,
            onValueChange = { search = it },
            placeholder = { Text("Buscar artículo en inventario...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedButton(
            onClick = {
              resolvedLinks = resolvedLinks + (targetLine.id to "")
              pickingLine = null
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text("Dejar sin vínculo (no descontar stock)")
          }
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .height(240.dp)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            candidates.forEach { item ->
              Surface(
                onClick = {
                  resolvedLinks = resolvedLinks + (targetLine.id to item.id)
                  pickingLine = null
                },
                color = if (resolvedLinks[targetLine.id] == item.id) {
                  Color(0xFF059669).copy(alpha = 0.14f)
                } else {
                  MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                },
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Column(modifier = Modifier.padding(10.dp)) {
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
      },
      confirmButton = {
        TextButton(onClick = { pickingLine = null }) { Text("Cerrar") }
      },
    )
  }
}
