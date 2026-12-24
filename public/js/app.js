import {
  auth,
  getRedirectResult,
  isIosSafari,
  isIosStandalone,
  onAuthStateChanged,
  signInWithGoogle,
  signOut,
  uploadDispatchBlobToStorage,
} from './firebase-config.js';
import {
  ADMIN_TIERS,
  APPROVAL_RESOLUTION_STATUS,
  ROLE_PREVIEW_OPTIONS,
  STANDALONE_BODEGA_PROJECT_ID,
  STANDALONE_OFICINA_PROJECT_ID,
  adminTierForEmail,
  approvalNotificationKey,
  canAccessExpenseModuleForUser,
  computeEffectiveCapabilities,
  countPendingExpenseTabBadges,
  countPendingSyncWrites,
  createStandaloneAttendanceProject,
  currentTodayDateKey,
  defaultAttendanceMarkingSettings,
  defaultOvertimePolicy,
  defaultReminderConfig,
  effectiveIsApproverAdmin,
  evaluateAttendanceRemindersForDay,
  getPendingApprovalQueue,
  isAccountingHeadUser,
  isAdvanceRejectedStatus,
  isExpenseSectionVisibleForUser,
  isFinanceHeadUser,
  isOwnerHeadUser,
  isProjectAdmin,
  isProjectAttendanceExempt,
  isStandaloneAttendanceProjectId,
  normalizeAttendanceMarkingSettings,
  normalizeEmail,
  normalizeExpenseWallet,
  normalizeReminderConfig,
  normalizeWorkspaceExpenseSettings,
  pendingApprovalQueueKeySet,
  recordBelongsToUser,
  removePendingApprovalAction,
  resolveAttendanceDayReminderMarkStatus,
  resolveInventoryAccessProfile,
  scheduledWindowForPolicyDate,
} from './models.js';
import {
  approveAttendanceRequest,
  ensureZeroExpenseWalletInitialized,
  isDeviceOnline,
  isTransientOfflineError,
  observeAttendanceBitacoras,
  observeBackups,
  observeConsumableTemplates,
  observeExpenseAdvancesForActor,
  observeExpenseAuthorizations,
  observeExpenseWallet,
  observeExpenseWalletTransactions,
  observeInventoryBackups,
  observeInventoryBrands,
  observeInventoryItems,
  observeInventoryMovements,
  observeInventoryRequests,
  observeProjectSubcollection,
  observeProjects,
  observeStandaloneApprovalRequests,
  observeStandaloneAttendance,
  observeTaskVoiceNotes,
  observeUserEmailDispatches,
  observeUserExpenseProfile,
  observeUserExpenseReports,
  observeWorkerProfiles,
  observeWorkspaceAdmins,
  observeWorkspaceAppRelease,
  observeWorkspaceAttendanceSettings,
  observeWorkspaceCodeCatalog,
  observeWorkspaceExpenseSettings,
  observeWorkspaceSchedules,
  rejectAttendanceRequest,
  restoreBackupBundle,
  syncAdminFichasAccess,
  syncCurrentUserGooglePhotoInWorkerProfile,
  syncCurrentUserProfileInProjects,
} from './repository.js';
import {
  idbGetAllOutboxItems,
  procesarColaPendiente,
} from './outbox-dispatch.js';
import {
  parsePortableBackupJson,
  summarizeBackupBundle,
} from './backup.js';
import { esc, openModal, showToast } from './ui-helpers.js';
import { bindAttendanceEvents, renderAttendanceTab } from './views-attendance.js';
import { bindExpenseReportsEvents, renderExpenseReportsView } from './views-expenses.js';
import { bindInventoryEvents, renderInventoryView } from './views-inventory.js';
import { bindProfilesEvents, renderProfilesTab } from './views-profiles.js';
import { bindProjectEvents, renderProjectsTab } from './views-projects.js';

const ACK_KEY = 'avance_wtg_ack_approvals';
const NOTIFIED_KEY = 'avance_wtg_notified_approvals';
const ADVANCE_REJECT_NOTIFIED_KEY = 'avance_wtg_notified_adv_rejects';
const THEME_KEY = 'avance_wtg_theme';
const REMINDER_CFG_KEY = 'avance_wtg_reminder_config';
const REMINDER_FIRED_KEY = 'avance_wtg_reminder_fired';
const INVENTORY_CART_KEY = 'avance_wtg_inventory_cart';
const ATTENDANCE_SETTINGS_KEY = 'avance_wtg_att_settings';

function readStoredAttendanceSettings() {
  try {
    const raw = JSON.parse(localStorage.getItem(ATTENDANCE_SETTINGS_KEY) || 'null');
    return normalizeAttendanceMarkingSettings(raw || defaultAttendanceMarkingSettings());
  } catch {
    return defaultAttendanceMarkingSettings();
  }
}

function writeStoredAttendanceSettings(settings) {
  try {
    localStorage.setItem(ATTENDANCE_SETTINGS_KEY, JSON.stringify(normalizeAttendanceMarkingSettings(settings)));
  } catch {}
}

let lastKnownTodayDateKey = currentTodayDateKey();

function readStoredCart() {
  try {
    const parsed = JSON.parse(localStorage.getItem(INVENTORY_CART_KEY) || '[]');
    return Array.isArray(parsed) ? parsed : [];
  } catch {
    return [];
  }
}

function writeStoredCart(cart) {
  try {
    localStorage.setItem(INVENTORY_CART_KEY, JSON.stringify((Array.isArray(cart) ? cart : []).slice(0, 50)));
  } catch {}
}

function readStoredList(key) {
  try {
    return JSON.parse(localStorage.getItem(key) || '[]');
  } catch {
    return [];
  }
}

function writeStoredList(key, list) {
  try {
    localStorage.setItem(key, JSON.stringify(list.slice(-250)));
  } catch {}
}

function readStoredReminderConfig() {
  try {
    const raw = JSON.parse(localStorage.getItem(REMINDER_CFG_KEY) || 'null');
    return normalizeReminderConfig(raw || defaultReminderConfig());
  } catch {
    return defaultReminderConfig();
  }
}

function writeStoredReminderConfig(cfg) {
  try {
    localStorage.setItem(REMINDER_CFG_KEY, JSON.stringify(normalizeReminderConfig(cfg)));
  } catch {}
}

function readFiredReminderKeys(dateKey) {
  try {
    const parsed = JSON.parse(localStorage.getItem(REMINDER_FIRED_KEY) || 'null');
    if (parsed && parsed.dateKey === dateKey && Array.isArray(parsed.keys)) {
      return parsed.keys;
    }
    return [];
  } catch {
    return [];
  }
}

function writeFiredReminderKeys(dateKey, keys) {
  try {
    localStorage.setItem(REMINDER_FIRED_KEY, JSON.stringify({ dateKey, keys: keys.slice(-80) }));
  } catch {}
}

const state = {
  authReady: false,
  user: null,
  userUid: '',
  userEmail: '',
  userDisplayName: '',
  userPhotoUrl: '',
  themeMode: localStorage.getItem(THEME_KEY) || 'light',
  activeTab: 'attendance',
  selectedProjectId: null,
  projectTypeFilter: 'ALL',
  projectTaskSearch: '',
  projectTaskFilter: 'ALL',
  projectHideCertified: false,
  projectSortSecondDateDesc: false,
  selectedAttendanceProjectId: null,
  attWorkType: 'PROYECTO',
  attCustomActivityId: '',
  attModality: 'NORMAL',
  attHoliday: false,
  attSelectedMonth: currentTodayDateKey().slice(0, 7),
  attGeneralMonthKey: currentTodayDateKey().slice(0, 7),
  attGeneralSelectedDateKey: currentTodayDateKey(),
  attAdvancedMode: false,
  attAdvancedDateKey: currentTodayDateKey(),
  attAdvancedSelectedEmail: '',
  attAdvancedInspectedSegmentId: '',
  attAdvancedProjectId: '',
  attAdvancedWtg: '',
  attAdvancedOt: '',
  attendanceBitacoras: [],
  attMapOpen: false,
  attMapPlaceKey: '',
  attMapPeriodMode: 'WEEK',
  attMapAnchorDate: currentTodayDateKey(),
  attMapLayerMode: 'SATELLITE',
  attMapPointFilter: 'ALL',
  attMapRadiusKm: null,
  attMapSelectedUserKey: '',
  attMapSelectedPointId: '',
  attMapShowLines: true,
  attMapNoGpsExpanded: false,
  inboxHistoryFilter: 'ALL',
  attSelectedMembers: [],
  attExtraMembersByProject: {},
  activePreviewId: null,
  isOnline: typeof navigator === 'undefined' ? true : navigator.onLine !== false,
  projectsLoaded: false,
  workerProfilesLoaded: false,
  projects: [],
  tasksByProject: {},
  attendanceByProject: {},
  crewsByProject: {},
  approvalsByProject: {},
  consumableListsByProject: {},
  projectInventoryByProject: {},
  workspaceSchedules: {},
  workspaceCodeCatalog: null,
  workspaceAttendanceSettings: readStoredAttendanceSettings(),
  workspaceAdmins: {
    approverEmails: [],
    platinumEmails: [],
    bodegueroEmails: [],
    disabledAttendanceApproverEmails: [],
  },
  appRelease: null,
  workspaceExpenseSettings: normalizeWorkspaceExpenseSettings(null),
  userExpenseProfile: {
    userId: '',
    workerName: '',
    workerRut: '',
    workerRole: '',
    signatureDataUrl: '',
    updatedAtMillis: 0,
  },
  expenseReports: [],
  expenseAuthorizations: [],
  expenseWallet: normalizeExpenseWallet(null),
  expenseWalletTransactions: [],
  expenseAdvances: [],
  outboxDispatches: [],
  serverEmailDispatches: [],
  expenseSubTab: 'wallet',
  expenseReceiptPhotosByReport: {},
  expenseDraftPhotoSessionId: '',
  showExpenseReportsView: false,
  editingExpenseReport: null,
  notifiedAdvanceRejectionKeys: readStoredList(ADVANCE_REJECT_NOTIFIED_KEY),
  inventoryItems: [],
  inventoryMovements: [],
  inventoryRequests: [],
  inventoryBrands: [],
  inventoryBackups: [],
  consumableTemplates: [],
  inventoryGroupSimilar: true,
  expandedInventoryGroupKeys: [],
  inventoryCart: readStoredCart(),
  voiceNotesByTask: {},
  showInventoryView: false,
  dualInventoryMode: null,
  showConsumableListsView: false,
  selectedConsumableListId: '',
  selectedInventoryCategory: null,
  inventorySearch: '',
  warehouseSubTab: 'stock',
  projectInvSubTab: 'project',
  warehouseStockFilter: 'ALL',
  warehouseMovementFilter: 'ALL',
  warehouseSelectedProjectId: null,
  workerProfiles: [],
  backups: [],
  acknowledgedApprovalKeys: readStoredList(ACK_KEY),
  notifiedApprovalKeys: readStoredList(NOTIFIED_KEY),
  backupsExpanded: false,
  appReleaseExpanded: false,
  fichasExpanded: false,
  settingsCodesExpanded: false,
  reminderSettingsExpanded: false,
  reminderConfig: readStoredReminderConfig(),
  selfLaborFichaExpanded: false,
  inboxExpanded: false,
  attApprovalsExpanded: true,
  approvalRefreshSeq: 0,
  expandedCleaningTaskIds: [],
  capabilities: computeEffectiveCapabilities([], [], '', '', null, {
    projectsLoaded: false,
    workerProfilesLoaded: false,
  }),
  waitingSw: null,
  errorMsg: '',
};

