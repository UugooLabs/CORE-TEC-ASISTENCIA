package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.CheckBoxOutlineBlank
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.AdminTier
import com.example.model.CollaboratorRole
import com.example.model.Project
import com.example.model.ProjectTask
import com.example.model.ProjectType
import com.example.model.TaskStage
import com.example.model.TaskVoiceNote
import com.example.model.computeProjectSummary
import com.example.model.sortHoistTasksBySecondDateDesc
import com.example.ui.components.AddBladeRepairSheet
import com.example.ui.components.AddTurbinesSheet
import com.example.ui.components.EditBladeRepairSheet
import com.example.ui.components.CircularProgressGauge
import com.example.ui.components.CollaboratorsSheet
import com.example.ui.components.HoistEmailReportSheet
import com.example.ui.components.HoistVoiceNotesSection
import com.example.ui.components.LinearProgressBar
import com.example.ui.components.ManualDatePickerDialog
import com.example.ui.components.ProjectTypeBadge
import com.example.ui.components.rememberVoiceNoteAudioController
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.FileProvider
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.TableView
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.ui.platform.LocalContext
import com.example.export.RepairProgressExcelExporter
import com.example.model.normalizeStageWorkDays
import com.example.model.resolvedRepairDateCalibratedPercent
import com.example.model.resolvedRepairReportedPercent
import com.example.ui.components.RepairPreWorkAndCalibrationDialog
import com.example.ui.components.RepairProgressExcelDialog
import com.example.ui.components.RepairStageScheduleDialog
import java.io.File
import java.util.Locale
import com.example.ui.theme.CompleteGreenDark
import com.example.ui.theme.CompleteGreenLight
import com.example.ui.theme.ErrorRedDark
import com.example.ui.theme.ErrorRedLight
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.SafetyAmber
import com.example.ui.theme.SafetyAmberDark

private data class ManualHoistDateTarget(
  val task: ProjectTask,
  val isSecondPart: Boolean,
)

