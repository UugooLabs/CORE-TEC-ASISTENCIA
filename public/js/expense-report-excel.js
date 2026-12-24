import {
  EXPENSE_CATEGORIES,
  EXPENSE_DOCUMENT_TYPES,
  computeExpenseReportTotals,
  formatIsoDateToDashDdMmYyyy,
} from './models.js';
import {
  buildStoredZip,
  cellRef,
  escapeXml,
  inlineStrCell,
  integerCell,
} from './xlsx-exporter.js';
import { CORETEC_LOGO_PNG_DATA_URL } from './coretec-logo-png.js';

// Style indices matching buildExpenseStylesXml() — ADM-FO-04 v02 CORE-TEC Corporate Green
const S_LOGO_BOX = 1;
const S_TITLE_GREEN = 2;
const S_DOC_META_BOX = 3;
const S_INSTRUCTION = 4;
const S_HEADER_LABEL = 5;
const S_INPUT_TEXT = 6;
const S_INPUT_CENTER = 7;
const S_INPUT_CLP = 8;
const S_RENDICION_NUM = 9;
const S_RENDICION_NOTE = 10;
const S_SECTION_TITLE = 11;
const S_TABLE_HEADER = 12;
const S_EXAMPLE_CENTER = 13;
const S_EXAMPLE_TEXT = 14;
const S_EXAMPLE_CLP = 15;
const S_ROW_INDEX = 16;
const S_TOTAL_LABEL = 17;
const S_TOTAL_CLP = 18;
const S_SUBTOTAL_LABEL = 19;
const S_SUBTOTAL_CLP = 20;
const S_SUBTOTAL_INT = 21;
const S_CAT_HEADER_LEFT = 22;
const S_CAT_HEADER_RIGHT = 23;
const S_CAT_LABEL = 24;
const S_CAT_CLP = 25;
const S_CHECK_OK = 26;
const S_SIGN_LINE = 27;
const S_FOOTER = 28;
const S_PLAIN_WHITE = 29;

function emptyStyledCell(col, row, style) {
  return `<c r="${cellRef(col, row)}" s="${style}"/>`;
}

function clpNumCell(col, row, value, style) {
  const n = Number(value);
  const safe = Number.isFinite(n) ? Math.round(n) : 0;
  return `<c r="${cellRef(col, row)}" s="${style}"><v>${safe}</v></c>`;
}

function formulaClpCell(col, row, formula, cached, style) {
  const n = Number(cached);
  const safe = Number.isFinite(n) ? Math.round(n) : 0;
  return `<c r="${cellRef(col, row)}" s="${style}"><f>${escapeXml(formula)}</f><v>${safe}</v></c>`;
}

function formulaIntCellLocal(col, row, formula, cached, style) {
  const n = Number(cached);
  const safe = Number.isFinite(n) ? Math.round(n) : 0;
  return `<c r="${cellRef(col, row)}" s="${style}"><f>${escapeXml(formula)}</f><v>${safe}</v></c>`;
}

function formulaStrCell(col, row, formula, cached, style) {
  return `<c r="${cellRef(col, row)}" s="${style}" t="str"><f>${escapeXml(formula)}</f><v>${escapeXml(cached)}</v></c>`;
}

export function decodePngDataUrlToBytes(dataUrl) {
  const raw = String(dataUrl || '').trim();
  if (!/^data:image\/png;base64,/i.test(raw)) return null;
  const b64 = raw.slice(raw.indexOf('base64,') + 7).trim();
  if (!b64) return null;
  try {
    let bytes;
    if (typeof Buffer !== 'undefined') {
      bytes = new Uint8Array(Buffer.from(b64, 'base64'));
    } else if (typeof atob === 'function') {
      const bin = atob(b64);
      bytes = new Uint8Array(bin.length);
      for (let i = 0; i < bin.length; i += 1) bytes[i] = bin.charCodeAt(i);
    } else {
      return null;
    }
    if (
      bytes.length < 8 ||
      bytes[0] !== 0x89 ||
      bytes[1] !== 0x50 ||
      bytes[2] !== 0x4e ||
      bytes[3] !== 0x47
    ) {
      return null;
    }
    return bytes;
  } catch {
    return null;
  }
}

