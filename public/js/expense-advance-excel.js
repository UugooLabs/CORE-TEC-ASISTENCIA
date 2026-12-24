import {
  EXPENSE_ADVANCE_STATUS_LABELS,
  formatClpCurrency,
  formatIsoDateToDashDdMmYyyy,
} from './models.js';
import { decodePngDataUrlToBytes } from './expense-report-excel.js';
import { CORETEC_LOGO_PNG_DATA_URL } from './coretec-logo-png.js';
import {
  buildStoredZip,
  cellRef,
  inlineStrCell,
} from './xlsx-exporter.js';

// Style indices matching CORE-TEC ADM-FO-04 v02 Corporate Green design
const S_DEFAULT = 0;
const S_LOGO_BOX = 1;
const S_TITLE_GREEN = 2;
const S_DOC_META_BOX = 3;
const S_INSTRUCTION = 4;
const S_HEADER_LABEL = 5;
const S_INPUT_TEXT = 6;
const S_INPUT_CLP = 7;
const S_FOLIO_NUM = 8;
const S_SECTION_TITLE = 9;
const S_TABLE_HEADER = 10;
const S_TABLE_HEADER_LEFT = 11;
const S_SIGN_BOX = 12;
const S_SIGN_LINE = 13;
const S_RESULT_TEXT = 14;
const S_RESULT_OK = 15;
const S_FOOTER = 16;

function emptyStyledCell(col, row, style) {
  return `<c r="${cellRef(col, row)}" s="${style}"/>`;
}

function clpCell(col, row, value, style) {
  const n = Number(value);
  const safe = Number.isFinite(n) ? Math.round(n) : 0;
  return `<c r="${cellRef(col, row)}" s="${style}"><v>${safe}</v></c>`;
}

export function defaultExpenseAdvanceFileName(advance = {}) {
  const workerSlug = String(advance.requesterName || advance.requesterEmail?.split('@')?.[0] || 'Trabajador')
    .trim()
    .replace(/[^A-Za-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, 24) || 'Trabajador';
  const folio = String(advance.id || 'Anticipo')
    .trim()
    .replace(/[^A-Za-z0-9-]+/g, '')
    .slice(0, 14) || 'Anticipo';
  return `ADM-FO-06_Anticipo_${workerSlug}_${folio}.xlsx`;
}

function buildAdvanceStylesXml() {
  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    '<numFmts count="1"><numFmt numFmtId="164" formatCode="&quot;$&quot;#,##0;-&quot;$&quot;#,##0;&quot;-&quot;"/></numFmts>' +
    '<fonts count="9">' +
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
    // 6: bold blue folio / amount 10.5
    '<font><b/><sz val="10.5"/><color rgb="FF0B3D91"/><name val="Calibri"/></font>' +
    // 7: green status bold 10
    '<font><b/><sz val="10"/><color rgb="FF2E6B3E"/><name val="Calibri"/></font>' +
    // 8: metadata box dark 8.5
    '<font><sz val="8.5"/><color rgb="FF1F2937"/><name val="Calibri"/></font>' +
    '</fonts>' +
    '<fills count="5">' +
    '<fill><patternFill patternType="none"/></fill>' +
    '<fill><patternFill patternType="gray125"/></fill>' +
    // 2: CORE-TEC Corporate Forest Green
    '<fill><patternFill patternType="solid"><fgColor rgb="FF2E6B3E"/><bgColor indexed="64"/></patternFill></fill>' +
    // 3: Soft Mint Green labels
    '<fill><patternFill patternType="solid"><fgColor rgb="FFE2EFDA"/><bgColor indexed="64"/></patternFill></fill>' +
    // 4: Soft Yellow editable inputs
    '<fill><patternFill patternType="solid"><fgColor rgb="FFFFF9C4"/><bgColor indexed="64"/></patternFill></fill>' +
    '</fills>' +
    '<borders count="3">' +
    '<border><left/><right/><top/><bottom/><diagonal/></border>' +
    // 1: thin slate/gray gridline
    '<border><left style="thin"><color rgb="FF9CA3AF"/></left><right style="thin"><color rgb="FF9CA3AF"/></right><top style="thin"><color rgb="FF9CA3AF"/></top><bottom style="thin"><color rgb="FF9CA3AF"/></bottom><diagonal/></border>' +
    // 2: signature medium top green line
    '<border><left style="thin"><color rgb="FF9CA3AF"/></left><right style="thin"><color rgb="FF9CA3AF"/></right><top style="medium"><color rgb="FF2E6B3E"/></top><bottom style="thin"><color rgb="FF9CA3AF"/></bottom><diagonal/></border>' +
    '</borders>' +
    '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>' +
    '<cellXfs count="17">' +
    // 0: S_DEFAULT
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>' +
    // 1: S_LOGO_BOX
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    // 2: S_TITLE_GREEN
    '<xf numFmtId="0" fontId="1" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    // 3: S_DOC_META_BOX
    '<xf numFmtId="0" fontId="8" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 4: S_INSTRUCTION
    '<xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 5: S_HEADER_LABEL (Mint)
    '<xf numFmtId="0" fontId="4" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 6: S_INPUT_TEXT (Yellow + Blue)
    '<xf numFmtId="0" fontId="5" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 7: S_INPUT_CLP (Yellow + Bold Blue CLP)
    '<xf numFmtId="164" fontId="6" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    // 8: S_FOLIO_NUM (Yellow + Bold Blue)
    '<xf numFmtId="0" fontId="6" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    // 9: S_SECTION_TITLE
    '<xf numFmtId="0" fontId="4" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    // 10: S_TABLE_HEADER (Forest Green centered)
    '<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    // 11: S_TABLE_HEADER_LEFT (Forest Green left)
    '<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    // 12: S_SIGN_BOX
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>' +
    // 13: S_SIGN_LINE (Mint + Green medium top border)
    '<xf numFmtId="0" fontId="4" fillId="3" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    // 14: S_RESULT_TEXT (White bordered)
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 15: S_RESULT_OK (Mint + Green bold)
    '<xf numFmtId="0" fontId="7" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    // 16: S_FOOTER
    '<xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    '</cellXfs>' +
    '<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>' +
    '<dxfs count="0"/><tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>' +
    '</styleSheet>'
  );
}

