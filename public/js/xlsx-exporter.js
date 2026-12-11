import {
  APPROVAL_TYPES,
  MODALITIES,
  WORK_TYPES,
  buildMonthRecordsWithAutoCasa,
  clampModalityForWorkType,
  computeRecordOvertimeMap,
  computeUserMonthlyProfileStats,
  currentTodayDateKey,
  defaultOvertimePolicy,
  formatExcelDateDash,
  formatExcelTimeNoLeadingZero,
  formatLunchWindow,
  formatRecordLocationSummary,
  normalizeEmail,
  normalizeUserCode,
  recordBelongsToUser,
  recordDurationMinutes,
  resolveCanonicalPersonKey,
  resolveDominantDisplacedProject,
  resolveProfileDisplayName,
  resolveRoleLabel,
  resolveWorkerProfileForIdentity,
  resolvedCodeForRecord,
  resolvedPlaceForRecord,
} from './models.js';

const SPANISH_MONTHS = [
  'Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio',
  'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre',
];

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

function numberCell(col, row, value, style = 3) {
  const n = Number(value);
  return `<c r="${cellRef(col, row)}" s="${style}"><v>${(Number.isFinite(n) ? n : 0).toFixed(2)}</v></c>`;
}

function formulaIntCell(col, row, formula, cached, style = 5) {
  const n = Number(cached);
  return `<c r="${cellRef(col, row)}" s="${style}"><f>${escapeXml(formula)}</f><v>${Number.isFinite(n) ? Math.round(n) : 0}</v></c>`;
}

function formulaNumCell(col, row, formula, cached, style = 4) {
  const n = Number(cached);
  return `<c r="${cellRef(col, row)}" s="${style}"><f>${escapeXml(formula)}</f><v>${(Number.isFinite(n) ? n : 0).toFixed(2)}</v></c>`;
}

function formatAuditTimestamp(millis) {
  if (!millis || millis <= 0) return '—';
  const d = new Date(millis);
  if (Number.isNaN(d.getTime())) return '—';
  const pad = (n) => String(n).padStart(2, '0');
  return `${pad(d.getDate())}-${pad(d.getMonth() + 1)}-${d.getFullYear()} ${pad(d.getHours())}:${pad(d.getMinutes())}`;
}

function formatSpanishMonthTitle(monthKey) {
  const [y, m] = String(monthKey || '').split('-').map(Number);
  if (!y || !m || m < 1 || m > 12) return monthKey;
  return `${SPANISH_MONTHS[m - 1]} ${y}`;
}

