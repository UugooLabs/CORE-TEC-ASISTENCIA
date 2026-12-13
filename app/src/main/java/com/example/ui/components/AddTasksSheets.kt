package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.ModalBottomSheetProperties
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import kotlinx.coroutines.delay
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ProjectTask
import com.example.model.TaskStage
import java.util.UUID
import com.example.model.DefaultFieldPresets
import com.example.model.ProjectType
import com.example.model.TurbineRangeGenerator
import com.example.model.formatIsoDateShortDisplay
import com.example.ui.projectTypeVisual
import com.example.ui.theme.MonoMetricStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun rememberImeSafeBottomSheetProperties(): ModalBottomSheetProperties {
  val isImeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
  var blockDismissRecently by remember { mutableStateOf(false) }
  LaunchedEffect(isImeVisible) {
    if (isImeVisible) {
      blockDismissRecently = true
    } else {
      delay(450L)
      blockDismissRecently = false
    }
  }
  return ModalBottomSheetProperties(
    shouldDismissOnBackPress = !isImeVisible && !blockDismissRecently,
  )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreateProjectSheet(
  initialType: ProjectType = ProjectType.POLIPASTO,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onCreate: (name: String, siteName: String, code: String, type: ProjectType, displaced: Boolean, startDate: String, endDate: String) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val sheetProperties = rememberImeSafeBottomSheetProperties()
  var selectedType by remember { mutableStateOf(initialType) }
  var code by remember { mutableStateOf("") }
  var name by remember { mutableStateOf("") }
  var siteName by remember { mutableStateOf("") }
  var displaced by remember { mutableStateOf(false) }
  var startDate by remember { mutableStateOf("") }
  var endDate by remember { mutableStateOf("") }
  var pickingDateTarget by remember { mutableStateOf<String?>(null) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    properties = sheetProperties,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
      Text(
        text = "Nuevo Proyecto",
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
      )

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        ProjectType.entries.forEach { type ->
          val visual = projectTypeVisual(type)
          val selected = selectedType == type
          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .clickable { selectedType = type }
              .testTag("select_type_${type.name}"),
            shape = RoundedCornerShape(14.dp),
            color = if (selected) visual.container else MaterialTheme.colorScheme.surface,
            border = BorderStroke(
              width = if (selected) 2.dp else 1.dp,
              color = if (selected) visual.accent else MaterialTheme.colorScheme.outlineVariant,
            ),
          ) {
            Row(
              modifier = Modifier.padding(12.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              Icon(
                imageVector = visual.icon,
                contentDescription = type.title,
                tint = visual.accent,
                modifier = Modifier.size(24.dp),
              )
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = type.title,
                  style = MaterialTheme.typography.titleMedium,
                  color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                  text = type.description,
                  style = MaterialTheme.typography.bodyMedium,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              if (selected) {
                Icon(
                  imageVector = Icons.Rounded.Check,
                  contentDescription = "Seleccionado",
                  tint = visual.accent,
                )
              }
            }
          }
        }
      }

      OutlinedTextField(
        value = code,
        onValueChange = { if (it.length <= 30) code = it },
        label = { Text("Código del proyecto *") },
        placeholder = { Text("Ej. 005, WTG-2026") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("project_code_input"),
      )

      OutlinedTextField(
        value = name,
        onValueChange = { if (it.length <= 80) name = it },
        label = { Text("Nombre del proyecto") },
        placeholder = {
          Text(
            when (selectedType) {
              ProjectType.POLIPASTO -> "Ej. Certificación Polipastos Q4"
              ProjectType.REPARACION -> "Ej. Reparación de Palas Sector A"
              ProjectType.LIMPIEZA -> "Ej. Limpieza General WTG"
            }
          )
        },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("project_name_input"),
      )

      OutlinedTextField(
        value = siteName,
        onValueChange = { if (it.length <= 80) siteName = it },
        label = { Text("Parque / Zona eólica (opcional)") },
        placeholder = { Text("Ej. Parque Eólico Sur") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("project_site_input"),
      )

      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .clickable { displaced = !displaced },
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(
          width = if (displaced) 1.5.dp else 1.dp,
          color = if (displaced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = "Desplazado (fuera de casa)",
              style = MaterialTheme.typography.titleSmall,
              color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
              text = "Días sin marca = proyecto (0:00)",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Switch(
            checked = displaced,
            onCheckedChange = { displaced = it },
            modifier = Modifier.testTag("create_project_displaced_switch"),
          )
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Vigencia (opcional)",
          style = MaterialTheme.typography.labelLarge,
        )
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            OutlinedButton(
              onClick = { pickingDateTarget = "START" },
              contentPadding = PaddingValues(horizontal = 10.dp),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("create_project_start_date_button"),
            ) {
              Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = if (startDate.isBlank()) "Inicio" else formatIsoDateShortDisplay(startDate),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (startDate.isNotBlank()) {
              IconButton(
                onClick = { startDate = "" },
                modifier = Modifier
                  .size(40.dp)
                  .testTag("clear_create_project_start_date_button"),
              ) {
                Icon(Icons.Rounded.Close, contentDescription = "Limpiar fecha de inicio", modifier = Modifier.size(18.dp))
              }
            }
          }
          Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            OutlinedButton(
              onClick = { pickingDateTarget = "END" },
              contentPadding = PaddingValues(horizontal = 10.dp),
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("create_project_end_date_button"),
            ) {
              Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = if (endDate.isBlank()) "Fin" else formatIsoDateShortDisplay(endDate),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            if (endDate.isNotBlank()) {
              IconButton(
                onClick = { endDate = "" },
                modifier = Modifier
                  .size(40.dp)
                  .testTag("clear_create_project_end_date_button"),
              ) {
                Icon(Icons.Rounded.Close, contentDescription = "Limpiar fecha de fin", modifier = Modifier.size(18.dp))
              }
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        OutlinedButton(
          onClick = onDismiss,
          modifier = Modifier
            .weight(1f)
            .height(50.dp),
        ) {
          Text("Cancelar")
        }
        Button(
          onClick = { onCreate(name, siteName, code, selectedType, displaced, startDate, endDate) },
          enabled = code.trim().isNotEmpty() && name.trim().isNotEmpty() && !isSaving,
          modifier = Modifier
            .weight(1f)
            .height(50.dp)
            .testTag("confirm_create_project_button"),
        ) {
          Text(if (isSaving) "Creando..." else "Crear Proyecto")
        }
      }
    }
  }

  pickingDateTarget?.let { target ->
    ManualDateMillisPickerDialog(
      title = if (target == "START") "Fecha inicio del proyecto" else "Fecha término del proyecto",
      initialUtcMillis = isoDateKeyToUtcMillis(if (target == "START") startDate else endDate),
      onDismiss = { pickingDateTarget = null },
      onConfirmUtcMillis = { millis ->
        val iso = formatUtcMillisToIsoDateKey(millis)
        if (target == "START") {
          startDate = iso
        } else {
          endDate = iso
        }
        pickingDateTarget = null
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddTurbinesSheet(
  projectType: ProjectType,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onAddRange: (prefix: String, start: Int, end: Int, minDigits: Int, parts: List<String>) -> Unit,
  onAddManual: (titles: List<String>, parts: List<String>) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val sheetProperties = rememberImeSafeBottomSheetProperties()
  var modeIndex by remember { mutableIntStateOf(0) } // 0 = Rango, 1 = Manual

  var prefix by remember { mutableStateOf("WTG ") }
  var startText by remember { mutableStateOf("1") }
  var endText by remember { mutableStateOf("23") }
  var digits by remember { mutableIntStateOf(2) }

  var manualInput by remember { mutableStateOf("") }

  // Cleaning parts selection when projectType == LIMPIEZA
  val availableParts = remember {
    mutableStateListOf<String>().apply { addAll(DefaultFieldPresets.cleaningParts) }
  }
  val selectedParts = remember {
    mutableStateListOf<String>().apply { addAll(DefaultFieldPresets.defaultCleaningSelection) }
  }
  var customPartText by remember { mutableStateOf("") }

  val startNum = startText.toIntOrNull()
  val endNum = endText.toIntOrNull()
  val previewNames = remember(prefix, startNum, endNum, digits) {
    if (startNum != null && endNum != null) {
      TurbineRangeGenerator.generateNames(prefix, startNum, endNum, digits)
    } else {
      emptyList()
    }
  }

  val parsedManualTitles = remember(manualInput) {
    manualInput
      .split(",", "\n", ";")
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .take(200)
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    properties = sheetProperties,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = if (projectType == ProjectType.POLIPASTO) {
          "Agregar Turbinas (Polipasto)"
        } else {
          "Agregar Turbinas (Limpieza)"
        },
        style = MaterialTheme.typography.headlineMedium,
      )

      SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        SegmentedButton(
          selected = modeIndex == 0,
          onClick = { modeIndex = 0 },
          shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
          modifier = Modifier.testTag("tab_range_mode"),
        ) {
          Text("Por rango (ej. 01 a 23)")
        }
        SegmentedButton(
          selected = modeIndex == 1,
          onClick = { modeIndex = 1 },
          shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
          modifier = Modifier.testTag("tab_manual_mode"),
        ) {
          Text("Individual / Lista")
        }
      }

      if (modeIndex == 0) {
        OutlinedTextField(
          value = prefix,
          onValueChange = { if (it.length <= 24) prefix = it },
          label = { Text("Prefijo (ej. 'WTG ' o 'WTG A')") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("range_prefix_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          OutlinedTextField(
            value = startText,
            onValueChange = { if (it.length <= 4) startText = it.filter { ch -> ch.isDigit() } },
            label = { Text("Desde") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier
              .weight(1f)
              .testTag("range_start_input"),
          )
          OutlinedTextField(
            value = endText,
            onValueChange = { if (it.length <= 4) endText = it.filter { ch -> ch.isDigit() } },
            label = { Text("Hasta") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier
              .weight(1f)
              .testTag("range_end_input"),
          )
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(
            text = "Formato:",
            style = MaterialTheme.typography.labelLarge,
          )
          FilterChip(
            selected = digits == 1,
            onClick = { digits = 1 },
            label = { Text("1, 2, 3") },
          )
          FilterChip(
            selected = digits == 2,
            onClick = { digits = 2 },
            label = { Text("01, 02, 03") },
          )
          FilterChip(
            selected = digits == 3,
            onClick = { digits = 3 },
            label = { Text("001, 002") },
          )
        }

        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(12.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(12.dp)) {
            Text(
              text = "Vista previa (${previewNames.size} turbinas)",
              style = MaterialTheme.typography.labelMedium,
              fontWeight = FontWeight.Bold,
            )
            Spacer(modifier = Modifier.height(4.dp))
            val previewText = when {
              previewNames.isEmpty() -> "Ingresa números válidos en Desde y Hasta"
              previewNames.size <= 5 -> previewNames.joinToString(", ")
              else -> "${previewNames.take(3).joinToString(", ")} … ${previewNames.last()}"
            }
            Text(
              text = previewText,
              style = MonoMetricStyle.copy(
                fontSize = MaterialTheme.typography.bodyMedium.fontSize,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              ),
            )
          }
        }
      } else {
        OutlinedTextField(
          value = manualInput,
          onValueChange = { manualInput = it },
          label = { Text("Nombre(s) de turbina") },
          placeholder = { Text("Ej. WTG 01, WTG A02, WTG B15") },
          supportingText = { Text("Separa con coma o línea") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("manual_turbines_input"),
        )
      }

      if (projectType == ProjectType.LIMPIEZA) {
        Text(
          text = "Partes a limpiar por turbina (${selectedParts.size})",
          style = MaterialTheme.typography.titleMedium,
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          availableParts.forEach { part ->
            val isSelected = selectedParts.contains(part)
            FilterChip(
              selected = isSelected,
              onClick = {
                if (isSelected) selectedParts.remove(part) else selectedParts.add(part)
              },
              label = { Text(part) },
              leadingIcon = if (isSelected) {
                {
                  Icon(
                    imageVector = Icons.Rounded.Check,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                }
              } else null,
            )
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = customPartText,
            onValueChange = { if (it.length <= 60) customPartText = it },
            label = { Text("Agregar otra parte") },
            placeholder = { Text("Ej. Spinner, Escalera...") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              val clean = customPartText.trim()
              if (clean.isNotEmpty()) {
                if (!availableParts.contains(clean)) availableParts.add(clean)
                if (!selectedParts.contains(clean)) selectedParts.add(clean)
                customPartText = ""
              }
            },
            modifier = Modifier.size(48.dp),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "Agregar parte personalizada")
          }
        }
      }

      val canSubmit = when {
        isSaving -> false
        projectType == ProjectType.LIMPIEZA && selectedParts.isEmpty() -> false
        modeIndex == 0 -> previewNames.isNotEmpty()
        else -> parsedManualTitles.isNotEmpty()
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        OutlinedButton(
          onClick = onDismiss,
          modifier = Modifier
            .weight(1f)
            .height(50.dp),
        ) {
          Text("Cancelar")
        }
        Button(
          onClick = {
            val parts = if (projectType == ProjectType.LIMPIEZA) selectedParts.toList() else emptyList()
            if (modeIndex == 0 && startNum != null && endNum != null) {
              onAddRange(prefix, startNum, endNum, digits, parts)
            } else {
              onAddManual(parsedManualTitles, parts)
            }
          },
          enabled = canSubmit,
          modifier = Modifier
            .weight(1f)
            .height(50.dp)
            .testTag("confirm_add_turbines_button"),
        ) {
          val count = if (modeIndex == 0) previewNames.size else parsedManualTitles.size
          Text(if (isSaving) "Guardando..." else "Agregar ($count)")
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AddBladeRepairSheet(
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onAddBlade: (title: String, subtitle: String, stages: List<String>) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val sheetProperties = rememberImeSafeBottomSheetProperties()
  var turbineCode by remember { mutableStateOf("") }
  var selectedBlade by remember { mutableStateOf("Pala A") }
  var customBlade by remember { mutableStateOf("") }
  var damageNote by remember { mutableStateOf("") }

  val availableStages = remember {
    mutableStateListOf<String>().apply { addAll(DefaultFieldPresets.repairStages) }
  }
  val selectedStages = remember {
    mutableStateListOf<String>().apply { addAll(DefaultFieldPresets.repairStages) }
  }
  var newStageText by remember { mutableStateOf("") }

  val finalBladeName = if (customBlade.trim().isNotEmpty()) customBlade.trim() else selectedBlade
  val finalTitle = if (turbineCode.trim().isNotEmpty()) {
    "${turbineCode.trim()} · $finalBladeName"
  } else {
    finalBladeName
  }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    properties = sheetProperties,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Text(
        text = "Agregar Pala para Reparación",
        style = MaterialTheme.typography.headlineMedium,
      )

      OutlinedTextField(
        value = turbineCode,
        onValueChange = { if (it.length <= 40) turbineCode = it },
        label = { Text("Turbina (ej. WTG 05)") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("blade_turbine_input"),
      )

      Text(
        text = "Pala",
        style = MaterialTheme.typography.titleMedium,
      )
      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        DefaultFieldPresets.bladeOptions.forEach { blade ->
          FilterChip(
            selected = selectedBlade == blade && customBlade.isBlank(),
            onClick = {
              selectedBlade = blade
              customBlade = ""
            },
            label = { Text(blade) },
          )
        }
      }

      OutlinedTextField(
        value = customBlade,
        onValueChange = { if (it.length <= 40) customBlade = it },
        label = { Text("O nombre personalizado de pala (opcional)") },
        placeholder = { Text("Ej. Pala #142 Punta") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      OutlinedTextField(
        value = damageNote,
        onValueChange = { if (it.length <= 80) damageNote = it },
        label = { Text("Zona / Nota breve (opcional)") },
        placeholder = { Text("Ej. Borde de ataque 32m") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
      )

      Text(
        text = "Etapas de reparación (${selectedStages.size})",
        style = MaterialTheme.typography.titleMedium,
      )
      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        availableStages.forEach { stage ->
          val isSelected = selectedStages.contains(stage)
          FilterChip(
            selected = isSelected,
            onClick = {
              if (isSelected) selectedStages.remove(stage) else selectedStages.add(stage)
            },
            label = { Text(stage) },
            leadingIcon = if (isSelected) {
              {
                Icon(
                  imageVector = Icons.Rounded.Check,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
              }
            } else null,
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedTextField(
          value = newStageText,
          onValueChange = { if (it.length <= 60) newStageText = it },
          label = { Text("Agregar etapa personalizada") },
          placeholder = { Text("Ej. Curado térmico, Ultrasonido...") },
          singleLine = true,
          modifier = Modifier.weight(1f),
        )
        IconButton(
          onClick = {
            val clean = newStageText.trim()
            if (clean.isNotEmpty()) {
              if (!availableStages.contains(clean)) availableStages.add(clean)
              if (!selectedStages.contains(clean)) selectedStages.add(clean)
              newStageText = ""
            }
          },
          modifier = Modifier.size(48.dp),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = "Agregar etapa")
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        OutlinedButton(
          onClick = onDismiss,
          modifier = Modifier
            .weight(1f)
            .height(50.dp),
        ) {
          Text("Cancelar")
        }
        Button(
          onClick = {
            onAddBlade(finalTitle, damageNote.trim(), selectedStages.toList())
          },
          enabled = finalTitle.isNotBlank() && selectedStages.isNotEmpty() && !isSaving,
          modifier = Modifier
            .weight(1f)
            .height(50.dp)
            .testTag("confirm_add_blade_button"),
        ) {
          Text(if (isSaving) "Guardando..." else "Agregar Pala")
        }
      }
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditBladeRepairSheet(
  task: ProjectTask,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSaveBlade: (
    title: String,
    subtitle: String,
    sortOrder: Long,
    observation: String,
    stages: List<TaskStage>,
  ) -> Unit,
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val sheetProperties = rememberImeSafeBottomSheetProperties()
  var titleText by remember(task.id) { mutableStateOf(task.title) }
  var subtitleText by remember(task.id) { mutableStateOf(task.subtitle) }
  var sortOrderText by remember(task.id) { mutableStateOf(task.sortOrder.toString()) }
  var observationText by remember(task.id) { mutableStateOf(task.observation) }
  val editableStages = remember(task.id) {
    mutableStateListOf<TaskStage>().apply { addAll(task.stages) }
  }
  var newStageText by remember(task.id) { mutableStateOf("") }

  val cleanTitle = titleText.trim()
  val allStagesNamed = editableStages.isNotEmpty() && editableStages.all { it.name.trim().isNotEmpty() }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    properties = sheetProperties,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Text(
        text = "Editar Datos de Pala",
        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
      )

      OutlinedTextField(
        value = titleText,
        onValueChange = { if (it.length <= 100) titleText = it },
        label = { Text("Nombre de la pala / unidad") },
        placeholder = { Text("Ej. WTG 05 · Pala A") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("edit_blade_title_input"),
      )

      OutlinedTextField(
        value = subtitleText,
        onValueChange = { if (it.length <= 100) subtitleText = it },
        label = { Text("Turbina / Zona / Referencia (opcional)") },
        placeholder = { Text("Ej. Borde de ataque 32m") },
        singleLine = true,
        modifier = Modifier
          .fillMaxWidth()
          .testTag("edit_blade_subtitle_input"),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = sortOrderText,
          onValueChange = { raw ->
            val digits = raw.filter { it.isDigit() }.take(4)
            sortOrderText = digits
          },
          label = { Text("Orden") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier
            .width(96.dp)
            .testTag("edit_blade_sort_input"),
        )
        OutlinedTextField(
          value = observationText,
          onValueChange = { if (it.length <= 150) observationText = it },
          label = { Text("Observación general (opcional)") },
          singleLine = true,
          modifier = Modifier
            .weight(1f)
            .testTag("edit_blade_obs_input"),
        )
      }

      Text(
        text = "Procedimientos / Etapas (${editableStages.size})",
        style = MaterialTheme.typography.titleMedium,
      )

      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        editableStages.forEachIndexed { idx, st ->
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedTextField(
                value = st.name,
                onValueChange = { nextName ->
                  if (nextName.length <= 80) {
                    editableStages[idx] = st.copy(name = nextName)
                  }
                },
                label = { Text(if (st.completed) "Paso ${idx + 1} ✓" else "Paso ${idx + 1}") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              IconButton(
                onClick = {
                  if (idx > 0) {
                    val moved = editableStages.removeAt(idx)
                    editableStages.add(idx - 1, moved)
                  }
                },
                enabled = idx > 0,
                modifier = Modifier.size(48.dp),
              ) {
                Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Subir procedimiento")
              }
              IconButton(
                onClick = {
                  if (idx < editableStages.lastIndex) {
                    val moved = editableStages.removeAt(idx)
                    editableStages.add(idx + 1, moved)
                  }
                },
                enabled = idx < editableStages.lastIndex,
                modifier = Modifier.size(48.dp),
              ) {
                Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Bajar procedimiento")
              }
              if (editableStages.size > 1) {
                IconButton(
                  onClick = { editableStages.removeAt(idx) },
                  modifier = Modifier.size(48.dp),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "Quitar procedimiento")
                }
              }
            }
          }
        }
      }

      if (editableStages.size < 30) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedTextField(
            value = newStageText,
            onValueChange = { if (it.length <= 80) newStageText = it },
            label = { Text("Agregar procedimiento") },
            placeholder = { Text("Ej. Lijado fino, Pintura...") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          IconButton(
            onClick = {
              val clean = newStageText.trim()
              if (clean.isNotEmpty()) {
                editableStages.add(
                  TaskStage(
                    stageId = UUID.randomUUID().toString().take(12),
                    name = clean,
                    completed = false,
                  )
                )
                newStageText = ""
              }
            },
            modifier = Modifier.size(48.dp),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = "Agregar procedimiento")
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        OutlinedButton(
          onClick = onDismiss,
          modifier = Modifier
            .weight(1f)
            .height(50.dp),
        ) {
          Text("Cancelar")
        }
        Button(
          onClick = {
            val parsedSort = sortOrderText.toLongOrNull() ?: task.sortOrder
            onSaveBlade(
              cleanTitle,
              subtitleText.trim(),
              parsedSort,
              observationText.trim(),
              editableStages.map { it.copy(name = it.name.trim()) },
            )
          },
          enabled = cleanTitle.isNotEmpty() && allStagesNamed && !isSaving,
          modifier = Modifier
            .weight(1f)
            .height(50.dp)
            .testTag("confirm_edit_blade_button"),
        ) {
          Text(if (isSaving) "Guardando..." else "Guardar")
        }
      }
    }
  }
}
