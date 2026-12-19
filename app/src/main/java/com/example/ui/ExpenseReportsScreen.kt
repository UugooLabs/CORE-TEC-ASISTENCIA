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
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.export.ExpensePhotoHelper
import com.example.export.ExpenseReportExcelExporter
import com.example.model.ExpenseAuthorizationRequest
import com.example.model.ExpenseAuthorizationStatus
import com.example.model.ExpenseCategory
import com.example.model.ExpenseReceiptPhoto
import com.example.model.ExpenseReport
import com.example.model.ExpenseReportItem
import com.example.model.ExpenseReportStatus
import com.example.model.ExpenseSuperiorCandidate
import com.example.model.ExpenseSuperiorResolution
import com.example.model.Project
import com.example.model.UserExpenseProfile
import com.example.model.WorkspaceExpenseSettings
import com.example.model.currentTodayDateKey
import com.example.model.deduplicateExpenseAuthorizations
import com.example.model.formatClpCurrency
import com.example.model.formatIsoDateToDashDdMmYyyy
import com.example.model.resolveEffectiveAuthorizationForReport
import com.example.model.resolveExpenseSuperiorCandidates
import com.example.model.resolveWorkerProfileForIdentity
import com.example.ui.components.ExpenseAuthorizationReviewDialog
import com.example.ui.components.ExpenseExcelReadyDialog
import com.example.ui.components.ExpenseItemEditorDialog
import com.example.ui.components.ExpenseSendEmailDialog
import com.example.ui.components.ManualDateMillisPickerDialog
import com.example.ui.components.PlatinumExpenseSettingsDialog
import com.example.ui.components.SignaturePadDialog
import com.example.ui.components.decodeSignatureDataUrlToImageBitmap
import com.example.ui.components.formatUtcMillisToIsoDateKey
import com.example.ui.components.isoDateKeyToUtcMillis
import com.example.ui.components.parseClpInputAmount
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class ExpenseDateTarget {
  PERIOD_FROM,
  PERIOD_TO,
  SUBMISSION_DATE,
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ExpenseReportsScreen(
  viewModel: ProjectsViewModel,
  userDisplayName: String,
  userEmail: String,
  userId: String,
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
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
  val coroutineScope = rememberCoroutineScope()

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

  var editingReport by remember { mutableStateOf<ExpenseReport?>(null) }
  var localDraftPhotoSessionId by remember { mutableStateOf(UUID.randomUUID().toString().take(8)) }
  var advanceInputText by remember { mutableStateOf("") }
  var showSignatureDialog by remember { mutableStateOf(false) }
  var showPlatinumSettingsDialog by remember { mutableStateOf(false) }
  var deleteTarget by remember { mutableStateOf<ExpenseReport?>(null) }
  var datePickerTarget by remember { mutableStateOf<ExpenseDateTarget?>(null) }
  var showItemEditor by remember { mutableStateOf(false) }
  var editingItem by remember { mutableStateOf<ExpenseReportItem?>(null) }
  var generatedExcelForDialog by remember { mutableStateOf<File?>(null) }
  var generatedExcelForEmail by remember { mutableStateOf<File?>(null) }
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
    contract = ActivityResultContracts.CreateDocument(ExpenseReportExcelExporter.XLSX_MIME_TYPE),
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
        Toast.makeText(context, "Excel guardado en tu dispositivo", Toast.LENGTH_SHORT).show()
      }.onFailure { err ->
        Toast.makeText(context, "Error al guardar Excel: ${err.localizedMessage}", Toast.LENGTH_LONG).show()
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

  fun startNewReport() {
    val today = currentTodayDateKey()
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
      periodFrom = today,
      periodTo = today,
      submissionDate = today,
      advanceAmount = 0.0,
      items = emptyList(),
      includeSignature = userExpenseProfile.hasSignature,
      status = ExpenseReportStatus.BORRADOR.name,
    )
    localDraftPhotoSessionId = UUID.randomUUID().toString().take(8)
    selectedSuperiorEmail = ""
    selectedPhotoItemNumber = 1
    advanceInputText = ""
    editingReport = fresh
  }

  fun openExistingReport(report: ExpenseReport) {
    advanceInputText = if (report.advanceAmount > 0.0) {
      report.advanceAmount.roundToLong().toString()
    } else {
      ""
    }
    selectedSuperiorEmail = report.approverEmail
    val existingPhotos = receiptPhotosMap[report.id] ?: emptyList()
    selectedPhotoItemNumber = ((existingPhotos.maxOfOrNull { it.itemNumber } ?: 0) + 1)
      .coerceIn(1, maxOf(1, report.items.size + 1))
    editingReport = report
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

  fun buildExcelFileFor(report: ExpenseReport): File? {
    val effectiveAuth = resolveEffectiveAuthorizationForReport(report, authorizations)
    return runCatching {
      val sigBytes = if (report.includeSignature && userExpenseProfile.hasSignature) {
        ExpenseReportExcelExporter.decodePngDataUrl(userExpenseProfile.signatureDataUrl)
      } else {
        null
      }
      val supSigBytes = ExpenseReportExcelExporter.decodePngDataUrl(effectiveAuth?.approverSignatureDataUrl)
      ExpenseReportExcelExporter.writeWorkbookToCache(
        context = context,
        report = report,
        signaturePngBytes = sigBytes,
        supervisorSignaturePngBytes = supSigBytes,
        authorizationStatus = effectiveAuth?.status.orEmpty(),
        authorizationDateIso = effectiveAuth?.resolvedDateIso.orEmpty(),
        authorizationComment = effectiveAuth?.resolutionComment.orEmpty(),
        approverName = effectiveAuth?.approverName.orEmpty(),
      )
    }.onFailure { err ->
      Toast.makeText(
        context,
        "No se pudo generar el Excel: ${err.localizedMessage ?: "error"}",
        Toast.LENGTH_LONG,
      ).show()
    }.getOrNull()
  }

  Scaffold(
    modifier = modifier.fillMaxSize(),
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Text(
            text = if (editingReport == null) "Rendición de Gastos" else "Planilla de Rendición",
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        },
        navigationIcon = {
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
        },
        actions = {
          if (capabilities.isPlatinumEffective) {
            IconButton(
              onClick = { showPlatinumSettingsDialog = true },
              modifier = Modifier.testTag("expense_platinum_settings_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Settings,
                contentDescription = "Configurar correo destino por defecto",
              )
            }
          }
        },
      )
    },
    floatingActionButton = {
      if (editingReport == null) {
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
      ExpenseReportsListContent(
        savedReports = savedReports,
        authorizations = authorizations,
        incomingAuthorizations = incomingAuthorizations,
        receiptPhotosMap = receiptPhotosMap,
        userExpenseProfile = userExpenseProfile,
        signatureBitmap = signatureBitmap,
        expenseSettings = expenseSettings,
        isPlatinum = capabilities.isPlatinumEffective,
        onOpenSignatureDialog = { showSignatureDialog = true },
        onOpenPlatinumSettings = { showPlatinumSettingsDialog = true },
        onOpenReviewAuthorization = { reviewingAuthorization = it },
        onNewReport = { startNewReport() },
        onSelectReport = { openExistingReport(it) },
        onDeleteReport = { deleteTarget = it },
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      )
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
        )
      }
      val effectiveAuth = remember(currentReport, authorizations) {
        resolveEffectiveAuthorizationForReport(currentReport, authorizations)
      }
      ExpenseReportEditorContent(
        report = currentReport,
        advanceInputText = advanceInputText,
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
        reportPhotos = activeReportPhotos,
        selectedPhotoItemNumber = selectedPhotoItemNumber,
        isProcessingPhoto = isProcessingPhoto,
        isMutating = isMutating,
        onUpdateReport = { editingReport = it },
        onAdvanceInputChange = { raw ->
          val clean = raw.filter { ch -> ch.isDigit() || ch == '.' || ch == ',' }.take(14)
          advanceInputText = clean
          editingReport = currentReport.copy(advanceAmount = parseClpInputAmount(clean))
        },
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
        onGenerateExcel = {
          persistCurrentReport(currentReport, showFeedback = false) { saved ->
            val file = buildExcelFileFor(saved)
            if (file != null) {
              generatedExcelForDialog = file
            }
          }
        },
        onSendEmail = {
          persistCurrentReport(currentReport, showFeedback = false) { saved ->
            val file = buildExcelFileFor(saved)
            if (file != null) {
              generatedExcelForEmail = file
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
      isSaving = isMutating,
      onDismiss = { showPlatinumSettingsDialog = false },
      onSave = { recipient, cc, prefix, showDocNumber ->
        viewModel.saveWorkspaceExpenseSettings(
          defaultRecipientEmail = recipient,
          defaultCcEmails = cc,
          defaultSubjectPrefix = prefix,
          showDocNumberInForm = showDocNumber,
          onSuccess = { showPlatinumSettingsDialog = false },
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
    val (title, currentIso) = when (activeDateTarget) {
      ExpenseDateTarget.PERIOD_FROM -> "Período desde" to currentForDate.periodFrom
      ExpenseDateTarget.PERIOD_TO -> "Período hasta" to currentForDate.periodTo
      ExpenseDateTarget.SUBMISSION_DATE -> "Fecha de rendición" to currentForDate.submissionDate
    }
    ManualDateMillisPickerDialog(
      title = title,
      initialUtcMillis = isoDateKeyToUtcMillis(currentIso),
      onDismiss = { datePickerTarget = null },
      onConfirmUtcMillis = { millis ->
        val iso = formatUtcMillisToIsoDateKey(millis)
        editingReport = when (activeDateTarget) {
          ExpenseDateTarget.PERIOD_FROM -> currentForDate.copy(periodFrom = iso)
          ExpenseDateTarget.PERIOD_TO -> currentForDate.copy(periodTo = iso)
          ExpenseDateTarget.SUBMISSION_DATE -> currentForDate.copy(submissionDate = iso)
        }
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

  val readyFile = generatedExcelForDialog
  val activeForReady = editingReport
  if (readyFile != null && activeForReady != null) {
    ExpenseExcelReadyDialog(
      excelFile = readyFile,
      report = activeForReady,
      hasEmbeddedSignature = activeForReady.includeSignature && userExpenseProfile.hasSignature,
      onDismiss = { generatedExcelForDialog = null },
      onSaveToDevice = {
        pendingSaveToDeviceBytes = runCatching { readyFile.readBytes() }.getOrNull()
        generatedExcelForDialog = null
        createDocumentLauncher.launch(readyFile.name)
      },
      onShareFile = {
        runCatching {
          val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            readyFile,
          )
          val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = ExpenseReportExcelExporter.XLSX_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, readyFile.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
          context.startActivity(Intent.createChooser(shareIntent, "Compartir planilla Excel"))
        }.onFailure { err ->
          Toast.makeText(context, "No se pudo compartir: ${err.localizedMessage}", Toast.LENGTH_LONG).show()
        }
        generatedExcelForDialog = null
      },
    )
  }

  val emailFile = generatedExcelForEmail
  val activeForEmail = editingReport
  if (emailFile != null && activeForEmail != null) {
    val attachedPhotoFiles = remember(activeReportPhotos) {
      ExpensePhotoHelper.existingPhotoFiles(activeReportPhotos)
    }
    ExpenseSendEmailDialog(
      report = activeForEmail,
      settings = expenseSettings,
      excelFile = emailFile,
      photoFiles = attachedPhotoFiles,
      hasEmbeddedSignature = activeForEmail.includeSignature && userExpenseProfile.hasSignature,
      onDismiss = { generatedExcelForEmail = null },
      onEmailLaunched = { sentTo ->
        val markedSent = activeForEmail.copy(
          status = ExpenseReportStatus.ENVIADA.name,
          sentToEmail = sentTo,
          sentAtMillis = System.currentTimeMillis(),
        )
        persistCurrentReport(markedSent, showFeedback = false)
        generatedExcelForEmail = null
      },
    )
  }
}

@Composable
private fun ExpenseReportsListContent(
  savedReports: List<ExpenseReport>,
  authorizations: List<ExpenseAuthorizationRequest>,
  incomingAuthorizations: List<ExpenseAuthorizationRequest>,
  receiptPhotosMap: Map<String, List<ExpenseReceiptPhoto>>,
  userExpenseProfile: UserExpenseProfile,
  signatureBitmap: androidx.compose.ui.graphics.ImageBitmap?,
  expenseSettings: WorkspaceExpenseSettings,
  isPlatinum: Boolean,
  onOpenSignatureDialog: () -> Unit,
  onOpenPlatinumSettings: () -> Unit,
  onOpenReviewAuthorization: (ExpenseAuthorizationRequest) -> Unit,
  onNewReport: () -> Unit,
  onSelectReport: (ExpenseReport) -> Unit,
  onDeleteReport: (ExpenseReport) -> Unit,
  modifier: Modifier = Modifier,
) {
  LazyColumn(
    modifier = modifier,
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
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
                    "Lista para incrustarse automáticamente en el Excel"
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
              text = "Crea una nueva rendición de boletas y documentos, genera el Excel corporativo exacto con tu firma y envíalo por Gmail u Outlook.",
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
        Card(
          shape = RoundedCornerShape(16.dp),
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f)),
          modifier = Modifier
            .fillMaxWidth()
            .clickable { onSelectReport(report) }
            .testTag("expense_report_card_${report.id}"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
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
  advanceInputText: String,
  activeProjects: List<Project>,
  userExpenseProfile: UserExpenseProfile,
  signatureBitmap: androidx.compose.ui.graphics.ImageBitmap?,
  expenseSettings: WorkspaceExpenseSettings,
  superiorResolution: ExpenseSuperiorResolution,
  selectedSuperiorEmail: String,
  effectiveAuthorization: ExpenseAuthorizationRequest?,
  reportPhotos: List<ExpenseReceiptPhoto>,
  selectedPhotoItemNumber: Int,
  isProcessingPhoto: Boolean,
  isMutating: Boolean,
  onUpdateReport: (ExpenseReport) -> Unit,
  onAdvanceInputChange: (String) -> Unit,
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
  onGenerateExcel: () -> Unit,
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

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = { onPickDate(ExpenseDateTarget.PERIOD_FROM) },
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("expense_period_from_button"),
            ) {
              Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = "Desde: ${formatIsoDateToDashDdMmYyyy(report.periodFrom).ifBlank { "—" }}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
            OutlinedButton(
              onClick = { onPickDate(ExpenseDateTarget.PERIOD_TO) },
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("expense_period_to_button"),
            ) {
              Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = "Hasta: ${formatIsoDateToDashDdMmYyyy(report.periodTo).ifBlank { "—" }}",
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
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

          OutlinedTextField(
            value = advanceInputText,
            onValueChange = onAdvanceInputChange,
            label = { Text("Anticipo / fondo recibido ($)") },
            placeholder = { Text("0") },
            supportingText = {
              Text(
                if (report.advanceAmount > 0.0) {
                  "Monto anticipo: ${formatClpCurrency(report.advanceAmount)}"
                } else {
                  "Opcional · ingresa 0 si no recibiste anticipo"
                },
              )
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("expense_advance_input"),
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
                text = "N° de documento se guarda en columna oculta D",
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
              Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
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
                        text = "#${idx + 1} · ${item.vendor.ifBlank { item.description.ifBlank { item.resolvedDocType.label } }}",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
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
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      maxLines = 2,
                      overflow = TextOverflow.Ellipsis,
                    )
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
                        text = if (item.hasReceipt) "Respaldo: Sí" else "Respaldo: No",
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
                  text = "Incluir en Excel",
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
              text = "Dibuja y guarda tu firma para completarla automáticamente sobre la línea \"Firma del trabajador\" en el Excel.",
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
                text = "Fotos de respaldo (boletas / comprobantes)",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              )
              Text(
                text = "Se numeran en la esquina superior (#N), se guardan en tu galería y se adjuntan al correo (NO van dentro del Excel).",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            if (reportPhotos.isNotEmpty()) {
              Surface(
                shape = RoundedCornerShape(999.dp),
                color = MaterialTheme.colorScheme.primaryContainer,
              ) {
                Text(
                  text = "${reportPhotos.size} foto(s)",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                )
              }
            }
          }

          Text(
            text = "Número correlativo en el Excel para la próxima foto:",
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
              onClick = onGenerateExcel,
              enabled = !isMutating,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("expense_generate_excel_button"),
            ) {
              Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Generar Excel")
            }
          }
          Button(
            onClick = onSendEmail,
            enabled = !isMutating,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("expense_send_email_button"),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Enviar por correo (Gmail / Outlook)")
          }
        }
      }
    }
  }
}
