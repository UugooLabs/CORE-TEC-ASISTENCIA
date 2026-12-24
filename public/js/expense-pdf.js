import {
  EXPENSE_CATEGORIES,
  computeExpenseReportTotals,
  extractExpensePeriodMonth,
  formatClpCurrency,
  formatIsoDateToDashDdMmYyyy,
} from './models.js';
import {
  CORETEC_LOGO_HEIGHT,
  CORETEC_LOGO_RGB_FLATE_BASE64,
  CORETEC_LOGO_WIDTH,
} from './coretec-logo-png.js';

// Official CORE-TEC ADM-FO-04 v02 / ADM-FO-06 v02 Palette
const RGB_GREEN = [46 / 255, 107 / 255, 62 / 255]; // #2E6B3E
const RGB_MINT = [226 / 255, 239 / 255, 218 / 255]; // #E2EFDA
const RGB_YELLOW = [255 / 255, 249 / 255, 196 / 255]; // #FFF9C4
const RGB_GRAY_BG = [243 / 255, 244 / 255, 246 / 255]; // #F3F4F6
const RGB_RED_BG = [254 / 255, 226 / 255, 226 / 255]; // #FEE2E2
const RGB_AMBER_BG = [254 / 255, 243 / 255, 199 / 255]; // #FEF3C7
const RGB_AMBER_BORDER = [180 / 255, 83 / 255, 9 / 255]; // #B45309
const RGB_DARK = [17 / 255, 24 / 255, 39 / 255]; // #111827
const RGB_MUTED = [75 / 255, 85 / 255, 99 / 255]; // #4B5563
const RGB_BLUE_INPUT = [11 / 255, 61 / 255, 145 / 255]; // #0B3D91
const RGB_RED = [220 / 255, 38 / 255, 38 / 255]; // #DC2626
const RGB_BORDER = [156 / 255, 163 / 255, 175 / 255]; // #9CA3AF
const RGB_WHITE = [1, 1, 1];

const PAGE_W = 595.28; // A4 Portrait
const PAGE_H = 841.89;
const MARGIN_X = 28;
const CONTENT_W = PAGE_W - MARGIN_X * 2;

const WIN_ANSI_EXTRA = {
  0x20ac: 0x80, // €
  0x201a: 0x82,
  0x201e: 0x84,
  0x2026: 0x85, // …
  0x2013: 0x96, // –
  0x2014: 0x97, // —
  0x2018: 0x91,
  0x2019: 0x92,
  0x201c: 0x93,
  0x201d: 0x94,
  0x2022: 0x95, // •
};

function sanitizePdfText(raw) {
  return String(raw ?? '')
    .replace(/\u2713|\u2714|\u2705/g, '[OK]')
    .replace(/\u2610/g, '[ ]')
    .replace(/\u2611|\u2612/g, '[X]')
    .replace(/[\r\n\t]+/g, ' ')
    .replace(/[\u{1F000}-\u{1FFFF}]/gu, '')
    .replace(/[\u2600-\u27BF]/g, '')
    .trim();
}

function encodeWinAnsiBytes(text) {
  const str = sanitizePdfText(text);
  const out = [];
  for (let i = 0; i < str.length; i += 1) {
    const code = str.charCodeAt(i);
    if (code >= 0x20 && code <= 0x7e) {
      out.push(code);
    } else if (code >= 0xa0 && code <= 0xff) {
      out.push(code);
    } else if (WIN_ANSI_EXTRA[code] !== undefined) {
      out.push(WIN_ANSI_EXTRA[code]);
    } else {
      out.push(0x3f); // '?'
    }
  }
  return new Uint8Array(out);
}

function pdfLiteralBytes(text) {
  const bytes = encodeWinAnsiBytes(text);
  const chunks = ['('];
  for (let i = 0; i < bytes.length; i += 1) {
    const b = bytes[i];
    if (b === 0x28 || b === 0x29 || b === 0x5c) {
      chunks.push('\\' + String.fromCharCode(b));
    } else if (b < 0x20 || b > 0x7e) {
      chunks.push('\\' + b.toString(8).padStart(3, '0'));
    } else {
      chunks.push(String.fromCharCode(b));
    }
  }
  chunks.push(')');
  return chunks.join('');
}

function approxTextWidth(text, fontSize, isBold = false) {
  const s = sanitizePdfText(text);
  let w = 0;
  for (let i = 0; i < s.length; i += 1) {
    const ch = s[i];
    if ('ilIjtf.,:;!| '.includes(ch)) w += 0.28;
    else if ('mwMW@%'.includes(ch)) w += 0.78;
    else if (ch >= 'A' && ch <= 'Z') w += 0.64;
    else w += 0.52;
  }
  return w * fontSize * (isBold ? 1.05 : 1.0);
}

function wrapText(text, maxWidth, fontSize, isBold = false, maxLines = 4) {
  const clean = sanitizePdfText(text);
  if (!clean) return [''];
  const words = clean.split(/\s+/).filter(Boolean);
  const lines = [];
  let current = '';
  for (const word of words) {
    const candidate = current ? `${current} ${word}` : word;
    if (approxTextWidth(candidate, fontSize, isBold) <= maxWidth) {
      current = candidate;
    } else {
      if (current) lines.push(current);
      if (approxTextWidth(word, fontSize, isBold) > maxWidth) {
        let slice = '';
        for (const ch of word) {
          if (approxTextWidth(slice + ch, fontSize, isBold) > maxWidth && slice) {
            lines.push(slice);
            slice = ch;
          } else {
            slice += ch;
          }
        }
        current = slice;
      } else {
        current = word;
      }
      if (lines.length >= maxLines) break;
    }
  }
  if (current && lines.length < maxLines) lines.push(current);
  if (lines.length === maxLines && words.join(' ').length > lines.join(' ').length) {
    const last = lines[maxLines - 1];
    lines[maxLines - 1] = last.length > 3 ? `${last.slice(0, -2)}...` : last;
  }
  return lines.length ? lines : [''];
}

function base64ToUint8Array(b64) {
  const clean = String(b64 || '').replace(/[^A-Za-z0-9+/=]/g, '');
  if (!clean) return new Uint8Array(0);
  if (typeof Buffer !== 'undefined') {
    return new Uint8Array(Buffer.from(clean, 'base64'));
  }
  const bin = atob(clean);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i += 1) out[i] = bin.charCodeAt(i);
  return out;
}

function parseJpegDimensions(bytes) {
  if (!bytes || bytes.length < 4 || bytes[0] !== 0xff || bytes[1] !== 0xd8) return null;
  let i = 2;
  while (i + 3 < bytes.length) {
    if (bytes[i] !== 0xff) {
      i += 1;
      continue;
    }
    const marker = bytes[i + 1];
    if (marker === 0xd8 || marker === 0xd9 || marker === 0x01 || (marker >= 0xd0 && marker <= 0xd7)) {
      i += 2;
      continue;
    }
    const segLen = (bytes[i + 2] << 8) | bytes[i + 3];
    if (segLen < 2) break;
    if (
      marker === 0xc0 ||
      marker === 0xc1 ||
      marker === 0xc2 ||
      marker === 0xc3 ||
      marker === 0xc5 ||
      marker === 0xc6 ||
      marker === 0xc7
    ) {
      if (i + 9 < bytes.length) {
        const height = (bytes[i + 5] << 8) | bytes[i + 6];
        const width = (bytes[i + 7] << 8) | bytes[i + 8];
        const components = bytes[i + 9];
        if (width > 0 && height > 0) {
          return { width, height, components };
        }
      }
      break;
    }
    i += 2 + segLen;
  }
  return null;
}

async function sourceToUint8Array(src) {
  if (!src) return null;
  if (src instanceof Uint8Array) return src;
  if (typeof ArrayBuffer !== 'undefined' && src instanceof ArrayBuffer) return new Uint8Array(src);
  if (typeof src === 'string') {
    const trimmed = src.trim();
    if (!trimmed) return null;
    if (trimmed.startsWith('data:')) {
      const idx = trimmed.indexOf('base64,');
      if (idx >= 0) return base64ToUint8Array(trimmed.slice(idx + 7));
    }
    return null;
  }
  if (typeof src === 'object' && typeof src.arrayBuffer === 'function') {
    const ab = await src.arrayBuffer();
    return new Uint8Array(ab);
  }
  if (typeof src === 'object' && src.file) {
    return sourceToUint8Array(src.file);
  }
  if (typeof src === 'object' && src.blob) {
    return sourceToUint8Array(src.blob);
  }
  if (typeof src === 'object' && src.dataUrl) {
    return sourceToUint8Array(src.dataUrl);
  }
  if (typeof src === 'object' && src.previewUrl) {
    return sourceToUint8Array(src.previewUrl);
  }
  if (typeof src === 'object' && (src.contentBase64 || src.imageBase64)) {
    return base64ToUint8Array(src.contentBase64 || src.imageBase64);
  }
  return null;
}

async function rasterSourceToJpegInBrowser(src, maxEdge = 1600, quality = 0.84) {
  if (typeof document === 'undefined') return null;
  try {
    let blob = null;
    if (src instanceof Blob) {
      blob = src;
    } else if (typeof src === 'string' && src.startsWith('data:')) {
      const resp = await fetch(src);
      blob = await resp.blob();
    } else if (src instanceof Uint8Array) {
      blob = new Blob([src]);
    }
    if (!blob) return null;

    let imgW = 0;
    let imgH = 0;
    let drawFn = null;
    let cleanup = () => {};

    if (typeof createImageBitmap === 'function') {
      try {
        const bmp = await createImageBitmap(blob, { imageOrientation: 'from-image' });
        imgW = bmp.width;
        imgH = bmp.height;
        drawFn = (ctx, w, h) => ctx.drawImage(bmp, 0, 0, w, h);
        cleanup = () => bmp.close?.();
      } catch {
        drawFn = null;
      }
    }
    if (!drawFn) {
      const objUrl = URL.createObjectURL(blob);
      const img = await new Promise((resolve, reject) => {
        const el = new Image();
        el.onload = () => resolve(el);
        el.onerror = () => reject(new Error('No se pudo cargar imagen para PDF.'));
        el.src = objUrl;
      });
      imgW = img.naturalWidth || img.width || 400;
      imgH = img.naturalHeight || img.height || 300;
      drawFn = (ctx, w, h) => ctx.drawImage(img, 0, 0, w, h);
      cleanup = () => URL.revokeObjectURL(objUrl);
    }

    try {
      const scale = Math.min(1, maxEdge / Math.max(1, imgW, imgH));
      const w = Math.max(1, Math.round(imgW * scale));
      const h = Math.max(1, Math.round(imgH * scale));
      const canvas = document.createElement('canvas');
      canvas.width = w;
      canvas.height = h;
      const ctx = canvas.getContext('2d');
      ctx.fillStyle = '#FFFFFF';
      ctx.fillRect(0, 0, w, h);
      drawFn(ctx, w, h);
      const outBlob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', quality));
      if (!outBlob) return null;
      const bytes = new Uint8Array(await outBlob.arrayBuffer());
      return {
        bytes,
        width: w,
        height: h,
        colorSpace: '/DeviceRGB',
        filter: '/DCTDecode',
      };
    } finally {
      cleanup();
    }
  } catch {
    return null;
  }
}

