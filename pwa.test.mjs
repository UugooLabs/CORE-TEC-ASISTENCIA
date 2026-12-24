import test from 'node:test';
import assert from 'node:assert/strict';
import {
  APPROVAL_RESOLUTION_STATUS,
  autoMatchConsumableLineToInventory,
  clampModalityForWorkType,
  computeEffectiveCapabilities,
  computeRecordOvertimeMap,
  countPendingSyncWrites,
  defaultAttendanceMarkingSettings,
  disableMarkingSettingsForAll,
  buildAttendanceWhatsAppMessage,
  buildInventoryItemGroups,
  enqueuePendingApprovalAction,
  evaluateAttendanceRemindersForDay,
  filterProjectTasksForUi,
  formatMonthTitleEs,
  getPendingApprovalQueue,
  isWorkTypeEnabledBySettings,
  normalizeAttendanceMarkingSettings,
  normalizePolicy,
  normalizeReminderConfig,
  normalizeTimeHhMm,
  parseTimeToMinutes,
  pastSelectableTypesFor,
  removePendingApprovalAction,
  resolveAttendanceApproverDisplay,
  EXPENSE_AUTHORIZATION_STATUSES,
  EXPENSE_CATEGORIES,
  buildExpenseReportEmailBody,
  buildExpenseReportEmailSubject,
  computeExpenseReportTotals,
  deduplicateExpenseAuthorizations,
  normalizeExpenseAuthorization,
  normalizeWorkspaceExpenseSettings,
  resolveConsumableAssignableScope,
  resolveEffectiveAuthorizationForReport,
  resolveExpenseSuperiorCandidates,
  resolvedConsumableEntryAssignedLabels,
  resolvedConsumableLineAssignedStages,
  resolveQueuedApprovalCollision,
  selectableWorkTypesFor,
  sortHoistTasksBySecondDateDesc,
} from './public/js/models.js';
import {
  CLIENT_STORAGE_THRESHOLD_BYTES,
  OFFLINE_SAVED_NOTICE,
  formatDispatchDateTimeExact,
  generateUniqueDispatchId,
  renderDispatchStatusHtml,
  resolveEffectiveDispatchDisplay,
  shouldUseStorageFallback,
  stampCorrelativeCornerBadgeOnCanvas,
} from './public/js/outbox-dispatch.js';
import {
  buildExpenseReportWorkbookUint8Array,
  decodePngDataUrlToBytes,
} from './public/js/expense-report-excel.js';
import { parseInventoryExcelBuffer } from './public/js/inventory-excel.js';
import {
  clearCachedGpsCoordinates,
  getCachedGpsCoordinates,
  isValidGpsCoords,
  requestLiveGpsFix,
} from './public/js/ui-helpers.js';
import {
  buildFirestoreSnapshotPayload,
  buildPortableBackupBundle,
  parseFirestoreSnapshot,
  parsePortableBackupJson,
  summarizeBackupBundle,
} from './public/js/backup.js';
import { buildWorkbookUint8Array } from './public/js/xlsx-exporter.js';
import {
  buildHoistEmailReport,
  buildProjectEmailReport,
  defaultCleaningNextSelection,
  defaultRepairNextSelection,
  formatNextWorkPhrase,
  parseEmailList,
  resolveLatestHoistWorkDate,
  resolveLatestProjectWorkDate,
  resolveLegacyCompletedStages,
  resolvePendingNextCandidates,
  stageSelectionKey,
  suggestNextHoistWorkDate,
} from './public/js/hoist-report.js';

test('Standby is allowed only for PROYECTO and clamped otherwise', () => {
  assert.equal(clampModalityForWorkType('PROYECTO', 'STANDBY'), 'STANDBY');
  assert.equal(clampModalityForWorkType('BODEGA', 'STANDBY'), 'NORMAL');
  assert.equal(clampModalityForWorkType('VIAJE', 'STANDBY'), 'NORMAL');
  assert.equal(clampModalityForWorkType('CASA', 'STANDBY'), 'NORMAL');
});

test('Corporate admin cannot see Projects or approve attendance requests', () => {
  const projects = [
    {
      id: 'p1',
      ownerId: 'owner_uid',
      ownerEmail: 'owner@acme.com',
      adminEmails: ['owner@acme.com', 'corp@acme.com'],
      adminTiers: { 'owner@acme.com': 'PLATINUM', 'corp@acme.com': 'CORPORATE' },
      memberEmails: ['owner@acme.com', 'corp@acme.com'],
      deleted: false,
    },
  ];
  const corpCaps = computeEffectiveCapabilities(projects, [], 'corp@acme.com', 'corp_uid', null);
  assert.equal(corpCaps.effectiveAdminTier, 'CORPORATE');
  assert.equal(corpCaps.canSeeProjectsTab, false);
  assert.equal(corpCaps.canApproveAllAttendanceRequests, false);
  assert.equal(corpCaps.canApproveSupervisorInbox, false);

  const platCaps = computeEffectiveCapabilities(projects, [], 'owner@acme.com', 'owner_uid', null);
  assert.equal(platCaps.isRealPlatinum, true);
  assert.equal(platCaps.canRotateRoles, true);
  assert.equal(platCaps.canSeeProjectsTab, true);
  assert.equal(platCaps.canApproveAllAttendanceRequests, true);
});

test('Excel exporter creates valid PK zip containing Aprobaciones Supervisor sheet', () => {
  const bytes = buildWorkbookUint8Array({
    records: [
      {
        id: 'r1',
        projectId: 'p1',
        projectName: 'Parque Norte',
        projectCode: 'P-01',
        userId: 'u1',
        userEmail: 'tec@acme.com',
        userName: 'Carlos',
        workType: 'PROYECTO',
        modality: 'STANDBY',
        dateKey: '2026-12-02',
        displayDate: '02/12/2026',
        monthKey: '2026-12',
        entryTime: '08:00',
        lunchTime: '12:00',
        exitTime: '18:00',
        holiday: false,
      },
    ],
    projects: [{ id: 'p1', name: 'Parque Norte', code: 'P-01', deleted: false, memberProfiles: [] }],
    approvalRequests: [
      {
        id: 'req1',
        projectId: 'p1',
        projectName: 'Parque Norte',
        projectCode: 'P-01',
        requestType: 'PAST_DATE',
        status: 'REJECTED',
        requesterEmail: 'tec@acme.com',
        requesterName: 'Carlos',
        requesterRole: 'EDITOR',
        targetUserEmail: 'tec@acme.com',
        targetUserName: 'Carlos',
        workType: 'BODEGA',
        modality: 'STANDBY',
        dateKey: '2026-12-01',
        displayDate: '01/12/2026',
        monthKey: '2026-12',
        entryTime: '08:00',
        lunchTime: '',
        exitTime: '17:00',
        resolvedByEmail: 'sup@acme.com',
        resolvedByName: 'Luis Sup',
        resolvedByRole: 'SUPERVISOR',
        resolutionNote: 'Horario no coincide',
        resolvedAtMillis: 1764800000000,
      },
    ],
    asOfDateKey: '2026-12-04',
  });

  // PK ZIP magic header
  assert.equal(bytes[0], 0x50);
  assert.equal(bytes[1], 0x4b);
  const text = Buffer.from(bytes).toString('utf8');
  assert.ok(text.includes('Aprobaciones Supervisor'));
  assert.ok(text.includes('Luis Sup'));
  assert.ok(text.includes('Horario no coincide'));
  assert.ok(text.includes('xl/workbook.xml'));
});

test('WhatsApp message includes Google Maps link and clamped modality', () => {
  const msg = buildAttendanceWhatsAppMessage({
    isEntry: true,
    projectName: 'Parque Norte',
    displayDate: '04/12/2026',
    timeHhMm: '08:00',
    members: [{ email: 'a@b.com', displayName: 'Ana' }],
    workType: 'BODEGA',
    modality: 'STANDBY',
    latitude: -34.603722,
    longitude: -58.381592,
  });
  assert.ok(msg.includes('Código: 002'));
  assert.ok(msg.includes('Modalidad: Normal'));
  assert.ok(msg.includes('https://maps.google.com/?q=-34.603722,-58.381592'));
});

test('Portable backup bundle round-trips tasks, attendance, crews, worker profiles and clamps Standby', () => {
  const bundle = buildPortableBackupBundle({
    projects: [
      {
        id: 'proj_1234',
        name: 'Parque Chiloé',
        code: 'PCH-01',
        siteName: 'Chiloé',
        projectType: 'POLIPASTO',
        overtimePolicy: { useDailySchedule: true, weeklyStandardHours: 45, holiday100: true },
        crewRoster: [{ email: 'ana@acme.com', displayName: 'Ana' }],
      },
      { id: 'proj_deleted', name: 'Eliminado', deleted: true },
    ],
    tasksByProject: {
      proj_1234: [
        { id: 't1', title: 'WTG 01', progressPercent: 100, firstPartDate: '01/12/2026', secondPartDate: '02/12/2026', hoistResult: 'CERTIFICADO' },
      ],
    },
    attendanceByProject: {
      proj_1234: [
        {
          id: 'att1',
          userEmail: 'ana@acme.com',
          userName: 'Ana',
          workType: 'BODEGA',
          modality: 'STANDBY', // Must be clamped to NORMAL!
          dateKey: '2026-12-03',
          displayDate: '03/12/2026',
          monthKey: '2026-12',
          entryTime: '08:00',
          lunchTime: '13:00',
          exitTime: '17:00',
        },
      ],
    },
    crewsByProject: {
      proj_1234: [{ id: 'crew1', name: 'Cuadrilla A', members: [{ email: 'ana@acme.com', displayName: 'Ana' }] }],
    },
    workerProfiles: [
      { email: 'ana@acme.com', displayName: 'Ana', role: 'SUPERVISOR', adminTier: 'NORMAL', irataLevel: 'L2' },
    ],
    exportedByEmail: 'admin@acme.com',
  });

  const json = JSON.stringify(bundle);
  const parsed = parsePortableBackupJson(json);
  const summary = summarizeBackupBundle(parsed);

  assert.equal(summary.projectCount, 1);
  assert.equal(summary.taskCount, 1);
  assert.equal(summary.attendanceCount, 1);
  assert.equal(summary.crewCount, 1);
  assert.equal(summary.workerProfileCount, 1);
  assert.equal(parsed.projects[0].attendance[0].modality, 'NORMAL');
  assert.equal(parsed.projects[0].overtimePolicy.useDailySchedule, true);

  const snapPayload = buildFirestoreSnapshotPayload(parsed.projects[0], parsed.workerProfiles);
  const restored = parseFirestoreSnapshot(snapPayload.originalProjectId, snapPayload.projectData, snapPayload.tasksData);
  assert.equal(restored.projects[0].name, 'Parque Chiloé');
  assert.equal(restored.projects[0].attendance[0].lunchTime, '13:00');
  assert.equal(restored.workerProfiles[0].irataLevel, 'L2');
});

test('Hoist report generator detects latest work date, Friday->Monday shift, filters completed turbines and appends observations', () => {
  const tasks = [
    { id: 't32', title: 'WTG A32', sortOrder: 1, firstPartDate: '18/11/2026', secondPartDate: '19/11/2026', hoistResult: 'CERTIFICADO', progressPercent: 100 },
    { id: 't31', title: 'WTG A31', sortOrder: 2, firstPartDate: '19/11/2026', secondPartDate: '19/11/2026', hoistResult: 'CERTIFICADO', progressPercent: 100 },
    { id: 't25', title: 'WTG A25', sortOrder: 3, firstPartDate: '19/11/2026', secondPartDate: '', progressPercent: 50, observation: 'Peso patrón queda en plataforma de WTG A25 en zona segura.' },
    { id: 't27', title: 'WTG A27', sortOrder: 4, progressPercent: 0 },
    { id: 't23', title: 'WTG A23', sortOrder: 5, progressPercent: 0 },
  ];
  assert.equal(resolveLatestHoistWorkDate(tasks, '25/11/2026'), '19/11/2026');
  assert.equal(suggestNextHoistWorkDate('19/11/2026'), '20/11/2026');
  assert.equal(suggestNextHoistWorkDate('20/11/2026'), '23/11/2026');
  assert.equal(formatNextWorkPhrase('20/11/2026', '23/11/2026'), 'el lunes 23/11/26');

  const pending = resolvePendingNextCandidates(tasks);
  assert.deepEqual(pending.map((t) => t.id), ['t25', 't27', 't23']);

  const report = buildHoistEmailReport({
    managerName: 'Exequiel',
    year: 2026,
    progressPercentText: '16.7%',
    workDateDdMmYyyy: '19/11/2026',
    tasks,
    nextDateDdMmYyyy: '20/11/2026',
    selectedNextTaskIds: ['t25', 't27', 't23'],
    extraManualObservations: 'Acceso revisado.',
  });

  assert.equal(report.subject, 'Reporte diario de Avance - Certificación Anual de Polipastos 2026');
  assert.ok(!report.subject.startsWith('RE:'));
  assert.ok(report.body.includes('Buenas tardes Exequiel:'));
  assert.ok(report.body.includes('Trabajos realizados el día jueves 19/11/26'));
  assert.ok(report.body.includes('• Se finaliza certificación de polipasto en WTG A32.'));
  assert.ok(report.body.includes('• Se realiza certificación de polipasto en WTG A31.'));
  assert.ok(report.body.includes('• Se inicia certificación de polipasto en WTG A25 (avance al 50%).'));
  assert.ok(report.body.includes('Trabajos a realizar mañana viernes 20/11/26.'));
  assert.ok(report.body.includes('• Término de certificación de polipasto en WTG A25.'));
  assert.ok(report.body.includes('• Trabajos de certificación de polipasto en WTG A27 y WTG A23.'));
  assert.ok(report.body.includes('• Peso patrón queda en plataforma de WTG A25 en zona segura.'));
  assert.ok(report.body.includes('• Acceso revisado.'));
  assert.ok(report.htmlBody.includes('<u><b>Trabajos realizados el día jueves 19/11/26</b></u>'));
  assert.ok(report.htmlBody.includes('<ul '));
  assert.ok(report.htmlBody.includes('Avance total 16.7%.</span>'));
  assert.deepEqual(
    parseEmailList('exequiel.gonzalez@aes.com; wberger@core-tec.cl, a@gmail.com'),
    ['exequiel.gonzalez@aes.com', 'wberger@core-tec.cl', 'a@gmail.com']
  );
});

test('Cleaning report formats completed parts, saved procedures, and prioritizes missing parts on partial turbines', () => {
  const tasks = [
    {
      id: 'c1',
      title: 'WTG 16',
      sortOrder: 1,
      stages: [
        { stageId: 's1', name: 'Nacelle', completed: true, completedDate: '03/12/2026' },
        { stageId: 's2', name: 'Torre', completed: true, completedDate: '03/12/2026' },
      ],
    },
    {
      id: 'c2',
      title: 'WTG 17',
      sortOrder: 2,
      observation: 'Hidrolavadora queda guardada en bodega.',
      stages: [
        { stageId: 's1', name: 'Nacelle', completed: true, completedDate: '03/12/2026' },
        { stageId: 's2', name: 'Buje', completed: false, completedDate: '' },
        { stageId: 's3', name: 'Palas', completed: false, completedDate: '' },
      ],
    },
    {
      id: 'c3',
      title: 'WTG 18',
      sortOrder: 3,
      stages: [
        { stageId: 's1', name: 'Nacelle', completed: false, completedDate: '' },
        { stageId: 's2', name: 'Palas', completed: false, completedDate: '' },
      ],
    },
  ];

  assert.equal(resolveLatestProjectWorkDate('LIMPIEZA', tasks, '04/12/2026'), '03/12/2026');
  const defNext = defaultCleaningNextSelection(tasks);
  assert.deepEqual(defNext, [stageSelectionKey('c2', 's2'), stageSelectionKey('c2', 's3')]);

  const report = buildProjectEmailReport({
    projectType: 'LIMPIEZA',
    projectName: 'Limpieza PEMR',
    siteName: 'PEMR',
    managerName: 'Pablo',
    year: 2026,
    progressPercentText: '44.4%',
    workDateDdMmYyyy: '03/12/2026',
    tasks,
    nextDateDdMmYyyy: '04/12/2026',
    selectedNextStageKeys: [...defNext, stageSelectionKey('c3', 's1'), stageSelectionKey('c3', 's2')],
    selectedTodayProcedures: ['Se realiza inducción de parque.', 'Izaje de materiales'],
    selectedNextProcedures: ['Traslado de hidrolavadora'],
  });

  assert.equal(report.subject, 'Reporte Diario Limpieza de turbinas PEMR 2026.');
  assert.ok(report.body.includes('Avance al 44.4%.'));
  assert.ok(report.body.includes('• Se realiza inducción de parque.'));
  assert.ok(report.body.includes('• Se realiza limpieza completa en WTG 16.'));
  assert.ok(report.body.includes('• Limpieza en WTG 17: Nacelle.'));
  assert.ok(report.body.includes('• Traslado de hidrolavadora.'));
  assert.ok(report.body.includes('• Continuar y finalizar limpieza en WTG 17 (pendiente: Buje y Palas).'));
  assert.ok(report.body.includes('• Comienzo de limpieza en WTG 18.'));
  assert.ok(report.body.includes('• WTG 17: Hidrolavadora queda guardada en bodega.'));
  assert.ok(report.htmlBody.includes('Avance al 44.4%.</span>'));
});

test('Repair report tracks last-day stages, suggests next blade stage, and detects legacy completed stages', () => {
  const tasks = [
    {
      id: 'r1',
      title: 'WTG-A01',
      subtitle: 'Pala B',
      sortOrder: 1,
      stages: [
        { stageId: 'st0', name: 'Inspección inicial', completed: true, completedDate: '' },
        { stageId: 'st1', name: 'Preparación de shell a implantar', completed: true, completedDate: '03/12/2026' },
        { stageId: 'st2', name: 'ajuste del implante (shell) en pala a reparar', completed: false, completedDate: '' },
      ],
    },
  ];

  const legacy = resolveLegacyCompletedStages(tasks);
  assert.equal(legacy.length, 1);
  assert.equal(legacy[0].stage.stageId, 'st0');

  const defNext = defaultRepairNextSelection(tasks);
  assert.deepEqual(defNext, [stageSelectionKey('r1', 'st2')]);

  const report = buildProjectEmailReport({
    projectType: 'REPARACION',
    projectName: 'Reparación',
    siteName: 'Parque Sur',
    managerName: 'Sergio',
    year: 2026,
    progressPercentText: '66.7%',
    workDateDdMmYyyy: '03/12/2026',
    tasks,
    nextDateDdMmYyyy: '04/12/2026',
    selectedNextStageKeys: defNext,
  });

  assert.equal(report.subject, 'Reporte diario de Avance - Reparación de Palas Parque Sur 2026');
  assert.ok(report.body.includes('WTG-A01 (Pala B). Avance aproximado 66.7%.'));
  assert.ok(report.body.includes('• Preparación de shell a implantar.'));
  assert.ok(report.body.includes('• Continuar con ajuste del implante (shell) en pala a reparar.'));
  assert.ok(report.htmlBody.includes('Avance aproximado 66.7%.</span>'));
});

test('Administrador Gold labels replace Normal, unassigned users are locked, and pre-assigned WorkerProfile grants role/tier immediately', async () => {
  const { ADMIN_TIERS, ROLE_PREVIEW_OPTIONS } = await import('./public/js/models.js');
  assert.equal(ADMIN_TIERS.NORMAL.label, 'Administrativo Gold');
  assert.equal(ADMIN_TIERS.NORMAL.shortLabel, 'Gold');
  const goldOpt = ROLE_PREVIEW_OPTIONS.find((o) => o.id === 'ADMIN_NORMAL');
  assert.equal(goldOpt.label, 'Administrativo Gold');
  assert.equal(goldOpt.shortLabel, 'Admin Gold');

  // Unassigned user with 0 projects, 0 fichas, 0 backups cannot access tabs
  const lockedCaps = computeEffectiveCapabilities([], [], 'nuevo@acme.com', 'u_new', null, {
    projectsLoaded: true,
    workerProfilesLoaded: true,
    backups: [],
  });
  assert.equal(lockedCaps.hasWorkspaceAccess, false);
  assert.equal(lockedCaps.canSeeProjectsTab, false);

  // User with a pre-created GOLD Admin WorkerProfile receives access and Gold tier immediately
  const preAssignedCaps = computeEffectiveCapabilities(
    [],
    [{ email: 'gold@acme.com', displayName: 'Gold User', role: 'ADMIN', adminTier: 'NORMAL' }],
    'gold@acme.com',
    'u_gold',
    null,
    { projectsLoaded: true, workerProfilesLoaded: true, backups: [] }
  );
  assert.equal(preAssignedCaps.hasWorkspaceAccess, true);
  assert.equal(preAssignedCaps.effectiveAdminTier, 'NORMAL');
  assert.equal(preAssignedCaps.canSeeProjectsTab, true);
  assert.equal(preAssignedCaps.canApproveAllAttendanceRequests, true);
});

test('Backup bundle preserves shared report contact defaults (manager, recipient, cc)', () => {
  const bundle = buildPortableBackupBundle({
    projects: [
      {
        id: 'p_rep',
        name: 'Parque Reporte',
        code: 'PR-10',
        projectType: 'LIMPIEZA',
        reportManagerName: 'Sergio',
        reportRecipientEmail: 'sergio@cliente.cl',
        reportCcEmails: 'supervisor@core-tec.cl, jefe@core-tec.cl',
      },
    ],
  });
  const parsed = parsePortableBackupJson(JSON.stringify(bundle));
  assert.equal(parsed.projects[0].reportManagerName, 'Sergio');
  assert.equal(parsed.projects[0].reportRecipientEmail, 'sergio@cliente.cl');
  assert.equal(parsed.projects[0].reportCcEmails, 'supervisor@core-tec.cl, jefe@core-tec.cl');

  const snap = buildFirestoreSnapshotPayload(parsed.projects[0], []);
  const restored = parseFirestoreSnapshot(snap.originalProjectId, snap.projectData, snap.tasksData);
  assert.equal(restored.projects[0].reportManagerName, 'Sergio');
  assert.equal(restored.projects[0].reportRecipientEmail, 'sergio@cliente.cl');
  assert.equal(restored.projects[0].reportCcEmails, 'supervisor@core-tec.cl, jefe@core-tec.cl');
});

test('Standalone WorkerProfile updates UI capabilities with 0 projects AND when user already belongs to a project as editor', () => {
  // Case 1: Corporate user with 0 projects -> unlocked via ficha, Projects tab hidden, cannot manage other fichas
  const corpStandalone = computeEffectiveCapabilities(
    [],
    [{ email: 'corp@acme.com', displayName: 'Corp', role: 'ADMIN', adminTier: 'CORPORATE' }],
    'corp@acme.com',
    'u_corp',
    null,
    { projectsLoaded: true, workerProfilesLoaded: true, backups: [] }
  );
  assert.equal(corpStandalone.hasWorkspaceAccess, true);
  assert.equal(corpStandalone.effectiveAdminTier, 'CORPORATE');
  assert.equal(corpStandalone.canSeeProjectsTab, false);
  assert.equal(corpStandalone.canManageWorkerProfiles, false);

  // Case 2: User already in a project as EDITOR whose ficha was updated to SUPERVISOR or CORPORATE without re-adding to project
  const projects = [
    {
      id: 'p1',
      ownerId: 'owner_uid',
      ownerEmail: 'owner@acme.com',
      memberEmails: ['owner@acme.com', 'tech@acme.com'],
      editorEmails: ['owner@acme.com', 'tech@acme.com'],
      adminEmails: ['owner@acme.com'],
      supervisorEmails: [],
      deleted: false,
    },
  ];
  const elevatedSup = computeEffectiveCapabilities(
    projects,
    [{ email: 'tech@acme.com', displayName: 'Tech', role: 'SUPERVISOR', adminTier: 'NORMAL' }],
    'tech@acme.com',
    'u_tech',
    null,
    { projectsLoaded: true, workerProfilesLoaded: true, backups: [] }
  );
  assert.equal(elevatedSup.isAnySupervisorEffective, true);
  assert.equal(elevatedSup.canApproveSupervisorInbox, false);

  const elevatedGold = computeEffectiveCapabilities(
    projects,
    [{ email: 'tech@acme.com', displayName: 'Tech', role: 'ADMIN', adminTier: 'NORMAL' }],
    'tech@acme.com',
    'u_tech',
    null,
    { projectsLoaded: true, workerProfilesLoaded: true, backups: [] }
  );
  assert.equal(elevatedGold.effectiveAdminTier, 'NORMAL');
  assert.equal(elevatedGold.isAnyAdminEffective, true);
  assert.equal(elevatedGold.canManageWorkerProfiles, true);
});

test('normalizeStagesForSave stamps completion date when completed and clears it when unchecked', async () => {
  const { normalizeStagesForSave } = await import('./public/js/models.js');
  const out = normalizeStagesForSave(
    [
      { stageId: 'r1', name: 'Masilla y perfilado', completed: true, completedDate: '' },
      { stageId: 'l1', name: 'Pala A', completed: true, completedDate: '01/12/2026' },
      { stageId: 'l2', name: 'Hub', completed: false, completedDate: '03/12/2026' },
    ],
    '05/12/2026'
  );
  assert.equal(out[0].completedDate, '05/12/2026');
  assert.equal(out[1].completedDate, '01/12/2026');
  assert.equal(out[2].completedDate, '');
});

test('filterMyAndMarkedAttendanceRecords keeps own records plus crew records marked by current user', async () => {
  const { filterMyAndMarkedAttendanceRecords } = await import('./public/js/models.js');
  const recs = [
    { id: 'r_other', userEmail: 'otro@acme.com', userName: 'Otro', markedByEmail: 'jefe@acme.com', dateKey: '2026-12-05', monthKey: '2026-12', entryTime: '08:00' },
    { id: 'r_marked', userEmail: 'colega@acme.com', userName: 'Colega', markedByEmail: 'yo@acme.com', dateKey: '2026-12-05', monthKey: '2026-12', entryTime: '08:00' },
    { id: 'r_own', userEmail: 'yo@acme.com', userName: 'Yo', markedByEmail: 'sup@acme.com', dateKey: '2026-12-05', monthKey: '2026-12', entryTime: '08:00' },
    { id: 'r_old', userEmail: 'yo@acme.com', userName: 'Yo', markedByEmail: 'yo@acme.com', dateKey: '2026-11-28', monthKey: '2026-11', entryTime: '08:00' },
  ];
  const out = filterMyAndMarkedAttendanceRecords(recs, '2026-12', 'yo@acme.com', 'u_yo');
  assert.deepEqual(out.map((r) => r.id), ['r_own', 'r_marked']);
});

test('buildAttendanceMemberDetailGroups separates projects (excluding Invitado and orphan emails), Corporativo, and Bodeguero', async () => {
  const { buildAttendanceMemberDetailGroups, computeEffectiveCapabilities } = await import('./public/js/models.js');
  const projects = [
    {
      id: 'p1',
      name: 'Parque Norte',
      code: '101',
      ownerEmail: 'platinum@acme.com',
      adminEmails: ['platinum@acme.com', 'gold@acme.com', 'corp@acme.com'],
      adminTiers: {
        'platinum@acme.com': 'PLATINUM',
        'gold@acme.com': 'NORMAL',
        'corp@acme.com': 'CORPORATE',
      },
      supervisorEmails: ['sup@acme.com'],
      bodegueroEmails: ['bod@acme.com'],
      editorEmails: ['tec1@acme.com', 'asdrbal1130@gmail.com'],
      memberEmails: ['platinum@acme.com', 'gold@acme.com', 'corp@acme.com', 'sup@acme.com', 'bod@acme.com', 'tec1@acme.com', 'asdrbal1130@gmail.com', 'guest@acme.com'],
      memberProfiles: [{ email: 'asdrbal1130@gmail.com', displayName: 'Christopher Solano' }],
      deleted: false,
    },
    {
      id: 'p2',
      name: 'Parque Sur',
      code: '102',
      ownerEmail: 'platinum@acme.com',
      adminEmails: ['platinum@acme.com'],
      editorEmails: ['tec1@acme.com'],
      memberEmails: ['platinum@acme.com', 'tec1@acme.com'],
      deleted: false,
    },
  ];
  const workerProfiles = [
    { email: 'platinum@acme.com', displayName: 'Ana Platinum', role: 'ADMIN', adminTier: 'PLATINUM' },
    { email: 'gold@acme.com', displayName: 'Carlos Gold', role: 'ADMIN', adminTier: 'NORMAL' },
    { email: 'sup@acme.com', displayName: 'Marco Sup', role: 'SUPERVISOR' },
    { email: 'tec1@acme.com', displayName: 'Pedro Tec', role: 'EDITOR' },
    { email: 'corp@acme.com', displayName: 'Sofia Corp', role: 'ADMIN', adminTier: 'CORPORATE' },
    { email: 'bod@acme.com', displayName: 'Luis Bodega', role: 'BODEGUERO' },
    { email: 'guest@acme.com', displayName: 'Invitado', role: 'VIEWER' },
  ];
  const allRecords = [
    {
      id: 'r1',
      userEmail: 'tec1@acme.com',
      userName: 'Pedro Tec',
      projectId: 'p1',
      projectName: 'Parque Norte',
      dateKey: '2026-12-03',
      monthKey: '2026-12',
      entryTime: '08:00',
      exitTime: '18:00',
    },
    {
      id: 'r_orphan',
      userEmail: 'orphan@acme.com',
      userName: 'Sin Ficha',
      projectId: 'p1',
      projectName: 'Parque Norte',
      dateKey: '2026-12-03',
      monthKey: '2026-12',
      entryTime: '08:00',
      exitTime: '18:00',
    },
  ];
  const { groups } = buildAttendanceMemberDetailGroups({
    projects,
    workerProfiles,
    allRecords,
    monthKey: '2026-12',
    asOfDateKey: '2026-12-05',
  });
  assert.equal(groups.length, 4);
  assert.equal(groups[0].kind, 'PROJECT');
  assert.deepEqual(groups[0].members.map((m) => m.email).sort(), ['gold@acme.com', 'platinum@acme.com', 'sup@acme.com', 'tec1@acme.com']);
  const allEmails = groups.flatMap((g) => g.members.map((m) => m.email));
  assert.equal(allEmails.includes('asdrbal1130@gmail.com'), false);
  assert.equal(allEmails.includes('orphan@acme.com'), false);
  assert.equal(groups[1].kind, 'PROJECT');
  assert.deepEqual(groups[1].members.map((m) => m.email).sort(), ['platinum@acme.com', 'tec1@acme.com']);
  assert.equal(groups[2].kind, 'CORPORATE');
  assert.deepEqual(groups[2].members.map((m) => m.email), ['corp@acme.com']);
  assert.equal(groups[3].kind, 'BODEGUERO');
  assert.deepEqual(groups[3].members.map((m) => m.email), ['bod@acme.com']);

  // Ficha-only technician (migrated email with 0 projects yet) gets workspace access
  const migratedCaps = computeEffectiveCapabilities(
    [],
    [{ email: 'crissolano2405@gmail.com', displayName: 'Christopher Solano', role: 'EDITOR' }],
    'crissolano2405@gmail.com',
    'u_cris',
    null,
    { projectsLoaded: true, workerProfilesLoaded: true }
  );
  assert.equal(migratedCaps.hasWorkspaceAccess, true);
  assert.equal(migratedCaps.selfFicha?.email, 'crissolano2405@gmail.com');
});

test('Requirement #10: gross 45h schedule (colación no resta), OFICINA 005, no CASA in manual pickers, solo flags, Código Usuario in Excel & backup', async () => {
  const {
    WORK_TYPES,
    PAST_WORK_TYPES,
    TODAY_FIXED_WORK_TYPES,
    selectableWorkTypesFor,
    netMinutesFromGrossSpan,
    configuredWeeklyScheduleMinutes,
    defaultOvertimePolicy,
    STANDALONE_OFICINA_PROJECT_ID,
  } = await import('./public/js/models.js');

  assert.equal(WORK_TYPES.OFICINA.fixedCode, '005');
  assert.equal(PAST_WORK_TYPES.includes('CASA'), false);
  assert.equal(TODAY_FIXED_WORK_TYPES.includes('CASA'), false);
  assert.equal(TODAY_FIXED_WORK_TYPES.includes('OFICINA'), false);
  assert.equal(PAST_WORK_TYPES.includes('OFICINA'), false);
  assert.deepEqual(selectableWorkTypesFor(true, false), ['OFICINA', 'VIAJE', 'CURSO', 'CONGRESO']);
  assert.deepEqual(selectableWorkTypesFor(false, true), ['BODEGA', 'VIAJE', 'CURSO', 'CONGRESO']);

  // Mon-Thu 08:00-18:00 (10h each) + Fri 08:00-13:00 (5h) = 45h (la colación no resta horas)
  assert.equal(netMinutesFromGrossSpan(600), 600);
  assert.equal(netMinutesFromGrossSpan(420), 420);
  const policy45 = defaultOvertimePolicy();
  assert.equal(configuredWeeklyScheduleMinutes(policy45), 45 * 60);

  // Solo flags for Corporativo and Bodeguero
  const corpCaps = computeEffectiveCapabilities(
    [],
    [{ email: 'sofia@acme.com', displayName: 'Sofia', role: 'ADMIN', adminTier: 'CORPORATE', userCode: 'WTG-007' }],
    'sofia@acme.com',
    'u_sofia',
    null,
    { projectsLoaded: true, workerProfilesLoaded: true }
  );
  assert.equal(corpCaps.isCorporateSolo, true);
  assert.equal(corpCaps.isBodegueroSolo, false);
  assert.equal(corpCaps.isSoloRestrictedAttendance, true);

  const bodCaps = computeEffectiveCapabilities(
    [],
    [{ email: 'luis@acme.com', displayName: 'Luis', role: 'BODEGUERO', userCode: 'BOD-012' }],
    'luis@acme.com',
    'u_luis',
    null,
    { projectsLoaded: true, workerProfilesLoaded: true }
  );
  assert.equal(bodCaps.isCorporateSolo, false);
  assert.equal(bodCaps.isBodegueroSolo, true);
  assert.equal(bodCaps.isSoloRestrictedAttendance, true);

  // Excel Código Usuario left of Técnico & Cód. in profile sheet
  const bytes = buildWorkbookUint8Array({
    records: [
      {
        id: 'r_of',
        projectId: STANDALONE_OFICINA_PROJECT_ID,
        projectName: 'Oficina',
        projectCode: '005',
        userEmail: 'sofia@acme.com',
        userName: 'Sofia',
        workType: 'OFICINA',
        modality: 'STANDBY',
        dateKey: '2026-12-03',
        displayDate: '03/12/2026',
        monthKey: '2026-12',
        entryTime: '08:00',
        exitTime: '18:00',
      },
    ],
    projects: [],
    workerProfiles: [{ email: 'sofia@acme.com', displayName: 'Sofia', role: 'ADMIN', adminTier: 'CORPORATE', userCode: 'WTG-007' }],
    asOfDateKey: '2026-12-03',
  });
  const xmlText = Buffer.from(bytes).toString('utf8');
  assert.ok(xmlText.indexOf('Código Usuario') > 0 && xmlText.indexOf('Código Usuario') < xmlText.indexOf('Técnico'));
  assert.ok(xmlText.includes('WTG-007'));
  assert.ok(xmlText.includes('Cód. WTG-007'));
  assert.ok(xmlText.includes('Oficina'));

  // Backup preserves userCode
  const bundle = buildPortableBackupBundle({
    projects: [{ id: 'p1', name: 'P1', code: '01' }],
    workerProfiles: [{ email: 'sofia@acme.com', displayName: 'Sofia', role: 'ADMIN', adminTier: 'CORPORATE', userCode: 'WTG-007' }],
    exportedByEmail: 'admin@acme.com',
  });
  const parsed = parsePortableBackupJson(JSON.stringify(bundle));
  assert.equal(parsed.workerProfiles[0].userCode, 'WTG-007');
  const snap = buildFirestoreSnapshotPayload(parsed.projects[0], parsed.workerProfiles);
  const restored = parseFirestoreSnapshot(snap.originalProjectId, snap.projectData, snap.tasksData);
  assert.equal(restored.workerProfiles[0].userCode, 'WTG-007');
});

test('resolveConciseCargoLabel maps Platinum/Gold to Administrativo and preserves concise role labels', async () => {
  const { resolveConciseCargoLabel } = await import('./public/js/models.js');
  const projectPlatGold = {
    id: 'p1',
    ownerEmail: 'plat@acme.com',
    adminEmails: ['plat@acme.com', 'gold@acme.com', 'corp@acme.com'],
    adminTiers: {
      'plat@acme.com': 'PLATINUM',
      'gold@acme.com': 'NORMAL',
      'corp@acme.com': 'CORPORATE',
    },
  };
  assert.equal(
    resolveConciseCargoLabel('plat@acme.com', [{ project: projectPlatGold, role: 'OWNER' }], []),
    'Administrativo'
  );
  assert.equal(
    resolveConciseCargoLabel('gold@acme.com', [{ project: projectPlatGold, role: 'ADMIN' }], []),
    'Administrativo'
  );
  assert.equal(
    resolveConciseCargoLabel('corp@acme.com', [{ project: projectPlatGold, role: 'ADMIN' }], []),
    'Corporativo'
  );
  assert.equal(
    resolveConciseCargoLabel('sup@acme.com', [{ project: projectPlatGold, role: 'SUPERVISOR' }], []),
    'Supervisor'
  );
  assert.equal(
    resolveConciseCargoLabel('tec@acme.com', [{ project: projectPlatGold, role: 'EDITOR' }], []),
    'Técnico'
  );
  assert.equal(
    resolveConciseCargoLabel('bod@acme.com', [{ project: projectPlatGold, role: 'BODEGUERO' }], []),
    'Bodeguero'
  );
  assert.equal(
    resolveConciseCargoLabel('guest@acme.com', [{ project: projectPlatGold, role: 'VIEWER' }], []),
    'Invitado'
  );
});

