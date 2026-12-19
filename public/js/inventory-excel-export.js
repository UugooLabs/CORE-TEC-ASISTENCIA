import {
  INVENTORY_CATEGORIES,
  evaluateInventoryItemAlerts,
  inventoryAreaMeta,
  inventoryCategoryMeta,
  inventoryConditionMeta,
  inventoryControlTypeMeta,
  inventoryMovementReasonLabel,
  inventoryUnitMeta,
  projectInventoryOriginMeta,
} from './models.js';
import {
  buildStoredZip,
  cellRef,
  escapeXml,
  inlineStrCell,
  integerCell,
  uniqueSheetName,
} from './xlsx-exporter.js';

const STYLE_BODY = 0;
const STYLE_BODY_WRAP = 1;
const STYLE_BODY_CENTER = 2;
const STYLE_BODY_NUM = 3;
const STYLE_TITLE_BANNER = 4;
const STYLE_SUBTITLE_BANNER = 5;
const STYLE_HEADER = 6;
const STYLE_KPI_LABEL = 7;
const STYLE_KPI_NUM = 8;
const STYLE_TOTAL_LABEL = 9;
const STYLE_TOTAL_NUM = 10;
const STYLE_GOOD_TEXT = 11;
const STYLE_GOOD_CENTER = 12;
const STYLE_GOOD_NUM = 13;
const STYLE_WARN_TEXT = 14;
const STYLE_WARN_CENTER = 15;
const STYLE_WARN_NUM = 16;
const STYLE_DANGER_CENTER = 17;
const STYLE_DANGER_TEXT = 18;
const STYLE_DANGER_NUM = 19;
const STYLE_INFO_TEXT = 20;
const STYLE_INFO_CENTER = 21;
const STYLE_INFO_NUM = 22;
const STYLE_SECTION_HDR = 23;

function colLetters(col) {
  let n = col;
  let out = '';
  while (n > 0) {
    const rem = (n - 1) % 26;
    out = String.fromCharCode(65 + rem) + out;
    n = Math.floor((n - 1) / 26);
  }
  return out;
}

function cleanNumCell(col, row, value, style = STYLE_BODY_NUM) {
  const n = Number(value);
  const safe = Number.isFinite(n) ? Math.max(0, n) : 0;
  const rounded = Math.round(safe * 100) / 100;
  return `<c r="${cellRef(col, row)}" s="${style}"><v>${rounded}</v></c>`;
}

function formulaQtyCell(col, row, formula, cached, style = STYLE_TOTAL_NUM) {
  const n = Number(cached);
  const safe = Number.isFinite(n) ? Math.max(0, n) : 0;
  const rounded = Math.round(safe * 100) / 100;
  return `<c r="${cellRef(col, row)}" s="${style}"><f>${escapeXml(formula)}</f><v>${rounded}</v></c>`;
}

function movMillis(mov) {
  if (mov?.createdAtMillis > 0) return Number(mov.createdAtMillis);
  if (mov?.createdAt?.toMillis) return mov.createdAt.toMillis();
  if (mov?.createdAt?.seconds) return Number(mov.createdAt.seconds) * 1000;
  return 0;
}

function fmtDateTime(millis) {
  if (!millis || millis <= 0) return '—';
  const d = new Date(millis);
  if (Number.isNaN(d.getTime())) return '—';
  const p = (v) => String(v).padStart(2, '0');
  return `${p(d.getDate())}/${p(d.getMonth() + 1)}/${d.getFullYear()} ${p(d.getHours())}:${p(d.getMinutes())}`;
}

function wrapWorksheet(rowsXml, colWidths, merges = [], freezeHeader = false, splitRow = 3, autoFilterRef = '') {
  const paneXml = freezeHeader && splitRow > 0
    ? `<pane ySplit="${splitRow}" topLeftCell="A${splitRow + 1}" activePane="bottomLeft" state="frozen"/>`
    : '';
  const colsXml = colWidths
    .map((w, i) => `<col min="${i + 1}" max="${i + 1}" width="${w}" customWidth="1"/>`)
    .join('');
  const afXml = autoFilterRef ? `<autoFilter ref="${autoFilterRef}"/>` : '';
  const mergeXml = merges.length > 0
    ? `<mergeCells count="${merges.length}">${merges.map((m) => `<mergeCell ref="${m}"/>`).join('')}</mergeCells>`
    : '';
  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<worksheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    `<sheetViews><sheetView workbookViewId="0">${paneXml}</sheetView></sheetViews>` +
    '<sheetFormatPr defaultRowHeight="20"/>' +
    `<cols>${colsXml}</cols>` +
    `<sheetData>${rowsXml}</sheetData>` +
    afXml +
    mergeXml +
    '<pageSetup orientation="landscape" paperSize="9"/>' +
    '</worksheet>'
  );
}

