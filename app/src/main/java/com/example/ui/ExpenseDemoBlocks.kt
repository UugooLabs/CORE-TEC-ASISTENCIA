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
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Send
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
      notices.take(3).forEach { n ->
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
  onCreateQuickSig: () -> Unit,
  onCreateDrawSig: () -> Unit,
  onSupervisorApproveQuick: () -> Unit,
  onSupervisorApproveDraw: () -> Unit,
  onRejectStage: (String) -> Unit,
  onSendToFinance: () -> Unit,
  onFinanceApproveQuick: () -> Unit,
  onFinanceApproveDraw: () -> Unit,
  onSendToAccounting: () -> Unit,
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
      Text(
        text = "Bloque A · Ruta de Anticipo (Pasos 1 al 5)",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
      )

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
              text = "Estado actual: ${adv.status}",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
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
                Text("Probar Rechazo")
              }
            }
          }
          "APROBADA_SUPERVISOR_POR_ENVIAR" -> {
            Text(
              text = "Paso 3 · Envío real vía Vercel + Resend con Excel de 2 firmas a ${demo.testEmail}.",
              style = MaterialTheme.typography.bodySmall,
            )
            Button(
              onClick = onSendToFinance,
              enabled = !isSending,
              modifier = Modifier.testTag("demo_send_finance_email_button"),
            ) {
              Icon(Icons.Rounded.Send, contentDescription = null)
              Spacer(Modifier.width(6.dp))
              Text("3. Enviar correo real a Finanzas (Excel 2 firmas)")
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
              text = "Paso 4b · Enviar correo real a Contabilidad con Excel de 3 firmas.",
              style = MaterialTheme.typography.bodySmall,
            )
            Button(
              onClick = onSendToAccounting,
              enabled = !isSending,
              modifier = Modifier.testTag("demo_send_accounting_email_button"),
            ) {
              Icon(Icons.Rounded.Send, contentDescription = null)
              Spacer(Modifier.width(6.dp))
              Text("4b. Enviar correo real a Contabilidad (Excel 3 firmas)")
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
              text = "✅ Anticipo contabilizado y acreditado en tu Billetera Demo. Continúa en el Bloque B.",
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
  onLoadSampleItemsAndPhotos: () -> Unit,
  onAddManualItem: () -> Unit,
  onPickRealPhoto: () -> Unit,
  onRemovePhoto: (String) -> Unit,
  onSubmitWorkerReportQuick: () -> Unit,
  onSubmitWorkerReportDraw: () -> Unit,
  onSupervisorApproveReportQuick: () -> Unit,
  onSupervisorApproveReportDraw: () -> Unit,
  onSupervisorRejectReport: () -> Unit,
  onSendFinalReportEmail: () -> Unit,
) {
  val rep = demo.report
  val total = rep?.totalAmount ?: 0.0
  val walletApp = computeWalletApplication(demo.wallet.balanceClp, total)

  Card(
    shape = RoundedCornerShape(18.dp),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = "Bloque B · Rendición + Fotos + Correo (Pasos 6 al 8)",
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.ExtraBold),
      )

      FlowRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Button(
          onClick = onLoadSampleItemsAndPhotos,
          modifier = Modifier.testTag("demo_load_sample_report_button"),
        ) {
          Text("6. Cargar 2 boletas + 2 fotos ejemplo")
        }
        OutlinedButton(
          onClick = onAddManualItem,
          modifier = Modifier.testTag("demo_add_manual_item_button"),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null)
          Spacer(Modifier.width(4.dp))
          Text("Boleta manual")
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
                .padding(horizontal = 10.dp, vertical = 8.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "#${idx + 1} ${it.vendor} · ${it.docType} ${it.docNumber}",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = "${it.category} · ${it.description}",
                  style = MaterialTheme.typography.bodySmall,
                )
              }
              Text(
                text = formatClpCurrency(it.amount),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.primary,
              )
            }
          }
        }

        // Auto-apply Wallet preview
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
              text = "Cálculo automático con Billetera Demo",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = "Total rendido: ${formatClpCurrency(total)} · Aplicado de billetera: ${formatClpCurrency(walletApp.appliedFromWallet)}",
              style = MaterialTheme.typography.bodySmall,
            )
            Text(
              text = "Saldo remanente tras aprobar: ${formatClpCurrency(walletApp.remainingWalletBalance)} · A reembolsar: ${formatClpCurrency(walletApp.reimbursableDifference)}",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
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
              IconButton(onClick = { onRemovePhoto(ph.id) }) {
                Icon(Icons.Rounded.Close, contentDescription = "Quitar foto")
              }
            }
          }
        }
      }

      if (rep != null && rep.items.isNotEmpty()) {
        when (rep.authStatus) {
          "BORRADOR", "RECHAZADA" -> {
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
          "PENDIENTE" -> {
            Text(
              text = "Paso 7 · Rol Supervisor: aprobar descontará automáticamente de tu Billetera Demo conservando el remanente.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onSupervisorApproveReportQuick,
                modifier = Modifier.testTag("demo_approve_report_button"),
              ) {
                Text("7. Aprobar y Descontar Billetera Demo")
              }
              OutlinedButton(onClick = onSupervisorApproveReportDraw) {
                Text("Dibujar firma Sup.")
              }
              OutlinedButton(
                onClick = onSupervisorRejectReport,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
              ) {
                Text("Rechazar")
              }
            }
          }
          "APROBADA" -> {
            Text(
              text = "Paso 8 · Envío real con Excel oficial (col. D oculta + 2 firmas) + ${demo.photos.size} foto(s) comprimida(s) + CC a ${demo.testEmail}.",
              style = MaterialTheme.typography.bodySmall,
            )
            Button(
              onClick = onSendFinalReportEmail,
              enabled = !isSending,
              modifier = Modifier.testTag("demo_send_final_report_button"),
            ) {
              Icon(Icons.Rounded.Send, contentDescription = null)
              Spacer(Modifier.width(6.dp))
              Text("8. Enviar Rendición Real (Excel + Fotos)")
            }
            if (rep.sentStatus == "ENVIADO") {
              Text(
                text = "✅ Último envío despachado: ${rep.dispatchId}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
              )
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