private data class CertificationPromptState(
  val task: ProjectTask,
  val secondPartDate: String,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProjectDetailScreen(
  viewModel: ProjectDetailViewModel,
  currentUserId: String,
  currentUserEmail: String,
  onNavigateBack: () -> Unit,
  onOpenProjectAttendance: (String) -> Unit,
  effectiveRoleOverride: CollaboratorRole? = null,
  isPlatinumOverride: Boolean? = null,
  effectiveAdminTierOverride: AdminTier? = null,
) {
  val detailState by viewModel.detailState.collectAsStateWithLifecycle()
  val searchQuery by viewModel.searchQuery.collectAsStateWithLifecycle()
  val statusFilter by viewModel.statusFilter.collectAsStateWithLifecycle()
  val hideCertified by viewModel.hideCertified.collectAsStateWithLifecycle()
  val sortBySecondDateDesc by viewModel.sortBySecondDateDesc.collectAsStateWithLifecycle()
  val collapsedTaskIds by viewModel.collapsedTaskIds.collectAsStateWithLifecycle()
  val expandedCleaningTaskIds by viewModel.expandedCleaningTaskIds.collectAsStateWithLifecycle()
  val hoistReportDefaults by viewModel.hoistReportDefaults.collectAsStateWithLifecycle()
  val savedReportProcedures by viewModel.savedReportProcedures.collectAsStateWithLifecycle()
  val workerProfiles by viewModel.workerProfilesState.collectAsStateWithLifecycle()
  val voiceNotesByTaskId by viewModel.voiceNotesByTaskId.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
  val isSaving by viewModel.isSaving.collectAsStateWithLifecycle()

  val context = LocalContext.current
  val haptic = LocalHapticFeedback.current
  val listState = rememberLazyListState()
  val snackbarHostState = remember { SnackbarHostState() }
  val coroutineScope = rememberCoroutineScope()
  var lastFilterToggleMs by remember { mutableLongStateOf(0L) }
  var showAddSheet by remember { mutableStateOf(false) }
  var showCollaboratorsSheet by remember { mutableStateOf(false) }
  var showHoistEmailSheet by remember { mutableStateOf(false) }
  var showRepairExcelDialog by remember { mutableStateOf(false) }
  var exportedRepairExcelFile by remember { mutableStateOf<File?>(null) }
  var taskToTrash by remember { mutableStateOf<ProjectTask?>(null) }
  var taskToEditDetails by remember { mutableStateOf<ProjectTask?>(null) }
  var stageToDelete by remember { mutableStateOf<Pair<ProjectTask, TaskStage>?>(null) }
  var repairStageScheduleTarget by remember { mutableStateOf<Pair<ProjectTask, TaskStage>?>(null) }
  var repairPreWorkCalibrationTarget by remember { mutableStateOf<ProjectTask?>(null) }
  var taskForNewStage by remember { mutableStateOf<ProjectTask?>(null) }
  var taskForObservation by remember { mutableStateOf<ProjectTask?>(null) }
  var manualDateTarget by remember { mutableStateOf<ManualHoistDateTarget?>(null) }
  var certificationPrompt by remember { mutableStateOf<CertificationPromptState?>(null) }
  var voiceNotePendingDelete by remember { mutableStateOf<Pair<ProjectTask, TaskVoiceNote>?>(null) }

  val saveRepairExcelLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument(RepairProgressExcelExporter.XLSX_MIME_TYPE),
  ) { destUri ->
    val srcFile = exportedRepairExcelFile ?: return@rememberLauncherForActivityResult
    if (destUri != null) {
      runCatching {
        context.contentResolver.openOutputStream(destUri)?.use { out ->
          srcFile.inputStream().use { input -> input.copyTo(out) }
        } ?: error("No se pudo abrir la ubicación elegida")
      }.onSuccess {
        Toast.makeText(context, "Excel guardado correctamente", Toast.LENGTH_SHORT).show()
      }.onFailure { err ->
        Toast.makeText(context, err.localizedMessage ?: "No se pudo guardar el Excel", Toast.LENGTH_SHORT).show()
      }
    }
  }

  val voiceController = rememberVoiceNoteAudioController(
    onSaveRecordedNote = { task, mime, base64, durationMs ->
      viewModel.addTaskVoiceNote(task, mime, base64, durationMs)
    },
    onFeedback = { message ->
      viewModel.notifyVoiceNoteFeedback(message)
    },
  )

  LaunchedEffect(feedback) {
    val msg = feedback ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearFeedback()
  }

  val loadedBundle = (detailState as? UiState.Success)?.data
  val project = loadedBundle?.project
  val tasks = loadedBundle?.tasks ?: emptyList()
  val effectiveRole = effectiveRoleOverride
    ?: project?.roleFor(currentUserEmail, currentUserId)
    ?: CollaboratorRole.VIEWER
  val canEdit = if (effectiveRoleOverride != null) effectiveRole.canEditContent else loadedBundle?.canEdit == true
  val isAdmin = if (effectiveRoleOverride != null) effectiveRole.isAdminRole else loadedBundle?.isAdmin == true
  val isSupervisor = effectiveRole == CollaboratorRole.SUPERVISOR
  val isPlatinum = isPlatinumOverride ?: (project?.adminTierForEmail(currentUserEmail) == AdminTier.PLATINUM)
  val effectiveTier = effectiveAdminTierOverride
    ?: project?.adminTierForEmail(currentUserEmail)
    ?: AdminTier.NORMAL
  val canManageRepairDates = project?.resolvedType == ProjectType.REPARACION &&
    isAdmin &&
    effectiveTier != AdminTier.CORPORATE

  LaunchedEffect(project, tasks) {
    if (project != null) {
      viewModel.syncSummaryIfNeeded(project, tasks)
    }
  }

  val filteredTasks by remember(tasks, searchQuery, statusFilter, hideCertified, sortBySecondDateDesc, project) {
    derivedStateOf {
      val isHoist = project?.resolvedType == ProjectType.POLIPASTO
      val filtered = tasks.filter { task ->
        val matchesQuery = searchQuery.isBlank() ||
          task.title.contains(searchQuery, ignoreCase = true) ||
          task.subtitle.contains(searchQuery, ignoreCase = true) ||
          task.observation.contains(searchQuery, ignoreCase = true)
        val matchesFilter = when (statusFilter) {
          TaskFilter.ALL -> true
          TaskFilter.PENDING -> task.progressPercent == 0L
          TaskFilter.IN_PROGRESS -> if (isHoist) {
            !task.isHoistCompleted && task.progressPercent in 1L..99L
          } else {
            task.progressPercent in 1L..99L
          }
          TaskFilter.COMPLETED -> if (isHoist) task.isHoistCompleted else task.progressPercent >= 100L
        }
        val matchesHidden = !(isHoist && hideCertified && task.isHoistCompleted)
        matchesQuery && matchesFilter && matchesHidden
      }
      if (isHoist && sortBySecondDateDesc) {
        sortHoistTasksBySecondDateDesc(filtered)
      } else {
        filtered
      }
    }
  }

  Scaffold(
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier
              .size(48.dp)
              .testTag("back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Volver al resumen",
            )
          }
        },
        title = {
          Column {
            Text(
              text = project?.name ?: "Proyecto",
              style = MaterialTheme.typography.titleLarge,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            if (project != null) {
              Text(
                text = project.resolvedType.title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
              )
            }
          }
        },
        actions = {
          if (project != null) {
            IconButton(
              onClick = { onOpenProjectAttendance(project.id) },
              modifier = Modifier
                .size(48.dp)
                .testTag("detail_attendance_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.EventAvailable,
                contentDescription = "Asistencia de este proyecto",
              )
            }
            IconButton(
              onClick = { showCollaboratorsSheet = true },
              modifier = Modifier
                .size(48.dp)
                .testTag("detail_collaborators_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Group,
                contentDescription = "Equipo y permisos",
              )
            }
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
    floatingActionButton = {
      if (project != null && isPlatinum && !project.deleted) {
        val fabLabel = when (project.resolvedType) {
          ProjectType.POLIPASTO -> "Agregar Turbinas"
          ProjectType.REPARACION -> "Agregar Pala"
          ProjectType.LIMPIEZA -> "Agregar Turbinas"
        }
        ExtendedFloatingActionButton(
          onClick = { showAddSheet = true },
          icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
          text = { Text(fabLabel) },
          containerColor = MaterialTheme.colorScheme.primary,
          contentColor = MaterialTheme.colorScheme.onPrimary,
          modifier = Modifier.testTag("add_task_fab"),
        )
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      when (val state = detailState) {
        is UiState.Loading -> {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
          }
        }
        is UiState.Error -> {
          Box(
            modifier = Modifier
              .fillMaxSize()
              .padding(24.dp),
            contentAlignment = Alignment.Center,
          ) {
            Card(
              colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
            ) {
              Text(
                text = state.message,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(20.dp),
              )
            }
          }
        }
        is UiState.Success -> {
          if (project == null || project.deleted) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
              Text(
                text = if (project?.deleted == true) {
                  "Este proyecto está en la papelera."
                } else {
                  "Este proyecto ya no existe."
                }
              )
            }
          } else {
            val type = project.resolvedType
            val visual = projectTypeVisual(type)

            LazyColumn(
              state = listState,
              modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
              contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 8.dp,
                bottom = 96.dp,
              ),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              item {
                ProjectProgressHeaderCard(
                  project = project,
                  tasks = tasks,
                  accentColor = visual.accent,
                  onComposeReportEmail = { showHoistEmailSheet = true },
                  onOpenRepairExcel = {
                    exportedRepairExcelFile = null
                    showRepairExcelDialog = true
                  },
                )
              }

              if (!canEdit || isSupervisor || !isAdmin || !isPlatinum) {
                item {
                  val (pillLabel, pillContainer, pillContent) = when {
                    !canEdit -> Triple(
                      "Invitado · Solo lectura",
                      MaterialTheme.colorScheme.surfaceVariant,
                      MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    isSupervisor -> Triple(
                      "Supervisor · Aprueba ingresos",
                      MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                      MaterialTheme.colorScheme.onTertiaryContainer,
                    )
                    !isAdmin -> Triple(
                      "Técnico · Marca avances",
                      MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                      MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                    else -> Triple(
                      "Admin Gold · Sin crear/borrar",
                      MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                      MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                  }
                  Surface(
                    color = pillContainer,
                    shape = RoundedCornerShape(999.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                  ) {
                    Row(
                      modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                      verticalAlignment = Alignment.CenterVertically,
                      horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = pillContent,
                        modifier = Modifier.size(14.dp),
                      )
                      Text(
                        text = pillLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = pillContent,
                      )
                    }
                  }
                }
              }

              if (tasks.isNotEmpty()) {
                item {
                  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                      value = searchQuery,
                      onValueChange = { viewModel.setSearchQuery(it) },
                      placeholder = {
                        Text(
                          if (type == ProjectType.REPARACION) {
                            "Buscar turbina o pala..."
                          } else {
                            "Buscar turbina (ej. WTG A02)..."
                          }
                        )
                      },
                      leadingIcon = {
                        Icon(Icons.Rounded.Search, contentDescription = null)
                      },
                      trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                          IconButton(onClick = { viewModel.setSearchQuery("") }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Limpiar búsqueda")
                          }
                        }
                      },
                      singleLine = true,
                      shape = RoundedCornerShape(14.dp),
                      modifier = Modifier
                        .fillMaxWidth()
                        .testTag("search_tasks_input"),
                    )

                    Row(
                      modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                      horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                      TaskFilter.entries.forEach { filter ->
                        val count = when (filter) {
                          TaskFilter.ALL -> tasks.size
                          TaskFilter.PENDING -> tasks.count { it.progressPercent == 0L }
                          TaskFilter.IN_PROGRESS -> if (type == ProjectType.POLIPASTO) {
                            tasks.count { !it.isHoistCompleted && it.progressPercent in 1L..99L }
                          } else {
                            tasks.count { it.progressPercent in 1L..99L }
                          }
                          TaskFilter.COMPLETED -> if (type == ProjectType.POLIPASTO) {
                            tasks.count { it.isHoistCompleted }
                          } else {
                            tasks.count { it.progressPercent >= 100L }
                          }
                        }
                        val labelText = if (filter == TaskFilter.COMPLETED && type == ProjectType.POLIPASTO) {
                          "Completadas"
                        } else if (filter == TaskFilter.IN_PROGRESS && type == ProjectType.POLIPASTO) {
                          "50%"
                        } else {
                          filter.label
                        }
                        FilterChip(
                          selected = statusFilter == filter,
                          onClick = { viewModel.setStatusFilter(filter) },
                          label = { Text("$labelText ($count)") },
                        )
                      }

                      if (type == ProjectType.POLIPASTO) {
                        val completedHoistCount = tasks.count { it.isHoistCompleted }
                        val sortRotation by animateFloatAsState(
                          targetValue = if (sortBySecondDateDesc) 180f else 0f,
                          animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                          label = "sort_hoist_icon_rotation",
                        )
                        val hideScale by animateFloatAsState(
                          targetValue = if (hideCertified) 1.03f else 1f,
                          animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioMediumBouncy),
                          label = "hide_certified_scale",
                        )
                        val sortScale by animateFloatAsState(
                          targetValue = if (sortBySecondDateDesc) 1.03f else 1f,
                          animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioMediumBouncy),
                          label = "sort_hoist_scale",
                        )
                        FilterChip(
                          selected = hideCertified,
                          onClick = {
                            val nowMs = android.os.SystemClock.elapsedRealtime()
                            if (nowMs - lastFilterToggleMs < 220L) return@FilterChip
                            lastFilterToggleMs = nowMs
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val nextHide = !hideCertified
                            viewModel.toggleHideCertified()
                            coroutineScope.launch {
                              snackbarHostState.currentSnackbarData?.dismiss()
                              snackbarHostState.showSnackbar(
                                if (nextHide) {
                                  "Ocultando $completedHoistCount completadas"
                                } else {
                                  "Mostrando todas ($completedHoistCount completadas)"
                                }
                              )
                            }
                          },
                          leadingIcon = {
                            AnimatedContent(
                              targetState = hideCertified,
                              transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
                              label = "hide_certified_icon",
                            ) { hidden ->
                              Icon(
                                imageVector = if (hidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                              )
                            }
                          },
                          label = {
                            Text(
                              if (hideCertified) {
                                "Ocultas ($completedHoistCount)"
                              } else {
                                "Ocultar comp. ($completedHoistCount)"
                              }
                            )
                          },
                          modifier = Modifier
                            .graphicsLayer {
                              scaleX = hideScale
                              scaleY = hideScale
                            }
                            .testTag("toggle_hide_certified_button"),
                        )

                        FilterChip(
                          selected = sortBySecondDateDesc,
                          onClick = {
                            val nowMs = android.os.SystemClock.elapsedRealtime()
                            if (nowMs - lastFilterToggleMs < 220L) return@FilterChip
                            lastFilterToggleMs = nowMs
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val nextSort = !sortBySecondDateDesc
                            viewModel.toggleSortBySecondDateDesc()
                            coroutineScope.launch {
                              listState.animateScrollToItem(1)
                              snackbarHostState.currentSnackbarData?.dismiss()
                              snackbarHostState.showSnackbar(
                                if (nextSort) {
                                  "Ordenado por 2ª fecha más reciente"
                                } else {
                                  "Orden original restaurado"
                                }
                              )
                            }
                          },
                          leadingIcon = {
                            Icon(
                              imageVector = Icons.Rounded.SwapVert,
                              contentDescription = null,
                              modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer { rotationZ = sortRotation },
                            )
                          },
                          label = {
                            Text(
                              if (sortBySecondDateDesc) {
                                "2ª fecha ↓"
                              } else {
                                "Ordenar 2ª fecha"
                              }
                            )
                          },
                          modifier = Modifier
                            .graphicsLayer {
                              scaleX = sortScale
                              scaleY = sortScale
                            }
                            .testTag("sort_hoist_second_date_chip"),
                        )
                      }
                    }

                    val hasActiveFilters = statusFilter != TaskFilter.ALL ||
                      searchQuery.isNotBlank() ||
                      (type == ProjectType.POLIPASTO && (hideCertified || sortBySecondDateDesc))
                    AnimatedVisibility(
                      visible = hasActiveFilters,
                      enter = fadeIn(tween(180)) + expandVertically(tween(200)),
                      exit = fadeOut(tween(150)) + shrinkVertically(tween(180)),
                    ) {
                      val activeParts = buildList {
                        if (type == ProjectType.POLIPASTO && sortBySecondDateDesc) add("2ª fecha más reciente")
                        if (type == ProjectType.POLIPASTO && hideCertified) add("Sin completadas")
                        if (statusFilter != TaskFilter.ALL) add(statusFilter.label)
                        if (searchQuery.isNotBlank()) add("\"${searchQuery.trim()}\"")
                      }
                      Surface(
                        color = visual.container.copy(alpha = 0.65f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, visual.accent.copy(alpha = 0.35f)),
                        modifier = Modifier
                          .fillMaxWidth()
                          .testTag("active_task_filters_banner"),
                      ) {
                        Row(
                          modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                          Column(modifier = Modifier.weight(1f)) {
                            Text(
                              text = "Mostrando ${filteredTasks.size} de ${tasks.size}",
                              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                              color = visual.accent,
                            )
                            if (activeParts.isNotEmpty()) {
                              Text(
                                text = activeParts.joinToString(" · "),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                              )
                            }
                          }
                          TextButton(
                            onClick = {
                              haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                              viewModel.setSearchQuery("")
                              viewModel.setStatusFilter(TaskFilter.ALL)
                              if (type == ProjectType.POLIPASTO) {
                                if (hideCertified) viewModel.toggleHideCertified()
                                if (sortBySecondDateDesc) viewModel.toggleSortBySecondDateDesc()
                              }
                            },
                            modifier = Modifier.testTag("clear_task_filters_button"),
                          ) {
                            Text("Limpiar")
                          }
                        }
                      }
                    }
                  }
                }
              }

              if (filteredTasks.isEmpty()) {
                item {
                  EmptyTasksCard(
                    type = type,
                    hasAnyTasks = tasks.isNotEmpty(),
                    canCreate = isPlatinum,
                    onAddClick = { showAddSheet = true },
                  )
                }
              } else {
                items(filteredTasks, key = { it.id }) { task ->
                  Box(
                    modifier = Modifier.animateItem(
                      fadeInSpec = tween(220),
                      fadeOutSpec = tween(180),
                      placementSpec = spring<IntOffset>(
                        stiffness = Spring.StiffnessMediumLow,
                        dampingRatio = Spring.DampingRatioNoBouncy,
                      ),
                    ),
                  ) {
                    when (type) {
                      ProjectType.POLIPASTO -> {
                        HoistTaskCard(
                          task = task,
                          accentColor = visual.accent,
                          canEdit = canEdit,
                          canDelete = isPlatinum,
                          voiceNotes = voiceNotesByTaskId[task.id].orEmpty(),
                          currentUserEmail = currentUserEmail,
                          canModerateVoiceNotes = isAdmin || isSupervisor,
                          playingVoiceNoteId = voiceController.playingNoteId,
                          isRecordingVoice = voiceController.recordingTask?.id == task.id,
                          recordingVoiceElapsedSec = voiceController.recordingElapsedSec,
                          isSavingVoice = isSaving,
                          onToggleFirstPart = { viewModel.toggleOrSetFirstPartDate(task) },
                          onLongPressFirstPart = {
                            manualDateTarget = ManualHoistDateTarget(task, isSecondPart = false)
                          },
                          onTapSecondPart = {
                            if (task.secondPartDate.isBlank()) {
                              certificationPrompt = CertificationPromptState(task, viewModel.todayFormatted())
                            } else {
                              viewModel.clearSecondPartDate(task)
                            }
                          },
                          onLongPressSecondPart = {
                            manualDateTarget = ManualHoistDateTarget(task, isSecondPart = true)
                          },
                          onTapStatusBadge = {
                            if (canEdit && task.secondPartDate.isNotBlank()) {
                              certificationPrompt = CertificationPromptState(task, task.secondPartDate)
                            }
                          },
                          onEditObservation = { taskForObservation = task },
                          onToggleRecordVoice = { voiceController.onRecordRequested(task) },
                          onCancelRecordVoice = { voiceController.cancelRecording() },
                          onTogglePlayVoiceNote = { note -> voiceController.togglePlay(note) },
                          onRequestDeleteVoiceNote = { note -> voiceNotePendingDelete = task to note },
                          onMoveToTrash = {
                            taskToTrash = task
                          },
                        )
                      }
                      ProjectType.REPARACION, ProjectType.LIMPIEZA -> {
                        ChecklistTaskCard(
                          task = task,
                          projectType = type,
                          accentColor = visual.accent,
                          canEdit = canEdit,
                          canManageStructure = isPlatinum,
                          canManageRepairDates = canManageRepairDates,
                          isExpanded = if (type == ProjectType.LIMPIEZA) {
                            task.id in expandedCleaningTaskIds
                          } else {
                            task.id !in collapsedTaskIds
                          },
                          onToggleExpand = { viewModel.toggleTaskExpanded(task.id) },
                          onToggleStage = { stageId -> viewModel.toggleStage(task, stageId) },
                          onOpenStageCalendar = { stage -> repairStageScheduleTarget = task to stage },
                          onOpenPreRepairCalibration = { repairPreWorkCalibrationTarget = task },
                          onAddStageClick = { taskForNewStage = task },
                          onRemoveStage = { stage ->
                            stageToDelete = task to stage
                          },
                          onEditObservation = { taskForObservation = task },
                          onEditBladeDetails = { taskToEditDetails = task },
                          onMoveToTrash = {
                            taskToTrash = task
                          },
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
  }

  // Manual Date Picker for Polipasto 1st / 2nd part (on long press)
  manualDateTarget?.let { target ->
    ManualDatePickerDialog(
      title = if (target.isSecondPart) {
        "Fecha manual 2ª parte · ${target.task.title}"
      } else {
        "Fecha manual 1ª parte · ${target.task.title}"
      },
      initialDateDdMmYyyy = if (target.isSecondPart) target.task.secondPartDate else target.task.firstPartDate,
      onDismiss = { manualDateTarget = null },
      onConfirmDdMmYyyy = { pickedDate ->
        manualDateTarget = null
        if (target.isSecondPart) {
          certificationPrompt = CertificationPromptState(target.task, pickedDate)
        } else {
          viewModel.toggleOrSetFirstPartDate(target.task, manualDate = pickedDate)
        }
      },
    )
  }

  // Certification Outcome Prompt (after marking 2nd part date)
  certificationPrompt?.let { prompt ->
    CertificationOutcomeDialog(
      task = prompt.task,
      secondPartDate = prompt.secondPartDate,
      onDismiss = { certificationPrompt = null },
      onSelectResult = { resultCode ->
        viewModel.applySecondPartWithResult(
          task = prompt.task,
          secondPartDate = prompt.secondPartDate,
          hoistResult = resultCode,
        )
        certificationPrompt = null
      },
    )
  }

  if (showCollaboratorsSheet && project != null) {
    CollaboratorsSheet(
      project = project,
      currentUserId = currentUserId,
      currentUserEmail = currentUserEmail,
      isSaving = isSaving,
      workerProfiles = workerProfiles,
      canManageTeam = isAdmin,
      onDismiss = { showCollaboratorsSheet = false },
      onInvite = { email, role, tier ->
        viewModel.inviteCollaborator(project, email, role, adminTier = tier)
      },
      onChangeRole = { email, role, tier ->
        viewModel.setCollaboratorRole(project, email, role, adminTier = tier)
      },
      onRemoveMember = { email ->
        viewModel.removeCollaborator(project, email)
      },
      onToggleAttendanceExempt = { email, exempt ->
        viewModel.setCollaboratorAttendanceExempt(project, email, exempt)
      },
    )
  }

  if (showAddSheet && project != null && isPlatinum) {
    when (project.resolvedType) {
      ProjectType.POLIPASTO, ProjectType.LIMPIEZA -> {
        AddTurbinesSheet(
          projectType = project.resolvedType,
          isSaving = isSaving,
          onDismiss = { showAddSheet = false },
          onAddRange = { prefix, start, end, digits, parts ->
            viewModel.addTurbineRange(prefix, start, end, digits, parts, isPlatinumOverride = isPlatinum)
            showAddSheet = false
          },
          onAddManual = { titles, parts ->
            viewModel.addNamedTasks(titles, stageNames = parts, isPlatinumOverride = isPlatinum)
            showAddSheet = false
          },
        )
      }
      ProjectType.REPARACION -> {
        AddBladeRepairSheet(
          isSaving = isSaving,
          onDismiss = { showAddSheet = false },
          onAddBlade = { title, subtitle, stages ->
            viewModel.addNamedTasks(listOf(title), subtitle = subtitle, stageNames = stages, isPlatinumOverride = isPlatinum)
            showAddSheet = false
          },
        )
      }
    }
  }

  taskForNewStage?.let { targetTask ->
    val isCleaning = project?.resolvedType == ProjectType.LIMPIEZA
    AddCustomStageDialog(
      title = if (isCleaning) "Agregar parte a limpiar" else "Agregar etapa de reparación",
      label = if (isCleaning) "Nombre de la parte" else "Nombre de la etapa",
      placeholder = if (isCleaning) "Ej. Escalera, Techo de nacelle" else "Ej. Sellado, Gelcoat",
      onDismiss = { taskForNewStage = null },
      onConfirm = { stageName ->
        viewModel.addStageToTask(targetTask, stageName, isPlatinumOverride = isPlatinum)
        taskForNewStage = null
      },
    )
  }

  taskForObservation?.let { targetTask ->
    EditObservationDialog(
      taskTitle = targetTask.title,
      initialObservation = targetTask.observation,
      onDismiss = { taskForObservation = null },
      onSave = { obs ->
        viewModel.updateHoistObservation(targetTask.id, obs)
        taskForObservation = null
      },
    )
  }

  taskToEditDetails?.let { targetTask ->
    EditBladeRepairSheet(
      task = targetTask,
      isSaving = isSaving,
      onDismiss = { taskToEditDetails = null },
      onSaveBlade = { newTitle, newSubtitle, newSortOrder, newObservation, newStages ->
        viewModel.updateRepairBladeDetails(
          task = targetTask,
          title = newTitle,
          subtitle = newSubtitle,
          sortOrder = newSortOrder,
          observation = newObservation,
          stages = newStages,
          isPlatinumOverride = isPlatinum,
        )
        taskToEditDetails = null
      },
    )
  }

  repairStageScheduleTarget?.let { (targetTask, targetStage) ->
    RepairStageScheduleDialog(
      task = targetTask,
      stage = targetStage,
      onDismiss = { repairStageScheduleTarget = null },
      onSave = { completed, completedDate, plannedDate, workDays, stageCalibratedPercent ->
        viewModel.updateRepairStageSchedule(
          task = targetTask,
          stageId = targetStage.stageId,
          completed = completed,
          completedDate = completedDate,
          plannedDate = plannedDate,
          workDays = workDays,
          stageCalibratedPercent = stageCalibratedPercent,
          isGoldOrPlatinumOverride = canManageRepairDates,
        )
        repairStageScheduleTarget = null
      },
    )
  }

  repairPreWorkCalibrationTarget?.let { targetTask ->
    RepairPreWorkAndCalibrationDialog(
      task = targetTask,
      onDismiss = { repairPreWorkCalibrationTarget = null },
      onSave = { preRepairWorkDays, calibratedProgressPercent ->
        viewModel.updateRepairPreWorkAndCalibration(
          task = targetTask,
          preRepairWorkDays = preRepairWorkDays,
          calibratedProgressPercent = calibratedProgressPercent,
          isGoldOrPlatinumOverride = canManageRepairDates,
        )
        repairPreWorkCalibrationTarget = null
      },
    )
  }

  if (showRepairExcelDialog && project != null && project.resolvedType == ProjectType.REPARACION) {
    RepairProgressExcelDialog(
      project = project,
      tasks = tasks,
      generatedFile = exportedRepairExcelFile,
      onDismiss = { showRepairExcelDialog = false },
      onGenerate = { includeFuture, includeNextSteps, includeGanttSheet, includeCalendarSheet, includePreRepair, includeObservations ->
        runCatching {
          RepairProgressExcelExporter.writeWorkbookToCache(
            context = context,
            project = project,
            tasks = tasks,
            includeFutureDates = includeFuture,
            includeNextSteps = includeNextSteps,
            includeGanttSheet = includeGanttSheet,
            includeCalendarSheet = includeCalendarSheet,
            includePreRepair = includePreRepair,
            includeObservations = includeObservations,
          )
        }.onSuccess { file ->
          exportedRepairExcelFile = file
          viewModel.showFeedback("Excel generado: ${file.name}")
        }.onFailure { err ->
          Toast.makeText(
            context,
            err.localizedMessage ?: "No se pudo generar el Excel de avance",
            Toast.LENGTH_SHORT,
          ).show()
        }
      },
      onShareFile = { file ->
        runCatching {
          val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
          )
          val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = RepairProgressExcelExporter.XLSX_MIME_TYPE
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
          }
          context.startActivity(Intent.createChooser(shareIntent, "Compartir Excel de avance"))
        }.onFailure {
          Toast.makeText(context, "No se pudo compartir el archivo", Toast.LENGTH_SHORT).show()
        }
      },
      onSaveFileToDevice = { file ->
        saveRepairExcelLauncher.launch(file.name)
      },
    )
  }

  voiceNotePendingDelete?.let { (parentTask, targetNote) ->
    AlertDialog(
      onDismissRequest = { voiceNotePendingDelete = null },
      title = { Text("Eliminar nota de voz") },
      text = { Text("¿Eliminar esta nota de voz de ${parentTask.title}?") },
      confirmButton = {
        Button(
          onClick = {
            if (voiceController.playingNoteId == targetNote.id) {
              voiceController.stopPlayback()
            }
            viewModel.deleteTaskVoiceNote(parentTask.id, targetNote.id)
            voiceNotePendingDelete = null
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
          modifier = Modifier.testTag("confirm_delete_voice_note_btn"),
        ) { Text("Eliminar") }
      },
      dismissButton = {
        TextButton(onClick = { voiceNotePendingDelete = null }) { Text("Cancelar") }
      },
    )
  }

  taskToTrash?.let { task ->
    AlertDialog(
      onDismissRequest = { taskToTrash = null },
      title = { Text("Mover ${task.title} a la papelera") },
      text = {
        Text("Podrás restaurarlo desde la Papelera.")
      },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.moveTaskToTrash(task.id, isPlatinumOverride = isPlatinum)
            taskToTrash = null
          },
        ) {
          Text("Mover a papelera", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { taskToTrash = null }) {
          Text("Cancelar")
        }
      },
    )
  }

  stageToDelete?.let { (targetTask, targetStage) ->
    val isCleaning = project?.resolvedType == ProjectType.LIMPIEZA
    AlertDialog(
      onDismissRequest = { stageToDelete = null },
      title = {
        Text(if (isCleaning) "Eliminar área de limpieza" else "Eliminar etapa de reparación")
      },
      text = {
        Text("¿Seguro que deseas eliminar \"${targetStage.name}\" de ${targetTask.title}?")
      },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.removeStageFromTask(targetTask, targetStage.stageId, isPlatinumOverride = isPlatinum)
            stageToDelete = null
          },
        ) {
          Text("Eliminar", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { stageToDelete = null }) {
          Text("Cancelar")
        }
      },
    )
  }

  if (showHoistEmailSheet && project != null) {
    val reportSummary = computeProjectSummary(tasks, project.resolvedType)
    HoistEmailReportSheet(
      projectType = project.resolvedType,
      projectName = project.name,
      siteName = project.siteName,
      progressPercentText = formatPercent(reportSummary.progressPercent),
      tasks = tasks,
      todayDdMmYyyy = viewModel.todayFormatted(),
      savedDefaults = hoistReportDefaults,
      savedProcedures = savedReportProcedures,
      onSaveDefaults = { manager, recipient, cc ->
        viewModel.saveHoistReportDefaults(manager, recipient, cc, flushImmediately = false)
      },
      onFlushDefaults = { manager, recipient, cc ->
        viewModel.saveHoistReportDefaults(manager, recipient, cc, flushImmediately = true)
      },
      onAddProcedure = { viewModel.addReportProcedure(it) },
      onRemoveProcedure = { viewModel.removeReportProcedure(it) },
      onNotify = { msg ->
        coroutineScope.launch {
          snackbarHostState.showSnackbar(msg)
        }
      },
      onDismiss = { showHoistEmailSheet = false },
    )
  }
}

@Composable
private fun CertificationOutcomeDialog(
  task: ProjectTask,
  secondPartDate: String,
  onDismiss: () -> Unit,
  onSelectResult: (String) -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val certifiedColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val failedColor = if (isDark) ErrorRedDark else ErrorRedLight

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Resultado · ${task.title}") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "Fecha 2ª parte: $secondPartDate",
          style = MonoMetricStyle.copy(fontSize = 14.sp),
        )
        if (task.firstPartDate.isBlank()) {
          Text(
            text = "Como la 1ª parte no estaba marcada, se registrará automáticamente con la misma fecha ($secondPartDate).",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        Text(
          text = "¿El polipasto aprobó la certificación?",
          style = MaterialTheme.typography.bodyMedium,
        )
        Button(
          onClick = { onSelectResult(ProjectTask.HOIST_RESULT_CERTIFIED) },
          colors = ButtonDefaults.buttonColors(containerColor = certifiedColor),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("hoist_result_certified_button"),
        ) {
          Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Certificado")
        }
        OutlinedButton(
          onClick = { onSelectResult(ProjectTask.HOIST_RESULT_FAILED) },
          border = BorderStroke(1.5.dp, failedColor),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("hoist_result_not_certified_button"),
        ) {
          Icon(
            Icons.Rounded.Cancel,
            contentDescription = null,
            tint = failedColor,
            modifier = Modifier.size(18.dp),
          )
          Spacer(modifier = Modifier.width(8.dp))
          Text("No certificado", color = failedColor)
        }
      }
    },
    confirmButton = {},
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )
}

