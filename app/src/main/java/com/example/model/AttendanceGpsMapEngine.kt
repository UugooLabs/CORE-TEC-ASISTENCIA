package com.example.model

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

enum class GpsMapPeriodMode(val label: String) {
  DAY("Diaria"),
  WEEK("Semanal"),
  MONTH("Mensual"),
}

enum class GpsMapLayerMode(val label: String) {
  SATELLITE("Satelital"),
  STREET("Vial"),
  VECTOR("Vectorial (0 KB)"),
}

enum class GpsMapPointFilter(val label: String) {
  ALL("Todos"),
  ENTRY("Ingresos"),
  EXIT("Salidas"),
}

enum class GpsObservationBadgeType {
  MANUAL,
  OUT_OF_DATE,
  ADMIN,
  GROUP,
}

data class GpsObservationBadge(
  val type: GpsObservationBadgeType,
  val label: String,
)

data class GpsObservationSummary(
  val isManual: Boolean,
  val isOutOfDate: Boolean,
  val markedDateKey: String,
  val isRegisteredByAdmin: Boolean,
  val isMarkedByPeer: Boolean,
  val registeredByName: String,
  val badges: List<GpsObservationBadge>,
) {
  val hasAnyObservation: Boolean get() = badges.isNotEmpty()
}

data class GpsMapPlace(
  val key: String,
  val isBodega: Boolean,
  val projectId: String,
  val label: String,
  val shortLabel: String,
  val defaultRadiusKm: Double,
  val defaultLayer: GpsMapLayerMode,
  val project: Project? = null,
)

data class GpsMapPeriodWindow(
  val mode: GpsMapPeriodMode,
  val anchorDateKey: String,
  val startDateKey: String,
  val endDateKey: String,
  val label: String,
)

data class GpsMapBoundingBox(
  val centerLat: Double,
  val centerLon: Double,
  val minLat: Double,
  val maxLat: Double,
  val minLon: Double,
  val maxLon: Double,
)

data class GpsMapPoint(
  val id: String,
  val recordId: String,
  val userKey: String,
  val displayName: String,
  val initials: String,
  val colorArgb: Long,
  val dateKey: String,
  val displayDate: String,
  val timeHhMm: String,
  val isExit: Boolean,
  val lat: Double,
  val lon: Double,
  val modality: String,
  val note: String,
  val distanceFromNormalKm: Double,
  val isOutlier: Boolean,
  val observations: GpsObservationSummary,
  val googleMapsUrl: String,
)

data class GpsMapSegment(
  val userKey: String,
  val colorArgb: Long,
  val from: GpsMapPoint,
  val to: GpsMapPoint,
)

data class GpsMapZone(
  val id: String,
  val zoneIndex: Int,
  val title: String,
  val centerLat: Double,
  val centerLon: Double,
  val distanceFromNormalKm: Double,
  val bbox: GpsMapBoundingBox,
  val points: List<GpsMapPoint>,
  val segments: List<GpsMapSegment> = emptyList(),
  val googleMapsUrl: String,
)

data class GpsMapUserLegend(
  val userKey: String,
  val email: String,
  val displayName: String,
  val initials: String,
  val colorArgb: Long,
  val pointCount: Int,
  val outlierCount: Int,
  val noGpsCount: Int,
)

data class GpsNoCoordRecord(
  val id: String,
  val userKey: String,
  val displayName: String,
  val initials: String,
  val colorArgb: Long,
  val dateKey: String,
  val displayDate: String,
  val entryTime: String,
  val exitTime: String,
  val modality: String,
  val note: String,
  val observations: GpsObservationSummary,
)

data class AttendanceGpsMapSnapshot(
  val places: List<GpsMapPlace>,
  val activePlace: GpsMapPlace?,
  val period: GpsMapPeriodWindow,
  val normalRadiusKm: Double,
  val normalZone: GpsMapZone?,
  val outlierZones: List<GpsMapZone>,
  val allPoints: List<GpsMapPoint>,
  val noGpsRecords: List<GpsNoCoordRecord>,
  val users: List<GpsMapUserLegend>,
  val selectedUserKey: String,
  val totalRecordsInPeriod: Int,
)

data class StaticTileCoord(
  val z: Int,
  val x: Int,
  val y: Int,
  val drawX: Float,
  val drawY: Float,
)

