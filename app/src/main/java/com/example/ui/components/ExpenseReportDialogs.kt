package com.example.ui.components

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.ScheduleSend
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ExpenseDispatchOutbox
import com.example.model.EmailDispatchDisplay
import com.example.model.EmailDispatchStatus
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseAuthorizationStatus
import com.example.model.ExpenseCategory
import com.example.model.ExpenseDocumentType
import com.example.model.ExpenseReport
import com.example.model.ExpenseReportItem
import com.example.model.OFFLINE_DISPATCH_SAVED_NOTICE
import com.example.model.WorkerProfile
import com.example.model.WorkspaceExpenseSettings
import com.example.model.buildExpenseReportEmailBody
import com.example.model.buildExpenseReportEmailSubject
import com.example.model.currentTodayDateKey
import com.example.model.formatClpCurrency
import com.example.model.formatIsoDateToDashDdMmYyyy
import com.example.model.shouldUseStorageFallback
import java.io.File
import java.util.UUID
import kotlin.math.roundToLong

fun parseClpInputAmount(raw: String): Double {
  val cleaned = raw.trim()
    .replace("$", "")
    .replace(" ", "")
    .replace(".", "")
    .replace(",", "")
  return cleaned.toDoubleOrNull()?.coerceIn(0.0, 1_000_000_000.0) ?: 0.0
}

@Composable
fun EmailDispatchStatusBar(
  display: EmailDispatchDisplay,
  onRetry: () -> Unit,
  testTagPrefix: String,
  modifier: Modifier = Modifier,
) {
  if (!display.hasBadge) return
  val (bg, border, fg, icon) = when (display.status) {
    EmailDispatchStatus.EN_COLA -> QuadStatusStyle(
      bg = Color(0xFFFEF3C7),
      border = Color(0xFFF59E0B),
      fg = Color(0xFF92400E),
      icon = Icons.Rounded.CloudOff,
    )
    EmailDispatchStatus.ENVIANDO -> QuadStatusStyle(
      bg = Color(0xFFDBEAFE),
      border = Color(0xFF3B82F6),
      fg = Color(0xFF1E40AF),
      icon = Icons.AutoMirrored.Rounded.ScheduleSend,
    )
    EmailDispatchStatus.ENVIADO -> QuadStatusStyle(
      bg = Color(0xFFD1FAE5),
      border = Color(0xFF10B981),
      fg = Color(0xFF065F46),
      icon = Icons.Rounded.CheckCircle,
    )
    EmailDispatchStatus.ERROR -> QuadStatusStyle(
      bg = Color(0xFFFEE2E2),
      border = Color(0xFFEF4444),
      fg = Color(0xFF991B1B),
      icon = Icons.Rounded.ErrorOutline,
    )
    EmailDispatchStatus.NONE -> return
  }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = bg,
    border = BorderStroke(1.dp, border.copy(alpha = 0.5f)),
    modifier = modifier
      .fillMaxWidth()
      .testTag("${testTagPrefix}_dispatch_status_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = display.badgeText,
          tint = fg,
          modifier = Modifier.size(18.dp),
        )
        Text(
          text = display.badgeText,
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
          color = fg,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f),
        )
        if (display.idRendicion.isNotBlank()) {
          Text(
            text = display.idRendicion,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = fg.copy(alpha = 0.85f),
          )
        }
      }
      if (display.detailText.isNotBlank()) {
        Text(
          text = display.detailText,
          style = MaterialTheme.typography.bodySmall,
          color = fg,
        )
      }
      if (display.status == EmailDispatchStatus.ERROR || display.status == EmailDispatchStatus.EN_COLA) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.End,
        ) {
          OutlinedButton(
            onClick = onRetry,
            border = BorderStroke(1.dp, border),
            modifier = Modifier
              .height(48.dp)
              .testTag("${testTagPrefix}_dispatch_retry_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = null,
              tint = fg,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = if (display.status == EmailDispatchStatus.ERROR) "Reintentar" else "Reintentar ahora",
              color = fg,
              fontWeight = FontWeight.Bold,
            )
          }
        }
      }
    }
  }
}

