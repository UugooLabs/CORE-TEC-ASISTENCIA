import {
  ADMIN_TIERS,
  STANDALONE_BODEGA_PROJECT_ID,
  STANDALONE_OFICINA_PROJECT_ID,
  TODAY_FIXED_WORK_TYPES,
  WORK_TYPES,
  adminTierForEmail,
  approvalNotificationKey,
  buildAttendanceMemberDetailGroups,
  clampModalityForWorkType,
  computeRecordOvertimeMap,
  configuredWeeklyScheduleMinutes,
  createStandaloneAttendanceProject,
  currentTimeHhMm,
  currentTodayDateKey,
  defaultOvertimePolicy,
  effectiveIsApproverAdmin,
  effectiveIsSupervisor,
  effectiveRoleForProject,
  filterMyAndMarkedAttendanceRecords,
  formatDisplayDate,
  formatDurationMinutes,
  formatHoursDecimal,
  formatLunchWindow,
  formatRecordLocationSummary,
  isAttendanceLateOver10Min,
  isProjectAdmin,
  isStandaloneAttendanceProjectId,
  labelForWorkType,
  netMinutesFromGrossSpan,
  normalizeCodeCatalog,
  normalizeEmail,
  normalizePolicy,
  parseTimeToMinutes,
  pillLabelForWorkType,
  predefinedProjectCrewMembers,
  recordBelongsToUser,
  recordDurationMinutes,
  resolveProfileDisplayName,
  selectableWorkTypesFor,
} from './models.js';
import {
  deleteAttendanceRecord,
  submitAttendanceApprovalRequests,
  updateProjectOvertimePolicy,
  updateWorkspaceSchedulePolicy,
  upsertAttendanceBatch,
} from './repository.js';
import { captureGpsCoordinates, esc, openModal, showToast } from './ui-helpers.js';
import { openWorkerFichaDetailModal } from './views-profiles.js';
import { downloadExcelWorkbook } from './xlsx-exporter.js';

const MONTHS_ES = [
  'Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio',
  'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre',
];

function formatMonthTitleEs(monthKey) {
  const [yStr, mStr] = String(monthKey || '').split('-');
  const y = Number(yStr);
  const m = Number(mStr);
  if (!y || !m || m < 1 || m > 12) return monthKey || '';
  return `${MONTHS_ES[m - 1]} ${y}`;
}

