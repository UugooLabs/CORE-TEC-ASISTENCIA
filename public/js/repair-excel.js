import {
  computeProjectSummary,
  ddMmYyyySortKey,
  normalizeStageWorkDays,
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

function cellRef(col, row) {
  let n = col;
  let letters = '';
  while (n > 0) {
    const rem = (n - 1) % 26;
    letters = String.fromCharCode(65 + rem) + letters;
    n = Math.floor((n - 1) / 26);
  }
  return `${letters}${row}`;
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

export function buildRepairTimelineRows(tasks, includeFutureDates = false) {
  const activeTasks = [...(tasks || [])]
    .filter((t) => !t?.deleted)
    .sort((a, b) => Number(a.sortOrder || 0) - Number(b.sortOrder || 0) || String(a.title || '').localeCompare(String(b.title || '')));

  const rows = [];
  for (const task of activeTasks) {
    const stages = Array.isArray(task.stages) ? task.stages : [];
    const total = Math.max(1, stages.length);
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
        : workDays.map((wd) => (wd.note ? `• ${wd.date}: ${wd.note}` : `• ${wd.date}`)).join('\n');

      let pctRatio = null;
      let progressDisplayLabel = '';
      if (stage.completed) {
        pctRatio = Math.max(0, Math.min(1, completedSoFar / total));
        progressDisplayLabel = `${(pctRatio * 100).toFixed(1)}%`;
      } else if (hasPlannedFuture) {
        pctRatio = Math.max(0, Math.min(1, projectedSoFar / total));
        progressDisplayLabel = `${(pctRatio * 100).toFixed(1)}% (est.)`;
      } else {
        const stepPct = 100 / total;
        progressDisplayLabel = `Pendiente (+${stepPct.toFixed(1)}%)`;
      }

      const obsParts = [];
      workDays.forEach((wd) => {
        if (wd.note) obsParts.push(`${wd.date}: ${wd.note}`);
      });
      if (idx === stages.length - 1 && task.observation) {
        obsParts.push(`Obs. pala: ${task.observation}`);
      }
      const observationsSummary = obsParts.join('\n') || '—';

      const remainingAfter = stages.slice(idx + 1).filter((s) => !s.completed);
      const nextStepsSummary = remainingAfter.length === 0
        ? (stage.completed ? 'Última etapa de esta unidad' : 'Etapa final pendiente')
        : remainingAfter
            .slice(0, 4)
            .map((nextSt) => (includeFutureDates && nextSt.plannedDate ? `${nextSt.name} (${nextSt.plannedDate})` : nextSt.name))
            .join(' → ') + (remainingAfter.length > 4 ? ` (+${remainingAfter.length - 4} más)` : '');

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

export function buildRepairCalendarLogEntries(tasks, includeFutureDates = false) {
  const activeTasks = [...(tasks || [])]
    .filter((t) => !t?.deleted)
    .sort((a, b) => Number(a.sortOrder || 0) - Number(b.sortOrder || 0) || String(a.title || '').localeCompare(String(b.title || '')));

  const logs = [];
  for (const task of activeTasks) {
    const stages = Array.isArray(task.stages) ? task.stages : [];
    const done = stages.filter((s) => s.completed).length;
    const ratio = stages.length > 0 ? Math.max(0, Math.min(1, done / stages.length)) : Math.max(0, Math.min(1, Number(task.progressPercent || 0) / 100));

    for (const stage of stages) {
      const workDays = normalizeStageWorkDays(stage.workDays);
      const loggedDates = new Set(workDays.map((w) => w.date));
      for (const wd of workDays) {
        const isCompSameDay = !!stage.completed && stage.completedDate === wd.date;
        logs.push({
          date: wd.date,
          dateSortKey: ddMmYyyySortKey(wd.date),
          entryKind: isCompSameDay ? 'Día trabajado · Cumplido' : 'Día trabajado',
          taskTitle: task.title || '',
          taskSubtitle: task.subtitle || '',
          stageName: stage.name || '',
          taskProgressRatio: ratio,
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
          taskProgressRatio: ratio,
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
          taskProgressRatio: ratio,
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
    '<fonts count="8">' +
    '<font><sz val="10"/><color rgb="FF1A1C19"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="14"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>' +
    '<font><i/><sz val="10"/><color rgb="FF1B4332"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF1B4332"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF084298"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF795500"/><name val="Calibri"/></font>' +
    '<font><sz val="10"/><color rgb="FF495057"/><name val="Calibri"/></font>' +
    '</fonts>' +
    '<fills count="9">' +
    '<fill><patternFill patternType="none"/></fill>' +
    '<fill><patternFill patternType="gray125"/></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FF1B4332"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FF2D6A4F"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFD8F3DC"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFEBF7EE"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFCFE2FF"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFFFF1C7"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFF5F7F6"/><bgColor indexed="64"/></patternFill></fill>' +
    '</fills>' +
    '<borders count="2">' +
    '<border><left/><right/><top/><bottom/><diagonal/></border>' +
    '<border><left style="thin"><color rgb="FFCBD5CE"/></left><right style="thin"><color rgb="FFCBD5CE"/></right><top style="thin"><color rgb="FFCBD5CE"/></top><bottom style="thin"><color rgb="FFCBD5CE"/></bottom><diagonal/></border>' +
    '</borders>' +
    '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>' +
    '<cellXfs count="24">' +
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
    '</cellXfs>' +
    '<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>' +
    '<dxfs count="0"/>' +
    '<tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>' +
    '</styleSheet>'
  );
}

function buildExecutiveSummaryXml(project, tasks, calendarLogs, includeFutureDates) {
  const summary = computeProjectSummary(tasks, project?.projectType || 'REPARACION');
  const now = new Date();
  const pad = (n) => String(n).padStart(2, '0');
  const stamp = `${pad(now.getDate())}/${pad(now.getMonth() + 1)}/${now.getFullYear()} ${pad(now.getHours())}:${pad(now.getMinutes())}`;
  const workedDaysCount = calendarLogs.filter((l) => !l.entryKind.startsWith('Planificado')).length;
  const plannedCount = calendarLogs.filter((l) => l.entryKind.startsWith('Planificado')).length;
  const pendingStepsCount = Math.max(0, summary.totalSteps - summary.completedSteps);

  const widths = [22, 22, 15, 14, 14, 18, 18, 34, 38];
  const colsXml = widths.map((w, i) => `<col min="${i + 1}" max="${i + 1}" width="${w}" customWidth="1"/>`).join('');
  const rowsXml = [];

  rowsXml.push(`<row r="1" ht="30" customHeight="1">${inlineStrCell(1, 1, `REPORTE EJECUTIVO DE AVANCE — ${project?.name || 'Reparación'}`, STYLE_TITLE_BANNER)}${[2, 3, 4, 5, 6, 7, 8, 9].map((c) => inlineStrCell(c, 1, '', STYLE_TITLE_BANNER)).join('')}</row>`);
  const subtitleText = [
    project?.siteName ? `Parque: ${project.siteName}` : '',
    project?.code ? `Código: ${project.code}` : '',
    `Generado: ${stamp}`,
    `Fechas futuras: ${includeFutureDates ? 'Incluidas (tentativas)' : 'Omitidas (solo avance real)'}`,
  ].filter(Boolean).join('   |   ');
  rowsXml.push(`<row r="2" ht="22" customHeight="1">${inlineStrCell(1, 2, subtitleText, STYLE_SUBTITLE_BANNER)}${[2, 3, 4, 5, 6, 7, 8, 9].map((c) => inlineStrCell(c, 2, '', STYLE_SUBTITLE_BANNER)).join('')}</row>`);
  rowsXml.push('<row r="3" ht="10" customHeight="1"/>');

  const kpiLabels = [
    'AVANCE GLOBAL',
    'TOTAL PALAS / UNIDADES',
    'COMPLETADAS (100%)',
    'EN PROGRESO',
    'PENDIENTES',
    'ETAPAS CUMPLIDAS',
    'ETAPAS PENDIENTES',
    'DÍAS EN CALENDARIO',
    includeFutureDates ? 'HITOS FUTUROS (TENT.)' : 'PROYECCIÓN FUTURA',
  ];
  rowsXml.push(`<row r="4" ht="20" customHeight="1">${kpiLabels.map((l, i) => inlineStrCell(i + 1, 4, l, STYLE_KPI_LABEL)).join('')}</row>`);

  const pendingTasks = Math.max(0, summary.totalTasks - summary.completedTasks - summary.partialTasks);
  rowsXml.push(
    `<row r="5" ht="26" customHeight="1">` +
      numberCell(1, 5, Math.max(0, Math.min(1, summary.progressPercent / 100)), STYLE_KPI_PERCENT, 4) +
      integerCell(2, 5, summary.totalTasks, STYLE_KPI_VALUE) +
      integerCell(3, 5, summary.completedTasks, STYLE_KPI_VALUE) +
      integerCell(4, 5, summary.partialTasks, STYLE_KPI_VALUE) +
      integerCell(5, 5, pendingTasks, STYLE_KPI_VALUE) +
      integerCell(6, 5, summary.completedSteps, STYLE_KPI_VALUE) +
      integerCell(7, 5, pendingStepsCount, STYLE_KPI_VALUE) +
      integerCell(8, 5, workedDaysCount, STYLE_KPI_VALUE) +
      (includeFutureDates ? integerCell(9, 5, plannedCount, STYLE_KPI_VALUE) : inlineStrCell(9, 5, 'No incluida', STYLE_KPI_VALUE)) +
      `</row>`
  );

  rowsXml.push('<row r="6" ht="10" customHeight="1"/>');
  rowsXml.push(`<row r="7" ht="22" customHeight="1">${inlineStrCell(1, 7, 'RESUMEN POR PALA / UNIDAD DE REPARACIÓN', STYLE_KPI_LABEL)}${[2, 3, 4, 5, 6, 7, 8, 9].map((c) => inlineStrCell(c, 7, '', STYLE_KPI_LABEL)).join('')}</row>`);

  const headers = [
    'Pala / Unidad',
    'Turbina / Referencia',
    'Etapas Cumplidas',
    'Total Etapas',
    '% Avance',
    'Estado Actual',
    'Última Fecha Registrada',
    'Próximo Paso a Completar',
    'Observación General / Notas',
  ];
  rowsXml.push(`<row r="8" ht="28" customHeight="1">${headers.map((h, i) => inlineStrCell(i + 1, 8, h, STYLE_HEADER)).join('')}</row>`);

  const firstDataRow = 9;
  let rowNum = firstDataRow;
  for (const task of tasks) {
    const stages = Array.isArray(task.stages) ? task.stages : [];
    const doneCount = stages.filter((s) => s.completed).length;
    const totalCount = stages.length;
    const pctRatio = totalCount > 0 ? doneCount / totalCount : 0;

    const allDates = [];
    for (const st of stages) {
      if (st.completed && st.completedDate) allDates.push(st.completedDate);
      for (const wd of normalizeStageWorkDays(st.workDays)) allDates.push(wd.date);
    }
    const latestDate = allDates.sort((a, b) => ddMmYyyySortKey(b).localeCompare(ddMmYyyySortKey(a)))[0] || '—';
    const nextStage = stages.find((s) => !s.completed) || null;
    const nextStepText = totalCount === 0
      ? 'Sin etapas definidas'
      : !nextStage
      ? 'Todas las etapas completadas'
      : includeFutureDates && nextStage.plannedDate
      ? `${nextStage.name} (Tent: ${nextStage.plannedDate})`
      : nextStage.name;

    const statusText = totalCount > 0 && doneCount === totalCount
      ? 'Completada'
      : doneCount > 0 || stages.some((s) => Array.isArray(s.workDays) && s.workDays.length > 0)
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

    const noteLines = [];
    if (task.observation) noteLines.push(task.observation);
    for (const st of stages) {
      for (const wd of normalizeStageWorkDays(st.workDays)) {
        if (wd.note && noteLines.length < 4) noteLines.push(`${st.name} (${wd.date}): ${wd.note}`);
      }
    }
    const combinedObs = noteLines.join('\n') || '—';
    const lineCount = Math.max(1, combinedObs.split('\n').length, Math.ceil(nextStepText.length / 30));
    const rowHeight = Math.max(22, Math.min(96, lineCount * 16 + 8));

    rowsXml.push(
      `<row r="${rowNum}" ht="${rowHeight}" customHeight="1">` +
        inlineStrCell(1, rowNum, task.title || '', textStyle) +
        inlineStrCell(2, rowNum, task.subtitle || '—', textStyle) +
        integerCell(3, rowNum, doneCount, centerStyle) +
        integerCell(4, rowNum, totalCount, centerStyle) +
        formulaNumCell(5, rowNum, `IF(D${rowNum}>0,C${rowNum}/D${rowNum},0)`, pctRatio, pctStyle, 4) +
        inlineStrCell(6, rowNum, statusText, centerStyle) +
        inlineStrCell(7, rowNum, latestDate, centerStyle) +
        inlineStrCell(8, rowNum, nextStepText, textStyle) +
        inlineStrCell(9, rowNum, combinedObs, textStyle) +
        `</row>`
    );
    rowNum++;
  }

  if (tasks.length > 0) {
    const lastDataRow = rowNum - 1;
    const totalRatio = summary.totalSteps > 0 ? summary.completedSteps / summary.totalSteps : 0;
    rowsXml.push(
      `<row r="${rowNum}" ht="26" customHeight="1">` +
        inlineStrCell(1, rowNum, 'TOTAL GENERAL', STYLE_TOTAL_LABEL) +
        inlineStrCell(2, rowNum, `${tasks.length} unidades`, STYLE_TOTAL_LABEL) +
        formulaIntCell(3, rowNum, `SUM(C${firstDataRow}:C${lastDataRow})`, summary.completedSteps, STYLE_TOTAL_INT) +
        formulaIntCell(4, rowNum, `SUM(D${firstDataRow}:D${lastDataRow})`, summary.totalSteps, STYLE_TOTAL_INT) +
        formulaNumCell(5, rowNum, `IF(D${rowNum}>0,C${rowNum}/D${rowNum},0)`, totalRatio, STYLE_TOTAL_PERCENT, 4) +
        inlineStrCell(6, rowNum, totalRatio >= 0.999 ? 'Finalizado' : 'Activo', STYLE_TOTAL_LABEL) +
        inlineStrCell(7, rowNum, '', STYLE_TOTAL_LABEL) +
        inlineStrCell(8, rowNum, `${pendingStepsCount} etapas restantes`, STYLE_TOTAL_LABEL) +
        inlineStrCell(9, rowNum, '', STYLE_TOTAL_LABEL) +
        `</row>`
    );
  }

  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    '<sheetViews><sheetView workbookViewId="0"><pane ySplit="8" topLeftCell="A9" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>' +
    `<cols>${colsXml}</cols>` +
    `<sheetData>${rowsXml.join('')}</sheetData>` +
    '<mergeCells count="3"><mergeCell ref="A1:I1"/><mergeCell ref="A2:I2"/><mergeCell ref="A7:I7"/></mergeCells>' +
    '</worksheet>'
  );
}

function buildTimelineSheetXml(project, entries, includeFutureDates) {
  const widths = [20, 9, 32, 22, 20, 28, 22, 42, 38];
  const colsXml = widths.map((w, i) => `<col min="${i + 1}" max="${i + 1}" width="${w}" customWidth="1"/>`).join('');
  const rowsXml = [];

  rowsXml.push(`<row r="1" ht="30" customHeight="1">${inlineStrCell(1, 1, `CRONOGRAMA DE PROCEDIMIENTOS Y AVANCE ACUMULADO — ${project?.name || 'Reparación'}`, STYLE_TITLE_BANNER)}${[2, 3, 4, 5, 6, 7, 8, 9].map((c) => inlineStrCell(c, 1, '', STYLE_TITLE_BANNER)).join('')}</row>`);
  const subtitle = includeFutureDates
    ? 'Detalle paso a paso · Incluye fechas tentativas para procedimientos futuros (sujeto a confirmación)'
    : 'Detalle paso a paso · Solo avance real y días trabajados registrados';
  rowsXml.push(`<row r="2" ht="22" customHeight="1">${inlineStrCell(1, 2, subtitle, STYLE_SUBTITLE_BANNER)}${[2, 3, 4, 5, 6, 7, 8, 9].map((c) => inlineStrCell(c, 2, '', STYLE_SUBTITLE_BANNER)).join('')}</row>`);
  rowsXml.push('<row r="3" ht="8" customHeight="1"/>');

  const headers = [
    'Pala / Unidad',
    '# Paso',
    'Procedimiento / Etapa',
    'Estado',
    includeFutureDates ? 'Fecha Cumplida / Tentativa' : 'Fecha Cumplida',
    'Días Calendario Trabajados',
    '% Avance Hasta Este Punto',
    'Observaciones (Días / Pala)',
    'Siguientes Pasos a Completar',
  ];
  rowsXml.push(`<row r="4" ht="28" customHeight="1">${headers.map((h, i) => inlineStrCell(i + 1, 4, h, STYLE_HEADER)).join('')}</row>`);

  let rowNum = 5;
  if (entries.length === 0) {
    rowsXml.push(`<row r="${rowNum}" ht="24" customHeight="1">${inlineStrCell(1, rowNum, 'Sin procedimientos registrados todavía.', STYLE_BODY_WRAP)}${[2, 3, 4, 5, 6, 7, 8, 9].map((c) => inlineStrCell(c, rowNum, '', STYLE_BODY_WRAP)).join('')}</row>`);
  } else {
    for (const entry of entries) {
      const [textStyle, centerStyle, pctStyle] = styleTripleFor(entry.styleCode);
      const lineCount = Math.max(
        1,
        entry.workedDaysSummary.split('\n').length,
        entry.observationsSummary.split('\n').length,
        Math.ceil(entry.nextStepsSummary.length / 34)
      );
      const rowHeight = Math.max(22, Math.min(120, lineCount * 15 + 8));

      const pctCell = entry.cumulativePercentOrNull != null && !entry.progressDisplayLabel.includes('(est.)')
        ? numberCell(7, rowNum, entry.cumulativePercentOrNull, pctStyle, 4)
        : inlineStrCell(7, rowNum, entry.progressDisplayLabel, centerStyle);

      rowsXml.push(
        `<row r="${rowNum}" ht="${rowHeight}" customHeight="1">` +
          inlineStrCell(1, rowNum, entry.task.title || '', textStyle) +
          integerCell(2, rowNum, entry.stageIndex + 1, centerStyle) +
          inlineStrCell(3, rowNum, entry.stage.name || '', textStyle) +
          inlineStrCell(4, rowNum, entry.statusLabel, centerStyle) +
          inlineStrCell(5, rowNum, entry.dateDisplay, centerStyle) +
          inlineStrCell(6, rowNum, entry.workedDaysSummary, textStyle) +
          pctCell +
          inlineStrCell(8, rowNum, entry.observationsSummary, textStyle) +
          inlineStrCell(9, rowNum, entry.nextStepsSummary, textStyle) +
          `</row>`
      );
      rowNum++;
    }
  }

  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    '<sheetViews><sheetView workbookViewId="0"><pane ySplit="4" topLeftCell="A5" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>' +
    `<cols>${colsXml}</cols>` +
    `<sheetData>${rowsXml.join('')}</sheetData>` +
    '<mergeCells count="2"><mergeCell ref="A1:I1"/><mergeCell ref="A2:I2"/></mergeCells>' +
    '</worksheet>'
  );
}

function buildCalendarSheetXml(project, logs, includeFutureDates) {
  const widths = [16, 24, 20, 20, 32, 16, 48];
  const colsXml = widths.map((w, i) => `<col min="${i + 1}" max="${i + 1}" width="${w}" customWidth="1"/>`).join('');
  const rowsXml = [];

  rowsXml.push(`<row r="1" ht="30" customHeight="1">${inlineStrCell(1, 1, `BITÁCORA DE CALENDARIO Y OBSERVACIONES DIARIAS — ${project?.name || 'Reparación'}`, STYLE_TITLE_BANNER)}${[2, 3, 4, 5, 6, 7].map((c) => inlineStrCell(c, 1, '', STYLE_TITLE_BANNER)).join('')}</row>`);
  const sub = includeFutureDates
    ? 'Registro cronológico por día de intervención (incluye fechas futuras tentativas activadas)'
    : 'Registro cronológico por día trabajado y fechas de cumplimiento';
  rowsXml.push(`<row r="2" ht="22" customHeight="1">${inlineStrCell(1, 2, sub, STYLE_SUBTITLE_BANNER)}${[2, 3, 4, 5, 6, 7].map((c) => inlineStrCell(c, 2, '', STYLE_SUBTITLE_BANNER)).join('')}</row>`);
  rowsXml.push('<row r="3" ht="8" customHeight="1"/>');

  const headers = [
    'Fecha',
    'Tipo de Registro',
    'Pala / Unidad',
    'Turbina / Ref.',
    'Procedimiento',
    '% Unidad Actual',
    'Observación del Día',
  ];
  rowsXml.push(`<row r="4" ht="28" customHeight="1">${headers.map((h, i) => inlineStrCell(i + 1, 4, h, STYLE_HEADER)).join('')}</row>`);

  let rowNum = 5;
  if (logs.length === 0) {
    rowsXml.push(`<row r="${rowNum}" ht="24" customHeight="1">${inlineStrCell(1, rowNum, 'Sin días registrados en calendario todavía. Usa el icono de calendario en cada procedimiento.', STYLE_BODY_WRAP)}${[2, 3, 4, 5, 6, 7].map((c) => inlineStrCell(c, rowNum, '', STYLE_BODY_WRAP)).join('')}</row>`);
  } else {
    for (const log of logs) {
      const [textStyle, centerStyle, pctStyle] = styleTripleFor(log.styleCode);
      const lineCount = Math.max(1, Math.ceil((log.note || '').length / 42));
      const rowHeight = Math.max(22, Math.min(96, lineCount * 15 + 8));

      rowsXml.push(
        `<row r="${rowNum}" ht="${rowHeight}" customHeight="1">` +
          inlineStrCell(1, rowNum, log.date, centerStyle) +
          inlineStrCell(2, rowNum, log.entryKind, centerStyle) +
          inlineStrCell(3, rowNum, log.taskTitle, textStyle) +
          inlineStrCell(4, rowNum, log.taskSubtitle || '—', textStyle) +
          inlineStrCell(5, rowNum, log.stageName, textStyle) +
          numberCell(6, rowNum, log.taskProgressRatio, pctStyle, 4) +
          inlineStrCell(7, rowNum, log.note, textStyle) +
          `</row>`
      );
      rowNum++;
    }
  }

  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    '<sheetViews><sheetView workbookViewId="0"><pane ySplit="4" topLeftCell="A5" activePane="bottomLeft" state="frozen"/></sheetView></sheetViews>' +
    `<cols>${colsXml}</cols>` +
    `<sheetData>${rowsXml.join('')}</sheetData>` +
    '<mergeCells count="2"><mergeCell ref="A1:G1"/><mergeCell ref="A2:G2"/></mergeCells>' +
    '</worksheet>'
  );
}

export function buildRepairProgressWorkbookUint8Array({
  project,
  tasks = [],
  includeFutureDates = false,
}) {
  const activeTasks = [...(tasks || [])]
    .filter((t) => !t?.deleted)
    .sort((a, b) => Number(a.sortOrder || 0) - Number(b.sortOrder || 0) || String(a.title || '').localeCompare(String(b.title || '')));

  const timelineRows = buildRepairTimelineRows(activeTasks, includeFutureDates);
  const calendarLogs = buildRepairCalendarLogEntries(activeTasks, includeFutureDates);

  const sheets = [
    {
      sheetName: 'Resumen Ejecutivo',
      xml: buildExecutiveSummaryXml(project, activeTasks, calendarLogs, includeFutureDates),
    },
    {
      sheetName: 'Avance y Cronograma',
      xml: buildTimelineSheetXml(project, timelineRows, includeFutureDates),
    },
    {
      sheetName: 'Calendario y Notas',
      xml: buildCalendarSheetXml(project, calendarLogs, includeFutureDates),
    },
  ];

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
}) {
  const bytes = buildRepairProgressWorkbookUint8Array({ project, tasks, includeFutureDates });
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
