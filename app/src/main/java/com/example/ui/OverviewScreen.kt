package com.example.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.WindPower
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.model.CollaboratorRole
import com.example.model.Project
import com.example.model.ProjectType
import com.example.model.formatIsoDateShortDisplay
import com.example.ui.components.CircularProgressGauge
import com.example.ui.components.CollaboratorsSheet
import com.example.ui.components.CreateProjectSheet
import com.example.ui.components.DisciplineSummaryStrip
import com.example.ui.components.LinearProgressBar
import com.example.ui.components.ManualDateMillisPickerDialog
import com.example.ui.components.ProjectTypeBadge
import com.example.ui.components.UserAvatar
import com.example.ui.components.formatUtcMillisToIsoDateKey
import com.example.ui.components.isoDateKeyToUtcMillis
import com.example.ui.theme.CompleteGreenDark
import com.example.ui.theme.CompleteGreenLight
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MonoMetricStyle

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OverviewScreen(
  viewModel: ProjectsViewModel,
  currentUserId: String,
  currentUserEmail: String,
  inventoryCount: Int = 0,
  onOpenProject: (String) -> Unit,
  onOpenInventory: () -> Unit,
) {
  val uiState by viewModel.projectsState.collectAsStateWithLifecycle()
  val workerProfiles by viewModel.workerProfilesState.collectAsStateWithLifecycle()
  val selectedTypeFilter by viewModel.selectedTypeFilter.collectAsStateWithLifecycle()
  val capabilities by viewModel.effectiveCapabilities.collectAsStateWithLifecycle()
  val isPlatinum = capabilities.isPlatinumEffective
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val isDark = LocalIsDarkTheme.current
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current

  val snackbarHostState = remember { SnackbarHostState() }

  var showCreateSheet by remember { mutableStateOf(false) }
  var createInitialType by remember { mutableStateOf(ProjectType.POLIPASTO) }
  var projectToRename by remember { mutableStateOf<Project?>(null) }
  var projectToTrash by remember { mutableStateOf<Project?>(null) }
  var projectIdForCollaborators by remember { mutableStateOf<String?>(null) }
  var droneAppIconBitmap by remember { mutableStateOf(loadInstalledAppIconBitmap(context, COREINSIGHT_DRONE_PACKAGE)) }

  DisposableEffect(lifecycleOwner, context) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_RESUME) {
        droneAppIconBitmap = loadInstalledAppIconBitmap(context, COREINSIGHT_DRONE_PACKAGE)
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose {
      lifecycleOwner.lifecycle.removeObserver(observer)
    }
  }

  LaunchedEffect(feedback) {
    val msg = feedback ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearFeedback()
  }

  val activeProjects = (uiState as? UiState.Success)?.data ?: emptyList()
  val selectedProjectForTeam = remember(activeProjects, projectIdForCollaborators) {
    projectIdForCollaborators?.let { id -> activeProjects.firstOrNull { it.id == id } }
  }

  Scaffold(
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        title = {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = CircleShape,
              modifier = Modifier.size(38.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Icon(
                  imageVector = Icons.Rounded.WindPower,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.size(20.dp),
                )
              }
            }
            Column {
              Text(
                text = stringResource(R.string.app_name),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
              )
              Text(
                text = stringResource(R.string.overview_title),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        },
        actions = {
          IconButton(
            onClick = onOpenInventory,
            modifier = Modifier
              .size(48.dp)
              .testTag("open_inventory_button"),
          ) {
            BadgedBox(
              badge = {
                if (inventoryCount > 0) {
                  Badge { Text("$inventoryCount") }
                }
              },
            ) {
              Icon(
                imageVector = Icons.Rounded.Inventory2,
                contentDescription = "Inventario",
              )
            }
          }
          IconButton(
            onClick = { viewModel.toggleLightDark(isDark) },
            modifier = Modifier
              .size(48.dp)
              .testTag("quick_theme_toggle"),
          ) {
            Icon(
              imageVector = if (isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
              contentDescription = if (isDark) "Cambiar a modo claro" else "Cambiar a modo oscuro",
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
    floatingActionButton = {
      if (isPlatinum) {
        Surface(
          shape = RoundedCornerShape(999.dp),
          shadowElevation = 6.dp,
          color = MaterialTheme.colorScheme.primaryContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        ) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.height(56.dp),
          ) {
            Box(
              modifier = Modifier
                .height(56.dp)
                .widthIn(min = 58.dp)
                .background(MaterialTheme.colorScheme.primary)
                .clickable {
                  createInitialType = selectedTypeFilter ?: ProjectType.POLIPASTO
                  showCreateSheet = true
                }
                .padding(horizontal = 18.dp)
                .testTag("new_project_fab"),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.overview_new_project),
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(26.dp),
              )
            }
            VerticalDivider(
              modifier = Modifier.height(30.dp),
              thickness = 1.dp,
              color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f),
            )
            Box(
              modifier = Modifier
                .height(56.dp)
                .widthIn(min = 58.dp)
                .clickable { launchCoreInsightDroneApp(context) }
                .padding(start = 12.dp, end = 14.dp)
                .testTag("launch_coreinsight_drone_fab"),
              contentAlignment = Alignment.Center,
            ) {
              CoreInsightDroneIconVisual(installedIconBitmap = droneAppIconBitmap)
            }
          }
        }
      } else {
        Surface(
          shape = CircleShape,
          shadowElevation = 6.dp,
          color = MaterialTheme.colorScheme.primaryContainer,
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
          modifier = Modifier
            .size(56.dp)
            .testTag("launch_coreinsight_drone_fab"),
          onClick = { launchCoreInsightDroneApp(context) },
        ) {
          Box(contentAlignment = Alignment.Center) {
            CoreInsightDroneIconVisual(installedIconBitmap = droneAppIconBitmap)
          }
        }
      }
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      when (val state = uiState) {
        is UiState.Loading -> {
          Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
          ) {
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
              colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.errorContainer,
              ),
              shape = RoundedCornerShape(16.dp),
            ) {
              Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
              ) {
                Text(
                  text = state.message,
                  style = MaterialTheme.typography.bodyLarge,
                  color = MaterialTheme.colorScheme.error,
                )
                Button(
                  onClick = { viewModel.retryProjectsSync() },
                  modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("retry_projects_button"),
                ) {
                  Text("Reintentar")
                }
              }
            }
          }
        }
        is UiState.Success -> {
          val allProjects = state.data
          val filteredProjects = if (selectedTypeFilter == null) {
            allProjects
          } else {
            allProjects.filter { it.resolvedType == selectedTypeFilter }
          }

          LazyColumn(
            modifier = Modifier
              .widthIn(max = 760.dp)
              .fillMaxSize(),
            contentPadding = PaddingValues(
              start = 16.dp,
              end = 16.dp,
              top = 8.dp,
              bottom = 96.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            item {
              DisciplineSummaryStrip(projects = allProjects)
            }

            item {
              DisciplineFilterBar(
                allProjects = allProjects,
                selectedType = selectedTypeFilter,
                onSelectType = { viewModel.setTypeFilter(it) },
              )
            }

            if (filteredProjects.isEmpty()) {
              item {
                EmptyProjectsCard(
                  hasAnyProjects = allProjects.isNotEmpty(),
                  canCreateProjects = isPlatinum,
                  onQuickCreate = { type ->
                    createInitialType = type
                    showCreateSheet = true
                  },
                )
              }
            } else {
              items(filteredProjects, key = { it.id }) { project ->
                val effectiveRole = viewModel.effectiveRoleFor(project, capabilities.activePreview)
                val canEdit = effectiveRole.canEditContent
                val isAdmin = effectiveRole.isAdminRole
                ProjectSummaryCard(
                  project = project,
                  effectiveRole = effectiveRole,
                  canEdit = canEdit,
                  isAdmin = isAdmin,
                  isPlatinum = isPlatinum,
                  onClick = { onOpenProject(project.id) },
                  onShare = { projectIdForCollaborators = project.id },
                  onRename = { projectToRename = project },
                  onMoveToTrash = {
                    if (isPlatinum) {
                      projectToTrash = project
                    } else {
                      viewModel.moveProjectToTrash(project.id)
                    }
                  },
                )
              }
            }
          }
        }
      }
    }
  }

  if (showCreateSheet && isPlatinum) {
    CreateProjectSheet(
      initialType = createInitialType,
      isSaving = isMutating,
      onDismiss = { showCreateSheet = false },
      onCreate = { name, site, code, type, displaced, startDate, endDate ->
        viewModel.createProject(name, site, code, type, displaced, startDate, endDate) { newId ->
          showCreateSheet = false
          onOpenProject(newId)
        }
      },
    )
  }

  selectedProjectForTeam?.let { project ->
    CollaboratorsSheet(
      project = project,
      currentUserId = currentUserId,
      currentUserEmail = currentUserEmail,
      isSaving = isMutating,
      workerProfiles = workerProfiles,
      canManageTeam = viewModel.effectiveIsAdmin(project, capabilities.activePreview),
      onDismiss = { projectIdForCollaborators = null },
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

  projectToRename?.let { project ->
    RenameProjectDialog(
      project = project,
      onDismiss = { projectToRename = null },
      onSave = { newName, newSite, newCode, displaced, startDate, endDate ->
        viewModel.renameProject(project.id, newName, newSite, newCode, displaced, startDate, endDate)
        projectToRename = null
      },
    )
  }

  projectToTrash?.let { project ->
    AlertDialog(
      onDismissRequest = { projectToTrash = null },
      title = { Text("Mover a la papelera") },
      text = {
        Text("¿Mover \"${project.name}\" a la papelera?")
      },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.moveProjectToTrash(project.id)
            projectToTrash = null
          },
        ) {
          Text("Mover a papelera", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { projectToTrash = null }) {
          Text("Cancelar")
        }
      },
    )
  }
}

