import {
  GPS_MAP_RADIUS_OPTIONS_KM,
  buildAttendanceGpsMapSnapshot,
  buildStaticTileUrl,
  computeStaticTileViewport,
  formatDistanceKmShort,
  shiftMapAnchorDate,
} from './attendance-gps-map.js';
import { currentTodayDateKey } from './models.js';
import { esc, showToast } from './ui-helpers.js';

const MAP_TILE_CACHE_NAME = 'avance-map-tiles-v1';
const memoryTileImages = new Map();
const renderedPointHitboxes = new Map(); // canvasId -> [{ point, x, y, r }]

async function loadCachedTileImage(layerMode, z, x, y, forceRefresh = false) {
  const key = `${layerMode}:${z}:${x}:${y}`;
  if (!forceRefresh && memoryTileImages.has(key)) {
    return { img: memoryTileImages.get(key), fromCache: true };
  }
  const url = buildStaticTileUrl(layerMode, z, x, y);
  let blob = null;
  let fromCache = false;

  try {
    if (typeof caches !== 'undefined') {
      const cache = await caches.open(MAP_TILE_CACHE_NAME);
      if (!forceRefresh) {
        const cachedResp = await cache.match(url);
        if (cachedResp && cachedResp.ok) {
          blob = await cachedResp.blob();
          fromCache = true;
        }
      }
      if (!blob) {
        const resp = await fetch(url, { mode: 'cors', credentials: 'omit' });
        if (resp && resp.ok) {
          await cache.put(url, resp.clone());
          blob = await resp.blob();
        }
      }
    } else {
      const resp = await fetch(url, { mode: 'cors', credentials: 'omit' });
      if (resp && resp.ok) blob = await resp.blob();
    }
  } catch {
    blob = null;
  }

  if (!blob) return { img: null, fromCache: false };

  const img = await new Promise((resolve) => {
    const objectUrl = URL.createObjectURL(blob);
    const el = new Image();
    el.onload = () => {
      URL.revokeObjectURL(objectUrl);
      resolve(el);
    };
    el.onerror = () => {
      URL.revokeObjectURL(objectUrl);
      resolve(null);
    };
    el.src = objectUrl;
  });

  if (img) memoryTileImages.set(key, img);
  return { img, fromCache };
}

function isDarkThemeActive() {
  return typeof document !== 'undefined' && document.documentElement.getAttribute('data-theme') === 'dark';
}

function drawVectorBackground(ctx, viewport, dark) {
  const { width, height } = viewport;
  ctx.fillStyle = dark ? '#101B15' : '#ECF3EE';
  ctx.fillRect(0, 0, width, height);

  ctx.strokeStyle = dark ? 'rgba(155, 190, 168, 0.14)' : 'rgba(31, 116, 69, 0.12)';
  ctx.lineWidth = 1;
  const step = 48;
  for (let x = step; x < width; x += step) {
    ctx.beginPath();
    ctx.moveTo(x, 0);
    ctx.lineTo(x, height);
    ctx.stroke();
  }
  for (let y = step; y < height; y += step) {
    ctx.beginPath();
    ctx.moveTo(0, y);
    ctx.lineTo(width, y);
    ctx.stroke();
  }
}

function drawScaleAndCompass(ctx, viewport, dark, overImagery) {
  const { width, height, metersPerPixel } = viewport;
  const targetMeters = metersPerPixel * 96;
  const niceSteps = [25, 50, 100, 200, 500, 1000, 2000, 5000, 10000, 20000, 50000];
  let chosenM = 500;
  for (const m of niceSteps) {
    if (m <= targetMeters * 1.35) chosenM = m;
  }
  const barPx = Math.max(36, Math.min(132, Math.round(chosenM / Math.max(metersPerPixel, 0.01))));
  const scaleLabel = chosenM < 1000 ? `${chosenM} m` : `${chosenM / 1000} km`;

  // Scale bar pill
  const sx = 12;
  const sy = height - 22;
  ctx.save();
  ctx.fillStyle = overImagery || dark ? 'rgba(9, 15, 12, 0.72)' : 'rgba(255, 255, 255, 0.86)';
  ctx.beginPath();
  ctx.roundRect(sx - 6, sy - 12, barPx + 62, 22, 999);
  ctx.fill();

  ctx.strokeStyle = overImagery || dark ? '#F8FAFC' : '#0F1914';
  ctx.lineWidth = 2;
  ctx.beginPath();
  ctx.moveTo(sx, sy + 2);
  ctx.lineTo(sx + barPx, sy + 2);
  ctx.moveTo(sx, sy - 2);
  ctx.lineTo(sx, sy + 4);
  ctx.moveTo(sx + barPx, sy - 2);
  ctx.lineTo(sx + barPx, sy + 4);
  ctx.stroke();

  ctx.fillStyle = overImagery || dark ? '#F8FAFC' : '#0F1914';
  ctx.font = '700 11px Inter, system-ui, sans-serif';
  ctx.fillText(scaleLabel, sx + barPx + 7, sy + 4);

  // North indicator
  const nx = width - 22;
  const ny = height - 22;
  ctx.fillStyle = overImagery || dark ? 'rgba(9, 15, 12, 0.72)' : 'rgba(255, 255, 255, 0.86)';
  ctx.beginPath();
  ctx.arc(nx, ny - 2, 13, 0, Math.PI * 2);
  ctx.fill();
  ctx.fillStyle = overImagery || dark ? '#6EE7B7' : '#1F7445';
  ctx.font = '800 10px Inter, system-ui, sans-serif';
  ctx.textAlign = 'center';
  ctx.fillText('N', nx, ny + 1);
  ctx.restore();
}

