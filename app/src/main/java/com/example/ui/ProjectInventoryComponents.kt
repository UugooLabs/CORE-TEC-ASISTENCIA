package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AddShoppingCart
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.ShoppingCart
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.InventoryCategory
import com.example.model.InventoryItem
import com.example.model.InventoryRequest
import com.example.model.InventoryRequestLine
import com.example.model.InventoryRequestStatus
import com.example.model.InventoryUnit
import com.example.model.Project
import com.example.model.ProjectInventoryItem
import com.example.model.ProjectInventoryOrigin
import com.example.model.buildInventoryItemGroups
import com.example.model.evaluateInventoryItemAlerts
import com.example.model.formatInventoryQuantity
import com.example.ui.theme.MonoMetricStyle
import java.util.Locale

@Composable
internal fun ProjectInventoryAssignedSection(
  projectItems: List<ProjectInventoryItem>,
  selectedProject: Project?,
  selectedCategory: InventoryCategory?,
  searchQuery: String,
  isDark: Boolean,
  canRequestViaCart: Boolean,
  canDirectProjectEntry: Boolean = false,
  cartCount: Int = 0,
  onSelectCategory: (InventoryCategory?) -> Unit,
  onOpenWarehouseTab: () -> Unit,
  onOpenCart: () -> Unit = {},
  onOpenDirectEntry: () -> Unit = {},
  onOpenExportExcel: () -> Unit = {},
  onToggleReconciled: (ProjectInventoryItem) -> Unit = {},
) {
  val cleanQ = remember(searchQuery) { searchQuery.trim().lowercase(Locale.ROOT) }
  val filtered = remember(projectItems, selectedCategory, cleanQ) {
    projectItems.filter { item ->
      val catOk = selectedCategory == null || item.resolvedCategory == selectedCategory
      val qOk = cleanQ.isBlank() ||
        item.name.lowercase(Locale.ROOT).contains(cleanQ) ||
        item.code.lowercase(Locale.ROOT).contains(cleanQ) ||
        item.brand.lowercase(Locale.ROOT).contains(cleanQ) ||
        item.documentRef.lowercase(Locale.ROOT).contains(cleanQ) ||
        item.supplierName.lowercase(Locale.ROOT).contains(cleanQ)
      catOk && qOk
    }
  }

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (canRequestViaCart) {
      Surface(
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.AddShoppingCart,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(22.dp),
          )
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "¿Necesitas materiales o herramientas?",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = if (cartCount > 0) "Tienes $cartCount artículo(s) en tu carrito listo(s) para pedir." else "Selecciona artículos del catálogo de Bodega para armar tu pedido.",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f),
            )
          }
          Button(
            onClick = if (cartCount > 0) onOpenCart else onOpenWarehouseTab,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
            modifier = Modifier
              .height(40.dp)
              .testTag("project_make_request_cta"),
            shape = RoundedCornerShape(12.dp),
          ) {
            Text(
              text = if (cartCount > 0) "Enviar ($cartCount)" else "Hacer solicitud",
              fontSize = 12.sp,
              maxLines = 1,
            )
          }
        }
      }
    }

    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      if (canDirectProjectEntry && selectedProject != null) {
        FilledTonalButton(
          onClick = onOpenDirectEntry,
          modifier = Modifier
            .weight(1f)
            .height(44.dp)
            .testTag("project_direct_entry_btn"),
          shape = RoundedCornerShape(12.dp),
          contentPadding = PaddingValues(horizontal = 10.dp),
        ) {
          Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(17.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Ingreso directo", fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
      }
      OutlinedButton(
        onClick = onOpenExportExcel,
        modifier = Modifier
          .weight(1f)
          .height(44.dp)
          .testTag("project_export_excel_btn"),
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 10.dp),
      ) {
        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(17.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Exportar Excel", fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
      }
    }

    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = selectedCategory == null,
        onClick = { onSelectCategory(null) },
        label = { Text("Todas (${projectItems.size})") },
      )
      InventoryCategory.entries.forEach { cat ->
        val cnt = projectItems.count { it.resolvedCategory == cat }
        FilterChip(
          selected = selectedCategory == cat,
          onClick = { onSelectCategory(if (selectedCategory == cat) null else cat) },
          label = { Text("${cat.shortLabel} ($cnt)") },
        )
      }
    }

    if (filtered.isEmpty()) {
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
          Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(38.dp))
          Text(
            text = if (selectedProject == null) {
              "Sin proyecto seleccionado"
            } else {
              "Sin stock registrado en ${selectedProject.name}"
            },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
          )
          Text(
            text = "Los despachos desde Bodega Central y los ingresos directos a obra aparecerán aquí.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
          if (canDirectProjectEntry && selectedProject != null) {
            Button(
              onClick = onOpenDirectEntry,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier
                .height(48.dp)
                .testTag("project_empty_direct_entry_btn"),
            ) {
              Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Ingreso directo a proyecto")
            }
          }
          if (canRequestViaCart) {
            FilledTonalButton(
              onClick = onOpenWarehouseTab,
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.testTag("project_empty_go_warehouse_btn"),
            ) {
              Icon(Icons.Rounded.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Ver Bodega y solicitar")
            }
          }
        }
      }
    } else {
      filtered.chunked(2).forEach { row ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          row.forEach { item ->
            val category = item.resolvedCategory
            val style = styleForInventoryCategory(category)
            val tintBg = if (isDark) style.containerDark.copy(alpha = 0.5f) else style.containerLight.copy(alpha = 0.7f)
            val cond = item.resolvedCondition
            Card(
              modifier = Modifier
                .weight(1f)
                .testTag("project_inv_card_${item.id}"),
              shape = RoundedCornerShape(18.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                  modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.22f)
                    .background(tintBg),
                ) {
                  InventoryPhotoView(
                    photoUrl = item.photoUrl,
                    contentDescription = item.name,
                    fallbackIcon = style.icon,
                    fallbackTint = if (isDark) Color.White else style.accentColor,
                    modifier = Modifier.fillMaxSize(),
                  )
                  Surface(
                    color = if (item.quantity <= 0.0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier
                      .align(Alignment.TopEnd)
                      .padding(8.dp),
                  ) {
                    Text(
                      text = "${formatInventoryQuantity(item.quantity)} ${item.resolvedUnit.shortLabel}",
                      style = MonoMetricStyle.copy(
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (item.quantity <= 0.0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                      ),
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    )
                  }
                }
                Column(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  val origin = item.resolvedOrigin
                  val (originBg, originFg) = when (origin) {
                    ProjectInventoryOrigin.BODEGA_DESPACHO -> Color(0xFFDCFCE7) to Color(0xFF166534)
                    ProjectInventoryOrigin.BODEGA_SIN_DESCUENTO -> Color(0xFFFEF3C7) to Color(0xFF92400E)
                    ProjectInventoryOrigin.COMPRA_DIRECTA -> Color(0xFFE0F2FE) to Color(0xFF075985)
                  }
                  Surface(color = originBg, shape = RoundedCornerShape(6.dp)) {
                    Text(
                      text = origin.shortBadge,
                      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                      color = originFg,
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                      maxLines = 1,
                    )
                  }
                  if (item.code.isNotBlank()) {
                    Text(
                      text = "Cód. ${item.code}",
                      style = MonoMetricStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                      color = style.accentColor,
                      maxLines = 1,
                    )
                  }
                  Text(
                    text = item.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    minLines = 2,
                  )
                  if (item.brand.isNotBlank()) {
                    Text(
                      text = item.brand,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                    )
                  }
                  if (item.documentRef.isNotBlank() || item.supplierName.isNotBlank()) {
                    val docParts = listOfNotNull(
                      item.documentRef.takeIf { it.isNotBlank() }?.let { "Doc. $it" },
                      item.supplierName.takeIf { it.isNotBlank() },
                    )
                    Text(
                      text = docParts.joinToString(" · "),
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  }
                  if (cond != null) {
                    ConditionPill(condition = cond)
                  }
                  if (origin != ProjectInventoryOrigin.BODEGA_DESPACHO) {
                    val recBg = if (item.reconciledWithWarehouse) Color(0xFFDCFCE7) else Color(0xFFFEE2E2)
                    val recFg = if (item.reconciledWithWarehouse) Color(0xFF166534) else Color(0xFF991B1B)
                    val recText = if (item.reconciledWithWarehouse) "✓ Conciliado" else "Pendiente conciliar"
                    if (canDirectProjectEntry) {
                      Surface(
                        onClick = { onToggleReconciled(item) },
                        color = recBg,
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.testTag("project_reconcile_pill_${item.id}"),
                      ) {
                        Text(
                          text = recText,
                          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                          color = recFg,
                          modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                          maxLines = 1,
                        )
                      }
                    } else {
                      Surface(color = recBg, shape = RoundedCornerShape(8.dp)) {
                        Text(
                          text = recText,
                          style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                          color = recFg,
                          modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                          maxLines = 1,
                        )
                      }
                    }
                  }
                }
              }
            }
          }
          if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
        }
      }
    }
  }
}

