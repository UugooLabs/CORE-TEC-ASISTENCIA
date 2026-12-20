package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import java.text.NumberFormat
import java.util.Locale
import java.util.UUID
import kotlin.math.abs
import kotlin.math.roundToLong

enum class ExpenseCategory(val label: String) {
  ALIMENTACION("Alimentación"),
  ALOJAMIENTO("Alojamiento"),
  COMBUSTIBLE("Combustible"),
  PEAJES_ESTACIONAMIENTO("Peajes y estacionamiento"),
  TRANSPORTE_PASAJES("Transporte / pasajes"),
  MATERIALES_HERRAMIENTAS("Materiales y herramientas"),
  INSUMOS_OFICINA("Insumos de oficina"),
  OTROS("Otros");

  companion object {
    fun fromRaw(raw: String): ExpenseCategory {
      val clean = raw.trim()
      return entries.firstOrNull {
        it.name.equals(clean, ignoreCase = true) ||
          it.label.equals(clean, ignoreCase = true)
      } ?: when {
        clean.contains("aliment", ignoreCase = true) -> ALIMENTACION
        clean.contains("aloj", ignoreCase = true) -> ALOJAMIENTO
        clean.contains("combust", ignoreCase = true) -> COMBUSTIBLE
        clean.contains("peaje", ignoreCase = true) || clean.contains("estacion", ignoreCase = true) -> PEAJES_ESTACIONAMIENTO
        clean.contains("transporte", ignoreCase = true) || clean.contains("pasaje", ignoreCase = true) -> TRANSPORTE_PASAJES
        clean.contains("material", ignoreCase = true) || clean.contains("herramient", ignoreCase = true) -> MATERIALES_HERRAMIENTAS
        clean.contains("oficina", ignoreCase = true) || clean.contains("insumo", ignoreCase = true) || clean.contains("indumo", ignoreCase = true) -> INSUMOS_OFICINA
        else -> OTROS
      }
    }
  }
}

enum class ExpenseDocumentType(val label: String) {
  BOLETA("Boleta"),
  FACTURA("Factura"),
  COMPROBANTE("Comprobante"),
  RECIBO("Recibo"),
  OTRO("Otro");

  companion object {
    fun fromRaw(raw: String): ExpenseDocumentType {
      val clean = raw.trim()
      return entries.firstOrNull {
        it.name.equals(clean, ignoreCase = true) ||
          it.label.equals(clean, ignoreCase = true)
      } ?: BOLETA
    }
  }
}

enum class ExpenseReportStatus(val label: String) {
  BORRADOR("Borrador"),
  ENVIADA("Enviada");

  companion object {
    fun fromRaw(raw: String): ExpenseReportStatus =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: BORRADOR
  }
}

enum class ExpenseAuthorizationStatus(val label: String) {
  PENDIENTE("Pendiente"),
  APROBADA("Aprobada"),
  OBSERVADA("Observada"),
  RECHAZADA("Rechazada");

  companion object {
    fun fromRaw(raw: String): ExpenseAuthorizationStatus =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: PENDIENTE
  }
}

@Keep
@IgnoreExtraProperties
data class WorkspaceExpenseSettings(
  val defaultRecipientEmail: String = "",
  val defaultCcEmails: String = "",
  val defaultSubjectPrefix: String = "Rendición de Gastos",
  val showDocNumberInForm: Boolean = true,
  val expenseSectionEnabled: Boolean = true,
  val expenseEnabledByUser: Map<String, Boolean> = emptyMap(),
  val updatedByEmail: String = "",
) {
  fun isExpenseSectionVisibleFor(email: String): Boolean {
    val clean = email.trim().lowercase(Locale.ROOT)
    if (clean.isNotBlank()) {
      expenseEnabledByUser[clean]?.let { return it }
    }
    return expenseSectionEnabled
  }

  fun withExpenseSectionVisibility(email: String?, enabled: Boolean): WorkspaceExpenseSettings {
    val clean = email?.trim()?.lowercase(Locale.ROOT).orEmpty()
    return if (clean.isBlank()) {
      copy(expenseSectionEnabled = enabled)
    } else {
      val next = expenseEnabledByUser.toMutableMap()
      next[clean] = enabled
      copy(expenseEnabledByUser = next)
    }
  }

  fun disabledExpenseSectionForAll(): WorkspaceExpenseSettings =
    copy(
      expenseSectionEnabled = false,
      expenseEnabledByUser = emptyMap(),
    )
}