export async function preparePdfImage(src, { maxEdge = 1600, quality = 0.84 } = {}) {
  if (!src) return null;
  const rawBytes = await sourceToUint8Array(src);
  if (rawBytes && rawBytes.length > 4) {
    const jpegMeta = parseJpegDimensions(rawBytes);
    if (jpegMeta) {
      return {
        bytes: rawBytes,
        width: jpegMeta.width,
        height: jpegMeta.height,
        colorSpace: jpegMeta.components === 1 ? '/DeviceGray' : '/DeviceRGB',
        filter: '/DCTDecode',
      };
    }
  }
  const browserConverted = await rasterSourceToJpegInBrowser(src, maxEdge, quality);
  if (browserConverted) return browserConverted;
  return null;
}

class PdfDocBuilder {
  constructor() {
    this.pages = [];
    this.images = []; // { name, bytes, width, height, colorSpace, filter }
    this.logoImageName = null;
    const logoBytes = base64ToUint8Array(CORETEC_LOGO_RGB_FLATE_BASE64);
    if (logoBytes.length > 0) {
      this.logoImageName = this.registerImage({
        bytes: logoBytes,
        width: CORETEC_LOGO_WIDTH,
        height: CORETEC_LOGO_HEIGHT,
        colorSpace: '/DeviceRGB',
        filter: '/FlateDecode',
      });
    }
  }

  registerImage(imgObj) {
    if (!imgObj || !imgObj.bytes || imgObj.bytes.length === 0) return null;
    const name = `/Im${this.images.length + 1}`;
    this.images.push({ name, ...imgObj });
    return name;
  }

  addPage() {
    const ops = [];
    this.pages.push(ops);
    return ops;
  }

  // Y in top-down coordinates (0 = top of page, PAGE_H = bottom)
  rect(ops, x, topY, w, h, { fill = null, stroke = null, lineWidth = 0.6 } = {}) {
    const pdfY = PAGE_H - topY - h;
    ops.push('q');
    if (lineWidth) ops.push(`${lineWidth.toFixed(2)} w`);
    if (fill) ops.push(`${fill[0].toFixed(3)} ${fill[1].toFixed(3)} ${fill[2].toFixed(3)} rg`);
    if (stroke) ops.push(`${stroke[0].toFixed(3)} ${stroke[1].toFixed(3)} ${stroke[2].toFixed(3)} RG`);
    ops.push(`${x.toFixed(2)} ${pdfY.toFixed(2)} ${w.toFixed(2)} ${h.toFixed(2)} re`);
    if (fill && stroke) ops.push('B');
    else if (fill) ops.push('f');
    else if (stroke) ops.push('S');
    ops.push('Q');
  }

  line(ops, x1, topY1, x2, topY2, { stroke = RGB_BORDER, lineWidth = 0.7 } = {}) {
    const py1 = PAGE_H - topY1;
    const py2 = PAGE_H - topY2;
    ops.push('q');
    ops.push(`${lineWidth.toFixed(2)} w`);
    ops.push(`${stroke[0].toFixed(3)} ${stroke[1].toFixed(3)} ${stroke[2].toFixed(3)} RG`);
    ops.push(`${x1.toFixed(2)} ${py1.toFixed(2)} m ${x2.toFixed(2)} ${py2.toFixed(2)} l S`);
    ops.push('Q');
  }

  checkmark(ops, x, topY, size = 8, stroke = RGB_GREEN) {
    const py = PAGE_H - topY;
    ops.push('q');
    ops.push('1.30 w');
    ops.push(`${stroke[0].toFixed(3)} ${stroke[1].toFixed(3)} ${stroke[2].toFixed(3)} RG`);
    ops.push(
      `${(x + size * 0.1).toFixed(2)} ${(py - size * 0.52).toFixed(2)} m ` +
        `${(x + size * 0.42).toFixed(2)} ${(py - size * 0.85).toFixed(2)} l ` +
        `${(x + size * 0.95).toFixed(2)} ${(py - size * 0.15).toFixed(2)} l S`
    );
    ops.push('Q');
  }

  text(
    ops,
    str,
    x,
    topBaselineY,
    { font = 'F1', size = 8.5, color = RGB_DARK, align = 'left', boxWidth = 0 } = {}
  ) {
    const clean = sanitizePdfText(str);
    if (!clean) return;
    const bold = font === 'F2';
    let tx = x;
    if (align === 'center' && boxWidth > 0) {
      const w = approxTextWidth(clean, size, bold);
      tx = x + Math.max(0, (boxWidth - w) / 2);
    } else if (align === 'right' && boxWidth > 0) {
      const w = approxTextWidth(clean, size, bold);
      tx = x + Math.max(0, boxWidth - w);
    }
    const py = PAGE_H - topBaselineY;
    ops.push('BT');
    ops.push(`/${font} ${size.toFixed(1)} Tf`);
    ops.push(`${color[0].toFixed(3)} ${color[1].toFixed(3)} ${color[2].toFixed(3)} rg`);
    ops.push(`1 0 0 1 ${tx.toFixed(2)} ${py.toFixed(2)} Tm`);
    ops.push(`${pdfLiteralBytes(clean)} Tj`);
    ops.push('ET');
  }

  textLines(
    ops,
    lines,
    x,
    topStartY,
    { font = 'F1', size = 8, lineHeight = 10, color = RGB_DARK, align = 'left', boxWidth = 0 } = {}
  ) {
    lines.forEach((ln, idx) => {
      this.text(ops, ln, x, topStartY + idx * lineHeight, { font, size, color, align, boxWidth });
    });
  }

  drawImageFit(ops, imageName, imgW, imgH, boxX, boxTopY, boxW, boxH) {
    if (!imageName || imgW <= 0 || imgH <= 0) return;
    const scale = Math.min(boxW / imgW, boxH / imgH);
    const drawW = imgW * scale;
    const drawH = imgH * scale;
    const dx = boxX + (boxW - drawW) / 2;
    const dyTop = boxTopY + (boxH - drawH) / 2;
    const pdfY = PAGE_H - dyTop - drawH;
    ops.push('q');
    ops.push(`${drawW.toFixed(2)} 0 0 ${drawH.toFixed(2)} ${dx.toFixed(2)} ${pdfY.toFixed(2)} cm`);
    ops.push(`${imageName} Do`);
    ops.push('Q');
  }

  drawCorporateHeader(
    ops,
    {
      docStripLeft = 'ADM-FO-04 Planilla de Rendición de Boletas · Versión 02',
      title = 'PLANILLA DE RENDICIÓN DE BOLETAS',
      code = 'ADM-FO-04',
      version = '02',
      isDemo = false,
      startY = 22,
    } = {}
  ) {
    let y = startY;
    this.text(ops, docStripLeft, MARGIN_X, y + 7, { font: 'F3', size: 7.5, color: RGB_MUTED });
    this.text(ops, 'Clasificación: Reservado', MARGIN_X, y + 7, {
      font: 'F3',
      size: 7.5,
      color: RGB_MUTED,
      align: 'right',
      boxWidth: CONTENT_W,
    });
    y += 12;

    if (isDemo) {
      this.rect(ops, MARGIN_X, y, CONTENT_W, 16, { fill: RGB_AMBER_BG, stroke: RGB_AMBER_BORDER });
      this.text(
        ops,
        '[MODO TEST / DEMO] DOCUMENTO DE PRUEBA - SIN VALIDEZ CONTABLE NI CORRELATIVO REAL',
        MARGIN_X,
        y + 11,
        { font: 'F2', size: 8, color: RGB_AMBER_BORDER, align: 'center', boxWidth: CONTENT_W }
      );
      y += 20;
    }

    const headerH = 44;
    const logoColW = 54;
    const metaColW = 118;
    const titleColW = CONTENT_W - logoColW - metaColW;

    this.rect(ops, MARGIN_X, y, logoColW, headerH, { fill: RGB_WHITE, stroke: RGB_BORDER });
    if (this.logoImageName) {
      this.drawImageFit(
        ops,
        this.logoImageName,
        CORETEC_LOGO_WIDTH,
        CORETEC_LOGO_HEIGHT,
        MARGIN_X + 4,
        y + 3,
        logoColW - 8,
        headerH - 6
      );
    }
    this.rect(ops, MARGIN_X + logoColW, y, titleColW, headerH, {
      fill: RGB_WHITE,
      stroke: RGB_BORDER,
    });
    const titleLines = wrapText(title, titleColW - 14, 12.5, true, 2);
    const titleTop = titleLines.length > 1 ? y + 18 : y + 26;
    this.textLines(ops, titleLines, MARGIN_X + logoColW + 6, titleTop, {
      font: 'F2',
      size: 12.5,
      lineHeight: 15,
      color: RGB_GREEN,
      align: 'center',
      boxWidth: titleColW - 12,
    });

    this.rect(ops, MARGIN_X + logoColW + titleColW, y, metaColW, headerH, {
      fill: RGB_MINT,
      stroke: RGB_BORDER,
    });
    this.text(ops, `Versión: ${version}`, MARGIN_X + logoColW + titleColW + 6, y + 13, {
      font: 'F1',
      size: 8,
      color: RGB_DARK,
    });
    this.text(ops, `Código: ${code}`, MARGIN_X + logoColW + titleColW + 6, y + 25, {
      font: 'F2',
      size: 8,
      color: RGB_DARK,
    });
    this.text(ops, 'Clasificación: Reservado', MARGIN_X + logoColW + titleColW + 6, y + 37, {
      font: 'F1',
      size: 7.5,
      color: RGB_DARK,
    });
    return y + headerH + 6;
  }

  drawCorporateFooter(ops, pageNum, totalPages) {
    const fy = PAGE_H - 20;
    this.line(ops, MARGIN_X, fy - 10, MARGIN_X + CONTENT_W, fy - 10, {
      stroke: RGB_BORDER,
      lineWidth: 0.4,
    });
    this.text(ops, 'CORE-TEC: Precision. Safety. Wind Performance.', MARGIN_X, fy, {
      font: 'F3',
      size: 7.5,
      color: RGB_MUTED,
    });
    this.text(ops, 'www.core-tec.cl', MARGIN_X, fy, {
      font: 'F3',
      size: 7.5,
      color: RGB_MUTED,
      align: 'center',
      boxWidth: CONTENT_W,
    });
    this.text(ops, `Página ${pageNum} de ${totalPages}`, MARGIN_X, fy, {
      font: 'F3',
      size: 7.5,
      color: RGB_MUTED,
      align: 'right',
      boxWidth: CONTENT_W,
    });
  }

