package com.example.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import java.util.Locale
import kotlin.math.roundToInt

enum class BitacoraFamily(
  val codePrefix: String,
  val label: String,
  val shortLabel: String,
  val colorHex: Long,
) {
  TERRENO_1XXX("1xxx", "Terreno / OT", "1xxx Terreno", 0xFF16A34A),
  PAUSAS_4XXX("4xxx", "Pausa / Stand by", "4xxx Pausa", 0xFF64748B),
  INTERNAS_2XXX("2xxx", "Bodega / Internas", "2xxx Internas", 0xFF8B5CF6),
  AUSENCIAS_3XXX("3xxx", "Ausencia (Día completo)", "3xxx Ausencia", 0xFF475569),
  DESVIACION_0XXX("0xxx", "Desviación en WTG", "0xxx Desv.", 0xFFF59E0B),
}

enum class BitacoraHourType(
  val id: String,
  val excelCode: String,
  val label: String,
) {
  NORMAL("Normal", "Normal", "Hora normal"),
  ALMUERZO("Almuerzo", "Almuerzo", "Almuerzo (0,00 h)"),
  HE50("HE50", "HE50", "Hora extra 50%"),
  HE100("HE100", "HE100", "Hora extra 100%"),
  STANDBY("StandBy", "StandBy", "Stand by cliente");

  companion object {
    fun fromRaw(raw: String?): BitacoraHourType {
      val clean = raw?.trim().orEmpty()
      return entries.firstOrNull {
        it.id.equals(clean, ignoreCase = true) ||
          it.excelCode.equals(clean, ignoreCase = true) ||
          it.name.equals(clean, ignoreCase = true)
      } ?: NORMAL
    }
  }
}

data class BitacoraCodeSpec(
  val code: String,
  val family: BitacoraFamily,
  val label: String,
  val shortCapsuleCode: String,
  val descriptionHint: String,
  val colorHex: Long,
  val requiresWtgOt: Boolean = false,
  val requiresCostCenter: Boolean = false,
  val requiresClientBackup: Boolean = false,
  val requiresAbsenceBackup: Boolean = false,
  val isLunch: Boolean = false,
  val isDeviation: Boolean = false,
  val defaultHourType: BitacoraHourType = BitacoraHourType.NORMAL,
)

