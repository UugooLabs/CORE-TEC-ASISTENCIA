import {
  WORK_TYPES,
  clampModalityForWorkType,
  computeProjectSummary,
  normalizeEmail,
  normalizeOptionalPercent,
  normalizePolicy,
  normalizeStageWorkDays,
  normalizeUserCode,
  sanitizeIsoDateKey,
} from './models.js';

export const BACKUP_FORMAT_ID = 'avance_wtg_backup';
export const BACKUP_VERSION = 1;

const DATE_KEY_RE = /^[0-9]{4}-[0-9]{2}-[0-9]{2}$/;
const MONTH_KEY_RE = /^[0-9]{4}-[0-9]{2}$/;
const TIME_RE = /^[0-2][0-9]:[0-5][0-9]$/;
const EMAIL_RE = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
const VALID_ID_RE = /^[a-zA-Z0-9_-]{4,128}$/;

export function isValidFirestoreId(id) {
  return VALID_ID_RE.test(String(id || ''));
}

export function sanitizeTimeOrEmpty(raw) {
  const s = String(raw || '').trim();
  return TIME_RE.test(s) ? s : '';
}

export function sanitizeHoistResult(raw) {
  if (raw === 'CERTIFICADO' || raw === 'NO_CERTIFICADO') return raw;
  return '';
}

export function sanitizeDisplayDate(rawDisplay, dateKey) {
  const s = String(rawDisplay || '').trim();
  if (s.length >= 8 && s.length <= 20) return s;
  if (DATE_KEY_RE.test(dateKey)) {
    const [y, m, d] = dateKey.split('-');
    return `${d}/${m}/${y}`;
  }
  return '01/01/2026';
}

export function sanitizeMonthKey(rawMonth, dateKey) {
  const s = String(rawMonth || '').trim();
  if (MONTH_KEY_RE.test(s)) return s;
  return DATE_KEY_RE.test(dateKey) ? dateKey.slice(0, 7) : '2026-01';
}

export function normalizeWorkType(raw) {
  const up = String(raw || '').trim().toUpperCase();
  return WORK_TYPES[up] ? up : 'PROYECTO';
}

export function summarizeBackupBundle(bundle) {
  const projects = Array.isArray(bundle?.projects) ? bundle.projects : [];
  return {
    projectCount: projects.length,
    taskCount: projects.reduce((acc, p) => acc + (p.tasks?.length || 0), 0),
    attendanceCount: projects.reduce((acc, p) => acc + (p.attendance?.length || 0), 0),
    crewCount: projects.reduce((acc, p) => acc + (p.crews?.length || 0), 0),
    workerProfileCount: Array.isArray(bundle?.workerProfiles) ? bundle.workerProfiles.length : 0,
  };
}