@Keep
@IgnoreExtraProperties
data class UserExpenseProfile(
  val userId: String = "",
  val workerName: String = "",
  val workerRut: String = "",
  val workerRole: String = "",
  val signatureDataUrl: String = "",
  val updatedAtMillis: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  @get:Exclude
  val hasSignature: Boolean
    get() = signatureDataUrl.startsWith("data:image/png;base64,") && signatureDataUrl.length > 40
}

@Keep
@IgnoreExtraProperties
data class ExpenseReportItem(
  val id: String = UUID.randomUUID().toString().take(12),
  val date: String = "", // yyyy-MM-dd
  val docType: String = ExpenseDocumentType.BOLETA.label,
  val docNumber: String = "",
  val vendor: String = "",
  val category: String = ExpenseCategory.ALIMENTACION.label,
  val description: String = "",
  val amount: Double = 0.0,
  val hasReceipt: Boolean = true,
) {
  @get:Exclude
  val resolvedDocType: ExpenseDocumentType
    get() = ExpenseDocumentType.fromRaw(docType)

  @get:Exclude
  val resolvedCategory: ExpenseCategory
    get() = ExpenseCategory.fromRaw(category)

  fun toMap(): Map<String, Any> = mapOf(
    "id" to id.trim().ifBlank { UUID.randomUUID().toString().take(12) }.take(64),
    "date" to sanitizeIsoDateKey(date),
    "docType" to resolvedDocType.label,
    "docNumber" to docNumber.trim().take(40),
    "vendor" to vendor.trim().take(100),
    "category" to resolvedCategory.label,
    "description" to description.trim().take(200),
    "amount" to amount.coerceIn(0.0, 1_000_000_000.0),
    "hasReceipt" to hasReceipt,
  )
}

@Keep
@IgnoreExtraProperties
data class ExpenseReport(
  @DocumentId val id: String = "",
  val userId: String = "",
  val userEmail: String = "",
  val workerName: String = "",
  val workerRut: String = "",
  val workerRole: String = "",
  val projectId: String = "",
  val projectName: String = "",
  val periodFrom: String = "", // yyyy-MM-dd
  val periodTo: String = "", // yyyy-MM-dd
  val submissionDate: String = "", // yyyy-MM-dd
  val advanceAmount: Double = 0.0,
  val items: List<ExpenseReportItem> = emptyList(),
  val includeSignature: Boolean = true,
  val totalAmount: Double = 0.0,
  val itemCount: Int = 0,
  val status: String = ExpenseReportStatus.BORRADOR.name,
  val sentToEmail: String = "",
  val sentAtMillis: Long = 0L,
  val authorizationId: String = "",
  val approverEmail: String = "",
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val hasPendingWrites: Boolean = false,
) {
  @get:Exclude
  val resolvedStatus: ExpenseReportStatus
    get() = ExpenseReportStatus.fromRaw(status)

  @get:Exclude
  val computedTotal: Double
    get() = items.sumOf { it.amount.coerceAtLeast(0.0) }

  @get:Exclude
  val differenceAmount: Double
    get() = computedTotal - advanceAmount.coerceAtLeast(0.0)

  @get:Exclude
  val differenceLabel: String
    get() {
      val diff = differenceAmount.roundToLong()
      return when {
        diff == 0L -> "Sin diferencia"
        diff > 0L -> "Saldo a reembolsar al trabajador"
        else -> "Saldo a devolver por el trabajador"
      }
    }

  fun categoryTotals(): Map<ExpenseCategory, Double> {
    val map = linkedMapOf<ExpenseCategory, Double>()
    ExpenseCategory.entries.forEach { map[it] = 0.0 }
    items.forEach { item ->
      val cat = item.resolvedCategory
      map[cat] = (map[cat] ?: 0.0) + item.amount.coerceAtLeast(0.0)
    }
    return map
  }
}

