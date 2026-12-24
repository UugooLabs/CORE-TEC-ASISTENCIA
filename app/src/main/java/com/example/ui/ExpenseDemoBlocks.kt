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
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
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
import com.example.model.ExpenseMonthClassification
import com.example.model.ExpenseReportItem
import com.example.model.OutboxDispatchItem
import com.example.model.classifyExpenseItemMonth
import com.example.model.computeWalletApplication
import com.example.model.extractExpensePeriodMonth
import com.example.model.formatClpCurrency
import com.example.model.formatExpensePeriodMonthLabel
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
internal fun DemoWalletCard(wallet: DemoWalletState) {
  Card(
    shape = RoundedCornerShape(20.dp),
    colors = androidx.compose.material3.CardDefaults.cardColors(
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
    colors = androidx.compose.material3.CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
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
  onFinanceApproveWithProof: () -> Unit,
  onFinanceApproveQuickProof: () -> Unit,
  onSendToAccounting: () -> Unit,
  onSkipAccountingEmail: () -> Unit,
  onAccountingApproveQuick: () -> Unit,
  onAccountingApproveDraw: () -> Unit,
  onPreviewAdvancePdf: () -> Unit,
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
          text = "Bloque A · Anticipo ADM-FO-06 v02 (Pasos 1-5)",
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
              text = "Cadena: Trabajador ✓ · Sup. ${if (adv.approverSignatureDataUrl.isNotBlank()) "✓" else "⏳"} · Depósito Fin. ${if (adv.transferReceiptDataUrl.isNotBlank()) "✓" else "⏳"} · Contab. (3ª Firma) ${if (adv.accountingSignatureDataUrl.isNotBlank()) "✓" else "⏳"}",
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
              text = "Paso 3 · Envía el PDF ADM-FO-06 (2 firmas) a Finanzas o salta el correo para avanzar sin saturar tu bandeja.",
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
                Text("3. Enviar PDF a Finanzas")
              }
              OutlinedButton(
                onClick = onSkipFinanceEmail,
                modifier = Modifier.testTag("demo_skip_adv_finance_email_button"),
              ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Saltar correo")
              }
              OutlinedButton(onClick = onPreviewAdvancePdf) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Ver PDF")
              }
            }
          }
          "ENVIADA_A_FINANZAS" -> {
            Text(
              text = "Paso 4 · Rol Jefa de Finanzas (sin firma): aprueba, sube el comprobante de depósito bancario y abona de inmediato +${formatClpCurrency(adv.amount)} a tu Billetera Demo.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onFinanceApproveWithProof,
                modifier = Modifier.testTag("demo_fin_approve_adv_button"),
              ) {
                Text("4a. Subir Comprobante y Abonar +${formatClpCurrency(adv.amount)}")
              }
              OutlinedButton(onClick = onFinanceApproveQuickProof) {
                Text("Abonar c/ comprobante demo")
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
              text = "Paso 4b · Anticipo ya abonado (+${formatClpCurrency(adv.amount)}). Envía PDF ADM-FO-06 + comprobante a Contabilidad para la 3ª firma o salta el correo.",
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
                Text("4b. Enviar PDF + Depósito a Contabilidad")
              }
              OutlinedButton(
                onClick = onSkipAccountingEmail,
                modifier = Modifier.testTag("demo_skip_adv_accounting_email_button"),
              ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Saltar correo")
              }
              OutlinedButton(onClick = onPreviewAdvancePdf) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Ver PDF")
              }
            }
          }
          "ENVIADA_A_CONTABILIDAD" -> {
            Text(
              text = "Paso 5 · Rol Contabilidad: revisa el comprobante de depósito de Finanzas y estampa la 3ª firma manuscrita para contabilizar.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onAccountingApproveQuick,
                modifier = Modifier.testTag("demo_acc_credit_button"),
              ) {
                Text("5. Firmar Contabilidad (3ª firma)")
              }
              OutlinedButton(onClick = onAccountingApproveDraw) {
                Text("Dibujar 3ª firma")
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
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Text(
                text = "✅ Anticipo contabilizado con 3 firmas (Trabajador, Supervisor, Contabilidad) y comprobante de depósito en página 2 del PDF ADM-FO-06.",
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
              )
              OutlinedButton(onClick = onPreviewAdvancePdf) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Descargar / Ver PDF ADM-FO-06")
              }
            }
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
  onAutofillMissingPhotos: () -> Unit,
  onAddRealisticItem: () -> Unit,
  onEditItem: (ExpenseReportItem) -> Unit,
  onDeleteItem: (String) -> Unit,
  onPickRealPhoto: () -> Unit,
  onRemovePhoto: (String) -> Unit,
  onSubmitWorkerReportQuick: () -> Unit,
  onSubmitWorkerReportDraw: () -> Unit,
  onSupervisorApproveReportQuick: () -> Unit,
  onSupervisorApproveReportDraw: () -> Unit,
  onSendReportToAccounting: () -> Unit,
  onSkipReportAccountingEmail: () -> Unit,
  onAccountingApproveReport: () -> Unit,
  onAccountingApproveReportDraw: () -> Unit,
  onSendReportToFinance: () -> Unit,
  onSkipReportFinanceEmail: () -> Unit,
  onFinanceApproveExactOrKeep: () -> Unit,
  onFinanceApproveRequireReturn: () -> Unit,
  onFinanceApproveWithReimbursementProof: () -> Unit,
  onFinanceApproveQuickReimbursement: () -> Unit,
  onWorkerReturnWithProof: () -> Unit,
  onWorkerReturnQuick: () -> Unit,
  onSendPackageToArchive: () -> Unit,
  onSkipArchiveEmail: () -> Unit,
  onAccountingArchiveAndClose: () -> Unit,
  onRejectReportStage: (String) -> Unit,
  onPreviewReportPdfPackage: () -> Unit,
  onSendFinalReportEmail: () -> Unit,
  onStartNewReportKeepingWallet: () -> Unit,
) {
  val rep = demo.report
  val total = rep?.totalAmount ?: 0.0
  val walletApp = computeWalletApplication(demo.wallet.balanceClp, total)
  val canEditItems = rep == null || rep.authStatus == "BORRADOR" || rep.authStatus.startsWith("RECHAZADA_")
  val itemCount = rep?.items?.size ?: 0
  val hasRequiredPhotos = itemCount > 0 && demo.photos.size >= itemCount
  val swornCount = rep?.items?.count { it.isSwornDeclaration || !it.hasReceipt } ?: 0
  val priorMonthCount = rep?.items?.count {
    classifyExpenseItemMonth(it.date, rep.periodFrom, rep.periodTo) == ExpenseMonthClassification.PRIOR_MONTH_DELAYED
  } ?: 0
  val futureMonthCount = rep?.items?.count {
    classifyExpenseItemMonth(it.date, rep.periodFrom, rep.periodTo) == ExpenseMonthClassification.FUTURE_MONTH_BLOCKED
  } ?: 0
  val periodMonthLabel = rep?.let {
    formatExpensePeriodMonthLabel(extractExpensePeriodMonth(it.periodFrom, it.periodTo))
  }.orEmpty()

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
          text = "Bloque B · Rendición ADM-PR-02 (Pasos 6-10)",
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
            Text("Agregar documento / DJ")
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
          val monthCls = classifyExpenseItemMonth(it.date, rep.periodFrom, rep.periodTo)
          val flaggedDate = monthCls != ExpenseMonthClassification.IN_MONTH
          val dateTag = when (monthCls) {
            ExpenseMonthClassification.PRIOR_MONTH_DELAYED -> " (MES ANTERIOR · ATRASO)"
            ExpenseMonthClassification.FUTURE_MONTH_BLOCKED -> " (MES POSTERIOR BLOQUEADO)"
            ExpenseMonthClassification.IN_MONTH -> ""
          }
          val isDj = it.isSwornDeclaration || !it.hasReceipt
          Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (flaggedDate) {
              MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
            } else {
              MaterialTheme.colorScheme.surfaceVariant
            },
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
                  text = "${it.date}$dateTag · ${it.category} · ${it.description.ifBlank { "Sin descripción" }}",
                  style = MaterialTheme.typography.bodySmall,
                  color = if (flaggedDate) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = "${formatClpCurrency(it.amount)} · ${if (isDj) "Declaración Jurada (DJ)" else "Con respaldo tributario"}",
                  style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                  color = if (isDj) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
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

        if (canEditItems && !hasRequiredPhotos) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.tertiaryContainer,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "Fotos obligatorias: ${demo.photos.size} / $itemCount adjuntas",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onTertiaryContainer,
              )
              Text(
                text = "Todo ítem o Declaración Jurada exige foto de respaldo antes de enviar.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onTertiaryContainer,
              )
              OutlinedButton(onClick = onAutofillMissingPhotos) {
                Text("Completar fotos ejemplo faltantes")
              }
            }
          }
        }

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
                "Descuento aplicado por Finanzas (Etapa 6)"
              } else {
                "Proyección ADM-PR-02 (DEMO-REN al enviar · Contabilidad 3ª firma · Descuento en Finanzas)"
              },
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
            if (periodMonthLabel.isNotBlank()) {
              Text(
                text = "Mes a rendir (mes completo): $periodMonthLabel (${rep.periodFrom} al ${rep.periodTo})",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
            if (swornCount > 0 || priorMonthCount > 0 || futureMonthCount > 0) {
              Text(
                text = buildString {
                  append("Alertas Contabilidad: $swornCount DJ · $priorMonthCount mes anterior (atraso)")
                  if (futureMonthCount > 0) append(" · $futureMonthCount mes posterior BLOQUEADO")
                },
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.error,
              )
            }
            if (rep.rendicionNumber.isNotBlank()) {
              Text(
                text = "N° de rendición Demo (asignado al enviar): ${rep.rendicionNumber} (aislado, no consume REN reales)",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("demo_assigned_rendicion_number"),
              )
            }
            Text(
              text = if (rep.walletDebited) {
                "Descontado: -${formatClpCurrency(rep.debitedAmount)} · Remanente: ${formatClpCurrency(rep.remainingWalletBalance)} · Liquidación: ${rep.settlementType.ifBlank { "-" }}"
              } else {
                "Total: ${formatClpCurrency(total)} · A descontar: ${formatClpCurrency(walletApp.appliedFromWallet)} · Remanente: ${formatClpCurrency(walletApp.remainingWalletBalance)} · Reembolso: ${formatClpCurrency(walletApp.reimbursableDifference)}"
              },
              style = MaterialTheme.typography.bodySmall,
            )
            Text(
              text = "Cadena: Trab. ${if (rep.workerSignatureDataUrl.isNotBlank()) "✓" else "⏳"} → Sup. ${if (rep.approverSignatureDataUrl.isNotBlank()) "✓" else "⏳"} → Contab. (3ª) ${if (rep.accountingSignatureDataUrl.isNotBlank()) "✓" else "⏳"} → Fin. ${if (rep.financeStatus == "APROBADA_FINANZAS") "✓" else "⏳"} → Archivo ${if (rep.accountingArchiveStatus == "ARCHIVADA_CERRADA") "✓" else "⏳"}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }

      if (demo.photos.isNotEmpty()) {
        Text(
          text = "Respaldos adjuntos para PDF Documentos (${demo.photos.size} foto(s) JPEG 0.72):",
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
                enabled = hasRequiredPhotos && futureMonthCount == 0,
                modifier = Modifier.testTag("demo_submit_report_button"),
              ) {
                Text("6b. Enviar y Asignar DEMO-REN")
              }
              OutlinedButton(
                onClick = onSubmitWorkerReportDraw,
                enabled = hasRequiredPhotos && futureMonthCount == 0,
              ) {
                Text("Dibujar firma")
              }
            }
          }
          rep.authStatus == "PENDIENTE_SUPERVISOR" -> {
            Text(
              text = "Paso 7a · Rol Supervisor V°B°: revisa las boletas y firma (aún NO descuenta billetera) o rechaza.",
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
              text = "Paso 7b · Envía los PDFs (_firmas.pdf + _documentos.pdf) a Contabilidad (Etapa 5) o salta el correo.",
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
                Text("7b. Enviar PDFs a Contabilidad")
              }
              OutlinedButton(
                onClick = onSkipReportAccountingEmail,
                modifier = Modifier.testTag("demo_skip_rep_accounting_button"),
              ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Saltar correo")
              }
              OutlinedButton(onClick = onPreviewReportPdfPackage) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Ver PDFs")
              }
            }
          }
          rep.authStatus == "PENDIENTE_CONTABILIDAD" -> {
            Text(
              text = "Paso 8a · Rol Contabilidad (Etapa 5): valida documentos, fechas y DJ, y estampa la 3ª firma manuscrita (sin descontar billetera todavía).",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onAccountingApproveReport,
                modifier = Modifier.testTag("demo_approve_report_acc_button"),
              ) {
                Text("8a. Contabilidad Conforme (3ª firma)")
              }
              OutlinedButton(onClick = onAccountingApproveReportDraw) {
                Text("Dibujar 3ª firma")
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
          rep.authStatus == "CONFORME_CONTABILIDAD_POR_ENVIAR" -> {
            Text(
              text = "Paso 8b · Envía la rendición con ${rep.rendicionNumber} (3 firmas en PDF) a Jefa de Finanzas o salta el correo.",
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
                Text("8b. Enviar PDFs a Finanzas")
              }
              OutlinedButton(
                onClick = onSkipReportFinanceEmail,
                modifier = Modifier.testTag("demo_skip_rep_finance_button"),
              ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Saltar correo")
              }
              OutlinedButton(onClick = onPreviewReportPdfPackage) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Ver PDFs")
              }
            }
          }
          rep.authStatus == "PENDIENTE_FINANZAS" -> {
            Text(
              text = "Paso 9 · Rol Jefa de Finanzas (sin firma): aprueba la liquidación, descuenta -${formatClpCurrency(walletApp.appliedFromWallet)} de la Billetera Demo y resuelve reembolso / devolución.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              when {
                walletApp.reimbursableDifference > 0.0 -> {
                  Button(
                    onClick = onFinanceApproveWithReimbursementProof,
                    modifier = Modifier.testTag("demo_approve_report_fin_button"),
                  ) {
                    Text("9. Aprobar Finanzas + Adjuntar Reembolso (-${formatClpCurrency(walletApp.appliedFromWallet)})")
                  }
                  OutlinedButton(onClick = onFinanceApproveQuickReimbursement) {
                    Text("Aprobar c/ comprobante demo")
                  }
                }
                walletApp.remainingWalletBalance > 0.0 -> {
                  Button(
                    onClick = onFinanceApproveExactOrKeep,
                    modifier = Modifier.testTag("demo_approve_report_fin_button"),
                  ) {
                    Text("9a. Aprobar y Mantener Saldo en Billetera (-${formatClpCurrency(walletApp.appliedFromWallet)})")
                  }
                  OutlinedButton(
                    onClick = onFinanceApproveRequireReturn,
                    modifier = Modifier.testTag("demo_approve_report_fin_return_button"),
                  ) {
                    Text("9b. Aprobar y Exigir Devolución (${formatClpCurrency(walletApp.remainingWalletBalance)})")
                  }
                }
                else -> {
                  Button(
                    onClick = onFinanceApproveExactOrKeep,
                    modifier = Modifier.testTag("demo_approve_report_fin_button"),
                  ) {
                    Text("9. Aprobar Finanzas y Descontar (-${formatClpCurrency(walletApp.appliedFromWallet)})")
                  }
                }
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
          rep.authStatus == "PENDIENTE_DEVOLUCION_TRABAJADOR" -> {
            Text(
              text = "Paso 9c · Rol Trabajador (Devolución Etapa 7): firma la devolución y adjunta comprobante bancario por ${formatClpCurrency(rep.returnRequestedAmount)}. Pasa directo a Archivo Contabilidad (c/c Finanzas) con el paquete mensual del mes.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onWorkerReturnWithProof,
                modifier = Modifier.testTag("demo_worker_return_button"),
              ) {
                Text("9c. Firmar Devolución + Adjuntar Comprobante")
              }
              OutlinedButton(onClick = onWorkerReturnQuick) {
                Text("Devolución rápida + Enviar Archivo")
              }
            }
          }
          rep.authStatus == "APROBADA_FINANZAS_POR_ENVIAR" -> {
            Text(
              text = "Paso 9e · Envía el paquete PDF mensual completo (todos los anticipos y rendiciones del mes) a Contabilidad Archivo (Etapa 8) o salta el correo.",
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onSendPackageToArchive,
                enabled = !isSending,
                modifier = Modifier.testTag("demo_send_rep_archive_button"),
              ) {
                Icon(Icons.Rounded.Send, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("9e. Enviar Paquete Mensual a Archivo")
              }
              OutlinedButton(
                onClick = onSkipArchiveEmail,
                modifier = Modifier.testTag("demo_skip_rep_archive_button"),
              ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Saltar correo")
              }
              OutlinedButton(onClick = onPreviewReportPdfPackage) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Ver Paquete PDF")
              }
            }
          }
          rep.authStatus == "PENDIENTE_ARCHIVO" -> {
            Text(
              text = if (rep.returnStatus == "DEVOLUCION_ENVIADA") {
                "Paso 10 · Devolución del trabajador recibida (notificada con copia a Finanzas). Contabilidad Archivo marca Archivada y Cerrada."
              } else {
                "Paso 10 · Rol Contabilidad Archivo y Cierre (Etapa 8): revisa el paquete PDF mensual completo y marca la rendición como Archivada y Cerrada."
              },
              style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = onAccountingArchiveAndClose,
                modifier = Modifier.testTag("demo_archive_close_button"),
              ) {
                Text("10. Archivar y Cerrar Rendición (Etapa 8)")
              }
              OutlinedButton(onClick = onPreviewReportPdfPackage) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Ver Paquete PDF")
              }
            }
          }
          rep.authStatus == "ARCHIVADA_CERRADA" -> {
            Text(
              text = "✅ Rendición Archivada y Cerrada según ADM-PR-02. Puedes reenviar el paquete PDF final, descargarlo o iniciar otra rendición con tu saldo.",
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
                Text("Reenviar Paquete PDF Final")
              }
              OutlinedButton(onClick = onPreviewReportPdfPackage) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(4.dp))
                Text("Ver / Compartir PDFs")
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
  onClearDemoQueue: (() -> Unit)? = null,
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
        Row(
          modifier = Modifier.weight(1f),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Icon(Icons.Rounded.CloudDone, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
          Spacer(Modifier.width(6.dp))
          Text(
            text = "Diagnóstico Vercel + Resend (100% PDF)",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.ExtraBold),
          )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
          if (outboxItems.isNotEmpty()) {
            OutlinedButton(
              onClick = onRetryOutbox,
              modifier = Modifier.testTag("demo_retry_outbox_button"),
            ) {
              Text("Procesar (${outboxItems.size})")
            }
          }
          if ((outboxItems.isNotEmpty() || telemetry.isNotEmpty()) && onClearDemoQueue != null) {
            OutlinedButton(
              onClick = onClearDemoQueue,
              modifier = Modifier.testTag("demo_clear_outbox_button"),
            ) {
              Text("Limpiar")
            }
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
