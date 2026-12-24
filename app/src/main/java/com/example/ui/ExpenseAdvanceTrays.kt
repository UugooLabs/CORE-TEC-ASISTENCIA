package com.example.ui

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.export.ExpensePhotoHelper
import com.example.model.EmailDispatchDisplay
import com.example.model.EmailDispatchStatus
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAdvanceStatus
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseAuthorizationStatus
import com.example.model.ExpenseMonthClassification
import com.example.model.classifyExpenseItemMonth
import com.example.model.currentTodayDateKey
import com.example.model.formatClpCurrency
import com.example.model.formatIsoDateToDashDdMmYyyy
import com.example.ui.components.EmailDispatchStatusBar
import com.example.ui.components.ManualDateMillisPickerDialog
import com.example.ui.components.SignaturePadDialog
import com.example.ui.components.decodeSignatureDataUrlToImageBitmap
import com.example.ui.components.formatUtcMillisToIsoDateKey
import com.example.ui.components.isoDateKeyToUtcMillis
import com.example.ui.components.parseClpInputAmount
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RendicionLifecycleChips(
  authorization: ExpenseAuthorizationRequest,
  modifier: Modifier = Modifier,
) {
  val chips = buildList {
    val supSt = authorization.resolvedStatus
    add(
      Triple(
        "Sup: ${supSt.label}",
        when (supSt) {
          ExpenseAuthorizationStatus.APROBADA -> Color(0xFFD1FAE5)
          ExpenseAuthorizationStatus.RECHAZADA -> Color(0xFFFEE2E2)
          ExpenseAuthorizationStatus.OBSERVADA -> Color(0xFFFEF3C7)
          ExpenseAuthorizationStatus.PENDIENTE -> Color(0xFFE0E7FF)
        },
        when (supSt) {
          ExpenseAuthorizationStatus.APROBADA -> Color(0xFF065F46)
          ExpenseAuthorizationStatus.RECHAZADA -> Color(0xFF991B1B)
          ExpenseAuthorizationStatus.OBSERVADA -> Color(0xFF92400E)
          ExpenseAuthorizationStatus.PENDIENTE -> Color(0xFF1E40AF)
        },
      ),
    )

    val accUpper = authorization.accountingStatus.trim().uppercase(Locale.ROOT)
    if (supSt == ExpenseAuthorizationStatus.APROBADA || accUpper.isNotBlank() || authorization.rendicionNumber.isNotBlank()) {
      val (label, bg, fg) = when {
        authorization.isAccountingApproved -> Triple(
          "Contab: ${authorization.rendicionNumber.ifBlank { "Conforme" }}",
          Color(0xFFD1FAE5),
          Color(0xFF065F46),
        )
        accUpper.contains("OBSERV") -> Triple("Contab: Observada", Color(0xFFFEF3C7), Color(0xFF92400E))
        accUpper.contains("RECHAZ") -> Triple("Contab: Rechazada", Color(0xFFFEE2E2), Color(0xFF991B1B))
        else -> Triple("Contab: Pendiente", Color(0xFFE0E7FF), Color(0xFF1E40AF))
      }
      add(Triple(label, bg, fg))
    }

    val finUpper = authorization.financeStatus.trim().uppercase(Locale.ROOT)
    if (authorization.isAccountingApproved || finUpper.isNotBlank()) {
      val (label, bg, fg) = when {
        authorization.isFinanceApproved -> Triple("Finanzas: Aprobada", Color(0xFFD1FAE5), Color(0xFF065F46))
        finUpper.contains("OBSERV") -> Triple("Finanzas: Observada", Color(0xFFFEF3C7), Color(0xFF92400E))
        finUpper.contains("RECHAZ") -> Triple("Finanzas: Rechazada", Color(0xFFFEE2E2), Color(0xFF991B1B))
        else -> Triple("Finanzas: Pendiente", Color(0xFFE0E7FF), Color(0xFF1E40AF))
      }
      add(Triple(label, bg, fg))
    }

    if (authorization.isFinanceApproved && authorization.settlementType.isNotBlank()) {
      val setUpper = authorization.settlementType.trim().uppercase(Locale.ROOT)
      val retUpper = authorization.returnStatus.trim().uppercase(Locale.ROOT)
      val (label, bg, fg) = when (setUpper) {
        "REEMBOLSO" -> Triple("Reembolso", Color(0xFFDBEAFE), Color(0xFF1E40AF))
        "MANTENER_EN_BILLETERA" -> Triple("Saldo en billetera", Color(0xFFD1FAE5), Color(0xFF065F46))
        "DEVOLUCION" -> when (retUpper) {
          "DEVOLUCION_VALIDADA" -> Triple("Devolución validada", Color(0xFFD1FAE5), Color(0xFF065F46))
          "DEVOLUCION_ENVIADA" -> Triple("Devolución por validar", Color(0xFFFEF3C7), Color(0xFF92400E))
          else -> Triple("Devolución pendiente", Color(0xFFFEE2E2), Color(0xFF991B1B))
        }
        else -> Triple("Sin diferencia", Color(0xFFE5E7EB), Color(0xFF374151))
      }
      add(Triple(label, bg, fg))
    }

    if (authorization.accountingArchiveStatus.isNotBlank()) {
      val closed = authorization.isArchivedClosed
      add(
        Triple(
          if (closed) "Archivada (Et. 8)" else "Por archivar (Et. 8)",
          if (closed) Color(0xFFD1FAE5) else Color(0xFFE0E7FF),
          if (closed) Color(0xFF065F46) else Color(0xFF1E40AF),
        ),
      )
    }
  }

  FlowRow(
    modifier = modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalArrangement = Arrangement.spacedBy(4.dp),
  ) {
    chips.forEach { (text, bg, fg) ->
      Surface(shape = RoundedCornerShape(999.dp), color = bg) {
        Text(
          text = text,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = fg,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

@Composable
fun SupervisorAdvanceTrayCard(
  advance: ExpenseAdvanceRequest,
  dispatchDisplay: EmailDispatchDisplay = EmailDispatchDisplay(),
  isMutating: Boolean,
  onReviewClick: (ExpenseAdvanceRequest) -> Unit,
  onSendEmailToFinance: (ExpenseAdvanceRequest) -> Unit,
  onRetryDispatch: () -> Unit = {},
  onExportPdf: (ExpenseAdvanceRequest) -> Unit,
  modifier: Modifier = Modifier,
) {
  val st = advance.resolvedStatus
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
    modifier = modifier
      .fillMaxWidth()
      .testTag("supervisor_advance_card_${advance.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = advance.requesterName.ifBlank { advance.requesterEmail },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${formatClpCurrency(advance.amount)} · ${advance.projectName.ifBlank { "Sin proyecto" }}",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
        }
        AdvanceStatusPill(st)
      }
      Text(
        text = "Motivo: ${advance.reason}",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      AdvanceStatusStepper(advance)
      EmailDispatchStatusBar(
        display = dispatchDisplay,
        onRetry = onRetryDispatch,
        testTagPrefix = "sup_advance_${advance.id}",
      )

      when (st) {
        ExpenseAdvanceStatus.PENDIENTE_SUPERVISOR -> {
          Button(
            onClick = { onReviewClick(advance) },
            enabled = !isMutating,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("sup_advance_review_btn_${advance.id}"),
          ) {
            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Revisar y firmar")
          }
        }
        ExpenseAdvanceStatus.APROBADA_SUPERVISOR_POR_ENVIAR -> {
          val isDispatchPending = dispatchDisplay.status == EmailDispatchStatus.ENVIANDO ||
            dispatchDisplay.status == EmailDispatchStatus.EN_COLA
          Text(
            text = "Ya cuenta con ambas firmas (Solicitante + Supervisor). Envíala automáticamente en PDF ADM-FO-06 a Finanzas.",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF92400E),
          )
          Button(
            onClick = { onSendEmailToFinance(advance) },
            enabled = !isMutating && !isDispatchPending,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("sup_advance_send_finance_btn_${advance.id}"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = when (dispatchDisplay.status) {
                EmailDispatchStatus.ENVIANDO -> "Enviando a Finanzas..."
                EmailDispatchStatus.EN_COLA -> "En cola (sin señal)"
                else -> "Enviar PDF a Finanzas"
              },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        else -> {
          OutlinedButton(
            onClick = { onExportPdf(advance) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
          ) {
            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Descargar PDF firmado")
          }
        }
      }
    }
  }
}

@Composable
fun FinanceTrayAdvanceCard(
  advance: ExpenseAdvanceRequest,
  dispatchDisplay: EmailDispatchDisplay = EmailDispatchDisplay(),
  isMutating: Boolean,
  onReviewClick: (ExpenseAdvanceRequest) -> Unit,
  onSendEmailToAccounting: (ExpenseAdvanceRequest) -> Unit,
  onRetryDispatch: () -> Unit = {},
  onExportPdf: (ExpenseAdvanceRequest) -> Unit,
  modifier: Modifier = Modifier,
) {
  val st = advance.resolvedStatus
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
    modifier = modifier
      .fillMaxWidth()
      .testTag("finance_advance_card_${advance.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = advance.requesterName.ifBlank { advance.requesterEmail },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${formatClpCurrency(advance.amount)} · ${advance.projectName.ifBlank { "Sin proyecto" }}",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "V°B° Supervisor: ${advance.approverName.ifBlank { advance.approverEmail }} (${formatIsoDateToDashDdMmYyyy(advance.supervisorResolvedDateIso)})",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        AdvanceStatusPill(st)
      }
      Text(
        text = "Motivo: ${advance.reason}",
        style = MaterialTheme.typography.bodySmall,
      )
      AdvanceStatusStepper(advance)
      EmailDispatchStatusBar(
        display = dispatchDisplay,
        onRetry = onRetryDispatch,
        testTagPrefix = "finance_advance_${advance.id}",
      )

      when (st) {
        ExpenseAdvanceStatus.ENVIADA_A_FINANZAS -> {
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = { onExportPdf(advance) },
              modifier = Modifier.height(48.dp),
            ) {
              Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("PDF")
            }
            Button(
              onClick = { onReviewClick(advance) },
              enabled = !isMutating,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("finance_advance_review_btn_${advance.id}"),
            ) {
              Icon(Icons.Rounded.AccountBalance, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Aprobar y depositar", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }
        }
        ExpenseAdvanceStatus.APROBADA_FINANZAS_POR_ENVIAR -> {
          val isDispatchPending = dispatchDisplay.status == EmailDispatchStatus.ENVIANDO ||
            dispatchDisplay.status == EmailDispatchStatus.EN_COLA
          Text(
            text = "Aprobado con depósito bancario y abonado en billetera. Envíalo en PDF ADM-FO-06 + comprobante a Contabilidad (para 3ra firma).",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF065F46),
          )
          Button(
            onClick = { onSendEmailToAccounting(advance) },
            enabled = !isMutating && !isDispatchPending,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("finance_advance_send_accounting_btn_${advance.id}"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              text = when (dispatchDisplay.status) {
                EmailDispatchStatus.ENVIANDO -> "Enviando a Contabilidad..."
                EmailDispatchStatus.EN_COLA -> "En cola (sin señal)"
                else -> "Enviar PDF a Contabilidad"
              },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        else -> {
          OutlinedButton(
            onClick = { onExportPdf(advance) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
          ) {
            Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Descargar PDF ADM-FO-06")
          }
        }
      }
    }
  }
}

@Composable
fun AccountingTrayAdvanceCard(
  advance: ExpenseAdvanceRequest,
  isMutating: Boolean,
  onReviewClick: (ExpenseAdvanceRequest) -> Unit,
  onExportPdf: (ExpenseAdvanceRequest) -> Unit,
  modifier: Modifier = Modifier,
) {
  val st = advance.resolvedStatus
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.4f)),
    modifier = modifier
      .fillMaxWidth()
      .testTag("accounting_advance_card_${advance.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = advance.requesterName.ifBlank { advance.requesterEmail },
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${formatClpCurrency(advance.amount)} · ${advance.projectName.ifBlank { "Sin proyecto" }}",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "Sup.: ${advance.approverName.ifBlank { advance.approverEmail }} · Fin.: ${advance.financeHeadName.ifBlank { advance.financeHeadEmail }}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        AdvanceStatusPill(st)
      }
      Text(
        text = "Motivo: ${advance.reason}",
        style = MaterialTheme.typography.bodySmall,
      )
      if (advance.hasTransferReceipt) {
        Text(
          text = "Comprobante transferencia adjunto" +
            (advance.transferDateIso.takeIf { it.isNotBlank() }?.let { " (${formatIsoDateToDashDdMmYyyy(it)})" } ?: ""),
          style = MaterialTheme.typography.labelSmall,
          color = Color(0xFF059669),
        )
      }
      AdvanceStatusStepper(advance)

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = { onExportPdf(advance) },
          modifier = Modifier.height(48.dp),
        ) {
          Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("PDF ADM-FO-06")
        }
        if (st == ExpenseAdvanceStatus.ENVIADA_A_CONTABILIDAD) {
          Button(
            onClick = { onReviewClick(advance) },
            enabled = !isMutating,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("accounting_advance_finalize_btn_${advance.id}"),
          ) {
            Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("3ra Firma Contabilidad")
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FinanceAdvanceDepositDialog(
  advance: ExpenseAdvanceRequest,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (
    approve: Boolean,
    transferReceiptDataUrl: String,
    transferDateIso: String,
    transferNote: String,
    comment: String,
  ) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var approveChoice by remember(advance.id) { mutableStateOf(true) }
  var transferReceiptDataUrl by remember(advance.id) { mutableStateOf(advance.transferReceiptDataUrl) }
  var transferDateIso by remember(advance.id) {
    mutableStateOf(advance.transferDateIso.ifBlank { currentTodayDateKey() })
  }
  var transferNote by remember(advance.id) { mutableStateOf(advance.transferNote) }
  var comment by remember(advance.id) { mutableStateOf("") }
  var showDatePicker by remember { mutableStateOf(false) }
  var isEncodingReceipt by remember { mutableStateOf(false) }

  val receiptBitmap = remember(transferReceiptDataUrl) {
    val bytes = ExpensePhotoHelper.decodeDataUrlImageBytes(transferReceiptDataUrl) ?: return@remember null
    runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
  }

  val pickReceiptLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      isEncodingReceipt = true
      scope.launch {
        val result = withContext(Dispatchers.IO) {
          ExpensePhotoHelper.encodeProofUriToDataUrl(context, uri)
        }
        isEncodingReceipt = false
        result.onSuccess { encoded ->
          transferReceiptDataUrl = encoded
        }.onFailure { err ->
          Toast.makeText(
            context,
            err.localizedMessage ?: "No se pudo comprimir el comprobante",
            Toast.LENGTH_LONG,
          ).show()
        }
      }
    }
  }

  val canSubmit = !isSaving && !isEncodingReceipt && if (approveChoice) {
    transferReceiptDataUrl.isNotBlank() && transferDateIso.isNotBlank()
  } else {
    comment.trim().isNotBlank()
  }

  if (showDatePicker) {
    ManualDateMillisPickerDialog(
      title = "Fecha del depósito",
      initialUtcMillis = isoDateKeyToUtcMillis(transferDateIso),
      onDismiss = { showDatePicker = false },
      onConfirmUtcMillis = { millis ->
        transferDateIso = formatUtcMillisToIsoDateKey(millis)
        showDatePicker = false
      },
    )
  }

  AlertDialog(
    onDismissRequest = { if (!isSaving) onDismiss() },
    icon = {
      Icon(
        imageVector = Icons.Rounded.AccountBalance,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = "Finanzas · Aprobar y depositar anticipo",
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
              text = advance.requesterName.ifBlank { advance.requesterEmail },
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = "Monto: ${formatClpCurrency(advance.amount)} · Proyecto: ${advance.projectName.ifBlank { "—" }}",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "Motivo: ${advance.reason}",
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(10.dp),
          color = Color(0xFFDBEAFE),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "Al aprobar y adjuntar el comprobante bancario, el anticipo se abona de inmediato en la Billetera del trabajador y pasa a Contabilidad para la 3ra firma (Finanzas no firma).",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF1E40AF),
            modifier = Modifier.padding(10.dp),
          )
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FilterChip(
            selected = approveChoice,
            onClick = { approveChoice = true },
            label = { Text("Aprobar y subir depósito") },
            modifier = Modifier.testTag("fin_advance_approve_chip"),
          )
          FilterChip(
            selected = !approveChoice,
            onClick = { approveChoice = false },
            label = { Text("Rechazar solicitud") },
            modifier = Modifier.testTag("fin_advance_reject_chip"),
          )
        }

        if (approveChoice) {
          Text(
            text = "Comprobante bancario de depósito (obligatorio para abonar billetera)",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          if (receiptBitmap != null) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
              modifier = Modifier
                .fillMaxWidth()
                .height(140.dp),
            ) {
              Image(
                bitmap = receiptBitmap,
                contentDescription = "Comprobante de depósito bancario",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                  .fillMaxSize()
                  .padding(6.dp),
              )
            }
          }
          FilledTonalButton(
            onClick = {
              pickReceiptLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
              )
            },
            enabled = !isEncodingReceipt && !isSaving,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("fin_advance_pick_receipt_btn"),
          ) {
            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              when {
                isEncodingReceipt -> "Comprimiendo comprobante..."
                transferReceiptDataUrl.isNotBlank() -> "Cambiar comprobante"
                else -> "Subir comprobante depósito"
              },
            )
          }

          OutlinedButton(
            onClick = { showDatePicker = true },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("fin_advance_transfer_date_btn"),
          ) {
            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Fecha depósito: ${formatIsoDateToDashDdMmYyyy(transferDateIso)}")
          }

          OutlinedTextField(
            value = transferNote,
            onValueChange = { transferNote = it.take(200) },
            label = { Text("N° operación / referencia bancaria (opcional)") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("fin_advance_transfer_note_input"),
          )
        }

        OutlinedTextField(
          value = comment,
          onValueChange = { comment = it.take(300) },
          label = { Text(if (approveChoice) "Comentario Finanzas (opcional)" else "Motivo del rechazo (obligatorio)") },
          minLines = 2,
          maxLines = 3,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("fin_advance_comment_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSubmit(
            approveChoice,
            transferReceiptDataUrl,
            transferDateIso,
            transferNote.trim(),
            comment.trim(),
          )
        },
        enabled = canSubmit,
        colors = if (!approveChoice) {
          ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        } else {
          ButtonDefaults.buttonColors()
        },
        modifier = Modifier
          .height(48.dp)
          .testTag("fin_advance_submit_btn"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (approveChoice) "Aprobar y acreditar" else "Confirmar rechazo")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isSaving,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountingAdvanceSignatureDialog(
  advance: ExpenseAdvanceRequest,
  savedSignatureDataUrl: String,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (
    approve: Boolean,
    accountingSignatureDataUrl: String,
    comment: String,
  ) -> Unit,
) {
  var approveChoice by remember(advance.id) { mutableStateOf(true) }
  var signatureDataUrl by remember(advance.id, savedSignatureDataUrl) {
    mutableStateOf(advance.accountingSignatureDataUrl.ifBlank { savedSignatureDataUrl })
  }
  var comment by remember(advance.id) { mutableStateOf("") }
  var showSignaturePad by remember { mutableStateOf(false) }

  val sigBitmap = remember(signatureDataUrl) { decodeSignatureDataUrlToImageBitmap(signatureDataUrl) }
  val receiptBitmap = remember(advance.transferReceiptDataUrl) {
    val bytes = ExpensePhotoHelper.decodeDataUrlImageBytes(advance.transferReceiptDataUrl) ?: return@remember null
    runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
  }

  val canSubmit = !isSaving && if (approveChoice) {
    sigBitmap != null
  } else {
    comment.trim().isNotBlank()
  }

  if (showSignaturePad) {
    SignaturePadDialog(
      titleText = "3ra Firma · Contabilidad (ADM-FO-06)",
      subtitleText = "Estampa la 3ra firma de Contabilidad para cerrar y archivar este anticipo.",
      confirmButtonText = "Usar firma",
      onDismiss = { showSignaturePad = false },
      onSaveSignature = { newSig ->
        signatureDataUrl = newSig
        showSignaturePad = false
      },
    )
  }

  AlertDialog(
    onDismissRequest = { if (!isSaving) onDismiss() },
    icon = {
      Icon(
        imageVector = Icons.Rounded.VerifiedUser,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = "Contabilidad · 3ra Firma Anticipo",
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
              text = advance.requesterName.ifBlank { advance.requesterEmail },
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = "Monto abonado: ${formatClpCurrency(advance.amount)} · Proyecto: ${advance.projectName.ifBlank { "—" }}",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "Motivo: ${advance.reason}",
              style = MaterialTheme.typography.bodySmall,
            )
            if (advance.transferDateIso.isNotBlank() || advance.transferNote.isNotBlank()) {
              Text(
                text = listOfNotNull(
                  advance.transferDateIso.takeIf { it.isNotBlank() }?.let { "Depósito: ${formatIsoDateToDashDdMmYyyy(it)}" },
                  advance.transferNote.takeIf { it.isNotBlank() }?.let { "Ref: $it" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF065F46),
              )
            }
          }
        }

        if (receiptBitmap != null) {
          Text(
            text = "Comprobante bancario adjunto por Finanzas",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          Surface(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
              .fillMaxWidth()
              .height(130.dp),
          ) {
            Image(
              bitmap = receiptBitmap,
              contentDescription = "Comprobante de depósito bancario",
              contentScale = ContentScale.Fit,
              modifier = Modifier
                .fillMaxSize()
                .padding(6.dp),
            )
          }
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FilterChip(
            selected = approveChoice,
            onClick = { approveChoice = true },
            label = { Text("3ra Firma y cerrar") },
            modifier = Modifier.testTag("acc_advance_approve_chip"),
          )
          FilterChip(
            selected = !approveChoice,
            onClick = { approveChoice = false },
            label = { Text("Rechazar") },
            modifier = Modifier.testTag("acc_advance_reject_chip"),
          )
        }

        if (approveChoice) {
          Text(
            text = "Firma Jefatura de Contabilidad (3ra firma obligatoria)",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          Surface(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            color = Color.White,
            modifier = Modifier
              .fillMaxWidth()
              .height(82.dp),
          ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              if (sigBitmap != null) {
                Image(
                  bitmap = sigBitmap,
                  contentDescription = "3ra firma Contabilidad",
                  contentScale = ContentScale.Fit,
                  modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                )
              } else {
                Text(
                  text = "Falta 3ra firma de Contabilidad",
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
              .testTag("acc_advance_draw_sig_btn"),
          ) {
            Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (sigBitmap == null) "Dibujar 3ra firma" else "Cambiar firma")
          }
        }

        OutlinedTextField(
          value = comment,
          onValueChange = { comment = it.take(300) },
          label = { Text(if (approveChoice) "Comentario Contabilidad (opcional)" else "Motivo del rechazo (obligatorio)") },
          minLines = 2,
          maxLines = 3,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("acc_advance_comment_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onSubmit(approveChoice, signatureDataUrl, comment.trim()) },
        enabled = canSubmit,
        colors = if (!approveChoice) {
          ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        } else {
          ButtonDefaults.buttonColors()
        },
        modifier = Modifier
          .height(48.dp)
          .testTag("acc_advance_submit_btn"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (approveChoice) "Firmar y cerrar" else "Confirmar rechazo")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isSaving,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}

@Composable
fun AccountingTrayRendicionCard(
  authorization: ExpenseAuthorizationRequest,
  isMutating: Boolean,
  onReviewClick: (ExpenseAuthorizationRequest) -> Unit,
  onExportPdf: (ExpenseAuthorizationRequest) -> Unit,
  modifier: Modifier = Modifier,
) {
  val accUpper = authorization.accountingStatus.trim().uppercase(Locale.ROOT)
  val isDone = authorization.isAccountingApproved
  val isRejected = accUpper == "RECHAZADA_CONTABILIDAD" || accUpper == "RECHAZADA"
  val isObserved = accUpper == "OBSERVADA_CONTABILIDAD" || accUpper == "OBSERVADA"
  val (pillLabel, pillBg, pillFg) = when {
    isDone -> Triple(
      "N° ${authorization.rendicionNumber.ifBlank { "Conforme" }}",
      Color(0xFFD1FAE5),
      Color(0xFF065F46),
    )
    isRejected -> Triple(
      "Rechazada",
      MaterialTheme.colorScheme.errorContainer,
      MaterialTheme.colorScheme.onErrorContainer,
    )
    isObserved -> Triple(
      "Observada",
      Color(0xFFFEF3C7),
      Color(0xFF92400E),
    )
    else -> Triple(
      "Etapa 5 · 3ra Firma",
      MaterialTheme.colorScheme.secondaryContainer,
      MaterialTheme.colorScheme.onSecondaryContainer,
    )
  }

  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      1.dp,
      if (isDone) MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
      else MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f),
    ),
    modifier = modifier
      .fillMaxWidth()
      .testTag("accounting_rendicion_card_${authorization.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = listOf(
              authorization.rendicionNumber.takeIf { it.isNotBlank() },
              authorization.requesterName.ifBlank { authorization.requesterEmail },
            ).filterNotNull().joinToString(" · "),
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${formatClpCurrency(authorization.totalAmount)} · ${authorization.projectName.ifBlank { "Sin proyecto" }}",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "${authorization.itemCount} doc(s) · V°B° Sup.: ${authorization.approverName.ifBlank { authorization.approverEmail }} (${formatIsoDateToDashDdMmYyyy(authorization.resolvedDateIso)})",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Surface(shape = RoundedCornerShape(999.dp), color = pillBg) {
          Text(
            text = pillLabel,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = pillFg,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      RendicionLifecycleChips(authorization)

      val djCount = authorization.items.count { it.effectiveSwornDeclaration }
      if (djCount > 0) {
        Text(
          text = "Incluye $djCount gasto(s) sin boleta con Declaración Jurada para revisión",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = Color(0xFFB45309),
        )
      }

      if (authorization.accountingComment.isNotBlank()) {
        Text(
          text = "Obs. Contabilidad: ${authorization.accountingComment}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = { onExportPdf(authorization) },
          modifier = Modifier.height(48.dp),
        ) {
          Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("PDFs")
        }
        if (!isDone) {
          Button(
            onClick = { onReviewClick(authorization) },
            enabled = !isMutating,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("accounting_rendicion_finalize_btn_${authorization.id}"),
          ) {
            Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Revisar / 3ra Firma", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
      if (isDone) {
        Text(
          text = "Conforme Contabilidad · 3ra firma estampada (${authorization.accountingHeadName.ifBlank { authorization.accountingHeadEmail.ifBlank { "Contabilidad" } }}) · Pasa a Finanzas (Etapa 6)",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountingRendicionReviewDialog(
  authorization: ExpenseAuthorizationRequest,
  savedSignatureDataUrl: String,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (approve: Boolean, rejectMode: String, accountingSignatureDataUrl: String, comment: String) -> Unit,
) {
  var selectedMode by remember(authorization.id) { mutableStateOf("APROBADA") }
  var signatureDataUrl by remember(authorization.id, savedSignatureDataUrl) {
    mutableStateOf(authorization.accountingSignatureDataUrl.ifBlank { savedSignatureDataUrl })
  }
  var comment by remember(authorization.id) { mutableStateOf(authorization.accountingComment) }
  var showSignaturePad by remember { mutableStateOf(false) }

  val isApprove = selectedMode == "APROBADA"
  val sigBitmap = remember(signatureDataUrl) { decodeSignatureDataUrlToImageBitmap(signatureDataUrl) }
  val canSubmit = !isSaving && if (isApprove) {
    sigBitmap != null
  } else {
    comment.trim().isNotBlank()
  }

  if (showSignaturePad) {
    SignaturePadDialog(
      titleText = "3ra Firma · Contabilidad (ADM-FO-04)",
      subtitleText = "Esta 3ra firma confirma la revisión documental de Contabilidad antes de pasar a Finanzas.",
      confirmButtonText = "Usar firma",
      onDismiss = { showSignaturePad = false },
      onSaveSignature = { newSig ->
        signatureDataUrl = newSig
        showSignaturePad = false
      },
    )
  }

  AlertDialog(
    onDismissRequest = { if (!isSaving) onDismiss() },
    title = {
      Text(
        text = "Contabilidad · 3ra Firma (Etapa 5)",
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
          color = MaterialTheme.colorScheme.surfaceVariant,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Text(
              text = listOf(
                authorization.rendicionNumber.takeIf { it.isNotBlank() },
                authorization.requesterName.ifBlank { authorization.requesterEmail },
              ).filterNotNull().joinToString(" · "),
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = "${formatClpCurrency(authorization.totalAmount)} · ${authorization.itemCount} doc(s)",
              style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = authorization.projectName.ifBlank { "General" },
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }

        if (authorization.items.isNotEmpty()) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              Text(
                text = "Documentos y Declaraciones Juradas (${authorization.items.size})",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              )
              authorization.items.take(10).forEachIndexed { idx, it ->
                val monthClass = classifyExpenseItemMonth(it.date, authorization.periodFrom, authorization.periodTo)
                val isDelayed = monthClass == ExpenseMonthClassification.PRIOR_MONTH_DELAYED
                val isBlockedFuture = monthClass == ExpenseMonthClassification.FUTURE_MONTH_BLOCKED
                val sworn = it.effectiveSwornDeclaration
                Row(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f).padding(end = 6.dp)) {
                    Text(
                      text = "#${idx + 1}${if (isDelayed) " *" else ""} ${it.vendor.ifBlank { it.resolvedCategory.label }}",
                      style = MaterialTheme.typography.bodySmall,
                    )
                    if (isDelayed || isBlockedFuture || sworn) {
                      val note = listOfNotNull(
                        if (isDelayed) "Mes anterior (atraso · ${formatIsoDateToDashDdMmYyyy(it.date)})" else null,
                        if (isBlockedFuture) "Mes posterior (${formatIsoDateToDashDdMmYyyy(it.date)})" else null,
                        if (sworn) "Sin boleta · Decl. Jurada" else null,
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
              }
            }
          }
        }

        Text(
          text = "Al dar Conforme y estampar la 3ra firma de Contabilidad, la rendición pasa a revisión y liquidación final de Finanzas (Etapa 6).",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilterChip(
            selected = selectedMode == "APROBADA",
            onClick = { selectedMode = "APROBADA" },
            label = { Text("Conforme (3ra Firma)") },
            modifier = Modifier.testTag("acc_rend_mode_approve"),
          )
          FilterChip(
            selected = selectedMode == "OBSERVADA",
            onClick = { selectedMode = "OBSERVADA" },
            label = { Text("Observada") },
            modifier = Modifier.testTag("acc_rend_mode_observe"),
          )
          FilterChip(
            selected = selectedMode == "RECHAZADA",
            onClick = { selectedMode = "RECHAZADA" },
            label = { Text("Rechazada") },
            modifier = Modifier.testTag("acc_rend_mode_reject"),
          )
        }

        if (isApprove) {
          Text(
            text = "Firma Jefatura de Contabilidad (3ra firma obligatoria)",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          Surface(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            color = Color.White,
            modifier = Modifier
              .fillMaxWidth()
              .height(78.dp),
          ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              if (sigBitmap != null) {
                Image(
                  bitmap = sigBitmap,
                  contentDescription = "3ra firma Contabilidad",
                  contentScale = ContentScale.Fit,
                  modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                )
              } else {
                Text(
                  text = "Falta 3ra firma de Contabilidad",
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
              .testTag("acc_rend_draw_sig_btn"),
          ) {
            Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (sigBitmap == null) "Dibujar 3ra firma" else "Cambiar firma")
          }
        }

        OutlinedTextField(
          value = comment,
          onValueChange = { comment = it.take(300) },
          label = { Text(if (isApprove) "Comentario (opcional)" else "Motivo (obligatorio)") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("acc_rend_comment_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSubmit(
            isApprove,
            if (selectedMode == "OBSERVADA") "OBSERVADA" else "RECHAZADA",
            signatureDataUrl,
            comment.trim(),
          )
        },
        enabled = canSubmit,
        modifier = Modifier
          .height(48.dp)
          .testTag("acc_rend_confirm_button"),
      ) {
        Text(
          when (selectedMode) {
            "APROBADA" -> "Conforme y firmar"
            "OBSERVADA" -> "Marcar observada"
            else -> "Rechazar"
          },
        )
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isSaving,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}

@Composable
fun AccountingArchiveRendicionCard(
  authorization: ExpenseAuthorizationRequest,
  isMutating: Boolean,
  onArchiveClick: (ExpenseAuthorizationRequest) -> Unit,
  onExportPdf: (ExpenseAuthorizationRequest) -> Unit,
  modifier: Modifier = Modifier,
) {
  val isClosed = authorization.isArchivedClosed
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      1.dp,
      if (isClosed) Color(0xFF10B981).copy(alpha = 0.55f)
      else MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
    ),
    modifier = modifier
      .fillMaxWidth()
      .testTag("accounting_archive_card_${authorization.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "${authorization.rendicionNumber.ifBlank { "Rendición" }} · ${authorization.requesterName.ifBlank { authorization.requesterEmail }}",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "${formatClpCurrency(authorization.totalAmount)} · ${authorization.projectName.ifBlank { "Sin proyecto" }}",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
        }
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = if (isClosed) Color(0xFFD1FAE5) else Color(0xFFE0E7FF),
        ) {
          Text(
            text = if (isClosed) "Archivada" else "Por archivar",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = if (isClosed) Color(0xFF065F46) else Color(0xFF1E40AF),
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      RendicionLifecycleChips(authorization)

      if (authorization.settlementType.isNotBlank()) {
        val setSummary = when (authorization.settlementType.uppercase(Locale.ROOT)) {
          "REEMBOLSO" -> "Reembolso al trabajador: ${formatClpCurrency(authorization.reimbursementAmount.takeIf { it > 0.0 } ?: authorization.settlementAmount)}"
          "DEVOLUCION" -> if (authorization.returnStatus.equals("DEVOLUCION_ENVIADA", ignoreCase = true)) {
            "Devolución enviada directo por trabajador (${formatClpCurrency(authorization.settlementAmount)}) · Lista para archivo Contabilidad"
          } else {
            "Devolución validada: ${formatClpCurrency(authorization.settlementAmount)}"
          }
          "MANTENER_EN_BILLETERA" -> "Saldo remanente mantenido en Billetera (${formatClpCurrency(authorization.settlementAmount)})"
          else -> "Cuadre exacto (sin diferencia)"
        }
        Text(
          text = setSummary,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = { onExportPdf(authorization) },
          modifier = Modifier.height(48.dp),
        ) {
          Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Paquete Mes")
        }
        if (!isClosed) {
          Button(
            onClick = { onArchiveClick(authorization) },
            enabled = !isMutating,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("accounting_archive_btn_${authorization.id}"),
          ) {
            Icon(Icons.Rounded.Archive, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Archivar y cerrar (Et. 8)")
          }
        }
      }
    }
  }
}

@Composable
fun AccountingArchiveDialog(
  authorization: ExpenseAuthorizationRequest,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onConfirmArchive: (comment: String) -> Unit,
) {
  var comment by remember(authorization.id) { mutableStateOf(authorization.accountingArchiveComment) }
  AlertDialog(
    onDismissRequest = { if (!isSaving) onDismiss() },
    icon = {
      Icon(
        imageVector = Icons.Rounded.Archive,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = "Archivo y cierre mensual · Etapa 8",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "${authorization.rendicionNumber.ifBlank { "Rendición" }} · ${authorization.requesterName.ifBlank { authorization.requesterEmail }} (${formatClpCurrency(authorization.totalAmount)})",
          style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
        )
        Text(
          text = "Al archivar y cerrar, el paquete mensual completo PDF (planilla con 3 firmas, respaldos, liquidación y anticipos del mes) queda archivado en ADM-FO-05.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = comment,
          onValueChange = { comment = it.take(300) },
          label = { Text("Nota de archivo / asiento contable (opcional)") },
          minLines = 2,
          maxLines = 3,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("acc_archive_comment_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirmArchive(comment.trim()) },
        enabled = !isSaving,
        modifier = Modifier
          .height(48.dp)
          .testTag("acc_archive_confirm_btn"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Archivar y cerrar")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isSaving,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}

@Composable
fun FinanceTrayRendicionCard(
  authorization: ExpenseAuthorizationRequest,
  isMutating: Boolean,
  onReviewClick: (ExpenseAuthorizationRequest) -> Unit,
  onValidateReturnClick: (ExpenseAuthorizationRequest) -> Unit,
  onSendArchiveEmailClick: (ExpenseAuthorizationRequest) -> Unit,
  onExportPdf: (ExpenseAuthorizationRequest) -> Unit,
  modifier: Modifier = Modifier,
) {
  val isFinApproved = authorization.isFinanceApproved
  val finUpper = authorization.financeStatus.trim().uppercase(Locale.ROOT)
  val isAwaitingWorkerReturn = isFinApproved &&
    authorization.settlementType.equals("DEVOLUCION", ignoreCase = true) &&
    authorization.returnStatus.equals("PENDIENTE_TRABAJADOR", ignoreCase = true)
  val isDirectReturnToAccounting = isFinApproved &&
    authorization.settlementType.equals("DEVOLUCION", ignoreCase = true) &&
    authorization.returnStatus.equals("DEVOLUCION_ENVIADA", ignoreCase = true)
  val canSendToArchive = isFinApproved &&
    !isAwaitingWorkerReturn &&
    !authorization.isArchivedClosed

  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
    modifier = modifier
      .fillMaxWidth()
      .testTag("finance_rendicion_card_${authorization.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = "${authorization.rendicionNumber.ifBlank { "Rendición" }} · ${authorization.requesterName.ifBlank { authorization.requesterEmail }}",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = "Rendido: ${formatClpCurrency(authorization.totalAmount)} · Anticipo: ${formatClpCurrency(authorization.advanceAmountSnapshot)}",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = "${authorization.projectName.ifBlank { "Sin proyecto" }} · ${authorization.itemCount} doc(s)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Surface(
          shape = RoundedCornerShape(999.dp),
          color = when {
            isFinApproved -> Color(0xFFD1FAE5)
            finUpper.contains("RECHAZ") -> MaterialTheme.colorScheme.errorContainer
            finUpper.contains("OBSERV") -> Color(0xFFFEF3C7)
            else -> Color(0xFFE0E7FF)
          },
        ) {
          Text(
            text = when {
              isFinApproved -> "Aprobada Fin."
              finUpper.contains("RECHAZ") -> "Rechazada"
              finUpper.contains("OBSERV") -> "Observada"
              else -> "Etapa 6 · Pendiente"
            },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = when {
              isFinApproved -> Color(0xFF065F46)
              finUpper.contains("RECHAZ") -> MaterialTheme.colorScheme.onErrorContainer
              finUpper.contains("OBSERV") -> Color(0xFF92400E)
              else -> Color(0xFF1E40AF)
            },
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
          )
        }
      }

      RendicionLifecycleChips(authorization)

      if (isAwaitingWorkerReturn) {
        Text(
          text = "Esperando comprobante y firma de devolución del trabajador (pasará directo a Contabilidad c/c Finanzas).",
          style = MaterialTheme.typography.labelSmall,
          color = Color(0xFFB45309),
        )
      } else if (isDirectReturnToAccounting) {
        Text(
          text = "Devolución enviada directo a Archivo de Contabilidad (copia enviada a Finanzas).",
          style = MaterialTheme.typography.labelSmall,
          color = Color(0xFF065F46),
        )
      }

      if (authorization.financeComment.isNotBlank()) {
        Text(
          text = "Nota Finanzas: ${authorization.financeComment}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = { onExportPdf(authorization) },
          modifier = Modifier.height(48.dp),
        ) {
          Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Paquete Mes")
        }
        if (!isFinApproved && !finUpper.contains("RECHAZ")) {
          Button(
            onClick = { onReviewClick(authorization) },
            enabled = !isMutating,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("finance_rendicion_review_btn_${authorization.id}"),
          ) {
            Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Aprobar / Liquidar (Et. 6-7)")
          }
        } else if (canSendToArchive) {
          Button(
            onClick = { onSendArchiveEmailClick(authorization) },
            enabled = !isMutating,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("finance_rendicion_send_archive_btn_${authorization.id}"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Enviar Paquete a Contabilidad", maxLines = 1, overflow = TextOverflow.Ellipsis)
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FinanceRendicionReviewDialog(
  authorization: ExpenseAuthorizationRequest,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (
    decision: String,
    settlementType: String,
    reimbursementReceiptDataUrl: String,
    reimbursementAmount: Double,
    reimbursementDateIso: String,
    comment: String,
  ) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val diff = authorization.totalAmount - authorization.advanceAmountSnapshot
  val isReimbursementCase = diff > 0.5
  val isWorkerReturnCase = diff < -0.5

  var decision by remember(authorization.id) { mutableStateOf("APROBADA_FINANZAS") }
  var underSpendOption by remember(authorization.id) { mutableStateOf("DEVOLUCION") }
  var reimbursementReceiptDataUrl by remember(authorization.id) {
    mutableStateOf(authorization.reimbursementReceiptDataUrl)
  }
  var reimbursementAmountText by remember(authorization.id) {
    mutableStateOf(if (isReimbursementCase) diff.roundToLong().toString() else "0")
  }
  var reimbursementDateIso by remember(authorization.id) {
    mutableStateOf(authorization.reimbursementDateIso.ifBlank { currentTodayDateKey() })
  }
  var comment by remember(authorization.id) { mutableStateOf(authorization.financeComment) }
  var showDatePicker by remember { mutableStateOf(false) }
  var isEncodingReceipt by remember { mutableStateOf(false) }

  val isApprove = decision == "APROBADA_FINANZAS"
  val reimbReceiptBitmap = remember(reimbursementReceiptDataUrl) {
    val bytes = ExpensePhotoHelper.decodeDataUrlImageBytes(reimbursementReceiptDataUrl) ?: return@remember null
    runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
  }

  val resolvedSettlementType = when {
    !isApprove -> ""
    isReimbursementCase -> "REEMBOLSO"
    isWorkerReturnCase -> underSpendOption
    else -> "SIN_DIFERENCIA"
  }

  val parsedReimbAmount = parseClpInputAmount(reimbursementAmountText)

  val pickReimbReceiptLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      isEncodingReceipt = true
      scope.launch {
        val result = withContext(Dispatchers.IO) {
          ExpensePhotoHelper.encodeProofUriToDataUrl(context, uri)
        }
        isEncodingReceipt = false
        result.onSuccess { encoded ->
          reimbursementReceiptDataUrl = encoded
        }.onFailure { err ->
          Toast.makeText(
            context,
            err.localizedMessage ?: "No se pudo comprimir el comprobante",
            Toast.LENGTH_LONG,
          ).show()
        }
      }
    }
  }

  val canSubmit = !isSaving && !isEncodingReceipt && if (isApprove) {
    !isReimbursementCase || (reimbursementReceiptDataUrl.isNotBlank() && parsedReimbAmount > 0.0)
  } else {
    comment.trim().isNotBlank()
  }

  if (showDatePicker) {
    ManualDateMillisPickerDialog(
      title = "Fecha de transferencia reembolso",
      initialUtcMillis = isoDateKeyToUtcMillis(reimbursementDateIso),
      onDismiss = { showDatePicker = false },
      onConfirmUtcMillis = { millis ->
        reimbursementDateIso = formatUtcMillisToIsoDateKey(millis)
        showDatePicker = false
      },
    )
  }

  AlertDialog(
    onDismissRequest = { if (!isSaving) onDismiss() },
    title = {
      Text(
        text = "Aprobación Finanzas · Etapas 6 y 7",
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
          color = MaterialTheme.colorScheme.surfaceVariant,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
              text = "${authorization.rendicionNumber.ifBlank { "Rendición" }} · ${authorization.requesterName.ifBlank { authorization.requesterEmail }}",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = "Total rendido: ${formatClpCurrency(authorization.totalAmount)} · Anticipo: ${formatClpCurrency(authorization.advanceAmountSnapshot)}",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = when {
                isReimbursementCase -> "Diferencia a REEMBOLSAR al trabajador: ${formatClpCurrency(abs(diff))}"
                isWorkerReturnCase -> "Saldo sobrante a favor de CORE-TEC: ${formatClpCurrency(abs(diff))}"
                else -> "Cuadre exacto · Sin diferencia"
              },
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = if (isReimbursementCase) Color(0xFF1E40AF) else if (isWorkerReturnCase) Color(0xFFB45309) else Color(0xFF065F46),
            )
          }
        }

        Surface(
          shape = RoundedCornerShape(10.dp),
          color = Color(0xFFDBEAFE),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "ADM-PR-02 Etapa 6: Finanzas revisa, aprueba y ejecuta el descuento atómico en la billetera (Finanzas no firma; Contabilidad ya estampó la 3ra firma).",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF1E40AF),
            modifier = Modifier.padding(10.dp),
          )
        }

        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FilterChip(
            selected = decision == "APROBADA_FINANZAS",
            onClick = { decision = "APROBADA_FINANZAS" },
            label = { Text("Aprobar (Etapa 6)") },
            modifier = Modifier.testTag("fin_rend_mode_approve"),
          )
          FilterChip(
            selected = decision == "OBSERVADA_FINANZAS",
            onClick = { decision = "OBSERVADA_FINANZAS" },
            label = { Text("Observada") },
            modifier = Modifier.testTag("fin_rend_mode_observe"),
          )
          FilterChip(
            selected = decision == "RECHAZADA_FINANZAS",
            onClick = { decision = "RECHAZADA_FINANZAS" },
            label = { Text("Rechazada") },
            modifier = Modifier.testTag("fin_rend_mode_reject"),
          )
        }

        if (isApprove && isWorkerReturnCase) {
          Text(
            text = "Resolución del saldo sobrante (${formatClpCurrency(abs(diff))}):",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            FilterChip(
              selected = underSpendOption == "DEVOLUCION",
              onClick = { underSpendOption = "DEVOLUCION" },
              label = { Text("Exigir devolución al trabajador") },
              modifier = Modifier.testTag("fin_rend_return_option_devolucion"),
            )
            FilterChip(
              selected = underSpendOption == "MANTENER_EN_BILLETERA",
              onClick = { underSpendOption = "MANTENER_EN_BILLETERA" },
              label = { Text("Mantener saldo en billetera") },
              modifier = Modifier.testTag("fin_rend_return_option_keep"),
            )
          }
        }

        if (isApprove && isReimbursementCase) {
          HorizontalDivider()
          Text(
            text = "Comprobante de transferencia de reembolso (obligatorio):",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          if (reimbReceiptBitmap != null) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
              modifier = Modifier
                .fillMaxWidth()
                .height(130.dp),
            ) {
              Image(
                bitmap = reimbReceiptBitmap,
                contentDescription = "Comprobante de transferencia de reembolso",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                  .fillMaxSize()
                  .padding(6.dp),
              )
            }
          }
          FilledTonalButton(
            onClick = {
              pickReimbReceiptLauncher.launch(
                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
              )
            },
            enabled = !isEncodingReceipt && !isSaving,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("fin_rend_pick_reimb_receipt_btn"),
          ) {
            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(
              when {
                isEncodingReceipt -> "Comprimiendo comprobante..."
                reimbursementReceiptDataUrl.isNotBlank() -> "Cambiar comprobante"
                else -> "Subir comprobante de reembolso"
              },
            )
          }
          OutlinedTextField(
            value = reimbursementAmountText,
            onValueChange = { raw -> reimbursementAmountText = raw.filter { it.isDigit() }.take(12) },
            label = { Text("Monto reembolsado ($ CLP)") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedButton(
            onClick = { showDatePicker = true },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
          ) {
            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Fecha reembolso: ${formatIsoDateToDashDdMmYyyy(reimbursementDateIso)}")
          }
        }

        OutlinedTextField(
          value = comment,
          onValueChange = { comment = it.take(300) },
          label = { Text(if (isApprove) "Nota Finanzas (opcional)" else "Motivo (obligatorio)") },
          minLines = 2,
          maxLines = 3,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("fin_rend_comment_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          onSubmit(
            decision,
            resolvedSettlementType,
            reimbursementReceiptDataUrl,
            parsedReimbAmount,
            reimbursementDateIso,
            comment.trim(),
          )
        },
        enabled = canSubmit,
        colors = if (!isApprove) {
          ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        } else {
          ButtonDefaults.buttonColors()
        },
        modifier = Modifier
          .height(48.dp)
          .testTag("fin_rend_confirm_btn"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(
          when (decision) {
            "APROBADA_FINANZAS" -> "Aprobar y liquidar"
            "OBSERVADA_FINANZAS" -> "Marcar observada"
            else -> "Rechazar"
          },
        )
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        enabled = !isSaving,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvanceReviewSignatureDialog(
  titleText: String,
  approveActionLabel: String,
  requireSignature: Boolean,
  savedSignatureDataUrl: String,
  advance: ExpenseAdvanceRequest,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (approve: Boolean, signatureDataUrl: String, comment: String) -> Unit,
) {
  var approveChoice by remember(advance.id) { mutableStateOf(true) }
  var signatureDataUrl by remember(advance.id, savedSignatureDataUrl) { mutableStateOf(savedSignatureDataUrl) }
  var comment by remember(advance.id) { mutableStateOf("") }
  var showSignaturePad by remember { mutableStateOf(false) }

  val sigBitmap = remember(signatureDataUrl) { decodeSignatureDataUrlToImageBitmap(signatureDataUrl) }
  val canSubmit = !isSaving &&
    (approveChoice || comment.trim().isNotBlank()) &&
    (!approveChoice || !requireSignature || sigBitmap != null)

  if (showSignaturePad) {
    SignaturePadDialog(
      titleText = "Tu firma aprobatoria",
      subtitleText = "Se incrustará en la ficha PDF oficial ADM-FO-06 de Solicitud de Anticipo.",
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
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = advance.requesterName.ifBlank { advance.requesterEmail },
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = "Monto: ${formatClpCurrency(advance.amount)} · Proyecto: ${advance.projectName.ifBlank { "—" }}",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.primary,
            )
            Text(
              text = "Motivo: ${advance.reason}",
              style = MaterialTheme.typography.bodySmall,
            )
          }
        }
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          FilterChip(
            selected = approveChoice,
            onClick = { approveChoice = true },
            label = { Text(approveActionLabel) },
            modifier = Modifier.testTag("advance_review_approve_chip"),
          )
          FilterChip(
            selected = !approveChoice,
            onClick = { approveChoice = false },
            label = { Text("Rechazar solicitud") },
            modifier = Modifier.testTag("advance_review_reject_chip"),
          )
        }
        OutlinedTextField(
          value = comment,
          onValueChange = { comment = it.take(400) },
          label = {
            Text(
              if (!approveChoice) "Motivo del rechazo (notificará a toda la cadena)"
              else "Comentario (opcional)",
            )
          },
          placeholder = { Text("Escribe una observación o confirmación") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("advance_review_comment_input"),
        )
        if (requireSignature && approveChoice) {
          Text(
            text = "Firma obligatoria para aprobar",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          Surface(
            shape = RoundedCornerShape(12.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            color = Color.White,
            modifier = Modifier
              .fillMaxWidth()
              .height(84.dp),
          ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              if (sigBitmap != null) {
                Image(
                  bitmap = sigBitmap,
                  contentDescription = "Firma aprobatoria",
                  contentScale = ContentScale.Fit,
                  modifier = Modifier
                    .fillMaxSize()
                    .padding(6.dp),
                )
              } else {
                Text(
                  text = "Dibuja o carga tu firma",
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
              .testTag("advance_review_draw_signature_btn"),
          ) {
            Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text(if (sigBitmap == null) "Dibujar firma" else "Cambiar firma")
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSubmit(approveChoice, signatureDataUrl, comment.trim()) },
        enabled = canSubmit,
        colors = if (!approveChoice) {
          ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
        } else {
          ButtonDefaults.buttonColors()
        },
        modifier = Modifier
          .height(48.dp)
          .testTag("advance_review_submit_btn"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (approveChoice) approveActionLabel else "Confirmar rechazo")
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
