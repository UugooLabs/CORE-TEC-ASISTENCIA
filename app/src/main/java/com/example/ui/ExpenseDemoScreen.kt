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
import com.example.model.ExpenseCategory
import com.example.model.ExpenseDemoAssets
import com.example.model.ExpenseDemoReducer
import com.example.model.ExpenseDemoState
import com.example.model.ExpenseDemoStorage
import com.example.model.ExpenseReportItem
import com.example.model.currentTodayDateKey
import com.example.model.formatClpCurrency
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
}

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
  var showAddManualItemDialog by remember { mutableStateOf(false) }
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

  fun dispatchDemoReportEmail() {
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
            fileName = "DEMO_Rendicion_Gastos_${dispatchId}.xlsx",
          )
        }
        val photoFiles = demo.photos.map { File(it.localPath) }.filter { it.exists() }
        val subject = "[PRUEBA DEMO] [$dispatchId] Rendición de cuentas - ${rep.workerName} - ${rep.projectName}"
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
          put("detalle", itemsArr)
          put("isDemo", true)
        }.toString()

        ExpenseDispatchOutbox.enqueue(
          context = context.applicationContext,
          idRendicion = dispatchId,
          docType = "RENDICION",
          advanceStage = "",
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
        commitDemo(
          ExpenseDemoReducer.markReportSent(
            state = demo,
            dispatchId = dispatchId,
            sentStatus = if (offlineNow) "EN_COLA" else "ENVIADO",
          ),
        )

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
      "2. Firma Sup.",
      "3. Mail Finanzas",
      "4. Firma Fin.",
      "5. Contab. (+$)",
      "6. Boletas",
      "7. Aprobar (-$)",
      "8. Mail Final",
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
            text = "Simulador integral en 1 usuario. Los correos reales con Excel y fotos se envían SOLO a tu correo de prueba con prefijo [PRUEBA DEMO], sin afectar billeteras ni contabilidad real.",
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

    // 8-step horizontal tracker
    item {
      LazyRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
      ) {
        itemsIndexed(stepLabels) { idx, label ->
          val stepNum = idx + 1
          val done = stepNum < currentStep || (stepNum == 8 && demo.report?.sentStatus == "ENVIADO")
          val active = stepNum == currentStep && !done
          FilterChip(
            selected = done || active,
            onClick = {},
            label = {
              Text(
                text = if (done) "✓ $label" else label,
                style = MaterialTheme.typography.labelMedium,
              )
            },
          )
        }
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
          toast("Anticipo creado con firma demo. Pasa a etapa Supervisor.")
        },
        onCreateDrawSig = { sigTarget = DemoSigTarget.ADVANCE_WORKER },
        onSupervisorApproveQuick = {
          val sig = ExpenseDemoAssets.buildSampleSignatureDataUrl("Supervisor Demo")
          commitDemo(ExpenseDemoReducer.supervisorApproveAdvance(demo, sig))
          toast("Aprobado por Supervisor (2 firmas). Listo para enviar a Finanzas.")
        },
        onSupervisorApproveDraw = { sigTarget = DemoSigTarget.ADVANCE_SUPERVISOR },
        onRejectStage = { stage ->
          commitDemo(ExpenseDemoReducer.rejectAdvanceAtStage(demo, stage))
          toast("Rechazo simulado en $stage y notificado a toda la cadena")
        },
        onSendToFinance = { dispatchDemoAdvanceEmail("finance") },
        onFinanceApproveQuick = {
          val sig = ExpenseDemoAssets.buildSampleSignatureDataUrl("Jefa Finanzas Demo")
          commitDemo(ExpenseDemoReducer.financeApproveAdvance(demo, sig))
          toast("3ª firma (Finanzas) estampada. Listo para enviar a Contabilidad.")
        },
        onFinanceApproveDraw = { sigTarget = DemoSigTarget.ADVANCE_FINANCE },
        onSendToAccounting = { dispatchDemoAdvanceEmail("accounting") },
        onAccountingApproveAndCredit = {
          val next = ExpenseDemoReducer.accountingApproveAndCredit(demo)
          commitDemo(next)
          toast("Anticipo contabilizado: +${formatClpCurrency(demo.advance?.amount ?: 0.0)} en Billetera Demo")
        },
      )
    }

    // Bloque B: Rendición + Fotos + Billetera Demo (Steps 6-8)
    item {
      DemoReportBlockCard(
        demo = demo,
        isSending = isSending,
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
        onAddManualItem = { showAddManualItemDialog = true },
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
          toast("Rendición enviada a revisión de Supervisor Demo")
        },
        onSubmitWorkerReportDraw = { sigTarget = DemoSigTarget.REPORT_WORKER },
        onSupervisorApproveReportQuick = {
          val sig = ExpenseDemoAssets.buildSampleSignatureDataUrl("Supervisor Demo")
          val next = ExpenseDemoReducer.supervisorApproveAndDebitReport(demo, sig)
          commitDemo(next)
          val deb = next.report?.debitedAmount ?: 0.0
          toast("Rendición aprobada: -${formatClpCurrency(deb)} descontado de Billetera Demo")
        },
        onSupervisorApproveReportDraw = { sigTarget = DemoSigTarget.REPORT_SUPERVISOR },
        onSupervisorRejectReport = {
          commitDemo(ExpenseDemoReducer.supervisorRejectReport(demo))
          toast("Rendición rechazada por Supervisor Demo")
        },
        onSendFinalReportEmail = { dispatchDemoReportEmail() },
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

  // Optional Real Signature Pad Dialog for any stage
  val activeSigTarget = sigTarget
  if (activeSigTarget != null) {
    val title = when (activeSigTarget) {
      DemoSigTarget.ADVANCE_WORKER -> "Firma Solicitante (Demo)"
      DemoSigTarget.ADVANCE_SUPERVISOR -> "Firma Supervisor · 2ª firma (Demo)"
      DemoSigTarget.ADVANCE_FINANCE -> "Firma Jefa de Finanzas · 3ª firma (Demo)"
      DemoSigTarget.REPORT_WORKER -> "Firma Trabajador Rendición (Demo)"
      DemoSigTarget.REPORT_SUPERVISOR -> "Firma Supervisor Rendición (Demo)"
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
            toast("Rendición firmada y enviada a Supervisor Demo")
          }
          DemoSigTarget.REPORT_SUPERVISOR -> {
            commitDemo(ExpenseDemoReducer.supervisorApproveAndDebitReport(demo, pngDataUrl))
            toast("Rendición aprobada y descontada de Billetera Demo")
          }
        }
      },
    )
  }

  if (showAddManualItemDialog) {
    AddDemoManualExpenseItemDialog(
      onDismiss = { showAddManualItemDialog = false },
      onAdd = { item ->
        showAddManualItemDialog = false
        val currentItems = demo.report?.items.orEmpty()
        commitDemo(
          ExpenseDemoReducer.upsertDemoReport(
            state = demo,
            items = currentItems + item,
            workerSignatureDataUrl = demo.report?.workerSignatureDataUrl.orEmpty()
              .ifBlank { ExpenseDemoAssets.buildSampleSignatureDataUrl(demo.workerName) },
          ),
        )
        toast("Gasto agregado al Demo")
      },
    )
  }
}