test('WorkspaceCodeCatalog, CUSTOM activities, Excel/WhatsApp/Backup & isPlatinumEffective behave consistently', async () => {
  const {
    normalizeCodeCatalog,
    codeForWorkType,
    labelForWorkType,
    pillLabelForWorkType,
    createStandaloneAttendanceProject,
    STANDALONE_OFICINA_PROJECT_ID,
  } = await import('./public/js/models.js');

  const catalog = normalizeCodeCatalog({
    activityCodes: {
      OFICINA: { code: 'OFC-99', label: 'Oficina Central' },
      VIAJE: { code: 'TRV-10', label: 'Traslado Aéreo' },
    },
    customActivities: [
      { id: 'act_feriado', code: 'FER-01', label: 'Feriado Legal' },
    ],
  });

  assert.equal(codeForWorkType(catalog, 'OFICINA'), 'OFC-99');
  assert.equal(labelForWorkType(catalog, 'OFICINA'), 'Oficina Central');
  assert.equal(pillLabelForWorkType(catalog, 'OFICINA'), 'OFC-99 · Oficina Central');
  assert.equal(codeForWorkType(catalog, 'CUSTOM', 'act_feriado'), 'FER-01');
  assert.equal(labelForWorkType(catalog, 'CUSTOM', 'act_feriado'), 'Feriado Legal');
  assert.equal(pillLabelForWorkType(catalog, 'CUSTOM', 'act_feriado'), 'FER-01 · Feriado Legal');

  const standalone = createStandaloneAttendanceProject({
    isCorporate: true,
    ownerId: 'u_corp',
    ownerEmail: 'corp@acme.com',
    codeCatalog: catalog,
  });
  assert.equal(standalone.id, STANDALONE_OFICINA_PROJECT_ID);
  assert.equal(standalone.code, 'OFC-99');
  assert.equal(standalone.name, 'Oficina Central');

  const wa = buildAttendanceWhatsAppMessage({
    projectName: 'Feriado Legal',
    projectCode: 'FER-01',
    workType: 'CUSTOM',
    customActivityId: 'act_feriado',
    codeCatalog: catalog,
    isEntry: true,
    displayDate: '05/12/2026',
    timeHhMm: '09:00',
    members: [{ displayName: 'Ana', email: 'ana@acme.com' }],
  });
  assert.ok(wa.includes('Feriado Legal'));
  assert.ok(wa.includes('FER-01'));

  const customsRecord = {
    id: 'r_custom',
    projectId: '__OFICINA__',
    projectName: 'Feriado Legal',
    projectCode: 'FER-01',
    userEmail: 'ana@acme.com',
    userName: 'Ana',
    workType: 'CUSTOM',
    customActivityId: 'act_feriado',
    modality: 'NORMAL',
    dateKey: '2026-12-05',
    displayDate: '05/12/2026',
    monthKey: '2026-12',
    entryTime: '08:00',
    exitTime: '18:00',
  };
  const customOfficeRec = {
    id: 'r_ofc',
    projectId: STANDALONE_OFICINA_PROJECT_ID,
    projectName: 'Oficina',
    projectCode: '005',
    userEmail: 'ana@acme.com',
    userName: 'Ana',
    workType: 'OFICINA',
    modality: 'NORMAL',
    dateKey: '2026-12-04',
    displayDate: '04/12/2026',
    monthKey: '2026-12',
    entryTime: '08:00',
    exitTime: '18:00',
  };
  const bytes = buildWorkbookUint8Array({
    records: [customOfficeRec, customsRecord],
    projects: [],
    workerProfiles: [{ email: 'ana@acme.com', displayName: 'Ana', userCode: 'TEC-01' }],
    codeCatalog: catalog,
    asOfDateKey: '2026-12-05',
  });
  const xmlText = Buffer.from(bytes).toString('utf8');
  assert.ok(xmlText.includes('OFC-99'));
  assert.ok(xmlText.includes('Oficina Central'));
  assert.ok(xmlText.includes('FER-01'));
  assert.ok(xmlText.includes('Feriado Legal'));

  // Backup preserves customActivityId for CUSTOM records
  const bundle = buildPortableBackupBundle({
    projects: [{ id: 'p1', name: 'P1', code: '01' }],
    attendanceByProject: { p1: [customsRecord] },
    exportedByEmail: 'plat@acme.com',
  });
  const parsed = parsePortableBackupJson(JSON.stringify(bundle));
  assert.equal(parsed.projects[0].attendance[0].workType, 'CUSTOM');
  assert.equal(parsed.projects[0].attendance[0].customActivityId, 'act_feriado');

  // isPlatinumEffective is true ONLY when effective admin tier is PLATINUM
  const baseProj = [
    {
      id: 'p1',
      ownerId: 'u_plat',
      ownerEmail: 'plat@acme.com',
      adminEmails: ['plat@acme.com', 'gold@acme.com', 'corp@acme.com'],
      adminTiers: {
        'plat@acme.com': 'PLATINUM',
        'gold@acme.com': 'NORMAL',
        'corp@acme.com': 'CORPORATE',
      },
      supervisorEmails: ['sup@acme.com'],
      editorEmails: ['tec@acme.com'],
      bodegueroEmails: ['bod@acme.com'],
      memberEmails: ['plat@acme.com', 'gold@acme.com', 'corp@acme.com', 'sup@acme.com', 'tec@acme.com', 'bod@acme.com', 'guest@acme.com'],
      deleted: false,
    },
  ];
  assert.equal(computeEffectiveCapabilities(baseProj, [], 'plat@acme.com', 'u_plat', null).isPlatinumEffective, true);
  assert.equal(computeEffectiveCapabilities(baseProj, [], 'plat@acme.com', 'u_plat', 'ADMIN_NORMAL').isPlatinumEffective, false);
  assert.equal(computeEffectiveCapabilities(baseProj, [], 'gold@acme.com', 'u_gold', null).isPlatinumEffective, false);
  assert.equal(computeEffectiveCapabilities(baseProj, [], 'corp@acme.com', 'u_corp', null).isPlatinumEffective, false);
  assert.equal(computeEffectiveCapabilities(baseProj, [], 'sup@acme.com', 'u_sup', null).isPlatinumEffective, false);
  assert.equal(computeEffectiveCapabilities(baseProj, [], 'tec@acme.com', 'u_tec', null).isPlatinumEffective, false);
  assert.equal(computeEffectiveCapabilities(baseProj, [], 'bod@acme.com', 'u_bod', null).isPlatinumEffective, false);
  assert.equal(computeEffectiveCapabilities(baseProj, [], 'guest@acme.com', 'u_guest', null).isPlatinumEffective, false);
});

test('Displaced projects auto-fill, Excel format (- dates, 9:00/0:00, blank lunch, Normal/Standby), dedup & 0-mark exclusion', async () => {
  const {
    formatExcelDateDash,
    formatExcelTimeNoLeadingZero,
    resolveDominantDisplacedProject,
    buildMonthRecordsWithAutoCasa,
    computeUserMonthlyProfileStats,
  } = await import('./public/js/models.js');
  const { buildWorkbookUint8Array } = await import('./public/js/xlsx-exporter.js');
  const { buildPortableBackupBundle, parsePortableBackupJson, buildFirestoreSnapshotPayload, parseFirestoreSnapshot } =
    await import('./public/js/backup.js');

  const projects = [
    {
      id: 'p_disp',
      name: 'Parque Atacama',
      code: 'AT-90',
      displaced: true,
      memberEmails: ['carlos@acme.com', 'ghost@acme.com'],
    },
    {
      id: 'p_local',
      name: 'Parque Local',
      code: 'LC-10',
      displaced: false,
      memberEmails: ['lucia@acme.com'],
    },
  ];
  const workerProfiles = [
    { id: 'wp_carlos', email: 'carlos@acme.com', displayName: 'Carlos Perez', userCode: 'USR-44' },
    { id: 'wp_lucia', email: 'lucia@acme.com', displayName: 'Lucia Gomez', userCode: 'USR-55' },
    { id: 'wp_ghost', email: 'ghost@acme.com', displayName: 'Fantasma Sin Marca', userCode: 'USR-99' },
  ];
  const records = [
    {
      id: 'r_c1',
      projectId: 'p_disp',
      projectName: 'Parque Atacama',
      projectCode: 'AT-90',
      userEmail: 'carlos.viejo@acme.com',
      userName: 'Carlos Perez',
      workType: 'PROYECTO',
      modality: 'STANDBY',
      dateKey: '2026-12-01',
      displayDate: '01/12/2026',
      monthKey: '2026-12',
      entryTime: '09:00',
      exitTime: '18:00',
      lunchTime: '',
    },
    {
      id: 'r_c2',
      projectId: 'p_disp',
      projectName: 'Parque Atacama',
      projectCode: 'AT-90',
      userEmail: 'carlos@acme.com',
      userName: 'Carlos Perez',
      workType: 'PROYECTO',
      modality: 'NORMAL',
      dateKey: '2026-12-03',
      displayDate: '03/12/2026',
      monthKey: '2026-12',
      entryTime: '08:30',
      exitTime: '',
      lunchTime: '13:00',
      markedByEmail: 'sup@acme.com',
      markedByName: 'Supervisor',
      markedAtMillis: 1796295600000,
    },
    {
      id: 'r_l1',
      projectId: 'p_local',
      projectName: 'Parque Local',
      projectCode: 'LC-10',
      userEmail: 'lucia@acme.com',
      userName: 'Lucia Gomez',
      workType: 'PROYECTO',
      modality: 'NORMAL',
      dateKey: '2026-12-02',
      displayDate: '02/12/2026',
      monthKey: '2026-12',
      entryTime: '09:00',
      exitTime: '17:00',
    },
  ];

  assert.equal(formatExcelDateDash('05/12/2026', '2026-12-05'), '05-12-2026');
  assert.equal(formatExcelTimeNoLeadingZero('09:00'), '9:00');
  assert.equal(formatExcelTimeNoLeadingZero(''), '0:00');
  assert.equal(formatExcelTimeNoLeadingZero('00:00'), '0:00');
  assert.equal(formatExcelTimeNoLeadingZero('18:00'), '18:00');

  assert.equal(resolveDominantDisplacedProject(records.slice(0, 2), projects)?.id, 'p_disp');
  assert.equal(resolveDominantDisplacedProject([records[2]], projects), null);

  const autoCarlos = buildMonthRecordsWithAutoCasa(
    '2026-12',
    records.slice(0, 2),
    'carlos@acme.com',
    'Carlos Perez',
    '2026-12-03',
    projects[0],
  );
  const dec2Carlos = autoCarlos.find((r) => r.dateKey === '2026-12-02');
  assert.ok(dec2Carlos);
  assert.equal(dec2Carlos.workType, 'PROYECTO');
  assert.equal(dec2Carlos.projectCode, 'AT-90');
  assert.equal(dec2Carlos.entryTime, '');
  assert.equal(dec2Carlos.exitTime, '');

  const statsCarlos = computeUserMonthlyProfileStats({
    allRecords: records.slice(0, 2),
    monthKey: '2026-12',
    targetUserEmail: 'carlos@acme.com',
    targetDisplayName: 'Carlos Perez',
    asOfDateKey: '2026-12-03',
    projects,
  });
  assert.equal(statsCarlos.projectDaysCount, 3);
  assert.equal(statsCarlos.casaDaysCount, 0);

  const bytes = buildWorkbookUint8Array({
    records,
    projects,
    workerProfiles,
    asOfDateKey: '2026-12-03',
  });
  const xmlText = Buffer.from(bytes).toString('utf8');

  assert.equal(xmlText.includes('Fantasma Sin Marca'), false);
  assert.equal(xmlText.includes('USR-99'), false);
  assert.equal(xmlText.includes('ghost@acme.com'), false);
  assert.equal(xmlText.includes('carlos.viejo@acme.com'), false);
  assert.ok(xmlText.includes('USR-44'));

  assert.ok(xmlText.includes('01-12-2026'));
  assert.ok(xmlText.includes('02-12-2026'));
  assert.ok(xmlText.includes('03-12-2026'));
  assert.equal(xmlText.includes('/12/2026'), false);

  assert.ok(xmlText.includes('>9:00<'));
  assert.ok(xmlText.includes('>8:30<'));
  assert.ok(xmlText.includes('>0:00<'));
  assert.equal(xmlText.includes('>09:00<'), false);
  assert.equal(xmlText.includes('>00:00<'), false);
  assert.ok(/<c r="G\d+"[^>]*><is><t><\/t>/.test(xmlText));
  assert.equal(/<c r="G\d+"[^>]*><is><t>[—-]<\/t>/.test(xmlText), false);

  assert.ok(xmlText.includes('>Normal<'));
  assert.ok(xmlText.includes('>Standby<'));
  assert.equal(/<c r="I\d+"[^>]*><is><t>Casa<\/t>/.test(xmlText), false);

  // Backup bundle & Firestore snapshot preserve displaced boolean
  const bundle = buildPortableBackupBundle({
    projects: [{ ...projects[0], attendance: [records[1]] }],
    attendanceByProject: { p_disp: [records[1]] },
    exportedByEmail: 'plat@acme.com',
  });
  const parsedBundle = parsePortableBackupJson(JSON.stringify(bundle));
  assert.equal(parsedBundle.projects[0].displaced, true);

  const { projectData, taskDocs } = buildFirestoreSnapshotPayload(
    { ...projects[0], tasks: [], attendance: [records[1]], crews: [] },
    workerProfiles,
  );
  assert.equal(projectData.displaced, true);
  const parsedSnap = parseFirestoreSnapshot('p_disp', projectData, taskDocs);
  assert.equal(parsedSnap.projects[0].displaced, true);
});

test('Telegram attendance HTML formatting, predefined crew members, >10 min late check, and >=22h dispatch gate', async () => {
  const {
    buildAttendanceTelegramHtmlMessage,
    escapeTelegramHtml,
    predefinedProjectCrewMembers,
    scheduledStartMinutesForDate,
    isAttendanceLateOver10Min,
    shouldTriggerDailyTelegramDispatch,
    defaultOvertimePolicy,
  } = await import('./public/js/models.js');

  assert.equal(escapeTelegramHtml('<Ana & "Bob">'), '&lt;Ana &amp; "Bob"&gt;');

  const tgHtml = buildAttendanceTelegramHtmlMessage({
    isEntry: true,
    projectName: 'Parque <Norte> & Sur',
    projectCode: 'PN-01',
    displayDate: '06/12/2026',
    timeHhMm: '08:25',
    modality: 'NORMAL',
    note: 'Tráfico en ruta <km 12>',
    approvedByName: 'Luis & Supervisor',
    latitude: -33.44889,
    longitude: -70.669265,
    members: [{ email: 'ana@acme.com', displayName: 'Ana <Líder>' }],
  });
  assert.ok(tgHtml.startsWith('<b>INGRESO A PARQUE</b>'));
  assert.ok(tgHtml.includes('Proyecto: Parque &lt;Norte&gt; &amp; Sur'));
  assert.ok(tgHtml.includes('Comentario: Tráfico en ruta &lt;km 12&gt;'));
  assert.ok(tgHtml.includes('Autorizado por: Luis &amp; Supervisor'));
  assert.ok(tgHtml.includes('• Ana &lt;Líder&gt;'));
  assert.ok(tgHtml.includes('https://maps.google.com/?q=-33.448890,-70.669265'));

  // Predefined project members include memberProfiles/memberEmails/crewRoster + extraFicha only
  const proj = {
    id: 'p_1',
    memberEmails: ['a@acme.com', 'b@acme.com'],
    memberProfiles: [{ email: 'a@acme.com', displayName: 'Ana' }],
    crewRoster: [{ email: 'c@acme.com', displayName: 'Carlos' }],
  };
  const fichas = [
    { email: 'b@acme.com', displayName: 'Beto Ficha' },
    { email: 'd@acme.com', displayName: 'Diego Ficha' },
  ];
  const crew = predefinedProjectCrewMembers(proj, [{ email: 'd@acme.com', displayName: 'Diego Ficha' }], fichas);
  assert.deepEqual(crew.map((m) => m.email), ['a@acme.com', 'b@acme.com', 'c@acme.com', 'd@acme.com']);
  assert.equal(crew.find((m) => m.email === 'b@acme.com')?.displayName, 'Beto Ficha');

  // Scheduled start & >10 min late threshold (2026-12-07 is Monday -> 08:00)
  const policy = { ...defaultOvertimePolicy(), monWindow: '08:00-18:00', friWindow: '08:30-13:30' };
  assert.equal(scheduledStartMinutesForDate(policy, '2026-12-07'), 480);
  assert.equal(scheduledStartMinutesForDate(policy, '2026-12-11'), 510);
  assert.equal(isAttendanceLateOver10Min('08:10', policy, '2026-12-07'), false);
  assert.equal(isAttendanceLateOver10Min('08:11', policy, '2026-12-07'), true);
  assert.equal(isAttendanceLateOver10Min('08:40', policy, '2026-12-11'), false);
  assert.equal(isAttendanceLateOver10Min('08:41', policy, '2026-12-11'), true);

  // Daily Telegram dispatch gate (>= 22h, once per dateKey)
  assert.equal(shouldTriggerDailyTelegramDispatch(21, '2026-12-06', ''), false);
  assert.equal(shouldTriggerDailyTelegramDispatch(22, '2026-12-06', ''), true);
  assert.equal(shouldTriggerDailyTelegramDispatch(23, '2026-12-06', '2026-12-05'), true);
  assert.equal(shouldTriggerDailyTelegramDispatch(22, '2026-12-06', '2026-12-06'), false);
});

test('Requirement #11: manualTime Telegram flag, crew dedup, project/contract/assignment date windows & backup round-trip', async () => {
  const {
    buildAttendanceTelegramHtmlMessage,
    deduplicateCrewMembersByEmailAndName,
    resolveActiveAttendanceDateWindow,
    buildMonthRecordsWithAutoCasa,
    computeUserMonthlyProfileStats,
  } = await import('./public/js/models.js');
  const { buildWorkbookUint8Array } = await import('./public/js/xlsx-exporter.js');
  const {
    buildPortableBackupBundle,
    parsePortableBackupJson,
    buildFirestoreSnapshotPayload,
    parseFirestoreSnapshot,
  } = await import('./public/js/backup.js');

  const tgManual = buildAttendanceTelegramHtmlMessage({
    isEntry: true,
    projectName: 'Parque Sur',
    projectCode: 'PS-02',
    displayDate: '06/12/2026',
    timeHhMm: '08:05',
    modality: 'NORMAL',
    isManualTime: true,
    members: [{ email: 'ana@acme.com', displayName: 'Ana' }],
  });
  assert.ok(tgManual.includes('Registro: Hora manual'));

  const tgAuto = buildAttendanceTelegramHtmlMessage({
    isEntry: true,
    projectName: 'Parque Sur',
    projectCode: 'PS-02',
    displayDate: '06/12/2026',
    timeHhMm: '08:00',
    modality: 'NORMAL',
    isManualTime: false,
    members: [{ email: 'ana@acme.com', displayName: 'Ana' }],
  });
  assert.equal(tgAuto.includes('Registro: Hora manual'), false);

  const deduped = deduplicateCrewMembersByEmailAndName([
    { email: 'josé pérez', displayName: 'José Pérez' },
    { email: 'jose.perez@acme.com', displayName: 'Jose Perez' },
    { email: 'luis', displayName: 'Luis Rojas' },
    { email: 'LUIS ROJAS', displayName: 'Luis Rojas' },
  ]);
  assert.equal(deduped.length, 2);
  assert.ok(deduped.some((m) => m.email === 'jose.perez@acme.com'));

  const boundedProjects = [
    {
      id: 'p_bound',
      name: 'Parque Acotado',
      code: 'PA-01',
      displaced: true,
      startDate: '2026-12-03',
      endDate: '2026-12-07',
      memberEmails: ['ana@acme.com'],
      deleted: false,
    },
  ];
  const boundedProfiles = [
    {
      email: 'ana@acme.com',
      displayName: 'Ana',
      userCode: 'TEC-11',
      contractEndDate: '2026-12-06',
      projectAssignments: [
        { projectId: 'p_bound', startDate: '2026-12-04', endDate: '2026-12-08' },
      ],
    },
  ];
  const anaRecs = [
    {
      id: 'r_ana_4',
      projectId: 'p_bound',
      projectName: 'Parque Acotado',
      projectCode: 'PA-01',
      userEmail: 'ana@acme.com',
      userName: 'Ana',
      workType: 'PROYECTO',
      modality: 'NORMAL',
      dateKey: '2026-12-04',
      displayDate: '04/12/2026',
      monthKey: '2026-12',
      entryTime: '08:00',
      exitTime: '17:00',
      manualTime: true,
    },
  ];

  const win = resolveActiveAttendanceDateWindow('ana@acme.com', anaRecs, boundedProfiles[0], boundedProjects);
  assert.equal(win.minStartDate, '2026-12-04');
  assert.equal(win.maxEndDate, '2026-12-06');
  assert.equal(win.containsDate('2026-12-03'), false);
  assert.equal(win.containsDate('2026-12-05'), true);
  assert.equal(win.containsDate('2026-12-07'), false);

  const filledBounded = buildMonthRecordsWithAutoCasa(
    '2026-12',
    anaRecs,
    'ana@acme.com',
    'Ana',
    '2026-12-10',
    boundedProjects[0],
    boundedProfiles[0],
    boundedProjects
  );
  // Only days 4, 5, 6 belong to active window [2026-12-04, 2026-12-06]
  assert.deepEqual(filledBounded.map((r) => r.dateKey), ['2026-12-04', '2026-12-05', '2026-12-06']);

  const boundedStats = computeUserMonthlyProfileStats({
    allRecords: anaRecs,
    monthKey: '2026-12',
    targetUserEmail: 'ana@acme.com',
    targetDisplayName: 'Ana',
    asOfDateKey: '2026-12-10',
    projects: boundedProjects,
    workerProfiles: boundedProfiles,
  });
  assert.equal(boundedStats.projectDaysCount, 3);
  assert.equal(boundedStats.casaDaysCount, 0);

  const xlsxBytes = buildWorkbookUint8Array({
    records: anaRecs,
    projects: boundedProjects,
    workerProfiles: boundedProfiles,
    asOfDateKey: '2026-12-10',
  });
  const xmlText = Buffer.from(xlsxBytes).toString('utf8');
  assert.ok(xmlText.includes('04-12-2026'));
  assert.ok(xmlText.includes('06-12-2026'));
  assert.equal(xmlText.includes('03-12-2026'), false);
  assert.equal(xmlText.includes('07-12-2026'), false);

  // Backup round-trips startDate, endDate, contractEndDate, projectAssignments & manualTime
  const bundle = buildPortableBackupBundle({
    projects: [{ ...boundedProjects[0], attendance: anaRecs }],
    attendanceByProject: { p_bound: anaRecs },
    workerProfiles: boundedProfiles,
    exportedByEmail: 'plat@acme.com',
  });
  const parsed = parsePortableBackupJson(JSON.stringify(bundle));
  assert.equal(parsed.projects[0].startDate, '2026-12-03');
  assert.equal(parsed.projects[0].endDate, '2026-12-07');
  assert.equal(parsed.projects[0].attendance[0].manualTime, true);
  assert.equal(parsed.workerProfiles[0].contractEndDate, '2026-12-06');
  assert.deepEqual(parsed.workerProfiles[0].projectAssignments, [
    { projectId: 'p_bound', startDate: '2026-12-04', endDate: '2026-12-08' },
  ]);

  const { projectData, taskDocs } = buildFirestoreSnapshotPayload(parsed.projects[0], parsed.workerProfiles);
  const restored = parseFirestoreSnapshot('p_bound', projectData, taskDocs);
  assert.equal(restored.projects[0].startDate, '2026-12-03');
  assert.equal(restored.projects[0].endDate, '2026-12-07');
  assert.equal(restored.projects[0].attendance[0].manualTime, true);
  assert.equal(restored.workerProfiles[0].contractEndDate, '2026-12-06');
  assert.deepEqual(restored.workerProfiles[0].projectAssignments, [
    { projectId: 'p_bound', startDate: '2026-12-04', endDate: '2026-12-08' },
  ]);
});

test('Overtime honors full configured daily schedule without lunch and evaluates entry/exit shift reminders', () => {
  const policy = normalizePolicy({
    useDailySchedule: true,
    weeklyStandardHours: 42,
    monWindow: '08:00-18:00',
    tueWindow: '08:00-18:00',
    wedWindow: '08:00-18:00',
    thuWindow: '08:00-18:00',
    friWindow: '08:00-15:00',
  });

  const otMap = computeRecordOvertimeMap(
    [
      {
        id: 'r_dec2',
        projectId: 'p1',
        userId: 'u1',
        userEmail: 'benja@acme.com',
        dateKey: '2026-12-02',
        entryTime: '08:00',
        exitTime: '18:00',
      },
      {
        id: 'r_dec3',
        projectId: 'p1',
        userId: 'u1',
        userEmail: 'benja@acme.com',
        dateKey: '2026-12-03',
        entryTime: '07:58',
        exitTime: '14:55',
      },
      {
        id: 'r_over',
        projectId: 'p1',
        userId: 'u1',
        userEmail: 'benja@acme.com',
        dateKey: '2026-12-07',
        entryTime: '08:00',
        exitTime: '19:00',
      },
    ],
    policy
  );

  assert.equal(otMap['p1_r_dec2'].normalMinutes, 600);
  assert.equal(otMap['p1_r_dec2'].overtime50Minutes, 0);
  assert.equal(otMap['p1_r_dec3'].normalMinutes, 417);
  assert.equal(otMap['p1_r_dec3'].overtime50Minutes, 0);
  assert.equal(otMap['p1_r_over'].normalMinutes, 600);
  assert.equal(otMap['p1_r_over'].overtime50Minutes, 60);

  const cfg = normalizeReminderConfig();
  const resBefore = evaluateAttendanceRemindersForDay({
    dateKey: '2026-12-07',
    nowMinuteOfDay: 7 * 60 + 50,
    scheduledWindow: [8 * 60, 18 * 60],
    hasEntryMarked: false,
    hasExitMarked: false,
    config: cfg,
    firedOccurrenceKeys: [],
    projectLabel: 'Parque Chiloé',
  });
  assert.equal(resBefore.dueNotifications.length, 1);
  assert.equal(resBefore.dueNotifications[0].kind, 'ENTRY_BEFORE');
  assert.equal(resBefore.nextTriggerMinuteToday, 8 * 60 + 5);

  const resExitRepeat = evaluateAttendanceRemindersForDay({
    dateKey: '2026-12-07',
    nowMinuteOfDay: 18 * 60 + 20,
    scheduledWindow: [8 * 60, 18 * 60],
    hasEntryMarked: true,
    hasExitMarked: false,
    config: cfg,
    firedOccurrenceKeys: ['2026-12-07_exit_before'],
    projectLabel: 'Parque Chiloé',
  });
  assert.equal(resExitRepeat.dueNotifications.length, 1);
  assert.equal(resExitRepeat.dueNotifications[0].occurrenceKey, '2026-12-07_exit_after_1');
  assert.equal(resExitRepeat.nextTriggerMinuteToday, 18 * 60 + 40);
});

test('All local ESM imports in public/js/*.js resolve to valid exports', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');
  const dir = path.join(process.cwd(), 'public', 'js');
  const files = fs.readdirSync(dir).filter((f) => f.endsWith('.js'));
  const missing = [];
  for (const file of files) {
    const src = fs.readFileSync(path.join(dir, file), 'utf8');
    const re = /import\s*\{([^}]+)\}\s*from\s*['"](\.\/[^'"]+)['"]/g;
    let m;
    while ((m = re.exec(src)) !== null) {
      const names = m[1]
        .split(',')
        .map((s) => s.trim().split(/\s+as\s+/)[0])
        .filter(Boolean);
      const targetSrc = fs.readFileSync(path.join(dir, m[2]), 'utf8');
      for (const name of names) {
        const hasExport = new RegExp(
          `export\\s+(?:async\\s+)?(?:function|const|let|var|class)\\s+${name}\\b|export\\s*\\{[^}]*\\b${name}\\b`
        ).test(targetSrc);
        if (!hasExport) {
          missing.push(`${file} -> ${name} from ${m[2]}`);
        }
      }
    }
  }
  assert.deepEqual(missing, []);
});

test('countPendingSyncWrites aggregates pending local writes across all collections', () => {
  const total = countPendingSyncWrites({
    projects: [{ id: 'p1', _hasPendingWrites: true }, { id: 'p2', _hasPendingWrites: false }],
    tasksByProject: {
      p1: [{ id: 't1', _hasPendingWrites: true }, { id: 't2', _hasPendingWrites: false }],
      p2: [{ id: 't3', _hasPendingWrites: true }],
    },
    attendanceByProject: {
      p1: [{ id: 'a1', _hasPendingWrites: true }, { id: 'a2', _hasPendingWrites: true }],
    },
    approvalsByProject: {
      p1: [{ id: 'ap1', _hasPendingWrites: false }, { id: 'ap2', _hasPendingWrites: true }],
    },
    workerProfiles: [{ id: 'w1', _hasPendingWrites: true }],
  });
  assert.equal(total, 7);
  assert.equal(countPendingSyncWrites(null), 0);
});

test('filterProjectTasksForUi and sortHoistTasksBySecondDateDesc handle search, status chips, hideCertified, and date sorting', () => {
  const hoistTasks = [
    { id: 't1', title: 'WTG-01', subtitle: 'Sector Norte', observation: '', progressPercent: 0, sortOrder: 1 },
    {
      id: 't2',
      title: 'WTG-02',
      subtitle: 'Sector Sur',
      observation: 'Pendiente torque',
      progressPercent: 50,
      firstPartDate: '01/12/2026',
      secondPartDate: '',
      sortOrder: 2,
    },
    {
      id: 't3',
      title: 'WTG-03',
      subtitle: 'Sector Sur',
      observation: 'OK final',
      progressPercent: 100,
      firstPartDate: '02/12/2026',
      secondPartDate: '04/12/2026',
      hoistResult: 'CERTIFICADO',
      sortOrder: 3,
    },
    {
      id: 't4',
      title: 'WTG-04',
      subtitle: 'Rechazo carga',
      observation: '',
      progressPercent: 50,
      firstPartDate: '03/12/2026',
      secondPartDate: '06/12/2026',
      hoistResult: 'NO_CERTIFICADO',
      sortOrder: 4,
    },
    { id: 't5', title: 'WTG-05', deleted: true, progressPercent: 100, sortOrder: 5 },
  ];

  assert.deepEqual(
    filterProjectTasksForUi({ tasks: hoistTasks, projectType: 'POLIPASTO', statusFilter: 'PENDING' }).map((t) => t.id),
    ['t1']
  );
  assert.deepEqual(
    filterProjectTasksForUi({ tasks: hoistTasks, projectType: 'POLIPASTO', statusFilter: 'IN_PROGRESS' }).map((t) => t.id),
    ['t2', 't4']
  );
  assert.deepEqual(
    filterProjectTasksForUi({ tasks: hoistTasks, projectType: 'POLIPASTO', statusFilter: 'COMPLETED' }).map((t) => t.id),
    ['t3']
  );
  assert.deepEqual(
    filterProjectTasksForUi({ tasks: hoistTasks, projectType: 'POLIPASTO', hideCertified: true }).map((t) => t.id),
    ['t1', 't2', 't4']
  );
  assert.deepEqual(
    filterProjectTasksForUi({ tasks: hoistTasks, projectType: 'POLIPASTO', searchQuery: 'torque' }).map((t) => t.id),
    ['t2']
  );
  assert.deepEqual(
    sortHoistTasksBySecondDateDesc([hoistTasks[1], hoistTasks[2], hoistTasks[3]]).map((t) => t.id),
    ['t4', 't3', 't2']
  );

  const cleaningTasks = [
    { id: 'c1', title: 'T-01', progressPercent: 0, sortOrder: 1 },
    { id: 'c2', title: 'T-02', progressPercent: 40, sortOrder: 2 },
    { id: 'c3', title: 'T-03', progressPercent: 100, sortOrder: 3 },
  ];
  assert.deepEqual(
    filterProjectTasksForUi({ tasks: cleaningTasks, projectType: 'LIMPIEZA', statusFilter: 'IN_PROGRESS' }).map((t) => t.id),
    ['c2']
  );
  assert.deepEqual(
    filterProjectTasksForUi({ tasks: cleaningTasks, projectType: 'LIMPIEZA', statusFilter: 'COMPLETED' }).map((t) => t.id),
    ['c3']
  );
});

test('Service Worker pre-caches Firebase 10.14.1 ESM modules, uses ignoreSearch, and supports waiting update prompt', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');
  const sw = fs.readFileSync(path.join(process.cwd(), 'public', 'sw.js'), 'utf8');
  const appJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'app.js'), 'utf8');
  assert.ok(/avance-wtg-pwa-v\d+/.test(sw));
  assert.ok(sw.includes("'/js/views-inventory.js'"));
  assert.ok(sw.includes("event.data?.type === 'SKIP_WAITING'"));
  assert.ok(appJs.includes('apply-pwa-update'));
  assert.ok(appJs.includes("postMessage({ type: 'SKIP_WAITING' })"));
  assert.ok(sw.includes('https://www.gstatic.com/firebasejs/10.14.1/firebase-app.js'));
  assert.ok(sw.includes('https://www.gstatic.com/firebasejs/10.14.1/firebase-auth.js'));
  assert.ok(sw.includes('https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js'));
  assert.ok(sw.includes("url.pathname.startsWith('/firebasejs/')"));
  assert.ok(sw.includes('ignoreSearch: true'));
});

test('iOS Safari HH:MM:SS time values normalize and parse cleanly without rejecting', () => {
  assert.equal(normalizeTimeHhMm('08:30:45'), '08:30');
  assert.equal(normalizeTimeHhMm('7:05'), '07:05');
  assert.equal(normalizeTimeHhMm('25:99'), '');
  assert.equal(parseTimeToMinutes('08:30:45'), 510);
  assert.equal(parseTimeToMinutes('18:00'), 1080);
  assert.equal(formatMonthTitleEs('2026-12'), 'Diciembre 2026');
});

test('requestLiveGpsFix validates bounds, enforces iPhone/denied errors, and recovers via offline watchPosition', async () => {
  clearCachedGpsCoordinates();
  assert.equal(isValidGpsCoords(-33.45, -70.66), true);
  assert.equal(isValidGpsCoords(NaN, -70.66), false);
  assert.equal(isValidGpsCoords(95, -70.66), false);

  // 1. Permission denied fails immediately with clear iPhone guidance and caches nothing
  const deniedGeo = {
    getCurrentPosition: (_ok, err) => err({ code: 1 }),
  };
  const deniedRes = await requestLiveGpsFix({ forceFresh: true, geo: deniedGeo });
  assert.equal(deniedRes.ok, false);
  assert.equal(deniedRes.denied, true);
  assert.ok(deniedRes.error.includes('iPhone'));
  assert.equal(getCachedGpsCoordinates(), null);

  // 2. Primary + coarse timeout/unavailable in offline mode -> watchPosition satellite lock succeeds
  const offlineWatchGeo = {
    getCurrentPosition: (_ok, err) => err({ code: 2 }),
    watchPosition: (ok) => {
      setTimeout(() => ok({ coords: { latitude: -42.379031, longitude: -73.660957, accuracy: 18 } }), 15);
      return 77;
    },
    clearWatch: () => {},
  };
  const offlineRes = await requestLiveGpsFix({ forceFresh: true, geo: offlineWatchGeo });
  assert.equal(offlineRes.ok, true);
  assert.equal(offlineRes.coords.latitude, -42.379031);
  assert.equal(offlineRes.coords.longitude, -73.660957);
  assert.ok(getCachedGpsCoordinates() !== null);

  // 3. Cached fix within 2 minutes resolves immediately without calling geolocation
  const cachedRes = await requestLiveGpsFix({
    forceFresh: false,
    geo: { getCurrentPosition: () => { throw new Error('Should use 2-min cache'); } },
  });
  assert.equal(cachedRes.ok, true);
  assert.equal(cachedRes.coords.latitude, -42.379031);
  clearCachedGpsCoordinates();
});

test('openCrewConfirmModal has no bare dateKey ReferenceError and GPS uses unobtrusive last-resort prompt in PWA and Android', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');
  const attSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-attendance.js'), 'utf8');
  const uiSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'ui-helpers.js'), 'utf8');
  const attKt = fs.readFileSync(
    path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'AttendanceComponents.kt'),
    'utf8'
  );
  const crewStart = attSrc.indexOf('function openCrewConfirmModal');
  const crewEnd = attSrc.indexOf('function openTodayLunchModal');
  assert.ok(crewStart !== -1 && crewEnd > crewStart);
  const crewModalBody = attSrc.slice(crewStart, crewEnd);
  assert.equal(/\bdateKey,\s*$/m.test(crewModalBody), false);
  assert.equal(attSrc.includes('Obteniendo ubicación GPS'), false);
  assert.equal(attKt.includes('Obteniendo ubicación GPS'), false);
  assert.ok(attSrc.includes('confirmBtn.disabled = isSubmitting || chosen.size === 0;'));
  assert.equal(/\.disabled\s*=[^\n]*gpsState\.coords/.test(attSrc), false);
  assert.ok(attSrc.includes('showLocationRequiredLastResortModal'));
  assert.ok(attSrc.includes('Marcar sin ubicación'));
  assert.ok(uiSrc.includes('openOverlayAlert'));
  assert.ok(attKt.includes('LocationRequiredLastResortDialog'));
  assert.ok(attKt.includes('Marcar sin ubicación'));
  assert.ok(attKt.includes('Puedes reintentar el GPS o registrar tu asistencia sin ubicación.'));
});

test('Backups UI and self email migration are strictly gated to Administrativo Platinum in both Web PWA and Android', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');
  const profJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-profiles.js'), 'utf8');
  const profKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProfileScreen.kt'), 'utf8');

  assert.ok(profJs.includes('caps.isPlatinumEffective ? renderBackupRecoveryCard(state) :'));
  assert.ok(profJs.includes('const canMigrateSelf = !!state.capabilities?.isPlatinumEffective;'));
  assert.ok(profJs.includes('isOwn && state.capabilities?.isPlatinumEffective'));
  assert.ok(profJs.includes("data-theme-val=\"system\""));
  assert.ok(profJs.includes('⇄ Rotación de Roles'));
  assert.ok(profKt.includes('if (capabilities.isPlatinumEffective) {'));
  assert.ok(profKt.includes('if (isSelfProfile && capabilities.isPlatinumEffective)'));
});

test('APK release notifier & Platinum publisher follow validation, Platinum gating, Telegram share, and Play policy', async () => {
  const { normalizeAppRelease, buildAppReleaseShareText } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');

  assert.equal(normalizeAppRelease(null), null);
  assert.equal(
    normalizeAppRelease({
      latestVersionCode: 2,
      latestVersionName: '1.1',
      apkDownloadUrl: 'http://insecure.example.com/app.apk',
    }),
    null
  );
  assert.equal(
    normalizeAppRelease({
      latestVersionCode: 0,
      latestVersionName: '1.0',
      apkDownloadUrl: 'https://example.com/app.apk',
    }),
    null
  );

  const valid = normalizeAppRelease({
    latestVersionCode: 3,
    latestVersionName: '1.2',
    apkDownloadUrl: 'https://github.com/org/repo/releases/download/v1.2/AvanceWTG.apk',
    releaseNotes: 'Correcciones offline',
    mandatory: true,
    publishedAtMillis: 1796600000000,
    publishedByEmail: 'PLAT@ACME.COM',
  });
  assert.ok(valid);
  assert.equal(valid.latestVersionCode, 3);
  assert.equal(valid.latestVersionName, '1.2');
  assert.equal(valid.mandatory, true);
  assert.equal(valid.publishedByEmail, 'plat@acme.com');

  const notice = buildAppReleaseShareText({
    versionCode: valid.latestVersionCode,
    versionName: valid.latestVersionName,
    apkDownloadUrl: valid.apkDownloadUrl,
    releaseNotes: valid.releaseNotes,
    mandatory: valid.mandatory,
    publishedByLabel: 'Victor Admin',
  });
  assert.ok(notice.includes('Versión: v1.2 (código 3)'));
  assert.ok(notice.includes('Prioridad: Obligatoria'));
  assert.ok(notice.includes('Novedades: Correcciones offline'));
  assert.ok(notice.includes('Descarga APK: https://github.com/org/repo/releases/download/v1.2/AvanceWTG.apk'));

  const profJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-profiles.js'), 'utf8');
  const profKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProfileScreen.kt'), 'utf8');
  const mainKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'MainActivity.kt'), 'utf8');
  const manifestXml = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'AndroidManifest.xml'), 'utf8');

  const dlKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'update', 'ApkUpdateDownloader.kt'), 'utf8');
  assert.ok(profJs.includes('caps.isPlatinumEffective ? renderAppReleasePublisherCard(state) :'));
  assert.ok(profKt.includes('AppReleasePublisherCard'));
  assert.ok(profKt.includes('AppUpdateAvailableCard'));
  assert.ok(mainKt.includes('app_update_banner'));
  assert.ok(dlKt.includes('FileProvider.getUriForFile'));
  assert.ok(dlKt.includes('installApk'));
  assert.ok(manifestXml.includes('REQUEST_INSTALL_PACKAGES'));
});

