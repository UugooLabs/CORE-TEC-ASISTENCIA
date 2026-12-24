import {
  ADMIN_TIERS,
  APPROVAL_RESOLUTION_STATUS,
  APPROVAL_TYPES,
  STANDALONE_BODEGA_PROJECT_ID,
  STANDALONE_OFICINA_PROJECT_ID,
  TODAY_FIXED_WORK_TYPES,
  WORK_TYPES,
  adminTierForEmail,
  allowsCrewSelectionForWorkType,
  applyGlobalMarkingFieldSetting,
  approvalNotificationKey,
  buildGeneralAttendanceDayOverview,
  buildGeneralCalendarMonthMap,
  clampModalityForWorkType,
  codeForWorkType,
  computeUserMonthlyProfileStats,
  createStandaloneAttendanceProject,
  currentTimeHhMm,
  currentTodayDateKey,
  defaultAttendanceMarkingSettings,
  defaultOvertimePolicy,
  disableMarkingSettingsForAll,
  effectiveIsApproverAdmin,
  effectiveRoleForProject,
  filterMyAndMarkedAttendanceRecords,
  formatDisplayDate,
  formatLunchWindow,
  formatRecordLocationSummary,
  groupAttendanceRecordsForHistory,
  hasValidAttendanceFicha,
  isAttendanceEligibleIdentity,
  isAttendanceLateOver10Min,
  isOfficialBodegueroMember,
  isProjectAttendanceExempt,
  isStandaloneAttendanceProjectId,
  isWorkTypeEnabledBySettings,
  labelForWorkType,
  normalizeAttendanceMarkingSettings,
  normalizeCodeCatalog,
  normalizeEmail,
  normalizePolicy,
  normalizeTimeHhMm,
  normalizeUserCode,
  parseTimeToMinutes,
  pastSelectableTypesFor,
  pendingApprovalQueueKeySet,
  pillLabelForWorkType,
  predefinedProjectCrewMembers,
  recordBelongsToUser,
  resolveAssignedProjectForAttendanceMember,
  resolveMarkingSettingsForUser,
  resolveProfileDisplayName,
  resolveWorkerProfileForIdentity,
  scheduledStartMinutesForDate,
  selectableWorkTypesFor,
} from './models.js';
import {
  approveAttendanceRequest,
  attachExitToPendingApprovalRequest,
  deleteAttendanceRecord,
  enqueuePendingApprovalAction,
  isTransientOfflineError,
  rejectAttendanceRequest,
  seedBitacoraOnClassicEntry,
  submitAttendanceApprovalRequests,
  updateProjectOvertimePolicy,
  updateWorkspaceAttendanceSettings,
  updateWorkspaceSchedulePolicy,
  upsertAttendanceBatch,
} from './repository.js';
import {
  closeOverlayAlert,
  esc,
  getCachedGpsCoordinates,
  openModal,
  openOverlayAlert,
  renderAvatar,
  requestLiveGpsFix,
  showToast,
} from './ui-helpers.js';
import { isIosSafari, isIosStandalone } from './firebase-config.js';
import {
  launchRegisterHoursFromCalendar,
  openWorkerFichaDetailModal,
  renderProfileCalendarBlockHtml,
  renderTimePillsHtml,
} from './views-profiles.js';
import { downloadExcelWorkbook } from './xlsx-exporter.js';
import {
  bindBitacoraEvents,
  renderBitacoraAdvancedView,
} from './views-bitacora.js';
import {
  bindPlatinumGpsMapEvents,
  renderPlatinumGpsMapView,
} from './views-attendance-map.js';

const MONTHS_ES = [
  'Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio',
  'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre',
];

const WEEKDAYS_ES = [
  'Domingo', 'Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado',
];

function formatTodayHeadlineEs(dateKey) {
  const [yStr, mStr, dStr] = String(dateKey || currentTodayDateKey()).split('-');
  const y = Number(yStr);
  const m = Number(mStr);
  const d = Number(dStr);
  if (!y || !m || !d) return `Hoy: ${formatDisplayDate(dateKey)}`;
  const dt = new Date(y, m - 1, d);
  const wd = WEEKDAYS_ES[dt.getDay()] || '';
  const mo = (MONTHS_ES[m - 1] || '').toLowerCase();
  return `Hoy: ${wd} ${d} de ${mo}`;
}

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