export function buildExpenseAdvanceWorkbookUint8Array(advance = {}) {
  const logoBytes = decodePngDataUrlToBytes(CORETEC_LOGO_PNG_DATA_URL);
  const reqBytes = decodePngDataUrlToBytes(advance.requesterSignatureDataUrl);
  const supBytes = decodePngDataUrlToBytes(advance.approverSignatureDataUrl);
  const finBytes = decodePngDataUrlToBytes(advance.financeSignatureDataUrl);

  const embeddedPics = [];
  if (logoBytes) {
    const idx = embeddedPics.length + 1;
    embeddedPics.push({
      rId: `rId${idx}`,
      mediaFileName: `image${idx}.png`,
      picId: idx + 1,
      picName: 'LogoCoreTec',
      fromCol0: 0,
      fromColOff: 380000,
      fromRow0: 0,
      fromRowOff: 38100,
      toCol0: 0,
      toColOff: 1000000,
      toRow0: 0,
      toRowOff: 546100,
      extCx: 620000,
      extCy: 508000,
      bytes: logoBytes,
    });
  }
  if (reqBytes) {
    const idx = embeddedPics.length + 1;
    embeddedPics.push({
      rId: `rId${idx}`,
      mediaFileName: `image${idx}.png`,
      picId: idx + 1,
      picName: 'FirmaSolicitante',
      fromCol0: 0,
      fromColOff: 114300,
      fromRow0: 12,
      fromRowOff: 19050,
      toCol0: 2,
      toColOff: 0,
      toRow0: 15,
      toRowOff: 0,
      extCx: 1905000,
      extCy: 685800,
      bytes: reqBytes,
    });
  }
  if (supBytes) {
    const idx = embeddedPics.length + 1;
    embeddedPics.push({
      rId: `rId${idx}`,
      mediaFileName: `image${idx}.png`,
      picId: idx + 1,
      picName: 'FirmaSupervisor',
      fromCol0: 2,
      fromColOff: 114300,
      fromRow0: 12,
      fromRowOff: 19050,
      toCol0: 5,
      toColOff: 0,
      toRow0: 15,
      toRowOff: 0,
      extCx: 1905000,
      extCy: 685800,
      bytes: supBytes,
    });
  }
  if (finBytes) {
    const idx = embeddedPics.length + 1;
    embeddedPics.push({
      rId: `rId${idx}`,
      mediaFileName: `image${idx}.png`,
      picId: idx + 1,
      picName: 'FirmaFinanzas',
      fromCol0: 5,
      fromColOff: 114300,
      fromRow0: 12,
      fromRowOff: 19050,
      toCol0: 7,
      toColOff: 0,
      toRow0: 15,
      toRowOff: 0,
      extCx: 1905000,
      extCy: 685800,
      bytes: finBytes,
    });
  }
  const hasDrawing = embeddedPics.length > 0;

  const merges = [
    'B1:E1', 'F1:G1',
    'A2:G2',
    'B4:D4', 'F4:G4',
    'B5:D5', 'F5:G5',
    'B6:D6', 'F6:G6',
    'B7:D7', 'F7:G7',
    'A8:A9', 'B8:G9',
    'A11:G11',
    'A12:B12', 'C12:E12', 'F12:G12',
    'A13:B15', 'C13:E15', 'F13:G15',
    'A16:B16', 'C16:E16', 'F16:G16',
    'A18:G18',
    'B19:D19', 'F19:G19',
    'A20:G20',
  ];

  const reqDateObj = new Date(advance.requestedAtMillis > 0 ? advance.requestedAtMillis : Date.now());
  const reqDateStr = `${String(reqDateObj.getDate()).padStart(2, '0')}-${String(reqDateObj.getMonth() + 1).padStart(2, '0')}-${reqDateObj.getFullYear()}`;
  const supDateStr = formatIsoDateToDashDdMmYyyy(advance.supervisorResolvedDateIso) || 'Pendiente';
  const finDateStr = formatIsoDateToDashDdMmYyyy(advance.financeResolvedDateIso) || 'Pendiente';
  const accDateStr = formatIsoDateToDashDdMmYyyy(advance.accountingResolvedDateIso) || 'Pendiente';
  const statusLabel = EXPENSE_ADVANCE_STATUS_LABELS[advance.status] || advance.status || 'Pendiente';
  const rutRole = [advance.requesterRut, advance.requesterRole].filter(Boolean).join(' · ') || '—';
  const isRejected = String(advance.status || '').toUpperCase() === 'RECHAZADA';
  const isCredited = Boolean(advance.walletCredited) || String(advance.status || '').toUpperCase() === 'APROBADA_Y_ACREDITADA';
  const statusChecks = isCredited
    ? '☑ Aprobada y acreditada   ☐ En revisión   ☐ Rechazada'
    : isRejected
      ? '☐ Aprobada y acreditada   ☐ En revisión   ☑ Rechazada'
      : '☐ Aprobada y acreditada   ☑ En revisión   ☐ Rechazada';

  const rows = [];
  // Row 1: 3-box CORE-TEC corporate header
  rows.push(
    '<row r="1" ht="46" customHeight="1">' +
      emptyStyledCell(1, 1, S_LOGO_BOX) +
      inlineStrCell(2, 1, 'SOLICITUD DE ANTICIPO DE GASTOS', S_TITLE_GREEN) +
      emptyStyledCell(3, 1, S_TITLE_GREEN) +
      emptyStyledCell(4, 1, S_TITLE_GREEN) +
      emptyStyledCell(5, 1, S_TITLE_GREEN) +
      inlineStrCell(6, 1, 'Versión: 02\nCódigo: ADM-FO-06\nClasificación: Reservado', S_DOC_META_BOX) +
      emptyStyledCell(7, 1, S_DOC_META_BOX) +
      '</row>'
  );
  // Row 2: Instruction bar
  rows.push(
    `<row r="2" ht="24" customHeight="1">${inlineStrCell(1, 2, 'Complete los datos del anticipo (celdas amarillas, texto azul). Flujo secuencial CORE-TEC: Trabajador → Supervisor → Jefatura de Finanzas → Jefatura de Contabilidad (ADM-PR-02).', S_INSTRUCTION)}</row>`
  );
  rows.push('<row r="3" ht="8" customHeight="1"/>');

  // Rows 4-9: Solicitud metadata table
  rows.push(
    `<row r="4" ht="22" customHeight="1">${inlineStrCell(1, 4, 'Folio de solicitud', S_HEADER_LABEL)}${inlineStrCell(2, 4, advance.id || 'SIN FOLIO', S_FOLIO_NUM)}${emptyStyledCell(3, 4, S_FOLIO_NUM)}${emptyStyledCell(4, 4, S_FOLIO_NUM)}${inlineStrCell(5, 4, 'Fecha de solicitud', S_HEADER_LABEL)}${inlineStrCell(6, 4, reqDateStr, S_INPUT_TEXT)}${emptyStyledCell(7, 4, S_INPUT_TEXT)}</row>`
  );
  rows.push(
    `<row r="5" ht="22" customHeight="1">${inlineStrCell(1, 5, 'Nombre del trabajador', S_HEADER_LABEL)}${inlineStrCell(2, 5, advance.requesterName || advance.requesterEmail || '—', S_INPUT_TEXT)}${emptyStyledCell(3, 5, S_INPUT_TEXT)}${emptyStyledCell(4, 5, S_INPUT_TEXT)}${inlineStrCell(5, 5, 'RUT / Cargo', S_HEADER_LABEL)}${inlineStrCell(6, 5, rutRole, S_INPUT_TEXT)}${emptyStyledCell(7, 5, S_INPUT_TEXT)}</row>`
  );
  rows.push(
    `<row r="6" ht="22" customHeight="1">${inlineStrCell(1, 6, 'Correo del trabajador', S_HEADER_LABEL)}${inlineStrCell(2, 6, advance.requesterEmail || '', S_INPUT_TEXT)}${emptyStyledCell(3, 6, S_INPUT_TEXT)}${emptyStyledCell(4, 6, S_INPUT_TEXT)}${inlineStrCell(5, 6, 'Proyecto / Centro de costo', S_HEADER_LABEL)}${inlineStrCell(6, 6, advance.projectName || 'General / Sin proyecto', S_INPUT_TEXT)}${emptyStyledCell(7, 6, S_INPUT_TEXT)}</row>`
  );
  rows.push(
    `<row r="7" ht="24" customHeight="1">${inlineStrCell(1, 7, 'Monto solicitado ($)', S_HEADER_LABEL)}${clpCell(2, 7, advance.amount, S_INPUT_CLP)}${emptyStyledCell(3, 7, S_INPUT_CLP)}${emptyStyledCell(4, 7, S_INPUT_CLP)}${inlineStrCell(5, 7, 'Estado del flujo', S_HEADER_LABEL)}${inlineStrCell(6, 7, statusLabel, S_INPUT_TEXT)}${emptyStyledCell(7, 7, S_INPUT_TEXT)}</row>`
  );
  rows.push(
    `<row r="8" ht="24" customHeight="1">${inlineStrCell(1, 8, 'Motivo del anticipo', S_HEADER_LABEL)}${inlineStrCell(2, 8, advance.reason || '', S_INPUT_TEXT)}${[3, 4, 5, 6, 7].map((c) => emptyStyledCell(c, 8, S_INPUT_TEXT)).join('')}</row>`
  );
  rows.push(
    `<row r="9" ht="24" customHeight="1">${emptyStyledCell(1, 9, S_HEADER_LABEL)}${[2, 3, 4, 5, 6, 7].map((c) => emptyStyledCell(c, 9, S_INPUT_TEXT)).join('')}</row>`
  );
  rows.push('<row r="10" ht="10" customHeight="1"/>');

  // Rows 11-16: Cadena de firmas
  rows.push(`<row r="11" ht="20" customHeight="1">${inlineStrCell(1, 11, 'CADENA DE FIRMAS Y AUTORIZACIONES', S_SECTION_TITLE)}</row>`);
  rows.push(
    `<row r="12" ht="22" customHeight="1">${inlineStrCell(1, 12, '1. Firma del trabajador', S_TABLE_HEADER)}${emptyStyledCell(2, 12, S_TABLE_HEADER)}${inlineStrCell(3, 12, '2. V°B° Supervisor del proyecto', S_TABLE_HEADER)}${emptyStyledCell(4, 12, S_TABLE_HEADER)}${emptyStyledCell(5, 12, S_TABLE_HEADER)}${inlineStrCell(6, 12, '3. Autorización Jefatura Finanzas', S_TABLE_HEADER)}${emptyStyledCell(7, 12, S_TABLE_HEADER)}</row>`
  );
  for (let r = 13; r <= 15; r += 1) {
    rows.push(`<row r="${r}" ht="24" customHeight="1">${[1, 2, 3, 4, 5, 6, 7].map((c) => emptyStyledCell(c, r, S_SIGN_BOX)).join('')}</row>`);
  }
  rows.push(
    `<row r="16" ht="30" customHeight="1">${inlineStrCell(1, 16, `${advance.requesterName || advance.requesterEmail}\nFecha: ${reqDateStr}`, S_SIGN_LINE)}${emptyStyledCell(2, 16, S_SIGN_LINE)}${inlineStrCell(3, 16, `${advance.approverName || advance.approverEmail || 'Supervisor'}\nFecha: ${supDateStr}`, S_SIGN_LINE)}${emptyStyledCell(4, 16, S_SIGN_LINE)}${emptyStyledCell(5, 16, S_SIGN_LINE)}${inlineStrCell(6, 16, `${advance.financeHeadName || advance.financeHeadEmail || 'Jefatura Finanzas'}\nFecha: ${finDateStr}`, S_SIGN_LINE)}${emptyStyledCell(7, 16, S_SIGN_LINE)}</row>`
  );
  rows.push('<row r="17" ht="10" customHeight="1"/>');

  // Rows 18-20: Resolución Contabilidad y Billetera
  rows.push(
    `<row r="18" ht="22" customHeight="1">${inlineStrCell(1, 18, 'RESOLUCIÓN CONTABILIDAD Y BILLETERA', S_TABLE_HEADER_LEFT)}${[2, 3, 4, 5, 6, 7].map((c) => emptyStyledCell(c, 18, S_TABLE_HEADER_LEFT)).join('')}</row>`
  );
  const accActor = advance.accountingHeadName || advance.accountingHeadEmail || 'Jefatura Contabilidad';
  const creditLabel = isCredited ? `✔ ACREDITADO (+${formatClpCurrency(advance.amount)})` : 'Pendiente de acreditación';
  const creditStyle = isCredited ? S_RESULT_OK : S_RESULT_TEXT;
  rows.push(
    `<row r="19" ht="24" customHeight="1">${inlineStrCell(1, 19, 'Recepción Contabilidad', S_HEADER_LABEL)}${inlineStrCell(2, 19, `${accActor} (${accDateStr})`, S_RESULT_TEXT)}${emptyStyledCell(3, 19, S_RESULT_TEXT)}${emptyStyledCell(4, 19, S_RESULT_TEXT)}${inlineStrCell(5, 19, 'Abono Billetera', S_HEADER_LABEL)}${inlineStrCell(6, 19, creditLabel, creditStyle)}${emptyStyledCell(7, 19, creditStyle)}</row>`
  );
  rows.push(
    `<row r="20" ht="20" customHeight="1">${inlineStrCell(1, 20, `Fecha recepción Contabilidad: ${accDateStr === 'Pendiente' ? '____ / ____ / ________' : accDateStr}     Estado: ${statusChecks}`, S_FOOTER)}</row>`
  );
  if (advance.rejectionComment) {
    merges.push('B21:G21');
    rows.push(
      `<row r="21" ht="26" customHeight="1">${inlineStrCell(1, 21, 'Observación / Rechazo', S_HEADER_LABEL)}${inlineStrCell(2, 21, `${advance.rejectedByName || ''}: ${advance.rejectionComment}`, S_INPUT_TEXT)}${[3, 4, 5, 6, 7].map((c) => emptyStyledCell(c, 21, S_INPUT_TEXT)).join('')}</row>`
    );
  }

  const sheetXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">' +
    '<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr><sheetViews><sheetView workbookViewId="0"/></sheetViews><sheetFormatPr defaultRowHeight="20"/>' +
    '<cols><col min="1" max="1" width="22" customWidth="1"/><col min="2" max="2" width="20" customWidth="1"/><col min="3" max="3" width="15" customWidth="1"/><col min="4" max="4" width="15" customWidth="1"/><col min="5" max="5" width="20" customWidth="1"/><col min="6" max="6" width="20" customWidth="1"/><col min="7" max="7" width="20" customWidth="1"/></cols>' +
    `<sheetData>${rows.join('')}</sheetData>` +
    `<mergeCells count="${merges.length}">${merges.map((m) => `<mergeCell ref="${m}"/>`).join('')}</mergeCells>` +
    '<pageMargins left="0.4" right="0.4" top="0.55" bottom="0.55" header="0.25" footer="0.25"/><pageSetup paperSize="9" orientation="portrait" fitToWidth="1" fitToHeight="0"/>' +
    '<headerFooter>' +
    '<oddHeader>&amp;LADM-FO-06 Solicitud de Anticipo de Gastos · Versión 02&amp;RClasificación: Reservado</oddHeader>' +
    '<oddFooter>&amp;LCORE-TEC: Precision. Safety. Wind Performance.&amp;Cwww.core-tec.cl&amp;RPágina &amp;P de &amp;N</oddFooter>' +
    '</headerFooter>' +
    (hasDrawing ? '<drawing r:id="rId1"/>' : '') +
    '</worksheet>';

  const isoNow = new Date().toISOString().replace(/\.\d{3}Z$/, 'Z');
  const entries = [
    {
      name: '[Content_Types].xml',
      content:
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
        '</Types>',
    },
    {
      name: '_rels/.rels',
      content:
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' +
        '<Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/>' +
        '<Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/>' +
        '<Relationship Id="rId3" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties" Target="docProps/app.xml"/>' +
        '</Relationships>',
    },
    {
      name: 'docProps/core.xml',
      content:
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
        '<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">' +
        `<dc:creator>CORE-TEC · Avance WTG</dc:creator><cp:lastModifiedBy>CORE-TEC · Avance WTG</cp:lastModifiedBy><dcterms:created xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:created><dcterms:modified xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:modified></cp:coreProperties>`,
    },
    {
      name: 'docProps/app.xml',
      content:
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
        '<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">' +
        '<Application>Microsoft Excel</Application><DocSecurity>0</DocSecurity><ScaleCrop>false</ScaleCrop><HeadingPairs><vt:vector size="2" baseType="variant"><vt:variant><vt:lpstr>Hojas de cálculo</vt:lpstr></vt:variant><vt:variant><vt:i4>1</vt:i4></vt:variant></vt:vector></HeadingPairs><TitlesOfParts><vt:vector size="1" baseType="lpstr"><vt:lpstr>Solicitud de Anticipo</vt:lpstr></vt:vector></TitlesOfParts><LinksUpToDate>false</LinksUpToDate><SharedDoc>false</SharedDoc><HyperlinksChanged>false</HyperlinksChanged><AppVersion>16.0300</AppVersion></Properties>',
    },
    {
      name: 'xl/workbook.xml',
      content:
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
        '<workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><bookViews><workbookView xWindow="0" yWindow="0" windowWidth="28800" windowHeight="17400"/></bookViews><sheets><sheet name="Solicitud de Anticipo" sheetId="1" r:id="rId1"/></sheets><calcPr calcId="191029" fullCalcOnLoad="1"/></workbook>',
    },
    {
      name: 'xl/_rels/workbook.xml.rels',
      content:
        '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
        '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles" Target="styles.xml"/></Relationships>',
    },
    { name: 'xl/styles.xml', content: buildAdvanceStylesXml() },
    { name: 'xl/worksheets/sheet1.xml', content: sheetXml },
  ];

  if (hasDrawing) {
    entries.push(
      {
        name: 'xl/worksheets/_rels/sheet1.xml.rels',
        content:
          '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
          '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/drawing" Target="../drawings/drawing1.xml"/></Relationships>',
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
                `<xdr:pic><xdr:nvPicPr><xdr:cNvPr id="${pic.picId}" name="${pic.picName}"/><xdr:cNvPicPr><a:picLocks noChangeAspect="1"/></xdr:cNvPicPr></xdr:nvPicPr><xdr:blipFill><a:blip r:embed="${pic.rId}"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill><xdr:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="${pic.extCx}" cy="${pic.extCy}"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></xdr:spPr></xdr:pic><xdr:clientData/></xdr:twoCellAnchor>`
            )
            .join('') +
          '</xdr:wsDr>',
      },
      {
        name: 'xl/drawings/_rels/drawing1.xml.rels',
        content:
          '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
          '<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships">' +
          embeddedPics.map((pic) => `<Relationship Id="${pic.rId}" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/image" Target="../media/${pic.mediaFileName}"/>`).join('') +
          '</Relationships>',
      },
      ...embeddedPics.map((pic) => ({ name: `xl/media/${pic.mediaFileName}`, content: pic.bytes }))
    );
  }

  return buildStoredZip(entries);
}

export function buildExpenseAdvanceExcelFile(advance = {}) {
  const bytes = buildExpenseAdvanceWorkbookUint8Array(advance);
  const fileName = defaultExpenseAdvanceFileName(advance);
  const mime = 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet';
  const blob = new Blob([bytes], { type: mime });
  const file = typeof File !== 'undefined' ? new File([blob], fileName, { type: mime }) : null;
  return { bytes, fileName, mime, blob, file };
}

export function downloadExpenseAdvanceExcelBlob(advance = {}) {
  const { fileName, blob } = buildExpenseAdvanceExcelFile(advance);
  const url = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = url;
  a.download = fileName;
  document.body.appendChild(a);
  a.click();
  a.remove();
  setTimeout(() => URL.revokeObjectURL(url), 4000);
  return { fileName };
}