export function defaultExpenseReportFileName(report = {}, authorization = null) {
  const renNum = String(authorization?.rendicionNumber || report.rendicionNumber || '')
    .trim()
    .replace(/[^A-Za-z0-9-]+/g, '')
    .slice(0, 24);
  const workerSlug = String(report.workerName || 'Trabajador')
    .trim()
    .replace(/[^A-Za-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 24) || 'Trabajador';
  if (renNum) {
    return `ADM-FO-04_${renNum}_${workerSlug}.xlsx`;
  }
  const dateSlug = String(report.submissionDate || '')
    .replace(/[^0-9]+/g, '')
    .slice(0, 8) || new Date().toISOString().slice(0, 10).replace(/-/g, '');
  return `ADM-FO-04_Rendicion_${workerSlug}_${dateSlug}.xlsx`;
}

function buildExpenseStylesXml() {
  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    '<numFmts count="2">' +
    '<numFmt numFmtId="164" formatCode="&quot;$&quot;#,##0;-&quot;$&quot;#,##0;&quot;-&quot;"/>' +
    '<numFmt numFmtId="165" formatCode="0"/>' +
    '</numFmts>' +
    '<fonts count="10">' +
    // 0: normal dark
    '<font><sz val="10"/><color rgb="FF1F2937"/><name val="Calibri"/></font>' +
    // 1: corporate green title bold 14
    '<font><b/><sz val="14"/><color rgb="FF2E6B3E"/><name val="Calibri"/></font>' +
    // 2: header white bold 10
    '<font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>' +
    // 3: instruction / footer italic 8.5
    '<font><i/><sz val="8.5"/><color rgb="FF374151"/><name val="Calibri"/></font>' +
    // 4: bold dark 10
    '<font><b/><sz val="10"/><color rgb="FF111827"/><name val="Calibri"/></font>' +
    // 5: blue input 10
    '<font><sz val="10"/><color rgb="FF0B3D91"/><name val="Calibri"/></font>' +
    // 6: example italic muted 10
    '<font><i/><sz val="10"/><color rgb="FF4B5563"/><name val="Calibri"/></font>' +
    // 7: green check bold 9.5
    '<font><b/><sz val="9.5"/><color rgb="FF2E6B3E"/><name val="Calibri"/></font>' +
    // 8: metadata box dark 8.5
    '<font><sz val="8.5"/><color rgb="FF1F2937"/><name val="Calibri"/></font>' +
    // 9: bold blue correlative N° de rendición 10.5
    '<font><b/><sz val="10.5"/><color rgb="FF0B3D91"/><name val="Calibri"/></font>' +
    '</fonts>' +
    '<fills count="6">' +
    '<fill><patternFill patternType="none"/></fill>' +
    '<fill><patternFill patternType="gray125"/></fill>' +
    // 2: CORE-TEC Corporate Forest Green header
    '<fill><patternFill patternType="solid"><fgColor rgb="FF2E6B3E"/><bgColor indexed="64"/></patternFill></fill>' +
    // 3: Soft Mint Green labels, row index & totals
    '<fill><patternFill patternType="solid"><fgColor rgb="FFE2EFDA"/><bgColor indexed="64"/></patternFill></fill>' +
    // 4: Soft Yellow editable inputs
    '<fill><patternFill patternType="solid"><fgColor rgb="FFFFF9C4"/><bgColor indexed="64"/></patternFill></fill>' +
    // 5: Light Gray example row
    '<fill><patternFill patternType="solid"><fgColor rgb="FFEAECEF"/><bgColor indexed="64"/></patternFill></fill>' +
    '</fills>' +
    '<borders count="4">' +
    '<border><left/><right/><top/><bottom/><diagonal/></border>' +
    // 1: thin slate/gray table gridline
    '<border><left style="thin"><color rgb="FF9CA3AF"/></left><right style="thin"><color rgb="FF9CA3AF"/></right><top style="thin"><color rgb="FF9CA3AF"/></top><bottom style="thin"><color rgb="FF9CA3AF"/></bottom><diagonal/></border>' +
    // 2: signature medium top green line
    '<border><left/><right/><top style="medium"><color rgb="FF2E6B3E"/></top><bottom/><diagonal/></border>' +
    // 3: header corporate box thin dark border
    '<border><left style="thin"><color rgb="FF6B7280"/></left><right style="thin"><color rgb="FF6B7280"/></right><top style="thin"><color rgb="FF6B7280"/></top><bottom style="thin"><color rgb="FF6B7280"/></bottom><diagonal/></border>' +
    '</borders>' +
    '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>' +
    '<cellXfs count="30">' +
    // 0: default
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>' +
    // 1: S_LOGO_BOX
    '<xf numFmtId="0" fontId="7" fillId="0" borderId="3" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="bottom"/></xf>' +
    // 2: S_TITLE_GREEN
    '<xf numFmtId="0" fontId="1" fillId="0" borderId="3" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    // 3: S_DOC_META_BOX
    '<xf numFmtId="0" fontId="8" fillId="0" borderId="3" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 4: S_INSTRUCTION
    '<xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 5: S_HEADER_LABEL
    '<xf numFmtId="0" fontId="4" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 6: S_INPUT_TEXT
    '<xf numFmtId="0" fontId="5" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 7: S_INPUT_CENTER
    '<xf numFmtId="0" fontId="5" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    // 8: S_INPUT_CLP
    '<xf numFmtId="164" fontId="5" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    // 9: S_RENDICION_NUM
    '<xf numFmtId="0" fontId="9" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    // 10: S_RENDICION_NOTE
    '<xf numFmtId="0" fontId="3" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 11: S_SECTION_TITLE
    '<xf numFmtId="0" fontId="4" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    // 12: S_TABLE_HEADER
    '<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    // 13: S_EXAMPLE_CENTER
    '<xf numFmtId="0" fontId="6" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    // 14: S_EXAMPLE_TEXT
    '<xf numFmtId="0" fontId="6" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 15: S_EXAMPLE_CLP
    '<xf numFmtId="164" fontId="6" fillId="5" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    // 16: S_ROW_INDEX
    '<xf numFmtId="165" fontId="0" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    // 17: S_TOTAL_LABEL
    '<xf numFmtId="0" fontId="4" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    // 18: S_TOTAL_CLP
    '<xf numFmtId="164" fontId="4" fillId="3" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    // 19: S_SUBTOTAL_LABEL
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    // 20: S_SUBTOTAL_CLP
    '<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    // 21: S_SUBTOTAL_INT
    '<xf numFmtId="165" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    // 22: S_CAT_HEADER_LEFT
    '<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    // 23: S_CAT_HEADER_RIGHT
    '<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    // 24: S_CAT_LABEL
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    // 25: S_CAT_CLP
    '<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    // 26: S_CHECK_OK
    '<xf numFmtId="0" fontId="7" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    // 27: S_SIGN_LINE
    '<xf numFmtId="0" fontId="4" fillId="0" borderId="2" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    // 28: S_FOOTER
    '<xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    // 29: S_PLAIN_WHITE
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>' +
    '</cellXfs>' +
    '<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>' +
    '<dxfs count="0"/><tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>' +
    '</styleSheet>'
  );
}

