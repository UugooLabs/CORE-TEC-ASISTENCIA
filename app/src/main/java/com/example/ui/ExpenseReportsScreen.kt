package com.example.ui

import android.Manifest
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.export.ExpensePdfExporter
import com.example.export.ExpensePhotoHelper
import com.example.export.GeneratedPdfFile
import com.example.model.AdvanceEligibilityResult
import com.example.model.EmailDispatchDisplay
import com.example.model.EmailDispatchServerRecord
import com.example.model.EmailDispatchStatus
import com.example.model.ExpenseAdvanceRequest
import com.example.model.ExpenseAdvanceStatus
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseAuthorizationStatus
import com.example.model.ExpenseCategory
import com.example.model.ExpenseMonthClassification
import com.example.model.ExpenseReceiptPhoto
import com.example.model.ExpenseReport
import com.example.model.ExpenseReportItem
import com.example.model.ExpenseReportStatus
import com.example.model.ExpenseSuperiorCandidate
import com.example.model.ExpenseSuperiorResolution
import com.example.model.ExpenseWallet
import com.example.model.OutboxDispatchItem
import com.example.model.Project
import com.example.model.UserExpenseProfile
import com.example.model.WorkspaceExpenseSettings
import com.example.model.buildAdvanceToAccountingEmailBody
import com.example.model.buildAdvanceToAccountingEmailSubject
import com.example.model.buildAdvanceToFinanceEmailBody
import com.example.model.buildAdvanceToFinanceEmailSubject
import com.example.model.checkAdvanceEligibility
import com.example.model.classifyExpenseItemMonth
import com.example.model.computeWalletApplication
import com.example.model.currentTodayDateKey
import com.example.model.deduplicateExpenseAuthorizations
import com.example.model.extractExpensePeriodMonth
import com.example.model.formatClpCurrency
import com.example.model.formatExpensePeriodMonthLabel
import com.example.model.formatIsoDateToDashDdMmYyyy
import com.example.model.normalizeExpenseMonthPeriod
import com.example.model.resolveEffectiveAuthorizationForReport
import com.example.model.resolveEffectiveDispatchDisplay
import com.example.model.resolveExpenseSuperiorCandidates
import com.example.model.resolveWorkerProfileForIdentity
import com.example.ui.components.DirectSendAdvanceEmailDialog
import com.example.ui.components.DirectSendExpenseEmailDialog
import com.example.ui.components.EmailDispatchStatusBar
import com.example.ui.components.ExpenseAuthorizationReviewDialog
import com.example.ui.components.ExpenseItemEditorDialog
import com.example.ui.components.ExpensePdfReadyDialog
import com.example.ui.components.ManualDateMillisPickerDialog
import com.example.ui.components.PlatinumExpenseSettingsDialog
import com.example.ui.components.SignaturePadDialog
import com.example.ui.components.decodeSignatureDataUrlToImageBitmap
import com.example.ui.components.formatUtcMillisToIsoDateKey
import com.example.ui.components.isoDateKeyToUtcMillis
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ExpenseDateTarget {
  SUBMISSION_DATE,
}

private enum class ExpenseWorkspaceTab(val label: String) {
  WALLET_AND_REPORTS("Billetera y Gastos"),
  SUPERVISOR_TRAY("Por Revisar"),
  FINANCE_TRAY("Finanzas"),
  ACCOUNTING_TRAY("Contabilidad"),
  DEMO_SANDBOX("🧪 Modo Test"),
}

private enum class AdvanceEmailStage {
  TO_FINANCE,
  TO_ACCOUNTING,
}

private data class AdvanceEmailLaunchTarget(
  val stage: AdvanceEmailStage,
  val advance: ExpenseAdvanceRequest,
  val pdfFile: File,
)

