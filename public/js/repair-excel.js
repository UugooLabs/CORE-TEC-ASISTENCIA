import {
  computeProjectSummary,
  ddMmYyyySortKey,
  normalizeOptionalPercent,
  normalizeStageWorkDays,
  resolvedRepairDateCalibratedPercent,
  resolvedRepairReportedPercent,
} from './models.js';
import { buildStoredZip } from './xlsx-exporter.js';

const STYLE_BODY = 0;
const STYLE_BODY_WRAP = 1;
const STYLE_BODY_CENTER = 2;
const STYLE_TITLE_BANNER = 3;
const STYLE_SUBTITLE_BANNER = 4;
const STYLE_HEADER = 5;
const STYLE_KPI_LABEL = 6;
const STYLE_KPI_VALUE = 7;
const STYLE_KPI_PERCENT = 8;
const STYLE_TOTAL_LABEL = 9;
const STYLE_TOTAL_INT = 10;
const STYLE_TOTAL_PERCENT = 11;
const STYLE_DONE_TEXT = 12;
const STYLE_DONE_CENTER = 13;
const STYLE_DONE_PERCENT = 14;
const STYLE_PROGRESS_TEXT = 15;
const STYLE_PROGRESS_CENTER = 16;
const STYLE_PROGRESS_PERCENT = 17;
const STYLE_PLANNED_TEXT = 18;
const STYLE_PLANNED_CENTER = 19;
const STYLE_PLANNED_PERCENT = 20;
const STYLE_PENDING_TEXT = 21;
const STYLE_PENDING_CENTER = 22;
const STYLE_PENDING_PERCENT = 23;
const STYLE_BAR_DONE = 24;
const STYLE_BAR_BODY = 25;
const STYLE_GANTT_DONE = 26;
const STYLE_GANTT_SPAN = 27;
const STYLE_GANTT_WORK = 28;
const STYLE_GANTT_PRE = 29;
const STYLE_GANTT_PLAN = 30;
const STYLE_GANTT_PLAN_SPAN = 31;
const STYLE_HEADER_MONTH = 32;

const SPANISH_MONTHS = [
  'Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio',
  'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre',
];

function fmtPct1(val) {
  return `${Number(val || 0).toFixed(1)}%`;
}

function renderVisualBar(ratio) {
  const clamped = Math.max(0, Math.min(1, Number(ratio || 0)));
  const filled = Math.max(0, Math.min(10, Math.round(clamped * 10)));
  const pctInt = Math.max(0, Math.min(100, Math.round(clamped * 100)));
  return `${'█'.repeat(filled)}${'░'.repeat(10 - filled)}  ${pctInt}%`;
}

function normalizeStepKey(name) {
  return String(name || '').trim().toLowerCase().replace(/\s+/g, ' ');
}

function monthYearTitle(ddMmYyyy) {
  const parts = String(ddMmYyyy || '').split('/');
  if (parts.length !== 3) return 'Calendario';
  const m = Number.parseInt(parts[1], 10);
  const y = Number.parseInt(parts[2], 10);
  const mName = SPANISH_MONTHS[m - 1];
  if (!mName || !Number.isFinite(y)) return 'Calendario';
  return `${mName} ${y}`;
}

function shortDayMonth(ddMmYyyy) {
  const parts = String(ddMmYyyy || '').split('/');
  return parts.length >= 2 ? `${parts[0]}/${parts[1]}` : String(ddMmYyyy || '');
}

function escapeXml(raw) {
  let out = '';
  for (const ch of String(raw ?? '')) {
    const cp = ch.codePointAt(0);
    if (cp === 0x26) out += '&amp;';
    else if (cp === 0x3c) out += '&lt;';
    else if (cp === 0x3e) out += '&gt;';
    else if (cp === 0x22) out += '&quot;';
    else if (cp === 0x27) out += '&apos;';
    else if (
      cp === 0x9 ||
      cp === 0xa ||
      cp === 0xd ||
      (cp >= 0x20 && cp <= 0xd7ff) ||
      (cp >= 0xe000 && cp <= 0xfffd) ||
      (cp >= 0x10000 && cp <= 0x10ffff)
    ) {
      out += ch;
    }
  }
  return out;
}

function colLetters(col) {
  let n = col;
  let letters = '';
  while (n > 0) {
    const rem = (n - 1) % 26;
    letters = String.fromCharCode(65 + rem) + letters;
    n = Math.floor((n - 1) / 26);
  }
  return letters;
}

function cellRef(col, row) {
  return `${colLetters(col)}${row}`;
}

function inlineStrCell(col, row, value, style = 0) {
  const safeVal = escapeXml(value);
  const spaceAttr = safeVal.length > 0 ? ' xml:space="preserve"' : '';
  return `<c r="${cellRef(col, row)}" s="${style}" t="inlineStr"><is><t${spaceAttr}>${safeVal}</t></is></c>`;
}

function integerCell(col, row, value, style = 0) {
  const n = Number(value);
  return `<c r="${cellRef(col, row)}" s="${style}"><v>${Number.isFinite(n) ? Math.round(n) : 0}</v></c>`;
}

function numberCell(col, row, value, style = 0, decimals = 2) {
  const n = Number(value);
  return `<c r="${cellRef(col, row)}" s="${style}"><v>${(Number.isFinite(n) ? n : 0).toFixed(decimals)}</v></c>`;
}

function formulaIntCell(col, row, formula, cached, style = STYLE_TOTAL_INT) {
  const n = Number(cached);
  return `<c r="${cellRef(col, row)}" s="${style}"><f>${escapeXml(formula)}</f><v>${Number.isFinite(n) ? Math.round(n) : 0}</v></c>`;
}

function formulaNumCell(col, row, formula, cached, style = STYLE_TOTAL_PERCENT, decimals = 4) {
  const n = Number(cached);
  return `<c r="${cellRef(col, row)}" s="${style}"><f>${escapeXml(formula)}</f><v>${(Number.isFinite(n) ? n : 0).toFixed(decimals)}</v></c>`;
}

function formulaStrCell(col, row, formula, cached, style = STYLE_BAR_BODY) {
  return `<c r="${cellRef(col, row)}" s="${style}" t="str"><f>${escapeXml(formula)}</f><v>${escapeXml(cached)}</v></c>`;
}

function computeTaskStageCumulatives(task, includeFutureDates) {
  const stages = Array.isArray(task?.stages) ? task.stages : [];
  const total = Math.max(1, stages.length);
  const unitCal = normalizeOptionalPercent(task?.calibratedProgressPercent);
  let lastCompletedIdx = -1;
  stages.forEach((s, i) => {
    if (s.completed) lastCompletedIdx = i;
  });
  let completedSoFar = 0;
  let projectedSoFar = 0;
  const map = new Map();

  stages.forEach((stage, idx) => {
    const workDays = normalizeStageWorkDays(stage?.workDays);
    const plannedDate = String(stage?.plannedDate || '').trim();
    const hasPlannedFuture = !!includeFutureDates && !stage?.completed && !!plannedDate;
    if (stage?.completed) {
      completedSoFar += 1;
      projectedSoFar += 1;
    } else if (hasPlannedFuture) {
      projectedSoFar += 1;
    }
    const stageCal = normalizeOptionalPercent(stage?.calibratedPercent);
    let latestDayCal = null;
    for (let i = workDays.length - 1; i >= 0; i--) {
      const dc = normalizeOptionalPercent(workDays[i]?.calibratedPercent);
      if (dc != null) {
        latestDayCal = dc;
        break;
      }
    }
    let snap;
    if (stage?.completed) {
      const chosen = stageCal ?? latestDayCal ?? (idx === lastCompletedIdx ? unitCal : null);
      const ratio = Math.max(0, Math.min(1, (chosen ?? (completedSoFar * 100) / total) / 100));
      snap = { ratio, isEstimated: false };
    } else if (hasPlannedFuture) {
      const chosen = stageCal ?? latestDayCal;
      const ratio = Math.max(0, Math.min(1, (chosen ?? (projectedSoFar * 100) / total) / 100));
      snap = { ratio, isEstimated: true };
    } else if ((stageCal ?? latestDayCal) != null) {
      const chosen = stageCal ?? latestDayCal;
      snap = { ratio: Math.max(0, Math.min(1, chosen / 100)), isEstimated: false };
    } else {
      snap = { ratio: null, isEstimated: false };
    }
    map.set(normalizeStepKey(stage?.name), snap);
  });
  return map;
}

