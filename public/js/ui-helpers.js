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

export function openModal(title, bodyHtml, onMount) {
  const root = document.getElementById('modal-root');
  if (!root) return;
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
  const close = () => { root.innerHTML = ''; };
  root.querySelector('#modal-close-btn')?.addEventListener('click', close);
  root.querySelector('#modal-backdrop')?.addEventListener('click', (e) => {
    if (e.target?.id === 'modal-backdrop') close();
  });
  if (onMount) onMount(root.querySelector('#modal-body'), close);
}

export function closeModal() {
  const root = document.getElementById('modal-root');
  if (root) root.innerHTML = '';
}

export function renderAvatar(photoUrl, displayName, large = false) {
  const cls = large ? 'avatar avatar-lg' : 'avatar';
  const initial = (String(displayName || 'U').trim()[0] || 'U').toUpperCase();
  if (photoUrl) {
    return `<img class="${cls}" src="${esc(photoUrl)}" alt="${esc(displayName)}" referrerpolicy="no-referrer" />`;
  }
  return `<div class="${cls}" aria-label="${esc(displayName)}">${esc(initial)}</div>`;
}

export async function captureGpsCoordinates(timeoutMs = 5000) {
  if (typeof navigator === 'undefined' || !navigator.geolocation) return null;
  return new Promise((resolve) => {
    navigator.geolocation.getCurrentPosition(
      (pos) => resolve({ latitude: pos.coords.latitude, longitude: pos.coords.longitude }),
      () => resolve(null),
      { enableHighAccuracy: true, timeout: timeoutMs, maximumAge: 60000 }
    );
  });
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
