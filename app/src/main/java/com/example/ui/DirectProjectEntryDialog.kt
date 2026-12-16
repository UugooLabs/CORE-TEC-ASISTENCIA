package com.example.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.InventoryCategory
import com.example.model.InventoryCondition
import com.example.model.InventoryItem
import com.example.model.InventoryUnit
import com.example.model.Project
import com.example.model.ProjectInventoryOrigin

@Composable
fun DirectProjectEntryDialog(
  initialProject: Project?,
  eligibleProjects: List<Project>,
  catalogItems: List<InventoryItem>,
  savedBrands: List<String>,
  onDismiss: () -> Unit,
  onConfirm: (
    project: Project,
    catalogItem: InventoryItem?,
    name: String,
    code: String,
    category: InventoryCategory,
    quantity: Double,
    unit: InventoryUnit,
    brand: String,
    condition: String,
    originType: ProjectInventoryOrigin,
    documentRef: String,
    supplierName: String,
    notes: String,
  ) -> Unit,
) {
  val activeProjects = remember(eligibleProjects) { eligibleProjects.filter { !it.deleted } }
  var selectedProject by remember(initialProject, activeProjects) {
    mutableStateOf(
      initialProject?.takeIf { p -> activeProjects.any { it.id == p.id } } ?: activeProjects.firstOrNull()
    )
  }
  val directOrigins = remember {
    listOf(
      ProjectInventoryOrigin.BODEGA_SIN_DESCUENTO,
      ProjectInventoryOrigin.COMPRA_DIRECTA,
    )
  }
  var selectedOrigin by remember { mutableStateOf(ProjectInventoryOrigin.BODEGA_SIN_DESCUENTO) }
  var pickedCatalogItem by remember { mutableStateOf<InventoryItem?>(null) }
  var showCatalogMenu by remember { mutableStateOf(false) }

  var name by remember { mutableStateOf("") }
  var code by remember { mutableStateOf("") }
  var category by remember { mutableStateOf(InventoryCategory.CONSUMIBLES) }
  var unit by remember { mutableStateOf(InventoryUnit.UNID) }
  var quantityText by remember { mutableStateOf("1") }
  var brand by remember { mutableStateOf("") }
  var condition by remember { mutableStateOf(InventoryCondition.BUENO) }
  var documentRef by remember { mutableStateOf("") }
  var supplierName by remember { mutableStateOf("") }
  var notes by remember { mutableStateOf("") }

  val sortedCatalog = remember(catalogItems) {
    catalogItems.sortedBy { it.name.lowercase() }
  }
  val parsedQty = quantityText.replace(',', '.').toDoubleOrNull() ?: 0.0
  val canSave = selectedProject != null && name.trim().isNotEmpty() && parsedQty > 0.0

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(Icons.Rounded.AddCircleOutline, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Column {
          Text("Ingreso directo a Proyecto", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
          Text(
            text = "Sin descontar Bodega Central",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (activeProjects.size > 1) {
          Text("Proyecto *", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            activeProjects.forEach { proj ->
              FilterChip(
                selected = selectedProject?.id == proj.id,
                onClick = { selectedProject = proj },
                label = { Text(proj.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
              )
            }
          }
        } else if (selectedProject != null) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Proyecto: ${selectedProject?.name.orEmpty()}",
              style = MaterialTheme.typography.bodySmall,
              fontWeight = FontWeight.SemiBold,
              modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
          }
        }

        Text("Origen *", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          directOrigins.forEach { orig ->
            FilterChip(
              selected = selectedOrigin == orig,
              onClick = { selectedOrigin = orig },
              label = { Text(orig.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
              modifier = Modifier.testTag("direct_origin_${orig.name}"),
            )
          }
        }

        if (sortedCatalog.isNotEmpty()) {
          androidx.compose.foundation.layout.Box {
            OutlinedButton(
              onClick = { showCatalogMenu = true },
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("direct_pick_catalog_btn"),
            ) {
              Icon(Icons.Rounded.Inventory2, contentDescription = null)
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                text = pickedCatalogItem?.let { "Ref: ${it.name}" } ?: "Elegir referencia de Bodega (opc.)",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            DropdownMenu(
              expanded = showCatalogMenu,
              onDismissRequest = { showCatalogMenu = false },
            ) {
              DropdownMenuItem(
                text = { Text("-- Ingreso manual --") },
                onClick = {
                  pickedCatalogItem = null
                  showCatalogMenu = false
                },
              )
              sortedCatalog.take(50).forEach { catItem ->
                DropdownMenuItem(
                  text = {
                    Text(
                      text = buildString {
                        append(catItem.name)
                        if (catItem.code.isNotBlank()) append(" (${catItem.code})")
                      },
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                  },
                  onClick = {
                    pickedCatalogItem = catItem
                    name = catItem.name
                    code = catItem.code
                    category = catItem.resolvedCategory
                    unit = catItem.resolvedUnit
                    brand = catItem.brand
                    showCatalogMenu = false
                  },
                )
              }
            }
          }
        }

        OutlinedTextField(
          value = name,
          onValueChange = { name = it.take(80) },
          label = { Text("Nombre del ítem *") },
          placeholder = { Text("Ej. Guantes Nitrilo / Resina") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("direct_entry_name_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = quantityText,
            onValueChange = { quantityText = it.take(12) },
            label = { Text("Cantidad *") },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
            modifier = Modifier
              .weight(1f)
              .testTag("direct_entry_qty_input"),
          )
          OutlinedTextField(
            value = code,
            onValueChange = { code = it.take(40) },
            label = { Text("Código / Ref.") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }

        Text("Categoría *", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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

        Text("Unidad *", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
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

        AnimatedVisibility(visible = category != InventoryCategory.CONSUMIBLES) {
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Estado físico", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              InventoryCondition.entries.forEach { cond ->
                FilterChip(
                  selected = condition == cond,
                  onClick = { condition = cond },
                  label = { Text(cond.label) },
                )
              }
            }
          }
        }

        OutlinedTextField(
          value = brand,
          onValueChange = { brand = it.take(60) },
          label = { Text("Marca (opc.)") },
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
                selected = brand.equals(b, ignoreCase = true),
                onClick = { brand = b },
                label = { Text(b) },
              )
            }
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = documentRef,
            onValueChange = { documentRef = it.take(60) },
            label = { Text("N° Guía / OC") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = supplierName,
            onValueChange = { supplierName = it.take(80) },
            label = { Text("Proveedor / Origen") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }

        OutlinedTextField(
          value = notes,
          onValueChange = { notes = it.take(200) },
          label = { Text("Observación (opc.)") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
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
        enabled = canSave,
        onClick = {
          val targetProj = selectedProject ?: return@Button
          onConfirm(
            targetProj,
            pickedCatalogItem,
            name.trim(),
            code.trim(),
            category,
            parsedQty,
            unit,
            brand.trim(),
            if (category == InventoryCategory.CONSUMIBLES) "" else condition.name,
            selectedOrigin,
            documentRef.trim(),
            supplierName.trim(),
            notes.trim(),
          )
        },
        modifier = Modifier.testTag("direct_entry_confirm_button"),
      ) {
        Text("Registrar")
      }
    },
  )
}