function uniqueSheetName(raw, usedLower) {
  const cleaned = String(raw || 'Hoja')
    .replace(/[:\\/?*[\]]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim()
    .replace(/^'+|'+$/g, '')
    .slice(0, 31)
    .replace(/'+$/g, '') || 'Hoja';
  let candidate = cleaned.toLowerCase() === 'history' ? 'Historial' : cleaned;
  let counter = 2;
  while (usedLower.has(candidate.toLowerCase())) {
    const suffix = ` (${counter++})`;
    candidate = (cleaned.slice(0, 31 - suffix.length).replace(/'+$/g, '') + suffix) || `Hoja${counter}`;
  }
  usedLower.add(candidate.toLowerCase());
  return candidate;
}

function resolvedMillisOf(rec) {
  if (rec?.markedAtMillis > 0) return rec.markedAtMillis;
  if (rec?.updatedAt?.toMillis) return rec.updatedAt.toMillis();
  if (rec?.createdAt?.toMillis) return rec.createdAt.toMillis();
  return 0;
}

function normalizePersonName(raw) {
  return String(raw || '').trim().toLowerCase().replace(/\s+/g, ' ');
}

function bestMemberCode(recOrKey, workerProfiles) {
  if (typeof recOrKey === 'object' && recOrKey !== null) {
    const matched = resolveWorkerProfileForIdentity(
      workerProfiles,
      recOrKey.userEmail,
      recOrKey.userCode,
      recOrKey.userId,
    );
    return normalizeUserCode(matched?.userCode || recOrKey.userCode || '');
  }
  const clean = normalizeEmail(recOrKey);
  if (!clean) return '';
  const w = (workerProfiles || []).find((p) => normalizeEmail(p.email) === clean);
  return normalizeUserCode(w?.userCode || '');
}

function buildMonthlyWorksheetXml(title, records, overtimeMap, workerProfiles, projects, codeCatalog = null, seededMembers = []) {
  const projectsById = new Map((projects || []).map((p) => [p.id, p]));
  const parts = [];
  parts.push('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>');
  parts.push('<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">');
  parts.push('<cols>');
  [12, 26, 14, 16, 24, 13, 18, 13, 14, 17, 18, 16, 16, 15, 24, 20, 40].forEach((w, idx) => {
    parts.push(`<col min="${idx + 1}" max="${idx + 1}" width="${w}" customWidth="1"/>`);
  });
  parts.push('</cols><sheetData>');

  let rowIndex = 1;
  parts.push(`<row r="${rowIndex}">${inlineStrCell(1, rowIndex, title, 1)}</row>`);
  rowIndex += 2; // blank row 2

  const headers = [
    'Código', 'Proyecto', 'Fecha', 'Código Usuario', 'Técnico', 'Entrada', 'Hora de almuerzo',
    'Salida', 'Modalidad', 'Horas totales (h)', 'Horas normales (h)',
    'Extra 50% (h)', 'Extra 100% (h)', 'Standby (h)', 'Registrado por',
    'Fecha y hora de registro', 'Ubicación GPS (Lat, Lon)',
  ];
  parts.push(`<row r="${rowIndex}">${headers.map((h, i) => inlineStrCell(i + 1, rowIndex, h, 2)).join('')}</row>`);
  rowIndex++;

  const rollups = new Map();
  if (records.length === 0) {
    parts.push(`<row r="${rowIndex}">${inlineStrCell(1, rowIndex, 'No hay marcas de asistencia registradas', 0)}</row>`);
    rowIndex++;
  } else {
    for (const rec of records) {
      const r = rowIndex++;
      const wt = rec.workType || 'PROYECTO';
      const mod = clampModalityForWorkType(wt, rec.modality);
      const isCasa = wt === 'CASA';
      const isAutoDisplaced =
        !isCasa &&
        wt === 'PROYECTO' &&
        !String(rec.entryTime || '').trim() &&
        !String(rec.exitTime || '').trim() &&
        rec.markedByEmail === 'sistema';
      const isStandby = !isCasa && !isAutoDisplaced && wt === 'PROYECTO' && mod === 'STANDBY';
      const hasWorkedTime = !isCasa && !isAutoDisplaced;
      const memberKey = resolveCanonicalPersonKey(rec.userId, rec.userEmail, rec.userCode, workerProfiles) ||
        resolveProfileDisplayName(rec.userEmail, rec.userName, workerProfiles, projects);
      const memberName = resolveProfileDisplayName(normalizeEmail(rec.userEmail) || rec.userId, rec.userName, workerProfiles, projects) || 'Integrante';
      const memberCode = bestMemberCode(rec, workerProfiles);
      const mins = hasWorkedTime ? recordDurationMinutes(rec) : 0;
      const bd = !hasWorkedTime
        ? { normalMinutes: 0, overtime50Minutes: 0, overtime100Minutes: 0, standbyMinutes: 0 }
        : overtimeMap[`${rec.projectId}_${rec.id}`] ||
          (isStandby
            ? { normalMinutes: 0, overtime50Minutes: 0, overtime100Minutes: 0, standbyMinutes: mins }
            : { normalMinutes: mins, overtime50Minutes: 0, overtime100Minutes: 0, standbyMinutes: 0 });

      if (!rollups.has(memberKey)) {
        rollups.set(memberKey, {
          displayName: memberName,
          projectDates: new Set(),
          bodegaDates: new Set(),
          oficinaDates: new Set(),
          workedDates: new Set(),
          casaDates: new Set(),
          totalMinutes: 0,
          normalMinutes: 0,
          overtime50Minutes: 0,
          overtime100Minutes: 0,
          standbyMinutes: 0,
        });
      }
      const ro = rollups.get(memberKey);
      if (rec.dateKey) {
        if (isCasa) ro.casaDates.add(rec.dateKey);
        else if (isAutoDisplaced) ro.projectDates.add(rec.dateKey);
        else {
          ro.workedDates.add(rec.dateKey);
          if (wt === 'PROYECTO') ro.projectDates.add(rec.dateKey);
          if (wt === 'BODEGA') ro.bodegaDates.add(rec.dateKey);
          if (wt === 'OFICINA') ro.oficinaDates.add(rec.dateKey);
        }
      }
      if (hasWorkedTime) {
        ro.totalMinutes += mins;
        ro.normalMinutes += bd.normalMinutes;
        ro.overtime50Minutes += bd.overtime50Minutes;
        ro.overtime100Minutes += bd.overtime100Minutes;
        ro.standbyMinutes += bd.standbyMinutes;
      }

      const codeLabel = resolvedCodeForRecord(rec, projectsById, codeCatalog) || '—';
      const placeLabel = resolvedPlaceForRecord(rec, projectsById, codeCatalog);
      const dateLabel = formatExcelDateDash(rec.displayDate, rec.dateKey);
      const entryLabel = isCasa || isAutoDisplaced ? '0:00' : formatExcelTimeNoLeadingZero(rec.entryTime);
      const lunchLabel = hasWorkedTime && rec.lunchTime ? formatLunchWindow(rec.lunchTime) : '';
      const exitLabel = isCasa || isAutoDisplaced ? '0:00' : formatExcelTimeNoLeadingZero(rec.exitTime);
      const modalityLabel = isStandby ? MODALITIES.STANDBY.label : MODALITIES.NORMAL.label;
      const regBy =
        (isCasa || isAutoDisplaced) && rec.markedByEmail === 'sistema'
          ? 'Automático (sin ingreso)'
          : rec.markedByEmail || rec.markedByName
          ? resolveProfileDisplayName(rec.markedByEmail, rec.markedByName, workerProfiles, projects)
          : '—';
      const regAt = formatAuditTimestamp(resolvedMillisOf(rec));
      const locLabel = formatRecordLocationSummary(rec) || '—';

      let ts = 0;
      let ns = 3;
      if (isCasa) { ts = 9; ns = 21; }
      else if (isAutoDisplaced) { ts = 0; ns = 3; }
      else if (isStandby) { ts = 19; ns = 20; }
      else if (wt === 'OFICINA') { ts = 29; ns = 30; }
      else if (wt === 'BODEGA') { ts = 11; ns = 12; }
      else if (wt === 'VIAJE') { ts = 13; ns = 14; }
      else if (wt === 'CURSO') { ts = 15; ns = 16; }
      else if (wt === 'CONGRESO') { ts = 17; ns = 18; }

      parts.push(
        `<row r="${r}">` +
          inlineStrCell(1, r, codeLabel, ts) +
          inlineStrCell(2, r, placeLabel, ts) +
          inlineStrCell(3, r, dateLabel, ts) +
          inlineStrCell(4, r, memberCode || '—', ts) +
          inlineStrCell(5, r, memberName, ts) +
          inlineStrCell(6, r, entryLabel, ts) +
          inlineStrCell(7, r, lunchLabel, ts) +
          inlineStrCell(8, r, exitLabel, ts) +
          inlineStrCell(9, r, modalityLabel, ts) +
          numberCell(10, r, hasWorkedTime ? mins / 60 : 0, ns) +
          numberCell(11, r, hasWorkedTime ? bd.normalMinutes / 60 : 0, ns) +
          numberCell(12, r, hasWorkedTime ? bd.overtime50Minutes / 60 : 0, ns) +
          numberCell(13, r, hasWorkedTime ? bd.overtime100Minutes / 60 : 0, ns) +
          numberCell(14, r, hasWorkedTime ? bd.standbyMinutes / 60 : 0, ns) +
          inlineStrCell(15, r, regBy, ts) +
          inlineStrCell(16, r, regAt, ts) +
          inlineStrCell(17, r, locLabel, ts) +
          '</row>'
      );
    }
  }

  for (const seeded of seededMembers || []) {
    if (!rollups.has(seeded.key)) {
      rollups.set(seeded.key, {
        displayName: seeded.displayName,
        projectDates: new Set(),
        bodegaDates: new Set(),
        oficinaDates: new Set(),
        workedDates: new Set(),
        casaDates: new Set(),
        totalMinutes: 0,
        normalMinutes: 0,
        overtime50Minutes: 0,
        overtime100Minutes: 0,
        standbyMinutes: 0,
      });
    }
  }

  rowIndex++; // blank row
  parts.push(`<row r="${rowIndex}">${inlineStrCell(1, rowIndex, 'Resumen de horas por integrante (en horas)', 1)}</row>`);
  rowIndex++;

  const sumHeaders = [
    'Integrante', 'Días Proyecto', 'Días Bodega', 'Días Oficina', 'Días Casa', 'Días trabajados',
    'Total (h)', 'Normales (h)', 'Extra 50% (h)', 'Extra 100% (h)', 'Standby (h)',
  ];
  parts.push(`<row r="${rowIndex}">${sumHeaders.map((h, i) => inlineStrCell(i + 1, rowIndex, h, 2)).join('')}</row>`);
  rowIndex++;

  const sortedRollups = [...rollups.values()].sort(
    (a, b) => b.totalMinutes - a.totalMinutes || a.displayName.localeCompare(b.displayName)
  );
  const sumStart = rowIndex;
  for (const p of sortedRollups) {
    const r = rowIndex++;
    parts.push(
      `<row r="${r}">` +
        inlineStrCell(1, r, p.displayName, 0) +
        integerCell(2, r, p.projectDates.size, 0) +
        integerCell(3, r, p.bodegaDates.size, 0) +
        integerCell(4, r, p.oficinaDates.size, 0) +
        integerCell(5, r, p.casaDates.size, 0) +
        integerCell(6, r, p.workedDates.size, 0) +
        numberCell(7, r, p.totalMinutes / 60, 3) +
        numberCell(8, r, p.normalMinutes / 60, 3) +
        numberCell(9, r, p.overtime50Minutes / 60, 3) +
        numberCell(10, r, p.overtime100Minutes / 60, 3) +
        numberCell(11, r, p.standbyMinutes / 60, 3) +
        '</row>'
    );
  }

  if (sortedRollups.length > 0) {
    const sumEnd = rowIndex - 1;
    const totRow = rowIndex;
    parts.push(
      `<row r="${totRow}">` +
        inlineStrCell(1, totRow, 'TOTAL EQUIPO', 5) +
        formulaIntCell(2, totRow, `SUM(B${sumStart}:B${sumEnd})`, sortedRollups.reduce((s, p) => s + p.projectDates.size, 0), 5) +
        formulaIntCell(3, totRow, `SUM(C${sumStart}:C${sumEnd})`, sortedRollups.reduce((s, p) => s + p.bodegaDates.size, 0), 5) +
        formulaIntCell(4, totRow, `SUM(D${sumStart}:D${sumEnd})`, sortedRollups.reduce((s, p) => s + p.oficinaDates.size, 0), 5) +
        formulaIntCell(5, totRow, `SUM(E${sumStart}:E${sumEnd})`, sortedRollups.reduce((s, p) => s + p.casaDates.size, 0), 5) +
        formulaIntCell(6, totRow, `SUM(F${sumStart}:F${sumEnd})`, sortedRollups.reduce((s, p) => s + p.workedDates.size, 0), 5) +
        formulaNumCell(7, totRow, `SUM(G${sumStart}:G${sumEnd})`, sortedRollups.reduce((s, p) => s + p.totalMinutes / 60, 0), 4) +
        formulaNumCell(8, totRow, `SUM(H${sumStart}:H${sumEnd})`, sortedRollups.reduce((s, p) => s + p.normalMinutes / 60, 0), 4) +
        formulaNumCell(9, totRow, `SUM(I${sumStart}:I${sumEnd})`, sortedRollups.reduce((s, p) => s + p.overtime50Minutes / 60, 0), 4) +
        formulaNumCell(10, totRow, `SUM(J${sumStart}:J${sumEnd})`, sortedRollups.reduce((s, p) => s + p.overtime100Minutes / 60, 0), 4) +
        formulaNumCell(11, totRow, `SUM(K${sumStart}:K${sumEnd})`, sortedRollups.reduce((s, p) => s + p.standbyMinutes / 60, 0), 4) +
        '</row>'
    );
  }

  parts.push('</sheetData></worksheet>');
  return parts.join('');
}

function buildUserProfileWorksheetXml(member, statsPerMonth) {
  const parts = [];
  parts.push('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>');
  parts.push('<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">');
  parts.push('<cols>');
  [18, 16, 16, 16, 16, 16, 16, 16].forEach((w, i) => {
    parts.push(`<col min="${i + 1}" max="${i + 1}" width="${w}" customWidth="1"/>`);
  });
  parts.push('</cols><sheetData>');

  let rowIndex = 1;
  const codeSuffix = member.userCode ? ` · Cód. ${member.userCode}` : '';
  parts.push(`<row r="${rowIndex}">${inlineStrCell(1, rowIndex, `Ficha de Usuario · ${member.displayName}${codeSuffix}`, 1)}</row>`);
  rowIndex++;
  parts.push(`<row r="${rowIndex}">${inlineStrCell(1, rowIndex, 'Correo', 5)}${inlineStrCell(2, rowIndex, member.email || '—', 0)}</row>`);
  rowIndex++;

  parts.push(
    `<row r="${rowIndex}">` +
      inlineStrCell(1, rowIndex, 'Leyenda calendario:', 5) +
      inlineStrCell(2, rowIndex, 'Proyecto', 6) +
      inlineStrCell(3, rowIndex, 'Oficina', 28) +
      inlineStrCell(4, rowIndex, 'Bodega', 7) +
      inlineStrCell(5, rowIndex, '100% Extra', 8) +
      inlineStrCell(6, rowIndex, 'Standby', 25) +
      inlineStrCell(7, rowIndex, 'Casa', 9) +
      inlineStrCell(8, rowIndex, 'Pendiente', 10) +
      '</row>'
  );
  rowIndex++;

  for (const stats of statsPerMonth) {
    rowIndex++;
    parts.push(`<row r="${rowIndex}">${inlineStrCell(1, rowIndex, formatSpanishMonthTitle(stats.monthKey), 1)}</row>`);
    rowIndex++;
    const kpiHeaders = ['Total mes (h)', 'Extra 50% (h)', 'Extra 100% (h)', 'Standby (h)', 'Días Proyecto', 'Días Bodega', 'Días Oficina', 'Días Casa'];
    parts.push(`<row r="${rowIndex}">${kpiHeaders.map((h, i) => inlineStrCell(i + 1, rowIndex, h, 2)).join('')}</row>`);
    rowIndex++;
    parts.push(
      `<row r="${rowIndex}">` +
        numberCell(1, rowIndex, stats.totalMinutes / 60, 4) +
        numberCell(2, rowIndex, stats.overtime50Minutes / 60, 4) +
        numberCell(3, rowIndex, stats.overtime100Minutes / 60, 4) +
        numberCell(4, rowIndex, stats.standbyMinutes / 60, 4) +
        integerCell(5, rowIndex, stats.projectDaysCount, 5) +
        integerCell(6, rowIndex, stats.bodegaDaysCount, 5) +
        integerCell(7, rowIndex, stats.oficinaDaysCount || 0, 5) +
        integerCell(8, rowIndex, stats.casaDaysCount, 5) +
        '</row>'
    );
    rowIndex++;

    const wHeaders = ['Semana', 'Total (h)', 'Normales (h)', 'Extra 50% (h)', 'Extra 100% (h)', 'Standby (h)', 'Días Trab/Casa'];
    parts.push(`<row r="${rowIndex}">${wHeaders.map((h, i) => inlineStrCell(i + 1, rowIndex, h, 2)).join('')}</row>`);
    rowIndex++;
    for (const w of stats.weeklyBreakdown) {
      parts.push(
        `<row r="${rowIndex}">` +
          inlineStrCell(1, rowIndex, w.weekLabel, 0) +
          numberCell(2, rowIndex, w.totalMinutes / 60, 3) +
          numberCell(3, rowIndex, w.normalMinutes / 60, 3) +
          numberCell(4, rowIndex, w.overtime50Minutes / 60, 3) +
          numberCell(5, rowIndex, w.overtime100Minutes / 60, 3) +
          numberCell(6, rowIndex, w.standbyMinutes / 60, 3) +
          inlineStrCell(7, rowIndex, `${w.projectDays + w.bodegaDays}T / ${w.casaDays}C`, 0) +
          '</row>'
      );
      rowIndex++;
    }

    const daysHeader = ['Lunes', 'Martes', 'Miércoles', 'Jueves', 'Viernes', 'Sábado', 'Domingo'];
    parts.push(`<row r="${rowIndex}">${daysHeader.map((h, i) => inlineStrCell(i + 1, rowIndex, h, 2)).join('')}</row>`);
    rowIndex++;

    const firstDow = stats.calendarDays[0]?.dayOfWeekMondayFirst || 1;
    const padded = [...Array(firstDow - 1).fill(null), ...stats.calendarDays];
    while (padded.length % 7 !== 0) padded.push(null);

    for (let i = 0; i < padded.length; i += 7) {
      const r = rowIndex++;
      const slice = padded.slice(i, i + 7);
      const cells = slice.map((dayEntry, colIdx) => {
        const col = colIdx + 1;
        if (!dayEntry) return inlineStrCell(col, r, '', 10);
        const styleMap = {
          PROJECT: 6, OFICINA: 28, BODEGA: 7, VIAJE: 22, CURSO: 23, CONGRESO: 24,
          CUSTOM: 28, STANDBY: 25, WORK_100: 8, CASA: 9, FUTURE: 10,
        };
        const dd = String(dayEntry.dayOfMonth).padStart(2, '0');
        let label = `${dd}\nPendiente`;
        if (dayEntry.category === 'CASA') label = `${dd}\nCasa\n0.00 h`;
        else if (dayEntry.category !== 'FUTURE') {
          const hStr = `${(dayEntry.totalMinutes / 60).toFixed(2)} h`;
          const tagMap = {
            WORK_100: '100% Extra', STANDBY: 'Standby', OFICINA: 'Oficina', BODEGA: 'Bodega',
            VIAJE: 'Viaje', CURSO: 'Curso', CONGRESO: 'Congreso',
          };
          const tag = tagMap[dayEntry.category] ||
            dayEntry.records.find((x) => x.workType === 'CUSTOM')?.projectName?.slice(0, 14) ||
            dayEntry.records.find((x) => (x.workType || 'PROYECTO') === 'PROYECTO')?.projectName?.slice(0, 14) ||
            'Proyecto';
          label = `${dd}\n${tag}\n${hStr}`;
        }
        return inlineStrCell(col, r, label, styleMap[dayEntry.category] ?? 10);
      });
      parts.push(`<row r="${r}" ht="44" customHeight="1">${cells.join('')}</row>`);
    }
  }

  parts.push('</sheetData></worksheet>');
  return parts.join('');
}

function buildSupervisorApprovalsWorksheetXml(approvalRequests, projects, workerProfiles) {
  const projectsById = new Map((projects || []).map((p) => [p.id, p]));
  const supervisorResolutions = (approvalRequests || [])
    .filter((req) => {
      if ((req.status || 'PENDING') === 'PENDING') return false;
      if (String(req.resolvedByRole || '').toUpperCase() === 'SUPERVISOR') return true;
      if (!req.resolvedByRole) {
        const resolver = normalizeEmail(req.resolvedByEmail);
        const proj = projectsById.get(req.projectId);
        return (
          !!resolver &&
          !!proj &&
          (proj.supervisorEmails || []).some((e) => normalizeEmail(e) === resolver) &&
          normalizeEmail(proj.ownerEmail) !== resolver &&
          !(proj.adminEmails || []).some((e) => normalizeEmail(e) === resolver)
        );
      }
      return false;
    })
    .sort((a, b) => (b.resolvedAtMillis || b.requestedAtMillis || 0) - (a.resolvedAtMillis || a.requestedAtMillis || 0));

  const parts = [];
  parts.push('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>');
  parts.push('<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">');
  parts.push('<cols>');
  [12, 24, 14, 18, 14, 22, 14, 22, 24, 13, 24, 19, 32].forEach((w, i) => {
    parts.push(`<col min="${i + 1}" max="${i + 1}" width="${w}" customWidth="1"/>`);
  });
  parts.push('</cols><sheetData>');

  let rowIndex = 1;
  parts.push(`<row r="${rowIndex}">${inlineStrCell(1, rowIndex, 'Registro de Aprobaciones del Supervisor', 1)}</row>`);
  rowIndex += 2;

  const headers = [
    'Código', 'Proyecto', 'Fecha asistencia', 'Tipo de solicitud', 'Estado',
    'Solicitado por', 'Rol solicitante', 'Técnico afectado', 'Horario solicitado',
    'Modalidad', 'Supervisor que resolvió', 'Fecha resolución', 'Observación / Motivo',
  ];
  parts.push(`<row r="${rowIndex}">${headers.map((h, i) => inlineStrCell(i + 1, rowIndex, h, 2)).join('')}</row>`);
  rowIndex++;

  if (supervisorResolutions.length === 0) {
    parts.push(`<row r="${rowIndex}">${inlineStrCell(1, rowIndex, 'No hay aprobaciones ni rechazos registrados por Supervisores', 0)}</row>`);
    rowIndex++;
  } else {
    for (const req of supervisorResolutions) {
      const r = rowIndex++;
      const proj = projectsById.get(req.projectId);
      const code = req.projectCode || proj?.code || '—';
      const projName = req.projectName || proj?.name || '—';
      const reqLabel = resolveProfileDisplayName(req.requesterEmail, req.requesterName, workerProfiles, projects) || req.requesterEmail || '—';
      const targetLabel = resolveProfileDisplayName(req.targetUserEmail, req.targetUserName, workerProfiles, projects) || req.targetUserEmail || '—';
      const supLabel = resolveProfileDisplayName(req.resolvedByEmail, req.resolvedByName, workerProfiles, projects) || req.resolvedByEmail || 'Supervisor';
      const wt = req.workType || 'PROYECTO';
      const sched =
        wt === 'CASA'
          ? '001 · En casa'
          : `Ing ${req.entryTime || '—'}${req.lunchTime ? ` · Alm ${formatLunchWindow(req.lunchTime)}` : ''}${req.exitTime ? ` · Sal ${req.exitTime}` : ''}${req.holiday ? ' · Feriado' : ''}`;
      const modLabel = wt === 'PROYECTO' && clampModalityForWorkType(wt, req.modality) === 'STANDBY'
        ? MODALITIES.STANDBY.label
        : MODALITIES.NORMAL.label;
      const statusLabel = req.status === 'APPROVED' ? 'Aprobada' : 'Rechazada';
      const statusStyle = req.status === 'APPROVED' ? 26 : 27;
      parts.push(
        `<row r="${r}">` +
          inlineStrCell(1, r, code, 0) +
          inlineStrCell(2, r, projName, 0) +
          inlineStrCell(3, r, formatExcelDateDash(req.displayDate, req.dateKey), 0) +
          inlineStrCell(4, r, APPROVAL_TYPES[req.requestType]?.label || req.requestType, 0) +
          inlineStrCell(5, r, statusLabel, statusStyle) +
          inlineStrCell(6, r, reqLabel, 0) +
          inlineStrCell(7, r, resolveRoleLabel(req.requesterRole), 0) +
          inlineStrCell(8, r, targetLabel, 0) +
          inlineStrCell(9, r, sched, 0) +
          inlineStrCell(10, r, modLabel, 0) +
          inlineStrCell(11, r, supLabel, 0) +
          inlineStrCell(12, r, formatAuditTimestamp(req.resolvedAtMillis), 0) +
          inlineStrCell(13, r, req.resolutionNote || req.note || '—', 0) +
          '</row>'
      );
    }
  }

  rowIndex++;
  const approvedCount = supervisorResolutions.filter((r) => r.status === 'APPROVED').length;
  const rejectedCount = supervisorResolutions.filter((r) => r.status === 'REJECTED').length;
  parts.push(
    `<row r="${rowIndex}">` +
      inlineStrCell(1, rowIndex, 'Aprobadas Supervisor', 5) +
      integerCell(2, rowIndex, approvedCount, 26) +
      inlineStrCell(3, rowIndex, 'Rechazadas Supervisor', 5) +
      integerCell(4, rowIndex, rejectedCount, 27) +
      inlineStrCell(5, rowIndex, 'Total gestionadas', 5) +
      integerCell(6, rowIndex, supervisorResolutions.length, 5) +
      '</row>'
  );

  parts.push('</sheetData></worksheet>');
  return parts.join('');
}

function buildStylesXml() {
  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    '<numFmts count="1"><numFmt numFmtId="164" formatCode="0.00&quot; h&quot;"/></numFmts>' +
    '<fonts count="13">' +
    '<font><sz val="11"/><color rgb="FF1A1C19"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="14"/><color rgb="FF1B4332"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FF1B4332"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FF084298"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FF7A4100"/><name val="Calibri"/></font>' +
    '<font><sz val="10"/><color rgb="FF495057"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FF0C5460"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FF4A148C"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FF7B1F43"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FF795500"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FF842029"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="11"/><color rgb="FF283593"/><name val="Calibri"/></font>' +
    '</fonts>' +
    '<fills count="14">' +
    '<fill><patternFill patternType="none"/></fill>' +
    '<fill><patternFill patternType="gray125"/></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FF2D6A4F"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFD8F3DC"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFCFE2FF"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFFFE5B4"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFEAE6F3"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFF5F7F6"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFD6F3FA"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFEADCF8"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFFADCE8"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFFFF1C7"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFF8D7DA"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFE0E5FA"/><bgColor indexed="64"/></patternFill></fill>' +
    '</fills>' +
    '<borders count="2">' +
    '<border><left/><right/><top/><bottom/><diagonal/></border>' +
    '<border><left style="thin"><color rgb="FFCBD5CE"/></left><right style="thin"><color rgb="FFCBD5CE"/></right><top style="thin"><color rgb="FFCBD5CE"/></top><bottom style="thin"><color rgb="FFCBD5CE"/></bottom><diagonal/></border>' +
    '</borders>' +
    '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>' +
    '<cellXfs count="31">' +
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>' +
    '<xf numFmtId="0" fontId="1" fillId="0" borderId="0" xfId="0" applyFont="1"/>' +
    '<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1"/>' +
    '<xf numFmtId="164" fontId="3" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="5" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="6" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="164" fontId="7" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="0" fontId="8" fillId="9" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="164" fontId="8" fillId="9" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="0" fontId="9" fillId="10" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="164" fontId="9" fillId="10" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="0" fontId="10" fillId="11" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="164" fontId="10" fillId="11" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="164" fontId="6" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="8" fillId="9" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="9" fillId="10" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="10" fillId="11" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="3" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="11" fillId="12" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="12" fillId="13" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="12" fillId="13" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '<xf numFmtId="164" fontId="12" fillId="13" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1"/>' +
    '</cellXfs>' +
    '<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>' +
    '<dxfs count="0"/>' +
    '<tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>' +
    '</styleSheet>'
  );
}

// Pure JS CRC32 + Stored ZIP archive builder (RFC 1951/1952 compatible, zero dependencies)
const CRC_TABLE = (() => {
  const table = new Uint32Array(256);
  for (let i = 0; i < 256; i++) {
    let c = i;
    for (let k = 0; k < 8; k++) c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    table[i] = c >>> 0;
  }
  return table;
})();

function crc32(bytes) {
  let crc = 0xffffffff;
  for (let i = 0; i < bytes.length; i++) {
    crc = CRC_TABLE[(crc ^ bytes[i]) & 0xff] ^ (crc >>> 8);
  }
  return (crc ^ 0xffffffff) >>> 0;
}

export function buildStoredZip(entries) {
  const encoder = new TextEncoder();
  const localParts = [];
  const centralParts = [];
  let offset = 0;
  const now = new Date();
  const yr = Math.max(1980, Math.min(2107, now.getFullYear()));
  const dosTime =
    ((now.getHours() & 0x1f) << 11) |
    ((now.getMinutes() & 0x3f) << 5) |
    ((Math.floor(now.getSeconds() / 2)) & 0x1f);
  const dosDate =
    (((yr - 1980) & 0x7f) << 9) |
    (((now.getMonth() + 1) & 0x0f) << 5) |
    (now.getDate() & 0x1f);

  for (const entry of entries) {
    const nameBytes = encoder.encode(entry.name);
    const dataBytes = typeof entry.content === 'string' ? encoder.encode(entry.content) : entry.content;
    const crc = crc32(dataBytes);

    const localHeader = new Uint8Array(30 + nameBytes.length);
    const lv = new DataView(localHeader.buffer);
    lv.setUint32(0, 0x04034b50, true);
    lv.setUint16(4, 20, true);
    lv.setUint16(6, 0x0800, true); // UTF-8
    lv.setUint16(8, 0, true); // STORED
    lv.setUint16(10, dosTime, true);
    lv.setUint16(12, dosDate, true);
    lv.setUint32(14, crc, true);
    lv.setUint32(18, dataBytes.length, true);
    lv.setUint32(22, dataBytes.length, true);
    lv.setUint16(26, nameBytes.length, true);
    localHeader.set(nameBytes, 30);

    const centralHeader = new Uint8Array(46 + nameBytes.length);
    const cv = new DataView(centralHeader.buffer);
    cv.setUint32(0, 0x02014b50, true);
    cv.setUint16(4, 20, true);
    cv.setUint16(6, 20, true);
    cv.setUint16(8, 0x0800, true);
    cv.setUint16(10, 0, true);
    cv.setUint16(12, dosTime, true);
    cv.setUint16(14, dosDate, true);
    cv.setUint32(16, crc, true);
    cv.setUint32(20, dataBytes.length, true);
    cv.setUint32(24, dataBytes.length, true);
    cv.setUint16(28, nameBytes.length, true);
    cv.setUint32(42, offset, true);
    centralHeader.set(nameBytes, 46);

    localParts.push(localHeader, dataBytes);
    centralParts.push(centralHeader);
    offset += localHeader.length + dataBytes.length;
  }

  const centralSize = centralParts.reduce((s, p) => s + p.length, 0);
  const eocd = new Uint8Array(22);
  const ev = new DataView(eocd.buffer);
  ev.setUint32(0, 0x06054b50, true);
  ev.setUint16(8, entries.length, true);
  ev.setUint16(10, entries.length, true);
  ev.setUint32(12, centralSize, true);
  ev.setUint32(16, offset, true);

  const totalLen = offset + centralSize + eocd.length;
  const out = new Uint8Array(totalLen);
  let pos = 0;
  for (const p of localParts) { out.set(p, pos); pos += p.length; }
  for (const p of centralParts) { out.set(p, pos); pos += p.length; }
  out.set(eocd, pos);
  return out;
}

export function buildWorkbookUint8Array({
  records = [],
  policyByProject = {},
  defaultPolicy = defaultOvertimePolicy(),
  projects = [],
  workerProfiles = [],
  approvalRequests = [],
  codeCatalog = null,
  asOfDateKey = currentTodayDateKey(),
}) {
  const rawActiveRecords = records.filter(
    (r) => !String(r.id || '').startsWith('auto_') && r.monthKey && (!!r.entryTime || !!r.exitTime || r.workType === 'CASA')
  );

  const profilesByEmail = new Map();
  const profileBucketsByName = new Map();
  for (const w of workerProfiles || []) {
    const em = normalizeEmail(w.email);
    if (!em) continue;
    profilesByEmail.set(em, w);
    const dn = normalizePersonName(w.displayName);
    if (dn) {
      if (!profileBucketsByName.has(dn)) profileBucketsByName.set(dn, []);
      profileBucketsByName.get(dn).push(w);
    }
  }
  const uniqueProfileByName = new Map();
  for (const [dn, arr] of profileBucketsByName.entries()) {
    if (arr.length === 1) uniqueProfileByName.set(dn, arr[0]);
  }

  const activeMembersWithMarks = new Map();
  const activeRecords = rawActiveRecords.map((rec) => {
    const recEmail = normalizeEmail(rec.userEmail);
    const rawKey = recEmail || String(rec.userId || '').trim();
    const matchedDirect = resolveWorkerProfileForIdentity(
      workerProfiles,
      recEmail,
      rec.userCode,
      rec.userId,
    );
    const candidateName =
      String(matchedDirect?.displayName || '').trim() ||
      resolveProfileDisplayName(rawKey, rec.userName, workerProfiles, projects);
    const normName = normalizePersonName(candidateName);
    const matchedByName = !matchedDirect && normName ? uniqueProfileByName.get(normName) : null;
    const canonicalProfile = matchedDirect || matchedByName || null;
    const canonicalEmail =
      normalizeEmail(canonicalProfile?.email) ||
      resolveCanonicalPersonKey(rec.userId, recEmail, rec.userCode, workerProfiles) ||
      rawKey;
    const resolvedName = String(canonicalProfile?.displayName || '').trim() || candidateName;
    const resolvedCode = normalizeUserCode(canonicalProfile?.userCode || rec.userCode || '');

    if (canonicalEmail) {
      const existing = activeMembersWithMarks.get(canonicalEmail);
      if (
        !existing ||
        (existing.displayName === existing.email.split('@')[0] && resolvedName) ||
        (!existing.userCode && resolvedCode)
      ) {
        activeMembersWithMarks.set(canonicalEmail, {
          key: canonicalEmail,
          userId: recEmail === canonicalEmail ? (rec.userId || '') : (existing?.userId || ''),
          email: canonicalEmail,
          displayName: resolvedName || canonicalEmail.split('@')[0],
          userCode: resolvedCode || existing?.userCode || '',
        });
      }
    }

    if (
      canonicalEmail &&
      (recEmail !== canonicalEmail || !rec.userName || (resolvedCode && !normalizeUserCode(rec.userCode)))
    ) {
      return {
        ...rec,
        userId: recEmail === canonicalEmail ? (rec.userId || '') : '',
        userEmail: canonicalEmail,
        userName: resolvedName,
        userCode: resolvedCode,
      };
    }
    return rec;
  });

  // Seed all Corporativo and Bodeguero (official or temporary) fichas so they always appear in Excel exports
  const seededRoleMembers = [];
  for (const w of workerProfiles || []) {
    const roleUpper = String(w?.role || '').trim().toUpperCase();
    const tierUpper = String(w?.adminTier || '').trim().toUpperCase();
    const isCorpOrBod = tierUpper === 'CORPORATE' || roleUpper === 'BODEGUERO' || !!w?.temporaryWarehouseKeeper;
    if (!isCorpOrBod) continue;
    const key = normalizeEmail(w?.email) || resolveCanonicalPersonKey('', w?.email, w?.userCode, workerProfiles);
    if (!key) continue;
    const seeded = {
      key,
      userId: '',
      email: key,
      displayName: String(w?.displayName || '').trim() || key.split('@')[0],
      userCode: normalizeUserCode(w?.userCode || ''),
    };
    seededRoleMembers.push(seeded);
    const existing = activeMembersWithMarks.get(key);
    if (!existing) {
      activeMembersWithMarks.set(key, seeded);
    } else if (!existing.userCode && seeded.userCode) {
      activeMembersWithMarks.set(key, { ...existing, userCode: seeded.userCode });
    }
  }
  const seededRoleMemberKeys = new Set(seededRoleMembers.map((s) => s.key));

  const overtimeMap = computeRecordOvertimeMap(activeRecords, defaultPolicy, policyByProject, workerProfiles);

  const fallbackMonthKey = String(asOfDateKey || currentTodayDateKey()).slice(0, 7);
  const byMonth = new Map();
  for (const r of activeRecords) {
    if (!byMonth.has(r.monthKey)) byMonth.set(r.monthKey, []);
    byMonth.get(r.monthKey).push(r);
  }
  if (byMonth.size === 0 && seededRoleMembers.length > 0 && fallbackMonthKey) {
    byMonth.set(fallbackMonthKey, []);
  }
  const monthKeysDesc = [...byMonth.keys()].sort((a, b) => b.localeCompare(a));

  const usedNames = new Set();
  const sheets = [];

  if (monthKeysDesc.length === 0 || activeMembersWithMarks.size === 0) {
    sheets.push({
      sheetName: uniqueSheetName('Sin registros', usedNames),
      xml: buildMonthlyWorksheetXml('Reporte de Asistencia · Sin registros', [], overtimeMap, workerProfiles, projects, codeCatalog),
    });
  } else {
    for (const mKey of monthKeysDesc) {
      const monthRecs = byMonth.get(mKey);
      const titleMonth = formatSpanishMonthTitle(mKey);
      const monthMembers = new Map();
      for (const rec of monthRecs) {
        const key = resolveCanonicalPersonKey(rec.userId, rec.userEmail, rec.userCode, workerProfiles);
        if (key && !monthMembers.has(key)) {
          monthMembers.set(
            key,
            activeMembersWithMarks.get(key) || {
              key,
              userId: rec.userId || '',
              email: normalizeEmail(rec.userEmail) || rec.userId,
              displayName: resolveProfileDisplayName(key, rec.userName, workerProfiles, projects),
              userCode: bestMemberCode(rec, workerProfiles),
            }
          );
        }
      }
      const filled = [];
      for (const m of monthMembers.values()) {
        const mRecs = monthRecs.filter((r) => recordBelongsToUser(r, m.userId, m.email, m.userCode, workerProfiles));
        if (mRecs.length === 0) continue;
        const mAllRecs = activeRecords.filter((r) => recordBelongsToUser(r, m.userId, m.email, m.userCode, workerProfiles));
        const displacedProject = resolveDominantDisplacedProject(mRecs, projects, mAllRecs);
        const wpMatch = (workerProfiles || []).find((w) => normalizeEmail(w.email) === m.email) || null;
        filled.push(...buildMonthRecordsWithAutoCasa(mKey, mRecs, m.email, m.displayName, asOfDateKey, displacedProject, wpMatch, projects, mAllRecs));
      }
      filled.sort(
        (a, b) =>
          String(a.dateKey).localeCompare(String(b.dateKey)) ||
          String(a.userName).localeCompare(String(b.userName)) ||
          Number(a.workType === 'CASA') - Number(b.workType === 'CASA') ||
          String(a.projectName || '').localeCompare(String(b.projectName || '')) ||
          String(a.entryTime).localeCompare(String(b.entryTime))
      );
      sheets.push({
        sheetName: uniqueSheetName(titleMonth, usedNames),
        xml: buildMonthlyWorksheetXml(`Reporte de Asistencia · ${titleMonth}`, filled, overtimeMap, workerProfiles, projects, codeCatalog, seededRoleMembers),
      });
    }

    const orderedMembers = [...activeMembersWithMarks.values()].sort((a, b) => a.displayName.localeCompare(b.displayName));
    for (const m of orderedMembers) {
      let statsPerMonth = monthKeysDesc
        .filter((mKey) => activeRecords.some((r) => r.monthKey === mKey && recordBelongsToUser(r, m.userId, m.email, m.userCode, workerProfiles)))
        .map((mKey) =>
          computeUserMonthlyProfileStats({
            allRecords: activeRecords,
            monthKey: mKey,
            targetUserId: m.userId,
            targetUserEmail: m.email,
            targetDisplayName: m.displayName,
            targetUserCode: m.userCode,
            defaultPolicy,
            policyByProject,
            asOfDateKey,
            projects,
            workerProfiles,
          })
        );
      if (statsPerMonth.length === 0 && seededRoleMemberKeys.has(m.key)) {
        statsPerMonth = [
          computeUserMonthlyProfileStats({
            allRecords: activeRecords,
            monthKey: monthKeysDesc[0] || fallbackMonthKey,
            targetUserId: m.userId,
            targetUserEmail: m.email,
            targetDisplayName: m.displayName,
            targetUserCode: m.userCode,
            defaultPolicy,
            policyByProject,
            asOfDateKey,
            projects,
            workerProfiles,
          }),
        ];
      }
      if (statsPerMonth.length > 0) {
        sheets.push({
          sheetName: uniqueSheetName(`Ficha - ${m.displayName}`, usedNames),
          xml: buildUserProfileWorksheetXml(m, statsPerMonth),
        });
      }
    }
  }

  sheets.push({
    sheetName: uniqueSheetName('Aprobaciones Supervisor', usedNames),
    xml: buildSupervisorApprovalsWorksheetXml(approvalRequests, projects, workerProfiles),
  });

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

export async function downloadExcelWorkbook(params) {
  const bytes = buildWorkbookUint8Array(params);
  const now = new Date();
  const pad = (n) => String(n).padStart(2, '0');
  const fileName = `Asistencia_WTG_${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}_${pad(now.getHours())}${pad(now.getMinutes())}.xlsx`;
  const mime = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';
  const blob = new Blob([bytes], { type: mime });

  // On iPhone Safari, navigator.share({ files }) lets the user save to Files or share via WhatsApp cleanly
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
