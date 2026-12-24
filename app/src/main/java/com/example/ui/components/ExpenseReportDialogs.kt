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
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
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
import com.example.export.GeneratedPdfFile
import com.example.model.EmailDispatchDisplay
import com.example.model.EmailDispatchStatus
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseAuthorizationStatus
import com.example.model.ExpenseCategory
import com.example.model.ExpenseDocumentType
import com.example.model.ExpenseMonthClassification
import com.example.model.ExpenseReport
import com.example.model.ExpenseReportItem
import com.example.model.OFFLINE_DISPATCH_SAVED_NOTICE
import com.example.model.WorkerProfile
import com.example.model.WorkspaceExpenseSettings
import com.example.model.buildExpenseReportEmailBody
import com.example.model.buildExpenseReportEmailSubject
import com.example.model.classifyExpenseItemMonth
import com.example.model.currentTodayDateKey
import com.example.model.formatClpCurrency
import com.example.model.formatIsoDateToDashDdMmYyyy
import com.example.model.shouldUseStorageFallback
import java.io.File
import java.util.Locale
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
  periodFrom: String = "",
  periodTo: String = "",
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
  var swornConfirmed by remember(initialItem) {
    mutableStateOf(initialItem?.effectiveSwornDeclaration == true || !(initialItem?.hasReceipt ?: true))
  }
  var showDatePicker by remember { mutableStateOf(false) }

  val parsedAmount = parseClpInputAmount(amountText)
  val monthClass = classifyExpenseItemMonth(dateIso, periodFrom, periodTo)
  val isFutureBlocked = monthClass == ExpenseMonthClassification.FUTURE_MONTH_BLOCKED
  val isPriorDelayed = monthClass == ExpenseMonthClassification.PRIOR_MONTH_DELAYED
  val isOutOfCycle = isFutureBlocked || isPriorDelayed
  val canSave = !isFutureBlocked &&
    (parsedAmount > 0.0 || vendor.isNotBlank() || description.isNotBlank()) &&
    (hasReceipt || swornConfirmed)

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
          border = if (isOutOfCycle) BorderStroke(1.5.dp, MaterialTheme.colorScheme.error) else null,
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("expense_item_date_button"),
        ) {
          Icon(
            imageVector = Icons.Rounded.CalendarMonth,
            contentDescription = null,
            tint = if (isOutOfCycle) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            text = "Fecha: ${formatIsoDateToDashDdMmYyyy(dateIso)}" + when {
              isFutureBlocked -> " (Mes posterior bloqueado)"
              isPriorDelayed -> " (Mes anterior · atraso)"
              else -> ""
            },
            color = if (isOutOfCycle) MaterialTheme.colorScheme.error else Color.Unspecified,
          )
        }

        if (isFutureBlocked) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "Fecha bloqueada: no puedes rendir boletas de meses posteriores al mes seleccionado (${formatIsoDateToDashDdMmYyyy(periodFrom)} al ${formatIsoDateToDashDdMmYyyy(periodTo)}).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
              )
            }
          }
        } else if (isPriorDelayed) {
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = Color(0xFFFEF3C7),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.error,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "Boleta de mes anterior (atraso): permitida, pero se marcará en rojo con * en la planilla PDF.",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF991B1B),
              )
            }
          }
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
            supportingText = { Text("Se registra en la planilla oficial PDF ADM-FO-04") },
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
            if (parsedAmount > 0.0) Text("Formato PDF: ${formatClpCurrency(parsedAmount)}")
          },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_item_amount_input"),
        )

        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (hasReceipt) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
          } else {
            Color(0xFFFEF3C7)
          },
          border = if (!hasReceipt) BorderStroke(1.dp, Color(0xFFD97706)) else null,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "¿Con boleta / factura tributaria?",
                  style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                )
                Text(
                  text = if (hasReceipt) {
                    "Sí · con boleta o factura electrónica"
                  } else {
                    "No (Sin boleta) · Requiere Declaración Jurada para Contabilidad"
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = if (hasReceipt) MaterialTheme.colorScheme.onSurfaceVariant else Color(0xFF92400E),
                )
              }
              Switch(
                checked = hasReceipt,
                onCheckedChange = {
                  hasReceipt = it
                  if (it) swornConfirmed = false
                },
                modifier = Modifier.testTag("expense_item_receipt_switch"),
              )
            }
            if (!hasReceipt) {
              HorizontalDivider(modifier = Modifier.padding(vertical = 6.dp), color = Color(0xFFF59E0B).copy(alpha = 0.4f))
              Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth(),
              ) {
                Checkbox(
                  checked = swornConfirmed,
                  onCheckedChange = { swornConfirmed = it },
                  modifier = Modifier.testTag("expense_item_dj_checkbox"),
                )
                Text(
                  text = "Confirmo subir Declaración Jurada firmada como foto de respaldo (sujeta a aprobación de Contabilidad).",
                  style = MaterialTheme.typography.labelSmall,
                  color = Color(0xFF92400E),
                )
              }
            }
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
            isSwornDeclaration = !hasReceipt,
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
fun ExpensePdfReadyDialog(
  pdfFiles: List<GeneratedPdfFile>,
  report: ExpenseReport,
  hasEmbeddedSignature: Boolean,
  onDismiss: () -> Unit,
  onSavePdfToDevice: (GeneratedPdfFile) -> Unit,
  onShareAllPdfs: (List<GeneratedPdfFile>) -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Rounded.PictureAsPdf,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = "Paquete PDF ADM-FO-04 generado",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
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
              text = "${report.items.size} documento(s) · Total ${formatClpCurrency(report.computedTotal)}",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = if (hasEmbeddedSignature) {
                "Firma del trabajador incrustada en el PDF."
              } else {
                "Sin firma incrustada (espacio listo para firmar)."
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
        pdfFiles.forEachIndexed { idx, pdf ->
          Surface(
            shape = RoundedCornerShape(10.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = pdf.fileName,
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "${pdf.pageCount} pág(s) · ${String.format(Locale.US, "%.0f KB", pdf.sizeBytes / 1024.0)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              OutlinedButton(
                onClick = { onSavePdfToDevice(pdf) },
                modifier = Modifier
                  .height(48.dp)
                  .testTag("expense_pdf_save_device_button_$idx"),
              ) {
                Icon(Icons.Rounded.Download, contentDescription = "Guardar PDF", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Guardar")
              }
            }
          }
        }
        FilledTonalButton(
          onClick = { onShareAllPdfs(pdfFiles) },
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("expense_pdf_share_button"),
        ) {
          Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Compartir paquete PDF (${pdfFiles.size})")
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
  pdfFiles: List<File>,
  photoFiles: List<File> = emptyList(),
  hasEmbeddedSignature: Boolean,
  titleText: String = "Enviar rendición PDF automática",
  defaultToEmailOverride: String = "",
  stageTag: String = "",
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
  var toEmail by remember(settings, report, defaultToEmailOverride) {
    mutableStateOf(
      defaultToEmailOverride.ifBlank { settings.defaultRecipientEmail.ifBlank { report.sentToEmail } },
    )
  }
  var ccEmails by remember(settings) { mutableStateOf(settings.defaultCcEmails) }
  var subject by remember(report, settings, stageTag) {
    mutableStateOf(buildExpenseReportEmailSubject(report, settings.defaultSubjectPrefix, stageTag = stageTag))
  }
  var customMessage by remember(report) { mutableStateOf(buildExpenseReportEmailBody(report)) }

  val totalBytes = remember(pdfFiles, photoFiles) {
    pdfFiles.filter { it.exists() }.sumOf { it.length() } +
      photoFiles.filter { it.exists() }.sumOf { it.length() }
  }
  val usesStorage = remember(totalBytes) { shouldUseStorageFallback(totalBytes) }
  val totalMbLabel = remember(totalBytes) {
    String.format(Locale.US, "%.1f MB", totalBytes / (1024.0 * 1024.0))
  }
  val canSend = toEmail.trim().contains("@") && pdfFiles.isNotEmpty() && !isBusy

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
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = "Adjuntos PDF oficiales (${pdfFiles.size}):",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            pdfFiles.forEach { pdf ->
              Text(
                text = "• ${pdf.name}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
            }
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
              "Se enviará directo en PDF sin salir de la app, con copia automática (CC) a $workerCopyEmail."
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
          label = { Text("Para (Destinatario)") },
          placeholder = { Text("contabilidad@core-tec.cl") },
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
          label = { Text("CC automático al remitente") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_email_worker_cc_input"),
        )

        OutlinedTextField(
          value = ccEmails,
          onValueChange = { ccEmails = it.take(240) },
          label = { Text("CC adicionales (opcional)") },
          placeholder = { Text("finanzas@empresa.cl") },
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
        Text(if (isOnline) "Enviar PDFs" else "Guardar y encolar")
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
    ownerHeadEmail: String,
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
  var ownerHeadEmail by remember(currentSettings) { mutableStateOf(currentSettings.ownerHeadEmail) }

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
        text = "Configuración ADM-PR-02",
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
          text = "Configuración exclusiva Administrativo Platinum. Define correos destino, visibilidad de campos y los responsables de Finanzas, Contabilidad y Jefatura Superior (Sección 5).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = recipient,
          onValueChange = { recipient = it.take(160) },
          label = { Text("Correo destino por defecto") },
          placeholder = { Text("contabilidad@core-tec.cl") },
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
                  "Visible al ingresar documentos y en la planilla PDF ADM-FO-04."
                } else {
                  "Oculto en el formulario móvil para agilizar carga."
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
          text = "Responsables ADM-PR-02 · Finanzas, Contabilidad y Sección 5",
          style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.primary,
        )
        OutlinedTextField(
          value = financeHeadEmail,
          onValueChange = { financeHeadEmail = it.take(160) },
          label = { Text("Correo Jefa de Finanzas") },
          placeholder = { Text("eyubith.solano@core-tec.cl") },
          supportingText = {
            Text("Aprueba Etapa 6-7 de rendiciones (descuento de billetera y liquidación) y anticipos.")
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
            Text("Estampa la 3ra firma en Anticipos/Rendiciones y realiza el archivo mensual Etapa 8.")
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
        OutlinedTextField(
          value = ownerHeadEmail,
          onValueChange = { ownerHeadEmail = it.take(160) },
          label = { Text("Correo Jefe / Dueño (Sección 5)") },
          placeholder = { Text("dueno@core-tec.cl") },
          supportingText = {
            Text("Autoriza rendiciones y anticipos de Operaciones, Finanzas y Contabilidad.")
          },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("platinum_expense_owner_head_input"),
        )
        if (adminCandidates.isNotEmpty()) {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            adminCandidates.take(6).forEach { wp ->
              val sel = ownerHeadEmail.trim().equals(wp.normalizedEmail, ignoreCase = true)
              FilterChip(
                selected = sel,
                onClick = { ownerHeadEmail = wp.normalizedEmail },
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
            financeHeadEmail.trim().lowercase(Locale.ROOT),
            accountingHeadEmail.trim().lowercase(Locale.ROOT),
            ownerHeadEmail.trim().lowercase(Locale.ROOT),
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
  pdfFile: File,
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
              text = "Adjunto PDF ADM-FO-06: ${pdfFile.name}",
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

        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "ADM-PR-02 Etapa 2: Tu V°B° autoriza la rendición y la deriva a revisión documental de Contabilidad (no descuenta la billetera aún).",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(10.dp),
          )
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
                val monthClass = classifyExpenseItemMonth(it.date, request.periodFrom, request.periodTo)
                val isDelayed = monthClass == ExpenseMonthClassification.PRIOR_MONTH_DELAYED
                val isBlockedFuture = monthClass == ExpenseMonthClassification.FUTURE_MONTH_BLOCKED
                val sworn = it.effectiveSwornDeclaration
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  Column(
                    modifier = Modifier
                      .weight(1f)
                      .padding(end = 6.dp),
                  ) {
                    Text(
                      text = "#${idx + 1}${if (isDelayed) " *" else ""} ${it.vendor.ifBlank { it.resolvedCategory.label }}",
                      style = MaterialTheme.typography.bodySmall,
                    )
                    if (isDelayed || isBlockedFuture || sworn) {
                      val note = listOfNotNull(
                        if (isDelayed) "Boleta mes anterior (atraso · ${formatIsoDateToDashDdMmYyyy(it.date)})" else null,
                        if (isBlockedFuture) "Mes posterior (${formatIsoDateToDashDdMmYyyy(it.date)})" else null,
                        if (sworn) "Sin boleta · Declaración Jurada" else null,
                      ).joinToString(" · ")
                      Text(
                        text = note,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (isDelayed || isBlockedFuture) MaterialTheme.colorScheme.error else Color(0xFFB45309),
                      )
                    }
                  }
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
