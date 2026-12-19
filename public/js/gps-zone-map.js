import {
  normalizeEmail,
  normalizeUserCode,
  resolveProfileDisplayName,
  resolvedPlaceForRecord,
} from './models.js';

export const MAX_ZONE_RADIUS_KM = 12.0;
export const MIN_HALF_SPAN_KM = 0.6;
export const MAX_DISPLAY_HALF_SPAN_KM = 25.0;
export const MAP_WIDTH = 560;
export const MAP_HEIGHT = 330;

const EARTH_RADIUS_KM = 6371.0;

export function isValidCoordinate(lat, lon) {
  if (lat === null || lat === undefined || lon === null || lon === undefined) return false;
  const nLat = Number(lat);
  const nLon = Number(lon);
  if (!Number.isFinite(nLat) || !Number.isFinite(nLon)) return false;
  if (nLat < -90 || nLat > 90 || nLon < -180 || nLon > 180) return false;
  if (Math.abs(nLat) < 1e-4 && Math.abs(nLon) < 1e-4) return false;
  return true;
}

export function haversineKm(lat1, lon1, lat2, lon2) {
  const rad = Math.PI / 180;
  const dLat = (lat2 - lat1) * rad;
  const dLon = (lon2 - lon1) * rad;
  const a =
    Math.sin(dLat / 2) * Math.sin(dLat / 2) +
    Math.cos(lat1 * rad) * Math.cos(lat2 * rad) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
  const c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(Math.max(0, 1 - a)));
  return EARTH_RADIUS_KM * c;
}

function shortDayMonth(dateKey, displayDate) {
  const parts = String(dateKey || '').trim().split('-');
  if (parts.length === 3 && parts[1].length === 2 && parts[2].length === 2) {
    return `${parts[2]}/${parts[1]}`;
  }
  return String(displayDate || '').trim().slice(0, 5) || '--/--';
}

export function extractUserGpsZones({
  records = [],
  workerProfiles = [],
  projects = [],
  maxZoneRadiusKm = MAX_ZONE_RADIUS_KM,
}) {
  const projectsById = new Map((projects || []).map((p) => [p.id, p]));
  const rawPointsByUser = new Map();

  const sortedRecords = (records || [])
    .filter((rec) => rec && !String(rec.id || '').startsWith('auto_') && String(rec.workType || 'PROYECTO').toUpperCase() !== 'CASA')
    .slice()
    .sort((a, b) => String(a.dateKey || '').localeCompare(String(b.dateKey || '')) || String(a.entryTime || '').localeCompare(String(b.entryTime || '')));

  for (const rec of sortedRecords) {
    const email = normalizeEmail(rec.userEmail);
    const key = email || String(rec.userId || '').trim() || String(rec.userName || '').trim().toLowerCase();
    if (!key) continue;

    const ddMm = shortDayMonth(rec.dateKey, rec.displayDate);
    const placeName = resolvedPlaceForRecord(rec, projectsById);

    if (isValidCoordinate(rec.entryLat, rec.entryLon)) {
      if (!rawPointsByUser.has(key)) rawPointsByUser.set(key, []);
      rawPointsByUser.get(key).push({
        rec,
        point: {
          dateKey: rec.dateKey || '',
          displayDate: ddMm,
          label: `${ddMm} Ing`,
          lat: Number(rec.entryLat),
          lon: Number(rec.entryLon),
          isExit: false,
          placeName,
        },
      });
    }
    if (isValidCoordinate(rec.exitLat, rec.exitLon)) {
      if (!rawPointsByUser.has(key)) rawPointsByUser.set(key, []);
      rawPointsByUser.get(key).push({
        rec,
        point: {
          dateKey: rec.dateKey || '',
          displayDate: ddMm,
          label: `${ddMm} Sal`,
          lat: Number(rec.exitLat),
          lon: Number(rec.exitLon),
          isExit: true,
          placeName,
        },
      });
    }
  }

  const groups = [];
  for (const [userKey, pairs] of rawPointsByUser.entries()) {
    if (!pairs.length) continue;
    const firstRec = pairs[0].rec;
    const recEmail = normalizeEmail(firstRec.userEmail);
    const displayName =
      resolveProfileDisplayName(recEmail || firstRec.userId, firstRec.userName, workerProfiles, projects) || userKey;
    const matched = (workerProfiles || []).find((w) => recEmail && normalizeEmail(w.email) === recEmail);
    const userCode = normalizeUserCode(matched?.userCode || firstRec.userCode || '');
    const zones = clusterPointsIntoZones(pairs.map((p) => p.point), maxZoneRadiusKm);
    if (zones.length > 0) {
      groups.push({ userKey, displayName, userCode, zones });
    }
  }

  return groups.sort((a, b) => a.displayName.localeCompare(b.displayName));
}