@Composable
internal fun WarehouseReadOnlySection(
  items: List<InventoryItem>,
  selectedCategory: InventoryCategory?,
  searchQuery: String,
  groupSimilar: Boolean = true,
  isDark: Boolean,
  canRequestViaCart: Boolean,
  cartLines: List<InventoryRequestLine> = emptyList(),
  onSelectCategory: (InventoryCategory?) -> Unit,
  onToggleGroupSimilar: () -> Unit = {},
  onAddToCart: (InventoryItem) -> Unit,
  onUpdateCartQty: (lineId: String, nextQty: Double) -> Unit = { _, _ -> },
  onOpenCart: () -> Unit = {},
  onSuggestNewItem: () -> Unit,
) {
  val cleanQ = remember(searchQuery) { searchQuery.trim().lowercase(Locale.ROOT) }
  val filtered = remember(items, selectedCategory, cleanQ) {
    items.filter { item ->
      val catOk = selectedCategory == null || item.resolvedCategory == selectedCategory
      val qOk = cleanQ.isBlank() ||
        item.name.lowercase(Locale.ROOT).contains(cleanQ) ||
        item.code.lowercase(Locale.ROOT).contains(cleanQ) ||
        item.brand.lowercase(Locale.ROOT).contains(cleanQ) ||
        item.location.lowercase(Locale.ROOT).contains(cleanQ) ||
        item.groupName.lowercase(Locale.ROOT).contains(cleanQ)
      catOk && qOk
    }
  }
  val groups = remember(filtered, groupSimilar) {
    buildInventoryItemGroups(filtered, groupSimilar)
  }
  var expandedGroupKeys by remember { mutableStateOf(setOf<String>()) }

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = groupSimilar,
        onClick = onToggleGroupSimilar,
        label = { Text(if (groupSimilar) "🗂️ Agrupados" else "Agrupar similares") },
        modifier = Modifier.testTag("readonly_group_similar_chip"),
      )
      FilterChip(
        selected = selectedCategory == null,
        onClick = { onSelectCategory(null) },
        label = { Text("Todas (${items.size})") },
      )
      InventoryCategory.entries.forEach { cat ->
        val cnt = items.count { it.resolvedCategory == cat }
        FilterChip(
          selected = selectedCategory == cat,
          onClick = { onSelectCategory(if (selectedCategory == cat) null else cat) },
          label = { Text("${cat.shortLabel} ($cnt)") },
        )
      }
    }

    if (canRequestViaCart) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        FilledTonalButton(
          onClick = onSuggestNewItem,
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("project_suggest_new_item_btn"),
          shape = RoundedCornerShape(14.dp),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Ítem nuevo", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Button(
          onClick = onOpenCart,
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("warehouse_open_cart_cta"),
          shape = RoundedCornerShape(14.dp),
        ) {
          Icon(Icons.Rounded.ShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            text = if (cartLines.isEmpty()) "Ver carrito" else "Carrito (${cartLines.size})",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }
    }

    if (groups.isEmpty()) {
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
          Icon(Icons.Rounded.Inventory2, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
          Text("Sin ítems con este filtro", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
        }
      }
    } else {
      val groupedBlocks = groups.filter { it.isGrouped }
      val singleItems = groups.filter { !it.isGrouped }.map { it.items.first() }

      groupedBlocks.forEach { group ->
        val isExpanded = group.key in expandedGroupKeys
        ProjectWarehouseGroupedCard(
          group = group,
          expanded = isExpanded,
          isDark = isDark,
          canRequestViaCart = canRequestViaCart,
          cartLines = cartLines,
          onToggleExpand = {
            expandedGroupKeys = if (isExpanded) expandedGroupKeys - group.key else expandedGroupKeys + group.key
          },
          onAddToCart = onAddToCart,
          onUpdateCartQty = onUpdateCartQty,
        )
      }

      singleItems.chunked(2).forEach { row ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          row.forEach { item ->
            ReadOnlyWarehouseItemCard(
              item = item,
              isDark = isDark,
              canRequestViaCart = canRequestViaCart,
              cartLines = cartLines,
              onAddToCart = { onAddToCart(item) },
              onUpdateCartQty = onUpdateCartQty,
              modifier = Modifier.weight(1f),
            )
          }
          if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
        }
      }
    }
  }
}