private data class QuadStatusStyle(
  val bg: Color,
  val border: Color,
  val fg: Color,
  val icon: androidx.compose.ui.graphics.vector.ImageVector,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpenseItemEditorDialog(
  initialItem: ExpenseReportItem?,
  defaultDateIso: String = currentTodayDateKey(),
  showDocNumberField: Boolean = true,
  onDismiss: () -> Unit,
  onConfirm: (ExpenseReportItem) -> Unit,
) {
  var dateIso by remember(initialItem) {
    mutableStateOf(initialItem?.date?.takeIf { it.isNotBlank() } ?: defaultDateIso)
  }
  var docType by remember(initialItem) {
    mutableStateOf(initialItem?.resolvedDocType ?: ExpenseDocumentType.BOLETA)
  }
  var docNumber by remember(initialItem) { mutableStateOf(initialItem?.docNumber.orEmpty()) }
  var vendor by remember(initialItem) { mutableStateOf(initialItem?.vendor.orEmpty()) }
  var category by remember(initialItem) {
    mutableStateOf(initialItem?.resolvedCategory ?: ExpenseCategory.ALIMENTACION)
  }
  var description by remember(initialItem) { mutableStateOf(initialItem?.description.orEmpty()) }
  var amountText by remember(initialItem) {
    val amt = initialItem?.amount ?: 0.0
    mutableStateOf(if (amt > 0.0) amt.roundToLong().toString() else "")
  }
  var hasReceipt by remember(initialItem) { mutableStateOf(initialItem?.hasReceipt ?: true) }
  var showDatePicker by remember { mutableStateOf(false) }

  val parsedAmount = parseClpInputAmount(amountText)
  val canSave = parsedAmount > 0.0 || vendor.isNotBlank() || description.isNotBlank()

  if (showDatePicker) {
    ManualDateMillisPickerDialog(
      title = "Fecha del documento",
      initialUtcMillis = isoDateKeyToUtcMillis(dateIso),
      onDismiss = { showDatePicker = false },
      onConfirmUtcMillis = { millis ->
        dateIso = formatUtcMillisToIsoDateKey(millis)
        showDatePicker = false
      },
    )
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = if (initialItem == null) "Agregar documento" else "Editar documento",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedButton(
          onClick = { showDatePicker = true },
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("expense_item_date_button"),
        ) {
          Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Fecha: ${formatIsoDateToDashDdMmYyyy(dateIso)}")
        }

        Text(
          text = "Tipo de documento",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          ExpenseDocumentType.entries.forEach { type ->
            FilterChip(
              selected = docType == type,
              onClick = { docType = type },
              label = { Text(type.label) },
            )
          }
        }

        if (showDocNumberField || docNumber.isNotBlank()) {
          OutlinedTextField(
            value = docNumber,
            onValueChange = { docNumber = it.take(40) },
            label = { Text("N° de documento (opcional)") },
            supportingText = { Text("Se guarda en la columna oculta D del Excel") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("expense_item_doc_number_input"),
          )
        }

        OutlinedTextField(
          value = vendor,
          onValueChange = { vendor = it.take(100) },
          label = { Text("Proveedor / Comercio") },
          placeholder = { Text("Ej. Copec Ruta 5 Sur") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_item_vendor_input"),
        )

        Text(
          text = "Categoría",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          ExpenseCategory.entries.forEach { cat ->
            FilterChip(
              selected = category == cat,
              onClick = { category = cat },
              label = { Text(cat.label) },
            )
          }
        }

        OutlinedTextField(
          value = description,
          onValueChange = { description = it.take(200) },
          label = { Text("Descripción / Motivo del gasto") },
          placeholder = { Text("Ej. Carga de combustible vehículo terreno") },
          maxLines = 3,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_item_description_input"),
        )

        OutlinedTextField(
          value = amountText,
          onValueChange = { amountText = it.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(14) },
          label = { Text("Monto ($)") },
          placeholder = { Text("Ej. 45000") },
          supportingText = {
            if (parsedAmount > 0.0) Text("Formato Excel: ${formatClpCurrency(parsedAmount)}")
          },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_item_amount_input"),
        )

        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "¿Adjunta respaldo?",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
              )
              Text(
                text = if (hasReceipt) "Sí · con boleta o factura" else "No · sin respaldo físico",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = hasReceipt,
              onCheckedChange = { hasReceipt = it },
              modifier = Modifier.testTag("expense_item_receipt_switch"),
            )
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val item = ExpenseReportItem(
            id = initialItem?.id?.takeIf { it.isNotBlank() } ?: UUID.randomUUID().toString().take(12),
            date = dateIso,
            docType = docType.label,
            docNumber = docNumber.trim(),
            vendor = vendor.trim(),
            category = category.label,
            description = description.trim(),
            amount = parsedAmount,
            hasReceipt = hasReceipt,
          )
          onConfirm(item)
        },
        enabled = canSave,
        modifier = Modifier
          .height(48.dp)
          .testTag("expense_item_save_button"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (initialItem == null) "Agregar" else "Guardar")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}

@Composable
fun ExpenseExcelReadyDialog(
  excelFile: File,
  report: ExpenseReport,
  hasEmbeddedSignature: Boolean,
  onDismiss: () -> Unit,
  onSaveToDevice: () -> Unit,
  onShareFile: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Rounded.Description,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = "Excel generado",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
    },
    text = {
      Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text = excelFile.name,
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = "${report.items.size} documento(s) · Total ${formatClpCurrency(report.computedTotal)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = if (hasEmbeddedSignature) {
                "Firma del trabajador incrustada en la planilla."
              } else {
                "Sin firma incrustada (espacio listo para firmar)."
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
        Button(
          onClick = onSaveToDevice,
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("expense_excel_save_device_button"),
        ) {
          Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Guardar en dispositivo")
        }
        FilledTonalButton(
          onClick = onShareFile,
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("expense_excel_share_button"),
        ) {
          Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Compartir / Abrir Excel")
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cerrar")
      }
    },
  )
}