function buildInventoryStylesXml() {
  return (
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<styleSheet xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main">' +
    '<numFmts count="1"><numFmt numFmtId="164" formatCode="#,##0.##"/></numFmts>' +
    '<fonts count="8">' +
    '<font><sz val="10"/><color rgb="FF1A1C19"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="13"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FFFFFFFF"/><name val="Calibri"/></font>' +
    '<font><i/><sz val="10"/><color rgb="FF1B4332"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF1B4332"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF795500"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF842029"/><name val="Calibri"/></font>' +
    '<font><b/><sz val="10"/><color rgb="FF084298"/><name val="Calibri"/></font>' +
    '</fonts>' +
    '<fills count="9">' +
    '<fill><patternFill patternType="none"/></fill>' +
    '<fill><patternFill patternType="gray125"/></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FF1B4332"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FF2D6A4F"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFD8F3DC"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFEBF7EE"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFFFF1C7"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFF8D7DA"/><bgColor indexed="64"/></patternFill></fill>' +
    '<fill><patternFill patternType="solid"><fgColor rgb="FFCFE2FF"/><bgColor indexed="64"/></patternFill></fill>' +
    '</fills>' +
    '<borders count="2">' +
    '<border><left/><right/><top/><bottom/><diagonal/></border>' +
    '<border><left style="thin"><color rgb="FFCBD5CE"/></left><right style="thin"><color rgb="FFCBD5CE"/></right><top style="thin"><color rgb="FFCBD5CE"/></top><bottom style="thin"><color rgb="FFCBD5CE"/></bottom><diagonal/></border>' +
    '</borders>' +
    '<cellStyleXfs count="1"><xf numFmtId="0" fontId="0" fillId="0" borderId="0"/></cellStyleXfs>' +
    '<cellXfs count="24">' +
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1"/>' +
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="0" fillId="0" borderId="1" xfId="0" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="0" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="1" fillId="2" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="3" fillId="5" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="2" fillId="3" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="5" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="left" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="4" fillId="0" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="4" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="4" fillId="4" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="5" fillId="6" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="5" fillId="6" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="6" fillId="7" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="6" fillId="7" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="0" fontId="7" fillId="8" borderId="1" xfId="0" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="center" vertical="center" wrapText="1"/></xf>' +
    '<xf numFmtId="164" fontId="7" fillId="8" borderId="1" xfId="0" applyNumberFormat="1" applyFont="1" applyFill="1" applyBorder="1" applyAlignment="1"><alignment horizontal="right" vertical="center"/></xf>' +
    '<xf numFmtId="0" fontId="4" fillId="4" borderId="0" xfId="0" applyFont="1" applyFill="1" applyAlignment="1"><alignment horizontal="left" vertical="center"/></xf>' +
    '</cellXfs>' +
    '<cellStyles count="1"><cellStyle name="Normal" xfId="0" builtinId="0"/></cellStyles>' +
    '<dxfs count="0"/><tableStyles count="0" defaultTableStyle="TableStyleMedium2" defaultPivotStyle="PivotStyleLight16"/>' +
    '</styleSheet>'
  );
}

