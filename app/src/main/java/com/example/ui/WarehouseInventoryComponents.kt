package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.rounded.AssignmentReturn
import androidx.compose.material.icons.automirrored.rounded.CallMade
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.InventoryAlertStatus
import com.example.model.InventoryArea
import com.example.model.InventoryCategory
import com.example.model.InventoryCondition
import com.example.model.InventoryControlReason
import com.example.model.InventoryControlType
import com.example.model.InventoryDestinationType
import com.example.model.InventoryEgresoReason
import com.example.model.InventoryIngresoReason
import com.example.model.InventoryItem
import com.example.model.InventoryMovement
import com.example.model.InventoryMovementType
import com.example.model.InventoryRequest
import com.example.model.InventoryRequestStatus
import com.example.model.InventoryUnit
import com.example.model.Project
import com.example.model.ProjectInventoryItem
import com.example.model.evaluateInventoryItemAlerts
import com.example.model.formatInventoryQuantity
import com.example.ui.theme.MonoMetricStyle
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.roundToInt

enum class WarehouseStockFilter(val label: String) {
  ALL("Todos"),
  CONTROLADO("Controlados"),
  ALERTS("Alertas"),
}

@Composable
internal fun WarehouseAlertSummaryStrip(
  items: List<InventoryItem>,
  pendingRequestsCount: Int,
  selectedFilter: WarehouseStockFilter,
  onSelectFilter: (WarehouseStockFilter) -> Unit,
  onOpenRequestsTab: () -> Unit,
) {
  val alertPairs = remember(items) { items.map { it to evaluateInventoryItemAlerts(it) } }
  val expiredCount = remember(alertPairs) { alertPairs.count { it.second.isExpired } }
  val expiringCount = remember(alertPairs) { alertPairs.count { it.second.isExpiringSoon } }
  val lowOrOutCount = remember(alertPairs) { alertPairs.count { it.second.isLowStock || it.second.isOutOfStock } }
  val controlledAlertCount = remember(alertPairs) {
    alertPairs.count { it.first.resolvedControlType == InventoryControlType.CONTROLADO && it.second.hasAnyAlert }
  }
  val conditionWarnCount = remember(alertPairs) { alertPairs.count { it.second.needsAttentionCondition } }

  if (expiredCount == 0 && expiringCount == 0 && lowOrOutCount == 0 && controlledAlertCount == 0 && conditionWarnCount == 0 && pendingRequestsCount == 0) {
    return
  }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.WarningAmber,
          contentDescription = null,
          tint = Color(0xFFD97706),
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = "Panel de alertas de Bodega",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        )
      }
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        if (pendingRequestsCount > 0) {
          FilterChip(
            selected = false,
            onClick = onOpenRequestsTab,
            label = { Text("$pendingRequestsCount solicitudes pendientes") },
          )
        }
        if (expiredCount > 0) {
          FilterChip(
            selected = selectedFilter == WarehouseStockFilter.ALERTS,
            onClick = { onSelectFilter(WarehouseStockFilter.ALERTS) },
            label = { Text("$expiredCount vencidos") },
          )
        }
        if (expiringCount > 0) {
          FilterChip(
            selected = selectedFilter == WarehouseStockFilter.ALERTS,
            onClick = { onSelectFilter(WarehouseStockFilter.ALERTS) },
            label = { Text("$expiringCount por vencer") },
          )
        }
        if (lowOrOutCount > 0) {
          FilterChip(
            selected = selectedFilter == WarehouseStockFilter.ALERTS,
            onClick = { onSelectFilter(WarehouseStockFilter.ALERTS) },
            label = { Text("$lowOrOutCount bajo stock/cero") },
          )
        }
        if (conditionWarnCount > 0) {
          FilterChip(
            selected = selectedFilter == WarehouseStockFilter.ALERTS,
            onClick = { onSelectFilter(WarehouseStockFilter.ALERTS) },
            label = { Text("$conditionWarnCount estado/daño") },
          )
        }
        if (controlledAlertCount > 0) {
          FilterChip(
            selected = selectedFilter == WarehouseStockFilter.CONTROLADO,
            onClick = { onSelectFilter(WarehouseStockFilter.CONTROLADO) },
            label = { Text("$controlledAlertCount controlados c/alerta") },
          )
        }
      }
    }
  }
}