@Keep
@IgnoreExtraProperties
data class ExpenseAuthorizationRequest(
  @DocumentId val id: String = "",
  val reportId: String = "",
  val requesterUid: String = "",
  val requesterEmail: String = "",
  val requesterName: String = "",
  val requesterRole: String = "",
  val projectId: String = "",
  val projectName: String = "",
  val periodFrom: String = "",
  val periodTo: String = "",
  val submissionDate: String = "",
  val totalAmount: Double = 0.0,
  val itemCount: Int = 0,
  val items: List<ExpenseReportItem> = emptyList(),
  val approverEmail: String = "",
  val approverUid: String = "",
  val approverName: String = "",
  val approverRole: String = "",
  val status: String = ExpenseAuthorizationStatus.PENDIENTE.name,
  val approverSignatureDataUrl: String = "",
  val resolvedDateIso: String = "", // yyyy-MM-dd
  val resolutionComment: String = "",
  val requestedAtMillis: Long = 0L,
  val resolvedAtMillis: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val hasPendingWrites: Boolean = false,
) {
  @get:Exclude
  val resolvedStatus: ExpenseAuthorizationStatus
    get() = ExpenseAuthorizationStatus.fromRaw(status)

  @get:Exclude
  val hasSignature: Boolean
    get() = approverSignatureDataUrl.startsWith("data:image/png;base64,") &&
      approverSignatureDataUrl.length > 40
}

data class ExpenseSuperiorCandidate(
  val email: String,
  val displayName: String,
  val roleLabel: String,
  val isPrimarySupervisor: Boolean,
)

data class ExpenseSuperiorResolution(
  val candidates: List<ExpenseSuperiorCandidate>,
  val usedAdminFallback: Boolean,
  val isWorkerOrWarehouse: Boolean,
)

data class ExpenseReceiptPhoto(
  val id: String = UUID.randomUUID().toString().take(12),
  val itemNumber: Int = 1,
  val filePath: String = "",
  val fileName: String = "",
  val capturedAtMillis: Long = 0L,
)

data class CloudExpenseReceiptPhoto(
  val id: String = "",
  val reportId: String = "",
  val itemNumber: Int = 1,
  val fileName: String = "",
  val imageBase64: String = "",
  val capturedAtMillis: Long = 0L,
)

