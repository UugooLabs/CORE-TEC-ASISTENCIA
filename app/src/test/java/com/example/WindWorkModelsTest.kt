package com.example

import com.example.model.ProjectTask
import com.example.model.ProjectType
import com.example.model.TaskStage
import com.example.model.TurbineRangeGenerator
import com.example.model.calculateHoistPercent
import com.example.model.computeProjectSummary
import org.junit.Assert.assertEquals
import org.junit.Test

class WindWorkModelsTest {

  @Test
  fun reparacion_calculatesProgressOverTotalGlobalStages() {
    val blade1 = ProjectTask(
      id = "b1",
      title = "WTG 01 · Pala A",
      progressPercent = 100L,
      stages = List(5) { idx ->
        TaskStage(stageId = "a$idx", name = "Etapa $idx", completed = true)
      },
    )
    val blade2 = ProjectTask(
      id = "b2",
      title = "WTG 01 · Pala B",
      progressPercent = 20L,
      stages = List(5) { idx ->
        TaskStage(stageId = "b$idx", name = "Etapa $idx", completed = idx == 0)
      },
    )
    val blade3 = ProjectTask(
      id = "b3",
      title = "WTG 01 · Pala C",
      progressPercent = 0L,
      stages = List(5) { idx ->
        TaskStage(stageId = "c$idx", name = "Etapa $idx", completed = false)
      },
    )

    val summary = computeProjectSummary(listOf(blade1, blade2, blade3), ProjectType.REPARACION)
    assertEquals(15L, summary.totalSteps)
    assertEquals(6L, summary.completedSteps)
    assertEquals(40.0, summary.progressPercent, 0.01)
  }

  @Test
  fun limpieza_calculatesProgressOverTotalGlobalParts() {
    val t1 = ProjectTask(
      id = "t1",
      title = "WTG 01",
      progressPercent = 60L,
      stages = listOf(
        TaskStage("1", "Nacelle izquierda", true),
        TaskStage("2", "Nacelle derecha", true),
        TaskStage("3", "Techo de nacelle", true),
        TaskStage("4", "Inferior de nacelle", false),
        TaskStage("5", "Palas", false),
      ),
    )
    val t2 = ProjectTask(
      id = "t2",
      title = "WTG 02",
      progressPercent = 20L,
      stages = listOf(
        TaskStage("6", "Nacelle izquierda", true),
        TaskStage("7", "Nacelle derecha", false),
        TaskStage("8", "Techo de nacelle", false),
        TaskStage("9", "Inferior de nacelle", false),
        TaskStage("10", "Palas", false),
      ),
    )

    val summary = computeProjectSummary(listOf(t1, t2), ProjectType.LIMPIEZA)
    assertEquals(10L, summary.totalSteps)
    assertEquals(4L, summary.completedSteps)
    assertEquals(40.0, summary.progressPercent, 0.01)
  }

  @Test
  fun polipasto_derivesStatusAndProgressFromPartDates() {
    assertEquals(0L, calculateHoistPercent("", ""))
    assertEquals(50L, calculateHoistPercent("03/12/2026", ""))
    assertEquals(100L, calculateHoistPercent("03/12/2026", "04/12/2026"))
    assertEquals(100L, calculateHoistPercent("", "04/12/2026"))

    val pendingTask = ProjectTask(id = "1", title = "WTG 01")
    val halfTask = ProjectTask(id = "2", title = "WTG 02", firstPartDate = "03/12/2026", progressPercent = 50L)
    val certTask = ProjectTask(
      id = "3",
      title = "WTG 03",
      firstPartDate = "03/12/2026",
      secondPartDate = "04/12/2026",
      progressPercent = 100L,
    )
    assertEquals("Pendiente", pendingTask.hoistStatusLabel)
    assertEquals("50%", halfTask.hoistStatusLabel)
    assertEquals("Certificado", certTask.hoistStatusLabel)

    val summary = computeProjectSummary(listOf(pendingTask, halfTask, certTask), ProjectType.POLIPASTO)
    assertEquals(50.0, summary.progressPercent, 0.01)
  }

  @Test
  fun rangeGenerator_buildsNumericAndAlphaRanges() {
    val numeric = TurbineRangeGenerator.generateNames("WTG ", 1, 23, 2)
    assertEquals(23, numeric.size)
    assertEquals("WTG 01", numeric.first())
    assertEquals("WTG 23", numeric.last())

    val alpha = TurbineRangeGenerator.generateNames("WTG A", 2, 12, 2)
    assertEquals(11, alpha.size)
    assertEquals("WTG A02", alpha.first())
    assertEquals("WTG A12", alpha.last())
  }

  @Test
  fun summary_excludesSoftDeletedTasksAndChecksPermissions() {
    val active = ProjectTask(
      id = "t1",
      title = "WTG 01",
      stages = listOf(
        TaskStage("1", "Lijado", true),
        TaskStage("2", "Pintura", false),
      ),
      progressPercent = 50L,
      deleted = false,
    )
    val deletedTask = ProjectTask(
      id = "t2",
      title = "WTG 02",
      stages = listOf(
        TaskStage("3", "Lijado", true),
        TaskStage("4", "Pintura", true),
      ),
      progressPercent = 100L,
      deleted = true,
    )
    val summary = computeProjectSummary(listOf(active, deletedTask), ProjectType.REPARACION)
    assertEquals(1L, summary.totalTasks)
    assertEquals(2L, summary.totalSteps)
    assertEquals(1L, summary.completedSteps)
    assertEquals(50.0, summary.progressPercent, 0.01)

    val project = com.example.model.Project(
      id = "p1",
      ownerId = "ownerUid",
      ownerEmail = "owner@gmail.com",
      memberEmails = listOf("owner@gmail.com", "admin@gmail.com", "editor@gmail.com", "viewer@gmail.com"),
      editorEmails = listOf("owner@gmail.com", "admin@gmail.com", "editor@gmail.com"),
      adminEmails = listOf("owner@gmail.com", "admin@gmail.com"),
    )
    assertEquals(true, project.isAdmin("owner@gmail.com", "ownerUid"))
    assertEquals(true, project.isAdmin("admin@gmail.com", "adminUid"))
    assertEquals(false, project.isAdmin("editor@gmail.com", "otherUid"))
    assertEquals(true, project.canEdit("owner@gmail.com", "ownerUid"))
    assertEquals(true, project.canEdit("admin@gmail.com", "adminUid"))
    assertEquals(true, project.canEdit("editor@gmail.com", "otherUid"))
    assertEquals(false, project.canEdit("viewer@gmail.com", "viewerUid"))
    assertEquals(true, project.canDelete("admin@gmail.com", "adminUid"))
    assertEquals(false, project.canDelete("editor@gmail.com", "otherUid"))
    assertEquals(com.example.model.CollaboratorRole.OWNER, project.roleFor("owner@gmail.com", "ownerUid"))
    assertEquals(com.example.model.CollaboratorRole.ADMIN, project.roleFor("admin@gmail.com", "adminUid"))
    assertEquals(com.example.model.CollaboratorRole.EDITOR, project.roleFor("editor@gmail.com", "otherUid"))
    assertEquals(com.example.model.CollaboratorRole.VIEWER, project.roleFor("viewer@gmail.com", "viewerUid"))
  }

  @Test
  fun hoist_failedCertificationStaysAt50PercentAndNotCertifiedLabel() {
    val failedPct = calculateHoistPercent("03/12/2026", "04/12/2026", ProjectTask.HOIST_RESULT_FAILED)
    assertEquals(50L, failedPct)

    val failedTask = ProjectTask(
      id = "h1",
      title = "WTG 05",
      firstPartDate = "03/12/2026",
      secondPartDate = "04/12/2026",
      hoistResult = ProjectTask.HOIST_RESULT_FAILED,
      progressPercent = failedPct,
    )
    assertEquals("No certificado", failedTask.hoistStatusLabel)
    assertEquals(false, failedTask.isHoistCertified)
    assertEquals(true, failedTask.isHoistFailed)
  }

  @Test
  fun monthlyAttendance_computesUniqueDaysAndTotalHoursAcrossProjects() {
    val records = listOf(
      com.example.model.AttendanceRecord(
        id = "u1_2026-12-01",
        userId = "u1",
        projectId = "p1",
        projectName = "Polipasto Norte",
        dateKey = "2026-12-01",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "16:30",
      ),
      com.example.model.AttendanceRecord(
        id = "u1_2026-12-02",
        userId = "u1",
        projectId = "p2",
        projectName = "Reparación Sur",
        dateKey = "2026-12-02",
        monthKey = "2026-12",
        entryTime = "07:15",
        exitTime = "15:15",
      ),
      com.example.model.AttendanceRecord(
        id = "u1_2026-11-30",
        userId = "u1",
        projectId = "p1",
        projectName = "Polipasto Norte",
        dateKey = "2026-11-30",
        monthKey = "2026-11",
        entryTime = "08:00",
        exitTime = "17:00",
      ),
    )
    val summary = com.example.model.computeMonthlyAttendanceSummary(records, "2026-12", "u1")
    assertEquals(2, summary.uniqueDaysCount)
    assertEquals(2, summary.completedShiftsCount)
    assertEquals(990, summary.totalMinutes)
    assertEquals("16h 30m", com.example.model.formatDurationMinutes(summary.totalMinutes))
    assertEquals(2, summary.byProject.size)
  }

  @Test
  fun groupAttendance_matchesUserByEmailAndSuggestsPreviousDayCrew() {
    val records = listOf(
      com.example.model.AttendanceRecord(
        id = com.example.model.attendanceDocId("ana@gmail.com", "2026-12-01"),
        userId = "uidAna",
        userEmail = "ana@gmail.com",
        userName = "Ana",
        markedByEmail = "ana@gmail.com",
        projectId = "p1",
        projectName = "Limpieza Norte",
        dateKey = "2026-12-01",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "16:00",
      ),
      com.example.model.AttendanceRecord(
        id = com.example.model.attendanceDocId("bob@gmail.com", "2026-12-01"),
        userId = com.example.model.attendanceMemberKeyId("bob@gmail.com"),
        userEmail = "bob@gmail.com",
        userName = "Bob",
        markedByEmail = "ana@gmail.com",
        projectId = "p1",
        projectName = "Limpieza Norte",
        dateKey = "2026-12-01",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "16:00",
      ),
      com.example.model.AttendanceRecord(
        id = com.example.model.attendanceDocId("carlos@gmail.com", "2026-12-02"),
        userId = com.example.model.attendanceMemberKeyId("carlos@gmail.com"),
        userEmail = "carlos@gmail.com",
        userName = "Carlos",
        markedByEmail = "ana@gmail.com",
        projectId = "p1",
        projectName = "Limpieza Norte",
        dateKey = "2026-12-02",
        monthKey = "2026-12",
        entryTime = "09:00",
        exitTime = "17:00",
      ),
    )

    // Bob logs in on his own phone with his Firebase UID ("realBobUid") -> matched by email!
    val bobSummary = com.example.model.computeMonthlyAttendanceSummary(
      records = records,
      monthKey = "2026-12",
      filterUserId = "realBobUid",
      filterUserEmail = "bob@gmail.com",
    )
    assertEquals(1, bobSummary.uniqueDaysCount)
    assertEquals(480, bobSummary.totalMinutes)
    assertEquals(true, records[1].belongsToUser("realBobUid", "BOB@gmail.com"))

    // Team breakdown includes all 3 people with their own dates and hours
    val teamSummary = com.example.model.computeMonthlyAttendanceSummary(records, "2026-12")
    assertEquals(3, teamSummary.byPerson.size)
    assertEquals(1440, teamSummary.totalMinutes)

    // Suggest crew from previous day relative to 2026-12-03 picks 2026-12-02 (Carlos)
    val suggestedDec3 = com.example.model.suggestCrewFromPreviousDay(records, "p1", "2026-12-03")
    assertEquals(1, suggestedDec3.size)
    assertEquals("carlos@gmail.com", suggestedDec3.first().normalizedEmail)

    // Suggest crew relative to 2026-12-02 picks 2026-12-01 (Ana + Bob)
    val suggestedDec2 = com.example.model.suggestCrewFromPreviousDay(records, "p1", "2026-12-02")
    assertEquals(2, suggestedDec2.size)
  }

  @Test
  fun polipasto_sortsBySecondDateDescendingChronologically() {
    val tOld = ProjectTask(
      id = "1",
      title = "WTG 01",
      sortOrder = 0L,
      firstPartDate = "20/12/2025",
      secondPartDate = "28/12/2025",
    )
    val tNewJan = ProjectTask(
      id = "2",
      title = "WTG 02",
      sortOrder = 1L,
      firstPartDate = "04/01/2026",
      secondPartDate = "05/01/2026",
    )
    val tMidDec = ProjectTask(
      id = "3",
      title = "WTG 03",
      sortOrder = 2L,
      firstPartDate = "01/12/2026",
      secondPartDate = "03/12/2026",
    )
    val tNoSecond = ProjectTask(
      id = "4",
      title = "WTG 04",
      sortOrder = 3L,
      firstPartDate = "10/12/2026",
      secondPartDate = "",
    )

    val sorted = com.example.model.sortHoistTasksBySecondDateDesc(
      listOf(tOld, tNoSecond, tNewJan, tMidDec),
    )
    assertEquals(listOf("WTG 03", "WTG 02", "WTG 01", "WTG 04"), sorted.map { it.title })
    assertEquals(20261203L, com.example.model.parseDdMmYyyyToComparableKey("03/12/2026"))
    assertEquals(0L, com.example.model.parseDdMmYyyyToComparableKey(""))
  }

  @Test
  fun cleaningPresets_containsExactTenTurbineParts() {
    assertEquals(
      listOf(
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
      ),
      com.example.model.DefaultFieldPresets.cleaningParts,
    )
    assertEquals(
      com.example.model.DefaultFieldPresets.cleaningParts,
      com.example.model.DefaultFieldPresets.defaultCleaningSelection,
    )
  }

  @Test
  fun overtime_separatesNormal50PercentAnd100PercentPerPersonPerWeek() {
    // Same week (Mon 2026-11-30 .. Sun 2026-12-06):
    // Ana works Tue 12h + Wed 12h + Thu 12h + Fri 12h = 48h ordinary weekdays -> 45h normal + 3h @ 50%
    // Plus Tue was marked? No, let's mark Fri as holiday=false, Sat 6h (100%), Sun 4h (100%).
    // Also Bob works Tue 10h + Wed 10h = 20h -> isolated from Ana's 45h weekly cap (all 20h normal).
    // Also Mon 2026-12-07 (holiday=true, 8h) -> 8h @ 100%.
    val records = listOf(
      com.example.model.AttendanceRecord(
        id = "ana_1201",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-12-01",
        monthKey = "2026-12",
        entryTime = "07:00",
        exitTime = "19:00", // 12h Tue
      ),
      com.example.model.AttendanceRecord(
        id = "ana_1202",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-12-02",
        monthKey = "2026-12",
        entryTime = "07:00",
        exitTime = "19:00", // 12h Wed
      ),
      com.example.model.AttendanceRecord(
        id = "ana_1203",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-12-03",
        monthKey = "2026-12",
        entryTime = "07:00",
        exitTime = "19:00", // 12h Thu
      ),
      com.example.model.AttendanceRecord(
        id = "ana_1204",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-12-04",
        monthKey = "2026-12",
        entryTime = "07:00",
        exitTime = "19:00", // 12h Fri -> reaches 48h -> 9h normal + 3h @ 50%
      ),
      com.example.model.AttendanceRecord(
        id = "ana_1205",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-12-05",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "14:00", // 6h Sat -> 100%
      ),
      com.example.model.AttendanceRecord(
        id = "ana_1206",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-12-06",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "12:00", // 4h Sun -> 100%
      ),
      com.example.model.AttendanceRecord(
        id = "ana_1207",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-12-07",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "16:00", // 8h Mon holiday -> 100%
        holiday = true,
      ),
      com.example.model.AttendanceRecord(
        id = "bob_1201",
        userId = "uBob",
        userEmail = "bob@gmail.com",
        userName = "Bob",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-12-01",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "18:00", // 10h Tue
      ),
      com.example.model.AttendanceRecord(
        id = "bob_1202",
        userId = "uBob",
        userEmail = "bob@gmail.com",
        userName = "Bob",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-12-02",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "18:00", // 10h Wed
      ),
    )

    val policy = com.example.model.OvertimePolicy(
      useDailySchedule = false,
      weeklyStandardHours = 45,
      saturday100 = true,
      sunday100 = true,
      holiday100 = true,
    )

    val anaSummary = com.example.model.computeMonthlyAttendanceSummary(
      records = records,
      monthKey = "2026-12",
      filterUserEmail = "ana@gmail.com",
      overtimePolicy = policy,
    )
    assertEquals(45 * 60, anaSummary.normalMinutes)
    assertEquals(3 * 60, anaSummary.overtime50Minutes)
    assertEquals(18 * 60, anaSummary.overtime100Minutes)
    assertEquals(66 * 60, anaSummary.totalMinutes)

    // When Saturday is configured as NOT 100%, Sat 6h adds onto weekday pool -> extra 50% becomes 9h, 100% becomes 12h
    val noSat100Summary = com.example.model.computeMonthlyAttendanceSummary(
      records = records,
      monthKey = "2026-12",
      filterUserEmail = "ana@gmail.com",
      overtimePolicy = policy.copy(saturday100 = false),
    )
    assertEquals(45 * 60, noSat100Summary.normalMinutes)
    assertEquals(9 * 60, noSat100Summary.overtime50Minutes)
    assertEquals(12 * 60, noSat100Summary.overtime100Minutes)

    // Team summary preserves per-person isolation (Bob's 20h are all Normal, not overflowed by Ana)
    val teamSummary = com.example.model.computeMonthlyAttendanceSummary(
      records = records,
      monthKey = "2026-12",
      overtimePolicy = policy,
    )
    assertEquals(65 * 60, teamSummary.normalMinutes)
    assertEquals(3 * 60, teamSummary.overtime50Minutes)
    assertEquals(18 * 60, teamSummary.overtime100Minutes)
  }

  @Test
  fun whatsappMessage_includesHeaderProjectDateTimeMembersAndHoliday() {
    val msg = com.example.model.buildAttendanceWhatsAppMessage(
      isEntry = true,
      projectName = "Limpieza Chiloé",
      displayDate = "03/12/2026",
      timeHhMm = "07:45",
      members = listOf(
        com.example.model.CrewMember(email = "ana@gmail.com", displayName = "Ana"),
        com.example.model.CrewMember(email = "luis", displayName = "Luis"),
      ),
      isHoliday = true,
    )
    assertEquals(true, msg.contains("*INGRESO A PARQUE*"))
    assertEquals(true, msg.contains("Proyecto: Limpieza Chiloé"))
    assertEquals(true, msg.contains("Fecha: 03/12/2026"))
    assertEquals(true, msg.contains("Hora: 07:45"))
    assertEquals(false, msg.contains("Día: Feriado"))
    assertEquals(true, msg.contains("Integrantes (2):"))
    assertEquals(true, msg.contains("• Ana"))
    assertEquals(true, msg.contains("• Luis"))
  }

  @Test
  fun overtime_dailyScheduleEvaluatesMonToThuAndFridayIndependently() {
    // Schedule: Mon-Thu 10h (600m), Fri 5h (300m) -> total 45h
    val dailyPolicy = com.example.model.OvertimePolicy(
      useDailySchedule = true,
      monMinutes = 600,
      tueMinutes = 600,
      wedMinutes = 600,
      thuMinutes = 600,
      friMinutes = 300,
      monWindow = "",
      tueWindow = "",
      wedWindow = "",
      thuWindow = "",
      friWindow = "",
      saturday100 = true,
      sunday100 = true,
      holiday100 = true,
    )
    // User did NOT work Mon-Wed, worked Thu 11h (10h normal + 1h @50%), Fri 8h (5h normal + 3h @50%), Sat 4h (4h @100%)
    val records = listOf(
      com.example.model.AttendanceRecord(
        id = "u_thu",
        userId = "u1",
        userEmail = "tec@gmail.com",
        userName = "Tec",
        projectId = "p1",
        projectName = "Parque",
        dateKey = "2026-12-03", // Thursday
        monthKey = "2026-12",
        entryTime = "07:00",
        exitTime = "18:00", // 11h
      ),
      com.example.model.AttendanceRecord(
        id = "u_fri",
        userId = "u1",
        userEmail = "tec@gmail.com",
        userName = "Tec",
        projectId = "p1",
        projectName = "Parque",
        dateKey = "2026-12-04", // Friday
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "16:00", // 8h -> 5h normal + 3h @ 50%
      ),
      com.example.model.AttendanceRecord(
        id = "u_sat",
        userId = "u1",
        userEmail = "tec@gmail.com",
        userName = "Tec",
        projectId = "p1",
        projectName = "Parque",
        dateKey = "2026-12-05", // Saturday
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "12:00", // 4h -> 100%
      ),
    )

    val summary = com.example.model.computeMonthlyAttendanceSummary(
      records = records,
      monthKey = "2026-12",
      filterUserEmail = "tec@gmail.com",
      overtimePolicy = dailyPolicy,
    )
    assertEquals(15 * 60, summary.normalMinutes)
    assertEquals(4 * 60, summary.overtime50Minutes)
    assertEquals(4 * 60, summary.overtime100Minutes)
    assertEquals("Horario diario configurado", dailyPolicy.summaryScheduleLabel())
  }

  @Test
  fun hoist_isHoistCompletedIncludesBothCertifiedAndNotCertified() {
    val halfOnly = ProjectTask(
      id = "1",
      title = "WTG 01",
      firstPartDate = "01/12/2026",
      secondPartDate = "",
      progressPercent = 50L,
    )
    val certified = ProjectTask(
      id = "2",
      title = "WTG 02",
      firstPartDate = "01/12/2026",
      secondPartDate = "02/12/2026",
      hoistResult = ProjectTask.HOIST_RESULT_CERTIFIED,
      progressPercent = 100L,
    )
    val notCertified = ProjectTask(
      id = "3",
      title = "WTG 03",
      firstPartDate = "01/12/2026",
      secondPartDate = "02/12/2026",
      hoistResult = ProjectTask.HOIST_RESULT_FAILED,
      progressPercent = 50L,
    )
    assertEquals(false, halfOnly.isHoistCompleted)
    assertEquals(true, certified.isHoistCompleted)
    assertEquals(true, notCertified.isHoistCompleted)
  }

  @Test
  fun overtime_supportsIndependentPerProjectPolicies() {
    val policyA = com.example.model.OvertimePolicy(
      useDailySchedule = true,
      monMinutes = 600,
      tueMinutes = 600,
      wedMinutes = 600,
      thuMinutes = 600,
      friMinutes = 300, // Friday 5h standard -> 8h shift gives 5h normal + 3h @ 50%
      saturday100 = true,
    )
    val policyB = com.example.model.OvertimePolicy(
      useDailySchedule = false,
      weeklyStandardHours = 40,
      saturday50 = false,
      saturday100 = false, // Saturday in Project B goes to weekly normal/50% pool
    )

    val records = listOf(
      com.example.model.AttendanceRecord(
        id = "r_a",
        userId = "u1",
        userEmail = "tec@gmail.com",
        userName = "Tec",
        projectId = "pA",
        projectName = "Proyecto A",
        dateKey = "2026-12-04", // Friday
        displayDate = "04/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "16:00", // 8h on pA -> 5h normal + 3h @50%
      ),
      com.example.model.AttendanceRecord(
        id = "r_b",
        userId = "u1",
        userEmail = "tec@gmail.com",
        userName = "Tec",
        projectId = "pB",
        projectName = "Proyecto B",
        dateKey = "2026-12-05", // Saturday
        displayDate = "05/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "14:00", // 6h Sat on pB (saturday100=false, weekly 40h pool -> all 6h normal!)
      ),
    )

    val summary = com.example.model.computeMonthlyAttendanceSummary(
      records = records,
      monthKey = "2026-12",
      filterUserEmail = "tec@gmail.com",
      policyByProject = mapOf("pA" to policyA, "pB" to policyB),
    )
    assertEquals(11 * 60, summary.normalMinutes)
    assertEquals(3 * 60, summary.overtime50Minutes)
    assertEquals(0, summary.overtime100Minutes)
  }

  @Test
  fun excelDayTypeLabel_andPastWhatsApp_formatsCombinedEntryExitAndDayType() {
    val normalRec = com.example.model.AttendanceRecord(dateKey = "2026-12-03", holiday = false) // Thu
    val satRec = com.example.model.AttendanceRecord(dateKey = "2026-12-05", holiday = false) // Sat
    val sunRec = com.example.model.AttendanceRecord(dateKey = "2026-12-06", holiday = false) // Sun
    val holRec = com.example.model.AttendanceRecord(dateKey = "2026-12-03", holiday = true)

    assertEquals("Normal", com.example.model.excelDayTypeLabel(normalRec))
    assertEquals("Sábado", com.example.model.excelDayTypeLabel(satRec))
    assertEquals("Domingo", com.example.model.excelDayTypeLabel(sunRec))
    assertEquals("Normal", com.example.model.excelDayTypeLabel(holRec))

    val msg = com.example.model.buildAttendanceWhatsAppMessage(
      isEntry = true,
      projectName = "Reparación Sur",
      displayDate = "01/12/2026",
      timeHhMm = "08:00",
      exitTimeHhMm = "17:30",
      members = listOf(com.example.model.CrewMember(email = "ana@gmail.com", displayName = "Ana")),
      isHoliday = false,
    )
    assertEquals(true, msg.contains("*REGISTRO DE ASISTENCIA*"))
    assertEquals(true, msg.contains("Ingreso: 08:00"))
    assertEquals(true, msg.contains("Salida: 17:30"))
    assertEquals(true, msg.contains("• Ana"))
  }