let projectSubUnsubs = new Map();
let projectApprovalUnsubs = new Map();
let projectInvUnsubs = new Map();
let projectConsumableUnsubs = new Map();
let taskVoiceNoteUnsubs = new Map();
let unsubProjects = () => {};
let unsubWorkers = () => {};
let unsubBackups = () => {};
let unsubSchedules = () => {};
let unsubCodes = () => {};
let unsubAttendanceSettings = () => {};
let unsubWorkspaceAdmins = () => {};
let unsubAppRelease = () => {};
let unsubExpenseSettings = () => {};
let unsubUserExpenseProfile = () => {};
let unsubUserExpenseReports = () => {};
let unsubExpenseAuthorizations = () => {};
let unsubExpenseWallet = () => {};
let unsubExpenseWalletTransactions = () => {};
let unsubExpenseAdvances = () => {};
let unsubEmailDispatches = () => {};
let unsubInventory = () => {};
let unsubInventoryMovements = () => {};
let unsubInventoryRequests = () => {};
let unsubInventoryBrands = () => {};
let unsubInventoryBackups = () => {};
let unsubConsumableTemplates = () => {};
let unsubStandaloneAtt = () => {};
let unsubStandaloneApp = () => {};
let unsubAttendanceBitacoras = () => {};
let lastBitacoraSubKey = null;
let lastExpenseAdvanceSubKey = null;
let lastStandaloneAdminFlag = null;
let lastProjectApprovalSubKey = null;
let lastWarehouseRequestFlag = null;
let lastWarehouseBackupFlag = null;
let lastProjectInvUnfilteredFlag = null;
let lastConsumableUnfilteredFlag = null;
let flushingOfflineApprovalQueue = false;

function resolveEffectiveDarkTheme(mode = state.themeMode) {
  if (mode === 'dark') return true;
  if (mode === 'light') return false;
  return typeof window !== 'undefined' && !!window.matchMedia?.('(prefers-color-scheme: dark)')?.matches;
}

function applyTheme() {
  const isDark = resolveEffectiveDarkTheme();
  document.documentElement.setAttribute('data-theme', isDark ? 'dark' : 'light');
  document.documentElement.style.colorScheme = isDark ? 'dark' : 'light';
  const meta = document.getElementById('meta-theme-color') || document.querySelector('meta[name="theme-color"]');
  if (meta) meta.setAttribute('content', isDark ? '#090F0C' : '#EEF3F0');
}

function renderThemeToggleButtonInner(mode = state.themeMode) {
  if (mode === 'system') {
    return `<svg class="shell-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect x="3" y="4" width="18" height="12" rx="2"/><path d="M8 20h8"/><path d="M12 16v4"/></svg>`;
  }
  if (resolveEffectiveDarkTheme(mode)) {
    return `<svg class="shell-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="4"/><path d="M12 2v2"/><path d="M12 20v2"/><path d="m4.93 4.93 1.41 1.41"/><path d="m17.66 17.66 1.41 1.41"/><path d="M2 12h2"/><path d="M20 12h2"/><path d="m6.34 17.66-1.41 1.41"/><path d="m19.07 4.93-1.41 1.41"/></svg>`;
  }
  return `<svg class="shell-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M12 3a6 6 0 0 0 9 9 9 9 0 1 1-9-9Z"/></svg>`;
}

function recomputeCapabilities() {
  state.capabilities = computeEffectiveCapabilities(
    state.projects,
    state.workerProfiles,
    state.userEmail,
    state.userUid,
    state.activePreviewId,
    {
      projectsLoaded: state.projectsLoaded,
      workerProfilesLoaded: state.workerProfilesLoaded,
      backups: state.backups,
      hasProjectLoadError: !!state.errorMsg,
      workspaceAdmins: state.workspaceAdmins,
    }
  );
  if (!state.capabilities.canSeeProjectsTab && state.activeTab === 'projects') {
    state.activeTab = 'attendance';
  }
  if (!state.capabilities.hasBodegaNavTab && state.activeTab === 'inventory') {
    state.activeTab = 'attendance';
  }
  if (
    !canAccessExpenseModuleForUser(state.workspaceExpenseSettings, state.userEmail) &&
    state.activeTab === 'expenses'
  ) {
    state.activeTab = 'attendance';
    state.showExpenseReportsView = false;
  }
  if (!state.capabilities.isPlatinumEffective && state.attAdvancedMode) {
    state.attAdvancedMode = false;
  }
  refreshBitacoraSubscriptions();
  refreshExpenseAdvanceSubscriptions();
}

function setState(patch) {
  Object.assign(state, patch);
  if (patch && Object.prototype.hasOwnProperty.call(patch, 'inventoryCart')) {
    writeStoredCart(state.inventoryCart);
  }
  if (patch && Object.prototype.hasOwnProperty.call(patch, 'selectedProjectId')) {
    syncTaskVoiceNoteListeners();
  }
  recomputeCapabilities();
  render();
}

function ackApprovalKey(key) {
  if (!key || state.acknowledgedApprovalKeys.includes(key)) return;
  const next = [...state.acknowledgedApprovalKeys, key].slice(-250);
  writeStoredList(ACK_KEY, next);
  setState({ acknowledgedApprovalKeys: next });
}

function ackAllConfirmations(keys) {
  const merged = [...new Set([...state.acknowledgedApprovalKeys, ...keys])].slice(-250);
  writeStoredList(ACK_KEY, merged);
  setState({ acknowledgedApprovalKeys: merged });
}

function dispatchShiftReminderNotifications() {
  if (!state.userEmail || typeof Notification === 'undefined' || Notification.permission !== 'granted') return;
  const caps = state.capabilities;
  if (!caps?.hasWorkspaceAccess || caps?.isWorkspaceLoading) return;

  const cfg = normalizeReminderConfig(state.reminderConfig);
  const mutedSet = new Set(cfg.mutedProjectIds || []);
  const activeProjects = (state.projects || []).filter((p) => !p.deleted);
  const eligibleProjects = activeProjects.filter(
    (p) => !mutedSet.has(p.id) && !isProjectAttendanceExempt(p, state.userEmail)
  );
  const now = new Date();
  const todayKey = currentTodayDateKey(now);
  const nowMinute = now.getHours() * 60 + now.getMinutes();

  const preferredEligible = eligibleProjects.find((p) => p.id === state.selectedAttendanceProjectId) || eligibleProjects[0];
  const targetProjId = caps.isCorporateSolo
    ? STANDALONE_OFICINA_PROJECT_ID
    : caps.isBodegueroSolo
    ? STANDALONE_BODEGA_PROJECT_ID
    : preferredEligible?.id || '';

  const projectLabel =
    targetProjId === STANDALONE_OFICINA_PROJECT_ID
      ? 'Oficina'
      : targetProjId === STANDALONE_BODEGA_PROJECT_ID
      ? 'Bodega'
      : activeProjects.find((p) => p.id === targetProjId)?.name || 'Parque';

  const allAtt = Object.values(state.attendanceByProject || {}).flat();
  const allApps = Object.values(state.approvalsByProject || {}).flat();
  const markStatus = resolveAttendanceDayReminderMarkStatus({
    dateKey: todayKey,
    userUid: state.userUid,
    userEmail: state.userEmail,
    allRecords: allAtt,
    allApprovalRequests: allApps,
    workerProfiles: state.workerProfiles || [],
  });
  const hasEntry = markStatus.hasEntryMarked;
  const hasExit = markStatus.hasExitMarked;

  const effectivePolicyId =
    caps.isCorporateSolo || markStatus.isOfficeToday
      ? STANDALONE_OFICINA_PROJECT_ID
      : caps.isBodegueroSolo || markStatus.isWarehouseToday
      ? STANDALONE_BODEGA_PROJECT_ID
      : markStatus.matchedRecordProjectId ||
        markStatus.matchedPendingProjectId ||
        targetProjId;

  const matchedProj = activeProjects.find((p) => p.id === effectivePolicyId);
  const isSuppressed = !effectivePolicyId
    || mutedSet.has(effectivePolicyId)
    || (!!matchedProj && isProjectAttendanceExempt(matchedProj, state.userEmail))
    || (!isStandaloneAttendanceProjectId(effectivePolicyId) && eligibleProjects.length === 0);
  if (isSuppressed) return;

  const policy =
    matchedProj?.overtimePolicy ||
    state.workspaceSchedules?.[effectivePolicyId] ||
    defaultOvertimePolicy();
  const window = scheduledWindowForPolicyDate(policy, todayKey);
  const firedKeys = readFiredReminderKeys(todayKey);

  const evalRes = evaluateAttendanceRemindersForDay({
    dateKey: todayKey,
    nowMinuteOfDay: nowMinute,
    scheduledWindow: window,
    hasEntryMarked: hasEntry,
    hasExitMarked: hasExit,
    config: cfg,
    firedOccurrenceKeys: firedKeys,
    projectLabel,
  });

  if (evalRes.dueNotifications.length === 0) return;
  const nextFired = [...firedKeys];
  for (const due of evalRes.dueNotifications) {
    nextFired.push(due.occurrenceKey);
    try {
      new Notification(due.title, { body: due.body, icon: '/icons/icon-192.png' });
    } catch {}
  }
  writeFiredReminderKeys(todayKey, nextFired);
}

