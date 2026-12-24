package com.example.ui

import android.graphics.BitmapFactory
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AddCard
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.Brush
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
import com.example.model.AdminTier
import com.example.model.AdvanceEligibilityResult
import com.example.model.CollaboratorRole
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAdvanceStatus
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseSuperiorCandidate
import com.example.model.ExpenseWallet
import com.example.model.ExpenseWalletTransaction
import com.example.model.ExpenseWalletTransactionType
import com.example.model.Project
import com.example.model.UserExpenseProfile
import com.example.model.WorkerProfile
import com.example.model.WorkspaceAdminsConfig
import com.example.model.WorkspaceExpenseSettings
import com.example.model.formatClpCurrency
import com.example.model.formatIsoDateToDashDdMmYyyy
import com.example.model.resolveExpenseSuperiorCandidates
import com.example.ui.components.SignaturePadDialog
import com.example.ui.components.decodeSignatureDataUrlToImageBitmap
import com.example.ui.components.parseClpInputAmount
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun ExpenseWalletHeroCard(
  wallet: ExpenseWallet,
  inTransitCount: Int,
  advanceEligibility: AdvanceEligibilityResult = AdvanceEligibilityResult(
    allowed = true,
    unsettledAdvanceCount = 0,
    pendingReturnCount = 0,
    reasons = emptyList(),
  ),
  onRequestAdvance: () -> Unit,
  onOpenLedger: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val gradientBrush = Brush.linearGradient(
    colors = listOf(
      MaterialTheme.colorScheme.primaryContainer,
      MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
    ),
  )
  Card(
    shape = RoundedCornerShape(22.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
    modifier = modifier
      .fillMaxWidth()
      .testTag("expense_wallet_hero_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .background(gradientBrush)
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          modifier = Modifier.weight(1f),
        ) {
          Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(44.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.AccountBalanceWallet,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
              )
            }
          }
          Column {
            Text(
              text = "Mi Billetera Operacional",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = "Se descuenta únicamente cuando Finanzas aprueba la rendición (Etapa 6)",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
            )
          }
        }
        if (inTransitCount > 0) {
          Surface(
            shape = RoundedCornerShape(999.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
          ) {
            Text(
              text = "$inTransitCount en trámite",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.primary,
              modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            )
          }
        }
      }

      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
          text = "Saldo disponible",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
        )
        Text(
          text = formatClpCurrency(wallet.balanceClp),
          style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
          color = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.testTag("expense_wallet_balance_text"),
        )
        if (wallet.totalCreditedClp > 0.0 || wallet.totalDebitedClp > 0.0) {
          Text(
            text = "Abonado: ${formatClpCurrency(wallet.totalCreditedClp)} · Rendido aprobado: ${formatClpCurrency(wallet.totalDebitedClp)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.82f),
          )
        }
      }

      if (!advanceEligibility.allowed) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.45f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("expense_wallet_section12_block_banner"),
        ) {
          Row(
            modifier = Modifier.padding(10.dp),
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
              text = "Nuevos anticipos bloqueados (Sección 12): ${advanceEligibility.reasonText}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = onRequestAdvance,
          enabled = advanceEligibility.allowed,
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("expense_request_advance_button"),
        ) {
          Icon(Icons.Rounded.AddCard, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Solicitar anticipo", maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        OutlinedButton(
          onClick = onOpenLedger,
          modifier = Modifier
            .height(48.dp)
            .testTag("expense_open_ledger_button"),
        ) {
          Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Movimientos")
        }
      }
    }
  }
}

