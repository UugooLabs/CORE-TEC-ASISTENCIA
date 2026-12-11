import {
  ADMIN_TIERS,
  STANDALONE_BODEGA_PROJECT_ID,
  STANDALONE_OFICINA_PROJECT_ID,
  TODAY_FIXED_WORK_TYPES,
  WORK_TYPES,
  adminTierForEmail,
  allowsCrewSelectionForWorkType,
  approvalNotificationKey,
  buildAttendanceMemberDetailGroups,
  clampModalityForWorkType,
  codeForWorkType,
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
  hasValidAttendanceFicha,
  isAttendanceEligibleIdentity,
  isAttendanceLateOver10Min,
  isProjectAdmin,
  isProjectAttendanceExempt,
  isStandaloneAttendanceProjectId,
  labelForWorkType,
  netMinutesFromGrossSpan,
  normalizeCodeCatalog,
  normalizeEmail,
  normalizePolicy,
  normalizeTimeHhMm,
  normalizeUserCode,
  parseTimeToMinutes,
  pillLabelForWorkType,
  predefinedProjectCrewMembers,
  recordBelongsToUser,
  recordDurationMinutes,
  resolveProfileDisplayName,
  resolveWorkerProfileForIdentity,
  scheduledStartMinutesForDate,
  selectableWorkTypesFor,
} from './models.js';
import {
  attachExitToPendingApprovalRequest,
  deleteAttendanceRecord,
  submitAttendanceApprovalRequests,
  updateProjectOvertimePolicy,
  updateWorkspaceSchedulePolicy,
  upsertAttendanceBatch,
} from './repository.js';
import {
  captureGpsCoordinates,
  closeOverlayAlert,
  esc,
  getCachedGpsCoordinates,
  openModal,
  openOverlayAlert,
  requestLiveGpsFix,
  showToast,
} from './ui-helpers.js';
import { isIosSafari, isIosStandalone } from './firebase-config.js';
import { openWorkerFichaDetailModal } from './views-profiles.js';
import { downloadExcelWorkbook } from './xlsx-exporter.js';

const MONTHS_ES = [
  'Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio',
  'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre',
];

async function canAutoWarmGpsOnModalOpen() {
  if (typeof navigator === 'undefined') return false;
  if (!isIosSafari() && !isIosStandalone()) return true;
  try {
    if (navigator.permissions?.query) {
      const perm = await navigator.permissions.query({ name: 'geolocation' });
      return perm?.state === 'granted';
    }
  } catch {
    // Ignore Permissions API errors on older WebKit
  }
  return false;
}