function dispatchWebNotifications() {
  if (!state.userEmail || typeof Notification === 'undefined' || Notification.permission !== 'granted') return;
  dispatchShiftReminderNotifications();
  const allApprovals = Object.values(state.approvalsByProject).flat();
  const newlyResolved = allApprovals.filter((r) => {
    if (normalizeEmail(r.requesterEmail) !== state.userEmail || r.status === 'PENDING') return false;
    const key = approvalNotificationKey(r);
    return !state.notifiedApprovalKeys.includes(key);
  });
  if (newlyResolved.length === 0) return;
  const nextNotified = [...state.notifiedApprovalKeys];
  for (const r of newlyResolved) {
    const key = approvalNotificationKey(r);
    nextNotified.push(key);
    const title = r.status === 'APPROVED' ? `Solicitud aprobada · ${r.projectName}` : `Solicitud rechazada · ${r.projectName}`;
    const body = `${r.displayDate || r.dateKey}${r.resolutionNote ? ` · Motivo: ${r.resolutionNote}` : ''}`;
    try {
      new Notification(title, { body, icon: '/icons/icon-192.png' });
    } catch {}
  }
  state.notifiedApprovalKeys = nextNotified.slice(-250);
  writeStoredList(NOTIFIED_KEY, state.notifiedApprovalKeys);
}

function computeSelfApprovalSubState() {
  const email = state.userEmail;
  const selfFicha = (state.workerProfiles || []).find((w) => normalizeEmail(w?.email) === email);
  const fichaIsApprover =
    !!selfFicha &&
    (selfFicha.role === 'ADMIN' || selfFicha.role === 'OWNER') &&
    String(selfFicha.adminTier || 'NORMAL').toUpperCase() !== 'CORPORATE';
  const projectApprover = (state.projects || []).some(
    (p) =>
      !p.deleted &&
      isProjectAdmin(p, email, state.userUid) &&
      adminTierForEmail(p, email) !== 'CORPORATE'
  );
  const workspaceApprover =
    (state.workspaceAdmins?.approverEmails || []).includes(email) ||
    (state.workspaceAdmins?.platinumEmails || []).includes(email);
  const realApproverAdmin = projectApprover || fichaIsApprover || workspaceApprover;
  const canApproveSelf = selfFicha ? selfFicha.canApproveAttendance !== false : true;
  const isDisabledInWorkspace = (state.workspaceAdmins?.disabledAttendanceApproverEmails || [])
    .map(normalizeEmail)
    .filter(Boolean)
    .includes(email);
  const refreshSeq = state.approvalRefreshSeq || 0;
  return {
    realApproverAdmin,
    workspaceApprover,
    canApproveSelf,
    isDisabledInWorkspace,
    refreshSeq,
    standaloneSubKey: `${realApproverAdmin}|${workspaceApprover}|${canApproveSelf}|${isDisabledInWorkspace}|${refreshSeq}`,
    projectApprovalSubKey: `${realApproverAdmin}|${canApproveSelf}|${isDisabledInWorkspace}|${refreshSeq}`,
  };
}

function buildStandaloneApprovalProject(req, activeProjects) {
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
    if (clean && (w.role === 'ADMIN' || w.role === 'OWNER')) {
      adminEmailsSet.add(clean);
      const t = ADMIN_TIERS[String(w.adminTier || '').toUpperCase()] ? String(w.adminTier).toUpperCase() : 'NORMAL';
      const prevRank = ADMIN_TIERS[adminTiers[clean]]?.rank || 0;
      if ((ADMIN_TIERS[t]?.rank || 0) > prevRank) adminTiers[clean] = t;
    }
  }
  for (const em of req?.adminEmails || []) {
    const clean = normalizeEmail(em);
    if (clean) adminEmailsSet.add(clean);
  }
  if (state.userEmail) adminEmailsSet.add(state.userEmail);
  return createStandaloneAttendanceProject({
    isCorporate: req?.projectId === STANDALONE_OFICINA_PROJECT_ID,
    ownerId: req?.ownerId || state.userUid,
    ownerEmail: req?.requesterEmail || state.userEmail,
    adminEmails: [...adminEmailsSet].slice(0, 100),
    adminTiers: { ...adminTiers, ...(req?.adminTiers || {}) },
    codeCatalog: state.workspaceCodeCatalog,
  });
}

async function flushPendingApprovalQueue() {
  if (flushingOfflineApprovalQueue || !state.userEmail || !isDeviceOnline() || !state.projectsLoaded) return;
  const queue = getPendingApprovalQueue();
  if (queue.length === 0) return;
  flushingOfflineApprovalQueue = true;
  let clearedAny = false;
  try {
    const activeProjects = (state.projects || []).filter((p) => !p.deleted);
    const allApprovals = Object.values(state.approvalsByProject || {}).flat();
    for (const item of queue) {
      if (!isDeviceOnline()) break;
      if (item.actorEmail && normalizeEmail(item.actorEmail) !== state.userEmail) continue;
      const liveReq =
        allApprovals.find((r) => r.id === item.requestId && r.projectId === item.projectId) || null;
      if (liveReq && String(liveReq.status || '').trim().toUpperCase() !== 'PENDING') {
        removePendingApprovalAction(item.requestId, item.projectId);
        clearedAny = true;
        const resolver = liveReq.resolvedByName || liveReq.resolvedByEmail || 'otro administrador';
        const label = liveReq.status === 'REJECTED' ? 'rechazada' : 'aprobada';
        showToast(`Solicitud ya fue ${label} online por ${resolver}`);
        continue;
      }
      const proj = isStandaloneAttendanceProjectId(item.projectId)
        ? buildStandaloneApprovalProject(liveReq || { projectId: item.projectId }, activeProjects)
        : activeProjects.find((p) => p.id === item.projectId) || null;
      if (!proj) continue;
      const reqPayload = liveReq || {
        id: item.requestId,
        projectId: item.projectId,
        projectName: item.projectName,
      };
      try {
        const res =
          item.action === 'REJECT'
            ? await rejectAttendanceRequest(proj, reqPayload, item.reason || '', state.workerProfiles)
            : await approveAttendanceRequest(proj, reqPayload, state.workerProfiles, state.workspaceCodeCatalog);
        removePendingApprovalAction(item.requestId, item.projectId);
        clearedAny = true;
        if (res?.status === APPROVAL_RESOLUTION_STATUS.ALREADY_RESOLVED) {
          const resolver = res.resolvedByName || res.resolvedByEmail || 'otro administrador';
          showToast(`Solicitud ya había sido resuelta online por ${resolver}`);
        }
      } catch (err) {
        if (isTransientOfflineError(err)) {
          break;
        }
        removePendingApprovalAction(item.requestId, item.projectId);
        clearedAny = true;
        showToast(err?.message || 'No se pudo aplicar resolución offline en cola');
      }
    }
  } finally {
    flushingOfflineApprovalQueue = false;
    if (clearedAny) {
      recomputeCapabilities();
      render();
    }
  }
}

function syncProjectListeners(projects) {
  const activeIds = new Set(projects.filter((p) => !p.deleted).map((p) => p.id));
  const subState = computeSelfApprovalSubState();
  const approvalKeyChanged = lastProjectApprovalSubKey !== subState.projectApprovalSubKey;
  if (approvalKeyChanged) {
    lastProjectApprovalSubKey = subState.projectApprovalSubKey;
    for (const unsub of projectApprovalUnsubs.values()) unsub();
    projectApprovalUnsubs.clear();
  }

  for (const [pid, unsub] of projectSubUnsubs.entries()) {
    if (!activeIds.has(pid)) {
      unsub();
      projectSubUnsubs.delete(pid);
    }
  }
  for (const [pid, unsub] of projectApprovalUnsubs.entries()) {
    if (!activeIds.has(pid)) {
      unsub();
      projectApprovalUnsubs.delete(pid);
    }
  }
  for (const pid of activeIds) {
    const onSubErr = (err) => {
      console.warn('Firestore subcollection listener error', pid, err);
    };
    if (!projectSubUnsubs.has(pid)) {
      const u1 = observeProjectSubcollection(pid, 'tasks', (items) => {
        state.tasksByProject[pid] = items;
        if (state.selectedProjectId === pid) {
          syncTaskVoiceNoteListeners();
        }
        render();
      }, onSubErr, state.userEmail);
      const u2 = observeProjectSubcollection(pid, 'attendance', (items) => {
        state.attendanceByProject[pid] = items;
        dispatchShiftReminderNotifications();
        render();
      }, onSubErr, state.userEmail);
      const u3 = observeProjectSubcollection(pid, 'crews', (items) => {
        state.crewsByProject[pid] = items;
        render();
      }, onSubErr, state.userEmail);
      projectSubUnsubs.set(pid, () => {
        u1(); u2(); u3();
      });
    }
    if (!projectApprovalUnsubs.has(pid)) {
      const u4 = observeProjectSubcollection(pid, 'approvalRequests', (items) => {
        state.approvalsByProject[pid] = items;
        dispatchWebNotifications();
        flushPendingApprovalQueue().catch(() => {});
        render();
      }, onSubErr, state.userEmail);
      projectApprovalUnsubs.set(pid, u4);
    }
  }

  if (state.projectsLoaded && state.workerProfilesLoaded) {
    syncAdminFichasAccess(projects.filter((p) => !p.deleted), state.workerProfiles).catch(() => {});
  }
  syncProjectInventoryListeners(projects);
  syncTaskVoiceNoteListeners();
  refreshStandaloneSubscriptions();
}