function buildSummarySheet({
  scopeLabel,
  generatedLabel,
  allWarehouseItems,
  filteredMovements,
  filteredProjectItems,
  filteredConsumableLists,
  movementsLast30DaysOnly,
}) {
  let rows = '';
  let r = 1;
  const addBanner = (text, style, ht) => {
    rows += `<row r="${r}" ht="${ht}" customHeight="1">${inlineStrCell(1, r, text, style)}`;
    for (let c = 2; c <= 5; c++) rows += inlineStrCell(c, r, '', style);
    rows += '</row>';
    r++;
  };
  const addSec = (title) => {
    rows += `<row r="${r}" ht="22" customHeight="1">${inlineStrCell(1, r, title, STYLE_SECTION_HDR)}`;
    for (let c = 2; c <= 5; c++) rows += inlineStrCell(c, r, '', STYLE_SECTION_HDR);
    rows += '</row>';
    r++;
  };
  const addHdr = (cols) => {
    rows += `<row r="${r}" ht="22" customHeight="1">`;
    cols.forEach((h, i) => { rows += inlineStrCell(i + 1, r, h, STYLE_HEADER); });
    rows += '</row>';
    r++;
  };
  const addMetric = (label, countText, qtyVal, note, style = STYLE_BODY_CENTER) => {
    rows += `<row r="${r}" ht="20" customHeight="1">`;
    rows += inlineStrCell(1, r, label, STYLE_KPI_LABEL);
    rows += inlineStrCell(2, r, countText, STYLE_BODY_CENTER);
    rows += cleanNumCell(3, r, qtyVal, STYLE_KPI_NUM);
    rows += inlineStrCell(4, r, note, style);
    rows += inlineStrCell(5, r, scopeLabel, STYLE_BODY_CENTER);
    rows += '</row>';
    r++;
  };

  addBanner('BODEGA & INVENTARIO WTG · RESUMEN EJECUTIVO', STYLE_TITLE_BANNER, 28);
  addBanner(`Alcance: ${scopeLabel} · Generado: ${generatedLabel}`, STYLE_SUBTITLE_BANNER, 20);
  r++;

  const alerts = allWarehouseItems.map((it) => ({ it, a: evaluateInventoryItemAlerts(it) }));
  const totalCentralUnits = allWarehouseItems.reduce((s, it) => s + Math.max(0, Number(it.quantity) || 0), 0);
  const zeroCount = alerts.filter((x) => x.a.isOutOfStock).length;
  const lowCount = alerts.filter((x) => x.a.isLowStock).length;
  const expCount = alerts.filter((x) => x.a.isExpired || x.a.isExpiringSoon).length;
  const dmgCount = alerts.filter((x) => x.a.needsAttentionCondition).length;

  addSec('1. ESTADO BODEGA CENTRAL');
  addHdr(['Indicador', 'Conteo', 'Cantidad / Total', 'Estado / Detalle', 'Alcance']);
  addMetric('Ítems en catálogo central', `${allWarehouseItems.length} ítems`, totalCentralUnits, 'Unidades en bodega', STYLE_GOOD_CENTER);
  addMetric('Ítems sin stock (0)', `${zeroCount} ítems`, zeroCount, zeroCount > 0 ? 'Requiere reposición' : 'Sin quiebres', zeroCount > 0 ? STYLE_DANGER_CENTER : STYLE_GOOD_CENTER);
  addMetric('Stock bajo (<= mínimo)', `${lowCount} ítems`, lowCount, lowCount > 0 ? 'Atención mínimo' : 'Normal', lowCount > 0 ? STYLE_WARN_CENTER : STYLE_GOOD_CENTER);
  addMetric('Vencidos o por vencer', `${expCount} ítems`, expCount, expCount > 0 ? 'Revisar vencimientos' : 'Vigentes', expCount > 0 ? STYLE_WARN_CENTER : STYLE_GOOD_CENTER);
  addMetric('Con daño u observación', `${dmgCount} ítems`, dmgCount, dmgCount > 0 ? 'Revisar condición' : 'Óptimo', dmgCount > 0 ? STYLE_DANGER_CENTER : STYLE_GOOD_CENTER);
  r++;

  const sumQ = (arr) => arr.reduce((s, x) => s + Math.max(0, Number(x.quantity) || 0), 0);
  const ingresos = filteredMovements.filter((m) => String(m.movementType || '').toUpperCase() === 'INGRESO');
  const ventas = filteredMovements.filter((m) => String(m.movementType || '').toUpperCase() === 'EGRESO' && String(m.movementReason || '').toUpperCase() === 'VENTA');
  const despachos = filteredMovements.filter(
    (m) =>
      String(m.movementType || '').toUpperCase() === 'EGRESO' &&
      (String(m.movementReason || '').toUpperCase() === 'DESPACHO_PROYECTO' || (!m.movementReason && !!m.projectId))
  );
  const otrosEgresos = filteredMovements.filter(
    (m) => String(m.movementType || '').toUpperCase() === 'EGRESO' && !ventas.includes(m) && !despachos.includes(m)
  );
  const directs = filteredMovements.filter((m) => m.affectWarehouseStock === false);

  addSec(`2. MOVIMIENTOS (${movementsLast30DaysOnly ? 'Últimos 30 días' : 'Histórico completo'})`);
  addHdr(['Tipo / Clasificación', 'Registros', 'Unidades movidas', 'Impacto en Bodega', 'Alcance']);
  addMetric('Ingresos a Bodega Central', `${ingresos.length} movs`, sumQ(ingresos), 'Suma a stock central', STYLE_GOOD_CENTER);
  addMetric('Despachos a Proyecto', `${despachos.length} movs`, sumQ(despachos), 'Descuenta central -> proyecto', STYLE_INFO_CENTER);
  addMetric('Salidas por Venta', `${ventas.length} movs`, sumQ(ventas), 'Egreso comercial', STYLE_WARN_CENTER);
  addMetric('Otras salidas (Prov. / Baja / Otro)', `${otrosEgresos.length} movs`, sumQ(otrosEgresos), 'Descuenta central', STYLE_BODY_CENTER);
  addMetric('Ingresos directos a proyecto', `${directs.length} movs`, sumQ(directs), 'Sin descontar Bodega Central', STYLE_INFO_CENTER);
  r++;

  const projBodega = filteredProjectItems.filter((it) => projectInventoryOriginMeta(it.originType).id === 'BODEGA_DESPACHO');
  const projSinDesc = filteredProjectItems.filter((it) => projectInventoryOriginMeta(it.originType).id === 'BODEGA_SIN_DESCUENTO');
  const projDirecta = filteredProjectItems.filter((it) => projectInventoryOriginMeta(it.originType).id === 'COMPRA_DIRECTA');
  const pendingRec = filteredProjectItems.filter((it) => !it.reconciledWithWarehouse && projectInventoryOriginMeta(it.originType).id !== 'BODEGA_DESPACHO').length;
  const totalConsumed = filteredConsumableLists.reduce(
    (s, l) => s + (l.items || []).reduce((ls, ln) => ls + (ln.logs || []).reduce((qs, g) => qs + Math.max(0, Number(g.quantity) || 0), 0), 0),
    0
  );
  const totalLogs = filteredConsumableLists.reduce(
    (s, l) => s + (l.items || []).reduce((ls, ln) => ls + (ln.logs || []).length, 0),
    0
  );

  addSec('3. INVENTARIO EN PROYECTO & CONSUMIBLES');
  addHdr(['Concepto', 'Registros', 'Unidades', 'Detalle', 'Alcance']);
  addMetric('Stock proyecto (Despacho Bodega)', `${projBodega.length} ítems`, sumQ(projBodega), 'Trazabilidad completa', STYLE_GOOD_CENTER);
  addMetric('Stock proyecto (Bodega s/desc)', `${projSinDesc.length} ítems`, sumQ(projSinDesc), `${pendingRec} pendiente(s) conciliar`, pendingRec > 0 ? STYLE_WARN_CENTER : STYLE_GOOD_CENTER);
  addMetric('Stock proyecto (Compra directa)', `${projDirecta.length} ítems`, sumQ(projDirecta), 'Comprado directo para terreno', STYLE_INFO_CENTER);
  addMetric('Planillas de consumibles', `${filteredConsumableLists.length} planillas`, totalConsumed, `${totalLogs} registros diarios`, STYLE_BODY_CENTER);
  r++;

  addSec('4. DESGLOSE POR CATEGORÍA');
  addHdr(['Categoría', 'Ítems Central', 'Stock Central', 'Ítems en Proyectos', 'Stock Proyectos']);
  for (const cat of INVENTORY_CATEGORIES) {
    const centralCat = allWarehouseItems.filter((it) => inventoryCategoryMeta(it.category).id === cat.id);
    const projCat = filteredProjectItems.filter((it) => inventoryCategoryMeta(it.category).id === cat.id);
    rows += `<row r="${r}" ht="20" customHeight="1">`;
    rows += inlineStrCell(1, r, cat.label, STYLE_BODY);
    rows += integerCell(2, r, centralCat.length, STYLE_BODY_CENTER);
    rows += cleanNumCell(3, r, sumQ(centralCat), STYLE_BODY_NUM);
    rows += integerCell(4, r, projCat.length, STYLE_BODY_CENTER);
    rows += cleanNumCell(5, r, sumQ(projCat), STYLE_BODY_NUM);
    rows += '</row>';
    r++;
  }

  return wrapWorksheet(rows, [34, 18, 20, 32, 24], ['A1:E1', 'A2:E2'], false);
}