@Composable
private fun DisciplineFilterBar(
  allProjects: List<Project>,
  selectedType: ProjectType?,
  onSelectType: (ProjectType?) -> Unit,
) {
  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      DisciplineFilterButton(
        label = "${stringResource(R.string.filter_all)} (${allProjects.size})",
        selected = selectedType == null,
        onClick = { onSelectType(null) },
        modifier = Modifier
          .weight(1f)
          .testTag("filter_all"),
      )
      DisciplineFilterButton(
        label = "Polipasto (${allProjects.count { it.resolvedType == ProjectType.POLIPASTO }})",
        selected = selectedType == ProjectType.POLIPASTO,
        onClick = {
          onSelectType(if (selectedType == ProjectType.POLIPASTO) null else ProjectType.POLIPASTO)
        },
        modifier = Modifier
          .weight(1f)
          .testTag("filter_${ProjectType.POLIPASTO.name}"),
      )
    }
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      DisciplineFilterButton(
        label = "Reparación (${allProjects.count { it.resolvedType == ProjectType.REPARACION }})",
        selected = selectedType == ProjectType.REPARACION,
        onClick = {
          onSelectType(if (selectedType == ProjectType.REPARACION) null else ProjectType.REPARACION)
        },
        modifier = Modifier
          .weight(1f)
          .testTag("filter_${ProjectType.REPARACION.name}"),
      )
      DisciplineFilterButton(
        label = "Limpieza (${allProjects.count { it.resolvedType == ProjectType.LIMPIEZA }})",
        selected = selectedType == ProjectType.LIMPIEZA,
        onClick = {
          onSelectType(if (selectedType == ProjectType.LIMPIEZA) null else ProjectType.LIMPIEZA)
        },
        modifier = Modifier
          .weight(1f)
          .testTag("filter_${ProjectType.LIMPIEZA.name}"),
      )
    }
  }
}

