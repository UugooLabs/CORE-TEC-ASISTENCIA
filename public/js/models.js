export const PROJECT_TYPES = {
  POLIPASTO: {
    id: 'POLIPASTO',
    title: 'Certificación de Polipasto',
    shortLabel: 'Polipasto',
    unitSingular: 'turbina',
    unitPlural: 'turbinas',
  },
  REPARACION: {
    id: 'REPARACION',
    title: 'Reparación de Palas',
    shortLabel: 'Reparación',
    unitSingular: 'pala',
    unitPlural: 'palas',
  },
  LIMPIEZA: {
    id: 'LIMPIEZA',
    title: 'Limpieza de Turbinas',
    shortLabel: 'Limpieza',
    unitSingular: 'turbina',
    unitPlural: 'turbinas',
  },
};

export const COLLABORATOR_ROLES = {
  OWNER: { id: 'OWNER', label: 'Administrativo · Creador', shortLabel: 'Administrativo' },
  ADMIN: { id: 'ADMIN', label: 'Administrativo', shortLabel: 'Administrativo' },
  SUPERVISOR: { id: 'SUPERVISOR', label: 'Supervisor', shortLabel: 'Supervisor' },
  EDITOR: { id: 'EDITOR', label: 'Técnico', shortLabel: 'Técnico' },
  BODEGUERO: { id: 'BODEGUERO', label: 'Bodeguero', shortLabel: 'Bodeguero' },
  VIEWER: { id: 'VIEWER', label: 'Invitado', shortLabel: 'Invitado' },
};

export const ASSIGNABLE_ROLES = ['ADMIN', 'SUPERVISOR', 'EDITOR', 'BODEGUERO', 'VIEWER'];

export const ADMIN_TIERS = {
  PLATINUM: {
    id: 'PLATINUM',
    label: 'Administrativo Platinum',
    shortLabel: 'Platinum',
    description: 'Acceso total y rotación entre roles para probar vistas',
    rank: 3,
  },
  CORPORATE: {
    id: 'CORPORATE',
    label: 'Administrativo Corporativo',
    shortLabel: 'Corporativo',
    description: 'Sin Proyectos y sin aprobar solicitudes; solo confirmaciones propias',
    rank: 1,
  },
  NORMAL: {
    id: 'NORMAL',
    label: 'Administrativo Gold',
    shortLabel: 'Gold',
    description: 'Acceso total a todas las funciones sin rotación de roles',
    rank: 2,
  },
};

export const ROLE_PREVIEW_OPTIONS = [
  { id: 'ADMIN_PLATINUM', label: 'Administrativo Platinum', shortLabel: 'Platinum', role: 'ADMIN', tier: 'PLATINUM' },
  { id: 'ADMIN_CORPORATE', label: 'Administrativo Corporativo', shortLabel: 'Corporativo', role: 'ADMIN', tier: 'CORPORATE' },
  { id: 'ADMIN_NORMAL', label: 'Administrativo Gold', shortLabel: 'Admin Gold', role: 'ADMIN', tier: 'NORMAL' },
  { id: 'SUPERVISOR', label: 'Supervisor', shortLabel: 'Supervisor', role: 'SUPERVISOR', tier: null },
  { id: 'EDITOR', label: 'Técnico', shortLabel: 'Técnico', role: 'EDITOR', tier: null },
  { id: 'BODEGUERO', label: 'Bodeguero', shortLabel: 'Bodeguero', role: 'BODEGUERO', tier: null },
  { id: 'VIEWER', label: 'Invitado', shortLabel: 'Invitado', role: 'VIEWER', tier: null },
];

export const WORK_TYPES = {
  PROYECTO: { id: 'PROYECTO', label: 'En proyecto', excelLabel: 'Proyecto', fixedCode: '' },
  OFICINA: { id: 'OFICINA', label: 'Oficina', excelLabel: 'Oficina', fixedCode: '005' },
  BODEGA: { id: 'BODEGA', label: 'Bodega', excelLabel: 'Bodega', fixedCode: '002' },
  VIAJE: { id: 'VIAJE', label: 'Viaje', excelLabel: 'Viaje', fixedCode: '003' },
  CURSO: { id: 'CURSO', label: 'Curso', excelLabel: 'Curso', fixedCode: '004' },
  CONGRESO: { id: 'CONGRESO', label: 'Congreso', excelLabel: 'Congreso', fixedCode: '006' },
  CASA: { id: 'CASA', label: 'En casa', excelLabel: 'En casa', fixedCode: '001' },
  CUSTOM: { id: 'CUSTOM', label: 'Personalizada', excelLabel: 'Personalizada', fixedCode: '' },
};

export const EDITABLE_BUILT_IN_WORK_TYPES = ['OFICINA', 'BODEGA', 'VIAJE', 'CURSO', 'CONGRESO', 'CASA'];
export const STANDALONE_OFICINA_PROJECT_ID = 'standalone_oficina';
export const STANDALONE_BODEGA_PROJECT_ID = 'standalone_bodega';

export const TODAY_FIXED_WORK_TYPES = ['BODEGA', 'VIAJE', 'CURSO', 'CONGRESO'];
export const PAST_WORK_TYPES = ['PROYECTO', 'BODEGA', 'VIAJE', 'CURSO', 'CONGRESO'];
export const CORPORATE_SOLO_WORK_TYPES = ['OFICINA', 'VIAJE', 'CURSO', 'CONGRESO'];
export const BODEGUERO_SOLO_WORK_TYPES = ['BODEGA', 'VIAJE', 'CURSO', 'CONGRESO'];

export function defaultWorkspaceCodeCatalog() {
  return {
    activityCodes: {},
    customActivities: [],
  };
}

export function normalizeCodeCatalog(raw) {
  const activityCodes = {};
  if (raw?.activityCodes && typeof raw.activityCodes === 'object') {
    for (const key of EDITABLE_BUILT_IN_WORK_TYPES) {
      const ov = raw.activityCodes[key];
      if (ov && typeof ov === 'object') {
        const code = String(ov.code || '').trim().slice(0, 30);
        const label = String(ov.label || '').trim().slice(0, 60);
        if (code || label) activityCodes[key] = { code, label };
      }
    }
  }
  const customActivities = Array.isArray(raw?.customActivities)
    ? raw.customActivities
        .filter((item) => item && typeof item === 'object' && String(item.label || '').trim())
        .slice(0, 30)
        .map((item, idx) => ({
          id: String(item.id || `act_${idx + 1}`).trim().slice(0, 64),
          code: String(item.code || '').trim().slice(0, 30),
          label: String(item.label || '').trim().slice(0, 60),
        }))
    : [];
  return { activityCodes, customActivities };
}

export function findCustomActivity(catalog, customActivityId) {
  const cleanId = String(customActivityId || '').trim();
  if (!cleanId) return null;
  const list = Array.isArray(catalog?.customActivities) ? catalog.customActivities : [];
  return list.find((a) => a.id === cleanId) || null;
}

export function codeForWorkType(catalog, workType, customActivityId = '') {
  const wtKey = String(workType || 'PROYECTO').trim().toUpperCase();
  if (wtKey === 'CUSTOM') {
    return String(findCustomActivity(catalog, customActivityId)?.code || '').trim();
  }
  const meta = WORK_TYPES[wtKey];
  if (!meta || !meta.fixedCode) return '';
  const ov = catalog?.activityCodes?.[wtKey]?.code;
  const cleanOv = String(ov || '').trim();
  return cleanOv || meta.fixedCode;
}

export function labelForWorkType(catalog, workType, customActivityId = '') {
  const wtKey = String(workType || 'PROYECTO').trim().toUpperCase();
  if (wtKey === 'CUSTOM') {
    const found = findCustomActivity(catalog, customActivityId);
    return String(found?.label || '').trim() || 'Personalizada';
  }
  const meta = WORK_TYPES[wtKey] || WORK_TYPES.PROYECTO;
  const ov = catalog?.activityCodes?.[wtKey]?.label;
  const cleanOv = String(ov || '').trim();
  return cleanOv || meta.excelLabel || meta.label;
}

export function pillLabelForWorkType(catalog, workType, customActivityId = '') {
  const wtKey = String(workType || 'PROYECTO').trim().toUpperCase();
  if (wtKey === 'PROYECTO') return WORK_TYPES.PROYECTO.label;
  const c = codeForWorkType(catalog, wtKey, customActivityId);
  const l = labelForWorkType(catalog, wtKey, customActivityId);
  return c ? `${c} · ${l}` : l;
}

export function resolvedCodeForRecord(rec, projectsById, catalog = null) {
  const wt = String(rec?.workType || 'PROYECTO').toUpperCase();
  const projObj = projectsById instanceof Map ? projectsById.get(rec?.projectId) : projectsById?.[rec?.projectId];
  if (wt === 'PROYECTO') {
    return String(projObj?.code || rec?.projectCode || '').trim();
  }
  return String(codeForWorkType(catalog, wt, rec?.customActivityId || '') || rec?.projectCode || projObj?.code || '').trim();
}

export function resolvedPlaceForRecord(rec, projectsById, catalog = null) {
  const wt = String(rec?.workType || 'PROYECTO').toUpperCase();
  const projObj = projectsById instanceof Map ? projectsById.get(rec?.projectId) : projectsById?.[rec?.projectId];
  if (wt === 'PROYECTO') {
    return String(projObj?.name || rec?.projectName || 'Proyecto').trim();
  }
  if (wt === 'CUSTOM') {
    return String(findCustomActivity(catalog, rec?.customActivityId || '')?.label || rec?.projectName || 'Personalizada').trim();
  }
  return labelForWorkType(catalog, wt);
}

export function isStandaloneAttendanceProjectId(projectId) {
  return projectId === STANDALONE_OFICINA_PROJECT_ID || projectId === STANDALONE_BODEGA_PROJECT_ID;
}

export function defaultAttendanceMarkingSettings() {
  return {
    showViaje: true,
    showCongreso: true,
    showCurso: true,
    showOficina: true,
    userSettings: {},
  };
}

export function normalizeAttendanceMarkingSettings(raw) {
  const userSettings = {};
  if (raw?.userSettings && typeof raw.userSettings === 'object') {
    for (const [k, v] of Object.entries(raw.userSettings)) {
      const cleanEmail = normalizeEmail(k);
      if (!cleanEmail || !v || typeof v !== 'object') continue;
      userSettings[cleanEmail] = {
        showViaje: v.showViaje !== false,
        showCongreso: v.showCongreso !== false,
        showCurso: v.showCurso !== false,
        showOficina: v.showOficina !== false,
      };
    }
  }
  return {
    showViaje: raw?.showViaje !== false,
    showCongreso: raw?.showCongreso !== false,
    showCurso: raw?.showCurso !== false,
    showOficina: raw?.showOficina !== false,
    userSettings,
  };
}

export function resolveMarkingSettingsForUser(markingSettings = defaultAttendanceMarkingSettings(), userEmail = '') {
  const s = normalizeAttendanceMarkingSettings(markingSettings);
  const cleanEmail = normalizeEmail(userEmail);
  if (cleanEmail && s.userSettings?.[cleanEmail]) {
    return s.userSettings[cleanEmail];
  }
  return {
    showViaje: s.showViaje,
    showCongreso: s.showCongreso,
    showCurso: s.showCurso,
    showOficina: s.showOficina,
  };
}

export function disableMarkingSettingsForAll(markingSettings = defaultAttendanceMarkingSettings(), emails = []) {
  const s = normalizeAttendanceMarkingSettings(markingSettings);
  const nextUsers = {};
  const allOff = { showViaje: false, showCongreso: false, showCurso: false, showOficina: false };
  for (const k of Object.keys(s.userSettings || {})) {
    const clean = normalizeEmail(k);
    if (clean) nextUsers[clean] = { ...allOff };
  }
  for (const em of emails || []) {
    const clean = normalizeEmail(em);
    if (clean) nextUsers[clean] = { ...allOff };
  }
  return {
    showViaje: false,
    showCongreso: false,
    showCurso: false,
    showOficina: false,
    userSettings: nextUsers,
  };
}

export function applyGlobalMarkingFieldSetting(markingSettings = defaultAttendanceMarkingSettings(), field, checked) {
  const s = normalizeAttendanceMarkingSettings(markingSettings);
  const val = !!checked;
  const nextUsers = {};
  for (const [k, u] of Object.entries(s.userSettings || {})) {
    nextUsers[k] = {
      ...u,
      [field]: val,
    };
  }
  return {
    ...s,
    [field]: val,
    userSettings: nextUsers,
  };
}

export function isWorkTypeEnabledBySettings(workType, markingSettings = defaultAttendanceMarkingSettings(), userEmail = '') {
  const s = resolveMarkingSettingsForUser(markingSettings, userEmail);
  const wt = String(workType || 'PROYECTO').trim().toUpperCase();
  if (wt === 'VIAJE') return s.showViaje;
  if (wt === 'CONGRESO') return s.showCongreso;
  if (wt === 'CURSO') return s.showCurso;
  if (wt === 'OFICINA') return s.showOficina;
  return true;
}

export function selectableWorkTypesFor(
  isCorporateSolo = false,
  isBodegueroSolo = false,
  includeProyecto = true,
  markingSettings = defaultAttendanceMarkingSettings(),
  userEmail = '',
  includeOficina = false
) {
  let list;
  if (isCorporateSolo) list = [...CORPORATE_SOLO_WORK_TYPES];
  else if (isBodegueroSolo) list = [...BODEGUERO_SOLO_WORK_TYPES];
  else if (includeProyecto) {
    list = includeOficina
      ? ['PROYECTO', 'OFICINA', 'BODEGA', 'VIAJE', 'CURSO', 'CONGRESO']
      : [...PAST_WORK_TYPES];
  } else {
    list = includeOficina
      ? ['OFICINA', ...TODAY_FIXED_WORK_TYPES]
      : [...TODAY_FIXED_WORK_TYPES];
  }
  return list.filter((wt) => isWorkTypeEnabledBySettings(wt, markingSettings, userEmail));
}

export function pastSelectableTypesFor(
  markingSettings = defaultAttendanceMarkingSettings(),
  userEmail = '',
  isCorporateSolo = false,
  isBodegueroSolo = false,
  includeOficina = false
) {
  const base = isCorporateSolo
    ? CORPORATE_SOLO_WORK_TYPES
    : isBodegueroSolo
    ? BODEGUERO_SOLO_WORK_TYPES
    : includeOficina
    ? ['PROYECTO', 'OFICINA', 'BODEGA', 'VIAJE', 'CURSO', 'CONGRESO']
    : PAST_WORK_TYPES;
  return base.filter((wt) => isWorkTypeEnabledBySettings(wt, markingSettings, userEmail));
}

export function allowsCrewSelectionForWorkType(workType) {
  const wt = String(workType || 'PROYECTO').trim().toUpperCase();
  return wt === 'PROYECTO' || wt === 'CUSTOM';
}

export function policyProjectKeyForRecord(rec) {
  const wt = String(rec?.workType || 'PROYECTO').toUpperCase();
  if (wt === 'BODEGA') return STANDALONE_BODEGA_PROJECT_ID;
  if (wt === 'OFICINA') return STANDALONE_OFICINA_PROJECT_ID;
  return rec?.projectId || '';
}

export function createStandaloneAttendanceProject({
  isCorporate = true,
  ownerId = '',
  ownerEmail = '',
  adminEmails = [],
  adminTiers = {},
  codeCatalog = null,
} = {}) {
  const id = isCorporate ? STANDALONE_OFICINA_PROJECT_ID : STANDALONE_BODEGA_PROJECT_ID;
  const wtKey = isCorporate ? 'OFICINA' : 'BODEGA';
  const cleanOwnerEmail = normalizeEmail(ownerEmail);
  const rawAdmins = [...new Set((adminEmails || []).map(normalizeEmail).filter(Boolean))];
  const mergedAdmins =
    cleanOwnerEmail && !rawAdmins.includes(cleanOwnerEmail)
      ? rawAdmins.slice(0, 29)
      : rawAdmins.slice(0, 30);
  const memberEmails = [...new Set([cleanOwnerEmail, ...mergedAdmins].filter(Boolean))].slice(0, 30);
  const editorEmails = cleanOwnerEmail
    ? [cleanOwnerEmail, ...mergedAdmins.filter((e) => e !== cleanOwnerEmail)].slice(0, 30)
    : memberEmails;
  const cappedTiers = {};
  for (const [k, v] of Object.entries(adminTiers || {}).slice(0, 30)) {
    const cleanKey = normalizeEmail(k);
    if (cleanKey) cappedTiers[cleanKey] = v;
  }
  return {
    id,
    ownerId: String(ownerId || '').trim(),
    ownerEmail: cleanOwnerEmail,
    name: labelForWorkType(codeCatalog, wtKey),
    code: codeForWorkType(codeCatalog, wtKey),
    siteName: isCorporate ? 'Administración Central' : 'Bodega Central',
    projectType: 'POLIPASTO',
    memberEmails,
    editorEmails,
    adminEmails: mergedAdmins,
    adminTiers: cappedTiers,
    bodegueroEmails: [],
    supervisorEmails: [],
    deleted: false,
  };
}

export const MODALITIES = {
  NORMAL: { id: 'NORMAL', label: 'Normal' },
  STANDBY: { id: 'STANDBY', label: 'Standby' },
};

export const APPROVAL_TYPES = {
  ENTRY: { id: 'ENTRY', label: 'Registro de ingreso', requiresAdminOnly: true },
  MANUAL_ENTRY: { id: 'MANUAL_ENTRY', label: 'Hora de ingreso manual', requiresAdminOnly: true },
  PAST_DATE: { id: 'PAST_DATE', label: 'Registro de fecha anterior', requiresAdminOnly: true },
  EDIT_ATTENDANCE: { id: 'EDIT_ATTENDANCE', label: 'Edición de asistencia marcada', requiresAdminOnly: true },
  DELETE_ATTENDANCE: { id: 'DELETE_ATTENDANCE', label: 'Eliminación de asistencia marcada', requiresAdminOnly: true },
};

export const APPROVAL_STATUS = {
  PENDING: { id: 'PENDING', label: 'Pendiente' },
  APPROVED: { id: 'APPROVED', label: 'Aprobada' },
  REJECTED: { id: 'REJECTED', label: 'Rechazada' },
};

export const APPROVAL_RESOLUTION_STATUS = {
  RESOLVED: 'RESOLVED',
  ALREADY_RESOLVED: 'ALREADY_RESOLVED',
};

export const PENDING_APPROVAL_QUEUE_KEY = 'avance_wtg_pending_approval_queue_v1';

export function getPendingApprovalQueue() {
  try {
    if (typeof localStorage === 'undefined') return [];
    const parsed = JSON.parse(localStorage.getItem(PENDING_APPROVAL_QUEUE_KEY) || '[]');
    return Array.isArray(parsed)
      ? parsed.filter((item) => item && typeof item.requestId === 'string' && typeof item.projectId === 'string')
      : [];
  } catch {
    return [];
  }
}

export function writePendingApprovalQueue(queue) {
  try {
    if (typeof localStorage === 'undefined') return;
    const clean = (Array.isArray(queue) ? queue : []).slice(-100);
    localStorage.setItem(PENDING_APPROVAL_QUEUE_KEY, JSON.stringify(clean));
  } catch {}
}

export function enqueuePendingApprovalAction(item) {
  if (!item?.requestId || !item?.projectId) return getPendingApprovalQueue();
  const cur = getPendingApprovalQueue().filter(
    (x) => !(x.requestId === item.requestId && x.projectId === item.projectId)
  );
  cur.push({
    requestId: String(item.requestId),
    projectId: String(item.projectId),
    projectName: String(item.projectName || ''),
    action: String(item.action || 'APPROVE').toUpperCase() === 'REJECT' ? 'REJECT' : 'APPROVE',
    reason: String(item.reason || '').slice(0, 150),
    queuedAtMillis: Number(item.queuedAtMillis || Date.now()),
    actorEmail: normalizeEmail(item.actorEmail || ''),
    actorName: String(item.actorName || ''),
  });
  writePendingApprovalQueue(cur);
  return cur;
}

export function removePendingApprovalAction(requestId, projectId) {
  const cur = getPendingApprovalQueue().filter(
    (x) => !(x.requestId === requestId && x.projectId === projectId)
  );
  writePendingApprovalQueue(cur);
  return cur;
}

export function pendingApprovalQueueKeySet(queue = getPendingApprovalQueue()) {
  return new Set((queue || []).map((q) => `${q.projectId}_${q.requestId}`));
}

export function resolveQueuedApprovalCollision(queueItem, liveReq) {
  if (!liveReq) {
    return {
      status: APPROVAL_RESOLUTION_STATUS.ALREADY_RESOLVED,
      shouldWrite: false,
      existingStatus: 'MISSING',
      resolvedByEmail: '',
      resolvedByName: '',
    };
  }
  const status = String(liveReq.status || 'PENDING').trim().toUpperCase();
  if (status !== 'PENDING') {
    return {
      status: APPROVAL_RESOLUTION_STATUS.ALREADY_RESOLVED,
      shouldWrite: false,
      existingStatus: status,
      resolvedByEmail: normalizeEmail(liveReq.resolvedByEmail || ''),
      resolvedByName: String(liveReq.resolvedByName || liveReq.resolvedByEmail || '').trim(),
    };
  }
  return {
    status: APPROVAL_RESOLUTION_STATUS.RESOLVED,
    shouldWrite: true,
    existingStatus: 'PENDING',
    action: String(queueItem?.action || 'APPROVE').toUpperCase() === 'REJECT' ? 'REJECT' : 'APPROVE',
  };
}

export const DEFAULT_CLEANING_PARTS = [
  'Pala A', 'Pala B', 'Pala C',
  'Nacelle Lado Superior', 'Nacelle Lado Derecho', 'Nacelle Lado Izquierdo',
  'Nacelle Lado inferior', 'Nacelle Lado Trasero', 'Hub', 'Torre',
];

export const DEFAULT_REPAIR_STAGES = [
  'Inspección y lijado',
  'Laminado estructural',
  'Masilla y perfilado',
  'Pintura / Gelcoat',
];

export function normalizeEmail(email) {
  return String(email || '').trim().toLowerCase();
}

export function normalizeUserCode(raw) {
  return String(raw || '').trim().toUpperCase().slice(0, 30);
}

export function resolveWorkerProfileForIdentity(
  workerProfiles = [],
  email = '',
  userCode = '',
  uid = '',
) {
  const cleanCode = normalizeUserCode(userCode);
  const cleanEmail = normalizeEmail(email);
  const cleanUid = String(uid || '').trim();
  if (cleanCode) {
    const byCode = (workerProfiles || []).find((w) => normalizeUserCode(w?.userCode) === cleanCode);
    if (byCode) return byCode;
  }
  if (cleanEmail) {
    const byEmail = (workerProfiles || []).find((w) => normalizeEmail(w?.email) === cleanEmail);
    if (byEmail) return byEmail;
  }
  if (cleanUid) {
    const byUidEmail = (workerProfiles || []).find(
      (w) => normalizeEmail(w?.email) === cleanUid.toLowerCase(),
    );
    if (byUidEmail) return byUidEmail;
  }
  return null;
}

export function resolveCanonicalPersonKey(
  userId = '',
  email = '',
  userCode = '',
  workerProfiles = [],
) {
  const matched = resolveWorkerProfileForIdentity(workerProfiles, email, userCode, userId);
  const matchedEmail = normalizeEmail(matched?.email);
  if (matchedEmail) return matchedEmail;
  const cleanCode = normalizeUserCode(userCode);
  if (cleanCode) return `code:${cleanCode}`;
  const cleanEmail = normalizeEmail(email);
  if (cleanEmail) return cleanEmail;
  return String(userId || '').trim();
}

export function clampModalityForWorkType(workType, modality) {
  if (String(workType || '').toUpperCase() === 'PROYECTO') {
    return String(modality || '').toUpperCase() === 'STANDBY' ? 'STANDBY' : 'NORMAL';
  }
  return 'NORMAL';
}

export function resolveRoleLabel(role) {
  return COLLABORATOR_ROLES[role]?.shortLabel || 'Invitado';
}

export function resolveConciseCargoLabel(email, projectAssignments = [], workerProfiles = []) {
  const clean = normalizeEmail(email);
  const ficha = (workerProfiles || []).find((w) => normalizeEmail(w.email) === clean) || null;
  const adminAssignments = (projectAssignments || []).filter(
    ({ role }) => role === 'OWNER' || role === 'ADMIN'
  );
  if (adminAssignments.length > 0) {
    const tiers = adminAssignments.map(({ project, role }) => {
      if (role === 'OWNER' || normalizeEmail(project?.ownerEmail) === clean) return 'PLATINUM';
      return adminTierForEmail(project, clean) || 'NORMAL';
    });
    const hasApproverAdmin = tiers.some((t) => t === 'PLATINUM' || t === 'NORMAL');
    if (hasApproverAdmin) return 'Administrativo';
    if (ficha && (ficha.role === 'ADMIN' || ficha.role === 'OWNER') && ficha.adminTier && ficha.adminTier !== 'CORPORATE') {
      return 'Administrativo';
    }
    return 'Corporativo';
  }
  if ((projectAssignments || []).some((a) => a.role === 'SUPERVISOR')) return 'Supervisor';
  if ((projectAssignments || []).some((a) => a.role === 'BODEGUERO')) return 'Bodeguero';
  if ((projectAssignments || []).some((a) => a.role === 'EDITOR')) return 'Técnico';
  if (ficha) {
    if ((ficha.role === 'ADMIN' || ficha.role === 'OWNER') && ficha.adminTier === 'CORPORATE') {
      return 'Corporativo';
    }
    if (ficha.role === 'ADMIN' || ficha.role === 'OWNER') return 'Administrativo';
    return COLLABORATOR_ROLES[ficha.role]?.shortLabel || 'Invitado';
  }
  return 'Invitado';
}

export function isProjectAdmin(project, emailLower, uid) {
  if (!project) return false;
  if (uid && project.ownerId === uid) return true;
  if (emailLower && normalizeEmail(project.ownerEmail) === emailLower) return true;
  return Array.isArray(project.adminEmails) && project.adminEmails.some((e) => normalizeEmail(e) === emailLower);
}

export function isProjectSupervisor(project, emailLower) {
  return Array.isArray(project?.supervisorEmails) && project.supervisorEmails.some((e) => normalizeEmail(e) === emailLower);
}

export function isProjectBodeguero(project, emailLower) {
  return Array.isArray(project?.bodegueroEmails) && project.bodegueroEmails.some((e) => normalizeEmail(e) === emailLower);
}

export function isProjectEditor(project, emailLower, uid) {
  return (
    isProjectAdmin(project, emailLower, uid) ||
    isProjectSupervisor(project, emailLower) ||
    isProjectBodeguero(project, emailLower) ||
    (Array.isArray(project?.editorEmails) && project.editorEmails.some((e) => normalizeEmail(e) === emailLower))
  );
}

export function adminTierForEmail(project, emailLower) {
  const clean = normalizeEmail(emailLower);
  if (!clean || !project) return null;
  const tiers = project.adminTiers || {};
  for (const [k, v] of Object.entries(tiers)) {
    if (normalizeEmail(k) === clean && v) {
      return ADMIN_TIERS[String(v).toUpperCase()] ? String(v).toUpperCase() : 'NORMAL';
    }
  }
  if (normalizeEmail(project.ownerEmail) === clean) return 'PLATINUM';
  if ((project.adminEmails || []).some((e) => normalizeEmail(e) === clean)) return 'NORMAL';
  return null;
}

export function roleForProject(project, emailLower, uid) {
  if (!project) return 'VIEWER';
  if ((uid && project.ownerId === uid) || normalizeEmail(project.ownerEmail) === emailLower) return 'OWNER';
  if ((project.adminEmails || []).some((e) => normalizeEmail(e) === emailLower)) return 'ADMIN';
  if (isProjectSupervisor(project, emailLower)) return 'SUPERVISOR';
  if (isProjectBodeguero(project, emailLower)) return 'BODEGUERO';
  if ((project.editorEmails || []).some((e) => normalizeEmail(e) === emailLower)) return 'EDITOR';
  return 'VIEWER';
}

export function resolvedAdminEmails(project) {
  if (!project) return [];
  const base =
    Array.isArray(project.adminEmails) && project.adminEmails.length > 0
      ? project.adminEmails
      : project.ownerEmail
      ? [project.ownerEmail]
      : [];
  return [...new Set([...base, project.ownerEmail].map(normalizeEmail).filter(Boolean))];
}