export function clusterPointsIntoZones(points, maxZoneRadiusKm = MAX_ZONE_RADIUS_KM) {
  if (!points || points.length === 0) return [];
  const sorted = points
    .slice()
    .sort((a, b) => String(a.dateKey).localeCompare(String(b.dateKey)) || Number(a.isExit) - Number(b.isExit));

  const clusters = [];
  for (const pt of sorted) {
    let bestCluster = null;
    let bestDist = Infinity;
    for (const c of clusters) {
      const d = haversineKm(pt.lat, pt.lon, c.seedLat, c.seedLon);
      if (d <= maxZoneRadiusKm && d < bestDist) {
        bestDist = d;
        bestCluster = c;
      }
    }
    if (bestCluster) {
      bestCluster.points.push(pt);
    } else {
      clusters.push({ seedLat: pt.lat, seedLon: pt.lon, points: [pt] });
    }
  }

  const plotW = MAP_WIDTH - 74;
  const plotH = MAP_HEIGHT - 102;
  const aspect = plotW / plotH;

  return clusters.map((cluster, idx) => {
    const pts = cluster.points;
    let minRawLat = Infinity;
    let maxRawLat = -Infinity;
    let minRawLon = Infinity;
    let maxRawLon = -Infinity;
    for (const p of pts) {
      if (p.lat < minRawLat) minRawLat = p.lat;
      if (p.lat > maxRawLat) maxRawLat = p.lat;
      if (p.lon < minRawLon) minRawLon = p.lon;
      if (p.lon > maxRawLon) maxRawLon = p.lon;
    }

    const centerLat = (minRawLat + maxRawLat) / 2;
    const centerLon = (minRawLon + maxRawLon) / 2;
    const cosLat = Math.max(Math.abs(Math.cos((centerLat * Math.PI) / 180)), 0.2);

    const rawLatHalfKm = ((maxRawLat - minRawLat) / 2) * 111.32 * 1.35;
    const rawLonHalfKm = ((maxRawLon - minRawLon) / 2) * 111.32 * cosLat * 1.35;
    let maxDistFromCenterKm = 0;
    for (const p of pts) {
      const d = haversineKm(centerLat, centerLon, p.lat, p.lon);
      if (d > maxDistFromCenterKm) maxDistFromCenterKm = d;
    }

    const halfHeightKm = Math.min(
      MAX_DISPLAY_HALF_SPAN_KM,
      Math.max(MIN_HALF_SPAN_KM, Math.max(rawLatHalfKm, rawLonHalfKm / aspect))
    );
    const halfWidthKm = Math.min(MAX_DISPLAY_HALF_SPAN_KM * aspect, halfHeightKm * aspect);

    const latHalfDeg = halfHeightKm / 111.32;
    const lonHalfDeg = halfWidthKm / (111.32 * cosLat);

    const firstDate = pts[0].displayDate;
    const lastDate = pts[pts.length - 1].displayDate;
    const dateRangeLabel = firstDate === lastDate ? firstDate : `${firstDate} - ${lastDate}`;
    const radiusKm = Math.max(MIN_HALF_SPAN_KM, Math.max(maxDistFromCenterKm, halfHeightKm));
    const googleMapsUrl = `https://www.google.com/maps?q=${centerLat.toFixed(6)},${centerLon.toFixed(6)}`;

    return {
      zoneIndex: idx + 1,
      title: `Zona ${idx + 1}`,
      centerLat,
      centerLon,
      radiusKm,
      minLat: centerLat - latHalfDeg,
      maxLat: centerLat + latHalfDeg,
      minLon: centerLon - lonHalfDeg,
      maxLon: centerLon + lonHalfDeg,
      dateRangeLabel,
      googleMapsUrl,
      points: pts,
    };
  });
}

