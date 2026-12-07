const WEEKDAYS_ES = ['domingo', 'lunes', 'martes', 'miércoles', 'jueves', 'viernes', 'sábado'];

export const DEFAULT_REPORT_PROCEDURES = [
  'Se realiza inducción de parque.',
  'Traslado de materiales',
  'Izaje de materiales',
  'Traslado de hidrolavadora',
  'Izaje de manguera hidrolavadora',
  'Instalación de cuerdas',
];

export function stageSelectionKey(taskId, stageId) {
  return `${taskId}::${stageId}`;
}

export function formatAppPercent(value) {
  const clamped = Math.max(0, Math.min(100, Number(value) || 0));
  const rounded = Math.round(clamped * 10) / 10;
  return `${rounded}%`;
}

export function parseEmailList(raw) {
  const seen = new Set();
  const out = [];
  for (const part of String(raw || '').split(/[,;\s\n]+/)) {
    const clean = part.trim();
    const at = clean.indexOf('@');
    if (at > 0 && at < clean.length - 1 && !seen.has(clean.toLowerCase())) {
      seen.add(clean.toLowerCase());
      out.push(clean);
    }
  }
  return out;
}

export function parseDdMmYyyy(dateStr) {
  const parts = String(dateStr || '').trim().split('/');
  if (parts.length !== 3) return null;
  const day = Number(parts[0]);
  const month = Number(parts[1]);
  const year = Number(parts[2]);
  if (!Number.isInteger(day) || !Number.isInteger(month) || !Number.isInteger(year)) return null;
  if (day < 1 || day > 31 || month < 1 || month > 12 || year < 1900 || year > 2999) return null;
  const dt = new Date(year, month - 1, day);
  if (dt.getFullYear() !== year || dt.getMonth() !== month - 1 || dt.getDate() !== day) return null;
  return { day, month, year, dt };
}

export function ddMmYyyyComparableKey(dateStr) {
  const parsed = parseDdMmYyyy(dateStr);
  if (!parsed) return 0;
  return parsed.year * 10000 + parsed.month * 100 + parsed.day;
}

export function ddMmYyyyToIso(dateStr) {
  const parsed = parseDdMmYyyy(dateStr);
  if (!parsed) return '';
  return `${parsed.year}-${String(parsed.month).padStart(2, '0')}-${String(parsed.day).padStart(2, '0')}`;
}

export function isoToDdMmYyyy(isoStr) {
  const parts = String(isoStr || '').trim().split('-').map(Number);
  if (parts.length !== 3 || !parts[0] || !parts[1] || !parts[2]) return '';
  return `${String(parts[2]).padStart(2, '0')}/${String(parts[1]).padStart(2, '0')}/${parts[0]}`;
}

export function formatDdMmYy(dateStr) {
  const parsed = parseDdMmYyyy(dateStr);
  if (!parsed) return String(dateStr || '').trim();
  const yy = String(parsed.year % 100).padStart(2, '0');
  return `${String(parsed.day).padStart(2, '0')}/${String(parsed.month).padStart(2, '0')}/${yy}`;
}

export function formatSpanishDayAndShortDate(dateStr) {
  const parsed = parseDdMmYyyy(dateStr);
  if (!parsed) return String(dateStr || '').trim();
  return `${WEEKDAYS_ES[parsed.dt.getDay()]} ${formatDdMmYy(dateStr)}`;
}

export function todayDdMmYyyy(now = new Date()) {
  return `${String(now.getDate()).padStart(2, '0')}/${String(now.getMonth() + 1).padStart(2, '0')}/${now.getFullYear()}`;
}

export function addDaysToDdMmYyyy(dateStr, days) {
  const parsed = parseDdMmYyyy(dateStr);
  const dt = parsed ? new Date(parsed.year, parsed.month - 1, parsed.day) : new Date();
  dt.setDate(dt.getDate() + days);
  return todayDdMmYyyy(dt);
}