function shiftMonthKey(monthKey, delta) {
  const [yStr, mStr] = String(monthKey || currentTodayDateKey().slice(0, 7)).split('-');
  const y = Number(yStr) || new Date().getFullYear();
  const m = Number(mStr) || new Date().getMonth() + 1;
  const d = new Date(y, m - 1 + delta, 1);
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`;
}

function summarizeScheduleLabel(policy) {
  const pol = normalizePolicy(policy || defaultOvertimePolicy());
  const weeklyStr = formatDurationMinutes(configuredWeeklyScheduleMinutes(pol));
  const base = pol.useDailySchedule
    ? `L-J ${pol.monWindow || '08:00-18:00'} · V ${pol.friWindow || '08:00-13:00'} (${weeklyStr} · 1h colación/día)`
    : `${pol.weeklyStandardHours || 42}h semanales (1h colación/día)`;
  const half = [
    pol.saturday50 && !pol.saturday100 ? 'Sáb' : null,
    pol.sunday50 && !pol.sunday100 ? 'Dom' : null,
  ].filter(Boolean).join('/');
  const special = [
    pol.saturday100 ? 'Sáb' : null,
    pol.sunday100 ? 'Dom' : null,
    pol.holiday100 ? 'Fer' : null,
  ].filter(Boolean).join('/') || 'Sin 100%';
  return `${base}${half ? ` · 50%: ${half}` : ''} · 100%: ${special}`;
}

function buildPolicyByProjectMap(activeProjects, workspaceSchedules = {}) {
  const map = {};
  (activeProjects || []).forEach((p) => {
    map[p.id] = normalizePolicy(p.overtimePolicy || defaultOvertimePolicy());
  });
  map[STANDALONE_OFICINA_PROJECT_ID] = normalizePolicy(workspaceSchedules?.[STANDALONE_OFICINA_PROJECT_ID] || defaultOvertimePolicy());
  map[STANDALONE_BODEGA_PROJECT_ID] = normalizePolicy(workspaceSchedules?.[STANDALONE_BODEGA_PROJECT_ID] || defaultOvertimePolicy());
  return map;
}

function resolveStandaloneAdminContext(state, activeProjects) {
  const adminEmailsSet = new Set();
  const adminTiers = {};
  for (const p of activeProjects || []) {
    if (normalizeEmail(p.ownerEmail)) {
      const oem = normalizeEmail(p.ownerEmail);
      adminEmailsSet.add(oem);
      adminTiers[oem] = 'PLATINUM';
    }
    for (const em of p.adminEmails || []) {
      const clean = normalizeEmail(em);
      if (!clean) continue;
      adminEmailsSet.add(clean);
      const t = adminTierForEmail(p, clean) || 'NORMAL';
      const prevRank = ADMIN_TIERS[adminTiers[clean]]?.rank || 0;
      if ((ADMIN_TIERS[t]?.rank || 0) > prevRank) adminTiers[clean] = t;
    }
  }
  for (const w of state.workerProfiles || []) {
    const clean = normalizeEmail(w.email);
    if (!clean) continue;
    if (w.role === 'ADMIN' || w.role === 'OWNER') {
      adminEmailsSet.add(clean);
      const t = ADMIN_TIERS[String(w.adminTier || '').toUpperCase()] ? String(w.adminTier).toUpperCase() : 'NORMAL';
      const prevRank = ADMIN_TIERS[adminTiers[clean]]?.rank || 0;
      if ((ADMIN_TIERS[t]?.rank || 0) > prevRank) adminTiers[clean] = t;
    }
  }
  if (state.capabilities?.isCorporateSolo && state.userEmail) {
    adminEmailsSet.add(state.userEmail);
    adminTiers[state.userEmail] = 'CORPORATE';
  }
  return {
    adminEmails: [...adminEmailsSet].slice(0, 30),
    adminTiers,
  };
}

function resolveClockTargetProject(state, activeProjects, codeCatalog = null) {
  const selectedProject =
    activeProjects.find((p) => p.id === state.selectedAttendanceProjectId) || activeProjects[0] || null;
  const isCorporateSolo = !!state.capabilities?.isCorporateSolo;
  const isSoloRestricted = !!state.capabilities?.isSoloRestrictedAttendance;
  if (!isSoloRestricted) return selectedProject;
  const { adminEmails, adminTiers } = resolveStandaloneAdminContext(state, activeProjects);
  return createStandaloneAttendanceProject({
    isCorporate: isCorporateSolo,
    ownerId: state.userUid,
    ownerEmail: state.userEmail,
    adminEmails,
    adminTiers,
    codeCatalog,
  });
}

export function renderAttendanceTab(state) {
  const activeProjects = state.projects.filter((p) => !p.deleted);
  const selectedProject =
    activeProjects.find((p) => p.id === state.selectedAttendanceProjectId) || activeProjects[0] || null;
  const isCorporateSolo = !!state.capabilities?.isCorporateSolo;
  const isBodegueroSolo = !!state.capabilities?.isBodegueroSolo;
  const isSoloRestricted = !!state.capabilities?.isSoloRestrictedAttendance;
  const codeCatalog = normalizeCodeCatalog(state.workspaceCodeCatalog);
  const customActivities = codeCatalog.customActivities || [];
  const clockProject = resolveClockTargetProject(state, activeProjects, codeCatalog);

  const allowedWorkTypes = selectableWorkTypesFor(isCorporateSolo, isBodegueroSolo, !!selectedProject);
  const fallbackWt = isCorporateSolo ? 'OFICINA' : isBodegueroSolo ? 'BODEGA' : 'PROYECTO';
  const selectedCustomId =
    state.attWorkType === 'CUSTOM' && customActivities.some((a) => a.id === state.attCustomActivityId)
      ? state.attCustomActivityId
      : '';
  const workType = selectedCustomId
    ? 'CUSTOM'
    : allowedWorkTypes.includes(state.attWorkType)
    ? state.attWorkType
    : fallbackWt;
  const modality = isSoloRestricted ? 'NORMAL' : clampModalityForWorkType(workType, state.attModality || 'NORMAL');
  const todayKey = currentTodayDateKey();
  const displayDate = formatDisplayDate(todayKey);
  const monthKey = state.attSelectedMonth || todayKey.slice(0, 7);
  const monthTitle = formatMonthTitleEs(monthKey);

  const allRecords = Object.values(state.attendanceByProject).flat();
  const allApprovals = Object.values(state.approvalsByProject).flat();
  const policyByProject = buildPolicyByProjectMap(activeProjects, state.workspaceSchedules);

  const isAdminPlatinumOrGold = !!state.capabilities?.canApproveAllAttendanceRequests;

  // Unread confirmations banner for current user
  const myRecentConfirmed = allApprovals
    .filter(
      (r) =>
        normalizeEmail(r.requesterEmail) === state.userEmail &&
        r.status !== 'PENDING' &&
        !state.acknowledgedApprovalKeys.includes(approvalNotificationKey(r))
    )
    .sort((a, b) => (b.resolvedAtMillis || 0) - (a.resolvedAtMillis || 0));

  const myPendingApprovals = allApprovals
    .filter((r) => r.status === 'PENDING' && normalizeEmail(r.requesterEmail) === state.userEmail)
    .sort((a, b) => (b.requestedAtMillis || 0) - (a.requestedAtMillis || 0));

  const pendingTodayCount =
    (clockProject
      ? allRecords.filter((r) => r.projectId === clockProject.id && r.dateKey === todayKey && r._hasPendingWrites).length
      : 0) +
    myPendingApprovals.filter((r) => r.dateKey === todayKey && r._hasPendingWrites).length;

  const extraForClockProj = clockProject ? (state.attExtraMembersByProject?.[clockProject.id] || []) : [];
  const rosterMembers = !isSoloRestricted && clockProject
    ? predefinedProjectCrewMembers(clockProject, extraForClockProj, state.workerProfiles, state.userEmail, state.userDisplayName)
    : [{ email: state.userEmail, displayName: resolveProfileDisplayName(state.userEmail, state.userDisplayName, state.workerProfiles, activeProjects) }];
  const allowedRosterEmails = new Set(rosterMembers.map((m) => m.email));
  const selectedMemberEmails = isSoloRestricted
    ? [state.userEmail]
    : (state.attSelectedMembers || []).filter((em) => allowedRosterEmails.has(em)).length
    ? (state.attSelectedMembers || []).filter((em) => allowedRosterEmails.has(em))
    : rosterMembers.map((m) => m.email);
  const todayRecordsForScope = clockProject
    ? allRecords.filter((r) => r.projectId === clockProject.id && r.dateKey === todayKey)
    : [];
  const missingEntryForExit =
    workType !== 'CASA' &&
    selectedMemberEmails.some(
      (em) =>
        !todayRecordsForScope.some(
          (r) =>
            recordBelongsToUser(r, em === state.userEmail ? state.userUid : '', em) &&
            !!String(r.entryTime || '').trim()
        )
    );

  const isApprover = isSoloRestricted
    ? false
    : clockProject
    ? effectiveIsApproverAdmin(clockProject, state.capabilities, state.userEmail, state.userUid)
    : isAdminPlatinumOrGold;
  const isSupervisor = isSoloRestricted
    ? false
    : clockProject
    ? effectiveIsSupervisor(clockProject, state.capabilities, state.userEmail)
    : false;
  const activeSchedulePolicy =
    workType === 'OFICINA'
      ? (policyByProject[STANDALONE_OFICINA_PROJECT_ID] || defaultOvertimePolicy())
      : workType === 'BODEGA'
      ? (policyByProject[STANDALONE_BODEGA_PROJECT_ID] || defaultOvertimePolicy())
      : selectedProject
      ? (policyByProject[selectedProject.id] || defaultOvertimePolicy())
      : defaultOvertimePolicy();
  const hasManualTimeInput = !!String(state.attManualTime || '').trim();
  const effectiveCheckTime = String(state.attManualTime || '').trim() || currentTimeHhMm();
  const showLateComment =
    workType !== 'CASA' && isAttendanceLateOver10Min(effectiveCheckTime, activeSchedulePolicy, todayKey);

  const overtimeMap = computeRecordOvertimeMap(allRecords, defaultOvertimePolicy(), policyByProject);

  // Personal days & minutes in selected month for button subtitle
  const myOwnWorkedRecs = allRecords.filter(
    (r) =>
      r.monthKey === monthKey &&
      r.workType !== 'CASA' &&
      (!!r.entryTime || !!r.exitTime) &&
      recordBelongsToUser(r, state.userUid, state.userEmail)
  );
  const myOwnWorkedDays = new Set(myOwnWorkedRecs.map((r) => r.dateKey)).size;
  const myOwnWorkedMins = myOwnWorkedRecs.reduce((s, r) => s + recordDurationMinutes(r), 0);

  // Mis registros del mes = propios + los que registré para otros integrantes
  const myAndMarkedRecs = filterMyAndMarkedAttendanceRecords(
    allRecords,
    monthKey,
    state.userEmail,
    state.userUid
  );

  const exportMonthsCount = new Set(
    allRecords
      .filter((r) => r.monthKey && (!!r.entryTime || !!r.exitTime || r.workType === 'CASA'))
      .map((r) => r.monthKey)
  ).size;

  const selectedPolicy = selectedProject
    ? policyByProject[selectedProject.id] || defaultOvertimePolicy()
    : defaultOvertimePolicy();

  const detailResult = isAdminPlatinumOrGold
    ? buildAttendanceMemberDetailGroups({
        projects: activeProjects,
        workerProfiles: state.workerProfiles,
        allRecords,
        monthKey,
        defaultPolicy: defaultOvertimePolicy(),
        policyByProject,
        asOfDateKey: todayKey,
      })
    : { groups: [], overtimeMap };

  const collapsedGroups = state.attCollapsedDetailGroups || {};
  const expandedPersons = state.attExpandedDetailPersons || {};
  const recordsCollapsed = !!state.attRecordsCollapsed;
  const detailsCollapsed = !!state.attDetailsCollapsed;

  return `
    <div class="list-stack">
      ${
        myRecentConfirmed.length > 0
          ? renderResolutionBanner(myRecentConfirmed[0], myRecentConfirmed.length)
          : ''
      }

      ${
        !clockProject
          ? `<div class="card" style="text-align:center;padding:24px 16px;">
              <div style="font-weight:800;font-size:16px;margin-bottom:6px;">Sin proyectos asignados</div>
              <div class="muted">Cuando un Administrativo te agregue a un proyecto o crees uno, podrás marcar asistencia diaria aquí.</div>
            </div>`
          : `<div class="card">
              <div style="margin-bottom:8px;">
                <div class="section-title">
                  Marcar asistencia de hoy · ${esc(displayDate)}
                  ${pendingTodayCount > 0 ? `<span class="badge badge-standby" style="margin-left:6px;">${pendingTodayCount} pendiente(s) de carga</span>` : ''}
                </div>
                <div class="section-subtitle">
                  ${
                    isCorporateSolo
                      ? 'Oficina / Corporativo · Registro individual (requiere aprobación de Admin)'
                      : isBodegueroSolo
                      ? 'Bodega · Registro individual (requiere aprobación de Admin)'
                      : isApprover
                      ? 'Registro directo (Administrativo)'
                      : isSupervisor
                      ? 'Supervisor: ingreso directo; ediciones requieren Admin'
                      : 'Requiere autorización de Supervisor o Administrativo'
                  }
                </div>
              </div>

              ${
                !isSoloRestricted
                  ? `<div class="field">
                      <label>Proyecto y actividad</label>
                      <div class="chips-scroll">
                        ${activeProjects
                          .map(
                            (p) => `<button class="chip ${selectedProject?.id === p.id && workType === 'PROYECTO' ? 'selected' : ''}" data-action="select-att-project" data-id="${esc(p.id)}">
                              ${p.code ? `${esc(p.code)} · ` : ''}${esc(p.name)}
                            </button>`
                          )
                          .join('')}
                      </div>
                    </div>`
                  : `<div class="field"><label>Actividad (${isCorporateSolo ? 'Corporativo' : 'Bodeguero'})</label></div>`
              }

              <div class="chips-scroll" style="margin-bottom:10px;">
                ${(isSoloRestricted ? allowedWorkTypes : TODAY_FIXED_WORK_TYPES).map((wtKey) => {
                  return `<button class="chip ${workType === wtKey ? 'selected' : ''}" data-action="select-att-worktype" data-wt="${wtKey}">${esc(pillLabelForWorkType(codeCatalog, wtKey))}</button>`;
                }).join('')}
                ${customActivities.map((act) => {
                  const isSel = workType === 'CUSTOM' && selectedCustomId === act.id;
                  return `<button class="chip ${isSel ? 'selected' : ''}" data-action="select-att-custom" data-custom-id="${esc(act.id)}">${esc(act.code ? `${act.code} · ${act.label}` : act.label)}</button>`;
                }).join('')}
              </div>

              ${
                !isSoloRestricted && workType === 'PROYECTO'
                  ? `<div class="row-between" style="margin-bottom:10px;">
                      <span style="font-size:12.5px;font-weight:700;color:var(--text-muted);">Modalidad (solo en proyecto):</span>
                      <div class="chips-row">
                        <button class="chip ${modality === 'NORMAL' ? 'selected' : ''}" data-action="select-att-modality" data-mod="NORMAL">Normal</button>
                        <button class="chip ${modality === 'STANDBY' ? 'selected' : ''}" data-action="select-att-modality" data-mod="STANDBY">Standby</button>
                      </div>
                    </div>`
                  : `<div class="muted" style="margin-bottom:10px;">Modalidad: <strong>Normal</strong>${isSoloRestricted ? ' · Marcaje individual' : ' (Standby solo aplica en "En proyecto").'}</div>`
              }

              ${
                !isSoloRestricted
                  ? `<div class="card-subtle" style="margin-bottom:10px;">
                      <div class="row-between" style="margin-bottom:6px;">
                        <strong style="font-size:13px;">Integrantes predefinidos (${selectedMemberEmails.length})</strong>
                        <button class="btn btn-secondary btn-sm" data-action="add-crew-member">+ Añadir</button>
                      </div>
                      <div class="chips-row">
                        ${rosterMembers
                          .map((m) => {
                            const isSel = selectedMemberEmails.includes(m.email);
                            return `<button class="chip ${isSel ? 'selected' : ''}" data-action="toggle-att-member" data-email="${esc(m.email)}">
                              ${isSel ? '✓ ' : ''}${esc(m.displayName)}
                            </button>`;
                          })
                          .join('')}
                      </div>
                    </div>`
                  : ''
              }

              <div class="grid-2" style="margin-bottom:8px;">
                <div class="field" style="margin:0;">
                  <label>Hora manual (opcional)</label>
                  <input class="input" type="time" id="att-manual-time" value="${esc(state.attManualTime || '')}" />
                </div>
                <div class="field" style="margin:0;">
                  <label>Día especial</label>
                  <button type="button" class="chip ${state.attHoliday ? 'selected' : ''}" style="height:44px;justify-content:center;border-radius:12px;" data-action="toggle-att-holiday">
                    ${state.attHoliday ? '✓ Feriado (100%)' : 'Marcar como Feriado'}
                  </button>
                </div>
              </div>

              ${
                hasManualTimeInput
                  ? `<div class="card-subtle" style="margin-bottom:8px;padding:8px 10px;border-left:3px solid var(--amber,#d97706);font-size:12px;">
                      <strong>Autorización requerida:</strong> El registro con hora manual debe ser autorizado por un Administrador o Supervisor antes de enviarse a Telegram.
                    </div>`
                  : ''
              }

              ${
                showLateComment
                  ? `<div class="field" style="margin-bottom:8px;">
                      <label>Comentario por atraso (&gt;10 min de la hora de ingreso, opcional)</label>
                      <input class="input" id="att-late-comment" placeholder="Motivo del atraso..." maxlength="150" value="${esc(state.attLateComment || '')}" />
                    </div>`
                  : ''
              }

              <div class="grid-3" style="margin-bottom:8px;">
                <button class="btn btn-primary" data-action="mark-entry">Ingreso</button>
                <button class="btn btn-tonal" data-action="mark-lunch">Almuerzo (1h)</button>
                <button class="btn btn-secondary" data-action="mark-exit" ${missingEntryForExit ? 'disabled title="Marca ingreso primero"' : ''}>Salida</button>
              </div>
              ${
                missingEntryForExit
                  ? `<div class="muted" style="font-size:11.5px;margin-bottom:8px;">Marca ingreso primero para habilitar Salida.</div>`
                  : ''
              }

              <button class="btn btn-secondary btn-sm btn-block" data-action="open-past-date">Registrar fecha anterior</button>
            </div>`
      }

      ${
        myPendingApprovals.length > 0
          ? `<div class="card">
              <div class="section-header" style="margin-bottom:8px;">
                <div class="section-title">Mis solicitudes pendientes (${myPendingApprovals.length})</div>
              </div>
              <div class="list-stack">
                ${myPendingApprovals
                  .slice(0, 5)
                  .map(
                    (req) => `<div class="card-subtle row-between">
                      <div>
                        <div style="font-size:13px;font-weight:700;">${esc(req.displayDate || req.dateKey)} · ${esc(req.targetUserName || req.targetUserEmail)}</div>
                        <div class="muted">${esc(req.projectName)}${req.entryTime ? ` · Ing ${esc(req.entryTime)}` : ''}${req.exitTime ? ` · Sal ${esc(req.exitTime)}` : ''}</div>
                      </div>
                      <span class="badge badge-standby">${req._hasPendingWrites ? 'Pendiente de carga · Auto-sync' : 'Esperando aprobación'}</span>
                    </div>`
                  )
                  .join('')}
              </div>
            </div>`
          : ''
      }

      ${
        isAdminPlatinumOrGold
          ? `<div class="card">
              <div class="row-between" style="gap:10px;margin-bottom:10px;">
                <div style="flex:1;min-width:0;">
                  <div class="section-title">Reporte general en Excel (.xlsx)</div>
                  <div class="muted">${exportMonthsCount > 0 ? `${exportMonthsCount} ${exportMonthsCount === 1 ? 'hoja mensual' : 'hojas mensuales'} · Fichas, GPS y días en casa` : 'Genera libro por mes con horas, fichas y calendario'}</div>
                </div>
                <button class="btn btn-primary btn-sm" data-action="export-excel">Excel (.xlsx)</button>
              </div>
              <button class="btn btn-secondary btn-block" data-action="config-schedule" style="justify-content:flex-start;text-align:left;padding:10px 12px;height:auto;">
                <div>
                  <div style="font-weight:700;font-size:13.5px;">⚙️ Configuración de jornada laboral</div>
                  <div class="muted" style="font-weight:500;">${selectedProject ? `${esc(selectedProject.name)} · ` : 'Oficina / Bodega · '}${esc(summarizeScheduleLabel(selectedProject ? selectedPolicy : policyByProject[STANDALONE_OFICINA_PROJECT_ID]))}</div>
                </div>
              </button>
            </div>`
          : ''
      }

      <div class="card">
        <div class="row-between" style="margin-bottom:10px;gap:8px;">
          <button class="btn btn-secondary btn-sm" data-action="prev-att-month" aria-label="Mes anterior">◀</button>
          <div style="flex:1;text-align:center;">
            <input type="month" class="input" style="min-height:36px;padding:4px 10px;width:auto;text-align:center;font-weight:700;" id="att-month-picker" value="${esc(monthKey)}" />
            <div class="muted" style="margin-top:4px;">${esc(monthTitle)} · Tus días: ${myOwnWorkedDays} d · ${esc(formatDurationMinutes(myOwnWorkedMins))}</div>
          </div>
          <button class="btn btn-secondary btn-sm" data-action="next-att-month" aria-label="Mes siguiente">▶</button>
        </div>
        <button class="btn btn-primary btn-block" data-action="open-my-ficha">📅 Ver mi ficha y calendario</button>
      </div>

      <div class="card">
        <div class="row-between" style="cursor:pointer;margin-bottom:${recordsCollapsed ? '0' : '10px'};" data-action="toggle-records-section">
          <div class="section-title">Mis registros de ${esc(monthTitle)} (${myAndMarkedRecs.length})</div>
          <span class="muted">${recordsCollapsed ? '▼' : '▲'}</span>
        </div>
        ${
          recordsCollapsed
            ? ''
            : myAndMarkedRecs.length === 0
              ? `<div class="muted" style="text-align:center;padding:14px;">Sin registros tuyos ni marcados para integrantes en ${esc(monthTitle)}.</div>`
              : `<div class="list-stack">
                  ${myAndMarkedRecs
                    .map((r) => renderAttendanceRow(r, overtimeMap[`${r.projectId}_${r.id}`], state))
                    .join('')}
                </div>`
        }
      </div>

      ${
        isAdminPlatinumOrGold
          ? `<div class="card">
              <div class="row-between" style="cursor:pointer;margin-bottom:${detailsCollapsed ? '0' : '10px'};" data-action="toggle-details-section">
                <div>
                  <div class="section-title">Detalle por integrante · ${esc(monthTitle)}</div>
                  <div class="muted">${detailResult.groups.length} ${detailResult.groups.length === 1 ? 'grupo' : 'grupos'} · Proyectos, Corporativo y Bodeguero</div>
                </div>
                <span class="muted">${detailsCollapsed ? '▼' : '▲'}</span>
              </div>
              ${
                detailsCollapsed
                  ? ''
                  : detailResult.groups.length === 0
                    ? `<div class="muted" style="text-align:center;padding:14px;">Sin proyectos ni grupos registrados para ${esc(monthTitle)}.</div>`
                    : `<div class="list-stack">
                        ${detailResult.groups
                          .map((group) => {
                            const isGrpCollapsed = !!collapsedGroups[group.id];
                            const grpIcon =
                              group.kind === 'CORPORATE' ? '🏢' :
                              group.kind === 'BODEGUERO' ? '📦' :
                              group.kind === 'UNASSIGNED' ? '👤' : '👥';
                            return `<div class="card-subtle" style="padding:10px;">
                              <div class="row-between" style="cursor:pointer;" data-action="toggle-detail-group" data-group-id="${esc(group.id)}">
                                <div style="min-width:0;flex:1;">
                                  <div style="font-weight:800;font-size:14px;">${grpIcon} ${esc(group.title)}</div>
                                  <div class="muted">${group.members.length} ${group.members.length === 1 ? 'integrante' : 'integrantes'} · ${esc(formatDurationMinutes(group.totalMinutes))}</div>
                                </div>
                                <span class="muted">${isGrpCollapsed ? '▼' : '▲'}</span>
                              </div>
                              ${
                                isGrpCollapsed
                                  ? ''
                                  : group.members.length === 0
                                    ? `<div class="muted" style="margin-top:8px;">Sin integrantes asignados en este grupo.</div>`
                                    : `<div class="list-stack" style="margin-top:10px;">
                                        ${group.members
                                          .map((person) => renderGroupPersonCard(group, person, state, expandedPersons))
                                          .join('')}
                                      </div>`
                              }
                            </div>`;
                          })
                          .join('')}
                      </div>`
              }
            </div>`
          : ''
      }
    </div>
  `;
}

function renderGroupPersonCard(group, person, state, expandedPersons) {
  const expandKey = `${group.id}__${person.email}`;
  const isExpanded = !!expandedPersons[expandKey];
  const isSelf = normalizeEmail(person.email) === state.userEmail;
  return `
    <div class="card" style="padding:12px;">
      <div class="row-between" style="gap:8px;">
        <div style="min-width:0;flex:1;">
          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
            <strong>${esc(person.displayName)}</strong>
            ${isSelf ? `<span class="badge badge-green">Tú</span>` : ''}
          </div>
          ${person.email.includes('@') ? `<div class="muted">${esc(person.email)}</div>` : ''}
          <div class="muted" style="margin-top:2px;">
            ${person.projectDaysCount}d proy · ${person.bodegaDaysCount}d bod · ${person.casaDaysCount}d casa
          </div>
        </div>
        <div style="text-align:right;">
          <div style="font-weight:800;font-size:14px;">${esc(formatDurationMinutes(person.totalMinutes))}</div>
          <div class="muted">${esc(formatHoursDecimal(person.totalMinutes))}</div>
        </div>
      </div>
      <div style="display:flex;gap:6px;flex-wrap:wrap;margin-top:8px;">
        <span class="badge badge-green">Norm ${esc(formatDurationMinutes(person.normalMinutes))}</span>
        ${person.overtime50Minutes > 0 ? `<span class="badge badge-amber">50% ${esc(formatDurationMinutes(person.overtime50Minutes))}</span>` : ''}
        ${person.overtime100Minutes > 0 ? `<span class="badge badge-viaje">100% ${esc(formatDurationMinutes(person.overtime100Minutes))}</span>` : ''}
        ${person.standbyMinutes > 0 ? `<span class="badge badge-standby">Standby ${esc(formatDurationMinutes(person.standbyMinutes))}</span>` : ''}
      </div>
      <div style="display:flex;gap:6px;margin-top:8px;flex-wrap:wrap;">
        <button class="btn btn-tonal btn-sm" data-action="open-person-ficha" data-email="${esc(person.email)}">Ver ficha y calendario</button>
        ${
          person.records.length > 0
            ? `<button class="btn btn-secondary btn-sm" data-action="toggle-person-shifts" data-person-key="${esc(expandKey)}">${isExpanded ? 'Ocultar jornadas' : `Ver jornadas (${person.records.length})`}</button>`
            : ''
        }
      </div>
      ${
        isExpanded && person.records.length > 0
          ? `<div class="list-stack" style="margin-top:8px;">
              ${person.records
                .map((rec) => {
                  const wt = rec.workType || 'PROYECTO';
                  const cat = normalizeCodeCatalog(state.workspaceCodeCatalog);
                  const placeText = wt === 'PROYECTO' ? rec.projectName : (wt === 'CUSTOM' && rec.projectName ? rec.projectName : labelForWorkType(cat, wt, rec.customActivityId));
                  return `<div class="card-subtle" style="padding:8px;">
                    <div class="row-between">
                      <strong style="font-size:12.5px;">${esc(rec.displayDate || rec.dateKey)} · ${esc(placeText)}</strong>
                      <span style="font-weight:700;font-size:12px;">${wt === 'CASA' ? 'Casa' : esc(formatDurationMinutes(recordDurationMinutes(rec)))}</span>
                    </div>
                    ${
                      wt !== 'CASA'
                        ? `<div class="muted">Ing ${esc(rec.entryTime || '--:--')}${rec.lunchTime ? ` · Alm ${esc(formatLunchWindow(rec.lunchTime))}` : ''} · Sal ${esc(rec.exitTime || '--:--')}</div>`
                        : ''
                    }
                  </div>`;
                })
                .join('')}
            </div>`
          : ''
      }
    </div>
  `;
}

function renderResolutionBanner(req, count) {
  const approved = req.status === 'APPROVED';
  return `
    <div class="banner ${approved ? 'banner-approved' : 'banner-rejected'}">
      <div class="row-between">
        <strong>${approved ? 'Solicitud aprobada' : 'Solicitud rechazada'}${count > 1 ? ` (+${count - 1} más)` : ''}</strong>
        <button class="btn btn-sm btn-secondary" data-action="ack-banner" data-key="${esc(approvalNotificationKey(req))}">Entendido</button>
      </div>
      <div style="font-size:13px;">
        <strong>${esc(req.projectName)}</strong> · ${esc(req.displayDate || req.dateKey)} · ${esc(req.targetUserName || req.targetUserEmail)}
        ${req.resolvedByName ? `<div style="margin-top:2px;">Por: ${esc(req.resolvedByName)} (${req.resolvedByRole === 'SUPERVISOR' ? 'Supervisor' : 'Administrativo'})</div>` : ''}
        ${req.resolutionNote ? `<div style="margin-top:2px;font-weight:700;">Motivo: ${esc(req.resolutionNote)}</div>` : ''}
      </div>
    </div>
  `;
}

function renderAttendanceRow(rec, bd, state) {
  const wt = rec.workType || 'PROYECTO';
  const mod = clampModalityForWorkType(wt, rec.modality);
  const cat = normalizeCodeCatalog(state.workspaceCodeCatalog);
  const badgeCls =
    wt === 'OFICINA' || wt === 'CUSTOM' ? 'badge-oficina' :
    wt === 'BODEGA' ? 'badge-bodega' :
    wt === 'VIAJE' ? 'badge-viaje' :
    wt === 'CURSO' ? 'badge-curso' :
    wt === 'CONGRESO' ? 'badge-congreso' :
    wt === 'CASA' ? 'badge-casa' :
    mod === 'STANDBY' ? 'badge-standby' : 'badge-green';
  const label = wt === 'PROYECTO'
    ? (mod === 'STANDBY' ? 'Standby' : rec.projectName)
    : (wt === 'CUSTOM' && rec.projectName ? rec.projectName : labelForWorkType(cat, wt, rec.customActivityId));
  const mins = recordDurationMinutes(rec);
  const loc = formatRecordLocationSummary(rec);
  const personName = resolveProfileDisplayName(rec.userEmail, rec.userName, state.workerProfiles, state.projects);
  const isOwn = recordBelongsToUser(rec, state.userUid, state.userEmail);
  const isMarkedByOtherByMe =
    !isOwn &&
    !!state.userEmail &&
    normalizeEmail(rec.markedByEmail) === state.userEmail;

  return `
    <div class="card-subtle">
      <div class="row-between" style="margin-bottom:4px;">
        <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
          <span class="badge ${badgeCls}">${esc(label)}</span>
          ${rec._hasPendingWrites ? `<span class="badge badge-standby">Pendiente de carga</span>` : ''}
          <strong>${esc(personName)}</strong>
          ${isOwn ? `<span class="badge badge-green">Tú</span>` : ''}
          ${isMarkedByOtherByMe ? `<span class="badge badge-viaje">Registrado por ti</span>` : ''}
        </div>
        <span style="font-weight:800;font-size:13px;">${wt === 'CASA' ? 'Casa' : esc(formatDurationMinutes(mins))}</span>
      </div>
      <div class="muted">
        ${esc(rec.displayDate || rec.dateKey)}
        ${wt !== 'CASA' ? ` · Ing ${esc(rec.entryTime || '--:--')}${rec.lunchTime ? ` · Alm ${esc(formatLunchWindow(rec.lunchTime))}` : ''} · Sal ${esc(rec.exitTime || '--:--')}` : ''}
        ${bd?.overtime50Minutes ? ` · 50%: ${formatHoursDecimal(bd.overtime50Minutes)}` : ''}
        ${bd?.overtime100Minutes ? ` · 100%: ${formatHoursDecimal(bd.overtime100Minutes)}` : ''}
      </div>
      ${state.capabilities?.canApproveAllAttendanceRequests && loc ? `<div class="muted" style="font-size:11.5px;margin-top:2px;">📍 ${esc(loc)}</div>` : ''}
      <div style="display:flex;gap:6px;margin-top:8px;">
        <button class="btn btn-secondary btn-sm" data-action="edit-attendance-row" data-project="${esc(rec.projectId)}" data-rec="${esc(rec.id)}">Editar / Solicitar</button>
        <button class="btn btn-danger btn-sm" data-action="delete-attendance-row" data-project="${esc(rec.projectId)}" data-rec="${esc(rec.id)}">Eliminar</button>
      </div>
    </div>
  `;
}

export function bindAttendanceEvents(root, getState, { setState, ackApprovalKey }) {
  root.addEventListener('change', (e) => {
    if (e.target?.id === 'att-month-picker') {
      setState({ attSelectedMonth: e.target.value });
    } else if (e.target?.id === 'att-manual-time') {
      setState({ attManualTime: e.target.value });
    }
  });
  root.addEventListener('input', (e) => {
    if (e.target?.id === 'att-late-comment') {
      const s = getState();
      s.attLateComment = e.target.value;
    }
  });

  root.addEventListener('click', async (e) => {
    const btn = e.target.closest('[data-action]');
    if (!btn) return;
    const state = getState();
    const activeProjects = state.projects.filter((p) => !p.deleted);
    const isCorporateSolo = !!state.capabilities?.isCorporateSolo;
    const isBodegueroSolo = !!state.capabilities?.isBodegueroSolo;
    const isSoloRestricted = !!state.capabilities?.isSoloRestrictedAttendance;
    const selectedRealProject = activeProjects.find((p) => p.id === state.selectedAttendanceProjectId) || activeProjects[0] || null;
    const codeCatalog = normalizeCodeCatalog(state.workspaceCodeCatalog);
    const project = resolveClockTargetProject(state, activeProjects, codeCatalog);
    const action = btn.dataset.action;
    const allRecords = Object.values(state.attendanceByProject).flat();

    if (action === 'ack-banner') {
      ackApprovalKey(btn.dataset.key);
      return;
    }
    if (action === 'prev-att-month') {
      setState({ attSelectedMonth: shiftMonthKey(state.attSelectedMonth || currentTodayDateKey().slice(0, 7), -1) });
      return;
    }
    if (action === 'next-att-month') {
      setState({ attSelectedMonth: shiftMonthKey(state.attSelectedMonth || currentTodayDateKey().slice(0, 7), 1) });
      return;
    }
    if (action === 'open-my-ficha') {
      openWorkerFichaDetailModal(state.userEmail, state, activeProjects);
      return;
    }
    if (action === 'open-person-ficha') {
      openWorkerFichaDetailModal(btn.dataset.email, state, activeProjects);
      return;
    }
    if (action === 'toggle-records-section') {
      setState({ attRecordsCollapsed: !state.attRecordsCollapsed });
      return;
    }
    if (action === 'toggle-details-section') {
      setState({ attDetailsCollapsed: !state.attDetailsCollapsed });
      return;
    }
    if (action === 'toggle-detail-group') {
      const gid = btn.dataset.groupId;
      if (!gid) return;
      const cur = state.attCollapsedDetailGroups || {};
      setState({ attCollapsedDetailGroups: { ...cur, [gid]: !cur[gid] } });
      return;
    }
    if (action === 'toggle-person-shifts') {
      const pk = btn.dataset.personKey;
      if (!pk) return;
      const cur = state.attExpandedDetailPersons || {};
      setState({ attExpandedDetailPersons: { ...cur, [pk]: !cur[pk] } });
      return;
    }
    if (action === 'export-excel') {
      try {
        const policyByProject = buildPolicyByProjectMap(activeProjects, state.workspaceSchedules);
        const fileName = await downloadExcelWorkbook({
          records: allRecords,
          policyByProject,
          defaultPolicy: defaultOvertimePolicy(),
          projects: activeProjects,
          workerProfiles: state.workerProfiles,
          approvalRequests: Object.values(state.approvalsByProject).flat(),
          codeCatalog,
          asOfDateKey: currentTodayDateKey(),
        });
        showToast(`Excel generado: ${fileName}`);
      } catch (err) {
        showToast(err.message);
      }
      return;
    }
    if (action === 'config-schedule') {
      openScheduleModal(selectedRealProject, activeProjects, state.workspaceSchedules || {}, codeCatalog);
      return;
    }
    if (action === 'edit-attendance-row' || action === 'delete-attendance-row') {
      const rec = allRecords.find((r) => r.id === btn.dataset.rec && r.projectId === btn.dataset.project);
      let recProject = activeProjects.find((p) => p.id === btn.dataset.project);
      const recIsStandalone = !recProject && rec && isStandaloneAttendanceProjectId(rec.projectId);
      if (recIsStandalone) {
        const ctx = resolveStandaloneAdminContext(state, activeProjects);
        recProject = createStandaloneAttendanceProject({
          isCorporate: rec.projectId === STANDALONE_OFICINA_PROJECT_ID,
          ownerId: rec.ownerId || state.userUid,
          ownerEmail: rec.userEmail || state.userEmail,
          adminEmails: [...new Set([...(rec.adminEmails || []), ...ctx.adminEmails])].slice(0, 30),
          adminTiers: { ...ctx.adminTiers, ...(rec.adminTiers || {}) },
          codeCatalog,
        });
      }
      if (!rec || !recProject) return;
      const recIsApprover = recIsStandalone
        ? !!state.capabilities?.canApproveAllAttendanceRequests
        : effectiveIsApproverAdmin(recProject, state.capabilities, state.userEmail, state.userUid);
      const recRole = recIsStandalone
        ? (state.capabilities?.isCorporateSolo ? 'ADMIN' : state.capabilities?.isBodegueroSolo ? 'BODEGUERO' : state.capabilities?.canApproveAllAttendanceRequests ? 'ADMIN' : 'EDITOR')
        : effectiveRoleForProject(recProject, state.capabilities, state.userEmail, state.userUid);

      if (action === 'delete-attendance-row') {
        try {
          if (recIsApprover) {
            await deleteAttendanceRecord(recProject.id, rec.id);
            showToast('Registro eliminado');
          } else {
            await submitAttendanceApprovalRequests({
              project: recProject,
              requestType: 'DELETE_ATTENDANCE',
              members: [{ email: rec.userEmail, displayName: rec.userName }],
              workType: rec.workType || 'PROYECTO',
              modality: recIsStandalone ? 'NORMAL' : (rec.modality || 'NORMAL'),
              dateKey: rec.dateKey,
              displayDate: rec.displayDate,
              monthKey: rec.monthKey,
              entryTime: rec.entryTime || '',
              lunchTime: rec.lunchTime || '',
              exitTime: rec.exitTime || '',
              holiday: !!rec.holiday,
              targetRecordId: rec.id,
              originalSummary: `${rec.entryTime || '--:--'} - ${rec.exitTime || '--:--'}`,
              requesterRole: recRole,
              knownWorkerProfiles: state.workerProfiles,
            });
            showToast('Solicitud de eliminación enviada a Administrativo');
          }
        } catch (err) {
          showToast(err.message);
        }
      } else {
        openEditAttendanceModal(recProject, rec, recIsApprover, recRole, state);
      }
      return;
    }

    if (!project) return;

    const extraForProject = state.attExtraMembersByProject?.[project.id] || [];
    const roster = isSoloRestricted
      ? [{ email: state.userEmail, displayName: resolveProfileDisplayName(state.userEmail, state.userDisplayName, state.workerProfiles, activeProjects) }]
      : predefinedProjectCrewMembers(project, extraForProject, state.workerProfiles, state.userEmail, state.userDisplayName);
    const allowedRosterEmails = new Set(roster.map((m) => m.email));
    const filteredSelected = (state.attSelectedMembers || []).filter((em) => allowedRosterEmails.has(em));
    const selectedEmails = isSoloRestricted
      ? [state.userEmail]
      : filteredSelected.length
      ? filteredSelected
      : roster.map((m) => m.email);
    const selectedCrewMembers = selectedEmails.map((em) => roster.find((m) => m.email === em) || { email: em, displayName: em.split('@')[0] });
    const allowedWorkTypes = selectableWorkTypesFor(isCorporateSolo, isBodegueroSolo, !!selectedRealProject);
    const fallbackWt = isCorporateSolo ? 'OFICINA' : isBodegueroSolo ? 'BODEGA' : 'PROYECTO';
    const customActivities = codeCatalog.customActivities || [];
    const customActivityId =
      state.attWorkType === 'CUSTOM' && customActivities.some((a) => a.id === state.attCustomActivityId)
        ? state.attCustomActivityId
        : '';
    const workType = customActivityId
      ? 'CUSTOM'
      : allowedWorkTypes.includes(state.attWorkType)
      ? state.attWorkType
      : fallbackWt;
    const modality = isSoloRestricted ? 'NORMAL' : clampModalityForWorkType(workType, state.attModality || 'NORMAL');
    const isApprover = isSoloRestricted ? false : effectiveIsApproverAdmin(project, state.capabilities, state.userEmail, state.userUid);
    const isSupervisor = isSoloRestricted ? false : effectiveIsSupervisor(project, state.capabilities, state.userEmail);
    const myRole = isSoloRestricted
      ? (isCorporateSolo ? 'ADMIN' : 'BODEGUERO')
      : effectiveRoleForProject(project, state.capabilities, state.userEmail, state.userUid);

    if (action === 'select-att-project') {
      if (isSoloRestricted) return;
      setState({ selectedAttendanceProjectId: btn.dataset.id, attWorkType: 'PROYECTO', attCustomActivityId: '' });
    } else if (action === 'select-att-worktype') {
      const nextWt = allowedWorkTypes.includes(btn.dataset.wt) ? btn.dataset.wt : fallbackWt;
      setState({ attWorkType: nextWt, attCustomActivityId: '', attModality: isSoloRestricted ? 'NORMAL' : clampModalityForWorkType(nextWt, state.attModality) });
    } else if (action === 'select-att-custom') {
      const cid = btn.dataset.customId || '';
      if (!cid || !customActivities.some((a) => a.id === cid)) return;
      setState({ attWorkType: 'CUSTOM', attCustomActivityId: cid, attModality: 'NORMAL' });
    } else if (action === 'select-att-modality') {
      if (isSoloRestricted) return;
      setState({ attModality: clampModalityForWorkType(workType, btn.dataset.mod) });
    } else if (action === 'toggle-att-holiday') {
      setState({ attHoliday: !state.attHoliday });
    } else if (action === 'toggle-att-member') {
      const em = btn.dataset.email;
      const exists = selectedEmails.includes(em);
      const next = exists ? selectedEmails.filter((x) => x !== em) : [...selectedEmails, em];
      setState({ attSelectedMembers: next.length ? next : [em] });
    } else if (action === 'add-crew-member') {
      const existingEmails = new Set(roster.map((m) => m.email));
      const availableFichas = (state.workerProfiles || [])
        .filter((w) => normalizeEmail(w.email) && !existingEmails.has(normalizeEmail(w.email)))
        .sort((a, b) => (a.displayName || a.email).localeCompare(b.displayName || b.email));
      openModal(
        'Añadir usuario con ficha',
        availableFichas.length === 0
          ? `<div class="muted" style="padding:12px 0;">Todos los usuarios con ficha creada ya están en este proyecto, o aún no existen fichas creadas.</div>`
          : `<div>
              <div class="field"><input class="input" id="ficha-pick-search" placeholder="Buscar por nombre, código o correo..." /></div>
              <div class="list-stack" id="ficha-pick-list" style="max-height:320px;overflow:auto;"></div>
            </div>`,
        (body, close) => {
          if (availableFichas.length === 0) return;
          const searchEl = body.querySelector('#ficha-pick-search');
          const listEl = body.querySelector('#ficha-pick-list');
          const renderFichas = (q = '') => {
            const cleanQ = q.trim().toLowerCase();
            const filtered = availableFichas.filter((w) => {
              if (!cleanQ) return true;
              return (
                (w.displayName || '').toLowerCase().includes(cleanQ) ||
                (w.email || '').toLowerCase().includes(cleanQ) ||
                (w.userCode || '').toLowerCase().includes(cleanQ)
              );
            });
            listEl.innerHTML =
              filtered.length === 0
                ? `<div class="muted" style="padding:10px 0;">Sin coincidencias.</div>`
                : filtered
                    .map(
                      (w) => `<button type="button" class="card-subtle" style="text-align:left;width:100%;cursor:pointer;" data-pick-ficha="${esc(normalizeEmail(w.email))}">
                        <div style="font-weight:700;">${w.userCode ? `${esc(w.userCode)} · ` : ''}${esc(w.displayName || w.email)}</div>
                        <div class="muted">${esc(normalizeEmail(w.email))}</div>
                      </button>`
                    )
                    .join('');
            listEl.querySelectorAll('[data-pick-ficha]').forEach((itemBtn) => {
              itemBtn.onclick = () => {
                const pickedEmail = itemBtn.dataset.pickFicha;
                const ficha = availableFichas.find((w) => normalizeEmail(w.email) === pickedEmail);
                if (!ficha) return;
                const memberObj = { email: pickedEmail, displayName: ficha.displayName || pickedEmail.split('@')[0] };
                const prevExtras = state.attExtraMembersByProject || {};
                const curList = prevExtras[project.id] || [];
                const nextExtras = {
                  ...prevExtras,
                  [project.id]: [...curList.filter((m) => m.email !== pickedEmail), memberObj],
                };
                setState({
                  attExtraMembersByProject: nextExtras,
                  attSelectedMembers: [...new Set([...selectedEmails, pickedEmail])],
                });
                close();
                showToast(`${memberObj.displayName} añadido`);
              };
            });
          };
          renderFichas('');
          searchEl?.addEventListener('input', () => renderFichas(searchEl.value));
        }
      );
    } else if (action === 'mark-entry' || action === 'mark-exit') {
      const isEntry = action === 'mark-entry';
      const now = new Date();
      const dateKey = currentTodayDateKey(now);
      const displayDate = formatDisplayDate(dateKey);
      const monthKey = dateKey.slice(0, 7);
      if (!isEntry && workType !== 'CASA') {
        const existingForToday = allRecords.filter((r) => r.projectId === project.id && r.dateKey === dateKey);
        const missingEntry = selectedCrewMembers.filter(
          (m) =>
            !existingForToday.some(
              (r) =>
                recordBelongsToUser(r, m.email === state.userEmail ? state.userUid : '', m.email) &&
                !!String(r.entryTime || '').trim()
            )
        );
        if (missingEntry.length > 0) {
          showToast('Debes marcar ingreso antes de marcar la salida.');
          return;
        }
      }
      const manual = (state.attManualTime || '').trim();
      const timeHhMm = manual || currentTimeHhMm(now);
      const lateNote = isEntry ? String(state.attLateComment || '').trim().slice(0, 150) : '';
      const coords = await captureGpsCoordinates();

      const offlineNote = typeof navigator !== 'undefined' && navigator.onLine === false
        ? ' · Sin conexión: guardado en Pendiente de carga'
        : '';
      try {
        if (!isApprover) {
          const existingForDate = allRecords.filter((r) => r.projectId === project.id && r.dateKey === dateKey);
          const needAdminEdit = selectedCrewMembers.filter((m) => {
            const ex = existingForDate.find((r) => normalizeEmail(r.userEmail) === m.email);
            if (!ex) return false;
            return isEntry ? !!ex.entryTime : !!ex.exitTime;
          });
          if (needAdminEdit.length > 0) {
            await submitAttendanceApprovalRequests({
              project,
              requestType: 'EDIT_ATTENDANCE',
              members: needAdminEdit,
              workType,
              customActivityId,
              codeCatalog,
              modality,
              dateKey,
              displayDate,
              monthKey,
              entryTime: isEntry ? timeHhMm : (existingForDate[0]?.entryTime || ''),
              exitTime: isEntry ? '' : timeHhMm,
              holiday: !!state.attHoliday,
              manualTime: !!manual,
              latitude: coords?.latitude ?? null,
              longitude: coords?.longitude ?? null,
              note: lateNote,
              requesterRole: myRole,
              knownWorkerProfiles: state.workerProfiles,
            });
            showToast(`Solicitud de edición enviada a Administrativo${offlineNote}`);
          }
          const rest = selectedCrewMembers.filter((m) => !needAdminEdit.some((x) => x.email === m.email));
          if (rest.length === 0) return;

          if (manual && !isSupervisor) {
            await submitAttendanceApprovalRequests({
              project,
              requestType: 'MANUAL_ENTRY',
              members: rest,
              workType,
              customActivityId,
              codeCatalog,
              modality,
              dateKey,
              displayDate,
              monthKey,
              entryTime: isEntry ? timeHhMm : '',
              exitTime: isEntry ? '' : timeHhMm,
              holiday: !!state.attHoliday,
              manualTime: true,
              latitude: coords?.latitude ?? null,
              longitude: coords?.longitude ?? null,
              note: lateNote,
              requesterRole: myRole,
              knownWorkerProfiles: state.workerProfiles,
            });
            setState({ attManualTime: '', attLateComment: '' });
            showToast(`Solicitud de hora manual enviada a Supervisor o Administrativo${offlineNote}`);
            return;
          }

          if (!isSupervisor && (isEntry || rest.some((m) => !existingForDate.find((r) => normalizeEmail(r.userEmail) === m.email && r.entryTime)))) {
            await submitAttendanceApprovalRequests({
              project,
              requestType: 'ENTRY',
              members: rest,
              workType,
              customActivityId,
              codeCatalog,
              modality,
              dateKey,
              displayDate,
              monthKey,
              entryTime: isEntry ? timeHhMm : '',
              exitTime: isEntry ? '' : timeHhMm,
              holiday: !!state.attHoliday,
              manualTime: !!manual,
              latitude: coords?.latitude ?? null,
              longitude: coords?.longitude ?? null,
              note: lateNote,
              requesterRole: myRole,
              knownWorkerProfiles: state.workerProfiles,
            });
            setState({ attManualTime: '', attLateComment: '' });
            showToast(`Solicitud enviada para autorización de Supervisor o Administrativo${offlineNote}`);
            return;
          }
        }

        await upsertAttendanceBatch({
          project,
          members: selectedCrewMembers,
          dateKey,
          displayDate,
          monthKey,
          entryTime: isEntry ? timeHhMm : null,
          exitTime: isEntry ? null : timeHhMm,
          workType,
          customActivityId,
          codeCatalog,
          modality,
          latitude: coords?.latitude ?? null,
          longitude: coords?.longitude ?? null,
          holiday: !!state.attHoliday,
          manualTime: !!manual,
          note: lateNote || null,
          existingRecordsForDate: allRecords.filter((r) => r.projectId === project.id && r.dateKey === dateKey),
          knownWorkerProfiles: state.workerProfiles,
        });
        setState({ attManualTime: '', attLateComment: '' });
        showToast(`${isEntry ? `Ingreso marcado (${timeHhMm})` : `Salida marcada (${timeHhMm})`}${offlineNote}`);
      } catch (err) {
        showToast(err.message);
      }
    } else if (action === 'mark-lunch') {
      const now = new Date();
      const dateKey = currentTodayDateKey(now);
      const displayDate = formatDisplayDate(dateKey);
      const monthKey = dateKey.slice(0, 7);
      const lunchHhMm = (state.attManualTime || '').trim() || currentTimeHhMm(now);
      const offlineNote = typeof navigator !== 'undefined' && navigator.onLine === false
        ? ' · Sin conexión: guardado en Pendiente de carga'
        : '';
      try {
        await upsertAttendanceBatch({
          project,
          members: selectedCrewMembers,
          dateKey,
          displayDate,
          monthKey,
          entryTime: null,
          exitTime: null,
          lunchTime: lunchHhMm,
          workType,
          customActivityId,
          codeCatalog,
          modality,
          existingRecordsForDate: allRecords.filter((r) => r.projectId === project.id && r.dateKey === dateKey),
          knownWorkerProfiles: state.workerProfiles,
        });
        showToast(`Almuerzo 1h marcado desde ${lunchHhMm}${offlineNote}`);
      } catch (err) {
        showToast(err.message);
      }
    } else if (action === 'open-past-date') {
      openPastDateModal(project, selectedCrewMembers, roster, state, isApprover, myRole);
    }
  });
}

function parseWtChoice(rawVal) {
  const val = String(rawVal || 'PROYECTO');
  if (val.startsWith('CUSTOM:')) return { workType: 'CUSTOM', customActivityId: val.slice(7) };
  return { workType: val, customActivityId: '' };
}

function openPastDateModal(project, initialMembers, roster, state, isApprover, myRole) {
  const isSoloRestricted = !!state.capabilities?.isSoloRestrictedAttendance;
  const codeCatalog = normalizeCodeCatalog(state.workspaceCodeCatalog);
  const workType = state.attWorkType || (isSoloRestricted ? (state.capabilities?.isBodegueroSolo ? 'BODEGA' : 'OFICINA') : 'PROYECTO');
  const customActivityId = workType === 'CUSTOM' ? (state.attCustomActivityId || '') : '';
  const modality = isSoloRestricted ? 'NORMAL' : clampModalityForWorkType(workType, state.attModality || 'NORMAL');
  const placeLabel =
    workType === 'PROYECTO'
      ? `${project.code ? `${project.code} · ` : ''}${project.name}${modality === 'STANDBY' ? ' · Standby' : ' · Normal'}`
      : pillLabelForWorkType(codeCatalog, workType, customActivityId);

  const memberMap = new Map();
  roster.forEach((m) => {
    if (m?.email) memberMap.set(m.email, m);
  });
  initialMembers.forEach((m) => {
    if (m?.email && !memberMap.has(m.email)) memberMap.set(m.email, m);
  });
  const chosen = new Set(isSoloRestricted ? [state.userEmail] : initialMembers.map((m) => m.email));
  let isHoliday = false;

  const renderMemberChips = (container) => {
    if (!container) return;
    const membersHtml = [...memberMap.values()]
      .map(
        (m) =>
          `<button type="button" class="chip ${chosen.has(m.email) ? 'selected' : ''}" data-pd-m="${esc(m.email)}">${esc(m.displayName)}</button>`
      )
      .join('');
    container.innerHTML = `${membersHtml}<button type="button" class="chip" id="pd-add-ficha-btn">+ Añadir</button>`;
    container.querySelectorAll('[data-pd-m]').forEach((el) => {
      el.onclick = () => {
        const em = el.dataset.pdM;
        if (chosen.has(em) && chosen.size > 1) {
          chosen.delete(em);
          el.classList.remove('selected');
        } else {
          chosen.add(em);
          el.classList.add('selected');
        }
      };
    });
    const addBtn = container.querySelector('#pd-add-ficha-btn');
    if (addBtn) {
      addBtn.onclick = () => {
        const available = (state.workerProfiles || [])
          .filter((w) => normalizeEmail(w.email) && !memberMap.has(normalizeEmail(w.email)))
          .sort((a, b) => (a.displayName || a.email).localeCompare(b.displayName || b.email));
        if (available.length === 0) {
          showToast('Todos los usuarios con ficha ya están en la lista.');
          return;
        }
        const pickerWrap = container.parentElement?.querySelector('#pd-ficha-picker-inline');
        if (!pickerWrap) return;
        pickerWrap.style.display = pickerWrap.style.display === 'none' ? 'block' : 'none';
        pickerWrap.innerHTML = `
          <div class="card-subtle" style="margin-top:8px;">
            <div class="field" style="margin-bottom:6px;"><input class="input" id="pd-ficha-search" placeholder="Buscar ficha por nombre o código..." /></div>
            <div class="list-stack" id="pd-ficha-results" style="max-height:180px;overflow:auto;"></div>
          </div>`;
        const searchEl = pickerWrap.querySelector('#pd-ficha-search');
        const listEl = pickerWrap.querySelector('#pd-ficha-results');
        const drawList = (q = '') => {
          const clean = q.trim().toLowerCase();
          const filtered = available.filter(
            (w) =>
              !clean ||
              (w.displayName || '').toLowerCase().includes(clean) ||
              (w.email || '').toLowerCase().includes(clean) ||
              (w.userCode || '').toLowerCase().includes(clean)
          );
          listEl.innerHTML =
            filtered.length === 0
              ? '<div class="muted">Sin coincidencias.</div>'
              : filtered
                  .map(
                    (w) => `<button type="button" class="card-subtle" style="text-align:left;width:100%;cursor:pointer;" data-pick-pd-ficha="${esc(normalizeEmail(w.email))}">
                      <div style="font-weight:700;">${w.userCode ? `${esc(w.userCode)} · ` : ''}${esc(w.displayName || w.email)}</div>
                      <div class="muted">${esc(normalizeEmail(w.email))}</div>
                    </button>`
                  )
                  .join('');
          listEl.querySelectorAll('[data-pick-pd-ficha]').forEach((pickBtn) => {
            pickBtn.onclick = () => {
              const em = pickBtn.dataset.pickPdFicha;
              const ficha = available.find((w) => normalizeEmail(w.email) === em);
              if (!ficha) return;
              const memberObj = { email: em, displayName: ficha.displayName || em.split('@')[0] };
              memberMap.set(em, memberObj);
              chosen.add(em);
              pickerWrap.style.display = 'none';
              renderMemberChips(container);
            };
          });
        };
        drawList('');
        searchEl?.addEventListener('input', () => drawList(searchEl.value));
      };
    }
  };

  openModal(
    'Registrar fecha anterior',
    `<form id="past-form">
      <div class="muted" style="font-size:12.5px;font-weight:700;color:var(--primary);margin-bottom:10px;">${esc(placeLabel)}</div>
      ${
        !isSoloRestricted
          ? `<div class="field"><label>Integrantes predefinidos</label>
              <div class="chips-row" id="pd-members"></div>
              <div id="pd-ficha-picker-inline" style="display:none;"></div>
            </div>`
          : `<div class="card-subtle" style="margin-bottom:10px;font-size:12.5px;"><strong>Registro individual:</strong> ${esc(state.userDisplayName || state.userEmail)}</div>`
      }
      ${
        workType !== 'CASA'
          ? `<div class="grid-2" id="pd-times-wrap">
              <div class="field"><label>Marcar ingreso</label><input class="input" type="time" id="pd-entry" value="08:00" /></div>
              <div class="field"><label>Marcar salida</label><input class="input" type="time" id="pd-exit" value="18:00" /></div>
            </div>`
          : ''
      }
      <div class="field"><label>Abrir calendario y marcar fecha *</label><input class="input" type="date" id="pd-date" value="${currentTodayDateKey()}" max="${currentTodayDateKey()}" required /></div>
      ${
        workType !== 'CASA'
          ? `<div class="field">
              <button type="button" class="btn btn-secondary btn-block" id="pd-holiday-btn">Marcar como feriado (100%)</button>
            </div>`
          : ''
      }
      <button type="submit" class="btn btn-primary btn-block">${isApprover ? 'Confirmar' : 'Enviar solicitud'}</button>
    </form>`,
    (body, close) => {
      if (!isSoloRestricted) {
        renderMemberChips(body.querySelector('#pd-members'));
      }
      const holidayBtn = body.querySelector('#pd-holiday-btn');
      const syncHolidayBtn = () => {
        if (!holidayBtn) return;
        holidayBtn.className = `btn ${isHoliday ? 'btn-primary' : 'btn-secondary'} btn-block`;
        holidayBtn.textContent = isHoliday ? '✓ Feriado marcado (100%)' : 'Marcar como feriado (100%)';
      };
      syncHolidayBtn();
      if (holidayBtn) {
        holidayBtn.onclick = () => {
          isHoliday = !isHoliday;
          syncHolidayBtn();
        };
      }
      body.querySelector('#past-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const dk = body.querySelector('#pd-date').value;
        if (!dk) return showToast('Selecciona la fecha');
        const entryVal = workType === 'CASA' ? '' : String(body.querySelector('#pd-entry')?.value || '').trim();
        const exitVal = workType === 'CASA' ? '' : String(body.querySelector('#pd-exit')?.value || '').trim();
        if (workType !== 'CASA' && exitVal && !entryVal) {
          return showToast('Debes ingresar hora de entrada antes de registrar la salida.');
        }
        const membersList = [...chosen].map((em) => memberMap.get(em) || { email: em, displayName: em.split('@')[0] });
        try {
          if (isApprover) {
            await upsertAttendanceBatch({
              project,
              members: membersList,
              dateKey: dk,
              displayDate: formatDisplayDate(dk),
              monthKey: dk.slice(0, 7),
              entryTime: entryVal,
              lunchTime: '',
              exitTime: exitVal,
              holiday: workType === 'CASA' ? false : isHoliday,
              workType,
              customActivityId,
              codeCatalog,
              modality,
              manualTime: false,
              knownWorkerProfiles: state.workerProfiles,
            });
            showToast('Fecha anterior guardada');
          } else {
            await submitAttendanceApprovalRequests({
              project,
              requestType: 'PAST_DATE',
              members: membersList,
              workType,
              customActivityId,
              codeCatalog,
              modality,
              dateKey: dk,
              displayDate: formatDisplayDate(dk),
              monthKey: dk.slice(0, 7),
              entryTime: entryVal,
              lunchTime: '',
              exitTime: exitVal,
              holiday: workType === 'CASA' ? false : isHoliday,
              manualTime: false,
              requesterRole: myRole,
              knownWorkerProfiles: state.workerProfiles,
            });
            showToast('Solicitud de fecha anterior enviada');
          }
          close();
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function openEditAttendanceModal(project, rec, isApprover, myRole, state) {
  const isStandalone = isStandaloneAttendanceProjectId(project.id);
  const isCorpStandalone = project.id === STANDALONE_OFICINA_PROJECT_ID;
  const isBodStandalone = project.id === STANDALONE_BODEGA_PROJECT_ID;
  const isCorpSolo = isCorpStandalone || !!state.capabilities?.isCorporateSolo;
  const isBodSolo = isBodStandalone || !!state.capabilities?.isBodegueroSolo;
  const codeCatalog = normalizeCodeCatalog(state.workspaceCodeCatalog);
  const customActivities = codeCatalog.customActivities || [];
  const allowedTypes = selectableWorkTypesFor(isCorpSolo, isBodSolo, !isStandalone);
  const rawWt = rec.workType || 'PROYECTO';
  const initialChoice =
    rawWt === 'CUSTOM' && customActivities.some((a) => a.id === rec.customActivityId)
      ? `CUSTOM:${rec.customActivityId}`
      : allowedTypes.includes(rawWt)
      ? rawWt
      : allowedTypes[0];

  openModal(
    isApprover ? 'Editar asistencia' : 'Solicitar edición a Administrativo',
    `<form id="edit-att-form">
      <div class="field"><label>Actividad</label>
        <select class="select" id="ea-wt">
          ${allowedTypes.map((k) => `<option value="${k}" ${initialChoice === k ? 'selected' : ''}>${esc(pillLabelForWorkType(codeCatalog, k))}</option>`).join('')}
          ${customActivities.map((act) => {
            const val = `CUSTOM:${act.id}`;
            return `<option value="${esc(val)}" ${initialChoice === val ? 'selected' : ''}>${esc(act.code ? `${act.code} · ${act.label}` : act.label)}</option>`;
          }).join('')}
        </select>
      </div>
      ${
        !isStandalone
          ? `<div class="field" id="ea-mod-wrap" style="display:${initialChoice === 'PROYECTO' ? 'flex' : 'none'};"><label>Modalidad</label>
              <select class="select" id="ea-mod">
                <option value="NORMAL" ${rec.modality !== 'STANDBY' ? 'selected' : ''}>Normal</option>
                <option value="STANDBY" ${rec.modality === 'STANDBY' ? 'selected' : ''}>Standby</option>
              </select>
            </div>`
          : ''
      }
      <div class="grid-3">
        <div class="field"><label>Entrada</label><input class="input" type="time" id="ea-entry" value="${esc(rec.entryTime || '')}" /></div>
        <div class="field"><label>Almuerzo</label><input class="input" type="time" id="ea-lunch" value="${esc(rec.lunchTime || '')}" /></div>
        <div class="field"><label>Salida</label><input class="input" type="time" id="ea-exit" value="${esc(rec.exitTime || '')}" /></div>
      </div>
      <div class="field"><label>Observación</label><input class="input" id="ea-note" value="${esc(rec.note || '')}" /></div>
      <button class="btn btn-primary btn-block" type="submit">${isApprover ? 'Guardar cambios' : 'Enviar solicitud a Administrativo'}</button>
    </form>`,
    (body, close) => {
      const wtEl = body.querySelector('#ea-wt');
      const modWrap = body.querySelector('#ea-mod-wrap');
      if (modWrap) {
        wtEl.onchange = () => {
          modWrap.style.display = wtEl.value === 'PROYECTO' ? 'flex' : 'none';
        };
      }
      body.querySelector('#edit-att-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const { workType: wt, customActivityId: customId } = parseWtChoice(wtEl.value);
        const entryVal = String(body.querySelector('#ea-entry').value || '').trim();
        const exitVal = String(body.querySelector('#ea-exit').value || '').trim();
        if (wt !== 'CASA' && exitVal && !entryVal) {
          return showToast('Debes ingresar hora de entrada antes de registrar la salida.');
        }
        const modSel = body.querySelector('#ea-mod');
        const mod = isStandalone ? 'NORMAL' : clampModalityForWorkType(wt, modSel ? modSel.value : 'NORMAL');
        try {
          if (isApprover) {
            await upsertAttendanceBatch({
              project,
              members: [{ email: rec.userEmail, displayName: rec.userName }],
              dateKey: rec.dateKey,
              displayDate: rec.displayDate,
              monthKey: rec.monthKey,
              entryTime: entryVal,
              lunchTime: body.querySelector('#ea-lunch').value,
              exitTime: exitVal,
              workType: wt,
              customActivityId: customId,
              codeCatalog,
              modality: mod,
              manualTime: !!rec.manualTime,
              note: body.querySelector('#ea-note').value,
              existingRecordsForDate: [rec],
              knownWorkerProfiles: state.workerProfiles,
            });
            showToast('Asistencia actualizada');
          } else {
            await submitAttendanceApprovalRequests({
              project,
              requestType: 'EDIT_ATTENDANCE',
              members: [{ email: rec.userEmail, displayName: rec.userName }],
              workType: wt,
              customActivityId: customId,
              codeCatalog,
              modality: mod,
              dateKey: rec.dateKey,
              displayDate: rec.displayDate,
              monthKey: rec.monthKey,
              entryTime: body.querySelector('#ea-entry').value,
              lunchTime: body.querySelector('#ea-lunch').value,
              exitTime: body.querySelector('#ea-exit').value,
              holiday: !!rec.holiday,
              manualTime: !!rec.manualTime,
              note: body.querySelector('#ea-note').value,
              targetRecordId: rec.id,
              originalSummary: `${rec.entryTime || '--:--'} - ${rec.exitTime || '--:--'}`,
              requesterRole: myRole,
              knownWorkerProfiles: state.workerProfiles,
            });
            showToast('Solicitud de edición enviada');
          }
          close();
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}

function openScheduleModal(initialProject, allProjects = [], workspaceSchedules = {}, codeCatalog = null) {
  const targets = [
    ...(allProjects || []),
    {
      id: STANDALONE_OFICINA_PROJECT_ID,
      code: codeForWorkType(codeCatalog, 'OFICINA'),
      name: `${labelForWorkType(codeCatalog, 'OFICINA')} (Corporativo)`,
      overtimePolicy: normalizePolicy(workspaceSchedules?.[STANDALONE_OFICINA_PROJECT_ID] || defaultOvertimePolicy()),
    },
    {
      id: STANDALONE_BODEGA_PROJECT_ID,
      code: codeForWorkType(codeCatalog, 'BODEGA'),
      name: `${labelForWorkType(codeCatalog, 'BODEGA')} (Bodeguero)`,
      overtimePolicy: normalizePolicy(workspaceSchedules?.[STANDALONE_BODEGA_PROJECT_ID] || defaultOvertimePolicy()),
    },
  ];
  let currentProj = targets.find((t) => t.id === initialProject?.id) || targets[0];
  const buildPolicyState = (p) => normalizePolicy(p?.overtimePolicy || defaultOvertimePolicy());

  const computeNetSummary = (ljWin, friWin) => {
    const parseGross = (w, def) => {
      const pts = String(w || '').trim().split('-');
      const s = parseTimeToMinutes(pts[0]);
      const e = parseTimeToMinutes(pts[1]);
      return s != null && e != null && e > s ? e - s : def;
    };
    const ljNet = netMinutesFromGrossSpan(parseGross(ljWin, 600));
    const friNet = netMinutesFromGrossSpan(parseGross(friWin, 300));
    return { ljNet, friNet, weeklyNet: ljNet * 4 + friNet };
  };

  const initPol = buildPolicyState(currentProj);
  const initSummary = computeNetSummary(initPol.monWindow || '08:00-18:00', initPol.friWindow || '08:00-13:00');

  openModal(
    'Configuración de jornada laboral',
    `<form id="sched-form">
      <div class="field"><label>Aplicar horario a</label>
        <select class="select" id="sc-project">
          ${targets.map((p) => `<option value="${esc(p.id)}" ${p.id === currentProj.id ? 'selected' : ''}>${p.code ? `${esc(p.code)} · ` : ''}${esc(p.name)}</option>`).join('')}
        </select>
      </div>
      <div class="grid-2">
        <div class="field"><label>Lunes a Jueves (ej. 08:00-18:00)</label><input class="input" id="sc-mon" value="${esc(initPol.monWindow || '08:00-18:00')}" /></div>
        <div class="field"><label>Viernes (ej. 08:00-15:00)</label><input class="input" id="sc-fri" value="${esc(initPol.friWindow || '08:00-13:00')}" /></div>
      </div>
      <div class="card-subtle" id="sc-colacion-info" style="font-size:12.5px;margin-bottom:10px;">
        <strong>Total semanal neto: ${esc(formatDurationMinutes(initSummary.weeklyNet))}</strong> (con 1h de colación diaria descontada en jornadas &gt; 5h).
      </div>
      <div class="field"><label>Tope semanal (h) si no aplica horario diario</label><input class="input" type="number" id="sc-wk" value="${initPol.weeklyStandardHours || 42}" min="1" max="80" /></div>
      <label style="display:flex;align-items:center;gap:8px;margin-bottom:8px;"><input type="checkbox" id="sc-use-daily" ${initPol.useDailySchedule ? 'checked' : ''} /> Calcular horas extra fuera del horario diario</label>
      <label style="display:flex;align-items:center;gap:8px;margin-bottom:8px;"><input type="checkbox" id="sc-sat50" ${initPol.saturday50 ? 'checked' : ''} /> Sábados al 50%</label>
      <label style="display:flex;align-items:center;gap:8px;margin-bottom:8px;"><input type="checkbox" id="sc-sun50" ${initPol.sunday50 ? 'checked' : ''} /> Domingos al 50%</label>
      <label style="display:flex;align-items:center;gap:8px;margin-bottom:12px;"><input type="checkbox" id="sc-hol100" ${initPol.holiday100 ? 'checked' : ''} /> Feriados al 100%</label>
      <button class="btn btn-primary btn-block" type="submit">Guardar configuración</button>
    </form>`,
    (body, close) => {
      const projSelect = body.querySelector('#sc-project');
      const monInput = body.querySelector('#sc-mon');
      const friInput = body.querySelector('#sc-fri');
      const wkInput = body.querySelector('#sc-wk');
      const infoBox = body.querySelector('#sc-colacion-info');
      const refreshSummary = () => {
        const s = computeNetSummary(monInput.value, friInput.value);
        if (infoBox) {
          infoBox.innerHTML = `<strong>Total semanal neto: ${esc(formatDurationMinutes(s.weeklyNet))}</strong> (con 1h de colación diaria descontada en jornadas &gt; 5h).`;
        }
      };
      monInput.addEventListener('input', refreshSummary);
      friInput.addEventListener('input', refreshSummary);

      if (projSelect) {
        projSelect.onchange = () => {
          currentProj = targets.find((p) => p.id === projSelect.value) || currentProj;
          const p = buildPolicyState(currentProj);
          monInput.value = p.monWindow || '08:00-18:00';
          friInput.value = p.friWindow || '08:00-13:00';
          wkInput.value = p.weeklyStandardHours || 42;
          body.querySelector('#sc-use-daily').checked = !!p.useDailySchedule;
          body.querySelector('#sc-sat50').checked = !!p.saturday50;
          body.querySelector('#sc-sun50').checked = !!p.sunday50;
          body.querySelector('#sc-hol100').checked = !!p.holiday100;
          refreshSummary();
        };
      }
      body.querySelector('#sched-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const pol = buildPolicyState(currentProj);
        const ljWin = monInput.value.trim();
        const friWin = friInput.value.trim();
        const s = computeNetSummary(ljWin, friWin);
        const nextPolicy = {
          ...pol,
          useDailySchedule: body.querySelector('#sc-use-daily').checked,
          weeklyStandardHours: Math.max(1, Math.min(80, Math.round(Number(wkInput.value) || 42))),
          monWindow: ljWin,
          tueWindow: ljWin,
          wedWindow: ljWin,
          thuWindow: ljWin,
          friWindow: friWin,
          monMinutes: s.ljNet,
          tueMinutes: s.ljNet,
          wedMinutes: s.ljNet,
          thuMinutes: s.ljNet,
          friMinutes: s.friNet,
          saturday50: body.querySelector('#sc-sat50').checked,
          sunday50: body.querySelector('#sc-sun50').checked,
          saturday100: false,
          sunday100: false,
          holiday100: body.querySelector('#sc-hol100').checked,
        };
        try {
          if (isStandaloneAttendanceProjectId(currentProj.id)) {
            await updateWorkspaceSchedulePolicy(currentProj.id, nextPolicy, allProjects);
          } else {
            await updateProjectOvertimePolicy(currentProj.id, nextPolicy);
          }
          close();
          showToast(`Jornada guardada (${currentProj.name})`);
        } catch (err) {
          showToast(err.message);
        }
      };
    }
  );
}