export function buildRepairChecklistMatrix(
  tasks,
  includeFutureDates = false,
  includeNextSteps = true,
  includePreRepair = true,
  includeObservations = true
) {
  const activeTasks = [...(tasks || [])]
    .filter((t) => !t?.deleted)
    .sort((a, b) => Number(a.sortOrder || 0) - Number(b.sortOrder || 0) || String(a.title || '').localeCompare(String(b.title || '')));
  if (activeTasks.length === 0) return [];

  const rows = [];

  const anyPreRepair = !!includePreRepair && activeTasks.some((t) => normalizeStageWorkDays(t.preRepairWorkDays).length > 0);
  if (anyPreRepair) {
    const preDaysByTaskId = new Map(activeTasks.map((t) => [t.id, normalizeStageWorkDays(t.preRepairWorkDays)]));
    const allPreDates = [
      ...new Set(
        activeTasks.flatMap((t) => (preDaysByTaskId.get(t.id) || []).map((wd) => wd.date).filter(Boolean))
      ),
    ].sort((a, b) => ddMmYyyySortKey(a).localeCompare(ddMmYyyySortKey(b)));

    for (const dateStr of allPreDates) {
      const obsList = [];
      const preCalRatios = [];
      let preDoneCount = 0;
      const preCells = activeTasks.map((task) => {
        const wd = (preDaysByTaskId.get(task.id) || []).find((entry) => entry.date === dateStr) || null;
        if (!wd) {
          return {
            taskId: task.id,
            applicable: true,
            completed: false,
            isPreRepair: true,
            hasWorkActivity: false,
            displayText: '—',
            centerStyle: STYLE_PENDING_CENTER,
          };
        }
        preDoneCount += 1;
        const dayCal = normalizeOptionalPercent(wd.calibratedPercent);
        if (dayCal != null) {
          preCalRatios.push(Math.max(0, Math.min(1, dayCal / 100)));
        }
        if (includeObservations && wd.note) {
          obsList.push(`${task.title}: ${wd.note}`);
        }
        return {
          taskId: task.id,
          applicable: true,
          completed: true,
          isPreRepair: true,
          hasWorkActivity: true,
          displayText: `◆ ${dateStr}`,
          centerStyle: STYLE_PROGRESS_CENTER,
        };
      });
      const preRatio = preCalRatios.length > 0
        ? Math.max(0, Math.min(1, preCalRatios.reduce((a, b) => a + b, 0) / preCalRatios.length))
        : null;
      rows.push({
        stepNumber: 0,
        stepName: 'Trabajos previos a la reparación',
        isPreRepairRow: true,
        cells: preCells,
        doneCount: preDoneCount,
        applicableCount: activeTasks.length,
        cumulativeRatio: preRatio,
        cumulativeIsEstimated: false,
        cumulativeDisplay: preRatio != null ? fmtPct1(preRatio * 100) : 'Previo',
        observations: includeObservations ? (obsList.slice(0, 4).join(' | ') || '—') : '—',
      });
    }
  }

  const stageCumulativesByTaskId = new Map(
    activeTasks.map((t) => [t.id, computeTaskStageCumulatives(t, includeFutureDates)])
  );

  const orderedSteps = [];
  const seenKeys = new Set();
  for (const task of activeTasks) {
    const stages = Array.isArray(task.stages) ? task.stages : [];
    for (const st of stages) {
      const k = normalizeStepKey(st?.name);
      if (k && !seenKeys.has(k)) {
        seenKeys.add(k);
        orderedSteps.push({ key: k, displayName: String(st.name || '').trim() });
      }
    }
  }

  let displayStepNum = 1;
  for (const canon of orderedSteps) {
    const matchedByTaskId = new Map(
      activeTasks.map((task) => {
        const stages = Array.isArray(task.stages) ? task.stages : [];
        return [task.id, stages.find((st) => normalizeStepKey(st?.name) === canon.key) || null];
      })
    );
    const applicableCount = Math.max(1, [...matchedByTaskId.values()].filter(Boolean).length);
    let hasAnyActivity = false;
    let hasAnyFuturePlan = false;
    const dateSet = new Set();
    let hasDatelessCompleted = false;

    for (const task of activeTasks) {
      const matched = matchedByTaskId.get(task.id);
      if (!matched) continue;
      const workDays = normalizeStageWorkDays(matched.workDays);
      const planned = String(matched.plannedDate || '').trim();
      const hasFuture = !!includeFutureDates && !matched.completed && !!planned;
      const stepCal = normalizeOptionalPercent(matched.calibratedPercent);
      if (matched.completed || workDays.length > 0 || stepCal != null) {
        hasAnyActivity = true;
      }
      if (hasFuture) {
        hasAnyFuturePlan = true;
      }
      for (const wd of workDays) {
        if (wd.date) dateSet.add(wd.date);
      }
      if (matched.completed) {
        const compDate = String(matched.completedDate || '').trim();
        if (compDate) dateSet.add(compDate);
        else hasDatelessCompleted = true;
      }
      if (hasFuture) {
        dateSet.add(planned);
      }
    }

    if (!includeNextSteps && !hasAnyActivity && !hasAnyFuturePlan) {
      continue;
    }

    const stepNumberForRows = displayStepNum++;
    const sortedDates = [...dateSet].sort((a, b) => ddMmYyyySortKey(a).localeCompare(ddMmYyyySortKey(b)));

    if (sortedDates.length === 0) {
      const actualRatios = [];
      let doneCount = 0;
      const bladeCells = activeTasks.map((task) => {
        const matched = matchedByTaskId.get(task.id);
        if (!matched) {
          return {
            taskId: task.id,
            applicable: false,
            completed: false,
            isPreRepair: false,
            hasWorkActivity: false,
            displayText: 'N/A',
            centerStyle: STYLE_PENDING_CENTER,
          };
        }
        const snap = stageCumulativesByTaskId.get(task.id)?.get(canon.key);
        if (snap?.ratio != null && !snap.isEstimated) actualRatios.push(snap.ratio);
        if (matched.completed) {
          doneCount += 1;
          return {
            taskId: task.id,
            applicable: true,
            completed: true,
            isPreRepair: false,
            hasWorkActivity: true,
            displayText: '✓ Cumplido',
            centerStyle: STYLE_DONE_CENTER,
          };
        }
        return {
          taskId: task.id,
          applicable: true,
          completed: false,
          isPreRepair: false,
          hasWorkActivity: false,
          displayText: '[ ] Pendiente',
          centerStyle: STYLE_PENDING_CENTER,
        };
      });
      const cumRatio = actualRatios.length > 0
        ? Math.max(0, Math.min(1, actualRatios.reduce((a, b) => a + b, 0) / actualRatios.length))
        : null;
      rows.push({
        stepNumber: stepNumberForRows,
        stepName: canon.displayName,
        isPreRepairRow: false,
        cells: bladeCells,
        doneCount,
        applicableCount,
        cumulativeRatio: cumRatio,
        cumulativeIsEstimated: false,
        cumulativeDisplay: cumRatio != null ? fmtPct1(cumRatio * 100) : '—',
        observations: '—',
      });
    } else {
      for (const dateStr of sortedDates) {
        const obsParts = [];
        let doneCount = 0;
        const actualRatios = [];
        const estimatedRatios = [];

        const bladeCells = activeTasks.map((task) => {
          const matched = matchedByTaskId.get(task.id);
          if (!matched) {
            return {
              taskId: task.id,
              applicable: false,
              completed: false,
              isPreRepair: false,
              hasWorkActivity: false,
              displayText: 'N/A',
              centerStyle: STYLE_PENDING_CENTER,
            };
          }
          const workDays = normalizeStageWorkDays(matched.workDays);
          const wdOnD = workDays.find((wd) => wd.date === dateStr) || null;
          const compDate = matched.completed ? String(matched.completedDate || '').trim() : '';
          const planned = String(matched.plannedDate || '').trim();
          const isCompOnD = !!matched.completed && compDate === dateStr;
          const isPlannedOnD = !!includeFutureDates && !matched.completed && planned === dateStr;

          if (includeObservations && wdOnD?.note) {
            obsParts.push(`${task.title}: ${wdOnD.note}`);
          }

          if (isCompOnD) {
            doneCount += 1;
            const dayCal = normalizeOptionalPercent(wdOnD?.calibratedPercent);
            const dayRatio = dayCal != null ? dayCal / 100 : null;
            const snapRatio = stageCumulativesByTaskId.get(task.id)?.get(canon.key)?.ratio ?? null;
            const chosenRatio = dayRatio ?? snapRatio;
            if (chosenRatio != null) actualRatios.push(Math.max(0, Math.min(1, chosenRatio)));
            return {
              taskId: task.id,
              applicable: true,
              completed: true,
              isPreRepair: false,
              hasWorkActivity: true,
              displayText: `✓ ${dateStr}`,
              centerStyle: STYLE_DONE_CENTER,
            };
          }
          if (wdOnD != null) {
            const dayCal = normalizeOptionalPercent(wdOnD.calibratedPercent);
            if (dayCal != null) actualRatios.push(Math.max(0, Math.min(1, dayCal / 100)));
            return {
              taskId: task.id,
              applicable: true,
              completed: false,
              isPreRepair: false,
              hasWorkActivity: true,
              displayText: `◷ ${dateStr}`,
              centerStyle: STYLE_PROGRESS_CENTER,
            };
          }
          if (isPlannedOnD) {
            const snapRatio = stageCumulativesByTaskId.get(task.id)?.get(canon.key)?.ratio ?? null;
            if (snapRatio != null) estimatedRatios.push(Math.max(0, Math.min(1, snapRatio)));
            return {
              taskId: task.id,
              applicable: true,
              completed: false,
              isPreRepair: false,
              hasWorkActivity: false,
              displayText: `◌ Tent. ${dateStr}`,
              centerStyle: STYLE_PLANNED_CENTER,
            };
          }
          return {
            taskId: task.id,
            applicable: true,
            completed: false,
            isPreRepair: false,
            hasWorkActivity: false,
            displayText: '—',
            centerStyle: STYLE_PENDING_CENTER,
          };
        });

        let cumRatio = null;
        let cumEst = false;
        let cumDisp = '—';
        if (actualRatios.length > 0) {
          cumRatio = Math.max(0, Math.min(1, actualRatios.reduce((a, b) => a + b, 0) / actualRatios.length));
          cumEst = false;
          cumDisp = fmtPct1(cumRatio * 100);
        } else if (estimatedRatios.length > 0) {
          cumRatio = Math.max(0, Math.min(1, estimatedRatios.reduce((a, b) => a + b, 0) / estimatedRatios.length));
          cumEst = true;
          cumDisp = `${fmtPct1(cumRatio * 100)} (est.)`;
        }

        rows.push({
          stepNumber: stepNumberForRows,
          stepName: canon.displayName,
          isPreRepairRow: false,
          cells: bladeCells,
          doneCount,
          applicableCount,
          cumulativeRatio: cumRatio,
          cumulativeIsEstimated: cumEst,
          cumulativeDisplay: cumDisp,
          observations: includeObservations ? (obsParts.slice(0, 4).join(' | ') || '—') : '—',
        });
      }

      if (hasDatelessCompleted) {
        const actualRatios = [];
        let doneCount = 0;
        const datelessCells = activeTasks.map((task) => {
          const matched = matchedByTaskId.get(task.id);
          if (matched && matched.completed && !String(matched.completedDate || '').trim()) {
            doneCount += 1;
            const snap = stageCumulativesByTaskId.get(task.id)?.get(canon.key);
            if (snap?.ratio != null && !snap.isEstimated) actualRatios.push(snap.ratio);
            return {
              taskId: task.id,
              applicable: true,
              completed: true,
              isPreRepair: false,
              hasWorkActivity: true,
              displayText: '✓ Cumplido',
              centerStyle: STYLE_DONE_CENTER,
            };
          }
          return {
            taskId: task.id,
            applicable: !!matched,
            completed: false,
            isPreRepair: false,
            hasWorkActivity: false,
            displayText: matched ? '—' : 'N/A',
            centerStyle: STYLE_PENDING_CENTER,
          };
        });
        const cumRatio = actualRatios.length > 0
          ? Math.max(0, Math.min(1, actualRatios.reduce((a, b) => a + b, 0) / actualRatios.length))
          : null;
        rows.push({
          stepNumber: stepNumberForRows,
          stepName: canon.displayName,
          isPreRepairRow: false,
          cells: datelessCells,
          doneCount,
          applicableCount,
          cumulativeRatio: cumRatio,
          cumulativeIsEstimated: false,
          cumulativeDisplay: cumRatio != null ? fmtPct1(cumRatio * 100) : '—',
          observations: '—',
        });
      }
    }
  }

  return rows;
}

