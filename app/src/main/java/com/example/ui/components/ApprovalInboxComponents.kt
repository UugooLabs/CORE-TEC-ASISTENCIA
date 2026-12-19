package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.ApprovalStatus
import com.example.model.AttendanceApprovalRequest
import com.example.model.AttendanceModality
import com.example.model.AttendanceWorkType
import com.example.model.STANDALONE_BODEGA_PROJECT_ID
import com.example.model.STANDALONE_OFICINA_PROJECT_ID
import com.example.model.formatCoordinatesLabel
import com.example.model.isStandaloneAttendanceProjectId
import com.example.ui.HighlightedEntryExitRow
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.SafetyAmber
import com.example.ui.theme.SafetyAmberDark
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ApprovalInboxCard(
  pendingRequests: List<AttendanceApprovalRequest>,
  historyRequests: List<AttendanceApprovalRequest>,
  mySubmittedRequests: List<AttendanceApprovalRequest>,
  canManageInbox: Boolean,
  isCorporateAdminOnly: Boolean,
  isAdminForProject: (String) -> Boolean,
  expanded: Boolean,
  onToggleExpanded: () -> Unit,
  historyExpanded: Boolean,
  onToggleHistory: () -> Unit,
  showLocationSummary: Boolean = false,
  isMutating: Boolean,
  onApprove: (AttendanceApprovalRequest) -> Unit,
  onReject: (AttendanceApprovalRequest) -> Unit,
  pendingLocalIds: Set<String> = emptySet(),
  todayKey: String = "",
  modifier: Modifier = Modifier,
) {
  var historyScopeFilter by remember { mutableStateOf("ALL") }
  val filteredHistoryRequests = remember(historyRequests, historyScopeFilter) {
    val base = when (historyScopeFilter) {
      "PROYECTO" -> historyRequests.filter { req ->
        !isStandaloneAttendanceProjectId(req.projectId) &&
          req.resolvedWorkType != AttendanceWorkType.OFICINA &&
          req.resolvedWorkType != AttendanceWorkType.BODEGA
      }
      "OFICINA" -> historyRequests.filter { req ->
        req.projectId == STANDALONE_OFICINA_PROJECT_ID ||
          req.resolvedWorkType == AttendanceWorkType.OFICINA
      }
      "BODEGA" -> historyRequests.filter { req ->
        req.projectId == STANDALONE_BODEGA_PROJECT_ID ||
          req.resolvedWorkType == AttendanceWorkType.BODEGA
      }
      else -> historyRequests
    }
    base.take(25)
  }
  val olderPendingCount = remember(pendingRequests, todayKey) {
    if (todayKey.isBlank()) 0
    else pendingRequests.count { it.dateKey.isNotBlank() && it.dateKey < todayKey }
  }
  val isDark = LocalIsDarkTheme.current
  val amberColor = if (isDark) SafetyAmberDark else SafetyAmber

  Card(
    modifier = modifier
      .fillMaxWidth()
      .testTag("approval_inbox_card"),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = BorderStroke(
      width = if (pendingRequests.isNotEmpty()) 1.5.dp else 1.dp,
      color = if (pendingRequests.isNotEmpty()) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.7f)
      } else {
        MaterialTheme.colorScheme.outlineVariant
      },
    ),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(16.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .minimumInteractiveComponentSize()
          .clickable(onClick = onToggleExpanded)
          .testTag("toggle_approval_inbox_card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(8.dp),
          modifier = Modifier.weight(1f),
        ) {
          Icon(
            imageVector = Icons.Rounded.Inbox,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
          )
          Text(
            text = when {
              canManageInbox -> "Bandeja (${pendingRequests.size})"
              isCorporateAdminOnly -> "Mis Confirmaciones (${mySubmittedRequests.size})"
              else -> "Mis Solicitudes (${mySubmittedRequests.size})"
            },
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (pendingRequests.isNotEmpty()) {
            Surface(
              color = MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(10.dp),
            ) {
              Text(
                text = "${pendingRequests.size} pend.",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
              )
            }
          }
          Icon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = if (expanded) "Plegar bandeja" else "Desplegar bandeja",
          )
        }
      }

      if (canManageInbox && olderPendingCount > 0) {
        Surface(
          color = amberColor.copy(alpha = 0.14f),
          shape = RoundedCornerShape(10.dp),
          border = BorderStroke(1.dp, amberColor.copy(alpha = 0.35f)),
          modifier = Modifier.testTag("inbox_older_pending_badge"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.History,
              contentDescription = null,
              tint = amberColor,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = "$olderPendingCount de días anteriores",
              style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
              color = amberColor,
            )
          }
        }
      }

      AnimatedVisibility(visible = expanded) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          if (canManageInbox) {
            if (pendingRequests.isEmpty()) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = "Sin solicitudes pendientes.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(12.dp),
                )
              }
            } else {
              pendingRequests.forEach { req ->
                val canResolve = isAdminForProject(req.projectId)
                val isQueuedOffline = req.id in pendingLocalIds
                val isPriorDay = todayKey.isNotBlank() &&
                  req.dateKey.isNotBlank() &&
                  req.dateKey < todayKey
                ApprovalRequestRow(
                  request = req,
                  canResolve = canResolve,
                  isQueuedOffline = isQueuedOffline,
                  isPriorDay = isPriorDay,
                  showLocationSummary = showLocationSummary,
                  isMutating = isMutating,
                  onApprove = { onApprove(req) },
                  onReject = { onReject(req) },
                )
              }
            }

            if (historyRequests.isNotEmpty()) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .minimumInteractiveComponentSize()
                  .clickable(onClick = onToggleHistory)
                  .padding(top = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                Text(
                  text = "Historial reciente (${filteredHistoryRequests.size})",
                  style = MaterialTheme.typography.labelLarge,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Icon(
                  imageVector = if (historyExpanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                  contentDescription = if (historyExpanded) "Ocultar historial" else "Mostrar historial",
                  tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              AnimatedVisibility(visible = historyExpanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                  FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    listOf(
                      "ALL" to "Todos",
                      "PROYECTO" to "Proyecto",
                      "OFICINA" to "Oficina",
                      "BODEGA" to "Bodega",
                    ).forEach { (key, label) ->
                      FilterChip(
                        selected = historyScopeFilter == key,
                        onClick = { historyScopeFilter = key },
                        label = { Text(label) },
                        modifier = Modifier.testTag("inbox_history_filter_${key.lowercase()}"),
                      )
                    }
                  }
                  if (filteredHistoryRequests.isEmpty()) {
                    Text(
                      text = "Sin solicitudes resueltas en este filtro.",
                      style = MaterialTheme.typography.bodySmall,
                      color = MaterialTheme.colorScheme.onSurfaceVariant,
                      modifier = Modifier.padding(vertical = 4.dp),
                    )
                  } else {
                    filteredHistoryRequests.forEach { req ->
                      ApprovalRequestStatusRow(request = req)
                    }
                  }
                }
              }
            }
          }

          if (mySubmittedRequests.isEmpty() && !canManageInbox) {
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Text(
                text = if (isCorporateAdminOnly) {
                  "Sin confirmaciones."
                } else {
                  "Sin solicitudes."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(12.dp),
              )
            }
          } else if (mySubmittedRequests.isNotEmpty() && !canManageInbox) {
            mySubmittedRequests.forEach { req ->
              ApprovalRequestStatusRow(request = req)
            }
          } else if (mySubmittedRequests.isNotEmpty() && mySubmittedRequests.any { it.resolvedType.requiresAdminOnly && !isAdminForProject(it.projectId) }) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(
              text = "Mis solicitudes para Administrativo",
              style = MaterialTheme.typography.labelLarge,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            mySubmittedRequests
              .filter { it.resolvedType.requiresAdminOnly && !isAdminForProject(it.projectId) }
              .forEach { req -> ApprovalRequestStatusRow(request = req) }
          }
        }
      }
    }
  }
}

