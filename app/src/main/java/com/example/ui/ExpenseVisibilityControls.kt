package com.example.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.CollaboratorDirectoryEntry
import com.example.model.WorkerProfile
import com.example.model.WorkspaceExpenseSettings
import com.example.ui.components.UserAvatar
import java.util.Locale

private data class ExpenseVisibilityUserTarget(
  val email: String,
  val displayName: String,
  val photoUrl: String,
)

@Composable
fun ExpenseVisibilitySettingsCard(
  settings: WorkspaceExpenseSettings,
  isMutating: Boolean,
  onOpenConfigure: () -> Unit,
) {
  val enabledOverrides = settings.expenseEnabledByUser.count { it.value }
  val disabledOverrides = settings.expenseEnabledByUser.count { !it.value }
  val statusHeadline = if (settings.expenseSectionEnabled) {
    if (disabledOverrides > 0) {
      "Visible globalmente ($disabledOverrides usuario(s) oculto(s))"
    } else {
      "Visible para todos los usuarios"
    }
  } else {
    if (enabledOverrides > 0) {
      "Oculta globalmente ($enabledOverrides usuario(s) habilitado(s))"
    } else {
      "Oculta para todos los usuarios"
    }
  }

  Card(
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("platinum_expense_visibility_card"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = if (settings.expenseSectionEnabled) {
            MaterialTheme.colorScheme.primaryContainer
          } else {
            MaterialTheme.colorScheme.errorContainer
          },
          modifier = Modifier.size(40.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = if (settings.expenseSectionEnabled) {
                Icons.Rounded.Visibility
              } else {
                Icons.Rounded.VisibilityOff
              },
              contentDescription = null,
              tint = if (settings.expenseSectionEnabled) {
                MaterialTheme.colorScheme.onPrimaryContainer
              } else {
                MaterialTheme.colorScheme.onErrorContainer
              },
            )
          }
        }
        Column(modifier = Modifier.weight(1f)) {
          Text(
            text = "Visibilidad Rendición de Gastos (Platinum)",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          )
          Text(
            text = statusHeadline,
            style = MaterialTheme.typography.labelSmall,
            color = if (settings.expenseSectionEnabled) {
              MaterialTheme.colorScheme.primary
            } else {
              MaterialTheme.colorScheme.error
            },
          )
        }
      }

      Text(
        text = "Muestra u oculta Rendición de Gastos para todo el equipo o habilita usuarios específicos en APK y Web.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Button(
        onClick = onOpenConfigure,
        enabled = !isMutating,
        modifier = Modifier
          .fillMaxWidth()
          .height(48.dp)
          .testTag("open_expense_visibility_dialog_button"),
        shape = RoundedCornerShape(12.dp),
      ) {
        Icon(
          imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text("Configurar visibilidad (Todos / Usuario)")
      }
    }
  }
}