  buildBytes(fileName = 'Documento.pdf') {
    const totalPages = this.pages.length;
    this.pages.forEach((ops, idx) => {
      this.drawCorporateFooter(ops, idx + 1, totalPages);
    });

    const objects = [];
    const addObj = (bodyBytes) => {
      objects.push(bodyBytes);
      return objects.length;
    };
    const encAscii = (s) => {
      const out = new Uint8Array(s.length);
      for (let i = 0; i < s.length; i += 1) out[i] = s.charCodeAt(i) & 0xff;
      return out;
    };
    const concatBytes = (parts) => {
      let total = 0;
      for (const p of parts) total += p.length;
      const merged = new Uint8Array(total);
      let off = 0;
      for (const p of parts) {
        merged.set(p, off);
        off += p.length;
      }
      return merged;
    };

    // 1: Catalog, 2: Pages, 3: F1 Helvetica, 4: F2 Helvetica-Bold, 5: F3 Helvetica-Oblique
    objects.push(null); // 1 placeholder
    objects.push(null); // 2 placeholder
    addObj(encAscii('<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica /Encoding /WinAnsiEncoding >>')); // 3
    addObj(encAscii('<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Bold /Encoding /WinAnsiEncoding >>')); // 4
    addObj(encAscii('<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica-Oblique /Encoding /WinAnsiEncoding >>')); // 5

    const xObjectRefs = [];
    for (const img of this.images) {
      const header = encAscii(
        `<< /Type /XObject /Subtype /Image /Width ${img.width} /Height ${img.height} ` +
          `/ColorSpace ${img.colorSpace} /BitsPerComponent 8 /Filter ${img.filter} ` +
          `/Length ${img.bytes.length} >>\nstream\n`
      );
      const footer = encAscii('\nendstream');
      const id = addObj(concatBytes([header, img.bytes, footer]));
      xObjectRefs.push(`${img.name} ${id} 0 R`);
    }

    const xObjDict = xObjectRefs.length > 0 ? `/XObject << ${xObjectRefs.join(' ')} >>` : '';
    const resourceStr = `<< /Font << /F1 3 0 R /F2 4 0 R /F3 5 0 R >> ${xObjDict} >>`;

    const pageIds = [];
    for (const ops of this.pages) {
      const streamBytes = encAscii(ops.join('\n') + '\n');
      const contentId = addObj(
        concatBytes([
          encAscii(`<< /Length ${streamBytes.length} >>\nstream\n`),
          streamBytes,
          encAscii('\nendstream'),
        ])
      );
      const pageId = addObj(
        encAscii(
          `<< /Type /Page /Parent 2 0 R /MediaBox [0 0 ${PAGE_W.toFixed(2)} ${PAGE_H.toFixed(
            2
          )}] /Resources ${resourceStr} /Contents ${contentId} 0 R >>`
        )
      );
      pageIds.push(pageId);
    }

    objects[0] = encAscii('<< /Type /Catalog /Pages 2 0 R >>');
    objects[1] = encAscii(
      `<< /Type /Pages /Kids [${pageIds.map((id) => `${id} 0 R`).join(' ')}] /Count ${pageIds.length} >>`
    );

    const headerBytes = encAscii('%PDF-1.4\n%\xE2\xE3\xCF\xD3\n');
    const bodyParts = [headerBytes];
    const offsets = [0];
    let currentOffset = headerBytes.length;

    objects.forEach((objBytes, index) => {
      offsets.push(currentOffset);
      const prefix = encAscii(`${index + 1} 0 obj\n`);
      const suffix = encAscii('\nendobj\n');
      bodyParts.push(prefix, objBytes, suffix);
      currentOffset += prefix.length + objBytes.length + suffix.length;
    });

    const xrefStart = currentOffset;
    const xrefLines = [`xref\n0 ${objects.length + 1}\n0000000000 65535 f \n`];
    for (let i = 1; i < offsets.length; i += 1) {
      xrefLines.push(`${String(offsets[i]).padStart(10, '0')} 00000 n \n`);
    }
    const trailer =
      `trailer\n<< /Size ${objects.length + 1} /Root 1 0 R >>\nstartxref\n${xrefStart}\n%%EOF\n`;
    bodyParts.push(encAscii(xrefLines.join('') + trailer));

    const bytes = concatBytes(bodyParts);
    const blob =
      typeof Blob !== 'undefined' ? new Blob([bytes], { type: 'application/pdf' }) : null;
    return {
      blob,
      bytes,
      fileName,
      pageCount: totalPages,
      sizeBytes: bytes.length,
    };
  }
}

function slugAscii(raw, fallback = 'Trabajador', maxLen = 28) {
  const s = String(raw || '')
    .normalize('NFD')
    .replace(/[\u0300-\u036f]/g, '')
    .trim()
    .replace(/[^A-Za-z0-9]+/g, '_')
    .replace(/^_+|_+$/g, '')
    .slice(0, maxLen);
  return s || fallback;
}

function extractPeriodYearMonth(obj = {}) {
  const candidates = [
    obj.periodTo,
    obj.periodFrom,
    obj.submissionDate,
    obj.periodStartIso,
    obj.requestedDateIso,
    obj.transferDateIso,
    obj.accountingResolvedDateIso,
    obj.financeResolvedDateIso,
    obj.supervisorResolvedDateIso,
  ];
  for (const c of candidates) {
    const clean = String(c || '').trim();
    if (/^\d{4}-\d{2}/.test(clean)) return clean.slice(0, 7);
    const dmy = clean.match(/^(\d{2})[-/](\d{2})[-/](\d{4})$/);
    if (dmy) return `${dmy[3]}-${dmy[2]}`;
  }
  return new Date().toISOString().slice(0, 7);
}

export function buildRendicionPdfFileName(reportOrAuth = {}, suffix = 'firmas', isDemoOverride = false) {
  const name =
    reportOrAuth.workerName ||
    reportOrAuth.requesterName ||
    reportOrAuth.nombreTrabajador ||
    reportOrAuth.requestedByName ||
    (reportOrAuth.userEmail ? String(reportOrAuth.userEmail).split('@')[0] : '') ||
    (reportOrAuth.requesterEmail ? String(reportOrAuth.requesterEmail).split('@')[0] : '') ||
    'Trabajador';
  const ym = extractPeriodYearMonth(reportOrAuth);
  const renNum = String(reportOrAuth.rendicionNumber || '').trim().toUpperCase();
  const demo =
    Boolean(isDemoOverride) ||
    Boolean(reportOrAuth.isDemo) ||
    renNum.startsWith('DEMO-') ||
    renNum.startsWith('TEST-');
  const cleanSuffix = ['firmas', 'documentos', 'devolucion', 'reembolso'].includes(suffix)
    ? suffix
    : 'firmas';
  return `${demo ? 'DEMO_' : ''}Rendicion_${slugAscii(name)}_${ym}_${cleanSuffix}.pdf`;
}

export function buildAnticipoPdfFileName(advance = {}, isDemoOverride = false) {
  const name =
    advance.requesterName ||
    advance.workerName ||
    advance.requestedByName ||
    (advance.requesterEmail ? String(advance.requesterEmail).split('@')[0] : '') ||
    'Trabajador';
  const ym = extractPeriodYearMonth(advance);
  const id = String(advance.id || '').trim().toUpperCase();
  const demo = Boolean(isDemoOverride) || Boolean(advance.isDemo) || id.startsWith('DEMO-') || id.startsWith('TEST-');
  return `${demo ? 'DEMO_' : ''}Anticipo_${slugAscii(name)}_${ym}_firmas.pdf`;
}

export function isItemDateOutOfCycle(itemDate, periodFrom, periodTo) {
  const d = String(itemDate || '').trim().slice(0, 10);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(d)) return false;
  const from = String(periodFrom || '').trim().slice(0, 10);
  const to = String(periodTo || '').trim().slice(0, 10);
  if (/^\d{4}-\d{2}-\d{2}$/.test(from) && d < from) return true;
  if (/^\d{4}-\d{2}-\d{2}$/.test(to) && d > to) return true;
  return false;
}

function drawKeyValueGridRows(pdf, ops, startY, rows) {
  let y = startY;
  const halfW = CONTENT_W / 2;
  const lblW = 104;
  const valW = halfW - lblW;
  const rowH = 17;

  for (const r of rows) {
    // Left cell
    pdf.rect(ops, MARGIN_X, y, lblW, rowH, { fill: RGB_MINT, stroke: RGB_BORDER });
    pdf.text(ops, r.leftLabel || '', MARGIN_X + 5, y + 11.5, {
      font: 'F2',
      size: 7.5,
      color: RGB_DARK,
    });
    pdf.rect(ops, MARGIN_X + lblW, y, valW, rowH, {
      fill: r.leftFill || RGB_YELLOW,
      stroke: RGB_BORDER,
    });
    pdf.text(ops, r.leftValue || '-', MARGIN_X + lblW + 5, y + 11.5, {
      font: r.leftBold ? 'F2' : 'F1',
      size: 8,
      color: r.leftColor || RGB_BLUE_INPUT,
    });

    // Right cell
    pdf.rect(ops, MARGIN_X + halfW, y, lblW, rowH, { fill: RGB_MINT, stroke: RGB_BORDER });
    pdf.text(ops, r.rightLabel || '', MARGIN_X + halfW + 5, y + 11.5, {
      font: 'F2',
      size: 7.5,
      color: RGB_DARK,
    });
    pdf.rect(ops, MARGIN_X + halfW + lblW, y, valW, rowH, {
      fill: r.rightFill || RGB_YELLOW,
      stroke: RGB_BORDER,
    });
    pdf.text(ops, r.rightValue || '-', MARGIN_X + halfW + lblW + 5, y + 11.5, {
      font: r.rightBold ? 'F2' : 'F1',
      size: 8,
      color: r.rightColor || RGB_BLUE_INPUT,
    });
    y += rowH;
  }
  return y;
}

