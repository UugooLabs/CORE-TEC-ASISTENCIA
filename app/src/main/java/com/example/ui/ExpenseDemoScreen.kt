package com.example.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ExpenseDispatchOutbox
import com.example.export.ExpenseAdvanceExcelExporter
import com.example.export.ExpensePhotoHelper
import com.example.export.ExpenseReportExcelExporter
import com.example.model.DemoReceiptPhoto
import com.example.model.ExpenseDemoAssets
import com.example.model.ExpenseDemoReducer
import com.example.model.ExpenseDemoState
import com.example.model.ExpenseDemoStorage
import com.example.model.ExpenseReportItem
import com.example.model.currentTodayDateKey
import com.example.model.formatClpCurrency
import com.example.ui.components.ExpenseItemEditorDialog
import com.example.ui.components.SignaturePadDialog
import java.io.File
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

private enum class DemoSigTarget {
  ADVANCE_WORKER,
  ADVANCE_SUPERVISOR,
  ADVANCE_FINANCE,
  REPORT_WORKER,
  REPORT_SUPERVISOR,
  REPORT_FINANCE,
}

private data class DemoRejectPrompt(
  val isAdvance: Boolean,
  val stage: String,
)

@Composable
fun ExpenseDemoSandboxTab(
  userId: String,
  userDisplayName: String,
  userEmail: String,
  workerRut: String,
  workerRole: String,
  defaultProjectName: String,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()

  val initialFallback = remember(userEmail, userDisplayName, workerRut, workerRole, defaultProjectName) {
    ExpenseDemoReducer.createEmpty(
      userEmail = userEmail,
      userName = userDisplayName,
      workerRut = workerRut,
      workerRole = workerRole,
      defaultProjectName = defaultProjectName,
    )
  }

  var demo by remember { mutableStateOf(ExpenseDemoStorage.load(context, initialFallback)) }
  var emailDraft by remember(demo.testEmail) { mutableStateOf(demo.testEmail) }
  var advAmountDraft by remember { mutableStateOf("150000") }
  var advProjectDraft by remember(demo.defaultProjectName) { mutableStateOf(demo.defaultProjectName) }
  var advReasonDraft by remember { mutableStateOf("Peajes, combustible y alimentación en terreno (Demo)") }
  var sigTarget by remember { mutableStateOf<DemoSigTarget?>(null) }
  var rejectPrompt by remember { mutableStateOf<DemoRejectPrompt?>(null) }
  var showItemEditor by remember { mutableStateOf(false) }
  var editingDemoItem by remember { mutableStateOf<ExpenseReportItem?>(null) }
  var isSending by remember { mutableStateOf(false) }

  val outboxItems by ExpenseDispatchOutbox.items.collectAsStateWithLifecycle()
  val telemetryList by ExpenseDispatchOutbox.telemetry.collectAsStateWithLifecycle()
  val simulatedOffline by ExpenseDispatchOutbox.simulatedOfflineMode.collectAsStateWithLifecycle()

  LaunchedEffect(Unit) {
    ExpenseDispatchOutbox.initialize(context.applicationContext)
  }

  fun commitDemo(next: ExpenseDemoState) {
    demo = next
    scope.launch(Dispatchers.IO) {
      ExpenseDemoStorage.save(context.applicationContext, next)
    }
  }

  fun toast(msg: String) {
    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
  }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    scope.launch {
      val nextIdx = demo.photos.size + 1
      val result = withContext(Dispatchers.IO) {
        ExpensePhotoHelper.stampAndSaveReceiptPhoto(
          context = context.applicationContext,
          sourceUri = uri,
          itemNumber = nextIdx,
          reportSlug = "demo",
        )
      }
      result.onSuccess { stamped ->
        val file = File(stamped.photo.filePath)
        val demoPhoto = DemoReceiptPhoto(
          id = "demo_real_${System.currentTimeMillis()}_$nextIdx",
          itemNumber = nextIdx,
          fileName = file.name,
          localPath = file.absolutePath,
          sizeBytes = file.length(),
          isSample = false,
        )
        commitDemo(demo.copy(photos = demo.photos + demoPhoto))
        toast("Foto real #$nextIdx comprimida (1200px JPEG 0.72)")
      }.onFailure { err ->
        toast("No se pudo comprimir foto: ${err.localizedMessage ?: "error"}")
      }
    }
  }

  fun dispatchDemoAdvanceEmail(stage: String) {
    val adv = demo.advance ?: return
    val recipient = demo.testEmail.trim().lowercase(Locale.ROOT)
    if (recipient.isBlank() || !recipient.contains("@")) {
      toast("Configura un correo de prueba válido primero")
      return
    }
    isSending = true
    scope.launch {
      try {
        val dispatchId = ExpenseDemoReducer.generateDemoDispatchId(isAdvance = true)
        val asModel = adv.toExpenseAdvanceRequest(recipient)
        val excelFile = withContext(Dispatchers.IO) {
          ExpenseAdvanceExcelExporter.writeWorkbookToCache(
            context = context.applicationContext,
            advance = asModel,
            fileName = "DEMO_${stage}_Solicitud_Anticipo_${dispatchId}.xlsx",
          )
        }
        val stageLabel = if (stage == "accounting") "Contabilidad (3 firmas)" else "Finanzas (2 firmas)"
        val subject = "[PRUEBA DEMO] [$dispatchId] Solicitud de Anticipo ($stageLabel) - ${adv.requesterName} - ${adv.projectName}"
        val resumen = JSONObject().apply {
          put("montoTotal", adv.amount)
          put("motivo", adv.reason)
          put("proyecto", adv.projectName)
          put("etapa", stageLabel)
          put("isDemo", true)
        }.toString()

        ExpenseDispatchOutbox.enqueue(
          context = context.applicationContext,
          idRendicion = dispatchId,
          docType = "ANTICIPO",
          advanceStage = stage,
          sourceRecordId = adv.id,
          requesterUid = userId,
          nombreTrabajador = adv.requesterName,
          correoTrabajador = recipient,
          proyecto = adv.projectName,
          correoDestino = recipient,
          ccEmails = recipient,
          asunto = subject,
          resumenJson = resumen,
          excelSourceFile = excelFile,
          photoSourceFiles = emptyList(),
        )

        val updated = if (stage == "accounting") {
          ExpenseDemoReducer.markAdvanceSentToAccounting(demo, dispatchId = dispatchId)
        } else {
          ExpenseDemoReducer.markAdvanceSentToFinance(demo, dispatchId = dispatchId)
        }
        commitDemo(updated)

        if (simulatedOffline || !ExpenseDispatchOutbox.isNetworkOnline(context.applicationContext)) {
          toast("En cola offline ($dispatchId). Se enviará al recuperar señal.")
        } else {
          toast("Enviando correo real $dispatchId vía Vercel + Resend…")
          val sentCount = ExpenseDispatchOutbox.procesarColaPendiente(context.applicationContext)
          if (sentCount > 0) {
            toast("Correo $dispatchId enviado correctamente a $recipient")
          }
        }
      } catch (err: Exception) {
        toast("Error al preparar envío: ${err.localizedMessage ?: "error"}")
      } finally {
        isSending = false
      }
    }
  }

  fun dispatchDemoReportEmail(stage: String) {
    val rep = demo.report ?: return
    val recipient = demo.testEmail.trim().lowercase(Locale.ROOT)
    if (recipient.isBlank() || !recipient.contains("@")) {
      toast("Configura un correo de prueba válido primero")
      return
    }
    isSending = true
    scope.launch {
      try {
        val dispatchId = ExpenseDemoReducer.generateDemoDispatchId(isAdvance = false)
        val asModel = rep.toExpenseReport()
        val workerSigBytes = ExpenseReportExcelExporter.decodePngDataUrl(rep.workerSignatureDataUrl)
        val supSigBytes = ExpenseReportExcelExporter.decodePngDataUrl(rep.approverSignatureDataUrl)
        val excelFile = withContext(Dispatchers.IO) {
          ExpenseReportExcelExporter.writeWorkbookToCache(
            context = context.applicationContext,
            report = asModel,
            signaturePngBytes = workerSigBytes,
            supervisorSignaturePngBytes = supSigBytes,
            authorizationStatus = rep.authStatus,
            authorizationDateIso = rep.resolvedDateIso,
            approverName = rep.approverName,
            fileName = "DEMO_${stage}_Rendicion_Gastos_${dispatchId}.xlsx",
          )
        }
        val photoFiles = demo.photos.map { File(it.localPath) }.filter { it.exists() }
        val stageLabel = when (stage) {
          "finance" -> "Finanzas"
          "accounting" -> "Contabilidad"
          else -> "Comprobante Final"
        }
        val subject = "[PRUEBA DEMO] [$dispatchId] Rendición de cuentas ($stageLabel) - ${rep.workerName} - ${rep.projectName}"
        val itemsArr = JSONArray().apply {
          rep.items.forEach { it ->
            put(
              JSONObject().apply {
                put("fecha", it.date)
                put("tipoDoc", it.docType)
                put("nroDoc", it.docNumber)
                put("proveedor", it.vendor)
                put("categoria", it.category)
                put("descripcion", it.description)
                put("monto", it.amount)
              },
            )
          }
        }
        val resumen = JSONObject().apply {
          put("montoTotal", rep.totalAmount)
          put("anticipoAplicado", rep.appliedFromWallet)
          put("saldoRestanteBilletera", rep.remainingWalletBalance)
          put("montoAReembolsar", rep.reimbursableDifference)
          put("cantidadDocumentos", rep.items.size)
          put("cantidadFotos", photoFiles.size)
          put("etapa", stageLabel)
          put("detalle", itemsArr)
          put("isDemo", true)
        }.toString()

        ExpenseDispatchOutbox.enqueue(
          context = context.applicationContext,
          idRendicion = dispatchId,
          docType = "RENDICION",
          advanceStage = if (stage == "final") "" else stage,
          sourceRecordId = rep.id,
          requesterUid = userId,
          nombreTrabajador = rep.workerName,
          correoTrabajador = recipient,
          proyecto = rep.projectName,
          correoDestino = recipient,
          ccEmails = recipient,
          asunto = subject,
          resumenJson = resumen,
          excelSourceFile = excelFile,
          photoSourceFiles = photoFiles,
        )

        val offlineNow = simulatedOffline || !ExpenseDispatchOutbox.isNetworkOnline(context.applicationContext)
        val updatedState = when (stage) {
          "finance" -> ExpenseDemoReducer.markReportSentToFinance(demo, dispatchId = dispatchId)
          "accounting" -> ExpenseDemoReducer.markReportSentToAccounting(demo, dispatchId = dispatchId)
          else -> demo
        }.let {
          ExpenseDemoReducer.markReportSent(
            state = it,
            dispatchId = dispatchId,
            sentStatus = if (offlineNow) "EN_COLA" else "ENVIADO",
          )
        }
        commitDemo(updatedState)

        if (offlineNow) {
          toast("Rendición $dispatchId guardada en cola offline. Se enviará al recuperar señal.")
        } else {
          toast("Enviando rendición real $dispatchId con Excel + ${photoFiles.size} foto(s)…")
          val sentCount = ExpenseDispatchOutbox.procesarColaPendiente(context.applicationContext)
          if (sentCount > 0) {
            toast("Rendición $dispatchId enviada vía Resend a $recipient")
          }
        }
      } catch (err: Exception) {
        toast("Error al enviar rendición demo: ${err.localizedMessage ?: "error"}")
      } finally {
        isSending = false
      }
    }
  }

  val currentStep = remember(demo) { ExpenseDemoReducer.computeCurrentStep(demo) }
  val demoOutbox = remember(outboxItems) {
    outboxItems.filter { it.idRendicion.startsWith("TEST-", ignoreCase = true) }
  }
  val demoTelemetry = remember(telemetryList) {
    telemetryList.filter { it.idRendicion.startsWith("TEST-", ignoreCase = true) }
  }
  val stepLabels = remember {
    listOf(
      "1. Anticipo",
      "2. Sup. Ant.",
      "3. Mail Fin.",
      "4. Fin. Ant.",
      "5. Cont. (+$)",
      "6. Boletas",
      "7. Sup. Rend.",
      "8. Fin. Rend.",
      "9. Cont. (-$)",
    )
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Banner + Email Config + Offline Toggle + Reset
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
          containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
        ),
        modifier = Modifier.fillMaxWidth(),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Rounded.Science,
                contentDescription = "Modo Test Platinum",
                tint = MaterialTheme.colorScheme.tertiary,
              )
              Spacer(Modifier.width(6.dp))
              Text(
                text = "MODO TEST · SOLO PLATINUM",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                color = MaterialTheme.colorScheme.onTertiaryContainer,
              )
            }
            OutlinedButton(
              onClick = {
                ExpenseDemoStorage.clearFiles(context.applicationContext)
                ExpenseDispatchOutbox.setSimulatedOfflineMode(false)
                ExpenseDispatchOutbox.clearTelemetry()
                scope.launch {
                  ExpenseDispatchOutbox.clearDemoItems(context.applicationContext)
                }
                val fresh = ExpenseDemoReducer.createEmpty(
                  userEmail = demo.testEmail.ifBlank { userEmail },
                  userName = userDisplayName,
                  workerRut = workerRut,
                  workerRole = workerRole,
                  defaultProjectName = defaultProjectName,
                )
                commitDemo(fresh)
                toast("Billetera Demo y cola de prueba reiniciadas a $0")
              },
              modifier = Modifier.testTag("demo_reset_button"),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = null)
              Spacer(Modifier.width(4.dp))
              Text("Reiniciar ($0)")
            }
          }
          Text(
            text = "Cadena completa en 1 usuario (Trabajador → Supervisor → Finanzas → Contabilidad). Puedes retroceder a pasos anteriores, probar rechazos en cualquier etapa y saltar el envío de correos cuando no necesites recibir emails.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = emailDraft,
              onValueChange = { emailDraft = it },
              label = { Text("Correo destino de prueba") },
              singleLine = true,
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
              modifier = Modifier
                .weight(1f)
                .testTag("demo_test_email_input"),
            )
            Button(
              onClick = {
                val clean = emailDraft.trim().lowercase(Locale.ROOT)
                if (!clean.contains("@")) {
                  toast("Correo inválido")
                } else {
                  commitDemo(demo.copy(testEmail = clean))
                  toast("Correo de prueba guardado")
                }
              },
              modifier = Modifier.testTag("demo_save_email_button"),
            ) {
              Text("Guardar")
            }
          }
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Simular sin señal (Offline Outbox)",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = if (simulatedOffline) {
                    "Activo: los envíos quedan EN_COLA hasta desactivar."
                  } else {
                    "Desactivado: envío inmediato vía Vercel + Resend."
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = simulatedOffline,
                onCheckedChange = { enabled ->
                  ExpenseDispatchOutbox.setSimulatedOfflineMode(enabled)
                  if (!enabled) {
                    toast("Señal restaurada: procesando cola pendiente…")
                    scope.launch {
                      ExpenseDispatchOutbox.procesarColaPendiente(context.applicationContext)
                    }
                  } else {
                    toast("Modo sin señal simulado activado")
                  }
                },
                modifier = Modifier.testTag("demo_offline_switch"),
              )
            }
          }
        }
      }
    }

    // 9-step clickable horizontal tracker (tap completed chip to rewind!)
    item {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          itemsIndexed(stepLabels) { idx, label ->
            val stepNum = idx + 1
            val repFinal = demo.report?.authStatus == "CONTABILIZADA_APROBADA"
            val done = stepNum < currentStep || (stepNum == 9 && repFinal)
            val active = stepNum == currentStep && !done
            FilterChip(
              selected = done || active,
              onClick = {
                if (done) {
                  commitDemo(ExpenseDemoReducer.jumpToStep(demo, stepNum))
                  toast("Volviste al Paso $stepNum (saldos Demo sincronizados)")
                }
              },
              label = {
                Text(
                  text = if (done) "↩ $label" else label,
                  style = MaterialTheme.typography.labelMedium,
                )
              },
              modifier = Modifier.testTag("demo_step_chip_$stepNum"),
            )
          }
        }
        Text(
          text = "Toca un paso completado (↩) para volver y probar otra variable o rechazo.",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          modifier = Modifier.padding(horizontal = 4.dp),
        )
      }
    }

    // Isolated Demo Wallet Card
    item {
      DemoWalletCard(wallet = demo.wallet)
    }

    // Chain Rejection Notices
    if (demo.rejectionNotices.isNotEmpty()) {
      item {
        DemoRejectionNoticesCard(
          notices = demo.rejectionNotices,
          onClear = { commitDemo(demo.copy(rejectionNotices = emptyList())) },
        )
      }
    }

    // Bloque A: Anticipo 4 Etapas (Steps 1-5)
    item {
      DemoAdvanceBlockCard(
        demo = demo,
        amountDraft = advAmountDraft,
        onAmountChange = { advAmountDraft = it },
        projectDraft = advProjectDraft,
        onProjectChange = { advProjectDraft = it },
        reasonDraft = advReasonDraft,
        onReasonChange = { advReasonDraft = it },
        isSending = isSending,
        onRewindStep = {
          commitDemo(ExpenseDemoReducer.rewindAdvanceStep(demo))
          toast("Retrocediste 1 paso en Bloque A")
        },
        onCreateQuickSig = {
          val parsed = advAmountDraft.replace(Regex("[^0-9]"), "").toDoubleOrNull() ?: 150000.0
          val sig = ExpenseDemoAssets.buildSampleSignatureDataUrl(demo.workerName)
          commitDemo(
            ExpenseDemoReducer.createDemoAdvance(
              state = demo,
              amount = parsed,
              reason = advReasonDraft,
              projectName = advProjectDraft,
              requesterSignatureDataUrl = sig,
              testEmail = demo.testEmail,
            ),
          )
          toast("Anticipo creado con firma demo. Pasa a Supervisor.")
        },
        onCreateDrawSig = { sigTarget = DemoSigTarget.ADVANCE_WORKER },
        onSupervisorApproveQuick = {
          val sig = ExpenseDemoAssets.buildSampleSignatureDataUrl("Supervisor Demo")
          commitDemo(ExpenseDemoReducer.supervisorApproveAdvance(demo, sig))
          toast("Aprobado por Supervisor (2 firmas). Listo para enviar o saltar correo.")
        },
        onSupervisorApproveDraw = { sigTarget = DemoSigTarget.ADVANCE_SUPERVISOR },
        onRejectStage = { stage -> rejectPrompt = DemoRejectPrompt(isAdvance = true, stage = stage) },
        onSendToFinance = { dispatchDemoAdvanceEmail("finance") },
        onSkipFinanceEmail = {
          commitDemo(ExpenseDemoReducer.markAdvanceSentToFinance(demo, dispatchId = "SKIP-EMAIL"))
          toast("Correo omitido: avanzaste a Finanzas (Paso 4)")
        },
        onFinanceApproveQuick = {
          val sig = ExpenseDemoAssets.buildSampleSignatureDataUrl("Jefa Finanzas Demo")
          commitDemo(ExpenseDemoReducer.financeApproveAdvance(demo, sig))
          toast("3ª firma (Finanzas) estampada.")
        },
        onFinanceApproveDraw = { sigTarget = DemoSigTarget.ADVANCE_FINANCE },
        onSendToAccounting = { dispatchDemoAdvanceEmail("accounting") },
        onSkipAccountingEmail = {
          commitDemo(ExpenseDemoReducer.markAdvanceSentToAccounting(demo, dispatchId = "SKIP-EMAIL"))
          toast("Correo omitido: avanzaste a Contabilidad (Paso 5)")
        },
        onAccountingApproveAndCredit = {
          val next = ExpenseDemoReducer.accountingApproveAndCredit(demo)
          commitDemo(next)
          toast("Anticipo contabilizado: +${formatClpCurrency(demo.advance?.amount ?: 0.0)} en Billetera Demo")
        },
      )
    }

    // Bloque B: Rendición Completa 4 Roles (Steps 6-9)
    item {
      DemoReportBlockCard(
        demo = demo,
        isSending = isSending,
        onRewindStep = {
          commitDemo(ExpenseDemoReducer.rewindReportStep(demo))
          toast("Retrocediste 1 paso en Bloque B")
        },
        onLoadSampleItemsAndPhotos = {
          scope.launch {
            val today = currentTodayDateKey()
            val items = ExpenseDemoReducer.buildDefaultDemoItems(today)
            val generatedPhotos = withContext(Dispatchers.IO) {
              items.mapIndexed { i, it ->
                ExpenseDemoAssets.createSampleReceiptJpegFile(
                  context = context.applicationContext,
                  itemNumber = i + 1,
                  vendor = it.vendor,
                  category = it.category,
                  amount = it.amount,
                  dateIso = it.date,
                  docNumber = it.docNumber,
                )
              }
            }
            val workerSig = ExpenseDemoAssets.buildSampleSignatureDataUrl(demo.workerName)
            val next = ExpenseDemoReducer.upsertDemoReport(
              state = demo,
              items = items,
              workerSignatureDataUrl = workerSig,
              todayIso = today,
            ).copy(photos = generatedPhotos)
            commitDemo(next)
            toast("2 boletas y 2 fotos JPEG (0.72) cargadas en el Demo")
          }
        },
        onAddRealisticItem = {
          editingDemoItem = null
          showItemEditor = true
        },
        onEditItem = { item ->
          editingDemoItem = item
          showItemEditor = true
        },
        onDeleteItem = { itemId ->
          val remaining = demo.report?.items.orEmpty().filterNot { it.id == itemId }
          commitDemo(ExpenseDemoReducer.upsertDemoReport(demo, items = remaining))
          toast("Documento eliminado del Demo")
        },
        onPickRealPhoto = {
          photoPickerLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
          )
        },
        onRemovePhoto = { photoId ->
          commitDemo(demo.copy(photos = demo.photos.filterNot { it.id == photoId }))
        },
        onSubmitWorkerReportQuick = {
          val ensured = if (demo.report?.workerSignatureDataUrl.isNullOrBlank()) {
            ExpenseDemoReducer.upsertDemoReport(
              state = demo,
              items = demo.report?.items.orEmpty(),
              workerSignatureDataUrl = ExpenseDemoAssets.buildSampleSignatureDataUrl(demo.workerName),
            )
          } else {
            demo
          }
          commitDemo(ExpenseDemoReducer.submitReportForApproval(ensured))
          toast("Rendición enviada a revisión de Supervisor (Paso 7)")
        },
        onSubmitWorkerReportDraw = { sigTarget = DemoSigTarget.REPORT_WORKER },
        onSupervisorApproveReportQuick = {
          val sig = ExpenseDemoAssets.buildSampleSignatureDataUrl("Supervisor Demo")
          commitDemo(ExpenseDemoReducer.supervisorApproveReport(demo, sig))
          toast("Supervisor firmó (sin descontar aún). Sigue Finanzas.")
        },
        onSupervisorApproveReportDraw = { sigTarget = DemoSigTarget.REPORT_SUPERVISOR },
        onSendReportToFinance = { dispatchDemoReportEmail("finance") },
        onSkipReportFinanceEmail = {
          commitDemo(ExpenseDemoReducer.markReportSentToFinance(demo, dispatchId = "SKIP-EMAIL"))
          toast("Correo omitido: rendición en bandeja de Finanzas (Paso 8)")
        },
        onFinanceApproveReportQuick = {
          val sig = ExpenseDemoAssets.buildSampleSignatureDataUrl("Jefa Finanzas Demo")
          commitDemo(ExpenseDemoReducer.financeApproveReport(demo, sig))
          toast("Finanzas firmó (3ª firma, sin descontar aún). Sigue Contabilidad.")
        },
        onFinanceApproveReportDraw = { sigTarget = DemoSigTarget.REPORT_FINANCE },
        onSendReportToAccounting = { dispatchDemoReportEmail("accounting") },
        onSkipReportAccountingEmail = {
          commitDemo(ExpenseDemoReducer.markReportSentToAccounting(demo, dispatchId = "SKIP-EMAIL"))
          toast("Correo omitido: rendición en bandeja de Contabilidad (Paso 9)")
        },
        onAccountingApproveAndDebit = {
          val next = ExpenseDemoReducer.accountingApproveAndDebitReport(demo)
          commitDemo(next)
          val deb = next.report?.debitedAmount ?: 0.0
          toast("Contabilidad aprobó: -${formatClpCurrency(deb)} descontado de Billetera Demo")
        },
        onRejectReportStage = { stage -> rejectPrompt = DemoRejectPrompt(isAdvance = false, stage = stage) },
        onSendFinalReportEmail = { dispatchDemoReportEmail("final") },
        onStartNewReportKeepingWallet = {
          commitDemo(ExpenseDemoReducer.startNewReportKeepingWallet(demo))
          toast("Listo para nueva rendición usando el saldo remanente")
        },
      )
    }

    // Live Diagnostic Console (Outbox + Vercel/Resend Telemetry)
    item {
      DemoDiagnosticLogCard(
        endpoint = ExpenseDispatchOutbox.resolveConfiguredApiBaseUrl().let {
          if (it.isBlank()) "(Sin API_BASE_URL)" else "$it/api/send-rendicion"
        },
        outboxItems = demoOutbox,
        telemetry = demoTelemetry,
        onRetryOutbox = {
          if (simulatedOffline) {
            toast("Desactiva 'Simular sin señal' para despachar la cola")
          } else {
            scope.launch {
              toast("Procesando cola pendiente…")
              ExpenseDispatchOutbox.procesarColaPendiente(context.applicationContext)
            }
          }
        },
      )
    }

    item { Spacer(Modifier.height(36.dp)) }
  }

  // Real Signature Pad Dialog for any stage
  val activeSigTarget = sigTarget
  if (activeSigTarget != null) {
    val title = when (activeSigTarget) {
      DemoSigTarget.ADVANCE_WORKER -> "Firma Solicitante Anticipo (Demo)"
      DemoSigTarget.ADVANCE_SUPERVISOR -> "Firma Supervisor Anticipo · 2ª firma"
      DemoSigTarget.ADVANCE_FINANCE -> "Firma Finanzas Anticipo · 3ª firma"
      DemoSigTarget.REPORT_WORKER -> "Firma Trabajador Rendición (Demo)"
      DemoSigTarget.REPORT_SUPERVISOR -> "Firma Supervisor Rendición · 2ª firma"
      DemoSigTarget.REPORT_FINANCE -> "Firma Finanzas Rendición · 3ª firma"
    }
    SignaturePadDialog(
      titleText = title,
      subtitleText = "Dibuja la firma real que se incrustará dentro del Excel de prueba.",
      confirmButtonText = "Aplicar firma",
      onDismiss = { sigTarget = null },
      onSaveSignature = { pngDataUrl ->
        sigTarget = null
        when (activeSigTarget) {
          DemoSigTarget.ADVANCE_WORKER -> {
            val parsed = advAmountDraft.replace(Regex("[^0-9]"), "").toDoubleOrNull() ?: 150000.0
            commitDemo(
              ExpenseDemoReducer.createDemoAdvance(
                state = demo,
                amount = parsed,
                reason = advReasonDraft,
                projectName = advProjectDraft,
                requesterSignatureDataUrl = pngDataUrl,
                testEmail = demo.testEmail,
              ),
            )
            toast("Anticipo creado con tu firma dibujada")
          }
          DemoSigTarget.ADVANCE_SUPERVISOR -> {
            commitDemo(ExpenseDemoReducer.supervisorApproveAdvance(demo, pngDataUrl))
            toast("Supervisor aprobó con firma dibujada")
          }
          DemoSigTarget.ADVANCE_FINANCE -> {
            commitDemo(ExpenseDemoReducer.financeApproveAdvance(demo, pngDataUrl))
            toast("Finanzas estampó 3ª firma dibujada")
          }
          DemoSigTarget.REPORT_WORKER -> {
            val upserted = ExpenseDemoReducer.upsertDemoReport(
              state = demo,
              items = demo.report?.items.orEmpty(),
              workerSignatureDataUrl = pngDataUrl,
            )
            commitDemo(ExpenseDemoReducer.submitReportForApproval(upserted))
            toast("Rendición firmada y enviada a Supervisor")
          }
          DemoSigTarget.REPORT_SUPERVISOR -> {
            commitDemo(ExpenseDemoReducer.supervisorApproveReport(demo, pngDataUrl))
            toast("Supervisor firmó rendición (sin descontar aún)")
          }
          DemoSigTarget.REPORT_FINANCE -> {
            commitDemo(ExpenseDemoReducer.financeApproveReport(demo, pngDataUrl))
            toast("Finanzas firmó rendición (sin descontar aún)")
          }
        }
      },
    )
  }

  // Realistic Expense Item Editor Dialog (reusing real production form!)
  if (showItemEditor) {
    ExpenseItemEditorDialog(
      initialItem = editingDemoItem,
      defaultDateIso = currentTodayDateKey(),
      showDocNumberField = true,
      onDismiss = {
        showItemEditor = false
        editingDemoItem = null
      },
      onConfirm = { savedItem ->
        val currentItems = demo.report?.items.orEmpty()
        val isEdit = editingDemoItem != null
        val updatedItems = if (isEdit) {
          currentItems.map { if (it.id == savedItem.id) savedItem else it }
        } else {
          currentItems + savedItem
        }
        commitDemo(
          ExpenseDemoReducer.upsertDemoReport(
            state = demo,
            items = updatedItems,
            workerSignatureDataUrl = demo.report?.workerSignatureDataUrl.orEmpty()
              .ifBlank { ExpenseDemoAssets.buildSampleSignatureDataUrl(demo.workerName) },
          ),
        )
        showItemEditor = false
        editingDemoItem = null
        toast(if (isEdit) "Documento actualizado en el Demo" else "Documento agregado al Demo")
      },
    )
  }

  // Custom Rejection Reason Dialog for any stage in Block A or Block B
  val activeReject = rejectPrompt
  if (activeReject != null) {
    DemoRejectionReasonDialog(
      title = "Rechazar ${if (activeReject.isAdvance) "Anticipo" else "Rendición"} (${activeReject.stage})",
      defaultReason = if (activeReject.isAdvance) {
        "Monto o motivo observado en ${activeReject.stage} (Demo)"
      } else {
        "Boleta ilegible o monto observado en ${activeReject.stage} (Demo)"
      },
      onDismiss = { rejectPrompt = null },
      onConfirm = { reason ->
        rejectPrompt = null
        if (activeReject.isAdvance) {
          commitDemo(ExpenseDemoReducer.rejectAdvanceAtStage(demo, activeReject.stage, reason))
          toast("Anticipo rechazado en ${activeReject.stage} y notificado a la cadena")
        } else {
          commitDemo(ExpenseDemoReducer.rejectReportAtStage(demo, activeReject.stage, reason))
          toast("Rendición rechazada en ${activeReject.stage} (sin descuento en billetera)")
        }
      },
    )
  }
}

@Composable
private fun DemoRejectionReasonDialog(
  title: String,
  defaultReason: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var reasonText by remember(defaultReason) { mutableStateOf(defaultReason) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
          text = "Se registrará el rechazo y se notificará a toda la cadena sin afectar el saldo de la Billetera Demo.",
          style = MaterialTheme.typography.bodySmall,
        )
        OutlinedTextField(
          value = reasonText,
          onValueChange = { reasonText = it.take(200) },
          label = { Text("Motivo del rechazo") },
          maxLines = 3,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("demo_reject_reason_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(reasonText.trim().ifBlank { defaultReason }) },
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        modifier = Modifier.testTag("demo_reject_confirm_button"),
      ) {
        Text("Confirmar rechazo")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}
