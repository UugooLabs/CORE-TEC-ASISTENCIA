const test = require('node:test');
const assert = require('node:assert/strict');
const handlerModule = require('./send-rendicion.js');

const { createSendRendicionHandler, RESEND_ATTACHMENT_LIMIT_BYTES } = handlerModule;

function createMockRes() {
  return {
    statusCode: 200,
    headers: {},
    body: null,
    setHeader(k, v) {
      this.headers[k] = v;
    },
    status(code) {
      this.statusCode = code;
      return this;
    },
    json(payload) {
      this.body = payload;
      return this;
    },
    end() {
      return this;
    },
  };
}

function createMemoryFirestore(initialDocs = {}) {
  const store = new Map(Object.entries(initialDocs));
  const docApi = (key) => ({
    async get() {
      if (!store.has(key)) return { exists: false, data: () => undefined };
      return { exists: true, data: () => store.get(key) };
    },
    async set(data, opts) {
      const prev = opts?.merge && store.has(key) ? store.get(key) : {};
      store.set(key, { ...prev, ...data });
    },
    async update(data) {
      const prev = store.get(key) || {};
      store.set(key, { ...prev, ...data });
    },
    collection(sub) {
      return {
        doc: (subId) => docApi(`${key}/${sub}/${subId}`),
      };
    },
  });
  return {
    store,
    collection(name) {
      return {
        doc: (id) => docApi(`${name}/${id}`),
      };
    },
  };
}

test('Rejects unauthenticated request without Bearer token', async () => {
  const h = createSendRendicionHandler({
    getAdminServices: () => ({ db: createMemoryFirestore(), auth: {}, bucket: null }),
  });
  const res = createMockRes();
  await h({ method: 'POST', headers: {}, body: {} }, res);
  assert.equal(res.statusCode, 401);
  assert.equal(res.body.ok, false);
});

test('Returns 200 OK idempotently when idRendicion already ENVIADO without calling Resend', async () => {
  const db = createMemoryFirestore({
    'rendiciones_envios/REND-20261220-AB12': {
      idRendicion: 'REND-20261220-AB12',
      estado: 'ENVIADO',
      resendEmailId: 're_prev_999',
      fechaEnvio: '2026-12-20T18:00:00.000Z',
      fechaEnvioMillis: 1797789600000,
    },
  });
  let resendCalls = 0;
  const h = createSendRendicionHandler({
    resendApiKey: 're_test',
    resendFrom: 'Rendiciones <noreply@core-tec.cl>',
    serverTimestamp: () => 'SERVER_TS',
    getAdminServices: () => ({
      db,
      auth: { verifyIdToken: async () => ({ uid: 'u1', email: 'tec@core-tec.cl', email_verified: true }) },
      bucket: null,
    }),
    createResendClient: () => ({
      emails: {
        send: async () => {
          resendCalls += 1;
          return { data: { id: 'should_not_run' } };
        },
      },
    }),
  });

  const res = createMockRes();
  await h(
    {
      method: 'POST',
      headers: { authorization: 'Bearer valid_tok' },
      body: {
        idRendicion: 'REND-20261220-AB12',
        correoDestino: 'finanzas@core-tec.cl',
        correoTrabajador: 'tec@core-tec.cl',
      },
    },
    res
  );

  assert.equal(res.statusCode, 200);
  assert.equal(res.body.idempotentHit, true);
  assert.equal(res.body.resendEmailId, 're_prev_999');
  assert.equal(resendCalls, 0);
});