function showLocationRequiredLastResortModal({ errorMessage, onLocationAcquired }) {
  openOverlayAlert({
    title: 'Activa la ubicación',
    message: errorMessage || 'Por favor activa la ubicación para marcar asistencia.',
    confirmLabel: 'Activar / Reintentar',
    cancelLabel: 'Cerrar',
    onConfirm: ({ setBusy, closeAlert }) => {
      setBusy(true, 'Verificando…');
      requestLiveGpsFix({
        forceFresh: true,
        onStatus: (st) => {
          if (st.status === 'ready' && st.coords) {
            closeAlert();
            onLocationAcquired?.(st.coords);
          } else if (st.status === 'denied' || st.status === 'error') {
            setBusy(
              false,
              'Activar / Reintentar',
              st.error || 'Por favor activa la ubicación para marcar asistencia.'
            );
          }
        },
      });
    },
  });
}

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
    ? `L-J ${pol.monWindow || '08:00-18:00'} · V ${pol.friWindow || '08:00-13:00'} (${weeklyStr})`
    : `${pol.weeklyStandardHours || 45}h semanales`;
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
  for (const em of state.workspaceAdmins?.platinumEmails || []) {
    const clean = normalizeEmail(em);
    if (!clean) continue;
    adminEmailsSet.add(clean);
    adminTiers[clean] = 'PLATINUM';
  }
  for (const em of state.workspaceAdmins?.approverEmails || []) {
    const clean = normalizeEmail(em);
    if (!clean) continue;
    adminEmailsSet.add(clean);
    const prevRank = ADMIN_TIERS[adminTiers[clean]]?.rank || 0;
    if ((ADMIN_TIERS['NORMAL']?.rank || 0) > prevRank) adminTiers[clean] = 'NORMAL';
  }
  if (state.capabilities?.isCorporateSolo && state.userEmail) {
    adminEmailsSet.add(state.userEmail);
    if (!adminTiers[state.userEmail]) adminTiers[state.userEmail] = 'CORPORATE';
  }
  const prioritizedAdmins = [...adminEmailsSet].sort((a, b) => {
    const ra = ADMIN_TIERS[adminTiers[a]]?.rank || 0;
    const rb = ADMIN_TIERS[adminTiers[b]]?.rank || 0;
    return rb - ra;
  });
  return {
    adminEmails: prioritizedAdmins.slice(0, 30),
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

function workTypeChipClass(wtKey) {
  switch (wtKey) {
    case 'OFICINA': return 'chip-wt-oficina';
    case 'BODEGA': return 'chip-wt-bodega';
    case 'VIAJE': return 'chip-wt-viaje';
    case 'CURSO': return 'chip-wt-curso';
    case 'CONGRESO': return 'chip-wt-congreso';
    case 'CASA': return 'chip-wt-casa';
    case 'CUSTOM': return 'chip-wt-custom';
    default: return '';
  }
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
  const allowsCrew = allowsCrewSelectionForWorkType(workType);
  const isSoloAttendanceLocked = isSoloRestricted || !allowsCrew;
  const modality = isSoloRestricted ? 'NORMAL' : clampModalityForWorkType(workType, state.attModality || 'NORMAL');
  const todayKey = currentTodayDateKey();
  const displayDate = formatDisplayDate(todayKey);
  const monthKey = state.attSelectedMonth || todayKey.slice(0, 7);
  const monthTitle = formatMonthTitleEs(monthKey);

  const allRecords = Object.values(state.attendanceByProject).flat();
  const allApprovals = Object.values(state.approvalsByProject).flat();
  const policyByProject = buildPolicyByProjectMap(activeProjects, state.workspaceSchedules);

  const isAdminPlatinumOrGold = !!state.capabilities?.canApproveAllAttendanceRequests;

  const myRecentConfirmed = allApprovals
    .filter(
      (r) =>
        normalizeEmail(r.requesterEmail) === state.userEmail &&
        r.status !== 'PENDING' &&
        !state.acknowledgedApprovalKeys.includes(approvalNotificationKey(r))
    )
    .sort((a, b) => (b.resolvedAtMillis || 0) - (a.resolvedAtMillis || 0));

  const myPendingApprovals = allApprovals
    .filter(
      (r) =>
        r.status === 'PENDING' &&
        (normalizeEmail(r.requesterEmail) === state.userEmail ||
          normalizeEmail(r.targetUserEmail) === state.userEmail)
    )
    .sort((a, b) => (b.requestedAtMillis || 0) - (a.requestedAtMillis || 0));

  const pendingTodayCount =
    (clockProject
      ? allRecords.filter((r) => r.projectId === clockProject.id && r.dateKey === todayKey && r._hasPendingWrites).length
      : 0) +
    myPendingApprovals.filter((r) => r.dateKey === todayKey && r._hasPendingWrites).length;

  const todayRecordsForScope = clockProject
    ? allRecords.filter(
        (r) =>
          r.projectId === clockProject.id &&
          r.dateKey === todayKey &&
          (r.workType || 'PROYECTO') === workType &&
          (workType !== 'CUSTOM' || r.customActivityId === selectedCustomId)
      )
    : [];
  const pendingEntriesToday = clockProject
    ? myPendingApprovals.filter(
        (r) =>
          r.projectId === clockProject.id &&
          r.dateKey === todayKey &&
          (r.requestType === 'ENTRY' || r.requestType === 'MANUAL_ENTRY') &&
          (r.workType || 'PROYECTO') === workType &&
          (workType !== 'CUSTOM' || r.customActivityId === selectedCustomId) &&
          !!String(r.entryTime || '').trim()
      )
    : [];
  const pendingExitsToday = clockProject
    ? myPendingApprovals.filter(
        (r) =>
          r.projectId === clockProject.id &&
          r.dateKey === todayKey &&
          (r.workType || 'PROYECTO') === workType &&
          (workType !== 'CUSTOM' || r.customActivityId === selectedCustomId) &&
          !!String(r.exitTime || '').trim()
      )
    : [];
  const markedEntries = todayRecordsForScope.filter((r) => !!String(r.entryTime || '').trim());
  const markedLunches = todayRecordsForScope.filter((r) => !!String(r.lunchTime || '').trim());
  const markedExits = todayRecordsForScope.filter((r) => !!String(r.exitTime || '').trim());
  const canMarkExit = workType === 'CASA' || markedEntries.length > 0 || pendingEntriesToday.length > 0;

  const entryTimeSub =
    markedEntries.length > 0
      ? `${markedEntries.length} reg. · ${markedEntries[markedEntries.length - 1].entryTime}`
      : pendingEntriesToday.length > 0
      ? `Pend. · ${pendingEntriesToday[0].entryTime}`
      : 'Marcar ahora';
  const exitTimeSub =
    markedExits.length > 0
      ? `${markedExits.length} reg. · ${markedExits[markedExits.length - 1].exitTime}`
      : pendingExitsToday.length > 0
      ? `Pend. · ${pendingExitsToday[0].exitTime}`
      : !canMarkExit
      ? 'Marca ingreso primero'
      : 'Marcar ahora';

  const activityLabelLower = labelForWorkType(codeCatalog, workType, selectedCustomId).toLowerCase();
  const entryTileLabel = workType === 'PROYECTO' ? 'Ingreso parque' : `Inicio ${activityLabelLower}`;
  const exitTileLabel = workType === 'PROYECTO' ? 'Salida parque' : `Fin ${activityLabelLower}`;
  const activeDestinationTitle =
    !isSoloRestricted && workType === 'PROYECTO' && selectedProject
      ? `${selectedProject.code ? `${selectedProject.code} · ` : ''}${selectedProject.name}`
      : pillLabelForWorkType(codeCatalog, workType, selectedCustomId);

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

  const overtimeMap = computeRecordOvertimeMap(allRecords, defaultOvertimePolicy(), policyByProject);

  const myOwnWorkedRecs = allRecords.filter(
    (r) =>
      r.monthKey === monthKey &&
      r.workType !== 'CASA' &&
      (!!r.entryTime || !!r.exitTime) &&
      recordBelongsToUser(r, state.userUid, state.userEmail, '', state.workerProfiles)
  );
  const myOwnWorkedDays = new Set(myOwnWorkedRecs.map((r) => r.dateKey)).size;
  const myOwnWorkedMins = myOwnWorkedRecs.reduce((s, r) => s + recordDurationMinutes(r), 0);

  const myAndMarkedRecs = filterMyAndMarkedAttendanceRecords(
    allRecords,
    monthKey,
    state.userEmail,
    state.userUid,
    state.workerProfiles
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

  const lunchBtnLabel =
    markedLunches.length > 0
      ? `Almuerzo: ${markedLunches[markedLunches.length - 1].lunchTime}`
      : 'Hora de almuerzo';

  const todaySummaryNames = todayRecordsForScope
    .slice(0, 4)
    .map((r) => resolveProfileDisplayName(r.userEmail, r.userName, state.workerProfiles, activeProjects));
  const todayExtraCount = Math.max(0, todayRecordsForScope.length - 4);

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
              <div style="margin-bottom:10px;">
                <div class="section-title">Marcar asistencia de hoy</div>
                <div class="att-clock-sub">${esc(displayDate)} · ${esc(activeDestinationTitle)}</div>
                <div class="att-role-hint">
                  ${
                    isCorporateSolo
                      ? 'Oficina / Corporativo · Registro individual'
                      : isBodegueroSolo
                      ? 'Bodega · Registro individual'
                      : isApprover
                      ? 'Registro directo (Administrativo)'
                      : isSupervisor
                      ? 'Supervisor · Ingreso directo'
                      : 'Requiere autorización de Supervisor o Administrativo'
                  }
                </div>
                ${
                  !isSoloRestricted && workType === 'PROYECTO' && isProjectAttendanceExempt(clockProject, state.userEmail)
                    ? `<div style="margin-top:4px;"><span class="badge badge-standby">Exento de asistencia en este proyecto (solo gestión)</span></div>`
                    : ''
                }
                ${
                  pendingTodayCount > 0
                    ? `<div style="margin-top:4px;"><span class="badge badge-standby">${pendingTodayCount} pendiente(s) de carga · Auto-sync</span></div>`
                    : ''
                }
              </div>

              ${
                !isSoloRestricted
                  ? `<div class="chips-scroll" style="margin-bottom:8px;">
                      ${activeProjects
                        .map(
                          (p) => `<button class="chip ${selectedProject?.id === p.id && workType === 'PROYECTO' ? 'selected' : ''}" data-action="select-att-project" data-id="${esc(p.id)}">
                            ${p.code ? `${esc(p.code)} · ` : ''}${esc(p.name)}
                          </button>`
                        )
                        .join('')}
                    </div>`
                  : ''
              }

              <div class="chips-scroll" style="margin-bottom:10px;">
                ${(isSoloRestricted ? allowedWorkTypes : TODAY_FIXED_WORK_TYPES)
                  .map(
                    (wtKey) =>
                      `<button class="chip ${workTypeChipClass(wtKey)} ${workType === wtKey ? 'selected' : ''}" data-action="select-att-worktype" data-wt="${wtKey}">${esc(pillLabelForWorkType(codeCatalog, wtKey))}</button>`
                  )
                  .join('')}
                ${customActivities
                  .map((act) => {
                    const isSel = workType === 'CUSTOM' && selectedCustomId === act.id;
                    return `<button class="chip chip-wt-custom ${isSel ? 'selected' : ''}" data-action="select-att-custom" data-custom-id="${esc(act.id)}">${esc(act.code ? `${act.code} · ${act.label}` : act.label)}</button>`;
                  })
                  .join('')}
              </div>

              ${
                !isSoloRestricted && workType === 'PROYECTO'
                  ? `<div class="att-modality-bar" style="margin-bottom:10px;">
                      <span class="att-modality-label">Modalidad:</span>
                      <div class="att-modality-pills">
                        <button class="chip ${modality === 'NORMAL' ? 'selected' : ''}" data-action="select-att-modality" data-mod="NORMAL">Normal</button>
                        <button class="chip chip-standby ${modality === 'STANDBY' ? 'selected' : ''}" data-action="select-att-modality" data-mod="STANDBY">🏨 Standby</button>
                      </div>
                    </div>`
                  : `<div class="muted" style="margin-bottom:10px;font-size:11.5px;">Modalidad: <strong>Normal</strong>${isSoloAttendanceLocked ? ' · Marcaje individual' : ''}</div>`
              }

              <div class="att-clock-grid" style="margin-bottom:8px;">
                <button class="clock-tile ${markedEntries.length > 0 || pendingEntriesToday.length > 0 ? 'is-marked-entry' : ''}" data-action="mark-entry">
                  <span class="clock-tile-icon">🟢</span>
                  <div class="clock-tile-text">
                    <div class="clock-tile-label">${esc(entryTileLabel)}</div>
                    <div class="clock-tile-time">${esc(entryTimeSub)}</div>
                  </div>
                </button>
                <button class="clock-tile ${markedExits.length > 0 || pendingExitsToday.length > 0 ? 'is-marked-exit' : !canMarkExit ? 'is-blocked' : ''}" data-action="mark-exit">
                  <span class="clock-tile-icon">🟠</span>
                  <div class="clock-tile-text">
                    <div class="clock-tile-label">${esc(exitTileLabel)}</div>
                    <div class="clock-tile-time">${esc(exitTimeSub)}</div>
                  </div>
                </button>
              </div>

              <div class="att-lunch-holiday-row" style="margin-bottom:8px;">
                <button class="att-lunch-btn ${markedLunches.length > 0 ? 'is-active' : ''}" data-action="mark-lunch">
                  <span>☕</span>
                  <span>${esc(lunchBtnLabel)}</span>
                </button>
                <button type="button" class="att-holiday-chip ${state.attHoliday ? 'selected' : ''}" data-action="toggle-att-holiday">
                  <span>${state.attHoliday ? '✓' : '📅'}</span>
                  <span>${state.attHoliday ? 'Feriado 100%' : 'Feriado'}</span>
                </button>
              </div>

              ${
                todayRecordsForScope.length > 0
                  ? `<div style="font-size:11.5px;color:var(--primary);font-weight:600;margin-bottom:8px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">
                      Hoy (${todayRecordsForScope.length}): ${esc(todaySummaryNames.join(', '))}${todayExtraCount > 0 ? ` +${todayExtraCount} más` : ''}
                    </div>`
                  : `<div class="muted" style="font-size:11.5px;margin-bottom:8px;line-height:1.35;">
                      ${
                        isSoloAttendanceLocked
                          ? 'Marcaje individual · Almuerzo no resta horas del día'
                          : 'Toca Ingreso o Salida para elegir integrantes y confirmar · Almuerzo no resta horas del día'
                      }
                    </div>`
              }

              <button class="btn btn-secondary btn-block" data-action="open-past-date">📅 Registrar fecha anterior</button>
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
                      <div style="min-width:0;flex:1;">
                        <div style="font-size:13px;font-weight:700;">${esc(req.displayDate || req.dateKey)} · ${esc(req.targetUserName || req.targetUserEmail)}</div>
                        <div class="muted">${esc(req.projectName)}${req.entryTime ? ` · Ing ${esc(req.entryTime)}` : ''}${req.exitTime ? ` · Sal ${esc(req.exitTime)}` : ''}</div>
                      </div>
                      <span class="badge badge-standby">${req._hasPendingWrites ? 'Auto-sync' : 'Pendiente'}</span>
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
                <button class="btn btn-primary btn-sm" data-action="export-excel">Excel</button>
              </div>
              <button class="btn btn-secondary btn-block" data-action="config-schedule" style="justify-content:flex-start;text-align:left;padding:10px 12px;height:auto;">
                <div style="min-width:0;width:100%;">
                  <div style="font-weight:700;font-size:13.5px;">⚙️ Configuración de jornada laboral</div>
                  <div class="muted" style="font-weight:500;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${selectedProject ? `${esc(selectedProject.name)} · ` : 'Oficina / Bodega · '}${esc(summarizeScheduleLabel(selectedProject ? selectedPolicy : policyByProject[STANDALONE_OFICINA_PROJECT_ID]))}</div>
                </div>
              </button>
            </div>`
          : ''
      }

      <div class="card">
        <div class="att-month-bar" style="margin-bottom:10px;">
          <button class="att-month-nav-btn" data-action="prev-att-month" aria-label="Mes anterior">◀</button>
          <div class="att-month-trigger">
            <div class="att-month-title">${esc(monthTitle)}</div>
            <div class="att-month-metrics">${myOwnWorkedDays} d trabajados · ${esc(formatDurationMinutes(myOwnWorkedMins))}</div>
            <input type="month" class="att-month-native" id="att-month-picker" value="${esc(monthKey)}" aria-label="Seleccionar mes" />
          </div>
          <button class="att-month-nav-btn" data-action="next-att-month" aria-label="Mes siguiente">▶</button>
        </div>
        <button class="btn btn-primary btn-block" data-action="open-my-ficha">📅 Ver mi ficha y calendario</button>
      </div>

      <div class="att-section-toggle" data-action="toggle-records-section">
        <div class="section-title" style="min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">🕒 Mis registros de ${esc(monthTitle)} (${myAndMarkedRecs.length})</div>
        <span class="muted">${recordsCollapsed ? '▼' : '▲'}</span>
      </div>
      ${
        recordsCollapsed
          ? ''
          : myAndMarkedRecs.length === 0
            ? `<div class="card muted" style="text-align:center;padding:16px;">Sin registros tuyos ni marcados para integrantes en ${esc(monthTitle)}. Toca Ingreso o Salida arriba, o usa "Registrar fecha anterior".</div>`
            : `<div class="list-stack">
                ${myAndMarkedRecs
                  .map((r) => renderAttendanceRow(r, overtimeMap[`${r.projectId}_${r.id}`], state))
                  .join('')}
              </div>`
      }

      ${
        isAdminPlatinumOrGold
          ? `<div class="att-section-toggle" data-action="toggle-details-section">
              <div style="min-width:0;flex:1;">
                <div class="section-title">👥 Detalle por integrante · ${esc(monthTitle)}</div>
                <div class="muted">${detailResult.groups.length} ${detailResult.groups.length === 1 ? 'grupo' : 'grupos'} · Proyectos, Corporativo y Bodeguero</div>
              </div>
              <span class="muted">${detailsCollapsed ? '▼' : '▲'}</span>
            </div>
            ${
              detailsCollapsed
                ? ''
                : detailResult.groups.length === 0
                  ? `<div class="card muted" style="text-align:center;padding:16px;">Sin proyectos ni grupos registrados para ${esc(monthTitle)}.</div>`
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
            }`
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
      <div class="row-between" style="gap:8px;cursor:pointer;" data-action="toggle-person-shifts" data-person-key="${esc(expandKey)}">
        <div style="min-width:0;flex:1;">
          <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
            <strong>${esc(person.displayName)}</strong>
            ${isSelf ? `<span class="badge badge-green">Tú</span>` : ''}
          </div>
          ${person.email.includes('@') ? `<div class="muted" style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${esc(person.email)}</div>` : ''}
          <div class="muted" style="margin-top:2px;">
            ${person.projectDaysCount}d proy · ${person.bodegaDaysCount}d bod · ${person.casaDaysCount}d casa
          </div>
        </div>
        <div style="display:flex;align-items:center;gap:6px;flex-shrink:0;">
          <div style="background:rgba(57,122,80,0.14);border-radius:10px;padding:4px 8px;text-align:right;">
            <div style="font-weight:800;font-size:13px;color:var(--primary);">${esc(formatDurationMinutes(person.totalMinutes))}</div>
            <div class="muted" style="font-size:10px;">${esc(formatHoursDecimal(person.totalMinutes))}</div>
          </div>
          <span class="muted">${isExpanded ? '▲' : '▼'}</span>
        </div>
      </div>

      <div class="ot-strip">
        <div class="ot-mini">
          <div class="ot-mini-label">Normales</div>
          <div class="ot-mini-val">${esc(formatDurationMinutes(person.normalMinutes))}<br>${esc(formatHoursDecimal(person.normalMinutes))}</div>
        </div>
        <div class="ot-mini ${person.overtime50Minutes > 0 ? 'is-amber' : ''}">
          <div class="ot-mini-label">50%</div>
          <div class="ot-mini-val">${esc(formatDurationMinutes(person.overtime50Minutes))}<br>${esc(formatHoursDecimal(person.overtime50Minutes))}</div>
        </div>
        <div class="ot-mini ${person.overtime100Minutes > 0 ? 'is-purple' : ''}">
          <div class="ot-mini-label">100%</div>
          <div class="ot-mini-val">${esc(formatDurationMinutes(person.overtime100Minutes))}<br>${esc(formatHoursDecimal(person.overtime100Minutes))}</div>
        </div>
        <div class="ot-mini ${person.standbyMinutes > 0 ? 'is-standby' : ''}">
          <div class="ot-mini-label">Standby</div>
          <div class="ot-mini-val">${esc(formatDurationMinutes(person.standbyMinutes))}<br>${esc(formatHoursDecimal(person.standbyMinutes))}</div>
        </div>
      </div>

      <div style="display:flex;align-items:center;justify-content:space-between;gap:6px;margin-top:8px;flex-wrap:wrap;">
        <div style="display:flex;gap:4px;flex-wrap:wrap;flex:1;min-width:0;">
          ${(person.projectNames || [])
            .map((pn) => `<span class="badge" style="background:var(--surface-variant);color:var(--text);">${esc(pn)}</span>`)
            .join('')}
        </div>
        <button class="btn btn-tonal btn-sm" data-action="open-person-ficha" data-email="${esc(person.email)}">📅 Ver ficha y calendario</button>
      </div>

      ${
        isExpanded && person.records.length > 0
          ? `<div class="list-stack" style="margin-top:8px;padding-top:8px;border-top:1px solid var(--outline-variant);">
              ${person.records
                .map((rec) => {
                  const wt = rec.workType || 'PROYECTO';
                  const cat = normalizeCodeCatalog(state.workspaceCodeCatalog);
                  const placeText = wt === 'PROYECTO' ? rec.projectName : (wt === 'CUSTOM' && rec.projectName ? rec.projectName : labelForWorkType(cat, wt, rec.customActivityId));
                  const bd = overtimeMapRecordSafe(state, rec);
                  return `<div class="card-subtle" style="padding:8px 10px;">
                    <div class="row-between" style="gap:6px;">
                      <strong style="font-size:12px;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">${esc(rec.displayDate || rec.dateKey)} · ${esc(placeText)}</strong>
                      <span style="font-weight:700;font-size:12px;color:var(--primary);white-space:nowrap;">${wt === 'CASA' ? '0.00 h' : rec.entryTime && !rec.exitTime ? 'Sin salida' : `${esc(formatDurationMinutes(recordDurationMinutes(rec)))} (${esc(formatHoursDecimal(recordDurationMinutes(rec)))})`}</span>
                    </div>
                    ${
                      wt !== 'CASA'
                        ? `<div class="row-between" style="margin-top:2px;">
                            <div class="muted" style="font-size:11px;">Ing: ${esc(rec.entryTime || '—')}${rec.lunchTime ? ` · Alm: ${esc(rec.lunchTime)} (1h)` : ''} · Sal: ${esc(rec.exitTime || '—')}</div>
                            ${rec.holiday ? `<span class="badge badge-amber">Feriado</span>` : bd?.overtime50Minutes ? `<span class="badge badge-amber">50%: ${esc(formatDurationMinutes(bd.overtime50Minutes))}</span>` : ''}
                          </div>`
                        : `<div class="muted" style="font-size:11px;">Código 001 · En casa</div>`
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

function overtimeMapRecordSafe(state, rec) {
  const activeProjects = (state.projects || []).filter((p) => !p.deleted);
  const policyByProject = buildPolicyByProjectMap(activeProjects, state.workspaceSchedules);
  const map = computeRecordOvertimeMap([rec], defaultOvertimePolicy(), policyByProject);
  return map[`${rec.projectId}_${rec.id}`] || null;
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
  const isOwn = recordBelongsToUser(rec, state.userUid, state.userEmail, '', state.workerProfiles);
  const isMarkedByOtherByMe =
    !isOwn &&
    !!state.userEmail &&
    normalizeEmail(rec.markedByEmail) === state.userEmail;

  return `
    <div class="att-record-card ${mod === 'STANDBY' && wt !== 'CASA' ? 'is-standby' : ''}">
      <div class="row-between" style="gap:6px;">
        <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;min-width:0;flex:1;">
          <span class="badge ${badgeCls}">${esc(label)}</span>
          ${rec._hasPendingWrites ? `<span class="badge badge-standby">Auto-sync</span>` : ''}
          <strong style="font-size:13.5px;">${esc(personName)}</strong>
          ${isOwn ? `<span class="badge badge-green">Tú</span>` : ''}
          ${isMarkedByOtherByMe ? `<span class="badge badge-viaje">Marcado por ti</span>` : ''}
        </div>
        <span style="font-weight:800;font-size:13px;color:var(--primary);white-space:nowrap;">${wt === 'CASA' ? 'Casa' : esc(formatDurationMinutes(mins))}</span>
      </div>
      <div class="muted" style="font-size:12px;">
        ${esc(rec.displayDate || rec.dateKey)}
        ${wt !== 'CASA' ? ` · Ing ${esc(rec.entryTime || '--:--')}${rec.lunchTime ? ` · Alm ${esc(formatLunchWindow(rec.lunchTime))}` : ''} · Sal ${esc(rec.exitTime || '--:--')}` : ''}
        ${bd?.overtime50Minutes ? ` · 50%: ${formatHoursDecimal(bd.overtime50Minutes)}` : ''}
        ${bd?.overtime100Minutes ? ` · 100%: ${formatHoursDecimal(bd.overtime100Minutes)}` : ''}
        ${rec.holiday ? ` · Feriado` : ''}
      </div>
      ${state.capabilities?.canApproveAllAttendanceRequests && loc ? `<div class="muted" style="font-size:11.5px;">📍 ${esc(loc)}</div>` : ''}
      <div style="display:flex;gap:6px;margin-top:4px;">
        <button class="btn btn-secondary btn-sm" data-action="edit-attendance-row" data-project="${esc(rec.projectId)}" data-rec="${esc(rec.id)}">Editar</button>
        <button class="btn btn-danger btn-sm" data-action="delete-attendance-row" data-project="${esc(rec.projectId)}" data-rec="${esc(rec.id)}">Eliminar</button>
      </div>
    </div>
  `;
}

export function bindAttendanceEvents(root, getState, { setState, ackApprovalKey }) {
  root.addEventListener('change', (e) => {
    if (e.target?.id === 'att-month-picker') {
      setState({ attSelectedMonth: e.target.value });
    }
  });

  root.addEventListener('click', async (e) => {
    const btn = e.target.closest('[data-action]');
    if (!btn) return;
    try {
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
    const isSoloAttendanceLocked = isSoloRestricted || !allowsCrewSelectionForWorkType(workType);
    const isActorEligible =
      !state.workerProfilesLoaded ||
      isAttendanceEligibleIdentity(state.workerProfiles, state.userEmail);
    const extraForProject = (state.attExtraMembersByProject || {})[project.id] || [];
    const roster = isSoloAttendanceLocked
      ? (isActorEligible ? [{ email: state.userEmail, displayName: resolveProfileDisplayName(state.userEmail, state.userDisplayName, state.workerProfiles, activeProjects) }] : [])
      : predefinedProjectCrewMembers(
          project,
          extraForProject,
          state.workerProfiles,
          state.userEmail,
          state.userDisplayName,
          !!state.workerProfilesLoaded
        );
    const allowedRosterEmails = new Set(roster.map((m) => m.email));
    const filteredSelected = (state.attSelectedMembers || []).filter((em) => allowedRosterEmails.has(em));
    const selectedEmails = isSoloAttendanceLocked
      ? (isActorEligible ? [state.userEmail] : [])
      : filteredSelected.length
      ? filteredSelected
      : roster.map((m) => m.email);
    const selectedCrewMembers = selectedEmails.map((em) => roster.find((m) => m.email === em) || { email: em, displayName: em.split('@')[0] });
    const modality = isSoloRestricted ? 'NORMAL' : clampModalityForWorkType(workType, state.attModality || 'NORMAL');
    const isApprover = isSoloRestricted ? false : effectiveIsApproverAdmin(project, state.capabilities, state.userEmail, state.userUid);
    const isSupervisor = isSoloRestricted ? false : effectiveIsSupervisor(project, state.capabilities, state.userEmail);
    const myRole = isSoloRestricted
      ? (isCorporateSolo ? 'ADMIN' : 'BODEGUERO')
      : effectiveRoleForProject(project, state.capabilities, state.userEmail, state.userUid);

    const policyByProject = buildPolicyByProjectMap(activeProjects, state.workspaceSchedules);
    const activeSchedulePolicy =
      workType === 'OFICINA'
        ? (policyByProject[STANDALONE_OFICINA_PROJECT_ID] || defaultOvertimePolicy())
        : workType === 'BODEGA'
        ? (policyByProject[STANDALONE_BODEGA_PROJECT_ID] || defaultOvertimePolicy())
        : (policyByProject[project.id] || defaultOvertimePolicy());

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
    } else if (action === 'mark-entry' || action === 'mark-exit') {
      if (!isActorEligible) {
        showToast('Tu ficha de personal debe tener correo y código asignado para registrar asistencia');
        return;
      }
      openCrewConfirmModal({
        isEntry: action === 'mark-entry',
        project,
        roster,
        selectedCrewMembers,
        workType,
        customActivityId,
        modality,
        activeSchedulePolicy,
        isApprover,
        isSupervisor,
        isSoloRestricted,
        myRole,
        codeCatalog,
        allRecords,
        state,
        setState,
      });
    } else if (action === 'mark-lunch') {
      if (!isActorEligible) {
        showToast('Tu ficha de personal debe tener correo y código asignado para registrar almuerzo');
        return;
      }
      openTodayLunchModal({
        project,
        selectedCrewMembers,
        workType,
        customActivityId,
        modality,
        codeCatalog,
        allRecords,
        isSoloRestricted,
        state,
      });
    } else if (action === 'open-past-date') {
      if (!isActorEligible) {
        showToast('Tu ficha de personal debe tener correo y código asignado para registrar fechas');
        return;
      }
      openPastDateModal(project, selectedCrewMembers, roster, state, isApprover, myRole);
    }
    } catch (err) {
      console.error('[Attendance] action error:', err);
      showToast(err?.message || 'Error al procesar asistencia');
    }
  });
}

function openCrewConfirmModal({
  isEntry,
  project,
  roster,
  selectedCrewMembers,
  workType,
  customActivityId,
  modality,
  activeSchedulePolicy,
  isApprover,
  isSupervisor,
  isSoloRestricted,
  myRole,
  codeCatalog,
  allRecords,
  state,
  setState,
}) {
  const now = new Date();
  const todayKey = currentTodayDateKey(now);
  const displayDate = formatDisplayDate(todayKey);
  const monthKey = todayKey.slice(0, 7);
  const existingForDate = allRecords.filter((r) => r.projectId === project.id && r.dateKey === todayKey);

  const memberMap = new Map();
  roster.forEach((m) => {
    if (m?.email) memberMap.set(m.email, m);
  });
  selectedCrewMembers.forEach((m) => {
    if (m?.email && !memberMap.has(m.email)) memberMap.set(m.email, m);
  });
  const soloLocked = !!isSoloRestricted || !allowsCrewSelectionForWorkType(workType);
  const pendingEntryReqsToday = Object.values(state.approvalsByProject || {})
    .flat()
    .filter(
      (r) =>
        r.projectId === project.id &&
        r.dateKey === todayKey &&
        r.status === 'PENDING' &&
        (r.requestType === 'ENTRY' || r.requestType === 'MANUAL_ENTRY') &&
        (r.workType || 'PROYECTO') === workType &&
        (workType !== 'CUSTOM' || r.customActivityId === customActivityId) &&
        !!String(r.entryTime || '').trim()
    );
  const findMemberRecordPre = (m) => {
    const uid = m.email === state.userEmail ? state.userUid : '';
    const matches = existingForDate.filter((r) =>
      recordBelongsToUser(r, uid, m.email, m.userCode || '', state.workerProfiles)
    );
    return matches.find((r) => !!r.entryTime && !r.exitTime) || matches[0] || null;
  };
  const findMemberPendingEntryRequestPre = (m) => {
    const cleanEm = normalizeEmail(m.email);
    const resolvedSelfWp = resolveWorkerProfileForIdentity(state.workerProfiles, cleanEm, m.userCode || '');
    const cleanCode = normalizeUserCode(m.userCode || resolvedSelfWp?.userCode || '');
    return (
      pendingEntryReqsToday.find((r) => {
        const effTarget = normalizeEmail(r.targetUserEmail) || normalizeEmail(r.requesterEmail);
        const effCode = normalizeUserCode(r.targetUserCode || r.userCode || '');
        if (cleanEm && effTarget === cleanEm) return true;
        if (cleanCode && effCode && effCode === cleanCode) return true;
        const reqWp = resolveWorkerProfileForIdentity(state.workerProfiles, effTarget, effCode);
        return !!(reqWp && ((cleanEm && normalizeEmail(reqWp.email) === cleanEm) || (cleanCode && normalizeUserCode(reqWp.userCode) === cleanCode)));
      }) || null
    );
  };
  const memberHasEntryToday = (m) => {
    const matched = findMemberRecordPre(m);
    const pendingReq = findMemberPendingEntryRequestPre(m);
    return !!(matched && String(matched.entryTime || '').trim()) || !!pendingReq;
  };
  // Inject any entered member from today's records/pending requests so they appear as chips on Exit
  if (!isEntry && workType !== 'CASA') {
    for (const r of existingForDate) {
      if (!String(r.entryTime || '').trim()) continue;
      const wp = resolveWorkerProfileForIdentity(state.workerProfiles, r.userEmail, r.userCode);
      const em = normalizeEmail(wp?.email || r.userEmail);
      if (!em || (state.workerProfilesLoaded && !hasValidAttendanceFicha(wp))) continue;
      if (!memberMap.has(em)) {
        memberMap.set(em, {
          email: em,
          displayName: wp?.displayName || r.userName || em.split('@')[0],
          userCode: wp?.userCode || r.userCode || '',
        });
      }
    }
    for (const req of pendingEntryReqsToday) {
      const rawEm = normalizeEmail(req.targetUserEmail) || normalizeEmail(req.requesterEmail);
      const rawCode = req.targetUserCode || req.userCode || '';
      const wp = resolveWorkerProfileForIdentity(state.workerProfiles, rawEm, rawCode);
      const em = normalizeEmail(wp?.email || rawEm);
      if (!em || (state.workerProfilesLoaded && !hasValidAttendanceFicha(wp))) continue;
      if (!memberMap.has(em)) {
        memberMap.set(em, {
          email: em,
          displayName: wp?.displayName || req.targetUserName || req.requesterName || em.split('@')[0],
          userCode: wp?.userCode || rawCode || '',
        });
      }
    }
  }

  let initialChosenEmails = soloLocked ? [state.userEmail] : selectedCrewMembers.map((m) => m.email);
  if (!isEntry && !soloLocked && workType !== 'CASA') {
    const selectedEntered = selectedCrewMembers.filter(memberHasEntryToday).map((m) => m.email);
    const allEntered = [...memberMap.values()].filter(memberHasEntryToday).map((m) => m.email);
    if (selectedEntered.length > 0) {
      initialChosenEmails = selectedEntered;
    } else if (allEntered.includes(state.userEmail)) {
      initialChosenEmails = [state.userEmail];
    } else if (allEntered.length > 0) {
      initialChosenEmails = allEntered;
    }
  }
  const chosen = new Set(initialChosenEmails);

  let timeHhMm = currentTimeHhMm(now);
  let isManualTime = false;
  let lateComment = '';
  let isSubmitting = false;
  const cachedGps = getCachedGpsCoordinates();
  const gpsState = {
    coords: cachedGps,
    locating: false,
    denied: false,
    error: '',
  };
  const gpsCancelRef = { cancel: null };
  let isModalClosed = false;

  const scheduledStartMins = scheduledStartMinutesForDate(activeSchedulePolicy, todayKey);
  const scheduledStartLabel = `${String(Math.floor(scheduledStartMins / 60)).padStart(2, '0')}:${String(scheduledStartMins % 60).padStart(2, '0')}`;

  const modalTitle =
    workType === 'CASA' ? 'Registrar día en casa' : isEntry ? 'Confirmar ingreso' : 'Confirmar salida';
  const placeSubtitle =
    workType === 'PROYECTO'
      ? `${project.code ? `${project.code} · ` : ''}${project.name} · ${modality === 'STANDBY' ? 'Standby' : 'Normal'}`
      : pillLabelForWorkType(codeCatalog, workType, customActivityId);
  const holidaySuffix = state.attHoliday && workType !== 'CASA' ? ' · Feriado 100%' : '';

  openModal(
    modalTitle,
    `<div class="list-stack" id="cc-modal-wrap">
      <div style="font-size:12.5px;font-weight:700;color:var(--primary);margin-top:-6px;">${esc(placeSubtitle)}${esc(holidaySuffix)}</div>
      <div id="cc-missing-warning"></div>
      ${
        soloLocked
          ? `<div class="card-subtle" style="font-size:13px;">
              <strong>Registro individual:</strong> ${esc(roster[0]?.displayName || state.userDisplayName || state.userEmail)}
            </div>`
          : `<div>
              <div style="font-size:13px;font-weight:700;margin-bottom:6px;" id="cc-members-heading">Integrantes predefinidos (${chosen.size})</div>
              <div class="chips-row" id="cc-members-chips"></div>
              <div id="cc-quick-exit-actions" style="display:flex;gap:6px;flex-wrap:wrap;margin-top:6px;"></div>
              <div id="cc-ficha-picker-inline" style="display:none;"></div>
            </div>`
      }
      ${
        workType !== 'CASA'
          ? `<div>
              <button type="button" class="btn btn-secondary btn-block" id="cc-manual-toggle-btn">
                🕒 Colocar hora manualmente (${esc(timeHhMm)})
              </button>
              <div id="cc-manual-time-wrap" style="display:none;margin-top:8px;">
                <div style="display:flex;gap:8px;align-items:center;">
                  <input class="input" type="time" id="cc-time-input" value="${esc(timeHhMm)}" style="flex:1;" />
                  <button type="button" class="btn btn-secondary btn-sm" id="cc-reset-now-btn">Ahora</button>
                </div>
              </div>
            </div>`
          : ''
      }
      <div id="cc-manual-notice"></div>
      <div id="cc-late-wrap"></div>
      <div class="modal-actions-2">
        <button type="button" class="btn btn-secondary" id="cc-cancel-btn">Cancelar</button>
        <button type="button" class="btn btn-primary" id="cc-confirm-btn">Confirmar</button>
      </div>
    </div>`,
    (body, close, registerOnClose) => {
      const warningEl = body.querySelector('#cc-missing-warning');
      const headingEl = body.querySelector('#cc-members-heading');
      const chipsEl = body.querySelector('#cc-members-chips');
      const quickExitEl = body.querySelector('#cc-quick-exit-actions');
      const pickerWrap = body.querySelector('#cc-ficha-picker-inline');
      const manualToggleBtn = body.querySelector('#cc-manual-toggle-btn');
      const manualTimeWrap = body.querySelector('#cc-manual-time-wrap');
      const timeInput = body.querySelector('#cc-time-input');
      const resetNowBtn = body.querySelector('#cc-reset-now-btn');
      const manualNoticeEl = body.querySelector('#cc-manual-notice');
      const lateWrap = body.querySelector('#cc-late-wrap');
      const cancelBtn = body.querySelector('#cc-cancel-btn');
      const confirmBtn = body.querySelector('#cc-confirm-btn');

      const getChosenMembers = () =>
        [...chosen].map((em) => memberMap.get(em) || { email: em, displayName: em.split('@')[0] });

      const findMemberRecord = findMemberRecordPre;
      const findMemberPendingEntryRequest = findMemberPendingEntryRequestPre;

      const getMembersWithoutEntry = () => {
        if (isEntry || workType === 'CASA') return [];
        return getChosenMembers().filter((m) => !memberHasEntryToday(m));
      };

      const syncDynamicSections = () => {
        if (headingEl) {
          headingEl.textContent = `Integrantes predefinidos (${chosen.size})`;
        }
        const missing = getMembersWithoutEntry();
        const hasPendingAttached =
          !isEntry &&
          workType !== 'CASA' &&
          missing.length === 0 &&
          getChosenMembers().some((m) => {
            const matched = findMemberRecord(m);
            return (!matched || !String(matched.entryTime || '').trim()) && !!findMemberPendingEntryRequest(m);
          });
        if (warningEl) {
          warningEl.innerHTML =
            missing.length > 0
              ? `<div class="notice-box notice-box-error">
                  <strong>Sin ingreso previo:</strong> ${esc(missing.map((m) => m.displayName).join(', '))}. Deben marcar ingreso antes de poder marcar la salida (o desmárcalos arriba).
                </div>`
              : hasPendingAttached
              ? `<div class="notice-box notice-box-warn">
                  <strong>Ingreso pendiente de confirmación:</strong> La salida se guardará adjunta a tu misma solicitud pendiente (funciona con o sin conexión).
                </div>`
              : '';
        }
        if (manualToggleBtn) {
          manualToggleBtn.textContent = isManualTime
            ? `🕒 Hora manual: ${timeHhMm} · ${displayDate}`
            : `🕒 Colocar hora manualmente (${timeHhMm})`;
        }
        if (manualTimeWrap) {
          manualTimeWrap.style.display = isManualTime ? 'block' : 'none';
        }
        if (manualNoticeEl) {
          manualNoticeEl.innerHTML = isManualTime
            ? `<div class="notice-box notice-box-warn">
                ${
                  !isApprover && !isSupervisor
                    ? `<strong>Aviso:</strong> Un Administrador o Supervisor debe autorizar este registro con hora manual (${esc(timeHhMm)}). Al autorizarse, se notificará automáticamente por Telegram.`
                    : `<strong>Aviso:</strong> Registro con hora manual (${esc(timeHhMm)}). Requiere autorización de Administrador o Supervisor; al confirmar con tu cargo quedará autorizado y se enviará a Telegram.`
                }
              </div>`
            : '';
        }
        const showLate =
          isEntry &&
          workType !== 'CASA' &&
          isAttendanceLateOver10Min(timeHhMm, activeSchedulePolicy, todayKey);
        if (lateWrap) {
          if (showLate) {
            if (!lateWrap.querySelector('#cc-late-input')) {
              lateWrap.innerHTML = `
                <div class="field" style="margin:0;">
                  <label style="color:var(--tertiary);">Ingreso mayor a 10 min del horario (${esc(scheduledStartLabel)}). Puedes dejar un comentario:</label>
                  <input class="input" id="cc-late-input" placeholder="Comentario (opcional)" maxlength="150" value="${esc(lateComment)}" />
                </div>`;
              lateWrap.querySelector('#cc-late-input')?.addEventListener('input', (ev) => {
                lateComment = ev.target.value;
              });
            }
          } else {
            lateWrap.innerHTML = '';
          }
        }
        if (quickExitEl && !soloLocked) {
          const selfEntered = [...memberMap.values()].some(
            (m) => normalizeEmail(m.email) === normalizeEmail(state.userEmail) && memberHasEntryToday(m)
          );
          const enteredMembers = [...memberMap.values()].filter(memberHasEntryToday);
          const buttons = [];
          if (!isEntry && workType !== 'CASA' && selfEntered) {
            buttons.push(`<button type="button" class="chip" id="cc-solo-exit-btn">Solo mi salida</button>`);
          }
          if (!isEntry && workType !== 'CASA' && missing.length > 0 && enteredMembers.length > 0) {
            buttons.push(`<button type="button" class="chip" id="cc-entered-exit-btn">Solo con ingreso hoy (${enteredMembers.length})</button>`);
          }
          quickExitEl.innerHTML = buttons.join('');
          quickExitEl.querySelector('#cc-solo-exit-btn')?.addEventListener('click', () => {
            chosen.clear();
            chosen.add(state.userEmail);
            state.attSelectedMembers = [...chosen];
            renderCrewChips();
            syncDynamicSections();
          });
          quickExitEl.querySelector('#cc-entered-exit-btn')?.addEventListener('click', () => {
            chosen.clear();
            enteredMembers.forEach((m) => chosen.add(m.email));
            state.attSelectedMembers = [...chosen];
            renderCrewChips();
            syncDynamicSections();
          });
        }
        if (confirmBtn) {
          confirmBtn.disabled = isSubmitting || chosen.size === 0 || missing.length > 0;
        }
      };

      const triggerGpsCapture = (forceFresh = false) => {
        gpsCancelRef.cancel?.();
        gpsState.locating = true;
        requestLiveGpsFix({
          forceFresh,
          cancelRef: gpsCancelRef,
          onStatus: (st) => {
            if (isModalClosed) return;
            gpsState.coords = st.coords || null;
            gpsState.locating = st.status === 'locating';
            gpsState.denied = !!st.denied;
            gpsState.error = st.error || '';
            syncDynamicSections();
          },
        });
      };

      const renderCrewChips = () => {
        if (!chipsEl) return;
        const chipsHtml = [...memberMap.values()]
          .map((m) => {
            const isSel = chosen.has(m.email);
            return `<button type="button" class="chip ${isSel ? 'selected' : ''}" data-cc-m="${esc(m.email)}">${isSel ? '✓ ' : ''}${esc(m.displayName)}</button>`;
          })
          .join('');
        chipsEl.innerHTML = `${chipsHtml}<button type="button" class="chip" id="cc-add-ficha-btn">+ Añadir</button>`;
        chipsEl.querySelectorAll('[data-cc-m]').forEach((el) => {
          el.onclick = () => {
            const em = el.dataset.ccM;
            if (chosen.has(em)) {
              if (chosen.size > 1) chosen.delete(em);
            } else {
              chosen.add(em);
            }
            if (!soloLocked) {
              state.attSelectedMembers = [...chosen];
            }
            renderCrewChips();
            syncDynamicSections();
          };
        });
        const addBtn = chipsEl.querySelector('#cc-add-ficha-btn');
        if (addBtn && pickerWrap) {
          addBtn.onclick = () => {
            const available = (state.workerProfiles || [])
              .filter((w) => hasValidAttendanceFicha(w) && !memberMap.has(normalizeEmail(w.email)))
              .sort((a, b) => (a.displayName || a.email).localeCompare(b.displayName || b.email));
            if (available.length === 0) {
              showToast('No hay más fichas válidas con correo y código asignado.');
              return;
            }
            pickerWrap.style.display = pickerWrap.style.display === 'none' ? 'block' : 'none';
            if (pickerWrap.style.display === 'none') return;
            pickerWrap.innerHTML = `
              <div class="card-subtle" style="margin-top:8px;">
                <div class="field" style="margin-bottom:6px;"><input class="input" id="cc-ficha-search" placeholder="Buscar ficha por nombre o código..." /></div>
                <div class="list-stack" id="cc-ficha-results" style="max-height:170px;overflow:auto;"></div>
              </div>`;
            const searchEl = pickerWrap.querySelector('#cc-ficha-search');
            const listEl = pickerWrap.querySelector('#cc-ficha-results');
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
                        (w) => `<button type="button" class="card-subtle" style="text-align:left;width:100%;cursor:pointer;" data-pick-cc-ficha="${esc(normalizeEmail(w.email))}">
                          <div style="font-weight:700;">${w.userCode ? `${esc(w.userCode)} · ` : ''}${esc(w.displayName || w.email)}</div>
                          <div class="muted">${esc(normalizeEmail(w.email))}</div>
                        </button>`
                      )
                      .join('');
              listEl.querySelectorAll('[data-pick-cc-ficha]').forEach((pickBtn) => {
                pickBtn.onclick = () => {
                  const em = pickBtn.dataset.pickCcFicha;
                  const ficha = available.find((w) => normalizeEmail(w.email) === em);
                  if (!ficha) return;
                  const memberObj = { email: em, displayName: ficha.displayName || em.split('@')[0] };
                  memberMap.set(em, memberObj);
                  chosen.add(em);
                  const prevExtras = state.attExtraMembersByProject || {};
                  const curList = prevExtras[project.id] || [];
                  state.attExtraMembersByProject = {
                    ...prevExtras,
                    [project.id]: [...curList.filter((m) => m.email !== em), memberObj],
                  };
                  state.attSelectedMembers = [...chosen];
                  pickerWrap.style.display = 'none';
                  renderCrewChips();
                  syncDynamicSections();
                  showToast(`${memberObj.displayName} añadido`);
                };
              });
            };
            drawList('');
            searchEl?.addEventListener('input', () => drawList(searchEl.value));
          };
        }
      };

      if (manualToggleBtn) {
        manualToggleBtn.onclick = () => {
          isManualTime = !isManualTime;
          if (!isManualTime) {
            timeHhMm = currentTimeHhMm(new Date());
            if (timeInput) timeInput.value = timeHhMm;
          }
          syncDynamicSections();
        };
      }
      if (timeInput) {
        timeInput.addEventListener('change', () => {
          const val = normalizeTimeHhMm(timeInput.value);
          if (val) {
            timeHhMm = val;
            isManualTime = true;
            syncDynamicSections();
          }
        });
      }
      if (resetNowBtn) {
        resetNowBtn.onclick = () => {
          timeHhMm = currentTimeHhMm(new Date());
          if (timeInput) timeInput.value = timeHhMm;
          isManualTime = false;
          syncDynamicSections();
        };
      }
      const clockTickTimer = setInterval(() => {
        if (!isManualTime) {
          const refreshed = currentTimeHhMm(new Date());
          if (refreshed !== timeHhMm) {
            timeHhMm = refreshed;
            if (timeInput) timeInput.value = refreshed;
            syncDynamicSections();
          }
        }
      }, 10000);
      registerOnClose?.(() => {
        isModalClosed = true;
        clearInterval(clockTickTimer);
        gpsCancelRef.cancel?.();
        closeOverlayAlert();
      });

      const submitConfirmedAttendance = async (coords) => {
        const chosenList = getChosenMembers();
        const missing = getMembersWithoutEntry();
        if (chosenList.length === 0 || missing.length > 0 || isSubmitting) return;
        isSubmitting = true;
        confirmBtn.disabled = true;
        confirmBtn.textContent = 'Guardando…';
        const confirmNow = new Date();
        const confirmDateKey = isManualTime ? todayKey : currentTodayDateKey(confirmNow);
        const confirmDisplayDate = formatDisplayDate(confirmDateKey);
        const confirmMonthKey = confirmDateKey.slice(0, 7);
        const finalTime = isManualTime
          ? (normalizeTimeHhMm(timeInput?.value || timeHhMm) || currentTimeHhMm(confirmNow))
          : currentTimeHhMm(confirmNow);
        const noteToSave =
          isEntry && workType !== 'CASA' && isAttendanceLateOver10Min(finalTime, activeSchedulePolicy, confirmDateKey)
            ? lateComment.trim().slice(0, 150)
            : '';
        const offlineNote =
          typeof navigator !== 'undefined' && navigator.onLine === false
            ? ' · Sin conexión: guardado en Pendiente de carga'
            : '';
        try {
          if (!isApprover) {
            const needAdminEdit = chosenList.filter((m) => {
              const ex = findMemberRecord(m);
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
                dateKey: confirmDateKey,
                displayDate: confirmDisplayDate,
                monthKey: confirmMonthKey,
                entryTime: isEntry ? finalTime : (findMemberRecord(needAdminEdit[0])?.entryTime || ''),
                exitTime: isEntry ? '' : finalTime,
                holiday: !!state.attHoliday,
                manualTime: isManualTime,
                latitude: coords.latitude,
                longitude: coords.longitude,
                note: noteToSave,
                requesterRole: myRole,
                knownWorkerProfiles: state.workerProfiles,
              });
              showToast(`Solicitud de edición enviada a Administrativo${offlineNote}`);
            }
            const restAfterEdit = chosenList.filter((m) => !needAdminEdit.some((x) => x.email === m.email));
            if (restAfterEdit.length === 0) {
              close();
              setState({});
              return;
            }
            const pendingOnlyMembers = !isEntry
              ? restAfterEdit.filter((m) => {
                  const ex = findMemberRecord(m);
                  return (!ex || !String(ex.entryTime || '').trim()) && !!findMemberPendingEntryRequest(m);
                })
              : [];
            if (pendingOnlyMembers.length > 0) {
              for (const m of pendingOnlyMembers) {
                const pendingReq = findMemberPendingEntryRequest(m);
                if (!pendingReq) continue;
                await attachExitToPendingApprovalRequest({
                  project,
                  request: pendingReq,
                  exitTime: finalTime,
                  holiday: !!state.attHoliday,
                  manualTime: isManualTime,
                  latitude: coords.latitude,
                  longitude: coords.longitude,
                  note: noteToSave,
                });
              }
            }
            const rest = restAfterEdit.filter((m) => !pendingOnlyMembers.some((p) => p.email === m.email));
            if (rest.length === 0) {
              close();
              showToast(`Salida (${finalTime}) guardada junto a tu ingreso pendiente${offlineNote}`);
              setState({});
              return;
            }
            if (isManualTime && !isSupervisor) {
              await submitAttendanceApprovalRequests({
                project,
                requestType: 'MANUAL_ENTRY',
                members: rest,
                workType,
                customActivityId,
                codeCatalog,
                modality,
                dateKey: confirmDateKey,
                displayDate: confirmDisplayDate,
                monthKey: confirmMonthKey,
                entryTime: isEntry ? finalTime : '',
                exitTime: isEntry ? '' : finalTime,
                holiday: !!state.attHoliday,
                manualTime: true,
                latitude: coords.latitude,
                longitude: coords.longitude,
                note: noteToSave,
                requesterRole: myRole,
                knownWorkerProfiles: state.workerProfiles,
              });
              close();
              showToast(`Solicitud de hora manual enviada a Supervisor o Administrativo${offlineNote}`);
              return;
            }
            if (!isSupervisor && (isEntry || rest.some((m) => !findMemberRecord(m)?.entryTime))) {
              await submitAttendanceApprovalRequests({
                project,
                requestType: 'ENTRY',
                members: rest,
                workType,
                customActivityId,
                codeCatalog,
                modality,
                dateKey: confirmDateKey,
                displayDate: confirmDisplayDate,
                monthKey: confirmMonthKey,
                entryTime: isEntry ? finalTime : '',
                exitTime: isEntry ? '' : finalTime,
                holiday: !!state.attHoliday,
                manualTime: isManualTime,
                latitude: coords.latitude,
                longitude: coords.longitude,
                note: noteToSave,
                requesterRole: myRole,
                knownWorkerProfiles: state.workerProfiles,
              });
              close();
              showToast(`Solicitud enviada para autorización de Supervisor o Administrativo${offlineNote}`);
              return;
            }
          }

          if (isEntry) {
            await upsertAttendanceBatch({
              project,
              members: chosenList,
              dateKey: confirmDateKey,
              displayDate: confirmDisplayDate,
              monthKey: confirmMonthKey,
              entryTime: finalTime,
              exitTime: null,
              workType,
              customActivityId,
              codeCatalog,
              modality,
              latitude: coords.latitude,
              longitude: coords.longitude,
              holiday: !!state.attHoliday,
              manualTime: isManualTime,
              note: noteToSave || null,
              existingRecordsForDate: existingForDate,
              knownWorkerProfiles: state.workerProfiles,
            });
          } else {
            const directWithExisting = chosenList.filter((m) => !!String(findMemberRecord(m)?.entryTime || '').trim());
            const directFromPending = chosenList.filter(
              (m) => !String(findMemberRecord(m)?.entryTime || '').trim() && !!findMemberPendingEntryRequest(m)
            );
            if (directWithExisting.length > 0) {
              await upsertAttendanceBatch({
                project,
                members: directWithExisting,
                dateKey: confirmDateKey,
                displayDate: confirmDisplayDate,
                monthKey: confirmMonthKey,
                entryTime: null,
                exitTime: finalTime,
                workType,
                customActivityId,
                codeCatalog,
                modality,
                latitude: coords.latitude,
                longitude: coords.longitude,
                holiday: !!state.attHoliday,
                manualTime: isManualTime,
                note: noteToSave || null,
                existingRecordsForDate: existingForDate,
                knownWorkerProfiles: state.workerProfiles,
              });
            }
            for (const m of directFromPending) {
              const pendingReq = findMemberPendingEntryRequest(m);
              await upsertAttendanceBatch({
                project,
                members: [m],
                dateKey: confirmDateKey,
                displayDate: confirmDisplayDate,
                monthKey: confirmMonthKey,
                entryTime: pendingReq?.entryTime || null,
                exitTime: finalTime,
                lunchTime: pendingReq?.lunchTime || null,
                workType,
                customActivityId,
                codeCatalog,
                modality,
                latitude: coords.latitude,
                longitude: coords.longitude,
                holiday: !!state.attHoliday,
                manualTime: isManualTime,
                note: noteToSave || null,
                existingRecordsForDate: existingForDate,
                knownWorkerProfiles: state.workerProfiles,
              });
            }
          }
          close();
          showToast(`${isEntry ? `Ingreso marcado (${finalTime})` : `Salida marcada (${finalTime})`}${offlineNote}`);
        } catch (err) {
          isSubmitting = false;
          confirmBtn.disabled = false;
          confirmBtn.textContent = 'Confirmar';
          showToast(err.message);
        }
      };

      cancelBtn.onclick = close;
      confirmBtn.onclick = async () => {
        const chosenList = getChosenMembers();
        const missing = getMembersWithoutEntry();
        if (chosenList.length === 0 || missing.length > 0 || isSubmitting) return;
        if (gpsState.coords) {
          await submitConfirmedAttendance(gpsState.coords);
          return;
        }
        isSubmitting = true;
        confirmBtn.disabled = true;
        confirmBtn.textContent = 'Confirmando…';
        gpsCancelRef.cancel?.();
        const gpsRes = await requestLiveGpsFix({ forceFresh: gpsState.denied, cancelRef: gpsCancelRef });
        if (gpsRes.ok && gpsRes.coords) {
          gpsState.coords = gpsRes.coords;
          gpsState.denied = false;
          gpsState.error = '';
          isSubmitting = false;
          await submitConfirmedAttendance(gpsRes.coords);
          return;
        }
        gpsState.denied = !!gpsRes.denied;
        gpsState.error = gpsRes.error || '';
        isSubmitting = false;
        confirmBtn.textContent = 'Confirmar';
        syncDynamicSections();
        showLocationRequiredLastResortModal({
          errorMessage: gpsState.error,
          onLocationAcquired: (coords) => {
            gpsState.coords = coords;
            gpsState.denied = false;
            submitConfirmedAttendance(coords);
          },
        });
      };

      renderCrewChips();
      syncDynamicSections();
      if (!gpsState.coords) {
        canAutoWarmGpsOnModalOpen().then((allowWarm) => {
          if (allowWarm && !isModalClosed && !gpsState.coords) {
            triggerGpsCapture(false);
          }
        });
      }
    }
  );
}

function openTodayLunchModal({
  project,
  selectedCrewMembers,
  workType,
  customActivityId,
  modality,
  codeCatalog,
  allRecords,
  isSoloRestricted,
  state,
}) {
  const now = new Date();
  const dateKey = currentTodayDateKey(now);
  const displayDate = formatDisplayDate(dateKey);
  const monthKey = dateKey.slice(0, 7);
  const existingForDate = allRecords.filter((r) => r.projectId === project.id && r.dateKey === dateKey);
  const existingLunch =
    existingForDate.find((r) => (r.workType || 'PROYECTO') === workType && !!String(r.lunchTime || '').trim())?.lunchTime || '';
  const defaultLunch = existingLunch || '13:00';
  const offlineNote =
    typeof navigator !== 'undefined' && navigator.onLine === false
      ? ' · Sin conexión: guardado en Pendiente de carga'
      : '';

  const soloLunchLocked = !!isSoloRestricted || !allowsCrewSelectionForWorkType(workType);
  const saveLunch = async (lunchVal, close) => {
    if (!soloLunchLocked && (!selectedCrewMembers || selectedCrewMembers.length === 0)) {
      showToast('Selecciona o añade un integrante con ficha y código.');
      return;
    }
    try {
      await upsertAttendanceBatch({
        project,
        members: selectedCrewMembers,
        dateKey,
        displayDate,
        monthKey,
        entryTime: null,
        exitTime: null,
        lunchTime: lunchVal,
        workType,
        customActivityId,
        codeCatalog,
        modality,
        existingRecordsForDate: existingForDate,
        knownWorkerProfiles: state.workerProfiles,
      });
      close();
      showToast(lunchVal ? `Almuerzo registrado (${formatLunchWindow(lunchVal)})${offlineNote}` : `Almuerzo quitado${offlineNote}`);
    } catch (err) {
      showToast(err.message);
    }
  };

  openModal(
    'Hora de almuerzo',
    `<div class="list-stack">
      <div class="muted" style="font-size:13px;">
        ${
          soloLunchLocked
            ? 'Registra la hora de colación en tu marcación de hoy (informativa; no resta horas del día).'
            : `Registra la hora de colación para la cuadrilla (${selectedCrewMembers.length} ${selectedCrewMembers.length === 1 ? 'integrante' : 'integrantes'}) · solo informativa, no resta horas del día.`
        }
      </div>
      ${
        existingLunch
          ? `<div style="font-size:12.5px;font-weight:700;color:var(--primary);">Registrado hoy: ${esc(formatLunchWindow(existingLunch))}</div>`
          : ''
      }
      <button type="button" class="btn btn-primary btn-block" id="tl-default-btn">
        ☕ Registrar almuerzo (${esc(formatLunchWindow(defaultLunch))})
      </button>
      <div class="card-subtle">
        <div class="field" style="margin-bottom:8px;">
          <label>Elegir otra hora de inicio</label>
          <input class="input" type="time" id="tl-custom-time" value="${esc(defaultLunch)}" />
        </div>
        <button type="button" class="btn btn-secondary btn-block" id="tl-custom-btn">Guardar hora seleccionada</button>
      </div>
      ${
        existingLunch
          ? `<button type="button" class="btn btn-danger btn-block" id="tl-clear-btn">Quitar almuerzo de hoy</button>`
          : ''
      }
    </div>`,
    (body, close) => {
      body.querySelector('#tl-default-btn').onclick = () => saveLunch(defaultLunch, close);
      body.querySelector('#tl-custom-btn').onclick = () => {
        const val = String(body.querySelector('#tl-custom-time')?.value || '').trim();
        if (!val) return showToast('Selecciona una hora');
        saveLunch(val, close);
      };
      body.querySelector('#tl-clear-btn')?.addEventListener('click', () => saveLunch('', close));
    }
  );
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
  const soloLocked = !!isSoloRestricted || !allowsCrewSelectionForWorkType(workType);
  const chosen = new Set(soloLocked ? [state.userEmail] : initialMembers.map((m) => m.email));
  let isHoliday = false;
  let isSubmitting = false;
  const cachedGps = getCachedGpsCoordinates();
  const gpsState = {
    coords: cachedGps,
    locating: false,
    error: '',
  };
  const gpsCancelRef = { cancel: null };
  let isModalClosed = false;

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
          .filter((w) => hasValidAttendanceFicha(w) && !memberMap.has(normalizeEmail(w.email)))
          .sort((a, b) => (a.displayName || a.email).localeCompare(b.displayName || b.email));
        if (available.length === 0) {
          showToast('No hay más fichas válidas con correo y código asignado.');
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
        !soloLocked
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
      <button type="submit" class="btn btn-primary btn-block" id="pd-submit-btn">${isApprover ? 'Confirmar' : 'Enviar solicitud'}</button>
    </form>`,
    (body, close, registerOnClose) => {
      if (!soloLocked) {
        renderMemberChips(body.querySelector('#pd-members'));
      }
      const submitBtn = body.querySelector('#pd-submit-btn');
      const defaultSubmitLabel = isApprover ? 'Confirmar' : 'Enviar solicitud';
      const holidayBtn = body.querySelector('#pd-holiday-btn');
      const syncSubmitAndLocation = () => {
        if (submitBtn) {
          submitBtn.disabled = isSubmitting;
          if (!isSubmitting) submitBtn.textContent = defaultSubmitLabel;
        }
      };
      const triggerPdGps = (forceFresh = false) => {
        gpsCancelRef.cancel?.();
        gpsState.locating = true;
        requestLiveGpsFix({
          forceFresh,
          cancelRef: gpsCancelRef,
          onStatus: (st) => {
            if (isModalClosed) return;
            gpsState.coords = st.coords || null;
            gpsState.locating = st.status === 'locating';
            gpsState.denied = !!st.denied;
            gpsState.error = st.error || '';
          },
        });
      };
      registerOnClose?.(() => {
        isModalClosed = true;
        gpsCancelRef.cancel?.();
        closeOverlayAlert();
      });

      const syncHolidayBtn = () => {
        if (!holidayBtn) return;
        holidayBtn.className = `btn ${isHoliday ? 'btn-primary' : 'btn-secondary'} btn-block`;
        holidayBtn.textContent = isHoliday ? '✓ Feriado marcado (100%)' : 'Marcar como feriado (100%)';
      };
      syncHolidayBtn();
      syncSubmitAndLocation();
      if (!gpsState.coords) {
        canAutoWarmGpsOnModalOpen().then((allowWarm) => {
          if (allowWarm && !isModalClosed && !gpsState.coords) {
            triggerPdGps(false);
          }
        });
      }

      if (holidayBtn) {
        holidayBtn.onclick = () => {
          isHoliday = !isHoliday;
          syncHolidayBtn();
        };
      }
      const submitPastAttendance = async (coords) => {
        const dk = body.querySelector('#pd-date').value;
        if (!dk) return showToast('Selecciona la fecha');
        const entryVal = workType === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#pd-entry')?.value);
        const exitVal = workType === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#pd-exit')?.value);
        if (workType !== 'CASA' && exitVal && !entryVal) {
          return showToast('Debes ingresar hora de entrada antes de registrar la salida.');
        }
        const membersList = [...chosen].map((em) => memberMap.get(em) || { email: em, displayName: em.split('@')[0] });
        if (!soloLocked && membersList.length === 0) {
          return showToast('Selecciona al menos un integrante con ficha y código.');
        }
        isSubmitting = true;
        if (submitBtn) {
          submitBtn.disabled = true;
          submitBtn.textContent = 'Guardando…';
        }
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
              latitude: coords.latitude,
              longitude: coords.longitude,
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
              latitude: coords.latitude,
              longitude: coords.longitude,
              manualTime: false,
              requesterRole: myRole,
              knownWorkerProfiles: state.workerProfiles,
            });
            showToast('Solicitud de fecha anterior enviada');
          }
          close();
        } catch (err) {
          isSubmitting = false;
          syncSubmitAndLocation();
          showToast(err.message);
        }
      };

      body.querySelector('#past-form').onsubmit = async (ev) => {
        ev.preventDefault();
        if (isSubmitting) return;
        const dk = body.querySelector('#pd-date').value;
        if (!dk) return showToast('Selecciona la fecha');
        const entryVal = workType === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#pd-entry')?.value);
        const exitVal = workType === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#pd-exit')?.value);
        if (workType !== 'CASA' && exitVal && !entryVal) {
          return showToast('Debes ingresar hora de entrada antes de registrar la salida.');
        }
        if (!soloLocked && chosen.size === 0) {
          return showToast('Selecciona al menos un integrante con ficha y código.');
        }
        if (gpsState.coords) {
          await submitPastAttendance(gpsState.coords);
          return;
        }
        isSubmitting = true;
        if (submitBtn) {
          submitBtn.disabled = true;
          submitBtn.textContent = 'Confirmando…';
        }
        gpsCancelRef.cancel?.();
        const gpsRes = await requestLiveGpsFix({ forceFresh: !!gpsState.denied, cancelRef: gpsCancelRef });
        if (gpsRes.ok && gpsRes.coords) {
          gpsState.coords = gpsRes.coords;
          gpsState.denied = false;
          gpsState.error = '';
          isSubmitting = false;
          await submitPastAttendance(gpsRes.coords);
          return;
        }
        gpsState.denied = !!gpsRes.denied;
        gpsState.error = gpsRes.error || '';
        isSubmitting = false;
        syncSubmitAndLocation();
        showLocationRequiredLastResortModal({
          errorMessage: gpsState.error,
          onLocationAcquired: (coords) => {
            gpsState.coords = coords;
            gpsState.denied = false;
            submitPastAttendance(coords);
          },
        });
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
        const entryVal = wt === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#ea-entry').value);
        const lunchVal = wt === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#ea-lunch').value);
        const exitVal = wt === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#ea-exit').value);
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
              lunchTime: lunchVal,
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
              entryTime: entryVal,
              lunchTime: lunchVal,
              exitTime: exitVal,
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
        <strong>Total semanal base: ${esc(formatDurationMinutes(initSummary.weeklyNet))}</strong> (la hora de colación se registra en Excel pero no resta horas del día).
      </div>
      <div class="field"><label>Tope semanal (h) si no aplica horario diario</label><input class="input" type="number" id="sc-wk" value="${initPol.weeklyStandardHours || 45}" min="1" max="80" /></div>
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
          infoBox.innerHTML = `<strong>Total semanal base: ${esc(formatDurationMinutes(s.weeklyNet))}</strong> (la hora de colación se registra en Excel pero no resta horas del día).`;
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
          wkInput.value = p.weeklyStandardHours || 45;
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