@Composable
private fun DisciplineFilterButton(
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier
      .height(48.dp)
      .clickable(onClick = onClick),
    shape = RoundedCornerShape(14.dp),
    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
    border = BorderStroke(
      width = 1.dp,
      color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
    ),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 10.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelLarge.copy(
          fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        ),
        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun ProjectSummaryCard(
  project: Project,
  effectiveRole: CollaboratorRole,
  canEdit: Boolean,
  isAdmin: Boolean,
  isPlatinum: Boolean,
  onClick: () -> Unit,
  onShare: () -> Unit,
  onRename: () -> Unit,
  onMoveToTrash: () -> Unit,
) {
  val type = project.resolvedType
  val visual = projectTypeVisual(type)
  val isDark = LocalIsDarkTheme.current
  val isComplete = project.totalTasks > 0 && project.progressPercent >= 99.9
  val gaugeColor = if (isComplete) {
    if (isDark) CompleteGreenDark else CompleteGreenLight
  } else {
    visual.accent
  }

  var menuExpanded by remember { mutableStateOf(false) }

  Card(
    modifier = Modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .testTag("project_card_${project.id}"),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      // Soft circular discipline icon matching screenshot style
      Surface(
        color = visual.container,
        shape = CircleShape,
        modifier = Modifier.size(48.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = visual.icon,
            contentDescription = type.shortLabel,
            tint = visual.accent,
            modifier = Modifier.size(22.dp),
          )
        }
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(6.dp),
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          ProjectTypeBadge(type = type)
          if (project.code.isNotBlank()) {
            Surface(
              color = MaterialTheme.colorScheme.tertiaryContainer,
              shape = RoundedCornerShape(8.dp),
            ) {
              Text(
                text = "Cód. ${project.code}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onTertiaryContainer,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                maxLines = 1,
              )
            }
          }
          if (project.displaced) {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer,
              shape = RoundedCornerShape(8.dp),
            ) {
              Text(
                text = "Desplazado",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                maxLines = 1,
              )
            }
          }
        }
        if (!canEdit || effectiveRole == CollaboratorRole.SUPERVISOR || !isAdmin) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            if (!canEdit) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(8.dp),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = "Invitado",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(12.dp),
                  )
                  Text(
                    text = "Invitado",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            } else if (effectiveRole == CollaboratorRole.SUPERVISOR) {
              Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(
                  text = "Supervisor",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                )
              }
            } else if (!isAdmin) {
              Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(
                  text = "Técnico",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                )
              }
            }
          }
        }

        Text(
          text = project.name,
          style = MaterialTheme.typography.titleLarge,
          color = MaterialTheme.colorScheme.onSurface,
          maxLines = 2,
          overflow = TextOverflow.Ellipsis,
        )

        if (project.siteName.isNotBlank()) {
          Text(
            text = project.siteName,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        LinearProgressBar(
          percent = project.progressPercent,
          accentColor = gaugeColor,
          height = 6.dp,
        )

        val breakdown = when {
          project.totalTasks == 0L -> "Sin ${type.unitPlural} registradas aún"
          type == ProjectType.POLIPASTO -> {
            val base = "${project.completedTasks}/${project.totalTasks} certificadas"
            if (project.partialTasks > 0) "$base · ${project.partialTasks} al 50%" else base
          }
          type == ProjectType.REPARACION -> {
            val unitText = if (project.totalTasks == 1L) type.unitSingular else type.unitPlural
            "${project.completedSteps}/${project.totalSteps} etapas · ${project.totalTasks} $unitText"
          }
          else -> {
            val unitText = if (project.totalTasks == 1L) type.unitSingular else type.unitPlural
            "${project.completedSteps}/${project.totalSteps} partes · ${project.totalTasks} $unitText"
          }
        }
        Text(
          text = breakdown,
          style = MonoMetricStyle.copy(
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          ),
        )

        if (project.memberEmails.size > 1) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Box(modifier = Modifier.width((20 + (project.memberProfiles.take(3).size - 1).coerceAtLeast(0) * 14).dp)) {
              project.memberProfiles.take(3).forEachIndexed { idx, profile ->
                UserAvatar(
                  photoUrl = profile.photoUrl,
                  displayName = profile.displayName,
                  email = profile.email,
                  size = 20.dp,
                  modifier = Modifier.offset(x = (idx * 12).dp),
                )
              }
            }
            Text(
              text = "${project.memberEmails.size} en equipo",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }
      }

      Column(
        horizontalAlignment = Alignment.End,
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Box {
          IconButton(
            onClick = { menuExpanded = true },
            modifier = Modifier.size(48.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.MoreVert,
              contentDescription = "Opciones del proyecto",
            )
          }
          DropdownMenu(
            expanded = menuExpanded,
            onDismissRequest = { menuExpanded = false },
          ) {
            DropdownMenuItem(
              text = { Text("Equipo y permisos") },
              leadingIcon = { Icon(Icons.Rounded.Group, contentDescription = null) },
              onClick = {
                menuExpanded = false
                onShare()
              },
            )
            if (isAdmin) {
              DropdownMenuItem(
                text = { Text("Renombrar") },
                leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                onClick = {
                  menuExpanded = false
                  onRename()
                },
              )
            }
            if (isPlatinum) {
              DropdownMenuItem(
                text = { Text("Mover a papelera", color = MaterialTheme.colorScheme.error) },
                leadingIcon = {
                  Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                  )
                },
                onClick = {
                  menuExpanded = false
                  onMoveToTrash()
                },
              )
            }
          }
        }
        CircularProgressGauge(
          percent = project.progressPercent,
          accentColor = gaugeColor,
          size = 62.dp,
          strokeWidth = 6.dp,
        )
      }
    }
  }
}