test('Sends email with CC worker, attachments under 18MB, and updates Firestore + Advance state', async () => {
  const db = createMemoryFirestore({
    'expenseAdvances/adv_101': {
      status: 'APROBADA_SUPERVISOR_POR_ENVIAR',
      financeHeadEmail: 'eyubith.solano@core-tec.cl',
    },
  });
  let capturedSend = null;
  const h = createSendRendicionHandler({
    resendApiKey: 're_test',
    resendFrom: 'Rendiciones <noreply@core-tec.cl>',
    serverTimestamp: () => 'SERVER_TS',
    getAdminServices: () => ({
      db,
      auth: { verifyIdToken: async () => ({ uid: 'sup1', email: 'sup@core-tec.cl', email_verified: true }) },
      bucket: null,
    }),
    createResendClient: () => ({
      emails: {
        send: async (payload) => {
          capturedSend = payload;
          return { data: { id: 're_ok_123' } };
        },
      },
    }),
  });

  const res = createMockRes();
  await h(
    {
      method: 'POST',
      headers: { authorization: 'Bearer valid_tok' },
      body: {
        idRendicion: 'ANT-20261220-Z999',
        docType: 'ANTICIPO',
        advanceStage: 'finance',
        sourceRecordId: 'adv_101',
        correoDestino: 'eyubith.solano@core-tec.cl',
        correoTrabajador: 'sup@core-tec.cl',
        nombreTrabajador: 'Juan Pérez',
        proyecto: 'Cururos',
        resumen: { amount: 150000, reason: 'Peajes y combustible' },
        excel: {
          fileName: 'Anticipo_Juan.xlsx',
          contentBase64: Buffer.from('PK_FAKE_XLSX').toString('base64'),
        },
        fotos: [],
      },
    },
    res
  );

  assert.equal(res.statusCode, 200);
  assert.equal(res.body.ok, true);
  assert.equal(res.body.resendEmailId, 're_ok_123');
  assert.deepEqual(capturedSend.to, ['eyubith.solano@core-tec.cl']);
  assert.deepEqual(capturedSend.cc, ['sup@core-tec.cl']);
  assert.equal(capturedSend.replyTo, 'sup@core-tec.cl');
  assert.equal(capturedSend.attachments.length, 1);
  assert.equal(db.store.get('rendiciones_envios/ANT-20261220-Z999').estado, 'ENVIADO');
  assert.equal(db.store.get('expenseAdvances/adv_101').status, 'ENVIADA_A_FINANZAS');
});

test('Switches to STORAGE_LINKS HTML mode when total attachments >= 18MB', async () => {
  const db = createMemoryFirestore();
  let capturedSend = null;
  const bigBuf = Buffer.alloc(RESEND_ATTACHMENT_LIMIT_BYTES + 1024, 65);
  const h = createSendRendicionHandler({
    resendApiKey: 're_test',
    resendFrom: 'Rendiciones <noreply@core-tec.cl>',
    serverTimestamp: () => 'SERVER_TS',
    getAdminServices: () => ({
      db,
      auth: { verifyIdToken: async () => ({ uid: 'u1', email: 'tec@core-tec.cl', email_verified: true }) },
      bucket: {
        file: () => ({
          download: async () => [bigBuf],
        }),
      },
    }),
    createResendClient: () => ({
      emails: {
        send: async (payload) => {
          capturedSend = payload;
          return { data: { id: 're_links_456' } };
        },
      },
    }),
  });

  const res = createMockRes();
  await h(
    {
      method: 'POST',
      headers: { authorization: 'Bearer valid_tok' },
      body: {
        idRendicion: 'REND-20261220-BIG1',
        docType: 'RENDICION',
        correoDestino: 'contabilidad@core-tec.cl',
        correoTrabajador: 'tec@core-tec.cl',
        nombreTrabajador: 'Carlos',
        proyecto: 'San Pedro II',
        excel: {
          fileName: 'Rendicion_Carlos.xlsx',
          contentBase64: Buffer.from('EXCEL_SMALL').toString('base64'),
        },
        fotos: [
          {
            fileName: 'Comprobante_N1.jpg',
            storagePath: 'expenseDispatches/u1/REND-20261220-BIG1/Comprobante_N1.jpg',
            downloadUrl: 'https://storage.example/foto1.jpg',
            sizeBytes: bigBuf.length,
          },
        ],
      },
    },
    res
  );

  assert.equal(res.statusCode, 200);
  assert.equal(res.body.attachmentMode, 'STORAGE_LINKS');
  assert.equal(capturedSend.attachments.length, 1);
  assert.match(capturedSend.html, /https:\/\/storage\.example\/foto1\.jpg/);
});