export function buildRepairTimelineRows(tasks, includeFutureDates = false, includeNextSteps = true, includePreRepair = true) {
  const activeTasks = [...(tasks || [])]
    .filter((t) => !t?.deleted)
    .sort((a, b) => Number(a.sortOrder || 0) - Number(b.sortOrder || 0) || String(a.title || '').localeCompare(String(b.title || '')));

  const rows = [];
  for (const task of activeTasks) {
    const stages = Array.isArray(task.stages) ? task.stages : [];
    const total = Math.max(1, stages.length);
    const preWorkDays = includePreRepair ? normalizeStageWorkDays(task.preRepairWorkDays) : [];
    const unitCal = normalizeOptionalPercent(task.calibratedProgressPercent);

    const pendingAll = stages.filter((s) => !s.completed);
    const pendingAllSummary = pendingAll.length === 0
      ? 'Todas las etapas completadas'
      : pendingAll
          .slice(0, 4)
          .map((st) => (includeFutureDates && st.plannedDate ? `${st.name} (${st.plannedDate})` : st.name))
          .join(' → ') + (pendingAll.length > 4 ? ` (+${pendingAll.length - 4} más)` : '');

    // 1) Pre-repair worked days (before Stage 1)
    for (const wd of preWorkDays) {
      const dayCal = normalizeOptionalPercent(wd.calibratedPercent);
      const calTag = dayCal != null ? ` [${fmtPct1(dayCal)}]` : '';
      const bullet = wd.note ? `• ${wd.date}${calTag}: ${wd.note}` : `• ${wd.date}${calTag}`;
      rows.push({
        task,
        stageIndex: -1,
        stage: {
          stageId: `pre_${wd.date}`,
          name: 'Trabajos previos a la reparación',
          completed: false,
          workDays: [wd],
          calibratedPercent: dayCal,
        },
        statusLabel: 'Trabajo previo',
        dateDisplay: wd.date,
        workedDaysSummary: bullet,
        cumulativePercentOrNull: dayCal != null ? Math.max(0, Math.min(1, dayCal / 100)) : null,
        progressDisplayLabel: dayCal != null ? fmtPct1(dayCal) : 'Previo',
        observationsSummary: wd.note || 'Trabajos previos a la primera reparación',
        nextStepsSummary: includeNextSteps ? pendingAllSummary : '',
        styleCode: STYLE_PROGRESS_TEXT,
      });
    }

    // 2) Stages
    let lastCompletedIdx = -1;
    stages.forEach((s, i) => {
      if (s.completed) lastCompletedIdx = i;
    });
    let completedSoFar = 0;
    let projectedSoFar = 0;

    stages.forEach((stage, idx) => {
      const workDays = normalizeStageWorkDays(stage.workDays);
      const plannedDate = String(stage.plannedDate || '').trim();
      const hasPlannedFuture = !!includeFutureDates && !stage.completed && !!plannedDate;
      if (stage.completed) {
        completedSoFar += 1;
        projectedSoFar += 1;
      } else if (hasPlannedFuture) {
        projectedSoFar += 1;
      }

      if (!includeNextSteps && !stage.completed && workDays.length === 0 && !hasPlannedFuture) {
        return;
      }

      const statusLabel = stage.completed
        ? 'Cumplido'
        : hasPlannedFuture
        ? 'Planificado (Tentativo)'
        : workDays.length > 0
        ? 'En proceso (Calendario)'
        : 'Pendiente';

      const dateDisplay = stage.completed
        ? (String(stage.completedDate || '').trim() || 'Cumplido')
        : hasPlannedFuture
        ? `${plannedDate} (Tentativo)`
        : 'Sin fecha';

      const workedDaysSummary = workDays.length === 0
        ? '—'
        : workDays
            .map((wd) => {
              const cal = normalizeOptionalPercent(wd.calibratedPercent);
              const calTag = cal != null ? ` [${fmtPct1(cal)}]` : '';
              return wd.note ? `• ${wd.date}${calTag}: ${wd.note}` : `• ${wd.date}${calTag}`;
            })
            .join('\n');

      const stageCal = normalizeOptionalPercent(stage.calibratedPercent);
      let latestDayCal = null;
      for (let i = workDays.length - 1; i >= 0; i--) {
        const dc = normalizeOptionalPercent(workDays[i]?.calibratedPercent);
        if (dc != null) {
          latestDayCal = dc;
          break;
        }
      }

      let pctRatio = null;
      let progressDisplayLabel = '';
      if (stage.completed) {
        const chosen = stageCal ?? latestDayCal ?? (idx === lastCompletedIdx ? unitCal : null);
        pctRatio = Math.max(0, Math.min(1, (chosen ?? (completedSoFar * 100) / total) / 100));
        progressDisplayLabel = fmtPct1(pctRatio * 100);
      } else if (hasPlannedFuture) {
        const chosen = stageCal ?? latestDayCal;
        pctRatio = Math.max(0, Math.min(1, (chosen ?? (projectedSoFar * 100) / total) / 100));
        progressDisplayLabel = `${fmtPct1(pctRatio * 100)} (est.)`;
      } else if ((stageCal ?? latestDayCal) != null) {
        const chosen = stageCal ?? latestDayCal;
        pctRatio = Math.max(0, Math.min(1, chosen / 100));
        progressDisplayLabel = fmtPct1(chosen);
      } else {
        progressDisplayLabel = 'Pendiente';
      }

      const obsParts = [];
      workDays.forEach((wd) => {
        if (wd.note) obsParts.push(`${wd.date}: ${wd.note}`);
      });
      if (idx === stages.length - 1 && task.observation) {
        obsParts.push(`Obs. pala: ${task.observation}`);
      }
      const observationsSummary = obsParts.join('\n') || '—';

      let nextStepsSummary = '';
      if (includeNextSteps) {
        const remainingAfter = stages.slice(idx + 1).filter((s) => !s.completed);
        nextStepsSummary = remainingAfter.length === 0
          ? (stage.completed ? 'Última etapa de esta unidad' : 'Etapa final pendiente')
          : remainingAfter
              .slice(0, 4)
              .map((nextSt) => (includeFutureDates && nextSt.plannedDate ? `${nextSt.name} (${nextSt.plannedDate})` : nextSt.name))
              .join(' → ') + (remainingAfter.length > 4 ? ` (+${remainingAfter.length - 4} más)` : '');
      }

      const styleCode = stage.completed
        ? STYLE_DONE_TEXT
        : hasPlannedFuture
        ? STYLE_PLANNED_TEXT
        : workDays.length > 0
        ? STYLE_PROGRESS_TEXT
        : STYLE_PENDING_TEXT;

      rows.push({
        task,
        stageIndex: idx,
        stage,
        statusLabel,
        dateDisplay,
        workedDaysSummary,
        cumulativePercentOrNull: pctRatio,
        progressDisplayLabel,
        observationsSummary,
        nextStepsSummary,
        styleCode,
      });
    });
  }
  return rows;
}