fun resolveExpenseSuperiorCandidates(
  currentUserEmail: String,
  currentUserUid: String,
  effectiveRole: CollaboratorRole?,
  effectiveAdminTier: AdminTier?,
  isBodegueroEffective: Boolean,
  selectedProject: Project?,
  allProjects: List<Project>,
  workerProfiles: List<WorkerProfile>,
  workspaceAdminsConfig: WorkspaceAdminsConfig?,
): ExpenseSuperiorResolution {
  val selfEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
  val activeProjects = allProjects.filter { !it.deleted }
  val selfFicha = workerProfiles.firstOrNull { it.normalizedEmail == selfEmail }
  val selectedProjRole = selectedProject?.roleFor(selfEmail, currentUserUid)

  val isWorkerOrBodeguero = when {
    effectiveAdminTier != null -> false
    effectiveRole == CollaboratorRole.SUPERVISOR -> false
    effectiveRole == CollaboratorRole.OWNER || effectiveRole == CollaboratorRole.ADMIN -> false
    effectiveRole == CollaboratorRole.BODEGUERO || effectiveRole == CollaboratorRole.EDITOR -> true
    isBodegueroEffective -> true
    selectedProjRole == CollaboratorRole.EDITOR || selectedProjRole == CollaboratorRole.BODEGUERO -> true
    selfFicha != null && (
      selfFicha.resolvedRole == CollaboratorRole.EDITOR ||
        selfFicha.resolvedRole == CollaboratorRole.BODEGUERO ||
        selfFicha.temporaryWarehouseKeeper
      ) && !selfFicha.resolvedRole.isAdminRole && !selfFicha.resolvedRole.isSupervisorRole -> true
    else -> false
  }

  val nameCache = linkedMapOf<String, String>()
  workerProfiles.forEach { wp ->
    val em = wp.normalizedEmail
    if (em.isNotBlank() && wp.displayName.isNotBlank()) {
      nameCache[em] = wp.displayName.trim()
    }
  }
  activeProjects.forEach { p ->
    p.memberProfiles.forEach { mp ->
      val em = mp.email.trim().lowercase(Locale.ROOT)
      if (em.isNotBlank() && mp.displayName.isNotBlank() && em !in nameCache) {
        nameCache[em] = mp.displayName.trim()
      }
    }
  }

  fun displayNameFor(email: String): String =
    nameCache[email]?.takeIf { it.isNotBlank() } ?: email.substringBefore("@").ifBlank { email }

  val supervisorCandidates = linkedMapOf<String, ExpenseSuperiorCandidate>()
  val supervisorProjects = if (selectedProject != null) listOf(selectedProject) else activeProjects
  supervisorProjects.forEach { proj ->
    val emails = buildSet {
      proj.supervisorEmails.map { it.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.forEach(::add)
      proj.memberProfiles.filter { it.resolvedRole == CollaboratorRole.SUPERVISOR }
        .map { it.email.trim().lowercase(Locale.ROOT) }.filter { it.isNotBlank() }.forEach(::add)
      proj.memberEmails.map { it.trim().lowercase(Locale.ROOT) }.filter { em ->
        workerProfiles.any { it.normalizedEmail == em && it.resolvedRole == CollaboratorRole.SUPERVISOR }
      }.forEach(::add)
    }
    emails.filter { it.contains("@") && it != selfEmail }.forEach { em ->
      if (em !in supervisorCandidates) {
        supervisorCandidates[em] = ExpenseSuperiorCandidate(
          email = em,
          displayName = displayNameFor(em),
          roleLabel = "Supervisor de proyecto",
          isPrimarySupervisor = true,
        )
      }
    }
  }

  val adminCandidates = linkedMapOf<String, ExpenseSuperiorCandidate>()
  fun putAdminCandidate(email: String, tier: AdminTier?) {
    val em = email.trim().lowercase(Locale.ROOT)
    if (!em.contains("@") || em == selfEmail) return
    val label = when (tier) {
      AdminTier.PLATINUM -> "Administrativo Platinum"
      AdminTier.CORPORATE -> "Administrativo Corporativo"
      AdminTier.NORMAL, null -> "Administrativo Gold"
    }
    val existing = adminCandidates[em]
    if (existing == null || tier == AdminTier.PLATINUM) {
      adminCandidates[em] = ExpenseSuperiorCandidate(
        email = em,
        displayName = displayNameFor(em),
        roleLabel = label,
        isPrimarySupervisor = false,
      )
    }
  }

  workspaceAdminsConfig?.platinumEmails?.forEach { putAdminCandidate(it, AdminTier.PLATINUM) }
  workspaceAdminsConfig?.approverEmails?.forEach { em ->
    val clean = em.trim().lowercase(Locale.ROOT)
    val fichaTier = workerProfiles.firstOrNull { it.normalizedEmail == clean }?.resolvedAdminTier
    putAdminCandidate(clean, fichaTier ?: AdminTier.NORMAL)
  }
  activeProjects.forEach { proj ->
    if (proj.ownerEmail.isNotBlank()) {
      putAdminCandidate(proj.ownerEmail, proj.adminTierForEmail(proj.ownerEmail) ?: AdminTier.PLATINUM)
    }
    proj.resolvedAdminEmails().forEach { em ->
      putAdminCandidate(em, proj.adminTierForEmail(em))
    }
  }
  workerProfiles.filter { it.resolvedRole.isAdminRole }.forEach { wp ->
    putAdminCandidate(wp.normalizedEmail, wp.resolvedAdminTier)
  }

  return if (isWorkerOrBodeguero) {
    if (supervisorCandidates.isNotEmpty()) {
      ExpenseSuperiorResolution(
        candidates = supervisorCandidates.values.sortedBy { it.displayName.lowercase(Locale.ROOT) },
        usedAdminFallback = false,
        isWorkerOrWarehouse = true,
      )
    } else {
      ExpenseSuperiorResolution(
        candidates = adminCandidates.values.sortedBy { it.displayName.lowercase(Locale.ROOT) },
        usedAdminFallback = true,
        isWorkerOrWarehouse = true,
      )
    }
  } else {
    val combined = linkedMapOf<String, ExpenseSuperiorCandidate>()
    adminCandidates.forEach { (k, v) -> combined[k] = v }
    supervisorCandidates.forEach { (k, v) -> if (k !in combined) combined[k] = v }
    ExpenseSuperiorResolution(
      candidates = combined.values.sortedBy { it.displayName.lowercase(Locale.ROOT) },
      usedAdminFallback = false,
      isWorkerOrWarehouse = false,
    )
  }
}

fun deduplicateExpenseAuthorizations(
  authorizations: List<ExpenseAuthorizationRequest>,
): List<ExpenseAuthorizationRequest> {
  if (authorizations.isEmpty()) return emptyList()
  return authorizations
    .groupBy { it.reportId.trim().ifBlank { it.id.trim() } }
    .values
    .mapNotNull { group ->
      group.maxWithOrNull(
        compareBy<ExpenseAuthorizationRequest> {
          if (it.resolvedStatus == ExpenseAuthorizationStatus.APROBADA) 1 else 0
        }.thenBy { maxOf(it.resolvedAtMillis, it.requestedAtMillis) },
      )
    }
    .sortedByDescending { maxOf(it.resolvedAtMillis, it.requestedAtMillis) }
}

fun resolveEffectiveAuthorizationForReport(
  report: ExpenseReport,
  authorizations: List<ExpenseAuthorizationRequest>,
): ExpenseAuthorizationRequest? {
  val authId = report.authorizationId.trim()
  val repId = report.id.trim()
  if (authId.isBlank() && repId.isBlank()) return null
  val matching = authorizations.filter {
    (repId.isNotBlank() && it.reportId == repId) ||
      (authId.isNotBlank() && it.id == authId)
  }
  if (matching.isEmpty()) return null
  return matching.maxWithOrNull(
    compareBy<ExpenseAuthorizationRequest> {
      if (it.resolvedStatus == ExpenseAuthorizationStatus.APROBADA) 1 else 0
    }.thenBy { maxOf(it.resolvedAtMillis, it.requestedAtMillis) },
  )
}

fun formatClpCurrency(amount: Double): String {
  val rounded = amount.roundToLong()
  val nf = NumberFormat.getIntegerInstance(Locale.US)
  return if (rounded < 0L) "-$${nf.format(abs(rounded))}" else "$${nf.format(rounded)}"
}

fun formatIsoDateToDashDdMmYyyy(isoDate: String): String {
  val clean = sanitizeIsoDateKey(isoDate)
  if (clean.length != 10) return isoDate.trim()
  val parts = clean.split("-")
  if (parts.size != 3) return isoDate.trim()
  return "${parts[2]}-${parts[1]}-${parts[0]}"
}

fun buildExpenseReportEmailSubject(
  report: ExpenseReport,
  subjectPrefix: String = "Rendición de Gastos",
): String {
  val prefix = subjectPrefix.trim().ifBlank { "Rendición de Gastos" }
  val worker = report.workerName.trim().ifBlank { report.userEmail.substringBefore("@") }
  val proj = report.projectName.trim()
  val date = formatIsoDateToDashDdMmYyyy(report.submissionDate).ifBlank {
    formatIsoDateToDashDdMmYyyy(report.periodTo)
  }
  return listOf(prefix, worker, proj, date)
    .filter { it.isNotBlank() }
    .joinToString(" · ")
}

fun buildExpenseReportEmailBody(report: ExpenseReport): String = buildString {
  appendLine("Estimados,")
  appendLine()
  appendLine("Adjunto la planilla Excel de Rendición de Gastos correspondiente al siguiente detalle:")
  appendLine()
  appendLine("• Trabajador: ${report.workerName.ifBlank { "—" }}${if (report.workerRut.isNotBlank()) " (RUT ${report.workerRut})" else ""}")
  if (report.workerRole.isNotBlank()) appendLine("• Cargo: ${report.workerRole}")
  if (report.projectName.isNotBlank()) appendLine("• Proyecto / Centro de costo: ${report.projectName}")
  val pFrom = formatIsoDateToDashDdMmYyyy(report.periodFrom)
  val pTo = formatIsoDateToDashDdMmYyyy(report.periodTo)
  if (pFrom.isNotBlank() || pTo.isNotBlank()) {
    appendLine("• Período: ${pFrom.ifBlank { "—" }} al ${pTo.ifBlank { "—" }}")
  }
  val sub = formatIsoDateToDashDdMmYyyy(report.submissionDate)
  if (sub.isNotBlank()) appendLine("• Fecha de rendición: $sub")
  appendLine("• Documentos rendidos: ${report.items.size}")
  appendLine("• Total rendido: ${formatClpCurrency(report.computedTotal)}")
  appendLine("• Anticipo / fondo recibido: ${formatClpCurrency(report.advanceAmount)}")
  appendLine("• ${report.differenceLabel}: ${formatClpCurrency(abs(report.differenceAmount))}")
  val catTotals = report.categoryTotals().filterValues { it > 0.0 }
  if (catTotals.isNotEmpty()) {
    appendLine()
    appendLine("Resumen por categoría:")
    catTotals.forEach { (cat, amt) ->
      appendLine("  - ${cat.label}: ${formatClpCurrency(amt)}")
    }
  }
  appendLine()
  append("Saludos cordiales,")
  if (report.workerName.isNotBlank()) {
    appendLine()
    append(report.workerName)
  }
}