export function buildPortableBackupBundle({
  projects = [],
  tasksByProject = {},
  attendanceByProject = {},
  crewsByProject = {},
  workerProfiles = [],
  exportedByEmail = '',
  includeLargePhotos = true,
}) {
  const activeProjects = projects.filter((p) => !p.deleted);
  return {
    format: BACKUP_FORMAT_ID,
    version: BACKUP_VERSION,
    exportedAtMillis: Date.now(),
    exportedByEmail: normalizeEmail(exportedByEmail),
    projects: activeProjects.map((proj) => {
      const pid = proj.id;
      const tasks = (tasksByProject[pid] || []).filter((t) => !t.deleted).slice(0, 500);
      const attendance = (attendanceByProject[pid] || []).filter((a) => DATE_KEY_RE.test(a.dateKey || ''));
      const crews = (crewsByProject[pid] || []).filter((c) => c.name && Array.isArray(c.members) && c.members.length > 0);
      return {
        originalProjectId: pid,
        name: String(proj.name || 'Proyecto').trim().slice(0, 80),
        code: String(proj.code || '').trim().slice(0, 30),
        siteName: String(proj.siteName || '').trim().slice(0, 80),
        projectType: ['POLIPASTO', 'REPARACION', 'LIMPIEZA'].includes(proj.projectType) ? proj.projectType : 'POLIPASTO',
        displaced: !!proj.displaced,
        startDate: sanitizeIsoDateKey(proj.startDate),
        endDate: sanitizeIsoDateKey(proj.endDate),
        reportManagerName: String(proj.reportManagerName || '').trim().slice(0, 80),
        reportRecipientEmail: String(proj.reportRecipientEmail || '').trim().slice(0, 300),
        reportCcEmails: String(proj.reportCcEmails || '').trim().slice(0, 500),
        attendanceExemptEmails: (Array.isArray(proj.attendanceExemptEmails) ? proj.attendanceExemptEmails : [])
          .map((e) => normalizeEmail(e))
          .filter((e) => EMAIL_RE.test(e))
          .filter((e, i, arr) => arr.indexOf(e) === i)
          .slice(0, 30),
        overtimePolicy: proj.overtimePolicy ? normalizePolicy(proj.overtimePolicy) : null,
        crewRoster: (proj.crewRoster || []).slice(0, 60).map((m) => ({
          email: normalizeEmail(m.email).slice(0, 120),
          displayName: String(m.displayName || '').trim().slice(0, 100),
          userCode: normalizeUserCode(m.userCode),
        })),
        tasks: tasks.map((t, idx) => {
          const outTask = {
            taskId: String(t.id || `task_${idx}`),
            title: String(t.title || 'WTG').trim().slice(0, 100),
            subtitle: String(t.subtitle || '').trim().slice(0, 100),
            sortOrder: Number.isFinite(Number(t.sortOrder)) ? Number(t.sortOrder) : idx,
            progressPercent: Math.max(0, Math.min(100, Number(t.progressPercent || 0))),
            firstPartDate: String(t.firstPartDate || '').trim().slice(0, 32),
            secondPartDate: String(t.secondPartDate || '').trim().slice(0, 32),
            hoistResult: sanitizeHoistResult(t.hoistResult),
            observation: String(t.observation || '').trim().slice(0, 150),
            stages: (t.stages || []).slice(0, 30).map((st, sIdx) => {
              const outSt = {
                stageId: String(st.stageId || `st_${idx}_${sIdx}`).slice(0, 64),
                name: String(st.name || 'Etapa').trim().slice(0, 80),
                completed: !!st.completed,
                completedDate: st.completed ? String(st.completedDate || '').trim().slice(0, 32) : '',
              };
              const planned = String(st.plannedDate || '').trim().slice(0, 32);
              if (planned) outSt.plannedDate = planned;
              const stCal = normalizeOptionalPercent(st.calibratedPercent);
              if (stCal != null) outSt.calibratedPercent = stCal;
              if (Array.isArray(st.workDays) && st.workDays.length > 0) {
                outSt.workDays = normalizeStageWorkDays(st.workDays);
              }
              return outSt;
            }),
          };
          const preWork = normalizeStageWorkDays(t.preRepairWorkDays);
          if (preWork.length > 0) outTask.preRepairWorkDays = preWork;
          const unitCal = normalizeOptionalPercent(t.calibratedProgressPercent);
          if (unitCal != null) outTask.calibratedProgressPercent = unitCal;
          return outTask;
        }),
        attendance: attendance.map((a) => {
          const wt = normalizeWorkType(a.workType);
          const mod = clampModalityForWorkType(wt, a.modality);
          const out = {
            recordId: String(a.id || ''),
            userId: String(a.userId || '').slice(0, 128),
            userEmail: normalizeEmail(a.userEmail || a.userId).slice(0, 120),
            userName: String(a.userName || '').trim().slice(0, 100),
            userCode: normalizeUserCode(a.userCode),
            markedByEmail: normalizeEmail(a.markedByEmail).slice(0, 120),
            markedByName: String(a.markedByName || '').trim().slice(0, 100),
            markedAtMillis: Math.max(0, Number(a.markedAtMillis || 0)),
            projectName: String(a.projectName || proj.name || '').trim().slice(0, 80),
            projectCode: String(a.projectCode || '').trim().slice(0, 30),
            workType: wt,
            customActivityId: wt === 'CUSTOM' ? String(a.customActivityId || '').trim().slice(0, 64) : '',
            modality: mod,
            dateKey: a.dateKey,
            displayDate: sanitizeDisplayDate(a.displayDate, a.dateKey),
            monthKey: sanitizeMonthKey(a.monthKey, a.dateKey),
            entryTime: sanitizeTimeOrEmpty(a.entryTime),
            lunchTime: sanitizeTimeOrEmpty(a.lunchTime),
            exitTime: sanitizeTimeOrEmpty(a.exitTime),
            holiday: !!a.holiday,
            manualTime: !!a.manualTime,
            note: String(a.note || '').trim().slice(0, 150),
          };
          if (typeof a.entryLat === 'number' && Number.isFinite(a.entryLat)) out.entryLat = a.entryLat;
          if (typeof a.entryLon === 'number' && Number.isFinite(a.entryLon)) out.entryLon = a.entryLon;
          if (typeof a.exitLat === 'number' && Number.isFinite(a.exitLat)) out.exitLat = a.exitLat;
          if (typeof a.exitLon === 'number' && Number.isFinite(a.exitLon)) out.exitLon = a.exitLon;
          return out;
        }),
        crews: crews.slice(0, 50).map((c) => ({
          crewId: String(c.id || ''),
          name: String(c.name || '').trim().slice(0, 60),
          members: (c.members || []).slice(0, 30).map((m) => ({
            email: (normalizeEmail(m.email) || normalizeEmail(m.displayName)).slice(0, 120),
            displayName: String(m.displayName || '').trim().slice(0, 100),
            userCode: normalizeUserCode(m.userCode),
          })),
        })),
      };
    }),
    workerProfiles: (workerProfiles || [])
      .filter((wp) => EMAIL_RE.test(normalizeEmail(wp.email)))
      .map((wp) => {
        const em = normalizeEmail(wp.email);
        const rawPhoto = String(wp.photoUrl || '').trim();
        return {
          email: em.slice(0, 120),
          displayName: String(wp.displayName || em.split('@')[0]).trim().slice(0, 100),
          photoUrl: includeLargePhotos || rawPhoto.length <= 500 ? rawPhoto.slice(0, 80000) : '',
          role: ['OWNER', 'ADMIN', 'SUPERVISOR', 'EDITOR', 'BODEGUERO', 'VIEWER'].includes(wp.role) ? wp.role : 'EDITOR',
          adminTier: ['PLATINUM', 'CORPORATE', 'NORMAL'].includes(wp.adminTier) ? wp.adminTier : 'NORMAL',
          userCode: String(wp.userCode || '').trim().slice(0, 30),
          temporaryWarehouseKeeper: !!wp.temporaryWarehouseKeeper,
          irataLevel: String(wp.irataLevel || '').trim().slice(0, 40),
          irataRenewalDate: String(wp.irataRenewalDate || '').trim().slice(0, 32),
          gwoCert: String(wp.gwoCert || '').trim().slice(0, 80),
          gwoRenewalDate: String(wp.gwoRenewalDate || '').trim().slice(0, 32),
          driverLicense: String(wp.driverLicense || '').trim().slice(0, 40),
          contractEndDate: sanitizeIsoDateKey(wp.contractEndDate),
          projectAssignments: (Array.isArray(wp.projectAssignments) ? wp.projectAssignments : [])
            .filter((pa) => pa && typeof pa === 'object' && String(pa.projectId || '').trim())
            .slice(0, 40)
            .map((pa) => ({
              projectId: String(pa.projectId).trim().slice(0, 128),
              startDate: sanitizeIsoDateKey(pa.startDate),
              endDate: sanitizeIsoDateKey(pa.endDate),
            })),
          notes: String(wp.notes || '').trim().slice(0, 200),
        };
      }),
  };
}