test('Requirement #11: Solo non-project activities, colación keeps gross hours, full 3x4 cards, Corporate standalone sync, Inventory & APK progress', async () => {
  const {
    allowsCrewSelectionForWorkType,
    calculateShiftMinutes,
    INVENTORY_CATEGORIES,
    inventoryCategoryMeta,
  } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');

  // 1. Only PROYECTO & CUSTOM allow multi-person crew selection
  assert.equal(allowsCrewSelectionForWorkType('PROYECTO'), true);
  assert.equal(allowsCrewSelectionForWorkType('CUSTOM'), true);
  for (const soloWt of ['BODEGA', 'VIAJE', 'OFICINA', 'CONGRESO', 'CURSO', 'CASA']) {
    assert.equal(allowsCrewSelectionForWorkType(soloWt), false);
  }

  // 2. Colación is informational and does NOT deduct 60m from daily shift duration
  assert.equal(calculateShiftMinutes('08:00', '18:00', '13:00'), 600);
  assert.equal(calculateShiftMinutes('08:00', '18:00', ''), 600);

  // 3. Six Inventory categories with labels, icons & colors
  assert.equal(INVENTORY_CATEGORIES.length, 6);
  assert.deepEqual(
    INVENTORY_CATEGORIES.map((c) => c.id),
    ['CONSUMIBLES', 'HERRAMIENTAS', 'ACCESORIOS', 'EPP', 'EQUIPO_COMPUTACIONAL', 'REPUESTO_OTRO']
  );
  assert.equal(inventoryCategoryMeta('EPP').label, 'EPP');
  assert.equal(inventoryCategoryMeta('UNKNOWN').id, 'REPUESTO_OTRO');

  // 4. Contract checks across Web PWA & Android sources
  const attJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-attendance.js'), 'utf8');
  const projJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-projects.js'), 'utf8');
  const profJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-profiles.js'), 'utf8');
  const invJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-inventory.js'), 'utf8');
  const repoJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'repository.js'), 'utf8');
  const appJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'app.js'), 'utf8');

  assert.ok(attJs.includes('allowsCrewSelectionForWorkType'));
  assert.ok(attJs.includes('state.workspaceAdmins?.approverEmails'));
  assert.ok(projJs.includes('open-inventory'));
  assert.ok(profJs.includes('settings-open-trash'));
  assert.ok(profJs.includes('for (const wp of state.workerProfiles || [])'));
  assert.ok(invJs.includes('inv-product-grid'));
  assert.ok(invJs.includes('inv-cat-circle'));
  assert.ok(repoJs.includes('observeWorkspaceAdmins'));
  assert.ok(repoJs.includes('observeInventoryItems'));
  assert.ok(appJs.includes('refreshStandaloneSubscriptions'));

  const buildGradle = fs.readFileSync(path.join(process.cwd(), 'app', 'build.gradle.kts'), 'utf8');
  const overviewKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'OverviewScreen.kt'), 'utf8');
  const invKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'InventoryScreen.kt'), 'utf8');
  const dlKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'update', 'ApkUpdateDownloader.kt'), 'utf8');
  const prefsKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'data', 'AppPreferencesStore.kt'), 'utf8');

  assert.ok(/versionCode = \d+/.test(buildGradle) && !buildGradle.includes('versionCode = 1'));
  assert.ok(overviewKt.includes('open_inventory_button'));
  assert.ok(invKt.includes('InventoryCategory'));
  assert.ok(dlKt.includes('OkHttpClient'));
  assert.ok(dlKt.includes('MediaStore.Downloads'));
  assert.ok(prefsKt.includes('dismissedAppReleaseKey'));
});

test('Requirement #12: Consumable Lists role gate, units (Unid..set), areas (Bodega first), daily grouping & contract checks', async () => {
  const {
    INVENTORY_UNITS,
    INVENTORY_AREAS,
    inventoryUnitMeta,
    inventoryAreaMeta,
    formatInventoryQty,
    eligibleConsumableProjectsForUser,
    canUserAccessConsumableLists,
    groupConsumableLogsByDate,
    normalizeConsumableLineSequence,
  } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');

  // 1. All 9 requested units and all 6 areas with Bodega FIRST & default
  assert.deepEqual(
    INVENTORY_UNITS.map((u) => u.id),
    ['Unid', 'Par', 'Caja', 'Rollo', 'kg', 'lt', 'm', 'm2', 'set']
  );
  assert.equal(inventoryUnitMeta('m2').label, 'm² (metro cuadrado)');
  assert.equal(inventoryUnitMeta('invalid').id, 'Unid');

  assert.deepEqual(
    INVENTORY_AREAS.map((a) => a.id),
    ['Bodega', 'Proyecto', 'Administración', 'Prevencion de Riesgos', 'Gerencia', 'TI']
  );
  assert.equal(inventoryAreaMeta('').id, 'Bodega');
  assert.equal(inventoryAreaMeta('TI').id, 'TI');

  // 2. Quantity formatting supports integers and decimals cleanly
  assert.equal(formatInventoryQty(12), '12');
  assert.equal(formatInventoryQty(2.5), '2.5');
  assert.equal(formatInventoryQty(1.25), '1.25');
  assert.equal(formatInventoryQty(0), '0');

  // 3. Role gating for 7th button ("Lista de consumibles")
  const projects = [
    {
      id: 'p1',
      ownerId: 'plat_uid',
      ownerEmail: 'plat@acme.com',
      adminEmails: ['plat@acme.com', 'gold@acme.com', 'corp@acme.com'],
      adminTiers: { 'plat@acme.com': 'PLATINUM', 'gold@acme.com': 'NORMAL', 'corp@acme.com': 'CORPORATE' },
      supervisorEmails: ['sup@acme.com'],
      bodegueroEmails: ['bod@acme.com'],
      editorEmails: ['tec@acme.com'],
      memberEmails: ['plat@acme.com', 'gold@acme.com', 'corp@acme.com', 'sup@acme.com', 'bod@acme.com', 'tec@acme.com', 'guest@acme.com'],
      deleted: false,
    },
  ];
  for (const [uid, email, expected] of [
    ['plat_uid', 'plat@acme.com', true],
    ['gold_uid', 'gold@acme.com', true],
    ['sup_uid', 'sup@acme.com', true],
    ['bod_uid', 'bod@acme.com', true],
    ['tec_uid', 'tec@acme.com', true],
    ['corp_uid', 'corp@acme.com', false],
    ['guest_uid', 'guest@acme.com', false],
    ['other_uid', 'unassigned@acme.com', false],
  ]) {
    const caps = computeEffectiveCapabilities(projects, [], email, uid, null);
    assert.equal(
      canUserAccessConsumableLists(projects, caps, email, uid),
      expected,
      `Expected consumable lists access=${expected} for ${email}`
    );
  }
  const platCaps = computeEffectiveCapabilities(projects, [], 'plat@acme.com', 'plat_uid', null);
  assert.equal(eligibleConsumableProjectsForUser(projects, platCaps, 'plat@acme.com', 'plat_uid').length, 1);

  // 4. Sequence normalization and day grouping
  const seq = normalizeConsumableLineSequence([
    { id: 'a', seqOrder: 9, name: 'Resina' },
    { id: 'b', seqOrder: 20, name: 'Fibra' },
  ]);
  assert.deepEqual(seq.map((s) => s.seqOrder), [1, 2]);

  const grouped = groupConsumableLogsByDate([
    { id: 'l1', dateKey: '2026-12-07', displayDate: '07/12/2026', quantity: 1.5, processName: 'Laminación de Pala' },
    { id: 'l2', dateKey: '2026-12-08', displayDate: '08/12/2026', quantity: 2.25, processName: 'Masilla y perfilado' },
    { id: 'l3', dateKey: '2026-12-07', displayDate: '07/12/2026', quantity: 0.75, processName: 'Laminación de Pala' },
  ]);
  assert.equal(grouped.length, 2);
  assert.equal(grouped[0].dateKey, '2026-12-08');
  assert.equal(grouped[0].totalQuantity, 2.25);
  assert.equal(grouped[1].dateKey, '2026-12-07');
  assert.equal(grouped[1].totalQuantity, 2.25);

  // 5. Contract verification across Android & Web PWA sources
  const invJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-inventory.js'), 'utf8');
  const consJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-consumables.js'), 'utf8');
  const swJs = fs.readFileSync(path.join(process.cwd(), 'public', 'sw.js'), 'utf8');
  const invKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'InventoryScreen.kt'), 'utf8');
  const consKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ConsumableListsScreen.kt'), 'utf8');

  assert.ok(invJs.includes('open-consumable-lists'));
  assert.ok(consJs.includes('recordConsumableUsage'));
  assert.ok(swJs.includes('/js/views-consumables.js'));
  assert.ok(invKt.includes('inventory_category_consumable_lists'));
  assert.ok(consKt.includes('ConsumableListsScreen'));
});

test('Requirement #13: Differentiated Bodega Central vs Project Inventory roles, consumable condition exclusion, 30-day alerts & cart contracts', async () => {
  const {
    INVENTORY_CATEGORIES,
    INVENTORY_CONDITIONS,
    inventoryCategorySupportsCondition,
    inventoryConditionMeta,
    inventoryControlTypeMeta,
    inventoryRequestStatusMeta,
    evaluateInventoryItemAlerts,
    resolveInventoryAccessProfile,
  } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');

  // 1. Physical condition excluded ONLY for CONSUMIBLES, supported for all other 5 categories
  assert.equal(inventoryCategorySupportsCondition('CONSUMIBLES'), false);
  assert.equal(inventoryConditionMeta('BUENO', 'CONSUMIBLES'), null);
  for (const cat of INVENTORY_CATEGORIES.filter((c) => c.id !== 'CONSUMIBLES')) {
    assert.equal(inventoryCategorySupportsCondition(cat.id), true);
    assert.equal(inventoryConditionMeta('DANADO', cat.id)?.id, 'DANADO');
  }
  assert.deepEqual(
    INVENTORY_CONDITIONS.map((c) => c.id),
    ['NUEVO', 'BUENO', 'REGULAR', 'CON_OBSERVACION', 'DANADO']
  );

  // 2. Control & Expiry Alerts (30-day default + adjustable expiryAlertDays + minStock + condition + controlled)
  const alertsSoon = evaluateInventoryItemAlerts(
    {
      category: 'EPP',
      quantity: 3,
      minStock: 4,
      condition: 'CON_OBSERVACION',
      controlType: 'CONTROLADO',
      expiryDate: '2026-12-28',
    },
    '2026-12-08'
  );
  assert.equal(alertsSoon.isLowStock, true);
  assert.equal(alertsSoon.isOutOfStock, false);
  assert.equal(alertsSoon.isExpiringSoon, true);
  assert.equal(alertsSoon.isExpired, false);
  assert.equal(alertsSoon.daysUntilExpiry, 20);
  assert.equal(alertsSoon.needsAttentionCondition, true);
  assert.equal(alertsSoon.isControlledAttention, true);
  assert.equal(alertsSoon.hasAnyAlert, true);

  const alertsCustomThreshold = evaluateInventoryItemAlerts(
    {
      category: 'CONSUMIBLES',
      quantity: 10,
      minStock: 2,
      controlType: 'NORMAL',
      expiryDate: '2026-12-28',
      expiryAlertDays: 10,
    },
    '2026-12-08'
  );
  assert.equal(alertsCustomThreshold.isExpiringSoon, false);
  assert.equal(alertsCustomThreshold.needsAttentionCondition, false);
  assert.equal(alertsCustomThreshold.hasAnyAlert, false);

  assert.equal(inventoryControlTypeMeta('CONTROLADO').id, 'CONTROLADO');
  assert.equal(inventoryRequestStatusMeta('PARTIAL_DISPATCHED').id, 'PARTIAL_DISPATCHED');

  // 3. Access profile separation across roles
  const projects = [
    {
      id: 'p1',
      ownerId: 'plat_uid',
      ownerEmail: 'plat@acme.com',
      adminEmails: ['plat@acme.com', 'gold@acme.com', 'corp@acme.com'],
      adminTiers: { 'plat@acme.com': 'PLATINUM', 'gold@acme.com': 'NORMAL', 'corp@acme.com': 'CORPORATE' },
      supervisorEmails: ['sup@acme.com'],
      bodegueroEmails: ['bod@acme.com'],
      editorEmails: ['tec@acme.com'],
      memberEmails: ['plat@acme.com', 'gold@acme.com', 'corp@acme.com', 'sup@acme.com', 'bod@acme.com', 'tec@acme.com', 'guest@acme.com'],
      deleted: false,
    },
  ];
  const bodCaps = computeEffectiveCapabilities(projects, [], 'bod@acme.com', 'bod_uid', null);
  const bodAccess = resolveInventoryAccessProfile(projects, bodCaps, 'bod@acme.com', 'bod_uid');
  assert.equal(bodAccess.isWarehouseManager, true);
  assert.equal(bodAccess.canEditWarehouse, true);
  assert.equal(bodAccess.canApproveRequests, true);

  const goldCaps = computeEffectiveCapabilities(projects, [], 'gold@acme.com', 'gold_uid', null);
  const goldAccess = resolveInventoryAccessProfile(projects, goldCaps, 'gold@acme.com', 'gold_uid');
  assert.equal(goldAccess.isWarehouseManager, false);
  assert.equal(goldAccess.canEditWarehouse, false);
  assert.equal(goldAccess.canRequestViaCart, true);
  assert.equal(goldAccess.canViewWarehouseStock, true);

  const tecCaps = computeEffectiveCapabilities(projects, [], 'tec@acme.com', 'tec_uid', null);
  const tecAccess = resolveInventoryAccessProfile(projects, tecCaps, 'tec@acme.com', 'tec_uid');
  assert.equal(tecAccess.isWarehouseManager, false);
  assert.equal(tecAccess.canRequestViaCart, true);
  assert.equal(tecAccess.canAccessConsumableLists, true);

  const guestCaps = computeEffectiveCapabilities(projects, [], 'guest@acme.com', 'guest_uid', null);
  const guestAccess = resolveInventoryAccessProfile(projects, guestCaps, 'guest@acme.com', 'guest_uid');
  assert.equal(guestAccess.isWarehouseManager, false);
  assert.equal(guestAccess.canRequestViaCart, false);

  // 4. PWA & Android source contracts
  const swJs = fs.readFileSync(path.join(process.cwd(), 'public', 'sw.js'), 'utf8');
  const invJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-inventory.js'), 'utf8');
  const modalsJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-inventory-modals.js'), 'utf8');
  const consJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-consumables.js'), 'utf8');
  const whKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'WarehouseInventoryComponents.kt'), 'utf8');
  const pjKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProjectInventoryComponents.kt'), 'utf8');
  const invKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'InventoryScreen.kt'), 'utf8');

  assert.ok(swJs.includes('/js/views-inventory-modals.js'));
  assert.ok(invJs.includes('Bodega Central'));
  assert.ok(invJs.includes('Inventario de Proyecto'));
  assert.ok(modalsJs.includes('inventoryCategorySupportsCondition'));
  assert.ok(modalsJs.includes('Vuelve a Bodega'));
  assert.ok(modalsJs.includes('Queda en Proyecto'));
  assert.ok(consJs.includes('projectInventoryByProject'));
  assert.ok(whKt.includes('WarehouseAlertSummaryStrip'));
  assert.ok(pjKt.includes('ProjectInventoryAssignedSection'));
  assert.ok(invKt.includes('resolveInventoryAccessProfile'));
});

test('Requirement #14: Bodeguero temporal, Bodega nav tab placement, userCode anchoring, and Corporativo/Bodeguero Excel export', async () => {
  const {
    recordBelongsToUser,
    filterMyAndMarkedAttendanceRecords,
    resolveInventoryAccessProfile,
    computeUserMonthlyProfileStats,
    STANDALONE_OFICINA_PROJECT_ID,
    STANDALONE_BODEGA_PROJECT_ID,
  } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');

  const baseProj = {
    id: 'p1',
    name: 'Parque Norte',
    code: 'PN-01',
    ownerId: 'plat_uid',
    ownerEmail: 'plat@acme.com',
    adminEmails: ['plat@acme.com', 'gold@acme.com'],
    adminTiers: { 'plat@acme.com': 'PLATINUM', 'gold@acme.com': 'NORMAL' },
    supervisorEmails: ['sup@acme.com'],
    bodegueroEmails: ['bod@acme.com'],
    editorEmails: ['tec@acme.com'],
    memberEmails: ['plat@acme.com', 'gold@acme.com', 'sup@acme.com', 'bod@acme.com', 'tec@acme.com'],
    deleted: false,
  };

  // 1. Official Bodeguero gets Bodega bottom nav tab (projects tab hidden)
  const bodCaps = computeEffectiveCapabilities([baseProj], [], 'bod@acme.com', 'bod_uid', null, {
    projectsLoaded: true,
    workerProfilesLoaded: true,
  });
  assert.equal(bodCaps.canSeeProjectsTab, false);
  assert.equal(bodCaps.hasBodegaNavTab, true);
  assert.equal(bodCaps.isOfficialBodeguero, true);
  assert.equal(bodCaps.isBodegueroEffective, true);

  // 2. Corporativo + Bodeguero temporal keeps Corporativo solo attendance, no Proyectos tab, AND gets Bodega nav tab + full central warehouse access
  const corpTempProfile = {
    id: 'wp_corp_temp',
    email: 'corp.temp@acme.com',
    displayName: 'Sofia Corp Bodega',
    userCode: 'CORP-09',
    role: 'ADMIN',
    adminTier: 'CORPORATE',
    temporaryWarehouseKeeper: true,
  };
  const corpTempCaps = computeEffectiveCapabilities(
    [baseProj],
    [corpTempProfile],
    'corp.temp@acme.com',
    'corp_uid',
    null,
    { projectsLoaded: true, workerProfilesLoaded: true }
  );
  assert.equal(corpTempCaps.effectiveAdminTier, 'CORPORATE');
  assert.equal(corpTempCaps.isCorporateSolo, true);
  assert.equal(corpTempCaps.isTemporaryBodeguero, true);
  assert.equal(corpTempCaps.isBodegueroEffective, true);
  assert.equal(corpTempCaps.canSeeProjectsTab, false);
  assert.equal(corpTempCaps.hasBodegaNavTab, true);
  assert.equal(corpTempCaps.canApproveSupervisorInbox, false);
  assert.equal(corpTempCaps.canApproveAllAttendanceRequests, false);

  const corpTempAccess = resolveInventoryAccessProfile([baseProj], corpTempCaps, 'corp.temp@acme.com', 'corp_uid');
  assert.equal(corpTempAccess.isWarehouseManager, true);
  assert.equal(corpTempAccess.canEditWarehouse, true);
  assert.equal(corpTempAccess.canApproveRequests, true);

  // 3. Técnico + Bodeguero temporal keeps Proyectos tab (no duplicate Bodega nav tab) while gaining Warehouse Manager powers
  const tecTempProfile = {
    id: 'wp_tec_temp',
    email: 'tec@acme.com',
    displayName: 'Carlos Tec',
    userCode: 'TEC-05',
    role: 'EDITOR',
    adminTier: 'NORMAL',
    temporaryWarehouseKeeper: true,
  };
  const tecTempCaps = computeEffectiveCapabilities(
    [baseProj],
    [tecTempProfile],
    'tec@acme.com',
    'tec_uid',
    null,
    { projectsLoaded: true, workerProfilesLoaded: true }
  );
  assert.equal(tecTempCaps.canSeeProjectsTab, true);
  assert.equal(tecTempCaps.hasBodegaNavTab, false);
  assert.equal(tecTempCaps.isBodegueroEffective, true);
  assert.equal(
    resolveInventoryAccessProfile([baseProj], tecTempCaps, 'tec@acme.com', 'tec_uid').isWarehouseManager,
    true
  );

  // 4. userCode identity anchoring: after name & email change, old records remain matched for Salida and stats
  const profilesWithCode = [
    {
      id: 'wp_renamed',
      email: 'carlos.nuevo@acme.com',
      displayName: 'Carlos Renombrado',
      userCode: 'TEC-44',
      role: 'EDITOR',
    },
  ];
  const oldIngresoRec = {
    id: 'att_old_entry',
    projectId: 'p1',
    userId: 'other_or_stale_uid',
    userEmail: 'carlos.anterior@acme.com',
    userCode: 'TEC-44',
    userName: 'Carlos Anterior',
    dateKey: '2026-12-08',
    displayDate: '08/12/2026',
    monthKey: '2026-12',
    entryTime: '08:00',
    exitTime: '',
    workType: 'PROYECTO',
  };
  assert.equal(
    recordBelongsToUser(oldIngresoRec, 'new_uid_123', 'carlos.nuevo@acme.com', '', profilesWithCode),
    true
  );
  const myFiltered = filterMyAndMarkedAttendanceRecords(
    [oldIngresoRec],
    '2026-12',
    'carlos.nuevo@acme.com',
    'new_uid_123',
    profilesWithCode
  );
  assert.equal(myFiltered.length, 1);

  // 5. Excel exporter includes all Corporativo & Bodeguero workers (even with 0 marks) + Días Oficina
  const corpZeroProfile = {
    id: 'wp_corp_zero',
    email: 'corp.sin.marcas@acme.com',
    displayName: 'Elena Corporativa',
    userCode: 'CORP-01',
    role: 'ADMIN',
    adminTier: 'CORPORATE',
  };
  const bodZeroProfile = {
    id: 'wp_bod_zero',
    email: 'bod.sin.marcas@acme.com',
    displayName: 'Pedro Bodega',
    userCode: 'BOD-02',
    role: 'BODEGUERO',
  };
  const officeStats = computeUserMonthlyProfileStats({
    allRecords: [
      {
        id: 'of_1',
        projectId: STANDALONE_OFICINA_PROJECT_ID,
        userEmail: corpTempProfile.email,
        userCode: corpTempProfile.userCode,
        userName: corpTempProfile.displayName,
        workType: 'OFICINA',
        dateKey: '2026-12-03',
        monthKey: '2026-12',
        entryTime: '08:00',
        exitTime: '18:00',
      },
      {
        id: 'bod_1',
        projectId: STANDALONE_BODEGA_PROJECT_ID,
        userEmail: bodZeroProfile.email,
        userCode: bodZeroProfile.userCode,
        userName: bodZeroProfile.displayName,
        workType: 'BODEGA',
        dateKey: '2026-12-03',
        monthKey: '2026-12',
        entryTime: '08:00',
        exitTime: '18:00',
      },
    ],
    monthKey: '2026-12',
    targetUserEmail: corpTempProfile.email,
    targetDisplayName: corpTempProfile.displayName,
    asOfDateKey: '2026-12-04',
    projects: [baseProj],
    workerProfiles: [corpTempProfile, corpZeroProfile, bodZeroProfile],
  });
  assert.equal(officeStats.oficinaDaysCount, 1);

  const xlsxBytes = buildWorkbookUint8Array({
    records: [
      {
        id: 'of_1',
        projectId: STANDALONE_OFICINA_PROJECT_ID,
        projectName: 'Oficina',
        projectCode: '005',
        userEmail: corpTempProfile.email,
        userCode: corpTempProfile.userCode,
        userName: corpTempProfile.displayName,
        workType: 'OFICINA',
        dateKey: '2026-12-03',
        displayDate: '03/12/2026',
        monthKey: '2026-12',
        entryTime: '08:00',
        exitTime: '18:00',
      },
    ],
    projects: [baseProj],
    workerProfiles: [corpTempProfile, corpZeroProfile, bodZeroProfile],
    asOfDateKey: '2026-12-04',
  });
  const xmlText = Buffer.from(xlsxBytes).toString('utf8');
  assert.ok(xmlText.includes('Elena Corporativa'));
  assert.ok(xmlText.includes('Pedro Bodega'));
  assert.ok(xmlText.includes('CORP-01'));
  assert.ok(xmlText.includes('BOD-02'));
  assert.ok(xmlText.includes('Días Oficina'));

  // 6. Contract checks for nav_inventory, OkHttp direct stream APK download, and temporaryWarehouseKeeper UI
  const mainKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'MainActivity.kt'), 'utf8');
  const appJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'app.js'), 'utf8');
  const wpSheetKt = fs.readFileSync(path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'components', 'WorkerProfileSheet.kt'), 'utf8');
  const profJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-profiles.js'), 'utf8');
  const repoJs = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'repository.js'), 'utf8');
  assert.ok(mainKt.includes('capabilities.hasBodegaNavTab'));
  assert.ok(appJs.includes('caps.hasBodegaNavTab'));
  assert.ok(wpSheetKt.includes('worker_temp_bodeguero_switch'));
  assert.ok(profJs.includes('ff-temp-bod'));
  assert.ok(profJs.includes('targetUserCode: ficha?.userCode'));
  assert.ok(repoJs.includes('syncWorkspaceAdminsDocJs'));
  assert.equal(repoJs.includes('updates.targetUserCode ='), false);

  const carlosStats = computeUserMonthlyProfileStats({
    allRecords: [{ ...oldIngresoRec, exitTime: '17:00' }],
    monthKey: '2026-12',
    targetUserEmail: 'carlos.nuevo@acme.com',
    targetDisplayName: 'Carlos Renombrado',
    targetUserCode: 'TEC-44',
    asOfDateKey: '2026-12-08',
    projects: [baseProj],
    workerProfiles: profilesWithCode,
  });
  assert.equal(carlosStats.projectDaysCount, 1);
  assert.equal(carlosStats.totalMinutes, 540);
});

test('requirement 15: normal-user cart visibility, consumables role separation, dual inventory views & Polipastos voice notes', async () => {
  const {
    computeEffectiveCapabilities,
    resolveInventoryAccessProfile,
    eligibleConsumableProjectsForUser,
    viewableConsumableProjectsForUser,
    canUserAccessConsumableLists,
  } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');

  const proj1 = {
    id: 'p_uno',
    name: 'Parque Uno',
    code: 'P-01',
    ownerId: 'plat_uid',
    ownerEmail: 'plat@acme.com',
    adminEmails: ['plat@acme.com'],
    adminTiers: { 'plat@acme.com': 'PLATINUM' },
    bodegueroEmails: ['bod@acme.com'],
    memberEmails: ['plat@acme.com', 'bod@acme.com'],
    deleted: false,
  };
  const proj2 = {
    id: 'p_dos',
    name: 'Parque Dos',
    code: 'P-02',
    ownerId: 'plat_uid',
    ownerEmail: 'plat@acme.com',
    adminEmails: ['plat@acme.com'],
    adminTiers: { 'plat@acme.com': 'PLATINUM' },
    supervisorEmails: ['sup@acme.com'],
    editorEmails: ['tec@acme.com', 'tempbod@acme.com'],
    memberEmails: ['plat@acme.com', 'sup@acme.com', 'tec@acme.com', 'tempbod@acme.com'],
    deleted: false,
  };
  const projects = [proj1, proj2];

  // 1. Official Bodeguero: read-only in Lista de consumibles across active projects, Warehouse Central only
  const bodCaps = computeEffectiveCapabilities(projects, [], 'bod@acme.com', 'bod_uid', null, {
    projectsLoaded: true,
    workerProfilesLoaded: true,
  });
  const bodAccess = resolveInventoryAccessProfile(projects, bodCaps, 'bod@acme.com', 'bod_uid');
  assert.equal(bodCaps.isOfficialBodegueroOnly, true);
  assert.equal(bodAccess.isOfficialBodegueroOnly, true);
  assert.equal(bodAccess.canAccessConsumableLists, true);
  assert.equal(bodAccess.canEditConsumableLists, false);
  assert.equal(bodAccess.isWarehouseManager, true);
  assert.equal(bodAccess.hasSeparatedDualInventoryViews, false);
  assert.deepEqual(eligibleConsumableProjectsForUser(projects, bodCaps, 'bod@acme.com', 'bod_uid'), []);
  assert.equal(viewableConsumableProjectsForUser(projects, bodCaps, 'bod@acme.com', 'bod_uid').length, 2);

  // 2. Normal user (EDITOR) assigned to proj2: can edit consumables ONLY on proj2 and request via cart
  const tecCaps = computeEffectiveCapabilities(projects, [], 'tec@acme.com', 'tec_uid', null, {
    projectsLoaded: true,
    workerProfilesLoaded: true,
  });
  const tecAccess = resolveInventoryAccessProfile(projects, tecCaps, 'tec@acme.com', 'tec_uid');
  assert.deepEqual(
    eligibleConsumableProjectsForUser(projects, tecCaps, 'tec@acme.com', 'tec_uid').map((p) => p.id),
    ['p_dos']
  );
  assert.deepEqual(
    viewableConsumableProjectsForUser(projects, tecCaps, 'tec@acme.com', 'tec_uid').map((p) => p.id),
    ['p_dos']
  );
  assert.equal(canUserAccessConsumableLists(projects, tecCaps, 'tec@acme.com', 'tec_uid'), true);
  assert.equal(tecAccess.canEditConsumableLists, true);
  assert.equal(tecAccess.canRequestViaCart, true);
  assert.equal(tecAccess.isWarehouseManager, false);
  assert.equal(tecAccess.hasSeparatedDualInventoryViews, false);

  // 3. Bodeguero temporal assigned to proj2 gets separated Inventario Proyecto + Bodega Central views
  const tempBodProfile = {
    id: 'wp_temp_bod',
    email: 'tempbod@acme.com',
    displayName: 'Luis Temporal',
    userCode: 'TEC-99',
    role: 'EDITOR',
    temporaryWarehouseKeeper: true,
  };
  const tempBodCaps = computeEffectiveCapabilities(
    projects,
    [tempBodProfile],
    'tempbod@acme.com',
    'tempbod_uid',
    null,
    { projectsLoaded: true, workerProfilesLoaded: true }
  );
  const tempBodAccess = resolveInventoryAccessProfile(projects, tempBodCaps, 'tempbod@acme.com', 'tempbod_uid');
  assert.equal(tempBodCaps.isTemporaryBodeguero, true);
  assert.equal(tempBodCaps.isOfficialBodegueroOnly, false);
  assert.equal(tempBodAccess.isWarehouseManager, true);
  assert.equal(tempBodAccess.canAccessWarehouseCentralView, true);
  assert.equal(tempBodAccess.canAccessProjectInventoryView, true);
  assert.equal(tempBodAccess.hasSeparatedDualInventoryViews, true);
  assert.equal(tempBodAccess.canRequestViaCart, true);
  assert.equal(tempBodAccess.canEditConsumableLists, true);
  assert.deepEqual(
    eligibleConsumableProjectsForUser(projects, tempBodCaps, 'tempbod@acme.com', 'tempbod_uid').map((p) => p.id),
    ['p_dos']
  );

  // 4. Admin Platinum also gets separated Project Inventory & Bodega Central views
  const platCaps = computeEffectiveCapabilities(projects, [], 'plat@acme.com', 'plat_uid', null, {
    projectsLoaded: true,
    workerProfilesLoaded: true,
  });
  const platAccess = resolveInventoryAccessProfile(projects, platCaps, 'plat@acme.com', 'plat_uid');
  assert.equal(platAccess.isWarehouseManager, true);
  assert.equal(platAccess.hasSeparatedDualInventoryViews, true);
  assert.equal(platAccess.canEditConsumableLists, true);
  assert.equal(platAccess.canRequestViaCart, true);

  // 5. Cross-platform UI, persistence & rules contracts
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');
  const invJs = read('public', 'js', 'views-inventory.js');
  const invModalsJs = read('public', 'js', 'views-inventory-modals.js');
  const consJs = read('public', 'js', 'views-consumables.js');
  const projJs = read('public', 'js', 'views-projects.js');
  const repoJs = read('public', 'js', 'repository.js');
  const rulesText = read('firestore.rules');

  assert.ok(invJs.includes('inv-mode-toggle') && invJs.includes('Inventario Proyecto') && invJs.includes('Bodega Central'));
  assert.ok(invJs.includes('cart-step') && invJs.includes('Hacer solicitud'));
  assert.ok(invModalsJs.includes('cart-empty-go-catalog') && invModalsJs.includes('cart-empty-suggest-new'));
  assert.ok(consJs.includes('viewableConsumableProjectsForUser') && consJs.includes('isOfficialBodegueroOnly') && consJs.includes('Solo lectura'));
  assert.ok(projJs.includes('voice-notes-panel') && projJs.includes('voice-record') && projJs.includes('<audio class="voice-note-audio"'));
  assert.ok(repoJs.includes('observeTaskVoiceNotes') && repoJs.includes('addTaskVoiceNote') && repoJs.includes('deleteTaskVoiceNote'));
  assert.ok(rulesText.includes('match /voiceNotes/{noteId}') && rulesText.includes('700000'));

  const detailKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProjectDetailScreen.kt');
  const voiceKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'components', 'TaskVoiceNotesComponents.kt');
  const invKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'InventoryScreen.kt');
  const consKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ConsumableListsScreen.kt');
  const projInvKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProjectInventoryComponents.kt');
  const manifestXml = read('app', 'src', 'main', 'AndroidManifest.xml');

  assert.ok(detailKt.includes('HoistVoiceNotesSection') && detailKt.includes('hoist_obs_'));
  assert.ok(voiceKt.includes('MAX_VOICE_NOTE_BASE64_LENGTH') && voiceKt.includes('RECORD_AUDIO'));
  assert.ok(invKt.includes('InventoryModeToggleBar') && invKt.includes('hasSeparatedDualInventoryViews'));
  assert.ok(consKt.includes('isReadOnlyRole') && consKt.includes('viewableProjects'));
  assert.ok(projInvKt.includes('cart_stepper_') && projInvKt.includes('Hacer solicitud'));
  assert.ok(manifestXml.includes('android.permission.RECORD_AUDIO'));
});

function buildMinimalZipForTest(entries, zlib) {
  const localChunks = [];
  const centralChunks = [];
  let offset = 0;

  for (const { name, data, compress = true } of entries) {
    const nameBuf = Buffer.from(name, 'utf8');
    const rawBuf = Buffer.from(data, 'utf8');
    const compMethod = compress ? 8 : 0;
    const payloadBuf = compress ? zlib.deflateRawSync(rawBuf) : rawBuf;

    const lfh = Buffer.alloc(30);
    lfh.writeUInt32LE(0x04034b50, 0);
    lfh.writeUInt16LE(20, 4);
    lfh.writeUInt16LE(0, 6);
    lfh.writeUInt16LE(compMethod, 8);
    lfh.writeUInt32LE(0, 14);
    lfh.writeUInt32LE(payloadBuf.length, 18);
    lfh.writeUInt32LE(rawBuf.length, 22);
    lfh.writeUInt16LE(nameBuf.length, 26);
    lfh.writeUInt16LE(0, 28);
    localChunks.push(lfh, nameBuf, payloadBuf);

    const cdh = Buffer.alloc(46);
    cdh.writeUInt32LE(0x02014b50, 0);
    cdh.writeUInt16LE(20, 4);
    cdh.writeUInt16LE(20, 6);
    cdh.writeUInt16LE(0, 8);
    cdh.writeUInt16LE(compMethod, 10);
    cdh.writeUInt32LE(0, 16);
    cdh.writeUInt32LE(payloadBuf.length, 20);
    cdh.writeUInt32LE(rawBuf.length, 24);
    cdh.writeUInt16LE(nameBuf.length, 28);
    cdh.writeUInt16LE(0, 30);
    cdh.writeUInt16LE(0, 32);
    cdh.writeUInt32LE(offset, 42);
    centralChunks.push(cdh, nameBuf);

    offset += lfh.length + nameBuf.length + payloadBuf.length;
  }

  const centralSize = centralChunks.reduce((s, b) => s + b.length, 0);
  const eocd = Buffer.alloc(22);
  eocd.writeUInt32LE(0x06054b50, 0);
  eocd.writeUInt16LE(entries.length, 8);
  eocd.writeUInt16LE(entries.length, 10);
  eocd.writeUInt32LE(centralSize, 12);
  eocd.writeUInt32LE(offset, 16);
  eocd.writeUInt16LE(0, 20);

  return Buffer.concat([...localChunks, ...centralChunks, eocd]);
}

