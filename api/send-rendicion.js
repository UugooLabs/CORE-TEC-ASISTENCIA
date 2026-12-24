const DEFAULT_PROJECT_ID = 'gen-lang-client-0744134278';
const DEFAULT_DATABASE_ID =
  'ai-studio-android-avancewt-a1e8992b-a0a3-412d-a6c0-dc43c85344b5';
const DEFAULT_STORAGE_BUCKET = 'gen-lang-client-0744134278.firebasestorage.app';
const COLLECTION_DISPATCHES = 'rendiciones_envios';
const RESEND_ATTACHMENT_LIMIT_BYTES = 18 * 1024 * 1024;

let cachedAdminApp = null;
let cachedFirebaseAdmin = null;
let cachedFirestoreModule = null;
let cachedResendCtor = null;

function loadFirebaseAdmin() {
  if (!cachedFirebaseAdmin) cachedFirebaseAdmin = require('firebase-admin');
  return cachedFirebaseAdmin;
}

function loadFirestoreModule() {
  if (!cachedFirestoreModule) cachedFirestoreModule = require('firebase-admin/firestore');
  return cachedFirestoreModule;
}

function loadResendCtor() {
  if (!cachedResendCtor) cachedResendCtor = require('resend').Resend;
  return cachedResendCtor;
}

function parseServiceAccountFromEnv() {
  const rawJson = String(process.env.FIREBASE_SERVICE_ACCOUNT_JSON || '').trim();
  if (rawJson) {
    try {
      return JSON.parse(rawJson);
    } catch {
      const decoded = Buffer.from(rawJson, 'base64').toString('utf8');
      return JSON.parse(decoded);
    }
  }
  const clientEmail = String(process.env.FIREBASE_CLIENT_EMAIL || '').trim();
  const privateKey = String(process.env.FIREBASE_PRIVATE_KEY || '')
    .replace(/\\n/g, '\n')
    .trim();
  const projectId =
    String(process.env.FIREBASE_PROJECT_ID || DEFAULT_PROJECT_ID).trim();
  if (clientEmail && privateKey) {
    return {
      projectId,
      clientEmail,
      privateKey,
    };
  }
  return null;
}

function getAdminServices() {
  const admin = loadFirebaseAdmin();
  const { getFirestore } = loadFirestoreModule();
  if (!cachedAdminApp) {
    if (admin.apps && admin.apps.length > 0) {
      cachedAdminApp = admin.app();
    } else {
      const projectId = String(
        process.env.FIREBASE_PROJECT_ID || DEFAULT_PROJECT_ID
      ).trim();
      const storageBucket = String(
        process.env.FIREBASE_STORAGE_BUCKET || DEFAULT_STORAGE_BUCKET
      ).trim();
      const sa = parseServiceAccountFromEnv();
      cachedAdminApp = sa
        ? admin.initializeApp({
            credential: admin.credential.cert(sa),
            projectId,
            storageBucket,
          })
        : admin.initializeApp({
            projectId,
            storageBucket,
          });
    }
  }

  const databaseId = String(
    process.env.FIREBASE_DATABASE_ID || DEFAULT_DATABASE_ID
  ).trim();
  const db = getFirestore(cachedAdminApp, databaseId);
  const auth = admin.auth(cachedAdminApp);
  const storageBucketName = String(
    process.env.FIREBASE_STORAGE_BUCKET || DEFAULT_STORAGE_BUCKET
  ).trim();
  const bucket = admin.storage(cachedAdminApp).bucket(storageBucketName);
  return { db, auth, bucket };
}

