package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ProjectType(
  val title: String,
  val shortLabel: String,
  val description: String,
  val unitSingular: String,
  val unitPlural: String,
) {
  POLIPASTO(
    title = "Certificación de Polipasto",
    shortLabel = "Polipasto",
    description = "Control por turbina con fechas 1ª/2ª parte, estado y observación.",
    unitSingular = "turbina",
    unitPlural = "turbinas",
  ),
  REPARACION(
    title = "Reparación de Palas",
    shortLabel = "Reparación",
    description = "Palas con etapas personalizadas y cálculo global de avance.",
    unitSingular = "pala",
    unitPlural = "palas",
  ),
  LIMPIEZA(
    title = "Limpieza de Turbinas",
    shortLabel = "Limpieza",
    description = "Turbinas con checklist por partes y avance global.",
    unitSingular = "turbina",
    unitPlural = "turbinas",
  );

  companion object {
    fun fromRaw(raw: String): ProjectType = entries.firstOrNull { it.name == raw } ?: POLIPASTO
  }
}

enum class CollaboratorRole(val label: String, val shortLabel: String) {
  OWNER("Administrativo · Creador", "Administrativo"),
  ADMIN("Administrativo", "Administrativo"),
  SUPERVISOR("Supervisor", "Supervisor"),
  EDITOR("Técnico", "Técnico"),
  BODEGUERO("Bodeguero", "Bodeguero"),
  VIEWER("Invitado", "Invitado");

  val isAdminRole: Boolean
    get() = this == OWNER || this == ADMIN

  val isSupervisorRole: Boolean
    get() = this == SUPERVISOR

  val isBodegueroRole: Boolean
    get() = this == BODEGUERO

  val canEditContent: Boolean
    get() = this == OWNER || this == ADMIN || this == SUPERVISOR || this == EDITOR || this == BODEGUERO

  companion object {
    fun fromRaw(raw: String): CollaboratorRole = entries.firstOrNull { it.name == raw } ?: VIEWER

    val assignableRoles: List<CollaboratorRole> = listOf(ADMIN, SUPERVISOR, EDITOR, BODEGUERO, VIEWER)
  }
}

enum class AdminTier(
  val label: String,
  val shortLabel: String,
  val description: String,
) {
  PLATINUM(
    label = "Administrativo Platinum",
    shortLabel = "Platinum",
    description = "Acceso total y rotación entre roles para probar vistas",
  ),
  CORPORATE(
    label = "Administrativo Corporativo",
    shortLabel = "Corporativo",
    description = "Sin sección Proyectos; acceso total a asistencia, fichas y solicitudes",
  ),
  NORMAL(
    label = "Administrativo Gold",
    shortLabel = "Gold",
    description = "Acceso total a todas las funciones sin rotación de roles",
  );

  val priorityRank: Int
    get() = when (this) {
      PLATINUM -> 3
      NORMAL -> 2
      CORPORATE -> 1
    }

  companion object {
    fun fromRaw(raw: String): AdminTier =
      entries.firstOrNull { it.name == raw.trim().uppercase(Locale.ROOT) } ?: NORMAL
  }
}

enum class RolePreviewOption(
  val label: String,
  val shortLabel: String,
  val simulatedRole: CollaboratorRole,
  val simulatedAdminTier: AdminTier?,
) {
  ADMIN_PLATINUM("Administrativo Platinum", "Platinum", CollaboratorRole.ADMIN, AdminTier.PLATINUM),
  ADMIN_CORPORATE("Administrativo Corporativo", "Corporativo", CollaboratorRole.ADMIN, AdminTier.CORPORATE),
  ADMIN_NORMAL("Administrativo Gold", "Admin Gold", CollaboratorRole.ADMIN, AdminTier.NORMAL),
  SUPERVISOR("Supervisor", "Supervisor", CollaboratorRole.SUPERVISOR, null),
  EDITOR("Técnico", "Técnico", CollaboratorRole.EDITOR, null),
  BODEGUERO("Bodeguero", "Bodeguero", CollaboratorRole.BODEGUERO, null),
  VIEWER("Invitado", "Invitado", CollaboratorRole.VIEWER, null);

  fun next(): RolePreviewOption {
    val all = entries
    return all[(all.indexOf(this) + 1) % all.size]
  }
}

data class EffectiveUserCapabilities(
  val isRealPlatinum: Boolean = false,
  val realAdminTier: AdminTier? = null,
  val activePreview: RolePreviewOption? = null,
  val isAnyAdminReal: Boolean = false,
  val isAnyAdminEffective: Boolean = false,
  val isAnySupervisorEffective: Boolean = false,
  val effectiveAdminTier: AdminTier? = null,
  val isWorkspaceLoading: Boolean = false,
  val hasWorkspaceAccess: Boolean = true,
  val isBodegueroEffective: Boolean = false,
  val isTemporaryBodeguero: Boolean = false,
  val isOfficialBodeguero: Boolean = false,
  val canApproveAttendance: Boolean = true,
) {
  val isPreviewActive: Boolean
    get() = isRealPlatinum && activePreview != null

  val canRotateRoles: Boolean
    get() = isRealPlatinum

  val isCorporateSolo: Boolean
    get() = effectiveAdminTier == AdminTier.CORPORATE

  val isOfficialBodegueroOnly: Boolean
    get() = isOfficialBodeguero &&
      !isAnyAdminEffective &&
      !isAnySupervisorEffective &&
      !isTemporaryBodeguero

  val isBodegueroSolo: Boolean
    get() = (isOfficialBodeguero || (isBodegueroEffective && !isTemporaryBodeguero)) &&
      !isAnyAdminEffective && !isAnySupervisorEffective

  val hasBodegaNavTab: Boolean
    get() = hasWorkspaceAccess && (isBodegueroSolo || (isCorporateSolo && isBodegueroEffective))

  val canSeeProjectsTab: Boolean
    get() = hasWorkspaceAccess && effectiveAdminTier != AdminTier.CORPORATE && !isBodegueroSolo

  val isNonCorporateAdmin: Boolean
    get() = isAnyAdminEffective && effectiveAdminTier != AdminTier.CORPORATE

  val canApproveAllAttendanceRequests: Boolean
    get() = isNonCorporateAdmin && canApproveAttendance

  val canManageWorkerProfiles: Boolean
    get() = isNonCorporateAdmin

  val canApproveSupervisorInbox: Boolean
    get() = canApproveAllAttendanceRequests

  val isSoloRestrictedAttendance: Boolean
    get() = isCorporateSolo || isBodegueroSolo

  val isPlatinumEffective: Boolean
    get() = effectiveAdminTier == AdminTier.PLATINUM

  val canUseConsumableListsRole: Boolean
    get() = (isBodegueroEffective || effectiveAdminTier != AdminTier.CORPORATE) &&
      (activePreview?.simulatedRole != CollaboratorRole.VIEWER) &&
      (isAnyAdminEffective || isAnySupervisorEffective || isBodegueroEffective)

  val statusLabel: String
    get() = when {
      activePreview != null -> "Vista previa: ${activePreview.label}"
      isTemporaryBodeguero && !isOfficialBodeguero -> when {
        isCorporateSolo -> "Corporativo · Bodeguero temp."
        realAdminTier != null -> "${realAdminTier.shortLabel} · Bodeguero temp."
        isAnySupervisorEffective -> "Supervisor · Bodeguero temp."
        else -> "Bodeguero temporal"
      }
      realAdminTier != null -> realAdminTier.label
      isAnySupervisorEffective -> "Supervisor"
      isBodegueroSolo -> "Bodeguero"
      else -> ""
    }
}

@Keep
@IgnoreExtraProperties
data class MemberProfile(
  val email: String = "",
  val displayName: String = "",
  val photoUrl: String = "",
  val role: String = CollaboratorRole.VIEWER.name,
) {
  val resolvedRole: CollaboratorRole
    get() = CollaboratorRole.fromRaw(role)

  fun toMap(): Map<String, Any> = mapOf(
    "email" to email.trim().lowercase(Locale.ROOT),
    "displayName" to displayName.trim().take(100),
    "photoUrl" to photoUrl.trim().take(500),
    "role" to resolvedRole.name,
  )
}

@Keep
@IgnoreExtraProperties
data class WorkerProjectAssignment(
  val projectId: String = "",
  val startDate: String = "", // yyyy-MM-dd
  val endDate: String = "", // yyyy-MM-dd
) {
  fun toMap(): Map<String, Any> = buildMap {
    put("projectId", projectId.trim().take(128))
    if (startDate.isNotBlank()) put("startDate", startDate.trim().take(16))
    if (endDate.isNotBlank()) put("endDate", endDate.trim().take(16))
  }
}

@Keep
@IgnoreExtraProperties
data class WorkerProfile(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val sourceProjectId: String = "",
  val adminEmails: List<String> = emptyList(),
  val viewerEmails: List<String> = emptyList(),
  val email: String = "",
  val displayName: String = "",
  val photoUrl: String = "",
  val role: String = CollaboratorRole.EDITOR.name,
  val adminTier: String = AdminTier.NORMAL.name,
  val userCode: String = "",
  val temporaryWarehouseKeeper: Boolean = false,
  val canApproveAttendance: Boolean = true,
  val irataLevel: String = "",
  val irataRenewalDate: String = "",
  val gwoCert: String = "",
  val gwoRenewalDate: String = "",
  val driverLicense: String = "",
  val contractEndDate: String = "", // yyyy-MM-dd
  val projectAssignments: List<WorkerProjectAssignment> = emptyList(),
  val notes: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  @get:Exclude
  val normalizedEmail: String
    get() = email.trim().lowercase(Locale.ROOT)

  @get:Exclude
  val normalizedUserCode: String
    get() = normalizeUserCode(userCode)

  @get:Exclude
  val resolvedRole: CollaboratorRole
    get() = CollaboratorRole.fromRaw(role)

  @get:Exclude
  val resolvedAdminTier: AdminTier
    get() = AdminTier.fromRaw(adminTier)

  @get:Exclude
  val isEligibleAttendanceApprover: Boolean
    get() = resolvedRole.isAdminRole && resolvedAdminTier != AdminTier.CORPORATE

  @get:Exclude
  val resolvedCanApproveAttendance: Boolean
    get() = isEligibleAttendanceApprover && canApproveAttendance

  @get:Exclude
  val hasValidAttendanceFicha: Boolean
    get() = normalizedEmail.contains("@") && normalizedUserCode.isNotBlank()

  fun assignmentForProject(projectId: String): WorkerProjectAssignment? {
    val cleanId = projectId.trim()
    if (cleanId.isBlank()) return null
    return projectAssignments.firstOrNull { it.projectId == cleanId }
  }

  fun bestDisplayName(): String =
    displayName.trim().ifBlank { normalizedEmail.substringBefore("@").ifBlank { "Integrante" } }
}

fun normalizeUserCode(raw: String): String =
  raw.trim().uppercase(Locale.ROOT).take(30)

fun isAttendanceEligibleIdentity(
  workerProfiles: List<WorkerProfile>,
  email: String = "",
  userCode: String = "",
  uid: String = "",
): Boolean =
  resolveWorkerProfileForIdentity(
    workerProfiles = workerProfiles,
    email = email,
    userCode = userCode,
    uid = uid,
  )?.hasValidAttendanceFicha == true

fun resolveWorkerProfileForIdentity(
  workerProfiles: List<WorkerProfile>,
  email: String = "",
  userCode: String = "",
  uid: String = "",
): WorkerProfile? {
  val cleanCode = normalizeUserCode(userCode)
  val cleanEmail = email.trim().lowercase(Locale.ROOT)
  if (cleanCode.isNotBlank()) {
    val byCode = workerProfiles.firstOrNull { normalizeUserCode(it.userCode) == cleanCode }
    if (byCode != null) return byCode
  }
  if (cleanEmail.isNotBlank()) {
    val byEmail = workerProfiles.firstOrNull { it.normalizedEmail == cleanEmail }
    if (byEmail != null) return byEmail
  }
  if (uid.isNotBlank()) {
    val byUidEmail = workerProfiles.firstOrNull { it.normalizedEmail.equals(uid.trim(), ignoreCase = true) }
    if (byUidEmail != null) return byUidEmail
  }
  return null
}

fun resolveCanonicalPersonKey(
  userId: String = "",
  email: String = "",
  userCode: String = "",
  workerProfiles: List<WorkerProfile> = emptyList(),
): String {
  val matched = resolveWorkerProfileForIdentity(
    workerProfiles = workerProfiles,
    email = email,
    userCode = userCode,
    uid = userId,
  )
  if (matched != null && matched.normalizedEmail.isNotBlank()) {
    return matched.normalizedEmail
  }
  val cleanCode = normalizeUserCode(userCode)
  if (cleanCode.isNotBlank()) return "code:$cleanCode"
  val cleanEmail = email.trim().lowercase(Locale.ROOT)
  if (cleanEmail.isNotBlank()) return cleanEmail
  return userId.trim()
}

fun workerProfileDocId(emailOrName: String): String {
  val clean = emailOrName.trim().lowercase(Locale.ROOT)
    .replace("@", "_at_")
    .replace(Regex("[^a-z0-9_-]"), "_")
    .take(90)
    .ifBlank { "perfil" }
  return "wp_$clean"
}

@Keep
@IgnoreExtraProperties
data class TaskStageWorkDay(
  val date: String = "", // dd/MM/yyyy
  val note: String = "",
  val calibratedPercent: Double? = null, // 0.0..100.0 opcional
) {
  fun toMap(): Map<String, Any> = buildMap {
    put("date", date.trim().take(32))
    val cleanNote = note.trim().take(200)
    if (cleanNote.isNotEmpty()) put("note", cleanNote)
    val cleanCal = normalizeOptionalPercent(calibratedPercent)
    if (cleanCal != null) put("calibratedPercent", cleanCal)
  }
}

@Keep
@IgnoreExtraProperties
data class TaskStage(
  val stageId: String = "",
  val name: String = "",
  val completed: Boolean = false,
  val completedDate: String = "",
  val plannedDate: String = "", // dd/MM/yyyy (fecha tentativa futura opcional)
  val workDays: List<TaskStageWorkDay> = emptyList(),
  val calibratedPercent: Double? = null, // 0.0..100.0 opcional acumulado en este procedimiento
) {
  fun toMap(): Map<String, Any> = buildMap {
    put("stageId", stageId)
    put("name", name)
    put("completed", completed)
    put("completedDate", completedDate)
    val cleanPlanned = plannedDate.trim().take(32)
    if (cleanPlanned.isNotEmpty()) put("plannedDate", cleanPlanned)
    val cleanWorkDays = normalizeStageWorkDays(workDays)
    if (cleanWorkDays.isNotEmpty()) put("workDays", cleanWorkDays.map { it.toMap() })
    val cleanCal = normalizeOptionalPercent(calibratedPercent)
    if (cleanCal != null) put("calibratedPercent", cleanCal)
  }
}

@Keep
@IgnoreExtraProperties
data class Project(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val ownerEmail: String = "",
  val name: String = "",
  val siteName: String = "",
  val code: String = "",
  val projectType: String = ProjectType.POLIPASTO.name,
  val displaced: Boolean = false,
  val startDate: String = "", // yyyy-MM-dd
  val endDate: String = "", // yyyy-MM-dd
  val totalTasks: Long = 0L,
  val completedTasks: Long = 0L,
  val partialTasks: Long = 0L,
  val totalSteps: Long = 0L,
  val completedSteps: Long = 0L,
  val progressPercent: Double = 0.0,
  val memberEmails: List<String> = emptyList(),
  val editorEmails: List<String> = emptyList(),
  val bodegueroEmails: List<String> = emptyList(),
  val supervisorEmails: List<String> = emptyList(),
  val adminEmails: List<String> = emptyList(),
  val adminTiers: Map<String, String> = emptyMap(),
  val attendanceExemptEmails: List<String> = emptyList(),
  val memberProfiles: List<MemberProfile> = emptyList(),
  val crewRoster: List<CrewMember> = emptyList(),
  val overtimePolicy: OvertimePolicy? = null,
  val reportManagerName: String = "",
  val reportRecipientEmail: String = "",
  val reportCcEmails: String = "",
  val deleted: Boolean = false,
  val deletedAtMillis: Long = 0L,
  val deletedByEmail: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  val resolvedType: ProjectType
    get() = ProjectType.fromRaw(projectType)

  fun isAttendanceExempt(emailLower: String): Boolean {
    val clean = emailLower.trim().lowercase(Locale.ROOT)
    if (clean.isBlank()) return false
    return attendanceExemptEmails.any { it.trim().equals(clean, ignoreCase = true) }
  }

  fun resolvedAdminEmails(): List<String> {
    val cleanOwner = ownerEmail.trim().lowercase(Locale.ROOT)
    val base = if (adminEmails.isNotEmpty()) adminEmails else listOfNotNull(cleanOwner.takeIf { it.isNotBlank() })
    return (base + listOfNotNull(cleanOwner.takeIf { it.isNotBlank() }))
      .map { it.trim().lowercase(Locale.ROOT) }
      .filter { it.isNotBlank() }
      .distinct()
  }

  fun isOwner(uid: String): Boolean = ownerId == uid

  fun isAdmin(emailLower: String, uid: String): Boolean =
    ownerId == uid ||
      ownerEmail.equals(emailLower, ignoreCase = true) ||
      adminEmails.any { it.equals(emailLower, ignoreCase = true) }

  fun isSupervisor(emailLower: String): Boolean =
    supervisorEmails.any { it.equals(emailLower, ignoreCase = true) }

  fun isBodeguero(emailLower: String): Boolean =
    bodegueroEmails.any { it.equals(emailLower, ignoreCase = true) }

  fun adminTierForEmail(emailLower: String): AdminTier? {
    val clean = emailLower.trim().lowercase(Locale.ROOT)
    if (clean.isBlank()) return null
    val explicit = adminTiers.entries.firstOrNull { it.key.equals(clean, ignoreCase = true) }?.value
    if (!explicit.isNullOrBlank()) return AdminTier.fromRaw(explicit)
    if (clean.equals(ownerEmail.trim(), ignoreCase = true)) return AdminTier.PLATINUM
    if (adminEmails.any { it.equals(clean, ignoreCase = true) }) return AdminTier.NORMAL
    return null
  }

  fun canEdit(emailLower: String, uid: String): Boolean =
    isAdmin(emailLower, uid) ||
      isSupervisor(emailLower) ||
      isBodeguero(emailLower) ||
      editorEmails.any { it.equals(emailLower, ignoreCase = true) }

  fun canDelete(emailLower: String, uid: String): Boolean = isAdmin(emailLower, uid)

  fun roleFor(emailLower: String, uid: String): CollaboratorRole = when {
    ownerId == uid || ownerEmail.equals(emailLower, ignoreCase = true) -> CollaboratorRole.OWNER
    adminEmails.any { it.equals(emailLower, ignoreCase = true) } -> CollaboratorRole.ADMIN
    supervisorEmails.any { it.equals(emailLower, ignoreCase = true) } -> CollaboratorRole.SUPERVISOR
    bodegueroEmails.any { it.equals(emailLower, ignoreCase = true) } -> CollaboratorRole.BODEGUERO
    editorEmails.any { it.equals(emailLower, ignoreCase = true) } -> CollaboratorRole.EDITOR
    else -> CollaboratorRole.VIEWER
  }

  fun roleForEmail(emailLower: String): CollaboratorRole = when {
    emailLower.equals(ownerEmail, ignoreCase = true) -> CollaboratorRole.OWNER
    adminEmails.any { it.equals(emailLower, ignoreCase = true) } -> CollaboratorRole.ADMIN
    supervisorEmails.any { it.equals(emailLower, ignoreCase = true) } -> CollaboratorRole.SUPERVISOR
    bodegueroEmails.any { it.equals(emailLower, ignoreCase = true) } -> CollaboratorRole.BODEGUERO
    editorEmails.any { it.equals(emailLower, ignoreCase = true) } -> CollaboratorRole.EDITOR
    else -> CollaboratorRole.VIEWER
  }
}

@Keep
@IgnoreExtraProperties
data class ProjectTask(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val projectId: String = "",
  val memberEmails: List<String> = emptyList(),
  val editorEmails: List<String> = emptyList(),
  val bodegueroEmails: List<String> = emptyList(),
  val supervisorEmails: List<String> = emptyList(),
  val adminEmails: List<String> = emptyList(),
  val title: String = "",
  val subtitle: String = "",
  val sortOrder: Long = 0L,
  val progressPercent: Long = 0L,
  val stages: List<TaskStage> = emptyList(),
  val firstPartDate: String = "",
  val secondPartDate: String = "",
  val hoistResult: String = "", // "", "CERTIFICADO", "NO_CERTIFICADO"
  val observation: String = "",
  val preRepairWorkDays: List<TaskStageWorkDay> = emptyList(),
  val calibratedProgressPercent: Double? = null,
  val deleted: Boolean = false,
  val deletedAtMillis: Long = 0L,
  val deletedByEmail: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val hasPendingWrites: Boolean = false,
) {
  val isHoistCertified: Boolean
    get() = (secondPartDate.isNotBlank() && hoistResult != HOIST_RESULT_FAILED) ||
      (hoistResult == HOIST_RESULT_CERTIFIED)

  val isHoistFailed: Boolean
    get() = secondPartDate.isNotBlank() && hoistResult == HOIST_RESULT_FAILED

  val isHoistCompleted: Boolean
    get() = isHoistCertified || isHoistFailed

  val hoistStatusLabel: String
    get() = when {
      isHoistFailed -> "No certificado"
      secondPartDate.isNotBlank() || progressPercent >= 100L -> "Certificado"
      firstPartDate.isNotBlank() || progressPercent >= 50L -> "50%"
      else -> "Pendiente"
    }

  companion object {
    const val HOIST_RESULT_CERTIFIED = "CERTIFICADO"
    const val HOIST_RESULT_FAILED = "NO_CERTIFICADO"
  }
}

@Keep
@IgnoreExtraProperties
data class TaskVoiceNote(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val projectId: String = "",
  val taskId: String = "",
  val memberEmails: List<String> = emptyList(),
  val editorEmails: List<String> = emptyList(),
  val bodegueroEmails: List<String> = emptyList(),
  val supervisorEmails: List<String> = emptyList(),
  val adminEmails: List<String> = emptyList(),
  val authorEmail: String = "",
  val authorName: String = "",
  val mimeType: String = "audio/mp4",
  val audioBase64: String = "",
  val durationMs: Long = 0L,
  val createdAtMillis: Long = 0L,
  val deleted: Boolean = false,
  val deletedAtMillis: Long = 0L,
  val deletedByEmail: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val hasPendingWrites: Boolean = false,
)

const val STANDALONE_OFICINA_PROJECT_ID = "standalone_oficina"
const val STANDALONE_BODEGA_PROJECT_ID = "standalone_bodega"

fun isStandaloneAttendanceProjectId(projectId: String): Boolean =
  projectId == STANDALONE_OFICINA_PROJECT_ID || projectId == STANDALONE_BODEGA_PROJECT_ID

fun createStandaloneAttendanceProject(
  isCorporate: Boolean,
  ownerId: String = "",
  ownerEmail: String = "",
  adminEmails: List<String> = emptyList(),
  adminTiers: Map<String, String> = emptyMap(),
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
): Project {
  val id = if (isCorporate) STANDALONE_OFICINA_PROJECT_ID else STANDALONE_BODEGA_PROJECT_ID
  val workType = if (isCorporate) AttendanceWorkType.OFICINA else AttendanceWorkType.BODEGA
  val cleanOwner = ownerEmail.trim().lowercase(Locale.ROOT)
  val rawAdmins = adminEmails
    .map { it.trim().lowercase(Locale.ROOT) }
    .filter { it.isNotBlank() }
    .distinct()
  val cleanAdmins = if (cleanOwner.isNotBlank() && cleanOwner !in rawAdmins) {
    rawAdmins.take(29)
  } else {
    rawAdmins.take(30)
  }
  val mergedMembers = (listOf(cleanOwner) + cleanAdmins)
    .filter { it.isNotBlank() }
    .distinct()
    .take(30)
  return Project(
    id = id,
    ownerId = ownerId,
    ownerEmail = cleanOwner,
    name = codeCatalog.labelFor(workType),
    siteName = if (isCorporate) "Corporativo" else "Bodega",
    code = codeCatalog.codeFor(workType),
    memberEmails = mergedMembers,
    editorEmails = listOf(cleanOwner).filter { it.isNotBlank() },
    bodegueroEmails = if (!isCorporate && cleanOwner.isNotBlank()) listOf(cleanOwner) else emptyList(),
    adminEmails = cleanAdmins,
    adminTiers = adminTiers.entries
      .filter { it.key.isNotBlank() }
      .take(30)
      .associate { it.key.trim().lowercase(Locale.ROOT) to it.value },
  )
}

data class ActivityCodeOverride(
  val code: String = "",
  val label: String = "",
)

data class CustomAttendanceActivity(
  val id: String = "",
  val code: String = "",
  val label: String = "",
) {
  val pillLabel: String
    get() = if (code.trim().isNotBlank()) "${code.trim()} · ${label.trim()}" else label.trim()
}

data class WorkspaceCodeCatalog(
  val activityCodes: Map<String, ActivityCodeOverride> = emptyMap(),
  val customActivities: List<CustomAttendanceActivity> = emptyList(),
) {
  fun findCustom(customActivityId: String): CustomAttendanceActivity? {
    val cleanId = customActivityId.trim()
    if (cleanId.isBlank()) return null
    return customActivities.firstOrNull { it.id == cleanId }
  }

  fun codeFor(workType: AttendanceWorkType, customActivityId: String = ""): String {
    if (workType == AttendanceWorkType.CUSTOM) {
      return findCustom(customActivityId)?.code?.trim().orEmpty()
    }
    if (workType.fixedCode.isBlank()) return ""
    val override = activityCodes[workType.name]
    return override?.code?.trim()?.takeIf { it.isNotBlank() } ?: workType.fixedCode
  }

  fun labelFor(workType: AttendanceWorkType, customActivityId: String = ""): String {
    if (workType == AttendanceWorkType.CUSTOM) {
      return findCustom(customActivityId)?.label?.trim().orEmpty().ifBlank { "Personalizada" }
    }
    val override = activityCodes[workType.name]
    return override?.label?.trim()?.takeIf { it.isNotBlank() } ?: workType.excelLabel
  }

  fun pillLabelFor(workType: AttendanceWorkType, customActivityId: String = ""): String {
    if (workType == AttendanceWorkType.CUSTOM) {
      val item = findCustom(customActivityId)
      val c = item?.code?.trim().orEmpty()
      val l = item?.label?.trim().orEmpty().ifBlank { "Personalizada" }
      return if (c.isNotBlank()) "$c · $l" else l
    }
    if (workType == AttendanceWorkType.PROYECTO) return workType.label
    val c = codeFor(workType)
    val l = labelFor(workType)
    return if (c.isNotBlank()) "$c · $l" else l
  }

  fun toFirestoreMap(): Map<String, Any> = mapOf(
    "activityCodes" to activityCodes.entries
      .filter { (key, _) -> AttendanceWorkType.entries.any { wt -> wt.fixedCode.isNotBlank() && wt.name == key } }
      .associate { (key, value) ->
        key to mapOf(
          "code" to value.code.trim().take(30),
          "label" to value.label.trim().take(60),
        )
      },
    "customActivities" to customActivities
      .filter { it.label.trim().isNotBlank() }
      .take(30)
      .map { item ->
        mapOf(
          "id" to item.id.trim().ifBlank { UUID.randomUUID().toString().take(12) }.take(64),
          "code" to item.code.trim().take(30),
          "label" to item.label.trim().take(60),
        )
      },
  )

  companion object {
    val editableBuiltInTypes: List<AttendanceWorkType> = listOf(
      AttendanceWorkType.OFICINA,
      AttendanceWorkType.BODEGA,
      AttendanceWorkType.VIAJE,
      AttendanceWorkType.CURSO,
      AttendanceWorkType.CONGRESO,
      AttendanceWorkType.CASA,
    )
  }
}

data class UserAttendanceMarkingSetting(
  val showViaje: Boolean = true,
  val showCongreso: Boolean = true,
  val showCurso: Boolean = true,
  val showOficina: Boolean = true,
) {
  fun toFirestoreMap(): Map<String, Any> = mapOf(
    "showViaje" to showViaje,
    "showCongreso" to showCongreso,
    "showCurso" to showCurso,
    "showOficina" to showOficina,
  )
}

data class AttendanceMarkingSettings(
  val showViaje: Boolean = true,
  val showCongreso: Boolean = true,
  val showCurso: Boolean = true,
  val showOficina: Boolean = true,
  val userSettings: Map<String, UserAttendanceMarkingSetting> = emptyMap(),
) {
  fun forUser(email: String): UserAttendanceMarkingSetting {
    val clean = email.trim().lowercase(Locale.ROOT)
    if (clean.isNotBlank()) {
      userSettings[clean]?.let { return it }
    }
    return UserAttendanceMarkingSetting(
      showViaje = showViaje,
      showCongreso = showCongreso,
      showCurso = showCurso,
      showOficina = showOficina,
    )
  }

  fun withUserSetting(email: String, setting: UserAttendanceMarkingSetting): AttendanceMarkingSettings {
    val clean = email.trim().lowercase(Locale.ROOT)
    if (clean.isBlank()) {
      val next = userSettings.mapValues { (_, prev) ->
        prev.copy(
          showViaje = if (setting.showViaje != showViaje) setting.showViaje else prev.showViaje,
          showCongreso = if (setting.showCongreso != showCongreso) setting.showCongreso else prev.showCongreso,
          showCurso = if (setting.showCurso != showCurso) setting.showCurso else prev.showCurso,
          showOficina = if (setting.showOficina != showOficina) setting.showOficina else prev.showOficina,
        )
      }
      return copy(
        showViaje = setting.showViaje,
        showCongreso = setting.showCongreso,
        showCurso = setting.showCurso,
        showOficina = setting.showOficina,
        userSettings = next,
      )
    }
    val next = userSettings.toMutableMap()
    next[clean] = setting
    return copy(userSettings = next)
  }

  fun disabledForAll(emails: Collection<String>): AttendanceMarkingSettings {
    val allOff = UserAttendanceMarkingSetting(
      showViaje = false,
      showCongreso = false,
      showCurso = false,
      showOficina = false,
    )
    val next = userSettings.toMutableMap()
    next.keys.forEach { k -> next[k] = allOff }
    emails.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.forEach { em ->
      next[em] = allOff
    }
    return copy(
      showViaje = false,
      showCongreso = false,
      showCurso = false,
      showOficina = false,
      userSettings = next,
    )
  }

  fun isWorkTypeEnabled(workType: AttendanceWorkType, userEmail: String = ""): Boolean {
    val resolved = forUser(userEmail)
    return when (workType) {
      AttendanceWorkType.VIAJE -> resolved.showViaje
      AttendanceWorkType.CONGRESO -> resolved.showCongreso
      AttendanceWorkType.CURSO -> resolved.showCurso
      AttendanceWorkType.OFICINA -> resolved.showOficina
      else -> true
    }
  }

  fun toFirestoreMap(): Map<String, Any> = buildMap {
    put("showViaje", showViaje)
    put("showCongreso", showCongreso)
    put("showCurso", showCurso)
    put("showOficina", showOficina)
    if (userSettings.isNotEmpty()) {
      put("userSettings", userSettings.mapValues { (_, v) -> v.toFirestoreMap() })
    }
  }
}

