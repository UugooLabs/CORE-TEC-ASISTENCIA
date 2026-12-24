import {
  EXPENSE_ADVANCE_STATUS_LABELS,
  formatClpCurrency,
  formatIsoDateToDashDdMmYyyy,
} from './models.js';
import { decodePngDataUrlToBytes } from './expense-report-excel.js';
import {
  buildStoredZip,
  cellRef,
  escapeXml,
  inlineStrCell,
} from './xlsx-exporter.js';

const S_DEFAULT = 0;
const S_TITLE_BANNER = 1;
const S_INSTRUCTION = 2;
const S_HEADER_LABEL = 3;
const S_INPUT_TEXT = 4;
const S_INPUT_CLP = 5;
const S_SECTION_TITLE = 6;
const S_SIGN_HEADER = 7;
const S_SIGN_BOX = 8;
const S_SIGN_LINE = 9;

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
  const folio = String(advance.id || 'Anticipo').trim().slice(0, 10) || 'Anticipo';
  return `Solicitud_Anticipo_${workerSlug}_${folio}.xlsx`;
}

function buildAdvanceStylesXml() {
  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    '<numFmts count="1"><numFmt numFmtId="164" formatCode="&quot;$&quot;#,##0;-&quot;$&quot;#,##0;&quot;-&quot;"/></numFmts>' +
    '<fonts count="5">' +
    '<font><sz val="10"/><color rgb="FF1F2937"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="13"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>' +
    '<font><i/><sz val="9"/><color rgb="FF4B5563"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF111827"/><name val="Calibri"/></font>' +
    '</fonts>' +
    '<fills count="5">' +
    '<fill><patternFill patternType="none"/></fill>' +
    '<fill><patternFill patternType="gray125"/></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FF1B365D"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFD9E2EC"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFFFF9C4"/><bgColor indexed="64"/></patternFill></fill>' +
    '</fills>' +
    '<borders count="3">' +
    '<border><left/><right/><top/><bottom/><diagonal/></border>' +
    '<border><left style="thin"><color rgb="FF94A3B8"/></left><right style="thin"><color rgb="FF94A3B8"/></right><top style="thin"><color rgb="FF94A3B8"/></top><bottom style="thin"><color rgb="FF94A3B8"/></bottom><diagonal/></border>' +
    '<border><left style="thin"><color rgb="FF94A3B8"/></left><right style="thin"><color rgb="FF94A3B8"/></right><top style="medium"><color rgb="FF1B365D"/></top><bottom style="thin"><color rgb="FF94A3B8"/></bottom><diagonal/></border>' +
    '</borders>' +
    '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>' +
    '<cellXfs count="10">' +
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="0" xfId="0"/>' +
    '<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="3" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="0" fillId="4" borderId="1" xfId="0" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="0" borderId="0" xfId="0" applyFont="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="2" fillId="2" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>' +
    '<xf numFmtId="0" fontId="4" fillId="3" borderId="2" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '</cellXfs>' +
    '<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>' +
    '<dxfs count="0"/><tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>' +
    '</styleSheet>'
  );
}