export async function buildRendicionFirmasPdfBlob({
  report = {},
  authorization = null,
  signatureDataUrl = '',
  supervisorSignatureDataUrl = '',
  financeSignatureDataUrl = '',
  accountingSignatureDataUrl = '',
  isDemo = false,
} = {}) {
  const resolvedAdvanceAmt = Math.max(
    0,
    Number(authorization?.advanceAmountSnapshot ?? report.advanceAmount ?? report.advanceReceived) || 0
  );
  const effectiveReport = {
    ...report,
    workerName: report.workerName || authorization?.requesterName || report.requesterName || '',
    rut: report.rut || report.workerRut || '',
    roleTitle: report.roleTitle || report.workerRole || authorization?.requesterRole || '',
    projectName: report.projectName || authorization?.projectName || '',
    periodFrom: report.periodFrom || authorization?.periodFrom || '',
    periodTo: report.periodTo || authorization?.periodTo || '',
    submissionDate: report.submissionDate || authorization?.submissionDate || '',
    rendicionNumber: authorization?.rendicionNumber || report.rendicionNumber || '',
    advanceAmount: resolvedAdvanceAmt,
    advanceReceived: resolvedAdvanceAmt,
    items: Array.isArray(report.items) && report.items.length > 0 ? report.items : (authorization?.items || []),
  };
  const totals = computeExpenseReportTotals(effectiveReport);
  const items = Array.isArray(effectiveReport.items) ? effectiveReport.items : [];
  const demoMode =
    Boolean(isDemo) ||
    Boolean(effectiveReport.isDemo) ||
    String(effectiveReport.rendicionNumber || '').toUpperCase().startsWith('DEMO-');

  const workerSigImg = await preparePdfImage(
    signatureDataUrl || effectiveReport.workerSignatureDataUrl || authorization?.workerSignatureDataUrl,
    { maxEdge: 700, quality: 0.85 }
  );
  const supSigImg = await preparePdfImage(
    supervisorSignatureDataUrl || authorization?.supervisorSignatureDataUrl || authorization?.approverSignatureDataUrl,
    { maxEdge: 700, quality: 0.85 }
  );
  const accSigImg = await preparePdfImage(
    accountingSignatureDataUrl || authorization?.accountingSignatureDataUrl,
    { maxEdge: 700, quality: 0.85 }
  );
  void financeSignatureDataUrl;

  const pdf = new PdfDocBuilder();
  const workerSigName = workerSigImg ? pdf.registerImage(workerSigImg) : null;
  const supSigName = supSigImg ? pdf.registerImage(supSigImg) : null;
  const accSigName = accSigImg ? pdf.registerImage(accSigImg) : null;

  let ops = pdf.addPage();
  let y = pdf.drawCorporateHeader(ops, {
    docStripLeft: 'ADM-FO-04 Planilla de Rendición de Boletas · Versión 02',
    title: 'PLANILLA DE RENDICIÓN DE BOLETAS',
    code: 'ADM-FO-04',
    version: '02',
    isDemo: demoMode,
  });

  // Instruction box
  const instrText =
    'Rendición mensual completa (ADM-PR-02). Todas las transacciones deben incluir comprobante o Declaración Jurada. Firmas: 1° Trabajador, 2° Supervisor, 3° Contabilidad.';
  pdf.rect(ops, MARGIN_X, y, CONTENT_W, 20, { fill: RGB_GRAY_BG, stroke: RGB_BORDER });
  pdf.textLines(ops, wrapText(instrText, CONTENT_W - 10, 7.2, false, 2), MARGIN_X + 5, y + 8.5, {
    font: 'F3',
    size: 7.2,
    lineHeight: 9,
    color: RGB_DARK,
  });
  y += 24;

  // N° de rendición row
  const renNumText = effectiveReport.rendicionNumber
    ? effectiveReport.rendicionNumber
    : 'Pendiente (se asigna al enviar)';
  pdf.rect(ops, MARGIN_X, y, 104, 17, { fill: RGB_MINT, stroke: RGB_BORDER });
  pdf.text(ops, 'N° de rendición', MARGIN_X + 5, y + 11.5, { font: 'F2', size: 8, color: RGB_DARK });
  pdf.rect(ops, MARGIN_X + 104, y, 165, 17, { fill: RGB_YELLOW, stroke: RGB_BORDER });
  pdf.text(ops, renNumText, MARGIN_X + 109, y + 11.5, {
    font: 'F2',
    size: 8.5,
    color: effectiveReport.rendicionNumber ? RGB_BLUE_INPUT : RGB_MUTED,
  });
  pdf.rect(ops, MARGIN_X + 269, y, CONTENT_W - 269, 17, { fill: RGB_WHITE, stroke: RGB_BORDER });
  pdf.text(
    ops,
    'Formato REN-AAAA-NNN. Asignado al enviar la rendición.',
    MARGIN_X + 274,
    y + 11.5,
    { font: 'F3', size: 7.2, color: RGB_MUTED }
  );
  y += 17;

  y = drawKeyValueGridRows(pdf, ops, y, [
    {
      leftLabel: 'Nombre trabajador',
      leftValue: effectiveReport.workerName || '-',
      rightLabel: 'RUT',
      rightValue: effectiveReport.rut || '-',
    },
    {
      leftLabel: 'Cargo',
      leftValue: effectiveReport.roleTitle || '-',
      rightLabel: 'Proyecto / C. Costo',
      rightValue: effectiveReport.projectName || '-',
    },
    {
      leftLabel: 'Período desde',
      leftValue: formatIsoDateToDashDdMmYyyy(effectiveReport.periodFrom) || '-',
      rightLabel: 'Período hasta',
      rightValue: formatIsoDateToDashDdMmYyyy(effectiveReport.periodTo) || '-',
    },
    {
      leftLabel: 'Fecha de rendición',
      leftValue: formatIsoDateToDashDdMmYyyy(effectiveReport.submissionDate) || '-',
      rightLabel: 'Anticipo recibido ($)',
      rightValue: formatClpCurrency(totals.advanceAmount),
      rightBold: true,
    },
  ]);
  y += 8;

  // Section 1: DETALLE DE DOCUMENTOS
  pdf.text(
    ops,
    'DETALLE DE DOCUMENTOS (fechas en rojo indican boletas de mes anterior por atraso)',
    MARGIN_X,
    y + 8,
    { font: 'F2', size: 8, color: RGB_DARK }
  );
  y += 12;

  const cols = [
    { label: 'N°', w: 20, align: 'center' },
    { label: 'Fecha', w: 54, align: 'center' },
    { label: 'Tipo doc.', w: 66, align: 'left' },
    { label: 'N° doc.', w: 46, align: 'center' },
    { label: 'Proveedor / Comercio', w: 86, align: 'left' },
    { label: 'Categoría', w: 72, align: 'left' },
    { label: 'Descripción / Motivo', w: 99, align: 'left' },
    { label: 'Monto ($)', w: 50, align: 'right' },
    { label: 'Respaldo', w: 46.28, align: 'center' },
  ];

  const drawTableHeader = (curY) => {
    let cx = MARGIN_X;
    for (const c of cols) {
      pdf.rect(ops, cx, curY, c.w, 16, { fill: RGB_GREEN, stroke: RGB_BORDER });
      pdf.text(ops, c.label, cx + 3, curY + 11, {
        font: 'F2',
        size: 7.2,
        color: RGB_WHITE,
        align: c.align,
        boxWidth: c.w - 6,
      });
      cx += c.w;
    }
    return curY + 16;
  };

  y = drawTableHeader(y);

  let anyOutOfCycle = false;
  let anySwornDecl = false;

  if (items.length === 0) {
    pdf.rect(ops, MARGIN_X, y, CONTENT_W, 18, { fill: RGB_YELLOW, stroke: RGB_BORDER });
    pdf.text(ops, 'Sin documentos registrados en esta planilla.', MARGIN_X, y + 12, {
      font: 'F3',
      size: 8,
      color: RGB_MUTED,
      align: 'center',
      boxWidth: CONTENT_W,
    });
    y += 18;
  } else {
    items.forEach((it, idx) => {
      const itemNum = idx + 1;
      const outOfCycle =
        Boolean(it.isOutOfCycle) ||
        isItemDateOutOfCycle(it.date, effectiveReport.periodFrom, effectiveReport.periodTo);
      if (outOfCycle) anyOutOfCycle = true;
      const sworn = Boolean(it.isSwornDeclaration) || it.hasReceipt === false;
      if (sworn) anySwornDecl = true;

      const dateLabel =
        (formatIsoDateToDashDdMmYyyy(it.date) || '-') + (outOfCycle ? '*' : '');
      const docTypeStr = it.documentType || it.docType || 'Boleta';
      const docNumStr = it.documentNumber || it.docNumber || '-';
      const supplierStr = it.supplier || it.vendor || '-';
      const docTypeLabel = sworn ? 'Sin boleta (Decl. Jurada)' : docTypeStr;
      const supplierLines = wrapText(supplierStr, cols[4].w - 6, 7, false, 2);
      const catLines = wrapText(it.category || 'Otros', cols[5].w - 6, 7, false, 2);
      const descLines = wrapText(it.description || '-', cols[6].w - 6, 7, false, 2);
      const typeLines = wrapText(docTypeLabel, cols[2].w - 6, 6.8, false, 2);
      const maxRowLines = Math.max(
        supplierLines.length,
        catLines.length,
        descLines.length,
        typeLines.length,
        1
      );
      const rowH = maxRowLines > 1 ? 22 : 16;

      if (y + rowH > PAGE_H - 90) {
        ops = pdf.addPage();
        y = pdf.drawCorporateHeader(ops, {
          docStripLeft: 'ADM-FO-04 Planilla de Rendición de Boletas (Continuación)',
          title: 'PLANILLA DE RENDICIÓN DE BOLETAS',
          code: 'ADM-FO-04',
          version: '02',
          isDemo: demoMode,
        });
        y = drawTableHeader(y);
      }

      const rowVals = [
        { text: String(itemNum), fill: RGB_MINT, color: RGB_DARK, bold: true },
        {
          text: dateLabel,
          fill: outOfCycle ? RGB_RED_BG : RGB_YELLOW,
          color: outOfCycle ? RGB_RED : RGB_BLUE_INPUT,
          bold: outOfCycle,
        },
        {
          lines: typeLines,
          fill: sworn ? RGB_AMBER_BG : RGB_YELLOW,
          color: sworn ? RGB_AMBER_BORDER : RGB_BLUE_INPUT,
        },
        { text: docNumStr, fill: RGB_YELLOW, color: RGB_BLUE_INPUT },
        { lines: supplierLines, fill: RGB_YELLOW, color: RGB_BLUE_INPUT },
        { lines: catLines, fill: RGB_YELLOW, color: RGB_BLUE_INPUT },
        { lines: descLines, fill: RGB_YELLOW, color: RGB_BLUE_INPUT },
        { text: formatClpCurrency(it.amount || 0), fill: RGB_YELLOW, color: RGB_BLUE_INPUT, bold: true },
        {
          text: sworn ? 'Decl. Jur.' : 'Sí',
          fill: sworn ? RGB_AMBER_BG : RGB_YELLOW,
          color: sworn ? RGB_AMBER_BORDER : RGB_GREEN,
          bold: true,
        },
      ];

      let cx = MARGIN_X;
      cols.forEach((c, cIdx) => {
        const cell = rowVals[cIdx];
        pdf.rect(ops, cx, y, c.w, rowH, { fill: cell.fill, stroke: RGB_BORDER });
        if (cell.lines) {
          pdf.textLines(ops, cell.lines, cx + 3, y + (rowH > 16 ? 9 : 11), {
            font: cell.bold ? 'F2' : 'F1',
            size: cIdx === 2 ? 6.7 : 7,
            lineHeight: 8.5,
            color: cell.color,
            align: c.align,
            boxWidth: c.w - 6,
          });
        } else {
          pdf.text(ops, cell.text, cx + 3, y + (rowH > 16 ? 12.5 : 11), {
            font: cell.bold ? 'F2' : 'F1',
            size: 7.2,
            color: cell.color,
            align: c.align,
            boxWidth: c.w - 6,
          });
        }
        cx += c.w;
      });
      y += rowH;
    });
  }

  if (anyOutOfCycle || anySwornDecl) {
    const notes = [];
    if (anyOutOfCycle) notes.push('* Fecha en rojo: boleta de mes anterior ingresada por atraso.');
    if (anySwornDecl) notes.push('Decl. Jur.: Sin boleta, requiere Declaración Jurada firmada aprobada por Contabilidad.');
    pdf.text(ops, notes.join('  |  '), MARGIN_X, y + 9, { font: 'F3', size: 7, color: RGB_RED });
    y += 12;
  }

  // Totals block
  const summaryRowsNeeded = 95;
  if (y + summaryRowsNeeded > PAGE_H - 40) {
    ops = pdf.addPage();
    y = pdf.drawCorporateHeader(ops, {
      docStripLeft: 'ADM-FO-04 Planilla de Rendición de Boletas (Resumen y Firmas)',
      title: 'PLANILLA DE RENDICIÓN DE BOLETAS',
      code: 'ADM-FO-04',
      version: '02',
      isDemo: demoMode,
    });
  }

  const labelSpanW = CONTENT_W - 96.28;
  const valSpanW = 96.28;
  const diffLabel =
    totals.differenceAmount > 0
      ? 'Diferencia a reembolsar (Favor trabajador)'
      : totals.differenceAmount < 0
        ? 'Saldo a favor empresa (Devolución / Billetera)'
        : 'Sin diferencia';
  const totalsRows = [
    { label: 'TOTAL RENDIDO', val: formatClpCurrency(totals.totalAmount), bg: RGB_MINT, bold: true },
    { label: 'Anticipo / fondo recibido', val: formatClpCurrency(totals.advanceAmount), bg: RGB_WHITE, bold: false },
    { label: diffLabel, val: formatClpCurrency(Math.abs(totals.differenceAmount)), bg: RGB_YELLOW, bold: true },
    { label: 'N° de documentos rendidos', val: String(totals.itemCount), bg: RGB_WHITE, bold: true },
  ];
  for (const tr of totalsRows) {
    pdf.rect(ops, MARGIN_X, y, labelSpanW, 15, { fill: tr.bg, stroke: RGB_BORDER });
    pdf.text(ops, tr.label, MARGIN_X + 6, y + 10.5, {
      font: tr.bold ? 'F2' : 'F1',
      size: 7.8,
      color: RGB_DARK,
      align: 'right',
      boxWidth: labelSpanW - 12,
    });
    pdf.rect(ops, MARGIN_X + labelSpanW, y, valSpanW, 15, { fill: tr.bg, stroke: RGB_BORDER });
    pdf.text(ops, tr.val, MARGIN_X + labelSpanW + 6, y + 10.5, {
      font: 'F2',
      size: 8,
      color: RGB_DARK,
      align: 'right',
      boxWidth: valSpanW - 12,
    });
    y += 15;
  }
  y += 6;

  // Section 2: RESUMEN POR CATEGORÍA + Stage status summary
  const catColW = 285;
  if (y + 135 > PAGE_H - 40) {
    ops = pdf.addPage();
    y = pdf.drawCorporateHeader(ops, {
      docStripLeft: 'ADM-FO-04 Resumen por Categoría y Aprobaciones',
      title: 'PLANILLA DE RENDICIÓN DE BOLETAS',
      code: 'ADM-FO-04',
      version: '02',
      isDemo: demoMode,
    });
  }

  const catStartY = y;
  pdf.rect(ops, MARGIN_X, y, 195, 15, { fill: RGB_GREEN, stroke: RGB_BORDER });
  pdf.text(ops, 'RESUMEN POR CATEGORÍA', MARGIN_X + 5, y + 10.5, { font: 'F2', size: 7.5, color: RGB_WHITE });
  pdf.rect(ops, MARGIN_X + 195, y, 90, 15, { fill: RGB_GREEN, stroke: RGB_BORDER });
  pdf.text(ops, 'Monto ($)', MARGIN_X + 198, y + 10.5, {
    font: 'F2',
    size: 7.5,
    color: RGB_WHITE,
    align: 'right',
    boxWidth: 84,
  });
  y += 15;
  for (const cat of EXPENSE_CATEGORIES) {
    const val = totals.categoryTotals[cat] || 0;
    pdf.rect(ops, MARGIN_X, y, 195, 13, { fill: RGB_WHITE, stroke: RGB_BORDER });
    pdf.text(ops, cat, MARGIN_X + 5, y + 9.5, { font: 'F1', size: 7.3, color: RGB_DARK });
    pdf.rect(ops, MARGIN_X + 195, y, 90, 13, { fill: RGB_WHITE, stroke: RGB_BORDER });
    pdf.text(ops, val > 0 ? formatClpCurrency(val) : '-', MARGIN_X + 198, y + 9.5, {
      font: 'F1',
      size: 7.3,
      color: RGB_DARK,
      align: 'right',
      boxWidth: 84,
    });
    y += 13;
  }
  pdf.rect(ops, MARGIN_X, y, 195, 15, { fill: RGB_MINT, stroke: RGB_BORDER });
  pdf.text(ops, 'Total por categorías', MARGIN_X + 5, y + 10.5, { font: 'F2', size: 7.5, color: RGB_DARK });
  pdf.rect(ops, MARGIN_X + 195, y, 90, 15, { fill: RGB_MINT, stroke: RGB_BORDER });
  pdf.text(ops, formatClpCurrency(totals.totalAmount), MARGIN_X + 198, y + 10.5, {
    font: 'F2',
    size: 7.5,
    color: RGB_DARK,
    align: 'right',
    boxWidth: 84,
  });
  y += 16;
  pdf.checkmark(ops, MARGIN_X + 165, y - 1, 7.5, RGB_GREEN);
  pdf.text(ops, 'Cuadra con el total rendido', MARGIN_X + 176, y + 6, {
    font: 'F2',
    size: 7.3,
    color: RGB_GREEN,
  });

  // Right panel alongside Category summary: ADM-PR-02 Workflow Status
  const rightX = MARGIN_X + catColW + 10;
  const rightW = CONTENT_W - catColW - 10;
  const panelH = y - catStartY + 4;
  pdf.rect(ops, rightX, catStartY, rightW, 15, { fill: RGB_GREEN, stroke: RGB_BORDER });
  pdf.text(ops, 'CONTROL DE ETAPAS (ADM-PR-02)', rightX + 6, catStartY + 10.5, {
    font: 'F2',
    size: 7.5,
    color: RGB_WHITE,
  });
  pdf.rect(ops, rightX, catStartY + 15, rightW, panelH - 15, {
    fill: RGB_GRAY_BG,
    stroke: RGB_BORDER,
  });
  const stLines = [
    `N° Rendición: ${effectiveReport.rendicionNumber || 'Pendiente'}`,
    `Supervisor V°B°: ${authorization?.status || 'PENDIENTE'}`,
    `Contabilidad (3ra firma): ${authorization?.accountingStatus || 'PENDIENTE'}`,
    `Finanzas (revisión/pago): ${authorization?.financeStatus || 'PENDIENTE'}`,
    `Liquidación: ${authorization?.settlementType || 'SIN_DEFINIR'}`,
    `Devolución: ${authorization?.returnStatus || 'N/A'}`,
    `Archivo Contable: ${authorization?.accountingArchiveStatus || 'PENDIENTE'}`,
  ];
  pdf.textLines(ops, stLines, rightX + 6, catStartY + 28, {
    font: 'F1',
    size: 7.3,
    lineHeight: 13.5,
    color: RGB_DARK,
  });

  y += 16;

  // Section 3: 3 Official Signature Boxes (Worker, Supervisor V°B°, Contabilidad 3ra firma; Finanzas does NOT sign)
  const sigBlockH = 86;
  if (y + sigBlockH > PAGE_H - 36) {
    ops = pdf.addPage();
    y = pdf.drawCorporateHeader(ops, {
      docStripLeft: 'ADM-FO-04 Firmas y Aprobaciones Oficiales',
      title: 'PLANILLA DE RENDICIÓN DE BOLETAS',
      code: 'ADM-FO-04',
      version: '02',
      isDemo: demoMode,
    });
  }

  const boxGap = 8;
  const boxW = (CONTENT_W - boxGap * 2) / 3;
  const sigBoxes = [
    {
      title: '1. Firma Trabajador',
      sigName: workerSigName,
      sigImg: workerSigImg,
      line1: effectiveReport.workerName || '-',
      line2: `Fecha: ${formatIsoDateToDashDdMmYyyy(effectiveReport.submissionDate) || '-'}`,
    },
    {
      title: '2. V°B° Supervisor',
      sigName: supSigName,
      sigImg: supSigImg,
      line1: authorization?.approverName || authorization?.approverEmail || 'Pendiente V°B°',
      line2: `${authorization?.status || 'PENDIENTE'} · ${formatIsoDateToDashDdMmYyyy(authorization?.supervisorResolvedDateIso || authorization?.resolvedDateIso) || '-'}`,
    },
    {
      title: '3. Firma Contabilidad (3ra)',
      sigName: accSigName,
      sigImg: accSigImg,
      line1: authorization?.accountingHeadName || authorization?.accountingHeadEmail || 'Pendiente Contabilidad',
      line2: `${authorization?.accountingStatus || 'PENDIENTE'} · ${formatIsoDateToDashDdMmYyyy(authorization?.accountingResolvedDateIso) || '-'}`,
    },
  ];

  sigBoxes.forEach((sb, idx) => {
    const bx = MARGIN_X + idx * (boxW + boxGap);
    pdf.rect(ops, bx, y, boxW, 14, { fill: RGB_MINT, stroke: RGB_BORDER });
    pdf.text(ops, sb.title, bx + 4, y + 10, { font: 'F2', size: 7.2, color: RGB_DARK });
    pdf.rect(ops, bx, y + 14, boxW, 44, { fill: RGB_WHITE, stroke: RGB_BORDER });
    if (sb.sigName && sb.sigImg) {
      pdf.drawImageFit(ops, sb.sigName, sb.sigImg.width, sb.sigImg.height, bx + 6, y + 17, boxW - 12, 38);
    } else {
      pdf.text(ops, 'Sin firma aún', bx + 4, y + 38, {
        font: 'F3',
        size: 7.2,
        color: RGB_MUTED,
        align: 'center',
        boxWidth: boxW - 8,
      });
    }
    pdf.rect(ops, bx, y + 58, boxW, 24, { fill: RGB_GRAY_BG, stroke: RGB_BORDER });
    pdf.text(ops, wrapText(sb.line1, boxW - 8, 6.9, true, 1)[0], bx + 4, y + 68, {
      font: 'F2',
      size: 6.9,
      color: RGB_DARK,
    });
    pdf.text(ops, wrapText(sb.line2, boxW - 8, 6.6, false, 1)[0], bx + 4, y + 78, {
      font: 'F1',
      size: 6.6,
      color: RGB_MUTED,
    });
  });

  const fileName = buildRendicionPdfFileName(effectiveReport, 'firmas', demoMode);
  return pdf.buildBytes(fileName);
}