const FONT_5X7 = {
  ' ': [0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00],
  '-': [0x00, 0x00, 0x00, 0x1F, 0x00, 0x00, 0x00],
  '.': [0x00, 0x00, 0x00, 0x00, 0x00, 0x0C, 0x0C],
  ',': [0x00, 0x00, 0x00, 0x00, 0x00, 0x06, 0x04],
  '/': [0x01, 0x02, 0x02, 0x04, 0x08, 0x08, 0x10],
  ':': [0x00, 0x0C, 0x0C, 0x00, 0x0C, 0x0C, 0x00],
  '(': [0x02, 0x04, 0x08, 0x08, 0x08, 0x04, 0x02],
  ')': [0x08, 0x04, 0x02, 0x02, 0x02, 0x04, 0x08],
  '+': [0x00, 0x04, 0x04, 0x1F, 0x04, 0x04, 0x00],
  '0': [0x0E, 0x11, 0x13, 0x15, 0x19, 0x11, 0x0E],
  '1': [0x04, 0x0C, 0x04, 0x04, 0x04, 0x04, 0x0E],
  '2': [0x0E, 0x11, 0x01, 0x06, 0x08, 0x10, 0x1F],
  '3': [0x1F, 0x02, 0x04, 0x06, 0x01, 0x11, 0x0E],
  '4': [0x02, 0x06, 0x0A, 0x12, 0x1F, 0x02, 0x02],
  '5': [0x1F, 0x10, 0x1E, 0x01, 0x01, 0x11, 0x0E],
  '6': [0x06, 0x08, 0x10, 0x1E, 0x11, 0x11, 0x0E],
  '7': [0x1F, 0x01, 0x02, 0x04, 0x08, 0x08, 0x08],
  '8': [0x0E, 0x11, 0x11, 0x0E, 0x11, 0x11, 0x0E],
  '9': [0x0E, 0x11, 0x11, 0x0F, 0x01, 0x02, 0x0C],
  'A': [0x0E, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11],
  'B': [0x1E, 0x11, 0x11, 0x1E, 0x11, 0x11, 0x1E],
  'C': [0x0E, 0x11, 0x10, 0x10, 0x10, 0x11, 0x0E],
  'D': [0x1E, 0x11, 0x11, 0x11, 0x11, 0x11, 0x1E],
  'E': [0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x1F],
  'F': [0x1F, 0x10, 0x10, 0x1E, 0x10, 0x10, 0x10],
  'G': [0x0E, 0x11, 0x10, 0x17, 0x11, 0x11, 0x0F],
  'H': [0x11, 0x11, 0x11, 0x1F, 0x11, 0x11, 0x11],
  'I': [0x0E, 0x04, 0x04, 0x04, 0x04, 0x04, 0x0E],
  'J': [0x07, 0x02, 0x02, 0x02, 0x12, 0x12, 0x0C],
  'K': [0x11, 0x12, 0x14, 0x18, 0x14, 0x12, 0x11],
  'L': [0x10, 0x10, 0x10, 0x10, 0x10, 0x10, 0x1F],
  'M': [0x11, 0x1B, 0x15, 0x15, 0x11, 0x11, 0x11],
  'N': [0x11, 0x19, 0x15, 0x13, 0x11, 0x11, 0x11],
  'O': [0x0E, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E],
  'P': [0x1E, 0x11, 0x11, 0x1E, 0x10, 0x10, 0x10],
  'Q': [0x0E, 0x11, 0x11, 0x11, 0x15, 0x12, 0x0D],
  'R': [0x1E, 0x11, 0x11, 0x1E, 0x14, 0x12, 0x11],
  'S': [0x0E, 0x11, 0x10, 0x0E, 0x01, 0x11, 0x0E],
  'T': [0x1F, 0x04, 0x04, 0x04, 0x04, 0x04, 0x04],
  'U': [0x11, 0x11, 0x11, 0x11, 0x11, 0x11, 0x0E],
  'V': [0x11, 0x11, 0x11, 0x11, 0x11, 0x0A, 0x04],
  'W': [0x11, 0x11, 0x11, 0x15, 0x15, 0x1B, 0x11],
  'X': [0x11, 0x11, 0x0A, 0x04, 0x0A, 0x11, 0x11],
  'Y': [0x11, 0x11, 0x0A, 0x04, 0x04, 0x04, 0x04],
  'Z': [0x1F, 0x01, 0x02, 0x04, 0x08, 0x10, 0x1F],
};

