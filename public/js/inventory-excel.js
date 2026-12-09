import {
  inventoryCategoryMeta,
  inventoryConditionMeta,
  inventoryControlTypeMeta,
  inventoryUnitMeta,
} from './models.js';

const MAX_FILE_BYTES = 16 * 1024 * 1024;

const EXCEL_FIELDS = {
  NAME: 'Descripción',
  CATEGORY: 'Categoría',
  UNIT: 'Unidad',
  CONTROL_TYPE: 'Nivel de Control',
  LOCATION: 'Ubicación',
  BRAND: 'Marca',
  CODE: 'N° Serie / Lote',
  MFG_DATE: 'F. Fabricación',
  EXP_DATE: 'F. Vencimiento',
  QUANTITY: 'Stock Inicial',
  MIN_STOCK: 'Stock Mínimo',
  GROUP_NAME: 'Grupo',
  NOTES: 'Notas',
};

function normalizeToken(raw) {
  return String(raw || '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .toLowerCase()
    .replace(/[\r\n/._-]+/g, ' ')
    .replace(/[^a-z0-9\s]/g, ' ')
    .replace(/\s+/g, ' ')
    .trim();
}

function decodeXmlEntities(str) {
  return String(str || '')
    .replace(/&#x([0-9a-fA-F]+);/g, (_, hex) => String.fromCodePoint(parseInt(hex, 16)))
    .replace(/&#(\d+);/g, (_, dec) => String.fromCodePoint(parseInt(dec, 10)))
    .replace(/&lt;/g, '<')
    .replace(/&gt;/g, '>')
    .replace(/&quot;/g, '"')
    .replace(/&apos;/g, "'")
    .replace(/&amp;/g, '&');
}

function parseXmlAttributes(attrStr) {
  const attrs = {};
  const re = /([a-zA-Z0-9_:-]+)\s*=\s*"([^"]*)"/g;
  let m;
  while ((m = re.exec(attrStr)) !== null) {
    attrs[m[1]] = decodeXmlEntities(m[2]);
  }
  return attrs;
}

async function inflateRawBytes(compressed) {
  if (typeof DecompressionStream !== 'undefined') {
    const ds = new DecompressionStream('deflate-raw');
    const writer = ds.writable.getWriter();
    await writer.write(compressed);
    await writer.close();
    const out = await new Response(ds.readable).arrayBuffer();
    return new Uint8Array(out);
  }
  try {
    const zlib = await import('node:zlib');
    return new Uint8Array(zlib.inflateRawSync(compressed));
  } catch {
    throw new Error('Tu navegador no soporta descompresión XLSX. Prueba exportar como CSV o actualizar el navegador.');
  }
}

async function extractZipEntries(uint8) {
  const view = new DataView(uint8.buffer, uint8.byteOffset, uint8.byteLength);
  let eocdOffset = -1;
  const minScan = Math.max(0, uint8.length - 65558);
  for (let i = uint8.length - 22; i >= minScan; i--) {
    if (
      uint8[i] === 0x50 &&
      uint8[i + 1] === 0x4b &&
      uint8[i + 2] === 0x05 &&
      uint8[i + 3] === 0x06
    ) {
      eocdOffset = i;
      break;
    }
  }
  const files = new Map();
  const decoder = new TextDecoder('utf-8');

  if (eocdOffset >= 0) {
    const cdSize = view.getUint32(eocdOffset + 12, true);
    const cdOffset = view.getUint32(eocdOffset + 16, true);
    let ptr = cdOffset;
    const end = Math.min(uint8.length, cdOffset + cdSize);
    while (ptr + 46 <= end) {
      if (view.getUint32(ptr, true) !== 0x02014b50) break;
      const compressionMethod = view.getUint16(ptr + 10, true);
      const compSize = view.getUint32(ptr + 20, true);
      const fileNameLen = view.getUint16(ptr + 28, true);
      const extraLen = view.getUint16(ptr + 30, true);
      const commentLen = view.getUint16(ptr + 32, true);
      const localHeaderOffset = view.getUint32(ptr + 42, true);
      const nameBytes = uint8.subarray(ptr + 46, ptr + 46 + fileNameLen);
      const entryName = decoder.decode(nameBytes).replace(/^\/+/, '');
      ptr += 46 + fileNameLen + extraLen + commentLen;

      if (entryName.endsWith('/')) continue;
      if (localHeaderOffset + 30 > uint8.length) continue;
      const localNameLen = view.getUint16(localHeaderOffset + 26, true);
      const localExtraLen = view.getUint16(localHeaderOffset + 28, true);
      const dataStart = localHeaderOffset + 30 + localNameLen + localExtraLen;
      const slice = uint8.subarray(dataStart, Math.min(uint8.length, dataStart + compSize));

      if (compressionMethod === 0) {
        files.set(entryName, slice);
      } else if (compressionMethod === 8) {
        files.set(entryName, await inflateRawBytes(slice));
      }
    }
    return files;
  }

  // Fallback local header sequential walk
  let offset = 0;
  while (offset + 30 <= uint8.length && view.getUint32(offset, true) === 0x04034b50) {
    const compMethod = view.getUint16(offset + 8, true);
    const compSize = view.getUint32(offset + 18, true);
    const nameLen = view.getUint16(offset + 26, true);
    const extraLen = view.getUint16(offset + 28, true);
    const entryName = decoder.decode(uint8.subarray(offset + 30, offset + 30 + nameLen)).replace(/^\/+/, '');
    const dataStart = offset + 30 + nameLen + extraLen;
    const dataEnd = dataStart + compSize;
    const slice = uint8.subarray(dataStart, Math.min(uint8.length, dataEnd));
    if (!entryName.endsWith('/')) {
      if (compMethod === 0) files.set(entryName, slice);
      else if (compMethod === 8) files.set(entryName, await inflateRawBytes(slice));
    }
    offset = dataEnd;
  }
  return files;
}

function parseSharedStringsXml(xmlText) {
  const out = [];
  const siRe = /<(?:\w+:)?si(?:\s[^>]*)?>([\s\S]*?)<\/(?:\w+:)?si>/g;
  let m;
  while ((m = siRe.exec(xmlText)) !== null) {
    const inner = m[1];
    let text = '';
    const tRe = /<(?:\w+:)?t(?:\s[^>]*)?>([\s\S]*?)<\/(?:\w+:)?t>/g;
    let tm;
    while ((tm = tRe.exec(inner)) !== null) {
      text += decodeXmlEntities(tm[1]);
    }
    out.push(text);
  }
  return out;
}

function parseWorkbookRelsXml(xmlText) {
  const map = new Map();
  const relRe = /<(?:\w+:)?Relationship\b([^>]*)\/?\s*>/g;
  let m;
  while ((m = relRe.exec(xmlText)) !== null) {
    const attrs = parseXmlAttributes(m[1]);
    const id = attrs.Id || '';
    const target = String(attrs.Target || '').replace(/^\/+/, '');
    if (id && target) {
      map.set(id, target.startsWith('xl/') ? target : `xl/${target}`);
    }
  }
  return map;
}

function parseWorkbookSheetsXml(xmlText, rels) {
  const list = [];
  const sheetRe = /<(?:\w+:)?sheet\b([^>]*)\/?\s*>/g;
  let m;
  let idx = 0;
  while ((m = sheetRe.exec(xmlText)) !== null) {
    const attrs = parseXmlAttributes(m[1]);
    const name = attrs.name || `Hoja ${idx + 1}`;
    const rId = attrs['r:id'] || attrs.id || '';
    const target = rels.get(rId) || `xl/worksheets/sheet${idx + 1}.xml`;
    list.push({ name, target });
    idx += 1;
  }
  return list;
}

function columnIndexFromRef(ref) {
  let col = 0;
  for (let i = 0; i < ref.length; i++) {
    const ch = ref.charCodeAt(i);
    if (ch >= 65 && ch <= 90) col = col * 26 + (ch - 64);
    else if (ch >= 97 && ch <= 122) col = col * 26 + (ch - 96);
    else break;
  }
  return Math.max(0, col - 1);
}

function parseWorksheetXml(xmlText, sharedStrings) {
  const rowMap = new Map();
  let maxRowIdx = -1;
  let maxColIdx = 0;

  const rowRe = /<(?:\w+:)?row\b([^>]*)>([\s\S]*?)<\/(?:\w+:)?row>/g;
  let rm;
  while ((rm = rowRe.exec(xmlText)) !== null) {
    const rowAttrs = parseXmlAttributes(rm[1]);
    const rAttr = parseInt(rowAttrs.r || '', 10);
    const rowIdx = Number.isInteger(rAttr) && rAttr >= 1 ? rAttr - 1 : maxRowIdx + 1;
    if (rowIdx > maxRowIdx) maxRowIdx = rowIdx;
    const cellMap = rowMap.get(rowIdx) || new Map();
    rowMap.set(rowIdx, cellMap);

    let fallbackCol = 0;
    const rowBody = rm[2];
    const cellRe = /<(?:\w+:)?c\b([^>]*?)(?:\/>|>([\s\S]*?)<\/(?:\w+:)?c>)/g;
    let cm;
    while ((cm = cellRe.exec(rowBody)) !== null) {
      const attrs = parseXmlAttributes(cm[1]);
      const colIdx = attrs.r ? columnIndexFromRef(attrs.r) : fallbackCol;
      fallbackCol = colIdx + 1;
      if (colIdx > maxColIdx) maxColIdx = colIdx;

      const body = cm[2] || '';
      const cellType = attrs.t || '';
      let val = '';
      if (cellType === 'inlineStr') {
        const tRe = /<(?:\w+:)?t(?:\s[^>]*)?>([\s\S]*?)<\/(?:\w+:)?t>/g;
        let tm;
        while ((tm = tRe.exec(body)) !== null) {
          val += decodeXmlEntities(tm[1]);
        }
      } else {
        const vm = /<(?:\w+:)?v(?:\s[^>]*)?>([\s\S]*?)<\/(?:\w+:)?v>/.exec(body);
        const rawV = vm ? decodeXmlEntities(vm[1]) : '';
        if (cellType === 's') {
          const sIdx = parseInt(rawV.trim(), 10);
          val = Number.isInteger(sIdx) && sIdx >= 0 && sIdx < sharedStrings.length ? sharedStrings[sIdx] : '';
        } else if (cellType === 'b') {
          val = rawV.trim() === '1' ? 'TRUE' : 'FALSE';
        } else if (cellType === 'e') {
          val = '';
        } else {
          val = rawV;
        }
      }
      cellMap.set(colIdx, val);
    }
  }

  if (maxRowIdx < 0) return [];
  const colCount = maxColIdx + 1;
  const rows = [];
  for (let r = 0; r <= maxRowIdx; r++) {
    const cellMap = rowMap.get(r);
    if (!cellMap || cellMap.size === 0) {
      rows.push([]);
    } else {
      const arr = new Array(colCount).fill('');
      for (const [c, v] of cellMap.entries()) {
        if (c >= 0 && c < colCount) arr[c] = v;
      }
      rows.push(arr);
    }
  }
  return rows;
}

function parseCsvTables(bytes, fileName) {
  let text = new TextDecoder('utf-8').decode(bytes);
  if (text.charCodeAt(0) === 0xfeff) text = text.slice(1);
  const sampleLines = text
    .split(/\r?\n/)
    .filter((l) => l.trim().length > 0)
    .slice(0, 5);
  if (sampleLines.length === 0) return [];

  let delimiter = ',';
  let bestCount = -1;
  for (const delim of [';', ',', '\t']) {
    const cnt = sampleLines.reduce((acc, l) => acc + l.split(delim).length - 1, 0);
    if (cnt > bestCount) {
      bestCount = cnt;
      delimiter = delim;
    }
  }

  const rows = [];
  let row = [];
  let cell = '';
  let inQuotes = false;
  for (let i = 0; i < text.length; i++) {
    const ch = text[i];
    if (inQuotes) {
      if (ch === '"') {
        if (i + 1 < text.length && text[i + 1] === '"') {
          cell += '"';
          i += 1;
        } else {
          inQuotes = false;
        }
      } else {
        cell += ch;
      }
    } else if (ch === '"') {
      inQuotes = true;
    } else if (ch === delimiter) {
      row.push(cell);
      cell = '';
    } else if (ch === '\r') {
      if (i + 1 < text.length && text[i + 1] === '\n') i += 1;
      row.push(cell);
      cell = '';
      rows.push(row);
      row = [];
    } else if (ch === '\n') {
      row.push(cell);
      cell = '';
      rows.push(row);
      row = [];
    } else {
      cell += ch;
    }
  }
  if (cell.length > 0 || row.length > 0) {
    row.push(cell);
    rows.push(row);
  }
  const title = String(fileName || 'CSV').replace(/\.[^.]+$/, '') || 'CSV';
  return [{ sheetName: title, rows }];
}

function matchHeaderField(rawHeader) {
  const norm = normalizeToken(rawHeader);
  if (!norm) return null;
  if (norm.includes('stock min') || norm.includes('minimo de alerta') || (norm.includes('minimo') && !norm.includes('inicial'))) {
    return 'MIN_STOCK';
  }
  if (
    norm.includes('stock inicial') ||
    norm.includes('ingreso inicial') ||
    norm.includes('cantidad inicial') ||
    norm === 'stock' ||
    norm === 'cantidad' ||
    norm.includes('stock actual') ||
    norm === 'saldo'
  ) {
    return 'QUANTITY';
  }
  if (norm.includes('fabricac') || norm.includes('fabrica')) return 'MFG_DATE';
  if (norm.includes('vencimiento') || norm.includes('caducidad') || norm.includes('expirac') || norm === 'vence') {
    return 'EXP_DATE';
  }
  if (norm.includes('serie') || norm.includes('lote') || norm.includes('codigo') || norm === 'cod' || norm === 'sku') {
    return 'CODE';
  }
  if (norm.includes('ubicac') || norm.includes('estante') || norm.includes('rack') || norm.includes('pasillo') || norm.includes('posicion') || norm === 'sector') {
    return 'LOCATION';
  }
  if (norm.includes('control')) return 'CONTROL_TYPE';
  if (norm.includes('unidad') || norm === 'um' || norm === 'u m' || norm === 'unid' || norm.includes('medida')) {
    return 'UNIT';
  }
  if (norm.includes('categor') || norm === 'rubro' || norm === 'familia') return 'CATEGORY';
  if (norm.includes('marca') || norm === 'fabricante' || norm === 'brand') return 'BRAND';
  if (
    norm.includes('descrip') ||
    norm.includes('nombre') ||
    norm.includes('articul') ||
    norm === 'item' ||
    norm === 'producto' ||
    norm === 'material'
  ) {
    return 'NAME';
  }
  if (norm === 'grupo' || norm.includes('agrupac')) return 'GROUP_NAME';
  if (norm.includes('nota') || norm.includes('observac') || norm.includes('detalle')) return 'NOTES';
  return null;
}

function detectHeaderRow(rows) {
  const maxScan = Math.min(rows.length, 30);
  let best = null;
  for (let r = 0; r < maxScan; r++) {
    const row = rows[r] || [];
    if (row.filter((c) => String(c || '').trim() !== '').length < 2) continue;
    const colMap = {};
    for (let c = 0; c < row.length; c++) {
      const rawCell = row[c];
      if (!String(rawCell || '').trim()) continue;
      const field = matchHeaderField(rawCell);
      if (field && colMap[field] === undefined) {
        colMap[field] = c;
      }
    }
    const colCount = Object.keys(colMap).length;
    if (colMap.NAME !== undefined && colCount >= 2) {
      const score = colCount * 10 + 15;
      if (!best || score > best.score) {
        best = { headerRowIndex: r, colMap, score };
      }
    }
  }
  return best;
}

function sheetBonus(sheetName, idx) {
  const norm = normalizeToken(sheetName);
  let bonus = idx === 0 ? 2 : 0;
  if (norm.includes('inventario') || norm.includes('bodega') || norm.includes('stock') || norm.includes('extraido')) {
    bonus += 8;
  }
  if (norm.includes('resumen') || norm.includes('summary') || norm.includes('dashboard') || norm.includes('grafico')) {
    bonus -= 6;
  }
  return bonus;
}

function normalizeCategoryFromExcel(raw) {
  const clean = String(raw || '').trim();
  if (!clean) return { category: 'CONSUMIBLES', warn: null };
  const norm = normalizeToken(clean);
  if (norm.includes('consumib') || norm.includes('insumo') || norm.includes('pintura') || norm.includes('adhesiv') || norm.includes('fibra')) {
    return { category: 'CONSUMIBLES', warn: null };
  }
  if (norm.includes('herramient') || norm.includes('tool')) return { category: 'HERRAMIENTAS', warn: null };
  if (norm.includes('accesor') || norm.includes('mosquet') || norm.includes('esling') || norm.includes('aparej')) {
    return { category: 'ACCESORIOS', warn: null };
  }
  if (norm === 'epp' || norm.includes('epps') || norm.includes('seguridad') || norm.includes('protecc')) {
    return { category: 'EPP', warn: null };
  }
  if (norm.includes('comput') || norm.includes('informatic') || norm === 'ti' || norm.includes('laptop')) {
    return { category: 'EQUIPO_COMPUTACIONAL', warn: null };
  }
  if (norm.includes('repuesto') || norm.includes('otro')) {
    return { category: 'REPUESTO_OTRO', warn: null };
  }
  return { category: 'REPUESTO_OTRO', warn: `Categoría "${clean}" asignada a Repuesto/Otro` };
}

function normalizeUnitFromExcel(raw) {
  const clean = String(raw || '').trim();
  if (!clean) return { unit: 'Unid', warn: null };
  const norm = normalizeToken(clean);
  if (['unid', 'unidad', 'unidades', 'und', 'u', 'ud', 'uds', 'pza', 'pieza', 'piezas', 'ea'].includes(norm)) {
    return { unit: 'Unid', warn: null };
  }
  if (['par', 'pares', 'pr'].includes(norm)) return { unit: 'Par', warn: null };
  if (['caja', 'cajas', 'cj', 'box'].includes(norm)) return { unit: 'Caja', warn: null };
  if (['rollo', 'rollos', 'rl'].includes(norm)) return { unit: 'Rollo', warn: null };
  if (['kg', 'kilo', 'kilos', 'kilogramo', 'kilogramos'].includes(norm)) return { unit: 'kg', warn: null };
  if (['lt', 'lts', 'l', 'litro', 'litros'].includes(norm)) return { unit: 'lt', warn: null };
  if (['m2', 'm 2', 'mt2', 'metro cuadrado', 'metros cuadrados'].includes(norm)) return { unit: 'm2', warn: null };
  if (['m', 'mt', 'mts', 'metro', 'metros'].includes(norm)) return { unit: 'm', warn: null };
  if (['set', 'kit', 'juego', 'juegos'].includes(norm)) return { unit: 'set', warn: null };
  return { unit: 'Unid', warn: `Unidad "${clean}" normalizada a Unid` };
}

function parseNumericStock(raw, label) {
  const cleanRaw = String(raw || '').trim();
  if (!cleanRaw) return { value: 0, warn: null, fatal: null };
  const compact = cleanRaw.replace(/\s+/g, '');
  let normalized = compact;
  if (/^-?\d{1,3}(,\d{3})+$/.test(compact)) normalized = compact.replace(/,/g, '');
  else if (/^-?\d{1,3}(\.\d{3})+,\d+$/.test(compact)) normalized = compact.replace(/\./g, '').replace(',', '.');
  else if (/^-?\d+(,\d{1,2})$/.test(compact)) normalized = compact.replace(',', '.');
  else if (compact.includes(',') && compact.includes('.')) normalized = compact.replace(/,/g, '');
  else normalized = compact.replace(',', '.');

  const num = Number(normalized);
  if (!Number.isFinite(num)) {
    return { value: 0, warn: null, fatal: `${label} inválido: "${cleanRaw}"` };
  }
  if (num < 0) return { value: 0, warn: `${label} negativo (${cleanRaw}) ajustado a 0`, fatal: null };
  if (num > 1000000) return { value: 1000000, warn: `${label} excede el máximo (ajustado a 1,000,000)`, fatal: null };
  return { value: Math.round(num * 100) / 100, warn: null, fatal: null };
}

function parseExcelOrTextDate(raw, label) {
  const trimmed = String(raw || '').trim();
  if (!trimmed) return { iso: '', warn: null };

  const isoMatch = /^(\d{4})[-/](\d{1,2})[-/](\d{1,2})/.exec(trimmed);
  if (isoMatch) {
    const y = parseInt(isoMatch[1], 10);
    const mo = parseInt(isoMatch[2], 10);
    const d = parseInt(isoMatch[3], 10);
    if (y >= 1950 && y <= 2100 && mo >= 1 && mo <= 12 && d >= 1 && d <= 31) {
      return { iso: `${y}-${String(mo).padStart(2, '0')}-${String(d).padStart(2, '0')}`, warn: null };
    }
  }

  const latMatch = /^(\d{1,2})[/-](\d{1,2})[/-](\d{4})$/.exec(trimmed);
  if (latMatch) {
    const d = parseInt(latMatch[1], 10);
    const mo = parseInt(latMatch[2], 10);
    const y = parseInt(latMatch[3], 10);
    if (y >= 1950 && y <= 2100 && mo >= 1 && mo <= 12 && d >= 1 && d <= 31) {
      return { iso: `${y}-${String(mo).padStart(2, '0')}-${String(d).padStart(2, '0')}`, warn: null };
    }
  }

  const serial = Number(trimmed.replace(',', '.'));
  if (Number.isFinite(serial) && serial >= 1000 && serial <= 100000) {
    const utcMs = Date.UTC(1899, 11, 30) + Math.floor(serial) * 86400000;
    const d = new Date(utcMs);
    const y = d.getUTCFullYear();
    const mo = String(d.getUTCMonth() + 1).padStart(2, '0');
    const day = String(d.getUTCDate()).padStart(2, '0');
    return { iso: `${y}-${mo}-${day}`, warn: null };
  }

  return { iso: '', warn: `${label} con formato no reconocido: "${trimmed}" (se omitió)` };
}

function normalizeSerial(raw) {
  const t = String(raw || '').trim();
  if (/^\d+\.0+$/.test(t)) return t.split('.')[0];
  return t;
}

export async function parseInventoryExcelBuffer(arrayBuffer, fileName = 'Inventario.xlsx') {
  const bytes = arrayBuffer instanceof Uint8Array ? arrayBuffer : new Uint8Array(arrayBuffer);
  if (!bytes || bytes.length === 0) throw new Error('El archivo está vacío.');
  if (bytes.length > MAX_FILE_BYTES) throw new Error('El archivo supera el límite de 16 MB.');

  const isZip = bytes.length >= 4 && bytes[0] === 0x50 && bytes[1] === 0x4b && bytes[2] === 0x03 && bytes[3] === 0x04;
  let tables = [];
  if (isZip) {
    const entries = await extractZipEntries(bytes);
    const decoder = new TextDecoder('utf-8');
    const sharedStrings = entries.has('xl/sharedStrings.xml')
      ? parseSharedStringsXml(decoder.decode(entries.get('xl/sharedStrings.xml')))
      : [];
    const rels = entries.has('xl/_rels/workbook.xml.rels')
      ? parseWorkbookRelsXml(decoder.decode(entries.get('xl/_rels/workbook.xml.rels')))
      : new Map();
    const sheetRefs = entries.has('xl/workbook.xml')
      ? parseWorkbookSheetsXml(decoder.decode(entries.get('xl/workbook.xml')), rels)
      : [...entries.keys()]
          .filter((k) => k.startsWith('xl/worksheets/sheet') && k.endsWith('.xml'))
          .sort()
          .map((target, idx) => ({ name: `Hoja ${idx + 1}`, target }));

    for (const sRef of sheetRefs) {
      const sheetBytes = entries.get(sRef.target) || entries.get(sRef.target.toLowerCase());
      if (!sheetBytes) continue;
      const rows = parseWorksheetXml(decoder.decode(sheetBytes), sharedStrings);
      if (rows.length > 0) tables.push({ sheetName: sRef.name, rows });
    }
  } else {
    tables = parseCsvTables(bytes, fileName);
  }

  if (tables.length === 0) throw new Error('No se encontraron hojas con datos en el archivo.');

  let bestSheet = null;
  let bestDet = null;
  let bestScore = -Infinity;
  tables.forEach((tbl, idx) => {
    const det = detectHeaderRow(tbl.rows);
    if (!det) return;
    const total = det.score + sheetBonus(tbl.sheetName, idx);
    if (total > bestScore) {
      bestScore = total;
      bestSheet = tbl;
      bestDet = det;
    }
  });

  if (!bestSheet || !bestDet) {
    throw new Error('No se detectaron columnas de inventario válidas (Descripción, Categoría, Stock, etc.).');
  }

  const colMap = bestDet.colMap;
  const parsedRows = [];
  const issues = [];
  const brandsMap = new Map();
  const cell = (row, field) => (colMap[field] === undefined ? '' : String(row[colMap[field]] || '').trim());

  for (let r = bestDet.headerRowIndex + 1; r < bestSheet.rows.length; r++) {
    const row = bestSheet.rows[r] || [];
    const excelRow = r + 1;
    if (row.every((c) => !String(c || '').trim())) continue;

    const rawName = cell(row, 'NAME');
    const rawCode = cell(row, 'CODE');
    const rawBrand = cell(row, 'BRAND');
    const rawLocation = cell(row, 'LOCATION');
    const rawCat = cell(row, 'CATEGORY');
    const rawUnit = cell(row, 'UNIT');
    const rawCtrl = cell(row, 'CONTROL_TYPE');
    const rawMfg = cell(row, 'MFG_DATE');
    const rawExp = cell(row, 'EXP_DATE');
    const rawQty = cell(row, 'QUANTITY');
    const rawMin = cell(row, 'MIN_STOCK');
    const rawGroup = cell(row, 'GROUP_NAME');
    const rawNotes = cell(row, 'NOTES');

    if (!rawName) {
      if (rawQty || rawCode || rawBrand) {
        issues.push({
          rowNumber: excelRow,
          severity: 'ERROR',
          itemName: rawCode || '(Sin descripción)',
          message: 'Fila omitida: falta Descripción/Nombre del ítem.',
        });
      }
      continue;
    }
    const normName = normalizeToken(rawName);
    if (['total', 'totales', 'resumen'].includes(normName)) continue;

    const rowWarns = [];
    const cleanName = rawName.replace(/\s+/g, ' ').trim().slice(0, 80);
    const cleanCode = normalizeSerial(rawCode).slice(0, 40);
    const cleanBrand = rawBrand.replace(/\s+/g, ' ').trim().slice(0, 60);
    const cleanLocation = rawLocation.replace(/\s+/g, ' ').trim().slice(0, 60);
    const cleanGroup = rawGroup.replace(/\s+/g, ' ').trim().slice(0, 80);
    const cleanNotes = rawNotes.replace(/\s+/g, ' ').trim().slice(0, 200);

    const catRes = normalizeCategoryFromExcel(rawCat);
    if (catRes.warn) rowWarns.push(catRes.warn);

    const unitRes = normalizeUnitFromExcel(rawUnit);
    if (unitRes.warn) rowWarns.push(unitRes.warn);

    const qtyRes = parseNumericStock(rawQty, 'Stock Inicial');
    if (qtyRes.fatal) {
      issues.push({ rowNumber: excelRow, severity: 'ERROR', itemName: cleanName, message: qtyRes.fatal });
      continue;
    }
    if (qtyRes.warn) rowWarns.push(qtyRes.warn);

    const minRes = parseNumericStock(rawMin, 'Stock Mínimo');
    if (minRes.fatal) rowWarns.push(`${minRes.fatal} (se usará 0)`);
    else if (minRes.warn) rowWarns.push(minRes.warn);
    const safeMin = minRes.fatal ? 0 : minRes.value;

    const mfgRes = parseExcelOrTextDate(rawMfg, 'F. Fabricación');
    if (mfgRes.warn) rowWarns.push(mfgRes.warn);
    const expRes = parseExcelOrTextDate(rawExp, 'F. Vencimiento');
    if (expRes.warn) rowWarns.push(expRes.warn);

    const ctrlId = normalizeToken(rawCtrl).includes('control') ? 'CONTROLADO' : 'NORMAL';
    const ctrlReason =
      ctrlId === 'CONTROLADO' ? (expRes.iso ? 'BOTH' : 'STOCK') : '';
    const condition =
      inventoryCategoryMeta(catRes.category).id === 'CONSUMIBLES'
        ? ''
        : inventoryConditionMeta('BUENO', catRes.category)?.id || 'BUENO';

    if (cleanBrand) {
      const bKey = cleanBrand.toLowerCase();
      if (!brandsMap.has(bKey)) brandsMap.set(bKey, cleanBrand);
    }

    for (const w of rowWarns) {
      issues.push({ rowNumber: excelRow, severity: 'WARN', itemName: cleanName, message: w });
    }

    parsedRows.push({
      rowNumber: excelRow,
      warnings: rowWarns,
      item: {
        id: '',
        name: cleanName,
        code: cleanCode,
        category: inventoryCategoryMeta(catRes.category).id,
        quantity: qtyRes.value,
        unit: inventoryUnitMeta(unitRes.unit).id,
        brand: cleanBrand,
        area: 'Bodega',
        location: cleanLocation,
        groupName: cleanGroup,
        condition,
        controlType: inventoryControlTypeMeta(ctrlId).id,
        controlReason: ctrlReason,
        minStock: safeMin,
        manufacturingDate: mfgRes.iso,
        expiryDate: expRes.iso,
        expiryAlertDays: 30,
        photoUrl: '',
        notes: cleanNotes,
      },
    });
  }

  if (parsedRows.length === 0) {
    throw new Error(`La hoja "${bestSheet.sheetName}" no contiene filas válidas para importar.`);
  }

  const mappedColumns = {};
  for (const [field, idx] of Object.entries(colMap)) {
    const rawH = String(bestSheet.rows[bestDet.headerRowIndex]?.[idx] || '')
      .replace(/\s+/g, ' ')
      .trim();
    mappedColumns[EXCEL_FIELDS[field] || field] = rawH;
  }

  return {
    fileName: String(fileName || 'Inventario.xlsx').slice(0, 160),
    sheetName: bestSheet.sheetName,
    allSheetNames: tables.map((t) => t.sheetName),
    headerRowNumber: bestDet.headerRowIndex + 1,
    mappedColumns,
    parsedRows,
    issues,
    uniqueBrands: [...brandsMap.values()].sort((a, b) => a.localeCompare(b)),
  };
}