@Composable
fun ApprovalRequestRow(
  request: AttendanceApprovalRequest,
  canResolve: Boolean,
  isQueuedOffline: Boolean = false,
  isPriorDay: Boolean = false,
  showLocationSummary: Boolean = false,
  isMutating: Boolean,
  onApprove: () -> Unit,
  onReject: () -> Unit,
) {
  val isEditOrDelete = request.resolvedType.requiresAdminOnly
  val gpsLabel = if (showLocationSummary) formatCoordinatesLabel(request.latitude, request.longitude) else null
  val isDark = LocalIsDarkTheme.current
  val amberColor = if (isDark) SafetyAmberDark else SafetyAmber

  Surface(
    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    modifier = Modifier
      .fillMaxWidth()
      .testTag("approval_request_${request.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxWidth()
        .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Surface(
            color = if (isEditOrDelete) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(6.dp),
          ) {
            Text(
              text = request.resolvedType.label,
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = if (isEditOrDelete) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onPrimaryContainer,
              modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            )
          }
          if (isPriorDay) {
            Surface(
              color = amberColor.copy(alpha = 0.16f),
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(
                text = "Día anterior",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = amberColor,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
              )
            }
          }
        }
        Text(
          text = request.displayDate,
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
        )
      }

      val projLabel = listOfNotNull(
        request.projectCode.takeIf { it.isNotBlank() },
        request.projectName.takeIf { it.isNotBlank() },
      ).joinToString(" · ")
      Text(
        text = "${request.targetUserName.ifBlank { request.targetUserEmail }} · $projLabel",
        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
      if (request.resolvedWorkType == AttendanceWorkType.CASA) {
        Text(
          text = "001 · En casa",
          style = MaterialTheme.typography.bodySmall,
        )
      } else {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          HighlightedEntryExitRow(
            entryTime = request.entryTime,
            exitTime = request.exitTime,
            lunchTime = request.lunchTime,
            modifier = Modifier.weight(1f, fill = false),
          )
          if (request.resolvedWorkType == AttendanceWorkType.PROYECTO && request.resolvedModality == AttendanceModality.STANDBY) {
            Text(
              text = "Standby",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
              color = MaterialTheme.colorScheme.tertiary,
            )
          }
        }
      }
      if (request.originalSummary.isNotBlank()) {
        Text(
          text = request.originalSummary,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.primary,
        )
      }
      if (request.note.isNotBlank()) {
        Text(
          text = request.note,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Text(
        text = buildString {
          append("${request.requesterName.ifBlank { request.requesterEmail }} (${request.resolvedRequesterRole.shortLabel})")
          if (gpsLabel != null) append(" · GPS: $gpsLabel")
        },
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      if (isQueuedOffline) {
        Surface(
          color = amberColor.copy(alpha = 0.16f),
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, amberColor.copy(alpha = 0.4f)),
          modifier = Modifier
            .fillMaxWidth()
            .testTag("queued_offline_${request.id}"),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.CloudOff,
              contentDescription = null,
              tint = amberColor,
              modifier = Modifier.size(16.dp),
            )
            Text(
              text = "En cola offline (pendiente de sincronizar)",
              style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
              color = amberColor,
            )
          }
        }
      }

      if (canResolve) {
        val actionsEnabled = !isMutating && !isQueuedOffline
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = onReject,
            enabled = actionsEnabled,
            colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("reject_request_${request.id}"),
          ) {
            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Rechazar")
          }
          Button(
            onClick = onApprove,
            enabled = actionsEnabled,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("approve_request_${request.id}"),
          ) {
            Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(4.dp))
            Text("Aprobar")
          }
        }
      } else {
        Surface(
          color = MaterialTheme.colorScheme.surfaceVariant,
          shape = RoundedCornerShape(8.dp),
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Lock,
              contentDescription = null,
              modifier = Modifier.size(14.dp),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "Requiere Administrativo",
              style = MaterialTheme.typography.labelSmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }
      }
    }
  }
}