function drawPointsOverlay(ctx, viewport, zone, {
  normalRadiusKm,
  isNormalZone,
  selectedUserKey,
  selectedPointId,
  showLines,
  overImagery,
  dark,
  canvasId,
}) {
  const hitboxes = [];

  // Optional normal zone dashed perimeter circle
  if (isNormalZone && Number(normalRadiusKm) > 0) {
    const c = viewport.project(zone.centerLat, zone.centerLon);
    const radiusPx = (normalRadiusKm * 1000) / Math.max(viewport.metersPerPixel, 0.1);
    if (radiusPx >= 12 && radiusPx <= viewport.width * 1.6) {
      ctx.save();
      ctx.setLineDash([6, 5]);
      ctx.strokeStyle = overImagery ? 'rgba(110, 231, 183, 0.85)' : 'rgba(31, 116, 69, 0.55)';
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.arc(c.x, c.y, radiusPx, 0, Math.PI * 2);
      ctx.stroke();
      ctx.fillStyle = overImagery ? 'rgba(78, 209, 132, 0.08)' : 'rgba(31, 116, 69, 0.06)';
      ctx.fill();
      ctx.restore();
    }
  }

  // Optional Entry -> Exit dashed lines
  if (showLines && Array.isArray(zone.segments)) {
    for (const seg of zone.segments) {
      const dimmed = !!selectedUserKey && seg.userKey !== selectedUserKey;
      const p1 = viewport.project(seg.from.lat, seg.from.lon);
      const p2 = viewport.project(seg.to.lat, seg.to.lon);
      ctx.save();
      ctx.globalAlpha = dimmed ? 0.15 : 0.72;
      ctx.setLineDash([4, 4]);
      ctx.strokeStyle = seg.color;
      ctx.lineWidth = 2;
      ctx.beginPath();
      ctx.moveTo(p1.x, p1.y);
      ctx.lineTo(p2.x, p2.y);
      ctx.stroke();
      ctx.restore();
    }
  }

  // Spread overlapping points slightly so every dot is tappable
  const placed = [];
  const pointsOrdered = (zone.points || []).slice().sort((a, b) => {
    const aSel = a.id === selectedPointId ? 1 : 0;
    const bSel = b.id === selectedPointId ? 1 : 0;
    return aSel - bSel;
  });

  for (const pt of pointsOrdered) {
    let { x, y } = viewport.project(pt.lat, pt.lon);
    let overlapCount = 0;
    for (const prev of placed) {
      if (Math.hypot(prev.x - x, prev.y - y) < 9) overlapCount += 1;
    }
    if (overlapCount > 0) {
      const angle = (overlapCount * 2.39996) % (Math.PI * 2);
      const spread = 8 + Math.min(overlapCount, 6) * 2.5;
      x += Math.cos(angle) * spread;
      y += Math.sin(angle) * spread;
    }
    x = Math.max(14, Math.min(viewport.width - 14, x));
    y = Math.max(14, Math.min(viewport.height - 28, y));
    placed.push({ x, y });

    const isSelected = pt.id === selectedPointId;
    const dimmed = !!selectedUserKey && pt.userKey !== selectedUserKey && !isSelected;
    const obs = pt.observations || {};
    const radius = isSelected ? 10.5 : pt.isExit ? 7.5 : 8;

    ctx.save();
    ctx.globalAlpha = dimmed ? 0.22 : 1.0;

    // Observation halo ring
    if (obs.isOutOfDate || obs.isManual || obs.isRegisteredByAdmin) {
      const haloColor = obs.isOutOfDate
        ? '#EF4444'
        : obs.isManual
          ? '#F59E0B'
          : '#38BDF8';
      ctx.strokeStyle = haloColor;
      ctx.lineWidth = isSelected ? 3.5 : 2.5;
      ctx.beginPath();
      ctx.arc(x, y, radius + 4, 0, Math.PI * 2);
      ctx.stroke();
    }

    // Selected white glow ring
    if (isSelected) {
      ctx.strokeStyle = '#FFFFFF';
      ctx.lineWidth = 3;
      ctx.beginPath();
      ctx.arc(x, y, radius + 6.5, 0, Math.PI * 2);
      ctx.stroke();
    }

    // Marker shape: Circle = Entry, Diamond = Exit
    ctx.fillStyle = pt.userColor;
    ctx.strokeStyle = overImagery || dark ? '#FFFFFF' : '#0F1914';
    ctx.lineWidth = 2;
    ctx.beginPath();
    if (pt.isExit) {
      ctx.moveTo(x, y - radius);
      ctx.lineTo(x + radius, y);
      ctx.lineTo(x, y + radius);
      ctx.lineTo(x - radius, y);
      ctx.closePath();
    } else {
      ctx.arc(x, y, radius, 0, Math.PI * 2);
    }
    ctx.fill();
    ctx.stroke();

    // User initials inside marker when selected or few points
    if (isSelected || (zone.points.length <= 18 && !dimmed)) {
      ctx.fillStyle = '#FFFFFF';
      ctx.font = '800 8.5px Inter, system-ui, sans-serif';
      ctx.textAlign = 'center';
      ctx.textBaseline = 'middle';
      ctx.fillText(pt.initials.slice(0, 2), x, y + 0.5);
    }
    ctx.restore();

    hitboxes.push({ point: pt, x, y, r: 22 });
  }

  renderedPointHitboxes.set(canvasId, hitboxes);
}

