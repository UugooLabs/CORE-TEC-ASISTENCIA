package com.example.ui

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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.EmailDispatchDisplay
import com.example.model.EmailDispatchStatus
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAdvanceStatus
import com.example.model.formatClpCurrency
import com.example.model.formatIsoDateToDashDdMmYyyy
import com.example.ui.components.EmailDispatchStatusBar
import com.example.ui.components.SignaturePadDialog
import com.example.ui.components.decodeSignatureDataUrlToImageBitmap

@Composable
fun SupervisorAdvanceTrayCard(
  advance: ExpenseAdvanceRequest,
  dispatchDisplay: EmailDispatchDisplay = EmailDispatchDisplay(),
  isMutating: Boolean,
  onReviewClick: (ExpenseAdvanceRequest) -> Unit,
  onSendEmailToFinance: (ExpenseAdvanceRequest) -> Unit,
  onRetryDispatch: () -> Unit = {},
  onExportExcel: (ExpenseAdvanceRequest) -> Unit,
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
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Button(
              onClick = { onReviewClick(advance) },
              enabled = !isMutating,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("sup_advance_review_btn_${advance.id}"),
            ) {
              Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Revisar y firmar")
            }
          }
        }
        ExpenseAdvanceStatus.APROBADA_SUPERVISOR_POR_ENVIAR -> {
          val isDispatchPending = dispatchDisplay.status == EmailDispatchStatus.ENVIANDO ||
            dispatchDisplay.status == EmailDispatchStatus.EN_COLA
          Text(
            text = "Ya cuenta con ambas firmas (Solicitante + Supervisor). Envíala automáticamente con su Excel a Finanzas.",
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
                else -> "Enviar a Finanzas"
              },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        else -> {
          OutlinedButton(
            onClick = { onExportExcel(advance) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
          ) {
            Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Descargar Excel firmado")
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
  onExportExcel: (ExpenseAdvanceRequest) -> Unit,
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
              onClick = { onExportExcel(advance) },
              modifier = Modifier.height(48.dp),
            ) {
              Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Excel")
            }
            Button(
              onClick = { onReviewClick(advance) },
              enabled = !isMutating,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("finance_advance_review_btn_${advance.id}"),
            ) {
              Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Firmar / Resolver")
            }
          }
        }
        ExpenseAdvanceStatus.APROBADA_FINANZAS_POR_ENVIAR -> {
          val isDispatchPending = dispatchDisplay.status == EmailDispatchStatus.ENVIANDO ||
            dispatchDisplay.status == EmailDispatchStatus.EN_COLA
          Text(
            text = "Lista con 3 firmas (Trabajador + Supervisor + Finanzas). Envíala automáticamente a Contabilidad.",
            style = MaterialTheme.typography.labelSmall,
            color = Color(0xFF92400E),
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
                else -> "Enviar a Contabilidad"
              },
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }
        else -> {
          OutlinedButton(
            onClick = { onExportExcel(advance) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp),
          ) {
            Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Descargar Excel con firmas")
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
  onExportExcel: (ExpenseAdvanceRequest) -> Unit,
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
      AdvanceStatusStepper(advance)

      Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(
          onClick = { onExportExcel(advance) },
          modifier = Modifier.height(48.dp),
        ) {
          Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Excel 3 firmas")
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
            Icon(Icons.Rounded.AccountBalance, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Aprobar y acreditar")
          }
        }
      }
    }
  }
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
      subtitleText = "Se incrustará en la planilla Excel oficial de Solicitud de Anticipo.",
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
