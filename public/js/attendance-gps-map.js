import {
  STANDALONE_BODEGA_PROJECT_ID,
  adminTierForEmail,
  currentTodayDateKey,
  formatDisplayDate,
  isProjectAdmin,
  normalizeEmail,
  normalizeUserCode,
  resolveProfileDisplayName,
} from './models.js';
import { haversineKm, isValidCoordinate } from './gps-zone-map.js';

export const GPS_MAP_USER_PALETTE = [
  '#22C55E', // Emerald
  '#3B82F6', // Royal Blue
  '#F59E0B', // Amber
  '#EF4444', // Red
  '#A855F7', // Purple
  '#06B6D4', // Cyan
  '#EC4899', // Pink
  '#84CC16', // Lime
  '#F97316', // Orange
  '#14B8A6', // Teal
  '#6366F1', // Indigo
  '#EAB308', // Yellow
  '#F43F5E', // Rose
  '#0EA5E9', // Sky
  '#10B981', // Mint
  '#D946EF', // Fuchsia
];

export const DEFAULT_PROJECT_RADIUS_KM = 8.0;
export const DEFAULT_BODEGA_RADIUS_KM = 1.5;
export const GPS_MAP_RADIUS_OPTIONS_KM = [0.5, 1.5, 3, 5, 8, 15, 25];

const MONTHS_SHORT_ES = [
  'ene', 'feb', 'mar', 'abr', 'may', 'jun',
  'jul', 'ago', 'sep', 'oct', 'nov', 'dic',
];

const MONTHS_FULL_ES = [
  'Enero', 'Febrero', 'Marzo', 'Abril', 'Mayo', 'Junio',
  'Julio', 'Agosto', 'Septiembre', 'Octubre', 'Noviembre', 'Diciembre',
];

function parseIsoDateKey(dateKey) {
  const parts = String(dateKey || '').trim().split('-').map(Number);
  if (parts.length !== 3 || !parts[0] || !parts[1] || !parts[2]) return null;
  return new Date(parts[0], parts[1] - 1, parts[2]);
}

function toIsoDateKey(dt) {
  const y = dt.getFullYear();
  const m = String(dt.getMonth() + 1).padStart(2, '0');
  const d = String(dt.getDate()).padStart(2, '0');
  return `${y}-${m}-${d}`;
}

export function dateKeyFromMillis(millis) {
  const n = Number(millis);
  if (!Number.isFinite(n) || n <= 0) return '';
  const dt = new Date(n);
  if (Number.isNaN(dt.getTime())) return '';
  return toIsoDateKey(dt);
}

export function computeMapPeriodWindow(anchorDateKey = currentTodayDateKey(), periodMode = 'WEEK') {
  const mode = String(periodMode || 'WEEK').toUpperCase();
  const base = parseIsoDateKey(anchorDateKey) || parseIsoDateKey(currentTodayDateKey()) || new Date();
  const cleanAnchor = toIsoDateKey(base);

  if (mode === 'DAY') {
    const label = `${base.getDate()} ${MONTHS_SHORT_ES[base.getMonth()]} ${base.getFullYear()}`;
    return {
      mode: 'DAY',
      anchorDateKey: cleanAnchor,
      startDateKey: cleanAnchor,
      endDateKey: cleanAnchor,
      label,
      shortRange: formatDisplayDate(cleanAnchor),
    };
  }

  if (mode === 'MONTH') {
    const start = new Date(base.getFullYear(), base.getMonth(), 1);
    const end = new Date(base.getFullYear(), base.getMonth() + 1, 0);
    return {
      mode: 'MONTH',
      anchorDateKey: cleanAnchor,
      startDateKey: toIsoDateKey(start),
      endDateKey: toIsoDateKey(end),
      label: `${MONTHS_FULL_ES[base.getMonth()]} ${base.getFullYear()}`,
      shortRange: `${start.getDate()}–${end.getDate()} ${MONTHS_SHORT_ES[base.getMonth()]}`,
    };
  }

  // Default: ISO Week (Monday -> Sunday)
  const jsDay = base.getDay(); // 0=Sun..6=Sat
  const diffToMonday = jsDay === 0 ? -6 : 1 - jsDay;
  const start = new Date(base.getFullYear(), base.getMonth(), base.getDate() + diffToMonday);
  const end = new Date(start.getFullYear(), start.getMonth(), start.getDate() + 6);
  const sameMonth = start.getMonth() === end.getMonth();
  const label = sameMonth
    ? `${start.getDate()}–${end.getDate()} ${MONTHS_SHORT_ES[end.getMonth()]} ${end.getFullYear()}`
    : `${start.getDate()} ${MONTHS_SHORT_ES[start.getMonth()]} – ${end.getDate()} ${MONTHS_SHORT_ES[end.getMonth()]} ${end.getFullYear()}`;

  return {
    mode: 'WEEK',
    anchorDateKey: cleanAnchor,
    startDateKey: toIsoDateKey(start),
    endDateKey: toIsoDateKey(end),
    label,
    shortRange: label,
  };
}