@Composable
private fun ProjectProgressHeaderCard(
  project: Project,
  tasks: List<ProjectTask>,
  accentColor: Color,
  onComposeReportEmail: () -> Unit,
  onOpenRepairExcel: () -> Unit = {},
) {
  val type = project.resolvedType
  val summary = computeProjectSummary(tasks, type)
  val isDark = LocalIsDarkTheme.current
  val completeColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val headerColor = if (summary.totalTasks > 0 && summary.progressPercent >= 99.9) {
    completeColor
  } else {
    accentColor
  }

  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier.padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          ProjectTypeBadge(type = type)
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Text(
              text = formatPercent(summary.progressPercent),
              style = MonoMetricStyle.copy(
                fontSize = 36.sp,
                color = MaterialTheme.colorScheme.onSurface,
              ),
              modifier = Modifier.testTag("project_progress_percent"),
            )
            androidx.compose.material3.FilledTonalIconButton(
              onClick = onComposeReportEmail,
              modifier = Modifier
                .size(48.dp)
                .testTag("compose_hoist_email_button"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Email,
                contentDescription = "Redactar correo automático de avance",
              )
            }
            if (type == ProjectType.REPARACION) {
              androidx.compose.material3.FilledTonalIconButton(
                onClick = onOpenRepairExcel,
                modifier = Modifier
                  .size(48.dp)
                  .testTag("open_repair_excel_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.TableView,
                  contentDescription = "Exportar Excel de avance de reparación",
                )
              }
            }
          }
          val detailText = when (type) {
            ProjectType.POLIPASTO -> {
              val certCount = tasks.count { it.isHoistCertified }
              val failedCount = tasks.count { it.isHoistFailed }
              val halfCount = tasks.count { !it.isHoistCertified && !it.isHoistFailed && it.progressPercent in 1L..99L }
              val pendingCount = tasks.count { it.progressPercent == 0L }
              buildString {
                append("$certCount cert.")
                if (failedCount > 0) append(" · $failedCount no cert.")
                append(" · $halfCount al 50% · $pendingCount pend.")
              }
            }
            ProjectType.REPARACION -> {
              val unitPlural = if (summary.totalTasks == 1L) type.unitSingular else type.unitPlural
              "${summary.completedSteps}/${summary.totalSteps} etapas globales · ${summary.totalTasks} $unitPlural"
            }
            ProjectType.LIMPIEZA -> {
              val unitPlural = if (summary.totalTasks == 1L) type.unitSingular else type.unitPlural
              "${summary.completedSteps}/${summary.totalSteps} partes globales · ${summary.totalTasks} $unitPlural"
            }
          }
          Text(
            text = detailText,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }

        CircularProgressGauge(
          percent = summary.progressPercent,
          accentColor = headerColor,
          size = 82.dp,
          strokeWidth = 8.dp,
        )
      }

      LinearProgressBar(
        percent = summary.progressPercent,
        accentColor = headerColor,
        height = 10.dp,
      )
    }
  }
}