object BitacoraCatalog {
  val allCodes: List<BitacoraCodeSpec> = listOf(
    // 1xxx Trabajo en terreno para el cliente (facturable OT)
    BitacoraCodeSpec(
      code = "1000",
      family = BitacoraFamily.TERRENO_1XXX,
      label = "Movilización",
      shortCapsuleCode = "10",
      descriptionHint = "Charla de seguridad, AST, permisos y preparación",
      colorHex = 0xFFF97316,
      requiresWtgOt = true,
    ),
    BitacoraCodeSpec(
      code = "1010",
      family = BitacoraFamily.TERRENO_1XXX,
      label = "Traslado WTG",
      shortCapsuleCode = "10",
      descriptionHint = "Traslado a/desde o entre turbinas",
      colorHex = 0xFF3B82F6,
      requiresWtgOt = true,
    ),
    BitacoraCodeSpec(
      code = "1100",
      family = BitacoraFamily.TERRENO_1XXX,
      label = "Tiempo en turbina",
      shortCapsuleCode = "11",
      descriptionHint = "Trabajo efectivo en pala o turbina",
      colorHex = 0xFF16A34A,
      requiresWtgOt = true,
    ),
    BitacoraCodeSpec(
      code = "1200",
      family = BitacoraFamily.TERRENO_1XXX,
      label = "Informes técnicos",
      shortCapsuleCode = "12",
      descriptionHint = "Elaboración de informe técnico y registro fotográfico",
      colorHex = 0xFF06B6D4,
      requiresWtgOt = true,
    ),
    BitacoraCodeSpec(
      code = "1900",
      family = BitacoraFamily.TERRENO_1XXX,
      label = "Desmovilización",
      shortCapsuleCode = "19",
      descriptionHint = "Orden de herramientas, documentos y cierre",
      colorHex = 0xFFEA580C,
      requiresWtgOt = true,
    ),

    // 4xxx Pausas y esperas
    BitacoraCodeSpec(
      code = "4100",
      family = BitacoraFamily.PAUSAS_4XXX,
      label = "Almuerzo",
      shortCapsuleCode = "41",
      descriptionHint = "Colación / pausa (no suma horas efectivas)",
      colorHex = 0xFF64748B,
      requiresWtgOt = false,
      isLunch = true,
      defaultHourType = BitacoraHourType.ALMUERZO,
    ),
    BitacoraCodeSpec(
      code = "4200",
      family = BitacoraFamily.PAUSAS_4XXX,
      label = "Stand by",
      shortCapsuleCode = "42",
      descriptionHint = "Espera por instrucción del cliente (con respaldo)",
      colorHex = 0xFFDC2626,
      requiresWtgOt = true,
      requiresClientBackup = true,
      defaultHourType = BitacoraHourType.STANDBY,
    ),

    // 0xxx Desviaciones (sub-estado de 1100, tope 2,00 h)
    BitacoraCodeSpec(
      code = "0020",
      family = BitacoraFamily.DESVIACION_0XXX,
      label = "Falta grúa / permiso / repuestos",
      shortCapsuleCode = "02",
      descriptionHint = "Espera dentro de WTG por permiso, grúa o herramienta (≤2h)",
      colorHex = 0xFFF59E0B,
      requiresWtgOt = true,
      isDeviation = true,
    ),
    BitacoraCodeSpec(
      code = "0030",
      family = BitacoraFamily.DESVIACION_0XXX,
      label = "Clima adverso",
      shortCapsuleCode = "03",
      descriptionHint = "Viento, lluvia o tormenta eléctrica dentro de WTG (≤2h)",
      colorHex = 0xFFF59E0B,
      requiresWtgOt = true,
      isDeviation = true,
    ),

    // 2xxx Tareas internas (costo CORE-TEC, sin OT ni WTG)
    BitacoraCodeSpec(
      code = "2010",
      family = BitacoraFamily.INTERNAS_2XXX,
      label = "Tareas administrativas",
      shortCapsuleCode = "20",
      descriptionHint = "Oficina, rendiciones e informes internos",
      colorHex = 0xFF8B5CF6,
      requiresCostCenter = true,
    ),
    BitacoraCodeSpec(
      code = "2020",
      family = BitacoraFamily.INTERNAS_2XXX,
      label = "Bodega y taller",
      shortCapsuleCode = "20",
      descriptionHint = "Inventario, kits, fabricación o preparación de piezas",
      colorHex = 0xFF7C3AED,
      requiresCostCenter = true,
    ),
    BitacoraCodeSpec(
      code = "2030",
      family = BitacoraFamily.INTERNAS_2XXX,
      label = "Mantención de vehículo",
      shortCapsuleCode = "20",
      descriptionHint = "Limpieza, reparación o revisión técnica",
      colorHex = 0xFF8B5CF6,
      requiresCostCenter = true,
    ),
    BitacoraCodeSpec(
      code = "2040",
      family = BitacoraFamily.INTERNAS_2XXX,
      label = "Capacitación",
      shortCapsuleCode = "20",
      descriptionHint = "Cursos, inducciones y certificaciones",
      colorHex = 0xFF9333EA,
      requiresCostCenter = true,
    ),
    BitacoraCodeSpec(
      code = "2050",
      family = BitacoraFamily.INTERNAS_2XXX,
      label = "Viaje de larga distancia",
      shortCapsuleCode = "20",
      descriptionHint = "Traslado entre regiones al iniciar/terminar proyecto",
      colorHex = 0xFF6D28D9,
      requiresCostCenter = true,
    ),
    BitacoraCodeSpec(
      code = "2060",
      family = BitacoraFamily.INTERNAS_2XXX,
      label = "Reunión",
      shortCapsuleCode = "20",
      descriptionHint = "Reunión de equipo o coordinación",
      colorHex = 0xFF8B5CF6,
      requiresCostCenter = true,
    ),
    BitacoraCodeSpec(
      code = "2070",
      family = BitacoraFamily.INTERNAS_2XXX,
      label = "Reunión de seguridad",
      shortCapsuleCode = "20",
      descriptionHint = "Capacitación o reunión de seguridad",
      colorHex = 0xFF8B5CF6,
      requiresCostCenter = true,
    ),
    BitacoraCodeSpec(
      code = "2080",
      family = BitacoraFamily.INTERNAS_2XXX,
      label = "Tiempo indirecto en sitio",
      shortCapsuleCode = "20",
      descriptionHint = "Supervisión, prevención o apoyo en parque sin WTG",
      colorHex = 0xFF7C3AED,
      requiresCostCenter = true,
    ),
    BitacoraCodeSpec(
      code = "2090",
      family = BitacoraFamily.INTERNAS_2XXX,
      label = "Tiempo indirecto fuera de sitio",
      shortCapsuleCode = "20",
      descriptionHint = "Supervisión, prevención o apoyo fuera de parque",
      colorHex = 0xFF7C3AED,
      requiresCostCenter = true,
    ),

    // 3xxx Ausencias (día completo)
    BitacoraCodeSpec(
      code = "3010",
      family = BitacoraFamily.AUSENCIAS_3XXX,
      label = "Licencia médica",
      shortCapsuleCode = "30",
      descriptionHint = "Respaldo: Licencia médica",
      colorHex = 0xFF475569,
      requiresAbsenceBackup = true,
    ),
    BitacoraCodeSpec(
      code = "3020",
      family = BitacoraFamily.AUSENCIAS_3XXX,
      label = "Exámenes médicos",
      shortCapsuleCode = "30",
      descriptionHint = "Respaldo: Comprobante de atención",
      colorHex = 0xFF475569,
      requiresAbsenceBackup = true,
    ),
    BitacoraCodeSpec(
      code = "3030",
      family = BitacoraFamily.AUSENCIAS_3XXX,
      label = "Vacaciones",
      shortCapsuleCode = "30",
      descriptionHint = "Respaldo: Solicitud aprobada",
      colorHex = 0xFF475569,
      requiresAbsenceBackup = true,
    ),
    BitacoraCodeSpec(
      code = "3040",
      family = BitacoraFamily.AUSENCIAS_3XXX,
      label = "Matrimonio o AUC",
      shortCapsuleCode = "30",
      descriptionHint = "5 días hábiles continuos · Certificado",
      colorHex = 0xFF475569,
      requiresAbsenceBackup = true,
    ),
    BitacoraCodeSpec(
      code = "3050",
      family = BitacoraFamily.AUSENCIAS_3XXX,
      label = "Nacimiento de hijo",
      shortCapsuleCode = "30",
      descriptionHint = "5 días pagados · Certificado nacimiento",
      colorHex = 0xFF475569,
      requiresAbsenceBackup = true,
    ),
    BitacoraCodeSpec(
      code = "3060",
      family = BitacoraFamily.AUSENCIAS_3XXX,
      label = "Fallecimiento",
      shortCapsuleCode = "30",
      descriptionHint = "Art. 66 · Certificado de defunción",
      colorHex = 0xFF475569,
      requiresAbsenceBackup = true,
    ),
    BitacoraCodeSpec(
      code = "3070",
      family = BitacoraFamily.AUSENCIAS_3XXX,
      label = "Accidente del trabajo",
      shortCapsuleCode = "30",
      descriptionHint = "Ley 16.744 · Licencia mutualidad",
      colorHex = 0xFF475569,
      requiresAbsenceBackup = true,
    ),
    BitacoraCodeSpec(
      code = "3090",
      family = BitacoraFamily.AUSENCIAS_3XXX,
      label = "Otros permisos",
      shortCapsuleCode = "30",
      descriptionHint = "Citación judicial, vocal de mesa u otro permiso",
      colorHex = 0xFF475569,
      requiresAbsenceBackup = true,
    ),
  )

