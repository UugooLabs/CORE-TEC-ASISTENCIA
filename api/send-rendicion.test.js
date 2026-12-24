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

