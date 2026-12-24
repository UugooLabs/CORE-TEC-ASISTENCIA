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
  val financeHeadEmail: String = "",
  val accountingHeadEmail: String = "",
  val ownerHeadEmail: String = "",
  val updatedByEmail: String = "",
) {
  fun normalizedFinanceHeadEmail(): String = financeHeadEmail.trim().lowercase(Locale.ROOT)

  fun normalizedAccountingHeadEmail(): String = accountingHeadEmail.trim().lowercase(Locale.ROOT)

  fun normalizedOwnerHeadEmail(): String = ownerHeadEmail.trim().lowercase(Locale.ROOT)

  fun isFinanceHead(email: String): Boolean {
    val fin = normalizedFinanceHeadEmail()
    val clean = email.trim().lowercase(Locale.ROOT)
    return fin.isNotBlank() && clean.isNotBlank() && fin == clean
  }

  fun isAccountingHead(email: String): Boolean {
    val acc = normalizedAccountingHeadEmail()
    val clean = email.trim().lowercase(Locale.ROOT)
    return acc.isNotBlank() && clean.isNotBlank() && acc == clean
  }

  fun isOwnerHead(email: String): Boolean {
    val owner = normalizedOwnerHeadEmail()
    val clean = email.trim().lowercase(Locale.ROOT)
    return owner.isNotBlank() && clean.isNotBlank() && owner == clean
  }

  fun isSpecialExpenseTrayUser(email: String): Boolean =
    isFinanceHead(email) || isAccountingHead(email) || isOwnerHead(email)

  fun isExpenseSectionVisibleFor(email: String): Boolean {
    val clean = email.trim().lowercase(Locale.ROOT)
    if (clean.isNotBlank()) {
      expenseEnabledByUser[clean]?.let { return it }
    }
    return expenseSectionEnabled
  }

  fun canAccessExpenseModuleFor(email: String): Boolean =
    isExpenseSectionVisibleFor(email) || isSpecialExpenseTrayUser(email)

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

enum class ExpenseMonthClassification {
  IN_MONTH,
  PRIOR_MONTH_DELAYED,
  FUTURE_MONTH_BLOCKED,
}

fun extractExpensePeriodMonth(periodFrom: String, periodTo: String = ""): String {
  val cleanFrom = sanitizeIsoDateKey(periodFrom)
  if (cleanFrom.length >= 7) return cleanFrom.take(7)
  val cleanTo = sanitizeIsoDateKey(periodTo)
  if (cleanTo.length >= 7) return cleanTo.take(7)
  return ""
}

fun normalizeExpenseMonthPeriod(yearMonth: String): Pair<String, String> {
  val match = Regex("""^(\d{4})-(\d{2})$""").find(yearMonth.trim())
  val nowCal = java.util.Calendar.getInstance()
  val year = match?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(2024, 2100)
    ?: nowCal.get(java.util.Calendar.YEAR)
  val month = match?.groupValues?.get(2)?.toIntOrNull()?.coerceIn(1, 12)
    ?: (nowCal.get(java.util.Calendar.MONTH) + 1)
  val cal = java.util.Calendar.getInstance().apply {
    set(java.util.Calendar.YEAR, year)
    set(java.util.Calendar.MONTH, month - 1)
    set(java.util.Calendar.DAY_OF_MONTH, 1)
  }
  val maxDay = cal.getActualMaximum(java.util.Calendar.DAY_OF_MONTH)
  val ym = "${year.toString().padStart(4, '0')}-${month.toString().padStart(2, '0')}"
  return "$ym-01" to "$ym-${maxDay.toString().padStart(2, '0')}"
}

fun formatExpensePeriodMonthLabel(yearMonth: String): String {
  val clean = yearMonth.trim().take(7)
  val parts = clean.split("-")
  if (parts.size != 2) return clean
  val year = parts[0]
  val monthName = when (parts[1].toIntOrNull()) {
    1 -> "Enero"
    2 -> "Febrero"
    3 -> "Marzo"
    4 -> "Abril"
    5 -> "Mayo"
    6 -> "Junio"
    7 -> "Julio"
    8 -> "Agosto"
    9 -> "Septiembre"
    10 -> "Octubre"
    11 -> "Noviembre"
    12 -> "Diciembre"
    else -> parts[1]
  }
  return "$monthName $year"
}

fun classifyExpenseItemMonth(
  itemDate: String,
  periodFrom: String,
  periodTo: String = "",
): ExpenseMonthClassification {
  val d = sanitizeIsoDateKey(itemDate)
  if (d.length < 7) return ExpenseMonthClassification.IN_MONTH
  val itemMonth = d.take(7)
  val targetMonth = extractExpensePeriodMonth(periodFrom, periodTo)
  if (targetMonth.length != 7) return ExpenseMonthClassification.IN_MONTH
  return when {
    itemMonth > targetMonth -> ExpenseMonthClassification.FUTURE_MONTH_BLOCKED
    itemMonth < targetMonth -> ExpenseMonthClassification.PRIOR_MONTH_DELAYED
    else -> ExpenseMonthClassification.IN_MONTH
  }
}

fun isExpenseItemFutureMonth(itemDate: String, periodFrom: String, periodTo: String = ""): Boolean =
  classifyExpenseItemMonth(itemDate, periodFrom, periodTo) == ExpenseMonthClassification.FUTURE_MONTH_BLOCKED

fun isExpenseItemOutOfCycle(itemDate: String, periodFrom: String, periodTo: String): Boolean {
  val d = sanitizeIsoDateKey(itemDate)
  if (d.length != 10) return false
  val from = sanitizeIsoDateKey(periodFrom)
  val to = sanitizeIsoDateKey(periodTo)
  if (from.length == 10 && d < from) return true
  if (to.length == 10 && d > to) return true
  return false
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
  val isSwornDeclaration: Boolean = false,
) {
  @get:Exclude
  val resolvedDocType: ExpenseDocumentType
    get() = ExpenseDocumentType.fromRaw(docType)

  @get:Exclude
  val resolvedCategory: ExpenseCategory
    get() = ExpenseCategory.fromRaw(category)

  @get:Exclude
  val effectiveSwornDeclaration: Boolean
    get() = isSwornDeclaration || !hasReceipt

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
    "isSwornDeclaration" to effectiveSwornDeclaration,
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
  val rendicionNumber: String = "",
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
  val advanceAmountSnapshot: Double = 0.0,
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
  val walletDebited: Boolean = false,
  val debitedAmount: Double = 0.0,
  val rendicionNumber: String = "",
  val accountingStatus: String = "",
  val accountingHeadEmail: String = "",
  val accountingHeadName: String = "",
  val accountingSignatureDataUrl: String = "",
  val accountingResolvedDateIso: String = "",
  val accountingComment: String = "",
  val accountingApprovedAtMillis: Long = 0L,
  val financeStatus: String = "",
  val financeHeadEmail: String = "",
  val financeHeadName: String = "",
  val financeSignatureDataUrl: String = "",
  val financeResolvedDateIso: String = "",
  val financeComment: String = "",
  val financeApprovedAtMillis: Long = 0L,
  val settlementType: String = "", // SIN_DIFERENCIA | REEMBOLSO | DEVOLUCION | MANTENER_EN_BILLETERA
  val settlementAmount: Double = 0.0,
  val reimbursementReceiptDataUrl: String = "",
  val reimbursementAmount: Double = 0.0,
  val reimbursementDateIso: String = "",
  val returnStatus: String = "", // "" | PENDIENTE_TRABAJADOR | DEVOLUCION_ENVIADA | DEVOLUCION_VALIDADA
  val returnWorkerSignatureDataUrl: String = "",
  val returnReceiptDataUrl: String = "",
  val returnSubmittedAtMillis: Long = 0L,
  val returnComment: String = "",
  val accountingArchiveStatus: String = "", // "" | PENDIENTE_ARCHIVO | ARCHIVADA_CERRADA
  val accountingArchivedAtMillis: Long = 0L,
  val accountingArchiveComment: String = "",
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

  @get:Exclude
  val hasAccountingSignature: Boolean
    get() = accountingSignatureDataUrl.startsWith("data:image/png;base64,") &&
      accountingSignatureDataUrl.length > 40

  @get:Exclude
  val isAccountingApproved: Boolean
    get() = accountingStatus.equals("CONFORME_CONTABILIDAD", ignoreCase = true) ||
      accountingStatus.equals("APROBADA_CONTABILIDAD", ignoreCase = true)

  @get:Exclude
  val isFinanceApproved: Boolean
    get() = financeStatus.equals("APROBADA_FINANZAS", ignoreCase = true)

  @get:Exclude
  val isArchivedClosed: Boolean
    get() = accountingArchiveStatus.equals("ARCHIVADA_CERRADA", ignoreCase = true)
}

fun formatRendicionNumber(year: Int, sequence: Int): String {
  val safeYear = year.coerceIn(2024, 2100)
  val safeSeq = sequence.coerceAtLeast(1)
  return "REN-$safeYear-${safeSeq.toString().padStart(3, '0')}"
}

fun formatDemoRendicionNumber(year: Int, sequence: Int): String {
  val safeYear = year.coerceIn(2024, 2100)
  val safeSeq = sequence.coerceAtLeast(1)
  return "DEMO-REN-$safeYear-${safeSeq.toString().padStart(3, '0')}"
}

fun resolveRendicionYearFromIso(isoDate: String = ""): Int {
  val clean = sanitizeIsoDateKey(isoDate)
  if (clean.length >= 4) {
    val parsed = clean.take(4).toIntOrNull()
    if (parsed != null && parsed in 2024..2100) return parsed
  }
  return java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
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
  expenseSettings: WorkspaceExpenseSettings? = null,
): ExpenseSuperiorResolution {
  val selfEmail = currentUserEmail.trim().lowercase(Locale.ROOT)
  val activeProjects = allProjects.filter { !it.deleted }
  val selfFicha = workerProfiles.firstOrNull { it.normalizedEmail == selfEmail }
  val selectedProjRole = selectedProject?.roleFor(selfEmail, currentUserUid)
  val ownerHeadEmail = expenseSettings?.normalizedOwnerHeadEmail().orEmpty()
  val financeHeadEmail = expenseSettings?.normalizedFinanceHeadEmail().orEmpty()

  val isAdminRequester = effectiveAdminTier != null ||
    effectiveRole == CollaboratorRole.OWNER ||
    effectiveRole == CollaboratorRole.ADMIN
  val isSupervisorRequester = !isAdminRequester &&
    (effectiveRole == CollaboratorRole.SUPERVISOR || selectedProjRole == CollaboratorRole.SUPERVISOR)
  val isWorkerOrBodeguero = when {
    isAdminRequester || isSupervisorRequester -> false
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

  val operationsManagers = linkedMapOf<String, ExpenseSuperiorCandidate>()
  val adminCandidates = linkedMapOf<String, ExpenseSuperiorCandidate>()
  fun putAdminCandidate(email: String, tier: AdminTier?) {
    val em = email.trim().lowercase(Locale.ROOT)
    if (!em.contains("@") || em == selfEmail) return
    val label = when (tier) {
      AdminTier.PLATINUM -> "Encargado Operaciones · Platinum"
      AdminTier.CORPORATE -> "Administrativo Corporativo"
      AdminTier.NORMAL, null -> "Encargado Operaciones · Gold"
    }
    val existing = adminCandidates[em]
    if (existing == null || tier == AdminTier.PLATINUM) {
      val entry = ExpenseSuperiorCandidate(
        email = em,
        displayName = displayNameFor(em),
        roleLabel = label,
        isPrimarySupervisor = false,
      )
      adminCandidates[em] = entry
      if (tier != AdminTier.CORPORATE) {
        operationsManagers[em] = entry
      } else {
        operationsManagers.remove(em)
      }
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

  if (ownerHeadEmail.isNotBlank() && selfEmail == ownerHeadEmail) {
    val ownerApprovers = mutableListOf<ExpenseSuperiorCandidate>()
    if (financeHeadEmail.isNotBlank() && financeHeadEmail != selfEmail) {
      ownerApprovers += ExpenseSuperiorCandidate(
        email = financeHeadEmail,
        displayName = displayNameFor(financeHeadEmail),
        roleLabel = "Jefatura de Finanzas (Sección 5)",
        isPrimarySupervisor = true,
      )
    }
    adminCandidates.values.filter { it.email != financeHeadEmail }.sortedBy { it.displayName.lowercase(Locale.ROOT) }
      .forEach { ownerApprovers += it }
    return ExpenseSuperiorResolution(
      candidates = ownerApprovers,
      usedAdminFallback = false,
      isWorkerOrWarehouse = false,
    )
  }

  if (isAdminRequester || (financeHeadEmail.isNotBlank() && selfEmail == financeHeadEmail)) {
    val execApprovers = mutableListOf<ExpenseSuperiorCandidate>()
    if (ownerHeadEmail.isNotBlank() && ownerHeadEmail != selfEmail) {
      execApprovers += ExpenseSuperiorCandidate(
        email = ownerHeadEmail,
        displayName = displayNameFor(ownerHeadEmail),
        roleLabel = "Jefe / Dueño (Sección 5)",
        isPrimarySupervisor = true,
      )
    }
    adminCandidates.values.filter { it.email != ownerHeadEmail }.sortedBy { it.displayName.lowercase(Locale.ROOT) }
      .forEach { execApprovers += it }
    return ExpenseSuperiorResolution(
      candidates = execApprovers,
      usedAdminFallback = execApprovers.isNotEmpty() && ownerHeadEmail.isBlank(),
      isWorkerOrWarehouse = false,
    )
  }

  if (isSupervisorRequester) {
    val ops = operationsManagers.values.sortedBy { it.displayName.lowercase(Locale.ROOT) }
    val list = ops.ifEmpty { adminCandidates.values.sortedBy { it.displayName.lowercase(Locale.ROOT) } }
    return ExpenseSuperiorResolution(
      candidates = list,
      usedAdminFallback = false,
      isWorkerOrWarehouse = false,
    )
  }

  return if (isWorkerOrBodeguero) {
    if (supervisorCandidates.isNotEmpty()) {
      ExpenseSuperiorResolution(
        candidates = supervisorCandidates.values.sortedBy { it.displayName.lowercase(Locale.ROOT) },
        usedAdminFallback = false,
        isWorkerOrWarehouse = true,
      )
    } else {
      val ops = operationsManagers.values.sortedBy { it.displayName.lowercase(Locale.ROOT) }
      ExpenseSuperiorResolution(
        candidates = ops.ifEmpty { adminCandidates.values.sortedBy { it.displayName.lowercase(Locale.ROOT) } },
        usedAdminFallback = true,
        isWorkerOrWarehouse = true,
      )
    }
  } else {
    val combined = linkedMapOf<String, ExpenseSuperiorCandidate>()
    operationsManagers.forEach { (k, v) -> combined[k] = v }
    adminCandidates.forEach { (k, v) -> if (k !in combined) combined[k] = v }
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
  subjectPrefix: String = "Rendición",
  stageTag: String = "",
): String {
  val prefix = subjectPrefix.trim().ifBlank { "Rendición" }
  val header = if (stageTag.isNotBlank()) "$prefix · $stageTag" else prefix
  val worker = report.workerName.trim().ifBlank { report.userEmail.substringBefore("@") }
  val proj = report.projectName.trim()
  val amt = formatClpCurrency(report.computedTotal)
  return buildString {
    append(header)
    val detail = listOf(worker, proj, amt).filter { it.isNotBlank() }.joinToString(" · ")
    if (detail.isNotBlank()) {
      append(" | ")
      append(detail)
    }
  }
}

fun buildExpenseReportEmailBody(report: ExpenseReport): String = buildString {
  appendLine("Estimados,")
  appendLine()
  appendLine("Adjunto los documentos PDF oficiales ADM-FO-04 / ADM-PR-02 correspondientes al siguiente detalle:")
  appendLine()
  if (report.rendicionNumber.isNotBlank()) appendLine("• N° de rendición: ${report.rendicionNumber}")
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

enum class ExpenseAdvanceStatus(val label: String) {
  PENDIENTE_SUPERVISOR("Pendiente Supervisor"),
  RECHAZADA_SUPERVISOR("Rechazada por Supervisor"),
  APROBADA_SUPERVISOR_POR_ENVIAR("Aprobada Sup. · Por enviar a Finanzas"),
  ENVIADA_A_FINANZAS("En Finanzas (Depósito)"),
  RECHAZADA_FINANZAS("Rechazada por Finanzas"),
  APROBADA_FINANZAS_POR_ENVIAR("Depositada y Abonada · Por enviar a Contabilidad"),
  ENVIADA_A_CONTABILIDAD("En Contabilidad (3ra Firma)"),
  RECHAZADA_CONTABILIDAD("Rechazada por Contabilidad"),
  CONTABILIZADA_APROBADA("Aprobada y Archivada");

  @get:Exclude
  val isRejected: Boolean
    get() = this == RECHAZADA_SUPERVISOR ||
      this == RECHAZADA_FINANZAS ||
      this == RECHAZADA_CONTABILIDAD

  @get:Exclude
  val isFinalApproved: Boolean
    get() = this == CONTABILIZADA_APROBADA

  @get:Exclude
  val isInTransit: Boolean
    get() = !isRejected && !isFinalApproved

  companion object {
    fun fromRaw(raw: String): ExpenseAdvanceStatus =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: PENDIENTE_SUPERVISOR
  }
}

@Keep
@IgnoreExtraProperties
data class ExpenseAdvanceRequest(
  @DocumentId val id: String = "",
  val requesterUid: String = "",
  val requesterEmail: String = "",
  val requesterName: String = "",
  val requesterRut: String = "",
  val requesterRole: String = "",
  val projectId: String = "",
  val projectName: String = "",
  val amount: Double = 0.0,
  val reason: String = "",
  val status: String = ExpenseAdvanceStatus.PENDIENTE_SUPERVISOR.name,
  val requesterSignatureDataUrl: String = "",
  val approverEmail: String = "",
  val approverUid: String = "",
  val approverName: String = "",
  val approverRole: String = "",
  val approverSignatureDataUrl: String = "",
  val supervisorResolvedDateIso: String = "",
  val supervisorComment: String = "",
  val supervisorApprovedAtMillis: Long = 0L,
  val sentToFinanceAtMillis: Long = 0L,
  val sentToFinanceByEmail: String = "",
  val financeHeadEmail: String = "",
  val financeHeadName: String = "",
  val financeSignatureDataUrl: String = "",
  val financeResolvedDateIso: String = "",
  val financeComment: String = "",
  val financeApprovedAtMillis: Long = 0L,
  val sentToAccountingAtMillis: Long = 0L,
  val sentToAccountingByEmail: String = "",
  val accountingHeadEmail: String = "",
  val accountingHeadName: String = "",
  val accountingSignatureDataUrl: String = "",
  val accountingResolvedDateIso: String = "",
  val accountingComment: String = "",
  val accountingApprovedAtMillis: Long = 0L,
  val transferReceiptDataUrl: String = "",
  val transferDateIso: String = "",
  val transferNote: String = "",
  val rejectedByRole: String = "",
  val rejectedByName: String = "",
  val rejectionComment: String = "",
  val chainEmails: List<String> = emptyList(),
  val unreadRejectionForEmails: List<String> = emptyList(),
  val walletCredited: Boolean = false,
  val walletTransactionId: String = "",
  val requestedAtMillis: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
  @get:Exclude val hasPendingWrites: Boolean = false,
) {
  @get:Exclude
  val resolvedStatus: ExpenseAdvanceStatus
    get() = ExpenseAdvanceStatus.fromRaw(status)

  @get:Exclude
  val hasRequesterSignature: Boolean
    get() = requesterSignatureDataUrl.startsWith("data:image/png;base64,") &&
      requesterSignatureDataUrl.length > 40

  @get:Exclude
  val hasApproverSignature: Boolean
    get() = approverSignatureDataUrl.startsWith("data:image/png;base64,") &&
      approverSignatureDataUrl.length > 40

  @get:Exclude
  val hasFinanceSignature: Boolean
    get() = financeSignatureDataUrl.startsWith("data:image/png;base64,") &&
      financeSignatureDataUrl.length > 40

  @get:Exclude
  val hasAccountingSignature: Boolean
    get() = accountingSignatureDataUrl.startsWith("data:image/png;base64,") &&
      accountingSignatureDataUrl.length > 40

  @get:Exclude
  val hasTransferReceipt: Boolean
    get() = transferReceiptDataUrl.startsWith("data:image/", ignoreCase = true) &&
      transferReceiptDataUrl.length > 40
}

data class AdvanceEligibilityResult(
  val allowed: Boolean,
  val unsettledAdvanceCount: Int,
  val pendingReturnCount: Int,
  val reasons: List<String>,
) {
  val reasonText: String
    get() = reasons.joinToString(" ")
}

fun checkAdvanceEligibility(
  userEmail: String,
  userUid: String,
  advances: List<ExpenseAdvanceRequest>,
  authorizations: List<ExpenseAuthorizationRequest>,
  walletBalance: Double? = null,
): AdvanceEligibilityResult {
  val cleanEmail = userEmail.trim().lowercase(Locale.ROOT)
  val cleanUid = userUid.trim()
  val mineAdv = advances.filter { adv ->
    (cleanUid.isNotBlank() && adv.requesterUid == cleanUid) ||
      (cleanEmail.isNotBlank() && adv.requesterEmail.equals(cleanEmail, ignoreCase = true))
  }
  val mineAuth = deduplicateExpenseAuthorizations(authorizations).filter { auth ->
    (cleanUid.isNotBlank() && auth.requesterUid == cleanUid) ||
      (cleanEmail.isNotBlank() && auth.requesterEmail.equals(cleanEmail, ignoreCase = true))
  }

  val pendingReturns = mineAuth.filter { auth ->
    auth.settlementType.equals("DEVOLUCION", ignoreCase = true) &&
      auth.returnStatus.equals("PENDIENTE_TRABAJADOR", ignoreCase = true)
  }

  val credited = mineAdv
    .filter { it.walletCredited || it.resolvedStatus == ExpenseAdvanceStatus.CONTABILIZADA_APROBADA }
    .sortedByDescending { maxOf(it.financeApprovedAtMillis, it.accountingApprovedAtMillis, it.requestedAtMillis) }
  val inTransit = mineAdv.filter {
    !it.walletCredited && !it.resolvedStatus.isRejected && !it.resolvedStatus.isFinalApproved
  }

  val unrendidoCredited = if (walletBalance != null) {
    var rem = walletBalance.coerceAtLeast(0.0)
    var count = 0
    for (adv in credited) {
      if (rem <= 0.0) break
      count += 1
      rem -= adv.amount.coerceAtLeast(0.0)
    }
    count
  } else {
    val settledCount = mineAuth.count {
      (it.isFinanceApproved || it.isArchivedClosed) && it.advanceAmountSnapshot > 0.0
    }
    (credited.size - settledCount).coerceAtLeast(0)
  }

  val unsettledCount = inTransit.size + unrendidoCredited
  val reasons = mutableListOf<String>()
  if (pendingReturns.isNotEmpty()) {
    reasons += "Tienes ${pendingReturns.size} devolución(es) de saldo pendiente(s) por transferir a CORE-TEC."
  }
  if (unsettledCount > 2) {
    reasons += "Mantienes $unsettledCount anticipos sin rendir (máximo permitido: 2 según Sección 12 ADM-PR-02)."
  }
  return AdvanceEligibilityResult(
    allowed = reasons.isEmpty(),
    unsettledAdvanceCount = unsettledCount,
    pendingReturnCount = pendingReturns.size,
    reasons = reasons,
  )
}

enum class ExpenseWalletTransactionType(val label: String) {
  ANTICIPO_APROBADO("Abono por anticipo aprobado"),
  RENDICION_APROBADA("Descuento por rendición aprobada");

  companion object {
    fun fromRaw(raw: String): ExpenseWalletTransactionType =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: ANTICIPO_APROBADO
  }
}

@Keep
@IgnoreExtraProperties
data class ExpenseWallet(
  @DocumentId val id: String = "",
  val userId: String = "",
  val userEmail: String = "",
  val balanceClp: Double = 0.0,
  val totalCreditedClp: Double = 0.0,
  val totalDebitedClp: Double = 0.0,
  val lastAdvanceId: String = "",
  val lastAuthId: String = "",
  val lastTxId: String = "",
  val lastMovementAtMillis: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ExpenseWalletTransaction(
  @DocumentId val docId: String = "",
  val id: String = "",
  val walletUid: String = "",
  val type: String = ExpenseWalletTransactionType.ANTICIPO_APROBADO.name,
  val amountClp: Double = 0.0,
  val balanceAfterClp: Double = 0.0,
  val referenceId: String = "",
  val projectName: String = "",
  val note: String = "",
  val actorEmail: String = "",
  val createdAtMillis: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  @get:Exclude
  val resolvedType: ExpenseWalletTransactionType
    get() = ExpenseWalletTransactionType.fromRaw(type)
}

data class WalletApplicationResult(
  val walletBalanceBefore: Double,
  val reportTotal: Double,
  val appliedFromWallet: Double,
  val remainingWalletBalance: Double,
  val reimbursableDifference: Double,
)

fun computeWalletApplication(
  walletBalance: Double,
  reportTotal: Double,
): WalletApplicationResult {
  val safeBalance = walletBalance.coerceAtLeast(0.0)
  val safeTotal = reportTotal.coerceAtLeast(0.0)
  val applied = minOf(safeBalance, safeTotal)
  val remaining = (safeBalance - applied).coerceAtLeast(0.0)
  val reimbursable = (safeTotal - safeBalance).coerceAtLeast(0.0)
  return WalletApplicationResult(
    walletBalanceBefore = safeBalance,
    reportTotal = safeTotal,
    appliedFromWallet = applied,
    remainingWalletBalance = remaining,
    reimbursableDifference = reimbursable,
  )
}

fun buildAdvanceChainEmails(vararg rawEmails: String): List<String> =
  rawEmails
    .map { it.trim().lowercase(Locale.ROOT) }
    .filter { it.contains("@") && it.length <= 120 }
    .distinct()
    .take(20)

fun buildAdvanceToFinanceEmailSubject(advance: ExpenseAdvanceRequest): String {
  val worker = advance.requesterName.ifBlank { advance.requesterEmail.substringBefore("@") }
  val proj = advance.projectName.trim()
  val detail = listOf(worker, proj, formatClpCurrency(advance.amount)).filter { it.isNotBlank() }.joinToString(" · ")
  return if (detail.isNotBlank()) "Anticipo · A Finanzas | $detail" else "Anticipo · A Finanzas"
}

fun buildAdvanceToFinanceEmailBody(advance: ExpenseAdvanceRequest): String = buildString {
  appendLine("Estimada Jefatura de Finanzas,")
  appendLine()
  appendLine("Adjunto ficha PDF oficial ADM-FO-06 de Solicitud de Anticipo con la firma del trabajador solicitante y V°B° de su superior:")
  appendLine()
  appendLine("• Solicitante: ${advance.requesterName.ifBlank { advance.requesterEmail }}${if (advance.requesterRut.isNotBlank()) " (RUT ${advance.requesterRut})" else ""}")
  if (advance.requesterRole.isNotBlank()) appendLine("• Cargo: ${advance.requesterRole}")
  if (advance.projectName.isNotBlank()) appendLine("• Proyecto: ${advance.projectName}")
  appendLine("• Monto solicitado: ${formatClpCurrency(advance.amount)}")
  appendLine("• Motivo: ${advance.reason}")
  appendLine("• Autorizado por Supervisor: ${advance.approverName.ifBlank { advance.approverEmail }} (${formatIsoDateToDashDdMmYyyy(advance.supervisorResolvedDateIso)})")
  appendLine()
  appendLine("Esta solicitud queda disponible en su bandeja de Finanzas en Avance WTG para aprobar, adjuntar comprobante de depósito (acreditando la billetera) y remitir a Contabilidad.")
}

fun buildAdvanceToAccountingEmailSubject(advance: ExpenseAdvanceRequest): String {
  val worker = advance.requesterName.ifBlank { advance.requesterEmail.substringBefore("@") }
  val proj = advance.projectName.trim()
  val detail = listOf(worker, proj, formatClpCurrency(advance.amount)).filter { it.isNotBlank() }.joinToString(" · ")
  return if (detail.isNotBlank()) "Anticipo · A Contabilidad (3ra Firma) | $detail" else "Anticipo · A Contabilidad (3ra Firma)"
}

fun buildAdvanceToAccountingEmailBody(advance: ExpenseAdvanceRequest): String = buildString {
  appendLine("Estimada Jefatura de Contabilidad,")
  appendLine()
  appendLine("Adjunto ficha PDF oficial ADM-FO-06 de Solicitud de Anticipo aprobada y depositada por Finanzas, junto con su comprobante bancario de depósito:")
  appendLine()
  appendLine("• Solicitante: ${advance.requesterName.ifBlank { advance.requesterEmail }}${if (advance.requesterRut.isNotBlank()) " (RUT ${advance.requesterRut})" else ""}")
  if (advance.projectName.isNotBlank()) appendLine("• Proyecto: ${advance.projectName}")
  appendLine("• Monto transferido y abonado: ${formatClpCurrency(advance.amount)}")
  appendLine("• Motivo: ${advance.reason}")
  appendLine("• Supervisor: ${advance.approverName.ifBlank { advance.approverEmail }} (${formatIsoDateToDashDdMmYyyy(advance.supervisorResolvedDateIso)})")
  appendLine("• Finanzas (depósito): ${advance.financeHeadName.ifBlank { advance.financeHeadEmail }} (${formatIsoDateToDashDdMmYyyy(advance.financeResolvedDateIso)})")
  appendLine()
  appendLine("Queda disponible en su bandeja de Contabilidad en Avance WTG para revisar el respaldo de depósito y estampar la 3ra firma de cierre contable.")
}

fun countPendingExpenseTabBadges(
  userEmail: String,
  settings: WorkspaceExpenseSettings,
  authorizations: List<ExpenseAuthorizationRequest>,
  advances: List<ExpenseAdvanceRequest>,
): Int {
  val clean = userEmail.trim().lowercase(Locale.ROOT)
  if (clean.isBlank()) return 0
  val isFin = settings.isFinanceHead(clean)
  val isAcc = settings.isAccountingHead(clean)

  val pendingAuths = deduplicateExpenseAuthorizations(authorizations).count { a ->
    val isSupPend = a.approverEmail.equals(clean, ignoreCase = true) &&
      a.resolvedStatus == ExpenseAuthorizationStatus.PENDIENTE
    val isAccStage5 = isAcc && a.resolvedStatus == ExpenseAuthorizationStatus.APROBADA &&
      (a.accountingStatus.isBlank() || a.accountingStatus.equals("PENDIENTE_CONTABILIDAD", ignoreCase = true))
    val isAccArchive = isAcc && a.isFinanceApproved &&
      !a.accountingArchiveStatus.equals("ARCHIVADA_CERRADA", ignoreCase = true) &&
      !a.returnStatus.equals("PENDIENTE_TRABAJADOR", ignoreCase = true)
    val isFinStage6 = isFin && a.isAccountingApproved &&
      (a.financeStatus.isBlank() || a.financeStatus.equals("PENDIENTE_FINANZAS", ignoreCase = true))
    val isWorkerReturn = a.requesterEmail.equals(clean, ignoreCase = true) &&
      a.settlementType.equals("DEVOLUCION", ignoreCase = true) &&
      a.returnStatus.equals("PENDIENTE_TRABAJADOR", ignoreCase = true)
    isSupPend || isAccStage5 || isAccArchive || isFinStage6 || isWorkerReturn
  }
  val advanceActionCount = advances.count { adv ->
    val st = adv.resolvedStatus
    val isSupAction = adv.approverEmail.equals(clean, ignoreCase = true) &&
      (st == ExpenseAdvanceStatus.PENDIENTE_SUPERVISOR || st == ExpenseAdvanceStatus.APROBADA_SUPERVISOR_POR_ENVIAR)
    val isFinAction = isFin &&
      (st == ExpenseAdvanceStatus.ENVIADA_A_FINANZAS || st == ExpenseAdvanceStatus.APROBADA_FINANZAS_POR_ENVIAR)
    val isAccAction = isAcc && st == ExpenseAdvanceStatus.ENVIADA_A_CONTABILIDAD
    val hasUnreadRej = adv.unreadRejectionForEmails.any { it.equals(clean, ignoreCase = true) }
    isSupAction || isFinAction || isAccAction || hasUnreadRej
  }
  return pendingAuths + advanceActionCount
}

const val CLIENT_STORAGE_THRESHOLD_BYTES: Long = 2_300_000L

const val OFFLINE_DISPATCH_SAVED_NOTICE: String =
  "Guardado en tu equipo. Se enviará automáticamente con copia a tu correo apenas recuperes señal"

enum class EmailDispatchStatus(val label: String) {
  NONE(""),
  EN_COLA("En cola (sin señal)"),
  ENVIANDO("Enviando..."),
  ENVIADO("Enviado"),
  ERROR("Error de envío");

  companion object {
    fun fromRaw(raw: String): EmailDispatchStatus =
      entries.firstOrNull { it.name.equals(raw.trim(), ignoreCase = true) } ?: NONE
  }
}

@Keep
@IgnoreExtraProperties
data class EmailDispatchServerRecord(
  @DocumentId val id: String = "",
  val idRendicion: String = "",
  val docType: String = "RENDICION",
  val advanceStage: String = "",
  val sourceRecordId: String = "",
  val requesterUid: String = "",
  val correoTrabajador: String = "",
  val correoDestino: String = "",
  val ccEmails: String = "",
  val subject: String = "",
  val estado: String = "",
  val resendEmailId: String = "",
  val attachmentMode: String = "",
  val totalDecodedBytes: Long = 0L,
  val fechaEnvioMillis: Long = 0L,
  val errorMessage: String = "",
  val updatedAtMillis: Long = 0L,
  @ServerTimestamp val createdAt: Timestamp? = null,
  @ServerTimestamp val updatedAt: Timestamp? = null,
) {
  @get:Exclude
  val resolvedEstado: EmailDispatchStatus
    get() = EmailDispatchStatus.fromRaw(estado)

  @get:Exclude
  val effectiveId: String
    get() = idRendicion.ifBlank { id }
}

data class OutboxPhotoEntry(
  val fileName: String,
  val localPath: String,
  val sizeBytes: Long,
)

data class OutboxPdfEntry(
  val fileName: String,
  val localPath: String,
  val sizeBytes: Long,
)

data class OutboxDispatchItem(
  val idRendicion: String,
  val docType: String = "RENDICION",
  val advanceStage: String = "",
  val sourceRecordId: String = "",
  val requesterUid: String = "",
  val nombreTrabajador: String = "",
  val correoTrabajador: String = "",
  val proyecto: String = "",
  val correoDestino: String = "",
  val ccEmails: String = "",
  val asunto: String = "",
  val resumenJson: String = "{}",
  val excelFileName: String = "",
  val excelPath: String = "",
  val excelSizeBytes: Long = 0L,
  val pdfs: List<OutboxPdfEntry> = emptyList(),
  val fotos: List<OutboxPhotoEntry> = emptyList(),
  val estado: EmailDispatchStatus = EmailDispatchStatus.EN_COLA,
  val errorMessage: String = "",
  val createdAtMillis: Long = 0L,
  val updatedAtMillis: Long = 0L,
)

data class EmailDispatchDisplay(
  val status: EmailDispatchStatus = EmailDispatchStatus.NONE,
  val badgeText: String = "",
  val detailText: String = "",
  val idRendicion: String = "",
  val sentAtMillis: Long = 0L,
  val sentToEmail: String = "",
  val workerCopyEmail: String = "",
  val errorMessage: String = "",
) {
  val hasBadge: Boolean
    get() = status != EmailDispatchStatus.NONE && badgeText.isNotBlank()
}

fun shouldUseStorageFallback(totalRawBytes: Long): Boolean =
  totalRawBytes > CLIENT_STORAGE_THRESHOLD_BYTES

fun generateUniqueDispatchId(
  docType: String = "RENDICION",
  nowMs: Long = System.currentTimeMillis(),
): String {
  val prefix = if (docType.trim().uppercase(Locale.ROOT) == "ANTICIPO") "ANT" else "REND"
  val cal = java.util.Calendar.getInstance().apply { timeInMillis = nowMs }
  val yyyy = cal.get(java.util.Calendar.YEAR)
  val mm = (cal.get(java.util.Calendar.MONTH) + 1).toString().padStart(2, '0')
  val dd = cal.get(java.util.Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
  val suffix = UUID.randomUUID().toString()
    .replace("-", "")
    .take(4)
    .uppercase(Locale.ROOT)
  return "$prefix-$yyyy$mm$dd-$suffix"
}

fun formatDispatchDateTimeExact(ms: Long): String {
  if (ms <= 0L) return ""
  val cal = java.util.Calendar.getInstance().apply { timeInMillis = ms }
  val dd = cal.get(java.util.Calendar.DAY_OF_MONTH).toString().padStart(2, '0')
  val mm = (cal.get(java.util.Calendar.MONTH) + 1).toString().padStart(2, '0')
  val yyyy = cal.get(java.util.Calendar.YEAR)
  val hh = cal.get(java.util.Calendar.HOUR_OF_DAY).toString().padStart(2, '0')
  val min = cal.get(java.util.Calendar.MINUTE).toString().padStart(2, '0')
  return "$dd/$mm/$yyyy $hh:$min"
}

fun resolveEffectiveDispatchDisplay(
  sourceRecordId: String,
  docType: String = "RENDICION",
  advanceStage: String = "",
  outboxItems: List<OutboxDispatchItem> = emptyList(),
  serverDispatches: List<EmailDispatchServerRecord> = emptyList(),
  legacySentAtMillis: Long = 0L,
  legacySentToEmail: String = "",
): EmailDispatchDisplay {
  val cleanSourceId = sourceRecordId.trim()
  val cleanDocType = docType.trim().uppercase(Locale.ROOT)
  val cleanStage = advanceStage.trim().lowercase(Locale.ROOT)

  val matchingOutbox = outboxItems
    .filter { item ->
      item.sourceRecordId == cleanSourceId &&
        item.docType.equals(cleanDocType, ignoreCase = true) &&
        (cleanStage.isBlank() || item.advanceStage.equals(cleanStage, ignoreCase = true))
    }
    .maxByOrNull { maxOf(it.updatedAtMillis, it.createdAtMillis) }

  if (matchingOutbox != null) {
    return when (matchingOutbox.estado) {
      EmailDispatchStatus.ENVIANDO -> EmailDispatchDisplay(
        status = EmailDispatchStatus.ENVIANDO,
        badgeText = EmailDispatchStatus.ENVIANDO.label,
        detailText = "Subiendo comprobantes y enviando con copia a ${matchingOutbox.correoTrabajador.ifBlank { "tu correo" }}...",
        idRendicion = matchingOutbox.idRendicion,
        sentToEmail = matchingOutbox.correoDestino,
        workerCopyEmail = matchingOutbox.correoTrabajador,
      )
      EmailDispatchStatus.ERROR -> EmailDispatchDisplay(
        status = EmailDispatchStatus.ERROR,
        badgeText = EmailDispatchStatus.ERROR.label,
        detailText = matchingOutbox.errorMessage.ifBlank { "No se pudo completar el envío automático." },
        idRendicion = matchingOutbox.idRendicion,
        sentToEmail = matchingOutbox.correoDestino,
        workerCopyEmail = matchingOutbox.correoTrabajador,
        errorMessage = matchingOutbox.errorMessage,
      )
      EmailDispatchStatus.ENVIADO -> {
        val ts = matchingOutbox.updatedAtMillis.takeIf { it > 0L } ?: matchingOutbox.createdAtMillis
        val dateText = formatDispatchDateTimeExact(ts)
        EmailDispatchDisplay(
          status = EmailDispatchStatus.ENVIADO,
          badgeText = if (dateText.isNotBlank()) "Enviado · $dateText" else "Enviado",
          detailText = listOfNotNull(
            matchingOutbox.correoDestino.takeIf { it.isNotBlank() }?.let { "Para: $it" },
            matchingOutbox.correoTrabajador.takeIf { it.isNotBlank() }?.let { "CC: $it" },
          ).joinToString(" · "),
          idRendicion = matchingOutbox.idRendicion,
          sentAtMillis = ts,
          sentToEmail = matchingOutbox.correoDestino,
          workerCopyEmail = matchingOutbox.correoTrabajador,
        )
      }
      EmailDispatchStatus.EN_COLA, EmailDispatchStatus.NONE -> EmailDispatchDisplay(
        status = EmailDispatchStatus.EN_COLA,
        badgeText = EmailDispatchStatus.EN_COLA.label,
        detailText = OFFLINE_DISPATCH_SAVED_NOTICE,
        idRendicion = matchingOutbox.idRendicion,
        sentToEmail = matchingOutbox.correoDestino,
        workerCopyEmail = matchingOutbox.correoTrabajador,
      )
    }
  }

  val matchingServer = serverDispatches
    .filter { rec ->
      rec.sourceRecordId == cleanSourceId &&
        rec.docType.equals(cleanDocType, ignoreCase = true) &&
        (cleanStage.isBlank() || rec.advanceStage.equals(cleanStage, ignoreCase = true))
    }
    .maxByOrNull { maxOf(it.fechaEnvioMillis, it.updatedAtMillis) }

  if (matchingServer != null) {
    return when (matchingServer.resolvedEstado) {
      EmailDispatchStatus.ENVIADO -> {
        val ts = matchingServer.fechaEnvioMillis.takeIf { it > 0L } ?: matchingServer.updatedAtMillis
        val dateText = formatDispatchDateTimeExact(ts)
        EmailDispatchDisplay(
          status = EmailDispatchStatus.ENVIADO,
          badgeText = if (dateText.isNotBlank()) "Enviado · $dateText" else "Enviado",
          detailText = listOfNotNull(
            matchingServer.correoDestino.takeIf { it.isNotBlank() }?.let { "Para: $it" },
            matchingServer.correoTrabajador.takeIf { it.isNotBlank() }?.let { "CC: $it" },
          ).joinToString(" · "),
          idRendicion = matchingServer.effectiveId,
          sentAtMillis = ts,
          sentToEmail = matchingServer.correoDestino,
          workerCopyEmail = matchingServer.correoTrabajador,
        )
      }
      EmailDispatchStatus.ERROR -> EmailDispatchDisplay(
        status = EmailDispatchStatus.ERROR,
        badgeText = EmailDispatchStatus.ERROR.label,
        detailText = matchingServer.errorMessage.ifBlank { "Error registrado en el servidor." },
        idRendicion = matchingServer.effectiveId,
        sentToEmail = matchingServer.correoDestino,
        workerCopyEmail = matchingServer.correoTrabajador,
        errorMessage = matchingServer.errorMessage,
      )
      else -> EmailDispatchDisplay()
    }
  }

  if (legacySentAtMillis > 0L) {
    val dateText = formatDispatchDateTimeExact(legacySentAtMillis)
    return EmailDispatchDisplay(
      status = EmailDispatchStatus.ENVIADO,
      badgeText = if (dateText.isNotBlank()) "Enviado · $dateText" else "Enviado",
      detailText = legacySentToEmail.takeIf { it.isNotBlank() }?.let { "Para: $it" } ?: "",
      sentAtMillis = legacySentAtMillis,
      sentToEmail = legacySentToEmail,
    )
  }

  return EmailDispatchDisplay()
}