enum class AttendanceWorkType(
  val label: String,
  val excelLabel: String,
  val fixedCode: String = "",
) {
  PROYECTO("En proyecto", "Proyecto", ""),
  OFICINA("Oficina", "Oficina", "005"),
  BODEGA("Bodega", "Bodega", "002"),
  VIAJE("Viaje", "Viaje", "003"),
  CURSO("Curso", "Curso", "004"),
  CONGRESO("Congreso", "Congreso", "006"),
  CASA("En casa", "En casa", "001"),
  CUSTOM("Personalizada", "Personalizada", "");

  val isFixedActivity: Boolean
    get() = fixedCode.isNotBlank()

  val isCustomActivity: Boolean
    get() = this == CUSTOM

  val allowsCrewSelection: Boolean
    get() = this == PROYECTO || this == CUSTOM

  val isSoloOnly: Boolean
    get() = !allowsCrewSelection

  val pillLabel: String
    get() = if (fixedCode.isNotBlank()) "$fixedCode · $label" else label

  companion object {
    val todaySelectableFixedTypes: List<AttendanceWorkType> = listOf(BODEGA, VIAJE, CURSO, CONGRESO)
    val corporateSoloTypes: List<AttendanceWorkType> = listOf(OFICINA, VIAJE, CURSO, CONGRESO)
    val bodegueroSoloTypes: List<AttendanceWorkType> = listOf(BODEGA, VIAJE, CURSO, CONGRESO)
    val pastSelectableTypes: List<AttendanceWorkType> = listOf(PROYECTO, BODEGA, VIAJE, CURSO, CONGRESO)

    fun selectableTypesFor(
      isCorporateSolo: Boolean,
      isBodegueroSolo: Boolean,
      includeProyecto: Boolean = true,
      markingSettings: AttendanceMarkingSettings = AttendanceMarkingSettings(),
      userEmail: String = "",
      includeOficina: Boolean = false,
    ): List<AttendanceWorkType> =
      when {
        isCorporateSolo -> corporateSoloTypes
        isBodegueroSolo -> bodegueroSoloTypes
        includeProyecto -> if (includeOficina) {
          listOf(PROYECTO, OFICINA, BODEGA, VIAJE, CURSO, CONGRESO)
        } else {
          listOf(PROYECTO, BODEGA, VIAJE, CURSO, CONGRESO)
        }
        else -> if (includeOficina) {
          listOf(OFICINA, BODEGA, VIAJE, CURSO, CONGRESO)
        } else {
          todaySelectableFixedTypes
        }
      }.filter { markingSettings.isWorkTypeEnabled(it, userEmail) }

    fun pastSelectableTypesFor(
      markingSettings: AttendanceMarkingSettings = AttendanceMarkingSettings(),
      userEmail: String = "",
      isCorporateSolo: Boolean = false,
      isBodegueroSolo: Boolean = false,
      includeOficina: Boolean = false,
    ): List<AttendanceWorkType> =
      when {
        isCorporateSolo -> corporateSoloTypes
        isBodegueroSolo -> bodegueroSoloTypes
        includeOficina -> listOf(PROYECTO, OFICINA, BODEGA, VIAJE, CURSO, CONGRESO)
        else -> pastSelectableTypes
      }.filter { markingSettings.isWorkTypeEnabled(it, userEmail) }

    fun fromRaw(raw: String): AttendanceWorkType =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: PROYECTO
  }
}

fun allowsCrewSelection(workType: AttendanceWorkType): Boolean = workType.allowsCrewSelection

enum class AttendanceModality(val label: String) {
  NORMAL("Normal"),
  STANDBY("Standby");

  companion object {
    fun fromRaw(raw: String): AttendanceModality =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: NORMAL
  }
}

@Keep
@IgnoreExtraProperties
data class AttendanceRecord(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val userId: String = "",
  val userEmail: String = "",
  val userName: String = "",
  val userCode: String = "",
  val markedByEmail: String = "",
  val markedByName: String = "",
  val markedAtMillis: Long = 0L,
  val approvedByEmail: String = "",
  val approvedByName: String = "",
  val projectId: String = "",
  val projectName: String = "",
  val projectCode: String = "",
  val workType: String = AttendanceWorkType.PROYECTO.name,
  val customActivityId: String = "",
  val modality: String = AttendanceModality.NORMAL.name,
  val memberEmails: List<String> = emptyList(),
  val editorEmails: List<String> = emptyList(),
  val bodegueroEmails: List<String> = emptyList(),
  val supervisorEmails: List<String> = emptyList(),
  val adminEmails: List<String> = emptyList(),
  val dateKey: String = "", // yyyy-MM-dd
  val displayDate: String = "", // dd/MM/yyyy
  val monthKey: String = "", // yyyy-MM
  val entryTime: String = "", // HH:mm
  val lunchTime: String = "", // HH:mm (1h break when present)
  val exitTime: String = "", // HH:mm
  val entryLat: Double? = null,
  val entryLon: Double? = null,
  val exitLat: Double? = null,
  val exitLon: Double? = null,
  val holiday: Boolean = false,
  val manualTime: Boolean = false,
  val telegramEntryMessageId: Long = 0L,
  val telegramExitMessageId: Long = 0L,
  val note: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val hasPendingWrites: Boolean = false,
) {
  @get:Exclude
  val resolvedWorkType: AttendanceWorkType
    get() = AttendanceWorkType.fromRaw(workType)

  @get:Exclude
  val resolvedModality: AttendanceModality
    get() = if (resolvedWorkType == AttendanceWorkType.PROYECTO) {
      AttendanceModality.fromRaw(modality)
    } else {
      AttendanceModality.NORMAL
    }

  @get:Exclude
  val hasLunch: Boolean
    get() = lunchTime.trim().isNotBlank() && parseTimeToMinutes(lunchTime) != null

  @get:Exclude
  val uniqueRecordKey: String
    get() = "${projectId}_$id"

  @get:Exclude
  val durationMinutes: Int
    get() = if (resolvedWorkType == AttendanceWorkType.CASA) 0 else calculateShiftMinutes(entryTime, exitTime, hasLunch)

  fun resolvedCode(
    projectsById: Map<String, Project> = emptyMap(),
    codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  ): String {
    val wt = resolvedWorkType
    if (wt == AttendanceWorkType.CUSTOM) {
      val catalogCode = codeCatalog.codeFor(wt, customActivityId)
      if (catalogCode.isNotBlank()) return catalogCode
      return projectCode.trim()
    }
    if (wt.fixedCode.isNotBlank()) return codeCatalog.codeFor(wt)
    if (projectCode.isNotBlank()) return projectCode.trim()
    return projectsById[projectId]?.code?.trim().orEmpty()
  }

  fun resolvedPlaceName(
    projectsById: Map<String, Project> = emptyMap(),
    codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  ): String {
    val wt = resolvedWorkType
    return when (wt) {
      AttendanceWorkType.PROYECTO -> projectsById[projectId]?.name?.ifBlank { projectName } ?: projectName.ifBlank { "Proyecto" }
      AttendanceWorkType.CUSTOM -> codeCatalog.findCustom(customActivityId)?.label?.trim()?.takeIf { it.isNotBlank() }
        ?: projectName.ifBlank { "Personalizada" }
      AttendanceWorkType.CASA -> codeCatalog.labelFor(AttendanceWorkType.CASA)
      else -> codeCatalog.labelFor(wt)
    }
  }

  @get:Exclude
  val resolvedMarkedAtMillis: Long
    get() = when {
      markedAtMillis > 0L -> markedAtMillis
      updatedAt != null -> updatedAt.toDate().time
      createdAt != null -> createdAt.toDate().time
      else -> 0L
    }

  val normalizedEmail: String
    get() = userEmail.trim().lowercase(Locale.ROOT)

  @get:Exclude
  val normalizedUserCode: String
    get() = normalizeUserCode(userCode)

  fun belongsToUser(
    uid: String,
    emailLower: String,
    targetUserCode: String = "",
    workerProfiles: List<WorkerProfile> = emptyList(),
  ): Boolean {
    val cleanEmail = emailLower.trim().lowercase(Locale.ROOT)
    val cleanCode = normalizeUserCode(targetUserCode).ifBlank {
      workerProfiles.firstOrNull { cleanEmail.isNotBlank() && it.normalizedEmail == cleanEmail }
        ?.let { normalizeUserCode(it.userCode) }
        .orEmpty()
    }
    if (cleanEmail.isNotBlank() && normalizedEmail == cleanEmail) return true
    if (uid.isNotBlank() && userId == uid) return true
    if (cleanCode.isNotBlank() && normalizedUserCode.isNotBlank() && normalizedUserCode == cleanCode) return true
    if (workerProfiles.isNotEmpty()) {
      val recProfile = resolveWorkerProfileForIdentity(
        workerProfiles = workerProfiles,
        email = normalizedEmail,
        userCode = userCode,
        uid = userId,
      )
      val targetProfile = resolveWorkerProfileForIdentity(
        workerProfiles = workerProfiles,
        email = cleanEmail,
        userCode = cleanCode,
        uid = uid,
      )
      if (recProfile != null && targetProfile != null && recProfile.normalizedEmail == targetProfile.normalizedEmail) {
        return true
      }
    }
    return false
  }
}

@Keep
@IgnoreExtraProperties
data class CrewMember(
  val email: String = "",
  val displayName: String = "",
  val userCode: String = "",
) {
  val normalizedEmail: String
    get() = email.trim().lowercase(Locale.ROOT)

  @get:Exclude
  val normalizedUserCode: String
    get() = normalizeUserCode(userCode)

  fun bestLabel(): String = displayName.ifBlank { normalizedEmail.substringBefore("@") }

  fun toMap(): Map<String, Any> = buildMap {
    put("email", normalizedEmail.take(120))
    put("displayName", displayName.trim().take(100))
    val cleanCode = normalizedUserCode
    if (cleanCode.isNotBlank()) put("userCode", cleanCode)
  }
}

@Keep
@IgnoreExtraProperties
data class AttendanceCrew(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val projectId: String = "",
  val name: String = "",
  val memberEmails: List<String> = emptyList(),
  val editorEmails: List<String> = emptyList(),
  val bodegueroEmails: List<String> = emptyList(),
  val supervisorEmails: List<String> = emptyList(),
  val adminEmails: List<String> = emptyList(),
  val members: List<CrewMember> = emptyList(),
  val createdByEmail: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

enum class ApprovalRequestType(
  val label: String,
  val requiresAdminOnly: Boolean,
) {
  ENTRY("Registro de ingreso", requiresAdminOnly = true),
  MANUAL_ENTRY("Hora de ingreso manual", requiresAdminOnly = true),
  PAST_DATE("Registro de fecha anterior", requiresAdminOnly = true),
  EDIT_ATTENDANCE("Edición de asistencia marcada", requiresAdminOnly = true),
  DELETE_ATTENDANCE("Eliminación de asistencia marcada", requiresAdminOnly = true);

  companion object {
    fun fromRaw(raw: String): ApprovalRequestType =
      entries.firstOrNull { it.name == raw.trim().uppercase(Locale.ROOT) } ?: ENTRY
  }
}

enum class ApprovalStatus(val label: String) {
  PENDING("Pendiente"),
  APPROVED("Aprobada"),
  REJECTED("Rechazada");

  companion object {
    fun fromRaw(raw: String): ApprovalStatus =
      entries.firstOrNull { it.name == raw.trim().uppercase(Locale.ROOT) } ?: PENDING
  }
}

enum class ApprovalResolutionStatus {
  RESOLVED,
  ALREADY_RESOLVED,
}

@Keep
@IgnoreExtraProperties
data class AttendanceApprovalRequest(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val projectId: String = "",
  val projectName: String = "",
  val projectCode: String = "",
  val memberEmails: List<String> = emptyList(),
  val editorEmails: List<String> = emptyList(),
  val bodegueroEmails: List<String> = emptyList(),
  val supervisorEmails: List<String> = emptyList(),
  val adminEmails: List<String> = emptyList(),
  val requestType: String = ApprovalRequestType.ENTRY.name,
  val status: String = ApprovalStatus.PENDING.name,
  val requesterEmail: String = "",
  val requesterName: String = "",
  val requesterRole: String = CollaboratorRole.EDITOR.name,
  val targetRecordId: String = "",
  val targetUserEmail: String = "",
  val targetUserName: String = "",
  val userCode: String = "",
  val workType: String = AttendanceWorkType.PROYECTO.name,
  val customActivityId: String = "",
  val modality: String = AttendanceModality.NORMAL.name,
  val dateKey: String = "",
  val displayDate: String = "",
  val monthKey: String = "",
  val entryTime: String = "",
  val lunchTime: String = "",
  val exitTime: String = "",
  val originalSummary: String = "",
  val holiday: Boolean = false,
  val manualTime: Boolean = false,
  val latitude: Double? = null,
  val longitude: Double? = null,
  val note: String = "",
  val resolvedByEmail: String = "",
  val resolvedByName: String = "",
  val resolvedByRole: String = "",
  val resolutionNote: String = "",
  val requestedAtMillis: Long = 0L,
  val resolvedAtMillis: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val hasPendingWrites: Boolean = false,
) {
  @get:Exclude
  val resolvedType: ApprovalRequestType
    get() = ApprovalRequestType.fromRaw(requestType)

  @get:Exclude
  val resolvedStatus: ApprovalStatus
    get() = ApprovalStatus.fromRaw(status)

  @get:Exclude
  val resolvedWorkType: AttendanceWorkType
    get() = AttendanceWorkType.fromRaw(workType)

  @get:Exclude
  val resolvedModality: AttendanceModality
    get() = if (resolvedWorkType == AttendanceWorkType.PROYECTO) {
      AttendanceModality.fromRaw(modality)
    } else {
      AttendanceModality.NORMAL
    }

  @get:Exclude
  val resolvedRequesterRole: CollaboratorRole
    get() = CollaboratorRole.fromRaw(requesterRole)

  @get:Exclude
  val resolvedByRoleLabel: String
    get() = when {
      resolvedByRole.equals(CollaboratorRole.SUPERVISOR.name, ignoreCase = true) -> "Supervisor"
      resolvedByRole.equals(CollaboratorRole.ADMIN.name, ignoreCase = true) ||
        resolvedByRole.equals(CollaboratorRole.OWNER.name, ignoreCase = true) -> "Administrativo"
      else -> ""
    }

  @get:Exclude
  val isPending: Boolean
    get() = resolvedStatus == ApprovalStatus.PENDING
}

fun approvalNotificationKey(req: AttendanceApprovalRequest): String =
  "${req.id}_${req.status}_${req.resolvedAtMillis}"

fun attendanceDocId(emailOrKey: String, dateKey: String): String {
  val clean = emailOrKey.trim().lowercase(Locale.ROOT)
    .replace("@", "_at_")
    .replace(Regex("[^a-z0-9_-]"), "_")
    .take(90)
    .ifBlank { "member" }
  return "${clean}_${dateKey}"
}

fun attendanceMemberKeyId(emailOrKey: String): String {
  val clean = emailOrKey.trim().lowercase(Locale.ROOT)
    .replace("@", "_at_")
    .replace(Regex("[^a-z0-9_-]"), "_")
    .take(90)
    .ifBlank { "member" }
  return "member_$clean"
}

fun suggestCrewFromPreviousDay(
  records: List<AttendanceRecord>,
  projectId: String,
  targetDateKey: String,
): List<CrewMember> {
  val projectRecords = records.filter {
    it.projectId == projectId &&
      it.dateKey < targetDateKey &&
      (it.entryTime.isNotBlank() || it.exitTime.isNotBlank())
  }
  val latestDate = projectRecords.maxOfOrNull { it.dateKey } ?: return emptyList()
  return projectRecords
    .filter { it.dateKey == latestDate }
    .distinctBy { it.normalizedEmail.ifBlank { it.userId } }
    .map { rec ->
      CrewMember(
        email = rec.normalizedEmail.ifBlank { rec.userId },
        displayName = rec.userName.ifBlank { rec.normalizedEmail.substringBefore("@") },
        userCode = rec.normalizedUserCode,
      )
    }
}

data class ProjectMonthlyAttendance(
  val projectId: String,
  val projectName: String,
  val daysCount: Int,
  val shiftsCount: Int,
  val totalMinutes: Int,
)

fun netMinutesFromGrossSpan(grossMinutes: Int): Int =
  grossMinutes.coerceAtLeast(0)

fun policyProjectKeyForRecord(record: AttendanceRecord): String = when (record.resolvedWorkType) {
  AttendanceWorkType.BODEGA -> STANDALONE_BODEGA_PROJECT_ID
  AttendanceWorkType.OFICINA -> STANDALONE_OFICINA_PROJECT_ID
  else -> record.projectId
}

@Keep
@IgnoreExtraProperties
data class OvertimePolicy(
  val useDailySchedule: Boolean = true,
  val weeklyStandardHours: Int = 45,
  val monMinutes: Int = 600,
  val tueMinutes: Int = 600,
  val wedMinutes: Int = 600,
  val thuMinutes: Int = 600,
  val friMinutes: Int = 300,
  val satMinutes: Int = 0,
  val sunMinutes: Int = 0,
  val monWindow: String = "08:00-18:00",
  val tueWindow: String = "08:00-18:00",
  val wedWindow: String = "08:00-18:00",
  val thuWindow: String = "08:00-18:00",
  val friWindow: String = "08:00-13:00",
  val satWindow: String = "",
  val sunWindow: String = "",
  val saturday50: Boolean = true,
  val sunday50: Boolean = true,
  val saturday100: Boolean = false,
  val sunday100: Boolean = false,
  val holiday100: Boolean = true,
) {
  @get:Exclude
  val configuredWeeklyScheduleMinutes: Int
    get() = effectiveDailyMinutes(Calendar.MONDAY) +
      effectiveDailyMinutes(Calendar.TUESDAY) +
      effectiveDailyMinutes(Calendar.WEDNESDAY) +
      effectiveDailyMinutes(Calendar.THURSDAY) +
      effectiveDailyMinutes(Calendar.FRIDAY) +
      (if (saturday100 || saturday50) 0 else effectiveDailyMinutes(Calendar.SATURDAY)) +
      (if (sunday100 || sunday50) 0 else effectiveDailyMinutes(Calendar.SUNDAY))

  fun windowForDayOfWeek(dayOfWeek: Int): String = when (dayOfWeek) {
    Calendar.MONDAY -> monWindow
    Calendar.TUESDAY -> tueWindow
    Calendar.WEDNESDAY -> wedWindow
    Calendar.THURSDAY -> thuWindow
    Calendar.FRIDAY -> friWindow
    Calendar.SATURDAY -> satWindow
    Calendar.SUNDAY -> sunWindow
    else -> ""
  }

  fun parseWindowForDayOfWeek(dayOfWeek: Int): Pair<Int, Int>? =
    parseScheduleWindow(windowForDayOfWeek(dayOfWeek))

  fun hasColacionDeductionForDayOfWeek(dayOfWeek: Int): Boolean = false

  fun effectiveDailyMinutes(dayOfWeek: Int): Int {
    val parsed = parseWindowForDayOfWeek(dayOfWeek)
    return if (parsed != null) {
      (parsed.second - parsed.first).coerceAtLeast(0)
    } else {
      dailyLimitMinutesForDayOfWeek(dayOfWeek)
    }
  }

  fun dailyLimitMinutesForDayOfWeek(dayOfWeek: Int): Int = when (dayOfWeek) {
    Calendar.MONDAY -> monMinutes
    Calendar.TUESDAY -> tueMinutes
    Calendar.WEDNESDAY -> wedMinutes
    Calendar.THURSDAY -> thuMinutes
    Calendar.FRIDAY -> friMinutes
    Calendar.SATURDAY -> satMinutes
    Calendar.SUNDAY -> sunMinutes
    else -> 0
  }

  fun summaryScheduleLabel(): String {
    if (!useDailySchedule) return "Horario configurado"
    val monToThuSameWindow = monWindow.isNotBlank() &&
      monWindow == tueWindow && tueWindow == wedWindow && wedWindow == thuWindow
    val satSuffix = satWindow.trim().takeIf { it.isNotBlank() }?.let { " · S ${it.replace("-", "–")}" }.orEmpty()
    val sunSuffix = sunWindow.trim().takeIf { it.isNotBlank() }?.let { " · D ${it.replace("-", "–")}" }.orEmpty()
    if (monToThuSameWindow && friWindow.isNotBlank()) {
      return "Horario: L-J ${monWindow.replace("-", "–")} · V ${friWindow.replace("-", "–")}$satSuffix$sunSuffix"
    }
    val parts = buildList {
      if (monWindow.isNotBlank()) add("L ${monWindow.replace("-", "–")}")
      if (tueWindow.isNotBlank()) add("M ${tueWindow.replace("-", "–")}")
      if (wedWindow.isNotBlank()) add("X ${wedWindow.replace("-", "–")}")
      if (thuWindow.isNotBlank()) add("J ${thuWindow.replace("-", "–")}")
      if (friWindow.isNotBlank()) add("V ${friWindow.replace("-", "–")}")
      if (satWindow.isNotBlank()) add("S ${satWindow.replace("-", "–")}")
      if (sunWindow.isNotBlank()) add("D ${sunWindow.replace("-", "–")}")
    }
    return if (parts.isNotEmpty()) {
      "Horario: ${parts.joinToString(" · ")}"
    } else {
      "Horario diario configurado"
    }
  }

  fun toMap(): Map<String, Any> = buildMap {
    put("useDailySchedule", useDailySchedule)
    put("weeklyStandardHours", weeklyStandardHours.coerceIn(1, 80))
    put("monMinutes", effectiveDailyMinutes(Calendar.MONDAY).coerceIn(0, 1440))
    put("tueMinutes", effectiveDailyMinutes(Calendar.TUESDAY).coerceIn(0, 1440))
    put("wedMinutes", effectiveDailyMinutes(Calendar.WEDNESDAY).coerceIn(0, 1440))
    put("thuMinutes", effectiveDailyMinutes(Calendar.THURSDAY).coerceIn(0, 1440))
    put("friMinutes", effectiveDailyMinutes(Calendar.FRIDAY).coerceIn(0, 1440))
    put("satMinutes", effectiveDailyMinutes(Calendar.SATURDAY).coerceIn(0, 1440))
    put("sunMinutes", effectiveDailyMinutes(Calendar.SUNDAY).coerceIn(0, 1440))
    if (monWindow.isNotBlank()) put("monWindow", monWindow.trim().take(15))
    if (tueWindow.isNotBlank()) put("tueWindow", tueWindow.trim().take(15))
    if (wedWindow.isNotBlank()) put("wedWindow", wedWindow.trim().take(15))
    if (thuWindow.isNotBlank()) put("thuWindow", thuWindow.trim().take(15))
    if (friWindow.isNotBlank()) put("friWindow", friWindow.trim().take(15))
    if (satWindow.isNotBlank()) put("satWindow", satWindow.trim().take(15))
    if (sunWindow.isNotBlank()) put("sunWindow", sunWindow.trim().take(15))
    put("saturday50", saturday50)
    put("sunday50", sunday50)
    put("saturday100", saturday100)
    put("sunday100", sunday100)
    put("holiday100", holiday100)
  }

  companion object {
    fun defaultSchedulePolicy(): OvertimePolicy = OvertimePolicy(
      useDailySchedule = true,
      weeklyStandardHours = 45,
      monMinutes = 600,
      tueMinutes = 600,
      wedMinutes = 600,
      thuMinutes = 600,
      friMinutes = 300,
      satMinutes = 0,
      sunMinutes = 0,
      monWindow = "08:00-18:00",
      tueWindow = "08:00-18:00",
      wedWindow = "08:00-18:00",
      thuWindow = "08:00-18:00",
      friWindow = "08:00-13:00",
      satWindow = "",
      sunWindow = "",
      saturday50 = true,
      sunday50 = true,
      saturday100 = false,
      sunday100 = false,
      holiday100 = true,
    )
  }
}

fun parseScheduleWindow(window: String): Pair<Int, Int>? {
  val parts = window.trim().split("-")
  if (parts.size != 2) return null
  val start = parseTimeToMinutes(parts[0]) ?: return null
  val end = parseTimeToMinutes(parts[1]) ?: return null
  if (end <= start) return null
  return start to end
}

fun formatScheduleWindow(startHhMm: String, endHhMm: String): String {
  val s = parseTimeToMinutes(startHhMm) ?: return ""
  val e = parseTimeToMinutes(endHhMm) ?: return ""
  if (e <= s) return ""
  return "${startHhMm.trim()}-${endHhMm.trim()}"
}

fun formatShortHoursMinutes(minutes: Int): String {
  val safe = minutes.coerceAtLeast(0)
  val h = safe / 60
  val m = safe % 60
  return if (m == 0) "${h}h" else "${h}h${m.toString().padStart(2, '0')}"
}

fun resolveProfileDisplayName(
  email: String,
  fallbackName: String = "",
  workerProfiles: List<WorkerProfile> = emptyList(),
  projects: List<Project> = emptyList(),
): String {
  val cleanEmail = email.trim().lowercase(Locale.ROOT)
  val fichaName = cleanEmail.takeIf { it.isNotBlank() }?.let { em ->
    workerProfiles
      .firstOrNull { it.normalizedEmail == em }
      ?.displayName
      ?.trim()
      ?.takeIf { it.isNotBlank() && !it.contains("@") }
  }
  if (fichaName != null) return fichaName

  val projectProfileName = cleanEmail.takeIf { it.isNotBlank() }?.let { em ->
    projects
      .asSequence()
      .flatMap { it.memberProfiles.asSequence() }
      .firstOrNull { it.email.equals(em, ignoreCase = true) }
      ?.displayName
      ?.trim()
      ?.takeIf { it.isNotBlank() && !it.contains("@") }
  }
  if (projectProfileName != null) return projectProfileName

  val cleanFallback = fallbackName.trim().takeIf { it.isNotBlank() && !it.contains("@") }
  if (cleanFallback != null) return cleanFallback

  if (cleanEmail.contains("@")) {
    return cleanEmail.substringBefore("@").ifBlank { "Usuario" }
  }
  return cleanEmail.ifBlank { "Usuario" }
}

fun resolveAttendanceApproverDisplay(
  record: AttendanceRecord,
  approvalRequests: List<AttendanceApprovalRequest> = emptyList(),
  workerProfiles: List<WorkerProfile> = emptyList(),
  projects: List<Project> = emptyList(),
): String {
  val directEmail = record.approvedByEmail.trim().lowercase(Locale.ROOT)
  val directName = record.approvedByName.trim()
  if (directEmail.isNotBlank() || directName.isNotBlank()) {
    return resolveProfileDisplayName(
      email = directEmail,
      fallbackName = directName,
      workerProfiles = workerProfiles,
      projects = projects,
    )
  }
  val recTargetEmail = record.normalizedEmail
  val matchedApproval = approvalRequests
    .asSequence()
    .filter { req ->
      req.resolvedStatus == ApprovalStatus.APPROVED &&
        req.projectId == record.projectId &&
        (
          (req.targetRecordId.isNotBlank() && req.targetRecordId.trim() == record.id) ||
            (recTargetEmail.isNotBlank() &&
              req.targetUserEmail.trim().lowercase(Locale.ROOT) == recTargetEmail &&
              req.dateKey == record.dateKey)
          )
    }
    .sortedByDescending { it.resolvedAtMillis }
    .firstOrNull()
  if (matchedApproval != null &&
    (matchedApproval.resolvedByEmail.isNotBlank() || matchedApproval.resolvedByName.isNotBlank())
  ) {
    return resolveProfileDisplayName(
      email = matchedApproval.resolvedByEmail,
      fallbackName = matchedApproval.resolvedByName,
      workerProfiles = workerProfiles,
      projects = projects,
    )
  }
  return "—"
}

data class AttendanceOvertimeBreakdown(
  val normalMinutes: Int = 0,
  val overtime50Minutes: Int = 0,
  val overtime100Minutes: Int = 0,
  val standbyMinutes: Int = 0,
) {
  val totalMinutes: Int
    get() = normalMinutes + overtime50Minutes + overtime100Minutes + standbyMinutes
}

data class PersonMonthlyAttendance(
  val email: String,
  val displayName: String,
  val daysCount: Int,
  val projectDaysCount: Int = daysCount,
  val bodegaDaysCount: Int = 0,
  val casaDaysCount: Int = 0,
  val completedShiftsCount: Int,
  val totalMinutes: Int,
  val normalMinutes: Int = totalMinutes,
  val overtime50Minutes: Int = 0,
  val overtime100Minutes: Int = 0,
  val standbyMinutes: Int = 0,
  val projectNames: List<String>,
  val records: List<AttendanceRecord>,
)

data class MonthlyAttendanceSummary(
  val monthKey: String,
  val totalRecords: Int,
  val uniqueDaysCount: Int,
  val completedShiftsCount: Int,
  val totalMinutes: Int,
  val normalMinutes: Int = totalMinutes,
  val overtime50Minutes: Int = 0,
  val overtime100Minutes: Int = 0,
  val standbyMinutes: Int = 0,
  val byProject: List<ProjectMonthlyAttendance>,
  val byPerson: List<PersonMonthlyAttendance>,
  val overtimeByRecordKey: Map<String, AttendanceOvertimeBreakdown> = emptyMap(),
)

enum class CalendarDayCategory(val label: String) {
  WORK_100("100% Extra"),
  STANDBY("Standby"),
  PROJECT("Proyecto"),
  OFICINA("Oficina"),
  BODEGA("Bodega"),
  VIAJE("Viaje"),
  CURSO("Curso"),
  CONGRESO("Congreso"),
  CASA("Casa"),
  PROJECT_CASA_SPLIT("Proyecto / Casa"),
  FUTURE("Pendiente"),
}

data class CalendarDayEntry(
  val dayOfMonth: Int,
  val dateKey: String,
  val displayDate: String,
  val dayOfWeekMondayFirst: Int, // 1=Lun .. 7=Dom
  val category: CalendarDayCategory,
  val totalMinutes: Int,
  val normalMinutes: Int,
  val overtime50Minutes: Int,
  val overtime100Minutes: Int,
  val standbyMinutes: Int = 0,
  val hasMissingExit: Boolean = false,
  val records: List<AttendanceRecord>,
)

data class WeeklyAttendanceSummary(
  val weekIndex: Int,
  val weekLabel: String,
  val startDateKey: String,
  val endDateKey: String,
  val projectDays: Int,
  val bodegaDays: Int,
  val casaDays: Int,
  val totalMinutes: Int,
  val normalMinutes: Int,
  val overtime50Minutes: Int,
  val overtime100Minutes: Int,
  val standbyMinutes: Int = 0,
)

data class UserMonthlyProfileStats(
  val memberKey: String,
  val displayName: String,
  val monthKey: String,
  val projectDaysCount: Int,
  val bodegaDaysCount: Int,
  val casaDaysCount: Int,
  val extra100DaysCount: Int,
  val completedShiftsCount: Int,
  val projectMinutes: Int = 0,
  val bodegaMinutes: Int = 0,
  val totalMinutes: Int,
  val normalMinutes: Int,
  val overtime50Minutes: Int,
  val overtime100Minutes: Int,
  val standbyMinutes: Int = 0,
  val viajeDaysCount: Int = 0,
  val cursoDaysCount: Int = 0,
  val congresoDaysCount: Int = 0,
  val oficinaDaysCount: Int = 0,
  val standbyDaysCount: Int = 0,
  val weeklyBreakdown: List<WeeklyAttendanceSummary>,
  val calendarDays: List<CalendarDayEntry>,
  val filledRecords: List<AttendanceRecord>,
)

fun normalizeTimeHhMm(raw: String): String {
  val clean = raw.trim()
  if (clean.isEmpty()) return ""
  val parts = clean.split(":")
  if (parts.size != 2 && parts.size != 3) return ""
  val h = parts[0].toIntOrNull() ?: return ""
  val m = parts[1].toIntOrNull() ?: return ""
  if (h !in 0..23 || m !in 0..59) return ""
  return "%02d:%02d".format(Locale.US, h, m)
}

fun parseTimeToMinutes(hhmm: String): Int? {
  val norm = normalizeTimeHhMm(hhmm)
  if (norm.isEmpty()) return null
  val parts = norm.split(":")
  val h = parts[0].toIntOrNull() ?: return null
  val m = parts[1].toIntOrNull() ?: return null
  return h * 60 + m
}

fun calculateShiftMinutes(entryTime: String, exitTime: String, @Suppress("UNUSED_PARAMETER") hasLunch: Boolean = false): Int {
  val start = parseTimeToMinutes(entryTime) ?: return 0
  val end = parseTimeToMinutes(exitTime) ?: return 0
  return (end - start).coerceAtLeast(0)
}

fun formatLunchWindow(lunchTime: String): String {
  val start = parseTimeToMinutes(lunchTime) ?: return ""
  val end = (start + 60) % (24 * 60)
  val startFmt = "%02d:%02d".format(Locale.US, start / 60, start % 60)
  val endFmt = "%02d:%02d".format(Locale.US, end / 60, end % 60)
  return "$startFmt - $endFmt (1h)"
}

fun formatDurationMinutes(totalMinutes: Int): String {
  if (totalMinutes <= 0) return "0h 00m"
  val hours = totalMinutes / 60
  val mins = totalMinutes % 60
  return "${hours}h ${mins.toString().padStart(2, '0')}m"
}

fun formatHoursDecimal(totalMinutes: Int): String {
  val hours = totalMinutes.coerceAtLeast(0) / 60.0
  return String.format(Locale.US, "%.2f h", hours)
}

fun formatCoordinatesLabel(lat: Double?, lon: Double?): String? {
  if (lat == null || lon == null) return null
  return String.format(Locale.US, "Lat %.6f, Lon %.6f", lat, lon)
}

fun formatRecordLocationSummary(record: AttendanceRecord): String {
  val entryCoord = formatCoordinatesLabel(record.entryLat, record.entryLon)
  val exitCoord = formatCoordinatesLabel(record.exitLat, record.exitLon)
  return when {
    entryCoord != null && exitCoord != null && entryCoord == exitCoord -> entryCoord
    entryCoord != null && exitCoord != null -> "Ing: $entryCoord | Sal: $exitCoord"
    entryCoord != null -> "Ing: $entryCoord"
    exitCoord != null -> "Sal: $exitCoord"
    else -> ""
  }
}

fun parseDateKeyCalendar(dateKey: String): Calendar? {
  val parts = dateKey.trim().split("-")
  if (parts.size != 3) return null
  val year = parts[0].toIntOrNull() ?: return null
  val month = parts[1].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
  val day = parts[2].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
  return Calendar.getInstance().apply {
    clear()
    firstDayOfWeek = Calendar.MONDAY
    minimalDaysInFirstWeek = 4
    set(Calendar.YEAR, year)
    set(Calendar.MONTH, month - 1)
    set(Calendar.DAY_OF_MONTH, day)
  }
}

fun currentTodayDateKey(): String =
  java.text.SimpleDateFormat("yyyy-MM-dd", Locale.US).format(java.util.Date())

fun cutoffDayForMonth(monthKey: String, asOfDateKey: String = currentTodayDateKey()): Int {
  val parts = monthKey.split("-")
  val year = parts.getOrNull(0)?.toIntOrNull() ?: return 0
  val month = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..12 } ?: return 0
  val cal = Calendar.getInstance().apply {
    clear()
    set(Calendar.YEAR, year)
    set(Calendar.MONTH, month - 1)
    set(Calendar.DAY_OF_MONTH, 1)
  }
  val maxDayInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
  val asOfMonth = asOfDateKey.take(7)
  return when {
    monthKey < asOfMonth -> maxDayInMonth
    monthKey > asOfMonth -> 0
    else -> {
      val asOfDay = asOfDateKey.substringAfterLast("-").toIntOrNull() ?: maxDayInMonth
      asOfDay.coerceIn(1, maxDayInMonth)
    }
  }
}

