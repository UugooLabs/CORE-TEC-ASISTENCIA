package com.example.ui

import android.graphics.BitmapFactory
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.AssignmentReturn
import androidx.compose.material.icons.automirrored.rounded.PlaylistAddCheck
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.PrecisionManufacturing
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import com.example.export.InventoryExcelImporter
import com.example.model.InventoryCategory
import com.example.model.InventoryControlType
import com.example.model.InventoryExcelImportReport
import com.example.model.InventoryExcelParseResult
import com.example.model.InventoryItem
import com.example.model.InventoryMovementType
import com.example.model.InventoryRequest
import com.example.model.InventoryRequestStatus
import com.example.model.buildInventoryItemGroups
import com.example.model.canDirectProjectEntryOnProject
import com.example.model.eligibleConsumableProjectsForUser
import com.example.model.evaluateInventoryItemAlerts
import com.example.model.formatInventoryQuantity
import com.example.model.resolveInventoryAccessProfile
import com.example.model.viewableConsumableProjectsForUser
import com.example.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

internal data class InventoryCategoryStyle(
  val icon: ImageVector,
  val accentColor: Color,
  val containerLight: Color,
  val containerDark: Color,
)

@Composable
internal fun styleForInventoryCategory(category: InventoryCategory): InventoryCategoryStyle = when (category) {
  InventoryCategory.CONSUMIBLES -> InventoryCategoryStyle(
    icon = Icons.Rounded.Widgets,
    accentColor = Color(0xFF0D9488),
    containerLight = Color(0xFFCCFBF1),
    containerDark = Color(0xFF134E4A),
  )
  InventoryCategory.HERRAMIENTAS -> InventoryCategoryStyle(
    icon = Icons.Rounded.Build,
    accentColor = Color(0xFFD97706),
    containerLight = Color(0xFFFEF3C7),
    containerDark = Color(0xFF78350F),
  )
  InventoryCategory.ACCESORIOS -> InventoryCategoryStyle(
    icon = Icons.Rounded.Extension,
    accentColor = Color(0xFF4F46E5),
    containerLight = Color(0xFFE0E7FF),
    containerDark = Color(0xFF312E81),
  )
  InventoryCategory.EPP -> InventoryCategoryStyle(
    icon = Icons.Rounded.HealthAndSafety,
    accentColor = Color(0xFFDC2626),
    containerLight = Color(0xFFFEE2E2),
    containerDark = Color(0xFF7F1D1D),
  )
  InventoryCategory.EQUIPO_COMPUTACIONAL -> InventoryCategoryStyle(
    icon = Icons.Rounded.LaptopMac,
    accentColor = Color(0xFF0284C7),
    containerLight = Color(0xFFE0F2FE),
    containerDark = Color(0xFF0C4A6E),
  )
  InventoryCategory.REPUESTO_OTRO -> InventoryCategoryStyle(
    icon = Icons.Rounded.PrecisionManufacturing,
    accentColor = Color(0xFF7C3AED),
    containerLight = Color(0xFFEDE9FE),
    containerDark = Color(0xFF4C1D95),
  )
}

private enum class WarehouseTab(val label: String) {
  STOCK("Stock"),
  MOVEMENTS("Movimientos"),
  REQUESTS("Solicitudes"),
}

