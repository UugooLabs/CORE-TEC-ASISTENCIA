package com.example.ui

import android.content.ClipData
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Settings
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.export.ExpenseReportExcelExporter
import com.example.model.ExpenseCategory
import com.example.model.ExpenseReport
import com.example.model.ExpenseReportItem
import com.example.model.ExpenseReportStatus
import com.example.model.Project
import com.example.model.UserExpenseProfile
import com.example.model.WorkspaceExpenseSettings
import com.example.model.currentTodayDateKey
import com.example.model.formatClpCurrency
import com.example.model.formatIsoDateToDashDdMmYyyy
import com.example.model.resolveWorkerProfileForIdentity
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
import kotlin.math.abs
import kotlin.math.roundToLong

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
  val expenseSettings by viewModel.workspaceExpenseSettings.collectAsStateWithLifecycle()
  val userExpenseProfile by viewModel.userExpenseProfileState.collectAsStateWithLifecycle()
  val savedReports by viewModel.expenseReportsState.collectAsStateWithLifecycle()
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

  val myWorkerProfile = remember(workerProfiles, userEmail) {
    resolveWorkerProfileForIdentity(workerProfiles, userEmail, userDisplayName)
  }
  val signatureBitmap = remember(userExpenseProfile.signatureDataUrl) {
    decodeSignatureDataUrlToImageBitmap(userExpenseProfile.signatureDataUrl)
  }

  var editingReport by remember { mutableStateOf<ExpenseReport?>(null) }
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
    advanceInputText = ""
    editingReport = fresh
  }

  fun openExistingReport(report: ExpenseReport) {
    advanceInputText = if (report.advanceAmount > 0.0) {
      report.advanceAmount.roundToLong().toString()
    } else {
      ""
    }
    editingReport = report
  }

  fun persistCurrentReport(
    report: ExpenseReport,
    showFeedback: Boolean = true,
    onSaved: (ExpenseReport) -> Unit = {},
  ) {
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
        val updated = report.copy(id = savedId)
        editingReport = updated
        onSaved(updated)
      },
    )
  }

  fun buildExcelFileFor(report: ExpenseReport): File? {
    return runCatching {
      val sigBytes = if (report.includeSignature && userExpenseProfile.hasSignature) {
        ExpenseReportExcelExporter.decodePngDataUrl(userExpenseProfile.signatureDataUrl)
      } else {
        null
      }
      ExpenseReportExcelExporter.writeWorkbookToCache(
        context = context,
        report = report,
        signaturePngBytes = sigBytes,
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
        userExpenseProfile = userExpenseProfile,
        signatureBitmap = signatureBitmap,
        expenseSettings = expenseSettings,
        isPlatinum = capabilities.isPlatinumEffective,
        onOpenSignatureDialog = { showSignatureDialog = true },
        onOpenPlatinumSettings = { showPlatinumSettingsDialog = true },
        onNewReport = { startNewReport() },
        onSelectReport = { openExistingReport(it) },
        onDeleteReport = { deleteTarget = it },
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding),
      )
    } else {
      ExpenseReportEditorContent(
        report = currentReport,
        advanceInputText = advanceInputText,
        activeProjects = activeProjects,
        userExpenseProfile = userExpenseProfile,
        signatureBitmap = signatureBitmap,
        expenseSettings = expenseSettings,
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
      onSave = { recipient, cc, prefix ->
        viewModel.saveWorkspaceExpenseSettings(
          defaultRecipientEmail = recipient,
          defaultCcEmails = cc,
          defaultSubjectPrefix = prefix,
          onSuccess = { showPlatinumSettingsDialog = false },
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
    ExpenseSendEmailDialog(
      report = activeForEmail,
      settings = expenseSettings,
      excelFile = emailFile,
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
  userExpenseProfile: UserExpenseProfile,
  signatureBitmap: androidx.compose.ui.graphics.ImageBitmap?,
  expenseSettings: WorkspaceExpenseSettings,
  isPlatinum: Boolean,
  onOpenSignatureDialog: () -> Unit,
  onOpenPlatinumSettings: () -> Unit,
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
              }
              val dateSubtitle = listOf(
                formatIsoDateToDashDdMmYyyy(report.submissionDate).takeIf { it.isNotBlank() },
                "${report.items.size} doc(s)",
                report.sentToEmail.takeIf { it.isNotBlank() }?.let { "Enviada a $it" },
              ).filterNotNull().joinToString(" · ")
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ExpenseReportEditorContent(
  report: ExpenseReport,
  advanceInputText: String,
  activeProjects: List<Project>,
  userExpenseProfile: UserExpenseProfile,
  signatureBitmap: androidx.compose.ui.graphics.ImageBitmap?,
  expenseSettings: WorkspaceExpenseSettings,
  isMutating: Boolean,
  onUpdateReport: (ExpenseReport) -> Unit,
  onAdvanceInputChange: (String) -> Unit,
  onPickDate: (ExpenseDateTarget) -> Unit,
  onAddItem: () -> Unit,
  onEditItem: (ExpenseReportItem) -> Unit,
  onDeleteItem: (ExpenseReportItem) -> Unit,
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
    item {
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
    item {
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
              if (report.advanceAmount > 0.0) {
                Text("Monto anticipo: ${formatClpCurrency(report.advanceAmount)}")
              }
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
    item {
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
    item {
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
    item {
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

    // Export & Send Actions Card
    item {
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