function syncTaskVoiceNoteListeners() {
  const email = state.userEmail;
  const selectedId = state.selectedProjectId;
  const project = email && selectedId
    ? (state.projects || []).find((p) => !p.deleted && p.id === selectedId)
    : null;
  const isHoistProject = !!project && (project.projectType || 'POLIPASTO') === 'POLIPASTO';
  const activeTasks = isHoistProject
    ? (state.tasksByProject[project.id] || []).filter((t) => !t.deleted)
    : [];
  const wantedKeys = new Set(activeTasks.map((t) => `${project.id}/${t.id}`));

  for (const [key, unsub] of taskVoiceNoteUnsubs.entries()) {
    if (!wantedKeys.has(key)) {
      unsub();
      taskVoiceNoteUnsubs.delete(key);
      const taskId = key.split('/')[1];
      if (taskId && Object.prototype.hasOwnProperty.call(state.voiceNotesByTask, taskId)) {
        delete state.voiceNotesByTask[taskId];
      }
    }
  }

  if (!isHoistProject || !email) return;

  for (const task of activeTasks) {
    const key = `${project.id}/${task.id}`;
    if (taskVoiceNoteUnsubs.has(key)) continue;
    const unsub = observeTaskVoiceNotes(
      project.id,
      task.id,
      email,
      (notes) => {
        state.voiceNotesByTask[task.id] = notes || [];
        render();
      },
      (err) => {
        console.warn('Firestore voiceNotes listener error', project.id, task.id, err);
      }
    );
    taskVoiceNoteUnsubs.set(key, unsub);
  }
}

function isRealWarehouseManagerNow() {
  const email = state.userEmail;
  if (!email) return false;
  const selfFicha = (state.workerProfiles || []).find((w) => normalizeEmail(w?.email) === email);
  const fichaIsTempBod = !!selfFicha?.temporaryWarehouseKeeper;
  if (fichaIsTempBod) return true;
  const fichaIsCorporate =
    !!selfFicha &&
    (selfFicha.role === 'ADMIN' || selfFicha.role === 'OWNER') &&
    String(selfFicha.adminTier || 'NORMAL').toUpperCase() === 'CORPORATE';
  if (fichaIsCorporate) return false;
  const fichaIsPlatinum =
    !!selfFicha &&
    (selfFicha.role === 'ADMIN' || selfFicha.role === 'OWNER') &&
    String(selfFicha.adminTier || 'NORMAL').toUpperCase() === 'PLATINUM';
  const fichaIsBodeguero = !!selfFicha && selfFicha.role === 'BODEGUERO';
  const wsPlat = (state.workspaceAdmins?.platinumEmails || []).includes(email);
  const wsBod = (state.workspaceAdmins?.bodegueroEmails || []).includes(email);
  const active = (state.projects || []).filter((p) => !p.deleted);
  const projPlat = active.some(
    (p) =>
      p.ownerId === state.userUid ||
      normalizeEmail(p.ownerEmail) === email ||
      adminTierForEmail(p, email) === 'PLATINUM'
  );
  const projBod = active.some((p) =>
    (p.bodegueroEmails || []).some((e) => normalizeEmail(e) === email)
  );
  return fichaIsPlatinum || fichaIsBodeguero || wsPlat || wsBod || projPlat || projBod;
}

function syncProjectInventoryListeners(projects = state.projects) {
  if (!state.userEmail) return;
  const activeIds = new Set((projects || []).filter((p) => !p.deleted).map((p) => p.id));
  const unfiltered = isRealWarehouseManagerNow();
  if (lastProjectInvUnfilteredFlag !== unfiltered) {
    for (const unsub of projectInvUnsubs.values()) unsub();
    projectInvUnsubs.clear();
    lastProjectInvUnfilteredFlag = unfiltered;
  }
  if (lastConsumableUnfilteredFlag !== unfiltered) {
    for (const unsub of projectConsumableUnsubs.values()) unsub();
    projectConsumableUnsubs.clear();
    lastConsumableUnfilteredFlag = unfiltered;
  }
  for (const [pid, unsub] of projectInvUnsubs.entries()) {
    if (!activeIds.has(pid)) {
      unsub();
      projectInvUnsubs.delete(pid);
    }
  }
  for (const [pid, unsub] of projectConsumableUnsubs.entries()) {
    if (!activeIds.has(pid)) {
      unsub();
      projectConsumableUnsubs.delete(pid);
    }
  }
  for (const pid of activeIds) {
    if (!projectInvUnsubs.has(pid)) {
      const unsubInv = observeProjectSubcollection(
        pid,
        'projectInventory',
        (items) => {
          state.projectInventoryByProject[pid] = items || [];
          render();
        },
        (err) => {
          console.warn('Firestore projectInventory listener error', pid, err);
        },
        state.userEmail,
        unfiltered
      );
      projectInvUnsubs.set(pid, unsubInv);
    }
    if (!projectConsumableUnsubs.has(pid)) {
      const unsubConsumables = observeProjectSubcollection(
        pid,
        'consumableLists',
        (items) => {
          state.consumableListsByProject[pid] = (items || []).filter((x) => !x.deleted);
          render();
        },
        (err) => {
          console.warn('Firestore consumableLists listener error', pid, err);
        },
        state.userEmail,
        unfiltered
      );
      projectConsumableUnsubs.set(pid, unsubConsumables);
    }
  }
}

function refreshWarehouseSubscriptions() {
  const email = state.userEmail;
  if (!email) return;
  const includeAll = isRealWarehouseManagerNow();
  if (lastWarehouseRequestFlag !== includeAll) {
    lastWarehouseRequestFlag = includeAll;
    unsubInventoryRequests();
    unsubInventoryRequests = observeInventoryRequests(
      email,
      includeAll,
      (reqs) => {
        state.inventoryRequests = reqs || [];
        render();
      },
      () => {}
    );
  }
  if (lastWarehouseBackupFlag !== includeAll) {
    lastWarehouseBackupFlag = includeAll;
    unsubInventoryBackups();
    if (includeAll) {
      unsubInventoryBackups = observeInventoryBackups(
        (backups) => {
          state.inventoryBackups = backups || [];
          render();
        },
        () => {}
      );
    } else {
      unsubInventoryBackups = () => {};
      state.inventoryBackups = [];
    }
  }
  syncProjectInventoryListeners(state.projects);
}

function refreshStandaloneSubscriptions() {
  const email = state.userEmail;
  if (!email) return;
  const subState = computeSelfApprovalSubState();
  const {
    realApproverAdmin,
    workspaceApprover,
    standaloneSubKey,
    projectApprovalSubKey,
  } = subState;

  if (lastStandaloneAdminFlag !== standaloneSubKey) {
    lastStandaloneAdminFlag = standaloneSubKey;
    unsubStandaloneAtt();
    unsubStandaloneApp();
    unsubStandaloneAtt = observeStandaloneAttendance(
      email,
      realApproverAdmin,
      (items) => {
        state.attendanceByProject['__standalone__'] = items;
        dispatchShiftReminderNotifications();
        render();
      },
      () => {},
      workspaceApprover
    );
    unsubStandaloneApp = observeStandaloneApprovalRequests(
      email,
      realApproverAdmin,
      (items) => {
        state.approvalsByProject['__standalone__'] = items;
        dispatchWebNotifications();
        flushPendingApprovalQueue().catch(() => {});
        render();
      },
      () => {},
      workspaceApprover
    );
  }
  if (lastProjectApprovalSubKey !== projectApprovalSubKey && state.projectsLoaded) {
    syncProjectListeners(state.projects);
  }
  refreshBitacoraSubscriptions();
  refreshWarehouseSubscriptions();
}

function refreshBitacoraSubscriptions() {
  const email = state.userEmail;
  const uid = state.userUid;
  if (!email || !uid) return;
  const isPlatEffective = !!state.capabilities?.isPlatinumEffective;
  const isWsPlat = (state.workspaceAdmins?.platinumEmails || []).includes(email);
  const subKey = isPlatEffective ? `${uid}_${email}_${isWsPlat ? '1' : '0'}` : 'disabled';
  if (lastBitacoraSubKey === subKey) return;
  lastBitacoraSubKey = subKey;
  unsubAttendanceBitacoras();
  if (!isPlatEffective) {
    unsubAttendanceBitacoras = () => {};
    state.attendanceBitacoras = [];
    return;
  }
  unsubAttendanceBitacoras = observeAttendanceBitacoras(
    email,
    uid,
    isWsPlat,
    (list) => {
      state.attendanceBitacoras = list || [];
      render();
    },
    (err) => {
      console.warn('Firestore attendanceBitacoras listener error:', err);
    }
  );
}

function dispatchAdvanceRejectionNotifications(advances = []) {
  const email = state.userEmail;
  if (!email) return;
  const unread = (advances || []).filter(
    (a) =>
      isAdvanceRejectedStatus(a.status) &&
      (a.unreadRejectionForEmails || []).some((e) => normalizeEmail(e) === email)
  );
  if (unread.length === 0) return;
  const nextKeys = [...(state.notifiedAdvanceRejectionKeys || [])];
  let changed = false;
  for (const adv of unread) {
    const key = `${adv.id}|${adv.status}|${adv.updatedAtMillis || adv.requestedAtMillis || 0}`;
    if (nextKeys.includes(key)) continue;
    nextKeys.push(key);
    changed = true;
    const title = `Anticipo rechazado por ${adv.rejectedByRole || 'Aprobador'}`;
    const body = `${adv.requesterName || adv.requesterEmail}${adv.rejectionComment ? ` · ${adv.rejectionComment}` : ''}`;
    showToast(`${title}: ${body}`);
    if (typeof Notification !== 'undefined' && Notification.permission === 'granted') {
      try {
        new Notification(title, { body, icon: '/icons/icon-192.png' });
      } catch {}
    }
  }
  if (changed) {
    state.notifiedAdvanceRejectionKeys = nextKeys.slice(-250);
    writeStoredList(ADVANCE_REJECT_NOTIFIED_KEY, state.notifiedAdvanceRejectionKeys);
  }
}

