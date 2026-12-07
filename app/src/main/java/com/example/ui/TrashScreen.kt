package com.example.ui

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.DeletedTaskEntry
import com.example.model.Project
import com.example.ui.components.ProjectTypeBadge
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrashScreen(
  viewModel: ProjectsViewModel,
  currentUserId: String,
  currentUserEmail: String,
  onNavigateBack: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val trashedProjects by viewModel.trashedProjectsState.collectAsStateWithLifecycle()
  val deletedTasks by viewModel.deletedTasks.collectAsStateWithLifecycle()
  val isLoadingTasks by viewModel.isLoadingDeletedTasks.collectAsStateWithLifecycle()
  val capabilities by viewModel.effectiveCapabilities.collectAsStateWithLifecycle()
  val isPlatinum = capabilities.isPlatinumEffective
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

  val snackbarHostState = remember { SnackbarHostState() }
  var selectedTab by remember { mutableIntStateOf(0) } // 0 = Proyectos, 1 = Palas / Turbinas
  var projectToPurge by remember { mutableStateOf<Project?>(null) }
  var taskToPurge by remember { mutableStateOf<DeletedTaskEntry?>(null) }

  LaunchedEffect(Unit) {
    viewModel.refreshDeletedTasks()
  }

  LaunchedEffect(feedback) {
    val msg = feedback ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearFeedback()
  }

  Scaffold(
    modifier = modifier,
    contentWindowInsets = WindowInsets(0, 0, 0, 0),
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      TopAppBar(
        navigationIcon = {
          IconButton(
            onClick = onNavigateBack,
            modifier = Modifier
              .size(48.dp)
              .testTag("trash_back_button"),
          ) {
            Icon(
              imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
              contentDescription = "Volver",
            )
          }
        },
        title = {
          Column {
            Text(
              text = "Papelera",
              style = MaterialTheme.typography.titleLarge,
            )
            Text(
              text = "Recupera proyectos, palas o turbinas borradas",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        },
        actions = {
          IconButton(
            onClick = { viewModel.refreshDeletedTasks() },
            modifier = Modifier
              .size(48.dp)
              .testTag("refresh_trash_button"),
          ) {
            Icon(
              imageVector = Icons.Rounded.Refresh,
              contentDescription = "Actualizar papelera",
            )
          }
        },
        colors = TopAppBarDefaults.topAppBarColors(
          containerColor = MaterialTheme.colorScheme.background,
        ),
      )
    },
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding),
      contentAlignment = Alignment.TopCenter,
    ) {
      Column(
        modifier = Modifier
          .widthIn(max = 760.dp)
          .fillMaxSize()
          .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        if (!isPlatinum) {
          EmptyTrashCard(
            title = "Acceso restringido a Administrativo Platinum",
            subtitle = "Solo el Administrativo Platinum puede ver la papelera, restaurar o eliminar elementos definitivamente.",
          )
        } else {
          SingleChoiceSegmentedButtonRow(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 6.dp),
          ) {
            SegmentedButton(
              selected = selectedTab == 0,
              onClick = { selectedTab = 0 },
              shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
              modifier = Modifier.testTag("trash_tab_projects"),
            ) {
              Text("Proyectos (${trashedProjects.size})")
            }
            SegmentedButton(
              selected = selectedTab == 1,
              onClick = {
                selectedTab = 1
                viewModel.refreshDeletedTasks()
              },
              shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
              modifier = Modifier.testTag("trash_tab_tasks"),
            ) {
              Text("Palas / Turbinas (${deletedTasks.size})")
            }
          }

          if (selectedTab == 0) {
            if (trashedProjects.isEmpty()) {
              EmptyTrashCard(
                title = "No hay proyectos en la papelera",
                subtitle = "Cuando elimines un proyecto, aparecerá aquí para poder restaurarlo antes de borrarlo definitivamente.",
              )
            } else {
              LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                items(trashedProjects, key = { it.id }) { project ->
                  val isAdmin = isPlatinum && project.isAdmin(currentUserEmail, currentUserId)
                  TrashedProjectCard(
                    project = project,
                    isAdmin = isAdmin,
                    isMutating = isMutating,
                    onRestore = { viewModel.restoreProject(project.id) },
                    onDeleteForever = { projectToPurge = project },
                  )
                }
              }
            }
          } else {
            if (isLoadingTasks && deletedTasks.isEmpty()) {
              Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
              ) {
                CircularProgressIndicator()
              }
            } else if (deletedTasks.isEmpty()) {
              EmptyTrashCard(
                title = "No hay palas ni turbinas en la papelera",
                subtitle = "Si borras una pala de reparación o una turbina por accidente, podrás recuperarla desde esta pestaña.",
              )
            } else {
              LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                items(deletedTasks, key = { "${it.project.id}_${it.task.id}" }) { entry ->
                  val isAdmin = isPlatinum && entry.project.isAdmin(currentUserEmail, currentUserId)
                  TrashedTaskCard(
                    entry = entry,
                    isAdmin = isAdmin,
                    isMutating = isMutating,
                    onRestore = { viewModel.restoreTask(entry) },
                    onDeleteForever = { taskToPurge = entry },
                  )
                }
              }
            }
          }
        }
      }
    }
  }

  projectToPurge?.let { project ->
    AlertDialog(
      onDismissRequest = { projectToPurge = null },
      title = { Text("Eliminar definitivamente") },
      text = {
        Text("¿Borrar \"${project.name}\" para siempre? Esta acción no se puede deshacer (salvo desde una copia de respaldo).")
      },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.permanentlyDeleteProject(project.id)
            projectToPurge = null
          },
        ) {
          Text("Eliminar para siempre", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { projectToPurge = null }) {
          Text("Cancelar")
        }
      },
    )
  }

  taskToPurge?.let { entry ->
    AlertDialog(
      onDismissRequest = { taskToPurge = null },
      title = { Text("Eliminar definitivamente") },
      text = {
        Text("¿Borrar \"${entry.task.title}\" de ${entry.project.name} para siempre?")
      },
      confirmButton = {
        TextButton(
          onClick = {
            viewModel.permanentlyDeleteTask(entry)
            taskToPurge = null
          },
        ) {
          Text("Eliminar", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { taskToPurge = null }) {
          Text("Cancelar")
        }
      },
    )
  }
}