@Composable
private fun HoistTaskCard(
  task: ProjectTask,
  accentColor: Color,
  canEdit: Boolean,
  canDelete: Boolean,
  voiceNotes: List<TaskVoiceNote>,
  currentUserEmail: String,
  canModerateVoiceNotes: Boolean,
  playingVoiceNoteId: String?,
  isRecordingVoice: Boolean,
  recordingVoiceElapsedSec: Long,
  isSavingVoice: Boolean,
  onToggleFirstPart: () -> Unit,
  onLongPressFirstPart: () -> Unit,
  onTapSecondPart: () -> Unit,
  onLongPressSecondPart: () -> Unit,
  onTapStatusBadge: () -> Unit,
  onEditObservation: () -> Unit,
  onToggleRecordVoice: () -> Unit,
  onCancelRecordVoice: () -> Unit,
  onTogglePlayVoiceNote: (TaskVoiceNote) -> Unit,
  onRequestDeleteVoiceNote: (TaskVoiceNote) -> Unit,
  onMoveToTrash: () -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val completeColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val partialColor = if (isDark) SafetyAmberDark else SafetyAmber
  val failedColor = if (isDark) ErrorRedDark else ErrorRedLight
  val firstMarked = task.firstPartDate.isNotBlank()
  val secondMarked = task.secondPartDate.isNotBlank()
  val statusLabel = task.hoistStatusLabel

  val targetStatusColor = when {
    task.isHoistFailed -> failedColor
    task.isHoistCertified -> completeColor
    firstMarked || task.progressPercent >= 50L -> partialColor
    else -> MaterialTheme.colorScheme.onSurfaceVariant
  }
  val targetStatusBg = when {
    task.isHoistFailed -> failedColor.copy(alpha = 0.16f)
    task.isHoistCertified -> completeColor.copy(alpha = 0.16f)
    firstMarked || task.progressPercent >= 50L -> partialColor.copy(alpha = 0.16f)
    else -> MaterialTheme.colorScheme.surfaceVariant
  }
  val statusColor by animateColorAsState(targetValue = targetStatusColor, animationSpec = tween(220), label = "hoist_status_fg")
  val statusBg by animateColorAsState(targetValue = targetStatusBg, animationSpec = tween(220), label = "hoist_status_bg")

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("hoist_task_${task.id}"),
    shape = RoundedCornerShape(16.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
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
          Text(
            text = task.title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          Surface(
            color = statusBg,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier
              .then(if (canEdit && secondMarked) Modifier.clickable(onClick = onTapStatusBadge) else Modifier)
              .testTag("hoist_status_${task.id}"),
          ) {
            AnimatedContent(
              targetState = statusLabel,
              transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
              label = "hoist_status_label",
            ) { label ->
              Text(
                text = label,
                style = MonoMetricStyle.copy(
                  fontSize = 12.sp,
                  color = statusColor,
                ),
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
              )
            }
          }
        }

        if (canDelete) {
          IconButton(
            onClick = onMoveToTrash,
            modifier = Modifier.size(48.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.DeleteOutline,
              contentDescription = "Mover ${task.title} a papelera",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        HoistDateMarkButton(
          partLabel = "Fecha 1ª parte",
          dateText = task.firstPartDate,
          hintWhenUnmarked = "Marcar (50%)",
          activeColor = accentColor,
          enabled = canEdit,
          onClick = onToggleFirstPart,
          onLongClick = onLongPressFirstPart,
          modifier = Modifier
            .weight(1f)
            .testTag("hoist_first_part_${task.id}"),
        )
        HoistDateMarkButton(
          partLabel = "Fecha 2ª parte",
          dateText = task.secondPartDate,
          hintWhenUnmarked = "Marcar 2ª parte",
          activeColor = if (task.isHoistFailed) failedColor else completeColor,
          enabled = canEdit,
          onClick = onTapSecondPart,
          onLongClick = onLongPressSecondPart,
          modifier = Modifier
            .weight(1f)
            .testTag("hoist_second_part_${task.id}"),
        )
      }

      Surface(
        modifier = Modifier
          .fillMaxWidth()
          .then(if (canEdit) Modifier.clickable(onClick = onEditObservation) else Modifier)
          .testTag("hoist_obs_${task.id}"),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
        shape = RoundedCornerShape(8.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.EditNote,
            contentDescription = "Observación opcional",
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = if (task.observation.isBlank()) {
              if (canEdit) "Observación (opcional)..." else "Sin observación"
            } else {
              task.observation
            },
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
            color = if (task.observation.isBlank()) {
              MaterialTheme.colorScheme.onSurfaceVariant
            } else {
              MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
          )
        }
      }

      HoistVoiceNotesSection(
        task = task,
        voiceNotes = voiceNotes,
        canEdit = canEdit,
        currentUserEmail = currentUserEmail,
        canModerateNotes = canModerateVoiceNotes,
        playingNoteId = playingVoiceNoteId,
        isRecordingThisTask = isRecordingVoice,
        recordingElapsedSec = recordingVoiceElapsedSec,
        isSaving = isSavingVoice,
        accentColor = accentColor,
        onToggleRecord = onToggleRecordVoice,
        onCancelRecord = onCancelRecordVoice,
        onTogglePlay = onTogglePlayVoiceNote,
        onRequestDeleteNote = onRequestDeleteVoiceNote,
      )
    }
  }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HoistDateMarkButton(
  partLabel: String,
  dateText: String,
  hintWhenUnmarked: String,
  activeColor: Color,
  enabled: Boolean,
  onClick: () -> Unit,
  onLongClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isMarked = dateText.isNotBlank()
  val haptic = LocalHapticFeedback.current
  val interactionSource = remember { MutableInteractionSource() }
  val isPressed by interactionSource.collectIsPressedAsState()
  val scale by animateFloatAsState(
    targetValue = if (isPressed && enabled) 0.965f else 1f,
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = Spring.DampingRatioMediumBouncy),
    label = "hoist_mark_btn_scale",
  )
  val animatedBg by animateColorAsState(
    targetValue = if (isMarked) activeColor.copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant,
    animationSpec = tween(200),
    label = "hoist_mark_btn_bg",
  )
  val animatedBorder by animateColorAsState(
    targetValue = if (isMarked) activeColor else MaterialTheme.colorScheme.outlineVariant,
    animationSpec = tween(200),
    label = "hoist_mark_btn_border",
  )
  Surface(
    modifier = modifier
      .graphicsLayer {
        scaleX = scale
        scaleY = scale
      }
      .height(50.dp)
      .combinedClickable(
        interactionSource = interactionSource,
        indication = LocalIndication.current,
        enabled = enabled,
        onClick = {
          haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
          onClick()
        },
        onLongClick = {
          haptic.performHapticFeedback(HapticFeedbackType.LongPress)
          onLongClick()
        },
      ),
    shape = RoundedCornerShape(12.dp),
    color = animatedBg,
    border = BorderStroke(
      width = if (isMarked) 1.5.dp else 1.dp,
      color = animatedBorder,
    ),
  ) {
    Row(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Icon(
        imageVector = if (isMarked) Icons.Rounded.CheckBox else Icons.Rounded.CheckBoxOutlineBlank,
        contentDescription = partLabel,
        tint = if (isMarked) activeColor else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(18.dp),
      )
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = partLabel,
          style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = if (isMarked) dateText else hintWhenUnmarked,
          style = if (isMarked) {
            MonoMetricStyle.copy(fontSize = 12.sp, color = activeColor)
          } else {
            MaterialTheme.typography.labelMedium.copy(
              fontSize = 12.sp,
              color = MaterialTheme.colorScheme.onSurface,
            )
          },
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

private fun formatRepairPctCompact(value: Double): String =
  if (value % 1.0 == 0.0) {
    value.toInt().toString()
  } else {
    String.format(Locale.US, "%.1f", value)
  }

@Composable
private fun ChecklistTaskCard(
  task: ProjectTask,
  projectType: ProjectType,
  accentColor: Color,
  canEdit: Boolean,
  canManageStructure: Boolean,
  canManageRepairDates: Boolean = false,
  isExpanded: Boolean,
  onToggleExpand: () -> Unit,
  onToggleStage: (String) -> Unit,
  onOpenStageCalendar: (TaskStage) -> Unit = {},
  onOpenPreRepairCalibration: () -> Unit = {},
  onAddStageClick: () -> Unit,
  onRemoveStage: (TaskStage) -> Unit,
  onEditObservation: () -> Unit,
  onEditBladeDetails: () -> Unit = {},
  onMoveToTrash: () -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val completeColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val displayPercent = if (projectType == ProjectType.REPARACION) {
    resolvedRepairReportedPercent(task)
  } else {
    task.progressPercent.toDouble()
  }
  val hasCalibratedPercent = projectType == ProjectType.REPARACION &&
    (task.calibratedProgressPercent != null || resolvedRepairDateCalibratedPercent(task) != null)
  val preRepairDays = remember(task.preRepairWorkDays) { normalizeStageWorkDays(task.preRepairWorkDays) }
  val cardAccent by animateColorAsState(
    targetValue = if (displayPercent >= 100.0) completeColor else accentColor,
    animationSpec = tween(220),
    label = "checklist_card_accent",
  )
  val chevronRotation by animateFloatAsState(
    targetValue = if (isExpanded) 180f else 0f,
    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
    label = "checklist_expand_chevron",
  )
  val doneCount = task.stages.count { it.completed }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .testTag("checklist_task_${task.id}"),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clickable(onClick = onToggleExpand),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = task.title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.onSurface,
          )
          if (task.subtitle.isNotBlank()) {
            Text(
              text = task.subtitle,
              style = MaterialTheme.typography.bodyMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
          Text(
            text = if (hasCalibratedPercent) {
              "$doneCount/${task.stages.size} completadas · ${formatRepairPctCompact(displayPercent)}% (Calibrado; calc: ${task.progressPercent}%)"
            } else {
              "$doneCount/${task.stages.size} completadas · ${task.progressPercent}%"
            },
            style = MonoMetricStyle.copy(
              fontSize = 12.sp,
              color = cardAccent,
            ),
          )
          if (projectType == ProjectType.REPARACION && preRepairDays.isNotEmpty()) {
            Text(
              text = "Trabajos previos: ${preRepairDays.size} día(s) (${preRepairDays.first().date})",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
          CircularProgressGauge(
            percent = displayPercent,
            accentColor = cardAccent,
            size = 46.dp,
            strokeWidth = 5.dp,
          )
          if (canManageStructure && projectType == ProjectType.REPARACION) {
            IconButton(
              onClick = onEditBladeDetails,
              modifier = Modifier
                .size(48.dp)
                .testTag("edit_blade_btn_${task.id}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.Edit,
                contentDescription = "Editar ${task.title}",
                tint = MaterialTheme.colorScheme.primary,
              )
            }
          } else {
            IconButton(
              onClick = onToggleExpand,
              modifier = Modifier.size(48.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.ExpandMore,
                contentDescription = if (isExpanded) "Contraer" else "Expandir",
                modifier = Modifier.graphicsLayer { rotationZ = chevronRotation },
              )
            }
          }
          if (canManageStructure) {
            IconButton(
              onClick = onMoveToTrash,
              modifier = Modifier.size(48.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Mover ${task.title} a papelera",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      LinearProgressBar(
        percent = displayPercent,
        accentColor = cardAccent,
        height = 6.dp,
      )

      AnimatedVisibility(visible = isExpanded) {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
          task.stages.forEach { stage ->
            val workDays = normalizeStageWorkDays(stage.workDays)
            val notedDays = workDays.filter { it.note.isNotBlank() }
            Column(modifier = Modifier.fillMaxWidth()) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .then(if (canEdit) Modifier.clickable { onToggleStage(stage.stageId) } else Modifier)
                  .testTag("stage_row_${stage.stageId}"),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Checkbox(
                  checked = stage.completed,
                  onCheckedChange = if (canEdit) {
                    { onToggleStage(stage.stageId) }
                  } else null,
                  enabled = canEdit,
                  colors = CheckboxDefaults.colors(checkedColor = cardAccent),
                )
                Text(
                  text = stage.name,
                  style = MaterialTheme.typography.bodyLarge.copy(
                    textDecoration = if (stage.completed) TextDecoration.LineThrough else TextDecoration.None,
                  ),
                  color = if (stage.completed) {
                    MaterialTheme.colorScheme.onSurfaceVariant
                  } else {
                    MaterialTheme.colorScheme.onSurface
                  },
                  modifier = Modifier.weight(1f),
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                if (projectType == ProjectType.REPARACION && stage.calibratedPercent != null) {
                  Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.padding(end = 4.dp),
                  ) {
                    Text(
                      text = "${formatRepairPctCompact(stage.calibratedPercent)}%",
                      style = MonoMetricStyle.copy(fontSize = 10.sp),
                      color = MaterialTheme.colorScheme.onPrimaryContainer,
                      modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                  }
                }
                if (workDays.isNotEmpty()) {
                  Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.padding(end = 4.dp),
                  ) {
                    Text(
                      text = "${workDays.size}d",
                      style = MonoMetricStyle.copy(fontSize = 10.sp),
                      color = MaterialTheme.colorScheme.onSecondaryContainer,
                      modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                  }
                }
                if (!stage.completed && stage.plannedDate.isNotBlank()) {
                  Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.padding(end = 4.dp),
                  ) {
                    Text(
                      text = stage.plannedDate.take(5),
                      style = MonoMetricStyle.copy(fontSize = 10.sp),
                      color = MaterialTheme.colorScheme.onTertiaryContainer,
                      modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                    )
                  }
                }
                if (stage.completed && stage.completedDate.isNotBlank()) {
                  Text(
                    text = stage.completedDate.take(5),
                    style = MonoMetricStyle.copy(fontSize = 11.sp),
                    color = cardAccent,
                    modifier = Modifier.padding(end = 4.dp),
                  )
                }
                if (canManageRepairDates && projectType == ProjectType.REPARACION) {
                  IconButton(
                    onClick = { onOpenStageCalendar(stage) },
                    modifier = Modifier
                      .size(48.dp)
                      .testTag("stage_calendar_btn_${stage.stageId}"),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.CalendarMonth,
                      contentDescription = "Calendario y fechas de ${stage.name}",
                      tint = MaterialTheme.colorScheme.primary,
                      modifier = Modifier.size(20.dp),
                    )
                  }
                }
                if (canManageStructure && task.stages.size > 1) {
                  IconButton(
                    onClick = { onRemoveStage(stage) },
                    modifier = Modifier.size(48.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.Close,
                      contentDescription = "Quitar ${stage.name}",
                      tint = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.size(18.dp),
                    )
                  }
                }
              }
              if (projectType == ProjectType.REPARACION && notedDays.isNotEmpty()) {
                val latest = notedDays.last()
                Text(
                  text = "📝 ${latest.date}: ${latest.note}" +
                    if (notedDays.size > 1) " (+${notedDays.size - 1} más)" else "",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.padding(start = 48.dp, end = 12.dp, bottom = 4.dp),
                )
              }
            }
          }

          if (projectType == ProjectType.REPARACION && preRepairDays.isNotEmpty()) {
            val notedPre = preRepairDays.filter { it.note.isNotBlank() }
            if (notedPre.isNotEmpty()) {
              val latestPre = notedPre.last()
              Text(
                text = "🛠️ Previo (${latestPre.date}): ${latestPre.note}" +
                  if (notedPre.size > 1) " (+${notedPre.size - 1} más)" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
              )
            }
          }

          if (canManageRepairDates && projectType == ProjectType.REPARACION) {
            OutlinedButton(
              onClick = onOpenPreRepairCalibration,
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("pre_repair_calibration_btn_${task.id}"),
              shape = RoundedCornerShape(12.dp),
            ) {
              Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Trabajos previos y calibración %", maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
          }

          if (canManageStructure && task.stages.size < 30) {
            OutlinedButton(
              onClick = onAddStageClick,
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
              shape = RoundedCornerShape(12.dp),
            ) {
              Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(
                if (projectType == ProjectType.LIMPIEZA) "Agregar parte" else "Agregar etapa"
              )
            }
          }

          Surface(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 4.dp)
              .then(if (canEdit) Modifier.clickable(onClick = onEditObservation) else Modifier)
              .testTag("checklist_obs_${task.id}"),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(8.dp),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.EditNote,
                contentDescription = "Observación opcional",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp),
              )
              Text(
                text = if (task.observation.isBlank()) {
                  if (canEdit) "Observación (opcional)..." else "Sin observación"
                } else {
                  task.observation
                },
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 12.sp),
                color = if (task.observation.isBlank()) {
                  MaterialTheme.colorScheme.onSurfaceVariant
                } else {
                  MaterialTheme.colorScheme.onSurface
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
              )
            }
          }
        }
      }
    }
  }
}