@Composable
fun WorkerPendingReturnsSection(
  pendingReturns: List<ExpenseAuthorizationRequest>,
  onOpenReturnDialog: (ExpenseAuthorizationRequest) -> Unit,
  modifier: Modifier = Modifier,
) {
  if (pendingReturns.isEmpty()) return
  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Text(
      text = "Devoluciones de saldo pendientes (${pendingReturns.size})",
      style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
      color = Color(0xFFB45309),
    )
    pendingReturns.forEach { auth ->
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)),
        border = BorderStroke(1.dp, Color(0xFFD97706)),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("worker_pending_return_card_${auth.id}"),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Devolución solicitada por Finanzas",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                color = Color(0xFF92400E),
              )
              Text(
                text = listOfNotNull(
                  auth.rendicionNumber.takeIf { it.isNotBlank() },
                  auth.projectName.ifBlank { "Sin proyecto" },
                ).joinToString(" · "),
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF78350F),
              )
            }
            Text(
              text = formatClpCurrency(auth.settlementAmount),
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
              color = Color(0xFF92400E),
            )
          }
          if (auth.financeComment.isNotBlank()) {
            Text(
              text = "Nota Finanzas: ${auth.financeComment}",
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFF78350F),
            )
          }
          Button(
            onClick = { onOpenReturnDialog(auth) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("worker_return_open_btn_${auth.id}"),
          ) {
            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Firmar y subir comprobante")
          }
        }
      }
    }
  }
}