data class StaticTileViewport(
  val zoom: Int,
  val width: Float,
  val height: Float,
  val originWorldX: Double,
  val originWorldY: Double,
  val metersPerPixel: Double,
  val tiles: List<StaticTileCoord>,
) {
  fun project(lat: Double, lon: Double): Pair<Float, Float> {
    val (wx, wy) = AttendanceGpsMapEngine.latLonToWorldPx(lat, lon, zoom)
    return (wx - originWorldX).toFloat() to (wy - originWorldY).toFloat()
  }
}

object AttendanceGpsMapEngine {

  const val DEFAULT_PROJECT_RADIUS_KM = 8.0
  const val DEFAULT_BODEGA_RADIUS_KM = 1.5
  private const val EARTH_RADIUS_KM = 6371.0
  private const val TILE_SIZE = 256.0

  val RADIUS_OPTIONS_KM = listOf(0.5, 1.5, 3.0, 5.0, 8.0, 15.0, 25.0)

  val USER_PALETTE_ARGB: List<Long> = listOf(
    0xFF22C55E,
    0xFF3B82F6,
    0xFFF59E0B,
    0xFFEF4444,
    0xFFA855F7,
    0xFF06B6D4,
    0xFFEC4899,
    0xFF84CC16,
    0xFFF97316,
    0xFF14B8A6,
    0xFF6366F1,
    0xFFEAB308,
    0xFFF43F5E,
    0xFF0EA5E9,
    0xFF10B981,
    0xFFD946EF,
  )

  private val MONTHS_SHORT_ES = listOf(
    "ene", "feb", "mar", "abr", "may", "jun",
    "jul", "ago", "sep", "oct", "nov", "dic",
  )

  private val MONTHS_FULL_ES = listOf(
    "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
    "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
  )

