package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.HealthAndSafety
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LaptopMac
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PrecisionManufacturing
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import com.example.model.InventoryCategory
import com.example.model.InventoryItem
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MonoMetricStyle
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt

private data class InventoryCategoryStyle(
  val icon: ImageVector,
  val accentColor: Color,
  val containerLight: Color,
  val containerDark: Color,
)

@Composable
private fun styleForInventoryCategory(category: InventoryCategory): InventoryCategoryStyle = when (category) {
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InventoryScreen(
  viewModel: ProjectsViewModel,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val inventoryItems by viewModel.inventoryItemsState.collectAsStateWithLifecycle()
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
  val isDark = LocalIsDarkTheme.current
  val snackbarHostState = remember { SnackbarHostState() }

  var selectedCategory by remember { mutableStateOf<InventoryCategory?>(null) }
  var searchQuery by remember { mutableStateOf("") }
  var showItemDialog by remember { mutableStateOf(false) }
  var editingItem by remember { mutableStateOf<InventoryItem?>(null) }
  var itemToDelete by remember { mutableStateOf<InventoryItem?>(null) }

  BackHandler(enabled = selectedCategory != null) {
    selectedCategory = null
  }

  LaunchedEffect(feedback) {
    val msg = feedback ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearFeedback()
  }

  val normalizedQuery = remember(searchQuery) { searchQuery.trim().lowercase(Locale.ROOT) }
  val visibleItems = remember(inventoryItems, selectedCategory, normalizedQuery) {
    inventoryItems.filter { item ->
      val catMatch = selectedCategory == null || item.resolvedCategory == selectedCategory
      val queryMatch = normalizedQuery.isBlank() ||
        item.name.lowercase(Locale.ROOT).contains(normalizedQuery) ||
        item.code.lowercase(Locale.ROOT).contains(normalizedQuery) ||
        item.resolvedCategory.label.lowercase(Locale.ROOT).contains(normalizedQuery)
      catMatch && queryMatch
    }
  }
  val showSupermarketGrid = selectedCategory != null || normalizedQuery.isNotBlank()

  Scaffold(
    modifier = modifier,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(
            onClick = {
              if (selectedCategory != null) {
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
              contentDescription = if (selectedCategory != null) "Volver a categorías" else "Volver a Proyectos",
            )
          }
        },
        title = {
          val totalUnits = remember(visibleItems) { visibleItems.sumOf { it.quantity } }
          Column {
            Text(
              text = selectedCategory?.label ?: "Inventario",
              style = MaterialTheme.typography.titleLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = if (selectedCategory != null) {
                "${visibleItems.size} ${if (visibleItems.size == 1) "ítem" else "ítems"} · $totalUnits uds. disponibles"
              } else {
                "${inventoryItems.size} ítems en 6 categorías"
              },
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
    floatingActionButton = {
      if (selectedCategory != null) {
        ExtendedFloatingActionButton(
          onClick = {
            editingItem = null
            showItemDialog = true
          },
          icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
          text = { Text("Nuevo ítem") },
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
      LazyColumn(
        modifier = Modifier
          .widthIn(max = 760.dp)
          .fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        item {
          OutlinedTextField(
            value = searchQuery,
            onValueChange = { if (it.length <= 60) searchQuery = it },
            placeholder = { Text("Buscar por nombre, código o categoría…") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            trailingIcon = {
              if (searchQuery.isNotEmpty()) {
                IconButton(
                  onClick = { searchQuery = "" },
                  modifier = Modifier.size(48.dp),
                ) {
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

        if (!showSupermarketGrid) {
          item {
            Text(
              text = "Categorías de inventario",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = "Toca un círculo para ver el stock y agregar ítems con foto y código.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
              val columns = if (maxWidth >= 500.dp) 3 else 2
              val categoryRows = remember(columns) { InventoryCategory.entries.chunked(columns) }
              Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                categoryRows.forEach { rowCats ->
                  Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                  ) {
                    rowCats.forEach { category ->
                      val catItems = inventoryItems.filter { it.resolvedCategory == category }
                      val totalQty = catItems.sumOf { it.quantity }
                      InventoryCategoryCircleCard(
                        category = category,
                        itemCount = catItems.size,
                        totalUnits = totalQty,
                        isDark = isDark,
                        onClick = { selectedCategory = category },
                        modifier = Modifier.weight(1f),
                      )
                    }
                    repeat((columns - rowCats.size).coerceAtLeast(0)) {
                      Spacer(modifier = Modifier.weight(1f))
                    }
                  }
                }
              }
            }
          }
        } else {
          if (selectedCategory != null) {
            item {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                FilterChip(
                  selected = false,
                  onClick = { selectedCategory = null },
                  label = { Text("Todas las categorías") },
                  modifier = Modifier.testTag("inventory_all_categories_chip"),
                )
                InventoryCategory.entries.forEach { cat ->
                  FilterChip(
                    selected = selectedCategory == cat,
                    onClick = { selectedCategory = cat },
                    label = { Text(cat.shortLabel) },
                    modifier = Modifier.testTag("inventory_chip_${cat.name.lowercase(Locale.ROOT)}"),
                  )
                }
              }
            }

            item {
              FilledTonalButton(
                onClick = {
                  editingItem = null
                  showItemDialog = true
                },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .testTag("inventory_category_add_button"),
                shape = RoundedCornerShape(14.dp),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Agregar en ${selectedCategory?.label.orEmpty()}")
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
                  verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Inventory2,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                  )
                  Text(
                    text = if (normalizedQuery.isNotBlank()) {
                      "Sin ítems que coincidan con \"$searchQuery\""
                    } else {
                      "Sin ítems en ${selectedCategory?.label ?: "esta categoría"}"
                    },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    textAlign = TextAlign.Center,
                  )
                  Text(
                    text = "Agrega artículos con su nombre, cantidad, código y foto para verlos aquí.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                  )
                }
              }
            }
          } else {
            items(
              items = visibleItems.chunked(2),
              key = { row -> "inv_row_${row.joinToString("_") { it.id }}" },
            ) { rowItems ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                rowItems.forEach { item ->
                  SupermarketInventoryCard(
                    item = item,
                    isDark = isDark,
                    onAdjustQuantity = { delta -> viewModel.adjustInventoryQuantity(item, delta) },
                    onEdit = {
                      editingItem = item
                      showItemDialog = true
                    },
                    onDelete = { itemToDelete = item },
                    modifier = Modifier.weight(1f),
                  )
                }
                if (rowItems.size == 1) {
                  Spacer(modifier = Modifier.weight(1f))
                }
              }
            }
          }
        }
      }
    }
  }

  if (showItemDialog) {
    InventoryItemEditorDialog(
      initialItem = editingItem,
      defaultCategory = selectedCategory ?: InventoryCategory.CONSUMIBLES,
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
      text = {
        Text("¿Eliminar \"${target.name}\" (${target.resolvedCategory.label}) del inventario?")
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.deleteInventoryItem(target)
            itemToDelete = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_delete_inventory_item_button"),
        ) {
          Text("Eliminar")
        }
      },
      dismissButton = {
        TextButton(onClick = { itemToDelete = null }) {
          Text("Cancelar")
        }
      },
    )
  }
}

@Composable
private fun InventoryCategoryCircleCard(
  category: InventoryCategory,
  itemCount: Int,
  totalUnits: Int,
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
          text = "$itemCount ítems · $totalUnits uds",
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
private fun SupermarketInventoryCard(
  item: InventoryItem,
  isDark: Boolean,
  onAdjustQuantity: (Int) -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val category = item.resolvedCategory
  val style = styleForInventoryCategory(category)
  val tintBg = if (isDark) style.containerDark.copy(alpha = 0.5f) else style.containerLight.copy(alpha = 0.7f)
  val outOfStock = item.quantity <= 0

  Card(
    modifier = modifier
      .clickable(onClick = onEdit)
      .testTag("inventory_item_card_${item.id}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(1.18f)
          .background(tintBg),
      ) {
        InventoryPhotoView(
          photoUrl = item.photoUrl,
          contentDescription = "Foto de ${item.name}",
          fallbackIcon = style.icon,
          fallbackTint = if (isDark) Color.White else style.accentColor,
          modifier = Modifier.fillMaxSize(),
        )

        Surface(
          color = if (outOfStock) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
          shape = RoundedCornerShape(999.dp),
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(8.dp),
        ) {
          Text(
            text = "${item.quantity} uds.",
            style = MonoMetricStyle.copy(
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              color = if (outOfStock) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
            ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (item.code.isNotBlank()) {
          Surface(
            color = style.accentColor.copy(alpha = 0.14f),
            shape = RoundedCornerShape(6.dp),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(3.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.QrCode2,
                contentDescription = null,
                tint = if (isDark) style.containerLight else style.accentColor,
                modifier = Modifier.size(12.dp),
              )
              Text(
                text = item.code,
                style = MonoMetricStyle.copy(
                  fontSize = 10.sp,
                  fontWeight = FontWeight.Bold,
                  color = if (isDark) style.containerLight else style.accentColor,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        Text(
          text = item.name,
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
          minLines = 2,
        )

        if (item.hasPendingWrites) {
          Text(
            text = "Pendiente de sincronizar",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.tertiary,
            maxLines = 1,
          )
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.SpaceBetween,
        ) {
          IconButton(
            onClick = { onAdjustQuantity(-1) },
            enabled = item.quantity > 0,
            modifier = Modifier
              .size(48.dp)
              .testTag("inventory_dec_${item.id}"),
          ) {
            Icon(Icons.Rounded.Remove, contentDescription = "Restar 1 a ${item.name}")
          }
          Text(
            text = "${item.quantity}",
            style = MonoMetricStyle.copy(
              fontSize = 16.sp,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            ),
          )
          IconButton(
            onClick = { onAdjustQuantity(1) },
            modifier = Modifier
              .size(48.dp)
              .testTag("inventory_inc_${item.id}"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "Sumar 1 a ${item.name}")
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          IconButton(
            onClick = onEdit,
            modifier = Modifier
              .size(40.dp)
              .testTag("inventory_edit_${item.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Edit,
              contentDescription = "Editar ${item.name}",
              modifier = Modifier.size(18.dp),
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier
              .size(40.dp)
              .testTag("inventory_delete_${item.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = "Eliminar ${item.name}",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
private fun InventoryPhotoView(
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

@Composable
private fun InventoryItemEditorDialog(
  initialItem: InventoryItem?,
  defaultCategory: InventoryCategory,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onSave: (InventoryItem) -> Unit,
) {
  val context = LocalContext.current
  val isEditing = initialItem != null

  var name by remember(initialItem?.id) { mutableStateOf(initialItem?.name.orEmpty()) }
  var code by remember(initialItem?.id) { mutableStateOf(initialItem?.code.orEmpty()) }
  var quantityText by remember(initialItem?.id) {
    mutableStateOf((initialItem?.quantity ?: 1).toString())
  }
  var category by remember(initialItem?.id, defaultCategory) {
    mutableStateOf(initialItem?.resolvedCategory ?: defaultCategory)
  }
  var photoUrl by remember(initialItem?.id) { mutableStateOf(initialItem?.photoUrl.orEmpty()) }
  var photoError by remember { mutableStateOf<String?>(null) }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    val encoded = encodeInventoryPhotoToDataUri(context, uri)
    if (encoded != null) {
      photoUrl = encoded
      photoError = null
    } else {
      photoError = "No se pudo procesar la imagen seleccionada"
    }
  }

  val parsedQuantity = quantityText.toIntOrNull()?.coerceIn(0, 1_000_000) ?: 0
  val canSave = !isMutating && name.trim().isNotEmpty()

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (isEditing) "Editar ítem" else "Nuevo ítem de inventario") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.size(72.dp),
          ) {
            InventoryPhotoView(
              photoUrl = photoUrl,
              contentDescription = "Vista previa de foto",
              fallbackIcon = styleForInventoryCategory(category).icon,
              fallbackTint = styleForInventoryCategory(category).accentColor,
              modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(14.dp)),
            )
          }
          Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            FilledTonalButton(
              onClick = {
                photoPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
              },
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("inventory_pick_photo_button"),
            ) {
              Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (photoUrl.isBlank()) "Elegir foto" else "Cambiar foto")
            }
            if (photoUrl.isNotBlank()) {
              TextButton(
                onClick = { photoUrl = "" },
                modifier = Modifier.align(Alignment.Start),
              ) {
                Text("Quitar foto")
              }
            }
          }
        }

        if (photoError != null) {
          Text(
            text = photoError.orEmpty(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
          )
        }

        OutlinedTextField(
          value = name,
          onValueChange = { if (it.length <= 120) name = it },
          label = { Text("Nombre del ítem *") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("inventory_name_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = quantityText,
            onValueChange = { raw -> quantityText = raw.filter(Char::isDigit).take(7) },
            label = { Text("Cantidad") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier
              .weight(1f)
              .testTag("inventory_quantity_input"),
          )
          OutlinedTextField(
            value = code,
            onValueChange = { if (it.length <= 40) code = it },
            label = { Text("Código") },
            singleLine = true,
            modifier = Modifier
              .weight(1f)
              .testTag("inventory_code_input"),
          )
        }

        Text(
          text = "Categoría",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          InventoryCategory.entries.forEach { cat ->
            FilterChip(
              selected = category == cat,
              onClick = { category = cat },
              label = { Text(cat.shortLabel) },
              modifier = Modifier.testTag("inventory_editor_cat_${cat.name.lowercase(Locale.ROOT)}"),
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(
            (initialItem ?: InventoryItem()).copy(
              name = name.trim(),
              code = code.trim(),
              category = category.name,
              quantity = parsedQuantity,
              photoUrl = photoUrl.trim(),
            )
          )
        },
        enabled = canSave,
        modifier = Modifier.testTag("inventory_save_item_button"),
      ) {
        Text(if (isEditing) "Guardar" else "Agregar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )
}

private fun encodeInventoryPhotoToDataUri(context: Context, uri: Uri): String? = runCatching {
  val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  context.contentResolver.openInputStream(uri)?.use { stream ->
    BitmapFactory.decodeStream(stream, null, boundsOptions)
  }
  val srcW = boundsOptions.outWidth
  val srcH = boundsOptions.outHeight
  if (srcW <= 0 || srcH <= 0) return null

  var sampleSize = 1
  while ((srcW / sampleSize) > 640 || (srcH / sampleSize) > 640) {
    sampleSize *= 2
  }
  val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
  val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
    BitmapFactory.decodeStream(stream, null, decodeOptions)
  } ?: return null

  val maxDim = 320
  val scale = minOf(1f, maxDim.toFloat() / max(decoded.width, decoded.height).toFloat())
  val targetW = (decoded.width * scale).roundToInt().coerceAtLeast(32)
  val targetH = (decoded.height * scale).roundToInt().coerceAtLeast(32)
  val scaled = if (decoded.width != targetW || decoded.height != targetH) {
    Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
      if (it !== decoded) decoded.recycle()
    }
  } else {
    decoded
  }

  var quality = 80
  var bytes: ByteArray
  do {
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
    bytes = out.toByteArray()
    quality -= 10
  } while (bytes.size > 140_000 && quality >= 30)
  scaled.recycle()

  val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
  val dataUri = "data:image/jpeg;base64,$encoded"
  if (dataUri.length <= 250_000) dataUri else null
}.getOrNull()