export function computeRealAdminTier(projects, workerProfiles, emailLower, uid) {
  const active = (projects || []).filter((p) => !p.deleted);
  const adminProjs = active.filter((p) => isProjectAdmin(p, emailLower, uid));
  const ficha = emailLower
    ? (workerProfiles || []).find((w) => normalizeEmail(w.email) === emailLower) || null
    : null;
  const fichaTier =
    ficha && (ficha.role === 'ADMIN' || ficha.role === 'OWNER')
      ? ADMIN_TIERS[String(ficha.adminTier || '').toUpperCase()]
        ? String(ficha.adminTier).toUpperCase()
        : 'NORMAL'
      : null;
  if (adminProjs.length === 0) {
    return fichaTier;
  }
  if (adminProjs.some((p) => (uid && p.ownerId === uid) || normalizeEmail(p.ownerEmail) === emailLower)) {
    return 'PLATINUM';
  }
  const projectTiers = adminProjs.map((p) => adminTierForEmail(p, emailLower)).filter(Boolean);
  if (projectTiers.includes('PLATINUM')) {
    return 'PLATINUM';
  }
  if (fichaTier === 'CORPORATE') {
    return 'CORPORATE';
  }
  if (projectTiers.length > 0) {
    return projectTiers.sort((a, b) => (ADMIN_TIERS[b]?.rank || 0) - (ADMIN_TIERS[a]?.rank || 0))[0];
  }
  return fichaTier || 'NORMAL';
}

export function computeEffectiveCapabilities(
  projects,
  workerProfiles,
  emailLower,
  uid,
  activePreviewId,
  extra = {}
) {
  const {
    projectsLoaded = true,
    workerProfilesLoaded = true,
    backups = [],
    hasProjectLoadError = false,
    workspaceAdmins = null,
  } = extra || {};
  const active = (projects || []).filter((p) => !p.deleted);
  const selfFicha = emailLower
    ? (workerProfiles || []).find((w) => normalizeEmail(w.email) === emailLower) || null
    : null;
  const hasSelfFicha = !!selfFicha;
  const isWorkspaceLoading = !projectsLoaded || !workerProfilesLoaded;
  const hasWorkspaceAccess =
    hasProjectLoadError || (projects || []).length > 0 || (backups || []).length > 0 || hasSelfFicha;

  const realTier = computeRealAdminTier(active, workerProfiles, emailLower, uid);
  const realIsAdmin =
    active.some((p) => isProjectAdmin(p, emailLower, uid)) || realTier !== null;
  const isRealPlatinum = realTier === 'PLATINUM';
  const activePreview = isRealPlatinum
    ? ROLE_PREVIEW_OPTIONS.find((o) => o.id === activePreviewId) || null
    : null;
  const realIsSupervisor =
    active.some((p) => isProjectSupervisor(p, emailLower)) || selfFicha?.role === 'SUPERVISOR';
  const realIsTemporaryBodeguero = !!selfFicha?.temporaryWarehouseKeeper;
  const realIsOfficialBodeguero =
    selfFicha?.role === 'BODEGUERO' ||
    (active.some((p) => isProjectBodeguero(p, emailLower)) &&
      selfFicha?.role !== 'EDITOR' &&
      selfFicha?.role !== 'VIEWER');
  const realIsBodeguero =
    active.some((p) => isProjectBodeguero(p, emailLower)) ||
    realIsOfficialBodeguero ||
    realIsTemporaryBodeguero;

  const effectiveAdmin = activePreview ? activePreview.role === 'ADMIN' || activePreview.role === 'OWNER' : realIsAdmin;
  const effectiveSupervisor = activePreview ? activePreview.role === 'SUPERVISOR' : realIsSupervisor;
  const effectiveBodeguero = activePreview ? activePreview.role === 'BODEGUERO' : realIsBodeguero;
  const effectiveTier = activePreview ? activePreview.tier : realTier;

  const isCorporateSolo = effectiveTier === 'CORPORATE';
  const isOfficialBodeguero = activePreview ? activePreview.role === 'BODEGUERO' : realIsOfficialBodeguero;
  const isTemporaryBodeguero = activePreview ? false : realIsTemporaryBodeguero;
  const isOfficialBodegueroOnly =
    isOfficialBodeguero && !effectiveAdmin && !effectiveSupervisor && !isTemporaryBodeguero;
  const isBodegueroSolo = isOfficialBodeguero && !effectiveAdmin && !effectiveSupervisor;
  const isSoloRestrictedAttendance = isCorporateSolo || isBodegueroSolo;

  const disabledApproverSet = new Set(
    (workspaceAdmins?.disabledAttendanceApproverEmails || []).map(normalizeEmail).filter(Boolean)
  );
  const realCanApproveAttendance =
    realIsAdmin &&
    realTier !== 'CORPORATE' &&
    selfFicha?.canApproveAttendance !== false &&
    (!emailLower || !disabledApproverSet.has(emailLower));
  const canApproveAttendance = activePreview
    ? (activePreview.role === 'ADMIN' || activePreview.role === 'OWNER') &&
      activePreview.tier !== 'CORPORATE'
    : realCanApproveAttendance;

  const hasBodegaNavTab = hasWorkspaceAccess && (isBodegueroSolo || (isCorporateSolo && effectiveBodeguero));
  const canSeeProjectsTab = hasWorkspaceAccess && effectiveTier !== 'CORPORATE' && !isBodegueroSolo;
  const isNonCorporateAdmin = effectiveAdmin && effectiveTier !== 'CORPORATE';
  const canManageWorkerProfiles = isNonCorporateAdmin;
  const canApproveAllAttendanceRequests = isNonCorporateAdmin && canApproveAttendance;
  const canApproveSupervisorInbox = isNonCorporateAdmin && canApproveAttendance;

  return {
    isWorkspaceLoading,
    hasWorkspaceAccess,
    selfFicha,
    isRealPlatinum,
    realAdminTier: realTier,
    activePreview,
    isPreviewActive: isRealPlatinum && !!activePreview,
    canRotateRoles: isRealPlatinum,
    isAnyAdminReal: realIsAdmin,
    isAnyAdminEffective: effectiveAdmin,
    isAnySupervisorEffective: effectiveSupervisor,
    isBodegueroEffective: effectiveBodeguero,
    isTemporaryBodeguero,
    isOfficialBodeguero,
    isOfficialBodegueroOnly,
    effectiveAdminTier: effectiveTier,
    isCorporateSolo,
    isBodegueroSolo,
    isSoloRestrictedAttendance,
    hasBodegaNavTab,
    isPlatinumEffective: effectiveTier === 'PLATINUM',
    isNonCorporateAdmin,
    canApproveAttendance,
    canSeeProjectsTab,
    canApproveAllAttendanceRequests,
    canManageWorkerProfiles,
    canApproveSupervisorInbox,
    statusLabel: activePreview
      ? `Vista previa: ${activePreview.label}`
      : isTemporaryBodeguero && !isOfficialBodeguero
      ? isCorporateSolo
        ? 'Corporativo · Bodeguero temp.'
        : realTier
        ? `${ADMIN_TIERS[realTier]?.shortLabel || 'Admin'} · Bodeguero temp.`
        : effectiveSupervisor
        ? 'Supervisor · Bodeguero temp.'
        : `${COLLABORATOR_ROLES[selfFicha?.role]?.shortLabel || 'Usuario'} · Bodeguero temp.`
      : realTier
      ? ADMIN_TIERS[realTier]?.label || ''
      : effectiveSupervisor
      ? 'Supervisor'
      : isBodegueroSolo
      ? 'Bodeguero'
      : selfFicha?.role
      ? COLLABORATOR_ROLES[selfFicha.role]?.shortLabel || ''
      : '',
  };
}

export function effectiveRoleForProject(project, capabilities, emailLower, uid) {
  if (capabilities?.activePreview) return capabilities.activePreview.role;
  return roleForProject(project, emailLower, uid);
}

export function effectiveIsApproverAdmin(project, capabilities, emailLower, uid) {
  if (!project) return false;
  if (capabilities?.activePreview) {
    return (
      (capabilities.activePreview.role === 'ADMIN' || capabilities.activePreview.role === 'OWNER') &&
      capabilities.activePreview.tier !== 'CORPORATE'
    );
  }
  if (capabilities && capabilities.canApproveAttendance === false) return false;
  return isProjectAdmin(project, emailLower, uid) && adminTierForEmail(project, emailLower) !== 'CORPORATE';
}

export function effectiveIsSupervisor(project, capabilities, emailLower) {
  if (!project) return false;
  if (capabilities?.activePreview) {
    return capabilities.activePreview.role === 'SUPERVISOR';
  }
  return isProjectSupervisor(project, emailLower);
}

export function attendanceDocId(emailOrKey, dateKey) {
  const clean = normalizeEmail(emailOrKey)
    .replace(/@/g, '_at_')
    .replace(/[^a-z0-9_-]/g, '_')
    .slice(0, 90) || 'member';
  return `${clean}_${dateKey}`;
}

export function attendanceMemberKeyId(emailOrKey) {
  const clean = normalizeEmail(emailOrKey)
    .replace(/@/g, '_at_')
    .replace(/[^a-z0-9_-]/g, '_')
    .slice(0, 90) || 'member';
  return `member_${clean}`;
}

export function workerProfileDocId(emailOrName) {
  const clean = normalizeEmail(emailOrName)
    .replace(/@/g, '_at_')
    .replace(/[^a-z0-9_-]/g, '_')
    .slice(0, 90) || 'perfil';
  return `wp_${clean}`;
}