test('Smart Excel importer parses multi-sheet XLSX and CSV, normalizes units/dates, and groups similar items', async () => {
  const zlib = await import('node:zlib');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const xlsxBuf = buildMinimalZipForTest([
    {
      name: 'xl/workbook.xml',
      data: `<?xml version="1.0" encoding="UTF-8"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="Resumen" sheetId="1" r:id="rId1"/><sheet name="Inventario Extraído" sheetId="2" r:id="rId2"/></sheets></workbook>`,
    },
    {
      name: 'xl/_rels/workbook.xml.rels',
      data: `<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Target="worksheets/sheet2.xml"/></Relationships>`,
    },
    {
      name: 'xl/sharedStrings.xml',
      data: `<?xml version="1.0" encoding="UTF-8"?><sst xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">
        <si><t>EXTRACCIÓN DE INVENTARIO GENERAL</t></si>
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
        <si><t>2027-06-01</t></si>
      </sst>`,
    },
    {
      name: 'xl/worksheets/sheet1.xml',
      data: `<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData><row r="1"><c r="A1" t="inlineStr"><is><t>Resumen</t></is></c></row></sheetData></worksheet>`,
    },
    {
      name: 'xl/worksheets/sheet2.xml',
      data: `<?xml version="1.0" encoding="UTF-8"?><worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main"><sheetData>
        <row r="1"><c r="A1" t="s"><v>0</v></c></row>
        <row r="4">
          <c r="A4" t="s"><v>1</v></c><c r="B4" t="s"><v>2</v></c><c r="C4" t="s"><v>3</v></c>
          <c r="D4" t="s"><v>4</v></c><c r="E4" t="s"><v>5</v></c><c r="F4" t="s"><v>6</v></c>
          <c r="G4" t="s"><v>7</v></c><c r="H4" t="s"><v>8</v></c><c r="I4" t="s"><v>9</v></c>
          <c r="J4" t="s"><v>10</v></c><c r="K4" t="s"><v>11</v></c>
        </row>
        <row r="5">
          <c r="A5" t="s"><v>12</v></c><c r="B5" t="s"><v>13</v></c><c r="C5" t="s"><v>14</v></c>
          <c r="D5" t="s"><v>15</v></c><c r="E5" t="s"><v>16</v></c><c r="F5" t="s"><v>17</v></c>
          <c r="G5" t="s"><v>18</v></c><c r="J5"><v>1</v></c><c r="K5"><v>0</v></c>
        </row>
        <row r="6">
          <c r="A6" t="s"><v>12</v></c><c r="B6" t="s"><v>13</v></c><c r="C6" t="s"><v>19</v></c>
          <c r="D6" t="s"><v>15</v></c><c r="E6" t="s"><v>20</v></c><c r="F6" t="s"><v>21</v></c>
          <c r="G6" t="s"><v>22</v></c><c r="J6"><v>4</v></c><c r="K6"><v>1</v></c>
        </row>
        <row r="7">
          <c r="A7" t="s"><v>23</v></c><c r="B7" t="s"><v>24</v></c><c r="C7" t="s"><v>14</v></c>
          <c r="D7" t="s"><v>25</v></c><c r="E7" t="s"><v>26</v></c><c r="F7" t="s"><v>27</v></c>
          <c r="H7"><v>45505</v></c><c r="I7" t="s"><v>29</v></c>
          <c r="J7" t="s"><v>28</v></c><c r="K7"><v>500</v></c>
        </row>
        <row r="8">
          <c r="B8" t="s"><v>24</v></c><c r="J8"><v>9</v></c>
        </row>
      </sheetData></worksheet>`,
    },
  ], zlib);

  const parsed = await parseInventoryExcelBuffer(xlsxBuf, 'Control_Inventario.xlsx');
  assert.equal(parsed.sheetName, 'Inventario Extraído');
  assert.equal(parsed.headerRowNumber, 4);
  assert.equal(parsed.parsedRows.length, 3);
  assert.equal(parsed.issues.filter((i) => i.severity === 'ERROR').length, 1);
  assert.equal(parsed.parsedRows[0].item.category, 'ACCESORIOS');
  assert.equal(parsed.parsedRows[0].item.unit, 'Unid');
  assert.equal(parsed.parsedRows[0].item.location, '2A');
  assert.equal(parsed.parsedRows[0].item.photoUrl, '');
  assert.equal(parsed.parsedRows[2].item.quantity, 1100);
  assert.equal(parsed.parsedRows[2].item.manufacturingDate, '2024-08-01');
  assert.equal(parsed.parsedRows[2].item.expiryDate, '2027-06-01');
  assert.deepEqual(parsed.uniqueBrands, ['Klingspor', 'Petzl', 'Singingrock']);

  const grouped = buildInventoryItemGroups(
    parsed.parsedRows.map((r, idx) => ({ ...r.item, id: `it_${idx}` })),
    true
  );
  const mGroup = grouped.find((g) => g.isGrouped);
  assert.ok(mGroup);
  assert.equal(mGroup.title, 'Mosqueton');
  assert.equal(mGroup.items.length, 2);
  assert.equal(mGroup.totalQuantity, 5);
  assert.deepEqual(mGroup.distinctBrands, ['Singingrock', 'Petzl']);
  assert.deepEqual(mGroup.distinctLocations, ['2A', '2B']);

  // CSV semicolon test + explicit groupName
  const csv = 'Descripción;Categoría;Stock Inicial;Ubicación\nPintura A;Consumibles;10;A1\n';
  const csvParsed = await parseInventoryExcelBuffer(Buffer.from(csv, 'utf8'), 'bodega.csv');
  assert.equal(csvParsed.parsedRows.length, 1);
  assert.equal(csvParsed.parsedRows[0].item.location, 'A1');

  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');
  assert.ok(read('public', 'sw.js').includes('/js/inventory-excel.js'));
  assert.ok(read('public', 'js', 'views-inventory-modals.js').includes('openExcelImportFlow'));
  assert.ok(read('public', 'js', 'repository.js').includes('importExcelInventoryWithBackup'));
  assert.ok(read('firestore.rules').includes('match /inventoryBackups/{backupId}'));
  assert.ok(read('app', 'src', 'main', 'java', 'com', 'example', 'export', 'InventoryExcelImporter.kt').includes('parseBytes'));
});

test('Draft consumable auto-matching prioritizes project stock and UI/repository layers preserve sticky ficha, shared voice notes, and pending-entry exit', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');

  const inv = [
    { id: 'central_hi', name: 'Pintura RAL 7035', code: '7035-A', brand: 'Mankiewicz', quantity: 40, deleted: false },
    { id: 'proj_lo', name: 'Pintura RAL 7035', code: '7035-A', brand: 'Mankiewicz', quantity: 4, deleted: false },
    { id: 'sika_1', name: 'Sikaflex 521', code: '', brand: 'Sika', quantity: 10, deleted: false },
  ];
  const projInv = [{ id: 'pi_1', inventoryItemId: 'proj_lo', quantity: 4, deleted: false }];

  assert.equal(
    autoMatchConsumableLineToInventory({ id: 'l1', name: 'Pintura', code: ' 7035-a ' }, inv, projInv),
    'proj_lo'
  );
  assert.equal(
    autoMatchConsumableLineToInventory({ id: 'l2', name: 'sikaflex 521', brand: 'sika' }, inv, projInv),
    'sika_1'
  );
  assert.equal(
    autoMatchConsumableLineToInventory({ id: 'l3', name: 'Desconocido', brand: 'X' }, inv, projInv),
    ''
  );

  // Parity checks across Android, PWA, and Rules
  assert.ok(read('public', 'styles.css').includes('.modal-sticky-actions'));
  assert.ok(read('public', 'js', 'views-profiles.js').includes('modal-sticky-actions'));
  assert.ok(read('public', 'js', 'views-consumables.js').includes('Vincular con stock'));
  assert.ok(read('public', 'js', 'repository.js').includes('promoteConsumableListToOriginal'));
  assert.ok(read('public', 'js', 'repository.js').includes('attachExitToPendingApprovalRequest'));
  assert.ok(read('public', 'js', 'views-attendance.js').includes('findMemberPendingEntryRequest'));
  assert.ok(read('firestore.rules').includes('targetUserCode'));
  assert.ok(read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ConsumableListsScreen.kt').includes('Pasar a Original'));
  assert.ok(read('app', 'src', 'main', 'java', 'com', 'example', 'data', 'TurbineWorkRepository.kt').includes('attachExitToPendingApprovalRequest'));
});

test('Repair stage calendar workDays, optional future plannedDate, and executive Excel exporter (PWA + Android parity)', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');
  const { normalizeStagesForSave } = await import('./public/js/models.js');
  const {
    buildRepairTimelineRows,
    buildRepairCalendarLogEntries,
    buildRepairProgressWorkbookUint8Array,
  } = await import('./public/js/repair-excel.js');

  const normalized = normalizeStagesForSave([
    {
      stageId: 'st1',
      name: 'Inspección y Lijado',
      completed: true,
      completedDate: '2026-12-04',
      plannedDate: '2026-12-10',
      workDays: [
        { date: '04/12/2026', note: 'Cierre de etapa' },
        { date: '2/12/2026', note: 'Inicio inspección' },
        { date: '04/12/2026', note: '' },
      ],
    },
    {
      stageId: 'st2',
      name: 'Aplicación Fibra',
      completed: false,
      completedDate: '',
      plannedDate: '18/12/2026',
      workDays: [{ date: '05/12/2026', note: 'Preparación manta' }],
    },
    {
      stageId: 'st3',
      name: 'Gelcoat Final',
      completed: false,
      completedDate: '',
      plannedDate: '22/12/2026',
    },
  ]);

  assert.equal(normalized[0].completedDate, '04/12/2026');
  assert.deepEqual(normalized[0].workDays, [
    { date: '02/12/2026', note: 'Inicio inspección' },
    { date: '04/12/2026', note: 'Cierre de etapa' },
  ]);
  assert.equal(normalized[1].plannedDate, '18/12/2026');

  const project = { id: 'p_rep', name: 'Reparación Parque Sur', siteName: 'Chiloé', code: 'REP-09', projectType: 'REPARACION' };
  const tasks = [
    { id: 't1', title: 'Pala A · WTG-01', subtitle: 'WTG-01', sortOrder: 0, progressPercent: 33, observation: 'Viento moderado', stages: normalized },
  ];

  // Without optional future dates
  const tlReal = buildRepairTimelineRows(tasks, false);
  assert.equal(tlReal.length, 3);
  assert.equal(tlReal[0].statusLabel, 'Cumplido');
  assert.equal(tlReal[0].progressDisplayLabel, '33.3%');
  assert.equal(tlReal[1].statusLabel, 'En proceso (Calendario)');
  assert.equal(tlReal[1].dateDisplay, 'Sin fecha');
  assert.equal(buildRepairCalendarLogEntries(tasks, false).some((l) => l.entryKind.includes('Planificado')), false);

  const bytesReal = buildRepairProgressWorkbookUint8Array({ project, tasks, includeFutureDates: false });
  assert.equal(bytesReal[0], 0x50);
  assert.equal(bytesReal[1], 0x4b);
  const textReal = Buffer.from(bytesReal).toString('utf8');
  assert.ok(textReal.includes('sheet name="Checklist"'));
  assert.equal(textReal.includes('Checklist Ejecutivo'), false);
  assert.ok(textReal.includes('Cronograma Gantt'));
  assert.ok(textReal.includes('Bitácora Diaria'));
  assert.ok(textReal.includes('MATRIZ CHECKLIST DE PROCEDIMIENTOS'));
  assert.ok(textReal.includes('% Avance a la Fecha'));
  assert.equal(textReal.includes('Generado:'), false);
  assert.equal(textReal.includes('DÍAS CALENDARIO'), false);
  assert.ok(textReal.includes('◷ 02/12/2026'));
  assert.ok(textReal.includes('✓ 04/12/2026'));
  assert.ok(textReal.includes('◷ 05/12/2026'));
  assert.ok(textReal.includes('REPT(&quot;█&quot;'));
  assert.ok(textReal.includes('<conditionalFormatting'));
  assert.ok(textReal.includes('type="dataBar"'));
  assert.ok(textReal.includes('Inicio inspección'));
  assert.equal(textReal.includes('18/12/2026'), false);

  // With optional future dates enabled
  const tlFuture = buildRepairTimelineRows(tasks, true);
  assert.equal(tlFuture[1].statusLabel, 'Planificado (Tentativo)');
  assert.equal(tlFuture[1].dateDisplay, '18/12/2026 (Tentativo)');
  assert.equal(tlFuture[2].dateDisplay, '22/12/2026 (Tentativo)');
  assert.equal(buildRepairCalendarLogEntries(tasks, true).filter((l) => l.entryKind.includes('Planificado')).length, 2);

  const bytesFuture = buildRepairProgressWorkbookUint8Array({ project, tasks, includeFutureDates: true });
  const textFuture = Buffer.from(bytesFuture).toString('utf8');
  assert.ok(textFuture.includes('18/12/2026 (Tentativo)'));
  assert.ok(textFuture.includes('◌ Tent. 18/12/2026'));
  assert.ok(textFuture.includes('22/12/2026'));

  // Parity checks
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');
  assert.ok(read('public', 'sw.js').includes('/js/repair-excel.js'));
  assert.ok(read('public', 'js', 'views-projects.js').includes('openRepairStageCalendarModal'));
  assert.ok(read('public', 'js', 'views-projects.js').includes('openRepairProgressExcelModal'));
  assert.ok(read('public', 'js', 'views-projects.js').includes('openEditBladeRepairModal'));
  assert.ok(read('public', 'js', 'repository.js').includes('updateTaskDetails'));
  assert.ok(read('public', 'js', 'views-projects.js').includes('re-gantt-switch'));
  assert.ok(read('public', 'js', 'views-projects.js').includes('re-calendar-switch'));
  assert.ok(read('public', 'js', 'views-projects.js').includes('re-prerepair-switch'));
  assert.ok(read('public', 'js', 'views-projects.js').includes('re-observations-switch'));
});

test('Standalone attendance project and normalizeTimeHhMm enforce 30-member caps and HH:mm formatting', async () => {
  const { normalizeTimeHhMm, createStandaloneAttendanceProject } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');

  assert.equal(normalizeTimeHhMm('8:5'), '08:05');
  assert.equal(normalizeTimeHhMm('08:30:45'), '08:30');
  assert.equal(normalizeTimeHhMm(' 23:59 '), '23:59');
  assert.equal(normalizeTimeHhMm('25:00'), '');
  assert.equal(normalizeTimeHhMm(''), '');

  const manyAdmins = Array.from({ length: 42 }, (_, i) => `admin${i}@example.com`);
  const tiers = Object.fromEntries(manyAdmins.map((em, i) => [em, i === 0 ? 'PLATINUM' : 'NORMAL']));
  const proj = createStandaloneAttendanceProject({
    isCorporate: false,
    ownerId: 'uid_1',
    ownerEmail: 'user@example.com',
    adminEmails: manyAdmins,
    adminTiers: tiers,
  });
  assert.ok(proj.adminEmails.length <= 30);
  assert.ok(proj.memberEmails.length <= 30);
  assert.ok(proj.editorEmails.length <= 30);
  assert.ok(Object.keys(proj.adminTiers).length <= 30);
  assert.ok(proj.memberEmails.includes('user@example.com'));

  // Regression guard for JS approver inbox & chunked sync
  assert.ok(read('public', 'js', 'app.js').includes('standaloneSubKey: `${realApproverAdmin}|${workspaceApprover}|${canApproveSelf}|${isDisabledInWorkspace}|${refreshSeq}`'));
  assert.ok(read('public', 'js', 'repository.js').includes('getDocCacheFirst'));
  assert.ok(read('public', 'js', 'repository.js').includes('childRefs.slice(i, i + 350)'));
});

test('Attendance hardening: strict email+userCode ficha eligibility, orphan filtering, transactional sync & event audit contracts', async () => {
  const {
    hasValidAttendanceFicha,
    isAttendanceEligibleIdentity,
    predefinedProjectCrewMembers,
  } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');

  const validAlice = { id: 'wp_1', email: 'alice@acme.com', displayName: 'Alice', userCode: 'WTG-01' };
  const missingCodeBob = { id: 'wp_2', email: 'bob@acme.com', displayName: 'Bob', userCode: '' };
  const renamedCarlos = { id: 'wp_3', email: 'carlos.nuevo@acme.com', displayName: 'Carlos Nuevo', userCode: 'WTG-03' };
  const profiles = [validAlice, missingCodeBob, renamedCarlos];

  assert.equal(hasValidAttendanceFicha(validAlice), true);
  assert.equal(hasValidAttendanceFicha(missingCodeBob), false);
  assert.equal(hasValidAttendanceFicha({ email: 'sin-arroba', userCode: 'WTG-99' }), false);

  assert.equal(isAttendanceEligibleIdentity(profiles, 'alice@acme.com'), true);
  assert.equal(isAttendanceEligibleIdentity(profiles, 'bob@acme.com'), false);
  assert.equal(isAttendanceEligibleIdentity(profiles, 'huerfano@acme.com'), false);
  assert.equal(isAttendanceEligibleIdentity(profiles, 'carlos.viejo@acme.com', 'WTG-03'), true);

  const proj = {
    id: 'p_hard',
    memberEmails: ['alice@acme.com', 'bob@acme.com', 'huerfano@acme.com'],
    crewRoster: [
      { email: 'huerfano2@acme.com', displayName: 'Huérfano 2' },
      { email: 'carlos.viejo@acme.com', displayName: 'Carlos Viejo', userCode: 'WTG-03' },
    ],
  };
  const filtered = predefinedProjectCrewMembers(proj, [], profiles, '', '', true);
  assert.deepEqual(filtered.map((m) => m.email), ['alice@acme.com', 'carlos.nuevo@acme.com']);
  assert.equal(filtered[1].displayName, 'Carlos Nuevo');
  assert.equal(filtered[1].userCode, 'WTG-03');

  // Contract checks across PWA & Android hardening
  assert.ok(read('public', 'js', 'repository.js').includes('runTransaction'));
  assert.ok(read('public', 'js', 'repository.js').includes('writeAttendanceEventsBestEffort'));
  assert.ok(read('public', 'js', 'views-attendance.js').includes('cc-solo-exit-btn'));
  assert.ok(read('app', 'src', 'main', 'java', 'com', 'example', 'data', 'TurbineWorkRepository.kt').includes('db.runTransaction'));
  assert.ok(read('app', 'src', 'main', 'java', 'com', 'example', 'data', 'TurbineWorkRepository.kt').includes('writeAttendanceEventsBestEffort'));
  assert.ok(read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'AttendanceComponents.kt').includes('solo_self_exit_chip'));
  assert.ok(read('firestore.rules').includes('match /attendanceEvents/{eventId}'));
  assert.ok(read('firestore.rules').includes('match /standaloneAttendanceEvents/{eventId}'));
});

test('Excel exporters emit Desktop OOXML metadata, non-zero DOS ZIP headers, styles dxfs/tableStyles, and v33 SW cache', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');
  const { buildWorkbookUint8Array } = await import('./public/js/xlsx-exporter.js');
  const { buildRepairProgressWorkbookUint8Array } = await import('./public/js/repair-excel.js');
  const {
    ATTENDANCE_REMINDER_PRESETS,
    isProjectAttendanceExempt,
    predefinedProjectCrewMembers,
    normalizeReminderConfig,
    evaluateAttendanceRemindersForDay,
  } = await import('./public/js/models.js');
  const { buildPortableBackupBundle, parsePortableBackupJson } = await import('./public/js/backup.js');

  const attBytes = buildWorkbookUint8Array({
    records: [
      {
        id: 'r1',
        projectId: 'p1',
        projectName: 'Parque <A&B>',
        projectCode: 'PA-1',
        userEmail: 'tec@acme.com',
        userName: 'Ana & <Bob>',
        workType: 'PROYECTO',
        modality: 'NORMAL',
        dateKey: '2026-12-09',
        displayDate: '09/12/2026',
        monthKey: '2026-12',
        entryTime: '08:00',
        lunchTime: '',
        exitTime: '18:00',
      },
    ],
    projects: [{ id: 'p1', name: 'Parque <A&B>', code: 'PA-1' }],
    asOfDateKey: '2026-12-09',
  });
  const repBytes = buildRepairProgressWorkbookUint8Array({
    project: { id: 'p1', name: 'Reparación & <Sur>', code: 'REP-1', projectType: 'REPARACION' },
    tasks: [{ id: 't1', title: 'Pala <A>', progressPercent: 50, stages: [{ stageId: 's1', name: 'Lijado', completed: true, completedDate: '09/12/2026' }] }],
    includeFutureDates: false,
  });

  for (const bytes of [attBytes, repBytes]) {
    assert.equal(bytes[0], 0x50);
    assert.equal(bytes[1], 0x4b);
    assert.ok((bytes[10] | bytes[11] | bytes[12] | bytes[13]) !== 0);
    const str = Buffer.from(bytes).toString('utf8');
    assert.ok(str.includes('docProps/core.xml'));
    assert.ok(str.includes('docProps/app.xml'));
    assert.ok(str.includes('<dxfs count="0"/>'));
    assert.ok(str.includes('<tableStyles'));
    assert.ok(str.includes('<bookViews>'));
    assert.ok(str.includes('<calcPr'));
    assert.equal(str.includes('<t xml:space="preserve"></t>'), false);
  }

  const presetFreq = ATTENDANCE_REMINDER_PRESETS.find((p) => p.id === 'frecuente');
  assert.ok(presetFreq);
  const freq = normalizeReminderConfig({ ...presetFreq, mutedProjectIds: ['p_muted'] });
  assert.equal(freq.entryBeforeMinutes, 15);
  assert.equal(freq.entryAfterMinutes, 5);
  assert.equal(freq.entryAfterRepeatMinutes, 10);
  assert.equal(freq.exitAfterRepeatMinutes, 10);
  assert.deepEqual(freq.mutedProjectIds, ['p_muted']);

  const evalRep = evaluateAttendanceRemindersForDay({
    dateKey: '2026-12-09',
    nowMinuteOfDay: 8 * 60 + 20,
    scheduledWindow: [8 * 60, 18 * 60],
    hasEntryMarked: false,
    hasExitMarked: false,
    config: freq,
    firedOccurrenceKeys: ['2026-12-09_entry_before', '2026-12-09_entry_after'],
    projectLabel: 'Parque Norte',
  });
  assert.equal(evalRep.dueNotifications.length, 1);
  assert.equal(evalRep.dueNotifications[0].kind, 'ENTRY_AFTER_REPEAT');

  const proj = {
    id: 'p_ex',
    name: 'Parque Exento',
    ownerEmail: 'plat@acme.com',
    memberEmails: ['plat@acme.com', 'tec@acme.com'],
    attendanceExemptEmails: ['PLAT@ACME.COM'],
  };
  assert.equal(isProjectAttendanceExempt(proj, 'plat@acme.com'), true);
  assert.equal(isProjectAttendanceExempt(proj, 'tec@acme.com'), false);
  const profiles = [
    { email: 'plat@acme.com', displayName: 'Plat', userCode: 'ADM-1' },
    { email: 'tec@acme.com', displayName: 'Tec', userCode: 'TEC-1' },
  ];
  const crew = predefinedProjectCrewMembers(proj, [], profiles, '', '', true);
  assert.deepEqual(crew.map((m) => m.email), ['tec@acme.com']);

  const bundle = buildPortableBackupBundle({ projects: [proj], exportedByEmail: 'plat@acme.com' });
  const parsedBundle = parsePortableBackupJson(JSON.stringify(bundle));
  assert.deepEqual(parsedBundle.projects[0].attendanceExemptEmails, ['plat@acme.com']);

  const sw = fs.readFileSync(path.join(process.cwd(), 'public', 'sw.js'), 'utf8');
  assert.ok(/avance-wtg-pwa-v\d+/.test(sw));
});

test('Repair Excel emits 1 row per date, enforces monotonic per-date calibrated percents, omits Generado timestamp, and keeps Desktop OOXML', async () => {
  const {
    boundsForRepairDatePercent,
    normalizeOptionalPercent,
    normalizeStagesForSave,
    resolvedRepairDateCalibratedPercent,
    resolvedRepairReportedPercent,
    validateMonotonicRepairTaskPercents,
  } = await import('./public/js/models.js');
  const {
    buildRepairChecklistMatrix,
    buildRepairTimelineRows,
    buildRepairCalendarLogEntries,
    buildRepairProgressWorkbookUint8Array,
  } = await import('./public/js/repair-excel.js');
  const { buildPortableBackupBundle, parsePortableBackupJson } = await import('./public/js/backup.js');

  const stages = normalizeStagesForSave([
    {
      stageId: 'st1',
      name: 'Inspección inicial',
      completed: true,
      completedDate: '02/12/2026',
      calibratedPercent: 10.5,
      workDays: [
        { date: '01/12/2026', note: 'Inicio inspección', calibratedPercent: 6.0 },
        { date: '02/12/2026', note: 'Cierre inspección', calibratedPercent: 10.5 },
      ],
    },
    {
      stageId: 'st2',
      name: 'Laminado estructural',
      completed: true,
      completedDate: '04/12/2026',
      calibratedPercent: 22.0,
      workDays: [{ date: '04/12/2026', note: 'Laminado completo', calibratedPercent: 22.0 }],
    },
    {
      stageId: 'st3',
      name: 'Gelcoat final',
      completed: false,
      plannedDate: '20/12/2026',
    },
  ]);

  const preDaysValid = [{ date: '28/11/2026', note: 'Armado de plataforma previa', calibratedPercent: 3.5 }];
  assert.equal(validateMonotonicRepairTaskPercents(preDaysValid, stages), null);

  // Equal % on consecutive dates is permitted
  const equalStages = normalizeStagesForSave([
    {
      stageId: 'eq1',
      name: 'Inspección',
      completed: true,
      completedDate: '02/12/2026',
      workDays: [
        { date: '01/12/2026', calibratedPercent: 10.5 },
        { date: '02/12/2026', calibratedPercent: 10.5 },
      ],
    },
  ]);
  assert.equal(validateMonotonicRepairTaskPercents(preDaysValid, equalStages), null);

  // Later date strictly lower than earlier date is rejected
  const nonMonotonicStages = normalizeStagesForSave([
    {
      stageId: 'nm1',
      name: 'Inspección inicial',
      completed: true,
      completedDate: '02/12/2026',
      workDays: [
        { date: '01/12/2026', calibratedPercent: 12.0 },
        { date: '02/12/2026', calibratedPercent: 9.0 },
      ],
    },
  ]);
  const monoErr = validateMonotonicRepairTaskPercents(preDaysValid, nonMonotonicStages);
  assert.ok(monoErr && monoErr.includes('no puede ser menor'));

  // Bounds helper exposes previous minimum and future maximum
  const bMid = boundsForRepairDatePercent('02/12/2026', 0, preDaysValid, stages);
  assert.equal(bMid.minPercent, 6.0);
  assert.equal(bMid.minDate, '01/12/2026');
  assert.equal(bMid.maxPercent, 22.0);
  assert.equal(bMid.maxDate, '04/12/2026');

  const task = {
    id: 't_cal',
    title: 'Pala B',
    subtitle: 'WTG-02',
    sortOrder: 0,
    progressPercent: 66,
    calibratedProgressPercent: 22.0, // deliberately lower than mathematical 66.7%
    preRepairWorkDays: preDaysValid,
    stages,
    observation: 'Margen reservado para cierre',
  };

  // Fallback when unit-level calibratedProgressPercent is omitted -> uses latest chronological per-date %
  const taskAutoFromDates = { ...task, calibratedProgressPercent: null };
  assert.equal(resolvedRepairDateCalibratedPercent(taskAutoFromDates), 22.0);
  assert.equal(resolvedRepairReportedPercent(taskAutoFromDates), 22.0);

  const taskBladeA = {
    id: 't_blade_a',
    title: 'Pala A',
    subtitle: 'WTG-02',
    sortOrder: 1,
    progressPercent: 33,
    stages: normalizeStagesForSave([
      { stageId: 'a1', name: 'Inspección inicial', completed: true, completedDate: '01/12/2026' },
      { stageId: 'a2', name: 'Laminado estructural', completed: false, workDays: [{ date: '04/12/2026', note: 'Avance parcial' }] },
      { stageId: 'a3', name: 'Gelcoat final', completed: false, plannedDate: '24/12/2026' },
    ]),
  };

  assert.equal(normalizeOptionalPercent(120), 100);
  assert.equal(resolvedRepairReportedPercent(task), 22.0);

  // Matrix emits 1 row per date (Step 0 pre-repair + 2 dates on Step 1 + 1 date on Step 2 + 2 tentative dates on Step 3)
  const matrixWithNext = buildRepairChecklistMatrix([task, taskBladeA], true, true, true, true);
  assert.equal(matrixWithNext.length, 6);
  assert.equal(matrixWithNext[0].stepNumber, 0);
  assert.equal(matrixWithNext[0].stepName, 'Trabajos previos a la reparación');
  assert.equal(matrixWithNext[0].cells[0].displayText, '◆ 28/11/2026');
  assert.equal(matrixWithNext[0].cells[1].displayText, '—');
  assert.ok(Math.abs(matrixWithNext[0].cumulativeRatio - 0.035) < 0.0001);
  assert.equal(matrixWithNext[1].stepNumber, 1);
  assert.equal(matrixWithNext[1].stepName, 'Inspección inicial');
  assert.equal(matrixWithNext[1].cells[0].displayText, '◷ 01/12/2026');
  assert.equal(matrixWithNext[1].cells[1].displayText, '✓ 01/12/2026');
  assert.equal(matrixWithNext[2].stepNumber, 1);
  assert.equal(matrixWithNext[2].cells[0].displayText, '✓ 02/12/2026');
  assert.equal(matrixWithNext[2].cells[1].displayText, '—');
  assert.ok(Math.abs(matrixWithNext[2].cumulativeRatio - 0.105) < 0.0001);
  assert.equal(matrixWithNext[3].stepNumber, 2);
  assert.equal(matrixWithNext[3].stepName, 'Laminado estructural');
  assert.equal(matrixWithNext[3].doneCount, 1);
  assert.equal(matrixWithNext[3].cells[0].displayText, '✓ 04/12/2026');
  assert.equal(matrixWithNext[3].cells[1].displayText, '◷ 04/12/2026');
  assert.equal(matrixWithNext[4].stepNumber, 3);
  assert.equal(matrixWithNext[4].cells[0].displayText, '◌ Tent. 20/12/2026');
  assert.equal(matrixWithNext[5].stepNumber, 3);
  assert.equal(matrixWithNext[5].cells[1].displayText, '◌ Tent. 24/12/2026');

  const matrixNoPreNoObs = buildRepairChecklistMatrix([task], false, false, false, false);
  assert.equal(matrixNoPreNoObs.length, 3); // 01/12 (6%), 02/12 (10.5%) on step 1 + 04/12 (22%) on step 2
  assert.equal(matrixNoPreNoObs[0].stepNumber, 1);
  assert.ok(Math.abs(matrixNoPreNoObs[0].cumulativeRatio - 0.06) < 0.0001);
  assert.equal(matrixNoPreNoObs[1].stepNumber, 1);
  assert.ok(Math.abs(matrixNoPreNoObs[1].cumulativeRatio - 0.105) < 0.0001);
  assert.equal(matrixNoPreNoObs[2].stepNumber, 2);
  assert.ok(Math.abs(matrixNoPreNoObs[2].cumulativeRatio - 0.22) < 0.0001);
  assert.equal(matrixNoPreNoObs[0].observations, '—');

  // Timeline puts pre-repair day BEFORE Stage 1, with calibrated % and optional next steps
  const tlWithNext = buildRepairTimelineRows([task], true, true, true);
  assert.equal(tlWithNext.length, 4);
  assert.equal(tlWithNext[0].stageIndex, -1);
  assert.equal(tlWithNext[0].statusLabel, 'Trabajo previo');
  assert.equal(tlWithNext[0].dateDisplay, '28/11/2026');
  assert.equal(tlWithNext[1].progressDisplayLabel, '10.5%');
  assert.equal(tlWithNext[2].progressDisplayLabel, '22.0%');
  assert.ok(tlWithNext[3].nextStepsSummary.includes('Etapa final pendiente'));

  const tlNoNextNoPre = buildRepairTimelineRows([task], false, false, false);
  assert.equal(tlNoNextNoPre.length, 2); // Pre-repair + pending st3 omitted
  assert.equal(tlNoNextNoPre[0].nextStepsSummary, '');

  // Calendar logs include pre-repair day with calibrated date ratio when includePreRepair=true
  const logs = buildRepairCalendarLogEntries([task], false, true);
  assert.equal(logs[0].entryKind, 'Trabajos previos');
  assert.equal(logs[0].date, '28/11/2026');
  assert.ok(Math.abs(logs[0].taskProgressRatio - 0.035) < 0.0001);
  assert.equal(buildRepairCalendarLogEntries([task], false, false).some((l) => l.entryKind === 'Trabajos previos'), false);

  const project = { id: 'p_rep', name: 'San Pedro', siteName: 'Sur', code: 'SP-1', projectType: 'REPARACION' };
  const wbWithAll = Buffer.from(
    buildRepairProgressWorkbookUint8Array({
      project,
      tasks: [task, taskBladeA],
      includeFutureDates: true,
      includeNextSteps: true,
      includeGanttSheet: true,
      includeCalendarSheet: true,
      includePreRepair: true,
      includeObservations: true,
    })
  ).toString('utf8');
  assert.ok(wbWithAll.includes('CHECKLIST DE REPARACIÓN'));
  assert.equal(wbWithAll.includes('Generado:'), false);
  assert.equal(wbWithAll.includes('Checklist Ejecutivo'), false);
  assert.equal(wbWithAll.includes('DÍAS CALENDARIO'), false);
  assert.ok(wbWithAll.includes('MATRIZ CHECKLIST DE PROCEDIMIENTOS'));
  assert.ok(wbWithAll.includes('% Avance a la Fecha'));
  assert.equal(wbWithAll.includes('>Cumplimiento<'), false);
  assert.equal(wbWithAll.includes('>% Paso<'), false);
  assert.equal(wbWithAll.includes('>Barra de Paso<'), false);
  assert.ok(wbWithAll.includes('Trabajos previos a la reparación'));
  assert.ok(wbWithAll.includes('Inspección inicial'));
  assert.ok(wbWithAll.includes('Laminado estructural'));
  assert.ok(wbWithAll.includes('Gelcoat final'));
  assert.ok(wbWithAll.includes('◷ 01/12/2026'));
  assert.ok(wbWithAll.includes('✓ 02/12/2026'));
  assert.ok(wbWithAll.includes('✓ 04/12/2026'));
  assert.ok(wbWithAll.includes('◷ 04/12/2026'));
  assert.ok(wbWithAll.includes('◌ Tent. 20/12/2026'));
  assert.ok(wbWithAll.includes('MAX(0,MIN(10,ROUND('));
  assert.ok(wbWithAll.includes('REPT(&quot;█&quot;'));
  assert.ok(wbWithAll.includes('░░'));
  assert.ok(wbWithAll.includes('<conditionalFormatting'));
  assert.ok(wbWithAll.includes('type="dataBar"'));
  assert.ok(wbWithAll.includes('COUNTIF('));
  assert.ok(wbWithAll.includes('t="str"'));
  assert.ok(wbWithAll.includes('ETAPAS CUMPLIDAS POR PALA'));
  assert.ok(wbWithAll.includes('% AVANCE OFICIAL REPORTADO'));
  assert.ok(wbWithAll.includes('CRONOGRAMA GANTT DE REPARACIÓN'));
  assert.ok(wbWithAll.includes('BITÁCORA DIARIA —'));
  assert.ok(wbWithAll.includes('0.2200'));
  assert.ok(wbWithAll.includes('0.1050'));
  assert.ok(wbWithAll.includes('0.0600'));
  assert.ok(wbWithAll.includes('0.0350'));
  // Client-facing % must NOT leak mathematical baseline hints
  assert.equal(wbWithAll.includes('base etapas'), false);
  assert.equal(wbWithAll.includes('Incluye % calibrado'), false);

  // Without optional pre-repair & observations across all 3 sheets
  const wbNoPreNoObs = Buffer.from(
    buildRepairProgressWorkbookUint8Array({
      project,
      tasks: [task],
      includeFutureDates: false,
      includeNextSteps: false,
      includeGanttSheet: true,
      includeCalendarSheet: true,
      includePreRepair: false,
      includeObservations: false,
    })
  ).toString('utf8');
  assert.equal(wbNoPreNoObs.includes('Trabajos previos a la reparación'), false);
  assert.equal(wbNoPreNoObs.includes('TRABAJOS PREVIOS'), false);
  assert.equal(wbNoPreNoObs.includes('Observaciones del Paso'), false);
  assert.equal(wbNoPreNoObs.includes('Observaciones y Días'), false);
  assert.equal(wbNoPreNoObs.includes('Observación del Día'), false);
  assert.equal(wbNoPreNoObs.includes('Armado de plataforma previa'), false);
  assert.ok(wbNoPreNoObs.includes('0.0600'));
  assert.ok(wbNoPreNoObs.includes('0.1050'));
  assert.ok(wbNoPreNoObs.includes('0.2200'));

  // Single-sheet Checklist-only export omits Gantt and Bitácora sheets
  const wbChecklistOnly = Buffer.from(
    buildRepairProgressWorkbookUint8Array({
      project,
      tasks: [task],
      includeFutureDates: false,
      includeNextSteps: false,
      includeGanttSheet: false,
      includeCalendarSheet: false,
      includePreRepair: false,
      includeObservations: false,
    })
  ).toString('utf8');
  assert.ok(wbChecklistOnly.includes('sheet name="Checklist"'));
  assert.equal(wbChecklistOnly.includes('Cronograma Gantt'), false);
  assert.equal(wbChecklistOnly.includes('Bitácora Diaria'), false);
  assert.equal(wbChecklistOnly.includes('xl/worksheets/sheet2.xml'), false);
  assert.equal(wbChecklistOnly.includes('20/12/2026'), false);
  assert.equal(wbChecklistOnly.includes('Gelcoat final'), false);

  // Backup round-trip preserves calibration + preRepairWorkDays
  const bundle = buildPortableBackupBundle({
    projects: [project],
    tasksByProject: { [project.id]: [task] },
    exportedByEmail: 'plat@acme.com',
  });
  const parsed = parsePortableBackupJson(JSON.stringify(bundle));
  const restoredTask = parsed.projects[0].tasks[0];
  assert.equal(restoredTask.calibratedProgressPercent, 22.0);
  assert.equal(restoredTask.preRepairWorkDays[0].date, '28/11/2026');
  assert.equal(restoredTask.preRepairWorkDays[0].calibratedPercent, 3.5);
  assert.equal(restoredTask.stages[0].calibratedPercent, 10.5);
});

test('Attendance exemptions keep remaining group members markable and iOS PWA clock-in avoids ungesture GPS/IDB stalls', async () => {
  const {
    isProjectAttendanceExempt,
    predefinedProjectCrewMembers,
  } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');

  // 1) Exempting one Platinum/Gold admin or member only removes that exempt person from predefined crew
  const project = {
    id: 'p_group',
    name: 'Parque Grupo',
    ownerEmail: 'admin.plat@acme.com',
    adminEmails: ['admin.plat@acme.com'],
    memberEmails: ['admin.plat@acme.com', 'sup@acme.com', 'tec1@acme.com', 'tec2@acme.com'],
    attendanceExemptEmails: ['admin.plat@acme.com'],
  };
  const profiles = [
    { email: 'admin.plat@acme.com', displayName: 'Admin Plat', userCode: 'ADM-01' },
    { email: 'sup@acme.com', displayName: 'Supervisor', userCode: 'SUP-01' },
    { email: 'tec1@acme.com', displayName: 'Tecnico 1', userCode: 'TEC-01' },
    { email: 'tec2@acme.com', displayName: 'Tecnico 2', userCode: 'TEC-02' },
  ];
  const roster = predefinedProjectCrewMembers(project, [], profiles, 'admin.plat@acme.com', 'Admin Plat', true);
  assert.equal(isProjectAttendanceExempt(project, 'admin.plat@acme.com'), true);
  assert.equal(isProjectAttendanceExempt(project, 'sup@acme.com'), false);
  assert.deepEqual(
    roster.map((m) => m.email),
    ['sup@acme.com', 'tec1@acme.com', 'tec2@acme.com']
  );

  // Even if an exempt member tries to be re-added via extraMembers, predefinedProjectCrewMembers excludes ONLY them
  const rosterWithExtraAttempt = predefinedProjectCrewMembers(
    project,
    [
      { email: 'admin.plat@acme.com', displayName: 'Admin Plat', userCode: 'ADM-01' },
      { email: 'tec3@acme.com', displayName: 'Tecnico 3', userCode: 'TEC-03' },
    ],
    [...profiles, { email: 'tec3@acme.com', displayName: 'Tecnico 3', userCode: 'TEC-03' }],
    'admin.plat@acme.com',
    'Admin Plat',
    true
  );
  assert.deepEqual(
    rosterWithExtraAttempt.map((m) => m.email),
    ['sup@acme.com', 'tec1@acme.com', 'tec2@acme.com', 'tec3@acme.com']
  );

  // 2) Web PWA click handler declares extraForProject cleanly & wraps attendance actions in try/catch
  const attSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-attendance.js'), 'utf8');
  assert.ok(attSrc.includes('const extraForProject = (state.attExtraMembersByProject || {})[project.id] || [];'));
  assert.ok(attSrc.includes("console.error('[Attendance] action error:'"));
  assert.ok(attSrc.includes('async function canAutoWarmGpsOnModalOpen()'));
  assert.ok(attSrc.includes('canAutoWarmGpsOnModalOpen().then((allowWarm) =>'));
  assert.ok(attSrc.includes("Selecciona al menos un integrante con ficha y código."));

  // 3) iOS Safari / standalone PWA Firestore single-tab persistence, transaction timeout, and shorter GPS fallback
  const fbSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'firebase-config.js'), 'utf8');
  assert.ok(fbSrc.includes('persistentSingleTabManager'));
  assert.ok(fbSrc.includes('isIosSafari() || isIosStandalone()'));
  assert.ok(fbSrc.includes('persistentSingleTabManager({ forceOwnership: true })'));

  const repoSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'repository.js'), 'utf8');
  assert.ok(repoSrc.includes('async function runTransactionWithTimeout('));
  assert.ok(repoSrc.includes('await runTransactionWithTimeout(async (tx) => {'));

  const uiSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'ui-helpers.js'), 'utf8');
  assert.ok(uiSrc.includes('timeout: 3000'));
  assert.ok(uiSrc.includes('padding:16px 16px calc(24px + var(--safe-bottom));overflow-y:auto;'));

  // 4) requestLiveGpsFix handles permission denial immediately within user gesture without stalling
  clearCachedGpsCoordinates();
  const prevWindow = globalThis.window;
  globalThis.window = { isSecureContext: true };
  try {
    const deniedRes = await requestLiveGpsFix({
      forceFresh: true,
      geo: {
        getCurrentPosition: (_ok, errCb) => errCb({ code: 1 }),
      },
    });
    assert.equal(deniedRes.ok, false);
    assert.equal(deniedRes.denied, true);
    assert.ok(deniedRes.error.includes('iPhone'));
  } finally {
    globalThis.window = prevWindow;
  }
});

