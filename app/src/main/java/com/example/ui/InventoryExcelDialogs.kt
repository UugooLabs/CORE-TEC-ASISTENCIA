package com.example.ui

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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.InventoryBackupRecord
import com.example.model.InventoryExcelImportReport
import com.example.model.InventoryExcelParseResult
import com.example.model.InventoryItem
import com.example.model.InventoryItemGroup
import com.example.model.InventoryRequestLine
import com.example.model.evaluateInventoryItemAlerts
import com.example.model.formatInventoryQuantity
import com.example.ui.theme.MonoMetricStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun WarehouseGroupedCard(
  group: InventoryItemGroup,
  expanded: Boolean,
  isDark: Boolean,
  onToggleExpand: () -> Unit,
  onIngreso: (InventoryItem) -> Unit,
  onEgreso: (InventoryItem) -> Unit,
  onDevolucion: (InventoryItem) -> Unit,
  onEdit: (InventoryItem) -> Unit,
  onDelete: (InventoryItem) -> Unit,
  modifier: Modifier = Modifier,
) {
  val leadCat = group.items.first().resolvedCategory
  val style = styleForInventoryCategory(leadCat)
  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("warehouse_group_card_${group.key}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      width = if (group.hasCriticalAlert) 1.5.dp else 1.2.dp,
      color = when {
        group.hasCriticalAlert -> MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
        group.hasAnyAlert -> Color(0xFFD97706).copy(alpha = 0.65f)
        else -> style.accentColor.copy(alpha = 0.45f)
      },
    ),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable(onClick = onToggleExpand),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          color = if (isDark) style.containerDark else style.containerLight,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.size(44.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.FolderCopy,
              contentDescription = group.title,
              tint = if (isDark) Color.White else style.accentColor,
              modifier = Modifier.size(22.dp),
            )
          }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Text(
              text = group.title,
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            Surface(
              color = style.accentColor.copy(alpha = 0.14f),
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = "${group.items.size} disp.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                color = if (isDark) style.containerLight else style.accentColor,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
          }
          val subtitleParts = buildList {
            if (group.distinctBrands.isNotEmpty()) {
              add("Marcas: ${group.distinctBrands.take(3).joinToString(", ")}${if (group.distinctBrands.size > 3) " +${group.distinctBrands.size - 3}" else ""}")
            }
            if (group.distinctLocations.isNotEmpty()) {
              add("Ubic: ${group.distinctLocations.take(3).joinToString(", ")}")
            }
          }
          if (subtitleParts.isNotEmpty()) {
            Text(
              text = subtitleParts.joinToString(" · "),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(999.dp),
          ) {
            Text(
              text = group.unitSummary,
              style = MonoMetricStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
          Icon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (expanded) "Contraer grupo" else "Desplegar grupo",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }

      if (expanded) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        group.items.chunked(2).forEach { rowItems ->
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
                onIngreso = { onIngreso(item) },
                onEgreso = { onEgreso(item) },
                onDevolucion = { onDevolucion(item) },
                onEdit = { onEdit(item) },
                onDelete = { onDelete(item) },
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

@Composable
internal fun ProjectWarehouseGroupedCard(
  group: InventoryItemGroup,
  expanded: Boolean,
  isDark: Boolean,
  canRequestViaCart: Boolean,
  cartLines: List<InventoryRequestLine>,
  onToggleExpand: () -> Unit,
  onAddToCart: (InventoryItem) -> Unit,
  onUpdateCartQty: (lineId: String, nextQty: Double) -> Unit,
  modifier: Modifier = Modifier,
) {
  val leadCat = group.items.first().resolvedCategory
  val style = styleForInventoryCategory(leadCat)
  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("readonly_group_card_${group.key}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.2.dp, style.accentColor.copy(alpha = 0.45f)),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable(onClick = onToggleExpand),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          color = if (isDark) style.containerDark else style.containerLight,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.size(42.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.FolderCopy,
              contentDescription = group.title,
              tint = if (isDark) Color.White else style.accentColor,
              modifier = Modifier.size(20.dp),
            )
          }
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = group.title,
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
            Surface(color = style.accentColor.copy(alpha = 0.14f), shape = RoundedCornerShape(999.dp)) {
              Text(
                text = "${group.items.size} disp.",
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                color = if (isDark) style.containerLight else style.accentColor,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
          }
          if (group.distinctBrands.isNotEmpty() || group.distinctLocations.isNotEmpty()) {
            Text(
              text = buildList {
                if (group.distinctBrands.isNotEmpty()) add("Marcas: ${group.distinctBrands.take(3).joinToString(", ")}")
                if (group.distinctLocations.isNotEmpty()) add("Ubic: ${group.distinctLocations.take(2).joinToString(", ")}")
              }.joinToString(" · "),
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
          Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(999.dp)) {
            Text(
              text = group.unitSummary,
              style = MonoMetricStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
          Icon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (expanded) "Contraer grupo" else "Desplegar grupo",
          )
        }
      }

      if (expanded) {
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        group.items.chunked(2).forEach { row ->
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
}

@Composable
internal fun WarehouseExcelPreviewDialog(
  parseResult: InventoryExcelParseResult,
  currentWarehouseCount: Int,
  isMutating: Boolean,
  onConfirmImport: (replaceExisting: Boolean) -> Unit,
  onDismiss: () -> Unit,
) {
  var replaceExisting by remember { mutableStateOf(false) }
  val errorCount = remember(parseResult) { parseResult.issues.count { it.severity == "ERROR" } }
  val warnCount = remember(parseResult) { parseResult.issues.count { it.severity == "WARN" } }

  AlertDialog(
    onDismissRequest = { if (!isMutating) onDismiss() },
    title = { Text("Vista previa de carga Excel") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          color = Color(0xFFDCFCE7),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Icon(Icons.Rounded.Backup, contentDescription = null, tint = Color(0xFF166534), modifier = Modifier.size(20.dp))
            Text(
              text = "Antes de aplicar los cambios se guardará un Backup automático ($currentWarehouseCount ítems actuales) para poder deshacer en cualquier momento.",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = Color(0xFF166534),
            )
          }
        }

        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
              text = "Archivo: ${parseResult.fileName}",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Text(
              text = "Hoja detectada: \"${parseResult.sheetName}\" (encabezados en fila ${parseResult.headerRowNumber})",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "${parseResult.parsedRows.size} ítems válidos · ${parseResult.uniqueBrands.size} marcas · $warnCount advertencias · $errorCount errores",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }

        Text("Columnas detectadas (${parseResult.mappedColumns.size})", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          parseResult.mappedColumns.keys.forEach { label ->
            Surface(color = MaterialTheme.colorScheme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
              Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
        }

        Text("Modo de importación", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          FilterChip(
            selected = !replaceExisting,
            onClick = { replaceExisting = false },
            label = { Text("Agregar al stock") },
            modifier = Modifier.testTag("excel_mode_append_chip"),
          )
          FilterChip(
            selected = replaceExisting,
            onClick = { replaceExisting = true },
            label = { Text("Reemplazar todo") },
            modifier = Modifier.testTag("excel_mode_replace_chip"),
          )
        }
        if (replaceExisting) {
          Text(
            text = "Se eliminarán los $currentWarehouseCount ítems actuales antes de cargar los del Excel (restaurables desde el Backup).",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
          )
        }

        Text("Primeros ítems detectados (sin foto hasta actualizar):", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
        parseResult.parsedRows.take(5).forEach { row ->
          val item = row.item
          Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(8.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(
                  text = item.name,
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
                Text(
                  text = "${formatInventoryQuantity(item.quantity)} ${item.resolvedUnit.shortLabel}",
                  style = MonoMetricStyle.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              Text(
                text = listOfNotNull(
                  item.resolvedCategory.shortLabel,
                  item.location.takeIf { it.isNotBlank() }?.let { "Ubic. $it" },
                  item.brand.takeIf { it.isNotBlank() },
                  item.code.takeIf { it.isNotBlank() }?.let { "S/N $it" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirmImport(replaceExisting) },
        enabled = !isMutating && parseResult.parsedRows.isNotEmpty(),
        modifier = Modifier.testTag("confirm_excel_import_btn"),
      ) {
        Text(if (isMutating) "Cargando..." else "Confirmar carga (${parseResult.parsedRows.size})")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !isMutating) { Text("Cancelar") }
    },
  )
}

@Composable
internal fun WarehouseExcelImportReportDialog(
  report: InventoryExcelImportReport,
  isMutating: Boolean,
  onRestoreBackup: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val hasFatal = report.fatalError != null
  val hasFailures = hasFatal || report.failedRows.isNotEmpty()
  var confirmUndo by remember { mutableStateOf(false) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Informe de carga Excel") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          color = when {
            hasFatal -> MaterialTheme.colorScheme.errorContainer
            hasFailures || report.warnings.isNotEmpty() -> Color(0xFFFEF3C7)
            else -> Color(0xFFDCFCE7)
          },
          shape = RoundedCornerShape(14.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = when {
                hasFatal -> Icons.Rounded.ErrorOutline
                hasFailures || report.warnings.isNotEmpty() -> Icons.Rounded.WarningAmber
                else -> Icons.Rounded.CheckCircle
              },
              contentDescription = null,
              tint = when {
                hasFatal -> MaterialTheme.colorScheme.onErrorContainer
                hasFailures || report.warnings.isNotEmpty() -> Color(0xFF92400E)
                else -> Color(0xFF166534)
              },
            )
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
              Text(
                text = when {
                  hasFatal -> "Error al cargar inventario"
                  report.failedRows.isNotEmpty() -> "Carga completada con ${report.failedRows.size} error(es)"
                  else -> "Inventario cargado con éxito"
                },
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              )
              Text(
                text = report.sourceFileName,
                style = MaterialTheme.typography.labelSmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          }
        }

        if (report.fatalError != null) {
          Text(
            text = report.fatalError,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        } else {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text("Resumen de operación", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
              Text("• Ítems cargados correctamente: ${report.importedCount} de ${report.totalDetectedRows}", style = MaterialTheme.typography.bodySmall)
              Text("• Movimientos de Ingreso inicial: ${report.movementsCreated}", style = MaterialTheme.typography.bodySmall)
              Text("• Marcas registradas: ${report.brandsRegistered}", style = MaterialTheme.typography.bodySmall)
              if (report.replacedPreviousCount > 0) {
                Text("• Ítems previos reemplazados: ${report.replacedPreviousCount}", style = MaterialTheme.typography.bodySmall)
              }
              Text("• Errores en filas: ${report.failedRows.size} · Advertencias: ${report.warnings.size}", style = MaterialTheme.typography.bodySmall)
            }
          }
        }

        if (report.failedRows.isNotEmpty()) {
          Text("Filas con error (${report.failedRows.size}):", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = MaterialTheme.colorScheme.error)
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 160.dp)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            report.failedRows.forEach { issue ->
              Text(
                text = "Fila ${issue.rowNumber} · ${issue.itemName}: ${issue.message}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
              )
            }
          }
        }

        if (report.warnings.isNotEmpty()) {
          Text("Observaciones (${report.warnings.size}):", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold))
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .heightIn(max = 150.dp)
              .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            report.warnings.take(40).forEach { warn ->
              Text(
                text = "Fila ${warn.rowNumber} · ${warn.itemName}: ${warn.message}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        if (report.backupId.isNotBlank() && report.fatalError == null) {
          OutlinedButton(
            onClick = { confirmUndo = true },
            enabled = !isMutating,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
              .fillMaxWidth()
              .testTag("excel_report_undo_backup_btn"),
            shape = RoundedCornerShape(12.dp),
          ) {
            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Deshacer carga y restaurar Backup")
          }
        }
      }
    },
    confirmButton = {
      Button(onClick = onDismiss, modifier = Modifier.testTag("excel_report_close_btn")) {
        Text("Aceptar")
      }
    },
  )

  if (confirmUndo && report.backupId.isNotBlank()) {
    AlertDialog(
      onDismissRequest = { confirmUndo = false },
      title = { Text("¿Deshacer carga de Excel?") },
      text = { Text("El inventario de Bodega volverá exactamente al estado guardado antes de subir \"${report.sourceFileName}\".") },
      confirmButton = {
        Button(
          onClick = {
            confirmUndo = false
            onRestoreBackup(report.backupId)
          },
          enabled = !isMutating,
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_restore_backup_from_report_btn"),
        ) { Text("Sí, restaurar Backup") }
      },
      dismissButton = {
        TextButton(onClick = { confirmUndo = false }) { Text("Cancelar") }
      },
    )
  }
}

@Composable
internal fun WarehouseBackupsDialog(
  backups: List<InventoryBackupRecord>,
  isMutating: Boolean,
  onRestoreBackup: (InventoryBackupRecord) -> Unit,
  onDismiss: () -> Unit,
) {
  var pendingRestore by remember { mutableStateOf<InventoryBackupRecord?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Backups antes de cargas Excel") },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 380.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (backups.isEmpty()) {
          Text(
            text = "Todavía no hay respaldos registrados. Cada vez que cargues un Excel se guardará aquí un punto de restauración automático.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          backups.forEach { backup ->
            val dateText = remember(backup.createdAtMillis) {
              if (backup.createdAtMillis > 0L) {
                SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(backup.createdAtMillis))
              } else "Reciente"
            }
            Card(
              modifier = Modifier.fillMaxWidth(),
              shape = RoundedCornerShape(14.dp),
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
              Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                  Text(
                    text = backup.sourceFileName,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                  )
                  if (backup.restoredAtMillis > 0L) {
                    Surface(color = Color(0xFFDCFCE7), shape = RoundedCornerShape(6.dp)) {
                      Text(
                        text = "Restaurado",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp, fontWeight = FontWeight.Bold),
                        color = Color(0xFF166534),
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                      )
                    }
                  }
                }
                Text(
                  text = "${backup.itemCount} ítems · ${backup.brandCount} marcas · $dateText",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = "Por: ${backup.createdByName.ifBlank { backup.createdByEmail }}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                  onClick = { pendingRestore = backup },
                  enabled = !isMutating,
                  modifier = Modifier
                    .fillMaxWidth()
                    .testTag("restore_backup_btn_${backup.id}"),
                  shape = RoundedCornerShape(10.dp),
                ) {
                  Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Restaurar este estado")
                }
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

  pendingRestore?.let { target ->
    AlertDialog(
      onDismissRequest = { pendingRestore = null },
      title = { Text("Confirmar restauración") },
      text = { Text("¿Volver el inventario completo al estado previo a \"${target.sourceFileName}\" (${target.itemCount} ítems)?") },
      confirmButton = {
        Button(
          onClick = {
            pendingRestore = null
            onRestoreBackup(target)
          },
          enabled = !isMutating,
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_restore_backup_dialog_btn"),
        ) { Text("Restaurar") }
      },
      dismissButton = {
        TextButton(onClick = { pendingRestore = null }) { Text("Cancelar") }
      },
    )
  }
}

@Composable
internal fun WarehouseGroupAssignDialog(
  items: List<InventoryItem>,
  existingGroups: List<String>,
  isMutating: Boolean,
  onSaveGroup: (itemIds: List<String>, groupName: String) -> Unit,
  onDismiss: () -> Unit,
) {
  var groupName by remember { mutableStateOf("") }
  var filterQuery by remember { mutableStateOf("") }
  val selectedIds = remember { mutableStateListOf<String>() }

  val filteredItems = remember(items, filterQuery) {
    val q = filterQuery.trim().lowercase(Locale.ROOT)
    if (q.isBlank()) items
    else items.filter {
      it.name.lowercase(Locale.ROOT).contains(q) ||
        it.brand.lowercase(Locale.ROOT).contains(q) ||
        it.code.lowercase(Locale.ROOT).contains(q) ||
        it.groupName.lowercase(Locale.ROOT).contains(q)
    }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Agrupar ítems similares") },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Text(
          text = "Agrupa variantes de un mismo producto aunque tengan distinta marca o código (ej. Mosquetones) para verlas en un solo bloque desplegable.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = groupName,
          onValueChange = { if (it.length <= 80) groupName = it },
          label = { Text("Nombre del grupo (ej. Mosquetones)") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("group_name_input"),
        )
        if (existingGroups.isNotEmpty()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            existingGroups.forEach { g ->
              FilterChip(
                selected = groupName.trim().equals(g, ignoreCase = true),
                onClick = { groupName = g },
                label = { Text(g) },
              )
            }
          }
        }
        OutlinedTextField(
          value = filterQuery,
          onValueChange = { if (it.length <= 50) filterQuery = it },
          placeholder = { Text("Filtrar ítems para seleccionar…") },
          leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 240.dp)
            .verticalScroll(rememberScrollState()),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          filteredItems.take(80).forEach { item ->
            val checked = item.id in selectedIds
            Surface(
              color = if (checked) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f) else MaterialTheme.colorScheme.surface,
              shape = RoundedCornerShape(10.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier
                .fillMaxWidth()
                .clickable {
                  if (checked) selectedIds.remove(item.id)
                  else selectedIds.add(item.id)
                },
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Checkbox(
                  checked = checked,
                  onCheckedChange = { now ->
                    if (now) {
                      if (item.id !in selectedIds) selectedIds.add(item.id)
                    } else {
                      selectedIds.remove(item.id)
                    }
                  },
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = item.name,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = listOfNotNull(
                      item.brand.takeIf { it.isNotBlank() },
                      item.code.takeIf { it.isNotBlank() }?.let { "S/N $it" },
                      item.groupName.takeIf { it.isNotBlank() }?.let { "Grupo: $it" },
                    ).joinToString(" · ").ifBlank { item.resolvedCategory.shortLabel },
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
    },
    confirmButton = {
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (selectedIds.isNotEmpty() && groupName.isBlank()) {
          OutlinedButton(
            onClick = { onSaveGroup(selectedIds.toList(), "") },
            enabled = !isMutating,
          ) { Text("Desagrupar (${selectedIds.size})") }
        }
        Button(
          onClick = { onSaveGroup(selectedIds.toList(), groupName.trim()) },
          enabled = !isMutating && selectedIds.isNotEmpty() && groupName.trim().isNotEmpty(),
          modifier = Modifier.testTag("confirm_assign_group_btn"),
        ) { Text("Agrupar (${selectedIds.size})") }
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}