export function shiftMapAnchorDate(anchorDateKey, periodMode = 'WEEK', delta = 0) {
  const base = parseIsoDateKey(anchorDateKey) || parseIsoDateKey(currentTodayDateKey()) || new Date();
  const step = Number(delta) || 0;
  const mode = String(periodMode || 'WEEK').toUpperCase();
  if (mode === 'DAY') {
    base.setDate(base.getDate() + step);
    return toIsoDateKey(base);
  }
  if (mode === 'MONTH') {
    const target = new Date(base.getFullYear(), base.getMonth() + step, 1);
    return toIsoDateKey(target);
  }
  base.setDate(base.getDate() + step * 7);
  return toIsoDateKey(base);
}

export function stableUserColor(userKey, usedColors = null) {
  const clean = String(userKey || '').trim().toLowerCase();
  let hash = 2166136261;
  for (let i = 0; i < clean.length; i++) {
    hash ^= clean.charCodeAt(i);
    hash = Math.imul(hash, 16777619);
  }
  const baseIdx = Math.abs(hash) % GPS_MAP_USER_PALETTE.length;
  if (!usedColors) return GPS_MAP_USER_PALETTE[baseIdx];
  for (let offset = 0; offset < GPS_MAP_USER_PALETTE.length; offset++) {
    const candidate = GPS_MAP_USER_PALETTE[(baseIdx + offset) % GPS_MAP_USER_PALETTE.length];
    if (!usedColors.has(candidate)) {
      usedColors.add(candidate);
      return candidate;
    }
  }
  return GPS_MAP_USER_PALETTE[baseIdx];
}

export function userInitialsFromName(name) {
  const parts = String(name || '')
    .trim()
    .split(/\s+/)
    .filter(Boolean);
  if (parts.length === 0) return 'US';
  if (parts.length === 1) return parts[0].slice(0, 2).toUpperCase();
  return `${parts[0][0] || ''}${parts[1][0] || ''}`.toUpperCase();
}

export function buildAvailableMapPlaces(projects = []) {
  const activeRealProjects = (projects || [])
    .filter((p) => p && !p.deleted && p.id && !String(p.id).startsWith('__standalone_'))
    .slice()
    .sort((a, b) => String(a.name || '').localeCompare(String(b.name || '')));

  const places = activeRealProjects.map((p) => ({
    key: `PROJECT:${p.id}`,
    type: 'PROJECT',
    projectId: p.id,
    label: p.code ? `${p.code} · ${p.name}` : p.name || 'Proyecto',
    shortLabel: p.name || p.code || 'Proyecto',
    defaultRadiusKm: DEFAULT_PROJECT_RADIUS_KM,
    defaultLayer: 'SATELLITE',
    project: p,
  }));

  places.push({
    key: 'BODEGA',
    type: 'BODEGA',
    projectId: STANDALONE_BODEGA_PROJECT_ID,
    label: 'Bodega',
    shortLabel: 'Bodega',
    defaultRadiusKm: DEFAULT_BODEGA_RADIUS_KM,
    defaultLayer: 'STREET',
    project: null,
  });

  return places;
}

export function recordMatchesMapPlace(rec, placeKey) {
  if (!rec || String(rec.id || '').startsWith('auto_')) return false;
  const wt = String(rec.workType || 'PROYECTO').toUpperCase();
  if (wt === 'CASA') return false;
  if (placeKey === 'BODEGA') {
    return wt === 'BODEGA' || rec.projectId === STANDALONE_BODEGA_PROJECT_ID;
  }
  if (String(placeKey || '').startsWith('PROJECT:')) {
    const pid = String(placeKey).slice('PROJECT:'.length);
    return rec.projectId === pid && wt !== 'BODEGA';
  }
  return false;
}