@Composable
fun ExpenseVisibilitySettingsDialog(
  initialSettings: WorkspaceExpenseSettings,
  workerProfiles: List<WorkerProfile>,
  collaborators: List<CollaboratorDirectoryEntry>,
  isMutating: Boolean,
  onDismiss: () -> Unit,
  onSave: (WorkspaceExpenseSettings) -> Unit,
) {
  var draftSettings by remember(initialSettings) { mutableStateOf(initialSettings) }
  var selectedTargetEmail by remember { mutableStateOf<String?>(null) }

  val userTargets = remember(workerProfiles, collaborators) {
    val byEmail = linkedMapOf<String, ExpenseVisibilityUserTarget>()
    workerProfiles.forEach { wp ->
      val em = wp.normalizedEmail
      if (em.contains("@")) {
        byEmail[em] = ExpenseVisibilityUserTarget(
          email = em,
          displayName = wp.bestDisplayName().ifBlank { em.substringBefore("@") },
          photoUrl = wp.photoUrl,
        )
      }
    }
    collaborators.forEach { col ->
      val em = col.email.trim().lowercase(Locale.ROOT)
      if (em.contains("@")) {
        val prev = byEmail[em]
        byEmail[em] = ExpenseVisibilityUserTarget(
          email = em,
          displayName = prev?.displayName?.ifBlank { col.displayName } ?: col.displayName.ifBlank { em.substringBefore("@") },
          photoUrl = prev?.photoUrl?.ifBlank { col.photoUrl } ?: col.photoUrl,
        )
      }
    }
    byEmail.values.sortedBy { it.displayName.lowercase(Locale.ROOT) }
  }

  val selectedUser = remember(selectedTargetEmail, userTargets) {
    val em = selectedTargetEmail ?: return@remember null
    userTargets.firstOrNull { it.email == em }
  }

  val currentToggleChecked = remember(draftSettings, selectedTargetEmail) {
    val em = selectedTargetEmail
    if (em.isNullOrBlank()) {
      draftSettings.expenseSectionEnabled
    } else {
      draftSettings.isExpenseSectionVisibleFor(em)
    }
  }

  AlertDialog(
    onDismissRequest = { if (!isMutating) onDismiss() },
    title = {
      Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text("Visibilidad Rendición de Gastos")
        Text(
          text = selectedUser?.displayName ?: "Todos (Global)",
          style = MaterialTheme.typography.labelMedium,
          color = MaterialTheme.colorScheme.primary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
    },
    text = {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          val isAllSelected = selectedTargetEmail == null
          val allDotColor = if (draftSettings.expenseSectionEnabled) {
            MaterialTheme.colorScheme.primary
          } else {
            MaterialTheme.colorScheme.error
          }
          Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(3.dp),
            modifier = Modifier
              .width(64.dp)
              .clip(RoundedCornerShape(12.dp))
              .clickable { selectedTargetEmail = null }
              .padding(vertical = 4.dp, horizontal = 2.dp)
              .testTag("expense_visibility_profile_all"),
          ) {
            Box(
              modifier = Modifier.size(48.dp),
              contentAlignment = Alignment.Center,
            ) {
              Surface(
                shape = CircleShape,
                color = if (isAllSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                border = BorderStroke(
                  width = if (isAllSelected) 2.dp else 1.dp,
                  color = if (isAllSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                ),
                modifier = Modifier.size(44.dp),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Text(
                    text = "Todos",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (isAllSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
              Box(
                modifier = Modifier
                  .align(Alignment.BottomEnd)
                  .size(12.dp)
                  .clip(CircleShape)
                  .background(allDotColor)
                  .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
              )
            }
            Text(
              text = "Global",
              style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = if (isAllSelected) FontWeight.Bold else FontWeight.Medium,
              ),
              color = if (isAllSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }

          userTargets.forEach { target ->
            val isSel = selectedTargetEmail == target.email
            val userVisible = draftSettings.isExpenseSectionVisibleFor(target.email)
            val dotColor = if (userVisible) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            Column(
              horizontalAlignment = Alignment.CenterHorizontally,
              verticalArrangement = Arrangement.spacedBy(3.dp),
              modifier = Modifier
                .width(64.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable { selectedTargetEmail = target.email }
                .padding(vertical = 4.dp, horizontal = 2.dp)
                .testTag("expense_visibility_profile_${target.email}"),
            ) {
              Box(
                modifier = Modifier
                  .size(48.dp)
                  .then(
                    if (isSel) {
                      Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                    } else Modifier
                  ),
                contentAlignment = Alignment.Center,
              ) {
                UserAvatar(
                  photoUrl = target.photoUrl,
                  displayName = target.displayName,
                  email = target.email,
                  size = 42.dp,
                )
                Box(
                  modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(dotColor)
                    .border(1.5.dp, MaterialTheme.colorScheme.surface, CircleShape),
                )
              }
              Text(
                text = target.displayName.substringBefore(" ").ifBlank { target.email.substringBefore("@") },
                style = MaterialTheme.typography.labelSmall.copy(
                  fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                ),
                color = if (isSel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
              )
            }
          }
        }

        Surface(
          shape = RoundedCornerShape(14.dp),
          color = if (currentToggleChecked) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
          } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
          },
          border = BorderStroke(
            width = 1.dp,
            color = if (currentToggleChecked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
          ),
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable {
              draftSettings = draftSettings.withExpenseSectionVisibility(selectedTargetEmail, !currentToggleChecked)
            },
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
              Text(
                text = "Mostrar Rendición de Gastos",
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
              )
              Text(
                text = if (selectedTargetEmail == null) {
                  if (currentToggleChecked) {
                    "Activa por defecto para todo el equipo."
                  } else {
                    "Oculta por defecto (solo la verán usuarios habilitados)."
                  }
                } else {
                  val hasOverride = draftSettings.expenseEnabledByUser.containsKey(selectedTargetEmail)
                  val suffix = if (hasOverride) " · Regla individual" else " · Hereda global"
                  if (currentToggleChecked) "Visible para este usuario$suffix" else "Oculta para este usuario$suffix"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Switch(
              checked = currentToggleChecked,
              onCheckedChange = { checked ->
                draftSettings = draftSettings.withExpenseSectionVisibility(selectedTargetEmail, checked)
              },
              modifier = Modifier.testTag("expense_visibility_switch"),
            )
          }
        }

        if (selectedTargetEmail != null && draftSettings.expenseEnabledByUser.containsKey(selectedTargetEmail)) {
          TextButton(
            onClick = {
              val em = selectedTargetEmail ?: return@TextButton
              val nextMap = draftSettings.expenseEnabledByUser.toMutableMap()
              nextMap.remove(em)
              draftSettings = draftSettings.copy(expenseEnabledByUser = nextMap)
            },
            modifier = Modifier.align(Alignment.End),
          ) {
            Text("Restablecer a regla global")
          }
        }

        OutlinedButton(
          onClick = {
            draftSettings = draftSettings.disabledExpenseSectionForAll()
          },
          colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.6f)),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("disable_expense_section_for_all_button"),
        ) {
          Text("Desactivar para todos")
        }
      }
    },
    confirmButton = {
      Button(
        enabled = !isMutating,
        onClick = { onSave(draftSettings) },
        modifier = Modifier.testTag("save_expense_visibility_button"),
      ) {
        Text(if (isMutating) "Guardando..." else "Guardar")
      }
    },
    dismissButton = {
      TextButton(onClick = onDismiss, enabled = !isMutating) {
        Text("Cancelar")
      }
    },
  )
}