fun formatExcelDateDash(displayDate: String, dateKey: String): String {
  val cleanDisplay = displayDate.trim()
  if (cleanDisplay.isNotBlank()) {
    if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(cleanDisplay)) {
      val parts = cleanDisplay.split("-")
      return "${parts[2]}-${parts[1]}-${parts[0]}"
    }
    return cleanDisplay.replace("/", "-")
  }
  val cleanKey = dateKey.trim()
  if (Regex("""^\d{4}-\d{2}-\d{2}$""").matches(cleanKey)) {
    val parts = cleanKey.split("-")
    return "${parts[2]}-${parts[1]}-${parts[0]}"
  }
  return cleanKey.ifBlank { "—" }
}

fun formatExcelTimeNoLeadingZero(raw: String): String {
  val clean = raw.trim()
  if (clean.isBlank() || clean == "—" || clean == "-") return "0:00"
  val match = Regex("""^(\d{1,2}):(\d{2})$""").matchEntire(clean) ?: return clean
  val hour = match.groupValues[1].toIntOrNull() ?: return clean
  val minute = match.groupValues[2]
  return "$hour:$minute"
}

fun resolveDominantDisplacedProject(
  userRecordsInMonth: List<AttendanceRecord>,
  projectsById: Map<String, Project>,
  fallbackUserRecords: List<AttendanceRecord> = emptyList(),
): Project? {
  fun findDominantProject(pool: List<AttendanceRecord>): Project? {
    val proyectoRecs = pool.filter { rec ->
      rec.resolvedWorkType == AttendanceWorkType.PROYECTO &&
        (rec.entryTime.isNotBlank() || rec.exitTime.isNotBlank())
    }
    if (proyectoRecs.isEmpty()) return null
    val grouped = linkedMapOf<String, MutableList<AttendanceRecord>>()
    proyectoRecs.forEach { rec ->
      val matchedProj = projectsById[rec.projectId]
        ?: projectsById.values.firstOrNull {
          !it.deleted && (
            (rec.projectCode.isNotBlank() && it.code.equals(rec.projectCode, ignoreCase = true)) ||
              (rec.projectName.isNotBlank() && it.name.equals(rec.projectName, ignoreCase = true))
            )
        }
      if (matchedProj != null) {
        grouped.getOrPut(matchedProj.id) { mutableListOf() }.add(rec)
      }
    }
    if (grouped.isEmpty()) return null
    val topEntry = grouped.entries.maxWithOrNull(
      compareBy<Map.Entry<String, MutableList<AttendanceRecord>>> { it.value.size }
        .thenBy { entry -> entry.value.maxOfOrNull { it.dateKey } ?: "" }
    ) ?: return null
    return projectsById[topEntry.key]
  }
  val dominant = findDominantProject(userRecordsInMonth) ?: findDominantProject(fallbackUserRecords)
  return dominant?.takeIf { it.displaced && !it.deleted }
}

data class ActiveAttendanceDateWindow(
  val minStartDate: String = "",
  val maxEndDate: String = "",
) {
  fun containsDate(dateKey: String): Boolean {
    val clean = dateKey.trim()
    if (clean.isBlank()) return false
    if (minStartDate.isNotBlank() && clean < minStartDate) return false
    if (maxEndDate.isNotBlank() && clean > maxEndDate) return false
    return true
  }
}

private val ISO_DATE_KEY_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

fun sanitizeIsoDateKey(raw: String): String {
  val clean = raw.trim()
  return if (ISO_DATE_KEY_REGEX.matches(clean)) clean else ""
}

fun formatIsoDateShortDisplay(dateKey: String): String {
  val clean = sanitizeIsoDateKey(dateKey)
  if (clean.isBlank()) return ""
  val parts = clean.split("-")
  return "${parts[2]}/${parts[1]}/${parts[0]}"
}

fun resolveProjectMemberDateWindow(
  project: Project,
  workerProfile: WorkerProfile? = null,
): ActiveAttendanceDateWindow {
  val assignment = workerProfile?.assignmentForProject(project.id)
  val pStart = sanitizeIsoDateKey(project.startDate)
  val aStart = sanitizeIsoDateKey(assignment?.startDate.orEmpty())
  val effStart = listOf(pStart, aStart).filter { it.isNotBlank() }.maxOrNull().orEmpty()

  val pEnd = sanitizeIsoDateKey(project.endDate)
  val aEnd = sanitizeIsoDateKey(assignment?.endDate.orEmpty())
  val cEnd = sanitizeIsoDateKey(workerProfile?.contractEndDate.orEmpty())
  val effEnd = listOf(pEnd, aEnd, cEnd).filter { it.isNotBlank() }.minOrNull().orEmpty()
  return ActiveAttendanceDateWindow(minStartDate = effStart, maxEndDate = effEnd)
}

fun resolveActiveAttendanceDateWindow(
  memberEmailOrKey: String,
  userRecords: List<AttendanceRecord> = emptyList(),
  workerProfile: WorkerProfile? = null,
  projects: List<Project> = emptyList(),
): ActiveAttendanceDateWindow {
  val cleanKey = memberEmailOrKey.trim().lowercase(Locale.ROOT)
  val projectsById = projects.associateBy { it.id }
  val contractEnd = sanitizeIsoDateKey(workerProfile?.contractEndDate.orEmpty())

  val relevantProjects = linkedMapOf<String, Project>()
  workerProfile?.projectAssignments.orEmpty().forEach { assign ->
    projectsById[assign.projectId]?.takeIf { !it.deleted }?.let { relevantProjects[it.id] = it }
  }
  projects.filter { !it.deleted }.forEach { proj ->
    val isMember = cleanKey.isNotBlank() && (
      proj.ownerEmail.equals(cleanKey, ignoreCase = true) ||
        proj.adminEmails.any { it.equals(cleanKey, ignoreCase = true) } ||
        proj.supervisorEmails.any { it.equals(cleanKey, ignoreCase = true) } ||
        proj.bodegueroEmails.any { it.equals(cleanKey, ignoreCase = true) } ||
        proj.editorEmails.any { it.equals(cleanKey, ignoreCase = true) } ||
        proj.memberEmails.any { it.equals(cleanKey, ignoreCase = true) } ||
        proj.crewRoster.any { it.normalizedEmail == cleanKey }
      )
    if (isMember) relevantProjects[proj.id] = proj
  }
  userRecords.forEach { rec ->
    if (rec.projectId.isNotBlank() && !isStandaloneAttendanceProjectId(rec.projectId)) {
      projectsById[rec.projectId]?.takeIf { !it.deleted }?.let { relevantProjects[it.id] = it }
    }
  }

  var minStart = ""
  val starts = relevantProjects.values.map { resolveProjectMemberDateWindow(it, workerProfile).minStartDate }
  if (starts.isNotEmpty() && starts.all { it.isNotBlank() }) {
    minStart = starts.minOrNull().orEmpty()
  } else {
    val explicitAssignStarts = workerProfile?.projectAssignments.orEmpty()
      .map { sanitizeIsoDateKey(it.startDate) }
      .filter { it.isNotBlank() }
    if (relevantProjects.isEmpty() && explicitAssignStarts.isNotEmpty()) {
      minStart = explicitAssignStarts.minOrNull().orEmpty()
    }
  }

  var projectMaxEnd = ""
  if (relevantProjects.isNotEmpty()) {
    val ends = relevantProjects.values.map { proj ->
      val assignEnd = sanitizeIsoDateKey(workerProfile?.assignmentForProject(proj.id)?.endDate.orEmpty())
      val projEnd = sanitizeIsoDateKey(proj.endDate)
      listOf(assignEnd, projEnd).filter { it.isNotBlank() }.minOrNull().orEmpty()
    }
    if (ends.all { it.isNotBlank() }) {
      projectMaxEnd = ends.maxOrNull().orEmpty()
    }
  } else {
    val explicitAssignEnds = workerProfile?.projectAssignments.orEmpty()
      .map { sanitizeIsoDateKey(it.endDate) }
    if (explicitAssignEnds.isNotEmpty() && explicitAssignEnds.all { it.isNotBlank() }) {
      projectMaxEnd = explicitAssignEnds.maxOrNull().orEmpty()
    }
  }

  val finalEnd = listOf(contractEnd, projectMaxEnd).filter { it.isNotBlank() }.minOrNull().orEmpty()
  return ActiveAttendanceDateWindow(minStartDate = minStart, maxEndDate = finalEnd)
}

fun buildMonthRecordsWithAutoCasa(
  monthKey: String,
  userRecordsInMonth: List<AttendanceRecord>,
  memberEmailOrKey: String,
  memberDisplayName: String,
  asOfDateKey: String = currentTodayDateKey(),
  displacedProject: Project? = null,
  workerProfile: WorkerProfile? = null,
  projects: List<Project> = emptyList(),
  allUserRecords: List<AttendanceRecord> = userRecordsInMonth,
): List<AttendanceRecord> {
  val parts = monthKey.split("-")
  val year = parts.getOrNull(0)?.toIntOrNull() ?: return userRecordsInMonth
  val month = parts.getOrNull(1)?.toIntOrNull()?.takeIf { it in 1..12 } ?: return userRecordsInMonth
  val cutoffDay = cutoffDayForMonth(monthKey, asOfDateKey)
  val byDate = userRecordsInMonth.groupBy { it.dateKey }
  val globalWindow = resolveActiveAttendanceDateWindow(
    memberEmailOrKey = memberEmailOrKey,
    userRecords = allUserRecords,
    workerProfile = workerProfile,
    projects = projects,
  )
  val displacedWindow = displacedProject?.takeIf { !it.deleted }?.let {
    resolveProjectMemberDateWindow(it, workerProfile)
  }
  val result = mutableListOf<AttendanceRecord>()

  for (day in 1..cutoffDay) {
    val dateKey = "%04d-%02d-%02d".format(Locale.US, year, month, day)
    val displayDate = "%02d/%02d/%04d".format(Locale.US, day, month, year)
    val existing = byDate[dateKey].orEmpty()
    val hasActiveMark = existing.any { rec ->
      rec.resolvedWorkType == AttendanceWorkType.CASA ||
        rec.entryTime.isNotBlank() ||
        rec.exitTime.isNotBlank()
    }
    if (hasActiveMark) {
      result.addAll(existing)
    } else if (!globalWindow.containsDate(dateKey)) {
      // Outside project/contract active window -> do not synthesize auto-Casa or auto-Displaced
      continue
    } else if (displacedProject != null && !displacedProject.deleted &&
      (displacedWindow == null || displacedWindow.containsDate(dateKey))
    ) {
      result.add(
        AttendanceRecord(
          id = "auto_desplazado_${memberEmailOrKey}_$dateKey",
          userId = attendanceMemberKeyId(memberEmailOrKey),
          userEmail = memberEmailOrKey,
          userName = memberDisplayName,
          markedByEmail = "sistema",
          markedByName = "Automático (sin ingreso)",
          projectId = displacedProject.id,
          projectName = displacedProject.name.ifBlank { "Proyecto desplazado" },
          projectCode = displacedProject.code.trim(),
          workType = AttendanceWorkType.PROYECTO.name,
          modality = AttendanceModality.NORMAL.name,
          dateKey = dateKey,
          displayDate = displayDate,
          monthKey = monthKey,
          entryTime = "",
          lunchTime = "",
          exitTime = "",
          holiday = false,
          note = "Sin registro de ingreso (Desplazado)",
        )
      )
    } else {
      result.add(
        AttendanceRecord(
          id = "auto_casa_${memberEmailOrKey}_$dateKey",
          userId = attendanceMemberKeyId(memberEmailOrKey),
          userEmail = memberEmailOrKey,
          userName = memberDisplayName,
          markedByEmail = "sistema",
          markedByName = "Automático (sin ingreso)",
          projectId = "",
          projectName = "En casa",
          projectCode = AttendanceWorkType.CASA.fixedCode,
          workType = AttendanceWorkType.CASA.name,
          modality = AttendanceModality.NORMAL.name,
          dateKey = dateKey,
          displayDate = displayDate,
          monthKey = monthKey,
          entryTime = "",
          lunchTime = "",
          exitTime = "",
          holiday = false,
          note = "Sin registro de ingreso",
        )
      )
    }
  }
  return result
}

private fun isoWeekKeyForDate(dateKey: String): String {
  val cal = parseDateKeyCalendar(dateKey) ?: return dateKey
  val dow = cal.get(Calendar.DAY_OF_WEEK)
  val daysFromMonday = (dow - Calendar.MONDAY + 7) % 7
  val mondayCal = (cal.clone() as Calendar).apply {
    add(Calendar.DAY_OF_MONTH, -daysFromMonday)
  }
  val y = mondayCal.get(Calendar.YEAR)
  val m = mondayCal.get(Calendar.MONTH) + 1
  val d = mondayCal.get(Calendar.DAY_OF_MONTH)
  return "%04d-%02d-%02d".format(Locale.US, y, m, d)
}

fun isRecord100PercentDay(record: AttendanceRecord, policy: OvertimePolicy): Boolean {
  if (record.resolvedWorkType == AttendanceWorkType.CASA) return false
  if (record.holiday && policy.holiday100) return true
  val cal = parseDateKeyCalendar(record.dateKey) ?: return false
  return when (cal.get(Calendar.DAY_OF_WEEK)) {
    Calendar.SATURDAY -> policy.saturday100
    Calendar.SUNDAY -> policy.sunday100
    else -> false
  }
}

fun isRecordFull50PercentDay(record: AttendanceRecord, policy: OvertimePolicy): Boolean {
  if (record.resolvedWorkType == AttendanceWorkType.CASA) return false
  if (isRecord100PercentDay(record, policy)) return false
  val cal = parseDateKeyCalendar(record.dateKey) ?: return false
  return when (cal.get(Calendar.DAY_OF_WEEK)) {
    Calendar.SATURDAY -> policy.saturday50
    Calendar.SUNDAY -> policy.sunday50
    else -> false
  }
}

fun dayRateLabelForRecord(record: AttendanceRecord, policy: OvertimePolicy): String? {
  if (record.resolvedWorkType == AttendanceWorkType.CASA) return "En casa"
  if (record.holiday && policy.holiday100) return "Feriado · 100%"
  val cal = parseDateKeyCalendar(record.dateKey) ?: return null
  return when (cal.get(Calendar.DAY_OF_WEEK)) {
    Calendar.SATURDAY -> when {
      policy.saturday100 -> "Sábado · 100%"
      policy.saturday50 -> "Sábado · 50%"
      else -> null
    }
    Calendar.SUNDAY -> when {
      policy.sunday100 -> "Domingo · 100%"
      policy.sunday50 -> "Domingo · 50%"
      else -> null
    }
    else -> null
  }
}

fun excelDayTypeLabel(record: AttendanceRecord): String {
  if (record.resolvedWorkType == AttendanceWorkType.CASA) return "Casa"
  val cal = parseDateKeyCalendar(record.dateKey) ?: return "Normal"
  return when (cal.get(Calendar.DAY_OF_WEEK)) {
    Calendar.SATURDAY -> "Sábado"
    Calendar.SUNDAY -> "Domingo"
    else -> "Normal"
  }
}

fun computeRecordOvertimeMap(
  allRecords: List<AttendanceRecord>,
  policy: OvertimePolicy = OvertimePolicy.defaultSchedulePolicy(),
  policyByProject: Map<String, OvertimePolicy> = emptyMap(),
  workerProfiles: List<WorkerProfile> = emptyList(),
): Map<String, AttendanceOvertimeBreakdown> {
  val result = HashMap<String, AttendanceOvertimeBreakdown>(allRecords.size)
  val byPerson = allRecords
    .filter { it.durationMinutes > 0 && it.resolvedWorkType != AttendanceWorkType.CASA }
    .groupBy { rec ->
      resolveCanonicalPersonKey(
        userId = rec.userId,
        email = rec.normalizedEmail,
        userCode = rec.userCode,
        workerProfiles = workerProfiles,
      )
    }

  byPerson.values.forEach { personRecords ->
    val remainingDailyByDate = HashMap<String, Int>()
    val remainingWeeklyByWeek = HashMap<String, Int>()
    val ordered = personRecords.sortedWith(
      compareBy<AttendanceRecord> { it.dateKey }.thenBy { it.entryTime }.thenBy { it.projectId }
    )
    ordered.forEach { rec ->
      val recPolicy = policyByProject[policyProjectKeyForRecord(rec)]
        ?: policyByProject[rec.projectId]
        ?: policy
      val mins = rec.durationMinutes
      val breakdown = when {
        rec.resolvedModality == AttendanceModality.STANDBY && rec.resolvedWorkType == AttendanceWorkType.PROYECTO -> AttendanceOvertimeBreakdown(
          normalMinutes = 0,
          overtime50Minutes = 0,
          overtime100Minutes = 0,
          standbyMinutes = mins,
        )
        isRecord100PercentDay(rec, recPolicy) -> AttendanceOvertimeBreakdown(
          normalMinutes = 0,
          overtime50Minutes = 0,
          overtime100Minutes = mins,
        )
        isRecordFull50PercentDay(rec, recPolicy) -> AttendanceOvertimeBreakdown(
          normalMinutes = 0,
          overtime50Minutes = mins,
          overtime100Minutes = 0,
        )
        recPolicy.useDailySchedule -> {
          val dow = parseDateKeyCalendar(rec.dateKey)?.get(Calendar.DAY_OF_WEEK)
          val window = dow?.let { recPolicy.parseWindowForDayOfWeek(it) }
          val entryMin = parseTimeToMinutes(rec.entryTime)
          val exitMin = parseTimeToMinutes(rec.exitTime)
          val remaining = remainingDailyByDate.getOrPut(rec.dateKey) {
            if (dow != null) recPolicy.effectiveDailyMinutes(dow).coerceIn(0, 24 * 60) else 0
          }
          var preShiftGrace = 0
          val eligibleInsideSchedule = if (window != null && entryMin != null && exitMin != null && exitMin > entryMin) {
            preShiftGrace = if (entryMin < window.first && (window.first - entryMin) <= PRE_SHIFT_GRACE_MINUTES) {
              window.first - entryMin
            } else {
              0
            }
            val effectiveStart = window.first - preShiftGrace
            val rawInside = (minOf(exitMin, window.second) - maxOf(entryMin, effectiveStart)).coerceAtLeast(0)
            minOf(mins, rawInside)
          } else {
            mins
          }
          val dayAllowance = (remaining + preShiftGrace).coerceIn(0, 24 * 60)
          val normal = minOf(eligibleInsideSchedule, dayAllowance)
          val extra50 = (mins - normal).coerceAtLeast(0)
          val extraFromGrace = (normal - remaining).coerceAtLeast(0)
          remainingDailyByDate[rec.dateKey] = (remaining - (normal - extraFromGrace)).coerceAtLeast(0)
          AttendanceOvertimeBreakdown(
            normalMinutes = normal,
            overtime50Minutes = extra50,
            overtime100Minutes = 0,
          )
        }
        else -> {
          val weekKey = isoWeekKeyForDate(rec.dateKey)
          val remaining = remainingWeeklyByWeek.getOrPut(weekKey) {
            recPolicy.weeklyStandardHours.coerceIn(1, 80) * 60
          }
          val normal = minOf(mins, remaining)
          val extra50 = (mins - normal).coerceAtLeast(0)
          remainingWeeklyByWeek[weekKey] = (remaining - normal).coerceAtLeast(0)
          AttendanceOvertimeBreakdown(
            normalMinutes = normal,
            overtime50Minutes = extra50,
            overtime100Minutes = 0,
          )
        }
      }
      result[rec.uniqueRecordKey] = breakdown
    }
  }
  return result
}

fun computeMonthlyAttendanceSummary(
  records: List<AttendanceRecord>,
  monthKey: String,
  filterUserId: String? = null,
  filterUserEmail: String? = null,
  overtimePolicy: OvertimePolicy = OvertimePolicy.defaultSchedulePolicy(),
  policyByProject: Map<String, OvertimePolicy> = emptyMap(),
  asOfDateKey: String = currentTodayDateKey(),
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  workerProfiles: List<WorkerProfile> = emptyList(),
  filterUserCode: String? = null,
): MonthlyAttendanceSummary {
  val overtimeMap = computeRecordOvertimeMap(records, overtimePolicy, policyByProject, workerProfiles)
  val filterActive = filterUserId != null || !filterUserEmail.isNullOrBlank() || !filterUserCode.isNullOrBlank()
  val scoped = records.filter { rec ->
    rec.monthKey == monthKey &&
      (!filterActive || rec.belongsToUser(filterUserId.orEmpty(), filterUserEmail.orEmpty(), filterUserCode.orEmpty(), workerProfiles)) &&
      (rec.entryTime.isNotBlank() || rec.exitTime.isNotBlank() || rec.resolvedWorkType == AttendanceWorkType.CASA)
  }
  val workedScoped = scoped.filter {
    it.resolvedWorkType != AttendanceWorkType.CASA && (it.entryTime.isNotBlank() || it.exitTime.isNotBlank())
  }
  val uniqueDays = workedScoped.map { it.dateKey }.distinct().size
  val completedShifts = workedScoped.count { it.entryTime.isNotBlank() && it.exitTime.isNotBlank() }
  val totalMinutes = workedScoped.sumOf { it.durationMinutes }
  val normalMinutes = workedScoped.sumOf { overtimeMap[it.uniqueRecordKey]?.normalMinutes ?: it.durationMinutes }
  val overtime50Minutes = workedScoped.sumOf { overtimeMap[it.uniqueRecordKey]?.overtime50Minutes ?: 0 }
  val overtime100Minutes = workedScoped.sumOf { overtimeMap[it.uniqueRecordKey]?.overtime100Minutes ?: 0 }
  val standbyMinutes = workedScoped.sumOf { overtimeMap[it.uniqueRecordKey]?.standbyMinutes ?: 0 }
  val cutoffDay = cutoffDayForMonth(monthKey, asOfDateKey)

  val byProject = workedScoped
    .groupBy { rec ->
      val wt = rec.resolvedWorkType
      when {
        wt == AttendanceWorkType.CUSTOM -> "__CUSTOM__${rec.customActivityId.ifBlank { rec.projectName }}"
        wt.isFixedActivity -> "__FIXED__${wt.name}"
        else -> rec.projectId
      }
    }
    .map { (groupKey, group) ->
      val first = group.firstOrNull()
      val wt = first?.resolvedWorkType ?: AttendanceWorkType.PROYECTO
      val displayTitle = when {
        wt == AttendanceWorkType.CUSTOM -> {
          val c = first?.resolvedCode(codeCatalog = codeCatalog).orEmpty()
          val n = first?.resolvedPlaceName(codeCatalog = codeCatalog).orEmpty().ifBlank { "Personalizada" }
          if (c.isNotBlank()) "$c · $n" else n
        }
        wt.isFixedActivity -> codeCatalog.pillLabelFor(wt)
        else -> {
          val codePrefix = first?.projectCode?.trim()?.takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
          "$codePrefix${first?.projectName?.ifBlank { "Proyecto" } ?: "Proyecto"}"
        }
      }
      ProjectMonthlyAttendance(
        projectId = groupKey,
        projectName = displayTitle,
        daysCount = group.map { it.dateKey }.distinct().size,
        shiftsCount = group.size,
        totalMinutes = group.sumOf { it.durationMinutes },
      )
    }
    .sortedByDescending { it.daysCount }

  val byPerson = scoped
    .groupBy { rec ->
      resolveCanonicalPersonKey(
        userId = rec.userId,
        email = rec.normalizedEmail,
        userCode = rec.userCode,
        workerProfiles = workerProfiles,
      )
    }
    .map { (key, group) ->
      val bestName = group.firstNotNullOfOrNull { it.userName.takeIf { n -> n.isNotBlank() } }
        ?: key.substringBefore("@")
      val workedGroup = group.filter {
        it.resolvedWorkType != AttendanceWorkType.CASA && (it.entryTime.isNotBlank() || it.exitTime.isNotBlank())
      }
      val projectDates = workedGroup
        .filter { it.resolvedWorkType == AttendanceWorkType.PROYECTO }
        .map { it.dateKey }
        .toSet()
      val bodegaDates = workedGroup
        .filter { it.resolvedWorkType == AttendanceWorkType.BODEGA }
        .map { it.dateKey }
        .toSet()
      val workedDates = workedGroup.map { it.dateKey }.toSet()
      val casaDays = if (cutoffDay > 0) (cutoffDay - workedDates.size).coerceAtLeast(0) else 0
      PersonMonthlyAttendance(
        email = key,
        displayName = bestName,
        daysCount = workedDates.size,
        projectDaysCount = projectDates.size,
        bodegaDaysCount = bodegaDates.size,
        casaDaysCount = casaDays,
        completedShiftsCount = workedGroup.count { it.entryTime.isNotBlank() && it.exitTime.isNotBlank() },
        totalMinutes = workedGroup.sumOf { it.durationMinutes },
        normalMinutes = workedGroup.sumOf { overtimeMap[it.uniqueRecordKey]?.normalMinutes ?: it.durationMinutes },
        overtime50Minutes = workedGroup.sumOf { overtimeMap[it.uniqueRecordKey]?.overtime50Minutes ?: 0 },
        overtime100Minutes = workedGroup.sumOf { overtimeMap[it.uniqueRecordKey]?.overtime100Minutes ?: 0 },
        standbyMinutes = workedGroup.sumOf { overtimeMap[it.uniqueRecordKey]?.standbyMinutes ?: 0 },
        projectNames = workedGroup.map { rec ->
          val wt = rec.resolvedWorkType
          when {
            wt == AttendanceWorkType.CUSTOM -> {
              val c = rec.resolvedCode(codeCatalog = codeCatalog)
              val n = rec.resolvedPlaceName(codeCatalog = codeCatalog)
              if (c.isNotBlank()) "$c · $n" else n
            }
            wt.isFixedActivity -> codeCatalog.pillLabelFor(wt)
            else -> rec.projectName
          }
        }.distinct(),
        records = group.sortedByDescending { it.dateKey },
      )
    }
    .sortedWith(compareByDescending<PersonMonthlyAttendance> { it.totalMinutes }.thenByDescending { it.daysCount })

  return MonthlyAttendanceSummary(
    monthKey = monthKey,
    totalRecords = workedScoped.size,
    uniqueDaysCount = uniqueDays,
    completedShiftsCount = completedShifts,
    totalMinutes = totalMinutes,
    normalMinutes = normalMinutes,
    overtime50Minutes = overtime50Minutes,
    overtime100Minutes = overtime100Minutes,
    standbyMinutes = standbyMinutes,
    byProject = byProject,
    byPerson = byPerson,
    overtimeByRecordKey = overtimeMap,
  )
}