function buildWarehouseStockSheet(items, includeZeroStock, generatedLabel) {
  const headers = [
    'Categoría', 'Código', 'Ítem / Material', 'Marca', 'Cantidad',
    'Unidad', 'Stock Mín.', 'Área', 'Ubicación', 'Estado Físico',
    'Control', 'Vencimiento', 'Alertas', 'Notas',
  ];
  const colCount = headers.length;
  let rows = '';
  let r = 1;

  rows += `<row r="${r}" ht="26" customHeight="1">${inlineStrCell(1, r, 'STOCK BODEGA CENTRAL · AVANCE WTG', STYLE_TITLE_BANNER)}`;
  for (let c = 2; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_TITLE_BANNER);
  rows += '</row>';
  r++;

  const zeroLabel = includeZeroStock ? 'Incluye stock 0' : 'Solo con stock > 0';
  rows += `<row r="${r}" ht="19" customHeight="1">${inlineStrCell(1, r, `${items.length} ítems · ${zeroLabel} · Generado: ${generatedLabel}`, STYLE_SUBTITLE_BANNER)}`;
  for (let c = 2; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_SUBTITLE_BANNER);
  rows += '</row>';
  r++;

  const headerRow = r;
  rows += `<row r="${r}" ht="24" customHeight="1">`;
  headers.forEach((h, i) => { rows += inlineStrCell(i + 1, r, h, STYLE_HEADER); });
  rows += '</row>';
  r++;

  const firstDataRow = r;
  for (const item of items) {
    const alerts = evaluateInventoryItemAlerts(item);
    const catMeta = inventoryCategoryMeta(item.category);
    const unitMeta = inventoryUnitMeta(item.unit);
    const areaMeta = inventoryAreaMeta(item.area);
    const condMeta = inventoryConditionMeta(item.condition, item.category);
    const ctrlMeta = inventoryControlTypeMeta(item.controlType);

    const alertTexts = [];
    if (alerts.isOutOfStock) alertTexts.push('Sin stock');
    if (alerts.isLowStock) alertTexts.push('Stock bajo');
    if (alerts.isExpired) alertTexts.push('Vencido');
    if (alerts.isExpiringSoon) alertTexts.push(`Por vencer (${alerts.daysUntilExpiry ?? 0}d)`);
    if (alerts.needsAttentionCondition) alertTexts.push(condMeta?.label || 'Revisar');

    const isDanger = alerts.isOutOfStock || alerts.isExpired || alerts.isDamaged;
    const isWarn = !isDanger && (alerts.isLowStock || alerts.isExpiringSoon || alerts.needsAttentionCondition);
    const stText = isDanger ? STYLE_DANGER_TEXT : isWarn ? STYLE_WARN_TEXT : STYLE_BODY_WRAP;
    const stCenter = isDanger ? STYLE_DANGER_CENTER : isWarn ? STYLE_WARN_CENTER : STYLE_BODY_CENTER;
    const stNum = isDanger ? STYLE_DANGER_NUM : isWarn ? STYLE_WARN_NUM : STYLE_BODY_NUM;

    rows += `<row r="${r}" ht="21" customHeight="1">`;
    rows += inlineStrCell(1, r, catMeta.shortLabel, stCenter);
    rows += inlineStrCell(2, r, item.code || '—', stCenter);
    rows += inlineStrCell(3, r, item.name || '', stText);
    rows += inlineStrCell(4, r, item.brand || '—', stCenter);
    rows += cleanNumCell(5, r, item.quantity, stNum);
    rows += inlineStrCell(6, r, unitMeta.shortLabel, stCenter);
    rows += cleanNumCell(7, r, item.minStock, stNum);
    rows += inlineStrCell(8, r, areaMeta.label, stCenter);
    rows += inlineStrCell(9, r, item.location || '—', stText);
    rows += inlineStrCell(10, r, condMeta?.label || 'N/A', stCenter);
    rows += inlineStrCell(11, r, ctrlMeta.label, stCenter);
    rows += inlineStrCell(12, r, item.expiryDate || '—', stCenter);
    rows += inlineStrCell(13, r, alertTexts.length ? alertTexts.join(' · ') : 'OK', alertTexts.length ? stCenter : STYLE_GOOD_CENTER);
    rows += inlineStrCell(14, r, item.notes || '', stText);
    rows += '</row>';
    r++;
  }

  if (items.length > 0) {
    const lastDataRow = r - 1;
    const totalQty = items.reduce((s, it) => s + Math.max(0, Number(it.quantity) || 0), 0);
    rows += `<row r="${r}" ht="22" customHeight="1">${inlineStrCell(1, r, `TOTAL (${items.length} ítems)`, STYLE_TOTAL_LABEL)}`;
    for (let c = 2; c <= 4; c++) rows += inlineStrCell(c, r, '', STYLE_TOTAL_LABEL);
    rows += formulaQtyCell(5, r, `SUM(${cellRef(5, firstDataRow)}:${cellRef(5, lastDataRow)})`, totalQty, STYLE_TOTAL_NUM);
    for (let c = 6; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_TOTAL_LABEL);
    rows += '</row>';
  }

  return wrapWorksheet(
    rows,
    [15, 13, 30, 16, 12, 10, 12, 16, 18, 15, 13, 14, 24, 28],
    [`A1:${colLetters(colCount)}1`, `A2:${colLetters(colCount)}2`],
    true,
    headerRow,
    `A${headerRow}:${colLetters(colCount)}${Math.max(headerRow, r)}`
  );
}

