export function esc(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export function showToast(message) {
  if (!message) return;
  const root = document.getElementById('toast-root');
  if (!root) return;
  const el = document.createElement('div');
  el.className = 'toast';
  el.textContent = message;
  root.appendChild(el);
  setTimeout(() => {
    el.style.opacity = '0';
    el.style.transition = 'opacity 0.25s';
    setTimeout(() => el.remove(), 260);
  }, 3400);
}

let activeModalCleanup = null;

export function openModal(title, bodyHtml, onMount) {
  if (typeof document === 'undefined') return;
  const root = document.getElementById('modal-root');
  if (!root) return;
  if (activeModalCleanup) {
    try { activeModalCleanup(); } catch {}
    activeModalCleanup = null;
  }
  root.innerHTML = `
    <div class="modal-backdrop" id="modal-backdrop">
      <div class="modal-sheet" role="dialog" aria-modal="true" aria-label="${esc(title)}">
        <div class="modal-header">
          <div class="modal-title">${esc(title)}</div>
          <button class="icon-btn" type="button" id="modal-close-btn" aria-label="Cerrar">✕</button>
        </div>
        <div id="modal-body">${bodyHtml}</div>
      </div>
    </div>
  `;
  let onCloseCb = null;
  const registerOnClose = (fn) => {
    onCloseCb = typeof fn === 'function' ? fn : null;
    activeModalCleanup = onCloseCb;
  };
  const close = () => {
    const fn = onCloseCb;
    onCloseCb = null;
    if (activeModalCleanup === fn) activeModalCleanup = null;
    closeOverlayAlert();
    try { fn?.(); } catch {}
    root.innerHTML = '';
  };
  root.querySelector('#modal-close-btn')?.addEventListener('click', close);
  root.querySelector('#modal-backdrop')?.addEventListener('click', (e) => {
    if (e.target?.id === 'modal-backdrop') close();
  });
  if (onMount) onMount(root.querySelector('#modal-body'), close, registerOnClose);
}

export function closeModal() {
  closeOverlayAlert();
  if (activeModalCleanup) {
    try { activeModalCleanup(); } catch {}
    activeModalCleanup = null;
  }
  if (typeof document === 'undefined') return;
  const root = document.getElementById('modal-root');
  if (root) root.innerHTML = '';
}

export function closeOverlayAlert() {
  if (typeof document === 'undefined') return;
  const root = document.getElementById('alert-modal-root');
  if (root) root.innerHTML = '';
}

export function openOverlayAlert({
  title = 'Aviso',
  message = '',
  confirmLabel = 'Aceptar',
  secondaryConfirmLabel = '',
  cancelLabel = 'Cerrar',
  onConfirm = null,
  onSecondaryConfirm = null,
} = {}) {
  if (typeof document === 'undefined') return;
  let root = document.getElementById('alert-modal-root');
  if (!root) {
    root = document.createElement('div');
    root.id = 'alert-modal-root';
    document.body.appendChild(root);
  }
  root.innerHTML = `
    <div class="modal-backdrop" id="alert-modal-backdrop" style="z-index:70;">
      <div class="modal-sheet" role="alertdialog" aria-modal="true" aria-label="${esc(title)}">
        <div class="modal-header">
          <div class="modal-title">${esc(title)}</div>
          <button class="icon-btn" type="button" id="alert-modal-close-btn" aria-label="Cerrar">✕</button>
        </div>
        <div class="list-stack" style="padding:16px 16px calc(24px + var(--safe-bottom));overflow-y:auto;">
          <p id="alert-modal-message" style="margin:0;font-size:14px;line-height:1.45;">${esc(message)}</p>
          <div class="modal-actions-2">
            <button type="button" class="btn btn-secondary" id="alert-modal-cancel-btn">${esc(cancelLabel)}</button>
            <button type="button" class="btn btn-primary" id="alert-modal-confirm-btn">${esc(confirmLabel)}</button>
          </div>
          ${
            secondaryConfirmLabel
              ? `<button type="button" class="btn btn-secondary btn-block" id="alert-modal-secondary-btn">${esc(secondaryConfirmLabel)}</button>`
              : ''
          }
        </div>
      </div>
    </div>
  `;
  const closeAlert = () => {
    root.innerHTML = '';
  };
  const msgEl = root.querySelector('#alert-modal-message');
  const confirmBtn = root.querySelector('#alert-modal-confirm-btn');
  const secondaryBtn = root.querySelector('#alert-modal-secondary-btn');
  const cancelBtn = root.querySelector('#alert-modal-cancel-btn');
  const setBusy = (busy, nextLabel, nextMessage) => {
    if (confirmBtn) {
      confirmBtn.disabled = !!busy;
      if (nextLabel) confirmBtn.textContent = nextLabel;
    }
    if (secondaryBtn) secondaryBtn.disabled = !!busy;
    if (cancelBtn) cancelBtn.disabled = !!busy;
    if (nextMessage && msgEl) msgEl.textContent = nextMessage;
  };
  root.querySelector('#alert-modal-close-btn')?.addEventListener('click', closeAlert);
  cancelBtn?.addEventListener('click', closeAlert);
  root.querySelector('#alert-modal-backdrop')?.addEventListener('click', (e) => {
    if (e.target?.id === 'alert-modal-backdrop' && !confirmBtn?.disabled) closeAlert();
  });
  confirmBtn?.addEventListener('click', () => {
    if (onConfirm) {
      onConfirm({ closeAlert, setBusy });
    } else {
      closeAlert();
    }
  });
  secondaryBtn?.addEventListener('click', () => {
    if (onSecondaryConfirm) {
      onSecondaryConfirm({ closeAlert, setBusy });
    } else {
      closeAlert();
    }
  });
}

export function renderAvatar(photoUrl, displayName, large = false) {
  const cls = large ? 'avatar avatar-lg' : 'avatar';
  const initial = (String(displayName || 'U').trim()[0] || 'U').toUpperCase();
  if (photoUrl) {
    return `<img class="${cls}" src="${esc(photoUrl)}" alt="${esc(displayName)}" referrerpolicy="no-referrer" />`;
  }
  return `<div class="${cls}" aria-label="${esc(displayName)}">${esc(initial)}</div>`;
}

const GPS_CACHE_MAX_AGE_MS = 300_000;
let lastKnownGps = null;

export function isValidGpsCoords(lat, lon) {
  return (
    typeof lat === 'number' &&
    typeof lon === 'number' &&
    Number.isFinite(lat) &&
    Number.isFinite(lon) &&
    lat >= -90 &&
    lat <= 90 &&
    lon >= -180 &&
    lon <= 180
  );
}

export function getCachedGpsCoordinates(maxAgeMs = GPS_CACHE_MAX_AGE_MS) {
  if (!lastKnownGps) return null;
  if (Date.now() - lastKnownGps.timestamp > maxAgeMs) return null;
  return { ...lastKnownGps };
}

export function clearCachedGpsCoordinates() {
  lastKnownGps = null;
}

function recordValidPosition(pos) {
  const lat = Number(pos?.coords?.latitude);
  const lon = Number(pos?.coords?.longitude);
  if (!isValidGpsCoords(lat, lon)) return null;
  const accRaw = Number(pos?.coords?.accuracy);
  const entry = {
    latitude: lat,
    longitude: lon,
    accuracy: Number.isFinite(accRaw) ? accRaw : null,
    timestamp: Date.now(),
  };
  lastKnownGps = entry;
  return { ...entry };
}

function describeGpsError(err) {
  if (typeof window !== 'undefined' && window.isSecureContext === false) {
    return 'Por favor abre la aplicación con HTTPS o instalada en inicio y activa la ubicación para marcar asistencia.';
  }
  const code = Number(err?.code || 0);
  if (code === 1) {
    return 'Por favor activa la ubicación para marcar asistencia. En iPhone revisa Ajustes > Privacidad y seguridad > Localización > Safari (o Avance WTG) y selecciona "Al usar la app".';
  }
  if (code === 2 || code === 3) {
    return 'Por favor activa la ubicación en tu dispositivo para marcar asistencia e inténtalo nuevamente.';
  }
  return 'Por favor activa la ubicación para marcar asistencia.';
}

export async function requestLiveGpsFix({
  forceFresh = false,
  onStatus = null,
  cancelRef = null,
  geo = typeof navigator !== 'undefined' ? navigator.geolocation : null,
} = {}) {
  if (typeof window !== 'undefined' && window.isSecureContext === false) {
    const res = {
      ok: false,
      denied: false,
      coords: null,
      error: 'La ubicación requiere HTTPS o la app instalada.',
    };
    onStatus?.({ status: 'error', ...res });
    return res;
  }
  if (!geo || typeof geo.getCurrentPosition !== 'function') {
    const res = {
      ok: false,
      denied: false,
      coords: null,
      error: 'Tu navegador no soporta geolocalización.',
    };
    onStatus?.({ status: 'error', ...res });
    return res;
  }
  if (!forceFresh) {
    const cached = getCachedGpsCoordinates();
    if (cached) {
      const res = { ok: true, denied: false, coords: cached, error: '' };
      onStatus?.({ status: 'ready', ...res });
      return res;
    }
  }

  let cancelled = false;
  let activeWatchId = null;
  let watchTimer = null;
  const cancel = () => {
    cancelled = true;
    if (watchTimer != null) {
      clearTimeout(watchTimer);
      watchTimer = null;
    }
    if (activeWatchId != null && typeof geo.clearWatch === 'function') {
      try { geo.clearWatch(activeWatchId); } catch {}
      activeWatchId = null;
    }
  };
  if (cancelRef && typeof cancelRef === 'object') {
    cancelRef.cancel = cancel;
  }

  onStatus?.({ status: 'locating', ok: false, denied: false, coords: null, error: '' });

  const tryGetCurrent = (options) =>
    new Promise((resolve) => {
      try {
        geo.getCurrentPosition(
          (pos) => resolve({ pos, err: null }),
          (err) => resolve({ pos: null, err }),
          options
        );
      } catch (err) {
        resolve({ pos: null, err });
      }
    });

  // 1) Synchronous call preserves Safari/iOS user-gesture requirement
  const primary = await tryGetCurrent({
    enableHighAccuracy: true,
    timeout: 3000,
    maximumAge: forceFresh ? 0 : GPS_CACHE_MAX_AGE_MS,
  });
  if (cancelled) return { ok: false, denied: false, coords: null, error: '' };
  const primaryCoords = recordValidPosition(primary.pos);
  if (primaryCoords) {
    const res = { ok: true, denied: false, coords: primaryCoords, error: '' };
    onStatus?.({ status: 'ready', ...res });
    return res;
  }

  if (Number(primary.err?.code) === 1) {
    const res = {
      ok: false,
      denied: true,
      coords: null,
      error: describeGpsError(primary.err),
    };
    onStatus?.({ status: 'denied', ...res });
    return res;
  }

  // 2) Offline GPS cold-start fallback: brief coarse check + watchPosition for satellite lock
  const coarsePromise = tryGetCurrent({
    enableHighAccuracy: false,
    timeout: 2500,
    maximumAge: 300000,
  });

  const watchPromise =
    typeof geo.watchPosition === 'function'
      ? new Promise((resolve) => {
          let settled = false;
          const finish = (val) => {
            if (settled) return;
            settled = true;
            if (watchTimer != null) {
              clearTimeout(watchTimer);
              watchTimer = null;
            }
            if (activeWatchId != null && typeof geo.clearWatch === 'function') {
              try { geo.clearWatch(activeWatchId); } catch {}
              activeWatchId = null;
            }
            resolve(val);
          };
          watchTimer = setTimeout(() => finish({ pos: null, err: { code: 3 } }), 2800);
          try {
            activeWatchId = geo.watchPosition(
              (pos) => {
                if (isValidGpsCoords(Number(pos?.coords?.latitude), Number(pos?.coords?.longitude))) {
                  finish({ pos, err: null });
                }
              },
              (err) => {
                if (Number(err?.code) === 1) finish({ pos: null, err });
              },
              { enableHighAccuracy: true, maximumAge: 0 }
            );
          } catch (err) {
            finish({ pos: null, err });
          }
        })
      : Promise.resolve({ pos: null, err: null });

  const coarse = await coarsePromise;
  if (cancelled) return { ok: false, denied: false, coords: null, error: '' };
  const coarseCoords = recordValidPosition(coarse.pos);
  if (coarseCoords) {
    cancel();
    const res = { ok: true, denied: false, coords: coarseCoords, error: '' };
    onStatus?.({ status: 'ready', ...res });
    return res;
  }
  if (Number(coarse.err?.code) === 1) {
    cancel();
    const res = {
      ok: false,
      denied: true,
      coords: null,
      error: describeGpsError(coarse.err),
    };
    onStatus?.({ status: 'denied', ...res });
    return res;
  }

  const watched = await watchPromise;
  if (cancelled) return { ok: false, denied: false, coords: null, error: '' };
  const watchedCoords = recordValidPosition(watched.pos);
  if (watchedCoords) {
    const res = { ok: true, denied: false, coords: watchedCoords, error: '' };
    onStatus?.({ status: 'ready', ...res });
    return res;
  }

  const finalErr = watched.err || coarse.err || primary.err;
  const denied = Number(finalErr?.code) === 1;
  const res = {
    ok: false,
    denied,
    coords: null,
    error: describeGpsError(finalErr),
  };
  onStatus?.({ status: denied ? 'denied' : 'error', ...res });
  return res;
}

export async function captureGpsCoordinates(timeoutMs = 10000) {
  const res = await requestLiveGpsFix();
  return res.ok && res.coords ? { latitude: res.coords.latitude, longitude: res.coords.longitude } : null;
}

export function openWhatsAppShare(text) {
  const encoded = encodeURIComponent(text);
  const url = `https://wa.me/?text=${encoded}`;
  window.open(url, '_blank', 'noopener,noreferrer');
}

export async function compressImageToDataUrl(file, maxSizePx = 320, maxChars = 70000) {
  return new Promise((resolve, reject) => {
    const reader = new FileReader();
    reader.onerror = () => reject(new Error('No se pudo leer la imagen.'));
    reader.onload = () => {
      const img = new Image();
      img.onerror = () => reject(new Error('Archivo de imagen inválido.'));
      img.onload = () => {
        const scale = Math.min(1, maxSizePx / Math.max(img.width, img.height));
        const w = Math.max(1, Math.round(img.width * scale));
        const h = Math.max(1, Math.round(img.height * scale));
        const canvas = document.createElement('canvas');
        canvas.width = w;
        canvas.height = h;
        const ctx = canvas.getContext('2d');
        ctx.drawImage(img, 0, 0, w, h);
        for (const q of [0.82, 0.65, 0.5, 0.35]) {
          const dataUrl = canvas.toDataURL('image/jpeg', q);
          if (dataUrl.length <= maxChars) return resolve(dataUrl);
        }
        resolve(canvas.toDataURL('image/jpeg', 0.25).slice(0, maxChars));
      };
      img.src = reader.result;
    };
    reader.readAsDataURL(file);
  });
}