function isEmailAdminInWorkspace(emailLower, project, workspaceAdmins, workerProfiles) {
  const clean = normalizeEmail(emailLower);
  if (!clean) return false;
  if (project && isProjectAdmin(project, clean, '')) {
    return adminTierForEmail(project, clean) !== 'CORPORATE';
  }
  const platList = (workspaceAdmins?.platinumEmails || []).map(normalizeEmail);
  const appList = (workspaceAdmins?.approverEmails || []).map(normalizeEmail);
  if (platList.includes(clean) || appList.includes(clean)) return true;
  const wp = (workerProfiles || []).find((w) => normalizeEmail(w.email) === clean);
  if (!wp) return false;
  const role = String(wp.role || '').toUpperCase();
  const tier = String(wp.adminTier || '').toUpperCase();
  return (role === 'ADMIN' || role === 'OWNER' || tier === 'PLATINUM' || tier === 'GOLD') && tier !== 'CORPORATE';
}

export function classifyAttendanceObservations(
  rec,
  { project = null, workspaceAdmins = null, workerProfiles = [], projects = [] } = {}
) {
  const noteStr = String(rec?.note || '').trim();
  const isManual =
    rec?.manualTime === true ||
    /manual|editad/i.test(noteStr);

  const markedDateKey = dateKeyFromMillis(rec?.markedAtMillis);
  const recDateKey = String(rec?.dateKey || '').trim();
  const isOutOfDate =
    (!!markedDateKey && !!recDateKey && markedDateKey !== recDateKey) ||
    /fecha\s+pasada|fuera\s+de\s+fecha|retroactiv/i.test(noteStr);

  const targetEmail = normalizeEmail(rec?.userEmail);
  const markerEmail = normalizeEmail(rec?.markedByEmail);
  const isDifferentActor =
    !!markerEmail &&
    markerEmail !== 'sistema' &&
    markerEmail !== targetEmail;

  const markerDisplayName = isDifferentActor
    ? resolveProfileDisplayName(markerEmail, rec?.markedByName || markerEmail, workerProfiles, projects) ||
      rec?.markedByName ||
      markerEmail
    : '';

  const isRegisteredByAdmin =
    isDifferentActor && isEmailAdminInWorkspace(markerEmail, project, workspaceAdmins, workerProfiles);
  const isMarkedByPeer = isDifferentActor && !isRegisteredByAdmin;

  const badges = [];
  if (isManual) {
    badges.push({ type: 'MANUAL', label: 'Manual' });
  }
  if (isOutOfDate) {
    badges.push({
      type: 'OUT_OF_DATE',
      label: markedDateKey ? `Fuera de fecha (${formatDisplayDate(markedDateKey)})` : 'Fuera de fecha',
    });
  }
  if (isRegisteredByAdmin) {
    badges.push({
      type: 'ADMIN',
      label: `Registrado por Admin (${markerDisplayName})`,
    });
  } else if (isMarkedByPeer) {
    badges.push({
      type: 'GROUP',
      label: `Marcado en grupo (${markerDisplayName})`,
    });
  }

  return {
    isManual,
    isOutOfDate,
    markedDateKey,
    isRegisteredByAdmin,
    isMarkedByPeer,
    registeredByName: markerDisplayName,
    hasAnyObservation: badges.length > 0,
    badges,
  };
}

function medianNumber(values) {
  if (!values || values.length === 0) return 0;
  const sorted = values.slice().sort((a, b) => a - b);
  const mid = Math.floor(sorted.length / 2);
  return sorted.length % 2 === 1 ? sorted[mid] : (sorted[mid - 1] + sorted[mid]) / 2;
}