function buildMovementsSheet(movements, projectsById, scopeLabel, last30DaysOnly, generatedLabel) {
  const headers = [
    'Fecha / Hora', 'Tipo', 'Motivo', 'Origen', 'Afecta Central',
    'Ítem / Material', 'Código', 'Marca', 'Cantidad', 'Unidad',
    'Proyecto / Destino', 'N° Documento', 'Proveedor / Contraparte', 'Responsable', 'Notas',
  ];
  const colCount = headers.length;
  let rows = '';
  let r = 1;

  rows += `<row r="${r}" ht="26" customHeight="1">${inlineStrCell(1, r, 'REGISTRO DE MOVIMIENTOS · BODEGA & PROYECTOS', STYLE_TITLE_BANNER)}`;
  for (let c = 2; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_TITLE_BANNER);
  rows += '</row>';
  r++;

  const rangeLabel = last30DaysOnly ? 'Últimos 30 días' : 'Histórico completo';
  rows += `<row r="${r}" ht="19" customHeight="1">${inlineStrCell(1, r, `Alcance: ${scopeLabel} · ${rangeLabel} · ${movements.length} movimientos · ${generatedLabel}`, STYLE_SUBTITLE_BANNER)}`;
  for (let c = 2; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_SUBTITLE_BANNER);
  rows += '</row>';
  r++;

  const headerRow = r;
  rows += `<row r="${r}" ht="24" customHeight="1">`;
  headers.forEach((h, i) => { rows += inlineStrCell(i + 1, r, h, STYLE_HEADER); });
  rows += '</row>';
  r++;

  const firstDataRow = r;
  for (const mov of movements) {
    const mt = String(mov.movementType || 'INGRESO').toUpperCase();
    const reasonUpper = String(mov.movementReason || '').toUpperCase();
    const affects = mov.affectWarehouseStock !== false;
    const unitMeta = inventoryUnitMeta(mov.unit);
    const originLabel = mov.originType ? projectInventoryOriginMeta(mov.originType).shortBadge : 'Bodega Central';
    const projLabel = mov.projectName || projectsById.get(mov.projectId)?.name || '';
    const destLabel = projLabel || mov.destinationDetail || mov.destinationType || 'Bodega';

    let stText = STYLE_GOOD_TEXT;
    let stCenter = STYLE_GOOD_CENTER;
    let stNum = STYLE_GOOD_NUM;
    if (mt === 'EGRESO') {
      if (reasonUpper === 'VENTA') {
        stText = STYLE_INFO_TEXT; stCenter = STYLE_INFO_CENTER; stNum = STYLE_INFO_NUM;
      } else {
        stText = STYLE_WARN_TEXT; stCenter = STYLE_WARN_CENTER; stNum = STYLE_WARN_NUM;
      }
    } else if (mt === 'DEVOLUCION') {
      stText = STYLE_INFO_TEXT; stCenter = STYLE_INFO_CENTER; stNum = STYLE_INFO_NUM;
    }

    rows += `<row r="${r}" ht="21" customHeight="1">`;
    rows += inlineStrCell(1, r, fmtDateTime(movMillis(mov)), STYLE_BODY_CENTER);
    rows += inlineStrCell(2, r, mt === 'EGRESO' ? 'Egreso' : mt === 'DEVOLUCION' ? 'Devolución' : 'Ingreso', stCenter);
    rows += inlineStrCell(3, r, inventoryMovementReasonLabel(mov.movementReason, mt), stCenter);
    rows += inlineStrCell(4, r, originLabel, STYLE_BODY_CENTER);
    rows += inlineStrCell(5, r, affects ? 'Sí' : 'No (Solo proyecto)', affects ? STYLE_BODY_CENTER : STYLE_WARN_CENTER);
    rows += inlineStrCell(6, r, mov.itemName || '', STYLE_BODY_WRAP);
    rows += inlineStrCell(7, r, mov.itemCode || '—', STYLE_BODY_CENTER);
    rows += inlineStrCell(8, r, mov.brand || '—', STYLE_BODY_CENTER);
    rows += cleanNumCell(9, r, mov.quantity, stNum);
    rows += inlineStrCell(10, r, unitMeta.shortLabel, STYLE_BODY_CENTER);
    rows += inlineStrCell(11, r, destLabel, stText);
    rows += inlineStrCell(12, r, mov.documentRef || '—', STYLE_BODY_CENTER);
    rows += inlineStrCell(13, r, mov.counterparty || '—', STYLE_BODY_WRAP);
    rows += inlineStrCell(14, r, mov.performedByName || mov.performedByEmail || '—', STYLE_BODY_WRAP);
    rows += inlineStrCell(15, r, mov.notes || '', STYLE_BODY_WRAP);
    rows += '</row>';
    r++;
  }

  if (movements.length > 0) {
    const lastDataRow = r - 1;
    const totalQty = movements.reduce((s, m) => s + Math.max(0, Number(m.quantity) || 0), 0);
    rows += `<row r="${r}" ht="22" customHeight="1">${inlineStrCell(1, r, `TOTAL (${movements.length} movs)`, STYLE_TOTAL_LABEL)}`;
    for (let c = 2; c <= 8; c++) rows += inlineStrCell(c, r, '', STYLE_TOTAL_LABEL);
    rows += formulaQtyCell(9, r, `SUM(${cellRef(9, firstDataRow)}:${cellRef(9, lastDataRow)})`, totalQty, STYLE_TOTAL_NUM);
    for (let c = 10; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_TOTAL_LABEL);
    rows += '</row>';
  }

  return wrapWorksheet(
    rows,
    [17, 13, 21, 16, 17, 28, 12, 15, 12, 10, 24, 16, 22, 20, 28],
    [`A1:${colLetters(colCount)}1`, `A2:${colLetters(colCount)}2`],
    true,
    headerRow,
    `A${headerRow}:${colLetters(colCount)}${Math.max(headerRow, r)}`
  );
}