  private val byCode: Map<String, BitacoraCodeSpec> = allCodes.associateBy { it.code }

  fun findCode(code: String?): BitacoraCodeSpec? = byCode[code?.trim().orEmpty()]

  fun codesForFamily(family: BitacoraFamily): List<BitacoraCodeSpec> = when (family) {
    BitacoraFamily.PAUSAS_4XXX -> allCodes.filter {
      it.family == BitacoraFamily.PAUSAS_4XXX || it.family == BitacoraFamily.DESVIACION_0XXX
    }
    else -> allCodes.filter { it.family == family }
  }

  val deviationSpecs: List<BitacoraCodeSpec>
    get() = allCodes.filter { it.isDeviation }
}

@Keep
@IgnoreExtraProperties
data class BitacoraSegment(
  val id: String = "",
  val activityCode: String = "1100",
  val deviationCode: String = "",
  val hourType: String = BitacoraHourType.NORMAL.id,
  val projectId: String = "",
  val projectName: String = "",
  val costCenter: String = "",
  val wtg: String = "",
  val ot: String = "",
  val startTime: String = "",
  val endTime: String = "",
  val isActive: Boolean = false,
  val description: String = "",
  val backupNote: String = "",
  val backupPhotoDataUrl: String = "",
  val supervisorAuthName: String = "",
  val templateLockedNoHe: Boolean = false,
) {
  @get:Exclude
  val spec: BitacoraCodeSpec
    get() = BitacoraCatalog.findCode(activityCode) ?: BitacoraCatalog.allCodes.first()

  @get:Exclude
  val effectiveCapsuleCode: String
    get() = if (activityCode == "1100" && deviationCode.isNotBlank()) "11" else spec.shortCapsuleCode

  @get:Exclude
  val resolvedHourType: BitacoraHourType
    get() = when (activityCode) {
      "4100" -> BitacoraHourType.ALMUERZO
      "4200" -> BitacoraHourType.STANDBY
      else -> BitacoraHourType.fromRaw(hourType)
    }

  @get:Exclude
  val isLunch: Boolean
    get() = activityCode == "4100"

  @get:Exclude
  val isAbsence: Boolean
    get() = activityCode.startsWith("3")

  @get:Exclude
  val hasDeviation: Boolean
    get() = deviationCode == "0020" || deviationCode == "0030"

  @get:Exclude
  val rawDurationMinutes: Int
    get() {
      val s = parseTimeToMinutes(startTime) ?: return 0
      val e = parseTimeToMinutes(endTime) ?: return 0
      return (e - s).coerceAtLeast(0)
    }

  @get:Exclude
  val effectiveBillableMinutes: Int
    get() = if (isLunch || isAbsence) 0 else rawDurationMinutes

  @get:Exclude
  val excelActivityCode: String
    get() = if (hasDeviation) "1100" else activityCode

  fun toMap(): Map<String, Any> = buildMap {
    put("id", id.ifBlank { "seg_${startTime.replace(":", "")}" }.take(64))
    put("activityCode", activityCode.trim().take(10))
    put("deviationCode", deviationCode.trim().take(10))
    put("hourType", resolvedHourType.id.take(20))
    put("projectId", projectId.trim().take(128))
    put("projectName", projectName.trim().take(120))
    put("costCenter", costCenter.trim().take(120))
    put("wtg", wtg.trim().take(60))
    put("ot", ot.trim().take(60))
    put("startTime", normalizeTimeHhMm(startTime))
    put("endTime", normalizeTimeHhMm(endTime))
    put("isActive", isActive)
    put("description", description.trim().take(240))
    put("backupNote", backupNote.trim().take(300))
    if (backupPhotoDataUrl.isNotBlank()) {
      put("backupPhotoDataUrl", backupPhotoDataUrl.take(180_000))
    }
    put("supervisorAuthName", supervisorAuthName.trim().take(120))
    put("templateLockedNoHe", templateLockedNoHe)
  }

  companion object {
    fun fromMap(map: Map<*, *>): BitacoraSegment {
      return BitacoraSegment(
        id = (map["id"] as? String).orEmpty(),
        activityCode = (map["activityCode"] as? String).orEmpty().ifBlank { "1100" },
        deviationCode = (map["deviationCode"] as? String).orEmpty(),
        hourType = (map["hourType"] as? String).orEmpty().ifBlank { BitacoraHourType.NORMAL.id },
        projectId = (map["projectId"] as? String).orEmpty(),
        projectName = (map["projectName"] as? String).orEmpty(),
        costCenter = (map["costCenter"] as? String).orEmpty(),
        wtg = (map["wtg"] as? String).orEmpty(),
        ot = (map["ot"] as? String).orEmpty(),
        startTime = normalizeTimeHhMm((map["startTime"] as? String).orEmpty()),
        endTime = normalizeTimeHhMm((map["endTime"] as? String).orEmpty()),
        isActive = map["isActive"] as? Boolean ?: false,
        description = (map["description"] as? String).orEmpty(),
        backupNote = (map["backupNote"] as? String).orEmpty(),
        backupPhotoDataUrl = (map["backupPhotoDataUrl"] as? String).orEmpty(),
        supervisorAuthName = (map["supervisorAuthName"] as? String).orEmpty(),
        templateLockedNoHe = map["templateLockedNoHe"] as? Boolean ?: false,
      )
    }
  }
}