  @Test
  fun excelExporter_generatesMultiSheetWorkbookPerMonthWithAllColumnsAndTotals() {
    val decPolicy = com.example.model.OvertimePolicy(
      useDailySchedule = true,
      monMinutes = 540, // 9h
      tueMinutes = 540,
      wedMinutes = 540,
      thuMinutes = 540,
      friMinutes = 300, // 5h -> Friday 8h = 5h normal + 3h @50%
      saturday100 = true,
      sunday100 = true,
      holiday100 = true,
    )
    val records = listOf(
      com.example.model.AttendanceRecord(
        id = "a_dec4",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana Pérez",
        markedByEmail = "supervisor@gmail.com",
        markedByName = "Supervisor Jefe",
        markedAtMillis = 1796389200000L, // 2026-12-04
        projectId = "p1",
        projectName = "Parque Norte",
        projectCode = "PRJ-01",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        dateKey = "2026-12-04", // Friday
        displayDate = "04/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "16:00", // 8h (5h normal + 3h @50%)
        entryLat = -42.481234,
        entryLon = -73.765432,
      ),
      com.example.model.AttendanceRecord(
        id = "l_dec5",
        userId = "uLuis",
        userEmail = "luis",
        userName = "Luis",
        markedByEmail = "ana@gmail.com",
        markedByName = "Ana Pérez",
        markedAtMillis = 1796475600000L,
        projectId = "p2",
        projectName = "Parque Sur",
        workType = com.example.model.AttendanceWorkType.BODEGA.name,
        dateKey = "2026-12-05", // Saturday
        displayDate = "05/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "14:00", // 6h @100%
        entryLat = -41.123456,
        entryLon = -72.654321,
      ),
      com.example.model.AttendanceRecord(
        id = "a_nov20",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana Pérez",
        markedByEmail = "ana@gmail.com",
        markedByName = "Ana Pérez",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-11-20", // Friday holiday
        displayDate = "20/11/2026",
        monthKey = "2026-11",
        entryTime = "09:00",
        exitTime = "13:00", // 4h @100%
        holiday = true,
      ),
    )

    val xlsxBytes = com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
      records = records,
      policyByProject = mapOf("p1" to decPolicy, "p2" to decPolicy),
      defaultPolicy = decPolicy,
      asOfDateKey = "2026-12-06",
    )

    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }

    val workbookXml = entries["xl/workbook.xml"] ?: ""
    assertEquals(true, workbookXml.contains("Diciembre 2026"))
    assertEquals(true, workbookXml.contains("Noviembre 2026"))
    assertEquals(true, workbookXml.contains("Ficha - Ana Pérez"))
    assertEquals(true, workbookXml.contains("Ficha - Luis"))

    val stylesXml = entries["xl/styles.xml"] ?: ""
    assertEquals(true, stylesXml.contains("cellXfs"))

    val decSheetXml = entries["xl/worksheets/sheet1.xml"] ?: ""
    val novSheetXml = entries["xl/worksheets/sheet2.xml"] ?: ""
    val anaProfileXml = entries["xl/worksheets/sheet3.xml"] ?: ""
    val luisProfileXml = entries["xl/worksheets/sheet4.xml"] ?: ""

    listOf(
      "Código",
      "Proyecto",
      "Fecha",
      "Código Usuario",
      "Técnico",
      "Entrada",
      "Hora de almuerzo",
      "Salida",
      "Modalidad",
      "Registrado por",
      "Fecha y hora de registro",
      "Ubicación GPS (Lat, Lon)",
      "PRJ-01",
      "Parque Norte",
      "002",
      "Bodega",
      "001",
      "En casa",
      "Automático (sin ingreso)",
      "Supervisor Jefe",
      "-42.481234",
      "Ana Pérez",
      "Luis",
      "Normal",
      "Resumen de asistencia por integrante (días)",
      "Días Proyecto",
      "Días Bodega",
      "Días Oficina",
      "Días Casa",
      "Días Standby",
      "Días trabajados",
      "TOTAL EQUIPO",
      "SUM(",
    ).forEach { expected ->
      assertEquals("Missing '$expected' in December sheet", true, decSheetXml.contains(expected))
    }

    listOf(
      "Horas totales (h)",
      "Horas normales (h)",
      "Extra 50% (h)",
      "Extra 100% (h)",
      "Standby (h)",
      "Resumen de horas por integrante (en horas)",
    ).forEach { forbidden ->
      assertEquals("Unexpected '$forbidden' in December sheet", false, decSheetXml.contains(forbidden))
    }

    assertEquals(true, novSheetXml.contains("Normal"))
    assertEquals(true, novSheetXml.contains("En casa"))
    assertEquals(false, novSheetXml.contains("Horas totales (h)"))

    // Verify illustrative per-user profile sheets with color calendar legend & day counts (no weekly hours)
    assertEquals(true, anaProfileXml.contains("Ficha Laboral · Ana Pérez"))
    assertEquals(true, anaProfileXml.contains("Leyenda calendario:"))
    assertEquals(true, anaProfileXml.contains("Calendario Ilustrativo"))
    assertEquals(true, anaProfileXml.contains("Días Proyecto"))
    assertEquals(true, anaProfileXml.contains("08:00-16:00"))
    assertEquals(false, anaProfileXml.contains("Horas trabajadas por semana"))
    assertEquals(false, anaProfileXml.contains("Total semana (h)"))
    assertEquals(false, anaProfileXml.contains("100% Extra"))
    assertEquals(false, anaProfileXml.contains("0.00 h"))
    assertEquals(true, luisProfileXml.contains("Ficha Laboral · Luis"))
    assertEquals(true, luisProfileXml.contains("Bodega"))
  }

  @Test
  fun autoCasaAndUserProfileStats_computesCalendarWeeklyHoursAndModes() {
    val policy = com.example.model.OvertimePolicy(
      useDailySchedule = false,
      weeklyStandardHours = 45,
      saturday100 = true,
      sunday100 = true,
      holiday100 = true,
    )
    val records = listOf(
      com.example.model.AttendanceRecord(
        id = "r1",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana",
        projectId = "p1",
        projectName = "Parque Chiloé",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        dateKey = "2026-12-01", // Tue
        displayDate = "01/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "18:00", // 10h
        entryLat = -42.5,
        entryLon = -73.8,
      ),
      com.example.model.AttendanceRecord(
        id = "r2",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana",
        projectId = "p1",
        projectName = "Parque Chiloé",
        workType = com.example.model.AttendanceWorkType.BODEGA.name,
        dateKey = "2026-12-03", // Thu
        displayDate = "03/12/2026",
        monthKey = "2026-12",
        entryTime = "09:00",
        exitTime = "17:00", // 8h Bodega
      ),
      com.example.model.AttendanceRecord(
        id = "r3",
        userId = "uAna",
        userEmail = "ana@gmail.com",
        userName = "Ana",
        projectId = "p1",
        projectName = "Parque Chiloé",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        dateKey = "2026-12-05", // Sat -> 100%
        displayDate = "05/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "12:00", // 4h 100%
      ),
    )

    // Days 1..5 -> 01(Proj), 02(auto Casa), 03(Bodega), 04(auto Casa), 05(Sat 100%)
    val filled = com.example.model.buildMonthRecordsWithAutoCasa(
      monthKey = "2026-12",
      userRecordsInMonth = records,
      memberEmailOrKey = "ana@gmail.com",
      memberDisplayName = "Ana",
      asOfDateKey = "2026-12-05",
    )
    assertEquals(5, filled.size)
    assertEquals(2, filled.count { it.resolvedWorkType == com.example.model.AttendanceWorkType.CASA })
    assertEquals(0, filled.first { it.dateKey == "2026-12-02" }.durationMinutes)

    val stats = com.example.model.computeUserMonthlyProfileStats(
      allRecords = records,
      monthKey = "2026-12",
      targetUserId = "uAna",
      targetUserEmail = "ana@gmail.com",
      targetDisplayName = "Ana",
      defaultPolicy = policy,
      asOfDateKey = "2026-12-05",
    )
    assertEquals(2, stats.projectDaysCount) // Tue + Sat
    assertEquals(1, stats.bodegaDaysCount) // Thu
    assertEquals(2, stats.casaDaysCount) // Wed + Fri
    assertEquals(0, stats.extra100DaysCount) // No WORK_100 override; category reflects place
    assertEquals(22 * 60, stats.totalMinutes)
    assertEquals(18 * 60, stats.normalMinutes)
    assertEquals(4 * 60, stats.overtime100Minutes)
    assertEquals(
      com.example.model.CalendarDayCategory.PROJECT,
      stats.calendarDays.first { it.dayOfMonth == 1 }.category,
    )
    assertEquals(
      com.example.model.CalendarDayCategory.CASA,
      stats.calendarDays.first { it.dayOfMonth == 2 }.category,
    )
    assertEquals(
      com.example.model.CalendarDayCategory.BODEGA,
      stats.calendarDays.first { it.dayOfMonth == 3 }.category,
    )
    assertEquals(
      com.example.model.CalendarDayCategory.PROJECT,
      stats.calendarDays.first { it.dayOfMonth == 5 }.category,
    )
    assertEquals(
      com.example.model.CalendarDayCategory.FUTURE,
      stats.calendarDays.first { it.dayOfMonth == 6 }.category,
    )
  }

  @Test
  fun whatsappMessage_includesGpsCoordinatesAndBodegaLocation() {
    val msg = com.example.model.buildAttendanceWhatsAppMessage(
      isEntry = true,
      projectName = "Parque Chiloé",
      displayDate = "04/12/2026",
      timeHhMm = "08:15",
      members = listOf(com.example.model.CrewMember("ana@gmail.com", "Ana")),
      workType = com.example.model.AttendanceWorkType.BODEGA,
      latitude = -42.481234,
      longitude = -73.765432,
    )
    assertEquals(true, msg.contains("*INICIO · BODEGA*"))
    assertEquals(true, msg.contains("Código: 002"))
    assertEquals(true, msg.contains("Lugar: Bodega"))
    assertEquals(true, msg.contains("Modalidad: Normal"))
    assertEquals(true, msg.contains("Ubicación: Lat -42.481234, Lon -73.765432"))
    assertEquals(true, msg.contains("https://maps.google.com/?q=-42.481234,-73.765432"))
  }

  @Test
  fun defaultSchedulePolicy_countsOutsideWindowAndWeekendsAt50PercentAndHolidaysAt100Percent() {
    val policy = com.example.model.OvertimePolicy.defaultSchedulePolicy()
    assertEquals(true, policy.saturday50)
    assertEquals(true, policy.sunday50)
    assertEquals(false, policy.saturday100)
    assertEquals(false, policy.sunday100)
    assertEquals(true, policy.holiday100)
    assertEquals("Horario: L-J 08:00–18:00 · V 08:00–13:00", policy.summaryScheduleLabel())

    val records = listOf(
      // Thu 2026-12-03: 07:30-19:00 -> inside 08:00-18:00 = 10h gross (no lunch marked -> full scheduled span counts as normal), 07:30-08:00 + 18:00-19:00 = 90m @ 50%
      com.example.model.AttendanceRecord(
        id = "r_thu",
        userId = "u1",
        userEmail = "tec@gmail.com",
        projectId = "p1",
        dateKey = "2026-12-03",
        monthKey = "2026-12",
        entryTime = "07:30",
        exitTime = "19:00",
      ),
      // Fri 2026-12-04: 08:00-15:00 -> inside 08:00-13:00 = 5h normal, 2h outside = 120m @ 50%
      com.example.model.AttendanceRecord(
        id = "r_fri",
        userId = "u1",
        userEmail = "tec@gmail.com",
        projectId = "p1",
        dateKey = "2026-12-04",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "15:00",
      ),
      // Sat 2026-12-05: 09:00-13:00 -> 4h @ 50% (weekend rule)
      com.example.model.AttendanceRecord(
        id = "r_sat",
        userId = "u1",
        userEmail = "tec@gmail.com",
        projectId = "p1",
        dateKey = "2026-12-05",
        monthKey = "2026-12",
        entryTime = "09:00",
        exitTime = "13:00",
      ),
      // Sun 2026-12-06: 09:00-12:00 -> 3h @ 50% (weekend rule)
      com.example.model.AttendanceRecord(
        id = "r_sun",
        userId = "u1",
        userEmail = "tec@gmail.com",
        projectId = "p1",
        dateKey = "2026-12-06",
        monthKey = "2026-12",
        entryTime = "09:00",
        exitTime = "12:00",
      ),
      // Mon 2026-12-07 holiday: 08:00-16:00 -> 8h @ 100%
      com.example.model.AttendanceRecord(
        id = "r_hol",
        userId = "u1",
        userEmail = "tec@gmail.com",
        projectId = "p1",
        dateKey = "2026-12-07",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "16:00",
        holiday = true,
      ),
    )

    val summary = com.example.model.computeMonthlyAttendanceSummary(
      records = records,
      monthKey = "2026-12",
      filterUserEmail = "tec@gmail.com",
      overtimePolicy = policy,
    )
    assertEquals(15 * 60, summary.normalMinutes) // 10h Thu (gross within 08:00-18:00) + 5h Fri
    assertEquals(90 + 120 + 240 + 180, summary.overtime50Minutes)
    assertEquals(8 * 60, summary.overtime100Minutes) // 8h holiday only
  }

  @Test
  fun collaboratorRoles_useAdministrativoTecnicoBodegueroAndInvitadoLabels() {
    assertEquals("Administrativo · Creador", com.example.model.CollaboratorRole.OWNER.label)
    assertEquals("Administrativo", com.example.model.CollaboratorRole.ADMIN.label)
    assertEquals("Supervisor", com.example.model.CollaboratorRole.SUPERVISOR.label)
    assertEquals("Técnico", com.example.model.CollaboratorRole.EDITOR.label)
    assertEquals("Bodeguero", com.example.model.CollaboratorRole.BODEGUERO.label)
    assertEquals("Invitado", com.example.model.CollaboratorRole.VIEWER.label)
    assertEquals(true, com.example.model.CollaboratorRole.BODEGUERO.canEditContent)
    assertEquals(true, com.example.model.CollaboratorRole.BODEGUERO.isBodegueroRole)
  }

  @Test
  fun resolveProfileDisplayName_andExcelExporter_usesWorkerProfileNameForRegistradoPor() {
    val adminProfile = com.example.model.WorkerProfile(
      id = "wp_admin",
      email = "admin.jefe@gmail.com",
      displayName = "Carlos Mendoza",
      role = com.example.model.CollaboratorRole.ADMIN.name,
    )
    val techProfile = com.example.model.WorkerProfile(
      id = "wp_tech",
      email = "pedro@gmail.com",
      displayName = "Pedro Soto",
      role = com.example.model.CollaboratorRole.EDITOR.name,
    )

    assertEquals(
      "Carlos Mendoza",
      com.example.model.resolveProfileDisplayName(
        email = "admin.jefe@gmail.com",
        fallbackName = "admin.jefe@gmail.com",
        workerProfiles = listOf(adminProfile, techProfile),
      ),
    )

    val record = com.example.model.AttendanceRecord(
      id = "r1",
      userId = "uPedro",
      userEmail = "pedro@gmail.com",
      userName = "",
      markedByEmail = "admin.jefe@gmail.com",
      markedByName = "",
      projectId = "p1",
      projectName = "Parque Chiloé",
      workType = com.example.model.AttendanceWorkType.BODEGA.name,
      dateKey = "2026-12-03",
      displayDate = "03/12/2026",
      monthKey = "2026-12",
      entryTime = "08:00",
      exitTime = "18:00",
    )

    val xlsxBytes = com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
      records = listOf(record),
      defaultPolicy = com.example.model.OvertimePolicy.defaultSchedulePolicy(),
      workerProfiles = listOf(adminProfile, techProfile),
      asOfDateKey = "2026-12-03",
    )
    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    val decXml = entries["xl/worksheets/sheet1.xml"] ?: ""
    assertEquals(true, decXml.contains("Carlos Mendoza"))
    assertEquals(true, decXml.contains("Pedro Soto"))
    assertEquals(false, decXml.contains("admin.jefe@gmail.com"))

    val stats = com.example.model.computeUserMonthlyProfileStats(
      allRecords = listOf(record),
      monthKey = "2026-12",
      targetUserId = "uPedro",
      targetUserEmail = "pedro@gmail.com",
      targetDisplayName = "Pedro Soto",
      defaultPolicy = com.example.model.OvertimePolicy.defaultSchedulePolicy(),
      asOfDateKey = "2026-12-03",
    )
    assertEquals(0, stats.projectMinutes)
    assertEquals(10 * 60, stats.bodegaMinutes)
  }

  @Test
  fun fixedCodesLunchDeductionAndStandbyModality_computeCorrectHoursAndExcelColumns() {
    assertEquals("001", com.example.model.AttendanceWorkType.CASA.fixedCode)
    assertEquals("002", com.example.model.AttendanceWorkType.BODEGA.fixedCode)
    assertEquals("003", com.example.model.AttendanceWorkType.VIAJE.fixedCode)
    assertEquals("004", com.example.model.AttendanceWorkType.CURSO.fixedCode)
    assertEquals("006", com.example.model.AttendanceWorkType.CONGRESO.fixedCode)
    assertEquals(
      listOf(
        com.example.model.AttendanceWorkType.BODEGA,
        com.example.model.AttendanceWorkType.VIAJE,
        com.example.model.AttendanceWorkType.CURSO,
        com.example.model.AttendanceWorkType.CONGRESO,
      ),
      com.example.model.AttendanceWorkType.todaySelectableFixedTypes,
    )

    val policy = com.example.model.OvertimePolicy.defaultSchedulePolicy()
    val records = listOf(
      // Tue 2026-12-01: Viaje 003, 08:00-18:00 with 1h lunch at 13:00 -> 9h normal
      com.example.model.AttendanceRecord(
        id = "r_viaje",
        userId = "u1",
        userEmail = "tec@gmail.com",
        userName = "Pedro",
        projectId = "p1",
        projectName = "Viaje",
        projectCode = "003",
        workType = com.example.model.AttendanceWorkType.VIAJE.name,
        modality = com.example.model.AttendanceModality.NORMAL.name,
        dateKey = "2026-12-01", // Tue
        displayDate = "01/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        lunchTime = "13:00",
        exitTime = "18:00",
      ),
      // Wed 2026-12-02: En proyecto PRJ-01, 09:00-17:00 with 1h lunch at 12:30, STANDBY -> 7h Standby
      com.example.model.AttendanceRecord(
        id = "r_proj_sb",
        userId = "u1",
        userEmail = "tec@gmail.com",
        userName = "Pedro",
        projectId = "p1",
        projectName = "Parque Norte",
        projectCode = "PRJ-01",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        modality = com.example.model.AttendanceModality.STANDBY.name,
        dateKey = "2026-12-02", // Wed
        displayDate = "02/12/2026",
        monthKey = "2026-12",
        entryTime = "09:00",
        lunchTime = "12:30",
        exitTime = "17:00",
      ),
      // Thu 2026-12-03: Congreso 006 with legacy STANDBY string -> clamped to NORMAL (Standby only allowed on PROYECTO!)
      com.example.model.AttendanceRecord(
        id = "r_congreso_clamped",
        userId = "u1",
        userEmail = "tec@gmail.com",
        userName = "Pedro",
        projectId = "p1",
        projectName = "Congreso",
        projectCode = "006",
        workType = com.example.model.AttendanceWorkType.CONGRESO.name,
        modality = com.example.model.AttendanceModality.STANDBY.name,
        dateKey = "2026-12-03", // Thu
        displayDate = "03/12/2026",
        monthKey = "2026-12",
        entryTime = "09:00",
        lunchTime = "12:30",
        exitTime = "16:00", // 6h Normal (NOT Standby)
      ),
    )

    assertEquals(10 * 60, records[0].durationMinutes)
    assertEquals(8 * 60, records[1].durationMinutes)
    assertEquals(com.example.model.AttendanceModality.STANDBY, records[1].resolvedModality)
    assertEquals(com.example.model.AttendanceModality.NORMAL, records[2].resolvedModality)

    val summary = com.example.model.computeMonthlyAttendanceSummary(
      records = records,
      monthKey = "2026-12",
      filterUserEmail = "tec@gmail.com",
      overtimePolicy = policy,
    )
    assertEquals(17 * 60, summary.normalMinutes) // 10h Viaje + 7h Congreso (clamped, colación no resta)
    assertEquals(0, summary.overtime50Minutes)
    assertEquals(0, summary.overtime100Minutes)
    assertEquals(8 * 60, summary.standbyMinutes)
    assertEquals(25 * 60, summary.totalMinutes)

    val xlsxBytes = com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
      records = records,
      defaultPolicy = policy,
      asOfDateKey = "2026-12-03",
    )
    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    val decXml = entries["xl/worksheets/sheet1.xml"] ?: ""
    assertEquals(true, decXml.contains("003"))
    assertEquals(true, decXml.contains("Viaje"))
    assertEquals(true, decXml.contains("13:00 - 14:00 (1h)"))
    assertEquals(true, decXml.contains("006"))
    assertEquals(true, decXml.contains("Congreso"))
    assertEquals(true, decXml.contains("PRJ-01"))
    assertEquals(true, decXml.contains("Parque Norte"))
    assertEquals(true, decXml.contains("12:30 - 13:30 (1h)"))
    assertEquals(true, decXml.contains("Standby"))
    assertEquals(true, decXml.contains("Días Standby"))
    assertEquals(true, decXml.contains("Días trabajados"))
    assertEquals(false, decXml.contains(">8.00<"))
    assertEquals(false, decXml.contains(">17.00<"))
    assertEquals(false, decXml.contains("Horas totales (h)"))
  }

  @Test
  fun supervisorRoleAdminTiersAndRoleRotation_enforceAccessAndCapabilities() {
    val project = com.example.model.Project(
      id = "p1",
      ownerId = "ownerUid",
      ownerEmail = "platinum@gmail.com",
      memberEmails = listOf(
        "platinum@gmail.com",
        "corp@gmail.com",
        "normal@gmail.com",
        "sup@gmail.com",
        "tec@gmail.com",
        "bod@gmail.com",
        "inv@gmail.com",
      ),
      editorEmails = listOf(
        "platinum@gmail.com",
        "corp@gmail.com",
        "normal@gmail.com",
        "sup@gmail.com",
        "tec@gmail.com",
        "bod@gmail.com",
      ),
      bodegueroEmails = listOf("bod@gmail.com"),
      supervisorEmails = listOf("sup@gmail.com"),
      adminEmails = listOf("platinum@gmail.com", "corp@gmail.com", "normal@gmail.com"),
      adminTiers = mapOf(
        "platinum@gmail.com" to com.example.model.AdminTier.PLATINUM.name,
        "corp@gmail.com" to com.example.model.AdminTier.CORPORATE.name,
        "normal@gmail.com" to com.example.model.AdminTier.NORMAL.name,
      ),
    )

    assertEquals(com.example.model.CollaboratorRole.SUPERVISOR, project.roleFor("sup@gmail.com", "supUid"))
    assertEquals(com.example.model.CollaboratorRole.BODEGUERO, project.roleFor("bod@gmail.com", "bodUid"))
    assertEquals(true, project.isBodeguero("bod@gmail.com"))
    assertEquals(true, project.canEdit("bod@gmail.com", "bodUid"))
    assertEquals(false, project.canDelete("bod@gmail.com", "bodUid"))
    assertEquals(true, project.isSupervisor("sup@gmail.com"))
    assertEquals(false, project.isAdmin("sup@gmail.com", "supUid"))
    assertEquals(true, project.canEdit("sup@gmail.com", "supUid"))
    assertEquals(false, project.canDelete("sup@gmail.com", "supUid"))
    assertEquals("Supervisor", com.example.model.CollaboratorRole.SUPERVISOR.label)

    assertEquals(com.example.model.AdminTier.PLATINUM, project.adminTierForEmail("platinum@gmail.com"))
    assertEquals(com.example.model.AdminTier.CORPORATE, project.adminTierForEmail("corp@gmail.com"))
    assertEquals(com.example.model.AdminTier.NORMAL, project.adminTierForEmail("normal@gmail.com"))
    assertEquals(null, project.adminTierForEmail("sup@gmail.com"))

    // Platinum can rotate and see Projects unless previewing Corporate
    val platinumReal = com.example.model.EffectiveUserCapabilities(
      isRealPlatinum = true,
      realAdminTier = com.example.model.AdminTier.PLATINUM,
      activePreview = null,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      isAnySupervisorEffective = false,
      effectiveAdminTier = com.example.model.AdminTier.PLATINUM,
    )
    assertEquals(true, platinumReal.canRotateRoles)
    assertEquals(true, platinumReal.canSeeProjectsTab)
    assertEquals(true, platinumReal.canApproveAllAttendanceRequests)
    assertEquals(true, platinumReal.canApproveSupervisorInbox)

    // Corporate hides Projects tab, cannot rotate, and does NOT approve/reject any inbox requests
    val corporateCap = com.example.model.EffectiveUserCapabilities(
      isRealPlatinum = false,
      realAdminTier = com.example.model.AdminTier.CORPORATE,
      activePreview = null,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      isAnySupervisorEffective = false,
      effectiveAdminTier = com.example.model.AdminTier.CORPORATE,
    )
    assertEquals(false, corporateCap.canRotateRoles)
    assertEquals(false, corporateCap.canSeeProjectsTab)
    assertEquals(false, corporateCap.canApproveAllAttendanceRequests)
    assertEquals(false, corporateCap.canApproveSupervisorInbox)

    // Normal Admin sees Projects tab, cannot rotate, and approves all inbox items
    val normalCap = com.example.model.EffectiveUserCapabilities(
      isRealPlatinum = false,
      realAdminTier = com.example.model.AdminTier.NORMAL,
      activePreview = null,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      isAnySupervisorEffective = false,
      effectiveAdminTier = com.example.model.AdminTier.NORMAL,
    )
    assertEquals(false, normalCap.canRotateRoles)
    assertEquals(true, normalCap.canSeeProjectsTab)
    assertEquals(true, normalCap.canApproveAllAttendanceRequests)

    // Only Administrativo Gold and Platinum can approve attendance requests (not Supervisor)
    val supervisorCap = com.example.model.EffectiveUserCapabilities(
      isRealPlatinum = false,
      realAdminTier = null,
      activePreview = null,
      isAnyAdminReal = false,
      isAnyAdminEffective = false,
      isAnySupervisorEffective = true,
      effectiveAdminTier = null,
    )
    assertEquals(false, supervisorCap.canApproveSupervisorInbox)
    assertEquals(false, supervisorCap.canApproveAllAttendanceRequests)
    assertEquals(
      com.example.model.RolePreviewOption.ADMIN_CORPORATE,
      com.example.model.RolePreviewOption.ADMIN_PLATINUM.next(),
    )
    assertEquals(
      com.example.model.RolePreviewOption.BODEGUERO,
      com.example.model.RolePreviewOption.EDITOR.next(),
    )
  }

  @Test
  fun approvalRequestTypes_distinguishSupervisorVsAdminOnlyResolution() {
    assertEquals(true, com.example.model.ApprovalRequestType.ENTRY.requiresAdminOnly)
    assertEquals(true, com.example.model.ApprovalRequestType.MANUAL_ENTRY.requiresAdminOnly)
    assertEquals(true, com.example.model.ApprovalRequestType.PAST_DATE.requiresAdminOnly)
    assertEquals(true, com.example.model.ApprovalRequestType.EDIT_ATTENDANCE.requiresAdminOnly)
    assertEquals(true, com.example.model.ApprovalRequestType.DELETE_ATTENDANCE.requiresAdminOnly)

    val viajeReq = com.example.model.AttendanceApprovalRequest(
      id = "req_1",
      projectId = "p1",
      requestType = com.example.model.ApprovalRequestType.PAST_DATE.name,
      status = com.example.model.ApprovalStatus.PENDING.name,
      workType = com.example.model.AttendanceWorkType.VIAJE.name,
      modality = com.example.model.AttendanceModality.STANDBY.name,
      requesterRole = com.example.model.CollaboratorRole.BODEGUERO.name,
    )
    assertEquals(com.example.model.ApprovalRequestType.PAST_DATE, viajeReq.resolvedType)
    assertEquals(com.example.model.ApprovalStatus.PENDING, viajeReq.resolvedStatus)
    assertEquals(true, viajeReq.isPending)
    assertEquals(com.example.model.AttendanceWorkType.VIAJE, viajeReq.resolvedWorkType)
    assertEquals(com.example.model.AttendanceModality.NORMAL, viajeReq.resolvedModality)
    assertEquals(com.example.model.CollaboratorRole.BODEGUERO, viajeReq.resolvedRequesterRole)

    val projectReq = viajeReq.copy(
      workType = com.example.model.AttendanceWorkType.PROYECTO.name,
      modality = com.example.model.AttendanceModality.STANDBY.name,
    )
    assertEquals(com.example.model.AttendanceModality.STANDBY, projectReq.resolvedModality)
  }

  @Test
  fun supervisorApprovalAuditSheet_exportsApprovedAndRejectedSupervisorResolutions() {
    val supProject = com.example.model.Project(
      id = "p1",
      name = "Parque Norte",
      code = "PRJ-01",
      supervisorEmails = listOf("sup@gmail.com"),
    )
    val supProfile = com.example.model.WorkerProfile(
      id = "wp_sup",
      email = "sup@gmail.com",
      displayName = "Marcos Supervisor",
    )
    val adminProfile = com.example.model.WorkerProfile(
      id = "wp_adm",
      email = "adm@gmail.com",
      displayName = "Elena Admin",
    )
    val approvals = listOf(
      com.example.model.AttendanceApprovalRequest(
        id = "app_sup",
        projectId = "p1",
        projectName = "Parque Norte",
        projectCode = "PRJ-01",
        requestType = com.example.model.ApprovalRequestType.PAST_DATE.name,
        status = com.example.model.ApprovalStatus.APPROVED.name,
        requesterEmail = "tec@gmail.com",
        requesterName = "Pedro Técnico",
        requesterRole = com.example.model.CollaboratorRole.EDITOR.name,
        targetUserEmail = "tec@gmail.com",
        targetUserName = "Pedro Técnico",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        modality = com.example.model.AttendanceModality.STANDBY.name,
        dateKey = "2026-12-03",
        displayDate = "03/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "17:00",
        note = "Llegada con respaldo",
        resolvedByEmail = "sup@gmail.com",
        resolvedByName = "Marcos Supervisor",
        resolvedByRole = com.example.model.CollaboratorRole.SUPERVISOR.name,
        requestedAtMillis = 1796300000000L,
        resolvedAtMillis = 1796303600000L,
      ),
      com.example.model.AttendanceApprovalRequest(
        id = "rej_sup_legacy",
        projectId = "p1",
        projectName = "Parque Norte",
        projectCode = "PRJ-01",
        requestType = com.example.model.ApprovalRequestType.MANUAL_ENTRY.name,
        status = com.example.model.ApprovalStatus.REJECTED.name,
        requesterEmail = "bod@gmail.com",
        requesterName = "Luis Bodega",
        requesterRole = com.example.model.CollaboratorRole.BODEGUERO.name,
        targetUserEmail = "bod@gmail.com",
        targetUserName = "Luis Bodega",
        workType = com.example.model.AttendanceWorkType.BODEGA.name,
        modality = com.example.model.AttendanceModality.NORMAL.name,
        dateKey = "2026-12-04",
        displayDate = "04/12/2026",
        monthKey = "2026-12",
        entryTime = "09:30",
        exitTime = "18:00",
        resolvedByEmail = "sup@gmail.com",
        resolvedByName = "Marcos Supervisor",
        resolvedByRole = "", // Legacy fallback via project.isSupervisor
        resolutionNote = "Horario no corresponde a bodega",
        requestedAtMillis = 1796380000000L,
        resolvedAtMillis = 1796383600000L,
      ),
      com.example.model.AttendanceApprovalRequest(
        id = "app_admin",
        projectId = "p1",
        projectName = "Parque Norte",
        requestType = com.example.model.ApprovalRequestType.EDIT_ATTENDANCE.name,
        status = com.example.model.ApprovalStatus.APPROVED.name,
        requesterEmail = "tec@gmail.com",
        requesterName = "Pedro Técnico",
        targetUserEmail = "tec@gmail.com",
        targetUserName = "Pedro Técnico",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        dateKey = "2026-12-02",
        displayDate = "02/12/2026",
        monthKey = "2026-12",
        resolvedByEmail = "adm@gmail.com",
        resolvedByName = "Elena Admin",
        resolvedByRole = com.example.model.CollaboratorRole.ADMIN.name,
        requestedAtMillis = 1796200000000L,
        resolvedAtMillis = 1796203600000L,
      ),
    )

    assertEquals("Supervisor", approvals[0].resolvedByRoleLabel)
    assertEquals("Administrativo", approvals[2].resolvedByRoleLabel)
    assertEquals("app_sup_APPROVED_1796303600000", com.example.model.approvalNotificationKey(approvals[0]))

    val xlsxBytes = com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
      records = emptyList(),
      projects = listOf(supProject),
      workerProfiles = listOf(supProfile, adminProfile),
      approvalRequests = approvals,
      asOfDateKey = "2026-12-04",
    )
    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    val workbookXml = entries["xl/workbook.xml"] ?: ""
    assertEquals(true, workbookXml.contains("Aprobaciones Supervisor"))

    val supSheetXml = entries["xl/worksheets/sheet2.xml"] ?: ""
    assertEquals(true, supSheetXml.contains("Registro de Aprobaciones del Supervisor"))
    assertEquals(true, supSheetXml.contains("Marcos Supervisor"))
    assertEquals(true, supSheetXml.contains("Aprobada"))
    assertEquals(true, supSheetXml.contains("Rechazada"))
    assertEquals(true, supSheetXml.contains("Horario no corresponde a bodega"))
    assertEquals(true, supSheetXml.contains("Pedro Técnico"))
    assertEquals(true, supSheetXml.contains("Luis Bodega"))
    assertEquals(false, supSheetXml.contains("Elena Admin"))
  }

  @Test
  fun goldAdminLabelsPendingAccessLockAndBackupReportContacts_workAsExpected() {
    assertEquals("Administrativo Gold", com.example.model.AdminTier.NORMAL.label)
    assertEquals("Gold", com.example.model.AdminTier.NORMAL.shortLabel)
    assertEquals("Administrativo Gold", com.example.model.RolePreviewOption.ADMIN_NORMAL.label)
    assertEquals("Admin Gold", com.example.model.RolePreviewOption.ADMIN_NORMAL.shortLabel)

    val unassignedCaps = com.example.model.EffectiveUserCapabilities(
      isWorkspaceLoading = false,
      hasWorkspaceAccess = false,
      effectiveAdminTier = null,
    )
    assertEquals(false, unassignedCaps.canSeeProjectsTab)

    val goldCaps = com.example.model.EffectiveUserCapabilities(
      isWorkspaceLoading = false,
      hasWorkspaceAccess = true,
      isRealPlatinum = false,
      realAdminTier = com.example.model.AdminTier.NORMAL,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      effectiveAdminTier = com.example.model.AdminTier.NORMAL,
    )
    assertEquals(true, goldCaps.canSeeProjectsTab)
    assertEquals("Administrativo Gold", goldCaps.statusLabel)

    val entry = com.example.data.ProjectBackupEntry(
      originalProjectId = "p_gold",
      name = "Parque Gold",
      code = "PG-01",
      reportManagerName = "Exequiel",
      reportRecipientEmail = "exequiel@aes.com",
      reportCcEmails = "sup@core-tec.cl",
    )
    val snapMap = com.example.data.BackupCodec.projectEntryToSnapshotProjectMap(entry)
    val (snapRestored, _) = com.example.data.BackupCodec.snapshotDocToProjectEntry("p_gold", snapMap, emptyList())
    assertEquals("Exequiel", snapRestored.reportManagerName)
    assertEquals("exequiel@aes.com", snapRestored.reportRecipientEmail)
    assertEquals("sup@core-tec.cl", snapRestored.reportCcEmails)
  }

  @Test
  fun workerProfileCapabilities_distinguishCorporateFromGoldAndPlatinumWithoutProjects() {
    val corporateCaps = com.example.model.EffectiveUserCapabilities(
      isWorkspaceLoading = false,
      hasWorkspaceAccess = true,
      isRealPlatinum = false,
      realAdminTier = com.example.model.AdminTier.CORPORATE,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      effectiveAdminTier = com.example.model.AdminTier.CORPORATE,
    )
    assertEquals(false, corporateCaps.canSeeProjectsTab)
    assertEquals(false, corporateCaps.canManageWorkerProfiles)
    assertEquals(false, corporateCaps.canApproveAllAttendanceRequests)
    assertEquals("Administrativo Corporativo", corporateCaps.statusLabel)

    val goldCaps = com.example.model.EffectiveUserCapabilities(
      isWorkspaceLoading = false,
      hasWorkspaceAccess = true,
      isRealPlatinum = false,
      realAdminTier = com.example.model.AdminTier.NORMAL,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      effectiveAdminTier = com.example.model.AdminTier.NORMAL,
    )
    assertEquals(true, goldCaps.canSeeProjectsTab)
    assertEquals(true, goldCaps.canManageWorkerProfiles)
    assertEquals(true, goldCaps.canApproveAllAttendanceRequests)
  }

  @Test
  fun normalizeTaskStagesForSave_autoAssignsCompletionDateAndRespectsHasPendingWritesDefault() {
    val normalized = com.example.model.normalizeTaskStagesForSave(
      stages = listOf(
        com.example.model.TaskStage(stageId = "s1", name = "Inspección y lijado", completed = true, completedDate = ""),
        com.example.model.TaskStage(stageId = "s2", name = "Pala A", completed = true, completedDate = "01/12/2026"),
        com.example.model.TaskStage(stageId = "s3", name = "Hub", completed = false, completedDate = "02/12/2026"),
      ),
      defaultDate = "05/12/2026",
    )

    assertEquals("05/12/2026", normalized[0].completedDate)
    assertEquals("01/12/2026", normalized[1].completedDate)
    assertEquals("", normalized[2].completedDate)

    val rec = com.example.model.AttendanceRecord()
    val req = com.example.model.AttendanceApprovalRequest()
    val task = com.example.model.ProjectTask()
    assertEquals(false, rec.hasPendingWrites)
    assertEquals(false, req.hasPendingWrites)
    assertEquals(false, task.hasPendingWrites)
  }

  @Test
  fun filterMyAndMarkedAttendanceRecords_includesOwnAndMarkedForCrewExcludesOthers() {
    val recs = listOf(
      com.example.model.AttendanceRecord(
        id = "r_other",
        userId = "u_other",
        userEmail = "otro@acme.com",
        userName = "Otro Técnico",
        markedByEmail = "jefe@acme.com",
        projectId = "p1",
        dateKey = "2026-12-05",
        monthKey = "2026-12",
        entryTime = "08:00",
      ),
      com.example.model.AttendanceRecord(
        id = "r_crew_marked_by_me",
        userId = "",
        userEmail = "colega@acme.com",
        userName = "Colega Marcado",
        markedByEmail = "yo@acme.com",
        projectId = "p1",
        dateKey = "2026-12-05",
        monthKey = "2026-12",
        entryTime = "08:00",
      ),
      com.example.model.AttendanceRecord(
        id = "r_own",
        userId = "u_yo",
        userEmail = "yo@acme.com",
        userName = "Yo Mismo",
        markedByEmail = "sup@acme.com",
        projectId = "p1",
        dateKey = "2026-12-05",
        monthKey = "2026-12",
        entryTime = "08:00",
      ),
      com.example.model.AttendanceRecord(
        id = "r_prev_month",
        userId = "u_yo",
        userEmail = "yo@acme.com",
        markedByEmail = "yo@acme.com",
        projectId = "p1",
        dateKey = "2026-11-30",
        monthKey = "2026-11",
        entryTime = "08:00",
      ),
    )

    val filtered = com.example.model.filterMyAndMarkedAttendanceRecords(
      records = recs,
      monthKey = "2026-12",
      currentUserId = "u_yo",
      currentUserEmail = "yo@acme.com",
    )

    assertEquals(listOf("r_own", "r_crew_marked_by_me"), filtered.map { it.id })
  }

  @Test
  fun buildAttendanceMemberDetailGroups_groupsByProjectExcludingGuestsAndSeparatesCorporateAndBodeguero() {
    val proj1 = com.example.model.Project(
      id = "p1",
      name = "Parque Norte",
      code = "101",
      ownerEmail = "platinum@acme.com",
      adminEmails = listOf("platinum@acme.com", "gold@acme.com", "corp@acme.com"),
      adminTiers = mapOf(
        "platinum@acme.com" to com.example.model.AdminTier.PLATINUM.name,
        "gold@acme.com" to com.example.model.AdminTier.NORMAL.name,
        "corp@acme.com" to com.example.model.AdminTier.CORPORATE.name,
      ),
      supervisorEmails = listOf("sup@acme.com"),
      bodegueroEmails = listOf("bod@acme.com"),
      editorEmails = listOf("tec1@acme.com", "asdrbal1130@gmail.com"),
      memberEmails = listOf("platinum@acme.com", "gold@acme.com", "corp@acme.com", "sup@acme.com", "bod@acme.com", "tec1@acme.com", "asdrbal1130@gmail.com", "guest@acme.com"),
      memberProfiles = listOf(
        com.example.model.MemberProfile(email = "asdrbal1130@gmail.com", displayName = "Christopher Solano"),
      ),
    )
    val proj2 = com.example.model.Project(
      id = "p2",
      name = "Parque Sur",
      code = "102",
      ownerEmail = "platinum@acme.com",
      adminEmails = listOf("platinum@acme.com"),
      editorEmails = listOf("tec1@acme.com"),
      memberEmails = listOf("platinum@acme.com", "tec1@acme.com"),
    )
    val profiles = listOf(
      com.example.model.WorkerProfile(email = "platinum@acme.com", displayName = "Ana Platinum", role = com.example.model.CollaboratorRole.ADMIN.name, adminTier = com.example.model.AdminTier.PLATINUM.name),
      com.example.model.WorkerProfile(email = "gold@acme.com", displayName = "Carlos Gold", role = com.example.model.CollaboratorRole.ADMIN.name, adminTier = com.example.model.AdminTier.NORMAL.name),
      com.example.model.WorkerProfile(email = "sup@acme.com", displayName = "Marco Sup", role = com.example.model.CollaboratorRole.SUPERVISOR.name),
      com.example.model.WorkerProfile(email = "tec1@acme.com", displayName = "Pedro Tec", role = com.example.model.CollaboratorRole.EDITOR.name),
      com.example.model.WorkerProfile(email = "corp@acme.com", displayName = "Sofia Corp", role = com.example.model.CollaboratorRole.ADMIN.name, adminTier = com.example.model.AdminTier.CORPORATE.name),
      com.example.model.WorkerProfile(email = "bod@acme.com", displayName = "Luis Bodega", role = com.example.model.CollaboratorRole.BODEGUERO.name),
      com.example.model.WorkerProfile(email = "guest@acme.com", displayName = "Invitado Externo", role = com.example.model.CollaboratorRole.VIEWER.name),
    )
    val records = listOf(
      com.example.model.AttendanceRecord(
        id = "rec_tec1",
        userEmail = "tec1@acme.com",
        userName = "Pedro Tec",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-12-03",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "18:00",
      ),
      com.example.model.AttendanceRecord(
        id = "rec_orphan",
        userEmail = "orphan@acme.com",
        userName = "Sin Ficha",
        projectId = "p1",
        projectName = "Parque Norte",
        dateKey = "2026-12-03",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "18:00",
      ),
    )
    val summary = com.example.model.computeMonthlyAttendanceSummary(
      records = records,
      monthKey = "2026-12",
    )

    val groups = com.example.model.buildAttendanceMemberDetailGroups(
      activeProjects = listOf(proj1, proj2),
      workerProfiles = profiles,
      teamSummary = summary,
      monthKey = "2026-12",
      asOfDateKey = "2026-12-05",
    )

    assertEquals(4, groups.size)
    assertEquals(com.example.model.AttendanceDetailGroupKind.PROJECT, groups[0].kind)
    assertEquals(listOf("platinum@acme.com", "gold@acme.com", "sup@acme.com", "tec1@acme.com").sorted(), groups[0].members.map { it.email }.sorted())
    assertEquals(
      false,
      groups.flatMap { it.members }.any {
        it.email == "guest@acme.com" || it.email == "asdrbal1130@gmail.com" || it.email == "orphan@acme.com"
      },
    )

    assertEquals(com.example.model.AttendanceDetailGroupKind.PROJECT, groups[1].kind)
    assertEquals(listOf("platinum@acme.com", "tec1@acme.com").sorted(), groups[1].members.map { it.email }.sorted())

    assertEquals(com.example.model.AttendanceDetailGroupKind.CORPORATE, groups[2].kind)
    assertEquals(listOf("corp@acme.com"), groups[2].members.map { it.email })

    assertEquals(com.example.model.AttendanceDetailGroupKind.BODEGUERO, groups[3].kind)
    assertEquals(listOf("bod@acme.com"), groups[3].members.map { it.email })
  }

  @Test
  fun requirement10_userCodeExcelColumn42hColacionAndSoloRestrictedAttendance_workAsExpected() {
    // 1. Gross hours (colación informational only): 08:00-18:00 (4d) + 08:00-13:00 (1d) = 45h
    assertEquals(600, com.example.model.netMinutesFromGrossSpan(600))
    assertEquals(420, com.example.model.netMinutesFromGrossSpan(420))
    assertEquals(300, com.example.model.netMinutesFromGrossSpan(300))

    val policy42 = com.example.model.OvertimePolicy.defaultSchedulePolicy()
    assertEquals(45 * 60, policy42.configuredWeeklyScheduleMinutes)
    assertEquals("Horario: L-J 08:00–18:00 · V 08:00–13:00", policy42.summaryScheduleLabel())

    // 2. OFICINA fixed code & selectable types exclude CASA for all users
    assertEquals("005", com.example.model.AttendanceWorkType.OFICINA.fixedCode)
    assertEquals(false, com.example.model.AttendanceWorkType.todaySelectableFixedTypes.contains(com.example.model.AttendanceWorkType.CASA))
    assertEquals(false, com.example.model.AttendanceWorkType.pastSelectableTypes.contains(com.example.model.AttendanceWorkType.CASA))
    assertEquals(
      listOf(
        com.example.model.AttendanceWorkType.OFICINA,
        com.example.model.AttendanceWorkType.VIAJE,
        com.example.model.AttendanceWorkType.CURSO,
        com.example.model.AttendanceWorkType.CONGRESO,
      ),
      com.example.model.AttendanceWorkType.selectableTypesFor(isCorporateSolo = true, isBodegueroSolo = false),
    )
    assertEquals(
      listOf(
        com.example.model.AttendanceWorkType.BODEGA,
        com.example.model.AttendanceWorkType.VIAJE,
        com.example.model.AttendanceWorkType.CURSO,
        com.example.model.AttendanceWorkType.CONGRESO,
      ),
      com.example.model.AttendanceWorkType.selectableTypesFor(isCorporateSolo = false, isBodegueroSolo = true),
    )

    // 3. Solo flags for Corporativo and pure Bodeguero
    val corpCaps = com.example.model.EffectiveUserCapabilities(effectiveAdminTier = com.example.model.AdminTier.CORPORATE)
    assertEquals(true, corpCaps.isCorporateSolo)
    assertEquals(false, corpCaps.isBodegueroSolo)
    assertEquals(true, corpCaps.isSoloRestrictedAttendance)

    val bodCaps = com.example.model.EffectiveUserCapabilities(isBodegueroEffective = true)
    assertEquals(false, bodCaps.isCorporateSolo)
    assertEquals(true, bodCaps.isBodegueroSolo)
    assertEquals(true, bodCaps.isSoloRestrictedAttendance)

    // 4. Standalone attendance routing & Excel Código Usuario column
    val oficinaRec = com.example.model.AttendanceRecord(
      id = "r_of",
      userId = "u_of",
      userEmail = "sofia@acme.com",
      userName = "Sofia Corp",
      projectId = com.example.model.STANDALONE_OFICINA_PROJECT_ID,
      projectName = "Oficina",
      projectCode = "005",
      workType = com.example.model.AttendanceWorkType.OFICINA.name,
      modality = com.example.model.AttendanceModality.STANDBY.name, // Clamped to NORMAL
      dateKey = "2026-12-03",
      displayDate = "03/12/2026",
      monthKey = "2026-12",
      entryTime = "08:00",
      exitTime = "18:00",
    )
    assertEquals(com.example.model.AttendanceModality.NORMAL, oficinaRec.resolvedModality)
    assertEquals(com.example.model.STANDALONE_OFICINA_PROJECT_ID, com.example.model.policyProjectKeyForRecord(oficinaRec))

    val sofiaProfile = com.example.model.WorkerProfile(
      id = "wp_sofia",
      email = "sofia@acme.com",
      displayName = "Sofia Corp",
      userCode = "WTG-108",
      role = com.example.model.CollaboratorRole.ADMIN.name,
      adminTier = com.example.model.AdminTier.CORPORATE.name,
    )
    val xlsxBytes = com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
      records = listOf(oficinaRec),
      defaultPolicy = policy42,
      workerProfiles = listOf(sofiaProfile),
      asOfDateKey = "2026-12-03",
    )
    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    val decXml = entries["xl/worksheets/sheet1.xml"] ?: ""
    val headerIdxCode = decXml.indexOf("Código Usuario")
    val headerIdxTech = decXml.indexOf("Técnico")
    assertEquals(true, headerIdxCode in 0 until headerIdxTech)
    assertEquals(true, decXml.contains("WTG-108"))
    assertEquals(true, decXml.contains("005"))
    assertEquals(true, decXml.contains("Oficina"))

    val sofiaSheetXml = entries["xl/worksheets/sheet2.xml"] ?: ""
    assertEquals(true, sofiaSheetXml.contains("Cód. WTG-108"))
  }

  @Test
  fun resolveConciseCargoLabel_mapsPlatinumAndGoldToAdministrativoAndPreservesOtherRoles() {
    val project = com.example.model.Project(
      id = "p1",
      name = "Parque",
      ownerEmail = "plat@acme.com",
      adminEmails = listOf("plat@acme.com", "gold@acme.com", "corp@acme.com"),
      adminTiers = mapOf(
        "plat@acme.com" to com.example.model.AdminTier.PLATINUM.name,
        "gold@acme.com" to com.example.model.AdminTier.NORMAL.name,
        "corp@acme.com" to com.example.model.AdminTier.CORPORATE.name,
      ),
    )
    assertEquals(
      "Administrativo",
      com.example.model.resolveConciseCargoLabel("plat@acme.com", listOf(project to com.example.model.CollaboratorRole.OWNER)),
    )
    assertEquals(
      "Administrativo",
      com.example.model.resolveConciseCargoLabel("gold@acme.com", listOf(project to com.example.model.CollaboratorRole.ADMIN)),
    )
    assertEquals(
      "Corporativo",
      com.example.model.resolveConciseCargoLabel("corp@acme.com", listOf(project to com.example.model.CollaboratorRole.ADMIN)),
    )
    assertEquals(
      "Supervisor",
      com.example.model.resolveConciseCargoLabel("sup@acme.com", listOf(project to com.example.model.CollaboratorRole.SUPERVISOR)),
    )
    assertEquals(
      "Técnico",
      com.example.model.resolveConciseCargoLabel("tec@acme.com", listOf(project to com.example.model.CollaboratorRole.EDITOR)),
    )
    assertEquals(
      "Bodeguero",
      com.example.model.resolveConciseCargoLabel("bod@acme.com", listOf(project to com.example.model.CollaboratorRole.BODEGUERO)),
    )
    assertEquals(
      "Invitado",
      com.example.model.resolveConciseCargoLabel("guest@acme.com", listOf(project to com.example.model.CollaboratorRole.VIEWER)),
    )
  }

  @Test
  fun workspaceCodeCatalog_resolvesOverridesAndCustomActivitiesAndPlatinumOnlyCapability() {
    val catalog = com.example.model.WorkspaceCodeCatalog(
      activityCodes = mapOf(
        "OFICINA" to com.example.model.ActivityCodeOverride(code = "OFC-99", label = "Oficina Central"),
        "VIAJE" to com.example.model.ActivityCodeOverride(code = "TRV-10", label = "Traslado Aéreo"),
      ),
      customActivities = listOf(
        com.example.model.CustomAttendanceActivity(id = "act_feriado", code = "FER-01", label = "Feriado Legal"),
      ),
    )

    assertEquals("OFC-99", catalog.codeFor(com.example.model.AttendanceWorkType.OFICINA))
    assertEquals("Oficina Central", catalog.labelFor(com.example.model.AttendanceWorkType.OFICINA))
    assertEquals("OFC-99 · Oficina Central", catalog.pillLabelFor(com.example.model.AttendanceWorkType.OFICINA))
    assertEquals("FER-01", catalog.codeFor(com.example.model.AttendanceWorkType.CUSTOM, "act_feriado"))
    assertEquals("Feriado Legal", catalog.labelFor(com.example.model.AttendanceWorkType.CUSTOM, "act_feriado"))
    assertEquals("FER-01 · Feriado Legal", catalog.pillLabelFor(com.example.model.AttendanceWorkType.CUSTOM, "act_feriado"))

    val standalone = com.example.model.createStandaloneAttendanceProject(
      isCorporate = true,
      ownerId = "u_corp",
      ownerEmail = "corp@acme.com",
      codeCatalog = catalog,
    )
    assertEquals("OFC-99", standalone.code)
    assertEquals("Oficina Central", standalone.name)

    val customRec = com.example.model.AttendanceRecord(
      id = "r_custom",
      projectId = com.example.model.STANDALONE_OFICINA_PROJECT_ID,
      projectName = "Feriado Legal",
      projectCode = "FER-01",
      userEmail = "ana@acme.com",
      userName = "Ana",
      workType = com.example.model.AttendanceWorkType.CUSTOM.name,
      customActivityId = "act_feriado",
      modality = com.example.model.AttendanceModality.NORMAL.name,
      dateKey = "2026-12-05",
      displayDate = "05/12/2026",
      monthKey = "2026-12",
      entryTime = "08:00",
      exitTime = "18:00",
    )
    val officeRec = com.example.model.AttendanceRecord(
      id = "r_ofc",
      projectId = com.example.model.STANDALONE_OFICINA_PROJECT_ID,
      projectName = "Oficina",
      projectCode = "005",
      userEmail = "ana@acme.com",
      userName = "Ana",
      workType = com.example.model.AttendanceWorkType.OFICINA.name,
      modality = com.example.model.AttendanceModality.NORMAL.name,
      dateKey = "2026-12-04",
      displayDate = "04/12/2026",
      monthKey = "2026-12",
      entryTime = "08:00",
      exitTime = "18:00",
    )
    val xlsxBytes = com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
      records = listOf(officeRec, customRec),
      workerProfiles = listOf(com.example.model.WorkerProfile(email = "ana@acme.com", displayName = "Ana", userCode = "TEC-01")),
      codeCatalog = catalog,
      asOfDateKey = "2026-12-05",
    )
    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    val sheetXml = entries["xl/worksheets/sheet1.xml"] ?: ""
    assertEquals(true, sheetXml.contains("OFC-99"))
    assertEquals(true, sheetXml.contains("Oficina Central"))
    assertEquals(true, sheetXml.contains("FER-01"))
    assertEquals(true, sheetXml.contains("Feriado Legal"))

    assertEquals(
      true,
      com.example.model.EffectiveUserCapabilities(
        realAdminTier = com.example.model.AdminTier.PLATINUM,
        effectiveAdminTier = com.example.model.AdminTier.PLATINUM,
      ).isPlatinumEffective,
    )
    assertEquals(
      false,
      com.example.model.EffectiveUserCapabilities(
        realAdminTier = com.example.model.AdminTier.PLATINUM,
        effectiveAdminTier = com.example.model.AdminTier.NORMAL,
        activePreview = com.example.model.RolePreviewOption.ADMIN_NORMAL,
      ).isPlatinumEffective,
    )
    assertEquals(
      false,
      com.example.model.EffectiveUserCapabilities(
        realAdminTier = com.example.model.AdminTier.NORMAL,
        effectiveAdminTier = com.example.model.AdminTier.NORMAL,
      ).isPlatinumEffective,
    )
    assertEquals(
      false,
      com.example.model.EffectiveUserCapabilities(
        realAdminTier = com.example.model.AdminTier.CORPORATE,
        effectiveAdminTier = com.example.model.AdminTier.CORPORATE,
      ).isPlatinumEffective,
    )
    assertEquals(
      false,
      com.example.model.EffectiveUserCapabilities(
        effectiveAdminTier = null,
        isAnySupervisorEffective = true,
      ).isPlatinumEffective,
    )
    assertEquals(
      false,
      com.example.model.EffectiveUserCapabilities(
        effectiveAdminTier = null,
        isBodegueroEffective = true,
      ).isPlatinumEffective,
    )
  }

  @Test
  fun displacedProject_autoFillAndExcelFormatAndDedupAndZeroExclusionAndBackup() {
    val displacedProj = com.example.model.Project(
      id = "p_disp",
      name = "Parque Atacama",
      code = "AT-90",
      displaced = true,
      memberEmails = listOf("carlos@acme.com", "ghost@acme.com"),
    )
    val nonDisplacedProj = com.example.model.Project(
      id = "p_local",
      name = "Parque Local",
      code = "LC-10",
      displaced = false,
      memberEmails = listOf("lucia@acme.com"),
    )

    // Displaced user (dominant PROYECTO is AT-90)
    val carlosOldEmailRec = com.example.model.AttendanceRecord(
      id = "r_c1",
      projectId = "p_disp",
      projectName = "Parque Atacama",
      projectCode = "AT-90",
      userEmail = "carlos.viejo@acme.com",
      userName = "Carlos Perez",
      workType = com.example.model.AttendanceWorkType.PROYECTO.name,
      modality = com.example.model.AttendanceModality.STANDBY.name,
      dateKey = "2026-12-01",
      displayDate = "01/12/2026",
      monthKey = "2026-12",
      entryTime = "09:00",
      exitTime = "18:00",
      lunchTime = "",
    )
    val carlosNewEmailRec = com.example.model.AttendanceRecord(
      id = "r_c2",
      projectId = "p_disp",
      projectName = "Parque Atacama",
      projectCode = "AT-90",
      userEmail = "carlos@acme.com",
      userName = "Carlos Perez",
      workType = com.example.model.AttendanceWorkType.PROYECTO.name,
      modality = com.example.model.AttendanceModality.NORMAL.name,
      dateKey = "2026-12-03",
      displayDate = "03/12/2026",
      monthKey = "2026-12",
      entryTime = "08:30",
      exitTime = "",
      lunchTime = "13:00",
      markedByEmail = "sup@acme.com",
      markedByName = "Supervisor",
      markedAtMillis = 1796295600000L, // 2026-12-03T11:00:00Z
    )
    // Non-displaced user (Lucia) + explicit CASA day
    val luciaRec = com.example.model.AttendanceRecord(
      id = "r_l1",
      projectId = "p_local",
      projectName = "Parque Local",
      projectCode = "LC-10",
      userEmail = "lucia@acme.com",
      userName = "Lucia Gomez",
      workType = com.example.model.AttendanceWorkType.PROYECTO.name,
      modality = com.example.model.AttendanceModality.NORMAL.name,
      dateKey = "2026-12-02",
      displayDate = "02/12/2026",
      monthKey = "2026-12",
      entryTime = "09:00",
      exitTime = "17:00",
    )

    val profiles = listOf(
      com.example.model.WorkerProfile(
        id = "wp_carlos",
        email = "carlos@acme.com",
        displayName = "Carlos Perez",
        userCode = "USR-44",
      ),
      com.example.model.WorkerProfile(
        id = "wp_lucia",
        email = "lucia@acme.com",
        displayName = "Lucia Gomez",
        userCode = "USR-55",
      ),
      com.example.model.WorkerProfile(
        id = "wp_ghost",
        email = "ghost@acme.com",
        displayName = "Fantasma Sin Marca",
        userCode = "USR-99",
      ),
    )

    // 1. Displaced auto-fill helper & stats
    val projMap = listOf(displacedProj, nonDisplacedProj).associateBy { it.id }
    assertEquals(displacedProj, com.example.model.resolveDominantDisplacedProject(listOf(carlosOldEmailRec, carlosNewEmailRec), projMap))
    assertEquals(null, com.example.model.resolveDominantDisplacedProject(listOf(luciaRec), projMap))

    val autoCarlos = com.example.model.buildMonthRecordsWithAutoCasa(
      monthKey = "2026-12",
      userRecordsInMonth = listOf(carlosOldEmailRec, carlosNewEmailRec),
      memberEmailOrKey = "carlos@acme.com",
      memberDisplayName = "Carlos Perez",
      asOfDateKey = "2026-12-03",
      displacedProject = displacedProj,
    )
    assertEquals(3, autoCarlos.size)
    val dec2Carlos = autoCarlos.first { it.dateKey == "2026-12-02" }
    assertEquals(true, dec2Carlos.id.startsWith("auto_"))
    assertEquals(com.example.model.AttendanceWorkType.PROYECTO.name, dec2Carlos.workType)
    assertEquals("AT-90", dec2Carlos.projectCode)
    assertEquals("Parque Atacama", dec2Carlos.projectName)
    assertEquals("", dec2Carlos.entryTime)
    assertEquals("", dec2Carlos.exitTime)

    val statsCarlos = com.example.model.computeUserMonthlyProfileStats(
      allRecords = listOf(carlosOldEmailRec, carlosNewEmailRec),
      monthKey = "2026-12",
      targetUserEmail = "carlos@acme.com",
      targetDisplayName = "Carlos Perez",
      asOfDateKey = "2026-12-03",
      projects = listOf(displacedProj, nonDisplacedProj),
    )
    assertEquals(3, statsCarlos.projectDaysCount) // All 3 cutoff days count as Proyecto; dec 02 contributes 0h
    assertEquals(0, statsCarlos.casaDaysCount)

    // 2. Date & time formatters
    assertEquals("05-12-2026", com.example.model.formatExcelDateDash("05/12/2026", "2026-12-05"))
    assertEquals("9:00", com.example.model.formatExcelTimeNoLeadingZero("09:00"))
    assertEquals("0:00", com.example.model.formatExcelTimeNoLeadingZero(""))
    assertEquals("0:00", com.example.model.formatExcelTimeNoLeadingZero("00:00"))
    assertEquals("18:00", com.example.model.formatExcelTimeNoLeadingZero("18:00"))

    // 3. Excel workbook: dedup renamed Carlos, exclude Ghost (0 marks), '-' dates, 9:00 / 0:00, blank lunch, strict Normal/Standby
    val xlsxBytes = com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
      records = listOf(carlosOldEmailRec, carlosNewEmailRec, luciaRec),
      projects = listOf(displacedProj, nonDisplacedProj),
      workerProfiles = profiles,
      asOfDateKey = "2026-12-03",
    )
    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    val workbookXml = entries["xl/workbook.xml"] ?: ""
    val monthlyXml = entries["xl/worksheets/sheet1.xml"] ?: ""
    val allXml = entries.values.joinToString("\n")

    // Ghost (0 marks) must NOT appear anywhere in workbook
    assertEquals(false, allXml.contains("Fantasma Sin Marca"))
    assertEquals(false, allXml.contains("USR-99"))
    assertEquals(false, allXml.contains("ghost@acme.com"))

    // Renamed Carlos appears ONCE in Resumen Mensual (only 2 Ficha sheets total: Carlos + Lucia) and has USR-44
    assertEquals(2, Regex("""sheet name="Ficha - """).findAll(workbookXml).count())
    assertEquals(true, monthlyXml.contains("USR-44"))
    assertEquals(false, monthlyXml.contains("carlos.viejo@acme.com"))

    // Dates use '-' (never dd/MM/yyyy)
    assertEquals(true, monthlyXml.contains("01-12-2026"))
    assertEquals(true, monthlyXml.contains("02-12-2026"))
    assertEquals(true, monthlyXml.contains("03-12-2026"))
    assertEquals(false, monthlyXml.contains("/12/2026"))

    // Times strip leading zero & always numeric (9:00, 8:30, 0:00)
    assertEquals(true, monthlyXml.contains(">9:00<"))
    assertEquals(true, monthlyXml.contains(">8:30<"))
    assertEquals(true, monthlyXml.contains(">0:00<"))
    assertEquals(false, monthlyXml.contains(">09:00<"))
    assertEquals(false, monthlyXml.contains(">00:00<"))
    // Unmarked lunch column (G) must be blank, never '-' or '—'
    assertEquals(true, Regex("""<c r="G\d+"[^>]*><is><t></t>""").containsMatchIn(monthlyXml))
    assertEquals(false, Regex("""<c r="G\d+"[^>]*><is><t>[—-]</t>""").containsMatchIn(monthlyXml))

    // Modality strictly Normal or Standby (Casa / displaced auto day -> Normal, never "Casa" in Modality)
    assertEquals(true, monthlyXml.contains(">Normal<"))
    assertEquals(true, monthlyXml.contains(">Standby<"))
    assertEquals(false, Regex("""<c r="I\d+"[^>]*><is><t>Casa</t>""").containsMatchIn(monthlyXml))

    // 4. BackupCodec preserves displaced flag across Firestore snapshot map
    val entry = com.example.data.ProjectBackupEntry(
      originalProjectId = "p_disp",
      name = "Parque Atacama",
      code = "AT-90",
      displaced = true,
    )
    val snapMap = com.example.data.BackupCodec.projectEntryToSnapshotProjectMap(entry)
    assertEquals(true, snapMap["displaced"])
    val (fromSnap, _) = com.example.data.BackupCodec.snapshotDocToProjectEntry("p_disp", snapMap, emptyList())
    assertEquals(true, fromSnap.displaced)
  }

  @Test
  fun telegramAttendanceHtmlPredefinedCrewLateCommentAndDailyDispatchTriggerWorkCorrectly() {
    assertEquals(
      "&lt;Ana &amp; Bob&gt;",
      com.example.model.escapeTelegramHtml("<Ana & Bob>"),
    )

    val html = com.example.model.buildAttendanceTelegramHtmlMessage(
      isEntry = true,
      projectName = "Parque <Norte> & Sur",
      displayDate = "06/12/2026",
      timeHhMm = "08:25",
      members = listOf(
        com.example.model.CrewMember(email = "ana@acme.com", displayName = "Ana <Líder>"),
      ),
      projectCode = "PN-01",
      latitude = -33.44889,
      longitude = -70.669265,
      modality = com.example.model.AttendanceModality.NORMAL,
      note = "Tráfico en ruta <km 12>",
      approvedByName = "Luis & Supervisor",
    )
    assertEquals(true, html.startsWith("<b>INGRESO A PARQUE</b>"))
    assertEquals(true, html.contains("Código: PN-01"))
    assertEquals(true, html.contains("Proyecto: Parque &lt;Norte&gt; &amp; Sur"))
    assertEquals(true, html.contains("Comentario: Tráfico en ruta &lt;km 12&gt;"))
    assertEquals(true, html.contains("Autorizado por: Luis &amp; Supervisor"))
    assertEquals(true, html.contains("• Ana &lt;Líder&gt;"))
    assertEquals(true, html.contains("https://maps.google.com/?q=-33.448890,-70.669265"))

    val project = com.example.model.Project(
      id = "p_1",
      name = "Parque Norte",
      memberEmails = listOf("a@acme.com", "b@acme.com"),
      memberProfiles = listOf(com.example.model.MemberProfile(email = "a@acme.com", displayName = "Ana")),
      crewRoster = listOf(com.example.model.CrewMember(email = "c@acme.com", displayName = "Carlos")),
    )
    val workerProfiles = listOf(
      com.example.model.WorkerProfile(email = "b@acme.com", displayName = "Beto Ficha"),
      com.example.model.WorkerProfile(email = "d@acme.com", displayName = "Diego Ficha"),
    )
    val crew = com.example.model.predefinedProjectCrewMembers(
      project = project,
      extraMembers = listOf(com.example.model.CrewMember(email = "d@acme.com", displayName = "Diego Ficha")),
      workerProfiles = workerProfiles,
    )
    assertEquals(listOf("a@acme.com", "b@acme.com", "c@acme.com", "d@acme.com"), crew.map { it.normalizedEmail })
    assertEquals("Beto Ficha", crew.first { it.normalizedEmail == "b@acme.com" }.displayName)

    val policy = com.example.model.OvertimePolicy(monWindow = "08:00-18:00", friWindow = "08:30-13:30")
    assertEquals(480, com.example.model.scheduledStartMinutesForDate(policy, "2026-12-07"))
    assertEquals(510, com.example.model.scheduledStartMinutesForDate(policy, "2026-12-11"))
    assertEquals(false, com.example.model.isAttendanceLateOver10Min("08:10", policy, "2026-12-07"))
    assertEquals(true, com.example.model.isAttendanceLateOver10Min("08:11", policy, "2026-12-07"))
    assertEquals(false, com.example.model.isAttendanceLateOver10Min("08:40", policy, "2026-12-11"))
    assertEquals(true, com.example.model.isAttendanceLateOver10Min("08:41", policy, "2026-12-11"))

    assertEquals(false, com.example.model.shouldTriggerDailyTelegramDispatch(21, "2026-12-06", ""))
    assertEquals(true, com.example.model.shouldTriggerDailyTelegramDispatch(22, "2026-12-06", ""))
    assertEquals(true, com.example.model.shouldTriggerDailyTelegramDispatch(23, "2026-12-06", "2026-12-05"))
    assertEquals(false, com.example.model.shouldTriggerDailyTelegramDispatch(22, "2026-12-06", "2026-12-06"))

    // Placeholders from .env.example (MY_TELEGRAM_*) are treated as unconfigured (never hardcoded!)
    assertEquals(false, com.example.telegram.TelegramBotClient.isConfigured())
  }

  @Test
  fun requirement11_manualTimeFlagCrewDedupAndDateWindowsBoundAutoCasaAndDisplaced() {
    val tgManual = com.example.model.buildAttendanceTelegramHtmlMessage(
      isEntry = true,
      projectName = "Parque Sur",
      displayDate = "06/12/2026",
      timeHhMm = "08:05",
      members = listOf(com.example.model.CrewMember(email = "ana@acme.com", displayName = "Ana")),
      projectCode = "PS-02",
      modality = com.example.model.AttendanceModality.NORMAL,
      isManualTime = true,
    )
    assertEquals(true, tgManual.contains("Registro: Hora manual"))

    val tgAuto = com.example.model.buildAttendanceTelegramHtmlMessage(
      isEntry = true,
      projectName = "Parque Sur",
      displayDate = "06/12/2026",
      timeHhMm = "08:00",
      members = listOf(com.example.model.CrewMember(email = "ana@acme.com", displayName = "Ana")),
      projectCode = "PS-02",
      modality = com.example.model.AttendanceModality.NORMAL,
      isManualTime = false,
    )
    assertEquals(false, tgAuto.contains("Registro: Hora manual"))

    val deduped = com.example.model.deduplicateCrewMembersByEmailAndName(
      listOf(
        com.example.model.CrewMember(email = "josé pérez", displayName = "José Pérez"),
        com.example.model.CrewMember(email = "jose.perez@acme.com", displayName = "Jose Perez"),
        com.example.model.CrewMember(email = "luis", displayName = "Luis Rojas"),
        com.example.model.CrewMember(email = "LUIS ROJAS", displayName = "Luis Rojas"),
      )
    )
    assertEquals(2, deduped.size)
    assertEquals(true, deduped.any { it.normalizedEmail == "jose.perez@acme.com" })

    val boundedProj = com.example.model.Project(
      id = "p_bound",
      name = "Parque Acotado",
      code = "PA-01",
      displaced = true,
      startDate = "2026-12-03",
      endDate = "2026-12-07",
      memberEmails = listOf("ana@acme.com"),
    )
    val anaProfile = com.example.model.WorkerProfile(
      email = "ana@acme.com",
      displayName = "Ana",
      userCode = "TEC-11",
      contractEndDate = "2026-12-06",
      projectAssignments = listOf(
        com.example.model.WorkerProjectAssignment(
          projectId = "p_bound",
          startDate = "2026-12-04",
          endDate = "2026-12-08",
        )
      ),
    )
    val anaRec = com.example.model.AttendanceRecord(
      id = "r_ana_4",
      projectId = "p_bound",
      projectName = "Parque Acotado",
      projectCode = "PA-01",
      userEmail = "ana@acme.com",
      userName = "Ana",
      workType = com.example.model.AttendanceWorkType.PROYECTO.name,
      modality = com.example.model.AttendanceModality.NORMAL.name,
      dateKey = "2026-12-04",
      displayDate = "04/12/2026",
      monthKey = "2026-12",
      entryTime = "08:00",
      exitTime = "17:00",
      manualTime = true,
    )

    val win = com.example.model.resolveActiveAttendanceDateWindow(
      memberEmailOrKey = "ana@acme.com",
      userRecords = listOf(anaRec),
      workerProfile = anaProfile,
      projects = listOf(boundedProj),
    )
    assertEquals("2026-12-04", win.minStartDate)
    assertEquals("2026-12-06", win.maxEndDate)
    assertEquals(false, win.containsDate("2026-12-03"))
    assertEquals(true, win.containsDate("2026-12-05"))
    assertEquals(false, win.containsDate("2026-12-07"))

    val filled = com.example.model.buildMonthRecordsWithAutoCasa(
      monthKey = "2026-12",
      userRecordsInMonth = listOf(anaRec),
      memberEmailOrKey = "ana@acme.com",
      memberDisplayName = "Ana",
      asOfDateKey = "2026-12-10",
      displacedProject = boundedProj,
      workerProfile = anaProfile,
      projects = listOf(boundedProj),
    )
    assertEquals(listOf("2026-12-04", "2026-12-05", "2026-12-06"), filled.map { it.dateKey })

    val stats = com.example.model.computeUserMonthlyProfileStats(
      allRecords = listOf(anaRec),
      monthKey = "2026-12",
      targetUserEmail = "ana@acme.com",
      targetDisplayName = "Ana",
      asOfDateKey = "2026-12-10",
      projects = listOf(boundedProj),
      workerProfiles = listOf(anaProfile),
    )
    assertEquals(3, stats.projectDaysCount)
    assertEquals(0, stats.casaDaysCount)

    val xlsxBytes = com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
      records = listOf(anaRec),
      projects = listOf(boundedProj),
      workerProfiles = listOf(anaProfile),
      asOfDateKey = "2026-12-10",
    )
    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    val sheetXml = entries["xl/worksheets/sheet1.xml"] ?: ""
    assertEquals(true, sheetXml.contains("04-12-2026"))
    assertEquals(true, sheetXml.contains("06-12-2026"))
    assertEquals(false, sheetXml.contains("03-12-2026"))
    assertEquals(false, sheetXml.contains("07-12-2026"))
  }

  @Test
  fun overtime_respectsConfiguredExitAndPreShiftArrivalAndRemindersFireAtConfiguredIntervals() {
    val policy = com.example.model.OvertimePolicy(
      useDailySchedule = true,
      weeklyStandardHours = 42,
      monWindow = "08:00-18:00",
      tueWindow = "08:00-18:00",
      wedWindow = "08:00-18:00",
      thuWindow = "08:00-18:00",
      friWindow = "08:00-15:00",
    )

    val dec2 = com.example.model.AttendanceRecord(
      id = "r_dec2",
      projectId = "p1",
      userId = "u1",
      userEmail = "benja@acme.com",
      dateKey = "2026-12-02",
      monthKey = "2026-12",
      entryTime = "08:00",
      exitTime = "18:00",
    )
    val dec3 = com.example.model.AttendanceRecord(
      id = "r_dec3",
      projectId = "p1",
      userId = "u1",
      userEmail = "benja@acme.com",
      dateKey = "2026-12-03",
      monthKey = "2026-12",
      entryTime = "07:58",
      exitTime = "14:55",
    )
    val dec4Extra = com.example.model.AttendanceRecord(
      id = "r_dec4",
      projectId = "p1",
      userId = "u1",
      userEmail = "benja@acme.com",
      dateKey = "2026-12-04",
      monthKey = "2026-12",
      entryTime = "08:00",
      exitTime = "16:00",
    )

    val overtimeMap = com.example.model.computeRecordOvertimeMap(
      allRecords = listOf(dec2, dec3, dec4Extra),
      policy = policy,
    )
    val bdDec2 = overtimeMap[dec2.uniqueRecordKey]!!
    assertEquals(600, bdDec2.normalMinutes)
    assertEquals(0, bdDec2.overtime50Minutes)

    val bdDec3 = overtimeMap[dec3.uniqueRecordKey]!!
    assertEquals(417, bdDec3.normalMinutes)
    assertEquals(0, bdDec3.overtime50Minutes)

    val bdDec4 = overtimeMap[dec4Extra.uniqueRecordKey]!!
    assertEquals(420, bdDec4.normalMinutes)
    assertEquals(60, bdDec4.overtime50Minutes)

    val cfg = com.example.model.AttendanceReminderConfig()
    val window = 8 * 60 to 18 * 60

    val beforeEntry = com.example.model.evaluateAttendanceRemindersForDay(
      dateKey = "2026-12-07",
      nowMinuteOfDay = 7 * 60 + 50,
      scheduledWindow = window,
      hasEntryMarked = false,
      hasExitMarked = false,
      config = cfg,
      firedOccurrenceKeys = emptySet(),
      projectLabel = "Chiloé",
    )
    assertEquals(1, beforeEntry.dueNotifications.size)
    assertEquals(com.example.model.AttendanceReminderKind.ENTRY_BEFORE, beforeEntry.dueNotifications.first().kind)
    assertEquals(8 * 60 + 5, beforeEntry.nextTriggerMinuteToday)

    val afterEntryMissed = com.example.model.evaluateAttendanceRemindersForDay(
      dateKey = "2026-12-07",
      nowMinuteOfDay = 8 * 60 + 5,
      scheduledWindow = window,
      hasEntryMarked = false,
      hasExitMarked = false,
      config = cfg,
      firedOccurrenceKeys = setOf("2026-12-07_entry_before"),
      projectLabel = "Chiloé",
    )
    assertEquals(1, afterEntryMissed.dueNotifications.size)
    assertEquals(com.example.model.AttendanceReminderKind.ENTRY_AFTER, afterEntryMissed.dueNotifications.first().kind)

    val afterEntryAlreadyMarked = com.example.model.evaluateAttendanceRemindersForDay(
      dateKey = "2026-12-07",
      nowMinuteOfDay = 8 * 60 + 5,
      scheduledWindow = window,
      hasEntryMarked = true,
      hasExitMarked = false,
      config = cfg,
      firedOccurrenceKeys = emptySet(),
      projectLabel = "Chiloé",
    )
    assertEquals(0, afterEntryAlreadyMarked.dueNotifications.size)
    assertEquals(17 * 60 + 50, afterEntryAlreadyMarked.nextTriggerMinuteToday)

    val repeatAfterExit20 = com.example.model.evaluateAttendanceRemindersForDay(
      dateKey = "2026-12-07",
      nowMinuteOfDay = 18 * 60 + 20,
      scheduledWindow = window,
      hasEntryMarked = true,
      hasExitMarked = false,
      config = cfg,
      firedOccurrenceKeys = setOf("2026-12-07_exit_before"),
      projectLabel = "Chiloé",
    )
    assertEquals(1, repeatAfterExit20.dueNotifications.size)
    assertEquals("2026-12-07_exit_after_1", repeatAfterExit20.dueNotifications.first().occurrenceKey)
    assertEquals(18 * 60 + 40, repeatAfterExit20.nextTriggerMinuteToday)

    val repeatAfterExit40 = com.example.model.evaluateAttendanceRemindersForDay(
      dateKey = "2026-12-07",
      nowMinuteOfDay = 18 * 60 + 40,
      scheduledWindow = window,
      hasEntryMarked = true,
      hasExitMarked = false,
      config = cfg,
      firedOccurrenceKeys = setOf("2026-12-07_exit_before", "2026-12-07_exit_after_1"),
      projectLabel = "Chiloé",
    )
    assertEquals(1, repeatAfterExit40.dueNotifications.size)
    assertEquals("2026-12-07_exit_after_2", repeatAfterExit40.dueNotifications.first().occurrenceKey)
    assertEquals(19 * 60, repeatAfterExit40.nextTriggerMinuteToday)

    val disabledEval = com.example.model.evaluateAttendanceRemindersForDay(
      dateKey = "2026-12-07",
      nowMinuteOfDay = 18 * 60 + 40,
      scheduledWindow = window,
      hasEntryMarked = false,
      hasExitMarked = false,
      config = cfg.copy(enabled = false),
      firedOccurrenceKeys = emptySet(),
      projectLabel = "Chiloé",
    )
    assertEquals(0, disabledEval.dueNotifications.size)
    assertEquals(null, disabledEval.nextTriggerMinuteToday)
  }

  @Test
  fun requirement14_temporaryBodegueroNavTabUserCodeAndCorporateBodegueroExcel() {
    val baseProj = com.example.model.Project(
      id = "p_req14",
      name = "Parque Sur",
      code = "PS-01",
      ownerId = "plat_uid",
      ownerEmail = "plat@acme.com",
      adminEmails = listOf("plat@acme.com"),
      adminTiers = mapOf("plat@acme.com" to com.example.model.AdminTier.PLATINUM.name),
      bodegueroEmails = listOf("bod@acme.com"),
      editorEmails = listOf("carlos.nuevo@acme.com"),
      memberEmails = listOf("plat@acme.com", "bod@acme.com", "carlos.nuevo@acme.com"),
    )

    // 1. Bodeguero oficial sees Bodega bottom nav tab (not Proyectos)
    val bodCaps = com.example.model.EffectiveUserCapabilities(
      hasWorkspaceAccess = true,
      isBodegueroEffective = true,
      isOfficialBodeguero = true,
    )
    assertEquals(false, bodCaps.canSeeProjectsTab)
    assertEquals(true, bodCaps.hasBodegaNavTab)
    assertEquals(true, com.example.model.resolveInventoryAccessProfile(listOf(baseProj), bodCaps, "bod@acme.com", "bod_uid").isWarehouseManager)

    // 2. Corporativo + Bodeguero temporal keeps Corporativo solo attendance AND gains Bodega tab + Central Bodega management
    val corpTempCaps = com.example.model.EffectiveUserCapabilities(
      isAnyAdminEffective = true,
      effectiveAdminTier = com.example.model.AdminTier.CORPORATE,
      hasWorkspaceAccess = true,
      isBodegueroEffective = true,
      isTemporaryBodeguero = true,
    )
    assertEquals(true, corpTempCaps.isCorporateSolo)
    assertEquals(false, corpTempCaps.canSeeProjectsTab)
    assertEquals(true, corpTempCaps.hasBodegaNavTab)
    assertEquals(false, corpTempCaps.canApproveSupervisorInbox)
    assertEquals(true, com.example.model.resolveInventoryAccessProfile(listOf(baseProj), corpTempCaps, "corp@acme.com", "corp_uid").isWarehouseManager)

    // 3. userCode identity anchoring: old entry marked before name & email change still matches for Salida
    val profiles = listOf(
      com.example.model.WorkerProfile(
        id = "wp_carlos",
        email = "carlos.nuevo@acme.com",
        displayName = "Carlos Renombrado",
        userCode = "TEC-44",
        role = com.example.model.CollaboratorRole.EDITOR.name,
      ),
      com.example.model.WorkerProfile(
        id = "wp_corp_zero",
        email = "corp.zero@acme.com",
        displayName = "Elena Corporativa",
        userCode = "CORP-01",
        role = com.example.model.CollaboratorRole.ADMIN.name,
        adminTier = com.example.model.AdminTier.CORPORATE.name,
      ),
      com.example.model.WorkerProfile(
        id = "wp_bod_zero",
        email = "bod.zero@acme.com",
        displayName = "Pedro Bodega",
        userCode = "BOD-02",
        role = com.example.model.CollaboratorRole.BODEGUERO.name,
      ),
    )
    val oldEntryRec = com.example.model.AttendanceRecord(
      id = "rec_old",
      projectId = "p_req14",
      userId = "stale_uid",
      userEmail = "carlos.viejo@acme.com",
      userCode = "TEC-44",
      userName = "Carlos Viejo",
      dateKey = "2026-12-08",
      displayDate = "08/12/2026",
      monthKey = "2026-12",
      entryTime = "08:00",
      exitTime = "",
    )
    assertEquals(
      true,
      oldEntryRec.belongsToUser("new_uid", "carlos.nuevo@acme.com", workerProfiles = profiles),
    )

    // 4. Excel export includes all Corporativo & Bodeguero workers + Días Oficina
    val officeRec = com.example.model.AttendanceRecord(
      id = "of_rec",
      projectId = com.example.model.STANDALONE_OFICINA_PROJECT_ID,
      projectName = "Oficina",
      projectCode = "005",
      userId = "corp_uid",
      userEmail = "corp.zero@acme.com",
      userCode = "CORP-01",
      userName = "Elena Corporativa",
      workType = com.example.model.AttendanceWorkType.OFICINA.name,
      dateKey = "2026-12-03",
      displayDate = "03/12/2026",
      monthKey = "2026-12",
      entryTime = "08:00",
      exitTime = "18:00",
    )
    val xlsxBytes = com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
      records = listOf(officeRec),
      projects = listOf(baseProj),
      workerProfiles = profiles,
      asOfDateKey = "2026-12-04",
    )
    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    val joinedXml = entries.values.joinToString("\n")
    assertEquals(true, joinedXml.contains("Elena Corporativa"))
    assertEquals(true, joinedXml.contains("Pedro Bodega"))
    assertEquals(true, joinedXml.contains("Días Oficina"))

    // 5. Profile monthly stats preserve old records via userCode even if email & name changed
    val carlosProfileStats = com.example.model.computeUserMonthlyProfileStats(
      allRecords = listOf(
        oldEntryRec.copy(exitTime = "17:00"),
      ),
      monthKey = "2026-12",
      targetUserEmail = "carlos.nuevo@acme.com",
      targetDisplayName = "Carlos Renombrado",
      targetUserCode = "TEC-44",
      asOfDateKey = "2026-12-08",
      projects = listOf(baseProj),
      workerProfiles = profiles,
    )
    assertEquals(1, carlosProfileStats.projectDaysCount)
    assertEquals(540, carlosProfileStats.totalMinutes)
  }

  @Test
  fun requirement15_consumablesRoleSeparationDualViewsAndHoistVoiceNotes() {
    val proj1 = com.example.model.Project(
      id = "p_uno",
      name = "Parque Uno",
      code = "P-01",
      ownerId = "plat_uid",
      ownerEmail = "plat@acme.com",
      adminEmails = listOf("plat@acme.com"),
      adminTiers = mapOf("plat@acme.com" to com.example.model.AdminTier.PLATINUM.name),
      bodegueroEmails = listOf("bod@acme.com"),
      memberEmails = listOf("plat@acme.com", "bod@acme.com"),
    )
    val proj2 = com.example.model.Project(
      id = "p_dos",
      name = "Parque Dos",
      code = "P-02",
      ownerId = "plat_uid",
      ownerEmail = "plat@acme.com",
      adminEmails = listOf("plat@acme.com"),
      adminTiers = mapOf("plat@acme.com" to com.example.model.AdminTier.PLATINUM.name),
      supervisorEmails = listOf("sup@acme.com"),
      editorEmails = listOf("tec@acme.com", "tempbod@acme.com"),
      memberEmails = listOf("plat@acme.com", "sup@acme.com", "tec@acme.com", "tempbod@acme.com"),
    )
    val allProjects = listOf(proj1, proj2)

    // 1. Official Bodeguero: Lista de consumibles strictly read-only across active projects
    val officialBodCaps = com.example.model.EffectiveUserCapabilities(
      hasWorkspaceAccess = true,
      isBodegueroEffective = true,
      isOfficialBodeguero = true,
    )
    assertEquals(true, officialBodCaps.isOfficialBodegueroOnly)
    val officialBodAccess = com.example.model.resolveInventoryAccessProfile(
      projects = allProjects,
      capabilities = officialBodCaps,
      emailLower = "bod@acme.com",
      uid = "bod_uid",
    )
    assertEquals(true, officialBodAccess.isOfficialBodegueroOnly)
    assertEquals(true, officialBodAccess.canAccessConsumableLists)
    assertEquals(false, officialBodAccess.canEditConsumableLists)
    assertEquals(true, officialBodAccess.isWarehouseManager)
    assertEquals(false, officialBodAccess.hasSeparatedDualInventoryViews)
    assertEquals(0, com.example.model.eligibleConsumableProjectsForUser(allProjects, officialBodCaps, "bod@acme.com", "bod_uid").size)
    assertEquals(2, com.example.model.viewableConsumableProjectsForUser(allProjects, officialBodCaps, "bod@acme.com", "bod_uid").size)

    // 2. Normal user (EDITOR): editable consumable lists ONLY on assigned project + cart access
    val editorCaps = com.example.model.EffectiveUserCapabilities(hasWorkspaceAccess = true)
    val editorAccess = com.example.model.resolveInventoryAccessProfile(
      projects = allProjects,
      capabilities = editorCaps,
      emailLower = "tec@acme.com",
      uid = "tec_uid",
    )
    val editorEligible = com.example.model.eligibleConsumableProjectsForUser(allProjects, editorCaps, "tec@acme.com", "tec_uid")
    val editorViewable = com.example.model.viewableConsumableProjectsForUser(allProjects, editorCaps, "tec@acme.com", "tec_uid")
    assertEquals(listOf("p_dos"), editorEligible.map { it.id })
    assertEquals(listOf("p_dos"), editorViewable.map { it.id })
    assertEquals(true, editorAccess.canEditConsumableLists)
    assertEquals(true, editorAccess.canRequestViaCart)
    assertEquals(false, editorAccess.isWarehouseManager)
    assertEquals(false, editorAccess.hasSeparatedDualInventoryViews)

    // 3. Bodeguero temporal assigned to p_dos gets separated Inventario Proyecto + Bodega Central views
    val tempBodCaps = com.example.model.EffectiveUserCapabilities(
      hasWorkspaceAccess = true,
      isBodegueroEffective = true,
      isTemporaryBodeguero = true,
    )
    val tempBodAccess = com.example.model.resolveInventoryAccessProfile(
      projects = allProjects,
      capabilities = tempBodCaps,
      emailLower = "tempbod@acme.com",
      uid = "tempbod_uid",
    )
    assertEquals(true, tempBodAccess.isWarehouseManager)
    assertEquals(true, tempBodAccess.canAccessWarehouseCentralView)
    assertEquals(true, tempBodAccess.canAccessProjectInventoryView)
    assertEquals(true, tempBodAccess.hasSeparatedDualInventoryViews)
    assertEquals(true, tempBodAccess.canRequestViaCart)
    assertEquals(true, tempBodAccess.canEditConsumableLists)
    assertEquals(
      listOf("p_dos"),
      com.example.model.eligibleConsumableProjectsForUser(allProjects, tempBodCaps, "tempbod@acme.com", "tempbod_uid").map { it.id },
    )

    // 4. Admin Platinum also gets separated Project Inventory & Bodega Central views
    val platCaps = com.example.model.EffectiveUserCapabilities(
      hasWorkspaceAccess = true,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      isRealPlatinum = true,
      realAdminTier = com.example.model.AdminTier.PLATINUM,
      effectiveAdminTier = com.example.model.AdminTier.PLATINUM,
    )
    val platAccess = com.example.model.resolveInventoryAccessProfile(
      projects = allProjects,
      capabilities = platCaps,
      emailLower = "plat@acme.com",
      uid = "plat_uid",
    )
    assertEquals(true, platAccess.isWarehouseManager)
    assertEquals(true, platAccess.hasSeparatedDualInventoryViews)
    assertEquals(true, platAccess.canEditConsumableLists)
    assertEquals(true, platAccess.canRequestViaCart)

    // 5. TaskVoiceNote data contract for Polipastos voice notes
    val vn = com.example.model.TaskVoiceNote(
      id = "vn_01",
      ownerId = "plat_uid",
      projectId = "p_dos",
      taskId = "wtg_05",
      memberEmails = proj2.memberEmails,
      editorEmails = proj2.editorEmails,
      supervisorEmails = proj2.supervisorEmails,
      adminEmails = proj2.adminEmails,
      authorEmail = "tec@acme.com",
      authorName = "Carlos Tec",
      mimeType = "audio/mp4",
      audioBase64 = "UklGRg==",
      durationMs = 12_500L,
      createdAtMillis = 1_765_200_000_000L,
    )
    assertEquals("p_dos", vn.projectId)
    assertEquals("wtg_05", vn.taskId)
    assertEquals("audio/mp4", vn.mimeType)
    assertEquals(false, vn.deleted)
    assertEquals(true, vn.memberEmails.contains("tec@acme.com"))
  }

  @Test
  fun excelImporterParsesMultiSheetWorkbookNormalizesFieldsAndGroupsSimilarItems() {
    val bos = java.io.ByteArrayOutputStream()
    java.util.zip.ZipOutputStream(bos).use { zos ->
      fun putEntry(name: String, content: String) {
        zos.putNextEntry(java.util.zip.ZipEntry(name))
        zos.write(content.toByteArray(Charsets.UTF_8))
        zos.closeEntry()
      }
      putEntry(
        "xl/workbook.xml",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">
          <sheets>
            <sheet name="Resumen" sheetId="1" r:id="rId1"/>
            <sheet name="Inventario Extraído" sheetId="2" r:id="rId2"/>
          </sheets>
        </workbook>""",
      )
      putEntry(
        "xl/_rels/workbook.xml.rels",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">
          <Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>
          <Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet2.xml"/>
        </Relationships>""",
      )
      putEntry(
        "xl/sharedStrings.xml",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <si><t>EXTRACCIÓN DE INVENTARIO GENERAL – AEROGENERADORES</t></si>
          <si><t>Descripción</t></si>
          <si><t>Categoría</t></si>
          <si><t>Unidad</t></si>
          <si><t>Nivel de Control</t></si>
          <si><t>Ubicación</t></si>
          <si><t>Marca</t></si>
          <si><t>Número de Serie/
Lote</t></si>
          <si><t>Fecha de Fabricación</t></si>
          <si><t>Fecha de Vencimiento</t></si>
          <si><t>Stock Inicial</t></si>
          <si><t>Stock Mínimo</t></si>
          <si><t>Mosqueton</t></si>
          <si><t>Accesorio</t></si>
          <si><t>Unid.</t></si>
          <si><t>Controlado</t></si>
          <si><t>2A</t></si>
          <si><t>Singingrock</t></si>
          <si><t>01249K01220925</t></si>
          <si><t>und</t></si>
          <si><t>2B</t></si>
          <si><t>Petzl</t></si>
          <si><t>M-902</t></si>
          <si><t>Lija 60 125mm</t></si>
          <si><t>Consumibles</t></si>
          <si><t>Normal</t></si>
          <si><t>C2</t></si>
          <si><t>Klingspor</t></si>
          <si><t>1,100</t></si>
          <si><t>SikaFlex 521UV - Gris - 410gr</t></si>
          <si><t>C4</t></si>
          <si><t>Sika</t></si>
          <si><t>2027-06-01</t></si>
          <si><t>Pintura RAL 3020</t></si>
          <si><t>A3</t></si>
          <si><t>Mankiewicz</t></si>
        </sst>""",
      )
      putEntry(
        "xl/worksheets/sheet1.xml",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <sheetData>
            <row r="1"><c r="A1" t="inlineStr"><is><t>Resumen</t></is></c><c r="B1"><v>5</v></c></row>
          </sheetData>
        </worksheet>""",
      )
      putEntry(
        "xl/worksheets/sheet2.xml",
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
        <worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
          <sheetData>
            <row r="1"><c r="A1" t="s"><v>0</v></c></row>
            <row r="4">
              <c r="A4" t="s"><v>1</v></c>
              <c r="B4" t="s"><v>2</v></c>
              <c r="C4" t="s"><v>3</v></c>
              <c r="D4" t="s"><v>4</v></c>
              <c r="E4" t="s"><v>5</v></c>
              <c r="F4" t="s"><v>6</v></c>
              <c r="G4" t="s"><v>7</v></c>
              <c r="H4" t="s"><v>8</v></c>
              <c r="I4" t="s"><v>9</v></c>
              <c r="J4" t="s"><v>10</v></c>
              <c r="K4" t="s"><v>11</v></c>
            </row>
            <row r="5">
              <c r="A5" t="s"><v>12</v></c>
              <c r="B5" t="s"><v>13</v></c>
              <c r="C5" t="s"><v>14</v></c>
              <c r="D5" t="s"><v>15</v></c>
              <c r="E5" t="s"><v>16</v></c>
              <c r="F5" t="s"><v>17</v></c>
              <c r="G5" t="s"><v>18</v></c>
              <c r="J5"><v>1</v></c>
              <c r="K5"><v>0</v></c>
            </row>
            <row r="6">
              <c r="A6" t="s"><v>12</v></c>
              <c r="B6" t="s"><v>13</v></c>
              <c r="C6" t="s"><v>19</v></c>
              <c r="D6" t="s"><v>15</v></c>
              <c r="E6" t="s"><v>20</v></c>
              <c r="F6" t="s"><v>21</v></c>
              <c r="G6" t="s"><v>22</v></c>
              <c r="J6"><v>4</v></c>
              <c r="K6"><v>1</v></c>
            </row>
            <row r="7">
              <c r="A7" t="s"><v>23</v></c>
              <c r="B7" t="s"><v>24</v></c>
              <c r="C7" t="s"><v>14</v></c>
              <c r="D7" t="s"><v>25</v></c>
              <c r="E7" t="s"><v>26</v></c>
              <c r="F7" t="s"><v>27</v></c>
              <c r="J7" t="s"><v>28</v></c>
              <c r="K7"><v>500</v></c>
            </row>
            <row r="8">
              <c r="A8" t="s"><v>29</v></c>
              <c r="B8" t="s"><v>24</v></c>
              <c r="C8" t="s"><v>14</v></c>
              <c r="D8" t="s"><v>15</v></c>
              <c r="E8" t="s"><v>30</v></c>
              <c r="F8" t="s"><v>31</v></c>
              <c r="I8" t="s"><v>32</v></c>
              <c r="J8"><v>60</v></c>
              <c r="K8"><v>12</v></c>
            </row>
            <row r="9">
              <c r="A9" t="s"><v>33</v></c>
              <c r="B9" t="s"><v>24</v></c>
              <c r="C9" t="s"><v>19</v></c>
              <c r="D9" t="s"><v>15</v></c>
              <c r="E9" t="s"><v>34</v></c>
              <c r="F9" t="s"><v>35</v></c>
              <c r="G9"><v>200</v></c>
              <c r="H9"><v>45505</v></c>
              <c r="J9"><v>54</v></c>
              <c r="K9"><v>10</v></c>
            </row>
            <row r="10">
              <c r="B10" t="s"><v>24</v></c>
              <c r="C10" t="s"><v>19</v></c>
              <c r="E10" t="s"><v>26</v></c>
              <c r="J10"><v>5</v></c>
            </row>
          </sheetData>
        </worksheet>""",
      )
    }

    val parseResult = com.example.export.InventoryExcelImporter.parseBytes(
      bytes = bos.toByteArray(),
      fileName = "Control_Inventario_Aerogeneradores.xlsx",
    ).getOrThrow()

    assertEquals("Inventario Extraído", parseResult.sheetName)
    assertEquals(4, parseResult.headerRowNumber)
    assertEquals(5, parseResult.parsedRows.size)
    assertEquals(1, parseResult.issues.count { it.severity == "ERROR" })

    val r5 = parseResult.parsedRows[0].item
    assertEquals("Mosqueton", r5.name)
    assertEquals(com.example.model.InventoryCategory.ACCESORIOS.name, r5.category)
    assertEquals(com.example.model.InventoryUnit.UNID.code, r5.unit)
    assertEquals(com.example.model.InventoryControlType.CONTROLADO.name, r5.controlType)
    assertEquals("2A", r5.location)
    assertEquals("Singingrock", r5.brand)
    assertEquals("01249K01220925", r5.code)
    assertEquals(1.0, r5.quantity, 0.001)
    assertEquals("", r5.photoUrl)

    val r7 = parseResult.parsedRows[2].item
    assertEquals(1100.0, r7.quantity, 0.001)
    assertEquals(500.0, r7.minStock, 0.001)
    assertEquals("C2", r7.location)
    assertEquals("Klingspor", r7.brand)

    val r8 = parseResult.parsedRows[3].item
    assertEquals("2027-06-01", r8.expiryDate)

    val r9 = parseResult.parsedRows[4].item
    assertEquals("2024-08-01", r9.manufacturingDate)
    assertEquals("200", r9.code)

    assertEquals(true, parseResult.uniqueBrands.containsAll(listOf("Singingrock", "Petzl", "Klingspor", "Sika", "Mankiewicz")))

    val itemsWithIds = parseResult.parsedRows.mapIndexed { idx, row -> row.item.copy(id = "it_$idx") }
    val groups = com.example.model.buildInventoryItemGroups(itemsWithIds, groupSimilar = true)
    val mosquetonGroup = groups.first { it.isGrouped }
    assertEquals("Mosqueton", mosquetonGroup.title)
    assertEquals(2, mosquetonGroup.items.size)
    assertEquals(5.0, mosquetonGroup.totalQuantity, 0.001)
    assertEquals(listOf("Singingrock", "Petzl"), mosquetonGroup.distinctBrands)
    assertEquals(listOf("2A", "2B"), mosquetonGroup.distinctLocations)

    val explicitItems = listOf(
      com.example.model.InventoryItem(id = "g1", name = "Mosquetón HMS", brand = "Petzl", code = "A1", groupName = "Mosquetones", quantity = 3.0),
      com.example.model.InventoryItem(id = "g2", name = "Mosquetón Acero", brand = "Singingrock", code = "B2", groupName = "Mosquetones", quantity = 2.0),
    )
    val explicitGroups = com.example.model.buildInventoryItemGroups(explicitItems, groupSimilar = true)
    assertEquals(1, explicitGroups.size)
    assertEquals(true, explicitGroups.first().isGrouped)
    assertEquals("Mosquetones", explicitGroups.first().title)
    assertEquals(5.0, explicitGroups.first().totalQuantity, 0.001)
  }

  @Test
  fun consumableDraftListAndAutoMatchPrioritizeProjectStockAndExactFields() {
    val draftList = com.example.model.ConsumableList(
      id = "cl_draft",
      name = "Lista Borrador",
      draft = true,
    )
    assertEquals(true, draftList.isDraftList)

    val originalList = draftList.copy(draft = false)
    assertEquals(false, originalList.isDraftList)

    val invCentralHigh = com.example.model.InventoryItem(
      id = "inv_central_high",
      name = "Pintura RAL 7035",
      code = "7035-A",
      brand = "Mankiewicz",
      quantity = 50.0,
    )
    val invProjectLow = com.example.model.InventoryItem(
      id = "inv_proj_low",
      name = "Pintura RAL 7035",
      code = "7035-A",
      brand = "Mankiewicz",
      quantity = 5.0,
    )
    val invOtherBrand = com.example.model.InventoryItem(
      id = "inv_sika",
      name = "Sikaflex 521",
      code = "",
      brand = "Sika",
      quantity = 12.0,
    )
    val projectPool = listOf(
      com.example.model.ProjectInventoryItem(
        id = "pi_1",
        projectId = "p1",
        inventoryItemId = "inv_proj_low",
        name = "Pintura RAL 7035",
        quantity = 5.0,
      )
    )
    val central = listOf(invCentralHigh, invProjectLow, invOtherBrand)

    // Code match prefers project-assigned stock even when central quantity is larger
    val lineByCode = com.example.model.ConsumableListLineItem(
      id = "l1",
      name = "Borrador pintura",
      code = " 7035-a ",
    )
    assertEquals(
      "inv_proj_low",
      com.example.model.autoMatchConsumableLineToInventory(lineByCode, central, projectPool),
    )

    // Name + brand match works when code is absent
    val lineByNameBrand = com.example.model.ConsumableListLineItem(
      id = "l2",
      name = "sikaflex 521",
      brand = "sika",
    )
    assertEquals(
      "inv_sika",
      com.example.model.autoMatchConsumableLineToInventory(lineByNameBrand, central, projectPool),
    )

    // Unmatched provisional item stays unlinked ("")
    val lineUnknown = com.example.model.ConsumableListLineItem(
      id = "l3",
      name = "Insumo desconocido XYZ",
      brand = "Otra",
    )
    assertEquals(
      "",
      com.example.model.autoMatchConsumableLineToInventory(lineUnknown, central, projectPool),
    )
  }

  @Test
  fun repairStageCalendarAndExcelExporter_preservesDaysNotesAndOptionalFutureDates() {
    val stages = com.example.model.normalizeTaskStagesForSave(
      listOf(
        com.example.model.TaskStage(
          stageId = "st1",
          name = "Lijado",
          completed = true,
          completedDate = "2026-12-04",
          workDays = listOf(
            com.example.model.TaskStageWorkDay(date = "04/12/2026", note = "Cierre lijado"),
            com.example.model.TaskStageWorkDay(date = "2/12/2026", note = "Inicio lijado"),
            com.example.model.TaskStageWorkDay(date = "04/12/2026", note = ""),
          ),
        ),
        com.example.model.TaskStage(
          stageId = "st2",
          name = "Fibra",
          completed = false,
          plannedDate = "18/12/2026",
          workDays = listOf(com.example.model.TaskStageWorkDay(date = "05/12/2026", note = "Preparación")),
        ),
        com.example.model.TaskStage(
          stageId = "st3",
          name = "Gelcoat",
          completed = false,
          plannedDate = "22/12/2026",
        ),
      )
    )

    assertEquals("04/12/2026", stages[0].completedDate)
    assertEquals(2, stages[0].workDays.size)
    assertEquals("02/12/2026", stages[0].workDays[0].date)
    assertEquals("04/12/2026", stages[0].workDays[1].date)
    assertEquals("Cierre lijado", stages[0].workDays[1].note)
    assertEquals("18/12/2026", stages[1].plannedDate)

    val project = com.example.model.Project(
      id = "p_rep",
      name = "Reparación Sur",
      siteName = "Chiloé",
      code = "REP-1",
      projectType = com.example.model.ProjectType.REPARACION.name,
    )
    val task = com.example.model.ProjectTask(
      id = "t1",
      projectId = "p_rep",
      title = "Pala A",
      subtitle = "WTG-01",
      progressPercent = 33L,
      stages = stages,
      observation = "Observación general pala A",
    )

    val tlNoFuture = com.example.export.RepairProgressExcelExporter.buildTimelineRows(listOf(task), includeFutureDates = false)
    assertEquals("Cumplido", tlNoFuture[0].statusLabel)
    assertEquals("En proceso (Calendario)", tlNoFuture[1].statusLabel)
    assertEquals("Sin fecha", tlNoFuture[1].dateDisplay)

    fun readZipEntriesMap(xlsxBytes: ByteArray): Map<String, String> {
      val map = linkedMapOf<String, String>()
      java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          map[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
          entry = zis.nextEntry
        }
      }
      return map
    }

    val bytesNoFuture = com.example.export.RepairProgressExcelExporter.buildWorkbookBytes(
      project = project,
      tasks = listOf(task),
      includeFutureDates = false,
    )
    val entriesNoFuture = readZipEntriesMap(bytesNoFuture)
    assertEquals(true, entriesNoFuture.containsKey("xl/worksheets/sheet1.xml"))
    assertEquals(true, entriesNoFuture.containsKey("xl/worksheets/sheet2.xml"))
    assertEquals(true, entriesNoFuture.containsKey("xl/worksheets/sheet3.xml"))
    val sheet2NoFuture = entriesNoFuture["xl/worksheets/sheet2.xml"] ?: ""
    assertEquals(true, sheet2NoFuture.contains("Inicio lijado"))
    assertEquals(false, sheet2NoFuture.contains("18/12/2026"))

    val bytesWithFuture = com.example.export.RepairProgressExcelExporter.buildWorkbookBytes(
      project = project,
      tasks = listOf(task),
      includeFutureDates = true,
    )
    val entriesWithFuture = readZipEntriesMap(bytesWithFuture)
    val sheet2Future = entriesWithFuture["xl/worksheets/sheet2.xml"] ?: ""
    val sheet3Future = entriesWithFuture["xl/worksheets/sheet3.xml"] ?: ""
    assertEquals(true, sheet2Future.contains("18/12/2026 (Tentativo)"))
    assertEquals(true, sheet3Future.contains("Planificado (Tentativo)"))
    assertEquals(true, sheet3Future.contains("22/12/2026"))
  }

  @Test
  fun normalizeTimeHhMmAndStandaloneProjectCaps_enforceValidFormatAnd30MemberLimit() {
    assertEquals("08:05", com.example.model.normalizeTimeHhMm("8:5"))
    assertEquals("08:30", com.example.model.normalizeTimeHhMm("08:30:59"))
    assertEquals("23:59", com.example.model.normalizeTimeHhMm(" 23:59 "))
    assertEquals("", com.example.model.normalizeTimeHhMm("24:00"))
    assertEquals("", com.example.model.normalizeTimeHhMm(""))

    val manyAdmins = (1..42).map { "admin$it@example.com" }
    val tiers = manyAdmins.associateWith { "NORMAL" }
    val proj = com.example.model.createStandaloneAttendanceProject(
      isCorporate = false,
      ownerId = "uid_bod_1",
      ownerEmail = "bodeguero@example.com",
      adminEmails = manyAdmins,
      adminTiers = tiers,
    )
    assertEquals(true, proj.adminEmails.size <= 30)
    assertEquals(true, proj.memberEmails.size <= 30)
    assertEquals(true, proj.editorEmails.size <= 30)
    assertEquals(true, proj.adminTiers.size <= 30)
    assertEquals(true, proj.memberEmails.contains("bodeguero@example.com"))
  }

  @Test
  fun attendanceEligibilityRequiresEmailAndCode_excludesOrphansAndCanonicalizesViaUserCode() {
    val validAlice = com.example.model.WorkerProfile(
      id = "wp_alice",
      email = "alice@acme.com",
      displayName = "Alice Líder",
      userCode = "WTG-01",
    )
    val missingCodeBob = com.example.model.WorkerProfile(
      id = "wp_bob",
      email = "bob@acme.com",
      displayName = "Bob Sin Código",
      userCode = "   ",
    )
    val renamedCarlos = com.example.model.WorkerProfile(
      id = "wp_carlos",
      email = "carlos.nuevo@acme.com",
      displayName = "Carlos Renombrado",
      userCode = "WTG-03",
    )
    val profiles = listOf(validAlice, missingCodeBob, renamedCarlos)

    assertEquals(true, validAlice.hasValidAttendanceFicha)
    assertEquals(false, missingCodeBob.hasValidAttendanceFicha)
    assertEquals(false, com.example.model.WorkerProfile(email = "sin-arroba", userCode = "WTG-99").hasValidAttendanceFicha)

    assertEquals(true, com.example.model.isAttendanceEligibleIdentity(profiles, email = "alice@acme.com"))
    assertEquals(false, com.example.model.isAttendanceEligibleIdentity(profiles, email = "bob@acme.com"))
    assertEquals(false, com.example.model.isAttendanceEligibleIdentity(profiles, email = "huerfano@acme.com"))
    assertEquals(true, com.example.model.isAttendanceEligibleIdentity(profiles, email = "carlos.viejo@acme.com", userCode = "WTG-03"))

    val project = com.example.model.Project(
      id = "p_elig",
      name = "Parque Eólico Sur",
      memberEmails = listOf("alice@acme.com", "bob@acme.com", "huerfano@acme.com"),
      crewRoster = listOf(
        com.example.model.CrewMember(email = "huerfano2@acme.com", displayName = "Huérfano Dos"),
        com.example.model.CrewMember(email = "carlos.viejo@acme.com", displayName = "Carlos Viejo", userCode = "WTG-03"),
      ),
    )

    val filtered = com.example.model.predefinedProjectCrewMembers(
      project = project,
      workerProfiles = profiles,
      requireValidFichaCode = true,
    )
    assertEquals(listOf("alice@acme.com", "carlos.nuevo@acme.com"), filtered.map { it.normalizedEmail })
    assertEquals("Carlos Renombrado", filtered.last().displayName)
    assertEquals("WTG-03", filtered.last().userCode)
  }

  @Test
  fun excelExportersEmitValidOoxmlDesktopStructuresAndXmlDom() {
    val policy = com.example.model.OvertimePolicy(useDailySchedule = true)
    val rec = com.example.model.AttendanceRecord(
      id = "rec_ooxml",
      userId = "u1",
      userEmail = "tec@acme.com",
      userName = "Juan & <Ana>",
      projectId = "p1",
      projectName = "Parque \"Sur\" & Norte",
      projectCode = "PN-1",
      workType = com.example.model.AttendanceWorkType.PROYECTO.name,
      modality = com.example.model.AttendanceModality.NORMAL.name,
      dateKey = "2026-12-08",
      displayDate = "08/12/2026",
      monthKey = "2026-12",
      entryTime = "08:00",
      lunchTime = "13:00",
      exitTime = "18:00",
    )
    val repProj = com.example.model.Project(
      id = "p1",
      name = "Parque & Reparación",
      code = "PR-1",
      projectType = com.example.model.ProjectType.REPARACION.name,
    )
    val repTask = com.example.model.ProjectTask(
      id = "t1",
      title = "Pala A <WTG-1>",
      progressPercent = 50,
      stages = listOf(
        com.example.model.TaskStage(stageId = "s1", name = "Lijado", completed = true, completedDate = "08/12/2026"),
        com.example.model.TaskStage(stageId = "s2", name = "Gelcoat", completed = false),
      ),
    )

    val workbooks = listOf(
      com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
        records = listOf(rec),
        defaultPolicy = policy,
        asOfDateKey = "2026-12-08",
      ),
      com.example.export.RepairProgressExcelExporter.buildWorkbookBytes(
        project = repProj,
        tasks = listOf(repTask),
        includeFutureDates = false,
      ),
    )

    val dbf = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
      isNamespaceAware = true
    }

    workbooks.forEach { bytes ->
      val entries = linkedMapOf<String, ByteArray>()
      java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          entries[entry.name] = zis.readBytes()
          entry = zis.nextEntry
        }
      }
      assertEquals(true, entries.containsKey("docProps/core.xml"))
      assertEquals(true, entries.containsKey("docProps/app.xml"))
      assertEquals(true, entries.containsKey("xl/styles.xml"))
      assertEquals(true, entries.containsKey("xl/workbook.xml"))

      val stylesXml = entries["xl/styles.xml"]!!.toString(Charsets.UTF_8)
      val workbookXml = entries["xl/workbook.xml"]!!.toString(Charsets.UTF_8)
      assertEquals(true, stylesXml.contains("<dxfs count=\"0\"/>"))
      assertEquals(true, stylesXml.contains("<tableStyles"))
      assertEquals(true, workbookXml.contains("<bookViews>"))
      assertEquals(true, workbookXml.contains("<calcPr"))

      entries.filterKeys { it.endsWith(".xml") || it.endsWith(".rels") }.forEach { (name, xmlBytes) ->
        val parsed = dbf.newDocumentBuilder().parse(java.io.ByteArrayInputStream(xmlBytes))
        assertEquals(name, true, parsed.documentElement != null)
      }
    }
  }

  @Test
  fun reminderFrequencyPresetsRepeatEntryProjectMutesAndTeamExemptions_workTogether() {
    val cfgDefault = com.example.model.AttendanceReminderConfig()
    assertEquals("estandar", cfgDefault.matchingPresetId())
    val presetIntensive = com.example.model.ATTENDANCE_REMINDER_PRESETS.first { it.id == "intensiva" }
    val intensive = cfgDefault.withFrequencyPreset(presetIntensive)
    assertEquals(15, intensive.entryBeforeMinutes)
    assertEquals(5, intensive.entryAfterMinutes)
    assertEquals(5, intensive.entryAfterRepeatMinutes)
    assertEquals(15, intensive.exitBeforeMinutes)
    assertEquals(5, intensive.exitAfterRepeatMinutes)
    assertEquals(true, intensive.isProjectMuted("p1").not())

    val withMute = intensive.copy(mutedProjectIds = setOf("p_muted"))
    assertEquals(true, withMute.isProjectMuted("p_muted"))

    val evalRepeat = com.example.model.evaluateAttendanceRemindersForDay(
      dateKey = "2026-12-09",
      nowMinuteOfDay = 8 * 60 + 10,
      scheduledWindow = 8 * 60 to 18 * 60,
      hasEntryMarked = false,
      hasExitMarked = false,
      config = intensive,
      firedOccurrenceKeys = setOf("2026-12-09_entry_before", "2026-12-09_entry_after"),
      projectLabel = "Parque Test",
    )
    assertEquals(
      listOf(com.example.model.AttendanceReminderKind.ENTRY_AFTER_REPEAT),
      evalRepeat.dueNotifications.map { it.kind },
    )
    assertEquals("2026-12-09_entry_after_repeat_1", evalRepeat.dueNotifications.first().occurrenceKey)

    val project = com.example.model.Project(
      id = "p_ex",
      name = "Parque Gestión",
      ownerEmail = "platinum@acme.com",
      memberEmails = listOf("platinum@acme.com", "tec@acme.com"),
      attendanceExemptEmails = listOf("PLATINUM@ACME.COM"),
    )
    assertEquals(true, project.isAttendanceExempt("platinum@acme.com"))
    assertEquals(false, project.isAttendanceExempt("tec@acme.com"))

    val profiles = listOf(
      com.example.model.WorkerProfile(email = "platinum@acme.com", displayName = "Plat", userCode = "ADM-01"),
      com.example.model.WorkerProfile(email = "tec@acme.com", displayName = "Tec", userCode = "TEC-02"),
    )
    val crew = com.example.model.predefinedProjectCrewMembers(
      project = project,
      workerProfiles = profiles,
      requireValidFichaCode = true,
    )
    assertEquals(listOf("tec@acme.com"), crew.map { it.normalizedEmail })
  }

  @Test
  fun repairCalibrationPreWorkAndAllCompletedStepsExcel_verified() {
    val stages = com.example.model.normalizeTaskStagesForSave(
      listOf(
        com.example.model.TaskStage(
          stageId = "st1",
          name = "Inspección inicial",
          completed = true,
          completedDate = "02/12/2026",
          calibratedPercent = 10.5,
          workDays = listOf(
            com.example.model.TaskStageWorkDay(date = "01/12/2026", note = "Inicio", calibratedPercent = 6.0),
            com.example.model.TaskStageWorkDay(date = "02/12/2026", note = "Cierre", calibratedPercent = 10.5),
          ),
        ),
        com.example.model.TaskStage(
          stageId = "st2",
          name = "Laminado estructural",
          completed = true,
          completedDate = "04/12/2026",
          calibratedPercent = 22.0,
        ),
        com.example.model.TaskStage(
          stageId = "st3",
          name = "Gelcoat final",
          completed = false,
          plannedDate = "20/12/2026",
        ),
      )
    )
    val preDaysValid = com.example.model.normalizeStageWorkDays(
      listOf(
        com.example.model.TaskStageWorkDay(
          date = "28/11/2026",
          note = "Armado de plataforma previa",
          calibratedPercent = 3.5,
        )
      )
    )
    assertEquals(null, com.example.model.validateMonotonicRepairTaskPercents(preDaysValid, stages))

    // Equal % on consecutive dates is permitted; lower % on later date is rejected
    val nonMonotonic = com.example.model.normalizeTaskStagesForSave(
      listOf(
        com.example.model.TaskStage(
          stageId = "nm1",
          name = "Inspección inicial",
          completed = true,
          completedDate = "02/12/2026",
          workDays = listOf(
            com.example.model.TaskStageWorkDay(date = "01/12/2026", calibratedPercent = 12.0),
            com.example.model.TaskStageWorkDay(date = "02/12/2026", calibratedPercent = 9.0),
          ),
        )
      )
    )
    val monoError = com.example.model.validateMonotonicRepairTaskPercents(preDaysValid, nonMonotonic)
    assertEquals(true, monoError != null && monoError.contains("no puede ser menor"))

    val boundsMid = com.example.model.boundsForRepairDatePercent(
      targetDate = "02/12/2026",
      targetStageIndex = 0,
      preRepairWorkDays = preDaysValid,
      stages = stages,
    )
    assertEquals(6.0, boundsMid.minPercent!!, 0.001)
    assertEquals("01/12/2026", boundsMid.minDate)
    assertEquals(22.0, boundsMid.maxPercent!!, 0.001)
    assertEquals("04/12/2026", boundsMid.maxDate)

    val taskB = com.example.model.ProjectTask(
      id = "t_cal",
      title = "Pala B",
      subtitle = "WTG-02",
      sortOrder = 0,
      progressPercent = 66L,
      calibratedProgressPercent = 22.0,
      preRepairWorkDays = preDaysValid,
      stages = stages,
      observation = "Margen reservado",
    )
    val taskAutoFromDates = taskB.copy(calibratedProgressPercent = null)
    assertEquals(22.0, com.example.model.resolvedRepairDateCalibratedPercent(taskAutoFromDates)!!, 0.001)
    assertEquals(22.0, com.example.model.resolvedRepairReportedPercent(taskAutoFromDates), 0.001)

    val taskA = com.example.model.ProjectTask(
      id = "t_blade_a",
      title = "Pala A",
      subtitle = "WTG-02",
      sortOrder = 1,
      progressPercent = 33L,
      stages = com.example.model.normalizeTaskStagesForSave(
        listOf(
          com.example.model.TaskStage(
            stageId = "a1",
            name = "Inspección inicial",
            completed = true,
            completedDate = "01/12/2026",
          ),
          com.example.model.TaskStage(
            stageId = "a2",
            name = "Laminado estructural",
            completed = false,
            workDays = listOf(com.example.model.TaskStageWorkDay(date = "04/12/2026", note = "En laminado")),
          ),
          com.example.model.TaskStage(
            stageId = "a3",
            name = "Gelcoat final",
            completed = false,
            plannedDate = "24/12/2026",
          ),
        )
      ),
    )

    assertEquals(22.0, com.example.model.resolvedRepairReportedPercent(taskB), 0.001)
    assertEquals(100.0, com.example.model.normalizeOptionalPercent(140.0)!!, 0.001)

    val matrixWithNext = com.example.export.RepairProgressExcelExporter.buildChecklistMatrix(
      tasks = listOf(taskB, taskA),
      includeFutureDates = true,
      includeNextSteps = true,
      includePreRepair = true,
      includeObservations = true,
    )
    assertEquals(6, matrixWithNext.size)
    assertEquals(0, matrixWithNext[0].stepNumber)
    assertEquals("Trabajos previos a la reparación", matrixWithNext[0].stepName)
    assertEquals("◆ 28/11/2026", matrixWithNext[0].cells[0].displayText)
    assertEquals("—", matrixWithNext[0].cells[1].displayText)
    assertEquals(0.035, matrixWithNext[0].cumulativeRatio!!, 0.0001)
    assertEquals(1, matrixWithNext[1].stepNumber)
    assertEquals("Inspección inicial", matrixWithNext[1].stepName)
    assertEquals("◷ 01/12/2026", matrixWithNext[1].cells[0].displayText)
    assertEquals("✓ 01/12/2026", matrixWithNext[1].cells[1].displayText)
    assertEquals(1, matrixWithNext[2].stepNumber)
    assertEquals("✓ 02/12/2026", matrixWithNext[2].cells[0].displayText)
    assertEquals("—", matrixWithNext[2].cells[1].displayText)
    assertEquals(0.105, matrixWithNext[2].cumulativeRatio!!, 0.0001)
    assertEquals(2, matrixWithNext[3].stepNumber)
    assertEquals("✓ 04/12/2026", matrixWithNext[3].cells[0].displayText)
    assertEquals("◷ 04/12/2026", matrixWithNext[3].cells[1].displayText)
    assertEquals(3, matrixWithNext[4].stepNumber)
    assertEquals("◌ Tent. 20/12/2026", matrixWithNext[4].cells[0].displayText)
    assertEquals(3, matrixWithNext[5].stepNumber)
    assertEquals("◌ Tent. 24/12/2026", matrixWithNext[5].cells[1].displayText)

    val matrixNoPreNoObs = com.example.export.RepairProgressExcelExporter.buildChecklistMatrix(
      tasks = listOf(taskB),
      includeFutureDates = false,
      includeNextSteps = false,
      includePreRepair = false,
      includeObservations = false,
    )
    assertEquals(3, matrixNoPreNoObs.size)
    assertEquals(1, matrixNoPreNoObs[0].stepNumber)
    assertEquals(0.060, matrixNoPreNoObs[0].cumulativeRatio!!, 0.0001)
    assertEquals(1, matrixNoPreNoObs[1].stepNumber)
    assertEquals(0.105, matrixNoPreNoObs[1].cumulativeRatio!!, 0.0001)
    assertEquals(2, matrixNoPreNoObs[2].stepNumber)
    assertEquals(0.220, matrixNoPreNoObs[2].cumulativeRatio!!, 0.0001)
    assertEquals("—", matrixNoPreNoObs[0].observations)

    val tlWithNext = com.example.export.RepairProgressExcelExporter.buildTimelineRows(
      tasks = listOf(taskB),
      includeFutureDates = true,
      includeNextSteps = true,
      includePreRepair = true,
    )
    assertEquals(4, tlWithNext.size)
    assertEquals(-1, tlWithNext[0].stageIndex)
    assertEquals("Trabajo previo", tlWithNext[0].statusLabel)
    assertEquals("28/11/2026", tlWithNext[0].dateDisplay)
    assertEquals("10.5%", tlWithNext[1].progressDisplayLabel)
    assertEquals("22.0%", tlWithNext[2].progressDisplayLabel)

    val tlNoNextNoPre = com.example.export.RepairProgressExcelExporter.buildTimelineRows(
      tasks = listOf(taskB),
      includeFutureDates = false,
      includeNextSteps = false,
      includePreRepair = false,
    )
    assertEquals(2, tlNoNextNoPre.size)
    assertEquals("", tlNoNextNoPre[0].nextStepsSummary)

    val logs = com.example.export.RepairProgressExcelExporter.buildCalendarLogEntries(
      tasks = listOf(taskB),
      includeFutureDates = false,
      includePreRepair = true,
    )
    assertEquals("Trabajos previos", logs.first().entryKind)
    assertEquals("28/11/2026", logs.first().date)
    assertEquals(0.035, logs.first().taskProgressRatio, 0.0001)
    assertEquals(
      false,
      com.example.export.RepairProgressExcelExporter.buildCalendarLogEntries(
        tasks = listOf(taskB),
        includeFutureDates = false,
        includePreRepair = false,
      ).any { it.entryKind == "Trabajos previos" }
    )

    val project = com.example.model.Project(
      id = "p_cal",
      name = "San Pedro",
      siteName = "Sur",
      code = "SP-1",
      projectType = com.example.model.ProjectType.REPARACION.name,
    )

    fun readZip(bytes: ByteArray): Map<String, String> {
      val map = linkedMapOf<String, String>()
      java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zis ->
        var entry = zis.nextEntry
        while (entry != null) {
          map[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
          entry = zis.nextEntry
        }
      }
      return map
    }

    val entriesFull = readZip(
      com.example.export.RepairProgressExcelExporter.buildWorkbookBytes(
        project = project,
        tasks = listOf(taskB, taskA),
        includeFutureDates = true,
        includeNextSteps = true,
        includeGanttSheet = true,
        includeCalendarSheet = true,
        includePreRepair = true,
        includeObservations = true,
      )
    )
    val workbookFull = entriesFull["xl/workbook.xml"]!!
    val sheet1Full = entriesFull["xl/worksheets/sheet1.xml"]!!
    val sheet2Full = entriesFull["xl/worksheets/sheet2.xml"]!!
    val sheet3Full = entriesFull["xl/worksheets/sheet3.xml"]!!

    assertEquals(true, workbookFull.contains("sheet name=\"Checklist\""))
    assertEquals(false, workbookFull.contains("Checklist Ejecutivo"))
    assertEquals(true, workbookFull.contains("Cronograma Gantt"))
    assertEquals(true, workbookFull.contains("Bitácora Diaria"))
    assertEquals(false, sheet1Full.contains("Generado:"))
    assertEquals(false, sheet2Full.contains("Generado:"))
    assertEquals(false, sheet3Full.contains("Generado:"))
    assertEquals(false, sheet1Full.contains("DÍAS CALENDARIO"))
    assertEquals(true, sheet1Full.contains("MATRIZ CHECKLIST DE PROCEDIMIENTOS"))
    assertEquals(true, sheet1Full.contains("% Avance a la Fecha"))
    assertEquals(false, sheet1Full.contains(">Cumplimiento<"))
    assertEquals(false, sheet1Full.contains(">% Paso<"))
    assertEquals(false, sheet1Full.contains(">Barra de Paso<"))
    assertEquals(true, sheet1Full.contains("Trabajos previos a la reparación"))
    assertEquals(true, sheet1Full.contains("◷ 01/12/2026"))
    assertEquals(true, sheet1Full.contains("✓ 02/12/2026"))
    assertEquals(true, sheet1Full.contains("✓ 04/12/2026"))
    assertEquals(true, sheet1Full.contains("◷ 04/12/2026"))
    assertEquals(true, sheet1Full.contains("◌ Tent. 20/12/2026"))
    assertEquals(true, sheet1Full.contains("0.0350"))
    assertEquals(true, sheet1Full.contains("0.1967"))
    assertEquals(true, sheet1Full.contains("0.2200"))
    assertEquals(true, sheet2Full.contains("0.1050"))
    assertEquals(true, sheet1Full.contains("MAX(0,MIN(10,ROUND("))
    assertEquals(true, sheet2Full.contains("MAX(0,MIN(10,ROUND("))
    assertEquals(true, sheet1Full.contains("REPT(&quot;█&quot;"))
    assertEquals(true, sheet1Full.contains("░░"))
    assertEquals(true, sheet1Full.contains("<conditionalFormatting"))
    assertEquals(true, sheet1Full.contains("type=\"dataBar\""))
    assertEquals(true, sheet1Full.contains("COUNTIF("))
    assertEquals(true, sheet1Full.contains("t=\"str\""))
    assertEquals(true, sheet1Full.contains("ETAPAS CUMPLIDAS POR PALA"))
    assertEquals(true, sheet1Full.contains("% AVANCE OFICIAL REPORTADO"))
    assertEquals(false, sheet1Full.contains("base etapas"))
    assertEquals(false, sheet1Full.contains("Incluye % calibrado"))
    assertEquals(true, sheet2Full.contains("CRONOGRAMA GANTT DE REPARACIÓN"))
    assertEquals(true, sheet2Full.contains("◆"))
    assertEquals(true, sheet2Full.contains("✓"))
    assertEquals(true, sheet3Full.contains("BITÁCORA DIARIA —"))

    val entriesNoPreNoObs = readZip(
      com.example.export.RepairProgressExcelExporter.buildWorkbookBytes(
        project = project,
        tasks = listOf(taskB),
        includeFutureDates = false,
        includeNextSteps = false,
        includeGanttSheet = true,
        includeCalendarSheet = true,
        includePreRepair = false,
        includeObservations = false,
      )
    )
    val sheet1Clean = entriesNoPreNoObs["xl/worksheets/sheet1.xml"]!!
    val sheet2Clean = entriesNoPreNoObs["xl/worksheets/sheet2.xml"]!!
    val sheet3Clean = entriesNoPreNoObs["xl/worksheets/sheet3.xml"]!!
    assertEquals(false, sheet1Clean.contains("Trabajos previos a la reparación"))
    assertEquals(false, sheet1Clean.contains("TRABAJOS PREVIOS"))
    assertEquals(false, sheet1Clean.contains("Observaciones del Paso"))
    assertEquals(false, sheet2Clean.contains("Observaciones y Días"))
    assertEquals(false, sheet3Clean.contains("Observación del Día"))
    assertEquals(false, sheet3Clean.contains("Armado de plataforma previa"))
    assertEquals(true, sheet1Clean.contains("0.0600"))
    assertEquals(true, sheet1Clean.contains("0.1050"))
    assertEquals(true, sheet1Clean.contains("0.2200"))

    val entriesChecklistOnly = readZip(
      com.example.export.RepairProgressExcelExporter.buildWorkbookBytes(
        project = project,
        tasks = listOf(taskB),
        includeFutureDates = false,
        includeNextSteps = false,
        includeGanttSheet = false,
        includeCalendarSheet = false,
        includePreRepair = false,
        includeObservations = false,
      )
    )
    assertEquals(true, entriesChecklistOnly.containsKey("xl/worksheets/sheet1.xml"))
    assertEquals(false, entriesChecklistOnly.containsKey("xl/worksheets/sheet2.xml"))
    assertEquals(false, entriesChecklistOnly.containsKey("xl/worksheets/sheet3.xml"))
    val sheet1Only = entriesChecklistOnly["xl/worksheets/sheet1.xml"]!!
    assertEquals(false, sheet1Only.contains("Gelcoat final"))
    assertEquals(false, sheet1Only.contains("20/12/2026"))

    val entriesTwoSheets = readZip(
      com.example.export.RepairProgressExcelExporter.buildWorkbookBytes(
        project = project,
        tasks = emptyList(),
        includeFutureDates = false,
        includeNextSteps = true,
        includeGanttSheet = true,
        includeCalendarSheet = false,
        includePreRepair = false,
        includeObservations = false,
      )
    )
    assertEquals(true, entriesTwoSheets.containsKey("xl/worksheets/sheet1.xml"))
    assertEquals(true, entriesTwoSheets.containsKey("xl/worksheets/sheet2.xml"))
    assertEquals(false, entriesTwoSheets.containsKey("xl/worksheets/sheet3.xml"))

    val dbf = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
    listOf(entriesFull, entriesNoPreNoObs, entriesChecklistOnly, entriesTwoSheets).forEach { entryMap ->
      entryMap.filterKeys { it.endsWith(".xml") || it.endsWith(".rels") }.forEach { (name, xml) ->
        val doc = dbf.newDocumentBuilder().parse(java.io.ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
        assertEquals(name, true, doc.documentElement != null)
      }
    }
  }

  @Test
  fun attendanceExemption_excludesOnlyExemptMemberAndPreservesGroupCrewAndReminders() {
    val project = com.example.model.Project(
      id = "p_group_ex",
      name = "Parque Eólico Norte",
      ownerEmail = "plat@acme.com",
      adminEmails = listOf("plat@acme.com"),
      memberEmails = listOf("plat@acme.com", "sup@acme.com", "tec1@acme.com", "tec2@acme.com"),
      attendanceExemptEmails = listOf("PLAT@ACME.COM"),
    )
    val profiles = listOf(
      com.example.model.WorkerProfile(email = "plat@acme.com", displayName = "Admin Plat", userCode = "ADM-01"),
      com.example.model.WorkerProfile(email = "sup@acme.com", displayName = "Supervisor", userCode = "SUP-01"),
      com.example.model.WorkerProfile(email = "tec1@acme.com", displayName = "Tecnico 1", userCode = "TEC-01"),
      com.example.model.WorkerProfile(email = "tec2@acme.com", displayName = "Tecnico 2", userCode = "TEC-02"),
    )
    val crew = com.example.model.predefinedProjectCrewMembers(
      project = project,
      extraMembers = listOf(
        com.example.model.CrewMember(email = "plat@acme.com", displayName = "Admin Plat", userCode = "ADM-01"),
      ),
      workerProfiles = profiles,
      requireValidFichaCode = true,
    )
    assertEquals(true, project.isAttendanceExempt("plat@acme.com"))
    assertEquals(false, project.isAttendanceExempt("sup@acme.com"))
    assertEquals(false, project.isAttendanceExempt("tec1@acme.com"))
    assertEquals(listOf("sup@acme.com", "tec1@acme.com", "tec2@acme.com"), crew.map { it.normalizedEmail })

    // Only projects where the user is neither muted nor exempt produce attendance reminders
    val reminderCfg = com.example.model.AttendanceReminderConfig(enabled = true)
    val activeProjectsForPlat = listOf(project).filter {
      !reminderCfg.isProjectMuted(it.id) && !it.isAttendanceExempt("plat@acme.com")
    }
    val activeProjectsForTec1 = listOf(project).filter {
      !reminderCfg.isProjectMuted(it.id) && !it.isAttendanceExempt("tec1@acme.com")
    }
    assertEquals(0, activeProjectsForPlat.size)
    assertEquals(listOf("p_group_ex"), activeProjectsForTec1.map { it.id })
  }

  @Test
  fun attendanceSettingsGeneralCalendarGroupingAndOfficialBodeguero_workAsExpected() {
    val defaultSettings = com.example.model.AttendanceMarkingSettings()
    assertEquals(true, defaultSettings.showViaje)
    assertEquals(true, defaultSettings.showCongreso)
    assertEquals(true, defaultSettings.showCurso)

    val hiddenSettings = com.example.model.AttendanceMarkingSettings(
      showViaje = false,
      showCongreso = false,
      showCurso = false,
    )
    assertEquals(
      listOf(
        com.example.model.AttendanceWorkType.PROYECTO,
        com.example.model.AttendanceWorkType.BODEGA,
      ),
      com.example.model.AttendanceWorkType.selectableTypesFor(
        isCorporateSolo = false,
        isBodegueroSolo = false,
        markingSettings = hiddenSettings,
      ),
    )
    assertEquals(
      listOf(
        com.example.model.AttendanceWorkType.PROYECTO,
        com.example.model.AttendanceWorkType.BODEGA,
      ),
      com.example.model.AttendanceWorkType.pastSelectableTypesFor(hiddenSettings),
    )
    assertEquals(
      false,
      com.example.model.AttendanceWorkType.OFICINA in com.example.model.AttendanceWorkType.selectableTypesFor(
        isCorporateSolo = false,
        isBodegueroSolo = false,
        includeProyecto = false,
      ),
    )

    val proj = com.example.model.Project(
      id = "p_disp",
      name = "Parque Norte",
      code = "PN-1",
      displaced = true,
      ownerEmail = "admin@acme.com",
      adminEmails = listOf("admin@acme.com"),
      supervisorEmails = listOf("sup@acme.com"),
      bodegueroEmails = listOf("bod@acme.com", "tempbod@acme.com"),
      memberEmails = listOf("admin@acme.com", "sup@acme.com", "bod@acme.com", "tempbod@acme.com", "tec@acme.com"),
      attendanceExemptEmails = listOf("admin@acme.com"),
    )
    val profiles = listOf(
      com.example.model.WorkerProfile(email = "admin@acme.com", displayName = "Admin", userCode = "ADM-1", role = com.example.model.CollaboratorRole.ADMIN.name, adminTier = com.example.model.AdminTier.PLATINUM.name),
      com.example.model.WorkerProfile(email = "sup@acme.com", displayName = "Sup", userCode = "SUP-1", role = com.example.model.CollaboratorRole.SUPERVISOR.name),
      com.example.model.WorkerProfile(email = "bod@acme.com", displayName = "Bod Oficial", userCode = "BOD-1", role = com.example.model.CollaboratorRole.BODEGUERO.name),
      com.example.model.WorkerProfile(email = "tempbod@acme.com", displayName = "Bod Temp", userCode = "TEC-2", role = com.example.model.CollaboratorRole.EDITOR.name, temporaryWarehouseKeeper = true),
      com.example.model.WorkerProfile(email = "tec@acme.com", displayName = "Tecnico", userCode = "TEC-1", role = com.example.model.CollaboratorRole.EDITOR.name),
    )

    assertEquals(true, com.example.model.isOfficialBodegueroMember(proj, "bod@acme.com", profiles))
    assertEquals(false, com.example.model.isOfficialBodegueroMember(proj, "tempbod@acme.com", profiles))
    assertEquals(false, com.example.model.isOfficialBodegueroMember(proj, "admin@acme.com", profiles))
    assertEquals(false, com.example.model.isOfficialBodegueroMember(proj, "tec@acme.com", profiles))

    val crewRecs = listOf(
      com.example.model.AttendanceRecord(
        id = "r_tec",
        projectId = "p_disp",
        projectName = "Parque Norte",
        projectCode = "PN-1",
        userEmail = "tec@acme.com",
        userName = "Tecnico",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        modality = com.example.model.AttendanceModality.NORMAL.name,
        dateKey = "2026-12-01",
        displayDate = "01/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        lunchTime = "13:00",
        exitTime = "18:00",
        markedByEmail = "sup@acme.com",
        markedAtMillis = 1000L,
      ),
      com.example.model.AttendanceRecord(
        id = "r_bod",
        projectId = "p_disp",
        projectName = "Parque Norte",
        projectCode = "PN-1",
        userEmail = "bod@acme.com",
        userName = "Bod Oficial",
        workType = com.example.model.AttendanceWorkType.BODEGA.name,
        modality = com.example.model.AttendanceModality.NORMAL.name,
        dateKey = "2026-12-01",
        displayDate = "01/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        lunchTime = "13:00",
        exitTime = "18:00",
        markedByEmail = "sup@acme.com",
        markedAtMillis = 1001L,
      ),
    )
    val grouped = com.example.model.groupAttendanceRecordsForHistory(crewRecs)
    assertEquals(1, grouped.size)
    assertEquals(true, grouped[0].isGroup)
    assertEquals(2, grouped[0].records.size)

    val stats = com.example.model.computeUserMonthlyProfileStats(
      allRecords = listOf(crewRecs[0]),
      monthKey = "2026-12",
      targetUserEmail = "tec@acme.com",
      targetDisplayName = "Tecnico",
      projects = listOf(proj),
      asOfDateKey = "2026-12-03",
    )
    val splitDay = stats.calendarDays.first { it.dayOfMonth == 2 }
    assertEquals(com.example.model.CalendarDayCategory.PROJECT_CASA_SPLIT, splitDay.category)
    assertEquals(3, stats.projectDaysCount)

    val pendingReqs = listOf(
      com.example.model.AttendanceApprovalRequest(
        id = "req_1",
        status = com.example.model.ApprovalStatus.PENDING.name,
        requestType = com.example.model.ApprovalRequestType.ENTRY.name,
        projectId = "p_disp",
        projectName = "Parque Norte",
        dateKey = "2026-12-01",
        targetUserEmail = "tempbod@acme.com",
        requesterEmail = "sup@acme.com",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        entryTime = "08:15",
      )
    )
    val overview = com.example.model.buildGeneralAttendanceDayOverview(
      dateKey = "2026-12-01",
      workerProfiles = profiles,
      projects = listOf(proj),
      allRecords = crewRecs,
      allApprovalRequests = pendingReqs,
    )
    assertEquals(
      listOf("bod@acme.com", "tec@acme.com", "tempbod@acme.com"),
      overview.markingMembers.map { it.email }.sorted(),
    )
    assertEquals(listOf("sup@acme.com"), overview.unmarkedMembers.map { it.email })

    val monthMap = com.example.model.buildGeneralCalendarMonthSummary(
      monthKey = "2026-12",
      workerProfiles = profiles,
      projects = listOf(proj),
      allRecords = crewRecs,
      allApprovalRequests = pendingReqs,
    )
    assertEquals(3, monthMap["2026-12-01"]?.markingCount)
    assertEquals(1, monthMap["2026-12-01"]?.pendingCount)
    assertEquals(1, monthMap["2026-12-01"]?.unmarkedCount)
  }

  @Test
  fun perUserMarkingSettings_disableAll_missingExit_andAssignedProjectResolution() {
    // 1. Per-user marking settings & "Desactivar para todos"
    val settings = com.example.model.AttendanceMarkingSettings(
      showViaje = true,
      showCongreso = true,
      showCurso = false,
      userSettings = mapOf(
        "juan@acme.com" to com.example.model.UserAttendanceMarkingSetting(
          showViaje = false,
          showCongreso = true,
          showCurso = true,
        )
      ),
    )
    assertEquals(false, settings.isWorkTypeEnabled(com.example.model.AttendanceWorkType.VIAJE, "juan@acme.com"))
    assertEquals(true, settings.isWorkTypeEnabled(com.example.model.AttendanceWorkType.CURSO, "juan@acme.com"))
    assertEquals(true, settings.isWorkTypeEnabled(com.example.model.AttendanceWorkType.VIAJE, "otro@acme.com"))
    assertEquals(false, settings.isWorkTypeEnabled(com.example.model.AttendanceWorkType.CURSO, "otro@acme.com"))

    val disabled = settings.disabledForAll(listOf("juan@acme.com", "otro@acme.com"))
    assertEquals(false, disabled.showViaje)
    assertEquals(false, disabled.showCongreso)
    assertEquals(false, disabled.showCurso)
    assertEquals(false, disabled.isWorkTypeEnabled(com.example.model.AttendanceWorkType.VIAJE, "juan@acme.com"))
    assertEquals(false, disabled.isWorkTypeEnabled(com.example.model.AttendanceWorkType.CURSO, "otro@acme.com"))

    // Global ("Todos") toggle updates propagate to existing per-user overrides
    val globalReEnabledViaje = disabled.withUserSetting(
      "",
      com.example.model.UserAttendanceMarkingSetting(showViaje = true, showCongreso = false, showCurso = false),
    )
    assertEquals(true, globalReEnabledViaje.showViaje)
    assertEquals(true, globalReEnabledViaje.isWorkTypeEnabled(com.example.model.AttendanceWorkType.VIAJE, "juan@acme.com"))
    assertEquals(false, globalReEnabledViaje.isWorkTypeEnabled(com.example.model.AttendanceWorkType.CONGRESO, "juan@acme.com"))

    // 2. hasMissingExit when entry exists without exit, cleared when exit is added
    val p = com.example.model.Project(
      id = "p_m1",
      name = "Parque Eolico Norte",
      memberEmails = listOf("juan@acme.com"),
      editorEmails = listOf("juan@acme.com"),
    )
    val corpProf = com.example.model.WorkerProfile(
      id = "wp_corp",
      email = "corp@acme.com",
      displayName = "Sofia Corp",
      role = "ADMIN",
      adminTier = "CORPORATE",
      userCode = "C-01",
    )
    val bodProf = com.example.model.WorkerProfile(
      id = "wp_bod",
      email = "bod@acme.com",
      displayName = "Luis Bod",
      role = "BODEGUERO",
      userCode = "B-01",
    )
    val juanProf = com.example.model.WorkerProfile(
      id = "wp_juan",
      email = "juan@acme.com",
      displayName = "Juan Tec",
      role = "EDITOR",
      userCode = "T-01",
      projectAssignments = listOf(com.example.model.WorkerProjectAssignment(projectId = "p_m1")),
    )
    val recs = listOf(
      com.example.model.AttendanceRecord(
        id = "r_no_exit",
        projectId = "p_m1",
        projectName = "Parque Eolico Norte",
        userEmail = "juan@acme.com",
        userName = "Juan Tec",
        dateKey = "2026-12-04",
        displayDate = "04/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "",
        workType = "PROYECTO",
      ),
      com.example.model.AttendanceRecord(
        id = "r_full",
        projectId = "p_m1",
        projectName = "Parque Eolico Norte",
        userEmail = "juan@acme.com",
        userName = "Juan Tec",
        dateKey = "2026-12-05",
        displayDate = "05/12/2026",
        monthKey = "2026-12",
        entryTime = "08:00",
        exitTime = "18:00",
        workType = "PROYECTO",
      ),
    )
    val stats = com.example.model.computeUserMonthlyProfileStats(
      allRecords = recs,
      monthKey = "2026-12",
      targetUserEmail = "juan@acme.com",
      targetDisplayName = "Juan Tec",
      projects = listOf(p),
      workerProfiles = listOf(juanProf),
      asOfDateKey = "2026-12-05",
    )
    assertEquals(true, stats.calendarDays.first { it.dayOfMonth == 4 }.hasMissingExit)
    assertEquals(false, stats.calendarDays.first { it.dayOfMonth == 5 }.hasMissingExit)

    // 3. Assigned project routing for technical, corporate, and bodeguero profiles
    val allProfs = listOf(juanProf, corpProf, bodProf)
    assertEquals(
      "p_m1",
      com.example.model.resolveAssignedProjectForAttendanceMember("juan@acme.com", "", listOf(p), allProfs),
    )
    assertEquals(
      com.example.model.STANDALONE_OFICINA_PROJECT_ID,
      com.example.model.resolveAssignedProjectForAttendanceMember("corp@acme.com", "", listOf(p), allProfs),
    )
    assertEquals(
      com.example.model.STANDALONE_BODEGA_PROJECT_ID,
      com.example.model.resolveAssignedProjectForAttendanceMember("bod@acme.com", "", listOf(p), allProfs),
    )
    val projWithCorpMember = p.copy(
      adminEmails = listOf("corp@acme.com"),
      memberEmails = listOf("juan@acme.com", "corp@acme.com"),
    )
    assertEquals(
      com.example.model.STANDALONE_OFICINA_PROJECT_ID,
      com.example.model.resolveAssignedProjectForAttendanceMember("corp@acme.com", "", listOf(projWithCorpMember), allProfs),
    )

    // 4. Corporate + temporaryWarehouseKeeper never gets PROYECTO and stays routed to OFICINA
    val corpTempBodProf = corpProf.copy(
      temporaryWarehouseKeeper = true,
      projectAssignments = listOf(com.example.model.WorkerProjectAssignment(projectId = "p_m1")),
    )
    assertEquals(
      com.example.model.STANDALONE_OFICINA_PROJECT_ID,
      com.example.model.resolveAssignedProjectForAttendanceMember(
        memberEmail = "corp@acme.com",
        preferredProjectId = "p_m1",
        activeProjects = listOf(projWithCorpMember),
        workerProfiles = listOf(juanProf, corpTempBodProf),
      ),
    )
    val pastTypesForCorp = com.example.model.AttendanceWorkType.pastSelectableTypesFor(
      markingSettings = settings,
      userEmail = "corp@acme.com",
      isCorporateSolo = true,
      isBodegueroSolo = false,
    )
    assertEquals(false, com.example.model.AttendanceWorkType.PROYECTO in pastTypesForCorp)
    assertEquals(true, com.example.model.AttendanceWorkType.OFICINA in pastTypesForCorp)
    assertEquals(true, com.example.model.AttendanceWorkType.VIAJE in pastTypesForCorp)
  }

  @Test
  fun configurableAttendanceApprover_gatesPlatinumSelfAndGoldWhilePreservingAdminManagement() {
    val platProfile = com.example.model.WorkerProfile(
      id = "wp_plat",
      email = "plat@acme.com",
      displayName = "Carlos Platinum",
      role = com.example.model.CollaboratorRole.ADMIN.name,
      adminTier = com.example.model.AdminTier.PLATINUM.name,
      canApproveAttendance = false,
    )
    val goldEnabled = com.example.model.WorkerProfile(
      id = "wp_gold1",
      email = "gold1@acme.com",
      displayName = "Ana Gold",
      role = com.example.model.CollaboratorRole.ADMIN.name,
      adminTier = com.example.model.AdminTier.NORMAL.name,
      canApproveAttendance = true,
    )
    val techProfile = com.example.model.WorkerProfile(
      id = "wp_tech",
      email = "tec@acme.com",
      displayName = "Pedro Tec",
      role = com.example.model.CollaboratorRole.EDITOR.name,
      canApproveAttendance = true,
    )

    assertEquals(true, platProfile.isEligibleAttendanceApprover)
    assertEquals(false, platProfile.resolvedCanApproveAttendance)
    assertEquals(true, goldEnabled.isEligibleAttendanceApprover)
    assertEquals(true, goldEnabled.resolvedCanApproveAttendance)
    assertEquals(false, techProfile.isEligibleAttendanceApprover)
    assertEquals(false, techProfile.resolvedCanApproveAttendance)

    val project = com.example.model.Project(
      id = "p_app_cfg",
      ownerId = "u_plat",
      ownerEmail = "plat@acme.com",
      adminEmails = listOf("plat@acme.com", "gold1@acme.com"),
      adminTiers = mapOf("plat@acme.com" to "PLATINUM", "gold1@acme.com" to "NORMAL"),
      memberEmails = listOf("plat@acme.com", "gold1@acme.com", "tec@acme.com"),
    )

    // When Platinum disables attendance approval on themselves, they keep Perfiles/Admin status but cannot approve attendance
    val platDisabledCaps = com.example.model.EffectiveUserCapabilities(
      realAdminTier = com.example.model.AdminTier.PLATINUM,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      effectiveAdminTier = com.example.model.AdminTier.PLATINUM,
      canApproveAttendance = false,
    )
    assertEquals(true, platDisabledCaps.isPlatinumEffective)
    assertEquals(true, platDisabledCaps.isNonCorporateAdmin)
    assertEquals(true, platDisabledCaps.canManageWorkerProfiles)
    assertEquals(false, platDisabledCaps.canApproveAllAttendanceRequests)
    assertEquals(false, platDisabledCaps.canApproveSupervisorInbox)
    assertEquals(true, project.isAdmin("plat@acme.com", "u_plat") && project.adminTierForEmail("plat@acme.com") != com.example.model.AdminTier.CORPORATE)
    assertEquals(false, project.isAdmin("plat@acme.com", "u_plat") && project.adminTierForEmail("plat@acme.com") != com.example.model.AdminTier.CORPORATE && platDisabledCaps.canApproveAttendance)

    // Gold with attendance approval enabled retains full approval rights
    val goldEnabledCaps = com.example.model.EffectiveUserCapabilities(
      realAdminTier = com.example.model.AdminTier.NORMAL,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      effectiveAdminTier = com.example.model.AdminTier.NORMAL,
      canApproveAttendance = true,
    )
    assertEquals(true, goldEnabledCaps.isNonCorporateAdmin)
    assertEquals(true, goldEnabledCaps.canApproveAllAttendanceRequests)
    assertEquals(true, project.isAdmin("gold1@acme.com", "u_gold") && project.adminTierForEmail("gold1@acme.com") != com.example.model.AdminTier.CORPORATE && goldEnabledCaps.canApproveAttendance)
  }

  @Test
  fun pendingPeerOrEditApprovalsSuppressShiftRemindersAndCompletedReleasesHidePrompt() {
    val profiles = listOf(
      com.example.model.WorkerProfile(
        id = "wp_luis",
        email = "luis@acme.com",
        displayName = "Luis Rojas",
        userCode = "TEC-42",
      ),
    )

    // 1. Companion submits PENDING ENTRY in the morning, user later submits PENDING EDIT_ATTENDANCE with exitTime
    val peerPendingEntry = com.example.model.AttendanceApprovalRequest(
      id = "req_entry_1",
      projectId = "p_norte",
      requesterEmail = "capataz@acme.com",
      targetUserEmail = "luis@acme.com",
      userCode = "TEC-42",
      dateKey = "2026-12-15",
      entryTime = "08:00",
      exitTime = "",
      workType = com.example.model.AttendanceWorkType.PROYECTO.name,
      requestType = com.example.model.ApprovalRequestType.ENTRY.name,
      status = com.example.model.ApprovalStatus.PENDING.name,
    )
    val pendingEditWithExit = com.example.model.AttendanceApprovalRequest(
      id = "req_edit_1",
      projectId = "p_norte",
      requesterEmail = "luis@acme.com",
      targetUserEmail = "luis@acme.com",
      dateKey = "2026-12-15",
      entryTime = "08:00",
      exitTime = "18:05",
      workType = com.example.model.AttendanceWorkType.PROYECTO.name,
      requestType = com.example.model.ApprovalRequestType.EDIT_ATTENDANCE.name,
      status = com.example.model.ApprovalStatus.PENDING.name,
    )

    val statusBothPending = com.example.model.resolveAttendanceDayReminderMarkStatus(
      dateKey = "2026-12-15",
      userId = "u_luis",
      userEmail = "luis@acme.com",
      allRecords = emptyList(),
      allApprovalRequests = listOf(peerPendingEntry, pendingEditWithExit),
      workerProfiles = profiles,
    )
    assertEquals(true, statusBothPending.hasEntryMarked)
    assertEquals(true, statusBothPending.hasExitMarked)
    assertEquals("p_norte", statusBothPending.matchedPendingProjectId)

    val reminderEval = com.example.model.evaluateAttendanceRemindersForDay(
      dateKey = "2026-12-15",
      nowMinuteOfDay = 18 * 60 + 20,
      scheduledWindow = (8 * 60) to (18 * 60),
      hasEntryMarked = statusBothPending.hasEntryMarked,
      hasExitMarked = statusBothPending.hasExitMarked,
      config = com.example.model.AttendanceReminderConfig(),
      firedOccurrenceKeys = emptySet(),
    )
    assertEquals(true, reminderEval.dueNotifications.isEmpty())

    // 2. Peer-submitted pending request matched solely by userCode still suppresses entry/exit reminders
    val peerCodeOnlyExit = com.example.model.AttendanceApprovalRequest(
      id = "req_code_only",
      projectId = "p_sur",
      requesterEmail = "capataz@acme.com",
      targetUserEmail = "",
      userCode = "TEC-42",
      dateKey = "2026-12-15",
      entryTime = "08:15",
      exitTime = "17:45",
      workType = com.example.model.AttendanceWorkType.PROYECTO.name,
      requestType = com.example.model.ApprovalRequestType.PAST_DATE.name,
      status = com.example.model.ApprovalStatus.PENDING.name,
    )
    val statusCodeMatched = com.example.model.resolveAttendanceDayReminderMarkStatus(
      dateKey = "2026-12-15",
      userId = "u_luis",
      userEmail = "luis@acme.com",
      allRecords = emptyList(),
      allApprovalRequests = listOf(peerCodeOnlyExit),
      workerProfiles = profiles,
    )
    assertEquals(true, statusCodeMatched.hasEntryMarked)
    assertEquals(true, statusCodeMatched.hasExitMarked)
    assertEquals("p_sur", statusCodeMatched.matchedPendingProjectId)

    // 3. AppReleaseInfo.shouldShowPrompt hides already-installed / completed mandatory or optional releases,
    //    and handles semantic version names when versionCode matches
    val release = com.example.model.AppReleaseInfo(
      latestVersionCode = 5,
      latestVersionName = "1.4",
      apkDownloadUrl = "https://github.com/org/repo/releases/download/v1.4/app.apk",
      mandatory = true,
      publishedAtMillis = 1765800000000L,
    )
    assertEquals(
      true,
      release.shouldShowPrompt(installedVersionCode = 4, installedVersionName = "1.3"),
    )
    assertEquals(
      false,
      release.shouldShowPrompt(installedVersionCode = 5, installedVersionName = "1.4"),
    )
    assertEquals(
      false,
      release.shouldShowPrompt(
        installedVersionCode = 4,
        installedVersionName = "1.3",
        completedReleaseKey = release.releaseKey(),
      ),
    )
    val sameCodePointRelease = release.copy(latestVersionCode = 5, latestVersionName = "1.5")
    assertEquals(
      true,
      sameCodePointRelease.shouldShowPrompt(installedVersionCode = 5, installedVersionName = "1.4"),
    )
  }

  @Test
  fun inventoryOverhaul_roleGates_dailySheetParsing_andCustomizableExcelChecklist() {
    val projGold = com.example.model.Project(
      id = "p_gold",
      name = "Parque Chiloé",
      code = "PC-01",
      ownerId = "u_plat",
      ownerEmail = "plat@acme.com",
      adminEmails = listOf("plat@acme.com", "gold@acme.com", "corp@acme.com"),
      adminTiers = mapOf(
        "plat@acme.com" to "PLATINUM",
        "gold@acme.com" to "NORMAL",
        "corp@acme.com" to "CORPORATE",
      ),
      bodegueroEmails = listOf("bod@acme.com"),
      supervisorEmails = listOf("sup@acme.com"),
      editorEmails = listOf("tec@acme.com"),
      memberEmails = listOf(
        "plat@acme.com",
        "gold@acme.com",
        "corp@acme.com",
        "bod@acme.com",
        "sup@acme.com",
        "tec@acme.com",
        "view@acme.com",
      ),
    )
    val projOther = com.example.model.Project(
      id = "p_other",
      name = "Parque Otro",
      code = "PO-02",
      ownerId = "u_plat",
      ownerEmail = "plat@acme.com",
      adminEmails = listOf("plat@acme.com"),
      adminTiers = mapOf("plat@acme.com" to "PLATINUM"),
      memberEmails = listOf("plat@acme.com", "tec@acme.com"),
    )
    val allProjs = listOf(projGold, projOther)

    // 1. Direct project entry ONLY for Bodeguero, Platinum, and Gold (in Gold's own projects)
    val platCaps = com.example.model.EffectiveUserCapabilities(
      realAdminTier = com.example.model.AdminTier.PLATINUM,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      effectiveAdminTier = com.example.model.AdminTier.PLATINUM,
    )
    val bodCaps = com.example.model.EffectiveUserCapabilities(
      isBodegueroEffective = true,
      isOfficialBodeguero = true,
    )
    val goldCaps = com.example.model.EffectiveUserCapabilities(
      realAdminTier = com.example.model.AdminTier.NORMAL,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      effectiveAdminTier = com.example.model.AdminTier.NORMAL,
    )
    val corpCaps = com.example.model.EffectiveUserCapabilities(
      realAdminTier = com.example.model.AdminTier.CORPORATE,
      isAnyAdminReal = true,
      isAnyAdminEffective = true,
      effectiveAdminTier = com.example.model.AdminTier.CORPORATE,
    )
    val supCaps = com.example.model.EffectiveUserCapabilities(
      isAnySupervisorEffective = true,
    )
    val tecCaps = com.example.model.EffectiveUserCapabilities()

    assertEquals(true, com.example.model.resolveInventoryAccessProfile(allProjs, platCaps, "plat@acme.com", "u_plat").canDirectProjectEntry)
    assertEquals(true, com.example.model.canDirectProjectEntryOnProject(projGold, platCaps, "plat@acme.com", "u_plat"))
    assertEquals(true, com.example.model.canDirectProjectEntryOnProject(projOther, platCaps, "plat@acme.com", "u_plat"))

    assertEquals(true, com.example.model.resolveInventoryAccessProfile(allProjs, bodCaps, "bod@acme.com", "u_bod").canDirectProjectEntry)
    assertEquals(true, com.example.model.canDirectProjectEntryOnProject(projGold, bodCaps, "bod@acme.com", "u_bod"))

    assertEquals(true, com.example.model.resolveInventoryAccessProfile(allProjs, goldCaps, "gold@acme.com", "u_gold").canDirectProjectEntry)
    assertEquals(true, com.example.model.canDirectProjectEntryOnProject(projGold, goldCaps, "gold@acme.com", "u_gold"))
    assertEquals(false, com.example.model.canDirectProjectEntryOnProject(projOther, goldCaps, "gold@acme.com", "u_gold"))

    assertEquals(false, com.example.model.resolveInventoryAccessProfile(allProjs, corpCaps, "corp@acme.com", "u_corp").canDirectProjectEntry)
    assertEquals(false, com.example.model.canDirectProjectEntryOnProject(projGold, corpCaps, "corp@acme.com", "u_corp"))
    assertEquals(false, com.example.model.resolveInventoryAccessProfile(allProjs, supCaps, "sup@acme.com", "u_sup").canDirectProjectEntry)
    assertEquals(false, com.example.model.canDirectProjectEntryOnProject(projGold, supCaps, "sup@acme.com", "u_sup"))
    assertEquals(false, com.example.model.resolveInventoryAccessProfile(allProjs, tecCaps, "tec@acme.com", "u_tec").canDirectProjectEntry)
    assertEquals(false, com.example.model.canDirectProjectEntryOnProject(projGold, tecCaps, "tec@acme.com", "u_tec"))

    // 2. Core-Tec 37-item template & multi-line parser
    assertEquals(37, com.example.model.BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE.items.size)
    val parsed = com.example.model.parseQuickConsumableTextLines("Peel ply 450mm | MTS\nDuko | C/U\nGuante Multiflex | PAR\nKit Top Coat | KIT")
    assertEquals(4, parsed.size)
    assertEquals("m", parsed[0].unit)
    assertEquals("Unid", parsed[1].unit)
    assertEquals("Par", parsed[2].unit)
    assertEquals("set", parsed[3].unit)

    // 3. Customizable InventoryExcelExporter checklist options & project scope
    val nowMs = 1796500000000L
    val bytes = com.example.export.InventoryExcelExporter.buildWorkbookBytes(
      inventoryItems = listOf(
        com.example.model.InventoryItem(id = "w1", name = "Resina", quantity = 5.0, unit = "Unid"),
        com.example.model.InventoryItem(id = "w2", name = "Agotado", quantity = 0.0, unit = "Unid"),
      ),
      inventoryMovements = listOf(
        com.example.model.InventoryMovement(
          id = "m1",
          movementType = com.example.model.InventoryMovementType.EGRESO.name,
          movementReason = com.example.model.InventoryEgresoReason.VENTA.name,
          itemName = "Resina",
          quantity = 2.0,
          unit = "Unid",
          projectId = "p_gold",
          projectName = "Parque Chiloé",
          documentRef = "FAC-100",
          counterparty = "Cliente A",
          createdAtMillis = nowMs,
        ),
        com.example.model.InventoryMovement(
          id = "m2",
          movementType = com.example.model.InventoryMovementType.INGRESO.name,
          movementReason = com.example.model.InventoryIngresoReason.COMPRA.name,
          itemName = "Resina",
          quantity = 4.0,
          unit = "Unid",
          projectId = "p_other",
          projectName = "Parque Otro",
          createdAtMillis = nowMs,
        ),
      ),
      projectInventoryItems = listOf(
        com.example.model.ProjectInventoryItem(
          id = "pi1",
          projectId = "p_gold",
          projectName = "Parque Chiloé",
          name = "Duko",
          quantity = 3.0,
          unit = "Unid",
          originType = com.example.model.ProjectInventoryOrigin.BODEGA_SIN_DESCUENTO.name,
          documentRef = "GUIA-77",
          supplierName = "Bodega Central",
          reconciledWithWarehouse = false,
        ),
      ),
      consumableLists = listOf(
        com.example.model.ConsumableList(
          id = "cl1",
          projectId = "p_gold",
          projectName = "Parque Chiloé",
          turbineNumber = "WTG-01",
          name = "Consumos Pala A",
          items = listOf(
            com.example.model.ConsumableListLineItem(
              id = "li1",
              name = "Peel ply 450mm",
              unit = "m",
              logs = listOf(
                com.example.model.ConsumableUsageEntry(
                  id = "lg1",
                  dateKey = "2026-12-15",
                  quantity = 12.0,
                  processName = "Laminación",
                ),
              ),
            ),
          ),
        ),
      ),
      projects = allProjs,
      options = com.example.model.InventoryExcelExportOptions(
        includeSummary = false,
        includeWarehouseStock = true,
        includeZeroStockItems = false,
        includeMovements = true,
        movementsLast30DaysOnly = false,
        includeProjectInventory = true,
        includeConsumables = true,
        selectedProjectId = "p_gold",
      ),
      nowMillis = nowMs,
    )

    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    val workbookXml = entries["xl/workbook.xml"] ?: ""
    assertEquals(false, workbookXml.contains("Resumen Ejecutivo"))
    assertEquals(true, workbookXml.contains("Bodega Central"))
    assertEquals(true, workbookXml.contains("Movimientos"))
    assertEquals(true, workbookXml.contains("Inventario Proyectos"))
    assertEquals(true, workbookXml.contains("Planilla Consumibles"))

    val allSheetsXml = entries.filterKeys { it.startsWith("xl/worksheets/") }.values.joinToString("\n")
    assertEquals(false, allSheetsXml.contains("Agotado"))
    assertEquals(true, allSheetsXml.contains("FAC-100"))
    assertEquals(false, allSheetsXml.contains("Parque Otro"))
    assertEquals(true, allSheetsXml.contains("GUIA-77"))
    assertEquals(true, allSheetsXml.contains("Peel ply 450mm"))
  }

  @Test
  fun attendanceApproverDisplay_andExcelExporter_rendersApprovedByColumn() {
    val goldProfile = com.example.model.WorkerProfile(
      id = "wp_gold",
      email = "gold@acme.com",
      displayName = "Andrés Gold",
      role = com.example.model.CollaboratorRole.ADMIN.name,
      adminTier = com.example.model.AdminTier.NORMAL.name,
    )
    val platinumProfile = com.example.model.WorkerProfile(
      id = "wp_plat",
      email = "plat@acme.com",
      displayName = "Sofia Platinum",
      role = com.example.model.CollaboratorRole.ADMIN.name,
      adminTier = com.example.model.AdminTier.PLATINUM.name,
    )
    val directRecord = com.example.model.AttendanceRecord(
      id = "rec_direct",
      userId = "u_corp",
      userEmail = "eyubith@acme.com",
      userName = "Eyubith Solano",
      markedByEmail = "eyubith@acme.com",
      markedByName = "Eyubith Solano",
      approvedByEmail = "plat@acme.com",
      approvedByName = "",
      projectId = com.example.model.STANDALONE_OFICINA_PROJECT_ID,
      projectName = "Oficina",
      workType = com.example.model.AttendanceWorkType.OFICINA.name,
      dateKey = "2026-12-16",
      displayDate = "16/12/2026",
      monthKey = "2026-12",
      entryTime = "09:09",
      exitTime = "18:00",
    )
    val legacyRecord = com.example.model.AttendanceRecord(
      id = "rec_legacy",
      userId = "u_bod",
      userEmail = "bodega@acme.com",
      userName = "Luis Bodega",
      markedByEmail = "bodega@acme.com",
      markedByName = "Luis Bodega",
      projectId = com.example.model.STANDALONE_BODEGA_PROJECT_ID,
      projectName = "Bodega",
      workType = com.example.model.AttendanceWorkType.BODEGA.name,
      dateKey = "2026-12-15",
      displayDate = "15/12/2026",
      monthKey = "2026-12",
      entryTime = "08:00",
      exitTime = "17:30",
    )
    val legacyApproval = com.example.model.AttendanceApprovalRequest(
      id = "req_legacy",
      projectId = com.example.model.STANDALONE_BODEGA_PROJECT_ID,
      status = com.example.model.ApprovalStatus.APPROVED.name,
      targetRecordId = "rec_legacy",
      targetUserEmail = "bodega@acme.com",
      dateKey = "2026-12-15",
      resolvedByEmail = "gold@acme.com",
      resolvedByName = "Gold",
      resolvedAtMillis = 1797300000000L,
    )

    assertEquals(
      "Sofia Platinum",
      com.example.model.resolveAttendanceApproverDisplay(
        record = directRecord,
        workerProfiles = listOf(goldProfile, platinumProfile),
      ),
    )
    assertEquals(
      "Andrés Gold",
      com.example.model.resolveAttendanceApproverDisplay(
        record = legacyRecord,
        approvalRequests = listOf(legacyApproval),
        workerProfiles = listOf(goldProfile, platinumProfile),
      ),
    )
    assertEquals(
      "—",
      com.example.model.resolveAttendanceApproverDisplay(
        record = legacyRecord,
        approvalRequests = emptyList(),
        workerProfiles = listOf(goldProfile, platinumProfile),
      ),
    )

    val bytes = com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
      records = listOf(directRecord, legacyRecord),
      workerProfiles = listOf(goldProfile, platinumProfile),
      approvalRequests = listOf(legacyApproval),
      asOfDateKey = "2026-12-16",
    )
    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    val sheet1 = entries["xl/worksheets/sheet1.xml"] ?: ""
    assertEquals(true, sheet1.contains("Aprobado por"))
    assertEquals(true, sheet1.contains("Sofia Platinum"))
    assertEquals(true, sheet1.contains("Andrés Gold"))
  }

  @Test
  fun attendanceMarkingSettings_showOficina_and_adminWorkTypeSelection() {
    val defaults = com.example.model.AttendanceMarkingSettings()
    assertEquals(true, defaults.showOficina)
    assertEquals(true, defaults.isWorkTypeEnabled(com.example.model.AttendanceWorkType.OFICINA, "gold@acme.com"))

    // Non-corporate admin (Gold/Platinum) sees OFICINA when includeOficina = true; Técnico/Supervisor do not
    val adminSelectable = com.example.model.AttendanceWorkType.selectableTypesFor(
      isCorporateSolo = false,
      isBodegueroSolo = false,
      includeProyecto = true,
      markingSettings = defaults,
      userEmail = "gold@acme.com",
      includeOficina = true,
    )
    assertEquals(true, adminSelectable.contains(com.example.model.AttendanceWorkType.OFICINA))
    assertEquals(
      listOf(
        com.example.model.AttendanceWorkType.PROYECTO,
        com.example.model.AttendanceWorkType.OFICINA,
        com.example.model.AttendanceWorkType.BODEGA,
        com.example.model.AttendanceWorkType.VIAJE,
        com.example.model.AttendanceWorkType.CURSO,
        com.example.model.AttendanceWorkType.CONGRESO,
      ),
      adminSelectable,
    )

    val techSelectable = com.example.model.AttendanceWorkType.selectableTypesFor(
      isCorporateSolo = false,
      isBodegueroSolo = false,
      includeProyecto = true,
      markingSettings = defaults,
      userEmail = "tec@acme.com",
      includeOficina = false,
    )
    assertEquals(false, techSelectable.contains(com.example.model.AttendanceWorkType.OFICINA))

    // Per-user toggle disables OFICINA for a specific Gold user without affecting others
    val perUser = defaults.withUserSetting(
      "gold@acme.com",
      com.example.model.UserAttendanceMarkingSetting(
        showViaje = true,
        showCongreso = true,
        showCurso = true,
        showOficina = false,
      ),
    )
    assertEquals(false, perUser.isWorkTypeEnabled(com.example.model.AttendanceWorkType.OFICINA, "gold@acme.com"))
    assertEquals(true, perUser.isWorkTypeEnabled(com.example.model.AttendanceWorkType.OFICINA, "plat@acme.com"))
    assertEquals(
      false,
      com.example.model.AttendanceWorkType.pastSelectableTypesFor(
        markingSettings = perUser,
        userEmail = "gold@acme.com",
        isCorporateSolo = false,
        isBodegueroSolo = false,
        includeOficina = true,
      ).contains(com.example.model.AttendanceWorkType.OFICINA),
    )

    // disabledForAll turns off showOficina globally and for known emails
    val allDisabled = defaults.disabledForAll(listOf("gold@acme.com", "corp@acme.com"))
    assertEquals(false, allDisabled.showOficina)
    assertEquals(false, allDisabled.isWorkTypeEnabled(com.example.model.AttendanceWorkType.OFICINA, "corp@acme.com"))
  }

  @Test
  fun consumables_assignableScope_and_totalConsumed_withAssignedStages() {
    val cleanProject = com.example.model.Project(
      id = "p_clean",
      name = "Limpieza Norte",
      projectType = ProjectType.LIMPIEZA.name,
    )
    val cleanTasks = listOf(
      ProjectTask(
        id = "t1",
        title = "WTG-01",
        stages = listOf(TaskStage(stageId = "s1", name = "Hub Exterior")),
      ),
    )
    val cleanScope = com.example.model.resolveConsumableAssignableScope(cleanProject, cleanTasks)
    assertEquals("Partes de la turbina", cleanScope.categoryTitle)
    assertEquals("Parte", cleanScope.itemSingular)
    assertEquals(true, cleanScope.options.contains("Hub Exterior"))
    assertEquals(true, cleanScope.options.any { it.contains("Pala") || it.contains("Nacelle") })

    val repairProject = com.example.model.Project(
      id = "p_rep",
      name = "Reparación Sur",
      projectType = ProjectType.REPARACION.name,
    )
    val repairTasks = listOf(
      ProjectTask(
        id = "t2",
        title = "WTG-02 · Pala A",
        stages = listOf(TaskStage(stageId = "r1", name = "Inspección Láser")),
      ),
    )
    val repairScope = com.example.model.resolveConsumableAssignableScope(repairProject, repairTasks)
    assertEquals("Etapas de reparación", repairScope.categoryTitle)
    assertEquals("Etapa", repairScope.itemSingular)
    assertEquals(true, repairScope.options.contains("Inspección Láser"))

    val fallbackScope = com.example.model.resolveConsumableAssignableScope(null, emptyList())
    assertEquals("Etapas / Procesos", fallbackScope.categoryTitle)

    val entryWithStages = com.example.model.ConsumableUsageEntry(
      id = "u1",
      dateKey = "2026-12-17",
      quantity = 4.5,
      unit = "m",
      assignedStages = listOf("Laminado", " Laminado ", "Infusión"),
    )
    assertEquals(listOf("Laminado", "Infusión"), entryWithStages.resolvedAssignedLabels)
    val entryMap = entryWithStages.toMap()
    assertEquals("Laminado · Infusión", entryMap["processName"])

    val lineItem = com.example.model.ConsumableListLineItem(
      id = "li1",
      name = "Peel ply",
      unit = "m",
      assignedStages = listOf("Laminado", "Acabado"),
      logs = listOf(
        entryWithStages,
        com.example.model.ConsumableUsageEntry(id = "u2", dateKey = "2026-12-18", quantity = 3.0, unit = "m"),
      ),
    )
    assertEquals(7.5, lineItem.totalConsumed, 0.001)
    assertEquals(listOf("Laminado", "Acabado"), lineItem.resolvedAssignedStages)
    assertEquals(listOf("Laminado", "Acabado"), lineItem.toMap()["assignedStages"])
  }

  @Test
  fun expenseReport_modelsAndExactExcelExporterWithHiddenColDAndSignature() {
    assertEquals(
      listOf(
        "Alimentación",
        "Alojamiento",
        "Combustible",
        "Peajes y estacionamiento",
        "Transporte / pasajes",
        "Materiales y herramientas",
        "Insumos de oficina",
        "Otros",
      ),
      com.example.model.ExpenseCategory.entries.map { it.label },
    )
    assertEquals(
      com.example.model.ExpenseCategory.INSUMOS_OFICINA,
      com.example.model.ExpenseCategory.fromRaw("indumos de oficina"),
    )

    val report = com.example.model.ExpenseReport(
      id = "exp_1",
      userId = "u1",
      userEmail = "juan@acme.cl",
      workerName = "Juan Pérez",
      workerRut = "12.345.678-9",
      workerRole = "Técnico",
      projectName = "Parque Chiloé",
      periodFrom = "2026-12-01",
      periodTo = "2026-12-15",
      submissionDate = "2026-12-16",
      advanceAmount = 50000.0,
      includeSignature = true,
      items = listOf(
        com.example.model.ExpenseReportItem(
          id = "i1",
          date = "2026-12-05",
          docType = "Boleta",
          docNumber = "987654",
          vendor = "Copec Ruta 5",
          category = "Combustible",
          description = "Carga diésel camioneta",
          amount = 45000.0,
          hasReceipt = true,
        ),
        com.example.model.ExpenseReportItem(
          id = "i2",
          date = "2026-12-06",
          docType = "Factura",
          docNumber = "F-2026",
          vendor = "Ferretería Sur",
          category = "Materiales y herramientas",
          description = "Guantes y pernos",
          amount = 20000.0,
          hasReceipt = true,
        ),
      ),
    )

    assertEquals(65000.0, report.computedTotal, 0.001)
    assertEquals(15000.0, report.differenceAmount, 0.001)
    assertEquals("Saldo a reembolsar al trabajador", report.differenceLabel)
    assertEquals(45000.0, report.categoryTotals()[com.example.model.ExpenseCategory.COMBUSTIBLE] ?: 0.0, 0.001)
    assertEquals(20000.0, report.categoryTotals()[com.example.model.ExpenseCategory.MATERIALES_HERRAMIENTAS] ?: 0.0, 0.001)

    val subject = com.example.model.buildExpenseReportEmailSubject(report, "Rendición de Gastos")
    assertEquals(true, subject.contains("Juan Pérez") && subject.contains("Parque Chiloé") && subject.contains("16-12-2026"))
    val body = com.example.model.buildExpenseReportEmailBody(report)
    assertEquals(true, body.contains("$65,000") && body.contains("$50,000") && body.contains("Combustible"))

    // 1x1 valid PNG data URL for signature embedding verification
    val samplePngDataUrl =
      "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
    val pngBytes = com.example.export.ExpenseReportExcelExporter.decodePngDataUrl(samplePngDataUrl)
    assertEquals(true, pngBytes != null && pngBytes.size > 8)

    val xlsxBytes = com.example.export.ExpenseReportExcelExporter.buildWorkbookBytes(
      report = report,
      signaturePngBytes = pngBytes,
    )
    val entries = linkedMapOf<String, ByteArray>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
      var e = zis.nextEntry
      while (e != null) {
        entries[e.name] = zis.readBytes()
        e = zis.nextEntry
      }
    }
    val sheetXml = entries["xl/worksheets/sheet1.xml"]?.toString(Charsets.UTF_8).orEmpty()
    val workbookXml = entries["xl/workbook.xml"]?.toString(Charsets.UTF_8).orEmpty()
    assertEquals(true, workbookXml.contains("Rendición de Gastos"))
    // Column D (min="4" max="4") MUST be hidden while still storing docNumber
    assertEquals(true, sheetXml.contains("min=\"4\" max=\"4\"") && sheetXml.contains("hidden=\"1\""))
    assertEquals(true, sheetXml.contains("987654"))
    assertEquals(true, sheetXml.contains("F-2026"))
    assertEquals(true, sheetXml.contains("RENDICIÓN DE GASTOS – BOLETAS Y DOCUMENTOS"))
    assertEquals(true, sheetXml.contains("SUM(H12:H36)"))
    assertEquals(true, sheetXml.contains("SUMIF(\$F\$12:\$F\$36"))
    assertEquals(true, sheetXml.contains("Insumos de oficina"))
    assertEquals(true, sheetXml.contains("Peajes y estacionamiento"))
    assertEquals(true, sheetXml.contains("Firma del trabajador"))
    assertEquals(true, entries.containsKey("xl/media/image1.png"))
    assertEquals(true, entries.containsKey("xl/drawings/drawing1.xml"))
    assertEquals(true, entries.containsKey("xl/drawings/_rels/drawing1.xml.rels"))
    assertEquals(true, entries.containsKey("xl/worksheets/_rels/sheet1.xml.rels"))
  }

  @Test
  fun expenseReport_superiorResolution_docNumberToggle_andDualSignatureExcel() {
    // 1. Platinum toggle for N° de boleta/documento in form only
    val defaultCfg = com.example.model.WorkspaceExpenseSettings()
    assertEquals(true, defaultCfg.showDocNumberInForm)
    val hiddenCfg = defaultCfg.copy(showDocNumberInForm = false)
    assertEquals(false, hiddenCfg.showDocNumberInForm)

    val platProfile = com.example.model.WorkerProfile(
      id = "wp_plat",
      email = "plat@acme.cl",
      displayName = "Sofia Platinum",
      role = com.example.model.CollaboratorRole.ADMIN.name,
      adminTier = com.example.model.AdminTier.PLATINUM.name,
    )
    val goldProfile = com.example.model.WorkerProfile(
      id = "wp_gold",
      email = "gold@acme.cl",
      displayName = "Andrés Gold",
      role = com.example.model.CollaboratorRole.ADMIN.name,
      adminTier = com.example.model.AdminTier.NORMAL.name,
    )
    val corpProfile = com.example.model.WorkerProfile(
      id = "wp_corp",
      email = "corp@acme.cl",
      displayName = "Lucía Corporativa",
      role = com.example.model.CollaboratorRole.ADMIN.name,
      adminTier = com.example.model.AdminTier.CORPORATE.name,
    )
    val supProfile = com.example.model.WorkerProfile(
      id = "wp_sup",
      email = "sup@acme.cl",
      displayName = "Marco Supervisor",
      role = com.example.model.CollaboratorRole.SUPERVISOR.name,
    )
    val sup2Profile = com.example.model.WorkerProfile(
      id = "wp_sup2",
      email = "sup2@acme.cl",
      displayName = "Elena Supervisora",
      role = com.example.model.CollaboratorRole.SUPERVISOR.name,
    )
    val tecProfile = com.example.model.WorkerProfile(
      id = "wp_tec",
      email = "tec@acme.cl",
      displayName = "Carlos Técnico",
      role = com.example.model.CollaboratorRole.EDITOR.name,
    )
    val bodProfile = com.example.model.WorkerProfile(
      id = "wp_bod",
      email = "bod@acme.cl",
      displayName = "Pedro Bodeguero",
      role = com.example.model.CollaboratorRole.BODEGUERO.name,
    )
    val allProfiles = listOf(platProfile, goldProfile, corpProfile, supProfile, sup2Profile, tecProfile, bodProfile)
    val adminsCfg = com.example.model.WorkspaceAdminsConfig(
      approverEmails = listOf("plat@acme.cl", "gold@acme.cl"),
      platinumEmails = listOf("plat@acme.cl"),
    )

    val projectWithSupervisor = com.example.model.Project(
      id = "p_sup",
      ownerEmail = "plat@acme.cl",
      name = "Parque Eólico Norte",
      adminEmails = listOf("plat@acme.cl", "gold@acme.cl", "corp@acme.cl"),
      supervisorEmails = listOf("sup@acme.cl"),
      editorEmails = listOf("tec@acme.cl"),
      bodegueroEmails = listOf("bod@acme.cl"),
      memberEmails = listOf("plat@acme.cl", "gold@acme.cl", "corp@acme.cl", "sup@acme.cl", "tec@acme.cl", "bod@acme.cl"),
    )
    val projectWithoutSupervisor = com.example.model.Project(
      id = "p_no_sup",
      ownerEmail = "plat@acme.cl",
      name = "Parque Sin Supervisor",
      adminEmails = listOf("plat@acme.cl", "gold@acme.cl", "corp@acme.cl"),
      supervisorEmails = emptyList(),
      editorEmails = listOf("tec@acme.cl"),
      bodegueroEmails = listOf("bod@acme.cl"),
      memberEmails = listOf("plat@acme.cl", "gold@acme.cl", "corp@acme.cl", "tec@acme.cl", "bod@acme.cl"),
    )

    // 2. Technician with project supervisor -> sees ONLY project supervisor(s), no fallback, no self
    val tecWithSup = com.example.model.resolveExpenseSuperiorCandidates(
      currentUserEmail = "tec@acme.cl",
      currentUserUid = "u_tec",
      effectiveRole = com.example.model.CollaboratorRole.EDITOR,
      effectiveAdminTier = null,
      isBodegueroEffective = false,
      selectedProject = projectWithSupervisor,
      allProjects = listOf(projectWithSupervisor, projectWithoutSupervisor),
      workerProfiles = allProfiles,
      workspaceAdminsConfig = adminsCfg,
    )
    assertEquals(true, tecWithSup.isWorkerOrWarehouse)
    assertEquals(false, tecWithSup.usedAdminFallback)
    assertEquals(listOf("sup@acme.cl"), tecWithSup.candidates.map { it.email })

    // 3. Bodeguero without project supervisor -> falls back to Administrativos (Plat/Gold/Corp), never self
    val bodFallback = com.example.model.resolveExpenseSuperiorCandidates(
      currentUserEmail = "bod@acme.cl",
      currentUserUid = "u_bod",
      effectiveRole = com.example.model.CollaboratorRole.BODEGUERO,
      effectiveAdminTier = null,
      isBodegueroEffective = true,
      selectedProject = projectWithoutSupervisor,
      allProjects = listOf(projectWithSupervisor, projectWithoutSupervisor),
      workerProfiles = allProfiles,
      workspaceAdminsConfig = adminsCfg,
    )
    assertEquals(true, bodFallback.isWorkerOrWarehouse)
    assertEquals(true, bodFallback.usedAdminFallback)
    assertEquals(false, bodFallback.candidates.any { it.email == "bod@acme.cl" })
    assertEquals(true, bodFallback.candidates.any { it.email == "plat@acme.cl" })
    assertEquals(true, bodFallback.candidates.any { it.email == "gold@acme.cl" })
    assertEquals(true, bodFallback.candidates.any { it.email == "corp@acme.cl" })

    // 4. Supervisor or Admin -> sees Admins + other Supervisores, NEVER self
    val supSelfExcluded = com.example.model.resolveExpenseSuperiorCandidates(
      currentUserEmail = "sup@acme.cl",
      currentUserUid = "u_sup",
      effectiveRole = com.example.model.CollaboratorRole.SUPERVISOR,
      effectiveAdminTier = null,
      isBodegueroEffective = false,
      selectedProject = projectWithSupervisor,
      allProjects = listOf(projectWithSupervisor),
      workerProfiles = allProfiles,
      workspaceAdminsConfig = adminsCfg,
    )
    assertEquals(false, supSelfExcluded.isWorkerOrWarehouse)
    assertEquals(false, supSelfExcluded.candidates.any { it.email == "sup@acme.cl" })
    assertEquals(true, supSelfExcluded.candidates.any { it.email == "plat@acme.cl" })

    val platSelfExcluded = com.example.model.resolveExpenseSuperiorCandidates(
      currentUserEmail = "plat@acme.cl",
      currentUserUid = "u_plat",
      effectiveRole = com.example.model.CollaboratorRole.ADMIN,
      effectiveAdminTier = com.example.model.AdminTier.PLATINUM,
      isBodegueroEffective = false,
      selectedProject = projectWithSupervisor,
      allProjects = listOf(projectWithSupervisor),
      workerProfiles = allProfiles,
      workspaceAdminsConfig = adminsCfg,
    )
    assertEquals(false, platSelfExcluded.candidates.any { it.email == "plat@acme.cl" })
    assertEquals(true, platSelfExcluded.candidates.any { it.email == "gold@acme.cl" })
    assertEquals(true, platSelfExcluded.candidates.any { it.email == "sup@acme.cl" })

    // 5. resolveEffectiveAuthorizationForReport links by authorizationId or latest reportId
    val authObserved = com.example.model.ExpenseAuthorizationRequest(
      id = "auth_2",
      reportId = "rep_link",
      requesterUid = "u_tec",
      requesterEmail = "tec@acme.cl",
      approverEmail = "sup@acme.cl",
      approverName = "Marco Supervisor",
      status = com.example.model.ExpenseAuthorizationStatus.OBSERVADA.name,
      resolvedDateIso = "2026-12-19",
      resolutionComment = "Falta boleta de peaje",
      requestedAtMillis = 1000L,
      resolvedAtMillis = 2000L,
    )
    val reportLinked = com.example.model.ExpenseReport(
      id = "rep_link",
      userId = "u_tec",
      userEmail = "tec@acme.cl",
      workerName = "Carlos Técnico",
      projectName = "Parque Eólico Norte",
      submissionDate = "2026-12-19",
      includeSignature = true,
      authorizationId = "auth_2",
      approverEmail = "sup@acme.cl",
      items = listOf(
        com.example.model.ExpenseReportItem(
          id = "i1",
          date = "2026-12-18",
          docType = "Boleta",
          docNumber = "HIDDEN-COL-D-888",
          vendor = "Shell",
          category = "Combustible",
          description = "Diésel",
          amount = 35000.0,
        ),
      ),
    )
    assertEquals(
      "auth_2",
      com.example.model.resolveEffectiveAuthorizationForReport(reportLinked, listOf(authObserved))?.id,
    )
    assertEquals(
      "auth_2",
      com.example.model.resolveEffectiveAuthorizationForReport(reportLinked.copy(authorizationId = ""), listOf(authObserved))?.id,
    )

    // 6. Dual signatures (worker + supervisor), checked status box, auto date, observation row & preserved hidden Col D
    val samplePngDataUrl =
      "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
    val pngBytes = com.example.export.ExpenseReportExcelExporter.decodePngDataUrl(samplePngDataUrl)!!
    val xlsxBytes = com.example.export.ExpenseReportExcelExporter.buildWorkbookBytes(
      report = reportLinked,
      signaturePngBytes = pngBytes,
      supervisorSignaturePngBytes = pngBytes,
      authorizationStatus = authObserved.status,
      authorizationDateIso = authObserved.resolvedDateIso,
      authorizationComment = authObserved.resolutionComment,
      approverName = authObserved.approverName,
    )
    val entries = linkedMapOf<String, ByteArray>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(xlsxBytes)).use { zis ->
      var e = zis.nextEntry
      while (e != null) {
        entries[e.name] = zis.readBytes()
        e = zis.nextEntry
      }
    }
    val sheetXml = entries["xl/worksheets/sheet1.xml"]?.toString(Charsets.UTF_8).orEmpty()
    val drawingXml = entries["xl/drawings/drawing1.xml"]?.toString(Charsets.UTF_8).orEmpty()
    assertEquals(true, entries.containsKey("xl/media/image1.png"))
    assertEquals(true, entries.containsKey("xl/media/image2.png"))
    assertEquals(true, drawingXml.contains("FirmaTrabajador") && drawingXml.contains("FirmaSupervisor"))
    assertEquals(true, sheetXml.contains("19 / 12 / 2026"))
    assertEquals(true, sheetXml.contains("☑ Observada"))
    assertEquals(true, sheetXml.contains("☐ Aprobada") && sheetXml.contains("☐ Rechazada"))
    assertEquals(true, sheetXml.contains("Falta boleta de peaje"))
    assertEquals(true, sheetXml.contains("min=\"4\" max=\"4\"") && sheetXml.contains("hidden=\"1\""))
    assertEquals(true, sheetXml.contains("HIDDEN-COL-D-888"))
  }

  @Test
  fun expenseReport_deduplicateAuthorizations_prefersApprovedAndLatestPerReport() {
    val olderPending = com.example.model.ExpenseAuthorizationRequest(
      id = "legacy_rand_1",
      reportId = "rep_a",
      requesterUid = "u1",
      approverEmail = "sup1@acme.cl",
      status = com.example.model.ExpenseAuthorizationStatus.PENDIENTE.name,
      requestedAtMillis = 1000L,
    )
    val newerDeterministic = com.example.model.ExpenseAuthorizationRequest(
      id = "expauth_rep_a",
      reportId = "rep_a",
      requesterUid = "u1",
      approverEmail = "sup2@acme.cl",
      status = com.example.model.ExpenseAuthorizationStatus.PENDIENTE.name,
      requestedAtMillis = 5000L,
    )
    val approvedOld = com.example.model.ExpenseAuthorizationRequest(
      id = "expauth_rep_b",
      reportId = "rep_b",
      requesterUid = "u1",
      approverEmail = "sup1@acme.cl",
      status = com.example.model.ExpenseAuthorizationStatus.APROBADA.name,
      requestedAtMillis = 1500L,
      resolvedAtMillis = 2500L,
    )
    val stalePendingOnApproved = com.example.model.ExpenseAuthorizationRequest(
      id = "legacy_rand_b",
      reportId = "rep_b",
      requesterUid = "u1",
      approverEmail = "sup2@acme.cl",
      status = com.example.model.ExpenseAuthorizationStatus.PENDIENTE.name,
      requestedAtMillis = 6000L,
    )

    val deduped = com.example.model.deduplicateExpenseAuthorizations(
      listOf(olderPending, newerDeterministic, approvedOld, stalePendingOnApproved),
    )
    assertEquals(2, deduped.size)
    assertEquals("expauth_rep_a", deduped.first { it.reportId == "rep_a" }.id)
    assertEquals(
      com.example.model.ExpenseAuthorizationStatus.APROBADA.name,
      deduped.first { it.reportId == "rep_b" }.status,
    )

    val reportB = com.example.model.ExpenseReport(id = "rep_b", authorizationId = "")
    val resolvedB = com.example.model.resolveEffectiveAuthorizationForReport(reportB, listOf(approvedOld, stalePendingOnApproved))
    assertEquals(com.example.model.ExpenseAuthorizationStatus.APROBADA.name, resolvedB?.status)

    val cloudPhoto = com.example.model.CloudExpenseReceiptPhoto(
      id = "ph_1",
      reportId = "rep_a",
      itemNumber = 3,
      fileName = "Comprobante_N3.jpg",
      imageBase64 = "AAAA",
      capturedAtMillis = 9000L,
    )
    assertEquals("ph_1", cloudPhoto.id)
    assertEquals(3, cloudPhoto.itemNumber)
    assertEquals("Comprobante_N3.jpg", cloudPhoto.fileName)
    assertEquals("rep_a", cloudPhoto.reportId)
  }

  @Test
  fun workspaceExpenseVisibility_andAppReleaseNotificationToggle() {
    val defaultSettings = com.example.model.WorkspaceExpenseSettings()
    assertEquals(true, defaultSettings.expenseSectionEnabled)
    assertEquals(true, defaultSettings.isExpenseSectionVisibleFor("tec@acme.cl"))

    // Hide globally, keep one user enabled
    var cfg = defaultSettings.withExpenseSectionVisibility(null, false)
    cfg = cfg.withExpenseSectionVisibility("TEC@ACME.CL", true)
    assertEquals(true, cfg.isExpenseSectionVisibleFor("tec@acme.cl"))
    assertEquals(false, cfg.isExpenseSectionVisibleFor("otro@acme.cl"))

    // Disable for all clears overrides
    cfg = cfg.disabledExpenseSectionForAll()
    assertEquals(false, cfg.expenseSectionEnabled)
    assertEquals(true, cfg.expenseEnabledByUser.isEmpty())
    assertEquals(false, cfg.isExpenseSectionVisibleFor("tec@acme.cl"))

    // Enable globally, hide one user
    cfg = cfg.withExpenseSectionVisibility("", true).withExpenseSectionVisibility("blocked@acme.cl", false)
    assertEquals(false, cfg.isExpenseSectionVisibleFor("blocked@acme.cl"))
    assertEquals(true, cfg.isExpenseSectionVisibleFor("other@acme.cl"))

    // AppReleaseInfo.shouldShowPrompt returns false when notificationsEnabled == false
    val releaseMuted = com.example.model.AppReleaseInfo(
      latestVersionCode = 9,
      latestVersionName = "2.0",
      apkDownloadUrl = "https://github.com/org/repo/releases/download/v2.0/app.apk",
      mandatory = true,
      notificationsEnabled = false,
      publishedAtMillis = 1765900000000L,
    )
    assertEquals(
      false,
      releaseMuted.shouldShowPrompt(
        installedVersionCode = 5,
        installedVersionName = "1.4",
        ignoreDismissed = true,
      ),
    )
    assertEquals(
      true,
      releaseMuted.copy(notificationsEnabled = true).shouldShowPrompt(
        installedVersionCode = 5,
        installedVersionName = "1.4",
        ignoreDismissed = true,
      ),
    )
  }

  @Test
  fun attendanceExcelExporter_sortsByMarkingTimeThenAlphabeticalNameAndSummary() {
    val profiles = listOf(
      com.example.model.WorkerProfile(id = "w1", email = "zulema@acme.cl", displayName = "Zulema Vera", userCode = "U01"),
      com.example.model.WorkerProfile(id = "w2", email = "carlos@acme.cl", displayName = "Carlos Rojas", userCode = "U02"),
      com.example.model.WorkerProfile(id = "w3", email = "ana@acme.cl", displayName = "Ana Muñoz", userCode = "U03"),
      com.example.model.WorkerProfile(id = "w4", email = "diego@acme.cl", displayName = "Diego Tapia", userCode = "U04"),
      com.example.model.WorkerProfile(id = "w5", email = "bruno@acme.cl", displayName = "Bruno Castro", userCode = "U05"),
    )
    val project = com.example.model.Project(
      id = "p1",
      name = "Parque Norte",
      code = "101",
      memberEmails = profiles.map { it.email },
    )
    val records = listOf(
      com.example.model.AttendanceRecord(
        id = "r1", projectId = "p1", projectName = "Parque Norte", projectCode = "101",
        userEmail = "zulema@acme.cl", userName = "Zulema Vera",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        modality = com.example.model.AttendanceModality.STANDBY.name,
        dateKey = "2026-12-10", displayDate = "10/12/2026", monthKey = "2026-12",
        entryTime = "08:00", exitTime = "17:00", markedAtMillis = 100L,
      ),
      com.example.model.AttendanceRecord(
        id = "r2", projectId = "p1", projectName = "Parque Norte", projectCode = "101",
        userEmail = "bruno@acme.cl", userName = "Bruno Castro",
        workType = com.example.model.AttendanceWorkType.CASA.name,
        modality = com.example.model.AttendanceModality.NORMAL.name,
        dateKey = "2026-12-10", displayDate = "10/12/2026", monthKey = "2026-12",
        entryTime = "", exitTime = "", markedAtMillis = 101L,
      ),
      com.example.model.AttendanceRecord(
        id = "r3", projectId = "p1", projectName = "Parque Norte", projectCode = "101",
        userEmail = "carlos@acme.cl", userName = "Carlos Rojas",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        modality = com.example.model.AttendanceModality.STANDBY.name,
        dateKey = "2026-12-10", displayDate = "10/12/2026", monthKey = "2026-12",
        entryTime = "08:00", exitTime = "17:00", markedAtMillis = 102L,
      ),
      com.example.model.AttendanceRecord(
        id = "r4", projectId = "p1", projectName = "Parque Norte", projectCode = "101",
        userEmail = "ana@acme.cl", userName = "Ana Muñoz",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        modality = com.example.model.AttendanceModality.STANDBY.name,
        dateKey = "2026-12-10", displayDate = "10/12/2026", monthKey = "2026-12",
        entryTime = "08:00", exitTime = "17:00", markedAtMillis = 103L,
      ),
      com.example.model.AttendanceRecord(
        id = "r5", projectId = "p1", projectName = "Parque Norte", projectCode = "101",
        userEmail = "diego@acme.cl", userName = "Diego Tapia",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        modality = com.example.model.AttendanceModality.NORMAL.name,
        dateKey = "2026-12-10", displayDate = "10/12/2026", monthKey = "2026-12",
        entryTime = "07:30", exitTime = "16:30", markedAtMillis = 104L,
      ),
      com.example.model.AttendanceRecord(
        id = "r6", projectId = "p1", projectName = "Parque Norte", projectCode = "101",
        userEmail = "diego@acme.cl", userName = "Diego Tapia",
        workType = com.example.model.AttendanceWorkType.PROYECTO.name,
        modality = com.example.model.AttendanceModality.NORMAL.name,
        dateKey = "2026-12-11", displayDate = "11/12/2026", monthKey = "2026-12",
        entryTime = "08:00", exitTime = "17:00", markedAtMillis = 105L,
      ),
    )

    val bytes = com.example.export.AttendanceExcelExporter.buildWorkbookBytes(
      records = records,
      projects = listOf(project),
      workerProfiles = profiles,
      asOfDateKey = "2026-12-11",
    )
    val entries = linkedMapOf<String, String>()
    java.util.zip.ZipInputStream(java.io.ByteArrayInputStream(bytes)).use { zis ->
      var entry = zis.nextEntry
      while (entry != null) {
        entries[entry.name] = zis.readBytes().toString(Charsets.UTF_8)
        entry = zis.nextEntry
      }
    }
    val sheet1 = entries["xl/worksheets/sheet1.xml"].orEmpty()
    val summaryIdx = sheet1.indexOf("Resumen de asistencia por integrante (días)")
    assertEquals(true, summaryIdx > 0)
    val detailXml = sheet1.substring(0, summaryIdx)
    val summaryXml = sheet1.substring(summaryIdx, sheet1.indexOf("TOTAL EQUIPO", summaryIdx))

    val knownNames = listOf("Diego Tapia", "Ana Muñoz", "Carlos Rojas", "Zulema Vera", "Bruno Castro")
    val day10Order = detailXml.split("</row>")
      .filter { it.contains("10-12-2026") }
      .mapNotNull { row -> knownNames.firstOrNull { row.contains(it) } }
    assertEquals(
      listOf("Diego Tapia", "Ana Muñoz", "Carlos Rojas", "Zulema Vera", "Bruno Castro"),
      day10Order,
    )

    val summaryOrder = summaryXml.split("</row>")
      .mapNotNull { row -> knownNames.firstOrNull { row.contains(it) } }
    assertEquals(
      listOf("Ana Muñoz", "Bruno Castro", "Carlos Rojas", "Diego Tapia", "Zulema Vera"),
      summaryOrder,
    )
  }
}