function buildProjectInventorySheet(items, projectsById, scopeLabel, generatedLabel) {
  const headers = [
    'Proyecto', 'Categoría', 'Ítem / Material', 'Código', 'Marca',
    'Cantidad', 'Unidad', 'Origen', 'N° Documento', 'Proveedor / Origen',
    'Estado Físico', 'Control', 'Conciliado Bodega', 'Actualizado por',
  ];
  const colCount = headers.length;
  let rows = '';
  let r = 1;

  rows += `<row r="${r}" ht="26" customHeight="1">${inlineStrCell(1, r, 'INVENTARIO EN PROYECTOS · CONTROL TERRENO', STYLE_TITLE_BANNER)}`;
  for (let c = 2; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_TITLE_BANNER);
  rows += '</row>';
  r++;

  rows += `<row r="${r}" ht="19" customHeight="1">${inlineStrCell(1, r, `Alcance: ${scopeLabel} · ${items.length} registros · ${generatedLabel}`, STYLE_SUBTITLE_BANNER)}`;
  for (let c = 2; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_SUBTITLE_BANNER);
  rows += '</row>';
  r++;

  const headerRow = r;
  rows += `<row r="${r}" ht="24" customHeight="1">`;
  headers.forEach((h, i) => { rows += inlineStrCell(i + 1, r, h, STYLE_HEADER); });
  rows += '</row>';
  r++;

  const firstDataRow = r;
  for (const item of items) {
    const pName = item.projectName || projectsById.get(item.projectId)?.name || item.projectId || '';
    const catMeta = inventoryCategoryMeta(item.category);
    const unitMeta = inventoryUnitMeta(item.unit);
    const originMeta = projectInventoryOriginMeta(item.originType);
    const condMeta = inventoryConditionMeta(item.condition, item.category);
    const ctrlMeta = inventoryControlTypeMeta(item.controlType);

    const originStyle = originMeta.id === 'BODEGA_DESPACHO'
      ? STYLE_GOOD_CENTER
      : originMeta.id === 'BODEGA_SIN_DESCUENTO'
      ? STYLE_WARN_CENTER
      : STYLE_INFO_CENTER;

    const recLabel = originMeta.id === 'BODEGA_DESPACHO'
      ? 'Descontado al emitir'
      : item.reconciledWithWarehouse
      ? 'Sí · Conciliado'
      : 'Pendiente conciliar';
    const recStyle = originMeta.id === 'BODEGA_DESPACHO' || item.reconciledWithWarehouse
      ? STYLE_GOOD_CENTER
      : STYLE_WARN_CENTER;

    rows += `<row r="${r}" ht="21" customHeight="1">`;
    rows += inlineStrCell(1, r, pName, STYLE_BODY_WRAP);
    rows += inlineStrCell(2, r, catMeta.shortLabel, STYLE_BODY_CENTER);
    rows += inlineStrCell(3, r, item.name || '', STYLE_BODY_WRAP);
    rows += inlineStrCell(4, r, item.code || '—', STYLE_BODY_CENTER);
    rows += inlineStrCell(5, r, item.brand || '—', STYLE_BODY_CENTER);
    rows += cleanNumCell(6, r, item.quantity, STYLE_BODY_NUM);
    rows += inlineStrCell(7, r, unitMeta.shortLabel, STYLE_BODY_CENTER);
    rows += inlineStrCell(8, r, originMeta.shortBadge, originStyle);
    rows += inlineStrCell(9, r, item.documentRef || '—', STYLE_BODY_CENTER);
    rows += inlineStrCell(10, r, item.supplierName || '—', STYLE_BODY_WRAP);
    rows += inlineStrCell(11, r, condMeta?.label || 'N/A', STYLE_BODY_CENTER);
    rows += inlineStrCell(12, r, ctrlMeta.label, STYLE_BODY_CENTER);
    rows += inlineStrCell(13, r, recLabel, recStyle);
    rows += inlineStrCell(14, r, item.updatedByEmail || '—', STYLE_BODY_WRAP);
    rows += '</row>';
    r++;
  }

  if (items.length > 0) {
    const lastDataRow = r - 1;
    const totalQty = items.reduce((s, it) => s + Math.max(0, Number(it.quantity) || 0), 0);
    rows += `<row r="${r}" ht="22" customHeight="1">${inlineStrCell(1, r, `TOTAL (${items.length} ítems)`, STYLE_TOTAL_LABEL)}`;
    for (let c = 2; c <= 5; c++) rows += inlineStrCell(c, r, '', STYLE_TOTAL_LABEL);
    rows += formulaQtyCell(6, r, `SUM(${cellRef(6, firstDataRow)}:${cellRef(6, lastDataRow)})`, totalQty, STYLE_TOTAL_NUM);
    for (let c = 7; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_TOTAL_LABEL);
    rows += '</row>';
  }

  return wrapWorksheet(
    rows,
    [24, 15, 30, 12, 15, 12, 10, 18, 16, 22, 14, 12, 20, 22],
    [`A1:${colLetters(colCount)}1`, `A2:${colLetters(colCount)}2`],
    true,
    headerRow,
    `A${headerRow}:${colLetters(colCount)}${Math.max(headerRow, r)}`
  );
}