@Composable
fun ApprovalRequestStatusRow(
  request: AttendanceApprovalRequest,
) {
  val status = request.resolvedStatus
  val statusColor = when (status) {
    ApprovalStatus.APPROVED -> MaterialTheme.colorScheme.primary
    ApprovalStatus.REJECTED -> MaterialTheme.colorScheme.error
    ApprovalStatus.PENDING -> MaterialTheme.colorScheme.tertiary
  }
  val resolverText = remember(
    request.resolvedByName,
    request.resolvedByEmail,
    request.resolvedByRole,
    request.resolvedAtMillis,
    status,
  ) {
    if (status == ApprovalStatus.PENDING) ""
    else {
      val actor = request.resolvedByName.ifBlank { request.resolvedByEmail.substringBefore("@") }
      val roleSuffix = request.resolvedByRoleLabel.takeIf { it.isNotBlank() }?.let { " ($it)" }.orEmpty()
      val timeSuffix = request.resolvedAtMillis.takeIf { it > 0L }?.let { " · ${formatApprovalTimestamp(it)}" }.orEmpty()
      val action = if (status == ApprovalStatus.APPROVED) "Aprobado" else "Rechazado"
      if (actor.isNotBlank()) "$action por $actor$roleSuffix$timeSuffix" else ""
    }
  }
  Surface(
    color = if (status == ApprovalStatus.REJECTED) {
      MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.28f)
    } else {
      MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
    },
    shape = RoundedCornerShape(12.dp),
    border = if (status == ApprovalStatus.REJECTED) {
      BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.35f))
    } else null,
    modifier = Modifier
      .fillMaxWidth()
      .testTag("approval_history_${request.id}"),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 8.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = "${request.resolvedType.label} · ${request.displayDate}",
          style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        Text(
          text = "${request.targetUserName.ifBlank { request.targetUserEmail }} · ${request.projectName}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (resolverText.isNotBlank()) {
          Text(
            text = resolverText,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        if (status == ApprovalStatus.REJECTED && request.resolutionNote.isNotBlank()) {
          Text(
            text = "Motivo: ${request.resolutionNote}",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
            color = MaterialTheme.colorScheme.error,
          )
        }
      }
      Surface(
        color = statusColor.copy(alpha = 0.14f),
        shape = RoundedCornerShape(8.dp),
      ) {
        Text(
          text = status.label,
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
          color = statusColor,
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
      }
    }
  }
}