test('Attendance cleanup removes Feriado toggle, worked hours/overtime calculations from Excel/UI, and uses clickable category calendar in Ficha', async () => {
  const {
    buildAttendanceWhatsAppMessage,
    buildAttendanceTelegramHtmlMessage,
    computeUserMonthlyProfileStats,
  } = await import('./public/js/models.js');
  const { buildWorkbookUint8Array } = await import('./public/js/xlsx-exporter.js');

  const wa = buildAttendanceWhatsAppMessage({
    isEntry: true,
    projectName: 'Parque Sur',
    displayDate: '05/12/2026',
    timeHhMm: '08:00',
    members: [{ email: 'ana@acme.com', displayName: 'Ana' }],
    isHoliday: true,
  });
  assert.equal(wa.includes('Día: Feriado'), false);

  const tg = buildAttendanceTelegramHtmlMessage({
    isEntry: true,
    projectName: 'Parque Sur',
    displayDate: '05/12/2026',
    timeHhMm: '08:00',
    members: [{ email: 'ana@acme.com', displayName: 'Ana' }],
    isHoliday: true,
  });
  assert.equal(tg.includes('Feriado'), false);

  const stats = computeUserMonthlyProfileStats({
    allRecords: [
      {
        id: 'r1',
        userEmail: 'ana@acme.com',
        userName: 'Ana',
        projectId: 'p1',
        projectName: 'Parque Sur',
        workType: 'PROYECTO',
        dateKey: '2026-12-05', // Saturday
        displayDate: '05/12/2026',
        monthKey: '2026-12',
        entryTime: '08:00',
        lunchTime: '13:00',
        exitTime: '17:00',
        holiday: true,
      },
    ],
    monthKey: '2026-12',
    targetUserEmail: 'ana@acme.com',
    targetDisplayName: 'Ana',
    asOfDateKey: '2026-12-05',
  });
  assert.equal(stats.extra100DaysCount, 0);
  const satDay = stats.calendarDays.find((d) => d.dayOfMonth === 5);
  assert.equal(satDay.category, 'PROJECT');

  const xlsxBytes = buildWorkbookUint8Array({
    records: [
      {
        id: 'r1',
        projectId: 'p1',
        projectName: 'Parque Sur',
        projectCode: 'PS-1',
        userEmail: 'ana@acme.com',
        userName: 'Ana',
        workType: 'PROYECTO',
        modality: 'NORMAL',
        dateKey: '2026-12-05',
        displayDate: '05/12/2026',
        monthKey: '2026-12',
        entryTime: '08:00',
        lunchTime: '13:00',
        exitTime: '17:00',
        holiday: true,
      },
    ],
    projects: [{ id: 'p1', name: 'Parque Sur', code: 'PS-1' }],
    asOfDateKey: '2026-12-05',
  });
  const xmlText = Buffer.from(xlsxBytes).toString('utf8');
  assert.ok(xmlText.includes('Resumen de asistencia por integrante (días)'));
  assert.ok(xmlText.includes('Días Proyecto'));
  assert.ok(xmlText.includes('08:00-17:00'));
  assert.equal(xmlText.includes('Horas totales (h)'), false);
  assert.equal(xmlText.includes('Extra 50% (h)'), false);
  assert.equal(xmlText.includes('Extra 100% (h)'), false);
  assert.equal(xmlText.includes('Horas por semana'), false);
  assert.equal(xmlText.includes('100% Extra'), false);
  assert.equal(xmlText.includes('0.00 h'), false);

  const fs = (await import('node:fs')).default;
  const path = (await import('node:path')).default;
  const attSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-attendance.js'), 'utf8');
  assert.equal(attSrc.includes('toggle-att-holiday'), false);
  assert.equal(attSrc.includes('para confirmar y enviar a Telegram'), false);
  assert.equal(attSrc.includes('pd-holiday-btn'), false);

  const profSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-profiles.js'), 'utf8');
  assert.ok(profSrc.includes('select-self-cal-day'));
  assert.equal(profSrc.includes('Horas por semana'), false);
  assert.equal(profSrc.includes('100% Extra'), false);
});

test('General calendar, marking settings toggles, PROJECT_CASA_SPLIT, official bodeguero PROYECTO override, grouped records, inbox filters, and pending reminder suppression', async () => {
  const {
    buildGeneralAttendanceDayOverview,
    buildGeneralCalendarMonthMap,
    computeUserMonthlyProfileStats,
    defaultAttendanceMarkingSettings,
    groupAttendanceRecordsForHistory,
    isOfficialBodegueroMember,
    pastSelectableTypesFor,
    selectableWorkTypesFor,
  } = await import('./public/js/models.js');
  const fs = (await import('node:fs')).default;
  const path = (await import('node:path')).default;

  // 1. Marking settings toggles control VIAJE, CONGRESO, CURSO, OFICINA visibility
  const defSettings = defaultAttendanceMarkingSettings();
  assert.deepEqual(defSettings, { showViaje: true, showCongreso: true, showCurso: true, showOficina: true, userSettings: {} });
  const hiddenSettings = { showViaje: false, showCongreso: false, showCurso: false };
  assert.deepEqual(
    selectableWorkTypesFor(false, false, true, hiddenSettings),
    ['PROYECTO', 'BODEGA']
  );
  assert.deepEqual(
    selectableWorkTypesFor(true, false, true, hiddenSettings),
    ['OFICINA']
  );
  assert.deepEqual(
    pastSelectableTypesFor(hiddenSettings),
    ['PROYECTO', 'BODEGA']
  );
  assert.equal(
    selectableWorkTypesFor(false, false, true, { showViaje: true, showCongreso: false, showCurso: true }).includes('CONGRESO'),
    false
  );

  // 2. PROJECT_CASA_SPLIT for displaced project days with no entered hours
  const dispProj = { id: 'p_disp', name: 'Parque Norte', code: 'PN-1', displaced: true };
  const splitStats = computeUserMonthlyProfileStats({
    allRecords: [
      {
        id: 'r1',
        projectId: 'p_disp',
        projectName: 'Parque Norte',
        userEmail: 'ana@acme.com',
        userName: 'Ana',
        workType: 'PROYECTO',
        dateKey: '2026-12-01',
        displayDate: '01/12/2026',
        monthKey: '2026-12',
        entryTime: '08:00',
        exitTime: '18:00',
      },
    ],
    monthKey: '2026-12',
    targetUserEmail: 'ana@acme.com',
    targetDisplayName: 'Ana',
    projects: [dispProj],
    asOfDateKey: '2026-12-03',
  });
  const day2 = splitStats.calendarDays.find((d) => d.dayOfMonth === 2);
  assert.equal(day2.category, 'PROJECT_CASA_SPLIT');
  assert.equal(splitStats.projectDaysCount, 3);

  // 3. Official bodeguero detection distinguishes official BODEGUERO from temporary warehouse keeper or admin
  const projBod = {
    id: 'p_b1',
    name: 'Parque Sur',
    ownerEmail: 'admin@acme.com',
    adminEmails: ['admin@acme.com'],
    supervisorEmails: ['sup@acme.com'],
    bodegueroEmails: ['bod@acme.com', 'tempbod@acme.com'],
    memberEmails: ['admin@acme.com', 'sup@acme.com', 'bod@acme.com', 'tempbod@acme.com', 'tec@acme.com'],
  };
  const profiles = [
    { email: 'admin@acme.com', displayName: 'Admin', userCode: 'ADM-1', role: 'ADMIN', adminTier: 'PLATINUM' },
    { email: 'sup@acme.com', displayName: 'Sup', userCode: 'SUP-1', role: 'SUPERVISOR' },
    { email: 'bod@acme.com', displayName: 'Bod Oficial', userCode: 'BOD-1', role: 'BODEGUERO' },
    { email: 'tempbod@acme.com', displayName: 'Bod Temp', userCode: 'TEC-2', role: 'EDITOR', temporaryWarehouseKeeper: true },
    { email: 'tec@acme.com', displayName: 'Tecnico', userCode: 'TEC-1', role: 'EDITOR' },
  ];
  assert.equal(isOfficialBodegueroMember(projBod, 'bod@acme.com', profiles), true);
  assert.equal(isOfficialBodegueroMember(projBod, 'tempbod@acme.com', profiles), false);
  assert.equal(isOfficialBodegueroMember(projBod, 'admin@acme.com', profiles), false);
  assert.equal(isOfficialBodegueroMember(projBod, 'tec@acme.com', profiles), false);

  // 4. Grouped crew records merge joint entry including official bodeguero stored as BODEGA
  const crewRecords = [
    {
      id: 'rec_tec',
      projectId: 'p_b1',
      projectName: 'Parque Sur',
      projectCode: 'PS-1',
      userEmail: 'tec@acme.com',
      userName: 'Tecnico',
      workType: 'PROYECTO',
      modality: 'NORMAL',
      dateKey: '2026-12-03',
      displayDate: '03/12/2026',
      monthKey: '2026-12',
      entryTime: '08:00',
      lunchTime: '13:00',
      exitTime: '18:00',
      markedByEmail: 'sup@acme.com',
      markedAtMillis: 1000,
    },
    {
      id: 'rec_bod',
      projectId: 'p_b1',
      projectName: 'Parque Sur',
      projectCode: 'PS-1',
      userEmail: 'bod@acme.com',
      userName: 'Bod Oficial',
      workType: 'BODEGA',
      modality: 'NORMAL',
      dateKey: '2026-12-03',
      displayDate: '03/12/2026',
      monthKey: '2026-12',
      entryTime: '08:00',
      lunchTime: '13:00',
      exitTime: '18:00',
      markedByEmail: 'sup@acme.com',
      markedAtMillis: 1001,
    },
  ];
  const grouped = groupAttendanceRecordsForHistory(crewRecords);
  assert.equal(grouped.length, 1);
  assert.equal(grouped[0].isGroup, true);
  assert.equal(grouped[0].records.length, 2);

  // 5. General calendar overview includes pending requests in markingMembers and omits globally exempt users from unmarkedMembers
  const projWithExempt = {
    ...projBod,
    attendanceExemptEmails: ['admin@acme.com'],
  };
  const pendingReqs = [
    {
      id: 'req_1',
      status: 'PENDING',
      requestType: 'ENTRY',
      projectId: 'p_b1',
      projectName: 'Parque Sur',
      dateKey: '2026-12-03',
      targetUserEmail: 'tempbod@acme.com',
      requesterEmail: 'sup@acme.com',
      workType: 'PROYECTO',
      entryTime: '08:15',
    },
  ];
  const overview = buildGeneralAttendanceDayOverview({
    dateKey: '2026-12-03',
    workerProfiles: profiles,
    projects: [projWithExempt],
    allRecords: crewRecords,
    allApprovalRequests: pendingReqs,
  });
  assert.deepEqual(
    overview.markingMembers.map((m) => m.email).sort(),
    ['bod@acme.com', 'tec@acme.com', 'tempbod@acme.com']
  );
  assert.equal(overview.markingMembers.find((m) => m.email === 'tempbod@acme.com')?.hasPendingRequest, true);
  assert.deepEqual(
    overview.unmarkedMembers.map((m) => m.email),
    ['sup@acme.com']
  );

  const monthMap = buildGeneralCalendarMonthMap({
    monthKey: '2026-12',
    workerProfiles: profiles,
    projects: [projWithExempt],
    allRecords: crewRecords,
    allApprovalRequests: pendingReqs,
  });
  assert.equal(monthMap.get('2026-12-03').markingCount, 3);
  assert.equal(monthMap.get('2026-12-03').pendingCount, 1);
  assert.equal(monthMap.get('2026-12-03').unmarkedCount, 1);

  // 6. Verify PWA views & app logic have required UI/behavior updates
  const attSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-attendance.js'), 'utf8');
  assert.equal(attSrc.includes('Detalle por integrante'), false);
  assert.ok(attSrc.includes('Ajustes generales asistencias'));
  assert.ok(attSrc.includes('Calendario general ·'));
  assert.ok(attSrc.includes('open-general-settings'));
  assert.ok(attSrc.includes('toggle-group-record-expand'));

  const profSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-profiles.js'), 'utf8');
  assert.equal(profSrc.includes('kpi-grid'), false);
  assert.equal(profSrc.includes('Bandeja del Supervisor'), false);
  assert.ok(profSrc.includes('set-inbox-filter'));
  assert.ok(profSrc.includes('cal-register-hours'));
  assert.ok(profSrc.includes('cal-modify-hours'));
  assert.ok(profSrc.includes('cal-missing-exit'));
  assert.ok(profSrc.includes('PROJECT_CASA_SPLIT'));

  const appSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'app.js'), 'utf8');
  assert.ok(appSrc.includes('resolveAttendanceDayReminderMarkStatus'));
  assert.ok(appSrc.includes('observeWorkspaceAttendanceSettings'));

  assert.equal(attSrc.includes('Bandeja del Supervisor'), false);
  assert.ok(attSrc.includes('att-color-legend'));
  assert.ok(attSrc.includes('select-general-member'));
  assert.ok(attSrc.includes('gs-disable-all-btn'));
});

test('Per-user marking settings, disable-all, calendar hasMissingExit, and assigned project routing', async () => {
  const {
    STANDALONE_BODEGA_PROJECT_ID,
    STANDALONE_OFICINA_PROJECT_ID,
    APPROVAL_TYPES,
    buildGeneralAttendanceDayOverview,
    computeUserMonthlyProfileStats,
    disableMarkingSettingsForAll,
    isWorkTypeEnabledBySettings,
    pastSelectableTypesFor,
    resolveAssignedProjectForAttendanceMember,
  } = await import('./public/js/models.js');

  // 1. Only Gold/Platinum approve all attendance types
  for (const key of Object.keys(APPROVAL_TYPES)) {
    assert.equal(APPROVAL_TYPES[key].requiresAdminOnly, true);
  }

  // 2. Per-user marking settings & disable-all
  const settings = {
    showViaje: true,
    showCongreso: true,
    showCurso: false,
    userSettings: {
      'juan@acme.com': { showViaje: false, showCongreso: true, showCurso: true },
    },
  };
  assert.equal(isWorkTypeEnabledBySettings('VIAJE', settings, 'juan@acme.com'), false);
  assert.equal(isWorkTypeEnabledBySettings('CURSO', settings, 'juan@acme.com'), true);
  assert.equal(isWorkTypeEnabledBySettings('VIAJE', settings, 'otro@acme.com'), true);
  assert.equal(pastSelectableTypesFor(settings, 'juan@acme.com').includes('VIAJE'), false);
  assert.equal(pastSelectableTypesFor(settings, 'juan@acme.com').includes('CURSO'), true);

  const {
    applyGlobalMarkingFieldSetting,
    TODAY_FIXED_WORK_TYPES: TODAY_TYPES,
  } = await import('./public/js/models.js');
  assert.equal(TODAY_TYPES.includes('OFICINA'), false);
  assert.equal(pastSelectableTypesFor(settings, 'otro@acme.com', false, false).includes('OFICINA'), false);

  const disabled = disableMarkingSettingsForAll(settings, ['juan@acme.com', 'otro@acme.com']);
  assert.equal(disabled.showViaje, false);
  assert.equal(disabled.showCongreso, false);
  assert.equal(disabled.showCurso, false);
  assert.equal(isWorkTypeEnabledBySettings('VIAJE', disabled, 'juan@acme.com'), false);
  assert.equal(isWorkTypeEnabledBySettings('CURSO', disabled, 'otro@acme.com'), false);

  const globalViajeOn = applyGlobalMarkingFieldSetting(disabled, 'showViaje', true);
  assert.equal(globalViajeOn.showViaje, true);
  assert.equal(isWorkTypeEnabledBySettings('VIAJE', globalViajeOn, 'juan@acme.com'), true);
  assert.equal(isWorkTypeEnabledBySettings('CURSO', globalViajeOn, 'juan@acme.com'), false);

  // 3. Calendar hasMissingExit & general day entry-only detection + assigned project routing
  const proj = {
    id: 'p_route',
    name: 'Parque Central',
    code: '110',
    memberEmails: ['juan@acme.com'],
    editorEmails: ['juan@acme.com'],
    deleted: false,
  };
  const profiles = [
    {
      email: 'juan@acme.com',
      displayName: 'Juan Tec',
      role: 'EDITOR',
      userCode: 'T-01',
      projectAssignments: [{ projectId: 'p_route' }],
    },
    {
      email: 'corp@acme.com',
      displayName: 'Sofia Corp',
      role: 'ADMIN',
      adminTier: 'CORPORATE',
      userCode: 'C-01',
    },
    {
      email: 'bod@acme.com',
      displayName: 'Luis Bod',
      role: 'BODEGUERO',
      userCode: 'B-01',
    },
  ];
  const records = [
    {
      id: 'rec_entry_only',
      projectId: 'p_route',
      projectName: 'Parque Central',
      userEmail: 'juan@acme.com',
      userName: 'Juan Tec',
      dateKey: '2026-12-04',
      displayDate: '04/12/2026',
      monthKey: '2026-12',
      entryTime: '08:00',
      exitTime: null,
      workType: 'PROYECTO',
    },
    {
      id: 'rec_complete',
      projectId: 'p_route',
      projectName: 'Parque Central',
      userEmail: 'juan@acme.com',
      userName: 'Juan Tec',
      dateKey: '2026-12-05',
      displayDate: '05/12/2026',
      monthKey: '2026-12',
      entryTime: '08:00',
      exitTime: '18:00',
      workType: 'PROYECTO',
    },
  ];
  const calStats = computeUserMonthlyProfileStats({
    allRecords: records,
    monthKey: '2026-12',
    targetUserEmail: 'juan@acme.com',
    targetDisplayName: 'Juan Tec',
    projects: [proj],
    workerProfiles: profiles,
    asOfDateKey: '2026-12-05',
  });
  assert.equal(calStats.calendarDays.find((d) => d.dayOfMonth === 4).hasMissingExit, true);
  assert.equal(calStats.calendarDays.find((d) => d.dayOfMonth === 5).hasMissingExit, false);

  const dayOverview = buildGeneralAttendanceDayOverview({
    dateKey: '2026-12-04',
    workerProfiles: profiles,
    projects: [proj],
    allRecords: records,
    allApprovalRequests: [],
  });
  const juanOverview = dayOverview.markingMembers.find((m) => m.email === 'juan@acme.com');
  assert.equal(juanOverview.isCompleted, false);
  assert.equal(juanOverview.assignedProjectId, 'p_route');

  assert.equal(
    resolveAssignedProjectForAttendanceMember('juan@acme.com', '', [proj], profiles),
    'p_route'
  );
  assert.equal(
    resolveAssignedProjectForAttendanceMember('corp@acme.com', '', [proj], profiles),
    STANDALONE_OFICINA_PROJECT_ID
  );
  assert.equal(
    resolveAssignedProjectForAttendanceMember('bod@acme.com', '', [proj], profiles),
    STANDALONE_BODEGA_PROJECT_ID
  );

  // Corporate profile listed inside field project's adminEmails/memberEmails still routes to OFICINA
  const projWithCorpMember = {
    ...proj,
    adminEmails: ['corp@acme.com'],
    memberEmails: ['juan@acme.com', 'corp@acme.com'],
  };
  assert.equal(
    resolveAssignedProjectForAttendanceMember('corp@acme.com', '', [projWithCorpMember], profiles),
    STANDALONE_OFICINA_PROJECT_ID
  );

  // 4. Verify streamlined attendance UI, highlighted Ing/Sal pills, GPS gating, & Corporate + temporaryWarehouseKeeper clamping
  const fs = (await import('node:fs')).default;
  const path = (await import('node:path')).default;
  const { computeEffectiveCapabilities } = await import('./public/js/models.js');
  const corpTempBodProfiles = [
    {
      email: 'corp@acme.com',
      displayName: 'Sofia Corp',
      role: 'ADMIN',
      adminTier: 'CORPORATE',
      temporaryWarehouseKeeper: true,
      userCode: 'C-01',
      projectAssignments: [{ projectId: 'p_route' }],
    },
  ];
  const corpTempCaps = computeEffectiveCapabilities(
    [projWithCorpMember],
    corpTempBodProfiles,
    'corp@acme.com',
    'corp_uid',
    null
  );
  assert.equal(corpTempCaps.effectiveAdminTier, 'CORPORATE');
  assert.equal(corpTempCaps.isCorporateSolo, true);
  assert.equal(corpTempCaps.canApproveAllAttendanceRequests, false);
  assert.equal(
    resolveAssignedProjectForAttendanceMember('corp@acme.com', 'p_route', [projWithCorpMember], corpTempBodProfiles),
    STANDALONE_OFICINA_PROJECT_ID
  );
  const corpPastTypes = pastSelectableTypesFor(settings, 'corp@acme.com', true, false);
  assert.equal(corpPastTypes.includes('PROYECTO'), false);
  assert.equal(corpPastTypes.includes('OFICINA'), true);

  const attSrc2 = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-attendance.js'), 'utf8');
  assert.ok(attSrc2.includes('Reporte Mensual (Excel)'));
  assert.ok(attSrc2.includes('Fecha anterior'));
  assert.ok(attSrc2.includes('renderProfileCalendarBlockHtml'));
  assert.ok(attSrc2.includes('renderTimePillsHtml'));
  assert.ok(attSrc2.includes('att-modal-time-card'));
  assert.ok(attSrc2.includes('gs-switch-row'));
  assert.ok(attSrc2.includes('select-att-cal-day'));
  assert.ok(attSrc2.includes('lockedSoloEmail'));
  assert.ok(attSrc2.includes('att-dest-scroll'));
  assert.equal(attSrc2.includes('att-project-pill'), false);
  assert.equal(attSrc2.includes("action === 'select-general-member' && rawTargetDate >= todayKey"), false);

  const androidAttScreen = fs.readFileSync(
    path.join(process.cwd(), 'app', 'src', 'main', 'java', 'com', 'example', 'ui', 'AttendanceScreen.kt'),
    'utf8'
  );
  assert.equal(androidAttScreen.includes('active_destination_pill'), false);

  const profSrc2 = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-profiles.js'), 'utf8');
  assert.ok(profSrc2.includes('renderTimePillsHtml'));
  assert.ok(profSrc2.includes('att-time-pill is-entry'));
  assert.ok(profSrc2.includes('att-time-pill is-exit'));
  assert.ok(profSrc2.includes('const canSeeLocation = !!state?.capabilities?.isNonCorporateAdmin'));
  assert.ok(profSrc2.includes('forceCorporateOficina'));

  const swSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'sw.js'), 'utf8');
  assert.ok(/avance-wtg-pwa-v\d+/.test(swSrc));
  assert.ok(swSrc.includes("'/js/inventory-excel-export.js'"));
});

test('5-point attendance reliability hardening keeps parity across Web PWA, Android, and Firestore Rules', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...p) => fs.readFileSync(path.join(process.cwd(), ...p), 'utf8');

  const rulesSrc = read('firestore.rules');
  const pwaRepo = read('public', 'js', 'repository.js');
  const pwaAtt = read('public', 'js', 'views-attendance.js');
  const pwaUi = read('public', 'js', 'ui-helpers.js');
  const ktRepo = read('app', 'src', 'main', 'java', 'com', 'example', 'data', 'TurbineWorkRepository.kt');
  const ktVm = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProjectsViewModel.kt');
  const ktAttComp = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'AttendanceComponents.kt');
  const ktAttScr = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'AttendanceScreen.kt');
  const ktGps = read('app', 'src', 'main', 'java', 'com', 'example', 'location', 'DeviceLocationHelper.kt');

  // 1. Non-blocking exit & past-date exit-only allowed across PWA and Android
  assert.equal(pwaRepo.includes('No se puede marcar salida sin un ingreso previo'), false);
  assert.equal(ktRepo.includes('Debes registrar primero el ingreso'), false);
  assert.equal(pwaAtt.includes('Marca ingreso primero'), false);
  assert.ok(pwaAtt.includes('se guardará solo la salida'));
  assert.ok(pwaAtt.includes('directWithoutEntry'));
  assert.ok(ktVm.includes('unrecordedExitMembers'));

  // 2. Offline / Lie-Fi resilience & dedup attachment
  assert.ok(pwaRepo.includes('fallbackPendingMembers'));
  assert.ok(pwaRepo.includes('attachedToPendingCount'));
  assert.ok(pwaRepo.includes('clampedUpdateModality'));
  assert.ok(pwaRepo.includes('runTransactionWithTimeout(updateFn, timeoutMs = 3500)'));
  assert.ok(ktRepo.includes('fallbackPendingMembers'));
  assert.ok(ktRepo.includes('var attachedCount = 0'));
  assert.ok(ktRepo.includes('withTimeoutOrNull(3500L)'));
  assert.ok(rulesSrc.includes("res.exitTime == ''") && rulesSrc.includes("req.exitTime != ''"));

  // 3. Fast GPS & Marcar sin ubicación + non-blocking Fecha Anterior
  assert.ok(pwaUi.includes('GPS_CACHE_MAX_AGE_MS = 300_000'));
  assert.ok(pwaUi.includes('secondaryConfirmLabel'));
  assert.ok(pwaAtt.includes('onProceedWithoutLocation'));
  assert.ok(ktGps.includes('timeoutMs: Long = 4_500L'));
  assert.ok(ktAttComp.includes('last_resort_proceed_without_location_button'));

  // 4. Global auto-sync indicator
  assert.ok(pwaAtt.includes('id="pending-upload-sync-badge"'));
  assert.ok(ktAttComp.includes('pending_upload_sync_badge'));
  assert.ok(ktAttScr.includes('myPendingApprovalRequests.count { it.hasPendingWrites }'));

  // 5. Large crew capacity (up to 100 members)
  assert.ok(rulesSrc.includes('.size() <= 100'));
  assert.ok(pwaRepo.includes('crewRoster: [...map.values()].slice(0, 100)'));
  assert.ok(ktRepo.includes('.take(100)'));
});

test('Configurable attendance approver gating (Platinum self & Gold) and Polipastos animation parity', async () => {
  const { computeEffectiveCapabilities, effectiveIsApproverAdmin } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...p) => fs.readFileSync(path.join(process.cwd(), ...p), 'utf8');

  const projects = [
    {
      id: 'p1',
      name: 'Parque Sur',
      ownerId: 'uid_plat',
      ownerEmail: 'plat@acme.com',
      adminEmails: ['plat@acme.com', 'gold@acme.com'],
      adminTiers: {
        'plat@acme.com': 'PLATINUM',
        'gold@acme.com': 'NORMAL',
      },
      memberEmails: ['plat@acme.com', 'gold@acme.com', 'tec@acme.com'],
      deleted: false,
    },
  ];

  // 1. Default Platinum & Gold can approve attendance
  const defaultProfiles = [
    { email: 'plat@acme.com', displayName: 'Plat', role: 'ADMIN', adminTier: 'PLATINUM' },
    { email: 'gold@acme.com', displayName: 'Gold', role: 'ADMIN', adminTier: 'NORMAL' },
  ];
  const defaultPlatCaps = computeEffectiveCapabilities(projects, defaultProfiles, 'plat@acme.com', 'uid_plat', null);
  assert.equal(defaultPlatCaps.isPlatinumEffective, true);
  assert.equal(defaultPlatCaps.isNonCorporateAdmin, true);
  assert.equal(defaultPlatCaps.canApproveAttendance, true);
  assert.equal(defaultPlatCaps.canApproveAllAttendanceRequests, true);
  assert.equal(effectiveIsApproverAdmin(projects[0], defaultPlatCaps, 'plat@acme.com', 'uid_plat'), true);

  // 2. Platinum disables attendance approval on self -> loses approval power, keeps Perfiles/Admin tools
  const disabledPlatProfiles = [
    { email: 'plat@acme.com', displayName: 'Plat', role: 'ADMIN', adminTier: 'PLATINUM', canApproveAttendance: false },
    { email: 'gold@acme.com', displayName: 'Gold', role: 'ADMIN', adminTier: 'NORMAL', canApproveAttendance: true },
  ];
  const disabledPlatCaps = computeEffectiveCapabilities(projects, disabledPlatProfiles, 'plat@acme.com', 'uid_plat', null);
  assert.equal(disabledPlatCaps.isPlatinumEffective, true);
  assert.equal(disabledPlatCaps.isNonCorporateAdmin, true);
  assert.equal(disabledPlatCaps.canManageWorkerProfiles, true);
  assert.equal(disabledPlatCaps.canApproveAttendance, false);
  assert.equal(disabledPlatCaps.canApproveAllAttendanceRequests, false);
  assert.equal(disabledPlatCaps.canApproveSupervisorInbox, false);
  assert.equal(effectiveIsApproverAdmin(projects[0], disabledPlatCaps, 'plat@acme.com', 'uid_plat'), false);

  // 3. Disabled via workspaceAdmins.disabledAttendanceApproverEmails also enforces non-approver behavior
  const wsDisabledGoldCaps = computeEffectiveCapabilities(projects, defaultProfiles, 'gold@acme.com', 'uid_gold', null, {
    workspaceAdmins: { disabledAttendanceApproverEmails: ['gold@acme.com'] },
  });
  assert.equal(wsDisabledGoldCaps.isNonCorporateAdmin, true);
  assert.equal(wsDisabledGoldCaps.canManageWorkerProfiles, true);
  assert.equal(wsDisabledGoldCaps.canApproveAttendance, false);
  assert.equal(wsDisabledGoldCaps.canApproveAllAttendanceRequests, false);
  assert.equal(effectiveIsApproverAdmin(projects[0], wsDisabledGoldCaps, 'gold@acme.com', 'uid_gold'), false);

  // 4. Verify UI, Firestore rules, and Polipastos animation/filter parity
  const rulesSrc = read('firestore.rules');
  const pwaProjSrc = read('public', 'js', 'views-projects.js');
  const pwaProfSrc = read('public', 'js', 'views-profiles.js');
  const ktProjDetail = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProjectDetailScreen.kt');
  const ktSheet = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'components', 'WorkerProfileSheet.kt');

  assert.ok(rulesSrc.includes('isAttendanceApproverDisabled()'));
  assert.ok(rulesSrc.includes('disabledAttendanceApproverEmails'));
  assert.ok(pwaProfSrc.includes('id="ff-can-approve"'));
  assert.ok(ktSheet.includes('worker_can_approve_attendance_switch'));
  assert.ok(pwaProjSrc.includes('renderProjectFilterBannerHtml'));
  assert.ok(pwaProjSrc.includes('animateFlippedTaskCards'));
  assert.ok(ktProjDetail.includes('active_task_filters_banner'));
  assert.ok(ktProjDetail.includes('animateItem'));
});

test('Pending peer/edit approvals suppress exit reminders, startup lands on Attendance, and split FAB launches Drone', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');
  const { resolveAttendanceDayReminderMarkStatus } = await import('./public/js/models.js');
  const read = (...p) => fs.readFileSync(path.join(process.cwd(), ...p), 'utf8');

  const profiles = [{ email: 'luis@acme.com', displayName: 'Luis', userCode: 'TEC-42' }];
  const status = resolveAttendanceDayReminderMarkStatus({
    dateKey: '2026-12-15',
    userUid: 'u_luis',
    userEmail: 'luis@acme.com',
    allRecords: [],
    allApprovalRequests: [
      {
        id: 'req_1',
        projectId: 'p_norte',
        requesterEmail: 'capataz@acme.com',
        targetUserEmail: 'luis@acme.com',
        dateKey: '2026-12-15',
        requestType: 'ENTRY',
        status: 'PENDING',
        entryTime: '08:00',
        exitTime: '',
      },
      {
        id: 'req_2',
        projectId: 'p_norte',
        requesterEmail: 'luis@acme.com',
        targetUserEmail: 'luis@acme.com',
        dateKey: '2026-12-15',
        requestType: 'EDIT_ATTENDANCE',
        status: 'PENDING',
        entryTime: '08:00',
        exitTime: '18:05',
      },
    ],
    workerProfiles: profiles,
  });
  assert.equal(status.hasEntryMarked, true);
  assert.equal(status.hasExitMarked, true);
  assert.equal(status.matchedPendingProjectId, 'p_norte');

  const appSrc = read('public', 'js', 'app.js');
  const mainActSrc = read('app', 'src', 'main', 'java', 'com', 'example', 'MainActivity.kt');
  const projSrc = read('public', 'js', 'views-projects.js');
  const cssSrc = read('public', 'styles.css');
  const overviewSrc = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'OverviewScreen.kt');
  const manifestSrc = read('app', 'src', 'main', 'AndroidManifest.xml');

  assert.ok(appSrc.includes("activeTab: 'attendance'"));
  assert.ok(mainActSrc.includes('startDestination = ROUTE_ATTENDANCE'));
  assert.ok(mainActSrc.includes('shouldShowPrompt('));
  assert.ok(projSrc.includes('proj-fab-split'));
  assert.ok(projSrc.includes('launch-drone-app'));
  assert.ok(projSrc.includes('com.coreinsight.drone'));
  assert.ok(cssSrc.includes('.proj-fab-split'));
  assert.ok(overviewSrc.includes('launch_coreinsight_drone_fab'));
  assert.ok(overviewSrc.includes('com.coreinsight.drone'));
  assert.ok(manifestSrc.includes('<package android:name="com.coreinsight.drone" />'));
});

test('Direct project entry role gating, Core-Tec 37-item template, quick paste parser & customizable Excel workbook', async () => {
  const {
    BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE,
    canDirectProjectEntryOnProject,
    computeEffectiveCapabilities,
    parseQuickConsumableTextLines,
    resolveInventoryAccessProfile,
  } = await import('./public/js/models.js');
  const { buildInventoryWorkbookUint8Array } = await import('./public/js/inventory-excel-export.js');
  const fs = await import('node:fs');
  const path = await import('node:path');

  const projGold = {
    id: 'p_gold',
    name: 'Parque Chiloé',
    code: 'PC-01',
    ownerId: 'u_plat',
    ownerEmail: 'plat@acme.com',
    adminEmails: ['plat@acme.com', 'gold@acme.com', 'corp@acme.com'],
    adminTiers: {
      'plat@acme.com': 'PLATINUM',
      'gold@acme.com': 'NORMAL',
      'corp@acme.com': 'CORPORATE',
    },
    bodegueroEmails: ['bod@acme.com'],
    supervisorEmails: ['sup@acme.com'],
    editorEmails: ['tec@acme.com'],
    memberEmails: ['plat@acme.com', 'gold@acme.com', 'corp@acme.com', 'bod@acme.com', 'sup@acme.com', 'tec@acme.com', 'view@acme.com'],
    deleted: false,
  };
  const projOther = {
    id: 'p_other',
    name: 'Parque Otro',
    code: 'PO-02',
    ownerId: 'u_plat',
    ownerEmail: 'plat@acme.com',
    adminEmails: ['plat@acme.com'],
    adminTiers: { 'plat@acme.com': 'PLATINUM' },
    memberEmails: ['plat@acme.com', 'tec@acme.com'],
    deleted: false,
  };
  const allProjs = [projGold, projOther];
  const profiles = [
    { email: 'plat@acme.com', displayName: 'Plat', role: 'ADMIN', adminTier: 'PLATINUM' },
    { email: 'gold@acme.com', displayName: 'Gold', role: 'ADMIN', adminTier: 'NORMAL' },
    { email: 'bod@acme.com', displayName: 'Bod', role: 'BODEGUERO' },
    { email: 'corp@acme.com', displayName: 'Corp', role: 'ADMIN', adminTier: 'CORPORATE' },
    { email: 'sup@acme.com', displayName: 'Sup', role: 'SUPERVISOR' },
    { email: 'tec@acme.com', displayName: 'Tec', role: 'EDITOR' },
    { email: 'view@acme.com', displayName: 'View', role: 'VIEWER' },
  ];

  const profileFor = (email, uid) => {
    const caps = computeEffectiveCapabilities(allProjs, profiles, email, uid, null);
    return { caps, access: resolveInventoryAccessProfile(allProjs, caps, email, uid) };
  };

  // Bodeguero, Platinum, and Gold can direct-enter on their own authorized projects
  const plat = profileFor('plat@acme.com', 'u_plat');
  const bod = profileFor('bod@acme.com', 'u_bod');
  const gold = profileFor('gold@acme.com', 'u_gold');
  assert.equal(plat.access.canDirectProjectEntry, true);
  assert.equal(canDirectProjectEntryOnProject(projGold, plat.caps, 'plat@acme.com', 'u_plat'), true);
  assert.equal(canDirectProjectEntryOnProject(projOther, plat.caps, 'plat@acme.com', 'u_plat'), true);

  assert.equal(bod.access.canDirectProjectEntry, true);
  assert.equal(canDirectProjectEntryOnProject(projGold, bod.caps, 'bod@acme.com', 'u_bod'), true);

  assert.equal(gold.access.canDirectProjectEntry, true);
  assert.equal(canDirectProjectEntryOnProject(projGold, gold.caps, 'gold@acme.com', 'u_gold'), true);
  assert.equal(canDirectProjectEntryOnProject(projOther, gold.caps, 'gold@acme.com', 'u_gold'), false);

  // Corporate, Supervisor, Editor/Technician, Viewer strictly denied
  for (const [email, uid] of [
    ['corp@acme.com', 'u_corp'],
    ['sup@acme.com', 'u_sup'],
    ['tec@acme.com', 'u_tec'],
    ['view@acme.com', 'u_view'],
  ]) {
    const p = profileFor(email, uid);
    assert.equal(p.access.canDirectProjectEntry, false, `Expected canDirectProjectEntry=false for ${email}`);
    assert.equal(canDirectProjectEntryOnProject(projGold, p.caps, email, uid), false);
  }

  // Core-Tec 37-item template & quick paste parser
  assert.equal(BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE.items.length, 37);
  const parsedLines = parseQuickConsumableTextLines('Peel ply 450mm | MTS\nDuko | C/U\nGuante Multiflex | PARES\nKit Epoxi | KIT');
  assert.equal(parsedLines.length, 4);
  assert.equal(parsedLines[0].unit, 'm');
  assert.equal(parsedLines[1].unit, 'Unid');
  assert.equal(parsedLines[2].unit, 'Par');
  assert.equal(parsedLines[3].unit, 'set');

  // Excel workbook respects section checklist flags & selectedProjectId
  const wbBytes = buildInventoryWorkbookUint8Array(
    {
      inventoryItems: [
        { id: 'w1', name: 'Resina', category: 'CONSUMIBLES', quantity: 5, unit: 'Unid' },
        { id: 'w2', name: 'Agotado', category: 'CONSUMIBLES', quantity: 0, unit: 'Unid' },
      ],
      inventoryMovements: [
        {
          id: 'm1',
          movementType: 'EGRESO',
          movementReason: 'VENTA',
          itemName: 'Resina',
          quantity: 2,
          unit: 'Unid',
          projectId: 'p_gold',
          projectName: 'Parque Chiloé',
          documentRef: 'FAC-100',
          counterparty: 'Cliente A',
          createdAtMillis: Date.now(),
        },
        {
          id: 'm2',
          movementType: 'INGRESO',
          movementReason: 'COMPRA',
          itemName: 'Resina',
          quantity: 4,
          unit: 'Unid',
          projectId: 'p_other',
          projectName: 'Parque Otro',
          createdAtMillis: Date.now(),
        },
      ],
      projectInventoryItems: [
        {
          id: 'pi1',
          projectId: 'p_gold',
          projectName: 'Parque Chiloé',
          name: 'Duko',
          quantity: 3,
          unit: 'Unid',
          originType: 'BODEGA_SIN_DESCUENTO',
          documentRef: 'GUIA-77',
          supplierName: 'Bodega Central',
          reconciledWithWarehouse: false,
        },
      ],
      consumableLists: [
        {
          id: 'cl1',
          projectId: 'p_gold',
          projectName: 'Parque Chiloé',
          turbineNumber: 'WTG-01',
          name: 'Consumos Pala A',
          items: [
            {
              id: 'li1',
              name: 'Peel ply 450mm',
              unit: 'm',
              logs: [{ id: 'lg1', dateKey: '2026-12-15', quantity: 12, processName: 'Laminación' }],
            },
          ],
        },
      ],
      projects: allProjs,
    },
    {
      includeSummary: false,
      includeWarehouseStock: true,
      includeZeroStockItems: false,
      includeMovements: true,
      movementsLast30DaysOnly: false,
      includeProjectInventory: true,
      includeConsumables: true,
      selectedProjectId: 'p_gold',
    }
  );
  const xmlText = Buffer.from(wbBytes).toString('utf8');
  assert.equal(xmlText.includes('Resumen Ejecutivo'), false);
  assert.ok(xmlText.includes('Bodega Central'));
  assert.equal(xmlText.includes('Agotado'), false);
  assert.ok(xmlText.includes('FAC-100'));
  assert.equal(xmlText.includes('Parque Otro'), false);
  assert.ok(xmlText.includes('GUIA-77'));
  assert.ok(xmlText.includes('Peel ply 450mm'));

  // Checklist modal & UI integration checks
  const modalsSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-inventory-modals.js'), 'utf8');
  const invSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-inventory.js'), 'utf8');
  const consSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'js', 'views-consumables.js'), 'utf8');
  assert.ok(modalsSrc.includes('id="inv-excel-export-form"'));
  assert.ok(invSrc.includes('openInventoryExcelExportModal'));
  assert.ok(invSrc.includes('canDirectProjectEntryOnProject'));
  assert.ok(consSrc.includes('Modo Agregar'));
  assert.ok(consSrc.includes('recordConsumableUsageBatch'));
  assert.equal(consSrc.includes('BORRADOR PROVISIONAL'), false);
});