function buildConsumablesSheet(lists, projectsById, scopeLabel, generatedLabel) {
  const headers = [
    'Parque / Proyecto', 'N° Turbina', 'Planilla', 'Modalidad',
    'Ítem #', 'Descripción Material', 'Unidad', 'Fecha', 'Cantidad',
    'Etapa / Parte (Proceso)', 'Comentario', 'Registrado por',
  ];
  const colCount = headers.length;
  let rows = '';
  let r = 1;

  const totalLogsCount = lists.reduce((s, l) => s + (l.items || []).reduce((ls, ln) => ls + (ln.logs || []).length, 0), 0);
  rows += `<row r="${r}" ht="26" customHeight="1">${inlineStrCell(1, r, 'CONSUMOS DE MATERIALES · PLANILLAS DIARIAS', STYLE_TITLE_BANNER)}`;
  for (let c = 2; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_TITLE_BANNER);
  rows += '</row>';
  r++;

  rows += `<row r="${r}" ht="19" customHeight="1">${inlineStrCell(1, r, `Alcance: ${scopeLabel} · ${lists.length} planilla(s) · ${totalLogsCount} registro(s) · ${generatedLabel}`, STYLE_SUBTITLE_BANNER)}`;
  for (let c = 2; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_SUBTITLE_BANNER);
  rows += '</row>';
  r++;

  const headerRow = r;
  rows += `<row r="${r}" ht="24" customHeight="1">`;
  headers.forEach((h, i) => { rows += inlineStrCell(i + 1, r, h, STYLE_HEADER); });
  rows += '</row>';
  r++;

  const firstDataRow = r;
  let rowCount = 0;
  let totalQty = 0;

  for (const list of lists) {
    const pName = list.projectName || projectsById.get(list.projectId)?.name || list.projectId || '';
    const modeLabel = list.draft ? 'Control en terreno' : 'Descontado stock';
    const modeStyle = list.draft ? STYLE_INFO_CENTER : STYLE_GOOD_CENTER;
    const sortedLines = [...(list.items || [])].sort((a, b) => (a.seqOrder || 0) - (b.seqOrder || 0));

    for (const line of sortedLines) {
      const unitLabel = inventoryUnitMeta(line.unit).shortLabel;
      const lineStageLabel = Array.isArray(line.assignedStages) && line.assignedStages.length > 0
        ? line.assignedStages.join(' · ')
        : '';
      const logs = Array.isArray(line.logs) ? line.logs : [];
      if (logs.length === 0) {
        rows += `<row r="${r}" ht="20" customHeight="1">`;
        rows += inlineStrCell(1, r, pName, STYLE_BODY_WRAP);
        rows += inlineStrCell(2, r, list.turbineNumber || '—', STYLE_BODY_CENTER);
        rows += inlineStrCell(3, r, list.name || '', STYLE_BODY_WRAP);
        rows += inlineStrCell(4, r, modeLabel, modeStyle);
        rows += integerCell(5, r, line.seqOrder || 1, STYLE_BODY_CENTER);
        rows += inlineStrCell(6, r, line.name || '', STYLE_BODY_WRAP);
        rows += inlineStrCell(7, r, unitLabel, STYLE_BODY_CENTER);
        rows += inlineStrCell(8, r, 'Sin registros', STYLE_BODY_CENTER);
        rows += cleanNumCell(9, r, 0, STYLE_BODY_NUM);
        rows += inlineStrCell(10, r, lineStageLabel || '—', STYLE_BODY_CENTER);
        rows += inlineStrCell(11, r, '', STYLE_BODY_WRAP);
        rows += inlineStrCell(12, r, '—', STYLE_BODY_CENTER);
        rows += '</row>';
        r++;
        rowCount++;
      } else {
        const sortedLogs = [...logs].sort((a, b) => String(b.dateKey || '').localeCompare(String(a.dateKey || '')));
        for (const entry of sortedLogs) {
          const q = Math.max(0, Number(entry.quantity) || 0);
          totalQty += q;
          const entryStageLabel = (
            (Array.isArray(entry.assignedStages) && entry.assignedStages.length > 0 ? entry.assignedStages.join(' · ') : '') ||
            String(entry.processName || '').trim() ||
            lineStageLabel ||
            'General'
          );
          rows += `<row r="${r}" ht="21" customHeight="1">`;
          rows += inlineStrCell(1, r, pName, STYLE_BODY_WRAP);
          rows += inlineStrCell(2, r, list.turbineNumber || '—', STYLE_BODY_CENTER);
          rows += inlineStrCell(3, r, list.name || '', STYLE_BODY_WRAP);
          rows += inlineStrCell(4, r, modeLabel, modeStyle);
          rows += integerCell(5, r, line.seqOrder || 1, STYLE_BODY_CENTER);
          rows += inlineStrCell(6, r, line.name || '', STYLE_BODY_WRAP);
          rows += inlineStrCell(7, r, inventoryUnitMeta(entry.unit || line.unit).shortLabel, STYLE_BODY_CENTER);
          rows += inlineStrCell(8, r, entry.displayDate || entry.dateKey || '—', STYLE_BODY_CENTER);
          rows += cleanNumCell(9, r, q, STYLE_GOOD_NUM);
          rows += inlineStrCell(10, r, entryStageLabel, STYLE_BODY_CENTER);
          rows += inlineStrCell(11, r, entry.note || '', STYLE_BODY_WRAP);
          rows += inlineStrCell(12, r, entry.recordedByName || entry.recordedByEmail || '—', STYLE_BODY_WRAP);
          rows += '</row>';
          r++;
          rowCount++;
        }
      }
    }
  }

  if (rowCount > 0) {
    const lastDataRow = r - 1;
    rows += `<row r="${r}" ht="22" customHeight="1">${inlineStrCell(1, r, 'TOTAL CONSUMIDO', STYLE_TOTAL_LABEL)}`;
    for (let c = 2; c <= 8; c++) rows += inlineStrCell(c, r, '', STYLE_TOTAL_LABEL);
    rows += formulaQtyCell(9, r, `SUM(${cellRef(9, firstDataRow)}:${cellRef(9, lastDataRow)})`, totalQty, STYLE_TOTAL_NUM);
    for (let c = 10; c <= colCount; c++) rows += inlineStrCell(c, r, '', STYLE_TOTAL_LABEL);
    rows += '</row>';
  }

  return wrapWorksheet(
    rows,
    [24, 14, 22, 18, 8, 30, 10, 14, 12, 18, 28, 20],
    [`A1:${colLetters(colCount)}1`, `A2:${colLetters(colCount)}2`],
    true,
    headerRow,
    `A${headerRow}:${colLetters(colCount)}${Math.max(headerRow, r)}`
  );
}