export function buildRepairCalendarLogEntries(tasks, includeFutureDates = false, includePreRepair = true) {
  const activeTasks = [...(tasks || [])]
    .filter((t) => !t?.deleted)
    .sort((a, b) => Number(a.sortOrder || 0) - Number(b.sortOrder || 0) || String(a.title || '').localeCompare(String(b.title || '')));

  const logs = [];
  for (const task of activeTasks) {
    const stages = Array.isArray(task.stages) ? task.stages : [];
    const unitRatio = Math.max(0, Math.min(1, resolvedRepairReportedPercent(task) / 100));
    const preWorkDays = includePreRepair ? normalizeStageWorkDays(task.preRepairWorkDays) : [];

    for (const wd of preWorkDays) {
      const dayCal = normalizeOptionalPercent(wd.calibratedPercent);
      const dayRatio = dayCal != null ? Math.max(0, Math.min(1, dayCal / 100)) : unitRatio;
      logs.push({
        date: wd.date,
        dateSortKey: ddMmYyyySortKey(wd.date),
        entryKind: 'Trabajos previos',
        taskTitle: task.title || '',
        taskSubtitle: task.subtitle || '',
        stageName: 'Trabajos previos a la reparación',
        taskProgressRatio: dayRatio,
        note: wd.note || task.observation || 'Trabajos previos a la reparación',
        styleCode: STYLE_PROGRESS_TEXT,
      });
    }

    for (const stage of stages) {
      const stageCal = normalizeOptionalPercent(stage.calibratedPercent);
      const stageRatio = stageCal != null ? Math.max(0, Math.min(1, stageCal / 100)) : null;
      const workDays = normalizeStageWorkDays(stage.workDays);
      const loggedDates = new Set(workDays.map((w) => w.date));
      for (const wd of workDays) {
        const isCompSameDay = !!stage.completed && stage.completedDate === wd.date;
        const dayCal = normalizeOptionalPercent(wd.calibratedPercent);
        const dayRatio = dayCal != null
          ? Math.max(0, Math.min(1, dayCal / 100))
          : stageRatio ?? unitRatio;
        logs.push({
          date: wd.date,
          dateSortKey: ddMmYyyySortKey(wd.date),
          entryKind: isCompSameDay ? 'Día trabajado · Cumplido' : 'Día trabajado',
          taskTitle: task.title || '',
          taskSubtitle: task.subtitle || '',
          stageName: stage.name || '',
          taskProgressRatio: dayRatio,
          note: wd.note || task.observation || 'Avance en procedimiento',
          styleCode: isCompSameDay ? STYLE_DONE_TEXT : STYLE_PROGRESS_TEXT,
        });
      }
      if (stage.completed && stage.completedDate && !loggedDates.has(stage.completedDate)) {
        logs.push({
          date: stage.completedDate,
          dateSortKey: ddMmYyyySortKey(stage.completedDate),
          entryKind: 'Procedimiento cumplido',
          taskTitle: task.title || '',
          taskSubtitle: task.subtitle || '',
          stageName: stage.name || '',
          taskProgressRatio: stageRatio ?? unitRatio,
          note: task.observation || 'Etapa marcada como cumplida',
          styleCode: STYLE_DONE_TEXT,
        });
      }
      if (includeFutureDates && !stage.completed && stage.plannedDate) {
        logs.push({
          date: stage.plannedDate,
          dateSortKey: ddMmYyyySortKey(stage.plannedDate),
          entryKind: 'Planificado (Tentativo)',
          taskTitle: task.title || '',
          taskSubtitle: task.subtitle || '',
          stageName: stage.name || '',
          taskProgressRatio: stageRatio ?? unitRatio,
          note: 'Fecha tentativa opcional (no confirmada)',
          styleCode: STYLE_PLANNED_TEXT,
        });
      }
    }
  }

  return logs.sort((a, b) =>
    a.dateSortKey.localeCompare(b.dateSortKey) ||
    a.taskTitle.localeCompare(b.taskTitle) ||
    a.stageName.localeCompare(b.stageName)
  );
}

function styleTripleFor(baseStyle) {
  if (baseStyle === STYLE_DONE_TEXT) return [STYLE_DONE_TEXT, STYLE_DONE_CENTER, STYLE_DONE_PERCENT];
  if (baseStyle === STYLE_PLANNED_TEXT) return [STYLE_PLANNED_TEXT, STYLE_PLANNED_CENTER, STYLE_PLANNED_PERCENT];
  if (baseStyle === STYLE_PROGRESS_TEXT) return [STYLE_PROGRESS_TEXT, STYLE_PROGRESS_CENTER, STYLE_PROGRESS_PERCENT];
  return [STYLE_PENDING_TEXT, STYLE_PENDING_CENTER, STYLE_PENDING_PERCENT];
}

function buildStylesXml() {
  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    '<numFmts count="1"><numFmt numFmtId="164" formatCode="0.0%"/></numFmts>' +
    '<fonts count="10">' +
    '<font><sz val="10"/><color rgb="FF1A1C19"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>' +
    '<font><i/><sz val="10"/><color rgb="FF1B4332"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF1B4332"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF084298"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF795500"/><name val="Calibri"/></font>' +
    '<font><sz val="10"/><color rgb="FF495057"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF1B4332"/><name val="Consolas"/></font>' +
    '</fonts>' +
    '<fills count="13">' +
    '<fill><patternFill patternType="none"/></fill>' +
    '<fill><patternFill patternType="gray125"/></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FF1B4332"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FF2D6A4F"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFD8F3DC"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFEBF7EE"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFCFE2FF"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFFFF1C7"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFF5F7F6"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FF2563EB"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FF9EC5FE"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFFFE69C"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFFFF8E1"/><bgColor indexed="64"/></patternFill></fill>' +
    '</fills>' +
    '<borders count="2">' +
    '<border><left/><right/><top/><bottom/><diagonal/></border>' +
    '<border><left style="thin"><color rgb="FFCBD5CE"/></left><right style="thin"><color rgb="FFCBD5CE"/></right><top style="thin"><color rgb="FFCBD5CE"/></top><bottom style="thin"><color rgb="FFCBD5CE"/></bottom><diagonal/></border>' +
    '</borders>' +
    '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>' +
    '<cellXfs count="33">' +
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>' +
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="3" fillId="5" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="164" fontId="4" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="5" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="6" fillId="7" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="top" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="7" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="9" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="9" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="8" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="8" fillId="9" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="5" fillId="10" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="6" fillId="11" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="6" fillId="12" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="8" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '</cellXfs>' +
    '<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>' +
    '<dxfs count="0"/>' +
    '<tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>' +
    '</styleSheet>'
  );
}