test('Excel attendance export includes Aprobado por column, approver lookup, offline approval collision safety, and PWA listener parity', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');

  const workerProfiles = [
    { email: 'sup@acme.com', displayName: 'Laura Supervisor', role: 'ADMIN', adminTier: 'GOLD', userCode: '01' },
    { email: 'tec@acme.com', displayName: 'Carlos Técnico', role: 'EDITOR', userCode: '02' },
    { email: 'leg@acme.com', displayName: 'Ana Histórica', role: 'ADMIN', adminTier: 'PLATINUM', userCode: '03' },
  ];
  const projects = [
    {
      id: 'p1',
      code: 'P-01',
      name: 'Parque Sur',
      ownerEmail: 'leg@acme.com',
      adminEmails: ['leg@acme.com', 'sup@acme.com'],
      memberEmails: ['leg@acme.com', 'sup@acme.com', 'tec@acme.com'],
      deleted: false,
    },
  ];

  // 1. Direct approvedByEmail resolution + legacy approvalRequests fallback + empty
  assert.equal(
    resolveAttendanceApproverDisplay(
      { id: 'att_1', projectId: 'p1', userEmail: 'tec@acme.com', dateKey: '2026-12-15', approvedByEmail: 'sup@acme.com', approvedByName: 'Fallback' },
      [],
      workerProfiles,
      projects
    ),
    'Laura Supervisor'
  );
  assert.equal(
    resolveAttendanceApproverDisplay(
      { id: 'att_2', projectId: 'p1', userEmail: 'tec@acme.com', dateKey: '2026-12-14' },
      [
        {
          id: 'req_legacy',
          projectId: 'p1',
          status: 'APPROVED',
          targetRecordId: 'att_2',
          targetUserEmail: 'tec@acme.com',
          dateKey: '2026-12-14',
          resolvedByEmail: 'leg@acme.com',
          resolvedByName: 'Ana',
          resolvedAtMillis: 1734200000000,
        },
      ],
      workerProfiles,
      projects
    ),
    'Ana Histórica'
  );
  assert.equal(
    resolveAttendanceApproverDisplay(
      { id: 'att_3', projectId: 'p1', userEmail: 'tec@acme.com', dateKey: '2026-12-13' },
      [],
      workerProfiles,
      projects
    ),
    '—'
  );

  // 2. Monthly Excel sheet exports Aprobado por header & resolved approver names
  const xlsxBytes = buildWorkbookUint8Array({
    records: [
      {
        id: 'att_1',
        projectId: 'p1',
        projectCode: 'P-01',
        projectName: 'Parque Sur',
        workType: 'PROYECTO',
        modality: 'NORMAL',
        userEmail: 'tec@acme.com',
        userName: 'Carlos Técnico',
        userCode: '02',
        dateKey: '2026-12-15',
        displayDate: '15/12/2026',
        monthKey: '2026-12',
        entryTime: '08:00',
        exitTime: '17:00',
        markedByEmail: 'tec@acme.com',
        markedByName: 'Carlos Técnico',
        markedAtMillis: 1734264000000,
        approvedByEmail: 'sup@acme.com',
        approvedByName: 'Laura Supervisor',
      },
    ],
    projects,
    workerProfiles,
    asOfDateKey: '2026-12-16',
  });
  const xlsxXml = Buffer.from(xlsxBytes).toString('utf8');
  assert.ok(xlsxXml.includes('>Aprobado por<'));
  assert.ok(xlsxXml.includes('>Ubicación GPS (Lat, Lon)<'));
  assert.ok(xlsxXml.includes('>Laura Supervisor<'));

  // 3. Offline queue + online-first collision safety (offline action never overwrites already-resolved online request)
  const memStorage = new Map();
  const prevStorage = globalThis.localStorage;
  globalThis.localStorage = {
    getItem: (k) => (memStorage.has(k) ? memStorage.get(k) : null),
    setItem: (k, v) => memStorage.set(k, String(v)),
    removeItem: (k) => memStorage.delete(k),
  };
  try {
    enqueuePendingApprovalAction({
      requestId: 'req_col_1',
      projectId: 'p1',
      projectName: 'Parque Sur',
      action: 'APPROVE',
      actorEmail: 'sup@acme.com',
      actorName: 'Laura Supervisor',
    });
    assert.equal(getPendingApprovalQueue().length, 1);

    const colOnlineRejected = resolveQueuedApprovalCollision(getPendingApprovalQueue()[0], {
      id: 'req_col_1',
      status: 'REJECTED',
      resolvedByEmail: 'leg@acme.com',
      resolvedByName: 'Ana Histórica',
    });
    assert.equal(colOnlineRejected.status, APPROVAL_RESOLUTION_STATUS.ALREADY_RESOLVED);
    assert.equal(colOnlineRejected.shouldWrite, false);
    assert.equal(colOnlineRejected.resolvedByName, 'Ana Histórica');

    const colPending = resolveQueuedApprovalCollision(getPendingApprovalQueue()[0], {
      id: 'req_col_1',
      status: 'PENDING',
    });
    assert.equal(colPending.status, APPROVAL_RESOLUTION_STATUS.RESOLVED);
    assert.equal(colPending.shouldWrite, true);

    removePendingApprovalAction('req_col_1', 'p1');
    assert.equal(getPendingApprovalQueue().length, 0);
  } finally {
    globalThis.localStorage = prevStorage;
  }

  // 4. Web PWA source parity checks
  const read = (...p) => fs.readFileSync(path.join(process.cwd(), ...p), 'utf8');
  const appSrc = read('public', 'js', 'app.js');
  const repoSrc = read('public', 'js', 'repository.js');
  const attSrc = read('public', 'js', 'views-attendance.js');
  const profSrc = read('public', 'js', 'views-profiles.js');
  const swSrc = read('public', 'sw.js');

  assert.ok(appSrc.includes('platinumEmails'));
  assert.ok(appSrc.includes('canApproveSelf'));
  assert.ok(appSrc.includes('flushPendingApprovalQueue'));
  assert.ok(appSrc.includes("avance:ficha-saved"));
  assert.ok(repoSrc.includes('runTransactionWithTimeout'));
  assert.ok(repoSrc.includes('lastWorkspaceAdminsSig = \'\';'));
  assert.ok(repoSrc.includes('approvedByEmail: actorEmail'));
  assert.ok(attSrc.includes('Solicitudes por aprobar'));
  assert.ok(attSrc.includes('Fecha anterior'));
  assert.ok(attSrc.includes('att-approve-req'));
  assert.ok(profSrc.includes('Fecha anterior'));
  assert.ok(profSrc.includes('avance:ficha-saved'));
  assert.ok(/avance-wtg-pwa-v\d+/.test(swSrc));
});

test('Attendance Oficina option for Gold/Platinum/Corporate and Consumables two modes + repair stage / cleaning part assignment', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');

  // 1. AttendanceMarkingSettings showOficina parity
  const defSettings = defaultAttendanceMarkingSettings();
  assert.equal(defSettings.showOficina, true);
  assert.equal(isWorkTypeEnabledBySettings('OFICINA', defSettings, 'gold@acme.com'), true);

  const adminTypes = selectableWorkTypesFor(false, false, true, defSettings, 'gold@acme.com', true);
  assert.deepEqual(adminTypes, ['PROYECTO', 'OFICINA', 'BODEGA', 'VIAJE', 'CURSO', 'CONGRESO']);

  const techTypes = selectableWorkTypesFor(false, false, true, defSettings, 'tec@acme.com', false);
  assert.equal(techTypes.includes('OFICINA'), false);

  const norm = normalizeAttendanceMarkingSettings({
    showOficina: true,
    userSettings: {
      'GOLD@ACME.COM': { showViaje: true, showCongreso: true, showCurso: true, showOficina: false },
    },
  });
  assert.equal(isWorkTypeEnabledBySettings('OFICINA', norm, 'gold@acme.com'), false);
  assert.equal(isWorkTypeEnabledBySettings('OFICINA', norm, 'plat@acme.com'), true);
  assert.equal(pastSelectableTypesFor(norm, 'gold@acme.com', false, false, true).includes('OFICINA'), false);
  assert.equal(pastSelectableTypesFor(norm, 'plat@acme.com', false, false, true).includes('OFICINA'), true);

  const allOff = disableMarkingSettingsForAll(norm, ['plat@acme.com']);
  assert.equal(allOff.showOficina, false);
  assert.equal(isWorkTypeEnabledBySettings('OFICINA', allOff, 'plat@acme.com'), false);

  // 2. Consumables scope resolution for LIMPIEZA, REPARACION, and fallback
  const cleanScope = resolveConsumableAssignableScope(
    { id: 'p_c', projectType: 'LIMPIEZA' },
    [{ id: 't1', deleted: false, stages: [{ name: 'Hub Exterior' }] }]
  );
  assert.equal(cleanScope.categoryTitle, 'Partes de la turbina');
  assert.equal(cleanScope.itemSingular, 'Parte');
  assert.ok(cleanScope.options.includes('Hub Exterior'));

  const repairScope = resolveConsumableAssignableScope(
    { id: 'p_r', projectType: 'REPARACION' },
    [{ id: 't2', deleted: false, stages: [{ name: 'Lijado Base' }] }]
  );
  assert.equal(repairScope.categoryTitle, 'Etapas de reparación');
  assert.equal(repairScope.itemSingular, 'Etapa');
  assert.ok(repairScope.options.includes('Lijado Base'));

  const fallbackScope = resolveConsumableAssignableScope(null, []);
  assert.equal(fallbackScope.categoryTitle, 'Etapas / Procesos');

  assert.deepEqual(
    resolvedConsumableLineAssignedStages({ assignedStages: ['Laminado', 'laminado', ' Infusión '] }),
    ['Laminado', 'Infusión']
  );
  assert.deepEqual(
    resolvedConsumableEntryAssignedLabels({ assignedStages: [], processName: 'Gelcoat' }),
    ['Gelcoat']
  );

  // 3. Excel exporter includes Etapa / Parte (Proceso) header and assignedStages fallback
  const { buildInventoryWorkbookUint8Array } = await import('./public/js/inventory-excel-export.js');
  const wbBytes = buildInventoryWorkbookUint8Array(
    {
      inventoryItems: [],
      inventoryMovements: [],
      projectInventoryItems: [],
      projects: [{ id: 'p_r', name: 'Parque Sur', projectType: 'REPARACION', deleted: false }],
      consumableLists: [
        {
          id: 'cl_stage',
          projectId: 'p_r',
          projectName: 'Parque Sur',
          turbineNumber: 'WTG-09',
          name: 'Lista Reparación',
          items: [
            {
              id: 'li_1',
              name: 'Fibra 600g',
              unit: 'm2',
              assignedStages: ['Laminado', 'Acabado'],
              logs: [
                {
                  id: 'lg_1',
                  dateKey: '2026-12-17',
                  quantity: 6,
                  assignedStages: ['Laminado', 'Infusión'],
                },
              ],
            },
          ],
        },
      ],
    },
    {
      includeSummary: false,
      includeWarehouseStock: false,
      includeMovements: false,
      includeProjectInventory: false,
      includeConsumables: true,
      selectedProjectId: 'p_r',
    }
  );
  const xmlText = Buffer.from(wbBytes).toString('utf8');
  assert.ok(xmlText.includes('Etapa / Parte (Proceso)'));
  assert.ok(xmlText.includes('Laminado · Infusión'));

  // 4. Web PWA UI markers
  const read = (...p) => fs.readFileSync(path.join(process.cwd(), ...p), 'utf8');
  const attSrc = read('public', 'js', 'views-attendance.js');
  const consSrc = read('public', 'js', 'views-consumables.js');
  assert.ok(attSrc.includes('gs-show-oficina'));
  assert.ok(attSrc.includes('(Admin · Gold · Platinum)'));
  assert.ok(consSrc.includes('Modo Lista'));
  assert.ok(consSrc.includes('Modo Agregar'));
  assert.ok(consSrc.includes('Totales consumidos hasta el momento'));
  assert.ok(consSrc.includes('updateConsumableLineAssignedStages'));
});

test('Expense Report: exact 8 categories, totals, hidden col D, PNG signature embedding, email & SW v53', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');

  assert.deepEqual(EXPENSE_CATEGORIES, [
    'Alimentación',
    'Alojamiento',
    'Combustible',
    'Peajes y estacionamiento',
    'Transporte / pasajes',
    'Materiales y herramientas',
    'Insumos de oficina',
    'Otros',
  ]);

  const report = {
    workerName: 'María López',
    workerRut: '15.222.333-4',
    workerRole: 'Supervisora',
    projectName: 'Parque Norte',
    periodFrom: '2026-12-01',
    periodTo: '2026-12-19',
    submissionDate: '2026-12-19',
    advanceAmount: 30000,
    includeSignature: true,
    items: [
      {
        id: 'a1',
        date: '2026-12-10',
        docType: 'Boleta',
        docNumber: 'DOC-7788',
        vendor: 'Copec',
        category: 'Combustible',
        description: 'Bencina terreno',
        amount: 42000,
        hasReceipt: true,
      },
      {
        id: 'a2',
        date: '2026-12-12',
        docType: 'Factura',
        docNumber: 'FAC-900',
        vendor: 'Librería Central',
        category: 'indumos de oficina',
        description: 'Carpeta y lápices',
        amount: 8000,
        hasReceipt: true,
      },
    ],
  };

  const totals = computeExpenseReportTotals(report);
  assert.equal(totals.totalAmount, 50000);
  assert.equal(totals.differenceAmount, 20000);
  assert.equal(totals.differenceLabel, 'Saldo a reembolsar al trabajador');
  assert.equal(totals.categoryTotals['Combustible'], 42000);
  assert.equal(totals.categoryTotals['Insumos de oficina'], 8000);

  const subject = buildExpenseReportEmailSubject(report, 'Rendición de Gastos');
  assert.ok(subject.includes('María López') && subject.includes('Parque Norte') && subject.includes('$50,000'));
  const body = buildExpenseReportEmailBody(report);
  assert.ok(body.includes('$50,000') && body.includes('$30,000') && body.includes('Insumos de oficina'));

  const samplePng =
    'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';
  assert.ok(decodePngDataUrlToBytes(samplePng)?.length > 8);

  const xlsxBytes = buildExpenseReportWorkbookUint8Array(report, samplePng);
  const rawStr = Buffer.from(xlsxBytes).toString('utf8');
  assert.ok(rawStr.includes('PLANILLA DE RENDICIÓN DE BOLETAS'));
  assert.ok(rawStr.includes('Código: ADM-FO-04'));
  assert.ok(rawStr.includes('min="4" max="4"') && !rawStr.includes('hidden="1"'));
  assert.ok(rawStr.includes('DOC-7788') && rawStr.includes('FAC-900'));
  assert.ok(rawStr.includes('SUM(H12:H36)'));
  assert.ok(rawStr.includes('xl/media/image1.png'));
  assert.ok(rawStr.includes('xl/media/image2.png'));
  assert.ok(rawStr.includes('LogoCoreTec'));
  assert.ok(rawStr.includes('xl/drawings/drawing1.xml'));
  assert.ok(rawStr.includes('Firma del trabajador'));

  const swSrc = fs.readFileSync(path.join(process.cwd(), 'public', 'sw.js'), 'utf8');
  assert.ok(/avance-wtg-pwa-v\d+/.test(swSrc));
  assert.ok(swSrc.includes('/js/expense-pdf.js'));
  assert.ok(swSrc.includes('/js/views-expenses.js'));
});

