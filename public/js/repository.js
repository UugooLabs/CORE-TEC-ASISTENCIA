import {
  arrayRemove,
  collection,
  deleteDoc,
  deleteField,
  doc,
  getDoc,
  getDocFromCache,
  getDocs,
  getDocsFromCache,
  onSnapshot,
  query,
  runTransaction,
  serverTimestamp,
  setDoc,
  updateDoc,
  where,
  writeBatch,
} from 'https://www.gstatic.com/firebasejs/10.14.1/firebase-firestore.js';
import { auth, db } from './firebase-config.js';
import {
  ADMIN_TIERS,
  APPROVAL_RESOLUTION_STATUS,
  APPROVAL_TYPES,
  DEFAULT_CLEANING_PARTS,
  DEFAULT_REPAIR_STAGES,
  STANDALONE_BODEGA_PROJECT_ID,
  STANDALONE_OFICINA_PROJECT_ID,
  WORK_TYPES,
  adminTierForEmail,
  attendanceDocId,
  attendanceMemberKeyId,
  buildAdvanceChainEmails,
  calculateHoistPercent,
  clampModalityForWorkType,
  codeForWorkType,
  computeProjectSummary,
  createStandaloneAttendanceProject,
  currentTodayDateKey,
  deduplicateExpenseAuthorizations,
  defaultAttendanceMarkingSettings,
  enqueuePendingApprovalAction,
  getPendingApprovalQueue,
  inventoryAreaMeta,
  inventoryCategoryMeta,
  inventoryCategorySupportsCondition,
  inventoryConditionMeta,
  inventoryControlTypeMeta,
  inventoryUnitMeta,
  hasValidAttendanceFicha,
  isOfficialBodegueroMember,
  isProjectAdmin,
  isProjectSupervisor,
  isStandaloneAttendanceProjectId,
  labelForWorkType,
  normalizeAppRelease,
  normalizeAttendanceMarkingSettings,
  normalizeCodeCatalog,
  normalizeConsumableAssignedStages,
  normalizeConsumableLineSequence,
  normalizeEmail,
  normalizeExpenseAdvance,
  normalizeExpenseAuthorization,
  normalizeExpenseReport,
  normalizeExpenseReportItem,
  normalizeExpenseWallet,
  normalizeExpenseWalletTransaction,
  formatRendicionNumber,
  isExpenseItemFutureMonth,
  resolveRendicionYearFromIso,
  normalizeOptionalPercent,
  normalizePersonNameForDedup,
  normalizeStageWorkDays,
  normalizeStagesForSave,
  normalizeTimeHhMm,
  normalizeUserCode,
  normalizeUserExpenseProfile,
  normalizeWorkspaceExpenseSettings,
  projectInventoryOriginMeta,
  recordBelongsToUser,
  removePendingApprovalAction,
  resolveProfileDisplayName,
  resolveWorkerProfileForIdentity,
  resolvedAdminEmails,
  sanitizeIsoDateKey,
  validateMonotonicRepairTaskPercents,
  workerProfileDocId,
} from './models.js';
import {
  applySection11TransferOtRules,
  bitacoraDocId,
  computeBitacoraDayTotals,
  computeClassicAttendanceSyncSummary,
  findBitacoraCode,
  initialActivityCodeForWorkType,
  normalizeBitacoraSegment,
  normalizeDailyBitacora,
  snapHhMmToQuarterHour,
  sortBitacoraSegments,
} from './bitacora-models.js';
import {
  buildFirestoreSnapshotPayload,
  buildPortableBackupBundle,
  isValidFirestoreId,
  parseFirestoreSnapshot,
  summarizeBackupBundle,
} from './backup.js';

export { enqueuePendingApprovalAction, getPendingApprovalQueue, removePendingApprovalAction };

function requireUser() {
  const user = auth.currentUser;
  if (!user || !user.uid) throw new Error('Debes iniciar sesión con Google para continuar.');
  const email = normalizeEmail(user.email);
  if (!email) throw new Error('Tu cuenta de Google no tiene un correo verificado.');
  return { uid: user.uid, email, displayName: user.displayName || '', photoURL: user.photoURL || '' };
}

export function isDeviceOnline() {
  return typeof navigator === 'undefined' ? true : navigator.onLine !== false;
}

export function isOfflineFirestoreError(err) {
  const code = String(err?.code || '').toLowerCase();
  const msg = String(err?.message || '').toLowerCase();
  return (
    code === 'unavailable' ||
    code === 'deadline-exceeded' ||
    msg.includes('offline') ||
    msg.includes('unavailable') ||
    msg.includes('failed to get document') ||
    msg.includes('network')
  );
}

export function isTransientOfflineError(err) {
  return !isDeviceOnline() || isOfflineFirestoreError(err);
}

async function getDocCacheFirst(ref, timeoutMs = 1500) {
  try {
    const cached = await getDocFromCache(ref);
    if (cached && cached.exists()) return cached;
  } catch {
    // not in cache yet
  }
  if (!isDeviceOnline()) return null;
  try {
    return await Promise.race([
      getDoc(ref),
      new Promise((resolve) => setTimeout(() => resolve(null), timeoutMs)),
    ]);
  } catch (err) {
    if (isOfflineFirestoreError(err)) return null;
    throw err;
  }
}

async function getDocsCacheFirst(q, timeoutMs = 1500) {
  let cachedSnap = null;
  try {
    cachedSnap = await getDocsFromCache(q);
  } catch {
    cachedSnap = null;
  }
  if (!isDeviceOnline()) {
    return cachedSnap || { docs: [], empty: true, size: 0 };
  }
  try {
    const res = await Promise.race([
      getDocs(q),
      new Promise((resolve) => setTimeout(() => resolve(null), timeoutMs)),
    ]);
    return res || cachedSnap || { docs: [], empty: true, size: 0 };
  } catch (err) {
    if (isOfflineFirestoreError(err)) {
      return cachedSnap || { docs: [], empty: true, size: 0 };
    }
    throw err;
  }
}

async function commitWriteQueued(promise, timeoutMs = 1200) {
  if (!isDeviceOnline()) {
    await Promise.race([
      promise.catch((err) => {
        if (!isOfflineFirestoreError(err)) throw err;
      }),
      new Promise((resolve) => setTimeout(resolve, 180)),
    ]);
    return;
  }
  await Promise.race([
    promise.catch((err) => {
      if (!isOfflineFirestoreError(err)) throw err;
    }),
    new Promise((resolve) => setTimeout(resolve, timeoutMs)),
  ]);
}

async function runTransactionWithTimeout(updateFn, timeoutMs = 3500) {
  let timer = null;
  try {
    return await Promise.race([
      runTransaction(db, updateFn),
      new Promise((_, reject) => {
        timer = setTimeout(() => {
          const err = new Error('Tiempo de espera agotado en transacción Firestore (offline fallback)');
          err.code = 'deadline-exceeded';
          reject(err);
        }, timeoutMs);
      }),
    ]);
  } finally {
    if (timer != null) clearTimeout(timer);
  }
}

function resolveActorName(actorEmail, project, workerProfiles = []) {
  const user = auth.currentUser;
  return resolveProfileDisplayName(actorEmail, user?.displayName || '', workerProfiles, project ? [project] : []);
}

export function observeProjects(emailLower, onData, onError) {
  const clean = normalizeEmail(emailLower);
  if (!clean) return () => {};
  const q = query(collection(db, 'projects'), where('memberEmails', 'array-contains', clean));
  return onSnapshot(
    q,
    { includeMetadataChanges: true },
    (snap) => {
      const list = snap.docs.map((d) => ({
        id: d.id,
        ...d.data(),
        _hasPendingWrites: !!d.metadata?.hasPendingWrites,
      }));
      list.sort((a, b) => {
        const tb = b.updatedAt?.toMillis?.() || b.createdAt?.toMillis?.() || 0;
        const ta = a.updatedAt?.toMillis?.() || a.createdAt?.toMillis?.() || 0;
        return tb - ta;
      });
      onData(list);
    },
    (err) => onError?.(err)
  );
}

export function observeProjectSubcollection(
  projectId,
  subName,
  onData,
  onError,
  emailLower = '',
  unfiltered = false
) {
  if (!projectId) return () => {};
  const clean = normalizeEmail(emailLower || auth.currentUser?.email || '');
  if (!clean && !unfiltered) return () => {};
  const baseRef = collection(db, 'projects', projectId, subName);

  if (!unfiltered && (subName === 'attendance' || subName === 'approvalRequests')) {
    const bucketMaps = {
      member: new Map(),
      selfTarget: new Map(),
      selfRequester: new Map(),
    };
    const emitMerged = () => {
      const merged = new Map();
      for (const bucket of Object.values(bucketMaps)) {
        for (const [id, item] of bucket.entries()) {
          const prev = merged.get(id);
          if (!prev || (!prev._hasPendingWrites && item._hasPendingWrites)) {
            merged.set(id, item);
          }
        }
      }
      onData([...merged.values()]);
    };
    const mapSnap = (bucketKey, snap) => {
      const next = new Map();
      snap.docs.forEach((d) => {
        next.set(d.id, {
          id: d.id,
          ...d.data(),
          _hasPendingWrites: !!d.metadata?.hasPendingWrites,
        });
      });
      bucketMaps[bucketKey] = next;
      emitMerged();
    };
    const unsubs = [
      onSnapshot(
        query(baseRef, where('memberEmails', 'array-contains', clean)),
        { includeMetadataChanges: true },
        (snap) => mapSnap('member', snap),
        (err) => onError?.(err)
      ),
    ];
    if (subName === 'attendance') {
      unsubs.push(
        onSnapshot(
          query(baseRef, where('userEmail', '==', clean)),
          { includeMetadataChanges: true },
          (snap) => mapSnap('selfTarget', snap),
          () => {}
        )
      );
    } else {
      unsubs.push(
        onSnapshot(
          query(baseRef, where('targetUserEmail', '==', clean)),
          { includeMetadataChanges: true },
          (snap) => mapSnap('selfTarget', snap),
          () => {}
        )
      );
      unsubs.push(
        onSnapshot(
          query(baseRef, where('requesterEmail', '==', clean)),
          { includeMetadataChanges: true },
          (snap) => mapSnap('selfRequester', snap),
          () => {}
        )
      );
    }
    return () => unsubs.forEach((fn) => fn?.());
  }

  const q = unfiltered ? baseRef : query(baseRef, where('memberEmails', 'array-contains', clean));
  let fallbackUnsub = null;
  const mainUnsub = onSnapshot(
    q,
    { includeMetadataChanges: true },
    (snap) => {
      const items = snap.docs.map((d) => ({
        id: d.id,
        ...d.data(),
        _hasPendingWrites: !!d.metadata?.hasPendingWrites,
      }));
      onData(items);
    },
    (err) => {
      if (unfiltered && clean && !fallbackUnsub) {
        fallbackUnsub = observeProjectSubcollection(projectId, subName, onData, onError, clean, false);
        return;
      }
      onError?.(err);
    }
  );
  return () => {
    mainUnsub();
    fallbackUnsub?.();
  };
}

function collectWorkspacePlatinumAdmins(projects = [], fichas = []) {
  const out = new Set();
  for (const proj of projects || []) {
    if (!proj || proj.deleted) continue;
    const ownerEm = normalizeEmail(proj.ownerEmail);
    if (ownerEm) out.add(ownerEm);
    for (const em of resolvedAdminEmails(proj)) {
      const clean = normalizeEmail(em);
      if (clean && adminTierForEmail(proj, clean) === 'PLATINUM') out.add(clean);
    }
    for (const [k, tier] of Object.entries(proj.adminTiers || {})) {
      const clean = normalizeEmail(k);
      if (clean && String(tier || '').toUpperCase() === 'PLATINUM') out.add(clean);
    }
  }
  for (const wp of fichas || []) {
    const clean = normalizeEmail(wp?.email);
    if (
      clean &&
      (wp.role === 'ADMIN' || wp.role === 'OWNER') &&
      String(wp.adminTier || '').toUpperCase() === 'PLATINUM'
    ) {
      out.add(clean);
    }
  }
  return [...out].slice(0, 30);
}

function collectWorkspaceApproverAdmins(projects = [], fichas = []) {
  const out = new Set(collectWorkspacePlatinumAdmins(projects, fichas));
  for (const proj of projects || []) {
    if (!proj || proj.deleted) continue;
    for (const em of resolvedAdminEmails(proj)) {
      const clean = normalizeEmail(em);
      if (clean && adminTierForEmail(proj, clean) !== 'CORPORATE') out.add(clean);
    }
    for (const [k, tier] of Object.entries(proj.adminTiers || {})) {
      const clean = normalizeEmail(k);
      if (clean && String(tier || '').toUpperCase() !== 'CORPORATE') out.add(clean);
    }
  }
  for (const wp of fichas || []) {
    const clean = normalizeEmail(wp?.email);
    if (
      clean &&
      (wp.role === 'ADMIN' || wp.role === 'OWNER') &&
      String(wp.adminTier || '').toUpperCase() !== 'CORPORATE'
    ) {
      out.add(clean);
    }
  }
  return [...out].slice(0, 50);
}

function collectWorkspaceBodegueros(projects = [], fichas = []) {
  const out = new Set();
  for (const proj of projects || []) {
    if (!proj || proj.deleted) continue;
    for (const em of proj.bodegueroEmails || []) {
      const clean = normalizeEmail(em);
      if (clean && clean.includes('@')) out.add(clean);
    }
    for (const mp of proj.memberProfiles || []) {
      const clean = normalizeEmail(mp?.email);
      if (clean && clean.includes('@') && String(mp?.role || '').toUpperCase() === 'BODEGUERO') {
        out.add(clean);
      }
    }
  }
  for (const wp of fichas || []) {
    const clean = normalizeEmail(wp?.email);
    if (clean && clean.includes('@') && (String(wp?.role || '').toUpperCase() === 'BODEGUERO' || !!wp?.temporaryWarehouseKeeper)) {
      out.add(clean);
    }
  }
  return [...out].sort().slice(0, 60);
}

function collectWorkspaceDisabledAttendanceApprovers(fichas = []) {
  const out = new Set();
  for (const wp of fichas || []) {
    const clean = normalizeEmail(wp?.email);
    if (
      clean &&
      (wp.role === 'ADMIN' || wp.role === 'OWNER') &&
      String(wp.adminTier || '').toUpperCase() !== 'CORPORATE' &&
      wp.canApproveAttendance === false
    ) {
      out.add(clean);
    }
  }
  return [...out].sort().slice(0, 60);
}

function computeViewerEmailsForProfile(
  targetEmail,
  projects = [],
  adminEmails = [],
  existingViewerEmails = []
) {
  const out = new Set();
  const cleanTarget = normalizeEmail(targetEmail);
  if (cleanTarget) out.add(cleanTarget);
  for (const em of adminEmails || []) {
    const clean = normalizeEmail(em);
    if (clean) out.add(clean);
  }
  for (const proj of projects || []) {
    if (!proj || proj.deleted) continue;
    const ownerEm = normalizeEmail(proj.ownerEmail);
    if (ownerEm) out.add(ownerEm);
    for (const em of proj.memberEmails || []) {
      const clean = normalizeEmail(em);
      if (clean) out.add(clean);
    }
    for (const em of resolvedAdminEmails(proj)) {
      const clean = normalizeEmail(em);
      if (clean) out.add(clean);
    }
  }
  for (const em of existingViewerEmails || []) {
    const clean = normalizeEmail(em);
    if (clean) out.add(clean);
  }
  return [...out].slice(0, 100);
}

function sanitizeProjectAssignmentsForSave(rawList) {
  const seen = new Set();
  const out = [];
  for (const entry of Array.isArray(rawList) ? rawList : []) {
    const pid = String(entry?.projectId || '').trim().slice(0, 128);
    if (!pid || seen.has(pid)) continue;
    seen.add(pid);
    out.push({
      projectId: pid,
      startDate: sanitizeIsoDateKey(entry?.startDate),
      endDate: sanitizeIsoDateKey(entry?.endDate),
    });
    if (out.length >= 40) break;
  }
  return out;
}

export function observeWorkerProfiles(emailLower, isAnyAdmin, onData) {
  const clean = normalizeEmail(emailLower);
  if (!clean) {
    onData([]);
    return () => {};
  }

  const selfDocId = workerProfileDocId(clean);
  const sources = {
    doc: [],
    email: [],
    viewer: [],
    admin: [],
    all: [],
  };
  const settled = new Set();
  let emittedOnce = false;
  let flushTimer = null;

  const emitMerged = () => {
    emittedOnce = true;
    if (flushTimer) {
      clearTimeout(flushTimer);
      flushTimer = null;
    }
    const mergedByEmail = new Map();
    const allCandidates = [
      ...sources.doc,
      ...sources.email,
      ...sources.viewer,
      ...sources.admin,
      ...sources.all,
    ];
    for (const wp of allCandidates) {
      if (!wp) continue;
      const em = normalizeEmail(wp.email);
      if (!em || !em.includes('@')) continue;
      const canonicalId = workerProfileDocId(em);
      const existing = mergedByEmail.get(em);
      if (
        !existing ||
        (!existing.id && wp.id) ||
        (existing.id !== canonicalId && wp.id === canonicalId) ||
        (!existing.displayName && wp.displayName)
      ) {
        mergedByEmail.set(em, wp);
      }
    }
    const list = [...mergedByEmail.values()];
    list.sort((a, b) =>
      String(a.displayName || a.email || '').localeCompare(String(b.displayName || b.email || ''))
    );
    onData(list);
  };

  const handleSettle = (key, items) => {
    sources[key] = items;
    settled.add(key);
    if (settled.size >= 5 || emittedOnce || !isDeviceOnline()) {
      emitMerged();
    } else if (!flushTimer) {
      flushTimer = setTimeout(() => {
        if (!emittedOnce && settled.size > 0) emitMerged();
      }, 1500);
    }
  };

  const unsubDoc = onSnapshot(
    doc(db, 'workerProfiles', selfDocId),
    (snap) => {
      const items = snap.exists() ? [{ id: snap.id, ...snap.data() }] : [];
      handleSettle('doc', items);
    },
    () => handleSettle('doc', [])
  );

  const unsubEmail = onSnapshot(
    query(collection(db, 'workerProfiles'), where('email', '==', clean)),
    (snap) => {
      handleSettle(
        'email',
        snap.docs.map((d) => ({ id: d.id, ...d.data() }))
      );
    },
    () => handleSettle('email', [])
  );

  const unsubViewer = onSnapshot(
    query(collection(db, 'workerProfiles'), where('viewerEmails', 'array-contains', clean)),
    (snap) => {
      handleSettle(
        'viewer',
        snap.docs.map((d) => ({ id: d.id, ...d.data() }))
      );
    },
    () => handleSettle('viewer', [])
  );

  const unsubAdmin = onSnapshot(
    query(collection(db, 'workerProfiles'), where('adminEmails', 'array-contains', clean)),
    (snap) => {
      handleSettle(
        'admin',
        snap.docs.map((d) => ({ id: d.id, ...d.data() }))
      );
    },
    () => handleSettle('admin', [])
  );

  const unsubAll = onSnapshot(
    collection(db, 'workerProfiles'),
    (snap) => {
      handleSettle(
        'all',
        snap.docs.map((d) => ({ id: d.id, ...d.data() }))
      );
    },
    () => handleSettle('all', [])
  );

  return () => {
    if (flushTimer) clearTimeout(flushTimer);
    unsubDoc();
    unsubEmail();
    unsubViewer();
    unsubAdmin();
    unsubAll();
  };
}

export function observeWorkspaceSchedules(onData, onError) {
  return onSnapshot(
    doc(db, 'workspaceConfig', 'schedules'),
    (snap) => {
      if (!snap.exists()) {
        onData({});
        return;
      }
      const d = snap.data() || {};
      const out = {};
      if (d.oficinaPolicy && typeof d.oficinaPolicy === 'object') {
        out[STANDALONE_OFICINA_PROJECT_ID] = d.oficinaPolicy;
      }
      if (d.bodegaPolicy && typeof d.bodegaPolicy === 'object') {
        out[STANDALONE_BODEGA_PROJECT_ID] = d.bodegaPolicy;
      }
      onData(out);
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function updateWorkspaceSchedulePolicy(targetId, policy, adminProjects) {
  const { uid, email } = requireUser();
  const eligible = (adminProjects || []).filter(
    (p) => !p.deleted && isProjectAdmin(p, email, uid) && adminTierForEmail(p, email) !== 'CORPORATE'
  );
  if (eligible.length === 0) {
    throw new Error('Necesitas al menos un proyecto administrado por Platinum o Gold para sincronizar jornadas globales.');
  }
  const sourceProj = eligible[0];
  const fieldKey = targetId === STANDALONE_BODEGA_PROJECT_ID ? 'bodegaPolicy' : 'oficinaPolicy';
  const ref = doc(db, 'workspaceConfig', 'schedules');
  const snap = await getDocCacheFirst(ref);
  if (snap?.exists?.() !== true) {
    await commitWriteQueued(
      setDoc(ref, {
        ownerId: uid,
        sourceProjectId: sourceProj.id,
        [fieldKey]: policy,
        updatedByEmail: email,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  } else {
    await commitWriteQueued(
      updateDoc(ref, {
        sourceProjectId: sourceProj.id,
        [fieldKey]: policy,
        updatedByEmail: email,
        updatedAt: serverTimestamp(),
      })
    );
  }
}

export function observeWorkspaceCodeCatalog(onData, onError) {
  return onSnapshot(
    doc(db, 'workspaceConfig', 'codes'),
    (snap) => {
      if (!snap.exists()) {
        onData(normalizeCodeCatalog(null));
        return;
      }
      onData(normalizeCodeCatalog(snap.data() || {}));
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function updateWorkspaceCodeCatalog(catalog, adminProjects) {
  const { uid, email } = requireUser();
  const eligible = (adminProjects || []).filter(
    (p) => !p.deleted && isProjectAdmin(p, email, uid) && adminTierForEmail(p, email) !== 'CORPORATE'
  );
  if (eligible.length === 0) {
    throw new Error('Necesitas al menos un proyecto administrado por Platinum o Gold para guardar códigos globales.');
  }
  const sourceProj = eligible[0];
  const clean = normalizeCodeCatalog(catalog);
  const activityCodesPayload = {};
  for (const [k, v] of Object.entries(clean.activityCodes || {})) {
    const meta = WORK_TYPES[k];
    if (!meta || !meta.fixedCode) continue;
    const finalLabel = String(v?.label || '').trim() || meta.excelLabel || meta.label;
    const finalCode = String(v?.code || '').trim();
    activityCodesPayload[k] = {
      code: finalCode.slice(0, 30),
      label: finalLabel.slice(0, 60),
    };
  }
  const customActivitiesPayload = (clean.customActivities || [])
    .filter((item) => String(item.code || '').trim() && String(item.label || '').trim())
    .slice(0, 30)
    .map((item, idx) => ({
      id: String(item.id || `act_${idx + 1}`).trim().slice(0, 64),
      code: String(item.code || '').trim().slice(0, 30),
      label: String(item.label || '').trim().slice(0, 60),
    }));

  const ref = doc(db, 'workspaceConfig', 'codes');
  const snap = await getDocCacheFirst(ref);
  if (snap?.exists?.() !== true) {
    await commitWriteQueued(
      setDoc(ref, {
        ownerId: uid,
        sourceProjectId: sourceProj.id,
        activityCodes: activityCodesPayload,
        customActivities: customActivitiesPayload,
        updatedByEmail: email,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  } else {
    await commitWriteQueued(
      updateDoc(ref, {
        sourceProjectId: sourceProj.id,
        activityCodes: activityCodesPayload,
        customActivities: customActivitiesPayload,
        updatedByEmail: email,
        updatedAt: serverTimestamp(),
      })
    );
  }
}

export function observeWorkspaceAttendanceSettings(onData, onError) {
  return onSnapshot(
    doc(db, 'workspaceConfig', 'attendanceSettings'),
    (snap) => {
      if (!snap.exists()) {
        onData(null);
        return;
      }
      onData(normalizeAttendanceMarkingSettings(snap.data() || {}));
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function updateWorkspaceAttendanceSettings(settings, adminProjects) {
  const { uid, email } = requireUser();
  const active = (adminProjects || []).filter((p) => !p.deleted);
  let eligible = active.filter(
    (p) => isProjectAdmin(p, email, uid) && adminTierForEmail(p, email) !== 'CORPORATE'
  );
  if (eligible.length === 0 && active.length > 0) {
    try {
      const adminsSnap = await getDocCacheFirst(doc(db, 'workspaceConfig', 'admins'));
      const approvers = Array.isArray(adminsSnap?.data?.()?.approverEmails)
        ? adminsSnap.data().approverEmails.map((em) => normalizeEmail(em))
        : [];
      if (approvers.includes(email)) {
        eligible = active;
      }
    } catch {
      // ignore fallback check
    }
  }
  if (eligible.length === 0) {
    throw new Error('Necesitas al menos un proyecto administrado por Platinum o Gold para guardar ajustes de marcado.');
  }
  const sourceProj = eligible[0];
  const clean = normalizeAttendanceMarkingSettings(settings);
  const ref = doc(db, 'workspaceConfig', 'attendanceSettings');
  let snap = null;
  if (isDeviceOnline()) {
    try {
      snap = await Promise.race([
        getDoc(ref),
        new Promise((resolve) => setTimeout(() => resolve(null), 5000)),
      ]);
    } catch {
      snap = null;
    }
  }
  if (!snap) {
    snap = await getDocCacheFirst(ref);
  }
  const baseFields = {
    sourceProjectId: sourceProj.id,
    showViaje: clean.showViaje,
    showCongreso: clean.showCongreso,
    showCurso: clean.showCurso,
    showOficina: clean.showOficina,
    userSettings: clean.userSettings || {},
    updatedByEmail: email,
    updatedAt: serverTimestamp(),
  };
  if (snap?.exists?.() !== true) {
    try {
      await commitWriteQueued(
        setDoc(ref, {
          ownerId: uid,
          ...baseFields,
          createdAt: serverTimestamp(),
        })
      );
    } catch (err) {
      if (isDeviceOnline()) {
        const retrySnap = await getDoc(ref).catch(() => null);
        if (retrySnap?.exists?.()) {
          await commitWriteQueued(updateDoc(ref, baseFields));
          return;
        }
      }
      throw err;
    }
  } else {
    await commitWriteQueued(updateDoc(ref, baseFields));
  }
}

export function observeWorkspaceAppRelease(onData, onError) {
  return onSnapshot(
    doc(db, 'workspaceConfig', 'appRelease'),
    (snap) => {
      if (!snap.exists()) {
        onData(null);
        return;
      }
      onData(normalizeAppRelease(snap.data() || {}));
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function publishWorkspaceAppRelease(
  {
    latestVersionCode,
    latestVersionName,
    apkDownloadUrl,
    releaseNotes = '',
    mandatory = false,
  },
  adminProjects
) {
  const { uid, email } = requireUser();
  const sourceProj = (adminProjects || []).find(
    (p) =>
      !p.deleted &&
      (p.ownerId === uid ||
        normalizeEmail(p.ownerEmail) === email ||
        adminTierForEmail(p, email) === ADMIN_TIERS.PLATINUM)
  );
  if (!sourceProj) {
    throw new Error('Solo un Administrativo Platinum con proyecto activo puede publicar actualizaciones APK.');
  }

  const cleanCode = Number(latestVersionCode);
  if (!Number.isInteger(cleanCode) || cleanCode < 1 || cleanCode > 1000000) {
    throw new Error('El código de versión debe ser un entero entre 1 y 1.000.000.');
  }
  const cleanName = String(latestVersionName || '').trim().slice(0, 40);
  if (!cleanName) {
    throw new Error('Ingresa el nombre de versión (ej. 1.1).');
  }
  const cleanUrl = String(apkDownloadUrl || '').trim().slice(0, 500);
  if (cleanUrl.length < 10 || !/^https:\/\/[^\s]+$/.test(cleanUrl)) {
    throw new Error('Ingresa una URL HTTPS válida sin espacios para descargar el APK.');
  }
  const cleanNotes = String(releaseNotes || '').trim().slice(0, 400);
  const nowMillis = Date.now();
  const ref = doc(db, 'workspaceConfig', 'appRelease');
  const snap = await getDocCacheFirst(ref);
  if (snap?.exists?.() !== true) {
    await commitWriteQueued(
      setDoc(ref, {
        ownerId: uid,
        sourceProjectId: sourceProj.id,
        latestVersionCode: cleanCode,
        latestVersionName: cleanName,
        apkDownloadUrl: cleanUrl,
        releaseNotes: cleanNotes,
        mandatory: !!mandatory,
        notificationsEnabled: true,
        publishedAtMillis: nowMillis,
        publishedByEmail: email.slice(0, 120),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  } else {
    await commitWriteQueued(
      updateDoc(ref, {
        sourceProjectId: sourceProj.id,
        latestVersionCode: cleanCode,
        latestVersionName: cleanName,
        apkDownloadUrl: cleanUrl,
        releaseNotes: cleanNotes,
        mandatory: !!mandatory,
        notificationsEnabled: true,
        publishedAtMillis: nowMillis,
        publishedByEmail: email.slice(0, 120),
        updatedAt: serverTimestamp(),
      })
    );
  }
}

export async function setWorkspaceAppReleaseNotificationsEnabled(enabled, adminProjects) {
  const { uid, email } = requireUser();
  const sourceProj = (adminProjects || []).find(
    (p) =>
      !p.deleted &&
      (p.ownerId === uid ||
        normalizeEmail(p.ownerEmail) === email ||
        adminTierForEmail(p, email) === ADMIN_TIERS.PLATINUM)
  );
  if (!sourceProj) {
    throw new Error('Solo un Administrativo Platinum con proyecto activo puede gestionar notificaciones de actualización.');
  }
  const ref = doc(db, 'workspaceConfig', 'appRelease');
  const snap = await getDocCacheFirst(ref);
  if (snap?.exists?.() !== true) {
    throw new Error('Aún no hay ninguna actualización APK publicada.');
  }
  await commitWriteQueued(
    updateDoc(ref, {
      sourceProjectId: sourceProj.id,
      notificationsEnabled: !!enabled,
      updatedAt: serverTimestamp(),
    })
  );
}

export function observeWorkspaceAdmins(onData, onError) {
  return onSnapshot(
    doc(db, 'workspaceConfig', 'admins'),
    (snap) => {
      if (!snap.exists()) {
        onData({
          approverEmails: [],
          platinumEmails: [],
          bodegueroEmails: [],
          disabledAttendanceApproverEmails: [],
        });
        return;
      }
      const d = snap.data() || {};
      const approverEmails = (Array.isArray(d.approverEmails) ? d.approverEmails : [])
        .map(normalizeEmail)
        .filter(Boolean);
      const platinumEmails = (Array.isArray(d.platinumEmails) ? d.platinumEmails : [])
        .map(normalizeEmail)
        .filter(Boolean);
      const bodegueroEmails = (Array.isArray(d.bodegueroEmails) ? d.bodegueroEmails : [])
        .map(normalizeEmail)
        .filter(Boolean);
      const disabledAttendanceApproverEmails = (
        Array.isArray(d.disabledAttendanceApproverEmails) ? d.disabledAttendanceApproverEmails : []
      )
        .map(normalizeEmail)
        .filter(Boolean);
      onData({
        approverEmails,
        platinumEmails,
        bodegueroEmails,
        disabledAttendanceApproverEmails,
      });
    },
    (err) => {
      onError?.(err);
    }
  );
}

export function observeStandaloneAttendance(
  emailLower,
  includeAdminManaged,
  onData,
  onError,
  includeWorkspaceUnfiltered = false
) {
  const clean = normalizeEmail(emailLower);
  if (!clean) {
    onData([]);
    return () => {};
  }
  const ownMap = new Map();
  const adminMap = new Map();
  const allMap = new Map();
  let ownSettled = false;
  let adminSettled = !includeAdminManaged;
  let allSettled = !includeWorkspaceUnfiltered;
  const emit = () => {
    if (!ownSettled || !adminSettled || !allSettled) return;
    const merged = new Map([...allMap, ...adminMap, ...ownMap]);
    onData([...merged.values()]);
  };
  const unsubOwn = onSnapshot(
    query(collection(db, 'standaloneAttendance'), where('userEmail', '==', clean)),
    { includeMetadataChanges: true },
    (snap) => {
      ownMap.clear();
      snap.docs.forEach((d) =>
        ownMap.set(d.id, { id: d.id, ...d.data(), _hasPendingWrites: !!d.metadata?.hasPendingWrites })
      );
      ownSettled = true;
      emit();
    },
    (err) => {
      ownSettled = true;
      emit();
      onError?.(err);
    }
  );
  let unsubAdmin = () => {};
  if (includeAdminManaged) {
    unsubAdmin = onSnapshot(
      query(collection(db, 'standaloneAttendance'), where('adminEmails', 'array-contains', clean)),
      { includeMetadataChanges: true },
      (snap) => {
        adminMap.clear();
        snap.docs.forEach((d) =>
          adminMap.set(d.id, { id: d.id, ...d.data(), _hasPendingWrites: !!d.metadata?.hasPendingWrites })
        );
        adminSettled = true;
        emit();
      },
      (err) => {
        adminSettled = true;
        emit();
        onError?.(err);
      }
    );
  }
  let unsubAll = () => {};
  if (includeWorkspaceUnfiltered) {
    unsubAll = onSnapshot(
      collection(db, 'standaloneAttendance'),
      { includeMetadataChanges: true },
      (snap) => {
        allMap.clear();
        snap.docs.forEach((d) =>
          allMap.set(d.id, { id: d.id, ...d.data(), _hasPendingWrites: !!d.metadata?.hasPendingWrites })
        );
        allSettled = true;
        emit();
      },
      (err) => {
        allSettled = true;
        emit();
        onError?.(err);
      }
    );
  }
  return () => {
    unsubOwn();
    unsubAdmin();
    unsubAll();
  };
}

export function observeStandaloneApprovalRequests(
  emailLower,
  includeAdminManaged,
  onData,
  onError,
  includeWorkspaceUnfiltered = false
) {
  const clean = normalizeEmail(emailLower);
  if (!clean) {
    onData([]);
    return () => {};
  }
  const ownMap = new Map();
  const targetMap = new Map();
  const adminMap = new Map();
  const allMap = new Map();
  let ownSettled = false;
  let targetSettled = false;
  let adminSettled = !includeAdminManaged;
  let allSettled = !includeWorkspaceUnfiltered;
  const emit = () => {
    if (!ownSettled || !targetSettled || !adminSettled || !allSettled) return;
    const merged = new Map([...allMap, ...adminMap, ...targetMap, ...ownMap]);
    onData([...merged.values()]);
  };
  const unsubOwn = onSnapshot(
    query(collection(db, 'standaloneApprovals'), where('requesterEmail', '==', clean)),
    { includeMetadataChanges: true },
    (snap) => {
      ownMap.clear();
      snap.docs.forEach((d) =>
        ownMap.set(d.id, { id: d.id, ...d.data(), _hasPendingWrites: !!d.metadata?.hasPendingWrites })
      );
      ownSettled = true;
      emit();
    },
    (err) => {
      ownSettled = true;
      emit();
      onError?.(err);
    }
  );
  const unsubTarget = onSnapshot(
    query(collection(db, 'standaloneApprovals'), where('targetUserEmail', '==', clean)),
    { includeMetadataChanges: true },
    (snap) => {
      targetMap.clear();
      snap.docs.forEach((d) =>
        targetMap.set(d.id, { id: d.id, ...d.data(), _hasPendingWrites: !!d.metadata?.hasPendingWrites })
      );
      targetSettled = true;
      emit();
    },
    (err) => {
      targetSettled = true;
      emit();
      onError?.(err);
    }
  );
  let unsubAdmin = () => {};
  if (includeAdminManaged) {
    unsubAdmin = onSnapshot(
      query(collection(db, 'standaloneApprovals'), where('adminEmails', 'array-contains', clean)),
      { includeMetadataChanges: true },
      (snap) => {
        adminMap.clear();
        snap.docs.forEach((d) =>
          adminMap.set(d.id, { id: d.id, ...d.data(), _hasPendingWrites: !!d.metadata?.hasPendingWrites })
        );
        adminSettled = true;
        emit();
      },
      (err) => {
        adminSettled = true;
        emit();
        onError?.(err);
      }
    );
  }
  let unsubAll = () => {};
  if (includeWorkspaceUnfiltered) {
    unsubAll = onSnapshot(
      collection(db, 'standaloneApprovals'),
      { includeMetadataChanges: true },
      (snap) => {
        allMap.clear();
        snap.docs.forEach((d) =>
          allMap.set(d.id, { id: d.id, ...d.data(), _hasPendingWrites: !!d.metadata?.hasPendingWrites })
        );
        allSettled = true;
        emit();
      },
      (err) => {
        allSettled = true;
        emit();
        onError?.(err);
      }
    );
  }
  return () => {
    unsubOwn();
    unsubTarget();
    unsubAdmin();
    unsubAll();
  };
}

export async function createProject({
  name,
  siteName,
  code,
  projectType,
  displaced = false,
  startDate = '',
  endDate = '',
}) {
  const { uid, email, displayName, photoURL } = requireUser();
  const cleanName = String(name || '').trim().slice(0, 80);
  const cleanCode = String(code || '').trim().slice(0, 30);
  const cleanSite = String(siteName || '').trim().slice(0, 80);
  if (!cleanName) throw new Error('El nombre del proyecto es obligatorio.');
  if (!cleanCode) throw new Error('El código del proyecto es obligatorio.');

  const ref = doc(collection(db, 'projects'));
  await commitWriteQueued(
    setDoc(ref, {
      ownerId: uid,
      ownerEmail: email,
      name: cleanName,
      siteName: cleanSite,
      code: cleanCode,
      projectType: projectType || 'POLIPASTO',
      displaced: !!displaced,
      startDate: sanitizeIsoDateKey(startDate),
      endDate: sanitizeIsoDateKey(endDate),
      totalTasks: 0,
      completedTasks: 0,
      partialTasks: 0,
      totalSteps: 0,
      completedSteps: 0,
      progressPercent: 0,
      memberEmails: [email],
      editorEmails: [email],
      bodegueroEmails: [],
      supervisorEmails: [],
      adminEmails: [email],
      adminTiers: { [email]: 'PLATINUM' },
      attendanceExemptEmails: [],
      memberProfiles: [
        {
          email,
          displayName: String(displayName || email.split('@')[0]).slice(0, 100),
          photoUrl: String(photoURL || '').slice(0, 500),
          role: 'OWNER',
        },
      ],
      crewRoster: [
        {
          email,
          displayName: String(displayName || email.split('@')[0]).slice(0, 100),
        },
      ],
      deleted: false,
      deletedAtMillis: 0,
      deletedByEmail: '',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
  return ref.id;
}

export async function updateProjectDetails(
  projectId,
  { name, siteName, code, displaced = null, startDate = null, endDate = null }
) {
  requireUser();
  const cleanName = String(name || '').trim().slice(0, 80);
  const cleanCode = String(code || '').trim().slice(0, 30);
  if (!cleanName) throw new Error('El nombre del proyecto es obligatorio.');
  if (!cleanCode) throw new Error('El código del proyecto es obligatorio.');
  const updates = {
    name: cleanName,
    siteName: String(siteName || '').trim().slice(0, 80),
    code: cleanCode,
    updatedAt: serverTimestamp(),
  };
  if (displaced !== null && displaced !== undefined) {
    updates.displaced = !!displaced;
  }
  if (startDate !== null && startDate !== undefined) {
    updates.startDate = sanitizeIsoDateKey(startDate);
  }
  if (endDate !== null && endDate !== undefined) {
    updates.endDate = sanitizeIsoDateKey(endDate);
  }
  await commitWriteQueued(updateDoc(doc(db, 'projects', projectId), updates));
}

export async function moveProjectToTrash(projectId) {
  const { email } = requireUser();
  await commitWriteQueued(
    updateDoc(doc(db, 'projects', projectId), {
      deleted: true,
      deletedAtMillis: Date.now(),
      deletedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function restoreProjectFromTrash(projectId) {
  requireUser();
  await commitWriteQueued(
    updateDoc(doc(db, 'projects', projectId), {
      deleted: false,
      deletedAtMillis: 0,
      deletedByEmail: '',
      updatedAt: serverTimestamp(),
    })
  );
}

async function commitTeamChange(project, {
  memberEmails,
  editorEmails,
  bodegueroEmails,
  supervisorEmails,
  adminEmails,
  adminTiers,
  memberProfiles,
  attendanceExemptEmails = null,
  crewRoster = null,
  changedMemberEmail = null,
  changedMemberRole = null,
  changedMemberAdminTier = null,
  skipWorkerProfileSync = false,
}) {
  const projRef = doc(db, 'projects', project.id);
  const projUpdate = {
    memberEmails,
    editorEmails,
    bodegueroEmails,
    supervisorEmails,
    adminEmails,
    adminTiers,
    memberProfiles,
    updatedAt: serverTimestamp(),
  };
  if (Array.isArray(attendanceExemptEmails)) {
    projUpdate.attendanceExemptEmails = attendanceExemptEmails
      .map(normalizeEmail)
      .filter(Boolean)
      .filter((e, i, arr) => arr.indexOf(e) === i)
      .slice(0, 100);
  }
  if (Array.isArray(crewRoster)) {
    projUpdate.crewRoster = crewRoster.slice(0, 100);
  }

  const teamSync = {
    memberEmails,
    editorEmails,
    bodegueroEmails,
    supervisorEmails,
    adminEmails,
    updatedAt: serverTimestamp(),
  };

  const { uid, email } = requireUser();
  const childRefs = [];
  let taskDocs = [];
  for (const sub of ['tasks', 'attendance', 'crews', 'approvalRequests', 'consumableLists', 'projectInventory']) {
    try {
      const snap = await getDocsCacheFirst(
        query(collection(db, 'projects', project.id, sub), where('memberEmails', 'array-contains', email))
      );
      if (sub === 'tasks') taskDocs = snap.docs;
      snap.docs.forEach((d) => childRefs.push(d.ref));
    } catch {}
  }
  for (const tDoc of taskDocs) {
    try {
      const vnSnap = await getDocsCacheFirst(
        collection(db, 'projects', project.id, 'tasks', tDoc.id, 'voiceNotes')
      );
      vnSnap.docs.forEach((vnDoc) => childRefs.push(vnDoc.ref));
    } catch {}
  }
  try {
    const reqSnap = await getDocsCacheFirst(
      query(collection(db, 'inventoryRequests'), where('memberEmails', 'array-contains', email))
    );
    reqSnap.docs
      .filter((d) => d.data()?.projectId === project.id)
      .forEach((d) => childRefs.push(d.ref));
  } catch {}
  if (childRefs.length === 0) {
    const batch = writeBatch(db);
    batch.update(projRef, projUpdate);
    await commitWriteQueued(batch.commit());
  } else {
    for (let i = 0; i < childRefs.length; i += 350) {
      const batch = writeBatch(db);
      if (i === 0) batch.update(projRef, projUpdate);
      childRefs.slice(i, i + 350).forEach((ref) => batch.update(ref, teamSync));
      await commitWriteQueued(batch.commit());
    }
  }

  if (!skipWorkerProfileSync) {
    try {
      const myProjsSnap = await getDocs(
        query(collection(db, 'projects'), where('memberEmails', 'array-contains', email))
      );
      const allActiveProjs = myProjsSnap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .filter((p) => !p.deleted)
        .map((p) => (p.id === project.id ? { ...p, memberEmails, adminEmails, adminTiers } : p));
      const actorAdminProjects = allActiveProjs.filter((p) => p.id === project.id || isProjectAdmin(p, email, uid));
      const platinumAdmins = collectWorkspacePlatinumAdmins(allActiveProjs);
      const allAdminEmailsAcrossWorkspace = [
        ...new Set([
          email,
          ...platinumAdmins,
          ...adminEmails.map(normalizeEmail),
          ...actorAdminProjects.filter((p) => p.id !== project.id).flatMap((p) => resolvedAdminEmails(p)),
        ].filter(Boolean)),
      ].slice(0, 100);
      const validAdminProjIds = new Set([...actorAdminProjects.map((p) => p.id), project.id]);

      const managedSnap = await getDocs(
        query(collection(db, 'workerProfiles'), where('adminEmails', 'array-contains', email))
      );
      for (const wpDoc of managedSnap.docs) {
        const wpData = wpDoc.data() || {};
        const wpEmail = normalizeEmail(wpData.email);
        const nextSource = validAdminProjIds.has(wpData.sourceProjectId) ? wpData.sourceProjectId : project.id;
        const nextViewers = computeViewerEmailsForProfile(
          wpEmail,
          allActiveProjs,
          allAdminEmailsAcrossWorkspace,
          wpData.viewerEmails || []
        );
        const wpUpdates = {
          sourceProjectId: nextSource,
          adminEmails: allAdminEmailsAcrossWorkspace,
          viewerEmails: nextViewers,
          updatedAt: serverTimestamp(),
        };
        if (changedMemberEmail && changedMemberRole && wpEmail === normalizeEmail(changedMemberEmail)) {
          const safeRole = changedMemberRole === 'OWNER' ? 'ADMIN' : changedMemberRole;
          wpUpdates.role = safeRole;
          if (safeRole === 'ADMIN' && changedMemberAdminTier) {
            wpUpdates.adminTier = changedMemberAdminTier;
          }
        }
        try {
          await updateDoc(wpDoc.ref, wpUpdates);
        } catch {}
      }
    } catch {}
  }
}

export async function inviteCollaborator(project, targetEmail, role = 'EDITOR', adminTier = 'NORMAL') {
  requireUser();
  const clean = normalizeEmail(targetEmail);
  if (!clean || !clean.includes('@')) throw new Error('Ingresa un correo de Google válido.');
  if (clean === normalizeEmail(project.ownerEmail)) throw new Error('El creador ya pertenece al proyecto.');

  const members = [...new Set([...(project.memberEmails || []), clean])].slice(0, 100);
  let editors = (project.editorEmails || []).filter((e) => normalizeEmail(e) !== clean);
  let bodegueros = (project.bodegueroEmails || []).filter((e) => normalizeEmail(e) !== clean);
  let supervisors = (project.supervisorEmails || []).filter((e) => normalizeEmail(e) !== clean);
  const baseAdmins = resolvedAdminEmails(project);
  let admins = baseAdmins.filter((e) => normalizeEmail(e) !== clean);
  const tiers = { ...(project.adminTiers || {}) };
  const ownerClean = normalizeEmail(project.ownerEmail);
  if (ownerClean && !tiers[ownerClean]) tiers[ownerClean] = 'PLATINUM';

  const normalizedTier = ADMIN_TIERS[adminTier] ? adminTier : 'NORMAL';
  if (role === 'ADMIN') {
    admins.push(clean);
    editors.push(clean);
    tiers[clean] = normalizedTier;
  } else if (role === 'SUPERVISOR') {
    supervisors.push(clean);
    editors.push(clean);
    delete tiers[clean];
  } else if (role === 'BODEGUERO') {
    bodegueros.push(clean);
    editors.push(clean);
    delete tiers[clean];
  } else if (role === 'EDITOR') {
    editors.push(clean);
    delete tiers[clean];
  } else {
    delete tiers[clean];
  }

  let workerMatch = null;
  try {
    const wpSnap = await getDocs(query(collection(db, 'workerProfiles'), where('email', '==', clean)));
    workerMatch = wpSnap.docs[0]?.data() || null;
  } catch {}

  const existingProfile = (project.memberProfiles || []).find((m) => normalizeEmail(m.email) === clean);
  const existingRoster = (project.crewRoster || []).find((m) => normalizeEmail(m.email) === clean);
  const resolvedName = String(
    workerMatch?.displayName ||
      existingProfile?.displayName ||
      existingRoster?.displayName ||
      clean.split('@')[0]
  ).trim().slice(0, 100);
  const rawWpPhoto = String(workerMatch?.photoUrl || '');
  const safeWpPhoto = rawWpPhoto.startsWith('https://') && rawWpPhoto.length <= 500 ? rawWpPhoto : '';
  const resolvedPhoto = safeWpPhoto || String(existingProfile?.photoUrl || '').slice(0, 500);

  const profiles = (project.memberProfiles || []).filter((m) => normalizeEmail(m.email) !== clean);
  profiles.push({
    email: clean,
    displayName: resolvedName || clean.split('@')[0],
    photoUrl: resolvedPhoto,
    role,
  });

  const updatedRoster = [
    ...(project.crewRoster || []).filter((m) => normalizeEmail(m.email) !== clean),
    { email: clean, displayName: resolvedName || clean.split('@')[0] },
  ].slice(0, 60);

  await commitTeamChange(project, {
    memberEmails: members,
    editorEmails: [...new Set(editors)],
    bodegueroEmails: [...new Set(bodegueros)],
    supervisorEmails: [...new Set(supervisors)],
    adminEmails: [...new Set(admins)],
    adminTiers: tiers,
    memberProfiles: profiles,
    crewRoster: updatedRoster,
    changedMemberEmail: clean,
    changedMemberRole: role,
    changedMemberAdminTier: role === 'ADMIN' ? normalizedTier : null,
  });
}

export async function setCollaboratorRole(project, targetEmail, role, adminTier = 'NORMAL') {
  return inviteCollaborator(project, targetEmail, role, adminTier);
}

export async function removeCollaborator(project, targetEmail) {
  requireUser();
  const clean = normalizeEmail(targetEmail);
  if (clean === normalizeEmail(project.ownerEmail)) throw new Error('No se puede quitar al creador.');
  const members = (project.memberEmails || []).filter((e) => normalizeEmail(e) !== clean);
  const editors = (project.editorEmails || []).filter((e) => normalizeEmail(e) !== clean);
  const bodegueros = (project.bodegueroEmails || []).filter((e) => normalizeEmail(e) !== clean);
  const supervisors = (project.supervisorEmails || []).filter((e) => normalizeEmail(e) !== clean);
  const admins = resolvedAdminEmails(project).filter((e) => normalizeEmail(e) !== clean);
  const tiers = { ...(project.adminTiers || {}) };
  delete tiers[clean];
  const exemptEmails = (project.attendanceExemptEmails || []).map(normalizeEmail).filter((e) => e && e !== clean);
  const profiles = (project.memberProfiles || []).filter((m) => normalizeEmail(m.email) !== clean);
  const roster = (project.crewRoster || []).filter((m) => normalizeEmail(m.email) !== clean);

  await commitTeamChange(project, {
    memberEmails: members,
    editorEmails: editors,
    bodegueroEmails: bodegueros,
    supervisorEmails: supervisors,
    adminEmails: admins,
    adminTiers: tiers,
    memberProfiles: profiles,
    attendanceExemptEmails: exemptEmails,
    crewRoster: roster,
  });
}

export async function setCollaboratorAttendanceExempt(project, targetEmail, exempt) {
  const { email, uid } = requireUser();
  if (!isProjectAdmin(project, email, uid)) {
    throw new Error('Solo un Administrativo puede configurar exenciones de asistencia.');
  }
  const clean = normalizeEmail(targetEmail);
  if (!clean || !clean.includes('@')) throw new Error('Correo inválido.');
  const isMember =
    clean === normalizeEmail(project.ownerEmail) ||
    (project.memberEmails || []).some((e) => normalizeEmail(e) === clean);
  if (!isMember) throw new Error('El usuario no pertenece a este proyecto.');

  const base = (project.attendanceExemptEmails || [])
    .map(normalizeEmail)
    .filter((e) => e && e !== clean)
    .filter((e, i, arr) => arr.indexOf(e) === i);
  const updated = exempt ? [...base, clean].slice(0, 100) : base.slice(0, 100);

  await commitWriteQueued(
    updateDoc(doc(db, 'projects', project.id), {
      attendanceExemptEmails: updated,
      updatedAt: serverTimestamp(),
    })
  );
  return updated;
}

export async function updateProjectReportDefaults(projectId, { managerName = '', recipientEmail = '', ccEmails = '' }) {
  requireUser();
  if (!projectId) return;
  await commitWriteQueued(
    updateDoc(doc(db, 'projects', projectId), {
      reportManagerName: String(managerName || '').trim().slice(0, 80),
      reportRecipientEmail: String(recipientEmail || '').trim().slice(0, 300),
      reportCcEmails: String(ccEmails || '').trim().slice(0, 500),
      updatedAt: serverTimestamp(),
    })
  );
}

export async function syncCurrentUserProfileInProjects(projects) {
  if (!isDeviceOnline()) return;
  const user = auth.currentUser;
  if (!user || !user.uid) return;
  const emailLower = normalizeEmail(user.email);
  if (!emailLower) return;
  const displayName = String(user.displayName || '').trim().slice(0, 100);
  const photoUrl = String(user.photoURL || '').trim().slice(0, 500);
  const prefix = emailLower.split('@')[0];

  for (const project of projects || []) {
    if (!project || project.deleted) continue;
    const existing = (project.memberProfiles || []).find((m) => normalizeEmail(m.email) === emailLower);
    let expectedRole = 'VIEWER';
    if (project.ownerId === user.uid || normalizeEmail(project.ownerEmail) === emailLower) expectedRole = 'OWNER';
    else if (resolvedAdminEmails(project).includes(emailLower)) expectedRole = 'ADMIN';
    else if (isProjectSupervisor(project, emailLower)) expectedRole = 'SUPERVISOR';
    else if ((project.bodegueroEmails || []).some((e) => normalizeEmail(e) === emailLower)) expectedRole = 'BODEGUERO';
    else if ((project.editorEmails || []).some((e) => normalizeEmail(e) === emailLower)) expectedRole = 'EDITOR';

    const effectiveName = displayName || existing?.displayName || '';
    const effectivePhoto = photoUrl || existing?.photoUrl || '';
    const existingRoster = (project.crewRoster || []).find((c) => normalizeEmail(c.email) === emailLower);
    const rosterNeedsUpdate =
      !!effectiveName &&
      (!existingRoster ||
        !String(existingRoster.displayName || '').trim() ||
        normalizeEmail(existingRoster.displayName) === normalizeEmail(prefix));
    const profileNeedsUpdate =
      !existing ||
      (!!displayName && existing.displayName !== displayName) ||
      (!!photoUrl && existing.photoUrl !== photoUrl) ||
      existing.role !== expectedRole;

    if (profileNeedsUpdate || rosterNeedsUpdate) {
      const updatedProfiles = [
        ...(project.memberProfiles || []).filter((m) => normalizeEmail(m.email) !== emailLower),
        {
          email: emailLower,
          displayName: effectiveName || prefix,
          photoUrl: effectivePhoto,
          role: expectedRole,
        },
      ];
      const updates = {
        memberProfiles: updatedProfiles,
        updatedAt: serverTimestamp(),
      };
      if (rosterNeedsUpdate) {
        updates.crewRoster = [
          ...(project.crewRoster || []).filter((c) => normalizeEmail(c.email) !== emailLower),
          { email: emailLower, displayName: effectiveName },
        ].slice(0, 60);
      }
      try {
        await updateDoc(doc(db, 'projects', project.id), updates);
      } catch {}
    }
  }
}

export async function syncProjectSummaryFromTasks(project) {
  const { email } = requireUser();
  const snap = await getDocsCacheFirst(
    query(collection(db, 'projects', project.id, 'tasks'), where('memberEmails', 'array-contains', email))
  );
  const tasks = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
  const summary = computeProjectSummary(tasks, project.projectType);
  await commitWriteQueued(
    updateDoc(doc(db, 'projects', project.id), {
      ...summary,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function addTasksBatch(project, specs) {
  requireUser();
  const batch = writeBatch(db);
  const baseOrder = Date.now() % 100000;
  specs.forEach((spec, idx) => {
    const taskRef = doc(collection(db, 'projects', project.id, 'tasks'));
    const stages = normalizeStagesForSave(spec.stages || []);
    const payload = {
      ownerId: project.ownerId,
      projectId: project.id,
      memberEmails: project.memberEmails || [project.ownerEmail],
      editorEmails: project.editorEmails || [project.ownerEmail],
      title: String(spec.title || '').trim().slice(0, 100),
      subtitle: String(spec.subtitle || '').trim().slice(0, 100),
      sortOrder: baseOrder + idx,
      progressPercent: 0,
      stages,
      firstPartDate: '',
      secondPartDate: '',
      hoistResult: '',
      observation: '',
      deleted: false,
      deletedAtMillis: 0,
      deletedByEmail: '',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    };
    const preWork = normalizeStageWorkDays(spec.preRepairWorkDays || []);
    const calTaskPct = normalizeOptionalPercent(spec.calibratedProgressPercent);
    if (preWork.length > 0) payload.preRepairWorkDays = preWork;
    if (calTaskPct != null) payload.calibratedProgressPercent = calTaskPct;
    if ((project.bodegueroEmails || []).length > 0) payload.bodegueroEmails = project.bodegueroEmails;
    if ((project.supervisorEmails || []).length > 0) payload.supervisorEmails = project.supervisorEmails;
    if ((project.adminEmails || []).length > 0) payload.adminEmails = project.adminEmails;
    batch.set(taskRef, payload);
  });
  await commitWriteQueued(batch.commit());
  try {
    await syncProjectSummaryFromTasks(project);
  } catch (err) {
    if (!isOfflineFirestoreError(err)) throw err;
  }
}

export async function updateHoistTask(project, task, { firstPartDate, secondPartDate, hoistResult, observation }) {
  requireUser();
  const pct = calculateHoistPercent(firstPartDate, secondPartDate, hoistResult);
  await commitWriteQueued(
    updateDoc(doc(db, 'projects', project.id, 'tasks', task.id), {
      firstPartDate: String(firstPartDate || '').trim().slice(0, 32),
      secondPartDate: String(secondPartDate || '').trim().slice(0, 32),
      hoistResult: String(hoistResult || ''),
      observation: String(observation || '').trim().slice(0, 150),
      progressPercent: pct,
      updatedAt: serverTimestamp(),
    })
  );
  try {
    await syncProjectSummaryFromTasks(project);
  } catch (err) {
    if (!isOfflineFirestoreError(err)) throw err;
  }
}

export async function updateTaskStages(project, task, stages, observation, options = {}) {
  requireUser();
  const cleanStages = normalizeStagesForSave(stages);
  const done = cleanStages.filter((s) => s.completed).length;
  const pct = cleanStages.length === 0 ? 0 : Math.round((done * 100) / cleanStages.length);
  const {
    preRepairWorkDays,
    calibratedProgressPercent,
    updateCalibrationAndPreWork = false,
  } = options || {};
  const effectivePreRepair = updateCalibrationAndPreWork
    ? normalizeStageWorkDays(preRepairWorkDays ?? task?.preRepairWorkDays ?? [])
    : normalizeStageWorkDays(task?.preRepairWorkDays ?? []);
  if ((project?.projectType || 'REPARACION') === 'REPARACION') {
    const monotonicError = validateMonotonicRepairTaskPercents(effectivePreRepair, cleanStages);
    if (monotonicError) {
      throw new Error(monotonicError);
    }
  }
  const payload = {
    stages: cleanStages,
    progressPercent: pct,
    observation: String(observation ?? task.observation ?? '').trim().slice(0, 150),
    updatedAt: serverTimestamp(),
  };
  if (updateCalibrationAndPreWork) {
    payload.preRepairWorkDays = effectivePreRepair;
    const cleanCal = normalizeOptionalPercent(calibratedProgressPercent);
    payload.calibratedProgressPercent = cleanCal != null ? cleanCal : deleteField();
  }
  await commitWriteQueued(
    updateDoc(doc(db, 'projects', project.id, 'tasks', task.id), payload)
  );
  try {
    await syncProjectSummaryFromTasks(project);
  } catch (err) {
    if (!isOfflineFirestoreError(err)) throw err;
  }
}

export async function updateTaskDetails(project, task, { title, subtitle, sortOrder, observation, stages }) {
  requireUser();
  const cleanTitle = String(title || '').trim().slice(0, 100);
  if (!cleanTitle) throw new Error('El nombre de la pala no puede estar vacío');
  const cleanSubtitle = String(subtitle || '').trim().slice(0, 100);
  const parsedSort = Number.parseInt(sortOrder, 10);
  const cleanSortOrder = Number.isFinite(parsedSort)
    ? Math.max(0, Math.min(1000000, parsedSort))
    : Math.max(0, Number(task?.sortOrder || 0));
  const cleanObs = String(observation ?? task?.observation ?? '').trim().slice(0, 150);
  const cleanStages = normalizeStagesForSave(stages || []);
  if (cleanStages.length === 0) throw new Error('La pala debe conservar al menos un procedimiento');
  const done = cleanStages.filter((s) => s.completed).length;
  const pct = Math.round((done * 100) / cleanStages.length);

  await commitWriteQueued(
    updateDoc(doc(db, 'projects', project.id, 'tasks', task.id), {
      title: cleanTitle,
      subtitle: cleanSubtitle,
      sortOrder: cleanSortOrder,
      observation: cleanObs,
      stages: cleanStages,
      progressPercent: pct,
      updatedAt: serverTimestamp(),
    })
  );
  try {
    await syncProjectSummaryFromTasks(project);
  } catch (err) {
    if (!isOfflineFirestoreError(err)) throw err;
  }
}

export async function moveTaskToTrash(project, taskId) {
  const { email } = requireUser();
  await commitWriteQueued(
    updateDoc(doc(db, 'projects', project.id, 'tasks', taskId), {
      deleted: true,
      deletedAtMillis: Date.now(),
      deletedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
  try {
    await syncProjectSummaryFromTasks(project);
  } catch (err) {
    if (!isOfflineFirestoreError(err)) throw err;
  }
}

export async function restoreTaskFromTrash(project, taskId) {
  requireUser();
  await commitWriteQueued(
    updateDoc(doc(db, 'projects', project.id, 'tasks', taskId), {
      deleted: false,
      deletedAtMillis: 0,
      deletedByEmail: '',
      updatedAt: serverTimestamp(),
    })
  );
  try {
    await syncProjectSummaryFromTasks(project);
  } catch (err) {
    if (!isOfflineFirestoreError(err)) throw err;
  }
}

export async function updateProjectOvertimePolicy(projectId, policy) {
  requireUser();
  await commitWriteQueued(
    updateDoc(doc(db, 'projects', projectId), {
      overtimePolicy: policy,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function addCrewMembersToProjectRoster(project, newMembers, knownWorkerProfiles = []) {
  requireUser();
  const enforceFicha = Array.isArray(knownWorkerProfiles) && knownWorkerProfiles.length > 0;
  const current = Array.isArray(project.crewRoster) ? [...project.crewRoster] : [];
  const map = new Map();
  const putMember = (m) => {
    const rawEmail = (normalizeEmail(m.email) || normalizeEmail(m.displayName)).slice(0, 120);
    const rawCode = String(m.userCode || '').trim().slice(0, 30);
    const matchedWp = resolveWorkerProfileForIdentity(knownWorkerProfiles, rawEmail, rawCode);
    if (enforceFicha && !hasValidAttendanceFicha(matchedWp)) return;
    const cleanEmail = (matchedWp ? normalizeEmail(matchedWp.email) : rawEmail).slice(0, 120);
    if (!cleanEmail) return;
    if (!map.has(cleanEmail)) {
      map.set(cleanEmail, {
        email: cleanEmail,
        displayName: String(matchedWp?.displayName || m.displayName || cleanEmail.split('@')[0]).trim().slice(0, 100),
        userCode: String(matchedWp?.userCode || rawCode).trim().slice(0, 30),
      });
    }
  };
  for (const m of current) putMember(m);
  for (const m of newMembers || []) putMember(m);
  await commitWriteQueued(
    updateDoc(doc(db, 'projects', project.id), {
      crewRoster: [...map.values()].slice(0, 100),
      updatedAt: serverTimestamp(),
    })
  );
}

export async function saveAttendanceCrew(project, crewName, members, knownWorkerProfiles = []) {
  const { email } = requireUser();
  const cleanName = String(crewName || '').trim().slice(0, 60);
  if (!cleanName) throw new Error('Ingresa un nombre para el equipo.');
  const enforceFicha = Array.isArray(knownWorkerProfiles) && knownWorkerProfiles.length > 0;
  const cleanMembers = [];
  const seen = new Set();
  for (const m of members || []) {
    const rawEmail = (normalizeEmail(m.email) || normalizeEmail(m.displayName)).slice(0, 120);
    const rawCode = String(m.userCode || '').trim().slice(0, 30);
    const matchedWp = resolveWorkerProfileForIdentity(knownWorkerProfiles, rawEmail, rawCode);
    if (enforceFicha && !hasValidAttendanceFicha(matchedWp)) continue;
    const cleanEmail = (matchedWp ? normalizeEmail(matchedWp.email) : rawEmail).slice(0, 120);
    if (!cleanEmail || seen.has(cleanEmail)) continue;
    seen.add(cleanEmail);
    const cleanCode = String(matchedWp?.userCode || rawCode).trim().slice(0, 30);
    cleanMembers.push({
      email: cleanEmail,
      displayName: String(matchedWp?.displayName || m.displayName || cleanEmail.split('@')[0]).trim().slice(0, 100),
      ...(cleanCode ? { userCode: cleanCode } : {}),
    });
  }
  if (cleanMembers.length === 0) {
    throw new Error(
      enforceFicha
        ? 'Solo puedes guardar integrantes que tengan ficha con correo y código.'
        : 'Selecciona al menos un integrante.'
    );
  }

  const ref = doc(collection(db, 'projects', project.id, 'crews'));
  const payload = {
    ownerId: project.ownerId,
    projectId: project.id,
    name: cleanName,
    memberEmails: project.memberEmails || [project.ownerEmail],
    editorEmails: project.editorEmails || [project.ownerEmail],
    members: cleanMembers.slice(0, 100),
    createdByEmail: email,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
  if ((project.bodegueroEmails || []).length > 0) payload.bodegueroEmails = project.bodegueroEmails;
  if ((project.supervisorEmails || []).length > 0) payload.supervisorEmails = project.supervisorEmails;
  if ((project.adminEmails || []).length > 0) payload.adminEmails = project.adminEmails;
  await commitWriteQueued(setDoc(ref, payload));
  return ref.id;
}

async function writeAttendanceEventsBestEffort({
  project,
  records,
  action,
  source,
  actorEmail,
  actorName,
  actorUid,
  latitude,
  longitude,
  note,
}) {
  if (!records || records.length === 0) return;
  const isStandalone = isStandaloneAttendanceProjectId(project.id);
  const eventsCol = isStandalone
    ? collection(db, 'standaloneAttendanceEvents')
    : collection(db, 'projects', project.id, 'attendanceEvents');
  const validLat = typeof latitude === 'number' && Number.isFinite(latitude) ? latitude : null;
  const validLon = typeof longitude === 'number' && Number.isFinite(longitude) ? longitude : null;
  const effectiveAdmins = (project.adminEmails || []).map(normalizeEmail).filter(Boolean).slice(0, 100);

  for (const rec of records) {
    try {
      const targetEmail = normalizeEmail(rec.userEmail || actorEmail);
      const timeHhMm =
        action === 'ENTRY'
          ? rec.entryTime || ''
          : action === 'EXIT'
          ? rec.exitTime || ''
          : action === 'LUNCH'
          ? rec.lunchTime || ''
          : action === 'CASA'
          ? ''
          : rec.entryTime || rec.exitTime || '';
      const eventMembers = (
        isStandalone
          ? [actorEmail, targetEmail, ...effectiveAdmins]
          : [...(project.memberEmails || []).map(normalizeEmail), actorEmail, targetEmail]
      )
        .filter(Boolean)
        .filter((v, idx, arr) => arr.indexOf(v) === idx)
        .slice(0, 100);
      const payload = {
        ownerId: isStandalone ? actorUid : project.ownerId || actorUid,
        projectId: project.id,
        recordId: String(rec.id || attendanceDocId(targetEmail, rec.dateKey)).slice(0, 160),
        actorEmail: String(actorEmail || '').slice(0, 120),
        actorName: String(actorName || '').slice(0, 100),
        targetUserEmail: targetEmail.slice(0, 120),
        ...(rec.userCode ? { targetUserCode: String(rec.userCode).trim().slice(0, 30) } : {}),
        targetUserName: String(rec.userName || '').slice(0, 100),
        action,
        timeHhMm: normalizeTimeHhMm(timeHhMm),
        ...(rec.lunchTime ? { lunchTime: normalizeTimeHhMm(rec.lunchTime) } : {}),
        dateKey: String(rec.dateKey || ''),
        displayDate: String(rec.displayDate || rec.dateKey || '').slice(0, 20),
        monthKey: String(rec.monthKey || ''),
        workType: String(rec.workType || 'PROYECTO'),
        source,
        holiday: !!rec.holiday,
        manualTime: !!rec.manualTime,
        memberEmails: eventMembers,
        ...(effectiveAdmins.length > 0 ? { adminEmails: effectiveAdmins } : {}),
        createdAtMillis: Date.now(),
      };
      if (validLat != null && validLon != null) {
        payload.latitude = validLat;
        payload.longitude = validLon;
      }
      const cleanNote = String(note || '').trim().slice(0, 200);
      if (cleanNote) payload.note = cleanNote;
      await commitWriteQueued(setDoc(doc(eventsCol), payload));
    } catch {
      // Best-effort immutable audit log must never block main attendance save
    }
  }
}

export async function upsertAttendanceBatch({
  project,
  members,
  dateKey,
  displayDate,
  monthKey,
  entryTime,
  exitTime,
  lunchTime = null,
  workType = 'PROYECTO',
  customActivityId = '',
  codeCatalog = null,
  modality = 'NORMAL',
  latitude = null,
  longitude = null,
  holiday = null,
  manualTime = false,
  note = null,
  existingRecordsForDate = [],
  knownWorkerProfiles = [],
}) {
  const { uid, email: actorEmail } = requireUser();
  const actorName = resolveActorName(actorEmail, project, knownWorkerProfiles);
  const markedAtMillis = Date.now();
  const isStandalone = isStandaloneAttendanceProjectId(project.id);
  const wtKey = String(workType || 'PROYECTO').toUpperCase();
  const cleanCustomId = wtKey === 'CUSTOM' ? String(customActivityId || '').trim().slice(0, 64) : '';
  const resolvedCode =
    wtKey === 'PROYECTO'
      ? String(project.code || '').trim().slice(0, 30)
      : String(codeForWorkType(codeCatalog, wtKey, cleanCustomId) || '').trim().slice(0, 30);
  const resolvedPlace =
    wtKey === 'PROYECTO'
      ? String(project.name || 'Proyecto').slice(0, 80)
      : String(labelForWorkType(codeCatalog, wtKey, cleanCustomId)).slice(0, 80);

  const resolvedModality = isStandalone ? 'NORMAL' : clampModalityForWorkType(wtKey, modality);
  const validLat = typeof latitude === 'number' && Number.isFinite(latitude) ? latitude : null;
  const validLon = typeof longitude === 'number' && Number.isFinite(longitude) ? longitude : null;
  const enforceFicha = Array.isArray(knownWorkerProfiles) && knownWorkerProfiles.length > 0;

  const cleanMembers = (members || [])
    .map((m) => {
      const rawEmail = (normalizeEmail(m.email) || normalizeEmail(m.displayName)).slice(0, 120);
      const rawCode = String(m.userCode || '').trim().slice(0, 30);
      const matchedWp = resolveWorkerProfileForIdentity(knownWorkerProfiles, rawEmail, rawCode);
      if (enforceFicha && !hasValidAttendanceFicha(matchedWp)) return null;
      return {
        email: matchedWp ? normalizeEmail(matchedWp.email) || rawEmail : rawEmail,
        displayName: String(m.displayName || '').trim().slice(0, 100),
        userCode: String(matchedWp?.userCode || rawCode).trim().slice(0, 30),
      };
    })
    .filter((m) => !!m && !!m.email);

  if (cleanMembers.length === 0 && (members || []).length > 0 && enforceFicha) {
    throw new Error('Los integrantes deben tener ficha con correo y código válido.');
  }

  const isApproverAdmin =
    isProjectAdmin(project, actorEmail, uid) && adminTierForEmail(project, actorEmail) !== 'CORPORATE';
  const cleanEntry = wtKey === 'CASA' ? '' : String(entryTime ?? '').trim();
  const cleanExit = wtKey === 'CASA' ? '' : String(exitTime ?? '').trim();
  const cleanLunch = wtKey === 'CASA' ? '' : String(lunchTime ?? '').trim().slice(0, 16);

  const buildMutation = (m, docId, snapData, snapExists, existing) => {
    const targetEmail = m.email;
    const targetCode = m.userCode;
    const resolvedName = resolveProfileDisplayName(targetEmail, m.displayName, knownWorkerProfiles, [project], targetCode);
    const existingData = snapData || (!snapExists ? existing : null) || {};
    const docExists = !!snapExists;
    const existingEntry = String(existingData.entryTime || '').trim();
    const existingExit = String(existingData.exitTime || '').trim();
    const targetUid =
      targetEmail === actorEmail ? uid : (existingData.userId || existing?.userId || attendanceMemberKeyId(targetEmail));
    const effectiveMembers = project.memberEmails?.length ? project.memberEmails : [targetEmail];
    const effectiveEditors = project.editorEmails?.length ? project.editorEmails : [targetEmail];

    const isOfficialBodOverride =
      !isStandalone && wtKey === 'PROYECTO' && isOfficialBodegueroMember(project, targetEmail, knownWorkerProfiles);
    const memberWtKey = isOfficialBodOverride ? 'BODEGA' : wtKey;
    const memberCustomId = isOfficialBodOverride ? '' : cleanCustomId;
    const memberCode = isOfficialBodOverride
      ? String(codeForWorkType(codeCatalog, 'BODEGA', '') || '').trim().slice(0, 30)
      : resolvedCode;
    const memberPlace = isOfficialBodOverride
      ? String(labelForWorkType(codeCatalog, 'BODEGA', '')).slice(0, 80)
      : resolvedPlace;
    const memberModality = isOfficialBodOverride ? 'NORMAL' : resolvedModality;

    if (!docExists) {
      const payload = {
        ownerId: project.ownerId || uid,
        userId: targetUid,
        userEmail: targetEmail,
        ...(targetCode ? { userCode: targetCode } : {}),
        userName: resolvedName,
        markedByEmail: actorEmail,
        markedByName: actorName,
        markedAtMillis,
        projectId: project.id,
        projectCode: memberCode,
        projectName: memberPlace,
        workType: memberWtKey,
        customActivityId: memberCustomId,
        modality: memberModality,
        memberEmails: effectiveMembers,
        editorEmails: effectiveEditors,
        dateKey,
        displayDate: String(displayDate || '').slice(0, 20),
        monthKey,
        entryTime: cleanEntry,
        lunchTime: cleanLunch,
        exitTime: cleanExit,
        holiday: memberWtKey === 'CASA' ? false : !!holiday,
        manualTime: memberWtKey === 'CASA' ? false : !!manualTime,
        note: String(note || '').trim().slice(0, 150),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      };
      if ((project.bodegueroEmails || []).length > 0) payload.bodegueroEmails = project.bodegueroEmails;
      if ((project.supervisorEmails || []).length > 0) payload.supervisorEmails = project.supervisorEmails;
      if ((project.adminEmails || []).length > 0) payload.adminEmails = project.adminEmails;
      if (isStandalone && project.adminTiers && Object.keys(project.adminTiers).length > 0) {
        payload.adminTiers = project.adminTiers;
      }
      if ((cleanEntry !== '' || memberWtKey === 'CASA') && validLat != null && validLon != null) {
        payload.entryLat = validLat;
        payload.entryLon = validLon;
      }
      if (cleanExit !== '' && memberWtKey !== 'CASA' && validLat != null && validLon != null) {
        payload.exitLat = validLat;
        payload.exitLon = validLon;
      }
      return { type: 'create', payload, record: { id: docId, ...payload } };
    }

    if (!isApproverAdmin && existingExit) {
      throw new Error(`La jornada de ${resolvedName} (${displayDate}) ya está cerrada; envía una solicitud de edición.`);
    }
    const isOpenShiftUpdateOnly = !isApproverAdmin && existingExit === '';
    const effectiveExistingWt = String(existingData.workType || memberWtKey).toUpperCase();
    const existingModality = String(existingData.modality || 'NORMAL').toUpperCase() === 'STANDBY' ? 'STANDBY' : 'NORMAL';
    let clampedUpdateModality = isOpenShiftUpdateOnly
      ? (isStandalone ? 'NORMAL' : clampModalityForWorkType(effectiveExistingWt, memberModality))
      : memberModality;
    // Exit-only / lunch-only updates (entryTime == null) must never downgrade an existing STANDBY shift back to NORMAL
    if (
      entryTime == null &&
      !isStandalone &&
      effectiveExistingWt === 'PROYECTO' &&
      existingModality === 'STANDBY' &&
      clampedUpdateModality === 'NORMAL'
    ) {
      clampedUpdateModality = 'STANDBY';
    }
    const updates = {
      userName: resolvedName,
      markedByEmail: actorEmail,
      markedByName: actorName,
      markedAtMillis,
      projectCode: memberCode,
      projectName: memberPlace,
      modality: clampedUpdateModality,
      displayDate: String(displayDate || '').slice(0, 20),
      monthKey,
      updatedAt: serverTimestamp(),
    };
    if (targetCode) updates.userCode = targetCode;
    if (!isOpenShiftUpdateOnly) {
      updates.workType = memberWtKey;
      updates.customActivityId = memberCustomId;
      updates.dateKey = dateKey;
    }
    if (memberWtKey === 'CASA' && !isOpenShiftUpdateOnly) {
      updates.entryTime = '';
      updates.lunchTime = '';
      updates.exitTime = '';
      updates.holiday = false;
      updates.manualTime = false;
    } else {
      if (entryTime != null && !isOpenShiftUpdateOnly) updates.entryTime = cleanEntry;
      if (lunchTime != null) updates.lunchTime = cleanLunch;
      if (exitTime != null) updates.exitTime = cleanExit;
      if (manualTime) {
        updates.manualTime = true;
      } else if (!isOpenShiftUpdateOnly && entryTime != null) {
        updates.manualTime = false;
      }
      if (validLat != null && validLon != null) {
        if (cleanExit !== '' || exitTime != null) {
          updates.exitLat = validLat;
          updates.exitLon = validLon;
        } else if (cleanEntry !== '' || entryTime != null || memberWtKey === 'CASA') {
          updates.entryLat = validLat;
          updates.entryLon = validLon;
        }
      }
      if (holiday != null) updates.holiday = !!holiday;
    }
    if (note != null) updates.note = String(note).trim().slice(0, 150);
    return {
      type: 'update',
      updates,
      record: {
        id: docId,
        userEmail: targetEmail,
        userCode: targetCode,
        userName: resolvedName,
        dateKey,
        displayDate: String(displayDate || '').slice(0, 20),
        monthKey,
        workType: updates.workType || existingData.workType || memberWtKey,
        entryTime: updates.entryTime ?? existingEntry,
        lunchTime: updates.lunchTime ?? String(existingData.lunchTime || ''),
        exitTime: updates.exitTime ?? existingExit,
        holiday: updates.holiday ?? !!existingData.holiday,
        manualTime: updates.manualTime ?? !!existingData.manualTime,
      },
    };
  };

  const savedRecords = [];
  const fallbackPendingMembers = [];
  let firstError = null;
  let usedOfflineFallback = !isDeviceOnline();

  for (const m of cleanMembers) {
    const matches = (existingRecordsForDate || []).filter(
      (r) =>
        r.projectId === project.id &&
        r.dateKey === dateKey &&
        recordBelongsToUser(r, m.email === actorEmail ? uid : '', m.email, m.userCode, knownWorkerProfiles)
    );
    matches.sort((a, b) => {
      const aOpen = !!a.entryTime && !a.exitTime ? 1 : 0;
      const bOpen = !!b.entryTime && !b.exitTime ? 1 : 0;
      return bOpen - aOpen;
    });
    const existing = matches[0] || null;
    const docId =
      existing?.id || (isStandalone ? `sa_${attendanceDocId(m.email, dateKey)}` : attendanceDocId(m.email, dateKey));
    const attRef = isStandalone
      ? doc(db, 'standaloneAttendance', docId)
      : doc(db, 'projects', project.id, 'attendance', docId);

    let handledViaTx = false;
    if (isDeviceOnline()) {
      try {
        const rec = await runTransactionWithTimeout(async (tx) => {
          const snap = await tx.get(attRef);
          const mutation = buildMutation(
            m,
            docId,
            snap.exists() ? snap.data() : null,
            snap.exists(),
            existing
          );
          if (mutation.type === 'create') {
            tx.set(attRef, mutation.payload);
          } else {
            tx.update(attRef, mutation.updates);
          }
          return mutation.record;
        }, 3500);
        savedRecords.push(rec);
        handledViaTx = true;
      } catch (err) {
        if (isOfflineFirestoreError(err)) {
          usedOfflineFallback = true;
        } else {
          if (!firstError) firstError = err;
          handledViaTx = true;
        }
      }
    }

    if (!handledViaTx) {
      try {
        const cachedSnap = await getDocCacheFirst(attRef);
        const snapExists = cachedSnap?.exists?.() === true || !!existing;
        // Offline / Lie-Fi guard: if recording exit or lunch without a cached morning doc,
        // never blindly set() attendance/{docId} (it could collide with an online entry's createdAt).
        // Route safely through random-ID approvalRequests so it syncs cleanly when signal returns.
        if (
          !snapExists &&
          wtKey !== 'CASA' &&
          cleanEntry === '' &&
          (cleanExit !== '' || cleanLunch !== '')
        ) {
          fallbackPendingMembers.push(m);
          continue;
        }
        const mutation = buildMutation(
          m,
          docId,
          cachedSnap?.data?.() || null,
          snapExists,
          existing
        );
        if (mutation.type === 'create') {
          await commitWriteQueued(setDoc(attRef, mutation.payload));
        } else {
          await commitWriteQueued(updateDoc(attRef, mutation.updates));
        }
        savedRecords.push(mutation.record);
      } catch (err) {
        if (!firstError) firstError = err;
      }
    }
  }

  let submittedFallbackCount = 0;
  if (fallbackPendingMembers.length > 0) {
    try {
      submittedFallbackCount = await submitAttendanceApprovalRequests({
        project,
        requestType: 'ENTRY',
        members: fallbackPendingMembers,
        workType: wtKey,
        customActivityId: cleanCustomId,
        codeCatalog,
        modality: resolvedModality,
        dateKey,
        displayDate,
        monthKey,
        entryTime: '',
        lunchTime: cleanLunch,
        exitTime: cleanExit,
        holiday: !!holiday,
        manualTime: !!manualTime,
        latitude: validLat,
        longitude: validLon,
        note: String(note || ''),
        requesterRole: isApproverAdmin ? 'ADMIN' : 'EDITOR',
        knownWorkerProfiles,
      });
    } catch (err) {
      if (!firstError) firstError = err;
    }
  }

  if (savedRecords.length === 0 && submittedFallbackCount === 0 && fallbackPendingMembers.length === 0) {
    throw firstError || new Error('No se pudo registrar la asistencia.');
  }

  const eventAction =
    wtKey === 'CASA'
      ? 'CASA'
      : entryTime != null && exitTime != null
      ? 'EDIT'
      : entryTime != null
      ? 'ENTRY'
      : exitTime != null
      ? 'EXIT'
      : 'LUNCH';
  if (savedRecords.length > 0) {
    await writeAttendanceEventsBestEffort({
      project,
      records: savedRecords,
      action: eventAction,
      source: usedOfflineFallback ? 'OFFLINE_QUEUE' : 'DIRECT',
      actorEmail,
      actorName,
      actorUid: uid,
      latitude: validLat,
      longitude: validLon,
      note,
    });
  }

  const known = new Set([
    ...(project.memberEmails || []).map(normalizeEmail),
    ...(project.crewRoster || []).map((c) => normalizeEmail(c.email)),
  ]);
  const newMembers = cleanMembers.filter((m) => !known.has(m.email));
  if (!isStandalone && newMembers.length > 0) {
    try {
      await addCrewMembersToProjectRoster(project, newMembers, knownWorkerProfiles);
    } catch {
      // ignore non-critical roster sync failure
    }
  }
  return savedRecords.length + submittedFallbackCount;
}

export async function deleteAttendanceRecord(projectId, recordId) {
  requireUser();
  if (isStandaloneAttendanceProjectId(projectId)) {
    await commitWriteQueued(deleteDoc(doc(db, 'standaloneAttendance', recordId)));
  } else {
    await commitWriteQueued(deleteDoc(doc(db, 'projects', projectId, 'attendance', recordId)));
  }
}

export async function submitAttendanceApprovalRequests({
  project,
  requestType,
  members,
  workType = 'PROYECTO',
  customActivityId = '',
  codeCatalog = null,
  modality = 'NORMAL',
  dateKey,
  displayDate,
  monthKey,
  entryTime = '',
  lunchTime = '',
  exitTime = '',
  holiday = false,
  manualTime = false,
  latitude = null,
  longitude = null,
  note = '',
  targetRecordId = '',
  originalSummary = '',
  requesterRole = 'EDITOR',
  knownWorkerProfiles = [],
}) {
  const { uid, email: actorEmail } = requireUser();
  const actorName = resolveActorName(actorEmail, project, knownWorkerProfiles);
  const nowMillis = Date.now();
  const isStandalone = isStandaloneAttendanceProjectId(project.id);
  const wtKey = String(workType || 'PROYECTO').toUpperCase();
  const cleanCustomId = wtKey === 'CUSTOM' ? String(customActivityId || '').trim().slice(0, 64) : '';
  const resolvedCode =
    wtKey === 'PROYECTO'
      ? String(project.code || '').trim().slice(0, 30)
      : String(codeForWorkType(codeCatalog, wtKey, cleanCustomId) || '').trim().slice(0, 30);
  const resolvedPlace =
    wtKey === 'PROYECTO'
      ? String(project.name || 'Proyecto').slice(0, 80)
      : String(labelForWorkType(codeCatalog, wtKey, cleanCustomId)).slice(0, 80);
  const effectiveModality = isStandalone ? 'NORMAL' : clampModalityForWorkType(wtKey, modality);
  const enforceFicha = Array.isArray(knownWorkerProfiles) && knownWorkerProfiles.length > 0;

  const cleanMembers = (members || [])
    .map((m) => {
      const rawEmail = (normalizeEmail(m.email) || normalizeEmail(m.displayName)).slice(0, 120);
      const rawCode = String(m.userCode || '').trim().slice(0, 30);
      const matchedWp = resolveWorkerProfileForIdentity(knownWorkerProfiles, rawEmail, rawCode);
      if (enforceFicha && !hasValidAttendanceFicha(matchedWp)) return null;
      return {
        email: matchedWp ? normalizeEmail(matchedWp.email) || rawEmail : rawEmail,
        displayName: String(m.displayName || '').trim().slice(0, 100),
        userCode: String(matchedWp?.userCode || rawCode).trim().slice(0, 30),
      };
    })
    .filter((m) => !!m && !!m.email);

  if (cleanMembers.length === 0 && (members || []).length > 0 && enforceFicha) {
    throw new Error('Los integrantes deben tener ficha con correo y código válido.');
  }

  const cleanEntry = wtKey === 'CASA' ? '' : normalizeTimeHhMm(entryTime);
  const cleanLunch = wtKey === 'CASA' ? '' : normalizeTimeHhMm(lunchTime);
  const cleanExit = wtKey === 'CASA' ? '' : normalizeTimeHhMm(exitTime);

  // Deduplicate / safely attach exit or lunch onto concurrent PENDING ENTRY/MANUAL_ENTRY requests
  let membersToSubmit = cleanMembers;
  let attachedToPendingCount = 0;
  if (requestType === 'ENTRY' || requestType === 'MANUAL_ENTRY') {
    try {
      const colRef = isStandalone
        ? collection(db, 'standaloneApprovals')
        : collection(db, 'projects', project.id, 'approvalRequests');
      const existingSnap = await getDocsCacheFirst(
        query(colRef, where('dateKey', '==', dateKey), where('status', '==', 'PENDING'))
      );
      const existingPending = (existingSnap?.docs || [])
        .map((d) => ({
          id: d.id || '',
          ...(typeof d.data === 'function' ? d.data() : d),
        }))
        .filter((req) => {
          const reqWt = req.workType || 'PROYECTO';
          const matchesActivity =
            reqWt === wtKey || (!isStandalone && wtKey === 'PROYECTO' && reqWt === 'BODEGA');
          return (
            (req.requestType === 'ENTRY' || req.requestType === 'MANUAL_ENTRY') &&
            matchesActivity &&
            (wtKey !== 'CUSTOM' || (req.customActivityId || '') === cleanCustomId)
          );
        });
      if (existingPending.length > 0) {
        const nextSubmit = [];
        for (const m of cleanMembers) {
          const mEmail = normalizeEmail(m.email);
          const mCode = normalizeUserCode(m.userCode);
          const matchingReq = existingPending.find((req) => {
            const reqEmail = normalizeEmail(req.targetUserEmail);
            const reqCode = normalizeUserCode(req.targetUserCode || req.userCode || '');
            if (mEmail && reqEmail === mEmail) return true;
            if (mCode && reqCode && reqCode === mCode) return true;
            const wp = resolveWorkerProfileForIdentity(knownWorkerProfiles, reqEmail, reqCode);
            return !!(
              wp &&
              ((mEmail && normalizeEmail(wp.email) === mEmail) || (mCode && normalizeUserCode(wp.userCode) === mCode))
            );
          });
          if (!matchingReq) {
            nextSubmit.push(m);
            continue;
          }
          const reqEntry = normalizeTimeHhMm(matchingReq.entryTime);
          const reqExit = normalizeTimeHhMm(matchingReq.exitTime);
          const reqLunch = normalizeTimeHhMm(matchingReq.lunchTime);
          const isOfficialBodOverride =
            !isStandalone && wtKey === 'PROYECTO' && isOfficialBodegueroMember(project, m.email, knownWorkerProfiles);
          const memberEffectiveModality = isOfficialBodOverride ? 'NORMAL' : effectiveModality;
          const reqModality = String(matchingReq.modality || 'NORMAL').toUpperCase() === 'STANDBY' ? 'STANDBY' : 'NORMAL';
          const reqWorkType = String(matchingReq.workType || 'PROYECTO').toUpperCase();
          const needsStandbyUpgrade =
            !isStandalone &&
            reqWorkType === 'PROYECTO' &&
            memberEffectiveModality === 'STANDBY' &&
            reqModality !== 'STANDBY';
          const canAttachToExisting =
            !!matchingReq.id &&
            ((cleanEntry === '' && ((cleanExit !== '' && reqExit === '') || (cleanLunch !== '' && reqLunch === ''))) ||
              needsStandbyUpgrade);
          if (canAttachToExisting) {
            try {
              await attachExitToPendingApprovalRequest({
                project,
                request: matchingReq,
                exitTime: cleanExit,
                lunchTime: cleanLunch,
                modality: memberEffectiveModality,
                holiday,
                manualTime,
                latitude,
                longitude,
                note,
              });
              attachedToPendingCount += 1;
              continue;
            } catch {
              // If rules reject attaching (e.g., 3rd-party lunch-only), fall through to submit separately
            }
          }
          const isExactDuplicate =
            reqEntry === cleanEntry &&
            reqExit === cleanExit &&
            (cleanLunch === '' || reqLunch === cleanLunch) &&
            reqModality === memberEffectiveModality;
          if (!isExactDuplicate && (cleanExit !== '' || cleanLunch !== '' || memberEffectiveModality === 'STANDBY')) {
            nextSubmit.push(m);
          }
        }
        membersToSubmit = nextSubmit;
      }
    } catch {
      // Fall back to submitting all cleanMembers if deduplication read fails
    }
  }
  if (membersToSubmit.length === 0) {
    return attachedToPendingCount;
  }

  const effectiveAdmins = (project.adminEmails || [])
    .map(normalizeEmail)
    .filter(Boolean)
    .slice(0, 100);
  const effectiveMembers = isStandalone
    ? [...new Set([actorEmail, ...effectiveAdmins].filter(Boolean))].slice(0, 100)
    : (project.memberEmails?.length ? project.memberEmails : [actorEmail]);
  const effectiveEditors = isStandalone
    ? [...new Set([...(project.editorEmails || []), actorEmail].filter(Boolean))].slice(0, 100)
    : (project.editorEmails?.length ? project.editorEmails : [actorEmail]);

  const batch = writeBatch(db);
  for (const m of membersToSubmit) {
    const reqRef = isStandalone
      ? doc(collection(db, 'standaloneApprovals'))
      : doc(collection(db, 'projects', project.id, 'approvalRequests'));
    const targetName = resolveProfileDisplayName(m.email, m.displayName, knownWorkerProfiles, [project], m.userCode);
    const isOfficialBodOverride =
      !isStandalone && wtKey === 'PROYECTO' && isOfficialBodegueroMember(project, m.email, knownWorkerProfiles);
    const memberWtKey = isOfficialBodOverride ? 'BODEGA' : wtKey;
    const memberCustomId = isOfficialBodOverride ? '' : cleanCustomId;
    const memberCode = isOfficialBodOverride
      ? String(codeForWorkType(codeCatalog, 'BODEGA', '') || '').trim().slice(0, 30)
      : resolvedCode;
    const memberPlace = isOfficialBodOverride
      ? String(labelForWorkType(codeCatalog, 'BODEGA', '')).slice(0, 80)
      : resolvedPlace;
    const memberModality = isOfficialBodOverride ? 'NORMAL' : effectiveModality;
    const payload = {
      ownerId: isStandalone ? uid : (project.ownerId || uid),
      projectId: project.id,
      projectName: memberPlace,
      projectCode: memberCode,
      memberEmails: effectiveMembers,
      editorEmails: effectiveEditors,
      requestType,
      status: 'PENDING',
      requesterEmail: actorEmail,
      requesterName: actorName,
      requesterRole,
      targetRecordId: String(targetRecordId || '').slice(0, 160),
      targetUserEmail: m.email,
      ...(m.userCode ? { targetUserCode: m.userCode } : {}),
      targetUserName: targetName,
      workType: memberWtKey,
      customActivityId: memberCustomId,
      modality: memberModality,
      dateKey,
      displayDate: String(displayDate || '').slice(0, 20),
      monthKey,
      entryTime: cleanEntry,
      lunchTime: cleanLunch,
      exitTime: cleanExit,
      originalSummary: String(originalSummary || '').trim().slice(0, 180),
      holiday: !!holiday,
      manualTime: !!manualTime,
      note: String(note || '').trim().slice(0, 200),
      resolvedByEmail: '',
      resolvedByName: '',
      resolvedByRole: '',
      resolutionNote: '',
      requestedAtMillis: nowMillis,
      resolvedAtMillis: 0,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    };
    if ((project.bodegueroEmails || []).length > 0) payload.bodegueroEmails = project.bodegueroEmails;
    if ((project.supervisorEmails || []).length > 0) payload.supervisorEmails = project.supervisorEmails;
    if (effectiveAdmins.length > 0) payload.adminEmails = effectiveAdmins;
    if (isStandalone && project.adminTiers && Object.keys(project.adminTiers).length > 0) {
      payload.adminTiers = project.adminTiers;
    }
    if (typeof latitude === 'number' && Number.isFinite(latitude) && typeof longitude === 'number' && Number.isFinite(longitude)) {
      payload.latitude = latitude;
      payload.longitude = longitude;
    }
    batch.set(reqRef, payload);
  }
  await commitWriteQueued(batch.commit());
  return membersToSubmit.length + attachedToPendingCount;
}

export async function attachExitToPendingApprovalRequest({
  project,
  request,
  exitTime = '',
  lunchTime = '',
  modality = null,
  holiday = null,
  manualTime = false,
  latitude = null,
  longitude = null,
  note = '',
}) {
  requireUser();
  if (!project?.id || !request?.id) {
    throw new Error('Solicitud pendiente inválida.');
  }
  const isStandalone = isStandaloneAttendanceProjectId(project.id);
  const cleanExitInput = normalizeTimeHhMm(exitTime);
  const cleanLunchInput = normalizeTimeHhMm(lunchTime);
  const reqWorkType = String(request.workType || 'PROYECTO').toUpperCase();
  const reqModality = String(request.modality || 'NORMAL').toUpperCase();
  const shouldUpgradeStandby =
    !isStandalone &&
    reqWorkType === 'PROYECTO' &&
    String(modality || '').toUpperCase() === 'STANDBY' &&
    reqModality !== 'STANDBY';
  if (!cleanExitInput && !cleanLunchInput && !shouldUpgradeStandby) {
    throw new Error('Hora de salida o colación inválida.');
  }
  const reqRef = isStandalone
    ? doc(db, 'standaloneApprovals', request.id)
    : doc(db, 'projects', project.id, 'approvalRequests', request.id);
  const cleanExit = cleanExitInput || normalizeTimeHhMm(request.exitTime);
  const cleanLunch = cleanLunchInput || normalizeTimeHhMm(request.lunchTime);
  const effectiveHoliday = holiday === null || holiday === undefined ? !!request.holiday : !!holiday;
  const effectiveManual = !!request.manualTime || !!manualTime;
  const effectiveNote = String(note || '').trim().slice(0, 200) || String(request.note || '').trim().slice(0, 200);
  const updates = {
    exitTime: cleanExit,
    lunchTime: cleanLunch,
    holiday: effectiveHoliday,
    manualTime: effectiveManual,
    note: effectiveNote,
    updatedAt: serverTimestamp(),
  };
  if (shouldUpgradeStandby) {
    updates.modality = 'STANDBY';
  }
  if (typeof latitude === 'number' && Number.isFinite(latitude) && typeof longitude === 'number' && Number.isFinite(longitude)) {
    updates.latitude = latitude;
    updates.longitude = longitude;
  }
  await commitWriteQueued(updateDoc(reqRef, updates));
}

export async function approveAttendanceRequest(project, request, knownWorkerProfiles = [], codeCatalog = null) {
  const { uid, email: actorEmail } = requireUser();
  const isAdmin = isProjectAdmin(project, actorEmail, uid);
  const isCorp = isAdmin && adminTierForEmail(project, actorEmail) === 'CORPORATE';
  if (isCorp) {
    throw new Error('El Administrativo Corporativo no aprueba solicitudes; solo recibe confirmaciones de las suyas.');
  }
  const isApproverAdmin = isAdmin && !isCorp;
  if (!isApproverAdmin) {
    throw new Error('Solo Administrativo Gold o Platinum puede autorizar esta solicitud.');
  }
  if (!isDeviceOnline()) {
    const err = new Error('Sin conexión a internet');
    err.code = 'unavailable';
    throw err;
  }

  const actorName = resolveActorName(actorEmail, project, knownWorkerProfiles);
  const resolvedByRole = 'ADMIN';
  const nowMillis = Date.now();
  const isStandalone = isStandaloneAttendanceProjectId(project.id);
  const reqRef = isStandalone
    ? doc(db, 'standaloneApprovals', request.id)
    : doc(db, 'projects', project.id, 'approvalRequests', request.id);
  const approvalUpdates = {
    status: 'APPROVED',
    resolvedByEmail: actorEmail,
    resolvedByName: actorName,
    resolvedByRole,
    resolutionNote: '',
    resolvedAtMillis: nowMillis,
    updatedAt: serverTimestamp(),
  };

  if (request.requestType === 'DELETE_ATTENDANCE') {
    return runTransactionWithTimeout(async (tx) => {
      const reqSnap = await tx.get(reqRef);
      const reqData = reqSnap.exists() ? reqSnap.data() : null;
      const liveStatus = String(reqData?.status || '').trim().toUpperCase();
      if (!reqSnap.exists() || liveStatus !== 'PENDING') {
        return {
          status: APPROVAL_RESOLUTION_STATUS.ALREADY_RESOLVED,
          resolvedByEmail: normalizeEmail(reqData?.resolvedByEmail || ''),
          resolvedByName: String(reqData?.resolvedByName || reqData?.resolvedByEmail || '').trim(),
          existingStatus: liveStatus || 'MISSING',
        };
      }
      if (request.targetRecordId) {
        const delRef = isStandalone
          ? doc(db, 'standaloneAttendance', request.targetRecordId)
          : doc(db, 'projects', project.id, 'attendance', request.targetRecordId);
        tx.delete(delRef);
      }
      tx.update(reqRef, approvalUpdates);
      return { status: APPROVAL_RESOLUTION_STATUS.RESOLVED };
    }, 5000);
  }

  const targetEmail = normalizeEmail(request.targetUserEmail || request.requesterEmail);
  const matchedWp = resolveWorkerProfileForIdentity(knownWorkerProfiles, targetEmail, request.targetUserCode);
  const targetUserCode = String(request.targetUserCode || matchedWp?.userCode || '').trim().slice(0, 30);
  const resolvedTargetUserName = String(
    matchedWp?.displayName || request.targetUserName || targetEmail.split('@')[0]
  ).slice(0, 100);
  const docId = request.targetRecordId || (isStandalone ? `sa_${attendanceDocId(targetEmail, request.dateKey)}` : attendanceDocId(targetEmail, request.dateKey));
  const attRef = isStandalone
    ? doc(db, 'standaloneAttendance', docId)
    : doc(db, 'projects', project.id, 'attendance', docId);
  const wt = String(request.workType || 'PROYECTO').toUpperCase();
  const cleanCustomId = wt === 'CUSTOM' ? String(request.customActivityId || '').trim().slice(0, 64) : '';
  const resolvedCode =
    wt === 'PROYECTO'
      ? String(project.code || '').trim().slice(0, 30)
      : String(codeForWorkType(codeCatalog, wt, cleanCustomId) || request.projectCode || '').trim().slice(0, 30);
  const resolvedPlace =
    wt === 'PROYECTO'
      ? String(project.name || 'Proyecto').slice(0, 80)
      : String(
          wt === 'CUSTOM' && !codeForWorkType(codeCatalog, wt, cleanCustomId) && request.projectName
            ? request.projectName
            : labelForWorkType(codeCatalog, wt, cleanCustomId)
        ).slice(0, 80);
  const resolvedModality = isStandalone ? 'NORMAL' : clampModalityForWorkType(wt, request.modality);
  const cleanEntry = wt === 'CASA' ? '' : normalizeTimeHhMm(request.entryTime);
  const cleanLunch = wt === 'CASA' ? '' : normalizeTimeHhMm(request.lunchTime);
  const cleanExit = wt === 'CASA' ? '' : normalizeTimeHhMm(request.exitTime);
  const markerEmail = normalizeEmail(request.requesterEmail) || actorEmail;
  const markerName = String(request.requesterName || actorName).slice(0, 100);

  return runTransactionWithTimeout(async (tx) => {
    const reqSnap = await tx.get(reqRef);
    const reqData = reqSnap.exists() ? reqSnap.data() : null;
    const liveStatus = String(reqData?.status || '').trim().toUpperCase();
    if (!reqSnap.exists() || liveStatus !== 'PENDING') {
      return {
        status: APPROVAL_RESOLUTION_STATUS.ALREADY_RESOLVED,
        resolvedByEmail: normalizeEmail(reqData?.resolvedByEmail || ''),
        resolvedByName: String(reqData?.resolvedByName || reqData?.resolvedByEmail || '').trim(),
        existingStatus: liveStatus || 'MISSING',
      };
    }
    const snap = await tx.get(attRef);
    if (!snap.exists()) {
      const attPayload = {
        ownerId: isStandalone ? (request.ownerId || project.ownerId || uid) : (project.ownerId || request.ownerId || uid),
        userId: targetEmail === actorEmail ? uid : attendanceMemberKeyId(targetEmail),
        userEmail: targetEmail,
        ...(targetUserCode ? { userCode: targetUserCode } : {}),
        userName: resolvedTargetUserName,
        markedByEmail: markerEmail,
        markedByName: markerName,
        markedAtMillis: nowMillis,
        approvedByEmail: actorEmail,
        approvedByName: actorName,
        projectId: project.id,
        projectCode: resolvedCode,
        projectName: resolvedPlace,
        workType: wt,
        customActivityId: cleanCustomId,
        modality: resolvedModality,
        memberEmails: project.memberEmails?.length ? project.memberEmails : [targetEmail],
        editorEmails: project.editorEmails?.length ? project.editorEmails : [targetEmail],
        dateKey: request.dateKey,
        displayDate: String(request.displayDate || '').slice(0, 20),
        monthKey: request.monthKey,
        entryTime: cleanEntry,
        lunchTime: cleanLunch,
        exitTime: cleanExit,
        holiday: wt === 'CASA' ? false : !!request.holiday,
        manualTime: wt === 'CASA' ? false : !!(request.manualTime || request.requestType === 'MANUAL_ENTRY'),
        note: String(request.note || '').trim().slice(0, 150),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      };
      if ((project.bodegueroEmails || []).length > 0) attPayload.bodegueroEmails = project.bodegueroEmails;
      if ((project.supervisorEmails || []).length > 0) attPayload.supervisorEmails = project.supervisorEmails;
      if ((project.adminEmails || []).length > 0) attPayload.adminEmails = project.adminEmails;
      if (isStandalone && project.adminTiers && Object.keys(project.adminTiers).length > 0) {
        attPayload.adminTiers = project.adminTiers;
      }
      if (typeof request.latitude === 'number' && Number.isFinite(request.latitude) && typeof request.longitude === 'number' && Number.isFinite(request.longitude)) {
        if (cleanEntry || wt === 'CASA') {
          attPayload.entryLat = request.latitude;
          attPayload.entryLon = request.longitude;
        }
        if (cleanExit && wt !== 'CASA') {
          attPayload.exitLat = request.latitude;
          attPayload.exitLon = request.longitude;
        }
      }
      tx.set(attRef, attPayload);
    } else {
      const attUpdates = {
        userName: resolvedTargetUserName,
        markedByEmail: markerEmail,
        markedByName: markerName,
        markedAtMillis: nowMillis,
        approvedByEmail: actorEmail,
        approvedByName: actorName,
        projectCode: resolvedCode,
        projectName: resolvedPlace,
        workType: wt,
        customActivityId: cleanCustomId,
        modality: resolvedModality,
        holiday: wt === 'CASA' ? false : !!request.holiday,
        updatedAt: serverTimestamp(),
      };
      if (targetUserCode) attUpdates.userCode = targetUserCode;
      if (wt === 'CASA') {
        attUpdates.entryTime = '';
        attUpdates.lunchTime = '';
        attUpdates.exitTime = '';
        attUpdates.manualTime = false;
      } else if (request.requestType === 'EDIT_ATTENDANCE') {
        attUpdates.entryTime = cleanEntry;
        attUpdates.lunchTime = cleanLunch;
        attUpdates.exitTime = cleanExit;
        if (request.manualTime) attUpdates.manualTime = true;
      } else {
        if (cleanEntry) attUpdates.entryTime = cleanEntry;
        if (cleanLunch) attUpdates.lunchTime = cleanLunch;
        if (cleanExit) attUpdates.exitTime = cleanExit;
        if (request.manualTime || request.requestType === 'MANUAL_ENTRY') attUpdates.manualTime = true;
      }
      if (typeof request.latitude === 'number' && Number.isFinite(request.latitude) && typeof request.longitude === 'number' && Number.isFinite(request.longitude)) {
        if (cleanExit && wt !== 'CASA') {
          attUpdates.exitLat = request.latitude;
          attUpdates.exitLon = request.longitude;
        } else if (cleanEntry || wt === 'CASA') {
          attUpdates.entryLat = request.latitude;
          attUpdates.entryLon = request.longitude;
        }
      }
      if (request.note) attUpdates.note = String(request.note).trim().slice(0, 150);
      tx.update(attRef, attUpdates);
    }
    tx.update(reqRef, approvalUpdates);
    return { status: APPROVAL_RESOLUTION_STATUS.RESOLVED };
  }, 5000);
}

export async function rejectAttendanceRequest(project, request, reason = '', knownWorkerProfiles = []) {
  const { uid, email: actorEmail } = requireUser();
  const isAdmin = isProjectAdmin(project, actorEmail, uid);
  const isCorp = isAdmin && adminTierForEmail(project, actorEmail) === 'CORPORATE';
  if (isCorp) {
    throw new Error('El Administrativo Corporativo no rechaza solicitudes; solo recibe confirmaciones de las suyas.');
  }
  const isApproverAdmin = isAdmin && !isCorp;
  if (!isApproverAdmin) {
    throw new Error('Solo Administrativo Gold o Platinum puede gestionar esta solicitud.');
  }
  if (!isDeviceOnline()) {
    const err = new Error('Sin conexión a internet');
    err.code = 'unavailable';
    throw err;
  }

  const actorName = resolveActorName(actorEmail, project, knownWorkerProfiles);
  const resolvedByRole = 'ADMIN';
  const reqRef = isStandaloneAttendanceProjectId(project.id)
    ? doc(db, 'standaloneApprovals', request.id)
    : doc(db, 'projects', project.id, 'approvalRequests', request.id);
  return runTransactionWithTimeout(async (tx) => {
    const reqSnap = await tx.get(reqRef);
    const reqData = reqSnap.exists() ? reqSnap.data() : null;
    const liveStatus = String(reqData?.status || '').trim().toUpperCase();
    if (!reqSnap.exists() || liveStatus !== 'PENDING') {
      return {
        status: APPROVAL_RESOLUTION_STATUS.ALREADY_RESOLVED,
        resolvedByEmail: normalizeEmail(reqData?.resolvedByEmail || ''),
        resolvedByName: String(reqData?.resolvedByName || reqData?.resolvedByEmail || '').trim(),
        existingStatus: liveStatus || 'MISSING',
      };
    }
    tx.update(reqRef, {
      status: 'REJECTED',
      resolvedByEmail: actorEmail,
      resolvedByName: actorName,
      resolvedByRole,
      resolutionNote: String(reason || '').trim().slice(0, 150),
      resolvedAtMillis: Date.now(),
      updatedAt: serverTimestamp(),
    });
    return { status: APPROVAL_RESOLUTION_STATUS.RESOLVED };
  }, 5000);
}

function replaceEmailInListJs(list, oldEmail, newEmail, maxLen = 100) {
  return [
    ...new Set(
      (list || [])
        .map((e) => {
          const clean = normalizeEmail(e);
          return clean === oldEmail ? newEmail : clean;
        })
        .filter(Boolean)
    ),
  ].slice(0, maxLen);
}

function replaceEmailInProjectJs(proj, uid, oldEmail, newEmail, newDisplayName) {
  const newOwnerEmail =
    proj.ownerId === uid && normalizeEmail(proj.ownerEmail) === oldEmail
      ? newEmail
      : proj.ownerEmail;
  const memberEmails = replaceEmailInListJs(proj.memberEmails, oldEmail, newEmail);
  const editorEmails = replaceEmailInListJs(proj.editorEmails, oldEmail, newEmail);
  const bodegueroEmails = replaceEmailInListJs(proj.bodegueroEmails, oldEmail, newEmail);
  const supervisorEmails = replaceEmailInListJs(proj.supervisorEmails, oldEmail, newEmail);
  const adminEmails = replaceEmailInListJs(resolvedAdminEmails(proj), oldEmail, newEmail);
  const adminTiers = {};
  Object.entries(proj.adminTiers || {}).forEach(([k, v]) => {
    const cleanK = normalizeEmail(k);
    if (cleanK) adminTiers[cleanK === oldEmail ? newEmail : cleanK] = v;
  });
  const seenMp = new Set();
  const memberProfiles = [];
  for (const mp of proj.memberProfiles || []) {
    const em = normalizeEmail(mp.email);
    const nextEm = em === oldEmail ? newEmail : em;
    if (!nextEm || seenMp.has(nextEm)) continue;
    seenMp.add(nextEm);
    memberProfiles.push(
      em === oldEmail
        ? { ...mp, email: newEmail, displayName: (newDisplayName || mp.displayName || '').slice(0, 100) }
        : { ...mp, email: em }
    );
  }
  const seenCr = new Set();
  const crewRoster = [];
  for (const cm of proj.crewRoster || []) {
    const em = normalizeEmail(cm.email);
    const nextEm = em === oldEmail ? newEmail : em;
    if (!nextEm || seenCr.has(nextEm)) continue;
    seenCr.add(nextEm);
    crewRoster.push(
      em === oldEmail
        ? {
            email: newEmail,
            displayName: (newDisplayName || cm.displayName || '').slice(0, 100),
            ...(cm.userCode ? { userCode: cm.userCode } : {}),
          }
        : {
            email: em,
            displayName: cm.displayName || '',
            ...(cm.userCode ? { userCode: cm.userCode } : {}),
          }
    );
  }
  return {
    ...proj,
    ownerEmail: newOwnerEmail,
    memberEmails,
    editorEmails,
    bodegueroEmails,
    supervisorEmails,
    adminEmails,
    adminTiers,
    memberProfiles,
    crewRoster: crewRoster.slice(0, 60),
  };
}

async function migrateAttendanceRecordDocJs({
  colRef,
  oldRec,
  newDocId,
  newEmail,
  newUserId,
  newUserName,
  oldEmail,
  parentMemberEmails,
  parentEditorEmails,
  parentBodegueroEmails,
  parentSupervisorEmails,
  parentAdminEmails,
  parentAdminTiers = null,
  isStandalone = false,
  newUserCode = '',
}) {
  const newRef = doc(colRef, newDocId);
  let existingTarget = null;
  try {
    existingTarget = await getDoc(newRef);
  } catch {}
  const migratedMarkedByEmail =
    normalizeEmail(oldRec.markedByEmail) === oldEmail ? newEmail : oldRec.markedByEmail || '';
  const migratedMarkedByName =
    normalizeEmail(oldRec.markedByEmail) === oldEmail && newUserName
      ? newUserName
      : oldRec.markedByName || '';
  const resolvedCode = String(newUserCode || oldRec.userCode || '').trim().slice(0, 30);

  if (existingTarget?.exists?.() !== true) {
    const payload = {
      ownerId: oldRec.ownerId,
      userId: newUserId,
      userEmail: newEmail,
      userCode: resolvedCode,
      userName: (newUserName || oldRec.userName || '').slice(0, 100),
      projectId: oldRec.projectId,
      projectName: String(oldRec.projectName || (isStandalone ? 'Oficina' : 'Proyecto')).slice(0, 80),
      modality: isStandalone ? 'NORMAL' : oldRec.modality === 'STANDBY' ? 'STANDBY' : 'NORMAL',
      memberEmails: parentMemberEmails,
      editorEmails: parentEditorEmails,
      dateKey: oldRec.dateKey,
      displayDate: String(oldRec.displayDate || '').slice(0, 20),
      monthKey: oldRec.monthKey,
      entryTime: oldRec.entryTime || '',
      exitTime: oldRec.exitTime || '',
      holiday: !!oldRec.holiday,
      manualTime: !!oldRec.manualTime,
      note: String(oldRec.note || '').slice(0, 150),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    };
    if (migratedMarkedByEmail) payload.markedByEmail = migratedMarkedByEmail;
    if (migratedMarkedByName) payload.markedByName = migratedMarkedByName;
    if (oldRec.markedAtMillis > 0) payload.markedAtMillis = oldRec.markedAtMillis;
    if (oldRec.projectCode) payload.projectCode = String(oldRec.projectCode).slice(0, 30);
    if (oldRec.workType) payload.workType = oldRec.workType;
    if (parentBodegueroEmails?.length) payload.bodegueroEmails = parentBodegueroEmails;
    if (parentSupervisorEmails?.length) payload.supervisorEmails = parentSupervisorEmails;
    if (parentAdminEmails?.length) payload.adminEmails = parentAdminEmails;
    if (isStandalone && parentAdminTiers && Object.keys(parentAdminTiers).length) {
      payload.adminTiers = parentAdminTiers;
    }
    if (oldRec.lunchTime) payload.lunchTime = String(oldRec.lunchTime).slice(0, 16);
    if (oldRec.entryLat != null) payload.entryLat = oldRec.entryLat;
    if (oldRec.entryLon != null) payload.entryLon = oldRec.entryLon;
    if (oldRec.exitLat != null) payload.exitLat = oldRec.exitLat;
    if (oldRec.exitLon != null) payload.exitLon = oldRec.exitLon;
    await setDoc(newRef, payload);
  } else {
    const cur = existingTarget.data() || {};
    const updates = {
      userName: (newUserName || cur.userName || '').slice(0, 100),
      updatedAt: serverTimestamp(),
    };
    if (resolvedCode && !cur.userCode) updates.userCode = resolvedCode;
    if (!cur.entryTime && oldRec.entryTime) updates.entryTime = oldRec.entryTime;
    if (!cur.lunchTime && oldRec.lunchTime) updates.lunchTime = String(oldRec.lunchTime).slice(0, 16);
    if (!cur.exitTime && oldRec.exitTime) updates.exitTime = oldRec.exitTime;
    if (!cur.note && oldRec.note) updates.note = String(oldRec.note).slice(0, 150);
    if (oldRec.holiday && !cur.holiday) updates.holiday = true;
    if (oldRec.manualTime && !cur.manualTime) updates.manualTime = true;
    await updateDoc(newRef, updates);
  }
  if (oldRec.id && oldRec.id !== newDocId) {
    try {
      await deleteDoc(doc(colRef, oldRec.id));
    } catch {}
  }
}

async function performEmailMigrationPreProjectPassesJs({
  uid,
  actorEmail,
  oldEmail,
  newEmail,
  newDisplayName,
  newUserCode = '',
  oldProfileId,
  newProfileDocId,
  eligibleAdminProjects,
}) {
  const migratedName = String(newDisplayName || newEmail.split('@')[0]).trim().slice(0, 100);
  const newUserId = newEmail === actorEmail ? uid : attendanceMemberKeyId(newEmail);

  // Pass 1: Per-project attendance docs for oldEmail while project doc still authorizes actorEmail
  for (const proj of eligibleAdminProjects) {
    try {
      const colRef = collection(db, 'projects', proj.id, 'attendance');
      const snap = await getDocs(query(colRef, where('memberEmails', 'array-contains', actorEmail)));
      for (const d of snap.docs) {
        const rec = { id: d.id, ...d.data() };
        if (normalizeEmail(rec.userEmail) !== oldEmail) continue;
        const newDocId = attendanceDocId(newEmail, rec.dateKey);
        try {
          await migrateAttendanceRecordDocJs({
            colRef,
            oldRec: rec,
            newDocId,
            newEmail,
            newUserId,
            newUserName: migratedName,
            oldEmail,
            parentMemberEmails: proj.memberEmails || [],
            parentEditorEmails: proj.editorEmails || [],
            parentBodegueroEmails: proj.bodegueroEmails || [],
            parentSupervisorEmails: proj.supervisorEmails || [],
            parentAdminEmails: resolvedAdminEmails(proj),
            isStandalone: false,
            newUserCode,
          });
        } catch {}
      }
    } catch {}
  }

  // Pass 2: Standalone attendance & standalone approvals
  try {
    const sAttCol = collection(db, 'standaloneAttendance');
    const sAttSnap = await getDocs(query(sAttCol, where('adminEmails', 'array-contains', actorEmail)));
    for (const d of sAttSnap.docs) {
      const rec = { id: d.id, ...d.data() };
      if (normalizeEmail(rec.userEmail) === oldEmail) {
        const newDocId = `sa_${attendanceDocId(newEmail, rec.dateKey)}`;
        const replacedTiers = {};
        Object.entries(rec.adminTiers || {}).forEach(([k, v]) => {
          const cleanK = normalizeEmail(k);
          if (cleanK) replacedTiers[cleanK === oldEmail ? newEmail : cleanK] = v;
        });
        try {
          await migrateAttendanceRecordDocJs({
            colRef: sAttCol,
            oldRec: rec,
            newDocId,
            newEmail,
            newUserId,
            newUserName: migratedName,
            oldEmail,
            parentMemberEmails: replaceEmailInListJs(rec.memberEmails, oldEmail, newEmail),
            parentEditorEmails: replaceEmailInListJs(rec.editorEmails, oldEmail, newEmail),
            parentBodegueroEmails: replaceEmailInListJs(rec.bodegueroEmails, oldEmail, newEmail),
            parentSupervisorEmails: replaceEmailInListJs(rec.supervisorEmails, oldEmail, newEmail),
            parentAdminEmails: replaceEmailInListJs(rec.adminEmails, oldEmail, newEmail),
            parentAdminTiers: replacedTiers,
            isStandalone: true,
            newUserCode,
          });
        } catch {}
      } else {
        const markedBy = normalizeEmail(rec.markedByEmail);
        const allLists = [
          ...(rec.memberEmails || []),
          ...(rec.editorEmails || []),
          ...(rec.bodegueroEmails || []),
          ...(rec.supervisorEmails || []),
          ...(rec.adminEmails || []),
        ];
        const touchesOld =
          markedBy === oldEmail ||
          allLists.some((e) => normalizeEmail(e) === oldEmail) ||
          Object.keys(rec.adminTiers || {}).some((k) => normalizeEmail(k) === oldEmail);
        if (touchesOld) {
          const replacedTiers = {};
          Object.entries(rec.adminTiers || {}).forEach(([k, v]) => {
            const cleanK = normalizeEmail(k);
            if (cleanK) replacedTiers[cleanK === oldEmail ? newEmail : cleanK] = v;
          });
          const updates = {
            memberEmails: replaceEmailInListJs(rec.memberEmails, oldEmail, newEmail),
            editorEmails: replaceEmailInListJs(rec.editorEmails, oldEmail, newEmail),
            bodegueroEmails: replaceEmailInListJs(rec.bodegueroEmails, oldEmail, newEmail),
            supervisorEmails: replaceEmailInListJs(rec.supervisorEmails, oldEmail, newEmail),
            adminEmails: replaceEmailInListJs(rec.adminEmails, oldEmail, newEmail),
            adminTiers: replacedTiers,
            updatedAt: serverTimestamp(),
          };
          if (markedBy === oldEmail) {
            updates.markedByEmail = newEmail;
            updates.markedByName = migratedName;
          }
          try {
            await updateDoc(d.ref, updates);
          } catch {}
        }
      }
    }
  } catch {}

  try {
    const sAppCol = collection(db, 'standaloneApprovals');
    const sAppSnap = await getDocs(query(sAppCol, where('adminEmails', 'array-contains', actorEmail)));
    for (const d of sAppSnap.docs) {
      const data = d.data() || {};
      const reqEmail = normalizeEmail(data.requesterEmail);
      const tgtEmail = normalizeEmail(data.targetUserEmail);
      const resEmail = normalizeEmail(data.resolvedByEmail);
      const allLists = [
        ...(data.memberEmails || []),
        ...(data.editorEmails || []),
        ...(data.bodegueroEmails || []),
        ...(data.supervisorEmails || []),
        ...(data.adminEmails || []),
      ];
      const touchesOld =
        reqEmail === oldEmail ||
        tgtEmail === oldEmail ||
        resEmail === oldEmail ||
        allLists.some((e) => normalizeEmail(e) === oldEmail) ||
        Object.keys(data.adminTiers || {}).some((k) => normalizeEmail(k) === oldEmail);
      if (touchesOld) {
        const replacedTiers = {};
        Object.entries(data.adminTiers || {}).forEach(([k, v]) => {
          const cleanK = normalizeEmail(k);
          if (cleanK) replacedTiers[cleanK === oldEmail ? newEmail : cleanK] = v;
        });
        const updates = {
          memberEmails: replaceEmailInListJs(data.memberEmails, oldEmail, newEmail),
          editorEmails: replaceEmailInListJs(data.editorEmails, oldEmail, newEmail),
          bodegueroEmails: replaceEmailInListJs(data.bodegueroEmails, oldEmail, newEmail),
          supervisorEmails: replaceEmailInListJs(data.supervisorEmails, oldEmail, newEmail),
          adminEmails: replaceEmailInListJs(data.adminEmails, oldEmail, newEmail),
          adminTiers: replacedTiers,
          updatedAt: serverTimestamp(),
        };
        if (reqEmail === oldEmail) {
          updates.requesterEmail = newEmail;
          updates.requesterName = migratedName;
        }
        if (tgtEmail === oldEmail) {
          updates.targetUserEmail = newEmail;
          updates.targetUserName = migratedName;
        }
        if (resEmail === oldEmail) {
          updates.resolvedByEmail = newEmail;
          updates.resolvedByName = migratedName;
        }
        try {
          await updateDoc(d.ref, updates);
        } catch {}
      }
    }
  } catch {}

  // Pass 3: Update adminEmails & viewerEmails on other managed workerProfiles before parent project swaps actorEmail
  try {
    const wpSnap = await getDocs(
      query(collection(db, 'workerProfiles'), where('adminEmails', 'array-contains', actorEmail))
    );
    for (const d of wpSnap.docs) {
      if (d.id === oldProfileId || d.id === newProfileDocId) continue;
      const wpData = d.data() || {};
      const admins = wpData.adminEmails || [];
      const viewers = wpData.viewerEmails || [];
      const touchesAdmins = admins.some((e) => normalizeEmail(e) === oldEmail);
      const touchesViewers = viewers.some((e) => normalizeEmail(e) === oldEmail);
      if (touchesAdmins || touchesViewers) {
        const updates = { updatedAt: serverTimestamp() };
        if (touchesAdmins) updates.adminEmails = replaceEmailInListJs(admins, oldEmail, newEmail, 30);
        if (touchesViewers) updates.viewerEmails = replaceEmailInListJs(viewers, oldEmail, newEmail, 100);
        try {
          await updateDoc(d.ref, updates);
        } catch {}
      }
    }
  } catch {}
}

async function performEmailMigrationProjectPassesJs({
  uid,
  actorEmail,
  oldEmail,
  newEmail,
  newDisplayName,
  newUserCode = '',
  projects,
}) {
  const migratedName = String(newDisplayName || newEmail.split('@')[0]).trim().slice(0, 100);
  const cleanNewCode = String(newUserCode || '').trim().slice(0, 30);
  for (const proj of projects) {
    const touchesProj =
      normalizeEmail(proj.ownerEmail) === oldEmail ||
      (proj.memberEmails || []).some((e) => normalizeEmail(e) === oldEmail) ||
      (proj.editorEmails || []).some((e) => normalizeEmail(e) === oldEmail) ||
      (proj.bodegueroEmails || []).some((e) => normalizeEmail(e) === oldEmail) ||
      (proj.supervisorEmails || []).some((e) => normalizeEmail(e) === oldEmail) ||
      resolvedAdminEmails(proj).some((e) => normalizeEmail(e) === oldEmail) ||
      Object.keys(proj.adminTiers || {}).some((k) => normalizeEmail(k) === oldEmail) ||
      (proj.memberProfiles || []).some((mp) => normalizeEmail(mp.email) === oldEmail) ||
      (proj.crewRoster || []).some((cm) => normalizeEmail(cm.email) === oldEmail);
    if (!touchesProj) continue;

    const replaced = replaceEmailInProjectJs(proj, uid, oldEmail, newEmail, migratedName);
    const projectAdmins = replaced.adminEmails;

    try {
      const tSnap = await getDocs(query(collection(db, 'projects', proj.id, 'tasks'), where('memberEmails', 'array-contains', actorEmail)));
      for (let i = 0; i < tSnap.docs.length; i += 350) {
        const batch = writeBatch(db);
        tSnap.docs.slice(i, i + 350).forEach((d) => {
          batch.update(d.ref, {
            memberEmails: replaced.memberEmails,
            editorEmails: replaced.editorEmails,
            bodegueroEmails: replaced.bodegueroEmails,
            supervisorEmails: replaced.supervisorEmails,
            adminEmails: projectAdmins,
            updatedAt: serverTimestamp(),
          });
        });
        await batch.commit();
      }
      for (const tDoc of tSnap.docs) {
        try {
          const vnSnap = await getDocs(
            query(
              collection(db, 'projects', proj.id, 'tasks', tDoc.id, 'voiceNotes'),
              where('memberEmails', 'array-contains', actorEmail)
            )
          );
          for (let i = 0; i < vnSnap.docs.length; i += 350) {
            const vnBatch = writeBatch(db);
            vnSnap.docs.slice(i, i + 350).forEach((vnDoc) => {
              const authorEmail = normalizeEmail(vnDoc.data()?.authorEmail);
              const vnUpdates = {
                memberEmails: replaced.memberEmails,
                editorEmails: replaced.editorEmails,
                bodegueroEmails: replaced.bodegueroEmails,
                supervisorEmails: replaced.supervisorEmails,
                adminEmails: projectAdmins,
                updatedAt: serverTimestamp(),
              };
              if (authorEmail === oldEmail) {
                vnUpdates.authorEmail = newEmail;
                vnUpdates.authorName = migratedName;
              }
              vnBatch.update(vnDoc.ref, vnUpdates);
            });
            await vnBatch.commit();
          }
        } catch {}
      }
    } catch {}

    try {
      const aSnap = await getDocs(query(collection(db, 'projects', proj.id, 'attendance'), where('memberEmails', 'array-contains', actorEmail)));
      for (let i = 0; i < aSnap.docs.length; i += 350) {
        const batch = writeBatch(db);
        aSnap.docs.slice(i, i + 350).forEach((d) => {
          const markedBy = normalizeEmail(d.data()?.markedByEmail);
          const updates = {
            memberEmails: replaced.memberEmails,
            editorEmails: replaced.editorEmails,
            bodegueroEmails: replaced.bodegueroEmails,
            supervisorEmails: replaced.supervisorEmails,
            adminEmails: projectAdmins,
            updatedAt: serverTimestamp(),
          };
          if (markedBy === oldEmail) {
            updates.markedByEmail = newEmail;
            updates.markedByName = migratedName;
          }
          batch.update(d.ref, updates);
        });
        await batch.commit();
      }
    } catch {}

    try {
      const cSnap = await getDocs(query(collection(db, 'projects', proj.id, 'crews'), where('memberEmails', 'array-contains', actorEmail)));
      for (let i = 0; i < cSnap.docs.length; i += 350) {
        const batch = writeBatch(db);
        cSnap.docs.slice(i, i + 350).forEach((d) => {
          const data = d.data() || {};
          const createdBy = normalizeEmail(data.createdByEmail);
          const updatedMembers = (data.members || []).map((entry) => {
            const em = normalizeEmail(entry?.email);
            const uc = String(entry?.userCode || '').trim();
            if (em === oldEmail) {
              const resolvedCode = cleanNewCode || uc;
              return {
                email: newEmail,
                displayName: migratedName || entry?.displayName || '',
                ...(resolvedCode ? { userCode: resolvedCode } : {}),
              };
            }
            return {
              email: em,
              displayName: entry?.displayName || '',
              ...(uc ? { userCode: uc } : {}),
            };
          });
          const updates = {
            members: updatedMembers,
            memberEmails: replaced.memberEmails,
            editorEmails: replaced.editorEmails,
            bodegueroEmails: replaced.bodegueroEmails,
            supervisorEmails: replaced.supervisorEmails,
            adminEmails: projectAdmins,
            updatedAt: serverTimestamp(),
          };
          if (createdBy === oldEmail) updates.createdByEmail = newEmail;
          batch.update(d.ref, updates);
        });
        await batch.commit();
      }
    } catch {}

    try {
      const clSnap = await getDocs(query(collection(db, 'projects', proj.id, 'consumableLists'), where('memberEmails', 'array-contains', actorEmail)));
      for (let i = 0; i < clSnap.docs.length; i += 350) {
        const batch = writeBatch(db);
        clSnap.docs.slice(i, i + 350).forEach((d) => {
          const data = d.data() || {};
          const createdBy = normalizeEmail(data.createdByEmail);
          const updates = {
            memberEmails: replaced.memberEmails,
            editorEmails: replaced.editorEmails,
            bodegueroEmails: replaced.bodegueroEmails,
            supervisorEmails: replaced.supervisorEmails,
            adminEmails: projectAdmins,
            updatedAt: serverTimestamp(),
          };
          if (createdBy === oldEmail) updates.createdByEmail = newEmail;
          batch.update(d.ref, updates);
        });
        await batch.commit();
      }
    } catch {}

    try {
      const rSnap = await getDocs(query(collection(db, 'projects', proj.id, 'approvalRequests'), where('memberEmails', 'array-contains', actorEmail)));
      for (let i = 0; i < rSnap.docs.length; i += 350) {
        const batch = writeBatch(db);
        rSnap.docs.slice(i, i + 350).forEach((d) => {
          const data = d.data() || {};
          const reqEmail = normalizeEmail(data.requesterEmail);
          const tgtEmail = normalizeEmail(data.targetUserEmail);
          const resEmail = normalizeEmail(data.resolvedByEmail);
          const updates = {
            memberEmails: replaced.memberEmails,
            editorEmails: replaced.editorEmails,
            bodegueroEmails: replaced.bodegueroEmails,
            supervisorEmails: replaced.supervisorEmails,
            adminEmails: projectAdmins,
            updatedAt: serverTimestamp(),
          };
          if (reqEmail === oldEmail) {
            updates.requesterEmail = newEmail;
            updates.requesterName = migratedName;
          }
          if (tgtEmail === oldEmail) {
            updates.targetUserEmail = newEmail;
            updates.targetUserName = migratedName;
          }
          if (resEmail === oldEmail) {
            updates.resolvedByEmail = newEmail;
            updates.resolvedByName = migratedName;
          }
          batch.update(d.ref, updates);
        });
        await commitWriteQueued(batch.commit());
      }
    } catch {}

    // Parent project doc LAST
    try {
      const projUpdates = {
        memberEmails: replaced.memberEmails,
        editorEmails: replaced.editorEmails,
        bodegueroEmails: replaced.bodegueroEmails,
        supervisorEmails: replaced.supervisorEmails,
        adminEmails: projectAdmins,
        adminTiers: replaced.adminTiers,
        memberProfiles: replaced.memberProfiles,
        crewRoster: replaced.crewRoster,
        updatedAt: serverTimestamp(),
      };
      if (replaced.ownerEmail !== proj.ownerEmail) {
        projUpdates.ownerEmail = replaced.ownerEmail;
      }
      await commitWriteQueued(updateDoc(doc(db, 'projects', proj.id), projUpdates));
    } catch {}
  }
}

async function propagateWorkerIdentityUpdatesJs({
  actorEmail,
  targetEmail,
  newDisplayName,
  newUserCode,
  projects = [],
}) {
  const cleanEmail = normalizeEmail(targetEmail);
  const cleanName = String(newDisplayName || '').trim().slice(0, 100);
  const rawCode = String(newUserCode || '').trim().slice(0, 30);
  const cleanNormCode = normalizeUserCode(rawCode);
  if (!cleanEmail || !cleanName) return;

  for (const proj of projects || []) {
    const hasMatch =
      (proj.memberEmails || []).some((e) => normalizeEmail(e) === cleanEmail) ||
      (proj.memberProfiles || []).some((mp) => normalizeEmail(mp.email) === cleanEmail) ||
      (proj.crewRoster || []).some(
        (cm) =>
          normalizeEmail(cm.email) === cleanEmail ||
          (cleanNormCode && normalizeUserCode(cm.userCode) === cleanNormCode)
      );
    if (!hasMatch) continue;

    try {
      const aSnap = await getDocs(
        query(collection(db, 'projects', proj.id, 'attendance'), where('memberEmails', 'array-contains', actorEmail))
      );
      const matching = aSnap.docs.filter((d) => {
        const data = d.data() || {};
        const uEmail = normalizeEmail(data.userEmail);
        const uCode = normalizeUserCode(data.userCode);
        return uEmail === cleanEmail || (cleanNormCode && uCode === cleanNormCode);
      });
      for (let i = 0; i < matching.length; i += 350) {
        const batch = writeBatch(db);
        matching.slice(i, i + 350).forEach((d) => {
          const data = d.data() || {};
          const uEmail = normalizeEmail(data.userEmail);
          const mEmail = normalizeEmail(data.markedByEmail);
          const updates = {
            userName: cleanName,
            updatedAt: serverTimestamp(),
          };
          if (rawCode && uEmail === cleanEmail) updates.userCode = rawCode;
          if (mEmail === cleanEmail) updates.markedByName = cleanName;
          batch.update(d.ref, updates);
        });
        await batch.commit();
      }
    } catch {}

    try {
      const cSnap = await getDocs(
        query(collection(db, 'projects', proj.id, 'crews'), where('memberEmails', 'array-contains', actorEmail))
      );
      for (let i = 0; i < cSnap.docs.length; i += 350) {
        const batch = writeBatch(db);
        let dirty = false;
        cSnap.docs.slice(i, i + 350).forEach((d) => {
          const data = d.data() || {};
          let changed = false;
          const nextMembers = (data.members || []).map((entry) => {
            const em = normalizeEmail(entry?.email);
            const uc = String(entry?.userCode || '').trim();
            const isMatch = em === cleanEmail || (cleanNormCode && normalizeUserCode(uc) === cleanNormCode);
            if (isMatch && (entry?.displayName !== cleanName || (rawCode && uc !== rawCode))) {
              changed = true;
              const nextCode = rawCode || uc;
              return {
                email: em || cleanEmail,
                displayName: cleanName,
                ...(nextCode ? { userCode: nextCode } : {}),
              };
            }
            return {
              email: em,
              displayName: String(entry?.displayName || ''),
              ...(uc ? { userCode: uc } : {}),
            };
          });
          if (changed) {
            dirty = true;
            batch.update(d.ref, { members: nextMembers, updatedAt: serverTimestamp() });
          }
        });
        if (dirty) await batch.commit();
      }
    } catch {}

    try {
      const rSnap = await getDocs(
        query(collection(db, 'projects', proj.id, 'approvalRequests'), where('memberEmails', 'array-contains', actorEmail))
      );
      const matching = rSnap.docs.filter((d) => {
        const data = d.data() || {};
        const tgtEmail = normalizeEmail(data.targetUserEmail);
        const tgtCode = normalizeUserCode(data.userCode || data.targetUserCode);
        const reqEmail = normalizeEmail(data.requesterEmail);
        return tgtEmail === cleanEmail || reqEmail === cleanEmail || (cleanNormCode && tgtCode === cleanNormCode);
      });
      for (let i = 0; i < matching.length; i += 350) {
        const batch = writeBatch(db);
        matching.slice(i, i + 350).forEach((d) => {
          const data = d.data() || {};
          const tgtEmail = normalizeEmail(data.targetUserEmail);
          const tgtCode = normalizeUserCode(data.userCode || data.targetUserCode);
          const reqEmail = normalizeEmail(data.requesterEmail);
          const updates = { updatedAt: serverTimestamp() };
          if (tgtEmail === cleanEmail || (cleanNormCode && tgtCode === cleanNormCode)) {
            updates.targetUserName = cleanName;
            if (rawCode) updates.userCode = rawCode;
          }
          if (reqEmail === cleanEmail) updates.requesterName = cleanName;
          batch.update(d.ref, updates);
        });
        await batch.commit();
      }
    } catch {}
  }

  try {
    const sAttSnap = await getDocs(query(collection(db, 'standaloneAttendance'), where('adminEmails', 'array-contains', actorEmail)));
    const matching = sAttSnap.docs.filter((d) => {
      const data = d.data() || {};
      return normalizeEmail(data.userEmail) === cleanEmail || (cleanNormCode && normalizeUserCode(data.userCode) === cleanNormCode);
    });
    for (let i = 0; i < matching.length; i += 350) {
      const batch = writeBatch(db);
      matching.slice(i, i + 350).forEach((d) => {
        const updates = { userName: cleanName, updatedAt: serverTimestamp() };
        if (rawCode) updates.userCode = rawCode;
        batch.update(d.ref, updates);
      });
      await batch.commit();
    }
  } catch {}

  try {
    const sAppSnap = await getDocs(query(collection(db, 'standaloneApprovals'), where('adminEmails', 'array-contains', actorEmail)));
    const matching = sAppSnap.docs.filter((d) => {
      const data = d.data() || {};
      const tgtEmail = normalizeEmail(data.targetUserEmail);
      const tgtCode = normalizeUserCode(data.userCode || data.targetUserCode);
      const reqEmail = normalizeEmail(data.requesterEmail);
      return tgtEmail === cleanEmail || reqEmail === cleanEmail || (cleanNormCode && tgtCode === cleanNormCode);
    });
    for (let i = 0; i < matching.length; i += 350) {
      const batch = writeBatch(db);
      matching.slice(i, i + 350).forEach((d) => {
        const data = d.data() || {};
        const tgtEmail = normalizeEmail(data.targetUserEmail);
        const tgtCode = normalizeUserCode(data.userCode || data.targetUserCode);
        const reqEmail = normalizeEmail(data.requesterEmail);
        const updates = { updatedAt: serverTimestamp() };
        if (tgtEmail === cleanEmail || (cleanNormCode && tgtCode === cleanNormCode)) {
          updates.targetUserName = cleanName;
          if (rawCode) updates.userCode = rawCode;
        }
        if (reqEmail === cleanEmail) updates.requesterName = cleanName;
        batch.update(d.ref, updates);
      });
      await batch.commit();
    }
  } catch {}
}

export async function upsertWorkerProfile(
  profile,
  adminProjects,
  assignedProjectIds = null,
  previousEmail = '',
  knownFichas = []
) {
  const { uid, email: actorEmail, photoURL } = requireUser();
  const eligible = (adminProjects || []).filter((p) => !p.deleted && isProjectAdmin(p, actorEmail, uid));
  if (eligible.length === 0) {
    throw new Error('Solo un Administrativo puede crear o modificar fichas de perfil.');
  }
  const cleanAssignedIds = Array.isArray(assignedProjectIds)
    ? new Set(assignedProjectIds.filter(Boolean))
    : null;
  const sourceProject =
    eligible.find((p) => cleanAssignedIds?.has(p.id)) ||
    eligible.find((p) => p.id === profile.sourceProjectId) ||
    eligible[0];
  const cleanEmail = normalizeEmail(profile.email);
  if (!cleanEmail || !cleanEmail.includes('@')) throw new Error('Ingresa un correo de Google válido.');
  const cleanPrevEmail = normalizeEmail(previousEmail);
  const isEmailMigration = !!cleanPrevEmail && cleanPrevEmail.includes('@') && cleanPrevEmail !== cleanEmail;

  const cleanName = String(profile.displayName || '').trim().slice(0, 100);
  if (!cleanName) throw new Error('El nombre es obligatorio.');
  const rawUserCode = String(profile.userCode || '').trim().slice(0, 30);
  const cleanNormCode = normalizeUserCode(rawUserCode);
  if (cleanNormCode) {
    const colliding = (knownFichas || []).find(
      (w) =>
        normalizeUserCode(w?.userCode) === cleanNormCode &&
        normalizeEmail(w?.email) !== cleanEmail &&
        (!cleanPrevEmail || normalizeEmail(w?.email) !== cleanPrevEmail) &&
        (!profile.id || w?.id !== profile.id)
    );
    if (colliding) {
      throw new Error(`El código "${rawUserCode}" ya está asignado a ${colliding.displayName || colliding.email}.`);
    }
  }

  const docId = isEmailMigration
    ? workerProfileDocId(cleanEmail)
    : profile.id || workerProfileDocId(cleanEmail);
  const ref = doc(db, 'workerProfiles', docId);
  const snap = await getDocCacheFirst(ref);
  const existingAdmins = snap?.exists?.()
    ? (snap.data()?.adminEmails || []).map(normalizeEmail).filter(Boolean)
    : [];
  const existingViewers = snap?.exists?.()
    ? (snap.data()?.viewerEmails || []).map(normalizeEmail).filter(Boolean)
    : [];
  const targetRole = profile.role === 'OWNER' ? 'ADMIN' : profile.role || 'EDITOR';
  const targetTier = ADMIN_TIERS[profile.adminTier] ? profile.adminTier : 'NORMAL';
  const targetIsAdmin = targetRole === 'ADMIN' || targetRole === 'OWNER';
  const isActorPlatinum =
    eligible.some(
      (p) =>
        p.ownerId === uid ||
        normalizeEmail(p.ownerEmail) === actorEmail ||
        adminTierForEmail(p, actorEmail) === 'PLATINUM'
    ) ||
    (knownFichas || []).some(
      (wp) =>
        normalizeEmail(wp?.email) === actorEmail &&
        (wp?.role === 'ADMIN' || wp?.role === 'OWNER') &&
        String(wp?.adminTier || '').toUpperCase() === 'PLATINUM'
    );
  const existingCanApprove = snap?.exists?.()
    ? snap.data()?.canApproveAttendance !== false
    : true;
  const targetEligibleApprover = targetIsAdmin && targetTier !== 'CORPORATE';
  const resolvedCanApproveAttendance = targetEligibleApprover
    ? isActorPlatinum
      ? profile.canApproveAttendance !== false
      : existingCanApprove
    : true;
  const workspacePlatinumAdmins = collectWorkspacePlatinumAdmins(adminProjects, knownFichas);
  const rawAdminEmails = [
    actorEmail,
    ...workspacePlatinumAdmins,
    ...eligible.flatMap((p) => resolvedAdminEmails(p)),
    ...existingAdmins,
    ...((profile.adminEmails || []).map(normalizeEmail).filter(Boolean)),
  ].filter(Boolean);
  const adminEmails = [
    ...new Set(
      isEmailMigration
        ? rawAdminEmails
            .map((em) => (em === cleanPrevEmail && targetIsAdmin ? cleanEmail : em))
            .filter((em) => !(em === cleanPrevEmail && !targetIsAdmin))
        : rawAdminEmails
    ),
  ].slice(0, 30);
  if (adminEmails.length === 0) adminEmails.push(actorEmail);

  const cleanContractEndDate = sanitizeIsoDateKey(profile.contractEndDate);
  const cleanProjectAssignments = sanitizeProjectAssignmentsForSave(profile.projectAssignments);
  const rawViewerEmails = computeViewerEmailsForProfile(
    cleanEmail,
    adminProjects,
    adminEmails,
    [...existingViewers, ...(profile.viewerEmails || [])]
  );
  const viewerEmails = [
    ...new Set(
      isEmailMigration
        ? replaceEmailInListJs(rawViewerEmails, cleanPrevEmail, cleanEmail, 100)
        : rawViewerEmails
    ),
  ].slice(0, 100);

  let autoGooglePhoto = '';
  if (cleanEmail === actorEmail) {
    autoGooglePhoto = String(photoURL || '');
  } else {
    for (const p of adminProjects || []) {
      const m = (p.memberProfiles || []).find((mp) => normalizeEmail(mp.email) === cleanEmail && mp.photoUrl);
      if (m?.photoUrl) {
        autoGooglePhoto = m.photoUrl;
        break;
      }
    }
  }
  const cleanPhoto = String(profile.photoUrl || autoGooglePhoto || '').trim().slice(0, 80000);

  if (isEmailMigration) {
    await performEmailMigrationPreProjectPassesJs({
      uid,
      actorEmail,
      oldEmail: cleanPrevEmail,
      newEmail: cleanEmail,
      newDisplayName: cleanName,
      newUserCode: rawUserCode,
      oldProfileId: String(profile.id || ''),
      newProfileDocId: docId,
      eligibleAdminProjects: eligible,
    });
  }

  const baseData = {
    sourceProjectId: sourceProject.id,
    adminEmails,
    viewerEmails,
    email: cleanEmail,
    displayName: cleanName,
    photoUrl: cleanPhoto,
    role: targetRole,
    adminTier: targetTier,
    canApproveAttendance: resolvedCanApproveAttendance,
    temporaryWarehouseKeeper: !!profile.temporaryWarehouseKeeper,
    userCode: rawUserCode,
    irataLevel: String(profile.irataLevel || '').trim().slice(0, 40),
    irataRenewalDate: String(profile.irataRenewalDate || '').trim().slice(0, 32),
    gwoCert: String(profile.gwoCert || '').trim().slice(0, 80),
    gwoRenewalDate: String(profile.gwoRenewalDate || '').trim().slice(0, 32),
    driverLicense: String(profile.driverLicense || '').trim().slice(0, 40),
    contractEndDate: cleanContractEndDate,
    projectAssignments: cleanProjectAssignments,
    notes: String(profile.notes || '').trim().slice(0, 200),
    updatedAt: serverTimestamp(),
  };

  if (snap?.exists?.() !== true) {
    await commitWriteQueued(
      setDoc(ref, {
        ownerId: uid,
        ...baseData,
        createdAt: serverTimestamp(),
      })
    );
  } else {
    await commitWriteQueued(updateDoc(ref, baseData));
  }

  if (isEmailMigration) {
    const oldWpToDelete =
      profile.id && profile.id !== docId
        ? profile.id
        : workerProfileDocId(cleanPrevEmail) !== docId
        ? workerProfileDocId(cleanPrevEmail)
        : '';
    if (oldWpToDelete) {
      try {
        await deleteDoc(doc(db, 'workerProfiles', oldWpToDelete));
      } catch {}
    }
    await performEmailMigrationProjectPassesJs({
      uid,
      actorEmail,
      oldEmail: cleanPrevEmail,
      newEmail: cleanEmail,
      newDisplayName: cleanName,
      newUserCode: rawUserCode,
      projects: eligible,
    });
  } else {
    await propagateWorkerIdentityUpdatesJs({
      actorEmail,
      targetEmail: cleanEmail,
      newDisplayName: cleanName,
      newUserCode: rawUserCode,
      projects: eligible,
    });
  }

  const effectiveEligible = isEmailMigration
    ? eligible.map((p) => replaceEmailInProjectJs(p, uid, cleanPrevEmail, cleanEmail, cleanName))
    : eligible;

  // Sync membership, role, adminTier, displayName, photoUrl, and crewRoster onto assigned/existing admin projects
  const safeProjectPhoto = cleanPhoto.startsWith('https://') && cleanPhoto.length <= 500 ? cleanPhoto : '';
  const projectsToSync = effectiveEligible.filter((p) => {
    const isMember = (p.memberEmails || []).some((e) => normalizeEmail(e) === cleanEmail);
    const isExplicit = cleanAssignedIds ? cleanAssignedIds.has(p.id) : false;
    return cleanAssignedIds ? isExplicit : isMember;
  });
  const projectsToUnassign = cleanAssignedIds
    ? effectiveEligible.filter((p) => {
        const isMember = (p.memberEmails || []).some((e) => normalizeEmail(e) === cleanEmail);
        const isProjOwner = cleanEmail === normalizeEmail(p.ownerEmail);
        return isMember && !cleanAssignedIds.has(p.id) && !isProjOwner && cleanEmail !== actorEmail;
      })
    : [];

  for (const proj of projectsToSync) {
    const ownerClean = normalizeEmail(proj.ownerEmail);
    const isProjOwner = cleanEmail === ownerClean;
    const alreadyMember = (proj.memberEmails || []).some((e) => normalizeEmail(e) === cleanEmail);
    if (!alreadyMember && (proj.memberEmails || []).length >= 30) continue;

    const effectiveRole = isProjOwner ? 'OWNER' : targetRole;
    const existingMember = (proj.memberProfiles || []).find((m) => normalizeEmail(m.email) === cleanEmail);
    const resolvedPhoto = (safeProjectPhoto || existingMember?.photoUrl || '').slice(0, 500);

    const updatedProfiles = [
      ...(proj.memberProfiles || []).filter((m) => normalizeEmail(m.email) !== cleanEmail),
      {
        email: cleanEmail,
        displayName: cleanName,
        photoUrl: resolvedPhoto,
        role: effectiveRole,
      },
    ];
    const updatedRoster = [
      ...(proj.crewRoster || []).filter((m) => normalizeEmail(m.email) !== cleanEmail),
      { email: cleanEmail, displayName: cleanName, ...(rawUserCode ? { userCode: rawUserCode } : {}) },
    ].slice(0, 60);

    const newMembers = alreadyMember
      ? proj.memberEmails || []
      : [...new Set([...(proj.memberEmails || []), cleanEmail])].slice(0, 30);
    const canEdit = ['OWNER', 'ADMIN', 'SUPERVISOR', 'BODEGUERO', 'EDITOR'].includes(effectiveRole);
    const newEditors = canEdit
      ? [...new Set([...(proj.editorEmails || []), cleanEmail])]
      : (proj.editorEmails || []).filter((e) => normalizeEmail(e) !== cleanEmail);
    const newSupervisors =
      effectiveRole === 'SUPERVISOR'
        ? [...new Set([...(proj.supervisorEmails || []), cleanEmail])]
        : (proj.supervisorEmails || []).filter((e) => normalizeEmail(e) !== cleanEmail);
    const newBodegueros =
      effectiveRole === 'BODEGUERO'
        ? [...new Set([...(proj.bodegueroEmails || []), cleanEmail])]
        : (proj.bodegueroEmails || []).filter((e) => normalizeEmail(e) !== cleanEmail);
    const baseAdmins = resolvedAdminEmails(proj);
    const newAdmins =
      effectiveRole === 'OWNER' || effectiveRole === 'ADMIN'
        ? [...new Set([...baseAdmins, cleanEmail])]
        : baseAdmins.filter((e) => normalizeEmail(e) !== cleanEmail);
    const newAdminTiers = { ...(proj.adminTiers || {}) };
    if (ownerClean && !newAdminTiers[ownerClean]) newAdminTiers[ownerClean] = 'PLATINUM';
    if (isProjOwner) newAdminTiers[cleanEmail] = 'PLATINUM';
    else if (effectiveRole === 'ADMIN') newAdminTiers[cleanEmail] = targetTier;
    else delete newAdminTiers[cleanEmail];

    try {
      await commitTeamChange(proj, {
        memberEmails: newMembers,
        editorEmails: newEditors,
        bodegueroEmails: newBodegueros,
        supervisorEmails: newSupervisors,
        adminEmails: newAdmins,
        adminTiers: newAdminTiers,
        memberProfiles: updatedProfiles,
        crewRoster: updatedRoster,
        skipWorkerProfileSync: true,
      });
    } catch {}
  }

  for (const proj of projectsToUnassign) {
    const removeSet = new Set([cleanEmail]);
    if (isEmailMigration && cleanPrevEmail) removeSet.add(cleanPrevEmail);
    try {
      await commitTeamChange(proj, {
        memberEmails: (proj.memberEmails || []).filter((e) => !removeSet.has(normalizeEmail(e))),
        editorEmails: (proj.editorEmails || []).filter((e) => !removeSet.has(normalizeEmail(e))),
        bodegueroEmails: (proj.bodegueroEmails || []).filter((e) => !removeSet.has(normalizeEmail(e))),
        supervisorEmails: (proj.supervisorEmails || []).filter((e) => !removeSet.has(normalizeEmail(e))),
        adminEmails: resolvedAdminEmails(proj).filter((e) => !removeSet.has(normalizeEmail(e))),
        adminTiers: Object.fromEntries(
          Object.entries(proj.adminTiers || {}).filter(([k]) => !removeSet.has(normalizeEmail(k)))
        ),
        memberProfiles: (proj.memberProfiles || []).filter((m) => !removeSet.has(normalizeEmail(m.email))),
        crewRoster: (proj.crewRoster || []).filter((m) => !removeSet.has(normalizeEmail(m.email))),
        skipWorkerProfileSync: true,
      });
    } catch {}
  }

  const savedFichaSnapshot = {
    ...(profile || {}),
    id: docId,
    sourceProjectId: sourceProject.id,
    adminEmails,
    viewerEmails,
    email: cleanEmail,
    displayName: cleanName,
    photoUrl: cleanPhoto,
    role: targetRole,
    adminTier: targetTier,
    canApproveAttendance: resolvedCanApproveAttendance,
    temporaryWarehouseKeeper: !!profile.temporaryWarehouseKeeper,
    userCode: rawUserCode,
    contractEndDate: cleanContractEndDate,
    projectAssignments: cleanProjectAssignments,
  };
  const mergedFichasForAdminsSync = [
    ...(knownFichas || []).filter(
      (wp) =>
        wp?.id !== docId &&
        normalizeEmail(wp?.email) !== cleanEmail &&
        !(isEmailMigration && cleanPrevEmail && normalizeEmail(wp?.email) === cleanPrevEmail)
    ),
    savedFichaSnapshot,
  ];
  lastWorkspaceAdminsSig = '';
  await syncWorkspaceAdminsDocJs(uid, actorEmail, effectiveEligible, mergedFichasForAdminsSync);

  return docId;
}

export async function migrateOwnAccountEmail(newEmail, selfProfile, activeProjects) {
  const { email: oldEmail } = requireUser();
  const cleanNew = normalizeEmail(newEmail);
  if (!cleanNew || !cleanNew.includes('@') || cleanNew.length < 5) {
    throw new Error('Ingresa un correo de Google válido.');
  }
  if (cleanNew === oldEmail) {
    throw new Error('El correo nuevo es igual al correo actual.');
  }
  return upsertWorkerProfile(
    { ...(selfProfile || {}), email: cleanNew },
    activeProjects,
    null,
    oldEmail
  );
}

const cleanedProjectOrphanSignatureJs = new Map();

let lastWorkspaceAdminsSig = '';

async function syncWorkspaceAdminsDocJs(uid, actorEmail, eligible, currentFichas) {
  if (!isDeviceOnline() || !uid || !actorEmail || !eligible || eligible.length === 0) return;
  const platinumAdmins = collectWorkspacePlatinumAdmins(eligible, currentFichas).slice(0, 50);
  const bodegueros = collectWorkspaceBodegueros(eligible, currentFichas);
  const approverAdmins = collectWorkspaceApproverAdmins(eligible, currentFichas);
  const disabledAttendanceApprovers = collectWorkspaceDisabledAttendanceApprovers(currentFichas);
  const actorIsApprover = eligible.some((p) => adminTierForEmail(p, actorEmail) !== 'CORPORATE');
  if (!actorIsApprover || approverAdmins.length === 0) return;

  const isActorPlatinum =
    eligible.some(
      (p) =>
        p.ownerId === uid ||
        normalizeEmail(p.ownerEmail) === actorEmail ||
        adminTierForEmail(p, actorEmail) === 'PLATINUM'
    ) ||
    (currentFichas || []).some(
      (wp) =>
        normalizeEmail(wp?.email) === actorEmail &&
        (wp?.role === 'ADMIN' || wp?.role === 'OWNER') &&
        String(wp?.adminTier || '').toUpperCase() === 'PLATINUM'
    );

  const adminsSig = `${eligible[0].id}|${platinumAdmins.join(',')}|${approverAdmins.join(',')}|${bodegueros.join(',')}|${disabledAttendanceApprovers.join(',')}|${isActorPlatinum}`;
  if (adminsSig === lastWorkspaceAdminsSig) return;
  try {
    const adminsRef = doc(db, 'workspaceConfig', 'admins');
    let snap = null;
    try {
      snap = await getDoc(adminsRef);
    } catch {
      snap = await getDocCacheFirst(adminsRef);
    }
    const existingApp = snap?.exists?.()
      ? (snap.data()?.approverEmails || []).map(normalizeEmail).filter(Boolean)
      : [];
    const existingPlat = snap?.exists?.()
      ? (snap.data()?.platinumEmails || []).map(normalizeEmail).filter(Boolean)
      : [];
    const existingBod = snap?.exists?.()
      ? (snap.data()?.bodegueroEmails || []).map(normalizeEmail).filter(Boolean)
      : [];
    const existingDisabled = snap?.exists?.()
      ? (snap.data()?.disabledAttendanceApproverEmails || []).map(normalizeEmail).filter(Boolean)
      : [];
    const finalApp = isActorPlatinum
      ? approverAdmins
      : [...new Set([...existingApp, ...approverAdmins])].sort().slice(0, 60);
    const finalPlat = isActorPlatinum
      ? platinumAdmins
      : [...new Set([...existingPlat, ...platinumAdmins])].sort().slice(0, 50);
    const finalBod = isActorPlatinum
      ? bodegueros
      : [...new Set([...existingBod, ...bodegueros])].sort().slice(0, 60);
    const finalDisabled = isActorPlatinum
      ? disabledAttendanceApprovers
      : existingDisabled;
    const sameApp =
      existingApp.length === finalApp.length &&
      finalApp.every((em) => existingApp.includes(em));
    const samePlat =
      existingPlat.length === finalPlat.length &&
      finalPlat.every((em) => existingPlat.includes(em));
    const sameBod =
      existingBod.length === finalBod.length &&
      finalBod.every((em) => existingBod.includes(em));
    const sameDisabled =
      existingDisabled.length === finalDisabled.length &&
      finalDisabled.every((em) => existingDisabled.includes(em));
    if (snap?.exists?.() !== true) {
      await commitWriteQueued(
        setDoc(adminsRef, {
          ownerId: uid,
          sourceProjectId: eligible[0].id,
          approverEmails: approverAdmins,
          platinumEmails: platinumAdmins,
          bodegueroEmails: bodegueros,
          disabledAttendanceApproverEmails: finalDisabled,
          updatedByEmail: actorEmail,
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        })
      );
    } else if (!sameApp || !samePlat || !sameBod || !sameDisabled) {
      await commitWriteQueued(
        updateDoc(adminsRef, {
          sourceProjectId: eligible[0].id,
          approverEmails: finalApp,
          platinumEmails: finalPlat,
          bodegueroEmails: finalBod,
          disabledAttendanceApproverEmails: finalDisabled,
          updatedByEmail: actorEmail,
          updatedAt: serverTimestamp(),
        })
      );
    }
    lastWorkspaceAdminsSig = adminsSig;
  } catch {}
}

export async function syncAdminFichasAccess(adminProjects, currentFichas) {
  if (!isDeviceOnline()) return;
  const user = auth.currentUser;
  if (!user || !user.uid) return;
  const actorEmail = normalizeEmail(user.email);
  if (!actorEmail) return;
  const eligible = (adminProjects || []).filter((p) => !p.deleted && isProjectAdmin(p, actorEmail, user.uid));
  if (eligible.length === 0) return;

  const platinumAdmins = collectWorkspacePlatinumAdmins(adminProjects, currentFichas);
  await syncWorkspaceAdminsDocJs(user.uid, actorEmail, eligible, currentFichas);

  if (!currentFichas || currentFichas.length === 0) return;
  const expectedAdmins = [
    ...new Set([actorEmail, ...platinumAdmins, ...eligible.flatMap((p) => resolvedAdminEmails(p))].filter(Boolean)),
  ].slice(0, 100);
  const baseViewerEmails = computeViewerEmailsForProfile('', adminProjects, expectedAdmins, []);
  const fallbackProjId = eligible[0].id;
  const adminProjIds = new Set(eligible.map((p) => p.id));

  for (const wp of currentFichas) {
    if (!wp?.id) continue;
    const currentAdmins = (wp.adminEmails || []).map(normalizeEmail).filter(Boolean);
    if (!currentAdmins.includes(actorEmail) && !adminProjIds.has(wp.sourceProjectId)) continue;
    const currentSet = new Set(currentAdmins);
    const missingAdmin = expectedAdmins.some((em) => !currentSet.has(em));
    const wpCleanEmail = normalizeEmail(wp.email);
    const expectedViewersForWp = [
      ...new Set([wpCleanEmail, ...baseViewerEmails].filter(Boolean)),
    ].slice(0, 100);
    const currentViewers = (wp.viewerEmails || []).map(normalizeEmail).filter(Boolean);
    const currentViewerSet = new Set(currentViewers);
    const missingViewer = expectedViewersForWp.some((em) => !currentViewerSet.has(em));
    const validSourceId = adminProjIds.has(wp.sourceProjectId) ? wp.sourceProjectId : fallbackProjId;
    if (!missingAdmin && !missingViewer && validSourceId === wp.sourceProjectId) continue;
    const mergedAdmins = [...new Set([...currentAdmins, ...expectedAdmins])].slice(0, 100);
    const mergedViewers = [...new Set([...currentViewers, ...expectedViewersForWp])].slice(0, 100);
    try {
      await commitWriteQueued(
        updateDoc(doc(db, 'workerProfiles', wp.id), {
          sourceProjectId: validSourceId,
          adminEmails: mergedAdmins,
          viewerEmails: mergedViewers,
          updatedAt: serverTimestamp(),
        })
      );
    } catch {}
  }

  // Auto-clean stale pre-migration orphan emails left on managed projects when their displayName
  // uniquely matches a current active ficha under a different canonical email.
  const fichasByEmail = new Map();
  const byNormName = new Map();
  for (const wp of currentFichas) {
    const em = normalizeEmail(wp?.email);
    if (!em || !em.includes('@')) continue;
    fichasByEmail.set(em, wp);
    const norm = normalizePersonNameForDedup(wp.displayName || '');
    if (norm) {
      const arr = byNormName.get(norm) || [];
      arr.push(wp);
      byNormName.set(norm, arr);
    }
  }
  const uniqueFichaByNormName = new Map();
  for (const [norm, arr] of byNormName.entries()) {
    if (arr.length === 1) uniqueFichaByNormName.set(norm, arr[0]);
  }
  if (fichasByEmail.size === 0 || uniqueFichaByNormName.size === 0) return;

  for (const proj of eligible) {
    const ownerLower = normalizeEmail(proj.ownerEmail);
    const allEmailsInProj = new Set(
      [
        ...(proj.memberEmails || []),
        ...(proj.editorEmails || []),
        ...(proj.supervisorEmails || []),
        ...(proj.bodegueroEmails || []),
        ...resolvedAdminEmails(proj),
        ...Object.keys(proj.adminTiers || {}),
        ...(proj.memberProfiles || []).map((m) => m?.email),
        ...(proj.crewRoster || []).map((m) => m?.email),
      ]
        .map(normalizeEmail)
        .filter((em) => em && em.includes('@'))
    );

    const orphanMap = new Map();
    for (const em of allEmailsInProj) {
      if (fichasByEmail.has(em) || em === ownerLower || em === actorEmail) continue;
      const mp = (proj.memberProfiles || []).find((m) => normalizeEmail(m?.email) === em);
      const cr = (proj.crewRoster || []).find((m) => normalizeEmail(m?.email) === em);
      const candidateName = String(mp?.displayName || cr?.displayName || '').trim();
      const normName = normalizePersonNameForDedup(candidateName);
      if (!normName) continue;
      const canonical = uniqueFichaByNormName.get(normName);
      if (canonical && normalizeEmail(canonical.email) !== em) {
        orphanMap.set(em, canonical);
      }
    }
    if (orphanMap.size === 0) continue;

    const sig = [...orphanMap.entries()]
      .sort(([a], [b]) => a.localeCompare(b))
      .map(([k, wp]) => `${k}->${normalizeEmail(wp.email)}`)
      .join('|');
    if (cleanedProjectOrphanSignatureJs.get(proj.id) === sig) continue;
    cleanedProjectOrphanSignatureJs.set(proj.id, sig);

    let reconciled = proj;
    for (const [oldOrphan, canonicalWp] of orphanMap.entries()) {
      reconciled = replaceEmailInProjectJs(
        reconciled,
        user.uid,
        oldOrphan,
        normalizeEmail(canonicalWp.email),
        String(canonicalWp.displayName || '').trim()
      );
    }
    try {
      await commitTeamChange(proj, {
        memberEmails: reconciled.memberEmails,
        editorEmails: reconciled.editorEmails,
        bodegueroEmails: reconciled.bodegueroEmails,
        supervisorEmails: reconciled.supervisorEmails,
        adminEmails: resolvedAdminEmails(reconciled),
        adminTiers: reconciled.adminTiers,
        memberProfiles: reconciled.memberProfiles,
        crewRoster: reconciled.crewRoster,
        skipWorkerProfileSync: true,
      });
    } catch {}
  }
}

let lastSyncedWorkerPhotoKey = '';

export async function syncCurrentUserGooglePhotoInWorkerProfile(workerProfiles) {
  if (!isDeviceOnline()) return;
  const user = auth.currentUser;
  if (!user || !user.email || !user.photoURL) return;
  const emailLower = normalizeEmail(user.email);
  const googlePhoto = String(user.photoURL || '').trim().slice(0, 500);
  if (!googlePhoto) return;

  const selfFicha = (workerProfiles || []).find((w) => normalizeEmail(w.email) === emailLower && w.id);
  if (!selfFicha) return;
  const existing = String(selfFicha.photoUrl || '').trim();
  const shouldUpdate = !existing || (existing.startsWith('https://') && existing !== googlePhoto);
  if (!shouldUpdate) return;

  const cacheKey = `${selfFicha.id}|${googlePhoto}`;
  if (lastSyncedWorkerPhotoKey === cacheKey) return;
  lastSyncedWorkerPhotoKey = cacheKey;

  try {
    await updateDoc(doc(db, 'workerProfiles', selfFicha.id), {
      photoUrl: googlePhoto,
      updatedAt: serverTimestamp(),
    });
  } catch {
    lastSyncedWorkerPhotoKey = '';
  }
}

export async function updateOwnWorkerProfilePhoto(existingProfile, newPhotoUrl, memberProjects, fallbackName) {
  const { uid, email: actorEmail, displayName, photoURL } = requireUser();
  const cleanPhoto = String(newPhotoUrl || photoURL || '').trim().slice(0, 80000);
  if (existingProfile?.id) {
    await commitWriteQueued(
      updateDoc(doc(db, 'workerProfiles', existingProfile.id), {
        photoUrl: cleanPhoto,
        updatedAt: serverTimestamp(),
      })
    );
    return;
  }
  const active = (memberProjects || []).filter((p) => !p.deleted);
  const source = active[0];
  if (!source) throw new Error('Debes participar en un proyecto para guardar tu ficha.');
  const docId = workerProfileDocId(actorEmail);
  const ref = doc(db, 'workerProfiles', docId);
  const snap = await getDocCacheFirst(ref);
  if (snap?.exists?.() === true) {
    await commitWriteQueued(updateDoc(ref, { photoUrl: cleanPhoto, updatedAt: serverTimestamp() }));
  } else {
    const adminEmails = [...new Set([
      ...collectWorkspacePlatinumAdmins(active),
      ...active.flatMap((p) => p.adminEmails || [p.ownerEmail]),
    ].map(normalizeEmail).filter(Boolean))].slice(0, 30);
    const viewerEmails = computeViewerEmailsForProfile(actorEmail, active, adminEmails, []);
    await commitWriteQueued(
      setDoc(ref, {
        ownerId: uid,
        sourceProjectId: source.id,
        adminEmails,
        viewerEmails,
        email: actorEmail,
        displayName: String(fallbackName || displayName || actorEmail.split('@')[0]).slice(0, 100),
        photoUrl: cleanPhoto,
        role: 'EDITOR',
        adminTier: 'NORMAL',
        userCode: '',
        irataLevel: '',
        irataRenewalDate: '',
        gwoCert: '',
        gwoRenewalDate: '',
        driverLicense: '',
        contractEndDate: '',
        projectAssignments: [],
        notes: '',
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  }
}

export async function updateOwnWorkerCertificationsAndLicense(
  existingProfile,
  { irataLevel = '', irataRenewalDate = '', gwoCert = '', gwoRenewalDate = '', driverLicense = '' },
  memberProjects,
  fallbackName
) {
  const { uid, email: actorEmail, displayName, photoURL } = requireUser();
  const patch = {
    irataLevel: String(irataLevel || '').trim().slice(0, 40),
    irataRenewalDate: String(irataRenewalDate || '').trim().slice(0, 32),
    gwoCert: String(gwoCert || '').trim().slice(0, 80),
    gwoRenewalDate: String(gwoRenewalDate || '').trim().slice(0, 32),
    driverLicense: String(driverLicense || '').trim().slice(0, 40),
    updatedAt: serverTimestamp(),
  };
  if (existingProfile?.id) {
    await commitWriteQueued(updateDoc(doc(db, 'workerProfiles', existingProfile.id), patch));
    return;
  }
  const docId = workerProfileDocId(actorEmail);
  const ref = doc(db, 'workerProfiles', docId);
  const snap = await getDocCacheFirst(ref);
  if (snap?.exists?.() === true) {
    await commitWriteQueued(updateDoc(ref, patch));
    return;
  }
  const active = (memberProjects || []).filter((p) => !p.deleted);
  const source = active[0];
  if (!source) throw new Error('Debes participar en un proyecto o tener ficha creada para guardar tus certificaciones.');
  const adminEmails = [
    ...new Set(
      [
        ...collectWorkspacePlatinumAdmins(active),
        ...active.flatMap((p) => p.adminEmails || [p.ownerEmail]),
      ]
        .map(normalizeEmail)
        .filter(Boolean)
    ),
  ].slice(0, 30);
  const viewerEmails = computeViewerEmailsForProfile(actorEmail, active, adminEmails, []);
  const rawRole = roleForProject(source, actorEmail, uid);
  const selfRole = rawRole === 'OWNER' || rawRole === 'ADMIN' ? 'EDITOR' : rawRole;
  await commitWriteQueued(
    setDoc(ref, {
      ownerId: uid,
      sourceProjectId: source.id,
      adminEmails,
      viewerEmails,
      email: actorEmail,
      displayName: String(fallbackName || displayName || actorEmail.split('@')[0]).slice(0, 100),
      photoUrl: String(photoURL || '').trim().slice(0, 500),
      role: selfRole,
      adminTier: 'NORMAL',
      userCode: '',
      ...patch,
      contractEndDate: '',
      projectAssignments: [],
      notes: '',
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
}

export async function deleteWorkerProfile(profileId) {
  requireUser();
  await commitWriteQueued(deleteDoc(doc(db, 'workerProfiles', profileId)));
}

export function observeBackups(uid, onData, onError) {
  if (!uid) return () => {};
  return onSnapshot(
    collection(db, 'users', uid, 'backups'),
    (snap) => {
      const list = snap.docs.map((d) => ({ id: d.id, ...d.data() }));
      list.sort((a, b) => (b.createdAtMillis || 0) - (a.createdAtMillis || 0));
      onData(list);
    },
    (err) => onError?.(err)
  );
}

export async function collectLiveBackupBundle(projects, includeLargePhotos = true) {
  const { email } = requireUser();
  const activeProjects = (projects || []).filter((p) => !p.deleted);
  const tasksByProject = {};
  const attendanceByProject = {};
  const crewsByProject = {};

  for (const proj of activeProjects) {
    const tSnap = await getDocs(
      query(collection(db, 'projects', proj.id, 'tasks'), where('memberEmails', 'array-contains', email))
    );
    tasksByProject[proj.id] = tSnap.docs.map((d) => ({ id: d.id, ...d.data() }));

    try {
      const aSnap = await getDocs(
        query(collection(db, 'projects', proj.id, 'attendance'), where('memberEmails', 'array-contains', email))
      );
      attendanceByProject[proj.id] = aSnap.docs.map((d) => ({ id: d.id, ...d.data() }));
    } catch {
      attendanceByProject[proj.id] = [];
    }

    try {
      const cSnap = await getDocs(
        query(collection(db, 'projects', proj.id, 'crews'), where('memberEmails', 'array-contains', email))
      );
      crewsByProject[proj.id] = cSnap.docs.map((d) => ({ id: d.id, ...d.data() }));
    } catch {
      crewsByProject[proj.id] = [];
    }
  }

  const workersMap = new Map();
  try {
    const ownW = await getDocs(query(collection(db, 'workerProfiles'), where('email', '==', email)));
    ownW.docs.forEach((d) => workersMap.set(normalizeEmail(d.data().email), { id: d.id, ...d.data() }));
  } catch {}
  try {
    const viewW = await getDocs(query(collection(db, 'workerProfiles'), where('viewerEmails', 'array-contains', email)));
    viewW.docs.forEach((d) => workersMap.set(normalizeEmail(d.data().email), { id: d.id, ...d.data() }));
  } catch {}
  try {
    const admW = await getDocs(query(collection(db, 'workerProfiles'), where('adminEmails', 'array-contains', email)));
    admW.docs.forEach((d) => workersMap.set(normalizeEmail(d.data().email), { id: d.id, ...d.data() }));
  } catch {}

  return buildPortableBackupBundle({
    projects: activeProjects,
    tasksByProject,
    attendanceByProject,
    crewsByProject,
    workerProfiles: [...workersMap.values()],
    exportedByEmail: email,
    includeLargePhotos,
  });
}

export async function createCloudBackup(triggerType, projects) {
  const { uid } = requireUser();
  const bundle = await collectLiveBackupBundle(projects, false);
  const nowMillis = Date.now();
  const dt = new Date(nowMillis);
  const pad = (n) => String(n).padStart(2, '0');
  const label = `${triggerType === 'AUTO_24H' ? 'Auto 24h' : 'Manual'} · ${pad(dt.getDate())}/${pad(dt.getMonth() + 1)}/${dt.getFullYear()} ${pad(dt.getHours())}:${pad(dt.getMinutes())}`;
  const summary = summarizeBackupBundle(bundle);
  const backupRef = doc(collection(db, 'users', uid, 'backups'));

  const headBatch = writeBatch(db);
  headBatch.set(backupRef, {
    userId: uid,
    triggerType: triggerType === 'AUTO_24H' ? 'AUTO_24H' : 'MANUAL',
    createdAtMillis: nowMillis,
    projectCount: Math.min(500, summary.projectCount),
    taskCount: Math.min(10000, summary.taskCount),
    label: label.slice(0, 120),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });

  const snapPayloads = bundle.projects.map((entry, idx) => ({
    projId: entry.originalProjectId,
    data: {
      userId: uid,
      ...buildFirestoreSnapshotPayload(entry, idx === 0 ? bundle.workerProfiles : []),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    },
  }));

  snapPayloads.slice(0, 350).forEach((sp) => {
    headBatch.set(doc(db, 'users', uid, 'backups', backupRef.id, 'snapshots', sp.projId), sp.data);
  });
  await headBatch.commit();

  for (let i = 350; i < snapPayloads.length; i += 350) {
    const chunk = snapPayloads.slice(i, i + 350);
    const extraBatch = writeBatch(db);
    chunk.forEach((sp) => {
      extraBatch.set(doc(db, 'users', uid, 'backups', backupRef.id, 'snapshots', sp.projId), sp.data);
    });
    await extraBatch.commit();
  }

  return backupRef.id;
}

export async function loadCloudBackupBundle(backupId) {
  const { uid, email } = requireUser();
  const backupRef = doc(db, 'users', uid, 'backups', backupId);
  const headSnap = await getDoc(backupRef);
  const createdAtMillis = headSnap.data()?.createdAtMillis || Date.now();
  const snaps = await getDocs(collection(db, 'users', uid, 'backups', backupId, 'snapshots'));

  const projects = [];
  const workersMap = new Map();
  for (const sDoc of snaps.docs) {
    const sData = sDoc.data() || {};
    const parsed = parseFirestoreSnapshot(sData.originalProjectId || sDoc.id, sData.projectData || {}, sData.tasksData || []);
    projects.push(...parsed.projects);
    parsed.workerProfiles.forEach((w) => workersMap.set(normalizeEmail(w.email), w));
  }
  return {
    format: 'avance_wtg_backup',
    version: 1,
    exportedAtMillis: createdAtMillis,
    exportedByEmail: email,
    projects,
    workerProfiles: [...workersMap.values()],
  };
}

export async function restoreBackupBundle(bundle, mode = 'RESTORE_IN_PLACE') {
  const { uid, email, displayName, photoURL } = requireUser();
  const actorName = String(displayName || email.split('@')[0]).slice(0, 100);
  const ownerProfile = {
    email,
    displayName: actorName,
    photoUrl: String(photoURL || '').slice(0, 500),
    role: 'OWNER',
  };

  let restoredProjects = 0;
  let restoredTasks = 0;
  let restoredAttendance = 0;
  let restoredCrews = 0;
  let restoredWorkers = 0;
  let firstAdminProjId = null;
  let firstAdminList = [email];

  for (const entry of bundle.projects || []) {
    let existingSnap = null;
    if (mode === 'RESTORE_IN_PLACE' && isValidFirestoreId(entry.originalProjectId)) {
      try {
        const s = await getDoc(doc(db, 'projects', entry.originalProjectId));
        existingSnap = s;
      } catch {
        existingSnap = null;
      }
    }

    const existingObj = existingSnap?.exists() ? { id: existingSnap.id, ...existingSnap.data() } : null;
    const canUpdateInPlace = !!existingObj && isProjectAdmin(existingObj, email, uid);

    let targetProjRef;
    if (mode === 'RESTORE_AS_COPIES') {
      targetProjRef = doc(collection(db, 'projects'));
    } else if (existingSnap && !existingSnap.exists()) {
      targetProjRef = doc(db, 'projects', entry.originalProjectId);
    } else if (canUpdateInPlace) {
      targetProjRef = existingSnap.ref;
    } else {
      targetProjRef = doc(collection(db, 'projects'));
    }
    const creatingNew = !existingObj || !canUpdateInPlace;

    const members = !creatingNew ? [...new Set([...(existingObj.memberEmails || []), email])].slice(0, 30) : [email];
    const editors = !creatingNew ? [...new Set([...(existingObj.editorEmails || []), email])].slice(0, 30) : [email];
    const bodegueros = !creatingNew ? [...new Set(existingObj.bodegueroEmails || [])].slice(0, 30) : [];
    const supervisors = !creatingNew ? [...new Set(existingObj.supervisorEmails || [])].slice(0, 30) : [];
    const admins = !creatingNew ? [...new Set([...(existingObj.adminEmails || [existingObj.ownerEmail]), email])].slice(0, 30) : [email];
    const isApproverAdmin = creatingNew || (!!existingObj && adminTierForEmail(existingObj, email) !== 'CORPORATE');
    const ownerId = !creatingNew ? existingObj.ownerId || uid : uid;
    const ownerEmail = !creatingNew ? existingObj.ownerEmail || email : email;

    if (!firstAdminProjId) {
      firstAdminProjId = targetProjRef.id;
      firstAdminList = admins;
    }

    const summary = computeProjectSummary(entry.tasks || [], entry.projectType);
    const restoredName =
      mode === 'RESTORE_AS_COPIES' && !entry.name.endsWith('(Copia)')
        ? `${entry.name.slice(0, 71)} (Copia)`
        : entry.name.slice(0, 80);

    const childOps = [];

    for (const task of (entry.tasks || []).slice(0, 500)) {
      const useTaskId = !creatingNew && isValidFirestoreId(task.taskId);
      const tRef = useTaskId
        ? doc(db, 'projects', targetProjRef.id, 'tasks', task.taskId)
        : doc(collection(db, 'projects', targetProjRef.id, 'tasks'));
      let existingTask = null;
      if (useTaskId) {
        try {
          existingTask = await getDoc(tRef);
        } catch {
          existingTask = null;
        }
      }
      const cleanStages = normalizeStagesForSave(
        (task.stages || []).slice(0, 30).map((st, sIdx) => ({
          stageId: String(st.stageId || `st_${sIdx}`).slice(0, 64),
          name: String(st.name || 'Etapa').slice(0, 80),
          completed: !!st.completed,
          completedDate: st.completed ? String(st.completedDate || '').trim().slice(0, 32) : '',
          plannedDate: st.plannedDate || '',
          workDays: Array.isArray(st.workDays) ? st.workDays : [],
          calibratedPercent: normalizeOptionalPercent(st.calibratedPercent),
        }))
      );
      const cleanPreRepair = normalizeStageWorkDays(task.preRepairWorkDays || []);
      const cleanTaskCal = normalizeOptionalPercent(task.calibratedProgressPercent);
      if (!existingTask || !existingTask.exists()) {
        childOps.push((batch) => {
          const payload = {
            ownerId,
            projectId: targetProjRef.id,
            memberEmails: members,
            editorEmails: editors,
            adminEmails: admins,
            title: String(task.title || 'WTG').slice(0, 100),
            subtitle: String(task.subtitle || '').slice(0, 100),
            sortOrder: Math.max(0, Math.min(1000000, Number(task.sortOrder || 0))),
            progressPercent: Math.max(0, Math.min(100, Number(task.progressPercent || 0))),
            stages: cleanStages,
            firstPartDate: String(task.firstPartDate || '').slice(0, 32),
            secondPartDate: String(task.secondPartDate || '').slice(0, 32),
            hoistResult: task.hoistResult || '',
            observation: String(task.observation || '').slice(0, 150),
            deleted: false,
            deletedAtMillis: 0,
            deletedByEmail: '',
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          };
          if (cleanPreRepair.length > 0) payload.preRepairWorkDays = cleanPreRepair;
          if (cleanTaskCal != null) payload.calibratedProgressPercent = cleanTaskCal;
          if (bodegueros.length) payload.bodegueroEmails = bodegueros;
          if (supervisors.length) payload.supervisorEmails = supervisors;
          batch.set(tRef, payload);
        });
      } else {
        childOps.push((batch) => {
          batch.update(tRef, {
            title: String(task.title || 'WTG').slice(0, 100),
            subtitle: String(task.subtitle || '').slice(0, 100),
            sortOrder: Math.max(0, Math.min(1000000, Number(task.sortOrder || 0))),
            progressPercent: Math.max(0, Math.min(100, Number(task.progressPercent || 0))),
            stages: cleanStages,
            preRepairWorkDays: cleanPreRepair,
            calibratedProgressPercent: cleanTaskCal != null ? cleanTaskCal : deleteField(),
            firstPartDate: String(task.firstPartDate || '').slice(0, 32),
            secondPartDate: String(task.secondPartDate || '').slice(0, 32),
            hoistResult: task.hoistResult || '',
            observation: String(task.observation || '').slice(0, 150),
            deleted: false,
            deletedAtMillis: 0,
            deletedByEmail: '',
            updatedAt: serverTimestamp(),
          });
        });
      }
      restoredTasks++;
    }

    for (const rec of entry.attendance || []) {
      const targetEmail = normalizeEmail(rec.userEmail) || email;
      const docId = !creatingNew && isValidFirestoreId(rec.recordId)
        ? rec.recordId
        : attendanceDocId(targetEmail, rec.dateKey);
      const aRef = doc(db, 'projects', targetProjRef.id, 'attendance', docId);
      let existingAtt = null;
      if (!creatingNew) {
        try {
          existingAtt = await getDoc(aRef);
        } catch {
          existingAtt = null;
        }
      }
      const wt = rec.workType || 'PROYECTO';
      const mod = clampModalityForWorkType(wt, rec.modality);
      const place = wt === 'PROYECTO' ? restoredName : wt === 'CASA' ? 'En casa' : wt.charAt(0) + wt.slice(1).toLowerCase();
      const code =
        wt === 'OFICINA' ? '005' :
        wt === 'BODEGA' ? '002' :
        wt === 'VIAJE' ? '003' :
        wt === 'CURSO' ? '004' :
        wt === 'CONGRESO' ? '006' :
        wt === 'CASA' ? '001' :
        String(rec.projectCode || entry.code || '').slice(0, 30);

      if (!existingAtt || !existingAtt.exists()) {
        childOps.push((batch) => {
          const payload = {
            ownerId,
            userId: rec.userId || (targetEmail === email ? uid : attendanceMemberKeyId(targetEmail)),
            userEmail: targetEmail,
            userName: String(rec.userName || targetEmail.split('@')[0]).slice(0, 100),
            markedByEmail: rec.markedByEmail || email,
            markedByName: String(rec.markedByName || actorName).slice(0, 100),
            markedAtMillis: Math.max(0, Number(rec.markedAtMillis || 0)),
            projectId: targetProjRef.id,
            projectName: place.slice(0, 80),
            projectCode: code,
            workType: wt,
            modality: mod,
            memberEmails: members,
            editorEmails: editors,
            adminEmails: admins,
            dateKey: rec.dateKey,
            displayDate: rec.displayDate,
            monthKey: rec.monthKey,
            entryTime: rec.entryTime || '',
            lunchTime: rec.lunchTime || '',
            exitTime: rec.exitTime || '',
            holiday: wt === 'CASA' ? false : !!rec.holiday,
            manualTime: wt === 'CASA' ? false : !!rec.manualTime,
            note: String(rec.note || '').slice(0, 150),
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          };
          if (bodegueros.length) payload.bodegueroEmails = bodegueros;
          if (supervisors.length) payload.supervisorEmails = supervisors;
          if (typeof rec.entryLat === 'number') payload.entryLat = rec.entryLat;
          if (typeof rec.entryLon === 'number') payload.entryLon = rec.entryLon;
          if (typeof rec.exitLat === 'number') payload.exitLat = rec.exitLat;
          if (typeof rec.exitLon === 'number') payload.exitLon = rec.exitLon;
          batch.set(aRef, payload);
        });
        restoredAttendance++;
      } else if (isApproverAdmin) {
        childOps.push((batch) => {
          batch.update(aRef, {
            userName: String(rec.userName || targetEmail.split('@')[0]).slice(0, 100),
            markedByEmail: rec.markedByEmail || email,
            markedByName: String(rec.markedByName || actorName).slice(0, 100),
            markedAtMillis: Math.max(0, Number(rec.markedAtMillis || 0)),
            projectName: place.slice(0, 80),
            projectCode: code,
            workType: wt,
            modality: mod,
            dateKey: rec.dateKey,
            displayDate: rec.displayDate,
            monthKey: rec.monthKey,
            entryTime: rec.entryTime || '',
            lunchTime: rec.lunchTime || '',
            exitTime: rec.exitTime || '',
            holiday: wt === 'CASA' ? false : !!rec.holiday,
            manualTime: wt === 'CASA' ? false : !!rec.manualTime,
            note: String(rec.note || '').slice(0, 150),
            updatedAt: serverTimestamp(),
          });
        });
        restoredAttendance++;
      }
    }

    for (const crew of (entry.crews || []).slice(0, 50)) {
      if (!crew.name || !crew.members?.length) continue;
      const useCrewId = !creatingNew && isValidFirestoreId(crew.crewId);
      const cRef = useCrewId
        ? doc(db, 'projects', targetProjRef.id, 'crews', crew.crewId)
        : doc(collection(db, 'projects', targetProjRef.id, 'crews'));
      let existingCrew = null;
      if (useCrewId) {
        try {
          existingCrew = await getDoc(cRef);
        } catch {
          existingCrew = null;
        }
      }
      if (!existingCrew || !existingCrew.exists()) {
        childOps.push((batch) => {
          const payload = {
            ownerId,
            projectId: targetProjRef.id,
            name: String(crew.name).slice(0, 60),
            memberEmails: members,
            editorEmails: editors,
            adminEmails: admins,
            members: crew.members.slice(0, 100),
            createdByEmail: email,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          };
          if (bodegueros.length) payload.bodegueroEmails = bodegueros;
          if (supervisors.length) payload.supervisorEmails = supervisors;
          batch.set(cRef, payload);
        });
        restoredCrews++;
      }
    }

    const headBatch = writeBatch(db);
    if (creatingNew) {
      const payload = {
        ownerId,
        ownerEmail,
        name: restoredName,
        code: String(entry.code || '').slice(0, 30),
        siteName: String(entry.siteName || '').slice(0, 80),
        projectType: entry.projectType || 'POLIPASTO',
        displaced: !!entry.displaced,
        startDate: sanitizeIsoDateKey(entry.startDate),
        endDate: sanitizeIsoDateKey(entry.endDate),
        ...summary,
        memberEmails: members,
        editorEmails: editors,
        bodegueroEmails: bodegueros,
        supervisorEmails: supervisors,
        adminEmails: admins,
        adminTiers: { [ownerEmail]: 'PLATINUM' },
        memberProfiles: [ownerProfile],
        deleted: false,
        deletedAtMillis: 0,
        deletedByEmail: '',
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      };
      if (entry.reportManagerName) payload.reportManagerName = entry.reportManagerName;
      if (entry.reportRecipientEmail) payload.reportRecipientEmail = entry.reportRecipientEmail;
      if (entry.reportCcEmails) payload.reportCcEmails = entry.reportCcEmails;
      if (entry.attendanceExemptEmails?.length) {
        const filteredExempt = entry.attendanceExemptEmails.filter((e) => members.includes(normalizeEmail(e))).slice(0, 30);
        if (filteredExempt.length) payload.attendanceExemptEmails = filteredExempt;
      }
      if (entry.crewRoster?.length) payload.crewRoster = entry.crewRoster.slice(0, 60);
      if (entry.overtimePolicy) payload.overtimePolicy = entry.overtimePolicy;
      headBatch.set(targetProjRef, payload);
    } else {
      const updates = {
        name: restoredName,
        code: String(entry.code || '').slice(0, 30),
        siteName: String(entry.siteName || '').slice(0, 80),
        displaced: !!entry.displaced,
        startDate: sanitizeIsoDateKey(entry.startDate),
        endDate: sanitizeIsoDateKey(entry.endDate),
        ...summary,
        deleted: false,
        deletedAtMillis: 0,
        deletedByEmail: '',
        updatedAt: serverTimestamp(),
      };
      if (entry.reportManagerName) updates.reportManagerName = entry.reportManagerName;
      if (entry.reportRecipientEmail) updates.reportRecipientEmail = entry.reportRecipientEmail;
      if (entry.reportCcEmails) updates.reportCcEmails = entry.reportCcEmails;
      if (entry.attendanceExemptEmails?.length) {
        updates.attendanceExemptEmails = entry.attendanceExemptEmails.map(normalizeEmail).filter(Boolean).slice(0, 30);
      }
      if (entry.crewRoster?.length) updates.crewRoster = entry.crewRoster.slice(0, 60);
      if (entry.overtimePolicy) updates.overtimePolicy = entry.overtimePolicy;
      headBatch.update(targetProjRef, updates);
    }

    childOps.slice(0, 350).forEach((fn) => fn(headBatch));
    await headBatch.commit();

    for (let i = 350; i < childOps.length; i += 350) {
      const nextBatch = writeBatch(db);
      childOps.slice(i, i + 350).forEach((fn) => fn(nextBatch));
      await nextBatch.commit();
    }
    restoredProjects++;
  }

  if (firstAdminProjId && (bundle.workerProfiles || []).length > 0) {
    const mergedAdmins = [...new Set([...firstAdminList, email])].slice(0, 30);
    for (const wp of bundle.workerProfiles) {
      const cleanEmail = normalizeEmail(wp.email);
      if (!cleanEmail.includes('@')) continue;
      const wpRef = doc(db, 'workerProfiles', workerProfileDocId(cleanEmail));
      const cleanContractEndDate = sanitizeIsoDateKey(wp.contractEndDate);
      const cleanProjectAssignments = sanitizeProjectAssignmentsForSave(wp.projectAssignments);
      try {
        const snap = await getDoc(wpRef);
        if (!snap.exists()) {
          const viewerEmails = computeViewerEmailsForProfile(cleanEmail, [], mergedAdmins, []);
          await setDoc(wpRef, {
            ownerId: uid,
            sourceProjectId: firstAdminProjId,
            adminEmails: mergedAdmins,
            viewerEmails,
            email: cleanEmail,
            displayName: wp.displayName,
            photoUrl: wp.photoUrl || '',
            role: wp.role || 'EDITOR',
            adminTier: wp.adminTier || 'NORMAL',
            temporaryWarehouseKeeper: !!wp.temporaryWarehouseKeeper,
            userCode: String(wp.userCode || '').trim().slice(0, 30),
            irataLevel: wp.irataLevel || '',
            irataRenewalDate: wp.irataRenewalDate || '',
            gwoCert: wp.gwoCert || '',
            gwoRenewalDate: wp.gwoRenewalDate || '',
            driverLicense: wp.driverLicense || '',
            contractEndDate: cleanContractEndDate,
            projectAssignments: cleanProjectAssignments,
            notes: wp.notes || '',
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          });
          restoredWorkers++;
        } else {
          const existingAdmins = (snap.data()?.adminEmails || []).map(normalizeEmail);
          const existingViewers = (snap.data()?.viewerEmails || []).map(normalizeEmail);
          if (existingAdmins.includes(email)) {
            const nextAdmins = [...new Set([...existingAdmins, ...mergedAdmins])].slice(0, 30);
            const nextViewers = computeViewerEmailsForProfile(cleanEmail, [], nextAdmins, existingViewers);
            await updateDoc(wpRef, {
              sourceProjectId: firstAdminProjId,
              adminEmails: nextAdmins,
              viewerEmails: nextViewers,
              email: cleanEmail,
              displayName: wp.displayName,
              photoUrl: wp.photoUrl || '',
              role: wp.role || 'EDITOR',
              adminTier: wp.adminTier || 'NORMAL',
              temporaryWarehouseKeeper: !!wp.temporaryWarehouseKeeper,
              userCode: String(wp.userCode || '').trim().slice(0, 30),
              irataLevel: wp.irataLevel || '',
              irataRenewalDate: wp.irataRenewalDate || '',
              gwoCert: wp.gwoCert || '',
              gwoRenewalDate: wp.gwoRenewalDate || '',
              driverLicense: wp.driverLicense || '',
              contractEndDate: cleanContractEndDate,
              projectAssignments: cleanProjectAssignments,
              notes: wp.notes || '',
              updatedAt: serverTimestamp(),
            });
            restoredWorkers++;
          }
        }
      } catch {
        // Ignore worker profile without admin permission
      }
    }
  }

  return {
    projectCount: restoredProjects,
    taskCount: restoredTasks,
    attendanceCount: restoredAttendance,
    crewCount: restoredCrews,
    workerProfileCount: restoredWorkers,
  };
}

export async function restoreCloudBackup(backupId, mode = 'RESTORE_IN_PLACE') {
  const bundle = await loadCloudBackupBundle(backupId);
  return restoreBackupBundle(bundle, mode);
}

export async function deleteCloudBackup(backupId) {
  const { uid } = requireUser();
  const backupRef = doc(db, 'users', uid, 'backups', backupId);
  const snaps = await getDocs(collection(db, 'users', uid, 'backups', backupId, 'snapshots'));
  const batch = writeBatch(db);
  snaps.docs.forEach((d) => batch.delete(d.ref));
  batch.delete(backupRef);
  await batch.commit();
}

function roundQty2(val) {
  const num = Number(val);
  if (!Number.isFinite(num)) return 0;
  return Math.max(0, Math.min(1000000, Math.round(num * 100) / 100));
}

export function observeInventoryItems(onData, onError) {
  return onSnapshot(
    collection(db, 'inventoryItems'),
    { includeMetadataChanges: true },
    (snap) => {
      const items = snap.docs
        .map((d) => ({
          id: d.id,
          ...d.data(),
          _hasPendingWrites: !!d.metadata?.hasPendingWrites,
        }))
        .sort((a, b) => String(a.name || '').localeCompare(String(b.name || '')));
      onData(items);
    },
    (err) => {
      onError?.(err);
    }
  );
}

export function observeInventoryBrands(onData, onError) {
  return onSnapshot(
    collection(db, 'inventoryBrands'),
    { includeMetadataChanges: true },
    (snap) => {
      const brands = snap.docs
        .map((d) => ({ id: d.id, ...d.data() }))
        .sort((a, b) => String(a.name || '').localeCompare(String(b.name || '')));
      onData(brands);
    },
    (err) => {
      onError?.(err);
    }
  );
}

async function saveInventoryBrandInternal(brandName, uid, email) {
  const cleanBrand = String(brandName || '').trim().slice(0, 60);
  if (!cleanBrand) return;
  const nameLower = cleanBrand.toLowerCase();
  const slug = nameLower.replace(/[^a-z0-9_-]/g, '_').slice(0, 80) || 'brand';
  const ref = doc(db, 'inventoryBrands', `br_${slug}`);
  const snap = await getDocCacheFirst(ref);
  if (!snap?.exists?.()) {
    await commitWriteQueued(
      setDoc(ref, {
        ownerId: uid,
        name: cleanBrand,
        nameLower,
        createdByEmail: email,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  }
}

function resolveConditionForCategoryJs(rawCond, categoryId) {
  if (!inventoryCategorySupportsCondition(categoryId)) return '';
  return inventoryConditionMeta(rawCond, categoryId)?.id || 'BUENO';
}

function normalizeExpiryAlertDaysJs(raw) {
  const num = Number(raw);
  if (!Number.isFinite(num)) return 30;
  return Math.max(1, Math.min(365, Math.round(num)));
}

function normalizeControlReasonJs(raw) {
  const clean = String(raw || '').trim().toUpperCase();
  return ['STOCK', 'MAINTENANCE', 'BOTH'].includes(clean) ? clean : '';
}

export async function saveInventoryItem(item, actorName = '') {
  const { uid, email, displayName } = requireUser();
  const cleanName = String(item?.name || '').trim().slice(0, 80);
  if (!cleanName) throw new Error('El nombre del artículo es obligatorio.');
  const cleanCode = String(item?.code || '').trim().slice(0, 40);
  const catMeta = inventoryCategoryMeta(item?.category);
  const cleanQuantity = roundQty2(item?.quantity);
  const cleanUnit = inventoryUnitMeta(item?.unit).id;
  const cleanBrand = String(item?.brand || '').trim().slice(0, 60);
  const cleanArea = inventoryAreaMeta(item?.area).id;
  const cleanLocation = String(item?.location || '').trim().slice(0, 60);
  const cleanGroupName = String(item?.groupName || '').trim().slice(0, 80);
  const cleanCondition = resolveConditionForCategoryJs(item?.condition, catMeta.id);
  const cleanControlType = inventoryControlTypeMeta(item?.controlType).id;
  const cleanControlReason = normalizeControlReasonJs(item?.controlReason);
  const cleanMinStock = roundQty2(item?.minStock);
  const cleanMfgDate = sanitizeIsoDateKey(item?.manufacturingDate);
  const cleanExpDate = sanitizeIsoDateKey(item?.expiryDate);
  const cleanAlertDays = normalizeExpiryAlertDaysJs(item?.expiryAlertDays);
  const cleanPhotoUrl = String(item?.photoUrl || '').trim();
  if (cleanPhotoUrl.length > 450000) {
    throw new Error('La imagen seleccionada es demasiado pesada. Intenta con una foto más liviana.');
  }
  const cleanNotes = String(item?.notes || '').trim().slice(0, 200);
  const existingId = String(item?.id || '').trim();

  if (existingId && isValidFirestoreId(existingId)) {
    const ref = doc(db, 'inventoryItems', existingId);
    const snap = await getDocCacheFirst(ref);
    if (snap?.exists?.()) {
      const prev = snap.data() || {};
      await commitWriteQueued(
        updateDoc(ref, {
          ownerId: prev.ownerId || uid,
          name: cleanName,
          code: cleanCode,
          category: catMeta.id,
          quantity: cleanQuantity,
          unit: cleanUnit,
          brand: cleanBrand,
          area: cleanArea,
          location: cleanLocation,
          groupName: cleanGroupName,
          condition: cleanCondition,
          controlType: cleanControlType,
          controlReason: cleanControlReason,
          minStock: cleanMinStock,
          manufacturingDate: cleanMfgDate,
          expiryDate: cleanExpDate,
          expiryAlertDays: cleanAlertDays,
          photoUrl: cleanPhotoUrl,
          notes: cleanNotes,
          createdByEmail: prev.createdByEmail || email,
          updatedByEmail: email,
          createdAt: prev.createdAt || serverTimestamp(),
          updatedAt: serverTimestamp(),
        })
      );
      if (cleanBrand) saveInventoryBrandInternal(cleanBrand, uid, email).catch(() => {});
      return existingId;
    }
  }

  const ref = doc(collection(db, 'inventoryItems'));
  const batch = writeBatch(db);
  batch.set(ref, {
    ownerId: uid,
    name: cleanName,
    code: cleanCode,
    category: catMeta.id,
    quantity: cleanQuantity,
    unit: cleanUnit,
    brand: cleanBrand,
    area: cleanArea,
    location: cleanLocation,
    groupName: cleanGroupName,
    condition: cleanCondition,
    controlType: cleanControlType,
    controlReason: cleanControlReason,
    minStock: cleanMinStock,
    manufacturingDate: cleanMfgDate,
    expiryDate: cleanExpDate,
    expiryAlertDays: cleanAlertDays,
    photoUrl: cleanPhotoUrl,
    notes: cleanNotes,
    createdByEmail: email,
    updatedByEmail: email,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  if (cleanQuantity > 0) {
    const movRef = doc(db, 'inventoryMovements', makeSubId('mov'));
    batch.set(movRef, {
      ownerId: uid,
      movementType: 'INGRESO',
      inventoryItemId: ref.id,
      itemName: cleanName,
      itemCode: cleanCode,
      itemCategory: catMeta.id,
      unit: cleanUnit,
      brand: cleanBrand,
      quantity: cleanQuantity,
      destinationType: 'BODEGA',
      projectId: '',
      projectName: '',
      projectCode: '',
      destinationDetail: (cleanLocation || cleanArea).slice(0, 120),
      returnToTarget: '',
      previousCondition: '',
      newCondition: cleanCondition,
      relatedRequestId: '',
      notes: (cleanNotes || 'Ingreso inicial al catálogo de Bodega').slice(0, 240),
      performedByEmail: email,
      performedByName: String(actorName || displayName || email.split('@')[0] || '').trim().slice(0, 100),
      createdAtMillis: Date.now(),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  }
  await commitWriteQueued(batch.commit());
  if (cleanBrand) saveInventoryBrandInternal(cleanBrand, uid, email).catch(() => {});
  return ref.id;
}

export async function updateInventoryItemQuantity(itemId, nextQuantity) {
  const { email } = requireUser();
  const cleanId = String(itemId || '').trim();
  if (!isValidFirestoreId(cleanId)) throw new Error('ID de artículo inválido.');
  const cleanQuantity = roundQty2(nextQuantity);
  const ref = doc(db, 'inventoryItems', cleanId);
  const snap = await getDocCacheFirst(ref);
  if (!snap?.exists?.()) throw new Error('Artículo no encontrado en inventario.');
  const prev = snap.data() || {};
  await commitWriteQueued(
    updateDoc(ref, {
      ownerId: prev.ownerId,
      name: prev.name,
      code: prev.code || '',
      category: prev.category,
      quantity: cleanQuantity,
      unit: inventoryUnitMeta(prev.unit).id,
      brand: prev.brand || '',
      area: inventoryAreaMeta(prev.area).id,
      location: String(prev.location || '').trim().slice(0, 60),
      groupName: String(prev.groupName || '').trim().slice(0, 80),
      condition: resolveConditionForCategoryJs(prev.condition, prev.category),
      controlType: inventoryControlTypeMeta(prev.controlType).id,
      controlReason: normalizeControlReasonJs(prev.controlReason),
      minStock: roundQty2(prev.minStock),
      manufacturingDate: sanitizeIsoDateKey(prev.manufacturingDate),
      expiryDate: sanitizeIsoDateKey(prev.expiryDate),
      expiryAlertDays: normalizeExpiryAlertDaysJs(prev.expiryAlertDays),
      photoUrl: prev.photoUrl || '',
      notes: prev.notes || '',
      createdByEmail: prev.createdByEmail,
      updatedByEmail: email,
      createdAt: prev.createdAt,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function deleteInventoryItem(itemId) {
  requireUser();
  const cleanId = String(itemId || '').trim();
  if (!isValidFirestoreId(cleanId)) throw new Error('ID de artículo inválido.');
  await commitWriteQueued(deleteDoc(doc(db, 'inventoryItems', cleanId)));
}

export function observeInventoryMovements(onData, onError) {
  return onSnapshot(
    collection(db, 'inventoryMovements'),
    { includeMetadataChanges: true },
    (snap) => {
      const list = snap.docs
        .map((d) => ({
          id: d.id,
          ...d.data(),
          _hasPendingWrites: !!d.metadata?.hasPendingWrites,
        }))
        .sort((a, b) => (Number(b.createdAtMillis) || 0) - (Number(a.createdAtMillis) || 0))
        .slice(0, 300);
      onData(list);
    },
    (err) => {
      onError?.(err);
    }
  );
}

export function observeInventoryRequests(emailLower, includeAllWarehouse, onData, onError) {
  const clean = normalizeEmail(emailLower);
  if (!clean) {
    onData([]);
    return () => {};
  }
  const ownMap = new Map();
  const memberMap = new Map();
  const allMap = new Map();
  let ownSettled = false;
  let memberSettled = false;
  let allSettled = !includeAllWarehouse;
  const emit = () => {
    if (!ownSettled || !memberSettled || !allSettled) return;
    const merged = new Map([...allMap, ...memberMap, ...ownMap]);
    const list = [...merged.values()].sort(
      (a, b) => (Number(b.requestedAtMillis) || 0) - (Number(a.requestedAtMillis) || 0)
    );
    onData(list);
  };

  const unsubOwn = onSnapshot(
    query(collection(db, 'inventoryRequests'), where('requesterEmail', '==', clean)),
    { includeMetadataChanges: true },
    (snap) => {
      ownMap.clear();
      snap.docs.forEach((d) =>
        ownMap.set(d.id, { id: d.id, ...d.data(), _hasPendingWrites: !!d.metadata?.hasPendingWrites })
      );
      ownSettled = true;
      emit();
    },
    (err) => {
      ownSettled = true;
      emit();
      onError?.(err);
    }
  );

  const unsubMember = onSnapshot(
    query(collection(db, 'inventoryRequests'), where('memberEmails', 'array-contains', clean)),
    { includeMetadataChanges: true },
    (snap) => {
      memberMap.clear();
      snap.docs.forEach((d) =>
        memberMap.set(d.id, { id: d.id, ...d.data(), _hasPendingWrites: !!d.metadata?.hasPendingWrites })
      );
      memberSettled = true;
      emit();
    },
    (err) => {
      memberSettled = true;
      emit();
      onError?.(err);
    }
  );

  let unsubAll = () => {};
  if (includeAllWarehouse) {
    unsubAll = onSnapshot(
      collection(db, 'inventoryRequests'),
      { includeMetadataChanges: true },
      (snap) => {
        allMap.clear();
        snap.docs.forEach((d) =>
          allMap.set(d.id, { id: d.id, ...d.data(), _hasPendingWrites: !!d.metadata?.hasPendingWrites })
        );
        allSettled = true;
        emit();
      },
      (err) => {
        allSettled = true;
        emit();
        onError?.(err);
      }
    );
  }

  return () => {
    unsubOwn();
    unsubMember();
    unsubAll();
  };
}

function buildProjectInventoryPayloadJs({
  uid,
  project,
  invId,
  name,
  code,
  category,
  quantity,
  unit,
  brand,
  photoUrl,
  condition,
  controlType,
  controlReason,
  manufacturingDate,
  expiryDate,
  expiryAlertDays,
  notes,
  movementId,
  actorEmail,
  originType = 'BODEGA_DESPACHO',
  documentRef = '',
  supplierName = '',
  reconciledWithWarehouse = true,
  existingOwnerId = '',
  includeCreatedAt = true,
}) {
  const catMeta = inventoryCategoryMeta(category);
  const unitMeta = inventoryUnitMeta(unit);
  const originMeta = projectInventoryOriginMeta(originType);
  const payload = {
    ownerId: existingOwnerId || project.ownerId || uid,
    projectId: project.id,
    projectName: String(project.name || '').trim().slice(0, 120) || 'Proyecto',
    projectCode: String(project.code || '').trim().slice(0, 30),
    inventoryItemId: invId,
    name: String(name || '').trim().slice(0, 80),
    code: String(code || '').trim().slice(0, 40),
    category: catMeta.id,
    quantity: roundQty2(quantity),
    unit: unitMeta.id,
    brand: String(brand || '').trim().slice(0, 60),
    photoUrl: String(photoUrl || '').trim().slice(0, 450000),
    condition: resolveConditionForCategoryJs(condition, catMeta.id),
    controlType: inventoryControlTypeMeta(controlType).id,
    controlReason: normalizeControlReasonJs(controlReason),
    manufacturingDate: sanitizeIsoDateKey(manufacturingDate),
    expiryDate: sanitizeIsoDateKey(expiryDate),
    expiryAlertDays: normalizeExpiryAlertDaysJs(expiryAlertDays),
    notes: String(notes || '').trim().slice(0, 200),
    originType: originMeta.id,
    documentRef: String(documentRef || '').trim().slice(0, 80),
    supplierName: String(supplierName || '').trim().slice(0, 100),
    reconciledWithWarehouse: !!reconciledWithWarehouse,
    memberEmails: (project.memberEmails && project.memberEmails.length ? project.memberEmails : [actorEmail]).slice(0, 30),
    editorEmails: (project.editorEmails && project.editorEmails.length ? project.editorEmails : [actorEmail]).slice(0, 30),
    bodegueroEmails: project.bodegueroEmails || [],
    supervisorEmails: project.supervisorEmails || [],
    adminEmails: resolvedAdminEmails(project),
    lastMovementId: String(movementId || '').slice(0, 128),
    updatedByEmail: actorEmail.slice(0, 120),
    updatedAt: serverTimestamp(),
  };
  if (includeCreatedAt) {
    payload.createdAt = serverTimestamp();
  }
  return payload;
}

export async function registerWarehouseIngreso({
  item,
  addQuantity,
  newCondition = null,
  reason = 'COMPRA',
  documentRef = '',
  counterparty = '',
  notes = '',
  actorName = '',
}) {
  const { uid, email, displayName } = requireUser();
  if (!item?.id || !isValidFirestoreId(item.id)) throw new Error('Ítem inválido.');
  const cleanAdd = roundQty2(addQuantity);
  if (!(cleanAdd > 0)) throw new Error('La cantidad de ingreso debe ser mayor a cero.');

  const ref = doc(db, 'inventoryItems', item.id);
  const snap = await getDocCacheFirst(ref);
  const prev = snap?.exists?.() ? snap.data() || {} : item;
  const catId = inventoryCategoryMeta(prev.category || item.category).id;
  const baseQty = Math.max(0, Number(prev.quantity ?? item.quantity) || 0);
  const nextQty = roundQty2(baseQty + cleanAdd);
  const prevCond = resolveConditionForCategoryJs(prev.condition || item.condition, catId);
  const nextCond = resolveConditionForCategoryJs(newCondition ?? prevCond, catId);
  const cleanActorName = String(actorName || displayName || email.split('@')[0] || '').trim().slice(0, 100);
  const validReasons = ['COMPRA', 'DEVOLUCION_PROYECTO', 'CONTEO_INICIAL', 'AJUSTE_TRASPASO'];
  const cleanReason = validReasons.includes(String(reason || '').toUpperCase())
    ? String(reason || '').toUpperCase()
    : 'COMPRA';

  const movRef = doc(db, 'inventoryMovements', makeSubId('mov'));
  const batch = writeBatch(db);
  batch.update(ref, {
    ownerId: prev.ownerId || uid,
    name: prev.name || item.name,
    code: prev.code || item.code || '',
    category: catId,
    quantity: nextQty,
    unit: inventoryUnitMeta(prev.unit || item.unit).id,
    brand: prev.brand || item.brand || '',
    area: inventoryAreaMeta(prev.area || item.area).id,
    location: String(prev.location || item.location || '').trim().slice(0, 60),
    groupName: String(prev.groupName || item.groupName || '').trim().slice(0, 80),
    condition: nextCond,
    controlType: inventoryControlTypeMeta(prev.controlType || item.controlType).id,
    controlReason: normalizeControlReasonJs(prev.controlReason || item.controlReason),
    minStock: roundQty2(prev.minStock ?? item.minStock),
    manufacturingDate: sanitizeIsoDateKey(prev.manufacturingDate || item.manufacturingDate),
    expiryDate: sanitizeIsoDateKey(prev.expiryDate || item.expiryDate),
    expiryAlertDays: normalizeExpiryAlertDaysJs(prev.expiryAlertDays ?? item.expiryAlertDays),
    photoUrl: prev.photoUrl || item.photoUrl || '',
    notes: prev.notes || item.notes || '',
    createdByEmail: prev.createdByEmail || email,
    updatedByEmail: email,
    createdAt: prev.createdAt || serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  batch.set(movRef, {
    ownerId: uid,
    movementType: 'INGRESO',
    movementReason: cleanReason,
    originType: 'BODEGA_CENTRAL',
    affectWarehouseStock: true,
    documentRef: String(documentRef || '').trim().slice(0, 80),
    counterparty: String(counterparty || '').trim().slice(0, 100),
    inventoryItemId: item.id,
    itemName: String(prev.name || item.name || '').trim().slice(0, 80),
    itemCode: String(prev.code || item.code || '').trim().slice(0, 40),
    itemCategory: catId,
    unit: inventoryUnitMeta(prev.unit || item.unit).id,
    brand: String(prev.brand || item.brand || '').trim().slice(0, 60),
    quantity: cleanAdd,
    destinationType: 'BODEGA',
    projectId: '',
    projectName: '',
    projectCode: '',
    destinationDetail: inventoryAreaMeta(prev.area || item.area).id,
    returnToTarget: '',
    previousCondition: prevCond,
    newCondition: nextCond,
    relatedRequestId: '',
    notes: String(notes || 'Reposición de stock en Bodega').trim().slice(0, 240),
    performedByEmail: email,
    performedByName: cleanActorName,
    createdAtMillis: Date.now(),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  await commitWriteQueued(batch.commit());
}

export async function registerWarehouseEgreso({
  item,
  project = null,
  destinationType = 'PROYECTO',
  destinationDetail = '',
  outQuantity,
  reason = '',
  documentRef = '',
  counterparty = '',
  notes = '',
  actorName = '',
}) {
  const { uid, email, displayName } = requireUser();
  if (!item?.id || !isValidFirestoreId(item.id)) throw new Error('Ítem inválido.');
  const cleanOut = roundQty2(outQuantity);
  if (!(cleanOut > 0)) throw new Error('La cantidad de egreso debe ser mayor a cero.');
  const cleanDestType = destinationType === 'OTRO' ? 'OTRO' : 'PROYECTO';
  if (cleanDestType === 'PROYECTO' && !project?.id) {
    throw new Error('Selecciona el proyecto destino del egreso.');
  }
  const validReasons = ['DESPACHO_PROYECTO', 'VENTA', 'DEVOLUCION_PROVEEDOR', 'BAJA_MERMA', 'OTRO'];
  const fallbackReason = cleanDestType === 'PROYECTO' ? 'DESPACHO_PROYECTO' : 'OTRO';
  const cleanReason = validReasons.includes(String(reason || '').toUpperCase())
    ? String(reason || '').toUpperCase()
    : fallbackReason;

  const ref = doc(db, 'inventoryItems', item.id);
  const snap = await getDocCacheFirst(ref);
  const prev = snap?.exists?.() ? snap.data() || {} : item;
  const currentQty = Math.max(0, Number(prev.quantity ?? item.quantity) || 0);
  if (cleanOut > currentQty + 1e-6) {
    throw new Error(`Stock insuficiente en Bodega (disponible: ${currentQty}).`);
  }
  const nextBodegaQty = roundQty2(Math.max(0, currentQty - cleanOut));
  const catId = inventoryCategoryMeta(prev.category || item.category).id;
  const unitId = inventoryUnitMeta(prev.unit || item.unit).id;
  const cleanCond = resolveConditionForCategoryJs(prev.condition || item.condition, catId);
  const cleanActorName = String(actorName || displayName || email.split('@')[0] || '').trim().slice(0, 100);
  const movId = makeSubId('mov');
  const movRef = doc(db, 'inventoryMovements', movId);

  const batch = writeBatch(db);
  batch.update(ref, {
    ownerId: prev.ownerId || uid,
    name: prev.name || item.name,
    code: prev.code || item.code || '',
    category: catId,
    quantity: nextBodegaQty,
    unit: unitId,
    brand: prev.brand || item.brand || '',
    area: inventoryAreaMeta(prev.area || item.area).id,
    location: String(prev.location || item.location || '').trim().slice(0, 60),
    groupName: String(prev.groupName || item.groupName || '').trim().slice(0, 80),
    condition: cleanCond,
    controlType: inventoryControlTypeMeta(prev.controlType || item.controlType).id,
    controlReason: normalizeControlReasonJs(prev.controlReason || item.controlReason),
    minStock: roundQty2(prev.minStock ?? item.minStock),
    manufacturingDate: sanitizeIsoDateKey(prev.manufacturingDate || item.manufacturingDate),
    expiryDate: sanitizeIsoDateKey(prev.expiryDate || item.expiryDate),
    expiryAlertDays: normalizeExpiryAlertDaysJs(prev.expiryAlertDays ?? item.expiryAlertDays),
    photoUrl: prev.photoUrl || item.photoUrl || '',
    notes: prev.notes || item.notes || '',
    createdByEmail: prev.createdByEmail || email,
    updatedByEmail: email,
    createdAt: prev.createdAt || serverTimestamp(),
    updatedAt: serverTimestamp(),
  });

  if (cleanDestType === 'PROYECTO' && project?.id) {
    const projInvRef = doc(db, 'projects', project.id, 'projectInventory', item.id);
    const projSnap = await getDocCacheFirst(projInvRef);
    const existingProjQty = projSnap?.exists?.() ? Math.max(0, Number(projSnap.data()?.quantity) || 0) : 0;
    const payload = buildProjectInventoryPayloadJs({
      uid,
      project,
      invId: item.id,
      name: prev.name || item.name,
      code: prev.code || item.code || '',
      category: catId,
      quantity: roundQty2(existingProjQty + cleanOut),
      unit: unitId,
      brand: prev.brand || item.brand || '',
      photoUrl: prev.photoUrl || item.photoUrl || '',
      condition: cleanCond,
      controlType: prev.controlType || item.controlType,
      controlReason: prev.controlReason || item.controlReason,
      manufacturingDate: prev.manufacturingDate || item.manufacturingDate,
      expiryDate: prev.expiryDate || item.expiryDate,
      expiryAlertDays: prev.expiryAlertDays ?? item.expiryAlertDays,
      notes: notes || prev.notes || item.notes || '',
      movementId: movId,
      actorEmail: email,
      originType: 'BODEGA_DESPACHO',
      documentRef,
      supplierName: counterparty,
      reconciledWithWarehouse: true,
      existingOwnerId: projSnap?.data()?.ownerId || '',
      includeCreatedAt: projSnap?.exists?.() !== true,
    });
    if (projSnap?.exists?.()) {
      batch.update(projInvRef, payload);
    } else {
      batch.set(projInvRef, payload);
    }
  }

  batch.set(movRef, {
    ownerId: uid,
    movementType: 'EGRESO',
    movementReason: cleanReason,
    originType: 'BODEGA_CENTRAL',
    affectWarehouseStock: true,
    documentRef: String(documentRef || '').trim().slice(0, 80),
    counterparty: String(counterparty || '').trim().slice(0, 100),
    inventoryItemId: item.id,
    itemName: String(prev.name || item.name || '').trim().slice(0, 80),
    itemCode: String(prev.code || item.code || '').trim().slice(0, 40),
    itemCategory: catId,
    unit: unitId,
    brand: String(prev.brand || item.brand || '').trim().slice(0, 60),
    quantity: cleanOut,
    destinationType: cleanDestType,
    projectId: cleanDestType === 'PROYECTO' ? project.id : '',
    projectName: cleanDestType === 'PROYECTO' ? String(project.name || '').trim().slice(0, 120) : '',
    projectCode: cleanDestType === 'PROYECTO' ? String(project.code || '').trim().slice(0, 30) : '',
    destinationDetail:
      cleanDestType === 'PROYECTO'
        ? String(project.name || '').trim().slice(0, 120)
        : String(destinationDetail || counterparty || 'Otro destino').trim().slice(0, 120),
    returnToTarget: '',
    previousCondition: cleanCond,
    newCondition: cleanCond,
    relatedRequestId: '',
    notes: String(notes || '').trim().slice(0, 240),
    performedByEmail: email,
    performedByName: cleanActorName,
    createdAtMillis: Date.now(),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  await commitWriteQueued(batch.commit());
}

export async function registerDirectProjectInventoryEntry({
  project,
  catalogItem = null,
  name = '',
  code = '',
  category = 'CONSUMIBLES',
  quantity,
  unit = 'Unid',
  brand = '',
  condition = '',
  originType = 'BODEGA_SIN_DESCUENTO',
  documentRef = '',
  supplierName = '',
  notes = '',
  actorName = '',
}) {
  const { uid, email, displayName } = requireUser();
  if (!project?.id) throw new Error('Selecciona un proyecto destino.');
  const cleanQty = roundQty2(quantity);
  if (!(cleanQty > 0)) throw new Error('La cantidad de ingreso debe ser mayor a cero.');

  const effOrigin = originType === 'COMPRA_DIRECTA' ? 'COMPRA_DIRECTA' : 'BODEGA_SIN_DESCUENTO';
  const catId = inventoryCategoryMeta(catalogItem?.category || category).id;
  const unitId = inventoryUnitMeta(catalogItem?.unit || unit).id;
  const finalName = String(catalogItem?.name || name || '').trim().slice(0, 80);
  if (!finalName) throw new Error('Ingresa el nombre del material o ítem.');
  const invId = catalogItem?.id && isValidFirestoreId(catalogItem.id) ? catalogItem.id : makeSubId('dir');
  const cleanCode = String(catalogItem?.code || code || '').trim().slice(0, 40);
  const cleanBrand = String(catalogItem?.brand || brand || '').trim().slice(0, 60);
  const cleanCond = resolveConditionForCategoryJs(condition || catalogItem?.condition, catId);
  const cleanActorName = String(actorName || displayName || email.split('@')[0] || '').trim().slice(0, 100);
  const movId = makeSubId('mov');

  const projInvRef = doc(db, 'projects', project.id, 'projectInventory', invId);
  const projSnap = await getDocCacheFirst(projInvRef);
  const existingQty = projSnap?.exists?.() ? Math.max(0, Number(projSnap.data()?.quantity) || 0) : 0;
  const nextQty = roundQty2(existingQty + cleanQty);
  const reconciled = effOrigin === 'COMPRA_DIRECTA';
  const originLabel = projectInventoryOriginMeta(effOrigin).label;

  const payload = buildProjectInventoryPayloadJs({
    uid,
    project,
    invId,
    name: finalName,
    code: cleanCode,
    category: catId,
    quantity: nextQty,
    unit: unitId,
    brand: cleanBrand,
    photoUrl: catalogItem?.photoUrl || '',
    condition: cleanCond,
    controlType: catalogItem?.controlType || 'NORMAL',
    controlReason: catalogItem?.controlReason || '',
    manufacturingDate: catalogItem?.manufacturingDate || '',
    expiryDate: catalogItem?.expiryDate || '',
    expiryAlertDays: catalogItem?.expiryAlertDays ?? 30,
    notes: String(notes || originLabel).trim().slice(0, 200),
    movementId: movId,
    actorEmail: email,
    originType: effOrigin,
    documentRef,
    supplierName,
    reconciledWithWarehouse: reconciled,
    existingOwnerId: projSnap?.data()?.ownerId || '',
    includeCreatedAt: projSnap?.exists?.() !== true,
  });

  const batch = writeBatch(db);
  if (projSnap?.exists?.()) {
    batch.update(projInvRef, payload);
  } else {
    batch.set(projInvRef, payload);
  }

  const movReason = effOrigin === 'COMPRA_DIRECTA' ? 'COMPRA_DIRECTA_PROYECTO' : 'BODEGA_SIN_DESCUENTO';
  const counterpartyValue =
    String(supplierName || '').trim().slice(0, 100) ||
    (effOrigin === 'BODEGA_SIN_DESCUENTO' ? 'Bodega Central (s/desc)' : 'Proveedor directo');

  batch.set(doc(db, 'inventoryMovements', movId), {
    ownerId: uid,
    movementType: 'INGRESO',
    movementReason: movReason,
    originType: effOrigin,
    affectWarehouseStock: false,
    documentRef: String(documentRef || '').trim().slice(0, 80),
    counterparty: counterpartyValue,
    inventoryItemId: invId,
    itemName: finalName,
    itemCode: cleanCode,
    itemCategory: catId,
    unit: unitId,
    brand: cleanBrand,
    quantity: cleanQty,
    destinationType: 'PROYECTO',
    projectId: project.id,
    projectName: String(project.name || '').trim().slice(0, 120),
    projectCode: String(project.code || '').trim().slice(0, 30),
    destinationDetail: `${String(project.name || '').trim()} (${projectInventoryOriginMeta(effOrigin).shortBadge})`.slice(0, 120),
    returnToTarget: '',
    previousCondition: '',
    newCondition: cleanCond,
    relatedRequestId: '',
    notes: String(notes || originLabel).trim().slice(0, 240),
    performedByEmail: email,
    performedByName: cleanActorName,
    createdAtMillis: Date.now(),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  await commitWriteQueued(batch.commit());
}

export async function toggleProjectInventoryReconciled(projectId, inventoryItemId, reconciled) {
  const { email } = requireUser();
  const ref = doc(db, 'projects', projectId, 'projectInventory', inventoryItemId);
  await commitWriteQueued(
    updateDoc(ref, {
      reconciledWithWarehouse: !!reconciled,
      updatedByEmail: email.slice(0, 120),
      updatedAt: serverTimestamp(),
    })
  );
}

export async function registerWarehouseDevolucion({
  item = null,
  project = null,
  projectInvItem = null,
  returnQuantity,
  returnToTarget = 'BODEGA',
  newCondition = null,
  notes = '',
  actorName = '',
}) {
  const { uid, email, displayName } = requireUser();
  const invId = String(item?.id || projectInvItem?.inventoryItemId || '').trim();
  if (!isValidFirestoreId(invId)) throw new Error('Ítem inválido para devolución.');
  const cleanQty = roundQty2(returnQuantity);
  if (!(cleanQty > 0)) throw new Error('La cantidad de devolución debe ser mayor a cero.');
  const normalizedTarget = String(returnToTarget || '').toUpperCase() === 'PROYECTO' ? 'PROYECTO' : 'BODEGA';
  if (normalizedTarget === 'PROYECTO' && !project?.id) {
    throw new Error('Selecciona el proyecto donde queda el ítem.');
  }

  const catId = inventoryCategoryMeta(item?.category || projectInvItem?.category).id;
  const unitId = inventoryUnitMeta(item?.unit || projectInvItem?.unit).id;
  const prevCond = resolveConditionForCategoryJs(projectInvItem?.condition || item?.condition, catId);
  const resolvedNewCond = resolveConditionForCategoryJs(newCondition ?? prevCond, catId);
  const itemName = String(item?.name || projectInvItem?.name || '').trim().slice(0, 80);
  const itemCode = String(item?.code || projectInvItem?.code || '').trim().slice(0, 40);
  const itemBrand = String(item?.brand || projectInvItem?.brand || '').trim().slice(0, 60);
  const cleanActorName = String(actorName || displayName || email.split('@')[0] || '').trim().slice(0, 100);
  const movId = makeSubId('mov');
  const batch = writeBatch(db);

  if (normalizedTarget === 'BODEGA') {
    const invRef = doc(db, 'inventoryItems', invId);
    const invSnap = await getDocCacheFirst(invRef);
    if (invSnap?.exists?.()) {
      const prev = invSnap.data() || {};
      const baseQty = Math.max(0, Number(prev.quantity ?? item?.quantity) || 0);
      batch.update(invRef, {
        ownerId: prev.ownerId || uid,
        name: prev.name || itemName,
        code: prev.code || itemCode,
        category: catId,
        quantity: roundQty2(baseQty + cleanQty),
        unit: unitId,
        brand: prev.brand || itemBrand,
        area: inventoryAreaMeta(prev.area || item?.area).id,
        location: String(prev.location || item?.location || '').trim().slice(0, 60),
        groupName: String(prev.groupName || item?.groupName || '').trim().slice(0, 80),
        condition: resolvedNewCond,
        controlType: inventoryControlTypeMeta(prev.controlType || item?.controlType).id,
        controlReason: normalizeControlReasonJs(prev.controlReason || item?.controlReason),
        minStock: roundQty2(prev.minStock ?? item?.minStock),
        manufacturingDate: sanitizeIsoDateKey(prev.manufacturingDate || item?.manufacturingDate),
        expiryDate: sanitizeIsoDateKey(prev.expiryDate || item?.expiryDate),
        expiryAlertDays: normalizeExpiryAlertDaysJs(prev.expiryAlertDays ?? item?.expiryAlertDays),
        photoUrl: prev.photoUrl || item?.photoUrl || '',
        notes: prev.notes || item?.notes || '',
        createdByEmail: prev.createdByEmail || email,
        updatedByEmail: email,
        createdAt: prev.createdAt || serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    }
    if (project?.id && projectInvItem) {
      const projInvRef = doc(db, 'projects', project.id, 'projectInventory', invId);
      const projSnap = await getDocCacheFirst(projInvRef);
      if (projSnap?.exists?.()) {
        const curProjQty = Math.max(0, Number(projSnap.data()?.quantity ?? projectInvItem.quantity) || 0);
        const nextProjQty = roundQty2(Math.max(0, curProjQty - cleanQty));
        if (nextProjQty <= 0.0001) {
          batch.delete(projInvRef);
        } else {
          const payload = buildProjectInventoryPayloadJs({
            uid,
            project,
            invId,
            name: itemName,
            code: itemCode,
            category: catId,
            quantity: nextProjQty,
            unit: unitId,
            brand: itemBrand,
            photoUrl: item?.photoUrl || projectInvItem?.photoUrl || '',
            condition: projectInvItem?.condition || prevCond,
            controlType: item?.controlType || projectInvItem?.controlType,
            controlReason: item?.controlReason || projectInvItem?.controlReason,
            manufacturingDate: item?.manufacturingDate || projectInvItem?.manufacturingDate,
            expiryDate: item?.expiryDate || projectInvItem?.expiryDate,
            expiryAlertDays: item?.expiryAlertDays ?? projectInvItem?.expiryAlertDays,
            notes: projectInvItem?.notes || item?.notes || '',
            movementId: movId,
            actorEmail: email,
            existingOwnerId: projSnap.data()?.ownerId || '',
            includeCreatedAt: false,
          });
          batch.update(projInvRef, payload);
        }
      }
    }
  } else if (project?.id) {
    const projInvRef = doc(db, 'projects', project.id, 'projectInventory', invId);
    const projSnap = await getDocCacheFirst(projInvRef);
    const existingQty = projSnap?.exists?.()
      ? Math.max(0, Number(projSnap.data()?.quantity) || 0)
      : Math.max(0, Number(projectInvItem?.quantity) || cleanQty);
    const payload = buildProjectInventoryPayloadJs({
      uid,
      project,
      invId,
      name: itemName,
      code: itemCode,
      category: catId,
      quantity: existingQty > 0 ? existingQty : cleanQty,
      unit: unitId,
      brand: itemBrand,
      photoUrl: item?.photoUrl || projectInvItem?.photoUrl || '',
      condition: resolvedNewCond,
      controlType: item?.controlType || projectInvItem?.controlType,
      controlReason: item?.controlReason || projectInvItem?.controlReason,
      manufacturingDate: item?.manufacturingDate || projectInvItem?.manufacturingDate,
      expiryDate: item?.expiryDate || projectInvItem?.expiryDate,
      expiryAlertDays: item?.expiryAlertDays ?? projectInvItem?.expiryAlertDays,
      notes: notes || projectInvItem?.notes || item?.notes || '',
      movementId: movId,
      actorEmail: email,
      existingOwnerId: projSnap?.data()?.ownerId || '',
      includeCreatedAt: projSnap?.exists?.() !== true,
    });
    if (projSnap?.exists?.()) {
      batch.update(projInvRef, payload);
    } else {
      batch.set(projInvRef, payload);
    }
  }

  batch.set(doc(db, 'inventoryMovements', movId), {
    ownerId: uid,
    movementType: 'DEVOLUCION',
    inventoryItemId: invId,
    itemName,
    itemCode,
    itemCategory: catId,
    unit: unitId,
    brand: itemBrand,
    quantity: cleanQty,
    destinationType: normalizedTarget === 'BODEGA' ? 'BODEGA' : 'PROYECTO',
    projectId: project?.id || '',
    projectName: String(project?.name || '').trim().slice(0, 120),
    projectCode: String(project?.code || '').trim().slice(0, 30),
    destinationDetail:
      normalizedTarget === 'BODEGA'
        ? 'Vuelve a Bodega'
        : `Queda en Proyecto (${String(project?.name || '').trim()})`,
    returnToTarget: normalizedTarget,
    previousCondition: prevCond,
    newCondition: resolvedNewCond,
    relatedRequestId: '',
    notes: String(notes || '').trim().slice(0, 240),
    performedByEmail: email,
    performedByName: cleanActorName,
    createdAtMillis: Date.now(),
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  });
  await commitWriteQueued(batch.commit());
}

export async function submitInventoryCartRequest({
  project,
  turbineNumber = '',
  lines = [],
  notes = '',
  requesterName = '',
  requesterRole = '',
}) {
  const { uid, email, displayName } = requireUser();
  if (!project?.id) throw new Error('Selecciona el proyecto solicitante.');
  const validLines = (lines || [])
    .filter((l) => String(l?.name || '').trim() && roundQty2(l?.requestedQty) > 0)
    .slice(0, 50)
    .map((l) => ({
      id: String(l.id || makeSubId('line')).slice(0, 64),
      isNewItemRequest: !!l.isNewItemRequest,
      inventoryItemId: String(l.inventoryItemId || '').trim().slice(0, 128),
      name: String(l.name || '').trim().slice(0, 80),
      code: String(l.code || '').trim().slice(0, 40),
      category: inventoryCategoryMeta(l.category).id,
      unit: inventoryUnitMeta(l.unit).id,
      brand: String(l.brand || '').trim().slice(0, 60),
      requestedQty: roundQty2(l.requestedQty),
      approvedQty: 0,
      notes: String(l.notes || '').trim().slice(0, 200),
    }));
  if (validLines.length === 0) throw new Error('El carrito no tiene ítems válidos.');

  const ref = doc(db, 'inventoryRequests', makeSubId('req'));
  await commitWriteQueued(
    setDoc(ref, {
      ownerId: uid,
      projectId: project.id,
      projectName: String(project.name || '').trim().slice(0, 120) || 'Proyecto',
      projectCode: String(project.code || '').trim().slice(0, 30),
      turbineNumber: String(turbineNumber || '').trim().slice(0, 60),
      memberEmails: (project.memberEmails && project.memberEmails.length ? project.memberEmails : [email]).slice(0, 30),
      editorEmails: (project.editorEmails && project.editorEmails.length ? project.editorEmails : [email]).slice(0, 30),
      bodegueroEmails: project.bodegueroEmails || [],
      supervisorEmails: project.supervisorEmails || [],
      adminEmails: resolvedAdminEmails(project),
      requesterEmail: email,
      requesterName: String(requesterName || displayName || email.split('@')[0] || '').trim().slice(0, 100),
      requesterRole: String(requesterRole || '').trim().slice(0, 30),
      status: 'PENDING',
      lines: validLines,
      notes: String(notes || '').trim().slice(0, 300),
      resolvedByEmail: '',
      resolvedByName: '',
      resolvedByRole: '',
      resolutionNote: '',
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
  return ref.id;
}

export async function cancelInventoryCartRequest(requestId) {
  requireUser();
  const cleanId = String(requestId || '').trim();
  if (!isValidFirestoreId(cleanId)) throw new Error('Solicitud inválida.');
  await commitWriteQueued(deleteDoc(doc(db, 'inventoryRequests', cleanId)));
}

export async function resolveInventoryCartRequest({
  request,
  approvedQtyByLineId = {},
  rejectRequest = false,
  resolutionNote = '',
  actorName = '',
  actorRole = '',
  currentCatalog = [],
  activeProjects = [],
}) {
  const { uid, email, displayName } = requireUser();
  if (!request?.id || !isValidFirestoreId(request.id)) throw new Error('Solicitud inválida.');
  const cleanActorName = String(actorName || displayName || email.split('@')[0] || '').trim().slice(0, 100);
  const cleanResNote = String(resolutionNote || '').trim().slice(0, 300);
  const nowMillis = Date.now();
  const reqRef = doc(db, 'inventoryRequests', request.id);

  if (rejectRequest) {
    await commitWriteQueued(
      updateDoc(reqRef, {
        status: 'REJECTED',
        lines: (request.lines || []).map((l) => ({ ...l, approvedQty: 0 })),
        resolvedByEmail: email,
        resolvedByName: cleanActorName,
        resolvedByRole: String(actorRole || '').trim().slice(0, 30),
        resolutionNote: cleanResNote,
        resolvedAtMillis: nowMillis,
        updatedAt: serverTimestamp(),
      })
    );
    return;
  }

  let targetProject = (activeProjects || []).find((p) => p.id === request.projectId) || null;
  if (!targetProject && request.projectId) {
    const pSnap = await getDocCacheFirst(doc(db, 'projects', request.projectId));
    if (pSnap?.exists?.()) targetProject = { id: pSnap.id, ...pSnap.data() };
  }
  if (!targetProject) {
    targetProject = {
      id: request.projectId,
      ownerId: request.ownerId,
      name: request.projectName,
      code: request.projectCode,
      memberEmails: request.memberEmails,
      editorEmails: request.editorEmails,
      bodegueroEmails: request.bodegueroEmails,
      supervisorEmails: request.supervisorEmails,
      adminEmails: request.adminEmails,
    };
  }

  const batch = writeBatch(db);
  const updatedLines = [];
  let anyDispatched = false;
  let anyShortfall = false;

  for (const line of request.lines || []) {
    const desiredQty = roundQty2(
      line.id in approvedQtyByLineId ? approvedQtyByLineId[line.id] : line.requestedQty
    );
    if (!(desiredQty > 0)) {
      updatedLines.push({ ...line, approvedQty: 0 });
      if ((Number(line.requestedQty) || 0) > 0) anyShortfall = true;
      continue;
    }

    if (line.isNewItemRequest) {
      const catMeta = inventoryCategoryMeta(line.category);
      const unitMeta = inventoryUnitMeta(line.unit);
      const cleanCond = resolveConditionForCategoryJs('NUEVO', catMeta.id);
      const newInvRef = doc(collection(db, 'inventoryItems'));
      const newInvId = newInvRef.id;
      batch.set(newInvRef, {
        ownerId: uid,
        name: String(line.name || '').trim().slice(0, 80),
        code: String(line.code || '').trim().slice(0, 40),
        category: catMeta.id,
        quantity: 0,
        unit: unitMeta.id,
        brand: String(line.brand || '').trim().slice(0, 60),
        area: 'Bodega',
        location: '',
        groupName: '',
        condition: cleanCond,
        controlType: 'NORMAL',
        controlReason: '',
        minStock: 0,
        manufacturingDate: '',
        expiryDate: '',
        expiryAlertDays: 30,
        photoUrl: '',
        notes: String(line.notes || 'Alta desde solicitud de proyecto').trim().slice(0, 200),
        createdByEmail: email,
        updatedByEmail: email,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });

      const ingMovId = makeSubId('mov');
      batch.set(doc(db, 'inventoryMovements', ingMovId), {
        ownerId: uid,
        movementType: 'INGRESO',
        inventoryItemId: newInvId,
        itemName: String(line.name || '').trim().slice(0, 80),
        itemCode: String(line.code || '').trim().slice(0, 40),
        itemCategory: catMeta.id,
        unit: unitMeta.id,
        brand: String(line.brand || '').trim().slice(0, 60),
        quantity: desiredQty,
        destinationType: 'BODEGA',
        projectId: '',
        projectName: '',
        projectCode: '',
        destinationDetail: 'Alta por solicitud de proyecto',
        returnToTarget: '',
        previousCondition: '',
        newCondition: cleanCond,
        relatedRequestId: request.id,
        notes: (cleanResNote || 'Ingreso de nuevo ítem solicitado').slice(0, 240),
        performedByEmail: email,
        performedByName: cleanActorName,
        createdAtMillis: nowMillis,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });

      const egrMovId = makeSubId('mov');
      const projInvRef = doc(db, 'projects', targetProject.id, 'projectInventory', newInvId);
      batch.set(
        projInvRef,
        buildProjectInventoryPayloadJs({
          uid,
          project: targetProject,
          invId: newInvId,
          name: line.name,
          code: line.code,
          category: catMeta.id,
          quantity: desiredQty,
          unit: unitMeta.id,
          brand: line.brand,
          photoUrl: '',
          condition: cleanCond,
          controlType: 'NORMAL',
          controlReason: '',
          manufacturingDate: '',
          expiryDate: '',
          expiryAlertDays: 30,
          notes: line.notes,
          movementId: egrMovId,
          actorEmail: email,
          includeCreatedAt: true,
        })
      );
      batch.set(doc(db, 'inventoryMovements', egrMovId), {
        ownerId: uid,
        movementType: 'EGRESO',
        inventoryItemId: newInvId,
        itemName: String(line.name || '').trim().slice(0, 80),
        itemCode: String(line.code || '').trim().slice(0, 40),
        itemCategory: catMeta.id,
        unit: unitMeta.id,
        brand: String(line.brand || '').trim().slice(0, 60),
        quantity: desiredQty,
        destinationType: 'PROYECTO',
        projectId: targetProject.id,
        projectName: String(targetProject.name || '').trim().slice(0, 120),
        projectCode: String(targetProject.code || '').trim().slice(0, 30),
        destinationDetail: String(targetProject.name || '').trim().slice(0, 120),
        returnToTarget: '',
        previousCondition: cleanCond,
        newCondition: cleanCond,
        relatedRequestId: request.id,
        notes: (cleanResNote || 'Despacho de carrito aprobado').slice(0, 240),
        performedByEmail: email,
        performedByName: cleanActorName,
        createdAtMillis: nowMillis + 1,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
      anyDispatched = true;
      if (desiredQty + 1e-6 < (Number(line.requestedQty) || 0)) anyShortfall = true;
      updatedLines.push({ ...line, inventoryItemId: newInvId, approvedQty: desiredQty });
    } else {
      const invId = String(line.inventoryItemId || '').trim();
      const catalogMatch = (currentCatalog || []).find((it) => it.id === invId) || null;
      const invRef = doc(db, 'inventoryItems', invId);
      const invSnap = await getDocCacheFirst(invRef);
      const prev = invSnap?.exists?.() ? invSnap.data() || {} : catalogMatch || {};
      const currentStock = Math.max(0, Number(prev.quantity) || 0);
      const dispatchQty = roundQty2(Math.min(desiredQty, currentStock));
      if (!(dispatchQty > 0)) {
        updatedLines.push({ ...line, approvedQty: 0 });
        anyShortfall = true;
        continue;
      }
      const catMeta = inventoryCategoryMeta(prev.category || line.category);
      const unitMeta = inventoryUnitMeta(prev.unit || line.unit);
      const cleanCond = resolveConditionForCategoryJs(prev.condition, catMeta.id);
      const nextBodegaQty = roundQty2(Math.max(0, currentStock - dispatchQty));
      batch.update(invRef, {
        ownerId: prev.ownerId || uid,
        name: prev.name || line.name,
        code: prev.code || line.code || '',
        category: catMeta.id,
        quantity: nextBodegaQty,
        unit: unitMeta.id,
        brand: prev.brand || line.brand || '',
        area: inventoryAreaMeta(prev.area).id,
        location: String(prev.location || '').trim().slice(0, 60),
        groupName: String(prev.groupName || '').trim().slice(0, 80),
        condition: cleanCond,
        controlType: inventoryControlTypeMeta(prev.controlType).id,
        controlReason: normalizeControlReasonJs(prev.controlReason),
        minStock: roundQty2(prev.minStock),
        manufacturingDate: sanitizeIsoDateKey(prev.manufacturingDate),
        expiryDate: sanitizeIsoDateKey(prev.expiryDate),
        expiryAlertDays: normalizeExpiryAlertDaysJs(prev.expiryAlertDays),
        photoUrl: prev.photoUrl || '',
        notes: prev.notes || '',
        createdByEmail: prev.createdByEmail || email,
        updatedByEmail: email,
        createdAt: prev.createdAt || serverTimestamp(),
        updatedAt: serverTimestamp(),
      });

      const egrMovId = makeSubId('mov');
      const projInvRef = doc(db, 'projects', targetProject.id, 'projectInventory', invId);
      const projSnap = await getDocCacheFirst(projInvRef);
      const existingProjQty = projSnap?.exists?.() ? Math.max(0, Number(projSnap.data()?.quantity) || 0) : 0;
      const projPayload = buildProjectInventoryPayloadJs({
        uid,
        project: targetProject,
        invId,
        name: prev.name || line.name,
        code: prev.code || line.code || '',
        category: catMeta.id,
        quantity: roundQty2(existingProjQty + dispatchQty),
        unit: unitMeta.id,
        brand: prev.brand || line.brand || '',
        photoUrl: prev.photoUrl || '',
        condition: cleanCond,
        controlType: prev.controlType,
        controlReason: prev.controlReason,
        manufacturingDate: prev.manufacturingDate,
        expiryDate: prev.expiryDate,
        expiryAlertDays: prev.expiryAlertDays,
        notes: prev.notes || line.notes || '',
        movementId: egrMovId,
        actorEmail: email,
        existingOwnerId: projSnap?.data()?.ownerId || '',
        includeCreatedAt: projSnap?.exists?.() !== true,
      });
      if (projSnap?.exists?.()) {
        batch.update(projInvRef, projPayload);
      } else {
        batch.set(projInvRef, projPayload);
      }

      batch.set(doc(db, 'inventoryMovements', egrMovId), {
        ownerId: uid,
        movementType: 'EGRESO',
        inventoryItemId: invId,
        itemName: String(prev.name || line.name || '').trim().slice(0, 80),
        itemCode: String(prev.code || line.code || '').trim().slice(0, 40),
        itemCategory: catMeta.id,
        unit: unitMeta.id,
        brand: String(prev.brand || line.brand || '').trim().slice(0, 60),
        quantity: dispatchQty,
        destinationType: 'PROYECTO',
        projectId: targetProject.id,
        projectName: String(targetProject.name || '').trim().slice(0, 120),
        projectCode: String(targetProject.code || '').trim().slice(0, 30),
        destinationDetail: String(targetProject.name || '').trim().slice(0, 120),
        returnToTarget: '',
        previousCondition: cleanCond,
        newCondition: cleanCond,
        relatedRequestId: request.id,
        notes: (cleanResNote || 'Despacho de carrito aprobado').slice(0, 240),
        performedByEmail: email,
        performedByName: cleanActorName,
        createdAtMillis: nowMillis,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
      anyDispatched = true;
      if (dispatchQty + 1e-6 < (Number(line.requestedQty) || 0)) anyShortfall = true;
      updatedLines.push({ ...line, approvedQty: dispatchQty });
    }
  }

  if (!anyDispatched) {
    throw new Error('No hay stock disponible ni cantidades aprobadas mayores a cero para despachar.');
  }

  batch.update(reqRef, {
    status: anyShortfall ? 'PARTIAL_DISPATCHED' : 'APPROVED_DISPATCHED',
    lines: updatedLines,
    resolvedByEmail: email,
    resolvedByName: cleanActorName,
    resolvedByRole: String(actorRole || '').trim().slice(0, 30),
    resolutionNote: cleanResNote,
    resolvedAtMillis: nowMillis,
    updatedAt: serverTimestamp(),
  });
  await commitWriteQueued(batch.commit());
}

function makeSubId(prefix = 'cl') {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return `${prefix}_${crypto.randomUUID().replace(/-/g, '').slice(0, 14)}`;
  }
  return `${prefix}_${Math.random().toString(36).slice(2, 14)}`;
}

export async function createConsumableList({ project, name, turbineNumber = '', draft = false }) {
  const { uid, email } = requireUser();
  if (!project?.id) throw new Error('Selecciona un proyecto asignado.');
  const cleanName = String(name || '').trim().slice(0, 100);
  if (!cleanName) throw new Error('Ingresa un nombre para la lista.');
  const cleanTurbine = String(turbineNumber || '').trim().slice(0, 60);
  const ref = doc(collection(db, 'projects', project.id, 'consumableLists'));
  const payload = {
    ownerId: project.ownerId || uid,
    projectId: project.id,
    projectName: String(project.name || '').trim().slice(0, 120) || 'Proyecto',
    projectCode: String(project.code || '').trim().slice(0, 30),
    turbineNumber: cleanTurbine,
    name: cleanName,
    memberEmails: project.memberEmails || [email],
    editorEmails: project.editorEmails || [email],
    bodegueroEmails: project.bodegueroEmails || [],
    supervisorEmails: project.supervisorEmails || [],
    adminEmails: resolvedAdminEmails(project),
    items: [],
    draft: !!draft,
    deleted: false,
    createdByEmail: email,
    updatedByEmail: email,
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
  await commitWriteQueued(setDoc(ref, payload));
  return ref.id;
}

export async function updateConsumableListMeta(projectId, listId, { name, turbineNumber = '' }) {
  const { email } = requireUser();
  const cleanName = String(name || '').trim().slice(0, 100);
  if (!cleanName) throw new Error('Ingresa un nombre para la lista.');
  const ref = doc(db, 'projects', projectId, 'consumableLists', listId);
  await commitWriteQueued(
    updateDoc(ref, {
      name: cleanName,
      turbineNumber: String(turbineNumber || '').trim().slice(0, 60),
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function deleteConsumableList(projectId, listId) {
  requireUser();
  const ref = doc(db, 'projects', projectId, 'consumableLists', listId);
  await commitWriteQueued(deleteDoc(ref));
}

export async function addItemsToConsumableList(list, selectedInventoryItems, assignedStages = []) {
  const { email } = requireUser();
  if (!list?.projectId || !list?.id) throw new Error('Lista inválida.');
  const currentItems = Array.isArray(list.items) ? list.items : [];
  const existingInvIds = new Set(currentItems.map((it) => it.inventoryItemId));
  const cleanStages = normalizeConsumableAssignedStages(assignedStages);
  const additions = (selectedInventoryItems || [])
    .filter((inv) => inv?.id && !existingInvIds.has(inv.id))
    .map((inv) => {
      const rawPhoto = String(inv.photoUrl || '').trim();
      const compactPhoto =
        rawPhoto.startsWith('http://') || rawPhoto.startsWith('https://')
          ? rawPhoto.slice(0, 500)
          : rawPhoto.length <= 15000
          ? rawPhoto
          : '';
      return {
        id: makeSubId('cli'),
        seqOrder: 1,
        inventoryItemId: inv.id,
        name: String(inv.name || '').trim().slice(0, 80),
        code: String(inv.code || '').trim().slice(0, 40),
        brand: String(inv.brand || '').trim().slice(0, 60),
        photoUrl: compactPhoto,
        unit: inventoryUnitMeta(inv.unit).id,
        ...(cleanStages.length > 0 ? { assignedStages: cleanStages } : {}),
        logs: [],
      };
    });
  if (additions.length === 0) return;
  const merged = normalizeConsumableLineSequence([...currentItems, ...additions].slice(0, 120));
  const ref = doc(db, 'projects', list.projectId, 'consumableLists', list.id);
  await commitWriteQueued(
    updateDoc(ref, {
      items: merged,
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function addManualItemToConsumableList(list, { name, code = '', brand = '', unitId = 'UNID', assignedStages = [] }) {
  const { email } = requireUser();
  if (!list?.projectId || !list?.id) throw new Error('Lista inválida.');
  const cleanName = String(name || '').trim().slice(0, 80);
  if (!cleanName) throw new Error('Ingresa el nombre del material.');
  const cleanStages = normalizeConsumableAssignedStages(assignedStages);
  const currentItems = Array.isArray(list.items) ? list.items : [];
  const newLine = {
    id: makeSubId('cli'),
    seqOrder: currentItems.length + 1,
    inventoryItemId: '',
    name: cleanName,
    code: String(code || '').trim().slice(0, 40),
    brand: String(brand || '').trim().slice(0, 60),
    photoUrl: '',
    unit: inventoryUnitMeta(unitId).id,
    ...(cleanStages.length > 0 ? { assignedStages: cleanStages } : {}),
    logs: [],
  };
  const merged = normalizeConsumableLineSequence([...currentItems, newLine].slice(0, 120));
  const ref = doc(db, 'projects', list.projectId, 'consumableLists', list.id);
  await commitWriteQueued(
    updateDoc(ref, {
      items: merged,
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function removeItemFromConsumableList(list, lineItemId) {
  const { email } = requireUser();
  const currentItems = Array.isArray(list?.items) ? list.items : [];
  const updated = normalizeConsumableLineSequence(currentItems.filter((it) => it.id !== lineItemId));
  const ref = doc(db, 'projects', list.projectId, 'consumableLists', list.id);
  await commitWriteQueued(
    updateDoc(ref, {
      items: updated,
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function changeConsumableLineUnit(list, lineItemId, newUnitId) {
  const { email } = requireUser();
  const unitMeta = inventoryUnitMeta(newUnitId);
  const currentItems = Array.isArray(list?.items) ? list.items : [];
  let targetInvId = '';
  const updated = normalizeConsumableLineSequence(
    currentItems.map((line) => {
      if (line.id === lineItemId) {
        targetInvId = String(line.inventoryItemId || '').trim();
        return { ...line, unit: unitMeta.id };
      }
      return line;
    })
  );
  const ref = doc(db, 'projects', list.projectId, 'consumableLists', list.id);
  await commitWriteQueued(
    updateDoc(ref, {
      items: updated,
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
  if (targetInvId && isValidFirestoreId(targetInvId)) {
    const projInvRef = doc(db, 'projects', list.projectId, 'projectInventory', targetInvId);
    const projSnap = await getDocCacheFirst(projInvRef);
    if (projSnap?.exists?.()) {
      await commitWriteQueued(
        updateDoc(projInvRef, {
          unit: unitMeta.id,
          updatedByEmail: email,
          updatedAt: serverTimestamp(),
        })
      ).catch(() => {});
    } else {
      const invRef = doc(db, 'inventoryItems', targetInvId);
      const snap = await getDocCacheFirst(invRef);
      if (snap?.exists?.()) {
        await commitWriteQueued(
          updateDoc(invRef, {
            unit: unitMeta.id,
            updatedByEmail: email,
            updatedAt: serverTimestamp(),
          })
        ).catch(() => {});
      }
    }
  }
}

export async function updateConsumableLineAssignedStages(list, lineItemId, assignedStages = []) {
  const { email } = requireUser();
  if (!list?.projectId || !list?.id) throw new Error('Lista inválida.');
  const cleanStages = normalizeConsumableAssignedStages(assignedStages);
  const currentItems = Array.isArray(list?.items) ? list.items : [];
  const updated = normalizeConsumableLineSequence(
    currentItems.map((line) => {
      if (line.id === lineItemId) {
        const nextLine = { ...line };
        if (cleanStages.length > 0) nextLine.assignedStages = cleanStages;
        else delete nextLine.assignedStages;
        return nextLine;
      }
      return line;
    })
  );
  const ref = doc(db, 'projects', list.projectId, 'consumableLists', list.id);
  await commitWriteQueued(
    updateDoc(ref, {
      items: updated,
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function recordConsumableUsage({
  list,
  lineItemId,
  dateKey,
  displayDate,
  quantity,
  unitId,
  processName = '',
  assignedStages = [],
  actorName = '',
  currentInventoryQtyHint = null,
}) {
  const { email } = requireUser();
  const cleanQty = roundQty2(quantity);
  if (!(cleanQty > 0)) throw new Error('Ingresa una cantidad mayor a cero.');
  const cleanDate = sanitizeIsoDateKey(dateKey);
  if (!cleanDate) throw new Error('Fecha inválida.');
  const unitMeta = inventoryUnitMeta(unitId);
  const currentItems = Array.isArray(list?.items) ? list.items : [];
  const targetLine = currentItems.find((line) => line.id === lineItemId) || null;
  const rawStages = Array.isArray(assignedStages) && assignedStages.length > 0
    ? assignedStages
    : (Array.isArray(targetLine?.assignedStages) ? targetLine.assignedStages : []);
  const effectiveStages = normalizeConsumableAssignedStages(rawStages);
  const effectiveProcess = (String(processName || '').trim() || effectiveStages.join(' · ')).slice(0, 80);
  const entry = {
    id: makeSubId('log'),
    dateKey: cleanDate,
    displayDate: String(displayDate || cleanDate).trim().slice(0, 24),
    quantity: cleanQty,
    unit: unitMeta.id,
    processName: effectiveProcess,
    ...(effectiveStages.length > 0 ? { assignedStages: effectiveStages } : {}),
    recordedByEmail: email,
    recordedByName: String(actorName || email.split('@')[0] || '').trim().slice(0, 100),
    createdAtMillis: Date.now(),
  };
  let targetInvId = '';
  const updated = normalizeConsumableLineSequence(
    currentItems.map((line) => {
      if (line.id === lineItemId) {
        targetInvId = String(line.inventoryItemId || '').trim();
        const nextLogs = [...(Array.isArray(line.logs) ? line.logs : []), entry].slice(-250);
        return { ...line, unit: unitMeta.id, logs: nextLogs };
      }
      return line;
    })
  );
  const ref = doc(db, 'projects', list.projectId, 'consumableLists', list.id);
  await commitWriteQueued(
    updateDoc(ref, {
      items: updated,
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );

  if (!list?.draft && targetInvId && isValidFirestoreId(targetInvId)) {
    const projInvRef = doc(db, 'projects', list.projectId, 'projectInventory', targetInvId);
    const projSnap = await getDocCacheFirst(projInvRef);
    if (projSnap?.exists?.()) {
      const prev = projSnap.data() || {};
      const baseStock = Number.isFinite(Number(prev.quantity))
        ? Number(prev.quantity)
        : Number(currentInventoryQtyHint) || 0;
      const nextStock = roundQty2(Math.max(0, baseStock - cleanQty));
      await commitWriteQueued(
        updateDoc(projInvRef, {
          quantity: nextStock,
          unit: unitMeta.id,
          updatedByEmail: email,
          updatedAt: serverTimestamp(),
        })
      ).catch(() => {});
    } else {
      const invRef = doc(db, 'inventoryItems', targetInvId);
      const snap = await getDocCacheFirst(invRef);
      if (snap?.exists?.()) {
        const prev = snap.data() || {};
        const baseStock = Number.isFinite(Number(prev.quantity))
          ? Number(prev.quantity)
          : Number(currentInventoryQtyHint) || 0;
        const nextStock = roundQty2(Math.max(0, baseStock - cleanQty));
        await commitWriteQueued(
          updateDoc(invRef, {
            quantity: nextStock,
            unit: unitMeta.id,
            updatedByEmail: email,
            updatedAt: serverTimestamp(),
          })
        ).catch(() => {});
      }
    }
  }
}

export async function deleteConsumableUsageLog({
  list,
  lineItemId,
  logId,
  restoreInventoryStock = true,
}) {
  const { email } = requireUser();
  let targetInvId = '';
  let restoredQty = 0;
  const currentItems = Array.isArray(list?.items) ? list.items : [];
  const updated = normalizeConsumableLineSequence(
    currentItems.map((line) => {
      if (line.id === lineItemId) {
        targetInvId = String(line.inventoryItemId || '').trim();
        const logs = Array.isArray(line.logs) ? line.logs : [];
        const removed = logs.find((l) => l.id === logId);
        if (removed) restoredQty = Math.max(0, Number(removed.quantity) || 0);
        return { ...line, logs: logs.filter((l) => l.id !== logId) };
      }
      return line;
    })
  );
  const ref = doc(db, 'projects', list.projectId, 'consumableLists', list.id);
  await commitWriteQueued(
    updateDoc(ref, {
      items: updated,
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
  if (!list?.draft && restoreInventoryStock && restoredQty > 0 && targetInvId && isValidFirestoreId(targetInvId)) {
    const projInvRef = doc(db, 'projects', list.projectId, 'projectInventory', targetInvId);
    const projSnap = await getDocCacheFirst(projInvRef);
    if (projSnap?.exists?.()) {
      const prev = projSnap.data() || {};
      const baseStock = Math.max(0, Number(prev.quantity) || 0);
      const nextStock = roundQty2(baseStock + restoredQty);
      await commitWriteQueued(
        updateDoc(projInvRef, {
          quantity: nextStock,
          updatedByEmail: email,
          updatedAt: serverTimestamp(),
        })
      ).catch(() => {});
    } else {
      const invRef = doc(db, 'inventoryItems', targetInvId);
      const snap = await getDocCacheFirst(invRef);
      if (snap?.exists?.()) {
        const prev = snap.data() || {};
        const baseStock = Math.max(0, Number(prev.quantity) || 0);
        const nextStock = roundQty2(baseStock + restoredQty);
        await commitWriteQueued(
          updateDoc(invRef, {
            quantity: nextStock,
            updatedByEmail: email,
            updatedAt: serverTimestamp(),
          })
        ).catch(() => {});
      }
    }
  }
}

export async function promoteConsumableListToOriginal({ list, resolvedLinksByLineId = {}, inventoryById = new Map() }) {
  const { email } = requireUser();
  if (!list?.projectId || !list?.id) throw new Error('Lista inválida.');
  if (!list.draft) throw new Error('Esta lista ya está en modo Original.');

  let linkedLinesCount = 0;
  let unlinkedLinesCount = 0;
  const qtyByInvId = new Map();

  const updatedItems = normalizeConsumableLineSequence(
    (Array.isArray(list.items) ? list.items : []).map((line) => {
      const chosenId = String(resolvedLinksByLineId[line.id] ?? line.inventoryItemId ?? '').trim();
      const matchedInv = chosenId ? inventoryById.get(chosenId) || null : null;
      const finalInvId = matchedInv ? matchedInv.id : chosenId;
      const totalConsumed = roundQty2(
        (Array.isArray(line.logs) ? line.logs : []).reduce((s, l) => s + Math.max(0, Number(l?.quantity) || 0), 0)
      );
      if (finalInvId && isValidFirestoreId(finalInvId)) {
        linkedLinesCount += 1;
        if (totalConsumed > 0) {
          const prev = qtyByInvId.get(finalInvId);
          const unitCode = inventoryUnitMeta(matchedInv?.unit || line.unit).id;
          qtyByInvId.set(finalInvId, {
            qty: roundQty2((prev?.qty || 0) + totalConsumed),
            unitCode,
          });
        }
      } else {
        unlinkedLinesCount += 1;
      }
      let compactPhoto = String(line.photoUrl || '').trim();
      if (!compactPhoto && matchedInv?.photoUrl) {
        const raw = String(matchedInv.photoUrl).trim();
        compactPhoto =
          raw.startsWith('http://') || raw.startsWith('https://')
            ? raw.slice(0, 500)
            : raw.length <= 15000
            ? raw
            : '';
      }
      return {
        ...line,
        inventoryItemId: finalInvId,
        code: String(line.code || matchedInv?.code || '').trim().slice(0, 40),
        brand: String(line.brand || matchedInv?.brand || '').trim().slice(0, 60),
        photoUrl: compactPhoto,
      };
    })
  );

  const ref = doc(db, 'projects', list.projectId, 'consumableLists', list.id);
  await commitWriteQueued(
    updateDoc(ref, {
      draft: false,
      items: updatedItems,
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );

  let deductedLinesCount = 0;
  let totalUnitsDeducted = 0;
  for (const [invId, { qty, unitCode }] of qtyByInvId.entries()) {
    if (!(qty > 0)) continue;
    const projInvRef = doc(db, 'projects', list.projectId, 'projectInventory', invId);
    const projSnap = await getDocCacheFirst(projInvRef);
    if (projSnap?.exists?.()) {
      const prev = projSnap.data() || {};
      const baseStock = Math.max(0, Number(prev.quantity) || 0);
      const nextStock = roundQty2(Math.max(0, baseStock - qty));
      try {
        await commitWriteQueued(
          updateDoc(projInvRef, {
            quantity: nextStock,
            unit: unitCode,
            updatedByEmail: email,
            updatedAt: serverTimestamp(),
          })
        );
        deductedLinesCount += 1;
        totalUnitsDeducted = roundQty2(totalUnitsDeducted + qty);
      } catch {}
    } else {
      const invRef = doc(db, 'inventoryItems', invId);
      const snap = await getDocCacheFirst(invRef);
      if (snap?.exists?.()) {
        const prev = snap.data() || {};
        const baseStock = Math.max(0, Number(prev.quantity) || 0);
        const nextStock = roundQty2(Math.max(0, baseStock - qty));
        try {
          await commitWriteQueued(
            updateDoc(invRef, {
              quantity: nextStock,
              unit: unitCode,
              updatedByEmail: email,
              updatedAt: serverTimestamp(),
            })
          );
          deductedLinesCount += 1;
          totalUnitsDeducted = roundQty2(totalUnitsDeducted + qty);
        } catch {}
      }
    }
  }

  return { linkedLinesCount, deductedLinesCount, unlinkedLinesCount, totalUnitsDeducted };
}

export async function bulkAddConsumableLines(list, templateItems = [], catalogItems = [], assignedStages = []) {
  const { email } = requireUser();
  if (!list?.projectId || !list?.id) throw new Error('Planilla inválida.');
  const currentItems = Array.isArray(list.items) ? list.items : [];
  const existingNames = new Set(currentItems.map((it) => String(it.name || '').trim().toLowerCase()));
  const catalogByName = new Map();
  for (const inv of catalogItems || []) {
    if (inv?.id && inv?.name) {
      catalogByName.set(String(inv.name).trim().toLowerCase(), inv);
    }
  }
  const remainingSlots = Math.max(0, 120 - currentItems.length);
  if (remainingSlots === 0) return 0;

  const defaultStages = normalizeConsumableAssignedStages(assignedStages);
  const additions = [];
  for (const t of templateItems || []) {
    if (additions.length >= remainingSlots) break;
    const cleanName = String(t?.name || '').trim().slice(0, 80);
    if (!cleanName) continue;
    const key = cleanName.toLowerCase();
    if (existingNames.has(key)) continue;
    existingNames.add(key);
    const matched = catalogByName.get(key) || null;
    const rawPhoto = String(matched?.photoUrl || '').trim();
    const compactPhoto =
      rawPhoto.startsWith('http://') || rawPhoto.startsWith('https://')
        ? rawPhoto.slice(0, 500)
        : rawPhoto.length <= 15000
        ? rawPhoto
        : '';
    const lineStages = normalizeConsumableAssignedStages(
      Array.isArray(t?.assignedStages) && t.assignedStages.length > 0 ? t.assignedStages : defaultStages
    );
    additions.push({
      id: makeSubId('cli'),
      seqOrder: currentItems.length + additions.length + 1,
      inventoryItemId: matched?.id || '',
      name: cleanName,
      code: String(t?.code || matched?.code || '').trim().slice(0, 40),
      brand: String(t?.brand || matched?.brand || '').trim().slice(0, 60),
      photoUrl: compactPhoto,
      unit: inventoryUnitMeta(t?.unit || matched?.unit || 'Unid').id,
      ...(lineStages.length > 0 ? { assignedStages: lineStages } : {}),
      logs: [],
    });
  }
  if (additions.length === 0) return 0;
  const merged = normalizeConsumableLineSequence([...currentItems, ...additions].slice(0, 120));
  const ref = doc(db, 'projects', list.projectId, 'consumableLists', list.id);
  await commitWriteQueued(
    updateDoc(ref, {
      items: merged,
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
  return additions.length;
}

export async function recordConsumableUsageBatch({
  list,
  dateKey,
  displayDate,
  defaultProcessName = '',
  defaultAssignedStages = [],
  draftInputs = [],
  actorName = '',
}) {
  const { email, displayName } = requireUser();
  if (!list?.projectId || !list?.id) throw new Error('Planilla inválida.');
  const cleanDate = sanitizeIsoDateKey(dateKey);
  if (!cleanDate) throw new Error('Fecha inválida.');
  const cleanDisplayDate = String(displayDate || cleanDate).trim().slice(0, 24);
  const cleanActorName = String(actorName || displayName || email.split('@')[0] || '').trim().slice(0, 100);
  const cleanDefaultStages = normalizeConsumableAssignedStages(defaultAssignedStages);

  const byLineId = new Map();
  for (const inp of draftInputs || []) {
    const q = roundQty2(inp?.quantity);
    if (q > 0 && inp?.lineItemId) {
      const inpStages = normalizeConsumableAssignedStages(
        Array.isArray(inp.assignedStages) && inp.assignedStages.length > 0 ? inp.assignedStages : cleanDefaultStages
      );
      byLineId.set(inp.lineItemId, {
        quantity: q,
        processName: String(inp.processName || defaultProcessName || '').trim().slice(0, 80),
        assignedStages: inpStages,
        note: String(inp.note || '').trim().slice(0, 160),
      });
    }
  }
  if (byLineId.size === 0) throw new Error('Ingresa al menos una cantidad mayor a cero.');

  const nowMillis = Date.now();
  const qtyByInvId = new Map();
  let recordedCount = 0;

  const updated = normalizeConsumableLineSequence(
    (Array.isArray(list.items) ? list.items : []).map((line) => {
      const draft = byLineId.get(line.id);
      if (!draft) return line;
      recordedCount += 1;
      const unitId = inventoryUnitMeta(line.unit).id;
      const effectiveStages = normalizeConsumableAssignedStages(
        draft.assignedStages.length > 0 ? draft.assignedStages : line.assignedStages
      );
      const effectiveProcess = (draft.processName || effectiveStages.join(' · ')).slice(0, 80);
      const entry = {
        id: makeSubId('log'),
        dateKey: cleanDate,
        displayDate: cleanDisplayDate,
        quantity: draft.quantity,
        unit: unitId,
        processName: effectiveProcess,
        ...(effectiveStages.length > 0 ? { assignedStages: effectiveStages } : {}),
        ...(draft.note ? { note: draft.note } : {}),
        recordedByEmail: email,
        recordedByName: cleanActorName,
        createdAtMillis: nowMillis,
      };
      const invId = String(line.inventoryItemId || '').trim();
      if (!list.draft && invId && isValidFirestoreId(invId)) {
        const prev = qtyByInvId.get(invId);
        qtyByInvId.set(invId, { qty: roundQty2((prev?.qty || 0) + draft.quantity), unitId });
      }
      return {
        ...line,
        unit: unitId,
        logs: [...(Array.isArray(line.logs) ? line.logs : []), entry].slice(-250),
      };
    })
  );
  if (recordedCount === 0) throw new Error('No se encontraron líneas válidas para guardar.');

  const ref = doc(db, 'projects', list.projectId, 'consumableLists', list.id);
  await commitWriteQueued(
    updateDoc(ref, {
      items: updated,
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );

  if (!list.draft && qtyByInvId.size > 0) {
    for (const [invId, { qty, unitId }] of qtyByInvId.entries()) {
      if (!(qty > 0)) continue;
      const projInvRef = doc(db, 'projects', list.projectId, 'projectInventory', invId);
      const projSnap = await getDocCacheFirst(projInvRef);
      if (projSnap?.exists?.()) {
        const baseStock = Math.max(0, Number(projSnap.data()?.quantity) || 0);
        await commitWriteQueued(
          updateDoc(projInvRef, {
            quantity: roundQty2(Math.max(0, baseStock - qty)),
            unit: unitId,
            updatedByEmail: email,
            updatedAt: serverTimestamp(),
          })
        ).catch(() => {});
      } else {
        const invRef = doc(db, 'inventoryItems', invId);
        const snap = await getDocCacheFirst(invRef);
        if (snap?.exists?.()) {
          const baseStock = Math.max(0, Number(snap.data()?.quantity) || 0);
          await commitWriteQueued(
            updateDoc(invRef, {
              quantity: roundQty2(Math.max(0, baseStock - qty)),
              unit: unitId,
              updatedByEmail: email,
              updatedAt: serverTimestamp(),
            })
          ).catch(() => {});
        }
      }
    }
  }
  return recordedCount;
}

export async function quickAddConsumableLineAndMaybeRecord({
  list,
  name,
  unit = 'Unid',
  initialQuantity = 0,
  dateKey = currentTodayDateKey(),
  displayDate = '',
  processName = '',
  assignedStages = [],
  note = '',
  actorName = '',
}) {
  const { email, displayName } = requireUser();
  if (!list?.projectId || !list?.id) throw new Error('Planilla inválida.');
  const cleanName = String(name || '').trim().slice(0, 80);
  if (!cleanName) throw new Error('Ingresa el nombre del material.');
  const unitId = inventoryUnitMeta(unit).id;
  const cleanQty = roundQty2(initialQuantity);
  const cleanDate = sanitizeIsoDateKey(dateKey) || currentTodayDateKey();
  const cleanActorName = String(actorName || displayName || email.split('@')[0] || '').trim().slice(0, 100);
  const cleanNote = String(note || '').trim().slice(0, 160);
  const cleanStages = normalizeConsumableAssignedStages(assignedStages);
  const effectiveProcess = (String(processName || '').trim() || cleanStages.join(' · ')).slice(0, 80);
  const logs =
    cleanQty > 0
      ? [
          {
            id: makeSubId('log'),
            dateKey: cleanDate,
            displayDate: String(displayDate || cleanDate).trim().slice(0, 24),
            quantity: cleanQty,
            unit: unitId,
            processName: effectiveProcess,
            ...(cleanStages.length > 0 ? { assignedStages: cleanStages } : {}),
            ...(cleanNote ? { note: cleanNote } : {}),
            recordedByEmail: email,
            recordedByName: cleanActorName,
            createdAtMillis: Date.now(),
          },
        ]
      : [];
  const currentItems = Array.isArray(list.items) ? list.items : [];
  const newLine = {
    id: makeSubId('cli'),
    seqOrder: currentItems.length + 1,
    inventoryItemId: '',
    name: cleanName,
    code: '',
    brand: '',
    photoUrl: '',
    unit: unitId,
    ...(cleanStages.length > 0 ? { assignedStages: cleanStages } : {}),
    logs,
  };
  const merged = normalizeConsumableLineSequence([...currentItems, newLine].slice(0, 120));
  const ref = doc(db, 'projects', list.projectId, 'consumableLists', list.id);
  await commitWriteQueued(
    updateDoc(ref, {
      items: merged,
      updatedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
}

export function observeConsumableTemplates(onData, onError) {
  return onSnapshot(
    collection(db, 'consumableTemplates'),
    { includeMetadataChanges: true },
    (snap) => {
      const list = snap.docs
        .map((d) => ({ id: d.id, isBuiltIn: false, ...d.data() }))
        .sort((a, b) => String(a.name || '').localeCompare(String(b.name || '')));
      onData(list);
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function saveConsumableTemplate({
  templateId = '',
  name,
  description = '',
  categoryLabel = '',
  items = [],
}) {
  const { uid, email } = requireUser();
  const cleanName = String(name || '').trim().slice(0, 100);
  if (!cleanName) throw new Error('Ingresa un nombre para la plantilla.');
  const seen = new Set();
  const cleanItems = [];
  for (const it of items || []) {
    const nm = String(it?.name || '').trim().slice(0, 80);
    if (!nm) continue;
    const key = nm.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);
    cleanItems.push({
      name: nm,
      unit: inventoryUnitMeta(it?.unit || 'Unid').id,
      code: String(it?.code || '').trim().slice(0, 40),
      brand: String(it?.brand || '').trim().slice(0, 60),
    });
    if (cleanItems.length >= 80) break;
  }
  if (cleanItems.length === 0) throw new Error('La plantilla debe tener al menos un material.');

  const cleanId = String(templateId || '').trim();
  if (cleanId && !cleanId.startsWith('builtin_') && isValidFirestoreId(cleanId)) {
    const ref = doc(db, 'consumableTemplates', cleanId);
    const snap = await getDocCacheFirst(ref);
    if (snap?.exists?.()) {
      await commitWriteQueued(
        updateDoc(ref, {
          name: cleanName,
          description: String(description || '').trim().slice(0, 200),
          categoryLabel: String(categoryLabel || '').trim().slice(0, 60),
          items: cleanItems,
          updatedByEmail: email.slice(0, 120),
          updatedAt: serverTimestamp(),
        })
      );
      return cleanId;
    }
  }
  const newId = makeSubId('tpl');
  await commitWriteQueued(
    setDoc(doc(db, 'consumableTemplates', newId), {
      ownerId: uid,
      name: cleanName,
      description: String(description || '').trim().slice(0, 200),
      categoryLabel: String(categoryLabel || '').trim().slice(0, 60),
      items: cleanItems,
      createdByEmail: email.slice(0, 120),
      updatedByEmail: email.slice(0, 120),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );
  return newId;
}

export async function deleteConsumableTemplate(templateId) {
  requireUser();
  const cleanId = String(templateId || '').trim();
  if (!cleanId || cleanId.startsWith('builtin_') || !isValidFirestoreId(cleanId)) {
    throw new Error('Plantilla inválida.');
  }
  await commitWriteQueued(deleteDoc(doc(db, 'consumableTemplates', cleanId)));
}

function normalizeVoiceNoteMimeType(rawMime) {
  const clean = String(rawMime || '').trim().toLowerCase();
  if (clean === 'audio/webm;codecs=opus') return 'audio/webm;codecs=opus';
  if (clean.startsWith('audio/mp4')) return 'audio/mp4';
  if (clean.startsWith('audio/aac')) return 'audio/aac';
  if (clean.startsWith('audio/ogg')) return 'audio/ogg';
  return 'audio/webm';
}

export function observeTaskVoiceNotes(projectId, taskId, userEmail, onData, onError) {
  const cleanEmail = normalizeEmail(userEmail);
  if (!isValidFirestoreId(projectId) || !isValidFirestoreId(taskId) || !cleanEmail) {
    onData([]);
    return () => {};
  }
  const q = collection(db, 'projects', projectId, 'tasks', taskId, 'voiceNotes');
  return onSnapshot(
    q,
    { includeMetadataChanges: true },
    (snap) => {
      const notes = snap.docs
        .map((d) => ({
          id: d.id,
          ...d.data(),
          _hasPendingWrites: d.metadata.hasPendingWrites,
        }))
        .filter((n) => !n.deleted && String(n.audioBase64 || '').length >= 16)
        .sort((a, b) => Number(b.createdAtMillis || 0) - Number(a.createdAtMillis || 0));
      onData(notes);
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function addTaskVoiceNote({
  project,
  task,
  mimeType,
  audioBase64,
  durationMs,
  authorName = '',
}) {
  const { uid, email, displayName } = requireUser();
  if (!project?.id || !task?.id) throw new Error('Turbina inválida.');
  const rawB64 = String(audioBase64 || '').trim();
  const cleanB64 = rawB64.includes('base64,') ? rawB64.split('base64,')[1].trim() : rawB64;
  if (cleanB64.length < 16) throw new Error('La nota de voz está vacía.');
  if (cleanB64.length > 700000) {
    throw new Error('La nota de voz supera el tamaño máximo permitido (intenta un audio más corto).');
  }
  const safeMime = normalizeVoiceNoteMimeType(mimeType);
  const safeDuration = Math.max(0, Math.min(180000, Math.round(Number(durationMs) || 0)));
  const safeName = String(authorName || displayName || email.split('@')[0] || 'Usuario')
    .trim()
    .slice(0, 100);
  const ref = doc(collection(db, 'projects', project.id, 'tasks', task.id, 'voiceNotes'));
  const cleanEmail = normalizeEmail(email);
  const memberEmails = [...new Set([cleanEmail, project.ownerEmail, ...(project.memberEmails || []), ...resolvedAdminEmails(project)].map(normalizeEmail).filter(Boolean))].slice(0, 30);
  const editorEmailsList = [...new Set([...(project.editorEmails || []), project.ownerEmail].map(normalizeEmail).filter(Boolean))];
  const editorEmails = (editorEmailsList.length ? editorEmailsList : [cleanEmail]).slice(0, 30);
  const adminEmailsList = [...new Set([...resolvedAdminEmails(project), project.ownerEmail].map(normalizeEmail).filter(Boolean))];
  const payload = {
    ownerId: project.ownerId || uid,
    projectId: project.id,
    taskId: task.id,
    memberEmails,
    editorEmails,
    bodegueroEmails: [...new Set((project.bodegueroEmails || []).map(normalizeEmail).filter(Boolean))].slice(0, 30),
    supervisorEmails: [...new Set((project.supervisorEmails || []).map(normalizeEmail).filter(Boolean))].slice(0, 30),
    adminEmails: (adminEmailsList.length ? adminEmailsList : [cleanEmail]).slice(0, 30),
    authorEmail: cleanEmail,
    authorName: safeName,
    mimeType: safeMime,
    audioBase64: cleanB64,
    durationMs: safeDuration,
    createdAtMillis: Date.now(),
    deleted: false,
    deletedAtMillis: 0,
    deletedByEmail: '',
    createdAt: serverTimestamp(),
    updatedAt: serverTimestamp(),
  };
  await commitWriteQueued(setDoc(ref, payload));
  return ref.id;
}

export async function deleteTaskVoiceNote({ projectId, taskId, noteId }) {
  const { email } = requireUser();
  if (!isValidFirestoreId(projectId) || !isValidFirestoreId(taskId) || !isValidFirestoreId(noteId)) {
    throw new Error('Nota de voz inválida.');
  }
  const ref = doc(db, 'projects', projectId, 'tasks', taskId, 'voiceNotes', noteId);
  await commitWriteQueued(
    updateDoc(ref, {
      deleted: true,
      deletedAtMillis: Date.now(),
      deletedByEmail: email,
      updatedAt: serverTimestamp(),
    })
  );
}

export function observeInventoryBackups(onData, onError) {
  return onSnapshot(
    collection(db, 'inventoryBackups'),
    { includeMetadataChanges: true },
    (snap) => {
      const list = snap.docs
        .map((d) => ({
          id: d.id,
          ...d.data(),
          _hasPendingWrites: !!d.metadata?.hasPendingWrites,
        }))
        .sort((a, b) => (Number(b.createdAtMillis) || 0) - (Number(a.createdAtMillis) || 0))
        .slice(0, 15);
      onData(list);
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function assignInventoryItemsGroup(itemIds = [], groupName = '') {
  const { email } = requireUser();
  const cleanGroup = String(groupName || '').trim().slice(0, 80);
  const uniqueIds = [...new Set((itemIds || []).map((id) => String(id || '').trim()).filter(isValidFirestoreId))];
  if (uniqueIds.length === 0) throw new Error('Selecciona al menos un ítem para agrupar.');

  let updated = 0;
  for (let i = 0; i < uniqueIds.length; i += 350) {
    const chunk = uniqueIds.slice(i, i + 350);
    const batch = writeBatch(db);
    chunk.forEach((id) => {
      batch.update(doc(db, 'inventoryItems', id), {
        groupName: cleanGroup,
        updatedByEmail: email,
        updatedAt: serverTimestamp(),
      });
    });
    await commitWriteQueued(batch.commit());
    updated += chunk.length;
  }
  return updated;
}

function serializeBackupItemJs(item) {
  const catId = inventoryCategoryMeta(item?.category).id;
  return {
    id: String(item?.id || '').trim().slice(0, 128),
    name: String(item?.name || '').trim().slice(0, 80),
    code: String(item?.code || '').trim().slice(0, 40),
    category: catId,
    quantity: roundQty2(item?.quantity),
    unit: inventoryUnitMeta(item?.unit).id,
    brand: String(item?.brand || '').trim().slice(0, 60),
    area: inventoryAreaMeta(item?.area).id,
    location: String(item?.location || '').trim().slice(0, 60),
    groupName: String(item?.groupName || '').trim().slice(0, 80),
    condition: resolveConditionForCategoryJs(item?.condition, catId),
    controlType: inventoryControlTypeMeta(item?.controlType).id,
    controlReason: normalizeControlReasonJs(item?.controlReason),
    minStock: roundQty2(item?.minStock),
    manufacturingDate: sanitizeIsoDateKey(item?.manufacturingDate),
    expiryDate: sanitizeIsoDateKey(item?.expiryDate),
    expiryAlertDays: normalizeExpiryAlertDaysJs(item?.expiryAlertDays),
    photoUrl: String(item?.photoUrl || '').trim().slice(0, 450000),
    notes: String(item?.notes || '').trim().slice(0, 200),
  };
}

function buildBackupItemChunksJs(items) {
  if (!items || items.length === 0) return [[]];
  const chunks = [];
  let current = [];
  let weight = 0;
  for (const raw of items) {
    const serialized = serializeBackupItemJs(raw);
    const w = 600 + serialized.photoUrl.length + serialized.name.length + serialized.notes.length;
    if (current.length > 0 && (current.length >= 35 || weight + w > 420000)) {
      chunks.push(current);
      current = [];
      weight = 0;
    }
    current.push(serialized);
    weight += w;
  }
  if (current.length > 0) chunks.push(current);
  return chunks;
}

async function createPreImportInventoryBackupJs({ sourceFileName, replaceExisting, actorName, uid, actorEmail }) {
  const itemsSnap = await getDocs(collection(db, 'inventoryItems'));
  const currentItems = itemsSnap.docs.map((d) => ({ id: d.id, ...d.data() }));
  const brandsSnap = await getDocs(collection(db, 'inventoryBrands'));
  const currentBrands = brandsSnap.docs
    .map((d) => String(d.data()?.name || '').trim().slice(0, 60))
    .filter(Boolean)
    .map((name) => ({ name, nameLower: name.toLowerCase() }));

  const backupId = makeSubId('bkp');
  const itemChunks = buildBackupItemChunksJs(currentItems);
  const backupRef = doc(db, 'inventoryBackups', backupId);
  const cleanActor = String(actorName || actorEmail.split('@')[0] || '').trim().slice(0, 100);

  await commitWriteQueued(
    setDoc(backupRef, {
      ownerId: uid,
      sourceFileName: String(sourceFileName || 'Inventario.xlsx').trim().slice(0, 160) || 'Inventario.xlsx',
      itemCount: currentItems.length,
      brandCount: currentBrands.length,
      chunkCount: itemChunks.length,
      replaceExisting: !!replaceExisting,
      restoredAtMillis: 0,
      createdByEmail: actorEmail.slice(0, 120),
      createdByName: cleanActor,
      createdAtMillis: Date.now(),
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    })
  );

  for (let idx = 0; idx < itemChunks.length; idx++) {
    await commitWriteQueued(
      setDoc(doc(db, 'inventoryBackups', backupId, 'chunks', `chunk_${idx}`), {
        ownerId: uid,
        backupId,
        chunkIndex: idx,
        items: itemChunks[idx],
        brands: idx === 0 ? currentBrands.slice(0, 500) : [],
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  }

  return { backupId, preImportItems: currentItems };
}

export async function importExcelInventoryWithBackup({ parseResult, replaceExisting = false, actorName = '' }) {
  const { uid, email, displayName } = requireUser();
  const cleanActorName = String(actorName || displayName || email.split('@')[0] || '').trim().slice(0, 100);
  const parsedRows = Array.isArray(parseResult?.parsedRows) ? parseResult.parsedRows : [];
  const rawIssues = Array.isArray(parseResult?.issues) ? parseResult.issues : [];

  let backupInfo;
  try {
    backupInfo = await createPreImportInventoryBackupJs({
      sourceFileName: parseResult?.fileName || 'Inventario.xlsx',
      replaceExisting,
      actorName: cleanActorName,
      uid,
      actorEmail: email,
    });
  } catch (err) {
    return {
      backupId: '',
      sourceFileName: parseResult?.fileName || 'Inventario.xlsx',
      totalDetectedRows: parsedRows.length + rawIssues.filter((i) => i.severity === 'ERROR').length,
      importedCount: 0,
      movementsCreated: 0,
      brandsRegistered: 0,
      replacedPreviousCount: 0,
      failedRows: rawIssues.filter((i) => i.severity === 'ERROR'),
      warnings: rawIssues.filter((i) => i.severity === 'WARN'),
      fatalError: `No se pudo guardar el Backup previo, por lo que no se cargó ningún dato: ${err?.message || 'Error desconocido'}`,
    };
  }

  let replacedPreviousCount = 0;
  if (replaceExisting && backupInfo.preImportItems.length > 0) {
    for (let i = 0; i < backupInfo.preImportItems.length; i += 350) {
      const slice = backupInfo.preImportItems.slice(i, i + 350);
      const delBatch = writeBatch(db);
      slice.forEach((old) => {
        if (old?.id && isValidFirestoreId(old.id)) {
          delBatch.delete(doc(db, 'inventoryItems', old.id));
        }
      });
      await commitWriteQueued(delBatch.commit());
      replacedPreviousCount += slice.length;
    }
  }

  let brandsRegistered = 0;
  for (const brand of parseResult?.uniqueBrands || []) {
    try {
      await saveInventoryBrandInternal(brand, uid, email);
      brandsRegistered += 1;
    } catch {}
  }

  const failedRows = rawIssues.filter((i) => i.severity === 'ERROR').map((i) => ({ ...i }));
  const warnings = rawIssues.filter((i) => i.severity === 'WARN').map((i) => ({ ...i }));
  let importedCount = 0;
  let movementsCreated = 0;
  const nowMillis = Date.now();

  const buildPair = (rowItem) => {
    const itemId = makeSubId('imp');
    const catId = inventoryCategoryMeta(rowItem?.category).id;
    const cleanName = String(rowItem?.name || '').trim().slice(0, 80);
    const cleanCode = String(rowItem?.code || '').trim().slice(0, 40);
    const cleanUnit = inventoryUnitMeta(rowItem?.unit).id;
    const cleanBrand = String(rowItem?.brand || '').trim().slice(0, 60);
    const cleanArea = inventoryAreaMeta(rowItem?.area).id;
    const cleanLocation = String(rowItem?.location || '').trim().slice(0, 60);
    const cleanGroupName = String(rowItem?.groupName || '').trim().slice(0, 80);
    const cleanCond = resolveConditionForCategoryJs(rowItem?.condition, catId);
    const cleanQty = roundQty2(rowItem?.quantity);
    const cleanMin = roundQty2(rowItem?.minStock);
    const cleanNotes = String(rowItem?.notes || '').trim().slice(0, 200);

    const itemPayload = {
      ownerId: uid,
      name: cleanName,
      code: cleanCode,
      category: catId,
      quantity: cleanQty,
      unit: cleanUnit,
      brand: cleanBrand,
      area: cleanArea,
      location: cleanLocation,
      groupName: cleanGroupName,
      condition: cleanCond,
      controlType: inventoryControlTypeMeta(rowItem?.controlType).id,
      controlReason: normalizeControlReasonJs(rowItem?.controlReason),
      minStock: cleanMin,
      manufacturingDate: sanitizeIsoDateKey(rowItem?.manufacturingDate),
      expiryDate: sanitizeIsoDateKey(rowItem?.expiryDate),
      expiryAlertDays: normalizeExpiryAlertDaysJs(rowItem?.expiryAlertDays),
      photoUrl: '',
      notes: cleanNotes,
      createdByEmail: email,
      updatedByEmail: email,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    };
    const movPayload =
      cleanQty > 0
        ? {
            ownerId: uid,
            movementType: 'INGRESO',
            inventoryItemId: itemId,
            itemName: cleanName,
            itemCode: cleanCode,
            itemCategory: catId,
            unit: cleanUnit,
            brand: cleanBrand,
            quantity: cleanQty,
            destinationType: 'BODEGA',
            projectId: '',
            projectName: '',
            projectCode: '',
            destinationDetail: (cleanLocation || cleanArea).slice(0, 120),
            returnToTarget: '',
            previousCondition: '',
            newCondition: cleanCond,
            relatedRequestId: '',
            notes: `Carga Excel: ${String(parseResult?.fileName || '').trim()}`.slice(0, 240),
            performedByEmail: email,
            performedByName: cleanActorName,
            createdAtMillis: nowMillis,
            createdAt: serverTimestamp(),
            updatedAt: serverTimestamp(),
          }
        : null;
    return { itemId, itemPayload, movPayload };
  };

  for (let i = 0; i < parsedRows.length; i += 120) {
    const chunk = parsedRows.slice(i, i + 120);
    const staged = chunk.map((parsed) => ({ parsed, pair: buildPair(parsed.item) }));
    const batch = writeBatch(db);
    staged.forEach(({ pair }) => {
      batch.set(doc(db, 'inventoryItems', pair.itemId), pair.itemPayload);
      if (pair.movPayload) {
        batch.set(doc(db, 'inventoryMovements', makeSubId('mov')), pair.movPayload);
      }
    });
    try {
      await commitWriteQueued(batch.commit());
      importedCount += staged.length;
      movementsCreated += staged.filter((s) => s.pair.movPayload != null).length;
    } catch {
      for (const { parsed, pair } of staged) {
        try {
          const single = writeBatch(db);
          single.set(doc(db, 'inventoryItems', pair.itemId), pair.itemPayload);
          if (pair.movPayload) {
            single.set(doc(db, 'inventoryMovements', makeSubId('mov')), pair.movPayload);
          }
          await commitWriteQueued(single.commit());
          importedCount += 1;
          if (pair.movPayload) movementsCreated += 1;
        } catch (rowErr) {
          failedRows.push({
            rowNumber: parsed.rowNumber,
            severity: 'ERROR',
            itemName: parsed.item?.name || '(Ítem)',
            message: rowErr?.message || 'Error al guardar en Firestore',
          });
        }
      }
    }
  }

  return {
    backupId: backupInfo.backupId,
    sourceFileName: parseResult?.fileName || 'Inventario.xlsx',
    totalDetectedRows: parsedRows.length + rawIssues.filter((x) => x.severity === 'ERROR').length,
    importedCount,
    movementsCreated,
    brandsRegistered,
    replacedPreviousCount,
    failedRows,
    warnings,
    fatalError: null,
  };
}

export async function restoreInventoryBackup(backupId) {
  const { uid, email } = requireUser();
  const cleanId = String(backupId || '').trim();
  if (!isValidFirestoreId(cleanId)) throw new Error('Respaldo inválido.');

  const backupRef = doc(db, 'inventoryBackups', cleanId);
  const chunksSnap = await getDocs(collection(db, 'inventoryBackups', cleanId, 'chunks'));
  const orderedChunks = chunksSnap.docs
    .map((d) => ({ id: d.id, ...d.data() }))
    .sort((a, b) => (Number(a.chunkIndex) || 0) - (Number(b.chunkIndex) || 0));
  if (orderedChunks.length === 0) {
    throw new Error('El respaldo seleccionado no contiene datos de ítems.');
  }

  const restoredItems = [];
  const restoredBrands = [];
  for (const ch of orderedChunks) {
    if (Array.isArray(ch.items)) restoredItems.push(...ch.items);
    if (Array.isArray(ch.brands)) {
      ch.brands.forEach((b) => {
        const bName = String(b?.name || '').trim();
        if (bName) restoredBrands.push(bName);
      });
    }
  }

  const restoredIds = new Set(restoredItems.map((it) => String(it?.id || '').trim()).filter(Boolean));
  const currentSnap = await getDocs(collection(db, 'inventoryItems'));
  const currentIds = new Set(currentSnap.docs.map((d) => d.id));

  const toDeleteIds = [...currentIds].filter((id) => !restoredIds.has(id));
  for (let i = 0; i < toDeleteIds.length; i += 350) {
    const delBatch = writeBatch(db);
    toDeleteIds.slice(i, i + 350).forEach((id) => delBatch.delete(doc(db, 'inventoryItems', id)));
    await commitWriteQueued(delBatch.commit());
  }

  for (let i = 0; i < restoredItems.length; i += 180) {
    const slice = restoredItems.slice(i, i + 180);
    const batch = writeBatch(db);
    for (const rawItem of slice) {
      const rawId = String(rawItem?.id || '').trim();
      const docId = isValidFirestoreId(rawId) ? rawId : makeSubId('rst');
      const catId = inventoryCategoryMeta(rawItem?.category).id;
      const basePayload = {
        name: String(rawItem?.name || '').trim().slice(0, 80) || 'Ítem',
        code: String(rawItem?.code || '').trim().slice(0, 40),
        category: catId,
        quantity: roundQty2(rawItem?.quantity),
        unit: inventoryUnitMeta(rawItem?.unit).id,
        brand: String(rawItem?.brand || '').trim().slice(0, 60),
        area: inventoryAreaMeta(rawItem?.area).id,
        location: String(rawItem?.location || '').trim().slice(0, 60),
        groupName: String(rawItem?.groupName || '').trim().slice(0, 80),
        condition: resolveConditionForCategoryJs(rawItem?.condition, catId),
        controlType: inventoryControlTypeMeta(rawItem?.controlType).id,
        controlReason: normalizeControlReasonJs(rawItem?.controlReason),
        minStock: roundQty2(rawItem?.minStock),
        manufacturingDate: sanitizeIsoDateKey(rawItem?.manufacturingDate),
        expiryDate: sanitizeIsoDateKey(rawItem?.expiryDate),
        expiryAlertDays: normalizeExpiryAlertDaysJs(rawItem?.expiryAlertDays),
        photoUrl: String(rawItem?.photoUrl || '').trim().slice(0, 450000),
        notes: String(rawItem?.notes || '').trim().slice(0, 200),
        updatedByEmail: email,
        updatedAt: serverTimestamp(),
      };
      const itemRef = doc(db, 'inventoryItems', docId);
      if (currentIds.has(docId)) {
        batch.update(itemRef, basePayload);
      } else {
        batch.set(itemRef, {
          ...basePayload,
          ownerId: uid,
          createdByEmail: email,
          createdAt: serverTimestamp(),
        });
      }
    }
    await commitWriteQueued(batch.commit());
  }

  for (const bName of [...new Set(restoredBrands)]) {
    try {
      await saveInventoryBrandInternal(bName, uid, email);
    } catch {}
  }

  try {
    await commitWriteQueued(
      updateDoc(backupRef, {
        restoredAtMillis: Date.now(),
        restoredByEmail: email,
        updatedAt: serverTimestamp(),
      })
    );
  } catch {}

  return restoredItems.length;
}

// ============================================================
// Rendición de Gastos (Boletas y Documentos)
// ============================================================

export function observeWorkspaceExpenseSettings(onData, onError) {
  return onSnapshot(
    doc(db, 'workspaceConfig', 'expenseSettings'),
    (snap) => {
      if (!snap.exists()) {
        onData(normalizeWorkspaceExpenseSettings(null));
        return;
      }
      onData(normalizeWorkspaceExpenseSettings(snap.data() || {}));
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function updateWorkspaceExpenseSettings(settings = {}, adminProjects = []) {
  const { uid, email } = requireUser();
  const sourceProj = (adminProjects || []).find(
    (p) =>
      !p.deleted &&
      (p.ownerId === uid ||
        normalizeEmail(p.ownerEmail) === email ||
        adminTierForEmail(p, email) === ADMIN_TIERS.PLATINUM)
  );
  const cleanRecipient = normalizeEmail(settings.defaultRecipientEmail || '').slice(0, 120);
  if (cleanRecipient && (!cleanRecipient.includes('@') || /\s/.test(cleanRecipient))) {
    throw new Error('Ingresa un correo destinatario válido.');
  }
  const cleanFinanceHead =
    settings.financeHeadEmail !== undefined
      ? normalizeEmail(settings.financeHeadEmail || '').slice(0, 120)
      : undefined;
  if (cleanFinanceHead && (!cleanFinanceHead.includes('@') || /\s/.test(cleanFinanceHead))) {
    throw new Error('Ingresa un correo válido para Jefa de Finanzas.');
  }
  const cleanAccountingHead =
    settings.accountingHeadEmail !== undefined
      ? normalizeEmail(settings.accountingHeadEmail || '').slice(0, 120)
      : undefined;
  if (cleanAccountingHead && (!cleanAccountingHead.includes('@') || /\s/.test(cleanAccountingHead))) {
    throw new Error('Ingresa un correo válido para Jefa de Contabilidad.');
  }
  const cleanOwnerHead =
    settings.ownerHeadEmail !== undefined
      ? normalizeEmail(settings.ownerHeadEmail || '').slice(0, 120)
      : undefined;
  if (cleanOwnerHead && (!cleanOwnerHead.includes('@') || /\s/.test(cleanOwnerHead))) {
    throw new Error('Ingresa un correo válido para Jefe / Dueño (Sección 5).');
  }
  const cleanCc = String(settings.defaultCcEmails || '').trim().slice(0, 240);
  const cleanPrefix = String(settings.defaultSubjectPrefix || 'Rendición de Gastos').trim().slice(0, 100) || 'Rendición de Gastos';

  const ref = doc(db, 'workspaceConfig', 'expenseSettings');
  const snap = await getDocCacheFirst(ref);
  const existingNorm = normalizeWorkspaceExpenseSettings(snap?.exists?.() ? snap.data() || {} : null);
  const cleanEnabled =
    typeof settings.expenseSectionEnabled === 'boolean'
      ? settings.expenseSectionEnabled
      : existingNorm.expenseSectionEnabled;
  const rawByUser =
    settings.expenseEnabledByUser && typeof settings.expenseEnabledByUser === 'object'
      ? settings.expenseEnabledByUser
      : existingNorm.expenseEnabledByUser;
  const cleanByUser = {};
  for (const [k, v] of Object.entries(rawByUser || {})) {
    const em = normalizeEmail(k);
    if (em && typeof v === 'boolean') {
      cleanByUser[em] = v;
    }
  }
  const baseFields = {
    sourceProjectId: sourceProj?.id || existingNorm.sourceProjectId || '',
    defaultRecipientEmail: cleanRecipient,
    defaultCcEmails: cleanCc,
    defaultSubjectPrefix: cleanPrefix,
    showDocNumberInForm: settings.showDocNumberInForm !== false,
    expenseSectionEnabled: cleanEnabled,
    expenseEnabledByUser: cleanByUser,
    financeHeadEmail: cleanFinanceHead !== undefined ? cleanFinanceHead : existingNorm.financeHeadEmail || '',
    accountingHeadEmail: cleanAccountingHead !== undefined ? cleanAccountingHead : existingNorm.accountingHeadEmail || '',
    ownerHeadEmail: cleanOwnerHead !== undefined ? cleanOwnerHead : existingNorm.ownerHeadEmail || '',
    updatedByEmail: email.slice(0, 120),
    updatedAt: serverTimestamp(),
  };
  if (snap?.exists?.() !== true) {
    await commitWriteQueued(
      setDoc(ref, {
        ownerId: uid,
        ...baseFields,
        createdAt: serverTimestamp(),
      })
    );
  } else {
    await commitWriteQueued(updateDoc(ref, baseFields));
  }
}

export function observeUserExpenseProfile(uid, onData, onError) {
  const cleanUid = String(uid || '').trim();
  if (!cleanUid) {
    onData(normalizeUserExpenseProfile(null));
    return () => {};
  }
  return onSnapshot(
    doc(db, 'users', cleanUid, 'expenseProfile', 'default'),
    (snap) => {
      if (!snap.exists()) {
        onData(normalizeUserExpenseProfile({ userId: cleanUid }));
        return;
      }
      onData(normalizeUserExpenseProfile({ userId: cleanUid, ...(snap.data() || {}) }));
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function saveUserExpenseProfile({
  workerName = '',
  workerRut = '',
  workerRole = '',
  signatureDataUrl = '',
} = {}) {
  const { uid } = requireUser();
  const sig = String(signatureDataUrl || '').trim();
  if (sig && (!sig.startsWith('data:image/png;base64,') || sig.length > 450000)) {
    throw new Error('La firma excede el tamaño permitido o tiene un formato inválido.');
  }
  const ref = doc(db, 'users', uid, 'expenseProfile', 'default');
  const snap = await getDocCacheFirst(ref);
  const fields = {
    userId: uid,
    workerName: String(workerName || '').trim().slice(0, 100),
    workerRut: String(workerRut || '').trim().slice(0, 24),
    workerRole: String(workerRole || '').trim().slice(0, 80),
    signatureDataUrl: sig,
    updatedAtMillis: Date.now(),
    updatedAt: serverTimestamp(),
  };
  if (snap?.exists?.() !== true) {
    await commitWriteQueued(
      setDoc(ref, {
        ...fields,
        createdAt: serverTimestamp(),
      })
    );
  } else {
    await commitWriteQueued(updateDoc(ref, fields));
  }
}

export function observeUserExpenseReports(uid, onData, onError) {
  const cleanUid = String(uid || '').trim();
  if (!cleanUid) {
    onData([]);
    return () => {};
  }
  return onSnapshot(
    collection(db, 'users', cleanUid, 'expenseReports'),
    (snap) => {
      const list = snap.docs
        .map((d) => normalizeExpenseReport(d.data() || {}, d.id))
        .sort((a, b) =>
          (b.updatedAtMillis || 0) - (a.updatedAtMillis || 0) ||
          String(b.submissionDate || '').localeCompare(String(a.submissionDate || ''))
        );
      onData(list);
    },
    (err) => {
      onError?.(err);
    }
  );
}

export function observeUserEmailDispatches(uid, onData, onError) {
  const cleanUid = String(uid || '').trim();
  if (!cleanUid) {
    onData([]);
    return () => {};
  }
  const q = query(
    collection(db, 'rendiciones_envios'),
    where('requesterUid', '==', cleanUid)
  );
  return onSnapshot(
    q,
    (snap) => {
      const list = snap.docs
        .map((d) => {
          const data = d.data() || {};
          return {
            id: d.id,
            idRendicion: String(data.idRendicion || d.id).trim(),
            docType: String(data.docType || 'RENDICION').trim().toUpperCase(),
            advanceStage: String(data.advanceStage || '').trim().toLowerCase(),
            sourceRecordId: String(data.sourceRecordId || '').trim(),
            requesterUid: String(data.requesterUid || '').trim(),
            correoTrabajador: normalizeEmail(data.correoTrabajador || ''),
            correoDestino: String(data.correoDestino || '').trim(),
            estado: String(data.estado || 'ENVIADO').trim().toUpperCase(),
            resendEmailId: String(data.resendEmailId || '').trim(),
            fechaEnvio: String(data.fechaEnvio || '').trim(),
            fechaEnvioMillis: Number(data.fechaEnvioMillis) || 0,
            errorMessage: String(data.errorMessage || '').trim(),
            updatedAtMillis: Number(data.updatedAt?.toMillis?.() ?? 0),
          };
        })
        .sort(
          (a, b) =>
            Math.max(b.fechaEnvioMillis || 0, b.updatedAtMillis || 0) -
            Math.max(a.fechaEnvioMillis || 0, a.updatedAtMillis || 0)
        );
      onData(list);
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function saveExpenseReport(report = {}) {
  const { uid, email } = requireUser();
  const safeItems = (Array.isArray(report.items) ? report.items : [])
    .slice(0, 200)
    .map(normalizeExpenseReportItem);
  const cleanPeriodFrom = sanitizeIsoDateKey(report.periodFrom);
  const cleanPeriodTo = sanitizeIsoDateKey(report.periodTo);
  if (safeItems.some((it) => isExpenseItemFutureMonth(it.date, cleanPeriodFrom, cleanPeriodTo))) {
    throw new Error('No puedes guardar boletas de meses posteriores al mes de la rendición.');
  }
  const totalAmount = safeItems.reduce((acc, it) => acc + (Number(it.amount) || 0), 0);
  const advanceAmount = Math.max(0, Math.min(1_000_000_000, Number(report.advanceAmount) || 0));
  const status = String(report.status || 'BORRADOR').trim().toUpperCase() === 'ENVIADA' ? 'ENVIADA' : 'BORRADOR';

  const docId = isValidFirestoreId(report.id) ? report.id : makeSubId('exp');
  const ref = doc(db, 'users', uid, 'expenseReports', docId);
  const snap = await getDocCacheFirst(ref);
  const preservedRen = String(report.rendicionNumber || snap?.data?.()?.rendicionNumber || '').trim().slice(0, 40);

  const fields = {
    userId: uid,
    userEmail: email.slice(0, 120),
    workerName: String(report.workerName || '').trim().slice(0, 100),
    workerRut: String(report.workerRut || '').trim().slice(0, 24),
    workerRole: String(report.workerRole || '').trim().slice(0, 80),
    projectId: String(report.projectId || '').trim().slice(0, 80),
    projectName: String(report.projectName || '').trim().slice(0, 120),
    periodFrom: cleanPeriodFrom,
    periodTo: cleanPeriodTo,
    submissionDate: sanitizeIsoDateKey(report.submissionDate),
    advanceAmount,
    items: safeItems,
    includeSignature: report.includeSignature !== false,
    totalAmount,
    itemCount: safeItems.length,
    status,
    sentToEmail: String(report.sentToEmail || '').trim().slice(0, 160),
    sentAtMillis: Math.max(0, Number(report.sentAtMillis) || 0),
    authorizationId: String(report.authorizationId || '').trim().slice(0, 128),
    approverEmail: normalizeEmail(report.approverEmail || ''),
    rendicionNumber: preservedRen,
    updatedAt: serverTimestamp(),
  };

  if (snap?.exists?.() !== true) {
    await commitWriteQueued(
      setDoc(ref, {
        ...fields,
        createdAt: serverTimestamp(),
      })
    );
  } else {
    await commitWriteQueued(updateDoc(ref, fields));
  }
  return docId;
}

export async function deleteExpenseReport(reportId) {
  const { uid } = requireUser();
  const cleanId = String(reportId || '').trim();
  if (!cleanId) return;
  try {
    const photosCol = collection(db, 'users', uid, 'expenseReports', cleanId, 'photos');
    const photosSnap = await getDocs(photosCol);
    for (const d of photosSnap.docs) {
      await commitWriteQueued(deleteDoc(d.ref));
    }
  } catch {}
  await commitWriteQueued(deleteDoc(doc(db, 'users', uid, 'expenseReports', cleanId)));
}

export async function saveExpenseReceiptPhotoToCloud(reportId, photo = {}, imageBase64 = '') {
  const { uid } = requireUser();
  const cleanReportId = String(reportId || '').trim().slice(0, 128);
  const cleanPhotoId = String(photo.id || '').trim().slice(0, 128);
  const cleanBase64 = String(imageBase64 || '').trim();
  if (!cleanReportId || !cleanPhotoId) {
    throw new Error('Identificador de foto o rendición inválido.');
  }
  if (cleanBase64.length < 20 || cleanBase64.length > 790000) {
    throw new Error('La imagen comprimida excede el tamaño permitido.');
  }
  const ref = doc(db, 'users', uid, 'expenseReports', cleanReportId, 'photos', cleanPhotoId);
  const payload = {
    id: cleanPhotoId,
    reportId: cleanReportId,
    itemNumber: Math.max(1, Math.min(999, Math.round(Number(photo.itemNumber) || 1))),
    fileName: String(photo.fileName || `Comprobante_N${photo.itemNumber || 1}.jpg`).trim().slice(0, 180),
    imageBase64: cleanBase64,
    capturedAtMillis: Math.max(0, Math.round(Number(photo.capturedAtMillis) || Date.now())),
    updatedAt: serverTimestamp(),
  };
  let exists = false;
  try {
    const snap = await getDocCacheFirst(ref);
    exists = snap?.exists?.() === true;
  } catch {}
  if (exists) {
    await commitWriteQueued(updateDoc(ref, payload));
  } else {
    await commitWriteQueued(setDoc(ref, { ...payload, createdAt: serverTimestamp() }));
  }
}

export async function deleteExpenseReceiptPhotoFromCloud(reportId, photoId) {
  const { uid } = requireUser();
  const cleanReportId = String(reportId || '').trim().slice(0, 128);
  const cleanPhotoId = String(photoId || '').trim().slice(0, 128);
  if (!cleanReportId || !cleanPhotoId) return;
  await commitWriteQueued(deleteDoc(doc(db, 'users', uid, 'expenseReports', cleanReportId, 'photos', cleanPhotoId)));
}

export async function loadExpenseReceiptPhotosForReport(reportId, ownerUid = '') {
  const { uid } = requireUser();
  const cleanOwner = String(ownerUid || '').trim();
  if (cleanOwner && cleanOwner !== uid) return [];
  const cleanReportId = String(reportId || '').trim().slice(0, 128);
  if (!cleanReportId) return [];
  const colRef = collection(db, 'users', uid, 'expenseReports', cleanReportId, 'photos');
  let snap = null;
  try {
    snap = await getDocs(colRef);
  } catch {
    try {
      snap = await getDocsFromCache(colRef);
    } catch {}
  }
  const rows = [];
  for (const d of snap?.docs || []) {
    const data = d.data() || {};
    const imageBase64 = String(data.imageBase64 || '').trim();
    if (imageBase64.length < 20) continue;
    rows.push({
      id: String(data.id || d.id || '').trim(),
      reportId: String(data.reportId || cleanReportId).trim(),
      itemNumber: Math.max(1, Math.min(999, Math.round(Number(data.itemNumber) || 1))),
      fileName: String(data.fileName || 'Comprobante.jpg').trim(),
      imageBase64,
      capturedAtMillis: Number(data.capturedAtMillis) || 0,
    });
  }
  return rows.sort((a, b) => (a.itemNumber - b.itemNumber) || (a.capturedAtMillis - b.capturedAtMillis));
}

export function observeExpenseAuthorizations(
  uid,
  email,
  onData,
  onError,
  { includeAccountingTray = false, includeFullTray = false } = {}
) {
  const cleanUid = String(uid || '').trim();
  const cleanEmail = normalizeEmail(email || '');
  if (!cleanUid || !cleanEmail) {
    onData([]);
    return () => {};
  }

  let sentDocs = [];
  let incomingDocs = [];
  let accountingDocs = [];

  const emitCombined = () => {
    const map = new Map();
    for (const item of [...accountingDocs, ...incomingDocs, ...sentDocs]) {
      if (item?.id) map.set(item.id, item);
    }
    onData(deduplicateExpenseAuthorizations(Array.from(map.values())));
  };

  const sentQ = query(
    collection(db, 'expenseAuthorizations'),
    where('requesterUid', '==', cleanUid)
  );
  const incomingQ = query(
    collection(db, 'expenseAuthorizations'),
    where('approverEmail', '==', cleanEmail)
  );

  const unsubSent = onSnapshot(
    sentQ,
    (snap) => {
      sentDocs = snap.docs.map((d) => normalizeExpenseAuthorization(d.data() || {}, d.id));
      emitCombined();
    },
    (err) => {
      sentDocs = [];
      emitCombined();
      onError?.(err);
    }
  );

  const unsubIncoming = onSnapshot(
    incomingQ,
    (snap) => {
      incomingDocs = snap.docs.map((d) => normalizeExpenseAuthorization(d.data() || {}, d.id));
      emitCombined();
    },
    (err) => {
      incomingDocs = [];
      emitCombined();
      onError?.(err);
    }
  );

  let unsubAccounting = () => {};
  if (includeAccountingTray || includeFullTray) {
    unsubAccounting = onSnapshot(
      collection(db, 'expenseAuthorizations'),
      (snap) => {
        accountingDocs = snap.docs.map((d) => normalizeExpenseAuthorization(d.data() || {}, d.id));
        emitCombined();
      },
      (err) => {
        accountingDocs = [];
        emitCombined();
        onError?.(err);
      }
    );
  }

  return () => {
    unsubSent();
    unsubIncoming();
    unsubAccounting();
  };
}

export async function sendExpenseAuthorizationRequest(
  report = {},
  { approverEmail = '', approverName = '', approverRole = '', photoCount = undefined } = {}
) {
  const { uid, email } = requireUser();
  const actorEmail = normalizeEmail(email);
  const targetEmail = normalizeEmail(approverEmail);
  if (!targetEmail.includes('@')) {
    throw new Error('Selecciona un superior válido con correo.');
  }
  if (targetEmail === actorEmail) {
    throw new Error('No puedes seleccionarte a ti mismo para autorizar.');
  }

  const safeItems = (Array.isArray(report.items) ? report.items : [])
    .slice(0, 100)
    .map(normalizeExpenseReportItem);
  if (safeItems.length === 0) {
    throw new Error('Agrega al menos un gasto antes de enviar la rendición.');
  }
  const cleanPeriodFrom = sanitizeIsoDateKey(report.periodFrom);
  const cleanPeriodTo = sanitizeIsoDateKey(report.periodTo);
  if (safeItems.some((it) => isExpenseItemFutureMonth(it.date, cleanPeriodFrom, cleanPeriodTo))) {
    throw new Error('No puedes incluir boletas de meses posteriores al mes de la rendición.');
  }
  if (photoCount !== undefined && Number(photoCount) < safeItems.length) {
    throw new Error(
      `Debes adjuntar una imagen de respaldo por cada ítem de gasto (${Number(photoCount)}/${safeItems.length}).`
    );
  }

  let savedReportId = String(report.id || '').trim().slice(0, 128);
  if (!savedReportId) {
    savedReportId = await saveExpenseReport({ ...report, approverEmail: targetEmail });
  }

  const totalAmount = safeItems.reduce((acc, it) => acc + (Number(it.amount) || 0), 0);
  const advanceAmountSnapshot = Math.max(0, Math.min(1_000_000_000, Number(report.advanceAmount) || 0));
  const nowMs = Date.now();
  const cleanSubDate = sanitizeIsoDateKey(report.submissionDate);
  const authId = `expauth_${savedReportId.slice(0, 80)}`;
  const authRef = doc(db, 'expenseAuthorizations', authId);

  let legacyDocs = [];
  try {
    const legacySnap = await getDocs(
      query(
        collection(db, 'expenseAuthorizations'),
        where('requesterUid', '==', uid),
        where('reportId', '==', savedReportId)
      )
    );
    legacyDocs = legacySnap?.docs || [];
  } catch {}
  if (
    legacyDocs.some((d) => {
      const ld = d.data() || {};
      return ld.walletDebited === true || String(ld.financeStatus || '').toUpperCase() === 'APROBADA_FINANZAS';
    })
  ) {
    throw new Error('Esta rendición ya fue aprobada por Finanzas y no requiere reenvío.');
  }
  for (const legacyDoc of legacyDocs) {
    if (legacyDoc.id !== authId) {
      try {
        await commitWriteQueued(deleteDoc(legacyDoc.ref));
      } catch {}
    }
  }

  const yearNum = resolveRendicionYearFromIso(cleanPeriodFrom || cleanSubDate || currentTodayDateKey());
  let assignedNumber = '';
  let finalFields = null;

  await runTransaction(db, async (tx) => {
    const existingSnap = await tx.get(authRef);
    const existsAuth = existingSnap.exists();
    if (existsAuth) {
      const exData = existingSnap.data() || {};
      if (
        String(exData.financeStatus || '').toUpperCase() === 'APROBADA_FINANZAS' ||
        exData.walletDebited === true
      ) {
        throw new Error('Esta rendición ya fue aprobada por Finanzas y no requiere reenvío.');
      }
      const exSup = String(exData.status || '').toUpperCase();
      const exAcc = String(exData.accountingStatus || '').toUpperCase();
      const exFin = String(exData.financeStatus || '').toUpperCase();
      const isObservedOrRejected =
        exSup === 'OBSERVADA' ||
        exSup === 'RECHAZADA' ||
        exAcc === 'OBSERVADA_CONTABILIDAD' ||
        exAcc === 'RECHAZADA_CONTABILIDAD' ||
        exFin === 'OBSERVADA_FINANZAS' ||
        exFin === 'RECHAZADA_FINANZAS';
      if (exSup === 'APROBADA' && !isObservedOrRejected) {
        throw new Error('Esta rendición ya está aprobada en curso y no requiere reenvío.');
      }
    }

    const existingRen = String(
      (existsAuth ? existingSnap.data()?.rendicionNumber : '') || report.rendicionNumber || ''
    ).trim();
    const counterRef = doc(db, 'expenseCounters', `rendicion_${yearNum}`);
    if (existingRen) {
      assignedNumber = existingRen;
    } else {
      const counterSnap = await tx.get(counterRef);
      const prevSeq = counterSnap.exists()
        ? Math.max(0, Math.round(Number(counterSnap.data()?.lastSequence) || 0))
        : 0;
      const nextSeq = prevSeq + 1;
      assignedNumber = formatRendicionNumber(yearNum, nextSeq);
      if (counterSnap.exists()) {
        tx.update(counterRef, {
          year: yearNum,
          lastSequence: nextSeq,
          lastRendicionNumber: assignedNumber,
          lastAuthId: authId,
          updatedByEmail: actorEmail.slice(0, 120),
          updatedAt: serverTimestamp(),
        });
      } else {
        tx.set(counterRef, {
          year: yearNum,
          lastSequence: nextSeq,
          lastRendicionNumber: assignedNumber,
          lastAuthId: authId,
          updatedByEmail: actorEmail.slice(0, 120),
          createdAt: serverTimestamp(),
          updatedAt: serverTimestamp(),
        });
      }
    }

    const baseFields = {
      reportId: savedReportId,
      requesterUid: uid,
      requesterEmail: actorEmail.slice(0, 120),
      requesterName: String(report.workerName || '').trim().slice(0, 100),
      requesterRole: String(report.workerRole || '').trim().slice(0, 80),
      projectId: String(report.projectId || '').trim().slice(0, 128),
      projectName: String(report.projectName || '').trim().slice(0, 120),
      periodFrom: cleanPeriodFrom,
      periodTo: cleanPeriodTo,
      submissionDate: cleanSubDate,
      totalAmount,
      advanceAmountSnapshot,
      itemCount: safeItems.length,
      items: safeItems,
      approverEmail: targetEmail.slice(0, 120),
      approverUid: '',
      approverName: String(approverName || '').trim().slice(0, 100),
      approverRole: String(approverRole || '').trim().slice(0, 80),
      status: 'PENDIENTE',
      approverSignatureDataUrl: '',
      resolvedDateIso: '',
      resolutionComment: '',
      requestedAtMillis: nowMs,
      resolvedAtMillis: 0,
      walletDebited: false,
      debitedAmount: 0,
      rendicionNumber: assignedNumber,
      accountingStatus: '',
      accountingSignatureDataUrl: '',
      financeStatus: '',
      financeSignatureDataUrl: '',
      settlementType: '',
      settlementAmount: 0,
      reimbursementReceiptDataUrl: '',
      reimbursementAmount: 0,
      reimbursementDateIso: '',
      returnStatus: '',
      returnWorkerSignatureDataUrl: '',
      returnReceiptDataUrl: '',
      returnSubmittedAtMillis: 0,
      returnComment: '',
      accountingArchiveStatus: '',
      accountingArchivedAtMillis: 0,
      accountingArchiveComment: '',
      updatedAt: serverTimestamp(),
    };
    finalFields = baseFields;
    if (existsAuth) {
      tx.update(authRef, baseFields);
    } else {
      tx.set(authRef, { ...baseFields, createdAt: serverTimestamp() });
    }
  });

  try {
    const repRef = doc(db, 'users', uid, 'expenseReports', savedReportId);
    const repSnap = await getDocCacheFirst(repRef);
    if (repSnap?.exists?.() === true) {
      await commitWriteQueued(
        updateDoc(repRef, {
          authorizationId: authId,
          approverEmail: targetEmail.slice(0, 120),
          rendicionNumber: assignedNumber,
          updatedAt: serverTimestamp(),
        })
      );
    }
  } catch {}

  return normalizeExpenseAuthorization({ ...(finalFields || {}), id: authId, rendicionNumber: assignedNumber }, authId);
}

// Stage 2: Supervisor V°B° (NO debits wallet — ADM-PR-02 passes to Contabilidad Stage 5)
export async function resolveExpenseAuthorization(
  authorizationId,
  {
    status = 'APROBADA',
    approverSignatureDataUrl = '',
    resolutionComment = '',
    approverName = '',
    approverRole = '',
  } = {}
) {
  const { uid, email } = requireUser();
  const actorEmail = normalizeEmail(email);
  const cleanId = String(authorizationId || '').trim();
  if (!cleanId) throw new Error('Solicitud de autorización inválida.');

  const cleanStatus = String(status || '').trim().toUpperCase();
  if (!['APROBADA', 'OBSERVADA', 'RECHAZADA'].includes(cleanStatus)) {
    throw new Error('Selecciona Aprobada, Observada o Rechazada.');
  }

  const cleanSig = String(approverSignatureDataUrl || '').trim().slice(0, 350000);
  if (!cleanSig.startsWith('data:image/png;base64,') || cleanSig.length <= 40) {
    throw new Error('Se requiere la firma del superior para autorizar.');
  }

  const cleanComment = String(resolutionComment || '').trim().slice(0, 400);
  if ((cleanStatus === 'OBSERVADA' || cleanStatus === 'RECHAZADA') && !cleanComment) {
    throw new Error('Ingresa un comentario al observar o rechazar.');
  }

  const authRef = doc(db, 'expenseAuthorizations', cleanId);
  const todayIso = currentTodayDateKey();
  const nowMs = Date.now();
  const cleanApproverName = String(approverName || '').trim().slice(0, 100);
  const cleanApproverRole = String(approverRole || '').trim().slice(0, 80);

  const snap = await getDocCacheFirst(authRef);
  if (snap?.exists?.() !== true) {
    throw new Error('La solicitud de rendición ya no existe.');
  }
  const existingData = snap.data() || {};
  const existingApprover = normalizeEmail(existingData.approverEmail || '');
  if (existingApprover && existingApprover !== actorEmail) {
    throw new Error('Solo el superior asignado puede firmar esta autorización.');
  }
  if (String(existingData.financeStatus || '').toUpperCase() === 'APROBADA_FINANZAS') {
    throw new Error('Esta rendición ya fue aprobada por Finanzas.');
  }

  await commitWriteQueued(
    updateDoc(authRef, {
      approverUid: uid,
      approverName: cleanApproverName,
      approverRole: cleanApproverRole,
      status: cleanStatus,
      accountingStatus: cleanStatus === 'APROBADA' ? 'PENDIENTE_CONTABILIDAD' : '',
      financeStatus: '',
      approverSignatureDataUrl: cleanSig,
      resolvedDateIso: todayIso,
      resolutionComment: cleanComment,
      resolvedAtMillis: nowMs,
      walletDebited: false,
      debitedAmount: 0,
      updatedAt: serverTimestamp(),
    })
  );
}

// Stage 5: Contabilidad validates documents & Declaraciones Juradas + 3ra firma -> Stage 6 Finanzas
export async function finalizeExpenseAuthorizationAsAccounting(
  authorizationId,
  {
    approve = true,
    rejectMode = 'RECHAZADA_CONTABILIDAD',
    accountingHeadName = '',
    accountingSignatureDataUrl = '',
    comment = '',
  } = {}
) {
  const { email } = requireUser();
  const actorEmail = normalizeEmail(email);
  const cleanId = String(authorizationId || '').trim();
  if (!cleanId) throw new Error('Rendición inválida.');

  const cleanName = String(accountingHeadName || actorEmail).trim().slice(0, 100);
  const cleanComment = String(comment || '').trim().slice(0, 400);
  const cleanSig = String(accountingSignatureDataUrl || '').trim().slice(0, 350000);
  if (approve && (!cleanSig.startsWith('data:image/png;base64,') || cleanSig.length <= 40)) {
    throw new Error('Se requiere la 3ra firma de Contabilidad para dar conformidad.');
  }
  const todayIso = currentTodayDateKey();
  const nowMs = Date.now();
  const authRef = doc(db, 'expenseAuthorizations', cleanId);

  if (!approve) {
    if (!cleanComment) throw new Error('Ingresa un motivo u observación para Contabilidad.');
    const targetAccStatus =
      String(rejectMode || '').toUpperCase() === 'OBSERVADA_CONTABILIDAD'
        ? 'OBSERVADA_CONTABILIDAD'
        : 'RECHAZADA_CONTABILIDAD';
    await commitWriteQueued(
      updateDoc(authRef, {
        accountingStatus: targetAccStatus,
        accountingHeadEmail: actorEmail.slice(0, 120),
        accountingHeadName: cleanName,
        accountingSignatureDataUrl: '',
        accountingResolvedDateIso: todayIso,
        accountingComment: cleanComment,
        updatedAt: serverTimestamp(),
      })
    );
    return { rendicionNumber: '', accountingStatus: targetAccStatus, financeStatus: '' };
  }

  let assignedNumber = '';
  await runTransaction(db, async (tx) => {
    const authSnap = await tx.get(authRef);
    if (!authSnap.exists()) throw new Error('La rendición ya no existe.');
    const authData = authSnap.data() || {};
    if (String(authData.status || '').toUpperCase() !== 'APROBADA') {
      throw new Error('La rendición debe estar aprobada por Supervisor antes de validarse en Contabilidad.');
    }
    const existingNumber = String(authData.rendicionNumber || '').trim();
    if (existingNumber) {
      assignedNumber = existingNumber;
      tx.update(authRef, {
        accountingStatus: 'CONFORME_CONTABILIDAD',
        financeStatus: String(authData.financeStatus || '').trim() || 'PENDIENTE_FINANZAS',
        accountingHeadEmail: actorEmail.slice(0, 120),
        accountingHeadName: cleanName,
        accountingSignatureDataUrl: cleanSig,
        accountingResolvedDateIso: todayIso,
        accountingComment: cleanComment,
        accountingApprovedAtMillis: nowMs,
        updatedAt: serverTimestamp(),
      });
      return;
    }

    const yearNum = resolveRendicionYearFromIso(todayIso);
    const counterRef = doc(db, 'expenseCounters', `rendicion_${yearNum}`);
    const counterSnap = await tx.get(counterRef);
    const prevSeq = counterSnap.exists()
      ? Math.max(0, Math.round(Number(counterSnap.data()?.lastSequence) || 0))
      : 0;
    const nextSeq = prevSeq + 1;
    assignedNumber = formatRendicionNumber(yearNum, nextSeq);

    if (counterSnap.exists()) {
      tx.update(counterRef, {
        year: yearNum,
        lastSequence: nextSeq,
        lastRendicionNumber: assignedNumber,
        lastAuthId: cleanId,
        updatedByEmail: actorEmail.slice(0, 120),
        updatedAt: serverTimestamp(),
      });
    } else {
      tx.set(counterRef, {
        year: yearNum,
        lastSequence: nextSeq,
        lastRendicionNumber: assignedNumber,
        lastAuthId: cleanId,
        updatedByEmail: actorEmail.slice(0, 120),
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    }

    tx.update(authRef, {
      rendicionNumber: assignedNumber,
      accountingStatus: 'CONFORME_CONTABILIDAD',
      financeStatus: 'PENDIENTE_FINANZAS',
      accountingHeadEmail: actorEmail.slice(0, 120),
      accountingHeadName: cleanName,
      accountingSignatureDataUrl: cleanSig,
      accountingResolvedDateIso: todayIso,
      accountingComment: cleanComment,
      accountingApprovedAtMillis: nowMs,
      updatedAt: serverTimestamp(),
    });
  });

  return {
    rendicionNumber: assignedNumber,
    accountingStatus: 'CONFORME_CONTABILIDAD',
    financeStatus: 'PENDIENTE_FINANZAS',
  };
}

function isValidProofDataUrlString(raw = '') {
  const s = String(raw || '').trim();
  return (
    s.length > 40 &&
    s.length <= 800000 &&
    (s.startsWith('data:image/png;base64,') ||
      s.startsWith('data:image/jpeg;base64,') ||
      s.startsWith('data:image/jpg;base64,'))
  );
}

// Stages 6 & 7: Jefa de Finanzas Final Approval + Atomic Wallet Debit + Reembolso / Devolución / Mantener en Billetera
export async function resolveExpenseAuthorizationAsFinance(
  authorizationId,
  {
    decision = 'APROBADA_FINANZAS',
    settlementType = '',
    reimbursementReceiptDataUrl = '',
    reimbursementAmount = 0,
    reimbursementDateIso = '',
    comment = '',
    financeHeadName = '',
    financeSignatureDataUrl = '',
  } = {}
) {
  const { email } = requireUser();
  const actorEmail = normalizeEmail(email);
  const cleanId = String(authorizationId || '').trim();
  if (!cleanId) throw new Error('Rendición inválida.');

  const cleanDecision = String(decision || '').trim().toUpperCase();
  if (!['APROBADA_FINANZAS', 'OBSERVADA_FINANZAS', 'RECHAZADA_FINANZAS'].includes(cleanDecision)) {
    throw new Error('Selecciona una resolución válida de Finanzas.');
  }

  const cleanName = String(financeHeadName || actorEmail).trim().slice(0, 100);
  const cleanComment = String(comment || '').trim().slice(0, 400);
  const cleanSig = ''; // Finanzas no firma documentos PDF
  const todayIso = currentTodayDateKey();
  const nowMs = Date.now();
  const authRef = doc(db, 'expenseAuthorizations', cleanId);

  if (cleanDecision !== 'APROBADA_FINANZAS') {
    if (!cleanComment) throw new Error('Ingresa un motivo u observación para Finanzas.');
    await commitWriteQueued(
      updateDoc(authRef, {
        financeStatus: cleanDecision,
        financeHeadEmail: actorEmail.slice(0, 120),
        financeHeadName: cleanName,
        financeSignatureDataUrl: cleanSig,
        financeResolvedDateIso: todayIso,
        financeComment: cleanComment,
        walletDebited: false,
        debitedAmount: 0,
        updatedAt: serverTimestamp(),
      })
    );
    return { financeStatus: cleanDecision, settlementType: '', returnStatus: '', accountingArchiveStatus: '' };
  }

  let resolvedResult = {
    financeStatus: 'APROBADA_FINANZAS',
    settlementType: 'SIN_DIFERENCIA',
    settlementAmount: 0,
    returnStatus: '',
    accountingArchiveStatus: 'PENDIENTE_ARCHIVO',
    debitedAmount: 0,
  };

  await runTransaction(db, async (tx) => {
    const authSnap = await tx.get(authRef);
    if (!authSnap.exists()) throw new Error('La rendición ya no existe.');
    const authData = authSnap.data() || {};
    const curAcc = String(authData.accountingStatus || '').toUpperCase();
    if (String(authData.status || '').toUpperCase() !== 'APROBADA' || (curAcc !== 'CONFORME_CONTABILIDAD' && curAcc !== 'APROBADA_CONTABILIDAD')) {
      throw new Error('Contabilidad debe validar la rendición (N° REN) antes de pasar a Finanzas.');
    }

    const requesterUid = String(authData.requesterUid || '').trim();
    const reportTotal = Math.max(0, Number(authData.totalAmount) || 0);
    const advanceSnap = Math.max(0, Number(authData.advanceAmountSnapshot) || 0);
    const projectName = String(authData.projectName || '').trim().slice(0, 120);

    let debitAmount = Number(authData.debitedAmount) || 0;
    let walletRef = null;
    let curBalance = 0;
    let nextWalletBalance = 0;
    let nextTotalDebited = 0;

    if (requesterUid) {
      const wRef = doc(db, 'expenseWallets', requesterUid);
      const wSnap = await tx.get(wRef);
      if (wSnap.exists()) {
        const wData = wSnap.data() || {};
        curBalance = Math.max(0, Number(wData.balanceClp) || 0);
        const curDebited = Math.max(0, Number(wData.totalDebitedClp) || 0);
        if (authData.walletDebited !== true) {
          debitAmount = Math.min(curBalance, reportTotal);
          if (debitAmount > 0) {
            walletRef = wRef;
            nextWalletBalance = Math.max(0, curBalance - debitAmount);
            nextTotalDebited = curDebited + debitAmount;
          }
        }
      }
    }

    const diff = reportTotal - advanceSnap;
    let finalSettlementType = 'SIN_DIFERENCIA';
    let finalSettlementAmount = 0;
    let nextReturnStatus = '';
    let nextArchiveStatus = 'PENDIENTE_ARCHIVO';
    let finalReimbReceipt = '';
    let finalReimbAmount = 0;
    let finalReimbDate = '';

    if (diff > 0.5) {
      finalSettlementType = 'REEMBOLSO';
      finalSettlementAmount = Math.round(diff);
      const cleanProof = String(reimbursementReceiptDataUrl || '').trim().slice(0, 800000);
      if (!isValidProofDataUrlString(cleanProof)) {
        throw new Error('Debes adjuntar la foto/comprobante bancario del reembolso al trabajador.');
      }
      finalReimbReceipt = cleanProof;
      finalReimbAmount = Math.max(1, Math.round(Number(reimbursementAmount) || finalSettlementAmount));
      finalReimbDate = sanitizeIsoDateKey(reimbursementDateIso) || todayIso;
      nextArchiveStatus = 'PENDIENTE_ARCHIVO';
    } else if (diff < -0.5) {
      const chosen = String(settlementType || '').trim().toUpperCase();
      finalSettlementType = chosen === 'MANTENER_EN_BILLETERA' ? 'MANTENER_EN_BILLETERA' : 'DEVOLUCION';
      finalSettlementAmount = Math.round(Math.abs(diff));
      if (finalSettlementType === 'DEVOLUCION') {
        nextReturnStatus = 'PENDIENTE_TRABAJADOR';
        nextArchiveStatus = '';
      } else {
        nextReturnStatus = '';
        nextArchiveStatus = 'PENDIENTE_ARCHIVO';
      }
    }

    const txId = `deb_${cleanId}`;
    tx.update(authRef, {
      financeStatus: 'APROBADA_FINANZAS',
      financeHeadEmail: actorEmail.slice(0, 120),
      financeHeadName: cleanName,
      financeSignatureDataUrl: cleanSig,
      financeResolvedDateIso: todayIso,
      financeComment: cleanComment,
      financeApprovedAtMillis: nowMs,
      walletDebited: true,
      debitedAmount: debitAmount,
      settlementType: finalSettlementType,
      settlementAmount: finalSettlementAmount,
      reimbursementReceiptDataUrl: finalReimbReceipt,
      reimbursementAmount: finalReimbAmount,
      reimbursementDateIso: finalReimbDate,
      returnStatus: nextReturnStatus,
      accountingArchiveStatus: nextArchiveStatus,
      updatedAt: serverTimestamp(),
    });

    if (walletRef && debitAmount > 0 && authData.walletDebited !== true) {
      tx.update(walletRef, {
        balanceClp: nextWalletBalance,
        totalDebitedClp: nextTotalDebited,
        lastAuthId: cleanId,
        lastTxId: txId,
        lastMovementAtMillis: nowMs,
        updatedAt: serverTimestamp(),
      });
      const txRef = doc(db, 'expenseWallets', requesterUid, 'transactions', txId);
      tx.set(txRef, {
        id: txId,
        walletUid: requesterUid,
        type: 'RENDICION_APROBADA',
        amountClp: debitAmount,
        balanceAfterClp: nextWalletBalance,
        referenceId: cleanId,
        projectName,
        note: `Descuento aprobado por Finanzas (${authData.rendicionNumber || cleanId})`,
        actorEmail: actorEmail.slice(0, 120),
        createdAtMillis: nowMs,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    }

    resolvedResult = {
      financeStatus: 'APROBADA_FINANZAS',
      settlementType: finalSettlementType,
      settlementAmount: finalSettlementAmount,
      returnStatus: nextReturnStatus,
      accountingArchiveStatus: nextArchiveStatus,
      debitedAmount: debitAmount,
    };
  });

  return resolvedResult;
}

// Stage 7b: Worker uploads bank transfer receipt + signature for Devolución
export async function submitAuthorizationReturnProof(
  authorizationId,
  { workerSignatureDataUrl = '', returnReceiptDataUrl = '', comment = '' } = {}
) {
  requireUser();
  const cleanId = String(authorizationId || '').trim();
  if (!cleanId) throw new Error('Rendición inválida.');
  const cleanSig = String(workerSignatureDataUrl || '').trim().slice(0, 350000);
  if (!cleanSig.startsWith('data:image/png;base64,') || cleanSig.length <= 40) {
    throw new Error('Se requiere tu firma para respaldar la devolución.');
  }
  const cleanProof = String(returnReceiptDataUrl || '').trim().slice(0, 800000);
  if (!isValidProofDataUrlString(cleanProof)) {
    throw new Error('Debes adjuntar el comprobante bancario de la devolución.');
  }
  const nowMs = Date.now();
  await commitWriteQueued(
    updateDoc(doc(db, 'expenseAuthorizations', cleanId), {
      returnStatus: 'DEVOLUCION_ENVIADA',
      accountingArchiveStatus: 'PENDIENTE_ARCHIVO',
      returnWorkerSignatureDataUrl: cleanSig,
      returnReceiptDataUrl: cleanProof,
      returnSubmittedAtMillis: nowMs,
      returnComment: String(comment || '').trim().slice(0, 400),
      updatedAt: serverTimestamp(),
    })
  );
}

// Stage 7c: Finanzas validates Devolución & marks PENDIENTE_ARCHIVO for Contabilidad
export async function validateAuthorizationReturnAndSendToArchive(
  authorizationId,
  { comment = '' } = {}
) {
  const { email } = requireUser();
  const cleanId = String(authorizationId || '').trim();
  if (!cleanId) throw new Error('Rendición inválida.');
  const cleanNote = String(comment || '').trim().slice(0, 400);
  const authRef = doc(db, 'expenseAuthorizations', cleanId);
  const snap = await getDocCacheFirst(authRef);
  if (snap?.exists?.() !== true) throw new Error('La rendición ya no existe.');
  const existing = snap.data() || {};
  await commitWriteQueued(
    updateDoc(authRef, {
      returnStatus: 'DEVOLUCION_VALIDADA',
      accountingArchiveStatus: 'PENDIENTE_ARCHIVO',
      financeComment: cleanNote || existing.financeComment || `Devolución validada por ${normalizeEmail(email)}`,
      updatedAt: serverTimestamp(),
    })
  );
}

// Stage 8: Contabilidad Archive & Close (ARCHIVADA_CERRADA)
export async function archiveAndCloseExpenseAuthorization(
  authorizationId,
  { comment = '', accountingHeadName = '' } = {}
) {
  const { email } = requireUser();
  const cleanId = String(authorizationId || '').trim();
  if (!cleanId) throw new Error('Rendición inválida.');
  const nowMs = Date.now();
  const actorEmail = normalizeEmail(email);
  const cleanComment = String(comment || '').trim().slice(0, 400) || `Archivada y cerrada por ${accountingHeadName || actorEmail}`;
  await commitWriteQueued(
    updateDoc(doc(db, 'expenseAuthorizations', cleanId), {
      accountingArchiveStatus: 'ARCHIVADA_CERRADA',
      accountingArchivedAtMillis: nowMs,
      accountingArchiveComment: cleanComment,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function deleteExpenseAuthorization(authorizationId) {
  requireUser();
  const cleanId = String(authorizationId || '').trim();
  if (!cleanId) return;
  await commitWriteQueued(deleteDoc(doc(db, 'expenseAuthorizations', cleanId)));
}

export function observeExpenseWallet(uid, onData, onError) {
  const cleanUid = String(uid || '').trim();
  if (!cleanUid) {
    onData(normalizeExpenseWallet(null));
    return () => {};
  }
  return onSnapshot(
    doc(db, 'expenseWallets', cleanUid),
    (snap) => {
      if (!snap.exists()) {
        onData(normalizeExpenseWallet({ userId: cleanUid }, cleanUid));
        return;
      }
      onData(normalizeExpenseWallet(snap.data() || {}, snap.id));
    },
    (err) => {
      onError?.(err);
    }
  );
}

export async function ensureZeroExpenseWalletInitialized(uid, email) {
  const { uid: authUid, email: authEmail } = requireUser();
  const cleanUid = String(uid || authUid || '').trim();
  const cleanEmail = normalizeEmail(email || authEmail || '').slice(0, 120);
  if (!cleanUid || cleanUid !== authUid || !cleanEmail.includes('@')) return;
  const ref = doc(db, 'expenseWallets', cleanUid);
  const snap = await getDocCacheFirst(ref);
  if (snap?.exists?.() !== true) {
    await commitWriteQueued(
      setDoc(ref, {
        userId: cleanUid,
        userEmail: cleanEmail,
        balanceClp: 0,
        totalCreditedClp: 0,
        totalDebitedClp: 0,
        lastAdvanceId: '',
        lastAuthId: '',
        lastTxId: '',
        lastMovementAtMillis: 0,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      })
    );
  }
}

export function observeExpenseWalletTransactions(uid, onData, onError) {
  const cleanUid = String(uid || '').trim();
  if (!cleanUid) {
    onData([]);
    return () => {};
  }
  return onSnapshot(
    collection(db, 'expenseWallets', cleanUid, 'transactions'),
    (snap) => {
      const list = snap.docs
        .map((d) => normalizeExpenseWalletTransaction(d.data() || {}, d.id))
        .sort((a, b) => (b.createdAtMillis || 0) - (a.createdAtMillis || 0));
      onData(list);
    },
    (err) => {
      onError?.(err);
    }
  );
}

function sortExpenseAdvancesDesc(list = []) {
  const scoreOf = (a) =>
    Math.max(
      a.requestedAtMillis || 0,
      a.supervisorApprovedAtMillis || 0,
      a.sentToFinanceAtMillis || 0,
      a.financeApprovedAtMillis || 0,
      a.sentToAccountingAtMillis || 0,
      a.accountingApprovedAtMillis || 0
    );
  return [...list].sort((a, b) => scoreOf(b) - scoreOf(a));
}

export function observeExpenseAdvancesForActor(
  { uid = '', email = '', isFinanceHead = false, isAccountingHead = false, isPlatinum = false } = {},
  onData,
  onError
) {
  const cleanUid = String(uid || '').trim();
  const cleanEmail = normalizeEmail(email);
  if (!cleanUid || !cleanEmail) {
    onData([]);
    return () => {};
  }
  if (isFinanceHead || isAccountingHead || isPlatinum) {
    return onSnapshot(
      collection(db, 'expenseAdvances'),
      (snap) => {
        const list = snap.docs.map((d) => normalizeExpenseAdvance(d.data() || {}, d.id));
        onData(sortExpenseAdvancesDesc(list));
      },
      (err) => {
        onError?.(err);
      }
    );
  }

  let mineDocs = [];
  let approverDocs = [];
  let chainDocs = [];
  const emitCombined = () => {
    const byId = new Map();
    for (const item of [...mineDocs, ...approverDocs, ...chainDocs]) {
      if (item?.id) byId.set(item.id, item);
    }
    onData(sortExpenseAdvancesDesc(Array.from(byId.values())));
  };

  const unsubMine = onSnapshot(
    query(collection(db, 'expenseAdvances'), where('requesterUid', '==', cleanUid)),
    (snap) => {
      mineDocs = snap.docs.map((d) => normalizeExpenseAdvance(d.data() || {}, d.id));
      emitCombined();
    },
    (err) => {
      mineDocs = [];
      emitCombined();
      onError?.(err);
    }
  );

  const unsubApprover = onSnapshot(
    query(collection(db, 'expenseAdvances'), where('approverEmail', '==', cleanEmail)),
    (snap) => {
      approverDocs = snap.docs.map((d) => normalizeExpenseAdvance(d.data() || {}, d.id));
      emitCombined();
    },
    (err) => {
      approverDocs = [];
      emitCombined();
      onError?.(err);
    }
  );

  const unsubChain = onSnapshot(
    query(collection(db, 'expenseAdvances'), where('chainEmails', 'array-contains', cleanEmail)),
    (snap) => {
      chainDocs = snap.docs.map((d) => normalizeExpenseAdvance(d.data() || {}, d.id));
      emitCombined();
    },
    (err) => {
      chainDocs = [];
      emitCombined();
      onError?.(err);
    }
  );

  return () => {
    unsubMine();
    unsubApprover();
    unsubChain();
  };
}

export async function submitOrResubmitExpenseAdvance({
  existingAdvanceId = '',
  requesterName = '',
  requesterRut = '',
  requesterRole = '',
  projectId = '',
  projectName = '',
  amount = 0,
  reason = '',
  requesterSignatureDataUrl = '',
  approverEmail = '',
  approverName = '',
  approverRole = '',
  financeHeadEmail = '',
  accountingHeadEmail = '',
} = {}) {
  const { uid, email } = requireUser();
  const actorEmail = normalizeEmail(email);
  const targetApprover = normalizeEmail(approverEmail);
  if (!targetApprover.includes('@')) {
    throw new Error('Selecciona un supervisor o superior válido.');
  }
  if (targetApprover === actorEmail) {
    throw new Error('No puedes seleccionarte a ti mismo para autorizar el anticipo.');
  }
  const cleanAmount = Number(amount);
  if (!Number.isFinite(cleanAmount) || cleanAmount <= 0 || cleanAmount > 1_000_000_000) {
    throw new Error('Ingresa un monto válido mayor a $0.');
  }
  const cleanReason = String(reason || '').trim().slice(0, 500);
  if (!cleanReason) {
    throw new Error('Ingresa el motivo del anticipo.');
  }
  const cleanSig = String(requesterSignatureDataUrl || '').trim().slice(0, 350000);
  if (!cleanSig.startsWith('data:image/png;base64,') || cleanSig.length <= 40) {
    throw new Error('Se requiere tu firma para enviar la solicitud de anticipo.');
  }

  const cleanFin = normalizeEmail(financeHeadEmail).slice(0, 120);
  const cleanAcc = normalizeEmail(accountingHeadEmail).slice(0, 120);
  const chain = buildAdvanceChainEmails(actorEmail, targetApprover, cleanFin, cleanAcc);
  const nowMs = Date.now();
  const docId = isValidFirestoreId(existingAdvanceId) ? existingAdvanceId : makeSubId('expadv');
  const ref = doc(db, 'expenseAdvances', docId);
  const existingSnap = existingAdvanceId ? await getDocCacheFirst(ref) : null;

  const fields = {
    requesterUid: uid,
    requesterEmail: actorEmail.slice(0, 120),
    requesterName: String(requesterName || '').trim().slice(0, 100),
    requesterRut: String(requesterRut || '').trim().slice(0, 30),
    requesterRole: String(requesterRole || '').trim().slice(0, 80),
    projectId: String(projectId || '').trim().slice(0, 128),
    projectName: String(projectName || '').trim().slice(0, 120),
    amount: cleanAmount,
    reason: cleanReason,
    status: 'PENDIENTE_SUPERVISOR',
    requesterSignatureDataUrl: cleanSig,
    approverEmail: targetApprover.slice(0, 120),
    approverUid: '',
    approverName: String(approverName || '').trim().slice(0, 100),
    approverRole: String(approverRole || '').trim().slice(0, 80),
    approverSignatureDataUrl: '',
    supervisorResolvedDateIso: '',
    supervisorComment: '',
    supervisorApprovedAtMillis: 0,
    sentToFinanceAtMillis: 0,
    sentToFinanceByEmail: '',
    financeHeadEmail: cleanFin,
    financeHeadName: '',
    financeSignatureDataUrl: '',
    financeResolvedDateIso: '',
    financeComment: '',
    financeApprovedAtMillis: 0,
    sentToAccountingAtMillis: 0,
    sentToAccountingByEmail: '',
    accountingHeadEmail: cleanAcc,
    accountingHeadName: '',
    accountingSignatureDataUrl: '',
    accountingResolvedDateIso: '',
    accountingComment: '',
    accountingApprovedAtMillis: 0,
    transferReceiptDataUrl: '',
    transferDateIso: '',
    transferNote: '',
    rejectedByRole: '',
    rejectedByName: '',
    rejectionComment: '',
    chainEmails: chain,
    unreadRejectionForEmails: [],
    walletCredited: false,
    walletTransactionId: '',
    requestedAtMillis: nowMs,
    updatedAt: serverTimestamp(),
  };

  if (existingSnap?.exists?.() === true) {
    await commitWriteQueued(updateDoc(ref, fields));
  } else {
    await commitWriteQueued(setDoc(ref, { ...fields, createdAt: serverTimestamp() }));
  }
  return normalizeExpenseAdvance({ ...fields, id: docId }, docId);
}

export async function resolveAdvanceAsSupervisor(
  advanceId,
  {
    approve = true,
    signatureDataUrl = '',
    comment = '',
    approverName = '',
    approverRole = 'Supervisor',
    financeHeadEmail = '',
    accountingHeadEmail = '',
  } = {}
) {
  const { uid, email } = requireUser();
  const actorEmail = normalizeEmail(email);
  const cleanId = String(advanceId || '').trim();
  if (!cleanId) throw new Error('Solicitud inválida.');
  const cleanComment = String(comment || '').trim().slice(0, 400);
  const cleanSig = String(signatureDataUrl || '').trim().slice(0, 350000);
  if (approve && (!cleanSig.startsWith('data:image/png;base64,') || cleanSig.length <= 40)) {
    throw new Error('Se requiere tu firma para aprobar el anticipo.');
  }
  if (!approve && !cleanComment) {
    throw new Error('Ingresa el motivo del rechazo.');
  }
  const ref = doc(db, 'expenseAdvances', cleanId);
  const snap = await getDocCacheFirst(ref);
  if (!snap?.exists?.()) throw new Error('No se encontró la solicitud.');
  const data = snap.data() || {};
  const finEmail = normalizeEmail(financeHeadEmail || data.financeHeadEmail || '').slice(0, 120);
  const accEmail = normalizeEmail(accountingHeadEmail || data.accountingHeadEmail || '').slice(0, 120);
  const updatedChain = buildAdvanceChainEmails(
    ...(Array.isArray(data.chainEmails) ? data.chainEmails : []),
    data.requesterEmail,
    actorEmail,
    finEmail,
    accEmail
  );
  const cleanName = String(approverName || '').trim().slice(0, 100) || actorEmail;
  const cleanRole = String(approverRole || '').trim().slice(0, 80) || 'Supervisor';
  const todayIso = currentTodayDateKey();
  const nowMs = Date.now();

  if (approve) {
    await commitWriteQueued(
      updateDoc(ref, {
        approverUid: uid,
        approverName: cleanName,
        approverRole: cleanRole,
        approverSignatureDataUrl: cleanSig,
        supervisorResolvedDateIso: todayIso,
        supervisorComment: cleanComment,
        supervisorApprovedAtMillis: nowMs,
        financeHeadEmail: finEmail,
        accountingHeadEmail: accEmail,
        status: 'APROBADA_SUPERVISOR_POR_ENVIAR',
        chainEmails: updatedChain,
        unreadRejectionForEmails: [],
        updatedAt: serverTimestamp(),
      })
    );
  } else {
    const notify = updatedChain.filter((em) => em !== actorEmail);
    await commitWriteQueued(
      updateDoc(ref, {
        approverUid: uid,
        approverName: cleanName,
        approverRole: cleanRole,
        supervisorResolvedDateIso: todayIso,
        supervisorComment: cleanComment,
        rejectedByRole: 'Supervisor',
        rejectedByName: cleanName,
        rejectionComment: cleanComment,
        status: 'RECHAZADA_SUPERVISOR',
        chainEmails: updatedChain,
        unreadRejectionForEmails: notify.length ? notify : [normalizeEmail(data.requesterEmail)].filter(Boolean),
        updatedAt: serverTimestamp(),
      })
    );
  }
}

export async function confirmAdvanceSentToFinance(advanceId, { financeHeadEmail = '' } = {}) {
  const { email } = requireUser();
  const actorEmail = normalizeEmail(email);
  const cleanId = String(advanceId || '').trim();
  if (!cleanId) throw new Error('Solicitud inválida.');
  const ref = doc(db, 'expenseAdvances', cleanId);
  const snap = await getDocCacheFirst(ref);
  if (!snap?.exists?.()) throw new Error('No se encontró la solicitud.');
  const data = snap.data() || {};
  const finEmail = normalizeEmail(financeHeadEmail || data.financeHeadEmail || '').slice(0, 120);
  const updatedChain = buildAdvanceChainEmails(
    ...(Array.isArray(data.chainEmails) ? data.chainEmails : []),
    actorEmail,
    finEmail
  );
  await commitWriteQueued(
    updateDoc(ref, {
      status: 'ENVIADA_A_FINANZAS',
      sentToFinanceAtMillis: Date.now(),
      sentToFinanceByEmail: actorEmail.slice(0, 120),
      financeHeadEmail: finEmail,
      chainEmails: updatedChain,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function resolveAdvanceAsFinance(
  advanceId,
  {
    approve = true,
    transferReceiptDataUrl = '',
    transferDateIso = '',
    transferNote = '',
    comment = '',
    financeHeadName = '',
    accountingHeadEmail = '',
  } = {}
) {
  const { email } = requireUser();
  const actorEmail = normalizeEmail(email);
  const cleanId = String(advanceId || '').trim();
  if (!cleanId) throw new Error('Solicitud inválida.');
  const cleanComment = String(comment || '').trim().slice(0, 400);
  const cleanReceipt = String(transferReceiptDataUrl || '').trim().slice(0, 800000);
  if (approve && !isValidProofDataUrlString(cleanReceipt)) {
    throw new Error('Debes adjuntar el comprobante bancario del depósito antes de aprobar el anticipo.');
  }
  if (!approve && !cleanComment) {
    throw new Error('Ingresa el motivo del rechazo.');
  }
  const advRef = doc(db, 'expenseAdvances', cleanId);
  const cleanName = String(financeHeadName || '').trim().slice(0, 100) || actorEmail;
  const todayIso = currentTodayDateKey();
  const cleanTransferDate = sanitizeIsoDateKey(transferDateIso) || todayIso;
  const cleanTransferNote = String(transferNote || '').trim().slice(0, 300);
  const nowMs = Date.now();

  if (!approve) {
    const snap = await getDocCacheFirst(advRef);
    if (!snap?.exists?.()) throw new Error('No se encontró la solicitud.');
    const data = snap.data() || {};
    const accEmail = normalizeEmail(accountingHeadEmail || data.accountingHeadEmail || '').slice(0, 120);
    const updatedChain = buildAdvanceChainEmails(
      ...(Array.isArray(data.chainEmails) ? data.chainEmails : []),
      data.requesterEmail,
      data.approverEmail,
      actorEmail,
      accEmail
    );
    const notify = updatedChain.filter((em) => em !== actorEmail);
    await commitWriteQueued(
      updateDoc(advRef, {
        financeHeadEmail: actorEmail.slice(0, 120),
        financeHeadName: cleanName,
        financeSignatureDataUrl: '',
        financeResolvedDateIso: todayIso,
        financeComment: cleanComment,
        rejectedByRole: 'Jefa de Finanzas',
        rejectedByName: cleanName,
        rejectionComment: cleanComment,
        status: 'RECHAZADA_FINANZAS',
        chainEmails: updatedChain,
        unreadRejectionForEmails: notify.length
          ? notify
          : buildAdvanceChainEmails(data.requesterEmail, data.approverEmail),
        walletCredited: false,
        updatedAt: serverTimestamp(),
      })
    );
    return;
  }

  await runTransaction(db, async (tx) => {
    const advSnap = await tx.get(advRef);
    if (!advSnap.exists()) throw new Error('No se encontró la solicitud.');
    const adv = advSnap.data() || {};
    if (adv.status === 'APROBADA_FINANZAS_POR_ENVIAR' && adv.walletCredited === true) return;
    if (adv.status !== 'ENVIADA_A_FINANZAS') {
      throw new Error('El anticipo debe estar en bandeja de Finanzas para aprobarse y depositarse.');
    }

    const requesterUid = String(adv.requesterUid || '').trim();
    const requesterEmail = normalizeEmail(adv.requesterEmail || '');
    const amount = Math.max(0, Number(adv.amount) || 0);
    if (!requesterUid || !requesterEmail || amount <= 0) {
      throw new Error('Datos inválidos del solicitante o monto.');
    }

    const txId = `cred_${cleanId}`;
    const walletRef = doc(db, 'expenseWallets', requesterUid);
    const txRef = doc(db, 'expenseWallets', requesterUid, 'transactions', txId);

    const walletSnap = await tx.get(walletRef);
    const existingTxSnap = await tx.get(txRef);
    if (existingTxSnap.exists()) {
      throw new Error('Este anticipo ya fue acreditado anteriormente.');
    }

    const curBal = walletSnap.exists() ? Math.max(0, Number(walletSnap.data()?.balanceClp) || 0) : 0;
    const curCred = walletSnap.exists() ? Math.max(0, Number(walletSnap.data()?.totalCreditedClp) || 0) : 0;
    const curDeb = walletSnap.exists() ? Math.max(0, Number(walletSnap.data()?.totalDebitedClp) || 0) : 0;
    const nextBal = curBal + amount;
    const nextCred = curCred + amount;

    const accEmail = normalizeEmail(accountingHeadEmail || adv.accountingHeadEmail || '').slice(0, 120);
    const updatedChain = buildAdvanceChainEmails(
      ...(Array.isArray(adv.chainEmails) ? adv.chainEmails : []),
      requesterEmail,
      adv.approverEmail,
      actorEmail,
      accEmail
    );

    tx.update(advRef, {
      financeHeadEmail: actorEmail.slice(0, 120),
      financeHeadName: cleanName,
      financeSignatureDataUrl: '',
      financeResolvedDateIso: todayIso,
      financeComment: cleanComment,
      financeApprovedAtMillis: nowMs,
      accountingHeadEmail: accEmail,
      transferReceiptDataUrl: cleanReceipt,
      transferDateIso: cleanTransferDate,
      transferNote: cleanTransferNote,
      status: 'APROBADA_FINANZAS_POR_ENVIAR',
      walletCredited: true,
      walletTransactionId: txId,
      chainEmails: updatedChain,
      unreadRejectionForEmails: [],
      updatedAt: serverTimestamp(),
    });

    if (walletSnap.exists()) {
      tx.update(walletRef, {
        balanceClp: nextBal,
        totalCreditedClp: nextCred,
        lastAdvanceId: cleanId,
        lastTxId: txId,
        lastMovementAtMillis: nowMs,
        updatedAt: serverTimestamp(),
      });
    } else {
      tx.set(walletRef, {
        userId: requesterUid,
        userEmail: requesterEmail.slice(0, 120),
        balanceClp: nextBal,
        totalCreditedClp: nextCred,
        totalDebitedClp: curDeb,
        lastAdvanceId: cleanId,
        lastAuthId: '',
        lastTxId: txId,
        lastMovementAtMillis: nowMs,
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
      });
    }

    tx.set(txRef, {
      id: txId,
      walletUid: requesterUid,
      type: 'ANTICIPO_APROBADO',
      amountClp: amount,
      balanceAfterClp: nextBal,
      referenceId: cleanId,
      projectName: String(adv.projectName || '').trim().slice(0, 120),
      note: String(adv.reason || '').trim().slice(0, 200) || 'Anticipo depositado y abonado por Finanzas',
      actorEmail: actorEmail.slice(0, 120),
      createdAtMillis: nowMs,
      createdAt: serverTimestamp(),
      updatedAt: serverTimestamp(),
    });
  });
}

export async function confirmAdvanceSentToAccounting(advanceId, { accountingHeadEmail = '' } = {}) {
  const { email } = requireUser();
  const actorEmail = normalizeEmail(email);
  const cleanId = String(advanceId || '').trim();
  if (!cleanId) throw new Error('Solicitud inválida.');
  const ref = doc(db, 'expenseAdvances', cleanId);
  const snap = await getDocCacheFirst(ref);
  if (!snap?.exists?.()) throw new Error('No se encontró la solicitud.');
  const data = snap.data() || {};
  const accEmail = normalizeEmail(accountingHeadEmail || data.accountingHeadEmail || '').slice(0, 120);
  const updatedChain = buildAdvanceChainEmails(
    ...(Array.isArray(data.chainEmails) ? data.chainEmails : []),
    actorEmail,
    accEmail
  );
  await commitWriteQueued(
    updateDoc(ref, {
      status: 'ENVIADA_A_CONTABILIDAD',
      sentToAccountingAtMillis: Date.now(),
      sentToAccountingByEmail: actorEmail.slice(0, 120),
      accountingHeadEmail: accEmail,
      chainEmails: updatedChain,
      updatedAt: serverTimestamp(),
    })
  );
}

export async function finalizeAdvanceAsAccounting(
  advanceId,
  {
    approve = true,
    accountingSignatureDataUrl = '',
    comment = '',
    accountingHeadName = '',
  } = {}
) {
  const { email } = requireUser();
  const actorEmail = normalizeEmail(email);
  const cleanId = String(advanceId || '').trim();
  if (!cleanId) throw new Error('Solicitud inválida.');
  const cleanComment = String(comment || '').trim().slice(0, 400);
  if (!approve && !cleanComment) {
    throw new Error('Ingresa el motivo del rechazo.');
  }
  const cleanSig = String(accountingSignatureDataUrl || '').trim().slice(0, 350000);
  if (approve && (!cleanSig.startsWith('data:image/png;base64,') || cleanSig.length <= 40)) {
    throw new Error('Se requiere la 3ra firma de Contabilidad para cerrar el anticipo.');
  }

  const advRef = doc(db, 'expenseAdvances', cleanId);
  const snap = await getDocCacheFirst(advRef);
  if (!snap?.exists?.()) throw new Error('No se encontró la solicitud.');
  const data = snap.data() || {};
  const cleanAccName = String(accountingHeadName || '').trim().slice(0, 100) || actorEmail;
  const todayIso = currentTodayDateKey();
  const nowMs = Date.now();
  const updatedChain = buildAdvanceChainEmails(
    ...(Array.isArray(data.chainEmails) ? data.chainEmails : []),
    data.requesterEmail,
    data.approverEmail,
    data.financeHeadEmail,
    actorEmail
  );

  if (!approve) {
    const notify = updatedChain.filter((em) => em !== actorEmail);
    await commitWriteQueued(
      updateDoc(advRef, {
        accountingHeadEmail: actorEmail.slice(0, 120),
        accountingHeadName: cleanAccName,
        accountingSignatureDataUrl: '',
        accountingResolvedDateIso: todayIso,
        accountingComment: cleanComment,
        rejectedByRole: 'Jefa de Contabilidad',
        rejectedByName: cleanAccName,
        rejectionComment: cleanComment,
        status: 'RECHAZADA_CONTABILIDAD',
        chainEmails: updatedChain,
        unreadRejectionForEmails: notify.length
          ? notify
          : buildAdvanceChainEmails(data.requesterEmail, data.approverEmail, data.financeHeadEmail),
        walletCredited: !!data.walletCredited,
        updatedAt: serverTimestamp(),
      })
    );
    return;
  }

  if (data.status === 'CONTABILIZADA_APROBADA' && data.walletCredited === true) return;
  if (data.status !== 'ENVIADA_A_CONTABILIDAD') {
    throw new Error('El anticipo debe estar en bandeja de Contabilidad para firmarse y archivarse.');
  }
  if (data.walletCredited !== true || !isValidProofDataUrlString(data.transferReceiptDataUrl || '')) {
    throw new Error('El anticipo aún no cuenta con el comprobante de depósito acreditado por Finanzas.');
  }

  await commitWriteQueued(
    updateDoc(advRef, {
      accountingHeadEmail: actorEmail.slice(0, 120),
      accountingHeadName: cleanAccName,
      accountingSignatureDataUrl: cleanSig,
      accountingResolvedDateIso: todayIso,
      accountingComment: cleanComment,
      accountingApprovedAtMillis: nowMs,
      status: 'CONTABILIZADA_APROBADA',
      chainEmails: updatedChain,
      unreadRejectionForEmails: [],
      updatedAt: serverTimestamp(),
    })
  );
}

export async function acknowledgeAdvanceRejection(advanceId) {
  const { email } = requireUser();
  const actorEmail = normalizeEmail(email);
  const cleanId = String(advanceId || '').trim();
  if (!cleanId || !actorEmail) return;
  await commitWriteQueued(
    updateDoc(doc(db, 'expenseAdvances', cleanId), {
      unreadRejectionForEmails: arrayRemove(actorEmail),
      updatedAt: serverTimestamp(),
    })
  );
}

export function observeAttendanceBitacoras(emailLower, uid, isWorkspacePlatinum, onData, onError) {
  const cleanEmail = normalizeEmail(emailLower);
  const cleanUid = String(uid || '').trim();
  if (!cleanEmail || !cleanUid) {
    onData([]);
    return () => {};
  }
  const ownerMap = new Map();
  const selfMap = new Map();
  const allMap = new Map();
  let ownerSettled = false;
  let selfSettled = false;
  let allSettled = !isWorkspacePlatinum;

  const emit = () => {
    if (!ownerSettled || !selfSettled || !allSettled) return;
    const merged = new Map([...allMap, ...ownerMap, ...selfMap]);
    const list = [...merged.values()].sort(
      (a, b) => String(b.dateKey).localeCompare(String(a.dateKey)) || String(a.userName).localeCompare(String(b.userName))
    );
    onData(list);
  };

  const unsubOwner = onSnapshot(
    query(collection(db, 'attendanceBitacoras'), where('ownerId', '==', cleanUid)),
    { includeMetadataChanges: true },
    (snap) => {
      ownerMap.clear();
      snap.docs.forEach((d) => ownerMap.set(d.id, normalizeDailyBitacora(d.id, d.data() || {})));
      ownerSettled = true;
      emit();
    },
    (err) => {
      ownerSettled = true;
      emit();
      onError?.(err);
    }
  );

  const unsubSelf = onSnapshot(
    query(collection(db, 'attendanceBitacoras'), where('userEmail', '==', cleanEmail)),
    { includeMetadataChanges: true },
    (snap) => {
      selfMap.clear();
      snap.docs.forEach((d) => selfMap.set(d.id, normalizeDailyBitacora(d.id, d.data() || {})));
      selfSettled = true;
      emit();
    },
    (err) => {
      selfSettled = true;
      emit();
      onError?.(err);
    }
  );

  let unsubAll = () => {};
  if (isWorkspacePlatinum) {
    unsubAll = onSnapshot(
      collection(db, 'attendanceBitacoras'),
      { includeMetadataChanges: true },
      (snap) => {
        allMap.clear();
        snap.docs.forEach((d) => allMap.set(d.id, normalizeDailyBitacora(d.id, d.data() || {})));
        allSettled = true;
        emit();
      },
      (err) => {
        allSettled = true;
        emit();
        onError?.(err);
      }
    );
  }

  return () => {
    unsubOwner();
    unsubSelf();
    unsubAll();
  };
}

export async function saveDailyBitacoraAndSyncAttendance({
  member,
  dateKey,
  displayDate,
  monthKey,
  segments = [],
  projects = [],
  fallbackProject = null,
  existingRecordsForDate = [],
  knownWorkerProfiles = [],
  codeCatalog = null,
  latitude = null,
  longitude = null,
}) {
  const { uid, email: actorEmail, displayName: actorAuthName } = requireUser();
  const cleanEmail = normalizeEmail(member?.email) || actorEmail;
  const cleanCode = normalizeUserCode(member?.userCode || '');
  const cleanName = String(member?.displayName || '').trim() ||
    resolveProfileDisplayName(cleanEmail, '', knownWorkerProfiles, projects, cleanCode) ||
    actorAuthName ||
    cleanEmail.split('@')[0];

  const cleanDateKey = sanitizeIsoDateKey(dateKey) || currentTodayDateKey();
  const cleanMonthKey = String(monthKey || '').trim().slice(0, 7) || cleanDateKey.slice(0, 7);
  const parts = cleanDateKey.split('-');
  const cleanDisplayDate = String(displayDate || '').trim().slice(0, 20) ||
    (parts.length === 3 ? `${parts[2]}/${parts[1]}/${parts[0]}` : cleanDateKey);

  const normalizedEntries = applySection11TransferOtRules(segments).slice(0, 40);
  const totals = computeBitacoraDayTotals(normalizedEntries);
  const activeProjects = (projects || []).filter((p) => !p.deleted);
  const syncSummary = computeClassicAttendanceSyncSummary(
    normalizedEntries,
    String(fallbackProject?.id || '').trim()
  );

  const matchedProject =
    activeProjects.find((p) => p.id === syncSummary.projectId) ||
    (fallbackProject && !isStandaloneAttendanceProjectId(fallbackProject.id) ? fallbackProject : null) ||
    activeProjects.find((p) => adminTierForEmail(p, actorEmail) === 'PLATINUM' || isProjectAdmin(p, actorEmail, uid)) ||
    null;

  const targetClassicProject =
    matchedProject ||
    createStandaloneAttendanceProject(
      syncSummary.workType === 'BODEGA' ? STANDALONE_BODEGA_PROJECT_ID : STANDALONE_OFICINA_PROJECT_ID
    );

  const platinumSourceProjectId =
    activeProjects.find(
      (p) =>
        !isStandaloneAttendanceProjectId(p.id) &&
        (adminTierForEmail(p, actorEmail) === 'PLATINUM' ||
          p.ownerId === uid ||
          normalizeEmail(p.ownerEmail) === actorEmail)
    )?.id ||
    matchedProject?.id ||
    targetClassicProject.id ||
    STANDALONE_OFICINA_PROJECT_ID;

  const primaryFieldSeg =
    normalizedEntries.find((s) => s.activityCode === '1100') ||
    normalizedEntries.find((s) => s.projectId || s.projectName) ||
    null;
  const primaryProj = activeProjects.find((p) => p.id === primaryFieldSeg?.projectId) || matchedProject;
  const primaryProjectName =
    String(primaryFieldSeg?.projectName || '').trim() ||
    String(primaryProj?.name || '').trim() ||
    targetClassicProject.name;
  const primaryCostCenter =
    String(primaryFieldSeg?.costCenter || '').trim() ||
    String(primaryProj?.code || '').trim() ||
    primaryProjectName;

  const existingClassicRecord = (existingRecordsForDate || []).find(
    (r) =>
      r.dateKey === cleanDateKey &&
      recordBelongsToUser(r, cleanEmail === actorEmail ? uid : '', cleanEmail, cleanCode, knownWorkerProfiles)
  ) || null;

  const effectiveClassicProject = existingClassicRecord
    ? activeProjects.find((p) => p.id === existingClassicRecord.projectId) ||
      (isStandaloneAttendanceProjectId(existingClassicRecord.projectId)
        ? createStandaloneAttendanceProject(existingClassicRecord.projectId)
        : targetClassicProject)
    : targetClassicProject;

  const docId = bitacoraDocId(cleanDateKey, cleanEmail);
  const bitacoraRef = doc(db, 'attendanceBitacoras', docId);
  const existingSnap = await getDocCacheFirst(bitacoraRef);
  const existingData = existingSnap?.exists?.() ? existingSnap.data() || {} : null;
  const ownerToStore = existingData?.ownerId || uid;
  const targetUserId = cleanEmail === actorEmail ? uid : attendanceMemberKeyId(cleanEmail);
  const nowMs = Date.now();

  const payload = {
    ownerId: ownerToStore,
    sourceProjectId: String(platinumSourceProjectId).slice(0, 128),
    userId: String(targetUserId).slice(0, 128),
    userEmail: cleanEmail.slice(0, 120),
    userName: cleanName.slice(0, 100),
    ...(cleanCode ? { userCode: cleanCode.slice(0, 30) } : {}),
    dateKey: cleanDateKey,
    displayDate: cleanDisplayDate,
    monthKey: cleanMonthKey,
    primaryProjectId: String(primaryProj?.id || primaryFieldSeg?.projectId || '').slice(0, 128),
    primaryProjectName: primaryProjectName.slice(0, 120),
    primaryCostCenter: primaryCostCenter.slice(0, 120),
    entryTime: normalizeTimeHhMm(syncSummary.entryTime),
    lunchTime: normalizeTimeHhMm(syncSummary.lunchTime),
    exitTime: normalizeTimeHhMm(syncSummary.exitTime),
    totalEffectiveMinutes: Math.max(0, Math.min(1440, totals.effectiveMinutes)),
    deviationMinutes: Math.max(0, Math.min(1440, totals.deviationMinutes)),
    standbyMinutes: Math.max(0, Math.min(1440, totals.standbyMinutes)),
    overtime50Minutes: Math.max(0, Math.min(1440, totals.overtime50Minutes)),
    overtime100Minutes: Math.max(0, Math.min(1440, totals.overtime100Minutes)),
    isFullDayAbsence: !!totals.isFullDayAbsence,
    absenceCode: String(totals.absenceCode || '').slice(0, 10),
    syncedWorkType: syncSummary.workType || 'PROYECTO',
    syncedModality: syncSummary.modality || 'NORMAL',
    markedByEmail: actorEmail.slice(0, 120),
    markedByName: String(actorAuthName || cleanName).slice(0, 100),
    approvedByEmail: String(existingData?.approvedByEmail || '').slice(0, 120),
    approvedByName: String(existingData?.approvedByName || '').slice(0, 100),
    updatedAtMillis: nowMs,
    entries: sortBitacoraSegments(normalizedEntries).map((s) => {
      const out = {
        id: s.id,
        activityCode: s.activityCode,
        deviationCode: s.deviationCode,
        hourType: s.hourType,
        projectId: s.projectId,
        projectName: s.projectName,
        costCenter: s.costCenter,
        wtg: s.wtg,
        ot: s.ot,
        startTime: s.startTime,
        endTime: s.endTime,
        isActive: !!s.isActive,
        description: s.description,
        backupNote: s.backupNote,
        supervisorAuthName: s.supervisorAuthName,
        templateLockedNoHe: !!s.templateLockedNoHe,
      };
      if (s.backupPhotoDataUrl) out.backupPhotoDataUrl = s.backupPhotoDataUrl;
      return out;
    }),
    updatedAt: serverTimestamp(),
  };

  if (existingData) {
    const updatePayload = { ...payload };
    delete updatePayload.ownerId;
    delete updatePayload.userEmail;
    delete updatePayload.dateKey;
    await commitWriteQueued(updateDoc(bitacoraRef, updatePayload));
  } else {
    await commitWriteQueued(setDoc(bitacoraRef, { ...payload, createdAt: serverTimestamp() }));
  }

  let syncResult = null;
  let syncWarning = '';
  if (normalizedEntries.length > 0 || existingClassicRecord) {
    const isStandaloneClassic = isStandaloneAttendanceProjectId(effectiveClassicProject?.id);
    const safeClassicWorkType =
      isStandaloneClassic && syncSummary.workType === 'PROYECTO' ? 'OFICINA' : syncSummary.workType;
    const safeClassicModality = isStandaloneClassic ? 'NORMAL' : syncSummary.modality;
    try {
      syncResult = await upsertAttendanceBatch({
        project: effectiveClassicProject,
        members: [{ email: cleanEmail, displayName: cleanName, userCode: cleanCode }],
        dateKey: cleanDateKey,
        displayDate: cleanDisplayDate,
        monthKey: cleanMonthKey,
        entryTime: syncSummary.entryTime,
        exitTime: syncSummary.exitTime,
        lunchTime: syncSummary.lunchTime,
        workType: safeClassicWorkType,
        modality: safeClassicModality,
        latitude,
        longitude,
        note: syncSummary.absenceNote || null,
        existingRecordsForDate,
        knownWorkerProfiles,
        codeCatalog,
        manualTime: true,
      });
    } catch (err) {
      syncWarning = err?.message || 'No se pudo sincronizar con Asistencia Clásica';
    }
  }

  return {
    bitacora: normalizeDailyBitacora(docId, payload),
    syncSummary,
    syncResult,
    syncWarning,
  };
}

export async function seedBitacoraOnClassicEntry({
  project = null,
  members = [],
  dateKey = '',
  displayDate = '',
  monthKey = '',
  entryTimeHhMm = '',
  workType = 'PROYECTO',
  modality = 'NORMAL',
  existingBitacoras = [],
  projects = [],
  knownWorkerProfiles = [],
  wtg = 'WTG 01',
  ot = 'OT-001',
}) {
  const { uid, email: actorEmail, displayName: actorAuthName } = requireUser();
  const cleanDateKey = sanitizeIsoDateKey(dateKey) || currentTodayDateKey();
  const cleanMonthKey = String(monthKey || '').trim().slice(0, 7) || cleanDateKey.slice(0, 7);
  const parts = cleanDateKey.split('-');
  const cleanDisplayDate = String(displayDate || '').trim().slice(0, 20) ||
    (parts.length === 3 ? `${parts[2]}/${parts[1]}/${parts[0]}` : cleanDateKey);
  const snappedStart = snapHhMmToQuarterHour(entryTimeHhMm) || normalizeTimeHhMm(entryTimeHhMm);
  if (!snappedStart) return [];

  const activeProjects = (projects || []).filter((p) => !p.deleted);
  const isStandaloneProj = project && isStandaloneAttendanceProjectId(project.id);
  const platinumSourceProjectId =
    activeProjects.find(
      (p) =>
        !isStandaloneAttendanceProjectId(p.id) &&
        (adminTierForEmail(p, actorEmail) === 'PLATINUM' ||
          p.ownerId === uid ||
          normalizeEmail(p.ownerEmail) === actorEmail)
    )?.id ||
    (!isStandaloneProj ? project?.id : '') ||
    STANDALONE_OFICINA_PROJECT_ID;

  const actCode = initialActivityCodeForWorkType(workType, modality);
  const spec = findBitacoraCode(actCode);
  const isInternal = actCode.startsWith('2');
  const projId = isStandaloneProj ? '' : String(project?.id || '').slice(0, 128);
  const projName = String(project?.name || 'Bodega Central').slice(0, 120);
  const costCenter = String(project?.code || project?.name || 'CT-GES-002').slice(0, 120);
  const list = members.length > 0 ? members : [{ email: actorEmail, displayName: actorAuthName }];
  const saved = [];

  for (const m of list) {
    const cleanEmail = normalizeEmail(m?.email) || actorEmail;
    const existingEntry = (existingBitacoras || []).find(
      (b) => b.dateKey === cleanDateKey && normalizeEmail(b.userEmail) === cleanEmail
    );
    if (existingEntry && Array.isArray(existingEntry.entries) && existingEntry.entries.length > 0) {
      continue;
    }
    const cleanCode = normalizeUserCode(m?.userCode || '');
    const cleanName = String(m?.displayName || '').trim() ||
      resolveProfileDisplayName(cleanEmail, '', knownWorkerProfiles, projects, cleanCode) ||
      actorAuthName ||
      cleanEmail.split('@')[0];

    const seg = normalizeBitacoraSegment({
      id: `seg_entry_${Date.now()}_${saved.length}`,
      activityCode: actCode,
      hourType: actCode === '4200' ? 'StandBy' : 'Normal',
      projectId: projId,
      projectName: projName,
      costCenter,
      wtg: isInternal ? '' : String(wtg || 'WTG 01').trim(),
      ot: isInternal ? '' : String(ot || 'OT-001').trim(),
      startTime: snappedStart,
      endTime: '',
      isActive: true,
      description: `${spec.label} (Ingreso ${snappedStart})`,
      templateLockedNoHe: workType === 'BODEGA',
    });

    const docId = bitacoraDocId(cleanDateKey, cleanEmail);
    const bitacoraRef = doc(db, 'attendanceBitacoras', docId);
    const existingSnap = await getDocCacheFirst(bitacoraRef);
    const existingData = existingSnap?.exists?.() ? existingSnap.data() || {} : null;
    if (existingData && Array.isArray(existingData.entries) && existingData.entries.length > 0) {
      continue;
    }

    const nowMs = Date.now();
    const targetUserId = cleanEmail === actorEmail ? uid : attendanceMemberKeyId(cleanEmail);
    const payload = {
      ownerId: existingData?.ownerId || uid,
      sourceProjectId: String(platinumSourceProjectId).slice(0, 128),
      userId: String(targetUserId).slice(0, 128),
      userEmail: cleanEmail.slice(0, 120),
      userName: cleanName.slice(0, 100),
      ...(cleanCode ? { userCode: cleanCode.slice(0, 30) } : {}),
      dateKey: cleanDateKey,
      displayDate: cleanDisplayDate,
      monthKey: cleanMonthKey,
      primaryProjectId: projId,
      primaryProjectName: projName,
      primaryCostCenter: costCenter,
      entryTime: snappedStart,
      lunchTime: '',
      exitTime: '',
      totalEffectiveMinutes: 0,
      deviationMinutes: 0,
      standbyMinutes: 0,
      overtime50Minutes: 0,
      overtime100Minutes: 0,
      isFullDayAbsence: false,
      absenceCode: '',
      syncedWorkType: workType || 'PROYECTO',
      syncedModality: workType === 'PROYECTO' ? (modality || 'NORMAL') : 'NORMAL',
      markedByEmail: actorEmail.slice(0, 120),
      markedByName: String(actorAuthName || cleanName).slice(0, 100),
      approvedByEmail: String(existingData?.approvedByEmail || '').slice(0, 120),
      approvedByName: String(existingData?.approvedByName || '').slice(0, 100),
      updatedAtMillis: nowMs,
      entries: [
        {
          id: seg.id,
          activityCode: seg.activityCode,
          deviationCode: seg.deviationCode,
          hourType: seg.hourType,
          projectId: seg.projectId,
          projectName: seg.projectName,
          costCenter: seg.costCenter,
          wtg: seg.wtg,
          ot: seg.ot,
          startTime: seg.startTime,
          endTime: seg.endTime,
          isActive: !!seg.isActive,
          description: seg.description,
          backupNote: seg.backupNote,
          supervisorAuthName: seg.supervisorAuthName,
          templateLockedNoHe: !!seg.templateLockedNoHe,
        },
      ],
      updatedAt: serverTimestamp(),
    };

    if (existingData) {
      const updatePayload = { ...payload };
      delete updatePayload.ownerId;
      delete updatePayload.userEmail;
      delete updatePayload.dateKey;
      await commitWriteQueued(updateDoc(bitacoraRef, updatePayload));
    } else {
      await commitWriteQueued(setDoc(bitacoraRef, { ...payload, createdAt: serverTimestamp() }));
    }
    saved.push(normalizeDailyBitacora(docId, payload));
  }
  return saved;
}

export async function deleteDailyBitacora(bitacoraId) {
  requireUser();
  const cleanId = String(bitacoraId || '').trim();
  if (!cleanId) return;
  await commitWriteQueued(deleteDoc(doc(db, 'attendanceBitacoras', cleanId)));
}