private enum class ProjectInventoryTab(val label: String) {
  PROJECT("En Proyecto"),
  WAREHOUSE("Bodega"),
  REQUESTS("Mis Solicitudes"),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
  viewModel: ProjectsViewModel,
  onNavigateBack: () -> Unit,
  currentUserId: String = "",
  currentUserEmail: String = "",
  isRootTab: Boolean = false,
  modifier: Modifier = Modifier,
) {
  val inventoryItems by viewModel.inventoryItemsState.collectAsStateWithLifecycle()
  val inventoryBrands by viewModel.inventoryBrandsState.collectAsStateWithLifecycle()
  val inventoryMovements by viewModel.inventoryMovementsState.collectAsStateWithLifecycle()
  val inventoryRequests by viewModel.inventoryRequestsState.collectAsStateWithLifecycle()
  val inventoryBackups by viewModel.inventoryBackupsState.collectAsStateWithLifecycle()
  val projectInventoryItems by viewModel.projectInventoryState.collectAsStateWithLifecycle()
  val inventoryCartLines by viewModel.inventoryCartLines.collectAsStateWithLifecycle()
  val consumableLists by viewModel.consumableListsState.collectAsStateWithLifecycle()
  val rawProjectsState by viewModel.projectsState.collectAsStateWithLifecycle()
  val capabilities by viewModel.effectiveCapabilities.collectAsStateWithLifecycle()
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
  val isDark = LocalIsDarkTheme.current
  val snackbarHostState = remember { SnackbarHostState() }
  val context = LocalContext.current
  val coroutineScope = rememberCoroutineScope()

  val allProjects = (rawProjectsState as? UiState.Success)?.data ?: emptyList()
  val activeProjects = remember(allProjects) { allProjects.filter { !it.deleted } }
  val eligibleProjects = remember(allProjects, capabilities, currentUserEmail, currentUserId) {
    eligibleConsumableProjectsForUser(allProjects, capabilities, currentUserEmail, currentUserId)
  }
  val viewableConsumableProjects = remember(allProjects, capabilities, currentUserEmail, currentUserId) {
    viewableConsumableProjectsForUser(allProjects, capabilities, currentUserEmail, currentUserId)
  }
  val accessProfile = remember(allProjects, capabilities, currentUserEmail, currentUserId) {
    resolveInventoryAccessProfile(allProjects, capabilities, currentUserEmail, currentUserId)
  }
  val savedBrandNames = remember(inventoryBrands, inventoryItems) {
    (inventoryBrands.map { it.name.trim() } + inventoryItems.map { it.brand.trim() })
      .filter { it.isNotBlank() }
      .distinctBy { it.lowercase(Locale.ROOT) }
      .sortedBy { it.lowercase(Locale.ROOT) }
  }
  val existingGroupNames = remember(inventoryItems) {
    inventoryItems.map { it.groupName.trim() }
      .filter { it.isNotBlank() }
      .distinctBy { it.lowercase(Locale.ROOT) }
      .sortedBy { it.lowercase(Locale.ROOT) }
  }
  val catalogById = remember(inventoryItems) { inventoryItems.associateBy { it.id } }

  var dualInventoryMode by rememberSaveable(accessProfile.hasSeparatedDualInventoryViews) {
    mutableStateOf(if (eligibleProjects.isNotEmpty()) "PROJECT" else "WAREHOUSE")
  }
  val showWarehouseCentralView = when {
    accessProfile.hasSeparatedDualInventoryViews -> dualInventoryMode == "WAREHOUSE"
    else -> accessProfile.isWarehouseManager
  }

  var showConsumableLists by remember { mutableStateOf(false) }
  var selectedCategory by remember { mutableStateOf<InventoryCategory?>(null) }
  var searchQuery by remember { mutableStateOf("") }
  var groupSimilarItems by rememberSaveable { mutableStateOf(true) }
  var expandedGroupKeys by remember { mutableStateOf(setOf<String>()) }

  // Warehouse Manager state
  var warehouseTab by remember { mutableStateOf(WarehouseTab.STOCK) }
  var warehouseStockFilter by remember { mutableStateOf(WarehouseStockFilter.ALL) }
  var movementFilter by remember { mutableStateOf<InventoryMovementType?>(null) }
  var showItemDialog by remember { mutableStateOf(false) }
  var editingItem by remember { mutableStateOf<InventoryItem?>(null) }
  var itemToDelete by remember { mutableStateOf<InventoryItem?>(null) }
  var ingresoTarget by remember { mutableStateOf<InventoryItem?>(null) }
  var egresoTarget by remember { mutableStateOf<InventoryItem?>(null) }
  var showDevolucionDialog by remember { mutableStateOf(false) }
  var devolucionInitialItem by remember { mutableStateOf<InventoryItem?>(null) }
  var resolveRequestTarget by remember { mutableStateOf<InventoryRequest?>(null) }
  var excelParsePreview by remember { mutableStateOf<InventoryExcelParseResult?>(null) }
  var excelImportReport by remember { mutableStateOf<InventoryExcelImportReport?>(null) }
  var showBackupsDialog by remember { mutableStateOf(false) }
  var showGroupAssignDialog by remember { mutableStateOf(false) }
  var showExcelExportDialog by remember { mutableStateOf(false) }
  var excelExportInitialProjectId by remember { mutableStateOf("") }
  var showDirectProjectEntryDialog by remember { mutableStateOf(false) }

  val excelPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri != null) {
      coroutineScope.launch {
        val parsed = withContext(Dispatchers.IO) {
          InventoryExcelImporter.parseFromUri(context.contentResolver, uri)
        }
        parsed
          .onSuccess { res -> excelParsePreview = res }
          .onFailure { err ->
            snackbarHostState.showSnackbar(err.localizedMessage ?: "No se pudo leer el archivo Excel")
          }
      }
    }
  }

  // Project User state
  var projectTab by remember { mutableStateOf(ProjectInventoryTab.PROJECT) }
  var selectedProjectId by remember(eligibleProjects) {
    mutableStateOf(eligibleProjects.firstOrNull()?.id ?: activeProjects.firstOrNull()?.id.orEmpty())
  }
  var showCartDialog by remember { mutableStateOf(false) }
  var showSuggestNewItemDialog by remember { mutableStateOf(false) }

  if (showConsumableLists && accessProfile.canAccessConsumableLists) {
    BackHandler { showConsumableLists = false }
    ConsumableListsScreen(
      viewModel = viewModel,
      eligibleProjects = eligibleProjects,
      currentUserEmail = currentUserEmail,
      onNavigateBack = { showConsumableLists = false },
      modifier = modifier,
      viewableProjects = viewableConsumableProjects,
      isReadOnlyRole = accessProfile.isOfficialBodegueroOnly,
    )
    return
  }

  BackHandler(enabled = selectedCategory != null && showWarehouseCentralView && warehouseTab == WarehouseTab.STOCK) {
    selectedCategory = null
  }

  LaunchedEffect(feedback) {
    val msg = feedback ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearFeedback()
  }

  val normalizedQuery = remember(searchQuery) { searchQuery.trim().lowercase(Locale.ROOT) }
  val pendingRequestsCount = remember(inventoryRequests) {
    inventoryRequests.count { it.resolvedStatus == InventoryRequestStatus.PENDING }
  }

  if (showWarehouseCentralView) {
    val visibleItems = remember(inventoryItems, selectedCategory, normalizedQuery, warehouseStockFilter) {
      inventoryItems.filter { item ->
        val catMatch = selectedCategory == null || item.resolvedCategory == selectedCategory
        val qMatch = normalizedQuery.isBlank() ||
          item.name.lowercase(Locale.ROOT).contains(normalizedQuery) ||
          item.code.lowercase(Locale.ROOT).contains(normalizedQuery) ||
          item.brand.lowercase(Locale.ROOT).contains(normalizedQuery) ||
          item.location.lowercase(Locale.ROOT).contains(normalizedQuery) ||
          item.groupName.lowercase(Locale.ROOT).contains(normalizedQuery) ||
          item.resolvedArea.label.lowercase(Locale.ROOT).contains(normalizedQuery)
        val filterMatch = when (warehouseStockFilter) {
          WarehouseStockFilter.ALL -> true
          WarehouseStockFilter.CONTROLADO -> item.resolvedControlType == InventoryControlType.CONTROLADO
          WarehouseStockFilter.ALERTS -> evaluateInventoryItemAlerts(item).hasAnyAlert
        }
        catMatch && qMatch && filterMatch
      }
    }
    val showSupermarketGrid = selectedCategory != null ||
      normalizedQuery.isNotBlank() ||
      warehouseStockFilter != WarehouseStockFilter.ALL

    Scaffold(
      modifier = modifier,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      topBar = {
        TopAppBar(
          navigationIcon = {
            if (!isRootTab || (warehouseTab == WarehouseTab.STOCK && selectedCategory != null)) {
              IconButton(
                onClick = {
                  if (warehouseTab == WarehouseTab.STOCK && selectedCategory != null) {
                    selectedCategory = null
                  } else {
                    onNavigateBack()
                  }
                },
                modifier = Modifier
                  .size(48.dp)
                  .testTag("inventory_back_button"),
              ) {
                Icon(
                  imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                  contentDescription = if (warehouseTab == WarehouseTab.STOCK && selectedCategory != null) "Volver a categorías" else "Volver a Proyectos",
                )
              }
            }
          },
          title = {
            Column {
              Text(
                text = if (warehouseTab == WarehouseTab.STOCK && selectedCategory != null) {
                  "Bodega · ${selectedCategory?.shortLabel}"
                } else {
                  "Bodega Central"
                },
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "${inventoryItems.size} ítems · ${formatInventoryQuantity(inventoryItems.sumOf { it.quantity })} uds.",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          },
          colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
      },
      floatingActionButton = {
        if (warehouseTab == WarehouseTab.STOCK) {
          ExtendedFloatingActionButton(
            onClick = {
              editingItem = null
              showItemDialog = true
            },
            icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
            text = { Text("Ingreso nuevo") },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.testTag("inventory_add_fab"),
          )
        }
      },
    ) { innerPadding ->
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
        contentAlignment = Alignment.TopCenter,
      ) {
        Column(
          modifier = Modifier
            .widthIn(max = 780.dp)
            .fillMaxSize(),
        ) {
          if (accessProfile.hasSeparatedDualInventoryViews) {
            InventoryModeToggleBar(
              selectedMode = dualInventoryMode,
              pendingRequestsCount = pendingRequestsCount,
              cartCount = inventoryCartLines.size,
              onSelectMode = { mode ->
                selectedCategory = null
                dualInventoryMode = mode
              },
            )
          }
          TabRow(
            selectedTabIndex = warehouseTab.ordinal,
            containerColor = MaterialTheme.colorScheme.background,
          ) {
            WarehouseTab.entries.forEach { tab ->
              val title = if (tab == WarehouseTab.REQUESTS && pendingRequestsCount > 0) {
                "${tab.label} ($pendingRequestsCount)"
              } else {
                tab.label
              }
              Tab(
                selected = warehouseTab == tab,
                onClick = { warehouseTab = tab },
                text = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("warehouse_tab_${tab.name.lowercase(Locale.ROOT)}"),
              )
            }
          }

          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            if (warehouseTab == WarehouseTab.STOCK || warehouseTab == WarehouseTab.MOVEMENTS) {
              item {
                OutlinedTextField(
                  value = searchQuery,
                  onValueChange = { if (it.length <= 60) searchQuery = it },
                  placeholder = {
                    Text(
                      if (warehouseTab == WarehouseTab.MOVEMENTS) "Buscar por ítem, proyecto o responsable…"
                      else "Buscar por nombre, código, marca, ubicación o grupo…",
                    )
                  },
                  leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                  trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                      IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Limpiar búsqueda")
                      }
                    }
                  },
                  singleLine = true,
                  shape = RoundedCornerShape(16.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inventory_search_input"),
                )
              }
            }

            when (warehouseTab) {
              WarehouseTab.STOCK -> {
                item {
                  WarehouseAlertSummaryStrip(
                    items = inventoryItems,
                    pendingRequestsCount = pendingRequestsCount,
                    selectedFilter = warehouseStockFilter,
                    onSelectFilter = { f ->
                      warehouseStockFilter = if (warehouseStockFilter == f) WarehouseStockFilter.ALL else f
                    },
                    onOpenRequestsTab = { warehouseTab = WarehouseTab.REQUESTS },
                  )
                }

                item {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                  ) {
                    WarehouseStockFilter.entries.forEach { f ->
                      FilterChip(
                        selected = warehouseStockFilter == f,
                        onClick = { warehouseStockFilter = f },
                        label = { Text(f.label) },
                        modifier = Modifier.testTag("warehouse_filter_${f.name.lowercase(Locale.ROOT)}"),
                      )
                    }
                    FilterChip(
                      selected = groupSimilarItems,
                      onClick = { groupSimilarItems = !groupSimilarItems },
                      label = { Text(if (groupSimilarItems) "🗂️ Agrupados" else "Agrupar similares") },
                      modifier = Modifier.testTag("warehouse_group_similar_chip"),
                    )
                  }
                }

                item {
                  WarehouseExcelAndGroupActionsRow(
                    backupsCount = inventoryBackups.size,
                    canGroup = inventoryItems.isNotEmpty(),
                    canDirectProjectEntry = accessProfile.canDirectProjectEntry && activeProjects.isNotEmpty(),
                    onLoadExcel = {
                      excelPickerLauncher.launch(
                        arrayOf(
                          "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                          "application/vnd.ms-excel",
                          "text/csv",
                          "text/comma-separated-values",
                          "*/*",
                        )
                      )
                    },
                    onExportExcel = {
                      excelExportInitialProjectId = ""
                      showExcelExportDialog = true
                    },
                    onOpenDirectEntry = { showDirectProjectEntryDialog = true },
                    onOpenBackups = { showBackupsDialog = true },
                    onOpenGroupAssign = { showGroupAssignDialog = true },
                  )
                }

                if (!showSupermarketGrid) {
                  item {
                    Text(
                      text = "Categorías de Bodega",
                      style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                    Text(
                      text = "Toca una categoría para registrar ingresos, egresos, devoluciones o editar stock mínimo.",
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }

                  item {
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                      val columns = if (maxWidth >= 500.dp) 3 else 2
                      val circleSlots = remember(columns, accessProfile.canAccessConsumableLists) {
                        val base: List<InventoryCategory?> = InventoryCategory.entries.toList()
                        val all = if (accessProfile.canAccessConsumableLists) base + null else base
                        all.chunked(columns)
                      }
                      Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                      ) {
                        circleSlots.forEach { rowSlots ->
                          Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                          ) {
                            rowSlots.forEach { category ->
                              if (category != null) {
                                val catItems = inventoryItems.filter { it.resolvedCategory == category }
                                InventoryCategoryCircleCard(
                                  category = category,
                                  itemCount = catItems.size,
                                  totalUnits = catItems.sumOf { it.quantity },
                                  isDark = isDark,
                                  onClick = { selectedCategory = category },
                                  modifier = Modifier.weight(1f),
                                )
                              } else {
                                ConsumableListsCircleCard(
                                  listCount = consumableLists.size,
                                  isDark = isDark,
                                  onClick = { showConsumableLists = true },
                                  modifier = Modifier.weight(1f),
                                )
                              }
                            }
                            repeat((columns - rowSlots.size).coerceAtLeast(0)) {
                              Spacer(modifier = Modifier.weight(1f))
                            }
                          }
                        }
                      }
                    }
                  }
                } else {
                  item {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      FilterChip(
                        selected = selectedCategory == null,
                        onClick = { selectedCategory = null },
                        label = { Text("Todas (${inventoryItems.size})") },
                      )
                      InventoryCategory.entries.forEach { cat ->
                        FilterChip(
                          selected = selectedCategory == cat,
                          onClick = { selectedCategory = cat },
                          label = { Text(cat.shortLabel) },
                        )
                      }
                    }
                  }

                  item {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      FilledTonalButton(
                        onClick = {
                          editingItem = null
                          showItemDialog = true
                        },
                        modifier = Modifier
                          .weight(1f)
                          .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                      ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Ingreso nuevo", maxLines = 1)
                      }
                      FilledTonalButton(
                        onClick = {
                          devolucionInitialItem = null
                          showDevolucionDialog = true
                        },
                        modifier = Modifier
                          .weight(1f)
                          .height(44.dp),
                        shape = RoundedCornerShape(12.dp),
                      ) {
                        Icon(Icons.AutoMirrored.Rounded.AssignmentReturn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Devolución", maxLines = 1)
                      }
                    }
                  }

                  if (visibleItems.isEmpty()) {
                    item {
                      Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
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
                          Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
                          Text("Sin ítems con este filtro", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        }
                      }
                    }
                  } else {
                    val itemGroups = buildInventoryItemGroups(visibleItems, groupSimilarItems)
                    val groupedBlocks = itemGroups.filter { it.isGrouped }
                    val singleItems = itemGroups.filter { !it.isGrouped }.map { it.items.first() }

                    if (groupedBlocks.isNotEmpty()) {
                      items(
                        items = groupedBlocks,
                        key = { grp -> "wh_grp_${grp.key}" },
                      ) { grp ->
                        val isExpanded = grp.key in expandedGroupKeys
                        WarehouseGroupedCard(
                          group = grp,
                          expanded = isExpanded,
                          isDark = isDark,
                          onToggleExpand = {
                            expandedGroupKeys = if (isExpanded) expandedGroupKeys - grp.key else expandedGroupKeys + grp.key
                          },
                          onIngreso = { item -> ingresoTarget = item },
                          onEgreso = { item -> egresoTarget = item },
                          onDevolucion = { item ->
                            devolucionInitialItem = item
                            showDevolucionDialog = true
                          },
                          onEdit = { item ->
                            editingItem = item
                            showItemDialog = true
                          },
                          onDelete = { item -> itemToDelete = item },
                        )
                      }
                    }

                    if (singleItems.isNotEmpty()) {
                      items(
                        items = singleItems.chunked(2),
                        key = { row -> "wh_row_${row.joinToString("_") { it.id }}" },
                      ) { rowItems ->
                        Row(
                          modifier = Modifier.fillMaxWidth(),
                          horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                          rowItems.forEach { item ->
                            val alerts = evaluateInventoryItemAlerts(item)
                            WarehouseSupermarketCard(
                              item = item,
                              alerts = alerts,
                              isDark = isDark,
                              onIngreso = { ingresoTarget = item },
                              onEgreso = { egresoTarget = item },
                              onDevolucion = {
                                devolucionInitialItem = item
                                showDevolucionDialog = true
                              },
                              onEdit = {
                                editingItem = item
                                showItemDialog = true
                              },
                              onDelete = { itemToDelete = item },
                              modifier = Modifier.weight(1f),
                            )
                          }
                          if (rowItems.size == 1) Spacer(modifier = Modifier.weight(1f))
                        }
                      }
                    }
                  }
                }
              }

              WarehouseTab.MOVEMENTS -> {
                item {
                  WarehouseMovementsSection(
                    movements = inventoryMovements,
                    searchQuery = searchQuery,
                    selectedType = movementFilter,
                    onSelectType = { movementFilter = it },
                    onRegisterDevolucionFromProject = {
                      devolucionInitialItem = null
                      showDevolucionDialog = true
                    },
                  )
                }
              }

              WarehouseTab.REQUESTS -> {
                item {
                  WarehouseRequestsInboxSection(
                    requests = inventoryRequests,
                    onOpenResolveDialog = { req -> resolveRequestTarget = req },
                  )
                }
              }
            }
          }
        }
      }
    }
  } else {
    // Project User (Técnico / Supervisor / Admin Gold) or Corporate/Viewer read-only
    val projectList = eligibleProjects.ifEmpty { activeProjects }
    val selectedProject = projectList.firstOrNull { it.id == selectedProjectId } ?: projectList.firstOrNull()
    val assignedProjectItems = remember(projectInventoryItems, selectedProject) {
      val pid = selectedProject?.id.orEmpty()
      if (pid.isBlank()) emptyList() else projectInventoryItems.filter { it.projectId == pid }
    }

    Scaffold(
      modifier = modifier,
      contentWindowInsets = WindowInsets(0, 0, 0, 0),
      snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
      topBar = {
        TopAppBar(
          navigationIcon = {
            if (!isRootTab) {
              IconButton(
                onClick = onNavigateBack,
                modifier = Modifier
                  .size(48.dp)
                  .testTag("inventory_back_button"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Volver a Proyectos")
              }
            }
          },
          title = {
            Column {
              Text(
                text = "Inventario de Proyecto",
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = selectedProject?.name ?: "Stock asignado y solicitudes",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          actions = {
            if (accessProfile.canRequestViaCart) {
              IconButton(
                onClick = { showCartDialog = true },
                modifier = Modifier
                  .size(48.dp)
                  .testTag("open_inventory_cart_btn"),
              ) {
                BadgedBox(
                  badge = {
                    if (inventoryCartLines.isNotEmpty()) {
                      Badge { Text("${inventoryCartLines.size}") }
                    }
                  },
                ) {
                  Icon(Icons.Rounded.ShoppingCart, contentDescription = "Abrir carrito")
                }
              }
            }
          },
          colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
        )
      },
      floatingActionButton = {
        if (accessProfile.canRequestViaCart && inventoryCartLines.isNotEmpty()) {
          ExtendedFloatingActionButton(
            onClick = { showCartDialog = true },
            icon = { Icon(Icons.Rounded.ShoppingCart, contentDescription = null) },
            text = { Text("Carrito (${inventoryCartLines.size})") },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier.testTag("project_cart_fab"),
          )
        }
      },
    ) { innerPadding ->
      Box(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
        contentAlignment = Alignment.TopCenter,
      ) {
        Column(
          modifier = Modifier
            .widthIn(max = 780.dp)
            .fillMaxSize(),
        ) {
          if (accessProfile.hasSeparatedDualInventoryViews) {
            InventoryModeToggleBar(
              selectedMode = dualInventoryMode,
              pendingRequestsCount = pendingRequestsCount,
              cartCount = inventoryCartLines.size,
              onSelectMode = { mode ->
                selectedCategory = null
                dualInventoryMode = mode
              },
            )
          }
          TabRow(
            selectedTabIndex = projectTab.ordinal,
            containerColor = MaterialTheme.colorScheme.background,
          ) {
            ProjectInventoryTab.entries.forEach { tab ->
              Tab(
                selected = projectTab == tab,
                onClick = { projectTab = tab },
                text = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("project_inv_tab_${tab.name.lowercase(Locale.ROOT)}"),
              )
            }
          }

          LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            if (projectList.size > 1 && projectTab == ProjectInventoryTab.PROJECT) {
              item {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  projectList.forEach { proj ->
                    val label = if (proj.code.isNotBlank()) "${proj.code} · ${proj.name}" else proj.name
                    FilterChip(
                      selected = selectedProject?.id == proj.id,
                      onClick = { selectedProjectId = proj.id },
                      label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    )
                  }
                }
              }
            }

            if (accessProfile.canAccessConsumableLists) {
              item {
                FilledTonalButton(
                  onClick = { showConsumableLists = true },
                  modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("project_open_consumable_lists_btn"),
                  shape = RoundedCornerShape(14.dp),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.PlaylistAddCheck, contentDescription = null, modifier = Modifier.size(18.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Lista de consumibles (${consumableLists.size})")
                }
              }
            }

            if (projectTab != ProjectInventoryTab.REQUESTS) {
              item {
                OutlinedTextField(
                  value = searchQuery,
                  onValueChange = { if (it.length <= 60) searchQuery = it },
                  placeholder = { Text("Buscar por nombre, código, marca o ubicación…") },
                  leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                  trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                      IconButton(onClick = { searchQuery = "" }, modifier = Modifier.size(48.dp)) {
                        Icon(Icons.Rounded.Close, contentDescription = "Limpiar búsqueda")
                      }
                    }
                  },
                  singleLine = true,
                  shape = RoundedCornerShape(16.dp),
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("inventory_search_input"),
                )
              }
            }

            when (projectTab) {
              ProjectInventoryTab.PROJECT -> {
                item {
                  val canDirectOnSelected = canDirectProjectEntryOnProject(
                    project = selectedProject,
                    capabilities = capabilities,
                    emailLower = currentUserEmail,
                    uid = currentUserId,
                  )
                  ProjectInventoryAssignedSection(
                    projectItems = assignedProjectItems,
                    selectedProject = selectedProject,
                    selectedCategory = selectedCategory,
                    searchQuery = searchQuery,
                    isDark = isDark,
                    canRequestViaCart = accessProfile.canRequestViaCart,
                    canDirectProjectEntry = canDirectOnSelected,
                    cartCount = inventoryCartLines.size,
                    onSelectCategory = { selectedCategory = it },
                    onOpenWarehouseTab = { projectTab = ProjectInventoryTab.WAREHOUSE },
                    onOpenCart = { showCartDialog = true },
                    onOpenDirectEntry = { showDirectProjectEntryDialog = true },
                    onOpenExportExcel = {
                      excelExportInitialProjectId = selectedProject?.id.orEmpty()
                      showExcelExportDialog = true
                    },
                    onToggleReconciled = { item ->
                      viewModel.toggleProjectInventoryReconciled(
                        projectId = item.projectId,
                        inventoryItemId = item.id,
                        reconciled = !item.reconciledWithWarehouse,
                      )
                    },
                  )
                }
              }
              ProjectInventoryTab.WAREHOUSE -> {
                item {
                  WarehouseReadOnlySection(
                    items = inventoryItems,
                    selectedCategory = selectedCategory,
                    searchQuery = searchQuery,
                    groupSimilar = groupSimilarItems,
                    isDark = isDark,
                    canRequestViaCart = accessProfile.canRequestViaCart,
                    cartLines = inventoryCartLines,
                    onSelectCategory = { selectedCategory = it },
                    onToggleGroupSimilar = { groupSimilarItems = !groupSimilarItems },
                    onAddToCart = { item -> viewModel.addCatalogItemToCart(item, 1.0) },
                    onUpdateCartQty = { lineId, nextQty -> viewModel.updateCartLineQuantity(lineId, nextQty) },
                    onOpenCart = { showCartDialog = true },
                    onSuggestNewItem = { showSuggestNewItemDialog = true },
                  )
                }
              }
              ProjectInventoryTab.REQUESTS -> {
                item {
                  ProjectMyRequestsSection(
                    requests = inventoryRequests,
                    currentUserEmail = currentUserEmail,
                    isMutating = isMutating,
                    canRequestViaCart = accessProfile.canRequestViaCart,
                    cartCount = inventoryCartLines.size,
                    onOpenWarehouseTab = { projectTab = ProjectInventoryTab.WAREHOUSE },
                    onOpenCart = { showCartDialog = true },
                    onCancelRequest = { reqId -> viewModel.cancelInventoryCartRequest(reqId) },
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  // Shared Warehouse Manager Dialogs
  if (showItemDialog && accessProfile.canEditWarehouse) {
    WarehouseItemEditorDialog(
      initialItem = editingItem,
      defaultCategory = selectedCategory ?: InventoryCategory.CONSUMIBLES,
      savedBrands = savedBrandNames,
      existingGroups = existingGroupNames,
      isMutating = isMutating,
      onDismiss = {
        showItemDialog = false
        editingItem = null
      },
      onSave = { item ->
        viewModel.saveInventoryItem(item) {
          showItemDialog = false
          editingItem = null
          selectedCategory = item.resolvedCategory
        }
      },
    )
  }

  itemToDelete?.let { target ->
    AlertDialog(
      onDismissRequest = { itemToDelete = null },
      title = { Text("Eliminar ítem") },
      text = { Text("¿Eliminar \"${target.name}\" (${target.resolvedCategory.label}) de Bodega Central?") },
      confirmButton = {
        Button(
          onClick = {
            viewModel.deleteInventoryItem(target)
            itemToDelete = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_delete_inventory_item_button"),
        ) { Text("Eliminar") }
      },
      dismissButton = {
        TextButton(onClick = { itemToDelete = null }) { Text("Cancelar") }
      },
    )
  }

  ingresoTarget?.let { target ->
    WarehouseIngresoDialog(
      item = target,
      isMutating = isMutating,
      onDismiss = { ingresoTarget = null },
      onConfirm = { addQty, cond, reason, docRef, counterparty, notes ->
        viewModel.registerWarehouseIngreso(
          item = target,
          addQuantity = addQty,
          newCondition = cond,
          reason = reason,
          documentRef = docRef,
          counterparty = counterparty,
          notes = notes,
        ) {
          ingresoTarget = null
        }
      },
    )
  }

  egresoTarget?.let { target ->
    WarehouseEgresoDialog(
      item = target,
      activeProjects = activeProjects,
      isMutating = isMutating,
      onDismiss = { egresoTarget = null },
      onConfirm = { proj, destType, detail, qty, reason, docRef, counterparty, notes ->
        viewModel.registerWarehouseEgreso(
          item = target,
          project = proj,
          destinationType = destType,
          destinationDetail = detail,
          outQuantity = qty,
          reason = reason,
          documentRef = docRef,
          counterparty = counterparty,
          notes = notes,
        ) {
          egresoTarget = null
        }
      },
    )
  }

  if (showDevolucionDialog && accessProfile.canRegisterMovements) {
    WarehouseDevolucionDialog(
      initialItem = devolucionInitialItem,
      catalogItems = inventoryItems,
      projectInventoryItems = projectInventoryItems,
      activeProjects = activeProjects,
      isMutating = isMutating,
      onDismiss = {
        showDevolucionDialog = false
        devolucionInitialItem = null
      },
      onConfirm = { item, project, projInv, qty, returnToTarget, newCond, notes ->
        viewModel.registerWarehouseDevolucion(
          item = item,
          project = project,
          projectInvItem = projInv,
          returnQuantity = qty,
          returnToTarget = returnToTarget,
          newCondition = newCond,
          notes = notes,
        ) {
          showDevolucionDialog = false
          devolucionInitialItem = null
        }
      },
    )
  }

  resolveRequestTarget?.let { req ->
    WarehouseResolveRequestDialog(
      request = req,
      catalogById = catalogById,
      isMutating = isMutating,
      onDismiss = { resolveRequestTarget = null },
      onApproveDispatch = { qtyMap, note ->
        viewModel.resolveInventoryCartRequest(
          request = req,
          approvedQtyByLineId = qtyMap,
          rejectRequest = false,
          resolutionNote = note,
        ) {
          resolveRequestTarget = null
        }
      },
      onReject = { note ->
        viewModel.resolveInventoryCartRequest(
          request = req,
          approvedQtyByLineId = emptyMap(),
          rejectRequest = true,
          resolutionNote = note,
        ) {
          resolveRequestTarget = null
        }
      },
    )
  }

  // Project User Cart & Suggestion Modals
  if (showCartDialog) {
    InventoryCartDialog(
      cartLines = inventoryCartLines,
      eligibleProjects = eligibleProjects.ifEmpty { activeProjects },
      defaultProjectId = selectedProjectId,
      isMutating = isMutating,
      onUpdateQty = { lineId, nextQty -> viewModel.updateCartLineQuantity(lineId, nextQty) },
      onRemoveLine = { lineId -> viewModel.removeCartLine(lineId) },
      onClearCart = { viewModel.clearInventoryCart() },
      onSubmit = { project, turbine, notes ->
        viewModel.submitInventoryCart(project, turbine, notes) {
          showCartDialog = false
          projectTab = ProjectInventoryTab.REQUESTS
        }
      },
      onBrowseCatalog = { projectTab = ProjectInventoryTab.WAREHOUSE },
      onSuggestNewItem = { showSuggestNewItemDialog = true },
      onDismiss = { showCartDialog = false },
    )
  }

  if (showSuggestNewItemDialog) {
    SuggestNewItemCartDialog(
      savedBrands = savedBrandNames,
      defaultCategory = selectedCategory ?: InventoryCategory.CONSUMIBLES,
      onAddSuggestion = { name, code, cat, unit, brand, qty, notes ->
        viewModel.addNewItemSuggestionToCart(name, code, cat, unit, brand, qty, notes)
        showSuggestNewItemDialog = false
      },
      onDismiss = { showSuggestNewItemDialog = false },
    )
  }

  if (accessProfile.canEditWarehouse) {
    excelParsePreview?.let { parsed ->
      WarehouseExcelPreviewDialog(
        parseResult = parsed,
        currentWarehouseCount = inventoryItems.size,
        isMutating = isMutating,
        onConfirmImport = { replaceExisting ->
          viewModel.importExcelInventory(parsed, replaceExisting) { report ->
            excelParsePreview = null
            excelImportReport = report
          }
        },
        onDismiss = { excelParsePreview = null },
      )
    }

    excelImportReport?.let { report ->
      WarehouseExcelImportReportDialog(
        report = report,
        isMutating = isMutating,
        onRestoreBackup = { backupId ->
          viewModel.restoreInventoryBackup(backupId) {
            excelImportReport = null
          }
        },
        onDismiss = { excelImportReport = null },
      )
    }

    if (showBackupsDialog) {
      WarehouseBackupsDialog(
        backups = inventoryBackups,
        isMutating = isMutating,
        onRestoreBackup = { backup ->
          viewModel.restoreInventoryBackup(backup.id) {
            showBackupsDialog = false
          }
        },
        onDismiss = { showBackupsDialog = false },
      )
    }

    if (showGroupAssignDialog) {
      WarehouseGroupAssignDialog(
        items = inventoryItems,
        existingGroups = existingGroupNames,
        isMutating = isMutating,
        onSaveGroup = { ids, grpName ->
          viewModel.assignInventoryItemsGroup(ids, grpName) {
            showGroupAssignDialog = false
            groupSimilarItems = true
          }
        },
        onDismiss = { showGroupAssignDialog = false },
      )
    }
  }

  if (showDirectProjectEntryDialog && accessProfile.canDirectProjectEntry) {
    val directEligibleProjects = remember(activeProjects, capabilities, currentUserEmail, currentUserId) {
      activeProjects.filter { p ->
        canDirectProjectEntryOnProject(p, capabilities, currentUserEmail, currentUserId)
      }
    }
    if (directEligibleProjects.isNotEmpty()) {
      val initialDirectProj = directEligibleProjects.firstOrNull { it.id == selectedProjectId }
        ?: directEligibleProjects.firstOrNull()
      DirectProjectEntryDialog(
        initialProject = initialDirectProj,
        eligibleProjects = directEligibleProjects,
        catalogItems = inventoryItems,
        savedBrands = savedBrandNames,
        onDismiss = { showDirectProjectEntryDialog = false },
        onConfirm = { proj, catalogItem, name, code, cat, qty, unit, brand, cond, origin, docRef, supplier, notes ->
          viewModel.registerDirectProjectInventoryEntry(
            project = proj,
            catalogItem = catalogItem,
            name = name,
            code = code,
            category = cat,
            quantity = qty,
            unit = unit,
            brand = brand,
            condition = cond,
            originType = origin,
            documentRef = docRef,
            supplierName = supplier,
            notes = notes,
          ) {
            showDirectProjectEntryDialog = false
          }
        },
      )
    }
  }

  if (showExcelExportDialog) {
    InventoryExcelExportDialog(
      initialProjectId = excelExportInitialProjectId,
      projects = activeProjects,
      inventoryItems = inventoryItems,
      inventoryMovements = inventoryMovements,
      projectInventoryItems = projectInventoryItems,
      consumableLists = consumableLists,
      onDismiss = { showExcelExportDialog = false },
    )
  }
}

@Composable
private fun WarehouseExcelAndGroupActionsRow(
  backupsCount: Int,
  canGroup: Boolean,
  canDirectProjectEntry: Boolean = false,
  onLoadExcel: () -> Unit,
  onExportExcel: () -> Unit = {},
  onOpenDirectEntry: () -> Unit = {},
  onOpenBackups: () -> Unit,
  onOpenGroupAssign: () -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .horizontalScroll(rememberScrollState()),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    FilledTonalButton(
      onClick = onExportExcel,
      modifier = Modifier
        .height(42.dp)
        .testTag("warehouse_export_excel_btn"),
      shape = RoundedCornerShape(12.dp),
      contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
      Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text("Exportar Excel", maxLines = 1)
    }
    if (canDirectProjectEntry) {
      FilledTonalButton(
        onClick = onOpenDirectEntry,
        modifier = Modifier
          .height(42.dp)
          .testTag("warehouse_direct_project_entry_btn"),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
      ) {
        Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Directo Proyecto", maxLines = 1)
      }
    }
    FilledTonalButton(
      onClick = onLoadExcel,
      modifier = Modifier
        .height(42.dp)
        .testTag("warehouse_upload_excel_btn"),
      shape = RoundedCornerShape(12.dp),
      contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
      Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text("Cargar Excel", maxLines = 1)
    }
    FilledTonalButton(
      onClick = onOpenBackups,
      modifier = Modifier
        .height(42.dp)
        .testTag("warehouse_open_backups_btn"),
      shape = RoundedCornerShape(12.dp),
      contentPadding = PaddingValues(horizontal = 12.dp),
    ) {
      Icon(Icons.Rounded.Backup, contentDescription = null, modifier = Modifier.size(16.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text("Backups ($backupsCount)", maxLines = 1)
    }
    if (canGroup) {
      FilledTonalButton(
        onClick = onOpenGroupAssign,
        modifier = Modifier
          .height(42.dp)
          .testTag("warehouse_open_group_assign_btn"),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
      ) {
        Icon(Icons.Rounded.FolderCopy, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Agrupar", maxLines = 1)
      }
    }
  }
}

@Composable
private fun InventoryModeToggleBar(
  selectedMode: String,
  pendingRequestsCount: Int,
  cartCount: Int,
  onSelectMode: (String) -> Unit,
) {
  Row(
    modifier = Modifier
      .fillMaxWidth()
      .padding(horizontal = 16.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    val isProj = selectedMode == "PROJECT"
    val projLabel = if (cartCount > 0) "Inventario Proyecto ($cartCount)" else "Inventario Proyecto"
    val whLabel = if (pendingRequestsCount > 0) "Bodega Central ($pendingRequestsCount)" else "Bodega Central"

    FilterChip(
      selected = isProj,
      onClick = { onSelectMode("PROJECT") },
      label = {
        Text(
          text = projLabel,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          fontWeight = if (isProj) FontWeight.Bold else FontWeight.Medium,
        )
      },
      leadingIcon = { Icon(Icons.Rounded.ShoppingCart, contentDescription = null, modifier = Modifier.size(16.dp)) },
      modifier = Modifier
        .weight(1f)
        .testTag("dual_mode_project_btn"),
    )
    FilterChip(
      selected = !isProj,
      onClick = { onSelectMode("WAREHOUSE") },
      label = {
        Text(
          text = whLabel,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          fontWeight = if (!isProj) FontWeight.Bold else FontWeight.Medium,
        )
      },
      leadingIcon = { Icon(Icons.Rounded.Inventory2, contentDescription = null, modifier = Modifier.size(16.dp)) },
      modifier = Modifier
        .weight(1f)
        .testTag("dual_mode_warehouse_btn"),
    )
  }
}

@Composable
private fun InventoryCategoryCircleCard(
  category: InventoryCategory,
  itemCount: Int,
  totalUnits: Double,
  isDark: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val style = styleForInventoryCategory(category)
  val tintBg = if (isDark) style.containerDark.copy(alpha = 0.55f) else style.containerLight.copy(alpha = 0.65f)

  Card(
    onClick = onClick,
    modifier = modifier
      .minimumInteractiveComponentSize()
      .testTag("inventory_category_${category.name.lowercase(Locale.ROOT)}"),
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, style.accentColor.copy(alpha = 0.32f)),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        color = tintBg,
        shape = CircleShape,
        border = BorderStroke(2.dp, style.accentColor.copy(alpha = 0.65f)),
        modifier = Modifier.size(72.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = style.icon,
            contentDescription = category.label,
            tint = if (isDark) Color.White else style.accentColor,
            modifier = Modifier.size(34.dp),
          )
        }
      }
      Text(
        text = category.label,
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Surface(
        color = style.accentColor.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp),
      ) {
        Text(
          text = "$itemCount ítems · ${formatInventoryQuantity(totalUnits)} uds",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = if (isDark) style.containerLight else style.accentColor,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
private fun ConsumableListsCircleCard(
  listCount: Int,
  isDark: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val accentColor = Color(0xFF059669)
  val tintBg = if (isDark) Color(0xFF064E3B).copy(alpha = 0.65f) else Color(0xFFD1FAE5).copy(alpha = 0.78f)
  Card(
    onClick = onClick,
    modifier = modifier
      .minimumInteractiveComponentSize()
      .testTag("inventory_category_consumable_lists"),
    shape = RoundedCornerShape(22.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.4f)),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 16.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        color = tintBg,
        shape = CircleShape,
        border = BorderStroke(2.dp, accentColor.copy(alpha = 0.72f)),
        modifier = Modifier.size(72.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.AutoMirrored.Rounded.PlaylistAddCheck,
            contentDescription = "Lista de consumibles",
            tint = if (isDark) Color.White else accentColor,
            modifier = Modifier.size(34.dp),
          )
        }
      }
      Text(
        text = "Lista de consumibles",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      Surface(
        color = accentColor.copy(alpha = 0.14f),
        shape = RoundedCornerShape(999.dp),
      ) {
        Text(
          text = "$listCount ${if (listCount == 1) "lista" else "listas"} · Proyecto",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = if (isDark) Color(0xFFD1FAE5) else accentColor,
          modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
internal fun InventoryPhotoView(
  photoUrl: String,
  contentDescription: String,
  fallbackIcon: ImageVector,
  fallbackTint: Color,
  modifier: Modifier = Modifier,
) {
  val decodedBitmap = remember(photoUrl) {
    if (!photoUrl.startsWith("data:image", ignoreCase = true)) {
      null
    } else {
      val base64Part = photoUrl.substringAfter("base64,", "")
      if (base64Part.isBlank()) {
        null
      } else {
        runCatching {
          val bytes = Base64.decode(base64Part, Base64.DEFAULT)
          BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
        }.getOrNull()
      }
    }
  }

  when {
    decodedBitmap != null -> {
      Image(
        bitmap = decodedBitmap,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier,
      )
    }
    photoUrl.isNotBlank() && !photoUrl.startsWith("data:", ignoreCase = true) -> {
      SubcomposeAsyncImage(
        model = photoUrl,
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        modifier = modifier,
        loading = {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
              imageVector = fallbackIcon,
              contentDescription = null,
              tint = fallbackTint,
              modifier = Modifier.size(42.dp),
            )
          }
        },
        error = {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Icon(
              imageVector = fallbackIcon,
              contentDescription = null,
              tint = fallbackTint,
              modifier = Modifier.size(42.dp),
            )
          }
        },
      )
    }
    else -> {
      Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Icon(
          imageVector = fallbackIcon,
          contentDescription = contentDescription,
          tint = fallbackTint,
          modifier = Modifier.size(44.dp),
        )
      }
    }
  }
}
