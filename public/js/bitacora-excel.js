import { formatExcelDateDash } from './models.js';
import {
  findBitacoraCode,
  segmentDurationMinutes,
  sortBitacoraSegments,
} from './bitacora-models.js';
import {
  buildStoredZip,
  buildStylesXml,
  escapeXml,
  formulaNumCell,
  inlineStrCell,
  integerCell,
  numberCell,
} from './xlsx-exporter.js';

function segmentExportHours(seg) {
  if (seg.activityCode === '4100' || String(seg.activityCode || '').startsWith('3')) return 0;
  return Math.max(0, segmentDurationMinutes(seg)) / 60;
}

function rowStyleForSegment(seg) {
  if (String(seg.activityCode || '').startsWith('3')) return 9;
  if (seg.activityCode === '4200') return 19;
  if (seg.deviationCode === '0020' || seg.deviationCode === '0030') return 24;
  if (String(seg.activityCode || '').startsWith('2')) return 15;
  if (seg.activityCode === '4100') return 10;
  return 0;
}

function hourStyleForSegment(seg) {
  if (String(seg.activityCode || '').startsWith('3')) return 21;
  if (seg.activityCode === '4200') return 20;
  if (String(seg.activityCode || '').startsWith('2')) return 16;
  return 3;
}

function buildIngresoSheetXml(bitacoras, monthKey) {
  const parts = [];
  parts.push('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>');
  parts.push('<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">');
  parts.push('<cols>');
  [14, 24, 26, 13, 14, 10, 10, 11, 16, 13, 17, 42].forEach((w, idx) => {
    parts.push(`<col min="${idx + 1}" max="${idx + 1}" width="${w}" customWidth="1"/>`);
  });
  parts.push('</cols><sheetData>');

  let rowIndex = 1;
  const titleSuffix = monthKey ? ` · ${monthKey}` : '';
  parts.push(`<row r="${rowIndex}">${inlineStrCell(1, rowIndex, `CORE-TEC · Hoja Ingreso CT-MAN-002${titleSuffix}`, 1)}</row>`);
  rowIndex += 2;

  const headers = [
    'Fecha',
    'Técnico',
    'Proyecto / Centro de Costo',
    'WTG',
    'OT',
    'Inicio',
    'Término',
    'Horas',
    'Código Actividad',
    'Tipo Hora',
    'Código Desviación',
    'Descripción',
  ];
  parts.push(`<row r="${rowIndex}">${headers.map((h, i) => inlineStrCell(i + 1, rowIndex, h, 2)).join('')}</row>`);
  rowIndex++;

  const dataStartRow = rowIndex;
  let totalHoursCached = 0;
  let wroteRows = 0;

  for (const day of bitacoras) {
    const ordered = sortBitacoraSegments(day.entries || []);
    const dateLabel = formatExcelDateDash(day.displayDate, day.dateKey);
    for (const seg of ordered) {
      const r = rowIndex++;
      wroteRows++;
      const hrs = segmentExportHours(seg);
      totalHoursCached += hrs;
      const isInternal = String(seg.activityCode || '').startsWith('2');
      const isAbsence = String(seg.activityCode || '').startsWith('3');
      const projectOrCc = (
        isInternal
          ? seg.costCenter || seg.projectName || day.primaryCostCenter || day.primaryProjectName
          : seg.projectName || day.primaryProjectName || seg.costCenter
      ) || '—';
      const wtgLabel = isInternal || isAbsence ? '—' : seg.wtg || '—';
      const otLabel = isInternal || isAbsence ? '—' : seg.ot || '—';
      const spec = findBitacoraCode(seg.activityCode);
      const extraParts = [];
      if (seg.backupNote) extraParts.push(`[Respaldo: ${seg.backupNote}]`);
      if (seg.supervisorAuthName) extraParts.push(`[Aut: ${seg.supervisorAuthName}]`);
      const descLabel = [seg.description || spec.label, ...extraParts].join(' ').trim();
      const ts = rowStyleForSegment(seg);
      const hs = hourStyleForSegment(seg);
      const excelActivityCode = seg.deviationCode === '0020' || seg.deviationCode === '0030' ? '1100' : seg.activityCode;
      parts.push(
        `<row r="${r}">` +
          inlineStrCell(1, r, dateLabel, ts) +
          inlineStrCell(2, r, day.userName || day.userEmail, ts) +
          inlineStrCell(3, r, projectOrCc, ts) +
          inlineStrCell(4, r, wtgLabel, ts) +
          inlineStrCell(5, r, otLabel, ts) +
          inlineStrCell(6, r, seg.startTime || '—', ts) +
          inlineStrCell(7, r, seg.endTime || (seg.isActive ? 'En curso' : '—'), ts) +
          numberCell(8, r, hrs, hs) +
          inlineStrCell(9, r, excelActivityCode, ts) +
          inlineStrCell(10, r, seg.hourType || 'Normal', ts) +
          inlineStrCell(11, r, seg.deviationCode || '', ts) +
          inlineStrCell(12, r, descLabel, ts) +
          '</row>'
      );
    }
  }

  if (wroteRows === 0) {
    const r = rowIndex++;
    parts.push(`<row r="${r}">${inlineStrCell(1, r, 'No hay tramos de bitácora registrados en este período', 0)}</row>`);
  } else {
    const totalRow = rowIndex++;
    const dataEndRow = totalRow - 1;
    parts.push(
      `<row r="${totalRow}">` +
        inlineStrCell(1, totalRow, 'Total Horas Efectivas', 5) +
        [2, 3, 4, 5, 6, 7].map((c) => inlineStrCell(c, totalRow, '', 5)).join('') +
        formulaNumCell(8, totalRow, `SUM(H${dataStartRow}:H${dataEndRow})`, totalHoursCached, 4) +
        [9, 10, 11, 12].map((c) => inlineStrCell(c, totalRow, '', 5)).join('') +
        '</row>'
    );
  }

  parts.push('</sheetData></worksheet>');
  return parts.join('');
}