test('Expense Report enhancements: Platinum docNumber toggle, superior resolution (no self), authorization Excel & photo badge parity', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');

  // 1. Platinum showDocNumberInForm toggle
  assert.equal(normalizeWorkspaceExpenseSettings({}).showDocNumberInForm, true);
  assert.equal(normalizeWorkspaceExpenseSettings({ showDocNumberInForm: false }).showDocNumberInForm, false);

  // 2. Superior candidate resolution:
  const workerProfiles = [
    { email: 'plat@acme.cl', displayName: 'Sofia Platinum', role: 'ADMIN', adminTier: 'PLATINUM' },
    { email: 'gold@acme.cl', displayName: 'Andrés Gold', role: 'ADMIN', adminTier: 'NORMAL' },
    { email: 'corp@acme.cl', displayName: 'Lucía Corporativa', role: 'ADMIN', adminTier: 'CORPORATE' },
    { email: 'sup@acme.cl', displayName: 'Marco Supervisor', role: 'SUPERVISOR' },
    { email: 'tec@acme.cl', displayName: 'Carlos Técnico', role: 'EDITOR' },
    { email: 'bod@acme.cl', displayName: 'Pedro Bodeguero', role: 'BODEGUERO' },
  ];
  const workspaceAdminsConfig = {
    approverEmails: ['plat@acme.cl', 'gold@acme.cl'],
    platinumEmails: ['plat@acme.cl'],
  };
  const projWithSup = {
    id: 'p_sup',
    ownerEmail: 'plat@acme.cl',
    name: 'Parque Norte',
    adminEmails: ['plat@acme.cl', 'gold@acme.cl', 'corp@acme.cl'],
    supervisorEmails: ['sup@acme.cl'],
    editorEmails: ['tec@acme.cl'],
    bodegueroEmails: ['bod@acme.cl'],
    memberEmails: ['plat@acme.cl', 'gold@acme.cl', 'corp@acme.cl', 'sup@acme.cl', 'tec@acme.cl', 'bod@acme.cl'],
    deleted: false,
  };
  const projNoSup = {
    ...projWithSup,
    id: 'p_no_sup',
    supervisorEmails: [],
    memberEmails: ['plat@acme.cl', 'gold@acme.cl', 'corp@acme.cl', 'tec@acme.cl', 'bod@acme.cl'],
  };

  // Technician with project supervisor -> Supervisor only
  const tecRes = resolveExpenseSuperiorCandidates({
    currentUserEmail: 'tec@acme.cl',
    currentUserUid: 'u_tec',
    effectiveRole: 'EDITOR',
    selectedProject: projWithSup,
    allProjects: [projWithSup, projNoSup],
    workerProfiles,
    workspaceAdminsConfig,
  });
  assert.equal(tecRes.isWorkerOrWarehouse, true);
  assert.equal(tecRes.usedAdminFallback, false);
  assert.deepEqual(tecRes.candidates.map((c) => c.email), ['sup@acme.cl']);

  // Bodeguero without project supervisor -> Admin fallback (never self)
  const bodRes = resolveExpenseSuperiorCandidates({
    currentUserEmail: 'bod@acme.cl',
    currentUserUid: 'u_bod',
    effectiveRole: 'BODEGUERO',
    isBodegueroEffective: true,
    selectedProject: projNoSup,
    allProjects: [projWithSup, projNoSup],
    workerProfiles,
    workspaceAdminsConfig,
  });
  assert.equal(bodRes.isWorkerOrWarehouse, true);
  assert.equal(bodRes.usedAdminFallback, true);
  assert.equal(bodRes.candidates.some((c) => c.email === 'bod@acme.cl'), false);
  assert.equal(bodRes.candidates.some((c) => c.email === 'plat@acme.cl'), true);
  assert.equal(bodRes.candidates.some((c) => c.email === 'corp@acme.cl'), true);

  // Admin / Supervisor -> Admin + Supervisor excluding self
  const platRes = resolveExpenseSuperiorCandidates({
    currentUserEmail: 'plat@acme.cl',
    currentUserUid: 'u_plat',
    effectiveRole: 'ADMIN',
    effectiveAdminTier: 'PLATINUM',
    selectedProject: projWithSup,
    allProjects: [projWithSup],
    workerProfiles,
    workspaceAdminsConfig,
  });
  assert.equal(platRes.candidates.some((c) => c.email === 'plat@acme.cl'), false);
  assert.equal(platRes.candidates.some((c) => c.email === 'gold@acme.cl'), true);
  assert.equal(platRes.candidates.some((c) => c.email === 'sup@acme.cl'), false);

  // 3. Normalization & linking of authorization into dual-signature Excel workbook
  const samplePng =
    'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';
  const auth = normalizeExpenseAuthorization(
    {
      reportId: 'rep_1',
      requesterUid: 'u_tec',
      requesterEmail: 'tec@acme.cl',
      approverEmail: 'sup@acme.cl',
      approverName: 'Marco Supervisor',
      status: EXPENSE_AUTHORIZATION_STATUSES.RECHAZADA,
      approverSignatureDataUrl: samplePng,
      resolvedDateIso: '2026-12-19',
      resolutionComment: 'Monto no corresponde al comprobante',
      requestedAtMillis: 1000,
      resolvedAtMillis: 2000,
    },
    'auth_99'
  );
  const report = {
    id: 'rep_1',
    workerName: 'Carlos Técnico',
    workerRole: 'Técnico',
    projectName: 'Parque Norte',
    submissionDate: '2026-12-19',
    advanceAmount: 0,
    includeSignature: true,
    authorizationId: 'auth_99',
    items: [
      {
        id: 'x1',
        date: '2026-12-19',
        docType: 'Boleta',
        docNumber: 'KEEP-COL-D-555',
        vendor: 'Estación Central',
        category: 'Transporte / pasajes',
        description: 'Pasaje bus',
        amount: 12000,
        hasReceipt: true,
      },
    ],
  };
  assert.equal(resolveEffectiveAuthorizationForReport(report, [auth])?.id, 'auth_99');

  const wbBytes = buildExpenseReportWorkbookUint8Array(report, samplePng, auth);
  const wbText = Buffer.from(wbBytes).toString('utf8');
  assert.ok(wbText.includes('xl/media/image1.png'));
  assert.ok(wbText.includes('xl/media/image2.png'));
  assert.ok(wbText.includes('xl/media/image3.png'));
  assert.ok(wbText.includes('LogoCoreTec') && wbText.includes('FirmaTrabajador') && wbText.includes('FirmaSupervisor'));
  assert.ok(wbText.includes('19 / 12 / 2026'));
  assert.ok(wbText.includes('☑ Rechazada'));
  assert.ok(wbText.includes('Monto no corresponde al comprobante'));
  assert.ok(wbText.includes('KEEP-COL-D-555'));
  assert.ok(wbText.includes('min="4" max="4"') && !wbText.includes('hidden="1"'));

  // 4. Web & Android parity assertions
  const read = (...p) => fs.readFileSync(path.join(process.cwd(), ...p), 'utf8');
  const webExpenses = read('public', 'js', 'views-expenses.js');
  const androidDialogs = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'components', 'ExpenseReportDialogs.kt');
  const androidPhotoHelper = read('app', 'src', 'main', 'java', 'com', 'example', 'export', 'ExpensePhotoHelper.kt');
  const rulesSrc = read('firestore.rules');

  assert.ok(webExpenses.includes('stampReceiptPhotoCornerBadge'));
  assert.ok(webExpenses.includes('openAuthorizationReviewModal'));
  assert.ok(webExpenses.includes('showDocNumberInForm'));
  assert.ok(androidDialogs.includes('DirectSendExpenseEmailDialog'));
  assert.ok(androidDialogs.includes('showDocNumberInForm'));
  assert.ok(androidDialogs.includes('ExpenseAuthorizationReviewDialog'));
  assert.ok(androidPhotoHelper.includes('stampCorrelativeCornerBadge'));
  assert.ok(rulesSrc.includes('match /expenseAuthorizations/{authId}'));

  // 5. PWA Expense modal API, CSS parity & iPhone compatibility guards
  assert.equal(/const\s+\w+\s*=\s*openModal\s*\(/.test(webExpenses), false);
  assert.equal(/openModal\s*\(\s*`[\s\S]{0,80}<div/i.test(webExpenses), false);
  assert.equal(webExpenses.includes('window.confirm('), false);
  for (const staleCls of ['chip-active', 'badge-ok', 'badge-warn', 'badge-danger', 'field-label', 'modal-footer']) {
    assert.equal(webExpenses.includes(staleCls), false, `Unexpected stale CSS class: ${staleCls}`);
  }
  assert.ok(webExpenses.includes('isIosDevice'));
  assert.ok(webExpenses.includes("imageOrientation: 'from-image'"));
  assert.ok(webExpenses.includes('buildRendicionPdfPackage'));
  assert.ok(webExpenses.includes('data-exp-action="save-photo"'));
  assert.ok(webExpenses.includes('exp-mail-send-direct'));

  const cssSrc = read('public', 'styles.css');
  assert.ok(cssSrc.includes('.exp-hero'));
  assert.ok(cssSrc.includes('.exp-photo-grid'));
  assert.ok(cssSrc.includes('.exp-item-card'));
});

test('Expense Report stability & fixes: resend deduplication, persistent photos, approved lock, advance input keyboard, App-first mail', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...p) => fs.readFileSync(path.join(process.cwd(), ...p), 'utf8');

  // 1. Authorization deduplication keeps only the single latest/approved authorization per reportId
  const dupOlderPending = normalizeExpenseAuthorization(
    {
      reportId: 'rep_dup',
      requesterUid: 'u1',
      requesterEmail: 'tec@acme.cl',
      approverEmail: 'sup1@acme.cl',
      status: 'PENDIENTE',
      requestedAtMillis: 1000,
    },
    'auth_old_random'
  );
  const dupNewerPending = normalizeExpenseAuthorization(
    {
      reportId: 'rep_dup',
      requesterUid: 'u1',
      requesterEmail: 'tec@acme.cl',
      approverEmail: 'sup2@acme.cl',
      status: 'PENDIENTE',
      requestedAtMillis: 3000,
    },
    'expauth_rep_dup'
  );
  const dupApprovedOlder = normalizeExpenseAuthorization(
    {
      reportId: 'rep_app',
      requesterUid: 'u1',
      requesterEmail: 'tec@acme.cl',
      approverEmail: 'sup1@acme.cl',
      status: 'APROBADA',
      requestedAtMillis: 1000,
      resolvedAtMillis: 2000,
    },
    'expauth_rep_app'
  );
  const dupPendingNewerOnApproved = normalizeExpenseAuthorization(
    {
      reportId: 'rep_app',
      requesterUid: 'u1',
      requesterEmail: 'tec@acme.cl',
      approverEmail: 'sup2@acme.cl',
      status: 'PENDIENTE',
      requestedAtMillis: 4000,
    },
    'auth_legacy_extra'
  );

  const deduped = deduplicateExpenseAuthorizations([
    dupOlderPending,
    dupNewerPending,
    dupApprovedOlder,
    dupPendingNewerOnApproved,
  ]);
  assert.equal(deduped.length, 2);
  assert.equal(deduped.find((a) => a.reportId === 'rep_dup')?.id, 'expauth_rep_dup');
  assert.equal(deduped.find((a) => a.reportId === 'rep_app')?.status, 'APROBADA');
  assert.equal(
    resolveEffectiveAuthorizationForReport({ id: 'rep_app', authorizationId: '' }, deduped)?.status,
    'APROBADA'
  );

  // 2. Web PWA & Android contracts for all 6 fixes
  const webExpenses = read('public', 'js', 'views-expenses.js');
  const webRepo = read('public', 'js', 'repository.js');
  const webProfiles = read('public', 'js', 'views-profiles.js');
  const swSrc = read('public', 'sw.js');
  const rulesSrc = read('firestore.rules');
  const androidScreen = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseReportsScreen.kt');
  const androidRepo = read('app', 'src', 'main', 'java', 'com', 'example', 'data', 'TurbineWorkRepository.kt');
  const androidPhoto = read('app', 'src', 'main', 'java', 'com', 'example', 'export', 'ExpensePhotoHelper.kt');

  // Resend updates deterministic expauth_${reportId} and deletes legacy duplicates
  assert.ok(webRepo.includes('expauth_${savedReportId'));
  assert.ok(webRepo.includes('updateDoc'));
  assert.ok(androidRepo.includes('expauth_${savedReportId.take(80)}'));
  assert.ok(webProfiles.includes('deduplicateExpenseAuthorizations'));

  // Permanent photo storage (IndexedDB + Firestore subcollection on Web; filesDir + Firestore subcollection + ImageDecoder on Android)
  assert.ok(webExpenses.includes('avance_wtg_expense_photos_v1'));
  assert.ok(webExpenses.includes('syncReportPhotosFromStorageAndCloud'));
  assert.ok(webRepo.includes('saveExpenseReceiptPhotoToCloud'));
  assert.ok(androidPhoto.includes('expense_photos'));
  assert.ok(androidPhoto.includes('ImageDecoder'));
  assert.ok(rulesSrc.includes('match /photos/{photoId}'));

  // Hide superior selector once APROBADA
  assert.ok(webExpenses.includes("effectiveAuth?.status === 'APROBADA'"));
  assert.ok(androidScreen.includes('val isAlreadyApproved = effectiveAuthorization?.resolvedStatus == ExpenseAuthorizationStatus.APROBADA'));

  // Anticipo recibido updates Hero KPI DOM in-place without setState re-render
  assert.ok(webExpenses.includes('data-exp-hero-advance'));
  assert.ok(webExpenses.includes('data-exp-hero-diff-val'));
  assert.ok(androidScreen.includes('WalletAutoApplyCard') || androidScreen.includes('expense_advance_input'));

  // Integrated background Resend outbox replaces manual Gmail/Outlook mailto launchers
  assert.ok(webExpenses.includes('openDirectSendRendicionModal'));
  assert.ok(webExpenses.includes('enqueueDispatchItem'));
  assert.ok(!webExpenses.includes('mailto:'));
  assert.ok(swSrc.includes('avance-wtg-pwa-v71'));
});

test('Platinum expense section global/per-user visibility & APK update notification disable toggle', async () => {
  const {
    normalizeWorkspaceExpenseSettings,
    isExpenseSectionVisibleForUser,
    withExpenseSectionVisibility,
    disableExpenseSectionForAll,
    normalizeAppRelease,
  } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');

  const defaults = normalizeWorkspaceExpenseSettings(null);
  assert.equal(defaults.expenseSectionEnabled, true);
  assert.deepEqual(defaults.expenseEnabledByUser, {});
  assert.equal(isExpenseSectionVisibleForUser(defaults, 'tec@acme.cl'), true);

  // Global OFF, single user ON override
  let cfg = withExpenseSectionVisibility(defaults, '', false);
  cfg = withExpenseSectionVisibility(cfg, 'TEC@ACME.CL', true);
  assert.equal(isExpenseSectionVisibleForUser(cfg, 'tec@acme.cl'), true);
  assert.equal(isExpenseSectionVisibleForUser(cfg, 'otro@acme.cl'), false);

  // Disable for all clears per-user overrides and turns global OFF
  cfg = disableExpenseSectionForAll(cfg);
  assert.equal(cfg.expenseSectionEnabled, false);
  assert.deepEqual(cfg.expenseEnabledByUser, {});
  assert.equal(isExpenseSectionVisibleForUser(cfg, 'tec@acme.cl'), false);

  // Global ON, single user OFF override
  cfg = withExpenseSectionVisibility(cfg, '', true);
  cfg = withExpenseSectionVisibility(cfg, 'blocked@acme.cl', false);
  assert.equal(isExpenseSectionVisibleForUser(cfg, 'blocked@acme.cl'), false);
  assert.equal(isExpenseSectionVisibleForUser(cfg, 'allowed@acme.cl'), true);

  // AppRelease notificationsEnabled normalization
  const relActive = normalizeAppRelease({
    latestVersionCode: 10,
    latestVersionName: '2.0',
    apkDownloadUrl: 'https://example.com/AvanceWTG.apk',
  });
  assert.equal(relActive?.notificationsEnabled, true);
  const relMuted = normalizeAppRelease({
    latestVersionCode: 10,
    latestVersionName: '2.0',
    apkDownloadUrl: 'https://example.com/AvanceWTG.apk',
    notificationsEnabled: false,
  });
  assert.equal(relMuted?.notificationsEnabled, false);

  // Cross-platform contracts
  const profJs = read('public', 'js', 'views-profiles.js');
  const appJs = read('public', 'js', 'app.js');
  const repoJs = read('public', 'js', 'repository.js');
  const profKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProfileScreen.kt');
  const visKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseVisibilityControls.kt');
  const mainKt = read('app', 'src', 'main', 'java', 'com', 'example', 'MainActivity.kt');
  const vmKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProjectsViewModel.kt');
  const rules = read('firestore.rules');

  assert.ok(profJs.includes('renderExpenseVisibilitySettingsCard'));
  assert.ok(profJs.includes('openExpenseVisibilitySettingsModal'));
  assert.ok(profJs.includes('toggle-app-release-notifications'));
  assert.ok(profJs.includes('canAccessExpenseModuleForUser(state.workspaceExpenseSettings, state.userEmail)'));
  assert.ok(appJs.includes("(state.activeTab === 'expenses' || state.showExpenseReportsView) && expenseModuleEnabled"));
  assert.ok(repoJs.includes('setWorkspaceAppReleaseNotificationsEnabled'));
  assert.ok(profKt.includes('ExpenseVisibilitySettingsCard'));
  assert.ok(profKt.includes('toggle_app_release_notifications_button'));
  assert.ok(visKt.includes('ExpenseVisibilitySettingsDialog'));
  assert.ok(mainKt.includes('currentRoute == ROUTE_EXPENSE_REPORTS'));
  assert.ok(vmKt.includes('setAppReleaseNotificationsEnabled'));
  assert.ok(vmKt.includes('saveWorkspaceExpenseVisibilitySettings'));
  assert.ok(rules.includes('expenseSectionEnabled') && rules.includes('expenseEnabledByUser') && rules.includes('notificationsEnabled'));
});

test('Modo Avanzado Bitacora CT-MAN-002: 26 codes, 0.25h snapping, Sec 11.1 OT rules, Classic sync, Hoja Ingreso Excel & Platinum-only gate', async () => {
  const {
    BITACORA_CODES,
    applySection11TransferOtRules,
    buildBitacoraTemplateSegments,
    computeBitacoraDayTotals,
    computeClassicAttendanceSyncSummary,
    nextContextualActionsFor,
    snapHhMmToQuarterHour,
    stepQuarterHour,
  } = await import('./public/js/bitacora-models.js');
  const { buildBitacoraWorkbookUint8Array } = await import('./public/js/bitacora-excel.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');

  assert.equal(BITACORA_CODES.length, 26);
  assert.equal(snapHhMmToQuarterHour('08:34'), '08:30');
  assert.equal(snapHhMmToQuarterHour('08:39'), '08:45');
  assert.equal(stepQuarterHour('08:45', 1), '09:00');
  assert.equal(stepQuarterHour('08:45', -1), '08:30');

  // Section 11.1 OT assignment across 2 turbines
  const resolved = applySection11TransferOtRules([
    { id: '1', activityCode: '1000', startTime: '08:00', endTime: '08:30' },
    { id: '2', activityCode: '1010', startTime: '08:30', endTime: '09:00' },
    { id: '3', activityCode: '1100', wtg: 'WTG 05', ot: 'OT-A', startTime: '09:00', endTime: '12:00' },
    { id: '4', activityCode: '1010', startTime: '12:00', endTime: '12:30' },
    { id: '5', activityCode: '1100', wtg: 'WTG 09', ot: 'OT-B', startTime: '12:30', endTime: '16:30' },
    { id: '6', activityCode: '1900', startTime: '16:30', endTime: '17:00' },
  ]);
  assert.equal(resolved[0].ot, 'OT-A');
  assert.equal(resolved[1].ot, 'OT-A');
  assert.equal(resolved[3].ot, 'OT-B');
  assert.equal(resolved[5].wtg, 'WTG 09');
  assert.equal(resolved[5].ot, 'OT-B');

  // Templates & 4100 lunch exclusion + Classic Sync
  const stdSegs = buildBitacoraTemplateSegments({
    templateId: 'STANDARD_1_WTG',
    projectId: 'p_cur',
    projectName: 'Cururos Polipasto',
    wtg1: 'WTG 23',
    ot1: '51662196',
  });
  const totals = computeBitacoraDayTotals(stdSegs);
  assert.equal(totals.effectiveMinutes, 8 * 60);
  assert.equal(totals.lunchMinutes, 60);
  assert.equal(totals.isOverStandard8h, false);

  const classicSync = computeClassicAttendanceSyncSummary(stdSegs, 'p_cur');
  assert.equal(classicSync.entryTime, '08:00');
  assert.equal(classicSync.lunchTime, '13:00');
  assert.equal(classicSync.exitTime, '17:00');
  assert.equal(classicSync.isOpenShift, false);
  assert.equal(classicSync.workType, 'PROYECTO');

  const bodegaSegs = buildBitacoraTemplateSegments({
    templateId: 'BODEGA_BAD_WEATHER',
    projectId: 'p_cur',
    projectName: 'Bodega Central',
  });
  const bodegaTotals = computeBitacoraDayTotals(bodegaSegs);
  assert.equal(bodegaTotals.isBodegaNoHeLocked, true);
  assert.equal(computeClassicAttendanceSyncSummary(bodegaSegs, 'p_cur').workType, 'BODEGA');

  // Deviation 1h45 / 2h00 alerts and state machine
  const devTotals = computeBitacoraDayTotals([
    { id: 'd1', activityCode: '1100', deviationCode: '0030', startTime: '09:00', endTime: '11:00' },
  ]);
  assert.equal(devTotals.deviationWarning1h45, true);
  assert.equal(devTotals.deviationReached2hCap, true);
  assert.equal(nextContextualActionsFor([{ id: 'x', activityCode: '1100', startTime: '09:00', isActive: true }]).length, 4);
  assert.equal(nextContextualActionsFor([{ id: 'abs', activityCode: '3010', startTime: '08:00', endTime: '17:00' }]).length, 0);

  // Second Excel Hoja Ingreso ZIP output
  const xlsxBytes = buildBitacoraWorkbookUint8Array({
    bitacoras: [
      {
        id: '2026-12-15_juan_acme_cl',
        userEmail: 'juan@acme.cl',
        userName: 'Juan Pérez',
        dateKey: '2026-12-15',
        displayDate: '15/12/2026',
        monthKey: '2026-12',
        primaryProjectName: 'Talinay Oriente',
        primaryCostCenter: 'Talinay Oriente',
        totalEffectiveMinutes: 480,
        entries: stdSegs,
      },
    ],
    monthKey: '2026-12',
  });
  assert.equal(xlsxBytes[0], 0x50);
  assert.equal(xlsxBytes[1], 0x4b);
  const xlsxText = Buffer.from(xlsxBytes).toString('utf8');
  assert.ok(xlsxText.includes('Hoja Ingreso CT-MAN-002'));
  assert.ok(xlsxText.includes('Resumen Mensual'));
  assert.ok(xlsxText.includes('51662196'));

  // Cross-platform Platinum-only gating & sync wiring checks
  const webAtt = read('public', 'js', 'views-attendance.js');
  const webRepo = read('public', 'js', 'repository.js');
  const webBit = read('public', 'js', 'views-bitacora.js');
  const androidAtt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'AttendanceScreen.kt');
  const androidVm = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProjectsViewModel.kt');
  const rulesSrc = read('firestore.rules');

  assert.ok(webAtt.includes('state.capabilities?.isPlatinumEffective'));
  assert.ok(webAtt.includes('toggle-att-advanced-mode'));
  assert.ok(webBit.includes('renderBitacoraAdvancedView') && webBit.includes('downloadBitacoraExcelWorkbook'));
  assert.ok(webRepo.includes('saveDailyBitacoraAndSyncAttendance'));
  assert.ok(androidAtt.includes('capabilities.isPlatinumEffective') && androidAtt.includes('attendance_advanced_mode_button'));
  assert.ok(androidAtt.includes('BitacoraExcelExporter.writeWorkbookToCache'));
  assert.ok(androidVm.includes('saveBitacoraSegmentsAndSyncClassic'));
  assert.ok(rulesSrc.includes('match /attendanceBitacoras/{bitacoraId}'));
});

test('Modo Avanzado fix & UX: dot-free bitacoraDocId, pre-Ingreso classic card, post-Ingreso transformation & long red Salida button', async () => {
  const {
    bitacoraDocId,
    initialActivityCodeForWorkType,
  } = await import('./public/js/bitacora-models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');

  // 1. Firestore rule isValidId forbids dots (.) — bitacoraDocId must strip dots & invalid chars
  const docId = bitacoraDocId('2026-12-20', 'VictorHugo.Cayola@gmail.com');
  assert.equal(docId.includes('.'), false);
  assert.equal(docId.includes('@'), false);
  assert.match(docId, /^[a-zA-Z0-9_-]+$/);
  assert.equal(docId, '2026-12-20_victorhugo_cayola_gmail_com');

  // 2. Initial activity code helper per workType & modality
  assert.equal(initialActivityCodeForWorkType('PROYECTO', 'NORMAL'), '1000');
  assert.equal(initialActivityCodeForWorkType('PROYECTO', 'STANDBY'), '4200');
  assert.equal(initialActivityCodeForWorkType('BODEGA', 'NORMAL'), '2020');
  assert.equal(initialActivityCodeForWorkType('VIAJE', 'NORMAL'), '2050');
  assert.equal(initialActivityCodeForWorkType('CURSO', 'NORMAL'), '2040');
  assert.equal(initialActivityCodeForWorkType('OFICINA', 'NORMAL'), '2010');

  // 3. Cross-platform UI contracts for pre-Ingreso classic card -> transformation -> long red Salida button
  const webAtt = read('public', 'js', 'views-attendance.js');
  const webBit = read('public', 'js', 'views-bitacora.js');
  const webRepo = read('public', 'js', 'repository.js');
  const webCss = read('public', 'styles.css');
  const ktModels = read('app', 'src', 'main', 'java', 'com', 'example', 'model', 'AttendanceBitacoraModels.kt');
  const ktBit = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'AttendanceBitacoraView.kt');
  const ktAtt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'AttendanceScreen.kt');
  const ktVm = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProjectsViewModel.kt');

  assert.ok(webAtt.includes('renderBitacoraAdvancedView(state, { todayClockHtml })'));
  assert.ok(webAtt.includes('seedBitacoraOnClassicEntry'));
  assert.ok(webRepo.includes('export async function seedBitacoraOnClassicEntry'));
  assert.ok(webBit.includes('!hasStartedShift'));
  assert.ok(webBit.includes('bitacora-exit-red-btn'));
  assert.ok(webBit.includes('openBitacoraExitModal'));
  assert.ok(webCss.includes('.bitacora-exit-red-btn'));

  assert.ok(ktModels.includes('fun initialActivityCodeForWorkType'));
  assert.ok(ktModels.includes('Regex("[^a-z0-9_-]")'));
  assert.ok(ktBit.includes('todayClockCardContent'));
  assert.ok(ktBit.includes('bitacora_long_red_exit_button'));
  assert.ok(ktAtt.includes('seedBitacoraOnClassicEntry'));
  assert.ok(ktVm.includes('fun seedBitacoraOnClassicEntry'));
});

test('Billetera Operacional & Solicitud de Anticipos 4 etapas: roles Finanzas/Contabilidad, matematica billetera, Excel anticipo, notificaciones cadena y barra inferior', async () => {
  const {
    normalizeWorkspaceExpenseSettings,
    isFinanceHeadUser,
    isAccountingHeadUser,
    isSpecialExpenseTrayUser,
    canAccessExpenseModuleForUser,
    isAdvanceRejectedStatus,
    normalizeExpenseAdvance,
    normalizeExpenseWallet,
    normalizeExpenseWalletTransaction,
    computeWalletApplication,
    buildAdvanceChainEmails,
    buildAdvanceToFinanceEmailSubject,
    buildAdvanceToFinanceEmailBody,
    buildAdvanceToAccountingEmailSubject,
    buildAdvanceToAccountingEmailBody,
    countPendingExpenseTabBadges,
  } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');

  // 1. Settings & role overrides for Finanzas / Contabilidad
  const settings = normalizeWorkspaceExpenseSettings({
    expenseSectionEnabled: false,
    financeHeadEmail: 'Eyubith.Solano@Core-Tec.cl',
    accountingHeadEmail: 'Jocelyn.Nunez@Core-Tec.cl',
  });
  assert.equal(settings.financeHeadEmail, 'eyubith.solano@core-tec.cl');
  assert.equal(settings.accountingHeadEmail, 'jocelyn.nunez@core-tec.cl');
  assert.equal(isFinanceHeadUser(settings, 'EYUBITH.SOLANO@CORE-TEC.CL'), true);
  assert.equal(isAccountingHeadUser(settings, 'jocelyn.nunez@core-tec.cl'), true);
  assert.equal(isSpecialExpenseTrayUser(settings, 'eyubith.solano@core-tec.cl'), true);
  // Special tray roles keep access even when expenseSectionEnabled is false for general workers
  assert.equal(canAccessExpenseModuleForUser(settings, 'tecnico@core-tec.cl'), false);
  assert.equal(canAccessExpenseModuleForUser(settings, 'eyubith.solano@core-tec.cl'), true);
  assert.equal(canAccessExpenseModuleForUser(settings, 'jocelyn.nunez@core-tec.cl'), true);

  // 2. Wallet initialization ($0 default) and automatic application math
  const zeroWallet = normalizeExpenseWallet(null, 'uid_tech_1');
  assert.equal(zeroWallet.balanceClp, 0);
  const appSurplus = computeWalletApplication(100000, 65000);
  assert.equal(appSurplus.appliedFromWallet, 65000);
  assert.equal(appSurplus.remainingWalletBalance, 35000);
  assert.equal(appSurplus.reimbursableDifference, 0);

  const appReimburse = computeWalletApplication(40000, 75000);
  assert.equal(appReimburse.appliedFromWallet, 40000);
  assert.equal(appReimburse.remainingWalletBalance, 0);
  assert.equal(appReimburse.reimbursableDifference, 35000);

  const normTx = normalizeExpenseWalletTransaction({
    type: 'RENDICION_APROBADA',
    amountClp: 65000,
    balanceAfterClp: 35000,
    referenceId: 'auth_99',
    projectName: 'Talinay Oriente',
  }, 'deb_auth_99');
  assert.equal(normTx.type, 'RENDICION_APROBADA');
  assert.equal(normTx.amountClp, 65000);
  assert.equal(normTx.balanceAfterClp, 35000);

  // 3. Advance normalization, chain emails & rejection status helpers
  assert.equal(isAdvanceRejectedStatus('RECHAZADA_SUPERVISOR'), true);
  assert.equal(isAdvanceRejectedStatus('RECHAZADA_FINANZAS'), true);
  assert.equal(isAdvanceRejectedStatus('RECHAZADA_CONTABILIDAD'), true);
  assert.equal(isAdvanceRejectedStatus('CONTABILIZADA_APROBADA'), false);

  const chain = buildAdvanceChainEmails(
    'Tech@Core-Tec.cl',
    'sup@core-tec.cl',
    'EYUBITH.SOLANO@CORE-TEC.CL',
    'jocelyn.nunez@core-tec.cl',
    'sup@core-tec.cl',
  );
  assert.deepEqual(chain, [
    'tech@core-tec.cl',
    'sup@core-tec.cl',
    'eyubith.solano@core-tec.cl',
    'jocelyn.nunez@core-tec.cl',
  ]);

  const fakeSig = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==';
  const adv = normalizeExpenseAdvance({
    requesterUid: 'u1',
    requesterEmail: 'tech@core-tec.cl',
    requesterName: 'Juan Pérez',
    requesterRut: '12.345.678-9',
    requesterRole: 'Técnico Especialista',
    projectId: 'p1',
    projectName: 'Cururos Polipasto',
    amount: 120000,
    reason: 'Peajes, combustible y alimentación en terreno',
    status: 'APROBADA_FINANZAS_POR_ENVIAR',
    requesterSignatureDataUrl: fakeSig,
    approverEmail: 'sup@core-tec.cl',
    approverName: 'Carlos Supervisor',
    approverSignatureDataUrl: fakeSig,
    supervisorResolvedDateIso: '2026-12-20',
    financeHeadEmail: 'eyubith.solano@core-tec.cl',
    financeHeadName: 'Eyubith Solano',
    financeSignatureDataUrl: fakeSig,
    financeResolvedDateIso: '2026-12-20',
    accountingHeadEmail: 'jocelyn.nunez@core-tec.cl',
    chainEmails: chain,
    unreadRejectionForEmails: ['tech@core-tec.cl', 'sup@core-tec.cl'],
    requestedAtMillis: 1766200000000,
  }, 'adv_test_01');

  assert.equal(adv.amount, 120000);
  assert.equal(adv.status, 'APROBADA_FINANZAS_POR_ENVIAR');
  assert.equal(adv.unreadRejectionForEmails.length, 2);

  // Badge counts for Supervisor, Finanzas, Contabilidad & unread rejections
  assert.equal(countPendingExpenseTabBadges({
    userEmail: 'eyubith.solano@core-tec.cl',
    settings,
    authorizations: [],
    advances: [adv],
  }), 1);
  assert.equal(countPendingExpenseTabBadges({
    userEmail: 'jocelyn.nunez@core-tec.cl',
    settings,
    authorizations: [],
    advances: [{ ...adv, status: 'ENVIADA_A_CONTABILIDAD', unreadRejectionForEmails: [] }],
  }), 1);
  assert.equal(countPendingExpenseTabBadges({
    userEmail: 'tech@core-tec.cl',
    settings,
    authorizations: [],
    advances: [adv],
  }), 1); // unreadRejectionForEmails

  // Email builders (concise title + Finanzas deposit receipt + Contabilidad 3ra firma)
  assert.ok(buildAdvanceToFinanceEmailSubject(adv).includes('Anticipo · A Finanzas'));
  assert.ok(buildAdvanceToFinanceEmailBody(adv).includes('Juan Pérez'));
  assert.ok(buildAdvanceToAccountingEmailSubject(adv).includes('Anticipo · A Contabilidad (3ra Firma)'));
  assert.ok(buildAdvanceToAccountingEmailBody(adv).includes('3ra firma de cierre contable'));

  // 4. Advance PDF generation with CORE-TEC logo + embedded signatures (ADM-FO-06 v02)
  const { buildAnticipoFirmasPdfBlob, buildAnticipoPdfFileName } = await import('./public/js/expense-pdf.js');
  assert.equal(buildAnticipoPdfFileName(adv), 'Anticipo_Juan_Perez_2026-12_firmas.pdf');
  const advPdf = await buildAnticipoFirmasPdfBlob({ advance: adv });
  const advPdfText = Buffer.from(advPdf.bytes).toString('latin1');
  assert.ok(advPdfText.startsWith('%PDF-1.4'));
  assert.ok(advPdfText.includes('SOLICITUD DE ANTICIPO'));
  assert.ok(advPdfText.includes('ADM-FO-06'));
  assert.ok(advPdfText.includes('Cururos Polipasto'));
  assert.ok(advPdfText.includes('Peajes, combustible'));

  // 5. Cross-platform contracts (PWA + Android + Firestore Rules + Service Worker)
  const appJs = read('public', 'js', 'app.js');
  const viewsExp = read('public', 'js', 'views-expenses.js');
  const viewsAdv = read('public', 'js', 'views-expense-advances.js');
  const repoJs = read('public', 'js', 'repository.js');
  const swJs = read('public', 'sw.js');
  const mainKt = read('app', 'src', 'main', 'java', 'com', 'example', 'MainActivity.kt');
  const vmKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProjectsViewModel.kt');
  const expKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseReportsScreen.kt');
  const traysKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseAdvanceTrays.kt');
  const walletKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseWalletAndAdvanceComponents.kt');
  const rulesSrc = read('firestore.rules');

  assert.ok(appJs.includes('data-nav="expenses"'));
  assert.ok(appJs.includes('dispatchAdvanceRejectionNotifications'));
  assert.ok(viewsExp.includes('wallet-auto-apply-card'));
  assert.ok(viewsAdv.includes('openDirectSendAdvanceModal'));
  assert.ok(repoJs.includes('resolveExpenseAuthorizationAsFinance') && repoJs.includes('RENDICION_APROBADA'));
  assert.ok(repoJs.includes('finalizeAdvanceAsAccounting') && repoJs.includes('ANTICIPO_APROBADO'));
  assert.ok(swJs.includes('/js/expense-pdf.js') && swJs.includes('/js/views-expense-advances.js'));
  assert.equal(swJs.includes('expense-advance-excel.js'), false);

  assert.ok(mainKt.includes('nav_expenses'));
  assert.ok(vmKt.includes('resolveExpenseAuthorizationAsFinance') && vmKt.includes('finalizeAdvanceAsAccounting'));
  assert.ok(vmKt.includes('expenseWalletState') && vmKt.includes('expenseAdvancesState'));
  assert.ok(expKt.includes('ExpenseWalletAndAdvanceSection') || expKt.includes('WalletHeroCard'));
  assert.ok(traysKt.includes('SupervisorAdvanceTrayCard') && traysKt.includes('FinanceTrayAdvanceCard') && traysKt.includes('AccountingTrayAdvanceCard'));
  assert.ok(walletKt.includes('WalletHeroCard'));
  assert.ok(rulesSrc.includes('match /expenseWallets/{walletUid}') && rulesSrc.includes('match /expenseAdvances/{advanceId}'));
});

test('Offline-first background email outbox contracts across PWA, Vercel API, Firestore rules, and Android', async () => {
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...p) => fs.readFileSync(path.join(process.cwd(), ...p), 'utf8');
  // 1. Idempotent dispatch IDs
  const fixedDate = new Date(2026, 11, 20, 14, 5, 0);
  const rendId = generateUniqueDispatchId('RENDICION', fixedDate);
  const antId = generateUniqueDispatchId('ANTICIPO', fixedDate);
  assert.match(rendId, /^REND-20261220-[0-9A-Z]{4}$/);
  assert.match(antId, /^ANT-20261220-[0-9A-Z]{4}$/);

  // 2. Hybrid 2.3 MB Storage threshold
  assert.equal(CLIENT_STORAGE_THRESHOLD_BYTES, 2_300_000);
  assert.equal(shouldUseStorageFallback(2_300_000), false);
  assert.equal(shouldUseStorageFallback(2_300_001), true);

  // 3. Exact date-time formatting
  const dtText = formatDispatchDateTimeExact(fixedDate.getTime());
  assert.equal(dtText, '20/12/2026 14:05');

  // 4. Four status resolutions + legacy fallback
  const queued = resolveEffectiveDispatchDisplay({
    sourceRecordId: 'rep_1',
    docType: 'RENDICION',
    outboxItems: [{ idRendicion: 'REND-20261220-AA11', docType: 'RENDICION', sourceRecordId: 'rep_1', estado: 'EN_COLA', updatedAtMillis: 100 }],
  });
  assert.equal(queued.status, 'EN_COLA');
  assert.equal(queued.badgeClass, 'badge-amber');
  assert.ok(renderDispatchStatusHtml(queued).includes('En cola (sin señal)'));

  const sending = resolveEffectiveDispatchDisplay({
    sourceRecordId: 'rep_1',
    docType: 'RENDICION',
    outboxItems: [{ idRendicion: 'REND-20261220-AA11', docType: 'RENDICION', sourceRecordId: 'rep_1', estado: 'ENVIANDO', updatedAtMillis: 200 }],
  });
  assert.equal(sending.status, 'ENVIANDO');
  assert.equal(sending.badgeClass, 'badge-blue');
  assert.ok(renderDispatchStatusHtml(sending).includes('Enviando...'));

  const errored = resolveEffectiveDispatchDisplay({
    sourceRecordId: 'rep_1',
    docType: 'RENDICION',
    outboxItems: [{ idRendicion: 'REND-20261220-AA11', docType: 'RENDICION', sourceRecordId: 'rep_1', estado: 'ERROR', errorMessage: 'Fallo SMTP', updatedAtMillis: 300 }],
  });
  assert.equal(errored.status, 'ERROR');
  assert.equal(errored.badgeClass, 'badge-red');
  const errHtml = renderDispatchStatusHtml(errored);
  assert.ok(errHtml.includes('Error de envío'));
  assert.ok(errHtml.includes('Reintentar envío'));
  assert.ok(errHtml.includes('Fallo SMTP'));

  const sent = resolveEffectiveDispatchDisplay({
    sourceRecordId: 'rep_1',
    docType: 'RENDICION',
    outboxItems: [],
    serverDispatches: [{ idRendicion: 'REND-20261220-AA11', docType: 'RENDICION', sourceRecordId: 'rep_1', estado: 'ENVIADO', fechaEnvioMillis: fixedDate.getTime() }],
  });
  assert.equal(sent.status, 'ENVIADO');
  assert.equal(sent.badgeClass, 'badge-green');
  assert.ok(renderDispatchStatusHtml(sent).includes('Enviado · 20/12/2026 14:05'));

  assert.ok(OFFLINE_SAVED_NOTICE.includes('Guardado en tu equipo'));

  // 5. Cross-platform removal of mailto & manual confirmation flows in expenses/advances
  const viewsExp = read('public', 'js', 'views-expenses.js');
  const viewsAdv = read('public', 'js', 'views-expense-advances.js');
  const appJs = read('public', 'js', 'app.js');
  const swJs = read('public', 'sw.js');
  const rulesSrc = read('firestore.rules');
  const storageRules = read('storage.rules');
  const expKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseReportsScreen.kt');
  const dlgKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'components', 'ExpenseReportDialogs.kt');
  const traysKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseAdvanceTrays.kt');
  const vmKt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProjectsViewModel.kt');
  const outboxKt = read('app', 'src', 'main', 'java', 'com', 'example', 'data', 'ExpenseDispatchOutbox.kt');

  assert.ok(!viewsExp.includes('mailto:'));
  assert.ok(!viewsAdv.includes('mailto:'));
  assert.ok(!viewsAdv.includes('openAdvanceEmailConfirmFlow'));
  assert.ok(!dlgKt.includes('ACTION_SEND_MULTIPLE'));
  assert.ok(!traysKt.includes('AdvanceEmailSentConfirmDialog'));
  assert.ok(!expKt.includes('AdvanceEmailSentConfirmDialog'));
  assert.ok(appJs.includes('procesarColaPendiente'));
  assert.ok(swJs.includes('/js/outbox-dispatch.js'));
  assert.ok(rulesSrc.includes('match /rendiciones_envios/{dispatchId}'));
  assert.ok(storageRules.includes('match /expenseDispatches/{userId}/{dispatchId}/{fileName}'));
  assert.ok(vmKt.includes('enqueueExpenseReportEmail') && vmKt.includes('enqueueAdvanceEmail'));
  assert.ok(outboxKt.includes('procesarColaPendiente') && outboxKt.includes('deleteRecursively'));
});

test('Attendance Excel sorting (Hora de Marcado -> Nombre alfabetico + resumen alfabetico), Modificar Fecha Platinum controls & Group Standby parity', async () => {
  const { buildWorkbookUint8Array } = await import('./public/js/xlsx-exporter.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');

  // 1. Excel sorting: Primary = Hora de Marcado, Secondary = Alphabetical Name, Casa at end of day, Summary = Alphabetical
  const projects = [
    { id: 'p1', name: 'Parque Norte', code: '101', memberEmails: ['zulema@acme.cl', 'carlos@acme.cl', 'ana@acme.cl', 'diego@acme.cl', 'bruno@acme.cl'] },
  ];
  const workerProfiles = [
    { id: 'w1', email: 'zulema@acme.cl', displayName: 'Zulema Vera', userCode: 'U01' },
    { id: 'w2', email: 'carlos@acme.cl', displayName: 'Carlos Rojas', userCode: 'U02' },
    { id: 'w3', email: 'ana@acme.cl', displayName: 'Ana Muñoz', userCode: 'U03' },
    { id: 'w4', email: 'diego@acme.cl', displayName: 'Diego Tapia', userCode: 'U04' },
    { id: 'w5', email: 'bruno@acme.cl', displayName: 'Bruno Castro', userCode: 'U05' },
  ];
  const records = [
    // Deliberately unsorted: Diego 09:15, Zulema 08:00, Bruno CASA, Carlos 08:00, Ana 08:00, Diego early 07:30 on another row
    { id: 'r1', projectId: 'p1', projectName: 'Parque Norte', projectCode: '101', userEmail: 'zulema@acme.cl', userName: 'Zulema Vera', workType: 'PROYECTO', modality: 'STANDBY', dateKey: '2026-12-10', displayDate: '10/12/2026', monthKey: '2026-12', entryTime: '08:00', exitTime: '17:00', markedAtMillis: 100 },
    { id: 'r2', projectId: 'p1', projectName: 'Parque Norte', projectCode: '101', userEmail: 'bruno@acme.cl', userName: 'Bruno Castro', workType: 'CASA', modality: 'NORMAL', dateKey: '2026-12-10', displayDate: '10/12/2026', monthKey: '2026-12', entryTime: '', exitTime: '', markedAtMillis: 101 },
    { id: 'r3', projectId: 'p1', projectName: 'Parque Norte', projectCode: '101', userEmail: 'carlos@acme.cl', userName: 'Carlos Rojas', workType: 'PROYECTO', modality: 'STANDBY', dateKey: '2026-12-10', displayDate: '10/12/2026', monthKey: '2026-12', entryTime: '08:00', exitTime: '17:00', markedAtMillis: 102 },
    { id: 'r4', projectId: 'p1', projectName: 'Parque Norte', projectCode: '101', userEmail: 'ana@acme.cl', userName: 'Ana Muñoz', workType: 'PROYECTO', modality: 'STANDBY', dateKey: '2026-12-10', displayDate: '10/12/2026', monthKey: '2026-12', entryTime: '08:00', exitTime: '17:00', markedAtMillis: 103 },
    { id: 'r5', projectId: 'p1', projectName: 'Parque Norte', projectCode: '101', userEmail: 'diego@acme.cl', userName: 'Diego Tapia', workType: 'PROYECTO', modality: 'NORMAL', dateKey: '2026-12-10', displayDate: '10/12/2026', monthKey: '2026-12', entryTime: '07:30', exitTime: '16:30', markedAtMillis: 104 },
    // Second day for Diego so Diego has more worked days than Ana/Bruno — summary MUST still be alphabetical!
    { id: 'r6', projectId: 'p1', projectName: 'Parque Norte', projectCode: '101', userEmail: 'diego@acme.cl', userName: 'Diego Tapia', workType: 'PROYECTO', modality: 'NORMAL', dateKey: '2026-12-11', displayDate: '11/12/2026', monthKey: '2026-12', entryTime: '08:00', exitTime: '17:00', markedAtMillis: 105 },
  ];

  const xlsxBytes = buildWorkbookUint8Array({
    records,
    projects,
    workerProfiles,
    asOfDateKey: '2026-12-11',
  });
  const xml = Buffer.from(xlsxBytes).toString('utf8');
  // Extract sheet1 portion (before Resumen section and within Resumen section)
  const summaryMarker = 'Resumen de asistencia por integrante (días)';
  const summaryIdx = xml.indexOf(summaryMarker);
  assert.ok(summaryIdx > 0);
  const detailXml = xml.slice(0, summaryIdx);
  const summaryXml = xml.slice(summaryIdx, xml.indexOf('TOTAL EQUIPO', summaryIdx));

  // On 10-12-2026: Diego (07:30) -> Ana (08:00) -> Carlos (08:00) -> Zulema (08:00) -> Bruno (Casa)
  const day10Rows = detailXml.split('</row>').filter((r) => r.includes('10-12-2026'));
  const day10Order = day10Rows.map((r) => {
    for (const name of ['Diego Tapia', 'Ana Muñoz', 'Carlos Rojas', 'Zulema Vera', 'Bruno Castro']) {
      if (r.includes(name)) return name;
    }
    return '';
  }).filter(Boolean);
  assert.deepEqual(day10Order, ['Diego Tapia', 'Ana Muñoz', 'Carlos Rojas', 'Zulema Vera', 'Bruno Castro']);

  // Summary table must be strictly alphabetical regardless of workedDaysCount
  const summaryNames = summaryXml.split('</row>').map((r) => {
    for (const name of ['Ana Muñoz', 'Bruno Castro', 'Carlos Rojas', 'Diego Tapia', 'Zulema Vera']) {
      if (r.includes(name)) return name;
    }
    return '';
  }).filter(Boolean);
  assert.deepEqual(summaryNames, ['Ana Muñoz', 'Bruno Castro', 'Carlos Rojas', 'Diego Tapia', 'Zulema Vera']);

  // 2. Cross-platform contracts for Modificar fecha, Platinum delete, and Group Standby propagation
  const webAtt = read('public', 'js', 'views-attendance.js');
  const webRepo = read('public', 'js', 'repository.js');
  const ktRepo = read('app', 'src', 'main', 'java', 'com', 'example', 'data', 'TurbineWorkRepository.kt');
  const ktComp = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'AttendanceComponents.kt');
  const ktVm = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ProjectsViewModel.kt');
  const rulesSrc = read('firestore.rules');

  assert.ok(webAtt.includes('pd-delete-btn') && webAtt.includes('pd-wt') && webAtt.includes('pd-project'));
  assert.ok(webAtt.includes('Standby se aplicará a '));
  assert.ok(webRepo.includes("existingModality === 'STANDBY'") && webRepo.includes("updates.modality = 'STANDBY'"));
  assert.ok(ktRepo.includes('attachModality') && ktRepo.includes('AttendanceModality.STANDBY'));
  assert.ok(ktComp.includes('past_project_selector') && ktComp.includes('past_worktype_selector') && ktComp.includes('past_delete_attendance_button'));
  assert.ok(ktComp.includes('crew_dialog_modality_standby') && ktComp.includes('crew_dialog_standby_group_notice'));
  assert.ok(ktVm.includes('previousRecordToReplace'));
  assert.ok(rulesSrc.includes("'modality'") && rulesSrc.includes("req.modality == 'STANDBY'"));
});

test('Platinum Expense Demo Sandbox (Modo Test ADM-PR-02): 10-step lifecycle, Finance-only debit, DEVOLUCION/REEMBOLSO, archive close & rewind', async () => {
  const {
    createEmptyDemoState,
    computeCurrentDemoStep,
    generateDemoDispatchId,
    createDemoAdvance,
    supervisorApproveDemoAdvance,
    markDemoAdvanceSentToFinance,
    financeApproveDemoAdvance,
    markDemoAdvanceSentToAccounting,
    accountingApproveAndCreditDemoAdvance,
    rejectDemoAdvanceAtStage,
    rewindDemoAdvanceStep,
    buildDefaultDemoExpenseItems,
    upsertDemoReport,
    submitDemoReportForApproval,
    supervisorApproveDemoReport,
    markDemoReportSentToAccounting,
    accountingApproveDemoReport,
    markDemoReportSentToFinance,
    financeApproveAndDebitDemoReport,
    submitDemoReturnProof,
    financeValidateDemoReturn,
    markDemoReportSentToArchive,
    accountingArchiveAndCloseDemoReport,
    rejectDemoReportAtStage,
    rewindDemoReportStep,
    jumpToDemoStep,
    startNewDemoReportKeepingWallet,
  } = await import('./public/js/expense-demo.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');

  // 1. Dispatch IDs start with TEST-ANT- and TEST-REND-
  assert.match(generateDemoDispatchId('ANTICIPO'), /^TEST-ANT-\d{8}-[A-Z0-9]{4}$/);
  assert.match(generateDemoDispatchId('RENDICION'), /^TEST-REND-\d{8}-[A-Z0-9]{4}$/);

  // 2. Full 10-step ADM-PR-02 lifecycle from $0 Demo Wallet
  let d = createEmptyDemoState({
    userEmail: 'platinum@core-tec.cl',
    userName: 'Victor Platinum',
    defaultProjectName: 'Cururos',
  });
  assert.equal(d.wallet.balanceClp, 0);
  assert.equal(computeCurrentDemoStep(d), 1);

  d = createDemoAdvance(d, { amount: 150000, reason: 'Peajes demo', projectName: 'Cururos' });
  assert.equal(computeCurrentDemoStep(d), 2);

  // Rejection simulation at Supervisor Advance does not credit wallet
  const rejectedAdv = rejectDemoAdvanceAtStage(d, { stage: 'SUPERVISOR', comment: 'Falta detalle' });
  assert.equal(rejectedAdv.advance.status, 'RECHAZADA_SUPERVISOR');
  assert.equal(rejectedAdv.rejectionNotices.length, 1);

  d = supervisorApproveDemoAdvance(d, {});
  assert.equal(computeCurrentDemoStep(d), 3);

  d = markDemoAdvanceSentToFinance(d, 'SKIP-EMAIL');
  assert.equal(d.advance.financeDispatchId, 'SKIP-EMAIL');
  assert.equal(computeCurrentDemoStep(d), 4);

  d = financeApproveDemoAdvance(d, {});
  d = markDemoAdvanceSentToAccounting(d, 'TEST-ANT-20261223-BBB2');
  assert.equal(computeCurrentDemoStep(d), 5);

  d = accountingApproveAndCreditDemoAdvance(d);
  assert.equal(d.wallet.balanceClp, 150000);
  assert.equal(d.wallet.totalCreditedClp, 150000);
  assert.ok(d.advance.transferReceiptDataUrl.startsWith('data:image/'));
  assert.equal(computeCurrentDemoStep(d), 6);

  // Block B: 2 default receipts totaling 110,000 CLP + mandatory 1:1 photo proof check
  const items = buildDefaultDemoExpenseItems('2026-12-23');
  assert.equal(items.length, 2);
  d = upsertDemoReport(d, { items, photos: [] });
  const blockedWithoutPhotos = submitDemoReportForApproval(d);
  assert.equal(blockedWithoutPhotos.report.authStatus, 'BORRADOR');

  d = upsertDemoReport(d, {
    items,
    photos: [
      { id: 'ph1', itemNumber: 1, fileName: 'b1.jpg', sizeBytes: 1000, dataUrl: 'data:image/jpeg;base64,AA==' },
      { id: 'ph2', itemNumber: 2, fileName: 'b2.jpg', sizeBytes: 1000, dataUrl: 'data:image/jpeg;base64,AA==' },
    ],
  });
  d = submitDemoReportForApproval(d);
  assert.equal(computeCurrentDemoStep(d), 7);

  // Step 7: Supervisor V°B° -> MUST NOT debit Demo Wallet yet!
  d = supervisorApproveDemoReport(d, {});
  assert.equal(d.report.authStatus, 'APROBADA_SUPERVISOR_POR_ENVIAR');
  assert.equal(d.wallet.balanceClp, 150000);
  assert.equal(d.report.walletDebited, false);

  // Send/Skip to Contabilidad -> Step 8
  d = markDemoReportSentToAccounting(d, 'SKIP-EMAIL');
  assert.equal(d.report.authStatus, 'PENDIENTE_CONTABILIDAD');
  assert.equal(computeCurrentDemoStep(d), 8);

  // Rejection at Contabilidad -> notifies 3 roles, zero wallet debit
  const rejectedAcc = rejectDemoReportAtStage(d, { stage: 'CONTABILIDAD', comment: 'Falta respaldo' });
  assert.equal(rejectedAcc.report.authStatus, 'RECHAZADA_CONTABILIDAD');
  assert.equal(rejectedAcc.wallet.balanceClp, 150000);
  assert.equal(rejectedAcc.rejectionNotices[0].stage, 'RENDICION_CONTABILIDAD');

  // Step 8: Contabilidad Conforme stamps 3ra firma WITHOUT debiting wallet yet (DEMO-REN already assigned at worker submit)!
  d = accountingApproveDemoReport(d, { resolvedDateIso: '2026-12-23' });
  assert.equal(d.report.authStatus, 'CONFORME_CONTABILIDAD_POR_ENVIAR');
  assert.equal(d.report.rendicionNumber, 'DEMO-REN-2026-001');
  assert.ok(d.report.accountingSignatureDataUrl.startsWith('data:image/'));
  assert.equal(d.wallet.balanceClp, 150000);
  assert.equal(d.report.walletDebited, false);

  // Send/Skip to Finanzas -> Step 9
  d = markDemoReportSentToFinance(d, 'SKIP-EMAIL');
  assert.equal(d.report.authStatus, 'PENDIENTE_FINANZAS');
  assert.equal(computeCurrentDemoStep(d), 9);

  // Rejection at Finanzas -> notifies 4-role chain, zero wallet debit
  const rejectedFin = rejectDemoReportAtStage(d, { stage: 'FINANZAS', comment: 'Boleta ilegible' });
  assert.equal(rejectedFin.report.authStatus, 'RECHAZADA_FINANZAS');
  assert.equal(rejectedFin.wallet.balanceClp, 150000);
  assert.equal(rejectedFin.rejectionNotices[0].chainEmails.length, 4);

  // Step 9 Variant A: Finanzas approves (no signature) & requires DEVOLUCION of $40,000 -> debits $110,000 NOW
  const devBranch = financeApproveAndDebitDemoReport(d, { underSpendChoice: 'DEVOLUCION' });
  assert.equal(devBranch.report.authStatus, 'PENDIENTE_DEVOLUCION_TRABAJADOR');
  assert.equal(devBranch.report.settlementType, 'DEVOLUCION');
  assert.equal(devBranch.report.financeSignatureDataUrl, '');
  assert.equal(devBranch.report.returnRequestedAmount, 40000);
  assert.equal(devBranch.wallet.balanceClp, 40000);
  assert.equal(devBranch.wallet.totalDebitedClp, 110000);
  assert.equal(devBranch.report.walletDebited, true);

  // Worker return routes DIRECTLY to Contabilidad Archivo (PENDIENTE_ARCHIVO) with CC Finanzas
  const devSubmitted = submitDemoReturnProof(devBranch, { returnDateIso: '2026-12-24' });
  assert.equal(devSubmitted.report.authStatus, 'PENDIENTE_ARCHIVO');
  assert.equal(devSubmitted.report.returnStatus, 'DEVOLUCION_ENVIADA');
  assert.equal(devSubmitted.report.accountingArchiveStatus, 'PENDIENTE_ARCHIVO');
  assert.ok(devSubmitted.report.returnReceiptDataUrl.startsWith('data:image/'));

  // Step 10: Contabilidad archives & closes (ARCHIVADA_CERRADA)
  const atArchive = markDemoReportSentToArchive(devSubmitted, 'TEST-REND-20261223-AAA1');
  assert.equal(computeCurrentDemoStep(atArchive), 10);
  const closed = accountingArchiveAndCloseDemoReport(atArchive);
  assert.equal(closed.report.authStatus, 'ARCHIVADA_CERRADA');
  assert.equal(closed.report.accountingArchiveStatus, 'ARCHIVADA_CERRADA');

  // Step 9 Variant B: Keep remainder in wallet (MANTENER_EN_BILLETERA)
  d = financeApproveAndDebitDemoReport(d, { underSpendChoice: 'MANTENER_EN_BILLETERA' });
  assert.equal(d.report.authStatus, 'APROBADA_FINANZAS_POR_ENVIAR');
  assert.equal(d.report.settlementType, 'MANTENER_EN_BILLETERA');
  assert.equal(d.wallet.balanceClp, 40000);
  assert.equal(d.wallet.totalDebitedClp, 110000);
  assert.equal(d.report.walletDebited, true);

  // Rewind past Finanzas restores $150,000 cleanly while keeping DEMO-REN-2026-001
  const rewoundFin = rewindDemoReportStep(d);
  assert.equal(rewoundFin.report.authStatus, 'PENDIENTE_FINANZAS');
  assert.equal(rewoundFin.wallet.balanceClp, 150000);
  assert.equal(rewoundFin.wallet.totalDebitedClp, 0);
  assert.equal(rewoundFin.report.walletDebited, false);
  assert.equal(rewoundFin.report.rendicionNumber, 'DEMO-REN-2026-001');

  // Rewind past Contabilidad Step 8 clears 3ra firma; rewind all the way back to BORRADOR clears DEMO-REN-2026-001 & seq
  const rewoundBackTo8 = rewindDemoReportStep(rewindDemoReportStep(rewoundFin));
  assert.equal(rewoundBackTo8.report.authStatus, 'PENDIENTE_CONTABILIDAD');
  assert.equal(rewoundBackTo8.report.accountingSignatureDataUrl, '');
  assert.equal(rewoundBackTo8.report.rendicionNumber, 'DEMO-REN-2026-001');
  const rewoundToDraft = rewindDemoReportStep(rewindDemoReportStep(rewindDemoReportStep(rewoundBackTo8)));
  assert.equal(rewoundToDraft.report.authStatus, 'BORRADOR');
  assert.equal(rewoundToDraft.report.rendicionNumber, '');
  assert.equal(rewoundToDraft.demoRendicionSeqByYear['2026'], 0);

  // Jump back to Step 2 reverts both report debit and advance credit cleanly
  const jumpedTo2 = jumpToDemoStep(d, 2);
  assert.equal(computeCurrentDemoStep(jumpedTo2), 2);
  assert.equal(jumpedTo2.wallet.balanceClp, 0);
  assert.equal(jumpedTo2.wallet.totalCreditedClp, 0);
  assert.equal(jumpedTo2.advance.walletCredited, false);
  assert.equal(jumpedTo2.report, null);

  // Rewind Advance single step from Step 2 returns to Step 1
  const rewoundAdv = rewindDemoAdvanceStep(jumpedTo2);
  assert.equal(computeCurrentDemoStep(rewoundAdv), 1);

  // Start new report keeping $40,000 wallet balance
  const nextCycle = startNewDemoReportKeepingWallet(d);
  assert.equal(nextCycle.wallet.balanceClp, 40000);
  assert.equal(nextCycle.report, null);

  // 3. Cross-platform parity contracts (PWA + Android + Backend + .env.example)
  const envExample = read('.env.example');
  const apiSend = read('api', 'send-rendicion.js');
  const swJs = read('public', 'sw.js');
  const webExpenses = read('public', 'js', 'views-expenses.js');
  const webDemoView = read('public', 'js', 'views-expense-demo.js');
  const webOutbox = read('public', 'js', 'outbox-dispatch.js');
  const ktScreen = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseReportsScreen.kt');
  const ktDemo = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseDemoScreen.kt');
  const ktDemoBlocks = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseDemoBlocks.kt');
  const ktOutbox = read('app', 'src', 'main', 'java', 'com', 'example', 'data', 'ExpenseDispatchOutbox.kt');

  assert.ok(envExample.includes('API_BASE_URL=https://core-tec-avances.vercel.app'));
  assert.ok(apiSend.includes('[PRUEBA DEMO]') && apiSend.includes('if (!isDemo && docType'));
  assert.ok(swJs.includes('/js/expense-demo.js') && swJs.includes('/js/views-expense-demo.js') && swJs.includes('/js/expense-pdf.js'));
  assert.ok(webExpenses.includes("id: 'demo'") && webExpenses.includes('renderExpenseDemoSandboxHtml'));
  assert.ok(webDemoView.includes('openDemoRealisticItemModal') && webDemoView.includes('openDemoRejectionReasonModal'));
  assert.ok(webDemoView.includes('adv-skip-finance-email') && webDemoView.includes('rep-skip-finance-email'));
  assert.ok(webDemoView.includes('data-demo-jump-step') && webDemoView.includes('rep-rewind'));
  assert.ok(webDemoView.includes('buildRendicionPdfPackage') && webDemoView.includes('buildAnticipoFirmasPdfBlob'));
  assert.ok(webOutbox.includes('setSimulatedOfflineMode') && webOutbox.includes('compressImageFileToJpeg'));
  assert.ok(ktScreen.includes('DEMO_SANDBOX') && ktScreen.includes('ExpenseDemoSandboxTab'));
  assert.ok(ktDemo.includes('demo_offline_switch') && ktDemo.includes('ExpenseItemEditorDialog'));
  assert.ok(ktDemo.includes('demo_step_chip_') && ktDemo.includes('DemoRejectionReasonDialog') && ktDemo.includes('ExpensePdfExporter'));
  assert.ok(ktDemoBlocks.includes('demo_skip_rep_finance_button') && ktDemoBlocks.includes('demo_rep_rewind_button'));
  assert.ok(ktDemoBlocks.includes('demo_approve_report_acc_button') && ktDemoBlocks.includes('demo_reject_report_fin_button'));
  assert.ok(ktOutbox.includes('DispatchServerTelemetry') && ktOutbox.includes('setSimulatedOfflineMode'));
});

test('Platinum GPS Attendance Map (Projects & Bodega, Day/Week/Month, Outliers, Audit Observations, Static Tiles) & PWA Light/Dark Theme Overhaul', async () => {
  const {
    GPS_MAP_USER_PALETTE,
    computeMapPeriodWindow,
    shiftMapAnchorDate,
    stableUserColor,
    buildAvailableMapPlaces,
    buildAttendanceGpsMapSnapshot,
    computeStaticTileViewport,
    buildStaticTileUrl,
    formatDistanceKmShort,
  } = await import('./public/js/attendance-gps-map.js');
  const { STANDALONE_BODEGA_PROJECT_ID } = await import('./public/js/models.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...segs) => fs.readFileSync(path.join(process.cwd(), ...segs), 'utf8');

  // 1. Period window math: DAY, WEEK (ISO Mon-Sun), MONTH + anchor shifting
  const dayWin = computeMapPeriodWindow('2026-12-23', 'DAY');
  assert.equal(dayWin.startDateKey, '2026-12-23');
  assert.equal(dayWin.endDateKey, '2026-12-23');
  assert.equal(shiftMapAnchorDate('2026-12-23', 'DAY', -1), '2026-12-22');

  const weekWin = computeMapPeriodWindow('2026-12-23', 'WEEK'); // Wed Dec 23 -> Mon Dec 21 .. Sun Dec 27
  assert.equal(weekWin.startDateKey, '2026-12-21');
  assert.equal(weekWin.endDateKey, '2026-12-27');
  assert.equal(shiftMapAnchorDate('2026-12-23', 'WEEK', 1), '2026-12-30');

  const monthWin = computeMapPeriodWindow('2026-12-23', 'MONTH');
  assert.equal(monthWin.startDateKey, '2026-12-01');
  assert.equal(monthWin.endDateKey, '2026-12-31');
  assert.equal(shiftMapAnchorDate('2026-12-23', 'MONTH', -1), '2026-11-01');

  // 2. Deterministic distinct user colors
  assert.equal(GPS_MAP_USER_PALETTE.length, 16);
  const used = new Set();
  const c1 = stableUserColor('ana@core-tec.cl', used);
  const c2 = stableUserColor('bruno@core-tec.cl', used);
  assert.notEqual(c1, c2);
  assert.equal(stableUserColor('ana@core-tec.cl'), stableUserColor('ANA@CORE-TEC.CL'));

  // 3. Snapshot with Project + Bodega, normal zone, distant outlier, audit observations & no-GPS record
  const projects = [
    {
      id: 'proj_cururos',
      name: 'Cururos',
      code: '101',
      adminEmails: ['admin@core-tec.cl'],
      memberEmails: ['ana@core-tec.cl', 'bruno@core-tec.cl', 'carla@core-tec.cl', 'diego@core-tec.cl'],
    },
  ];
  const workerProfiles = [
    { id: 'w1', email: 'ana@core-tec.cl', displayName: 'Ana Muñoz', role: 'WORKER' },
    { id: 'w2', email: 'bruno@core-tec.cl', displayName: 'Bruno Castro', role: 'WORKER' },
    { id: 'w3', email: 'carla@core-tec.cl', displayName: 'Carla Díaz', role: 'WORKER' },
    { id: 'w4', email: 'diego@core-tec.cl', displayName: 'Diego Tapia', role: 'WORKER' },
    { id: 'w5', email: 'admin@core-tec.cl', displayName: 'Victor Admin', role: 'ADMIN', adminTier: 'PLATINUM' },
  ];

  const places = buildAvailableMapPlaces(projects);
  assert.equal(places.length, 2);
  assert.equal(places[0].key, 'PROJECT:proj_cururos');
  assert.equal(places[1].key, 'BODEGA');

  // Cururos normal zone around (-30.92, -71.63); Outlier ~120km south (-32.02, -71.51)
  const sameDayMillis = new Date(2026, 11, 22, 8, 5, 0).getTime();
  const nextDayMillis = new Date(2026, 11, 23, 10, 0, 0).getTime();

  const records = [
    // Normal self-marked record (Entry + Exit)
    {
      id: 'r1',
      projectId: 'proj_cururos',
      workType: 'PROYECTO',
      userEmail: 'ana@core-tec.cl',
      userName: 'Ana Muñoz',
      dateKey: '2026-12-22',
      entryTime: '08:00',
      exitTime: '17:00',
      entryLat: -30.9201,
      entryLon: -71.6302,
      exitLat: -30.9212,
      exitLon: -71.6311,
      markedAtMillis: sameDayMillis,
      markedByEmail: 'ana@core-tec.cl',
    },
    // Normal zone + Marked in group by peer Ana
    {
      id: 'r2',
      projectId: 'proj_cururos',
      workType: 'PROYECTO',
      userEmail: 'bruno@core-tec.cl',
      userName: 'Bruno Castro',
      dateKey: '2026-12-22',
      entryTime: '08:02',
      entryLat: -30.9225,
      entryLon: -71.6295,
      markedAtMillis: sameDayMillis,
      markedByEmail: 'ana@core-tec.cl',
    },
    // Distant outlier (~122 km south) + Manual + Out-of-Date + Registered by Admin
    {
      id: 'r3',
      projectId: 'proj_cururos',
      workType: 'PROYECTO',
      userEmail: 'carla@core-tec.cl',
      userName: 'Carla Díaz',
      dateKey: '2026-12-22',
      entryTime: '08:30',
      entryLat: -32.0200,
      entryLon: -71.5100,
      manualTime: true,
      markedAtMillis: nextDayMillis,
      markedByEmail: 'admin@core-tec.cl',
      note: 'Ajuste de terreno',
    },
    // No GPS record (registered by Admin manually)
    {
      id: 'r4',
      projectId: 'proj_cururos',
      workType: 'PROYECTO',
      userEmail: 'diego@core-tec.cl',
      userName: 'Diego Tapia',
      dateKey: '2026-12-22',
      entryTime: '08:00',
      exitTime: '17:00',
      manualTime: true,
      markedAtMillis: nextDayMillis,
      markedByEmail: 'admin@core-tec.cl',
    },
    // Bodega record (should ONLY appear in BODEGA scope)
    {
      id: 'r5',
      projectId: STANDALONE_BODEGA_PROJECT_ID,
      workType: 'BODEGA',
      userEmail: 'ana@core-tec.cl',
      userName: 'Ana Muñoz',
      dateKey: '2026-12-22',
      entryTime: '08:15',
      entryLat: -33.4489,
      entryLon: -70.6693,
      markedAtMillis: sameDayMillis,
      markedByEmail: 'ana@core-tec.cl',
    },
  ];

  const snap = buildAttendanceGpsMapSnapshot({
    records,
    projects,
    workerProfiles,
    workspaceAdmins: { platinumEmails: ['admin@core-tec.cl'] },
    placeKey: 'PROJECT:proj_cururos',
    periodMode: 'WEEK',
    anchorDateKey: '2026-12-23',
    normalRadiusKm: 8,
  });

  // Normal center stays anchored near Cururos (-30.92), NOT pulled by Carla's 122 km outlier
  assert.ok(snap.normalZone);
  assert.ok(Math.abs(snap.normalZone.centerLat - -30.921) < 0.05);
  assert.equal(snap.normalZone.points.length, 3); // Ana entry + Ana exit + Bruno entry
  assert.equal(snap.normalZone.segments.length, 1); // Ana entry -> exit
  assert.equal(snap.outlierZones.length, 1);
  assert.equal(snap.outlierZones[0].points.length, 1);
  assert.ok(snap.outlierZones[0].distanceFromNormalKm > 100);
  assert.equal(snap.noGpsRecords.length, 1);
  assert.equal(snap.noGpsRecords[0].displayName, 'Diego Tapia');

  // Verify audit observation badges
  const brunoPt = snap.normalZone.points.find((p) => p.userKey === 'bruno@core-tec.cl');
  assert.equal(brunoPt.observations.isMarkedByPeer, true);
  assert.equal(brunoPt.observations.isRegisteredByAdmin, false);

  const carlaPt = snap.outlierZones[0].points[0];
  assert.equal(carlaPt.observations.isManual, true);
  assert.equal(carlaPt.observations.isOutOfDate, true);
  assert.equal(carlaPt.observations.isRegisteredByAdmin, true);
  assert.equal(carlaPt.observations.badges.length, 3);

  // Bodega scope filters exclusively Bodega record
  const bodegaSnap = buildAttendanceGpsMapSnapshot({
    records,
    projects,
    workerProfiles,
    placeKey: 'BODEGA',
    periodMode: 'WEEK',
    anchorDateKey: '2026-12-23',
  });
  assert.equal(bodegaSnap.activePlace.key, 'BODEGA');
  assert.equal(bodegaSnap.normalZone.points.length, 1);
  assert.equal(bodegaSnap.outlierZones.length, 0);

  // Web Mercator static tile viewport & URLs
  const vp = computeStaticTileViewport(snap.normalZone.bbox, 600, 360);
  assert.ok(vp.zoom >= 10 && vp.zoom <= 17);
  assert.ok(vp.tiles.length >= 1 && vp.tiles.length <= 16);
  const centerProj = vp.project(snap.normalZone.centerLat, snap.normalZone.centerLon);
  assert.ok(Math.abs(centerProj.x - 300) < 2);
  assert.ok(Math.abs(centerProj.y - 180) < 2);
  assert.ok(buildStaticTileUrl('SATELLITE', 14, 100, 200).includes('World_Imagery'));
  assert.ok(buildStaticTileUrl('STREET', 14, 100, 200).includes('openstreetmap.org'));
  assert.equal(formatDistanceKmShort(0.45), '450 m');
  assert.equal(formatDistanceKmShort(122.4), '122 km');

  // 4. Cross-platform contracts (PWA Theme Overhaul + PWA Map + SW Tile Cache + Android Map)
  const indexHtml = read('public', 'index.html');
  const stylesCss = read('public', 'styles.css');
  const appJs = read('public', 'js', 'app.js');
  const swJs = read('public', 'sw.js');
  const webAtt = read('public', 'js', 'views-attendance.js');
  const webMap = read('public', 'js', 'views-attendance-map.js');
  const ktEngine = read('app', 'src', 'main', 'java', 'com', 'example', 'model', 'AttendanceGpsMapEngine.kt');
  const ktScreen = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'AttendanceGpsMapScreen.kt');
  const ktAtt = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'AttendanceScreen.kt');

  assert.ok(indexHtml.includes('id="meta-theme-color"') && indexHtml.includes('avance_wtg_theme'));
  assert.ok(stylesCss.includes('color-scheme: dark') && stylesCss.includes('--status-ok') && stylesCss.includes('.gps-map-canvas'));
  assert.ok(appJs.includes('attMapOpen') && appJs.includes('renderThemeToggleButtonInner'));
  assert.ok(swJs.includes('avance-wtg-pwa-v71') && swJs.includes('avance-map-tiles-v1'));
  assert.ok(webAtt.includes('open-platinum-gps-map') && webAtt.includes('renderPlatinumGpsMapView'));
  assert.ok(webMap.includes('avance-map-tiles-v1') && webMap.includes('Mapas adicionales'));
  assert.ok(ktEngine.includes('computeRobustNormalCenter') && ktEngine.includes('computeStaticTileViewport'));
  assert.ok(ktScreen.includes('StaticMapTileDiskCache') && ktScreen.includes('gps_main_map_canvas'));
  assert.ok(ktAtt.includes('open_platinum_gps_map_button') && ktAtt.includes('AttendanceGpsMapScreen'));
});

test('ADM-PR-02 PDF Package (firmas, documentos, devolucion, reembolso) embeds 3 signatures, DJ & out-of-cycle badges, and stamps #N safely across all aspect ratios', async () => {
  const { buildRendicionPdfPackage } = await import('./public/js/expense-pdf.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...p) => fs.readFileSync(path.join(process.cwd(), ...p), 'utf8');

  const samplePng =
    'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';
  const report = {
    id: 'demo_rep_3sig',
    workerName: 'Victor Hugo Cayola Mejia',
    workerRut: '12.345.678-9',
    workerRole: 'Administrador Platinum',
    workerEmail: 'victor@core-tec.cl',
    projectName: 'Cururos Polipasto 2026',
    submissionDate: '2026-12-24',
    periodFrom: '2026-12-20',
    periodTo: '2026-12-24',
    advanceAmount: 150000,
    rendicionNumber: 'REN-2026-001',
    includeSignature: true,
    items: [
      { id: 'i1', date: '2026-12-20', docType: 'Boleta', docNumber: 'B-101', vendor: 'Copec', description: 'Combustible', category: 'Combustible', amount: 65000, hasReceipt: true },
      { id: 'i2', date: '2026-12-10', docType: 'Declaración Jurada', docNumber: '', vendor: 'Feria', description: 'Colación sin boleta', category: 'Alimentación', amount: 45000, hasReceipt: false, isSwornDeclaration: true },
    ],
  };

  // 1. Complete PDF Package with _firmas, _documentos, and _devolucion
  const pkg = await buildRendicionPdfPackage({
    report,
    signatureDataUrl: samplePng,
    supervisorSignatureDataUrl: samplePng,
    financeSignatureDataUrl: samplePng,
    authorization: {
      status: 'APROBADA',
      accountingStatus: 'CONFORME_CONTABILIDAD',
      financeStatus: 'APROBADA_FINANZAS',
      approverName: 'Supervisor Demo',
      approverSignatureDataUrl: samplePng,
      financeSignatureDataUrl: samplePng,
      resolvedDateIso: '2026-12-24',
      accountingResolvedDateIso: '2026-12-24',
      financeResolvedDateIso: '2026-12-24',
      rendicionNumber: 'REN-2026-001',
      settlementType: 'DEVOLUCION',
      settlementAmount: 40000,
      returnStatus: 'DEVOLUCION_VALIDADA',
      returnWorkerSignatureDataUrl: samplePng,
      returnReceiptDataUrl: samplePng,
    },
    photos: [
      { itemNumber: 1, fileName: 'b1.png', base64: 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==' },
      { itemNumber: 2, fileName: 'dj2.png', base64: 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==' },
    ],
  });
  assert.equal(pkg.length, 3);
  assert.equal(pkg[0].fileName, 'Rendicion_Victor_Hugo_Cayola_Mejia_2026-12_firmas.pdf');
  assert.equal(pkg[1].fileName, 'Rendicion_Victor_Hugo_Cayola_Mejia_2026-12_documentos.pdf');
  assert.equal(pkg[2].fileName, 'Rendicion_Victor_Hugo_Cayola_Mejia_2026-12_devolucion.pdf');
  const firmasPdf = Buffer.from(pkg[0].bytes).toString('latin1');
  assert.ok(firmasPdf.startsWith('%PDF-1.4'));
  assert.ok(firmasPdf.includes('PLANILLA DE RENDICI'));
  assert.ok(firmasPdf.includes('REN-2026-001'));
  assert.ok(firmasPdf.includes('Fecha en rojo: boleta de mes anterior ingresada por atraso'));

  // 2. Correlative #N corner badge stays inside canvas bounds for portrait, landscape, square, panoramic & tiny aspect ratios
  const cases = [
    { name: 'portrait 9:16', w: 900, h: 1600, n: 1 },
    { name: 'landscape 16:9', w: 1600, h: 900, n: 2 },
    { name: 'landscape demo 760x520', w: 760, h: 520, n: 3 },
    { name: 'square 1:1', w: 1000, h: 1000, n: 12 },
    { name: 'panoramic 20:3', w: 1600, h: 240, n: 7 },
    { name: 'small landscape', w: 320, h: 180, n: 99 },
  ];
  for (const tc of cases) {
    let drawnLabel = '';
    const mockCtx = {
      font: '',
      fillStyle: '',
      strokeStyle: '',
      lineWidth: 1,
      textAlign: '',
      textBaseline: '',
      save() {},
      restore() {},
      beginPath() {},
      moveTo() {},
      lineTo() {},
      quadraticCurveTo() {},
      closePath() {},
      fill() {},
      stroke() {},
      measureText(text) {
        const pxMatch = /(\d+)px/.exec(this.font);
        const px = pxMatch ? Number(pxMatch[1]) : 24;
        return { width: text.length * px * 0.62 };
      },
      fillText(text) {
        drawnLabel = text;
      },
    };
    const res = stampCorrelativeCornerBadgeOnCanvas(mockCtx, tc.w, tc.h, tc.n);
    assert.ok(res, `Badge result missing for ${tc.name}`);
    assert.equal(res.label, `#${tc.n}`);
    assert.equal(drawnLabel, `#${tc.n}`);
    assert.ok(res.left >= 0 && res.left + res.width <= tc.w + 0.5, `Badge overflows width on ${tc.name}: ${JSON.stringify(res)}`);
    assert.ok(res.top >= 0 && res.top + res.height <= tc.h + 0.5, `Badge overflows height on ${tc.name}: ${JSON.stringify(res)}`);
  }

  // 3. Cross-platform PDF & photo wiring checks (PWA + Android)
  const webDemoViews = read('public', 'js', 'views-expense-demo.js');
  const webDemoCore = read('public', 'js', 'expense-demo.js');
  const webExpenses = read('public', 'js', 'views-expenses.js');
  const ktDemoScreen = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseDemoScreen.kt');
  const ktDemoSandbox = read('app', 'src', 'main', 'java', 'com', 'example', 'model', 'ExpenseDemoSandbox.kt');
  const ktPhotoHelper = read('app', 'src', 'main', 'java', 'com', 'example', 'export', 'ExpensePhotoHelper.kt');
  const ktPdfExporter = read('app', 'src', 'main', 'java', 'com', 'example', 'export', 'ExpensePdfExporter.kt');

  assert.ok(webDemoViews.includes('financeSignatureDataUrl') && webDemoViews.includes('buildRendicionPdfPackage'));
  assert.ok(webDemoCore.includes('stampCorrelativeCornerBadgeOnCanvas'));
  assert.ok(webExpenses.includes('stampCorrelativeCornerBadgeOnCanvas') && webExpenses.includes('classifyExpenseItemMonth'));
  assert.ok(ktDemoScreen.includes('accountingSignaturePngBytes') && ktDemoScreen.includes('writeRendicionPdfPackage'));
  assert.ok(ktDemoSandbox.includes('ExpensePhotoHelper.stampCorrelativeCornerBadge'));
  assert.ok(ktPhotoHelper.includes('MAX_LONG_EDGE_PX'));
  assert.ok(ktPdfExporter.includes('writeRendicionPdfPackage') && ktPdfExporter.includes('writeAnticipoFirmasPdfToCache'));
});

