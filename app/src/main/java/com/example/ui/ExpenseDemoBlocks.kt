package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.ExpenseDispatchOutbox
import com.example.model.DemoRejectionNotice
import com.example.model.DemoWalletState
import com.example.model.EmailDispatchStatus
import com.example.model.ExpenseDemoState
import com.example.model.ExpenseReportItem
import com.example.model.OutboxDispatchItem
import com.example.model.computeWalletApplication
import com.example.model.formatClpCurrency
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun DemoWalletCard(wallet: DemoWalletState) {
  Card(
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(
      containerColor = MaterialTheme.colorScheme.primaryContainer,
    ),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("demo_wallet_card"),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column {
          Text(
            text = "BILLETERA DEMO (AISLADA)",
            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
          )
          Text(
            text = formatClpCurrency(wallet.balanceClp),
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Black),
            color = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
        Icon(
          imageVector = Icons.Rounded.AccountBalanceWallet,
          contentDescription = "Billetera Demo",
          tint = MaterialTheme.colorScheme.primary,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(
          text = "Abonado: ${formatClpCurrency(wallet.totalCreditedClp)}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
        Text(
          text = "Descontado: ${formatClpCurrency(wallet.totalDebitedClp)}",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onPrimaryContainer,
        )
      }
      if (wallet.transactions.isNotEmpty()) {
        HorizontalDivider(color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.18f))
        wallet.transactions.take(5).forEach { tx ->
          val isCredit = tx.type == "ANTICIPO_APROBADO"
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = tx.note,
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(8.dp))
            Text(
              text = "${if (isCredit) "+" else "-"}${formatClpCurrency(tx.amountClp)}",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
              color = if (isCredit) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            )
          }
        }
      }
    }
  }
}