private data class RendicionArchiveEmailLaunchTarget(
  val report: ExpenseReport,
  val authorization: ExpenseAuthorizationRequest,
  val pdfFiles: List<GeneratedPdfFile>,
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExpenseReportsScreen(
  viewModel: ProjectsViewModel,
  userDisplayName: String,
  userEmail: String,
  userId: String,
  isRootTab: Boolean = false,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val context = LocalContext.current
  val snackbarHostState = remember { SnackbarHostState() }

  val capabilities by viewModel.effectiveCapabilities.collectAsStateWithLifecycle()
  val projectsState by viewModel.projectsState.collectAsStateWithLifecycle()
  val activeProjects = remember(projectsState) {
    ((projectsState as? UiState.Success)?.data ?: emptyList()).filter { !it.deleted }
  }
  val workerProfiles by viewModel.workerProfilesState.collectAsStateWithLifecycle()
  val workspaceAdminsConfig by viewModel.workspaceAdminsConfig.collectAsStateWithLifecycle()
  val expenseSettings by viewModel.workspaceExpenseSettings.collectAsStateWithLifecycle()
  val userExpenseProfile by viewModel.userExpenseProfileState.collectAsStateWithLifecycle()
  val savedReports by viewModel.expenseReportsState.collectAsStateWithLifecycle()
  val authorizations by viewModel.expenseAuthorizationsState.collectAsStateWithLifecycle()
  val receiptPhotosMap by viewModel.expenseReceiptPhotosState.collectAsStateWithLifecycle()
  val expenseWallet by viewModel.expenseWalletState.collectAsStateWithLifecycle()
  val walletTransactions by viewModel.expenseWalletTransactionsState.collectAsStateWithLifecycle()
  val expenseAdvances by viewModel.expenseAdvancesState.collectAsStateWithLifecycle()
  val outboxDispatches by viewModel.outboxDispatchesState.collectAsStateWithLifecycle()
  val serverEmailDispatches by viewModel.serverEmailDispatchesState.collectAsStateWithLifecycle()
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
  val coroutineScope = rememberCoroutineScope()

  val cleanUserEmail = remember(userEmail) { userEmail.trim().lowercase(Locale.ROOT) }
  val isFinanceHead = remember(expenseSettings, cleanUserEmail) {
    expenseSettings.isFinanceHead(cleanUserEmail)
  }
  val isAccountingHead = remember(expenseSettings, cleanUserEmail) {
    expenseSettings.isAccountingHead(cleanUserEmail)
  }

  val myWorkerProfile = remember(workerProfiles, userEmail) {
    resolveWorkerProfileForIdentity(workerProfiles, userEmail, userDisplayName)
  }
  val signatureBitmap = remember(userExpenseProfile.signatureDataUrl) {
    decodeSignatureDataUrlToImageBitmap(userExpenseProfile.signatureDataUrl)
  }
  val incomingAuthorizations = remember(authorizations, userEmail) {
    deduplicateExpenseAuthorizations(authorizations)
      .filter { it.approverEmail.equals(userEmail.trim(), ignoreCase = true) }
      .sortedWith(
        compareBy<ExpenseAuthorizationRequest> {
          if (it.resolvedStatus == ExpenseAuthorizationStatus.PENDIENTE) 0 else 1
        }.thenByDescending { maxOf(it.resolvedAtMillis, it.requestedAtMillis) },
      )
  }

  val mySubmittedAdvances = remember(expenseAdvances, cleanUserEmail, userId) {
    expenseAdvances.filter {
      it.requesterUid == userId || it.requesterEmail.equals(cleanUserEmail, ignoreCase = true)
    }
  }
  val incomingSupervisorAdvances = remember(expenseAdvances, cleanUserEmail) {
    expenseAdvances.filter { it.approverEmail.equals(cleanUserEmail, ignoreCase = true) }
  }
  val advanceEligibility = remember(
    cleanUserEmail,
    userId,
    expenseAdvances,
    authorizations,
    expenseWallet.balanceClp,
  ) {
    checkAdvanceEligibility(
      userEmail = cleanUserEmail,
      userUid = userId,
      advances = expenseAdvances,
      authorizations = authorizations,
      walletBalance = expenseWallet.balanceClp,
    )
  }
  val myPendingReturns = remember(authorizations, cleanUserEmail, userId) {
    deduplicateExpenseAuthorizations(authorizations).filter { auth ->
      val isMine = (userId.isNotBlank() && auth.requesterUid == userId) ||
        (cleanUserEmail.isNotBlank() && auth.requesterEmail.equals(cleanUserEmail, ignoreCase = true))
      isMine &&
        auth.settlementType.equals("DEVOLUCION", ignoreCase = true) &&
        auth.returnStatus.equals("PENDIENTE_TRABAJADOR", ignoreCase = true)
    }
  }
  val financeTrayAdvances = remember(expenseAdvances, isFinanceHead, capabilities.isPlatinumEffective) {
    if (!isFinanceHead && !capabilities.isPlatinumEffective) emptyList()
    else expenseAdvances.filter { adv ->
      adv.resolvedStatus == ExpenseAdvanceStatus.ENVIADA_A_FINANZAS ||
        adv.resolvedStatus == ExpenseAdvanceStatus.APROBADA_FINANZAS_POR_ENVIAR ||
        adv.resolvedStatus == ExpenseAdvanceStatus.ENVIADA_A_CONTABILIDAD ||
        adv.resolvedStatus == ExpenseAdvanceStatus.CONTABILIZADA_APROBADA ||
        adv.resolvedStatus == ExpenseAdvanceStatus.RECHAZADA_FINANZAS ||
        adv.resolvedStatus == ExpenseAdvanceStatus.RECHAZADA_CONTABILIDAD
    }
  }
  val financeTrayRendiciones = remember(authorizations, isFinanceHead, capabilities.isPlatinumEffective) {
    if (!isFinanceHead && !capabilities.isPlatinumEffective) emptyList()
    else deduplicateExpenseAuthorizations(authorizations)
      .filter { it.isAccountingApproved }
      .sortedWith(
        compareBy<ExpenseAuthorizationRequest> { auth ->
          when {
            !auth.isFinanceApproved && !auth.financeStatus.contains("RECHAZ", ignoreCase = true) -> 0
            auth.returnStatus.equals("DEVOLUCION_ENVIADA", ignoreCase = true) -> 1
            auth.isFinanceApproved && !auth.isArchivedClosed -> 2
            else -> 3
          }
        }.thenByDescending { maxOf(it.financeApprovedAtMillis, it.accountingApprovedAtMillis, it.resolvedAtMillis) },
      )
  }
  val accountingTrayAdvances = remember(expenseAdvances, isAccountingHead, capabilities.isPlatinumEffective) {
    if (!isAccountingHead && !capabilities.isPlatinumEffective) emptyList()
    else expenseAdvances.filter { adv ->
      adv.resolvedStatus == ExpenseAdvanceStatus.ENVIADA_A_CONTABILIDAD ||
        adv.resolvedStatus == ExpenseAdvanceStatus.CONTABILIZADA_APROBADA ||
        adv.resolvedStatus == ExpenseAdvanceStatus.RECHAZADA_CONTABILIDAD
    }
  }
  val accountingTrayRendiciones = remember(authorizations, isAccountingHead, capabilities.isPlatinumEffective) {
    if (!isAccountingHead && !capabilities.isPlatinumEffective) emptyList()
    else deduplicateExpenseAuthorizations(authorizations)
      .filter { it.resolvedStatus == ExpenseAuthorizationStatus.APROBADA }
      .sortedWith(
        compareBy<ExpenseAuthorizationRequest> {
          if (!it.isAccountingApproved && !it.accountingStatus.contains("RECHAZ", ignoreCase = true)) 0 else 1
        }.thenByDescending { maxOf(it.accountingApprovedAtMillis, it.resolvedAtMillis, it.requestedAtMillis) },
      )
  }
  val accountingArchiveRendiciones = remember(authorizations, isAccountingHead, capabilities.isPlatinumEffective) {
    if (!isAccountingHead && !capabilities.isPlatinumEffective) emptyList()
    else deduplicateExpenseAuthorizations(authorizations)
      .filter {
        it.isFinanceApproved &&
          !it.returnStatus.equals("PENDIENTE_TRABAJADOR", ignoreCase = true)
      }
      .sortedWith(
        compareBy<ExpenseAuthorizationRequest> { if (!it.isArchivedClosed) 0 else 1 }
          .thenByDescending { maxOf(it.accountingArchivedAtMillis, it.financeApprovedAtMillis, it.resolvedAtMillis) },
      )
  }

  var activeTab by remember { mutableStateOf(ExpenseWorkspaceTab.WALLET_AND_REPORTS) }
  var autoTabInitialized by remember { mutableStateOf(false) }

  LaunchedEffect(isFinanceHead, isAccountingHead) {
    if (!autoTabInitialized) {
      when {
        isFinanceHead -> {
          activeTab = ExpenseWorkspaceTab.FINANCE_TRAY
          autoTabInitialized = true
        }
        isAccountingHead -> {
          activeTab = ExpenseWorkspaceTab.ACCOUNTING_TRAY
          autoTabInitialized = true
        }
      }
    }
  }

  LaunchedEffect(userId, cleanUserEmail) {
    viewModel.ensureZeroExpenseWalletInitialized()
    viewModel.ensureEmailOutboxInitialized(context.applicationContext)
  }

  var editingReport by remember { mutableStateOf<ExpenseReport?>(null) }
  var localDraftPhotoSessionId by remember { mutableStateOf(UUID.randomUUID().toString().take(8)) }
  var showSignatureDialog by remember { mutableStateOf(false) }
  var showPlatinumSettingsDialog by remember { mutableStateOf(false) }
  var showWalletLedgerDialog by remember { mutableStateOf(false) }
  var showAdvanceFormDialog by remember { mutableStateOf(false) }
  var editingAdvanceTarget by remember { mutableStateOf<ExpenseAdvanceRequest?>(null) }
  var reviewingSupervisorAdvance by remember { mutableStateOf<ExpenseAdvanceRequest?>(null) }
  var reviewingFinanceAdvance by remember { mutableStateOf<ExpenseAdvanceRequest?>(null) }
  var reviewingAccountingAdvance by remember { mutableStateOf<ExpenseAdvanceRequest?>(null) }
  var reviewingAccountingRendicion by remember { mutableStateOf<ExpenseAuthorizationRequest?>(null) }
  var reviewingFinanceRendicion by remember { mutableStateOf<ExpenseAuthorizationRequest?>(null) }
  var archivingRendicion by remember { mutableStateOf<ExpenseAuthorizationRequest?>(null) }
  var returningAuthorization by remember { mutableStateOf<ExpenseAuthorizationRequest?>(null) }
  var advanceEmailLaunchTarget by remember { mutableStateOf<AdvanceEmailLaunchTarget?>(null) }
  var archiveEmailLaunchTarget by remember { mutableStateOf<RendicionArchiveEmailLaunchTarget?>(null) }
  var deleteTarget by remember { mutableStateOf<ExpenseReport?>(null) }
  var datePickerTarget by remember { mutableStateOf<ExpenseDateTarget?>(null) }
  var showItemEditor by remember { mutableStateOf(false) }
  var editingItem by remember { mutableStateOf<ExpenseReportItem?>(null) }
  var generatedPdfsForDialog by remember { mutableStateOf<Pair<ExpenseReport, List<GeneratedPdfFile>>?>(null) }
  var generatedPdfsForEmail by remember { mutableStateOf<Pair<ExpenseReport, List<GeneratedPdfFile>>?>(null) }
  var pendingSaveToDeviceBytes by remember { mutableStateOf<ByteArray?>(null) }
  var reviewingAuthorization by remember { mutableStateOf<ExpenseAuthorizationRequest?>(null) }
  var selectedSuperiorEmail by remember { mutableStateOf("") }
  var selectedPhotoItemNumber by remember { mutableStateOf(1) }
  var isProcessingPhoto by remember { mutableStateOf(false) }
  var pendingCameraTempFile by remember { mutableStateOf<File?>(null) }
  var pendingCameraTempUri by remember { mutableStateOf<Uri?>(null) }
  var pendingCameraItemNumber by remember { mutableStateOf(1) }

  val localDraftPhotoKey = remember(localDraftPhotoSessionId) { "draft_$localDraftPhotoSessionId" }
  val activePhotoKey = editingReport?.id?.takeIf { it.isNotBlank() } ?: localDraftPhotoKey
  val activeReportPhotos = remember(receiptPhotosMap, activePhotoKey) {
    (receiptPhotosMap[activePhotoKey] ?: emptyList())
      .sortedWith(compareBy<ExpenseReceiptPhoto> { it.itemNumber }.thenBy { it.capturedAtMillis })
  }

  LaunchedEffect(expenseWallet.balanceClp, editingReport?.id, authorizations) {
    val active = editingReport ?: return@LaunchedEffect
    val auth = resolveEffectiveAuthorizationForReport(active, authorizations)
    val isFrozenApproved = auth?.resolvedStatus == ExpenseAuthorizationStatus.APROBADA && auth.walletDebited
    if (!isFrozenApproved && active.advanceAmount != expenseWallet.balanceClp) {
      editingReport = active.copy(advanceAmount = expenseWallet.balanceClp)
    }
  }

  fun processSelectedPhotoUri(sourceUri: Uri, itemNumber: Int, tempCameraFile: File?) {
    val active = editingReport ?: return
    val photoKey = active.id.ifBlank { localDraftPhotoKey }
    isProcessingPhoto = true
    coroutineScope.launch {
      val result = withContext(Dispatchers.IO) {
        ExpensePhotoHelper.stampAndSaveReceiptPhoto(
          context = context,
          sourceUri = sourceUri,
          itemNumber = itemNumber,
          reportSlug = active.projectName.ifBlank { active.workerName },
          tempCameraFileToDelete = tempCameraFile,
        )
      }
      isProcessingPhoto = false
      result.onSuccess { stamped ->
        val existingList = receiptPhotosMap[photoKey] ?: emptyList()
        val updatedList = existingList + stamped.photo
        viewModel.saveExpenseReceiptPhotos(
          reportKey = photoKey,
          photos = updatedList,
          reportIdForCloud = active.id,
          newlyAddedPhoto = stamped.photo,
        )
        val nextNum = ((updatedList.maxOfOrNull { it.itemNumber } ?: itemNumber) + 1)
          .coerceAtMost(maxOf(active.items.size + 1, itemNumber + 1))
        selectedPhotoItemNumber = nextNum
        val galleryMsg = if (stamped.savedToGallery) " y guardada en galería" else ""
        Toast.makeText(
          context,
          "Foto #${stamped.photo.itemNumber} numerada$galleryMsg",
          Toast.LENGTH_SHORT,
        ).show()
      }.onFailure { err ->
        Toast.makeText(
          context,
          "Error al procesar la foto: ${err.localizedMessage ?: "error"}",
          Toast.LENGTH_LONG,
        ).show()
      }
    }
  }

  val takePictureLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.TakePicture(),
  ) { success ->
    val tempFile = pendingCameraTempFile
    val tempUri = pendingCameraTempUri
    val capturedItemNum = pendingCameraItemNumber
    pendingCameraTempFile = null
    pendingCameraTempUri = null
    if (success && tempUri != null) {
      processSelectedPhotoUri(tempUri, capturedItemNum, tempFile)
    } else if (tempFile != null && tempFile.exists()) {
      runCatching { tempFile.delete() }
    }
  }

  fun launchCameraCapture(itemNumber: Int) {
    runCatching {
      val (tempFile, uri) = ExpensePhotoHelper.createTempCameraUri(context)
      pendingCameraTempFile = tempFile
      pendingCameraTempUri = uri
      pendingCameraItemNumber = itemNumber
      takePictureLauncher.launch(uri)
    }.onFailure { err ->
      Toast.makeText(
        context,
        "No se pudo abrir la cámara: ${err.localizedMessage ?: "error"}",
        Toast.LENGTH_LONG,
      ).show()
    }
  }

  val cameraPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission(),
  ) { granted ->
    if (granted) {
      launchCameraCapture(selectedPhotoItemNumber)
    } else {
      Toast.makeText(
        context,
        "Se requiere permiso de cámara para fotografiar boletas",
        Toast.LENGTH_LONG,
      ).show()
    }
  }

  val pickPhotoLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri ->
    if (uri != null) {
      processSelectedPhotoUri(uri, selectedPhotoItemNumber, null)
    }
  }

  val createDocumentLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument(ExpensePdfExporter.PDF_MIME_TYPE),
  ) { uri ->
    val bytes = pendingSaveToDeviceBytes
    pendingSaveToDeviceBytes = null
    if (uri != null && bytes != null) {
      runCatching {
        context.contentResolver.openOutputStream(uri)?.use { out ->
          out.write(bytes)
          out.flush()
        }
      }.onSuccess {
        Toast.makeText(context, "PDF guardado en tu dispositivo", Toast.LENGTH_SHORT).show()
      }.onFailure { err ->
        Toast.makeText(context, "Error al guardar PDF: ${err.localizedMessage}", Toast.LENGTH_LONG).show()
      }
    }
  }

  LaunchedEffect(savedReports.map { it.id }) {
    savedReports.take(25).forEach { rep ->
      if (rep.id.isNotBlank()) {
        viewModel.syncExpenseReceiptPhotosForReport(context, rep.id)
      }
    }
  }

  LaunchedEffect(feedback) {
    val msg = feedback
    if (!msg.isNullOrBlank()) {
      snackbarHostState.showSnackbar(msg)
      viewModel.clearFeedback()
    }
  }

  BackHandler(enabled = editingReport != null) {
    editingReport = null
  }

  fun shareGeneratedPdfFiles(pdfFiles: List<GeneratedPdfFile>) {
    if (pdfFiles.isEmpty()) return
    runCatching {
      val uris = ArrayList<Uri>(pdfFiles.size)
      pdfFiles.forEach { pdf ->
        uris += FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", pdf.file)
      }
      val shareIntent = if (uris.size == 1) {
        Intent(Intent.ACTION_SEND).apply {
          type = ExpensePdfExporter.PDF_MIME_TYPE
          putExtra(Intent.EXTRA_STREAM, uris.first())
          clipData = ClipData.newUri(context.contentResolver, pdfFiles.first().fileName, uris.first())
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      } else {
        Intent(Intent.ACTION_SEND_MULTIPLE).apply {
          type = ExpensePdfExporter.PDF_MIME_TYPE
          putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
      }
      context.startActivity(Intent.createChooser(shareIntent, "Compartir PDF(s) ADM-PR-02"))
    }.onFailure { err ->
      Toast.makeText(context, "No se pudo compartir: ${err.localizedMessage}", Toast.LENGTH_LONG).show()
    }
  }

  fun exportAndShareAdvancePdf(advance: ExpenseAdvanceRequest, launchEmailStage: AdvanceEmailStage? = null) {
    runCatching {
      val generated = ExpensePdfExporter.writeAnticipoFirmasPdfToCache(context, advance)
      if (launchEmailStage != null) {
        advanceEmailLaunchTarget = AdvanceEmailLaunchTarget(launchEmailStage, advance, generated.file)
      } else {
        shareGeneratedPdfFiles(listOf(generated))
      }
    }.onFailure { err ->
      Toast.makeText(
        context,
        "No se pudo generar el PDF de anticipo: ${err.localizedMessage ?: "error"}",
        Toast.LENGTH_LONG,
      ).show()
    }
  }

  fun startNewReport() {
    val today = currentTodayDateKey()
    val (pFrom, pTo) = normalizeExpenseMonthPeriod(today.take(7))
    val defaultName = userExpenseProfile.workerName
      .ifBlank { myWorkerProfile?.bestDisplayName().orEmpty() }
      .ifBlank { userDisplayName }
      .ifBlank { userEmail.substringBefore("@") }
    val defaultRole = userExpenseProfile.workerRole
      .ifBlank { myWorkerProfile?.resolvedRole?.label.orEmpty() }
    val defaultProject = activeProjects.firstOrNull()
    val fresh = ExpenseReport(
      id = "",
      userId = userId,
      userEmail = userEmail,
      workerName = defaultName,
      workerRut = userExpenseProfile.workerRut,
      workerRole = defaultRole,
      projectId = defaultProject?.id.orEmpty(),
      projectName = defaultProject?.name.orEmpty(),
      periodFrom = pFrom,
      periodTo = pTo,
      submissionDate = today,
      advanceAmount = expenseWallet.balanceClp,
      items = emptyList(),
      includeSignature = userExpenseProfile.hasSignature,
      status = ExpenseReportStatus.BORRADOR.name,
    )
    localDraftPhotoSessionId = UUID.randomUUID().toString().take(8)
    selectedSuperiorEmail = ""
    selectedPhotoItemNumber = 1
    editingReport = fresh
  }

  fun openExistingReport(report: ExpenseReport) {
    selectedSuperiorEmail = report.approverEmail
    val existingPhotos = receiptPhotosMap[report.id] ?: emptyList()
    selectedPhotoItemNumber = ((existingPhotos.maxOfOrNull { it.itemNumber } ?: 0) + 1)
      .coerceIn(1, maxOf(1, report.items.size + 1))
    val auth = resolveEffectiveAuthorizationForReport(report, authorizations)
    val isFrozenApproved = auth?.resolvedStatus == ExpenseAuthorizationStatus.APROBADA && auth.walletDebited
    editingReport = if (!isFrozenApproved) {
      report.copy(advanceAmount = expenseWallet.balanceClp)
    } else {
      report
    }
    if (report.id.isNotBlank()) {
      viewModel.syncExpenseReceiptPhotosForReport(context, report.id)
    }
  }

  fun persistCurrentReport(
    report: ExpenseReport,
    showFeedback: Boolean = true,
    onSaved: (ExpenseReport) -> Unit = {},
  ) {
    val wasBlankId = report.id.isBlank()
    // Sync worker's default name/RUT/cargo to profile if updated
    if (report.workerName != userExpenseProfile.workerName ||
      report.workerRut != userExpenseProfile.workerRut ||
      report.workerRole != userExpenseProfile.workerRole
    ) {
      viewModel.saveUserExpenseProfile(
        workerName = report.workerName,
        workerRut = report.workerRut,
        workerRole = report.workerRole,
        signatureDataUrl = userExpenseProfile.signatureDataUrl,
        feedbackLabel = "",
      )
    }
    viewModel.saveExpenseReport(
      report = report,
      showFeedback = showFeedback,
      onSuccess = { savedId ->
        if (savedId.isNotBlank()) {
          if (wasBlankId) {
            viewModel.migrateAndSyncExpenseReceiptPhotos(context, localDraftPhotoKey, savedId)
          } else {
            viewModel.syncExpenseReceiptPhotosForReport(context, savedId)
          }
        }
        val updated = report.copy(id = savedId)
        editingReport = updated
        onSaved(updated)
      },
    )
  }

  fun resolveReportForAuthorization(auth: ExpenseAuthorizationRequest): ExpenseReport {
    val matched = savedReports.firstOrNull {
      (auth.reportId.isNotBlank() && it.id == auth.reportId) ||
        (auth.id.isNotBlank() && it.authorizationId == auth.id)
    }
    if (matched != null) {
      return if (auth.rendicionNumber.isNotBlank() && matched.rendicionNumber.isBlank()) {
        matched.copy(rendicionNumber = auth.rendicionNumber)
      } else {
        matched
      }
    }
    return ExpenseReport(
      id = auth.reportId,
      userId = auth.requesterUid,
      userEmail = auth.requesterEmail,
      workerName = auth.requesterName,
      workerRole = auth.requesterRole,
      projectId = auth.projectId,
      projectName = auth.projectName,
      periodFrom = auth.periodFrom,
      periodTo = auth.periodTo,
      submissionDate = auth.submissionDate.ifBlank { currentTodayDateKey() },
      advanceAmount = auth.advanceAmountSnapshot,
      items = auth.items,
      totalAmount = auth.totalAmount,
      itemCount = auth.itemCount,
      authorizationId = auth.id,
      approverEmail = auth.approverEmail,
      rendicionNumber = auth.rendicionNumber,
    )
  }

  fun buildPdfPackageFor(
    report: ExpenseReport,
    authorizationOverride: ExpenseAuthorizationRequest? = null,
  ): List<GeneratedPdfFile> {
    val effectiveAuth = authorizationOverride ?: resolveEffectiveAuthorizationForReport(report, authorizations)
    val photoKey = report.id.ifBlank { localDraftPhotoKey }
    val photos = (receiptPhotosMap[photoKey] ?: emptyList())
      .sortedWith(compareBy<ExpenseReceiptPhoto> { it.itemNumber }.thenBy { it.capturedAtMillis })
    return runCatching {
      val workerSigBytes = if (
        report.userEmail.equals(cleanUserEmail, ignoreCase = true) &&
        report.includeSignature &&
        userExpenseProfile.hasSignature
      ) {
        ExpensePhotoHelper.decodeDataUrlImageBytes(userExpenseProfile.signatureDataUrl)
      } else {
        null
      }
      val supSigBytes = ExpensePhotoHelper.decodeDataUrlImageBytes(effectiveAuth?.approverSignatureDataUrl)
      val accSigBytes = ExpensePhotoHelper.decodeDataUrlImageBytes(effectiveAuth?.accountingSignatureDataUrl)
      ExpensePdfExporter.writeRendicionPdfPackage(
        context = context,
        report = report,
        authorization = effectiveAuth,
        photos = photos,
        workerSignaturePngBytes = workerSigBytes,
        supervisorSignaturePngBytes = supSigBytes,
        accountingSignaturePngBytes = accSigBytes,
      )
    }.onFailure { err ->
      Toast.makeText(
        context,
        "No se pudo generar el paquete PDF: ${err.localizedMessage ?: "error"}",
        Toast.LENGTH_LONG,
      ).show()
    }.getOrDefault(emptyList())
  }

  fun buildMonthlyArchivePackageFor(
    report: ExpenseReport,
    authorizationOverride: ExpenseAuthorizationRequest? = null,
  ): List<GeneratedPdfFile> {
    val effectiveAuth = authorizationOverride ?: resolveEffectiveAuthorizationForReport(report, authorizations)
    val primaryPdfs = buildPdfPackageFor(report, effectiveAuth)
    if (primaryPdfs.isEmpty()) return emptyList()
    val workerSigBytes = if (
      report.userEmail.equals(cleanUserEmail, ignoreCase = true) &&
      report.includeSignature &&
      userExpenseProfile.hasSignature
    ) {
      ExpensePhotoHelper.decodeDataUrlImageBytes(userExpenseProfile.signatureDataUrl)
    } else {
      null
    }
    return runCatching {
      ExpensePdfExporter.writeMonthlyArchivePdfPackage(
        context = context,
        primaryReport = report,
        primaryAuth = effectiveAuth,
        primaryPdfFiles = primaryPdfs,
        allAuthorizations = authorizations,
        allAdvances = expenseAdvances,
        photosByReportId = receiptPhotosMap,
        workerSignaturePngBytes = workerSigBytes,
      )
    }.onFailure { err ->
      Toast.makeText(
        context,
        "No se pudo compilar el paquete mensual PDF: ${err.localizedMessage ?: "error"}",
        Toast.LENGTH_LONG,
      ).show()
    }.getOrDefault(primaryPdfs)
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = when {
              editingReport != null -> "Planilla de Rendición"
              activeTab == ExpenseWorkspaceTab.FINANCE_TRAY -> "Bandeja de Finanzas"
              activeTab == ExpenseWorkspaceTab.ACCOUNTING_TRAY -> "Bandeja de Contabilidad"
              activeTab == ExpenseWorkspaceTab.DEMO_SANDBOX -> "Modo Test (Demo)"
              else -> "Billetera y Gastos"
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        navigationIcon = {
          if (!isRootTab || editingReport != null) {
            IconButton(
              onClick = {
                if (editingReport != null) {
                  editingReport = null
                } else {
                  onNavigateBack()
                }
              },
              modifier = Modifier.testTag("expense_back_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Volver",
              )
            }
          }
        },
        actions = {
          if (capabilities.isPlatinumEffective) {
            IconButton(
              onClick = { showPlatinumSettingsDialog = true },
              modifier = Modifier.testTag("expense_platinum_settings_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Configurar correo destino y roles de anticipo",
              )
            }
          }
        },
      )
    },
    floatingActionButton = {
      if (editingReport == null && activeTab == ExpenseWorkspaceTab.WALLET_AND_REPORTS) {
        ExtendedFloatingActionButton(
          onClick = { startNewReport() },
          icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
          text = { Text("Nueva rendición") },
          modifier = Modifier.testTag("expense_new_report_fab"),
        )
      }
    },
  ) { innerPadding ->
    val currentReport = editingReport
    if (currentReport == null) {
      val visibleTabs = remember(
        incomingAuthorizations,
        incomingSupervisorAdvances,
        isFinanceHead,
        isAccountingHead,
        capabilities.isPlatinumEffective,
      ) {
        buildList {
          add(ExpenseWorkspaceTab.WALLET_AND_REPORTS)
          if (incomingAuthorizations.isNotEmpty() || incomingSupervisorAdvances.isNotEmpty() || capabilities.isNonCorporateAdmin) {
            add(ExpenseWorkspaceTab.SUPERVISOR_TRAY)
          }
          if (isFinanceHead || capabilities.isPlatinumEffective) {
            add(ExpenseWorkspaceTab.FINANCE_TRAY)
          }
          if (isAccountingHead || capabilities.isPlatinumEffective) {
            add(ExpenseWorkspaceTab.ACCOUNTING_TRAY)
          }
          if (capabilities.isPlatinumEffective) {
            add(ExpenseWorkspaceTab.DEMO_SANDBOX)
          }
        }
      }
      val safeTab = if (activeTab in visibleTabs) activeTab else ExpenseWorkspaceTab.WALLET_AND_REPORTS
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      ) {
        if (visibleTabs.size > 1) {
          ScrollableTabRow(
            selectedTabIndex = visibleTabs.indexOf(safeTab).coerceAtLeast(0),
            edgePadding = 12.dp,
          ) {
            visibleTabs.forEach { tab ->
              val count = when (tab) {
                ExpenseWorkspaceTab.WALLET_AND_REPORTS -> {
                  mySubmittedAdvances.count { it.resolvedStatus.isRejected } + myPendingReturns.size
                }
                ExpenseWorkspaceTab.SUPERVISOR_TRAY -> {
                  incomingAuthorizations.count { it.resolvedStatus == ExpenseAuthorizationStatus.PENDIENTE } +
                    incomingSupervisorAdvances.count {
                      it.resolvedStatus == ExpenseAdvanceStatus.PENDIENTE_SUPERVISOR ||
                        it.resolvedStatus == ExpenseAdvanceStatus.APROBADA_SUPERVISOR_POR_ENVIAR
                    }
                }
                ExpenseWorkspaceTab.FINANCE_TRAY -> {
                  financeTrayAdvances.count {
                    it.resolvedStatus == ExpenseAdvanceStatus.ENVIADA_A_FINANZAS ||
                      it.resolvedStatus == ExpenseAdvanceStatus.APROBADA_FINANZAS_POR_ENVIAR
                  } + financeTrayRendiciones.count {
                    (!it.isFinanceApproved && !it.financeStatus.contains("RECHAZ", ignoreCase = true)) ||
                      (it.isFinanceApproved && !it.isArchivedClosed && !it.settlementType.equals("DEVOLUCION", ignoreCase = true))
                  }
                }
                ExpenseWorkspaceTab.ACCOUNTING_TRAY -> {
                  accountingTrayAdvances.count {
                    it.resolvedStatus == ExpenseAdvanceStatus.ENVIADA_A_CONTABILIDAD
                  } + accountingTrayRendiciones.count {
                    !it.isAccountingApproved && !it.accountingStatus.contains("RECHAZ", ignoreCase = true)
                  } + accountingArchiveRendiciones.count {
                    !it.isArchivedClosed
                  }
                }
                ExpenseWorkspaceTab.DEMO_SANDBOX -> 0
              }
              val tabTitle = if (count > 0) "${tab.label} ($count)" else tab.label
              Tab(
                selected = safeTab == tab,
                onClick = { activeTab = tab },
                text = { Text(tabTitle, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("expense_tab_${tab.name.lowercase()}"),
              )
            }
          }
        }

        when (safeTab) {
          ExpenseWorkspaceTab.WALLET_AND_REPORTS -> {
            ExpenseReportsListContent(
              wallet = expenseWallet,
              advanceEligibility = advanceEligibility,
              myPendingReturns = myPendingReturns,
              myAdvances = mySubmittedAdvances,
              allVisibleAdvances = expenseAdvances,
              currentUserEmail = cleanUserEmail,
              savedReports = savedReports,
              authorizations = authorizations,
              incomingAuthorizations = emptyList(),
              outboxDispatches = outboxDispatches,
              serverEmailDispatches = serverEmailDispatches,
              receiptPhotosMap = receiptPhotosMap,
              userExpenseProfile = userExpenseProfile,
              signatureBitmap = signatureBitmap,
              expenseSettings = expenseSettings,
              isPlatinum = capabilities.isPlatinumEffective,
              onRequestAdvance = {
                editingAdvanceTarget = null
                showAdvanceFormDialog = true
              },
              onOpenWalletLedger = { showWalletLedgerDialog = true },
              onOpenReturnDialog = { returningAuthorization = it },
              onAcknowledgeRejection = { viewModel.acknowledgeAdvanceRejection(it) },
              onEditResubmitAdvance = { adv ->
                editingAdvanceTarget = adv
                showAdvanceFormDialog = true
              },
              onExportAdvancePdf = { adv -> exportAndShareAdvancePdf(adv) },
              onRetryDispatch = { viewModel.retryEmailOutboxDispatch(context.applicationContext) },
              onOpenSignatureDialog = { showSignatureDialog = true },
              onOpenPlatinumSettings = { showPlatinumSettingsDialog = true },
              onOpenReviewAuthorization = { reviewingAuthorization = it },
              onNewReport = { startNewReport() },
              onSelectReport = { openExistingReport(it) },
              onDeleteReport = { deleteTarget = it },
              modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            )
          }
          ExpenseWorkspaceTab.SUPERVISOR_TRAY -> {
            LazyColumn(
              modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
              contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              item {
                ChainRejectionAlertsBanner(
                  advances = expenseAdvances,
                  currentUserEmail = cleanUserEmail,
                  onAcknowledge = { viewModel.acknowledgeAdvanceRejection(it) },
                )
              }
              if (incomingSupervisorAdvances.isNotEmpty()) {
                item {
                  Text(
                    text = "Solicitudes de anticipo por revisar (${incomingSupervisorAdvances.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  )
                }
                items(incomingSupervisorAdvances, key = { "sup_adv_${it.id}" }) { adv ->
                  val advDispatch = resolveEffectiveDispatchDisplay(
                    sourceRecordId = adv.id,
                    docType = "ANTICIPO",
                    advanceStage = "finance",
                    outboxItems = outboxDispatches,
                    serverDispatches = serverEmailDispatches,
                    legacySentAtMillis = adv.sentToFinanceAtMillis,
                    legacySentToEmail = adv.financeHeadEmail,
                  )
                  SupervisorAdvanceTrayCard(
                    advance = adv,
                    dispatchDisplay = advDispatch,
                    isMutating = isMutating,
                    onReviewClick = { reviewingSupervisorAdvance = it },
                    onSendEmailToFinance = { target ->
                      exportAndShareAdvancePdf(target, AdvanceEmailStage.TO_FINANCE)
                    },
                    onRetryDispatch = { viewModel.retryEmailOutboxDispatch(context.applicationContext) },
                    onExportPdf = { exportAndShareAdvancePdf(it) },
                  )
                }
              }
              if (incomingAuthorizations.isNotEmpty()) {
                item {
                  Text(
                    text = "Rendiciones de gastos por autorizar (${incomingAuthorizations.size})",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  )
                }
                items(incomingAuthorizations, key = { "sup_auth_${it.id}" }) { auth ->
                  val isPend = auth.resolvedStatus == ExpenseAuthorizationStatus.PENDIENTE
                  Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                    modifier = Modifier
                      .fillMaxWidth()
                      .clickable { reviewingAuthorization = auth }
                      .testTag("expense_auth_inbox_card_${auth.id}"),
                  ) {
                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                      Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                          Text(
                            text = auth.requesterName.ifBlank { auth.requesterEmail },
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            modifier = Modifier.weight(1f, fill = false),
                          )
                          ExpenseAuthStatusPill(auth.resolvedStatus)
                        }
                        Text(
                          text = listOfNotNull(
                            auth.projectName.takeIf { it.isNotBlank() },
                            "${auth.itemCount} doc(s)",
                            formatClpCurrency(auth.totalAmount),
                          ).joinToString(" · "),
                          style = MaterialTheme.typography.bodySmall,
                          color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                      }
                      FilledTonalButton(
                        onClick = { reviewingAuthorization = auth },
                        modifier = Modifier
                          .height(48.dp)
                          .testTag("expense_auth_review_button_${auth.id}"),
                      ) {
                        Text(if (isPend) "Revisar" else "Ver")
                      }
                    }
                  }
                }
              }
              if (incomingSupervisorAdvances.isEmpty() && incomingAuthorizations.isEmpty()) {
                item {
                  Text(
                    text = "No tienes solicitudes de anticipo ni rendiciones asignadas para revisar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
          ExpenseWorkspaceTab.FINANCE_TRAY -> {
            LazyColumn(
              modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
              contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              item {
                ChainRejectionAlertsBanner(
                  advances = expenseAdvances,
                  currentUserEmail = cleanUserEmail,
                  onAcknowledge = { viewModel.acknowledgeAdvanceRejection(it) },
                )
              }
              item {
                Text(
                  text = "Rendiciones por aprobar / liquidar (Etapas 6-7 · ${financeTrayRendiciones.size})",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
              }
              if (financeTrayRendiciones.isEmpty()) {
                item {
                  Text(
                    text = "No hay rendiciones pendientes de aprobación de Finanzas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              } else {
                items(financeTrayRendiciones, key = { "fin_rend_${it.id}" }) { auth ->
                  FinanceTrayRendicionCard(
                    authorization = auth,
                    isMutating = isMutating,
                    onReviewClick = { reviewingFinanceRendicion = it },
                    onValidateReturnClick = {},
                    onSendArchiveEmailClick = { target ->
                      val rep = resolveReportForAuthorization(target)
                      val pdfs = buildMonthlyArchivePackageFor(rep, target)
                      if (pdfs.isNotEmpty()) {
                        archiveEmailLaunchTarget = RendicionArchiveEmailLaunchTarget(rep, target, pdfs)
                      }
                    },
                    onExportPdf = { target ->
                      val rep = resolveReportForAuthorization(target)
                      val pdfs = buildMonthlyArchivePackageFor(rep, target)
                      if (pdfs.isNotEmpty()) {
                        generatedPdfsForDialog = rep to pdfs
                      }
                    },
                  )
                }
              }

              item {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                  text = "Anticipos por autorizar (${financeTrayAdvances.size})",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
              }
              if (financeTrayAdvances.isEmpty()) {
                item {
                  Text(
                    text = "No hay anticipos firmados por Supervisor pendientes en Finanzas.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              } else {
                items(financeTrayAdvances, key = { "fin_${it.id}" }) { adv ->
                  val advDispatch = resolveEffectiveDispatchDisplay(
                    sourceRecordId = adv.id,
                    docType = "ANTICIPO",
                    advanceStage = "accounting",
                    outboxItems = outboxDispatches,
                    serverDispatches = serverEmailDispatches,
                    legacySentAtMillis = adv.sentToAccountingAtMillis,
                    legacySentToEmail = adv.accountingHeadEmail,
                  )
                  FinanceTrayAdvanceCard(
                    advance = adv,
                    dispatchDisplay = advDispatch,
                    isMutating = isMutating,
                    onReviewClick = { reviewingFinanceAdvance = it },
                    onSendEmailToAccounting = { target ->
                      exportAndShareAdvancePdf(target, AdvanceEmailStage.TO_ACCOUNTING)
                    },
                    onRetryDispatch = { viewModel.retryEmailOutboxDispatch(context.applicationContext) },
                    onExportPdf = { exportAndShareAdvancePdf(it) },
                  )
                }
              }
            }
          }
          ExpenseWorkspaceTab.ACCOUNTING_TRAY -> {
            LazyColumn(
              modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
              contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
              verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
              item {
                ChainRejectionAlertsBanner(
                  advances = expenseAdvances,
                  currentUserEmail = cleanUserEmail,
                  onAcknowledge = { viewModel.acknowledgeAdvanceRejection(it) },
                )
              }
              item {
                Text(
                  text = "Anticipos por acreditar (${accountingTrayAdvances.size})",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
              }
              if (accountingTrayAdvances.isEmpty()) {
                item {
                  Text(
                    text = "No hay anticipos pendientes en Contabilidad.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              } else {
                items(accountingTrayAdvances, key = { "acc_${it.id}" }) { adv ->
                  AccountingTrayAdvanceCard(
                    advance = adv,
                    isMutating = isMutating,
                    onReviewClick = { reviewingAccountingAdvance = it },
                    onExportPdf = { exportAndShareAdvancePdf(it) },
                  )
                }
              }
              item {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                  text = "Rendiciones Etapa 5 · Revisión y N° REN (${accountingTrayRendiciones.size})",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
              }
              if (accountingTrayRendiciones.isEmpty()) {
                item {
                  Text(
                    text = "No hay rendiciones con V°B° de Supervisor pendientes de revisión.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              } else {
                items(accountingTrayRendiciones, key = { "acc_rend_${it.id}" }) { auth ->
                  AccountingTrayRendicionCard(
                    authorization = auth,
                    isMutating = isMutating,
                    onReviewClick = { reviewingAccountingRendicion = it },
                    onExportPdf = { target ->
                      val rep = resolveReportForAuthorization(target)
                      val pdfs = buildPdfPackageFor(rep, target)
                      if (pdfs.isNotEmpty()) {
                        generatedPdfsForDialog = rep to pdfs
                      }
                    },
                  )
                }
              }
              item {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                  text = "Archivo y Cierre · Etapa 8 (${accountingArchiveRendiciones.size})",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
              }
              if (accountingArchiveRendiciones.isEmpty()) {
                item {
                  Text(
                    text = "No hay rendiciones aprobadas por Finanzas listas para archivar.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              } else {
                items(accountingArchiveRendiciones, key = { "acc_arch_${it.id}" }) { auth ->
                  AccountingArchiveRendicionCard(
                    authorization = auth,
                    isMutating = isMutating,
                    onArchiveClick = { archivingRendicion = it },
                    onExportPdf = { target ->
                      val rep = resolveReportForAuthorization(target)
                      val pdfs = buildMonthlyArchivePackageFor(rep, target)
                      if (pdfs.isNotEmpty()) {
                        generatedPdfsForDialog = rep to pdfs
                      }
                    },
                  )
                }
              }
            }
          }
          ExpenseWorkspaceTab.DEMO_SANDBOX -> {
            if (capabilities.isPlatinumEffective) {
              ExpenseDemoSandboxTab(
                userId = userId,
                userDisplayName = userExpenseProfile.workerName.ifBlank { userDisplayName },
                userEmail = cleanUserEmail,
                workerRut = userExpenseProfile.workerRut,
                workerRole = userExpenseProfile.workerRole.ifBlank { "Administrador Platinum" },
                defaultProjectName = activeProjects.firstOrNull()?.name ?: "Parque Cururos (Demo)",
                modifier = Modifier
                  .weight(1f)
                  .fillMaxWidth(),
              )
            }
          }
        }
      }
    } else {
      val selectedProjForReport = remember(activeProjects, currentReport.projectId, currentReport.projectName) {
        activeProjects.firstOrNull { it.id == currentReport.projectId }
          ?: activeProjects.firstOrNull { it.name.equals(currentReport.projectName, ignoreCase = true) }
      }
      val superiorResolution = remember(
        userEmail,
        userId,
        capabilities.activePreview,
        capabilities.effectiveAdminTier,
        capabilities.isBodegueroEffective,
        selectedProjForReport,
        activeProjects,
        workerProfiles,
        workspaceAdminsConfig,
        expenseSettings,
      ) {
        resolveExpenseSuperiorCandidates(
          currentUserEmail = userEmail,
          currentUserUid = userId,
          effectiveRole = capabilities.activePreview?.simulatedRole,
          effectiveAdminTier = capabilities.effectiveAdminTier,
          isBodegueroEffective = capabilities.isBodegueroEffective,
          selectedProject = selectedProjForReport,
          allProjects = activeProjects,
          workerProfiles = workerProfiles,
          workspaceAdminsConfig = workspaceAdminsConfig,
          expenseSettings = expenseSettings,
        )
      }
      val effectiveAuth = remember(currentReport, authorizations) {
        resolveEffectiveAuthorizationForReport(currentReport, authorizations)
      }
      val reportDispatchDisplay = remember(currentReport, outboxDispatches, serverEmailDispatches) {
        resolveEffectiveDispatchDisplay(
          sourceRecordId = currentReport.id,
          docType = "RENDICION",
          advanceStage = "",
          outboxItems = outboxDispatches,
          serverDispatches = serverEmailDispatches,
          legacySentAtMillis = currentReport.sentAtMillis,
          legacySentToEmail = currentReport.sentToEmail,
        )
      }
      ExpenseReportEditorContent(
        report = currentReport,
        walletBalance = expenseWallet.balanceClp,
        activeProjects = activeProjects,
        userExpenseProfile = userExpenseProfile,
        signatureBitmap = signatureBitmap,
        expenseSettings = expenseSettings,
        superiorResolution = superiorResolution,
        selectedSuperiorEmail = selectedSuperiorEmail.ifBlank {
          currentReport.approverEmail.ifBlank {
            superiorResolution.candidates.firstOrNull()?.email.orEmpty()
          }
        },
        effectiveAuthorization = effectiveAuth,
        dispatchDisplay = reportDispatchDisplay,
        reportPhotos = activeReportPhotos,
        selectedPhotoItemNumber = selectedPhotoItemNumber,
        isProcessingPhoto = isProcessingPhoto,
        isMutating = isMutating,
        onRetryDispatch = { viewModel.retryEmailOutboxDispatch(context.applicationContext) },
        onUpdateReport = { editingReport = it },
        onPickDate = { target -> datePickerTarget = target },
        onAddItem = {
          editingItem = null
          showItemEditor = true
        },
        onEditItem = { item ->
          editingItem = item
          showItemEditor = true
        },
        onDeleteItem = { item ->
          editingReport = currentReport.copy(
            items = currentReport.items.filterNot { it.id == item.id },
          )
        },
        onSelectSuperior = { selectedSuperiorEmail = it.email },
        onRequestAuthorization = { candidate ->
          if (currentReport.items.isEmpty()) {
            Toast.makeText(context, "Agrega al menos un gasto antes de enviar.", Toast.LENGTH_SHORT).show()
            return@ExpenseReportEditorContent
          }
          if (activeReportPhotos.size < currentReport.items.size) {
            val missing = currentReport.items.size - activeReportPhotos.size
            Toast.makeText(
              context,
              "Falta adjuntar respaldo en $missing gasto(s) (mínimo 1 foto por cada gasto).",
              Toast.LENGTH_LONG,
            ).show()
            return@ExpenseReportEditorContent
          }
          if (currentReport.items.any {
              classifyExpenseItemMonth(it.date, currentReport.periodFrom, currentReport.periodTo) ==
                ExpenseMonthClassification.FUTURE_MONTH_BLOCKED
            }
          ) {
            Toast.makeText(
              context,
              "Hay boletas con fecha de un mes posterior al período rendido. Corrígelas antes de enviar.",
              Toast.LENGTH_LONG,
            ).show()
            return@ExpenseReportEditorContent
          }
          persistCurrentReport(currentReport, showFeedback = false) { saved ->
            viewModel.sendExpenseAuthorizationRequest(
              report = saved,
              approverEmail = candidate.email,
              approverName = candidate.displayName,
              approverRole = candidate.roleLabel,
              localPhotoKey = activePhotoKey,
              context = context,
              onSuccess = { created ->
                editingReport = saved.copy(
                  authorizationId = created.id,
                  approverEmail = created.approverEmail,
                  rendicionNumber = created.rendicionNumber.ifBlank { saved.rendicionNumber },
                )
              },
            )
          }
        },
        onSelectPhotoItemNumber = { selectedPhotoItemNumber = it },
        onCapturePhoto = {
          val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA,
          ) == PackageManager.PERMISSION_GRANTED
          if (granted) {
            launchCameraCapture(selectedPhotoItemNumber)
          } else {
            cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
          }
        },
        onPickGalleryPhoto = {
          pickPhotoLauncher.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
          )
        },
        onDeletePhoto = { photo ->
          val updated = activeReportPhotos.filterNot { it.id == photo.id }
          viewModel.deleteExpenseReceiptPhoto(
            reportKey = activePhotoKey,
            reportIdForCloud = currentReport.id,
            photoToDelete = photo,
            remainingPhotos = updated,
          )
        },
        onOpenSignatureDialog = { showSignatureDialog = true },
        onClearSavedSignature = {
          viewModel.saveUserExpenseProfile(
            workerName = currentReport.workerName.ifBlank { userExpenseProfile.workerName },
            workerRut = currentReport.workerRut.ifBlank { userExpenseProfile.workerRut },
            workerRole = currentReport.workerRole.ifBlank { userExpenseProfile.workerRole },
            signatureDataUrl = "",
            feedbackLabel = "Firma eliminada",
          )
          editingReport = currentReport.copy(includeSignature = false)
        },
        onSaveDraft = {
          persistCurrentReport(currentReport, showFeedback = true)
        },
        onGeneratePdf = {
          persistCurrentReport(currentReport, showFeedback = false) { saved ->
            val pdfs = buildPdfPackageFor(saved)
            if (pdfs.isNotEmpty()) {
              generatedPdfsForDialog = saved to pdfs
            }
          }
        },
        onSendEmail = {
          if (currentReport.items.isEmpty()) {
            Toast.makeText(context, "Agrega al menos un gasto antes de enviar.", Toast.LENGTH_SHORT).show()
            return@ExpenseReportEditorContent
          }
          if (activeReportPhotos.size < currentReport.items.size) {
            val missing = currentReport.items.size - activeReportPhotos.size
            Toast.makeText(
              context,
              "Falta adjuntar respaldo en $missing gasto(s) (mínimo 1 foto por cada gasto).",
              Toast.LENGTH_LONG,
            ).show()
            return@ExpenseReportEditorContent
          }
          persistCurrentReport(currentReport, showFeedback = false) { saved ->
            val pdfs = buildPdfPackageFor(saved)
            if (pdfs.isNotEmpty()) {
              generatedPdfsForEmail = saved to pdfs
            }
          }
        },
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      )
    }
  }

  // Dialogs
  if (showSignatureDialog) {
    SignaturePadDialog(
      onDismiss = { showSignatureDialog = false },
      onSaveSignature = { dataUrl ->
        val active = editingReport
        viewModel.saveUserExpenseProfile(
          workerName = active?.workerName?.ifBlank { userExpenseProfile.workerName } ?: userExpenseProfile.workerName,
          workerRut = active?.workerRut?.ifBlank { userExpenseProfile.workerRut } ?: userExpenseProfile.workerRut,
          workerRole = active?.workerRole?.ifBlank { userExpenseProfile.workerRole } ?: userExpenseProfile.workerRole,
          signatureDataUrl = dataUrl,
          feedbackLabel = "Firma guardada correctamente",
          onSuccess = {
            if (active != null) {
              editingReport = active.copy(includeSignature = true)
            }
            showSignatureDialog = false
          },
        )
      },
    )
  }

  if (showPlatinumSettingsDialog && capabilities.isPlatinumEffective) {
    PlatinumExpenseSettingsDialog(
      currentSettings = expenseSettings,
      workerProfiles = workerProfiles,
      isSaving = isMutating,
      onDismiss = { showPlatinumSettingsDialog = false },
      onSave = { recipient, cc, prefix, showDocNumber, financeHeadEmail, accountingHeadEmail, ownerHeadEmail ->
        viewModel.saveWorkspaceExpenseSettings(
          defaultRecipientEmail = recipient,
          defaultCcEmails = cc,
          defaultSubjectPrefix = prefix,
          showDocNumberInForm = showDocNumber,
          financeHeadEmail = financeHeadEmail,
          accountingHeadEmail = accountingHeadEmail,
          ownerHeadEmail = ownerHeadEmail,
          onSuccess = { showPlatinumSettingsDialog = false },
        )
      },
    )
  }

  if (showWalletLedgerDialog) {
    WalletTransactionsLedgerDialog(
      wallet = expenseWallet,
      transactions = walletTransactions,
      onDismiss = { showWalletLedgerDialog = false },
    )
  }

  if (showAdvanceFormDialog) {
    AdvanceRequestFormDialog(
      initialAdvance = editingAdvanceTarget,
      activeProjects = activeProjects,
      workerProfiles = workerProfiles,
      workspaceAdminsConfig = workspaceAdminsConfig,
      expenseSettings = expenseSettings,
      advanceEligibility = advanceEligibility,
      userExpenseProfile = userExpenseProfile,
      userEmail = cleanUserEmail,
      userUid = userId,
      userDisplayName = userDisplayName,
      effectiveRole = capabilities.activePreview?.simulatedRole,
      effectiveAdminTier = capabilities.effectiveAdminTier,
      isBodegueroEffective = capabilities.isBodegueroEffective,
      isSaving = isMutating,
      onDismiss = {
        showAdvanceFormDialog = false
        editingAdvanceTarget = null
      },
      onSubmit = { existingId, reqName, reqRut, reqRole, projId, projName, amt, reasonTxt, sigUrl, approver ->
        viewModel.submitOrResubmitExpenseAdvance(
          existingAdvanceId = existingId,
          requesterName = reqName,
          requesterRut = reqRut,
          requesterRole = reqRole,
          projectId = projId,
          projectName = projName,
          amount = amt,
          reason = reasonTxt,
          requesterSignatureDataUrl = sigUrl,
          approverEmail = approver.email,
          approverName = approver.displayName,
          approverRole = approver.roleLabel,
          onSuccess = {
            showAdvanceFormDialog = false
            editingAdvanceTarget = null
          },
        )
      },
    )
  }

  val retAuthToSubmit = returningAuthorization
  if (retAuthToSubmit != null) {
    WorkerReturnProofDialog(
      authorization = retAuthToSubmit,
      savedSignatureDataUrl = userExpenseProfile.signatureDataUrl,
      isSaving = isMutating,
      onDismiss = { returningAuthorization = null },
      onSubmit = { sigUrl, receiptUrl, comment ->
        viewModel.submitAuthorizationReturnProof(
          authorizationId = retAuthToSubmit.id,
          workerSignatureDataUrl = sigUrl,
          returnReceiptDataUrl = receiptUrl,
          comment = comment,
          context = context.applicationContext,
          onSuccess = { returningAuthorization = null },
        )
      },
    )
  }

  val supAdvToReview = reviewingSupervisorAdvance
  if (supAdvToReview != null) {
    AdvanceReviewSignatureDialog(
      titleText = "Revisar solicitud de anticipo",
      approveActionLabel = "Aprobar y firmar",
      requireSignature = true,
      savedSignatureDataUrl = userExpenseProfile.signatureDataUrl,
      advance = supAdvToReview,
      isSaving = isMutating,
      onDismiss = { reviewingSupervisorAdvance = null },
      onSubmit = { approve, sigUrl, comment ->
        viewModel.resolveAdvanceAsSupervisor(
          advanceId = supAdvToReview.id,
          approve = approve,
          signatureDataUrl = sigUrl,
          comment = comment,
          onSuccess = { reviewingSupervisorAdvance = null },
        )
      },
    )
  }

  val finAdvToReview = reviewingFinanceAdvance
  if (finAdvToReview != null) {
    FinanceAdvanceDepositDialog(
      advance = finAdvToReview,
      isSaving = isMutating,
      onDismiss = { reviewingFinanceAdvance = null },
      onSubmit = { approve, transferReceiptDataUrl, transferDateIso, transferNote, comment ->
        viewModel.resolveAdvanceAsFinance(
          advanceId = finAdvToReview.id,
          approve = approve,
          transferReceiptDataUrl = transferReceiptDataUrl,
          transferDateIso = transferDateIso,
          transferNote = transferNote,
          comment = comment,
          onSuccess = { reviewingFinanceAdvance = null },
        )
      },
    )
  }

  val accAdvToReview = reviewingAccountingAdvance
  if (accAdvToReview != null) {
    AccountingAdvanceSignatureDialog(
      advance = accAdvToReview,
      savedSignatureDataUrl = userExpenseProfile.signatureDataUrl,
      isSaving = isMutating,
      onDismiss = { reviewingAccountingAdvance = null },
      onSubmit = { approve, accSigUrl, comment ->
        viewModel.finalizeAdvanceAsAccounting(
          advanceId = accAdvToReview.id,
          approve = approve,
          accountingSignatureDataUrl = accSigUrl,
          comment = comment,
          onSuccess = { reviewingAccountingAdvance = null },
        )
      },
    )
  }

  val accRendToReview = reviewingAccountingRendicion
  if (accRendToReview != null) {
    AccountingRendicionReviewDialog(
      authorization = accRendToReview,
      savedSignatureDataUrl = userExpenseProfile.signatureDataUrl,
      isSaving = isMutating,
      onDismiss = { reviewingAccountingRendicion = null },
      onSubmit = { approve, rejectMode, accSigUrl, comment ->
        viewModel.finalizeExpenseAuthorizationAsAccounting(
          authorizationId = accRendToReview.id,
          approve = approve,
          accountingSignatureDataUrl = accSigUrl,
          comment = comment,
          observeOnly = rejectMode == "OBSERVADA",
          onSuccess = { reviewingAccountingRendicion = null },
        )
      },
    )
  }

  val finRendToReview = reviewingFinanceRendicion
  if (finRendToReview != null) {
    FinanceRendicionReviewDialog(
      authorization = finRendToReview,
      isSaving = isMutating,
      onDismiss = { reviewingFinanceRendicion = null },
      onSubmit = { decision, settlementType, reimbReceiptUrl, reimbAmount, reimbDateIso, comment ->
        viewModel.resolveExpenseAuthorizationAsFinance(
          authorizationId = finRendToReview.id,
          decision = decision,
          settlementType = settlementType,
          reimbursementReceiptDataUrl = reimbReceiptUrl,
          reimbursementAmount = reimbAmount,
          reimbursementDateIso = reimbDateIso,
          comment = comment,
          onSuccess = { reviewingFinanceRendicion = null },
        )
      },
    )
  }

  val archiveTarget = archivingRendicion
  if (archiveTarget != null) {
    AccountingArchiveDialog(
      authorization = archiveTarget,
      isSaving = isMutating,
      onDismiss = { archivingRendicion = null },
      onConfirmArchive = { comment ->
        viewModel.archiveAndCloseExpenseAuthorization(
          authorizationId = archiveTarget.id,
          comment = comment,
          onSuccess = { archivingRendicion = null },
        )
      },
    )
  }

  val emailLaunch = advanceEmailLaunchTarget
  if (emailLaunch != null) {
    val isToFinance = emailLaunch.stage == AdvanceEmailStage.TO_FINANCE
    val advStageStr = if (isToFinance) "finance" else "accounting"
    val workerCopyEmail = cleanUserEmail.ifBlank {
      if (isToFinance) emailLaunch.advance.approverEmail else emailLaunch.advance.financeHeadEmail
    }
    DirectSendAdvanceEmailDialog(
      titleText = if (isToFinance) "Enviar anticipo PDF a Finanzas" else "Enviar anticipo PDF a Contabilidad",
      recipientRoleLabel = if (isToFinance) "Jefa de Finanzas" else "Jefa de Contabilidad",
      defaultToEmail = if (isToFinance) {
        expenseSettings.financeHeadEmail.ifBlank { emailLaunch.advance.financeHeadEmail }
      } else {
        expenseSettings.accountingHeadEmail.ifBlank { emailLaunch.advance.accountingHeadEmail }
      },
      defaultCcEmails = expenseSettings.defaultCcEmails,
      workerCopyEmail = workerCopyEmail,
      defaultSubject = if (isToFinance) {
        buildAdvanceToFinanceEmailSubject(emailLaunch.advance)
      } else {
        buildAdvanceToAccountingEmailSubject(emailLaunch.advance)
      },
      defaultBody = if (isToFinance) {
        buildAdvanceToFinanceEmailBody(emailLaunch.advance)
      } else {
        buildAdvanceToAccountingEmailBody(emailLaunch.advance)
      },
      pdfFile = emailLaunch.pdfFile,
      advance = emailLaunch.advance,
      isBusy = isMutating,
      onDismiss = { advanceEmailLaunchTarget = null },
      onConfirmSend = { toEmail, ccEmails, subject, customMessage ->
        viewModel.enqueueAdvanceEmail(
          context = context.applicationContext,
          advance = emailLaunch.advance,
          stage = advStageStr,
          pdfFiles = listOf(emailLaunch.pdfFile),
          toEmail = toEmail,
          ccEmails = ccEmails,
          subject = subject,
          customMessage = customMessage,
          workerCopyEmail = workerCopyEmail,
          onEnqueued = { advanceEmailLaunchTarget = null },
        )
      },
    )
  }

  val authToReview = reviewingAuthorization
  if (authToReview != null) {
    ExpenseAuthorizationReviewDialog(
      request = authToReview,
      savedApproverSignatureDataUrl = userExpenseProfile.signatureDataUrl,
      isSaving = isMutating,
      onDismiss = { reviewingAuthorization = null },
      onSubmit = { status, sigUrl, comment ->
        viewModel.resolveExpenseAuthorization(
          authorizationId = authToReview.id,
          status = status,
          approverSignatureDataUrl = sigUrl,
          resolutionComment = comment,
          onSuccess = { reviewingAuthorization = null },
        )
      },
    )
  }

  val targetToDelete = deleteTarget
  if (targetToDelete != null) {
    AlertDialog(
      onDismissRequest = { deleteTarget = null },
      title = { Text("Eliminar rendición") },
      text = {
        Text(
          "¿Seguro que deseas eliminar la rendición \"${targetToDelete.projectName.ifBlank { targetToDelete.workerName.ifBlank { "Sin título" } }}\"?",
        )
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.deleteExpenseReport(targetToDelete.id)
            if (editingReport?.id == targetToDelete.id) {
              editingReport = null
            }
            deleteTarget = null
          },
          modifier = Modifier.height(48.dp),
        ) {
          Text("Eliminar")
        }
      },
      dismissButton = {
        TextButton(
          onClick = { deleteTarget = null },
          modifier = Modifier.height(48.dp),
        ) {
          Text("Cancelar")
        }
      },
    )
  }

  val activeDateTarget = datePickerTarget
  val currentForDate = editingReport
  if (activeDateTarget != null && currentForDate != null) {
    ManualDateMillisPickerDialog(
      title = "Fecha de rendición",
      initialUtcMillis = isoDateKeyToUtcMillis(currentForDate.submissionDate),
      onDismiss = { datePickerTarget = null },
      onConfirmUtcMillis = { millis ->
        val iso = formatUtcMillisToIsoDateKey(millis)
        editingReport = currentForDate.copy(submissionDate = iso)
        datePickerTarget = null
      },
    )
  }

  if (showItemEditor && editingReport != null) {
    val active = editingReport!!
    ExpenseItemEditorDialog(
      initialItem = editingItem,
      defaultDateIso = active.submissionDate.ifBlank { currentTodayDateKey() },
      showDocNumberField = expenseSettings.showDocNumberInForm,
      periodFrom = active.periodFrom,
      periodTo = active.periodTo,
      onDismiss = {
        showItemEditor = false
        editingItem = null
      },
      onConfirm = { newItem ->
        val updatedItems = if (editingItem == null) {
          active.items + newItem
        } else {
          active.items.map { if (it.id == newItem.id) newItem else it }
        }
        editingReport = active.copy(items = updatedItems)
        showItemEditor = false
        editingItem = null
      },
    )
  }

  val readyPdfsPair = generatedPdfsForDialog
  if (readyPdfsPair != null) {
    val (readyReport, readyPdfs) = readyPdfsPair
    ExpensePdfReadyDialog(
      pdfFiles = readyPdfs,
      report = readyReport,
      hasEmbeddedSignature = readyReport.includeSignature && userExpenseProfile.hasSignature,
      onDismiss = { generatedPdfsForDialog = null },
      onSavePdfToDevice = { pdf ->
        pendingSaveToDeviceBytes = runCatching { pdf.file.readBytes() }.getOrNull()
        generatedPdfsForDialog = null
        createDocumentLauncher.launch(pdf.fileName)
      },
      onShareAllPdfs = { allPdfs ->
        shareGeneratedPdfFiles(allPdfs)
        generatedPdfsForDialog = null
      },
    )
  }

  val emailPdfsPair = generatedPdfsForEmail
  if (emailPdfsPair != null) {
    val (activeForEmail, emailPdfs) = emailPdfsPair
    val attachedPhotoFiles = remember(activeReportPhotos) {
      ExpensePhotoHelper.existingPhotoFiles(activeReportPhotos)
    }
    val workerCopyEmail = remember(cleanUserEmail, activeForEmail.userEmail) {
      cleanUserEmail.ifBlank { activeForEmail.userEmail }
    }
    val effectiveAuthForEmail = remember(activeForEmail, authorizations) {
      resolveEffectiveAuthorizationForReport(activeForEmail, authorizations)
    }
    val reportForEmail = remember(activeForEmail, effectiveAuthForEmail) {
      val ren = effectiveAuthForEmail?.rendicionNumber?.ifBlank { activeForEmail.rendicionNumber }
        ?: activeForEmail.rendicionNumber
      if (ren.isNotBlank() && ren != activeForEmail.rendicionNumber) {
        activeForEmail.copy(rendicionNumber = ren)
      } else {
        activeForEmail
      }
    }
    DirectSendExpenseEmailDialog(
      report = reportForEmail,
      settings = expenseSettings,
      workerCopyEmail = workerCopyEmail,
      pdfFiles = emailPdfs.map { it.file },
      photoFiles = attachedPhotoFiles,
      hasEmbeddedSignature = reportForEmail.includeSignature && userExpenseProfile.hasSignature,
      isBusy = isMutating,
      onDismiss = { generatedPdfsForEmail = null },
      onConfirmSend = { toEmail, ccEmails, subject, customMessage ->
        viewModel.enqueueExpenseReportEmail(
          context = context.applicationContext,
          report = reportForEmail,
          pdfFiles = emailPdfs.map { it.file },
          photoFiles = attachedPhotoFiles,
          rendicionStage = "supervisor_vb",
          settlementType = effectiveAuthForEmail?.settlementType.orEmpty(),
          toEmail = toEmail,
          ccEmails = ccEmails,
          subject = subject,
          customMessage = customMessage,
          workerCopyEmail = workerCopyEmail,
          onEnqueued = { _, savedId ->
            if (activeForEmail.id != savedId) {
              editingReport = activeForEmail.copy(id = savedId)
            }
            generatedPdfsForEmail = null
          },
        )
      },
    )
  }

  val archiveEmailTarget = archiveEmailLaunchTarget
  if (archiveEmailTarget != null) {
    val workerCopyEmail = remember(cleanUserEmail, archiveEmailTarget.report.userEmail) {
      cleanUserEmail.ifBlank { archiveEmailTarget.report.userEmail }
    }
    DirectSendExpenseEmailDialog(
      report = archiveEmailTarget.report,
      settings = expenseSettings,
      workerCopyEmail = workerCopyEmail,
      pdfFiles = archiveEmailTarget.pdfFiles.map { it.file },
      photoFiles = emptyList(),
      hasEmbeddedSignature = true,
      titleText = "Enviar paquete mensual PDF a Contabilidad (Etapa 8)",
      defaultToEmailOverride = expenseSettings.accountingHeadEmail.ifBlank {
        archiveEmailTarget.authorization.accountingHeadEmail
      },
      stageTag = "ARCHIVO CONTABILIDAD",
      isBusy = isMutating,
      onDismiss = { archiveEmailLaunchTarget = null },
      onConfirmSend = { toEmail, ccEmails, subject, customMessage ->
        viewModel.enqueueExpenseReportEmail(
          context = context.applicationContext,
          report = archiveEmailTarget.report,
          pdfFiles = archiveEmailTarget.pdfFiles.map { it.file },
          photoFiles = emptyList(),
          rendicionStage = "accounting_archive",
          settlementType = archiveEmailTarget.authorization.settlementType,
          toEmail = toEmail,
          ccEmails = ccEmails,
          subject = subject,
          customMessage = customMessage,
          workerCopyEmail = workerCopyEmail,
          onEnqueued = { _, _ ->
            archiveEmailLaunchTarget = null
          },
        )
      },
    )
  }
}

@Composable
private fun ExpenseReportsListContent(
  wallet: ExpenseWallet,
  advanceEligibility: AdvanceEligibilityResult,
  myPendingReturns: List<ExpenseAuthorizationRequest>,
  myAdvances: List<ExpenseAdvanceRequest>,
  allVisibleAdvances: List<ExpenseAdvanceRequest>,
  currentUserEmail: String,
  savedReports: List<ExpenseReport>,
  authorizations: List<ExpenseAuthorizationRequest>,
  incomingAuthorizations: List<ExpenseAuthorizationRequest>,
  outboxDispatches: List<OutboxDispatchItem>,
  serverEmailDispatches: List<EmailDispatchServerRecord>,
  receiptPhotosMap: Map<String, List<ExpenseReceiptPhoto>>,
  userExpenseProfile: UserExpenseProfile,
  signatureBitmap: androidx.compose.ui.graphics.ImageBitmap?,
  expenseSettings: WorkspaceExpenseSettings,
  isPlatinum: Boolean,
  onRequestAdvance: () -> Unit,
  onOpenWalletLedger: () -> Unit,
  onOpenReturnDialog: (ExpenseAuthorizationRequest) -> Unit,
  onAcknowledgeRejection: (String) -> Unit,
  onEditResubmitAdvance: (ExpenseAdvanceRequest) -> Unit,
  onExportAdvancePdf: (ExpenseAdvanceRequest) -> Unit,
  onRetryDispatch: () -> Unit,
  onOpenSignatureDialog: () -> Unit,
  onOpenPlatinumSettings: () -> Unit,
  onOpenReviewAuthorization: (ExpenseAuthorizationRequest) -> Unit,
  onNewReport: () -> Unit,
  onSelectReport: (ExpenseReport) -> Unit,
  onDeleteReport: (ExpenseReport) -> Unit,
  modifier: Modifier = Modifier,
) {
  val inTransitCount = remember(myAdvances) {
    myAdvances.count { it.resolvedStatus.isInTransit }
  }
  LazyColumn(
    modifier = modifier,
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      ChainRejectionAlertsBanner(
        advances = allVisibleAdvances,
        currentUserEmail = currentUserEmail,
        onAcknowledge = onAcknowledgeRejection,
      )
    }

    item {
      ExpenseWalletHeroCard(
        wallet = wallet,
        inTransitCount = inTransitCount,
        advanceEligibility = advanceEligibility,
        onRequestAdvance = onRequestAdvance,
        onOpenLedger = onOpenWalletLedger,
      )
    }

    if (myPendingReturns.isNotEmpty()) {
      item {
        WorkerPendingReturnsSection(
          pendingReturns = myPendingReturns,
          onOpenReturnDialog = onOpenReturnDialog,
        )
      }
    }

    if (myAdvances.isNotEmpty()) {
      item {
        Text(
          text = "Mis solicitudes de anticipo (${myAdvances.size})",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      items(myAdvances, key = { "my_adv_${it.id}" }) { adv ->
        WorkerAdvanceCard(
          advance = adv,
          onEditResubmit = onEditResubmitAdvance,
          onExportPdf = onExportAdvancePdf,
        )
      }
    }

    // Quick signature & default recipient overview card
    item {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              modifier = Modifier.weight(1f),
            ) {
              Icon(
                imageVector = Icons.Rounded.Draw,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
              )
              Column {
                Text(
                  text = if (userExpenseProfile.hasSignature) "Firma guardada" else "Sin firma guardada",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
                Text(
                  text = if (userExpenseProfile.hasSignature) {
                    "Lista para incrustarse automáticamente en el PDF ADM-FO-04"
                  } else {
                    "Dibuja tu firma una vez para tus rendiciones"
                  },
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
            FilledTonalButton(
              onClick = onOpenSignatureDialog,
              modifier = Modifier
                .height(48.dp)
                .testTag("expense_list_signature_button"),
            ) {
              Text(if (userExpenseProfile.hasSignature) "Cambiar" else "Firmar")
            }
          }

          if (signatureBitmap != null) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = Color.White,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier
                .fillMaxWidth()
                .height(72.dp),
            ) {
              Image(
                bitmap = signatureBitmap,
                contentDescription = "Firma guardada del trabajador",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                  .fillMaxSize()
                  .padding(6.dp),
              )
            }
          }

          if (expenseSettings.defaultRecipientEmail.isNotBlank() || isPlatinum) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Email,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.secondary,
                  modifier = Modifier.size(18.dp),
                )
                Column {
                  Text(
                    text = "Correo destino por defecto",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = expenseSettings.defaultRecipientEmail.ifBlank { "Sin configurar (toca Configurar)" },
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
              if (isPlatinum) {
                TextButton(
                  onClick = onOpenPlatinumSettings,
                  modifier = Modifier
                    .height(48.dp)
                    .testTag("expense_list_config_email_button"),
                ) {
                  Text("Configurar")
                }
              }
            }
          }
        }
      }
    }

    if (incomingAuthorizations.isNotEmpty()) {
      item {
        val pendingAuths = incomingAuthorizations.filter { it.resolvedStatus == ExpenseAuthorizationStatus.PENDIENTE }
        Card(
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(
            containerColor = if (pendingAuths.isNotEmpty()) {
              MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            } else {
              MaterialTheme.colorScheme.surfaceContainerLow
            },
          ),
          border = BorderStroke(
            1.dp,
            if (pendingAuths.isNotEmpty()) MaterialTheme.colorScheme.secondary.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f),
          ),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.VerifiedUser,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                )
                Text(
                  text = "Autorizaciones por firmar (${pendingAuths.size} pend.)",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                )
              }
            }
            incomingAuthorizations.take(10).forEach { auth ->
              val isPend = auth.resolvedStatus == ExpenseAuthorizationStatus.PENDIENTE
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { onOpenReviewAuthorization(auth) }
                  .testTag("expense_auth_inbox_card_${auth.id}"),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                  Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      Text(
                        text = auth.requesterName.ifBlank { auth.requesterEmail },
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                      )
                      ExpenseAuthStatusPill(auth.resolvedStatus)
                    }
                    Text(
                      text = listOfNotNull(
                        auth.projectName.takeIf { it.isNotBlank() },
                        "${auth.itemCount} doc(s)",
                        formatClpCurrency(auth.totalAmount),
                      ).joinToString(" · "),
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 1,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (!isPend && auth.resolvedDateIso.isNotBlank()) {
                      Text(
                        text = "Resuelta: ${formatIsoDateToDashDdMmYyyy(auth.resolvedDateIso)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                      )
                    }
                  }
                  FilledTonalButton(
                    onClick = { onOpenReviewAuthorization(auth) },
                    modifier = Modifier
                      .height(48.dp)
                      .testTag("expense_auth_review_button_${auth.id}"),
                  ) {
                    Text(if (isPend) "Revisar" else "Ver")
                  }
                }
              }
            }
          }
        }
      }
    }

    if (savedReports.isEmpty()) {
      item {
        Card(
          shape = RoundedCornerShape(18.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(44.dp),
            )
            Text(
              text = "Aún no tienes rendiciones",
              style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            Text(
              text = "Crea una nueva rendición de boletas y documentos, genera el paquete oficial PDF ADM-FO-04 con tu firma y comprobantes y envíalo directo desde la app (con copia automática a tu correo, incluso sin señal).",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(
              onClick = onNewReport,
              modifier = Modifier
                .height(48.dp)
                .testTag("expense_empty_new_button"),
            ) {
              Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Crear primera rendición")
            }
          }
        }
      }
    } else {
      item {
        Text(
          text = "Mis rendiciones (${savedReports.size})",
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      items(savedReports, key = { it.id }) { report ->
        val isSent = report.resolvedStatus == ExpenseReportStatus.ENVIADA
        val linkedAuth = resolveEffectiveAuthorizationForReport(report, authorizations)
        val localPhotoCount = receiptPhotosMap[report.id]?.size ?: 0
        val reportDispatch = resolveEffectiveDispatchDisplay(
          sourceRecordId = report.id,
          docType = "RENDICION",
          advanceStage = "",
          outboxItems = outboxDispatches,
          serverDispatches = serverEmailDispatches,
          legacySentAtMillis = report.sentAtMillis,
          legacySentToEmail = report.sentToEmail,
        )
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
          modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelectReport(report) }
            .testTag("expense_report_card_${report.id}"),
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
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Text(
                    text = report.projectName.ifBlank { report.workerName.ifBlank { "Rendición sin proyecto" } },
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                  )
                  Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = if (isSent) {
                      MaterialTheme.colorScheme.primaryContainer
                    } else {
                      MaterialTheme.colorScheme.secondaryContainer
                    },
                  ) {
                    Text(
                      text = report.resolvedStatus.label,
                      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                      color = if (isSent) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                      } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                      },
                      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                    )
                  }
                  val assignedRenNumber = linkedAuth?.rendicionNumber?.ifBlank { report.rendicionNumber }
                    ?: report.rendicionNumber
                  if (assignedRenNumber.isNotBlank()) {
                    Surface(
                      shape = RoundedCornerShape(999.dp),
                      color = MaterialTheme.colorScheme.primaryContainer,
                    ) {
                      Text(
                        text = "N° $assignedRenNumber",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                      )
                    }
                  }
                  if (linkedAuth != null) {
                    ExpenseAuthStatusPill(linkedAuth.resolvedStatus)
                  }
                }
                val dateSubtitle = listOfNotNull(
                  formatIsoDateToDashDdMmYyyy(report.submissionDate).takeIf { it.isNotBlank() },
                  "${report.items.size} doc(s)",
                  localPhotoCount.takeIf { it > 0 }?.let { "$it foto(s)" },
                  report.sentToEmail.takeIf { it.isNotBlank() }?.let { "Enviada a $it" },
                ).joinToString(" · ")
                Text(
                  text = dateSubtitle,
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "Total rendido: ${formatClpCurrency(report.computedTotal)}",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.primary,
                )
              }
              IconButton(
                onClick = { onDeleteReport(report) },
                modifier = Modifier.testTag("expense_delete_report_${report.id}"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.DeleteOutline,
                  contentDescription = "Eliminar rendición",
                  tint = MaterialTheme.colorScheme.error,
                )
              }
            }
            EmailDispatchStatusBar(
              display = reportDispatch,
              onRetry = onRetryDispatch,
              testTagPrefix = "expense_report_${report.id}",
            )
          }
        }
      }
    }
  }
}