export function parsePortableBackupJson(rawInput) {
  let root;
  if (rawInput && typeof rawInput === 'object') {
    root = rawInput;
  } else {
    try {
      root = JSON.parse(String(rawInput || '').trim());
    } catch {
      throw new Error('El archivo no tiene formato JSON válido.');
    }
  }
  if (!root || typeof root !== 'object' || (root.format !== BACKUP_FORMAT_ID && !Array.isArray(root.projects))) {
    throw new Error('El archivo seleccionado no corresponde a un respaldo de Avance WTG.');
  }

  const projects = (Array.isArray(root.projects) ? root.projects : [])
    .filter((p) => p && typeof p === 'object' && String(p.name || '').trim())
    .map((p, pIdx) => {
      const name = String(p.name).trim().slice(0, 80);
      const tasks = (Array.isArray(p.tasks) ? p.tasks : [])
        .filter((t) => t && typeof t === 'object')
        .slice(0, 500)
        .map((t, tIdx) => {
          const outT = {
            taskId: String(t.taskId || t.id || '').trim(),
            title: String(t.title || `WTG ${tIdx + 1}`).trim().slice(0, 100),
            subtitle: String(t.subtitle || '').trim().slice(0, 100),
            sortOrder: Math.max(0, Math.min(1000000, Number(t.sortOrder ?? tIdx) || 0)),
            progressPercent: Math.max(0, Math.min(100, Number(t.progressPercent ?? 0) || 0)),
            firstPartDate: String(t.firstPartDate || '').trim().slice(0, 32),
            secondPartDate: String(t.secondPartDate || '').trim().slice(0, 32),
            hoistResult: sanitizeHoistResult(t.hoistResult),
            observation: String(t.observation || '').trim().slice(0, 150),
            stages: (Array.isArray(t.stages) ? t.stages : [])
              .filter((s) => s && typeof s === 'object' && String(s.name || '').trim())
              .slice(0, 30)
              .map((s, sIdx) => {
                const outSt = {
                  stageId: String(s.stageId || `st_${pIdx}_${tIdx}_${sIdx}`).slice(0, 64),
                  name: String(s.name).trim().slice(0, 80),
                  completed: !!s.completed,
                  completedDate: s.completed ? String(s.completedDate || '').trim().slice(0, 32) : '',
                };
                const planned = String(s.plannedDate || '').trim().slice(0, 32);
                if (planned) outSt.plannedDate = planned;
                const stCal = normalizeOptionalPercent(s.calibratedPercent);
                if (stCal != null) outSt.calibratedPercent = stCal;
                if (Array.isArray(s.workDays) && s.workDays.length > 0) {
                  outSt.workDays = normalizeStageWorkDays(s.workDays);
                }
                return outSt;
              }),
          };
          const preWork = normalizeStageWorkDays(t.preRepairWorkDays);
          if (preWork.length > 0) outT.preRepairWorkDays = preWork;
          const unitCal = normalizeOptionalPercent(t.calibratedProgressPercent);
          if (unitCal != null) outT.calibratedProgressPercent = unitCal;
          return outT;
        });

      const attendance = (Array.isArray(p.attendance) ? p.attendance : [])
        .filter((a) => a && typeof a === 'object' && DATE_KEY_RE.test(String(a.dateKey || '').trim()) && normalizeEmail(a.userEmail))
        .map((a) => {
          const wt = normalizeWorkType(a.workType);
          const mod = clampModalityForWorkType(wt, a.modality);
          const rec = {
            recordId: String(a.recordId || a.id || '').trim(),
            userId: String(a.userId || '').trim().slice(0, 128),
            userEmail: normalizeEmail(a.userEmail).slice(0, 120),
            userName: String(a.userName || '').trim().slice(0, 100),
            userCode: normalizeUserCode(a.userCode),
            markedByEmail: normalizeEmail(a.markedByEmail).slice(0, 120),
            markedByName: String(a.markedByName || '').trim().slice(0, 100),
            markedAtMillis: Math.max(0, Number(a.markedAtMillis || 0) || 0),
            projectName: String(a.projectName || name).trim().slice(0, 80),
            projectCode: String(a.projectCode || '').trim().slice(0, 30),
            workType: wt,
            customActivityId: wt === 'CUSTOM' ? String(a.customActivityId || '').trim().slice(0, 64) : '',
            modality: mod,
            dateKey: String(a.dateKey).trim(),
            displayDate: sanitizeDisplayDate(a.displayDate, String(a.dateKey).trim()),
            monthKey: sanitizeMonthKey(a.monthKey, String(a.dateKey).trim()),
            entryTime: sanitizeTimeOrEmpty(a.entryTime),
            lunchTime: sanitizeTimeOrEmpty(a.lunchTime),
            exitTime: sanitizeTimeOrEmpty(a.exitTime),
            holiday: !!a.holiday,
            manualTime: !!a.manualTime,
            note: String(a.note || '').trim().slice(0, 150),
          };
          if (typeof a.entryLat === 'number' && Number.isFinite(a.entryLat)) rec.entryLat = a.entryLat;
          if (typeof a.entryLon === 'number' && Number.isFinite(a.entryLon)) rec.entryLon = a.entryLon;
          if (typeof a.exitLat === 'number' && Number.isFinite(a.exitLat)) rec.exitLat = a.exitLat;
          if (typeof a.exitLon === 'number' && Number.isFinite(a.exitLon)) rec.exitLon = a.exitLon;
          return rec;
        });

      const crews = (Array.isArray(p.crews) ? p.crews : [])
        .filter((c) => c && typeof c === 'object' && String(c.name || '').trim() && Array.isArray(c.members) && c.members.length > 0)
        .slice(0, 50)
        .map((c) => ({
          crewId: String(c.crewId || c.id || '').trim(),
          name: String(c.name).trim().slice(0, 60),
          members: c.members
            .filter((m) => m && (normalizeEmail(m.email) || String(m.displayName || '').trim()))
            .slice(0, 30)
            .map((m) => ({
              email: (normalizeEmail(m.email) || normalizeEmail(m.displayName)).slice(0, 120),
              displayName: String(m.displayName || '').trim().slice(0, 100),
              userCode: normalizeUserCode(m.userCode),
            })),
        }))
        .filter((c) => c.members.length > 0);

      return {
        originalProjectId: String(p.originalProjectId || '').trim(),
        name,
        code: String(p.code || '').trim().slice(0, 30),
        siteName: String(p.siteName || '').trim().slice(0, 80),
        projectType: ['POLIPASTO', 'REPARACION', 'LIMPIEZA'].includes(p.projectType) ? p.projectType : 'POLIPASTO',
        displaced: !!p.displaced,
        startDate: sanitizeIsoDateKey(p.startDate),
        endDate: sanitizeIsoDateKey(p.endDate),
        reportManagerName: String(p.reportManagerName || '').trim().slice(0, 80),
        reportRecipientEmail: String(p.reportRecipientEmail || '').trim().slice(0, 300),
        reportCcEmails: String(p.reportCcEmails || '').trim().slice(0, 500),
        attendanceExemptEmails: (Array.isArray(p.attendanceExemptEmails) ? p.attendanceExemptEmails : [])
          .map((e) => normalizeEmail(e))
          .filter((e) => EMAIL_RE.test(e))
          .filter((e, i, arr) => arr.indexOf(e) === i)
          .slice(0, 30),
        overtimePolicy: p.overtimePolicy && typeof p.overtimePolicy === 'object' ? normalizePolicy(p.overtimePolicy) : null,
        crewRoster: (Array.isArray(p.crewRoster) ? p.crewRoster : [])
          .filter((m) => m && (normalizeEmail(m.email) || String(m.displayName || '').trim()))
          .slice(0, 60)
          .map((m) => ({
            email: (normalizeEmail(m.email) || normalizeEmail(m.displayName)).slice(0, 120),
            displayName: String(m.displayName || '').trim().slice(0, 100),
            userCode: normalizeUserCode(m.userCode),
          })),
        tasks,
        attendance,
        crews,
      };
    });

  const workerProfiles = (Array.isArray(root.workerProfiles) ? root.workerProfiles : [])
    .filter((w) => w && typeof w === 'object' && EMAIL_RE.test(normalizeEmail(w.email)))
    .map((w) => {
      const em = normalizeEmail(w.email);
      return {
        email: em.slice(0, 120),
        displayName: String(w.displayName || em.split('@')[0]).trim().slice(0, 100),
        photoUrl: String(w.photoUrl || '').trim().slice(0, 80000),
        role: ['OWNER', 'ADMIN', 'SUPERVISOR', 'EDITOR', 'BODEGUERO', 'VIEWER'].includes(w.role) ? w.role : 'EDITOR',
        adminTier: ['PLATINUM', 'CORPORATE', 'NORMAL'].includes(w.adminTier) ? w.adminTier : 'NORMAL',
        userCode: String(w.userCode || '').trim().slice(0, 30),
        temporaryWarehouseKeeper: !!w.temporaryWarehouseKeeper,
        irataLevel: String(w.irataLevel || '').trim().slice(0, 40),
        irataRenewalDate: String(w.irataRenewalDate || '').trim().slice(0, 32),
        gwoCert: String(w.gwoCert || '').trim().slice(0, 80),
        gwoRenewalDate: String(w.gwoRenewalDate || '').trim().slice(0, 32),
        driverLicense: String(w.driverLicense || '').trim().slice(0, 40),
        contractEndDate: sanitizeIsoDateKey(w.contractEndDate),
        projectAssignments: (Array.isArray(w.projectAssignments) ? w.projectAssignments : [])
          .filter((pa) => pa && typeof pa === 'object' && String(pa.projectId || '').trim())
          .slice(0, 40)
          .map((pa) => ({
            projectId: String(pa.projectId).trim().slice(0, 128),
            startDate: sanitizeIsoDateKey(pa.startDate),
            endDate: sanitizeIsoDateKey(pa.endDate),
          })),
        notes: String(w.notes || '').trim().slice(0, 200),
      };
    });

  if (projects.length === 0 && workerProfiles.length === 0) {
    throw new Error('El archivo de respaldo no contiene proyectos ni fichas para recuperar.');
  }

  return {
    format: BACKUP_FORMAT_ID,
    version: Number(root.version || BACKUP_VERSION),
    exportedAtMillis: Number(root.exportedAtMillis || 0),
    exportedByEmail: normalizeEmail(root.exportedByEmail),
    projects,
    workerProfiles,
  };
}

