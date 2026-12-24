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
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.graphics.scale
import com.example.model.BitacoraCatalog
import com.example.model.BitacoraCodeSpec
import com.example.model.BitacoraFamily
import com.example.model.BitacoraHourType
import com.example.model.BitacoraQuickTemplate
import com.example.model.BitacoraSegment
import com.example.model.Project
import com.example.model.formatHoursCommaDecimal
import com.example.model.normalizeTimeHhMm
import com.example.model.parseTimeToMinutes
import com.example.model.snapHhMmToQuarterHour
import com.example.model.stepQuarterHour
import java.io.ByteArrayOutputStream
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BitacoraFamilyCodesDialog(
  family: BitacoraFamily,
  onDismiss: () -> Unit,
  onSelectCode: (BitacoraCodeSpec) -> Unit,
) {
  val codes = remember(family) { BitacoraCatalog.codesForFamily(family) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column {
        Text(
          text = family.label,
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        )
        Text(
          text = "Manual CT-MAN-002 · Navegación en 2 toques",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 420.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        codes.forEach { spec ->
          val dotColor = Color(spec.colorHex)
          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(14.dp))
              .clickable { onSelectCode(spec) }
              .testTag("bitacora_code_${spec.code}"),
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, dotColor.copy(alpha = 0.45f)),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Surface(
                shape = RoundedCornerShape(8.dp),
                color = dotColor,
              ) {
                Text(
                  text = spec.code,
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                  color = Color.White,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                )
              }
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = spec.label,
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                  text = spec.descriptionHint,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cerrar")
      }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BitacoraSegmentEditorDialog(
  initialSegment: BitacoraSegment,
  isEditingExisting: Boolean,
  activeProjects: List<Project>,
  existingOtherEffectiveMinutes: Int,
  existingOtherDeviationMinutes: Int,
  isBodegaNoHeLocked: Boolean,
  defaultSupervisorName: String,
  onDismiss: () -> Unit,
  onSave: (BitacoraSegment) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val spec = remember(initialSegment.activityCode) {
    BitacoraCatalog.findCode(initialSegment.activityCode) ?: BitacoraCatalog.allCodes.first()
  }

  var deviationCode by remember(initialSegment.id) { mutableStateOf(initialSegment.deviationCode) }
  var hourType by remember(initialSegment.id) {
    mutableStateOf(
      when {
        spec.code == "4100" -> BitacoraHourType.ALMUERZO
        spec.code == "4200" -> BitacoraHourType.STANDBY
        isBodegaNoHeLocked -> BitacoraHourType.NORMAL
        else -> initialSegment.resolvedHourType
      }
    )
  }
  var selectedProjectId by remember(initialSegment.id) { mutableStateOf(initialSegment.projectId) }
  var selectedProjectName by remember(initialSegment.id) { mutableStateOf(initialSegment.projectName) }
  var costCenter by remember(initialSegment.id) { mutableStateOf(initialSegment.costCenter) }
  var wtg by remember(initialSegment.id) { mutableStateOf(initialSegment.wtg) }
  var ot by remember(initialSegment.id) { mutableStateOf(initialSegment.ot) }
  var startTime by remember(initialSegment.id) {
    mutableStateOf(initialSegment.startTime.ifBlank { "08:00" })
  }
  var isActive by remember(initialSegment.id) { mutableStateOf(initialSegment.isActive) }
  var endTime by remember(initialSegment.id) {
    mutableStateOf(
      if (initialSegment.isActive) "" else initialSegment.endTime.ifBlank { stepQuarterHour(startTime, 2) }
    )
  }
  var description by remember(initialSegment.id) { mutableStateOf(initialSegment.description) }
  var backupNote by remember(initialSegment.id) { mutableStateOf(initialSegment.backupNote) }
  var backupPhotoDataUrl by remember(initialSegment.id) { mutableStateOf(initialSegment.backupPhotoDataUrl) }
  var supervisorAuthName by remember(initialSegment.id) {
    mutableStateOf(initialSegment.supervisorAuthName.ifBlank { defaultSupervisorName })
  }
  var errorText by remember { mutableStateOf<String?>(null) }

  val pickPhotoLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      scope.launch {
        val dataUrl = withContext(Dispatchers.IO) { encodeBitacoraBackupPhoto(context, uri) }
        if (dataUrl != null) {
          backupPhotoDataUrl = dataUrl
          errorText = null
        } else {
          errorText = "No se pudo procesar la foto seleccionada."
        }
      }
    }
  }

  val startMins = parseTimeToMinutes(startTime)
  val endMins = if (isActive) null else parseTimeToMinutes(endTime)
  val durMins = if (!isActive && startMins != null && endMins != null) (endMins - startMins).coerceAtLeast(0) else 0
  val effectiveSegMins = if (spec.isLunch || spec.code.startsWith("3")) 0 else durMins
  val totalDayEffMins = existingOtherEffectiveMinutes + effectiveSegMins
  val hasDevSelected = spec.code == "1100" && (deviationCode == "0020" || deviationCode == "0030")
  val totalDevMins = existingOtherDeviationMinutes + if (hasDevSelected) durMins else 0
  val needsOvertimeAuth =
    hourType == BitacoraHourType.HE50 ||
      hourType == BitacoraHourType.HE100 ||
      (!spec.isLunch && !spec.code.startsWith("3") && totalDayEffMins > 8 * 60)

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(shape = RoundedCornerShape(8.dp), color = Color(spec.colorHex)) {
          Text(
            text = spec.code,
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
        Column {
          Text(
            text = if (isEditingExisting) "Editar tramo · ${spec.label}" else spec.label,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
          Text(
            text = spec.family.label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 470.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        if (spec.code == "1100") {
          Text(
            text = "Desviación dentro de WTG (Secc. 10 · ≤ 2,00 h)",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            FilterChip(
              selected = deviationCode.isBlank(),
              onClick = { deviationCode = "" },
              label = { Text("Sin desviación") },
            )
            BitacoraCatalog.deviationSpecs.forEach { devSpec ->
              FilterChip(
                selected = deviationCode == devSpec.code,
                onClick = { deviationCode = devSpec.code },
                label = { Text("${devSpec.code} · ${devSpec.label.take(18)}") },
              )
            }
          }
        }

        if (totalDevMins >= 105) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = Color(0xFFF59E0B).copy(alpha = 0.16f),
            border = BorderStroke(1.dp, Color(0xFFF59E0B)),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(10.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = Color(0xFFD97706))
              Text(
                text = if (totalDevMins >= 120) {
                  "Tope 2,00 h de desviación alcanzado: confirma con supervisor reasignar a 2020 Bodega o activar 4200 Stand by."
                } else {
                  "Alerta 1h45 de desviación: al llegar a 2,00 h consulta al supervisor (2020 Bodega o 4200 Stand by)."
                },
                style = MaterialTheme.typography.bodySmall,
              )
            }
          }
        }

        if (!spec.code.startsWith("3")) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Tramo en curso (reloj vivo)",
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
            )
            Switch(
              checked = isActive,
              onCheckedChange = { checked ->
                isActive = checked
                if (checked) {
                  endTime = ""
                } else if (endTime.isBlank()) {
                  endTime = stepQuarterHour(startTime, 2)
                }
              },
            )
          }

          TimeQuarterStepperField(
            label = "Inicio (0,25 h)",
            value = startTime,
            onValueChange = { startTime = it },
          )
          if (!isActive) {
            TimeQuarterStepperField(
              label = "Término (0,25 h)",
              value = endTime,
              onValueChange = { endTime = it },
            )
            Text(
              text = "Duración del tramo: ${formatHoursCommaDecimal(durMins)} h${if (spec.isLunch) " (Almuerzo = 0,00 h efectivas)" else ""}",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }

        if (activeProjects.isNotEmpty()) {
          Text(
            text = if (spec.requiresCostCenter) "Proyecto / Centro de Costo" else "Proyecto",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            activeProjects.take(8).forEach { proj ->
              FilterChip(
                selected = selectedProjectId == proj.id,
                onClick = {
                  selectedProjectId = proj.id
                  selectedProjectName = proj.name
                  if (costCenter.isBlank()) costCenter = proj.code.ifBlank { proj.name }
                },
                label = { Text(if (proj.code.isNotBlank()) "${proj.code} · ${proj.name}" else proj.name) },
              )
            }
          }
        }

        if (spec.requiresCostCenter) {
          OutlinedTextField(
            value = costCenter,
            onValueChange = { costCenter = it },
            label = { Text("Centro de costo (sin WTG ni OT)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        } else if (spec.requiresWtgOt) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = wtg,
              onValueChange = { wtg = it },
              label = { Text("WTG") },
              placeholder = { Text("WTG 23") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = ot,
              onValueChange = { ot = it },
              label = { Text("OT") },
              placeholder = { Text("5166") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
          if (spec.code in listOf("1000", "1010", "1900")) {
            Text(
              text = "Regla Secc. 11.1: 1000 usa 1ª WTG/OT, 1010 usa WTG destino y 1900 última WTG.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        if (!spec.isLunch && !spec.code.startsWith("3") && spec.code != "4200") {
          Text(
            text = "Tipo de Hora (Sección 9)",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
              BitacoraHourType.NORMAL,
              BitacoraHourType.HE50,
              BitacoraHourType.HE100,
            ).forEach { ht ->
              val lockedOut = isBodegaNoHeLocked && (ht == BitacoraHourType.HE50 || ht == BitacoraHourType.HE100)
              FilterChip(
                selected = hourType == ht,
                enabled = !lockedOut,
                onClick = { hourType = ht },
                label = { Text(ht.excelCode) },
              )
            }
          }
          if (isBodegaNoHeLocked) {
            Text(
              text = "Secc. 11.4: Día en bodega / mal tiempo bloquea HE y Stand by.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        if (needsOvertimeAuth) {
          OutlinedTextField(
            value = supervisorAuthName,
            onValueChange = { supervisorAuthName = it },
            label = { Text("Autorización supervisor (requerida para HE)") },
            placeholder = { Text("Nombre del supervisor que autorizó") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }

        if (spec.requiresClientBackup || spec.requiresAbsenceBackup) {
          Text(
            text = if (spec.requiresClientBackup) {
              "Respaldo escrito del cliente obligatorio (Secc. 11.3)"
            } else {
              "Respaldo / certificado de ausencia (Secc. 12)"
            },
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
            color = if (spec.requiresClientBackup) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
          )
          OutlinedTextField(
            value = backupNote,
            onValueChange = { backupNote = it },
            label = { Text("Nota / referencia de respaldo") },
            placeholder = { Text("Correo, WhatsApp o folio de reporte diario") },
            modifier = Modifier.fillMaxWidth(),
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = {
                pickPhotoLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
              },
              modifier = Modifier.heightIn(min = 48.dp),
            ) {
              Icon(Icons.Rounded.CameraAlt, contentDescription = null)
              Spacer(Modifier.width(6.dp))
              Text(if (backupPhotoDataUrl.isBlank()) "Adjuntar captura/foto" else "Cambiar captura")
            }
            if (backupPhotoDataUrl.isNotBlank()) {
              TextButton(
                onClick = { backupPhotoDataUrl = "" },
                modifier = Modifier.heightIn(min = 48.dp),
              ) {
                Text("Quitar")
              }
            }
          }
          val bmp = remember(backupPhotoDataUrl) { decodeDataUrlBitmap(backupPhotoDataUrl) }
          if (bmp != null) {
            Image(
              bitmap = bmp.asImageBitmap(),
              contentDescription = "Captura de respaldo",
              contentScale = ContentScale.Crop,
              modifier = Modifier
                .fillMaxWidth()
                .height(110.dp)
                .clip(RoundedCornerShape(10.dp)),
            )
          }
        }

        OutlinedTextField(
          value = description,
          onValueChange = { description = it },
          label = { Text("Descripción breve (qué se hizo)") },
          placeholder = { Text(spec.descriptionHint) },
          modifier = Modifier.fillMaxWidth(),
        )

        if (!errorText.isNullOrBlank()) {
          Text(
            text = errorText.orEmpty(),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val cleanStart = normalizeTimeHhMm(startTime)
          val cleanEnd = if (isActive) "" else normalizeTimeHhMm(endTime)
          if (!spec.code.startsWith("3")) {
            val s = parseTimeToMinutes(cleanStart)
            if (s == null) {
              errorText = "Ingresa una hora de inicio válida (HH:mm)."
              return@Button
            }
            if (!isActive) {
              val e = parseTimeToMinutes(cleanEnd)
              if (e == null || e <= s) {
                errorText = "La hora de término debe ser mayor a la hora de inicio."
                return@Button
              }
            }
          }
          if (spec.requiresWtgOt && spec.code == "1100" && (wtg.isBlank() || ot.isBlank())) {
            errorText = "Ingresa WTG y OT para Tiempo en turbina."
            return@Button
          }
          if (spec.code == "4200" && backupNote.isBlank() && backupPhotoDataUrl.isBlank()) {
            errorText = "4200 Stand by exige nota o foto/captura de respaldo escrito del cliente."
            return@Button
          }
          if (needsOvertimeAuth && supervisorAuthName.isBlank()) {
            errorText = "Ingresa el nombre del supervisor que autoriza las horas extra."
            return@Button
          }
          val finalHourType = when (spec.code) {
            "4100" -> BitacoraHourType.ALMUERZO
            "4200" -> BitacoraHourType.STANDBY
            else -> hourType
          }
          onSave(
            initialSegment.copy(
              activityCode = spec.code,
              deviationCode = if (spec.code == "1100") deviationCode else "",
              hourType = finalHourType.id,
              projectId = selectedProjectId,
              projectName = selectedProjectName,
              costCenter = if (spec.requiresCostCenter) costCenter.ifBlank { selectedProjectName } else selectedProjectName,
              wtg = if (spec.requiresCostCenter || spec.code.startsWith("3")) "" else wtg.trim(),
              ot = if (spec.requiresCostCenter || spec.code.startsWith("3")) "" else ot.trim(),
              startTime = if (spec.code.startsWith("3")) "08:00" else cleanStart,
              endTime = if (spec.code.startsWith("3")) "08:00" else cleanEnd,
              isActive = if (spec.code.startsWith("3")) false else isActive,
              description = description.trim().ifBlank { spec.label },
              backupNote = backupNote.trim(),
              backupPhotoDataUrl = backupPhotoDataUrl,
              supervisorAuthName = supervisorAuthName.trim(),
              templateLockedNoHe = isBodegaNoHeLocked,
            )
          )
        },
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("bitacora_save_segment_button"),
      ) {
        Text("Guardar tramo")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}

@Composable
private fun TimeQuarterStepperField(
  label: String,
  value: String,
  onValueChange: (String) -> Unit,
) {
  val snapped = snapHhMmToQuarterHour(value)
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      OutlinedButton(
        onClick = { onValueChange(stepQuarterHour(value, -1)) },
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .heightIn(min = 48.dp),
      ) {
        Icon(Icons.Rounded.Remove, contentDescription = "Restar 15 minutos")
        Text("15m")
      }
      OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.weight(1f),
      )
      OutlinedButton(
        onClick = { onValueChange(stepQuarterHour(value, 1)) },
        modifier = Modifier
          .minimumInteractiveComponentSize()
          .heightIn(min = 48.dp),
      ) {
        Icon(Icons.Rounded.Add, contentDescription = "Sumar 15 minutos")
        Text("15m")
      }
    }
    if (normalizeTimeHhMm(value).isNotBlank() && snapped.isNotBlank() && snapped != normalizeTimeHhMm(value)) {
      TextButton(
        onClick = { onValueChange(snapped) },
        modifier = Modifier.heightIn(min = 48.dp),
      ) {
        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(4.dp))
        Text("Ajustar a cuarto de hora: $snapped")
      }
    }
  }
}

@Composable
fun BitacoraQuickTemplateDialog(
  initialProject: Project?,
  initialWtg: String,
  initialOt: String,
  onDismiss: () -> Unit,
  onApplyTemplate: (
    template: BitacoraQuickTemplate,
    wtg1: String,
    ot1: String,
    wtg2: String,
    ot2: String,
    repairDesc: String,
  ) -> Unit,
) {
  var selectedTemplate by remember { mutableStateOf(BitacoraQuickTemplate.STANDARD_1_WTG) }
  var wtg1 by remember { mutableStateOf(initialWtg.ifBlank { "WTG 01" }) }
  var ot1 by remember { mutableStateOf(initialOt.ifBlank { "OT-001" }) }
  var wtg2 by remember { mutableStateOf("WTG 02") }
  var ot2 by remember { mutableStateOf("OT-002") }
  var repairDesc by remember { mutableStateOf("Reparación en turbina") }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Column {
        Text(
          text = "Cargar Jornada Tipo",
          style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
        )
        Text(
          text = initialProject?.name?.ifBlank { "Propuesta C · Cero fricción al cierre" }
            ?: "Propuesta C · Cero fricción al cierre",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .heightIn(max = 460.dp)
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        BitacoraQuickTemplate.entries.forEach { tpl ->
          val isSelected = tpl == selectedTemplate
          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .minimumInteractiveComponentSize()
              .clip(RoundedCornerShape(14.dp))
              .clickable { selectedTemplate = tpl }
              .testTag("bitacora_template_${tpl.id}"),
            shape = RoundedCornerShape(14.dp),
            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
            border = BorderStroke(
              width = if (isSelected) 2.dp else 1.dp,
              color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
            ),
          ) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(tpl.title, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
              Text(tpl.subtitle, style = MaterialTheme.typography.bodySmall)
              Text(
                tpl.codesPreview,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }

        if (selectedTemplate != BitacoraQuickTemplate.BODEGA_BAD_WEATHER) {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = wtg1,
              onValueChange = { wtg1 = it },
              label = { Text(if (selectedTemplate == BitacoraQuickTemplate.TWO_WTG_CHANGE) "WTG 1 (AM)" else "WTG") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
              value = ot1,
              onValueChange = { ot1 = it },
              label = { Text(if (selectedTemplate == BitacoraQuickTemplate.TWO_WTG_CHANGE) "OT 1 (AM)" else "OT") },
              singleLine = true,
              modifier = Modifier.weight(1f),
            )
          }
          if (selectedTemplate == BitacoraQuickTemplate.TWO_WTG_CHANGE) {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
              OutlinedTextField(
                value = wtg2,
                onValueChange = { wtg2 = it },
                label = { Text("WTG 2 (PM)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
              OutlinedTextField(
                value = ot2,
                onValueChange = { ot2 = it },
                label = { Text("OT 2 (PM)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
              )
            }
          }
          OutlinedTextField(
            value = repairDesc,
            onValueChange = { repairDesc = it },
            label = { Text("Descripción del trabajo") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onApplyTemplate(selectedTemplate, wtg1, ot1, wtg2, ot2, repairDesc) },
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        modifier = Modifier
          .heightIn(min = 48.dp)
          .testTag("bitacora_apply_template_button"),
      ) {
        Text("Aplicar plantilla")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.heightIn(min = 48.dp)) {
        Text("Cancelar")
      }
    },
  )
}

fun decodeDataUrlBitmap(dataUrl: String): Bitmap? {
  val clean = dataUrl.trim()
  if (!clean.contains("base64,")) return null
  return runCatching {
    val b64 = clean.substringAfter("base64,")
    val bytes = Base64.decode(b64, Base64.DEFAULT)
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
  }.getOrNull()
}

private fun encodeBitacoraBackupPhoto(context: Context, uri: Uri): String? = runCatching {
  val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
  val rawBmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
  val maxDim = 960
  val ratio = minOf(1f, maxDim.toFloat() / maxOf(rawBmp.width, rawBmp.height))
  val scaled = if (ratio < 1f) {
    rawBmp.scale((rawBmp.width * ratio).toInt().coerceAtLeast(1), (rawBmp.height * ratio).toInt().coerceAtLeast(1))
  } else rawBmp
  val out = ByteArrayOutputStream()
  scaled.compress(Bitmap.CompressFormat.JPEG, 72, out)
  if (scaled !== rawBmp) scaled.recycle()
  rawBmp.recycle()
  val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
  "data:image/jpeg;base64,$b64".take(175_000)
}.getOrNull()