@Composable
private fun EmptyProjectsCard(
  hasAnyProjects: Boolean,
  canCreateProjects: Boolean,
  onQuickCreate: (ProjectType) -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(20.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Image(
        painter = painterResource(id = R.drawable.img_wind_hero_1796342088053),
        contentDescription = "Ilustración de parque eólico",
        modifier = Modifier
          .fillMaxWidth()
          .height(130.dp)
          .clip(RoundedCornerShape(14.dp)),
        contentScale = ContentScale.Crop,
      )
      Text(
        text = if (hasAnyProjects) "Sin proyectos en esta categoría" else stringResource(R.string.overview_empty_title),
        style = MaterialTheme.typography.titleLarge,
      )
      Text(
        text = if (!hasAnyProjects && !canCreateProjects) {
          "Aparecerán cuando un Admin Platinum te asigne."
        } else {
          stringResource(R.string.overview_empty_subtitle)
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
      if (canCreateProjects) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          ProjectType.entries.forEach { type ->
            val visual = projectTypeVisual(type)
            OutlinedButton(
              onClick = { onQuickCreate(type) },
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
              shape = RoundedCornerShape(12.dp),
            ) {
              Icon(
                imageVector = visual.icon,
                contentDescription = null,
                tint = visual.accent,
                modifier = Modifier.size(18.dp),
              )
              Spacer(modifier = Modifier.width(8.dp))
              Text("Crear proyecto de ${type.shortLabel}")
            }
          }
        }
      }
    }
  }
}