@Composable
fun DirectSendExpenseEmailDialog(
  report: ExpenseReport,
  settings: WorkspaceExpenseSettings,
  workerCopyEmail: String,
  excelFile: File,
  photoFiles: List<File> = emptyList(),
  hasEmbeddedSignature: Boolean,
  isBusy: Boolean = false,
  onDismiss: () -> Unit,
  onConfirmSend: (
    toEmail: String,
    ccEmails: String,
    subject: String,
    customMessage: String,
  ) -> Unit,
) {
  val context = LocalContext.current
  val isOnline = remember { ExpenseDispatchOutbox.isNetworkOnline(context) }
  var toEmail by remember(settings, report) {
    mutableStateOf(
      settings.defaultRecipientEmail.ifBlank { report.sentToEmail },
    )
  }
  var ccEmails by remember(settings) { mutableStateOf(settings.defaultCcEmails) }
  var subject by remember(report, settings) {
    mutableStateOf(buildExpenseReportEmailSubject(report, settings.defaultSubjectPrefix))
  }
  var customMessage by remember(report) { mutableStateOf(buildExpenseReportEmailBody(report)) }

  val totalBytes = remember(excelFile, photoFiles) {
    excelFile.length() + photoFiles.filter { it.exists() }.sumOf { it.length() }
  }
  val usesStorage = remember(totalBytes) { shouldUseStorageFallback(totalBytes) }
  val totalMbLabel = remember(totalBytes) {
    String.format(java.util.Locale.US, "%.1f MB", totalBytes / (1024.0 * 1024.0))
  }
  val canSend = toEmail.trim().contains("@") && !isBusy

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Rounded.MarkEmailRead,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = "Enviar rendición automática",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Text(
              text = "Adjunto: ${excelFile.name}" +
                if (photoFiles.isNotEmpty()) " + ${photoFiles.size} foto(s) comprimida(s)" else "",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = "${report.items.size} doc(s) · ${formatClpCurrency(report.computedTotal)} · $totalMbLabel" +
                if (hasEmbeddedSignature) " · Con firma" else " · Sin firma",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            if (usesStorage) {
              Text(
                text = "Paquete >= 2,3 MB: se respaldará de forma segura en la nube antes de enviar.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }

        Surface(
          shape = RoundedCornerShape(10.dp),
          color = if (isOnline) Color(0xFFD1FAE5) else Color(0xFFFEF3C7),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = if (isOnline) {
              "Se enviará directo sin salir de la app, con copia automática (CC) a $workerCopyEmail."
            } else {
              "Sin señal: $OFFLINE_DISPATCH_SAVED_NOTICE"
            },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (isOnline) Color(0xFF065F46) else Color(0xFF92400E),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          )
        }

        OutlinedTextField(
          value = toEmail,
          onValueChange = { toEmail = it.take(160) },
          label = { Text("Para (Finanzas / Operaciones)") },
          placeholder = { Text("finanzas@empresa.cl") },
          supportingText = {
            if (settings.defaultRecipientEmail.isNotBlank()) {
              Text("Correo por defecto configurado por Administración")
            } else {
              Text("Ingresa el correo destinatario")
            }
          },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_email_to_input"),
        )

        OutlinedTextField(
          value = workerCopyEmail,
          onValueChange = {},
          readOnly = true,
          enabled = false,
          label = { Text("CC automático al trabajador") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_email_worker_cc_input"),
        )

        OutlinedTextField(
          value = ccEmails,
          onValueChange = { ccEmails = it.take(240) },
          label = { Text("CC adicionales (opcional)") },
          placeholder = { Text("supervisor@empresa.cl") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_email_cc_input"),
        )

        OutlinedTextField(
          value = subject,
          onValueChange = { subject = it.take(180) },
          label = { Text("Asunto") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_email_subject_input"),
        )

        OutlinedTextField(
          value = customMessage,
          onValueChange = { customMessage = it.take(1500) },
          label = { Text("Mensaje / observaciones") },
          minLines = 3,
          maxLines = 5,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirmSend(
            toEmail.trim(),
            ccEmails.trim(),
            subject.trim(),
            customMessage.trim(),
          )
        },
        enabled = canSend,
        modifier = Modifier
          .height(48.dp)
          .testTag("expense_direct_send_confirm_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(if (isOnline) "Enviar rendición" else "Guardar y encolar")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlatinumExpenseSettingsDialog(
  currentSettings: WorkspaceExpenseSettings,
  workerProfiles: List<WorkerProfile> = emptyList(),
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSave: (
    defaultRecipient: String,
    defaultCc: String,
    subjectPrefix: String,
    showDocNumberInForm: Boolean,
    financeHeadEmail: String,
    accountingHeadEmail: String,
  ) -> Unit,
) {
  var recipient by remember(currentSettings) { mutableStateOf(currentSettings.defaultRecipientEmail) }
  var cc by remember(currentSettings) { mutableStateOf(currentSettings.defaultCcEmails) }
  var subjectPrefix by remember(currentSettings) {
    mutableStateOf(currentSettings.defaultSubjectPrefix.ifBlank { "Rendición de Gastos" })
  }
  var showDocNumberInForm by remember(currentSettings) { mutableStateOf(currentSettings.showDocNumberInForm) }
  var financeHeadEmail by remember(currentSettings) { mutableStateOf(currentSettings.financeHeadEmail) }
  var accountingHeadEmail by remember(currentSettings) { mutableStateOf(currentSettings.accountingHeadEmail) }

  val adminCandidates = remember(workerProfiles) {
    workerProfiles
      .filter { it.resolvedRole.isAdminRole && it.normalizedEmail.contains("@") }
      .sortedBy { it.bestDisplayName().lowercase() }
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Rounded.Settings,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = "Configuración de rendiciones",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Text(
          text = "Configuración exclusiva Administrativo Platinum. Define correos destino, visibilidad de campos y las bandejas de Finanzas y Contabilidad para anticipos.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = recipient,
          onValueChange = { recipient = it.take(160) },
          label = { Text("Correo destino por defecto") },
          placeholder = { Text("rendiciones@empresa.cl") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("platinum_expense_recipient_input"),
        )
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(
              modifier = Modifier
                .weight(1f)
                .padding(end = 8.dp),
            ) {
              Text(
                text = "Mostrar N° de boleta / documento en formulario",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
              )
              Text(
                text = if (showDocNumberInForm) {
                  "Visible al ingresar documentos. En el Excel la columna D oculta siempre se conserva."
                } else {
                  "Oculto en el formulario móvil para agilizar carga. El Excel mantiene intacta su columna D."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = showDocNumberInForm,
              onCheckedChange = { showDocNumberInForm = it },
              modifier = Modifier.testTag("platinum_expense_show_doc_number_switch"),
            )
          }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        Text(
          text = "Flujo de Anticipos · Bandejas Especiales",
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.primary,
        )
        OutlinedTextField(
          value = financeHeadEmail,
          onValueChange = { financeHeadEmail = it.take(160) },
          label = { Text("Correo Jefa de Finanzas") },
          placeholder = { Text("eyubith.solano@core-tec.cl") },
          supportingText = {
            Text("Recibe el Excel firmado por Supervisor y habilita la Bandeja de Finanzas en su barra inferior.")
          },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("platinum_expense_finance_head_input"),
        )
        if (adminCandidates.isNotEmpty()) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            adminCandidates.take(6).forEach { wp ->
              val sel = financeHeadEmail.trim().equals(wp.normalizedEmail, ignoreCase = true)
              FilterChip(
                selected = sel,
                onClick = { financeHeadEmail = wp.normalizedEmail },
                label = { Text(wp.bestDisplayName()) },
              )
            }
          }
        }
        OutlinedTextField(
          value = accountingHeadEmail,
          onValueChange = { accountingHeadEmail = it.take(160) },
          label = { Text("Correo Jefa de Contabilidad") },
          placeholder = { Text("jocelyn.nunez@core-tec.cl") },
          supportingText = {
            Text("Recibe el Excel con 3 firmas desde Finanzas y acredita el saldo final en la billetera.")
          },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("platinum_expense_accounting_head_input"),
        )
        if (adminCandidates.isNotEmpty()) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            adminCandidates.take(6).forEach { wp ->
              val sel = accountingHeadEmail.trim().equals(wp.normalizedEmail, ignoreCase = true)
              FilterChip(
                selected = sel,
                onClick = { accountingHeadEmail = wp.normalizedEmail },
                label = { Text(wp.bestDisplayName()) },
              )
            }
          }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
        OutlinedTextField(
          value = cc,
          onValueChange = { cc = it.take(240) },
          label = { Text("CC por defecto (opcional)") },
          placeholder = { Text("finanzas@empresa.cl") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("platinum_expense_cc_input"),
        )
        OutlinedTextField(
          value = subjectPrefix,
          onValueChange = { subjectPrefix = it.take(100) },
          label = { Text("Prefijo del asunto") },
          placeholder = { Text("Rendición de Gastos") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("platinum_expense_prefix_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSave(
            recipient.trim(),
            cc.trim(),
            subjectPrefix.trim(),
            showDocNumberInForm,
            financeHeadEmail.trim().lowercase(),
            accountingHeadEmail.trim().lowercase(),
          )
        },
        enabled = !isSaving,
        modifier = Modifier
          .height(48.dp)
          .testTag("platinum_expense_settings_save_button"),
      ) {
        Text("Guardar")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}

@Composable
fun DirectSendAdvanceEmailDialog(
  titleText: String,
  recipientRoleLabel: String,
  defaultToEmail: String,
  defaultCcEmails: String,
  workerCopyEmail: String,
  defaultSubject: String,
  defaultBody: String,
  excelFile: File,
  advance: ExpenseAdvanceRequest,
  isBusy: Boolean = false,
  onDismiss: () -> Unit,
  onConfirmSend: (
    toEmail: String,
    ccEmails: String,
    subject: String,
    customMessage: String,
  ) -> Unit,
) {
  val context = LocalContext.current
  val isOnline = remember { ExpenseDispatchOutbox.isNetworkOnline(context) }
  var toEmail by remember(defaultToEmail, advance.id) { mutableStateOf(defaultToEmail) }
  var ccEmails by remember(defaultCcEmails, advance.id) { mutableStateOf(defaultCcEmails) }
  var subject by remember(defaultSubject, advance.id) { mutableStateOf(defaultSubject) }
  var body by remember(defaultBody, advance.id) { mutableStateOf(defaultBody) }
  val canSend = toEmail.trim().contains("@") && !isBusy

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Rounded.MarkEmailRead,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = titleText,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Text(
              text = "Adjunto Excel: ${excelFile.name}",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = "${advance.requesterName.ifBlank { advance.requesterEmail }} · ${formatClpCurrency(advance.amount)} · ${advance.projectName.ifBlank { "Sin proyecto" }}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = if (isOnline) Color(0xFFD1FAE5) else Color(0xFFFEF3C7),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = if (isOnline) {
              "Se enviará directo en segundo plano y actualizará la bandeja automáticamente, con copia CC a $workerCopyEmail."
            } else {
              "Sin señal: $OFFLINE_DISPATCH_SAVED_NOTICE"
            },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (isOnline) Color(0xFF065F46) else Color(0xFF92400E),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
          )
        }
        OutlinedTextField(
          value = toEmail,
          onValueChange = { toEmail = it.take(160) },
          label = { Text("Para ($recipientRoleLabel)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("advance_email_to_input"),
        )
        OutlinedTextField(
          value = workerCopyEmail,
          onValueChange = {},
          readOnly = true,
          enabled = false,
          label = { Text("CC automático al remitente") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("advance_email_worker_cc_input"),
        )
        OutlinedTextField(
          value = ccEmails,
          onValueChange = { ccEmails = it.take(240) },
          label = { Text("CC adicionales (opcional)") },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = subject,
          onValueChange = { subject = it.take(180) },
          label = { Text("Asunto") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = body,
          onValueChange = { body = it.take(1500) },
          label = { Text("Mensaje") },
          minLines = 3,
          maxLines = 5,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onConfirmSend(
            toEmail.trim(),
            ccEmails.trim(),
            subject.trim(),
            body.trim(),
          )
        },
        enabled = canSend,
        modifier = Modifier
          .height(48.dp)
          .testTag("advance_direct_send_confirm_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text(if (isOnline) "Enviar correo" else "Guardar y encolar")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExpenseAuthorizationReviewDialog(
  request: ExpenseAuthorizationRequest,
  savedApproverSignatureDataUrl: String,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (
    status: ExpenseAuthorizationStatus,
    signatureDataUrl: String,
    comment: String,
  ) -> Unit,
) {
  var selectedStatus by remember(request.id) {
    mutableStateOf(
      if (request.resolvedStatus == ExpenseAuthorizationStatus.PENDIENTE) {
        ExpenseAuthorizationStatus.APROBADA
      } else {
        request.resolvedStatus
      }
    )
  }
  var signatureDataUrl by remember(request.id, savedApproverSignatureDataUrl) {
    mutableStateOf(
      request.approverSignatureDataUrl.ifBlank { savedApproverSignatureDataUrl }
    )
  }
  var comment by remember(request.id) { mutableStateOf(request.resolutionComment) }
  var showSignaturePad by remember { mutableStateOf(false) }

  val sigBitmap = remember(signatureDataUrl) {
    decodeSignatureDataUrlToImageBitmap(signatureDataUrl)
  }
  val needsComment = selectedStatus == ExpenseAuthorizationStatus.OBSERVADA ||
    selectedStatus == ExpenseAuthorizationStatus.RECHAZADA
  val canSubmit = !isSaving &&
    sigBitmap != null &&
    (!needsComment || comment.isNotBlank())

  if (showSignaturePad) {
    SignaturePadDialog(
      titleText = "Firma de V°B° Superior",
      subtitleText = "Esta firma se estampará sobre \"V°B° Supervisor\" junto con la fecha de hoy y el estado elegido.",
      confirmButtonText = "Usar firma",
      onDismiss = { showSignaturePad = false },
      onSaveSignature = { newSig ->
        signatureDataUrl = newSig
        showSignaturePad = false
      },
    )
  }

  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Rounded.VerifiedUser,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = "Autorizar rendición",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = request.requesterName.ifBlank { request.requesterEmail },
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            if (request.projectName.isNotBlank()) {
              Text(
                text = "Proyecto: ${request.projectName}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Text(
              text = "${request.itemCount} doc(s) · Total ${formatClpCurrency(request.totalAmount)}",
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.primary,
            )
            val pFrom = formatIsoDateToDashDdMmYyyy(request.periodFrom)
            val pTo = formatIsoDateToDashDdMmYyyy(request.periodTo)
            if (pFrom.isNotBlank() || pTo.isNotBlank()) {
              Text(
                text = "Período: ${pFrom.ifBlank { "—" }} al ${pTo.ifBlank { "—" }}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }

        if (request.items.isNotEmpty()) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "Detalle incluido (${request.items.size})",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              )
              request.items.take(8).forEachIndexed { idx, it ->
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Text(
                    text = "#${idx + 1} ${it.vendor.ifBlank { it.resolvedCategory.label }}",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                      .weight(1f)
                      .padding(end = 6.dp),
                  )
                  Text(
                    text = formatClpCurrency(it.amount),
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                  )
                }
                if (idx < minOf(7, request.items.lastIndex)) {
                  HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                }
              }
              if (request.items.size > 8) {
                Text(
                  text = "+ ${request.items.size - 8} documento(s) más…",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        Text(
          text = "Resolución (fecha automática: ${formatIsoDateToDashDdMmYyyy(currentTodayDateKey())})",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          listOf(
            ExpenseAuthorizationStatus.APROBADA,
            ExpenseAuthorizationStatus.OBSERVADA,
            ExpenseAuthorizationStatus.RECHAZADA,
          ).forEach { st ->
            FilterChip(
              selected = selectedStatus == st,
              onClick = { selectedStatus = st },
              label = { Text(st.label) },
              modifier = Modifier.testTag("auth_status_chip_${st.name.lowercase()}"),
            )
          }
        }

        OutlinedTextField(
          value = comment,
          onValueChange = { comment = it.take(400) },
          label = {
            Text(
              if (needsComment) "Comentario / observación (obligatorio)" else "Comentario (opcional)",
            )
          },
          placeholder = { Text("Ej. Falta boleta #3 o monto verificado") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("auth_comment_input"),
        )

        Text(
          text = "Firma de V°B° Supervisor",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        Surface(
          shape = RoundedCornerShape(12.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
          color = Color.White,
          modifier = Modifier
            .fillMaxWidth()
            .height(92.dp),
        ) {
          Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
          ) {
            if (sigBitmap != null) {
              Image(
                bitmap = sigBitmap,
                contentDescription = "Firma del superior",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(8.dp),
              )
            } else {
              Text(
                text = "Sin firma cargada",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF64748B),
              )
            }
          }
        }
        OutlinedButton(
          onClick = { showSignaturePad = true },
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("auth_draw_signature_button"),
        ) {
          Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text(if (sigBitmap == null) "Dibujar firma" else "Cambiar firma")
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSubmit(selectedStatus, signatureDataUrl, comment.trim()) },
        enabled = canSubmit,
        modifier = Modifier
          .height(48.dp)
          .testTag("auth_submit_button"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Firmar y guardar")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}