function normalizeBitmapText(raw) {
  return String(raw || '')
    .toUpperCase()
    .replace(/[ÁÀÄÂ]/g, 'A')
    .replace(/[ÉÈËÊ]/g, 'E')
    .replace(/[ÍÌÏÎ]/g, 'I')
    .replace(/[ÓÒÖÔ]/g, 'O')
    .replace(/[ÚÙÜÛ]/g, 'U')
    .replace(/Ñ/g, 'N')
    .replace(/[·—–]/g, '-');
}

const PNG_CRC_TABLE = (() => {
  const t = new Uint32Array(256);
  for (let i = 0; i < 256; i++) {
    let c = i;
    for (let k = 0; k < 8; k++) c = (c & 1) ? (0xedb88320 ^ (c >>> 1)) : (c >>> 1);
    t[i] = c >>> 0;
  }
  return t;
})();

function crc32Bytes(bytes) {
  let crc = 0xffffffff;
  for (let i = 0; i < bytes.length; i++) {
    crc = PNG_CRC_TABLE[(crc ^ bytes[i]) & 0xff] ^ (crc >>> 8);
  }
  return (crc ^ 0xffffffff) >>> 0;
}

function adler32Bytes(bytes) {
  let s1 = 1;
  let s2 = 0;
  for (let i = 0; i < bytes.length; i++) {
    s1 = (s1 + bytes[i]) % 65521;
    s2 = (s2 + s1) % 65521;
  }
  return ((s2 << 16) | s1) >>> 0;
}

function makePngChunk(type, data) {
  const chunk = new Uint8Array(12 + data.length);
  const view = new DataView(chunk.buffer);
  view.setUint32(0, data.length, false);
  for (let i = 0; i < 4; i++) chunk[4 + i] = type.charCodeAt(i);
  chunk.set(data, 8);
  const crc = crc32Bytes(chunk.subarray(4, 8 + data.length));
  view.setUint32(8 + data.length, crc, false);
  return chunk;
}