export function resolveLatestHoistWorkDate(tasks, fallbackToday = todayDdMmYyyy()) {
  let bestKey = 0;
  let bestDate = '';
  for (const task of tasks || []) {
    if (task.deleted) continue;
    for (const raw of [task.firstPartDate, task.secondPartDate]) {
      const clean = String(raw || '').trim();
      const key = ddMmYyyyComparableKey(clean);
      if (key > bestKey) {
        bestKey = key;
        bestDate = clean;
      }
    }
  }
  return bestDate || fallbackToday;
}

export function resolveLatestStageWorkDate(tasks, fallbackToday = todayDdMmYyyy()) {
  let bestKey = 0;
  let bestDate = '';
  for (const task of tasks || []) {
    if (task.deleted) continue;
    for (const st of task.stages || []) {
      if (!st.completed) continue;
      const clean = String(st.completedDate || '').trim();
      const key = ddMmYyyyComparableKey(clean);
      if (key > bestKey) {
        bestKey = key;
        bestDate = clean;
      }
    }
  }
  return bestDate || fallbackToday;
}

export function resolveLatestProjectWorkDate(projectType, tasks, fallbackToday = todayDdMmYyyy()) {
  if (projectType === 'POLIPASTO') return resolveLatestHoistWorkDate(tasks, fallbackToday);
  return resolveLatestStageWorkDate(tasks, fallbackToday);
}

export function suggestNextHoistWorkDate(workDateDdMmYyyy) {
  const parsed = parseDdMmYyyy(workDateDdMmYyyy);
  if (!parsed) return addDaysToDdMmYyyy(workDateDdMmYyyy, 1);
  const isFriday = parsed.dt.getDay() === 5;
  return addDaysToDdMmYyyy(workDateDdMmYyyy, isFriday ? 3 : 1);
}

export function nextMondayFromDdMmYyyy(workDateDdMmYyyy) {
  const parsed = parseDdMmYyyy(workDateDdMmYyyy);
  const dt = parsed ? new Date(parsed.year, parsed.month - 1, parsed.day) : new Date();
  const dow = dt.getDay();
  const daysToMon = dow === 1 ? 7 : (8 - dow) % 7 || 7;
  dt.setDate(dt.getDate() + daysToMon);
  return todayDdMmYyyy(dt);
}

export function formatNextWorkPhrase(workDateDdMmYyyy, nextDateDdMmYyyy) {
  const from = parseDdMmYyyy(workDateDdMmYyyy);
  const to = parseDdMmYyyy(nextDateDdMmYyyy);
  const shortDate = formatDdMmYy(nextDateDdMmYyyy);
  if (!to) return shortDate;
  const weekday = WEEKDAYS_ES[to.dt.getDay()];
  const diffDays = from ? Math.round((to.dt.getTime() - from.dt.getTime()) / 86400000) : null;
  if (diffDays === 1) return `mañana ${weekday} ${shortDate}`;
  if (to.dt.getDay() === 1 && diffDays != null && diffDays >= 2 && diffDays <= 3) {
    return `el lunes ${shortDate}`;
  }
  return `el ${weekday} ${shortDate}`;
}

export function isHoistTaskCompleted(task) {
  const p2 = String(task?.secondPartDate || '').trim();
  const res = String(task?.hoistResult || '').trim();
  return !!p2 || res === 'CERTIFICADO';
}

export function resolveWorkedTasksForDate(tasks, workDateDdMmYyyy) {
  const targetKey = ddMmYyyyComparableKey(workDateDdMmYyyy);
  if (!targetKey) return [];
  const kindRank = (t) => {
    const p1 = ddMmYyyyComparableKey(t.firstPartDate) === targetKey;
    const p2 = ddMmYyyyComparableKey(t.secondPartDate) === targetKey;
    if (p2 && !p1) return 0;
    if (p2 && p1) return 1;
    return 2;
  };
  return (tasks || [])
    .filter((t) => !t.deleted && (ddMmYyyyComparableKey(t.firstPartDate) === targetKey || ddMmYyyyComparableKey(t.secondPartDate) === targetKey))
    .sort((a, b) => kindRank(a) - kindRank(b) || (a.sortOrder || 0) - (b.sortOrder || 0) || String(a.title).localeCompare(String(b.title)));
}