function buildChecklistMatrixSheetXml(
  project,
  tasks,
  checklistRows,
  includeFutureDates,
  includeNextSteps,
  includePreRepair,
  includeObservations
) {
  const summary = computeProjectSummary(tasks, project?.projectType || 'REPARACION');
  const preWorkDaysCount = includePreRepair ? tasks.reduce((acc, t) => acc + normalizeStageWorkDays(t.preRepairWorkDays).length, 0) : 0;
  const pendingStepsCount = Math.max(0, summary.totalSteps - summary.completedSteps);
  const hasAnyCalibratedUnit = tasks.some(
    (t) => normalizeOptionalPercent(t.calibratedProgressPercent) != null || resolvedRepairDateCalibratedPercent(t) != null
  );

  const bladeCount = tasks.length;
  const matrixColCount = 2 + bladeCount + 1 + (includeObservations ? 1 : 0);
  const totalCols = Math.max(8, matrixColCount);
  const lastColLetter = colLetters(totalCols);
  const fillerAllCols = Array.from({ length: totalCols - 1 }, (_, i) => i + 2);

  const widths = Array.from({ length: totalCols }, (_, i) => {
    const col = i + 1;
    if (col === 1) return 20;
    if (col === 2) return 32;
    if (col === 6 && totalCols === 8 && bladeCount < 4) return 22;
    if (col <= 2 + bladeCount) return 22;
    if (col === 2 + bladeCount + 1) return 18;
    if (includeObservations && col === 2 + bladeCount + 2) return 36;
    if (col === 6) return 22;
    return 18;
  });
  const colsXml = widths.map((w, i) => `<col min="${i + 1}" max="${i + 1}" width="${w}" customWidth="1"/>`).join('');

  const merges = [];
  const rowsXml = [];

  rowsXml.push(`<row r="1" ht="30" customHeight="1">${inlineStrCell(1, 1, `CHECKLIST DE REPARACIÓN — ${project?.name || 'Reparación'}`, STYLE_TITLE_BANNER)}${fillerAllCols.map((c) => inlineStrCell(c, 1, '', STYLE_TITLE_BANNER)).join('')}</row>`);
  merges.push(`A1:${lastColLetter}1`);

  const subtitleText = [
    project?.siteName ? `Parque: ${project.siteName}` : '',
    project?.code ? `Código: ${project.code}` : '',
    includeNextSteps ? 'Incluye pendientes' : 'Solo cumplidos/en proceso',
    includeFutureDates ? 'Incluye proyección tentativa' : 'Solo avance real',
  ].filter(Boolean).join('   |   ');
  rowsXml.push(`<row r="2" ht="22" customHeight="1">${inlineStrCell(1, 2, subtitleText, STYLE_SUBTITLE_BANNER)}${fillerAllCols.map((c) => inlineStrCell(c, 2, '', STYLE_SUBTITLE_BANNER)).join('')}</row>`);
  merges.push(`A2:${lastColLetter}2`);
  rowsXml.push('<row r="3" ht="10" customHeight="1"/>');

  const kpiLabels = [
    'AVANCE OFICIAL',
    'PALAS / UNIDADES',
    'COMPLETADAS (100%)',
    'EN PROGRESO',
    'ETAPAS CUMPLIDAS',
    'ETAPAS PENDIENTES',
    ...(includePreRepair ? ['TRABAJOS PREVIOS'] : []),
  ];
  rowsXml.push(`<row r="4" ht="20" customHeight="1">${kpiLabels.map((l, i) => inlineStrCell(i + 1, 4, l, STYLE_KPI_LABEL)).join('')}</row>`);

  const globalRatio = hasAnyCalibratedUnit && tasks.length > 0
    ? Math.max(0, Math.min(1, tasks.reduce((acc, t) => acc + resolvedRepairReportedPercent(t) / 100, 0) / tasks.length))
    : Math.max(0, Math.min(1, summary.progressPercent / 100));
  rowsXml.push(
    `<row r="5" ht="26" customHeight="1">` +
      numberCell(1, 5, globalRatio, STYLE_KPI_PERCENT, 4) +
      integerCell(2, 5, summary.totalTasks, STYLE_KPI_VALUE) +
      integerCell(3, 5, summary.completedTasks, STYLE_KPI_VALUE) +
      integerCell(4, 5, summary.partialTasks, STYLE_KPI_VALUE) +
      integerCell(5, 5, summary.completedSteps, STYLE_KPI_VALUE) +
      integerCell(6, 5, pendingStepsCount, STYLE_KPI_VALUE) +
      (includePreRepair ? integerCell(7, 5, preWorkDaysCount, STYLE_KPI_VALUE) : '') +
      `</row>`
  );

  rowsXml.push('<row r="6" ht="10" customHeight="1"/>');
  rowsXml.push(`<row r="7" ht="22" customHeight="1">${inlineStrCell(1, 7, 'RESUMEN OFICIAL POR PALA / UNIDAD', STYLE_KPI_LABEL)}${[2, 3, 4, 5, 6, 7, 8].map((c) => inlineStrCell(c, 7, '', STYLE_KPI_LABEL)).join('')}</row>`);
  merges.push('A7:H7');

  const bladeSummaryHeaders = [
    'Pala / Unidad',
    'Turbina / Referencia',
    'Etapas Cumplidas',
    'Total Etapas',
    '% Oficial',
    'Barra Visual de Avance',
    'Estado Actual',
    'Última Fecha',
  ];
  rowsXml.push(`<row r="8" ht="26" customHeight="1">${bladeSummaryHeaders.map((h, i) => inlineStrCell(i + 1, 8, h, STYLE_HEADER)).join('')}</row>`);

  let rowNum = 9;
  const summaryRowByTaskId = new Map();
  const firstSummaryDataRow = rowNum;
  for (const task of tasks) {
    summaryRowByTaskId.set(task.id, rowNum);
    const stages = Array.isArray(task.stages) ? task.stages : [];
    const doneCount = stages.filter((s) => s.completed).length;
    const totalCount = stages.length;
    const calUnitPct = normalizeOptionalPercent(task.calibratedProgressPercent) ?? resolvedRepairDateCalibratedPercent(task);
    const officialRatio = Math.max(0, Math.min(1, resolvedRepairReportedPercent(task) / 100));
    const preDays = includePreRepair ? normalizeStageWorkDays(task.preRepairWorkDays) : [];

    const allDates = [];
    for (const wd of preDays) {
      if (wd.date) allDates.push(wd.date);
    }
    for (const st of stages) {
      if (st.completed && st.completedDate) allDates.push(st.completedDate);
      for (const wd of normalizeStageWorkDays(st.workDays)) allDates.push(wd.date);
    }
    const latestDate = allDates.sort((a, b) => ddMmYyyySortKey(b).localeCompare(ddMmYyyySortKey(a)))[0] || '—';

    const statusText = totalCount > 0 && doneCount === totalCount
      ? 'Completada'
      : doneCount > 0 || preDays.length > 0 || stages.some((s) => Array.isArray(s.workDays) && s.workDays.length > 0)
      ? 'En Progreso'
      : includeFutureDates && stages.some((s) => !!s.plannedDate)
      ? 'Planificada (Tent.)'
      : 'Pendiente';

    const baseStyle = statusText === 'Completada'
      ? STYLE_DONE_TEXT
      : statusText === 'En Progreso'
      ? STYLE_PROGRESS_TEXT
      : statusText === 'Planificada (Tent.)'
      ? STYLE_PLANNED_TEXT
      : STYLE_PENDING_TEXT;
    const [textStyle, centerStyle, pctStyle] = styleTripleFor(baseStyle);

    const pctCell = calUnitPct != null
      ? numberCell(5, rowNum, officialRatio, pctStyle, 4)
      : formulaNumCell(5, rowNum, `IF(D${rowNum}>0,C${rowNum}/D${rowNum},0)`, officialRatio, pctStyle, 4);
    const barFormula = `REPT("█",MAX(0,MIN(10,ROUND(E${rowNum}*10,0))))&REPT("░",10-MAX(0,MIN(10,ROUND(E${rowNum}*10,0))))&"  "&ROUND(E${rowNum}*100,0)&"%"`;

    rowsXml.push(
      `<row r="${rowNum}" ht="23" customHeight="1">` +
        inlineStrCell(1, rowNum, task.title || '', textStyle) +
        inlineStrCell(2, rowNum, task.subtitle || '—', textStyle) +
        integerCell(3, rowNum, doneCount, centerStyle) +
        integerCell(4, rowNum, totalCount, centerStyle) +
        pctCell +
        formulaStrCell(6, rowNum, barFormula, renderVisualBar(officialRatio), STYLE_BAR_DONE) +
        inlineStrCell(7, rowNum, statusText, centerStyle) +
        inlineStrCell(8, rowNum, latestDate, centerStyle) +
        `</row>`
    );
    rowNum++;
  }

  if (tasks.length > 0) {
    const lastSummaryRow = rowNum - 1;
    const totalRatio = hasAnyCalibratedUnit
      ? Math.max(0, Math.min(1, tasks.reduce((acc, t) => acc + resolvedRepairReportedPercent(t) / 100, 0) / tasks.length))
      : summary.totalSteps > 0
      ? Math.max(0, Math.min(1, summary.completedSteps / summary.totalSteps))
      : 0;
    const totalPctCell = hasAnyCalibratedUnit
      ? formulaNumCell(5, rowNum, `AVERAGE(E${firstSummaryDataRow}:E${lastSummaryRow})`, totalRatio, STYLE_TOTAL_PERCENT, 4)
      : formulaNumCell(5, rowNum, `IF(D${rowNum}>0,C${rowNum}/D${rowNum},0)`, totalRatio, STYLE_TOTAL_PERCENT, 4);
    const totalBarFormula = `REPT("█",MAX(0,MIN(10,ROUND(E${rowNum}*10,0))))&REPT("░",10-MAX(0,MIN(10,ROUND(E${rowNum}*10,0))))&"  "&ROUND(E${rowNum}*100,0)&"%"`;

    rowsXml.push(
      `<row r="${rowNum}" ht="25" customHeight="1">` +
        inlineStrCell(1, rowNum, 'PROMEDIO / TOTAL PARQUE', STYLE_TOTAL_LABEL) +
        inlineStrCell(2, rowNum, `${tasks.length} unidades`, STYLE_TOTAL_LABEL) +
        formulaIntCell(3, rowNum, `SUM(C${firstSummaryDataRow}:C${lastSummaryRow})`, summary.completedSteps, STYLE_TOTAL_INT) +
        formulaIntCell(4, rowNum, `SUM(D${firstSummaryDataRow}:D${lastSummaryRow})`, summary.totalSteps, STYLE_TOTAL_INT) +
        totalPctCell +
        formulaStrCell(6, rowNum, totalBarFormula, renderVisualBar(totalRatio), STYLE_BAR_DONE) +
        inlineStrCell(7, rowNum, totalRatio >= 0.999 ? 'Finalizado' : 'Activo', STYLE_TOTAL_INT) +
        inlineStrCell(8, rowNum, '', STYLE_TOTAL_LABEL) +
        `</row>`
    );
    rowNum++;
  }

  rowsXml.push(`<row r="${rowNum}" ht="12" customHeight="1"/>`);
  rowNum++;

  const matrixLastColLetter = colLetters(matrixColCount);
  const matrixFiller = Array.from({ length: matrixColCount - 1 }, (_, i) => i + 2);
  rowsXml.push(`<row r="${rowNum}" ht="24" customHeight="1">${inlineStrCell(1, rowNum, 'MATRIZ CHECKLIST DE PROCEDIMIENTOS (PASOS DESGLOSADOS POR PALA)', STYLE_KPI_LABEL)}${matrixFiller.map((c) => inlineStrCell(c, rowNum, '', STYLE_KPI_LABEL)).join('')}</row>`);
  merges.push(`A${rowNum}:${matrixLastColLetter}${rowNum}`);
  rowNum++;

  const legendParts = [
    'Estados:   ✓ Cumplido con fecha',
    '◷ En proceso',
    ...(includePreRepair ? ['◆ Trabajo previo'] : []),
    ...(includeFutureDates ? ['◌ Tentativo futuro'] : []),
    '[ ] Pendiente',
  ].join('   |   ');
  rowsXml.push(`<row r="${rowNum}" ht="20" customHeight="1">${inlineStrCell(1, rowNum, legendParts, STYLE_SUBTITLE_BANNER)}${matrixFiller.map((c) => inlineStrCell(c, rowNum, '', STYLE_SUBTITLE_BANNER)).join('')}</row>`);
  merges.push(`A${rowNum}:${matrixLastColLetter}${rowNum}`);
  rowNum++;

  const matrixHeaderRow = rowNum;
  const colAcumulado = 3 + bladeCount;
  const colObsPaso = colAcumulado + 1;
  rowsXml.push(
    `<row r="${matrixHeaderRow}" ht="32" customHeight="1">` +
      inlineStrCell(1, matrixHeaderRow, '# Paso', STYLE_HEADER) +
      inlineStrCell(2, matrixHeaderRow, 'Procedimiento / Etapa', STYLE_HEADER) +
      tasks.map((t, idx) => inlineStrCell(3 + idx, matrixHeaderRow, t.subtitle ? `${t.title}\n${t.subtitle}` : t.title, STYLE_HEADER)).join('') +
      inlineStrCell(colAcumulado, matrixHeaderRow, '% Avance a la Fecha', STYLE_HEADER) +
      (includeObservations ? inlineStrCell(colObsPaso, matrixHeaderRow, 'Observaciones del Paso', STYLE_HEADER) : '') +
      `</row>`
  );
  rowNum++;

  if (tasks.length === 0 || checklistRows.length === 0) {
    rowsXml.push(`<row r="${rowNum}" ht="24" customHeight="1">${inlineStrCell(1, rowNum, 'Sin procedimientos registrados para mostrar.', STYLE_BODY_WRAP)}${matrixFiller.map((c) => inlineStrCell(c, rowNum, '', STYLE_BODY_WRAP)).join('')}</row>`);
    merges.push(`A${rowNum}:${matrixLastColLetter}${rowNum}`);
  } else {
    const firstStepRow = rowNum;

    for (const mRow of checklistRows) {
      const maxCellLines = Math.max(1, ...(mRow.cells || []).map((c) => String(c.displayText || '').split('\n').length));
      const obsLines = includeObservations ? Math.floor((mRow.observations || '').length / 34) + 1 : 1;
      const rowHeight = Math.max(24, Math.min(180, Math.max(maxCellLines, obsLines) * 15 + 10));
      const cumCell = mRow.cumulativeRatio != null && !mRow.cumulativeIsEstimated
        ? numberCell(colAcumulado, rowNum, mRow.cumulativeRatio, STYLE_KPI_PERCENT, 4)
        : inlineStrCell(colAcumulado, rowNum, mRow.cumulativeDisplay, STYLE_BODY_CENTER);

      rowsXml.push(
        `<row r="${rowNum}" ht="${rowHeight}" customHeight="1">` +
          integerCell(1, rowNum, mRow.stepNumber, STYLE_BODY_CENTER) +
          inlineStrCell(2, rowNum, mRow.stepName, STYLE_BODY_WRAP) +
          mRow.cells.map((cell, bIdx) => inlineStrCell(3 + bIdx, rowNum, cell.displayText, cell.centerStyle)).join('') +
          cumCell +
          (includeObservations ? inlineStrCell(colObsPaso, rowNum, mRow.observations, STYLE_BODY_WRAP) : '') +
          `</row>`
      );
      rowNum++;
    }

    const lastStepRow = rowNum - 1;
    const firstNonPreRow = checklistRows[0].isPreRepairRow && firstStepRow < lastStepRow ? firstStepRow + 1 : firstStepRow;

    rowsXml.push(
      `<row r="${rowNum}" ht="24" customHeight="1">` +
        inlineStrCell(1, rowNum, '✓', STYLE_TOTAL_INT) +
        inlineStrCell(2, rowNum, 'ETAPAS CUMPLIDAS POR PALA', STYLE_TOTAL_LABEL) +
        tasks
          .map((t, bIdx) => {
            const cCol = colLetters(3 + bIdx);
            const stList = Array.isArray(t.stages) ? t.stages : [];
            const bDone = stList.filter((s) => s.completed).length;
            const bTot = stList.length;
            const countF = `COUNTIF(${cCol}${firstNonPreRow}:${cCol}${lastStepRow},"✓*")&" / ${bTot}"`;
            return formulaStrCell(3 + bIdx, rowNum, countF, `${bDone} / ${bTot}`, STYLE_TOTAL_INT);
          })
          .join('') +
        inlineStrCell(colAcumulado, rowNum, `${summary.completedSteps} / ${summary.totalSteps}`, STYLE_TOTAL_INT) +
        (includeObservations ? inlineStrCell(colObsPaso, rowNum, '', STYLE_TOTAL_LABEL) : '') +
        `</row>`
    );
    rowNum++;

    rowsXml.push(
      `<row r="${rowNum}" ht="24" customHeight="1">` +
        inlineStrCell(1, rowNum, '%', STYLE_TOTAL_INT) +
        inlineStrCell(2, rowNum, '% AVANCE OFICIAL REPORTADO', STYLE_TOTAL_LABEL) +
        tasks
          .map((t, bIdx) => {
            const sumRow = summaryRowByTaskId.get(t.id) ?? firstSummaryDataRow;
            const bRatio = Math.max(0, Math.min(1, resolvedRepairReportedPercent(t) / 100));
            return formulaNumCell(3 + bIdx, rowNum, `E${sumRow}`, bRatio, STYLE_TOTAL_PERCENT, 4);
          })
          .join('') +
        formulaNumCell(colAcumulado, rowNum, 'A5', globalRatio, STYLE_TOTAL_PERCENT, 4) +
        (includeObservations ? inlineStrCell(colObsPaso, rowNum, '', STYLE_TOTAL_LABEL) : '') +
        `</row>`
    );
  }

  const dataBars = [];
  if (tasks.length > 0) {
    dataBars.push([`E${firstSummaryDataRow}:E${firstSummaryDataRow + tasks.length - 1}`, 1]);
  }
  if (tasks.length > 0 && checklistRows.length > 0) {
    const matrixFirstRow = matrixHeaderRow + 1;
    const matrixLastRow = matrixFirstRow + checklistRows.length - 1;
    const colAcumLtr = colLetters(colAcumulado);
    dataBars.push([`${colAcumLtr}${matrixFirstRow}:${colAcumLtr}${matrixLastRow}`, 2]);
  }
  const cfXml = dataBars
    .map(([sqref, prio]) => `<conditionalFormatting sqref="${sqref}"><cfRule type="dataBar" priority="${prio}"><dataBar minLength="0" maxLength="100" showValue="1"><cfvo type="num" val="0"/><cfvo type="num" val="1"/><color rgb="FF2D6A4F"/></dataBar></cfRule></conditionalFormatting>`)
    .join('');

  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    '<sheetViews><sheetView workbookViewId="0"><pane ySplit="2" topLeftCell="A3" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>' +
    `<cols>${colsXml}</cols>` +
    `<sheetData>${rowsXml.join('')}</sheetData>` +
    `<mergeCells count="${merges.length}">${merges.map((ref) => `<mergeCell ref="${ref}"/>`).join('')}</mergeCells>` +
    cfXml +
    '</worksheet>'
  );
}