export function computeRobustNormalCenter(points = [], normalRadiusKm = DEFAULT_PROJECT_RADIUS_KM) {
  if (!points || points.length === 0) return null;
  if (points.length === 1) {
    return { lat: points[0].lat, lon: points[0].lon, clusterSize: 1 };
  }
  // Find the densest neighborhood within normalRadiusKm (immune to distant outliers)
  const searchRadius = Math.max(0.5, Number(normalRadiusKm) || DEFAULT_PROJECT_RADIUS_KM);
  let bestNeighbors = [points[0]];
  for (let i = 0; i < points.length; i++) {
    const p = points[i];
    const neighbors = [];
    for (let j = 0; j < points.length; j++) {
      if (haversineKm(p.lat, p.lon, points[j].lat, points[j].lon) <= searchRadius) {
        neighbors.push(points[j]);
      }
    }
    if (neighbors.length > bestNeighbors.length) {
      bestNeighbors = neighbors;
    }
  }
  return {
    lat: medianNumber(bestNeighbors.map((p) => p.lat)),
    lon: medianNumber(bestNeighbors.map((p) => p.lon)),
    clusterSize: bestNeighbors.length,
  };
}

function buildZoneBoundingBox(points, centerLat, centerLon, minHalfSpanKm = 0.45) {
  let minLat = centerLat;
  let maxLat = centerLat;
  let minLon = centerLon;
  let maxLon = centerLon;
  for (const p of points) {
    if (p.lat < minLat) minLat = p.lat;
    if (p.lat > maxLat) maxLat = p.lat;
    if (p.lon < minLon) minLon = p.lon;
    if (p.lon > maxLon) maxLon = p.lon;
  }
  const cosLat = Math.max(Math.abs(Math.cos((centerLat * Math.PI) / 180)), 0.2);
  const halfLatKm = Math.max(minHalfSpanKm, ((maxLat - minLat) / 2) * 111.32 * 1.45);
  const halfLonKm = Math.max(minHalfSpanKm * 1.35, ((maxLon - minLon) / 2) * 111.32 * cosLat * 1.45);
  const latDeg = halfLatKm / 111.32;
  const lonDeg = halfLonKm / (111.32 * cosLat);
  const boxCenterLat = (minLat + maxLat) / 2;
  const boxCenterLon = (minLon + maxLon) / 2;
  return {
    centerLat: boxCenterLat,
    centerLon: boxCenterLon,
    minLat: boxCenterLat - latDeg,
    maxLat: boxCenterLat + latDeg,
    minLon: boxCenterLon - lonDeg,
    maxLon: boxCenterLon + lonDeg,
  };
}

function clusterOutlierPoints(outlierPoints, normalCenter, clusterRadiusKm) {
  const clusters = [];
  const radius = Math.max(2.0, clusterRadiusKm);
  for (const pt of outlierPoints) {
    let best = null;
    let bestDist = Infinity;
    for (const c of clusters) {
      const d = haversineKm(pt.lat, pt.lon, c.seedLat, c.seedLon);
      if (d <= radius && d < bestDist) {
        bestDist = d;
        best = c;
      }
    }
    if (best) {
      best.points.push(pt);
    } else {
      clusters.push({ seedLat: pt.lat, seedLon: pt.lon, points: [pt] });
    }
  }

  return clusters
    .map((c, idx) => {
      const cLat = medianNumber(c.points.map((p) => p.lat));
      const cLon = medianNumber(c.points.map((p) => p.lon));
      const distKm = normalCenter ? haversineKm(normalCenter.lat, normalCenter.lon, cLat, cLon) : 0;
      const bbox = buildZoneBoundingBox(c.points, cLat, cLon, 0.55);
      return {
        id: `outlier_zone_${idx + 1}`,
        zoneIndex: idx + 1,
        title: `Zona lejana #${idx + 1}`,
        centerLat: cLat,
        centerLon: cLon,
        distanceFromNormalKm: distKm,
        bbox,
        points: c.points,
        googleMapsUrl: `https://www.google.com/maps?q=${cLat.toFixed(6)},${cLon.toFixed(6)}`,
      };
    })
    .sort((a, b) => b.points.length - a.points.length || a.distanceFromNormalKm - b.distanceFromNormalKm);
}