enum class AttendanceDetailGroupKind {
  PROJECT,
  CORPORATE,
  BODEGUERO,
  UNASSIGNED,
}

data class AttendanceMemberDetailGroup(
  val id: String,
  val title: String,
  val kind: AttendanceDetailGroupKind,
  val projectId: String = "",
  val members: List<PersonMonthlyAttendance>,
  val totalMinutes: Int,
)

fun filterMyAndMarkedAttendanceRecords(
  records: List<AttendanceRecord>,
  monthKey: String,
  currentUserId: String,
  currentUserEmail: String,
  workerProfiles: List<WorkerProfile> = emptyList(),
  currentUserCode: String = "",
): List<AttendanceRecord> {
  val cleanEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
  val cleanCode = normalizeUserCode(currentUserCode).ifBlank {
    workerProfiles.firstOrNull { cleanEmail.isNotBlank() && it.normalizedEmail == cleanEmail }
      ?.let { normalizeUserCode(it.userCode) }
      .orEmpty()
  }
  return records
    .filter { rec ->
      rec.monthKey == monthKey &&
        (rec.entryTime.isNotBlank() || rec.exitTime.isNotBlank() || rec.resolvedWorkType == AttendanceWorkType.CASA) &&
        (rec.belongsToUser(currentUserId, cleanEmail, cleanCode, workerProfiles) ||
          (cleanEmail.isNotBlank() && rec.markedByEmail.equals(cleanEmail, ignoreCase = true)))
    }
    .sortedWith(
      compareByDescending<AttendanceRecord> { it.dateKey }
        .thenByDescending { it.belongsToUser(currentUserId, cleanEmail, cleanCode, workerProfiles) }
        .thenBy { it.userName.ifBlank { it.normalizedEmail }.lowercase(Locale.ROOT) }
        .thenByDescending { it.entryTime }
    )
}

private fun resolveEffectiveAdminTierForEmail(
  emailLower: String,
  activeProjects: List<Project>,
  workerProfiles: List<WorkerProfile>,
): AdminTier? {
  val clean = emailLower.trim().lowercase(Locale.ROOT)
  if (clean.isBlank()) return null
  val fichaTier = workerProfiles
    .firstOrNull { it.normalizedEmail == clean }
    ?.takeIf { it.resolvedRole.isAdminRole }
    ?.resolvedAdminTier
  val adminProjects = activeProjects.filter { !it.deleted && it.roleForEmail(clean).isAdminRole }
  if (adminProjects.isEmpty()) return fichaTier
  val explicitTiers = adminProjects.mapNotNull { proj ->
    proj.adminTiers.entries
      .firstOrNull { it.key.equals(clean, ignoreCase = true) }
      ?.value
      ?.let { AdminTier.fromRaw(it) }
  }
  if (explicitTiers.isNotEmpty()) {
    return explicitTiers.maxBy { it.priorityRank }
  }
  if (fichaTier != null) return fichaTier
  val isOwnerAnywhere = adminProjects.any { it.ownerEmail.equals(clean, ignoreCase = true) }
  return if (isOwnerAnywhere) AdminTier.PLATINUM else AdminTier.NORMAL
}

fun buildAttendanceMemberDetailGroups(
  activeProjects: List<Project>,
  workerProfiles: List<WorkerProfile>,
  teamSummary: MonthlyAttendanceSummary,
  monthKey: String,
  asOfDateKey: String = currentTodayDateKey(),
): List<AttendanceMemberDetailGroup> {
  val liveProjects = activeProjects.filter { !it.deleted }
  val personByKey = teamSummary.byPerson.associateBy { it.email.trim().lowercase(Locale.ROOT) }
  val fichasByEmail = workerProfiles
    .filter { it.normalizedEmail.isNotBlank() }
    .associateBy { it.normalizedEmail }
  val cutoffDay = cutoffDayForMonth(monthKey, asOfDateKey)

  fun emptyPersonForKey(key: String, defaultProjectNames: List<String>): PersonMonthlyAttendance {
    val resolvedName = resolveProfileDisplayName(
      email = key,
      workerProfiles = workerProfiles,
      projects = liveProjects,
    )
    val ficha = fichasByEmail[key]
    val dateWindow = resolveActiveAttendanceDateWindow(
      memberEmailOrKey = key,
      workerProfile = ficha,
      projects = liveProjects,
    )
    val parts = monthKey.split("-")
    val year = parts.getOrNull(0)?.toIntOrNull() ?: 2026
    val month = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 12) ?: 1
    var autoCasaDays = 0
    for (d in 1..cutoffDay) {
      val dk = "%04d-%02d-%02d".format(Locale.US, year, month, d)
      if (dateWindow.containsDate(dk)) autoCasaDays++
    }
    return PersonMonthlyAttendance(
      email = key,
      displayName = resolvedName,
      daysCount = 0,
      projectDaysCount = 0,
      bodegaDaysCount = 0,
      casaDaysCount = autoCasaDays,
      completedShiftsCount = 0,
      totalMinutes = 0,
      normalMinutes = 0,
      overtime50Minutes = 0,
      overtime100Minutes = 0,
      standbyMinutes = 0,
      projectNames = defaultProjectNames,
      records = emptyList(),
    )
  }

  fun resolvePersonEntry(key: String, defaultProjectNames: List<String>): PersonMonthlyAttendance {
    val cleanKey = key.trim().lowercase(Locale.ROOT)
    val existing = personByKey[cleanKey] ?: return emptyPersonForKey(cleanKey, defaultProjectNames)
    val enrichedName = resolveProfileDisplayName(
      email = cleanKey,
      fallbackName = existing.displayName,
      workerProfiles = workerProfiles,
      projects = liveProjects,
    )
    val ficha = fichasByEmail[cleanKey]
    val dateWindow = resolveActiveAttendanceDateWindow(
      memberEmailOrKey = cleanKey,
      userRecords = existing.records,
      workerProfile = ficha,
      projects = liveProjects,
    )
    val parts = monthKey.split("-")
    val year = parts.getOrNull(0)?.toIntOrNull() ?: 2026
    val month = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 12) ?: 1
    val workedDateKeys = existing.records
      .filter { it.resolvedWorkType != AttendanceWorkType.CASA && (it.entryTime.isNotBlank() || it.exitTime.isNotBlank()) }
      .map { it.dateKey }
      .toSet()
    var activeAutoCasa = 0
    for (d in 1..cutoffDay) {
      val dk = "%04d-%02d-%02d".format(Locale.US, year, month, d)
      if (dk !in workedDateKeys && dateWindow.containsDate(dk)) {
        activeAutoCasa++
      }
    }
    return existing.copy(
      displayName = enrichedName,
      casaDaysCount = activeAutoCasa,
    )
  }

  // Only emails with a created ficha (workerProfiles) may appear in attendance detail groups; never orphan emails.
  val allKnownEmails = fichasByEmail.keys

  val corporateKeys = allKnownEmails.filter { email ->
    resolveEffectiveAdminTierForEmail(email, liveProjects, workerProfiles) == AdminTier.CORPORATE
  }.toSet()

  val bodegueroKeys = allKnownEmails.filter { email ->
    if (email in corporateKeys) return@filter false
    val fichaRole = fichasByEmail[email]?.resolvedRole
    if (fichaRole == CollaboratorRole.BODEGUERO) return@filter true
    if (fichaRole != null && (fichaRole.isAdminRole || fichaRole.isSupervisorRole)) return@filter false
    val isBodegueroOnProject = liveProjects.any { it.isBodeguero(email) }
    val isHigherOnProject = liveProjects.any {
      it.roleForEmail(email).isAdminRole || it.isSupervisor(email)
    }
    isBodegueroOnProject && !isHigherOnProject
  }.toSet()

  val placedKeys = mutableSetOf<String>()
  val groups = mutableListOf<AttendanceMemberDetailGroup>()

  liveProjects.forEach { proj ->
    val memberKeys = linkedSetOf<String>()
    val candidateEmails = linkedSetOf<String>().apply {
      if (proj.ownerEmail.isNotBlank()) add(proj.ownerEmail.trim().lowercase(Locale.ROOT))
      proj.adminEmails.forEach { add(it.trim().lowercase(Locale.ROOT)) }
      proj.supervisorEmails.forEach { add(it.trim().lowercase(Locale.ROOT)) }
      proj.editorEmails.forEach { add(it.trim().lowercase(Locale.ROOT)) }
      proj.memberEmails.forEach { add(it.trim().lowercase(Locale.ROOT)) }
      proj.memberProfiles.forEach { if (it.email.isNotBlank()) add(it.email.trim().lowercase(Locale.ROOT)) }
    }.filter { it.isNotBlank() && it in fichasByEmail }

    candidateEmails.forEach { em ->
      if (em in corporateKeys || em in bodegueroKeys) return@forEach
      val roleInProj = proj.roleForEmail(em)
      val profileRole = proj.memberProfiles
        .firstOrNull { it.email.equals(em, ignoreCase = true) }
        ?.resolvedRole
      val fichaRole = fichasByEmail[em]?.resolvedRole
      val isGuestOnly = roleInProj == CollaboratorRole.VIEWER &&
        (profileRole == null || profileRole == CollaboratorRole.VIEWER) &&
        (fichaRole == null || fichaRole == CollaboratorRole.VIEWER)
      if (!isGuestOnly) {
        memberKeys.add(em)
      }
    }

    // Also include crew members with attendance records on this project during monthKey (emails must have a ficha)
    personByKey.values.forEach { person ->
      val em = person.email.trim().lowercase(Locale.ROOT)
      if (em in corporateKeys || em in bodegueroKeys) return@forEach
      if (em.contains("@") && em !in fichasByEmail) return@forEach
      val hasRecordInProj = person.records.any { it.projectId == proj.id }
      if (!hasRecordInProj) return@forEach
      val isExplicitGuest = em.contains("@") &&
        proj.memberEmails.any { it.equals(em, ignoreCase = true) } &&
        proj.roleForEmail(em) == CollaboratorRole.VIEWER &&
        (fichasByEmail[em]?.resolvedRole ?: CollaboratorRole.VIEWER) == CollaboratorRole.VIEWER
      if (!isExplicitGuest) {
        memberKeys.add(em)
      }
    }

    val members = memberKeys
      .map { key ->
        placedKeys.add(key)
        resolvePersonEntry(key, listOf(proj.name))
      }
      .sortedWith(
        compareByDescending<PersonMonthlyAttendance> { it.totalMinutes }
          .thenByDescending { it.daysCount }
          .thenBy { it.displayName.lowercase(Locale.ROOT) }
      )

    val titlePrefix = proj.code.trim().takeIf { it.isNotBlank() }?.let { "$it · " }.orEmpty()
    groups.add(
      AttendanceMemberDetailGroup(
        id = "proj_${proj.id}",
        title = "$titlePrefix${proj.name}",
        kind = AttendanceDetailGroupKind.PROJECT,
        projectId = proj.id,
        members = members,
        totalMinutes = members.sumOf { it.totalMinutes },
      )
    )
  }

  if (corporateKeys.isNotEmpty()) {
    val corpMembers = corporateKeys
      .map { key ->
        placedKeys.add(key)
        resolvePersonEntry(key, emptyList())
      }
      .sortedWith(
        compareByDescending<PersonMonthlyAttendance> { it.totalMinutes }
          .thenByDescending { it.daysCount }
          .thenBy { it.displayName.lowercase(Locale.ROOT) }
      )
    groups.add(
      AttendanceMemberDetailGroup(
        id = "role_corporate",
        title = "Corporativo",
        kind = AttendanceDetailGroupKind.CORPORATE,
        members = corpMembers,
        totalMinutes = corpMembers.sumOf { it.totalMinutes },
      )
    )
  }

  if (bodegueroKeys.isNotEmpty()) {
    val bodMembers = bodegueroKeys
      .map { key ->
        placedKeys.add(key)
        resolvePersonEntry(key, emptyList())
      }
      .sortedWith(
        compareByDescending<PersonMonthlyAttendance> { it.totalMinutes }
          .thenByDescending { it.daysCount }
          .thenBy { it.displayName.lowercase(Locale.ROOT) }
      )
    groups.add(
      AttendanceMemberDetailGroup(
        id = "role_bodeguero",
        title = "Bodeguero",
        kind = AttendanceDetailGroupKind.BODEGUERO,
        members = bodMembers,
        totalMinutes = bodMembers.sumOf { it.totalMinutes },
      )
    )
  }

  val unassigned = personByKey.entries
    .filter { (key, _) -> key !in placedKeys && (!key.contains("@") || key in fichasByEmail) }
    .map { (key, _) -> resolvePersonEntry(key, emptyList()) }
    .sortedWith(
      compareByDescending<PersonMonthlyAttendance> { it.totalMinutes }
        .thenBy { it.displayName.lowercase(Locale.ROOT) }
    )
  if (unassigned.isNotEmpty()) {
    groups.add(
      AttendanceMemberDetailGroup(
        id = "unassigned",
        title = "Sin proyecto asignado",
        kind = AttendanceDetailGroupKind.UNASSIGNED,
        members = unassigned,
        totalMinutes = unassigned.sumOf { it.totalMinutes },
      )
    )
  }

  return groups
}

fun computeUserMonthlyProfileStats(
  allRecords: List<AttendanceRecord>,
  monthKey: String,
  targetUserId: String = "",
  targetUserEmail: String,
  targetDisplayName: String,
  defaultPolicy: OvertimePolicy = OvertimePolicy.defaultSchedulePolicy(),
  policyByProject: Map<String, OvertimePolicy> = emptyMap(),
  asOfDateKey: String = currentTodayDateKey(),
  projects: List<Project> = emptyList(),
  workerProfiles: List<WorkerProfile> = emptyList(),
  targetUserCode: String = "",
): UserMonthlyProfileStats {
  val overtimeMap = computeRecordOvertimeMap(allRecords, defaultPolicy, policyByProject, workerProfiles)
  val cleanEmail = targetUserEmail.trim().lowercase(Locale.ROOT)
  val workerProfile = resolveWorkerProfileForIdentity(
    workerProfiles = workerProfiles,
    email = cleanEmail,
    userCode = targetUserCode,
    uid = targetUserId,
  )
  val cleanCode = normalizeUserCode(targetUserCode).ifBlank { workerProfile?.normalizedUserCode.orEmpty() }
  val userAllRecords = allRecords.filter { rec ->
    rec.belongsToUser(targetUserId, cleanEmail, cleanCode, workerProfiles) &&
      (rec.entryTime.isNotBlank() || rec.exitTime.isNotBlank() || rec.resolvedWorkType == AttendanceWorkType.CASA)
  }
  val userMonthRecords = userAllRecords.filter { rec -> rec.monthKey == monthKey }
  val projectsById = projects.associateBy { it.id }
  val displacedProject = resolveDominantDisplacedProject(
    userRecordsInMonth = userMonthRecords,
    projectsById = projectsById,
    fallbackUserRecords = userAllRecords,
  )
  val resolvedName = targetDisplayName.ifBlank {
    userMonthRecords.firstNotNullOfOrNull { it.userName.takeIf { n -> n.isNotBlank() } }
      ?: cleanEmail.substringBefore("@").ifBlank { "Usuario" }
  }
  val filledRecords = buildMonthRecordsWithAutoCasa(
    monthKey = monthKey,
    userRecordsInMonth = userMonthRecords,
    memberEmailOrKey = cleanEmail.ifBlank { targetUserId },
    memberDisplayName = resolvedName,
    asOfDateKey = asOfDateKey,
    displacedProject = displacedProject,
    workerProfile = workerProfile,
    projects = projects,
    allUserRecords = userAllRecords,
  )

  val parts = monthKey.split("-")
  val year = parts.getOrNull(0)?.toIntOrNull() ?: 2026
  val month = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 12) ?: 1
  val firstCal = Calendar.getInstance().apply {
    clear()
    firstDayOfWeek = Calendar.MONDAY
    set(Calendar.YEAR, year)
    set(Calendar.MONTH, month - 1)
    set(Calendar.DAY_OF_MONTH, 1)
  }
  val maxDays = firstCal.getActualMaximum(Calendar.DAY_OF_MONTH)
  val cutoffDay = cutoffDayForMonth(monthKey, asOfDateKey)
  val byDate = userMonthRecords.groupBy { it.dateKey }
  val filledByDate = filledRecords.groupBy { it.dateKey }
  val globalWindow = resolveActiveAttendanceDateWindow(
    memberEmailOrKey = cleanEmail.ifBlank { targetUserId },
    userRecords = userAllRecords,
    workerProfile = workerProfile,
    projects = projects,
  )
  val displacedWindow = displacedProject?.takeIf { !it.deleted }?.let {
    resolveProjectMemberDateWindow(it, workerProfile)
  }

  val calendarDays = (1..maxDays).map { day ->
    val dayCal = (firstCal.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, day) }
    val dowRaw = dayCal.get(Calendar.DAY_OF_WEEK)
    val dowMonFirst = ((dowRaw - Calendar.MONDAY + 7) % 7) + 1
    val dateKey = "%04d-%02d-%02d".format(Locale.US, year, month, day)
    val displayDate = "%02d/%02d/%04d".format(Locale.US, day, month, year)
    val dayRecs = byDate[dateKey].orEmpty()
    val workedRecs = dayRecs.filter {
      it.resolvedWorkType != AttendanceWorkType.CASA && (it.entryTime.isNotBlank() || it.exitTime.isNotBlank())
    }
    val totalMins = workedRecs.sumOf { it.durationMinutes }
    val normalMins = workedRecs.sumOf { overtimeMap[it.uniqueRecordKey]?.normalMinutes ?: it.durationMinutes }
    val extra50Mins = workedRecs.sumOf { overtimeMap[it.uniqueRecordKey]?.overtime50Minutes ?: 0 }
    val extra100Mins = workedRecs.sumOf { overtimeMap[it.uniqueRecordKey]?.overtime100Minutes ?: 0 }
    val standbyMins = workedRecs.sumOf { overtimeMap[it.uniqueRecordKey]?.standbyMinutes ?: 0 }

    val category = when {
      workedRecs.isNotEmpty() -> {
        val hasStandby = workedRecs.any { it.resolvedModality == AttendanceModality.STANDBY }
        when {
          hasStandby -> CalendarDayCategory.STANDBY
          workedRecs.any { it.resolvedWorkType == AttendanceWorkType.PROYECTO } -> CalendarDayCategory.PROJECT
          workedRecs.any { it.resolvedWorkType == AttendanceWorkType.OFICINA } -> CalendarDayCategory.OFICINA
          workedRecs.any { it.resolvedWorkType == AttendanceWorkType.BODEGA } -> CalendarDayCategory.BODEGA
          workedRecs.any { it.resolvedWorkType == AttendanceWorkType.VIAJE } -> CalendarDayCategory.VIAJE
          workedRecs.any { it.resolvedWorkType == AttendanceWorkType.CURSO } -> CalendarDayCategory.CURSO
          workedRecs.any { it.resolvedWorkType == AttendanceWorkType.CONGRESO } -> CalendarDayCategory.CONGRESO
          else -> CalendarDayCategory.PROJECT
        }
      }
      day <= cutoffDay && globalWindow.containsDate(dateKey) -> {
        if (displacedProject != null && (displacedWindow == null || displacedWindow.containsDate(dateKey))) {
          CalendarDayCategory.PROJECT_CASA_SPLIT
        } else {
          CalendarDayCategory.CASA
        }
      }
      else -> CalendarDayCategory.FUTURE
    }

    val hasMissingExit = workedRecs.any {
      it.resolvedWorkType != AttendanceWorkType.CASA && it.entryTime.isNotBlank()
    } && workedRecs.none { it.exitTime.isNotBlank() }

    CalendarDayEntry(
      dayOfMonth = day,
      dateKey = dateKey,
      displayDate = displayDate,
      dayOfWeekMondayFirst = dowMonFirst,
      category = category,
      totalMinutes = totalMins,
      normalMinutes = normalMins,
      overtime50Minutes = extra50Mins,
      overtime100Minutes = extra100Mins,
      standbyMinutes = standbyMins,
      hasMissingExit = hasMissingExit,
      records = filledByDate[dateKey].orEmpty(),
    )
  }

  // Group month calendar days by ISO Mon..Sun week buckets
  val weekBuckets = linkedMapOf<String, MutableList<CalendarDayEntry>>()
  calendarDays.forEach { entry ->
    val wk = isoWeekKeyForDate(entry.dateKey)
    weekBuckets.getOrPut(wk) { mutableListOf() }.add(entry)
  }
  val weeklyBreakdown = weekBuckets.entries.mapIndexed { idx, (_, days) ->
    val startDay = days.first().dayOfMonth.toString().padStart(2, '0')
    val endDay = days.last().dayOfMonth.toString().padStart(2, '0')
    WeeklyAttendanceSummary(
      weekIndex = idx + 1,
      weekLabel = "Sem ${idx + 1} ($startDay–$endDay)",
      startDateKey = days.first().dateKey,
      endDateKey = days.last().dateKey,
      projectDays = days.count {
        it.category != CalendarDayCategory.CASA &&
          it.category != CalendarDayCategory.FUTURE &&
          it.records.any { r -> r.resolvedWorkType == AttendanceWorkType.PROYECTO }
      },
      bodegaDays = days.count {
        it.records.any { r -> r.resolvedWorkType == AttendanceWorkType.BODEGA } &&
          it.records.none { r -> r.resolvedWorkType == AttendanceWorkType.PROYECTO }
      },
      casaDays = days.count { it.category == CalendarDayCategory.CASA },
      totalMinutes = days.sumOf { it.totalMinutes },
      normalMinutes = days.sumOf { it.normalMinutes },
      overtime50Minutes = days.sumOf { it.overtime50Minutes },
      overtime100Minutes = days.sumOf { it.overtime100Minutes },
      standbyMinutes = days.sumOf { it.standbyMinutes },
    )
  }

  val workedDays = calendarDays.filter {
    it.category != CalendarDayCategory.CASA && it.category != CalendarDayCategory.FUTURE
  }
  val projectDays = workedDays.count { day ->
    day.records.any { it.resolvedWorkType == AttendanceWorkType.PROYECTO }
  }
  val bodegaDays = workedDays.count { day ->
    day.records.any { it.resolvedWorkType == AttendanceWorkType.BODEGA } &&
      day.records.none { it.resolvedWorkType == AttendanceWorkType.PROYECTO }
  }
  val viajeDays = workedDays.count { day ->
    day.records.any { it.resolvedWorkType == AttendanceWorkType.VIAJE } &&
      day.records.none { it.resolvedWorkType == AttendanceWorkType.PROYECTO }
  }
  val cursoDays = workedDays.count { day ->
    day.records.any { it.resolvedWorkType == AttendanceWorkType.CURSO } &&
      day.records.none { it.resolvedWorkType == AttendanceWorkType.PROYECTO }
  }
  val congresoDays = workedDays.count { day ->
    day.records.any { it.resolvedWorkType == AttendanceWorkType.CONGRESO } &&
      day.records.none { it.resolvedWorkType == AttendanceWorkType.PROYECTO }
  }
  val oficinaDays = workedDays.count { day ->
    day.records.any { it.resolvedWorkType == AttendanceWorkType.OFICINA } &&
      day.records.none { it.resolvedWorkType == AttendanceWorkType.PROYECTO }
  }
  val casaDays = calendarDays.count { it.category == CalendarDayCategory.CASA }
  val standbyDays = workedDays.count { it.category == CalendarDayCategory.STANDBY }
  val completedShifts = userMonthRecords.count {
    it.resolvedWorkType != AttendanceWorkType.CASA && it.entryTime.isNotBlank() && it.exitTime.isNotBlank()
  }

  val projectMins = userMonthRecords
    .filter { it.resolvedWorkType == AttendanceWorkType.PROYECTO }
    .sumOf { it.durationMinutes }
  val bodegaMins = userMonthRecords
    .filter { it.resolvedWorkType == AttendanceWorkType.BODEGA }
    .sumOf { it.durationMinutes }

  return UserMonthlyProfileStats(
    memberKey = cleanEmail.ifBlank { targetUserId },
    displayName = resolvedName,
    monthKey = monthKey,
    projectDaysCount = projectDays,
    bodegaDaysCount = bodegaDays,
    casaDaysCount = casaDays,
    extra100DaysCount = 0,
    completedShiftsCount = completedShifts,
    projectMinutes = projectMins,
    bodegaMinutes = bodegaMins,
    totalMinutes = calendarDays.sumOf { it.totalMinutes },
    normalMinutes = calendarDays.sumOf { it.normalMinutes },
    overtime50Minutes = calendarDays.sumOf { it.overtime50Minutes },
    overtime100Minutes = calendarDays.sumOf { it.overtime100Minutes },
    standbyMinutes = calendarDays.sumOf { it.standbyMinutes },
    viajeDaysCount = viajeDays,
    cursoDaysCount = cursoDays,
    congresoDaysCount = congresoDays,
    oficinaDaysCount = oficinaDays,
    standbyDaysCount = standbyDays,
    weeklyBreakdown = weeklyBreakdown,
    calendarDays = calendarDays,
    filledRecords = filledRecords,
  )
}