function showLocationRequiredLastResortModal({
  errorMessage,
  onLocationAcquired,
  onProceedWithoutLocation = null,
}) {
  openOverlayAlert({
    title: 'Activa la ubicación',
    message: errorMessage || 'No se pudo obtener la ubicación GPS. Puedes reintentar o marcar sin ubicación.',
    confirmLabel: 'Activar / Reintentar',
    secondaryConfirmLabel: onProceedWithoutLocation ? 'Marcar sin ubicación' : '',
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
    onSecondaryConfirm: onProceedWithoutLocation
      ? ({ closeAlert }) => {
          closeAlert();
          onProceedWithoutLocation();
        }
      : null,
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
  if (!pol.useDailySchedule) return 'Horario configurado';
  const satSuffix = pol.satWindow ? ` · S ${pol.satWindow}` : '';
  const sunSuffix = pol.sunWindow ? ` · D ${pol.sunWindow}` : '';
  return `L-J ${pol.monWindow || '08:00-18:00'} · V ${pol.friWindow || '08:00-13:00'}${satSuffix}${sunSuffix}`;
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
    adminEmails: prioritizedAdmins.slice(0, 100),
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

  const isAdminPlatinumOrGold = !!state.capabilities?.isNonCorporateAdmin;
  const markingSettings = normalizeAttendanceMarkingSettings(state.workspaceAttendanceSettings);
  const allowedWorkTypes = selectableWorkTypesFor(
    isCorporateSolo,
    isBodegueroSolo,
    !!selectedProject,
    markingSettings,
    state.userEmail,
    isAdminPlatinumOrGold
  );
  const visibleTodayFixedTypes = isSoloRestricted
    ? allowedWorkTypes
    : allowedWorkTypes.filter((wt) => wt !== 'PROYECTO');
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

  const matchesProjectScopeRecord = (rec) => {
    const recWt = String(rec?.workType || 'PROYECTO').toUpperCase();
    if (recWt === workType) {
      return workType !== 'CUSTOM' || rec.customActivityId === selectedCustomId;
    }
    return (
      !isSoloRestricted &&
      workType === 'PROYECTO' &&
      recWt === 'BODEGA' &&
      isOfficialBodegueroMember(clockProject, rec?.userEmail || rec?.targetUserEmail || rec?.requesterEmail, state.workerProfiles)
    );
  };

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

  const queuedApprovalKeys = pendingApprovalQueueKeySet();
  const offlineQueuedCount = queuedApprovalKeys.size;
  const actionablePendingApprovals = !state.capabilities?.canApproveSupervisorInbox
    ? []
    : allApprovals
        .filter(
          (r) =>
            r.status === 'PENDING' &&
            !queuedApprovalKeys.has(`${r.projectId}_${r.id}`) &&
            (isStandaloneAttendanceProjectId(r.projectId) ||
              activeProjects.some(
                (p) =>
                  p.id === r.projectId &&
                  effectiveIsApproverAdmin(p, state.capabilities, state.userEmail, state.userUid)
              ))
        )
        .sort((a, b) => Number(b.requestedAtMillis || 0) - Number(a.requestedAtMillis || 0));

  const pendingUploadCount =
    allRecords.filter((r) => r._hasPendingWrites).length +
    myPendingApprovals.filter((r) => r._hasPendingWrites).length;

  const todayRecordsForScope = clockProject
    ? allRecords.filter(
        (r) =>
          r.projectId === clockProject.id &&
          r.dateKey === todayKey &&
          matchesProjectScopeRecord(r)
      )
    : [];
  const pendingEntriesToday = clockProject
    ? myPendingApprovals.filter(
        (r) =>
          r.projectId === clockProject.id &&
          r.dateKey === todayKey &&
          (r.requestType === 'ENTRY' || r.requestType === 'MANUAL_ENTRY') &&
          matchesProjectScopeRecord(r) &&
          !!String(r.entryTime || '').trim()
      )
    : [];
  const pendingExitsToday = clockProject
    ? myPendingApprovals.filter(
        (r) =>
          r.projectId === clockProject.id &&
          r.dateKey === todayKey &&
          matchesProjectScopeRecord(r) &&
          !!String(r.exitTime || '').trim()
      )
    : [];
  const markedEntries = todayRecordsForScope.filter((r) => !!String(r.entryTime || '').trim());
  const markedLunches = todayRecordsForScope.filter((r) => !!String(r.lunchTime || '').trim());
  const markedExits = todayRecordsForScope.filter((r) => !!String(r.exitTime || '').trim());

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
    : !!state.capabilities?.canApproveAllAttendanceRequests;

  const hasEntryMarkedOrPending = markedEntries.length > 0 || pendingEntriesToday.length > 0;
  const hasExitMarkedOrPending = markedExits.length > 0 || pendingExitsToday.length > 0;
  const hasPendingApprovalToday = pendingEntriesToday.length > 0 || pendingExitsToday.length > 0;
  const dayStatusPill = (() => {
    if (markedEntries.length > 0 && markedExits.length > 0) {
      return { cls: 'is-complete', text: 'Aprobado · Jornada completa' };
    }
    if (hasPendingApprovalToday) {
      return { cls: 'is-pending', text: 'Pendiente de aprobación' };
    }
    if (markedEntries.length > 0 && markedExits.length === 0) {
      return { cls: 'is-entry-only', text: 'Ingreso aprobado · Falta salida' };
    }
    if (markedExits.length > 0 && markedEntries.length === 0) {
      return { cls: 'is-entry-only', text: 'Salida aprobada · Sin ingreso' };
    }
    return isApprover
      ? { cls: 'is-direct', text: 'Aprobación directa activa' }
      : { cls: 'is-request', text: 'Requiere aprobación' };
  })();

  const myOwnWorkedRecs = allRecords.filter(
    (r) =>
      r.monthKey === monthKey &&
      r.workType !== 'CASA' &&
      (!!r.entryTime || !!r.exitTime) &&
      recordBelongsToUser(r, state.userUid, state.userEmail, '', state.workerProfiles)
  );
  const myOwnWorkedDays = new Set(myOwnWorkedRecs.map((r) => r.dateKey)).size;

  const myAndMarkedRecs = filterMyAndMarkedAttendanceRecords(
    allRecords,
    monthKey,
    state.userEmail,
    state.userUid,
    state.workerProfiles
  );
  const groupedHistory = groupAttendanceRecordsForHistory(myAndMarkedRecs);
  const expandedGroupRecords = state.attExpandedGroupRecords || {};

  const exportMonthsCount = new Set(
    allRecords
      .filter((r) => r.monthKey && (!!r.entryTime || !!r.exitTime || r.workType === 'CASA'))
      .map((r) => r.monthKey)
  ).size;

  const selectedPolicy = selectedProject
    ? policyByProject[selectedProject.id] || defaultOvertimePolicy()
    : defaultOvertimePolicy();

  const recordsCollapsed = !!state.attRecordsCollapsed;

  const lunchBtnLabel =
    markedLunches.length > 0
      ? `Almuerzo: ${markedLunches[markedLunches.length - 1].lunchTime}`
      : 'Hora de almuerzo';

  const todaySummaryNames = todayRecordsForScope
    .slice(0, 4)
    .map((r) => resolveProfileDisplayName(r.userEmail, r.userName, state.workerProfiles, activeProjects));
  const todayExtraCount = Math.max(0, todayRecordsForScope.length - 4);

  const todayHeadlineEs = formatTodayHeadlineEs(todayKey);

  const selfStats = !isAdminPlatinumOrGold
    ? computeUserMonthlyProfileStats({
        allRecords,
        monthKey,
        targetUserEmail: state.userEmail,
        targetDisplayName: state.userDisplayName || state.userEmail.split('@')[0],
        defaultPolicy: defaultOvertimePolicy(),
        policyByProject,
        projects: activeProjects,
        workerProfiles: state.workerProfiles,
        asOfDateKey: todayKey,
      })
    : null;

  const canAccessAdvancedMode = !!state.capabilities?.isPlatinumEffective;
  const isAdvancedMode = canAccessAdvancedMode && !!state.attAdvancedMode;

  if (canAccessAdvancedMode && state.attMapOpen) {
    return renderPlatinumGpsMapView(state, activeProjects, allRecords);
  }

  const advancedToggleBtn = canAccessAdvancedMode
    ? `<button type="button" class="btn ${isAdvancedMode ? 'btn-primary' : 'btn-tonal'} btn-sm att-advanced-toggle-btn" data-action="toggle-att-advanced-mode">
        ${isAdvancedMode ? '← Modo Clásico' : '✨ Modo Avanzado'}
      </button>`
    : '';

  const todayClockHtml = !clockProject
    ? `<div class="card" style="text-align:center;padding:24px 16px;">
        <div style="font-weight:800;font-size:15px;">Sin proyectos asignados.</div>
      </div>`
    : `<div class="card" id="today-clock-card">
        ${
          (!isSoloRestricted && workType === 'PROYECTO' && isProjectAttendanceExempt(clockProject, state.userEmail)) ||
          pendingUploadCount > 0
            ? `<div class="chips-row" style="margin-bottom:10px;">
                ${
                  !isSoloRestricted && workType === 'PROYECTO' && isProjectAttendanceExempt(clockProject, state.userEmail)
                    ? `<span class="att-solo-gestion-pill">ⓘ Solo Gestión</span>`
                    : ''
                }
                ${
                  pendingUploadCount > 0
                    ? `<span class="badge badge-standby" id="pending-upload-sync-badge">↻ ${pendingUploadCount} por subir · Auto-sync</span>`
                    : ''
                }
              </div>`
            : ''
        }

        <div class="row-between" style="gap:8px;flex-wrap:wrap;margin-bottom:8px;">
          <div class="att-today-headline" style="margin-bottom:0;">${esc(todayHeadlineEs)}</div>
          <span class="att-day-status-pill ${dayStatusPill.cls}">${esc(dayStatusPill.text)}</span>
        </div>

        <div class="chips-scroll att-dest-scroll" style="margin-bottom:12px;">
          ${
            !isSoloRestricted
              ? activeProjects
                  .map(
                    (p) => `<button class="chip ${selectedProject?.id === p.id && workType === 'PROYECTO' ? 'selected' : ''}" data-action="select-att-project" data-id="${esc(p.id)}">
                      ${p.code ? `${esc(p.code)} · ` : ''}${esc(p.name)}
                    </button>`
                  )
                  .join('')
              : ''
          }
          ${visibleTodayFixedTypes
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
            ? `<div class="att-modality-stack" style="margin-bottom:12px;">
                <div class="att-modality-label">Modalidad:</div>
                <div class="att-modality-track">
                  <button type="button" class="att-modality-seg ${modality === 'NORMAL' ? 'selected' : ''}" data-action="select-att-modality" data-mod="NORMAL"><svg class="att-inline-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><polygon points="13 2 3 14 12 14 11 22 21 10 12 10 13 2"/></svg> Normal</button>
                  <button type="button" class="att-modality-seg ${modality === 'STANDBY' ? 'selected is-standby' : ''}" data-action="select-att-modality" data-mod="STANDBY"><svg class="att-inline-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2 17v-6a2 2 0 0 1 2-2h16a2 2 0 0 1 2 2v6"/><path d="M2 15h20"/><path d="M6 9V6a1 1 0 0 1 1-1h4a1 1 0 0 1 1 1v3"/></svg> Standby</button>
                </div>
              </div>`
            : ''
        }

        <div class="att-clock-grid" style="margin-bottom:10px;">
          <button class="clock-tile is-primary-entry ${markedEntries.length > 0 || pendingEntriesToday.length > 0 ? 'is-marked-entry' : ''}" data-action="mark-entry">
            <span class="clock-tile-icon" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round"><path d="M15 3h4a2 2 0 0 1 2 2v14a2 2 0 0 1-2 2h-4"/><polyline points="10 17 15 12 10 7"/><line x1="15" y1="12" x2="3" y2="12"/></svg></span>
            <div class="clock-tile-title">${esc(workType === 'PROYECTO' ? 'Entrada' : 'Inicio')}</div>
            <div class="clock-tile-sub">${esc(markedEntries.length > 0 || pendingEntriesToday.length > 0 ? entryTimeSub : entryTileLabel)}</div>
          </button>
          <button class="clock-tile ${markedExits.length > 0 || pendingExitsToday.length > 0 ? 'is-marked-exit' : ''}" data-action="mark-exit">
            <span class="clock-tile-icon" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round"><path d="M9 21H5a2 2 0 0 1-2-2V5a2 2 0 0 1 2-2h4"/><polyline points="16 17 21 12 16 7"/><line x1="21" y1="12" x2="9" y2="12"/></svg></span>
            <div class="clock-tile-title">${esc(workType === 'PROYECTO' ? 'Salida' : 'Fin')}</div>
            <div class="clock-tile-sub">${esc(markedExits.length > 0 || pendingExitsToday.length > 0 ? exitTimeSub : exitTileLabel)}</div>
          </button>
        </div>

        <div class="att-clock-grid">
          <button class="att-lunch-btn ${markedLunches.length > 0 ? 'is-active' : ''}" data-action="mark-lunch">
            <svg class="att-inline-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M17 8h1a4 4 0 1 1 0 8h-1"/><path d="M3 8h14v9a4 4 0 0 1-4 4H7a4 4 0 0 1-4-4Z"/><line x1="6" y1="2" x2="6" y2="4"/><line x1="10" y1="2" x2="10" y2="4"/><line x1="14" y1="2" x2="14" y2="4"/></svg>
            <span>${esc(markedLunches.length > 0 ? `Almuerzo · ${markedLunches[markedLunches.length - 1].lunchTime}` : 'Almuerzo (1h)')}</span>
          </button>
          <button class="att-lunch-btn" data-action="open-past-date">
            <svg class="att-inline-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="4" width="18" height="18" rx="2" ry="2"/><line x1="16" y1="2" x2="16" y2="6"/><line x1="8" y1="2" x2="8" y2="6"/><line x1="3" y1="10" x2="21" y2="10"/><line x1="12" y1="14" x2="12" y2="18"/><line x1="10" y1="16" x2="14" y2="16"/></svg>
            <span>Fecha anterior</span>
          </button>
        </div>

        ${
          todayRecordsForScope.length > 0
            ? `<div style="font-size:11.5px;color:var(--primary);font-weight:600;margin-top:8px;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">
                Hoy (${todayRecordsForScope.length}): ${esc(todaySummaryNames.join(', '))}${todayExtraCount > 0 ? ` +${todayExtraCount} más` : ''}
              </div>`
            : ''
        }
      </div>`;

  if (isAdvancedMode) {
    return `
      <div class="list-stack">
        <div class="att-page-header">
          <div class="att-page-title">Asistencia · Avanzado</div>
          ${advancedToggleBtn}
        </div>
        ${renderBitacoraAdvancedView(state, { todayClockHtml })}
      </div>
    `;
  }

  return `
    <div class="list-stack">
      <div class="att-page-header">
        <div class="att-page-title">Asistencia</div>
        ${advancedToggleBtn}
      </div>

      ${
        myRecentConfirmed.length > 0
          ? renderResolutionBanner(myRecentConfirmed[0], myRecentConfirmed.length)
          : ''
      }

      ${todayClockHtml}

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
                    (req) => `<div class="card-subtle row-between" style="align-items:flex-start;">
                      <div style="min-width:0;flex:1;">
                        <div style="font-size:13px;font-weight:700;">${esc(req.displayDate || req.dateKey)} · ${esc(req.targetUserName || req.targetUserEmail)}</div>
                        <div class="muted">${esc(req.projectName)}</div>
                        ${req.entryTime || req.exitTime ? renderTimePillsHtml({ entryTime: req.entryTime, exitTime: req.exitTime }) : ''}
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
        state.capabilities?.canApproveSupervisorInbox
          ? renderInlinePendingApprovalsCard({
              pendingRequests: actionablePendingApprovals,
              todayKey,
              offlineQueuedCount,
              expanded: state.attApprovalsExpanded !== false,
              state,
            })
          : ''
      }

      ${
        canAccessAdvancedMode
          ? `<div class="card att-excel-card">
              <div class="row-between" style="gap:12px;">
                <div style="display:flex;align-items:center;gap:12px;min-width:0;flex:1;">
                  <span class="att-icon-badge" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><polygon points="3 6 9 3 15 6 21 3 21 18 15 21 9 18 3 21"/><line x1="9" y1="3" x2="9" y2="18"/><line x1="15" y1="6" x2="15" y2="21"/></svg></span>
                  <div style="min-width:0;">
                    <div class="section-title" style="line-height:1.25;">Mapa GPS de Marcaciones</div>
                    <div class="section-subtitle">Por proyecto y bodega · Diario / Semanal / Mensual</div>
                  </div>
                </div>
                <button type="button" class="btn btn-primary btn-sm" data-action="open-platinum-gps-map">🗺️ Abrir</button>
              </div>
            </div>`
          : ''
      }

      ${
        isAdminPlatinumOrGold
          ? `<div class="card att-excel-card">
              <div class="row-between" style="gap:12px;">
                <div style="display:flex;align-items:center;gap:12px;min-width:0;flex:1;">
                  <span class="att-icon-badge" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M14.5 2H6a2 2 0 0 0-2 2v16a2 2 0 0 0 2 2h12a2 2 0 0 0 2-2V7.5L14.5 2z"/><polyline points="14 2 14 8 20 8"/><path d="m10 13 4 4"/><path d="m14 13-4 4"/></svg></span>
                  <div class="section-title" style="line-height:1.25;">Reporte Mensual (Excel)</div>
                </div>
                <button class="btn btn-secondary btn-sm att-download-btn" data-action="export-excel"><svg class="att-inline-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4"/><polyline points="7 10 12 15 17 10"/><line x1="12" y1="15" x2="12" y2="3"/></svg> Descargar</button>
              </div>
            </div>
            <div class="att-color-legend" role="region" aria-label="Códigos de colores de asistencia">
              <span class="att-legend-item"><span class="att-legend-dot is-marked"></span>Marcó</span>
              <span class="att-legend-item"><span class="att-legend-dot is-entry-only"></span>Solo ingreso</span>
              <span class="att-legend-item"><span class="att-legend-dot is-unmarked"></span>Sin marcar</span>
            </div>
            ${renderGeneralAttendanceCalendarCard(state, activeProjects, allRecords, allApprovals, codeCatalog)}`
          : ''
      }

      ${
        !isAdminPlatinumOrGold && selfStats
          ? `<div class="card">
              <div class="att-month-bar" style="margin-bottom:10px;">
                <button class="att-month-nav-btn" data-action="prev-att-month" aria-label="Mes anterior">◀</button>
                <div class="att-month-trigger">
                  <div class="att-month-title">${esc(monthTitle)}</div>
                  <div class="att-month-metrics">${myOwnWorkedDays} ${myOwnWorkedDays === 1 ? 'día marcado' : 'días marcados'}</div>
                  <input type="month" class="att-month-native" id="att-month-picker" value="${esc(monthKey)}" aria-label="Seleccionar mes" />
                </div>
                <button class="att-month-nav-btn" data-action="next-att-month" aria-label="Mes siguiente">▶</button>
              </div>
              ${renderProfileCalendarBlockHtml(selfStats, state, activeProjects, {
                calAction: 'select-att-cal-day',
                selectedDateKey: state.attInlineCalSelectedDateKey || '',
                detailId: 'att-cal-day-detail',
                targetEmail: state.userEmail,
              })}
              <div style="display:flex;justify-content:flex-end;margin-top:8px;">
                <button type="button" class="btn btn-tonal btn-sm" data-action="open-my-ficha">Ver mi ficha completa</button>
              </div>
            </div>`
          : `<div class="card">
              <div class="att-month-bar" style="margin-bottom:10px;">
                <button class="att-month-nav-btn" data-action="prev-att-month" aria-label="Mes anterior">◀</button>
                <div class="att-month-trigger">
                  <div class="att-month-title">${esc(monthTitle)}</div>
                  <div class="att-month-metrics">${myOwnWorkedDays} ${myOwnWorkedDays === 1 ? 'día' : 'días'}</div>
                  <input type="month" class="att-month-native" id="att-month-picker" value="${esc(monthKey)}" aria-label="Seleccionar mes" />
                </div>
                <button class="att-month-nav-btn" data-action="next-att-month" aria-label="Mes siguiente">▶</button>
              </div>
              <button class="btn btn-primary btn-block" data-action="open-my-ficha">Ver mi ficha y calendario</button>
            </div>`
      }

      <div class="att-section-toggle" data-action="toggle-records-section">
        <div class="section-title" style="min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap;">Mis registros de ${esc(monthTitle)} (${myAndMarkedRecs.length})</div>
        <span class="muted">${recordsCollapsed ? '▼' : '▲'}</span>
      </div>
      ${
        recordsCollapsed
          ? ''
          : groupedHistory.length === 0
            ? `<div class="card muted" style="text-align:center;padding:16px;">Sin registros en ${esc(monthTitle)}.</div>`
            : `<div class="list-stack">
                ${groupedHistory
                  .map((group) =>
                    group.isGroup
                      ? renderGroupedAttendanceRow(group, state, expandedGroupRecords)
                      : renderAttendanceRow(group.records[0], null, state)
                  )
                  .join('')}
              </div>`
      }

      ${
        isAdminPlatinumOrGold
          ? `<div class="card" style="padding:10px;">
              <button class="att-settings-launch-btn" data-action="open-general-settings">
                <span class="att-icon-badge" aria-hidden="true"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.65 1.65 0 0 0 .33 1.82l.06.06a2 2 0 0 1 0 2.83 2 2 0 0 1-2.83 0l-.06-.06a1.65 1.65 0 0 0-1.82-.33 1.65 1.65 0 0 0-1 1.51V21a2 2 0 0 1-2 2 2 2 0 0 1-2-2v-.09A1.65 1.65 0 0 0 9 19.4a1.65 1.65 0 0 0-1.82.33l-.06.06a2 2 0 0 1-2.83 0 2 2 0 0 1 0-2.83l.06-.06a1.65 1.65 0 0 0 .33-1.82 1.65 1.65 0 0 0-1.51-1H3a2 2 0 0 1-2-2 2 2 0 0 1 2-2h.09A1.65 1.65 0 0 0 4.6 9a1.65 1.65 0 0 0-.33-1.82l-.06-.06a2 2 0 0 1 0-2.83 2 2 0 0 1 2.83 0l.06.06a1.65 1.65 0 0 0 1.82.33H9a1.65 1.65 0 0 0 1-1.51V3a2 2 0 0 1 2-2 2 2 0 0 1 2 2v.09a1.65 1.65 0 0 0 1 1.51 1.65 1.65 0 0 0 1.82-.33l.06-.06a2 2 0 0 1 2.83 0 2 2 0 0 1 0 2.83l-.06.06a1.65 1.65 0 0 0-.33 1.82V9a1.65 1.65 0 0 0 1.51 1H21a2 2 0 0 1 2 2 2 2 0 0 1-2 2h-.09a1.65 1.65 0 0 0-1.51 1z"/></svg></span>
                <span style="min-width:0;flex:1;">
                  <div style="font-weight:700;font-size:13.5px;color:var(--text);">Ajustes generales asistencias</div>
                  <div class="muted" style="font-weight:500;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${esc(selectedProject ? `Marcado · Horario · ${selectedProject.name}` : 'Marcado · Horario')}</div>
                </span>
                <span class="muted" style="font-size:14px;font-weight:800;">›</span>
              </button>
            </div>`
          : ''
      }
    </div>
  `;
}

function renderInlinePendingApprovalsCard({
  pendingRequests = [],
  todayKey = currentTodayDateKey(),
  offlineQueuedCount = 0,
  expanded = true,
  state,
}) {
  const pastDateCount = pendingRequests.filter((r) => r.dateKey && r.dateKey < todayKey).length;
  return `
    <div class="card" id="att-pending-approvals-card" style="${pendingRequests.length > 0 ? 'border-color:var(--primary);' : ''}">
      <button type="button" class="row-between" style="width:100%;background:none;border:none;padding:2px 0;text-align:left;cursor:pointer;color:inherit;" data-action="toggle-att-pending-approvals">
        <div style="display:flex;align-items:center;gap:8px;min-width:0;flex-wrap:wrap;">
          <div class="section-title">Solicitudes por aprobar (${pendingRequests.length})</div>
          ${pastDateCount > 0 ? `<span class="badge badge-amber">${pastDateCount} ant.</span>` : ''}
        </div>
        <span style="font-size:14px;font-weight:800;flex-shrink:0;margin-left:8px;">${expanded ? '▲' : '▼'}</span>
      </button>
      ${
        expanded
          ? `<div style="margin-top:10px;border-top:1px solid var(--outline-variant);padding-top:10px;" class="list-stack">
              ${
                offlineQueuedCount > 0
                  ? `<div class="card-subtle theme-warn-callout">
                      ${offlineQueuedCount} resolución(es) en cola offline · prevalecerá quien apruebe primero con red
                    </div>`
                  : ''
              }
              ${
                pendingRequests.length === 0
                  ? `<div class="muted" style="text-align:center;padding:8px;">Sin solicitudes pendientes por aprobar.</div>`
                  : pendingRequests
                      .map((req) => {
                        const typeMeta = APPROVAL_TYPES[req.requestType] || APPROVAL_TYPES.ENTRY;
                        const isPastDate = !!(req.dateKey && req.dateKey < todayKey);
                        const projLabel = [req.projectCode, req.projectName].filter(Boolean).join(' · ');
                        const targetLabel = req.targetUserName || req.targetUserEmail || '';
                        const requesterLabel = req.requesterName || req.requesterEmail || '';
                        const showRequester =
                          requesterLabel && requesterLabel.toLowerCase() !== targetLabel.toLowerCase();
                        const gps = formatRecordLocationSummary(req);
                        return `
                          <div class="card-subtle">
                            <div class="row-between" style="gap:6px;margin-bottom:4px;flex-wrap:wrap;">
                              <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;">
                                <span class="badge ${typeMeta.requiresAdminOnly ? 'badge-red' : 'badge-green'}">${esc(typeMeta.label)}</span>
                                ${isPastDate ? `<span class="badge badge-amber">Fecha anterior</span>` : ''}
                              </div>
                              <span style="font-size:12px;font-weight:700;">${esc(req.displayDate || req.dateKey)}</span>
                            </div>
                            <div style="font-size:13px;font-weight:700;">${esc(targetLabel)}${projLabel ? ` · ${esc(projLabel)}` : ''}</div>
                            ${showRequester ? `<div class="muted" style="font-size:11.5px;">Enviado por: ${esc(requesterLabel)}</div>` : ''}
                            ${
                              req.workType === 'CASA'
                                ? `<div class="att-time-pills"><span class="att-time-pill">🏠 001 · En casa</span></div>`
                                : renderTimePillsHtml({ entryTime: req.entryTime, exitTime: req.exitTime, lunchTime: req.lunchTime })
                            }
                            ${gps ? `<div class="muted" style="font-size:11.5px;margin-top:3px;">📍 ${esc(gps)}</div>` : ''}
                            <div class="grid-2" style="margin-top:8px;">
                              <button class="btn btn-primary btn-sm" data-action="att-approve-req" data-project="${esc(req.projectId)}" data-req="${esc(req.id)}">Aprobar</button>
                              <button class="btn btn-danger btn-sm" data-action="att-reject-req" data-project="${esc(req.projectId)}" data-req="${esc(req.id)}">Rechazar</button>
                            </div>
                          </div>
                        `;
                      })
                      .join('')
              }
            </div>`
          : ''
      }
    </div>
  `;
}

function renderGeneralAttendanceCalendarCard(state, activeProjects, allRecords, allApprovals, codeCatalog) {
  const todayKey = currentTodayDateKey();
  const genMonthKey = state.attGeneralMonthKey || todayKey.slice(0, 7);
  const genSelectedDateKey = state.attGeneralSelectedDateKey || todayKey;
  const monthMap = buildGeneralCalendarMonthMap({
    monthKey: genMonthKey,
    workerProfiles: state.workerProfiles,
    projects: activeProjects,
    allRecords,
    allApprovalRequests: allApprovals,
    codeCatalog,
  });
  const overview = buildGeneralAttendanceDayOverview({
    dateKey: genSelectedDateKey,
    workerProfiles: state.workerProfiles,
    projects: activeProjects,
    allRecords,
    allApprovalRequests: allApprovals,
    codeCatalog,
  });

  const [yNum, mNum] = genMonthKey.split('-').map(Number);
  const totalDays = new Date(yNum || new Date().getFullYear(), mNum || 1, 0).getDate();
  const firstJsDay = new Date(yNum || new Date().getFullYear(), (mNum || 1) - 1, 1).getDay();
  const firstDowMon = firstJsDay === 0 ? 7 : firstJsDay;
  const cells = [...Array(firstDowMon - 1).fill(null)];
  for (let d = 1; d <= totalDays; d++) {
    const dk = `${yNum}-${String(mNum).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
    const info = monthMap.get(dk) || { dateKey: dk, markingCount: 0, pendingCount: 0, unmarkedCount: 0 };
    cells.push({ day: d, ...info });
  }
  while (cells.length % 7 !== 0) cells.push(null);

  const canRegisterSelected = genSelectedDateKey <= todayKey;

  return `
    <div class="card">
      <div class="row-between" style="gap:8px;margin-bottom:8px;">
        <div style="min-width:0;flex:1;">
          <div class="section-title">Calendario general · ${esc(formatMonthTitleEs(genMonthKey))}</div>
        </div>
        ${
          genSelectedDateKey !== todayKey || genMonthKey !== todayKey.slice(0, 7)
            ? `<button type="button" class="btn btn-tonal btn-sm" data-action="general-cal-today">Hoy</button>`
            : ''
        }
      </div>

      <div class="att-month-bar" style="margin-bottom:8px;">
        <button type="button" class="att-month-nav-btn" data-action="general-cal-prev" aria-label="Mes anterior">◀</button>
        <div class="att-month-title" style="font-size:15px;">${esc(formatMonthTitleEs(genMonthKey))}</div>
        <button type="button" class="att-month-nav-btn" data-action="general-cal-next" aria-label="Mes siguiente">▶</button>
      </div>

      <div class="gen-cal-grid" style="margin-bottom:10px;">
        ${['L', 'M', 'X', 'J', 'V', 'S', 'D'].map((d) => `<div class="cal-head">${d}</div>`).join('')}
        ${cells
          .map((cell) => {
            if (!cell) return `<div class="gen-cal-day" style="opacity:0;pointer-events:none;"></div>`;
            const isToday = cell.dateKey === todayKey;
            const isSel = cell.dateKey === genSelectedDateKey;
            const isFuture = cell.dateKey > todayKey;
            const dots = [];
            if (cell.markingCount > 0) dots.push('<span class="gen-cal-dot is-marked"></span>');
            if (cell.pendingCount > 0) dots.push('<span class="gen-cal-dot is-pending"></span>');
            if (!isFuture && cell.unmarkedCount > 0) dots.push('<span class="gen-cal-dot is-unmarked"></span>');
            return `<button type="button" class="gen-cal-day${isToday ? ' is-today' : ''}${isSel ? ' is-selected' : ''}" data-action="select-general-cal-day" data-cal-date="${esc(cell.dateKey)}">
              <span>${cell.day}</span>
              <span class="gen-cal-dots">${dots.join('')}</span>
            </button>`;
          })
          .join('')}
      </div>

      <div class="row-between" style="gap:8px;margin-bottom:10px;padding-top:8px;border-top:1px solid var(--outline-variant);">
        <div style="font-weight:800;font-size:13.5px;">${esc(overview.displayDate)}${genSelectedDateKey === todayKey ? ' (Hoy)' : ''}</div>
        ${
          canRegisterSelected
            ? `<button type="button" class="btn btn-tonal btn-sm" data-action="general-register-hours" data-cal-date="${esc(genSelectedDateKey)}">Registrar horas</button>`
            : ''
        }
      </div>

      <div style="margin-bottom:10px;">
        <div style="font-size:12.5px;font-weight:800;color:var(--status-ok);margin-bottom:6px;">
          Marcando (${overview.markingMembers.length})
        </div>
        ${
          overview.markingMembers.length === 0
            ? `<div class="muted" style="font-size:12px;">Sin marcaciones</div>`
            : `<div class="gen-cal-avatars">
                ${overview.markingMembers
                  .map((m) => {
                    const isEntryOnly = m.hasRealRecord && m.workType !== 'CASA' && !!m.entryTime && !m.exitTime;
                    const dotClass = (m.hasPendingRequest && !m.hasRealRecord) || isEntryOnly ? 'is-pending' : 'is-marked';
                    return `<button type="button" class="gen-cal-avatar-btn" data-action="select-general-member" data-email="${esc(m.email)}" data-project-id="${esc(m.assignedProjectId || '')}" data-cal-date="${esc(genSelectedDateKey)}" data-has-record="${m.hasRealRecord ? '1' : '0'}" data-work-type="${esc(m.workType || '')}" title="${esc(`${m.displayName} · ${m.statusLabel}`)}">
                      <span class="gen-cal-avatar-wrap">
                        <span class="gen-cal-avatar-img">${renderAvatar(m.photoUrl, m.displayName, false)}</span>
                        <span class="gen-cal-status-dot ${dotClass}"></span>
                      </span>
                      <span class="gen-cal-avatar-name">${esc(m.displayName)}</span>
                      <span class="gen-cal-avatar-sub">${esc(m.statusLabel)}</span>
                    </button>`;
                  })
                  .join('')}
              </div>`
        }
      </div>

      <div>
        <div style="font-size:12.5px;font-weight:800;color:var(--text-muted);margin-bottom:6px;">
          Sin marcar (${overview.unmarkedMembers.length})
        </div>
        ${
          overview.unmarkedMembers.length === 0
            ? `<div class="muted" style="font-size:12px;">Todos marcados</div>`
            : `<div class="gen-cal-avatars">
                ${overview.unmarkedMembers
                  .map(
                    (m) => `<button type="button" class="gen-cal-avatar-btn" data-action="select-general-member" data-email="${esc(m.email)}" data-project-id="${esc(m.assignedProjectId || '')}" data-cal-date="${esc(genSelectedDateKey)}" data-has-record="0" data-work-type="${esc(m.workType || 'PROYECTO')}" title="${esc(m.displayName)}">
                      <span class="gen-cal-avatar-wrap">
                        <span class="gen-cal-avatar-img">${renderAvatar(m.photoUrl, m.displayName, false)}</span>
                        <span class="gen-cal-status-dot is-unmarked"></span>
                      </span>
                      <span class="gen-cal-avatar-name">${esc(m.displayName)}</span>
                      <span class="gen-cal-avatar-sub">${canRegisterSelected ? 'Marcar' : 'Falta'}</span>
                    </button>`
                  )
                  .join('')}
              </div>`
        }
      </div>
    </div>
  `;
}

function renderGroupedAttendanceRow(group, state, expandedGroupRecords = {}) {
  const cat = normalizeCodeCatalog(state.workspaceCodeCatalog);
  const wt = group.workType || 'PROYECTO';
  const mod = clampModalityForWorkType(wt, group.modality);
  const badgeCls =
    wt === 'OFICINA' || wt === 'CUSTOM' ? 'badge-oficina' :
    wt === 'BODEGA' ? 'badge-bodega' :
    wt === 'VIAJE' ? 'badge-viaje' :
    wt === 'CURSO' ? 'badge-curso' :
    wt === 'CONGRESO' ? 'badge-congreso' :
    wt === 'CASA' ? 'badge-casa' :
    mod === 'STANDBY' ? 'badge-standby' : 'badge-green';
  const label = wt === 'PROYECTO'
    ? (mod === 'STANDBY' ? 'Standby' : group.projectName)
    : (wt === 'CUSTOM' && group.projectName ? group.projectName : labelForWorkType(cat, wt, group.customActivityId));
  const anyPendingWrite = group.records.some((r) => r._hasPendingWrites);
  const isExpanded = !!expandedGroupRecords[group.groupKey];

  return `
    <div class="att-record-card ${mod === 'STANDBY' && wt !== 'CASA' ? 'is-standby' : ''}">
      <div class="row-between" style="gap:6px;">
        <div style="display:flex;align-items:center;gap:6px;flex-wrap:wrap;min-width:0;flex:1;">
          <span class="badge ${badgeCls}">${esc(label)}</span>
          <span class="badge badge-viaje">Grupo (${group.records.length})</span>
          ${anyPendingWrite ? `<span class="badge badge-standby">Auto-sync</span>` : ''}
        </div>
        ${wt === 'CASA' ? `<span class="badge badge-casa">Casa</span>` : mod === 'STANDBY' ? `<span class="badge badge-standby">Standby</span>` : ''}
      </div>
      <div style="font-size:12.5px;font-weight:700;margin-top:2px;">${esc(group.displayDate || group.dateKey)}</div>
      ${
        wt === 'CASA'
          ? `<div class="muted" style="font-size:12px;">001 · En casa</div>`
          : renderTimePillsHtml({ entryTime: group.entryTime, exitTime: group.exitTime, lunchTime: group.lunchTime })
      }
      <div class="group-members-pills">
        ${group.records
          .map((rec) => {
            const personName = resolveProfileDisplayName(rec.userEmail, rec.userName, state.workerProfiles, state.projects);
            const isOwn = recordBelongsToUser(rec, state.userUid, state.userEmail, '', state.workerProfiles);
            const isBodOverride = wt === 'PROYECTO' && String(rec.workType || '').toUpperCase() === 'BODEGA';
            return `<span class="badge ${isOwn ? 'badge-green' : ''}" style="${isOwn ? '' : 'background:var(--surface-variant);color:var(--text);'}">${esc(personName)}${isOwn ? ' (Tú)' : ''}${isBodOverride ? ' · Bodega' : ''}</span>`;
          })
          .join('')}
      </div>
      <div style="margin-top:4px;">
        <button type="button" class="btn btn-secondary btn-sm" data-action="toggle-group-record-expand" data-group-key="${esc(group.groupKey)}">
          ${isExpanded ? 'Ocultar integrantes ▲' : `Integrantes (${group.records.length}) ▼`}
        </button>
      </div>
      ${
        isExpanded
          ? `<div class="list-stack" style="margin-top:6px;padding-top:6px;border-top:1px solid var(--outline-variant);">
              ${group.records.map((rec) => renderAttendanceRow(rec, null, state)).join('')}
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
        ${req.resolvedByName ? `<div style="margin-top:2px;">Por: ${esc(req.resolvedByName)}</div>` : ''}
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
  const personName = resolveProfileDisplayName(rec.userEmail, rec.userName, state.workerProfiles, state.projects);
  const loc = formatRecordLocationSummary(rec);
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
        ${wt === 'CASA' ? `<span class="badge badge-casa">Casa</span>` : mod === 'STANDBY' ? `<span class="badge badge-standby">Standby</span>` : ''}
      </div>
      <div style="font-size:12.5px;font-weight:700;margin-top:2px;">${esc(rec.displayDate || rec.dateKey)}</div>
      ${
        wt === 'CASA'
          ? `<div class="muted" style="font-size:12px;">001 · En casa</div>`
          : renderTimePillsHtml({ entryTime: rec.entryTime, exitTime: rec.exitTime, lunchTime: rec.lunchTime })
      }
      ${state.capabilities?.isNonCorporateAdmin && loc ? `<div class="muted" style="font-size:11.5px;">📍 ${esc(loc)}</div>` : ''}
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

  bindBitacoraEvents(root, getState, { setState });

  const initialState = getState();
  if (initialState.capabilities?.isPlatinumEffective && initialState.attMapOpen) {
    const activeProjs = initialState.projects.filter((p) => !p.deleted);
    const allRecs = Object.values(initialState.attendanceByProject || {}).flat();
    bindPlatinumGpsMapEvents(root, getState, setState, activeProjs, allRecs);
  }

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

    if (action === 'open-platinum-gps-map') {
      if (!state.capabilities?.isPlatinumEffective) return;
      const defaultKey =
        state.attMapPlaceKey ||
        (selectedRealProject?.id ? `PROJECT:${selectedRealProject.id}` : 'BODEGA');
      setState({
        attMapOpen: true,
        attMapPlaceKey: defaultKey,
        attMapSelectedPointId: '',
      });
      return;
    }

    if (action === 'toggle-att-advanced-mode') {
      if (!state.capabilities?.isPlatinumEffective) return;
      setState({
        attAdvancedMode: !state.attAdvancedMode,
        attAdvancedInspectedSegmentId: '',
      });
      return;
    }
    if (action === 'ack-banner') {
      ackApprovalKey(btn.dataset.key);
      return;
    }
    if (action === 'toggle-att-pending-approvals') {
      setState({ attApprovalsExpanded: state.attApprovalsExpanded === false });
      return;
    }
    if (action === 'att-approve-req' || action === 'att-reject-req') {
      const allApprovals = Object.values(state.approvalsByProject || {}).flat();
      const req = allApprovals.find((r) => r.id === btn.dataset.req && r.projectId === btn.dataset.project);
      if (!req) return;
      let targetProj = activeProjects.find((p) => p.id === req.projectId);
      if (!targetProj && isStandaloneAttendanceProjectId(req.projectId)) {
        const ctx = resolveStandaloneAdminContext(state, activeProjects);
        targetProj = createStandaloneAttendanceProject({
          isCorporate: req.projectId === STANDALONE_OFICINA_PROJECT_ID,
          ownerId: req.ownerId || state.userUid,
          ownerEmail: req.requesterEmail || state.userEmail,
          adminEmails: [...new Set([...(req.adminEmails || []), ...ctx.adminEmails])].slice(0, 100),
          adminTiers: { ...ctx.adminTiers, ...(req.adminTiers || {}) },
          codeCatalog,
        });
      }
      if (!targetProj) return;
      const runApprove = async () => {
        try {
          if (!state.isOnline) {
            enqueuePendingApprovalAction({
              requestId: req.id,
              projectId: req.projectId,
              projectName: req.projectName,
              action: 'APPROVE',
              actorEmail: state.userEmail,
              actorName: state.userDisplayName,
            });
            setState({});
            showToast('Sin conexión · aprobación en cola offline (prevalece quien apruebe primero con red)');
            return;
          }
          const res = await approveAttendanceRequest(targetProj, req, state.workerProfiles, codeCatalog);
          if (res?.status === APPROVAL_RESOLUTION_STATUS.ALREADY_RESOLVED) {
            showToast(`Ya fue resuelta online por ${res.resolvedByName || res.resolvedByEmail || 'otro administrador'}`);
          } else {
            showToast('Solicitud aprobada');
          }
        } catch (err) {
          if (isTransientOfflineError(err)) {
            enqueuePendingApprovalAction({
              requestId: req.id,
              projectId: req.projectId,
              projectName: req.projectName,
              action: 'APPROVE',
              actorEmail: state.userEmail,
              actorName: state.userDisplayName,
            });
            setState({});
            showToast('Sin conexión · aprobación en cola offline (prevalece quien apruebe primero con red)');
          } else {
            showToast(err?.message || 'No se pudo aprobar la solicitud');
          }
        }
      };
      if (action === 'att-approve-req') {
        await runApprove();
        return;
      }
      openModal(
        'Rechazar solicitud',
        `<form id="att-reject-form">
          <div class="field"><label>Motivo del rechazo (opcional)</label><textarea class="textarea" id="att-rj-reason" placeholder="Ej. Horario fuera de turno asignado"></textarea></div>
          <button class="btn btn-danger btn-block" type="submit">Confirmar rechazo</button>
        </form>`,
        (body, close) => {
          body.querySelector('#att-reject-form').onsubmit = async (ev) => {
            ev.preventDefault();
            const reason = body.querySelector('#att-rj-reason')?.value || '';
            try {
              if (!state.isOnline) {
                enqueuePendingApprovalAction({
                  requestId: req.id,
                  projectId: req.projectId,
                  projectName: req.projectName,
                  action: 'REJECT',
                  reason,
                  actorEmail: state.userEmail,
                  actorName: state.userDisplayName,
                });
                close();
                setState({});
                showToast('Sin conexión · rechazo en cola offline (prevalece quien resuelva primero con red)');
                return;
              }
              const res = await rejectAttendanceRequest(targetProj, req, reason, state.workerProfiles);
              close();
              if (res?.status === APPROVAL_RESOLUTION_STATUS.ALREADY_RESOLVED) {
                showToast(`Ya fue resuelta online por ${res.resolvedByName || res.resolvedByEmail || 'otro administrador'}`);
              } else {
                showToast('Solicitud rechazada');
              }
            } catch (err) {
              if (isTransientOfflineError(err)) {
                enqueuePendingApprovalAction({
                  requestId: req.id,
                  projectId: req.projectId,
                  projectName: req.projectName,
                  action: 'REJECT',
                  reason,
                  actorEmail: state.userEmail,
                  actorName: state.userDisplayName,
                });
                close();
                setState({});
                showToast('Sin conexión · rechazo en cola offline (prevalece quien resuelva primero con red)');
              } else {
                showToast(err?.message || 'No se pudo rechazar la solicitud');
              }
            }
          };
        }
      );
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
    if (action === 'toggle-group-record-expand') {
      const gk = btn.dataset.groupKey;
      if (!gk) return;
      const cur = state.attExpandedGroupRecords || {};
      setState({ attExpandedGroupRecords: { ...cur, [gk]: !cur[gk] } });
      return;
    }
    if (action === 'general-cal-prev') {
      const nextMonth = shiftMonthKey(state.attGeneralMonthKey || currentTodayDateKey().slice(0, 7), -1);
      setState({ attGeneralMonthKey: nextMonth });
      return;
    }
    if (action === 'general-cal-next') {
      const nextMonth = shiftMonthKey(state.attGeneralMonthKey || currentTodayDateKey().slice(0, 7), 1);
      setState({ attGeneralMonthKey: nextMonth });
      return;
    }
    if (action === 'general-cal-today') {
      const tk = currentTodayDateKey();
      setState({ attGeneralMonthKey: tk.slice(0, 7), attGeneralSelectedDateKey: tk });
      return;
    }
    if (action === 'select-general-cal-day') {
      const dk = btn.dataset.calDate;
      if (!dk) return;
      setState({ attGeneralSelectedDateKey: dk, attGeneralMonthKey: dk.slice(0, 7) });
      return;
    }
    if (action === 'select-att-cal-day') {
      const dk = btn.dataset.calDate || '';
      if (!dk) return;
      const nextSel = state.attInlineCalSelectedDateKey === dk ? '' : dk;
      setState({ attInlineCalSelectedDateKey: nextSel });
      return;
    }
    if (action === 'cal-register-hours' || action === 'cal-modify-hours') {
      const dk = btn.dataset.calDate || '';
      const em = btn.dataset.targetEmail || state.userEmail;
      launchRegisterHoursFromCalendar(dk, em, state, activeProjects, action === 'cal-modify-hours');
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
    if (action === 'open-general-settings' || action === 'config-schedule') {
      openGeneralAttendanceSettingsModal({
        initialProject: selectedRealProject,
        allProjects: activeProjects,
        workspaceSchedules: state.workspaceSchedules || {},
        workspaceAttendanceSettings: state.workspaceAttendanceSettings,
        codeCatalog,
        workerProfiles: state.workerProfiles || [],
        canEdit: !!state.capabilities?.isNonCorporateAdmin,
      });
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
          adminEmails: [...new Set([...(rec.adminEmails || []), ...ctx.adminEmails])].slice(0, 100),
          adminTiers: { ...ctx.adminTiers, ...(rec.adminTiers || {}) },
          codeCatalog,
        });
      }
      if (!rec || !recProject) return;
      const recIsApprover = recIsStandalone
        ? !!state.capabilities?.canApproveAllAttendanceRequests
        : effectiveIsApproverAdmin(recProject, state.capabilities, state.userEmail, state.userUid);
      const recRole = recIsStandalone
        ? (state.capabilities?.isCorporateSolo ? 'ADMIN' : state.capabilities?.isBodegueroSolo ? 'BODEGUERO' : state.capabilities?.isNonCorporateAdmin ? 'ADMIN' : 'EDITOR')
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

    const markingSettings = normalizeAttendanceMarkingSettings(state.workspaceAttendanceSettings);
    const allowedWorkTypes = selectableWorkTypesFor(
      isCorporateSolo,
      isBodegueroSolo,
      !!selectedRealProject,
      markingSettings,
      state.userEmail,
      !!state.capabilities?.isNonCorporateAdmin
    );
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
        allApprovals,
        isApprover,
        myRole,
        isSoloRestricted,
        state,
      });
    } else if (action === 'open-past-date') {
      if (!isActorEligible) {
        showToast('Tu ficha de personal debe tener correo y código asignado para registrar fechas');
        return;
      }
      openPastDateModal(project, selectedCrewMembers, roster, state, isApprover, myRole);
    } else if (action === 'select-general-member' || action === 'general-register-hours' || action === 'open-unmarked-past-date') {
      const todayKey = currentTodayDateKey();
      const rawTargetDate = btn.dataset.calDate || todayKey;
      const targetEmail = normalizeEmail(btn.dataset.email || '');
      const hintProjectId = btn.dataset.projectId || '';
      const hasRecordHint = btn.dataset.hasRecord === '1';

      if (rawTargetDate > todayKey) {
        showToast('No puedes registrar horas en fechas futuras');
        if (action === 'select-general-member') {
          setState({
            attGeneralSelectedDateKey: todayKey,
            attGeneralMonthKey: todayKey.slice(0, 7),
          });
        }
        return;
      }
      const resolvedProjId = targetEmail
        ? resolveAssignedProjectForAttendanceMember(targetEmail, hintProjectId, activeProjects, state.workerProfiles)
        : (selectedRealProject?.id || project?.id || '');
      const isStandaloneTarget = isStandaloneAttendanceProjectId(resolvedProjId);
      let targetProj = !isStandaloneTarget ? activeProjects.find((p) => p.id === resolvedProjId) : null;
      if (!targetProj) {
        if (isStandaloneTarget) {
          const ctx = resolveStandaloneAdminContext(state, activeProjects);
          targetProj = createStandaloneAttendanceProject({
            isCorporate: resolvedProjId === STANDALONE_OFICINA_PROJECT_ID,
            ownerId: state.userUid,
            ownerEmail: state.userEmail,
            adminEmails: ctx.adminEmails,
            adminTiers: ctx.adminTiers,
            codeCatalog,
          });
        } else {
          targetProj = selectedRealProject || project;
        }
      }
      const targetWt =
        resolvedProjId === STANDALONE_OFICINA_PROJECT_ID
          ? 'OFICINA'
          : resolvedProjId === STANDALONE_BODEGA_PROJECT_ID
          ? 'BODEGA'
          : (btn.dataset.workType && btn.dataset.workType !== 'CASA' ? btn.dataset.workType : 'PROYECTO');

      const nextPatch = {
        attWorkType: targetWt,
        attCustomActivityId: '',
      };
      if (!isStandaloneTarget && targetProj?.id) {
        nextPatch.selectedAttendanceProjectId = targetProj.id;
      }
      if (targetEmail) {
        nextPatch.attSelectedMembers = [targetEmail];
      }
      setState(nextPatch);
      const targetProf = targetEmail
        ? resolveWorkerProfileForIdentity(state.workerProfiles, targetEmail)
        : null;
      const targetMember = targetEmail
        ? [{
            email: targetEmail,
            displayName: targetProf?.displayName || targetEmail.split('@')[0],
            userCode: targetProf?.userCode || '',
          }]
        : selectedCrewMembers;
      const targetRoster = isStandaloneTarget
        ? targetMember
        : predefinedProjectCrewMembers(
            targetProj,
            targetMember,
            state.workerProfiles,
            state.userEmail,
            state.userDisplayName,
            !!state.workerProfilesLoaded
          );
      const existingRec =
        targetEmail && (hasRecordHint || action === 'select-general-member')
          ? allRecords.find(
              (r) =>
                r.dateKey === rawTargetDate &&
                !String(r.id || '').startsWith('auto_') &&
                recordBelongsToUser(r, '', targetEmail, targetProf?.userCode || '', state.workerProfiles) &&
                (!!String(r.entryTime || '').trim() ||
                  !!String(r.exitTime || '').trim() ||
                  String(r.workType || '').toUpperCase() === 'CASA')
            ) || null
          : null;
      const targetApprover = isStandaloneTarget
        ? !!state.capabilities?.canApproveAllAttendanceRequests
        : effectiveIsApproverAdmin(targetProj, state.capabilities, state.userEmail, state.userUid);
      const targetRole = isStandaloneTarget
        ? (state.capabilities?.isCorporateSolo ? 'ADMIN' : state.capabilities?.isBodegueroSolo ? 'BODEGUERO' : state.capabilities?.isNonCorporateAdmin ? 'ADMIN' : 'EDITOR')
        : effectiveRoleForProject(targetProj, state.capabilities, state.userEmail, state.userUid);
      openPastDateModal(targetProj, targetMember, targetRoster, state, targetApprover, targetRole, {
        initialDateKey: rawTargetDate,
        initialMemberEmails: targetEmail ? [targetEmail] : null,
        initialWorkType: existingRec?.workType || targetWt,
        existingRecord: existingRec,
        isModifyMode: !!existingRec,
      });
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
    .filter((r) => {
      if (
        r.projectId !== project.id ||
        r.dateKey !== todayKey ||
        r.status !== 'PENDING' ||
        (r.requestType !== 'ENTRY' && r.requestType !== 'MANUAL_ENTRY') ||
        !String(r.entryTime || '').trim()
      ) {
        return false;
      }
      const reqWt = (r.workType || 'PROYECTO').toUpperCase();
      if (reqWt === workType) {
        return workType !== 'CUSTOM' || r.customActivityId === customActivityId;
      }
      return (
        !isSoloRestricted &&
        workType === 'PROYECTO' &&
        reqWt === 'BODEGA' &&
        isOfficialBodegueroMember(project, r.targetUserEmail || r.requesterEmail, state.workerProfiles)
      );
    });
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
      const rWt = String(r.workType || 'PROYECTO').toUpperCase();
      const matchesScope =
        (rWt === workType && (workType !== 'CUSTOM' || r.customActivityId === customActivityId)) ||
        (!isSoloRestricted &&
          workType === 'PROYECTO' &&
          rWt === 'BODEGA' &&
          isOfficialBodegueroMember(project, r.userEmail, state.workerProfiles));
      if (!matchesScope) continue;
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
    workType === 'CASA' ? 'En casa' : isEntry ? 'Confirmar ingreso' : 'Confirmar salida';
  let activeModality =
    soloLocked || workType !== 'PROYECTO'
      ? 'NORMAL'
      : clampModalityForWorkType(workType, modality || 'NORMAL');
  const formatPlaceSubtitle = () =>
    workType === 'PROYECTO'
      ? `${project.code ? `${project.code} · ` : ''}${project.name} · ${activeModality === 'STANDBY' ? 'Standby' : 'Normal'}`
      : pillLabelForWorkType(codeCatalog, workType, customActivityId);
  const canToggleStandbyHere = workType === 'PROYECTO' && !soloLocked;
  openModal(
    modalTitle,
    `<div class="list-stack" id="cc-modal-wrap">
      <div id="cc-place-subtitle" style="font-size:12.5px;font-weight:700;color:var(--primary);margin-top:-6px;">${esc(formatPlaceSubtitle())}</div>
      ${
        canToggleStandbyHere
          ? `<div style="display:flex;flex-direction:column;gap:6px;">
              <div style="display:grid;grid-template-columns:1fr 1fr;gap:6px;" id="cc-mod-toggle">
                <button type="button" class="chip ${activeModality !== 'STANDBY' ? 'selected' : ''}" data-cc-mod="NORMAL" style="justify-content:center;min-height:40px;">Normal</button>
                <button type="button" class="chip ${activeModality === 'STANDBY' ? 'selected' : ''}" data-cc-mod="STANDBY" style="justify-content:center;min-height:40px;">Standby</button>
              </div>
              <div id="cc-standby-group-note"></div>
            </div>`
          : ''
      }
      <div id="cc-missing-warning"></div>
      ${
        soloLocked
          ? `<div class="att-modal-person-pill">
              <span>👤</span>
              <span>${esc(roster[0]?.displayName || state.userDisplayName || state.userEmail)}</span>
            </div>`
          : `<div>
              <div style="font-size:13px;font-weight:700;margin-bottom:6px;" id="cc-members-heading">Equipo (${chosen.size})</div>
              <div class="chips-row" id="cc-members-chips"></div>
              <div id="cc-quick-exit-actions" style="display:flex;gap:6px;flex-wrap:wrap;margin-top:6px;"></div>
              <div id="cc-ficha-picker-inline" style="display:none;"></div>
            </div>`
      }
      ${
        workType !== 'CASA'
          ? `<div>
              <button type="button" class="att-modal-time-card ${isEntry ? 'is-entry' : 'is-exit'}" id="cc-manual-toggle-btn">
                <span class="att-modal-time-kicker">${isEntry ? '➔ Ingreso' : '⇠ Salida'} · ${esc(displayDate)}</span>
                <span class="att-modal-time-val" id="cc-time-display">${esc(timeHhMm)}</span>
                <span style="font-size:11px;opacity:0.85;">Toca para ajustar hora</span>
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
      const placeSubtitleEl = body.querySelector('#cc-place-subtitle');
      const standbyGroupNoteEl = body.querySelector('#cc-standby-group-note');
      const warningEl = body.querySelector('#cc-missing-warning');
      const headingEl = body.querySelector('#cc-members-heading');
      const chipsEl = body.querySelector('#cc-members-chips');
      const quickExitEl = body.querySelector('#cc-quick-exit-actions');
      const pickerWrap = body.querySelector('#cc-ficha-picker-inline');
      const manualToggleBtn = body.querySelector('#cc-manual-toggle-btn');
      const timeDisplayEl = body.querySelector('#cc-time-display');
      const manualTimeWrap = body.querySelector('#cc-manual-time-wrap');
      const timeInput = body.querySelector('#cc-time-input');
      const resetNowBtn = body.querySelector('#cc-reset-now-btn');
      const manualNoticeEl = body.querySelector('#cc-manual-notice');
      const lateWrap = body.querySelector('#cc-late-wrap');
      const cancelBtn = body.querySelector('#cc-cancel-btn');
      const confirmBtn = body.querySelector('#cc-confirm-btn');

      body.querySelectorAll('[data-cc-mod]').forEach((btn) => {
        btn.onclick = () => {
          activeModality = btn.dataset.ccMod === 'STANDBY' ? 'STANDBY' : 'NORMAL';
          state.attModality = activeModality;
          body.querySelectorAll('[data-cc-mod]').forEach((b) => {
            b.classList.toggle('selected', b.dataset.ccMod === activeModality);
          });
          syncDynamicSections();
        };
      });

      const getChosenMembers = () =>
        [...chosen].map((em) => memberMap.get(em) || { email: em, displayName: em.split('@')[0] });

      const findMemberRecord = findMemberRecordPre;
      const findMemberPendingEntryRequest = findMemberPendingEntryRequestPre;

      const getMembersWithoutEntry = () => {
        if (isEntry || workType === 'CASA') return [];
        return getChosenMembers().filter((m) => !memberHasEntryToday(m));
      };

      const syncDynamicSections = () => {
        if (placeSubtitleEl) {
          placeSubtitleEl.textContent = formatPlaceSubtitle();
        }
        if (standbyGroupNoteEl) {
          if (activeModality === 'STANDBY' && chosen.size > 0) {
            standbyGroupNoteEl.innerHTML = `<div class="att-modal-notice is-warn">⏸️ Standby se aplicará a ${chosen.size === 1 ? '1 integrante seleccionado' : `los ${chosen.size} integrantes seleccionados`}</div>`;
          } else {
            standbyGroupNoteEl.innerHTML = '';
          }
        }
        if (headingEl) {
          headingEl.textContent = `Equipo (${chosen.size})`;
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
              ? `<div class="att-modal-notice is-warn">ℹ️ Sin ingreso previo visible: ${esc(missing.map((m) => m.displayName).join(', '))} (se guardará solo la salida)</div>`
              : hasPendingAttached
              ? `<div class="att-modal-notice is-warn">⏳ Se adjuntará al ingreso pendiente</div>`
              : '';
        }
        if (timeDisplayEl) {
          timeDisplayEl.textContent = isManualTime ? `${timeHhMm} (manual)` : timeHhMm;
        }
        if (manualTimeWrap) {
          manualTimeWrap.style.display = isManualTime ? 'block' : 'none';
        }
        if (manualNoticeEl) {
          manualNoticeEl.innerHTML = isManualTime
            ? `<div class="att-modal-notice is-warn">🔒 ${
                isApprover
                  ? `Hora manual (${esc(timeHhMm)}) · autorización directa`
                  : `Hora manual (${esc(timeHhMm)}) · requiere autorización`
              }</div>`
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
                  <label style="color:var(--tertiary);">Motivo atraso (&gt;${esc(scheduledStartLabel)})</label>
                  <input class="input" id="cc-late-input" placeholder="Opcional" maxlength="150" value="${esc(lateComment)}" />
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
          confirmBtn.disabled = isSubmitting || chosen.size === 0;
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
            const isBodOverride =
              !soloLocked &&
              workType === 'PROYECTO' &&
              isOfficialBodegueroMember(project, m.email, state.workerProfiles);
            return `<button type="button" class="chip ${isSel ? 'selected' : ''}" data-cc-m="${esc(m.email)}">${isSel ? '✓ ' : ''}${esc(m.displayName)}${isBodOverride ? ' · Bodega' : ''}</button>`;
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
        if (chosenList.length === 0 || isSubmitting) return;
        isSubmitting = true;
        confirmBtn.disabled = true;
        confirmBtn.textContent = 'Guardando…';
        const validLat = coords && typeof coords.latitude === 'number' && Number.isFinite(coords.latitude) ? coords.latitude : null;
        const validLon = coords && typeof coords.longitude === 'number' && Number.isFinite(coords.longitude) ? coords.longitude : null;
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
              for (const m of needAdminEdit) {
                const ex = findMemberRecord(m);
                const mergedEditModality =
                  workType === 'PROYECTO' && (ex?.modality === 'STANDBY' || activeModality === 'STANDBY')
                    ? 'STANDBY'
                    : activeModality;
                await submitAttendanceApprovalRequests({
                  project,
                  requestType: 'EDIT_ATTENDANCE',
                  members: [m],
                  workType,
                  customActivityId,
                  codeCatalog,
                  modality: mergedEditModality,
                  dateKey: confirmDateKey,
                  displayDate: confirmDisplayDate,
                  monthKey: confirmMonthKey,
                  entryTime: isEntry ? finalTime : (ex?.entryTime || ''),
                  lunchTime: ex?.lunchTime || '',
                  exitTime: isEntry ? (ex?.exitTime || '') : finalTime,
                  holiday: !!state.attHoliday,
                  manualTime: isManualTime,
                  latitude: validLat,
                  longitude: validLon,
                  note: noteToSave,
                  targetRecordId: ex?.id || '',
                  originalSummary: ex ? `${ex.entryTime || '--:--'} - ${ex.exitTime || '--:--'}` : '',
                  requesterRole: myRole,
                  knownWorkerProfiles: state.workerProfiles,
                });
              }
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
                  const req = findMemberPendingEntryRequest(m);
                  return (!ex || !String(ex.entryTime || '').trim()) && !!req && !String(req.exitTime || '').trim();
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
                  modality: activeModality,
                  holiday: !!state.attHoliday,
                  manualTime: isManualTime,
                  latitude: validLat,
                  longitude: validLon,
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
            if (isManualTime) {
              await submitAttendanceApprovalRequests({
                project,
                requestType: 'MANUAL_ENTRY',
                members: rest,
                workType,
                customActivityId,
                codeCatalog,
                modality: activeModality,
                dateKey: confirmDateKey,
                displayDate: confirmDisplayDate,
                monthKey: confirmMonthKey,
                entryTime: isEntry ? finalTime : '',
                exitTime: isEntry ? '' : finalTime,
                holiday: !!state.attHoliday,
                manualTime: true,
                latitude: validLat,
                longitude: validLon,
                note: noteToSave,
                requesterRole: myRole,
                knownWorkerProfiles: state.workerProfiles,
              });
              close();
              showToast(`Solicitud de hora manual enviada a Administrativo Gold o Platinum${offlineNote}`);
              return;
            }
            if (isEntry || rest.some((m) => !findMemberRecord(m)?.entryTime)) {
              const unrecordedRest = isEntry ? rest : rest.filter((m) => !findMemberRecord(m)?.entryTime);
              const openEntryRest = isEntry ? [] : rest.filter((m) => !!findMemberRecord(m)?.entryTime);
              if (unrecordedRest.length > 0) {
                await submitAttendanceApprovalRequests({
                  project,
                  requestType: 'ENTRY',
                  members: unrecordedRest,
                  workType,
                  customActivityId,
                  codeCatalog,
                  modality: activeModality,
                  dateKey: confirmDateKey,
                  displayDate: confirmDisplayDate,
                  monthKey: confirmMonthKey,
                  entryTime: isEntry ? finalTime : '',
                  exitTime: isEntry ? '' : finalTime,
                  holiday: !!state.attHoliday,
                  manualTime: isManualTime,
                  latitude: validLat,
                  longitude: validLon,
                  note: noteToSave,
                  requesterRole: myRole,
                  knownWorkerProfiles: state.workerProfiles,
                });
              }
              if (openEntryRest.length > 0) {
                await upsertAttendanceBatch({
                  project,
                  members: openEntryRest,
                  dateKey: confirmDateKey,
                  displayDate: confirmDisplayDate,
                  monthKey: confirmMonthKey,
                  entryTime: null,
                  exitTime: finalTime,
                  workType,
                  customActivityId,
                  codeCatalog,
                  modality: activeModality,
                  latitude: validLat,
                  longitude: validLon,
                  holiday: false,
                  manualTime: isManualTime,
                  note: noteToSave || null,
                  existingRecordsForDate: existingForDate,
                  knownWorkerProfiles: state.workerProfiles,
                });
              }
              close();
              showToast(
                isEntry
                  ? `Solicitud enviada para autorización de Administrativo Gold o Platinum${offlineNote}`
                  : openEntryRest.length > 0
                  ? `Salida marcada (${finalTime})${offlineNote}`
                  : `Salida (${finalTime}) enviada para autorización${offlineNote}`
              );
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
              modality: activeModality,
              latitude: validLat,
              longitude: validLon,
              holiday: false,
              manualTime: isManualTime,
              note: noteToSave || null,
              existingRecordsForDate: existingForDate,
              knownWorkerProfiles: state.workerProfiles,
            });
            if (state.attAdvancedMode && state.capabilities?.isPlatinumEffective) {
              await seedBitacoraOnClassicEntry({
                project,
                members: chosenList,
                dateKey: confirmDateKey,
                displayDate: confirmDisplayDate,
                monthKey: confirmMonthKey,
                entryTimeHhMm: finalTime,
                workType,
                modality: activeModality,
                existingBitacoras: state.attendanceBitacoras || [],
                projects: (state.projects || []).filter((p) => !p.deleted),
                knownWorkerProfiles: state.workerProfiles || [],
                wtg: state.attAdvancedWtg || 'WTG 01',
                ot: state.attAdvancedOt || 'OT-001',
              });
            }
          } else {
            const directWithExisting = chosenList.filter((m) => !!String(findMemberRecord(m)?.entryTime || '').trim());
            const directFromPending = chosenList.filter(
              (m) => !String(findMemberRecord(m)?.entryTime || '').trim() && !!findMemberPendingEntryRequest(m)
            );
            const directWithoutEntry = chosenList.filter(
              (m) => !String(findMemberRecord(m)?.entryTime || '').trim() && !findMemberPendingEntryRequest(m)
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
                modality: activeModality,
                latitude: validLat,
                longitude: validLon,
                holiday: false,
                manualTime: isManualTime,
                note: noteToSave || null,
                existingRecordsForDate: existingForDate,
                knownWorkerProfiles: state.workerProfiles,
              });
            }
            for (const m of directFromPending) {
              const pendingReq = findMemberPendingEntryRequest(m);
              const mergedPendingModality =
                workType === 'PROYECTO' && (pendingReq?.modality === 'STANDBY' || activeModality === 'STANDBY')
                  ? 'STANDBY'
                  : activeModality;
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
                modality: mergedPendingModality,
                latitude: validLat,
                longitude: validLon,
                holiday: false,
                manualTime: isManualTime,
                note: noteToSave || null,
                existingRecordsForDate: existingForDate,
                knownWorkerProfiles: state.workerProfiles,
              });
            }
            if (directWithoutEntry.length > 0) {
              await upsertAttendanceBatch({
                project,
                members: directWithoutEntry,
                dateKey: confirmDateKey,
                displayDate: confirmDisplayDate,
                monthKey: confirmMonthKey,
                entryTime: null,
                exitTime: finalTime,
                workType,
                customActivityId,
                codeCatalog,
                modality: activeModality,
                latitude: validLat,
                longitude: validLon,
                holiday: false,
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
        if (chosenList.length === 0 || isSubmitting) return;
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
          onProceedWithoutLocation: () => {
            submitConfirmedAttendance(null);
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
  allApprovals = [],
  isApprover = false,
  myRole = 'EDITOR',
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
      const targetMembers = soloLunchLocked
        ? [{ email: state.userEmail, displayName: state.userDisplayName || state.userEmail.split('@')[0] }]
        : selectedCrewMembers;
      if (!isApprover) {
        const pendingForDate = (allApprovals || []).filter(
          (req) =>
            req.projectId === project.id &&
            req.dateKey === dateKey &&
            req.status === 'PENDING' &&
            (req.requestType === 'ENTRY' || req.requestType === 'MANUAL_ENTRY')
        );
        const findMemberRec = (m) => {
          const uid = normalizeEmail(m.email) === normalizeEmail(state.userEmail) ? state.userUid : '';
          const matches = existingForDate.filter((r) =>
            recordBelongsToUser(r, uid, m.email, m.userCode || '', state.workerProfiles)
          );
          return matches.find((r) => !!r.entryTime && !r.exitTime) || matches[0] || null;
        };
        const findMemberPending = (m) => {
          const cleanEm = normalizeEmail(m.email);
          const cleanCode = normalizeUserCode(m.userCode || '');
          return (
            pendingForDate.find((r) => {
              const reqEm = normalizeEmail(r.targetUserEmail || r.requesterEmail);
              const reqCode = normalizeUserCode(r.targetUserCode || r.userCode || '');
              return (cleanEm && reqEm === cleanEm) || (cleanCode && reqCode === cleanCode);
            }) || null
          );
        };
        const needsAdminApproval = [];
        const openRecordMembers = [];
        const withPending = [];
        const trulyUnrecorded = [];
        for (const m of targetMembers) {
          const rec = findMemberRec(m);
          if (rec && !!String(rec.exitTime || '').trim()) {
            needsAdminApproval.push({ m, rec });
          } else if (rec) {
            openRecordMembers.push(m);
          } else {
            const pend = findMemberPending(m);
            if (pend) withPending.push({ m, pend });
            else trulyUnrecorded.push(m);
          }
        }
        if (needsAdminApproval.length > 0) {
          for (const { m, rec } of needsAdminApproval) {
            await submitAttendanceApprovalRequests({
              project,
              requestType: 'EDIT_ATTENDANCE',
              members: [m],
              workType: rec.workType || workType,
              customActivityId: rec.customActivityId || customActivityId,
              codeCatalog,
              modality: (rec.workType || workType) === 'PROYECTO' && (rec.modality === 'STANDBY' || modality === 'STANDBY') ? 'STANDBY' : modality,
              dateKey,
              displayDate,
              monthKey,
              entryTime: rec.entryTime || '',
              lunchTime: lunchVal,
              exitTime: rec.exitTime || '',
              holiday: !!rec.holiday,
              manualTime: !!rec.manualTime,
              targetRecordId: rec.id || '',
              originalSummary: `${rec.entryTime || '--:--'} - ${rec.exitTime || '--:--'}`,
              requesterRole: myRole,
              knownWorkerProfiles: state.workerProfiles,
            });
          }
        }
        if (openRecordMembers.length > 0) {
          await upsertAttendanceBatch({
            project,
            members: openRecordMembers,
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
        }
        for (const { m, pend } of withPending) {
          if (lunchVal) {
            try {
              await attachExitToPendingApprovalRequest({
                project,
                request: pend,
                exitTime: '',
                lunchTime: lunchVal,
                modality,
              });
            } catch {
              await submitAttendanceApprovalRequests({
                project,
                requestType: 'ENTRY',
                members: [m],
                workType,
                customActivityId,
                codeCatalog,
                modality,
                dateKey,
                displayDate,
                monthKey,
                entryTime: '',
                lunchTime: lunchVal,
                exitTime: '',
                requesterRole: myRole,
                knownWorkerProfiles: state.workerProfiles,
              });
            }
          }
        }
        if (trulyUnrecorded.length > 0 && lunchVal) {
          await submitAttendanceApprovalRequests({
            project,
            requestType: 'ENTRY',
            members: trulyUnrecorded,
            workType,
            customActivityId,
            codeCatalog,
            modality,
            dateKey,
            displayDate,
            monthKey,
            entryTime: '',
            lunchTime: lunchVal,
            exitTime: '',
            requesterRole: myRole,
            knownWorkerProfiles: state.workerProfiles,
          });
        }
      } else {
        await upsertAttendanceBatch({
          project,
          members: targetMembers,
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
      }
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
            ? 'Registra la hora de colación en tu marcación de hoy.'
            : `Registra la hora de colación para la cuadrilla (${selectedCrewMembers.length} ${selectedCrewMembers.length === 1 ? 'integrante' : 'integrantes'}).`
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

export function openPastDateModal(project, initialMembers, roster, state, isApprover, myRole, opts = {}) {
  const existingRecord = opts.existingRecord || null;
  const isModifyMode = !!opts.isModifyMode || !!existingRecord;
  const isPlatinum = !!state.capabilities?.isPlatinumEffective;
  const isCorporateSolo = !!state.capabilities?.isCorporateSolo;
  const isBodegueroSolo = !!state.capabilities?.isBodegueroSolo;
  const isSoloRestricted = !!state.capabilities?.isSoloRestrictedAttendance;
  const isCorpTarget =
    isCorporateSolo ||
    (!isPlatinum && (
      project?.id === STANDALONE_OFICINA_PROJECT_ID ||
      opts.initialWorkType === 'OFICINA' ||
      existingRecord?.workType === 'OFICINA'
    ));
  const isBodTarget = !isCorpTarget && (isBodegueroSolo || (!isPlatinum && project?.id === STANDALONE_BODEGA_PROJECT_ID));
  const codeCatalog = normalizeCodeCatalog(state.workspaceCodeCatalog);
  const customActivities = codeCatalog.customActivities || [];
  const markingSettings = normalizeAttendanceMarkingSettings(state.workspaceAttendanceSettings);

  // Active real projects available for switching in Modificar Fecha / Fecha anterior
  const activeRealProjects = (state.projects || []).filter(
    (p) => p && !p.deleted && !isProjectAttendanceExempt(p) && !isStandaloneAttendanceProjectId(p.id)
  );
  if (project && !isStandaloneAttendanceProjectId(project.id) && !activeRealProjects.some((p) => p.id === project.id)) {
    activeRealProjects.unshift(project);
  }
  const hasRealProjects = activeRealProjects.length > 0;

  // Compute selectable work types: Platinum gets all categories; other users get all active options enabled for them
  const baseSelectable = isPlatinum
    ? ['PROYECTO', 'BODEGA', 'OFICINA', 'VIAJE', 'CURSO', 'CONGRESO', 'CASA'].filter(
        (wt) => wt !== 'PROYECTO' || hasRealProjects
      )
    : selectableWorkTypesFor(
        isCorporateSolo,
        isBodegueroSolo,
        hasRealProjects && !isCorporateSolo && !isBodegueroSolo,
        markingSettings,
        state.userEmail,
        !!state.capabilities?.isNonCorporateAdmin
      );
  const requestedWt =
    opts.initialWorkType ||
    existingRecord?.workType ||
    state.attWorkType ||
    (isCorpTarget ? 'OFICINA' : isBodTarget ? 'BODEGA' : 'PROYECTO');
  const clampedRequestedWt =
    !isPlatinum && isCorporateSolo && requestedWt === 'PROYECTO' ? 'OFICINA' : requestedWt;
  const allowedWorkTypes = [...new Set([
    ...baseSelectable,
    ...(clampedRequestedWt && clampedRequestedWt !== 'CUSTOM' ? [clampedRequestedWt] : []),
  ])].filter((wt) => wt !== 'PROYECTO' || hasRealProjects);

  let activeWorkType =
    clampedRequestedWt === 'CUSTOM' && customActivities.some((a) => a.id === (existingRecord?.customActivityId || state.attCustomActivityId || ''))
      ? 'CUSTOM'
      : allowedWorkTypes.includes(clampedRequestedWt)
      ? clampedRequestedWt
      : allowedWorkTypes[0] || 'OFICINA';
  let activeCustomActivityId =
    activeWorkType === 'CUSTOM' ? (existingRecord?.customActivityId || state.attCustomActivityId || '') : '';
  let activeProject =
    !isStandaloneAttendanceProjectId(project?.id)
      ? activeRealProjects.find((p) => p.id === project?.id) || activeRealProjects[0] || project
      : project;
  let activeModality =
    (isSoloRestricted && !isPlatinum) || activeWorkType !== 'PROYECTO'
      ? 'NORMAL'
      : clampModalityForWorkType(activeWorkType, existingRecord?.modality || state.attModality || 'NORMAL');

  const resolveEffectiveProjectForChoice = (wt, chosenRealProj) => {
    if (wt === 'PROYECTO') {
      return chosenRealProj || activeRealProjects[0] || project;
    }
    if (!isStandaloneAttendanceProjectId(chosenRealProj?.id)) {
      return chosenRealProj;
    }
    if (wt === 'OFICINA' && (isCorporateSolo || project?.id === STANDALONE_OFICINA_PROJECT_ID || !hasRealProjects)) {
      return project?.id === STANDALONE_OFICINA_PROJECT_ID
        ? project
        : createStandaloneAttendanceProject({
            isCorporate: true,
            ownerId: state.userUid,
            ownerEmail: state.userEmail,
            adminEmails: [state.userEmail],
            adminTiers: {},
            codeCatalog,
          });
    }
    if (wt === 'BODEGA' && (isBodegueroSolo || project?.id === STANDALONE_BODEGA_PROJECT_ID || !hasRealProjects)) {
      return project?.id === STANDALONE_BODEGA_PROJECT_ID
        ? project
        : createStandaloneAttendanceProject({
            isCorporate: false,
            ownerId: state.userUid,
            ownerEmail: state.userEmail,
            adminEmails: [state.userEmail],
            adminTiers: {},
            codeCatalog,
          });
    }
    return chosenRealProj || activeRealProjects[0] || project;
  };

  const getEffectiveApproverAndRole = (targetProj) => {
    if (isPlatinum) return { approver: true, role: 'ADMIN' };
    if (isStandaloneAttendanceProjectId(targetProj?.id)) {
      return {
        approver: !!state.capabilities?.canApproveAllAttendanceRequests,
        role: isCorporateSolo ? 'ADMIN' : isBodegueroSolo ? 'BODEGUERO' : myRole,
      };
    }
    return {
      approver: effectiveIsApproverAdmin(targetProj, state.capabilities, state.userEmail, state.userUid),
      role: effectiveRoleForProject(targetProj, state.capabilities, state.userEmail, state.userUid),
    };
  };

  const formatPlaceLabel = () => {
    const effProj = resolveEffectiveProjectForChoice(activeWorkType, activeProject);
    if (activeWorkType === 'PROYECTO' && effProj) {
      return `${effProj.code ? `${effProj.code} · ` : ''}${effProj.name}${activeModality === 'STANDBY' ? ' · Standby' : ' · Normal'}`;
    }
    return pillLabelForWorkType(codeCatalog, activeWorkType, activeCustomActivityId);
  };

  const memberMap = new Map();
  (roster || []).forEach((m) => {
    if (m?.email) memberMap.set(normalizeEmail(m.email), { ...m, email: normalizeEmail(m.email) });
  });
  (initialMembers || []).forEach((m) => {
    const clean = normalizeEmail(m?.email);
    if (clean && !memberMap.has(clean)) memberMap.set(clean, { ...m, email: clean });
  });
  const forcedEmails = Array.isArray(opts.initialMemberEmails)
    ? opts.initialMemberEmails.map(normalizeEmail).filter(Boolean)
    : [];
  forcedEmails.forEach((em) => {
    if (!memberMap.has(em)) {
      const prof = resolveWorkerProfileForIdentity(state.workerProfiles, em);
      memberMap.set(em, {
        email: em,
        displayName: prof?.displayName || em.split('@')[0],
        userCode: prof?.userCode || '',
      });
    }
  });
  const isSoloLockedFor = (wt) =>
    (!!isSoloRestricted && !isPlatinum) || (!isPlatinum && !allowsCrewSelectionForWorkType(wt)) || (isModifyMode && forcedEmails.length === 1);
  const lockedSoloEmail = normalizeEmail(forcedEmails[0] || initialMembers?.[0]?.email || state.userEmail);
  const initialChosenList = isSoloLockedFor(activeWorkType)
    ? [lockedSoloEmail].filter(Boolean)
    : forcedEmails.length > 0
    ? forcedEmails
    : (initialMembers || []).map((m) => normalizeEmail(m.email)).filter(Boolean);
  const chosen = new Set(initialChosenList);
  const todayKeyNow = currentTodayDateKey();
  const initialDateVal =
    opts.initialDateKey && opts.initialDateKey <= todayKeyNow
      ? opts.initialDateKey
      : todayKeyNow;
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
    const effProj = resolveEffectiveProjectForChoice(activeWorkType, activeProject);
    const soloNow = isSoloLockedFor(activeWorkType);
    const membersHtml = [...memberMap.values()]
      .map((m) => {
        const isBodOverride =
          !soloNow &&
          activeWorkType === 'PROYECTO' &&
          !isStandaloneAttendanceProjectId(effProj?.id) &&
          isOfficialBodegueroMember(effProj, m.email, state.workerProfiles);
        return `<button type="button" class="chip ${chosen.has(m.email) ? 'selected' : ''}" data-pd-m="${esc(m.email)}">${esc(m.displayName)}${isBodOverride ? ' · Bodega' : ''}</button>`;
      })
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

  const initialEntryVal = existingRecord ? (existingRecord.entryTime || '') : '08:00';
  const initialExitVal = existingRecord ? (existingRecord.exitTime || '') : '18:00';
  const initialWtSelectVal =
    activeWorkType === 'CUSTOM' && activeCustomActivityId ? `CUSTOM:${activeCustomActivityId}` : activeWorkType;
  const initialRealProjId = !isStandaloneAttendanceProjectId(activeProject?.id)
    ? activeProject?.id || activeRealProjects[0]?.id || ''
    : activeRealProjects[0]?.id || '';
  const canDeleteRecord =
    isPlatinum && !!existingRecord && !!existingRecord.id && !String(existingRecord.id).startsWith('auto_');
  const getSubmitLabel = () => {
    const { approver } = getEffectiveApproverAndRole(resolveEffectiveProjectForChoice(activeWorkType, activeProject));
    return isModifyMode
      ? approver
        ? 'Guardar cambios'
        : 'Solicitar modificación'
      : approver
      ? 'Confirmar'
      : 'Enviar solicitud';
  };

  openModal(
    isModifyMode ? 'Modificar fecha' : 'Fecha anterior',
    `<form id="past-form" class="list-stack">
      <div id="pd-place-label" style="font-size:12.5px;font-weight:700;color:var(--primary);margin-top:-4px;">${esc(formatPlaceLabel())}</div>
      <div id="pd-notice-wrap"></div>
      <div class="field" style="margin:0;">
        <label>Categoría / Actividad</label>
        <select class="select" id="pd-wt">
          ${allowedWorkTypes
            .map(
              (wt) =>
                `<option value="${esc(wt)}" ${initialWtSelectVal === wt ? 'selected' : ''}>${esc(
                  pillLabelForWorkType(codeCatalog, wt)
                )}</option>`
            )
            .join('')}
          ${customActivities
            .map((act) => {
              const val = `CUSTOM:${act.id}`;
              return `<option value="${esc(val)}" ${initialWtSelectVal === val ? 'selected' : ''}>${esc(
                act.code ? `${act.code} · ${act.label}` : act.label
              )}</option>`;
            })
            .join('')}
        </select>
      </div>
      ${
        hasRealProjects
          ? `<div class="field" id="pd-project-wrap" style="margin:0;display:${activeWorkType === 'PROYECTO' ? 'flex' : 'none'};">
              <label>Proyecto</label>
              <select class="select" id="pd-project">
                ${activeRealProjects
                  .map(
                    (p) =>
                      `<option value="${esc(p.id)}" ${p.id === initialRealProjId ? 'selected' : ''}>${esc(
                        `${p.code ? `${p.code} · ` : ''}${p.name}`
                      )}</option>`
                  )
                  .join('')}
              </select>
            </div>`
          : ''
      }
      ${
        !isSoloRestricted || isPlatinum
          ? `<div class="field" id="pd-mod-wrap" style="margin:0;display:${activeWorkType === 'PROYECTO' ? 'flex' : 'none'};">
              <label>Modalidad</label>
              <select class="select" id="pd-mod">
                <option value="NORMAL" ${activeModality !== 'STANDBY' ? 'selected' : ''}>Normal</option>
                <option value="STANDBY" ${activeModality === 'STANDBY' ? 'selected' : ''}>Standby</option>
              </select>
            </div>`
          : ''
      }
      ${
        !isSoloLockedFor(activeWorkType)
          ? `<div class="field" id="pd-team-wrap" style="margin:0;"><label>Equipo (${chosen.size})</label>
              <div class="chips-row" id="pd-members"></div>
              <div id="pd-ficha-picker-inline" style="display:none;"></div>
            </div>`
          : `<div class="att-modal-person-pill" id="pd-solo-pill">
              <span>👤</span>
              <span>${esc(
                memberMap.get(lockedSoloEmail)?.displayName ||
                  resolveProfileDisplayName(lockedSoloEmail, '', state.workerProfiles, state.projects) ||
                  state.userDisplayName ||
                  state.userEmail
              )}</span>
            </div>`
      }
      <div class="att-modal-time-grid" id="pd-times-wrap" style="display:${activeWorkType === 'CASA' ? 'none' : 'grid'};">
        <label class="att-modal-time-card is-entry">
          <span class="att-modal-time-kicker">➔ Ingreso</span>
          <input type="time" id="pd-entry" value="${esc(initialEntryVal)}" />
        </label>
        <label class="att-modal-time-card is-exit">
          <span class="att-modal-time-kicker">⇠ Salida</span>
          <input type="time" id="pd-exit" value="${esc(initialExitVal)}" />
        </label>
      </div>
      <div class="field" style="margin:0;"><label>📅 Fecha *</label><input class="input" type="date" id="pd-date" value="${esc(initialDateVal)}" max="${esc(todayKeyNow)}" required /></div>
      <button type="submit" class="btn btn-primary btn-block" id="pd-submit-btn">${esc(getSubmitLabel())}</button>
      ${
        canDeleteRecord
          ? `<button type="button" class="btn btn-danger btn-block" id="pd-delete-btn">🗑️ Borrar marcación</button>`
          : ''
      }
    </form>`,
    (body, close, registerOnClose) => {
      const placeLabelEl = body.querySelector('#pd-place-label');
      const noticeWrap = body.querySelector('#pd-notice-wrap');
      const wtSelect = body.querySelector('#pd-wt');
      const projWrap = body.querySelector('#pd-project-wrap');
      const projSelect = body.querySelector('#pd-project');
      const modWrap = body.querySelector('#pd-mod-wrap');
      const modSelect = body.querySelector('#pd-mod');
      const timesWrap = body.querySelector('#pd-times-wrap');
      const submitBtn = body.querySelector('#pd-submit-btn');
      const deleteBtn = body.querySelector('#pd-delete-btn');
      const membersEl = body.querySelector('#pd-members');

      const syncDynamicFields = () => {
        const effProj = resolveEffectiveProjectForChoice(activeWorkType, activeProject);
        const { approver } = getEffectiveApproverAndRole(effProj);
        if (placeLabelEl) placeLabelEl.textContent = formatPlaceLabel();
        if (noticeWrap) {
          noticeWrap.innerHTML = !approver
            ? `<div class="att-modal-notice is-warn">🔒 Requiere autorización Gold/Platinum</div>`
            : isModifyMode
            ? `<div class="att-modal-notice is-warn">✏️ Registrada anteriormente</div>`
            : '';
        }
        if (projWrap) {
          projWrap.style.display = activeWorkType === 'PROYECTO' ? 'flex' : 'none';
        }
        if (modWrap) {
          modWrap.style.display = activeWorkType === 'PROYECTO' ? 'flex' : 'none';
        }
        if (timesWrap) {
          timesWrap.style.display = activeWorkType === 'CASA' ? 'none' : 'grid';
        }
        if (membersEl) {
          renderMemberChips(membersEl);
        }
        if (submitBtn) {
          submitBtn.disabled = isSubmitting;
          if (!isSubmitting) submitBtn.textContent = getSubmitLabel();
        }
      };

      wtSelect?.addEventListener('change', () => {
        const parsed = parseWtChoice(wtSelect.value);
        activeWorkType = parsed.workType;
        activeCustomActivityId = parsed.customActivityId;
        if (activeWorkType !== 'PROYECTO') {
          activeModality = 'NORMAL';
          if (modSelect) modSelect.value = 'NORMAL';
        } else if (projSelect && hasRealProjects) {
          const picked = activeRealProjects.find((p) => p.id === projSelect.value);
          if (picked) activeProject = picked;
        }
        syncDynamicFields();
      });

      projSelect?.addEventListener('change', () => {
        const picked = activeRealProjects.find((p) => p.id === projSelect.value);
        if (picked) activeProject = picked;
        syncDynamicFields();
      });

      modSelect?.addEventListener('change', () => {
        activeModality = clampModalityForWorkType(activeWorkType, modSelect.value);
        syncDynamicFields();
      });

      if (deleteBtn && canDeleteRecord) {
        deleteBtn.onclick = () => {
          if (isSubmitting) return;
          const targetName =
            existingRecord.userName ||
            resolveProfileDisplayName(existingRecord.userEmail, '', state.workerProfiles, state.projects);
          openOverlayAlert({
            title: 'Borrar marcación',
            message: `¿Eliminar la marcación de ${targetName} del ${existingRecord.displayDate || formatDisplayDate(existingRecord.dateKey)}? Esta acción no se puede deshacer.`,
            confirmText: 'Borrar',
            cancelText: 'Cancelar',
            danger: true,
            onConfirm: async () => {
              isSubmitting = true;
              deleteBtn.disabled = true;
              if (submitBtn) submitBtn.disabled = true;
              try {
                await deleteAttendanceRecord(existingRecord.projectId, existingRecord.id);
                showToast('Marcación eliminada');
                close();
              } catch (err) {
                isSubmitting = false;
                deleteBtn.disabled = false;
                syncDynamicFields();
                showToast(err?.message || 'Error al borrar marcación');
              }
            },
          });
        };
      }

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

      syncDynamicFields();
      if (!gpsState.coords) {
        canAutoWarmGpsOnModalOpen().then((allowWarm) => {
          if (allowWarm && !isModalClosed && !gpsState.coords) {
            triggerPdGps(false);
          }
        });
      }
      const submitPastAttendance = async (coords) => {
        const dk = body.querySelector('#pd-date').value;
        if (!dk) return showToast('Selecciona la fecha');
        const entryVal = activeWorkType === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#pd-entry')?.value);
        const exitVal = activeWorkType === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#pd-exit')?.value);
        if (activeWorkType !== 'CASA' && !entryVal && !exitVal) {
          return showToast('Ingresa al menos hora de entrada o de salida.');
        }
        const soloNow = isSoloLockedFor(activeWorkType);
        const membersList = [...chosen].map((em) => memberMap.get(em) || { email: em, displayName: em.split('@')[0] });
        if (!soloNow && membersList.length === 0) {
          return showToast('Selecciona al menos un integrante con ficha y código.');
        }
        const targetProj = resolveEffectiveProjectForChoice(activeWorkType, activeProject);
        const { approver: targetIsApprover, role: targetRole } = getEffectiveApproverAndRole(targetProj);
        const finalModality =
          activeWorkType === 'PROYECTO' && !isStandaloneAttendanceProjectId(targetProj?.id)
            ? clampModalityForWorkType(activeWorkType, activeModality)
            : 'NORMAL';
        const validLat = coords && typeof coords.latitude === 'number' && Number.isFinite(coords.latitude) ? coords.latitude : null;
        const validLon = coords && typeof coords.longitude === 'number' && Number.isFinite(coords.longitude) ? coords.longitude : null;
        const movedProject =
          !!existingRecord &&
          !!existingRecord.id &&
          !String(existingRecord.id).startsWith('auto_') &&
          !!existingRecord.projectId &&
          existingRecord.projectId !== targetProj.id;
        isSubmitting = true;
        if (submitBtn) {
          submitBtn.disabled = true;
          submitBtn.textContent = 'Guardando…';
        }
        try {
          if (targetIsApprover) {
            await upsertAttendanceBatch({
              project: targetProj,
              members: membersList,
              dateKey: dk,
              displayDate: formatDisplayDate(dk),
              monthKey: dk.slice(0, 7),
              entryTime: entryVal,
              lunchTime: activeWorkType === 'CASA' ? '' : (existingRecord?.lunchTime || ''),
              exitTime: exitVal,
              holiday: false,
              workType: activeWorkType,
              customActivityId: activeCustomActivityId,
              codeCatalog,
              modality: finalModality,
              latitude: validLat,
              longitude: validLon,
              manualTime: false,
              existingRecordsForDate: !movedProject && existingRecord ? [existingRecord] : [],
              knownWorkerProfiles: state.workerProfiles,
            });
            if (movedProject) {
              try {
                await deleteAttendanceRecord(existingRecord.projectId, existingRecord.id);
              } catch {
                // Non-blocking cleanup if old record was already deleted
              }
            }
            showToast(isModifyMode ? 'Fecha actualizada' : 'Fecha anterior guardada');
          } else {
            await submitAttendanceApprovalRequests({
              project: targetProj,
              requestType: isModifyMode && !movedProject ? 'EDIT_ATTENDANCE' : 'PAST_DATE',
              members: membersList,
              workType: activeWorkType,
              customActivityId: activeCustomActivityId,
              codeCatalog,
              modality: finalModality,
              dateKey: dk,
              displayDate: formatDisplayDate(dk),
              monthKey: dk.slice(0, 7),
              entryTime: entryVal,
              lunchTime: activeWorkType === 'CASA' ? '' : (existingRecord?.lunchTime || ''),
              exitTime: exitVal,
              holiday: false,
              latitude: validLat,
              longitude: validLon,
              manualTime: false,
              targetRecordId: !movedProject ? (existingRecord?.id || '') : '',
              originalSummary: existingRecord
                ? `${movedProject ? `Cambio desde ${existingRecord.projectName || 'anterior'} · ` : ''}${existingRecord.entryTime || '--:--'} - ${existingRecord.exitTime || '--:--'}`
                : '',
              requesterRole: targetRole,
              knownWorkerProfiles: state.workerProfiles,
            });
            showToast(
              isModifyMode
                ? 'Solicitud de modificación enviada a Administrativo Gold o Platinum'
                : 'Solicitud de fecha anterior enviada a Administrativo Gold o Platinum'
            );
          }
          close();
        } catch (err) {
          isSubmitting = false;
          syncDynamicFields();
          showToast(err.message);
        }
      };

      body.querySelector('#past-form').onsubmit = async (ev) => {
        ev.preventDefault();
        if (isSubmitting) return;
        const dk = body.querySelector('#pd-date').value;
        if (!dk) return showToast('Selecciona la fecha');
        const entryVal = activeWorkType === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#pd-entry')?.value);
        const exitVal = activeWorkType === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#pd-exit')?.value);
        if (activeWorkType !== 'CASA' && !entryVal && !exitVal) {
          return showToast('Ingresa al menos hora de entrada o de salida.');
        }
        if (!isSoloLockedFor(activeWorkType) && chosen.size === 0) {
          return showToast('Selecciona al menos un integrante con ficha y código.');
        }
        await submitPastAttendance(gpsState.coords || getCachedGpsCoordinates() || null);
      };
    }
  );
}

function openEditAttendanceModal(project, rec, isApprover, myRole, state) {
  const isPlatinum = !!state.capabilities?.isPlatinumEffective;
  const isStandalone = isStandaloneAttendanceProjectId(project.id);
  const isCorpStandalone = project.id === STANDALONE_OFICINA_PROJECT_ID;
  const isBodStandalone = project.id === STANDALONE_BODEGA_PROJECT_ID;
  const isCorpSolo = (!isPlatinum && (isCorpStandalone || rec.workType === 'OFICINA')) || !!state.capabilities?.isCorporateSolo;
  const isBodSolo = (!isPlatinum && isBodStandalone) || !!state.capabilities?.isBodegueroSolo;
  const codeCatalog = normalizeCodeCatalog(state.workspaceCodeCatalog);
  const customActivities = codeCatalog.customActivities || [];
  const markingSettings = normalizeAttendanceMarkingSettings(state.workspaceAttendanceSettings);
  const activeRealProjects = (state.projects || []).filter(
    (p) => p && !p.deleted && !isProjectAttendanceExempt(p) && !isStandaloneAttendanceProjectId(p.id)
  );
  if (project && !isStandalone && !activeRealProjects.some((p) => p.id === project.id)) {
    activeRealProjects.unshift(project);
  }
  const hasRealProjects = activeRealProjects.length > 0;
  const hideProyectoOpt = !isPlatinum && (isStandalone || isCorpSolo || isBodSolo || !hasRealProjects);
  const allowedTypes = isPlatinum
    ? ['PROYECTO', 'BODEGA', 'OFICINA', 'VIAJE', 'CURSO', 'CONGRESO', 'CASA'].filter(
        (k) => k !== 'PROYECTO' || hasRealProjects
      )
    : selectableWorkTypesFor(
        isCorpSolo,
        isBodSolo,
        !hideProyectoOpt,
        markingSettings,
        state.userEmail,
        !!state.capabilities?.isNonCorporateAdmin
      );
  const rawWt = !isPlatinum && isCorpSolo && rec.workType === 'PROYECTO' ? 'OFICINA' : (rec.workType || 'PROYECTO');
  const initialChoice =
    rawWt === 'CUSTOM' && customActivities.some((a) => a.id === rec.customActivityId)
      ? `CUSTOM:${rec.customActivityId}`
      : allowedTypes.includes(rawWt)
      ? rawWt
      : allowedTypes[0];
  const initialRealProjId = !isStandalone ? project.id : (activeRealProjects[0]?.id || '');

  openModal(
    isApprover ? 'Editar asistencia' : 'Solicitar edición',
    `<form id="edit-att-form" class="list-stack">
      <div class="field" style="margin:0;"><label>Categoría / Actividad</label>
        <select class="select" id="ea-wt">
          ${allowedTypes.map((k) => `<option value="${k}" ${initialChoice === k ? 'selected' : ''}>${esc(pillLabelForWorkType(codeCatalog, k))}</option>`).join('')}
          ${customActivities.map((act) => {
            const val = `CUSTOM:${act.id}`;
            return `<option value="${esc(val)}" ${initialChoice === val ? 'selected' : ''}>${esc(act.code ? `${act.code} · ${act.label}` : act.label)}</option>`;
          }).join('')}
        </select>
      </div>
      ${
        hasRealProjects && (!hideProyectoOpt || isPlatinum)
          ? `<div class="field" id="ea-proj-wrap" style="margin:0;display:${initialChoice === 'PROYECTO' ? 'flex' : 'none'};"><label>Proyecto</label>
              <select class="select" id="ea-proj">
                ${activeRealProjects
                  .map(
                    (p) =>
                      `<option value="${esc(p.id)}" ${p.id === initialRealProjId ? 'selected' : ''}>${esc(
                        `${p.code ? `${p.code} · ` : ''}${p.name}`
                      )}</option>`
                  )
                  .join('')}
              </select>
            </div>`
          : ''
      }
      ${
        !hideProyectoOpt
          ? `<div class="field" id="ea-mod-wrap" style="margin:0;display:${initialChoice === 'PROYECTO' ? 'flex' : 'none'};"><label>Modalidad</label>
              <select class="select" id="ea-mod">
                <option value="NORMAL" ${rec.modality !== 'STANDBY' ? 'selected' : ''}>Normal</option>
                <option value="STANDBY" ${rec.modality === 'STANDBY' ? 'selected' : ''}>Standby</option>
              </select>
            </div>`
          : ''
      }
      <div class="att-modal-time-grid" id="ea-times-wrap" style="display:${initialChoice === 'CASA' ? 'none' : 'grid'};">
        <label class="att-modal-time-card is-entry">
          <span class="att-modal-time-kicker">➔ Ingreso</span>
          <input type="time" id="ea-entry" value="${esc(rec.entryTime || '')}" />
        </label>
        <label class="att-modal-time-card is-exit">
          <span class="att-modal-time-kicker">⇠ Salida</span>
          <input type="time" id="ea-exit" value="${esc(rec.exitTime || '')}" />
        </label>
      </div>
      <div class="grid-2">
        <div class="field" style="margin:0;"><label>Almuerzo</label><input class="input" type="time" id="ea-lunch" value="${esc(rec.lunchTime || '')}" /></div>
        <div class="field" style="margin:0;"><label>Nota</label><input class="input" id="ea-note" value="${esc(rec.note || '')}" /></div>
      </div>
      <button class="btn btn-primary btn-block" type="submit">${isApprover ? 'Guardar cambios' : 'Enviar solicitud'}</button>
      ${
        isPlatinum && rec.id && !String(rec.id).startsWith('auto_')
          ? `<button type="button" class="btn btn-danger btn-block" id="ea-delete-btn">🗑️ Borrar marcación</button>`
          : ''
      }
    </form>`,
    (body, close) => {
      const wtEl = body.querySelector('#ea-wt');
      const projWrap = body.querySelector('#ea-proj-wrap');
      const projEl = body.querySelector('#ea-proj');
      const modWrap = body.querySelector('#ea-mod-wrap');
      const timesWrap = body.querySelector('#ea-times-wrap');
      wtEl.onchange = () => {
        if (projWrap) projWrap.style.display = wtEl.value === 'PROYECTO' ? 'flex' : 'none';
        if (modWrap) modWrap.style.display = wtEl.value === 'PROYECTO' ? 'flex' : 'none';
        if (timesWrap) timesWrap.style.display = wtEl.value === 'CASA' ? 'none' : 'grid';
      };
      body.querySelector('#ea-delete-btn')?.addEventListener('click', () => {
        openOverlayAlert({
          title: 'Borrar marcación',
          message: `¿Eliminar la marcación de ${rec.userName || rec.userEmail} del ${rec.displayDate || formatDisplayDate(rec.dateKey)}?`,
          confirmText: 'Borrar',
          cancelText: 'Cancelar',
          danger: true,
          onConfirm: async () => {
            try {
              await deleteAttendanceRecord(rec.projectId, rec.id);
              showToast('Marcación eliminada');
              close();
            } catch (err) {
              showToast(err?.message || 'Error al borrar marcación');
            }
          },
        });
      });
      body.querySelector('#edit-att-form').onsubmit = async (ev) => {
        ev.preventDefault();
        const { workType: wt, customActivityId: customId } = parseWtChoice(wtEl.value);
        const entryVal = wt === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#ea-entry').value);
        const lunchVal = wt === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#ea-lunch').value);
        const exitVal = wt === 'CASA' ? '' : normalizeTimeHhMm(body.querySelector('#ea-exit').value);
        if (wt !== 'CASA' && !entryVal && !exitVal && !lunchVal) {
          return showToast('Ingresa al menos hora de entrada, salida o colación.');
        }
        const selectedRealProj = projEl ? activeRealProjects.find((p) => p.id === projEl.value) : null;
        const targetProj = wt === 'PROYECTO' && selectedRealProj ? selectedRealProj : project;
        const movedProject = targetProj.id !== rec.projectId;
        const modSel = body.querySelector('#ea-mod');
        const mod = isStandaloneAttendanceProjectId(targetProj.id)
          ? 'NORMAL'
          : clampModalityForWorkType(wt, modSel ? modSel.value : 'NORMAL');
        try {
          if (isApprover || isPlatinum) {
            await upsertAttendanceBatch({
              project: targetProj,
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
              existingRecordsForDate: movedProject ? [] : [rec],
              knownWorkerProfiles: state.workerProfiles,
            });
            if (movedProject && rec.id) {
              try {
                await deleteAttendanceRecord(rec.projectId, rec.id);
              } catch {
                // Non-blocking cleanup
              }
            }
            showToast('Asistencia actualizada');
          } else {
            await submitAttendanceApprovalRequests({
              project: targetProj,
              requestType: movedProject ? 'PAST_DATE' : 'EDIT_ATTENDANCE',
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
              targetRecordId: movedProject ? '' : rec.id,
              originalSummary: `${movedProject ? `Cambio desde ${rec.projectName || 'anterior'} · ` : ''}${rec.entryTime || '--:--'} - ${rec.exitTime || '--:--'}`,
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

function openGeneralAttendanceSettingsModal({
  initialProject,
  allProjects = [],
  workspaceSchedules = {},
  workspaceAttendanceSettings = defaultAttendanceMarkingSettings(),
  codeCatalog = null,
  workerProfiles = [],
  canEdit = false,
}) {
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
  const initPol = buildPolicyState(currentProj);
  let workingSettings = normalizeAttendanceMarkingSettings(workspaceAttendanceSettings);
  let selectedProfileEmail = '__ALL__';
  const eligibleProfiles = (() => {
    const seen = new Set();
    const list = [];
    for (const wp of workerProfiles || []) {
      const em = normalizeEmail(wp?.email);
      if (!em || seen.has(em)) continue;
      seen.add(em);
      list.push({
        email: em,
        displayName: wp.displayName || em.split('@')[0],
        photoUrl: wp.photoUrl || '',
      });
    }
    return list.sort((a, b) => a.displayName.localeCompare(b.displayName));
  })();
  let activeTab = 'marking';

  const statusColorFor = (vals) => {
    const count =
      (vals.showViaje ? 1 : 0) +
      (vals.showCongreso ? 1 : 0) +
      (vals.showCurso ? 1 : 0) +
      (vals.showOficina !== false ? 1 : 0);
    if (count === 4) return '#15803d';
    if (count === 0) return '#64748b';
    return '#d97706';
  };
  const currentToggleValues = () =>
    selectedProfileEmail === '__ALL__'
      ? {
          showViaje: workingSettings.showViaje,
          showCongreso: workingSettings.showCongreso,
          showCurso: workingSettings.showCurso,
          showOficina: workingSettings.showOficina !== false,
        }
      : resolveMarkingSettingsForUser(workingSettings, selectedProfileEmail);

  openModal(
    'Ajustes generales asistencias',
    `<div>
      <div class="tab-row">
        <button type="button" class="tab-pill is-active" data-gs-tab="marking">Marcado</button>
        <button type="button" class="tab-pill" data-gs-tab="schedule">Horario</button>
      </div>

      <form id="gs-marking-form" class="list-stack">
        <div class="marking-profile-strip" id="gs-profile-strip"></div>
        <div id="gs-selected-label" style="font-size:13px;font-weight:800;color:var(--primary);"></div>
        <label class="gs-switch-row ${currentToggleValues().showViaje ? 'is-active' : ''}">
          <span style="display:flex;align-items:center;gap:8px;min-width:0;">
            <span class="gs-code-badge">${esc(codeForWorkType(codeCatalog, 'VIAJE') || '003')}</span>
            <strong style="font-size:13.5px;">${esc(labelForWorkType(codeCatalog, 'VIAJE'))}</strong>
          </span>
          <span class="gs-switch-control">
            <input type="checkbox" class="gs-switch-input" id="gs-show-viaje" ${canEdit ? '' : 'disabled'} />
            <span class="gs-switch-track" aria-hidden="true"></span>
          </span>
        </label>
        <label class="gs-switch-row ${currentToggleValues().showCongreso ? 'is-active' : ''}">
          <span style="display:flex;align-items:center;gap:8px;min-width:0;">
            <span class="gs-code-badge">${esc(codeForWorkType(codeCatalog, 'CONGRESO') || '006')}</span>
            <strong style="font-size:13.5px;">${esc(labelForWorkType(codeCatalog, 'CONGRESO'))}</strong>
          </span>
          <span class="gs-switch-control">
            <input type="checkbox" class="gs-switch-input" id="gs-show-congreso" ${canEdit ? '' : 'disabled'} />
            <span class="gs-switch-track" aria-hidden="true"></span>
          </span>
        </label>
        <label class="gs-switch-row ${currentToggleValues().showCurso ? 'is-active' : ''}">
          <span style="display:flex;align-items:center;gap:8px;min-width:0;">
            <span class="gs-code-badge">${esc(codeForWorkType(codeCatalog, 'CURSO') || '004')}</span>
            <strong style="font-size:13.5px;">${esc(labelForWorkType(codeCatalog, 'CURSO'))}</strong>
          </span>
          <span class="gs-switch-control">
            <input type="checkbox" class="gs-switch-input" id="gs-show-curso" ${canEdit ? '' : 'disabled'} />
            <span class="gs-switch-track" aria-hidden="true"></span>
          </span>
        </label>
        <label class="gs-switch-row ${currentToggleValues().showOficina ? 'is-active' : ''}">
          <span style="display:flex;align-items:center;gap:8px;min-width:0;">
            <span class="gs-code-badge">${esc(codeForWorkType(codeCatalog, 'OFICINA') || '005')}</span>
            <strong style="font-size:13.5px;">${esc(labelForWorkType(codeCatalog, 'OFICINA'))} (Admin · Gold · Platinum)</strong>
          </span>
          <span class="gs-switch-control">
            <input type="checkbox" class="gs-switch-input" id="gs-show-oficina" ${canEdit ? '' : 'disabled'} />
            <span class="gs-switch-track" aria-hidden="true"></span>
          </span>
        </label>
        ${
          canEdit
            ? `<button class="btn btn-danger btn-block" type="button" id="gs-disable-all-btn">Desactivar para todos</button>
               <button class="btn btn-primary btn-block" type="submit" id="gs-marking-save">Guardar</button>`
            : `<div class="att-modal-notice is-warn">🔒 Solo Gold / Platinum</div>`
        }
      </form>

      <form id="sched-form" style="display:none;">
        <div class="field"><label>Destino</label>
          <select class="select" id="sc-project">
            ${targets.map((p) => `<option value="${esc(p.id)}" ${p.id === currentProj.id ? 'selected' : ''}>${p.code ? `${esc(p.code)} · ` : ''}${esc(p.name)}</option>`).join('')}
          </select>
        </div>
        <div class="grid-2">
          <div class="field"><label>Lunes a Jueves</label><input class="input" id="sc-mon" value="${esc(initPol.monWindow || '08:00-18:00')}" /></div>
          <div class="field"><label>Viernes</label><input class="input" id="sc-fri" value="${esc(initPol.friWindow || '08:00-13:00')}" /></div>
        </div>
        <div class="grid-2">
          <div class="field"><label>Sábado</label><input class="input" id="sc-sat" value="${esc(!initPol.saturday50 && !initPol.saturday100 ? (initPol.satWindow || '') : '')}" placeholder="Sin horario" /></div>
          <div class="field"><label>Domingo</label><input class="input" id="sc-sun" value="${esc(!initPol.sunday50 && !initPol.sunday100 ? (initPol.sunWindow || '') : '')}" placeholder="Sin horario" /></div>
        </div>
        <button class="btn btn-primary btn-block" type="submit">Guardar horario</button>
      </form>
    </div>`,
    (body, close) => {
      const markingForm = body.querySelector('#gs-marking-form');
      const schedForm = body.querySelector('#sched-form');
      const tabBtns = body.querySelectorAll('[data-gs-tab]');
      const stripEl = body.querySelector('#gs-profile-strip');
      const selectedLabelEl = body.querySelector('#gs-selected-label');
      const viajeCb = body.querySelector('#gs-show-viaje');
      const congresoCb = body.querySelector('#gs-show-congreso');
      const cursoCb = body.querySelector('#gs-show-curso');
      const oficinaCb = body.querySelector('#gs-show-oficina');
      const disableAllBtn = body.querySelector('#gs-disable-all-btn');

      const syncMarkingUi = () => {
        if (stripEl) {
          const allDot = statusColorFor(workingSettings);
          const allBtnHtml = `<button type="button" class="marking-profile-btn${selectedProfileEmail === '__ALL__' ? ' is-selected' : ''}" data-gs-profile="__ALL__">
            <span class="marking-profile-dot" style="background:${allDot};"></span>
            <span class="avatar" style="background:var(--primary);color:var(--on-primary);">👥</span>
            <span class="marking-profile-name">Todos</span>
          </button>`;
          const profHtml = eligibleProfiles
            .map((p) => {
              const vals = resolveMarkingSettingsForUser(workingSettings, p.email);
              const dot = statusColorFor(vals);
              return `<button type="button" class="marking-profile-btn${selectedProfileEmail === p.email ? ' is-selected' : ''}" data-gs-profile="${esc(p.email)}" title="${esc(p.displayName)}">
                <span class="marking-profile-dot" style="background:${dot};"></span>
                ${renderAvatar(p.photoUrl, p.displayName, false)}
                <span class="marking-profile-name">${esc(p.displayName.split(' ')[0] || p.displayName)}</span>
              </button>`;
            })
            .join('');
          stripEl.innerHTML = allBtnHtml + profHtml;
          stripEl.querySelectorAll('[data-gs-profile]').forEach((el) => {
            el.onclick = () => {
              selectedProfileEmail = el.dataset.gsProfile || '__ALL__';
              syncMarkingUi();
            };
          });
        }
        const vals = currentToggleValues();
        if (viajeCb) {
          viajeCb.checked = !!vals.showViaje;
          viajeCb.closest('.gs-switch-row')?.classList.toggle('is-active', !!vals.showViaje);
        }
        if (congresoCb) {
          congresoCb.checked = !!vals.showCongreso;
          congresoCb.closest('.gs-switch-row')?.classList.toggle('is-active', !!vals.showCongreso);
        }
        if (cursoCb) {
          cursoCb.checked = !!vals.showCurso;
          cursoCb.closest('.gs-switch-row')?.classList.toggle('is-active', !!vals.showCurso);
        }
        if (oficinaCb) {
          oficinaCb.checked = vals.showOficina !== false;
          oficinaCb.closest('.gs-switch-row')?.classList.toggle('is-active', vals.showOficina !== false);
        }
        if (selectedLabelEl) {
          if (selectedProfileEmail === '__ALL__') {
            selectedLabelEl.textContent = 'Editando: Configuración general (Todos)';
          } else {
            const prof = eligibleProfiles.find((p) => p.email === selectedProfileEmail);
            selectedLabelEl.textContent = `Editando: ${prof?.displayName || selectedProfileEmail}`;
          }
        }
      };

      const applyToggleChange = (field, checked) => {
        if (!canEdit) return;
        if (selectedProfileEmail === '__ALL__') {
          workingSettings = applyGlobalMarkingFieldSetting(workingSettings, field, checked);
        } else {
          const prevUser = resolveMarkingSettingsForUser(workingSettings, selectedProfileEmail);
          workingSettings = {
            ...workingSettings,
            userSettings: {
              ...(workingSettings.userSettings || {}),
              [selectedProfileEmail]: {
                ...prevUser,
                [field]: checked,
              },
            },
          };
        }
        syncMarkingUi();
      };

      viajeCb?.addEventListener('change', () => applyToggleChange('showViaje', !!viajeCb.checked));
      congresoCb?.addEventListener('change', () => applyToggleChange('showCongreso', !!congresoCb.checked));
      cursoCb?.addEventListener('change', () => applyToggleChange('showCurso', !!cursoCb.checked));
      oficinaCb?.addEventListener('change', () => applyToggleChange('showOficina', !!oficinaCb.checked));
      disableAllBtn?.addEventListener('click', () => {
        if (!canEdit) return;
        workingSettings = disableMarkingSettingsForAll(
          workingSettings,
          eligibleProfiles.map((p) => p.email)
        );
        syncMarkingUi();
        showToast('Viaje, Congreso, Curso y Oficina desactivados para todos. Pulsa Guardar.');
      });

      syncMarkingUi();

      const syncTabs = () => {
        tabBtns.forEach((b) => b.classList.toggle('is-active', b.dataset.gsTab === activeTab));
        if (markingForm) markingForm.style.display = activeTab === 'marking' ? 'flex' : 'none';
        if (schedForm) schedForm.style.display = activeTab === 'schedule' ? 'block' : 'none';
      };
      tabBtns.forEach((b) => {
        b.onclick = () => {
          activeTab = b.dataset.gsTab || 'marking';
          syncTabs();
        };
      });

      if (markingForm) {
        markingForm.onsubmit = async (ev) => {
          ev.preventDefault();
          if (!canEdit) return;
          const btn = body.querySelector('#gs-marking-save');
          if (btn) {
            btn.disabled = true;
            btn.textContent = 'Guardando…';
          }
          try {
            await updateWorkspaceAttendanceSettings(workingSettings, allProjects);
            close();
            showToast('Ajustes de marcado guardados');
          } catch (err) {
            showToast(err.message || 'No se pudieron guardar los ajustes');
            if (btn) {
              btn.disabled = false;
              btn.textContent = 'Guardar ajustes de marcado';
            }
          }
        };
      }

      const projSelect = body.querySelector('#sc-project');
      const monInput = body.querySelector('#sc-mon');
      const friInput = body.querySelector('#sc-fri');
      const satInput = body.querySelector('#sc-sat');
      const sunInput = body.querySelector('#sc-sun');

      if (projSelect) {
        projSelect.onchange = () => {
          currentProj = targets.find((p) => p.id === projSelect.value) || currentProj;
          const p = buildPolicyState(currentProj);
          monInput.value = p.monWindow || '08:00-18:00';
          friInput.value = p.friWindow || '08:00-13:00';
          if (satInput) satInput.value = !p.saturday50 && !p.saturday100 ? (p.satWindow || '') : '';
          if (sunInput) sunInput.value = !p.sunday50 && !p.sunday100 ? (p.sunWindow || '') : '';
        };
      }
      if (schedForm) {
        schedForm.onsubmit = async (ev) => {
          ev.preventDefault();
          const pol = buildPolicyState(currentProj);
          const ljWin = monInput.value.trim();
          const friWin = friInput.value.trim();
          const satWin = String(satInput?.value || '').trim();
          const sunWin = String(sunInput?.value || '').trim();
          const spanMinutes = (w, def) => {
            const pts = String(w || '').trim().split('-');
            const s = parseTimeToMinutes(pts[0]);
            const e = parseTimeToMinutes(pts[1]);
            return s != null && e != null && e > s ? e - s : def;
          };
          const ljMins = spanMinutes(ljWin, 600);
          const friMins = spanMinutes(friWin, 300);
          const satMins = satWin ? spanMinutes(satWin, 300) : 0;
          const sunMins = sunWin ? spanMinutes(sunWin, 300) : 0;
          const nextPolicy = {
            ...pol,
            useDailySchedule: true,
            monWindow: ljWin,
            tueWindow: ljWin,
            wedWindow: ljWin,
            thuWindow: ljWin,
            friWindow: friWin,
            satWindow: satWin,
            sunWindow: sunWin,
            monMinutes: ljMins,
            tueMinutes: ljMins,
            wedMinutes: ljMins,
            thuMinutes: ljMins,
            friMinutes: friMins,
            satMinutes: satMins,
            sunMinutes: sunMins,
            saturday50: !satWin,
            sunday50: !sunWin,
            saturday100: false,
            sunday100: false,
            holiday100: false,
          };
          try {
            if (isStandaloneAttendanceProjectId(currentProj.id)) {
              await updateWorkspaceSchedulePolicy(currentProj.id, nextPolicy, allProjects);
            } else {
              await updateProjectOvertimePolicy(currentProj.id, nextPolicy);
            }
            close();
            showToast(`Horario guardado (${currentProj.name})`);
          } catch (err) {
            showToast(err.message);
          }
        };
      }
    }
  );
}