test('Demo Mode (TEST- prefix / isDemo:true) prefixes [PRUEBA DEMO], adds amber banner, and skips mutating production Firestore records', async () => {
  const db = createMemoryFirestore({
    'expenseAdvances/demo_adv_1': {
      status: 'APROBADA_SUPERVISOR_POR_ENVIAR',
    },
    'expenseReports/demo_rep_1': {
      status: 'BORRADOR',
    },
  });
  let capturedSend = null;
  const h = createSendRendicionHandler({
    resendApiKey: 're_test',
    resendFrom: 'CORE-TEC Rendiciones <rendiciones@wind-farm-core-tec.cl>',
    serverTimestamp: () => 'SERVER_TS',
    getAdminServices: () => ({
      db,
      auth: { verifyIdToken: async () => ({ uid: 'plat1', email: 'platinum@core-tec.cl', email_verified: true }) },
      bucket: null,
    }),
    createResendClient: () => ({
      emails: {
        send: async (payload) => {
          capturedSend = payload;
          return { data: { id: 're_demo_777' } };
        },
      },
    }),
  });

  const res = createMockRes();
  await h(
    {
      method: 'POST',
      headers: { authorization: 'Bearer valid_tok' },
      body: {
        idRendicion: 'TEST-ANT-20261223-ABCD',
        docType: 'ANTICIPO',
        advanceStage: 'finance',
        sourceRecordId: 'demo_adv_1',
        isDemo: true,
        correoDestino: 'platinum@core-tec.cl',
        correoTrabajador: 'platinum@core-tec.cl',
        nombreTrabajador: 'Admin Platinum',
        proyecto: 'Cururos (Demo)',
        excel: {
          fileName: 'DEMO_Solicitud_Anticipo.xlsx',
          contentBase64: Buffer.from('PK_DEMO_XLSX').toString('base64'),
        },
        fotos: [],
      },
    },
    res
  );

  assert.equal(res.statusCode, 200);
  assert.equal(res.body.ok, true);
  assert.equal(res.body.isDemo, true);
  assert.equal(res.body.resendEmailId, 're_demo_777');
  assert.ok(Number(res.body.totalDecodedBytes) > 0);
  assert.ok(capturedSend.subject.startsWith('[PRUEBA DEMO]'));
  assert.match(capturedSend.html, /MODO TEST \/ SIMULACIÓN DEMO/);
  // CC deduplication when destination and worker email are identical
  assert.deepEqual(capturedSend.to, ['platinum@core-tec.cl']);
  assert.equal(capturedSend.cc, undefined);
  // Logged in rendiciones_envios with isDemo:true
  const auditDoc = db.store.get('rendiciones_envios/TEST-ANT-20261223-ABCD');
  assert.equal(auditDoc.estado, 'ENVIADO');
  assert.equal(auditDoc.isDemo, true);
  // Production expenseAdvances was NOT mutated
  assert.equal(db.store.get('expenseAdvances/demo_adv_1').status, 'APROBADA_SUPERVISOR_POR_ENVIAR');
});

