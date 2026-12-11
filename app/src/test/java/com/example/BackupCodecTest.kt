package com.example

import com.example.data.BackupBundle
import com.example.data.BackupCodec
import com.example.data.ProjectBackupEntry
import com.example.model.AdminTier
import com.example.model.AttendanceCrew
import com.example.model.AttendanceModality
import com.example.model.AttendanceRecord
import com.example.model.AttendanceWorkType
import com.example.model.CollaboratorRole
import com.example.model.CrewMember
import com.example.model.OvertimePolicy
import com.example.model.ProjectTask
import com.example.model.ProjectType
import com.example.model.TaskStage
import com.example.model.WorkerProfile
import com.example.model.WorkerProjectAssignment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class BackupCodecTest {

  @Test
  fun jsonRoundTrip_preservesProjectsTasksAttendanceCrewsProfilesAndClampsStandby() {
    val bundle = BackupBundle(
      exportedAtMillis = 1796400000000L,
      exportedByEmail = "admin@acme.com",
      projects = listOf(
        ProjectBackupEntry(
          originalProjectId = "proj_001",
          name = "Parque Chiloé",
          code = "PCH-01",
          siteName = "Chiloé",
          projectType = ProjectType.REPARACION.name,
          displaced = true,
          startDate = "2026-12-02",
          endDate = "2026-12-20",
          overtimePolicy = OvertimePolicy.defaultSchedulePolicy(),
          reportManagerName = "Exequiel González",
          reportRecipientEmail = "exequiel@aes.com",
          reportCcEmails = "sup@core-tec.cl",
          attendanceExemptEmails = listOf("platinum@acme.com"),
          crewRoster = listOf(CrewMember("ana@acme.com", "Ana Pérez")),
          tasks = listOf(
            ProjectTask(
              id = "task_1",
              title = "WTG 01 · Pala A",
              progressPercent = 50L,
              calibratedProgressPercent = 24.5,
              preRepairWorkDays = listOf(
                com.example.model.TaskStageWorkDay(date = "01/12/2026", note = "Trabajo previo", calibratedPercent = 5.0)
              ),
              stages = listOf(
                TaskStage("st1", "Inspección y lijado", true, completedDate = "02/12/2026", calibratedPercent = 24.5),
                TaskStage("st2", "Pintura / Gelcoat", false),
              ),
            )
          ),
          attendance = listOf(
            AttendanceRecord(
              id = "att_1",
              userId = "u1",
              userEmail = "ana@acme.com",
              userName = "Ana Pérez",
              workType = AttendanceWorkType.BODEGA.name,
              modality = AttendanceModality.STANDBY.name, // Must clamp to NORMAL when workType != PROYECTO
              dateKey = "2026-12-03",
              displayDate = "03/12/2026",
              monthKey = "2026-12",
              entryTime = "08:00",
              lunchTime = "13:00",
              exitTime = "17:00",
              entryLat = -42.5,
              entryLon = -73.8,
              manualTime = true,
            ),
            AttendanceRecord(
              id = "att_2",
              userId = "u1",
              userEmail = "ana@acme.com",
              userName = "Ana Pérez",
              workType = AttendanceWorkType.PROYECTO.name,
              modality = AttendanceModality.STANDBY.name,
              dateKey = "2026-12-04",
              displayDate = "04/12/2026",
              monthKey = "2026-12",
              entryTime = "09:00",
              exitTime = "15:00",
            ),
          ),
          crews = listOf(
            AttendanceCrew(
              id = "crew_1",
              name = "Cuadrilla Norte",
              members = listOf(CrewMember("ana@acme.com", "Ana Pérez")),
            )
          ),
        )
      ),
      workerProfiles = listOf(
        WorkerProfile(
          email = "ana@acme.com",
          displayName = "Ana Pérez",
          role = CollaboratorRole.SUPERVISOR.name,
          adminTier = AdminTier.NORMAL.name,
          userCode = "TEC-042",
          irataLevel = "L2",
          gwoCert = "BST & ART",
          contractEndDate = "2026-12-18",
          projectAssignments = listOf(
            WorkerProjectAssignment(
              projectId = "proj_001",
              startDate = "2026-12-03",
              endDate = "2026-12-15",
            )
          ),
        )
      ),
    )

    val json = BackupCodec.encodeBundleToJson(bundle)
    val decodedResult = BackupCodec.decodeJsonToBundle(json)
    assertTrue(decodedResult.isSuccess)

    val decoded = decodedResult.getOrThrow()
    val summary = decoded.summary()
    assertEquals(1, summary.projectCount)
    assertEquals(1, summary.taskCount)
    assertEquals(2, summary.attendanceCount)
    assertEquals(1, summary.crewCount)
    assertEquals(1, summary.workerProfileCount)

    val p = decoded.projects.first()
    assertEquals("PCH-01", p.code)
    assertEquals(true, p.displaced)
    assertEquals("2026-12-02", p.startDate)
    assertEquals("2026-12-20", p.endDate)
    assertEquals("08:00-18:00", p.overtimePolicy?.monWindow)
    assertEquals("Exequiel González", p.reportManagerName)
    assertEquals("exequiel@aes.com", p.reportRecipientEmail)
    assertEquals("sup@core-tec.cl", p.reportCcEmails)
    assertEquals(listOf("platinum@acme.com"), p.attendanceExemptEmails)
    assertEquals(24.5, p.tasks.first().calibratedProgressPercent!!, 0.001)
    assertEquals("01/12/2026", p.tasks.first().preRepairWorkDays.first().date)
    assertEquals(5.0, p.tasks.first().preRepairWorkDays.first().calibratedPercent!!, 0.001)
    assertEquals(24.5, p.tasks.first().stages.first().calibratedPercent!!, 0.001)
    assertEquals(AttendanceModality.NORMAL.name, p.attendance[0].modality)
    assertEquals(true, p.attendance[0].manualTime)
    assertEquals(AttendanceModality.STANDBY.name, p.attendance[1].modality)
    assertEquals(false, p.attendance[1].manualTime)
    assertEquals("13:00", p.attendance[0].lunchTime)
    assertEquals("L2", decoded.workerProfiles.first().irataLevel)
    assertEquals("TEC-042", decoded.workerProfiles.first().userCode)
    assertEquals("2026-12-18", decoded.workerProfiles.first().contractEndDate)
    assertEquals(
      listOf(WorkerProjectAssignment("proj_001", "2026-12-03", "2026-12-15")),
      decoded.workerProfiles.first().projectAssignments,
    )

    // Verify Firestore snapshot map round-trip
    val snapMap = BackupCodec.projectEntryToSnapshotProjectMap(p, decoded.workerProfiles)
    assertEquals(true, snapMap["displaced"])
    assertEquals("2026-12-02", snapMap["startDate"])
    assertEquals("2026-12-20", snapMap["endDate"])
    @Suppress("UNCHECKED_CAST")
    val (fromSnap, fromWorkers) = BackupCodec.snapshotDocToProjectEntry(
      origProjId = p.originalProjectId,
      pData = snapMap,
      tList = listOf(
        mapOf(
          "taskId" to "task_1",
          "title" to "WTG 01 · Pala A",
          "progressPercent" to 50L,
          "stages" to listOf(mapOf("stageId" to "st1", "name" to "Inspección y lijado", "completed" to true)),
        )
      ),
    )
    assertEquals("Parque Chiloé", fromSnap.name)
    assertEquals(true, fromSnap.displaced)
    assertEquals("2026-12-02", fromSnap.startDate)
    assertEquals("2026-12-20", fromSnap.endDate)
    assertEquals("Exequiel González", fromSnap.reportManagerName)
    assertEquals("exequiel@aes.com", fromSnap.reportRecipientEmail)
    assertEquals("sup@core-tec.cl", fromSnap.reportCcEmails)
    assertEquals(2, fromSnap.attendance.size)
    assertEquals(true, fromSnap.attendance[0].manualTime)
    assertEquals(1, fromSnap.crews.size)
    assertEquals("BST & ART", fromWorkers.first().gwoCert)
    assertEquals("TEC-042", fromWorkers.first().userCode)
    assertEquals("2026-12-18", fromWorkers.first().contractEndDate)
    assertEquals(
      listOf(WorkerProjectAssignment("proj_001", "2026-12-03", "2026-12-15")),
      fromWorkers.first().projectAssignments,
    )
  }

  @Test
  fun decodeJsonToBundle_rejectsInvalidBackupPayload() {
    assertTrue(BackupCodec.decodeJsonToBundle("not json").isFailure)
    assertTrue(BackupCodec.decodeJsonToBundle("{\"format\":\"other\"}").isFailure)
  }
}