fun buildAttendanceWhatsAppMessage(
  isEntry: Boolean,
  projectName: String,
  displayDate: String,
  timeHhMm: String,
  members: List<CrewMember>,
  isHoliday: Boolean = false,
  exitTimeHhMm: String? = null,
  workType: AttendanceWorkType = AttendanceWorkType.PROYECTO,
  latitude: Double? = null,
  longitude: Double? = null,
  projectCode: String = "",
  lunchTimeHhMm: String = "",
  modality: AttendanceModality = AttendanceModality.NORMAL,
  customActivityLabel: String = "",
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  note: String = "",
): String = buildString {
  val hasCombinedExit = !exitTimeHhMm.isNullOrBlank()
  val isNamedActivity = workType.isFixedActivity || workType == AttendanceWorkType.CUSTOM
  val resolvedCode = when (workType) {
    AttendanceWorkType.CUSTOM -> projectCode.trim()
    AttendanceWorkType.PROYECTO -> projectCode.trim()
    else -> codeCatalog.codeFor(workType)
  }
  val activityPlaceLabel = when {
    workType == AttendanceWorkType.CUSTOM -> customActivityLabel.trim().ifBlank { projectName.ifBlank { "Personalizada" } }
    workType.isFixedActivity -> codeCatalog.labelFor(workType)
    else -> projectName.ifBlank { "Parque Eólico" }
  }
  appendLine(
    when {
      workType == AttendanceWorkType.CASA -> "*REPORTE · ${activityPlaceLabel.uppercase(Locale.ROOT)}*"
      isNamedActivity && hasCombinedExit -> "*ASISTENCIA · ${activityPlaceLabel.uppercase(Locale.ROOT)}*"
      isNamedActivity && isEntry -> "*INICIO · ${activityPlaceLabel.uppercase(Locale.ROOT)}*"
      isNamedActivity -> "*FIN · ${activityPlaceLabel.uppercase(Locale.ROOT)}*"
      hasCombinedExit -> "*REGISTRO DE ASISTENCIA*"
      isEntry -> "*INGRESO A PARQUE*"
      else -> "*SALIDA DE PARQUE*"
    }
  )
  if (resolvedCode.isNotBlank()) {
    appendLine("Código: $resolvedCode")
  }
  appendLine(
    when {
      workType == AttendanceWorkType.CASA -> "Estado: $activityPlaceLabel"
      isNamedActivity -> "Lugar: $activityPlaceLabel"
      else -> "Proyecto: $activityPlaceLabel"
    }
  )
  appendLine("Fecha: $displayDate")
  if (workType != AttendanceWorkType.CASA) {
    if (hasCombinedExit) {
      appendLine("Ingreso: $timeHhMm")
      if (lunchTimeHhMm.isNotBlank()) {
        appendLine("Almuerzo: ${formatLunchWindow(lunchTimeHhMm)}")
      }
      appendLine("Salida: $exitTimeHhMm")
    } else {
      appendLine("Hora: $timeHhMm")
      if (lunchTimeHhMm.isNotBlank()) {
        appendLine("Almuerzo: ${formatLunchWindow(lunchTimeHhMm)}")
      }
    }
    appendLine("Modalidad: ${(if (workType == AttendanceWorkType.PROYECTO) modality else AttendanceModality.NORMAL).label}")
  }
  if (latitude != null && longitude != null) {
    val latStr = String.format(Locale.US, "%.6f", latitude)
    val lonStr = String.format(Locale.US, "%.6f", longitude)
    appendLine("Ubicación: Lat $latStr, Lon $lonStr")
    appendLine("Mapa: https://maps.google.com/?q=$latStr,$lonStr")
  }
  val cleanNote = note.trim()
  if (cleanNote.isNotBlank()) {
    appendLine("Comentario: $cleanNote")
  }
  appendLine("Integrantes (${members.size}):")
  members.forEach { member ->
    appendLine("• ${member.bestLabel()}")
  }
}.trim()

fun escapeTelegramHtml(raw: String): String =
  raw
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")

fun buildAttendanceTelegramHtmlMessage(
  isEntry: Boolean,
  projectName: String,
  displayDate: String,
  timeHhMm: String,
  members: List<CrewMember>,
  isHoliday: Boolean = false,
  exitTimeHhMm: String? = null,
  workType: AttendanceWorkType = AttendanceWorkType.PROYECTO,
  latitude: Double? = null,
  longitude: Double? = null,
  projectCode: String = "",
  lunchTimeHhMm: String = "",
  modality: AttendanceModality = AttendanceModality.NORMAL,
  customActivityLabel: String = "",
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  note: String = "",
  approvedByName: String = "",
  isManualTime: Boolean = false,
): String = buildString {
  val hasCombinedExit = !exitTimeHhMm.isNullOrBlank()
  val isNamedActivity = workType.isFixedActivity || workType == AttendanceWorkType.CUSTOM
  val resolvedCode = when (workType) {
    AttendanceWorkType.CUSTOM -> projectCode.trim()
    AttendanceWorkType.PROYECTO -> projectCode.trim()
    else -> codeCatalog.codeFor(workType)
  }
  val activityPlaceLabel = when {
    workType == AttendanceWorkType.CUSTOM -> customActivityLabel.trim().ifBlank { projectName.ifBlank { "Personalizada" } }
    workType.isFixedActivity -> codeCatalog.labelFor(workType)
    else -> projectName.ifBlank { "Parque Eólico" }
  }
  val titleText = when {
    workType == AttendanceWorkType.CASA -> "REPORTE · ${activityPlaceLabel.uppercase(Locale.ROOT)}"
    isNamedActivity && hasCombinedExit -> "ASISTENCIA · ${activityPlaceLabel.uppercase(Locale.ROOT)}"
    isNamedActivity && isEntry -> "INICIO · ${activityPlaceLabel.uppercase(Locale.ROOT)}"
    isNamedActivity -> "FIN · ${activityPlaceLabel.uppercase(Locale.ROOT)}"
    hasCombinedExit -> "REGISTRO DE ASISTENCIA"
    isEntry -> "INGRESO A PARQUE"
    else -> "SALIDA DE PARQUE"
  }
  appendLine("<b>${escapeTelegramHtml(titleText)}</b>")
  if (resolvedCode.isNotBlank()) {
    appendLine("Código: ${escapeTelegramHtml(resolvedCode)}")
  }
  appendLine(
    when {
      workType == AttendanceWorkType.CASA -> "Estado: ${escapeTelegramHtml(activityPlaceLabel)}"
      isNamedActivity -> "Lugar: ${escapeTelegramHtml(activityPlaceLabel)}"
      else -> "Proyecto: ${escapeTelegramHtml(activityPlaceLabel)}"
    }
  )
  appendLine("Fecha: ${escapeTelegramHtml(displayDate)}")
  if (workType != AttendanceWorkType.CASA) {
    if (hasCombinedExit) {
      if (timeHhMm.isNotBlank()) appendLine("Ingreso: ${escapeTelegramHtml(timeHhMm)}")
      if (lunchTimeHhMm.isNotBlank()) {
        appendLine("Almuerzo: ${escapeTelegramHtml(formatLunchWindow(lunchTimeHhMm))}")
      }
      appendLine("Salida: ${escapeTelegramHtml(exitTimeHhMm.orEmpty())}")
    } else {
      appendLine("Hora: ${escapeTelegramHtml(timeHhMm)}")
      if (lunchTimeHhMm.isNotBlank()) {
        appendLine("Almuerzo: ${escapeTelegramHtml(formatLunchWindow(lunchTimeHhMm))}")
      }
    }
    val resolvedMod = if (workType == AttendanceWorkType.PROYECTO) modality else AttendanceModality.NORMAL
    appendLine("Modalidad: ${escapeTelegramHtml(resolvedMod.label)}")
    if (isManualTime) {
      appendLine("Registro: Hora manual")
    }
  }
  if (latitude != null && longitude != null) {
    val latStr = String.format(Locale.US, "%.6f", latitude)
    val lonStr = String.format(Locale.US, "%.6f", longitude)
    appendLine("Ubicación: Lat $latStr, Lon $lonStr")
    appendLine("Mapa: https://maps.google.com/?q=$latStr,$lonStr")
  }
  val cleanNote = note.trim()
  if (cleanNote.isNotBlank()) {
    appendLine("Comentario: ${escapeTelegramHtml(cleanNote)}")
  }
  val cleanApprover = approvedByName.trim()
  if (cleanApprover.isNotBlank()) {
    appendLine("Autorizado por: ${escapeTelegramHtml(cleanApprover)}")
  }
  appendLine("Integrantes (${members.size}):")
  members.forEach { member ->
    appendLine("• ${escapeTelegramHtml(member.bestLabel())}")
  }
}.trim()

@Keep
@IgnoreExtraProperties
data class AppReleaseInfo(
  val latestVersionCode: Int = 0,
  val latestVersionName: String = "",
  val apkDownloadUrl: String = "",
  val releaseNotes: String = "",
  val mandatory: Boolean = false,
  val notificationsEnabled: Boolean = true,
  val publishedAtMillis: Long = 0L,
  val publishedByEmail: String = "",
) {
  fun releaseKey(): String =
    "$latestVersionCode|${latestVersionName.trim()}|$publishedAtMillis|${apkDownloadUrl.trim()}"

  fun legacyReleaseKey(): String =
    "$latestVersionCode|${apkDownloadUrl.trim()}"

  fun hasUpdateFor(
    installedVersionCode: Int,
    installedVersionName: String = "",
  ): Boolean {
    if (latestVersionCode <= 0 || !apkDownloadUrl.trim().startsWith("https://")) return false
    if (latestVersionCode > installedVersionCode) return true
    if (latestVersionCode < installedVersionCode) return false
    return compareSemanticVersions(latestVersionName, installedVersionName) > 0
  }

  fun shouldShowPrompt(
    installedVersionCode: Int,
    installedVersionName: String = "",
    completedReleaseKey: String = "",
    dismissedReleaseKey: String = "",
    ignoreDismissed: Boolean = false,
  ): Boolean {
    if (!notificationsEnabled) return false
    if (!hasUpdateFor(installedVersionCode, installedVersionName)) return false
    val currentKey = releaseKey()
    val legacyKey = legacyReleaseKey()
    if (completedReleaseKey == currentKey || completedReleaseKey == legacyKey) return false
    if (!ignoreDismissed && !mandatory && (dismissedReleaseKey == currentKey || dismissedReleaseKey == legacyKey)) {
      return false
    }
    return true
  }
}

fun compareSemanticVersions(candidate: String, baseline: String): Int {
  val candParts = Regex("\\d+").findAll(candidate.trim()).mapNotNull { it.value.toIntOrNull() }.toList()
  val baseParts = Regex("\\d+").findAll(baseline.trim()).mapNotNull { it.value.toIntOrNull() }.toList()
  if (candParts.isEmpty() || baseParts.isEmpty()) return 0
  val maxLen = maxOf(candParts.size, baseParts.size)
  for (i in 0 until maxLen) {
    val a = candParts.getOrElse(i) { 0 }
    val b = baseParts.getOrElse(i) { 0 }
    if (a != b) return a.compareTo(b)
  }
  return 0
}

fun buildAppReleaseTelegramHtmlMessage(
  versionCode: Int,
  versionName: String,
  apkDownloadUrl: String,
  releaseNotes: String = "",
  mandatory: Boolean = false,
  publishedByLabel: String = "",
): String = buildString {
  appendLine("<b>NUEVA ACTUALIZACIÓN · AVANCE WTG</b>")
  appendLine("Versión: <b>v${escapeTelegramHtml(versionName.trim())}</b> (código $versionCode)")
  if (mandatory) {
    appendLine("Prioridad: Obligatoria")
  }
  val cleanNotes = releaseNotes.trim()
  if (cleanNotes.isNotBlank()) {
    appendLine("Novedades: ${escapeTelegramHtml(cleanNotes)}")
  }
  val cleanPublisher = publishedByLabel.trim()
  if (cleanPublisher.isNotBlank()) {
    appendLine("Publicado por: ${escapeTelegramHtml(cleanPublisher)}")
  }
  appendLine("Descarga APK: ${escapeTelegramHtml(apkDownloadUrl.trim())}")
}.trim()

fun normalizePersonNameForDedup(raw: String): String {
  val normalized = java.text.Normalizer.normalize(raw.trim(), java.text.Normalizer.Form.NFD)
    .replace(Regex("\\p{M}+"), "")
  return normalized.lowercase(Locale.ROOT).replace(Regex("\\s+"), " ").trim()
}

fun deduplicateCrewMembersByEmailAndName(members: List<CrewMember>): List<CrewMember> {
  val byEmail = linkedMapOf<String, CrewMember>()
  members.forEach { member ->
    val key = member.normalizedEmail.ifBlank { member.displayName.trim().lowercase(Locale.ROOT) }
    if (key.isBlank()) return@forEach
    val existing = byEmail[key]
    if (existing == null) {
      byEmail[key] = member.copy(email = key)
    } else if (existing.displayName.isBlank() || existing.displayName == key.substringBefore("@")) {
      if (member.displayName.isNotBlank()) {
        byEmail[key] = existing.copy(displayName = member.displayName.trim())
      }
    }
  }
  val allMembers = byEmail.values.toList()
  val emailBackedNames = allMembers
    .filter { it.normalizedEmail.contains("@") }
    .mapNotNull { normalizePersonNameForDedup(it.bestLabel()).takeIf { n -> n.isNotBlank() } }
    .toSet()
  val seenNonEmailNames = mutableSetOf<String>()
  return allMembers.filter { member ->
    if (member.normalizedEmail.contains("@")) {
      true
    } else {
      val norm = normalizePersonNameForDedup(member.bestLabel())
      norm.isBlank() || (norm !in emailBackedNames && seenNonEmailNames.add(norm))
    }
  }
}

fun predefinedProjectCrewMembers(
  project: Project,
  extraMembers: List<CrewMember> = emptyList(),
  workerProfiles: List<WorkerProfile> = emptyList(),
  currentUserEmail: String = "",
  currentUserDisplayName: String = "",
  requireValidFichaCode: Boolean = false,
): List<CrewMember> {
  val profilesByEmail = workerProfiles
    .filter { it.normalizedEmail.isNotBlank() }
    .associateBy { it.normalizedEmail }

  val byEmail = linkedMapOf<String, CrewMember>()
  fun enrichLabel(email: String, rawLabel: String, resolvedFicha: WorkerProfile?): String {
    val fichaName = (resolvedFicha ?: profilesByEmail[email])?.bestDisplayName()?.trim()?.takeIf { it.isNotBlank() }
    val projProfName = project.memberProfiles
      .firstOrNull { it.email.equals(email, ignoreCase = true) }
      ?.displayName
      ?.trim()
      ?.takeIf { it.isNotBlank() }
    val selfFallback = if (email.equals(currentUserEmail, ignoreCase = true)) {
      currentUserDisplayName.trim().takeIf { it.isNotBlank() }
    } else null
    return fichaName ?: projProfName ?: rawLabel.trim().ifBlank { selfFallback ?: email.substringBefore("@") }
  }

  fun putPredefined(emailRaw: String, labelRaw: String = "", codeRaw: String = "") {
    val rawEmail = emailRaw.trim().lowercase(Locale.ROOT)
    if (project.isAttendanceExempt(rawEmail)) return
    val rawCode = normalizeUserCode(codeRaw)
    val resolvedFicha = resolveWorkerProfileForIdentity(workerProfiles, rawEmail, rawCode)
    if (requireValidFichaCode && (resolvedFicha == null || !resolvedFicha.hasValidAttendanceFicha)) {
      return
    }
    val email = resolvedFicha?.normalizedEmail?.takeIf { it.isNotBlank() } ?: rawEmail
    if (email.isBlank() || project.isAttendanceExempt(email)) return
    val resolvedLabel = enrichLabel(email, labelRaw, resolvedFicha)
    val resolvedCode = resolvedFicha?.normalizedUserCode?.takeIf { it.isNotBlank() }
      ?: rawCode.ifBlank { profilesByEmail[email]?.normalizedUserCode.orEmpty() }
    val existing = byEmail[email]
    if (existing == null) {
      byEmail[email] = CrewMember(email = email, displayName = resolvedLabel, userCode = resolvedCode)
    } else {
      val betterName = if (existing.displayName.isBlank() || existing.displayName == email.substringBefore("@")) resolvedLabel else existing.displayName
      val betterCode = existing.userCode.ifBlank { resolvedCode }
      byEmail[email] = existing.copy(displayName = betterName, userCode = betterCode)
    }
  }

  project.memberProfiles.forEach { prof ->
    putPredefined(prof.email, prof.displayName)
  }
  project.supervisorEmails.forEach { email ->
    putPredefined(email)
  }
  project.bodegueroEmails.forEach { email ->
    putPredefined(email)
  }
  project.memberEmails.forEach { email ->
    putPredefined(email)
  }
  project.crewRoster.forEach { member ->
    putPredefined(member.normalizedEmail, member.displayName, member.userCode)
  }
  extraMembers.forEach { member ->
    putPredefined(member.normalizedEmail, member.displayName, member.userCode)
  }
  return deduplicateCrewMembersByEmailAndName(byEmail.values.toList())
}

fun scheduledStartMinutesForDate(
  policy: OvertimePolicy,
  dateKey: String,
): Int {
  val dayOfWeek = runCatching {
    val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
      isLenient = false
    }.parse(dateKey.trim())
    if (parsed != null) {
      Calendar.getInstance().apply { time = parsed }.get(Calendar.DAY_OF_WEEK)
    } else {
      Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
    }
  }.getOrDefault(Calendar.getInstance().get(Calendar.DAY_OF_WEEK))

  return policy.parseWindowForDayOfWeek(dayOfWeek)?.first
    ?: policy.parseWindowForDayOfWeek(Calendar.MONDAY)?.first
    ?: (8 * 60)
}

private const val PRE_SHIFT_GRACE_MINUTES = 15

fun isAttendanceLateOver10Min(
  entryTimeHhMm: String,
  policy: OvertimePolicy,
  dateKey: String,
): Boolean {
  val entryMins = parseTimeToMinutes(entryTimeHhMm) ?: return false
  val startMins = scheduledStartMinutesForDate(policy, dateKey)
  return entryMins > startMins + 10
}

fun shouldTriggerDailyTelegramDispatch(
  hourOfDay: Int,
  todayDateKey: String,
  lastSentDateKey: String,
): Boolean =
  hourOfDay >= 22 && todayDateKey.isNotBlank() && todayDateKey != lastSentDateKey.trim()

data class AttendanceReminderPreset(
  val id: String,
  val label: String,
  val entryBeforeMinutes: Int,
  val entryAfterMinutes: Int,
  val entryAfterRepeatMinutes: Int,
  val exitBeforeMinutes: Int,
  val exitAfterRepeatMinutes: Int,
)

val ATTENDANCE_REMINDER_PRESETS = listOf(
  AttendanceReminderPreset(
    id = "suave",
    label = "Suave 30m",
    entryBeforeMinutes = 10,
    entryAfterMinutes = 15,
    entryAfterRepeatMinutes = 30,
    exitBeforeMinutes = 10,
    exitAfterRepeatMinutes = 30,
  ),
  AttendanceReminderPreset(
    id = "estandar",
    label = "Estándar 20m",
    entryBeforeMinutes = 10,
    entryAfterMinutes = 5,
    entryAfterRepeatMinutes = 0,
    exitBeforeMinutes = 10,
    exitAfterRepeatMinutes = 20,
  ),
  AttendanceReminderPreset(
    id = "frecuente",
    label = "Frecuente 10m",
    entryBeforeMinutes = 15,
    entryAfterMinutes = 5,
    entryAfterRepeatMinutes = 10,
    exitBeforeMinutes = 15,
    exitAfterRepeatMinutes = 10,
  ),
  AttendanceReminderPreset(
    id = "intensiva",
    label = "Intensiva 5m",
    entryBeforeMinutes = 15,
    entryAfterMinutes = 5,
    entryAfterRepeatMinutes = 5,
    exitBeforeMinutes = 15,
    exitAfterRepeatMinutes = 5,
  ),
)

data class AttendanceReminderConfig(
  val enabled: Boolean = true,
  val entryBeforeMinutes: Int = 10,
  val entryAfterMinutes: Int = 5,
  val entryAfterRepeatMinutes: Int = 0,
  val exitBeforeMinutes: Int = 10,
  val exitAfterRepeatMinutes: Int = 20,
  val mutedProjectIds: Set<String> = emptySet(),
) {
  fun normalized(): AttendanceReminderConfig = AttendanceReminderConfig(
    enabled = enabled,
    entryBeforeMinutes = entryBeforeMinutes.coerceIn(0, 120),
    entryAfterMinutes = entryAfterMinutes.coerceIn(0, 120),
    entryAfterRepeatMinutes = entryAfterRepeatMinutes.coerceIn(0, 180),
    exitBeforeMinutes = exitBeforeMinutes.coerceIn(0, 120),
    exitAfterRepeatMinutes = exitAfterRepeatMinutes.coerceIn(0, 180),
    mutedProjectIds = mutedProjectIds.map { it.trim() }.filter { it.isNotBlank() }.toSet(),
  )

  fun isProjectMuted(projectId: String): Boolean =
    projectId.trim() in mutedProjectIds

  fun withFrequencyPreset(preset: AttendanceReminderPreset): AttendanceReminderConfig =
    copy(
      enabled = true,
      entryBeforeMinutes = preset.entryBeforeMinutes,
      entryAfterMinutes = preset.entryAfterMinutes,
      entryAfterRepeatMinutes = preset.entryAfterRepeatMinutes,
      exitBeforeMinutes = preset.exitBeforeMinutes,
      exitAfterRepeatMinutes = preset.exitAfterRepeatMinutes,
    ).normalized()

  fun matchingPresetId(): String? = ATTENDANCE_REMINDER_PRESETS.firstOrNull { p ->
    enabled &&
      entryBeforeMinutes == p.entryBeforeMinutes &&
      entryAfterMinutes == p.entryAfterMinutes &&
      entryAfterRepeatMinutes == p.entryAfterRepeatMinutes &&
      exitBeforeMinutes == p.exitBeforeMinutes &&
      exitAfterRepeatMinutes == p.exitAfterRepeatMinutes
  }?.id

  fun summaryLabel(): String {
    if (!enabled) return "Recordatorios desactivados"
    val inParts = buildList {
      if (entryBeforeMinutes > 0) add("${entryBeforeMinutes}m antes")
      if (entryAfterMinutes > 0) add("${entryAfterMinutes}m después")
      if (entryAfterRepeatMinutes > 0) add("cada ${entryAfterRepeatMinutes}m")
    }.joinToString(" / ").ifBlank { "desactivado" }
    val outParts = buildList {
      if (exitBeforeMinutes > 0) add("${exitBeforeMinutes}m antes")
      if (exitAfterRepeatMinutes > 0) add("cada ${exitAfterRepeatMinutes}m")
    }.joinToString(" / ").ifBlank { "desactivado" }
    val mutedPart = if (mutedProjectIds.isNotEmpty()) " · ${mutedProjectIds.size} proy. sil." else ""
    return "Ingreso: $inParts · Salida: $outParts$mutedPart"
  }
}

enum class AttendanceReminderKind {
  ENTRY_BEFORE,
  ENTRY_AFTER,
  ENTRY_AFTER_REPEAT,
  EXIT_BEFORE,
  EXIT_AFTER_REPEAT,
}

data class AttendanceReminderDueNotification(
  val occurrenceKey: String,
  val kind: AttendanceReminderKind,
  val title: String,
  val body: String,
  val triggerMinuteOfDay: Int,
)

data class AttendanceReminderEvaluation(
  val dueNotifications: List<AttendanceReminderDueNotification> = emptyList(),
  val nextTriggerMinuteToday: Int? = null,
)

fun formatMinutesAsHhMm(minuteOfDay: Int): String {
  val safe = minuteOfDay.coerceIn(0, 23 * 60 + 59)
  return String.format(Locale.US, "%02d:%02d", safe / 60, safe % 60)
}

fun scheduledWindowForPolicyDate(
  policy: OvertimePolicy,
  dateKey: String,
): Pair<Int, Int>? {
  val dow = parseDateKeyCalendar(dateKey)?.get(Calendar.DAY_OF_WEEK) ?: Calendar.MONDAY
  if (policy.useDailySchedule) {
    return policy.parseWindowForDayOfWeek(dow)
  }
  return when (dow) {
    Calendar.SATURDAY, Calendar.SUNDAY -> null
    else -> (8 * 60) to (18 * 60)
  }
}

data class AttendanceDayReminderMarkStatus(
  val hasEntryMarked: Boolean = false,
  val hasExitMarked: Boolean = false,
  val isHomeToday: Boolean = false,
  val isOfficeToday: Boolean = false,
  val isWarehouseToday: Boolean = false,
  val matchedRecordProjectId: String = "",
  val matchedPendingProjectId: String = "",
)

fun approvalRequestMatchesTargetMemberOnDate(
  req: AttendanceApprovalRequest,
  dateKey: String,
  memberEmail: String,
  memberCode: String,
  workerProfiles: List<WorkerProfile> = emptyList(),
): Boolean {
  if (dateKey.isBlank() || req.dateKey != dateKey) return false
  if (req.resolvedStatus != ApprovalStatus.PENDING) return false
  if (req.resolvedType == ApprovalRequestType.DELETE_ATTENDANCE) return false
  val cleanEmail = memberEmail.trim().lowercase(Locale.ROOT)
  val cleanCode = normalizeUserCode(memberCode)
  val targetEmail = req.targetUserEmail.trim().lowercase(Locale.ROOT)
  val requesterEmail = req.requesterEmail.trim().lowercase(Locale.ROOT)
  val targetCode = normalizeUserCode(req.userCode)
  if (cleanEmail.isNotBlank() && targetEmail == cleanEmail) return true
  if (cleanCode.isNotBlank() && targetCode.isNotBlank() && targetCode == cleanCode) return true
  if (targetEmail.isBlank() && cleanEmail.isNotBlank() && requesterEmail == cleanEmail) return true
  val resolved = resolveWorkerProfileForIdentity(
    workerProfiles = workerProfiles,
    email = targetEmail.ifBlank { requesterEmail },
    userCode = targetCode,
  )
  if (resolved != null) {
    if (cleanEmail.isNotBlank() && resolved.normalizedEmail == cleanEmail) return true
    if (cleanCode.isNotBlank() && resolved.normalizedUserCode == cleanCode) return true
  }
  return false
}

fun resolveAttendanceDayReminderMarkStatus(
  dateKey: String,
  userId: String,
  userEmail: String,
  allRecords: List<AttendanceRecord>,
  allApprovalRequests: List<AttendanceApprovalRequest>,
  workerProfiles: List<WorkerProfile> = emptyList(),
): AttendanceDayReminderMarkStatus {
  val cleanEmail = userEmail.trim().lowercase(Locale.ROOT)
  if (dateKey.isBlank() || (cleanEmail.isBlank() && userId.isBlank())) {
    return AttendanceDayReminderMarkStatus()
  }
  val myFichaCode = normalizeUserCode(
    resolveWorkerProfileForIdentity(workerProfiles, cleanEmail)?.userCode.orEmpty()
  )
  val myTodayRecords = allRecords.filter { rec ->
    rec.dateKey == dateKey &&
      !rec.id.startsWith("auto_") &&
      rec.belongsToUser(
        uid = userId,
        emailLower = cleanEmail,
        targetUserCode = myFichaCode,
        workerProfiles = workerProfiles,
      )
  }
  val myPendingToday = allApprovalRequests.filter { req ->
    approvalRequestMatchesTargetMemberOnDate(
      req = req,
      dateKey = dateKey,
      memberEmail = cleanEmail,
      memberCode = myFichaCode,
      workerProfiles = workerProfiles,
    )
  }

  val isHomeToday = myTodayRecords.any { it.resolvedWorkType == AttendanceWorkType.CASA } ||
    myPendingToday.any { it.resolvedWorkType == AttendanceWorkType.CASA }
  val isOfficeToday = myTodayRecords.any { it.resolvedWorkType == AttendanceWorkType.OFICINA } ||
    myPendingToday.any { it.resolvedWorkType == AttendanceWorkType.OFICINA }
  val isWarehouseToday = myTodayRecords.any { it.resolvedWorkType == AttendanceWorkType.BODEGA } ||
    myPendingToday.any { it.resolvedWorkType == AttendanceWorkType.BODEGA }

  val hasConfirmedEntry = myTodayRecords.any { it.entryTime.isNotBlank() }
  val hasPendingEntry = myPendingToday.any { it.entryTime.isNotBlank() }
  val hasConfirmedExit = myTodayRecords.any { it.exitTime.isNotBlank() }
  val hasPendingExit = myPendingToday.any { it.exitTime.isNotBlank() }

  val hasEntryMarked = isHomeToday || hasConfirmedEntry || hasPendingEntry
  val hasExitMarked = isHomeToday || hasConfirmedExit || hasPendingExit

  return AttendanceDayReminderMarkStatus(
    hasEntryMarked = hasEntryMarked,
    hasExitMarked = hasExitMarked,
    isHomeToday = isHomeToday,
    isOfficeToday = isOfficeToday,
    isWarehouseToday = isWarehouseToday,
    matchedRecordProjectId = myTodayRecords.firstOrNull { it.projectId.isNotBlank() }?.projectId.orEmpty(),
    matchedPendingProjectId = myPendingToday.firstOrNull { it.projectId.isNotBlank() }?.projectId.orEmpty(),
  )
}