export async function buildRendicionDocumentosPdfBlob({
  report = {},
  authorization = null,
  photos = [],
  isDemo = false,
} = {}) {
  const effectiveReport = {
    ...report,
    rendicionNumber: authorization?.rendicionNumber || report.rendicionNumber || '',
  };
  const items = Array.isArray(effectiveReport.items) ? effectiveReport.items : [];
  const demoMode =
    Boolean(isDemo) ||
    Boolean(effectiveReport.isDemo) ||
    String(effectiveReport.rendicionNumber || '').toUpperCase().startsWith('DEMO-');

  const sortedPhotos = [...(Array.isArray(photos) ? photos : [])].sort(
    (a, b) => (Number(a.itemNumber) || 1) - (Number(b.itemNumber) || 1)
  );

  const pdf = new PdfDocBuilder();
  if (sortedPhotos.length === 0) {
    const ops = pdf.addPage();
    let y = pdf.drawCorporateHeader(ops, {
      docStripLeft: 'ADM-PR-02 Documentos de Respaldo Tributario',
      title: 'DOCUMENTOS DE RESPALDO DE RENDICIÓN',
      code: 'ADM-PR-02',
      version: '01',
      isDemo: demoMode,
    });
    pdf.rect(ops, MARGIN_X, y + 16, CONTENT_W, 44, { fill: RGB_YELLOW, stroke: RGB_BORDER });
    pdf.text(ops, 'No hay comprobantes adjuntos registrados en esta rendición.', MARGIN_X, y + 42, {
      font: 'F2',
      size: 9,
      color: RGB_DARK,
      align: 'center',
      boxWidth: CONTENT_W,
    });
    return pdf.buildBytes(buildRendicionPdfFileName(effectiveReport, 'documentos', demoMode));
  }

  for (let pIdx = 0; pIdx < sortedPhotos.length; pIdx += 1) {
    const photo = sortedPhotos[pIdx];
    const itemNum = Math.max(1, Number(photo.itemNumber) || pIdx + 1);
    const linkedItem = items[itemNum - 1] || {};
    const outOfCycle =
      Boolean(linkedItem.isOutOfCycle) ||
      isItemDateOutOfCycle(linkedItem.date, effectiveReport.periodFrom, effectiveReport.periodTo);
    const sworn = Boolean(linkedItem.isSwornDeclaration) || linkedItem.hasReceipt === false;

    const prepared = await preparePdfImage(
      photo.file ||
        photo.blob ||
        photo.dataUrl ||
        photo.imageDataUrl ||
        (photo.imageBase64 ? `data:image/jpeg;base64,${photo.imageBase64}` : '') ||
        photo.previewUrl ||
        photo.contentBase64 ||
        photo,
      { maxEdge: 1500, quality: 0.82 }
    );
    const imgName = prepared ? pdf.registerImage(prepared) : null;

    const ops = pdf.addPage();
    let y = pdf.drawCorporateHeader(ops, {
      docStripLeft: `ADM-PR-02 Respaldo Documental · ${effectiveReport.rendicionNumber || 'Pendiente REN'}`,
      title: 'DOCUMENTOS DE RESPALDO · RENDICIÓN DE GASTOS',
      code: 'ADM-PR-02',
      version: '01',
      isDemo: demoMode,
    });

    // Metadata banner for this receipt
    pdf.rect(ops, MARGIN_X, y, CONTENT_W, 40, { fill: RGB_MINT, stroke: RGB_BORDER });
    pdf.rect(ops, MARGIN_X + 6, y + 6, 46, 28, { fill: RGB_GREEN, stroke: RGB_DARK });
    pdf.text(ops, `#${itemNum}`, MARGIN_X + 6, y + 24, {
      font: 'F2',
      size: 13,
      color: RGB_WHITE,
      align: 'center',
      boxWidth: 46,
    });

    const itemSupplier = linkedItem.supplier || linkedItem.vendor || photo.fileName || 'Comprobante';
    const itemDocType = linkedItem.documentType || linkedItem.docType || 'Boleta';
    const itemDocNum = linkedItem.documentNumber || linkedItem.docNumber || '-';
    const line1 = `Ítem #${itemNum} · ${itemSupplier} · ${
      linkedItem.category || 'Otros'
    } · ${formatClpCurrency(linkedItem.amount || 0)}`;
    const line2 = `Fecha: ${formatIsoDateToDashDdMmYyyy(linkedItem.date) || '-'} | Tipo: ${
      sworn ? 'Sin boleta (Declaración Jurada)' : itemDocType
    } | N°: ${itemDocNum} | Trabajador: ${effectiveReport.workerName || authorization?.requesterName || '-'}`;

    pdf.text(ops, wrapText(line1, CONTENT_W - 64, 8.5, true, 1)[0], MARGIN_X + 60, y + 16, {
      font: 'F2',
      size: 8.5,
      color: RGB_DARK,
    });
    pdf.text(ops, wrapText(line2, CONTENT_W - 64, 7.5, false, 1)[0], MARGIN_X + 60, y + 29, {
      font: 'F1',
      size: 7.5,
      color: outOfCycle ? RGB_RED : RGB_MUTED,
    });
    y += 46;

    if (sworn || outOfCycle) {
      const alertText = [
        sworn ? 'DECLARACIÓN JURADA POR PÉRDIDA DE BOLETA' : '',
        outOfCycle ? 'BOLETA DE MES ANTERIOR (ATRASO)' : '',
      ]
        .filter(Boolean)
        .join('  |  ');
      pdf.rect(ops, MARGIN_X, y, CONTENT_W, 18, {
        fill: outOfCycle ? RGB_RED_BG : RGB_AMBER_BG,
        stroke: outOfCycle ? RGB_RED : RGB_AMBER_BORDER,
      });
      pdf.text(ops, alertText, MARGIN_X, y + 12, {
        font: 'F2',
        size: 8,
        color: outOfCycle ? RGB_RED : RGB_AMBER_BORDER,
        align: 'center',
        boxWidth: CONTENT_W,
      });
      y += 24;
    }

    const imgFrameH = PAGE_H - y - 40;
    pdf.rect(ops, MARGIN_X, y, CONTENT_W, imgFrameH, { fill: RGB_WHITE, stroke: RGB_BORDER });
    if (imgName && prepared) {
      pdf.drawImageFit(
        ops,
        imgName,
        prepared.width,
        prepared.height,
        MARGIN_X + 8,
        y + 8,
        CONTENT_W - 16,
        imgFrameH - 16
      );
    } else {
      pdf.text(
        ops,
        `Vista previa no disponible para ${photo.fileName || `Comprobante #${itemNum}`}`,
        MARGIN_X,
        y + imgFrameH / 2,
        { font: 'F3', size: 9, color: RGB_MUTED, align: 'center', boxWidth: CONTENT_W }
      );
    }
  }

  return pdf.buildBytes(buildRendicionPdfFileName(effectiveReport, 'documentos', demoMode));
}