@Keep
@IgnoreExtraProperties
data class DailyBitacora(
  @DocumentId val id: String = "",
  val ownerId: String = "",
  val sourceProjectId: String = "",
  val userId: String = "",
  val userEmail: String = "",
  val userName: String = "",
  val userCode: String = "",
  val dateKey: String = "",
  val displayDate: String = "",
  val monthKey: String = "",
  val primaryProjectId: String = "",
  val primaryProjectName: String = "",
  val primaryCostCenter: String = "",
  val entryTime: String = "",
  val lunchTime: String = "",
  val exitTime: String = "",
  val totalEffectiveMinutes: Int = 0,
  val deviationMinutes: Int = 0,
  val standbyMinutes: Int = 0,
  val overtime50Minutes: Int = 0,
  val overtime100Minutes: Int = 0,
  val isFullDayAbsence: Boolean = false,
  val absenceCode: String = "",
  val syncedWorkType: String = AttendanceWorkType.PROYECTO.name,
  val syncedModality: String = AttendanceModality.NORMAL.name,
  val markedByEmail: String = "",
  val markedByName: String = "",
  val approvedByEmail: String = "",
  val approvedByName: String = "",
  val updatedAtMillis: Long = 0L,
  val entries: List<BitacoraSegment> = emptyList(),
  val createdAt: Timestamp? = null,
  val updatedAt: Timestamp? = null,
) {
  @get:Exclude
  val normalizedEmail: String
    get() = userEmail.trim().lowercase(Locale.ROOT)
}

data class BitacoraContextualAction(
  val id: String,
  val code: String,
  val deviationCode: String = "",
  val title: String,
  val subtitle: String,
  val colorHex: Long,
  val closesDay: Boolean = false,
  val includesReturnTransfer: Boolean = false,
  val isReturnToWorkFromDeviation: Boolean = false,
)

data class ClassicAttendanceSyncSummary(
  val entryTime: String,
  val lunchTime: String,
  val exitTime: String,
  val workType: AttendanceWorkType,
  val modality: AttendanceModality,
  val projectId: String,
  val isOpenShift: Boolean,
  val absenceNote: String = "",
)

data class BitacoraDayTotals(
  val effectiveMinutes: Int,
  val normalMinutes: Int,
  val overtime50Minutes: Int,
  val overtime100Minutes: Int,
  val standbyMinutes: Int,
  val deviationMinutes: Int,
  val lunchMinutes: Int,
  val isOverStandard8h: Boolean,
  val deviationWarning1h45: Boolean,
  val deviationReached2hCap: Boolean,
  val isFullDayAbsence: Boolean,
  val absenceCode: String,
  val isBodegaNoHeLocked: Boolean,
)

enum class BitacoraQuickTemplate(
  val id: String,
  val title: String,
  val subtitle: String,
  val codesPreview: String,
) {
  STANDARD_1_WTG(
    id = "STANDARD_1_WTG",
    title = "Jornada Estándar 1 WTG",
    subtitle = "08:00 a 17:00 · 8,00 h efectivas + 1h almuerzo",
    codesPreview = "1000 · 1010 · 1100 · 4100 · 1100 · 1010 · 1900",
  ),
  TWO_WTG_CHANGE(
    id = "TWO_WTG_CHANGE",
    title = "Cambio de WTG (2 OT)",
    subtitle = "Divide mañana (OT A) y tarde (OT B) según secc. 11.1",
    codesPreview = "1000 · 1010(A) · 1100(A) · 1010(B) · 4100 · 1100(B) · 1010(B) · 1900(B)",
  ),
  BODEGA_BAD_WEATHER(
    id = "BODEGA_BAD_WEATHER",
    title = "Día Bodega / Mal Tiempo",
    subtitle = "2020 Bodega (8h) + 4100 Almuerzo · Bloquea HE y Stand by",
    codesPreview = "2020 (4h) · 4100 (1h) · 2020 (4h)",
  ),
}

fun bitacoraDocId(dateKey: String, email: String): String {
  val cleanDate = dateKey.trim()
  val cleanEmail = email.trim().lowercase(Locale.ROOT)
    .replace(Regex("[^a-z0-9_-]"), "_")
    .take(80)
  return "${cleanDate}_${cleanEmail}".ifBlank { "bitacora_default" }
}

fun initialActivityCodeForWorkType(
  workType: AttendanceWorkType,
  modality: AttendanceModality = AttendanceModality.NORMAL,
): String = when (workType) {
  AttendanceWorkType.PROYECTO -> if (modality == AttendanceModality.STANDBY) "4200" else "1000"
  AttendanceWorkType.BODEGA -> "2020"
  AttendanceWorkType.VIAJE -> "2050"
  AttendanceWorkType.CURSO -> "2040"
  else -> "2010"
}

fun roundMinutesToQuarterHour(totalMinutes: Int): Int {
  val safe = totalMinutes.coerceIn(0, 23 * 60 + 45)
  val rounded = ((safe / 15.0).roundToInt() * 15).coerceIn(0, 23 * 60 + 45)
  return rounded
}

