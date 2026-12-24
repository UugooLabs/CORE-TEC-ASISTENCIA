package com.example

import com.example.model.AdminTier
import com.example.model.AttendanceGpsMapEngine
import com.example.model.AttendanceModality
import com.example.model.AttendanceRecord
import com.example.model.AttendanceWorkType
import com.example.model.GpsMapLayerMode
import com.example.model.GpsMapPeriodMode
import com.example.model.GpsObservationBadgeType
import com.example.model.Project
import com.example.model.STANDALONE_BODEGA_PROJECT_ID
import com.example.model.WorkerProfile
import java.util.Calendar
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AttendanceGpsMapTest {

  private fun localMillis(year: Int, monthZeroBased: Int, day: Int, hour: Int, minute: Int): Long {
    val cal = Calendar.getInstance()
    cal.set(year, monthZeroBased, day, hour, minute, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
  }

  @Test
  fun periodWindowsAndAnchorShiftMatchDayWeekMonth() {
    val day = AttendanceGpsMapEngine.computePeriodWindow("2026-12-23", GpsMapPeriodMode.DAY)
    assertEquals("2026-12-23", day.startDateKey)
    assertEquals("2026-12-23", day.endDateKey)
    assertEquals("2026-12-22", AttendanceGpsMapEngine.shiftAnchorDate("2026-12-23", GpsMapPeriodMode.DAY, -1))

    val week = AttendanceGpsMapEngine.computePeriodWindow("2026-12-23", GpsMapPeriodMode.WEEK)
    assertEquals("2026-12-21", week.startDateKey)
    assertEquals("2026-12-27", week.endDateKey)
    assertEquals("2026-12-30", AttendanceGpsMapEngine.shiftAnchorDate("2026-12-23", GpsMapPeriodMode.WEEK, 1))

    val month = AttendanceGpsMapEngine.computePeriodWindow("2026-12-23", GpsMapPeriodMode.MONTH)
    assertEquals("2026-12-01", month.startDateKey)
    assertEquals("2026-12-31", month.endDateKey)
    assertEquals("2026-11-01", AttendanceGpsMapEngine.shiftAnchorDate("2026-12-23", GpsMapPeriodMode.MONTH, -1))
  }

  @Test
  fun snapshotComputesRobustNormalZoneOutliersObservationsAndBodega() {
    val project = Project(
      id = "proj_cururos",
      name = "Cururos",
      code = "101",
      adminEmails = listOf("admin@core-tec.cl"),
      memberEmails = listOf("ana@core-tec.cl", "bruno@core-tec.cl", "carla@core-tec.cl", "diego@core-tec.cl"),
    )
    val profiles = listOf(
      WorkerProfile(id = "w1", email = "ana@core-tec.cl", displayName = "Ana Muñoz"),
      WorkerProfile(id = "w2", email = "bruno@core-tec.cl", displayName = "Bruno Castro"),
      WorkerProfile(id = "w3", email = "carla@core-tec.cl", displayName = "Carla Díaz"),
      WorkerProfile(id = "w4", email = "diego@core-tec.cl", displayName = "Diego Tapia"),
      WorkerProfile(
        id = "w5",
        email = "admin@core-tec.cl",
        displayName = "Victor Admin",
        adminTier = AdminTier.PLATINUM.name,
      ),
    )

    val sameDayMs = localMillis(2026, Calendar.DECEMBER, 22, 8, 5)
    val nextDayMs = localMillis(2026, Calendar.DECEMBER, 23, 10, 0)

    val records = listOf(
      AttendanceRecord(
        id = "r1",
        projectId = "proj_cururos",
        workType = AttendanceWorkType.PROYECTO.name,
        modality = AttendanceModality.NORMAL.name,
        userEmail = "ana@core-tec.cl",
        userName = "Ana Muñoz",
        dateKey = "2026-12-22",
        displayDate = "22/12/2026",
        entryTime = "08:00",
        exitTime = "17:00",
        entryLat = -30.9201,
        entryLon = -71.6302,
        exitLat = -30.9212,
        exitLon = -71.6311,
        markedAtMillis = sameDayMs,
        markedByEmail = "ana@core-tec.cl",
      ),
      AttendanceRecord(
        id = "r2",
        projectId = "proj_cururos",
        workType = AttendanceWorkType.PROYECTO.name,
        userEmail = "bruno@core-tec.cl",
        userName = "Bruno Castro",
        dateKey = "2026-12-22",
        displayDate = "22/12/2026",
        entryTime = "08:02",
        entryLat = -30.9225,
        entryLon = -71.6295,
        markedAtMillis = sameDayMs,
        markedByEmail = "ana@core-tec.cl",
      ),
      AttendanceRecord(
        id = "r3",
        projectId = "proj_cururos",
        workType = AttendanceWorkType.PROYECTO.name,
        userEmail = "carla@core-tec.cl",
        userName = "Carla Díaz",
        dateKey = "2026-12-22",
        displayDate = "22/12/2026",
        entryTime = "08:30",
        entryLat = -32.0200,
        entryLon = -71.5100,
        manualTime = true,
        markedAtMillis = nextDayMs,
        markedByEmail = "admin@core-tec.cl",
        note = "Ajuste de terreno",
      ),
      AttendanceRecord(
        id = "r4",
        projectId = "proj_cururos",
        workType = AttendanceWorkType.PROYECTO.name,
        userEmail = "diego@core-tec.cl",
        userName = "Diego Tapia",
        dateKey = "2026-12-22",
        displayDate = "22/12/2026",
        entryTime = "08:00",
        exitTime = "17:00",
        manualTime = true,
        markedAtMillis = nextDayMs,
        markedByEmail = "admin@core-tec.cl",
      ),
      AttendanceRecord(
        id = "r5",
        projectId = STANDALONE_BODEGA_PROJECT_ID,
        workType = AttendanceWorkType.BODEGA.name,
        userEmail = "ana@core-tec.cl",
        userName = "Ana Muñoz",
        dateKey = "2026-12-22",
        displayDate = "22/12/2026",
        entryTime = "08:15",
        entryLat = -33.4489,
        entryLon = -70.6693,
        markedAtMillis = sameDayMs,
        markedByEmail = "ana@core-tec.cl",
      ),
    )

    val snap = AttendanceGpsMapEngine.buildSnapshot(
      records = records,
      projects = listOf(project),
      workerProfiles = profiles,
      adminEmailsExtra = setOf("admin@core-tec.cl"),
      placeKey = "PROJECT:proj_cururos",
      periodMode = GpsMapPeriodMode.WEEK,
      anchorDateKey = "2026-12-23",
      normalRadiusKm = 8.0,
    )

    val normalZone = snap.normalZone
    assertNotNull(normalZone)
    assertTrue(abs(normalZone!!.centerLat - -30.921) < 0.05)
    assertEquals(3, normalZone.points.size)
    assertEquals(1, normalZone.segments.size)
    assertEquals(1, snap.outlierZones.size)
    assertEquals(1, snap.outlierZones.first().points.size)
    assertTrue(snap.outlierZones.first().distanceFromNormalKm > 100.0)
    assertEquals(1, snap.noGpsRecords.size)
    assertEquals("Diego Tapia", snap.noGpsRecords.first().displayName)

    // Distinct colors for users
    val anaColor = snap.users.first { it.userKey == "ana@core-tec.cl" }.colorArgb
    val brunoColor = snap.users.first { it.userKey == "bruno@core-tec.cl" }.colorArgb
    assertNotEquals(anaColor, brunoColor)

    // Observation badges
    val brunoPt = normalZone.points.first { it.userKey == "bruno@core-tec.cl" }
    assertTrue(brunoPt.observations.isMarkedByPeer)
    assertFalse(brunoPt.observations.isRegisteredByAdmin)

    val carlaPt = snap.outlierZones.first().points.first()
    assertTrue(carlaPt.observations.isManual)
    assertTrue(carlaPt.observations.isOutOfDate)
    assertTrue(carlaPt.observations.isRegisteredByAdmin)
    val badgeTypes = carlaPt.observations.badges.map { it.type }.toSet()
    assertTrue(GpsObservationBadgeType.MANUAL in badgeTypes)
    assertTrue(GpsObservationBadgeType.OUT_OF_DATE in badgeTypes)
    assertTrue(GpsObservationBadgeType.ADMIN in badgeTypes)

    // Bodega scope isolates Bodega record
    val bodegaSnap = AttendanceGpsMapEngine.buildSnapshot(
      records = records,
      projects = listOf(project),
      workerProfiles = profiles,
      placeKey = "BODEGA",
      periodMode = GpsMapPeriodMode.WEEK,
      anchorDateKey = "2026-12-23",
    )
    assertEquals("BODEGA", bodegaSnap.activePlace?.key)
    assertEquals(1, bodegaSnap.normalZone?.points?.size)
    assertEquals(0, bodegaSnap.outlierZones.size)

    // Static Web Mercator tile viewport projection
    val vp = AttendanceGpsMapEngine.computeStaticTileViewport(normalZone.bbox, 600f, 360f)
    assertTrue(vp.zoom in 10..17)
    assertTrue(vp.tiles.isNotEmpty())
    val (cx, cy) = vp.project(normalZone.centerLat, normalZone.centerLon)
    assertTrue(abs(cx - 300f) < 2f)
    assertTrue(abs(cy - 180f) < 2f)
    assertTrue(AttendanceGpsMapEngine.buildStaticTileUrl(GpsMapLayerMode.SATELLITE, 14, 1, 2).contains("World_Imagery"))
    assertTrue(AttendanceGpsMapEngine.buildStaticTileUrl(GpsMapLayerMode.STREET, 14, 1, 2).contains("openstreetmap.org"))
  }
}