export function resolveChecklistWorkedStagesForDate(tasks, workDateDdMmYyyy, selectedLegacyKeys = []) {
  const targetKey = ddMmYyyyComparableKey(workDateDdMmYyyy);
  const legacySet = new Set(selectedLegacyKeys || []);
  const out = [];
  const sorted = (tasks || [])
    .filter((t) => !t.deleted)
    .sort((a, b) => (a.sortOrder || 0) - (b.sortOrder || 0) || String(a.title).localeCompare(String(b.title)));
  for (const task of sorted) {
    const matched = (task.stages || []).filter((st) => {
      if (!st.completed) return false;
      const dateMatch = targetKey > 0 && ddMmYyyyComparableKey(st.completedDate) === targetKey;
      const legacyMatch = !String(st.completedDate || '').trim() && legacySet.has(stageSelectionKey(task.id, st.stageId));
      return dateMatch || legacyMatch;
    });
    if (matched.length > 0) out.push({ task, stages: matched });
  }
  return out;
}

export function resolveLegacyCompletedStages(tasks) {
  const out = [];
  const sorted = (tasks || [])
    .filter((t) => !t.deleted)
    .sort((a, b) => (a.sortOrder || 0) - (b.sortOrder || 0) || String(a.title).localeCompare(String(b.title)));
  for (const task of sorted) {
    for (const st of task.stages || []) {
      if (st.completed && !String(st.completedDate || '').trim()) {
        out.push({ task, stage: st, key: stageSelectionKey(task.id, st.stageId) });
      }
    }
  }
  return out;
}

export function resolvePendingNextCandidates(tasks) {
  return (tasks || [])
    .filter((t) => !t.deleted && !isHoistTaskCompleted(t))
    .sort((a, b) => {
      const aHalf = a.firstPartDate ? 1 : 0;
      const bHalf = b.firstPartDate ? 1 : 0;
      return bHalf - aHalf || (a.sortOrder || 0) - (b.sortOrder || 0) || String(a.title).localeCompare(String(b.title));
    });
}

export function resolveCleaningNextSuggestions(tasks) {
  return (tasks || [])
    .filter((t) => !t.deleted && (t.stages || []).some((st) => !st.completed))
    .map((task) => ({
      task,
      missingStages: (task.stages || []).filter((st) => !st.completed),
      isPartialResume: (task.stages || []).some((st) => st.completed),
    }))
    .sort((a, b) => {
      if (a.isPartialResume !== b.isPartialResume) return a.isPartialResume ? -1 : 1;
      return (a.task.sortOrder || 0) - (b.task.sortOrder || 0) || String(a.task.title).localeCompare(String(b.task.title));
    });
}

export function defaultCleaningNextSelection(tasks) {
  const suggestions = resolveCleaningNextSuggestions(tasks);
  if (suggestions.length === 0) return [];
  const partials = suggestions.filter((g) => g.isPartialResume);
  if (partials.length > 0) {
    return partials.flatMap((g) => g.missingStages.map((st) => stageSelectionKey(g.task.id, st.stageId)));
  }
  const firstPending = suggestions[0];
  return firstPending.missingStages.map((st) => stageSelectionKey(firstPending.task.id, st.stageId));
}

