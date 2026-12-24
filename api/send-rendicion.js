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

function buildEmailSubject(body) {
  const custom = String(body.asunto || '').trim();
  const idRendicion = body.idRendicion;
  const isDemo = Boolean(body.isDemo) || String(idRendicion || '').toUpperCase().startsWith('TEST-');
  const worker = String(body.nombreTrabajador || body.correoTrabajador || 'Trabajador').trim();
  const project = String(body.proyecto || 'General').trim();
  let base;
  if (custom) {
    base = custom.includes(idRendicion) ? custom : `[${idRendicion}] ${custom}`;
  } else if (body.docType === 'ANTICIPO') {
    const stageLabel =
      body.advanceStage === 'accounting' ? 'Aprobado Finanzas' : 'Aprobado Supervisor';
    base = `[${idRendicion}] Solicitud de anticipo (${stageLabel}) - ${worker} - ${project}`;
  } else {
    base = `[${idRendicion}] Rendición de cuentas - ${worker} - ${project}`;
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
  isDemo = false,
  nombreTrabajador,
  correoTrabajador,
  proyecto,
  resumen = {},
  attachmentMode,
  storagePhotoLinks = [],
}) {
  const isAdvance = docType === 'ANTICIPO';
  const title = isAdvance
    ? advanceStage === 'accounting'
      ? 'Solicitud de Anticipo · Derivación a Contabilidad'
      : 'Solicitud de Anticipo · Derivación a Finanzas'
    : 'Rendición de Cuentas Operacional';

  const items = Array.isArray(resumen.items) ? resumen.items : [];
  const customMessage = String(resumen.customMessage || '').trim();
  const itemsRowsHtml =
    !isAdvance && items.length > 0
      ? `
        <h3 style="margin:20px 0 8px;font-size:14px;color:#0f3a25;">Detalle de documentos (${items.length})</h3>
        <table width="100%" cellpadding="6" cellspacing="0" style="border-collapse:collapse;font-size:12.5px;border:1px solid #d1d5db;">
          <thead>
            <tr style="background:#f3f4f6;text-align:left;color:#111827;">
              <th style="border-bottom:1px solid #d1d5db;">#</th>
              <th style="border-bottom:1px solid #d1d5db;">Fecha</th>
              <th style="border-bottom:1px solid #d1d5db;">Comercio / Categoría</th>
              <th style="border-bottom:1px solid #d1d5db;text-align:right;">Monto</th>
            </tr>
          </thead>
          <tbody>
            ${items
              .slice(0, 60)
              .map(
                (it, idx) => `
              <tr>
                <td style="border-bottom:1px solid #e5e7eb;">${idx + 1}</td>
                <td style="border-bottom:1px solid #e5e7eb;">${escapeHtml(it.date || '')}</td>
                <td style="border-bottom:1px solid #e5e7eb;">
                  <strong>${escapeHtml(it.vendor || it.docType || 'Documento')}</strong>
                  <div style="color:#4b5563;font-size:11.5px;">${escapeHtml(it.category || '')}${
                    it.description ? ` · ${escapeHtml(it.description)}` : ''
                  }</div>
                </td>
                <td style="border-bottom:1px solid #e5e7eb;text-align:right;font-weight:700;">${escapeHtml(
                  formatClp(it.amount)
                )}</td>
              </tr>`
              )
              .join('')}
          </tbody>
        </table>`
      : '';

  const linksSectionHtml =
    attachmentMode === 'STORAGE_LINKS' && storagePhotoLinks.length > 0
      ? `
        <div style="margin-top:18px;padding:12px 14px;border-radius:8px;background:#fffbeb;border:1px solid #fcd34d;">
          <div style="font-weight:700;font-size:13px;color:#92400e;margin-bottom:6px;">
            Comprobantes adjuntos mediante enlace seguro (paquete >= 18 MB)
          </div>
          <div style="font-size:12px;color:#78350f;margin-bottom:8px;">
            Se adjuntó la planilla Excel al correo. Descarga los respaldos fotográficos desde estos enlaces:
          </div>
          <ul style="margin:0;padding-left:18px;font-size:12.5px;line-height:1.6;">
            ${storagePhotoLinks
              .map(
                (lk) =>
                  `<li><a href="${escapeHtml(lk.url)}" style="color:#047857;font-weight:600;">${escapeHtml(
                    lk.fileName
                  )}</a></li>`
              )
              .join('')}
          </ul>
        </div>`
      : '';

  return `<!DOCTYPE html>
<html lang="es">
<body style="margin:0;padding:16px;background:#f4f7f5;font-family:-apple-system,BlinkMacSystemFont,'Segoe UI',Roboto,sans-serif;color:#111827;">
  <div style="max-width:640px;margin:0 auto;background:#ffffff;border-radius:12px;overflow:hidden;border:1px solid ${isDemo ? '#f59e0b' : '#d1fae5'};">
    ${
      isDemo
        ? `<div style="background:#fef3c7;color:#92400e;padding:10px 18px;font-size:12px;font-weight:700;border-bottom:1px solid #fcd34d;">
             🧪 MODO TEST / SIMULACIÓN DEMO · Correo real de verificación (sin impacto en registros contables reales)
           </div>`
        : ''
    }
    <div style="background:#0f3a25;color:#ffffff;padding:18px 20px;">
      <div style="font-size:11px;letter-spacing:0.06em;text-transform:uppercase;opacity:0.85;">CORE-TEC SpA · ${isDemo ? 'Envío Real · Modo Test' : 'Envío Automático'}</div>
      <h2 style="margin:4px 0 0;font-size:18px;line-height:1.3;">${escapeHtml(title)}</h2>
      <div style="margin-top:8px;display:inline-block;padding:3px 10px;border-radius:999px;background:rgba(255,255,255,0.16);font-size:12px;font-weight:700;">
        ID ${escapeHtml(idRendicion)}
      </div>
    </div>
    <div style="padding:18px 20px;">
      <table width="100%" cellpadding="5" cellspacing="0" style="font-size:13px;border-collapse:collapse;">
        <tr><td style="color:#6b7280;width:165px;">Trabajador:</td><td><strong>${escapeHtml(
          nombreTrabajador || correoTrabajador
        )}</strong> (${escapeHtml(correoTrabajador)})</td></tr>
        ${
          resumen.workerRut
            ? `<tr><td style="color:#6b7280;">RUT / Cargo:</td><td>${escapeHtml(
                [resumen.workerRut, resumen.workerRole].filter(Boolean).join(' · ')
              )}</td></tr>`
            : ''
        }
        <tr><td style="color:#6b7280;">Proyecto:</td><td><strong>${escapeHtml(
          proyecto || 'General'
        )}</strong></td></tr>
        ${
          isAdvance
            ? `<tr><td style="color:#6b7280;">Monto solicitado:</td><td><strong style="color:#0f3a25;font-size:15px;">${escapeHtml(
                formatClp(resumen.amount || resumen.totalAmount)
              )}</strong></td></tr>
               <tr><td style="color:#6b7280;">Motivo:</td><td>${escapeHtml(resumen.reason || '')}</td></tr>`
            : `<tr><td style="color:#6b7280;">Período / Fecha:</td><td>${escapeHtml(
                [resumen.periodFrom, resumen.periodTo].filter(Boolean).join(' → ') ||
                  resumen.submissionDate ||
                  ''
              )}</td></tr>
               <tr><td style="color:#6b7280;">Total rendido:</td><td><strong style="color:#0f3a25;font-size:15px;">${escapeHtml(
                 formatClp(resumen.totalAmount)
               )}</strong> (${Number(resumen.itemCount) || items.length} doc.)</td></tr>
               <tr><td style="color:#6b7280;">Anticipo / Saldo:</td><td>${escapeHtml(
                 formatClp(resumen.advanceAmount)
               )} · ${escapeHtml(resumen.differenceLabel || 'Diferencia')}: <strong>${escapeHtml(
                 formatClp(Math.abs(Number(resumen.differenceAmount) || 0))
               )}</strong></td></tr>`
        }
      </table>
      ${
        customMessage
          ? `<div style="margin-top:14px;padding:10px 12px;background:#f8fafc;border-left:3px solid #397a50;font-size:12.5px;white-space:pre-line;">${escapeHtml(
              customMessage
            )}</div>`
          : ''
      }
      ${itemsRowsHtml}
      ${linksSectionHtml}
      <p style="margin:20px 0 0;font-size:11.5px;color:#6b7280;">
        Enviado automáticamente desde Avance WTG con copia CC al remitente (${escapeHtml(correoTrabajador)}).
      </p>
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

    let excelResolved;
    let fotosResolved = [];
    try {
      excelResolved = await resolveBinaryDescriptor(body.excel, bucket);
      if (!excelResolved || !excelResolved.buffer) {
        return res.status(400).json({
          ok: false,
          error: 'Falta el archivo Excel (.xlsx) para realizar el envío.',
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

    const totalPhotoBytes = fotosResolved.reduce((acc, f) => acc + (f.sizeBytes || 0), 0);
    const totalBytes = excelResolved.sizeBytes + totalPhotoBytes;

    const attachments = [
      {
        filename: excelResolved.fileName,
        content: excelResolved.buffer,
      },
    ];
    let attachmentMode = 'DIRECT_ATTACHMENTS';
    const storagePhotoLinks = [];

    if (totalBytes < RESEND_ATTACHMENT_LIMIT_BYTES) {
      for (const ph of fotosResolved) {
        if (ph.buffer) {
          attachments.push({
            filename: ph.fileName,
            content: ph.buffer,
          });
        } else if (ph.downloadUrl) {
          storagePhotoLinks.push({ fileName: ph.fileName, url: ph.downloadUrl });
        }
      }
      if (storagePhotoLinks.length > 0) {
        attachmentMode = 'STORAGE_LINKS';
      }
    } else {
      attachmentMode = 'STORAGE_LINKS';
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
      isDemo,
      correoTrabajador,
    });
    const html = buildHtmlEmail({
      idRendicion,
      docType,
      advanceStage,
      isDemo,
      nombreTrabajador: body.nombreTrabajador || decodedToken.name || correoTrabajador,
      correoTrabajador,
      proyecto: body.proyecto || '',
      resumen: body.resumen || {},
      attachmentMode,
      storagePhotoLinks,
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
handler.normalizeEmailList = normalizeEmailList;

module.exports = handler;
