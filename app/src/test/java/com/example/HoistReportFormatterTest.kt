package com.example

import com.example.model.HoistReportFormatter
import com.example.model.ProjectTask
import com.example.model.ProjectType
import com.example.model.TaskStage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HoistReportFormatterTest {

  private val sampleTasks = listOf(
    ProjectTask(
      id = "t32",
      title = "WTG A32",
      sortOrder = 1L,
      firstPartDate = "18/11/2026",
      secondPartDate = "19/11/2026",
      hoistResult = ProjectTask.HOIST_RESULT_CERTIFIED,
      progressPercent = 100L,
    ),
    ProjectTask(
      id = "t31",
      title = "WTG A31",
      sortOrder = 2L,
      firstPartDate = "19/11/2026",
      secondPartDate = "19/11/2026",
      hoistResult = ProjectTask.HOIST_RESULT_CERTIFIED,
      progressPercent = 100L,
    ),
    ProjectTask(
      id = "t25",
      title = "WTG A25",
      sortOrder = 3L,
      firstPartDate = "19/11/2026",
      secondPartDate = "",
      progressPercent = 50L,
      observation = "Peso patrón queda en plataforma de WTG A25 en zona segura.",
    ),
    ProjectTask(
      id = "t27",
      title = "WTG A27",
      sortOrder = 4L,
      progressPercent = 0L,
    ),
    ProjectTask(
      id = "t23",
      title = "WTG A23",
      sortOrder = 5L,
      progressPercent = 0L,
    ),
  )

  @Test
  fun resolvesLatestWorkDateAndAutoSuggestsTomorrowOrMondayOnFriday() {
    val latest = HoistReportFormatter.resolveLatestHoistWorkDate(sampleTasks, "25/11/2026")
    assertEquals("19/11/2026", latest) // Thursday 19/11/2026

    val thursdayNext = HoistReportFormatter.suggestNextHoistWorkDate("19/11/2026")
    assertEquals("20/11/2026", thursdayNext) // Friday
    assertEquals("mañana viernes 20/11/26", HoistReportFormatter.formatNextWorkPhrase("19/11/2026", thursdayNext))

    val fridayNext = HoistReportFormatter.suggestNextHoistWorkDate("20/11/2026")
    assertEquals("23/11/2026", fridayNext) // Next Monday!
    assertEquals("el lunes 23/11/26", HoistReportFormatter.formatNextWorkPhrase("20/11/2026", fridayNext))
  }

  @Test
  fun filtersOutCompletedTurbinesAndGeneratesFormattedEmail() {
    val candidates = HoistReportFormatter.resolvePendingNextCandidates(sampleTasks)
    val ids = candidates.map { it.id }
    assertFalse(ids.contains("t32"))
    assertFalse(ids.contains("t31"))
    assertEquals(listOf("t25", "t27", "t23"), ids)

    val report = HoistReportFormatter.buildHoistEmailReport(
      managerName = "Exequiel",
      year = 2026,
      progressPercentText = "16.7%",
      workDateDdMmYyyy = "19/11/2026",
      tasks = sampleTasks,
      nextDateDdMmYyyy = "20/11/2026",
      selectedNextTaskIds = setOf("t25", "t27", "t23"),
      extraManualObservations = "Pendiente llave en bodega.",
    )

    assertEquals("Reporte diario de Avance - Certificación Anual de Polipastos 2026", report.subject)
    assertFalse(report.subject.startsWith("RE:"))
    assertTrue(report.body.contains("Buenas tardes Exequiel:"))
    assertTrue(report.body.contains("Comparto con usted el avance de certificación anual polipastos 2026. Avance total 16.7%."))
    assertTrue(report.body.contains("Trabajos realizados el día jueves 19/11/26"))
    assertTrue(report.body.contains("• Se finaliza certificación de polipasto en WTG A32."))
    assertTrue(report.body.contains("• Se realiza certificación de polipasto en WTG A31."))
    assertTrue(report.body.contains("• Se inicia certificación de polipasto en WTG A25 (avance al 50%)."))
    assertTrue(report.body.contains("Trabajos a realizar mañana viernes 20/11/26."))
    assertTrue(report.body.contains("• Término de certificación de polipasto en WTG A25."))
    assertTrue(report.body.contains("• Trabajos de certificación de polipasto en WTG A27 y WTG A23."))
    assertTrue(report.body.contains("Observaciones."))
    assertTrue(report.body.contains("• Peso patrón queda en plataforma de WTG A25 en zona segura."))
    assertTrue(report.body.contains("• Pendiente llave en bodega."))

    assertTrue(report.htmlBody.contains("<u><b>Trabajos realizados el día jueves 19/11/26</b></u>"))
    assertTrue(report.htmlBody.contains("<u><b>Trabajos a realizar mañana viernes 20/11/26.</b></u>"))
    assertTrue(report.htmlBody.contains("<u><b>Observaciones.</b></u>"))
    assertTrue(report.htmlBody.contains("<li "))
    assertTrue(report.htmlBody.contains("Avance total 16.7%.</span>"))

    assertEquals(
      listOf("exequiel.gonzalez@aes.com", "wberger@core-tec.cl", "user@gmail.com"),
      HoistReportFormatter.parseEmailList("exequiel.gonzalez@aes.com; wberger@core-tec.cl, user@gmail.com"),
    )
  }

  @Test
  fun generatesCleaningEmailWithDateTrackedStagesPartialSuggestionsAndSavedProcedures() {
    val cleaningTasks = listOf(
      ProjectTask(
        id = "c1",
        title = "WTG 16",
        sortOrder = 1L,
        stages = listOf(
          TaskStage("s1", "Nacelle", completed = true, completedDate = "03/12/2026"),
          TaskStage("s2", "Torre", completed = true, completedDate = "03/12/2026"),
        ),
        progressPercent = 100L,
      ),
      ProjectTask(
        id = "c2",
        title = "WTG 17",
        sortOrder = 2L,
        stages = listOf(
          TaskStage("s1", "Nacelle", completed = true, completedDate = "03/12/2026"),
          TaskStage("s2", "Buje", completed = false, completedDate = ""),
          TaskStage("s3", "Palas", completed = false, completedDate = ""),
        ),
        progressPercent = 33L,
        observation = "Hidrolavadora queda guardada en bodega.",
      ),
      ProjectTask(
        id = "c3",
        title = "WTG 18",
        sortOrder = 3L,
        stages = listOf(
          TaskStage("s1", "Nacelle", completed = false, completedDate = ""),
          TaskStage("s2", "Palas", completed = false, completedDate = ""),
        ),
        progressPercent = 0L,
      ),
    )

    assertEquals(
      "03/12/2026",
      HoistReportFormatter.resolveLatestProjectWorkDate(ProjectType.LIMPIEZA, cleaningTasks, "04/12/2026"),
    )

    val defaultNext = HoistReportFormatter.defaultCleaningNextSelection(cleaningTasks)
    assertEquals(
      setOf(
        HoistReportFormatter.stageSelectionKey("c2", "s2"),
        HoistReportFormatter.stageSelectionKey("c2", "s3"),
      ),
      defaultNext,
    )

    val report = HoistReportFormatter.buildProjectEmailReport(
      projectType = ProjectType.LIMPIEZA,
      projectName = "Limpieza PEMR",
      siteName = "PEMR",
      managerName = "Pablo",
      year = 2026,
      progressPercentText = "44.4%",
      workDateDdMmYyyy = "03/12/2026",
      tasks = cleaningTasks,
      nextDateDdMmYyyy = "04/12/2026",
      selectedNextStageKeys = defaultNext + HoistReportFormatter.stageSelectionKey("c3", "s1") + HoistReportFormatter.stageSelectionKey("c3", "s2"),
      selectedTodayProcedures = listOf("Se realiza inducción de parque.", "Izaje de materiales"),
      selectedNextProcedures = listOf("Traslado de hidrolavadora", "Instalación de cuerdas"),
    )

    assertEquals("Reporte Diario Limpieza de turbinas PEMR 2026.", report.subject)
    assertTrue(report.body.contains("Buenas tardes Pablo:"))
    assertTrue(report.body.contains("Avance al 44.4%."))
    assertTrue(report.body.contains("• Se realiza inducción de parque."))
    assertTrue(report.body.contains("• Izaje de materiales."))
    assertTrue(report.body.contains("• Se realiza limpieza completa en WTG 16."))
    assertTrue(report.body.contains("• Limpieza en WTG 17: Nacelle."))
    assertTrue(report.body.contains("• Traslado de hidrolavadora."))
    assertTrue(report.body.contains("• Continuar y finalizar limpieza en WTG 17 (pendiente: Buje y Palas)."))
    assertTrue(report.body.contains("• Comienzo de limpieza en WTG 18."))
    assertTrue(report.body.contains("• WTG 17: Hidrolavadora queda guardada en bodega."))
    assertTrue(report.htmlBody.contains("Avance al 44.4%.</span>"))
  }

  @Test
  fun generatesRepairEmailWithWorkedAndNextStagesAndLegacyFallback() {
    val repairTasks = listOf(
      ProjectTask(
        id = "r1",
        title = "WTG-A01",
        subtitle = "Pala B",
        sortOrder = 1L,
        stages = listOf(
          TaskStage("st0", "Inspección inicial", completed = true, completedDate = ""),
          TaskStage("st1", "Preparación de shell a implantar", completed = true, completedDate = "03/12/2026"),
          TaskStage("st2", "Presentación del implante (shell) en la pala", completed = true, completedDate = "03/12/2026"),
          TaskStage("st3", "ajuste del implante (shell) en pala a reparar", completed = false, completedDate = ""),
        ),
        progressPercent = 75L,
      ),
    )

    val legacy = HoistReportFormatter.resolveLegacyCompletedStages(repairTasks)
    assertEquals(1, legacy.size)
    assertEquals("st0", legacy.first().stage.stageId)

    val defaultNext = HoistReportFormatter.defaultRepairNextSelection(repairTasks)
    assertEquals(setOf(HoistReportFormatter.stageSelectionKey("r1", "st3")), defaultNext)

    val report = HoistReportFormatter.buildProjectEmailReport(
      projectType = ProjectType.REPARACION,
      projectName = "Reparación WTG-A01",
      siteName = "Parque Sur",
      managerName = "Sergio",
      year = 2026,
      progressPercentText = "75%",
      workDateDdMmYyyy = "03/12/2026",
      tasks = repairTasks,
      nextDateDdMmYyyy = "04/12/2026",
      selectedNextStageKeys = defaultNext,
    )

    assertEquals("Reporte diario de Avance - Reparación de Palas Parque Sur 2026", report.subject)
    assertTrue(report.body.contains("Buenas tardes Sergio:"))
    assertTrue(report.body.contains("avance de reparación en WTG-A01 (Pala B). Avance aproximado 75%."))
    assertTrue(report.body.contains("• Preparación de shell a implantar."))
    assertTrue(report.body.contains("• Presentación del implante (shell) en la pala."))
    assertTrue(report.body.contains("• Continuar con ajuste del implante (shell) en pala a reparar."))
    assertTrue(report.body.contains("• Sin observaciones."))
    assertTrue(report.htmlBody.contains("Avance aproximado 75%.</span>"))
  }
}