export function buildExpenseAdvanceWorkbookUint8Array(advance = {}) {
  const reqBytes = decodePngDataUrlToBytes(advance.requesterSignatureDataUrl);
  const supBytes = decodePngDataUrlToBytes(advance.approverSignatureDataUrl);
  const finBytes = decodePngDataUrlToBytes(advance.financeSignatureDataUrl);

  const embeddedPics = [];
  if (reqBytes) {
    const idx = embeddedPics.length + 1;
    embeddedPics.push({ rId: `rId${idx}`, mediaFileName: `image${idx}.png`, picId: idx + 1, picName: 'FirmaSolicitante', fromCol0: 1, toCol0: 3, bytes: reqBytes });
  }
  if (supBytes) {
    const idx = embeddedPics.length + 1;
    embeddedPics.push({ rId: `rId${idx}`, mediaFileName: `image${idx}.png`, picId: idx + 1, picName: 'FirmaSupervisor', fromCol0: 3, toCol0: 5, bytes: supBytes });
  }
  if (finBytes) {
    const idx = embeddedPics.length + 1;
    embeddedPics.push({ rId: `rId${idx}`, mediaFileName: `image${idx}.png`, picId: idx + 1, picName: 'FirmaFinanzas', fromCol0: 5, toCol0: 7, bytes: finBytes });
  }
  const hasSig = embeddedPics.length > 0;

  const merges = [
    'A1:G1', 'A2:G2',
    'B4:D4', 'F4:G4', 'B5:D5', 'F5:G5', 'B6:D6', 'F6:G6', 'B7:D7', 'F7:G7', 'B8:G9',
    'A11:G11',
    'B12:C12', 'D12:E12', 'F12:G12',
    'B13:C15', 'D13:E15', 'F13:G15',
    'B16:C16', 'D16:E16', 'F16:G16',
    'A18:G18', 'B19:D19', 'F19:G19',
  ];

  const reqDateObj = new Date(advance.requestedAtMillis > 0 ? advance.requestedAtMillis : Date.now());
  const reqDateStr = `${String(reqDateObj.getDate()).padStart(2, '0')}-${String(reqDateObj.getMonth() + 1).padStart(2, '0')}-${reqDateObj.getFullYear()}`;
  const supDateStr = formatIsoDateToDashDdMmYyyy(advance.supervisorResolvedDateIso) || 'Pendiente';
  const finDateStr = formatIsoDateToDashDdMmYyyy(advance.financeResolvedDateIso) || 'Pendiente';
  const accDateStr = formatIsoDateToDashDdMmYyyy(advance.accountingResolvedDateIso) || 'Pendiente';
  const statusLabel = EXPENSE_ADVANCE_STATUS_LABELS[advance.status] || advance.status || 'Pendiente';
  const rutRole = [advance.requesterRut, advance.requesterRole].filter(Boolean).join(' · ') || '—';

  const rows = [];
  rows.push(`<row r="1" ht="30" customHeight="1">${inlineStrCell(1, 1, 'CORE-TEC · SOLICITUD DE ANTICIPO DE GASTOS', S_TITLE_BANNER)}</row>`);
  rows.push(`<row r="2" ht="20" customHeight="1">${inlineStrCell(1, 2, 'Documento oficial de flujo secuencial: Trabajador → Supervisor → Jefatura de Finanzas → Jefatura de Contabilidad.', S_INSTRUCTION)}</row>`);
  rows.push('<row r="3" ht="10" customHeight="1"/>');

  rows.push(
    `<row r="4" ht="22" customHeight="1">${inlineStrCell(1, 4, 'Folio Solicitud', S_HEADER_LABEL)}${inlineStrCell(2, 4, advance.id || 'SIN FOLIO', S_INPUT_TEXT)}${emptyStyledCell(3, 4, S_INPUT_TEXT)}${emptyStyledCell(4, 4, S_INPUT_TEXT)}${inlineStrCell(5, 4, 'Fecha Solicitud', S_HEADER_LABEL)}${inlineStrCell(6, 4, reqDateStr, S_INPUT_TEXT)}${emptyStyledCell(7, 4, S_INPUT_TEXT)}</row>`
  );
  rows.push(
    `<row r="5" ht="22" customHeight="1">${inlineStrCell(1, 5, 'Trabajador', S_HEADER_LABEL)}${inlineStrCell(2, 5, advance.requesterName || advance.requesterEmail || '—', S_INPUT_TEXT)}${emptyStyledCell(3, 5, S_INPUT_TEXT)}${emptyStyledCell(4, 5, S_INPUT_TEXT)}${inlineStrCell(5, 5, 'RUT / Cargo', S_HEADER_LABEL)}${inlineStrCell(6, 5, rutRole, S_INPUT_TEXT)}${emptyStyledCell(7, 5, S_INPUT_TEXT)}</row>`
  );
  rows.push(
    `<row r="6" ht="22" customHeight="1">${inlineStrCell(1, 6, 'Correo Trabajador', S_HEADER_LABEL)}${inlineStrCell(2, 6, advance.requesterEmail || '', S_INPUT_TEXT)}${emptyStyledCell(3, 6, S_INPUT_TEXT)}${emptyStyledCell(4, 6, S_INPUT_TEXT)}${inlineStrCell(5, 6, 'Proyecto', S_HEADER_LABEL)}${inlineStrCell(6, 6, advance.projectName || 'General / Sin proyecto', S_INPUT_TEXT)}${emptyStyledCell(7, 6, S_INPUT_TEXT)}</row>`
  );
  rows.push(
    `<row r="7" ht="24" customHeight="1">${inlineStrCell(1, 7, 'Monto Solicitado', S_HEADER_LABEL)}${clpCell(2, 7, advance.amount, S_INPUT_CLP)}${emptyStyledCell(3, 7, S_INPUT_CLP)}${emptyStyledCell(4, 7, S_INPUT_CLP)}${inlineStrCell(5, 7, 'Estado Flujo', S_HEADER_LABEL)}${inlineStrCell(6, 7, statusLabel, S_INPUT_TEXT)}${emptyStyledCell(7, 7, S_INPUT_TEXT)}</row>`
  );
  rows.push(
    `<row r="8" ht="24" customHeight="1">${inlineStrCell(1, 8, 'Motivo del Anticipo', S_HEADER_LABEL)}${inlineStrCell(2, 8, advance.reason || '', S_INPUT_TEXT)}${[3, 4, 5, 6, 7].map((c) => emptyStyledCell(c, 8, S_INPUT_TEXT)).join('')}</row>`
  );
  rows.push(
    `<row r="9" ht="24" customHeight="1">${emptyStyledCell(1, 9, S_HEADER_LABEL)}${[2, 3, 4, 5, 6, 7].map((c) => emptyStyledCell(c, 9, S_INPUT_TEXT)).join('')}</row>`
  );
  rows.push('<row r="10" ht="10" customHeight="1"/>');
  rows.push(`<row r="11" ht="22" customHeight="1">${inlineStrCell(1, 11, 'CADENA DE FIRMAS Y AUTORIZACIONES', S_SECTION_TITLE)}</row>`);
  rows.push(
    `<row r="12" ht="22" customHeight="1">${emptyStyledCell(1, 12, S_DEFAULT)}${inlineStrCell(2, 12, '1. Firma Solicitante', S_SIGN_HEADER)}${emptyStyledCell(3, 12, S_SIGN_HEADER)}${inlineStrCell(4, 12, '2. V°B° Supervisor / Superior', S_SIGN_HEADER)}${emptyStyledCell(5, 12, S_SIGN_HEADER)}${inlineStrCell(6, 12, '3. Autorización Jefatura Finanzas', S_SIGN_HEADER)}${emptyStyledCell(7, 12, S_SIGN_HEADER)}</row>`
  );
  for (let r = 13; r <= 15; r += 1) {
    rows.push(`<row r="${r}" ht="24" customHeight="1">${emptyStyledCell(1, r, S_DEFAULT)}${[2, 3, 4, 5, 6, 7].map((c) => emptyStyledCell(c, r, S_SIGN_BOX)).join('')}</row>`);
  }
  rows.push(
    `<row r="16" ht="30" customHeight="1">${emptyStyledCell(1, 16, S_DEFAULT)}${inlineStrCell(2, 16, `${advance.requesterName || advance.requesterEmail}\nFecha: ${reqDateStr}`, S_SIGN_LINE)}${emptyStyledCell(3, 16, S_SIGN_LINE)}${inlineStrCell(4, 16, `${advance.approverName || advance.approverEmail}\nFecha: ${supDateStr}`, S_SIGN_LINE)}${emptyStyledCell(5, 16, S_SIGN_LINE)}${inlineStrCell(6, 16, `${advance.financeHeadName || advance.financeHeadEmail || 'Jefatura Finanzas'}\nFecha: ${finDateStr}`, S_SIGN_LINE)}${emptyStyledCell(7, 16, S_SIGN_LINE)}</row>`
  );
  rows.push('<row r="17" ht="10" customHeight="1"/>');
  rows.push(`<row r="18" ht="22" customHeight="1">${inlineStrCell(1, 18, 'RESOLUCIÓN CONTABILIDAD Y BILLETERA', S_SECTION_TITLE)}</row>`);
  const accActor = advance.accountingHeadName || advance.accountingHeadEmail || 'Jefatura Contabilidad';
  const creditLabel = advance.walletCredited ? `ACREDITADO (+${formatClpCurrency(advance.amount)})` : 'Pendiente de acreditación';
  rows.push(
    `<row r="19" ht="24" customHeight="1">${inlineStrCell(1, 19, 'Contabilidad', S_HEADER_LABEL)}${inlineStrCell(2, 19, `${accActor} (${accDateStr})`, S_INPUT_TEXT)}${emptyStyledCell(3, 19, S_INPUT_TEXT)}${emptyStyledCell(4, 19, S_INPUT_TEXT)}${inlineStrCell(5, 19, 'Abono Billetera', S_HEADER_LABEL)}${inlineStrCell(6, 19, creditLabel, S_INPUT_TEXT)}${emptyStyledCell(7, 19, S_INPUT_TEXT)}</row>`
  );
  if (advance.rejectionComment) {
    merges.push('B20:G20');
    rows.push(
      `<row r="20" ht="26" customHeight="1">${inlineStrCell(1, 20, 'Observación / Rechazo', S_HEADER_LABEL)}${inlineStrCell(2, 20, `${advance.rejectedByName || ''}: ${advance.rejectionComment}`, S_INPUT_TEXT)}${[3, 4, 5, 6, 7].map((c) => emptyStyledCell(c, 20, S_INPUT_TEXT)).join('')}</row>`
    );
  }

  const sheetXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships">' +
    '<sheetPr><pageSetUpPr fitToPage="1"/></sheetPr><sheetViews><sheetView workbookViewId="0"/></sheetViews><sheetFormatPr defaultRowHeight="20"/>' +
    '<cols><col min="1" max="1" width="22" customWidth="1"/><col min="2" max="2" width="18" customWidth="1"/><col min="3" max="3" width="18" customWidth="1"/><col min="4" max="4" width="18" customWidth="1"/><col min="5" max="5" width="20" customWidth="1"/><col min="6" max="6" width="18" customWidth="1"/><col min="7" max="7" width="18" customWidth="1"/></cols>' +
    `<sheetData>${rows.join('')}</sheetData>` +
    `<mergeCells count="${merges.length}">${merges.map((m) => `<mergeCell ref="${m}"/>`).join('')}</mergeCells>` +
    '<pageMargins left="0.4" right="0.4" top="0.5" bottom="0.5" header="0.2" footer="0.2"/><pageSetup paperSize="9" orientation="portrait" fitToWidth="1" fitToHeight="0"/>' +
    (hasSig ? '<drawing r:id="rId1"/>' : '') +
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
        (hasSig ? '<Default Extension="png" ContentType="image/png"/>' : '') +
        '<Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-officedocument.core-properties+xml"/>' +
        '<Override PartName="/docProps/app.xml" ContentType="application/vnd.openxmlformats-officedocument.extended-properties+xml"/>' +
        '<Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/>' +
        '<Override PartName="/xl/styles.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml"/>' +
        '<Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/>' +
        (hasSig ? '<Override PartName="/xl/drawings/drawing1.xml" ContentType="application/vnd.openxmlformats-officedocument.drawing+xml"/>' : '') +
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
        `<dc:creator>Avance WTG</dc:creator><cp:lastModifiedBy>Avance WTG</cp:lastModifiedBy><dcterms:created xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:created><dcterms:modified xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:modified></cp:coreProperties>`,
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

  if (hasSig) {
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
                `<xdr:from><xdr:col>${pic.fromCol0}</xdr:col><xdr:colOff>95250</xdr:colOff><xdr:row>12</xdr:row><xdr:rowOff>19050</xdr:rowOff></xdr:from>` +
                `<xdr:to><xdr:col>${pic.toCol0}</xdr:col><xdr:colOff>0</xdr:colOff><xdr:row>15</xdr:row><xdr:rowOff>0</xdr:rowOff></xdr:to>` +
                `<xdr:pic><xdr:nvPicPr><xdr:cNvPr id="${pic.picId}" name="${pic.picName}"/><xdr:cNvPicPr><a:picLocks noChangeAspect="1"/></xdr:cNvPicPr></xdr:nvPicPr><xdr:blipFill><a:blip r:embed="${pic.rId}"/><a:stretch><a:fillRect/></a:stretch></xdr:blipFill><xdr:spPr><a:xfrm><a:off x="0" y="0"/><a:ext cx="1905000" cy="685800"/></a:xfrm><a:prstGeom prst="rect"><a:avLst/></a:prstGeom></xdr:spPr></xdr:pic><xdr:clientData/></xdr:twoCellAnchor>`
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