@Composable
fun RejectApprovalRequestDialog(
  request: AttendanceApprovalRequest,
  reasonText: String,
  onReasonChange: (String) -> Unit,
  onDismiss: () -> Unit,
  onConfirmReject: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Rechazar solicitud") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          text = "${request.resolvedType.label} · ${request.targetUserName.ifBlank { request.targetUserEmail }} · ${request.displayDate}",
          style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
        )
        OutlinedTextField(
          value = reasonText,
          onValueChange = { if (it.length <= 150) onReasonChange(it) },
          label = { Text("Motivo del rechazo (opcional)") },
          placeholder = { Text("Ej. Horario fuera de turno o parque incorrecto") },
          maxLines = 3,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("reject_reason_input"),
        )
      }
    },
    confirmButton = {
      Button(
        onClick = onConfirmReject,
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        modifier = Modifier
          .height(48.dp)
          .testTag("confirm_reject_request_button"),
      ) {
        Text("Confirmar rechazo")
      }
    },
    dismissButton = {
      TextButton(
        onClick = onDismiss,
        modifier = Modifier.height(48.dp),
      ) {
        Text("Cancelar")
      }
    },
  )
}

private fun formatApprovalTimestamp(millis: Long): String {
  val fmt = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
  return fmt.format(Date(millis))
}