async function paintMapCanvas(canvas, zone, opts) {
  if (!canvas || !zone?.bbox) return;
  const rect = canvas.getBoundingClientRect();
  const logicalW = Math.max(280, Math.round(rect.width || 560));
  const logicalH = Math.max(180, Math.round(rect.height || (opts.isNormalZone ? 340 : 210)));
  const dpr = Math.min(2, window.devicePixelRatio || 1);

  canvas.width = Math.round(logicalW * dpr);
  canvas.height = Math.round(logicalH * dpr);
  const ctx = canvas.getContext('2d');
  if (!ctx) return;
  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);

  const dark = isDarkThemeActive();
  const viewport = computeStaticTileViewport(zone.bbox, logicalW, logicalH);
  if (!viewport) return;

  // Immediate vector paint so UI feels instant while cached tiles resolve
  drawVectorBackground(ctx, viewport, dark);
  drawPointsOverlay(ctx, viewport, zone, { ...opts, overImagery: false, dark });
  drawScaleAndCompass(ctx, viewport, dark, false);

  const hudEl = canvas.parentElement?.querySelector('[data-map-tile-status]');
  if (opts.layerMode === 'VECTOR') {
    if (hudEl) hudEl.textContent = 'Vectorial · 0 KB';
    return;
  }

  let loadedCount = 0;
  let cachedCount = 0;
  const tileResults = await Promise.all(
    viewport.tiles.map(async (t) => {
      const res = await loadCachedTileImage(opts.layerMode, t.z, t.x, t.y, !!opts.forceRefresh);
      if (res.img) {
        loadedCount += 1;
        if (res.fromCache) cachedCount += 1;
      }
      return { t, img: res.img };
    })
  );

  // Canvas might have been unmounted during async fetch
  if (!canvas.isConnected) return;

  ctx.setTransform(dpr, 0, 0, dpr, 0, 0);
  if (loadedCount > 0) {
    ctx.fillStyle = dark ? '#0D1712' : '#E6EEE9';
    ctx.fillRect(0, 0, logicalW, logicalH);
    for (const { t, img } of tileResults) {
      if (img) ctx.drawImage(img, t.drawX, t.drawY, 256, 256);
    }
    // Slight contrast veil in dark mode on street maps to reduce glare
    if (dark && opts.layerMode === 'STREET') {
      ctx.fillStyle = 'rgba(9, 15, 12, 0.24)';
      ctx.fillRect(0, 0, logicalW, logicalH);
    }
    drawPointsOverlay(ctx, viewport, zone, { ...opts, overImagery: true, dark });
    drawScaleAndCompass(ctx, viewport, dark, true);
    if (hudEl) {
      const layerLbl = opts.layerMode === 'SATELLITE' ? 'Satelital' : 'Vial';
      hudEl.textContent =
        cachedCount === loadedCount
          ? `${layerLbl} · Caché local (0 KB)`
          : `${layerLbl} · Guardado en caché`;
    }
  } else {
    drawVectorBackground(ctx, viewport, dark);
    drawPointsOverlay(ctx, viewport, zone, { ...opts, overImagery: false, dark });
    drawScaleAndCompass(ctx, viewport, dark, false);
    if (hudEl) hudEl.textContent = 'Offline · Vectorial (0 KB)';
  }
}