@Composable
private fun AddDemoManualExpenseItemDialog(
  onDismiss: () -> Unit,
  onAdd: (ExpenseReportItem) -> Unit,
) {
  var vendor by remember { mutableStateOf("Estación Servicio Demo") }
  var docNumber by remember { mutableStateOf("789456") }
  var amountText by remember { mutableStateOf("25000") }
  var description by remember { mutableStateOf("Peaje / estacionamiento faena (Demo)") }
  var category by remember { mutableStateOf(ExpenseCategory.TRANSPORTE_PASAJES.label) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Agregar boleta manual (Demo)", fontWeight = FontWeight.Bold) },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
          value = vendor,
          onValueChange = { vendor = it },
          label = { Text("Proveedor / Comercio") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = docNumber,
          onValueChange = { docNumber = it },
          label = { Text("N° Boleta / Factura") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = amountText,
          onValueChange = { amountText = it },
          label = { Text("Monto CLP") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
          modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
          value = description,
          onValueChange = { description = it },
          label = { Text("Descripción") },
          singleLine = true,
          modifier = Modifier.fillMaxWidth(),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = {
          val amt = amountText.replace(Regex("[^0-9]"), "").toDoubleOrNull() ?: 0.0
          if (amt <= 0.0) return@Button
          onAdd(
            ExpenseReportItem(
              id = "demo_manual_${System.currentTimeMillis()}",
              date = currentTodayDateKey(),
              docType = "Boleta",
              docNumber = docNumber.trim().ifBlank { "S/N" },
              vendor = vendor.trim().ifBlank { "Comercio Demo" },
              category = category,
              description = description.trim().ifBlank { "Gasto operacional demo" },
              amount = amt,
              hasReceipt = true,
            ),
          )
        },
        colors = ButtonDefaults.buttonColors(),
      ) {
        Text("Agregar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancelar") }
    },
  )
}