export function buildAttendanceGpsMapSnapshot({
  records = [],
  projects = [],
  workerProfiles = [],
  workspaceAdmins = null,
  placeKey = '',
  periodMode = 'WEEK',
  anchorDateKey = currentTodayDateKey(),
  normalRadiusKm = null,
  pointFilter = 'ALL',
  selectedUserKey = '',
}) {
  const places = buildAvailableMapPlaces(projects);
  const activePlace = places.find((p) => p.key === placeKey) || places[0] || null;
  const resolvedPlaceKey = activePlace?.key || '';
  const period = computeMapPeriodWindow(anchorDateKey, periodMode);
  const effectiveRadiusKm =
    Number(normalRadiusKm) > 0
      ? Number(normalRadiusKm)
      : activePlace?.defaultRadiusKm || DEFAULT_PROJECT_RADIUS_KM;

  const allPlaceRecords = (records || []).filter((rec) => recordMatchesMapPlace(rec, resolvedPlaceKey));
  const periodRecords = allPlaceRecords
    .filter((rec) => {
      const dk = String(rec.dateKey || '').trim();
      return dk >= period.startDateKey && dk <= period.endDateKey;
    })
    .sort(
      (a, b) =>
        String(b.dateKey || '').localeCompare(String(a.dateKey || '')) ||
        String(a.entryTime || '').localeCompare(String(b.entryTime || ''))
    );

  // Extract historical points across the place to anchor a STATIC Normal Zone
  const historicalGps = [];
  for (const rec of allPlaceRecords) {
    if (isValidCoordinate(rec.entryLat, rec.entryLon)) {
      historicalGps.push({ lat: Number(rec.entryLat), lon: Number(rec.entryLon) });
    }
    if (isValidCoordinate(rec.exitLat, rec.exitLon)) {
      historicalGps.push({ lat: Number(rec.exitLat), lon: Number(rec.exitLon) });
    }
  }

  // Assign stable distinct colors to users present in the period
  const userMap = new Map();
  const usedColors = new Set();
  const getOrCreateUser = (rec) => {
    const email = normalizeEmail(rec.userEmail);
    const key = email || String(rec.userId || '').trim() || String(rec.userName || '').trim().toLowerCase();
    if (!key) return null;
    if (!userMap.has(key)) {
      const displayName =
        resolveProfileDisplayName(email || rec.userId, rec.userName, workerProfiles, projects) || key;
      const wp = (workerProfiles || []).find((w) => email && normalizeEmail(w.email) === email);
      const userCode = normalizeUserCode(wp?.userCode || rec.userCode || '');
      userMap.set(key, {
        userKey: key,
        email,
        displayName,
        initials: userInitialsFromName(displayName),
        userCode,
        color: stableUserColor(key, usedColors),
        pointCount: 0,
        outlierCount: 0,
        noGpsCount: 0,
      });
    }
    return userMap.get(key);
  };

  const allPeriodPoints = [];
  const noGpsRecords = [];
  const filterMode = String(pointFilter || 'ALL').toUpperCase();

  for (const rec of periodRecords) {
    const user = getOrCreateUser(rec);
    if (!user) continue;
    const obs = classifyAttendanceObservations(rec, {
      project: activePlace?.project || null,
      workspaceAdmins,
      workerProfiles,
      projects,
    });
    const hasEntryGps = isValidCoordinate(rec.entryLat, rec.entryLon);
    const hasExitGps = isValidCoordinate(rec.exitLat, rec.exitLon);

    if (!hasEntryGps && !hasExitGps) {
      user.noGpsCount += 1;
      noGpsRecords.push({
        id: rec.id || `${user.userKey}_${rec.dateKey}`,
        userKey: user.userKey,
        displayName: user.displayName,
        userColor: user.color,
        initials: user.initials,
        dateKey: rec.dateKey || '',
        displayDate: formatDisplayDate(rec.dateKey || ''),
        entryTime: rec.entryTime || '',
        exitTime: rec.exitTime || '',
        modality: String(rec.modality || 'NORMAL').toUpperCase(),
        note: String(rec.note || '').trim(),
        observations: obs,
      });
      continue;
    }

    if (hasEntryGps && filterMode !== 'EXIT') {
      user.pointCount += 1;
      allPeriodPoints.push({
        id: `${rec.id || `${user.userKey}_${rec.dateKey}`}_ENTRY`,
        recordId: rec.id || `${user.userKey}_${rec.dateKey}`,
        userKey: user.userKey,
        displayName: user.displayName,
        userColor: user.color,
        initials: user.initials,
        dateKey: rec.dateKey || '',
        displayDate: formatDisplayDate(rec.dateKey || ''),
        timeHhMm: rec.entryTime || '',
        isExit: false,
        lat: Number(rec.entryLat),
        lon: Number(rec.entryLon),
        modality: String(rec.modality || 'NORMAL').toUpperCase(),
        note: String(rec.note || '').trim(),
        observations: obs,
        googleMapsUrl: `https://www.google.com/maps?q=${Number(rec.entryLat).toFixed(6)},${Number(rec.entryLon).toFixed(6)}`,
      });
    }
    if (hasExitGps && filterMode !== 'ENTRY') {
      user.pointCount += 1;
      allPeriodPoints.push({
        id: `${rec.id || `${user.userKey}_${rec.dateKey}`}_EXIT`,
        recordId: rec.id || `${user.userKey}_${rec.dateKey}`,
        userKey: user.userKey,
        displayName: user.displayName,
        userColor: user.color,
        initials: user.initials,
        dateKey: rec.dateKey || '',
        displayDate: formatDisplayDate(rec.dateKey || ''),
        timeHhMm: rec.exitTime || '',
        isExit: true,
        lat: Number(rec.exitLat),
        lon: Number(rec.exitLon),
        modality: String(rec.modality || 'NORMAL').toUpperCase(),
        note: String(rec.note || '').trim(),
        observations: obs,
        googleMapsUrl: `https://www.google.com/maps?q=${Number(rec.exitLat).toFixed(6)},${Number(rec.exitLon).toFixed(6)}`,
      });
    }
  }

  const normalCenter = computeRobustNormalCenter(
    historicalGps.length > 0 ? historicalGps : allPeriodPoints,
    effectiveRadiusKm
  );

  const normalPoints = [];
  const outlierPoints = [];
  for (const pt of allPeriodPoints) {
    const distKm = normalCenter ? haversineKm(normalCenter.lat, normalCenter.lon, pt.lat, pt.lon) : 0;
    const enriched = { ...pt, distanceFromNormalKm: distKm, isOutlier: distKm > effectiveRadiusKm };
    if (enriched.isOutlier) {
      outlierPoints.push(enriched);
      const u = userMap.get(pt.userKey);
      if (u) u.outlierCount += 1;
    } else {
      normalPoints.push(enriched);
    }
  }

  const normalBbox = normalCenter
    ? buildZoneBoundingBox(
        normalPoints.length > 0 ? normalPoints : [{ lat: normalCenter.lat, lon: normalCenter.lon }],
        normalCenter.lat,
        normalCenter.lon,
        Math.min(effectiveRadiusKm * 0.6, activePlace?.type === 'BODEGA' ? 0.5 : 1.6)
      )
    : null;

  const outlierZones = clusterOutlierPoints(
    outlierPoints,
    normalCenter,
    Math.max(2.0, effectiveRadiusKm * 0.75)
  );

  // Pair entry -> exit lines on the same record inside normal zone
  const recordSegments = [];
  const byRecord = new Map();
  for (const pt of normalPoints) {
    if (!byRecord.has(pt.recordId)) byRecord.set(pt.recordId, {});
    const bucket = byRecord.get(pt.recordId);
    if (pt.isExit) bucket.exit = pt;
    else bucket.entry = pt;
  }
  for (const pair of byRecord.values()) {
    if (pair.entry && pair.exit) {
      recordSegments.push({
        userKey: pair.entry.userKey,
        color: pair.entry.userColor,
        from: pair.entry,
        to: pair.exit,
      });
    }
  }

  const users = [...userMap.values()].sort((a, b) => a.displayName.localeCompare(b.displayName));
  const cleanSelectedUser = users.some((u) => u.userKey === selectedUserKey) ? selectedUserKey : '';

  return {
    places,
    activePlace,
    period,
    normalRadiusKm: effectiveRadiusKm,
    normalCenter,
    normalZone: normalCenter
      ? {
          id: 'normal_zone',
          title: activePlace?.label || 'Zona normal',
          centerLat: normalCenter.lat,
          centerLon: normalCenter.lon,
          bbox: normalBbox,
          points: normalPoints,
          segments: recordSegments,
          googleMapsUrl: `https://www.google.com/maps?q=${normalCenter.lat.toFixed(6)},${normalCenter.lon.toFixed(6)}`,
        }
      : null,
    outlierZones,
    allPoints: [...normalPoints, ...outlierPoints],
    noGpsRecords,
    users,
    selectedUserKey: cleanSelectedUser,
    stats: {
      totalRecordsInPeriod: periodRecords.length,
      totalGpsPoints: normalPoints.length + outlierPoints.length,
      normalPointsCount: normalPoints.length,
      outlierPointsCount: outlierPoints.length,
      outlierZonesCount: outlierZones.length,
      noGpsCount: noGpsRecords.length,
      observedCount:
        allPeriodPoints.filter((p) => p.observations.hasAnyObservation).length +
        noGpsRecords.filter((r) => r.observations.hasAnyObservation).length,
    },
  };
}