export async function buildRendicionDevolucionPdfBlob({
  report = {},
  authorization = null,
  workerSignatureDataUrl = '',
  receiptDataUrl = '',
  isDemo = false,
} = {}) {
  const resolvedAdvanceAmt = Math.max(
    0,
    Number(authorization?.advanceAmountSnapshot ?? report.advanceAmount ?? report.advanceReceived) || 0
  );
  const effectiveReport = {
    ...report,
    workerName: report.workerName || authorization?.requesterName || report.requesterName || '',
    rut: report.rut || report.workerRut || '',
    projectName: report.projectName || authorization?.projectName || '',
    rendicionNumber: authorization?.rendicionNumber || report.rendicionNumber || '',
    advanceAmount: resolvedAdvanceAmt,
    advanceReceived: resolvedAdvanceAmt,
    items: Array.isArray(report.items) && report.items.length > 0 ? report.items : (authorization?.items || []),
  };
  const totals = computeExpenseReportTotals(effectiveReport);
  const demoMode =
    Boolean(isDemo) ||
    Boolean(effectiveReport.isDemo) ||
    String(effectiveReport.rendicionNumber || '').toUpperCase().startsWith('DEMO-');

  const sigImg = await preparePdfImage(
    workerSignatureDataUrl || authorization?.returnWorkerSignatureDataUrl,
    { maxEdge: 700, quality: 0.85 }
  );
  const receiptImg = await preparePdfImage(
    receiptDataUrl || authorization?.returnReceiptDataUrl,
    { maxEdge: 1400, quality: 0.82 }
  );

  const pdf = new PdfDocBuilder();
  const sigName = sigImg ? pdf.registerImage(sigImg) : null;
  const receiptName = receiptImg ? pdf.registerImage(receiptImg) : null;

  const ops = pdf.addPage();
  let y = pdf.drawCorporateHeader(ops, {
    docStripLeft: 'ADM-PR-02 Etapa 7 · Devolución de Saldo a Favor Empresa',
    title: 'COMPROBANTE DE DEVOLUCIÓN DE SALDO',
    code: 'ADM-PR-02',
    version: '01',
    isDemo: demoMode,
  });

  const devAmount = Math.max(
    0,
    Number(authorization?.settlementAmount) ||
      (totals.advanceAmount > totals.totalAmount ? totals.advanceAmount - totals.totalAmount : 0)
  );

  y = drawKeyValueGridRows(pdf, ops, y, [
    {
      leftLabel: 'N° Rendición',
      leftValue: effectiveReport.rendicionNumber || '-',
      leftBold: true,
      rightLabel: 'Proyecto / C. Costo',
      rightValue: effectiveReport.projectName || '-',
    },
    {
      leftLabel: 'Trabajador',
      leftValue: effectiveReport.workerName || '-',
      rightLabel: 'RUT',
      rightValue: effectiveReport.rut || '-',
    },
    {
      leftLabel: 'Anticipo recibido',
      leftValue: formatClpCurrency(totals.advanceAmount),
      rightLabel: 'Total rendido',
      rightValue: formatClpCurrency(totals.totalAmount),
    },
    {
      leftLabel: 'Saldo a devolver ($)',
      leftValue: formatClpCurrency(devAmount),
      leftBold: true,
      leftColor: RGB_RED,
      leftFill: RGB_RED_BG,
      rightLabel: 'Estado devolución',
      rightValue: authorization?.returnStatus || 'DEVOLUCION_ENVIADA',
      rightBold: true,
      rightColor: RGB_GREEN,
    },
  ]);

  y += 10;
  pdf.rect(ops, MARGIN_X, y, CONTENT_W, 64, { fill: RGB_WHITE, stroke: RGB_BORDER });
  pdf.text(ops, 'Firma Trabajador (Devolución de Saldo):', MARGIN_X + 8, y + 14, {
    font: 'F2',
    size: 8,
    color: RGB_DARK,
  });
  if (sigName && sigImg) {
    pdf.drawImageFit(ops, sigName, sigImg.width, sigImg.height, MARGIN_X + 12, y + 20, 170, 38);
  } else {
    pdf.text(ops, 'Sin firma registrada', MARGIN_X + 12, y + 40, { font: 'F3', size: 8, color: RGB_MUTED });
  }
  const commentStr = authorization?.returnComment || 'Transferencia realizada dentro de plazo ADM-PR-02.';
  pdf.textLines(
    ops,
    wrapText(`Observación: ${commentStr}`, CONTENT_W - 210, 8, false, 3),
    MARGIN_X + 195,
    y + 22,
    { font: 'F1', size: 8, lineHeight: 11, color: RGB_DARK }
  );
  y += 72;

  pdf.text(ops, 'COMPROBANTE BANCARIO DE DEVOLUCIÓN ADJUNTO:', MARGIN_X, y + 8, {
    font: 'F2',
    size: 8.5,
    color: RGB_GREEN,
  });
  y += 14;

  const imgBoxH = PAGE_H - y - 40;
  pdf.rect(ops, MARGIN_X, y, CONTENT_W, imgBoxH, { fill: RGB_GRAY_BG, stroke: RGB_BORDER });
  if (receiptName && receiptImg) {
    pdf.drawImageFit(
      ops,
      receiptName,
      receiptImg.width,
      receiptImg.height,
      MARGIN_X + 8,
      y + 8,
      CONTENT_W - 16,
      imgBoxH - 16
    );
  } else {
    pdf.text(ops, 'Sin imagen de comprobante adjunto.', MARGIN_X, y + imgBoxH / 2, {
      font: 'F3',
      size: 9,
      color: RGB_MUTED,
      align: 'center',
      boxWidth: CONTENT_W,
    });
  }

  return pdf.buildBytes(buildRendicionPdfFileName(effectiveReport, 'devolucion', demoMode));
}