@Composable
internal fun DemoRejectionNoticesCard(
  notices: List<DemoRejectionNotice>,
  onClear: () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Rechazos notificados a la cadena (${notices.size})",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onErrorContainer,
        )
        TextButton(onClick = onClear) { Text("Limpiar") }
      }
      notices.take(4).forEach { n ->
        Text(
          text = "• [${n.stage}] ${n.comment} — Notificados: ${n.chainEmails.joinToString(", ")}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onErrorContainer,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DemoAdvanceBlockCard(
  demo: ExpenseDemoState,
  amountDraft: String,
  onAmountChange: (String) -> Unit,
  projectDraft: String,
  onProjectChange: (String) -> Unit,
  reasonDraft: String,
  onReasonChange: (String) -> Unit,
  isSending: Boolean,
  onRewindStep: () -> Unit,
  onCreateQuickSig: () -> Unit,
  onCreateDrawSig: () -> Unit,
  onSupervisorApproveQuick: () -> Unit,
  onSupervisorApproveDraw: () -> Unit,
  onRejectStage: (String) -> Unit,
  onSendToFinance: () -> Unit,
  onSkipFinanceEmail: () -> Unit,
  onFinanceApproveQuick: () -> Unit,
  onFinanceApproveDraw: () -> Unit,
  onSendToAccounting: () -> Unit,
  onSkipAccountingEmail: () -> Unit,
  onAccountingApproveAndCredit: () -> Unit,
) {
  val adv = demo.advance
  Card(
    shape = RoundedCornerShape(18.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Bloque A · Anticipo (Pasos 1-5)",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
          modifier = Modifier.weight(1f),
        )
        if (adv != null) {
          TextButton(
            onClick = onRewindStep,
            modifier = Modifier.testTag("demo_adv_rewind_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("Paso anterior")
          }
        }
      }

      if (adv == null || adv.status.startsWith("RECHAZADA_")) {
        OutlinedTextField(
          value = amountDraft,
          onValueChange = onAmountChange,
          label = { Text("Monto anticipo CLP") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("demo_adv_amount_input"),
        )
        OutlinedTextField(
          value = projectDraft,
          onValueChange = onProjectChange,
          label = { Text("Proyecto / Parque") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = reasonDraft,
          onValueChange = onReasonChange,
          label = { Text("Motivo del anticipo") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = onCreateQuickSig,
            modifier = Modifier.testTag("demo_create_advance_quick_button"),
          ) {
            Text("1. Crear Anticipo (firma rápida)")
          }
          OutlinedButton(
            onClick = onCreateDrawSig,
            modifier = Modifier.testTag("demo_create_advance_draw_button"),
          ) {
            Icon(Icons.Rounded.Draw, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("Dibujar firma")
          }
        }
      } else {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceVariant,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Text(
              text = "${formatClpCurrency(adv.amount)} · ${adv.projectName}",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = "Motivo: ${adv.reason}",
              style = MaterialTheme.typography.bodySmall,
            )
            Text(
              text = "Firmas: Trabajador ✓ · Sup. ${if (adv.approverSignatureDataUrl.isNotBlank()) "✓" else "⏳"} · Fin. ${if (adv.financeSignatureDataUrl.isNotBlank()) "✓" else "⏳"} · Cont. ${if (adv.walletCredited) "✓" else "⏳"}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }

        when (adv.status) {
          "PENDIENTE_SUPERVISOR" -> {
            Text(
              text = "Paso 2 · Rol Supervisor: revisa la solicitud, estampa la 2ª firma o prueba un rechazo en cadena.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onSupervisorApproveQuick,
                modifier = Modifier.testTag("demo_sup_approve_adv_button"),
              ) {
                Text("2. Aprobar y Firmar (2ª firma)")
              }
              OutlinedButton(onClick = onSupervisorApproveDraw) {
                Text("Dibujar 2ª firma")
              }
              OutlinedButton(
                onClick = { onRejectStage("SUPERVISOR") },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
              ) {
                Text("Rechazar")
              }
            }
          }
          "APROBADA_SUPERVISOR_POR_ENVIAR" -> {
            Text(
              text = "Paso 3 · Envía el correo real a Finanzas (Excel 2 firmas) o salta el correo para avanzar sin saturar tu bandeja.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onSendToFinance,
                enabled = !isSending,
                modifier = Modifier.testTag("demo_send_finance_email_button"),
              ) {
                Icon(Icons.Rounded.Send, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("3. Enviar correo a Finanzas")
              }
              OutlinedButton(
                onClick = onSkipFinanceEmail,
                modifier = Modifier.testTag("demo_skip_adv_finance_email_button"),
              ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Saltar correo")
              }
            }
          }
          "ENVIADA_A_FINANZAS" -> {
            Text(
              text = "Paso 4 · Rol Jefa de Finanzas: estampa la 3ª firma o simula rechazo.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onFinanceApproveQuick,
                modifier = Modifier.testTag("demo_fin_approve_adv_button"),
              ) {
                Text("4a. Firmar Finanzas (3ª firma)")
              }
              OutlinedButton(onClick = onFinanceApproveDraw) {
                Text("Dibujar 3ª firma")
              }
              OutlinedButton(
                onClick = { onRejectStage("FINANZAS") },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
              ) {
                Text("Rechazar Finanzas")
              }
            }
          }
          "APROBADA_FINANZAS_POR_ENVIAR" -> {
            Text(
              text = "Paso 4b · Envía correo real a Contabilidad (Excel 3 firmas) o salta el correo para avanzar rápido.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onSendToAccounting,
                enabled = !isSending,
                modifier = Modifier.testTag("demo_send_accounting_email_button"),
              ) {
                Icon(Icons.Rounded.Send, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("4b. Enviar correo a Contabilidad")
              }
              OutlinedButton(
                onClick = onSkipAccountingEmail,
                modifier = Modifier.testTag("demo_skip_adv_accounting_email_button"),
              ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Saltar correo")
              }
            }
          }
          "ENVIADA_A_CONTABILIDAD" -> {
            Text(
              text = "Paso 5 · Rol Jefa de Contabilidad: aprueba el anticipo y abona +${formatClpCurrency(adv.amount)} a tu Billetera Demo.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onAccountingApproveAndCredit,
                modifier = Modifier.testTag("demo_acc_credit_button"),
              ) {
                Text("5. Contabilizar y Abonar +${formatClpCurrency(adv.amount)}")
              }
              OutlinedButton(
                onClick = { onRejectStage("CONTABILIDAD") },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
              ) {
                Text("Rechazar Contabilidad")
              }
            }
          }
          "CONTABILIZADA_APROBADA" -> {
            Text(
              text = "✅ Anticipo contabilizado y abonado. Continúa en Bloque B (o usa 'Paso anterior' para revertir el abono).",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DemoReportBlockCard(
  demo: ExpenseDemoState,
  isSending: Boolean,
  onRewindStep: () -> Unit,
  onLoadSampleItemsAndPhotos: () -> Unit,
  onAddRealisticItem: () -> Unit,
  onEditItem: (ExpenseReportItem) -> Unit,
  onDeleteItem: (String) -> Unit,
  onPickRealPhoto: () -> Unit,
  onRemovePhoto: (String) -> Unit,
  onSubmitWorkerReportQuick: () -> Unit,
  onSubmitWorkerReportDraw: () -> Unit,
  onSupervisorApproveReportQuick: () -> Unit,
  onSupervisorApproveReportDraw: () -> Unit,
  onSendReportToFinance: () -> Unit,
  onSkipReportFinanceEmail: () -> Unit,
  onFinanceApproveReportQuick: () -> Unit,
  onFinanceApproveReportDraw: () -> Unit,
  onSendReportToAccounting: () -> Unit,
  onSkipReportAccountingEmail: () -> Unit,
  onAccountingApproveAndDebit: () -> Unit,
  onRejectReportStage: (String) -> Unit,
  onSendFinalReportEmail: () -> Unit,
  onStartNewReportKeepingWallet: () -> Unit,
) {
  val rep = demo.report
  val total = rep?.totalAmount ?: 0.0
  val walletApp = computeWalletApplication(demo.wallet.balanceClp, total)
  val canEditItems = rep == null || rep.authStatus == "BORRADOR" || rep.authStatus.startsWith("RECHAZADA_")

  Card(
    shape = RoundedCornerShape(18.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = "Bloque B · Rendición (Pasos 6-9)",
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
          modifier = Modifier.weight(1f),
        )
        if (rep != null && rep.authStatus != "BORRADOR") {
          TextButton(
            onClick = onRewindStep,
            modifier = Modifier.testTag("demo_rep_rewind_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("Paso anterior")
          }
        }
      }

      if (rep != null && rep.authStatus.startsWith("RECHAZADA_")) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.errorContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = "Rendición rechazada (${rep.authStatus.removePrefix("RECHAZADA_")})",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Text(
              text = "Motivo: ${rep.rejectionComment.ifBlank { "Sin detalle" }} · No se descontó nada de tu Billetera Demo. Edita y reenvía.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onErrorContainer,
            )
          }
        }
      }

      if (canEditItems) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Button(
            onClick = onLoadSampleItemsAndPhotos,
            modifier = Modifier.testTag("demo_load_sample_report_button"),
          ) {
            Text("6. Cargar 2 boletas + 2 fotos")
          }
          OutlinedButton(
            onClick = onAddRealisticItem,
            modifier = Modifier.testTag("demo_add_manual_item_button"),
          ) {
            Icon(Icons.Rounded.Add, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("Agregar documento")
          }
          OutlinedButton(
            onClick = onPickRealPhoto,
            modifier = Modifier.testTag("demo_pick_real_photo_button"),
          ) {
            Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
            Spacer(Modifier.width(4.dp))
            Text("Foto real (0.72)")
          }
        }
      }

      if (rep != null && rep.items.isNotEmpty()) {
        rep.items.forEachIndexed { idx, it ->
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "#${idx + 1} ${it.vendor} · ${it.docType} ${it.docNumber.ifBlank { "S/N" }}",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = "${it.date} · ${it.category} · ${it.description.ifBlank { "Sin descripción" }}",
                  style = MaterialTheme.typography.bodySmall,
                )
                Text(
                  text = "${formatClpCurrency(it.amount)} · ${if (it.hasReceipt) "Con respaldo" else "Sin respaldo"}",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              if (canEditItems) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                  IconButton(onClick = { onEditItem(it) }) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Editar documento")
                  }
                  IconButton(onClick = { onDeleteItem(it.id) }) {
                    Icon(
                      Icons.Rounded.Delete,
                      contentDescription = "Eliminar documento",
                      tint = MaterialTheme.colorScheme.error,
                    )
                  }
                }
              }
            }
          }
        }

        // Auto-apply Wallet projection / result
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.secondaryContainer,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(11.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
          ) {
            Text(
              text = if (rep.walletDebited) {
                "Descuento aplicado por Contabilidad"
              } else {
                "Proyección con Billetera Demo (se descuenta recién en Paso 9 · Contabilidad)"
              },
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = if (rep.walletDebited) {
                "Descontado: -${formatClpCurrency(rep.debitedAmount)} · Remanente: ${formatClpCurrency(rep.remainingWalletBalance)} · A reembolsar: ${formatClpCurrency(rep.reimbursableDifference)}"
              } else {
                "Total: ${formatClpCurrency(total)} · A descontar: ${formatClpCurrency(walletApp.appliedFromWallet)} · Remanente: ${formatClpCurrency(walletApp.remainingWalletBalance)} · Reembolso: ${formatClpCurrency(walletApp.reimbursableDifference)}"
              },
              style = MaterialTheme.typography.bodySmall,
            )
            Text(
              text = "Firmas: Trabajador ${if (rep.workerSignatureDataUrl.isNotBlank()) "✓" else "⏳"} · Sup. ${if (rep.approverSignatureDataUrl.isNotBlank()) "✓" else "⏳"} · Fin. ${if (rep.financeSignatureDataUrl.isNotBlank()) "✓" else "⏳"} · Cont. ${if (rep.walletDebited) "✓" else "⏳"}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }

      if (demo.photos.isNotEmpty()) {
        Text(
          text = "Comprobantes adjuntos (${demo.photos.size} foto(s) JPEG 0.72):",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        )
        demo.photos.forEach { ph ->
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text(
                text = "#${ph.itemNumber} ${ph.fileName} (${(ph.sizeBytes / 1024L).coerceAtLeast(1L)} KB · ${if (ph.isSample) "Demo" else "Real"})",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.weight(1f),
              )
              if (canEditItems) {
                IconButton(onClick = { onRemovePhoto(ph.id) }) {
                  Icon(Icons.Rounded.Close, contentDescription = "Quitar foto")
                }
              }
            }
          }
        }
      }

      if (rep != null && rep.items.isNotEmpty()) {
        when {
          canEditItems -> {
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onSubmitWorkerReportQuick,
                modifier = Modifier.testTag("demo_submit_report_button"),
              ) {
                Text("6b. Firmar y Enviar a Supervisor")
              }
              OutlinedButton(onClick = onSubmitWorkerReportDraw) {
                Text("Dibujar firma")
              }
            }
          }
          rep.authStatus == "PENDIENTE_SUPERVISOR" -> {
            Text(
              text = "Paso 7a · Rol Supervisor: revisa las boletas y firma (aún NO descuenta billetera) o rechaza.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onSupervisorApproveReportQuick,
                modifier = Modifier.testTag("demo_approve_report_sup_button"),
              ) {
                Text("7a. Firmar Supervisor (sin descontar)")
              }
              OutlinedButton(onClick = onSupervisorApproveReportDraw) {
                Text("Dibujar firma Sup.")
              }
              OutlinedButton(
                onClick = { onRejectReportStage("SUPERVISOR") },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("demo_reject_report_sup_button"),
              ) {
                Text("Rechazar")
              }
            }
          }
          rep.authStatus == "APROBADA_SUPERVISOR_POR_ENVIAR" -> {
            Text(
              text = "Paso 7b · Envía la rendición (Excel + ${demo.photos.size} foto/s) a Finanzas o salta el correo para pasar directo a Finanzas.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onSendReportToFinance,
                enabled = !isSending,
                modifier = Modifier.testTag("demo_send_rep_finance_button"),
              ) {
                Icon(Icons.Rounded.Send, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("7b. Enviar correo a Finanzas")
              }
              OutlinedButton(
                onClick = onSkipReportFinanceEmail,
                modifier = Modifier.testTag("demo_skip_rep_finance_button"),
              ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Saltar correo")
              }
            }
          }
          rep.authStatus == "ENVIADA_A_FINANZAS" -> {
            Text(
              text = "Paso 8a · Rol Jefa de Finanzas: recolecta la 3ª firma (aún NO descuenta billetera) o rechaza toda la cadena.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onFinanceApproveReportQuick,
                modifier = Modifier.testTag("demo_approve_report_fin_button"),
              ) {
                Text("8a. Firmar Finanzas (3ª firma)")
              }
              OutlinedButton(onClick = onFinanceApproveReportDraw) {
                Text("Dibujar 3ª firma")
              }
              OutlinedButton(
                onClick = { onRejectReportStage("FINANZAS") },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("demo_reject_report_fin_button"),
              ) {
                Text("Rechazar Finanzas")
              }
            }
          }
          rep.authStatus == "APROBADA_FINANZAS_POR_ENVIAR" -> {
            Text(
              text = "Paso 8b · Envía la rendición firmada (Excel + ${demo.photos.size} foto/s) a Contabilidad o salta el correo.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onSendReportToAccounting,
                enabled = !isSending,
                modifier = Modifier.testTag("demo_send_rep_accounting_button"),
              ) {
                Icon(Icons.Rounded.Send, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("8b. Enviar correo a Contabilidad")
              }
              OutlinedButton(
                onClick = onSkipReportAccountingEmail,
                modifier = Modifier.testTag("demo_skip_rep_accounting_button"),
              ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Saltar correo")
              }
            }
          }
          rep.authStatus == "ENVIADA_A_CONTABILIDAD" -> {
            Text(
              text = "Paso 9 · Rol Jefa de Contabilidad: al aprobar aquí se descuenta -${formatClpCurrency(walletApp.appliedFromWallet)} de la Billetera Demo (o rechaza sin descontar).",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onAccountingApproveAndDebit,
                modifier = Modifier.testTag("demo_approve_report_acc_button"),
              ) {
                Text("9. Contabilizar y Descontar (-${formatClpCurrency(walletApp.appliedFromWallet)})")
              }
              OutlinedButton(
                onClick = { onRejectReportStage("CONTABILIDAD") },
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("demo_reject_report_acc_button"),
              ) {
                Text("Rechazar Contabilidad")
              }
            }
          }
          rep.authStatus == "CONTABILIZADA_APROBADA" -> {
            Text(
              text = "✅ Rendición contabilizada y descontada de Billetera Demo. Puedes reenviar correo, deshacer con 'Paso anterior' o iniciar otra rendición con el saldo restante.",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.primary,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onSendFinalReportEmail,
                enabled = !isSending,
                modifier = Modifier.testTag("demo_send_final_report_button"),
              ) {
                Icon(Icons.Rounded.Send, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Reenviar correo final (Excel + Fotos)")
              }
              OutlinedButton(
                onClick = onStartNewReportKeepingWallet,
                modifier = Modifier.testTag("demo_new_report_keep_wallet_button"),
              ) {
                Text("Nueva rendición (${formatClpCurrency(demo.wallet.balanceClp)})")
              }
            }
          }
        }
      }
    }
  }
}