// ============================================================
// Web Mercator Static Tile Viewport Math (0-SDK, Low-Data)
// ============================================================
const TILE_SIZE = 256;

export function latLonToWorldPx(lat, lon, zoom) {
  const clampedLat = Math.max(-85.05112878, Math.min(85.05112878, Number(lat) || 0));
  const sin = Math.sin((clampedLat * Math.PI) / 180);
  const scale = TILE_SIZE * Math.pow(2, zoom);
  const x = ((Number(lon) + 180) / 360) * scale;
  const y = (0.5 - Math.log((1 + sin) / (1 - sin)) / (4 * Math.PI)) * scale;
  return { x, y };
}

export function computeStaticTileViewport(bbox, canvasWidth = 560, canvasHeight = 360) {
  if (!bbox) return null;
  const w = Math.max(200, Number(canvasWidth) || 560);
  const h = Math.max(140, Number(canvasHeight) || 360);
  const padW = w * 0.84;
  const padH = h * 0.80;

  let chosenZoom = 14;
  for (let z = 17; z >= 4; z--) {
    const nw = latLonToWorldPx(bbox.maxLat, bbox.minLon, z);
    const se = latLonToWorldPx(bbox.minLat, bbox.maxLon, z);
    const spanX = Math.abs(se.x - nw.x);
    const spanY = Math.abs(se.y - nw.y);
    if (spanX <= padW && spanY <= padH) {
      chosenZoom = z;
      break;
    }
  }

  const centerWorld = latLonToWorldPx(bbox.centerLat, bbox.centerLon, chosenZoom);
  const originWorldX = centerWorld.x - w / 2;
  const originWorldY = centerWorld.y - h / 2;
  const maxTileIdx = Math.pow(2, chosenZoom) - 1;

  const txMin = Math.max(0, Math.floor(originWorldX / TILE_SIZE));
  const txMax = Math.min(maxTileIdx, Math.floor((originWorldX + w) / TILE_SIZE));
  const tyMin = Math.max(0, Math.floor(originWorldY / TILE_SIZE));
  const tyMax = Math.min(maxTileIdx, Math.floor((originWorldY + h) / TILE_SIZE));

  const tiles = [];
  for (let ty = tyMin; ty <= tyMax; ty++) {
    for (let tx = txMin; tx <= txMax; tx++) {
      tiles.push({
        z: chosenZoom,
        x: tx,
        y: ty,
        drawX: Math.round(tx * TILE_SIZE - originWorldX),
        drawY: Math.round(ty * TILE_SIZE - originWorldY),
      });
    }
  }

  const metersPerPixel =
    (156543.03392 * Math.cos((bbox.centerLat * Math.PI) / 180)) / Math.pow(2, chosenZoom);

  return {
    zoom: chosenZoom,
    width: w,
    height: h,
    originWorldX,
    originWorldY,
    metersPerPixel,
    tiles,
    project(lat, lon) {
      const world = latLonToWorldPx(lat, lon, chosenZoom);
      return {
        x: world.x - originWorldX,
        y: world.y - originWorldY,
      };
    },
  };
}

export function buildStaticTileUrl(layerMode, z, x, y) {
  const mode = String(layerMode || 'SATELLITE').toUpperCase();
  if (mode === 'STREET') {
    return `https://tile.openstreetmap.org/${z}/${x}/${y}.png`;
  }
  return `https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/${z}/${y}/${x}`;
}

export function formatDistanceKmShort(km) {
  const n = Number(km);
  if (!Number.isFinite(n) || n < 0) return '0 m';
  if (n < 1) return `${Math.round(n * 1000)} m`;
  if (n < 10) return `${n.toFixed(1)} km`;
  return `${Math.round(n)} km`;
}