export function buildExpenseReportWorkbookUint8Array(
  report = {},
  signatureDataUrl = '',
  authorization = null
) {
  let effectiveSigUrl = signatureDataUrl;
  let effectiveAuth = authorization;
  if (signatureDataUrl && typeof signatureDataUrl === 'object') {
    const opts = signatureDataUrl;
    effectiveSigUrl = opts.signatureDataUrl || opts.workerSignatureDataUrl || '';
    effectiveAuth = effectiveAuth || {
      status: opts.authorizationStatus || opts.status || '',
      accountingStatus: opts.accountingStatus || '',
      rendicionNumber: opts.rendicionNumber || '',
      approverName: opts.approverName || '',
      approverSignatureDataUrl: opts.supervisorSignatureDataUrl || opts.approverSignatureDataUrl || '',
      financeSignatureDataUrl: opts.financeSignatureDataUrl || '',
      resolvedDateIso: opts.authorizationDateIso || opts.resolvedDateIso || '',
      accountingResolvedDateIso: opts.accountingResolvedDateIso || '',
      resolutionComment: opts.authorizationComment || opts.resolutionComment || '',
      accountingComment: opts.accountingComment || '',
    };
  }

  const effectiveRendicionNumber = String(
    effectiveAuth?.rendicionNumber || report.rendicionNumber || ''
  ).trim();

  const items = Array.isArray(report.items) ? report.items : [];
  const rowCount = Math.max(25, items.length);
  const firstItemRow = 12;
  const lastItemRow = firstItemRow + rowCount - 1;
  const rowTotal = lastItemRow + 1;
  const rowAdvance = lastItemRow + 2;
  const rowDiff = lastItemRow + 3;
  const rowDocCount = lastItemRow + 4;
  const rowSpacerCat = lastItemRow + 5;
  const rowCatHeader = lastItemRow + 6;
  const rowCatFirst = rowCatHeader + 1;
  const rowCatLast = rowCatFirst + EXPENSE_CATEGORIES.length - 1;
  const rowCatTotal = rowCatLast + 1;
  const rowCatCheck = rowCatLast + 2;
  const rowSigStart = rowCatCheck + 1;
  const rowSigEnd = rowCatCheck + 3;
  const rowSignLine = rowCatCheck + 4;
  const rowFooter = rowCatCheck + 5;

  const logoBytes = decodePngDataUrlToBytes(CORETEC_LOGO_PNG_DATA_URL);
  const workerSigBytes = report.includeSignature !== false ? decodePngDataUrlToBytes(effectiveSigUrl) : null;
  const supSigBytes = effectiveAuth?.approverSignatureDataUrl
    ? decodePngDataUrlToBytes(effectiveAuth.approverSignatureDataUrl)
    : null;
  const finSigBytes = effectiveAuth?.financeSignatureDataUrl
    ? decodePngDataUrlToBytes(effectiveAuth.financeSignatureDataUrl)
    : null;

  const embeddedPics = [];
  if (logoBytes) {
    const idx = embeddedPics.length + 1;
    embeddedPics.push({
      rId: `rId${idx}`,
      mediaFileName: `image${idx}.png`,
      picId: idx + 1,
      picName: 'LogoCoreTec',
      fromCol0: 0,
      fromColOff: 260000,
      fromRow0: 0,
      fromRowOff: 38100,
      toCol0: 2,
      toColOff: 0,
      toRow0: 1,
      toRowOff: 0,
      extCx: 660000,
      extCy: 610000,
      bytes: logoBytes,
    });
  }
  if (workerSigBytes) {
    const idx = embeddedPics.length + 1;
    embeddedPics.push({
      rId: `rId${idx}`,
      mediaFileName: `image${idx}.png`,
      picId: idx + 1,
      picName: 'FirmaTrabajador',
      fromCol0: 0,
      fromColOff: 95250,
      fromRow0: rowSigStart - 1,
      fromRowOff: 19050,
      toCol0: 3,
      toColOff: 0,
      toRow0: rowSignLine - 1,
      toRowOff: 0,
      extCx: 1905000,
      extCy: 685800,
      bytes: workerSigBytes,
    });
  }
  if (supSigBytes) {
    const idx = embeddedPics.length + 1;
    embeddedPics.push({
      rId: `rId${idx}`,
      mediaFileName: `image${idx}.png`,
      picId: idx + 1,
      picName: 'FirmaSupervisor',
      fromCol0: 4,
      fromColOff: 95250,
      fromRow0: rowSigStart - 1,
      fromRowOff: 19050,
      toCol0: 6,
      toColOff: 0,
      toRow0: rowSignLine - 1,
      toRowOff: 0,
      extCx: 1905000,
      extCy: 685800,
      bytes: supSigBytes,
    });
  }
  if (finSigBytes) {
    const idx = embeddedPics.length + 1;
    embeddedPics.push({
      rId: `rId${idx}`,
      mediaFileName: `image${idx}.png`,
      picId: idx + 1,
      picName: 'FirmaFinanzas',
      fromCol0: 7,
      fromColOff: 95250,
      fromRow0: rowSigStart - 1,
      fromRowOff: 19050,
      toCol0: 9,
      toColOff: 0,
      toRow0: rowSignLine - 1,
      toRowOff: 0,
      extCx: 1905000,
      extCy: 685800,
      bytes: finSigBytes,
    });
  }
  const hasDrawing = embeddedPics.length > 0;

  const summary = computeExpenseReportTotals(report);
  const merges = [];
  const rows = [];

  // Row 1: Official 3-column CORE-TEC ADM-FO-04 v02 header block
  merges.push('A1:B1', 'C1:G1', 'H1:I1');
  rows.push(
    `<row r="1" ht="52" customHeight="1">` +
      inlineStrCell(1, 1, logoBytes ? '' : 'CORE-TEC', S_LOGO_BOX) +
      emptyStyledCell(2, 1, S_LOGO_BOX) +
      inlineStrCell(3, 1, 'PLANILLA DE RENDICIÓN DE BOLETAS', S_TITLE_GREEN) +
      emptyStyledCell(4, 1, S_TITLE_GREEN) +
      emptyStyledCell(5, 1, S_TITLE_GREEN) +
      emptyStyledCell(6, 1, S_TITLE_GREEN) +
      emptyStyledCell(7, 1, S_TITLE_GREEN) +
      inlineStrCell(8, 1, 'Versión: 02\nCódigo: ADM-FO-04\nClasificación: Reservado', S_DOC_META_BOX) +
      emptyStyledCell(9, 1, S_DOC_META_BOX) +
      '</row>'
  );

  // Row 2: Official ADM-PR-02 instruction bar
  merges.push('A2:I2');
  rows.push(
    `<row r="2" ht="30" customHeight="1">` +
      inlineStrCell(
        1,
        2,
        'Complete solo las celdas con fondo amarillo (texto azul). Los totales se calculan solos. Un documento tributario por fila. Firme la planilla, guárdela en PDF y envíela al supervisor del proyecto junto con un PDF con todos los documentos tributarios, en el orden de las filas, a más tardar el día 03 del mes siguiente (ADM-PR-02).',
        S_INSTRUCTION
      ) +
      Array.from({ length: 8 }, (_, i) => emptyStyledCell(i + 2, 2, S_INSTRUCTION)).join('') +
      '</row>'
  );

  // Row 3: N° de rendición (assigned correlatively by Contabilidad: REN-AAAA-NNN / Demo: DEMO-REN-AAAA-NNN)
  merges.push('A3:B3', 'C3:E3', 'F3:I3');
  rows.push(
    `<row r="3" ht="22" customHeight="1">` +
      inlineStrCell(1, 3, 'N° de rendición', S_HEADER_LABEL) +
      emptyStyledCell(2, 3, S_HEADER_LABEL) +
      inlineStrCell(
        3,
        3,
        effectiveRendicionNumber || 'Pendiente (asigna Contabilidad)',
        S_RENDICION_NUM
      ) +
      emptyStyledCell(4, 3, S_RENDICION_NUM) +
      emptyStyledCell(5, 3, S_RENDICION_NUM) +
      inlineStrCell(
        6,
        3,
        'Formato REN-AAAA-NNN. Lo asigna Contabilidad al recibir la rendición y lo registra en ADM-FO-05.',
        S_RENDICION_NOTE
      ) +
      emptyStyledCell(7, 3, S_RENDICION_NOTE) +
      emptyStyledCell(8, 3, S_RENDICION_NOTE) +
      emptyStyledCell(9, 3, S_RENDICION_NOTE) +
      '</row>'
  );

  const pushHeaderPair = (rowNum, lLbl, lVal, rLbl, rVal, isCur = false, curAmt = 0) => {
    merges.push(`A${rowNum}:B${rowNum}`, `C${rowNum}:E${rowNum}`, `G${rowNum}:I${rowNum}`);
    rows.push(
      `<row r="${rowNum}" ht="23" customHeight="1">` +
        inlineStrCell(1, rowNum, lLbl, S_HEADER_LABEL) +
        emptyStyledCell(2, rowNum, S_HEADER_LABEL) +
        inlineStrCell(3, rowNum, lVal, S_INPUT_TEXT) +
        emptyStyledCell(4, rowNum, S_INPUT_TEXT) +
        emptyStyledCell(5, rowNum, S_INPUT_TEXT) +
        inlineStrCell(6, rowNum, rLbl, S_HEADER_LABEL) +
        (isCur
          ? clpNumCell(7, rowNum, curAmt, S_INPUT_CLP) +
            emptyStyledCell(8, rowNum, S_INPUT_CLP) +
            emptyStyledCell(9, rowNum, S_INPUT_CLP)
          : inlineStrCell(7, rowNum, rVal, S_INPUT_TEXT) +
            emptyStyledCell(8, rowNum, S_INPUT_TEXT) +
            emptyStyledCell(9, rowNum, S_INPUT_TEXT)) +
        '</row>'
    );
  };

  pushHeaderPair(4, 'Nombre del trabajador', String(report.workerName || '').trim(), 'RUT', String(report.workerRut || '').trim());
  pushHeaderPair(5, 'Cargo', String(report.workerRole || '').trim(), 'Proyecto / Centro de costo', String(report.projectName || '').trim());
  pushHeaderPair(6, 'Período desde', formatIsoDateToDashDdMmYyyy(report.periodFrom), 'Período hasta', formatIsoDateToDashDdMmYyyy(report.periodTo));
  pushHeaderPair(7, 'Fecha de rendición', formatIsoDateToDashDdMmYyyy(report.submissionDate), 'Anticipo / fondo recibido ($)', '', true, summary.advanceAmount);

  rows.push('<row r="8" ht="10" customHeight="1"/>');

  merges.push('A9:I9');
  rows.push(
    `<row r="9" ht="20" customHeight="1">${inlineStrCell(
      1,
      9,
      'DETALLE DE DOCUMENTOS  (la fila gris es solo un ejemplo y no se suma)',
      S_SECTION_TITLE
    )}</row>`
  );

  const headers = [
    'N°',
    'Fecha',
    'Tipo de documento',
    'N° de documento',
    'Proveedor / Comercio',
    'Categoría',
    'Descripción / Motivo del gasto',
    'Monto ($)',
    '¿Adjunta respaldo?',
  ];
  rows.push(
    `<row r="10" ht="26" customHeight="1">${headers.map((h, i) => inlineStrCell(i + 1, 10, h, S_TABLE_HEADER)).join('')}</row>`
  );

  rows.push(
    '<row r="11" ht="20" customHeight="1">' +
      inlineStrCell(1, 11, 'Ej.', S_EXAMPLE_CENTER) +
      inlineStrCell(2, 11, '18-11-2026', S_EXAMPLE_CENTER) +
      inlineStrCell(3, 11, 'Boleta', S_EXAMPLE_CENTER) +
      inlineStrCell(4, 11, '123456', S_EXAMPLE_CENTER) +
      inlineStrCell(5, 11, 'Copec Ruta 5 Sur', S_EXAMPLE_TEXT) +
      inlineStrCell(6, 11, 'Combustible', S_EXAMPLE_TEXT) +
      inlineStrCell(7, 11, 'Combustible camioneta, traslado a faena', S_EXAMPLE_TEXT) +
      clpNumCell(8, 11, 45000, S_EXAMPLE_CLP) +
      inlineStrCell(9, 11, 'Sí', S_EXAMPLE_CENTER) +
      '</row>'
  );

  for (let i = 0; i < rowCount; i += 1) {
    const r = firstItemRow + i;
    const item = items[i];
    if (item) {
      rows.push(
        `<row r="${r}" ht="20" customHeight="1">` +
          integerCell(1, r, i + 1, S_ROW_INDEX) +
          inlineStrCell(2, r, formatIsoDateToDashDdMmYyyy(item.date), S_INPUT_CENTER) +
          inlineStrCell(3, r, String(item.docType || 'Boleta'), S_INPUT_CENTER) +
          inlineStrCell(4, r, String(item.docNumber || '').trim(), S_INPUT_CENTER) +
          inlineStrCell(5, r, String(item.vendor || '').trim(), S_INPUT_TEXT) +
          inlineStrCell(6, r, String(item.category || 'Otros'), S_INPUT_TEXT) +
          inlineStrCell(7, r, String(item.description || '').trim(), S_INPUT_TEXT) +
          clpNumCell(8, r, Math.max(0, Number(item.amount) || 0), S_INPUT_CLP) +
          inlineStrCell(9, r, item.hasReceipt !== false ? 'Sí' : 'No', S_INPUT_CENTER) +
          '</row>'
      );
    } else {
      rows.push(
        `<row r="${r}" ht="20" customHeight="1">` +
          integerCell(1, r, i + 1, S_ROW_INDEX) +
          emptyStyledCell(2, r, S_INPUT_CENTER) +
          emptyStyledCell(3, r, S_INPUT_CENTER) +
          emptyStyledCell(4, r, S_INPUT_CENTER) +
          emptyStyledCell(5, r, S_INPUT_TEXT) +
          emptyStyledCell(6, r, S_INPUT_TEXT) +
          emptyStyledCell(7, r, S_INPUT_TEXT) +
          emptyStyledCell(8, r, S_INPUT_CLP) +
          emptyStyledCell(9, r, S_INPUT_CENTER) +
          '</row>'
      );
    }
  }

  merges.push(`A${rowTotal}:G${rowTotal}`, `H${rowTotal}:I${rowTotal}`);
  rows.push(
    `<row r="${rowTotal}" ht="22" customHeight="1">` +
      inlineStrCell(1, rowTotal, 'TOTAL RENDIDO', S_TOTAL_LABEL) +
      Array.from({ length: 6 }, (_, i) => emptyStyledCell(i + 2, rowTotal, S_TOTAL_LABEL)).join('') +
      formulaClpCell(8, rowTotal, `SUM(H${firstItemRow}:H${lastItemRow})`, summary.totalAmount, S_TOTAL_CLP) +
      emptyStyledCell(9, rowTotal, S_TOTAL_CLP) +
      '</row>'
  );

  merges.push(`A${rowAdvance}:G${rowAdvance}`, `H${rowAdvance}:I${rowAdvance}`);
  rows.push(
    `<row r="${rowAdvance}" ht="20" customHeight="1">` +
      inlineStrCell(1, rowAdvance, 'Anticipo / fondo recibido', S_SUBTOTAL_LABEL) +
      Array.from({ length: 6 }, (_, i) => emptyStyledCell(i + 2, rowAdvance, S_SUBTOTAL_LABEL)).join('') +
      formulaClpCell(8, rowAdvance, 'G7', summary.advanceAmount, S_SUBTOTAL_CLP) +
      emptyStyledCell(9, rowAdvance, S_SUBTOTAL_CLP) +
      '</row>'
  );

  merges.push(`A${rowDiff}:G${rowDiff}`, `H${rowDiff}:I${rowDiff}`);
  rows.push(
    `<row r="${rowDiff}" ht="22" customHeight="1">` +
      formulaStrCell(
        1,
        rowDiff,
        `IF(ROUND(H${rowTotal},0)=ROUND(H${rowAdvance},0),"Sin diferencia",IF(H${rowTotal}>H${rowAdvance},"Saldo a reembolsar al trabajador","Saldo a devolver por el trabajador"))`,
        summary.differenceLabel,
        S_TOTAL_LABEL
      ) +
      Array.from({ length: 6 }, (_, i) => emptyStyledCell(i + 2, rowDiff, S_TOTAL_LABEL)).join('') +
      formulaClpCell(8, rowDiff, `H${rowTotal}-H${rowAdvance}`, summary.differenceAmount, S_TOTAL_CLP) +
      emptyStyledCell(9, rowDiff, S_TOTAL_CLP) +
      '</row>'
  );

  merges.push(`A${rowDocCount}:G${rowDocCount}`, `H${rowDocCount}:I${rowDocCount}`);
  rows.push(
    `<row r="${rowDocCount}" ht="20" customHeight="1">` +
      inlineStrCell(1, rowDocCount, 'N° de documentos rendidos', S_SUBTOTAL_LABEL) +
      Array.from({ length: 6 }, (_, i) => emptyStyledCell(i + 2, rowDocCount, S_SUBTOTAL_LABEL)).join('') +
      formulaIntCellLocal(8, rowDocCount, `COUNT(H${firstItemRow}:H${lastItemRow})`, items.length, S_SUBTOTAL_INT) +
      emptyStyledCell(9, rowDocCount, S_SUBTOTAL_INT) +
      '</row>'
  );

  rows.push(`<row r="${rowSpacerCat}" ht="10" customHeight="1"/>`);

  merges.push(`A${rowCatHeader}:G${rowCatHeader}`, `H${rowCatHeader}:I${rowCatHeader}`);
  rows.push(
    `<row r="${rowCatHeader}" ht="22" customHeight="1">` +
      inlineStrCell(1, rowCatHeader, 'RESUMEN POR CATEGORÍA', S_CAT_HEADER_LEFT) +
      Array.from({ length: 6 }, (_, i) => emptyStyledCell(i + 2, rowCatHeader, S_CAT_HEADER_LEFT)).join('') +
      inlineStrCell(8, rowCatHeader, 'Monto ($)', S_CAT_HEADER_RIGHT) +
      emptyStyledCell(9, rowCatHeader, S_CAT_HEADER_RIGHT) +
      '</row>'
  );

  EXPENSE_CATEGORIES.forEach((cat, idx) => {
    const r = rowCatFirst + idx;
    merges.push(`A${r}:G${r}`, `H${r}:I${r}`);
    const catSum = summary.categoryTotals[cat] || 0;
    rows.push(
      `<row r="${r}" ht="20" customHeight="1">` +
        inlineStrCell(1, r, cat, S_CAT_LABEL) +
        Array.from({ length: 6 }, (_, i) => emptyStyledCell(i + 2, r, S_CAT_LABEL)).join('') +
        formulaClpCell(
          8,
          r,
          `SUMIF($F$${firstItemRow}:$F$${lastItemRow},A${r},$H$${firstItemRow}:$H$${lastItemRow})`,
          catSum,
          S_CAT_CLP
        ) +
        emptyStyledCell(9, r, S_CAT_CLP) +
        '</row>'
    );
  });

  merges.push(`A${rowCatTotal}:G${rowCatTotal}`, `H${rowCatTotal}:I${rowCatTotal}`);
  rows.push(
    `<row r="${rowCatTotal}" ht="22" customHeight="1">` +
      inlineStrCell(1, rowCatTotal, 'Total por categorías (debe coincidir con el total rendido)', S_TOTAL_LABEL) +
      Array.from({ length: 6 }, (_, i) => emptyStyledCell(i + 2, rowCatTotal, S_TOTAL_LABEL)).join('') +
      formulaClpCell(8, rowCatTotal, `SUM(H${rowCatFirst}:H${rowCatLast})`, summary.categorySum, S_TOTAL_CLP) +
      emptyStyledCell(9, rowCatTotal, S_TOTAL_CLP) +
      '</row>'
  );

  merges.push(`A${rowCatCheck}:I${rowCatCheck}`);
  const matches = Math.round(summary.categorySum) === Math.round(summary.totalAmount);
  rows.push(
    `<row r="${rowCatCheck}" ht="20" customHeight="1">${formulaStrCell(
      1,
      rowCatCheck,
      `IF(ROUND(H${rowCatTotal},0)=ROUND(H${rowTotal},0),"✔ Cuadra con el total rendido","⚠ Revisar diferencia en categorías")`,
      matches ? '✔ Cuadra con el total rendido' : '⚠ Revisar diferencia en categorías',
      S_CHECK_OK
    )}</row>`
  );

  for (let r = rowSigStart; r <= rowSigEnd; r += 1) {
    rows.push(`<row r="${r}" ht="20" customHeight="1"/>`);
  }

  merges.push(`A${rowSignLine}:C${rowSignLine}`, `E${rowSignLine}:F${rowSignLine}`, `H${rowSignLine}:I${rowSignLine}`);
  rows.push(
    `<row r="${rowSignLine}" ht="22" customHeight="1">` +
      inlineStrCell(1, rowSignLine, 'Firma del trabajador', S_SIGN_LINE) +
      emptyStyledCell(2, rowSignLine, S_SIGN_LINE) +
      emptyStyledCell(3, rowSignLine, S_SIGN_LINE) +
      emptyStyledCell(4, rowSignLine, S_PLAIN_WHITE) +
      inlineStrCell(5, rowSignLine, 'V°B° Supervisor del proyecto', S_SIGN_LINE) +
      emptyStyledCell(6, rowSignLine, S_SIGN_LINE) +
      emptyStyledCell(7, rowSignLine, S_PLAIN_WHITE) +
      inlineStrCell(8, rowSignLine, finSigBytes ? 'Finanzas / Contabilidad' : 'Recepción Contabilidad', S_SIGN_LINE) +
      emptyStyledCell(9, rowSignLine, S_SIGN_LINE) +
      '</row>'
  );

  const normAccStatus = String(effectiveAuth?.accountingStatus || '').trim().toUpperCase();
  const normAuthStatus = String(effectiveAuth?.status || '').trim().toUpperCase();
  const isApprovedStatus =
    normAccStatus === 'APROBADA_CONTABILIDAD' ||
    Boolean(effectiveRendicionNumber) ||
    normAuthStatus === 'APROBADA' ||
    normAuthStatus.startsWith('APROBADA_') ||
    normAuthStatus === 'CONTABILIZADA_APROBADA' ||
    normAuthStatus === 'ENVIADA_A_FINANZAS' ||
    normAuthStatus === 'ENVIADA_A_CONTABILIDAD';
  const isObservedStatus = normAccStatus === 'OBSERVADA_CONTABILIDAD' || normAuthStatus === 'OBSERVADA';
  const isRejectedStatus =
    normAccStatus === 'RECHAZADA_CONTABILIDAD' ||
    normAuthStatus === 'RECHAZADA' ||
    normAuthStatus.startsWith('RECHAZADA_');
  const boxAprobada = isApprovedStatus && !isObservedStatus && !isRejectedStatus ? '☑' : '☐';
  const boxObservada = isObservedStatus ? '☑' : '☐';
  const boxRechazada = isRejectedStatus ? '☑' : '☐';
  const rawFormattedAuthDate = formatIsoDateToDashDdMmYyyy(
    effectiveAuth?.accountingResolvedDateIso || effectiveAuth?.resolvedDateIso || ''
  );
  const authDateText = rawFormattedAuthDate.includes('-')
    ? rawFormattedAuthDate.replace(/-/g, ' / ')
    : '____ / ____ / ________';

  merges.push(`A${rowFooter}:I${rowFooter}`);
  rows.push(
    `<row r="${rowFooter}" ht="22" customHeight="1">${inlineStrCell(
      1,
      rowFooter,
      `Fecha de recepción: ${authDateText}        Estado:  ${boxAprobada} Aprobada   ${boxObservada} Observada   ${boxRechazada} Rechazada`,
      S_FOOTER
    )}</row>`
  );

  const cleanComment = String(
    effectiveAuth?.accountingComment || effectiveAuth?.resolutionComment || ''
  ).trim();
  if ((isObservedStatus || isRejectedStatus) && cleanComment) {
    const rowComment = rowFooter + 1;
    const reviewerSuffix = effectiveAuth?.approverName ? ` (${String(effectiveAuth.approverName).trim()})` : '';
    merges.push(`A${rowComment}:I${rowComment}`);
    rows.push(
      `<row r="${rowComment}" ht="26" customHeight="1">${inlineStrCell(
        1,
        rowComment,
        `Observación / Comentario${reviewerSuffix}: ${cleanComment}`,
        S_FOOTER
      )}</row>`
    );
  }

  const sheetXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">' +
    '<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr>' +
    '<sheetViews><sheetView workbookViewId="0"/></sheetViews>' +
    '<sheetFormatPr defaultRowHeight="20"/>' +
    '<cols>' +
    '<col min="1" max="1" width="6" customWidth="1"/>' +
    '<col min="2" max="2" width="13" customWidth="1"/>' +
    '<col min="3" max="3" width="16" customWidth="1"/>' +
    '<col min="4" max="4" width="14" customWidth="1"/>' +
    '<col min="5" max="5" width="24" customWidth="1"/>' +
    '<col min="6" max="6" width="24" customWidth="1"/>' +
    '<col min="7" max="7" width="34" customWidth="1"/>' +
    '<col min="8" max="8" width="15" customWidth="1"/>' +
    '<col min="9" max="9" width="14" customWidth="1"/>' +
    '</cols>' +
    `<sheetData>${rows.join('')}</sheetData>` +
    `<mergeCells count="${merges.length}">${merges.map((m) => `<mergeCell ref="${m}"/>`).join('')}</mergeCells>` +
    '<dataValidations count="3">' +
    `<dataValidation type="list" allowBlank="1" showDropDown="0" sqref="C${firstItemRow}:C${lastItemRow}"><formula1>&quot;${escapeXml(EXPENSE_DOCUMENT_TYPES.join(','))}&quot;</formula1></dataValidation>` +
    `<dataValidation type="list" allowBlank="1" showDropDown="0" sqref="F${firstItemRow}:F${lastItemRow}"><formula1>&quot;${escapeXml(EXPENSE_CATEGORIES.join(','))}&quot;</formula1></dataValidation>` +
    `<dataValidation type="list" allowBlank="1" showDropDown="0" sqref="I${firstItemRow}:I${lastItemRow}"><formula1>&quot;Sí,No&quot;</formula1></dataValidation>` +
    '</dataValidations>' +
    '<pageMargins left="0.4" right="0.4" top="0.55" bottom="0.55" header="0.25" footer="0.25"/>' +
    '<pageSetup paperSize="9" orientation="portrait" fitToWidth="1" fitToHeight="0"/>' +
    '<headerFooter>' +
    '<oddHeader>&amp;LADM-FO-04 Planilla de Rendición de Boletas · Versión 02&amp;RClasificación: Reservado</oddHeader>' +
    '<oddFooter>&amp;LCORE-TEC: Precision. Safety. Wind Performance.&amp;Cwww.core-tec.cl&amp;RPágina &amp;P de &amp;N</oddFooter>' +
    '</headerFooter>' +
    (hasDrawing ? '<drawing r:id="rId1"/>' : '') +
    '</worksheet>';

  const isoNow = new Date().toISOString().replace(/\.\d{3}Z$/, 'Z');
  const contentTypesXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types">' +
    '<Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/>' +
    '<Default Extension="xml" ContentType="application/xml"/>' +
    (hasDrawing ? '<Default Extension="png" ContentType="image/png"/>' : '') +
    '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/>' +
    '<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>' +
    '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>' +
    '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>' +
    '<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>' +
    (hasDrawing ? '<Override PartName="/xl/drawings/drawing1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>' : '') +
    '</Types>';

  const rootRelsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' +
    '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>' +
    '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>' +
    '<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>' +
    '</Relationships>';

  const corePropsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">' +
    '<dc:creator>CORE-TEC · Avance WTG</dc:creator><cp:lastModifiedBy>CORE-TEC · Avance WTG</cp:lastModifiedBy>' +
    `<dcterms:created xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:created>` +
    `<dcterms:modified xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:modified>` +
    '</cp:coreProperties>';

  const appPropsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">' +
    '<Application>Microsoft Excel</Application><DocSecurity>0</DocSecurity><ScaleCrop>false</ScaleCrop>' +
    '<HeadingPairs><vt:vector size="2" baseType="variant"><vt:variant><vt:lpstr>Hojas de cálculo</vt:lpstr></vt:variant><vt:variant><vt:i4>1</vt:i4></vt:variant></vt:vector></HeadingPairs>' +
    '<TitlesOfParts><vt:vector size="1" baseType="lpstr"><vt:lpstr>Rendición de Gastos</vt:lpstr></vt:vector></TitlesOfParts>' +
    '<LinksUpToDate>false</LinksUpToDate><SharedDoc>false</SharedDoc><HyperlinksChanged>false</HyperlinksChanged><AppVersion>16.0300</AppVersion>' +
    '</Properties>';

  const workbookXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">' +
    '<bookViews><workbookView xWindow="0" yWindow="0" windowWidth="28800" windowHeight="17400"/></bookViews>' +
    '<sheets><sheet name="Rendición de Gastos" sheetId="1" r:id="rId1"/></sheets>' +
    '<calcPr calcId="191029" fullCalcOnLoad="1"/>' +
    '</workbook>';

  const workbookRelsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' +
    '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/>' +
    '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/>' +
    '</Relationships>';

  const entries = [
    { name: '[Content_Types].xml', content: contentTypesXml },
    { name: '_rels/.rels', content: rootRelsXml },
    { name: 'docProps/core.xml', content: corePropsXml },
    { name: 'docProps/app.xml', content: appPropsXml },
    { name: 'xl/workbook.xml', content: workbookXml },
    { name: 'xl/_rels/workbook.xml.rels', content: workbookRelsXml },
    { name: 'xl/styles.xml', content: buildExpenseStylesXml() },
    { name: 'xl/worksheets/sheet1.xml', content: sheetXml },
  ];

  if (hasDrawing) {
    entries.push(
      {
        name: 'xl/worksheets/_rels/sheet1.xml.rels',
        content:
          '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
          '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' +
          '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing1.xml"/>' +
          '</Relationships>',
      },
      {
        name: 'xl/drawings/drawing1.xml',
        content:
          '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
          '<xdr:wsDr xmlns:xdr="http://schemas.openxmlformats.org/drawingml/2006/spreadsheetDrawing" xmlns:a="http://schemas.openxmlformats.org/drawingml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">' +
          embeddedPics
            .map(
              (pic) =>
                '<xdr:twoCellAnchor editAs="oneCell">' +
                `<xdr:from><xdr:col>${pic.fromCol0}</xdr:col><xdr:colOff>${pic.fromColOff}</xdr:colOff><xdr:row>${pic.fromRow0}</xdr:row><xdr:rowOff>${pic.fromRowOff}</xdr:rowOff></xdr:from>` +
                `<xdr:to><xdr:col>${pic.toCol0}</xdr:col><xdr:colOff>${pic.toColOff}</xdr:colOff><xdr:row>${pic.toRow0}</xdr:row><xdr:rowOff>${pic.toRowOff}</xdr:rowOff></xdr:to>` +
                '<xdr:pic>' +
                `<xdr:nvPicPr><xdr:cNvPr id="${pic.picId}" name="${pic.picName}"/><xdr:cNvPicPr><a:picLocks noChangeAspect="1"/></xdr:cNvPicPr></xdr:nvPicPr>` +
                `<xdr:blipFill><a:blip r:embed="${pic.rId}"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill>` +
                `<xdr:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="${pic.extCx}" cy="${pic.extCy}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></xdr:spPr>` +
                '</xdr:pic><xdr:clientData/></xdr:twoCellAnchor>'
            )
            .join('') +
          '</xdr:wsDr>',
      },
      {
        name: 'xl/drawings/_rels/drawing1.xml.rels',
        content:
          '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
          '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' +
          embeddedPics
            .map(
              (pic) =>
                `<Relationship Id="${pic.rId}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/${pic.mediaFileName}"/>`
            )
            .join('') +
          '</Relationships>',
      },
      ...embeddedPics.map((pic) => ({
        name: `xl/media/${pic.mediaFileName}`,
        content: pic.bytes,
      }))
    );
  }

  return buildStoredZip(entries);
}