@Composable
private fun TrashedProjectCard(
  project: Project,
  isAdmin: Boolean,
  isMutating: Boolean,
  onRestore: () -> Unit,
  onDeleteForever: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ProjectTypeBadge(type = project.resolvedType)
        if (project.deletedAtMillis > 0L) {
          Text(
            text = "Borrado: ${formatTrashDate(project.deletedAtMillis)}",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      Text(
        text = project.name,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
      if (project.deletedByEmail.isNotBlank()) {
        Text(
          text = "Movido por: ${project.deletedByEmail}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (isAdmin) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Button(
            onClick = onRestore,
            enabled = !isMutating,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("restore_project_${project.id}"),
          ) {
            Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Restaurar")
          }
          OutlinedButton(
            onClick = onDeleteForever,
            enabled = !isMutating,
            modifier = Modifier
              .weight(1f)
              .height(48.dp),
          ) {
            Icon(
              Icons.Rounded.DeleteForever,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Purgar", color = MaterialTheme.colorScheme.error)
          }
        }
      }
    }
  }
}

@Composable
private fun TrashedTaskCard(
  entry: DeletedTaskEntry,
  isAdmin: Boolean,
  isMutating: Boolean,
  onRestore: () -> Unit,
  onDeleteForever: () -> Unit,
) {
  Card(
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier.padding(14.dp),
      verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        ProjectTypeBadge(type = entry.project.resolvedType)
        Text(
          text = entry.project.name,
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(
        text = entry.task.title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
      if (entry.task.deletedAtMillis > 0L) {
        Text(
          text = "Borrado: ${formatTrashDate(entry.task.deletedAtMillis)}",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (isAdmin) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Button(
            onClick = onRestore,
            enabled = !isMutating,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("restore_task_${entry.task.id}"),
          ) {
            Icon(Icons.Rounded.RestoreFromTrash, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Restaurar")
          }
          OutlinedButton(
            onClick = onDeleteForever,
            enabled = !isMutating,
            modifier = Modifier
              .weight(1f)
              .height(48.dp),
          ) {
            Icon(
              Icons.Rounded.DeleteForever,
              contentDescription = null,
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text("Purgar", color = MaterialTheme.colorScheme.error)
          }
        }
      }
    }
  }
}

@Composable
private fun EmptyTrashCard(
  title: String,
  subtitle: String,
) {
  Card(
    modifier = Modifier
      .fillMaxWidth()
      .padding(top = 8.dp),
    shape = RoundedCornerShape(18.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(24.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        color = MaterialTheme.colorScheme.primaryContainer,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.size(52.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Rounded.DeleteOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onPrimaryContainer,
          )
        }
      }
      Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
      )
      Text(
        text = subtitle,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

private fun formatTrashDate(millis: Long): String {
  val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
  return fmt.format(Date(millis))
}