fun evaluateAttendanceRemindersForDay(
  dateKey: String,
  nowMinuteOfDay: Int,
  scheduledWindow: Pair<Int, Int>?,
  hasEntryMarked: Boolean,
  hasExitMarked: Boolean,
  config: AttendanceReminderConfig,
  firedOccurrenceKeys: Set<String>,
  projectLabel: String = "Asistencia",
): AttendanceReminderEvaluation {
  val cfg = config.normalized()
  if (!cfg.enabled || scheduledWindow == null || dateKey.isBlank()) {
    return AttendanceReminderEvaluation()
  }
  val (startMin, endMin) = scheduledWindow
  if (endMin <= startMin) return AttendanceReminderEvaluation()

  val safeNow = nowMinuteOfDay.coerceIn(0, 23 * 60 + 59)
  val due = mutableListOf<AttendanceReminderDueNotification>()
  val futureCandidates = mutableListOf<Int>()
  val place = projectLabel.trim().ifBlank { "Parque" }
  val startStr = formatMinutesAsHhMm(startMin)
  val endStr = formatMinutesAsHhMm(endMin)

  if (!hasEntryMarked) {
    if (cfg.entryBeforeMinutes > 0) {
      val trigger = (startMin - cfg.entryBeforeMinutes).coerceIn(0, 23 * 60 + 59)
      val key = "${dateKey}_entry_before"
      if (key !in firedOccurrenceKeys) {
        if (safeNow >= trigger && safeNow < minOf(endMin, startMin + 60)) {
          due.add(
            AttendanceReminderDueNotification(
              occurrenceKey = key,
              kind = AttendanceReminderKind.ENTRY_BEFORE,
              title = "Recordatorio de ingreso · $place",
              body = "Faltan ${cfg.entryBeforeMinutes} min para tu ingreso programado ($startStr). Marca tu ingreso a parque.",
              triggerMinuteOfDay = trigger,
            )
          )
        } else if (trigger > safeNow) {
          futureCandidates.add(trigger)
        }
      }
    }
    if (cfg.entryAfterMinutes > 0) {
      val trigger = (startMin + cfg.entryAfterMinutes).coerceIn(0, 23 * 60 + 59)
      val key = "${dateKey}_entry_after"
      if (key !in firedOccurrenceKeys) {
        if (safeNow >= trigger && safeNow < endMin) {
          due.add(
            AttendanceReminderDueNotification(
              occurrenceKey = key,
              kind = AttendanceReminderKind.ENTRY_AFTER,
              title = "Ingreso pendiente · $place",
              body = "Pasaron ${cfg.entryAfterMinutes} min desde tu ingreso programado ($startStr) y aún no has marcado.",
              triggerMinuteOfDay = trigger,
            )
          )
        } else if (trigger > safeNow) {
          futureCandidates.add(trigger)
        }
      }
    }
    if (cfg.entryAfterRepeatMinutes > 0) {
      val anchor = if (cfg.entryAfterMinutes > 0) startMin + cfg.entryAfterMinutes else startMin
      var step = 1
      var latestDueTrigger = -1
      var latestDueKey = ""
      var latestDueElapsed = 0
      var nextFutureTrigger: Int? = null
      while (true) {
        val t = anchor + step * cfg.entryAfterRepeatMinutes
        if (t >= endMin || t > 23 * 60 + 30) break
        val key = "${dateKey}_entry_after_repeat_$step"
        if (t <= safeNow) {
          latestDueTrigger = t
          latestDueKey = key
          latestDueElapsed = t - startMin
        } else {
          nextFutureTrigger = t
          break
        }
        step++
      }
      if (latestDueTrigger >= 0 && latestDueKey.isNotBlank() && latestDueKey !in firedOccurrenceKeys) {
        due.add(
          AttendanceReminderDueNotification(
            occurrenceKey = latestDueKey,
            kind = AttendanceReminderKind.ENTRY_AFTER_REPEAT,
            title = "Ingreso pendiente · $place",
            body = "Han pasado $latestDueElapsed min desde tu ingreso programado ($startStr) y aún no has marcado.",
            triggerMinuteOfDay = latestDueTrigger,
          )
        )
      }
      if (nextFutureTrigger != null) {
        futureCandidates.add(nextFutureTrigger)
      }
    }
  }

  if (!hasExitMarked) {
    if (cfg.exitBeforeMinutes > 0) {
      val trigger = (endMin - cfg.exitBeforeMinutes).coerceIn(0, 23 * 60 + 59)
      val key = "${dateKey}_exit_before"
      if (key !in firedOccurrenceKeys) {
        if (safeNow >= trigger && safeNow < endMin + 30) {
          due.add(
            AttendanceReminderDueNotification(
              occurrenceKey = key,
              kind = AttendanceReminderKind.EXIT_BEFORE,
              title = "Recordatorio de salida · $place",
              body = "Faltan ${cfg.exitBeforeMinutes} min para tu salida programada ($endStr). No olvides marcar salida de parque.",
              triggerMinuteOfDay = trigger,
            )
          )
        } else if (trigger > safeNow) {
          futureCandidates.add(trigger)
        }
      }
    }

    if (cfg.exitAfterRepeatMinutes > 0) {
      val maxEndMin = minOf(endMin + 240, 23 * 60 + 30)
      var step = 1
      var latestDueTrigger = -1
      var latestDueKey = ""
      var latestDueStep = 0
      var nextFutureTrigger: Int? = null
      while (true) {
        val t = endMin + step * cfg.exitAfterRepeatMinutes
        if (t > maxEndMin) break
        val key = "${dateKey}_exit_after_$step"
        if (t <= safeNow) {
          latestDueTrigger = t
          latestDueKey = key
          latestDueStep = step
        } else {
          nextFutureTrigger = t
          break
        }
        step++
      }
      if (latestDueTrigger >= 0 && latestDueKey.isNotBlank() && latestDueKey !in firedOccurrenceKeys) {
        val elapsedMins = latestDueStep * cfg.exitAfterRepeatMinutes
        due.add(
          AttendanceReminderDueNotification(
            occurrenceKey = latestDueKey,
            kind = AttendanceReminderKind.EXIT_AFTER_REPEAT,
            title = "Salida pendiente · $place",
            body = "Tu salida de parque fue a las $endStr (hace $elapsedMins min) y aún no registras la salida.",
            triggerMinuteOfDay = latestDueTrigger,
          )
        )
      }
      if (nextFutureTrigger != null) {
        futureCandidates.add(nextFutureTrigger)
      }
    }
  }

  return AttendanceReminderEvaluation(
    dueNotifications = due,
    nextTriggerMinuteToday = futureCandidates.filter { it > safeNow }.minOrNull(),
  )
}