fun formatMinutesToHhMm(totalMinutes: Int): String {
  val safe = totalMinutes.coerceIn(0, 23 * 60 + 59)
  return "%02d:%02d".format(Locale.US, safe / 60, safe % 60)
}

fun snapHhMmToQuarterHour(rawHhMm: String): String {
  val mins = parseTimeToMinutes(rawHhMm) ?: return normalizeTimeHhMm(rawHhMm)
  return formatMinutesToHhMm(roundMinutesToQuarterHour(mins))
}

fun stepQuarterHour(rawHhMm: String, deltaQuarters: Int): String {
  val base = parseTimeToMinutes(rawHhMm) ?: (8 * 60)
  val next = (base + deltaQuarters * 15).coerceIn(0, 23 * 60 + 45)
  return formatMinutesToHhMm(next)
}

fun formatHoursCommaDecimal(minutes: Int): String {
  val hrs = minutes.coerceAtLeast(0) / 60.0
  return String.format(Locale.US, "%.2f", hrs).replace('.', ',')
}

fun sortBitacoraSegments(segments: List<BitacoraSegment>): List<BitacoraSegment> =
  segments.sortedWith(
    compareBy<BitacoraSegment> { parseTimeToMinutes(it.startTime) ?: 9999 }
      .thenBy { if (it.isActive) 1 else 0 }
      .thenBy { parseTimeToMinutes(it.endTime) ?: 9999 }
  )

/**
 * Sección 11.1 del Manual CT-MAN-002:
 * - 1000 Movilización -> OT de la 1ª WTG del día.
 * - 1010 Traslado -> OT de la WTG destino; regreso en última WTG.
 * - 1900 Desmovilización -> OT de la última WTG del día.
 */
fun applySection11TransferOtRules(segments: List<BitacoraSegment>): List<BitacoraSegment> {
  val sorted = sortBitacoraSegments(segments)
  val fieldWithOt = sorted.filter {
    it.activityCode == "1100" && (it.wtg.isNotBlank() || it.ot.isNotBlank())
  }
  val firstField = fieldWithOt.firstOrNull()
  val lastField = fieldWithOt.lastOrNull()
  return sorted.mapIndexed { idx, seg ->
    when (seg.activityCode) {
      "1000" -> if (seg.ot.isBlank() && firstField != null) {
        seg.copy(wtg = seg.wtg.ifBlank { firstField.wtg }, ot = firstField.ot)
      } else seg
      "1010" -> {
        val nextField = sorted.drop(idx + 1).firstOrNull {
          it.activityCode == "1100" && (it.wtg.isNotBlank() || it.ot.isNotBlank())
        }
        val target = nextField ?: lastField ?: firstField
        if (target != null && (seg.ot.isBlank() || seg.wtg.isBlank())) {
          seg.copy(
            wtg = seg.wtg.ifBlank { target.wtg },
            ot = seg.ot.ifBlank { target.ot },
          )
        } else seg
      }
      "1900" -> if (lastField != null && (seg.ot.isBlank() || seg.wtg.isBlank())) {
        seg.copy(
          wtg = seg.wtg.ifBlank { lastField.wtg },
          ot = seg.ot.ifBlank { lastField.ot },
        )
      } else seg
      else -> seg
    }
  }
}

fun computeBitacoraDayTotals(segments: List<BitacoraSegment>): BitacoraDayTotals {
  val sorted = sortBitacoraSegments(segments)
  val absenceSeg = sorted.firstOrNull { it.isAbsence }
  var effective = 0
  var normal = 0
  var he50 = 0
  var he100 = 0
  var standby = 0
  var deviation = 0
  var lunch = 0
  val isBodegaLock = sorted.any { it.templateLockedNoHe }

  sorted.forEach { seg ->
    val mins = seg.rawDurationMinutes
    if (seg.isLunch) {
      lunch += mins
    } else if (!seg.isAbsence) {
      effective += mins
      if (seg.hasDeviation) deviation += mins
      when (seg.resolvedHourType) {
        BitacoraHourType.HE50 -> he50 += mins
        BitacoraHourType.HE100 -> he100 += mins
        BitacoraHourType.STANDBY -> standby += mins
        BitacoraHourType.NORMAL -> normal += mins
        BitacoraHourType.ALMUERZO -> Unit
      }
    }
  }

  return BitacoraDayTotals(
    effectiveMinutes = effective,
    normalMinutes = normal,
    overtime50Minutes = he50,
    overtime100Minutes = he100,
    standbyMinutes = standby,
    deviationMinutes = deviation,
    lunchMinutes = lunch,
    isOverStandard8h = effective > 8 * 60 || he50 > 0 || he100 > 0,
    deviationWarning1h45 = deviation >= 105,
    deviationReached2hCap = deviation >= 120,
    isFullDayAbsence = absenceSeg != null,
    absenceCode = absenceSeg?.activityCode.orEmpty(),
    isBodegaNoHeLocked = isBodegaLock,
  )
}

/**
 * Propuesta A: Máquina de estados contextual (máx 4 botones según tramo activo).
 */
