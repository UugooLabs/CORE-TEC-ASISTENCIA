const OUTBOX_DB_NAME = 'avance_wtg_outbox_v1';
const OUTBOX_STORE_NAME = 'outbox_rendiciones';
export const CLIENT_STORAGE_THRESHOLD_BYTES = 2_300_000;
export const OFFLINE_SAVED_NOTICE =
  'Guardado en tu equipo. Se enviará automáticamente con copia a tu correo apenas recuperes señal';

let activeQueuePromise = null;
let simulatedOfflineMode = false;
const dispatchResultListeners = new Set();

export function setSimulatedOfflineMode(enabled) {
  simulatedOfflineMode = Boolean(enabled);
}

export function isSimulatedOfflineMode() {
  return simulatedOfflineMode;
}

export function subscribeDispatchResults(fn) {
  if (typeof fn !== 'function') return () => {};
  dispatchResultListeners.add(fn);
  return () => dispatchResultListeners.delete(fn);
}

function emitDispatchResult(evt) {
  for (const fn of dispatchResultListeners) {
    try {
      fn(evt);
    } catch {}
  }
}

function escHtml(raw) {
  return String(raw ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

export function generateUniqueDispatchId(docType = 'RENDICION', now = new Date()) {
  const prefix = String(docType || '').toUpperCase() === 'ANTICIPO' ? 'ANT' : 'REND';
  const y = now.getFullYear();
  const m = String(now.getMonth() + 1).padStart(2, '0');
  const d = String(now.getDate()).padStart(2, '0');
  const alphabet = 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  let suffix = '';
  for (let i = 0; i < 4; i += 1) {
    suffix += alphabet[Math.floor(Math.random() * alphabet.length)];
  }
  return `${prefix}-${y}${m}${d}-${suffix}`;
}

export function formatDispatchDateTimeExact(ms) {
  const num = Number(ms) || 0;
  if (num <= 0) return '';
  const dt = new Date(num);
  if (Number.isNaN(dt.getTime())) return '';
  const dd = String(dt.getDate()).padStart(2, '0');
  const mm = String(dt.getMonth() + 1).padStart(2, '0');
  const yyyy = dt.getFullYear();
  const hh = String(dt.getHours()).padStart(2, '0');
  const min = String(dt.getMinutes()).padStart(2, '0');
  return `${dd}/${mm}/${yyyy} ${hh}:${min}`;
}

export function shouldUseStorageFallback(totalRawBytes = 0) {
  return (Number(totalRawBytes) || 0) > CLIENT_STORAGE_THRESHOLD_BYTES;
}

export function openOutboxDb() {
  return new Promise((resolve) => {
    if (typeof indexedDB === 'undefined') return resolve(null);
    try {
      const req = indexedDB.open(OUTBOX_DB_NAME, 1);
      req.onupgradeneeded = () => {
        const db = req.result;
        if (!db.objectStoreNames.contains(OUTBOX_STORE_NAME)) {
          db.createObjectStore(OUTBOX_STORE_NAME, { keyPath: 'idRendicion' });
        }
      };
      req.onsuccess = () => resolve(req.result);
      req.onerror = () => resolve(null);
    } catch {
      resolve(null);
    }
  });
}

export async function idbPutOutboxItem(item) {
  if (!item?.idRendicion) return;
  const db = await openOutboxDb();
  if (!db) return;
  await new Promise((resolve) => {
    try {
      const tx = db.transaction(OUTBOX_STORE_NAME, 'readwrite');
      tx.objectStore(OUTBOX_STORE_NAME).put(item);
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    } catch {
      resolve();
    }
  });
}

export async function idbGetAllOutboxItems() {
  const db = await openOutboxDb();
  if (!db) return [];
  return new Promise((resolve) => {
    try {
      const tx = db.transaction(OUTBOX_STORE_NAME, 'readonly');
      const req = tx.objectStore(OUTBOX_STORE_NAME).getAll();
      req.onsuccess = () => {
        const list = Array.isArray(req.result) ? req.result : [];
        list.sort((a, b) => (a.createdAtMillis || 0) - (b.createdAtMillis || 0));
        resolve(list);
      };
      req.onerror = () => resolve([]);
    } catch {
      resolve([]);
    }
  });
}

export async function idbDeleteOutboxItem(idRendicion) {
  const cleanId = String(idRendicion || '').trim();
  if (!cleanId) return;
  const db = await openOutboxDb();
  if (!db) return;
  await new Promise((resolve) => {
    try {
      const tx = db.transaction(OUTBOX_STORE_NAME, 'readwrite');
      tx.objectStore(OUTBOX_STORE_NAME).delete(cleanId);
      tx.oncomplete = () => resolve();
      tx.onerror = () => resolve();
    } catch {
      resolve();
    }
  });
}

export async function clearDemoOutboxItems() {
  const items = await idbGetAllOutboxItems();
  const demoIds = items
    .map((it) => String(it?.idRendicion || ''))
    .filter((id) => id.toUpperCase().startsWith('TEST-'));
  for (const id of demoIds) {
    await idbDeleteOutboxItem(id);
  }
  return demoIds.length;
}

function blobToBase64(blob) {
  return new Promise((resolve, reject) => {
    if (!blob) return resolve('');
    const reader = new FileReader();
    reader.onload = () => {
      const dataUrl = String(reader.result || '');
      const idx = dataUrl.indexOf(',');
      resolve(idx >= 0 ? dataUrl.slice(idx + 1) : dataUrl);
    };
    reader.onerror = () => reject(new Error('No se pudo codificar el archivo adjunto.'));
    reader.readAsDataURL(blob);
  });
}

export function blobToDataUrl(blob) {
  return new Promise((resolve, reject) => {
    if (!blob) return resolve('');
    const reader = new FileReader();
    reader.onload = () => resolve(String(reader.result || ''));
    reader.onerror = () => reject(new Error('No se pudo leer el archivo adjunto.'));
    reader.readAsDataURL(blob);
  });
}

export async function compressProofFileToDataUrl(
  file,
  { maxLongEdge = 1000, quality = 0.72, maxChars = 350000, itemNumber = 0 } = {}
) {
  if (!file) throw new Error('Archivo de comprobante inválido.');
  let candidateQuality = quality;
  let candidateEdge = maxLongEdge;
  for (let attempt = 0; attempt < 4; attempt += 1) {
    const compressed = await compressImageFileToJpeg(file, {
      maxLongEdge: candidateEdge,
      quality: candidateQuality,
      itemNumber,
    });
    const dataUrl = await blobToDataUrl(compressed.blob);
    if (dataUrl.length <= maxChars || attempt === 3) {
      return {
        dataUrl,
        sizeBytes: compressed.sizeBytes,
        width: compressed.width,
        height: compressed.height,
      };
    }
    candidateEdge = Math.round(candidateEdge * 0.78);
    candidateQuality = Math.max(0.45, candidateQuality - 0.12);
  }
  return { dataUrl: '', sizeBytes: 0, width: 0, height: 0 };
}

export function stampCorrelativeCornerBadgeOnCanvas(ctx, width, height, itemNumber) {
  if (!ctx) return null;
  const safeNumber = Math.max(1, Math.min(999, Math.round(Number(itemNumber) || 1)));
  const w = Math.max(1, Number(width) || 1);
  const h = Math.max(1, Number(height) || 1);
  const minDim = Math.min(w, h);
  const label = `#${safeNumber}`;

  // Scale font cleanly for portrait, landscape, square, panoramic, and small images
  let fontPx = Math.round(minDim * 0.082);
  fontPx = Math.max(16, Math.min(104, fontPx));
  fontPx = Math.min(fontPx, Math.max(14, Math.floor(h * 0.28)), Math.max(14, Math.floor(w * 0.22)));

  const measureForFont = (px) => {
    ctx.font = `800 ${px}px -apple-system, BlinkMacSystemFont, system-ui, sans-serif`;
    const tw = ctx.measureText(label).width || px * label.length * 0.62;
    const pxPad = px * 0.52;
    const pyPad = px * 0.28;
    const m = Math.max(8, Math.min(40, Math.round(minDim * 0.03)));
    return {
      fontPx: px,
      padX: pxPad,
      padY: pyPad,
      margin: Math.min(m, Math.floor(w * 0.06), Math.floor(h * 0.08)),
      badgeW: tw + pxPad * 2,
      badgeH: px * 1.15 + pyPad * 2,
    };
  };

  let geom = measureForFont(fontPx);
  if (geom.badgeW + geom.margin * 2 > w * 0.45 && fontPx > 14) {
    const shrink = (w * 0.42) / Math.max(1, geom.badgeW);
    geom = measureForFont(Math.max(12, Math.floor(fontPx * shrink)));
  }

  const left = Math.max(geom.margin, w - geom.margin - geom.badgeW);
  const top = Math.max(geom.margin, Math.min(geom.margin, h - geom.badgeH - 4));
  const radius = geom.badgeH * 0.32;

  const drawRounded = (x, y, rw, rh, r) => {
    const cr = Math.min(r, rw / 2, rh / 2);
    ctx.beginPath();
    ctx.moveTo(x + cr, y);
    ctx.lineTo(x + rw - cr, y);
    ctx.quadraticCurveTo(x + rw, y, x + rw, y + cr);
    ctx.lineTo(x + rw, y + rh - cr);
    ctx.quadraticCurveTo(x + rw, y + rh, x + rw - cr, y + rh);
    ctx.lineTo(x + cr, y + rh);
    ctx.quadraticCurveTo(x, y + rh, x, y + rh - cr);
    ctx.lineTo(x, y + cr);
    ctx.quadraticCurveTo(x, y, x + cr, y);
    ctx.closePath();
  };

  ctx.save();
  const shadowOff = Math.max(2, geom.fontPx * 0.08);
  ctx.fillStyle = 'rgba(0, 0, 0, 0.38)';
  drawRounded(left + shadowOff, top + shadowOff, geom.badgeW, geom.badgeH, radius);
  ctx.fill();

  ctx.fillStyle = '#1B365D';
  drawRounded(left, top, geom.badgeW, geom.badgeH, radius);
  ctx.fill();

  ctx.lineWidth = Math.max(2, geom.fontPx * 0.075);
  ctx.strokeStyle = '#FFFFFF';
  drawRounded(left, top, geom.badgeW, geom.badgeH, radius);
  ctx.stroke();

  ctx.fillStyle = '#FFFFFF';
  ctx.font = `800 ${geom.fontPx}px -apple-system, BlinkMacSystemFont, system-ui, sans-serif`;
  ctx.textAlign = 'left';
  ctx.textBaseline = 'middle';
  ctx.fillText(label, left + geom.padX, top + geom.badgeH / 2 + geom.fontPx * 0.04);
  ctx.restore();

  return { label, left, top, width: geom.badgeW, height: geom.badgeH };
}

export async function compressImageFileToJpeg(
  file,
  { maxLongEdge = 1600, maxWidth = 0, maxHeight = 0, quality = 0.72, itemNumber = 0 } = {}
) {
  if (!file) throw new Error('Archivo de imagen inválido.');
  if (typeof document === 'undefined') {
    return { blob: file, width: 0, height: 0, sizeBytes: file.size || 0 };
  }
  let imgW = 0;
  let imgH = 0;
  let drawFn = null;
  let cleanup = () => {};

  if (typeof createImageBitmap === 'function') {
    try {
      const bmp = await createImageBitmap(file, { imageOrientation: 'from-image' });
      imgW = bmp.width;
      imgH = bmp.height;
      drawFn = (ctx, w, h) => ctx.drawImage(bmp, 0, 0, w, h);
      cleanup = () => bmp.close?.();
    } catch {
      try {
        const bmp = await createImageBitmap(file);
        imgW = bmp.width;
        imgH = bmp.height;
        drawFn = (ctx, w, h) => ctx.drawImage(bmp, 0, 0, w, h);
        cleanup = () => bmp.close?.();
      } catch {
        drawFn = null;
      }
    }
  }
  if (!drawFn) {
    const objectUrl = URL.createObjectURL(file);
    const img = await new Promise((resolve, reject) => {
      const el = new Image();
      el.onload = () => resolve(el);
      el.onerror = () => reject(new Error('No se pudo decodificar la imagen seleccionada.'));
      el.src = objectUrl;
    });
    imgW = img.naturalWidth || img.width || 800;
    imgH = img.naturalHeight || img.height || 600;
    drawFn = (ctx, w, h) => ctx.drawImage(img, 0, 0, w, h);
    cleanup = () => URL.revokeObjectURL(objectUrl);
  }

  try {
    const safeW = Math.max(1, imgW);
    const safeH = Math.max(1, imgH);
    const scale =
      maxWidth > 0 && maxHeight > 0
        ? Math.min(1, maxWidth / safeW, maxHeight / safeH)
        : Math.min(1, maxLongEdge / Math.max(safeW, safeH));
    const w = Math.max(1, Math.round(safeW * scale));
    const h = Math.max(1, Math.round(safeH * scale));
    const canvas = document.createElement('canvas');
    canvas.width = w;
    canvas.height = h;
    const ctx = canvas.getContext('2d');
    ctx.fillStyle = '#FFFFFF';
    ctx.fillRect(0, 0, w, h);
    drawFn(ctx, w, h);
    if (Number(itemNumber) > 0) {
      stampCorrelativeCornerBadgeOnCanvas(ctx, w, h, itemNumber);
    }
    const blob = await new Promise((resolve) => canvas.toBlob(resolve, 'image/jpeg', quality));
    if (!blob) throw new Error('No se pudo comprimir la foto a JPEG.');
    return { blob, width: w, height: h, sizeBytes: blob.size };
  } finally {
    cleanup();
  }
}

function isNetworkFailureError(err) {
  if (typeof navigator !== 'undefined' && navigator.onLine === false) return true;
  const name = String(err?.name || '');
  const msg = String(err?.message || '').toLowerCase();
  return (
    name === 'TypeError' ||
    name === 'AbortError' ||
    msg.includes('failed to fetch') ||
    msg.includes('network') ||
    msg.includes('offline') ||
    msg.includes('load failed')
  );
}

export async function enqueueDispatchItem({
  idRendicion,
  docType = 'RENDICION',
  advanceStage = '',
  rendicionStage = '',
  sourceRecordId = '',
  isDemo = false,
  requesterUid = '',
  nombreTrabajador = '',
  correoTrabajador = '',
  proyecto = '',
  correoDestino = '',
  ccEmails = '',
  asunto = '',
  resumen = {},
  pdfs = [],
  excelFileName = '',
  excelBlob = null,
  fotos = [],
} = {}) {
  const cleanId = String(idRendicion || '').trim() || generateUniqueDispatchId(docType);
  const nowMs = Date.now();
  const normalizedPdfs = (Array.isArray(pdfs) ? pdfs : [])
    .filter((p) => p && p.blob)
    .map((p, idx) => ({
      fileName: String(p.fileName || `Documento_${idx + 1}.pdf`).trim(),
      blob: p.blob,
      sizeBytes: Number(p.blob?.size) || 0,
    }));
  const normalizedFotos = (Array.isArray(fotos) ? fotos : [])
    .filter((f) => f && f.blob)
    .map((f, idx) => ({
      fileName: String(f.fileName || `Comprobante_${idx + 1}.jpg`).trim(),
      blob: f.blob,
      sizeBytes: Number(f.blob?.size) || 0,
    }));
  const item = {
    idRendicion: cleanId,
    docType: String(docType || 'RENDICION').toUpperCase() === 'ANTICIPO' ? 'ANTICIPO' : 'RENDICION',
    advanceStage: String(advanceStage || '').trim().toLowerCase(),
    rendicionStage: String(rendicionStage || '').trim().toLowerCase(),
    sourceRecordId: String(sourceRecordId || '').trim(),
    isDemo: Boolean(isDemo) || cleanId.toUpperCase().startsWith('TEST-'),
    requesterUid: String(requesterUid || '').trim(),
    nombreTrabajador: String(nombreTrabajador || '').trim(),
    correoTrabajador: String(correoTrabajador || '').trim().toLowerCase(),
    proyecto: String(proyecto || '').trim(),
    correoDestino: String(correoDestino || '').trim().toLowerCase(),
    ccEmails: String(ccEmails || '').trim(),
    asunto: String(asunto || '').trim(),
    resumen: resumen && typeof resumen === 'object' ? resumen : {},
    pdfs: normalizedPdfs,
    excelFileName: String(excelFileName || '').trim(),
    excelBlob,
    fotos: normalizedFotos,
    estado: 'EN_COLA',
    errorMessage: '',
    fechaEnvioMillis: 0,
    createdAtMillis: nowMs,
    updatedAtMillis: nowMs,
  };
  await idbPutOutboxItem(item);
  return item;
}

export async function procesarColaPendiente({
  auth,
  uploadBlob,
  onStateChange,
  notify,
  endpointUrl = '/api/send-rendicion',
} = {}) {
  if (activeQueuePromise) {
    return activeQueuePromise;
  }

  activeQueuePromise = (async () => {
    const uid = String(auth?.currentUser?.uid || '').trim();
    const allItems = await idbGetAllOutboxItems();
    const relevant = uid ? allItems.filter((it) => !it.requesterUid || it.requesterUid === uid) : allItems;

    if (simulatedOfflineMode || (typeof navigator !== 'undefined' && navigator.onLine === false)) {
      let resetAny = false;
      for (const it of relevant) {
        if (it.estado === 'ENVIANDO') {
          it.estado = 'EN_COLA';
          it.updatedAtMillis = Date.now();
          await idbPutOutboxItem(it);
          resetAny = true;
        }
      }
      if (resetAny) {
        onStateChange?.(await idbGetAllOutboxItems());
      }
      return { offline: true, sentCount: 0, errorCount: 0 };
    }

    if (relevant.length === 0 || !auth?.currentUser) {
      onStateChange?.(allItems);
      return { offline: false, sentCount: 0, errorCount: 0 };
    }

    let idToken = '';
    try {
      idToken = await auth.currentUser.getIdToken();
    } catch {
      return { offline: true, sentCount: 0, errorCount: 0 };
    }

    let sentCount = 0;
    let errorCount = 0;

    for (const item of relevant) {
      if (simulatedOfflineMode || (typeof navigator !== 'undefined' && navigator.onLine === false)) {
        break;
      }
      const sendingItem = {
        ...item,
        estado: 'ENVIANDO',
        errorMessage: '',
        updatedAtMillis: Date.now(),
      };
      await idbPutOutboxItem(sendingItem);
      onStateChange?.(await idbGetAllOutboxItems());

      try {
        const pdfsArr = Array.isArray(item.pdfs) ? item.pdfs.filter((p) => p && p.blob) : [];
        const pdfSize = pdfsArr.reduce((acc, p) => acc + (Number(p?.blob?.size) || 0), 0);
        const excelSize = Number(item.excelBlob?.size) || 0;
        const fotosArr = Array.isArray(item.fotos) ? item.fotos : [];
        const photosSize = fotosArr.reduce((acc, f) => acc + (Number(f?.blob?.size) || 0), 0);
        const totalRawBytes = pdfSize + excelSize + photosSize;
        const useStorage = shouldUseStorageFallback(totalRawBytes);

        let pdfDescriptors = [];
        let excelDescriptor = null;
        let fotoDescriptors = [];

        const buildInlineDescriptors = async () => {
          const inlinePdfs = [];
          let inlineExcel = null;
          const inlineFotos = [];
          for (const p of pdfsArr) {
            const b64 = await blobToBase64(p.blob);
            inlinePdfs.push({
              fileName: p.fileName,
              contentBase64: b64,
              sizeBytes: Number(p.blob?.size) || 0,
            });
          }
          if (item.excelBlob && item.excelFileName) {
            const excelB64 = await blobToBase64(item.excelBlob);
            inlineExcel = {
              fileName: item.excelFileName,
              contentBase64: excelB64,
              sizeBytes: excelSize,
            };
          }
          for (const f of fotosArr) {
            const b64 = await blobToBase64(f.blob);
            inlineFotos.push({
              fileName: f.fileName,
              contentBase64: b64,
              sizeBytes: Number(f.blob?.size) || 0,
            });
          }
          return { inlinePdfs, inlineExcel, inlineFotos };
        };

        if (useStorage && typeof uploadBlob === 'function') {
          try {
            for (const p of pdfsArr) {
              const pSize = Number(p.blob?.size) || 0;
              const keepDirect = !/_documentos\.pdf$/i.test(p.fileName) && pSize < 1200000;
              if (keepDirect) {
                pdfDescriptors.push({
                  fileName: p.fileName,
                  contentBase64: await blobToBase64(p.blob),
                  sizeBytes: pSize,
                });
              } else {
                pdfDescriptors.push(await uploadBlob(uid, item.idRendicion, p.fileName, p.blob));
              }
            }
            if (item.excelBlob && item.excelFileName) {
              excelDescriptor = await uploadBlob(
                uid,
                item.idRendicion,
                item.excelFileName,
                item.excelBlob
              );
            }
            for (const f of fotosArr) {
              const uploadedPhoto = await uploadBlob(
                uid,
                item.idRendicion,
                f.fileName,
                f.blob
              );
              fotoDescriptors.push(uploadedPhoto);
            }
          } catch (storageErr) {
            const errCode = String(storageErr?.code || '').toLowerCase();
            const errMsg = String(storageErr?.message || '');
            const is404 =
              errCode.includes('bucket-not-found') ||
              errCode.includes('unknown') ||
              /404|not\s*found|does\s*not\s*exist/i.test(errMsg);
            if (is404 && totalRawBytes <= 3_000_000) {
              const fallback = await buildInlineDescriptors();
              pdfDescriptors = fallback.inlinePdfs;
              excelDescriptor = fallback.inlineExcel;
              fotoDescriptors = fallback.inlineFotos;
            } else if (is404) {
              throw new Error(
                `Firebase Storage no está activado en Firebase Console (HTTP 404) y los PDFs pesan ${Math.round(totalRawBytes / 1024)} KB (supera 3 MB). Activa Storage en Firebase o reduce las fotos.`
              );
            } else {
              throw storageErr;
            }
          }
        } else {
          const inline = await buildInlineDescriptors();
          pdfDescriptors = inline.inlinePdfs;
          excelDescriptor = inline.inlineExcel;
          fotoDescriptors = inline.inlineFotos;
        }

        const resp = await fetch(endpointUrl, {
          method: 'POST',
          headers: {
            'Content-Type': 'application/json',
            Authorization: `Bearer ${idToken}`,
          },
          body: JSON.stringify({
            idRendicion: item.idRendicion,
            docType: item.docType,
            advanceStage: item.advanceStage || '',
            rendicionStage: item.rendicionStage || '',
            sourceRecordId: item.sourceRecordId || '',
            isDemo: Boolean(item.isDemo) || String(item.idRendicion || '').toUpperCase().startsWith('TEST-'),
            nombreTrabajador: item.nombreTrabajador,
            correoTrabajador: item.correoTrabajador,
            proyecto: item.proyecto,
            correoDestino: item.correoDestino,
            ccEmails: item.ccEmails || '',
            asunto: item.asunto || '',
            resumen: item.resumen || {},
            pdfs: pdfDescriptors,
            ...(excelDescriptor ? { excel: excelDescriptor } : {}),
            fotos: fotoDescriptors,
          }),
        });

        let payload = null;
        try {
          payload = await resp.json();
        } catch {
          payload = null;
        }

        if (!resp.ok || !payload?.ok) {
          const serverMsg = payload?.error || `Error servidor HTTP ${resp.status}`;
          throw Object.assign(new Error(serverMsg), { isHttpError: true, statusCode: resp.status });
        }

        // Delete heavy Blobs from IndexedDB ONLY upon server 200 OK
        await idbDeleteOutboxItem(item.idRendicion);
        sentCount += 1;
        emitDispatchResult({
          ok: true,
          idRendicion: item.idRendicion,
          docType: item.docType,
          advanceStage: item.advanceStage || '',
          sourceRecordId: item.sourceRecordId || '',
          isDemo: Boolean(item.isDemo) || String(item.idRendicion || '').toUpperCase().startsWith('TEST-'),
          correoDestino: item.correoDestino,
          httpStatus: resp.status,
          resendEmailId: payload.resendEmailId || '',
          attachmentMode: payload.attachmentMode || 'DIRECT_ATTACHMENTS',
          totalDecodedBytes: Number(payload.totalDecodedBytes) || totalRawBytes,
          fechaEnvioMillis: Number(payload.fechaEnvioMillis) || Date.now(),
          endpointUrl,
          error: '',
        });
        notify?.(`Correo enviado (${item.idRendicion}) con copia a ${item.correoTrabajador}`);
      } catch (err) {
        if (!err?.isHttpError && isNetworkFailureError(err)) {
          await idbPutOutboxItem({
            ...item,
            estado: 'EN_COLA',
            errorMessage: '',
            updatedAtMillis: Date.now(),
          });
          onStateChange?.(await idbGetAllOutboxItems());
          return { offline: true, sentCount, errorCount };
        }
        errorCount += 1;
        const errMsg = String(err?.message || 'Error de envío').slice(0, 200);
        emitDispatchResult({
          ok: false,
          idRendicion: item.idRendicion,
          docType: item.docType,
          advanceStage: item.advanceStage || '',
          sourceRecordId: item.sourceRecordId || '',
          isDemo: Boolean(item.isDemo) || String(item.idRendicion || '').toUpperCase().startsWith('TEST-'),
          correoDestino: item.correoDestino,
          httpStatus: err?.statusCode || 0,
          resendEmailId: '',
          attachmentMode: '',
          totalDecodedBytes: 0,
          fechaEnvioMillis: Date.now(),
          endpointUrl,
          error: errMsg,
        });
        await idbPutOutboxItem({
          ...item,
          estado: 'ERROR',
          errorMessage: errMsg,
          updatedAtMillis: Date.now(),
        });
      }
    }

    onStateChange?.(await idbGetAllOutboxItems());
    return { offline: false, sentCount, errorCount };
  })();

  try {
    return await activeQueuePromise;
  } finally {
    activeQueuePromise = null;
  }
}

export function resolveEffectiveDispatchDisplay({
  sourceRecordId = '',
  docType = 'RENDICION',
  advanceStage = '',
  outboxItems = [],
  serverDispatches = [],
  legacySentAtMillis = 0,
  legacyStatus = '',
} = {}) {
  const cleanRecordId = String(sourceRecordId || '').trim();
  const cleanType = String(docType || 'RENDICION').toUpperCase() === 'ANTICIPO' ? 'ANTICIPO' : 'RENDICION';
  const cleanStage = String(advanceStage || '').trim().toLowerCase();

  const matchesItem = (it) => {
    if (!it) return false;
    if (String(it.docType || 'RENDICION').toUpperCase() !== cleanType) return false;
    if (cleanRecordId && String(it.sourceRecordId || '').trim() !== cleanRecordId) return false;
    if (cleanStage && String(it.advanceStage || '').trim().toLowerCase() !== cleanStage) return false;
    return true;
  };

  const localMatches = (Array.isArray(outboxItems) ? outboxItems : [])
    .filter(matchesItem)
    .sort((a, b) => (b.updatedAtMillis || 0) - (a.updatedAtMillis || 0));

  if (localMatches.length > 0) {
    const top = localMatches[0];
    const st = String(top.estado || 'EN_COLA').toUpperCase();
    if (st === 'ENVIANDO') {
      return {
        status: 'ENVIANDO',
        label: 'Enviando...',
        badgeClass: 'badge-blue',
        idRendicion: top.idRendicion,
        fechaEnvioMillis: 0,
        errorMessage: '',
        retryable: false,
      };
    }
    if (st === 'ERROR') {
      return {
        status: 'ERROR',
        label: 'Error de envío',
        badgeClass: 'badge-red',
        idRendicion: top.idRendicion,
        fechaEnvioMillis: 0,
        errorMessage: top.errorMessage || 'No se pudo completar el envío',
        retryable: true,
      };
    }
    return {
      status: 'EN_COLA',
      label: 'En cola (sin señal)',
      badgeClass: 'badge-amber',
      idRendicion: top.idRendicion,
      fechaEnvioMillis: 0,
      errorMessage: '',
      retryable: true,
    };
  }

  const serverMatches = (Array.isArray(serverDispatches) ? serverDispatches : [])
    .filter(matchesItem)
    .sort((a, b) => (b.fechaEnvioMillis || b.updatedAtMillis || 0) - (a.fechaEnvioMillis || a.updatedAtMillis || 0));

  const sentServer = serverMatches.find((s) => String(s.estado || '').toUpperCase() === 'ENVIADO');
  if (sentServer) {
    return {
      status: 'ENVIADO',
      label: 'Enviado',
      badgeClass: 'badge-green',
      idRendicion: sentServer.idRendicion || sentServer.id || '',
      fechaEnvioMillis: Number(sentServer.fechaEnvioMillis) || 0,
      errorMessage: '',
      retryable: false,
    };
  }

  const errServer = serverMatches.find((s) => String(s.estado || '').toUpperCase() === 'ERROR');
  if (errServer) {
    return {
      status: 'ERROR',
      label: 'Error de envío',
      badgeClass: 'badge-red',
      idRendicion: errServer.idRendicion || errServer.id || '',
      fechaEnvioMillis: 0,
      errorMessage: errServer.errorMessage || 'Error en servidor de correo',
      retryable: true,
    };
  }

  if (cleanType === 'RENDICION' && String(legacyStatus || '').toUpperCase() === 'ENVIADA') {
    return {
      status: 'ENVIADO',
      label: 'Enviado',
      badgeClass: 'badge-green',
      idRendicion: '',
      fechaEnvioMillis: Number(legacySentAtMillis) || 0,
      errorMessage: '',
      retryable: false,
    };
  }

  return {
    status: 'NONE',
    label: '',
    badgeClass: '',
    idRendicion: '',
    fechaEnvioMillis: 0,
    errorMessage: '',
    retryable: false,
  };
}

export function renderDispatchStatusHtml(displayInfo, { showRetryButton = true } = {}) {
  if (!displayInfo || displayInfo.status === 'NONE') return '';
  const dtStr =
    displayInfo.status === 'ENVIADO' && displayInfo.fechaEnvioMillis > 0
      ? ` · ${formatDispatchDateTimeExact(displayInfo.fechaEnvioMillis)}`
      : '';
  const pillText = `${displayInfo.label}${dtStr}`;
  const retryBtn =
    showRetryButton && displayInfo.status === 'ERROR' && displayInfo.idRendicion
      ? `<button type="button" class="btn btn-danger btn-sm" data-dispatch-retry="${escHtml(
          displayInfo.idRendicion
        )}">🔄 Reintentar envío</button>`
      : showRetryButton && displayInfo.status === 'EN_COLA' && displayInfo.idRendicion
        ? `<button type="button" class="btn btn-secondary btn-sm" data-dispatch-retry="${escHtml(
            displayInfo.idRendicion
          )}">📤 Reintentar ahora</button>`
        : '';

  return `
    <div class="dispatch-status-bar">
      <span class="badge ${escHtml(displayInfo.badgeClass)}">${escHtml(pillText)}</span>
      ${retryBtn}
    </div>
    ${
      displayInfo.status === 'ERROR' && displayInfo.errorMessage
        ? `<div class="dispatch-error-note">${escHtml(displayInfo.errorMessage)}</div>`
        : ''
    }
  `;
}