@Composable
internal fun ReadOnlyWarehouseItemCard(
  item: InventoryItem,
  isDark: Boolean,
  canRequestViaCart: Boolean,
  cartLines: List<InventoryRequestLine>,
  onAddToCart: () -> Unit,
  onUpdateCartQty: (lineId: String, nextQty: Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val category = item.resolvedCategory
  val style = styleForInventoryCategory(category)
  val tintBg = if (isDark) style.containerDark.copy(alpha = 0.5f) else style.containerLight.copy(alpha = 0.7f)
  val alerts = evaluateInventoryItemAlerts(item)
  val cond = item.resolvedCondition

  Card(
    modifier = modifier.testTag("readonly_warehouse_card_${item.id}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(modifier = Modifier.fillMaxWidth()) {
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(1.22f)
          .background(tintBg),
      ) {
        InventoryPhotoView(
          photoUrl = item.photoUrl,
          contentDescription = item.name,
          fallbackIcon = style.icon,
          fallbackTint = if (isDark) Color.White else style.accentColor,
          modifier = Modifier.fillMaxSize(),
        )
        Surface(
          color = if (item.quantity <= 0.0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
          shape = RoundedCornerShape(999.dp),
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(8.dp),
        ) {
          Text(
            text = "${formatInventoryQuantity(item.quantity)} ${item.resolvedUnit.shortLabel}",
            style = MonoMetricStyle.copy(
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              color = if (item.quantity <= 0.0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
            ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        if (item.code.isNotBlank() || item.location.isNotBlank()) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            if (item.code.isNotBlank()) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(11.dp), tint = style.accentColor)
                Text(
                  text = item.code,
                  style = MonoMetricStyle.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                  color = style.accentColor,
                  maxLines = 1,
                )
              }
            }
            if (item.location.isNotBlank()) {
              Surface(color = Color(0xFFE0F2FE), shape = RoundedCornerShape(6.dp)) {
                Text(
                  text = "📍 ${item.location}",
                  style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                  color = Color(0xFF075985),
                  modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                  maxLines = 1,
                )
              }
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
        if (item.brand.isNotBlank()) {
          Text(
            text = "Marca: ${item.brand}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (cond != null) {
          ConditionPill(condition = cond)
        }
        if (alerts.isExpired || alerts.isExpiringSoon) {
          Text(
            text = if (alerts.isExpired) "Vencido" else "Vence en ${alerts.daysUntilExpiry}d",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.error,
          )
        }
        if (canRequestViaCart) {
          val cartLine = cartLines.firstOrNull { !it.isNewItemRequest && it.inventoryItemId == item.id }
          if (cartLine == null) {
            Button(
              onClick = onAddToCart,
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
              modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .testTag("add_to_cart_btn_${item.id}"),
              shape = RoundedCornerShape(10.dp),
            ) {
              Icon(Icons.Rounded.AddShoppingCart, contentDescription = null, modifier = Modifier.size(15.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Al carrito", fontSize = 11.5.sp, maxLines = 1)
            }
          } else {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary),
              modifier = Modifier
                .fillMaxWidth()
                .height(40.dp)
                .testTag("cart_stepper_${item.id}"),
            ) {
              Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                IconButton(
                  onClick = { onUpdateCartQty(cartLine.id, (cartLine.requestedQty - 1.0).coerceAtLeast(0.0)) },
                  modifier = Modifier.size(38.dp),
                ) {
                  Icon(Icons.Rounded.Remove, contentDescription = "Quitar uno del carrito", modifier = Modifier.size(16.dp))
                }
                Text(
                  text = "${formatInventoryQuantity(cartLine.requestedQty)} en carrito",
                  style = MonoMetricStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                  maxLines = 1,
                )
                IconButton(
                  onClick = { onUpdateCartQty(cartLine.id, cartLine.requestedQty + 1.0) },
                  modifier = Modifier.size(38.dp),
                ) {
                  Icon(Icons.Rounded.Add, contentDescription = "Sumar uno al carrito", modifier = Modifier.size(16.dp))
                }
              }
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun ProjectMyRequestsSection(
  requests: List<InventoryRequest>,
  currentUserEmail: String,
  isMutating: Boolean,
  canRequestViaCart: Boolean = false,
  cartCount: Int = 0,
  onOpenWarehouseTab: () -> Unit = {},
  onOpenCart: () -> Unit = {},
  onCancelRequest: (String) -> Unit,
) {
  val cleanEmail = remember(currentUserEmail) { currentUserEmail.trim().lowercase(Locale.ROOT) }
  val sorted = remember(requests) { requests.sortedByDescending { it.requestedAtMillis } }

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    if (canRequestViaCart) {
      Button(
        onClick = if (cartCount > 0) onOpenCart else onOpenWarehouseTab,
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("requests_new_request_cta"),
        shape = RoundedCornerShape(14.dp),
      ) {
        Icon(Icons.Rounded.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          if (cartCount > 0) "Completar y enviar pedido ($cartCount en carrito)"
          else "Hacer nueva solicitud a Bodega",
        )
      }
    }
    if (sorted.isEmpty()) {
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
          Icon(Icons.Rounded.ShoppingCart, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
          Text("Sin solicitudes registradas", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
          Text(
            text = "Agrega materiales desde Bodega al carrito y envíalos para que el Bodeguero los apruebe y despache a tu proyecto.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )
        }
      }
    } else {
      sorted.forEach { req ->
        val status = req.resolvedStatus
        val (bg, fg) = when (status) {
          InventoryRequestStatus.PENDING -> Color(0xFFFEF3C7) to Color(0xFF92400E)
          InventoryRequestStatus.APPROVED_DISPATCHED -> Color(0xFFDCFCE7) to Color(0xFF166534)
          InventoryRequestStatus.PARTIAL_DISPATCHED -> Color(0xFFE0F2FE) to Color(0xFF075985)
          InventoryRequestStatus.REJECTED -> Color(0xFFFEE2E2) to Color(0xFF991B1B)
        }
        val canCancel = status == InventoryRequestStatus.PENDING &&
          req.requesterEmail.trim().lowercase(Locale.ROOT) == cleanEmail

        Card(
          modifier = Modifier.fillMaxWidth(),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = if (req.projectCode.isNotBlank()) "${req.projectCode} · ${req.projectName}" else req.projectName,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                if (req.turbineNumber.isNotBlank()) {
                  Text("WTG ${req.turbineNumber}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
              }
              Surface(color = bg, shape = RoundedCornerShape(8.dp)) {
                Text(
                  text = status.label,
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = fg,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                )
              }
            }

            req.lines.forEach { line ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = (if (line.isNewItemRequest) "[Nuevo] " else "") + line.name,
                  style = MaterialTheme.typography.bodySmall,
                  modifier = Modifier.weight(1f),
                )
                Text(
                  text = if (status == InventoryRequestStatus.PENDING) {
                    "${formatInventoryQuantity(line.requestedQty)} ${line.resolvedUnit.shortLabel}"
                  } else {
                    "Desp. ${formatInventoryQuantity(line.approvedQty)}/${formatInventoryQuantity(line.requestedQty)}"
                  },
                  style = MonoMetricStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.SemiBold),
                )
              }
            }

            if (req.resolutionNote.isNotBlank()) {
              Text(
                text = "Bodega: ${req.resolutionNote}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            if (canCancel) {
              OutlinedButton(
                onClick = { onCancelRequest(req.id) },
                enabled = !isMutating,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(10.dp),
              ) { Text("Cancelar solicitud") }
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun InventoryCartDialog(
  cartLines: List<InventoryRequestLine>,
  eligibleProjects: List<Project>,
  defaultProjectId: String,
  isMutating: Boolean,
  onUpdateQty: (lineId: String, nextQty: Double) -> Unit,
  onRemoveLine: (lineId: String) -> Unit,
  onClearCart: () -> Unit,
  onSubmit: (project: Project, turbineNumber: String, notes: String) -> Unit,
  onBrowseCatalog: () -> Unit = {},
  onSuggestNewItem: () -> Unit = {},
  onDismiss: () -> Unit,
) {
  var selectedProjectId by remember(defaultProjectId, eligibleProjects) {
    mutableStateOf(
      defaultProjectId.takeIf { id -> eligibleProjects.any { it.id == id } }
        ?: eligibleProjects.firstOrNull()?.id.orEmpty()
    )
  }
  var turbineNumber by remember { mutableStateOf("") }
  var notes by remember { mutableStateOf("") }
  val selectedProject = eligibleProjects.firstOrNull { it.id == selectedProjectId }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Carrito de pedido a Bodega (${cartLines.size})") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (cartLines.isEmpty()) {
          Text(
            text = "Tu carrito está vacío. Selecciona artículos del catálogo de Bodega o solicita un ítem nuevo para armar tu pedido.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          FilledTonalButton(
            onClick = {
              onDismiss()
              onBrowseCatalog()
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
          ) {
            Icon(Icons.Rounded.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Ir al catálogo de Bodega")
          }
          OutlinedButton(
            onClick = {
              onDismiss()
              onSuggestNewItem()
            },
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Solicitar ítem nuevo")
          }
        } else {
          if (eligibleProjects.isNotEmpty()) {
            Text("Proyecto destino *", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              eligibleProjects.forEach { proj ->
                val label = if (proj.code.isNotBlank()) "${proj.code} · ${proj.name}" else proj.name
                FilterChip(
                  selected = selectedProjectId == proj.id,
                  onClick = { selectedProjectId = proj.id },
                  label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  modifier = Modifier.fillMaxWidth(),
                )
              }
            }
          }

          cartLines.forEach { line ->
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = (if (line.isNewItemRequest) "[Nuevo] " else "") + line.name,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = line.resolvedUnit.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                IconButton(
                  onClick = { onUpdateQty(line.id, (line.requestedQty - 1.0).coerceAtLeast(0.0)) },
                  modifier = Modifier.size(34.dp),
                ) { Icon(Icons.Rounded.Remove, contentDescription = "Restar", modifier = Modifier.size(16.dp)) }
                Text(
                  text = formatInventoryQuantity(line.requestedQty),
                  style = MonoMetricStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                )
                IconButton(
                  onClick = { onUpdateQty(line.id, line.requestedQty + 1.0) },
                  modifier = Modifier.size(34.dp),
                ) { Icon(Icons.Rounded.Add, contentDescription = "Sumar", modifier = Modifier.size(16.dp)) }
                IconButton(
                  onClick = { onRemoveLine(line.id) },
                  modifier = Modifier.size(34.dp),
                ) {
                  Icon(Icons.Rounded.DeleteOutline, contentDescription = "Quitar", tint = MaterialTheme.colorScheme.error, modifier = Modifier.size(16.dp))
                }
              }
            }
          }

          OutlinedTextField(
            value = turbineNumber,
            onValueChange = { if (it.length <= 60) turbineNumber = it },
            label = { Text("N° de turbina (opcional)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = notes,
            onValueChange = { if (it.length <= 280) notes = it },
            label = { Text("Observaciones del pedido (opcional)") },
            singleLine = false,
            maxLines = 3,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    },
    confirmButton = {
      if (cartLines.isNotEmpty()) {
        Button(
          onClick = {
            if (selectedProject != null) {
              onSubmit(selectedProject, turbineNumber.trim(), notes.trim())
            }
          },
          enabled = !isMutating && selectedProject != null && cartLines.isNotEmpty(),
          modifier = Modifier.testTag("submit_cart_request_btn"),
        ) { Text("Enviar pedido") }
      }
    },
    dismissButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (cartLines.isNotEmpty()) {
          TextButton(onClick = onClearCart) { Text("Vaciar") }
        }
        TextButton(onClick = onDismiss) { Text("Cerrar") }
      }
    },
  )
}

@Composable
internal fun SuggestNewItemCartDialog(
  savedBrands: List<String>,
  defaultCategory: InventoryCategory,
  onAddSuggestion: (
    name: String,
    code: String,
    category: InventoryCategory,
    unit: InventoryUnit,
    brand: String,
    qty: Double,
    notes: String,
  ) -> Unit,
  onDismiss: () -> Unit,
) {
  var name by remember { mutableStateOf("") }
  var code by remember { mutableStateOf("") }
  var category by remember { mutableStateOf(defaultCategory) }
  var unit by remember { mutableStateOf(InventoryUnit.UNID) }
  var brand by remember { mutableStateOf("") }
  var qtyText by remember { mutableStateOf("1") }
  var notes by remember { mutableStateOf("") }
  val parsedQty = qtyText.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Solicitar ítem nuevo a Bodega") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Si el material aún no existe en Bodega, agrégalo al carrito para que el Bodeguero lo dé de alta y lo despache.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = name,
          onValueChange = { if (it.length <= 80) name = it },
          label = { Text("Nombre del ítem *") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("suggest_item_name_input"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = qtyText,
            onValueChange = { raw ->
              val clean = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
              if (clean.count { it == '.' } <= 1 && clean.length <= 10) qtyText = clean
            },
            label = { Text("Cantidad *") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = code,
            onValueChange = { if (it.length <= 40) code = it },
            label = { Text("Código / Ref.") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        Text("Categoría", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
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
            )
          }
        }
        Text("Unidad", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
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
        OutlinedTextField(
          value = brand,
          onValueChange = { if (it.length <= 60) brand = it },
          label = { Text("Marca sugerida (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        if (savedBrands.isNotEmpty()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            savedBrands.take(10).forEach { b ->
              FilterChip(
                selected = brand.trim().equals(b, ignoreCase = true),
                onClick = { brand = b },
                label = { Text(b) },
              )
            }
          }
        }
        OutlinedTextField(
          value = notes,
          onValueChange = { if (it.length <= 200) notes = it },
          label = { Text("Detalle / especificación (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onAddSuggestion(name.trim(), code.trim(), category, unit, brand.trim(), parsedQty, notes.trim())
        },
        enabled = name.trim().isNotEmpty() && parsedQty > 0.0,
        modifier = Modifier.testTag("confirm_suggest_new_item_btn"),
      ) { Text("Agregar al carrito") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}