test('ADM-PR-02 Section 5 hierarchy, Section 12 advance block, annual REN-AAAA-NNN & DEMO-REN-AAAA-NNN rollover, and 100% PDF rules', async () => {
  const {
    formatRendicionNumber,
    formatDemoRendicionNumber,
    resolveRendicionYearFromIso,
    buildExpenseReportEmailSubject,
    buildExpenseReportEmailBody,
    checkAdvanceEligibility,
    resolveExpenseSuperiorCandidates,
    isExpenseItemOutOfCycle,
  } = await import('./public/js/models.js');
  const { buildRendicionPdfFileName, buildAnticipoFirmasPdfBlob } = await import('./public/js/expense-pdf.js');
  const {
    createEmptyDemoState,
    createDemoAdvance,
    supervisorApproveDemoAdvance,
    markDemoAdvanceSentToFinance,
    financeApproveDemoAdvance,
    markDemoAdvanceSentToAccounting,
    accountingApproveAndCreditDemoAdvance,
    buildDefaultDemoExpenseItems,
    upsertDemoReport,
    submitDemoReportForApproval,
    supervisorApproveDemoReport,
    markDemoReportSentToAccounting,
    accountingApproveDemoReport,
    rewindDemoReportStep,
    startNewDemoReportKeepingWallet,
  } = await import('./public/js/expense-demo.js');
  const fs = await import('node:fs');
  const path = await import('node:path');
  const read = (...p) => fs.readFileSync(path.join(process.cwd(), ...p), 'utf8');

  // 1. Correlative formatting & year rollover + out-of-cycle helper
  assert.equal(formatRendicionNumber(2026, 1), 'REN-2026-001');
  assert.equal(formatRendicionNumber(2026, 2), 'REN-2026-002');
  assert.equal(formatRendicionNumber(2027, 1), 'REN-2027-001');
  assert.equal(formatDemoRendicionNumber(2026, 1), 'DEMO-REN-2026-001');
  assert.equal(formatDemoRendicionNumber(2027, 1), 'DEMO-REN-2027-001');
  assert.equal(resolveRendicionYearFromIso('2027-01-05'), 2027);
  assert.equal(isExpenseItemOutOfCycle('2026-11-30', '2026-12-01', '2026-12-31'), true);
  assert.equal(isExpenseItemOutOfCycle('2026-12-15', '2026-12-01', '2026-12-31'), false);

  // 2. Section 5 hierarchy: Worker -> Supervisor; Supervisor -> Non-Corp Ops; Ops/Finanzas -> ownerHeadEmail; ownerHeadEmail -> financeHeadEmail
  const expenseSettings = {
    financeHeadEmail: 'eyubith.solano@core-tec.cl',
    accountingHeadEmail: 'jocelyn.nunez@core-tec.cl',
    ownerHeadEmail: 'dueno@core-tec.cl',
  };
  const projects = [{
    id: 'p1',
    name: 'Cururos',
    ownerEmail: 'ops@core-tec.cl',
    adminEmails: ['ops@core-tec.cl', 'corp@core-tec.cl'],
    adminTiers: { 'ops@core-tec.cl': 'PLATINUM', 'corp@core-tec.cl': 'CORPORATE' },
    supervisorEmails: ['sup@core-tec.cl'],
    editorEmails: ['tec@core-tec.cl'],
    memberEmails: ['ops@core-tec.cl', 'corp@core-tec.cl', 'sup@core-tec.cl', 'tec@core-tec.cl', 'dueno@core-tec.cl', 'eyubith.solano@core-tec.cl'],
  }];
  const profiles = [
    { email: 'ops@core-tec.cl', displayName: 'Encargado Ops', role: 'ADMIN', adminTier: 'PLATINUM' },
    { email: 'corp@core-tec.cl', displayName: 'Admin Corp', role: 'ADMIN', adminTier: 'CORPORATE' },
    { email: 'sup@core-tec.cl', displayName: 'Supervisor Faena', role: 'SUPERVISOR' },
    { email: 'dueno@core-tec.cl', displayName: 'Jefe Dueño', role: 'OWNER' },
    { email: 'eyubith.solano@core-tec.cl', displayName: 'Eyubith Finanzas', role: 'ADMIN' },
  ];
  const supCands = resolveExpenseSuperiorCandidates({
    currentUserEmail: 'sup@core-tec.cl',
    effectiveRole: 'SUPERVISOR',
    allProjects: projects,
    workerProfiles: profiles,
    expenseSettings,
  });
  assert.ok(supCands.candidates.some((c) => c.email === 'ops@core-tec.cl'));
  assert.equal(supCands.candidates.some((c) => c.email === 'corp@core-tec.cl'), false);
  const finCands = resolveExpenseSuperiorCandidates({
    currentUserEmail: 'eyubith.solano@core-tec.cl',
    effectiveRole: 'ADMIN',
    allProjects: projects,
    workerProfiles: profiles,
    expenseSettings,
  });
  assert.equal(finCands.candidates[0].email, 'dueno@core-tec.cl');
  const ownerCands = resolveExpenseSuperiorCandidates({
    currentUserEmail: 'dueno@core-tec.cl',
    effectiveRole: 'OWNER',
    allProjects: projects,
    workerProfiles: profiles,
    expenseSettings,
  });
  assert.equal(ownerCands.candidates[0].email, 'eyubith.solano@core-tec.cl');

  // 3. Section 12 advance block: > 2 unsettled OR pending DEVOLUCION
  const blockedPendingReturn = checkAdvanceEligibility({
    userEmail: 'tec@core-tec.cl',
    advances: [],
    authorizations: [{ id: 'a1', requesterEmail: 'tec@core-tec.cl', settlementType: 'DEVOLUCION', returnStatus: 'PENDIENTE_TRABAJADOR' }],
  });
  assert.equal(blockedPendingReturn.allowed, false);
  assert.equal(blockedPendingReturn.pendingReturnCount, 1);

  const blockedOver2 = checkAdvanceEligibility({
    userEmail: 'tec@core-tec.cl',
    advances: [
      { id: 'adv1', requesterEmail: 'tec@core-tec.cl', status: 'PENDIENTE_SUPERVISOR', amount: 50000 },
      { id: 'adv2', requesterEmail: 'tec@core-tec.cl', status: 'ENVIADA_A_FINANZAS', amount: 50000 },
      { id: 'adv3', requesterEmail: 'tec@core-tec.cl', status: 'CONTABILIZADA_APROBADA', amount: 100000 },
    ],
    walletBalance: 100000,
    authorizations: [],
  });
  assert.equal(blockedOver2.allowed, false);
  assert.equal(blockedOver2.unsettledAdvanceCount, 3);

  // 4. Demo Mode assigns DEMO-REN-YYYY-NNN at Worker submission, rolls over on year change, and reverts cleanly on rewind to BORRADOR
  let d = createEmptyDemoState({
    userEmail: 'platinum@core-tec.cl',
    userName: 'Victor Platinum',
    defaultProjectName: 'Cururos',
  });
  d = createDemoAdvance(d, { amount: 200000, reason: 'Anticipo demo', projectName: 'Cururos' });
  d = supervisorApproveDemoAdvance(d, {});
  d = markDemoAdvanceSentToFinance(d, 'SKIP-EMAIL');
  d = financeApproveDemoAdvance(d, {});
  assert.equal(d.advance.walletCredited, true);
  assert.equal(d.advance.financeSignatureDataUrl, '');
  d = markDemoAdvanceSentToAccounting(d, 'SKIP-EMAIL');
  d = accountingApproveAndCreditDemoAdvance(d);
  assert.ok(d.advance.accountingSignatureDataUrl.startsWith('data:image/'));

  const runDemoReportThroughAccounting = (stateIn, dateIso) => {
    let s = upsertDemoReport(stateIn, {
      items: buildDefaultDemoExpenseItems(dateIso),
      submissionDate: dateIso,
      periodFrom: dateIso,
      periodTo: dateIso,
      photos: [
        { id: 'p1', itemNumber: 1, fileName: '1.jpg', sizeBytes: 500, dataUrl: 'data:image/jpeg;base64,AA==' },
        { id: 'p2', itemNumber: 2, fileName: '2.jpg', sizeBytes: 500, dataUrl: 'data:image/jpeg;base64,AA==' },
      ],
    });
    s = submitDemoReportForApproval(s);
    assert.match(s.report.rendicionNumber, /^DEMO-REN-\d{4}-\d{3}$/);
    const assignedAtSubmit = s.report.rendicionNumber;
    s = supervisorApproveDemoReport(s, {});
    assert.equal(s.report.rendicionNumber, assignedAtSubmit);
    s = markDemoReportSentToAccounting(s, 'SKIP-EMAIL');
    assert.equal(s.report.rendicionNumber, assignedAtSubmit);
    return accountingApproveDemoReport(s, { resolvedDateIso: dateIso });
  };

  d = runDemoReportThroughAccounting(d, '2026-12-24');
  assert.equal(d.report.rendicionNumber, 'DEMO-REN-2026-001');
  assert.equal(d.demoRendicionSeqByYear['2026'], 1);

  const rewoundFromAcc = rewindDemoReportStep(d);
  assert.equal(rewoundFromAcc.report.rendicionNumber, 'DEMO-REN-2026-001');
  assert.equal(rewoundFromAcc.report.accountingSignatureDataUrl, '');
  const rewoundToDraft2 = rewindDemoReportStep(rewindDemoReportStep(rewindDemoReportStep(rewoundFromAcc)));
  assert.equal(rewoundToDraft2.report.rendicionNumber, '');
  assert.equal(rewoundToDraft2.demoRendicionSeqByYear['2026'], 0);
  const resubmitted = accountingApproveDemoReport(
    markDemoReportSentToAccounting(
      supervisorApproveDemoReport(submitDemoReportForApproval(rewoundToDraft2), {}),
      'SKIP-EMAIL'
    ),
    { resolvedDateIso: '2026-12-24' }
  );
  assert.equal(resubmitted.report.rendicionNumber, 'DEMO-REN-2026-001');

  let d2 = startNewDemoReportKeepingWallet(d);
  d2 = runDemoReportThroughAccounting(d2, '2026-12-30');
  assert.equal(d2.report.rendicionNumber, 'DEMO-REN-2026-002');
  assert.equal(d2.demoRendicionSeqByYear['2026'], 2);

  let d3 = startNewDemoReportKeepingWallet(d2);
  d3 = runDemoReportThroughAccounting(d3, '2027-01-03');
  assert.equal(d3.report.rendicionNumber, 'DEMO-REN-2027-001');
  assert.equal(d3.demoRendicionSeqByYear['2027'], 1);

  // Full-month classification: blocks future months, highlights prior-month delayed receipts
  const {
    EXPENSE_MONTH_CLASSIFICATION,
    classifyExpenseItemMonth,
    normalizeExpenseMonthPeriod,
  } = await import('./public/js/models.js');
  const novBounds = normalizeExpenseMonthPeriod('2026-11');
  assert.equal(novBounds.periodFrom, '2026-11-01');
  assert.equal(novBounds.periodTo, '2026-11-30');
  assert.equal(classifyExpenseItemMonth('2026-11-15', novBounds.periodFrom, novBounds.periodTo), EXPENSE_MONTH_CLASSIFICATION.IN_MONTH);
  assert.equal(classifyExpenseItemMonth('2026-10-20', novBounds.periodFrom, novBounds.periodTo), EXPENSE_MONTH_CLASSIFICATION.PRIOR_MONTH_DELAYED);
  assert.equal(classifyExpenseItemMonth('2026-12-01', novBounds.periodFrom, novBounds.periodTo), EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED);

  // 5. Email subject/body & filenames reflect ADM-FO-04 v02 PDF & ADM-FO-06 v02 PDF
  const repV02 = {
    id: 'rep_v02',
    workerName: 'Ana Muñoz',
    workerRut: '15.222.333-4',
    workerRole: 'Técnico Eólico',
    projectName: 'Parque Cururos',
    submissionDate: '2026-12-24',
    periodFrom: '2026-12-01',
    periodTo: '2026-12-31',
    advanceAmount: 100000,
    rendicionNumber: 'REN-2026-001',
    includeSignature: true,
    items: [
      { id: 'i1', date: '2026-12-10', docType: 'Boleta', docNumber: '987654', vendor: 'Copec', category: 'Combustible', description: 'Traslado faena', amount: 45000, hasReceipt: true },
    ],
  };
  assert.equal(buildRendicionPdfFileName(repV02, 'firmas'), 'Rendicion_Ana_Munoz_2026-12_firmas.pdf');
  assert.ok(buildExpenseReportEmailSubject(repV02).includes('Ana Muñoz'));
  assert.ok(buildExpenseReportEmailSubject(repV02).includes('$45,000'));
  assert.ok(buildExpenseReportEmailBody(repV02).includes('REN-2026-001'));

  const sampleJpeg = 'data:image/jpeg;base64,/9j/wAARCAABAQMBABEAAhEAAxEA/9k=';
  const advPdfObj = await buildAnticipoFirmasPdfBlob({
    advance: {
      id: 'adv_v02_01',
      requesterName: 'Ana Muñoz',
      requesterRut: '15.222.333-4',
      requesterRole: 'Técnico Eólico',
      projectName: 'Parque Cururos',
      amount: 150000,
      reason: 'Combustible y peajes',
      requestedDateIso: '2026-12-24',
      status: 'CONTABILIZADA_APROBADA',
      requesterSignatureDataUrl: sampleJpeg,
      approverSignatureDataUrl: sampleJpeg,
      accountingSignatureDataUrl: sampleJpeg,
      transferReceiptDataUrl: sampleJpeg,
    },
  });
  const advPdfStr = Buffer.from(advPdfObj.bytes).toString('latin1');
  assert.ok(advPdfStr.includes('SOLICITUD DE ANTICIPO'));
  assert.ok(advPdfStr.includes('ADM-FO-06'));
  assert.ok(advPdfStr.includes('COMPROBANTE DE DEP'));

  // 6. Cross-platform contracts (PWA + Android + Firestore Rules + SW + API)
  const webRepo = read('public', 'js', 'repository.js');
  const webAdv = read('public', 'js', 'views-expense-advances.js');
  const swJs = read('public', 'sw.js');
  const apiSend = read('api', 'send-rendicion.js');
  const rulesSrc = read('firestore.rules');
  const ktRepo = read('app', 'src', 'main', 'java', 'com', 'example', 'data', 'TurbineWorkRepository.kt');
  const ktTrays = read('app', 'src', 'main', 'java', 'com', 'example', 'ui', 'ExpenseAdvanceTrays.kt');
  const ktLogo = read('app', 'src', 'main', 'java', 'com', 'example', 'export', 'CoreTecLogoAsset.kt');

  assert.ok(webRepo.includes('finalizeExpenseAuthorizationAsAccounting') && webRepo.includes('expenseCounters'));
  assert.ok(webRepo.includes('resolveExpenseAuthorizationAsFinance') && webRepo.includes('archiveAndCloseExpenseAuthorization'));
  assert.ok(webAdv.includes('openAccountingRendicionReviewModal') && webAdv.includes('openFinanceRendicionReviewModal'));
  assert.ok(swJs.includes('/js/coretec-logo-png.js') && swJs.includes('avance-wtg-pwa-v71') && swJs.includes('/js/expense-pdf.js'));
  assert.ok(apiSend.includes('rendicionNumber') && apiSend.includes('resolveStageTheme') && apiSend.includes('#15803D') && apiSend.includes('#D97706'));
  assert.ok(rulesSrc.includes('match /expenseCounters/{counterId}') && rulesSrc.includes('ownerHeadEmail'));
  assert.ok(ktRepo.includes('finalizeExpenseAuthorizationAsAccounting') && ktRepo.includes('resolveExpenseAuthorizationAsFinance'));
  assert.ok(ktTrays.includes('AccountingTrayRendicionCard') && ktTrays.includes('FinanceRendicionReviewDialog'));
  assert.ok(ktLogo.includes('LOGO_PNG_BYTES'));

  const webOutbox = read('public', 'js', 'outbox-dispatch.js');
  const ktOutbox = read('app', 'src', 'main', 'java', 'com', 'example', 'data', 'ExpenseDispatchOutbox.kt');
  const ktPdf = read('app', 'src', 'main', 'java', 'com', 'example', 'export', 'ExpensePdfExporter.kt');
  assert.ok(webOutbox.includes('buildInlineDescriptors') && webOutbox.includes('3_000_000'));
  assert.ok(ktOutbox.includes('canInlineFallbackOnStorage404') && ktOutbox.includes('INLINE_STORAGE_404_FALLBACK_MAX_BYTES'));
  assert.ok(ktPdf.includes('scaleBitmapToMaxDim'));
});


