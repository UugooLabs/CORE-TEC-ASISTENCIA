package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AdminPanelSettings
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GroupAdd
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NotificationsOff
import androidx.compose.material.icons.rounded.PersonRemove
import androidx.compose.material.icons.rounded.SupervisorAccount
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.AdminTier
import com.example.model.CollaboratorRole
import com.example.model.Project
import com.example.model.WorkerProfile
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun CollaboratorsSheet(
  project: Project,
  currentUserId: String,
  currentUserEmail: String,
  isSaving: Boolean,
  workerProfiles: List<WorkerProfile> = emptyList(),
  canManageTeam: Boolean = project.isAdmin(currentUserEmail, currentUserId),
  onDismiss: () -> Unit,
  onInvite: (email: String, role: CollaboratorRole, adminTier: AdminTier) -> Unit,
  onChangeRole: (email: String, role: CollaboratorRole, adminTier: AdminTier) -> Unit,
  onRemoveMember: (email: String) -> Unit,
  onToggleAttendanceExempt: (email: String, exempt: Boolean) -> Unit = { _, _ -> },
) {
  val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
  val sheetProperties = rememberImeSafeBottomSheetProperties()
  val isAdmin = canManageTeam
  var inviteEmail by remember { mutableStateOf("") }
  var inviteRole by remember { mutableStateOf(CollaboratorRole.EDITOR) }
  var inviteAdminTier by remember { mutableStateOf(AdminTier.NORMAL) }

  ModalBottomSheet(
    onDismissRequest = onDismiss,
    sheetState = sheetState,
    properties = sheetProperties,
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .imePadding()
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 20.dp)
        .padding(bottom = 28.dp),
      verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
          text = "Equipo y rangos",
          style = MaterialTheme.typography.headlineMedium,
        )
        Text(
          text = project.name,
          style = MaterialTheme.typography.titleMedium,
          color = MaterialTheme.colorScheme.primary,
        )
        if (!isAdmin) {
          Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
              Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = "Solo lectura",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
        }
      }

      if (isAdmin) {
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
          shape = RoundedCornerShape(16.dp),
          border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Text(
              text = "Invitar colaborador",
              style = MaterialTheme.typography.titleMedium,
            )
            val memberSet = remember(project.memberEmails) {
              project.memberEmails.map { it.trim().lowercase(Locale.ROOT) }.toSet()
            }
            val invitableFichas = remember(workerProfiles, memberSet) {
              workerProfiles.filter {
                it.normalizedEmail.contains("@") && it.normalizedEmail !in memberSet
              }
            }
            if (invitableFichas.isNotEmpty()) {
              Text(
                text = "Seleccionar desde Fichas de Perfil",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                invitableFichas.forEach { ficha ->
                  val selected = inviteEmail.trim().equals(ficha.normalizedEmail, ignoreCase = true)
                  FilterChip(
                    selected = selected,
                    onClick = {
                      inviteEmail = ficha.normalizedEmail
                      inviteRole = ficha.resolvedRole
                      inviteAdminTier = ficha.resolvedAdminTier
                    },
                    leadingIcon = {
                      UserAvatar(
                        photoUrl = ficha.photoUrl,
                        displayName = ficha.bestDisplayName(),
                        email = ficha.normalizedEmail,
                        size = 20.dp,
                      )
                    },
                    label = {
                      Text(
                        text = "${ficha.bestDisplayName()} · ${ficha.resolvedRole.shortLabel}",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    modifier = Modifier.testTag("invite_ficha_chip_${ficha.normalizedEmail}"),
                  )
                }
              }
            }

            OutlinedTextField(
              value = inviteEmail,
              onValueChange = { if (it.length <= 120) inviteEmail = it },
              label = { Text("Correo de Google") },
              placeholder = { Text("tecnico@gmail.com") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("invite_email_input"),
            )

            Text(
              text = "Rango del colaborador",
              style = MaterialTheme.typography.labelLarge,
            )

            RoleSegmentedSelector(
              selectedRole = inviteRole,
              enabled = !isSaving,
              onSelectRole = { inviteRole = it },
              tagPrefix = "invite_role",
            )

            if (inviteRole == CollaboratorRole.ADMIN) {
              AdminTierSelector(
                selectedTier = inviteAdminTier,
                enabled = !isSaving,
                onSelectTier = { inviteAdminTier = it },
                tagPrefix = "invite_admin_tier",
              )
            }

            Text(
              text = roleDescription(inviteRole, inviteAdminTier),
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            Button(
              onClick = {
                val trimmed = inviteEmail.trim()
                if (trimmed.contains("@")) {
                  onInvite(trimmed, inviteRole, inviteAdminTier)
                  inviteEmail = ""
                }
              },
              enabled = inviteEmail.trim().contains("@") && !isSaving,
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("confirm_invite_button"),
            ) {
              Icon(Icons.Rounded.GroupAdd, contentDescription = null)
              Spacer(modifier = Modifier.width(8.dp))
              Text(if (isSaving) "Guardando..." else "Agregar al proyecto")
            }
          }
        }
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

      Text(
        text = "Integrantes (${project.memberEmails.size})",
        style = MaterialTheme.typography.titleMedium,
      )

      val profilesByEmail = project.memberProfiles.associateBy {
        it.email.trim().lowercase(Locale.ROOT)
      }
      val fichasByEmail = workerProfiles.associateBy { it.normalizedEmail }

      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        project.memberEmails.forEach { rawEmail ->
          val email = rawEmail.trim().lowercase(Locale.ROOT)
          val profile = profilesByEmail[email]
          val ficha = fichasByEmail[email]
          val resolvedName = ficha?.displayName?.takeIf { it.isNotBlank() }
            ?: profile?.displayName?.takeIf { it.isNotBlank() }
            ?: email.substringBefore("@")
          val resolvedPhoto = ficha?.photoUrl?.takeIf { it.isNotBlank() }
            ?: profile?.photoUrl.orEmpty()
          val isMemberOwner = email.equals(project.ownerEmail, ignoreCase = true)
          val role = project.roleForEmail(email)
          val memberAdminTier = project.adminTierForEmail(email)
            ?: ficha?.resolvedAdminTier
            ?: AdminTier.NORMAL
          val isAttendanceExempt = project.isAttendanceExempt(email)

          val roleIcon = when (role) {
            CollaboratorRole.OWNER, CollaboratorRole.ADMIN -> Icons.Rounded.AdminPanelSettings
            CollaboratorRole.SUPERVISOR -> Icons.Rounded.SupervisorAccount
            CollaboratorRole.EDITOR -> Icons.Rounded.Edit
            CollaboratorRole.BODEGUERO -> Icons.Rounded.Warehouse
            CollaboratorRole.VIEWER -> Icons.Rounded.Lock
          }
          val roleTint = when (role) {
            CollaboratorRole.OWNER, CollaboratorRole.ADMIN -> MaterialTheme.colorScheme.primary
            CollaboratorRole.SUPERVISOR -> MaterialTheme.colorScheme.secondary
            CollaboratorRole.EDITOR -> MaterialTheme.colorScheme.tertiary
            CollaboratorRole.BODEGUERO -> MaterialTheme.colorScheme.secondary
            CollaboratorRole.VIEWER -> MaterialTheme.colorScheme.onSurfaceVariant
          }

          Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(14.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
          ) {
            Column(
              modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
              verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
              ) {
                UserAvatar(
                  photoUrl = resolvedPhoto,
                  displayName = resolvedName,
                  email = email,
                  size = 42.dp,
                )

                Column(
                  modifier = Modifier.weight(1f),
                  verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                  Text(
                    text = resolvedName,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Text(
                    text = email,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    Icon(
                      imageVector = roleIcon,
                      contentDescription = null,
                      tint = roleTint,
                      modifier = Modifier.size(14.dp),
                    )
                    Text(
                      text = if (role.isAdminRole) {
                        "${role.label} · ${memberAdminTier.shortLabel}"
                      } else {
                        role.label
                      },
                      style = MaterialTheme.typography.labelSmall,
                      color = roleTint,
                    )
                    if (isAttendanceExempt) {
                      Spacer(modifier = Modifier.width(4.dp))
                      Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(6.dp),
                      ) {
                        Text(
                          text = "No marca asist.",
                          style = MaterialTheme.typography.labelSmall,
                          color = MaterialTheme.colorScheme.onSecondaryContainer,
                          modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp),
                        )
                      }
                    }
                  }
                }

                if (isAdmin && !isMemberOwner) {
                  IconButton(
                    onClick = { onRemoveMember(email) },
                    enabled = !isSaving,
                    modifier = Modifier.size(48.dp),
                  ) {
                    Icon(
                      imageVector = Icons.Rounded.PersonRemove,
                      contentDescription = "Quitar a $email",
                      tint = MaterialTheme.colorScheme.error,
                    )
                  }
                }
              }

              if (isAdmin && !isMemberOwner) {
                RoleSegmentedSelector(
                  selectedRole = role,
                  enabled = !isSaving,
                  onSelectRole = { newRole ->
                    if (newRole != role) {
                      onChangeRole(email, newRole, memberAdminTier)
                    }
                  },
                  tagPrefix = "member_role_$email",
                )
                if (role == CollaboratorRole.ADMIN) {
                  AdminTierSelector(
                    selectedTier = memberAdminTier,
                    enabled = !isSaving,
                    onSelectTier = { newTier ->
                      if (newTier != memberAdminTier) {
                        onChangeRole(email, CollaboratorRole.ADMIN, newTier)
                      }
                    },
                    tagPrefix = "member_tier_$email",
                  )
                }
              }

              if (isAdmin) {
                FilterChip(
                  selected = isAttendanceExempt,
                  enabled = !isSaving,
                  onClick = { onToggleAttendanceExempt(email, !isAttendanceExempt) },
                  leadingIcon = {
                    Icon(
                      imageVector = Icons.Rounded.NotificationsOff,
                      contentDescription = null,
                      modifier = Modifier.size(16.dp),
                    )
                  },
                  label = { Text("No marca asistencia en este proyecto") },
                  modifier = Modifier.testTag("member_attendance_exempt_toggle_$email"),
                )
              }
            }
          }
        }
      }

      TextButton(
        onClick = onDismiss,
        modifier = Modifier
          .align(Alignment.End)
          .height(48.dp),
      ) {
        Text("Cerrar")
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RoleSegmentedSelector(
  selectedRole: CollaboratorRole,
  enabled: Boolean,
  onSelectRole: (CollaboratorRole) -> Unit,
  tagPrefix: String,
) {
  val roles = CollaboratorRole.assignableRoles
  Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
    roles.chunked(2).forEach { pair ->
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        pair.forEach { role ->
          val isSelected = selectedRole == role
          FilterChip(
            selected = isSelected,
            onClick = { onSelectRole(role) },
            enabled = enabled,
            label = {
              Text(
                text = role.shortLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
              )
            },
            modifier = Modifier
              .weight(1f)
              .height(44.dp)
              .testTag("${tagPrefix}_${role.name}"),
          )
        }
        if (pair.size == 1) {
          Spacer(modifier = Modifier.weight(1f))
        }
      }
    }
  }
}