function buildGanttSheetXml(project, entries, includeFutureDates, includeNextSteps, includeObservations) {
  const dateSet = new Set();
  for (const e of entries) {
    if (e.stageIndex < 0) {
      if (e.dateDisplay) dateSet.add(e.dateDisplay);
    } else {
      for (const wd of normalizeStageWorkDays(e.stage?.workDays)) {
        if (wd.date) dateSet.add(wd.date);
      }
      if (e.stage?.completed && e.stage?.completedDate) {
        dateSet.add(e.stage.completedDate);
      }
      if (includeFutureDates && !e.stage?.completed && e.stage?.plannedDate) {
        dateSet.add(e.stage.plannedDate);
      }
    }
  }
  const timelineDates = [...dateSet]
    .sort((a, b) => ddMmYyyySortKey(a).localeCompare(ddMmYyyySortKey(b)))
    .slice(-90);

  const fixedColsCount = 6;
  const dateStartCol = fixedColsCount + 1;
  const lastDateCol = dateStartCol + Math.max(1, timelineDates.length) - 1;
  const obsCol = includeObservations ? lastDateCol + 1 : -1;
  const totalCols = includeObservations ? obsCol : lastDateCol;
  const lastColLetter = colLetters(totalCols);
  const fillerAllCols = Array.from({ length: totalCols - 1 }, (_, i) => i + 2);

  const widths = [20, 6.5, 30, 20, 12, 19];
  if (timelineDates.length === 0) widths.push(14);
  else timelineDates.forEach(() => widths.push(6.8));
  if (includeObservations) widths.push(38);
  const colsXml = widths.map((w, i) => `<col min="${i + 1}" max="${i + 1}" width="${w}" customWidth="1"/>`).join('');

  const merges = [];
  const rowsXml = [];

  rowsXml.push(`<row r="1" ht="30" customHeight="1">${inlineStrCell(1, 1, `CRONOGRAMA GANTT DE REPARACIÓN — ${project?.name || 'Reparación'}`, STYLE_TITLE_BANNER)}${fillerAllCols.map((c) => inlineStrCell(c, 1, '', STYLE_TITLE_BANNER)).join('')}</row>`);
  merges.push(`A1:${lastColLetter}1`);

  const futurePart = includeFutureDates ? 'Incluye fechas tentativas futuras' : 'Solo avance real y días trabajados';
  const nextPart = includeNextSteps ? 'Incluye próximos pasos' : 'Solo pasos cumplidos o en curso';
  rowsXml.push(`<row r="2" ht="20" customHeight="1">${inlineStrCell(1, 2, `Diagrama temporal por fechas · ${futurePart} · ${nextPart}`, STYLE_SUBTITLE_BANNER)}${fillerAllCols.map((c) => inlineStrCell(c, 2, '', STYLE_SUBTITLE_BANNER)).join('')}</row>`);
  merges.push(`A2:${lastColLetter}2`);

  rowsXml.push(`<row r="3" ht="20" customHeight="1">${inlineStrCell(1, 3, 'Leyenda Gantt:   ◆ Trabajo previo   |   ■ Día trabajado   |   ─ Continuidad   |   ✓ Cumplimiento oficial   |   ◌ Tentativo futuro', STYLE_KPI_LABEL)}${fillerAllCols.map((c) => inlineStrCell(c, 3, '', STYLE_KPI_LABEL)).join('')}</row>`);
  merges.push(`A3:${lastColLetter}3`);

  // Row 4: Month Groups
  let row4Xml = `<row r="4" ht="20" customHeight="1">${inlineStrCell(1, 4, 'IDENTIFICACIÓN DEL PROCEDIMIENTO', STYLE_HEADER_MONTH)}`;
  for (let c = 2; c <= fixedColsCount; c++) row4Xml += inlineStrCell(c, 4, '', STYLE_HEADER_MONTH);
  merges.push(`A4:${colLetters(fixedColsCount)}4`);

  if (timelineDates.length === 0) {
    row4Xml += inlineStrCell(dateStartCol, 4, 'CALENDARIO', STYLE_HEADER_MONTH);
  } else {
    const months = timelineDates.map((d) => monthYearTitle(d));
    let spanStart = 0;
    while (spanStart < months.length) {
      const mLabel = months[spanStart];
      let spanEnd = spanStart;
      while (spanEnd + 1 < months.length && months[spanEnd + 1] === mLabel) spanEnd++;
      const cStart = dateStartCol + spanStart;
      const cEnd = dateStartCol + spanEnd;
      row4Xml += inlineStrCell(cStart, 4, mLabel.toUpperCase(), STYLE_HEADER_MONTH);
      for (let c = cStart + 1; c <= cEnd; c++) row4Xml += inlineStrCell(c, 4, '', STYLE_HEADER_MONTH);
      if (cEnd > cStart) merges.push(`${colLetters(cStart)}4:${colLetters(cEnd)}4`);
      spanStart = spanEnd + 1;
    }
  }
  if (includeObservations) {
    row4Xml += inlineStrCell(obsCol, 4, 'NOTAS', STYLE_HEADER_MONTH);
  }
  row4Xml += '</row>';
  rowsXml.push(row4Xml);

  // Row 5: Column headers
  rowsXml.push(
    `<row r="5" ht="28" customHeight="1">` +
      inlineStrCell(1, 5, 'Pala / Unidad', STYLE_HEADER) +
      inlineStrCell(2, 5, '#', STYLE_HEADER) +
      inlineStrCell(3, 5, 'Procedimiento / Etapa', STYLE_HEADER) +
      inlineStrCell(4, 5, 'Estado', STYLE_HEADER) +
      inlineStrCell(5, 5, '% Oficial', STYLE_HEADER) +
      inlineStrCell(6, 5, 'Barra', STYLE_HEADER) +
      (timelineDates.length === 0
        ? inlineStrCell(dateStartCol, 5, 'Sin fechas', STYLE_HEADER)
        : timelineDates.map((d, idx) => inlineStrCell(dateStartCol + idx, 5, shortDayMonth(d), STYLE_HEADER)).join('')) +
      (includeObservations ? inlineStrCell(obsCol, 5, 'Observaciones y Días', STYLE_HEADER) : '') +
      `</row>`
  );

  let rowNum = 6;
  if (entries.length === 0) {
    rowsXml.push(`<row r="${rowNum}" ht="24" customHeight="1">${inlineStrCell(1, rowNum, 'Sin procedimientos registrados todavía.', STYLE_BODY_WRAP)}${fillerAllCols.map((c) => inlineStrCell(c, rowNum, '', STYLE_BODY_WRAP)).join('')}</row>`);
    merges.push(`A${rowNum}:${lastColLetter}${rowNum}`);
  } else {
    for (const entry of entries) {
      const [textStyle, centerStyle, pctStyle] = styleTripleFor(entry.styleCode);
      let obsFull = '';
      if (includeObservations) {
        const obsParts = [];
        if (entry.dateDisplay !== 'Sin fecha' && entry.dateDisplay !== 'Cumplido') {
          obsParts.push(`Fecha: ${entry.dateDisplay}`);
        }
        if (entry.workedDaysSummary && entry.workedDaysSummary !== '—') obsParts.push(entry.workedDaysSummary);
        if (entry.observationsSummary && entry.observationsSummary !== '—' && entry.observationsSummary !== entry.workedDaysSummary) {
          obsParts.push(entry.observationsSummary);
        }
        if (includeNextSteps && entry.nextStepsSummary) {
          obsParts.push(`Siguientes: ${entry.nextStepsSummary}`);
        }
        obsFull = [...new Set(obsParts)].join('\n') || '—';
      }
      const lineCount = includeObservations ? Math.max(1, obsFull.split('\n').length) : 1;
      const rowHeight = includeObservations ? Math.max(22, Math.min(110, lineCount * 15 + 8)) : 24;

      const pctRatio = entry.cumulativePercentOrNull;
      let pctCells = '';
      if (pctRatio != null && !entry.progressDisplayLabel.includes('(est.)')) {
        pctCells =
          numberCell(5, rowNum, pctRatio, pctStyle, 4) +
          formulaStrCell(6, rowNum, `REPT("█",MAX(0,MIN(10,ROUND(E${rowNum}*10,0))))&REPT("░",10-MAX(0,MIN(10,ROUND(E${rowNum}*10,0))))&"  "&ROUND(E${rowNum}*100,0)&"%"`, renderVisualBar(pctRatio), STYLE_BAR_BODY);
      } else {
        pctCells =
          inlineStrCell(5, rowNum, entry.progressDisplayLabel, centerStyle) +
          inlineStrCell(6, rowNum, pctRatio != null ? renderVisualBar(pctRatio) : '░░░░░░░░░░  0%', STYLE_BAR_BODY);
      }

      let ganttCells = '';
      if (timelineDates.length === 0) {
        ganttCells = inlineStrCell(dateStartCol, rowNum, '', STYLE_BODY);
      } else {
        const workedSet = new Set(normalizeStageWorkDays(entry.stage?.workDays).map((w) => w.date));
        const compDate = entry.stageIndex >= 0 && entry.stage?.completed ? String(entry.stage.completedDate || '').trim() : '';
        const planDate = includeFutureDates && entry.stageIndex >= 0 && !entry.stage?.completed ? String(entry.stage?.plannedDate || '').trim() : '';
        const activeKeys = [...workedSet].map((d) => ddMmYyyySortKey(d)).filter(Boolean);
        if (compDate) activeKeys.push(ddMmYyyySortKey(compDate));
        const minActiveKey = activeKeys.sort()[0] || '';
        const compKey = compDate ? ddMmYyyySortKey(compDate) : '';
        const planKey = planDate ? ddMmYyyySortKey(planDate) : '';

        ganttCells = timelineDates
          .map((dStr, dIdx) => {
            const col = dateStartCol + dIdx;
            const dKey = ddMmYyyySortKey(dStr);
            if (entry.stageIndex < 0 && workedSet.has(dStr)) {
              return inlineStrCell(col, rowNum, '◆', STYLE_GANTT_PRE);
            }
            if (compDate && dStr === compDate) {
              return inlineStrCell(col, rowNum, '✓', STYLE_GANTT_DONE);
            }
            if (workedSet.has(dStr)) {
              return inlineStrCell(col, rowNum, '■', STYLE_GANTT_WORK);
            }
            if (planDate && dStr === planDate) {
              return inlineStrCell(col, rowNum, '◌', STYLE_GANTT_PLAN);
            }
            if (minActiveKey && compKey && dKey > minActiveKey && dKey < compKey) {
              return inlineStrCell(col, rowNum, '─', STYLE_GANTT_SPAN);
            }
            if (minActiveKey && planKey && dKey > minActiveKey && dKey < planKey) {
              return inlineStrCell(col, rowNum, '┄', STYLE_GANTT_PLAN_SPAN);
            }
            return inlineStrCell(col, rowNum, '', STYLE_BODY);
          })
          .join('');
      }

      rowsXml.push(
        `<row r="${rowNum}" ht="${rowHeight}" customHeight="1">` +
          inlineStrCell(1, rowNum, entry.task.title || '', textStyle) +
          integerCell(2, rowNum, entry.stageIndex < 0 ? 0 : entry.stageIndex + 1, centerStyle) +
          inlineStrCell(3, rowNum, entry.stage.name || '', textStyle) +
          inlineStrCell(4, rowNum, entry.statusLabel, centerStyle) +
          pctCells +
          ganttCells +
          (includeObservations ? inlineStrCell(obsCol, rowNum, obsFull, textStyle) : '') +
          `</row>`
      );
      rowNum++;
    }
  }

  const autoFilterXml = entries.length > 0 ? `<autoFilter ref="A5:${lastColLetter}${rowNum - 1}"/>` : '';
  const cfXml = entries.length > 0
    ? `<conditionalFormatting sqref="E6:E${rowNum - 1}"><cfRule type="dataBar" priority="1"><dataBar minLength="0" maxLength="100" showValue="1"><cfvo type="num" val="0"/><cfvo type="num" val="1"/><color rgb="FF2D6A4F"/></dataBar></cfRule></conditionalFormatting>`
    : '';
  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    `<sheetViews><sheetView workbookViewId="0"><pane xSplit="${fixedColsCount}" ySplit="5" topLeftCell="${colLetters(dateStartCol)}6" activePane="bottomRight" state="frozen"/></sheetView></sheetViews>` +
    `<cols>${colsXml}</cols>` +
    `<sheetData>${rowsXml.join('')}</sheetData>` +
    autoFilterXml +
    `<mergeCells count="${merges.length}">${merges.map((ref) => `<mergeCell ref="${ref}"/>`).join('')}</mergeCells>` +
    cfXml +
    '</worksheet>'
  );
}

