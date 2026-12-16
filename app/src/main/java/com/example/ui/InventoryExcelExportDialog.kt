package com.example.ui

import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.ListAlt
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Workspaces
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.export.InventoryExcelExporter
import com.example.model.ConsumableList
import com.example.model.InventoryExcelExportOptions
import com.example.model.InventoryItem
import com.example.model.InventoryMovement
import com.example.model.Project
import com.example.model.ProjectInventoryItem
import java.io.File

@Composable
fun InventoryExcelExportDialog(
  initialProjectId: String = "",
  projects: List<Project>,
  inventoryItems: List<InventoryItem>,
  inventoryMovements: List<InventoryMovement>,
  projectInventoryItems: List<ProjectInventoryItem>,
  consumableLists: List<ConsumableList>,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val activeProjects = remember(projects) { projects.filter { !it.deleted } }

  var options by remember(initialProjectId) {
    mutableStateOf(
      InventoryExcelExportOptions(
        selectedProjectId = initialProjectId.takeIf { id -> activeProjects.any { it.id == id } }.orEmpty(),
      )
    )
  }
  var generatedFile by remember { mutableStateOf<File?>(null) }

  val saveExcelLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument(InventoryExcelExporter.XLSX_MIME_TYPE),
  ) { destUri ->
    val srcFile = generatedFile ?: return@rememberLauncherForActivityResult
    if (destUri != null) {
      runCatching {
        context.contentResolver.openOutputStream(destUri)?.use { out ->
          srcFile.inputStream().use { input -> input.copyTo(out) }
        } ?: error("No se pudo abrir la ubicación elegida")
      }.onSuccess {
        Toast.makeText(context, "Excel guardado correctamente", Toast.LENGTH_SHORT).show()
      }.onFailure { err ->
        Toast.makeText(context, err.localizedMessage ?: "No se pudo guardar el Excel", Toast.LENGTH_SHORT).show()
      }
    }
  }

  val scopedMovementsCount = remember(inventoryMovements, options.selectedProjectId, options.movementsLast30DaysOnly) {
    val cutoff = System.currentTimeMillis() - 30L * 86_400_000L
    inventoryMovements.count { m ->
      val pOk = options.selectedProjectId.isBlank() || m.projectId == options.selectedProjectId
      val t = m.createdAtMillis.takeIf { it > 0L } ?: m.createdAt?.toDate()?.time ?: 0L
      val rOk = !options.movementsLast30DaysOnly || t <= 0L || t >= cutoff
      pOk && rOk
    }
  }
  val scopedProjectInvCount = remember(projectInventoryItems, options.selectedProjectId) {
    projectInventoryItems.count { options.selectedProjectId.isBlank() || it.projectId == options.selectedProjectId }
  }
  val scopedConsumableCount = remember(consumableLists, options.selectedProjectId) {
    consumableLists.count { !it.deleted && (options.selectedProjectId.isBlank() || it.projectId == options.selectedProjectId) }
  }
  val stockItemsCount = remember(inventoryItems, options.includeZeroStockItems) {
    inventoryItems.count { options.includeZeroStockItems || it.quantity > 0.0 }
  }

  val readyFile = generatedFile
  if (readyFile != null) {
    val sheetsCount = listOf(
      options.includeSummary,
      options.includeWarehouseStock,
      options.includeMovements,
      options.includeProjectInventory,
      options.includeConsumables,
    ).count { it }

    AlertDialog(
      onDismissRequest = onDismiss,
      icon = {
        Icon(
          Icons.Rounded.CheckCircle,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(32.dp),
        )
      },
      title = { Text("Excel generado") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "${readyFile.name} listo con $sheetsCount hoja${if (sheetsCount == 1) "" else "s"} seleccionadas.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          Button(
            onClick = {
              runCatching {
                val uri = FileProvider.getUriForFile(
                  context,
                  "${context.packageName}.fileprovider",
                  readyFile,
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                  type = InventoryExcelExporter.XLSX_MIME_TYPE
                  putExtra(Intent.EXTRA_STREAM, uri)
                  putExtra(Intent.EXTRA_SUBJECT, readyFile.name)
                  addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                context.startActivity(Intent.createChooser(shareIntent, "Compartir / Abrir Excel"))
              }.onFailure {
                Toast.makeText(context, "No se pudo compartir el archivo", Toast.LENGTH_SHORT).show()
              }
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("inventory_excel_share_button"),
          ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Compartir / Abrir en Excel")
          }
          OutlinedButton(
            onClick = { saveExcelLauncher.launch(readyFile.name) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("inventory_excel_save_button"),
          ) {
            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Guardar en dispositivo")
          }
        }
      },
      dismissButton = {
        TextButton(onClick = { generatedFile = null }) {
          Text("Cambiar datos")
        }
      },
      confirmButton = {
        TextButton(onClick = onDismiss) {
          Text("Cerrar")
        }
      },
    )
    return
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Exportar a Excel", style = MaterialTheme.typography.titleLarge)
        Text(
          text = "Marca o desmarca las hojas que deseas incluir",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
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
        if (activeProjects.isNotEmpty()) {
          Text(
            text = "Alcance por proyecto",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
          )
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            FilterChip(
              selected = options.selectedProjectId.isBlank(),
              onClick = { options = options.copy(selectedProjectId = "") },
              label = { Text("Todos") },
              modifier = Modifier.testTag("excel_scope_all"),
            )
            activeProjects.forEach { proj ->
              FilterChip(
                selected = options.selectedProjectId == proj.id,
                onClick = { options = options.copy(selectedProjectId = proj.id) },
                label = { Text(proj.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("excel_scope_${proj.id}"),
              )
            }
          }
          HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
        }

        ExportChecklistRow(
          checked = options.includeSummary,
          onToggle = { options = options.copy(includeSummary = it) },
          icon = Icons.Rounded.Assessment,
          title = "Resumen Ejecutivo",
          subtitle = "KPIs generales, alertas y totales por origen",
          testTag = "excel_chk_summary",
        )

        ExportChecklistRow(
          checked = options.includeWarehouseStock,
          onToggle = { options = options.copy(includeWarehouseStock = it) },
          icon = Icons.Rounded.Inventory2,
          title = "Stock Bodega Central ($stockItemsCount)",
          subtitle = "Catálogo, mínimos, ubicaciones y vencimientos",
          testTag = "excel_chk_warehouse",
        )
        AnimatedVisibility(visible = options.includeWarehouseStock) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 36.dp)
              .clickable { options = options.copy(includeZeroStockItems = !options.includeZeroStockItems) },
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(
              checked = options.includeZeroStockItems,
              onCheckedChange = { options = options.copy(includeZeroStockItems = it) },
            )
            Text(
              text = "Incluir ítems con stock 0",
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }

        ExportChecklistRow(
          checked = options.includeMovements,
          onToggle = { options = options.copy(includeMovements = it) },
          icon = Icons.Rounded.SwapHoriz,
          title = "Movimientos ($scopedMovementsCount)",
          subtitle = "Ingresos, ventas, despachos, doc. y origen",
          testTag = "excel_chk_movements",
        )
        AnimatedVisibility(visible = options.includeMovements) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 36.dp)
              .clickable { options = options.copy(movementsLast30DaysOnly = !options.movementsLast30DaysOnly) },
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Checkbox(
              checked = options.movementsLast30DaysOnly,
              onCheckedChange = { options = options.copy(movementsLast30DaysOnly = it) },
            )
            Text(
              text = "Solo últimos 30 días",
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }

        ExportChecklistRow(
          checked = options.includeProjectInventory,
          onToggle = { options = options.copy(includeProjectInventory = it) },
          icon = Icons.Rounded.Workspaces,
          title = "Inventario por Proyecto ($scopedProjectInvCount)",
          subtitle = "Bodega, Bodega s/desc, Compra directa y conciliación",
          testTag = "excel_chk_project_inv",
        )

        ExportChecklistRow(
          checked = options.includeConsumables,
          onToggle = { options = options.copy(includeConsumables = it) },
          icon = Icons.Rounded.ListAlt,
          title = "Planillas Consumibles ($scopedConsumableCount)",
          subtitle = "Consumos diarios por turbina, fecha y proceso",
          testTag = "excel_chk_consumables",
        )
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
    confirmButton = {
      Button(
        enabled = options.hasAnySectionSelected,
        onClick = {
          runCatching {
            InventoryExcelExporter.writeWorkbookToCache(
              context = context,
              inventoryItems = inventoryItems,
              inventoryMovements = inventoryMovements,
              projectInventoryItems = projectInventoryItems,
              consumableLists = consumableLists,
              projects = activeProjects,
              options = options,
            )
          }.onSuccess { file ->
            generatedFile = file
          }.onFailure { err ->
            Toast.makeText(
              context,
              err.localizedMessage ?: "No se pudo generar el Excel",
              Toast.LENGTH_SHORT,
            ).show()
          }
        },
        modifier = Modifier.testTag("inventory_excel_generate_button"),
      ) {
        Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Generar Excel")
      }
    },
  )
}

@Composable
private fun ExportChecklistRow(
  checked: Boolean,
  onToggle: (Boolean) -> Unit,
  icon: ImageVector,
  title: String,
  subtitle: String,
  testTag: String,
) {
  Surface(
    shape = RoundedCornerShape(12.dp),
    color = if (checked) {
      MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    },
    modifier = Modifier
      .fillMaxWidth()
      .clickable { onToggle(!checked) }
      .testTag(testTag),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 8.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Checkbox(checked = checked, onCheckedChange = onToggle)
      Icon(
        imageVector = icon,
        contentDescription = null,
        tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(20.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = title,
          style = MaterialTheme.typography.bodyMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = subtitle,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}