export function buildExpenseReportExcelFile(
  report = {},
  signatureDataUrl = '',
  authorization = null
) {
  const bytes = buildExpenseReportWorkbookUint8Array(report, signatureDataUrl, authorization);
  const effectiveAuth =
    authorization || (signatureDataUrl && typeof signatureDataUrl === 'object' ? signatureDataUrl : null);
  const fileName = defaultExpenseReportFileName(report, effectiveAuth);
  const mime = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';
  const blob = new Blob([bytes], { type: mime });
  const file = typeof File !== 'undefined' ? new File([blob], fileName, { type: mime }) : null;
  return { bytes, fileName, mime, blob, file };
}

export async function downloadExpenseReportExcel(
  report = {},
  signatureDataUrl = '',
  { preferShare = false, authorization = null, extraFiles = [], shareTitle = '', shareText = '' } = {}
) {
  const { fileName, blob, file: excelFile } = buildExpenseReportExcelFile(
    report,
    signatureDataUrl,
    authorization
  );
  const allShareFiles = [excelFile, ...(Array.isArray(extraFiles) ? extraFiles : [])].filter(Boolean);

  if (preferShare) {
    try {
      if (typeof navigator !== 'undefined' && navigator.canShare && allShareFiles.length > 0) {
        if (navigator.canShare({ files: allShareFiles })) {
          const sharePayload = { files: allShareFiles, title: shareTitle || fileName };
          if (shareText) sharePayload.text = shareText;
          await navigator.share(sharePayload);
          return { fileName, shared: true, sharedFilesCount: allShareFiles.length };
        }
      }
    } catch (err) {
      if (err?.name === 'AbortError') return { fileName, shared: false, cancelled: true };
    }
  }

  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 4000);
  return { fileName, shared: false, sharedFilesCount: 0 };
}