function buildCalendarSheetXml(project, logs, includeFutureDates, includePreRepair, includeObservations) {
  const widths = [16, 24, 20, 20, 32, 18, ...(includeObservations ? [48] : [])];
  const totalCols = widths.length;
  const lastColLetter = colLetters(totalCols);
  const fillerAllCols = Array.from({ length: totalCols - 1 }, (_, i) => i + 2);
  const colsXml = widths.map((w, i) => `<col min="${i + 1}" max="${i + 1}" width="${w}" customWidth="1"/>`).join('');
  const rowsXml = [];

  rowsXml.push(`<row r="1" ht="30" customHeight="1">${inlineStrCell(1, 1, `BITÁCORA DIARIA — ${project?.name || 'Reparación'}`, STYLE_TITLE_BANNER)}${fillerAllCols.map((c) => inlineStrCell(c, 1, '', STYLE_TITLE_BANNER)).join('')}</row>`);
  const sub =
    'Registro cronológico por día trabajado' +
    (includePreRepair ? ', trabajos previos' : '') +
    ' y fechas de cumplimiento' +
    (includeFutureDates ? ' (incluye fechas tentativas)' : '');
  rowsXml.push(`<row r="2" ht="22" customHeight="1">${inlineStrCell(1, 2, sub, STYLE_SUBTITLE_BANNER)}${fillerAllCols.map((c) => inlineStrCell(c, 2, '', STYLE_SUBTITLE_BANNER)).join('')}</row>`);
  rowsXml.push('<row r="3" ht="8" customHeight="1"/>');

  const headers = [
    'Fecha',
    'Tipo de Registro',
    'Pala / Unidad',
    'Turbina / Ref.',
    'Procedimiento',
    '% Oficial Reportado',
    ...(includeObservations ? ['Observación del Día'] : []),
  ];
  rowsXml.push(`<row r="4" ht="28" customHeight="1">${headers.map((h, i) => inlineStrCell(i + 1, 4, h, STYLE_HEADER)).join('')}</row>`);

  let rowNum = 5;
  if (logs.length === 0) {
    rowsXml.push(`<row r="${rowNum}" ht="24" customHeight="1">${inlineStrCell(1, rowNum, 'Sin días registrados en calendario todavía. Usa el icono de calendario en cada procedimiento.', STYLE_BODY_WRAP)}${fillerAllCols.map((c) => inlineStrCell(c, rowNum, '', STYLE_BODY_WRAP)).join('')}</row>`);
  } else {
    for (const log of logs) {
      const [textStyle, centerStyle, pctStyle] = styleTripleFor(log.styleCode);
      const lineCount = includeObservations ? Math.max(1, Math.ceil((log.note || '').length / 42)) : 1;
      const rowHeight = includeObservations ? Math.max(22, Math.min(96, lineCount * 15 + 8)) : 22;

      rowsXml.push(
        `<row r="${rowNum}" ht="${rowHeight}" customHeight="1">` +
          inlineStrCell(1, rowNum, log.date, centerStyle) +
          inlineStrCell(2, rowNum, log.entryKind, centerStyle) +
          inlineStrCell(3, rowNum, log.taskTitle, textStyle) +
          inlineStrCell(4, rowNum, log.taskSubtitle || '—', textStyle) +
          inlineStrCell(5, rowNum, log.stageName, textStyle) +
          numberCell(6, rowNum, log.taskProgressRatio, pctStyle, 4) +
          (includeObservations ? inlineStrCell(7, rowNum, log.note, textStyle) : '') +
          `</row>`
      );
      rowNum++;
    }
  }

  const autoFilterXml = logs.length > 0 ? `<autoFilter ref="A4:${lastColLetter}${rowNum - 1}"/>` : '';
  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    '<sheetViews><sheetView workbookViewId="0"><pane ySplit="4" topLeftCell="A5" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>' +
    `<cols>${colsXml}</cols>` +
    `<sheetData>${rowsXml.join('')}</sheetData>` +
    autoFilterXml +
    `<mergeCells count="2"><mergeCell ref="A1:${lastColLetter}1"/><mergeCell ref="A2:${lastColLetter}2"/></mergeCells>` +
    '</worksheet>'
  );
}