@Composable
private fun EmptyTasksCard(
  type: ProjectType,
  hasAnyTasks: Boolean,
  canCreate: Boolean,
  onAddClick: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Text(
        text = if (hasAnyTasks) "Sin coincidencias visibles" else "Sin ${type.unitPlural} registradas",
        style = MaterialTheme.typography.titleLarge,
      )
      Text(
        text = when {
          hasAnyTasks -> "Prueba limpiando filtros."
          type == ProjectType.REPARACION -> "Agrega palas para comenzar."
          else -> "Agrega turbinas para comenzar."
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (!hasAnyTasks && canCreate) {
        Button(
          onClick = onAddClick,
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        ) {
          Icon(Icons.Rounded.Add, contentDescription = null)
          Spacer(modifier = Modifier.width(8.dp))
          Text(
            if (type == ProjectType.REPARACION) "Agregar primera pala" else "Agregar turbinas"
          )
        }
      }
    }
  }
}

@Composable
private fun AddCustomStageDialog(
  title: String,
  label: String,
  placeholder: String,
  onDismiss: () -> Unit,
  onConfirm: (String) -> Unit,
) {
  var value by remember { mutableStateOf("") }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 80) value = it },
        label = { Text(label) },
        placeholder = { Text(placeholder) },
        singleLine = true,
      )
    },
    confirmButton = {
      Button(
        onClick = { onConfirm(value) },
        enabled = value.trim().isNotEmpty(),
      ) {
        Text("Agregar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )
}

@Composable
private fun EditObservationDialog(
  taskTitle: String,
  initialObservation: String,
  onDismiss: () -> Unit,
  onSave: (String) -> Unit,
) {
  var value by remember { mutableStateOf(initialObservation) }
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Observación · $taskTitle") },
    text = {
      OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= 150) value = it },
        label = { Text("Observación (opcional)") },
        placeholder = { Text("Ej. Falta prueba de carga o acceso") },
        minLines = 2,
        maxLines = 3,
      )
    },
    confirmButton = {
      Button(onClick = { onSave(value) }) {
        Text("Guardar")
      }
    },
    dismissButton = {
      Row {
        if (initialObservation.isNotBlank()) {
          TextButton(onClick = { onSave("") }) {
            Text("Limpiar", color = MaterialTheme.colorScheme.error)
          }
        }
        TextButton(onClick = onDismiss) {
          Text("Cancelar")
        }
      }
    },
  )
}