@Composable
private fun RenameProjectDialog(
  project: Project,
  onDismiss: () -> Unit,
  onSave: (name: String, siteName: String, code: String, displaced: Boolean, startDate: String, endDate: String) -> Unit,
) {
  var name by remember { mutableStateOf(project.name) }
  var siteName by remember { mutableStateOf(project.siteName) }
  var code by remember { mutableStateOf(project.code) }
  var displaced by remember { mutableStateOf(project.displaced) }
  var startDate by remember { mutableStateOf(project.startDate) }
  var endDate by remember { mutableStateOf(project.endDate) }
  var pickingDateTarget by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Editar proyecto") },
    text = {
      Column(
        modifier = Modifier.verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        OutlinedTextField(
          value = name,
          onValueChange = { if (it.length <= 80) name = it },
          label = { Text("Nombre") },
          singleLine = true,
        )
        OutlinedTextField(
          value = code,
          onValueChange = { if (it.length <= 30) code = it },
          label = { Text("Código *") },
          placeholder = { Text("Ej. 007 o PRJ-2026") },
          singleLine = true,
          modifier = Modifier.testTag("edit_project_code_input"),
        )
        OutlinedTextField(
          value = siteName,
          onValueChange = { if (it.length <= 80) siteName = it },
          label = { Text("Parque / Zona (opcional)") },
          singleLine = true,
        )
        Surface(
          modifier = Modifier
            .fillMaxWidth()
            .clickable { displaced = !displaced },
          shape = RoundedCornerShape(12.dp),
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
          border = BorderStroke(
            width = if (displaced) 1.5.dp else 1.dp,
            color = if (displaced) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
          ),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Desplazado (fuera de casa)",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
              )
              Text(
                text = "Días sin marca = proyecto (0:00)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = displaced,
              onCheckedChange = { displaced = it },
              modifier = Modifier.testTag("edit_project_displaced_switch"),
            )
          }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
          Text(
            text = "Vigencia (opcional)",
            style = MaterialTheme.typography.labelLarge,
          )
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              OutlinedButton(
                onClick = { pickingDateTarget = "START" },
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("edit_project_start_date_button"),
              ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = if (startDate.isBlank()) "Inicio" else formatIsoDateShortDisplay(startDate),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (startDate.isNotBlank()) {
                IconButton(
                  onClick = { startDate = "" },
                  modifier = Modifier
                    .size(40.dp)
                    .testTag("clear_edit_project_start_date_button"),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "Limpiar fecha inicio", modifier = Modifier.size(18.dp))
                }
              }
            }
            Row(
              modifier = Modifier.weight(1f),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(2.dp),
            ) {
              OutlinedButton(
                onClick = { pickingDateTarget = "END" },
                contentPadding = PaddingValues(horizontal = 10.dp),
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("edit_project_end_date_button"),
              ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = if (endDate.isBlank()) "Fin" else formatIsoDateShortDisplay(endDate),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              if (endDate.isNotBlank()) {
                IconButton(
                  onClick = { endDate = "" },
                  modifier = Modifier
                    .size(40.dp)
                    .testTag("clear_edit_project_end_date_button"),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "Limpiar fecha fin", modifier = Modifier.size(18.dp))
                }
              }
            }
          }
        }
      }
    },
    confirmButton = {
      Button(
        onClick = { onSave(name, siteName, code, displaced, startDate, endDate) },
        enabled = name.trim().isNotEmpty() && code.trim().isNotEmpty(),
      ) {
        Text("Guardar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) {
        Text("Cancelar")
      }
    },
  )

  pickingDateTarget?.let { target ->
    ManualDateMillisPickerDialog(
      title = if (target == "START") "Fecha inicio del proyecto" else "Fecha término del proyecto",
      initialUtcMillis = isoDateKeyToUtcMillis(if (target == "START") startDate else endDate),
      onDismiss = { pickingDateTarget = null },
      onConfirmUtcMillis = { millis ->
        val iso = formatUtcMillisToIsoDateKey(millis)
        if (target == "START") {
          startDate = iso
        } else {
          endDate = iso
        }
        pickingDateTarget = null
      },
    )
  }
}

