package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Warehouse
import androidx.compose.material.icons.rounded.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.AdminTier
import com.example.model.AttendanceRecord
import com.example.model.CollaboratorDirectoryEntry
import com.example.model.CollaboratorRole
import com.example.model.OvertimePolicy
import com.example.model.Project
import com.example.model.WorkerProfile
import com.example.model.WorkerProjectAssignment
import com.example.model.computeUserMonthlyProfileStats
import com.example.model.formatDurationMinutes
import com.example.model.formatHoursDecimal
import com.example.model.formatIsoDateShortDisplay
import com.example.model.parseDdMmYyyyToComparableKey
import com.example.model.sanitizeIsoDateKey
import com.example.ui.UserMonthlyProfileContent
import com.example.ui.theme.BodegaAccentDark
import com.example.ui.theme.BodegaAccentLight
import com.example.ui.theme.BodegaBgDark
import com.example.ui.theme.BodegaBgLight
import com.example.ui.theme.CasaAccentDark
import com.example.ui.theme.CasaAccentLight
import com.example.ui.theme.CasaBgDark
import com.example.ui.theme.CasaBgLight
import com.example.ui.theme.CompleteGreenDark
import com.example.ui.theme.CompleteGreenLight
import com.example.ui.theme.ErrorRedBgDark
import com.example.ui.theme.ErrorRedBgLight
import com.example.ui.theme.ErrorRedDark
import com.example.ui.theme.ErrorRedLight
import com.example.ui.theme.HoistAccentDark
import com.example.ui.theme.HoistAccentLight
import com.example.ui.theme.HoistBgDark
import com.example.ui.theme.HoistBgLight
import com.example.ui.theme.LocalIsDarkTheme
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.RepairAccentDark
import com.example.ui.theme.RepairAccentLight
import com.example.ui.theme.RepairBgDark
import com.example.ui.theme.RepairBgLight
import com.example.ui.theme.StandbyAccentDark
import com.example.ui.theme.StandbyAccentLight
import com.example.ui.theme.StandbyBgDark
import com.example.ui.theme.StandbyBgLight
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Compresses a picked image from Android Photo Picker into a compact JPEG data URI
 * safe to store directly inside a Firestore WorkerProfile document (<= 75 KB).
 */
fun encodePickedPhotoToDataUri(context: Context, uri: Uri): String? = runCatching {
  val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  context.contentResolver.openInputStream(uri)?.use { stream ->
    BitmapFactory.decodeStream(stream, null, boundsOptions)
  }
  val srcW = boundsOptions.outWidth
  val srcH = boundsOptions.outHeight
  if (srcW <= 0 || srcH <= 0) return null

  var sampleSize = 1
  while ((srcW / sampleSize) > 400 || (srcH / sampleSize) > 400) {
    sampleSize *= 2
  }
  val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
  val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
    BitmapFactory.decodeStream(stream, null, decodeOptions)
  } ?: return null

  val maxDim = 192
  val scale = minOf(1f, maxDim.toFloat() / max(decoded.width, decoded.height).toFloat())
  val targetW = (decoded.width * scale).roundToInt().coerceAtLeast(32)
  val targetH = (decoded.height * scale).roundToInt().coerceAtLeast(32)
  val scaled = if (decoded.width != targetW || decoded.height != targetH) {
    Bitmap.createScaledBitmap(decoded, targetW, targetH, true).also {
      if (it !== decoded) decoded.recycle()
    }
  } else {
    decoded
  }

  var quality = 78
  var bytes: ByteArray
  do {
    val out = ByteArrayOutputStream()
    scaled.compress(Bitmap.CompressFormat.JPEG, quality, out)
    bytes = out.toByteArray()
    quality -= 12
  } while (bytes.size > 52_000 && quality >= 30)
  scaled.recycle()

  val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
  val dataUri = "data:image/jpeg;base64,$encoded"
  if (dataUri.length <= 79_000) dataUri else null
}.getOrNull()

/**
 * Compact premium card shown in ProfileScreen.
 * Shows ONLY photo + full name (clicking opens the full ficha dialog).
 */