test('Renders real amounts, period, advance, difference, and items in Demo and Real RENDICION emails (canonical English & Spanish alias resumen)', async () => {
  const sendAndCaptureHtml = async (idRendicion, docType, resumen) => {
    const db = createMemoryFirestore();
    let captured = null;
    const h = createSendRendicionHandler({
      resendApiKey: 're_test',
      resendFrom: 'CORE-TEC Rendiciones <rendiciones@wind-farm-core-tec.cl>',
      serverTimestamp: () => 'SERVER_TS',
      getAdminServices: () => ({
        db,
        auth: { verifyIdToken: async () => ({ uid: 'plat1', email: 'platinum@core-tec.cl', email_verified: true }) },
        bucket: null,
      }),
      createResendClient: () => ({
        emails: {
          send: async (payload) => {
            captured = payload;
            return { data: { id: 're_amt_1' } };
          },
        },
      }),
    });
    const res = createMockRes();
    await h(
      {
        method: 'POST',
        headers: { authorization: 'Bearer valid_tok' },
        body: {
          idRendicion,
          docType,
          isDemo: true,
          correoDestino: 'platinum@core-tec.cl',
          correoTrabajador: 'platinum@core-tec.cl',
          nombreTrabajador: 'Victor Hugo',
          proyecto: 'Cururos Polipasto 2026',
          resumen,
          excel: {
            fileName: 'Demo.xlsx',
            contentBase64: Buffer.from('PK_DEMO').toString('base64'),
          },
          fotos: [],
        },
      },
      res
    );
    assert.equal(res.statusCode, 200);
    return captured.html;
  };

  // 1. Canonical English resumen
  const htmlCanonical = await sendAndCaptureHtml('TEST-REND-20261224-ENG1', 'RENDICION', {
    totalAmount: 110000,
    itemCount: 2,
    advanceAmount: 150000,
    differenceAmount: 40000,
    differenceLabel: 'Saldo a favor empresa / billetera',
    periodFrom: '2026-12-20',
    periodTo: '2026-12-24',
    customMessage: 'Adjunto rendición aprobada con 3 firmas.',
    items: [
      { itemNumber: 1, date: '2026-12-20', provider: 'Copec', documentType: 'Boleta', amount: 65000 },
      { itemNumber: 2, date: '2026-12-24', provider: 'Restaurant Ruta 5', documentType: 'Boleta', amount: 45000 },
    ],
  });
  assert.match(htmlCanonical, /\$110\.000/);
  assert.match(htmlCanonical, /2 doc\./);
  assert.match(htmlCanonical, /\$150\.000/);
  assert.match(htmlCanonical, /\$40\.000/);
  assert.match(htmlCanonical, /2026-12-20/);
  assert.match(htmlCanonical, /2026-12-24/);
  assert.match(htmlCanonical, /Copec/);
  assert.match(htmlCanonical, /Adjunto rendición aprobada con 3 firmas\./);
  assert.doesNotMatch(htmlCanonical, /\$0 \(0 doc\.\)/);

  // 2. Legacy Spanish resumen aliases (defensive compatibility)
  const htmlSpanish = await sendAndCaptureHtml('TEST-REND-20261224-ESP1', 'RENDICION', {
    montoTotal: 110000,
    cantidadDocumentos: 2,
    anticipoAplicado: 150000,
    detalle: 'Rendición demo con alias en español',
    items: [
      { itemNumber: 1, date: '2026-12-21', provider: 'Shell', documentType: 'Factura', amount: 110000 },
    ],
  });
  assert.match(htmlSpanish, /\$110\.000/);
  assert.match(htmlSpanish, /2 doc\./);
  assert.match(htmlSpanish, /\$150\.000/);
  assert.match(htmlSpanish, /2026-12-21/);
  assert.match(htmlSpanish, /Rendición demo con alias en español/);

  // 3. ANTICIPO with Spanish montoTotal / motivo / fechaSolicitud aliases
  const htmlAdvSpanish = await sendAndCaptureHtml('TEST-ANT-20261224-ESP1', 'ANTICIPO', {
    montoTotal: 250000,
    motivo: 'Viáticos terreno Cururos',
    fechaSolicitud: '2026-12-24',
  });
  assert.match(htmlAdvSpanish, /\$250\.000/);
  assert.match(htmlAdvSpanish, /Viáticos terreno Cururos/);
  assert.match(htmlAdvSpanish, /2026-12-24/);
});