private const val COREINSIGHT_DRONE_PACKAGE = "com.coreinsight.drone"

private fun loadInstalledAppIconBitmap(context: Context, packageName: String): ImageBitmap? = runCatching {
  val drawable = context.packageManager.getApplicationIcon(packageName)
  val width = drawable.intrinsicWidth.takeIf { it > 0 } ?: 128
  val height = drawable.intrinsicHeight.takeIf { it > 0 } ?: 128
  val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
  val canvas = android.graphics.Canvas(bitmap)
  drawable.setBounds(0, 0, canvas.width, canvas.height)
  drawable.draw(canvas)
  bitmap.asImageBitmap()
}.getOrNull()

private fun launchCoreInsightDroneApp(context: Context) {
  val launchIntent = context.packageManager.getLaunchIntentForPackage(COREINSIGHT_DRONE_PACKAGE)
  if (launchIntent == null) {
    Toast.makeText(
      context,
      "CoreInsight Drone no está instalada en este dispositivo.",
      Toast.LENGTH_SHORT,
    ).show()
    return
  }
  launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
  runCatching {
    context.startActivity(launchIntent)
  }.onFailure {
    Toast.makeText(
      context,
      "No se pudo abrir CoreInsight Drone.",
      Toast.LENGTH_SHORT,
    ).show()
  }
}

@Composable
private fun CoreInsightDroneIconVisual(installedIconBitmap: ImageBitmap?) {
  if (installedIconBitmap != null) {
    Image(
      bitmap = installedIconBitmap,
      contentDescription = "Abrir CoreInsight Drone",
      contentScale = ContentScale.Crop,
      modifier = Modifier
        .size(34.dp)
        .clip(CircleShape),
    )
  } else {
    Image(
      painter = painterResource(id = R.drawable.ic_coreinsight_drone),
      contentDescription = "Abrir CoreInsight Drone",
      contentScale = ContentScale.Crop,
      modifier = Modifier
        .size(34.dp)
        .clip(CircleShape),
    )
  }
}