export function buildFirestoreSnapshotPayload(entry, workerProfilesSummary = []) {
  const summary = computeProjectSummary(entry.tasks || [], entry.projectType);
  const projectData = {
    name: entry.name,
    code: entry.code,
    siteName: entry.siteName,
    projectType: entry.projectType,
    displaced: !!entry.displaced,
    startDate: sanitizeIsoDateKey(entry.startDate),
    endDate: sanitizeIsoDateKey(entry.endDate),
    totalTasks: summary.totalTasks,
    completedTasks: summary.completedTasks,
    partialTasks: summary.partialTasks,
    totalSteps: summary.totalSteps,
    completedSteps: summary.completedSteps,
    progressPercent: summary.progressPercent,
  };
  if (entry.reportManagerName) projectData.reportManagerName = entry.reportManagerName;
  if (entry.reportRecipientEmail) projectData.reportRecipientEmail = entry.reportRecipientEmail;
  if (entry.reportCcEmails) projectData.reportCcEmails = entry.reportCcEmails;
  if (entry.overtimePolicy) projectData.overtimePolicy = entry.overtimePolicy;
  if (entry.crewRoster?.length) projectData.crewRoster = entry.crewRoster;
  if (entry.attendance?.length) projectData.attendanceData = entry.attendance.slice(0, 400);
  if (entry.crews?.length) projectData.crewsData = entry.crews.slice(0, 50);
  if (workerProfilesSummary?.length) {
    projectData.workerProfilesData = workerProfilesSummary.slice(0, 80).map((wp) => ({
      ...wp,
      photoUrl: String(wp.photoUrl || '').length <= 500 ? String(wp.photoUrl || '') : '',
    }));
  }

  return {
    originalProjectId: entry.originalProjectId,
    projectData,
    tasksData: (entry.tasks || []).slice(0, 500),
  };
}

export function parseFirestoreSnapshot(origProjId, pData = {}, tList = []) {
  return parsePortableBackupJson({
    format: BACKUP_FORMAT_ID,
    version: BACKUP_VERSION,
    projects: [
      {
        originalProjectId: origProjId,
        name: pData.name || 'Proyecto restaurado',
        code: pData.code || '',
        siteName: pData.siteName || '',
        projectType: pData.projectType || 'POLIPASTO',
        displaced: !!pData.displaced,
        startDate: sanitizeIsoDateKey(pData.startDate),
        endDate: sanitizeIsoDateKey(pData.endDate),
        reportManagerName: pData.reportManagerName || '',
        reportRecipientEmail: pData.reportRecipientEmail || '',
        reportCcEmails: pData.reportCcEmails || '',
        overtimePolicy: pData.overtimePolicy || null,
        crewRoster: pData.crewRoster || [],
        tasks: tList || [],
        attendance: pData.attendanceData || [],
        crews: pData.crewsData || [],
      },
    ],
    workerProfiles: pData.workerProfilesData || [],
  });
}