function refreshExpenseAdvanceSubscriptions() {
  const email = state.userEmail;
  const uid = state.userUid;
  if (!email || !uid) return;
  const settings = normalizeWorkspaceExpenseSettings(state.workspaceExpenseSettings);
  const isFin = isFinanceHeadUser(settings, email);
  const isAcc = isAccountingHeadUser(settings, email);
  const isOwner = isOwnerHeadUser(settings, email);
  const isPlat = !!state.capabilities?.isPlatinumEffective;
  const subKey = `${uid}|${email}|${isFin ? 1 : 0}|${isAcc ? 1 : 0}|${isOwner ? 1 : 0}|${isPlat ? 1 : 0}`;
  if (lastExpenseAdvanceSubKey === subKey) return;
  lastExpenseAdvanceSubKey = subKey;
  unsubExpenseAdvances();
  unsubExpenseAdvances = observeExpenseAdvancesForActor(
    {
      uid,
      email,
      isFinanceHead: isFin,
      isAccountingHead: isAcc,
      isPlatinum: isPlat,
    },
    (list) => {
      state.expenseAdvances = list || [];
      dispatchAdvanceRejectionNotifications(state.expenseAdvances);
      render();
    },
    (err) => {
      console.warn('Firestore expenseAdvances listener error:', err);
    }
  );
  unsubExpenseAuthorizations();
  unsubExpenseAuthorizations = observeExpenseAuthorizations(
    uid,
    email,
    (auths) => {
      state.expenseAuthorizations = auths || [];
      render();
    },
    () => {},
    { includeAccountingTray: isAcc || isFin || isOwner || isPlat }
  );
}

function clearSubscriptions() {
  unsubProjects();
  unsubWorkers();
  unsubBackups();
  unsubSchedules();
  unsubCodes();
  unsubAttendanceSettings();
  unsubWorkspaceAdmins();
  unsubAppRelease();
  unsubExpenseSettings();
  unsubUserExpenseProfile();
  unsubUserExpenseReports();
  unsubExpenseAuthorizations();
  unsubExpenseWallet();
  unsubExpenseWalletTransactions();
  unsubExpenseAdvances();
  unsubEmailDispatches();
  unsubInventory();
  unsubInventoryMovements();
  unsubInventoryRequests();
  unsubInventoryBrands();
  unsubInventoryBackups();
  unsubConsumableTemplates();
  unsubStandaloneAtt();
  unsubStandaloneApp();
  unsubAttendanceBitacoras();
  for (const unsub of projectSubUnsubs.values()) unsub();
  projectSubUnsubs.clear();
  for (const unsub of projectApprovalUnsubs.values()) unsub();
  projectApprovalUnsubs.clear();
  for (const unsub of projectInvUnsubs.values()) unsub();
  projectInvUnsubs.clear();
  for (const unsub of projectConsumableUnsubs.values()) unsub();
  projectConsumableUnsubs.clear();
  for (const unsub of taskVoiceNoteUnsubs.values()) unsub();
  taskVoiceNoteUnsubs.clear();
  lastStandaloneAdminFlag = null;
  lastBitacoraSubKey = null;
  lastExpenseAdvanceSubKey = null;
  lastProjectApprovalSubKey = null;
  lastWarehouseRequestFlag = null;
  lastWarehouseBackupFlag = null;
  lastProjectInvUnfilteredFlag = null;
  lastConsumableUnfilteredFlag = null;
}

function render() {
  applyTheme();
  const root = document.getElementById('app');
  if (!root) return;

  if (!state.authReady) {
    root.innerHTML = `<div class="boot-splash"><img src="/icons/icon-192.png" alt="Avance WTG" class="boot-logo" /><div class="boot-title">Avance WTG</div><div class="boot-sub">Cargando sesión…</div></div>`;
    return;
  }

  if (!state.user) {
    root.innerHTML = renderAuthScreen();
    return;
  }

  const caps = state.capabilities;
  if (caps.isWorkspaceLoading) {
    root.innerHTML = `<div class="boot-splash"><img src="/icons/icon-192.png" alt="Avance WTG" class="boot-logo" /><div class="boot-title">Avance WTG</div><div class="boot-sub">Cargando espacio de trabajo…</div></div>`;
    return;
  }

  if (!caps.hasWorkspaceAccess) {
    root.innerHTML = renderPendingAssignmentScreen();
    bindPendingAssignmentEvents(root);
    return;
  }
  const allApprovals = Object.values(state.approvalsByProject).flat();
  const activeProjects = state.projects.filter((p) => !p.deleted);
  const queuedApprovalKeys = pendingApprovalQueueKeySet();
  const unreadConfirmCount = allApprovals.filter(
    (r) =>
      normalizeEmail(r.requesterEmail) === state.userEmail &&
      r.status !== 'PENDING' &&
      !state.acknowledgedApprovalKeys.includes(approvalNotificationKey(r))
  ).length;
  const actionablePendingCount =
    caps.effectiveAdminTier === 'CORPORATE' || !caps.canApproveAllAttendanceRequests
      ? 0
      : allApprovals.filter(
          (r) =>
            r.status === 'PENDING' &&
            !queuedApprovalKeys.has(`${r.projectId}_${r.id}`) &&
            (isStandaloneAttendanceProjectId(r.projectId) ||
              activeProjects.some((p) => p.id === r.projectId && effectiveIsApproverAdmin(p, caps, state.userEmail, state.userUid)))
        ).length;
  const profileBadgeCount =
    unreadConfirmCount + (caps.canApproveSupervisorInbox ? actionablePendingCount : 0);

  const expenseModuleEnabled = canAccessExpenseModuleForUser(state.workspaceExpenseSettings, state.userEmail);
  const expenseBadgeCount = expenseModuleEnabled
    ? countPendingExpenseTabBadges({
        userEmail: state.userEmail,
        settings: state.workspaceExpenseSettings,
        authorizations: state.expenseAuthorizations,
        advances: state.expenseAdvances,
      })
    : 0;
  const isSpecialTrayUser =
    isFinanceHeadUser(state.workspaceExpenseSettings, state.userEmail) ||
    isAccountingHeadUser(state.workspaceExpenseSettings, state.userEmail) ||
    isOwnerHeadUser(state.workspaceExpenseSettings, state.userEmail);
  const showingExpenses = (state.activeTab === 'expenses' || state.showExpenseReportsView) && expenseModuleEnabled;
  const tabHtml = showingExpenses
    ? renderExpenseReportsView(state)
    : state.activeTab === 'projects' && caps.canSeeProjectsTab
      ? renderProjectsTab(state, { setState })
      : state.activeTab === 'inventory' && caps.hasBodegaNavTab
      ? renderInventoryView(state)
      : state.activeTab === 'attendance'
      ? renderAttendanceTab(state)
      : renderProfilesTab(state);

  root.innerHTML = `
    <div class="app-shell">
      <header class="topbar">
        <div class="topbar-brand">
          <img src="/icons/icon-192.png" alt="Avance WTG" />
          <div class="topbar-title-wrap">
            <div class="topbar-title">Avance WTG</div>
            <div class="topbar-sub">${esc(state.userDisplayName || state.userEmail)}${caps.statusLabel ? ` · ${esc(caps.statusLabel)}` : ''}</div>
          </div>
        </div>
        <div class="topbar-actions">
          ${caps.canRotateRoles ? `<button class="icon-btn" data-shell-action="rotate-role" title="Probar vistas de rol">🎭 ${esc(caps.activePreview?.shortLabel || 'Platinum')}</button>` : ''}
          ${isIosSafari() && !isIosStandalone() ? `<button class="icon-btn" data-shell-action="ios-install" title="Instalar en iPhone">📲 iPhone</button>` : ''}
          <button class="icon-btn" data-shell-action="toggle-theme" aria-label="Cambiar tema (${state.themeMode === 'system' ? 'Automático' : state.themeMode === 'dark' ? 'Oscuro' : 'Claro'})" title="Tema: ${state.themeMode === 'system' ? 'Automático' : state.themeMode === 'dark' ? 'Oscuro' : 'Claro'}">${renderThemeToggleButtonInner(state.themeMode)}</button>
          <button class="icon-btn" data-shell-action="sign-out" aria-label="Cerrar sesión">Salir</button>
        </div>
      </header>

      <main class="main-content" id="main-tab-root">
        ${(() => {
          const pendingSyncCount = countPendingSyncWrites(state);
          if (!state.isOnline) {
            return `<div class="offline-strip is-offline" role="status">
              <span>📵 <strong>Sin conexión</strong> · Modo offline activo</span>
              ${pendingSyncCount > 0 ? `<span class="badge badge-standby">${pendingSyncCount} por subir</span>` : '<span class="muted">Guardado local</span>'}
            </div>`;
          }
          if (pendingSyncCount > 0) {
            return `<div class="offline-strip is-syncing" role="status">
              <span>🔄 Sincronizando cambios locales…</span>
              <span class="badge badge-standby">${pendingSyncCount} pendiente${pendingSyncCount === 1 ? '' : 's'}</span>
            </div>`;
          }
          return '';
        })()}
        ${
          state.waitingSw
            ? `<div class="offline-strip is-update" role="status">
                <span>✨ <strong>Nueva actualización disponible</strong></span>
                <button type="button" class="btn btn-sm btn-primary" data-shell-action="apply-pwa-update">Actualizar</button>
              </div>`
            : ''
        }
        ${
          caps.isPreviewActive
            ? `<div class="banner banner-preview">
                <div class="row-between">
                  <strong>Vista previa activa: ${esc(caps.activePreview.label)}</strong>
                  <button class="btn btn-sm btn-secondary" data-shell-action="reset-role">Volver a Platinum</button>
                </div>
              </div>`
            : ''
        }
        ${state.errorMsg ? `<div class="banner banner-rejected"><strong>Error Firebase</strong><div>${esc(state.errorMsg)}</div></div>` : ''}
        ${tabHtml}
      </main>

      <nav class="bottom-nav" aria-label="Navegación principal">
        <div class="bottom-nav-inner">
          ${
            caps.canSeeProjectsTab
              ? `<button class="nav-item ${state.activeTab === 'projects' ? 'active' : ''}" data-nav="projects">
                  <span class="nav-pill"><svg class="shell-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M2 20h20"/><path d="M5 20V8l7-4 7 4v12"/><path d="M9 20v-6h6v6"/></svg></span><span>Proyectos</span>
                </button>`
              : ''
          }
          <button class="nav-item ${state.activeTab === 'attendance' ? 'active' : ''}" data-nav="attendance">
            <span class="nav-pill"><svg class="shell-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><circle cx="12" cy="12" r="9"/><polyline points="12 7 12 12 15.5 14"/></svg></span><span>Asistencia</span>
          </button>
          ${
            caps.hasBodegaNavTab
              ? `<button class="nav-item ${state.activeTab === 'inventory' ? 'active' : ''}" data-nav="inventory">
                  <span class="nav-pill"><svg class="shell-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="m7.5 4.27 9 5.15"/><path d="M21 8a2 2 0 0 0-1-1.73l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.73l7 4a2 2 0 0 0 2 0l7-4A2 2 0 0 0 21 16Z"/><path d="m3.3 7 8.7 5 8.7-5"/><path d="M12 22V12"/></svg></span><span>Bodega</span>
                </button>`
              : ''
          }
          ${
            expenseModuleEnabled
              ? `<button class="nav-item ${state.activeTab === 'expenses' || state.showExpenseReportsView ? 'active' : ''}" data-nav="expenses">
                  <span class="nav-pill"><svg class="shell-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><rect width="20" height="14" x="2" y="5" rx="2"/><path d="M16 12h4"/><path d="M2 10h20"/></svg></span><span>${isSpecialTrayUser ? 'Bandeja' : 'Gastos'}</span>
                  ${expenseBadgeCount > 0 ? `<span class="nav-badge">${expenseBadgeCount}</span>` : ''}
                </button>`
              : ''
          }
          <button class="nav-item ${state.activeTab === 'profiles' && !state.showExpenseReportsView ? 'active' : ''}" data-nav="profiles">
            <span class="nav-pill"><svg class="shell-svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M19 21v-2a4 4 0 0 0-4-4H9a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/></svg></span><span>Perfiles</span>
            ${profileBadgeCount > 0 ? `<span class="nav-badge">${profileBadgeCount}</span>` : ''}
          </button>
        </div>
      </nav>
    </div>
  `;

  const mainRoot = root.querySelector('#main-tab-root');
  if (mainRoot) {
    if (showingExpenses) {
      bindExpenseReportsEvents(mainRoot, state, setState);
    } else if (state.activeTab === 'projects' && caps.canSeeProjectsTab) {
      bindProjectEvents(mainRoot, state, { setState });
    } else if (state.activeTab === 'inventory' && caps.hasBodegaNavTab) {
      bindInventoryEvents(mainRoot, () => state, { setState });
    } else if (state.activeTab === 'attendance') {
      bindAttendanceEvents(mainRoot, () => state, { setState, ackApprovalKey });
    } else {
      bindProfilesEvents(mainRoot, () => state, {
        ackAllConfirmations,
        setState,
        setThemeMode: (mode) => {
          const next = mode === 'dark' || mode === 'system' ? mode : 'light';
          localStorage.setItem(THEME_KEY, next);
          setState({ themeMode: next });
        },
        saveReminderConfig: (cfg) => {
          const clean = normalizeReminderConfig(cfg);
          writeStoredReminderConfig(clean);
          setState({ reminderConfig: clean });
          dispatchShiftReminderNotifications();
        },
      });
    }
  }
}