export async function buildRendicionReembolsoPdfBlob({
  report = {},
  authorization = null,
  financeSignatureDataUrl = '',
  receiptDataUrl = '',
  isDemo = false,
} = {}) {
  const resolvedAdvanceAmt = Math.max(
    0,
    Number(authorization?.advanceAmountSnapshot ?? report.advanceAmount ?? report.advanceReceived) || 0
  );
  const effectiveReport = {
    ...report,
    workerName: report.workerName || authorization?.requesterName || report.requesterName || '',
    rut: report.rut || report.workerRut || '',
    projectName: report.projectName || authorization?.projectName || '',
    rendicionNumber: authorization?.rendicionNumber || report.rendicionNumber || '',
    advanceAmount: resolvedAdvanceAmt,
    advanceReceived: resolvedAdvanceAmt,
    items: Array.isArray(report.items) && report.items.length > 0 ? report.items : (authorization?.items || []),
  };
  const totals = computeExpenseReportTotals(effectiveReport);
  const demoMode =
    Boolean(isDemo) ||
    Boolean(effectiveReport.isDemo) ||
    String(effectiveReport.rendicionNumber || '').toUpperCase().startsWith('DEMO-');

  const receiptImg = await preparePdfImage(
    receiptDataUrl || authorization?.reimbursementReceiptDataUrl,
    { maxEdge: 1400, quality: 0.82 }
  );
  void financeSignatureDataUrl;

  const pdf = new PdfDocBuilder();
  const receiptName = receiptImg ? pdf.registerImage(receiptImg) : null;

  const ops = pdf.addPage();
  let y = pdf.drawCorporateHeader(ops, {
    docStripLeft: 'ADM-PR-02 Etapa 7 · Reembolso a Favor del Trabajador',
    title: 'COMPROBANTE DE REEMBOLSO FINANZAS',
    code: 'ADM-PR-02',
    version: '01',
    isDemo: demoMode,
  });

  const reimbAmount = Math.max(
    0,
    Number(authorization?.reimbursementAmount) ||
      Number(authorization?.settlementAmount) ||
      (totals.totalAmount > totals.advanceAmount ? totals.totalAmount - totals.advanceAmount : 0)
  );

  y = drawKeyValueGridRows(pdf, ops, y, [
    {
      leftLabel: 'N° Rendición',
      leftValue: effectiveReport.rendicionNumber || '-',
      leftBold: true,
      rightLabel: 'Proyecto / C. Costo',
      rightValue: effectiveReport.projectName || '-',
    },
    {
      leftLabel: 'Trabajador',
      leftValue: effectiveReport.workerName || '-',
      rightLabel: 'RUT',
      rightValue: effectiveReport.rut || '-',
    },
    {
      leftLabel: 'Total rendido',
      leftValue: formatClpCurrency(totals.totalAmount),
      rightLabel: 'Anticipo previo',
      rightValue: formatClpCurrency(totals.advanceAmount),
    },
    {
      leftLabel: 'Monto reembolsado ($)',
      leftValue: formatClpCurrency(reimbAmount),
      leftBold: true,
      leftColor: RGB_GREEN,
      leftFill: RGB_MINT,
      rightLabel: 'Fecha transferencia',
      rightValue:
        formatIsoDateToDashDdMmYyyy(
          authorization?.reimbursementDateIso || authorization?.financeResolvedDateIso
        ) || '-',
      rightBold: true,
    },
  ]);

  y += 10;
  pdf.rect(ops, MARGIN_X, y, CONTENT_W, 56, { fill: RGB_GRAY_BG, stroke: RGB_BORDER });
  pdf.text(ops, 'APROBACIÓN Y TRANSFERENCIA DE REEMBOLSO (FINANZAS):', MARGIN_X + 8, y + 14, {
    font: 'F2',
    size: 8,
    color: RGB_GREEN,
  });
  const finComment = authorization?.financeComment || 'Reembolso aprobado y transferido por Finanzas.';
  pdf.textLines(
    ops,
    [
      wrapText(
        `Jefatura de Finanzas: ${authorization?.financeHeadName || authorization?.financeHeadEmail || 'Finanzas CORE-TEC'} · Estado: ${authorization?.financeStatus || 'APROBADA_FINANZAS'}`,
        CONTENT_W - 16,
        8,
        false,
        1
      )[0],
      wrapText(`Observación: ${finComment}`, CONTENT_W - 16, 8, false, 1)[0],
    ],
    MARGIN_X + 8,
    y + 29,
    { font: 'F1', size: 8, lineHeight: 14, color: RGB_DARK }
  );
  y += 64;

  pdf.text(ops, 'COMPROBANTE BANCARIO DE REEMBOLSO ADJUNTO:', MARGIN_X, y + 8, {
    font: 'F2',
    size: 8.5,
    color: RGB_GREEN,
  });
  y += 14;

  const imgBoxH = PAGE_H - y - 40;
  pdf.rect(ops, MARGIN_X, y, CONTENT_W, imgBoxH, { fill: RGB_GRAY_BG, stroke: RGB_BORDER });
  if (receiptName && receiptImg) {
    pdf.drawImageFit(
      ops,
      receiptName,
      receiptImg.width,
      receiptImg.height,
      MARGIN_X + 8,
      y + 8,
      CONTENT_W - 16,
      imgBoxH - 16
    );
  } else {
    pdf.text(ops, 'Sin imagen de comprobante adjunto.', MARGIN_X, y + imgBoxH / 2, {
      font: 'F3',
      size: 9,
      color: RGB_MUTED,
      align: 'center',
      boxWidth: CONTENT_W,
    });
  }

  return pdf.buildBytes(buildRendicionPdfFileName(effectiveReport, 'reembolso', demoMode));
}

export async function buildAnticipoFirmasPdfBlob({
  advance = {},
  workerSignatureDataUrl = '',
  approverSignatureDataUrl = '',
  financeSignatureDataUrl = '',
  accountingSignatureDataUrl = '',
  transferReceiptDataUrl = '',
  isDemo = false,
} = {}) {
  const demoMode =
    Boolean(isDemo) ||
    Boolean(advance.isDemo) ||
    String(advance.id || '').toUpperCase().startsWith('DEMO-') ||
    String(advance.id || '').toUpperCase().startsWith('TEST-');

  const resolvedWorkerName = advance.workerName || advance.requesterName || advance.requesterEmail || '-';
  const resolvedRut = advance.rut || advance.requesterRut || '-';
  const resolvedRole = advance.roleTitle || advance.requesterRole || '-';
  const resolvedEmail = advance.workerEmail || advance.requesterEmail || '-';
  const resolvedReqDate =
    advance.requestedDateIso ||
    (advance.requestedAtMillis ? new Date(advance.requestedAtMillis).toISOString().slice(0, 10) : '');

  const workerImg = await preparePdfImage(
    workerSignatureDataUrl || advance.workerSignatureDataUrl || advance.requesterSignatureDataUrl,
    { maxEdge: 700, quality: 0.85 }
  );
  const supImg = await preparePdfImage(approverSignatureDataUrl || advance.approverSignatureDataUrl, {
    maxEdge: 700,
    quality: 0.85,
  });
  const accImg = await preparePdfImage(accountingSignatureDataUrl || advance.accountingSignatureDataUrl, {
    maxEdge: 700,
    quality: 0.85,
  });
  void financeSignatureDataUrl;
  const transferImg = await preparePdfImage(transferReceiptDataUrl || advance.transferReceiptDataUrl, {
    maxEdge: 1400,
    quality: 0.82,
  });

  const pdf = new PdfDocBuilder();
  const workerNameSig = workerImg ? pdf.registerImage(workerImg) : null;
  const supNameSig = supImg ? pdf.registerImage(supImg) : null;
  const accNameSig = accImg ? pdf.registerImage(accImg) : null;
  const transferNameImg = transferImg ? pdf.registerImage(transferImg) : null;

  const ops = pdf.addPage();
  let y = pdf.drawCorporateHeader(ops, {
    docStripLeft: 'ADM-FO-06 Solicitud de Fondo por Rendir / Anticipo · Versión 02',
    title: 'SOLICITUD DE ANTICIPO / FONDO POR RENDIR',
    code: 'ADM-FO-06',
    version: '02',
    isDemo: demoMode,
  });

  pdf.rect(ops, MARGIN_X, y, CONTENT_W, 20, { fill: RGB_GRAY_BG, stroke: RGB_BORDER });
  pdf.text(
    ops,
    'Autorización Sección 5 ADM-PR-02: Trabajador -> Jefatura Directa -> Finanzas (depósito y abono) -> Contabilidad (3ra firma y archivo).',
    MARGIN_X + 6,
    y + 13,
    { font: 'F3', size: 7.1, color: RGB_DARK }
  );
  y += 24;

  y = drawKeyValueGridRows(pdf, ops, y, [
    {
      leftLabel: 'Trabajador solicitante',
      leftValue: resolvedWorkerName,
      rightLabel: 'RUT',
      rightValue: resolvedRut,
    },
    {
      leftLabel: 'Cargo',
      leftValue: resolvedRole,
      rightLabel: 'Proyecto / C. Costo',
      rightValue: advance.projectName || '-',
    },
    {
      leftLabel: 'Período inicio',
      leftValue: formatIsoDateToDashDdMmYyyy(advance.periodStartIso || resolvedReqDate) || '-',
      rightLabel: 'Fecha solicitud',
      rightValue: formatIsoDateToDashDdMmYyyy(resolvedReqDate) || '-',
    },
    {
      leftLabel: 'Monto solicitado ($)',
      leftValue: formatClpCurrency(advance.amount || 0),
      leftBold: true,
      rightLabel: 'Estado actual',
      rightValue: advance.status || 'PENDIENTE_APROBACION',
      rightBold: true,
      rightColor: RGB_GREEN,
    },
  ]);

  y += 8;
  pdf.rect(ops, MARGIN_X, y, CONTENT_W, 42, { fill: RGB_YELLOW, stroke: RGB_BORDER });
  pdf.text(ops, 'Motivo / Destino de los fondos:', MARGIN_X + 6, y + 12, {
    font: 'F2',
    size: 8,
    color: RGB_DARK,
  });
  pdf.textLines(
    ops,
    wrapText(advance.reason || 'Gastos operacionales de proyecto en faena.', CONTENT_W - 14, 8, false, 2),
    MARGIN_X + 6,
    y + 24,
    { font: 'F1', size: 8, lineHeight: 11, color: RGB_BLUE_INPUT }
  );
  y += 48;

  pdf.rect(ops, MARGIN_X, y, CONTENT_W, 52, { fill: RGB_WHITE, stroke: RGB_BORDER });
  pdf.text(ops, 'Datos bancarios y depósito Finanzas (sin firma manuscrita):', MARGIN_X + 6, y + 12, {
    font: 'F2',
    size: 8,
    color: RGB_GREEN,
  });
  pdf.textLines(
    ops,
    [
      `Banco: ${advance.bankName || '-'}   |   Tipo de cuenta: ${advance.bankAccountType || '-'}`,
      `N° de cuenta: ${advance.bankAccountNumber || '-'}   |   Correo notificación: ${resolvedEmail}`,
      `Depósito Finanzas (${advance.financeHeadName || advance.financeHeadEmail || 'Pendiente'}): ${
        formatIsoDateToDashDdMmYyyy(advance.transferDateIso || advance.financeResolvedDateIso) || '-'
      } · Billetera: ${advance.walletCredited ? 'ABONADA' : 'Pendiente'}`,
    ],
    MARGIN_X + 6,
    y + 24,
    { font: 'F1', size: 7.7, lineHeight: 11, color: RGB_DARK }
  );
  y += 62;

  const boxGap = 8;
  const boxW = (CONTENT_W - boxGap * 2) / 3;
  const sigs = [
    {
      title: '1. Firma Trabajador',
      sigName: workerNameSig,
      sigImg: workerImg,
      l1: resolvedWorkerName,
      l2: formatIsoDateToDashDdMmYyyy(resolvedReqDate) || '-',
    },
    {
      title: '2. V°B° Jefatura Directa',
      sigName: supNameSig,
      sigImg: supImg,
      l1: advance.approverName || advance.approverEmail || 'Pendiente V°B°',
      l2: formatIsoDateToDashDdMmYyyy(advance.supervisorResolvedDateIso) || '-',
    },
    {
      title: '3. Firma Contabilidad',
      sigName: accNameSig,
      sigImg: accImg,
      l1: advance.accountingHeadName || advance.accountingHeadEmail || 'Pendiente Contabilidad',
      l2: formatIsoDateToDashDdMmYyyy(advance.accountingResolvedDateIso) || '-',
    },
  ];
  sigs.forEach((sb, i) => {
    const bx = MARGIN_X + i * (boxW + boxGap);
    pdf.rect(ops, bx, y, boxW, 15, { fill: RGB_MINT, stroke: RGB_BORDER });
    pdf.text(ops, sb.title, bx + 5, y + 10.5, { font: 'F2', size: 7.5, color: RGB_DARK });
    pdf.rect(ops, bx, y + 15, boxW, 56, { fill: RGB_WHITE, stroke: RGB_BORDER });
    if (sb.sigName && sb.sigImg) {
      pdf.drawImageFit(ops, sb.sigName, sb.sigImg.width, sb.sigImg.height, bx + 8, y + 18, boxW - 16, 50);
    } else {
      pdf.text(ops, 'Sin firma aún', bx + 5, y + 45, {
        font: 'F3',
        size: 7.5,
        color: RGB_MUTED,
        align: 'center',
        boxWidth: boxW - 10,
      });
    }
    pdf.rect(ops, bx, y + 71, boxW, 24, { fill: RGB_GRAY_BG, stroke: RGB_BORDER });
    pdf.text(ops, wrapText(sb.l1, boxW - 8, 7, true, 1)[0], bx + 4, y + 81, { font: 'F2', size: 7, color: RGB_DARK });
    pdf.text(ops, wrapText(sb.l2, boxW - 8, 6.8, false, 1)[0], bx + 4, y + 91, { font: 'F1', size: 6.8, color: RGB_MUTED });
  });

  if (transferNameImg && transferImg) {
    const ops2 = pdf.addPage();
    let y2 = pdf.drawCorporateHeader(ops2, {
      docStripLeft: 'ADM-FO-06 Respaldo de Transferencia de Anticipo',
      title: 'COMPROBANTE DE DEPÓSITO DE ANTICIPO',
      code: 'ADM-FO-06',
      version: '02',
      isDemo: demoMode,
    });
    pdf.rect(ops2, MARGIN_X, y2, CONTENT_W, 28, { fill: RGB_MINT, stroke: RGB_BORDER });
    pdf.text(
      ops2,
      `Depósito Finanzas: ${formatClpCurrency(advance.amount || 0)} · Fecha: ${
        formatIsoDateToDashDdMmYyyy(advance.transferDateIso || advance.financeResolvedDateIso) || '-'
      } · ${advance.transferNote || 'Transferencia acreditada en billetera'}`,
      MARGIN_X + 8,
      y2 + 17,
      { font: 'F2', size: 8, color: RGB_DARK }
    );
    y2 += 34;
    const h2 = PAGE_H - y2 - 40;
    pdf.rect(ops2, MARGIN_X, y2, CONTENT_W, h2, { fill: RGB_GRAY_BG, stroke: RGB_BORDER });
    pdf.drawImageFit(ops2, transferNameImg, transferImg.width, transferImg.height, MARGIN_X + 8, y2 + 8, CONTENT_W - 16, h2 - 16);
  }

  return pdf.buildBytes(buildAnticipoPdfFileName(advance, demoMode));
}