fun nextContextualActionsFor(segments: List<BitacoraSegment>): List<BitacoraContextualAction> {
  val sorted = sortBitacoraSegments(segments)
  if (sorted.any { it.isAbsence }) {
    return emptyList()
  }
  val active = sorted.lastOrNull { it.isActive } ?: sorted.lastOrNull()
  if (active == null) {
    return listOf(
      BitacoraContextualAction(
        id = "start_1000",
        code = "1000",
        title = "Movilización",
        subtitle = "1000 · Charla / AST",
        colorHex = 0xFFF97316,
      ),
      BitacoraContextualAction(
        id = "start_1010",
        code = "1010",
        title = "Ir a WTG",
        subtitle = "1010 · Traslado",
        colorHex = 0xFF3B82F6,
      ),
      BitacoraContextualAction(
        id = "start_1100",
        code = "1100",
        title = "Tiempo Turbina",
        subtitle = "1100 · Terreno OT",
        colorHex = 0xFF16A34A,
      ),
      BitacoraContextualAction(
        id = "start_2020",
        code = "2020",
        title = "Bodega / Interna",
        subtitle = "2020 · Costo CORE-TEC",
        colorHex = 0xFF7C3AED,
      ),
    )
  }

  if (active.hasDeviation && active.isActive) {
    return listOf(
      BitacoraContextualAction(
        id = "resume_1100",
        code = "1100",
        title = "Retomar Turbina",
        subtitle = "1100 · Trabajo efectivo",
        colorHex = 0xFF16A34A,
        isReturnToWorkFromDeviation = true,
      ),
      BitacoraContextualAction(
        id = "reassign_2020",
        code = "2020",
        title = "Reasignar Bodega",
        subtitle = "2020 · Si > 2h",
        colorHex = 0xFF7C3AED,
      ),
      BitacoraContextualAction(
        id = "to_4200",
        code = "4200",
        title = "Stand by",
        subtitle = "4200 · Exige respaldo",
        colorHex = 0xFFDC2626,
      ),
      BitacoraContextualAction(
        id = "finish_day",
        code = "1900",
        title = "Fin Jornada",
        subtitle = "1010 + 1900 Desmov.",
        colorHex = 0xFFEA580C,
        closesDay = true,
        includesReturnTransfer = true,
      ),
    )
  }

  return when (active.activityCode) {
    "1000" -> listOf(
      BitacoraContextualAction(
        id = "go_wtg_1010",
        code = "1010",
        title = "Salir a WTG",
        subtitle = "Inicia 1010 Traslado",
        colorHex = 0xFF3B82F6,
      ),
      BitacoraContextualAction(
        id = "enter_1100",
        code = "1100",
        title = "Entrar a Turbina",
        subtitle = "1100 · Tiempo WTG",
        colorHex = 0xFF16A34A,
      ),
      BitacoraContextualAction(
        id = "to_4200",
        code = "4200",
        title = "Stand by",
        subtitle = "4200 · Con respaldo",
        colorHex = 0xFFDC2626,
      ),
      BitacoraContextualAction(
        id = "finish_1900",
        code = "1900",
        title = "Fin Jornada",
        subtitle = "1900 · Desmovilización",
        colorHex = 0xFFEA580C,
        closesDay = true,
      ),
    )

    "1010" -> listOf(
      BitacoraContextualAction(
        id = "enter_1100",
        code = "1100",
        title = "Entrar a Turbina",
        subtitle = "1100 · Trabajo WTG",
        colorHex = 0xFF16A34A,
      ),
      BitacoraContextualAction(
        id = "to_4100",
        code = "4100",
        title = "Almuerzo",
        subtitle = "4100 (0,00 h)",
        colorHex = 0xFF64748B,
      ),
      BitacoraContextualAction(
        id = "to_4200",
        code = "4200",
        title = "Stand by",
        subtitle = "4200 · Con respaldo",
        colorHex = 0xFFDC2626,
      ),
      BitacoraContextualAction(
        id = "finish_1900",
        code = "1900",
        title = "Fin Jornada",
        subtitle = "1900 · Desmovilización",
        colorHex = 0xFFEA580C,
        closesDay = true,
      ),
    )

    "1100" -> listOf(
      BitacoraContextualAction(
        id = "change_wtg_1010",
        code = "1010",
        title = "⇄ Cambiar WTG",
        subtitle = "Inicia 1010 Traslado",
        colorHex = 0xFF3B82F6,
      ),
      BitacoraContextualAction(
        id = "dev_0030",
        code = "1100",
        deviationCode = "0030",
        title = "⚠ Desviación",
        subtitle = "0020 / 0030 (≤2h)",
        colorHex = 0xFFF59E0B,
      ),
      BitacoraContextualAction(
        id = "to_4100",
        code = "4100",
        title = "Almuerzo",
        subtitle = "4100 (0,00 h)",
        colorHex = 0xFF64748B,
      ),
      BitacoraContextualAction(
        id = "finish_day",
        code = "1900",
        title = "Fin Jornada",
        subtitle = "1010 + 1900 Desmov.",
        colorHex = 0xFFEA580C,
        closesDay = true,
        includesReturnTransfer = true,
      ),
    )

    "4100" -> listOf(
      BitacoraContextualAction(
        id = "back_1100",
        code = "1100",
        title = "Volver a Turbina",
        subtitle = "1100 · Continuar WTG",
        colorHex = 0xFF16A34A,
      ),
      BitacoraContextualAction(
        id = "to_1200",
        code = "1200",
        title = "Informes",
        subtitle = "1200 · Reporte técnico",
        colorHex = 0xFF06B6D4,
      ),
      BitacoraContextualAction(
        id = "to_2020",
        code = "2020",
        title = "Bodega / Taller",
        subtitle = "2020 · Tarea interna",
        colorHex = 0xFF7C3AED,
      ),
      BitacoraContextualAction(
        id = "finish_day",
        code = "1900",
        title = "Fin Jornada",
        subtitle = "1010 + 1900 Desmov.",
        colorHex = 0xFFEA580C,
        closesDay = true,
      ),
    )

    "1200", "4200" -> listOf(
      BitacoraContextualAction(
        id = "back_1100",
        code = "1100",
        title = "Tiempo Turbina",
        subtitle = "1100 · Terreno OT",
        colorHex = 0xFF16A34A,
      ),
      BitacoraContextualAction(
        id = "to_1010",
        code = "1010",
        title = "Traslado WTG",
        subtitle = "1010 · Cambio / regreso",
        colorHex = 0xFF3B82F6,
      ),
      BitacoraContextualAction(
        id = "to_4100",
        code = "4100",
        title = "Almuerzo",
        subtitle = "4100 (0,00 h)",
        colorHex = 0xFF64748B,
      ),
      BitacoraContextualAction(
        id = "finish_1900",
        code = "1900",
        title = "Fin Jornada",
        subtitle = "1900 · Desmovilización",
        colorHex = 0xFFEA580C,
        closesDay = true,
      ),
    )

    else -> listOf(
      BitacoraContextualAction(
        id = "to_4100",
        code = "4100",
        title = "Almuerzo",
        subtitle = "4100 (0,00 h)",
        colorHex = 0xFF64748B,
      ),
      BitacoraContextualAction(
        id = "to_1200",
        code = "1200",
        title = "Informes",
        subtitle = "1200 · Informes técnicos",
        colorHex = 0xFF06B6D4,
      ),
      BitacoraContextualAction(
        id = "to_1100",
        code = "1100",
        title = "Tiempo Turbina",
        subtitle = "1100 · Terreno OT",
        colorHex = 0xFF16A34A,
      ),
      BitacoraContextualAction(
        id = "finish_1900",
        code = "1900",
        title = "Cerrar Jornada",
        subtitle = "Cerrar tramo actual",
        colorHex = 0xFFEA580C,
        closesDay = true,
      ),
    )
  }
}