export function buildRepairProgressWorkbookUint8Array({
  project,
  tasks = [],
  includeFutureDates = false,
  includeNextSteps = true,
  includeGanttSheet = true,
  includeCalendarSheet = true,
  includePreRepair = true,
  includeObservations = true,
}) {
  const activeTasks = [...(tasks || [])]
    .filter((t) => !t?.deleted)
    .sort((a, b) => Number(a.sortOrder || 0) - Number(b.sortOrder || 0) || String(a.title || '').localeCompare(String(b.title || '')));

  const checklistRows = buildRepairChecklistMatrix(
    activeTasks,
    includeFutureDates,
    includeNextSteps,
    includePreRepair,
    includeObservations
  );
  const timelineRows = buildRepairTimelineRows(
    activeTasks,
    includeFutureDates,
    includeNextSteps,
    includePreRepair
  );
  const calendarLogs = buildRepairCalendarLogEntries(
    activeTasks,
    includeFutureDates,
    includePreRepair
  );

  const sheets = [
    {
      sheetName: 'Checklist',
      xml: buildChecklistMatrixSheetXml(
        project,
        activeTasks,
        checklistRows,
        includeFutureDates,
        includeNextSteps,
        includePreRepair,
        includeObservations
      ),
    },
  ];
  if (includeGanttSheet) {
    sheets.push({
      sheetName: 'Cronograma Gantt',
      xml: buildGanttSheetXml(project, timelineRows, includeFutureDates, includeNextSteps, includeObservations),
    });
  }
  if (includeCalendarSheet) {
    sheets.push({
      sheetName: 'Bitácora Diaria',
      xml: buildCalendarSheetXml(project, calendarLogs, includeFutureDates, includePreRepair, includeObservations),
    });
  }

  const contentTypesXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">' +
    '<Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/>' +
    '<Default Extension="xml" ContentType="application/xml"/>' +
    '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>' +
    '<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>' +
    '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>' +
    '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>' +
    sheets.map((_, i) => `<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>`).join('') +
    '</Types>';

  const rootRelsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' +
    '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>' +
    '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>' +
    '<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>' +
    '</Relationships>';

  const isoNow = new Date().toISOString().replace(/\.\d{3}Z$/, 'Z');
  const corePropsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">' +
    '<dc:creator>Avance WTG</dc:creator>' +
    '<cp:lastModifiedBy>Avance WTG</cp:lastModifiedBy>' +
    `<dcterms:created xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:created>` +
    `<dcterms:modified xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:modified>` +
    '</cp:coreProperties>';

  const appPropsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">' +
    '<Application>Microsoft Excel</Application>' +
    '<DocSecurity>0</DocSecurity>' +
    '<ScaleCrop>false</ScaleCrop>' +
    `<HeadingPairs><vt:vector size="2" baseType="variant"><vt:variant><vt:lpstr>Hojas de cálculo</vt:lpstr></vt:variant><vt:variant><vt:i4>${sheets.length}</vt:i4></vt:variant></vt:vector></HeadingPairs>` +
    `<TitlesOfParts><vt:vector size="${sheets.length}" baseType="lpstr">` +
    sheets.map((s) => `<vt:lpstr>${escapeXml(s.sheetName)}</vt:lpstr>`).join('') +
    '</vt:vector></TitlesOfParts>' +
    '<LinksUpToDate>false</LinksUpToDate>' +
    '<SharedDoc>false</SharedDoc>' +
    '<HyperlinksChanged>false</HyperlinksChanged>' +
    '<AppVersion>16.0300</AppVersion>' +
    '</Properties>';

  const workbookXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">' +
    '<bookViews><workbookView xWindow="0" yWindow="0" windowWidth="28800" windowHeight="17400"/></bookViews>' +
    '<sheets>' +
    sheets.map((s, i) => `<sheet name="${escapeXml(s.sheetName)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>`).join('') +
    '</sheets>' +
    '<calcPr calcId="191029" fullCalcOnLoad="1"/>' +
    '</workbook>';

  const workbookRelsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' +
    sheets.map((_, i) => `<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${i + 1}.xml"/>`).join('') +
    `<Relationship Id="rId${sheets.length + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>` +
    '</Relationships>';

  const entries = [
    { name: '[Content_Types].xml', content: contentTypesXml },
    { name: '_rels/.rels', content: rootRelsXml },
    { name: 'docProps/core.xml', content: corePropsXml },
    { name: 'docProps/app.xml', content: appPropsXml },
    { name: 'xl/workbook.xml', content: workbookXml },
    { name: 'xl/_rels/workbook.xml.rels', content: workbookRelsXml },
    { name: 'xl/styles.xml', content: buildStylesXml() },
    ...sheets.map((s, i) => ({ name: `xl/worksheets/sheet${i + 1}.xml`, content: s.xml })),
  ];

  return buildStoredZip(entries);
}

export async function downloadRepairProgressExcelWorkbook({
  project,
  tasks = [],
  includeFutureDates = false,
  includeNextSteps = true,
  includeGanttSheet = true,
  includeCalendarSheet = true,
  includePreRepair = true,
  includeObservations = true,
}) {
  const bytes = buildRepairProgressWorkbookUint8Array({
    project,
    tasks,
    includeFutureDates,
    includeNextSteps,
    includeGanttSheet,
    includeCalendarSheet,
    includePreRepair,
    includeObservations,
  });
  const slug = String(project?.name || 'Reparacion')
    .trim()
    .replace(/[^A-Za-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 36) || 'Reparacion';
  const now = new Date();
  const pad = (n) => String(n).padStart(2, '0');
  const fileName = `Avance_${slug}_${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}_${pad(now.getHours())}${pad(now.getMinutes())}.xlsx`;
  const mime = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';
  const blob = new Blob([bytes], { type: mime });

  try {
    if (typeof navigator !== 'undefined' && navigator.canShare) {
      const file = new File([blob], fileName, { type: mime });
      if (navigator.canShare({ files: [file] })) {
        await navigator.share({ files: [file], title: fileName });
        return fileName;
      }
    }
  } catch (err) {
    if (err?.name === 'AbortError') return fileName;
  }

  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 4000);
  return fileName;
}
