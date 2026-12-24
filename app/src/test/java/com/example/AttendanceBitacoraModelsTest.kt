package com.example

import com.example.export.BitacoraExcelExporter
import com.example.model.AttendanceModality
import com.example.model.AttendanceWorkType
import com.example.model.BitacoraCatalog
import com.example.model.BitacoraHourType
import com.example.model.BitacoraQuickTemplate
import com.example.model.BitacoraSegment
import com.example.model.DailyBitacora
import com.example.model.applySection11TransferOtRules
import com.example.model.bitacoraDocId
import com.example.model.buildTemplateSegments
import com.example.model.computeBitacoraDayTotals
import com.example.model.computeClassicAttendanceSyncSummary
import com.example.model.initialActivityCodeForWorkType
import com.example.model.nextContextualActionsFor
import com.example.model.snapHhMmToQuarterHour
import com.example.model.stepQuarterHour
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class AttendanceBitacoraModelsTest {

  @Test
  fun catalog_containsAll26ManualCodesAcross5Families() {
    assertEquals(26, BitacoraCatalog.allCodes.size)
    assertEquals("4100", BitacoraCatalog.findCode("4100")?.code)
    assertTrue(BitacoraCatalog.findCode("4200")?.requiresClientBackup == true)
    assertTrue(BitacoraCatalog.findCode("0030")?.isDeviation == true)
    assertTrue(BitacoraCatalog.findCode("2050")?.requiresCostCenter == true)
    assertTrue(BitacoraCatalog.findCode("3010")?.requiresAbsenceBackup == true)
  }

  @Test
  fun quarterHourSnappingAndStepping_roundsTo15MinMultiples() {
    assertEquals("08:30", snapHhMmToQuarterHour("08:34"))
    assertEquals("08:45", snapHhMmToQuarterHour("08:39"))
    assertEquals("09:00", stepQuarterHour("08:45", 1))
    assertEquals("08:30", stepQuarterHour("08:45", -1))
  }

  @Test
  fun section11_assignsTransferAndDemobOtAutomatically() {
    val segments = listOf(
      BitacoraSegment(id = "s1", activityCode = "1000", startTime = "08:00", endTime = "08:30"),
      BitacoraSegment(id = "s2", activityCode = "1010", startTime = "08:30", endTime = "09:00"),
      BitacoraSegment(id = "s3", activityCode = "1100", wtg = "WTG 05", ot = "OT-A", startTime = "09:00", endTime = "12:00"),
      BitacoraSegment(id = "s4", activityCode = "1010", startTime = "12:00", endTime = "12:30"),
      BitacoraSegment(id = "s5", activityCode = "1100", wtg = "WTG 09", ot = "OT-B", startTime = "12:30", endTime = "16:30"),
      BitacoraSegment(id = "s6", activityCode = "1900", startTime = "16:30", endTime = "17:00"),
    )
    val resolved = applySection11TransferOtRules(segments)
    assertEquals("OT-A", resolved[0].ot)
    assertEquals("OT-A", resolved[1].ot)
    assertEquals("OT-B", resolved[3].ot)
    assertEquals("WTG 09", resolved[5].wtg)
    assertEquals("OT-B", resolved[5].ot)
  }

  @Test
  fun templatesAndTotals_discount4100LunchAndLockHeInBodega() {
    val std = buildTemplateSegments(
      template = BitacoraQuickTemplate.STANDARD_1_WTG,
      projectId = "p1",
      projectName = "Cururos",
      wtg1 = "WTG 23",
      ot1 = "5166",
    )
    val stdTotals = computeBitacoraDayTotals(std)
    assertEquals(8 * 60, stdTotals.effectiveMinutes)
    assertEquals(60, stdTotals.lunchMinutes)
    assertFalse(stdTotals.isOverStandard8h)
    assertFalse(stdTotals.isBodegaNoHeLocked)

    val classic = computeClassicAttendanceSyncSummary(std, "p1")
    assertEquals("08:00", classic.entryTime)
    assertEquals("13:00", classic.lunchTime)
    assertEquals("17:00", classic.exitTime)
    assertFalse(classic.isOpenShift)
    assertEquals(AttendanceWorkType.PROYECTO, classic.workType)

    val bodega = buildTemplateSegments(
      template = BitacoraQuickTemplate.BODEGA_BAD_WEATHER,
      projectId = "p1",
      projectName = "Bodega Central",
      wtg1 = "",
      ot1 = "",
    )
    val bodegaTotals = computeBitacoraDayTotals(bodega)
    assertEquals(8 * 60, bodegaTotals.effectiveMinutes)
    assertTrue(bodegaTotals.isBodegaNoHeLocked)
    val bodegaClassic = computeClassicAttendanceSyncSummary(bodega, "p1")
    assertEquals(AttendanceWorkType.BODEGA, bodegaClassic.workType)
    assertEquals(AttendanceModality.NORMAL, bodegaClassic.modality)
  }

  @Test
  fun deviationAlertsAndContextualMachine_respect1h45And2hLimits() {
    val segments = listOf(
      BitacoraSegment(
        id = "dev1",
        activityCode = "1100",
        deviationCode = "0030",
        startTime = "09:00",
        endTime = "10:45",
      ),
    )
    val warnTotals = computeBitacoraDayTotals(segments)
    assertTrue(warnTotals.deviationWarning1h45)
    assertFalse(warnTotals.deviationReached2hCap)

    val capTotals = computeBitacoraDayTotals(
      listOf(segments[0].copy(endTime = "11:00")),
    )
    assertTrue(capTotals.deviationReached2hCap)

    val actions = nextContextualActionsFor(
      listOf(BitacoraSegment(id = "a1", activityCode = "1100", startTime = "09:00", isActive = true)),
    )
    assertTrue(actions.size <= 4)
    assertTrue(actions.any { it.code == "1010" })
    assertTrue(actions.any { it.code == "4100" })

    val absence = listOf(
      BitacoraSegment(id = "abs1", activityCode = "3010", startTime = "08:00", endTime = "17:00"),
    )
    assertTrue(nextContextualActionsFor(absence).isEmpty())
    val absSync = computeClassicAttendanceSyncSummary(absence, "p1")
    assertEquals(AttendanceWorkType.CASA, absSync.workType)
  }

  @Test
  fun excelExporter_buildsValidZipWithHojaIngresoAndResumenMensual() {
    val segs = buildTemplateSegments(
      template = BitacoraQuickTemplate.STANDARD_1_WTG,
      projectId = "p1",
      projectName = "Talinay Oriente",
      wtg1 = "WTG 23",
      ot1 = "51662196",
    )
    val bytes = BitacoraExcelExporter.buildWorkbookBytes(
      bitacoras = listOf(
        DailyBitacora(
          id = "2026-12-15_juan_acme_cl",
          userEmail = "juan@acme.cl",
          userName = "Juan Pérez",
          dateKey = "2026-12-15",
          displayDate = "15/12/2026",
          monthKey = "2026-12",
          primaryProjectId = "p1",
          primaryProjectName = "Talinay Oriente",
          primaryCostCenter = "Talinay Oriente",
          totalEffectiveMinutes = 480,
          entries = segs,
        ),
      ),
      monthKey = "2026-12",
    )
    assertEquals(0x50.toByte(), bytes[0])
    assertEquals(0x4B.toByte(), bytes[1])
    val entryTexts = buildMap<String, String> {
      ZipInputStream(ByteArrayInputStream(bytes)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          put(entry.name, zis.readBytes().toString(Charsets.UTF_8))
          zis.closeEntry()
          entry = zis.nextEntry
        }
      }
    }
    val allXml = entryTexts.values.joinToString("\n")
    assertTrue(allXml.contains("Hoja Ingreso CT-MAN-002"))
    assertTrue(allXml.contains("Resumen Mensual"))
    assertTrue(allXml.contains("51662196"))
    assertTrue(allXml.contains("Juan Pérez"))
    assertTrue(BitacoraHourType.HE50.excelCode == "HE50")
  }

  @Test
  fun bitacoraDocId_sanitizesDotsToMatchFirestoreIsValidId_andMapsInitialCodes() {
    val docId = bitacoraDocId("2026-12-20", "victorhugocayolamejia2030@gmail.com")
    assertFalse(docId.contains("."))
    assertFalse(docId.contains("@"))
    assertTrue(Regex("^[a-zA-Z0-9_\\-]+$").matches(docId))
    assertEquals("2026-12-20_victorhugocayolamejia2030_gmail_com", docId)

    assertEquals("1000", initialActivityCodeForWorkType(AttendanceWorkType.PROYECTO, AttendanceModality.NORMAL))
    assertEquals("4200", initialActivityCodeForWorkType(AttendanceWorkType.PROYECTO, AttendanceModality.STANDBY))
    assertEquals("2020", initialActivityCodeForWorkType(AttendanceWorkType.BODEGA, AttendanceModality.NORMAL))
    assertEquals("2050", initialActivityCodeForWorkType(AttendanceWorkType.VIAJE, AttendanceModality.NORMAL))
    assertEquals("2040", initialActivityCodeForWorkType(AttendanceWorkType.CURSO, AttendanceModality.NORMAL))
    assertEquals("2010", initialActivityCodeForWorkType(AttendanceWorkType.OFICINA, AttendanceModality.NORMAL))
  }
}
