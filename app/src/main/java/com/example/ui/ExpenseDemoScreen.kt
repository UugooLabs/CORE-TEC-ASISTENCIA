package com.example.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PhotoLibrary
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
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.ExpenseDispatchOutbox
import com.example.export.ExpensePdfExporter
import com.example.export.ExpensePhotoHelper
import com.example.export.GeneratedPdfFile
import com.example.model.DemoReceiptPhoto
import com.example.model.ExpenseDemoAssets
import com.example.model.ExpenseDemoReducer
import com.example.model.ExpenseDemoState
import com.example.model.ExpenseDemoStorage
import com.example.model.ExpenseReportItem
import com.example.model.computeWalletApplication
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
  ADVANCE_ACCOUNTING,
  REPORT_WORKER,
  REPORT_SUPERVISOR,
  REPORT_ACCOUNTING,
  REPORT_RETURN_WORKER,
}

private enum class DemoProofKind {
  ADVANCE_CREDIT,
  REIMBURSEMENT_PROOF,
  WORKER_RETURN_PROOF,
}

private data class DemoProofPrompt(
  val kind: DemoProofKind,
  val title: String,
  val amount: Double,
  val defaultNote: String,
)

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
  var proofPrompt by remember { mutableStateOf<DemoProofPrompt?>(null) }
  var proofReceiptDraft by remember { mutableStateOf("") }
  var proofDateDraft by remember { mutableStateOf(currentTodayDateKey()) }
  var proofNoteDraft by remember { mutableStateOf("") }
  var pendingReturnProof by remember { mutableStateOf<Pair<String, String>?>(null) }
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

  fun openOrSharePdfFiles(pdfFiles: List<GeneratedPdfFile>, chooserTitle: String) {
    if (pdfFiles.isEmpty()) {
      toast("No hay PDFs generados para visualizar.")
      return
    }
    runCatching {
      val uris = ArrayList<Uri>(pdfFiles.size)
      pdfFiles.forEach { pdf ->
        uris += FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdf.file)
      }
      if (uris.size == 1) {
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
          type = ExpensePdfExporter.PDF_MIME_TYPE
          putExtra(Intent.EXTRA_STREAM, uris.first())
          clipData = ClipData.newUri(context.contentResolver, pdfFiles.first().fileName, uris.first())
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
      } else {
        val shareIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
          type = ExpensePdfExporter.PDF_MIME_TYPE
          putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(shareIntent, chooserTitle))
      }
    }.onFailure { err ->
      toast("No se pudo abrir/compartir PDF: ${err.localizedMessage ?: "error"}")
    }
  }

  fun previewDemoAdvancePdf() {
    val adv = demo.advance ?: return
    val recipient = demo.testEmail.trim().lowercase(Locale.ROOT).ifBlank { "demo@core-tec.cl" }
    scope.launch {
      runCatching {
        val generated = withContext(Dispatchers.IO) {
          ExpensePdfExporter.writeAnticipoFirmasPdfToCache(
            context = context.applicationContext,
            advance = adv.toExpenseAdvanceRequest(recipient),
            isDemo = true,
          )
        }
        openOrSharePdfFiles(listOf(generated), "PDF Anticipo ADM-FO-06 v02 (Demo)")
      }.onFailure { err ->
        toast("Error al generar PDF de anticipo: ${err.localizedMessage ?: "error"}")
      }
    }
  }

  fun buildDemoReportPdfFiles(sourceState: ExpenseDemoState = demo): List<GeneratedPdfFile> {
    val rep = sourceState.report ?: return emptyList()
    val asModel = rep.toExpenseReport()
    val asAuth = rep.toExpenseAuthorizationRequest()
    val photosModel = sourceState.photos.map { it.toExpenseReceiptPhoto() }
    val workerSigBytes = ExpensePhotoHelper.decodeDataUrlImageBytes(rep.workerSignatureDataUrl)
    val supSigBytes = ExpensePhotoHelper.decodeDataUrlImageBytes(rep.approverSignatureDataUrl)
    val accSigBytes = ExpensePhotoHelper.decodeDataUrlImageBytes(rep.accountingSignatureDataUrl)
    return ExpensePdfExporter.writeRendicionPdfPackage(
      context = context.applicationContext,
      report = asModel,
      authorization = asAuth,
      photos = photosModel,
      workerSignaturePngBytes = workerSigBytes,
      supervisorSignaturePngBytes = supSigBytes,
      accountingSignaturePngBytes = accSigBytes,
      isDemo = true,
    )
  }

  fun buildDemoMonthlyArchiveFiles(
    recipient: String,
    sourceState: ExpenseDemoState = demo,
  ): List<GeneratedPdfFile> {
    val rep = sourceState.report ?: return emptyList()
    val asModel = rep.toExpenseReport()
    val asAuth = rep.toExpenseAuthorizationRequest()
    val primaryPdfs = buildDemoReportPdfFiles(sourceState)
    val advModels = listOfNotNull(
      sourceState.advance?.toExpenseAdvanceRequest(
        recipient.ifBlank { sourceState.testEmail.ifBlank { "demo@core-tec.cl" } },
      ),
    )
    val workerSigBytes = ExpensePhotoHelper.decodeDataUrlImageBytes(rep.workerSignatureDataUrl)
    return ExpensePdfExporter.writeMonthlyArchivePdfPackage(
      context = context.applicationContext,
      primaryReport = asModel,
      primaryAuth = asAuth,
      primaryPdfFiles = primaryPdfs,
      allAuthorizations = listOf(asAuth),
      allAdvances = advModels,
      photosByReportId = mapOf(asModel.id to sourceState.photos.map { it.toExpenseReceiptPhoto() }),
      workerSignaturePngBytes = workerSigBytes,
      isDemo = true,
    )
  }

  fun previewDemoReportPdfPackage() {
    val rep = demo.report ?: return
    val includeMonthlyArchive = rep.authStatus in setOf(
      "APROBADA_FINANZAS_POR_ENVIAR",
      "PENDIENTE_ARCHIVO",
      "ARCHIVADA_CERRADA",
    )
    val recipient = demo.testEmail.trim().lowercase(Locale.ROOT).ifBlank { "demo@core-tec.cl" }
    scope.launch {
      runCatching {
        val pdfs = withContext(Dispatchers.IO) {
          if (includeMonthlyArchive) {
            buildDemoMonthlyArchiveFiles(recipient, demo)
          } else {
            buildDemoReportPdfFiles(demo)
          }
        }
        openOrSharePdfFiles(pdfs, "Paquete PDF Rendición ADM-PR-02 (Demo)")
      }.onFailure { err ->
        toast("Error al generar paquete PDF: ${err.localizedMessage ?: "error"}")
      }
    }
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
        toast("Foto real #$nextIdx comprimida (JPEG 0.72)")
      }.onFailure { err ->
        toast("No se pudo comprimir foto: ${err.localizedMessage ?: "error"}")
      }
    }
  }

  val proofImagePickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    scope.launch {
      val result = withContext(Dispatchers.IO) {
        ExpensePhotoHelper.encodeProofUriToDataUrl(
          context = context.applicationContext,
          sourceUri = uri,
        )
      }
      result.onSuccess { dataUrl ->
        proofReceiptDraft = dataUrl
        toast("Comprobante comprimido y adjuntado (${dataUrl.length / 1024} KB)")
      }.onFailure { err ->
        toast("No se pudo leer comprobante: ${err.localizedMessage ?: "error"}")
      }
    }
  }

  fun openProofDialog(kind: DemoProofKind, title: String, amount: Double, defaultNote: String) {
    proofReceiptDraft = ""
    proofDateDraft = currentTodayDateKey()
    proofNoteDraft = defaultNote
    proofPrompt = DemoProofPrompt(kind = kind, title = title, amount = amount, defaultNote = defaultNote)
  }

  fun autofillMissingDemoPhotos() {
    val rep = demo.report ?: return
    if (rep.items.isEmpty()) {
      toast("Agrega al menos 1 ítem antes de generar respaldos")
      return
    }
    if (demo.photos.size >= rep.items.size) {
      toast("Todos los ítems ya tienen su respaldo fotográfico")
      return
    }
    scope.launch {
      val missingStart = demo.photos.size
      val generated = withContext(Dispatchers.IO) {
        rep.items.drop(missingStart).mapIndexed { offset, item ->
          val num = missingStart + offset + 1
          ExpenseDemoAssets.createSampleReceiptJpegFile(
            context = context.applicationContext,
            itemNumber = num,
            vendor = if (item.isSwornDeclaration || !item.hasReceipt) {
              "DECLARACIÓN JURADA · ${item.vendor.ifBlank { item.category }}"
            } else {
              item.vendor
            },
            category = item.category,
            amount = item.amount,
            dateIso = item.date,
            docNumber = if (item.isSwornDeclaration || !item.hasReceipt) "DJ-$num" else item.docNumber,
          )
        }
      }
      commitDemo(demo.copy(photos = demo.photos + generated))
      toast("Se generaron ${generated.size} respaldo(s) JPEG para completar ${rep.items.size}/${rep.items.size}")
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
        val pdfFile = withContext(Dispatchers.IO) {
          ExpensePdfExporter.writeAnticipoFirmasPdfToCache(
            context = context.applicationContext,
            advance = asModel,
            isDemo = true,
          )
        }
        val stageLabel = if (stage == "accounting") {
          "Contabilidad (Para 3ª Firma · Depósito Listo)"
        } else {
          "Finanzas (2 firmas · Pendiente Depósito)"
        }
        val subject = "[PRUEBA DEMO] [$dispatchId] Anticipo ADM-FO-06 v02 ($stageLabel) - ${adv.requesterName} - ${adv.projectName}"
        val resumen = JSONObject().apply {
          put("amount", adv.amount)
          put("totalAmount", adv.amount)
          put("reason", adv.reason)
          put("submissionDate", adv.financeApprovedDateIso.ifBlank { adv.supervisorApprovedDateIso }.ifBlank { currentTodayDateKey() })
          put("workerRut", adv.requesterRut.ifBlank { demo.workerRut })
          put("workerRole", adv.requesterRole.ifBlank { demo.workerRole })
          put("customMessage", "Etapa Demo ADM-PR-02: $stageLabel · Proyecto ${adv.projectName} · Adjunto 100% PDF.")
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
          excelSourceFile = null,
          photoSourceFiles = emptyList(),
          pdfSourceFiles = listOf(pdfFile.file),
        )

        val updated = if (stage == "accounting") {
          ExpenseDemoReducer.markAdvanceSentToAccounting(demo, dispatchId = dispatchId)
        } else {
          ExpenseDemoReducer.markAdvanceSentToFinance(demo, dispatchId = dispatchId)
        }
        commitDemo(updated)

        if (simulatedOffline || !ExpenseDispatchOutbox.isNetworkOnline(context.applicationContext)) {
          toast("En cola offline ($dispatchId). Se enviará el PDF al recuperar señal.")
        } else {
          toast("Enviando PDF real $dispatchId vía Vercel + Resend…")
          val sentCount = ExpenseDispatchOutbox.procesarColaPendiente(context.applicationContext)
          if (sentCount > 0) {
            toast("PDF Anticipo $dispatchId enviado correctamente a $recipient")
          }
        }
      } catch (err: Exception) {
        toast("Error al preparar envío PDF: ${err.localizedMessage ?: "error"}")
      } finally {
        isSending = false
      }
    }
  }

  fun dispatchDemoReportEmail(stage: String, stateOverride: ExpenseDemoState? = null) {
    val activeState = stateOverride ?: demo
    val rep = activeState.report ?: return
    val recipient = activeState.testEmail.trim().lowercase(Locale.ROOT)
    if (recipient.isBlank() || !recipient.contains("@")) {
      toast("Configura un correo de prueba válido primero")
      return
    }
    if (rep.items.isNotEmpty() && activeState.photos.size < rep.items.size) {
      toast("Faltan respaldos (${activeState.photos.size}/${rep.items.size}). Usa 'Completar respaldos faltantes'.")
      return
    }
    isSending = true
    scope.launch {
      try {
        val dispatchId = ExpenseDemoReducer.generateDemoDispatchId(isAdvance = false)
        val useMonthlyPackage = stage in setOf("archive", "worker_return", "final")
        val generatedPdfs = withContext(Dispatchers.IO) {
          if (useMonthlyPackage) {
            buildDemoMonthlyArchiveFiles(recipient, activeState)
          } else {
            buildDemoReportPdfFiles(activeState)
          }
        }
        val pdfFiles = generatedPdfs.map { it.file }

        val stageLabel = when (stage) {
          "accounting" -> "Contabilidad (Para 3ª Firma)"
          "finance" -> "Jefa de Finanzas (Revisión y Liquidación)"
          "worker_return" -> "Devolución Completada · Archivo Contabilidad (c/c Finanzas)"
          "archive" -> "Contabilidad Archivo Mensual (Etapa 8)"
          else -> "Paquete Mensual Final ADM-PR-02"
        }
        val renLabel = rep.rendicionNumber.takeIf { it.isNotBlank() }?.let { " [$it]" }.orEmpty()
        val subject = "[PRUEBA DEMO] [$dispatchId]$renLabel Rendición ADM-PR-02 ($stageLabel) - ${rep.workerName} - ${rep.projectName}"
        val itemsArr = JSONArray().apply {
          rep.items.forEach { it ->
            put(
              JSONObject().apply {
                put("date", it.date)
                put("docType", it.docType)
                put("docNumber", it.docNumber)
                put("vendor", it.vendor)
                put("category", it.category)
                put("description", it.description)
                put("amount", it.amount)
                put("hasReceipt", it.hasReceipt)
                put("isSwornDeclaration", it.isSwornDeclaration)
              },
            )
          }
        }
        val effectiveAdvance = when {
          rep.advanceAmount > 0.0 -> rep.advanceAmount
          rep.appliedFromWallet > 0.0 -> rep.appliedFromWallet
          else -> activeState.wallet.balanceClp
        }
        val diffAmount = rep.totalAmount - effectiveAdvance
        val diffLabel = when {
          diffAmount > 0.5 -> "Saldo a reembolsar al trabajador"
          diffAmount < -0.5 -> if (rep.settlementType == "DEVOLUCION") "Devolución al trabajador" else "Remanente mantenido en billetera"
          else -> "Sin diferencia"
        }
        val resumen = JSONObject().apply {
          put("rendicionNumber", rep.rendicionNumber)
          put("workerRut", rep.workerRut.ifBlank { activeState.workerRut })
          put("workerRole", rep.workerRole.ifBlank { activeState.workerRole })
          put("periodFrom", rep.periodFrom)
          put("periodTo", rep.periodTo)
          put("submissionDate", rep.submissionDate)
          put("totalAmount", rep.totalAmount)
          put("advanceAmount", effectiveAdvance)
          put("differenceAmount", diffAmount)
          put("differenceLabel", diffLabel)
          put("settlementType", rep.settlementType)
          put("returnStatus", rep.returnStatus)
          put("accountingArchiveStatus", rep.accountingArchiveStatus)
          put("itemCount", rep.items.size)
          put("items", itemsArr)
          put("pdfNames", JSONArray(generatedPdfs.map { it.fileName }))
          put(
            "customMessage",
            if (useMonthlyPackage) {
              "Etapa Demo ADM-PR-02: $stageLabel · Paquete mensual completo con ${generatedPdfs.size} PDF(s) (anticipos y rendiciones del mes)."
            } else {
              "Etapa Demo ADM-PR-02: $stageLabel · ${generatedPdfs.size} PDF(s) corporativo(s) adjunto(s)."
            },
          )
          put("montoTotal", rep.totalAmount)
          put("anticipoAplicado", effectiveAdvance)
          put("saldoRestanteBilletera", rep.remainingWalletBalance)
          put("montoAReembolsar", rep.reimbursableDifference)
          put("cantidadDocumentos", rep.items.size)
          put("cantidadFotos", activeState.photos.size)
          put("etapa", stageLabel)
          put("isDemo", true)
        }.toString()

        val mappedRendStage = when (stage) {
          "accounting" -> "accounting_conform"
          "finance" -> "finance_review"
          "worker_return" -> "worker_return"
          "archive", "final" -> "accounting_archive"
          else -> ""
        }

        ExpenseDispatchOutbox.enqueue(
          context = context.applicationContext,
          idRendicion = dispatchId,
          docType = "RENDICION",
          advanceStage = "",
          rendicionStage = mappedRendStage,
          sourceRecordId = rep.id,
          requesterUid = userId,
          nombreTrabajador = rep.workerName,
          correoTrabajador = recipient,
          proyecto = rep.projectName,
          correoDestino = recipient,
          ccEmails = recipient,
          asunto = subject,
          resumenJson = resumen,
          excelSourceFile = null,
          photoSourceFiles = emptyList(),
          pdfSourceFiles = pdfFiles,
        )

        val offlineNow = simulatedOffline || !ExpenseDispatchOutbox.isNetworkOnline(context.applicationContext)
        val updatedState = when (stage) {
          "accounting" -> ExpenseDemoReducer.markReportSentToAccounting(activeState, dispatchId = dispatchId)
          "finance" -> ExpenseDemoReducer.markReportSentToFinance(activeState, dispatchId = dispatchId)
          "archive", "worker_return" -> ExpenseDemoReducer.markReportSentToArchive(activeState, dispatchId = dispatchId)
          else -> activeState
        }.let {
          ExpenseDemoReducer.markReportSent(
            state = it,
            dispatchId = dispatchId,
            sentStatus = if (offlineNow) "EN_COLA" else "ENVIADO",
          )
        }
        commitDemo(updatedState)

        if (offlineNow) {
          toast("Rendición $dispatchId (${generatedPdfs.size} PDFs) en cola offline.")
        } else {
          toast("Enviando rendición $dispatchId con ${generatedPdfs.size} PDF(s) corporativo(s)…")
          val sentCount = ExpenseDispatchOutbox.procesarColaPendiente(context.applicationContext)
          if (sentCount > 0) {
            toast("Paquete PDF $dispatchId enviado vía Resend a $recipient")
          }
        }
      } catch (err: Exception) {
        toast("Error al enviar paquete PDF demo: ${err.localizedMessage ?: "error"}")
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
      "4. Fin. (+$)",
      "5. Cont. (3ª)",
      "6. Boletas/REN",
      "7. Sup. V°B°",
      "8. Cont. (3ª)",
      "9. Fin. (-$)",
      "10. Archivo",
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
                text = "MODO TEST ADM-PR-02 · SOLO PLATINUM",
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
                toast("Billetera Demo, secuencia DEMO-REN y cola reiniciadas a $0")
              },
              modifier = Modifier.testTag("demo_reset_button"),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = null)
              Spacer(Modifier.width(4.dp))
              Text("Reiniciar ($0)")
            }
          }
          Text(
            text = "Cadena 100% PDF según ADM-PR-02 (Trabajador → Supervisor → Contabilidad [asigna DEMO-REN] → Jefa de Finanzas [aprueba y descuenta + Devolución/Reembolso] → Contabilidad Archivo y Cierre). Retrocede o salta correos cuando quieras.",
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
                    "Desactivado: envío inmediato en PDF vía Vercel + Resend."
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

    // 10-step clickable horizontal tracker (tap completed chip to rewind!)
    item {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        LazyRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          itemsIndexed(stepLabels) { idx, label ->
            val stepNum = idx + 1
            val repFinal = demo.report?.authStatus == "ARCHIVADA_CERRADA"
            val done = stepNum < currentStep || (stepNum == 10 && repFinal)
            val active = stepNum == currentStep && !done
            FilterChip(
              selected = done || active,
              onClick = {
                if (done) {
                  commitDemo(ExpenseDemoReducer.jumpToStep(demo, stepNum))
                  toast("Volviste al Paso $stepNum (saldos y DEMO-REN sincronizados)")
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
          text = "Toca un paso completado (↩) para volver y probar otra variable (devolución, reembolso, DJ o rechazo).",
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

    // Bloque A: Anticipo ADM-FO-06 v02 (Pasos 1-5)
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
          toast("Aprobado por Supervisor (2 firmas). Envía PDF o salta correo.")
        },
        onSupervisorApproveDraw = { sigTarget = DemoSigTarget.ADVANCE_SUPERVISOR },
        onRejectStage = { stage -> rejectPrompt = DemoRejectPrompt(isAdvance = true, stage = stage) },
        onSendToFinance = { dispatchDemoAdvanceEmail("finance") },
        onSkipFinanceEmail = {
          commitDemo(ExpenseDemoReducer.markAdvanceSentToFinance(demo, dispatchId = "SKIP-EMAIL"))
          toast("Correo omitido: avanzaste a Finanzas (Paso 4)")
        },
        onFinanceApproveWithProof = {
          val amt = demo.advance?.amount ?: 0.0
          openProofDialog(
            kind = DemoProofKind.ADVANCE_CREDIT,
            title = "Comprobante Depósito Anticipo (Finanzas)",
            amount = amt,
            defaultNote = "Transferencia bancaria acreditada en Billetera Demo",
          )
        },
        onFinanceApproveQuickProof = {
          val next = ExpenseDemoReducer.financeApproveAdvance(demo)
          commitDemo(next)
          toast("Finanzas subió comprobante y abonó +${formatClpCurrency(demo.advance?.amount ?: 0.0)}")
        },
        onSendToAccounting = { dispatchDemoAdvanceEmail("accounting") },
        onSkipAccountingEmail = {
          commitDemo(ExpenseDemoReducer.markAdvanceSentToAccounting(demo, dispatchId = "SKIP-EMAIL"))
          toast("Correo omitido: avanzaste a Contabilidad (Paso 5 · 3ª firma)")
        },
        onAccountingApproveQuick = {
          val sig = ExpenseDemoAssets.buildSampleSignatureDataUrl("Jefa Contabilidad Demo")
          commitDemo(ExpenseDemoReducer.accountingApproveAndCredit(demo, accountingSignatureDataUrl = sig))
          toast("3ª firma (Contabilidad) estampada en ADM-FO-06 v02. Anticipo contabilizado.")
        },
        onAccountingApproveDraw = { sigTarget = DemoSigTarget.ADVANCE_ACCOUNTING },
        onPreviewAdvancePdf = { previewDemoAdvancePdf() },
      )
    }

    // Bloque B: Rendición ADM-PR-02 (Pasos 6-10)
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
        onAutofillMissingPhotos = { autofillMissingDemoPhotos() },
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
          val itemCount = demo.report?.items?.size ?: 0
          if (itemCount <= 0 || demo.photos.size < itemCount) {
            toast("Cada documento requiere su respaldo fotográfico (${demo.photos.size}/$itemCount)")
            return@DemoReportBlockCard
          }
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
          toast("Rendición enviada a V°B° Supervisor (Paso 7)")
        },
        onSubmitWorkerReportDraw = {
          val itemCount = demo.report?.items?.size ?: 0
          if (itemCount <= 0 || demo.photos.size < itemCount) {
            toast("Completa los respaldos fotográficos (${demo.photos.size}/$itemCount) antes de firmar")
          } else {
            sigTarget = DemoSigTarget.REPORT_WORKER
          }
        },
        onSupervisorApproveReportQuick = {
          val sig = ExpenseDemoAssets.buildSampleSignatureDataUrl("Supervisor Demo")
          commitDemo(ExpenseDemoReducer.supervisorApproveReport(demo, sig))
          toast("V°B° Supervisor estampado (sin descontar). Sigue Contabilidad.")
        },
        onSupervisorApproveReportDraw = { sigTarget = DemoSigTarget.REPORT_SUPERVISOR },
        onSendReportToAccounting = { dispatchDemoReportEmail("accounting") },
        onSkipReportAccountingEmail = {
          commitDemo(ExpenseDemoReducer.markReportSentToAccounting(demo, dispatchId = "SKIP-EMAIL"))
          toast("Correo omitido: rendición en bandeja de Contabilidad (Paso 8)")
        },
        onAccountingApproveReport = {
          val accSig = ExpenseDemoAssets.buildSampleSignatureDataUrl("Jefa Contabilidad Demo")
          val next = ExpenseDemoReducer.accountingApproveReport(demo, accountingSignatureDataUrl = accSig)
          commitDemo(next)
          toast("Contabilidad estampó 3ª firma y dio Conforme (aún sin descuento de billetera)")
        },
        onAccountingApproveReportDraw = { sigTarget = DemoSigTarget.REPORT_ACCOUNTING },
        onSendReportToFinance = { dispatchDemoReportEmail("finance") },
        onSkipReportFinanceEmail = {
          commitDemo(ExpenseDemoReducer.markReportSentToFinance(demo, dispatchId = "SKIP-EMAIL"))
          toast("Correo omitido: rendición en bandeja de Jefa de Finanzas (Paso 9)")
        },
        onFinanceApproveExactOrKeep = {
          val next = ExpenseDemoReducer.financeApproveAndDebitReport(
            state = demo,
            underSpendChoice = "MANTENER_EN_BILLETERA",
          )
          commitDemo(next)
          val deb = next.report?.debitedAmount ?: 0.0
          toast("Finanzas aprobó: -${formatClpCurrency(deb)} descontado. Saldo mantenido en Billetera Demo.")
        },
        onFinanceApproveRequireReturn = {
          val next = ExpenseDemoReducer.financeApproveAndDebitReport(
            state = demo,
            underSpendChoice = "DEVOLUCION",
          )
          commitDemo(next)
          val reqAmt = next.report?.returnRequestedAmount ?: 0.0
          toast("Finanzas descontó gasto y exigió devolución de ${formatClpCurrency(reqAmt)} al trabajador.")
        },
        onFinanceApproveWithReimbursementProof = {
          val rep = demo.report
          val walletApp = computeWalletApplication(demo.wallet.balanceClp, rep?.totalAmount ?: 0.0)
          openProofDialog(
            kind = DemoProofKind.REIMBURSEMENT_PROOF,
            title = "Comprobante de Reembolso Finanzas",
            amount = walletApp.reimbursableDifference,
            defaultNote = "Reembolso trabajador ${rep?.rendicionNumber.orEmpty()}",
          )
        },
        onFinanceApproveQuickReimbursement = {
          val next = ExpenseDemoReducer.financeApproveAndDebitReport(state = demo)
          commitDemo(next)
          toast("Finanzas aprobó con comprobante de reembolso demo (-${formatClpCurrency(next.report?.debitedAmount ?: 0.0)})")
        },
        onWorkerReturnWithProof = {
          val amt = demo.report?.returnRequestedAmount ?: 0.0
          openProofDialog(
            kind = DemoProofKind.WORKER_RETURN_PROOF,
            title = "Comprobante Devolución de Saldo",
            amount = amt,
            defaultNote = "Devolución saldo trabajador ${demo.report?.rendicionNumber.orEmpty()}",
          )
        },
        onWorkerReturnQuick = {
          val sig = ExpenseDemoAssets.buildSampleSignatureDataUrl(demo.workerName)
          val next = ExpenseDemoReducer.submitDemoReturnProof(demo, returnWorkerSignatureDataUrl = sig)
          commitDemo(next)
          if (next.testEmail.contains("@")) {
            dispatchDemoReportEmail("worker_return", next)
          } else {
            toast("Devolución firmada y enviada directo a Contabilidad Archivo (c/c Finanzas).")
          }
        },
        onSendPackageToArchive = { dispatchDemoReportEmail("archive") },
        onSkipArchiveEmail = {
          commitDemo(ExpenseDemoReducer.markReportSentToArchive(demo, dispatchId = "SKIP-EMAIL"))
          toast("Correo omitido: paquete en Contabilidad Archivo (Paso 10)")
        },
        onAccountingArchiveAndClose = {
          commitDemo(ExpenseDemoReducer.accountingArchiveAndCloseReport(demo))
          toast("Rendición Archivada y Cerrada (Etapa 8 ADM-PR-02)")
        },
        onRejectReportStage = { stage -> rejectPrompt = DemoRejectPrompt(isAdvance = false, stage = stage) },
        onPreviewReportPdfPackage = { previewDemoReportPdfPackage() },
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
        onClearDemoQueue = {
          ExpenseDispatchOutbox.clearTelemetry()
          scope.launch {
            ExpenseDispatchOutbox.clearDemoItems(context.applicationContext)
          }
          toast("Cola de prueba y registro limpiados")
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
      DemoSigTarget.ADVANCE_ACCOUNTING -> "Firma Contabilidad Anticipo · 3ª firma"
      DemoSigTarget.REPORT_WORKER -> "Firma Trabajador Rendición (Demo)"
      DemoSigTarget.REPORT_SUPERVISOR -> "Firma V°B° Supervisor Rendición · 2ª firma"
      DemoSigTarget.REPORT_ACCOUNTING -> "Firma Contabilidad Rendición · 3ª firma"
      DemoSigTarget.REPORT_RETURN_WORKER -> "Firma Trabajador · Devolución de Saldo"
    }
    SignaturePadDialog(
      titleText = title,
      subtitleText = "Dibuja la firma real que se incrustará en los PDFs corporativos CORE-TEC.",
      confirmButtonText = "Aplicar firma",
      onDismiss = {
        sigTarget = null
        pendingReturnProof = null
      },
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
          DemoSigTarget.ADVANCE_ACCOUNTING -> {
            commitDemo(ExpenseDemoReducer.accountingApproveAndCredit(demo, accountingSignatureDataUrl = pngDataUrl))
            toast("Contabilidad estampó 3ª firma dibujada")
          }
          DemoSigTarget.REPORT_WORKER -> {
            val upserted = ExpenseDemoReducer.upsertDemoReport(
              state = demo,
              items = demo.report?.items.orEmpty(),
              workerSignatureDataUrl = pngDataUrl,
            )
            val submitted = ExpenseDemoReducer.submitReportForApproval(upserted)
            commitDemo(submitted)
            val renNum = submitted.report?.rendicionNumber.orEmpty()
            toast("Rendición firmada ($renNum) y enviada a V°B° Supervisor")
          }
          DemoSigTarget.REPORT_SUPERVISOR -> {
            commitDemo(ExpenseDemoReducer.supervisorApproveReport(demo, pngDataUrl))
            toast("V°B° Supervisor firmado (sin descontar). Sigue Contabilidad.")
          }
          DemoSigTarget.REPORT_ACCOUNTING -> {
            commitDemo(ExpenseDemoReducer.accountingApproveReport(demo, accountingSignatureDataUrl = pngDataUrl))
            toast("Contabilidad estampó 3ª firma dibujada y dio Conforme")
          }
          DemoSigTarget.REPORT_RETURN_WORKER -> {
            val proof = pendingReturnProof
            pendingReturnProof = null
            val next = ExpenseDemoReducer.submitDemoReturnProof(
              state = demo,
              returnWorkerSignatureDataUrl = pngDataUrl,
              returnReceiptDataUrl = proof?.first.orEmpty(),
              returnDateIso = proof?.second.orEmpty(),
            )
            commitDemo(next)
            if (next.testEmail.contains("@")) {
              dispatchDemoReportEmail("worker_return", next)
            } else {
              toast("Devolución firmada con comprobante · Pasa directo a Archivo Contabilidad")
            }
          }
        }
      },
    )
  }

  // Transfer / Reimbursement / Return Proof Dialog
  val activeProof = proofPrompt
  if (activeProof != null) {
    AlertDialog(
      onDismissRequest = { proofPrompt = null },
      title = { Text(activeProof.title, fontWeight = FontWeight.Bold) },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "Monto operación: ${formatClpCurrency(activeProof.amount)}. Toda transacción ADM-PR-02 exige comprobante bancario adjunto para embeberse en el PDF.",
            style = MaterialTheme.typography.bodySmall,
          )
          OutlinedTextField(
            value = proofDateDraft,
            onValueChange = { proofDateDraft = it.take(10) },
            label = { Text("Fecha transferencia (AAAA-MM-DD)") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          OutlinedTextField(
            value = proofNoteDraft,
            onValueChange = { proofNoteDraft = it.take(120) },
            label = { Text("Observación / N° Operación") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
          )
          Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            OutlinedButton(
              onClick = {
                proofImagePickerLauncher.launch(
                  PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                )
              },
              modifier = Modifier.weight(1f),
            ) {
              Icon(Icons.Rounded.PhotoLibrary, contentDescription = null)
              Spacer(Modifier.width(4.dp))
              Text("Subir foto")
            }
            OutlinedButton(
              onClick = {
                proofReceiptDraft = ExpenseDemoAssets.buildSampleTransferReceiptDataUrl(
                  title = activeProof.title.uppercase(Locale.ROOT),
                  amount = activeProof.amount,
                  dateIso = proofDateDraft.ifBlank { currentTodayDateKey() },
                  note = proofNoteDraft.ifBlank { activeProof.defaultNote },
                )
                toast("Comprobante demo generado")
              },
              modifier = Modifier.weight(1f),
            ) {
              Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
              Spacer(Modifier.width(4.dp))
              Text("Generar demo")
            }
          }
          if (proofReceiptDraft.isNotBlank()) {
            Surface(
              shape = RoundedCornerShape(10.dp),
              color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text(
                  text = "Comprobante listo (${proofReceiptDraft.length / 1024} KB JPEG/PNG)",
                  style = MaterialTheme.typography.labelMedium,
                )
              }
            }
          }
        }
      },
      confirmButton = {
        Button(
          onClick = {
            val effectiveDate = proofDateDraft.trim().ifBlank { currentTodayDateKey() }
            val effectiveNote = proofNoteDraft.trim().ifBlank { activeProof.defaultNote }
            val effectiveReceipt = proofReceiptDraft.ifBlank {
              ExpenseDemoAssets.buildSampleTransferReceiptDataUrl(
                title = activeProof.title.uppercase(Locale.ROOT),
                amount = activeProof.amount,
                dateIso = effectiveDate,
                note = effectiveNote,
              )
            }
            proofPrompt = null
            when (activeProof.kind) {
              DemoProofKind.ADVANCE_CREDIT -> {
                val next = ExpenseDemoReducer.financeApproveAdvance(
                  state = demo,
                  transferReceiptDataUrl = effectiveReceipt,
                  transferDateIso = effectiveDate,
                  transferNote = effectiveNote,
                )
                commitDemo(next)
                toast("Finanzas acreditó anticipo (+${formatClpCurrency(demo.advance?.amount ?: 0.0)}) con comprobante adjunto")
              }
              DemoProofKind.REIMBURSEMENT_PROOF -> {
                val next = ExpenseDemoReducer.financeApproveAndDebitReport(
                  state = demo,
                  reimbursementReceiptDataUrl = effectiveReceipt,
                  reimbursementDateIso = effectiveDate,
                )
                commitDemo(next)
                toast("Finanzas aprobó y adjuntó comprobante de reembolso (-${formatClpCurrency(next.report?.debitedAmount ?: 0.0)})")
              }
              DemoProofKind.WORKER_RETURN_PROOF -> {
                pendingReturnProof = effectiveReceipt to effectiveDate
                sigTarget = DemoSigTarget.REPORT_RETURN_WORKER
              }
            }
          },
          modifier = Modifier.testTag("demo_proof_confirm_button"),
        ) {
          Text(
            when (activeProof.kind) {
              DemoProofKind.ADVANCE_CREDIT -> "Aprobar y Abonar Billetera"
              DemoProofKind.REIMBURSEMENT_PROOF -> "Aprobar y Descontar"
              DemoProofKind.WORKER_RETURN_PROOF -> "Continuar a firma"
            },
          )
        }
      },
      dismissButton = {
        TextButton(onClick = { proofPrompt = null }) { Text("Cancelar") }
      },
    )
  }

  // Realistic Expense Item Editor Dialog (with DJ & out-of-cycle cycle period detection)
  if (showItemEditor) {
    ExpenseItemEditorDialog(
      initialItem = editingDemoItem,
      defaultDateIso = currentTodayDateKey(),
      showDocNumberField = true,
      periodFrom = demo.report?.periodFrom.orEmpty(),
      periodTo = demo.report?.periodTo.orEmpty(),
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
        val extraTag = if (savedItem.isSwornDeclaration || !savedItem.hasReceipt) " (con Declaración Jurada)" else ""
        toast(if (isEdit) "Documento actualizado$extraTag" else "Documento agregado$extraTag · Adjunta su foto")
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
        "Boleta ilegible, falta DJ o monto observado en ${activeReject.stage} (Demo)"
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
