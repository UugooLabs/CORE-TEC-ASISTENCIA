package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.WindPower
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.auth.signOut
import com.example.data.BackupBundle
import com.example.data.BackupRestoreMode
import com.example.ui.theme.LocalIsDarkTheme
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PendingAssignmentScreen(
  viewModel: ProjectsViewModel,
  userEmail: String,
  userDisplayName: String,
) {
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val credentialManager = remember(context) { CredentialManager.create(context) }
  val snackbarHostState = remember { SnackbarHostState() }
  val isDark = LocalIsDarkTheme.current
  val isMutating by viewModel.isMutating.collectAsStateWithLifecycle()
  val feedback by viewModel.feedbackMessage.collectAsStateWithLifecycle()

  var importedBackupBundle by remember { mutableStateOf<BackupBundle?>(null) }
  var importedRestoreMode by remember { mutableStateOf(BackupRestoreMode.RESTORE_IN_PLACE) }
  var showSignOutConfirm by remember { mutableStateOf(false) }

  val importBackupJsonLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri ->
    if (uri == null) return@rememberLauncherForActivityResult
    runCatching {
      context.contentResolver.openInputStream(uri)?.use { input ->
        input.bufferedReader(Charsets.UTF_8).readText()
      } ?: error("No se pudo leer el archivo seleccionado")
    }.onSuccess { rawJson ->
      viewModel.parseBackupJsonForPreview(rawJson)
        .onSuccess { bundle ->
          importedRestoreMode = BackupRestoreMode.RESTORE_IN_PLACE
          importedBackupBundle = bundle
        }
        .onFailure { err ->
          scope.launch {
            snackbarHostState.showSnackbar(err.localizedMessage ?: "Archivo de respaldo inválido")
          }
        }
    }.onFailure { err ->
      scope.launch {
        snackbarHostState.showSnackbar(err.localizedMessage ?: "No se pudo abrir el archivo")
      }
    }
  }

  LaunchedEffect(feedback) {
    val msg = feedback ?: return@LaunchedEffect
    snackbarHostState.showSnackbar(msg)
    viewModel.clearFeedback()
  }

  Scaffold(
    contentWindowInsets = WindowInsets.safeDrawing,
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
                style = MaterialTheme.typography.titleLarge,
              )
              Text(
                text = "Cuenta en espera",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        },
        actions = {
          IconButton(
            onClick = { viewModel.toggleLightDark(isDark) },
            modifier = Modifier
              .size(48.dp)
              .testTag("pending_theme_toggle"),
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
  ) { innerPadding ->
    Box(
      modifier = Modifier
        .fillMaxSize()
        .padding(innerPadding)
        .padding(horizontal = 20.dp, vertical = 16.dp),
      contentAlignment = Alignment.Center,
    ) {
      Card(
        modifier = Modifier
          .widthIn(max = 520.dp)
          .fillMaxWidth()
          .testTag("pending_assignment_card"),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
      ) {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = CircleShape,
            modifier = Modifier.size(64.dp),
          ) {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.HourglassTop,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(32.dp),
              )
            }
          }

          Text(
            text = "Cuenta en espera de asignación",
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
            textAlign = TextAlign.Center,
          )

          Text(
            text = if (userDisplayName.isNotBlank()) {
              "Hola, $userDisplayName. Tu correo de Google ya está verificado, pero un Administrativo debe crear tu ficha o agregarte a un proyecto para habilitar tu espacio de trabajo."
            } else {
              "Tu correo de Google ya está verificado, pero un Administrativo debe crear tu ficha o agregarte a un proyecto para habilitar tu espacio de trabajo."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
          )

          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(
                  text = "Correo verificado",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                  text = userEmail.ifBlank { "Sin correo" },
                  style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
              IconButton(
                onClick = {
                  val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                  cm.setPrimaryClip(ClipData.newPlainText("Correo", userEmail))
                  Toast.makeText(context, "Correo copiado", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier
                  .size(48.dp)
                  .testTag("pending_copy_email_button"),
              ) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copiar correo")
              }
            }
          }

          Text(
            text = "La pantalla se actualizará automáticamente en cuanto un Administrativo te asigne categoría o proyecto.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
          )

          Button(
            onClick = {
              viewModel.retryProjectsSync()
              Toast.makeText(context, "Verificando ficha y proyectos...", Toast.LENGTH_SHORT).show()
            },
            enabled = !isMutating,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("pending_retry_sync_button"),
            shape = RoundedCornerShape(14.dp),
          ) {
            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Verificar asignación ahora")
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          OutlinedButton(
            onClick = {
              importBackupJsonLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
            },
            enabled = !isMutating,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("pending_import_backup_button"),
            shape = RoundedCornerShape(14.dp),
          ) {
            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Recuperar desde respaldo (.json)")
          }

          OutlinedButton(
            onClick = { showSignOutConfirm = true },
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("pending_sign_out_button"),
            shape = RoundedCornerShape(14.dp),
          ) {
            Icon(Icons.AutoMirrored.Rounded.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Cerrar sesión")
          }
        }
      }
    }
  }

  importedBackupBundle?.let { bundle ->
    val summary = remember(bundle) { bundle.summary() }
    AlertDialog(
      onDismissRequest = { importedBackupBundle = null },
      title = { Text("Recuperar desde archivo") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            text = "${summary.projectCount} proyectos · ${summary.taskCount} turbinas/palas · ${summary.attendanceCount} asistencias · ${summary.crewCount} cuadrillas · ${summary.workerProfileCount} fichas",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
          )
          BackupRestoreModeSelector(
            selected = importedRestoreMode,
            onSelect = { importedRestoreMode = it },
          )
        }
      },
      confirmButton = {
        Button(
          onClick = {
            viewModel.restoreBackupBundle(bundle, importedRestoreMode) {
              importedBackupBundle = null
            }
          },
          enabled = !isMutating,
          modifier = Modifier.testTag("pending_confirm_import_backup_button"),
        ) {
          Text(if (isMutating) "Recuperando..." else "Recuperar ahora")
        }
      },
      dismissButton = {
        TextButton(onClick = { importedBackupBundle = null }) {
          Text("Cancelar")
        }
      },
    )
  }

  if (showSignOutConfirm) {
    AlertDialog(
      onDismissRequest = { showSignOutConfirm = false },
      title = { Text("Cerrar sesión") },
      text = { Text("¿Deseas salir para iniciar con otra cuenta Google?") },
      confirmButton = {
        TextButton(
          onClick = {
            showSignOutConfirm = false
            signOut(credentialManager, scope)
          },
        ) {
          Text("Cerrar sesión", color = MaterialTheme.colorScheme.error)
        }
      },
      dismissButton = {
        TextButton(onClick = { showSignOutConfirm = false }) {
          Text("Cancelar")
        }
      },
    )
  }
}