function buildResumenSheetXml(bitacoras, monthKey) {
  const parts = [];
  parts.push('<?xml version="1.0" encoding="UTF-8" standalone="yes"?>');
  parts.push('<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">');
  parts.push('<cols>');
  [26, 15, 16, 13, 13, 13, 16, 18, 18].forEach((w, idx) => {
    parts.push(`<col min="${idx + 1}" max="${idx + 1}" width="${w}" customWidth="1"/>`);
  });
  parts.push('</cols><sheetData>');

  let rowIndex = 1;
  const titleSuffix = monthKey ? ` · ${monthKey}` : '';
  parts.push(`<row r="${rowIndex}">${inlineStrCell(1, rowIndex, `Resumen Bitácora por Técnico${titleSuffix}`, 1)}</row>`);
  rowIndex += 2;

  const headers = [
    'Técnico', 'Días', 'Horas Normales', 'HE 50%', 'HE 100%', 'Stand by', 'Desviación 0xxx', 'Almuerzo (0h)', 'Total Efectivas',
  ];
  parts.push(`<row r="${rowIndex}">${headers.map((h, i) => inlineStrCell(i + 1, rowIndex, h, 2)).join('')}</row>`);
  rowIndex++;

  const byTech = new Map();
  for (const day of bitacoras) {
    const key = String(day.userEmail || day.userName || '').toLowerCase();
    if (!byTech.has(key)) {
      byTech.set(key, {
        name: day.userName || day.userEmail || 'Técnico',
        dates: new Set(),
        normalMin: 0,
        he50Min: 0,
        he100Min: 0,
        standbyMin: 0,
        devMin: 0,
        lunchMin: 0,
      });
    }
    const ts = byTech.get(key);
    if (day.dateKey) ts.dates.add(day.dateKey);
    for (const seg of day.entries || []) {
      const mins = segmentDurationMinutes(seg);
      if (seg.activityCode === '4100') {
        ts.lunchMin += mins;
      } else if (!String(seg.activityCode || '').startsWith('3')) {
        if (seg.deviationCode === '0020' || seg.deviationCode === '0030') ts.devMin += mins;
        if (seg.hourType === 'HE50') ts.he50Min += mins;
        else if (seg.hourType === 'HE100') ts.he100Min += mins;
        else if (seg.hourType === 'StandBy' || seg.activityCode === '4200') ts.standbyMin += mins;
        else ts.normalMin += mins;
      }
    }
  }

  const ordered = [...byTech.values()].sort((a, b) => a.name.localeCompare(b.name));
  if (ordered.length === 0) {
    const r = rowIndex++;
    parts.push(`<row r="${r}">${inlineStrCell(1, r, 'Sin datos de bitácora', 0)}</row>`);
  } else {
    for (const ts of ordered) {
      const r = rowIndex++;
      const effHrs = (ts.normalMin + ts.he50Min + ts.he100Min + ts.standbyMin) / 60;
      parts.push(
        `<row r="${r}">` +
          inlineStrCell(1, r, ts.name, 0) +
          integerCell(2, r, ts.dates.size, 0) +
          numberCell(3, r, ts.normalMin / 60, 3) +
          numberCell(4, r, ts.he50Min / 60, 3) +
          numberCell(5, r, ts.he100Min / 60, 3) +
          numberCell(6, r, ts.standbyMin / 60, 3) +
          numberCell(7, r, ts.devMin / 60, 3) +
          numberCell(8, r, ts.lunchMin / 60, 3) +
          numberCell(9, r, effHrs, 4) +
          '</row>'
      );
    }
  }

  parts.push('</sheetData></worksheet>');
  return parts.join('');
}