export async function buildRendicionPdfPackage({
  report = {},
  authorization = null,
  photos = [],
  signatureDataUrl = '',
  supervisorSignatureDataUrl = '',
  financeSignatureDataUrl = '',
  accountingSignatureDataUrl = '',
  isDemo = false,
} = {}) {
  const firms = await buildRendicionFirmasPdfBlob({
    report,
    authorization,
    signatureDataUrl,
    supervisorSignatureDataUrl,
    financeSignatureDataUrl,
    accountingSignatureDataUrl,
    isDemo,
  });
  const docs = await buildRendicionDocumentosPdfBlob({
    report,
    authorization,
    photos,
    isDemo,
  });
  const pdfs = [firms, docs];
  if (authorization?.returnReceiptDataUrl) {
    pdfs.push(
      await buildRendicionDevolucionPdfBlob({
        report,
        authorization,
        workerSignatureDataUrl: authorization.returnWorkerSignatureDataUrl || '',
        receiptDataUrl: authorization.returnReceiptDataUrl || '',
        isDemo,
      })
    );
  }
  if (authorization?.reimbursementReceiptDataUrl) {
    pdfs.push(
      await buildRendicionReembolsoPdfBlob({
        report,
        authorization,
        financeSignatureDataUrl:
          financeSignatureDataUrl || authorization?.financeSignatureDataUrl || '',
        receiptDataUrl: authorization.reimbursementReceiptDataUrl || '',
        isDemo,
      })
    );
  }
  return pdfs;
}

export async function buildMonthlyArchivePdfPackage({
  primaryReport = {},
  primaryAuth = null,
  primaryPdfFiles = [],
  allAuthorizations = [],
  allAdvances = [],
  photosByReportId = {},
  loadPhotosForReport = null,
  signatureDataUrl = '',
  isDemo = false,
} = {}) {
  const workerUid = String(primaryAuth?.requesterUid || primaryReport?.userId || '').trim();
  const workerEmail = String(primaryAuth?.requesterEmail || primaryReport?.userEmail || '')
    .trim()
    .toLowerCase();
  const targetMonth =
    extractExpensePeriodMonth(primaryReport.periodFrom, primaryReport.periodTo) ||
    extractPeriodYearMonth(primaryReport);

  const result = [];
  const usedNames = new Set();

  const appendUnique = (pdfObj, tag = 'extra') => {
    if (!pdfObj || !pdfObj.fileName) return;
    let candidate = pdfObj.fileName;
    if (usedNames.has(candidate)) {
      const safeTag = slugAscii(tag).slice(0, 24) || 'extra';
      const base = candidate.replace(/\.pdf$/i, '');
      candidate = `${base}_${safeTag}.pdf`;
      let n = 2;
      while (usedNames.has(candidate)) {
        candidate = `${base}_${safeTag}_${n}.pdf`;
        n += 1;
      }
    }
    usedNames.add(candidate);
    result.push(candidate === pdfObj.fileName ? pdfObj : { ...pdfObj, fileName: candidate });
  };

  (primaryPdfFiles || []).forEach((p, idx) => appendUnique(p, `p${idx}`));

  const matchesWorker = (reqUid = '', reqEmail = '') => {
    const uidOk = Boolean(workerUid) && String(reqUid || '').trim() === workerUid;
    const emailOk = Boolean(workerEmail) && String(reqEmail || '').trim().toLowerCase() === workerEmail;
    return uidOk || emailOk;
  };

  const extraAuths = (allAuthorizations || []).filter((auth) => {
    if (!auth) return false;
    if (!matchesWorker(auth.requesterUid, auth.requesterEmail)) return false;
    if (primaryAuth?.id && auth.id === primaryAuth.id) return false;
    if (primaryReport?.id && auth.reportId === primaryReport.id) return false;
    const st = String(auth.status || '').toUpperCase();
    const finSt = String(auth.financeStatus || '').toUpperCase();
    const archSt = String(auth.accountingArchiveStatus || '').toUpperCase();
    const isApproved = st === 'APROBADA' || finSt === 'APROBADA_FINANZAS' || archSt === 'ARCHIVADA_CERRADA';
    if (!isApproved) return false;
    return extractExpensePeriodMonth(auth.periodFrom, auth.periodTo) === targetMonth;
  });

  for (let idx = 0; idx < extraAuths.length; idx++) {
    const extraAuth = extraAuths[idx];
    const extraReport = {
      id: extraAuth.reportId || '',
      userId: extraAuth.requesterUid || '',
      userEmail: extraAuth.requesterEmail || '',
      workerName: extraAuth.requesterName || '',
      workerRole: extraAuth.requesterRole || '',
      projectId: extraAuth.projectId || '',
      projectName: extraAuth.projectName || '',
      periodFrom: extraAuth.periodFrom || '',
      periodTo: extraAuth.periodTo || '',
      submissionDate: extraAuth.submissionDate || '',
      advanceAmount: Number(extraAuth.advanceAmountSnapshot || 0),
      items: extraAuth.items || [],
      approverEmail: extraAuth.approverEmail || '',
      authorizationId: extraAuth.id || '',
      rendicionNumber: extraAuth.rendicionNumber || '',
    };
    let extraPhotos = photosByReportId?.[extraAuth.reportId] || [];
    if ((!extraPhotos || extraPhotos.length === 0) && typeof loadPhotosForReport === 'function' && extraAuth.reportId) {
      try {
        extraPhotos = (await loadPhotosForReport(extraAuth.reportId, extraAuth.requesterUid)) || [];
      } catch {}
    }
    const tag = extraAuth.rendicionNumber || `R${idx + 2}`;
    const firms = await buildRendicionFirmasPdfBlob({
      report: extraReport,
      authorization: extraAuth,
      signatureDataUrl,
      supervisorSignatureDataUrl: extraAuth.approverSignatureDataUrl || '',
      accountingSignatureDataUrl: extraAuth.accountingSignatureDataUrl || '',
      isDemo,
    });
    appendUnique(firms, tag);
    if (Array.isArray(extraPhotos) && extraPhotos.length > 0) {
      const docs = await buildRendicionDocumentosPdfBlob({
        report: extraReport,
        authorization: extraAuth,
        photos: extraPhotos,
        isDemo,
      });
      appendUnique(docs, tag);
    }
    if (extraAuth.returnReceiptDataUrl) {
      const retPdf = await buildRendicionDevolucionPdfBlob({
        report: extraReport,
        authorization: extraAuth,
        workerSignatureDataUrl: extraAuth.returnWorkerSignatureDataUrl || '',
        receiptDataUrl: extraAuth.returnReceiptDataUrl || '',
        isDemo,
      });
      appendUnique(retPdf, tag);
    }
    if (extraAuth.reimbursementReceiptDataUrl) {
      const reimbPdf = await buildRendicionReembolsoPdfBlob({
        report: extraReport,
        authorization: extraAuth,
        receiptDataUrl: extraAuth.reimbursementReceiptDataUrl || '',
        isDemo,
      });
      appendUnique(reimbPdf, tag);
    }
  }

  const eligibleAdvanceStatuses = new Set([
    'APROBADA_FINANZAS_POR_ENVIAR',
    'ENVIADA_A_CONTABILIDAD',
    'CONTABILIZADA_APROBADA',
  ]);
  const monthlyAdvances = (allAdvances || []).filter((adv) => {
    if (!adv || !matchesWorker(adv.requesterUid, adv.requesterEmail)) return false;
    const st = String(adv.status || '').toUpperCase();
    if (!eligibleAdvanceStatuses.has(st)) return false;
    const advMonth = extractPeriodYearMonth({
      transferDateIso: adv.transferDateIso,
      financeResolvedDateIso: adv.financeResolvedDateIso,
      accountingResolvedDateIso: adv.accountingResolvedDateIso,
      supervisorResolvedDateIso: adv.supervisorResolvedDateIso,
      requestedAtMillis: adv.requestedAtMillis,
    });
    return advMonth === targetMonth;
  });

  for (let idx = 0; idx < monthlyAdvances.length; idx++) {
    const adv = monthlyAdvances[idx];
    const advPdf = await buildAnticipoFirmasPdfBlob({
      advance: adv,
      isDemo,
    });
    appendUnique(advPdf, `A${idx + 1}_${String(adv.id || '').slice(-4)}`);
  }

  return result;
}