function renderAuthScreen() {
  return `
    <div class="auth-screen">
      <div class="auth-card">
        <img src="/icons/icon-192.png" alt="Avance WTG" class="boot-logo" style="margin:0 auto;" />
        <div>
          <h1 style="margin:0;font-size:24px;font-weight:800;color:var(--primary);">Avance WTG</h1>
          <p class="muted" style="margin:6px 0 0;">Control diario en campo para iPhone y Web, sincronizado en tiempo real con Android.</p>
        </div>
        <button class="btn btn-primary btn-block" data-shell-action="sign-in-google">Continuar con Google</button>
        ${
          isIosSafari() && !isIosStandalone()
            ? `<div class="card-subtle" style="text-align:left;font-size:12.5px;">
                <strong>Instalar en iPhone:</strong> toca el botón <strong>Compartir</strong> (cuadro con flecha ↑) en Safari y elige <strong>"Agregar a pantalla de inicio"</strong>.
              </div>`
            : ''
        }
        ${state.errorMsg ? `<div class="banner banner-rejected" style="text-align:left;font-size:12.5px;">${esc(state.errorMsg)}</div>` : ''}
      </div>
    </div>
  `;
}

function renderPendingAssignmentScreen() {
  return `
    <div class="app-shell">
      <header class="topbar">
        <div class="topbar-brand">
          <img src="/icons/icon-192.png" alt="Avance WTG" />
          <div class="topbar-title-wrap">
            <div class="topbar-title">Avance WTG</div>
            <div class="topbar-sub">${esc(state.userDisplayName || state.userEmail)} · Pendiente de asignación</div>
          </div>
        </div>
        <div class="topbar-actions">
          <button class="icon-btn" data-shell-action="toggle-theme" aria-label="Cambiar tema">${renderThemeToggleButtonInner(state.themeMode)}</button>
          <button class="icon-btn" data-shell-action="sign-out" aria-label="Cerrar sesión">Salir</button>
        </div>
      </header>
      <main class="main-content" style="display:flex;align-items:center;justify-content:center;padding:24px 16px;">
        <div class="card" style="max-width:460px;width:100%;">
          <div style="text-align:center;margin-bottom:14px;">
            <div style="font-size:34px;margin-bottom:6px;">🔐</div>
            <h2 style="margin:0;font-size:19px;font-weight:800;">Cuenta pendiente de asignación</h2>
            <p class="muted" style="margin:6px 0 0;font-size:13.5px;">
              Tu acceso aún no tiene un proyecto ni una categoría asignada. Pide a tu Administrador Platinum o Gold que cree tu ficha o te invite con tu correo Google:
            </p>
          </div>
          <div class="card-subtle row-between" style="gap:8px;margin-bottom:12px;">
            <strong style="font-size:13px;word-break:break-all;">${esc(state.userEmail)}</strong>
            <button type="button" class="btn btn-tonal btn-sm" id="pending-copy-email">Copiar</button>
          </div>
          <div class="banner banner-pending" style="font-size:12.5px;margin-bottom:12px;">
            Apenas te asignen una categoría o proyecto, tu interfaz se actualizará automáticamente sin reiniciar sesión.
          </div>
          <button type="button" class="btn btn-primary btn-block" id="pending-retry-sync" style="margin-bottom:10px;">
            🔄 Verificar asignación ahora
          </button>
          <label class="btn btn-secondary btn-block" style="cursor:pointer;">
            Recuperar respaldo (.json)
            <input type="file" accept="application/json,.json" id="pending-import-backup-file" style="display:none;" />
          </label>
        </div>
      </main>
    </div>
  `;
}

function bindPendingAssignmentEvents(root) {
  root.querySelector('#pending-retry-sync')?.addEventListener('click', async () => {
    const btn = root.querySelector('#pending-retry-sync');
    if (btn) {
      btn.disabled = true;
      btn.textContent = 'Verificando ficha y proyectos…';
    }
    try {
      await state.user?.getIdToken?.(true);
    } catch {}
    if (state.user && state.userEmail) {
      clearSubscriptions();
      startUserSubscriptions(state.user, state.userEmail);
      showToast('Verificando ficha y proyectos…');
    }
  });
  root.querySelector('#pending-copy-email')?.addEventListener('click', async () => {
    try {
      await navigator.clipboard.writeText(state.userEmail);
      showToast('Correo copiado');
    } catch {
      showToast(state.userEmail);
    }
  });
  root.querySelector('#pending-import-backup-file')?.addEventListener('change', async (e) => {
    const file = e.target.files?.[0];
    if (!file) return;
    try {
      const text = await file.text();
      const bundle = parsePortableBackupJson(text);
      const s = summarizeBackupBundle(bundle);
      openModal(
        'Recuperar desde archivo',
        `<form id="pending-recover-form" class="list-stack">
          <div class="muted">${s.projectCount} proyectos · ${s.taskCount} turbinas/palas · ${s.workerProfileCount} fichas</div>
          <button class="btn btn-primary btn-block" type="submit" id="pending-recover-submit">Recuperar ahora</button>
        </form>`,
        (body, close) => {
          body.querySelector('#pending-recover-form').onsubmit = async (ev) => {
            ev.preventDefault();
            const btn = body.querySelector('#pending-recover-submit');
            btn.disabled = true;
            btn.textContent = 'Recuperando...';
            try {
              await restoreBackupBundle(bundle, 'RESTORE_IN_PLACE');
              close();
              showToast('Respaldo recuperado');
            } catch (err) {
              showToast(err.message || 'Error al recuperar respaldo');
              btn.disabled = false;
              btn.textContent = 'Recuperar ahora';
            }
          };
        }
      );
    } catch (err) {
      showToast(err.message || 'Archivo de respaldo inválido');
    } finally {
      e.target.value = '';
    }
  });
}

