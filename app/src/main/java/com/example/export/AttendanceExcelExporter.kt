package com.example.export

import android.content.Context
import com.example.model.AdminTier
import com.example.model.ApprovalStatus
import com.example.model.AttendanceApprovalRequest
import com.example.model.AttendanceModality
import com.example.model.AttendanceOvertimeBreakdown
import com.example.model.AttendanceRecord
import com.example.model.AttendanceWorkType
import com.example.model.CalendarDayCategory
import com.example.model.CollaboratorRole
import com.example.model.OvertimePolicy
import com.example.model.Project
import com.example.model.UserMonthlyProfileStats
import com.example.model.WorkerProfile
import com.example.model.WorkspaceCodeCatalog
import com.example.model.buildMonthRecordsWithAutoCasa
import com.example.model.computeRecordOvertimeMap
import com.example.model.computeUserMonthlyProfileStats
import com.example.model.currentTodayDateKey
import com.example.model.formatExcelDateDash
import com.example.model.formatExcelTimeNoLeadingZero
import com.example.model.formatLunchWindow
import com.example.model.formatRecordLocationSummary
import com.example.model.normalizePersonNameForDedup
import com.example.model.normalizeUserCode
import com.example.model.resolveCanonicalPersonKey
import com.example.model.resolveDominantDisplacedProject
import com.example.model.resolveProfileDisplayName
import com.example.model.resolveWorkerProfileForIdentity
import java.io.ByteArrayOutputStream
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object AttendanceExcelExporter {

  const val XLSX_MIME_TYPE = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

  private val spanishMonths = listOf(
    "Enero", "Febrero", "Marzo", "Abril", "Mayo", "Junio",
    "Julio", "Agosto", "Septiembre", "Octubre", "Noviembre", "Diciembre",
  )

  private data class SheetSpec(
    val sheetName: String,
    val xmlContent: String,
  )

  private data class KnownMember(
    val key: String,
    val userId: String,
    val email: String,
    val displayName: String,
    val userCode: String = "",
  )

  private data class PersonRollup(
    val displayName: String,
    val projectDates: MutableSet<String> = linkedSetOf(),
    val bodegaDates: MutableSet<String> = linkedSetOf(),
    val oficinaDates: MutableSet<String> = linkedSetOf(),
    val workedDates: MutableSet<String> = linkedSetOf(),
    val casaDates: MutableSet<String> = linkedSetOf(),
    var totalMinutes: Int = 0,
    var normalMinutes: Int = 0,
    var overtime50Minutes: Int = 0,
    var overtime100Minutes: Int = 0,
    var standbyMinutes: Int = 0,
  ) {
    val workedDaysCount: Int
      get() = workedDates.size
  }

  fun defaultExportFileName(): String {
    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
    return "Asistencia_WTG_$stamp.xlsx"
  }

  fun writeWorkbookToCache(
    context: Context,
    records: List<AttendanceRecord>,
    policyByProject: Map<String, OvertimePolicy>,
    defaultPolicy: OvertimePolicy,
    projects: List<Project> = emptyList(),
    workerProfiles: List<WorkerProfile> = emptyList(),
    approvalRequests: List<AttendanceApprovalRequest> = emptyList(),
    asOfDateKey: String = currentTodayDateKey(),
    fileName: String = defaultExportFileName(),
    codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  ): File {
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val outFile = File(exportsDir, fileName)
    val bytes = buildWorkbookBytes(
      records = records,
      policyByProject = policyByProject,
      defaultPolicy = defaultPolicy,
      projects = projects,
      workerProfiles = workerProfiles,
      approvalRequests = approvalRequests,
      asOfDateKey = asOfDateKey,
      codeCatalog = codeCatalog,
    )
    outFile.writeBytes(bytes)
    return outFile
  }

  fun buildWorkbookBytes(
    records: List<AttendanceRecord>,
    policyByProject: Map<String, OvertimePolicy> = emptyMap(),
    defaultPolicy: OvertimePolicy = OvertimePolicy.defaultSchedulePolicy(),
    projects: List<Project> = emptyList(),
    workerProfiles: List<WorkerProfile> = emptyList(),
    approvalRequests: List<AttendanceApprovalRequest> = emptyList(),
    asOfDateKey: String = currentTodayDateKey(),
    codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
  ): ByteArray {
    val rawActiveRecords = records.filter {
      !it.id.startsWith("auto_") &&
        it.monthKey.isNotBlank() &&
        (it.entryTime.isNotBlank() || it.exitTime.isNotBlank() || it.resolvedWorkType == AttendanceWorkType.CASA)
    }

    val projectsById = projects.associateBy { it.id }
    val profilesByEmail = workerProfiles
      .filter { it.normalizedEmail.isNotBlank() }
      .associateBy { it.normalizedEmail }
    val uniqueProfileByName = workerProfiles
      .filter { it.normalizedEmail.isNotBlank() && it.bestDisplayName().isNotBlank() }
      .groupBy { normalizePersonName(it.bestDisplayName()) }
      .mapNotNull { (normName, list) ->
        if (normName.isNotBlank() && list.size == 1) normName to list.first() else null
      }
      .toMap()

    val activeMembersWithMarks = linkedMapOf<String, KnownMember>()
    val activeRecords = rawActiveRecords.map { rec ->
      val recEmail = rec.normalizedEmail
      val rawKey = recEmail.ifBlank { rec.userId.trim() }
      val matchedDirect = resolveWorkerProfileForIdentity(
        workerProfiles = workerProfiles,
        email = recEmail,
        userCode = rec.userCode,
        uid = rec.userId,
      )
      val candidateName = matchedDirect?.bestDisplayName()?.takeIf { it.isNotBlank() }
        ?: bestMemberName(rec, workerProfiles, projects)
      val normName = normalizePersonName(candidateName)
      val matchedByName = if (matchedDirect == null && normName.isNotBlank()) {
        uniqueProfileByName[normName]
      } else {
        null
      }
      val canonicalProfile = matchedDirect ?: matchedByName
      val canonicalEmail = canonicalProfile?.normalizedEmail?.takeIf { it.isNotBlank() }
        ?: resolveCanonicalPersonKey(rec.userId, recEmail, rec.userCode, workerProfiles).ifBlank { rawKey }
      val resolvedName = canonicalProfile?.bestDisplayName()?.takeIf { it.isNotBlank() } ?: candidateName
      val resolvedCode = canonicalProfile?.normalizedUserCode?.takeIf { it.isNotBlank() } ?: rec.normalizedUserCode

      if (canonicalEmail.isNotBlank()) {
        val existing = activeMembersWithMarks[canonicalEmail]
        if (existing == null ||
          (existing.displayName == existing.email.substringBefore("@") && resolvedName.isNotBlank()) ||
          (existing.userCode.isBlank() && resolvedCode.isNotBlank())
        ) {
          activeMembersWithMarks[canonicalEmail] = KnownMember(
            key = canonicalEmail,
            userId = if (recEmail == canonicalEmail) rec.userId else (existing?.userId.orEmpty()),
            email = canonicalEmail,
            displayName = resolvedName,
            userCode = resolvedCode.ifBlank { existing?.userCode.orEmpty() },
          )
        }
      }

      if (canonicalEmail.isNotBlank() &&
        (recEmail != canonicalEmail || rec.userName.isBlank() || (resolvedCode.isNotBlank() && rec.normalizedUserCode.isBlank()))
      ) {
        rec.copy(
          userId = if (recEmail == canonicalEmail) rec.userId else "",
          userEmail = canonicalEmail,
          userName = resolvedName,
          userCode = resolvedCode,
        )
      } else {
        rec
      }
    }

    // Seed all Corporativo and Bodeguero (official or temporary) fichas so they always appear in Excel exports
    val seededRoleMembers = workerProfiles.mapNotNull { wp ->
      val isCorpOrBod = wp.resolvedAdminTier == AdminTier.CORPORATE ||
        wp.resolvedRole == CollaboratorRole.BODEGUERO ||
        wp.temporaryWarehouseKeeper
      if (!isCorpOrBod) return@mapNotNull null
      val key = wp.normalizedEmail.ifBlank {
        resolveCanonicalPersonKey(email = wp.email, userCode = wp.userCode, workerProfiles = workerProfiles)
      }
      if (key.isBlank()) return@mapNotNull null
      KnownMember(
        key = key,
        userId = "",
        email = key,
        displayName = wp.bestDisplayName().ifBlank { key.substringBefore("@") },
        userCode = wp.normalizedUserCode,
      )
    }
    val seededRoleMemberKeys = seededRoleMembers.map { it.key }.toSet()
    seededRoleMembers.forEach { seeded ->
      val existing = activeMembersWithMarks[seeded.key]
      if (existing == null) {
        activeMembersWithMarks[seeded.key] = seeded
      } else if (existing.userCode.isBlank() && seeded.userCode.isNotBlank()) {
        activeMembersWithMarks[seeded.key] = existing.copy(userCode = seeded.userCode)
      }
    }

    val overtimeMap = computeRecordOvertimeMap(
      allRecords = activeRecords,
      policy = defaultPolicy,
      policyByProject = policyByProject,
      workerProfiles = workerProfiles,
    )

    val fallbackMonthKey = asOfDateKey.take(7).ifBlank { currentTodayDateKey().take(7) }
    val byMonth = activeRecords
      .groupBy { it.monthKey }
      .toSortedMap(compareByDescending { it })

    val usedNames = linkedSetOf<String>()
    val sheets = mutableListOf<SheetSpec>()

    val effectiveMonths: Map<String, List<AttendanceRecord>> = when {
      byMonth.isNotEmpty() -> byMonth
      seededRoleMembers.isNotEmpty() -> mapOf(fallbackMonthKey to emptyList())
      else -> emptyMap()
    }

    if (effectiveMonths.isEmpty() || activeMembersWithMarks.isEmpty()) {
      sheets.add(
        SheetSpec(
          sheetName = uniqueSheetName("Sin registros", usedNames),
          xmlContent = buildMonthlyWorksheetXml(
            title = "Reporte de Asistencia · Sin registros",
            records = emptyList(),
            overtimeMap = overtimeMap,
          ),
        )
      )
    } else {
      effectiveMonths.entries.forEach { (monthKey, monthRecords) ->
        val titleMonth = formatSpanishMonthTitle(monthKey)
        val monthMembers = linkedMapOf<String, KnownMember>()
        monthRecords.forEach { rec ->
          val key = resolveCanonicalPersonKey(rec.userId, rec.normalizedEmail, rec.userCode, workerProfiles)
          if (key.isNotBlank()) {
            val known = activeMembersWithMarks[key]
            monthMembers.putIfAbsent(
              key,
              known ?: KnownMember(
                key = key,
                userId = rec.userId,
                email = key,
                displayName = bestMemberName(rec, workerProfiles, projects),
                userCode = bestMemberCode(rec, workerProfiles, projects),
              ),
            )
          }
        }

        val filledMonthRecords = mutableListOf<AttendanceRecord>()
        monthMembers.values.forEach { member ->
          val memberMonthRecs = monthRecords.filter {
            it.belongsToUser(member.userId, member.email, member.userCode, workerProfiles)
          }
          if (memberMonthRecs.isEmpty()) return@forEach
          val memberAllRecs = activeRecords.filter {
            it.belongsToUser(member.userId, member.email, member.userCode, workerProfiles)
          }
          val displacedProject = resolveDominantDisplacedProject(
            userRecordsInMonth = memberMonthRecs,
            projectsById = projectsById,
            fallbackUserRecords = memberAllRecs,
          )
          filledMonthRecords.addAll(
            buildMonthRecordsWithAutoCasa(
              monthKey = monthKey,
              userRecordsInMonth = memberMonthRecs,
              memberEmailOrKey = member.email,
              memberDisplayName = member.displayName,
              asOfDateKey = asOfDateKey,
              displacedProject = displacedProject,
              workerProfile = profilesByEmail[member.email],
              projects = projects,
              allUserRecords = memberAllRecs,
            )
          )
        }

        val ordered = filledMonthRecords.sortedWith(
          compareBy<AttendanceRecord> { it.dateKey }
            .thenBy { bestMemberName(it, workerProfiles, projects).lowercase(Locale.ROOT) }
            .thenBy { it.resolvedWorkType == AttendanceWorkType.CASA }
            .thenBy { it.projectName.lowercase(Locale.ROOT) }
            .thenBy { it.entryTime }
        )

        sheets.add(
          SheetSpec(
            sheetName = uniqueSheetName(titleMonth, usedNames),
            xmlContent = buildMonthlyWorksheetXml(
              title = "Reporte de Asistencia · $titleMonth",
              records = ordered,
              overtimeMap = overtimeMap,
              workerProfiles = workerProfiles,
              projects = projects,
              codeCatalog = codeCatalog,
              seededMembers = seededRoleMembers,
            ),
          )
        )
      }

      // Per-user illustrative profile & color-coded calendar sheets (members with >= 1 mark, plus all Corporativo/Bodeguero fichas)
      val monthKeysDesc = effectiveMonths.keys.toList()
      val orderedMembers = activeMembersWithMarks.values.sortedBy { it.displayName.lowercase(Locale.ROOT) }
      orderedMembers.forEach { member ->
        val statsPerMonth = monthKeysDesc.mapNotNull { mKey ->
          val hasInMonth = activeRecords.any {
            it.monthKey == mKey && it.belongsToUser(member.userId, member.email, member.userCode, workerProfiles)
          }
          if (!hasInMonth) return@mapNotNull null
          computeUserMonthlyProfileStats(
            allRecords = activeRecords,
            monthKey = mKey,
            targetUserId = member.userId,
            targetUserEmail = member.email,
            targetDisplayName = member.displayName,
            defaultPolicy = defaultPolicy,
            policyByProject = policyByProject,
            asOfDateKey = asOfDateKey,
            projects = projects,
            workerProfiles = workerProfiles,
            targetUserCode = member.userCode,
          )
        }.ifEmpty {
          if (member.key in seededRoleMemberKeys) {
            listOf(
              computeUserMonthlyProfileStats(
                allRecords = activeRecords,
                monthKey = monthKeysDesc.firstOrNull() ?: fallbackMonthKey,
                targetUserId = member.userId,
                targetUserEmail = member.email,
                targetDisplayName = member.displayName,
                defaultPolicy = defaultPolicy,
                policyByProject = policyByProject,
                asOfDateKey = asOfDateKey,
                projects = projects,
                workerProfiles = workerProfiles,
                targetUserCode = member.userCode,
              )
            )
          } else {
            emptyList()
          }
        }
        if (statsPerMonth.isNotEmpty()) {
          sheets.add(
            SheetSpec(
              sheetName = uniqueSheetName("Ficha - ${member.displayName}", usedNames),
              xmlContent = buildUserProfileWorksheetXml(
                member = member,
                statsPerMonth = statsPerMonth,
              ),
            )
          )
        }
      }
    }

    // Dedicated audit sheet for all supervisor approval/rejection resolutions
    sheets.add(
      SheetSpec(
        sheetName = uniqueSheetName("Aprobaciones Supervisor", usedNames),
        xmlContent = buildSupervisorApprovalsWorksheetXml(
          approvalRequests = approvalRequests,
          projects = projects,
          workerProfiles = workerProfiles,
        ),
      )
    )

    val baos = ByteArrayOutputStream()
    ZipOutputStream(baos).use { zip ->
      writeZipEntry(zip, "[Content_Types].xml", buildContentTypesXml(sheets.size))
      writeZipEntry(zip, "_rels/.rels", buildRootRelsXml())
      writeZipEntry(zip, "docProps/core.xml", buildCorePropsXml())
      writeZipEntry(zip, "docProps/app.xml", buildAppPropsXml(sheets))
      writeZipEntry(zip, "xl/workbook.xml", buildWorkbookXml(sheets))
      writeZipEntry(zip, "xl/_rels/workbook.xml.rels", buildWorkbookRelsXml(sheets.size))
      writeZipEntry(zip, "xl/styles.xml", buildStylesXml())
      sheets.forEachIndexed { index, spec ->
        writeZipEntry(zip, "xl/worksheets/sheet${index + 1}.xml", spec.xmlContent)
      }
    }
    return baos.toByteArray()
  }

  private fun buildMonthlyWorksheetXml(
    title: String,
    records: List<AttendanceRecord>,
    overtimeMap: Map<String, AttendanceOvertimeBreakdown>,
    workerProfiles: List<WorkerProfile> = emptyList(),
    projects: List<Project> = emptyList(),
    codeCatalog: WorkspaceCodeCatalog = WorkspaceCodeCatalog(),
    seededMembers: List<KnownMember> = emptyList(),
  ): String {
    val projectsById = projects.associateBy { it.id }
    val sb = StringBuilder(16384)
    sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    sb.append("<cols>")
    sb.append("""<col min="1" max="1" width="12" customWidth="1"/>""") // Código
    sb.append("""<col min="2" max="2" width="26" customWidth="1"/>""") // Proyecto
    sb.append("""<col min="3" max="3" width="14" customWidth="1"/>""") // Fecha
    sb.append("""<col min="4" max="4" width="16" customWidth="1"/>""") // Código Usuario
    sb.append("""<col min="5" max="5" width="24" customWidth="1"/>""") // Técnico
    sb.append("""<col min="6" max="6" width="13" customWidth="1"/>""") // Entrada
    sb.append("""<col min="7" max="7" width="18" customWidth="1"/>""") // Hora de almuerzo
    sb.append("""<col min="8" max="8" width="13" customWidth="1"/>""") // Salida
    sb.append("""<col min="9" max="9" width="14" customWidth="1"/>""") // Modalidad
    sb.append("""<col min="10" max="10" width="17" customWidth="1"/>""") // Horas totales (h)
    sb.append("""<col min="11" max="11" width="18" customWidth="1"/>""") // Horas normales (h)
    sb.append("""<col min="12" max="12" width="16" customWidth="1"/>""") // Extra 50% (h)
    sb.append("""<col min="13" max="13" width="16" customWidth="1"/>""") // Extra 100% (h)
    sb.append("""<col min="14" max="14" width="15" customWidth="1"/>""") // Standby (h)
    sb.append("""<col min="15" max="15" width="24" customWidth="1"/>""") // Registrado por
    sb.append("""<col min="16" max="16" width="20" customWidth="1"/>""") // Fecha y hora de registro
    sb.append("""<col min="17" max="17" width="40" customWidth="1"/>""") // Ubicación GPS (Lat, Lon)
    sb.append("</cols>")
    sb.append("<sheetData>")

    var rowIndex = 1
    // Row 1: Title
    val titleRow = rowIndex++
    sb.append(rowXml(titleRow) {
      inlineStrCell(col = 1, row = titleRow, value = title, style = 1)
    })

    // Row 2: Blank spacer
    rowIndex++

    // Row 3: Detail Table Headers (exact requested column order)
    val detailHeaderRow = rowIndex++
    val detailHeaders = listOf(
      "Código",
      "Proyecto",
      "Fecha",
      "Código Usuario",
      "Técnico",
      "Entrada",
      "Hora de almuerzo",
      "Salida",
      "Modalidad",
      "Horas totales (h)",
      "Horas normales (h)",
      "Extra 50% (h)",
      "Extra 100% (h)",
      "Standby (h)",
      "Registrado por",
      "Fecha y hora de registro",
      "Ubicación GPS (Lat, Lon)",
    )
    sb.append(rowXml(detailHeaderRow) {
      buildString {
        detailHeaders.forEachIndexed { i, h ->
          append(inlineStrCell(col = i + 1, row = detailHeaderRow, value = h, style = 2))
        }
      }
    })

    val auditFmt = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US)
    val rollups = linkedMapOf<String, PersonRollup>()
    if (records.isEmpty()) {
      val r = rowIndex++
      sb.append(rowXml(r) {
        inlineStrCell(col = 1, row = r, value = "No hay marcas de asistencia registradas", style = 0)
      })
    } else {
      records.forEach { rec ->
        val r = rowIndex++
        val memberKey = rec.normalizedEmail.ifBlank { rec.userId }.ifBlank { bestMemberName(rec, workerProfiles, projects) }
        val memberName = bestMemberName(rec, workerProfiles, projects)
        val workType = rec.resolvedWorkType
        val modality = rec.resolvedModality
        val isCasa = workType == AttendanceWorkType.CASA
        val isAutoDisplaced = !isCasa &&
          workType == AttendanceWorkType.PROYECTO &&
          rec.entryTime.isBlank() &&
          rec.exitTime.isBlank() &&
          rec.markedByEmail == "sistema"
        val isStandby = !isCasa && !isAutoDisplaced && workType == AttendanceWorkType.PROYECTO && modality == AttendanceModality.STANDBY
        val hasWorkedTime = !isCasa && !isAutoDisplaced
        val breakdown = if (!hasWorkedTime) {
          AttendanceOvertimeBreakdown(0, 0, 0, 0)
        } else {
          overtimeMap[rec.uniqueRecordKey] ?: if (isStandby) {
            AttendanceOvertimeBreakdown(standbyMinutes = rec.durationMinutes)
          } else {
            AttendanceOvertimeBreakdown(normalMinutes = rec.durationMinutes)
          }
        }

        val totalHours = if (!hasWorkedTime) 0.0 else rec.durationMinutes / 60.0
        val normalHours = if (!hasWorkedTime) 0.0 else breakdown.normalMinutes / 60.0
        val extra50Hours = if (!hasWorkedTime) 0.0 else breakdown.overtime50Minutes / 60.0
        val extra100Hours = if (!hasWorkedTime) 0.0 else breakdown.overtime100Minutes / 60.0
        val standbyHours = if (!hasWorkedTime) 0.0 else breakdown.standbyMinutes / 60.0

        val rollup = rollups.getOrPut(memberKey) { PersonRollup(displayName = memberName) }
        if (rec.dateKey.isNotBlank()) {
          when {
            isCasa -> rollup.casaDates.add(rec.dateKey)
            isAutoDisplaced -> rollup.projectDates.add(rec.dateKey)
            else -> {
              rollup.workedDates.add(rec.dateKey)
              when (workType) {
                AttendanceWorkType.PROYECTO -> rollup.projectDates.add(rec.dateKey)
                AttendanceWorkType.BODEGA -> rollup.bodegaDates.add(rec.dateKey)
                AttendanceWorkType.OFICINA -> rollup.oficinaDates.add(rec.dateKey)
                else -> Unit
              }
            }
          }
        }
        if (hasWorkedTime) {
          rollup.totalMinutes += rec.durationMinutes
          rollup.normalMinutes += breakdown.normalMinutes
          rollup.overtime50Minutes += breakdown.overtime50Minutes
          rollup.overtime100Minutes += breakdown.overtime100Minutes
          rollup.standbyMinutes += breakdown.standbyMinutes
        }

        val codeLabel = rec.resolvedCode(projectsById, codeCatalog).ifBlank { "—" }
        val projectOrPlaceLabel = rec.resolvedPlaceName(projectsById, codeCatalog)
        val dateLabel = formatExcelDateDash(rec.displayDate, rec.dateKey)
        val entryLabel = if (isCasa || isAutoDisplaced) "0:00" else formatExcelTimeNoLeadingZero(rec.entryTime)
        val lunchLabel = if (hasWorkedTime && rec.lunchTime.isNotBlank()) formatLunchWindow(rec.lunchTime) else ""
        val exitLabel = if (isCasa || isAutoDisplaced) "0:00" else formatExcelTimeNoLeadingZero(rec.exitTime)
        val modalityLabel = if (isStandby) AttendanceModality.STANDBY.label else AttendanceModality.NORMAL.label

        val registeredByLabel = when {
          (isCasa || isAutoDisplaced) && rec.markedByEmail == "sistema" -> "Automático (sin ingreso)"
          rec.markedByEmail.isNotBlank() || rec.markedByName.isNotBlank() ->
            resolveProfileDisplayName(
              email = rec.markedByEmail,
              fallbackName = rec.markedByName,
              workerProfiles = workerProfiles,
              projects = projects,
            )
          else -> "—"
        }
        val registeredAtLabel = rec.resolvedMarkedAtMillis
          .takeIf { it > 0L }
          ?.let { auditFmt.format(Date(it)) }
          ?: "—"
        val locationLabel = formatRecordLocationSummary(rec).ifBlank { "—" }

        val memberUserCode = bestMemberCode(rec, workerProfiles, projects).ifBlank { "—" }

        // Distinct row color styles for Standby and fixed activity codes (Oficina, Bodega, Viaje, Curso, Congreso, Casa)
        val (rowTextStyle, rowNumStyle) = when {
          isCasa -> 9 to 21
          isAutoDisplaced -> 0 to 3
          isStandby -> 19 to 20
          workType == AttendanceWorkType.OFICINA -> 29 to 30
          workType == AttendanceWorkType.BODEGA -> 11 to 12
          workType == AttendanceWorkType.VIAJE -> 13 to 14
          workType == AttendanceWorkType.CURSO -> 15 to 16
          workType == AttendanceWorkType.CONGRESO -> 17 to 18
          else -> 0 to 3
        }

        sb.append(rowXml(r) {
          buildString {
            append(inlineStrCell(col = 1, row = r, value = codeLabel, style = rowTextStyle))
            append(inlineStrCell(col = 2, row = r, value = projectOrPlaceLabel, style = rowTextStyle))
            append(inlineStrCell(col = 3, row = r, value = dateLabel, style = rowTextStyle))
            append(inlineStrCell(col = 4, row = r, value = memberUserCode, style = rowTextStyle))
            append(inlineStrCell(col = 5, row = r, value = memberName, style = rowTextStyle))
            append(inlineStrCell(col = 6, row = r, value = entryLabel, style = rowTextStyle))
            append(inlineStrCell(col = 7, row = r, value = lunchLabel, style = rowTextStyle))
            append(inlineStrCell(col = 8, row = r, value = exitLabel, style = rowTextStyle))
            append(inlineStrCell(col = 9, row = r, value = modalityLabel, style = rowTextStyle))
            append(numberCell(col = 10, row = r, value = totalHours, style = rowNumStyle))
            append(numberCell(col = 11, row = r, value = normalHours, style = rowNumStyle))
            append(numberCell(col = 12, row = r, value = extra50Hours, style = rowNumStyle))
            append(numberCell(col = 13, row = r, value = extra100Hours, style = rowNumStyle))
            append(numberCell(col = 14, row = r, value = standbyHours, style = rowNumStyle))
            append(inlineStrCell(col = 15, row = r, value = registeredByLabel, style = rowTextStyle))
            append(inlineStrCell(col = 16, row = r, value = registeredAtLabel, style = rowTextStyle))
            append(inlineStrCell(col = 17, row = r, value = locationLabel, style = rowTextStyle))
          }
        })
      }
    }

    // Ensure Corporativo & Bodeguero workers appear in the Summary Table even with 0 marks
    seededMembers.forEach { seeded ->
      rollups.putIfAbsent(seeded.key, PersonRollup(displayName = seeded.displayName))
    }

    // Blank spacer before bottom summary table
    rowIndex++

    // Bottom Summary Title
    val summaryTitleRow = rowIndex++
    sb.append(rowXml(summaryTitleRow) {
      inlineStrCell(
        col = 1,
        row = summaryTitleRow,
        value = "Resumen de horas por integrante (en horas)",
        style = 1,
      )
    })

    // Bottom Summary Table Headers (includes Días Oficina & Standby)
    val summaryHeaderRow = rowIndex++
    val summaryHeaders = listOf(
      "Integrante",
      "Días Proyecto",
      "Días Bodega",
      "Días Oficina",
      "Días Casa",
      "Días trabajados",
      "Total (h)",
      "Normales (h)",
      "Extra 50% (h)",
      "Extra 100% (h)",
      "Standby (h)",
    )
    sb.append(rowXml(summaryHeaderRow) {
      buildString {
        summaryHeaders.forEachIndexed { i, h ->
          append(inlineStrCell(col = i + 1, row = summaryHeaderRow, value = h, style = 2))
        }
      }
    })

    val sortedRollups = rollups.values.sortedWith(
      compareByDescending<PersonRollup> { it.totalMinutes }.thenBy { it.displayName.lowercase(Locale.ROOT) }
    )
    val summaryStartRow = rowIndex
    sortedRollups.forEach { p ->
      val r = rowIndex++
      sb.append(rowXml(r) {
        buildString {
          append(inlineStrCell(col = 1, row = r, value = p.displayName, style = 0))
          append(integerCell(col = 2, row = r, value = p.projectDates.size, style = 0))
          append(integerCell(col = 3, row = r, value = p.bodegaDates.size, style = 0))
          append(integerCell(col = 4, row = r, value = p.oficinaDates.size, style = 0))
          append(integerCell(col = 5, row = r, value = p.casaDates.size, style = 0))
          append(integerCell(col = 6, row = r, value = p.workedDaysCount, style = 0))
          append(numberCell(col = 7, row = r, value = p.totalMinutes / 60.0, style = 3))
          append(numberCell(col = 8, row = r, value = p.normalMinutes / 60.0, style = 3))
          append(numberCell(col = 9, row = r, value = p.overtime50Minutes / 60.0, style = 3))
          append(numberCell(col = 10, row = r, value = p.overtime100Minutes / 60.0, style = 3))
          append(numberCell(col = 11, row = r, value = p.standbyMinutes / 60.0, style = 3))
        }
      })
    }
    val summaryEndRow = rowIndex - 1

    // Grand total row at the very bottom
    val totalRow = rowIndex
    val sumProjDays = sortedRollups.sumOf { it.projectDates.size }
    val sumBodDays = sortedRollups.sumOf { it.bodegaDates.size }
    val sumOficinaDays = sortedRollups.sumOf { it.oficinaDates.size }
    val sumCasaDays = sortedRollups.sumOf { it.casaDates.size }
    val sumWorkedDays = sortedRollups.sumOf { it.workedDaysCount }
    val sumTotalHours = sortedRollups.sumOf { it.totalMinutes } / 60.0
    val sumNormalHours = sortedRollups.sumOf { it.normalMinutes } / 60.0
    val sumExtra50Hours = sortedRollups.sumOf { it.overtime50Minutes } / 60.0
    val sumExtra100Hours = sortedRollups.sumOf { it.overtime100Minutes } / 60.0
    val sumStandbyHours = sortedRollups.sumOf { it.standbyMinutes } / 60.0

    sb.append(rowXml(totalRow) {
      if (summaryEndRow >= summaryStartRow) {
        buildString {
          append(inlineStrCell(col = 1, row = totalRow, value = "TOTAL EQUIPO", style = 5))
          append(formulaIntegerCell(col = 2, row = totalRow, formula = "SUM(B$summaryStartRow:B$summaryEndRow)", cached = sumProjDays, style = 5))
          append(formulaIntegerCell(col = 3, row = totalRow, formula = "SUM(C$summaryStartRow:C$summaryEndRow)", cached = sumBodDays, style = 5))
          append(formulaIntegerCell(col = 4, row = totalRow, formula = "SUM(D$summaryStartRow:D$summaryEndRow)", cached = sumOficinaDays, style = 5))
          append(formulaIntegerCell(col = 5, row = totalRow, formula = "SUM(E$summaryStartRow:E$summaryEndRow)", cached = sumCasaDays, style = 5))
          append(formulaIntegerCell(col = 6, row = totalRow, formula = "SUM(F$summaryStartRow:F$summaryEndRow)", cached = sumWorkedDays, style = 5))
          append(formulaNumberCell(col = 7, row = totalRow, formula = "SUM(G$summaryStartRow:G$summaryEndRow)", cached = sumTotalHours, style = 4))
          append(formulaNumberCell(col = 8, row = totalRow, formula = "SUM(H$summaryStartRow:H$summaryEndRow)", cached = sumNormalHours, style = 4))
          append(formulaNumberCell(col = 9, row = totalRow, formula = "SUM(I$summaryStartRow:I$summaryEndRow)", cached = sumExtra50Hours, style = 4))
          append(formulaNumberCell(col = 10, row = totalRow, formula = "SUM(J$summaryStartRow:J$summaryEndRow)", cached = sumExtra100Hours, style = 4))
          append(formulaNumberCell(col = 11, row = totalRow, formula = "SUM(K$summaryStartRow:K$summaryEndRow)", cached = sumStandbyHours, style = 4))
        }
      } else {
        buildString {
          append(inlineStrCell(col = 1, row = totalRow, value = "TOTAL EQUIPO", style = 5))
          append(integerCell(col = 2, row = totalRow, value = 0, style = 5))
          append(integerCell(col = 3, row = totalRow, value = 0, style = 5))
          append(integerCell(col = 4, row = totalRow, value = 0, style = 5))
          append(integerCell(col = 5, row = totalRow, value = 0, style = 5))
          append(integerCell(col = 6, row = totalRow, value = 0, style = 5))
          append(numberCell(col = 7, row = totalRow, value = 0.0, style = 4))
          append(numberCell(col = 8, row = totalRow, value = 0.0, style = 4))
          append(numberCell(col = 9, row = totalRow, value = 0.0, style = 4))
          append(numberCell(col = 10, row = totalRow, value = 0.0, style = 4))
          append(numberCell(col = 11, row = totalRow, value = 0.0, style = 4))
        }
      }
    })

    sb.append("</sheetData></worksheet>")
    return sb.toString()
  }

  private fun buildUserProfileWorksheetXml(
    member: KnownMember,
    statsPerMonth: List<UserMonthlyProfileStats>,
  ): String {
    val sb = StringBuilder(16384)
    sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    sb.append("<cols>")
    // Columns 1..7 serve nicely for the 7-day Mon..Sun calendar AND columns 1..11 for KPI / Legend
    for (col in 1..11) {
      val width = when (col) {
        1 -> 20
        in 2..7 -> 17
        else -> 16
      }
      sb.append("""<col min="$col" max="$col" width="$width" customWidth="1"/>""")
    }
    sb.append("</cols>")
    sb.append("<sheetData>")

    var rowIndex = 1
    val codeNote = if (member.userCode.isNotBlank()) " · Cód. ${member.userCode}" else ""
    val emailNote = if (member.email.contains("@")) " (${member.email})" else ""
    val headerRow = rowIndex++
    sb.append(rowXml(headerRow) {
      inlineStrCell(col = 1, row = headerRow, value = "Ficha Laboral · ${member.displayName}$codeNote$emailNote", style = 1)
    })

    // Legend row at top of profile sheet
    val legendRow = rowIndex++
    sb.append(rowXml(legendRow) {
      buildString {
        append(inlineStrCell(col = 1, row = legendRow, value = "Leyenda calendario:", style = 0))
        append(inlineStrCell(col = 2, row = legendRow, value = "Proyecto", style = 6))
        append(inlineStrCell(col = 3, row = legendRow, value = "Oficina", style = 28))
        append(inlineStrCell(col = 4, row = legendRow, value = "Bodega", style = 7))
        append(inlineStrCell(col = 5, row = legendRow, value = "Viaje", style = 22))
        append(inlineStrCell(col = 6, row = legendRow, value = "Curso", style = 23))
        append(inlineStrCell(col = 7, row = legendRow, value = "Congreso", style = 24))
        append(inlineStrCell(col = 8, row = legendRow, value = "Standby", style = 25))
        append(inlineStrCell(col = 9, row = legendRow, value = "100% Extra", style = 8))
        append(inlineStrCell(col = 10, row = legendRow, value = "Casa", style = 9))
        append(inlineStrCell(col = 11, row = legendRow, value = "Pendiente", style = 10))
      }
    })

    statsPerMonth.forEach { stats ->
      rowIndex++ // Blank spacer
      val monthTitle = formatSpanishMonthTitle(stats.monthKey)
      val mTitleRow = rowIndex++
      sb.append(rowXml(mTitleRow) {
        inlineStrCell(col = 1, row = mTitleRow, value = "Resumen Mensual · $monthTitle", style = 1)
      })

      // Monthly KPI headers & values
      val kpiHeaderRow = rowIndex++
      val kpiHeaders = listOf(
        "Mes",
        "Total mes (h)",
        "Normales (h)",
        "Extra 50% (h)",
        "Extra 100% (h)",
        "Standby (h)",
        "Días Proyecto",
        "Días Bodega",
        "Días Oficina",
        "Días Casa",
        "Días 100%",
      )
      sb.append(rowXml(kpiHeaderRow) {
        buildString {
          kpiHeaders.forEachIndexed { i, h ->
            append(inlineStrCell(col = i + 1, row = kpiHeaderRow, value = h, style = 2))
          }
        }
      })

      val kpiValRow = rowIndex++
      sb.append(rowXml(kpiValRow) {
        buildString {
          append(inlineStrCell(col = 1, row = kpiValRow, value = monthTitle, style = 5))
          append(numberCell(col = 2, row = kpiValRow, value = stats.totalMinutes / 60.0, style = 4))
          append(numberCell(col = 3, row = kpiValRow, value = stats.normalMinutes / 60.0, style = 4))
          append(numberCell(col = 4, row = kpiValRow, value = stats.overtime50Minutes / 60.0, style = 4))
          append(numberCell(col = 5, row = kpiValRow, value = stats.overtime100Minutes / 60.0, style = 4))
          append(numberCell(col = 6, row = kpiValRow, value = stats.standbyMinutes / 60.0, style = 4))
          append(integerCell(col = 7, row = kpiValRow, value = stats.projectDaysCount, style = 5))
          append(integerCell(col = 8, row = kpiValRow, value = stats.bodegaDaysCount, style = 5))
          append(integerCell(col = 9, row = kpiValRow, value = stats.oficinaDaysCount, style = 5))
          append(integerCell(col = 10, row = kpiValRow, value = stats.casaDaysCount, style = 5))
          append(integerCell(col = 11, row = kpiValRow, value = stats.extra100DaysCount, style = 5))
        }
      })

      // Weekly Breakdown table
      rowIndex++
      val wkHeaderRow = rowIndex++
      val wkHeaders = listOf(
        "Semana",
        "Días Proyecto",
        "Días Bodega",
        "Días Casa",
        "Total semana (h)",
        "Normales (h)",
        "Extra 50% (h)",
        "Extra 100% (h)",
        "Standby (h)",
      )
      sb.append(rowXml(wkHeaderRow) {
        buildString {
          wkHeaders.forEachIndexed { i, h ->
            append(inlineStrCell(col = i + 1, row = wkHeaderRow, value = h, style = 2))
          }
        }
      })

      stats.weeklyBreakdown.forEach { wk ->
        val r = rowIndex++
        sb.append(rowXml(r) {
          buildString {
            append(inlineStrCell(col = 1, row = r, value = wk.weekLabel, style = 0))
            append(integerCell(col = 2, row = r, value = wk.projectDays, style = 0))
            append(integerCell(col = 3, row = r, value = wk.bodegaDays, style = 0))
            append(integerCell(col = 4, row = r, value = wk.casaDays, style = 0))
            append(numberCell(col = 5, row = r, value = wk.totalMinutes / 60.0, style = 3))
            append(numberCell(col = 6, row = r, value = wk.normalMinutes / 60.0, style = 3))
            append(numberCell(col = 7, row = r, value = wk.overtime50Minutes / 60.0, style = 3))
            append(numberCell(col = 8, row = r, value = wk.overtime100Minutes / 60.0, style = 3))
            append(numberCell(col = 9, row = r, value = wk.standbyMinutes / 60.0, style = 3))
          }
        })
      }

      // Color-coded Monthly Calendar Grid (Lun .. Dom)
      rowIndex++
      val calTitleRow = rowIndex++
      sb.append(rowXml(calTitleRow) {
        inlineStrCell(col = 1, row = calTitleRow, value = "Calendario Ilustrativo · $monthTitle", style = 1)
      })

      val dowHeaderRow = rowIndex++
      val dowLabels = listOf("Lunes", "Martes", "Miércoles", "Jueves", "Viernes", "Sábado", "Domingo")
      sb.append(rowXml(dowHeaderRow) {
        buildString {
          dowLabels.forEachIndexed { i, label ->
            append(inlineStrCell(col = i + 1, row = dowHeaderRow, value = label, style = 2))
          }
        }
      })

      val firstDow = stats.calendarDays.firstOrNull()?.dayOfWeekMondayFirst ?: 1
      val paddedCells = MutableList(firstDow - 1) { null as com.example.model.CalendarDayEntry? } +
        stats.calendarDays
      val trailing = (7 - (paddedCells.size % 7)) % 7
      val fullGrid = paddedCells + List(trailing) { null }

      fullGrid.chunked(7).forEach { weekSlice ->
        val r = rowIndex++
        sb.append("""<row r="$r" ht="44" customHeight="1">""")
        weekSlice.forEachIndexed { colIdx, dayEntry ->
          val col = colIdx + 1
          if (dayEntry == null) {
            sb.append(inlineStrCell(col = col, row = r, value = "", style = 10))
          } else {
            val styleIdx = when (dayEntry.category) {
              CalendarDayCategory.PROJECT -> 6
              CalendarDayCategory.OFICINA -> 28
              CalendarDayCategory.BODEGA -> 7
              CalendarDayCategory.VIAJE -> 22
              CalendarDayCategory.CURSO -> 23
              CalendarDayCategory.CONGRESO -> 24
              CalendarDayCategory.STANDBY -> 25
              CalendarDayCategory.WORK_100 -> 8
              CalendarDayCategory.CASA -> 9
              CalendarDayCategory.FUTURE -> 10
            }
            val dayNum = dayEntry.dayOfMonth.toString().padStart(2, '0')
            val cellLabel = when (dayEntry.category) {
              CalendarDayCategory.FUTURE -> "$dayNum\nPendiente"
              CalendarDayCategory.CASA -> "$dayNum\nCasa\n0.00 h"
              else -> {
                val hoursStr = String.format(Locale.US, "%.2f h", dayEntry.totalMinutes / 60.0)
                val projTag = when (dayEntry.category) {
                  CalendarDayCategory.WORK_100 -> "100% Extra"
                  CalendarDayCategory.STANDBY -> "Standby"
                  CalendarDayCategory.OFICINA -> "Oficina"
                  CalendarDayCategory.BODEGA -> "Bodega"
                  CalendarDayCategory.VIAJE -> "Viaje"
                  CalendarDayCategory.CURSO -> "Curso"
                  CalendarDayCategory.CONGRESO -> "Congreso"
                  else -> dayEntry.records.firstOrNull {
                    it.resolvedWorkType == AttendanceWorkType.PROYECTO
                  }?.projectName?.take(14) ?: "Proyecto"
                }
                "$dayNum\n$projTag\n$hoursStr"
              }
            }
            sb.append(inlineStrCell(col = col, row = r, value = cellLabel, style = styleIdx))
          }
        }
        sb.append("</row>")
      }
    }

    sb.append("</sheetData></worksheet>")
    return sb.toString()
  }

  private fun buildSupervisorApprovalsWorksheetXml(
    approvalRequests: List<AttendanceApprovalRequest>,
    projects: List<Project>,
    workerProfiles: List<WorkerProfile>,
  ): String {
    val projectsById = projects.associateBy { it.id }
    val supervisorResolutions = approvalRequests
      .filter { req ->
        if (req.resolvedStatus == ApprovalStatus.PENDING) return@filter false
        when {
          req.resolvedByRole.equals(CollaboratorRole.SUPERVISOR.name, ignoreCase = true) -> true
          req.resolvedByRole.isBlank() -> {
            val resolverEmail = req.resolvedByEmail.trim().lowercase(Locale.ROOT)
            val proj = projectsById[req.projectId]
            resolverEmail.isNotBlank() &&
              proj != null &&
              proj.isSupervisor(resolverEmail) &&
              !proj.ownerEmail.equals(resolverEmail, ignoreCase = true) &&
              proj.adminEmails.none { it.equals(resolverEmail, ignoreCase = true) }
          }
          else -> false
        }
      }
      .sortedByDescending { it.resolvedAtMillis.coerceAtLeast(it.requestedAtMillis) }

    val sb = StringBuilder(8192)
    sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    sb.append("""<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""")
    sb.append("<cols>")
    sb.append("""<col min="1" max="1" width="12" customWidth="1"/>""") // Código
    sb.append("""<col min="2" max="2" width="24" customWidth="1"/>""") // Proyecto
    sb.append("""<col min="3" max="3" width="14" customWidth="1"/>""") // Fecha asistencia
    sb.append("""<col min="4" max="4" width="18" customWidth="1"/>""") // Tipo de solicitud
    sb.append("""<col min="5" max="5" width="14" customWidth="1"/>""") // Estado
    sb.append("""<col min="6" max="6" width="22" customWidth="1"/>""") // Solicitado por
    sb.append("""<col min="7" max="7" width="14" customWidth="1"/>""") // Rol solicitante
    sb.append("""<col min="8" max="8" width="22" customWidth="1"/>""") // Técnico afectado
    sb.append("""<col min="9" max="9" width="24" customWidth="1"/>""") // Horario solicitado
    sb.append("""<col min="10" max="10" width="13" customWidth="1"/>""") // Modalidad
    sb.append("""<col min="11" max="11" width="24" customWidth="1"/>""") // Supervisor que resolvió
    sb.append("""<col min="12" max="12" width="19" customWidth="1"/>""") // Fecha resolución
    sb.append("""<col min="13" max="13" width="32" customWidth="1"/>""") // Observación / Motivo
    sb.append("</cols>")
    sb.append("<sheetData>")

    var rowIndex = 1
    val titleRow = rowIndex++
    sb.append(rowXml(titleRow) {
      inlineStrCell(col = 1, row = titleRow, value = "Registro de Aprobaciones del Supervisor", style = 1)
    })

    rowIndex++ // Blank spacer

    val headerRow = rowIndex++
    val headers = listOf(
      "Código",
      "Proyecto",
      "Fecha asistencia",
      "Tipo de solicitud",
      "Estado",
      "Solicitado por",
      "Rol solicitante",
      "Técnico afectado",
      "Horario solicitado",
      "Modalidad",
      "Supervisor que resolvió",
      "Fecha resolución",
      "Observación / Motivo",
    )
    sb.append(rowXml(headerRow) {
      buildString {
        headers.forEachIndexed { i, h ->
          append(inlineStrCell(col = i + 1, row = headerRow, value = h, style = 2))
        }
      }
    })

    val fmt = SimpleDateFormat("dd-MM-yyyy HH:mm", Locale.US)
    if (supervisorResolutions.isEmpty()) {
      val r = rowIndex++
      sb.append(rowXml(r) {
        inlineStrCell(col = 1, row = r, value = "No hay aprobaciones ni rechazos registrados por Supervisores", style = 0)
      })
    } else {
      supervisorResolutions.forEach { req ->
        val r = rowIndex++
        val code = req.projectCode.ifBlank { projectsById[req.projectId]?.code.orEmpty() }.ifBlank { "—" }
        val projName = req.projectName.ifBlank { projectsById[req.projectId]?.name.orEmpty() }.ifBlank { "—" }
        val requesterLabel = resolveProfileDisplayName(
          email = req.requesterEmail,
          fallbackName = req.requesterName,
          workerProfiles = workerProfiles,
          projects = projects,
        ).ifBlank { req.requesterEmail.ifBlank { "—" } }
        val targetLabel = resolveProfileDisplayName(
          email = req.targetUserEmail,
          fallbackName = req.targetUserName,
          workerProfiles = workerProfiles,
          projects = projects,
        ).ifBlank { req.targetUserEmail.ifBlank { "—" } }
        val supervisorLabel = resolveProfileDisplayName(
          email = req.resolvedByEmail,
          fallbackName = req.resolvedByName,
          workerProfiles = workerProfiles,
          projects = projects,
        ).ifBlank { req.resolvedByEmail.ifBlank { "Supervisor" } }
        val scheduleLabel = if (req.resolvedWorkType == AttendanceWorkType.CASA) {
          "001 · En casa"
        } else {
          buildString {
            append("Ing ${formatExcelTimeNoLeadingZero(req.entryTime)}")
            if (req.lunchTime.isNotBlank()) append(" · Alm ${formatLunchWindow(req.lunchTime)}")
            if (req.exitTime.isNotBlank()) append(" · Sal ${formatExcelTimeNoLeadingZero(req.exitTime)}")
            if (req.holiday) append(" · Feriado")
          }
        }
        val modalityLabel = if (
          req.resolvedWorkType == AttendanceWorkType.PROYECTO &&
          req.resolvedModality == AttendanceModality.STANDBY
        ) {
          AttendanceModality.STANDBY.label
        } else {
          AttendanceModality.NORMAL.label
        }
        val resolvedAtLabel = req.resolvedAtMillis
          .takeIf { it > 0L }
          ?.let { fmt.format(Date(it)) }
          ?: "—"
        val noteOrReason = req.resolutionNote.ifBlank { req.note }.ifBlank { "—" }
        val statusStyle = if (req.resolvedStatus == ApprovalStatus.APPROVED) 26 else 27

        sb.append(rowXml(r) {
          buildString {
            append(inlineStrCell(col = 1, row = r, value = code, style = 0))
            append(inlineStrCell(col = 2, row = r, value = projName, style = 0))
            append(inlineStrCell(col = 3, row = r, value = formatExcelDateDash(req.displayDate, req.dateKey), style = 0))
            append(inlineStrCell(col = 4, row = r, value = req.resolvedType.label, style = 0))
            append(inlineStrCell(col = 5, row = r, value = req.resolvedStatus.label, style = statusStyle))
            append(inlineStrCell(col = 6, row = r, value = requesterLabel, style = 0))
            append(inlineStrCell(col = 7, row = r, value = req.resolvedRequesterRole.shortLabel, style = 0))
            append(inlineStrCell(col = 8, row = r, value = targetLabel, style = 0))
            append(inlineStrCell(col = 9, row = r, value = scheduleLabel, style = 0))
            append(inlineStrCell(col = 10, row = r, value = modalityLabel, style = 0))
            append(inlineStrCell(col = 11, row = r, value = supervisorLabel, style = 0))
            append(inlineStrCell(col = 12, row = r, value = resolvedAtLabel, style = 0))
            append(inlineStrCell(col = 13, row = r, value = noteOrReason, style = 0))
          }
        })
      }
    }

    rowIndex++ // Blank spacer
    val approvedCount = supervisorResolutions.count { it.resolvedStatus == ApprovalStatus.APPROVED }
    val rejectedCount = supervisorResolutions.count { it.resolvedStatus == ApprovalStatus.REJECTED }
    val summaryRow = rowIndex
    sb.append(rowXml(summaryRow) {
      buildString {
        append(inlineStrCell(col = 1, row = summaryRow, value = "Aprobadas Supervisor", style = 5))
        append(integerCell(col = 2, row = summaryRow, value = approvedCount, style = 26))
        append(inlineStrCell(col = 3, row = summaryRow, value = "Rechazadas Supervisor", style = 5))
        append(integerCell(col = 4, row = summaryRow, value = rejectedCount, style = 27))
        append(inlineStrCell(col = 5, row = summaryRow, value = "Total gestionadas", style = 5))
        append(integerCell(col = 6, row = summaryRow, value = supervisorResolutions.size, style = 5))
      }
    })

    sb.append("</sheetData></worksheet>")
    return sb.toString()
  }

  private fun bestMemberName(
    record: AttendanceRecord,
    workerProfiles: List<WorkerProfile> = emptyList(),
    projects: List<Project> = emptyList(),
  ): String = resolveProfileDisplayName(
    email = record.normalizedEmail.ifBlank { record.userId },
    fallbackName = record.userName,
    workerProfiles = workerProfiles,
    projects = projects,
  ).ifBlank { "Integrante" }

  private fun normalizePersonName(raw: String): String =
    normalizePersonNameForDedup(raw)

  private fun bestMemberCode(
    record: AttendanceRecord,
    workerProfiles: List<WorkerProfile> = emptyList(),
    @Suppress("UNUSED_PARAMETER") projects: List<Project> = emptyList(),
  ): String {
    val recCode = normalizeUserCode(record.userCode)
    val direct = resolveWorkerProfileForIdentity(
      workerProfiles = workerProfiles,
      email = record.normalizedEmail,
      userCode = recCode,
      uid = record.userId,
    )
    if (direct != null && direct.normalizedUserCode.isNotBlank()) return direct.normalizedUserCode
    if (recCode.isNotBlank()) return recCode
    val normName = normalizePersonName(bestMemberName(record, workerProfiles, projects))
    if (normName.isNotBlank()) {
      val nameMatches = workerProfiles.filter { normalizePersonName(it.bestDisplayName()) == normName }
      if (nameMatches.size == 1) return nameMatches.first().normalizedUserCode
    }
    return ""
  }

  private fun formatSpanishMonthTitle(monthKey: String): String {
    val parts = monthKey.split("-")
    val year = parts.getOrNull(0)?.toIntOrNull() ?: return monthKey
    val month = parts.getOrNull(1)?.toIntOrNull() ?: return monthKey
    val name = spanishMonths.getOrElse(month - 1) { monthKey }
    return "$name $year"
  }

  private fun uniqueSheetName(raw: String, usedLower: MutableSet<String>): String {
    val cleaned = raw
      .replace(Regex("""[:\\/?*\[\]]"""), " ")
      .replace(Regex("""\s+"""), " ")
      .trim()
      .trim('\'')
      .ifBlank { "Hoja" }
      .take(31)
      .trimEnd('\'')
      .ifBlank { "Hoja" }
    var candidate = if (cleaned.equals("History", ignoreCase = true)) "Historial" else cleaned
    var counter = 2
    while (!usedLower.add(candidate.lowercase(Locale.ROOT))) {
      val suffix = " ($counter)"
      candidate = (cleaned.take(31 - suffix.length).trimEnd('\'') + suffix).ifBlank { "Hoja$counter" }
      counter++
    }
    return candidate
  }

  private fun buildContentTypesXml(sheetCount: Int): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">""")
    append("""<Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/>""")
    append("""<Default Extension="xml" ContentType="application/xml"/>""")
    append("""<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>""")
    append("""<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>""")
    append("""<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>""")
    append("""<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>""")
    for (i in 1..sheetCount) {
      append("""<Override PartName="/xl/worksheets/sheet$i.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>""")
    }
    append("</Types>")
  }

  private fun buildRootRelsXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""" +
      """<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>""" +
      """<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>""" +
      """<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>""" +
      """</Relationships>"""

  private fun buildCorePropsXml(): String {
    val isoNow = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
      timeZone = java.util.TimeZone.getTimeZone("UTC")
    }.format(Date())
    return """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">""" +
      """<dc:creator>Avance WTG</dc:creator>""" +
      """<cp:lastModifiedBy>Avance WTG</cp:lastModifiedBy>""" +
      """<dcterms:created xsi:type="dcterms:W3CDTF">$isoNow</dcterms:created>""" +
      """<dcterms:modified xsi:type="dcterms:W3CDTF">$isoNow</dcterms:modified>""" +
      """</cp:coreProperties>"""
  }

  private fun buildAppPropsXml(sheets: List<SheetSpec>): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">""")
    append("""<Application>Microsoft Excel</Application>""")
    append("""<DocSecurity>0</DocSecurity>""")
    append("""<ScaleCrop>false</ScaleCrop>""")
    append("""<HeadingPairs><vt:vector size="2" baseType="variant"><vt:variant><vt:lpstr>Hojas de cálculo</vt:lpstr></vt:variant><vt:variant><vt:i4>${sheets.size}</vt:i4></vt:variant></vt:vector></HeadingPairs>""")
    append("""<TitlesOfParts><vt:vector size="${sheets.size}" baseType="lpstr">""")
    sheets.forEach { spec ->
      append("""<vt:lpstr>${escapeXml(spec.sheetName)}</vt:lpstr>""")
    }
    append("""</vt:vector></TitlesOfParts>""")
    append("""<LinksUpToDate>false</LinksUpToDate>""")
    append("""<SharedDoc>false</SharedDoc>""")
    append("""<HyperlinksChanged>false</HyperlinksChanged>""")
    append("""<AppVersion>16.0300</AppVersion>""")
    append("""</Properties>""")
  }

  private fun buildWorkbookXml(sheets: List<SheetSpec>): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">""")
    append("""<bookViews><workbookView xWindow="0" yWindow="0" windowWidth="28800" windowHeight="17400"/></bookViews>""")
    append("<sheets>")
    sheets.forEachIndexed { index, spec ->
      val idx = index + 1
      append("""<sheet name="${escapeXml(spec.sheetName)}" sheetId="$idx" r:id="rId$idx"/>""")
    }
    append("</sheets>")
    append("""<calcPr calcId="191029" fullCalcOnLoad="1"/>""")
    append("</workbook>")
  }

  private fun buildWorkbookRelsXml(sheetCount: Int): String = buildString {
    append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
    append("""<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">""")
    for (i in 1..sheetCount) {
      append("""<Relationship Id="rId$i" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet$i.xml"/>""")
    }
    val styleId = sheetCount + 1
    append("""<Relationship Id="rId$styleId" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>""")
    append("</Relationships>")
  }

  private fun buildStylesXml(): String =
    """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
      """<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">""" +
      """<numFmts count="1">""" +
      """<numFmt numFmtId="164" formatCode="0.00&quot; h&quot;"/>""" +
      """</numFmts>""" +
      """<fonts count="13">""" +
      """<font><sz val="11"/><color rgb="FF1A1C19"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="14"/><color rgb="FF1B4332"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF1B4332"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF084298"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF7A4100"/><name val="Calibri"/></font>""" +
      """<font><sz val="10"/><color rgb="FF495057"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF0C5460"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF4A148C"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF7B1F43"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF795500"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF842029"/><name val="Calibri"/></font>""" +
      """<font><b/><sz val="11"/><color rgb="FF283593"/><name val="Calibri"/></font>""" +
      """</fonts>""" +
      """<fills count="14">""" +
      """<fill><patternFill patternType="none"/></fill>""" +
      """<fill><patternFill patternType="gray125"/></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FF2D6A4F"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFD8F3DC"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFCFE2FF"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFFE5B4"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFEAE6F3"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFF5F7F6"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFD6F3FA"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFEADCF8"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFADCE8"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFFFF1C7"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFF8D7DA"/><bgColor indexed="64"/></patternFill></fill>""" +
      """<fill><patternFill patternType="solid"><fgColor rgb="FFE0E5FA"/><bgColor indexed="64"/></patternFill></fill>""" +
      """</fills>""" +
      """<borders count="2">""" +
      """<border><left/><right/><top/><bottom/><diagonal/></border>""" +
      """<border><left style="thin"><color rgb="FFCBD5CE"/></left><right style="thin"><color rgb="FFCBD5CE"/></right><top style="thin"><color rgb="FFCBD5CE"/></top><bottom style="thin"><color rgb="FFCBD5CE"/></bottom><diagonal/></border>""" +
      """</borders>""" +
      """<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>""" +
      """<cellXfs count="31">""" +
      // 0: Normal body
      """<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>""" +
      // 1: Section Title
      """<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>""" +
      // 2: Header
      """<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 3: Body decimal hours (0.00 h)
      """<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>""" +
      // 4: Total decimal hours bold highlight
      """<xf numFmtId="164" fontId="3" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 5: Total text/int highlight
      """<xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 6: Calendar PROJECT (green)
      """<xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 7: Calendar BODEGA (blue)
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 8: Calendar WORK_100 (amber)
      """<xf numFmtId="0" fontId="5" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 9: Calendar / Row CASA (soft lavender)
      """<xf numFmtId="0" fontId="6" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 10: Calendar FUTURE (light gray)
      """<xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 11: Detail Row BODEGA text
      """<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 12: Detail Row BODEGA decimal (0.00 h)
      """<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 13: Detail Row VIAJE text
      """<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 14: Detail Row VIAJE decimal (0.00 h)
      """<xf numFmtId="164" fontId="7" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 15: Detail Row CURSO text
      """<xf numFmtId="0" fontId="8" fillId="9" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 16: Detail Row CURSO decimal (0.00 h)
      """<xf numFmtId="164" fontId="8" fillId="9" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 17: Detail Row CONGRESO text
      """<xf numFmtId="0" fontId="9" fillId="10" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 18: Detail Row CONGRESO decimal (0.00 h)
      """<xf numFmtId="164" fontId="9" fillId="10" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 19: Detail Row STANDBY text
      """<xf numFmtId="0" fontId="10" fillId="11" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 20: Detail Row STANDBY decimal (0.00 h)
      """<xf numFmtId="164" fontId="10" fillId="11" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 21: Detail Row CASA decimal (0.00 h)
      """<xf numFmtId="164" fontId="6" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 22: Calendar VIAJE
      """<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 23: Calendar CURSO
      """<xf numFmtId="0" fontId="8" fillId="9" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 24: Calendar CONGRESO
      """<xf numFmtId="0" fontId="9" fillId="10" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 25: Calendar STANDBY
      """<xf numFmtId="0" fontId="10" fillId="11" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 26: Status APPROVED badge (green bold)
      """<xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 27: Status REJECTED badge (red bold)
      """<xf numFmtId="0" fontId="11" fillId="12" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>""" +
      // 28: Calendar OFICINA (indigo)
      """<xf numFmtId="0" fontId="12" fillId="13" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>""" +
      // 29: Detail Row OFICINA text
      """<xf numFmtId="0" fontId="12" fillId="13" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      // 30: Detail Row OFICINA decimal (0.00 h)
      """<xf numFmtId="164" fontId="12" fillId="13" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>""" +
      """</cellXfs>""" +
      """<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>""" +
      """<dxfs count="0"/>""" +
      """<tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>""" +
      """</styleSheet>"""

  private inline fun rowXml(rowNumber: Int, content: () -> String): String =
    """<row r="$rowNumber">${content()}</row>"""

  private fun cellRef(col: Int, row: Int): String {
    var n = col
    val letters = StringBuilder()
    while (n > 0) {
      val rem = (n - 1) % 26
      letters.append(('A'.code + rem).toChar())
      n = (n - 1) / 26
    }
    return "${letters.reverse()}$row"
  }

  private fun inlineStrCell(col: Int, row: Int, value: String, style: Int): String {
    val safeVal = escapeXml(value)
    val spaceAttr = if (safeVal.isNotEmpty()) """ xml:space="preserve"""" else ""
    return """<c r="${cellRef(col, row)}" s="$style" t="inlineStr"><is><t$spaceAttr>$safeVal</t></is></c>"""
  }

  private fun integerCell(col: Int, row: Int, value: Int, style: Int): String =
    """<c r="${cellRef(col, row)}" s="$style"><v>$value</v></c>"""

  private fun numberCell(col: Int, row: Int, value: Double, style: Int): String {
    val safe = if (value.isFinite()) value else 0.0
    val formatted = String.format(Locale.US, "%.2f", safe)
    return """<c r="${cellRef(col, row)}" s="$style"><v>$formatted</v></c>"""
  }

  private fun formulaIntegerCell(col: Int, row: Int, formula: String, cached: Int, style: Int): String =
    """<c r="${cellRef(col, row)}" s="$style"><f>${escapeXml(formula)}</f><v>$cached</v></c>"""

  private fun formulaNumberCell(col: Int, row: Int, formula: String, cached: Double, style: Int): String {
    val safe = if (cached.isFinite()) cached else 0.0
    val formatted = String.format(Locale.US, "%.2f", safe)
    return """<c r="${cellRef(col, row)}" s="$style"><f>${escapeXml(formula)}</f><v>$formatted</v></c>"""
  }

  private fun escapeXml(raw: String): String = buildString(raw.length + 8) {
    var i = 0
    while (i < raw.length) {
      val cp = raw.codePointAt(i)
      i += Character.charCount(cp)
      when (cp) {
        '&'.code -> append("&amp;")
        '<'.code -> append("&lt;")
        '>'.code -> append("&gt;")
        '"'.code -> append("&quot;")
        '\''.code -> append("&apos;")
        else -> {
          val validXmlChar = cp == 0x9 || cp == 0xA || cp == 0xD ||
            (cp in 0x20..0xD7FF) ||
            (cp in 0xE000..0xFFFD) ||
            (cp in 0x10000..0x10FFFF)
          if (validXmlChar) appendCodePoint(cp)
        }
      }
    }
  }

  private fun writeZipEntry(zip: ZipOutputStream, entryName: String, content: String) {
    zip.putNextEntry(ZipEntry(entryName))
    zip.write(content.toByteArray(Charsets.UTF_8))
    zip.closeEntry()
  }
}
