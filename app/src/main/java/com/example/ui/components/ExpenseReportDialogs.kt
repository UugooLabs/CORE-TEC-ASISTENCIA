package com.example.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.MarkEmailRead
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
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseAuthorizationStatus
import com.example.model.ExpenseCategory
import com.example.model.ExpenseDocumentType
import com.example.model.ExpenseReport
import com.example.model.ExpenseReportItem
import com.example.model.WorkspaceExpenseSettings
import com.example.model.buildExpenseReportEmailBody
import com.example.model.buildExpenseReportEmailSubject
import com.example.model.currentTodayDateKey
import com.example.model.formatClpCurrency
import com.example.model.formatIsoDateToDashDdMmYyyy
import java.io.File
import java.util.UUID
import kotlin.math.roundToLong

const val PACKAGE_GMAIL = "com.google.android.gm"
const val PACKAGE_OUTLOOK = "com.microsoft.office.outlook"

fun parseClpInputAmount(raw: String): Double {
  val cleaned = raw.trim()
    .replace("$", "")
    .replace(" ", "")
    .replace(".", "")
    .replace(",", "")
  return cleaned.toDoubleOrNull()?.coerceIn(0.0, 1_000_000_000.0) ?: 0.0
}

private fun launchEmailWithAttachments(
  context: Context,
  excelFile: File,
  photoFiles: List<File>,
  toEmail: String,
  ccEmails: String,
  subject: String,
  body: String,
  targetPackage: String?,
): Boolean {
  return try {
    val allFiles = buildList {
      add(excelFile)
      photoFiles.filter { it.exists() && it.length() > 0L }.forEach(::add)
    }
    val authority = "${context.packageName}.fileprovider"
    val uriList = ArrayList<Uri>(allFiles.size)
    allFiles.forEach { file ->
      uriList.add(FileProvider.getUriForFile(context, authority, file))
    }

    val toArray = toEmail
      .split(",", ";")
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .toTypedArray()
    val ccArray = ccEmails
      .split(",", ";")
      .map { it.trim() }
      .filter { it.isNotBlank() }
      .toTypedArray()

    // Use ACTION_SEND_MULTIPLE + */* + ClipData + explicit grantUriPermission so Gmail, Outlook,
    // and any mail app reliably receive the Excel workbook and every stamped receipt photo.
    val baseIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
      type = "*/*"
      putParcelableArrayListExtra(Intent.EXTRA_STREAM, uriList)
      if (toArray.isNotEmpty()) putExtra(Intent.EXTRA_EMAIL, toArray)
      if (ccArray.isNotEmpty()) putExtra(Intent.EXTRA_CC, ccArray)
      putExtra(Intent.EXTRA_SUBJECT, subject)
      putExtra(Intent.EXTRA_TEXT, body)
      if (uriList.isNotEmpty()) {
        val clip = ClipData.newUri(context.contentResolver, allFiles.first().name, uriList.first())
        for (i in 1 until uriList.size) {
          clip.addItem(ClipData.Item(uriList[i]))
        }
        clipData = clip
      }
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    fun grantUrisToResolvedHandlers(intent: Intent, explicitPkg: String?) {
      if (!explicitPkg.isNullOrBlank()) {
        uriList.forEach { u ->
          runCatching {
            context.grantUriPermission(explicitPkg, u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        }
      }
      val resolved = runCatching {
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
      }.getOrDefault(emptyList())
      resolved.forEach { info ->
        val pkg = info.activityInfo?.packageName ?: return@forEach
        uriList.forEach { u ->
          runCatching {
            context.grantUriPermission(pkg, u, Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
        }
      }
    }

    if (!targetPackage.isNullOrBlank()) {
      val targeted = Intent(baseIntent).apply { setPackage(targetPackage) }
      grantUrisToResolvedHandlers(targeted, targetPackage)
      try {
        context.startActivity(targeted)
        true
      } catch (_: ActivityNotFoundException) {
        val appLabel = when (targetPackage) {
          PACKAGE_GMAIL -> "Gmail"
          PACKAGE_OUTLOOK -> "Outlook"
          else -> "la app seleccionada"
        }
        Toast.makeText(
          context,
          "$appLabel no está instalado. Elige otra app de correo.",
          Toast.LENGTH_SHORT,
        ).show()
        grantUrisToResolvedHandlers(baseIntent, null)
        context.startActivity(Intent.createChooser(baseIntent, "Enviar rendición por correo"))
        true
      }
    } else {
      grantUrisToResolvedHandlers(baseIntent, null)
      context.startActivity(Intent.createChooser(baseIntent, "Enviar rendición por correo"))
      true
    }
  } catch (e: Exception) {
    Toast.makeText(
      context,
      "No se pudo abrir la app de correo: ${e.localizedMessage ?: "error"}",
      Toast.LENGTH_LONG,
    ).show()
    false
  }
}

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
fun ExpenseSendEmailDialog(
  report: ExpenseReport,
  settings: WorkspaceExpenseSettings,
  excelFile: File,
  photoFiles: List<File> = emptyList(),
  hasEmbeddedSignature: Boolean,
  onDismiss: () -> Unit,
  onEmailLaunched: (sentToEmail: String) -> Unit,
) {
  val context = LocalContext.current
  var toEmail by remember(settings, report) {
    mutableStateOf(
      settings.defaultRecipientEmail.ifBlank { report.sentToEmail },
    )
  }
  var ccEmails by remember(settings) { mutableStateOf(settings.defaultCcEmails) }
  var subject by remember(report, settings) {
    mutableStateOf(buildExpenseReportEmailSubject(report, settings.defaultSubjectPrefix))
  }
  var body by remember(report) { mutableStateOf(buildExpenseReportEmailBody(report)) }

  fun sendVia(pkg: String?) {
    val cleanTo = toEmail.trim()
    val launched = launchEmailWithAttachments(
      context = context,
      excelFile = excelFile,
      photoFiles = photoFiles,
      toEmail = cleanTo,
      ccEmails = ccEmails.trim(),
      subject = subject.trim(),
      body = body.trim(),
      targetPackage = pkg,
    )
    if (launched) {
      onEmailLaunched(cleanTo)
    }
  }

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
        text = "Enviar rendición por correo",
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
              text = "Adjunto: ${excelFile.name}" + if (photoFiles.isNotEmpty()) " + ${photoFiles.size} foto(s) de boleta" else "",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = "${report.items.size} doc(s) · ${formatClpCurrency(report.computedTotal)}" +
                if (hasEmbeddedSignature) " · Con firma" else " · Sin firma",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }

        OutlinedTextField(
          value = toEmail,
          onValueChange = { toEmail = it.take(160) },
          label = { Text("Para (correo destino)") },
          placeholder = { Text("contabilidad@empresa.cl") },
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
          value = ccEmails,
          onValueChange = { ccEmails = it.take(240) },
          label = { Text("CC (opcional)") },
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
          value = body,
          onValueChange = { body = it.take(1500) },
          label = { Text("Mensaje") },
          minLines = 3,
          maxLines = 5,
          modifier = Modifier.fillMaxWidth(),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Button(
            onClick = { sendVia(PACKAGE_GMAIL) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("expense_send_gmail_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Enviar con Gmail")
          }
          FilledTonalButton(
            onClick = { sendVia(PACKAGE_OUTLOOK) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("expense_send_outlook_button"),
          ) {
            Icon(Icons.Rounded.Email, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Enviar con Outlook")
          }
          OutlinedButton(
            onClick = { sendVia(null) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("expense_send_other_mail_button"),
          ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Otra app de correo")
          }
        }
      }
    },
    confirmButton = {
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
fun PlatinumExpenseSettingsDialog(
  currentSettings: WorkspaceExpenseSettings,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSave: (defaultRecipient: String, defaultCc: String, subjectPrefix: String, showDocNumberInForm: Boolean) -> Unit,
) {
  var recipient by remember(currentSettings) { mutableStateOf(currentSettings.defaultRecipientEmail) }
  var cc by remember(currentSettings) { mutableStateOf(currentSettings.defaultCcEmails) }
  var subjectPrefix by remember(currentSettings) {
    mutableStateOf(currentSettings.defaultSubjectPrefix.ifBlank { "Rendición de Gastos" })
  }
  var showDocNumberInForm by remember(currentSettings) { mutableStateOf(currentSettings.showDocNumberInForm) }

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
          text = "Configuración exclusiva Administrativo Platinum. El correo destino y la visibilidad de campos se aplican a todos los usuarios.",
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
        onClick = { onSave(recipient.trim(), cc.trim(), subjectPrefix.trim(), showDocNumberInForm) },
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