document.getElementById('app')?.addEventListener('click', async (e) => {
  const navBtn = e.target.closest('[data-nav]');
  if (navBtn) {
    const nextNav = navBtn.dataset.nav;
    setState({
      activeTab: nextNav,
      showInventoryView: false,
      showConsumableListsView: false,
      showExpenseReportsView: nextNav === 'expenses',
      editingExpenseReport: null,
    });
    return;
  }
  const actBtn = e.target.closest('[data-shell-action]');
  if (!actBtn) return;
  const act = actBtn.dataset.shellAction;

  if (act === 'sign-in-google') {
    try {
      state.errorMsg = '';
      await signInWithGoogle();
    } catch (err) {
      setState({ errorMsg: err?.message || 'No se pudo iniciar sesión con Google.' });
    }
  } else if (act === 'sign-out') {
    clearSubscriptions();
    await signOut(auth);
  } else if (act === 'toggle-theme') {
    const cur = state.themeMode || 'light';
    const next = cur === 'light' ? 'dark' : cur === 'dark' ? 'system' : 'light';
    localStorage.setItem(THEME_KEY, next);
    setState({ themeMode: next });
    showToast(next === 'dark' ? 'Tema oscuro activado' : next === 'system' ? 'Tema automático (sistema)' : 'Tema claro activado');
  } else if (act === 'reset-role') {
    setState({ activePreviewId: null });
  } else if (act === 'rotate-role') {
    openModal(
      'Vista previa de rol (Platinum)',
      `<div class="list-stack">
        <button class="btn btn-secondary btn-block" data-pick-role="">Vista real (Administrativo Platinum)</button>
        ${ROLE_PREVIEW_OPTIONS.map(
          (opt) => `<button class="btn ${state.activePreviewId === opt.id ? 'btn-primary' : 'btn-tonal'} btn-block" data-pick-role="${opt.id}">${esc(opt.label)}</button>`
        ).join('')}
      </div>`,
      (body, close) => {
        body.querySelectorAll('[data-pick-role]').forEach((el) => {
          el.onclick = () => {
            setState({ activePreviewId: el.dataset.pickRole || null });
            close();
          };
        });
      }
    );
  } else if (act === 'apply-pwa-update') {
    const sw = state.waitingSw;
    if (sw) {
      actBtn.disabled = true;
      actBtn.textContent = 'Actualizando…';
      try {
        sw.postMessage({ type: 'SKIP_WAITING' });
      } catch {
        window.location.reload();
      }
    } else {
      window.location.reload();
    }
  } else if (act === 'ios-install') {
    openModal(
      'Instalar Avance WTG en iPhone',
      `<div class="list-stack" style="font-size:14px;">
        <p>Para usar Avance WTG como aplicación en pantalla completa en tu iPhone:</p>
        <div class="card-subtle">1. Abre esta página en <strong>Safari</strong>.</div>
        <div class="card-subtle">2. Toca el ícono <strong>Compartir</strong> (cuadro con flecha hacia arriba ↑).</div>
        <div class="card-subtle">3. Desliza y toca <strong>"Agregar a pantalla de inicio"</strong>.</div>
      </div>`
    );
  }
});

// Boot service worker & Auth state listener & 60s reminder ticker & offline connectivity hooks
let swRegistration = null;
let swReloading = false;
if ('serviceWorker' in navigator) {
  navigator.serviceWorker.addEventListener('controllerchange', () => {
    if (swReloading) return;
    swReloading = true;
    window.location.reload();
  });
  navigator.serviceWorker
    .register('/sw.js')
    .then((reg) => {
      swRegistration = reg;
      if (reg.waiting && navigator.serviceWorker.controller) {
        setState({ waitingSw: reg.waiting });
      }
      reg.addEventListener('updatefound', () => {
        const newWorker = reg.installing;
        if (!newWorker) return;
        newWorker.addEventListener('statechange', () => {
          if (newWorker.state === 'installed' && navigator.serviceWorker.controller) {
            setState({ waitingSw: newWorker });
          }
        });
      });
    })
    .catch(() => {});
}
if (typeof window !== 'undefined') {
  window.addEventListener('offline', () => {
    setState({ isOnline: false });
  });
  window.addEventListener('avance:ficha-saved', () => {
    state.approvalRefreshSeq = (state.approvalRefreshSeq || 0) + 1;
    lastStandaloneAdminFlag = null;
    lastProjectApprovalSubKey = null;
    recomputeCapabilities();
    if (state.projectsLoaded) {
      syncProjectListeners(state.projects);
    } else {
      refreshStandaloneSubscriptions();
    }
    render();
  });
  window.addEventListener('avance:process-email-outbox', () => {
    runOutboxQueue().catch(() => {});
  });
  window.addEventListener('online', () => {
    const pendingCount = countPendingSyncWrites(state);
    const cleanedErr =
      state.errorMsg && /network|offline|unavailable/i.test(state.errorMsg) ? '' : state.errorMsg;
    setState({ isOnline: true, errorMsg: cleanedErr });
    if (pendingCount > 0) {
      showToast(`Conexión recuperada · Sincronizando ${pendingCount} cambio(s)…`);
    } else if (state.userEmail) {
      showToast('Conexión recuperada');
    }
    if (state.userEmail && state.projectsLoaded) {
      const active = state.projects.filter((p) => !p.deleted);
      syncCurrentUserProfileInProjects(active).catch(() => {});
      syncCurrentUserGooglePhotoInWorkerProfile(state.workerProfiles).catch(() => {});
      syncAdminFichasAccess(active, state.workerProfiles).catch(() => {});
      flushPendingApprovalQueue().catch(() => {});
    }
    runOutboxQueue().catch(() => {});
    swRegistration?.update?.().catch(() => {});
  });
  window.matchMedia?.('(prefers-color-scheme: dark)')?.addEventListener?.('change', () => {
    if (state.themeMode === 'system') {
      applyTheme();
      render();
    }
  });
  document.addEventListener('visibilitychange', () => {
    if (document.visibilityState === 'visible') {
      const onlineNow = typeof navigator === 'undefined' ? true : navigator.onLine !== false;
      const curToday = currentTodayDateKey();
      const curMonth = curToday.slice(0, 7);
      if (curToday !== lastKnownTodayDateKey) {
        const prevToday = lastKnownTodayDateKey;
        const prevMonth = prevToday.slice(0, 7);
        lastKnownTodayDateKey = curToday;
        const nextGenDate = state.attGeneralSelectedDateKey === prevToday ? curToday : state.attGeneralSelectedDateKey;
        const nextGenMonth = state.attGeneralMonthKey === prevMonth ? curMonth : state.attGeneralMonthKey;
        setState({
          isOnline: onlineNow,
          attGeneralSelectedDateKey: nextGenDate,
          attGeneralMonthKey: nextGenMonth,
        });
      } else if (onlineNow !== state.isOnline) {
        setState({ isOnline: onlineNow });
      } else if (state.userEmail && state.activeTab === 'attendance' && (state.attSelectedMonth === curMonth || state.attGeneralMonthKey === curMonth)) {
        render();
      }
      if (onlineNow) {
        swRegistration?.update?.().catch(() => {});
        flushPendingApprovalQueue().catch(() => {});
        runOutboxQueue().catch(() => {});
      }
      dispatchShiftReminderNotifications();
    }
  });
}
setInterval(() => {
  const curToday = currentTodayDateKey();
  if (curToday !== lastKnownTodayDateKey) {
    const prevToday = lastKnownTodayDateKey;
    const prevMonth = prevToday.slice(0, 7);
    lastKnownTodayDateKey = curToday;
    const nextGenDate = state.attGeneralSelectedDateKey === prevToday ? curToday : state.attGeneralSelectedDateKey;
    const nextGenMonth = state.attGeneralMonthKey === prevMonth ? curToday.slice(0, 7) : state.attGeneralMonthKey;
    setState({
      attGeneralSelectedDateKey: nextGenDate,
      attGeneralMonthKey: nextGenMonth,
    });
  }
  flushPendingApprovalQueue().catch(() => {});
  dispatchShiftReminderNotifications();
}, 60_000);

if (typeof window !== 'undefined') {
  window.__avanceBooted = true;
}
render();
setTimeout(() => {
  if (!state.authReady) {
    setState({ authReady: true });
  }
}, 8000);

getRedirectResult(auth).catch((err) => {
  const code = String(err?.code || '');
  if (code === 'auth/network-request-failed' || (typeof navigator !== 'undefined' && navigator.onLine === false)) {
    return;
  }
  if (err?.message) state.errorMsg = err.message;
});

function runOutboxQueue() {
  if (!auth?.currentUser) return Promise.resolve({ offline: true, sentCount: 0, errorCount: 0 });
  return procesarColaPendiente({
    auth,
    uploadBlob: uploadDispatchBlobToStorage,
    onStateChange: (items) => {
      state.outboxDispatches = items || [];
      render();
    },
    notify: (msg) => {
      if (msg) showToast(msg);
    },
  });
}

