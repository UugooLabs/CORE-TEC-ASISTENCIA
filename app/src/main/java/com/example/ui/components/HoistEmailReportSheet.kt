package com.example.ui.components

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.text.HtmlCompat
import com.example.model.HoistReportDefaults
import com.example.model.HoistReportFormatter
import com.example.model.ProjectTask
import com.example.model.ProjectType
import com.example.ui.theme.MonoMetricStyle
import java.util.Calendar
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun HoistEmailReportSheet(
  projectType: ProjectType = ProjectType.POLIPASTO,
  projectName: String,
  siteName: String = "",
  progressPercentText: String,
  tasks: List<ProjectTask>,
  todayDdMmYyyy: String,
  savedDefaults: HoistReportDefaults,
  savedProcedures: List<String> = emptyList(),
  onSaveDefaults: (managerName: String, recipientEmail: String, ccEmails: String) -> Unit,
  onFlushDefaults: (managerName: String, recipientEmail: String, ccEmails: String) -> Unit = onSaveDefaults,
  onAddProcedure: (String) -> Unit = {},
  onRemoveProcedure: (String) -> Unit = {},
  onNotify: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val localSnackbarHostState = remember { SnackbarHostState() }
  val coroutineScope = rememberCoroutineScope()

  var managerName by remember { mutableStateOf(savedDefaults.managerName) }
  var recipientEmail by remember { mutableStateOf(savedDefaults.recipientEmail) }
  var ccEmails by remember { mutableStateOf(savedDefaults.ccEmails) }
  var managerEdited by remember { mutableStateOf(false) }
  var recipientEdited by remember { mutableStateOf(false) }
  var ccEdited by remember { mutableStateOf(false) }

  // System Back closes IME keyboard first; BackHandler only runs once keyboard is dismissed.
  BackHandler {
    onFlushDefaults(managerName, recipientEmail, ccEmails)
    onDismiss()
  }

  LaunchedEffect(savedDefaults) {
    if (!managerEdited && managerName.isBlank() && savedDefaults.managerName.isNotBlank()) {
      managerName = savedDefaults.managerName
    }
    if (!recipientEdited && recipientEmail.isBlank() && savedDefaults.recipientEmail.isNotBlank()) {
      recipientEmail = savedDefaults.recipientEmail
    }
    if (!ccEdited && ccEmails.isBlank() && savedDefaults.ccEmails.isNotBlank()) {
      ccEmails = savedDefaults.ccEmails
    }
  }

  val initialWorkDate = remember(projectType, tasks, todayDdMmYyyy) {
    HoistReportFormatter.resolveLatestProjectWorkDate(projectType, tasks, todayDdMmYyyy)
  }

  var workDate by remember(initialWorkDate) { mutableStateOf(initialWorkDate) }
  var nextDate by remember(initialWorkDate) {
    mutableStateOf(HoistReportFormatter.suggestNextHoistWorkDate(initialWorkDate))
  }
  var nextDateManuallyPicked by remember { mutableStateOf(false) }

  var showWorkDatePicker by remember { mutableStateOf(false) }
  var showNextDatePicker by remember { mutableStateOf(false) }

  // Polipasto selection
  val pendingCandidates = remember(tasks) {
    HoistReportFormatter.resolvePendingNextCandidates(tasks)
  }
  val concludedCount = remember(tasks) {
    tasks.count { !it.deleted && it.isHoistCompleted }
  }
  var turbineFilterQuery by remember { mutableStateOf("") }
  var selectedNextHoistIds by remember { mutableStateOf(emptySet<String>()) }

  // Limpieza & Reparación suggestions + legacy completed stages helper
  val cleaningSuggestions = remember(tasks, projectType) {
    if (projectType == ProjectType.LIMPIEZA) HoistReportFormatter.resolveCleaningNextSuggestions(tasks) else emptyList()
  }
  val repairSuggestions = remember(tasks, projectType) {
    if (projectType == ProjectType.REPARACION) HoistReportFormatter.resolveRepairNextSuggestions(tasks) else emptyList()
  }
  val legacyCompletedStages = remember(tasks, projectType) {
    if (projectType != ProjectType.POLIPASTO) HoistReportFormatter.resolveLegacyCompletedStages(tasks) else emptyList()
  }

  var selectedNextStageKeys by remember(projectType, tasks) {
    mutableStateOf(
      when (projectType) {
        ProjectType.LIMPIEZA -> HoistReportFormatter.defaultCleaningNextSelection(tasks)
        ProjectType.REPARACION -> HoistReportFormatter.defaultRepairNextSelection(tasks)
        ProjectType.POLIPASTO -> emptySet()
      }
    )
  }
  var selectedLegacyWorkedKeys by remember { mutableStateOf(emptySet<String>()) }
  var cleaningSuggestionsExpanded by remember { mutableStateOf(false) }

  // Reusable saved procedures state
  var newProcedureText by remember { mutableStateOf("") }
  var selectedTodayProcedures by remember { mutableStateOf(emptyList<String>()) }
  var selectedNextProcedures by remember { mutableStateOf(emptyList<String>()) }
  var manageSavedProcedures by remember { mutableStateOf(false) }

  val autoObservationsForDate = remember(tasks, workDate, projectType, selectedLegacyWorkedKeys) {
    HoistReportFormatter.extractAutoObservationsForDate(
      tasks = tasks,
      workDateDdMmYyyy = workDate,
      projectType = projectType,
      selectedLegacyKeys = selectedLegacyWorkedKeys,
    )
  }
  var disabledAutoObservations by remember(workDate) { mutableStateOf(emptySet<String>()) }
  val activeAutoObservations = remember(autoObservationsForDate, disabledAutoObservations) {
    autoObservationsForDate.filterNot { it in disabledAutoObservations }
  }

  var manualObservations by remember { mutableStateOf("") }
  var showRawEditor by remember { mutableStateOf(false) }

  val year = remember(workDate) {
    HoistReportFormatter.resolveYearForReport(workDate)
  }

  val generatedReport = remember(
    projectType,
    projectName,
    siteName,
    managerName,
    year,
    progressPercentText,
    workDate,
    tasks,
    nextDate,
    selectedNextHoistIds,
    selectedNextStageKeys,
    selectedLegacyWorkedKeys,
    selectedTodayProcedures,
    selectedNextProcedures,
    manualObservations,
    activeAutoObservations,
  ) {
    HoistReportFormatter.buildProjectEmailReport(
      projectType = projectType,
      projectName = projectName,
      siteName = siteName,
      managerName = managerName,
      year = year,
      progressPercentText = progressPercentText,
      workDateDdMmYyyy = workDate,
      tasks = tasks,
      nextDateDdMmYyyy = nextDate,
      selectedNextHoistTaskIds = selectedNextHoistIds,
      selectedNextStageKeys = selectedNextStageKeys,
      selectedLegacyWorkedStageKeys = selectedLegacyWorkedKeys,
      selectedTodayProcedures = selectedTodayProcedures,
      selectedNextProcedures = selectedNextProcedures,
      extraManualObservations = manualObservations,
      customAutoObservations = activeAutoObservations,
    )
  }

  var editedBody by remember { mutableStateOf(generatedReport.body) }
  var isBodyManuallyEdited by remember { mutableStateOf(false) }

  LaunchedEffect(generatedReport.body) {
    if (!isBodyManuallyEdited) {
      editedBody = generatedReport.body
    }
  }

  val effectiveHtmlBody = remember(editedBody, isBodyManuallyEdited, generatedReport.htmlBody) {
    if (!isBodyManuallyEdited) generatedReport.htmlBody else HoistReportFormatter.plainBodyToHtml(editedBody)
  }

  val visibleHoistCandidates = remember(pendingCandidates, turbineFilterQuery) {
    val q = turbineFilterQuery.trim()
    if (q.isBlank()) pendingCandidates
    else pendingCandidates.filter { it.title.contains(q, ignoreCase = true) }
  }

  val tomorrowCandidate = remember(workDate) {
    HoistReportFormatter.addDaysToDdMmYyyy(workDate, 1)
  }
  val nextMondayCandidate = remember(workDate) {
    val cal = HoistReportFormatter.toCalendar(workDate) ?: Calendar.getInstance()
    val dow = cal.get(Calendar.DAY_OF_WEEK)
    val daysToMon = when (dow) {
      Calendar.MONDAY -> 7
      Calendar.TUESDAY -> 6
      Calendar.WEDNESDAY -> 5
      Calendar.THURSDAY -> 4
      Calendar.FRIDAY -> 3
      Calendar.SATURDAY -> 2
      else -> 1
    }
    HoistReportFormatter.addDaysToDdMmYyyy(workDate, daysToMon)
  }

  fun copyRichReport(textPlain: String, textHtml: String, feedbackMsg: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    clipboard.setPrimaryClip(ClipData.newHtmlText("Reporte Diario", textPlain, textHtml))
    coroutineScope.launch {
      localSnackbarHostState.showSnackbar(feedbackMsg)
    }
    onNotify(feedbackMsg)
  }

  val topBarTitle = when (projectType) {
    ProjectType.POLIPASTO -> "Correo · Polipastos"
    ProjectType.LIMPIEZA -> "Correo · Limpieza"
    ProjectType.REPARACION -> "Correo · Reparación"
  }

  val workedCountLabel = when (projectType) {
    ProjectType.POLIPASTO -> "${generatedReport.workedCount} turbina(s) trabajada(s) en esta fecha"
    ProjectType.LIMPIEZA -> "${generatedReport.workedCount} turbina(s) limpia(s) en esta fecha"
    ProjectType.REPARACION -> "${generatedReport.workedCount} etapa(s) completada(s) en esta fecha"
  }

  Surface(
    modifier = Modifier.fillMaxSize(),
    color = MaterialTheme.colorScheme.background,
  ) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing),
    ) {
      Column(modifier = Modifier.fillMaxSize()) {
        TopAppBar(
          navigationIcon = {
            IconButton(
              onClick = {
                onFlushDefaults(managerName, recipientEmail, ccEmails)
                onDismiss()
              },
              modifier = Modifier
                .size(48.dp)
                .testTag("hoist_report_close_button"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "Cerrar redacción de correo",
              )
            }
          },
          title = {
            Column {
              Text(
                text = topBarTitle,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
              Text(
                text = "$projectName · Avance actual $progressPercentText",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            }
          },
          colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
          ),
        )

        Column(
          modifier = Modifier
            .weight(1f)
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 10.dp),
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
        OutlinedTextField(
          value = managerName,
          onValueChange = {
            if (it.length <= 80) {
              managerEdited = true
              managerName = it
              onSaveDefaults(it, recipientEmail, ccEmails)
            }
          },
          label = { Text("Encargado (ej. Sergio, Pablo, Exequiel)") },
          placeholder = { Text("Nombre tras 'Buenas tardes ...'") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("hoist_report_manager_input"),
        )

        OutlinedTextField(
          value = recipientEmail,
          onValueChange = {
            if (it.length <= 300) {
              recipientEdited = true
              recipientEmail = it
              onSaveDefaults(managerName, it, ccEmails)
            }
          },
          label = { Text("Para (cualquier dominio: @aes.com, @engie.com, @gmail.com...)") },
          placeholder = { Text("destinatario@empresa.com") },
          supportingText = { Text("Se guarda por proyecto. Separa varios correos con coma.") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("hoist_report_recipient_input"),
        )

        OutlinedTextField(
          value = ccEmails,
          onValueChange = {
            if (it.length <= 500) {
              ccEdited = true
              ccEmails = it
              onSaveDefaults(managerName, recipientEmail, it)
            }
          },
          label = { Text("CC (opcional, separados por coma)") },
          placeholder = { Text("supervisor@core-tec.cl, jefe@empresa.com") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Email,
            imeAction = ImeAction.Next,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("hoist_report_cc_input"),
        )

        // Work date card
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier
            .fillMaxWidth()
            .clickable { showWorkDatePicker = true }
            .testTag("hoist_report_work_date_button"),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Última jornada reportada",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = HoistReportFormatter.formatSpanishDayAndShortDate(workDate),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
              )
              Text(
                text = workedCountLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            Icon(
              imageVector = Icons.Rounded.CalendarMonth,
              contentDescription = "Cambiar fecha de trabajos realizados",
              tint = MaterialTheme.colorScheme.primary,
            )
          }
        }

        // Legacy completed stages helper (for Limpieza/Reparación items checked prior to date-stamping)
        if (projectType != ProjectType.POLIPASTO && legacyCompletedStages.isNotEmpty()) {
          Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier = Modifier.padding(10.dp),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Text(
                text = "Completadas previamente (sin fecha registrada) · Toca para incluir hoy",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              )
              FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                legacyCompletedStages.forEach { item ->
                  val isSel = item.key in selectedLegacyWorkedKeys
                  FilterChip(
                    selected = isSel,
                    onClick = {
                      selectedLegacyWorkedKeys = if (isSel) {
                        selectedLegacyWorkedKeys - item.key
                      } else {
                        selectedLegacyWorkedKeys + item.key
                      }
                    },
                    leadingIcon = if (isSel) {
                      { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = {
                      Text(
                        text = "${item.task.title} · ${item.stage.name}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                  )
                }
              }
            }
          }
        }

        // Reusable Saved Procedures Section
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = MaterialTheme.colorScheme.surface,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "Procedimientos guardados",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              )
              if (savedProcedures.isNotEmpty()) {
                TextButton(
                  onClick = { manageSavedProcedures = !manageSavedProcedures },
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                  )
                  Spacer(modifier = Modifier.width(4.dp))
                  Text(if (manageSavedProcedures) "Listo" else "Administrar")
                }
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedTextField(
                value = newProcedureText,
                onValueChange = { if (it.length <= 160) newProcedureText = it },
                placeholder = { Text("Ej. Traslado de material, Traslado de hidro...") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(
                  onDone = {
                    val clean = newProcedureText.trim()
                    if (clean.isNotEmpty()) {
                      onAddProcedure(clean)
                      if (savedProcedures.none { it.equals(clean, ignoreCase = true) } && clean !in selectedTodayProcedures) {
                        selectedTodayProcedures = selectedTodayProcedures + clean
                      }
                      newProcedureText = ""
                    }
                  },
                ),
                modifier = Modifier
                  .weight(1f)
                  .testTag("new_procedure_input"),
              )
              FilledTonalButton(
                onClick = {
                  val clean = newProcedureText.trim()
                  if (clean.isNotEmpty()) {
                    onAddProcedure(clean)
                    if (clean !in selectedTodayProcedures) {
                      selectedTodayProcedures = selectedTodayProcedures + clean
                    }
                    newProcedureText = ""
                    coroutineScope.launch {
                      localSnackbarHostState.showSnackbar("Procedimiento guardado y agregado a hoy")
                    }
                  }
                },
                enabled = newProcedureText.trim().isNotEmpty(),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                  .height(48.dp)
                  .testTag("save_procedure_button"),
              ) {
                Icon(Icons.Rounded.Add, contentDescription = "Guardar procedimiento", modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Guardar")
              }
            }

            if (manageSavedProcedures) {
              Text(
                text = "Toca un procedimiento para eliminarlo de tus guardados:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.error,
              )
              FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                savedProcedures.forEach { proc ->
                  OutlinedButton(
                    onClick = {
                      onRemoveProcedure(proc)
                      selectedTodayProcedures = selectedTodayProcedures.filterNot { it == proc }
                      selectedNextProcedures = selectedNextProcedures.filterNot { it == proc }
                    },
                    shape = RoundedCornerShape(999.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier.height(38.dp),
                  ) {
                    Text(proc, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.labelMedium)
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                      imageVector = Icons.Rounded.Close,
                      contentDescription = "Eliminar $proc",
                      tint = MaterialTheme.colorScheme.error,
                      modifier = Modifier.size(15.dp),
                    )
                  }
                }
              }
            } else if (savedProcedures.isNotEmpty()) {
              Text(
                text = "Agregar a realizados hoy:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                savedProcedures.forEach { proc ->
                  val active = proc in selectedTodayProcedures
                  FilterChip(
                    selected = active,
                    onClick = {
                      selectedTodayProcedures = if (active) {
                        selectedTodayProcedures - proc
                      } else {
                        selectedTodayProcedures + proc
                      }
                    },
                    leadingIcon = if (active) {
                      { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text(proc, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  )
                }
              }

              Text(
                text = "Agregar a próxima jornada:",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                savedProcedures.forEach { proc ->
                  val active = proc in selectedNextProcedures
                  FilterChip(
                    selected = active,
                    onClick = {
                      selectedNextProcedures = if (active) {
                        selectedNextProcedures - proc
                      } else {
                        selectedNextProcedures + proc
                      }
                    },
                    leadingIcon = if (active) {
                      { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    } else null,
                    label = { Text(proc, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                  )
                }
              }
            }
          }
        }

        // Next work date section
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text(
            text = "Siguiente jornada: ${HoistReportFormatter.formatNextWorkPhrase(workDate, nextDate)}",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            FilterChip(
              selected = nextDate == tomorrowCandidate,
              onClick = {
                nextDate = tomorrowCandidate
                nextDateManuallyPicked = true
              },
              label = {
                Text(
                  text = "Mañana (${HoistReportFormatter.formatDdMmYy(tomorrowCandidate)})",
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              modifier = Modifier
                .weight(1f)
                .testTag("hoist_next_tomorrow_chip"),
            )
            FilterChip(
              selected = nextDate == nextMondayCandidate,
              onClick = {
                nextDate = nextMondayCandidate
                nextDateManuallyPicked = true
              },
              label = {
                Text(
                  text = "Lunes (${HoistReportFormatter.formatDdMmYy(nextMondayCandidate)})",
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              },
              modifier = Modifier
                .weight(1f)
                .testTag("hoist_next_monday_chip"),
            )
          }
          OutlinedButton(
            onClick = { showNextDatePicker = true },
            shape = RoundedCornerShape(12.dp),
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("hoist_next_pick_date_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.CalendarMonth,
              contentDescription = "Elegir fecha en calendario",
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = "Elegir fecha en calendario · ${HoistReportFormatter.formatSpanishDayAndShortDate(nextDate)}",
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
        }

        // Next-work targets & smart suggestions per ProjectType
        when (projectType) {
          ProjectType.POLIPASTO -> {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "Turbinas a trabajar (${selectedNextHoistIds.size} selec.)",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                  text = "$concludedCount concluidas filtradas",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }

              if (pendingCandidates.isEmpty()) {
                Text(
                  text = "Todas las turbinas están concluidas o no hay pendientes.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              } else {
                if (pendingCandidates.size > 6) {
                  OutlinedTextField(
                    value = turbineFilterQuery,
                    onValueChange = { turbineFilterQuery = it },
                    placeholder = { Text("Filtrar turbina pendiente...") },
                    singleLine = true,
                    trailingIcon = {
                      if (turbineFilterQuery.isNotEmpty()) {
                        IconButton(onClick = { turbineFilterQuery = "" }) {
                          Icon(Icons.Rounded.Close, contentDescription = "Limpiar filtro")
                        }
                      }
                    },
                    modifier = Modifier.fillMaxWidth(),
                  )
                }

                FlowRow(
                  modifier = Modifier.fillMaxWidth(),
                  horizontalArrangement = Arrangement.spacedBy(8.dp),
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  visibleHoistCandidates.forEach { task ->
                    val isSelected = task.id in selectedNextHoistIds
                    val isHalf = task.firstPartDate.isNotBlank() && task.secondPartDate.isBlank()
                    FilterChip(
                      selected = isSelected,
                      onClick = {
                        selectedNextHoistIds = if (isSelected) selectedNextHoistIds - task.id else selectedNextHoistIds + task.id
                      },
                      leadingIcon = if (isSelected) {
                        { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                      } else null,
                      label = {
                        Text(if (isHalf) "${task.title} (50%)" else task.title)
                      },
                      modifier = Modifier.testTag("hoist_next_turbine_chip_${task.id}"),
                    )
                  }
                }
              }
            }
          }

          ProjectType.LIMPIEZA -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { cleaningSuggestionsExpanded = !cleaningSuggestionsExpanded }
                  .testTag("toggle_cleaning_next_suggestions"),
              ) {
                Row(
                  modifier = Modifier
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                  Column(modifier = Modifier.weight(1f)) {
                    Text(
                      text = "Sugerencias próximas de limpieza",
                      style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                    Text(
                      text = if (cleaningSuggestions.isEmpty()) {
                        "Todas las turbinas tienen todas sus partes limpiadas."
                      } else {
                        "${selectedNextStageKeys.size} zona(s) selec. · ${cleaningSuggestions.size} turbina(s) pendientes"
                      },
                      style = MaterialTheme.typography.labelSmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  }
                  Icon(
                    imageVector = if (cleaningSuggestionsExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (cleaningSuggestionsExpanded) "Plegar sugerencias de limpieza" else "Desplegar sugerencias de limpieza",
                  )
                }
              }

              AnimatedVisibility(visible = cleaningSuggestionsExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  if (cleaningSuggestions.isNotEmpty()) {
                    Row(
                      modifier = Modifier.fillMaxWidth(),
                      horizontalArrangement = Arrangement.End,
                    ) {
                      TextButton(
                        onClick = {
                          selectedNextStageKeys = HoistReportFormatter.defaultCleaningNextSelection(tasks)
                        },
                      ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sugerir")
                      }
                    }
                  }
                  if (cleaningSuggestions.isEmpty()) {
                    Text(
                      text = "Todas las turbinas tienen todas sus partes limpiadas.",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                  } else {
                    cleaningSuggestions.forEach { group ->
                      val allKeys = group.missingStages.map { HoistReportFormatter.stageSelectionKey(group.task.id, it.stageId) }.toSet()
                      val allPicked = allKeys.isNotEmpty() && allKeys.all { it in selectedNextStageKeys }
                      Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth(),
                      ) {
                        Column(
                          modifier = Modifier.padding(10.dp),
                          verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                          Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                          ) {
                            Column(modifier = Modifier.weight(1f)) {
                              Text(
                                text = group.task.title,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                              )
                              Text(
                                text = if (group.isPartialResume) {
                                  "En progreso · faltan ${group.missingStages.size} parte(s)"
                                } else {
                                  "Nueva turbina pendiente (0%) · iniciar limpieza"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = if (group.isPartialResume) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                              )
                            }
                            FilterChip(
                              selected = allPicked,
                              onClick = {
                                selectedNextStageKeys = if (allPicked) {
                                  selectedNextStageKeys - allKeys
                                } else {
                                  selectedNextStageKeys + allKeys
                                }
                              },
                              label = {
                                Text(if (group.isPartialResume) "Faltantes" else "Iniciar completa")
                              },
                            )
                          }
                          FlowRow(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                          ) {
                            group.missingStages.forEach { stage ->
                              val key = HoistReportFormatter.stageSelectionKey(group.task.id, stage.stageId)
                              val picked = key in selectedNextStageKeys
                              FilterChip(
                                selected = picked,
                                onClick = {
                                  selectedNextStageKeys = if (picked) {
                                    selectedNextStageKeys - key
                                  } else {
                                    selectedNextStageKeys + key
                                  }
                                },
                                leadingIcon = if (picked) {
                                  { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                                } else null,
                                label = { Text(stage.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
          }

          ProjectType.REPARACION -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "Etapas sugeridas a realizar",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                )
                if (repairSuggestions.isNotEmpty()) {
                  TextButton(
                    onClick = {
                      selectedNextStageKeys = HoistReportFormatter.defaultRepairNextSelection(tasks)
                    },
                  ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Sugerir")
                  }
                }
              }

              if (repairSuggestions.isEmpty()) {
                Text(
                  text = "Todas las etapas de reparación están completadas.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              } else {
                repairSuggestions.forEach { group ->
                  Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Column(
                      modifier = Modifier.padding(10.dp),
                      verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      Text(
                        text = buildString {
                          append(group.task.title)
                          if (group.task.subtitle.isNotBlank()) append(" · ${group.task.subtitle}")
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                      )
                      FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                      ) {
                        group.pendingStages.forEachIndexed { idx, stage ->
                          val key = HoistReportFormatter.stageSelectionKey(group.task.id, stage.stageId)
                          val picked = key in selectedNextStageKeys
                          val chipLabel = if (idx == 0 && group.isInProgress) "${stage.name} (Sig.)" else stage.name
                          FilterChip(
                            selected = picked,
                            onClick = {
                              selectedNextStageKeys = if (picked) {
                                selectedNextStageKeys - key
                              } else {
                                selectedNextStageKeys + key
                              }
                            },
                            leadingIcon = if (picked) {
                              { Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            label = { Text(chipLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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

        // Auto + manual observations
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Observaciones (${activeAutoObservations.size}/${autoObservationsForDate.size})",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
          )
          if (autoObservationsForDate.isNotEmpty()) {
            FlowRow(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              autoObservationsForDate.forEach { obs ->
                val included = obs !in disabledAutoObservations
                FilterChip(
                  selected = included,
                  onClick = {
                    disabledAutoObservations = if (included) {
                      disabledAutoObservations + obs
                    } else {
                      disabledAutoObservations - obs
                    }
                  },
                  leadingIcon = if (included) {
                    {
                      Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                      )
                    }
                  } else null,
                  label = {
                    Text(obs, maxLines = 1, overflow = TextOverflow.Ellipsis)
                  },
                )
              }
            }
          } else {
            Text(
              text = "Sin observaciones registradas en tareas del ${HoistReportFormatter.formatDdMmYy(workDate)}.",
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }

          OutlinedTextField(
            value = manualObservations,
            onValueChange = { if (it.length <= 500) manualObservations = it },
            label = { Text("Observaciones adicionales (opcional, una por línea)") },
            placeholder = { Text("Ej. Hidrolavadora queda guardada en bodega") },
            minLines = 2,
            maxLines = 4,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("hoist_report_manual_obs_input"),
          )
        }

        // Subject bar (no RE:)
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Asunto",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
              Text(
                text = generatedReport.subject,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.testTag("hoist_report_subject"),
              )
            }
            IconButton(
              onClick = {
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("Asunto", generatedReport.subject))
                coroutineScope.launch {
                  localSnackbarHostState.showSnackbar("Asunto copiado")
                }
                onNotify("Asunto copiado")
              },
              modifier = Modifier.size(48.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "Copiar asunto",
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(18.dp),
              )
            }
          }
        }

        // Rich formatted preview matching Gmail output + optional raw edit mode
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = "Vista previa (formato Gmail)",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
              if (isBodyManuallyEdited) {
                TextButton(
                  onClick = {
                    isBodyManuallyEdited = false
                    editedBody = generatedReport.body
                  },
                ) {
                  Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(4.dp))
                  Text("Regenerar")
                }
              }
              TextButton(
                onClick = { showRawEditor = !showRawEditor },
                modifier = Modifier.testTag("hoist_report_toggle_edit_button"),
              ) {
                Icon(
                  imageVector = if (showRawEditor) Icons.Rounded.Visibility else Icons.Rounded.Edit,
                  contentDescription = null,
                  modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(if (showRawEditor) "Ver formato" else "Editar texto")
              }
            }
          }

          if (showRawEditor) {
            OutlinedTextField(
              value = editedBody,
              onValueChange = {
                editedBody = it
                isBodyManuallyEdited = true
              },
              textStyle = MonoMetricStyle.copy(fontSize = 12.5.sp),
              minLines = 8,
              maxLines = 16,
              modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 180.dp)
                .testTag("hoist_report_preview"),
            )
          } else {
            RichGmailPreviewCard(
              plainBody = editedBody,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("hoist_report_rich_preview"),
            )
          }
        }

          Spacer(modifier = Modifier.height(12.dp))
        }

        Surface(
          color = MaterialTheme.colorScheme.surface,
          tonalElevation = 4.dp,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            OutlinedButton(
              onClick = {
                onFlushDefaults(managerName, recipientEmail, ccEmails)
                val toList = HoistReportFormatter.parseEmailList(recipientEmail)
                val ccList = HoistReportFormatter.parseEmailList(ccEmails)
                val spannedBody = HtmlCompat.fromHtml(effectiveHtmlBody, HtmlCompat.FROM_HTML_MODE_COMPACT)
                val intent = Intent(Intent.ACTION_SENDTO).apply {
                  data = Uri.parse("mailto:")
                  if (toList.isNotEmpty()) {
                    putExtra(Intent.EXTRA_EMAIL, toList.toTypedArray())
                  }
                  if (ccList.isNotEmpty()) {
                    putExtra(Intent.EXTRA_CC, ccList.toTypedArray())
                  }
                  putExtra(Intent.EXTRA_SUBJECT, generatedReport.subject)
                  putExtra(Intent.EXTRA_TEXT, spannedBody)
                  putExtra(Intent.EXTRA_HTML_TEXT, effectiveHtmlBody)
                }
                try {
                  context.startActivity(intent)
                } catch (_: ActivityNotFoundException) {
                  copyRichReport(editedBody, effectiveHtmlBody, "No se encontró app de correo; mensaje copiado")
                }
              },
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("hoist_report_send_email_button"),
              shape = RoundedCornerShape(14.dp),
            ) {
              Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Abrir correo")
            }

            Button(
              onClick = {
                onFlushDefaults(managerName, recipientEmail, ccEmails)
                copyRichReport(editedBody, effectiveHtmlBody, "Correo con formato copiado al portapapeles")
              },
              modifier = Modifier
                .weight(1.25f)
                .height(48.dp)
                .testTag("hoist_report_copy_button"),
              shape = RoundedCornerShape(14.dp),
            ) {
              Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Copiar correo")
            }
          }
        }
      }

      SnackbarHost(
        hostState = localSnackbarHostState,
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .padding(bottom = 80.dp),
      )
    }
  }

  if (showWorkDatePicker) {
    ManualDatePickerDialog(
      title = "Fecha de trabajos realizados",
      initialDateDdMmYyyy = workDate,
      onDismiss = { showWorkDatePicker = false },
      onConfirmDdMmYyyy = { picked ->
        showWorkDatePicker = false
        workDate = picked
        if (!nextDateManuallyPicked) {
          nextDate = HoistReportFormatter.suggestNextHoistWorkDate(picked)
        }
      },
    )
  }

  if (showNextDatePicker) {
    ManualDatePickerDialog(
      title = "Fecha siguiente jornada",
      initialDateDdMmYyyy = nextDate,
      onDismiss = { showNextDatePicker = false },
      onConfirmDdMmYyyy = { picked ->
        showNextDatePicker = false
        nextDate = picked
        nextDateManuallyPicked = true
      },
    )
  }
}

@Composable
private fun RichGmailPreviewCard(
  plainBody: String,
  modifier: Modifier = Modifier,
) {
  val highlightBg = Color(0xFF0F6E6E)

  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(14.dp),
    color = MaterialTheme.colorScheme.surface,
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
      plainBody.lines().forEach { rawLine ->
        val trimmed = rawLine.trim()
        when {
          trimmed.isEmpty() -> Spacer(modifier = Modifier.height(4.dp))
          HoistReportFormatter.isSectionHeading(trimmed) -> {
            Text(
              text = trimmed,
              style = MaterialTheme.typography.bodyMedium.copy(
                fontWeight = FontWeight.Bold,
                textDecoration = TextDecoration.Underline,
              ),
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
            )
          }
          trimmed.startsWith("•") || trimmed.startsWith("- ") -> {
            val itemText = trimmed.removePrefix("•").removePrefix("-").trim()
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.Top,
            ) {
              Text(
                text = "▪",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              Text(
                text = itemText,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
              )
            }
          }
          trimmed.startsWith("Comparto ", ignoreCase = true) -> {
            val match = HoistReportFormatter.AVANCE_HIGHLIGHT_REGEX.find(trimmed)
            val annotated = buildAnnotatedString {
              if (match == null) {
                append(trimmed)
              } else {
                append(trimmed.substring(0, match.range.first))
                withStyle(
                  SpanStyle(
                    background = highlightBg,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                  )
                ) {
                  append(" ${match.value} ")
                }
                append(trimmed.substring(match.range.last + 1))
              }
            }
            Text(
              text = annotated,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
              modifier = Modifier.padding(start = 12.dp),
            )
          }
          else -> {
            Text(
              text = trimmed,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurface,
            )
          }
        }
      }
    }
  }
}