@Composable
internal fun WarehouseSupermarketCard(
  item: InventoryItem,
  alerts: InventoryAlertStatus,
  isDark: Boolean,
  onIngreso: () -> Unit,
  onEgreso: () -> Unit,
  onDevolucion: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val category = item.resolvedCategory
  val unit = item.resolvedUnit
  val area = item.resolvedArea
  val style = styleForInventoryCategory(category)
  val tintBg = if (isDark) style.containerDark.copy(alpha = 0.5f) else style.containerLight.copy(alpha = 0.7f)
  val outOfStock = item.quantity <= 0.0
  val isControlled = item.resolvedControlType == InventoryControlType.CONTROLADO
  val cond = item.resolvedCondition

  Card(
    modifier = modifier
      .clickable(onClick = onEdit)
      .testTag("warehouse_item_card_${item.id}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      width = if (alerts.isExpired || alerts.isDamaged) 1.5.dp else 1.dp,
      color = when {
        alerts.isExpired || alerts.isDamaged -> MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
        alerts.hasAnyAlert -> Color(0xFFD97706).copy(alpha = 0.65f)
        else -> MaterialTheme.colorScheme.outlineVariant
      },
    ),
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
          color = when {
            outOfStock -> MaterialTheme.colorScheme.errorContainer
            alerts.isLowStock -> Color(0xFFFEF3C7)
            else -> MaterialTheme.colorScheme.primaryContainer
          },
          shape = RoundedCornerShape(999.dp),
          modifier = Modifier
            .align(Alignment.TopEnd)
            .padding(8.dp),
        ) {
          Text(
            text = "${formatInventoryQuantity(item.quantity)} ${unit.shortLabel}",
            style = MonoMetricStyle.copy(
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              color = when {
                outOfStock -> MaterialTheme.colorScheme.onErrorContainer
                alerts.isLowStock -> Color(0xFF92400E)
                else -> MaterialTheme.colorScheme.onPrimaryContainer
              },
            ),
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }

        if (isControlled) {
          Surface(
            color = Color(0xFF312E81),
            shape = RoundedCornerShape(999.dp),
            modifier = Modifier
              .align(Alignment.TopStart)
              .padding(8.dp),
          ) {
            Text(
              text = "Controlado",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
              color = Color.White,
              modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
            )
          }
        }
      }

      Column(
        modifier = Modifier
          .fillMaxWidth()
          .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
      ) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (item.code.isNotBlank()) {
            Surface(
              color = style.accentColor.copy(alpha = 0.14f),
              shape = RoundedCornerShape(6.dp),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.QrCode2,
                  contentDescription = null,
                  tint = if (isDark) style.containerLight else style.accentColor,
                  modifier = Modifier.size(11.dp),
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
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = area.label,
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          if (item.location.isNotBlank()) {
            Surface(
              color = Color(0xFFE0F2FE),
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(
                text = "📍 ${item.location}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                color = Color(0xFF075985),
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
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

        if (item.brand.isNotBlank()) {
          Text(
            text = "Marca: ${item.brand}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        // Physical condition badge ONLY when category supports condition (!CONSUMIBLES)
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (cond != null) {
            ConditionPill(condition = cond)
          }
          if (item.minStock > 0.0) {
            Surface(
              color = if (alerts.isLowStock || outOfStock) Color(0xFFFEF3C7) else MaterialTheme.colorScheme.surfaceVariant,
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(
                text = "Mín ${formatInventoryQuantity(item.minStock)}",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold),
                color = if (alerts.isLowStock || outOfStock) Color(0xFF92400E) else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                maxLines = 1,
              )
            }
          }
        }

        if (alerts.isExpired || alerts.isExpiringSoon) {
          val expLabel = if (alerts.isExpired) {
            "Vencido (${item.expiryDate})"
          } else {
            "Vence en ${alerts.daysUntilExpiry}d"
          }
          Surface(
            color = if (alerts.isExpired) MaterialTheme.colorScheme.errorContainer else Color(0xFFFEF3C7),
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = expLabel,
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
              color = if (alerts.isExpired) MaterialTheme.colorScheme.onErrorContainer else Color(0xFF92400E),
              modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        // Warehouse movement buttons: Ingreso / Egreso / Devolución
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          FilledTonalButton(
            onClick = onIngreso,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            modifier = Modifier
              .weight(1f)
              .height(36.dp)
              .testTag("warehouse_ingreso_btn_${item.id}"),
            shape = RoundedCornerShape(10.dp),
          ) {
            Text("+Ing", fontSize = 11.sp, maxLines = 1)
          }
          FilledTonalButton(
            onClick = onEgreso,
            enabled = item.quantity > 0.0,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            modifier = Modifier
              .weight(1f)
              .height(36.dp)
              .testTag("warehouse_egreso_btn_${item.id}"),
            shape = RoundedCornerShape(10.dp),
          ) {
            Text("-Egr", fontSize = 11.sp, maxLines = 1)
          }
          OutlinedButton(
            onClick = onDevolucion,
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
            modifier = Modifier
              .weight(1f)
              .height(36.dp)
              .testTag("warehouse_dev_btn_${item.id}"),
            shape = RoundedCornerShape(10.dp),
          ) {
            Text("Dev", fontSize = 11.sp, maxLines = 1)
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          IconButton(
            onClick = onEdit,
            modifier = Modifier
              .size(36.dp)
              .testTag("inventory_edit_${item.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Edit,
              contentDescription = "Editar ${item.name}",
              modifier = Modifier.size(17.dp),
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier
              .size(36.dp)
              .testTag("inventory_delete_${item.id}"),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = "Eliminar ${item.name}",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(17.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
internal fun ConditionPill(condition: InventoryCondition) {
  val (bg, fg) = when (condition) {
    InventoryCondition.NUEVO -> Color(0xFFDCFCE7) to Color(0xFF166534)
    InventoryCondition.BUENO -> Color(0xFFE0F2FE) to Color(0xFF075985)
    InventoryCondition.REGULAR -> Color(0xFFFEF3C7) to Color(0xFF92400E)
    InventoryCondition.CON_OBSERVACION -> Color(0xFFFFEDD5) to Color(0xFF9A3412)
    InventoryCondition.DANADO -> Color(0xFFFEE2E2) to Color(0xFF991B1B)
  }
  Surface(color = bg, shape = RoundedCornerShape(6.dp)) {
    Text(
      text = condition.label,
      style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
      color = fg,
      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
internal fun WarehouseMovementsSection(
  movements: List<InventoryMovement>,
  searchQuery: String,
  selectedType: InventoryMovementType?,
  onSelectType: (InventoryMovementType?) -> Unit,
  onRegisterDevolucionFromProject: () -> Unit,
) {
  val cleanQ = remember(searchQuery) { searchQuery.trim().lowercase(Locale.ROOT) }
  val filtered = remember(movements, selectedType, cleanQ) {
    movements.filter { m ->
      val typeOk = selectedType == null || m.resolvedMovementType == selectedType
      val qOk = cleanQ.isBlank() ||
        m.itemName.lowercase(Locale.ROOT).contains(cleanQ) ||
        m.itemCode.lowercase(Locale.ROOT).contains(cleanQ) ||
        m.projectName.lowercase(Locale.ROOT).contains(cleanQ) ||
        m.destinationDetail.lowercase(Locale.ROOT).contains(cleanQ) ||
        m.performedByName.lowercase(Locale.ROOT).contains(cleanQ) ||
        m.documentRef.lowercase(Locale.ROOT).contains(cleanQ) ||
        m.counterparty.lowercase(Locale.ROOT).contains(cleanQ) ||
        m.resolvedReasonLabel.lowercase(Locale.ROOT).contains(cleanQ)
      typeOk && qOk
    }
  }

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .horizontalScroll(rememberScrollState()),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilterChip(
        selected = selectedType == null,
        onClick = { onSelectType(null) },
        label = { Text("Todos (${movements.size})") },
      )
      InventoryMovementType.entries.forEach { t ->
        val cnt = movements.count { it.resolvedMovementType == t }
        FilterChip(
          selected = selectedType == t,
          onClick = { onSelectType(if (selectedType == t) null else t) },
          label = { Text("${t.label} ($cnt)") },
        )
      }
    }

    FilledTonalButton(
      onClick = onRegisterDevolucionFromProject,
      modifier = Modifier
        .fillMaxWidth()
        .height(48.dp)
        .testTag("warehouse_new_devolucion_button"),
      shape = RoundedCornerShape(14.dp),
    ) {
      Icon(Icons.AutoMirrored.Rounded.AssignmentReturn, contentDescription = null, modifier = Modifier.size(18.dp))
      Spacer(modifier = Modifier.width(6.dp))
      Text("Registrar devolución desde proyecto")
    }

    if (filtered.isEmpty()) {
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
          Icon(Icons.Rounded.History, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
          Text("Sin movimientos registrados", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
          Text(
            text = "Los ingresos, egresos a proyecto y devoluciones quedarán registrados aquí con fecha, responsable y estado.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    } else {
      filtered.forEach { mov ->
        val movType = mov.resolvedMovementType
        val (badgeBg, badgeFg) = when (movType) {
          InventoryMovementType.INGRESO -> Color(0xFFDCFCE7) to Color(0xFF166534)
          InventoryMovementType.EGRESO -> Color(0xFFFEF3C7) to Color(0xFF92400E)
          InventoryMovementType.DEVOLUCION -> Color(0xFFE0E7FF) to Color(0xFF3730A3)
        }
        val dateText = remember(mov.createdAtMillis) {
          if (mov.createdAtMillis > 0L) {
            SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(mov.createdAtMillis))
          } else {
            "Reciente"
          }
        }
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
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f),
              ) {
                Surface(color = badgeBg, shape = RoundedCornerShape(8.dp)) {
                  Text(
                    text = mov.resolvedReasonLabel,
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = badgeFg,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                if (!mov.affectWarehouseStock) {
                  Surface(color = Color(0xFFE0F2FE), shape = RoundedCornerShape(8.dp)) {
                    Text(
                      text = "No descuenta Central",
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                      color = Color(0xFF075985),
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                      maxLines = 1,
                    )
                  }
                }
              }
              Text(
                text = "${formatInventoryQuantity(mov.quantity)} ${mov.resolvedUnit.shortLabel}",
                style = MonoMetricStyle.copy(fontSize = 13.sp, fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
              )
            }
            Text(
              text = mov.itemName + if (mov.itemCode.isNotBlank()) " · Cód. ${mov.itemCode}" else "",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
            )
            if (mov.destinationDetail.isNotBlank() || mov.projectName.isNotBlank()) {
              Text(
                text = "Destino: ${mov.destinationDetail.ifBlank { mov.projectName }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (mov.documentRef.isNotBlank() || mov.counterparty.isNotBlank()) {
              val refParts = listOfNotNull(
                mov.documentRef.takeIf { it.isNotBlank() }?.let { "Doc. $it" },
                mov.counterparty.takeIf { it.isNotBlank() },
              )
              Text(
                text = refParts.joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (mov.resolvedCategory != InventoryCategory.CONSUMIBLES && mov.newCondition.isNotBlank()) {
              val prevLabel = InventoryCondition.fromRaw(mov.previousCondition)?.label
              val nextLabel = InventoryCondition.fromRaw(mov.newCondition)?.label ?: mov.newCondition
              val condStr = if (!prevLabel.isNullOrBlank() && prevLabel != nextLabel) {
                "Estado: $prevLabel → $nextLabel"
              } else {
                "Estado: $nextLabel"
              }
              Text(
                text = condStr,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.tertiary,
              )
            }
            if (mov.notes.isNotBlank()) {
              Text(
                text = mov.notes,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = mov.performedByName.ifBlank { mov.performedByEmail },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = dateText,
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

@Composable
internal fun WarehouseRequestsInboxSection(
  requests: List<InventoryRequest>,
  onOpenResolveDialog: (InventoryRequest) -> Unit,
) {
  val sorted = remember(requests) {
    requests.sortedWith(
      compareBy<InventoryRequest> { it.resolvedStatus != InventoryRequestStatus.PENDING }
        .thenByDescending { it.requestedAtMillis }
    )
  }

  Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
          Icon(Icons.Rounded.LocalShipping, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(36.dp))
          Text("Bandeja de solicitudes vacía", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
          Text(
            text = "Cuando un Técnico, Supervisor o Administrativo Gold envíe un pedido desde su carrito, aparecerá aquí para aprobación y despacho.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        Card(
          modifier = Modifier
            .fillMaxWidth()
            .testTag("warehouse_request_card_${req.id}"),
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(
            1.dp,
            if (status == InventoryRequestStatus.PENDING) Color(0xFFD97706).copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant,
          ),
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
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = if (req.projectCode.isNotBlank()) "${req.projectCode} · ${req.projectName}" else req.projectName,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "Solicita: ${req.requesterName.ifBlank { req.requesterEmail }}" +
                    (if (req.turbineNumber.isNotBlank()) " · WTG ${req.turbineNumber}" else ""),
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Row(
                  modifier = Modifier.weight(1f),
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  if (line.isNewItemRequest) {
                    Surface(color = Color(0xFFEDE9FE), shape = RoundedCornerShape(6.dp)) {
                      Text(
                        text = "Nuevo",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                        color = Color(0xFF5B21B6),
                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                      )
                    }
                  }
                  Text(
                    text = line.name,
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                Text(
                  text = if (status == InventoryRequestStatus.PENDING) {
                    "${formatInventoryQuantity(line.requestedQty)} ${line.resolvedUnit.shortLabel}"
                  } else {
                    "${formatInventoryQuantity(line.approvedQty)}/${formatInventoryQuantity(line.requestedQty)} ${line.resolvedUnit.shortLabel}"
                  },
                  style = MonoMetricStyle.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Bold),
                )
              }
            }

            if (req.notes.isNotBlank()) {
              Text(
                text = "Nota: ${req.notes}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (req.resolutionNote.isNotBlank()) {
              Text(
                text = "Respuesta Bodega: ${req.resolutionNote}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
              )
            }

            if (status == InventoryRequestStatus.PENDING) {
              Button(
                onClick = { onOpenResolveDialog(req) },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(44.dp)
                  .testTag("warehouse_resolve_request_btn_${req.id}"),
                shape = RoundedCornerShape(12.dp),
              ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Revisar y despachar")
              }
            }
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WarehouseItemEditorDialog(
  initialItem: InventoryItem?,
  defaultCategory: InventoryCategory,
  savedBrands: List<String>,
  existingGroups: List<String> = emptyList(),
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onSave: (InventoryItem) -> Unit,
) {
  val context = LocalContext.current
  val isEditing = initialItem != null

  var name by remember(initialItem?.id) { mutableStateOf(initialItem?.name.orEmpty()) }
  var code by remember(initialItem?.id) { mutableStateOf(initialItem?.code.orEmpty()) }
  var quantityText by remember(initialItem?.id) {
    mutableStateOf(formatInventoryQuantity(initialItem?.quantity ?: 1.0))
  }
  var minStockText by remember(initialItem?.id) {
    mutableStateOf(
      if ((initialItem?.minStock ?: 0.0) > 0.0) formatInventoryQuantity(initialItem!!.minStock) else "0"
    )
  }
  var category by remember(initialItem?.id, defaultCategory) {
    mutableStateOf(initialItem?.resolvedCategory ?: defaultCategory)
  }
  var unit by remember(initialItem?.id) {
    mutableStateOf(initialItem?.resolvedUnit ?: InventoryUnit.UNID)
  }
  var brand by remember(initialItem?.id) {
    mutableStateOf(initialItem?.brand.orEmpty())
  }
  var area by remember(initialItem?.id) {
    mutableStateOf(initialItem?.resolvedArea ?: InventoryArea.BODEGA)
  }
  var location by remember(initialItem?.id) {
    mutableStateOf(initialItem?.location.orEmpty())
  }
  var groupName by remember(initialItem?.id) {
    mutableStateOf(initialItem?.groupName.orEmpty())
  }
  var condition by remember(initialItem?.id) {
    mutableStateOf(
      InventoryCondition.fromRaw(initialItem?.condition) ?: InventoryCondition.BUENO
    )
  }
  var controlType by remember(initialItem?.id) {
    mutableStateOf(initialItem?.resolvedControlType ?: InventoryControlType.NORMAL)
  }
  var controlReason by remember(initialItem?.id) {
    mutableStateOf(initialItem?.resolvedControlReason ?: InventoryControlReason.NONE)
  }
  var manufacturingDate by remember(initialItem?.id) {
    mutableStateOf(initialItem?.manufacturingDate.orEmpty())
  }
  var expiryDate by remember(initialItem?.id) {
    mutableStateOf(initialItem?.expiryDate.orEmpty())
  }
  var alertDaysText by remember(initialItem?.id) {
    mutableStateOf((initialItem?.expiryAlertDays ?: 30).coerceIn(1, 365).toString())
  }
  var notes by remember(initialItem?.id) { mutableStateOf(initialItem?.notes.orEmpty()) }
  var photoUrl by remember(initialItem?.id) { mutableStateOf(initialItem?.photoUrl.orEmpty()) }
  var photoError by remember { mutableStateOf<String?>(null) }
  var datePickerTarget by remember { mutableStateOf<String?>(null) } // "FAB" | "EXP"

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    val encoded = encodeWarehousePhotoToDataUri(context, uri)
    if (encoded != null) {
      photoUrl = encoded
      photoError = null
    } else {
      photoError = "No se pudo procesar la imagen seleccionada"
    }
  }

  val parsedQuantity = quantityText.replace(',', '.').toDoubleOrNull()?.coerceIn(0.0, 1_000_000.0) ?: 0.0
  val parsedMinStock = minStockText.replace(',', '.').toDoubleOrNull()?.coerceIn(0.0, 1_000_000.0) ?: 0.0
  val parsedAlertDays = alertDaysText.toIntOrNull()?.coerceIn(1, 365) ?: 30
  val supportsCondition = category != InventoryCategory.CONSUMIBLES
  val canSave = !isMutating && name.trim().isNotEmpty()

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(if (isEditing) "Editar ítem de Bodega" else "Nuevo ítem · Ingreso a Bodega") },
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
            modifier = Modifier.size(68.dp),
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
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            FilledTonalButton(
              onClick = {
                photoPickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
              },
              modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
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
          onValueChange = { if (it.length <= 80) name = it },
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
            value = code,
            onValueChange = { if (it.length <= 40) code = it },
            label = { Text("Código") },
            singleLine = true,
            modifier = Modifier
              .weight(1f)
              .testTag("inventory_code_input"),
          )
          OutlinedTextField(
            value = quantityText,
            onValueChange = { raw ->
              val sanitized = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
              if (sanitized.count { it == '.' } <= 1 && sanitized.length <= 10) quantityText = sanitized
            },
            label = { Text(if (isEditing) "Cantidad actual" else "Ingreso inicial") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier
              .weight(1f)
              .testTag("inventory_quantity_input"),
          )
        }

        OutlinedTextField(
          value = minStockText,
          onValueChange = { raw ->
            val sanitized = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
            if (sanitized.count { it == '.' } <= 1 && sanitized.length <= 10) minStockText = sanitized
          },
          label = { Text("Stock mínimo de alerta (0 = sin alerta)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("inventory_min_stock_input"),
        )

        Text(
          text = "Categoría *",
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

        // Physical condition ONLY shown for non-CONSUMIBLES categories
        if (supportsCondition) {
          Text(
            text = "Estado físico del ítem",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            InventoryCondition.entries.forEach { condOpt ->
              FilterChip(
                selected = condition == condOpt,
                onClick = { condition = condOpt },
                label = { Text(condOpt.label) },
                modifier = Modifier.testTag("inventory_editor_cond_${condOpt.rawValue.lowercase(Locale.ROOT)}"),
              )
            }
          }
        } else {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Los consumibles no usan estado físico (Nuevo/Bueno/Dañado).",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSecondaryContainer,
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
          }
        }

        Text(
          text = "Tipo de control",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          InventoryControlType.entries.forEach { ct ->
            FilterChip(
              selected = controlType == ct,
              onClick = {
                controlType = ct
                if (ct == InventoryControlType.NORMAL) controlReason = InventoryControlReason.NONE
                else if (controlReason == InventoryControlReason.NONE) controlReason = InventoryControlReason.BOTH
              },
              label = { Text(ct.label) },
              modifier = Modifier.testTag("inventory_editor_ctrl_${ct.rawValue.lowercase(Locale.ROOT)}"),
            )
          }
        }
        if (controlType == InventoryControlType.CONTROLADO) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            listOf(
              InventoryControlReason.STOCK,
              InventoryControlReason.MAINTENANCE,
              InventoryControlReason.BOTH,
            ).forEach { reason ->
              FilterChip(
                selected = controlReason == reason,
                onClick = { controlReason = reason },
                label = { Text(reason.label) },
              )
            }
          }
        }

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
              modifier = Modifier.testTag("inventory_editor_unit_${u.code.lowercase(Locale.ROOT)}"),
            )
          }
        }

        OutlinedTextField(
          value = brand,
          onValueChange = { if (it.length <= 60) brand = it },
          label = { Text("Marca (se guarda para selección rápida)") },
          placeholder = { Text("Ej. 3M, Sika, Petzl...") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("inventory_brand_input"),
        )
        if (savedBrands.isNotEmpty()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            savedBrands.forEach { b ->
              FilterChip(
                selected = brand.trim().equals(b, ignoreCase = true),
                onClick = { brand = if (brand.trim().equals(b, ignoreCase = true)) "" else b },
                label = { Text(b) },
              )
            }
          }
        }

        Text(
          text = "Área",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          InventoryArea.entries.forEach { a ->
            FilterChip(
              selected = area == a,
              onClick = { area = a },
              label = { Text(a.label) },
              modifier = Modifier.testTag("inventory_editor_area_${a.name.lowercase(Locale.ROOT)}"),
            )
          }
        }

        OutlinedTextField(
          value = location,
          onValueChange = { if (it.length <= 60) location = it },
          label = { Text("Ubicación en Bodega (opcional)") },
          placeholder = { Text("Ej. 2A, Rack B3, Pasillo C...") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("inventory_location_input"),
        )

        OutlinedTextField(
          value = groupName,
          onValueChange = { if (it.length <= 80) groupName = it },
          label = { Text("Grupo similar (opcional)") },
          placeholder = { Text("Ej. Mosquetones (agrupa variantes)") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("inventory_group_input"),
        )
        if (existingGroups.isNotEmpty()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            existingGroups.forEach { grp ->
              FilterChip(
                selected = groupName.trim().equals(grp, ignoreCase = true),
                onClick = { groupName = if (groupName.trim().equals(grp, ignoreCase = true)) "" else grp },
                label = { Text(grp) },
              )
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = manufacturingDate,
            onValueChange = { if (it.length <= 10) manufacturingDate = it },
            label = { Text("F. fábrica (opcional)") },
            placeholder = { Text("YYYY-MM-DD") },
            singleLine = true,
            trailingIcon = {
              IconButton(onClick = { datePickerTarget = "FAB" }) {
                Icon(Icons.Rounded.CalendarToday, contentDescription = "Elegir fecha fábrica", modifier = Modifier.size(16.dp))
              }
            },
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = expiryDate,
            onValueChange = { if (it.length <= 10) expiryDate = it },
            label = { Text("Vencimiento (opcional)") },
            placeholder = { Text("YYYY-MM-DD") },
            singleLine = true,
            trailingIcon = {
              IconButton(onClick = { datePickerTarget = "EXP" }) {
                Icon(Icons.Rounded.CalendarToday, contentDescription = "Elegir vencimiento", modifier = Modifier.size(16.dp))
              }
            },
            modifier = Modifier.weight(1f),
          )
        }

        if (expiryDate.isNotBlank()) {
          OutlinedTextField(
            value = alertDaysText,
            onValueChange = { raw ->
              val digits = raw.filter { it.isDigit() }
              if (digits.length <= 3) alertDaysText = digits
            },
            label = { Text("Días de aviso antes del vencimiento (default 30)") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.fillMaxWidth(),
          )
        }

        OutlinedTextField(
          value = notes,
          onValueChange = { if (it.length <= 200) notes = it },
          label = { Text("Notas u observación (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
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
              minStock = parsedMinStock,
              unit = unit.code,
              brand = brand.trim(),
              area = area.rawValue,
              location = location.trim(),
              groupName = groupName.trim(),
              condition = if (supportsCondition) condition.rawValue else "",
              controlType = controlType.rawValue,
              controlReason = if (controlType == InventoryControlType.CONTROLADO) controlReason.rawValue else "",
              manufacturingDate = manufacturingDate.trim(),
              expiryDate = expiryDate.trim(),
              expiryAlertDays = parsedAlertDays,
              photoUrl = photoUrl.trim(),
              notes = notes.trim(),
            )
          )
        },
        enabled = canSave,
        modifier = Modifier.testTag("inventory_save_item_button"),
      ) {
        Text(if (isEditing) "Guardar" else "Registrar ingreso")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )

  if (datePickerTarget != null) {
    val pickerState = rememberDatePickerState()
    DatePickerDialog(
      onDismissRequest = { datePickerTarget = null },
      confirmButton = {
        TextButton(
          onClick = {
            val millis = pickerState.selectedDateMillis
            if (millis != null) {
              val fmtIso = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
              }
              val formatted = fmtIso.format(Date(millis))
              if (datePickerTarget == "FAB") manufacturingDate = formatted
              else expiryDate = formatted
            }
            datePickerTarget = null
          },
        ) { Text("Usar fecha") }
      },
      dismissButton = {
        TextButton(onClick = { datePickerTarget = null }) { Text("Cancelar") }
      },
    ) {
      DatePicker(state = pickerState)
    }
  }
}

@Composable
internal fun WarehouseIngresoDialog(
  item: InventoryItem,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (
    addQty: Double,
    newCondition: InventoryCondition?,
    reason: InventoryIngresoReason,
    documentRef: String,
    counterparty: String,
    notes: String,
  ) -> Unit,
) {
  var qtyText by remember { mutableStateOf("1") }
  var selectedReason by remember { mutableStateOf(InventoryIngresoReason.COMPRA) }
  var documentRef by remember { mutableStateOf("") }
  var counterparty by remember { mutableStateOf("") }
  var selectedCondition by remember(item.id) {
    mutableStateOf(item.resolvedCondition ?: InventoryCondition.BUENO)
  }
  var notes by remember { mutableStateOf("") }
  val parsedQty = qtyText.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Ingreso a Bodega · ${item.name}") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Stock actual: ${formatInventoryQuantity(item.quantity)} ${item.resolvedUnit.shortLabel}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Motivo del ingreso", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          InventoryIngresoReason.entries.forEach { reason ->
            FilterChip(
              selected = selectedReason == reason,
              onClick = { selectedReason = reason },
              label = { Text(reason.label) },
              modifier = Modifier.testTag("wh_ingreso_reason_${reason.rawValue.lowercase(Locale.ROOT)}"),
            )
          }
        }
        OutlinedTextField(
          value = qtyText,
          onValueChange = { raw ->
            val clean = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
            if (clean.count { it == '.' } <= 1 && clean.length <= 10) qtyText = clean
          },
          label = { Text("Cantidad que ingresa (${item.resolvedUnit.shortLabel}) *") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("warehouse_ingreso_qty_input"),
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = documentRef,
            onValueChange = { if (it.length <= 60) documentRef = it },
            label = { Text("N° Guía / Factura") },
            placeholder = { Text("Ej. FAC-4510") },
            singleLine = true,
            modifier = Modifier
              .weight(1f)
              .testTag("warehouse_ingreso_doc_input"),
          )
          OutlinedTextField(
            value = counterparty,
            onValueChange = { if (it.length <= 80) counterparty = it },
            label = { Text("Proveedor / Origen") },
            placeholder = { Text("Ej. Sika / Parque") },
            singleLine = true,
            modifier = Modifier
              .weight(1f)
              .testTag("warehouse_ingreso_counterparty_input"),
          )
        }
        if (item.supportsCondition) {
          Text("Estado del material", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            InventoryCondition.entries.forEach { c ->
              FilterChip(
                selected = selectedCondition == c,
                onClick = { selectedCondition = c },
                label = { Text(c.label) },
              )
            }
          }
        }
        OutlinedTextField(
          value = notes,
          onValueChange = { if (it.length <= 200) notes = it },
          label = { Text("Nota / referencia (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(
            parsedQty,
            if (item.supportsCondition) selectedCondition else null,
            selectedReason,
            documentRef.trim(),
            counterparty.trim(),
            notes.trim(),
          )
        },
        enabled = !isMutating && parsedQty > 0.0,
        modifier = Modifier.testTag("warehouse_ingreso_confirm_btn"),
      ) { Text("Confirmar ingreso") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@Composable
internal fun WarehouseEgresoDialog(
  item: InventoryItem,
  activeProjects: List<Project>,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (
    project: Project?,
    destinationType: InventoryDestinationType,
    detail: String,
    qty: Double,
    reason: InventoryEgresoReason,
    documentRef: String,
    counterparty: String,
    notes: String,
  ) -> Unit,
) {
  var selectedReason by remember {
    mutableStateOf(
      if (activeProjects.isNotEmpty()) InventoryEgresoReason.DESPACHO_PROYECTO else InventoryEgresoReason.VENTA
    )
  }
  var destType by remember {
    mutableStateOf(
      if (activeProjects.isNotEmpty()) InventoryDestinationType.PROYECTO else InventoryDestinationType.OTRO
    )
  }
  var selectedProjectId by remember { mutableStateOf(activeProjects.firstOrNull()?.id.orEmpty()) }
  var detail by remember { mutableStateOf("") }
  var documentRef by remember { mutableStateOf("") }
  var counterparty by remember { mutableStateOf("") }
  var qtyText by remember { mutableStateOf("1") }
  var notes by remember { mutableStateOf("") }
  val parsedQty = qtyText.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
  val chosenProject = activeProjects.firstOrNull { it.id == selectedProjectId }
  val valid = !isMutating &&
    parsedQty > 0.0 &&
    parsedQty <= item.quantity + 1e-6 &&
    (destType == InventoryDestinationType.OTRO || chosenProject != null)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Egreso de Bodega · ${item.name}") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Disponible en Bodega: ${formatInventoryQuantity(item.quantity)} ${item.resolvedUnit.shortLabel}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("Motivo del egreso", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          InventoryEgresoReason.entries.forEach { reason ->
            FilterChip(
              selected = selectedReason == reason,
              onClick = {
                selectedReason = reason
                destType = if (reason.defaultDestination == InventoryDestinationType.PROYECTO && activeProjects.isNotEmpty()) {
                  InventoryDestinationType.PROYECTO
                } else {
                  InventoryDestinationType.OTRO
                }
              },
              label = { Text(reason.label) },
              modifier = Modifier.testTag("wh_egreso_reason_${reason.rawValue.lowercase(Locale.ROOT)}"),
            )
          }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = destType == InventoryDestinationType.PROYECTO,
            onClick = { destType = InventoryDestinationType.PROYECTO },
            label = { Text("A Proyecto") },
            enabled = activeProjects.isNotEmpty(),
          )
          FilterChip(
            selected = destType == InventoryDestinationType.OTRO,
            onClick = { destType = InventoryDestinationType.OTRO },
            label = { Text("Otro destino") },
          )
        }
        if (destType == InventoryDestinationType.PROYECTO) {
          Text("Proyecto destino *", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            activeProjects.forEach { proj ->
              val label = if (proj.code.isNotBlank()) "${proj.code} · ${proj.name}" else proj.name
              FilterChip(
                selected = selectedProjectId == proj.id,
                onClick = { selectedProjectId = proj.id },
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        } else {
          OutlinedTextField(
            value = detail,
            onValueChange = { if (it.length <= 120) detail = it },
            label = { Text("Detalle destino *") },
            placeholder = { Text("Ej. Venta cliente / Taller externo") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
        OutlinedTextField(
          value = qtyText,
          onValueChange = { raw ->
            val clean = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
            if (clean.count { it == '.' } <= 1 && clean.length <= 10) qtyText = clean
          },
          label = { Text("Cantidad a egresar (${item.resolvedUnit.shortLabel}) *") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("warehouse_egreso_qty_input"),
        )
        if (parsedQty > item.quantity + 1e-6) {
          Text(
            text = "Supera el stock disponible en Bodega.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
          )
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = documentRef,
            onValueChange = { if (it.length <= 60) documentRef = it },
            label = { Text("N° Guía / Doc") },
            placeholder = { Text("Ej. GD-208") },
            singleLine = true,
            modifier = Modifier
              .weight(1f)
              .testTag("warehouse_egreso_doc_input"),
          )
          OutlinedTextField(
            value = counterparty,
            onValueChange = { if (it.length <= 80) counterparty = it },
            label = { Text("Cliente / Responsable") },
            placeholder = { Text("Opcional") },
            singleLine = true,
            modifier = Modifier
              .weight(1f)
              .testTag("warehouse_egreso_counterparty_input"),
          )
        }
        OutlinedTextField(
          value = notes,
          onValueChange = { if (it.length <= 200) notes = it },
          label = { Text("Observación (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(
            chosenProject,
            destType,
            detail.trim(),
            parsedQty,
            selectedReason,
            documentRef.trim(),
            counterparty.trim(),
            notes.trim(),
          )
        },
        enabled = valid,
        modifier = Modifier.testTag("warehouse_egreso_confirm_btn"),
      ) { Text("Registrar egreso") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@Composable
internal fun WarehouseDevolucionDialog(
  initialItem: InventoryItem?,
  catalogItems: List<InventoryItem>,
  projectInventoryItems: List<ProjectInventoryItem>,
  activeProjects: List<Project>,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onConfirm: (
    item: InventoryItem?,
    project: Project?,
    projectInvItem: ProjectInventoryItem?,
    qty: Double,
    returnToTarget: String,
    newCondition: InventoryCondition?,
    notes: String,
  ) -> Unit,
) {
  var chosenItemId by remember(initialItem?.id) {
    mutableStateOf(initialItem?.id ?: catalogItems.firstOrNull()?.id.orEmpty())
  }
  val selectedItem = remember(chosenItemId, catalogItems, initialItem) {
    catalogItems.firstOrNull { it.id == chosenItemId } ?: initialItem
  }
  var returnToTarget by remember { mutableStateOf("BODEGA") } // "BODEGA" | "PROYECTO"
  val matchingProjectInvs = remember(chosenItemId, projectInventoryItems) {
    projectInventoryItems.filter { it.inventoryItemId == chosenItemId }
  }
  var selectedProjectId by remember(chosenItemId, matchingProjectInvs, activeProjects) {
    mutableStateOf(
      matchingProjectInvs.firstOrNull()?.projectId ?: activeProjects.firstOrNull()?.id.orEmpty()
    )
  }
  val chosenProject = activeProjects.firstOrNull { it.id == selectedProjectId }
  val chosenProjInv = matchingProjectInvs.firstOrNull { it.projectId == selectedProjectId }

  val supportsCondition = (selectedItem?.resolvedCategory ?: InventoryCategory.OTRO_TEMP_SAFE) != InventoryCategory.CONSUMIBLES
  var selectedCondition by remember(chosenItemId) {
    mutableStateOf(
      chosenProjInv?.resolvedCondition
        ?: selectedItem?.resolvedCondition
        ?: InventoryCondition.BUENO
    )
  }
  var qtyText by remember { mutableStateOf("1") }
  var notes by remember { mutableStateOf("") }
  val parsedQty = qtyText.replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
  val valid = !isMutating &&
    selectedItem != null &&
    parsedQty > 0.0 &&
    (returnToTarget == "BODEGA" || chosenProject != null)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Registrar devolución") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (initialItem == null && catalogItems.isNotEmpty()) {
          Text("Artículo", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            catalogItems.forEach { catItem ->
              FilterChip(
                selected = chosenItemId == catItem.id,
                onClick = { chosenItemId = catItem.id },
                label = { Text(catItem.name, maxLines = 1) },
              )
            }
          }
        } else if (selectedItem != null) {
          Text(
            text = "${selectedItem.name} (${selectedItem.resolvedCategory.label})",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
        }

        Text("Destino de la devolución *", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = returnToTarget == "BODEGA",
            onClick = { returnToTarget = "BODEGA" },
            label = { Text("Vuelve a Bodega") },
            modifier = Modifier.testTag("devolucion_target_bodega"),
          )
          FilterChip(
            selected = returnToTarget == "PROYECTO",
            onClick = { returnToTarget = "PROYECTO" },
            label = { Text("Queda en Proyecto") },
            enabled = activeProjects.isNotEmpty(),
            modifier = Modifier.testTag("devolucion_target_proyecto"),
          )
        }

        if (activeProjects.isNotEmpty()) {
          Text(
            text = if (returnToTarget == "BODEGA") "Proyecto origen (opcional)" else "Proyecto donde queda *",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            activeProjects.forEach { proj ->
              val invInProj = matchingProjectInvs.firstOrNull { it.projectId == proj.id }
              val suffix = if (invInProj != null) " (en proy: ${formatInventoryQuantity(invInProj.quantity)})" else ""
              val label = (if (proj.code.isNotBlank()) "${proj.code} · ${proj.name}" else proj.name) + suffix
              FilterChip(
                selected = selectedProjectId == proj.id,
                onClick = { selectedProjectId = proj.id },
                label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        }

        OutlinedTextField(
          value = qtyText,
          onValueChange = { raw ->
            val clean = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
            if (clean.count { it == '.' } <= 1 && clean.length <= 10) qtyText = clean
          },
          label = { Text("Cantidad devuelta *") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("warehouse_devolucion_qty_input"),
        )

        if (selectedItem?.supportsCondition == true) {
          Text("Nuevo estado físico al devolver", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold))
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            InventoryCondition.entries.forEach { condOpt ->
              FilterChip(
                selected = selectedCondition == condOpt,
                onClick = { selectedCondition = condOpt },
                label = { Text(condOpt.label) },
              )
            }
          }
        }

        OutlinedTextField(
          value = notes,
          onValueChange = { if (it.length <= 200) notes = it },
          label = { Text("Observación de devolución (opcional)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirm(
            selectedItem,
            chosenProject,
            chosenProjInv,
            parsedQty,
            returnToTarget,
            if (selectedItem?.supportsCondition == true) selectedCondition else null,
            notes.trim(),
          )
        },
        enabled = valid,
        modifier = Modifier.testTag("warehouse_devolucion_confirm_btn"),
      ) { Text("Confirmar devolución") }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}

@Composable
internal fun WarehouseResolveRequestDialog(
  request: InventoryRequest,
  catalogById: Map<String, InventoryItem>,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onApproveDispatch: (approvedQtyByLineId: Map<String, Double>, resolutionNote: String) -> Unit,
  onReject: (resolutionNote: String) -> Unit,
) {
  val qtyTextByLineId = remember(request.id) {
    mutableStateMapOf<String, String>().apply {
      request.lines.forEach { line ->
        val catStock = if (!line.isNewItemRequest) catalogById[line.inventoryItemId]?.quantity else null
        val suggested = if (catStock != null) minOf(line.requestedQty, catStock) else line.requestedQty
        put(line.id, formatInventoryQuantity(suggested))
      }
    }
  }
  var resolutionNote by remember(request.id) { mutableStateOf("") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Revisar pedido · ${request.projectName}") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Solicitante: ${request.requesterName.ifBlank { request.requesterEmail }}" +
            (if (request.turbineNumber.isNotBlank()) " · WTG ${request.turbineNumber}" else ""),
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        request.lines.forEach { line ->
          val catItem = if (!line.isNewItemRequest) catalogById[line.inventoryItemId] else null
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            shape = RoundedCornerShape(12.dp),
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
                Text(
                  text = line.name,
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  modifier = Modifier.weight(1f),
                )
                if (line.isNewItemRequest) {
                  Surface(color = Color(0xFFEDE9FE), shape = RoundedCornerShape(6.dp)) {
                    Text(
                      text = "Ítem nuevo",
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                      color = Color(0xFF5B21B6),
                      modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                  }
                }
              }
              Text(
                text = "Solicitado: ${formatInventoryQuantity(line.requestedQty)} ${line.resolvedUnit.shortLabel}" +
                  if (catItem != null) " · Stock Bodega: ${formatInventoryQuantity(catItem.quantity)}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              OutlinedTextField(
                value = qtyTextByLineId[line.id].orEmpty(),
                onValueChange = { raw ->
                  val clean = raw.replace(',', '.').filter { it.isDigit() || it == '.' }
                  if (clean.count { it == '.' } <= 1 && clean.length <= 10) {
                    qtyTextByLineId[line.id] = clean
                  }
                },
                label = { Text("Cantidad a despachar (${line.resolvedUnit.shortLabel})") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth(),
              )
            }
          }
        }
        OutlinedTextField(
          value = resolutionNote,
          onValueChange = { if (it.length <= 280) resolutionNote = it },
          label = { Text("Nota de despacho o rechazo") },
          singleLine = false,
          maxLines = 3,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val parsedMap = request.lines.associate { line ->
            val q = qtyTextByLineId[line.id].orEmpty().replace(',', '.').toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
            line.id to q
          }
          onApproveDispatch(parsedMap, resolutionNote.trim())
        },
        enabled = !isMutating,
        modifier = Modifier.testTag("warehouse_dispatch_confirm_btn"),
      ) { Text("Aprobar y despachar") }
    },
    dismissButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        TextButton(
          onClick = { onReject(resolutionNote.trim()) },
          enabled = !isMutating,
          colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
        ) { Text("Rechazar") }
        TextButton(onClick = onDismiss) { Text("Cerrar") }
      }
    },
  )
}

private val InventoryCategory.Companion.OTRO_TEMP_SAFE: InventoryCategory
  get() = InventoryCategory.REPUESTO_OTRO

internal fun encodeWarehousePhotoToDataUri(context: Context, uri: Uri): String? = runCatching {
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