@Composable
fun WorkerReturnProofDialog(
  authorization: ExpenseAuthorizationRequest,
  savedSignatureDataUrl: String,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (workerSignatureDataUrl: String, returnReceiptDataUrl: String, comment: String) -> Unit,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  var signatureDataUrl by remember(authorization.id, savedSignatureDataUrl) {
    mutableStateOf(savedSignatureDataUrl)
  }
  var returnReceiptDataUrl by remember(authorization.id) { mutableStateOf("") }
  var comment by remember(authorization.id) { mutableStateOf("") }
  var showSignaturePad by remember { mutableStateOf(false) }
  var isEncodingReceipt by remember { mutableStateOf(false) }

  val sigBitmap = remember(signatureDataUrl) { decodeSignatureDataUrlToImageBitmap(signatureDataUrl) }
  val receiptBitmap = remember(returnReceiptDataUrl) {
    val bytes = ExpensePhotoHelper.decodeDataUrlImageBytes(returnReceiptDataUrl) ?: return@remember null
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
          returnReceiptDataUrl = encoded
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

  val canSubmit = !isSaving && !isEncodingReceipt && sigBitmap != null && returnReceiptDataUrl.isNotBlank()

  if (showSignaturePad) {
    SignaturePadDialog(
      titleText = "Firma de devolución · ADM-PR-02",
      subtitleText = "Esta firma se incluirá en el PDF oficial de devolución de saldo.",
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
        text = "Devolución de saldo · Etapa 7",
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
          color = Color(0xFFFEF3C7),
          border = BorderStroke(1.dp, Color(0xFFD97706)),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Text(
              text = "Monto a devolver: ${formatClpCurrency(authorization.settlementAmount)}",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
              color = Color(0xFF92400E),
            )
            Text(
              text = listOfNotNull(
                authorization.rendicionNumber.takeIf { it.isNotBlank() },
                authorization.projectName.ifBlank { "Sin proyecto" },
              ).joinToString(" · "),
              style = MaterialTheme.typography.bodySmall,
              color = Color(0xFF78350F),
            )
            Text(
              text = "Total rendido: ${formatClpCurrency(authorization.totalAmount)} · Anticipo: ${formatClpCurrency(authorization.advanceAmountSnapshot)}",
              style = MaterialTheme.typography.labelSmall,
              color = Color(0xFF78350F),
            )
          }
        }

        Text(
          text = "1. Tu firma de devolución (obligatoria)",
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
                contentDescription = "Firma de devolución del trabajador",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                  .fillMaxSize()
                  .padding(6.dp),
              )
            } else {
              Text(
                text = "Falta firma del trabajador",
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
            .testTag("worker_return_draw_sig_btn"),
        ) {
          Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (sigBitmap == null) "Dibujar firma" else "Cambiar firma")
        }

        Text(
          text = "2. Comprobante de transferencia (obligatorio)",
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
              contentDescription = "Comprobante de transferencia adjunto",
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
            .testTag("worker_return_pick_receipt_btn"),
        ) {
          Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(
            when {
              isEncodingReceipt -> "Comprimiendo comprobante..."
              returnReceiptDataUrl.isNotBlank() -> "Cambiar comprobante"
              else -> "Subir comprobante de transferencia"
            },
          )
        }

        OutlinedTextField(
          value = comment,
          onValueChange = { comment = it.take(300) },
          label = { Text("Nota / referencia transferencia (opcional)") },
          minLines = 2,
          maxLines = 3,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("worker_return_comment_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onSubmit(signatureDataUrl, returnReceiptDataUrl, comment.trim()) },
        enabled = canSubmit,
        modifier = Modifier
          .height(48.dp)
          .testTag("worker_return_submit_btn"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text("Enviar devolución")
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
fun ChainRejectionAlertsBanner(
  advances: List<ExpenseAdvanceRequest>,
  currentUserEmail: String,
  onAcknowledge: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  val clean = currentUserEmail.trim().lowercase(Locale.ROOT)
  val unreadRejections = remember(advances, clean) {
    advances.filter { adv ->
      adv.resolvedStatus.isRejected &&
        adv.unreadRejectionForEmails.any { it.equals(clean, ignoreCase = true) }
    }
  }
  if (unreadRejections.isEmpty()) return

  Column(
    modifier = modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    unreadRejections.forEach { adv ->
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.55f)),
        modifier = Modifier
          .fillMaxWidth()
          .testTag("advance_rejection_banner_${adv.id}"),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(12.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.ErrorOutline,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
              text = "Anticipo rechazado · ${adv.rejectedByRole.ifBlank { "Revisión" }}",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.weight(1f),
            )
            TextButton(
              onClick = { onAcknowledge(adv.id) },
              modifier = Modifier
                .height(48.dp)
                .testTag("ack_advance_rejection_${adv.id}"),
            ) {
              Text(
                text = "Entendido",
                color = MaterialTheme.colorScheme.onErrorContainer,
                fontWeight = FontWeight.Bold,
              )
            }
          }
          Text(
            text = "${adv.requesterName.ifBlank { adv.requesterEmail }} · ${formatClpCurrency(adv.amount)} · ${adv.projectName.ifBlank { "Sin proyecto" }}",
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onErrorContainer,
          )
          if (adv.rejectionComment.isNotBlank()) {
            Text(
              text = "Motivo (${adv.rejectedByName.ifBlank { adv.rejectedByRole }}): ${adv.rejectionComment}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
        }
      }
    }
  }
}

@Composable
fun WalletTransactionsLedgerDialog(
  wallet: ExpenseWallet,
  transactions: List<ExpenseWalletTransaction>,
  onDismiss: () -> Unit,
) {
  val dateFmt = remember { SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault()) }
  AlertDialog(
    onDismissRequest = onDismiss,
    icon = {
      Icon(
        imageVector = Icons.Rounded.History,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = "Historial de Billetera",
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
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            Text(
              text = "Saldo actual: ${formatClpCurrency(wallet.balanceClp)}",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = "Total abonado: ${formatClpCurrency(wallet.totalCreditedClp)} · Total descontado: ${formatClpCurrency(wallet.totalDebitedClp)}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }
        if (transactions.isEmpty()) {
          Text(
            text = "Aún no hay movimientos registrados. Cuando Contabilidad acredite un anticipo o Finanzas apruebe una rendición (Etapa 6) verás el detalle aquí.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        } else {
          transactions.forEach { tx ->
            val isCredit = tx.resolvedType == ExpenseWalletTransactionType.ANTICIPO_APROBADO
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceContainerLow,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = if (isCredit) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                  contentDescription = null,
                  tint = if (isCredit) Color(0xFF059669) else MaterialTheme.colorScheme.error,
                  modifier = Modifier.size(20.dp),
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                  Text(
                    text = tx.resolvedType.label,
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                  )
                  val subtitle = listOfNotNull(
                    tx.projectName.takeIf { it.isNotBlank() },
                    tx.note.takeIf { it.isNotBlank() },
                    if (tx.createdAtMillis > 0L) dateFmt.format(Date(tx.createdAtMillis)) else null,
                  ).joinToString(" · ")
                  if (subtitle.isNotBlank()) {
                    Text(
                      text = subtitle,
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                }
                Column(horizontalAlignment = Alignment.End) {
                  Text(
                    text = (if (isCredit) "+" else "-") + formatClpCurrency(tx.amountClp),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = if (isCredit) Color(0xFF059669) else MaterialTheme.colorScheme.error,
                  )
                  Text(
                    text = "Saldo: ${formatClpCurrency(tx.balanceAfterClp)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = onDismiss,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cerrar")
      }
    },
  )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AdvanceRequestFormDialog(
  initialAdvance: ExpenseAdvanceRequest? = null,
  activeProjects: List<Project>,
  workerProfiles: List<WorkerProfile>,
  workspaceAdminsConfig: WorkspaceAdminsConfig?,
  expenseSettings: WorkspaceExpenseSettings = WorkspaceExpenseSettings(),
  advanceEligibility: AdvanceEligibilityResult = AdvanceEligibilityResult(
    allowed = true,
    unsettledAdvanceCount = 0,
    pendingReturnCount = 0,
    reasons = emptyList(),
  ),
  userExpenseProfile: UserExpenseProfile,
  userEmail: String,
  userUid: String,
  userDisplayName: String,
  effectiveRole: CollaboratorRole?,
  effectiveAdminTier: AdminTier?,
  isBodegueroEffective: Boolean,
  isSaving: Boolean,
  onDismiss: () -> Unit,
  onSubmit: (
    existingAdvanceId: String,
    requesterName: String,
    requesterRut: String,
    requesterRole: String,
    projectId: String,
    projectName: String,
    amount: Double,
    reason: String,
    signatureDataUrl: String,
    approver: ExpenseSuperiorCandidate,
  ) -> Unit,
) {
  var requesterName by remember(initialAdvance, userExpenseProfile) {
    mutableStateOf(
      initialAdvance?.requesterName?.ifBlank { null }
        ?: userExpenseProfile.workerName.ifBlank { userDisplayName.ifBlank { userEmail.substringBefore("@") } },
    )
  }
  var requesterRut by remember(initialAdvance, userExpenseProfile) {
    mutableStateOf(initialAdvance?.requesterRut?.ifBlank { null } ?: userExpenseProfile.workerRut)
  }
  var requesterRole by remember(initialAdvance, userExpenseProfile) {
    mutableStateOf(
      initialAdvance?.requesterRole?.ifBlank { null }
        ?: userExpenseProfile.workerRole.ifBlank { effectiveRole?.label ?: "Técnico" },
    )
  }
  var selectedProjectId by remember(initialAdvance, activeProjects) {
    mutableStateOf(initialAdvance?.projectId?.ifBlank { null } ?: activeProjects.firstOrNull()?.id.orEmpty())
  }
  var projectName by remember(initialAdvance, activeProjects) {
    mutableStateOf(initialAdvance?.projectName?.ifBlank { null } ?: activeProjects.firstOrNull()?.name.orEmpty())
  }
  var amountText by remember(initialAdvance) {
    val initAmt = initialAdvance?.amount ?: 0.0
    mutableStateOf(if (initAmt > 0.0) initAmt.toLong().toString() else "")
  }
  var reason by remember(initialAdvance) { mutableStateOf(initialAdvance?.reason.orEmpty()) }
  var signatureDataUrl by remember(initialAdvance, userExpenseProfile) {
    mutableStateOf(
      initialAdvance?.requesterSignatureDataUrl?.ifBlank { null } ?: userExpenseProfile.signatureDataUrl,
    )
  }
  var showSignaturePad by remember { mutableStateOf(false) }

  val selectedProject = remember(activeProjects, selectedProjectId, projectName) {
    activeProjects.firstOrNull { it.id == selectedProjectId }
      ?: activeProjects.firstOrNull { it.name.equals(projectName, ignoreCase = true) }
  }
  val superiorResolution = remember(
    userEmail,
    userUid,
    effectiveRole,
    effectiveAdminTier,
    isBodegueroEffective,
    selectedProject,
    activeProjects,
    workerProfiles,
    workspaceAdminsConfig,
    expenseSettings,
  ) {
    resolveExpenseSuperiorCandidates(
      currentUserEmail = userEmail,
      currentUserUid = userUid,
      effectiveRole = effectiveRole,
      effectiveAdminTier = effectiveAdminTier,
      isBodegueroEffective = isBodegueroEffective,
      selectedProject = selectedProject,
      allProjects = activeProjects,
      workerProfiles = workerProfiles,
      workspaceAdminsConfig = workspaceAdminsConfig,
      expenseSettings = expenseSettings,
    )
  }
  var selectedApproverEmail by remember(initialAdvance, superiorResolution.candidates) {
    mutableStateOf(
      initialAdvance?.approverEmail?.takeIf { em ->
        superiorResolution.candidates.any { it.email.equals(em, ignoreCase = true) }
      } ?: superiorResolution.candidates.firstOrNull()?.email.orEmpty(),
    )
  }
  val selectedCandidate = superiorResolution.candidates.firstOrNull {
    it.email.equals(selectedApproverEmail, ignoreCase = true)
  } ?: superiorResolution.candidates.firstOrNull()

  val isBlockedNewAdvance = initialAdvance == null && !advanceEligibility.allowed
  val parsedAmount = parseClpInputAmount(amountText)
  val sigBitmap = remember(signatureDataUrl) { decodeSignatureDataUrlToImageBitmap(signatureDataUrl) }
  val canSubmit = !isSaving &&
    !isBlockedNewAdvance &&
    parsedAmount > 0.0 &&
    reason.trim().isNotBlank() &&
    projectName.trim().isNotBlank() &&
    sigBitmap != null &&
    selectedCandidate != null

  if (showSignaturePad) {
    SignaturePadDialog(
      titleText = "Firma del solicitante",
      subtitleText = "Esta firma se incluirá en la solicitud de anticipo enviada a tu superior, Finanzas y Contabilidad.",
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
        imageVector = Icons.Rounded.AddCard,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.primary,
      )
    },
    title = {
      Text(
        text = if (initialAdvance == null) "Solicitar anticipo" else "Corregir y reenviar anticipo",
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
        if (isBlockedNewAdvance) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("advance_section12_block_banner"),
          ) {
            Text(
              text = "No es posible solicitar nuevos anticipos (Sección 12 ADM-PR-02): ${advanceEligibility.reasonText}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
        if (initialAdvance?.rejectionComment?.isNotBlank() == true) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Motivo rechazo anterior (${initialAdvance.rejectedByRole}): ${initialAdvance.rejectionComment}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
              modifier = Modifier.padding(10.dp),
            )
          }
        }
        OutlinedTextField(
          value = amountText,
          onValueChange = { raw -> amountText = raw.filter { it.isDigit() }.take(12) },
          label = { Text("Monto solicitado ($ CLP)") },
          placeholder = { Text("Ej. 150000") },
          supportingText = {
            if (parsedAmount > 0.0) Text("Equivalente: ${formatClpCurrency(parsedAmount)}")
          },
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("advance_amount_input"),
        )
        OutlinedTextField(
          value = reason,
          onValueChange = { reason = it.take(300) },
          label = { Text("Motivo del anticipo") },
          placeholder = { Text("Ej. Viáticos, combustible y peajes semana Cururos") },
          minLines = 2,
          maxLines = 4,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("advance_reason_input"),
        )
        if (activeProjects.isNotEmpty()) {
          Text(
            text = "Proyecto",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            activeProjects.take(8).forEach { proj ->
              FilterChip(
                selected = selectedProjectId == proj.id || projectName.equals(proj.name, ignoreCase = true),
                onClick = {
                  selectedProjectId = proj.id
                  projectName = proj.name
                },
                label = { Text(proj.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
              )
            }
          }
        }
        OutlinedTextField(
          value = projectName,
          onValueChange = {
            projectName = it.take(120)
            selectedProjectId = activeProjects.firstOrNull { p -> p.name.equals(it.trim(), ignoreCase = true) }?.id.orEmpty()
          },
          label = { Text("Nombre del proyecto / centro de costo") },
          singleLine = true,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("advance_project_input"),
        )
        OutlinedTextField(
          value = requesterName,
          onValueChange = { requesterName = it.take(100) },
          label = { Text("Tu nombre completo") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
          OutlinedTextField(
            value = requesterRut,
            onValueChange = { requesterRut = it.take(24) },
            label = { Text("RUT") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
          OutlinedTextField(
            value = requesterRole,
            onValueChange = { requesterRole = it.take(80) },
            label = { Text("Cargo") },
            singleLine = true,
            modifier = Modifier.weight(1f),
          )
        }
        Text(
          text = "Superior destinatario (obligatorio)",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
        )
        if (superiorResolution.candidates.isEmpty()) {
          Text(
            text = "No hay supervisores ni administrativos disponibles para recibir la solicitud.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
          )
        } else {
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            superiorResolution.candidates.forEach { cand ->
              FilterChip(
                selected = selectedCandidate?.email.equals(cand.email, ignoreCase = true),
                onClick = { selectedApproverEmail = cand.email },
                label = { Text("${cand.displayName} · ${cand.roleLabel}") },
              )
            }
          }
        }
        Text(
          text = "Tu firma de solicitud",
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
                contentDescription = "Firma del solicitante",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                  .fillMaxSize()
                  .padding(6.dp),
              )
            } else {
              Text(
                text = "Falta firma del trabajador",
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
            .testTag("advance_draw_signature_button"),
        ) {
          Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text(if (sigBitmap == null) "Dibujar firma" else "Cambiar firma")
        }
      }
    },
    confirmButton = {
      Button(
        onClick = {
          if (selectedCandidate != null) {
            onSubmit(
              initialAdvance?.id.orEmpty(),
              requesterName.trim(),
              requesterRut.trim(),
              requesterRole.trim(),
              selectedProjectId,
              projectName.trim(),
              parsedAmount,
              reason.trim(),
              signatureDataUrl,
              selectedCandidate,
            )
          }
        },
        enabled = canSubmit,
        modifier = Modifier
          .height(48.dp)
          .testTag("advance_submit_button"),
      ) {
        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(6.dp))
        Text(if (initialAdvance == null) "Enviar solicitud" else "Reenviar")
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
fun AdvanceStatusPill(status: ExpenseAdvanceStatus) {
  val (bg, fg) = when {
    status.isFinalApproved -> Color(0xFFD1FAE5) to Color(0xFF065F46)
    status.isRejected -> Color(0xFFFEE2E2) to Color(0xFF991B1B)
    status == ExpenseAdvanceStatus.APROBADA_SUPERVISOR_POR_ENVIAR ||
      status == ExpenseAdvanceStatus.APROBADA_FINANZAS_POR_ENVIAR -> Color(0xFFFEF3C7) to Color(0xFF92400E)
    else -> Color(0xFFE0E7FF) to Color(0xFF1E40AF)
  }
  Surface(shape = RoundedCornerShape(999.dp), color = bg) {
    Text(
      text = status.label,
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
      color = fg,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
      maxLines = 1,
      overflow = TextOverflow.Ellipsis,
    )
  }
}

@Composable
fun AdvanceStatusStepper(advance: ExpenseAdvanceRequest) {
  val st = advance.resolvedStatus
  val stepSupDone = advance.hasApproverSignature ||
    st == ExpenseAdvanceStatus.ENVIADA_A_FINANZAS ||
    st == ExpenseAdvanceStatus.APROBADA_FINANZAS_POR_ENVIAR ||
    st == ExpenseAdvanceStatus.ENVIADA_A_CONTABILIDAD ||
    st == ExpenseAdvanceStatus.CONTABILIZADA_APROBADA
  val stepFinDone = advance.hasFinanceSignature ||
    st == ExpenseAdvanceStatus.ENVIADA_A_CONTABILIDAD ||
    st == ExpenseAdvanceStatus.CONTABILIZADA_APROBADA
  val stepAccDone = st == ExpenseAdvanceStatus.CONTABILIZADA_APROBADA

  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
  ) {
    listOf(
      "1. Solicitado" to true,
      "2. Supervisor" to stepSupDone,
      "3. Finanzas" to stepFinDone,
      "4. Abonado" to stepAccDone,
    ).forEach { (label, active) ->
      Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        modifier = Modifier.weight(1f),
      ) {
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall.copy(
            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
          ),
          color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp),
        )
      }
    }
  }
}

@Composable
fun WorkerAdvanceCard(
  advance: ExpenseAdvanceRequest,
  onEditResubmit: (ExpenseAdvanceRequest) -> Unit,
  onExportPdf: (ExpenseAdvanceRequest) -> Unit,
  modifier: Modifier = Modifier,
) {
  val st = advance.resolvedStatus
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      1.dp,
      if (st.isRejected) MaterialTheme.colorScheme.error.copy(alpha = 0.5f)
      else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
    ),
    modifier = modifier
      .fillMaxWidth()
      .testTag("worker_advance_card_${advance.id}"),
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
            text = "${formatClpCurrency(advance.amount)} · ${advance.projectName.ifBlank { "Sin proyecto" }}",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Text(
            text = advance.reason,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Spacer(modifier = Modifier.width(6.dp))
        AdvanceStatusPill(st)
      }

      AdvanceStatusStepper(advance)

      if (advance.hasTransferReceipt) {
        Text(
          text = "Comprobante transferencia adjunto" +
            (advance.transferDateIso.takeIf { it.isNotBlank() }?.let { " (${formatIsoDateToDashDdMmYyyy(it)})" } ?: ""),
          style = MaterialTheme.typography.labelSmall,
          color = Color(0xFF059669),
        )
      }

      if (st.isRejected && advance.rejectionComment.isNotBlank()) {
        Surface(
          shape = RoundedCornerShape(10.dp),
          color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Text(
            text = "Rechazo (${advance.rejectedByRole}): ${advance.rejectionComment}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onErrorContainer,
            modifier = Modifier.padding(8.dp),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        if (st.isRejected) {
          Button(
            onClick = { onEditResubmit(advance) },
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("worker_advance_resubmit_${advance.id}"),
          ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Corregir y reenviar")
          }
        }
        OutlinedButton(
          onClick = { onExportPdf(advance) },
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("worker_advance_pdf_${advance.id}"),
        ) {
          Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("PDF ADM-FO-06")
        }
      }
    }
  }
}

@Composable
fun WalletAutoApplyCard(
  walletBalance: Double,
  reportTotal: Double,
  appliedAdvance: Double,
  remainingWalletAfter: Double,
  reimbursableAmount: Double,
  isFrozenApproved: Boolean,
  modifier: Modifier = Modifier,
) {
  Surface(
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.42f),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.28f)),
    modifier = modifier
      .fillMaxWidth()
      .testTag("expense_wallet_auto_apply_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          Icon(
            imageVector = Icons.Rounded.AccountBalanceWallet,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
          )
          Text(
            text = if (isFrozenApproved) "Billetera descontada (aprobada)" else "Aplicación automática de Billetera",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
          )
        }
      }
      HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f))
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(
          text = if (isFrozenApproved) "Anticipo descontado:" else "Saldo disponible en billetera:",
          style = MaterialTheme.typography.bodySmall,
        )
        Text(
          text = formatClpCurrency(if (isFrozenApproved) appliedAdvance else walletBalance),
          style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
        )
      }
      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("Total rendido en esta planilla:", style = MaterialTheme.typography.bodySmall)
        Text(
          text = formatClpCurrency(reportTotal),
          style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
        )
      }
      if (!isFrozenApproved) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
          Text(
            text = if (reimbursableAmount > 0.0) {
              "Saldo a reembolsar al trabajador:"
            } else {
              "Saldo que quedará en tu billetera:"
            },
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (reimbursableAmount > 0.0) MaterialTheme.colorScheme.primary else Color(0xFF059669),
          )
          Text(
            text = formatClpCurrency(if (reimbursableAmount > 0.0) reimbursableAmount else remainingWalletAfter),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
            color = if (reimbursableAmount > 0.0) MaterialTheme.colorScheme.primary else Color(0xFF059669),
          )
        }
        Text(
          text = "El descuento de tu billetera se ejecuta únicamente cuando Finanzas aprueba la rendición (Etapa 6 ADM-PR-02).",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    }
  }
}