export function buildBitacoraWorkbookUint8Array({ bitacoras = [], monthKey = '' } = {}) {
  const filtered = (bitacoras || [])
    .filter((d) => !monthKey || d.monthKey === monthKey || String(d.dateKey || '').startsWith(monthKey))
    .sort((a, b) => String(a.dateKey).localeCompare(String(b.dateKey)) || String(a.userName).localeCompare(String(b.userName)));

  const sheets = [
    { sheetName: 'Ingreso', xml: buildIngresoSheetXml(filtered, monthKey) },
    { sheetName: 'Resumen Mensual', xml: buildResumenSheetXml(filtered, monthKey) },
  ];

  const contentTypesXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">' +
    '<Default Extension="rels" ContentType="application/vnd.openxmlformats-officedocument.relationships+xml"/>' +
    '<Default Extension="xml" ContentType="application/xml"/>' +
    '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>' +
    '<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-package.extended-properties+xml"/>' +
    '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>' +
    '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>' +
    sheets.map((_, i) => `<Override PartName="/xl/worksheets/sheet${i + 1}.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>`).join('') +
    '</Types>';

  const rootRelsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' +
    '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>' +
    '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>' +
    '<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>' +
    '</Relationships>';

  const isoNow = new Date().toISOString().replace(/\.\d{3}Z$/, 'Z');
  const corePropsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">' +
    '<dc:creator>Avance WTG</dc:creator><cp:lastModifiedBy>Avance WTG</cp:lastModifiedBy>' +
    `<dcterms:created xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:created>` +
    `<dcterms:modified xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:modified></cp:coreProperties>`;

  const appPropsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">' +
    '<Application>Microsoft Excel</Application><DocSecurity>0</DocSecurity><ScaleCrop>false</ScaleCrop>' +
    `<HeadingPairs><vt:vector size="2" baseType="variant"><vt:variant><vt:lpstr>Hojas de cálculo</vt:lpstr></vt:variant><vt:variant><vt:i4>${sheets.length}</vt:i4></vt:variant></vt:vector></HeadingPairs>` +
    `<TitlesOfParts><vt:vector size="${sheets.length}" baseType="lpstr">` +
    sheets.map((s) => `<vt:lpstr>${escapeXml(s.sheetName)}</vt:lpstr>`).join('') +
    '</vt:vector></TitlesOfParts>' +
    '<LinksUpToDate>false</LinksUpToDate><SharedDoc>false</SharedDoc><HyperlinksChanged>false</HyperlinksChanged><AppVersion>16.0300</AppVersion></Properties>';

  const workbookXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">' +
    '<bookViews><workbookView xWindow="0" yWindow="0" windowWidth="28800" windowHeight="17400"/></bookViews><sheets>' +
    sheets.map((s, i) => `<sheet name="${escapeXml(s.sheetName)}" sheetId="${i + 1}" r:id="rId${i + 1}"/>`).join('') +
    '</sheets><calcPr calcId="191029" fullCalcOnLoad="1"/></workbook>';

  const workbookRelsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' +
    sheets.map((_, i) => `<Relationship Id="rId${i + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet${i + 1}.xml"/>`).join('') +
    `<Relationship Id="rId${sheets.length + 1}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>` +
    '</Relationships>';

  return buildStoredZip([
    { name: '[Content_Types].xml', content: contentTypesXml },
    { name: '_rels/.rels', content: rootRelsXml },
    { name: 'docProps/core.xml', content: corePropsXml },
    { name: 'docProps/app.xml', content: appPropsXml },
    { name: 'xl/workbook.xml', content: workbookXml },
    { name: 'xl/_rels/workbook.xml.rels', content: workbookRelsXml },
    { name: 'xl/styles.xml', content: buildStylesXml() },
    ...sheets.map((s, i) => ({ name: `xl/worksheets/sheet${i + 1}.xml`, content: s.xml })),
  ]);
}

export async function downloadBitacoraExcelWorkbook(params) {
  const bytes = buildBitacoraWorkbookUint8Array(params);
  const now = new Date();
  const pad = (n) => String(n).padStart(2, '0');
  const fileName = `Bitacora_Horas_WTG_${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}_${pad(now.getHours())}${pad(now.getMinutes())}.xlsx`;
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
