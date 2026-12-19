package com.example.export

import com.example.model.AttendanceRecord
import com.example.model.AttendanceWorkType
import com.example.model.Project
import com.example.model.WorkerProfile
import com.example.model.normalizeUserCode
import com.example.model.resolveProfileDisplayName
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.util.Locale
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class GpsMapPoint(
  val dateKey: String,
  val displayDate: String,
  val label: String,
  val lat: Double,
  val lon: Double,
  val isExit: Boolean,
  val placeName: String,
)

data class GpsUserZone(
  val zoneIndex: Int,
  val title: String,
  val centerLat: Double,
  val centerLon: Double,
  val radiusKm: Double,
  val minLat: Double,
  val maxLat: Double,
  val minLon: Double,
  val maxLon: Double,
  val dateRangeLabel: String,
  val googleMapsUrl: String,
  val points: List<GpsMapPoint>,
)

data class UserGpsZoneGroup(
  val userKey: String,
  val displayName: String,
  val userCode: String,
  val zones: List<GpsUserZone>,
)

object GpsZoneMapRenderer {

  const val MAX_ZONE_RADIUS_KM = 12.0
  const val MIN_HALF_SPAN_KM = 0.6
  const val MAX_DISPLAY_HALF_SPAN_KM = 25.0
  const val MAP_WIDTH = 640
  const val MAP_HEIGHT = 380

  private const val EARTH_RADIUS_KM = 6371.0

  fun isValidCoordinate(lat: Double?, lon: Double?): Boolean {
    if (lat == null || lon == null) return false
    if (!lat.isFinite() || !lon.isFinite()) return false
    if (lat < -90.0 || lat > 90.0 || lon < -180.0 || lon > 180.0) return false
    if (abs(lat) < 1e-4 && abs(lon) < 1e-4) return false
    return true
  }