  fun isValidCoordinate(lat: Double?, lon: Double?): Boolean {
    if (lat == null || lon == null) return false
    if (!lat.isFinite() || !lon.isFinite()) return false
    if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) return false
    if (abs(lat) < 1e-4 && abs(lon) < 1e-4) return false
    return true
  }

  fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val rad = PI / 180.0
    val dLat = (lat2 - lat1) * rad
    val dLon = (lon2 - lon1) * rad
    val a =
      sin(dLat / 2) * sin(dLat / 2) +
        cos(lat1 * rad) * cos(lat2 * rad) * sin(dLon / 2) * sin(dLon / 2)
    val c = 2.0 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
    return EARTH_RADIUS_KM * c
  }

  fun formatDistanceShort(km: Double): String {
    if (!km.isFinite() || km < 0.0) return "0 m"
    if (km < 1.0) return "${(km * 1000.0).roundToInt()} m"
    if (km < 10.0) return String.format(Locale.US, "%.1f km", km)
    return "${km.roundToInt()} km"
  }

  fun formatIsoToShortDisplay(dateKey: String): String {
    val parts = dateKey.trim().split("-")
    if (parts.size != 3) return dateKey
    return "${parts[2]}/${parts[1]}/${parts[0]}"
  }

  private fun parseIsoCalendar(dateKey: String): Calendar {
    val cal = Calendar.getInstance()
    val parts = dateKey.trim().split("-").mapNotNull { it.toIntOrNull() }
    if (parts.size == 3) {
      cal.set(Calendar.YEAR, parts[0])
      cal.set(Calendar.MONTH, (parts[1] - 1).coerceIn(0, 11))
      cal.set(Calendar.DAY_OF_MONTH, parts[2].coerceIn(1, 31))
    }
    cal.set(Calendar.HOUR_OF_DAY, 12)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal
  }

  private fun calendarToIso(cal: Calendar): String =
    String.format(
      Locale.US,
      "%04d-%02d-%02d",
      cal.get(Calendar.YEAR),
      cal.get(Calendar.MONTH) + 1,
      cal.get(Calendar.DAY_OF_MONTH),
    )

  fun dateKeyFromMillis(millis: Long): String {
    if (millis <= 0L) return ""
    return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(millis))
  }

  fun computePeriodWindow(
    anchorDateKey: String = currentTodayDateKey(),
    mode: GpsMapPeriodMode = GpsMapPeriodMode.WEEK,
  ): GpsMapPeriodWindow {
    val base = parseIsoCalendar(anchorDateKey.ifBlank { currentTodayDateKey() })
    val cleanAnchor = calendarToIso(base)
    return when (mode) {
      GpsMapPeriodMode.DAY -> {
        val label = "${base.get(Calendar.DAY_OF_MONTH)} ${MONTHS_SHORT_ES[base.get(Calendar.MONTH)]} ${base.get(Calendar.YEAR)}"
        GpsMapPeriodWindow(mode, cleanAnchor, cleanAnchor, cleanAnchor, label)
      }
      GpsMapPeriodMode.MONTH -> {
        val start = (base.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
        val end = (base.clone() as Calendar).apply {
          set(Calendar.DAY_OF_MONTH, getActualMaximum(Calendar.DAY_OF_MONTH))
        }
        val label = "${MONTHS_FULL_ES[base.get(Calendar.MONTH)]} ${base.get(Calendar.YEAR)}"
        GpsMapPeriodWindow(mode, cleanAnchor, calendarToIso(start), calendarToIso(end), label)
      }
      GpsMapPeriodMode.WEEK -> {
        val dow = base.get(Calendar.DAY_OF_WEEK) // Sun=1, Mon=2..Sat=7
        val diffToMon = if (dow == Calendar.SUNDAY) -6 else Calendar.MONDAY - dow
        val start = (base.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, diffToMon) }
        val end = (start.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, 6) }
        val sameMonth = start.get(Calendar.MONTH) == end.get(Calendar.MONTH)
        val label = if (sameMonth) {
          "${start.get(Calendar.DAY_OF_MONTH)}–${end.get(Calendar.DAY_OF_MONTH)} ${MONTHS_SHORT_ES[end.get(Calendar.MONTH)]} ${end.get(Calendar.YEAR)}"
        } else {
          "${start.get(Calendar.DAY_OF_MONTH)} ${MONTHS_SHORT_ES[start.get(Calendar.MONTH)]} – ${end.get(Calendar.DAY_OF_MONTH)} ${MONTHS_SHORT_ES[end.get(Calendar.MONTH)]} ${end.get(Calendar.YEAR)}"
        }
        GpsMapPeriodWindow(mode, cleanAnchor, calendarToIso(start), calendarToIso(end), label)
      }
    }
  }

  fun shiftAnchorDate(anchorDateKey: String, mode: GpsMapPeriodMode, delta: Int): String {
    val cal = parseIsoCalendar(anchorDateKey.ifBlank { currentTodayDateKey() })
    when (mode) {
      GpsMapPeriodMode.DAY -> cal.add(Calendar.DAY_OF_MONTH, delta)
      GpsMapPeriodMode.WEEK -> cal.add(Calendar.DAY_OF_MONTH, delta * 7)
      GpsMapPeriodMode.MONTH -> {
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.add(Calendar.MONTH, delta)
      }
    }
    return calendarToIso(cal)
  }

  fun stableUserColorArgb(userKey: String, usedColors: MutableSet<Long>? = null): Long {
    val clean = userKey.trim().lowercase(Locale.ROOT)
    var hash = -2128831035 // FNV-1a 32-bit offset basis
    for (ch in clean) {
      hash = hash xor ch.code
      hash *= 16777619
    }
    val baseIdx = ((hash % USER_PALETTE_ARGB.size) + USER_PALETTE_ARGB.size) % USER_PALETTE_ARGB.size
    if (usedColors == null) return USER_PALETTE_ARGB[baseIdx]
    for (offset in USER_PALETTE_ARGB.indices) {
      val candidate = USER_PALETTE_ARGB[(baseIdx + offset) % USER_PALETTE_ARGB.size]
      if (usedColors.add(candidate)) return candidate
    }
    return USER_PALETTE_ARGB[baseIdx]
  }

  fun initialsFromName(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
      parts.isEmpty() -> "US"
      parts.size == 1 -> parts[0].take(2).uppercase(Locale.ROOT)
      else -> "${parts[0].first()}${parts[1].first()}".uppercase(Locale.ROOT)
    }
  }

  fun buildAvailablePlaces(projects: List<Project>): List<GpsMapPlace> {
    val realPlaces = projects
      .filter { !it.deleted && it.id.isNotBlank() && !isStandaloneAttendanceProjectId(it.id) }
      .sortedBy { it.name.lowercase(Locale.ROOT) }
      .map { p ->
        val lbl = if (p.code.isNotBlank()) "${p.code} · ${p.name}" else p.name.ifBlank { "Proyecto" }
        GpsMapPlace(
          key = "PROJECT:${p.id}",
          isBodega = false,
          projectId = p.id,
          label = lbl,
          shortLabel = p.name.ifBlank { p.code.ifBlank { "Proyecto" } },
          defaultRadiusKm = DEFAULT_PROJECT_RADIUS_KM,
          defaultLayer = GpsMapLayerMode.SATELLITE,
          project = p,
        )
      }
    val bodega = GpsMapPlace(
      key = "BODEGA",
      isBodega = true,
      projectId = STANDALONE_BODEGA_PROJECT_ID,
      label = "Bodega",
      shortLabel = "Bodega",
      defaultRadiusKm = DEFAULT_BODEGA_RADIUS_KM,
      defaultLayer = GpsMapLayerMode.STREET,
      project = null,
    )
    return realPlaces + bodega
  }

  fun recordMatchesPlace(rec: AttendanceRecord, placeKey: String): Boolean {
    if (rec.id.startsWith("auto_")) return false
    val wt = rec.resolvedWorkType
    if (wt == AttendanceWorkType.CASA) return false
    if (placeKey == "BODEGA") {
      return wt == AttendanceWorkType.BODEGA || rec.projectId == STANDALONE_BODEGA_PROJECT_ID
    }
    if (placeKey.startsWith("PROJECT:")) {
      val pid = placeKey.removePrefix("PROJECT:")
      return rec.projectId == pid && wt != AttendanceWorkType.BODEGA
    }
    return false
  }

  private fun isAdminEmail(
    emailLower: String,
    project: Project?,
    workerProfiles: List<WorkerProfile>,
    adminEmailsExtra: Set<String>,
  ): Boolean {
    if (emailLower.isBlank()) return false
    if (emailLower in adminEmailsExtra) return true
    if (
      project != null &&
      (project.ownerEmail.equals(emailLower, ignoreCase = true) ||
        project.adminEmails.any { it.equals(emailLower, ignoreCase = true) })
    ) {
      return project.adminTierForEmail(emailLower) != AdminTier.CORPORATE
    }
    val wp = workerProfiles.firstOrNull { it.normalizedEmail == emailLower } ?: return false
    val tier = wp.resolvedAdminTier
    val role = wp.role.trim().uppercase(Locale.ROOT)
    return (role == "ADMIN" || role == "OWNER" || tier == AdminTier.PLATINUM) &&
      tier != AdminTier.CORPORATE
  }

  fun classifyObservations(
    rec: AttendanceRecord,
    project: Project? = null,
    workerProfiles: List<WorkerProfile> = emptyList(),
    projects: List<Project> = emptyList(),
    adminEmailsExtra: Set<String> = emptySet(),
  ): GpsObservationSummary {
    val note = rec.note.trim()
    val isManual = rec.manualTime || Regex("manual|editad", RegexOption.IGNORE_CASE).containsMatchIn(note)
    val markedDateKey = dateKeyFromMillis(rec.markedAtMillis)
    val isOutOfDate =
      (markedDateKey.isNotBlank() && rec.dateKey.isNotBlank() && markedDateKey != rec.dateKey) ||
        Regex("fecha\\s+pasada|fuera\\s+de\\s+fecha|retroactiv", RegexOption.IGNORE_CASE).containsMatchIn(note)

    val targetEmail = rec.userEmail.trim().lowercase(Locale.ROOT)
    val markerEmail = rec.markedByEmail.trim().lowercase(Locale.ROOT)
    val isDifferentActor =
      markerEmail.isNotBlank() && markerEmail != "sistema" && markerEmail != targetEmail

    val markerName = if (isDifferentActor) {
      resolveProfileDisplayName(
        email = markerEmail,
        fallbackName = rec.markedByName.ifBlank { markerEmail },
        workerProfiles = workerProfiles,
        projects = projects,
      ).ifBlank { rec.markedByName.ifBlank { markerEmail } }
    } else {
      ""
    }

    val isAdmin = isDifferentActor && isAdminEmail(markerEmail, project, workerProfiles, adminEmailsExtra)
    val isPeer = isDifferentActor && !isAdmin

    val badges = buildList {
      if (isManual) add(GpsObservationBadge(GpsObservationBadgeType.MANUAL, "Manual"))
      if (isOutOfDate) {
        val lbl = if (markedDateKey.isNotBlank()) {
          "Fuera de fecha (${formatIsoToShortDisplay(markedDateKey)})"
        } else {
          "Fuera de fecha"
        }
        add(GpsObservationBadge(GpsObservationBadgeType.OUT_OF_DATE, lbl))
      }
      if (isAdmin) {
        add(GpsObservationBadge(GpsObservationBadgeType.ADMIN, "Registrado por Admin ($markerName)"))
      } else if (isPeer) {
        add(GpsObservationBadge(GpsObservationBadgeType.GROUP, "Marcado en grupo ($markerName)"))
      }
    }

    return GpsObservationSummary(
      isManual = isManual,
      isOutOfDate = isOutOfDate,
      markedDateKey = markedDateKey,
      isRegisteredByAdmin = isAdmin,
      isMarkedByPeer = isPeer,
      registeredByName = markerName,
      badges = badges,
    )
  }

  private fun median(values: List<Double>): Double {
    if (values.isEmpty()) return 0.0
    val sorted = values.sorted()
    val mid = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2.0
  }

  fun computeRobustNormalCenter(
    coords: List<Pair<Double, Double>>,
    normalRadiusKm: Double,
  ): Pair<Double, Double>? {
    if (coords.isEmpty()) return null
    if (coords.size == 1) return coords.first()
    val radius = max(0.5, normalRadiusKm)
    var bestCluster = listOf(coords.first())
    for (p in coords) {
      val neighbors = coords.filter { haversineKm(p.first, p.second, it.first, it.second) <= radius }
      if (neighbors.size > bestCluster.size) {
        bestCluster = neighbors
      }
    }
    return median(bestCluster.map { it.first }) to median(bestCluster.map { it.second })
  }

  private fun buildBoundingBox(
    coords: List<Pair<Double, Double>>,
    centerLat: Double,
    centerLon: Double,
    minHalfSpanKm: Double,
  ): GpsMapBoundingBox {
    var minLat = centerLat
    var maxLat = centerLat
    var minLon = centerLon
    var maxLon = centerLon
    for ((lat, lon) in coords) {
      if (lat < minLat) minLat = lat
      if (lat > maxLat) maxLat = lat
      if (lon < minLon) minLon = lon
      if (lon > maxLon) maxLon = lon
    }
    val cosLat = max(abs(cos(centerLat * PI / 180.0)), 0.2)
    val halfLatKm = max(minHalfSpanKm, ((maxLat - minLat) / 2.0) * 111.32 * 1.45)
    val halfLonKm = max(minHalfSpanKm * 1.35, ((maxLon - minLon) / 2.0) * 111.32 * cosLat * 1.45)
    val latDeg = halfLatKm / 111.32
    val lonDeg = halfLonKm / (111.32 * cosLat)
    val boxLat = (minLat + maxLat) / 2.0
    val boxLon = (minLon + maxLon) / 2.0
    return GpsMapBoundingBox(
      centerLat = boxLat,
      centerLon = boxLon,
      minLat = boxLat - latDeg,
      maxLat = boxLat + latDeg,
      minLon = boxLon - lonDeg,
      maxLon = boxLon + lonDeg,
    )
  }

  private fun clusterOutliers(
    outliers: List<GpsMapPoint>,
    normalCenter: Pair<Double, Double>?,
    clusterRadiusKm: Double,
  ): List<GpsMapZone> {
    data class MutableCluster(val seedLat: Double, val seedLon: Double, val points: MutableList<GpsMapPoint>)
    val clusters = mutableListOf<MutableCluster>()
    val radius = max(2.0, clusterRadiusKm)
    for (pt in outliers) {
      var best: MutableCluster? = null
      var bestDist = Double.POSITIVE_INFINITY
      for (c in clusters) {
        val d = haversineKm(pt.lat, pt.lon, c.seedLat, c.seedLon)
        if (d <= radius && d < bestDist) {
          bestDist = d
          best = c
        }
      }
      if (best != null) {
        best.points += pt
      } else {
        clusters += MutableCluster(pt.lat, pt.lon, mutableListOf(pt))
      }
    }
    return clusters.mapIndexed { idx, c ->
      val cLat = median(c.points.map { it.lat })
      val cLon = median(c.points.map { it.lon })
      val distKm = normalCenter?.let { haversineKm(it.first, it.second, cLat, cLon) } ?: 0.0
      val bbox = buildBoundingBox(c.points.map { it.lat to it.lon }, cLat, cLon, 0.55)
      GpsMapZone(
        id = "outlier_zone_${idx + 1}",
        zoneIndex = idx + 1,
        title = "Zona lejana #${idx + 1}",
        centerLat = cLat,
        centerLon = cLon,
        distanceFromNormalKm = distKm,
        bbox = bbox,
        points = c.points.toList(),
        googleMapsUrl = String.format(Locale.US, "https://www.google.com/maps?q=%.6f,%.6f", cLat, cLon),
      )
    }.sortedWith(compareByDescending<GpsMapZone> { it.points.size }.thenBy { it.distanceFromNormalKm })
  }

  fun buildSnapshot(
    records: List<AttendanceRecord>,
    projects: List<Project>,
    workerProfiles: List<WorkerProfile> = emptyList(),
    adminEmailsExtra: Set<String> = emptySet(),
    placeKey: String = "",
    periodMode: GpsMapPeriodMode = GpsMapPeriodMode.WEEK,
    anchorDateKey: String = currentTodayDateKey(),
    normalRadiusKm: Double? = null,
    pointFilter: GpsMapPointFilter = GpsMapPointFilter.ALL,
    selectedUserKey: String = "",
  ): AttendanceGpsMapSnapshot {
    val places = buildAvailablePlaces(projects)
    val activePlace = places.firstOrNull { it.key == placeKey } ?: places.firstOrNull()
    val resolvedKey = activePlace?.key.orEmpty()
    val period = computePeriodWindow(anchorDateKey, periodMode)
    val effectiveRadiusKm = normalRadiusKm?.takeIf { it > 0.0 }
      ?: activePlace?.defaultRadiusKm
      ?: DEFAULT_PROJECT_RADIUS_KM

    val allPlaceRecords = records.filter { recordMatchesPlace(it, resolvedKey) }
    val periodRecords = allPlaceRecords
      .filter { it.dateKey >= period.startDateKey && it.dateKey <= period.endDateKey }
      .sortedWith(compareByDescending<AttendanceRecord> { it.dateKey }.thenBy { it.entryTime })

    val historicalCoords = buildList {
      for (rec in allPlaceRecords) {
        if (isValidCoordinate(rec.entryLat, rec.entryLon)) add(rec.entryLat!! to rec.entryLon!!)
        if (isValidCoordinate(rec.exitLat, rec.exitLon)) add(rec.exitLat!! to rec.exitLon!!)
      }
    }

    data class MutableUser(
      val userKey: String,
      val email: String,
      val displayName: String,
      val initials: String,
      val colorArgb: Long,
      var pointCount: Int = 0,
      var outlierCount: Int = 0,
      var noGpsCount: Int = 0,
    )

    val userMap = LinkedHashMap<String, MutableUser>()
    val usedColors = mutableSetOf<Long>()
    fun getOrCreateUser(rec: AttendanceRecord): MutableUser? {
      val email = rec.userEmail.trim().lowercase(Locale.ROOT)
      val key = email.ifBlank { rec.userId.trim().ifBlank { rec.userName.trim().lowercase(Locale.ROOT) } }
      if (key.isBlank()) return null
      return userMap.getOrPut(key) {
        val displayName = resolveProfileDisplayName(email.ifBlank { rec.userId }, rec.userName, workerProfiles, projects)
          .ifBlank { key }
        MutableUser(
          userKey = key,
          email = email,
          displayName = displayName,
          initials = initialsFromName(displayName),
          colorArgb = stableUserColorArgb(key, usedColors),
        )
      }
    }

    val rawPoints = mutableListOf<GpsMapPoint>()
    val noGpsList = mutableListOf<GpsNoCoordRecord>()

    for (rec in periodRecords) {
      val user = getOrCreateUser(rec) ?: continue
      val obs = classifyObservations(
        rec = rec,
        project = activePlace?.project,
        workerProfiles = workerProfiles,
        projects = projects,
        adminEmailsExtra = adminEmailsExtra,
      )
      val hasEntry = isValidCoordinate(rec.entryLat, rec.entryLon)
      val hasExit = isValidCoordinate(rec.exitLat, rec.exitLon)
      val recId = rec.id.ifBlank { "${user.userKey}_${rec.dateKey}" }
      val dispDate = rec.displayDate.ifBlank { formatIsoToShortDisplay(rec.dateKey) }

      if (!hasEntry && !hasExit) {
        user.noGpsCount += 1
        noGpsList += GpsNoCoordRecord(
          id = recId,
          userKey = user.userKey,
          displayName = user.displayName,
          initials = user.initials,
          colorArgb = user.colorArgb,
          dateKey = rec.dateKey,
          displayDate = dispDate,
          entryTime = rec.entryTime,
          exitTime = rec.exitTime,
          modality = rec.resolvedModality.name,
          note = rec.note.trim(),
          observations = obs,
        )
        continue
      }

      if (hasEntry && pointFilter != GpsMapPointFilter.EXIT) {
        val lat = rec.entryLat!!
        val lon = rec.entryLon!!
        user.pointCount += 1
        rawPoints += GpsMapPoint(
          id = "${recId}_ENTRY",
          recordId = recId,
          userKey = user.userKey,
          displayName = user.displayName,
          initials = user.initials,
          colorArgb = user.colorArgb,
          dateKey = rec.dateKey,
          displayDate = dispDate,
          timeHhMm = rec.entryTime,
          isExit = false,
          lat = lat,
          lon = lon,
          modality = rec.resolvedModality.name,
          note = rec.note.trim(),
          distanceFromNormalKm = 0.0,
          isOutlier = false,
          observations = obs,
          googleMapsUrl = String.format(Locale.US, "https://www.google.com/maps?q=%.6f,%.6f", lat, lon),
        )
      }
      if (hasExit && pointFilter != GpsMapPointFilter.ENTRY) {
        val lat = rec.exitLat!!
        val lon = rec.exitLon!!
        user.pointCount += 1
        rawPoints += GpsMapPoint(
          id = "${recId}_EXIT",
          recordId = recId,
          userKey = user.userKey,
          displayName = user.displayName,
          initials = user.initials,
          colorArgb = user.colorArgb,
          dateKey = rec.dateKey,
          displayDate = dispDate,
          timeHhMm = rec.exitTime,
          isExit = true,
          lat = lat,
          lon = lon,
          modality = rec.resolvedModality.name,
          note = rec.note.trim(),
          distanceFromNormalKm = 0.0,
          isOutlier = false,
          observations = obs,
          googleMapsUrl = String.format(Locale.US, "https://www.google.com/maps?q=%.6f,%.6f", lat, lon),
        )
      }
    }

    val normalCenter = computeRobustNormalCenter(
      if (historicalCoords.isNotEmpty()) historicalCoords else rawPoints.map { it.lat to it.lon },
      effectiveRadiusKm,
    )

    val normalPoints = mutableListOf<GpsMapPoint>()
    val outlierPoints = mutableListOf<GpsMapPoint>()
    for (pt in rawPoints) {
      val distKm = normalCenter?.let { haversineKm(it.first, it.second, pt.lat, pt.lon) } ?: 0.0
      val enriched = pt.copy(distanceFromNormalKm = distKm, isOutlier = distKm > effectiveRadiusKm)
      if (enriched.isOutlier) {
        outlierPoints += enriched
        userMap[pt.userKey]?.let { it.outlierCount += 1 }
      } else {
        normalPoints += enriched
      }
    }

    val segments = normalPoints
      .groupBy { it.recordId }
      .values
      .mapNotNull { pts ->
        val entry = pts.firstOrNull { !it.isExit }
        val exit = pts.firstOrNull { it.isExit }
        if (entry != null && exit != null) {
          GpsMapSegment(entry.userKey, entry.colorArgb, entry, exit)
        } else {
          null
        }
      }

    val normalZone = normalCenter?.let { (cLat, cLon) ->
      val boxPoints = if (normalPoints.isNotEmpty()) normalPoints.map { it.lat to it.lon } else listOf(cLat to cLon)
      val minSpan = min(effectiveRadiusKm * 0.6, if (activePlace?.isBodega == true) 0.5 else 1.6)
      GpsMapZone(
        id = "normal_zone",
        zoneIndex = 0,
        title = activePlace?.label ?: "Zona normal",
        centerLat = cLat,
        centerLon = cLon,
        distanceFromNormalKm = 0.0,
        bbox = buildBoundingBox(boxPoints, cLat, cLon, minSpan),
        points = normalPoints,
        segments = segments,
        googleMapsUrl = String.format(Locale.US, "https://www.google.com/maps?q=%.6f,%.6f", cLat, cLon),
      )
    }

    val outlierZones = clusterOutliers(outlierPoints, normalCenter, max(2.0, effectiveRadiusKm * 0.75))
    val users = userMap.values
      .map {
        GpsMapUserLegend(
          userKey = it.userKey,
          email = it.email,
          displayName = it.displayName,
          initials = it.initials,
          colorArgb = it.colorArgb,
          pointCount = it.pointCount,
          outlierCount = it.outlierCount,
          noGpsCount = it.noGpsCount,
        )
      }
      .sortedBy { it.displayName.lowercase(Locale.ROOT) }
    val cleanUserKey = if (users.any { it.userKey == selectedUserKey }) selectedUserKey else ""

    return AttendanceGpsMapSnapshot(
      places = places,
      activePlace = activePlace,
      period = period,
      normalRadiusKm = effectiveRadiusKm,
      normalZone = normalZone,
      outlierZones = outlierZones,
      allPoints = normalPoints + outlierPoints,
      noGpsRecords = noGpsList,
      users = users,
      selectedUserKey = cleanUserKey,
      totalRecordsInPeriod = periodRecords.size,
    )
  }

  fun latLonToWorldPx(lat: Double, lon: Double, zoom: Int): Pair<Double, Double> {
    val clampedLat = lat.coerceIn(-85.05112878, 85.05112878)
    val sinLat = sin(clampedLat * PI / 180.0)
    val scale = TILE_SIZE * 2.0.pow(zoom)
    val x = ((lon + 180.0) / 360.0) * scale
    val y = (0.5 - ln((1.0 + sinLat) / (1.0 - sinLat)) / (4.0 * PI)) * scale
    return x to y
  }

  fun computeStaticTileViewport(
    bbox: GpsMapBoundingBox,
    canvasWidth: Float,
    canvasHeight: Float,
  ): StaticTileViewport {
    val w = max(200f, canvasWidth)
    val h = max(140f, canvasHeight)
    val padW = w * 0.84
    val padH = h * 0.80

    var chosenZoom = 14
    for (z in 17 downTo 4) {
      val (nwX, nwY) = latLonToWorldPx(bbox.maxLat, bbox.minLon, z)
      val (seX, seY) = latLonToWorldPx(bbox.minLat, bbox.maxLon, z)
      if (abs(seX - nwX) <= padW && abs(seY - nwY) <= padH) {
        chosenZoom = z
        break
      }
    }

    val (centerX, centerY) = latLonToWorldPx(bbox.centerLat, bbox.centerLon, chosenZoom)
    val originX = centerX - w / 2.0
    val originY = centerY - h / 2.0
    val maxIdx = (1 shl chosenZoom) - 1

    val txMin = floor(originX / TILE_SIZE).toInt().coerceIn(0, maxIdx)
    val txMax = floor((originX + w) / TILE_SIZE).toInt().coerceIn(0, maxIdx)
    val tyMin = floor(originY / TILE_SIZE).toInt().coerceIn(0, maxIdx)
    val tyMax = floor((originY + h) / TILE_SIZE).toInt().coerceIn(0, maxIdx)

    val tiles = buildList {
      for (ty in tyMin..tyMax) {
        for (tx in txMin..txMax) {
          add(
            StaticTileCoord(
              z = chosenZoom,
              x = tx,
              y = ty,
              drawX = (tx * TILE_SIZE - originX).toFloat(),
              drawY = (ty * TILE_SIZE - originY).toFloat(),
            ),
          )
        }
      }
    }

    val metersPerPixel =
      (156543.03392 * cos(bbox.centerLat * PI / 180.0)) / 2.0.pow(chosenZoom)

    return StaticTileViewport(
      zoom = chosenZoom,
      width = w,
      height = h,
      originWorldX = originX,
      originWorldY = originY,
      metersPerPixel = metersPerPixel,
      tiles = tiles,
    )
  }

  fun buildStaticTileUrl(layerMode: GpsMapLayerMode, z: Int, x: Int, y: Int): String =
    when (layerMode) {
      GpsMapLayerMode.STREET -> "https://tile.openstreetmap.org/$z/$x/$y.png"
      else -> "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$y/$x"
    }
}
