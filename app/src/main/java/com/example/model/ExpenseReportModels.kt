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

@Keep
@IgnoreExtraProperties
data class WorkspaceExpenseSettings(
  val defaultRecipientEmail: String = "",
  val defaultCcEmails: String = "",
  val defaultSubjectPrefix: String = "Rendición de Gastos",
  val updatedByEmail: String = "",
)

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