@Composable
internal fun DemoDiagnosticLogCard(
  endpoint: String,
  outboxItems: List<OutboxDispatchItem>,
  telemetry: List<ExpenseDispatchOutbox.DispatchServerTelemetry>,
  onRetryOutbox: () -> Unit,
) {
  Card(
    shape = RoundedCornerShape(18.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Spacer(Modifier.width(6.dp))
          Text(
            text = "Diagnóstico Vercel + Resend",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
          )
        }
        if (outboxItems.isNotEmpty()) {
          OutlinedButton(
            onClick = onRetryOutbox,
            modifier = Modifier.testTag("demo_retry_outbox_button"),
          ) {
            Text("Procesar cola (${outboxItems.size})")
          }
        }
      }

      Text(
        text = "Endpoint: $endpoint",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (outboxItems.isNotEmpty()) {
        outboxItems.forEach { item ->
          val statusLabel = when (item.estado) {
            EmailDispatchStatus.EN_COLA -> "En cola (sin señal)"
            EmailDispatchStatus.ENVIANDO -> "Enviando..."
            EmailDispatchStatus.ERROR -> "Error: ${item.errorMessage}"
            EmailDispatchStatus.ENVIADO -> "Enviado"
            EmailDispatchStatus.NONE -> "Pendiente"
          }
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.5f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Text(
              text = "Cola · ${item.idRendicion} → $statusLabel",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
              modifier = Modifier.padding(9.dp),
            )
          }
        }
      }

      if (telemetry.isEmpty()) {
        Text(
          text = "Aún no se han ejecutado envíos en esta sesión de prueba.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      } else {
        val fmt = SimpleDateFormat("HH:mm:ss", Locale.US)
        telemetry.take(8).forEach { log ->
          val kb = (log.totalDecodedBytes / 1024L).coerceAtLeast(0L)
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (log.ok) {
              MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
            } else {
              MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.6f)
            },
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(9.dp),
              verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              Text(
                text = "${if (log.ok) "✅" else "❌"} ${log.idRendicion} · HTTP ${log.httpStatus} · ${fmt.format(Date(log.timestampMillis))}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
              )
              if (log.ok) {
                Text(
                  text = "Resend ID: ${log.resendEmailId.ifBlank { "OK" }} · Modo: ${log.attachmentMode.ifBlank { "direct" }} · ${kb} KB",
                  style = MaterialTheme.typography.bodySmall,
                )
              } else {
                Text(
                  text = log.error.ifBlank { "Error de envío" },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.error,
                )
              }
            }
          }
        }
      }
    }
  }
}