export function resolveRepairNextSuggestions(tasks) {
  return (tasks || [])
    .filter((t) => !t.deleted && (t.stages || []).some((st) => !st.completed))
    .map((task) => ({
      task,
      pendingStages: (task.stages || []).filter((st) => !st.completed),
      isInProgress: (task.stages || []).some((st) => st.completed),
    }))
    .sort((a, b) => {
      if (a.isInProgress !== b.isInProgress) return a.isInProgress ? -1 : 1;
      return (a.task.sortOrder || 0) - (b.task.sortOrder || 0) || String(a.task.title).localeCompare(String(b.task.title));
    });
}

export function defaultRepairNextSelection(tasks) {
  const suggestions = resolveRepairNextSuggestions(tasks);
  if (suggestions.length === 0) return [];
  const inProg = suggestions.filter((g) => g.isInProgress);
  if (inProg.length > 0) {
    return inProg
      .map((g) => g.pendingStages[0] ? stageSelectionKey(g.task.id, g.pendingStages[0].stageId) : null)
      .filter(Boolean);
  }
  const first = suggestions[0];
  return first.pendingStages[0] ? [stageSelectionKey(first.task.id, first.pendingStages[0].stageId)] : [];
}

export function extractAutoObservationsForDate(tasks, workDateDdMmYyyy, projectType = 'POLIPASTO', selectedLegacyKeys = []) {
  let worked = [];
  if (projectType === 'POLIPASTO') {
    worked = resolveWorkedTasksForDate(tasks, workDateDdMmYyyy);
  } else {
    const groups = resolveChecklistWorkedStagesForDate(tasks, workDateDdMmYyyy, selectedLegacyKeys);
    worked = groups.length > 0
      ? groups.map((g) => g.task)
      : (tasks || []).filter((t) => !t.deleted && String(t.observation || '').trim());
  }
  const seen = new Set();
  const out = [];
  for (const t of worked) {
    const obs = String(t.observation || '').trim();
    if (!obs) continue;
    const title = String(t.title || '').trim();
    const formatted = title && obs.toLowerCase().includes(title.toLowerCase()) ? obs : `${title}: ${obs}`;
    if (!seen.has(formatted)) {
      seen.add(formatted);
      out.push(formatted);
    }
  }
  return out;
}

export function joinSpanishList(items) {
  if (!items || items.length === 0) return '';
  if (items.length === 1) return items[0];
  if (items.length === 2) return `${items[0]} y ${items[1]}`;
  return `${items.slice(0, -1).join(', ')} y ${items[items.length - 1]}`;
}

export function ensureSentenceEnd(raw) {
  const clean = String(raw || '').replace(/^[•\-]\s*/, '').trim();
  if (!clean) return '';
  return /[.!?]$/.test(clean) ? clean : `${clean}.`;
}

export function buildProjectEmailSubject(projectType, projectName, siteName, year) {
  const label = String(siteName || '').trim() || String(projectName || '').trim();
  if (projectType === 'LIMPIEZA') {
    return label
      ? `Reporte Diario Limpieza de turbinas ${label} ${year}.`
      : `Reporte Diario Limpieza de turbinas ${year}.`;
  }
  if (projectType === 'REPARACION') {
    return label
      ? `Reporte diario de Avance - Reparación de Palas ${label} ${year}`
      : `Reporte diario de Avance - Reparación de Palas ${year}`;
  }
  return `Reporte diario de Avance - Certificación Anual de Polipastos ${year}`;
}