function escapeHtml(val) {
  return String(val ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
    .replace(/'/g, '&#39;');
}

function normalizeEmailList(raw) {
  if (Array.isArray(raw)) {
    return raw
      .flatMap((entry) => normalizeEmailList(entry))
      .filter((v, idx, arr) => arr.indexOf(v) === idx);
  }
  return String(raw || '')
    .split(/[;,]+/)
    .map((s) => s.trim().toLowerCase())
    .filter((s) => /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(s))
    .filter((v, idx, arr) => arr.indexOf(v) === idx);
}

function formatClp(amount) {
  const num = Math.round(Number(amount) || 0);
  const sign = num < 0 ? '-' : '';
  const absStr = Math.abs(num)
    .toString()
    .replace(/\B(?=(\d{3})+(?!\d))/g, '.');
  return `${sign}$${absStr}`;
}

function sanitizeSafeId(raw) {
  return String(raw || '')
    .trim()
    .replace(/[^a-zA-Z0-9_-]/g, '')
    .slice(0, 96);
}

function resolveStageTheme({ docType, advanceStage, rendicionStage, isRejected = false }) {
  const isAdvance = docType === 'ANTICIPO';
  const adv = String(advanceStage || '').trim().toLowerCase();
  const ren = String(rendicionStage || '').trim().toLowerCase();

  if (isRejected || adv.includes('reject') || ren.includes('reject') || ren.includes('observ')) {
    return {
      key: 'red',
      headerBg: '#DC2626',
      border: '#FCA5A5',
      pillBg: '#FEE2E2',
      pillText: '#991B1B',
      amountColor: '#B91C1C',
      stageBadge: isAdvance ? 'Anticipo Rechazado' : 'Rendición Observada',
      shortStage: 'Observado',
      requestKind: isAdvance ? 'Solicitud de Anticipo' : 'Rendición de Gastos',
    };
  }

  if (
    ren === 'accounting_archive' ||
    ren === 'worker_return' ||
    adv === 'accounting_closed'
  ) {
    const isReturnDone = ren === 'worker_return';
    return {
      key: 'green',
      headerBg: '#15803D',
      border: '#86EFAC',
      pillBg: '#DCFCE7',
      pillText: '#14532D',
      amountColor: '#15803D',
      stageBadge: isReturnDone
        ? 'Devolución Completada · Para Archivo'
        : 'Archivo Mensual · Cierre Contabilidad',
      shortStage: isReturnDone ? 'Devolución Lista' : 'Archivo Mensual',
      requestKind: isReturnDone ? 'Devolución de Saldo' : 'Rendición Mensual Cerrada',
    };
  }

  if (
    (isAdvance && (adv === 'finance' || adv === 'pending_finance')) ||
    ren === 'finance_review' ||
    ren === 'finance_return_request' ||
    ren === 'finance_reimbursement'
  ) {
    const stageBadge = isAdvance
      ? 'Pendiente Depósito Finanzas'
      : ren === 'finance_return_request'
        ? 'Solicitud de Devolución al Trabajador'
        : ren === 'finance_reimbursement'
          ? 'Reembolso Transferido · Finanzas'
          : 'Revisión y Liquidación Finanzas';
    const shortStage = isAdvance
      ? 'Depositar'
      : ren === 'finance_return_request'
        ? 'Devolver Saldo'
        : ren === 'finance_reimbursement'
          ? 'Reembolso Listo'
          : 'Revisar Finanzas';
    return {
      key: 'amber',
      headerBg: '#D97706',
      border: '#FCD34D',
      pillBg: '#FEF3C7',
      pillText: '#92400E',
      amountColor: '#B45309',
      stageBadge,
      shortStage,
      requestKind: isAdvance
        ? 'Solicitud de Anticipo'
        : ren === 'finance_return_request'
          ? 'Solicitud de Devolución'
          : ren === 'finance_reimbursement'
            ? 'Comprobante de Reembolso'
            : 'Rendición de Gastos',
    };
  }

  const stageBadge = isAdvance
    ? adv === 'accounting'
      ? 'Para 3ra Firma Contabilidad (Depósito Listo)'
      : 'En Revisión'
    : ren === 'accounting_conform'
      ? 'Para 3ra Firma Contabilidad'
      : ren === 'supervisor_vb'
        ? 'Revisión V°B° Supervisor'
        : 'Revisión de Rendición';
  const shortStage = isAdvance
    ? adv === 'accounting'
      ? '3ra Firma Contab.'
      : 'Revisión'
    : ren === 'accounting_conform'
      ? '3ra Firma Contab.'
      : ren === 'supervisor_vb'
        ? 'V°B° Supervisor'
        : 'Revisión';

  return {
    key: 'blue',
    headerBg: '#1D4ED8',
    border: '#93C5FD',
    pillBg: '#DBEAFE',
    pillText: '#1E3A8A',
    amountColor: '#1D4ED8',
    stageBadge,
    shortStage,
    requestKind: isAdvance ? 'Solicitud de Anticipo' : 'Rendición de Gastos',
  };
}

function resolveDisplayAmount(docType, resumen = {}) {
  const isAdvance = docType === 'ANTICIPO';
  const rawItems = Array.isArray(resumen.items)
    ? resumen.items
    : Array.isArray(resumen.detalle)
      ? resumen.detalle
      : [];
  const itemsSum = rawItems.reduce((acc, it) => acc + (Number(it?.amount ?? it?.monto) || 0), 0);
  if (isAdvance) {
    return Number(resumen.amount ?? resumen.totalAmount ?? resumen.montoTotal ?? 0) || 0;
  }
  const resolvedTotal = Number(resumen.totalAmount ?? resumen.montoTotal);
  if (Number.isFinite(resolvedTotal) && resolvedTotal > 0) return resolvedTotal;
  return itemsSum;
}

function buildEmailSubject(body) {
  const custom = String(body.asunto || '').trim();
  const idRendicion = body.idRendicion;
  const isDemo = Boolean(body.isDemo) || String(idRendicion || '').toUpperCase().startsWith('TEST-');
  const worker = String(body.nombreTrabajador || body.correoTrabajador || 'Trabajador').trim();
  const project = String(body.proyecto || 'General').trim();
  const docType = String(body.docType || 'RENDICION').trim().toUpperCase() === 'ANTICIPO'
    ? 'ANTICIPO'
    : 'RENDICION';
  const theme = resolveStageTheme({
    docType,
    advanceStage: body.advanceStage,
    rendicionStage: body.rendicionStage,
    isRejected: Boolean(body.resumen?.isRejected),
  });
  const displayAmt = resolveDisplayAmount(docType, body.resumen || {});
  const amtText = displayAmt > 0 ? formatClp(displayAmt) : '';
  const typeShort =
    docType === 'ANTICIPO'
      ? 'Anticipo'
      : theme.key === 'green' && String(body.rendicionStage || '').toLowerCase() === 'worker_return'
        ? 'Devolución'
        : 'Rendición';
  let base;
  if (custom) {
    base = custom;
  } else {
    const rightSide = [worker, project, amtText].filter(Boolean).join(' · ');
    base = `${typeShort} · ${theme.shortStage} | ${rightSide}`;
  }
  if (isDemo && !base.toUpperCase().includes('[PRUEBA DEMO]')) {
    return `[PRUEBA DEMO] ${base}`;
  }
  return base;
}

function buildHtmlEmail({
  idRendicion,
  docType,
  advanceStage,
  rendicionStage = '',
  isDemo = false,
  nombreTrabajador,
  correoTrabajador,
  proyecto,
  resumen = {},
  attachmentMode,
  storagePhotoLinks = [],
  attachmentFileNames = [],
}) {
  const isAdvance = docType === 'ANTICIPO';
  const theme = resolveStageTheme({
    docType,
    advanceStage,
    rendicionStage,
    isRejected: Boolean(resumen.isRejected),
  });

  const rawItems = Array.isArray(resumen.items)
    ? resumen.items
    : Array.isArray(resumen.detalle)
      ? resumen.detalle
      : [];
  const itemsSum = rawItems.reduce((acc, it) => acc + (Number(it?.amount ?? it?.monto) || 0), 0);
  const resolvedTotalAmount = Number(
    resumen.totalAmount ?? resumen.montoTotal ?? (isAdvance ? resumen.amount : undefined)
  );
  const effectiveTotalAmount =
    Number.isFinite(resolvedTotalAmount) && resolvedTotalAmount > 0
      ? resolvedTotalAmount
      : itemsSum;
  const effectiveAdvanceAmount =
    Number(resumen.advanceAmount ?? resumen.anticipoAplicado ?? 0) || 0;
  const effectiveItemCount =
    Number(resumen.itemCount ?? resumen.cantidadDocumentos) || rawItems.length;
  const rawDiff =
    resumen.differenceAmount !== undefined
      ? Number(resumen.differenceAmount)
      : effectiveTotalAmount - effectiveAdvanceAmount;
  const effectiveDiffAmount = Number.isFinite(rawDiff) ? rawDiff : 0;
  const effectiveDiffLabel =
    String(resumen.differenceLabel || '').trim() ||
    (effectiveDiffAmount > 0
      ? 'A reembolsar'
      : effectiveDiffAmount < 0
        ? 'Saldo a favor / devolver'
        : 'Sin diferencia');
  const effectiveAdvanceRequestAmount =
    Number(resumen.amount ?? resumen.totalAmount ?? resumen.montoTotal ?? 0) || 0;
  const effectiveReason = String(resumen.reason ?? resumen.motivo ?? '').trim();
  const effectivePeriod =
    [resumen.periodFrom, resumen.periodTo].filter(Boolean).join(' al ') ||
    String(resumen.submissionDate || resumen.fecha || resumen.fechaSolicitud || '').trim();
  const customMessage = String(
    resumen.customMessage ??
      resumen.message ??
      (typeof resumen.detalle === 'string' ? resumen.detalle : '')
  ).trim();
  const renNum = String(resumen.rendicionNumber || '').trim();

  const mainAmount = isAdvance ? effectiveAdvanceRequestAmount : effectiveTotalAmount;
  const whatIsItText = isAdvance
    ? [effectiveReason || 'Solicitud de fondos por rendir', effectivePeriod ? `Fecha: ${effectivePeriod}` : '']
        .filter(Boolean)
        .join(' · ')
    : [
        theme.requestKind,
        effectivePeriod ? `Período ${effectivePeriod}` : '',
        effectiveItemCount > 0 ? `${effectiveItemCount} doc.` : '',
        effectiveReason || '',
      ]
        .filter(Boolean)
        .join(' · ');

  const amountSubnote = isAdvance
    ? advanceStage === 'accounting'
      ? 'Comprobante de transferencia adjunto en PDF'
      : 'Pendiente de revisión y depósito'
    : effectiveAdvanceAmount > 0 || effectiveDiffAmount !== 0
      ? `Anticipo ${formatClp(effectiveAdvanceAmount)} · ${effectiveDiffLabel}: ${formatClp(Math.abs(effectiveDiffAmount))}`
      : `${effectiveItemCount} documento(s) rendido(s)`;

  const attachedFilesListHtml =
    attachmentFileNames.length > 0
      ? `<div style="margin-top:16px;padding:12px 14px;border-radius:10px;background:#f8fafc;border:1px solid #e2e8f0;">
           <div style="font-size:11.5px;font-weight:700;color:#475569;text-transform:uppercase;letter-spacing:0.04em;margin-bottom:6px;">
             Documentos PDF adjuntos (${attachmentFileNames.length})
           </div>
           <div style="font-size:12.5px;color:#1e293b;line-height:1.55;">
             ${attachmentFileNames.map((fn) => `• ${escapeHtml(fn)}`).join('<br/>')}
           </div>
         </div>`
      : '';

  const linksSectionHtml =
    attachmentMode === 'STORAGE_LINKS' && storagePhotoLinks.length > 0
      ? `<div style="margin-top:14px;padding:12px 14px;border-radius:10px;background:#fffbeb;border:1px solid #fcd34d;">
           <div style="font-weight:700;font-size:12.5px;color:#92400e;margin-bottom:6px;">
             Enlaces directos a archivos complementarios (&ge; 18 MB)
           </div>
           <ul style="margin:0;padding-left:18px;font-size:12.5px;line-height:1.6;">
             ${storagePhotoLinks
               .map(
                 (lk) =>
                   `<li><a href="${escapeHtml(lk.url)}" style="color:#15803d;font-weight:600;">${escapeHtml(
                     lk.fileName
                   )}</a></li>`
               )
               .join('')}
           </ul>
         </div>`
      : '';

  return `<!DOCTYPE html>
<html lang="es">
<body style="margin:0;padding:18px;background:#f1f5f9;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#0f172a;">
  <div style="max-width:600px;margin:0 auto;background:#ffffff;border-radius:16px;overflow:hidden;border:2px solid ${isDemo ? '#f59e0b' : theme.border};box-shadow:0 6px 24px rgba(15,23,42,0.08);">
    ${
      isDemo
        ? `<div style="background:#fef3c7;color:#92400e;padding:10px 20px;font-size:12px;font-weight:700;border-bottom:1px solid #fcd34d;">
             🧪 MODO TEST / SIMULACIÓN DEMO · Correo real de verificación (sin impacto en registros contables reales)
           </div>`
        : ''
    }
    <div style="background:${theme.headerBg};color:#ffffff;padding:22px 24px;">
      <div style="display:inline-block;padding:4px 12px;border-radius:999px;background:rgba(255,255,255,0.2);font-size:11.5px;font-weight:700;letter-spacing:0.04em;text-transform:uppercase;">
        ${escapeHtml(theme.stageBadge)}
      </div>
      <h1 style="margin:10px 0 0;font-size:23px;line-height:1.25;font-weight:800;">
        ${escapeHtml(theme.requestKind)}
      </h1>
    </div>

    <div style="padding:24px;">
      <div style="background:#f8fafc;border:1px solid #e2e8f0;border-radius:14px;padding:18px 20px;margin-bottom:18px;">
        <div style="font-size:11.5px;font-weight:700;color:#64748b;text-transform:uppercase;letter-spacing:0.05em;">
          Monto
        </div>
        <div style="margin-top:4px;font-size:32px;line-height:1.1;font-weight:800;color:${theme.amountColor};">
          ${escapeHtml(formatClp(mainAmount))}
        </div>
        <div style="margin-top:6px;font-size:13px;color:#475569;font-weight:500;">
          ${escapeHtml(amountSubnote)}
        </div>
      </div>

      <table width="100%" cellpadding="0" cellspacing="0" style="border-collapse:collapse;">
        <tr>
          <td style="padding:10px 0;border-bottom:1px solid #e2e8f0;">
            <div style="font-size:11.5px;font-weight:700;color:#64748b;text-transform:uppercase;letter-spacing:0.04em;">Nombre</div>
            <div style="margin-top:3px;font-size:17px;font-weight:700;color:#0f172a;">${escapeHtml(
              nombreTrabajador || correoTrabajador
            )}</div>
            <div style="font-size:12px;color:#64748b;">${escapeHtml(correoTrabajador)}</div>
          </td>
        </tr>
        <tr>
          <td style="padding:10px 0;border-bottom:1px solid #e2e8f0;">
            <div style="font-size:11.5px;font-weight:700;color:#64748b;text-transform:uppercase;letter-spacing:0.04em;">Proyecto</div>
            <div style="margin-top:3px;font-size:17px;font-weight:700;color:#0f172a;">${escapeHtml(
              proyecto || 'General'
            )}</div>
          </td>
        </tr>
        <tr>
          <td style="padding:10px 0;">
            <div style="font-size:11.5px;font-weight:700;color:#64748b;text-transform:uppercase;letter-spacing:0.04em;">¿De qué es la solicitud?</div>
            <div style="margin-top:3px;font-size:15px;font-weight:600;color:#1e293b;line-height:1.4;">${escapeHtml(
              whatIsItText
            )}</div>
          </td>
        </tr>
      </table>

      ${
        customMessage
          ? `<div style="margin-top:14px;padding:12px 14px;border-radius:10px;background:${theme.pillBg};border-left:4px solid ${theme.headerBg};font-size:13px;color:${theme.pillText};white-space:pre-line;">
               ${escapeHtml(customMessage)}
             </div>`
          : ''
      }

      ${attachedFilesListHtml}
      ${linksSectionHtml}

      <div style="margin-top:20px;padding-top:12px;border-top:1px solid #e2e8f0;font-size:11.5px;color:#64748b;line-height:1.5;">
        ${renNum ? `<span>N° de rendición: ${escapeHtml(renNum)}</span> · ` : ''}<span>Ref: ${escapeHtml(idRendicion)}</span><br/>
        Enviado automáticamente desde Avance WTG con copia CC al remitente (${escapeHtml(correoTrabajador)}).
      </div>
    </div>
  </div>
</body>
</html>`;
}

async function resolveBinaryDescriptor(desc, bucket) {
  if (!desc || typeof desc !== 'object') return null;
  const fileName = String(desc.fileName || 'archivo').trim().slice(0, 180) || 'archivo';
  const rawB64 = String(desc.contentBase64 || '').trim();
  const storagePath = String(desc.storagePath || '').trim();
  const downloadUrl = String(desc.downloadUrl || '').trim();
  const declaredBytes = Math.max(0, Number(desc.sizeBytes) || 0);

  if (rawB64) {
    const cleanB64 = rawB64.replace(/^data:[^;]+;base64,/, '');
    const buffer = Buffer.from(cleanB64, 'base64');
    return {
      fileName,
      buffer,
      sizeBytes: buffer.length,
      storagePath,
      downloadUrl,
    };
  }

  if (storagePath && bucket) {
    const fileRef = bucket.file(storagePath);
    const [downloaded] = await fileRef.download();
    let finalUrl = downloadUrl;
    if (!finalUrl && typeof fileRef.getSignedUrl === 'function') {
      try {
        const [signed] = await fileRef.getSignedUrl({
          action: 'read',
          expires: Date.now() + 30 * 24 * 60 * 60 * 1000,
        });
        finalUrl = signed;
      } catch {
        finalUrl = '';
      }
    }
    return {
      fileName,
      buffer: downloaded,
      sizeBytes: downloaded.length,
      storagePath,
      downloadUrl: finalUrl,
    };
  }

  if (downloadUrl) {
    return {
      fileName,
      buffer: null,
      sizeBytes: declaredBytes,
      storagePath,
      downloadUrl,
    };
  }

  return null;
}

function createSendRendicionHandler(overrides = {}) {
  return async function handler(req, res) {
    res.setHeader('Access-Control-Allow-Origin', '*');
    res.setHeader('Access-Control-Allow-Methods', 'POST, OPTIONS');
    res.setHeader('Access-Control-Allow-Headers', 'Content-Type, Authorization');

    if (req.method === 'OPTIONS') {
      return res.status(204).end();
    }
    if (req.method !== 'POST') {
      return res.status(405).json({ ok: false, error: 'Método no permitido. Usa POST.' });
    }

    const authHeader = String(req.headers?.authorization || req.headers?.Authorization || '');
    const idToken = authHeader.startsWith('Bearer ') ? authHeader.slice(7).trim() : '';
    if (!idToken) {
      return res.status(401).json({ ok: false, error: 'Falta token de autenticación Bearer.' });
    }

    const services = overrides.getAdminServices
      ? overrides.getAdminServices()
      : getAdminServices();
    const { db, auth, bucket } = services;

    let decodedToken;
    try {
      decodedToken = await auth.verifyIdToken(idToken);
    } catch {
      return res.status(401).json({ ok: false, error: 'Token de sesión inválido o expirado.' });
    }

    if (!decodedToken?.uid || decodedToken.email_verified === false) {
      return res.status(403).json({ ok: false, error: 'Cuenta no verificada para envío automático.' });
    }

    const body =
      typeof req.body === 'string'
        ? (() => {
            try {
              return JSON.parse(req.body);
            } catch {
              return {};
            }
          })()
        : req.body && typeof req.body === 'object'
          ? req.body
          : {};

    const idRendicion = sanitizeSafeId(body.idRendicion);
    if (!idRendicion) {
      return res.status(400).json({ ok: false, error: 'Falta idRendicion válido para idempotencia.' });
    }

    const toList = normalizeEmailList(body.correoDestino);
    if (toList.length === 0) {
      return res.status(400).json({ ok: false, error: 'Ingresa al menos un correo destino válido.' });
    }

    const authUserEmail = String(decodedToken.email || '').trim().toLowerCase();
    const workerEmailList = normalizeEmailList(body.correoTrabajador || authUserEmail);
    const correoTrabajador = workerEmailList[0] || authUserEmail;
    const extraCc = normalizeEmailList(body.ccEmails);
    const ccList = [...workerEmailList, ...extraCc].filter(
      (em, idx, arr) => arr.indexOf(em) === idx && !toList.includes(em)
    );

    const docType = String(body.docType || 'RENDICION').trim().toUpperCase() === 'ANTICIPO'
      ? 'ANTICIPO'
      : 'RENDICION';
    const advanceStage = String(body.advanceStage || '').trim().toLowerCase();
    const sourceRecordId = sanitizeSafeId(body.sourceRecordId || '');
    const isDemo = Boolean(body.isDemo) || idRendicion.toUpperCase().startsWith('TEST-');

    const dispatchRef = db.collection(COLLECTION_DISPATCHES).doc(idRendicion);
    try {
      const existingSnap = await dispatchRef.get();
      if (existingSnap.exists) {
        const existingData = existingSnap.data() || {};
        if (existingData.estado === 'ENVIADO') {
          return res.status(200).json({
            ok: true,
            idempotentHit: true,
            isDemo: Boolean(existingData.isDemo || isDemo),
            idRendicion,
            estado: 'ENVIADO',
            resendEmailId: existingData.resendEmailId || '',
            fechaEnvio: existingData.fechaEnvio || '',
            fechaEnvioMillis: Number(existingData.fechaEnvioMillis) || Date.now(),
            attachmentMode: existingData.attachmentMode || 'DIRECT_ATTACHMENTS',
            totalDecodedBytes: Number(existingData.totalDecodedBytes) || 0,
          });
        }
      }
    } catch (err) {
      return res.status(500).json({
        ok: false,
        error: `No se pudo verificar idempotencia en Firestore: ${err?.message || 'error'}`,
      });
    }

    const resendApiKey = String(
      overrides.resendApiKey ?? process.env.RESEND_API_KEY ?? ''
    ).trim();
    const resendFrom = String(
      overrides.resendFrom ?? process.env.RESEND_FROM ?? ''
    ).trim();

    if (!resendApiKey || !resendFrom) {
      return res.status(500).json({
        ok: false,
        error: 'Faltan variables de entorno RESEND_API_KEY o RESEND_FROM en Vercel.',
      });
    }

    const rendicionStage = String(body.rendicionStage || '').trim().toLowerCase();
    let pdfsResolved = [];
    let excelResolved = null;
    let fotosResolved = [];
    try {
      const rawPdfs = Array.isArray(body.pdfs) ? body.pdfs : [];
      for (const p of rawPdfs) {
        const resolved = await resolveBinaryDescriptor(p, bucket);
        if (resolved) pdfsResolved.push(resolved);
      }
      if (body.excel) {
        excelResolved = await resolveBinaryDescriptor(body.excel, bucket);
      }
      const hasPrimaryAttachment =
        pdfsResolved.some((p) => p.buffer || p.downloadUrl) || Boolean(excelResolved && excelResolved.buffer);
      if (!hasPrimaryAttachment) {
        return res.status(400).json({
          ok: false,
          error: 'Faltan los documentos PDF oficiales para realizar el envío.',
        });
      }
      const rawFotos = Array.isArray(body.fotos) ? body.fotos : [];
      for (const f of rawFotos) {
        const resolved = await resolveBinaryDescriptor(f, bucket);
        if (resolved) fotosResolved.push(resolved);
      }
    } catch (err) {
      return res.status(500).json({
        ok: false,
        error: `No se pudieron preparar los archivos adjuntos: ${err?.message || 'error'}`,
      });
    }

    const totalPdfBytes = pdfsResolved.reduce((acc, p) => acc + (p.sizeBytes || 0), 0);
    const totalPhotoBytes = fotosResolved.reduce((acc, f) => acc + (f.sizeBytes || 0), 0);
    const totalBytes = totalPdfBytes + (excelResolved?.sizeBytes || 0) + totalPhotoBytes;

    const attachments = [];
    let attachmentMode = 'DIRECT_ATTACHMENTS';
    const storagePhotoLinks = [];

    if (totalBytes < RESEND_ATTACHMENT_LIMIT_BYTES) {
      for (const pdf of pdfsResolved) {
        if (pdf.buffer) {
          attachments.push({ filename: pdf.fileName, content: pdf.buffer });
        } else if (pdf.downloadUrl) {
          storagePhotoLinks.push({ fileName: pdf.fileName, url: pdf.downloadUrl });
          attachmentMode = 'STORAGE_LINKS';
        }
      }
      if (excelResolved && excelResolved.buffer) {
        attachments.push({ filename: excelResolved.fileName, content: excelResolved.buffer });
      }
      for (const ph of fotosResolved) {
        if (ph.buffer) {
          attachments.push({ filename: ph.fileName, content: ph.buffer });
        } else if (ph.downloadUrl) {
          storagePhotoLinks.push({ fileName: ph.fileName, url: ph.downloadUrl });
          attachmentMode = 'STORAGE_LINKS';
        }
      }
    } else {
      attachmentMode = 'STORAGE_LINKS';
      let directBudget = 0;
      const smallFirst = [...pdfsResolved].sort((a, b) => {
        const aIsDocs = /_documentos\.pdf$/i.test(a.fileName) ? 1 : 0;
        const bIsDocs = /_documentos\.pdf$/i.test(b.fileName) ? 1 : 0;
        if (aIsDocs !== bIsDocs) return aIsDocs - bIsDocs;
        return (a.sizeBytes || 0) - (b.sizeBytes || 0);
      });
      for (const pdf of smallFirst) {
        const sz = pdf.sizeBytes || 0;
        const canDirect =
          pdf.buffer &&
          !/_documentos\.pdf$/i.test(pdf.fileName) &&
          directBudget + sz < RESEND_ATTACHMENT_LIMIT_BYTES;
        if (canDirect) {
          attachments.push({ filename: pdf.fileName, content: pdf.buffer });
          directBudget += sz;
        } else if (pdf.downloadUrl) {
          storagePhotoLinks.push({ fileName: pdf.fileName, url: pdf.downloadUrl });
        } else if (pdf.buffer && directBudget + sz < RESEND_ATTACHMENT_LIMIT_BYTES) {
          attachments.push({ filename: pdf.fileName, content: pdf.buffer });
          directBudget += sz;
        }
      }
      if (excelResolved && excelResolved.buffer && directBudget + (excelResolved.sizeBytes || 0) < RESEND_ATTACHMENT_LIMIT_BYTES) {
        attachments.push({ filename: excelResolved.fileName, content: excelResolved.buffer });
        directBudget += excelResolved.sizeBytes || 0;
      }
      for (const ph of fotosResolved) {
        if (ph.downloadUrl) {
          storagePhotoLinks.push({ fileName: ph.fileName, url: ph.downloadUrl });
        }
      }
    }

    const subject = buildEmailSubject({
      ...body,
      idRendicion,
      docType,
      advanceStage,
      rendicionStage,
      isDemo,
      correoTrabajador,
    });
    const html = buildHtmlEmail({
      idRendicion,
      docType,
      advanceStage,
      rendicionStage,
      isDemo,
      nombreTrabajador: body.nombreTrabajador || decodedToken.name || correoTrabajador,
      correoTrabajador,
      proyecto: body.proyecto || '',
      resumen: body.resumen || {},
      attachmentMode,
      storagePhotoLinks,
      attachmentFileNames: attachments.map((a) => a.filename),
    });

    const resendClient = overrides.createResendClient
      ? overrides.createResendClient(resendApiKey)
      : new (loadResendCtor())(resendApiKey);

    try {
      const sendPayload = {
        from: resendFrom,
        to: toList,
        ...(ccList.length > 0 ? { cc: ccList } : {}),
        replyTo: correoTrabajador,
        subject,
        html,
        attachments,
      };
      const result = await resendClient.emails.send(sendPayload);
      if (result?.error) {
        throw new Error(result.error.message || 'Resend rechazó el envío del correo.');
      }
      const resendEmailId = result?.data?.id || result?.id || '';
      if (!resendEmailId) {
        throw new Error('Resend no devolvió ID de confirmación del envío.');
      }

      const nowMillis = Date.now();
      const fechaEnvioIso = new Date(nowMillis).toISOString();
      const serverTs = overrides.serverTimestamp
        ? overrides.serverTimestamp()
        : loadFirestoreModule().FieldValue.serverTimestamp();

      await dispatchRef.set(
        {
          idRendicion,
          docType,
          advanceStage: advanceStage || '',
          sourceRecordId,
          isDemo,
          requesterUid: decodedToken.uid,
          correoTrabajador,
          correoDestino: toList.join(', '),
          ccEmails: ccList,
          subject,
          estado: 'ENVIADO',
          resendEmailId,
          attachmentMode,
          totalDecodedBytes: totalBytes,
          fechaEnvio: fechaEnvioIso,
          fechaEnvioMillis: nowMillis,
          updatedAt: serverTs,
          createdAt: serverTs,
        },
        { merge: true }
      );

      if (!isDemo && docType === 'RENDICION' && sourceRecordId) {
        try {
          const reportRef = db
            .collection('users')
            .doc(decodedToken.uid)
            .collection('expenseReports')
            .doc(sourceRecordId);
          const repSnap = await reportRef.get();
          if (repSnap.exists) {
            await reportRef.update({
              status: 'ENVIADA',
              sentToEmail: toList.join(', ').slice(0, 160),
              sentAtMillis: nowMillis,
              updatedAt: serverTs,
            });
          }
        } catch {}
      } else if (!isDemo && docType === 'ANTICIPO' && sourceRecordId) {
        try {
          const advRef = db.collection('expenseAdvances').doc(sourceRecordId);
          const advSnap = await advRef.get();
          if (advSnap.exists) {
            const advData = advSnap.data() || {};
            if (
              advanceStage === 'finance' &&
              advData.status === 'APROBADA_SUPERVISOR_POR_ENVIAR'
            ) {
              await advRef.update({
                status: 'ENVIADA_A_FINANZAS',
                sentToFinanceAtMillis: nowMillis,
                sentToFinanceByEmail: authUserEmail,
                financeHeadEmail: toList[0] || advData.financeHeadEmail || '',
                updatedAt: serverTs,
              });
            } else if (
              advanceStage === 'accounting' &&
              advData.status === 'APROBADA_FINANZAS_POR_ENVIAR'
            ) {
              await advRef.update({
                status: 'ENVIADA_A_CONTABILIDAD',
                sentToAccountingAtMillis: nowMillis,
                sentToAccountingByEmail: authUserEmail,
                accountingHeadEmail: toList[0] || advData.accountingHeadEmail || '',
                updatedAt: serverTs,
              });
            }
          }
        } catch {}
      }

      return res.status(200).json({
        ok: true,
        idempotentHit: false,
        isDemo,
        idRendicion,
        estado: 'ENVIADO',
        resendEmailId,
        fechaEnvio: fechaEnvioIso,
        fechaEnvioMillis: nowMillis,
        attachmentMode,
        totalDecodedBytes: totalBytes,
      });
    } catch (err) {
      const msg = String(err?.message || 'Error al enviar correo con Resend').slice(0, 240);
      try {
        const serverTs = overrides.serverTimestamp
          ? overrides.serverTimestamp()
          : loadFirestoreModule().FieldValue.serverTimestamp();
        await dispatchRef.set(
          {
            idRendicion,
            docType,
            sourceRecordId,
            requesterUid: decodedToken.uid,
            correoTrabajador,
            correoDestino: toList.join(', '),
            estado: 'ERROR',
            errorMessage: msg,
            updatedAt: serverTs,
          },
          { merge: true }
        );
      } catch {}
      return res.status(502).json({
        ok: false,
        idRendicion,
        estado: 'ERROR',
        error: msg,
      });
    }
  };
}

const handler = createSendRendicionHandler();
handler.createSendRendicionHandler = createSendRendicionHandler;
handler.RESEND_ATTACHMENT_LIMIT_BYTES = RESEND_ATTACHMENT_LIMIT_BYTES;
handler.buildEmailSubject = buildEmailSubject;
handler.resolveStageTheme = resolveStageTheme;
handler.normalizeEmailList = normalizeEmailList;

module.exports = handler;