@Composable
fun WorkerProfileListCard(
  profile: WorkerProfile,
  isSelf: Boolean,
  googlePhotoFallback: String = "",
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val roleColors = roleVisualColors(profile.resolvedRole, isDark)
  val displayedPhoto = profile.photoUrl.ifBlank { googlePhotoFallback }

  Card(
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .testTag("worker_profile_card_${profile.normalizedEmail}"),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    border = BorderStroke(
      width = if (isSelf) 1.5.dp else 1.dp,
      color = if (isSelf) roleColors.accent.copy(alpha = 0.65f) else MaterialTheme.colorScheme.outlineVariant,
    ),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 16.dp, vertical = 14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
      Surface(
        shape = CircleShape,
        border = BorderStroke(2.dp, roleColors.accent.copy(alpha = 0.55f)),
        color = roleColors.container,
      ) {
        UserAvatar(
          photoUrl = displayedPhoto,
          displayName = profile.bestDisplayName(),
          email = profile.normalizedEmail,
          size = 54.dp,
          modifier = Modifier.padding(2.dp),
        )
      }

      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = buildString {
            append(profile.bestDisplayName())
            if (isSelf) append(" (Tú)")
          },
          style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (profile.userCode.isNotBlank()) {
          Text(
            text = "Cód. ${profile.userCode}",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = roleColors.accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
      }

      Icon(
        imageVector = Icons.Rounded.ChevronRight,
        contentDescription = "Ver ficha de ${profile.bestDisplayName()}",
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

/**
 * Detailed collaborator ficha card shown under "Fichas de Colaboradores" for admins.
 * Displays photo, full name, email, userCode, role/tier, certifications (IRATA/GWO/Licencia),
 * and assigned projects directly on the card.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CollaboratorFichaDetailCard(
  profile: WorkerProfile,
  participatedProjects: List<Pair<Project, CollaboratorRole>>,
  googlePhotoFallback: String = "",
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val isDark = LocalIsDarkTheme.current
  val effectiveRole = remember(profile, participatedProjects) {
    when {
      participatedProjects.any { it.second.isAdminRole } -> CollaboratorRole.ADMIN
      participatedProjects.any { it.second == CollaboratorRole.SUPERVISOR } -> CollaboratorRole.SUPERVISOR
      participatedProjects.any { it.second == CollaboratorRole.BODEGUERO } -> CollaboratorRole.BODEGUERO
      participatedProjects.any { it.second == CollaboratorRole.EDITOR } -> CollaboratorRole.EDITOR
      profile.role.isNotBlank() -> profile.resolvedRole
      else -> CollaboratorRole.VIEWER
    }
  }
  val roleColors = roleVisualColors(effectiveRole, isDark)
  val displayedPhoto = profile.photoUrl.ifBlank { googlePhotoFallback }
  val roleLabel = if (profile.resolvedRole.isAdminRole) {
    "Administrativo · ${profile.resolvedAdminTier.shortLabel}"
  } else {
    profile.resolvedRole.shortLabel
  }

  val irataAccent = if (isDark) CompleteGreenDark else CompleteGreenLight
  val irataBg = if (isDark) RepairBgDark else RepairBgLight
  val gwoAccent = if (isDark) BodegaAccentDark else BodegaAccentLight
  val gwoBg = if (isDark) BodegaBgDark else BodegaBgLight
  val licenseAccent = if (isDark) HoistAccentDark else HoistAccentLight
  val licenseBg = if (isDark) HoistBgDark else HoistBgLight

  Card(
    modifier = modifier
      .fillMaxWidth()
      .clickable(onClick = onClick)
      .testTag("worker_profile_card_${profile.normalizedEmail}"),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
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
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        Surface(
          shape = CircleShape,
          border = BorderStroke(2.dp, roleColors.accent.copy(alpha = 0.6f)),
          color = roleColors.container,
        ) {
          UserAvatar(
            photoUrl = displayedPhoto,
            displayName = profile.bestDisplayName(),
            email = profile.normalizedEmail,
            size = 54.dp,
            modifier = Modifier.padding(2.dp),
          )
        }

        Column(
          modifier = Modifier.weight(1f),
          verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
          Text(
            text = profile.bestDisplayName(),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Icon(
              imageVector = Icons.Rounded.Email,
              contentDescription = null,
              modifier = Modifier.size(13.dp),
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = profile.normalizedEmail.ifBlank { "Sin correo" },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
          }
          FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
          ) {
            Surface(
              color = roleColors.container,
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, roleColors.accent.copy(alpha = 0.35f)),
            ) {
              Text(
                text = roleLabel,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                color = roleColors.accent,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
              )
            }
            if (profile.userCode.isNotBlank()) {
              Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(
                  text = "Cód. ${profile.userCode}",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            }
            if (profile.temporaryWarehouseKeeper) {
              Surface(
                color = MaterialTheme.colorScheme.tertiaryContainer,
                shape = RoundedCornerShape(8.dp),
              ) {
                Text(
                  text = "Bod. temp",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                  color = MaterialTheme.colorScheme.onTertiaryContainer,
                  modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                )
              }
            }
          }
        }

        Icon(
          imageVector = Icons.Rounded.ChevronRight,
          contentDescription = "Ver ficha de ${profile.bestDisplayName()}",
          tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

      // Certificaciones
      val hasAnyCert = profile.irataLevel.isNotBlank() ||
        profile.gwoCert.isNotBlank() ||
        profile.driverLicense.isNotBlank()

      if (hasAnyCert) {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          if (profile.irataLevel.isNotBlank()) {
            val irataState = renewalExpiryStatus(profile.irataRenewalDate)
            val (fg, bg) = when (irataState) {
              RenewalState.EXPIRED -> (if (isDark) ErrorRedDark else ErrorRedLight) to (if (isDark) ErrorRedBgDark else ErrorRedBgLight)
              RenewalState.SOON -> (if (isDark) HoistAccentDark else HoistAccentLight) to (if (isDark) HoistBgDark else HoistBgLight)
              RenewalState.VALID -> irataAccent to irataBg.copy(alpha = 0.55f)
            }
            Surface(
              color = bg,
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(Icons.Rounded.VerifiedUser, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
                Text(
                  text = buildString {
                    append(profile.irataLevel)
                    if (profile.irataRenewalDate.isNotBlank()) append(" · ${profile.irataRenewalDate}")
                  },
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = fg,
                )
              }
            }
          }

          if (profile.gwoCert.isNotBlank()) {
            val gwoState = renewalExpiryStatus(profile.gwoRenewalDate)
            val (fg, bg) = when (gwoState) {
              RenewalState.EXPIRED -> (if (isDark) ErrorRedDark else ErrorRedLight) to (if (isDark) ErrorRedBgDark else ErrorRedBgLight)
              RenewalState.SOON -> (if (isDark) HoistAccentDark else HoistAccentLight) to (if (isDark) HoistBgDark else HoistBgLight)
              RenewalState.VALID -> gwoAccent to gwoBg.copy(alpha = 0.55f)
            }
            Surface(
              color = bg,
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, fg.copy(alpha = 0.35f)),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = fg, modifier = Modifier.size(13.dp))
                Text(
                  text = buildString {
                    append(profile.gwoCert)
                    if (profile.gwoRenewalDate.isNotBlank()) append(" · ${profile.gwoRenewalDate}")
                  },
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = fg,
                )
              }
            }
          }

          if (profile.driverLicense.isNotBlank()) {
            Surface(
              color = licenseBg.copy(alpha = 0.55f),
              shape = RoundedCornerShape(8.dp),
              border = BorderStroke(1.dp, licenseAccent.copy(alpha = 0.35f)),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(Icons.Rounded.DirectionsCar, contentDescription = null, tint = licenseAccent, modifier = Modifier.size(13.dp))
                Text(
                  text = "Lic. ${profile.driverLicense}",
                  style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                  color = licenseAccent,
                )
              }
            }
          }
        }
      } else {
        Text(
          text = "Certificaciones: sin registros",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }

      // Proyectos asignados
      if (participatedProjects.isEmpty()) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.WorkOutline,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(14.dp),
          )
          Text(
            text = "Solo ficha (sin proyecto asignado)",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      } else {
        FlowRow(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          participatedProjects.forEach { (proj, role) ->
            Surface(
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
              shape = RoundedCornerShape(8.dp),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.WorkOutline,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.primary,
                  modifier = Modifier.size(12.dp),
                )
                Text(
                  text = buildString {
                    if (proj.code.isNotBlank()) append("${proj.code} · ")
                    append(proj.name)
                    append(" (${role.shortLabel})")
                    val assign = profile.assignmentForProject(proj.id)
                    val aStart = formatIsoDateShortDisplay(assign?.startDate.orEmpty())
                    val aEnd = formatIsoDateShortDisplay(assign?.endDate.orEmpty())
                    if (aStart.isNotBlank() || aEnd.isNotBlank()) {
                      append(" · ")
                      append(listOfNotNull(aStart.takeIf { it.isNotBlank() }, aEnd.takeIf { it.isNotBlank() }).joinToString("–"))
                    }
                  },
                  style = MaterialTheme.typography.labelSmall,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }
          }
        }
      }

      val contractEndDisplay = formatIsoDateShortDisplay(profile.contractEndDate)
      if (contractEndDisplay.isNotBlank()) {
        Text(
          text = "Término de contrato: $contractEndDisplay",
          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
          color = MaterialTheme.colorScheme.secondary,
        )
      }
    }
  }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WorkerProfileDetailDialog(
  profile: WorkerProfile,
  allProjects: List<Project>,
  allAttendance: List<AttendanceRecord>,
  allWorkerProfiles: List<WorkerProfile>,
  selectedMonth: String,
  monthTitle: String,
  overtimePolicy: OvertimePolicy,
  overtimePolicyByProject: Map<String, OvertimePolicy>,
  isAnyAdmin: Boolean,
  isSelf: Boolean = false,
  showMonthlyStats: Boolean = isSelf || isAnyAdmin,
  googlePhotoFallback: String = "",
  isMutating: Boolean,
  onPrevMonth: () -> Unit,
  onNextMonth: () -> Unit,
  onUpdatePhoto: (String) -> Unit,
  onRequestChangeEmail: (() -> Unit)? = null,
  onEdit: () -> Unit,
  onEditSelfCertifications: (() -> Unit)? = null,
  onDelete: () -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val isDark = LocalIsDarkTheme.current
  val cleanEmail = profile.normalizedEmail
  val resolvedPhoto = profile.photoUrl.ifBlank { googlePhotoFallback }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    if (uri != null) {
      val dataUri = encodePickedPhotoToDataUri(context, uri)
      if (dataUri != null) {
        onUpdatePhoto(dataUri)
      }
    }
  }

  // Projects where this user participates & resolved role
  val participatedProjects = remember(allProjects, cleanEmail) {
    allProjects.filter { !it.deleted && it.memberEmails.any { m -> m.equals(cleanEmail, ignoreCase = true) } }
      .map { proj -> proj to proj.roleForEmail(cleanEmail) }
  }
  val effectiveRole = remember(profile, participatedProjects) {
    val highest = participatedProjects.firstOrNull()?.second
    when {
      participatedProjects.any { it.second.isAdminRole } -> CollaboratorRole.ADMIN
      participatedProjects.any { it.second == CollaboratorRole.SUPERVISOR } -> CollaboratorRole.SUPERVISOR
      profile.role.isNotBlank() -> profile.resolvedRole
      highest != null -> highest
      else -> CollaboratorRole.EDITOR
    }
  }
  val roleColors = roleVisualColors(effectiveRole, isDark)

  val stats = remember(
    allAttendance,
    selectedMonth,
    cleanEmail,
    profile.displayName,
    profile.contractEndDate,
    profile.projectAssignments,
    overtimePolicy,
    overtimePolicyByProject,
    allProjects,
    allWorkerProfiles,
  ) {
    computeUserMonthlyProfileStats(
      allRecords = allAttendance,
      monthKey = selectedMonth,
      targetUserEmail = cleanEmail,
      targetDisplayName = profile.bestDisplayName(),
      defaultPolicy = overtimePolicy,
      policyByProject = overtimePolicyByProject,
      projects = allProjects,
      workerProfiles = allWorkerProfiles,
    )
  }

  var showDeleteConfirm by remember { mutableStateOf(false) }
  var showCalendarSection by remember { mutableStateOf(false) }

  val projColor = if (isDark) CompleteGreenDark else CompleteGreenLight
  val projBg = if (isDark) RepairBgDark else RepairBgLight
  val bodColor = if (isDark) BodegaAccentDark else BodegaAccentLight
  val bodBg = if (isDark) BodegaBgDark else BodegaBgLight
  val extraColor = if (isDark) HoistAccentDark else HoistAccentLight
  val extraBg = if (isDark) HoistBgDark else HoistBgLight
  val standbyColor = if (isDark) StandbyAccentDark else StandbyAccentLight
  val standbyBg = if (isDark) StandbyBgDark else StandbyBgLight
  val casaColor = if (isDark) CasaAccentDark else CasaAccentLight
  val casaBg = if (isDark) CasaBgDark else CasaBgLight

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .navigationBarsPadding()
        .imePadding()
        .padding(horizontal = 10.dp, vertical = 14.dp),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 580.dp)
          .heightIn(max = (maxHeight * 0.90f).coerceAtLeast(240.dp)),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Column(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState()),
          ) {
        // Premium Hero Banner Header
        Box(
          modifier = Modifier
            .fillMaxWidth()
            .background(
              Brush.verticalGradient(
                colors = listOf(
                  roleColors.container.copy(alpha = 0.9f),
                  MaterialTheme.colorScheme.surface,
                )
              )
            )
            .padding(start = 18.dp, end = 10.dp, top = 12.dp, bottom = 18.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Surface(
                color = roleColors.accent.copy(alpha = 0.14f),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, roleColors.accent.copy(alpha = 0.35f)),
              ) {
                Row(
                  modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Badge,
                    contentDescription = null,
                    tint = roleColors.accent,
                    modifier = Modifier.size(16.dp),
                  )
                  Text(
                    text = if (effectiveRole.isAdminRole) {
                      "FICHA DE PERSONAL · ADMIN (${profile.resolvedAdminTier.shortLabel.uppercase(Locale.ROOT)})"
                    } else {
                      "FICHA DE PERSONAL · ${effectiveRole.shortLabel.uppercase(Locale.ROOT)}"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = roleColors.accent,
                  )
                }
              }
              IconButton(
                onClick = onDismiss,
                modifier = Modifier
                  .size(48.dp)
                  .testTag("close_worker_profile_detail"),
              ) {
                Icon(Icons.Rounded.Close, contentDescription = "Cerrar ficha")
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
              Surface(
                shape = CircleShape,
                border = BorderStroke(2.5.dp, roleColors.accent),
                color = MaterialTheme.colorScheme.surface,
              ) {
                UserAvatar(
                  photoUrl = resolvedPhoto,
                  displayName = profile.bestDisplayName(),
                  email = cleanEmail,
                  size = 82.dp,
                  modifier = Modifier.padding(3.dp),
                )
              }

              Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                Text(
                  text = profile.bestDisplayName(),
                  style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                  maxLines = 2,
                  overflow = TextOverflow.Ellipsis,
                )
                Row(
                  verticalAlignment = Alignment.CenterVertically,
                  horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                  Icon(
                    imageVector = Icons.Rounded.Email,
                    contentDescription = null,
                    modifier = Modifier.size(14.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = cleanEmail.ifBlank { "Sin correo acoplado" },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
                if (profile.userCode.isNotBlank() || profile.temporaryWarehouseKeeper) {
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    if (profile.userCode.isNotBlank()) {
                      Surface(
                        color = roleColors.accent.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(8.dp),
                      ) {
                        Text(
                          text = "Código usuario: ${profile.userCode}",
                          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                          color = roleColors.accent,
                          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                    if (profile.temporaryWarehouseKeeper) {
                      Surface(
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        shape = RoundedCornerShape(8.dp),
                      ) {
                        Text(
                          text = "Bodeguero temporal",
                          style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                          color = MaterialTheme.colorScheme.onTertiaryContainer,
                          modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                          maxLines = 1,
                          overflow = TextOverflow.Ellipsis,
                        )
                      }
                    }
                  }
                }
                if (isSelf || isAnyAdmin) {
                  FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    FilledTonalButton(
                      onClick = {
                        photoPickerLauncher.launch(
                          PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                        )
                      },
                      enabled = !isMutating,
                      modifier = Modifier
                        .padding(top = 2.dp)
                        .height(48.dp)
                        .testTag("change_worker_photo_button"),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.PhotoCamera,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                      )
                      Spacer(modifier = Modifier.width(6.dp))
                      Text("Cambiar foto")
                    }
                    if (profile.photoUrl.isNotBlank() && googlePhotoFallback.isNotBlank() && profile.photoUrl != googlePhotoFallback) {
                      TextButton(
                        onClick = { onUpdatePhoto(googlePhotoFallback) },
                        enabled = !isMutating,
                        modifier = Modifier
                          .padding(top = 2.dp)
                          .height(48.dp)
                          .testTag("restore_google_photo_button"),
                      ) {
                        Text("Usar foto Google")
                      }
                    }
                  }
                }
              }
            }

            if (isSelf && onRequestChangeEmail != null) {
              OutlinedButton(
                onClick = onRequestChangeEmail,
                enabled = !isMutating,
                modifier = Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .testTag("change_self_email_inside_ficha_button"),
              ) {
                Icon(Icons.Rounded.Email, contentDescription = null, modifier = Modifier.size(17.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = "Actualizar / Cambiar correo de cuenta",
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                )
              }
            }

            if (isAnyAdmin) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                OutlinedButton(
                  onClick = onEdit,
                  enabled = !isMutating,
                  modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("edit_worker_profile_button"),
                ) {
                  Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Editar ficha")
                }
                if (profile.id.isNotBlank()) {
                  OutlinedButton(
                    onClick = { showDeleteConfirm = true },
                    enabled = !isMutating,
                    colors = ButtonDefaults.outlinedButtonColors(
                      contentColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier
                      .height(48.dp)
                      .testTag("delete_worker_profile_button"),
                  ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar ficha", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Eliminar")
                  }
                }
              }
            }
          }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(16.dp),
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          // Projects Section
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              text = "Proyectos en los que participa (${participatedProjects.size})",
              style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
            )
            if (participatedProjects.isEmpty()) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = "Perfil activo sin proyecto asignado. Puedes asignarlo a un proyecto desde Editar ficha o Compartir cuando sea necesario.",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(12.dp),
                )
              }
            } else {
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                participatedProjects.forEach { (project, role) ->
                  val assign = profile.assignmentForProject(project.id)
                  val dateSuffix = listOfNotNull(
                    formatIsoDateShortDisplay(assign?.startDate.orEmpty()).takeIf { it.isNotBlank() }?.let { "Desde $it" },
                    formatIsoDateShortDisplay(assign?.endDate.orEmpty()).takeIf { it.isNotBlank() }?.let { "Hasta $it" },
                  ).joinToString(" · ")
                  AssistChip(
                    onClick = {},
                    leadingIcon = {
                      Icon(
                        imageVector = Icons.Rounded.WorkOutline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                      )
                    },
                    label = {
                      Text(
                        if (dateSuffix.isNotBlank()) "${project.name} · ${role.shortLabel} · $dateSuffix"
                        else "${project.name} · ${role.shortLabel}"
                      )
                    },
                  )
                }
              }
            }
          }

          val contractEndDisplay = formatIsoDateShortDisplay(profile.contractEndDate)
          if (contractEndDisplay.isNotBlank()) {
            Surface(
              color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f),
              shape = RoundedCornerShape(12.dp),
              modifier = Modifier.fillMaxWidth(),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                Icon(
                  imageVector = Icons.Rounded.CalendarMonth,
                  contentDescription = null,
                  tint = MaterialTheme.colorScheme.secondary,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = "Fecha término de contrato: $contractEndDisplay",
                  style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                  color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
              }
            }
          }

          // Certifications & Licenses
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = "Certificaciones y Licencia",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
              )
              if (isSelf && !isAnyAdmin && onEditSelfCertifications != null) {
                FilledTonalButton(
                  onClick = onEditSelfCertifications,
                  enabled = !isMutating,
                  modifier = Modifier
                    .height(48.dp)
                    .testTag("edit_self_certifications_button"),
                ) {
                  Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                  Spacer(modifier = Modifier.width(6.dp))
                  Text("Editar cert. y licencia")
                }
              }
            }

            CertificationStatusRow(
              icon = Icons.Rounded.VerifiedUser,
              title = "IRATA",
              value = profile.irataLevel.ifBlank { "No registrada" },
              renewalDate = profile.irataRenewalDate,
              accent = projColor,
              container = projBg.copy(alpha = 0.45f),
            )

            CertificationStatusRow(
              icon = Icons.Rounded.Shield,
              title = "GWO",
              value = profile.gwoCert.ifBlank { "No registrada" },
              renewalDate = profile.gwoRenewalDate,
              accent = bodColor,
              container = bodBg.copy(alpha = 0.45f),
            )

            CertificationStatusRow(
              icon = Icons.Rounded.DirectionsCar,
              title = "Licencia de Conducir",
              value = profile.driverLicense.ifBlank { "No registrada" },
              renewalDate = "",
              accent = extraColor,
              container = extraBg.copy(alpha = 0.45f),
            )

            if (profile.notes.isNotBlank()) {
              Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
              ) {
                Text(
                  text = "Notas: ${profile.notes}",
                  style = MaterialTheme.typography.bodySmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.padding(10.dp),
                )
              }
            }
          }

          if (showMonthlyStats) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Monthly Metrics Section
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
              ) {
                IconButton(
                  onClick = onPrevMonth,
                  modifier = Modifier.size(48.dp),
                ) {
                  Icon(Icons.AutoMirrored.Rounded.KeyboardArrowLeft, contentDescription = "Mes anterior")
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                  Text(
                    text = "Resumen Mensual",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                  Text(
                    text = monthTitle,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                  )
                }
              IconButton(
                onClick = onNextMonth,
                modifier = Modifier.size(48.dp),
              ) {
                Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, contentDescription = "Mes siguiente")
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FichaMetricCard(
                icon = Icons.Rounded.WorkOutline,
                label = "Horas en Proyecto",
                value = formatDurationMinutes(stats.projectMinutes),
                sub = "${stats.projectDaysCount} días (${formatHoursDecimal(stats.projectMinutes)})",
                accent = projColor,
                container = projBg.copy(alpha = 0.55f),
                modifier = Modifier.weight(1f),
              )
              FichaMetricCard(
                icon = Icons.Rounded.Warehouse,
                label = "Horas en Bodega",
                value = formatDurationMinutes(stats.bodegaMinutes),
                sub = "${stats.bodegaDaysCount} días (${formatHoursDecimal(stats.bodegaMinutes)})",
                accent = bodColor,
                container = bodBg.copy(alpha = 0.55f),
                modifier = Modifier.weight(1f),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FichaMetricCard(
                icon = Icons.Rounded.Home,
                label = "Días en casa",
                value = "${stats.casaDaysCount} d",
                sub = "Cód. 001 · Sin ingreso",
                accent = casaColor,
                container = casaBg.copy(alpha = 0.7f),
                modifier = Modifier.weight(1f),
              )
              FichaMetricCard(
                icon = Icons.Rounded.Schedule,
                label = "Horas Standby",
                value = formatDurationMinutes(stats.standbyMinutes),
                sub = formatHoursDecimal(stats.standbyMinutes),
                accent = standbyColor,
                container = standbyBg.copy(alpha = 0.7f),
                modifier = Modifier.weight(1f),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              FichaMetricCard(
                icon = Icons.Rounded.CalendarMonth,
                label = "Extra 50%",
                value = formatDurationMinutes(stats.overtime50Minutes),
                sub = formatHoursDecimal(stats.overtime50Minutes),
                accent = extraColor,
                container = extraBg.copy(alpha = 0.55f),
                modifier = Modifier.weight(1f),
              )
              FichaMetricCard(
                icon = Icons.Rounded.CalendarMonth,
                label = "Extra 100%",
                value = formatDurationMinutes(stats.overtime100Minutes),
                sub = formatHoursDecimal(stats.overtime100Minutes),
                accent = MaterialTheme.colorScheme.tertiary,
                container = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.weight(1f),
              )
            }

            OutlinedButton(
              onClick = { showCalendarSection = !showCalendarSection },
              modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
              shape = RoundedCornerShape(14.dp),
            ) {
              Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text(if (showCalendarSection) "Ocultar calendario y semanas" else "Ver calendario ilustrativo y semanas")
              Spacer(modifier = Modifier.width(4.dp))
              Icon(
                imageVector = if (showCalendarSection) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = null,
              )
            }

              AnimatedVisibility(visible = showCalendarSection) {
                UserMonthlyProfileContent(
                  stats = stats,
                  monthTitle = monthTitle,
                  onPrevMonth = onPrevMonth,
                  onNextMonth = onNextMonth,
                  showMonthHeader = false,
                  workerProfiles = allWorkerProfiles,
                  projects = allProjects,
                )
              }
            }
          }
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            if (isAnyAdmin) {
              FilledTonalButton(
                onClick = onEdit,
                enabled = !isMutating,
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("footer_edit_worker_profile_button"),
              ) {
                Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Editar ficha")
              }
            }
            OutlinedButton(
              onClick = onDismiss,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("footer_close_worker_profile_button"),
            ) {
              Text("Cerrar")
            }
          }
          }
        }
      }
    }
  }

  if (showDeleteConfirm) {
    AlertDialog(
      onDismissRequest = { showDeleteConfirm = false },
      title = { Text("Eliminar ficha de perfil") },
      text = {
        Text("¿Seguro que deseas eliminar la ficha de ${profile.bestDisplayName()}? Los registros históricos de asistencia no se borrarán.")
      },
      confirmButton = {
        Button(
          onClick = {
            showDeleteConfirm = false
            onDelete()
          },
          colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
        ) {
          Text("Eliminar")
        }
      },
      dismissButton = {
        TextButton(onClick = { showDeleteConfirm = false }) {
          Text("Cancelar")
        }
      },
    )
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditWorkerProfileDialog(
  initialProfile: WorkerProfile?,
  collaborators: List<CollaboratorDirectoryEntry>,
  existingFichas: List<WorkerProfile>,
  activeAdminProjects: List<com.example.model.Project> = emptyList(),
  signedInUserEmail: String,
  signedInUserPhotoUrl: String,
  isSaving: Boolean,
  onSave: (WorkerProfile, Set<String>) -> Unit,
  onDismiss: () -> Unit,
) {
  val context = LocalContext.current
  val isEditing = initialProfile != null && (initialProfile.id.isNotBlank() || initialProfile.email.isNotBlank())

  var email by remember(initialProfile) { mutableStateOf(initialProfile?.email.orEmpty()) }
  var displayName by remember(initialProfile) { mutableStateOf(initialProfile?.displayName.orEmpty()) }
  var userCode by remember(initialProfile) { mutableStateOf(initialProfile?.userCode.orEmpty()) }
  var photoUrl by remember(initialProfile) { mutableStateOf(initialProfile?.photoUrl.orEmpty()) }
  var role by remember(initialProfile) {
    val initialRole = initialProfile?.resolvedRole ?: CollaboratorRole.EDITOR
    mutableStateOf(if (initialRole == CollaboratorRole.OWNER) CollaboratorRole.ADMIN else initialRole)
  }
  var adminTier by remember(initialProfile) {
    mutableStateOf(initialProfile?.resolvedAdminTier ?: AdminTier.NORMAL)
  }
  var temporaryWarehouseKeeper by remember(initialProfile) {
    mutableStateOf(initialProfile?.temporaryWarehouseKeeper == true)
  }
  var selectedProjectIds by remember(initialProfile, activeAdminProjects) {
    val cleanInitialEmail = initialProfile?.normalizedEmail.orEmpty()
    val existingMemberships = if (cleanInitialEmail.isNotBlank()) {
      activeAdminProjects
        .filter { proj -> proj.memberEmails.any { it.equals(cleanInitialEmail, ignoreCase = true) } }
        .map { it.id }
        .toSet()
    } else {
      emptySet()
    }
    mutableStateOf(existingMemberships)
  }
  var irataLevel by remember(initialProfile) { mutableStateOf(initialProfile?.irataLevel.orEmpty()) }
  var irataRenewalDate by remember(initialProfile) { mutableStateOf(initialProfile?.irataRenewalDate.orEmpty()) }
  var gwoCert by remember(initialProfile) { mutableStateOf(initialProfile?.gwoCert.orEmpty()) }
  var gwoRenewalDate by remember(initialProfile) { mutableStateOf(initialProfile?.gwoRenewalDate.orEmpty()) }
  var driverLicense by remember(initialProfile) { mutableStateOf(initialProfile?.driverLicense.orEmpty()) }
  var contractEndDate by remember(initialProfile) { mutableStateOf(sanitizeIsoDateKey(initialProfile?.contractEndDate.orEmpty())) }
  var assignmentDates by remember(initialProfile) {
    val map = initialProfile?.projectAssignments.orEmpty().associate { assign ->
      assign.projectId to (sanitizeIsoDateKey(assign.startDate) to sanitizeIsoDateKey(assign.endDate))
    }
    mutableStateOf(map)
  }
  var notes by remember(initialProfile) { mutableStateOf(initialProfile?.notes.orEmpty()) }
  var validationError by remember { mutableStateOf<String?>(null) }

  var datePickerTarget by remember { mutableStateOf<String?>(null) } // "IRATA", "GWO", "CONTRACT_END", "PROJ_START:<id>", "PROJ_END:<id>"

  val photoPickerLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia()
  ) { uri ->
    if (uri != null) {
      val encoded = encodePickedPhotoToDataUri(context, uri)
      if (encoded != null) {
        photoUrl = encoded
        validationError = null
      } else {
        validationError = "No se pudo procesar la imagen seleccionada."
      }
    }
  }

  val knownGooglePhotoForEmail = remember(email, collaborators, signedInUserEmail, signedInUserPhotoUrl) {
    val clean = email.trim().lowercase(Locale.ROOT)
    when {
      clean.isBlank() -> ""
      clean == signedInUserEmail.trim().lowercase(Locale.ROOT) && signedInUserPhotoUrl.isNotBlank() -> signedInUserPhotoUrl
      else -> collaborators.firstOrNull { it.email.equals(clean, ignoreCase = true) }?.photoUrl.orEmpty()
    }
  }

  val existingEmailsWithFicha = remember(existingFichas) {
    existingFichas.map { it.normalizedEmail }.toSet()
  }
  val suggestedCollaborators = remember(collaborators, existingEmailsWithFicha, initialProfile) {
    collaborators.filter { entry ->
      initialProfile != null || entry.email.lowercase(Locale.ROOT) !in existingEmailsWithFicha
    }
  }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .navigationBarsPadding()
        .imePadding()
        .padding(horizontal = 10.dp, vertical = 14.dp),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 580.dp)
          .heightIn(max = (maxHeight * 0.90f).coerceAtLeast(240.dp)),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Text(
              text = if (isEditing) "Editar Ficha de Perfil" else "Nueva Ficha de Perfil",
              style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            )
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.size(48.dp),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          Column(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState())
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
          // Photo Picker Row
          Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
          ) {
            UserAvatar(
              photoUrl = photoUrl.ifBlank { knownGooglePhotoForEmail },
              displayName = displayName,
              email = email,
              size = 72.dp,
            )
            Column(
              modifier = Modifier.weight(1f),
              verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              FilledTonalButton(
                onClick = {
                  photoPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                  )
                },
                modifier = Modifier
                  .fillMaxWidth()
                  .height(48.dp)
                  .testTag("pick_worker_photo_button"),
              ) {
                Icon(Icons.Rounded.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Elegir foto de galería")
              }
              if (knownGooglePhotoForEmail.isNotBlank() && photoUrl != knownGooglePhotoForEmail) {
                TextButton(
                  onClick = { photoUrl = knownGooglePhotoForEmail },
                  modifier = Modifier.height(40.dp),
                ) {
                  Text("Restaurar foto de Google")
                }
              }
              Text(
                text = when {
                  photoUrl.isNotBlank() && !photoUrl.startsWith("data:", ignoreCase = true) ->
                    "Foto de Google vinculada automáticamente."
                  knownGooglePhotoForEmail.isNotBlank() ->
                    "Foto de Google detectada; se vinculará al guardar."
                  else ->
                    "Su foto de Google aparecerá automáticamente apenas inicie sesión con este correo."
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          // Quick collaborator suggestion chips
          if (suggestedCollaborators.isNotEmpty() && initialProfile == null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = "Colaboradores con cuenta Google",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                suggestedCollaborators.take(8).forEach { entry ->
                  FilterChip(
                    selected = email.equals(entry.email, ignoreCase = true),
                    onClick = {
                      email = entry.email
                      if (displayName.isBlank()) {
                        displayName = entry.displayName.ifBlank { entry.email.substringBefore("@") }
                      }
                      if (photoUrl.isBlank() && entry.photoUrl.isNotBlank()) {
                        photoUrl = entry.photoUrl
                      }
                      val topRole = entry.projectAssignments.firstOrNull()?.second
                      if (topRole != null) {
                        role = if (topRole == CollaboratorRole.OWNER) CollaboratorRole.ADMIN else topRole
                      }
                    },
                    label = { Text(entry.displayName.ifBlank { entry.email.substringBefore("@") }) },
                  )
                }
              }
            }
          }

          OutlinedTextField(
            value = email,
            onValueChange = {
              email = it
              validationError = null
            },
            label = { Text("Correo Google acoplado *") },
            placeholder = { Text("nombre@gmail.com") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("worker_profile_email_input"),
          )

          OutlinedTextField(
            value = displayName,
            onValueChange = {
              displayName = it
              validationError = null
            },
            label = { Text("Nombre completo *") },
            placeholder = { Text("Ej. Juan Pérez") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("worker_profile_name_input"),
          )

          OutlinedTextField(
            value = userCode,
            onValueChange = { userCode = it.take(30) },
            label = { Text("Código de usuario (opcional)") },
            placeholder = { Text("Ej. WTG-014") },
            singleLine = true,
            modifier = Modifier
              .fillMaxWidth()
              .testTag("worker_profile_code_input"),
          )

          // Category selector (Administrativo + Nivel, Supervisor, Técnico, Invitado)
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Categoría / Rango",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            CollaboratorRole.assignableRoles.chunked(2).forEach { pair ->
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                pair.forEach { candidate ->
                  FilterChip(
                    selected = role == candidate,
                    onClick = { role = candidate },
                    label = {
                      Text(
                        text = candidate.shortLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    modifier = Modifier
                      .weight(1f)
                      .height(44.dp)
                      .testTag("worker_role_${candidate.name}"),
                  )
                }
                if (pair.size == 1) {
                  Spacer(modifier = Modifier.weight(1f))
                }
              }
            }
            if (role == CollaboratorRole.ADMIN) {
              Text(
                text = "Nivel de Administrativo",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp),
              )
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                AdminTier.entries.forEach { tier ->
                  FilterChip(
                    selected = adminTier == tier,
                    onClick = { adminTier = tier },
                    label = {
                      Text(
                        text = tier.shortLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    modifier = Modifier
                      .weight(1f)
                      .testTag("worker_admin_tier_${tier.name}"),
                  )
                }
              }
              Text(
                text = adminTier.description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
              border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
              modifier = Modifier
                .fillMaxWidth()
                .padding(top = 6.dp),
            ) {
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable { temporaryWarehouseKeeper = !temporaryWarehouseKeeper }
                  .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
              ) {
                Column(modifier = Modifier.weight(1f)) {
                  Text(
                    text = "Bodeguero temporal",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                  )
                  Text(
                    text = "Sin cambiar su cargo ni su tipo de asistencia, otorga facultades completas de Bodega.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
                androidx.compose.material3.Switch(
                  checked = temporaryWarehouseKeeper,
                  onCheckedChange = { temporaryWarehouseKeeper = it },
                  modifier = Modifier.testTag("worker_temp_bodeguero_switch"),
                )
              }
            }
          }

          if (activeAdminProjects.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
              Text(
                text = "Proyectos asignados (opcional · su perfil se activa solo con la ficha)",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
              )
              FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
              ) {
                activeAdminProjects.forEach { proj ->
                  val isChecked = proj.id in selectedProjectIds
                  FilterChip(
                    selected = isChecked,
                    onClick = {
                      selectedProjectIds = if (isChecked) {
                        selectedProjectIds - proj.id
                      } else {
                        selectedProjectIds + proj.id
                      }
                    },
                    label = {
                      Text(
                        text = if (proj.code.isNotBlank()) "${proj.code} · ${proj.name}" else proj.name,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                    },
                    modifier = Modifier.testTag("worker_assign_project_${proj.id}"),
                  )
                }
              }

              val assignedProjects = activeAdminProjects.filter { it.id in selectedProjectIds }
              if (assignedProjects.isNotEmpty()) {
                Text(
                  text = "Fechas por proyecto asignado (opcional · inicio/término del colaborador)",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                assignedProjects.forEach { proj ->
                  val (pAssignStart, pAssignEnd) = assignmentDates[proj.id] ?: ("" to "")
                  Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                  ) {
                    Column(
                      modifier = Modifier.padding(10.dp),
                      verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                      Text(
                        text = if (proj.code.isNotBlank()) "${proj.code} · ${proj.name}" else proj.name,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                      )
                      Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                      ) {
                        OutlinedButton(
                          onClick = { datePickerTarget = "PROJ_START:${proj.id}" },
                          modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("worker_proj_start_${proj.id}"),
                        ) {
                          Text(
                            text = if (pAssignStart.isBlank()) "Inicio" else "Inicio: ${formatIsoDateShortDisplay(pAssignStart)}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                        if (pAssignStart.isNotBlank()) {
                          IconButton(
                            onClick = {
                              assignmentDates = assignmentDates + (proj.id to ("" to pAssignEnd))
                            },
                            modifier = Modifier.size(48.dp),
                          ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Limpiar inicio en proyecto")
                          }
                        }
                        OutlinedButton(
                          onClick = { datePickerTarget = "PROJ_END:${proj.id}" },
                          modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("worker_proj_end_${proj.id}"),
                        ) {
                          Text(
                            text = if (pAssignEnd.isBlank()) "Fin" else "Fin: ${formatIsoDateShortDisplay(pAssignEnd)}",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                          )
                        }
                        if (pAssignEnd.isNotBlank()) {
                          IconButton(
                            onClick = {
                              assignmentDates = assignmentDates + (proj.id to (pAssignStart to ""))
                            },
                            modifier = Modifier.size(48.dp),
                          ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Limpiar término en proyecto")
                          }
                        }
                      }
                    }
                  }
                }
              }
            }
          }

          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Fecha término de contrato (opcional)",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedButton(
                onClick = { datePickerTarget = "CONTRACT_END" },
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("worker_contract_end_date_button"),
              ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  if (contractEndDate.isBlank()) "Definir término de contrato"
                  else "Término: ${formatIsoDateShortDisplay(contractEndDate)}"
                )
              }
              if (contractEndDate.isNotBlank()) {
                IconButton(
                  onClick = { contractEndDate = "" },
                  modifier = Modifier
                    .size(48.dp)
                    .testTag("clear_worker_contract_end_date_button"),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "Limpiar término de contrato")
                }
              }
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          // IRATA Section
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Certificación IRATA y Renovación",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              listOf("", "IRATA L1", "IRATA L2", "IRATA L3").forEach { preset ->
                FilterChip(
                  selected = irataLevel == preset,
                  onClick = {
                    irataLevel = preset
                    if (preset.isBlank()) irataRenewalDate = ""
                  },
                  label = { Text(preset.ifBlank { "No aplica" }) },
                )
              }
            }
            OutlinedTextField(
              value = irataLevel,
              onValueChange = { irataLevel = it.take(40) },
              label = { Text("Nivel IRATA") },
              placeholder = { Text("Ej. IRATA L2") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedButton(
                onClick = { datePickerTarget = "IRATA" },
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp),
              ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  if (irataRenewalDate.isBlank()) "Fecha renovación IRATA" else "Renovación: $irataRenewalDate"
                )
              }
              if (irataRenewalDate.isNotBlank()) {
                IconButton(
                  onClick = { irataRenewalDate = "" },
                  modifier = Modifier.size(48.dp),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "Limpiar fecha IRATA")
                }
              }
            }
          }

          // GWO Section
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Certificación GWO y Renovación",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              listOf("", "GWO BST", "GWO BST & ART", "GWO BTT").forEach { preset ->
                FilterChip(
                  selected = gwoCert == preset,
                  onClick = {
                    gwoCert = preset
                    if (preset.isBlank()) gwoRenewalDate = ""
                  },
                  label = { Text(preset.ifBlank { "No aplica" }) },
                )
              }
            }
            OutlinedTextField(
              value = gwoCert,
              onValueChange = { gwoCert = it.take(80) },
              label = { Text("Certificaciones GWO") },
              placeholder = { Text("Ej. GWO BST & ART") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedButton(
                onClick = { datePickerTarget = "GWO" },
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp),
              ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  if (gwoRenewalDate.isBlank()) "Fecha renovación GWO" else "Renovación: $gwoRenewalDate"
                )
              }
              if (gwoRenewalDate.isNotBlank()) {
                IconButton(
                  onClick = { gwoRenewalDate = "" },
                  modifier = Modifier.size(48.dp),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "Limpiar fecha GWO")
                }
              }
            }
          }

          // Driver's License Section
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Licencia de Conducir",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              listOf("", "Clase B", "Clase A2", "Clase A4", "Internacional").forEach { preset ->
                FilterChip(
                  selected = driverLicense == preset,
                  onClick = { driverLicense = preset },
                  label = { Text(preset.ifBlank { "No aplica" }) },
                )
              }
            }
            OutlinedTextField(
              value = driverLicense,
              onValueChange = { driverLicense = it.take(40) },
              label = { Text("Tipo / Clase de Licencia") },
              placeholder = { Text("Ej. Clase B profesional") },
              singleLine = true,
              modifier = Modifier.fillMaxWidth(),
            )
          }

          OutlinedTextField(
            value = notes,
            onValueChange = { notes = it.take(200) },
            label = { Text("Observaciones adicionales (opcional)") },
            maxLines = 2,
            modifier = Modifier.fillMaxWidth(),
          )

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          Column(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 6.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            if (!validationError.isNullOrBlank()) {
              Text(
                text = validationError.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              OutlinedButton(
                onClick = onDismiss,
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp),
              ) {
                Text("Cancelar")
              }
              Button(
                onClick = {
                  val cleanEmail = email.trim().lowercase(Locale.ROOT)
                  val cleanName = displayName.trim()
                  val cleanCodeNorm = com.example.model.normalizeUserCode(userCode)
                  val prevEmailNorm = initialProfile?.normalizedEmail.orEmpty()
                  val collidingFicha = if (cleanCodeNorm.isNotBlank()) {
                    existingFichas.firstOrNull { f ->
                      com.example.model.normalizeUserCode(f.userCode) == cleanCodeNorm &&
                        f.normalizedEmail != cleanEmail &&
                        (prevEmailNorm.isBlank() || f.normalizedEmail != prevEmailNorm) &&
                        (initialProfile?.id.isNullOrBlank() || f.id != initialProfile?.id)
                    }
                  } else {
                    null
                  }
                  when {
                    !cleanEmail.contains("@") || cleanEmail.length < 5 -> {
                      validationError = "Ingresa un correo de Google válido para acoplar la ficha."
                    }
                    cleanName.isEmpty() -> {
                      validationError = "Ingresa el nombre completo del integrante."
                    }
                    collidingFicha != null -> {
                      validationError = "El código \"${userCode.trim()}\" ya pertenece a ${collidingFicha.bestDisplayName()}."
                    }
                    else -> {
                      val base = initialProfile ?: WorkerProfile()
                      val cleanAssignments = selectedProjectIds.mapNotNull { pid ->
                        val (aStart, aEnd) = assignmentDates[pid] ?: ("" to "")
                        val sClean = sanitizeIsoDateKey(aStart)
                        val eClean = sanitizeIsoDateKey(aEnd)
                        if (sClean.isNotBlank() || eClean.isNotBlank()) {
                          WorkerProjectAssignment(
                            projectId = pid,
                            startDate = sClean,
                            endDate = eClean,
                          )
                        } else {
                          null
                        }
                      }
                      onSave(
                        base.copy(
                          email = cleanEmail,
                          displayName = cleanName.take(100),
                          userCode = userCode.trim().take(30),
                          photoUrl = photoUrl.ifBlank { knownGooglePhotoForEmail },
                          role = role.name,
                          adminTier = if (role == CollaboratorRole.ADMIN) adminTier.name else AdminTier.NORMAL.name,
                          temporaryWarehouseKeeper = temporaryWarehouseKeeper,
                          irataLevel = irataLevel.trim().take(40),
                          irataRenewalDate = irataRenewalDate.trim().take(32),
                          gwoCert = gwoCert.trim().take(80),
                          gwoRenewalDate = gwoRenewalDate.trim().take(32),
                          driverLicense = driverLicense.trim().take(40),
                          contractEndDate = sanitizeIsoDateKey(contractEndDate),
                          projectAssignments = cleanAssignments,
                          notes = notes.trim().take(200),
                        ),
                        selectedProjectIds,
                      )
                    }
                  }
                },
                enabled = !isSaving,
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("save_worker_profile_button"),
              ) {
                Text(if (isSaving) "Guardando..." else "Guardar ficha")
              }
            }
          }
        }
      }
    }
    }
  }

  datePickerTarget?.let { target ->
    val isCertDate = target == "IRATA" || target == "GWO"
    if (isCertDate) {
      val pickerState = rememberDatePickerState()
      DatePickerDialog(
        onDismissRequest = { datePickerTarget = null },
        confirmButton = {
          TextButton(
            onClick = {
              val millis = pickerState.selectedDateMillis
              if (millis != null) {
                val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.US).apply {
                  timeZone = TimeZone.getTimeZone("UTC")
                }
                val formatted = fmt.format(Date(millis))
                if (target == "IRATA") irataRenewalDate = formatted else gwoRenewalDate = formatted
              }
              datePickerTarget = null
            },
          ) {
            Text("Aceptar")
          }
        },
        dismissButton = {
          TextButton(onClick = { datePickerTarget = null }) {
            Text("Cancelar")
          }
        },
      ) {
        DatePicker(state = pickerState)
      }
    } else {
      val currentIso = when {
        target == "CONTRACT_END" -> contractEndDate
        target.startsWith("PROJ_START:") -> assignmentDates[target.removePrefix("PROJ_START:")]?.first.orEmpty()
        target.startsWith("PROJ_END:") -> assignmentDates[target.removePrefix("PROJ_END:")]?.second.orEmpty()
        else -> ""
      }
      val dialogTitle = when {
        target == "CONTRACT_END" -> "Fecha término de contrato"
        target.startsWith("PROJ_START:") -> "Fecha inicio en el proyecto"
        else -> "Fecha término en el proyecto"
      }
      ManualDateMillisPickerDialog(
        title = dialogTitle,
        initialUtcMillis = isoDateKeyToUtcMillis(currentIso),
        onDismiss = { datePickerTarget = null },
        onConfirmUtcMillis = { millis ->
          val iso = formatUtcMillisToIsoDateKey(millis)
          when {
            target == "CONTRACT_END" -> contractEndDate = iso
            target.startsWith("PROJ_START:") -> {
              val pid = target.removePrefix("PROJ_START:")
              val prevEnd = assignmentDates[pid]?.second.orEmpty()
              assignmentDates = assignmentDates + (pid to (iso to prevEnd))
            }
            target.startsWith("PROJ_END:") -> {
              val pid = target.removePrefix("PROJ_END:")
              val prevStart = assignmentDates[pid]?.first.orEmpty()
              assignmentDates = assignmentDates + (pid to (prevStart to iso))
            }
          }
          datePickerTarget = null
        },
      )
    }
  }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EditSelfCertificationsDialog(
  initialProfile: WorkerProfile?,
  isSaving: Boolean,
  onSave: (
    irataLevel: String,
    irataRenewalDate: String,
    gwoCert: String,
    gwoRenewalDate: String,
    driverLicense: String,
  ) -> Unit,
  onDismiss: () -> Unit,
) {
  var irataLevel by remember(initialProfile) { mutableStateOf(initialProfile?.irataLevel.orEmpty()) }
  var irataRenewalDate by remember(initialProfile) { mutableStateOf(initialProfile?.irataRenewalDate.orEmpty()) }
  var gwoCert by remember(initialProfile) { mutableStateOf(initialProfile?.gwoCert.orEmpty()) }
  var gwoRenewalDate by remember(initialProfile) { mutableStateOf(initialProfile?.gwoRenewalDate.orEmpty()) }
  var driverLicense by remember(initialProfile) { mutableStateOf(initialProfile?.driverLicense.orEmpty()) }
  var datePickerTarget by remember { mutableStateOf<String?>(null) }

  Dialog(
    onDismissRequest = onDismiss,
    properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
  ) {
    BoxWithConstraints(
      modifier = Modifier
        .fillMaxSize()
        .windowInsetsPadding(WindowInsets.safeDrawing)
        .navigationBarsPadding()
        .imePadding()
        .padding(horizontal = 10.dp, vertical = 14.dp),
      contentAlignment = Alignment.Center,
    ) {
      Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
          .fillMaxWidth()
          .widthIn(max = 580.dp)
          .heightIn(max = (maxHeight * 0.90f).coerceAtLeast(240.dp)),
      ) {
        Column(modifier = Modifier.fillMaxWidth()) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(
                text = "Mis Certificaciones y Licencia",
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
              )
              Text(
                text = "Actualiza tus datos de IRATA, GWO y licencia de conducir",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            IconButton(
              onClick = onDismiss,
              modifier = Modifier.size(48.dp),
            ) {
              Icon(Icons.Rounded.Close, contentDescription = "Cerrar")
            }
          }

          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          Column(
            modifier = Modifier
              .fillMaxWidth()
              .weight(1f, fill = false)
              .verticalScroll(rememberScrollState())
              .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
          ) {
          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Certificación IRATA y Renovación",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              listOf("", "IRATA L1", "IRATA L2", "IRATA L3").forEach { preset ->
                FilterChip(
                  selected = irataLevel == preset,
                  onClick = {
                    irataLevel = preset
                    if (preset.isBlank()) irataRenewalDate = ""
                  },
                  label = { Text(preset.ifBlank { "No aplica" }) },
                )
              }
            }
            OutlinedTextField(
              value = irataLevel,
              onValueChange = { irataLevel = it.take(40) },
              label = { Text("Nivel IRATA") },
              placeholder = { Text("Ej. IRATA L2") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("self_cert_irata_input"),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedButton(
                onClick = { datePickerTarget = "IRATA" },
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("self_cert_irata_date_button"),
              ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  if (irataRenewalDate.isBlank()) "Fecha renovación IRATA" else "Renovación: $irataRenewalDate"
                )
              }
              if (irataRenewalDate.isNotBlank()) {
                IconButton(
                  onClick = { irataRenewalDate = "" },
                  modifier = Modifier.size(48.dp),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "Limpiar fecha IRATA")
                }
              }
            }
          }

          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Certificación GWO y Renovación",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              listOf("", "GWO BST", "GWO BST & ART", "GWO BTT").forEach { preset ->
                FilterChip(
                  selected = gwoCert == preset,
                  onClick = {
                    gwoCert = preset
                    if (preset.isBlank()) gwoRenewalDate = ""
                  },
                  label = { Text(preset.ifBlank { "No aplica" }) },
                )
              }
            }
            OutlinedTextField(
              value = gwoCert,
              onValueChange = { gwoCert = it.take(80) },
              label = { Text("Certificaciones GWO") },
              placeholder = { Text("Ej. GWO BST & ART") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("self_cert_gwo_input"),
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              OutlinedButton(
                onClick = { datePickerTarget = "GWO" },
                modifier = Modifier
                  .weight(1f)
                  .height(48.dp)
                  .testTag("self_cert_gwo_date_button"),
              ) {
                Icon(Icons.Rounded.CalendarMonth, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  if (gwoRenewalDate.isBlank()) "Fecha renovación GWO" else "Renovación: $gwoRenewalDate"
                )
              }
              if (gwoRenewalDate.isNotBlank()) {
                IconButton(
                  onClick = { gwoRenewalDate = "" },
                  modifier = Modifier.size(48.dp),
                ) {
                  Icon(Icons.Rounded.Close, contentDescription = "Limpiar fecha GWO")
                }
              }
            }
          }

          Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
              text = "Licencia de Conducir",
              style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            )
            FlowRow(
              horizontalArrangement = Arrangement.spacedBy(6.dp),
              verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
              listOf("", "Clase B", "Clase A2", "Clase A4", "Internacional").forEach { preset ->
                FilterChip(
                  selected = driverLicense == preset,
                  onClick = { driverLicense = preset },
                  label = { Text(preset.ifBlank { "No aplica" }) },
                )
              }
            }
            OutlinedTextField(
              value = driverLicense,
              onValueChange = { driverLicense = it.take(40) },
              label = { Text("Tipo / Clase de Licencia") },
              placeholder = { Text("Ej. Clase B profesional") },
              singleLine = true,
              modifier = Modifier
                .fillMaxWidth()
                .testTag("self_cert_license_input"),
            )
          }
          HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(top = 8.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            OutlinedButton(
              onClick = onDismiss,
              modifier = Modifier
                .weight(1f)
                .height(48.dp),
            ) {
              Text("Cancelar")
            }
            Button(
              onClick = {
                onSave(irataLevel, irataRenewalDate, gwoCert, gwoRenewalDate, driverLicense)
              },
              enabled = !isSaving,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("save_self_certifications_button"),
            ) {
              Text(if (isSaving) "Guardando..." else "Guardar")
            }
          }
          }
        }
      }
    }
  }

  datePickerTarget?.let { target ->
    val pickerState = rememberDatePickerState()
    DatePickerDialog(
      onDismissRequest = { datePickerTarget = null },
      confirmButton = {
        TextButton(
          onClick = {
            val millis = pickerState.selectedDateMillis
            if (millis != null) {
              val fmt = SimpleDateFormat("dd/MM/yyyy", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
              }
              val formatted = fmt.format(Date(millis))
              if (target == "IRATA") irataRenewalDate = formatted else gwoRenewalDate = formatted
            }
            datePickerTarget = null
          },
        ) {
          Text("Aceptar")
        }
      },
      dismissButton = {
        TextButton(onClick = { datePickerTarget = null }) {
          Text("Cancelar")
        }
      },
    ) {
      DatePicker(state = pickerState)
    }
  }
}

@Composable
private fun CertificationStatusRow(
  icon: ImageVector,
  title: String,
  value: String,
  renewalDate: String,
  accent: Color,
  container: Color,
) {
  val isDark = LocalIsDarkTheme.current
  val expiryBadge = remember(renewalDate) { renewalExpiryStatus(renewalDate) }

  Surface(
    color = container,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
    modifier = Modifier.fillMaxWidth(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = accent.copy(alpha = 0.16f),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = accent,
          modifier = Modifier
            .padding(7.dp)
            .size(18.dp),
        )
      }
      Column(
        modifier = Modifier.weight(1f),
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(
          text = value,
          style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
        )
      }
      if (renewalDate.isNotBlank()) {
        val (badgeBg, badgeFg) = when (expiryBadge) {
          RenewalState.EXPIRED -> if (isDark) ErrorRedBgDark to ErrorRedDark else ErrorRedBgLight to ErrorRedLight
          RenewalState.SOON -> if (isDark) HoistBgDark to HoistAccentDark else HoistBgLight to HoistAccentLight
          RenewalState.VALID -> MaterialTheme.colorScheme.surface to accent
        }
        Surface(
          color = badgeBg,
          shape = RoundedCornerShape(8.dp),
          border = BorderStroke(1.dp, badgeFg.copy(alpha = 0.4f)),
        ) {
          Text(
            text = when (expiryBadge) {
              RenewalState.EXPIRED -> "Vencida · $renewalDate"
              RenewalState.SOON -> "Renovar · $renewalDate"
              RenewalState.VALID -> "Ren: $renewalDate"
            },
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = badgeFg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }
    }
  }
}

@Composable
private fun FichaMetricCard(
  icon: ImageVector,
  label: String,
  value: String,
  sub: String,
  accent: Color,
  container: Color,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    color = container,
    shape = RoundedCornerShape(14.dp),
    border = BorderStroke(1.dp, accent.copy(alpha = 0.25f)),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
      verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(14.dp))
        Text(
          text = label,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
      }
      Text(
        text = value,
        style = MonoMetricStyle.copy(fontSize = 15.sp, color = accent),
        maxLines = 1,
      )
      Text(
        text = sub,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

data class RoleVisualColors(
  val accent: Color,
  val container: Color,
)

@Composable
fun roleVisualColors(role: CollaboratorRole, isDark: Boolean): RoleVisualColors = when (role) {
  CollaboratorRole.OWNER, CollaboratorRole.ADMIN -> RoleVisualColors(
    accent = if (isDark) RepairAccentDark else RepairAccentLight,
    container = if (isDark) RepairBgDark else RepairBgLight,
  )
  CollaboratorRole.SUPERVISOR -> RoleVisualColors(
    accent = if (isDark) HoistAccentDark else HoistAccentLight,
    container = if (isDark) HoistBgDark else HoistBgLight,
  )
  CollaboratorRole.EDITOR -> RoleVisualColors(
    accent = if (isDark) BodegaAccentDark else BodegaAccentLight,
    container = if (isDark) BodegaBgDark else BodegaBgLight,
  )
  CollaboratorRole.BODEGUERO -> RoleVisualColors(
    accent = if (isDark) StandbyAccentDark else StandbyAccentLight,
    container = if (isDark) StandbyBgDark else StandbyBgLight,
  )
  CollaboratorRole.VIEWER -> RoleVisualColors(
    accent = if (isDark) CasaAccentDark else CasaAccentLight,
    container = if (isDark) CasaBgDark else CasaBgLight,
  )
}

private enum class RenewalState { VALID, SOON, EXPIRED }

private fun renewalExpiryStatus(ddMmYyyy: String): RenewalState {
  val key = parseDdMmYyyyToComparableKey(ddMmYyyy)
  if (key == 0L) return RenewalState.VALID
  val todayCal = Calendar.getInstance()
  val todayKey = todayCal.get(Calendar.YEAR) * 10_000L +
    (todayCal.get(Calendar.MONTH) + 1) * 100L +
    todayCal.get(Calendar.DAY_OF_MONTH)
  if (key < todayKey) return RenewalState.EXPIRED

  val soonCal = (todayCal.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 45) }
  val soonKey = soonCal.get(Calendar.YEAR) * 10_000L +
    (soonCal.get(Calendar.MONTH) + 1) * 100L +
    soonCal.get(Calendar.DAY_OF_MONTH)
  return if (key <= soonKey) RenewalState.SOON else RenewalState.VALID
}