function startUserSubscriptions(user, email) {
  unsubWorkers = observeWorkerProfiles(email, true, (profiles) => {
    state.workerProfiles = profiles;
    state.workerProfilesLoaded = true;
    recomputeCapabilities();
    syncCurrentUserGooglePhotoInWorkerProfile(profiles).catch(() => {});
    if (state.projectsLoaded && state.workerProfilesLoaded) {
      syncAdminFichasAccess(state.projects.filter((p) => !p.deleted), profiles).catch(() => {});
    }
    refreshStandaloneSubscriptions();
    dispatchShiftReminderNotifications();
    render();
  });

  unsubBackups = observeBackups(
    user.uid,
    (backups) => {
      state.backups = backups;
      recomputeCapabilities();
      render();
    },
    () => {}
  );

  unsubSchedules = observeWorkspaceSchedules(
    (schedMap) => {
      state.workspaceSchedules = schedMap || {};
      render();
    },
    () => {}
  );

  unsubCodes = observeWorkspaceCodeCatalog(
    (catalog) => {
      state.workspaceCodeCatalog = catalog || null;
      render();
    },
    () => {}
  );

  unsubAttendanceSettings = observeWorkspaceAttendanceSettings(
    (settings) => {
      if (settings) {
        writeStoredAttendanceSettings(settings);
        state.workspaceAttendanceSettings = settings;
        render();
      }
    },
    (err) => {
      console.warn('[AttendanceSettings] observer error:', err);
    }
  );

  unsubWorkspaceAdmins = observeWorkspaceAdmins(
    (adminsCfg) => {
      state.workspaceAdmins = adminsCfg || {
        approverEmails: [],
        platinumEmails: [],
        bodegueroEmails: [],
        disabledAttendanceApproverEmails: [],
      };
      recomputeCapabilities();
      refreshStandaloneSubscriptions();
      render();
    },
    () => {}
  );

  unsubAppRelease = observeWorkspaceAppRelease(
    (release) => {
      state.appRelease = release || null;
      render();
    },
    () => {}
  );

  unsubExpenseSettings = observeWorkspaceExpenseSettings(
    (cfg) => {
      const nextSettings = normalizeWorkspaceExpenseSettings(cfg);
      state.workspaceExpenseSettings = nextSettings;
      if (
        (state.showExpenseReportsView || state.activeTab === 'expenses') &&
        !canAccessExpenseModuleForUser(nextSettings, state.userEmail)
      ) {
        state.showExpenseReportsView = false;
        state.editingExpenseReport = null;
        if (state.activeTab === 'expenses') state.activeTab = 'attendance';
      }
      refreshExpenseAdvanceSubscriptions();
      render();
    },
    () => {}
  );

  unsubUserExpenseProfile = observeUserExpenseProfile(
    user.uid,
    (prof) => {
      state.userExpenseProfile = prof || {
        userId: user.uid,
        workerName: '',
        workerRut: '',
        workerRole: '',
        signatureDataUrl: '',
        updatedAtMillis: 0,
      };
      render();
    },
    () => {}
  );

  unsubUserExpenseReports = observeUserExpenseReports(
    user.uid,
    (reports) => {
      state.expenseReports = reports || [];
      render();
    },
    () => {}
  );

  unsubExpenseAuthorizations = observeExpenseAuthorizations(
    user.uid,
    email,
    (auths) => {
      state.expenseAuthorizations = auths || [];
      render();
    },
    () => {}
  );

  unsubExpenseWallet = observeExpenseWallet(
    user.uid,
    (wallet) => {
      state.expenseWallet = wallet || normalizeExpenseWallet(null, user.uid);
      render();
    },
    () => {}
  );
  ensureZeroExpenseWalletInitialized(user.uid, email).catch(() => {});

  unsubExpenseWalletTransactions = observeExpenseWalletTransactions(
    user.uid,
    (txs) => {
      state.expenseWalletTransactions = txs || [];
      render();
    },
    () => {}
  );

  refreshExpenseAdvanceSubscriptions();

  unsubEmailDispatches = observeUserEmailDispatches(
    user.uid,
    (list) => {
      state.serverEmailDispatches = list || [];
      render();
    },
    () => {}
  );

  idbGetAllOutboxItems()
    .then((items) => {
      state.outboxDispatches = items || [];
      render();
      if (items.length > 0 && isDeviceOnline()) {
        runOutboxQueue().catch(() => {});
      }
    })
    .catch(() => {});

  unsubInventory = observeInventoryItems(
    (items) => {
      state.inventoryItems = items || [];
      render();
    },
    () => {}
  );

  unsubInventoryMovements = observeInventoryMovements(
    (movements) => {
      state.inventoryMovements = movements || [];
      render();
    },
    () => {}
  );

  unsubInventoryBrands = observeInventoryBrands(
    (brands) => {
      state.inventoryBrands = brands || [];
      render();
    },
    () => {}
  );

  unsubConsumableTemplates = observeConsumableTemplates(
    (templates) => {
      state.consumableTemplates = templates || [];
      render();
    },
    () => {}
  );

  refreshWarehouseSubscriptions();

  unsubProjects = observeProjects(
    email,
    (projects) => {
      state.projects = projects;
      state.projectsLoaded = true;
      if (!state.selectedAttendanceProjectId) {
        const firstActive = projects.find((p) => !p.deleted);
        if (firstActive) state.selectedAttendanceProjectId = firstActive.id;
      }
      recomputeCapabilities();
      syncProjectListeners(projects);
      syncCurrentUserProfileInProjects(projects.filter((p) => !p.deleted)).catch(() => {});
      render();
    },
    (err) => {
      state.projectsLoaded = true;
      state.workerProfilesLoaded = true;
      state.errorMsg = err?.message || 'Error al leer proyectos.';
      recomputeCapabilities();
      render();
    }
  );
}

onAuthStateChanged(auth, (user) => {
  clearSubscriptions();
  if (!user) {
    setState({
      authReady: true,
      user: null,
      userUid: '',
      userEmail: '',
      userDisplayName: '',
      userPhotoUrl: '',
      activeTab: 'attendance',
      projectsLoaded: false,
      workerProfilesLoaded: false,
      projects: [],
      tasksByProject: {},
      attendanceByProject: {},
      crewsByProject: {},
      approvalsByProject: {},
      consumableListsByProject: {},
      projectInventoryByProject: {},
      workspaceSchedules: {},
      workspaceCodeCatalog: null,
      workspaceAdmins: {
        approverEmails: [],
        platinumEmails: [],
        bodegueroEmails: [],
        disabledAttendanceApproverEmails: [],
      },
      appRelease: null,
      workspaceExpenseSettings: normalizeWorkspaceExpenseSettings(null),
      userExpenseProfile: {
        userId: '',
        workerName: '',
        workerRut: '',
        workerRole: '',
        signatureDataUrl: '',
        updatedAtMillis: 0,
      },
      expenseReports: [],
      expenseAuthorizations: [],
      expenseWallet: normalizeExpenseWallet(null),
      expenseWalletTransactions: [],
      expenseAdvances: [],
      outboxDispatches: [],
      serverEmailDispatches: [],
      expenseSubTab: 'wallet',
      expenseReceiptPhotosByReport: {},
      expenseDraftPhotoSessionId: '',
      showExpenseReportsView: false,
      editingExpenseReport: null,
      inventoryItems: [],
      inventoryMovements: [],
      inventoryRequests: [],
      inventoryBrands: [],
      inventoryBackups: [],
      consumableTemplates: [],
      expandedInventoryGroupKeys: [],
      voiceNotesByTask: {},
      showInventoryView: false,
      dualInventoryMode: null,
      showConsumableListsView: false,
      selectedConsumableListId: '',
      selectedInventoryCategory: null,
      inventorySearch: '',
      warehouseSubTab: 'stock',
      projectInvSubTab: 'project',
      warehouseStockFilter: 'ALL',
      warehouseMovementFilter: 'ALL',
      warehouseSelectedProjectId: null,
      workerProfiles: [],
      backups: [],
      activePreviewId: null,
      inboxExpanded: false,
      expandedCleaningTaskIds: [],
      attAdvancedMode: false,
      attAdvancedInspectedSegmentId: '',
      attendanceBitacoras: [],
    });
    return;
  }

  const email = normalizeEmail(user.email);
  setState({
    authReady: true,
    user,
    userUid: user.uid,
    userEmail: email,
    userDisplayName: user.displayName || email.split('@')[0],
    userPhotoUrl: user.photoURL || '',
    activeTab: 'attendance',
    projectsLoaded: false,
    workerProfilesLoaded: false,
    consumableListsByProject: {},
    projectInventoryByProject: {},
    workspaceSchedules: {},
    workspaceCodeCatalog: null,
    workspaceAdmins: {
      approverEmails: [],
      platinumEmails: [],
      bodegueroEmails: [],
      disabledAttendanceApproverEmails: [],
    },
    appRelease: null,
    workspaceExpenseSettings: normalizeWorkspaceExpenseSettings(null),
    userExpenseProfile: {
      userId: user.uid,
      workerName: '',
      workerRut: '',
      workerRole: '',
      signatureDataUrl: '',
      updatedAtMillis: 0,
    },
    expenseReports: [],
    expenseAuthorizations: [],
    expenseWallet: normalizeExpenseWallet(null, user.uid),
    expenseWalletTransactions: [],
    expenseAdvances: [],
    outboxDispatches: [],
    serverEmailDispatches: [],
    expenseSubTab: 'wallet',
    expenseReceiptPhotosByReport: {},
    expenseDraftPhotoSessionId: '',
    showExpenseReportsView: false,
    editingExpenseReport: null,
    attAdvancedMode: false,
    attAdvancedInspectedSegmentId: '',
    attendanceBitacoras: [],
    inventoryItems: [],
    inventoryMovements: [],
    inventoryRequests: [],
    inventoryBrands: [],
    inventoryBackups: [],
    expandedInventoryGroupKeys: [],
    voiceNotesByTask: {},
    showInventoryView: false,
    dualInventoryMode: null,
    showConsumableListsView: false,
    selectedConsumableListId: '',
    selectedInventoryCategory: null,
    inventorySearch: '',
    warehouseSubTab: 'stock',
    projectInvSubTab: 'project',
    warehouseStockFilter: 'ALL',
    warehouseMovementFilter: 'ALL',
    warehouseSelectedProjectId: null,
    errorMsg: '',
  });

  startUserSubscriptions(user, email);

  // Offline safeguard: if Firestore local cache hasn't resolved after 3.5s while offline, unlock workspace view
  setTimeout(() => {
    if (state.user && (!state.projectsLoaded || !state.workerProfilesLoaded) && !state.isOnline) {
      state.projectsLoaded = true;
      state.workerProfilesLoaded = true;
      recomputeCapabilities();
      render();
    }
  }, 3500);
});