test('Renders CORE-TEC ADM-FO-04 v02 green header and correlative rendicionNumber badge & row when present', async () => {
  const db = createMemoryFirestore();
  let captured = null;
  const h = createSendRendicionHandler({
    resendApiKey: 're_test',
    resendFrom: 'CORE-TEC Rendiciones <rendiciones@wind-farm-core-tec.cl>',
    serverTimestamp: () => 'SERVER_TS',
    getAdminServices: () => ({
      db,
      auth: { verifyIdToken: async () => ({ uid: 'acc1', email: 'jocelyn.nunez@core-tec.cl', email_verified: true }) },
      bucket: null,
    }),
    createResendClient: () => ({
      emails: {
        send: async (payload) => {
          captured = payload;
          return { data: { id: 're_ren_001' } };
        },
      },
    }),
  });
  const res = createMockRes();
  await h(
    {
      method: 'POST',
      headers: { authorization: 'Bearer valid_tok' },
      body: {
        idRendicion: 'REND-20261224-RN01',
        docType: 'RENDICION',
        correoDestino: 'jocelyn.nunez@core-tec.cl',
        correoTrabajador: 'ana@core-tec.cl',
        nombreTrabajador: 'Ana Muñoz',
        proyecto: 'Parque Cururos',
        resumen: {
          rendicionNumber: 'REN-2026-001',
          totalAmount: 45000,
          itemCount: 1,
          advanceAmount: 100000,
          differenceAmount: -55000,
        },
        excel: {
          fileName: 'ADM-FO-04_REN-2026-001_Ana.xlsx',
          contentBase64: Buffer.from('PK_V02').toString('base64'),
        },
        fotos: [],
      },
    },
    res
  );
  assert.equal(res.statusCode, 200);
  assert.match(captured.html, /#2E6B3E/);
  assert.match(captured.html, /ADM-FO-04 v02/);
  assert.match(captured.html, /N° REN-2026-001/);
  assert.match(captured.html, /N° de rendición:/);
});

test('Supports PDF-only package (pdfs array without excel), renders D.J. badge, and preserves primary PDFs directly when >= 18MB', async () => {
  const db = createMemoryFirestore();
  let captured = null;
  const hugeDocsSize = RESEND_ATTACHMENT_LIMIT_BYTES + 2048;
  const h = createSendRendicionHandler({
    resendApiKey: 're_test',
    resendFrom: 'CORE-TEC Rendiciones <rendiciones@wind-farm-core-tec.cl>',
    serverTimestamp: () => 'SERVER_TS',
    getAdminServices: () => ({
      db,
      auth: { verifyIdToken: async () => ({ uid: 'acc1', email: 'contabilidad@core-tec.cl', email_verified: true }) },
      bucket: null,
    }),
    createResendClient: () => ({
      emails: {
        send: async (payload) => {
          captured = payload;
          return { data: { id: 're_pdf_pack_1' } };
        },
      },
    }),
  });

  const res = createMockRes();
  await h(
    {
      method: 'POST',
      headers: { authorization: 'Bearer valid_tok' },
      body: {
        idRendicion: 'REND-20261224-PDF1',
        docType: 'RENDICION',
        rendicionStage: 'accounting_archive',
        correoDestino: 'contabilidad@core-tec.cl',
        correoTrabajador: 'ana@core-tec.cl',
        nombreTrabajador: 'Ana Muñoz',
        proyecto: 'Cururos',
        resumen: {
          rendicionNumber: 'REN-2026-005',
          totalAmount: 55000,
          itemCount: 1,
          advanceAmount: 40000,
          items: [
            {
              itemNumber: 1,
              date: '2026-12-24',
              provider: 'Peaje Troncal',
              documentType: 'Sin boleta',
              isSwornDeclaration: true,
              amount: 55000,
            },
          ],
        },
        pdfs: [
          {
            fileName: 'Rendicion_Ana_2026-12_firmas.pdf',
            contentBase64: Buffer.from('%PDF-1.4-FIRMAS').toString('base64'),
            sizeBytes: 15,
          },
          {
            fileName: 'Rendicion_Ana_2026-12_reembolso.pdf',
            contentBase64: Buffer.from('%PDF-1.4-REEMBOLSO').toString('base64'),
            sizeBytes: 18,
          },
          {
            fileName: 'Rendicion_Ana_2026-12_documentos.pdf',
            downloadUrl: 'https://storage.example/Rendicion_Ana_2026-12_documentos.pdf',
            sizeBytes: hugeDocsSize,
          },
        ],
        fotos: [],
      },
    },
    res
  );

  assert.equal(res.statusCode, 200);
  assert.equal(res.body.attachmentMode, 'STORAGE_LINKS');
  assert.match(captured.subject, /REN-2026-005/);
  assert.match(captured.subject, /Archivo y cierre/);
  assert.equal(captured.attachments.length, 2);
  assert.equal(captured.attachments[0].filename, 'Rendicion_Ana_2026-12_firmas.pdf');
  assert.equal(captured.attachments[1].filename, 'Rendicion_Ana_2026-12_reembolso.pdf');
  assert.match(captured.html, /Sin boleta · D\.J\./);
  assert.match(captured.html, /https:\/\/storage\.example\/Rendicion_Ana_2026-12_documentos\.pdf/);
});