export function normalizeTimeHhMm(raw) {
  const clean = String(raw || '').trim();
  if (!clean) return '';
  const parts = clean.split(':');
  if (parts.length !== 2 && parts.length !== 3) return '';
  const h = Number(parts[0]);
  const m = Number(parts[1]);
  if (!Number.isInteger(h) || !Number.isInteger(m) || h < 0 || h > 23 || m < 0 || m > 59) return '';
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

export function parseTimeToMinutes(hhmm) {
  const norm = normalizeTimeHhMm(hhmm);
  if (!norm) return null;
  const [h, m] = norm.split(':').map(Number);
  return h * 60 + m;
}

export function calculateShiftMinutes(entryTime, exitTime, _hasLunch = false) {
  const start = parseTimeToMinutes(entryTime);
  const end = parseTimeToMinutes(exitTime);
  if (start == null || end == null) return 0;
  return Math.max(0, end - start);
}

export function formatLunchWindow(lunchTime) {
  const start = parseTimeToMinutes(lunchTime);
  if (start == null) return '';
  const end = (start + 60) % (24 * 60);
  const pad = (n) => String(n).padStart(2, '0');
  return `${pad(Math.floor(start / 60))}:${pad(start % 60)} - ${pad(Math.floor(end / 60))}:${pad(end % 60)} (1h)`;
}

export function formatDurationMinutes(totalMinutes) {
  const m = Math.max(0, Math.round(totalMinutes || 0));
  if (m <= 0) return '0h 00m';
  const h = Math.floor(m / 60);
  const rem = m % 60;
  return `${h}h ${String(rem).padStart(2, '0')}m`;
}

export function formatHoursDecimal(totalMinutes) {
  return `${(Math.max(0, totalMinutes || 0) / 60).toFixed(2)} h`;
}

export function currentTodayDateKey(now = new Date()) {
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function formatDisplayDate(dateKey) {
  const parts = String(dateKey || '').split('-');
  if (parts.length !== 3) return dateKey || '';
  return `${parts[2]}/${parts[1]}/${parts[0]}`;
}

const MONTHS_ES_TITLES = [
  'Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio',
  'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre',
];

export function formatMonthTitleEs(monthKey) {
  const [yStr, mStr] = String(monthKey || '').split('-');
  const y = Number(yStr);
  const m = Number(mStr);
  if (!y || !m || m < 1 || m > 12) return monthKey || '';
  return `${MONTHS_ES_TITLES[m - 1]} ${y}`;
}

export function formatExcelDateDash(displayDate, dateKey = '') {
  const cleanKey = String(dateKey || '').trim();
  const keyParts = cleanKey.split('-');
  if (keyParts.length === 3 && keyParts[0].length === 4) {
    return `${keyParts[2].padStart(2, '0')}-${keyParts[1].padStart(2, '0')}-${keyParts[0]}`;
  }
  const cleanDisplay = String(displayDate || '').trim();
  if (cleanDisplay) return cleanDisplay.replace(/\//g, '-');
  return '';
}

export function formatExcelTimeNoLeadingZero(raw) {
  const clean = String(raw || '').trim();
  if (!clean || !clean.includes(':')) return '0:00';
  const parts = clean.split(':');
  const h = Number(parts[0]);
  const m = Number(parts[1]);
  if (!Number.isInteger(h) || !Number.isInteger(m) || h < 0 || h > 23 || m < 0 || m > 59) return '0:00';
  return `${h}:${String(m).padStart(2, '0')}`;
}

export function currentTimeHhMm(now = new Date()) {
  return `${String(now.getHours()).padStart(2, '0')}:${String(now.getMinutes()).padStart(2, '0')}`;
}

export function netMinutesFromGrossSpan(grossMinutes) {
  return Math.max(0, Math.round(grossMinutes || 0));
}

export function defaultOvertimePolicy() {
  return {
    useDailySchedule: true,
    weeklyStandardHours: 45,
    monMinutes: 600,
    tueMinutes: 600,
    wedMinutes: 600,
    thuMinutes: 600,
    friMinutes: 300,
    satMinutes: 0,
    sunMinutes: 0,
    monWindow: '08:00-18:00',
    tueWindow: '08:00-18:00',
    wedWindow: '08:00-18:00',
    thuWindow: '08:00-18:00',
    friWindow: '08:00-13:00',
    satWindow: '',
    sunWindow: '',
    saturday50: true,
    sunday50: true,
    saturday100: false,
    sunday100: false,
    holiday100: true,
  };
}

export function normalizePolicy(policy) {
  return { ...defaultOvertimePolicy(), ...(policy || {}) };
}

export function parseScheduleWindow(windowStr) {
  const parts = String(windowStr || '').trim().split('-');
  if (parts.length !== 2) return null;
  const s = parseTimeToMinutes(parts[0]);
  const e = parseTimeToMinutes(parts[1]);
  if (s == null || e == null || e <= s) return null;
  return [s, e];
}

export function getDayOfWeekFromDateKey(dateKey) {
  const [y, m, d] = String(dateKey || '').split('-').map(Number);
  if (!y || !m || !d) return null;
  return new Date(y, m - 1, d).getDay(); // 0=Sun..6=Sat
}

function windowAndMinutesForJsDay(policy, jsDay) {
  switch (jsDay) {
    case 1: return { win: policy.monWindow, min: policy.monMinutes };
    case 2: return { win: policy.tueWindow, min: policy.tueMinutes };
    case 3: return { win: policy.wedWindow, min: policy.wedMinutes };
    case 4: return { win: policy.thuWindow, min: policy.thuMinutes };
    case 5: return { win: policy.friWindow, min: policy.friMinutes };
    case 6: return { win: policy.satWindow, min: policy.satMinutes };
    case 0: return { win: policy.sunWindow, min: policy.sunMinutes };
    default: return { win: '', min: 0 };
  }
}

export function effectiveDailyMinutesForPolicy(policy, jsDay) {
  const { win, min } = windowAndMinutesForJsDay(policy, jsDay);
  const parsed = parseScheduleWindow(win);
  if (parsed) return netMinutesFromGrossSpan(parsed[1] - parsed[0]);
  return Math.max(0, min || 0);
}

export function configuredWeeklyScheduleMinutes(policy) {
  const pol = normalizePolicy(policy);
  let total = [1, 2, 3, 4, 5].reduce((acc, d) => acc + effectiveDailyMinutesForPolicy(pol, d), 0);
  if (!pol.saturday50 && !pol.saturday100) total += effectiveDailyMinutesForPolicy(pol, 6);
  if (!pol.sunday50 && !pol.sunday100) total += effectiveDailyMinutesForPolicy(pol, 0);
  return total;
}

export function isoWeekKeyForDate(dateKey) {
  const [y, m, d] = String(dateKey || '').split('-').map(Number);
  if (!y || !m || !d) return dateKey;
  const dt = new Date(y, m - 1, d);
  const dow = dt.getDay();
  const diff = (dow + 6) % 7; // Mon=0..Sun=6
  dt.setDate(dt.getDate() - diff);
  return currentTodayDateKey(dt);
}

export function recordDurationMinutes(rec) {
  if ((rec?.workType || 'PROYECTO') === 'CASA') return 0;
  const hasLunch = !!parseTimeToMinutes(rec?.lunchTime);
  return calculateShiftMinutes(rec?.entryTime, rec?.exitTime, hasLunch);
}

export function isRecord100PercentDay(rec, policy) {
  if ((rec?.workType || 'PROYECTO') === 'CASA') return false;
  if (rec?.holiday && policy.holiday100) return true;
  const dow = getDayOfWeekFromDateKey(rec?.dateKey);
  if (dow === 6) return !!policy.saturday100;
  if (dow === 0) return !!policy.sunday100;
  return false;
}

export function isRecordFull50PercentDay(rec, policy) {
  if ((rec?.workType || 'PROYECTO') === 'CASA') return false;
  if (isRecord100PercentDay(rec, policy)) return false;
  const dow = getDayOfWeekFromDateKey(rec?.dateKey);
  if (dow === 6) return !!policy.saturday50;
  if (dow === 0) return !!policy.sunday50;
  return false;
}

export function computeRecordOvertimeMap(
  allRecords,
  defaultPolicy = defaultOvertimePolicy(),
  policyByProject = {},
  workerProfiles = [],
) {
  const result = {};
  const byPerson = new Map();
  for (const rec of allRecords || []) {
    const wt = rec.workType || 'PROYECTO';
    const mins = recordDurationMinutes(rec);
    if (mins <= 0 || wt === 'CASA') continue;
    const key = resolveCanonicalPersonKey(rec.userId, rec.userEmail, rec.userCode, workerProfiles) || 'member';
    if (!byPerson.has(key)) byPerson.set(key, []);
    byPerson.get(key).push(rec);
  }

  for (const personRecs of byPerson.values()) {
    const remainingDaily = {};
    const remainingWeekly = {};
    const ordered = [...personRecs].sort((a, b) =>
      String(a.dateKey).localeCompare(String(b.dateKey)) ||
      String(a.entryTime).localeCompare(String(b.entryTime)) ||
      String(a.projectId).localeCompare(String(b.projectId))
    );
    for (const rec of ordered) {
      const pKey = policyProjectKeyForRecord(rec);
      const recPolicy = normalizePolicy(policyByProject[pKey] || policyByProject[rec.projectId] || defaultPolicy);
      const mins = recordDurationMinutes(rec);
      const wt = rec.workType || 'PROYECTO';
      const mod = clampModalityForWorkType(wt, rec.modality);
      let breakdown;
      if (mod === 'STANDBY' && wt === 'PROYECTO') {
        breakdown = { normalMinutes: 0, overtime50Minutes: 0, overtime100Minutes: 0, standbyMinutes: mins };
      } else if (isRecord100PercentDay(rec, recPolicy)) {
        breakdown = { normalMinutes: 0, overtime50Minutes: 0, overtime100Minutes: mins, standbyMinutes: 0 };
      } else if (isRecordFull50PercentDay(rec, recPolicy)) {
        breakdown = { normalMinutes: 0, overtime50Minutes: mins, overtime100Minutes: 0, standbyMinutes: 0 };
      } else if (recPolicy.useDailySchedule) {
        const dow = getDayOfWeekFromDateKey(rec.dateKey);
        const { win } = dow != null ? windowAndMinutesForJsDay(recPolicy, dow) : { win: '' };
        const parsedWin = parseScheduleWindow(win);
        const entryMin = parseTimeToMinutes(rec.entryTime);
        const exitMin = parseTimeToMinutes(rec.exitTime);
        if (!(rec.dateKey in remainingDaily)) {
          remainingDaily[rec.dateKey] = dow != null ? Math.min(1440, effectiveDailyMinutesForPolicy(recPolicy, dow)) : 0;
        }
        const rem = remainingDaily[rec.dateKey];
        let eligible = mins;
        let preShiftGrace = 0;
        if (parsedWin && entryMin != null && exitMin != null && exitMin > entryMin) {
          if (entryMin < parsedWin[0] && parsedWin[0] - entryMin <= 15) {
            preShiftGrace = parsedWin[0] - entryMin;
          }
          const effectiveStart = parsedWin[0] - preShiftGrace;
          const rawInside = Math.max(0, Math.min(exitMin, parsedWin[1]) - Math.max(entryMin, effectiveStart));
          eligible = Math.min(mins, rawInside);
        }
        const dayAllowance = Math.min(1440, Math.max(0, rem + preShiftGrace));
        const normal = Math.min(eligible, dayAllowance);
        const extra50 = Math.max(0, mins - normal);
        const extraFromBonus = Math.max(0, normal - rem);
        remainingDaily[rec.dateKey] = Math.max(0, rem - (normal - extraFromBonus));
        breakdown = { normalMinutes: normal, overtime50Minutes: extra50, overtime100Minutes: 0, standbyMinutes: 0 };
      } else {
        const wk = isoWeekKeyForDate(rec.dateKey);
        if (!(wk in remainingWeekly)) {
          remainingWeekly[wk] = Math.max(1, Math.min(80, recPolicy.weeklyStandardHours || 45)) * 60;
        }
        const rem = remainingWeekly[wk];
        const normal = Math.min(mins, rem);
        const extra50 = Math.max(0, mins - normal);
        remainingWeekly[wk] = Math.max(0, rem - normal);
        breakdown = { normalMinutes: normal, overtime50Minutes: extra50, overtime100Minutes: 0, standbyMinutes: 0 };
      }
      result[`${rec.projectId}_${rec.id}`] = breakdown;
    }
  }
  return result;
}

export function cutoffDayForMonth(monthKey, asOfDateKey = currentTodayDateKey()) {
  const [y, m] = String(monthKey || '').split('-').map(Number);
  if (!y || !m || m < 1 || m > 12) return 0;
  const maxDay = new Date(y, m, 0).getDate();
  const asOfMonth = asOfDateKey.slice(0, 7);
  if (monthKey < asOfMonth) return maxDay;
  if (monthKey > asOfMonth) return 0;
  const asOfDay = Number(asOfDateKey.split('-')[2]) || maxDay;
  return Math.max(1, Math.min(maxDay, asOfDay));
}

export function resolveDominantDisplacedProject(userRecordsInMonth = [], projects = [], fallbackUserRecords = []) {
  const projectsById = projects instanceof Map
    ? projects
    : new Map((projects || []).map((p) => [p.id, p]));
  const pickDominantFrom = (recs) => {
    const projectRecs = (recs || []).filter(
      (r) =>
        (r.workType || 'PROYECTO') === 'PROYECTO' &&
        !String(r.id || '').startsWith('auto_') &&
        r.projectId &&
        (!!r.entryTime || !!r.exitTime)
    );
    if (projectRecs.length === 0) return null;
    const byProj = new Map();
    for (const r of projectRecs) {
      if (!byProj.has(r.projectId)) byProj.set(r.projectId, []);
      byProj.get(r.projectId).push(r);
    }
    const entries = [...byProj.entries()].sort((a, b) => {
      if (b[1].length !== a[1].length) return b[1].length - a[1].length;
      const maxDateA = a[1].reduce((mx, x) => (String(x.dateKey || '') > mx ? String(x.dateKey || '') : mx), '');
      const maxDateB = b[1].reduce((mx, x) => (String(x.dateKey || '') > mx ? String(x.dateKey || '') : mx), '');
      return maxDateB.localeCompare(maxDateA);
    });
    for (const [pid] of entries) {
      const p = projectsById.get(pid);
      if (p) return p;
    }
    return null;
  };
  const monthProj = pickDominantFrom(userRecordsInMonth);
  const chosen = monthProj || pickDominantFrom(fallbackUserRecords);
  return chosen && chosen.displaced && !chosen.deleted ? chosen : null;
}

const ISO_DATE_KEY_RE = /^\d{4}-\d{2}-\d{2}$/;

export function sanitizeIsoDateKey(raw) {
  const clean = String(raw || '').trim();
  return ISO_DATE_KEY_RE.test(clean) ? clean : '';
}

export function formatIsoDateShortDisplay(dateKey) {
  const clean = sanitizeIsoDateKey(dateKey);
  if (!clean) return '';
  const [y, m, d] = clean.split('-');
  return `${d}/${m}/${y}`;
}

export function resolveProjectMemberDateWindow(project, workerProfile = null) {
  const assignment = (workerProfile?.projectAssignments || []).find((a) => a.projectId === project?.id) || null;
  const starts = [sanitizeIsoDateKey(project?.startDate), sanitizeIsoDateKey(assignment?.startDate)].filter(Boolean);
  const minStartDate = starts.length > 0 ? starts.sort().slice(-1)[0] : '';
  const ends = [
    sanitizeIsoDateKey(project?.endDate),
    sanitizeIsoDateKey(assignment?.endDate),
    sanitizeIsoDateKey(workerProfile?.contractEndDate),
  ].filter(Boolean);
  const maxEndDate = ends.length > 0 ? ends.sort()[0] : '';
  return {
    minStartDate,
    maxEndDate,
    containsDate(dateKey) {
      const clean = String(dateKey || '').trim();
      if (!clean) return false;
      if (minStartDate && clean < minStartDate) return false;
      if (maxEndDate && clean > maxEndDate) return false;
      return true;
    },
  };
}

export function resolveActiveAttendanceDateWindow(
  memberEmailOrKey,
  userRecords = [],
  workerProfile = null,
  projects = []
) {
  const cleanKey = normalizeEmail(memberEmailOrKey);
  const projectsById = new Map((projects || []).map((p) => [p.id, p]));
  const contractEnd = sanitizeIsoDateKey(workerProfile?.contractEndDate);
  const relevantProjects = new Map();

  for (const assign of workerProfile?.projectAssignments || []) {
    const proj = projectsById.get(assign?.projectId);
    if (proj && !proj.deleted) relevantProjects.set(proj.id, proj);
  }
  for (const proj of projects || []) {
    if (!proj || proj.deleted) continue;
    const isMember =
      !!cleanKey &&
      (normalizeEmail(proj.ownerEmail) === cleanKey ||
        (proj.adminEmails || []).some((e) => normalizeEmail(e) === cleanKey) ||
        (proj.supervisorEmails || []).some((e) => normalizeEmail(e) === cleanKey) ||
        (proj.bodegueroEmails || []).some((e) => normalizeEmail(e) === cleanKey) ||
        (proj.editorEmails || []).some((e) => normalizeEmail(e) === cleanKey) ||
        (proj.memberEmails || []).some((e) => normalizeEmail(e) === cleanKey) ||
        (proj.crewRoster || []).some((c) => normalizeEmail(c.email) === cleanKey));
    if (isMember) relevantProjects.set(proj.id, proj);
  }
  for (const rec of userRecords || []) {
    if (rec?.projectId && !isStandaloneAttendanceProjectId(rec.projectId)) {
      const proj = projectsById.get(rec.projectId);
      if (proj && !proj.deleted) relevantProjects.set(proj.id, proj);
    }
  }

  const relList = [...relevantProjects.values()];
  let minStartDate = '';
  if (relList.length > 0) {
    const starts = relList.map((p) => resolveProjectMemberDateWindow(p, workerProfile).minStartDate);
    if (starts.every(Boolean)) {
      minStartDate = [...starts].sort()[0] || '';
    }
  } else {
    const explicitAssignStarts = (workerProfile?.projectAssignments || [])
      .map((a) => sanitizeIsoDateKey(a?.startDate))
      .filter(Boolean);
    if (explicitAssignStarts.length > 0) {
      minStartDate = [...explicitAssignStarts].sort()[0] || '';
    }
  }

  let projectMaxEnd = '';
  if (relList.length > 0) {
    const ends = relList.map((proj) => {
      const assign = (workerProfile?.projectAssignments || []).find((a) => a.projectId === proj.id);
      const candidates = [sanitizeIsoDateKey(assign?.endDate), sanitizeIsoDateKey(proj.endDate)].filter(Boolean);
      return candidates.length > 0 ? candidates.sort()[0] : '';
    });
    if (ends.every(Boolean)) {
      projectMaxEnd = [...ends].sort().slice(-1)[0] || '';
    }
  } else {
    const explicitAssignEnds = (workerProfile?.projectAssignments || []).map((a) => sanitizeIsoDateKey(a?.endDate));
    if (explicitAssignEnds.length > 0 && explicitAssignEnds.every(Boolean)) {
      projectMaxEnd = [...explicitAssignEnds].sort().slice(-1)[0] || '';
    }
  }

  const endCandidates = [contractEnd, projectMaxEnd].filter(Boolean);
  const maxEndDate = endCandidates.length > 0 ? endCandidates.sort()[0] : '';
  return {
    minStartDate,
    maxEndDate,
    containsDate(dateKey) {
      const clean = String(dateKey || '').trim();
      if (!clean) return false;
      if (minStartDate && clean < minStartDate) return false;
      if (maxEndDate && clean > maxEndDate) return false;
      return true;
    },
  };
}

export function buildMonthRecordsWithAutoCasa(
  monthKey,
  userRecordsInMonth,
  memberEmailOrKey,
  memberDisplayName,
  asOfDateKey = currentTodayDateKey(),
  displacedProject = null,
  workerProfile = null,
  projects = [],
  allUserRecords = userRecordsInMonth
) {
  const [y, m] = String(monthKey || '').split('-').map(Number);
  if (!y || !m) return userRecordsInMonth;
  const cutoff = cutoffDayForMonth(monthKey, asOfDateKey);
  const byDate = new Map();
  for (const r of userRecordsInMonth) {
    if (!byDate.has(r.dateKey)) byDate.set(r.dateKey, []);
    byDate.get(r.dateKey).push(r);
  }
  const globalWindow = resolveActiveAttendanceDateWindow(
    memberEmailOrKey,
    allUserRecords,
    workerProfile,
    projects
  );
  const displacedWindow =
    displacedProject && !displacedProject.deleted
      ? resolveProjectMemberDateWindow(displacedProject, workerProfile)
      : null;

  const out = [];
  for (let d = 1; d <= cutoff; d++) {
    const dk = `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
    const dd = `${String(d).padStart(2, '0')}/${String(m).padStart(2, '0')}/${y}`;
    const existing = byDate.get(dk) || [];
    const hasMark = existing.some((r) => r.workType === 'CASA' || !!r.entryTime || !!r.exitTime);
    if (hasMark) {
      out.push(...existing);
    } else if (!globalWindow.containsDate(dk)) {
      continue;
    } else if (
      displacedProject &&
      !displacedProject.deleted &&
      (!displacedWindow || displacedWindow.containsDate(dk))
    ) {
      out.push({
        id: `auto_desplazado_${memberEmailOrKey}_${dk}`,
        userId: attendanceMemberKeyId(memberEmailOrKey),
        userEmail: memberEmailOrKey,
        userName: memberDisplayName,
        markedByEmail: 'sistema',
        markedByName: 'Automático (sin ingreso)',
        projectId: displacedProject.id || '',
        projectName: displacedProject.name || 'Proyecto',
        projectCode: displacedProject.code || '',
        workType: 'PROYECTO',
        modality: 'NORMAL',
        dateKey: dk,
        displayDate: dd,
        monthKey,
        entryTime: '',
        lunchTime: '',
        exitTime: '',
        holiday: false,
        note: 'Proyecto desplazado (sin registro)',
      });
    } else {
      out.push({
        id: `auto_casa_${memberEmailOrKey}_${dk}`,
        userId: attendanceMemberKeyId(memberEmailOrKey),
        userEmail: memberEmailOrKey,
        userName: memberDisplayName,
        markedByEmail: 'sistema',
        markedByName: 'Automático (sin ingreso)',
        projectId: '',
        projectName: 'En casa',
        projectCode: '001',
        workType: 'CASA',
        modality: 'NORMAL',
        dateKey: dk,
        displayDate: dd,
        monthKey,
        entryTime: '',
        lunchTime: '',
        exitTime: '',
        holiday: false,
        note: 'Sin registro de ingreso',
      });
    }
  }
  return out;
}

export function resolveProfileDisplayName(
  email,
  fallbackName = '',
  workerProfiles = [],
  projects = [],
  userCode = '',
) {
  const clean = normalizeEmail(email);
  const fichaByIdentity = resolveWorkerProfileForIdentity(workerProfiles, clean, userCode);
  if (fichaByIdentity?.displayName?.trim() && !fichaByIdentity.displayName.includes('@')) {
    return fichaByIdentity.displayName.trim();
  }
  if (clean) {
    for (const p of projects || []) {
      const m = (p.memberProfiles || []).find((mp) => normalizeEmail(mp.email) === clean);
      if (m?.displayName?.trim() && !m.displayName.includes('@')) return m.displayName.trim();
      const c = (p.crewRoster || []).find((cr) => normalizeEmail(cr.email) === clean);
      if (c?.displayName?.trim() && !c.displayName.includes('@')) return c.displayName.trim();
    }
  }
  const fb = String(fallbackName || '').trim();
  if (fb && !fb.includes('@')) return fb;
  if (clean.includes('@')) return clean.split('@')[0] || 'Usuario';
  return clean || 'Usuario';
}

export function resolveAttendanceApproverDisplay(
  record,
  approvalRequests = [],
  workerProfiles = [],
  projects = [],
) {
  const directEmail = normalizeEmail(record?.approvedByEmail || '');
  const directName = String(record?.approvedByName || '').trim();
  if (directEmail || directName) {
    return resolveProfileDisplayName(directEmail, directName, workerProfiles, projects);
  }
  const recTargetEmail = normalizeEmail(record?.userEmail || '');
  const matchingReq = (approvalRequests || [])
    .filter(
      (req) =>
        String(req?.status || '').trim().toUpperCase() === 'APPROVED' &&
        req?.projectId === record?.projectId &&
        ((req?.targetRecordId && String(req.targetRecordId).trim() === record?.id) ||
          (recTargetEmail &&
            normalizeEmail(req?.targetUserEmail || '') === recTargetEmail &&
            req?.dateKey === record?.dateKey))
    )
    .sort((a, b) => Number(b?.resolvedAtMillis || 0) - Number(a?.resolvedAtMillis || 0))[0];
  if (matchingReq && (matchingReq.resolvedByEmail || matchingReq.resolvedByName)) {
    return resolveProfileDisplayName(
      matchingReq.resolvedByEmail || '',
      matchingReq.resolvedByName || '',
      workerProfiles,
      projects,
    );
  }
  return '—';
}

export function recordBelongsToUser(
  rec,
  uid,
  emailLower,
  targetUserCode = '',
  workerProfiles = [],
) {
  const clean = normalizeEmail(emailLower);
  const recEmail = normalizeEmail(rec?.userEmail);
  const cleanCode =
    normalizeUserCode(targetUserCode) ||
    normalizeUserCode(
      (workerProfiles || []).find((w) => clean && normalizeEmail(w?.email) === clean)?.userCode,
    );
  const recCode = normalizeUserCode(rec?.userCode);
  if (clean && recEmail === clean) return true;
  if (uid && rec?.userId === uid) return true;
  if (cleanCode && recCode && recCode === cleanCode) return true;
  if ((workerProfiles || []).length > 0) {
    const recProfile = resolveWorkerProfileForIdentity(workerProfiles, recEmail, recCode, rec?.userId || '');
    const targetProfile = resolveWorkerProfileForIdentity(workerProfiles, clean, cleanCode, uid || '');
    if (
      recProfile &&
      targetProfile &&
      normalizeEmail(recProfile.email) &&
      normalizeEmail(recProfile.email) === normalizeEmail(targetProfile.email)
    ) {
      return true;
    }
  }
  return false;
}

export function computeUserMonthlyProfileStats({
  allRecords,
  monthKey,
  targetUserId = '',
  targetUserEmail,
  targetUserCode = '',
  targetDisplayName,
  defaultPolicy = defaultOvertimePolicy(),
  policyByProject = {},
  asOfDateKey = currentTodayDateKey(),
  projects = [],
  workerProfiles = [],
}) {
  const overtimeMap = computeRecordOvertimeMap(allRecords, defaultPolicy, policyByProject, workerProfiles);
  const cleanEmail = normalizeEmail(targetUserEmail);
  const workerProfile = resolveWorkerProfileForIdentity(
    workerProfiles,
    cleanEmail,
    targetUserCode,
    targetUserId,
  );
  const resolvedCode = normalizeUserCode(targetUserCode || workerProfile?.userCode || '');
  const userAllRecs = (allRecords || []).filter(
    (r) =>
      !String(r.id || '').startsWith('auto_') &&
      recordBelongsToUser(r, targetUserId, cleanEmail, resolvedCode, workerProfiles) &&
      (!!r.entryTime || !!r.exitTime || r.workType === 'CASA')
  );
  const userMonthRecs = userAllRecs.filter((r) => r.monthKey === monthKey);
  const displacedProject = resolveDominantDisplacedProject(userMonthRecs, projects, userAllRecs);
  const resolvedName =
    workerProfile?.displayName?.trim() ||
    targetDisplayName ||
    userMonthRecs.find((r) => r.userName)?.userName ||
    cleanEmail.split('@')[0] ||
    'Usuario';
  const filledRecords = buildMonthRecordsWithAutoCasa(
    monthKey,
    userMonthRecs,
    cleanEmail || targetUserId,
    resolvedName,
    asOfDateKey,
    displacedProject,
    workerProfile,
    projects,
    userAllRecs
  );
  const [y, m] = monthKey.split('-').map(Number);
  const maxDays = new Date(y, m, 0).getDate();
  const cutoff = cutoffDayForMonth(monthKey, asOfDateKey);
  const globalWindow = resolveActiveAttendanceDateWindow(
    cleanEmail || targetUserId,
    userAllRecs,
    workerProfile,
    projects
  );
  const displacedWindow =
    displacedProject && !displacedProject.deleted
      ? resolveProjectMemberDateWindow(displacedProject, workerProfile)
      : null;

  const byDate = new Map();
  for (const r of userMonthRecs) {
    if (!byDate.has(r.dateKey)) byDate.set(r.dateKey, []);
    byDate.get(r.dateKey).push(r);
  }
  const filledByDate = new Map();
  for (const r of filledRecords) {
    if (!filledByDate.has(r.dateKey)) filledByDate.set(r.dateKey, []);
    filledByDate.get(r.dateKey).push(r);
  }

  const calendarDays = [];
  for (let d = 1; d <= maxDays; d++) {
    const dk = `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
    const dd = `${String(d).padStart(2, '0')}/${String(m).padStart(2, '0')}/${y}`;
    const jsDow = new Date(y, m - 1, d).getDay();
    const dowMonFirst = ((jsDow + 6) % 7) + 1;
    const dayRecs = byDate.get(dk) || [];
    const workedRecs = dayRecs.filter((r) => r.workType !== 'CASA' && (!!r.entryTime || !!r.exitTime));
    const totalMins = workedRecs.reduce((s, r) => s + recordDurationMinutes(r), 0);
    const normalMins = workedRecs.reduce(
      (s, r) => s + (overtimeMap[`${r.projectId}_${r.id}`]?.normalMinutes ?? recordDurationMinutes(r)),
      0
    );
    const extra50Mins = workedRecs.reduce(
      (s, r) => s + (overtimeMap[`${r.projectId}_${r.id}`]?.overtime50Minutes ?? 0),
      0
    );
    const extra100Mins = workedRecs.reduce(
      (s, r) => s + (overtimeMap[`${r.projectId}_${r.id}`]?.overtime100Minutes ?? 0),
      0
    );
    const standbyMins = workedRecs.reduce(
      (s, r) => s + (overtimeMap[`${r.projectId}_${r.id}`]?.standbyMinutes ?? 0),
      0
    );

    let category = 'FUTURE';
    if (workedRecs.length > 0) {
      const hasStandby = workedRecs.some((r) => clampModalityForWorkType(r.workType, r.modality) === 'STANDBY');
      if (hasStandby) category = 'STANDBY';
      else if (workedRecs.some((r) => (r.workType || 'PROYECTO') === 'PROYECTO')) category = 'PROJECT';
      else if (workedRecs.some((r) => r.workType === 'OFICINA')) category = 'OFICINA';
      else if (workedRecs.some((r) => r.workType === 'BODEGA')) category = 'BODEGA';
      else if (workedRecs.some((r) => r.workType === 'VIAJE')) category = 'VIAJE';
      else if (workedRecs.some((r) => r.workType === 'CURSO')) category = 'CURSO';
      else if (workedRecs.some((r) => r.workType === 'CONGRESO')) category = 'CONGRESO';
      else if (workedRecs.some((r) => r.workType === 'CUSTOM')) category = 'CUSTOM';
      else category = 'PROJECT';
    } else if (d <= cutoff && globalWindow.containsDate(dk)) {
      category =
        displacedProject && (!displacedWindow || displacedWindow.containsDate(dk))
          ? 'PROJECT_CASA_SPLIT'
          : 'CASA';
    }

    const hasMissingExit =
      workedRecs.some((r) => String(r.workType || '').toUpperCase() !== 'CASA' && !!String(r.entryTime || '').trim()) &&
      workedRecs.every((r) => !String(r.exitTime || '').trim());

    calendarDays.push({
      dayOfMonth: d,
      dateKey: dk,
      displayDate: dd,
      dayOfWeekMondayFirst: dowMonFirst,
      category,
      totalMinutes: totalMins,
      normalMinutes: normalMins,
      overtime50Minutes: extra50Mins,
      overtime100Minutes: extra100Mins,
      standbyMinutes: standbyMins,
      hasMissingExit,
      records: filledByDate.get(dk) || [],
    });
  }

  const weekBuckets = new Map();
  for (const dayEntry of calendarDays) {
    const wk = isoWeekKeyForDate(dayEntry.dateKey);
    if (!weekBuckets.has(wk)) weekBuckets.set(wk, []);
    weekBuckets.get(wk).push(dayEntry);
  }
  const weeklyBreakdown = [...weekBuckets.values()].map((days, idx) => {
    const s = String(days[0].dayOfMonth).padStart(2, '0');
    const e = String(days[days.length - 1].dayOfMonth).padStart(2, '0');
    return {
      weekIndex: idx + 1,
      weekLabel: `Sem ${idx + 1} (${s}–${e})`,
      projectDays: days.filter((d) => d.records.some((r) => (r.workType || 'PROYECTO') === 'PROYECTO')).length,
      bodegaDays: days.filter((d) => d.records.some((r) => r.workType === 'BODEGA') && d.records.every((r) => r.workType !== 'PROYECTO')).length,
      casaDays: days.filter((d) => d.category === 'CASA').length,
      totalMinutes: days.reduce((sum, d) => sum + d.totalMinutes, 0),
      normalMinutes: days.reduce((sum, d) => sum + d.normalMinutes, 0),
      overtime50Minutes: days.reduce((sum, d) => sum + d.overtime50Minutes, 0),
      overtime100Minutes: days.reduce((sum, d) => sum + d.overtime100Minutes, 0),
      standbyMinutes: days.reduce((sum, d) => sum + d.standbyMinutes, 0),
    };
  });

  const workedDays = calendarDays.filter((d) => d.category !== 'CASA' && d.category !== 'FUTURE');
  return {
    memberKey: cleanEmail || targetUserId,
    displayName: resolvedName,
    monthKey,
    projectDaysCount: workedDays.filter((d) => d.records.some((r) => (r.workType || 'PROYECTO') === 'PROYECTO')).length,
    bodegaDaysCount: workedDays.filter((d) => d.records.some((r) => r.workType === 'BODEGA') && d.records.every((r) => r.workType !== 'PROYECTO')).length,
    oficinaDaysCount: workedDays.filter((d) => d.records.some((r) => r.workType === 'OFICINA') && d.records.every((r) => r.workType !== 'PROYECTO')).length,
    casaDaysCount: calendarDays.filter((d) => d.category === 'CASA').length,
    standbyDaysCount: workedDays.filter((d) => d.category === 'STANDBY').length,
    viajeDaysCount: workedDays.filter((d) => d.records.some((r) => r.workType === 'VIAJE') && d.records.every((r) => r.workType !== 'PROYECTO')).length,
    cursoDaysCount: workedDays.filter((d) => d.records.some((r) => r.workType === 'CURSO') && d.records.every((r) => r.workType !== 'PROYECTO')).length,
    congresoDaysCount: workedDays.filter((d) => d.records.some((r) => r.workType === 'CONGRESO') && d.records.every((r) => r.workType !== 'PROYECTO')).length,
    extra100DaysCount: 0,
    totalMinutes: calendarDays.reduce((s, d) => s + d.totalMinutes, 0),
    normalMinutes: calendarDays.reduce((s, d) => s + d.normalMinutes, 0),
    overtime50Minutes: calendarDays.reduce((s, d) => s + d.overtime50Minutes, 0),
    overtime100Minutes: calendarDays.reduce((s, d) => s + d.overtime100Minutes, 0),
    standbyMinutes: calendarDays.reduce((s, d) => s + d.standbyMinutes, 0),
    weeklyBreakdown,
    calendarDays,
    filledRecords,
  };
}

export function buildAttendanceWhatsAppMessage({
  isEntry,
  projectName,
  displayDate,
  timeHhMm,
  members,
  isHoliday = false,
  exitTimeHhMm = '',
  workType = 'PROYECTO',
  customActivityId = '',
  codeCatalog = null,
  latitude = null,
  longitude = null,
  projectCode = '',
  lunchTimeHhMm = '',
  modality = 'NORMAL',
}) {
  const wtKey = String(workType || 'PROYECTO').trim().toUpperCase();
  const wt = WORK_TYPES[wtKey] || WORK_TYPES.PROYECTO;
  const isFixedOrCustom = wtKey !== 'PROYECTO' && (!!wt.fixedCode || wtKey === 'CUSTOM');
  const activityLabel = labelForWorkType(codeCatalog, wtKey, customActivityId);
  const hasCombinedExit = !!exitTimeHhMm;
  const resolvedCode = isFixedOrCustom
    ? (codeForWorkType(codeCatalog, wtKey, customActivityId) || String(projectCode || '').trim())
    : String(projectCode || '').trim();
  const resolvedModality = clampModalityForWorkType(wtKey, modality);
  const lines = [];
  if (wtKey === 'CASA') lines.push('*REPORTE · EN CASA*');
  else if (isFixedOrCustom && hasCombinedExit) lines.push(`*ASISTENCIA · ${activityLabel.toUpperCase()}*`);
  else if (isFixedOrCustom && isEntry) lines.push(`*INICIO · ${activityLabel.toUpperCase()}*`);
  else if (isFixedOrCustom) lines.push(`*FIN · ${activityLabel.toUpperCase()}*`);
  else if (hasCombinedExit) lines.push('*REGISTRO DE ASISTENCIA*');
  else if (isEntry) lines.push('*INGRESO A PARQUE*');
  else lines.push('*SALIDA DE PARQUE*');

  if (resolvedCode) lines.push(`Código: ${resolvedCode}`);
  if (wtKey === 'CASA') lines.push(`Estado: ${activityLabel}`);
  else if (isFixedOrCustom) lines.push(`Lugar: ${activityLabel}`);
  else lines.push(`Proyecto: ${projectName || 'Parque Eólico'}`);
  lines.push(`Fecha: ${displayDate}`);

  if (workType !== 'CASA') {
    if (hasCombinedExit) {
      lines.push(`Ingreso: ${timeHhMm}`);
      if (lunchTimeHhMm) lines.push(`Almuerzo: ${formatLunchWindow(lunchTimeHhMm)}`);
      lines.push(`Salida: ${exitTimeHhMm}`);
    } else {
      lines.push(`Hora: ${timeHhMm}`);
      if (lunchTimeHhMm) lines.push(`Almuerzo: ${formatLunchWindow(lunchTimeHhMm)}`);
    }
    lines.push(`Modalidad: ${MODALITIES[resolvedModality]?.label || 'Normal'}`);
  }
  if (latitude != null && longitude != null) {
    const latStr = Number(latitude).toFixed(6);
    const lonStr = Number(longitude).toFixed(6);
    lines.push(`Ubicación: Lat ${latStr}, Lon ${lonStr}`);
    lines.push(`Mapa: https://maps.google.com/?q=${latStr},${lonStr}`);
  }
  lines.push(`Integrantes (${members.length}):`);
  for (const m of members) {
    lines.push(`• ${m.displayName || normalizeEmail(m.email).split('@')[0]}`);
  }
  return lines.join('\n');
}

export function escapeTelegramHtml(raw) {
  return String(raw || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;');
}

export function buildAttendanceTelegramHtmlMessage({
  isEntry,
  projectName,
  displayDate,
  timeHhMm,
  members = [],
  isHoliday = false,
  exitTimeHhMm = '',
  workType = 'PROYECTO',
  customActivityId = '',
  codeCatalog = null,
  latitude = null,
  longitude = null,
  projectCode = '',
  lunchTimeHhMm = '',
  modality = 'NORMAL',
  note = '',
  approvedByName = '',
  isManualTime = false,
}) {
  const wtKey = String(workType || 'PROYECTO').trim().toUpperCase();
  const wt = WORK_TYPES[wtKey] || WORK_TYPES.PROYECTO;
  const isFixedOrCustom = wtKey !== 'PROYECTO' && (!!wt.fixedCode || wtKey === 'CUSTOM');
  const activityLabel = labelForWorkType(codeCatalog, wtKey, customActivityId) || projectName || 'Parque Eólico';
  const hasCombinedExit = !!String(exitTimeHhMm || '').trim();
  const resolvedCode = isFixedOrCustom
    ? (codeForWorkType(codeCatalog, wtKey, customActivityId) || String(projectCode || '').trim())
    : String(projectCode || '').trim();
  const resolvedModality = clampModalityForWorkType(wtKey, modality);
  let titleText = '';
  if (wtKey === 'CASA') titleText = `REPORTE · ${activityLabel.toUpperCase()}`;
  else if (isFixedOrCustom && hasCombinedExit) titleText = `ASISTENCIA · ${activityLabel.toUpperCase()}`;
  else if (isFixedOrCustom && isEntry) titleText = `INICIO · ${activityLabel.toUpperCase()}`;
  else if (isFixedOrCustom) titleText = `FIN · ${activityLabel.toUpperCase()}`;
  else if (hasCombinedExit) titleText = 'REGISTRO DE ASISTENCIA';
  else if (isEntry) titleText = 'INGRESO A PARQUE';
  else titleText = 'SALIDA DE PARQUE';

  const lines = [`<b>${escapeTelegramHtml(titleText)}</b>`];
  if (resolvedCode) lines.push(`Código: ${escapeTelegramHtml(resolvedCode)}`);
  if (wtKey === 'CASA') lines.push(`Estado: ${escapeTelegramHtml(activityLabel)}`);
  else if (isFixedOrCustom) lines.push(`Lugar: ${escapeTelegramHtml(activityLabel)}`);
  else lines.push(`Proyecto: ${escapeTelegramHtml(projectName || 'Parque Eólico')}`);
  lines.push(`Fecha: ${escapeTelegramHtml(displayDate)}`);

  if (wtKey !== 'CASA') {
    if (hasCombinedExit) {
      if (String(timeHhMm || '').trim()) lines.push(`Ingreso: ${escapeTelegramHtml(timeHhMm)}`);
      if (lunchTimeHhMm) lines.push(`Almuerzo: ${escapeTelegramHtml(formatLunchWindow(lunchTimeHhMm))}`);
      lines.push(`Salida: ${escapeTelegramHtml(exitTimeHhMm)}`);
    } else {
      lines.push(`Hora: ${escapeTelegramHtml(timeHhMm)}`);
      if (lunchTimeHhMm) lines.push(`Almuerzo: ${escapeTelegramHtml(formatLunchWindow(lunchTimeHhMm))}`);
    }
    lines.push(`Modalidad: ${escapeTelegramHtml(MODALITIES[resolvedModality]?.label || 'Normal')}`);
    if (isManualTime) {
      lines.push('Registro: Hora manual');
    }
  }
  if (latitude != null && longitude != null) {
    const latStr = Number(latitude).toFixed(6);
    const lonStr = Number(longitude).toFixed(6);
    lines.push(`Ubicación: Lat ${latStr}, Lon ${lonStr}`);
    lines.push(`Mapa: https://maps.google.com/?q=${latStr},${lonStr}`);
  }
  const cleanNote = String(note || '').trim();
  if (cleanNote) lines.push(`Comentario: ${escapeTelegramHtml(cleanNote)}`);
  const cleanApprover = String(approvedByName || '').trim();
  if (cleanApprover) lines.push(`Autorizado por: ${escapeTelegramHtml(cleanApprover)}`);
  lines.push(`Integrantes (${members.length}):`);
  for (const m of members) {
    lines.push(`• ${escapeTelegramHtml(m.displayName || normalizeEmail(m.email).split('@')[0])}`);
  }
  return lines.join('\n');
}

export function normalizePersonNameForDedup(raw) {
  return String(raw || '')
    .trim()
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/\s+/g, ' ')
    .trim();
}

export function deduplicateCrewMembersByEmailAndName(members = []) {
  const byEmail = new Map();
  for (const member of members || []) {
    const rawEmail = normalizeEmail(member?.email);
    const rawDisplay = String(member?.displayName || '').trim();
    const rawCode = normalizeUserCode(member?.userCode);
    const key = rawEmail || rawDisplay.toLowerCase();
    if (!key) continue;
    const existing = byEmail.get(key);
    if (!existing) {
      byEmail.set(key, { email: key, displayName: rawDisplay, userCode: rawCode });
    } else if (!existing.displayName || existing.displayName === key.split('@')[0]) {
      byEmail.set(key, {
        email: key,
        displayName: rawDisplay || existing.displayName,
        userCode: existing.userCode || rawCode,
      });
    } else if (!existing.userCode && rawCode) {
      byEmail.set(key, { ...existing, userCode: rawCode });
    }
  }
  const allMembers = [...byEmail.values()];
  const emailBackedNames = new Set(
    allMembers
      .filter((m) => normalizeEmail(m.email).includes('@'))
      .map((m) => normalizePersonNameForDedup(m.displayName || normalizeEmail(m.email).split('@')[0]))
      .filter(Boolean)
  );
  const seenNonEmailNames = new Set();
  return allMembers.filter((m) => {
    if (normalizeEmail(m.email).includes('@')) return true;
    const norm = normalizePersonNameForDedup(m.displayName || m.email);
    if (!norm) return true;
    if (emailBackedNames.has(norm)) return false;
    if (seenNonEmailNames.has(norm)) return false;
    seenNonEmailNames.add(norm);
    return true;
  });
}

export function hasValidAttendanceFicha(profile) {
  if (!profile) return false;
  const email = normalizeEmail(profile.email);
  const code = normalizeUserCode(profile.userCode);
  return email.includes('@') && code.length > 0;
}

export function isAttendanceEligibleIdentity(workerProfiles = [], email = '', userCode = '') {
  const matched = resolveWorkerProfileForIdentity(workerProfiles, normalizeEmail(email), userCode);
  return hasValidAttendanceFicha(matched);
}

export function isProjectAttendanceExempt(project, emailLower = '') {
  const clean = normalizeEmail(emailLower);
  if (!clean) return false;
  return (project?.attendanceExemptEmails || []).some((e) => normalizeEmail(e) === clean);
}

export function predefinedProjectCrewMembers(
  project,
  extraMembers = [],
  workerProfiles = [],
  currentUserEmail = '',
  currentUserName = '',
  requireValidFichaCode = false,
) {
  const byEmail = new Map();
  const findFicha = (email, codeRaw = '') =>
    resolveWorkerProfileForIdentity(workerProfiles, normalizeEmail(email), codeRaw);
  const enrichLabel = (email, rawLabel, resolvedFicha = null) => {
    const clean = normalizeEmail(email);
    const ficha = resolvedFicha || findFicha(clean);
    if (ficha?.displayName?.trim()) return ficha.displayName.trim();
    const profName = (project?.memberProfiles || [])
      .find((mp) => normalizeEmail(mp.email) === clean)
      ?.displayName?.trim();
    if (profName) return profName;
    if (rawLabel && String(rawLabel).trim()) return String(rawLabel).trim();
    if (clean === normalizeEmail(currentUserEmail) && String(currentUserName || '').trim()) {
      return String(currentUserName).trim();
    }
    return clean.split('@')[0];
  };
  const put = (emailRaw, labelRaw = '', codeRaw = '') => {
    const clean = normalizeEmail(emailRaw);
    if (isProjectAttendanceExempt(project, clean)) return;
    const cleanCode = normalizeUserCode(codeRaw);
    const ficha = findFicha(clean, cleanCode);
    if (requireValidFichaCode && !hasValidAttendanceFicha(ficha)) {
      return;
    }
    const resolvedEmail = normalizeEmail(ficha?.email) || clean;
    if (!resolvedEmail || isProjectAttendanceExempt(project, resolvedEmail)) return;
    const label = enrichLabel(resolvedEmail, labelRaw, ficha);
    const resolvedCode = normalizeUserCode(ficha?.userCode || cleanCode);
    const existing = byEmail.get(resolvedEmail);
    if (!existing) {
      byEmail.set(resolvedEmail, { email: resolvedEmail, displayName: label, userCode: resolvedCode });
    } else if (!existing.displayName || existing.displayName === resolvedEmail.split('@')[0]) {
      byEmail.set(resolvedEmail, {
        email: resolvedEmail,
        displayName: label,
        userCode: existing.userCode || resolvedCode,
      });
    } else if (!existing.userCode && resolvedCode) {
      byEmail.set(resolvedEmail, { ...existing, userCode: resolvedCode });
    }
  };
  (project?.memberProfiles || []).forEach((mp) => put(mp.email, mp.displayName));
  (project?.supervisorEmails || []).forEach((em) => put(em));
  (project?.bodegueroEmails || []).forEach((em) => put(em));
  (project?.memberEmails || []).forEach((em) => put(em));
  (project?.crewRoster || []).forEach((m) => put(m.email, m.displayName, m.userCode));
  (extraMembers || []).forEach((m) => put(m.email, m.displayName, m.userCode));
  return deduplicateCrewMembersByEmailAndName([...byEmail.values()]);
}

export function scheduledStartMinutesForDate(policy, dateKey) {
  const pol = normalizePolicy(policy || defaultOvertimePolicy());
  const jsDay = getDayOfWeekFromDateKey(dateKey);
  const effectiveDay = jsDay == null ? new Date().getDay() : jsDay;
  const parsed =
    parseScheduleWindow(windowAndMinutesForJsDay(pol, effectiveDay).win) ||
    parseScheduleWindow(pol.monWindow);
  return parsed ? parsed[0] : 8 * 60;
}

export function isAttendanceLateOver10Min(entryTimeHhMm, policy, dateKey) {
  const entryMins = parseTimeToMinutes(entryTimeHhMm);
  if (entryMins == null) return false;
  const startMins = scheduledStartMinutesForDate(policy, dateKey);
  return entryMins > startMins + 10;
}

export function shouldTriggerDailyTelegramDispatch(hourOfDay, todayDateKey, lastSentDateKey) {
  return Number(hourOfDay) >= 22 && !!String(todayDateKey || '').trim() && todayDateKey !== String(lastSentDateKey || '').trim();
}

export function calculateHoistPercent(firstPartDate, secondPartDate, hoistResult = '') {
  if (secondPartDate && hoistResult !== 'NO_CERTIFICADO') return 100;
  if (secondPartDate && hoistResult === 'NO_CERTIFICADO') return 50;
  if (firstPartDate) return 50;
  return 0;
}

export function computeProjectSummary(tasks, projectType) {
  const active = (tasks || []).filter((t) => !t.deleted);
  const totalTasks = active.length;
  const completedTasks = active.filter((t) => (t.progressPercent || 0) >= 100).length;
  const partialTasks = active.filter((t) => (t.progressPercent || 0) > 0 && (t.progressPercent || 0) < 100).length;
  const totalSteps = active.reduce((s, t) => s + (t.stages?.length || 0), 0);
  const completedSteps = active.reduce((s, t) => s + (t.stages || []).filter((st) => st.completed).length, 0);
  let progressPercent = 0;
  if (projectType === 'POLIPASTO') {
    progressPercent = totalTasks === 0 ? 0 : active.reduce((s, t) => s + (t.progressPercent || 0), 0) / totalTasks;
  } else {
    progressPercent = totalSteps === 0 ? 0 : (completedSteps * 100) / totalSteps;
  }
  return {
    totalTasks,
    completedTasks,
    partialTasks,
    totalSteps,
    completedSteps,
    progressPercent: Math.max(0, Math.min(100, progressPercent)),
  };
}

export function approvalNotificationKey(req) {
  return `${req.id}_${req.status}_${req.resolvedAtMillis || 0}`;
}

export function formatRecordLocationSummary(rec) {
  const fmt = (lat, lon) => (lat != null && lon != null ? `Lat ${Number(lat).toFixed(6)}, Lon ${Number(lon).toFixed(6)}` : null);
  const e = fmt(rec?.entryLat, rec?.entryLon);
  const s = fmt(rec?.exitLat, rec?.exitLon);
  if (e && s && e === s) return e;
  if (e && s) return `Ing: ${e} | Sal: ${s}`;
  if (e) return `Ing: ${e}`;
  if (s) return `Sal: ${s}`;
  return '';
}

export function ddMmYyyySortKey(raw) {
  const clean = String(raw || '').trim();
  if (!clean) return '';
  const parts = clean.split(/[/-]/);
  if (parts.length === 3) {
    const p0 = Number(parts[0]);
    const p1 = Number(parts[1]);
    const p2 = Number(parts[2]);
    if (Number.isInteger(p0) && Number.isInteger(p1) && Number.isInteger(p2)) {
      if (parts[0].length === 4 && p1 >= 1 && p1 <= 12 && p2 >= 1 && p2 <= 31) {
        return `${String(p0).padStart(4, '0')}-${String(p1).padStart(2, '0')}-${String(p2).padStart(2, '0')}`;
      }
      if (parts[2].length === 4 && p1 >= 1 && p1 <= 12 && p0 >= 1 && p0 <= 31) {
        return `${String(p2).padStart(4, '0')}-${String(p1).padStart(2, '0')}-${String(p0).padStart(2, '0')}`;
      }
    }
  }
  return clean;
}

export function normalizeDdMmYyyyOrEmpty(raw) {
  const clean = String(raw || '').trim().slice(0, 32);
  if (!clean) return '';
  const parts = clean.split(/[/-]/);
  if (parts.length === 3) {
    const p0 = Number(parts[0]);
    const p1 = Number(parts[1]);
    const p2 = Number(parts[2]);
    if (Number.isInteger(p0) && Number.isInteger(p1) && Number.isInteger(p2)) {
      if (parts[0].length === 4 && p1 >= 1 && p1 <= 12 && p2 >= 1 && p2 <= 31) {
        return `${String(p2).padStart(2, '0')}/${String(p1).padStart(2, '0')}/${String(p0).padStart(4, '0')}`;
      }
      if (parts[2].length === 4 && p1 >= 1 && p1 <= 12 && p0 >= 1 && p0 <= 31) {
        return `${String(p0).padStart(2, '0')}/${String(p1).padStart(2, '0')}/${String(p2).padStart(4, '0')}`;
      }
    }
  }
  return clean;
}

export function normalizeOptionalPercent(raw) {
  if (raw === null || raw === undefined || raw === '') return null;
  const n = Number(raw);
  if (!Number.isFinite(n)) return null;
  const clamped = Math.max(0, Math.min(100, n));
  return Math.round(clamped * 100) / 100;
}

function formatRepairPctForMsg(pct) {
  const rounded = Math.round(Number(pct || 0) * 100) / 100;
  return Number.isInteger(rounded) ? String(rounded) : Number(rounded.toFixed(2)).toString();
}

function collectRepairTimedPercentPoints(preRepairWorkDays = [], stages = []) {
  const points = [];
  for (const wd of normalizeStageWorkDays(preRepairWorkDays)) {
    const pct = normalizeOptionalPercent(wd?.calibratedPercent);
    if (pct != null && wd?.date) {
      points.push({ date: wd.date, sortKey: ddMmYyyySortKey(wd.date), phaseOrder: -1, percent: pct });
    }
  }
  (stages || []).forEach((stage, idx) => {
    const wds = normalizeStageWorkDays(stage?.workDays);
    const wdPctDates = new Set();
    for (const wd of wds) {
      const pct = normalizeOptionalPercent(wd?.calibratedPercent);
      if (pct != null && wd?.date) {
        wdPctDates.add(wd.date);
        points.push({ date: wd.date, sortKey: ddMmYyyySortKey(wd.date), phaseOrder: idx, percent: pct });
      }
    }
    const stPct = normalizeOptionalPercent(stage?.calibratedPercent);
    if (stPct != null) {
      const effDate = stage?.completed && stage?.completedDate
        ? normalizeDdMmYyyyOrEmpty(stage.completedDate)
        : wds.length > 0
        ? wds[wds.length - 1].date
        : '';
      if (effDate && !wdPctDates.has(effDate)) {
        points.push({ date: effDate, sortKey: ddMmYyyySortKey(effDate), phaseOrder: idx, percent: stPct });
      }
    }
  });
  return points.sort((a, b) => a.sortKey.localeCompare(b.sortKey) || a.phaseOrder - b.phaseOrder);
}

export function boundsForRepairDatePercent(targetDate, targetStageIndex, preRepairWorkDays = [], stages = []) {
  const cleanTarget = normalizeDdMmYyyyOrEmpty(targetDate);
  if (!cleanTarget) return { minPercent: null, minDate: null, maxPercent: null, maxDate: null };
  const targetSortKey = ddMmYyyySortKey(cleanTarget);
  const points = collectRepairTimedPercentPoints(preRepairWorkDays, stages);
  let minPercent = null;
  let minDate = null;
  let maxPercent = null;
  let maxDate = null;
  for (const pt of points) {
    if (pt.date === cleanTarget && pt.phaseOrder === targetStageIndex) continue;
    const isBefore = pt.sortKey < targetSortKey || (pt.sortKey === targetSortKey && pt.phaseOrder < targetStageIndex);
    const isAfter = pt.sortKey > targetSortKey || (pt.sortKey === targetSortKey && pt.phaseOrder > targetStageIndex);
    if (isBefore && (minPercent == null || pt.percent >= minPercent)) {
      minPercent = pt.percent;
      minDate = pt.date;
    }
    if (isAfter && (maxPercent == null || pt.percent <= maxPercent)) {
      maxPercent = pt.percent;
      maxDate = pt.date;
    }
  }
  return { minPercent, minDate, maxPercent, maxDate };
}

export function validateMonotonicRepairTaskPercents(preRepairWorkDays = [], stages = []) {
  const points = collectRepairTimedPercentPoints(preRepairWorkDays, stages);
  let prevBest = null;
  for (const pt of points) {
    if (prevBest && pt.percent + 1e-6 < prevBest.percent) {
      return `El porcentaje del ${pt.date} (${formatRepairPctForMsg(pt.percent)}%) no puede ser menor al de la fecha anterior ${prevBest.date} (${formatRepairPctForMsg(prevBest.percent)}%).`;
    }
    prevBest = pt;
  }
  let latestPct = null;
  let latestLabel = '';
  for (const wd of normalizeStageWorkDays(preRepairWorkDays)) {
    const pct = normalizeOptionalPercent(wd?.calibratedPercent);
    if (pct != null && (latestPct == null || pct >= latestPct)) {
      latestPct = pct;
      latestLabel = wd.date;
    }
  }
  for (const stage of stages || []) {
    const wds = normalizeStageWorkDays(stage?.workDays);
    const effDate = stage?.completed && stage?.completedDate
      ? normalizeDdMmYyyyOrEmpty(stage.completedDate)
      : wds.length > 0
      ? wds[wds.length - 1].date
      : '';
    const stPct = normalizeOptionalPercent(stage?.calibratedPercent);
    if (!effDate && stPct != null) {
      if (latestPct != null && stPct + 1e-6 < latestPct) {
        return `El porcentaje de "${stage?.name || 'procedimiento'}" (${formatRepairPctForMsg(stPct)}%) no puede ser menor al de la fecha anterior ${latestLabel} (${formatRepairPctForMsg(latestPct)}%).`;
      }
      latestPct = stPct;
      latestLabel = stage?.name || 'procedimiento';
    }
  }
  return null;
}

export function resolvedRepairDateCalibratedPercent(task) {
  const points = collectRepairTimedPercentPoints(task?.preRepairWorkDays || [], task?.stages || []);
  if (points.length > 0) return points[points.length - 1].percent;
  let last = null;
  for (const st of task?.stages || []) {
    const pct = normalizeOptionalPercent(st?.calibratedPercent);
    if (pct != null) last = pct;
  }
  return last;
}

export function resolvedRepairReportedPercent(task) {
  const cal = normalizeOptionalPercent(task?.calibratedProgressPercent);
  if (cal != null) return cal;
  const dateOrStageCal = resolvedRepairDateCalibratedPercent(task);
  if (dateOrStageCal != null) return dateOrStageCal;
  return Math.max(0, Math.min(100, Number(task?.progressPercent || 0)));
}

export function normalizeStageWorkDays(workDays) {
  if (!Array.isArray(workDays) || workDays.length === 0) return [];
  const byDate = new Map();
  workDays.forEach((entry) => {
    const cleanDate = normalizeDdMmYyyyOrEmpty(entry?.date);
    if (!cleanDate) return;
    const cleanNote = String(entry?.note || '').trim().slice(0, 200);
    const prev = byDate.get(cleanDate);
    const note = cleanNote || prev?.note || '';
    const cal = normalizeOptionalPercent(entry?.calibratedPercent) ?? prev?.calibratedPercent ?? null;
    const obj = { date: cleanDate };
    if (note) obj.note = note;
    if (cal != null) obj.calibratedPercent = cal;
    byDate.set(cleanDate, obj);
  });
  return [...byDate.values()]
    .sort((a, b) => ddMmYyyySortKey(a.date).localeCompare(ddMmYyyySortKey(b.date)) || a.date.localeCompare(b.date))
    .slice(0, 60);
}

export function normalizeStagesForSave(stages, defaultDate = formatDisplayDate(currentTodayDateKey())) {
  const fallback = normalizeDdMmYyyyOrEmpty(defaultDate) || formatDisplayDate(currentTodayDateKey());
  return (stages || []).slice(0, 30).map((s, idx) => {
    if (typeof s === 'string') {
      return {
        stageId: `st_${Date.now().toString(36)}_${idx}`,
        name: s.trim().slice(0, 80),
        completed: false,
        completedDate: '',
      };
    }
    const completed = !!s?.completed;
    const out = {
      stageId: String(s?.stageId || `st_${Math.random().toString(36).slice(2, 10)}`).slice(0, 64),
      name: String(s?.name || '').trim().slice(0, 80),
      completed,
      completedDate: completed ? (normalizeDdMmYyyyOrEmpty(s?.completedDate) || fallback) : '',
    };
    const planned = normalizeDdMmYyyyOrEmpty(s?.plannedDate);
    if (planned) out.plannedDate = planned;
    const workDays = normalizeStageWorkDays(s?.workDays);
    if (workDays.length > 0) out.workDays = workDays;
    const cal = normalizeOptionalPercent(s?.calibratedPercent);
    if (cal != null) out.calibratedPercent = cal;
    return out;
  });
}

export function filterMyAndMarkedAttendanceRecords(
  records,
  monthKey,
  currentUserEmail,
  currentUserId = '',
  workerProfiles = [],
  currentUserCode = '',
) {
  const cleanEmail = normalizeEmail(currentUserEmail);
  const resolvedCode =
    normalizeUserCode(currentUserCode) ||
    normalizeUserCode(
      (workerProfiles || []).find((w) => cleanEmail && normalizeEmail(w?.email) === cleanEmail)?.userCode,
    );
  return (records || [])
    .filter((rec) => {
      if (rec?.monthKey !== monthKey) return false;
      const hasMark = !!rec.entryTime || !!rec.exitTime || rec.workType === 'CASA';
      if (!hasMark) return false;
      const belongs = recordBelongsToUser(rec, currentUserId, cleanEmail, resolvedCode, workerProfiles);
      const markedByMe = !!cleanEmail && normalizeEmail(rec.markedByEmail) === cleanEmail;
      return belongs || markedByMe;
    })
    .sort((a, b) => {
      const dateCmp = String(b.dateKey || '').localeCompare(String(a.dateKey || ''));
      if (dateCmp !== 0) return dateCmp;
      const ownA = recordBelongsToUser(a, currentUserId, cleanEmail, resolvedCode, workerProfiles) ? 1 : 0;
      const ownB = recordBelongsToUser(b, currentUserId, cleanEmail, resolvedCode, workerProfiles) ? 1 : 0;
      if (ownB !== ownA) return ownB - ownA;
      const nameA = (a.userName || normalizeEmail(a.userEmail) || '').toLowerCase();
      const nameB = (b.userName || normalizeEmail(b.userEmail) || '').toLowerCase();
      const nameCmp = nameA.localeCompare(nameB);
      if (nameCmp !== 0) return nameCmp;
      return String(b.entryTime || '').localeCompare(String(a.entryTime || ''));
    });
}

function resolveEffectiveAdminTierForMemberEmail(emailLower, activeProjects, workerProfiles) {
  const clean = normalizeEmail(emailLower);
  if (!clean) return null;
  const ficha = (workerProfiles || []).find((w) => normalizeEmail(w.email) === clean) || null;
  const fichaTier =
    ficha && (ficha.role === 'ADMIN' || ficha.role === 'OWNER')
      ? ADMIN_TIERS[String(ficha.adminTier || '').toUpperCase()]
        ? String(ficha.adminTier).toUpperCase()
        : 'NORMAL'
      : null;
  const adminProjs = (activeProjects || []).filter(
    (p) => !p.deleted && (roleForProject(p, clean, '') === 'OWNER' || roleForProject(p, clean, '') === 'ADMIN')
  );
  if (adminProjs.length === 0) return fichaTier;
  const explicit = adminProjs.map((p) => {
    const tiers = p.adminTiers || {};
    for (const [k, v] of Object.entries(tiers)) {
      if (normalizeEmail(k) === clean && v) {
        return ADMIN_TIERS[String(v).toUpperCase()] ? String(v).toUpperCase() : 'NORMAL';
      }
    }
    return null;
  }).filter(Boolean);
  if (explicit.length > 0) {
    return explicit.sort((a, b) => (ADMIN_TIERS[b]?.rank || 0) - (ADMIN_TIERS[a]?.rank || 0))[0];
  }
  if (fichaTier) return fichaTier;
  const isOwnerAnywhere = adminProjs.some((p) => normalizeEmail(p.ownerEmail) === clean);
  return isOwnerAnywhere ? 'PLATINUM' : 'NORMAL';
}

export function buildAttendanceMemberDetailGroups({
  projects = [],
  workerProfiles = [],
  allRecords = [],
  monthKey,
  defaultPolicy = defaultOvertimePolicy(),
  policyByProject = {},
  asOfDateKey = currentTodayDateKey(),
}) {
  const liveProjects = (projects || []).filter((p) => !p.deleted);
  const overtimeMap = computeRecordOvertimeMap(allRecords, defaultPolicy, policyByProject, workerProfiles);
  const monthScoped = (allRecords || []).filter(
    (r) => r.monthKey === monthKey && (!!r.entryTime || !!r.exitTime || r.workType === 'CASA')
  );
  const cutoffDay = cutoffDayForMonth(monthKey, asOfDateKey);

  const fichasByEmail = new Map();
  for (const w of workerProfiles || []) {
    const em = normalizeEmail(w.email);
    if (em) fichasByEmail.set(em, w);
  }
  const [yM, mM] = String(monthKey || '').split('-').map(Number);

  const countActiveAutoCasa = (key, userRecs = [], workedDatesSet = new Set()) => {
    if (!yM || !mM || cutoffDay <= 0) return 0;
    const win = resolveActiveAttendanceDateWindow(key, userRecs, fichasByEmail.get(key) || null, liveProjects);
    let cnt = 0;
    for (let d = 1; d <= cutoffDay; d++) {
      const dk = `${yM}-${String(mM).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
      if (!workedDatesSet.has(dk) && win.containsDate(dk)) cnt++;
    }
    return cnt;
  };

  const byPersonMap = new Map();
  for (const rec of monthScoped) {
    const key = resolveCanonicalPersonKey(rec.userId, rec.userEmail, rec.userCode, workerProfiles);
    if (!key) continue;
    if (!byPersonMap.has(key)) byPersonMap.set(key, []);
    byPersonMap.get(key).push(rec);
  }

  const personByKey = new Map();
  for (const [key, recs] of byPersonMap.entries()) {
    const worked = recs.filter((r) => r.workType !== 'CASA' && (!!r.entryTime || !!r.exitTime));
    const workedDates = new Set(worked.map((r) => r.dateKey));
    const projectDates = new Set(worked.filter((r) => (r.workType || 'PROYECTO') === 'PROYECTO').map((r) => r.dateKey));
    const bodegaDates = new Set(worked.filter((r) => r.workType === 'BODEGA').map((r) => r.dateKey));
    const rawName = recs.find((r) => r.userName)?.userName || '';
    personByKey.set(key, {
      email: key,
      displayName: resolveProfileDisplayName(key, rawName, workerProfiles, liveProjects),
      daysCount: workedDates.size,
      projectDaysCount: projectDates.size,
      bodegaDaysCount: bodegaDates.size,
      casaDaysCount: countActiveAutoCasa(key, recs, workedDates),
      totalMinutes: worked.reduce((s, r) => s + recordDurationMinutes(r), 0),
      normalMinutes: worked.reduce((s, r) => s + (overtimeMap[`${r.projectId}_${r.id}`]?.normalMinutes ?? recordDurationMinutes(r)), 0),
      overtime50Minutes: worked.reduce((s, r) => s + (overtimeMap[`${r.projectId}_${r.id}`]?.overtime50Minutes ?? 0), 0),
      overtime100Minutes: worked.reduce((s, r) => s + (overtimeMap[`${r.projectId}_${r.id}`]?.overtime100Minutes ?? 0), 0),
      standbyMinutes: worked.reduce((s, r) => s + (overtimeMap[`${r.projectId}_${r.id}`]?.standbyMinutes ?? 0), 0),
      records: [...recs].sort((a, b) => String(b.dateKey).localeCompare(String(a.dateKey))),
    });
  }

  // Only emails with a created ficha (workerProfiles) may appear in attendance detail groups; never orphan emails.
  const allKnownEmails = new Set(fichasByEmail.keys());

  const corporateKeys = new Set();
  for (const em of allKnownEmails) {
    if (resolveEffectiveAdminTierForMemberEmail(em, liveProjects, workerProfiles) === 'CORPORATE') {
      corporateKeys.add(em);
    }
  }

  const bodegueroKeys = new Set();
  for (const em of allKnownEmails) {
    if (corporateKeys.has(em)) continue;
    const fichaRole = fichasByEmail.get(em)?.role || null;
    if (fichaRole === 'BODEGUERO') {
      bodegueroKeys.add(em);
      continue;
    }
    if (fichaRole === 'ADMIN' || fichaRole === 'OWNER' || fichaRole === 'SUPERVISOR') continue;
    const isBodProj = liveProjects.some((p) => isProjectBodeguero(p, em));
    const isHigherProj = liveProjects.some((p) => {
      const r = roleForProject(p, em, '');
      return r === 'OWNER' || r === 'ADMIN' || r === 'SUPERVISOR';
    });
    if (isBodProj && !isHigherProj) {
      bodegueroKeys.add(em);
    }
  }

  const resolveEntry = (key) => {
    const clean = normalizeEmail(key) || key;
    if (personByKey.has(clean)) return personByKey.get(clean);
    return {
      email: clean,
      displayName: resolveProfileDisplayName(clean, '', workerProfiles, liveProjects),
      daysCount: 0,
      projectDaysCount: 0,
      bodegaDaysCount: 0,
      casaDaysCount: countActiveAutoCasa(clean, [], new Set()),
      totalMinutes: 0,
      normalMinutes: 0,
      overtime50Minutes: 0,
      overtime100Minutes: 0,
      standbyMinutes: 0,
      records: [],
    };
  };

  const sortMembers = (arr) =>
    [...arr].sort(
      (a, b) =>
        (b.totalMinutes || 0) - (a.totalMinutes || 0) ||
        (b.daysCount || 0) - (a.daysCount || 0) ||
        a.displayName.localeCompare(b.displayName)
    );

  const placedKeys = new Set();
  const groups = [];

  for (const proj of liveProjects) {
    const memberKeys = new Set();
    const candidates = new Set([
      normalizeEmail(proj.ownerEmail),
      ...(proj.adminEmails || []).map(normalizeEmail),
      ...(proj.supervisorEmails || []).map(normalizeEmail),
      ...(proj.editorEmails || []).map(normalizeEmail),
      ...(proj.memberEmails || []).map(normalizeEmail),
      ...(proj.memberProfiles || []).map((mp) => normalizeEmail(mp.email)),
    ]);
    for (const em of candidates) {
      if (!em || !fichasByEmail.has(em) || corporateKeys.has(em) || bodegueroKeys.has(em)) continue;
      const roleInProj = roleForProject(proj, em, '');
      const profRole = (proj.memberProfiles || []).find((mp) => normalizeEmail(mp.email) === em)?.role || 'VIEWER';
      const fichaRole = fichasByEmail.get(em)?.role || 'VIEWER';
      const isGuestOnly = roleInProj === 'VIEWER' && profRole === 'VIEWER' && fichaRole === 'VIEWER';
      if (!isGuestOnly) memberKeys.add(em);
    }

    for (const person of personByKey.values()) {
      const em = person.email;
      if (corporateKeys.has(em) || bodegueroKeys.has(em)) continue;
      if (em.includes('@') && !fichasByEmail.has(em)) continue;
      if (!person.records.some((r) => r.projectId === proj.id)) continue;
      const isExplicitGuest =
        em.includes('@') &&
        (proj.memberEmails || []).some((e) => normalizeEmail(e) === em) &&
        roleForProject(proj, em, '') === 'VIEWER' &&
        (fichasByEmail.get(em)?.role || 'VIEWER') === 'VIEWER';
      if (!isExplicitGuest) memberKeys.add(em);
    }

    const members = sortMembers(
      [...memberKeys].map((k) => {
        placedKeys.add(k);
        return resolveEntry(k);
      })
    );

    groups.push({
      id: `proj_${proj.id}`,
      title: proj.code ? `${proj.code} · ${proj.name}` : proj.name,
      kind: 'PROJECT',
      projectId: proj.id,
      members,
      totalMinutes: members.reduce((s, m) => s + m.totalMinutes, 0),
    });
  }

  if (corporateKeys.size > 0) {
    const members = sortMembers(
      [...corporateKeys].map((k) => {
        placedKeys.add(k);
        return resolveEntry(k);
      })
    );
    groups.push({
      id: 'role_corporate',
      title: 'Corporativo',
      kind: 'CORPORATE',
      projectId: '',
      members,
      totalMinutes: members.reduce((s, m) => s + m.totalMinutes, 0),
    });
  }

  if (bodegueroKeys.size > 0) {
    const members = sortMembers(
      [...bodegueroKeys].map((k) => {
        placedKeys.add(k);
        return resolveEntry(k);
      })
    );
    groups.push({
      id: 'role_bodeguero',
      title: 'Bodeguero',
      kind: 'BODEGUERO',
      projectId: '',
      members,
      totalMinutes: members.reduce((s, m) => s + m.totalMinutes, 0),
    });
  }

  const unassigned = sortMembers(
    [...personByKey.keys()]
      .filter((k) => !placedKeys.has(k) && (!k.includes('@') || fichasByEmail.has(k)))
      .map((k) => resolveEntry(k))
  );
  if (unassigned.length > 0) {
    groups.push({
      id: 'unassigned',
      title: 'Sin proyecto asignado',
      kind: 'UNASSIGNED',
      projectId: '',
      members: unassigned,
      totalMinutes: unassigned.reduce((s, m) => s + m.totalMinutes, 0),
    });
  }

  return { groups, overtimeMap };
}

export const ATTENDANCE_REMINDER_PRESETS = [
  {
    id: 'suave',
    label: 'Suave 30m',
    entryBeforeMinutes: 10,
    entryAfterMinutes: 15,
    entryAfterRepeatMinutes: 30,
    exitBeforeMinutes: 10,
    exitAfterRepeatMinutes: 30,
  },
  {
    id: 'estandar',
    label: 'Estándar 20m',
    entryBeforeMinutes: 10,
    entryAfterMinutes: 5,
    entryAfterRepeatMinutes: 0,
    exitBeforeMinutes: 10,
    exitAfterRepeatMinutes: 20,
  },
  {
    id: 'frecuente',
    label: 'Frecuente 10m',
    entryBeforeMinutes: 15,
    entryAfterMinutes: 5,
    entryAfterRepeatMinutes: 10,
    exitBeforeMinutes: 15,
    exitAfterRepeatMinutes: 10,
  },
  {
    id: 'intensiva',
    label: 'Intensiva 5m',
    entryBeforeMinutes: 15,
    entryAfterMinutes: 5,
    entryAfterRepeatMinutes: 5,
    exitBeforeMinutes: 15,
    exitAfterRepeatMinutes: 5,
  },
];

export function defaultReminderConfig() {
  return {
    enabled: true,
    entryBeforeMinutes: 10,
    entryAfterMinutes: 5,
    entryAfterRepeatMinutes: 0,
    exitBeforeMinutes: 10,
    exitAfterRepeatMinutes: 20,
    mutedProjectIds: [],
  };
}

export function normalizeReminderConfig(raw = {}) {
  const def = defaultReminderConfig();
  const clamp = (val, fallback, max) => {
    const n = Number(val);
    if (!Number.isFinite(n)) return fallback;
    return Math.max(0, Math.min(max, Math.round(n)));
  };
  const mutedList = Array.isArray(raw?.mutedProjectIds)
    ? [...new Set(raw.mutedProjectIds.map((id) => String(id || '').trim()).filter(Boolean))]
    : [];
  return {
    enabled: raw?.enabled !== undefined ? !!raw.enabled : def.enabled,
    entryBeforeMinutes: clamp(raw?.entryBeforeMinutes, def.entryBeforeMinutes, 120),
    entryAfterMinutes: clamp(raw?.entryAfterMinutes, def.entryAfterMinutes, 120),
    entryAfterRepeatMinutes: clamp(raw?.entryAfterRepeatMinutes, def.entryAfterRepeatMinutes, 180),
    exitBeforeMinutes: clamp(raw?.exitBeforeMinutes, def.exitBeforeMinutes, 120),
    exitAfterRepeatMinutes: clamp(raw?.exitAfterRepeatMinutes, def.exitAfterRepeatMinutes, 180),
    mutedProjectIds: mutedList,
  };
}

export function formatMinutesAsHhMm(minuteOfDay) {
  const safe = Math.max(0, Math.min(23 * 60 + 59, Math.floor(Number(minuteOfDay) || 0)));
  const h = Math.floor(safe / 60);
  const m = safe % 60;
  return `${String(h).padStart(2, '0')}:${String(m).padStart(2, '0')}`;
}

export function scheduledWindowForPolicyDate(policy, dateKey) {
  const norm = normalizePolicy(policy || defaultOvertimePolicy());
  const dow = getDayOfWeekFromDateKey(dateKey);
  if (dow == null) return null;
  if (norm.useDailySchedule) {
    const { win } = windowAndMinutesForJsDay(norm, dow);
    return parseScheduleWindow(win);
  }
  return dow === 0 || dow === 6 ? null : [8 * 60, 18 * 60];
}

export function evaluateAttendanceRemindersForDay({
  dateKey,
  nowMinuteOfDay,
  scheduledWindow,
  hasEntryMarked = false,
  hasExitMarked = false,
  config = defaultReminderConfig(),
  firedOccurrenceKeys = [],
  projectLabel = 'Parque',
} = {}) {
  const cfg = normalizeReminderConfig(config);
  if (!cfg.enabled || !scheduledWindow || !dateKey) {
    return { dueNotifications: [], nextTriggerMinuteToday: null };
  }
  const [startMin, endMin] = scheduledWindow;
  if (endMin <= startMin) return { dueNotifications: [], nextTriggerMinuteToday: null };

  const firedSet = firedOccurrenceKeys instanceof Set ? firedOccurrenceKeys : new Set(firedOccurrenceKeys || []);
  const safeNow = Math.max(0, Math.min(23 * 60 + 59, Math.floor(nowMinuteOfDay || 0)));
  const dueNotifications = [];
  const futureCandidates = [];
  const place = String(projectLabel || 'Parque').trim() || 'Parque';
  const startStr = formatMinutesAsHhMm(startMin);
  const endStr = formatMinutesAsHhMm(endMin);

  if (!hasEntryMarked) {
    if (cfg.entryBeforeMinutes > 0) {
      const trigger = Math.max(0, Math.min(23 * 60 + 59, startMin - cfg.entryBeforeMinutes));
      const key = `${dateKey}_entry_before`;
      if (!firedSet.has(key)) {
        if (safeNow >= trigger && safeNow < Math.min(endMin, startMin + 60)) {
          dueNotifications.push({
            occurrenceKey: key,
            kind: 'ENTRY_BEFORE',
            title: `Recordatorio de ingreso · ${place}`,
            body: `Faltan ${cfg.entryBeforeMinutes} min para tu ingreso programado (${startStr}). Marca tu ingreso a parque.`,
            triggerMinuteOfDay: trigger,
          });
        } else if (trigger > safeNow) {
          futureCandidates.push(trigger);
        }
      }
    }
    if (cfg.entryAfterMinutes > 0) {
      const trigger = Math.max(0, Math.min(23 * 60 + 59, startMin + cfg.entryAfterMinutes));
      const key = `${dateKey}_entry_after`;
      if (!firedSet.has(key)) {
        if (safeNow >= trigger && safeNow < endMin) {
          dueNotifications.push({
            occurrenceKey: key,
            kind: 'ENTRY_AFTER',
            title: `Ingreso pendiente · ${place}`,
            body: `Pasaron ${cfg.entryAfterMinutes} min desde tu ingreso programado (${startStr}) y aún no has marcado.`,
            triggerMinuteOfDay: trigger,
          });
        } else if (trigger > safeNow) {
          futureCandidates.push(trigger);
        }
      }
    }
    if (cfg.entryAfterRepeatMinutes > 0) {
      const anchor = cfg.entryAfterMinutes > 0 ? startMin + cfg.entryAfterMinutes : startMin;
      let step = 1;
      let latestDueTrigger = -1;
      let latestDueKey = '';
      let latestDueElapsed = 0;
      let nextFutureTrigger = null;
      while (true) {
        const t = anchor + step * cfg.entryAfterRepeatMinutes;
        if (t >= endMin || t > 23 * 60 + 30) break;
        const key = `${dateKey}_entry_after_repeat_${step}`;
        if (t <= safeNow) {
          latestDueTrigger = t;
          latestDueKey = key;
          latestDueElapsed = t - startMin;
        } else {
          nextFutureTrigger = t;
          break;
        }
        step++;
      }
      if (latestDueTrigger >= 0 && latestDueKey && !firedSet.has(latestDueKey)) {
        dueNotifications.push({
          occurrenceKey: latestDueKey,
          kind: 'ENTRY_AFTER_REPEAT',
          title: `Ingreso pendiente · ${place}`,
          body: `Han pasado ${latestDueElapsed} min desde tu ingreso programado (${startStr}) y aún no has marcado.`,
          triggerMinuteOfDay: latestDueTrigger,
        });
      }
      if (nextFutureTrigger != null) futureCandidates.push(nextFutureTrigger);
    }
  }

  if (!hasExitMarked) {
    if (cfg.exitBeforeMinutes > 0) {
      const trigger = Math.max(0, Math.min(23 * 60 + 59, endMin - cfg.exitBeforeMinutes));
      const key = `${dateKey}_exit_before`;
      if (!firedSet.has(key)) {
        if (safeNow >= trigger && safeNow < endMin + 30) {
          dueNotifications.push({
            occurrenceKey: key,
            kind: 'EXIT_BEFORE',
            title: `Recordatorio de salida · ${place}`,
            body: `Faltan ${cfg.exitBeforeMinutes} min para tu salida programada (${endStr}). No olvides marcar salida de parque.`,
            triggerMinuteOfDay: trigger,
          });
        } else if (trigger > safeNow) {
          futureCandidates.push(trigger);
        }
      }
    }
    if (cfg.exitAfterRepeatMinutes > 0) {
      const maxEndMin = Math.min(endMin + 240, 23 * 60 + 30);
      let step = 1;
      let latestDueTrigger = -1;
      let latestDueKey = '';
      let latestDueStep = 0;
      let nextFutureTrigger = null;
      while (true) {
        const t = endMin + step * cfg.exitAfterRepeatMinutes;
        if (t > maxEndMin) break;
        const key = `${dateKey}_exit_after_${step}`;
        if (t <= safeNow) {
          latestDueTrigger = t;
          latestDueKey = key;
          latestDueStep = step;
        } else {
          nextFutureTrigger = t;
          break;
        }
        step++;
      }
      if (latestDueTrigger >= 0 && latestDueKey && !firedSet.has(latestDueKey)) {
        const elapsedMins = latestDueStep * cfg.exitAfterRepeatMinutes;
        dueNotifications.push({
          occurrenceKey: latestDueKey,
          kind: 'EXIT_AFTER_REPEAT',
          title: `Salida pendiente · ${place}`,
          body: `Tu salida de parque fue a las ${endStr} (hace ${elapsedMins} min) y aún no registras la salida.`,
          triggerMinuteOfDay: latestDueTrigger,
        });
      }
      if (nextFutureTrigger != null) futureCandidates.push(nextFutureTrigger);
    }
  }

  const nextTriggerMinuteToday = futureCandidates.filter((t) => t > safeNow).sort((a, b) => a - b)[0] ?? null;
  return { dueNotifications, nextTriggerMinuteToday };
}

export function countPendingSyncWrites(state) {
  if (!state || typeof state !== 'object') return 0;
  let count = 0;
  for (const p of state.projects || []) {
    if (p?._hasPendingWrites) count++;
  }
  for (const list of Object.values(state.tasksByProject || {})) {
    for (const item of list || []) {
      if (item?._hasPendingWrites) count++;
    }
  }
  for (const list of Object.values(state.attendanceByProject || {})) {
    for (const item of list || []) {
      if (item?._hasPendingWrites) count++;
    }
  }
  for (const list of Object.values(state.approvalsByProject || {})) {
    for (const item of list || []) {
      if (item?._hasPendingWrites) count++;
    }
  }
  for (const w of state.workerProfiles || []) {
    if (w?._hasPendingWrites) count++;
  }
  return count;
}

function ddMmYyyyNumericSortKey(raw) {
  const parts = String(raw || '').trim().split('/');
  if (parts.length !== 3) return 0;
  const d = Number(parts[0]);
  const m = Number(parts[1]);
  const y = Number(parts[2]);
  if (!Number.isInteger(d) || !Number.isInteger(m) || !Number.isInteger(y)) return 0;
  return y * 10000 + m * 100 + d;
}

export function sortHoistTasksBySecondDateDesc(tasks) {
  return [...(tasks || [])].sort((a, b) => {
    const ka = ddMmYyyyNumericSortKey(a?.secondPartDate);
    const kb = ddMmYyyyNumericSortKey(b?.secondPartDate);
    if (kb !== ka) return kb - ka;
    const ka1 = ddMmYyyyNumericSortKey(a?.firstPartDate);
    const kb1 = ddMmYyyyNumericSortKey(b?.firstPartDate);
    if (kb1 !== ka1) return kb1 - ka1;
    return (a?.sortOrder || 0) - (b?.sortOrder || 0);
  });
}

export function filterProjectTasksForUi({
  tasks = [],
  projectType = 'POLIPASTO',
  searchQuery = '',
  statusFilter = 'ALL',
  hideCertified = false,
  sortBySecondDateDesc = false,
}) {
  const isHoist = projectType === 'POLIPASTO';
  const q = String(searchQuery || '').trim().toLowerCase();
  const filtered = (tasks || []).filter((task) => {
    if (!task || task.deleted) return false;
    const matchesQuery =
      !q ||
      String(task.title || '').toLowerCase().includes(q) ||
      String(task.subtitle || '').toLowerCase().includes(q) ||
      String(task.observation || '').toLowerCase().includes(q);
    if (!matchesQuery) return false;
    const pct = Number(task.progressPercent || 0);
    const hoistDone = !!task.secondPartDate && task.hoistResult !== 'NO_CERTIFICADO';
    let matchesFilter = true;
    if (statusFilter === 'PENDING') {
      matchesFilter = pct === 0;
    } else if (statusFilter === 'IN_PROGRESS') {
      matchesFilter = isHoist ? !hoistDone && pct > 0 && pct < 100 : pct > 0 && pct < 100;
    } else if (statusFilter === 'COMPLETED') {
      matchesFilter = isHoist ? hoistDone : pct >= 100;
    }
    if (!matchesFilter) return false;
    if (isHoist && hideCertified && hoistDone) return false;
    return true;
  });
  if (isHoist && sortBySecondDateDesc) {
    return sortHoistTasksBySecondDateDesc(filtered);
  }
  return [...filtered].sort((a, b) => (a?.sortOrder || 0) - (b?.sortOrder || 0));
}

export function normalizeAppRelease(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const code = Number(raw.latestVersionCode);
  const versionName = String(raw.latestVersionName || '').trim().slice(0, 40);
  const url = String(raw.apkDownloadUrl || '').trim().slice(0, 500);
  if (
    !Number.isInteger(code) ||
    code < 1 ||
    code > 1000000 ||
    !versionName ||
    url.length < 10 ||
    !/^https:\/\/[^\s]+$/.test(url)
  ) {
    return null;
  }
  return {
    latestVersionCode: code,
    latestVersionName: versionName,
    apkDownloadUrl: url,
    releaseNotes: String(raw.releaseNotes || '').trim().slice(0, 400),
    mandatory: !!raw.mandatory,
    notificationsEnabled: raw.notificationsEnabled !== false,
    publishedAtMillis: Number(raw.publishedAtMillis) || 0,
    publishedByEmail: normalizeEmail(raw.publishedByEmail || ''),
  };
}

export function buildAppReleaseShareText({
  versionCode,
  versionName,
  apkDownloadUrl,
  releaseNotes = '',
  mandatory = false,
  publishedByLabel = '',
}) {
  const lines = [
    'NUEVA ACTUALIZACIÓN · AVANCE WTG',
    `Versión: v${String(versionName || '').trim()} (código ${Number(versionCode) || 0})`,
  ];
  if (mandatory) {
    lines.push('Prioridad: Obligatoria');
  }
  const cleanNotes = String(releaseNotes || '').trim();
  if (cleanNotes) {
    lines.push(`Novedades: ${cleanNotes}`);
  }
  const cleanPublisher = String(publishedByLabel || '').trim();
  if (cleanPublisher) {
    lines.push(`Publicado por: ${cleanPublisher}`);
  }
  lines.push(`Descarga APK: ${String(apkDownloadUrl || '').trim()}`);
  return lines.join('\n');
}

export const INVENTORY_CATEGORIES = [
  { id: 'CONSUMIBLES', label: 'Consumibles', shortLabel: 'Consumibles', icon: '🧴', color: '#0D9488', bgLight: '#CCFBF1', bgDark: '#134E4A' },
  { id: 'HERRAMIENTAS', label: 'Herramientas', shortLabel: 'Herramientas', icon: '🛠️', color: '#D97706', bgLight: '#FEF3C7', bgDark: '#78350F' },
  { id: 'ACCESORIOS', label: 'Accesorios', shortLabel: 'Accesorios', icon: '🧩', color: '#4F46E5', bgLight: '#E0E7FF', bgDark: '#312E81' },
  { id: 'EPP', label: 'EPP', shortLabel: 'EPP', icon: '🦺', color: '#DC2626', bgLight: '#FEE2E2', bgDark: '#7F1D1D' },
  { id: 'EQUIPO_COMPUTACIONAL', label: 'Equipo computacional', shortLabel: 'Computación', icon: '💻', color: '#0284C7', bgLight: '#E0F2FE', bgDark: '#0C4A6E' },
  { id: 'REPUESTO_OTRO', label: 'Repuesto / Otro', shortLabel: 'Repuestos', icon: '⚙️', color: '#7C3AED', bgLight: '#EDE9FE', bgDark: '#4C1D95' },
];

export const INVENTORY_UNITS = [
  { id: 'Unid', label: 'Unid', shortLabel: 'Unid' },
  { id: 'Par', label: 'Par', shortLabel: 'Par' },
  { id: 'Caja', label: 'Caja', shortLabel: 'Caja' },
  { id: 'Rollo', label: 'Rollo', shortLabel: 'Rollo' },
  { id: 'kg', label: 'kg', shortLabel: 'kg' },
  { id: 'lt', label: 'lt', shortLabel: 'lt' },
  { id: 'm', label: 'm', shortLabel: 'm' },
  { id: 'm2', label: 'm² (metro cuadrado)', shortLabel: 'm²' },
  { id: 'set', label: 'set', shortLabel: 'set' },
];

export const INVENTORY_AREAS = [
  { id: 'Bodega', label: 'Bodega' },
  { id: 'Proyecto', label: 'Proyecto' },
  { id: 'Administración', label: 'Administración' },
  { id: 'Prevencion de Riesgos', label: 'Prevención de Riesgos' },
  { id: 'Gerencia', label: 'Gerencia' },
  { id: 'TI', label: 'TI' },
];

export function inventoryCategoryMeta(categoryId) {
  const clean = String(categoryId || '').trim().toUpperCase();
  return INVENTORY_CATEGORIES.find((c) => c.id === clean) || INVENTORY_CATEGORIES[INVENTORY_CATEGORIES.length - 1];
}

export function inventoryUnitMeta(unitId) {
  const raw = String(unitId || '').trim();
  const clean = raw.toLowerCase();
  if (clean === 'm²' || clean === 'metro cuadrado') {
    return INVENTORY_UNITS.find((u) => u.id === 'm2');
  }
  return INVENTORY_UNITS.find((u) => u.id.toLowerCase() === clean) || INVENTORY_UNITS[0];
}

export function inventoryAreaMeta(areaId) {
  const raw = String(areaId || '').trim();
  if (!raw) return INVENTORY_AREAS[0];
  const clean = raw.toLowerCase();
  if (clean === 'administracion' || clean === 'administración') return INVENTORY_AREAS[2];
  if (clean === 'prevencion de riesgos' || clean === 'prevención de riesgos') return INVENTORY_AREAS[3];
  return INVENTORY_AREAS.find((a) => a.id.toLowerCase() === clean) || INVENTORY_AREAS[0];
}

export function formatInventoryQty(value) {
  const num = Number(value);
  if (!Number.isFinite(num) || num <= 0) return '0';
  const rounded = Math.round(num * 100) / 100;
  const intVal = Math.round(rounded);
  if (Math.abs(rounded - intVal) < 1e-6) return String(intVal);
  return rounded.toFixed(2).replace(/0+$/, '').replace(/\.$/, '');
}

export function eligibleConsumableProjectsForUser(projects, capabilities, emailLower, uid) {
  const active = (projects || []).filter((p) => !p.deleted);
  const preview = capabilities?.activePreview;
  if (preview) {
    if (preview.role === 'VIEWER' || preview.role === 'BODEGUERO' || preview.tier === 'CORPORATE') return [];
    return active;
  }
  if (capabilities?.isOfficialBodegueroOnly) return [];
  if (capabilities?.effectiveAdminTier === 'CORPORATE') return [];
  const cleanEmail = normalizeEmail(emailLower);
  return active.filter((p) => {
    const role = roleForProject(p, cleanEmail, uid);
    const tier = adminTierForEmail(p, cleanEmail);
    if (!role || role === 'VIEWER') return false;
    if (role === 'ADMIN' && tier === 'CORPORATE') return false;
    if (role === 'BODEGUERO') {
      return !!(
        capabilities?.isTemporaryBodeguero ||
        capabilities?.isAnyAdminEffective ||
        capabilities?.isAnySupervisorEffective
      );
    }
    return role === 'OWNER' || role === 'ADMIN' || role === 'SUPERVISOR' || role === 'EDITOR';
  });
}

export function viewableConsumableProjectsForUser(projects, capabilities, emailLower, uid) {
  const active = (projects || []).filter((p) => !p.deleted);
  const preview = capabilities?.activePreview;
  if (preview) {
    if (preview.role === 'VIEWER' || preview.tier === 'CORPORATE') return [];
    return active;
  }
  if (capabilities?.isOfficialBodegueroOnly) return active;
  if (capabilities?.effectiveAdminTier === 'CORPORATE') return [];
  const editable = eligibleConsumableProjectsForUser(active, capabilities, emailLower, uid);
  const isMgr = !!capabilities?.isBodegueroEffective || !!capabilities?.isPlatinumEffective;
  if (!isMgr) return editable;
  const seen = new Set(editable.map((p) => p.id));
  const combined = [...editable];
  active.forEach((p) => {
    if (!seen.has(p.id)) {
      seen.add(p.id);
      combined.push(p);
    }
  });
  return combined;
}

export function canUserAccessConsumableLists(projects, capabilities, emailLower, uid) {
  const active = (projects || []).filter((p) => !p.deleted);
  const preview = capabilities?.activePreview;
  if (preview) {
    return preview.role !== 'VIEWER' && preview.tier !== 'CORPORATE' && active.length > 0;
  }
  if (capabilities?.isOfficialBodegueroOnly) return active.length > 0;
  if (capabilities?.effectiveAdminTier === 'CORPORATE') return false;
  return eligibleConsumableProjectsForUser(active, capabilities, emailLower, uid).length > 0;
}

export function groupConsumableLogsByDate(logs) {
  const map = new Map();
  (logs || []).forEach((entry) => {
    const dk = String(entry?.dateKey || '').trim() || 'sin-fecha';
    if (!map.has(dk)) {
      map.set(dk, {
        dateKey: dk,
        displayDate: entry?.displayDate || dk,
        totalQuantity: 0,
        entries: [],
      });
    }
    const bucket = map.get(dk);
    const q = Math.max(0, Number(entry?.quantity) || 0);
    bucket.totalQuantity = Math.round((bucket.totalQuantity + q) * 100) / 100;
    bucket.entries.push(entry);
  });
  return Array.from(map.values()).sort((a, b) => b.dateKey.localeCompare(a.dateKey));
}

export function normalizeConsumableLineSequence(items) {
  return (items || []).map((line, idx) => ({
    ...line,
    seqOrder: idx + 1,
  }));
}

export function normalizeConsumableAssignedStages(raw) {
  if (!Array.isArray(raw)) return [];
  const out = [];
  const seen = new Set();
  for (const item of raw) {
    const clean = String(item || '').trim().slice(0, 80);
    if (!clean) continue;
    const key = clean.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    out.push(clean);
    if (out.length >= 20) break;
  }
  return out;
}

export function resolvedConsumableLineAssignedStages(line) {
  return normalizeConsumableAssignedStages(line?.assignedStages);
}

export function resolvedConsumableEntryAssignedLabels(entry) {
  const clean = normalizeConsumableAssignedStages(entry?.assignedStages);
  if (clean.length > 0) return clean;
  const proc = String(entry?.processName || '').trim();
  return proc ? [proc] : [];
}

export function resolveConsumableAssignableScope(project = null, projectTasks = []) {
  const taskStageNames = [];
  for (const t of projectTasks || []) {
    if (!t || t.deleted) continue;
    for (const st of t.stages || []) {
      const name = String(st?.name || '').trim().slice(0, 80);
      if (name) taskStageNames.push(name);
    }
  }
  const pType = String(project?.projectType || '').trim().toUpperCase();
  let categoryTitle = 'Etapas / Procesos';
  let itemSingular = 'Etapa';
  let defaults = DEFAULT_REPAIR_STAGES;
  if (pType === 'LIMPIEZA') {
    categoryTitle = 'Partes de la turbina';
    itemSingular = 'Parte';
    defaults = DEFAULT_CLEANING_PARTS;
  } else if (pType === 'REPARACION') {
    categoryTitle = 'Etapas de reparación';
    itemSingular = 'Etapa';
    defaults = DEFAULT_REPAIR_STAGES;
  }
  const merged = normalizeConsumableAssignedStages([...taskStageNames, ...defaults]);
  return {
    categoryTitle,
    itemSingular,
    options: merged,
  };
}

function normalizeConsumableMatchKey(raw) {
  return String(raw || '')
    .trim()
    .toLowerCase()
    .replace(/\s+/g, ' ');
}

export function autoMatchConsumableLineToInventory(line, inventoryItems = [], projectInventoryItems = []) {
  const activeCentral = (inventoryItems || []).filter((it) => it && !it.deleted && it.id);
  const activeProjIds = new Set(
    (projectInventoryItems || [])
      .filter((it) => it && !it.deleted && (it.inventoryItemId || it.id))
      .map((it) => it.inventoryItemId || it.id)
  );

  const existingId = String(line?.inventoryItemId || '').trim();
  if (existingId && (activeProjIds.has(existingId) || activeCentral.some((it) => it.id === existingId))) {
    return existingId;
  }

  const pickBest = (candidates) => {
    if (!candidates || candidates.length === 0) return '';
    const inProj = candidates.filter((c) => activeProjIds.has(c.id));
    const pool = inProj.length > 0 ? inProj : candidates;
    return pool.slice().sort((a, b) => (Number(b.quantity) || 0) - (Number(a.quantity) || 0))[0]?.id || '';
  };

  const lineCode = normalizeConsumableMatchKey(line?.code);
  const lineName = normalizeConsumableMatchKey(line?.name);
  const lineBrand = normalizeConsumableMatchKey(line?.brand);

  if (lineCode) {
    const byCode = activeCentral.filter((it) => normalizeConsumableMatchKey(it.code) === lineCode);
    const picked = pickBest(byCode);
    if (picked) return picked;
  }

  if (lineName) {
    if (lineBrand) {
      const byNameAndBrand = activeCentral.filter(
        (it) =>
          normalizeConsumableMatchKey(it.name) === lineName &&
          normalizeConsumableMatchKey(it.brand) === lineBrand
      );
      const picked = pickBest(byNameAndBrand);
      if (picked) return picked;
    }
    const byExactName = activeCentral.filter((it) => normalizeConsumableMatchKey(it.name) === lineName);
    const picked = pickBest(byExactName);
    if (picked) return picked;
  }

  return '';
}

export const INVENTORY_CONDITIONS = [
  { id: 'NUEVO', label: 'Nuevo', tone: 'good' },
  { id: 'BUENO', label: 'Bueno', tone: 'good' },
  { id: 'REGULAR', label: 'Regular', tone: 'warn' },
  { id: 'CON_OBSERVACION', label: 'Con Observación', tone: 'warn' },
  { id: 'DANADO', label: 'Dañado', tone: 'danger' },
];

export const INVENTORY_CONTROL_TYPES = [
  { id: 'NORMAL', label: 'Normal' },
  { id: 'CONTROLADO', label: 'Controlado' },
];

export const INVENTORY_CONTROL_REASONS = [
  { id: '', label: 'General' },
  { id: 'STOCK', label: 'Stock mínimo' },
  { id: 'MAINTENANCE', label: 'Mantenimiento / Estado' },
  { id: 'BOTH', label: 'Stock y Mantenimiento' },
];

export const INVENTORY_MOVEMENT_TYPES = [
  { id: 'INGRESO', label: 'Ingreso', icon: '📥' },
  { id: 'EGRESO', label: 'Egreso', icon: '📤' },
  { id: 'DEVOLUCION', label: 'Devolución', icon: '↩️' },
];

export const INVENTORY_INGRESO_REASONS = [
  { id: 'COMPRA', label: 'Compra / Reposición' },
  { id: 'DEVOLUCION_PROYECTO', label: 'Devolución proyecto' },
  { id: 'CONTEO_INICIAL', label: 'Carga inicial' },
  { id: 'AJUSTE_TRASPASO', label: 'Ajuste / Traspaso' },
];

export const INVENTORY_EGRESO_REASONS = [
  { id: 'DESPACHO_PROYECTO', label: 'Despacho a proyecto', defaultDest: 'PROYECTO' },
  { id: 'VENTA', label: 'Venta', defaultDest: 'OTRO' },
  { id: 'DEVOLUCION_PROVEEDOR', label: 'Devolución a proveedor', defaultDest: 'OTRO' },
  { id: 'BAJA_MERMA', label: 'Baja / Merma', defaultDest: 'OTRO' },
  { id: 'OTRO', label: 'Otro egreso', defaultDest: 'OTRO' },
];

export const PROJECT_INVENTORY_ORIGINS = [
  { id: 'BODEGA_DESPACHO', label: 'Despacho Bodega Central', shortBadge: 'Bodega' },
  { id: 'BODEGA_SIN_DESCUENTO', label: 'Bodega (sin descontar Central)', shortBadge: 'Bodega s/desc' },
  { id: 'COMPRA_DIRECTA', label: 'Compra directa a proyecto', shortBadge: 'Compra directa' },
];

export function projectInventoryOriginMeta(originType) {
  const clean = String(originType || '').trim().toUpperCase();
  return PROJECT_INVENTORY_ORIGINS.find((o) => o.id === clean) || PROJECT_INVENTORY_ORIGINS[0];
}

export function inventoryMovementReasonLabel(reason, movementType = 'INGRESO') {
  const map = {
    COMPRA: 'Compra',
    DEVOLUCION_PROYECTO: 'Devolución proyecto',
    CONTEO_INICIAL: 'Carga inicial',
    AJUSTE_TRASPASO: 'Ajuste / Traspaso',
    DESPACHO_PROYECTO: 'Despacho a proyecto',
    VENTA: 'Venta',
    DEVOLUCION_PROVEEDOR: 'Dev. a proveedor',
    BAJA_MERMA: 'Baja / Merma',
    COMPRA_DIRECTA_PROYECTO: 'Compra directa proyecto',
    BODEGA_SIN_DESCUENTO: 'Bodega s/desc',
    CONSUMO_PROYECTO: 'Consumo proyecto',
    OTRO: 'Otro',
  };
  const key = String(reason || '').trim().toUpperCase();
  if (map[key]) return map[key];
  const mt = String(movementType || '').trim().toUpperCase();
  return INVENTORY_MOVEMENT_TYPES.find((m) => m.id === mt)?.label || 'Movimiento';
}

export const BUILT_IN_CORE_TEC_CONSUMABLES_TEMPLATE = {
  id: 'builtin_coretec_palas',
  name: 'Estándar Palas / Laminación',
  description: 'Planilla estándar de consumibles para reparación de palas (37 ítems).',
  categoryLabel: 'Laminación',
  isBuiltIn: true,
  items: [
    { name: 'Peel ply 450mm', unit: 'm' },
    { name: 'Breather Fab 400mm 150g', unit: 'm' },
    { name: 'Release', unit: 'm' },
    { name: 'TX 1199gms ancho 630mm', unit: 'm' },
    { name: 'Biax 600grm', unit: 'm' },
    { name: 'BIAX 1200 grm br 60mm', unit: 'm' },
    { name: 'UD 600 grms 600mm', unit: 'm' },
    { name: 'Fibra Curada Biax 600', unit: 'm' },
    { name: 'NYLON PIPE 8MM', unit: 'm' },
    { name: 'Rodillos aireadores', unit: 'Unid' },
    { name: 'Lija 125 diam 60 gra sin agujeros', unit: 'Caja' },
    { name: 'Lija 150 diam 60 gra con agujeros', unit: 'Caja' },
    { name: 'Platos de respaldo lijas 125mm', unit: 'Unid' },
    { name: 'Espátulas plásticas 400mm X 100mm', unit: 'Unid' },
    { name: 'Espátulas plásticas 150mm X 100mm', unit: 'Unid' },
    { name: 'BAGGINS FILM PA 1350mm 50MY', unit: 'm' },
    { name: 'SEALANT TAPE HIGH TEM', unit: 'm' },
    { name: 'KIT TOP COAT 12 RAL7035 1KG', unit: 'set' },
    { name: 'KIT TOP COAT 12 RAL3020 1KG', unit: 'set' },
    { name: 'TOP COAT THINNER FAST 1KG', unit: 'Unid' },
    { name: 'SIKAFORCE 800 RED', unit: 'Unid' },
    { name: 'SIKAFORCE 818 L07 195gsm', unit: 'Unid' },
    { name: 'AMPREG 30 1,26KG PACK FAST', unit: 'set' },
    { name: 'Ampreg 30 R/H STD 1.26', unit: 'set' },
    { name: 'Ampreg 30 R/H STD 4.66', unit: 'set' },
    { name: 'Flash tape 50mm', unit: 'Rollo' },
    { name: 'Flash tape 30mm', unit: 'Rollo' },
    { name: 'Trajes tyveks', unit: 'Unid' },
    { name: 'Guantes de nitrilo', unit: 'Caja' },
    { name: 'Mangas pasteleras', unit: 'Unid' },
    { name: 'Cinta de Papel', unit: 'Rollo' },
    { name: 'Duko', unit: 'Unid' },
    { name: 'Paños', unit: 'Unid' },
    { name: 'Lija Disco 1000 Hoja', unit: 'Unid' },
    { name: 'Guante Multiflex', unit: 'Par' },
    { name: 'Disco de Corte', unit: 'Unid' },
    { name: 'Plumones', unit: 'Unid' },
  ],
};

export function parseQuickConsumableTextLines(rawText) {
  return String(rawText || '')
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter(Boolean)
    .map((line) => {
      const parts = line.split(/[|;\t]/);
      const cleanName = String(parts[0] || '').trim().slice(0, 80);
      if (!cleanName) return null;
      const rawUnit = String(parts[1] || '').trim().toLowerCase();
      let unit = 'Unid';
      if (['mts', 'metro', 'metros', 'm'].includes(rawUnit)) unit = 'm';
      else if (['c/u', 'cu', 'und', 'unidad', 'unidades', 'unid'].includes(rawUnit)) unit = 'Unid';
      else if (['caja', 'cajas'].includes(rawUnit)) unit = 'Caja';
      else if (['par', 'pares'].includes(rawUnit)) unit = 'Par';
      else if (['rollo', 'rollos'].includes(rawUnit)) unit = 'Rollo';
      else if (['kit', 'kits', 'set'].includes(rawUnit)) unit = 'set';
      else if (rawUnit) unit = inventoryUnitMeta(rawUnit).id;
      return { name: cleanName, unit, code: '', brand: '' };
    })
    .filter(Boolean)
    .slice(0, 80);
}

export const INVENTORY_REQUEST_STATUSES = [
  { id: 'PENDING', label: 'Pendiente' },
  { id: 'APPROVED_DISPATCHED', label: 'Aprobada y despachada' },
  { id: 'PARTIAL_DISPATCHED', label: 'Despacho parcial' },
  { id: 'REJECTED', label: 'Rechazada' },
];

export function inventoryCategorySupportsCondition(categoryId) {
  return String(categoryId || '').trim().toUpperCase() !== 'CONSUMIBLES';
}

export function inventoryConditionMeta(conditionId, categoryId = '') {
  if (categoryId && !inventoryCategorySupportsCondition(categoryId)) return null;
  const clean = String(conditionId || '').trim().toUpperCase();
  if (!clean) return INVENTORY_CONDITIONS[1]; // Bueno default
  return (
    INVENTORY_CONDITIONS.find((c) => c.id === clean || c.label.toUpperCase() === clean) ||
    INVENTORY_CONDITIONS[1]
  );
}

export function inventoryControlTypeMeta(controlType) {
  const clean = String(controlType || '').trim().toUpperCase();
  return clean === 'CONTROLADO' ? INVENTORY_CONTROL_TYPES[1] : INVENTORY_CONTROL_TYPES[0];
}

export function inventoryRequestStatusMeta(status) {
  const clean = String(status || '').trim().toUpperCase();
  return INVENTORY_REQUEST_STATUSES.find((s) => s.id === clean) || INVENTORY_REQUEST_STATUSES[0];
}

function parseIsoDateKeyToEpochDay(isoDate) {
  const clean = String(isoDate || '').trim();
  if (!/^\d{4}-\d{2}-\d{2}$/.test(clean)) return null;
  const [y, m, d] = clean.split('-').map((n) => parseInt(n, 10));
  if (!y || !m || !d) return null;
  const utc = Date.UTC(y, m - 1, d);
  return Math.floor(utc / 86400000);
}

export function evaluateInventoryItemAlerts(item, todayIso = currentTodayDateKey()) {
  const qty = Math.max(0, Number(item?.quantity) || 0);
  const minStock = Math.max(0, Number(item?.minStock) || 0);
  const isOutOfStock = qty <= 0;
  const isLowStock = !isOutOfStock && minStock > 0 && qty <= minStock;

  const rawAlertDays = Number(item?.expiryAlertDays);
  const alertDays = Number.isFinite(rawAlertDays) ? Math.max(1, Math.min(365, Math.round(rawAlertDays))) : 30;
  const todayEpoch = parseIsoDateKeyToEpochDay(todayIso);
  const expiryEpoch = parseIsoDateKeyToEpochDay(item?.expiryDate);
  const daysUntilExpiry = todayEpoch != null && expiryEpoch != null ? expiryEpoch - todayEpoch : null;
  const isExpired = daysUntilExpiry != null && daysUntilExpiry < 0;
  const isExpiringSoon = daysUntilExpiry != null && daysUntilExpiry >= 0 && daysUntilExpiry <= alertDays;

  const condMeta = inventoryCategorySupportsCondition(item?.category)
    ? inventoryConditionMeta(item?.condition, item?.category)
    : null;
  const isDamaged = condMeta?.id === 'DANADO';
  const needsAttentionCondition =
    !!condMeta && ['REGULAR', 'CON_OBSERVACION', 'DANADO'].includes(condMeta.id);
  const isControlled = inventoryControlTypeMeta(item?.controlType).id === 'CONTROLADO';
  const isControlledAttention =
    isControlled && (isOutOfStock || isLowStock || isExpired || isExpiringSoon || needsAttentionCondition);

  return {
    isOutOfStock,
    isLowStock,
    isExpired,
    isExpiringSoon,
    daysUntilExpiry,
    isDamaged,
    needsAttentionCondition,
    isControlledAttention,
    hasAnyAlert:
      isOutOfStock ||
      isLowStock ||
      isExpired ||
      isExpiringSoon ||
      needsAttentionCondition ||
      isControlledAttention,
  };
}

export function resolveInventoryAccessProfile(projects, capabilities, emailLower, uid) {
  const activeProjects = (projects || []).filter((p) => !p.deleted);
  const preview = capabilities?.activePreview;
  if (preview) {
    const isCorp = preview.tier === 'CORPORATE';
    const isViewer = preview.role === 'VIEWER';
    const isPlat = preview.tier === 'PLATINUM';
    const isBodOnly = preview.role === 'BODEGUERO';
    const isGold = !isCorp && !isPlat && preview.role === 'ADMIN';
    const isMgr = !isCorp && (isPlat || isBodOnly);
    const hasProj = activeProjects.length > 0;
    const canProjView = !isCorp && !isViewer && !isBodOnly && hasProj;
    const canDirectProj = !isCorp && (isPlat || isBodOnly || isGold) && hasProj;
    const canConsumablesView = !isCorp && !isViewer && hasProj;
    const canConsumablesEdit = !isCorp && !isViewer && !isBodOnly && hasProj;
    return {
      isWarehouseManager: isMgr,
      isProjectUser: !isMgr && canProjView,
      isOfficialBodegueroOnly: isBodOnly,
      canAccessWarehouseCentralView: isMgr,
      canAccessProjectInventoryView: canProjView,
      hasSeparatedDualInventoryViews: isMgr && canProjView,
      canViewWarehouseStock: !isCorp,
      canEditWarehouse: isMgr,
      canRegisterMovements: isMgr,
      canApproveRequests: isMgr,
      canDirectProjectEntry: canDirectProj,
      canRequestViaCart: canProjView,
      canAccessConsumableLists: canConsumablesView,
      canEditConsumableLists: canConsumablesEdit,
    };
  }

  const isBodegueroFull = !!capabilities?.isBodegueroEffective;
  const isBodOnly = !!capabilities?.isOfficialBodegueroOnly;
  const isCorpOnly = capabilities?.effectiveAdminTier === 'CORPORATE' && !isBodegueroFull;
  const isPureCorp = capabilities?.effectiveAdminTier === 'CORPORATE';
  const isMgr = isBodegueroFull || (!isCorpOnly && !!capabilities?.isPlatinumEffective);
  const eligible = eligibleConsumableProjectsForUser(activeProjects, capabilities, emailLower, uid);
  const canProjView =
    !isBodOnly &&
    !isPureCorp &&
    (eligible.length > 0 || !!capabilities?.isPlatinumEffective || !!capabilities?.isTemporaryBodeguero);
  const canDirectProj = (isBodegueroFull || !!capabilities?.isNonCorporateAdmin) && activeProjects.length > 0;
  const canConsumablesView = canUserAccessConsumableLists(activeProjects, capabilities, emailLower, uid);
  const canConsumablesEdit = !isBodOnly && !isPureCorp && eligible.length > 0;
  return {
    isWarehouseManager: isMgr,
    isProjectUser: !isMgr && !isPureCorp && eligible.length > 0,
    isOfficialBodegueroOnly: isBodOnly,
    canAccessWarehouseCentralView: isMgr,
    canAccessProjectInventoryView: canProjView,
    hasSeparatedDualInventoryViews: isMgr && canProjView,
    canViewWarehouseStock: !isCorpOnly,
    canEditWarehouse: isMgr,
    canRegisterMovements: isMgr,
    canApproveRequests: isMgr,
    canDirectProjectEntry: canDirectProj,
    canRequestViaCart: !isBodOnly && !isPureCorp && eligible.length > 0,
    canAccessConsumableLists: canConsumablesView,
    canEditConsumableLists: canConsumablesEdit,
  };
}

export function canDirectProjectEntryOnProject(project, capabilities, emailLower, uid) {
  if (!project || project.deleted) return false;
  const preview = capabilities?.activePreview;
  if (preview) {
    const isCorp = preview.tier === 'CORPORATE';
    const isPlat = preview.tier === 'PLATINUM';
    const isBodOnly = preview.role === 'BODEGUERO';
    const isGold = !isCorp && !isPlat && preview.role === 'ADMIN';
    return !isCorp && (isPlat || isBodOnly || isGold);
  }
  if (capabilities?.isBodegueroEffective || capabilities?.isPlatinumEffective) return true;
  if (!capabilities?.isNonCorporateAdmin) return false;
  const cleanEmail = normalizeEmail(emailLower);
  const role = roleForProject(project, cleanEmail, uid);
  const tier = adminTierForEmail(project, cleanEmail);
  return role === 'OWNER' || (role === 'ADMIN' && tier !== 'CORPORATE') || role === 'BODEGUERO';
}

export function normalizeInventoryGroupKey(raw) {
  return String(raw || '')
    .trim()
    .replace(/\s+/g, ' ')
    .toLowerCase();
}

export function buildInventoryItemGroups(items = [], groupSimilar = true) {
  const list = Array.isArray(items) ? items : [];
  if (list.length === 0) return [];

  if (!groupSimilar) {
    return list.map((item, idx) => {
      const alerts = evaluateInventoryItemAlerts(item);
      const qty = Math.max(0, Number(item?.quantity) || 0);
      const unitMeta = inventoryUnitMeta(item?.unit);
      const cleanBrand = String(item?.brand || '').trim();
      const cleanLoc = String(item?.location || '').trim();
      return {
        key: `single_${item?.id || `row_${idx}`}`,
        title: String(item?.name || 'Ítem'),
        items: [item],
        isGrouped: false,
        totalQuantity: qty,
        unitSummary: `${formatInventoryQty(qty)} ${unitMeta.shortLabel}`,
        distinctBrands: cleanBrand ? [cleanBrand] : [],
        distinctLocations: cleanLoc ? [cleanLoc] : [],
        hasAnyAlert: alerts.hasAnyAlert,
        hasCriticalAlert: alerts.isExpired || alerts.isDamaged,
      };
    });
  }

  const buckets = new Map();
  const bucketExplicitTitle = new Map();
  for (const item of list) {
    const explicit = String(item?.groupName || '').trim();
    const bucketKey = explicit
      ? `grp:${normalizeInventoryGroupKey(explicit)}`
      : `name:${normalizeInventoryGroupKey(item?.name)}`;
    if (explicit && !bucketExplicitTitle.has(bucketKey)) {
      bucketExplicitTitle.set(bucketKey, explicit);
    }
    if (!buckets.has(bucketKey)) buckets.set(bucketKey, []);
    buckets.get(bucketKey).push(item);
  }

  const result = [];
  for (const [bucketKey, groupItems] of buckets.entries()) {
    const hasExplicitGroup = bucketKey.startsWith('grp:');
    if (!hasExplicitGroup && groupItems.length <= 1) {
      const item = groupItems[0];
      const alerts = evaluateInventoryItemAlerts(item);
      const qty = Math.max(0, Number(item?.quantity) || 0);
      const unitMeta = inventoryUnitMeta(item?.unit);
      const cleanBrand = String(item?.brand || '').trim();
      const cleanLoc = String(item?.location || '').trim();
      result.push({
        key: `single_${item?.id || bucketKey}`,
        title: String(item?.name || 'Ítem'),
        items: groupItems,
        isGrouped: false,
        totalQuantity: qty,
        unitSummary: `${formatInventoryQty(qty)} ${unitMeta.shortLabel}`,
        distinctBrands: cleanBrand ? [cleanBrand] : [],
        distinctLocations: cleanLoc ? [cleanLoc] : [],
        hasAnyAlert: alerts.hasAnyAlert,
        hasCriticalAlert: alerts.isExpired || alerts.isDamaged,
      });
    } else {
      const title = bucketExplicitTitle.get(bucketKey) || String(groupItems[0]?.name || '').trim() || 'Grupo';
      const totalQty = groupItems.reduce((sum, it) => sum + Math.max(0, Number(it?.quantity) || 0), 0);
      const units = [...new Set(groupItems.map((it) => inventoryUnitMeta(it?.unit).shortLabel))];
      const unitSummary =
        units.length === 1
          ? `${formatInventoryQty(totalQty)} ${units[0]}`
          : `${formatInventoryQty(totalQty)} mixto`;
      const brands = [...new Set(groupItems.map((it) => String(it?.brand || '').trim()).filter(Boolean))];
      const locs = [...new Set(groupItems.map((it) => String(it?.location || '').trim()).filter(Boolean))];
      const itemAlerts = groupItems.map((it) => evaluateInventoryItemAlerts(it));
      result.push({
        key: bucketKey,
        title,
        items: groupItems,
        isGrouped: true,
        totalQuantity: totalQty,
        unitSummary,
        distinctBrands: brands,
        distinctLocations: locs,
        hasAnyAlert: itemAlerts.some((a) => a.hasAnyAlert),
        hasCriticalAlert: itemAlerts.some((a) => a.isExpired || a.isDamaged),
      });
    }
  }
  return result;
}

export function isOfficialBodegueroMember(project = null, email = '', workerProfiles = []) {
  const clean = normalizeEmail(email);
  if (!clean) return false;
  const profile = resolveWorkerProfileForIdentity(workerProfiles, clean);
  if (profile?.temporaryWarehouseKeeper) return false;
  if (project) {
    if (isProjectAdmin(project, clean) || isProjectSupervisor(project, clean)) return false;
  }
  const role = String(profile?.role || '').trim().toUpperCase();
  if (role === 'BODEGUERO') return true;
  if (role === 'ADMIN' || role === 'OWNER' || role === 'SUPERVISOR') return false;
  return !!project &&
    isProjectBodeguero(project, clean) &&
    role !== 'EDITOR' &&
    role !== 'VIEWER';
}

export function groupAttendanceRecordsForHistory(records = []) {
  if (!Array.isArray(records) || records.length === 0) return [];
  const buckets = [];
  const bucketIndexByKey = new Map();

  const exactCrewKey = (rec, overrideWorkType = null, overrideModality = null) => {
    const wt = String(overrideWorkType || rec?.workType || 'PROYECTO').trim().toUpperCase();
    const mod = wt === 'PROYECTO'
      ? clampModalityForWorkType('PROYECTO', overrideModality || rec?.modality)
      : 'NORMAL';
    return [
      String(rec?.dateKey || '').trim(),
      String(rec?.projectId || '').trim(),
      wt,
      String(rec?.customActivityId || '').trim(),
      mod,
      normalizeTimeHhMm(rec?.entryTime),
      normalizeTimeHhMm(rec?.lunchTime),
      normalizeTimeHhMm(rec?.exitTime),
      normalizeEmail(rec?.markedByEmail),
      String(rec?.id || '').startsWith('auto_') ? 'AUTO' : 'REAL',
    ].join('|');
  };

  const deferredProjectBodega = [];
  for (const rec of records) {
    const wt = String(rec?.workType || 'PROYECTO').trim().toUpperCase();
    const isRealProjBod =
      !String(rec?.id || '').startsWith('auto_') &&
      !!rec?.projectId &&
      !isStandaloneAttendanceProjectId(rec.projectId) &&
      wt === 'BODEGA';
    if (isRealProjBod) {
      deferredProjectBodega.push(rec);
    } else {
      const k = exactCrewKey(rec);
      if (bucketIndexByKey.has(k)) {
        buckets[bucketIndexByKey.get(k)].records.push(rec);
      } else {
        bucketIndexByKey.set(k, buckets.length);
        buckets.push({ key: k, records: [rec] });
      }
    }
  }

  for (const rec of deferredProjectBodega) {
    const candNormal = exactCrewKey(rec, 'PROYECTO', 'NORMAL');
    const candStandby = exactCrewKey(rec, 'PROYECTO', 'STANDBY');
    const matchIdx = bucketIndexByKey.has(candNormal)
      ? bucketIndexByKey.get(candNormal)
      : bucketIndexByKey.get(candStandby);
    if (matchIdx !== undefined) {
      buckets[matchIdx].records.push(rec);
    } else {
      const k = exactCrewKey(rec);
      if (bucketIndexByKey.has(k)) {
        buckets[bucketIndexByKey.get(k)].records.push(rec);
      } else {
        bucketIndexByKey.set(k, buckets.length);
        buckets.push({ key: k, records: [rec] });
      }
    }
  }

  return buckets
    .map((bucket) => {
      const sortedRecs = [...bucket.records].sort((a, b) => {
        const aProj = String(a?.workType || 'PROYECTO').toUpperCase() === 'PROYECTO' ? 0 : 1;
        const bProj = String(b?.workType || 'PROYECTO').toUpperCase() === 'PROYECTO' ? 0 : 1;
        if (aProj !== bProj) return aProj - bProj;
        return String(a?.userName || a?.userEmail || '').localeCompare(String(b?.userName || b?.userEmail || ''));
      });
      const lead = sortedRecs[0];
      return {
        groupKey: bucket.key,
        dateKey: lead.dateKey || '',
        displayDate: lead.displayDate || formatIsoDateShortDisplay(lead.dateKey) || lead.dateKey || '',
        projectId: lead.projectId || '',
        projectName: lead.projectName || '',
        projectCode: lead.projectCode || '',
        workType: String(lead.workType || 'PROYECTO').toUpperCase(),
        customActivityId: lead.customActivityId || '',
        modality: clampModalityForWorkType(lead.workType, lead.modality),
        entryTime: lead.entryTime || '',
        exitTime: lead.exitTime || '',
        lunchTime: lead.lunchTime || '',
        markedByName: lead.markedByName || '',
        markedByEmail: lead.markedByEmail || '',
        hasManualTime: sortedRecs.some((r) => !!r.manualTime),
        isAutoCasa: sortedRecs.every((r) => String(r.id || '').startsWith('auto_')),
        isGroup: sortedRecs.length > 1,
        records: sortedRecs,
      };
    })
    .sort((a, b) => {
      const dateCmp = String(b.dateKey || '').localeCompare(String(a.dateKey || ''));
      if (dateCmp !== 0) return dateCmp;
      const aMax = Math.max(...a.records.map((r) => Number(r.markedAtMillis || 0)));
      const bMax = Math.max(...b.records.map((r) => Number(r.markedAtMillis || 0)));
      return bMax - aMax;
    });
}

function isGloballyAttendanceExemptForRoster(email, activeProjects = []) {
  const clean = normalizeEmail(email);
  if (!clean) return false;
  const memberProjects = activeProjects.filter(
    (p) =>
      normalizeEmail(p.ownerEmail) === clean ||
      (p.adminEmails || []).some((e) => normalizeEmail(e) === clean) ||
      (p.supervisorEmails || []).some((e) => normalizeEmail(e) === clean) ||
      (p.bodegueroEmails || []).some((e) => normalizeEmail(e) === clean) ||
      (p.editorEmails || []).some((e) => normalizeEmail(e) === clean) ||
      (p.memberEmails || []).some((e) => normalizeEmail(e) === clean)
  );
  return memberProjects.length > 0 && memberProjects.every((p) => isProjectAttendanceExempt(p, clean));
}

function approvalRequestMatchesMemberOnDate(req, dateKey, memberEmail, memberCode) {
  if (String(req?.status || '').trim().toUpperCase() !== 'PENDING') return false;
  if (req?.dateKey !== dateKey) return false;
  const reqType = String(req?.requestType || 'ENTRY').trim().toUpperCase();
  if (reqType === 'DELETE_ATTENDANCE') return false;
  const targetClean = normalizeEmail(req?.targetUserEmail);
  const targetCode = normalizeUserCode(req?.userCode);
  if (targetClean && targetClean === memberEmail) return true;
  if (memberCode && targetCode && targetCode === memberCode) return true;
  if (!targetClean && normalizeEmail(req?.requesterEmail) === memberEmail) return true;
  return false;
}

export function hasPendingEntryApprovalForDate({
  approvalRequests = [],
  dateKey = '',
  userEmail = '',
  userCode = '',
} = {}) {
  const cleanEmail = normalizeEmail(userEmail);
  const cleanCode = normalizeUserCode(userCode);
  if (!dateKey || (!cleanEmail && !cleanCode)) return false;
  return (approvalRequests || []).some((req) => {
    if (!approvalRequestMatchesMemberOnDate(req, dateKey, cleanEmail, cleanCode)) return false;
    const reqType = String(req.requestType || 'ENTRY').trim().toUpperCase();
    const wt = String(req.workType || '').trim().toUpperCase();
    if (wt === 'CASA') return true;
    if (String(req.entryTime || '').trim()) return true;
    return reqType === 'ENTRY' || reqType === 'MANUAL_ENTRY' || reqType === 'PAST_DATE';
  });
}

export function resolveAttendanceDayReminderMarkStatus({
  dateKey = '',
  userUid = '',
  userEmail = '',
  allRecords = [],
  allApprovalRequests = [],
  workerProfiles = [],
} = {}) {
  const cleanEmail = normalizeEmail(userEmail);
  if (!dateKey || (!cleanEmail && !userUid)) {
    return {
      hasEntryMarked: false,
      hasExitMarked: false,
      isHomeToday: false,
      isOfficeToday: false,
      isWarehouseToday: false,
      matchedRecordProjectId: '',
      matchedPendingProjectId: '',
    };
  }
  const selfProfile = resolveWorkerProfileForIdentity(workerProfiles, cleanEmail);
  const selfCode = normalizeUserCode(selfProfile?.userCode || '');

  const myToday = (allRecords || []).filter(
    (r) =>
      r &&
      r.dateKey === dateKey &&
      !String(r.id || '').startsWith('auto_') &&
      recordBelongsToUser(r, userUid, cleanEmail, selfCode, workerProfiles)
  );

  const myPendingToday = (allApprovalRequests || []).filter((req) => {
    if (!req || req.dateKey !== dateKey) return false;
    if (String(req.status || '').trim().toUpperCase() !== 'PENDING') return false;
    const reqType = String(req.requestType || 'ENTRY').trim().toUpperCase();
    if (reqType === 'DELETE_ATTENDANCE') return false;
    const targetEmail = normalizeEmail(req.targetUserEmail);
    const requesterEmail = normalizeEmail(req.requesterEmail);
    const targetCode = normalizeUserCode(req.targetUserCode || req.userCode || '');
    if (cleanEmail && targetEmail === cleanEmail) return true;
    if (selfCode && targetCode && targetCode === selfCode) return true;
    if (!targetEmail && cleanEmail && requesterEmail === cleanEmail) return true;
    const resolved = resolveWorkerProfileForIdentity(workerProfiles, targetEmail || requesterEmail, targetCode);
    if (resolved) {
      if (cleanEmail && normalizeEmail(resolved.email) === cleanEmail) return true;
      if (selfCode && normalizeUserCode(resolved.userCode || '') === selfCode) return true;
    }
    return false;
  });

  const isHomeToday =
    myToday.some((r) => (r.workType || '') === 'CASA') ||
    myPendingToday.some((r) => (r.workType || '') === 'CASA');
  const isOfficeToday =
    myToday.some((r) => (r.workType || '') === 'OFICINA') ||
    myPendingToday.some((r) => (r.workType || '') === 'OFICINA');
  const isWarehouseToday =
    myToday.some((r) => (r.workType || '') === 'BODEGA') ||
    myPendingToday.some((r) => (r.workType || '') === 'BODEGA');

  const hasEntryMarked =
    isHomeToday ||
    myToday.some((r) => !!String(r.entryTime || '').trim()) ||
    myPendingToday.some((r) => !!String(r.entryTime || '').trim());
  const hasExitMarked =
    isHomeToday ||
    myToday.some((r) => !!String(r.exitTime || '').trim()) ||
    myPendingToday.some((r) => !!String(r.exitTime || '').trim());

  return {
    hasEntryMarked,
    hasExitMarked,
    isHomeToday,
    isOfficeToday,
    isWarehouseToday,
    matchedRecordProjectId: myToday.find((r) => !!r.projectId)?.projectId || '',
    matchedPendingProjectId: myPendingToday.find((r) => !!r.projectId)?.projectId || '',
  };
}

export function resolveAssignedProjectForAttendanceMember(
  memberEmail,
  preferredProjectId = '',
  activeProjects = [],
  workerProfiles = []
) {
  const clean = normalizeEmail(memberEmail);
  const liveProjects = (activeProjects || []).filter((p) => !p.deleted);
  const prof = resolveWorkerProfileForIdentity(workerProfiles, clean);
  if (prof?.role === 'ADMIN' && String(prof?.adminTier || '').toUpperCase() === 'CORPORATE') {
    return STANDALONE_OFICINA_PROJECT_ID;
  }
  const preferred = String(preferredProjectId || '').trim();
  if (preferred && (isStandaloneAttendanceProjectId(preferred) || liveProjects.some((p) => p.id === preferred))) {
    return preferred;
  }
  for (const a of prof?.projectAssignments || []) {
    const pid = String(a?.projectId || '').trim();
    if (pid && liveProjects.some((p) => p.id === pid)) return pid;
  }
  if (clean) {
    const found = liveProjects.find(
      (p) =>
        normalizeEmail(p.ownerEmail) === clean ||
        (p.adminEmails || []).some((e) => normalizeEmail(e) === clean) ||
        (p.supervisorEmails || []).some((e) => normalizeEmail(e) === clean) ||
        (p.bodegueroEmails || []).some((e) => normalizeEmail(e) === clean) ||
        (p.editorEmails || []).some((e) => normalizeEmail(e) === clean) ||
        (p.memberEmails || []).some((e) => normalizeEmail(e) === clean) ||
        (p.crewRoster || []).some((m) => normalizeEmail(m.email) === clean)
    );
    if (found) return found.id;
  }
  if (prof?.role === 'BODEGUERO' && !prof?.temporaryWarehouseKeeper) {
    return STANDALONE_BODEGA_PROJECT_ID;
  }
  return liveProjects[0]?.id || '';
}

export function buildGeneralAttendanceDayOverview({
  dateKey,
  workerProfiles = [],
  projects = [],
  allRecords = [],
  allApprovalRequests = [],
  codeCatalog = null,
}) {
  const activeProjects = (projects || []).filter((p) => !p.deleted);
  const projectsById = new Map(activeProjects.map((p) => [p.id, p]));
  const seenEmails = new Set();
  const eligibleProfiles = [];
  for (const prof of workerProfiles || []) {
    if (!hasValidAttendanceFicha(prof)) continue;
    const em = normalizeEmail(prof.email);
    if (!em || seenEmails.has(em)) continue;
    seenEmails.add(em);
    eligibleProfiles.push(prof);
  }
  eligibleProfiles.sort((a, b) => String(a.displayName || a.email).localeCompare(String(b.displayName || b.email)));

  const dayRecords = (allRecords || []).filter(
    (r) =>
      r?.dateKey === dateKey &&
      !String(r?.id || '').startsWith('auto_') &&
      (!!String(r?.entryTime || '').trim() ||
        !!String(r?.exitTime || '').trim() ||
        String(r?.workType || '').toUpperCase() === 'CASA')
  );
  const dayPending = (allApprovalRequests || []).filter(
    (req) =>
      String(req?.status || '').trim().toUpperCase() === 'PENDING' &&
      req?.dateKey === dateKey &&
      String(req?.requestType || 'ENTRY').trim().toUpperCase() !== 'DELETE_ATTENDANCE'
  );

  const markingMembers = [];
  const unmarkedMembers = [];

  for (const profile of eligibleProfiles) {
    const email = normalizeEmail(profile.email);
    const code = normalizeUserCode(profile.userCode);
    const displayName = profile.displayName?.trim() || email.split('@')[0];
    const isExempt = isGloballyAttendanceExemptForRoster(email, activeProjects);

    const userRecs = dayRecords.filter((r) =>
      recordBelongsToUser(r, '', email, code, eligibleProfiles)
    );
    const userPending = dayPending.filter((req) =>
      approvalRequestMatchesMemberOnDate(req, dateKey, email, code)
    );

    if (userRecs.length > 0 || userPending.length > 0) {
      const leadRec = userRecs.find((r) => String(r.workType || '').toUpperCase() !== 'CASA') || userRecs[0] || null;
      const leadReq = userPending[0] || null;
      const wt = String(leadRec?.workType || leadReq?.workType || 'PROYECTO').toUpperCase();
      const mod = clampModalityForWorkType(wt, leadRec?.modality || leadReq?.modality);
      const entryTime = String(leadRec?.entryTime || leadReq?.entryTime || '').trim();
      const exitTime = String(leadRec?.exitTime || leadReq?.exitTime || '').trim();
      const placeLabel = leadRec
        ? resolvedPlaceForRecord(leadRec, projectsById, codeCatalog)
        : leadReq
        ? resolvedPlaceForRecord(leadReq, projectsById, codeCatalog)
        : '';
      const hasPendingRequest = userPending.length > 0;
      const hasRealRecord = userRecs.length > 0;
      const isCompleted = hasRealRecord && (wt === 'CASA' || (!!entryTime && !!exitTime));
      const wtLabel = WORK_TYPES[wt]?.excelLabel || wt;
      let statusLabel = wtLabel;
      if (hasRealRecord && hasPendingRequest) statusLabel = `${wtLabel} · Solicitud pendiente`;
      else if (!hasRealRecord && hasPendingRequest) {
        statusLabel = `Solicitud (${APPROVAL_TYPES[leadReq?.requestType]?.label || 'Ingreso'})`;
      } else if (wt === 'CASA') statusLabel = 'En casa';
      else if (entryTime && exitTime) statusLabel = `${entryTime} – ${exitTime}`;
      else if (entryTime) statusLabel = `Ingreso ${entryTime}`;

      const assignedProjectId = resolveAssignedProjectForAttendanceMember(
        email,
        leadRec?.projectId || leadReq?.projectId || '',
        activeProjects,
        eligibleProfiles
      );

      markingMembers.push({
        email,
        displayName,
        photoUrl: profile.photoUrl || '',
        userCode: code,
        isMarking: true,
        hasRealRecord,
        hasPendingRequest,
        isCompleted,
        workType: wt,
        modality: mod,
        entryTime,
        exitTime,
        placeLabel,
        statusLabel,
        assignedProjectId,
        profile,
      });
    } else if (!isExempt) {
      const assignedProjectId = resolveAssignedProjectForAttendanceMember(
        email,
        '',
        activeProjects,
        eligibleProfiles
      );
      unmarkedMembers.push({
        email,
        displayName,
        photoUrl: profile.photoUrl || '',
        userCode: code,
        isMarking: false,
        hasRealRecord: false,
        hasPendingRequest: false,
        isCompleted: false,
        workType: 'PROYECTO',
        modality: 'NORMAL',
        entryTime: '',
        exitTime: '',
        placeLabel: '',
        statusLabel: 'Sin registro',
        assignedProjectId,
        profile,
      });
    }
  }

  return {
    dateKey,
    displayDate: formatIsoDateShortDisplay(dateKey) || dateKey,
    markingMembers,
    unmarkedMembers,
  };
}

export function buildGeneralCalendarMonthMap({
  monthKey,
  workerProfiles = [],
  projects = [],
  allRecords = [],
  allApprovalRequests = [],
  codeCatalog = null,
}) {
  const [y, m] = String(monthKey || '').split('-').map(Number);
  const map = new Map();
  if (!y || !m) return map;
  const maxDays = new Date(y, m, 0).getDate();
  for (let d = 1; d <= maxDays; d++) {
    const dk = `${y}-${String(m).padStart(2, '0')}-${String(d).padStart(2, '0')}`;
    const overview = buildGeneralAttendanceDayOverview({
      dateKey: dk,
      workerProfiles,
      projects,
      allRecords,
      allApprovalRequests,
      codeCatalog,
    });
    map.set(dk, {
      dateKey: dk,
      markingCount: overview.markingMembers.length,
      pendingCount: overview.markingMembers.filter((u) => u.hasPendingRequest && !u.hasRealRecord).length,
      unmarkedCount: overview.unmarkedMembers.length,
    });
  }
  return map;
}

export const EXPENSE_CATEGORIES = [
  'Alimentación',
  'Alojamiento',
  'Combustible',
  'Peajes y estacionamiento',
  'Transporte / pasajes',
  'Materiales y herramientas',
  'Insumos de oficina',
  'Otros',
];

export const EXPENSE_DOCUMENT_TYPES = [
  'Boleta',
  'Factura',
  'Comprobante',
  'Recibo',
  'Otro',
];

export const EXPENSE_REPORT_STATUSES = {
  BORRADOR: 'BORRADOR',
  ENVIADA: 'ENVIADA',
};

export const EXPENSE_AUTHORIZATION_STATUSES = {
  PENDIENTE: 'PENDIENTE',
  APROBADA: 'APROBADA',
  OBSERVADA: 'OBSERVADA',
  RECHAZADA: 'RECHAZADA',
};

export function resolveExpenseCategory(raw) {
  const clean = String(raw || '').trim();
  const exact = EXPENSE_CATEGORIES.find((c) => c.toLowerCase() === clean.toLowerCase());
  if (exact) return exact;
  const low = clean.toLowerCase();
  if (low.includes('aliment')) return 'Alimentación';
  if (low.includes('aloj')) return 'Alojamiento';
  if (low.includes('combust')) return 'Combustible';
  if (low.includes('peaje') || low.includes('estacion')) return 'Peajes y estacionamiento';
  if (low.includes('transporte') || low.includes('pasaje')) return 'Transporte / pasajes';
  if (low.includes('material') || low.includes('herramient')) return 'Materiales y herramientas';
  if (low.includes('oficina') || low.includes('insumo') || low.includes('indumo')) return 'Insumos de oficina';
  return 'Otros';
}

export function resolveExpenseDocumentType(raw) {
  const clean = String(raw || '').trim();
  const exact = EXPENSE_DOCUMENT_TYPES.find((t) => t.toLowerCase() === clean.toLowerCase());
  return exact || 'Boleta';
}

export function formatClpCurrency(amount) {
  const n = Number(amount);
  const rounded = Number.isFinite(n) ? Math.round(n) : 0;
  const formatted = Math.abs(rounded).toLocaleString('en-US');
  return rounded < 0 ? `-$${formatted}` : `$${formatted}`;
}

export function formatIsoDateToDashDdMmYyyy(isoDate) {
  const clean = sanitizeIsoDateKey(isoDate);
  if (!clean) return String(isoDate || '').trim();
  const [y, m, d] = clean.split('-');
  return `${d}-${m}-${y}`;
}

export function normalizeWorkspaceExpenseSettings(raw = null) {
  const src = raw && typeof raw === 'object' ? raw : {};
  const byUser = {};
  const rawByUser = src.expenseEnabledByUser;
  if (rawByUser && typeof rawByUser === 'object') {
    for (const [k, v] of Object.entries(rawByUser)) {
      const cleanEmail = normalizeEmail(k);
      if (cleanEmail && typeof v === 'boolean') {
        byUser[cleanEmail] = v;
      }
    }
  }
  return {
    defaultRecipientEmail: String(src.defaultRecipientEmail || '').trim().slice(0, 160),
    defaultCcEmails: String(src.defaultCcEmails || '').trim().slice(0, 240),
    defaultSubjectPrefix: String(src.defaultSubjectPrefix || 'Rendición de Gastos').trim().slice(0, 100) || 'Rendición de Gastos',
    showDocNumberInForm: src.showDocNumberInForm !== false,
    expenseSectionEnabled: src.expenseSectionEnabled !== false,
    expenseEnabledByUser: byUser,
    financeHeadEmail: normalizeEmail(src.financeHeadEmail || ''),
    accountingHeadEmail: normalizeEmail(src.accountingHeadEmail || ''),
    ownerHeadEmail: normalizeEmail(src.ownerHeadEmail || ''),
    updatedByEmail: String(src.updatedByEmail || '').trim(),
  };
}

export function isFinanceHeadUser(settings = null, userEmail = '') {
  const norm = normalizeWorkspaceExpenseSettings(settings);
  const clean = normalizeEmail(userEmail);
  return !!(clean && norm.financeHeadEmail && clean === norm.financeHeadEmail);
}

export function isAccountingHeadUser(settings = null, userEmail = '') {
  const norm = normalizeWorkspaceExpenseSettings(settings);
  const clean = normalizeEmail(userEmail);
  return !!(clean && norm.accountingHeadEmail && clean === norm.accountingHeadEmail);
}

export function isOwnerHeadUser(settings = null, userEmail = '') {
  const norm = normalizeWorkspaceExpenseSettings(settings);
  const clean = normalizeEmail(userEmail);
  return !!(clean && norm.ownerHeadEmail && clean === norm.ownerHeadEmail);
}

export function isSpecialExpenseTrayUser(settings = null, userEmail = '') {
  return (
    isFinanceHeadUser(settings, userEmail) ||
    isAccountingHeadUser(settings, userEmail) ||
    isOwnerHeadUser(settings, userEmail)
  );
}

export function isExpenseSectionVisibleForUser(settings = null, userEmail = '') {
  const norm = normalizeWorkspaceExpenseSettings(settings);
  const cleanEmail = normalizeEmail(userEmail);
  if (cleanEmail && typeof norm.expenseEnabledByUser[cleanEmail] === 'boolean') {
    return norm.expenseEnabledByUser[cleanEmail];
  }
  return norm.expenseSectionEnabled !== false;
}

export function canAccessExpenseModuleForUser(settings = null, userEmail = '') {
  return (
    isExpenseSectionVisibleForUser(settings, userEmail) ||
    isSpecialExpenseTrayUser(settings, userEmail)
  );
}

export function withExpenseSectionVisibility(settings = null, targetEmail = '', enabled = true) {
  const norm = normalizeWorkspaceExpenseSettings(settings);
  const cleanEmail = normalizeEmail(targetEmail);
  if (!cleanEmail) {
    return {
      ...norm,
      expenseSectionEnabled: !!enabled,
    };
  }
  return {
    ...norm,
    expenseEnabledByUser: {
      ...norm.expenseEnabledByUser,
      [cleanEmail]: !!enabled,
    },
  };
}

export function disableExpenseSectionForAll(settings = null) {
  const norm = normalizeWorkspaceExpenseSettings(settings);
  return {
    ...norm,
    expenseSectionEnabled: false,
    expenseEnabledByUser: {},
  };
}

export function normalizeUserExpenseProfile(raw = null) {
  const src = raw && typeof raw === 'object' ? raw : {};
  const sig = String(src.signatureDataUrl || '').trim();
  return {
    userId: String(src.userId || '').trim(),
    workerName: String(src.workerName || '').trim().slice(0, 100),
    workerRut: String(src.workerRut || '').trim().slice(0, 24),
    workerRole: String(src.workerRole || '').trim().slice(0, 80),
    signatureDataUrl: sig.startsWith('data:image/png;base64,') ? sig : '',
    updatedAtMillis: Number(src.updatedAtMillis) || 0,
  };
}

export const EXPENSE_MONTH_CLASSIFICATION = {
  IN_MONTH: 'IN_MONTH',
  PRIOR_MONTH_DELAYED: 'PRIOR_MONTH_DELAYED',
  FUTURE_MONTH_BLOCKED: 'FUTURE_MONTH_BLOCKED',
};

export function extractExpensePeriodMonth(periodFrom = '', periodTo = '') {
  const from = sanitizeIsoDateKey(periodFrom);
  if (from.length >= 7) return from.slice(0, 7);
  const to = sanitizeIsoDateKey(periodTo);
  if (to.length >= 7) return to.slice(0, 7);
  return '';
}

export function normalizeExpenseMonthPeriod(yearMonth = '') {
  const m = String(yearMonth || '').trim().match(/^(\d{4})-(\d{2})$/);
  const now = new Date();
  const year = m ? Math.max(2024, Math.min(2100, Number(m[1]))) : now.getFullYear();
  const month = m ? Math.max(1, Math.min(12, Number(m[2]))) : (now.getMonth() + 1);
  const maxDay = new Date(year, month, 0).getDate();
  const ym = `${String(year).padStart(4, '0')}-${String(month).padStart(2, '0')}`;
  return {
    yearMonth: ym,
    periodFrom: `${ym}-01`,
    periodTo: `${ym}-${String(maxDay).padStart(2, '0')}`,
  };
}

export function formatExpensePeriodMonthLabel(yearMonth = '') {
  const clean = String(yearMonth || '').trim().slice(0, 7);
  const [y, m] = clean.split('-');
  const names = [
    '',
    'Enero',
    'Febrero',
    'Marzo',
    'Abril',
    'Mayo',
    'Junio',
    'Julio',
    'Agosto',
    'Septiembre',
    'Octubre',
    'Noviembre',
    'Diciembre',
  ];
  const idx = Number(m);
  if (!y || !Number.isFinite(idx) || idx < 1 || idx > 12) return clean;
  return `${names[idx]} ${y}`;
}

export function classifyExpenseItemMonth(itemDate = '', periodFrom = '', periodTo = '') {
  const d = sanitizeIsoDateKey(itemDate);
  if (d.length < 7) return EXPENSE_MONTH_CLASSIFICATION.IN_MONTH;
  const itemMonth = d.slice(0, 7);
  const targetMonth = extractExpensePeriodMonth(periodFrom, periodTo);
  if (targetMonth.length !== 7) return EXPENSE_MONTH_CLASSIFICATION.IN_MONTH;
  if (itemMonth > targetMonth) return EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED;
  if (itemMonth < targetMonth) return EXPENSE_MONTH_CLASSIFICATION.PRIOR_MONTH_DELAYED;
  return EXPENSE_MONTH_CLASSIFICATION.IN_MONTH;
}

export function isExpenseItemFutureMonth(itemDate = '', periodFrom = '', periodTo = '') {
  return classifyExpenseItemMonth(itemDate, periodFrom, periodTo) === EXPENSE_MONTH_CLASSIFICATION.FUTURE_MONTH_BLOCKED;
}

export function isExpenseItemOutOfCycle(itemDate = '', periodFrom = '', periodTo = '') {
  const d = sanitizeIsoDateKey(itemDate);
  if (!d) return false;
  const from = sanitizeIsoDateKey(periodFrom);
  const to = sanitizeIsoDateKey(periodTo);
  if (from && d < from) return true;
  if (to && d > to) return true;
  return false;
}

export function normalizeExpenseReportItem(raw = {}) {
  const src = raw && typeof raw === 'object' ? raw : {};
  const amt = Number(src.amount);
  const hasReceipt = src.hasReceipt !== false;
  return {
    id: String(src.id || '').trim().slice(0, 64) || `it_${Math.random().toString(36).slice(2, 10)}`,
    date: sanitizeIsoDateKey(src.date),
    docType: resolveExpenseDocumentType(src.docType),
    docNumber: String(src.docNumber || '').trim().slice(0, 40),
    vendor: String(src.vendor || '').trim().slice(0, 100),
    category: resolveExpenseCategory(src.category),
    description: String(src.description || '').trim().slice(0, 200),
    amount: Number.isFinite(amt) ? Math.max(0, Math.min(1_000_000_000, amt)) : 0,
    hasReceipt,
    isSwornDeclaration: Boolean(src.isSwornDeclaration) || !hasReceipt,
  };
}

export function normalizeExpenseReport(raw = {}, docId = '') {
  const src = raw && typeof raw === 'object' ? raw : {};
  const items = Array.isArray(src.items)
    ? src.items.slice(0, 200).map(normalizeExpenseReportItem)
    : [];
  const advance = Number(src.advanceAmount);
  const safeAdvance = Number.isFinite(advance) ? Math.max(0, Math.min(1_000_000_000, advance)) : 0;
  const total = items.reduce((acc, it) => acc + (Number(it.amount) || 0), 0);
  const statusRaw = String(src.status || 'BORRADOR').trim().toUpperCase();
  const status = statusRaw === 'ENVIADA' ? 'ENVIADA' : 'BORRADOR';
  return {
    id: String(docId || src.id || '').trim(),
    userId: String(src.userId || '').trim(),
    userEmail: String(src.userEmail || '').trim(),
    workerName: String(src.workerName || '').trim().slice(0, 100),
    workerRut: String(src.workerRut || '').trim().slice(0, 24),
    workerRole: String(src.workerRole || '').trim().slice(0, 80),
    projectId: String(src.projectId || '').trim().slice(0, 80),
    projectName: String(src.projectName || '').trim().slice(0, 120),
    periodFrom: sanitizeIsoDateKey(src.periodFrom),
    periodTo: sanitizeIsoDateKey(src.periodTo),
    submissionDate: sanitizeIsoDateKey(src.submissionDate),
    advanceAmount: safeAdvance,
    items,
    includeSignature: src.includeSignature !== false,
    totalAmount: total,
    itemCount: items.length,
    status,
    sentToEmail: String(src.sentToEmail || '').trim().slice(0, 160),
    sentAtMillis: Number(src.sentAtMillis) || 0,
    authorizationId: String(src.authorizationId || '').trim().slice(0, 128),
    approverEmail: normalizeEmail(src.approverEmail || ''),
    rendicionNumber: String(src.rendicionNumber || '').trim().slice(0, 40),
    updatedAtMillis: Number(src.updatedAtMillis) || (src.updatedAt?.toMillis?.() ?? 0),
  };
}

export function formatRendicionNumber(year, sequence) {
  const safeYear = Math.max(2024, Math.min(2100, Math.round(Number(year) || new Date().getFullYear())));
  const safeSeq = Math.max(1, Math.round(Number(sequence) || 1));
  return `REN-${safeYear}-${String(safeSeq).padStart(3, '0')}`;
}

export function formatDemoRendicionNumber(year, sequence) {
  const safeYear = Math.max(2024, Math.min(2100, Math.round(Number(year) || new Date().getFullYear())));
  const safeSeq = Math.max(1, Math.round(Number(sequence) || 1));
  return `DEMO-REN-${safeYear}-${String(safeSeq).padStart(3, '0')}`;
}

export function resolveRendicionYearFromIso(isoDate = '', fallbackDate = new Date()) {
  const clean = sanitizeIsoDateKey(isoDate);
  if (clean.length >= 4) {
    const parsed = Number(clean.slice(0, 4));
    if (Number.isFinite(parsed) && parsed >= 2024 && parsed <= 2100) return parsed;
  }
  return fallbackDate.getFullYear();
}

function sanitizeDataImageUrl(raw, allowJpeg = true) {
  const s = String(raw || '').trim();
  if (!s) return '';
  if (s.startsWith('data:image/png;base64,')) return s;
  if (allowJpeg && s.startsWith('data:image/jpeg;base64,')) return s;
  if (allowJpeg && s.startsWith('data:image/jpg;base64,')) return s;
  return '';
}

export function normalizeExpenseAuthorization(raw = {}, docId = '') {
  const src = raw && typeof raw === 'object' ? raw : {};
  const statusRaw = String(src.status || 'PENDIENTE').trim().toUpperCase();
  const status = ['PENDIENTE', 'APROBADA', 'OBSERVADA', 'RECHAZADA'].includes(statusRaw)
    ? statusRaw
    : 'PENDIENTE';
  const sig = sanitizeDataImageUrl(src.approverSignatureDataUrl, false);
  const items = Array.isArray(src.items)
    ? src.items.slice(0, 200).map(normalizeExpenseReportItem)
    : [];
  const totalNum = Number(src.totalAmount);
  const totalAmount = Number.isFinite(totalNum)
    ? Math.max(0, Math.min(1_000_000_000, totalNum))
    : items.reduce((acc, it) => acc + (Number(it.amount) || 0), 0);
  const accStatusRaw = String(src.accountingStatus || '').trim().toUpperCase();
  const accountingStatus = [
    '',
    'PENDIENTE_CONTABILIDAD',
    'CONFORME_CONTABILIDAD',
    'APROBADA_CONTABILIDAD',
    'OBSERVADA_CONTABILIDAD',
    'RECHAZADA_CONTABILIDAD',
  ].includes(accStatusRaw)
    ? accStatusRaw
    : '';
  const finStatusRaw = String(src.financeStatus || '').trim().toUpperCase();
  const financeStatus = [
    '',
    'PENDIENTE_FINANZAS',
    'APROBADA_FINANZAS',
    'OBSERVADA_FINANZAS',
    'RECHAZADA_FINANZAS',
  ].includes(finStatusRaw)
    ? finStatusRaw
    : '';
  const settTypeRaw = String(src.settlementType || '').trim().toUpperCase();
  const settlementType = [
    '',
    'SIN_DIFERENCIA',
    'REEMBOLSO',
    'DEVOLUCION',
    'MANTENER_EN_BILLETERA',
  ].includes(settTypeRaw)
    ? settTypeRaw
    : '';
  const retStatusRaw = String(src.returnStatus || '').trim().toUpperCase();
  const returnStatus = [
    '',
    'PENDIENTE_TRABAJADOR',
    'DEVOLUCION_ENVIADA',
    'DEVOLUCION_VALIDADA',
  ].includes(retStatusRaw)
    ? retStatusRaw
    : '';
  const archiveRaw = String(src.accountingArchiveStatus || '').trim().toUpperCase();
  const accountingArchiveStatus = [
    '',
    'PENDIENTE_ARCHIVO',
    'ARCHIVADA_CERRADA',
  ].includes(archiveRaw)
    ? archiveRaw
    : '';

  return {
    id: String(docId || src.id || '').trim(),
    reportId: String(src.reportId || '').trim().slice(0, 128),
    requesterUid: String(src.requesterUid || '').trim(),
    requesterEmail: normalizeEmail(src.requesterEmail || ''),
    requesterName: String(src.requesterName || '').trim().slice(0, 100),
    requesterRole: String(src.requesterRole || '').trim().slice(0, 80),
    projectId: String(src.projectId || '').trim().slice(0, 128),
    projectName: String(src.projectName || '').trim().slice(0, 120),
    periodFrom: sanitizeIsoDateKey(src.periodFrom),
    periodTo: sanitizeIsoDateKey(src.periodTo),
    submissionDate: sanitizeIsoDateKey(src.submissionDate),
    totalAmount,
    advanceAmountSnapshot: Math.max(0, Number(src.advanceAmountSnapshot ?? src.advanceAmount) || 0),
    itemCount: Number.isFinite(Number(src.itemCount)) ? Math.max(0, Math.round(Number(src.itemCount))) : items.length,
    items,
    approverEmail: normalizeEmail(src.approverEmail || ''),
    approverUid: String(src.approverUid || '').trim(),
    approverName: String(src.approverName || '').trim().slice(0, 100),
    approverRole: String(src.approverRole || '').trim().slice(0, 80),
    status,
    approverSignatureDataUrl: sig,
    resolvedDateIso: sanitizeIsoDateKey(src.resolvedDateIso),
    resolutionComment: String(src.resolutionComment || '').trim().slice(0, 400),
    requestedAtMillis: Number(src.requestedAtMillis) || 0,
    resolvedAtMillis: Number(src.resolvedAtMillis) || 0,
    walletDebited: !!src.walletDebited,
    debitedAmount: Math.max(0, Number(src.debitedAmount) || 0),
    rendicionNumber: String(src.rendicionNumber || '').trim().slice(0, 40),
    accountingStatus,
    accountingHeadEmail: normalizeEmail(src.accountingHeadEmail || ''),
    accountingHeadName: String(src.accountingHeadName || '').trim().slice(0, 100),
    accountingSignatureDataUrl: sanitizeDataImageUrl(src.accountingSignatureDataUrl, false),
    accountingResolvedDateIso: sanitizeIsoDateKey(src.accountingResolvedDateIso),
    accountingComment: String(src.accountingComment || '').trim().slice(0, 400),
    accountingApprovedAtMillis: Number(src.accountingApprovedAtMillis) || 0,
    financeStatus,
    financeHeadEmail: normalizeEmail(src.financeHeadEmail || ''),
    financeHeadName: String(src.financeHeadName || '').trim().slice(0, 100),
    financeSignatureDataUrl: sanitizeDataImageUrl(src.financeSignatureDataUrl, false),
    financeResolvedDateIso: sanitizeIsoDateKey(src.financeResolvedDateIso),
    financeComment: String(src.financeComment || '').trim().slice(0, 400),
    financeApprovedAtMillis: Number(src.financeApprovedAtMillis) || 0,
    settlementType,
    settlementAmount: Math.max(0, Number(src.settlementAmount) || 0),
    reimbursementReceiptDataUrl: sanitizeDataImageUrl(src.reimbursementReceiptDataUrl, true),
    reimbursementAmount: Math.max(0, Number(src.reimbursementAmount) || 0),
    reimbursementDateIso: sanitizeIsoDateKey(src.reimbursementDateIso),
    returnStatus,
    returnWorkerSignatureDataUrl: sanitizeDataImageUrl(src.returnWorkerSignatureDataUrl, false),
    returnReceiptDataUrl: sanitizeDataImageUrl(src.returnReceiptDataUrl, true),
    returnSubmittedAtMillis: Number(src.returnSubmittedAtMillis) || 0,
    returnComment: String(src.returnComment || '').trim().slice(0, 400),
    accountingArchiveStatus,
    accountingArchivedAtMillis: Number(src.accountingArchivedAtMillis) || 0,
    accountingArchiveComment: String(src.accountingArchiveComment || '').trim().slice(0, 400),
    updatedAtMillis: Number(src.updatedAtMillis) || (src.updatedAt?.toMillis?.() ?? 0),
  };
}

export function isAccountingConformingStatus(accountingStatus = '') {
  const st = String(accountingStatus || '').trim().toUpperCase();
  return st === 'CONFORME_CONTABILIDAD' || st === 'APROBADA_CONTABILIDAD';
}

export function resolveExpenseSuperiorCandidates({
  currentUserEmail = '',
  currentUserUid = '',
  effectiveRole = null,
  effectiveAdminTier = null,
  isBodegueroEffective = false,
  selectedProject = null,
  allProjects = [],
  workerProfiles = [],
  workspaceAdminsConfig = null,
  expenseSettings = null,
} = {}) {
  const selfEmail = normalizeEmail(currentUserEmail);
  const activeProjects = (allProjects || []).filter((p) => p && !p.deleted);
  const selfFicha = (workerProfiles || []).find((w) => normalizeEmail(w.email) === selfEmail) || null;
  const selectedProjRole = selectedProject ? roleForProject(selectedProject, selfEmail, currentUserUid) : null;
  const normSettings = normalizeWorkspaceExpenseSettings(expenseSettings);
  const ownerHeadEmail = normSettings.ownerHeadEmail;
  const financeHeadEmail = normSettings.financeHeadEmail;

  let isWorkerOrWarehouse = false;
  let isSupervisorRequester = effectiveRole === 'SUPERVISOR' || selectedProjRole === 'SUPERVISOR';
  const isAdminRequester = Boolean(effectiveAdminTier) || effectiveRole === 'OWNER' || effectiveRole === 'ADMIN';
  if (isAdminRequester) {
    isWorkerOrWarehouse = false;
    isSupervisorRequester = false;
  } else if (isSupervisorRequester) {
    isWorkerOrWarehouse = false;
  } else if (effectiveRole === 'EDITOR' || effectiveRole === 'BODEGUERO' || isBodegueroEffective) {
    isWorkerOrWarehouse = true;
  } else if (selectedProjRole === 'EDITOR' || selectedProjRole === 'BODEGUERO') {
    isWorkerOrWarehouse = true;
  } else if (
    selfFicha &&
    (selfFicha.role === 'EDITOR' || selfFicha.role === 'BODEGUERO' || selfFicha.temporaryWarehouseKeeper) &&
    selfFicha.role !== 'ADMIN' &&
    selfFicha.role !== 'OWNER' &&
    selfFicha.role !== 'SUPERVISOR'
  ) {
    isWorkerOrWarehouse = true;
  }

  const nameCache = new Map();
  for (const wp of workerProfiles || []) {
    const em = normalizeEmail(wp?.email);
    if (em && wp?.displayName) nameCache.set(em, String(wp.displayName).trim());
  }
  for (const proj of activeProjects) {
    for (const mp of proj.memberProfiles || []) {
      const em = normalizeEmail(mp?.email);
      if (em && mp?.displayName && !nameCache.has(em)) {
        nameCache.set(em, String(mp.displayName).trim());
      }
    }
  }
  const displayNameFor = (email) => nameCache.get(email) || email.split('@')[0] || email;

  const supervisorCandidates = new Map();
  const supervisorProjects = selectedProject ? [selectedProject] : activeProjects;
  for (const proj of supervisorProjects) {
    const supEmails = new Set();
    for (const em of proj.supervisorEmails || []) {
      const clean = normalizeEmail(em);
      if (clean) supEmails.add(clean);
    }
    for (const mp of proj.memberProfiles || []) {
      if (mp?.role === 'SUPERVISOR') {
        const clean = normalizeEmail(mp.email);
        if (clean) supEmails.add(clean);
      }
    }
    for (const em of proj.memberEmails || []) {
      const clean = normalizeEmail(em);
      if (clean && (workerProfiles || []).some((w) => normalizeEmail(w.email) === clean && w.role === 'SUPERVISOR')) {
        supEmails.add(clean);
      }
    }
    for (const em of supEmails) {
      if (em.includes('@') && em !== selfEmail && !supervisorCandidates.has(em)) {
        supervisorCandidates.set(em, {
          email: em,
          displayName: displayNameFor(em),
          roleLabel: 'Supervisor de proyecto',
          isPrimarySupervisor: true,
        });
      }
    }
  }

  const operationsManagers = new Map(); // Non-corporate Admins = Encargado de Operaciones
  const adminCandidates = new Map();
  const putAdminCandidate = (email, tier) => {
    const em = normalizeEmail(email);
    if (!em.includes('@') || em === selfEmail) return;
    const roleLabel =
      tier === 'PLATINUM'
        ? 'Encargado Operaciones · Platinum'
        : tier === 'CORPORATE'
          ? 'Administrativo Corporativo'
          : 'Encargado Operaciones · Gold';
    const prev = adminCandidates.get(em);
    if (!prev || tier === 'PLATINUM') {
      const entry = {
        email: em,
        displayName: displayNameFor(em),
        roleLabel,
        isPrimarySupervisor: false,
      };
      adminCandidates.set(em, entry);
      if (tier !== 'CORPORATE') {
        operationsManagers.set(em, entry);
      } else {
        operationsManagers.delete(em);
      }
    }
  };

  for (const em of workspaceAdminsConfig?.platinumEmails || []) {
    putAdminCandidate(em, 'PLATINUM');
  }
  for (const em of workspaceAdminsConfig?.approverEmails || []) {
    const clean = normalizeEmail(em);
    const fichaTier = (workerProfiles || []).find((w) => normalizeEmail(w.email) === clean)?.adminTier || 'NORMAL';
    putAdminCandidate(clean, fichaTier);
  }
  for (const proj of activeProjects) {
    if (proj.ownerEmail) {
      putAdminCandidate(proj.ownerEmail, adminTierForEmail(proj, proj.ownerEmail) || 'PLATINUM');
    }
    for (const em of resolvedAdminEmails(proj)) {
      putAdminCandidate(em, adminTierForEmail(proj, em));
    }
  }
  for (const wp of workerProfiles || []) {
    if (wp?.role === 'ADMIN' || wp?.role === 'OWNER') {
      putAdminCandidate(wp.email, wp.adminTier || 'NORMAL');
    }
  }

  const sortByName = (a, b) => a.displayName.localeCompare(b.displayName, 'es');

  // Section 5 Rule: Jefe / Dueño -> Jefa de Finanzas
  if (ownerHeadEmail && selfEmail === ownerHeadEmail) {
    const ownerApprovers = [];
    if (financeHeadEmail && financeHeadEmail !== selfEmail) {
      ownerApprovers.push({
        email: financeHeadEmail,
        displayName: displayNameFor(financeHeadEmail),
        roleLabel: 'Jefatura de Finanzas (Sección 5)',
        isPrimarySupervisor: true,
      });
    }
    for (const cand of adminCandidates.values()) {
      if (cand.email !== financeHeadEmail) ownerApprovers.push(cand);
    }
    return {
      candidates: ownerApprovers,
      usedAdminFallback: false,
      isWorkerOrWarehouse: false,
    };
  }

  // Section 5 Rule: Encargado de Operaciones / Jefa de Finanzas / Admin -> Jefe / Dueño
  if (isAdminRequester || (financeHeadEmail && selfEmail === financeHeadEmail)) {
    const execApprovers = [];
    if (ownerHeadEmail && ownerHeadEmail !== selfEmail) {
      execApprovers.push({
        email: ownerHeadEmail,
        displayName: displayNameFor(ownerHeadEmail),
        roleLabel: 'Jefe / Dueño (Sección 5)',
        isPrimarySupervisor: true,
      });
    }
    for (const cand of Array.from(adminCandidates.values()).sort(sortByName)) {
      if (cand.email !== ownerHeadEmail) execApprovers.push(cand);
    }
    return {
      candidates: execApprovers,
      usedAdminFallback: execApprovers.length > 0 && !ownerHeadEmail,
      isWorkerOrWarehouse: false,
    };
  }

  // Section 5 Rule: Supervisor -> Encargado de Operaciones (non-Corporate Admins)
  if (isSupervisorRequester) {
    const opsList = Array.from(operationsManagers.values()).sort(sortByName);
    const list = opsList.length > 0 ? opsList : Array.from(adminCandidates.values()).sort(sortByName);
    return {
      candidates: list,
      usedAdminFallback: false,
      isWorkerOrWarehouse: false,
    };
  }

  if (isWorkerOrWarehouse) {
    if (supervisorCandidates.size > 0) {
      return {
        candidates: Array.from(supervisorCandidates.values()).sort(sortByName),
        usedAdminFallback: false,
        isWorkerOrWarehouse: true,
      };
    }
    const fallbackOps = Array.from(operationsManagers.values()).sort(sortByName);
    return {
      candidates: fallbackOps.length > 0 ? fallbackOps : Array.from(adminCandidates.values()).sort(sortByName),
      usedAdminFallback: true,
      isWorkerOrWarehouse: true,
    };
  }

  const combined = new Map();
  for (const [k, v] of operationsManagers.entries()) combined.set(k, v);
  for (const [k, v] of adminCandidates.entries()) {
    if (!combined.has(k)) combined.set(k, v);
  }
  for (const [k, v] of supervisorCandidates.entries()) {
    if (!combined.has(k)) combined.set(k, v);
  }
  return {
    candidates: Array.from(combined.values()).sort(sortByName),
    usedAdminFallback: false,
    isWorkerOrWarehouse: false,
  };
}

export function deduplicateExpenseAuthorizations(authorizations = []) {
  const map = new Map();
  for (const auth of authorizations || []) {
    if (!auth) continue;
    const key = String(auth.reportId || '').trim() || String(auth.id || '').trim();
    if (!key) continue;
    const prev = map.get(key);
    if (!prev) {
      map.set(key, auth);
      continue;
    }
    const prevApproved = prev.status === 'APROBADA' ? 1 : 0;
    const curApproved = auth.status === 'APROBADA' ? 1 : 0;
    const prevScore = Math.max(prev.resolvedAtMillis || 0, prev.requestedAtMillis || 0);
    const curScore = Math.max(auth.resolvedAtMillis || 0, auth.requestedAtMillis || 0);
    if (curApproved > prevApproved || (curApproved === prevApproved && curScore > prevScore)) {
      map.set(key, auth);
    }
  }
  return Array.from(map.values()).sort(
    (a, b) =>
      Math.max(b.resolvedAtMillis || 0, b.requestedAtMillis || 0) -
      Math.max(a.resolvedAtMillis || 0, a.requestedAtMillis || 0)
  );
}

export function resolveEffectiveAuthorizationForReport(report, authorizations = []) {
  if (!report) return null;
  const authId = String(report.authorizationId || '').trim();
  const repId = String(report.id || '').trim();
  if (!authId && !repId) return null;
  const matching = (authorizations || []).filter(
    (a) => (repId && a.reportId === repId) || (authId && a.id === authId)
  );
  if (matching.length === 0) return null;
  matching.sort((a, b) => {
    const aApp = a.status === 'APROBADA' ? 1 : 0;
    const bApp = b.status === 'APROBADA' ? 1 : 0;
    if (bApp !== aApp) return bApp - aApp;
    return (
      Math.max(b.resolvedAtMillis || 0, b.requestedAtMillis || 0) -
      Math.max(a.resolvedAtMillis || 0, a.requestedAtMillis || 0)
    );
  });
  return matching[0] || null;
}

export function computeExpenseReportTotals(report = {}) {
  const items = Array.isArray(report.items) ? report.items : [];
  const categoryTotals = {};
  for (const cat of EXPENSE_CATEGORIES) categoryTotals[cat] = 0;
  let totalAmount = 0;
  for (const rawItem of items) {
    const amt = Math.max(0, Number(rawItem?.amount) || 0);
    const cat = resolveExpenseCategory(rawItem?.category);
    totalAmount += amt;
    categoryTotals[cat] = (categoryTotals[cat] || 0) + amt;
  }
  const advanceAmount = Math.max(0, Number(report.advanceAmount) || 0);
  const differenceAmount = totalAmount - advanceAmount;
  const diffRounded = Math.round(differenceAmount);
  const differenceLabel =
    diffRounded === 0
      ? 'Sin diferencia'
      : diffRounded > 0
        ? 'Saldo a reembolsar al trabajador'
        : 'Saldo a devolver por el trabajador';
  return {
    totalAmount,
    advanceAmount,
    differenceAmount,
    differenceLabel,
    itemCount: items.length,
    categoryTotals,
  };
}

export function buildExpenseReportEmailSubject(report = {}, subjectPrefix = 'Rendición', stageTag = '') {
  const prefix = String(subjectPrefix || '').trim() || 'Rendición';
  const header = stageTag ? `${prefix} · ${stageTag}` : prefix;
  const totals = computeExpenseReportTotals(report);
  const worker = String(report.workerName || '').trim() || String(report.userEmail || '').split('@')[0];
  const proj = String(report.projectName || '').trim();
  const detail = [worker, proj, formatClpCurrency(totals.totalAmount)].filter(Boolean).join(' · ');
  return detail ? `${header} | ${detail}` : header;
}

export function buildExpenseReportEmailBody(report = {}) {
  const totals = computeExpenseReportTotals(report);
  const lines = [
    'Estimados,',
    '',
    'Adjunto los documentos PDF oficiales ADM-FO-04 / ADM-PR-02 correspondientes al siguiente detalle:',
    '',
  ];
  if (report.rendicionNumber) lines.push(`• N° de rendición: ${report.rendicionNumber}`);
  lines.push(`• Trabajador: ${report.workerName || '—'}${report.workerRut ? ` (RUT ${report.workerRut})` : ''}`);
  if (report.workerRole) lines.push(`• Cargo: ${report.workerRole}`);
  if (report.projectName) lines.push(`• Proyecto / Centro de costo: ${report.projectName}`);
  const pFrom = formatIsoDateToDashDdMmYyyy(report.periodFrom);
  const pTo = formatIsoDateToDashDdMmYyyy(report.periodTo);
  if (pFrom || pTo) lines.push(`• Período: ${pFrom || '—'} al ${pTo || '—'}`);
  const sub = formatIsoDateToDashDdMmYyyy(report.submissionDate);
  if (sub) lines.push(`• Fecha de rendición: ${sub}`);
  lines.push(`• Documentos rendidos: ${totals.itemCount}`);
  lines.push(`• Total rendido: ${formatClpCurrency(totals.totalAmount)}`);
  lines.push(`• Anticipo / fondo recibido: ${formatClpCurrency(totals.advanceAmount)}`);
  lines.push(`• ${totals.differenceLabel}: ${formatClpCurrency(Math.abs(totals.differenceAmount))}`);
  const nonZeroCats = EXPENSE_CATEGORIES.filter((c) => (totals.categoryTotals[c] || 0) > 0);
  if (nonZeroCats.length > 0) {
    lines.push('');
    lines.push('Resumen por categoría:');
    for (const cat of nonZeroCats) {
      lines.push(`  - ${cat}: ${formatClpCurrency(totals.categoryTotals[cat])}`);
    }
  }
  lines.push('');
  lines.push('Saludos cordiales,');
  if (report.workerName) lines.push(report.workerName);
  return lines.join('\n');
}

export const EXPENSE_ADVANCE_STATUS_LABELS = {
  PENDIENTE_SUPERVISOR: 'Pendiente Supervisor',
  RECHAZADA_SUPERVISOR: 'Rechazada por Supervisor',
  APROBADA_SUPERVISOR_POR_ENVIAR: 'Aprobada Sup. · Por enviar a Finanzas',
  ENVIADA_A_FINANZAS: 'En Finanzas (Depósito)',
  RECHAZADA_FINANZAS: 'Rechazada por Finanzas',
  APROBADA_FINANZAS_POR_ENVIAR: 'Depositada y Abonada · Por enviar a Contabilidad',
  ENVIADA_A_CONTABILIDAD: 'En Contabilidad (3ra Firma)',
  RECHAZADA_CONTABILIDAD: 'Rechazada por Contabilidad',
  CONTABILIZADA_APROBADA: 'Aprobada y Archivada',
};

export function isAdvanceRejectedStatus(status = '') {
  return String(status || '').startsWith('RECHAZADA_');
}

export function checkAdvanceEligibility({
  userEmail = '',
  userUid = '',
  advances = [],
  authorizations = [],
  walletBalance = null,
} = {}) {
  const cleanEmail = normalizeEmail(userEmail);
  const cleanUid = String(userUid || '').trim();
  const mineAdv = (advances || []).filter((adv) => {
    if (!adv) return false;
    const matchUid = cleanUid && adv.requesterUid === cleanUid;
    const matchEm = cleanEmail && normalizeEmail(adv.requesterEmail) === cleanEmail;
    return matchUid || matchEm;
  });
  const mineAuth = deduplicateExpenseAuthorizations(authorizations).filter((auth) => {
    if (!auth) return false;
    const matchUid = cleanUid && auth.requesterUid === cleanUid;
    const matchEm = cleanEmail && normalizeEmail(auth.requesterEmail) === cleanEmail;
    return matchUid || matchEm;
  });

  const pendingReturns = mineAuth.filter(
    (auth) => auth.settlementType === 'DEVOLUCION' && auth.returnStatus === 'PENDIENTE_TRABAJADOR'
  );

  const creditedAdvances = mineAdv
    .filter((adv) => adv.walletCredited || adv.status === 'CONTABILIZADA_APROBADA')
    .sort(
      (a, b) =>
        (Number(b.financeApprovedAtMillis || b.accountingApprovedAtMillis || b.requestedAtMillis) || 0) -
        (Number(a.financeApprovedAtMillis || a.accountingApprovedAtMillis || a.requestedAtMillis) || 0)
    );
  const inTransitAdvances = mineAdv.filter(
    (adv) => !adv.walletCredited && adv.status !== 'CONTABILIZADA_APROBADA' && !isAdvanceRejectedStatus(adv.status)
  );

  let unrendidoCreditedCount = 0;
  if (walletBalance !== null && walletBalance !== undefined) {
    let rem = Math.max(0, Number(walletBalance) || 0);
    if (rem > 0) {
      for (const adv of creditedAdvances) {
        if (rem <= 0) break;
        unrendidoCreditedCount += 1;
        rem -= Math.max(0, Number(adv.amount) || 0);
      }
    }
  } else {
    const settledWithAdvanceCount = mineAuth.filter(
      (auth) =>
        (auth.financeStatus === 'APROBADA_FINANZAS' || auth.accountingArchiveStatus === 'ARCHIVADA_CERRADA') &&
        (Number(auth.advanceAmountSnapshot) || 0) > 0
    ).length;
    unrendidoCreditedCount = Math.max(0, creditedAdvances.length - settledWithAdvanceCount);
  }

  const unsettledAdvanceCount = inTransitAdvances.length + unrendidoCreditedCount;
  const reasons = [];
  if (pendingReturns.length > 0) {
    reasons.push(`Tienes ${pendingReturns.length} devolución(es) de saldo pendiente(s) por transferir a CORE-TEC.`);
  }
  if (unsettledAdvanceCount > 2) {
    reasons.push(`Mantienes ${unsettledAdvanceCount} anticipos sin rendir (máximo permitido: 2 según Sección 12 ADM-PR-02).`);
  }
  return {
    allowed: reasons.length === 0,
    unsettledAdvanceCount,
    pendingReturnCount: pendingReturns.length,
    reasons,
    reasonText: reasons.join(' '),
  };
}

export function normalizeExpenseAdvance(raw = {}, docId = '') {
  const src = raw && typeof raw === 'object' ? raw : {};
  const validStatuses = Object.keys(EXPENSE_ADVANCE_STATUS_LABELS);
  const rawSt = String(src.status || 'PENDIENTE_SUPERVISOR').trim().toUpperCase();
  const status = validStatuses.includes(rawSt) ? rawSt : 'PENDIENTE_SUPERVISOR';
  const reqSig = sanitizeDataImageUrl(src.requesterSignatureDataUrl, false);
  const supSig = sanitizeDataImageUrl(src.approverSignatureDataUrl, false);
  const finSig = sanitizeDataImageUrl(src.financeSignatureDataUrl, false);
  const accSig = sanitizeDataImageUrl(src.accountingSignatureDataUrl, false);
  const amtNum = Number(src.amount);
  const chainEmails = Array.isArray(src.chainEmails)
    ? Array.from(new Set(src.chainEmails.map((e) => normalizeEmail(e)).filter(Boolean))).slice(0, 20)
    : [];
  const unreadRejectionForEmails = Array.isArray(src.unreadRejectionForEmails)
    ? Array.from(new Set(src.unreadRejectionForEmails.map((e) => normalizeEmail(e)).filter(Boolean))).slice(0, 20)
    : [];

  return {
    id: String(docId || src.id || '').trim(),
    requesterUid: String(src.requesterUid || '').trim(),
    requesterEmail: normalizeEmail(src.requesterEmail || ''),
    requesterName: String(src.requesterName || '').trim().slice(0, 100),
    requesterRut: String(src.requesterRut || '').trim().slice(0, 30),
    requesterRole: String(src.requesterRole || '').trim().slice(0, 80),
    projectId: String(src.projectId || '').trim().slice(0, 128),
    projectName: String(src.projectName || '').trim().slice(0, 120),
    amount: Number.isFinite(amtNum) ? Math.max(0, Math.min(1_000_000_000, amtNum)) : 0,
    reason: String(src.reason || '').trim().slice(0, 500),
    status,
    requesterSignatureDataUrl: reqSig,
    approverEmail: normalizeEmail(src.approverEmail || ''),
    approverUid: String(src.approverUid || '').trim(),
    approverName: String(src.approverName || '').trim().slice(0, 100),
    approverRole: String(src.approverRole || '').trim().slice(0, 80),
    approverSignatureDataUrl: supSig,
    supervisorResolvedDateIso: sanitizeIsoDateKey(src.supervisorResolvedDateIso),
    supervisorComment: String(src.supervisorComment || '').trim().slice(0, 400),
    supervisorApprovedAtMillis: Number(src.supervisorApprovedAtMillis) || 0,
    sentToFinanceAtMillis: Number(src.sentToFinanceAtMillis) || 0,
    sentToFinanceByEmail: normalizeEmail(src.sentToFinanceByEmail || ''),
    financeHeadEmail: normalizeEmail(src.financeHeadEmail || ''),
    financeHeadName: String(src.financeHeadName || '').trim().slice(0, 100),
    financeSignatureDataUrl: finSig,
    financeResolvedDateIso: sanitizeIsoDateKey(src.financeResolvedDateIso),
    financeComment: String(src.financeComment || '').trim().slice(0, 400),
    financeApprovedAtMillis: Number(src.financeApprovedAtMillis) || 0,
    sentToAccountingAtMillis: Number(src.sentToAccountingAtMillis) || 0,
    sentToAccountingByEmail: normalizeEmail(src.sentToAccountingByEmail || ''),
    accountingHeadEmail: normalizeEmail(src.accountingHeadEmail || ''),
    accountingHeadName: String(src.accountingHeadName || '').trim().slice(0, 100),
    accountingSignatureDataUrl: accSig,
    accountingResolvedDateIso: sanitizeIsoDateKey(src.accountingResolvedDateIso),
    accountingComment: String(src.accountingComment || '').trim().slice(0, 400),
    accountingApprovedAtMillis: Number(src.accountingApprovedAtMillis) || 0,
    transferReceiptDataUrl: sanitizeDataImageUrl(src.transferReceiptDataUrl, true),
    transferDateIso: sanitizeIsoDateKey(src.transferDateIso),
    transferNote: String(src.transferNote || '').trim().slice(0, 300),
    rejectedByRole: String(src.rejectedByRole || '').trim(),
    rejectedByName: String(src.rejectedByName || '').trim().slice(0, 100),
    rejectionComment: String(src.rejectionComment || '').trim().slice(0, 400),
    chainEmails,
    unreadRejectionForEmails,
    walletCredited: !!src.walletCredited,
    walletTransactionId: String(src.walletTransactionId || '').trim(),
    requestedAtMillis: Number(src.requestedAtMillis) || 0,
    updatedAtMillis: Number(src.updatedAtMillis) || (src.updatedAt?.toMillis?.() ?? 0),
  };
}

export function normalizeExpenseWallet(raw = null, docId = '') {
  const src = raw && typeof raw === 'object' ? raw : {};
  return {
    id: String(docId || src.userId || '').trim(),
    userId: String(src.userId || docId || '').trim(),
    userEmail: normalizeEmail(src.userEmail || ''),
    balanceClp: Math.max(0, Number(src.balanceClp) || 0),
    totalCreditedClp: Math.max(0, Number(src.totalCreditedClp) || 0),
    totalDebitedClp: Math.max(0, Number(src.totalDebitedClp) || 0),
    lastAdvanceId: String(src.lastAdvanceId || '').trim(),
    lastAuthId: String(src.lastAuthId || '').trim(),
    lastTxId: String(src.lastTxId || '').trim(),
    lastMovementAtMillis: Number(src.lastMovementAtMillis) || 0,
  };
}

export function normalizeExpenseWalletTransaction(raw = {}, docId = '') {
  const src = raw && typeof raw === 'object' ? raw : {};
  const rawType = String(src.type || 'ANTICIPO_APROBADO').trim().toUpperCase();
  return {
    docId: String(docId || src.id || '').trim(),
    id: String(src.id || docId || '').trim(),
    walletUid: String(src.walletUid || '').trim(),
    type: rawType === 'RENDICION_APROBADA' ? 'RENDICION_APROBADA' : 'ANTICIPO_APROBADO',
    amountClp: Math.max(0, Number(src.amountClp) || 0),
    balanceAfterClp: Math.max(0, Number(src.balanceAfterClp) || 0),
    referenceId: String(src.referenceId || '').trim(),
    projectName: String(src.projectName || '').trim().slice(0, 120),
    note: String(src.note || '').trim().slice(0, 300),
    actorEmail: normalizeEmail(src.actorEmail || ''),
    createdAtMillis: Number(src.createdAtMillis) || 0,
  };
}

export function computeWalletApplication(walletBalance = 0, reportTotal = 0) {
  const safeBalance = Math.max(0, Number(walletBalance) || 0);
  const safeTotal = Math.max(0, Number(reportTotal) || 0);
  const appliedFromWallet = Math.min(safeBalance, safeTotal);
  const remainingWalletBalance = Math.max(0, safeBalance - appliedFromWallet);
  const reimbursableDifference = Math.max(0, safeTotal - safeBalance);
  return {
    walletBalanceBefore: safeBalance,
    reportTotal: safeTotal,
    appliedFromWallet,
    remainingWalletBalance,
    reimbursableDifference,
  };
}

export function buildAdvanceChainEmails(...emails) {
  return Array.from(
    new Set(
      emails
        .map((e) => normalizeEmail(e))
        .filter((e) => e.includes('@') && e.length <= 120)
    )
  ).slice(0, 20);
}

export function buildAdvanceToFinanceEmailSubject(advance = {}) {
  const worker = advance.requesterName || String(advance.requesterEmail || '').split('@')[0];
  const detail = [worker, advance.projectName, formatClpCurrency(advance.amount)].filter(Boolean).join(' · ');
  return detail ? `Anticipo · A Finanzas | ${detail}` : 'Anticipo · A Finanzas';
}

export function buildAdvanceToFinanceEmailBody(advance = {}) {
  const lines = [
    'Estimada Jefatura de Finanzas,',
    '',
    'Adjunto ficha PDF oficial ADM-FO-06 de Solicitud de Anticipo con la firma del trabajador solicitante y V°B° de su superior:',
    '',
    `• Solicitante: ${advance.requesterName || advance.requesterEmail}${advance.requesterRut ? ` (RUT ${advance.requesterRut})` : ''}`,
  ];
  if (advance.requesterRole) lines.push(`• Cargo: ${advance.requesterRole}`);
  if (advance.projectName) lines.push(`• Proyecto: ${advance.projectName}`);
  lines.push(`• Monto solicitado: ${formatClpCurrency(advance.amount)}`);
  lines.push(`• Motivo: ${advance.reason || '—'}`);
  lines.push(`• Autorizado por Supervisor: ${advance.approverName || advance.approverEmail} (${formatIsoDateToDashDdMmYyyy(advance.supervisorResolvedDateIso)})`);
  lines.push('');
  lines.push('Esta solicitud queda disponible en su bandeja de Finanzas en Avance WTG para aprobar, adjuntar comprobante de depósito (acreditando la billetera) y remitir a Contabilidad.');
  return lines.join('\n');
}

export function buildAdvanceToAccountingEmailSubject(advance = {}) {
  const worker = advance.requesterName || String(advance.requesterEmail || '').split('@')[0];
  const detail = [worker, advance.projectName, formatClpCurrency(advance.amount)].filter(Boolean).join(' · ');
  return detail ? `Anticipo · A Contabilidad (3ra Firma) | ${detail}` : 'Anticipo · A Contabilidad (3ra Firma)';
}

export function buildAdvanceToAccountingEmailBody(advance = {}) {
  const lines = [
    'Estimada Jefatura de Contabilidad,',
    '',
    'Adjunto ficha PDF oficial ADM-FO-06 de Solicitud de Anticipo aprobada y depositada por Finanzas, junto con su comprobante bancario de depósito:',
    '',
    `• Solicitante: ${advance.requesterName || advance.requesterEmail}${advance.requesterRut ? ` (RUT ${advance.requesterRut})` : ''}`,
  ];
  if (advance.projectName) lines.push(`• Proyecto: ${advance.projectName}`);
  lines.push(`• Monto transferido y abonado: ${formatClpCurrency(advance.amount)}`);
  lines.push(`• Motivo: ${advance.reason || '—'}`);
  lines.push(`• Supervisor: ${advance.approverName || advance.approverEmail} (${formatIsoDateToDashDdMmYyyy(advance.supervisorResolvedDateIso)})`);
  lines.push(`• Finanzas (depósito): ${advance.financeHeadName || advance.financeHeadEmail} (${formatIsoDateToDashDdMmYyyy(advance.financeResolvedDateIso)})`);
  lines.push('');
  lines.push('Queda disponible en su bandeja de Contabilidad en Avance WTG para revisar el respaldo de depósito y estampar la 3ra firma de cierre contable.');
  return lines.join('\n');
}

export function countPendingExpenseTabBadges({
  userEmail = '',
  settings = null,
  authorizations = [],
  advances = [],
} = {}) {
  const clean = normalizeEmail(userEmail);
  if (!clean) return 0;
  const isFin = isFinanceHeadUser(settings, clean);
  const isAcc = isAccountingHeadUser(settings, clean);
  const dedupedAuths = deduplicateExpenseAuthorizations(authorizations);
  const pendingAuths = dedupedAuths.filter((a) => {
    const isSupPend = normalizeEmail(a.approverEmail) === clean && a.status === 'PENDIENTE';
    const isAccStage5 = isAcc && a.status === 'APROBADA' && (!a.accountingStatus || a.accountingStatus === 'PENDIENTE_CONTABILIDAD');
    const isAccArchive = isAcc && a.financeStatus === 'APROBADA_FINANZAS' && a.accountingArchiveStatus !== 'ARCHIVADA_CERRADA' && a.returnStatus !== 'PENDIENTE_TRABAJADOR';
    const isFinStage6 = isFin && isAccountingConformingStatus(a.accountingStatus) && (!a.financeStatus || a.financeStatus === 'PENDIENTE_FINANZAS');
    const isWorkerReturn = normalizeEmail(a.requesterEmail) === clean && a.settlementType === 'DEVOLUCION' && a.returnStatus === 'PENDIENTE_TRABAJADOR';
    return isSupPend || isAccStage5 || isAccArchive || isFinStage6 || isWorkerReturn;
  }).length;
  const pendingAdvances = (advances || []).filter((adv) => {
    const st = adv.status;
    const isSupAction =
      normalizeEmail(adv.approverEmail) === clean &&
      (st === 'PENDIENTE_SUPERVISOR' || st === 'APROBADA_SUPERVISOR_POR_ENVIAR');
    const isFinAction =
      isFin && (st === 'ENVIADA_A_FINANZAS' || st === 'APROBADA_FINANZAS_POR_ENVIAR');
    const isAccAction = isAcc && st === 'ENVIADA_A_CONTABILIDAD';
    const hasUnreadRej = (adv.unreadRejectionForEmails || []).some((e) => normalizeEmail(e) === clean);
    return isSupAction || isFinAction || isAccAction || hasUnreadRej;
  }).length;
  return pendingAuths + pendingAdvances;
}