@Keep
@IgnoreExtraProperties
data class BackupRecord(
  @DocumentId val id: String = "",
  val userId: String = "",
  val triggerType: String = "MANUAL",
  val createdAtMillis: Long = 0L,
  val projectCount: Long = 0L,
  val taskCount: Long = 0L,
  val label: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class DeletedTaskEntry(
  val project: Project,
  val task: ProjectTask,
)

data class CollaboratorDirectoryEntry(
  val email: String,
  val displayName: String,
  val photoUrl: String,
  val projectAssignments: List<Pair<Project, CollaboratorRole>>,
)

fun resolveConciseCargoLabel(
  email: String,
  projectAssignments: List<Pair<Project, CollaboratorRole>>,
  workerProfiles: List<WorkerProfile> = emptyList(),
): String {
  val clean = email.trim().lowercase(Locale.ROOT)
  val ficha = workerProfiles.firstOrNull { it.normalizedEmail == clean }
  val adminAssignments = projectAssignments.filter { (_, role) -> role.isAdminRole }
  if (adminAssignments.isNotEmpty()) {
    val tiers = adminAssignments.mapNotNull { (proj, role) ->
      if (role == CollaboratorRole.OWNER || proj.ownerEmail.equals(clean, ignoreCase = true)) {
        AdminTier.PLATINUM
      } else {
        proj.adminTierForEmail(clean) ?: AdminTier.NORMAL
      }
    }
    val hasApproverAdmin = tiers.any { it == AdminTier.PLATINUM || it == AdminTier.NORMAL }
    return if (hasApproverAdmin) {
      "Administrativo"
    } else if (ficha?.resolvedRole?.isAdminRole == true && ficha.resolvedAdminTier != AdminTier.CORPORATE) {
      "Administrativo"
    } else {
      "Corporativo"
    }
  }
  return when {
    projectAssignments.any { it.second == CollaboratorRole.SUPERVISOR } -> "Supervisor"
    projectAssignments.any { it.second == CollaboratorRole.BODEGUERO } -> "Bodeguero"
    projectAssignments.any { it.second == CollaboratorRole.EDITOR } -> "Técnico"
    ficha != null -> when {
      ficha.resolvedRole.isAdminRole && ficha.resolvedAdminTier == AdminTier.CORPORATE -> "Corporativo"
      ficha.resolvedRole.isAdminRole -> "Administrativo"
      else -> ficha.resolvedRole.shortLabel
    }
    else -> "Invitado"
  }
}

data class NewTaskSpec(
  val title: String,
  val subtitle: String = "",
  val stages: List<TaskStage> = emptyList(),
)

data class ProjectSummaryMetrics(
  val totalTasks: Long,
  val completedTasks: Long,
  val partialTasks: Long,
  val totalSteps: Long,
  val completedSteps: Long,
  val progressPercent: Double,
)

fun calculateHoistPercent(
  firstPartDate: String,
  secondPartDate: String,
  hoistResult: String = "",
): Long =
  when {
    secondPartDate.isNotBlank() && hoistResult != ProjectTask.HOIST_RESULT_FAILED -> 100L
    secondPartDate.isNotBlank() && hoistResult == ProjectTask.HOIST_RESULT_FAILED -> 50L
    firstPartDate.isNotBlank() -> 50L
    else -> 0L
  }

fun parseDdMmYyyyToComparableKey(dateStr: String): Long {
  val parts = dateStr.trim().split("/")
  if (parts.size != 3) return 0L
  val day = parts[0].toLongOrNull() ?: return 0L
  val month = parts[1].toLongOrNull() ?: return 0L
  val year = parts[2].toLongOrNull() ?: return 0L
  if (day !in 1L..31L || month !in 1L..12L || year !in 1900L..2999L) return 0L
  return year * 10_000L + month * 100L + day
}

fun sortHoistTasksBySecondDateDesc(tasks: List<ProjectTask>): List<ProjectTask> =
  tasks.sortedWith(
    compareByDescending<ProjectTask> { parseDdMmYyyyToComparableKey(it.secondPartDate) }
      .thenByDescending { parseDdMmYyyyToComparableKey(it.firstPartDate) }
      .thenBy { it.sortOrder }
      .thenBy { it.title }
  )

fun computeProjectSummary(
  tasks: List<ProjectTask>,
  projectType: ProjectType,
): ProjectSummaryMetrics {
  val activeTasks = tasks.filter { !it.deleted }
  val totalTasks = activeTasks.size.toLong()
  val completedTasks = activeTasks.count { it.progressPercent >= 100L }.toLong()
  val partialTasks = activeTasks.count { it.progressPercent in 1L..99L }.toLong()
  val totalSteps = activeTasks.sumOf { it.stages.size.toLong() }
  val completedSteps = activeTasks.sumOf { task -> task.stages.count { it.completed }.toLong() }
  val progressPercent = when (projectType) {
    ProjectType.POLIPASTO -> {
      if (activeTasks.isEmpty()) 0.0
      else activeTasks.sumOf { it.progressPercent.toDouble() } / activeTasks.size.toDouble()
    }
    ProjectType.REPARACION, ProjectType.LIMPIEZA -> {
      if (totalSteps == 0L) 0.0
      else (completedSteps.toDouble() * 100.0) / totalSteps.toDouble()
    }
  }
  return ProjectSummaryMetrics(
    totalTasks = totalTasks,
    completedTasks = completedTasks,
    partialTasks = partialTasks,
    totalSteps = totalSteps,
    completedSteps = completedSteps,
    progressPercent = progressPercent.coerceIn(0.0, 100.0),
  )
}

fun calculateStagesProgress(stages: List<TaskStage>): Long {
  if (stages.isEmpty()) return 0L
  val done = stages.count { it.completed }
  return ((done * 100.0) / stages.size.toDouble()).toLong().coerceIn(0L, 100L)
}

fun todayDdMmYyyy(): String =
  SimpleDateFormat("dd/MM/yyyy", Locale.US).format(Date())

fun ddMmYyyySortKey(raw: String): String {
  val clean = raw.trim()
  if (clean.isEmpty()) return ""
  val parts = clean.split("/", "-")
  if (parts.size == 3) {
    val p0 = parts[0].toIntOrNull()
    val p1 = parts[1].toIntOrNull()
    val p2 = parts[2].toIntOrNull()
    if (p0 != null && p1 != null && p2 != null) {
      if (parts[0].length == 4 && p1 in 1..12 && p2 in 1..31) {
        return "%04d-%02d-%02d".format(Locale.US, p0, p1, p2)
      }
      if (parts[2].length == 4 && p1 in 1..12 && p0 in 1..31) {
        return "%04d-%02d-%02d".format(Locale.US, p2, p1, p0)
      }
    }
  }
  return clean
}

fun normalizeDdMmYyyyOrEmpty(raw: String): String {
  val clean = raw.trim().take(32)
  if (clean.isEmpty()) return ""
  val parts = clean.split("/", "-")
  if (parts.size == 3) {
    val p0 = parts[0].toIntOrNull()
    val p1 = parts[1].toIntOrNull()
    val p2 = parts[2].toIntOrNull()
    if (p0 != null && p1 != null && p2 != null) {
      if (parts[0].length == 4 && p1 in 1..12 && p2 in 1..31) {
        return "%02d/%02d/%04d".format(Locale.US, p2, p1, p0)
      }
      if (parts[2].length == 4 && p1 in 1..12 && p0 in 1..31) {
        return "%02d/%02d/%04d".format(Locale.US, p0, p1, p2)
      }
    }
  }
  return clean
}

fun normalizeOptionalPercent(raw: Double?): Double? {
  if (raw == null || !raw.isFinite()) return null
  val clamped = raw.coerceIn(0.0, 100.0)
  return kotlin.math.round(clamped * 100.0) / 100.0
}

private fun formatRepairPctForMsg(pct: Double): String {
  val rounded = kotlin.math.round(pct * 100.0) / 100.0
  return if (rounded % 1.0 == 0.0) {
    rounded.toInt().toString()
  } else {
    String.format(Locale.US, "%.2f", rounded).trimEnd('0').trimEnd('.')
  }
}

private data class RepairTimedPercentPoint(
  val date: String,
  val sortKey: String,
  val phaseOrder: Int, // -1 for pre-repair, 0..N for stageIndex
  val percent: Double,
)

private fun collectRepairTimedPercentPoints(
  preRepairWorkDays: List<TaskStageWorkDay>,
  stages: List<TaskStage>,
): List<RepairTimedPercentPoint> {
  val points = mutableListOf<RepairTimedPercentPoint>()
  normalizeStageWorkDays(preRepairWorkDays).forEach { wd ->
    val pct = normalizeOptionalPercent(wd.calibratedPercent)
    if (pct != null && wd.date.isNotBlank()) {
      points.add(RepairTimedPercentPoint(wd.date, ddMmYyyySortKey(wd.date), -1, pct))
    }
  }
  stages.forEachIndexed { idx, stage ->
    val wds = normalizeStageWorkDays(stage.workDays)
    val wdPctDates = mutableSetOf<String>()
    wds.forEach { wd ->
      val pct = normalizeOptionalPercent(wd.calibratedPercent)
      if (pct != null && wd.date.isNotBlank()) {
        wdPctDates.add(wd.date)
        points.add(RepairTimedPercentPoint(wd.date, ddMmYyyySortKey(wd.date), idx, pct))
      }
    }
    val stPct = normalizeOptionalPercent(stage.calibratedPercent)
    if (stPct != null) {
      val effDate = when {
        stage.completed && stage.completedDate.isNotBlank() -> normalizeDdMmYyyyOrEmpty(stage.completedDate)
        wds.isNotEmpty() -> wds.last().date
        else -> ""
      }
      if (effDate.isNotBlank() && effDate !in wdPctDates) {
        points.add(RepairTimedPercentPoint(effDate, ddMmYyyySortKey(effDate), idx, stPct))
      }
    }
  }
  return points.sortedWith(compareBy<RepairTimedPercentPoint> { it.sortKey }.thenBy { it.phaseOrder })
}

data class RepairDatePercentBounds(
  val minPercent: Double? = null,
  val minDate: String? = null,
  val maxPercent: Double? = null,
  val maxDate: String? = null,
)

fun boundsForRepairDatePercent(
  targetDate: String,
  targetStageIndex: Int, // -1 for pre-repair
  preRepairWorkDays: List<TaskStageWorkDay>,
  stages: List<TaskStage>,
): RepairDatePercentBounds {
  val cleanTarget = normalizeDdMmYyyyOrEmpty(targetDate)
  if (cleanTarget.isEmpty()) return RepairDatePercentBounds()
  val targetSortKey = ddMmYyyySortKey(cleanTarget)
  val points = collectRepairTimedPercentPoints(preRepairWorkDays, stages)
  var minPct: Double? = null
  var minDate: String? = null
  var maxPct: Double? = null
  var maxDate: String? = null
  points.forEach { pt ->
    if (pt.date == cleanTarget && pt.phaseOrder == targetStageIndex) return@forEach
    val isBefore = pt.sortKey < targetSortKey || (pt.sortKey == targetSortKey && pt.phaseOrder < targetStageIndex)
    val isAfter = pt.sortKey > targetSortKey || (pt.sortKey == targetSortKey && pt.phaseOrder > targetStageIndex)
    if (isBefore && (minPct == null || pt.percent >= minPct!!)) {
      minPct = pt.percent
      minDate = pt.date
    }
    if (isAfter && (maxPct == null || pt.percent <= maxPct!!)) {
      maxPct = pt.percent
      maxDate = pt.date
    }
  }
  return RepairDatePercentBounds(minPct, minDate, maxPct, maxDate)
}

fun validateMonotonicRepairTaskPercents(
  preRepairWorkDays: List<TaskStageWorkDay>,
  stages: List<TaskStage>,
): String? {
  val points = collectRepairTimedPercentPoints(preRepairWorkDays, stages)
  var prevBest: RepairTimedPercentPoint? = null
  points.forEach { pt ->
    val prev = prevBest
    if (prev != null && pt.percent + 1e-6 < prev.percent) {
      return "El porcentaje del ${pt.date} (${formatRepairPctForMsg(pt.percent)}%) no puede ser menor al de la fecha anterior ${prev.date} (${formatRepairPctForMsg(prev.percent)}%)."
    }
    prevBest = pt
  }
  // Check dateless stage calibratedPercent against earlier stages' calibrated percents as fallback
  var latestPct: Double? = null
  var latestLabel = ""
  normalizeStageWorkDays(preRepairWorkDays).forEach { wd ->
    val pct = normalizeOptionalPercent(wd.calibratedPercent)
    if (pct != null && (latestPct == null || pct >= latestPct!!)) {
      latestPct = pct
      latestLabel = wd.date
    }
  }
  stages.forEach { stage ->
    val wds = normalizeStageWorkDays(stage.workDays)
    val effDate = when {
      stage.completed && stage.completedDate.isNotBlank() -> normalizeDdMmYyyyOrEmpty(stage.completedDate)
      wds.isNotEmpty() -> wds.last().date
      else -> ""
    }
    val stPct = normalizeOptionalPercent(stage.calibratedPercent)
    if (effDate.isBlank() && stPct != null) {
      if (latestPct != null && stPct + 1e-6 < latestPct!!) {
        return "El porcentaje de \"${stage.name}\" (${formatRepairPctForMsg(stPct)}%) no puede ser menor al de la fecha anterior $latestLabel (${formatRepairPctForMsg(latestPct!!)}%)."
      }
      latestPct = stPct
      latestLabel = stage.name
    }
  }
  return null
}

fun resolvedRepairDateCalibratedPercent(task: ProjectTask): Double? {
  val points = collectRepairTimedPercentPoints(task.preRepairWorkDays, task.stages)
  if (points.isNotEmpty()) return points.last().percent
  return task.stages.mapNotNull { normalizeOptionalPercent(it.calibratedPercent) }.lastOrNull()
}

fun resolvedRepairReportedPercent(task: ProjectTask): Double =
  normalizeOptionalPercent(task.calibratedProgressPercent)
    ?: resolvedRepairDateCalibratedPercent(task)
    ?: task.progressPercent.toDouble().coerceIn(0.0, 100.0)

fun normalizeStageWorkDays(workDays: List<TaskStageWorkDay>): List<TaskStageWorkDay> {
  if (workDays.isEmpty()) return emptyList()
  val byDate = linkedMapOf<String, TaskStageWorkDay>()
  workDays.forEach { entry ->
    val cleanDate = normalizeDdMmYyyyOrEmpty(entry.date)
    if (cleanDate.isNotEmpty()) {
      val cleanNote = entry.note.trim().take(200)
      val existing = byDate[cleanDate]
      byDate[cleanDate] = TaskStageWorkDay(
        date = cleanDate,
        note = cleanNote.ifBlank { existing?.note.orEmpty() },
        calibratedPercent = normalizeOptionalPercent(entry.calibratedPercent) ?: existing?.calibratedPercent,
      )
    }
  }
  return byDate.values
    .sortedWith(compareBy<TaskStageWorkDay> { ddMmYyyySortKey(it.date) }.thenBy { it.date })
    .take(60)
}

fun normalizeTaskStagesForSave(
  stages: List<TaskStage>,
  defaultDate: String = todayDdMmYyyy(),
): List<TaskStage> {
  val fallbackDate = normalizeDdMmYyyyOrEmpty(defaultDate).ifBlank { todayDdMmYyyy() }.take(32)
  return stages.take(30).map { stage ->
    val cleanDate = if (stage.completed) {
      normalizeDdMmYyyyOrEmpty(stage.completedDate).ifBlank { fallbackDate }.take(32)
    } else {
      ""
    }
    stage.copy(
      stageId = stage.stageId.ifBlank { UUID.randomUUID().toString().take(12) },
      name = stage.name.trim().take(80),
      completedDate = cleanDate,
      plannedDate = normalizeDdMmYyyyOrEmpty(stage.plannedDate).take(32),
      workDays = normalizeStageWorkDays(stage.workDays),
      calibratedPercent = normalizeOptionalPercent(stage.calibratedPercent),
    )
  }
}

object TurbineRangeGenerator {
  const val MAX_BATCH_COUNT = 200

  fun generateNames(
    prefix: String,
    start: Int,
    end: Int,
    minDigits: Int = 2,
  ): List<String> {
    val cleanPrefix = prefix.trimEnd().let { trimmed ->
      if (prefix.endsWith(" ")) "$trimmed " else trimmed
    }
    val step = if (start <= end) 1 else -1
    val result = mutableListOf<String>()
    var current = start
    while (true) {
      val padded = if (current >= 0) {
        current.toString().padStart(minDigits.coerceIn(1, 4), '0')
      } else {
        current.toString()
      }
      result.add("$cleanPrefix$padded".trim())
      if (current == end || result.size >= MAX_BATCH_COUNT) break
      current += step
    }
    return result
  }

  fun createStagesFromNames(names: List<String>): List<TaskStage> =
    names
      .map { it.trim() }
      .filter { it.isNotEmpty() }
      .take(30)
      .map { name ->
        TaskStage(
          stageId = UUID.randomUUID().toString().take(12),
          name = name.take(80),
          completed = false,
        )
      }
}

object DefaultFieldPresets {
  val cleaningParts = listOf(
    "Pala A",
    "Pala B",
    "Pala C",
    "Nacelle Lado Superior",
    "Nacelle Lado Derecho",
    "Nacelle Lado Izquierdo",
    "Nacelle Lado inferior",
    "Nacelle Lado Trasero",
    "Hub",
    "Torre",
  )

  val defaultCleaningSelection = cleaningParts

  val repairStages = listOf(
    "Inspección y lijado",
    "Laminado estructural",
    "Masilla y perfilado",
    "Pintura / Gelcoat",
  )

  val bladeOptions = listOf("Pala A", "Pala B", "Pala C")
}

enum class InventoryCategory(
  val label: String,
  val shortLabel: String,
) {
  CONSUMIBLES("Consumibles", "Consumibles"),
  HERRAMIENTAS("Herramientas", "Herramientas"),
  ACCESORIOS("Accesorios", "Accesorios"),
  EPP("EPP", "EPP"),
  EQUIPO_COMPUTACIONAL("Equipo computacional", "Computacional"),
  REPUESTO_OTRO("Repuesto / Otro", "Repuesto / Otro");

  companion object {
    fun fromRaw(raw: String): InventoryCategory =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: REPUESTO_OTRO
  }
}

enum class InventoryUnit(
  val code: String,
  val label: String,
  val shortLabel: String,
) {
  UNID("Unid", "Unid", "Unid"),
  PAR("Par", "Par", "Par"),
  CAJA("Caja", "Caja", "Caja"),
  ROLLO("Rollo", "Rollo", "Rollo"),
  KG("kg", "kg", "kg"),
  LT("lt", "lt", "lt"),
  M("m", "m", "m"),
  M2("m2", "m² (metro cuadrado)", "m²"),
  SET("set", "set", "set");

  companion object {
    fun fromRaw(raw: String?): InventoryUnit {
      val clean = raw.orEmpty().trim().lowercase(Locale.ROOT)
      if (clean == "m²" || clean == "metro cuadrado") return M2
      return entries.firstOrNull { it.code.lowercase(Locale.ROOT) == clean || it.name.lowercase(Locale.ROOT) == clean } ?: UNID
    }
  }
}

enum class InventoryArea(
  val rawValue: String,
  val label: String,
) {
  BODEGA("Bodega", "Bodega"),
  PROYECTO("Proyecto", "Proyecto"),
  ADMINISTRACION("Administración", "Administración"),
  PREVENCION_RIESGOS("Prevencion de Riesgos", "Prevención de Riesgos"),
  GERENCIA("Gerencia", "Gerencia"),
  TI("TI", "TI");

  companion object {
    fun fromRaw(raw: String?): InventoryArea {
      val clean = raw.orEmpty().trim().lowercase(Locale.ROOT)
      if (clean.isBlank()) return BODEGA
      return when (clean) {
        "bodega" -> BODEGA
        "proyecto" -> PROYECTO
        "administración", "administracion" -> ADMINISTRACION
        "prevencion de riesgos", "prevención de riesgos" -> PREVENCION_RIESGOS
        "gerencia" -> GERENCIA
        "ti" -> TI
        else -> BODEGA
      }
    }
  }
}

enum class InventoryCondition(
  val rawValue: String,
  val label: String,
) {
  NUEVO("NUEVO", "Nuevo"),
  BUENO("BUENO", "Bueno"),
  REGULAR("REGULAR", "Regular"),
  CON_OBSERVACION("CON_OBSERVACION", "Con Observación"),
  DANADO("DANADO", "Dañado");

  companion object {
    fun fromRaw(raw: String?): InventoryCondition? {
      val clean = raw.orEmpty().trim().uppercase(Locale.ROOT)
      if (clean.isBlank()) return null
      return entries.firstOrNull { it.name == clean || it.rawValue == clean || it.label.equals(raw?.trim(), ignoreCase = true) }
    }
  }
}

enum class InventoryControlType(
  val rawValue: String,
  val label: String,
) {
  NORMAL("NORMAL", "Normal"),
  CONTROLADO("CONTROLADO", "Controlado");

  companion object {
    fun fromRaw(raw: String?): InventoryControlType {
      val clean = raw.orEmpty().trim().uppercase(Locale.ROOT)
      return if (clean == "CONTROLADO") CONTROLADO else NORMAL
    }
  }
}

enum class InventoryControlReason(
  val rawValue: String,
  val label: String,
) {
  NONE("", "General"),
  STOCK("STOCK", "Stock bajo"),
  MAINTENANCE("MAINTENANCE", "Mantenimiento / Estado"),
  BOTH("BOTH", "Stock y Mantenimiento");

  companion object {
    fun fromRaw(raw: String?): InventoryControlReason {
      val clean = raw.orEmpty().trim().uppercase(Locale.ROOT)
      return entries.firstOrNull { it.rawValue == clean || it.name == clean } ?: NONE
    }
  }
}

enum class InventoryMovementType(
  val rawValue: String,
  val label: String,
) {
  INGRESO("INGRESO", "Ingreso"),
  EGRESO("EGRESO", "Egreso"),
  DEVOLUCION("DEVOLUCION", "Devolución");

  companion object {
    fun fromRaw(raw: String?): InventoryMovementType {
      val clean = raw.orEmpty().trim().uppercase(Locale.ROOT)
      return entries.firstOrNull { it.name == clean || it.rawValue == clean } ?: INGRESO
    }
  }
}

enum class InventoryDestinationType(
  val rawValue: String,
  val label: String,
) {
  BODEGA("BODEGA", "Bodega"),
  PROYECTO("PROYECTO", "Proyecto"),
  OTRO("OTRO", "Otro");

  companion object {
    fun fromRaw(raw: String?): InventoryDestinationType {
      val clean = raw.orEmpty().trim().uppercase(Locale.ROOT)
      return entries.firstOrNull { it.name == clean || it.rawValue == clean } ?: BODEGA
    }
  }
}

enum class InventoryIngresoReason(
  val rawValue: String,
  val label: String,
) {
  COMPRA("COMPRA", "Compra / Reposición"),
  DEVOLUCION_PROYECTO("DEVOLUCION_PROYECTO", "Devolución proyecto"),
  CONTEO_INICIAL("CONTEO_INICIAL", "Carga inicial"),
  AJUSTE_TRASPASO("AJUSTE_TRASPASO", "Ajuste / Traspaso");

  companion object {
    fun fromRaw(raw: String?): InventoryIngresoReason {
      val clean = raw.orEmpty().trim().uppercase(Locale.ROOT)
      return entries.firstOrNull { it.rawValue == clean || it.name == clean } ?: COMPRA
    }
  }
}

enum class InventoryEgresoReason(
  val rawValue: String,
  val label: String,
  val defaultDestination: InventoryDestinationType,
) {
  DESPACHO_PROYECTO("DESPACHO_PROYECTO", "Despacho a proyecto", InventoryDestinationType.PROYECTO),
  VENTA("VENTA", "Venta", InventoryDestinationType.OTRO),
  DEVOLUCION_PROVEEDOR("DEVOLUCION_PROVEEDOR", "Devolución a proveedor", InventoryDestinationType.OTRO),
  BAJA_MERMA("BAJA_MERMA", "Baja / Merma", InventoryDestinationType.OTRO),
  OTRO("OTRO", "Otro egreso", InventoryDestinationType.OTRO);

  companion object {
    fun fromRaw(raw: String?): InventoryEgresoReason {
      val clean = raw.orEmpty().trim().uppercase(Locale.ROOT)
      return entries.firstOrNull { it.rawValue == clean || it.name == clean } ?: DESPACHO_PROYECTO
    }
  }
}

enum class ProjectInventoryOrigin(
  val rawValue: String,
  val label: String,
  val shortBadge: String,
) {
  BODEGA_DESPACHO("BODEGA_DESPACHO", "Despacho Bodega Central", "Bodega"),
  BODEGA_SIN_DESCUENTO("BODEGA_SIN_DESCUENTO", "Bodega (sin descontar Central)", "Bodega s/desc"),
  COMPRA_DIRECTA("COMPRA_DIRECTA", "Compra directa a proyecto", "Compra directa");

  companion object {
    fun fromRaw(raw: String?): ProjectInventoryOrigin {
      val clean = raw.orEmpty().trim().uppercase(Locale.ROOT)
      return entries.firstOrNull { it.rawValue == clean || it.name == clean } ?: BODEGA_DESPACHO
    }
  }
}

data class InventoryExcelExportOptions(
  val includeSummary: Boolean = true,
  val includeWarehouseStock: Boolean = true,
  val includeZeroStockItems: Boolean = true,
  val includeMovements: Boolean = true,
  val movementsLast30DaysOnly: Boolean = false,
  val includeProjectInventory: Boolean = true,
  val includeConsumables: Boolean = true,
  val selectedProjectId: String = "", // "" = Todos los proyectos
) {
  val hasAnySectionSelected: Boolean
    get() = includeSummary || includeWarehouseStock || includeMovements || includeProjectInventory || includeConsumables
}

enum class InventoryRequestStatus(
  val rawValue: String,
  val label: String,
) {
  PENDING("PENDING", "Pendiente"),
  APPROVED_DISPATCHED("APPROVED_DISPATCHED", "Aprobada y despachada"),
  PARTIAL_DISPATCHED("PARTIAL_DISPATCHED", "Despacho parcial"),
  REJECTED("REJECTED", "Rechazada");

  companion object {
    fun fromRaw(raw: String?): InventoryRequestStatus {
      val clean = raw.orEmpty().trim().uppercase(Locale.ROOT)
      return entries.firstOrNull { it.name == clean || it.rawValue == clean } ?: PENDING
    }
  }
}

data class InventoryAlertStatus(
  val isOutOfStock: Boolean = false,
  val isLowStock: Boolean = false,
  val isExpired: Boolean = false,
  val isExpiringSoon: Boolean = false,
  val daysUntilExpiry: Long? = null,
  val isDamaged: Boolean = false,
  val needsAttentionCondition: Boolean = false,
  val isControlledAttention: Boolean = false,
) {
  val hasAnyAlert: Boolean
    get() = isOutOfStock || isLowStock || isExpired || isExpiringSoon || needsAttentionCondition || isControlledAttention
}

private fun parseIsoDateToEpochDay(isoDate: String?): Long? {
  val clean = isoDate.orEmpty().trim()
  if (!clean.matches(Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$"))) return null
  val parts = clean.split("-")
  val year = parts[0].toIntOrNull() ?: return null
  val month = parts[1].toIntOrNull() ?: return null
  val day = parts[2].toIntOrNull() ?: return null
  val cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
    clear()
    set(year, month - 1, day, 0, 0, 0)
  }
  return kotlin.math.floor(cal.timeInMillis.toDouble() / 86_400_000.0).toLong()
}

fun todayIsoDateKeyUtc(): String {
  val cal = java.util.Calendar.getInstance()
  return String.format(
    Locale.US,
    "%04d-%02d-%02d",
    cal.get(java.util.Calendar.YEAR),
    cal.get(java.util.Calendar.MONTH) + 1,
    cal.get(java.util.Calendar.DAY_OF_MONTH),
  )
}

fun evaluateInventoryItemAlerts(
  item: InventoryItem,
  todayIso: String = todayIsoDateKeyUtc(),
): InventoryAlertStatus {
  val qty = item.quantity.coerceAtLeast(0.0)
  val minStock = item.minStock.coerceAtLeast(0.0)
  val outOfStock = qty <= 0.0
  val lowStock = !outOfStock && minStock > 0.0 && qty <= minStock

  val alertDays = item.expiryAlertDays.coerceIn(1, 365)
  val todayEpoch = parseIsoDateToEpochDay(todayIso)
  val expiryEpoch = parseIsoDateToEpochDay(item.expiryDate)
  val daysLeft = if (todayEpoch != null && expiryEpoch != null) (expiryEpoch - todayEpoch) else null
  val isExpired = daysLeft != null && daysLeft < 0L
  val isExpiringSoon = daysLeft != null && daysLeft in 0L..alertDays.toLong()

  val cond = item.resolvedCondition
  val isDamaged = cond == InventoryCondition.DANADO
  val needsConditionAttention = cond == InventoryCondition.REGULAR ||
    cond == InventoryCondition.CON_OBSERVACION ||
    cond == InventoryCondition.DANADO
  val isControlled = item.resolvedControlType == InventoryControlType.CONTROLADO
  val controlledAttention = isControlled && (outOfStock || lowStock || isExpired || isExpiringSoon || needsConditionAttention)

  return InventoryAlertStatus(
    isOutOfStock = outOfStock,
    isLowStock = lowStock,
    isExpired = isExpired,
    isExpiringSoon = isExpiringSoon,
    daysUntilExpiry = daysLeft,
    isDamaged = isDamaged,
    needsAttentionCondition = needsConditionAttention,
    isControlledAttention = controlledAttention,
  )
}

fun formatInventoryQuantity(qty: Double): String {
  val clamped = qty.coerceAtLeast(0.0)
  val rounded = kotlin.math.round(clamped * 100.0) / 100.0
  val asInt = kotlin.math.round(rounded).toLong()
  if (kotlin.math.abs(rounded - asInt.toDouble()) < 1e-6) {
    return asInt.toString()
  }
  return String.format(Locale.US, "%.2f", rounded)
    .trimEnd('0')
    .trimEnd('.')
}

@Keep
@IgnoreExtraProperties
data class InventoryItem(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val name: String = "",
  val code: String = "",
  val category: String = InventoryCategory.CONSUMIBLES.name,
  val quantity: Double = 0.0,
  val unit: String = InventoryUnit.UNID.code,
  val brand: String = "",
  val area: String = InventoryArea.BODEGA.rawValue,
  val location: String = "",
  val groupName: String = "",
  val condition: String = "",
  val controlType: String = InventoryControlType.NORMAL.rawValue,
  val controlReason: String = "",
  val minStock: Double = 0.0,
  val manufacturingDate: String = "",
  val expiryDate: String = "",
  val expiryAlertDays: Int = 30,
  val photoUrl: String = "",
  val notes: String = "",
  val createdByEmail: String = "",
  val updatedByEmail: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val hasPendingWrites: Boolean = false,
) {
  @get:Exclude
  val resolvedCategory: InventoryCategory
    get() = InventoryCategory.fromRaw(category)

  @get:Exclude
  val resolvedUnit: InventoryUnit
    get() = InventoryUnit.fromRaw(unit)

  @get:Exclude
  val resolvedArea: InventoryArea
    get() = InventoryArea.fromRaw(area)

  @get:Exclude
  val supportsCondition: Boolean
    get() = resolvedCategory != InventoryCategory.CONSUMIBLES

  @get:Exclude
  val resolvedCondition: InventoryCondition?
    get() = if (!supportsCondition) null else (InventoryCondition.fromRaw(condition) ?: InventoryCondition.BUENO)

  @get:Exclude
  val resolvedControlType: InventoryControlType
    get() = InventoryControlType.fromRaw(controlType)

  @get:Exclude
  val resolvedControlReason: InventoryControlReason
    get() = InventoryControlReason.fromRaw(controlReason)
}

@Keep
@IgnoreExtraProperties
data class ProjectInventoryItem(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val projectId: String = "",
  val projectName: String = "",
  val projectCode: String = "",
  val inventoryItemId: String = "",
  val name: String = "",
  val code: String = "",
  val category: String = InventoryCategory.CONSUMIBLES.name,
  val quantity: Double = 0.0,
  val unit: String = InventoryUnit.UNID.code,
  val brand: String = "",
  val photoUrl: String = "",
  val condition: String = "",
  val controlType: String = InventoryControlType.NORMAL.rawValue,
  val controlReason: String = "",
  val manufacturingDate: String = "",
  val expiryDate: String = "",
  val expiryAlertDays: Int = 30,
  val notes: String = "",
  val originType: String = ProjectInventoryOrigin.BODEGA_DESPACHO.rawValue,
  val documentRef: String = "",
  val supplierName: String = "",
  val reconciledWithWarehouse: Boolean = false,
  val memberEmails: List<String> = emptyList(),
  val editorEmails: List<String> = emptyList(),
  val bodegueroEmails: List<String> = emptyList(),
  val supervisorEmails: List<String> = emptyList(),
  val adminEmails: List<String> = emptyList(),
  val lastMovementId: String = "",
  val updatedByEmail: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val hasPendingWrites: Boolean = false,
) {
  @get:Exclude
  val resolvedCategory: InventoryCategory
    get() = InventoryCategory.fromRaw(category)

  @get:Exclude
  val resolvedUnit: InventoryUnit
    get() = InventoryUnit.fromRaw(unit)

  @get:Exclude
  val resolvedCondition: InventoryCondition?
    get() = if (resolvedCategory == InventoryCategory.CONSUMIBLES) null else (InventoryCondition.fromRaw(condition) ?: InventoryCondition.BUENO)

  @get:Exclude
  val resolvedControlType: InventoryControlType
    get() = InventoryControlType.fromRaw(controlType)

  @get:Exclude
  val resolvedOrigin: ProjectInventoryOrigin
    get() = ProjectInventoryOrigin.fromRaw(originType)
}

@Keep
@IgnoreExtraProperties
data class InventoryMovement(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val movementType: String = InventoryMovementType.INGRESO.rawValue,
  val inventoryItemId: String = "",
  val itemName: String = "",
  val itemCode: String = "",
  val itemCategory: String = InventoryCategory.CONSUMIBLES.name,
  val unit: String = InventoryUnit.UNID.code,
  val brand: String = "",
  val quantity: Double = 0.0,
  val destinationType: String = InventoryDestinationType.BODEGA.rawValue,
  val movementReason: String = "",
  val originType: String = "",
  val affectWarehouseStock: Boolean = true,
  val documentRef: String = "",
  val counterparty: String = "",
  val projectId: String = "",
  val projectName: String = "",
  val projectCode: String = "",
  val destinationDetail: String = "",
  val returnToTarget: String = "",
  val previousCondition: String = "",
  val newCondition: String = "",
  val relatedRequestId: String = "",
  val notes: String = "",
  val performedByEmail: String = "",
  val performedByName: String = "",
  val createdAtMillis: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  @get:Exclude
  val resolvedMovementType: InventoryMovementType
    get() = InventoryMovementType.fromRaw(movementType)

  @get:Exclude
  val resolvedDestinationType: InventoryDestinationType
    get() = InventoryDestinationType.fromRaw(destinationType)

  @get:Exclude
  val resolvedCategory: InventoryCategory
    get() = InventoryCategory.fromRaw(itemCategory)

  @get:Exclude
  val resolvedUnit: InventoryUnit
    get() = InventoryUnit.fromRaw(unit)

  @get:Exclude
  val resolvedReasonLabel: String
    get() = when (movementReason.trim().uppercase(Locale.ROOT)) {
      "COMPRA" -> "Compra"
      "DEVOLUCION_PROYECTO" -> "Devolución proyecto"
      "CONTEO_INICIAL" -> "Carga inicial"
      "AJUSTE_TRASPASO" -> "Ajuste / Traspaso"
      "DESPACHO_PROYECTO" -> "Despacho a proyecto"
      "VENTA" -> "Venta"
      "DEVOLUCION_PROVEEDOR" -> "Dev. a proveedor"
      "BAJA_MERMA" -> "Baja / Merma"
      "COMPRA_DIRECTA_PROYECTO" -> "Compra directa proyecto"
      "BODEGA_SIN_DESCUENTO" -> "Bodega s/desc"
      "CONSUMO_PROYECTO" -> "Consumo proyecto"
      "OTRO" -> "Otro"
      else -> resolvedMovementType.label
    }
}

@Keep
@IgnoreExtraProperties
data class InventoryRequestLine(
  val id: String = "",
  val isNewItemRequest: Boolean = false,
  val inventoryItemId: String = "",
  val name: String = "",
  val code: String = "",
  val category: String = InventoryCategory.CONSUMIBLES.name,
  val unit: String = InventoryUnit.UNID.code,
  val brand: String = "",
  val requestedQty: Double = 1.0,
  val approvedQty: Double = 0.0,
  val notes: String = "",
) {
  @get:Exclude
  val resolvedCategory: InventoryCategory
    get() = InventoryCategory.fromRaw(category)

  @get:Exclude
  val resolvedUnit: InventoryUnit
    get() = InventoryUnit.fromRaw(unit)

  fun toMap(): Map<String, Any> = mapOf(
    "id" to id.trim().take(64),
    "isNewItemRequest" to isNewItemRequest,
    "inventoryItemId" to inventoryItemId.trim().take(128),
    "name" to name.trim().take(80),
    "code" to code.trim().take(40),
    "category" to resolvedCategory.name,
    "unit" to resolvedUnit.code,
    "brand" to brand.trim().take(60),
    "requestedQty" to requestedQty.coerceIn(0.01, 1_000_000.0),
    "approvedQty" to approvedQty.coerceIn(0.0, 1_000_000.0),
    "notes" to notes.trim().take(200),
  )
}

@Keep
@IgnoreExtraProperties
data class InventoryRequest(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val projectId: String = "",
  val projectName: String = "",
  val projectCode: String = "",
  val turbineNumber: String = "",
  val memberEmails: List<String> = emptyList(),
  val editorEmails: List<String> = emptyList(),
  val bodegueroEmails: List<String> = emptyList(),
  val supervisorEmails: List<String> = emptyList(),
  val adminEmails: List<String> = emptyList(),
  val requesterEmail: String = "",
  val requesterName: String = "",
  val requesterRole: String = "",
  val status: String = InventoryRequestStatus.PENDING.rawValue,
  val lines: List<InventoryRequestLine> = emptyList(),
  val notes: String = "",
  val resolvedByEmail: String = "",
  val resolvedByName: String = "",
  val resolvedByRole: String = "",
  val resolutionNote: String = "",
  val requestedAtMillis: Long = 0L,
  val resolvedAtMillis: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val hasPendingWrites: Boolean = false,
) {
  @get:Exclude
  val resolvedStatus: InventoryRequestStatus
    get() = InventoryRequestStatus.fromRaw(status)
}

@Keep
@IgnoreExtraProperties
data class InventoryBrand(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val name: String = "",
  val nameLower: String = "",
  val createdByEmail: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

fun normalizeConsumableAssignedStages(raw: List<String>): List<String> =
  raw.map { it.trim().take(80) }
    .filter { it.isNotBlank() }
    .distinctBy { it.lowercase(Locale.ROOT) }
    .take(20)

data class ConsumableAssignableScope(
  val categoryTitle: String,
  val itemSingular: String,
  val options: List<String>,
)

fun resolveConsumableAssignableScope(
  project: Project?,
  projectTasks: List<ProjectTask> = emptyList(),
): ConsumableAssignableScope {
  val taskStageNames = projectTasks
    .flatMap { it.stages }
    .mapNotNull { st -> st.name.trim().take(80).takeIf { it.isNotBlank() } }
  val (title, singular, defaults) = when (project?.resolvedType) {
    ProjectType.LIMPIEZA -> Triple(
      "Partes de la turbina",
      "Parte",
      DefaultFieldPresets.cleaningParts,
    )
    ProjectType.REPARACION -> Triple(
      "Etapas de reparación",
      "Etapa",
      DefaultFieldPresets.repairStages,
    )
    else -> Triple(
      "Etapas / Procesos",
      "Etapa",
      DefaultFieldPresets.repairStages,
    )
  }
  val merged = (taskStageNames + defaults)
    .map { it.trim().take(80) }
    .filter { it.isNotBlank() }
    .distinctBy { it.lowercase(Locale.ROOT) }
  return ConsumableAssignableScope(
    categoryTitle = title,
    itemSingular = singular,
    options = merged,
  )
}

@Keep
@IgnoreExtraProperties
data class ConsumableUsageEntry(
  val id: String = "",
  val dateKey: String = "",
  val displayDate: String = "",
  val quantity: Double = 0.0,
  val unit: String = InventoryUnit.UNID.code,
  val processName: String = "",
  val assignedStages: List<String> = emptyList(),
  val note: String = "",
  val recordedByEmail: String = "",
  val recordedByName: String = "",
  val createdAtMillis: Long = 0L,
) {
  @get:Exclude
  val resolvedUnit: InventoryUnit
    get() = InventoryUnit.fromRaw(unit)

  @get:Exclude
  val resolvedAssignedLabels: List<String>
    get() {
      val clean = normalizeConsumableAssignedStages(assignedStages)
      if (clean.isNotEmpty()) return clean
      val raw = processName.trim()
      return if (raw.isBlank()) emptyList() else listOf(raw)
    }

  fun toMap(): Map<String, Any> = buildMap {
    val cleanStages = normalizeConsumableAssignedStages(assignedStages)
    val cleanProcess = processName.trim().ifBlank { cleanStages.joinToString(" · ") }.take(80)
    put("id", id.trim().take(64))
    put("dateKey", dateKey.trim().take(16))
    put("displayDate", displayDate.trim().take(24))
    put("quantity", quantity.coerceAtLeast(0.0))
    put("unit", InventoryUnit.fromRaw(unit).code)
    put("processName", cleanProcess)
    if (cleanStages.isNotEmpty()) put("assignedStages", cleanStages)
    val cleanNote = note.trim().take(160)
    if (cleanNote.isNotEmpty()) put("note", cleanNote)
    put("recordedByEmail", recordedByEmail.trim().lowercase(Locale.ROOT).take(120))
    put("recordedByName", recordedByName.trim().take(100))
    put("createdAtMillis", createdAtMillis)
  }
}

@Keep
@IgnoreExtraProperties
data class ConsumableListLineItem(
  val id: String = "",
  val seqOrder: Int = 1,
  val inventoryItemId: String = "",
  val name: String = "",
  val code: String = "",
  val brand: String = "",
  val photoUrl: String = "",
  val unit: String = InventoryUnit.UNID.code,
  val assignedStages: List<String> = emptyList(),
  val logs: List<ConsumableUsageEntry> = emptyList(),
) {
  @get:Exclude
  val resolvedUnit: InventoryUnit
    get() = InventoryUnit.fromRaw(unit)

  @get:Exclude
  val resolvedAssignedStages: List<String>
    get() = normalizeConsumableAssignedStages(assignedStages)

  @get:Exclude
  val totalConsumed: Double
    get() = logs.sumOf { it.quantity.coerceAtLeast(0.0) }

  fun toMap(): Map<String, Any> = buildMap {
    put("id", id.trim().take(64))
    put("seqOrder", seqOrder.coerceAtLeast(1))
    put("inventoryItemId", inventoryItemId.trim().take(128))
    put("name", name.trim().take(80))
    put("code", code.trim().take(40))
    put("brand", brand.trim().take(60))
    put("photoUrl", photoUrl.trim().take(25_000))
    put("unit", InventoryUnit.fromRaw(unit).code)
    val cleanStages = normalizeConsumableAssignedStages(assignedStages)
    if (cleanStages.isNotEmpty()) put("assignedStages", cleanStages)
    put("logs", logs.take(250).map { it.toMap() })
  }
}

@Keep
@IgnoreExtraProperties
data class ConsumableList(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val projectId: String = "",
  val projectName: String = "",
  val projectCode: String = "",
  val turbineNumber: String = "",
  val name: String = "",
  val memberEmails: List<String> = emptyList(),
  val editorEmails: List<String> = emptyList(),
  val bodegueroEmails: List<String> = emptyList(),
  val supervisorEmails: List<String> = emptyList(),
  val adminEmails: List<String> = emptyList(),
  val items: List<ConsumableListLineItem> = emptyList(),
  val draft: Boolean = false,
  val deleted: Boolean = false,
  val createdByEmail: String = "",
  val updatedByEmail: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val hasPendingWrites: Boolean = false,
) {
  @get:Exclude
  val isDraftList: Boolean
    get() = draft
}

@Keep
@IgnoreExtraProperties
data class ConsumableTemplateItem(
  val name: String = "",
  val unit: String = InventoryUnit.UNID.code,
  val code: String = "",
  val brand: String = "",
) {
  @get:Exclude
  val resolvedUnit: InventoryUnit
    get() = InventoryUnit.fromRaw(unit)

  fun toMap(): Map<String, Any> = mapOf(
    "name" to name.trim().take(80),
    "unit" to InventoryUnit.fromRaw(unit).code,
    "code" to code.trim().take(40),
    "brand" to brand.trim().take(60),
  )
}

@Keep
@IgnoreExtraProperties
data class ConsumableTemplate(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val name: String = "",
  val description: String = "",
  val categoryLabel: String = "",
  val items: List<ConsumableTemplateItem> = emptyList(),
  val createdByEmail: String = "",
  val updatedByEmail: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val isBuiltIn: Boolean = false,
)

data class ConsumableDailyDraftInput(
  val lineItemId: String,
  val quantity: Double,
  val processName: String = "",
  val assignedStages: List<String> = emptyList(),
  val note: String = "",
)

val BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE: ConsumableTemplate = ConsumableTemplate(
  id = "builtin_coretec_palas",
  name = "Estándar Palas / Laminación",
  description = "Planilla estándar de consumibles para reparación de palas (37 ítems).",
  categoryLabel = "Laminación",
  isBuiltIn = true,
  items = listOf(
    ConsumableTemplateItem("Peel ply 450mm", "m"),
    ConsumableTemplateItem("Breather Fab 400mm 150g", "m"),
    ConsumableTemplateItem("Release", "m"),
    ConsumableTemplateItem("TX 1199gms ancho 630mm", "m"),
    ConsumableTemplateItem("Biax 600grm", "m"),
    ConsumableTemplateItem("BIAX 1200 grm br 60mm", "m"),
    ConsumableTemplateItem("UD 600 grms 600mm", "m"),
    ConsumableTemplateItem("Fibra Curada Biax 600", "m"),
    ConsumableTemplateItem("NYLON PIPE 8MM", "m"),
    ConsumableTemplateItem("Rodillos aireadores", "Unid"),
    ConsumableTemplateItem("Lija 125 diam 60 gra sin agujeros", "Caja"),
    ConsumableTemplateItem("Lija 150 diam 60 gra con agujeros", "Caja"),
    ConsumableTemplateItem("Platos de respaldo lijas 125mm", "Unid"),
    ConsumableTemplateItem("Espátulas plásticas 400mm X 100mm", "Unid"),
    ConsumableTemplateItem("Espátulas plásticas 150mm X 100mm", "Unid"),
    ConsumableTemplateItem("BAGGINS FILM PA 1350mm 50MY", "m"),
    ConsumableTemplateItem("SEALANT TAPE HIGH TEM", "m"),
    ConsumableTemplateItem("KIT TOP COAT 12 RAL7035 1KG", "set"),
    ConsumableTemplateItem("KIT TOP COAT 12 RAL3020 1KG", "set"),
    ConsumableTemplateItem("TOP COAT THINNER FAST 1KG", "Unid"),
    ConsumableTemplateItem("SIKAFORCE 800 RED", "Unid"),
    ConsumableTemplateItem("SIKAFORCE 818 L07 195gsm", "Unid"),
    ConsumableTemplateItem("AMPREG 30 1,26KG PACK FAST", "set"),
    ConsumableTemplateItem("Ampreg 30 R/H STD 1.26", "set"),
    ConsumableTemplateItem("Ampreg 30 R/H STD 4.66", "set"),
    ConsumableTemplateItem("Flash tape 50mm", "Rollo"),
    ConsumableTemplateItem("Flash tape 30mm", "Rollo"),
    ConsumableTemplateItem("Trajes tyveks", "Unid"),
    ConsumableTemplateItem("Guantes de nitrilo", "Caja"),
    ConsumableTemplateItem("Mangas pasteleras", "Unid"),
    ConsumableTemplateItem("Cinta de Papel", "Rollo"),
    ConsumableTemplateItem("Duko", "Unid"),
    ConsumableTemplateItem("Paños", "Unid"),
    ConsumableTemplateItem("Lija Disco 1000 Hoja", "Unid"),
    ConsumableTemplateItem("Guante Multiflex", "Par"),
    ConsumableTemplateItem("Disco de Corte", "Unid"),
    ConsumableTemplateItem("Plumones", "Unid"),
  ),
)

fun parseQuickConsumableTextLines(rawText: String): List<ConsumableTemplateItem> =
  rawText.lineSequence()
    .map { it.trim() }
    .filter { it.isNotBlank() }
    .mapNotNull { line ->
      val parts = line.split("|", ";", "\t")
      val cleanName = parts[0].trim().take(80)
      if (cleanName.isBlank()) return@mapNotNull null
      val rawUnit = parts.getOrNull(1)?.trim().orEmpty()
      val resolved = when (rawUnit.lowercase(Locale.ROOT)) {
        "mts", "metro", "metros" -> InventoryUnit.M.code
        "c/u", "cu", "und", "unidad", "unidades" -> InventoryUnit.UNID.code
        "cajas" -> InventoryUnit.CAJA.code
        "pares" -> InventoryUnit.PAR.code
        "rollos" -> InventoryUnit.ROLLO.code
        "kit", "kits" -> InventoryUnit.SET.code
        else -> if (rawUnit.isBlank()) InventoryUnit.UNID.code else InventoryUnit.fromRaw(rawUnit).code
      }
      ConsumableTemplateItem(name = cleanName, unit = resolved)
    }
    .take(80)
    .toList()

fun eligibleConsumableProjectsForUser(
  projects: List<Project>,
  capabilities: EffectiveUserCapabilities,
  emailLower: String,
  uid: String,
): List<Project> {
  val active = projects.filter { !it.deleted }
  val preview = capabilities.activePreview
  if (preview != null) {
    if (
      preview.simulatedRole == CollaboratorRole.VIEWER ||
      preview.simulatedRole == CollaboratorRole.BODEGUERO ||
      preview.simulatedAdminTier == AdminTier.CORPORATE
    ) {
      return emptyList()
    }
    return active
  }
  if (capabilities.isOfficialBodegueroOnly) return emptyList()
  if (capabilities.effectiveAdminTier == AdminTier.CORPORATE) return emptyList()
  val cleanEmail = emailLower.trim().lowercase(Locale.ROOT)
  return active.filter { p ->
    val role = p.roleFor(cleanEmail, uid)
    val tier = p.adminTierForEmail(cleanEmail)
    when (role) {
      CollaboratorRole.OWNER,
      CollaboratorRole.SUPERVISOR,
      CollaboratorRole.EDITOR -> true
      CollaboratorRole.BODEGUERO -> capabilities.isTemporaryBodeguero || capabilities.isAnyAdminEffective || capabilities.isAnySupervisorEffective
      CollaboratorRole.ADMIN -> tier != AdminTier.CORPORATE
      CollaboratorRole.VIEWER -> false
    }
  }
}

fun viewableConsumableProjectsForUser(
  projects: List<Project>,
  capabilities: EffectiveUserCapabilities,
  emailLower: String,
  uid: String,
): List<Project> {
  val active = projects.filter { !it.deleted }
  if (capabilities.isOfficialBodegueroOnly) return active
  if (capabilities.effectiveAdminTier == AdminTier.CORPORATE) return emptyList()
  val preview = capabilities.activePreview
  if (preview != null) {
    if (preview.simulatedRole == CollaboratorRole.VIEWER || preview.simulatedAdminTier == AdminTier.CORPORATE) {
      return emptyList()
    }
    return active
  }
  val editable = eligibleConsumableProjectsForUser(active, capabilities, emailLower, uid)
  val isMgr = capabilities.isBodegueroEffective || capabilities.isPlatinumEffective
  return if (isMgr) {
    (editable + active).distinctBy { it.id }
  } else {
    editable
  }
}

fun canUserAccessConsumableLists(
  projects: List<Project>,
  capabilities: EffectiveUserCapabilities,
  emailLower: String,
  uid: String,
): Boolean {
  val preview = capabilities.activePreview
  if (preview != null) {
    if (preview.simulatedRole == CollaboratorRole.VIEWER || preview.simulatedAdminTier == AdminTier.CORPORATE) {
      return false
    }
    return projects.any { !it.deleted }
  }
  if (capabilities.isOfficialBodegueroOnly) return projects.any { !it.deleted }
  if (capabilities.effectiveAdminTier == AdminTier.CORPORATE) return false
  return eligibleConsumableProjectsForUser(projects, capabilities, emailLower, uid).isNotEmpty()
}

data class ConsumablePromotionResult(
  val listName: String,
  val linkedLinesCount: Int,
  val deductedLinesCount: Int,
  val unlinkedLinesCount: Int,
  val totalUnitsDeducted: Double,
)

private fun normalizeConsumableMatchKey(raw: String): String =
  raw.trim()
    .lowercase(Locale.ROOT)
    .replace(Regex("\\s+"), " ")

fun autoMatchConsumableLineToInventory(
  line: ConsumableListLineItem,
  inventoryItems: List<InventoryItem>,
  projectInventoryItems: List<ProjectInventoryItem> = emptyList(),
): String {
  val activeCentral = inventoryItems.filter { it.id.isNotBlank() }
  val activeProjectIds = projectInventoryItems
    .filter { it.inventoryItemId.isNotBlank() }
    .map { it.inventoryItemId }
    .toSet()

  val existingId = line.inventoryItemId.trim()
  if (existingId.isNotBlank()) {
    if (existingId in activeProjectIds || activeCentral.any { it.id == existingId }) {
      return existingId
    }
  }

  val lineCode = normalizeConsumableMatchKey(line.code)
  val lineName = normalizeConsumableMatchKey(line.name)
  val lineBrand = normalizeConsumableMatchKey(line.brand)

  fun pickBest(candidates: List<InventoryItem>): String {
    if (candidates.isEmpty()) return ""
    val inProj = candidates.filter { it.id in activeProjectIds }
    val pool = inProj.ifEmpty { candidates }
    return pool.maxByOrNull { it.quantity }?.id.orEmpty()
  }

  if (lineCode.isNotBlank()) {
    val byCode = activeCentral.filter { normalizeConsumableMatchKey(it.code) == lineCode }
    val picked = pickBest(byCode)
    if (picked.isNotBlank()) return picked
  }

  if (lineName.isNotBlank()) {
    if (lineBrand.isNotBlank()) {
      val byNameAndBrand = activeCentral.filter {
        normalizeConsumableMatchKey(it.name) == lineName &&
          normalizeConsumableMatchKey(it.brand) == lineBrand
      }
      val picked = pickBest(byNameAndBrand)
      if (picked.isNotBlank()) return picked
    }
    val byExactName = activeCentral.filter { normalizeConsumableMatchKey(it.name) == lineName }
    val picked = pickBest(byExactName)
    if (picked.isNotBlank()) return picked
  }
  return ""
}

data class InventoryAccessProfile(
  val isWarehouseManager: Boolean,
  val isProjectUser: Boolean,
  val isOfficialBodegueroOnly: Boolean = false,
  val canAccessWarehouseCentralView: Boolean = isWarehouseManager,
  val canAccessProjectInventoryView: Boolean = isProjectUser,
  val hasSeparatedDualInventoryViews: Boolean = false,
  val canViewWarehouseStock: Boolean,
  val canEditWarehouse: Boolean,
  val canRegisterMovements: Boolean,
  val canApproveRequests: Boolean,
  val canDirectProjectEntry: Boolean = false,
  val canRequestViaCart: Boolean,
  val canAccessConsumableLists: Boolean,
  val canEditConsumableLists: Boolean = canAccessConsumableLists,
)

fun resolveInventoryAccessProfile(
  projects: List<Project>,
  capabilities: EffectiveUserCapabilities,
  emailLower: String,
  uid: String,
): InventoryAccessProfile {
  val activeProjects = projects.filter { !it.deleted }
  val preview = capabilities.activePreview
  if (preview != null) {
    val isCorp = preview.simulatedAdminTier == AdminTier.CORPORATE
    val isViewer = preview.simulatedRole == CollaboratorRole.VIEWER
    val isPlat = preview.simulatedAdminTier == AdminTier.PLATINUM
    val isBodOnly = preview.simulatedRole == CollaboratorRole.BODEGUERO
    val isGold = !isCorp && !isPlat && preview.simulatedRole == CollaboratorRole.ADMIN
    val isMgr = !isCorp && (isPlat || isBodOnly)
    val canProjView = !isCorp && !isViewer && !isBodOnly && activeProjects.isNotEmpty()
    val hasDual = isMgr && canProjView
    val canDirectProj = !isCorp && (isPlat || isBodOnly || isGold) && activeProjects.isNotEmpty()
    val canConsumablesView = !isCorp && !isViewer && activeProjects.isNotEmpty()
    val canConsumablesEdit = !isCorp && !isViewer && !isBodOnly && activeProjects.isNotEmpty()
    return InventoryAccessProfile(
      isWarehouseManager = isMgr,
      isProjectUser = canProjView && !isMgr,
      isOfficialBodegueroOnly = isBodOnly,
      canAccessWarehouseCentralView = isMgr,
      canAccessProjectInventoryView = canProjView,
      hasSeparatedDualInventoryViews = hasDual,
      canViewWarehouseStock = !isCorp,
      canEditWarehouse = isMgr,
      canRegisterMovements = isMgr,
      canApproveRequests = isMgr,
      canDirectProjectEntry = canDirectProj,
      canRequestViaCart = canProjView,
      canAccessConsumableLists = canConsumablesView,
      canEditConsumableLists = canConsumablesEdit,
    )
  }

  val isBod = capabilities.isBodegueroEffective
  val isBodOnly = capabilities.isOfficialBodegueroOnly
  val isCorpOnly = capabilities.effectiveAdminTier == AdminTier.CORPORATE && !isBod
  val isMgr = isBod || (!isCorpOnly && capabilities.isPlatinumEffective)
  val eligibleProjects = eligibleConsumableProjectsForUser(activeProjects, capabilities, emailLower, uid)
  val isPureCorp = capabilities.effectiveAdminTier == AdminTier.CORPORATE
  val canProjView = !isBodOnly && !isPureCorp && (
    eligibleProjects.isNotEmpty() ||
      capabilities.isPlatinumEffective ||
      capabilities.isTemporaryBodeguero
    )
  val canDirectProj = (isBod || capabilities.isNonCorporateAdmin) && activeProjects.isNotEmpty()
  val canRequest = !isBodOnly && !isPureCorp && eligibleProjects.isNotEmpty()
  val canConsumablesView = canUserAccessConsumableLists(activeProjects, capabilities, emailLower, uid)
  val canConsumablesEdit = !isBodOnly && !isPureCorp && eligibleProjects.isNotEmpty()
  return InventoryAccessProfile(
    isWarehouseManager = isMgr,
    isProjectUser = !isMgr && !isPureCorp && eligibleProjects.isNotEmpty(),
    isOfficialBodegueroOnly = isBodOnly,
    canAccessWarehouseCentralView = isMgr,
    canAccessProjectInventoryView = canProjView,
    hasSeparatedDualInventoryViews = isMgr && canProjView,
    canViewWarehouseStock = !isCorpOnly,
    canEditWarehouse = isMgr,
    canRegisterMovements = isMgr,
    canApproveRequests = isMgr,
    canDirectProjectEntry = canDirectProj,
    canRequestViaCart = canRequest,
    canAccessConsumableLists = canConsumablesView,
    canEditConsumableLists = canConsumablesEdit,
  )
}

fun canDirectProjectEntryOnProject(
  project: Project?,
  capabilities: EffectiveUserCapabilities,
  emailLower: String,
  uid: String,
): Boolean {
  if (project == null || project.deleted) return false
  val preview = capabilities.activePreview
  if (preview != null) {
    val isCorp = preview.simulatedAdminTier == AdminTier.CORPORATE
    val isPlat = preview.simulatedAdminTier == AdminTier.PLATINUM
    val isBodOnly = preview.simulatedRole == CollaboratorRole.BODEGUERO
    val isGold = !isCorp && !isPlat && preview.simulatedRole == CollaboratorRole.ADMIN
    return !isCorp && (isPlat || isBodOnly || isGold)
  }
  if (capabilities.isBodegueroEffective || capabilities.isPlatinumEffective) return true
  if (!capabilities.isNonCorporateAdmin) return false
  val role = project.roleFor(emailLower.trim().lowercase(Locale.ROOT), uid)
  val tier = project.adminTierForEmail(emailLower.trim().lowercase(Locale.ROOT))
  return (role == CollaboratorRole.OWNER) ||
    (role == CollaboratorRole.ADMIN && tier != AdminTier.CORPORATE) ||
    (role == CollaboratorRole.BODEGUERO)
}

data class WorkspaceAdminsConfig(
  val approverEmails: List<String> = emptyList(),
  val platinumEmails: List<String> = emptyList(),
  val bodegueroEmails: List<String> = emptyList(),
  val disabledAttendanceApproverEmails: List<String> = emptyList(),
  val sourceProjectId: String = "",
)

@Keep
@IgnoreExtraProperties
data class InventoryBackupRecord(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val sourceFileName: String = "",
  val itemCount: Int = 0,
  val brandCount: Int = 0,
  val chunkCount: Int = 0,
  val replaceExisting: Boolean = false,
  val restoredAtMillis: Long = 0L,
  val restoredByEmail: String = "",
  val createdByEmail: String = "",
  val createdByName: String = "",
  val createdAtMillis: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

data class InventoryExcelRowIssue(
  val rowNumber: Int,
  val severity: String, // "ERROR" | "WARN"
  val itemName: String,
  val message: String,
)

data class InventoryExcelParsedRow(
  val rowNumber: Int,
  val item: InventoryItem,
  val warnings: List<String> = emptyList(),
)

data class InventoryExcelParseResult(
  val fileName: String,
  val sheetName: String,
  val allSheetNames: List<String>,
  val headerRowNumber: Int,
  val mappedColumns: Map<String, String>,
  val parsedRows: List<InventoryExcelParsedRow>,
  val issues: List<InventoryExcelRowIssue>,
  val uniqueBrands: List<String>,
)

data class InventoryExcelImportReport(
  val backupId: String = "",
  val sourceFileName: String = "",
  val totalDetectedRows: Int = 0,
  val importedCount: Int = 0,
  val movementsCreated: Int = 0,
  val brandsRegistered: Int = 0,
  val replacedPreviousCount: Int = 0,
  val failedRows: List<InventoryExcelRowIssue> = emptyList(),
  val warnings: List<InventoryExcelRowIssue> = emptyList(),
  val fatalError: String? = null,
)

data class InventoryItemGroup(
  val key: String,
  val title: String,
  val items: List<InventoryItem>,
  val isGrouped: Boolean,
  val totalQuantity: Double,
  val unitSummary: String,
  val distinctBrands: List<String>,
  val distinctLocations: List<String>,
  val hasAnyAlert: Boolean,
  val hasCriticalAlert: Boolean,
)

fun normalizeInventoryGroupKey(raw: String): String =
  raw.trim()
    .replace(Regex("\\s+"), " ")
    .lowercase(Locale.ROOT)

fun buildInventoryItemGroups(
  items: List<InventoryItem>,
  groupSimilar: Boolean,
): List<InventoryItemGroup> {
  if (items.isEmpty()) return emptyList()
  if (!groupSimilar) {
    return items.map { item ->
      val alerts = evaluateInventoryItemAlerts(item)
      InventoryItemGroup(
        key = "single_${item.id.ifBlank { item.name.hashCode().toString() }}",
        title = item.name,
        items = listOf(item),
        isGrouped = false,
        totalQuantity = item.quantity.coerceAtLeast(0.0),
        unitSummary = "${formatInventoryQuantity(item.quantity)} ${item.resolvedUnit.shortLabel}",
        distinctBrands = listOfNotNull(item.brand.trim().takeIf { it.isNotBlank() }),
        distinctLocations = listOfNotNull(item.location.trim().takeIf { it.isNotBlank() }),
        hasAnyAlert = alerts.hasAnyAlert,
        hasCriticalAlert = alerts.isExpired || alerts.isDamaged,
      )
    }
  }

  val buckets = linkedMapOf<String, MutableList<InventoryItem>>()
  val bucketExplicitTitle = mutableMapOf<String, String>()
  for (item in items) {
    val explicit = item.groupName.trim()
    val bucketKey = if (explicit.isNotBlank()) {
      "grp:${normalizeInventoryGroupKey(explicit)}"
    } else {
      "name:${normalizeInventoryGroupKey(item.name)}"
    }
    if (explicit.isNotBlank() && bucketKey !in bucketExplicitTitle) {
      bucketExplicitTitle[bucketKey] = explicit
    }
    buckets.getOrPut(bucketKey) { mutableListOf() }.add(item)
  }

  val result = mutableListOf<InventoryItemGroup>()
  for ((bucketKey, groupItems) in buckets) {
    val hasExplicitGroup = bucketKey.startsWith("grp:")
    if (!hasExplicitGroup && groupItems.size <= 1) {
      val item = groupItems.first()
      val alerts = evaluateInventoryItemAlerts(item)
      result.add(
        InventoryItemGroup(
          key = "single_${item.id.ifBlank { item.name.hashCode().toString() }}",
          title = item.name,
          items = groupItems,
          isGrouped = false,
          totalQuantity = item.quantity.coerceAtLeast(0.0),
          unitSummary = "${formatInventoryQuantity(item.quantity)} ${item.resolvedUnit.shortLabel}",
          distinctBrands = listOfNotNull(item.brand.trim().takeIf { it.isNotBlank() }),
          distinctLocations = listOfNotNull(item.location.trim().takeIf { it.isNotBlank() }),
          hasAnyAlert = alerts.hasAnyAlert,
          hasCriticalAlert = alerts.isExpired || alerts.isDamaged,
        )
      )
    } else {
      val title = bucketExplicitTitle[bucketKey] ?: groupItems.first().name.trim()
      val totalQty = groupItems.sumOf { it.quantity.coerceAtLeast(0.0) }
      val units = groupItems.map { it.resolvedUnit.shortLabel }.distinct()
      val unitSummary = if (units.size == 1) {
        "${formatInventoryQuantity(totalQty)} ${units.first()}"
      } else {
        "${formatInventoryQuantity(totalQty)} mixto"
      }
      val brands = groupItems.map { it.brand.trim() }.filter { it.isNotBlank() }.distinct()
      val locs = groupItems.map { it.location.trim() }.filter { it.isNotBlank() }.distinct()
      val itemAlerts = groupItems.map { evaluateInventoryItemAlerts(it) }
      result.add(
        InventoryItemGroup(
          key = bucketKey,
          title = title,
          items = groupItems,
          isGrouped = true,
          totalQuantity = totalQty,
          unitSummary = unitSummary,
          distinctBrands = brands,
          distinctLocations = locs,
          hasAnyAlert = itemAlerts.any { it.hasAnyAlert },
          hasCriticalAlert = itemAlerts.any { it.isExpired || it.isDamaged },
        )
      )
    }
  }
  return result
}

fun isOfficialBodegueroMember(
  project: Project? = null,
  email: String,
  workerProfiles: List<WorkerProfile> = emptyList(),
): Boolean {
  val clean = email.trim().lowercase(Locale.ROOT)
  if (clean.isBlank()) return false
  val profile = resolveWorkerProfileForIdentity(workerProfiles, clean)
  if (profile?.temporaryWarehouseKeeper == true) return false
  if (project != null && (project.isAdmin(clean, "__no_uid__") || project.isSupervisor(clean))) return false
  if (profile?.resolvedRole == CollaboratorRole.BODEGUERO) return true
  if (profile?.resolvedRole?.isAdminRole == true || profile?.resolvedRole?.isSupervisorRole == true) return false
  return project != null &&
    project.isBodeguero(clean) &&
    profile?.resolvedRole != CollaboratorRole.EDITOR &&
    profile?.resolvedRole != CollaboratorRole.VIEWER
}

data class AttendanceHistoryGroup(
  val groupKey: String,
  val dateKey: String,
  val displayDate: String,
  val projectId: String,
  val projectName: String,
  val projectCode: String,
  val workType: AttendanceWorkType,
  val customActivityId: String,
  val modality: AttendanceModality,
  val entryTime: String,
  val exitTime: String,
  val lunchTime: String,
  val markedByName: String,
  val markedByEmail: String,
  val entryCoordsLabel: String?,
  val exitCoordsLabel: String?,
  val hasManualTime: Boolean,
  val isAutoCasa: Boolean,
  val records: List<AttendanceRecord>,
) {
  val isGroup: Boolean get() = records.size > 1
}

fun groupAttendanceRecordsForHistory(
  records: List<AttendanceRecord>,
): List<AttendanceHistoryGroup> {
  if (records.isEmpty()) return emptyList()
  data class MutableBucket(
    val key: String,
    val records: MutableList<AttendanceRecord> = mutableListOf(),
  )

  val buckets = mutableListOf<MutableBucket>()
  val bucketIndexByKey = mutableMapOf<String, Int>()

  fun exactCrewKey(rec: AttendanceRecord, overrideWorkType: String? = null, overrideModality: String? = null): String {
    val wt = overrideWorkType ?: rec.resolvedWorkType.name
    val mod = overrideModality ?: rec.resolvedModality.name
    val marker = rec.markedByEmail.trim().lowercase(Locale.ROOT)
    return listOf(
      rec.dateKey.trim(),
      rec.projectId.trim(),
      wt,
      rec.customActivityId.trim(),
      mod,
      normalizeTimeHhMm(rec.entryTime),
      normalizeTimeHhMm(rec.lunchTime),
      normalizeTimeHhMm(rec.exitTime),
      marker,
      if (rec.id.startsWith("auto_")) "AUTO" else "REAL",
    ).joinToString("|")
  }

  // First pass: place non-bodeguero records (plus standalone bodega records) into buckets.
  val deferredProjectBodega = mutableListOf<AttendanceRecord>()
  records.forEach { rec ->
    val isRealProjectBodega =
      !rec.id.startsWith("auto_") &&
        rec.projectId.isNotBlank() &&
        !isStandaloneAttendanceProjectId(rec.projectId) &&
        rec.resolvedWorkType == AttendanceWorkType.BODEGA
    if (isRealProjectBodega) {
      deferredProjectBodega.add(rec)
    } else {
      val k = exactCrewKey(rec)
      val existingIdx = bucketIndexByKey[k]
      if (existingIdx != null) {
        buckets[existingIdx].records.add(rec)
      } else {
        bucketIndexByKey[k] = buckets.size
        buckets.add(MutableBucket(key = k, records = mutableListOf(rec)))
      }
    }
  }

  // Second pass: attach project-level Bodega records from official bodegueros into matching PROYECTO crew bucket if timestamps & marker align.
  deferredProjectBodega.forEach { rec ->
    val candidateNormal = exactCrewKey(rec, AttendanceWorkType.PROYECTO.name, AttendanceModality.NORMAL.name)
    val candidateStandby = exactCrewKey(rec, AttendanceWorkType.PROYECTO.name, AttendanceModality.STANDBY.name)
    val matchIdx = bucketIndexByKey[candidateNormal] ?: bucketIndexByKey[candidateStandby]
    if (matchIdx != null) {
      buckets[matchIdx].records.add(rec)
    } else {
      val k = exactCrewKey(rec)
      val existingIdx = bucketIndexByKey[k]
      if (existingIdx != null) {
        buckets[existingIdx].records.add(rec)
      } else {
        bucketIndexByKey[k] = buckets.size
        buckets.add(MutableBucket(key = k, records = mutableListOf(rec)))
      }
    }
  }

  return buckets.map { bucket ->
    val sortedRecs = bucket.records.sortedWith(
      compareBy<AttendanceRecord> {
        if (it.resolvedWorkType == AttendanceWorkType.PROYECTO) 0 else 1
      }.thenBy { it.userName.ifBlank { it.normalizedEmail }.lowercase(Locale.ROOT) }
    )
    val lead = sortedRecs.first()
    val leadEntryCoord = sortedRecs.firstNotNullOfOrNull { formatCoordinatesLabel(it.entryLat, it.entryLon) }
    val leadExitCoord = sortedRecs.firstNotNullOfOrNull { formatCoordinatesLabel(it.exitLat, it.exitLon) }
    AttendanceHistoryGroup(
      groupKey = bucket.key,
      dateKey = lead.dateKey,
      displayDate = lead.displayDate,
      projectId = lead.projectId,
      projectName = lead.projectName,
      projectCode = lead.projectCode,
      workType = lead.resolvedWorkType,
      customActivityId = lead.customActivityId,
      modality = lead.resolvedModality,
      entryTime = lead.entryTime,
      exitTime = lead.exitTime,
      lunchTime = lead.lunchTime,
      markedByName = lead.markedByName,
      markedByEmail = lead.markedByEmail,
      entryCoordsLabel = leadEntryCoord,
      exitCoordsLabel = leadExitCoord,
      hasManualTime = sortedRecs.any { it.manualTime },
      isAutoCasa = sortedRecs.all { it.id.startsWith("auto_") },
      records = sortedRecs,
    )
  }.sortedWith(
    compareByDescending<AttendanceHistoryGroup> { it.dateKey }
      .thenByDescending { it.records.maxOfOrNull { r -> r.resolvedMarkedAtMillis } ?: 0L }
  )
}

data class GeneralCalendarMemberStatus(
  val email: String,
  val displayName: String,
  val photoUrl: String = "",
  val userCode: String = "",
  val isMarking: Boolean,
  val hasRealRecord: Boolean = false,
  val hasPendingRequest: Boolean = false,
  val isCompleted: Boolean = false,
  val workType: AttendanceWorkType = AttendanceWorkType.PROYECTO,
  val modality: AttendanceModality = AttendanceModality.NORMAL,
  val entryTime: String = "",
  val exitTime: String = "",
  val placeLabel: String = "",
  val statusLabel: String = "",
  val assignedProjectId: String = "",
  val profile: WorkerProfile? = null,
)

fun resolveAssignedProjectForAttendanceMember(
  memberEmail: String,
  preferredProjectId: String = "",
  activeProjects: List<Project>,
  workerProfiles: List<WorkerProfile> = emptyList(),
): String {
  val clean = memberEmail.trim().lowercase(Locale.ROOT)
  val liveProjects = activeProjects.filter { !it.deleted }
  val profile = resolveWorkerProfileForIdentity(workerProfiles, clean)
  if (profile?.resolvedRole == CollaboratorRole.ADMIN && AdminTier.fromRaw(profile.adminTier) == AdminTier.CORPORATE) {
    return STANDALONE_OFICINA_PROJECT_ID
  }
  val preferred = preferredProjectId.trim()
  if (preferred.isNotBlank() && (isStandaloneAttendanceProjectId(preferred) || liveProjects.any { it.id == preferred })) {
    return preferred
  }
  val assignedFromProfile = profile?.projectAssignments.orEmpty()
    .map { it.projectId.trim() }
    .firstOrNull { pid -> liveProjects.any { it.id == pid } }
  if (!assignedFromProfile.isNullOrBlank()) return assignedFromProfile
  if (clean.isNotBlank()) {
    val memberProject = liveProjects.firstOrNull { p ->
      p.ownerEmail.equals(clean, ignoreCase = true) ||
        p.adminEmails.any { it.equals(clean, ignoreCase = true) } ||
        p.supervisorEmails.any { it.equals(clean, ignoreCase = true) } ||
        p.bodegueroEmails.any { it.equals(clean, ignoreCase = true) } ||
        p.editorEmails.any { it.equals(clean, ignoreCase = true) } ||
        p.memberEmails.any { it.equals(clean, ignoreCase = true) } ||
        p.crewRoster.any { it.normalizedEmail == clean }
    }
    if (memberProject != null) return memberProject.id
  }
  if (profile?.resolvedRole == CollaboratorRole.BODEGUERO && !profile.temporaryWarehouseKeeper) {
    return STANDALONE_BODEGA_PROJECT_ID
  }
  return liveProjects.firstOrNull()?.id.orEmpty()
}

data class GeneralAttendanceDayOverview(
  val dateKey: String,
  val displayDate: String,
  val markingMembers: List<GeneralCalendarMemberStatus>,
  val unmarkedMembers: List<GeneralCalendarMemberStatus>,
)

data class GeneralCalendarDaySummary(
  val dateKey: String,
  val markingCount: Int,
  val pendingCount: Int,
  val unmarkedCount: Int,
)

private fun isGloballyAttendanceExemptForRoster(
  email: String,
  activeProjects: List<Project>,
): Boolean {
  val clean = email.trim().lowercase(Locale.ROOT)
  if (clean.isBlank()) return false
  val memberProjects = activeProjects.filter { p ->
    p.ownerEmail.equals(clean, ignoreCase = true) ||
      p.adminEmails.any { it.equals(clean, ignoreCase = true) } ||
      p.supervisorEmails.any { it.equals(clean, ignoreCase = true) } ||
      p.bodegueroEmails.any { it.equals(clean, ignoreCase = true) } ||
      p.editorEmails.any { it.equals(clean, ignoreCase = true) } ||
      p.memberEmails.any { it.equals(clean, ignoreCase = true) }
  }
  return memberProjects.isNotEmpty() && memberProjects.all { it.isAttendanceExempt(clean) }
}

private fun approvalRequestMatchesMemberOnDate(
  req: AttendanceApprovalRequest,
  dateKey: String,
  memberEmail: String,
  memberCode: String,
): Boolean {
  if (req.status.trim().uppercase(Locale.ROOT) != ApprovalStatus.PENDING.name) return false
  if (req.dateKey != dateKey) return false
  val reqType = req.resolvedType
  if (reqType == ApprovalRequestType.DELETE_ATTENDANCE) return false
  val targetClean = req.targetUserEmail.trim().lowercase(Locale.ROOT)
  val targetCode = normalizeUserCode(req.userCode)
  if (targetClean.isNotBlank() && targetClean == memberEmail) return true
  if (memberCode.isNotBlank() && targetCode.isNotBlank() && targetCode == memberCode) return true
  if (targetClean.isBlank() && req.requesterEmail.equals(memberEmail, ignoreCase = true)) return true
  return false
}

fun buildGeneralAttendanceDayOverview(
  dateKey: String,
  workerProfiles: List<WorkerProfile>,
  projects: List<Project>,
  allRecords: List<AttendanceRecord>,
  allApprovalRequests: List<AttendanceApprovalRequest>,
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
): GeneralAttendanceDayOverview {
  val activeProjects = projects.filter { !it.deleted }
  val projectsById = activeProjects.associateBy { it.id }
  val eligibleProfiles = workerProfiles
    .filter { it.hasValidAttendanceFicha }
    .distinctBy { it.normalizedEmail }
    .sortedBy { it.bestDisplayName().lowercase(Locale.ROOT) }

  val dayRecords = allRecords.filter { rec ->
    rec.dateKey == dateKey &&
      !rec.id.startsWith("auto_") &&
      (rec.entryTime.isNotBlank() || rec.exitTime.isNotBlank() || rec.resolvedWorkType == AttendanceWorkType.CASA)
  }
  val dayPending = allApprovalRequests.filter { req ->
    req.status.trim().uppercase(Locale.ROOT) == ApprovalStatus.PENDING.name &&
      req.dateKey == dateKey &&
      req.resolvedType != ApprovalRequestType.DELETE_ATTENDANCE
  }

  val markingList = mutableListOf<GeneralCalendarMemberStatus>()
  val unmarkedList = mutableListOf<GeneralCalendarMemberStatus>()

  eligibleProfiles.forEach { profile ->
    val email = profile.normalizedEmail
    val code = profile.normalizedUserCode
    val isExempt = isGloballyAttendanceExemptForRoster(email, activeProjects)
    val userRecs = dayRecords.filter {
      it.belongsToUser(uid = "", emailLower = email, targetUserCode = code, workerProfiles = eligibleProfiles)
    }
    val userPending = dayPending.filter { req ->
      approvalRequestMatchesMemberOnDate(req, dateKey, email, code)
    }

    if (userRecs.isNotEmpty() || userPending.isNotEmpty()) {
      val leadRec = userRecs.firstOrNull { it.resolvedWorkType != AttendanceWorkType.CASA } ?: userRecs.firstOrNull()
      val leadReq = userPending.firstOrNull()
      val wt = leadRec?.resolvedWorkType ?: leadReq?.resolvedWorkType ?: AttendanceWorkType.PROYECTO
      val mod = leadRec?.resolvedModality ?: leadReq?.resolvedModality ?: AttendanceModality.NORMAL
      val entry = leadRec?.entryTime?.ifBlank { leadReq?.entryTime.orEmpty() } ?: leadReq?.entryTime.orEmpty()
      val exit = leadRec?.exitTime?.ifBlank { leadReq?.exitTime.orEmpty() } ?: leadReq?.exitTime.orEmpty()
      val place = when {
        leadRec != null -> leadRec.resolvedPlaceName(projectsById, codeCatalog)
        leadReq != null -> {
          val reqWt = leadReq.resolvedWorkType
          when (reqWt) {
            AttendanceWorkType.PROYECTO -> projectsById[leadReq.projectId]?.name?.ifBlank { leadReq.projectName } ?: leadReq.projectName.ifBlank { "Proyecto" }
            AttendanceWorkType.CUSTOM -> codeCatalog.findCustom(leadReq.customActivityId)?.label?.ifBlank { leadReq.projectName } ?: leadReq.projectName
            else -> codeCatalog.labelFor(reqWt)
          }
        }
        else -> ""
      }
      val hasPending = userPending.isNotEmpty()
      val hasReal = userRecs.isNotEmpty()
      val isCompleted = hasReal && (
        wt == AttendanceWorkType.CASA || (entry.isNotBlank() && exit.isNotBlank())
      )
      val statusLabel = when {
        hasReal && hasPending -> "${wt.excelLabel} · Solicitud pendiente"
        !hasReal && hasPending -> "Solicitud pendiente (${leadReq?.resolvedType?.label ?: "Ingreso"})"
        wt == AttendanceWorkType.CASA -> "En casa"
        entry.isNotBlank() && exit.isNotBlank() -> "$entry – $exit"
        entry.isNotBlank() -> "En turno · Ingreso $entry"
        else -> wt.excelLabel
      }
      val assignedProjId = resolveAssignedProjectForAttendanceMember(
        memberEmail = email,
        preferredProjectId = leadRec?.projectId?.ifBlank { leadReq?.projectId.orEmpty() } ?: leadReq?.projectId.orEmpty(),
        activeProjects = activeProjects,
        workerProfiles = eligibleProfiles,
      )
      markingList.add(
        GeneralCalendarMemberStatus(
          email = email,
          displayName = profile.bestDisplayName(),
          photoUrl = profile.photoUrl,
          userCode = profile.normalizedUserCode,
          isMarking = true,
          hasRealRecord = hasReal,
          hasPendingRequest = hasPending,
          isCompleted = isCompleted,
          workType = wt,
          modality = mod,
          entryTime = entry,
          exitTime = exit,
          placeLabel = place,
          statusLabel = statusLabel,
          assignedProjectId = assignedProjId,
          profile = profile,
        )
      )
    } else if (!isExempt) {
      val assignedProjId = resolveAssignedProjectForAttendanceMember(
        memberEmail = email,
        preferredProjectId = "",
        activeProjects = activeProjects,
        workerProfiles = eligibleProfiles,
      )
      unmarkedList.add(
        GeneralCalendarMemberStatus(
          email = email,
          displayName = profile.bestDisplayName(),
          photoUrl = profile.photoUrl,
          userCode = profile.normalizedUserCode,
          isMarking = false,
          statusLabel = "Sin registro",
          assignedProjectId = assignedProjId,
          profile = profile,
        )
      )
    }
  }

  return GeneralAttendanceDayOverview(
    dateKey = dateKey,
    displayDate = formatIsoDateShortDisplay(dateKey).ifBlank { dateKey },
    markingMembers = markingList,
    unmarkedMembers = unmarkedList,
  )
}

fun buildGeneralCalendarMonthSummary(
  monthKey: String,
  workerProfiles: List<WorkerProfile>,
  projects: List<Project>,
  allRecords: List<AttendanceRecord>,
  allApprovalRequests: List<AttendanceApprovalRequest>,
  codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
): Map<String, GeneralCalendarDaySummary> {
  val parts = monthKey.split("-")
  val year = parts.getOrNull(0)?.toIntOrNull() ?: return emptyMap()
  val month = parts.getOrNull(1)?.toIntOrNull()?.coerceIn(1, 12) ?: return emptyMap()
  val cal = Calendar.getInstance().apply {
    clear()
    set(Calendar.YEAR, year)
    set(Calendar.MONTH, month - 1)
    set(Calendar.DAY_OF_MONTH, 1)
  }
  val maxDays = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
  val out = LinkedHashMap<String, GeneralCalendarDaySummary>(maxDays)
  for (day in 1..maxDays) {
    val dk = "%04d-%02d-%02d".format(Locale.US, year, month, day)
    val overview = buildGeneralAttendanceDayOverview(
      dateKey = dk,
      workerProfiles = workerProfiles,
      projects = projects,
      allRecords = allRecords,
      allApprovalRequests = allApprovalRequests,
      codeCatalog = codeCatalog,
    )
    out[dk] = GeneralCalendarDaySummary(
      dateKey = dk,
      markingCount = overview.markingMembers.size,
      pendingCount = overview.markingMembers.count { it.hasPendingRequest && !it.hasRealRecord },
      unmarkedCount = overview.unmarkedMembers.size,
    )
  }
  return out
}