export function encodeRgbPng(width, height, rgbPixels) {
  const scanlineBytes = 1 + width * 3;
  const raw = new Uint8Array(height * scanlineBytes);
  let ptr = 0;
  for (let y = 0; y < height; y++) {
    raw[ptr++] = 0; // filter none
    const rowOff = y * width;
    for (let x = 0; x < width; x++) {
      const c = rgbPixels[rowOff + x];
      raw[ptr++] = (c >>> 16) & 0xff;
      raw[ptr++] = (c >>> 8) & 0xff;
      raw[ptr++] = c & 0xff;
    }
  }

  // RFC 1950 zlib stream with RFC 1951 uncompressed DEFLATE blocks (<= 65535 bytes each)
  const maxBlock = 65535;
  const numBlocks = Math.max(1, Math.ceil(raw.length / maxBlock));
  const idatPayload = new Uint8Array(2 + raw.length + numBlocks * 5 + 4);
  idatPayload[0] = 0x78; // CMF: 32K window, deflate
  idatPayload[1] = 0x01; // FLG: no dict, check bits (0x7801 % 31 === 0)
  let outPos = 2;
  let srcPos = 0;
  for (let b = 0; b < numBlocks; b++) {
    const remaining = raw.length - srcPos;
    const len = Math.min(maxBlock, remaining);
    const isFinal = b === numBlocks - 1 ? 1 : 0;
    const nlen = (~len) & 0xffff;
    idatPayload[outPos++] = isFinal;
    idatPayload[outPos++] = len & 0xff;
    idatPayload[outPos++] = (len >>> 8) & 0xff;
    idatPayload[outPos++] = nlen & 0xff;
    idatPayload[outPos++] = (nlen >>> 8) & 0xff;
    idatPayload.set(raw.subarray(srcPos, srcPos + len), outPos);
    outPos += len;
    srcPos += len;
  }
  const adler = adler32Bytes(raw);
  idatPayload[outPos++] = (adler >>> 24) & 0xff;
  idatPayload[outPos++] = (adler >>> 16) & 0xff;
  idatPayload[outPos++] = (adler >>> 8) & 0xff;
  idatPayload[outPos++] = adler & 0xff;

  const ihdrData = new Uint8Array(13);
  const iv = new DataView(ihdrData.buffer);
  iv.setUint32(0, width, false);
  iv.setUint32(4, height, false);
  ihdrData[8] = 8; // bit depth
  ihdrData[9] = 2; // RGB
  ihdrData[10] = 0;
  ihdrData[11] = 0;
  ihdrData[12] = 0;

  const sig = new Uint8Array([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  const ihdrChunk = makePngChunk('IHDR', ihdrData);
  const idatChunk = makePngChunk('IDAT', idatPayload);
  const iendChunk = makePngChunk('IEND', new Uint8Array(0));

  const png = new Uint8Array(sig.length + ihdrChunk.length + idatChunk.length + iendChunk.length);
  let p = 0;
  png.set(sig, p); p += sig.length;
  png.set(ihdrChunk, p); p += ihdrChunk.length;
  png.set(idatChunk, p); p += idatChunk.length;
  png.set(iendChunk, p);
  return png;
}

export function buildUserZoneMapPng(userName, zone) {
  const w = MAP_WIDTH;
  const h = MAP_HEIGHT;
  const pixels = new Uint32Array(w * h);
  pixels.fill(0xf8faf9);

  const setPx = (x, y, rgb) => {
    if (x >= 0 && x < w && y >= 0 && y < h) {
      pixels[y * w + x] = rgb & 0xffffff;
    }
  };
  const fillRect = (x0, y0, rw, rh, rgb) => {
    const xs = Math.max(0, x0);
    const ys = Math.max(0, y0);
    const xe = Math.min(w, x0 + rw);
    const ye = Math.min(h, y0 + rh);
    for (let y = ys; y < ye; y++) {
      const base = y * w;
      for (let x = xs; x < xe; x++) pixels[base + x] = rgb & 0xffffff;
    }
  };
  const drawRectBorder = (x0, y0, rw, rh, rgb) => {
    for (let x = x0; x < x0 + rw; x++) {
      setPx(x, y0, rgb);
      setPx(x, y0 + rh - 1, rgb);
    }
    for (let y = y0; y < y0 + rh; y++) {
      setPx(x0, y, rgb);
      setPx(x0 + rw - 1, y, rgb);
    }
  };
  const drawLine = (x0, y0, x1, y1, rgb, thickness = 1) => {
    const dx = Math.abs(x1 - x0);
    const dy = Math.abs(y1 - y0);
    const sx = x0 < x1 ? 1 : -1;
    const sy = y0 < y1 ? 1 : -1;
    let err = dx - dy;
    let cx = x0;
    let cy = y0;
    const half = Math.floor(thickness / 2);
    while (true) {
      for (let oy = -half; oy <= half; oy++) {
        for (let ox = -half; ox <= half; ox++) setPx(cx + ox, cy + oy, rgb);
      }
      if (cx === x1 && cy === y1) break;
      const e2 = 2 * err;
      if (e2 > -dy) { err -= dy; cx += sx; }
      if (e2 < dx) { err += dx; cy += sy; }
    }
  };
  const fillCircle = (cx, cy, r, rgb) => {
    const r2 = r * r;
    for (let dy = -r; dy <= r; dy++) {
      for (let dx = -r; dx <= r; dx++) {
        if (dx * dx + dy * dy <= r2) setPx(cx + dx, cy + dy, rgb);
      }
    }
  };
  const drawText = (x, y, text, rgb, scale = 1) => {
    let cursorX = x;
    for (const ch of normalizeBitmapText(text)) {
      const glyph = FONT_5X7[ch] || FONT_5X7[' '];
      for (let row = 0; row < 7; row++) {
        const bits = glyph[row];
        for (let col = 0; col < 5; col++) {
          if ((bits & (1 << (4 - col))) !== 0) {
            fillRect(cursorX + col * scale, y + row * scale, scale, scale, rgb);
          }
        }
      }
      cursorX += 6 * scale;
    }
  };

  // Header
  fillRect(0, 0, w, 38, 0x1b4332);
  const safeName = normalizeBitmapText(userName).slice(0, 24);
  drawText(12, 12, `${safeName} - ${String(zone.title || '').toUpperCase()}`, 0xffffff, 2);
  const meta = `${zone.dateRangeLabel} (${zone.points.length} PTS)`;
  drawText(Math.max(12, w - 12 - meta.length * 6), 16, meta, 0xd8f3dc, 1);

  const plotX = 56;
  const plotY = 48;
  const plotW = w - 74;
  const plotH = h - 102;
  fillRect(plotX, plotY, plotW, plotH, 0xffffff);

  const latSpan = Math.max(zone.maxLat - zone.minLat, 1e-6);
  const lonSpan = Math.max(zone.maxLon - zone.minLon, 1e-6);

  for (let i = 1; i <= 3; i++) {
    const gx = plotX + Math.floor((plotW * i) / 4);
    const gy = plotY + Math.floor((plotH * i) / 4);
    for (let y = plotY; y < plotY + plotH; y += 4) {
      setPx(gx, y, 0xdce6e0);
      setPx(gx, y + 1, 0xdce6e0);
    }
    for (let x = plotX; x < plotX + plotW; x += 4) {
      setPx(x, gy, 0xdce6e0);
      setPx(x + 1, gy, 0xdce6e0);
    }
    const tickLat = (zone.maxLat - (latSpan * i) / 4).toFixed(2);
    const tickLon = (zone.minLon + (lonSpan * i) / 4).toFixed(2);
    drawText(6, gy - 3, tickLat, 0x526059, 1);
    drawText(gx - tickLon.length * 3, plotY + plotH + 6, tickLon, 0x526059, 1);
  }
  drawRectBorder(plotX, plotY, plotW, plotH, 0x8ba698);

  const toPixel = (lat, lon) => {
    const px = Math.min(plotX + plotW - 8, Math.max(plotX + 8, plotX + Math.round(((lon - zone.minLon) / lonSpan) * (plotW - 24)) + 12));
    const py = Math.min(plotY + plotH - 8, Math.max(plotY + 8, plotY + Math.round(((zone.maxLat - lat) / latSpan) * (plotH - 24)) + 12));
    return [px, py];
  };

  const projected = zone.points.map((pt, idx) => {
    let [px, py] = toPixel(pt.lat, pt.lon);
    const overlapsPrev = zone.points.slice(0, idx).some((prev) => {
      const [ox, oy] = toPixel(prev.lat, prev.lon);
      return Math.abs(ox - px) <= 4 && Math.abs(oy - py) <= 4;
    });
    if (overlapsPrev && pt.isExit) {
      px = Math.min(plotX + plotW - 10, px + 8);
      py = Math.max(plotY + 10, py - 5);
    }
    return { pt, px, py };
  });

  for (let i = 0; i < projected.length - 1; i++) {
    drawLine(projected[i].px, projected[i].py, projected[i + 1].px, projected[i + 1].py, 0x7a9085, 2);
  }
  for (const { pt, px, py } of projected) {
    fillCircle(px, py, pt.isExit ? 7 : 8, 0xffffff);
    fillCircle(px, py, pt.isExit ? 5 : 6, pt.isExit ? 0xc62828 : 0x1e8e3e);
  }

  const placedLabels = [];
  for (const { pt, px, py } of projected) {
    const tag = `${pt.displayDate}${pt.isExit ? 'S' : 'I'}`;
    const tw = tag.length * 6 + 6;
    const th = 11;
    const candidates = [
      [px + 9, py - 6],
      [px - tw - 9, py - 6],
      [px - Math.floor(tw / 2), py - 19],
      [px - Math.floor(tw / 2), py + 10],
    ];
    const chosen = candidates.find(([lx, ly]) =>
      lx >= plotX + 3 &&
      lx + tw <= plotX + plotW - 3 &&
      ly >= plotY + 3 &&
      ly + th <= plotY + plotH - 3 &&
      placedLabels.every((b) => lx + tw < b.x0 || lx > b.x1 || ly + th < b.y0 || ly > b.y1)
    );
    if (chosen) {
      const [lx, ly] = chosen;
      placedLabels.push({ x0: lx - 2, y0: ly - 2, x1: lx + tw + 2, y1: ly + th + 2 });
      fillRect(lx, ly, tw, th, 0xf3f7f4);
      drawRectBorder(lx, ly, tw, th, pt.isExit ? 0xe57373 : 0x81c784);
      drawText(lx + 3, ly + 2, tag, 0x1a1c19, 1);
    }
  }

  // North arrow
  const nx = plotX + plotW - 22;
  const ny = plotY + 10;
  fillRect(nx - 8, ny - 4, 18, 28, 0xf3f7f4);
  drawRectBorder(nx - 8, ny - 4, 18, 28, 0xb8c9c0);
  drawText(nx - 2, ny, 'N', 0x1b4332, 1);
  drawLine(nx + 1, ny + 10, nx + 1, ny + 21, 0x1b4332, 2);
  drawLine(nx - 3, ny + 14, nx + 1, ny + 10, 0x1b4332, 1);
  drawLine(nx + 5, ny + 14, nx + 1, ny + 10, 0x1b4332, 1);

  // Footer: Scale bar + legend
  const totalPlotWidthKm = Math.max(0.2, lonSpan * 111.32 * Math.max(Math.abs(Math.cos((zone.centerLat * Math.PI) / 180)), 0.2));
  const nice = [0.2, 0.5, 1, 2, 5, 10, 20];
  let chosenKm = 1;
  for (const d of nice) {
    const bp = (d / totalPlotWidthKm) * plotW;
    if (bp >= 42 && bp <= 140) chosenKm = d;
  }
  const barPx = Math.min(140, Math.max(30, Math.round((chosenKm / totalPlotWidthKm) * plotW)));
  const footY = h - 28;
  fillRect(0, h - 40, w, 40, 0xedf3ef);
  drawLine(0, h - 40, w, h - 40, 0xcbd5ce, 1);
  drawLine(56, footY + 6, 56 + barPx, footY + 6, 0x1b4332, 2);
  drawLine(56, footY + 1, 56, footY + 11, 0x1b4332, 2);
  drawLine(56 + barPx, footY + 1, 56 + barPx, footY + 11, 0x1b4332, 2);
  const scaleLbl = chosenKm < 1 ? `${Math.round(chosenKm * 1000)} M` : `${chosenKm} KM`;
  drawText(56 + barPx + 8, footY + 2, scaleLbl, 0x1b4332, 1);

  fillCircle(220, footY + 6, 5, 0x1e8e3e);
  drawText(230, footY + 2, 'INGRESO', 0x1a1c19, 1);
  fillCircle(286, footY + 6, 5, 0xc62828);
  drawText(296, footY + 2, 'SALIDA', 0x1a1c19, 1);
  const centerLbl = `CENTRO ${zone.centerLat.toFixed(4)}, ${zone.centerLon.toFixed(4)}`;
  drawText(Math.max(345, w - 12 - centerLbl.length * 6), footY + 2, centerLbl, 0x495057, 1);

  return encodeRgbPng(w, h, pixels);
}