fun buildTemplateSegments(
  template: BitacoraQuickTemplate,
  projectId: String,
  projectName: String,
  wtg1: String,
  ot1: String,
  wtg2: String = "",
  ot2: String = "",
  repairDescription: String = "Reparación en turbina",
): List<BitacoraSegment> {
  val cleanWtg1 = wtg1.trim().ifBlank { "WTG 01" }
  val cleanOt1 = ot1.trim().ifBlank { "OT-001" }
  val cleanWtg2 = wtg2.trim().ifBlank { cleanWtg1 }
  val cleanOt2 = ot2.trim().ifBlank { cleanOt1 }
  val desc = repairDescription.trim().ifBlank { "Reparación en turbina" }

  return when (template) {
    BitacoraQuickTemplate.STANDARD_1_WTG -> listOf(
      BitacoraSegment(
        id = "tpl_1000",
        activityCode = "1000",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg1,
        ot = cleanOt1,
        startTime = "08:00",
        endTime = "08:30",
        description = "Charla, AST y preparación",
      ),
      BitacoraSegment(
        id = "tpl_1010_a",
        activityCode = "1010",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg1,
        ot = cleanOt1,
        startTime = "08:30",
        endTime = "09:00",
        description = "Traslado a $cleanWtg1",
      ),
      BitacoraSegment(
        id = "tpl_1100_am",
        activityCode = "1100",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg1,
        ot = cleanOt1,
        startTime = "09:00",
        endTime = "13:00",
        description = desc,
      ),
      BitacoraSegment(
        id = "tpl_4100",
        activityCode = "4100",
        hourType = BitacoraHourType.ALMUERZO.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg1,
        ot = cleanOt1,
        startTime = "13:00",
        endTime = "14:00",
        description = "Almuerzo",
      ),
      BitacoraSegment(
        id = "tpl_1100_pm",
        activityCode = "1100",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg1,
        ot = cleanOt1,
        startTime = "14:00",
        endTime = "16:00",
        description = desc,
      ),
      BitacoraSegment(
        id = "tpl_1010_b",
        activityCode = "1010",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg1,
        ot = cleanOt1,
        startTime = "16:00",
        endTime = "16:30",
        description = "Regreso a bodega",
      ),
      BitacoraSegment(
        id = "tpl_1900",
        activityCode = "1900",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg1,
        ot = cleanOt1,
        startTime = "16:30",
        endTime = "17:00",
        description = "Orden y registro de horas",
      ),
    )

    BitacoraQuickTemplate.TWO_WTG_CHANGE -> listOf(
      BitacoraSegment(
        id = "tpl2_1000",
        activityCode = "1000",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg1,
        ot = cleanOt1,
        startTime = "08:00",
        endTime = "08:30",
        description = "Charla, AST y preparación",
      ),
      BitacoraSegment(
        id = "tpl2_1010_1",
        activityCode = "1010",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg1,
        ot = cleanOt1,
        startTime = "08:30",
        endTime = "09:00",
        description = "Traslado a $cleanWtg1",
      ),
      BitacoraSegment(
        id = "tpl2_1100_1",
        activityCode = "1100",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg1,
        ot = cleanOt1,
        startTime = "09:00",
        endTime = "12:00",
        description = desc,
      ),
      BitacoraSegment(
        id = "tpl2_1010_2",
        activityCode = "1010",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg2,
        ot = cleanOt2,
        startTime = "12:00",
        endTime = "12:30",
        description = "Traslado a $cleanWtg2",
      ),
      BitacoraSegment(
        id = "tpl2_4100",
        activityCode = "4100",
        hourType = BitacoraHourType.ALMUERZO.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg2,
        ot = cleanOt2,
        startTime = "12:30",
        endTime = "13:30",
        description = "Almuerzo",
      ),
      BitacoraSegment(
        id = "tpl2_1100_2",
        activityCode = "1100",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg2,
        ot = cleanOt2,
        startTime = "13:30",
        endTime = "16:00",
        description = desc,
      ),
      BitacoraSegment(
        id = "tpl2_1010_3",
        activityCode = "1010",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg2,
        ot = cleanOt2,
        startTime = "16:00",
        endTime = "16:30",
        description = "Regreso desde $cleanWtg2",
      ),
      BitacoraSegment(
        id = "tpl2_1900",
        activityCode = "1900",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName,
        wtg = cleanWtg2,
        ot = cleanOt2,
        startTime = "16:30",
        endTime = "17:00",
        description = "Desmovilización y registro",
      ),
    )

    BitacoraQuickTemplate.BODEGA_BAD_WEATHER -> listOf(
      BitacoraSegment(
        id = "tpl3_2020_am",
        activityCode = "2020",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName.ifBlank { "Bodega Central" },
        wtg = "",
        ot = "",
        startTime = "08:00",
        endTime = "12:00",
        description = "Trabajo en bodega / taller por mal tiempo",
        templateLockedNoHe = true,
      ),
      BitacoraSegment(
        id = "tpl3_4100",
        activityCode = "4100",
        hourType = BitacoraHourType.ALMUERZO.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName.ifBlank { "Bodega Central" },
        startTime = "12:00",
        endTime = "13:00",
        description = "Almuerzo",
        templateLockedNoHe = true,
      ),
      BitacoraSegment(
        id = "tpl3_2020_pm",
        activityCode = "2020",
        hourType = BitacoraHourType.NORMAL.id,
        projectId = projectId,
        projectName = projectName,
        costCenter = projectName.ifBlank { "Bodega Central" },
        wtg = "",
        ot = "",
        startTime = "13:00",
        endTime = "17:00",
        description = "Preparación de kits y herramientas en bodega",
        templateLockedNoHe = true,
      ),
    )
  }
}