export function buildInventoryWorkbookUint8Array(
  {
    inventoryItems = [],
    inventoryMovements = [],
    projectInventoryItems = [],
    consumableLists = [],
    projects = [],
    nowMillis = Date.now(),
  },
  rawOptions = {}
) {
  const options = {
    includeSummary: rawOptions.includeSummary !== false,
    includeWarehouseStock: rawOptions.includeWarehouseStock !== false,
    includeZeroStockItems: rawOptions.includeZeroStockItems !== false,
    includeMovements: rawOptions.includeMovements !== false,
    movementsLast30DaysOnly: !!rawOptions.movementsLast30DaysOnly,
    includeProjectInventory: rawOptions.includeProjectInventory !== false,
    includeConsumables: rawOptions.includeConsumables !== false,
    selectedProjectId: String(rawOptions.selectedProjectId || '').trim(),
  };
  if (
    !options.includeSummary &&
    !options.includeWarehouseStock &&
    !options.includeMovements &&
    !options.includeProjectInventory &&
    !options.includeConsumables
  ) {
    options.includeSummary = true;
  }

  const activeProjects = (projects || []).filter((p) => p && !p.deleted);
  const projectsById = new Map(activeProjects.map((p) => [p.id, p]));
  const selectedPid = options.selectedProjectId;
  const scopeLabel = selectedPid
    ? projectsById.get(selectedPid)?.name || 'Proyecto seleccionado'
    : 'Todos los proyectos';
  const generatedLabel = fmtDateTime(nowMillis);

  const filteredWarehouseItems = (inventoryItems || [])
    .filter((it) => options.includeZeroStockItems || Number(it?.quantity || 0) > 0)
    .slice()
    .sort((a, b) => String(a?.name || '').localeCompare(String(b?.name || '')));

  const cutoff30d = nowMillis - 30 * 86400000;
  const filteredMovements = (inventoryMovements || [])
    .filter((m) => {
      const pOk = !selectedPid || m?.projectId === selectedPid;
      const ms = movMillis(m);
      const rOk = !options.movementsLast30DaysOnly || ms <= 0 || ms >= cutoff30d;
      return pOk && rOk;
    })
    .slice()
    .sort((a, b) => movMillis(b) - movMillis(a));

  const filteredProjectItems = (projectInventoryItems || [])
    .filter((it) => !selectedPid || it?.projectId === selectedPid)
    .slice()
    .sort((a, b) => String(a?.projectName || '').localeCompare(String(b?.projectName || '')) || String(a?.name || '').localeCompare(String(b?.name || '')));

  const filteredConsumableLists = (consumableLists || [])
    .filter((l) => !l?.deleted && (!selectedPid || l?.projectId === selectedPid))
    .slice()
    .sort((a, b) => String(a?.projectName || '').localeCompare(String(b?.projectName || '')) || String(a?.name || '').localeCompare(String(b?.name || '')));

  const usedNames = new Set();
  const sheets = [];

  if (options.includeSummary) {
    sheets.push({
      sheetName: uniqueSheetName('Resumen Ejecutivo', usedNames),
      xml: buildSummarySheet({
        scopeLabel,
        generatedLabel,
        allWarehouseItems: inventoryItems || [],
        filteredMovements,
        filteredProjectItems,
        filteredConsumableLists,
        movementsLast30DaysOnly: options.movementsLast30DaysOnly,
      }),
    });
  }
  if (options.includeWarehouseStock) {
    sheets.push({
      sheetName: uniqueSheetName('Bodega Central', usedNames),
      xml: buildWarehouseStockSheet(filteredWarehouseItems, options.includeZeroStockItems, generatedLabel),
    });
  }
  if (options.includeMovements) {
    sheets.push({
      sheetName: uniqueSheetName('Movimientos', usedNames),
      xml: buildMovementsSheet(filteredMovements, projectsById, scopeLabel, options.movementsLast30DaysOnly, generatedLabel),
    });
  }
  if (options.includeProjectInventory) {
    sheets.push({
      sheetName: uniqueSheetName('Inventario Proyectos', usedNames),
      xml: buildProjectInventorySheet(filteredProjectItems, projectsById, scopeLabel, generatedLabel),
    });
  }
  if (options.includeConsumables) {
    sheets.push({
      sheetName: uniqueSheetName('Planilla Consumibles', usedNames),
      xml: buildConsumablesSheet(filteredConsumableLists, projectsById, scopeLabel, generatedLabel),
    });
  }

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

  const isoNow = new Date(nowMillis).toISOString().replace(/\.\d{3}Z$/, 'Z');
  const corePropsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:dcterms="http://purl.org/dc/terms/" xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance">' +
    '<dc:creator>Avance WTG</dc:creator><cp:lastModifiedBy>Avance WTG</cp:lastModifiedBy>' +
    `<dcterms:created xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:created>` +
    `<dcterms:modified xsi:type="dcterms:W3CDTF">${isoNow}</dcterms:modified>` +
    '</cp:coreProperties>';

  const appPropsXml =
    '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>' +
    '<Properties xmlns="http://schemas.openxmlformats.org/officeDocument/2006/extended-properties" xmlns:vt="http://schemas.openxmlformats.org/officeDocument/2006/docPropsVTypes">' +
    '<Application>Microsoft Excel</Application><DocSecurity>0</DocSecurity><ScaleCrop>false</ScaleCrop>' +
    `<HeadingPairs><vt:vector size="2" baseType="variant"><vt:variant><vt:lpstr>Hojas de cálculo</vt:lpstr></vt:variant><vt:variant><vt:i4>${sheets.length}</vt:i4></vt:variant></vt:vector></HeadingPairs>` +
    `<TitlesOfParts><vt:vector size="${sheets.length}" baseType="lpstr">` +
    sheets.map((s) => `<vt:lpstr>${escapeXml(s.sheetName)}</vt:lpstr>`).join('') +
    '</vt:vector></TitlesOfParts>' +
    '<LinksUpToDate>false</LinksUpToDate><SharedDoc>false</SharedDoc><HyperlinksChanged>false</HyperlinksChanged><AppVersion>16.0300</AppVersion>' +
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

  return buildStoredZip([
    { name: '[Content_Types].xml', content: contentTypesXml },
    { name: '_rels/.rels', content: rootRelsXml },
    { name: 'docProps/core.xml', content: corePropsXml },
    { name: 'docProps/app.xml', content: appPropsXml },
    { name: 'xl/workbook.xml', content: workbookXml },
    { name: 'xl/_rels/workbook.xml.rels', content: workbookRelsXml },
    { name: 'xl/styles.xml', content: buildInventoryStylesXml() },
    ...sheets.map((s, i) => ({ name: `xl/worksheets/sheet${i + 1}.xml`, content: s.xml })),
  ]);
}

export async function downloadInventoryExcelWorkbook(params, options) {
  const bytes = buildInventoryWorkbookUint8Array(params, options);
  const now = new Date();
  const pad = (n) => String(n).padStart(2, '0');
  const selectedProj = (params?.projects || []).find((p) => p?.id === options?.selectedProjectId);
  const slug = selectedProj?.name
    ? String(selectedProj.name).trim().replace(/[^A-Za-z0-9]+/g, '_').replace(/^_+|_+$/g, '').slice(0, 28)
    : 'Bodega_WTG';
  const fileName = `Inventario_${slug || 'WTG'}_${now.getFullYear()}${pad(now.getMonth() + 1)}${pad(now.getDate())}_${pad(now.getHours())}${pad(now.getMinutes())}.xlsx`;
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