  fun haversineKm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
    val dLat = (lat2 - lat1) * PI / 180.0
    val dLon = (lon2 - lon1) * PI / 180.0
    val a = sin(dLat / 2.0) * sin(dLat / 2.0) +
      cos(lat1 * PI / 180.0) * cos(lat2 * PI / 180.0) *
      sin(dLon / 2.0) * sin(dLon / 2.0)
    val c = 2.0 * atan2(sqrt(a), sqrt(max(0.0, 1.0 - a)))
    return EARTH_RADIUS_KM * c
  }

  private fun shortDayMonth(dateKey: String, displayDate: String): String {
    val parts = dateKey.trim().split("-")
    if (parts.size == 3 && parts[1].length == 2 && parts[2].length == 2) {
      return "${parts[2]}/${parts[1]}"
    }
    return displayDate.trim().take(5).ifBlank { "--/--" }
  }

  fun extractUserGpsZones(
    records: List<AttendanceRecord>,
    workerProfiles: List<WorkerProfile> = emptyList(),
    projects: List<Project> = emptyList(),
    maxZoneRadiusKm: Double = MAX_ZONE_RADIUS_KM,
  ): List<UserGpsZoneGroup> {
    val projectsById = projects.associateBy { it.id }
    val rawPointsByUser = linkedMapOf<String, MutableList<Pair<AttendanceRecord, GpsMapPoint>>>()

    val sortedRecords = records
      .filter { rec ->
        !rec.id.startsWith("auto_") &&
          rec.resolvedWorkType != AttendanceWorkType.CASA
      }
      .sortedWith(compareBy<AttendanceRecord> { it.dateKey }.thenBy { it.entryTime })

    sortedRecords.forEach { rec ->
      val canonicalKey = rec.normalizedEmail
        .ifBlank { rec.userId.trim() }
        .ifBlank { rec.userName.trim().lowercase(Locale.ROOT) }
      if (canonicalKey.isBlank()) return@forEach

      val ddMm = shortDayMonth(rec.dateKey, rec.displayDate)
      val place = rec.resolvedPlaceName(projectsById)
      if (isValidCoordinate(rec.entryLat, rec.entryLon)) {
        rawPointsByUser.getOrPut(canonicalKey) { mutableListOf() }.add(
          rec to GpsMapPoint(
            dateKey = rec.dateKey,
            displayDate = ddMm,
            label = "$ddMm Ing",
            lat = rec.entryLat!!,
            lon = rec.entryLon!!,
            isExit = false,
            placeName = place,
          )
        )
      }
      if (isValidCoordinate(rec.exitLat, rec.exitLon)) {
        rawPointsByUser.getOrPut(canonicalKey) { mutableListOf() }.add(
          rec to GpsMapPoint(
            dateKey = rec.dateKey,
            displayDate = ddMm,
            label = "$ddMm Sal",
            lat = rec.exitLat!!,
            lon = rec.exitLon!!,
            isExit = true,
            placeName = place,
          )
        )
      }
    }

    val groups = mutableListOf<UserGpsZoneGroup>()
    rawPointsByUser.forEach { (userKey, pairs) ->
      if (pairs.isEmpty()) return@forEach
      val firstRec = pairs.first().first
      val displayName = resolveProfileDisplayName(
        email = firstRec.normalizedEmail.ifBlank { firstRec.userId },
        fallbackName = firstRec.userName,
        workerProfiles = workerProfiles,
        projects = projects,
      ).ifBlank { userKey }
      val matchedProfile = workerProfiles.firstOrNull {
        it.normalizedEmail == firstRec.normalizedEmail && firstRec.normalizedEmail.isNotBlank()
      }
      val userCode = normalizeUserCode(matchedProfile?.normalizedUserCode?.ifBlank { firstRec.userCode } ?: firstRec.userCode)
      val zones = clusterPointsIntoZones(
        points = pairs.map { it.second },
        maxZoneRadiusKm = maxZoneRadiusKm,
      )
      if (zones.isNotEmpty()) {
        groups.add(
          UserGpsZoneGroup(
            userKey = userKey,
            displayName = displayName,
            userCode = userCode,
            zones = zones,
          )
        )
      }
    }

    return groups.sortedBy { it.displayName.lowercase(Locale.ROOT) }
  }

  private data class MutableCluster(
    val seedLat: Double,
    val seedLon: Double,
    val points: MutableList<GpsMapPoint> = mutableListOf(),
  )

  fun clusterPointsIntoZones(
    points: List<GpsMapPoint>,
    maxZoneRadiusKm: Double = MAX_ZONE_RADIUS_KM,
  ): List<GpsUserZone> {
    if (points.isEmpty()) return emptyList()
    val sorted = points.sortedWith(compareBy<GpsMapPoint> { it.dateKey }.thenBy { it.isExit })
    val clusters = mutableListOf<MutableCluster>()

    sorted.forEach { pt ->
      var bestCluster: MutableCluster? = null
      var bestDist = Double.MAX_VALUE
      for (c in clusters) {
        val d = haversineKm(pt.lat, pt.lon, c.seedLat, c.seedLon)
        if (d <= maxZoneRadiusKm && d < bestDist) {
          bestDist = d
          bestCluster = c
        }
      }
      if (bestCluster != null) {
        bestCluster.points.add(pt)
      } else {
        clusters.add(MutableCluster(seedLat = pt.lat, seedLon = pt.lon, points = mutableListOf(pt)))
      }
    }

    val plotW = (MAP_WIDTH - 78).toDouble()
    val plotH = (MAP_HEIGHT - 110).toDouble()
    val aspect = plotW / plotH

    return clusters.mapIndexed { idx, cluster ->
      val pts = cluster.points
      val minRawLat = pts.minOf { it.lat }
      val maxRawLat = pts.maxOf { it.lat }
      val minRawLon = pts.minOf { it.lon }
      val maxRawLon = pts.maxOf { it.lon }
      val centerLat = (minRawLat + maxRawLat) / 2.0
      val centerLon = (minRawLon + maxRawLon) / 2.0
      val cosLat = max(abs(cos(centerLat * PI / 180.0)), 0.2)

      val rawLatHalfKm = ((maxRawLat - minRawLat) / 2.0) * 111.32 * 1.35
      val rawLonHalfKm = ((maxRawLon - minRawLon) / 2.0) * 111.32 * cosLat * 1.35
      val maxDistFromCenterKm = pts.maxOf { haversineKm(centerLat, centerLon, it.lat, it.lon) }

      val halfHeightKm = max(
        MIN_HALF_SPAN_KM,
        max(rawLatHalfKm, rawLonHalfKm / aspect),
      ).coerceAtMost(MAX_DISPLAY_HALF_SPAN_KM)
      val halfWidthKm = (halfHeightKm * aspect).coerceAtMost(MAX_DISPLAY_HALF_SPAN_KM * aspect)

      val latHalfDeg = halfHeightKm / 111.32
      val lonHalfDeg = halfWidthKm / (111.32 * cosLat)

      val firstDate = pts.first().displayDate
      val lastDate = pts.last().displayDate
      val rangeLabel = if (firstDate == lastDate) firstDate else "$firstDate - $lastDate"
      val radiusKm = max(MIN_HALF_SPAN_KM, max(maxDistFromCenterKm, halfHeightKm))
      val mapsUrl = String.format(Locale.US, "https://www.google.com/maps?q=%.6f,%.6f", centerLat, centerLon)

      GpsUserZone(
        zoneIndex = idx + 1,
        title = "Zona ${idx + 1}",
        centerLat = centerLat,
        centerLon = centerLon,
        radiusKm = radiusKm,
        minLat = centerLat - latHalfDeg,
        maxLat = centerLat + latHalfDeg,
        minLon = centerLon - lonHalfDeg,
        maxLon = centerLon + lonHalfDeg,
        dateRangeLabel = rangeLabel,
        googleMapsUrl = mapsUrl,
        points = pts,
      )
    }
  }

  fun renderZonePng(userName: String, zone: GpsUserZone): ByteArray {
    val w = MAP_WIDTH
    val h = MAP_HEIGHT
    val pixels = IntArray(w * h) { 0xF8FAF9 }

    fun setPx(x: Int, y: Int, rgb: Int) {
      if (x in 0 until w && y in 0 until h) {
        pixels[y * w + x] = rgb and 0xFFFFFF
      }
    }

    fun fillRect(x0: Int, y0: Int, rw: Int, rh: Int, rgb: Int) {
      val xEnd = min(w, x0 + rw)
      val yEnd = min(h, y0 + rh)
      val xStart = max(0, x0)
      val yStart = max(0, y0)
      for (y in yStart until yEnd) {
        val base = y * w
        for (x in xStart until xEnd) {
          pixels[base + x] = rgb and 0xFFFFFF
        }
      }
    }

    fun drawRectBorder(x0: Int, y0: Int, rw: Int, rh: Int, rgb: Int) {
      for (x in x0 until x0 + rw) {
        setPx(x, y0, rgb)
        setPx(x, y0 + rh - 1, rgb)
      }
      for (y in y0 until y0 + rh) {
        setPx(x0, y, rgb)
        setPx(x0 + rw - 1, y, rgb)
      }
    }

    fun drawLine(x0: Int, y0: Int, x1: Int, y1: Int, rgb: Int, thickness: Int = 1) {
      val dx = abs(x1 - x0)
      val dy = abs(y1 - y0)
      val sx = if (x0 < x1) 1 else -1
      val sy = if (y0 < y1) 1 else -1
      var err = dx - dy
      var cx = x0
      var cy = y0
      val half = thickness / 2
      while (true) {
        for (oy in -half..half) {
          for (ox in -half..half) {
            setPx(cx + ox, cy + oy, rgb)
          }
        }
        if (cx == x1 && cy == y1) break
        val e2 = 2 * err
        if (e2 > -dy) {
          err -= dy
          cx += sx
        }
        if (e2 < dx) {
          err += dx
          cy += sy
        }
      }
    }

    fun fillCircle(cx: Int, cy: Int, r: Int, rgb: Int) {
      val r2 = r * r
      for (dy in -r..r) {
        for (dx in -r..r) {
          if (dx * dx + dy * dy <= r2) {
            setPx(cx + dx, cy + dy, rgb)
          }
        }
      }
    }

    fun drawText(x: Int, y: Int, text: String, rgb: Int, scale: Int = 1) {
      var cursorX = x
      val normalized = normalizeBitmapText(text)
      for (ch in normalized) {
        val glyph = FONT_5X7[ch] ?: FONT_5X7[' ']!!
        for (row in 0 until 7) {
          val bits = glyph[row]
          for (col in 0 until 5) {
            if ((bits and (1 shl (4 - col))) != 0) {
              fillRect(cursorX + col * scale, y + row * scale, scale, scale, rgb)
            }
          }
        }
        cursorX += 6 * scale
      }
    }

    // Header bar
    fillRect(0, 0, w, 40, 0x1B4332)
    val safeName = normalizeBitmapText(userName).take(28)
    drawText(14, 13, "$safeName - ${zone.title.uppercase(Locale.US)}", 0xFFFFFF, scale = 2)
    val headerMeta = "${zone.dateRangeLabel} (${zone.points.size} PTS)"
    val metaX = max(14, w - 14 - headerMeta.length * 6)
    drawText(metaX, 17, headerMeta, 0xD8F3DC, scale = 1)

    // Plot area
    val plotX = 56
    val plotY = 50
    val plotW = w - 74
    val plotH = h - 108
    fillRect(plotX, plotY, plotW, plotH, 0xFFFFFF)

    // Subtle lat/lon grid (4x4)
    val latSpan = (zone.maxLat - zone.minLat).coerceAtLeast(1e-6)
    val lonSpan = (zone.maxLon - zone.minLon).coerceAtLeast(1e-6)
    for (i in 1..3) {
      val gx = plotX + (plotW * i) / 4
      val gy = plotY + (plotH * i) / 4
      for (y in plotY until plotY + plotH step 4) {
        setPx(gx, y, 0xDCE6E0)
        setPx(gx, y + 1, 0xDCE6E0)
      }
      for (x in plotX until plotX + plotW step 4) {
        setPx(x, gy, 0xDCE6E0)
        setPx(x + 1, gy, 0xDCE6E0)
      }
      val tickLat = zone.maxLat - (latSpan * i) / 4.0
      val tickLon = zone.minLon + (lonSpan * i) / 4.0
      val latLbl = String.format(Locale.US, "%.2f", tickLat)
      val lonLbl = String.format(Locale.US, "%.2f", tickLon)
      drawText(6, gy - 3, latLbl, 0x526059, scale = 1)
      drawText(gx - (lonLbl.length * 3), plotY + plotH + 6, lonLbl, 0x526059, scale = 1)
    }
    drawRectBorder(plotX, plotY, plotW, plotH, 0x8BA698)

    // Project geo coords -> pixels
    fun toPixel(lat: Double, lon: Double): Pair<Int, Int> {
      val px = plotX + (((lon - zone.minLon) / lonSpan) * (plotW - 24)).roundToInt() + 12
      val py = plotY + (((zone.maxLat - lat) / latSpan) * (plotH - 24)).roundToInt() + 12
      return px.coerceIn(plotX + 8, plotX + plotW - 8) to py.coerceIn(plotY + 8, plotY + plotH - 8)
    }

    val projected = zone.points.mapIndexed { i, pt ->
      var (px, py) = toPixel(pt.lat, pt.lon)
      // Slight visual separation if consecutive/overlapping exit lands on exact same pixel
      val overlapsPrev = (0 until i).any { prevIdx ->
        val (prevX, prevY) = toPixel(zone.points[prevIdx].lat, zone.points[prevIdx].lon)
        abs(prevX - px) <= 4 && abs(prevY - py) <= 4
      }
      if (overlapsPrev && pt.isExit) {
        px = (px + 8).coerceAtMost(plotX + plotW - 10)
        py = (py - 5).coerceAtLeast(plotY + 10)
      }
      Triple(pt, px, py)
    }

    // Route polyline connecting chronological marks
    for (i in 0 until projected.size - 1) {
      val (_, x0, y0) = projected[i]
      val (_, x1, y1) = projected[i + 1]
      drawLine(x0, y0, x1, y1, 0x7A9085, thickness = 2)
    }

    // Draw markers + collision-avoiding compact day/month tags
    data class Box(val x0: Int, val y0: Int, val x1: Int, val y1: Int)
    val placedLabels = mutableListOf<Box>()

    projected.forEach { (pt, px, py) ->
      if (pt.isExit) {
        fillCircle(px, py, 8, 0xFFFFFF)
        fillCircle(px, py, 6, 0xC62828)
      } else {
        fillCircle(px, py, 9, 0xFFFFFF)
        fillCircle(px, py, 7, 0x1E8E3E)
      }
    }

    projected.forEach { (pt, px, py) ->
      val tag = pt.displayDate + if (pt.isExit) "S" else "I"
      val tw = tag.length * 6 + 6
      val th = 11
      val candidates = listOf(
        px + 10 to py - 6,
        px - tw - 10 to py - 6,
        px - tw / 2 to py - 20,
        px - tw / 2 to py + 11,
      )
      val chosen = candidates.firstOrNull { (lx, ly) ->
        lx >= plotX + 3 && lx + tw <= plotX + plotW - 3 &&
          ly >= plotY + 3 && ly + th <= plotY + plotH - 3 &&
          placedLabels.none { b -> !(lx + tw < b.x0 || lx > b.x1 || ly + th < b.y0 || ly > b.y1) }
      }
      if (chosen != null) {
        val (lx, ly) = chosen
        placedLabels.add(Box(lx - 2, ly - 2, lx + tw + 2, ly + th + 2))
        fillRect(lx, ly, tw, th, 0xF3F7F4)
        drawRectBorder(lx, ly, tw, th, if (pt.isExit) 0xE57373 else 0x81C784)
        drawText(lx + 3, ly + 2, tag, 0x1A1C19, scale = 1)
      }
    }

    // North arrow in top-right corner of plot
    val nx = plotX + plotW - 22
    val ny = plotY + 10
    fillRect(nx - 8, ny - 4, 18, 28, 0xF3F7F4)
    drawRectBorder(nx - 8, ny - 4, 18, 28, 0xB8C9C0)
    drawText(nx - 2, ny, "N", 0x1B4332, scale = 1)
    drawLine(nx + 1, ny + 10, nx + 1, ny + 21, 0x1B4332, thickness = 2)
    drawLine(nx - 3, ny + 14, nx + 1, ny + 10, 0x1B4332, thickness = 1)
    drawLine(nx + 5, ny + 14, nx + 1, ny + 10, 0x1B4332, thickness = 1)

    // Scale bar & legend in footer
    val totalPlotWidthKm = (lonSpan * 111.32 * max(abs(cos(zone.centerLat * PI / 180.0)), 0.2)).coerceAtLeast(0.2)
    val niceDistancesKm = listOf(0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 20.0)
    val chosenKm = niceDistancesKm.lastOrNull { d ->
      val barPx = (d / totalPlotWidthKm) * plotW
      barPx in 48.0..150.0
    } ?: niceDistancesKm.firstOrNull { ((it / totalPlotWidthKm) * plotW) >= 24.0 } ?: 1.0
    val barPx = ((chosenKm / totalPlotWidthKm) * plotW).roundToInt().coerceIn(30, 150)

    val footY = h - 30
    fillRect(0, h - 42, w, 42, 0xEDF3EF)
    drawLine(0, h - 42, w, h - 42, 0xCBD5CE, thickness = 1)

    drawLine(56, footY + 6, 56 + barPx, footY + 6, 0x1B4332, thickness = 2)
    drawLine(56, footY + 1, 56, footY + 11, 0x1B4332, thickness = 2)
    drawLine(56 + barPx, footY + 1, 56 + barPx, footY + 11, 0x1B4332, thickness = 2)
    val scaleLbl = if (chosenKm < 1.0) "${(chosenKm * 1000).roundToInt()} M" else "${chosenKm.toInt()} KM"
    drawText(56 + barPx + 8, footY + 2, scaleLbl, 0x1B4332, scale = 1)

    // Legend & Center coords on right
    fillCircle(260, footY + 6, 5, 0x1E8E3E)
    drawText(270, footY + 2, "INGRESO", 0x1A1C19, scale = 1)
    fillCircle(332, footY + 6, 5, 0xC62828)
    drawText(342, footY + 2, "SALIDA", 0x1A1C19, scale = 1)
    val centerLbl = String.format(Locale.US, "CENTRO %.4f, %.4f", zone.centerLat, zone.centerLon)
    drawText(max(395, w - 14 - centerLbl.length * 6), footY + 2, centerLbl, 0x495057, scale = 1)

    return encodeRgbPng(w, h, pixels)
  }

  fun encodeRgbPng(width: Int, height: Int, rgbPixels: IntArray): ByteArray {
    val rawScanlines = ByteArray(height * (1 + width * 3))
    var ptr = 0
    for (y in 0 until height) {
      rawScanlines[ptr++] = 0 // filter none
      val rowOffset = y * width
      for (x in 0 until width) {
        val c = rgbPixels[rowOffset + x]
        rawScanlines[ptr++] = ((c shr 16) and 0xFF).toByte()
        rawScanlines[ptr++] = ((c shr 8) and 0xFF).toByte()
        rawScanlines[ptr++] = (c and 0xFF).toByte()
      }
    }

    val deflater = Deflater(Deflater.DEFAULT_COMPRESSION)
    deflater.setInput(rawScanlines)
    deflater.finish()
    val idatStream = ByteArrayOutputStream(rawScanlines.size / 4)
    val buf = ByteArray(8192)
    while (!deflater.finished()) {
      val count = deflater.deflate(buf)
      if (count <= 0) break
      idatStream.write(buf, 0, count)
    }
    deflater.end()

    val out = ByteArrayOutputStream(idatStream.size() + 128)
    // PNG Signature
    out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))

    val ihdr = ByteBuffer.allocate(13)
      .putInt(width)
      .putInt(height)
      .put(8.toByte()) // bit depth
      .put(2.toByte()) // color type RGB
      .put(0.toByte())
      .put(0.toByte())
      .put(0.toByte())
      .array()
    writePngChunk(out, "IHDR", ihdr)
    writePngChunk(out, "IDAT", idatStream.toByteArray())
    writePngChunk(out, "IEND", ByteArray(0))
    return out.toByteArray()
  }

  private fun writePngChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
    val typeBytes = type.toByteArray(Charsets.US_ASCII)
    out.write(ByteBuffer.allocate(4).putInt(data.size).array())
    out.write(typeBytes)
    out.write(data)
    val crc = CRC32()
    crc.update(typeBytes)
    crc.update(data)
    out.write(ByteBuffer.allocate(4).putInt(crc.value.toInt()).array())
  }

  private fun normalizeBitmapText(raw: String): String = buildString(raw.length) {
    for (ch in raw.uppercase(Locale.US)) {
      val mapped = when (ch) {
        'Á', 'À', 'Ä', 'Â' -> 'A'
        'É', 'È', 'Ë', 'Ê' -> 'E'
        'Í', 'Ì', 'Ï', 'Î' -> 'I'
        'Ó', 'Ò', 'Ö', 'Ô' -> 'O'
        'Ú', 'Ù', 'Ü', 'Û' -> 'U'
        'Ñ' -> 'N'
        '·', '—', '–' -> '-'
        else -> ch
      }
      append(if (FONT_5X7.containsKey(mapped)) mapped else ' ')
    }
  }

  private val FONT_5X7: Map<Char, IntArray> = mapOf(
    ' ' to intArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00),
    '-' to intArrayOf(0x00, 0x00, 0x00, 0x1F, 0x00, 0x00, 0x00),
    '.' to intArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x0C, 0x0C),
    ',' to intArrayOf(0x00, 0x00, 0x00, 0x00, 0x00, 0x06, 0x04),
    '/' to intArrayOf(0x01, 0x02, 0x02, 0x04, 0x08, 0x08, 0x10),
    ':' to intArrayOf(0x00, 0x0C, 0x0C, 0x00, 0x0C, 0x0C, 0x00),
    '(' to intArrayOf(0x02, 0x04, 0x08, 0x08, 0x08, 0x04, 0x02),
    ')' to intArrayOf(0x08, 0x04, 0x02, 0x02, 0x02, 0x04, 0x08),
    '+' to intArrayOf(0x00, 0x04, 0x04, 0x1F, 0x04, 0x04, 0x00),
    '0' to intArrayOf(0x0E, 0x11, 0x13, 0x15, 0x19, 0x11, 0x0E),
    '1' to intArrayOf(0x04, 0x0C, 0x04, 0x04, 0x04, 0x04, 0x0E),
    '2' to intArrayOf(0x0E, 0x11, 0x01, 0x06, 0x08, 0x10, 0x1F),
    '3' to intArrayOf(0x1F, 0x02, 0x04, 0x06, 0x01, 0x11, 0x0E),
    '4' to intArrayOf(0x02, 0x06, 0x0A, 0x12, 0x1F, 0x02, 0x02),
    '5' to intArrayOf(0x1F, 0x10, 0x1E, 0x01, 0x01, 0x11, 0x0E),
    '6' to intArrayOf(0x06, 0x08, 0x10, 0x1E, 0x11, 0x11, 0x0E),
    '7' to intArrayOf(0x1F, 0x01, 0x02, 0x04, 0x08, 0x08, 0x08),
    '8' to intArrayOf(0x0E, 0x11, 0x11, 0x0E, 0x11, 0x11, 0x0E),
    '9' to intArrayOf(0x0E, 0x11, 0x11, 0x0F, 0x01, 0x02, 0x0C),
    'A' to intArrayOf(0x0E, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11),
    'B' to intArrayOf(0x1E, 0x11, 0x11, 0x1E, 0x11, 0x11, 0x1E),
    'C' to intArrayOf(0x0E, 0x11, 0x10, 0x10, 0x10, 0x11, 0x0E),
    'D' to intArrayOf(0x1E, 0x11, 0x11, 0x11, 0x11, 0x11, 0x1E),
    'E' to intArrayOf(0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x1F),
    'F' to intArrayOf(0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x10),
    'G' to intArrayOf(0x0E, 0x11, 0x10, 0x17, 0x11, 0x11, 0x0F),
    'H' to intArrayOf(0x11, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11),
    'I' to intArrayOf(0x0E, 0x04, 0x04, 0x04, 0x04, 0x04, 0x0E),
    'J' to intArrayOf(0x07, 0x02, 0x02, 0x02, 0x12, 0x12, 0x0C),
    'K' to intArrayOf(0x11, 0x12, 0x14, 0x18, 0x14, 0x12, 0x11),
    'L' to intArrayOf(0x10, 0x10, 0x10, 0x10, 0x10, 0x10, 0x1F),
    'M' to intArrayOf(0x11, 0x1B, 0x15, 0x15, 0x11, 0x11, 0x11),
    'N' to intArrayOf(0x11, 0x19, 0x15, 0x13, 0x11, 0x11, 0x11),
    'O' to intArrayOf(0x0E, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E),
    'P' to intArrayOf(0x1E, 0x11, 0x11, 0x1E, 0x10, 0x10, 0x10),
    'Q' to intArrayOf(0x0E, 0x11, 0x11, 0x11, 0x15, 0x12, 0x0D),
    'R' to intArrayOf(0x1E, 0x11, 0x11, 0x1E, 0x14, 0x12, 0x11),
    'S' to intArrayOf(0x0E, 0x11, 0x10, 0x0E, 0x01, 0x11, 0x0E),
    'T' to intArrayOf(0x1F, 0x04, 0x04, 0x04, 0x04, 0x04, 0x04),
    'U' to intArrayOf(0x11, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E),
    'V' to intArrayOf(0x11, 0x11, 0x11, 0x11, 0x11, 0x0A, 0x04),
    'W' to intArrayOf(0x11, 0x11, 0x11, 0x15, 0x15, 0x1B, 0x11),
    'X' to intArrayOf(0x11, 0x11, 0x0A, 0x04, 0x0A, 0x11, 0x11),
    'Y' to intArrayOf(0x11, 0x11, 0x0A, 0x04, 0x04, 0x04, 0x04),
    'Z' to intArrayOf(0x1F, 0x01, 0x02, 0x04, 0x08, 0x10, 0x1F),
  )
}