function renderObsBadgesHtml(observations) {
  const list = observations?.badges || [];
  if (list.length === 0) {
    return `<span class="gps-obs-pill is-ok">✓ GPS directo normal</span>`;
  }
  return list
    .map((b) => {
      const cls =
        b.type === 'MANUAL'
          ? 'is-manual'
          : b.type === 'OUT_OF_DATE'
            ? 'is-past'
            : b.type === 'ADMIN'
              ? 'is-admin'
              : 'is-group';
      const icon =
        b.type === 'MANUAL'
          ? '⏱️'
          : b.type === 'OUT_OF_DATE'
            ? '📅'
            : b.type === 'ADMIN'
              ? '🛡️'
              : '👥';
      return `<span class="gps-obs-pill ${cls}">${icon} ${esc(b.label)}</span>`;
    })
    .join('');
}

export function renderPlatinumGpsMapView(state, activeProjects, allRecords) {
  const snapshot = buildAttendanceGpsMapSnapshot({
    records: allRecords,
    projects: activeProjects,
    workerProfiles: state.workerProfiles,
    workspaceAdmins: state.workspaceAdmins,
    placeKey: state.attMapPlaceKey || (activeProjects[0]?.id ? `PROJECT:${activeProjects[0].id}` : 'BODEGA'),
    periodMode: state.attMapPeriodMode || 'WEEK',
    anchorDateKey: state.attMapAnchorDate || currentTodayDateKey(),
    normalRadiusKm: state.attMapRadiusKm,
    pointFilter: state.attMapPointFilter || 'ALL',
    selectedUserKey: state.attMapSelectedUserKey || '',
  });

  const layerMode = state.attMapLayerMode || snapshot.activePlace?.defaultLayer || 'SATELLITE';
  const pointFilter = state.attMapPointFilter || 'ALL';
  const showLines = state.attMapShowLines !== false;
  const inspectedPoint = snapshot.allPoints.find((p) => p.id === state.attMapSelectedPointId) || null;

  return `
    <div class="gps-map-shell" id="platinum-gps-map-root">
      <div class="card gps-map-header-card">
        <div class="row-between" style="gap:8px;">
          <div style="min-width:0;flex:1;">
            <div class="section-title" style="display:flex;align-items:center;gap:6px;">
              🗺️ Mapa GPS de Marcaciones
              <span class="badge badge-green">Platinum</span>
            </div>
            <div class="section-subtitle">Mapa estático cacheado · Puntos por usuario y auditoría</div>
          </div>
          <button type="button" class="btn btn-secondary btn-sm" data-gps-action="close-map">← Volver</button>
        </div>

        <div class="chips-scroll" role="tablist" aria-label="Seleccionar proyecto o bodega">
          ${snapshot.places
            .map(
              (pl) => `<button type="button" class="chip ${snapshot.activePlace?.key === pl.key ? 'selected' : ''}" data-gps-action="select-place" data-place-key="${esc(pl.key)}">
                ${pl.type === 'BODEGA' ? '📦 ' : '⚡ '}${esc(pl.label)}
              </button>`
            )
            .join('')}
        </div>

        <div class="segmented-3" role="group" aria-label="Vista temporal del mapa">
          <button type="button" class="segmented-btn ${snapshot.period.mode === 'DAY' ? 'selected' : ''}" data-gps-action="set-period" data-period="DAY">Diaria</button>
          <button type="button" class="segmented-btn ${snapshot.period.mode === 'WEEK' ? 'selected' : ''}" data-gps-action="set-period" data-period="WEEK">Semanal</button>
          <button type="button" class="segmented-btn ${snapshot.period.mode === 'MONTH' ? 'selected' : ''}" data-gps-action="set-period" data-period="MONTH">Mensual</button>
        </div>

        <div class="gps-map-period-nav">
          <button type="button" class="att-month-nav-btn" data-gps-action="shift-period" data-delta="-1" aria-label="Periodo anterior">◀</button>
          <div style="min-width:0;flex:1;">
            <div class="gps-map-period-label">${esc(snapshot.period.label)}</div>
            <div class="gps-map-period-sub">
              ${snapshot.stats.totalGpsPoints} puntos GPS · ${snapshot.stats.outlierPointsCount} fuera de zona · ${snapshot.stats.noGpsCount} sin GPS
            </div>
          </div>
          <button type="button" class="att-month-nav-btn" data-gps-action="shift-period" data-delta="1" aria-label="Periodo siguiente">▶</button>
        </div>

        <div class="gps-map-controls-grid">
          <div class="chips-row">
            <button type="button" class="chip ${layerMode === 'SATELLITE' ? 'selected' : ''}" data-gps-action="set-layer" data-layer="SATELLITE">🛰️ Satelital</button>
            <button type="button" class="chip ${layerMode === 'STREET' ? 'selected' : ''}" data-gps-action="set-layer" data-layer="STREET">🗺️ Vial</button>
            <button type="button" class="chip ${layerMode === 'VECTOR' ? 'selected' : ''}" data-gps-action="set-layer" data-layer="VECTOR">📐 Vectorial (0 KB)</button>
          </div>
          <div class="chips-row">
            <button type="button" class="chip ${pointFilter === 'ALL' ? 'selected' : ''}" data-gps-action="set-point-filter" data-filter="ALL">Todos</button>
            <button type="button" class="chip ${pointFilter === 'ENTRY' ? 'selected' : ''}" data-gps-action="set-point-filter" data-filter="ENTRY">● Ingresos</button>
            <button type="button" class="chip ${pointFilter === 'EXIT' ? 'selected' : ''}" data-gps-action="set-point-filter" data-filter="EXIT">◆ Salidas</button>
            <button type="button" class="chip ${showLines ? 'selected' : ''}" data-gps-action="toggle-lines">⇢ Rutas</button>
          </div>
        </div>

        <div class="row-between" style="gap:8px;flex-wrap:wrap;">
          <label style="font-size:12px;font-weight:700;color:var(--text-muted);display:flex;align-items:center;gap:6px;">
            Radio Zona Normal:
            <select class="select" style="width:auto;min-height:36px;padding:4px 10px;font-size:12.5px;" id="gps-map-radius-select">
              ${GPS_MAP_RADIUS_OPTIONS_KM.map(
                (r) => `<option value="${r}" ${Math.abs(snapshot.normalRadiusKm - r) < 0.05 ? 'selected' : ''}>${r < 1 ? `${r * 1000} m` : `${r} km`}</option>`
              ).join('')}
            </select>
          </label>
          <button type="button" class="btn btn-tonal btn-sm" data-gps-action="go-today">Ir a hoy</button>
        </div>
      </div>

      ${
        snapshot.normalZone
          ? `<div class="card" style="display:flex;flex-direction:column;gap:10px;">
              <div class="row-between" style="gap:8px;flex-wrap:wrap;">
                <div>
                  <div class="section-title">Zona Normal · ${esc(snapshot.activePlace?.label || '')}</div>
                  <div class="section-subtitle">
                    ${snapshot.normalZone.points.length} ${snapshot.normalZone.points.length === 1 ? 'marcación' : 'marcaciones'} dentro de ${snapshot.normalRadiusKm < 1 ? `${snapshot.normalRadiusKm * 1000} m` : `${snapshot.normalRadiusKm} km`} · ● Ingreso · ◆ Salida
                  </div>
                </div>
                <a class="btn btn-secondary btn-sm" href="${esc(snapshot.normalZone.googleMapsUrl)}" target="_blank" rel="noopener">Abrir Maps ↗</a>
              </div>

              <div class="gps-map-canvas-frame">
                <canvas class="gps-map-canvas" id="gps-main-map-canvas" data-gps-canvas-id="normal_zone" aria-label="Mapa principal de marcaciones"></canvas>
                <div class="gps-map-hud-top">
                  <span class="gps-map-hud-pill" data-map-tile-status>Cargando fondo estático…</span>
                  ${
                    layerMode !== 'VECTOR'
                      ? `<button type="button" class="gps-map-hud-pill" data-gps-action="refresh-tiles" title="Volver a descargar teselas de esta zona">↻ Actualizar</button>`
                      : ''
                  }
                </div>
              </div>

              <div class="gps-obs-row" style="font-size:11px;color:var(--text-muted);">
                <span>Halo rojo: Fuera de fecha</span>
                <span>· Halo ámbar: Manual</span>
                <span>· Halo celeste: Admin</span>
              </div>

              ${
                snapshot.users.length > 0
                  ? `<div class="gps-map-legend" role="group" aria-label="Leyenda de usuarios">
                      <button type="button" class="gps-user-chip ${!snapshot.selectedUserKey ? 'is-selected' : ''}" data-gps-action="select-user" data-user-key="">
                        Todos (${snapshot.users.length})
                      </button>
                      ${snapshot.users
                        .map(
                          (u) => `<button type="button" class="gps-user-chip ${snapshot.selectedUserKey === u.userKey ? 'is-selected' : ''}" data-gps-action="select-user" data-user-key="${esc(u.userKey)}">
                            <span class="gps-user-dot" style="background:${esc(u.color)};"></span>
                            <span>${esc(u.displayName)}</span>
                            <span class="muted">(${u.pointCount})</span>
                          </button>`
                        )
                        .join('')}
                    </div>`
                  : ''
              }
            </div>`
          : `<div class="card" style="text-align:center;padding:24px 16px;">
              <div style="font-size:28px;margin-bottom:6px;">📍</div>
              <div class="section-title">Sin coordenadas GPS en este periodo</div>
              <div class="muted" style="margin-top:4px;">Prueba cambiar a vista Semanal o Mensual, o revisa la bandeja de registros sin GPS abajo.</div>
            </div>`
      }

      ${
        inspectedPoint
          ? `<div class="gps-point-detail-card" id="gps-inspected-point-card">
              <div class="row-between" style="gap:8px;align-items:flex-start;">
                <div style="display:flex;align-items:center;gap:8px;min-width:0;flex:1;">
                  <span class="gps-user-dot" style="width:14px;height:14px;background:${esc(inspectedPoint.userColor)};"></span>
                  <div style="min-width:0;">
                    <div style="font-weight:800;font-size:14px;">${esc(inspectedPoint.displayName)}</div>
                    <div class="muted" style="font-size:12px;">
                      ${esc(inspectedPoint.displayDate)} · ${inspectedPoint.isExit ? 'Salida ◆' : 'Ingreso ●'} ${esc(inspectedPoint.timeHhMm || '--:--')}
                      ${inspectedPoint.modality === 'STANDBY' ? ' · Standby' : ''}
                    </div>
                  </div>
                </div>
                <button type="button" class="icon-btn" style="min-width:36px;height:36px;" data-gps-action="clear-point" aria-label="Cerrar detalle">✕</button>
              </div>
              <div class="muted" style="font-size:12px;">
                Coordenadas: <strong>${inspectedPoint.lat.toFixed(5)}, ${inspectedPoint.lon.toFixed(5)}</strong> ·
                Distancia al centro normal: <strong>${esc(formatDistanceKmShort(inspectedPoint.distanceFromNormalKm))}</strong>
                ${inspectedPoint.isOutlier ? ' <span class="badge badge-amber">Fuera de zona</span>' : ''}
              </div>
              <div class="gps-obs-row">${renderObsBadgesHtml(inspectedPoint.observations)}</div>
              ${inspectedPoint.note ? `<div class="muted" style="font-size:12px;">Nota: ${esc(inspectedPoint.note)}</div>` : ''}
              <div class="row-between" style="gap:8px;margin-top:2px;">
                <a class="btn btn-tonal btn-sm" href="${esc(inspectedPoint.googleMapsUrl)}" target="_blank" rel="noopener">Abrir coordenada en Google Maps ↗</a>
              </div>
            </div>`
          : ''
      }

      ${
        snapshot.outlierZones.length > 0
          ? `<div class="list-stack">
              <div class="section-header" style="margin-bottom:2px;">
                <div>
                  <div class="section-title">⚠️ Mapas adicionales · Marcaciones fuera de zona (${snapshot.outlierZones.length})</div>
                  <div class="section-subtitle">Agrupadas por distancia para no perder el zoom de la zona normal</div>
                </div>
              </div>
              ${snapshot.outlierZones
                .map(
                  (oz) => `<div class="gps-outlier-card">
                    <div class="row-between" style="gap:8px;flex-wrap:wrap;">
                      <div>
                        <div style="font-weight:800;font-size:14px;">${esc(oz.title)} · a ${esc(formatDistanceKmShort(oz.distanceFromNormalKm))}</div>
                        <div class="muted" style="font-size:12px;">${oz.points.length} ${oz.points.length === 1 ? 'punto' : 'puntos'} · Centro ${oz.centerLat.toFixed(4)}, ${oz.centerLon.toFixed(4)}</div>
                      </div>
                      <a class="btn btn-secondary btn-sm" href="${esc(oz.googleMapsUrl)}" target="_blank" rel="noopener">Maps ↗</a>
                    </div>
                    <div class="gps-map-canvas-frame is-outlier">
                      <canvas class="gps-map-canvas" data-gps-canvas-id="${esc(oz.id)}" aria-label="${esc(oz.title)}"></canvas>
                      <div class="gps-map-hud-top">
                        <span class="gps-map-hud-pill" data-map-tile-status>Cargando…</span>
                      </div>
                    </div>
                    <div class="list-stack" style="gap:6px;">
                      ${oz.points
                        .map(
                          (pt) => `<button type="button" class="gps-nogps-row" style="text-align:left;width:100%;" data-gps-action="inspect-point" data-point-id="${esc(pt.id)}">
                            <div class="row-between" style="width:100%;gap:6px;">
                              <span style="display:inline-flex;align-items:center;gap:6px;font-weight:700;font-size:12.5px;">
                                <span class="gps-user-dot" style="background:${esc(pt.userColor)};"></span>
                                ${esc(pt.displayName)}
                              </span>
                              <span class="muted" style="font-size:11.5px;">${esc(pt.displayDate)} · ${pt.isExit ? 'Sal' : 'Ing'} ${esc(pt.timeHhMm || '--:--')} · ${esc(formatDistanceKmShort(pt.distanceFromNormalKm))}</span>
                            </div>
                            <div class="gps-obs-row">${renderObsBadgesHtml(pt.observations)}</div>
                          </button>`
                        )
                        .join('')}
                    </div>
                  </div>`
                )
                .join('')}
            </div>`
          : ''
      }

      ${
        snapshot.noGpsRecords.length > 0
          ? `<div class="card">
              <button type="button" class="row-between" style="width:100%;text-align:left;" data-gps-action="toggle-nogps">
                <div>
                  <div class="section-title">📋 Registros sin coordenadas GPS (${snapshot.noGpsRecords.length})</div>
                  <div class="section-subtitle">Ediciones pasadas, cargas administrativas o sin señal GPS</div>
                </div>
                <span style="font-weight:800;">${state.attMapNoGpsExpanded ? '▲' : '▼'}</span>
              </button>
              ${
                state.attMapNoGpsExpanded
                  ? `<div class="list-stack" style="margin-top:10px;gap:7px;">
                      ${snapshot.noGpsRecords
                        .map(
                          (nr) => `<div class="gps-nogps-row">
                            <div class="row-between" style="gap:6px;">
                              <span style="display:inline-flex;align-items:center;gap:6px;font-weight:700;font-size:13px;">
                                <span class="gps-user-dot" style="background:${esc(nr.userColor)};"></span>
                                ${esc(nr.displayName)}
                              </span>
                              <span class="muted" style="font-size:12px;">${esc(nr.displayDate)} · ${esc(nr.entryTime || '--:--')} – ${esc(nr.exitTime || '--:--')}</span>
                            </div>
                            <div class="gps-obs-row">${renderObsBadgesHtml(nr.observations)}</div>
                            ${nr.note ? `<div class="muted" style="font-size:11.5px;">Nota: ${esc(nr.note)}</div>` : ''}
                          </div>`
                        )
                        .join('')}
                    </div>`
                  : ''
              }
            </div>`
          : ''
      }
    </div>
  `;
}