@Composable
private fun ExpenseAuthStatusPill(status: ExpenseAuthorizationStatus) {
  val (bg, fg) = when (status) {
    ExpenseAuthorizationStatus.APROBADA -> Color(0xFFD1FAE5) to Color(0xFF065F46)
    ExpenseAuthorizationStatus.OBSERVADA -> Color(0xFFFEF3C7) to Color(0xFF92400E)
    ExpenseAuthorizationStatus.RECHAZADA -> Color(0xFFFEE2E2) to Color(0xFF991B1B)
    ExpenseAuthorizationStatus.PENDIENTE -> Color(0xFFE0E7FF) to Color(0xFF1E40AF)
  }
  Surface(
    shape = RoundedCornerShape(999.dp),
    color = bg,
  ) {
    Text(
      text = "V°B° ${status.label}",
      style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
      color = fg,
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
    )
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpenseReportEditorContent(
  report: ExpenseReport,
  walletBalance: Double,
  activeProjects: List<Project>,
  userExpenseProfile: UserExpenseProfile,
  signatureBitmap: androidx.compose.ui.graphics.ImageBitmap?,
  expenseSettings: WorkspaceExpenseSettings,
  superiorResolution: ExpenseSuperiorResolution,
  selectedSuperiorEmail: String,
  effectiveAuthorization: ExpenseAuthorizationRequest?,
  dispatchDisplay: EmailDispatchDisplay = EmailDispatchDisplay(),
  reportPhotos: List<ExpenseReceiptPhoto>,
  selectedPhotoItemNumber: Int,
  isProcessingPhoto: Boolean,
  isMutating: Boolean,
  onRetryDispatch: () -> Unit = {},
  onUpdateReport: (ExpenseReport) -> Unit,
  onPickDate: (ExpenseDateTarget) -> Unit,
  onAddItem: () -> Unit,
  onEditItem: (ExpenseReportItem) -> Unit,
  onDeleteItem: (ExpenseReportItem) -> Unit,
  onSelectSuperior: (ExpenseSuperiorCandidate) -> Unit,
  onRequestAuthorization: (ExpenseSuperiorCandidate) -> Unit,
  onSelectPhotoItemNumber: (Int) -> Unit,
  onCapturePhoto: () -> Unit,
  onPickGalleryPhoto: () -> Unit,
  onDeletePhoto: (ExpenseReceiptPhoto) -> Unit,
  onOpenSignatureDialog: () -> Unit,
  onClearSavedSignature: () -> Unit,
  onSaveDraft: () -> Unit,
  onGeneratePdf: () -> Unit,
  onSendEmail: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val categoryTotals = remember(report.items) { report.categoryTotals() }

  LazyColumn(
    modifier = modifier,
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 36.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    // Live KPI Summary Card
    item(key = "expense_editor_kpi") {
      Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column {
              Text(
                text = "Total rendido",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f),
              )
              Text(
                text = formatClpCurrency(report.computedTotal),
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
              )
            }
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f),
            ) {
              Text(
                text = "${report.items.size} doc(s)",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              )
            }
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Anticipo: ${formatClpCurrency(report.advanceAmount)}",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
            Text(
              text = "${report.differenceLabel}: ${formatClpCurrency(abs(report.differenceAmount))}",
              style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
              color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
          }
        }
      }
    }

    // Header Data Card
    item(key = "expense_editor_header") {
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Text(
            text = "Datos de la rendición",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
          OutlinedTextField(
            value = report.workerName,
            onValueChange = { onUpdateReport(report.copy(workerName = it.take(100))) },
            label = { Text("Nombre del trabajador") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("expense_worker_name_input"),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedTextField(
              value = report.workerRut,
              onValueChange = { onUpdateReport(report.copy(workerRut = it.take(24))) },
              label = { Text("RUT") },
              placeholder = { Text("12.345.678-9") },
              singleLine = true,
              modifier = Modifier
                .weight(1f)
                .testTag("expense_worker_rut_input"),
            )
            OutlinedTextField(
              value = report.workerRole,
              onValueChange = { onUpdateReport(report.copy(workerRole = it.take(80))) },
              label = { Text("Cargo") },
              singleLine = true,
              modifier = Modifier
                .weight(1f)
                .testTag("expense_worker_role_input"),
            )
          }

          if (activeProjects.isNotEmpty()) {
            Text(
              text = "Seleccionar proyecto rápido",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              activeProjects.take(8).forEach { proj ->
                val selected = report.projectId == proj.id || report.projectName.equals(proj.name, ignoreCase = true)
                FilterChip(
                  selected = selected,
                  onClick = {
                    onUpdateReport(report.copy(projectId = proj.id, projectName = proj.name))
                  },
                  label = { Text(proj.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
              }
            }
          }

          OutlinedTextField(
            value = report.projectName,
            onValueChange = { onUpdateReport(report.copy(projectName = it.take(120))) },
            label = { Text("Proyecto / Centro de costo") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("expense_project_name_input"),
          )

          val activePeriodMonth = remember(report.periodFrom, report.periodTo, report.submissionDate) {
            extractExpensePeriodMonth(report.periodFrom, report.periodTo)
              .ifBlank { currentTodayDateKey().take(7) }
          }
          val (normalizedFrom, normalizedTo) = remember(activePeriodMonth) {
            normalizeExpenseMonthPeriod(activePeriodMonth)
          }
          fun shiftExpenseMonth(delta: Int): String {
            val parts = activePeriodMonth.split("-")
            val y = parts.getOrNull(0)?.toIntOrNull() ?: 2026
            val m = parts.getOrNull(1)?.toIntOrNull() ?: 1
            val cal = java.util.Calendar.getInstance().apply {
              set(java.util.Calendar.YEAR, y)
              set(java.util.Calendar.MONTH, m - 1)
              set(java.util.Calendar.DAY_OF_MONTH, 1)
              add(java.util.Calendar.MONTH, delta)
            }
            val ny = cal.get(java.util.Calendar.YEAR).toString().padStart(4, '0')
            val nm = (cal.get(java.util.Calendar.MONTH) + 1).toString().padStart(2, '0')
            return "$ny-$nm"
          }
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              IconButton(
                onClick = {
                  val (nf, nt) = normalizeExpenseMonthPeriod(shiftExpenseMonth(-1))
                  onUpdateReport(report.copy(periodFrom = nf, periodTo = nt))
                },
                modifier = Modifier.testTag("expense_period_prev_month_btn"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Mes anterior")
              }
              Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = "Mes a rendir: ${formatExpensePeriodMonthLabel(activePeriodMonth)}",
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
                Text(
                  text = "Período completo: ${formatIsoDateToDashDdMmYyyy(normalizedFrom)} al ${formatIsoDateToDashDdMmYyyy(normalizedTo)}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              IconButton(
                onClick = {
                  val (nf, nt) = normalizeExpenseMonthPeriod(shiftExpenseMonth(1))
                  onUpdateReport(report.copy(periodFrom = nf, periodTo = nt))
                },
                modifier = Modifier.testTag("expense_period_next_month_btn"),
              ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Mes siguiente")
              }
            }
          }

          OutlinedButton(
            onClick = { onPickDate(ExpenseDateTarget.SUBMISSION_DATE) },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("expense_submission_date_button"),
          ) {
            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Fecha de rendición: ${formatIsoDateToDashDdMmYyyy(report.submissionDate).ifBlank { "—" }}")
          }

          val isFrozenApproved = effectiveAuthorization?.resolvedStatus == ExpenseAuthorizationStatus.APROBADA &&
            effectiveAuthorization.walletDebited
          val effectiveAdvance = if (isFrozenApproved) {
            report.advanceAmount
          } else {
            walletBalance
          }
          val walletApplication = computeWalletApplication(effectiveAdvance, report.computedTotal)
          WalletAutoApplyCard(
            walletBalance = walletBalance,
            reportTotal = report.computedTotal,
            appliedAdvance = effectiveAdvance,
            remainingWalletAfter = walletApplication.remainingWalletBalance,
            reimbursableAmount = walletApplication.reimbursableDifference,
            isFrozenApproved = isFrozenApproved,
          )
        }
      }
    }

    // Documents Detail Card
    item(key = "expense_editor_items") {
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Detalle de boletas y documentos (${report.items.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              )
              Text(
                text = "N° de documento se registra en la planilla PDF ADM-FO-04",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            FilledTonalButton(
              onClick = onAddItem,
              modifier = Modifier
                .height(48.dp)
                .testTag("expense_add_item_button"),
            ) {
              Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text("Agregar")
            }
          }

          if (report.items.isEmpty()) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = "Aún no hay gastos agregados. Toca \"Agregar\" para ingresar tu primera boleta o factura.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp),
              )
            }
          } else {
            report.items.forEachIndexed { idx, item ->
              val monthClass = classifyExpenseItemMonth(item.date, report.periodFrom, report.periodTo)
              val isPriorDelayed = monthClass == ExpenseMonthClassification.PRIOR_MONTH_DELAYED
              val isFutureBlocked = monthClass == ExpenseMonthClassification.FUTURE_MONTH_BLOCKED
              val hasDateFlag = isPriorDelayed || isFutureBlocked
              val isSworn = item.effectiveSwornDeclaration
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                  1.dp,
                  if (hasDateFlag) MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                  else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                ),
                modifier = Modifier
                  .fillMaxWidth()
                  .testTag("expense_item_row_$idx"),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .padding(10.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                  Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      Text(
                        text = "#${idx + 1}${if (isPriorDelayed) " *" else ""} · ${item.vendor.ifBlank { item.description.ifBlank { item.resolvedDocType.label } }}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = if (hasDateFlag) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                      )
                    }
                    Text(
                      text = listOfNotNull(
                        formatIsoDateToDashDdMmYyyy(item.date).takeIf { it.isNotBlank() },
                        item.resolvedDocType.label,
                        item.docNumber.takeIf { it.isNotBlank() }?.let { "N° $it" },
                        item.resolvedCategory.label,
                      ).joinToString(" · "),
                      style = MaterialTheme.typography.bodySmall,
                      color = if (hasDateFlag) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
                    if (hasDateFlag || isSworn) {
                      FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                      ) {
                        if (isPriorDelayed) {
                          Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.errorContainer) {
                            Text(
                              text = "Mes anterior (atraso)",
                              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                              color = MaterialTheme.colorScheme.onErrorContainer,
                              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                          }
                        } else if (isFutureBlocked) {
                          Surface(shape = RoundedCornerShape(999.dp), color = MaterialTheme.colorScheme.errorContainer) {
                            Text(
                              text = "Mes posterior bloqueado",
                              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                              color = MaterialTheme.colorScheme.onErrorContainer,
                              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                          }
                        }
                        if (isSworn) {
                          Surface(shape = RoundedCornerShape(999.dp), color = Color(0xFFFEF3C7)) {
                            Text(
                              text = "Sin boleta · Decl. Jurada",
                              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                              color = Color(0xFF92400E),
                              modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                            )
                          }
                        }
                      }
                    }
                    if (item.description.isNotBlank()) {
                      Text(
                        text = item.description,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      Text(
                        text = formatClpCurrency(item.amount),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                      )
                      Text(
                        text = if (item.hasReceipt) "Boleta: Sí" else "Sin boleta (DJ)",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                      )
                    }
                  }
                  Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    IconButton(
                      onClick = { onEditItem(item) },
                      modifier = Modifier.testTag("expense_edit_item_$idx"),
                    ) {
                      Icon(Icons.Rounded.Edit, contentDescription = "Editar gasto")
                    }
                    IconButton(
                      onClick = { onDeleteItem(item) },
                      modifier = Modifier.testTag("expense_delete_item_$idx"),
                    ) {
                      Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Quitar gasto",
                        tint = MaterialTheme.colorScheme.error,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }

    // Category Summary Card
    item(key = "expense_editor_categories") {
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Text(
            text = "Resumen por categoría",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
          )
          ExpenseCategory.entries.forEach { cat ->
            val amt = categoryTotals[cat] ?: 0.0
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = cat.label,
                style = MaterialTheme.typography.bodySmall,
                color = if (amt > 0.0) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = formatClpCurrency(amt),
                style = MaterialTheme.typography.bodySmall.copy(
                  fontWeight = if (amt > 0.0) FontWeight.Bold else FontWeight.Normal,
                ),
                color = if (amt > 0.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = Color(0xFF1B5E20),
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = "Cuadra con el total rendido",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = Color(0xFF1B5E20),
              )
            }
            Text(
              text = formatClpCurrency(report.computedTotal),
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            )
          }
        }
      }
    }

    // Worker Signature Card
    item(key = "expense_editor_signature") {
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Firma del trabajador",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            if (userExpenseProfile.hasSignature) {
              Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = "Incluir en PDF",
                  style = MaterialTheme.typography.labelSmall,
                )
                Switch(
                  checked = report.includeSignature,
                  onCheckedChange = { onUpdateReport(report.copy(includeSignature = it)) },
                  modifier = Modifier.testTag("expense_include_signature_switch"),
                )
              }
            }
          }

          if (signatureBitmap != null) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = Color.White,
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier
                .fillMaxWidth()
                .height(92.dp),
            ) {
              Box(
                modifier = Modifier
                  .fillMaxSize()
                  .background(Color.White)
                  .padding(8.dp),
                contentAlignment = Alignment.Center,
              ) {
                Image(
                  bitmap = signatureBitmap,
                  contentDescription = "Firma del trabajador",
                  contentScale = ContentScale.Fit,
                  modifier = Modifier.fillMaxSize(),
                )
              }
            }
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = onOpenSignatureDialog,
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("expense_change_signature_button"),
              ) {
                Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Cambiar firma")
              }
              OutlinedButton(
                onClick = onClearSavedSignature,
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("expense_clear_signature_button"),
              ) {
                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Quitar firma")
              }
            }
          } else {
            Text(
              text = "Dibuja y guarda tu firma para incrustarla automáticamente en el PDF oficial ADM-FO-04.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FilledTonalButton(
              onClick = onOpenSignatureDialog,
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("expense_draw_signature_button"),
            ) {
              Icon(Icons.Rounded.Draw, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(8.dp))
              Text("Dibujar y guardar firma")
            }
          }
        }
      }
    }

    // Superior Authorization Card
    item(key = "expense_editor_authorization") {
      val selectedCandidate = superiorResolution.candidates.firstOrNull {
        it.email.equals(selectedSuperiorEmail, ignoreCase = true)
      } ?: superiorResolution.candidates.firstOrNull()
      val authSigBitmap = remember(effectiveAuthorization?.approverSignatureDataUrl) {
        decodeSignatureDataUrlToImageBitmap(effectiveAuthorization?.approverSignatureDataUrl.orEmpty())
      }
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              modifier = Modifier.weight(1f),
            ) {
              Icon(
                imageVector = Icons.Rounded.VerifiedUser,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
              )
              Text(
                text = "Autorización de superior (V°B°)",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              )
            }
            if (effectiveAuthorization != null) {
              ExpenseAuthStatusPill(effectiveAuthorization.resolvedStatus)
            }
          }

          if (effectiveAuthorization != null) {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Text(
                  text = "Destinatario: ${effectiveAuthorization.approverName.ifBlank { effectiveAuthorization.approverEmail }} (${effectiveAuthorization.approverRole})",
                  style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                )
                if (effectiveAuthorization.resolvedDateIso.isNotBlank()) {
                  Text(
                    text = "Fecha autorización: ${formatIsoDateToDashDdMmYyyy(effectiveAuthorization.resolvedDateIso)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                  )
                }
                if (effectiveAuthorization.resolutionComment.isNotBlank()) {
                  Text(
                    text = "Observación: ${effectiveAuthorization.resolutionComment}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                  )
                }
                RendicionLifecycleChips(effectiveAuthorization)
                if (authSigBitmap != null) {
                  Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color.White,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                      .fillMaxWidth()
                      .height(64.dp),
                  ) {
                    Image(
                      bitmap = authSigBitmap,
                      contentDescription = "Firma V°B° Supervisor",
                      contentScale = ContentScale.Fit,
                      modifier = Modifier
                        .fillMaxSize()
                        .padding(4.dp),
                    )
                  }
                }
              }
            }
          }

          val isAlreadyApproved = effectiveAuthorization?.resolvedStatus == ExpenseAuthorizationStatus.APROBADA
          if (!isAlreadyApproved) {
            if (superiorResolution.usedAdminFallback && superiorResolution.candidates.isNotEmpty()) {
              Text(
                text = "Este proyecto no tiene Supervisor asignado; se habilitan Administrativos disponibles como respaldo.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }

            if (superiorResolution.candidates.isEmpty()) {
              Text(
                text = "No hay otros superiores disponibles para seleccionar en este momento (no está permitido seleccionarse a sí mismo).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            } else {
              Text(
                text = if (superiorResolution.isWorkerOrWarehouse) {
                  "Selecciona a tu supervisor o superior para solicitar firma y V°B°:"
                } else {
                  "Selecciona a otro administrativo o supervisor para autorización:"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                superiorResolution.candidates.forEach { cand ->
                  val isSelected = cand.email.equals(selectedCandidate?.email, ignoreCase = true)
                  FilterChip(
                    selected = isSelected,
                    onClick = { onSelectSuperior(cand) },
                    label = {
                      Text(
                        text = "${cand.displayName} · ${cand.roleLabel}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    modifier = Modifier.testTag("expense_superior_chip_${cand.email}"),
                  )
                }
              }
              FilledTonalButton(
                onClick = { if (selectedCandidate != null) onRequestAuthorization(selectedCandidate) },
                enabled = !isMutating && selectedCandidate != null,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .testTag("expense_request_authorization_button"),
              ) {
                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                  if (effectiveAuthorization == null) {
                    "Enviar solicitud de autorización"
                  } else {
                    "Reenviar solicitud a ${selectedCandidate?.displayName ?: "superior"}"
                  },
                )
              }
            }
          }
        }
      }
    }

    // Bottom Correlative Receipt Photos Card (Camera & Gallery -> Saved in Gallery & Email, NOT in Excel)
    item(key = "expense_editor_photos") {
      val maxCorrelative = maxOf(report.items.size, 1) + 1
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Fotos de respaldo obligatorias (boletas / DJ)",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              )
              Text(
                text = "Se numeran (#N) y se compilan ordenadas en el PDF de documentos ADM-PR-02 (mín. 1 foto por gasto).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            val missingPhotos = (report.items.size - reportPhotos.size).coerceAtLeast(0)
            Surface(
              shape = RoundedCornerShape(999.dp),
              color = if (missingPhotos > 0) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
            ) {
              Text(
                text = "${reportPhotos.size}/${report.items.size} foto(s)",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = if (missingPhotos > 0) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }

          Text(
            text = "Número correlativo del documento para la próxima foto:",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            (1..maxCorrelative.coerceAtMost(30)).forEach { num ->
              val matchingItem = report.items.getOrNull(num - 1)
              val chipText = if (matchingItem != null) {
                "#$num · ${matchingItem.vendor.ifBlank { matchingItem.resolvedDocType.label }.take(14)}"
              } else {
                "#$num"
              }
              FilterChip(
                selected = selectedPhotoItemNumber == num,
                onClick = { onSelectPhotoItemNumber(num) },
                label = { Text(chipText, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                modifier = Modifier.testTag("expense_photo_correlative_chip_$num"),
              )
            }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilledTonalButton(
              onClick = onCapturePhoto,
              enabled = !isProcessingPhoto && !isMutating,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("expense_take_photo_button"),
            ) {
              Icon(Icons.Rounded.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Tomar foto #$selectedPhotoItemNumber", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OutlinedButton(
              onClick = onPickGalleryPhoto,
              enabled = !isProcessingPhoto && !isMutating,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("expense_pick_gallery_photo_button"),
            ) {
              Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Galería #$selectedPhotoItemNumber", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }

          if (isProcessingPhoto) {
            Text(
              text = "Estampando etiqueta #$selectedPhotoItemNumber y guardando en galería…",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }

          if (reportPhotos.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              reportPhotos.forEach { photo ->
                val file = remember(photo.filePath) { File(photo.filePath) }
                Surface(
                  shape = RoundedCornerShape(12.dp),
                  color = MaterialTheme.colorScheme.surfaceContainerLow,
                  border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)),
                  modifier = Modifier.fillMaxWidth(),
                ) {
                  Row(
                    modifier = Modifier
                      .fillMaxWidth()
                      .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                  ) {
                    Box(
                      modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    ) {
                      if (file.exists()) {
                        AsyncImage(
                          model = file,
                          contentDescription = "Comprobante correlativo #${photo.itemNumber}",
                          contentScale = ContentScale.Crop,
                          modifier = Modifier.fillMaxSize(),
                        )
                      }
                      Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = Color(0xFF1B365D),
                        border = BorderStroke(1.dp, Color.White),
                        modifier = Modifier
                          .align(Alignment.TopEnd)
                          .padding(4.dp),
                      ) {
                        Text(
                          text = "#${photo.itemNumber}",
                          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                          color = Color.White,
                          modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                        )
                      }
                    }
                    Column(
                      modifier = Modifier.weight(1f),
                      verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                      Text(
                        text = "Boleta / respaldo #${photo.itemNumber}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                      )
                      Text(
                        text = photo.fileName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    }
                    IconButton(
                      onClick = { onDeletePhoto(photo) },
                      modifier = Modifier.testTag("expense_delete_photo_${photo.id}"),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Quitar foto #${photo.itemNumber}",
                        tint = MaterialTheme.colorScheme.error,
                      )
                    }
                  }
                }
              }
            }
          }
        }
      }
    }

    // Export & Send Actions Card
    item(key = "expense_editor_actions") {
      val isDispatchPending = dispatchDisplay.status == EmailDispatchStatus.ENVIANDO ||
        dispatchDisplay.status == EmailDispatchStatus.EN_COLA
      Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          EmailDispatchStatusBar(
            display = dispatchDisplay,
            onRetry = onRetryDispatch,
            testTagPrefix = "expense_editor_${report.id.ifBlank { "draft" }}",
          )
          if (expenseSettings.defaultRecipientEmail.isNotBlank()) {
            Text(
              text = "Destino por defecto: ${expenseSettings.defaultRecipientEmail}",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onSaveDraft,
              enabled = !isMutating,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("expense_save_draft_button"),
            ) {
              Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Guardar")
            }
            FilledTonalButton(
              onClick = onGeneratePdf,
              enabled = !isMutating,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("expense_generate_pdf_button"),
            ) {
              Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Generar PDFs")
            }
          }
          Button(
            onClick = onSendEmail,
            enabled = !isMutating && !isDispatchPending,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("expense_send_email_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              when (dispatchDisplay.status) {
                EmailDispatchStatus.ENVIANDO -> "Enviando..."
                EmailDispatchStatus.EN_COLA -> "En cola (sin señal)"
                else -> "Enviar rendición"
              },
            )
          }
        }
      }
    }
  }
}