@Composable
private fun AdminTierSelector(
  selectedTier: AdminTier,
  enabled: Boolean,
  onSelectTier: (AdminTier) -> Unit,
  tagPrefix: String,
) {
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Text(
      text = "Nivel Administrativo",
      style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
      color = MaterialTheme.colorScheme.primary,
    )
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      AdminTier.entries.forEach { tier ->
        FilterChip(
          selected = selectedTier == tier,
          onClick = { onSelectTier(tier) },
          enabled = enabled,
          colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
          ),
          label = {
            Text(
              text = tier.shortLabel,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          },
          modifier = Modifier
            .weight(1f)
            .testTag("${tagPrefix}_${tier.name}"),
        )
      }
    }
  }
}

private fun roleDescription(role: CollaboratorRole, tier: AdminTier): String = when (role) {
  CollaboratorRole.OWNER, CollaboratorRole.ADMIN -> when (tier) {
    AdminTier.PLATINUM -> "Platinum · Control total y rotación de roles"
    AdminTier.CORPORATE -> "Corporativo · Bandeja y asistencia (sin Proyectos)"
    AdminTier.NORMAL -> "Gold · Gestión de equipo, avances y aprobaciones"
  }
  CollaboratorRole.SUPERVISOR ->
    "Supervisor · Avances y aprobación de ingresos"
  CollaboratorRole.EDITOR ->
    "Técnico · Marca avances en unidades"
  CollaboratorRole.BODEGUERO ->
    "Bodeguero · Inventario y bodega"
  CollaboratorRole.VIEWER ->
    "Invitado · Solo lectura"
}