/**
 * Proyecta los tramos de Bitácora Avanzada hacia el registro clásico de Asistencia
 * (para que Entrada, Hora de almuerzo y Salida vayan con normalidad al Excel existente).
 */
fun computeClassicAttendanceSyncSummary(
  segments: List<BitacoraSegment>,
  fallbackProjectId: String = "",
): ClassicAttendanceSyncSummary {
  val sorted = sortBitacoraSegments(segments)
  val absence = sorted.firstOrNull { it.isAbsence }
  if (absence != null) {
    return ClassicAttendanceSyncSummary(
      entryTime = "",
      lunchTime = "",
      exitTime = "",
      workType = AttendanceWorkType.CASA,
      modality = AttendanceModality.NORMAL,
      projectId = absence.projectId.ifBlank { fallbackProjectId },
      isOpenShift = false,
      absenceNote = "${absence.activityCode} ${absence.spec.label}".take(150),
    )
  }

  val nonAbsence = sorted.filter { !it.isAbsence && normalizeTimeHhMm(it.startTime).isNotBlank() }
  if (nonAbsence.isEmpty()) {
    return ClassicAttendanceSyncSummary(
      entryTime = "",
      lunchTime = "",
      exitTime = "",
      workType = AttendanceWorkType.PROYECTO,
      modality = AttendanceModality.NORMAL,
      projectId = fallbackProjectId,
      isOpenShift = false,
    )
  }

  val firstEntry = nonAbsence.minByOrNull { parseTimeToMinutes(it.startTime) ?: 9999 }?.startTime.orEmpty()
  val lunchStart = nonAbsence.firstOrNull { it.isLunch }?.startTime.orEmpty()
  val hasActiveOpen = nonAbsence.any { it.isActive || normalizeTimeHhMm(it.endTime).isBlank() }
  val closedEnd = if (hasActiveOpen) {
    ""
  } else {
    nonAbsence
      .filter { normalizeTimeHhMm(it.endTime).isNotBlank() }
      .maxByOrNull { parseTimeToMinutes(it.endTime) ?: -1 }
      ?.endTime
      .orEmpty()
  }

  val hasField1xxx = nonAbsence.any { it.activityCode.startsWith("1") }
  val hasStandby = nonAbsence.any { it.activityCode == "4200" }
  val internalSeg = nonAbsence.firstOrNull { it.activityCode.startsWith("2") }

  val mappedWorkType = when {
    hasField1xxx || hasStandby -> AttendanceWorkType.PROYECTO
    internalSeg?.activityCode == "2020" -> AttendanceWorkType.BODEGA
    internalSeg?.activityCode == "2050" -> AttendanceWorkType.VIAJE
    internalSeg?.activityCode == "2040" -> AttendanceWorkType.CURSO
    internalSeg != null -> AttendanceWorkType.OFICINA
    else -> AttendanceWorkType.PROYECTO
  }

  val mappedModality = if (mappedWorkType == AttendanceWorkType.PROYECTO && !hasField1xxx && hasStandby) {
    AttendanceModality.STANDBY
  } else {
    AttendanceModality.NORMAL
  }

  val primaryProjId = nonAbsence
    .firstOrNull { it.activityCode == "1100" && it.projectId.isNotBlank() }?.projectId
    ?: nonAbsence.firstOrNull { it.projectId.isNotBlank() }?.projectId
    ?: fallbackProjectId

  return ClassicAttendanceSyncSummary(
    entryTime = normalizeTimeHhMm(firstEntry),
    lunchTime = normalizeTimeHhMm(lunchStart),
    exitTime = normalizeTimeHhMm(closedEnd),
    workType = mappedWorkType,
    modality = mappedModality,
    projectId = primaryProjId,
    isOpenShift = hasActiveOpen,
  )
}