export function bindPlatinumGpsMapEvents(root, getState, setState, activeProjects, allRecords) {
  const mapRoot = root.querySelector('#platinum-gps-map-root');
  if (!mapRoot) return;

  const state = getState();
  const snapshot = buildAttendanceGpsMapSnapshot({
    records: allRecords,
    projects: activeProjects,
    workerProfiles: state.workerProfiles,
    workspaceAdmins: state.workspaceAdmins,
    placeKey: state.attMapPlaceKey || (activeProjects[0]?.id ? `PROJECT:${activeProjects[0].id}` : 'BODEGA'),
    periodMode: state.attMapPeriodMode || 'WEEK',
    anchorDateKey: state.attMapAnchorDate || currentTodayDateKey(),
    normalRadiusKm: state.attMapRadiusKm,
    pointFilter: state.attMapPointFilter || 'ALL',
    selectedUserKey: state.attMapSelectedUserKey || '',
  });

  const layerMode = state.attMapLayerMode || snapshot.activePlace?.defaultLayer || 'SATELLITE';
  const showLines = state.attMapShowLines !== false;

  const paintAllCanvases = (forceRefresh = false) => {
    renderedPointHitboxes.clear();
    if (snapshot.normalZone) {
      const mainCanvas = mapRoot.querySelector('canvas[data-gps-canvas-id="normal_zone"]');
      if (mainCanvas) {
        paintMapCanvas(mainCanvas, snapshot.normalZone, {
          canvasId: 'normal_zone',
          isNormalZone: true,
          normalRadiusKm: snapshot.normalRadiusKm,
          layerMode,
          selectedUserKey: snapshot.selectedUserKey,
          selectedPointId: state.attMapSelectedPointId || '',
          showLines,
          forceRefresh,
        });
      }
    }
    for (const oz of snapshot.outlierZones) {
      const ozCanvas = mapRoot.querySelector(`canvas[data-gps-canvas-id="${oz.id}"]`);
      if (ozCanvas) {
        paintMapCanvas(ozCanvas, oz, {
          canvasId: oz.id,
          isNormalZone: false,
          normalRadiusKm: 0,
          layerMode,
          selectedUserKey: snapshot.selectedUserKey,
          selectedPointId: state.attMapSelectedPointId || '',
          showLines: false,
          forceRefresh,
        });
      }
    }
  };

  paintAllCanvases(false);

  // Canvas tap hit-testing for inspecting any point
  mapRoot.querySelectorAll('canvas[data-gps-canvas-id]').forEach((canvas) => {
    canvas.addEventListener('click', (ev) => {
      const cid = canvas.dataset.gpsCanvasId;
      const hits = renderedPointHitboxes.get(cid) || [];
      if (!hits.length) return;
      const rect = canvas.getBoundingClientRect();
      const cx = ev.clientX - rect.left;
      const cy = ev.clientY - rect.top;
      let nearest = null;
      let bestDist = Infinity;
      for (const h of hits) {
        const d = Math.hypot(h.x - cx, h.y - cy);
        if (d <= h.r && d < bestDist) {
          bestDist = d;
          nearest = h.point;
        }
      }
      if (nearest) {
        setState({ attMapSelectedPointId: nearest.id });
      }
    });
  });

  mapRoot.querySelector('#gps-map-radius-select')?.addEventListener('change', (ev) => {
    const val = Number(ev.target.value);
    if (Number.isFinite(val) && val > 0) {
      setState({ attMapRadiusKm: val, attMapSelectedPointId: '' });
    }
  });

  mapRoot.addEventListener('click', (ev) => {
    const btn = ev.target.closest('[data-gps-action]');
    if (!btn) return;
    const action = btn.dataset.gpsAction;
    const cur = getState();

    if (action === 'close-map') {
      setState({ attMapOpen: false });
    } else if (action === 'select-place') {
      const nextKey = btn.dataset.placeKey || '';
      const matched = snapshot.places.find((p) => p.key === nextKey);
      setState({
        attMapPlaceKey: nextKey,
        attMapRadiusKm: matched?.defaultRadiusKm || null,
        attMapLayerMode: matched?.defaultLayer || cur.attMapLayerMode || 'SATELLITE',
        attMapSelectedUserKey: '',
        attMapSelectedPointId: '',
      });
    } else if (action === 'set-period') {
      setState({
        attMapPeriodMode: btn.dataset.period || 'WEEK',
        attMapSelectedPointId: '',
      });
    } else if (action === 'shift-period') {
      const delta = Number(btn.dataset.delta || 0);
      const nextAnchor = shiftMapAnchorDate(
        cur.attMapAnchorDate || currentTodayDateKey(),
        cur.attMapPeriodMode || 'WEEK',
        delta
      );
      setState({ attMapAnchorDate: nextAnchor, attMapSelectedPointId: '' });
    } else if (action === 'go-today') {
      setState({ attMapAnchorDate: currentTodayDateKey(), attMapSelectedPointId: '' });
    } else if (action === 'set-layer') {
      setState({ attMapLayerMode: btn.dataset.layer || 'SATELLITE' });
    } else if (action === 'set-point-filter') {
      setState({ attMapPointFilter: btn.dataset.filter || 'ALL', attMapSelectedPointId: '' });
    } else if (action === 'toggle-lines') {
      setState({ attMapShowLines: cur.attMapShowLines === false });
    } else if (action === 'select-user') {
      const uk = btn.dataset.userKey || '';
      setState({
        attMapSelectedUserKey: cur.attMapSelectedUserKey === uk ? '' : uk,
        attMapSelectedPointId: '',
      });
    } else if (action === 'inspect-point') {
      setState({ attMapSelectedPointId: btn.dataset.pointId || '' });
    } else if (action === 'clear-point') {
      setState({ attMapSelectedPointId: '' });
    } else if (action === 'toggle-nogps') {
      setState({ attMapNoGpsExpanded: !cur.attMapNoGpsExpanded });
    } else if (action === 'refresh-tiles') {
      showToast('Actualizando mapa estático en caché…');
      paintAllCanvases(true);
    }
  });
}