function escapeHtml(text) {
  return String(text || '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function isSectionHeading(trimmed) {
  const low = trimmed.toLowerCase();
  return (
    low.startsWith('trabajos realizados') ||
    low.startsWith('trabajos a realizar') ||
    low === 'observaciones.' ||
    low === 'observaciones'
  );
}

export function plainBodyToHtml(plainBody) {
  const lines = String(plainBody || '').split(/\r?\n/);
  const parts = ['<div style="font-family:Arial,Helvetica,sans-serif;font-size:14px;line-height:1.45;">'];
  let inList = false;
  const closeList = () => {
    if (inList) {
      parts.push('</ul>');
      inList = false;
    }
  };

  for (const rawLine of lines) {
    const trimmed = rawLine.trim();
    if (!trimmed) {
      closeList();
      parts.push('<br/>');
    } else if (trimmed.startsWith('•') || trimmed.startsWith('- ')) {
      if (!inList) {
        parts.push('<ul style="margin:6px 0 12px 20px;padding-left:16px;">');
        inList = true;
      }
      const item = trimmed.replace(/^[•\-]\s*/, '').trim();
      parts.push(`<li style="margin:3px 0;">${escapeHtml(item)}</li>`);
    } else if (isSectionHeading(trimmed)) {
      closeList();
      parts.push(`<p style="margin:10px 0 4px 0;"><u><b>${escapeHtml(trimmed)}</b></u></p>`);
    } else if (/^comparto\s/i.test(trimmed)) {
      closeList();
      const escaped = escapeHtml(trimmed).replace(
        /((?:Avance total|Avance al|Avance aproximado)\s+[0-9]+(?:[.,][0-9]+)?%\.?)/i,
        '<span style="background-color:#0F6E6E;color:#FFFFFF;font-weight:bold;padding:1px 4px;">$1</span>'
      );
      parts.push(`<p style="margin:0 0 10px 18px;">${escaped}</p>`);
    } else {
      closeList();
      parts.push(`<p style="margin:0 0 8px 0;">${escapeHtml(trimmed)}</p>`);
    }
  }
  closeList();
  parts.push('</div>');
  return parts.join('');
}

export function buildProjectEmailReport({
  projectType = 'POLIPASTO',
  projectName = '',
  siteName = '',
  managerName = '',
  year,
  progressPercentText,
  workDateDdMmYyyy,
  tasks = [],
  nextDateDdMmYyyy,
  selectedNextTaskIds = [],
  selectedNextStageKeys = [],
  selectedLegacyWorkedStageKeys = [],
  selectedTodayProcedures = [],
  selectedNextProcedures = [],
  extraManualObservations = '',
  customAutoObservations = null,
}) {
  const parsedWork = parseDdMmYyyy(workDateDdMmYyyy);
  const resolvedYear = year || parsedWork?.year || new Date().getFullYear();
  const cleanManager = String(managerName || '').trim();
  const greeting = cleanManager ? `Buenas tardes ${cleanManager}:` : 'Buenas tardes:';
  const pctRaw = String(progressPercentText || '0%').trim();
  const pctClean = pctRaw.endsWith('%') ? pctRaw : `${pctRaw}%`;
  const placeLabel = String(siteName || '').trim() || String(projectName || '').trim() || 'parque eólico';

  const autoObs =
    customAutoObservations != null
      ? customAutoObservations
      : extractAutoObservationsForDate(tasks, workDateDdMmYyyy, projectType, selectedLegacyWorkedStageKeys);
  const manualObs = String(extraManualObservations || '')
    .split(/\r?\n/)
    .map((line) => line.replace(/^[•\-]\s*/, '').trim())
    .filter(Boolean);
  const allObs = [...new Set([...autoObs, ...manualObs])];

  const todayProcs = (selectedTodayProcedures || []).map(ensureSentenceEnd).filter(Boolean);
  const nextProcs = (selectedNextProcedures || []).map(ensureSentenceEnd).filter(Boolean);

  let workedCount = 0;
  const workedBullets = [];
  const nextBullets = [];

  if (projectType === 'POLIPASTO') {
    const targetKey = ddMmYyyyComparableKey(workDateDdMmYyyy);
    const worked = resolveWorkedTasksForDate(tasks, workDateDdMmYyyy);
    workedCount = worked.length;
    for (const task of worked) {
      const p1Same = ddMmYyyyComparableKey(task.firstPartDate) === targetKey;
      const p2Same = ddMmYyyyComparableKey(task.secondPartDate) === targetKey;
      const failSuffix = task.hoistResult === 'NO_CERTIFICADO' ? ' (No certificado)' : '';
      const title = String(task.title || '').trim();
      if (p2Same && !p1Same) workedBullets.push(`Se finaliza certificación de polipasto en ${title}${failSuffix}.`);
      else if (p2Same && p1Same) workedBullets.push(`Se realiza certificación de polipasto en ${title}${failSuffix}.`);
      else workedBullets.push(`Se inicia certificación de polipasto en ${title} (avance al 50%).`);
    }
    workedBullets.push(...todayProcs);

    const selectedSet = new Set(selectedNextTaskIds);
    const selectedNext = resolvePendingNextCandidates(tasks).filter((t) => selectedSet.has(t.id));
    const nextFinish = selectedNext.filter((t) => String(t.firstPartDate || '').trim() && !String(t.secondPartDate || '').trim());
    const nextNew = selectedNext.filter((t) => !String(t.firstPartDate || '').trim());
    for (const t of nextFinish) {
      nextBullets.push(`Término de certificación de polipasto en ${String(t.title || '').trim()}.`);
    }
    if (nextNew.length > 0) {
      nextBullets.push(`Trabajos de certificación de polipasto en ${joinSpanishList(nextNew.map((t) => String(t.title || '').trim()))}.`);
    }
    nextBullets.push(...nextProcs);
  } else if (projectType === 'LIMPIEZA') {
    const workedGroups = resolveChecklistWorkedStagesForDate(tasks, workDateDdMmYyyy, selectedLegacyWorkedStageKeys);
    workedCount = workedGroups.length;
    workedBullets.push(...todayProcs);
    for (const { task, stages } of workedGroups) {
      const title = String(task.title || '').trim();
      const allDone = (task.stages || []).length > 0 && task.stages.every((s) => s.completed);
      if (allDone && stages.length === task.stages.length) {
        workedBullets.push(`Se realiza limpieza completa en ${title}.`);
      } else if (allDone) {
        workedBullets.push(`Se finaliza limpieza en ${title} (${joinSpanishList(stages.map((s) => String(s.name || '').trim()))}).`);
      } else {
        workedBullets.push(`Limpieza en ${title}: ${joinSpanishList(stages.map((s) => String(s.name || '').trim()))}.`);
      }
    }

    const selectedStageSet = new Set(selectedNextStageKeys || []);
    const cleaningSuggestions = resolveCleaningNextSuggestions(tasks);
    const resumeLines = [];
    const startNewTitles = [];
    for (const group of cleaningSuggestions) {
      const pickedMissing = group.missingStages.filter((st) =>
        selectedStageSet.has(stageSelectionKey(group.task.id, st.stageId))
      );
      if (pickedMissing.length === 0) continue;
      const title = String(group.task.title || '').trim();
      if (group.isPartialResume) {
        if (pickedMissing.length === group.missingStages.length) {
          resumeLines.push(
            `Continuar y finalizar limpieza en ${title} (pendiente: ${joinSpanishList(pickedMissing.map((s) => String(s.name || '').trim()))}).`
          );
        } else {
          resumeLines.push(
            `Limpieza en ${title}: ${joinSpanishList(pickedMissing.map((s) => String(s.name || '').trim()))}.`
          );
        }
      } else if (pickedMissing.length === group.missingStages.length) {
        startNewTitles.push(title);
      } else {
        resumeLines.push(
          `Iniciar limpieza en ${title} (${joinSpanishList(pickedMissing.map((s) => String(s.name || '').trim()))}).`
        );
      }
    }
    nextBullets.push(...nextProcs, ...resumeLines);
    if (startNewTitles.length > 0) {
      nextBullets.push(`Comienzo de limpieza en ${joinSpanishList(startNewTitles)}.`);
    }
  } else {
    const workedGroups = resolveChecklistWorkedStagesForDate(tasks, workDateDdMmYyyy, selectedLegacyWorkedStageKeys);
    workedCount = workedGroups.reduce((sum, g) => sum + g.stages.length, 0);
    const activeCount = (tasks || []).filter((t) => !t.deleted).length;
    workedBullets.push(...todayProcs);
    for (const { task, stages } of workedGroups) {
      const sub = String(task.subtitle || '').trim();
      const prefix = sub ? `${String(task.title || '').trim()} (${sub})` : String(task.title || '').trim();
      for (const st of stages) {
        workedBullets.push(activeCount > 1 ? `${prefix}: ${ensureSentenceEnd(st.name)}` : ensureSentenceEnd(st.name));
      }
    }

    const selectedStageSet = new Set(selectedNextStageKeys || []);
    const repairSuggestions = resolveRepairNextSuggestions(tasks);
    nextBullets.push(...nextProcs);
    for (const group of repairSuggestions) {
      const picked = group.pendingStages.filter((st) =>
        selectedStageSet.has(stageSelectionKey(group.task.id, st.stageId))
      );
      const sub = String(group.task.subtitle || '').trim();
      const prefix = sub ? `${String(group.task.title || '').trim()} (${sub})` : String(group.task.title || '').trim();
      for (const st of picked) {
        const verb = group.isInProgress ? `Continuar con ${String(st.name || '').trim()}` : String(st.name || '').trim();
        nextBullets.push(activeCount > 1 ? `${prefix}: ${ensureSentenceEnd(verb)}` : ensureSentenceEnd(verb));
      }
    }
  }

  const activeList = (tasks || []).filter((t) => !t.deleted);
  let introLine;
  if (projectType === 'LIMPIEZA') {
    introLine = `Comparto reporte de avance de limpieza de aerogeneradores correspondiente a ${placeLabel}. Avance al ${pctClean}.`;
  } else if (projectType === 'REPARACION') {
    let targetPhrase = placeLabel;
    if (activeList.length === 1) {
      const only = activeList[0];
      const sub = String(only.subtitle || '').trim();
      targetPhrase = sub ? `${String(only.title || '').trim()} (${sub})` : String(only.title || '').trim();
    }
    introLine = `Comparto con usted el reporte diario correspondiente al avance de reparación en ${targetPhrase}. Avance aproximado ${pctClean}.`;
  } else {
    introLine = `Comparto con usted el avance de certificación anual polipastos ${resolvedYear}. Avance total ${pctClean}.`;
  }

  const emptyWorked =
    projectType === 'POLIPASTO'
      ? '• Sin certificaciones registradas en esta fecha.'
      : projectType === 'LIMPIEZA'
      ? '• Sin limpiezas ni procedimientos registrados en esta fecha.'
      : '• Sin etapas de reparación registradas en esta fecha.';

  const lines = [
    greeting,
    '',
    introLine,
    '',
    `Trabajos realizados el día ${formatSpanishDayAndShortDate(workDateDdMmYyyy)}`,
    ...(workedBullets.length > 0 ? workedBullets.map((b) => `• ${ensureSentenceEnd(b)}`) : [emptyWorked]),
    '',
    `Trabajos a realizar ${formatNextWorkPhrase(workDateDdMmYyyy, nextDateDdMmYyyy)}.`,
    ...(nextBullets.length > 0 ? nextBullets.map((b) => `• ${ensureSentenceEnd(b)}`) : ['• Por definir según planificación en sitio.']),
    '',
    'Observaciones.',
    ...(allObs.length > 0 ? allObs.map((o) => `• ${o}`) : ['• Sin observaciones.']),
  ];

  const body = lines.join('\n');
  return {
    subject: buildProjectEmailSubject(projectType, projectName, siteName, resolvedYear),
    body,
    htmlBody: plainBodyToHtml(body),
    workDateDdMmYyyy,
    nextDateDdMmYyyy,
    workedCount,
    autoObservations: autoObs,
  };
}

export function buildHoistEmailReport(args) {
  return buildProjectEmailReport({ ...args, projectType: 'POLIPASTO' });
}
