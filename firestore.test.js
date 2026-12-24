const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_wtg_123";
const ALICE_EMAIL = "alice@example.com";
const BOB_UID = "bob_wtg_456";
const BOB_EMAIL = "bob@example.com";
const CAROL_UID = "carol_wtg_789";
const CAROL_EMAIL = "carol@example.com";
const DAVE_UID = "dave_wtg_999";
const DAVE_EMAIL = "dave@example.com";

const SUP_UID = "sup_wtg_555";
const SUP_EMAIL = "sup@example.com";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

function validSharedProjectPayload(
  ownerUid,
  ownerEmail,
  memberEmails = [ownerEmail],
  editorEmails = [ownerEmail],
  adminEmails = [ownerEmail],
  ts = new Date(Date.now() - 1000),
  supervisorEmails = [],
  adminTiers = { [ownerEmail]: "PLATINUM" },
  bodegueroEmails = []
) {
  return {
    ownerId: ownerUid,
    ownerEmail,
    name: "San Pedro II - Reparación",
    siteName: "Sector Sur",
    code: "PRJ-042",
    projectType: "REPARACION",
    totalTasks: 0,
    completedTasks: 0,
    partialTasks: 0,
    totalSteps: 0,
    completedSteps: 0,
    progressPercent: 0.0,
    memberEmails,
    editorEmails,
    bodegueroEmails,
    supervisorEmails,
    adminEmails,
    adminTiers,
    memberProfiles: [
      { email: ownerEmail, displayName: "Alice", photoUrl: "", role: "OWNER" },
    ],
    deleted: false,
    deletedAtMillis: 0,
    deletedByEmail: "",
    createdAt: ts,
    updatedAt: ts,
  };
}

function validSharedTaskPayload(
  ownerUid,
  projectId,
  memberEmails,
  editorEmails,
  adminEmails,
  ts = new Date(Date.now() - 1000)
) {
  return {
    ownerId: ownerUid,
    projectId,
    memberEmails,
    editorEmails,
    adminEmails,
    title: "WTG 01 · Pala A",
    subtitle: "",
    sortOrder: 0,
    progressPercent: 0,
    stages: [
      { stageId: "s1", name: "Lijado", completed: false },
      { stageId: "s2", name: "Gelcoat", completed: false },
    ],
    firstPartDate: "",
    secondPartDate: "",
    hoistResult: "",
    observation: "",
    deleted: false,
    deletedAtMillis: 0,
    deletedByEmail: "",
    createdAt: ts,
    updatedAt: ts,
  };
}

test("Unauthenticated user cannot read or write shared projects or backups", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("projects").where("memberEmails", "array-contains", ALICE_EMAIL).get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("backups").get());
});

test("4-tier roles: only Platinum creates/deletes projects/tasks/stages; Gold & Editor mark progress/obs without adding/removing stages; Viewer is read-only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const created = new Date(Date.now() - 10000);

  const members = [ALICE_EMAIL, BOB_EMAIL, CAROL_EMAIL, DAVE_EMAIL];
  const editors = [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL];
  const admins = [ALICE_EMAIL, DAVE_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [DAVE_EMAIL]: "NORMAL" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_1").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, created, [], adminTiers)
    )
  );

  // Filtered query succeeds for viewer Carol; unfiltered query fails
  await assertSucceeds(
    carolDb.collection("projects").where("memberEmails", "array-contains", CAROL_EMAIL).get()
  );
  await assertFails(carolDb.collection("projects").get());

  // Non-Platinum (Editor Bob and Gold Admin Dave) CANNOT create tasks
  await assertFails(
    bobDb.collection("projects").doc("proj_1").collection("tasks").doc("task_1").set(
      validSharedTaskPayload(ALICE_UID, "proj_1", members, editors, admins, created)
    )
  );
  await assertFails(
    daveDb.collection("projects").doc("proj_1").collection("tasks").doc("task_1").set(
      validSharedTaskPayload(ALICE_UID, "proj_1", members, editors, admins, created)
    )
  );

  // Platinum Alice CAN create task
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_1").collection("tasks").doc("task_1").set(
      validSharedTaskPayload(ALICE_UID, "proj_1", members, editors, admins, created)
    )
  );

  // Editor Bob and Gold Admin Dave CAN toggle progress on existing stages without changing stage count
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_1").collection("tasks").doc("task_1").update({
      stages: [
        { stageId: "s1", name: "Lijado", completed: true, completedDate: "04/12/2026" },
        { stageId: "s2", name: "Gelcoat", completed: false, completedDate: "" },
      ],
      progressPercent: 50,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    daveDb.collection("projects").doc("proj_1").collection("tasks").doc("task_1").update({
      observation: "Revisado por Admin Gold",
      updatedAt: new Date(Date.now() - 950),
    })
  );

  // Editor Bob and Gold Admin Dave CANNOT add or remove stages or soft-delete the task
  await assertFails(
    bobDb.collection("projects").doc("proj_1").collection("tasks").doc("task_1").update({
      stages: [
        { stageId: "s1", name: "Lijado", completed: true, completedDate: "04/12/2026" },
        { stageId: "s2", name: "Gelcoat", completed: false, completedDate: "" },
        { stageId: "s3", name: "Sellado", completed: false },
      ],
      progressPercent: 33,
      updatedAt: new Date(Date.now() - 900),
    })
  );
  await assertFails(
    daveDb.collection("projects").doc("proj_1").collection("tasks").doc("task_1").update({
      stages: [{ stageId: "s1", name: "Lijado", completed: true }],
      progressPercent: 100,
      updatedAt: new Date(Date.now() - 900),
    })
  );
  await assertFails(
    daveDb.collection("projects").doc("proj_1").collection("tasks").doc("task_1").update({
      deleted: true,
      deletedAtMillis: Date.now(),
      deletedByEmail: DAVE_EMAIL,
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // Platinum Alice CAN add & remove stages and soft-delete the task
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_1").collection("tasks").doc("task_1").update({
      stages: [{ stageId: "s1", name: "Lijado", completed: true }],
      progressPercent: 100,
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Viewer Carol CANNOT create or edit tasks
  await assertFails(
    carolDb.collection("projects").doc("proj_1").collection("tasks").doc("task_2").set(
      validSharedTaskPayload(ALICE_UID, "proj_1", members, editors, admins, created)
    )
  );
  await assertFails(
    carolDb.collection("projects").doc("proj_1").collection("tasks").doc("task_1").update({
      observation: "No autorizado",
      updatedAt: new Date(Date.now() - 700),
    })
  );

  // Gold Admin Dave CAN rename project/code, but CANNOT soft-delete project; Platinum Alice CAN soft-delete project
  await assertSucceeds(
    daveDb.collection("projects").doc("proj_1").update({
      code: "PRJ-099",
      updatedAt: new Date(Date.now() - 650),
    })
  );
  await assertFails(
    daveDb.collection("projects").doc("proj_1").update({
      deleted: true,
      deletedAtMillis: Date.now(),
      deletedByEmail: DAVE_EMAIL,
      updatedAt: new Date(Date.now() - 600),
    })
  );
  await assertFails(
    bobDb.collection("projects").doc("proj_1").update({
      deleted: true,
      updatedAt: new Date(Date.now() - 600),
    })
  );
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_1").update({
      deleted: true,
      deletedAtMillis: Date.now(),
      deletedByEmail: ALICE_EMAIL,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Project member can check non-existent doc, mark group attendance for teammates, and manage preset crews", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, BOB_EMAIL, CAROL_EMAIL];
  const editors = [ALICE_EMAIL, BOB_EMAIL];
  const admins = [ALICE_EMAIL];

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_att").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts)
    )
  );

  // Carol marks attendance for Bob (group check-in)
  const bobAttRef = carolDb.collection("projects").doc("proj_att").collection("attendance").doc("bob_at_example_com_2026-12-03");
  await assertSucceeds(bobAttRef.get());
  await assertSucceeds(
    bobAttRef.set({
      ownerId: ALICE_UID,
      userId: "member_bob_at_example_com",
      userEmail: BOB_EMAIL,
      userName: "Bob",
      markedByEmail: CAROL_EMAIL,
      markedByName: "Carol",
      markedAtMillis: Date.now(),
      projectId: "proj_att",
      projectName: "San Pedro II - Reparación",
      workType: "BODEGA",
      memberEmails: members,
      editorEmails: editors,
      adminEmails: admins,
      dateKey: "2026-12-03",
      displayDate: "03/12/2026",
      monthKey: "2026-12",
      entryTime: "07:30",
      exitTime: "",
      entryLat: -42.478912,
      entryLon: -73.764123,
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bob can later mark his own exit, 1h lunch break, GPS coordinates, NORMAL modality, and holiday flag on BODEGA
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_att").collection("attendance").doc("bob_at_example_com_2026-12-03").update({
      lunchTime: "13:00",
      exitTime: "16:30",
      modality: "NORMAL",
      entryLat: -42.4791,
      exitLat: -42.4791,
      exitLon: -73.7652,
      holiday: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // STANDBY is rejected on BODEGA, allowed ONLY on PROYECTO
  await assertFails(
    bobDb.collection("projects").doc("proj_att").collection("attendance").doc("bob_at_example_com_2026-12-03").update({
      modality: "STANDBY",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  const bobProjAttRef = bobDb.collection("projects").doc("proj_att").collection("attendance").doc("bob_at_example_com_2026-12-05");
  await assertSucceeds(
    bobProjAttRef.set({
      ownerId: ALICE_UID,
      userId: BOB_UID,
      userEmail: BOB_EMAIL,
      userName: "Bob",
      markedByEmail: BOB_EMAIL,
      projectId: "proj_att",
      projectName: "San Pedro II - Reparación",
      projectCode: "PRJ-042",
      workType: "PROYECTO",
      modality: "STANDBY",
      memberEmails: members,
      editorEmails: editors,
      adminEmails: admins,
      dateKey: "2026-12-05",
      displayDate: "05/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      exitTime: "17:00",
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Carol can record VIAJE (003) with NORMAL modality
  const viajeRef = carolDb.collection("projects").doc("proj_att").collection("attendance").doc("carol_at_example_com_2026-12-04");
  await assertSucceeds(
    viajeRef.set({
      ownerId: ALICE_UID,
      userId: "member_carol_at_example_com",
      userEmail: CAROL_EMAIL,
      userName: "Carol",
      markedByEmail: CAROL_EMAIL,
      projectId: "proj_att",
      projectName: "Viaje",
      projectCode: "003",
      workType: "VIAJE",
      modality: "NORMAL",
      memberEmails: members,
      editorEmails: editors,
      adminEmails: admins,
      dateKey: "2026-12-04",
      displayDate: "04/12/2026",
      monthKey: "2026-12",
      entryTime: "07:00",
      lunchTime: "12:30",
      exitTime: "18:00",
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Reject invalid modality, malformed lunchTime, or unsupported workType
  await assertFails(
    viajeRef.update({
      modality: "INVALIDA",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    viajeRef.update({
      lunchTime: "99:99",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    viajeRef.update({
      workType: "DESCONOCIDO",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Member can create preset crew
  await assertSucceeds(
    carolDb.collection("projects").doc("proj_att").collection("crews").doc("crew_1").set({
      ownerId: ALICE_UID,
      projectId: "proj_att",
      name: "Cuadrilla Norte",
      memberEmails: members,
      editorEmails: editors,
      adminEmails: admins,
      members: [
        { email: ALICE_EMAIL, displayName: "Alice" },
        { email: BOB_EMAIL, displayName: "Bob" },
      ],
      createdByEmail: CAROL_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Project member can migrate/delete a legacy name-only attendance record (no '@' in userEmail)
  const legacyRef = carolDb.collection("projects").doc("proj_att").collection("attendance").doc("juan_perez_2026-12-02");
  await assertSucceeds(
    legacyRef.set({
      ownerId: ALICE_UID,
      userId: "member_juan_perez",
      userEmail: "juan perez",
      userName: "Juan Perez",
      markedByEmail: CAROL_EMAIL,
      projectId: "proj_att",
      projectName: "San Pedro II - Reparación",
      memberEmails: members,
      editorEmails: editors,
      adminEmails: admins,
      dateKey: "2026-12-02",
      displayDate: "02/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      exitTime: "16:00",
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(legacyRef.delete());

  // Project member (even Viewer Carol) can update shared crewRoster so everyone sees added teammates
  await assertSucceeds(
    carolDb.collection("projects").doc("proj_att").update({
      crewRoster: [{ email: "carlos", displayName: "Carlos" }],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Editor (Técnico) Bob can update per-project overtimePolicy with clock windows and Sat/Sun 50%; Viewer (Invitado) Carol cannot
  const policyPayload = {
    useDailySchedule: true,
    weeklyStandardHours: 45,
    monMinutes: 600,
    tueMinutes: 600,
    wedMinutes: 600,
    thuMinutes: 600,
    friMinutes: 300,
    satMinutes: 0,
    sunMinutes: 0,
    monWindow: "08:00-18:00",
    tueWindow: "08:00-18:00",
    wedWindow: "08:00-18:00",
    thuWindow: "08:00-18:00",
    friWindow: "08:00-13:00",
    saturday50: true,
    sunday50: true,
    saturday100: false,
    sunday100: false,
    holiday100: true,
  };
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_att").update({
      overtimePolicy: policyPayload,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    carolDb.collection("projects").doc("proj_att").update({
      overtimePolicy: { ...policyPayload, weeklyStandardHours: 40 },
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("WorkerProfiles: only Administrativo can create/edit/delete fichas; Técnico & Invitado only read their own ficha", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, BOB_EMAIL, CAROL_EMAIL];
  const editors = [ALICE_EMAIL, BOB_EMAIL];
  const admins = [ALICE_EMAIL];

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_wp").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts)
    )
  );

  const bobFicha = {
    ownerId: ALICE_UID,
    sourceProjectId: "proj_wp",
    adminEmails: admins,
    email: BOB_EMAIL,
    displayName: "Bob Técnico",
    photoUrl: "https://example.com/bob.jpg",
    role: "EDITOR",
    irataLevel: "IRATA L2",
    irataRenewalDate: "15/08/2027",
    gwoCert: "GWO BST & ART",
    gwoRenewalDate: "20/11/2027",
    driverLicense: "Clase B",
    notes: "Técnico en terreno",
    createdAt: ts,
    updatedAt: ts,
  };

  // Técnico Bob cannot create a WorkerProfile even on a project he belongs to
  await assertFails(
    bobDb.collection("workerProfiles").doc("wp_bob").set({
      ...bobFicha,
      ownerId: BOB_UID,
      adminEmails: [BOB_EMAIL],
    })
  );

  // Invitado Carol cannot create a WorkerProfile
  await assertFails(
    carolDb.collection("workerProfiles").doc("wp_carol").set({
      ...bobFicha,
      ownerId: CAROL_UID,
      adminEmails: [CAROL_EMAIL],
      email: CAROL_EMAIL,
    })
  );

  // Administrativo Alice CAN create Bob's and Carol's fichas
  await assertSucceeds(
    aliceDb.collection("workerProfiles").doc("wp_bob").set(bobFicha)
  );
  await assertSucceeds(
    aliceDb.collection("workerProfiles").doc("wp_carol").set({
      ...bobFicha,
      email: CAROL_EMAIL,
      displayName: "Carol Invitada",
      role: "VIEWER",
    })
  );

  // Administrativo Alice can query admin-managed fichas and update Bob's ficha (e.g. compressed photo data URI & IRATA date)
  await assertSucceeds(
    aliceDb.collection("workerProfiles").where("adminEmails", "array-contains", ALICE_EMAIL).get()
  );
  await assertSucceeds(
    aliceDb.collection("workerProfiles").doc("wp_bob").update({
      irataLevel: "IRATA L3",
      photoUrl: "data:image/jpeg;base64,/9j/4AAQSkZJRgABAQAAAQABAAD/",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Técnico Bob CAN read/list workspace fichas (for crew rosters & collaborator cards), and edit ONLY his own photo, certifications, and driver license; unauthenticated CANNOT read
  const anonDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(anonDb.collection("workerProfiles").doc("wp_bob").get());
  await assertFails(anonDb.collection("workerProfiles").get());
  await assertSucceeds(bobDb.collection("workerProfiles").doc("wp_bob").get());
  await assertSucceeds(bobDb.collection("workerProfiles").where("email", "==", BOB_EMAIL).get());
  await assertSucceeds(bobDb.collection("workerProfiles").doc("wp_carol").get());
  await assertSucceeds(bobDb.collection("workerProfiles").get());
  await assertSucceeds(
    bobDb.collection("workerProfiles").doc("wp_bob").update({
      photoUrl: "https://example.com/bob_custom.jpg",
      irataLevel: "IRATA L2",
      irataRenewalDate: "15/06/2027",
      gwoCert: "GWO BST + ART",
      gwoRenewalDate: "20/08/2027",
      driverLicense: "Clase B",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  // Bob CANNOT escalate his role, adminTier, or userCode
  await assertFails(
    bobDb.collection("workerProfiles").doc("wp_bob").update({
      role: "ADMIN",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("workerProfiles").doc("wp_bob").update({
      userCode: "HACK-99",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    carolDb.collection("workerProfiles").doc("wp_bob").update({
      photoUrl: "https://example.com/hijack.jpg",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bobDb.collection("workerProfiles").doc("wp_bob").delete());

  // Invitado Carol CAN read workspace fichas for directory/attendance display, CANNOT modify Bob's ficha
  await assertSucceeds(carolDb.collection("workerProfiles").where("email", "==", CAROL_EMAIL).get());
  await assertSucceeds(carolDb.collection("workerProfiles").doc("wp_bob").get());

  // Non-admin member without pre-existing ficha can create their own non-admin photo ficha, NOT an ADMIN ficha
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_wp").update({
      memberEmails: [ALICE_EMAIL, BOB_EMAIL, CAROL_EMAIL, DAVE_EMAIL],
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    daveDb.collection("workerProfiles").doc("wp_dave_bad").set({
      ...bobFicha,
      ownerId: DAVE_UID,
      email: DAVE_EMAIL,
      displayName: "Dave Escalado",
      role: "ADMIN",
      adminTier: "PLATINUM",
    })
  );
  await assertSucceeds(
    daveDb.collection("workerProfiles").doc("wp_dave_ok").set({
      ownerId: DAVE_UID,
      sourceProjectId: "proj_wp",
      adminEmails: admins,
      email: DAVE_EMAIL,
      displayName: "Dave Invitado",
      photoUrl: "https://example.com/dave.jpg",
      role: "VIEWER",
      adminTier: "NORMAL",
      irataLevel: "",
      irataRenewalDate: "",
      gwoCert: "",
      gwoRenewalDate: "",
      driverLicense: "",
      notes: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Administrativo Alice CAN delete a ficha
  await assertSucceeds(aliceDb.collection("workerProfiles").doc("wp_carol").delete());
});

test("ApprovalRequests inbox: Supervisor cannot approve ENTRY/MANUAL/PAST_DATE; only Platinum/Gold Admin approves requests and edits/deletes marked attendance", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const supDb = testEnv.authenticatedContext(SUP_UID, { email: SUP_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, SUP_EMAIL, BOB_EMAIL];
  const editors = [ALICE_EMAIL, SUP_EMAIL, BOB_EMAIL];
  const supervisors = [SUP_EMAIL];
  const admins = [ALICE_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_inbox").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, supervisors, adminTiers)
    )
  );

  const baseApproval = (requestType, targetRecordId = "", exitTime = "") => ({
    ownerId: ALICE_UID,
    projectId: "proj_inbox",
    projectName: "San Pedro II - Reparación",
    projectCode: "PRJ-042",
    memberEmails: members,
    editorEmails: editors,
    supervisorEmails: supervisors,
    adminEmails: admins,
    requestType,
    status: "PENDING",
    requesterEmail: BOB_EMAIL,
    requesterName: "Bob",
    requesterRole: "EDITOR",
    targetRecordId,
    targetUserEmail: BOB_EMAIL,
    targetUserName: "Bob",
    workType: "PROYECTO",
    modality: "NORMAL",
    dateKey: "2026-12-01",
    displayDate: "01/12/2026",
    monthKey: "2026-12",
    entryTime: "08:00",
    lunchTime: "",
    exitTime,
    originalSummary: "",
    holiday: false,
    note: "Registro manual",
    resolvedByEmail: "",
    resolvedByName: "",
    resolvedByRole: "",
    resolutionNote: "",
    requestedAtMillis: Date.now(),
    resolvedAtMillis: 0,
    createdAt: ts,
    updatedAt: ts,
  });

  // Bob submits MANUAL_ENTRY & EDIT_ATTENDANCE & DELETE_ATTENDANCE
  const reqManualRef = bobDb.collection("projects").doc("proj_inbox").collection("approvalRequests").doc("req_manual");
  const reqEditRef = bobDb.collection("projects").doc("proj_inbox").collection("approvalRequests").doc("req_edit");
  const reqDeleteRef = bobDb.collection("projects").doc("proj_inbox").collection("approvalRequests").doc("req_delete");

  await assertSucceeds(reqManualRef.set(baseApproval("MANUAL_ENTRY")));
  await assertSucceeds(reqEditRef.set(baseApproval("EDIT_ATTENDANCE", "bob_at_example_com_2026-12-01", "17:30")));
  await assertSucceeds(reqDeleteRef.set(baseApproval("DELETE_ATTENDANCE", "bob_at_example_com_2026-12-01", "17:30")));

  // Bob CANNOT approve his own request
  await assertFails(
    reqManualRef.update({
      status: "APPROVED",
      resolvedByEmail: BOB_EMAIL,
      resolvedByName: "Bob",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Supervisor CANNOT approve MANUAL_ENTRY or write Bob's attendance record (Platinum/Gold Admin only)
  await assertFails(
    supDb.collection("projects").doc("proj_inbox").collection("approvalRequests").doc("req_manual").update({
      status: "APPROVED",
      resolvedByEmail: SUP_EMAIL,
      resolvedByName: "Supervisor",
      resolvedByRole: "SUPERVISOR",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    supDb.collection("projects").doc("proj_inbox").collection("attendance").doc("bob_at_example_com_2026-12-01").set({
      ownerId: ALICE_UID,
      userId: "member_bob_at_example_com",
      userEmail: BOB_EMAIL,
      userName: "Bob",
      markedByEmail: BOB_EMAIL,
      markedByName: "Bob",
      markedAtMillis: Date.now(),
      projectId: "proj_inbox",
      projectName: "San Pedro II - Reparación",
      projectCode: "PRJ-042",
      workType: "PROYECTO",
      modality: "NORMAL",
      memberEmails: members,
      editorEmails: editors,
      supervisorEmails: supervisors,
      adminEmails: admins,
      dateKey: "2026-12-01",
      displayDate: "01/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "17:00",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Administrativo Platinum Alice CAN approve Bob's MANUAL_ENTRY and create the approved attendance record preserving requester markedByEmail
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_inbox").collection("approvalRequests").doc("req_manual").update({
      status: "APPROVED",
      resolvedByEmail: ALICE_EMAIL,
      resolvedByName: "Alice",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  const attDocRef = aliceDb.collection("projects").doc("proj_inbox").collection("attendance").doc("bob_at_example_com_2026-12-01");
  await assertSucceeds(
    attDocRef.set({
      ownerId: ALICE_UID,
      userId: "member_bob_at_example_com",
      userEmail: BOB_EMAIL,
      userName: "Bob",
      markedByEmail: BOB_EMAIL,
      markedByName: "Bob",
      markedAtMillis: Date.now(),
      projectId: "proj_inbox",
      projectName: "San Pedro II - Reparación",
      projectCode: "PRJ-042",
      workType: "PROYECTO",
      modality: "NORMAL",
      memberEmails: members,
      editorEmails: editors,
      supervisorEmails: supervisors,
      adminEmails: admins,
      dateKey: "2026-12-01",
      displayDate: "01/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "17:00",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Supervisor CANNOT approve or reject EDIT_ATTENDANCE or DELETE_ATTENDANCE (Admin only)
  await assertFails(
    supDb.collection("projects").doc("proj_inbox").collection("approvalRequests").doc("req_edit").update({
      status: "APPROVED",
      resolvedByEmail: SUP_EMAIL,
      resolvedByName: "Supervisor",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    supDb.collection("projects").doc("proj_inbox").collection("approvalRequests").doc("req_delete").update({
      status: "REJECTED",
      resolvedByEmail: SUP_EMAIL,
      resolvedByName: "Supervisor",
      resolutionNote: "No",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Neither Technician Bob nor Supervisor can directly edit a closed attendance record or delete an email-backed record
  await assertFails(
    bobDb.collection("projects").doc("proj_inbox").collection("attendance").doc("bob_at_example_com_2026-12-01").update({
      entryTime: "07:00",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    supDb.collection("projects").doc("proj_inbox").collection("attendance").doc("bob_at_example_com_2026-12-01").update({
      exitTime: "18:00",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bobDb.collection("projects").doc("proj_inbox").collection("attendance").doc("bob_at_example_com_2026-12-01").delete()
  );
  await assertFails(
    supDb.collection("projects").doc("proj_inbox").collection("attendance").doc("bob_at_example_com_2026-12-01").delete()
  );

  // Administrativo Alice CAN approve EDIT_ATTENDANCE and edit/delete the attendance record
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_inbox").collection("approvalRequests").doc("req_edit").update({
      status: "APPROVED",
      resolvedByEmail: ALICE_EMAIL,
      resolvedByName: "Alice",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    attDocRef.update({
      exitTime: "17:30",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(attDocRef.delete());
});

test("Bodeguero role and Corporate Admin restrictions: Bodeguero edits tasks safely; Corporate cannot approve/reject or mutate closed attendance; Standby blocked outside PROYECTO", async () => {
  const CORP_UID = "corp_wtg_321";
  const CORP_EMAIL = "corp@example.com";
  const BOD_UID = "bod_wtg_654";
  const BOD_EMAIL = "bodeguero@example.com";

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const corpDb = testEnv.authenticatedContext(CORP_UID, { email: CORP_EMAIL, email_verified: true }).firestore();
  const bodDb = testEnv.authenticatedContext(BOD_UID, { email: BOD_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, CORP_EMAIL, BOD_EMAIL];
  const editors = [ALICE_EMAIL, CORP_EMAIL, BOD_EMAIL];
  const bodegueros = [BOD_EMAIL];
  const admins = [ALICE_EMAIL, CORP_EMAIL];
  const adminTiers = {
    [ALICE_EMAIL]: "PLATINUM",
    [CORP_EMAIL]: "CORPORATE",
  };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_corp_bod").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers, bodegueros)
    )
  );

  // Platinum Alice creates task; Bodeguero cannot create/delete tasks or stages, only marks existing stages
  await assertFails(
    bodDb.collection("projects").doc("proj_corp_bod").collection("tasks").doc("task_b1").set({
      ...validSharedTaskPayload(ALICE_UID, "proj_corp_bod", members, editors, admins, ts),
      bodegueroEmails: bodegueros,
    })
  );
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_corp_bod").collection("tasks").doc("task_b1").set({
      ...validSharedTaskPayload(ALICE_UID, "proj_corp_bod", members, editors, admins, ts),
      bodegueroEmails: bodegueros,
    })
  );
  await assertSucceeds(
    bodDb.collection("projects").doc("proj_corp_bod").collection("tasks").doc("task_b1").update({
      stages: [
        { stageId: "s1", name: "Lijado", completed: true },
        { stageId: "s2", name: "Gelcoat", completed: false },
      ],
      progressPercent: 50,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    bodDb.collection("projects").doc("proj_corp_bod").collection("tasks").doc("task_b1").update({
      deleted: true,
      deletedAtMillis: Date.now(),
      deletedByEmail: BOD_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Approval request with STANDBY on BODEGA is rejected; NORMAL on BODEGA succeeds
  const badStandbyReq = bodDb.collection("projects").doc("proj_corp_bod").collection("approvalRequests").doc("req_bad_sb");
  const reqCorpOwn = corpDb.collection("projects").doc("proj_corp_bod").collection("approvalRequests").doc("req_corp_own");
  const baseReq = (requesterEmail, workType, modality) => ({
    ownerId: ALICE_UID,
    projectId: "proj_corp_bod",
    projectName: "San Pedro II - Reparación",
    projectCode: "PRJ-042",
    memberEmails: members,
    editorEmails: editors,
    bodegueroEmails: bodegueros,
    supervisorEmails: [],
    adminEmails: admins,
    requestType: "PAST_DATE",
    status: "PENDING",
    requesterEmail,
    requesterName: "Solicitante",
    requesterRole: requesterEmail === CORP_EMAIL ? "ADMIN" : "BODEGUERO",
    targetRecordId: "",
    targetUserEmail: requesterEmail,
    targetUserName: "Solicitante",
    workType,
    modality,
    dateKey: "2026-12-02",
    displayDate: "02/12/2026",
    monthKey: "2026-12",
    entryTime: "08:00",
    lunchTime: "",
    exitTime: "17:00",
    originalSummary: "",
    holiday: false,
    note: "",
    resolvedByEmail: "",
    resolvedByName: "",
    resolvedByRole: "",
    resolutionNote: "",
    requestedAtMillis: Date.now(),
    resolvedAtMillis: 0,
    createdAt: ts,
    updatedAt: ts,
  });

  await assertFails(badStandbyReq.set(baseReq(BOD_EMAIL, "BODEGA", "STANDBY")));
  await assertSucceeds(reqCorpOwn.set(baseReq(CORP_EMAIL, "BODEGA", "NORMAL")));

  // Corporate Admin CANNOT approve or reject requests (even with valid resolvedByRole)
  await assertFails(
    corpDb.collection("projects").doc("proj_corp_bod").collection("approvalRequests").doc("req_corp_own").update({
      status: "APPROVED",
      resolvedByEmail: CORP_EMAIL,
      resolvedByName: "Corp",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    corpDb.collection("projects").doc("proj_corp_bod").collection("approvalRequests").doc("req_corp_own").update({
      status: "REJECTED",
      resolvedByEmail: CORP_EMAIL,
      resolvedByName: "Corp",
      resolvedByRole: "ADMIN",
      resolutionNote: "Rechazado",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Platinum Admin Alice CAN reject Corporate Admin's request with reason
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_corp_bod").collection("approvalRequests").doc("req_corp_own").update({
      status: "REJECTED",
      resolvedByEmail: ALICE_EMAIL,
      resolvedByName: "Alice",
      resolvedByRole: "ADMIN",
      resolutionNote: "Falta respaldo de ingreso",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Closed attendance record cannot be edited or deleted directly by Corporate Admin
  const attRef = aliceDb.collection("projects").doc("proj_corp_bod").collection("attendance").doc("corp_at_example_com_2026-12-01");
  await assertSucceeds(
    attRef.set({
      ownerId: ALICE_UID,
      userId: CORP_UID,
      userEmail: CORP_EMAIL,
      userName: "Corp",
      markedByEmail: ALICE_EMAIL,
      markedByName: "Alice",
      markedAtMillis: Date.now(),
      projectId: "proj_corp_bod",
      projectName: "San Pedro II - Reparación",
      projectCode: "PRJ-042",
      workType: "PROYECTO",
      modality: "NORMAL",
      memberEmails: members,
      editorEmails: editors,
      bodegueroEmails: bodegueros,
      supervisorEmails: [],
      adminEmails: admins,
      dateKey: "2026-12-01",
      displayDate: "01/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "17:00",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    corpDb.collection("projects").doc("proj_corp_bod").collection("attendance").doc("corp_at_example_com_2026-12-01").update({
      exitTime: "19:00",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    corpDb.collection("projects").doc("proj_corp_bod").collection("attendance").doc("corp_at_example_com_2026-12-01").delete()
  );

  // Action 3: Admin (Alice) CAN sync team email lists (memberEmails/editorEmails/bodegueroEmails/supervisorEmails/adminEmails) across tasks, attendance, and approvalRequests
  const expandedMembers = [...members, DAVE_EMAIL];
  const expandedBodegueros = [...bodegueros, DAVE_EMAIL];
  const teamSyncPayload = {
    memberEmails: expandedMembers,
    editorEmails: [...editors, DAVE_EMAIL],
    bodegueroEmails: expandedBodegueros,
    supervisorEmails: [],
    adminEmails: admins,
    updatedAt: new Date(Date.now() - 1000),
  };
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_corp_bod").collection("tasks").doc("task_b1").update(teamSyncPayload)
  );
  await assertSucceeds(
    attRef.update(teamSyncPayload)
  );
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_corp_bod").collection("approvalRequests").doc("req_corp_own").update(teamSyncPayload)
  );
});

test("User can create and read their own 24h backups but not others", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const now = new Date(Date.now() - 1000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).collection("backups").doc("bkp_1").set({
      userId: ALICE_UID,
      triggerType: "AUTO_24H",
      createdAtMillis: Date.now(),
      projectCount: 1,
      taskCount: 3,
      label: "Respaldo automático",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("backups").get()
  );
});

test("Shared project report contacts, Gold Admin shared fichas visibility, and unassigned user isolation", async () => {
  const GOLD_UID = "gold_admin_uid";
  const GOLD_EMAIL = "goldadmin@example.com";
  const NEW_UID = "new_user_uid";
  const NEW_EMAIL = "nuevo@example.com";

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const goldDb = testEnv.authenticatedContext(GOLD_UID, { email: GOLD_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const newDb = testEnv.authenticatedContext(NEW_UID, { email: NEW_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, GOLD_EMAIL, BOB_EMAIL];
  const editors = [ALICE_EMAIL, GOLD_EMAIL, BOB_EMAIL];
  const admins = [ALICE_EMAIL, GOLD_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [GOLD_EMAIL]: "NORMAL" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_shared_gold").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers)
    )
  );

  // Project report contacts can be updated by editor/admin and read by all project members
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_shared_gold").update({
      reportManagerName: "Exequiel González",
      reportRecipientEmail: "exequiel@aes.com",
      reportCcEmails: "sup@core-tec.cl, jefe@core-tec.cl",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  const projSnap = await assertSucceeds(goldDb.collection("projects").doc("proj_shared_gold").get());
  if (projSnap.data().reportManagerName !== "Exequiel González") {
    throw new Error("Expected reportManagerName to be shared on project");
  }

  // Oversized reportManagerName (>80) fails validation
  await assertFails(
    aliceDb.collection("projects").doc("proj_shared_gold").update({
      reportManagerName: "x".repeat(81),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Platinum creates workerProfiles with both Platinum and Gold in adminEmails -> Gold can list & edit
  await assertSucceeds(
    aliceDb.collection("workerProfiles").doc("wp_new_user").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_shared_gold",
      adminEmails: admins,
      email: NEW_EMAIL,
      displayName: "Técnico Nuevo",
      photoUrl: "",
      role: "SUPERVISOR",
      adminTier: "NORMAL",
      irataLevel: "L2",
      irataRenewalDate: "",
      gwoCert: "",
      gwoRenewalDate: "",
      driverLicense: "",
      notes: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  const goldFichasSnap = await assertSucceeds(
    goldDb.collection("workerProfiles").where("adminEmails", "array-contains", GOLD_EMAIL).get()
  );
  if (goldFichasSnap.empty) throw new Error("Expected Gold Admin to list workerProfiles");

  await assertSucceeds(
    goldDb.collection("workerProfiles").doc("wp_new_user").update({
      notes: "Actualizado por Admin Gold",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Pre-assigned user sees ONLY their own ficha when not invited elsewhere and CAN sync their own Google photoUrl; completely unassigned stranger sees 0 projects & 0 fichas
  const ownFicha = await assertSucceeds(
    newDb.collection("workerProfiles").where("email", "==", NEW_EMAIL).get()
  );
  if (ownFicha.empty) throw new Error("Expected pre-assigned user to read own ficha");

  await assertSucceeds(
    newDb.collection("workerProfiles").doc("wp_new_user").update({
      photoUrl: "https://lh3.googleusercontent.com/a/example-photo",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // User cannot escalate their own role on workerProfiles
  await assertFails(
    newDb.collection("workerProfiles").doc("wp_new_user").update({
      role: "ADMIN",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  const strangerDb = testEnv.authenticatedContext("stranger_uid", { email: "stranger@example.com", email_verified: true }).firestore();
  const strangerProjs = await assertSucceeds(
    strangerDb.collection("projects").where("memberEmails", "array-contains", "stranger@example.com").get()
  );
  if (!strangerProjs.empty) throw new Error("Expected unassigned stranger to have 0 projects");
});

test("userCode on workerProfiles, workspaceConfig/schedules, and standalone Oficina/Bodega attendance & approvals enforce rules", async () => {
  const CORP_UID = "corp_solo_uid";
  const CORP_EMAIL = "corpsolo@example.com";
  const BOD_UID = "bod_solo_uid";
  const BOD_EMAIL = "bodsolo@example.com";

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const corpDb = testEnv.authenticatedContext(CORP_UID, { email: CORP_EMAIL, email_verified: true }).firestore();
  const bodDb = testEnv.authenticatedContext(BOD_UID, { email: BOD_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, CORP_EMAIL];
  const editors = [ALICE_EMAIL];
  const admins = [ALICE_EMAIL, CORP_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [CORP_EMAIL]: "CORPORATE" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_sched_src").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers)
    )
  );

  // 1. userCode on workerProfiles (valid <= 30 chars, invalid > 30 chars)
  await assertSucceeds(
    aliceDb.collection("workerProfiles").doc("wp_corp_solo").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_sched_src",
      adminEmails: [ALICE_EMAIL],
      email: CORP_EMAIL,
      displayName: "Sofía Corporativa",
      photoUrl: "",
      role: "ADMIN",
      adminTier: "CORPORATE",
      userCode: "WTG-101",
      irataLevel: "",
      irataRenewalDate: "",
      gwoCert: "",
      gwoRenewalDate: "",
      driverLicense: "",
      notes: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    aliceDb.collection("workerProfiles").doc("wp_corp_solo").update({
      userCode: "X".repeat(31),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 2. Shared /workspaceConfig/schedules: Admin Platinum/Gold succeeds, Corporate & Bodeguero fail
  const basePolicy = {
    useDailySchedule: true,
    weeklyStandardHours: 42,
    monMinutes: 540,
    tueMinutes: 540,
    wedMinutes: 540,
    thuMinutes: 540,
    friMinutes: 360,
    satMinutes: 0,
    sunMinutes: 0,
    monWindow: "08:00-18:00",
    tueWindow: "08:00-18:00",
    wedWindow: "08:00-18:00",
    thuWindow: "08:00-18:00",
    friWindow: "08:00-15:00",
    saturday50: true,
    sunday50: true,
    saturday100: false,
    sunday100: false,
    holiday100: true,
  };
  await assertFails(
    corpDb.collection("workspaceConfig").doc("schedules").set({
      ownerId: CORP_UID,
      sourceProjectId: "proj_sched_src",
      oficinaPolicy: basePolicy,
      bodegaPolicy: basePolicy,
      updatedByEmail: CORP_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("schedules").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_sched_src",
      oficinaPolicy: basePolicy,
      bodegaPolicy: basePolicy,
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(corpDb.collection("workspaceConfig").doc("schedules").get());

  // 3. Standalone attendance (/standaloneAttendance) for Corporativo & Bodeguero
  await assertSucceeds(
    corpDb.collection("standaloneAttendance").doc("sa_corp_1").set({
      ownerId: CORP_UID,
      userId: CORP_UID,
      userEmail: CORP_EMAIL,
      userName: "Sofía",
      markedByEmail: CORP_EMAIL,
      markedByName: "Sofía",
      markedAtMillis: Date.now(),
      projectId: "standalone_oficina",
      projectName: "Oficina",
      projectCode: "005",
      workType: "OFICINA",
      modality: "NORMAL",
      memberEmails: [CORP_EMAIL, ALICE_EMAIL],
      editorEmails: [CORP_EMAIL, ALICE_EMAIL],
      bodegueroEmails: [],
      supervisorEmails: [],
      adminEmails: [ALICE_EMAIL, CORP_EMAIL],
      adminTiers: { [ALICE_EMAIL]: "PLATINUM", [CORP_EMAIL]: "CORPORATE" },
      dateKey: "2026-12-05",
      displayDate: "05/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Standby on standalone attendance is rejected
  await assertFails(
    bodDb.collection("standaloneAttendance").doc("sa_bod_bad").set({
      ownerId: BOD_UID,
      userId: BOD_UID,
      userEmail: BOD_EMAIL,
      userName: "Luis",
      projectId: "standalone_bodega",
      projectName: "Bodega",
      projectCode: "002",
      workType: "BODEGA",
      modality: "STANDBY",
      memberEmails: [BOD_EMAIL, ALICE_EMAIL],
      editorEmails: [BOD_EMAIL, ALICE_EMAIL],
      adminEmails: [ALICE_EMAIL],
      adminTiers: { [ALICE_EMAIL]: "PLATINUM" },
      dateKey: "2026-12-05",
      displayDate: "05/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      exitTime: "",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Self exit clock-out succeeds while exitTime was ''
  await assertSucceeds(
    corpDb.collection("standaloneAttendance").doc("sa_corp_1").update({
      exitTime: "18:00",
      markedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Corporate CANNOT directly edit or delete their closed standalone attendance record
  await assertFails(
    corpDb.collection("standaloneAttendance").doc("sa_corp_1").update({
      exitTime: "19:00",
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(corpDb.collection("standaloneAttendance").doc("sa_corp_1").delete());

  // Platinum Admin CAN update closed standalone attendance
  await assertSucceeds(
    aliceDb.collection("standaloneAttendance").doc("sa_corp_1").update({
      exitTime: "17:30",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // 4. Standalone approval requests (/standaloneApprovals)
  await assertSucceeds(
    bodDb.collection("standaloneApprovals").doc("sreq_bod_1").set({
      ownerId: BOD_UID,
      projectId: "standalone_bodega",
      projectName: "Bodega",
      projectCode: "002",
      memberEmails: [BOD_EMAIL, ALICE_EMAIL],
      editorEmails: [BOD_EMAIL, ALICE_EMAIL],
      bodegueroEmails: [BOD_EMAIL],
      supervisorEmails: [],
      adminEmails: [ALICE_EMAIL, CORP_EMAIL],
      adminTiers: { [ALICE_EMAIL]: "PLATINUM", [CORP_EMAIL]: "CORPORATE" },
      requestType: "PAST_DATE",
      status: "PENDING",
      requesterEmail: BOD_EMAIL,
      requesterName: "Luis Bodega",
      requesterRole: "BODEGUERO",
      targetRecordId: "",
      targetUserEmail: BOD_EMAIL,
      targetUserName: "Luis Bodega",
      workType: "BODEGA",
      modality: "NORMAL",
      dateKey: "2026-12-04",
      displayDate: "04/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "15:00",
      originalSummary: "",
      holiday: false,
      note: "",
      resolvedByEmail: "",
      resolvedByName: "",
      resolvedByRole: "",
      resolutionNote: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Corporate Admin CANNOT approve standalone requests; Platinum Admin CAN
  await assertFails(
    corpDb.collection("standaloneApprovals").doc("sreq_bod_1").update({
      status: "APPROVED",
      resolvedByEmail: CORP_EMAIL,
      resolvedByName: "Sofía",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("standaloneApprovals").doc("sreq_bod_1").update({
      status: "APPROVED",
      resolvedByEmail: ALICE_EMAIL,
      resolvedByName: "Alice",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Email migration: owner and approver admins can transfer collaborator/owner emails across projects, attendance, approvals, crews, standalone records, and workerProfiles", async () => {
  const NEW_ALICE_EMAIL = "alice.new@example.com";
  const NEW_BOB_EMAIL = "bob.new@example.com";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const newAliceDb = testEnv.authenticatedContext("alice_new_uid", { email: NEW_ALICE_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_mig").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, [ALICE_EMAIL, BOB_EMAIL], [ALICE_EMAIL, BOB_EMAIL], [ALICE_EMAIL], ts)
    )
  );
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_mig").collection("crews").doc("crew_1").set({
      ownerId: ALICE_UID,
      projectId: "proj_mig",
      name: "Cuadrilla Sur",
      memberEmails: [ALICE_EMAIL, BOB_EMAIL],
      editorEmails: [ALICE_EMAIL, BOB_EMAIL],
      adminEmails: [ALICE_EMAIL],
      members: [{ email: BOB_EMAIL, displayName: "Bob" }],
      createdByEmail: BOB_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_mig").collection("approvalRequests").doc("req_mig_1").set({
      ownerId: ALICE_UID,
      projectId: "proj_mig",
      projectName: "Parque Norte",
      memberEmails: [ALICE_EMAIL, BOB_EMAIL],
      editorEmails: [ALICE_EMAIL, BOB_EMAIL],
      adminEmails: [ALICE_EMAIL],
      requestType: "ENTRY",
      status: "PENDING",
      requesterEmail: BOB_EMAIL,
      requesterName: "Bob",
      requesterRole: "EDITOR",
      targetRecordId: "",
      targetUserEmail: BOB_EMAIL,
      targetUserName: "Bob",
      workType: "PROYECTO",
      modality: "NORMAL",
      dateKey: "2026-12-04",
      displayDate: "04/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      note: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Non-admin Bob CANNOT migrate approvalRequests emails
  await assertFails(
    bobDb.collection("projects").doc("proj_mig").collection("approvalRequests").doc("req_mig_1").update({
      requesterEmail: NEW_BOB_EMAIL,
      targetUserEmail: NEW_BOB_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Non-admin Bob CANNOT change project ownerEmail
  await assertFails(
    bobDb.collection("projects").doc("proj_mig").update({
      ownerEmail: NEW_BOB_EMAIL,
      memberEmails: [NEW_BOB_EMAIL, BOB_EMAIL],
      editorEmails: [NEW_BOB_EMAIL, BOB_EMAIL],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Owner Alice CAN migrate both ownerEmail (Alice -> newAlice) and Bob -> newBob
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_mig").update({
      ownerEmail: NEW_ALICE_EMAIL,
      memberEmails: [NEW_ALICE_EMAIL, NEW_BOB_EMAIL],
      editorEmails: [NEW_ALICE_EMAIL, NEW_BOB_EMAIL],
      adminEmails: [NEW_ALICE_EMAIL],
      adminTiers: { [NEW_ALICE_EMAIL]: "PLATINUM" },
      memberProfiles: [
        { email: NEW_ALICE_EMAIL, displayName: "Alice", photoUrl: "", role: "OWNER" },
        { email: NEW_BOB_EMAIL, displayName: "Bob", photoUrl: "", role: "EDITOR" },
      ],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Admin can update crew createdByEmail/members & approvalRequest emails
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_mig").collection("crews").doc("crew_1").update({
      createdByEmail: NEW_BOB_EMAIL,
      members: [{ email: NEW_BOB_EMAIL, displayName: "Bob" }],
      memberEmails: [NEW_ALICE_EMAIL, NEW_BOB_EMAIL],
      editorEmails: [NEW_ALICE_EMAIL, NEW_BOB_EMAIL],
      adminEmails: [NEW_ALICE_EMAIL],
      updatedAt: new Date(Date.now() - 900),
    })
  );
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_mig").collection("approvalRequests").doc("req_mig_1").update({
      requesterEmail: NEW_BOB_EMAIL,
      targetUserEmail: NEW_BOB_EMAIL,
      memberEmails: [NEW_ALICE_EMAIL, NEW_BOB_EMAIL],
      editorEmails: [NEW_ALICE_EMAIL, NEW_BOB_EMAIL],
      adminEmails: [NEW_ALICE_EMAIL],
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // Owner Alice can create migrated workerProfile with NEW_ALICE_EMAIL in adminEmails
  await assertSucceeds(
    aliceDb.collection("workerProfiles").doc("wp_alice_new").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_mig",
      adminEmails: [NEW_ALICE_EMAIL],
      email: NEW_ALICE_EMAIL,
      displayName: "Alice",
      photoUrl: "",
      role: "ADMIN",
      adminTier: "PLATINUM",
      irataLevel: "",
      irataRenewalDate: "",
      gwoCert: "",
      gwoRenewalDate: "",
      driverLicense: "",
      notes: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // New Alice Google account immediately has admin read/list access after migration
  const migratedProj = await assertSucceeds(newAliceDb.collection("projects").doc("proj_mig").get());
  if (migratedProj.data().ownerEmail !== NEW_ALICE_EMAIL) {
    throw new Error("Expected migrated ownerEmail on new account");
  }
});

test("workspaceConfig/codes & CUSTOM attendance workType enforce rules", async () => {
  const CORP_UID = "corp_codes_uid";
  const CORP_EMAIL = "corpcodes@example.com";
  const GOLD_UID = "gold_codes_uid";
  const GOLD_EMAIL = "goldcodes@example.com";

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const goldDb = testEnv.authenticatedContext(GOLD_UID, { email: GOLD_EMAIL, email_verified: true }).firestore();
  const corpDb = testEnv.authenticatedContext(CORP_UID, { email: CORP_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, GOLD_EMAIL, CORP_EMAIL];
  const editors = [ALICE_EMAIL, GOLD_EMAIL];
  const admins = [ALICE_EMAIL, GOLD_EMAIL, CORP_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [GOLD_EMAIL]: "NORMAL", [CORP_EMAIL]: "CORPORATE" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_codes").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers)
    )
  );

  // Corporate cannot write workspaceConfig/codes
  await assertFails(
    corpDb.collection("workspaceConfig").doc("codes").set({
      ownerId: CORP_UID,
      sourceProjectId: "proj_codes",
      activityCodes: { OFICINA: { code: "099", label: "Sede" } },
      customActivities: [],
      updatedByEmail: CORP_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Platinum writes workspaceConfig/codes and Gold can update it
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("codes").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_codes",
      activityCodes: {
        OFICINA: { code: "005", label: "Oficina" },
        BODEGA: { code: "002", label: "Bodega" },
        VIAJE: { code: "003", label: "Viaje" },
        CURSO: { code: "004", label: "Curso" },
        CONGRESO: { code: "006", label: "Congreso" },
        CASA: { code: "001", label: "En casa" },
      },
      customActivities: [
        { id: "act_auditoria", code: "007", label: "Auditoría" },
      ],
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    goldDb.collection("workspaceConfig").doc("codes").update({
      sourceProjectId: "proj_codes",
      activityCodes: {
        OFICINA: { code: "015", label: "Oficina Central" },
      },
      customActivities: [
        { id: "act_auditoria", code: "007", label: "Auditoría Externa" },
      ],
      updatedByEmail: GOLD_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(corpDb.collection("workspaceConfig").doc("codes").get());

  // Standalone CUSTOM attendance record succeeds
  await assertSucceeds(
    corpDb.collection("standaloneAttendance").doc("sa_corp_custom").set({
      ownerId: CORP_UID,
      userId: CORP_UID,
      userEmail: CORP_EMAIL,
      userName: "Corp",
      markedByEmail: CORP_EMAIL,
      markedByName: "Corp",
      markedAtMillis: Date.now(),
      projectId: "standalone_oficina",
      projectName: "Auditoría Externa",
      projectCode: "007",
      customActivityId: "act_auditoria",
      workType: "CUSTOM",
      modality: "NORMAL",
      memberEmails: [CORP_EMAIL, ALICE_EMAIL],
      editorEmails: [CORP_EMAIL, ALICE_EMAIL],
      adminEmails: [ALICE_EMAIL],
      adminTiers: { [ALICE_EMAIL]: "PLATINUM" },
      dateKey: "2026-12-05",
      displayDate: "05/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Displaced project boolean flag is allowed on project create/update and rejects non-bool values", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);
  const members = [ALICE_EMAIL, DAVE_EMAIL];
  const admins = [ALICE_EMAIL, DAVE_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [DAVE_EMAIL]: "NORMAL" };

  await assertFails(
    aliceDb.collection("projects").doc("proj_disp_bad").set({
      ...validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, members, admins, ts, [], adminTiers),
      displaced: "si",
    })
  );

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_disp_ok").set({
      ...validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, members, admins, ts, [], adminTiers),
      displaced: true,
    })
  );

  await assertSucceeds(
    daveDb.collection("projects").doc("proj_disp_ok").update({
      displaced: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("workspaceConfig/telegramDaily allows Platinum/Gold admins and rejects Corporate/Editors or bad formats", async () => {
  const CORP_UID = "corp_tg_uid";
  const CORP_EMAIL = "corptg@example.com";
  const GOLD_UID = "gold_tg_uid";
  const GOLD_EMAIL = "goldtg@example.com";
  const TECH_UID = "tech_tg_uid";
  const TECH_EMAIL = "techtg@example.com";

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const goldDb = testEnv.authenticatedContext(GOLD_UID, { email: GOLD_EMAIL, email_verified: true }).firestore();
  const corpDb = testEnv.authenticatedContext(CORP_UID, { email: CORP_EMAIL, email_verified: true }).firestore();
  const techDb = testEnv.authenticatedContext(TECH_UID, { email: TECH_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, GOLD_EMAIL, CORP_EMAIL, TECH_EMAIL];
  const editors = [ALICE_EMAIL, GOLD_EMAIL, TECH_EMAIL];
  const admins = [ALICE_EMAIL, GOLD_EMAIL, CORP_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [GOLD_EMAIL]: "NORMAL", [CORP_EMAIL]: "CORPORATE" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_tg").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers)
    )
  );

  // Corporate and Technician cannot create telegramDaily
  await assertFails(
    corpDb.collection("workspaceConfig").doc("telegramDaily").set({
      ownerId: CORP_UID,
      sourceProjectId: "proj_tg",
      lastSentDateKey: "2026-12-06",
      sentAtMillis: Date.now(),
      sentByEmail: CORP_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    techDb.collection("workspaceConfig").doc("telegramDaily").set({
      ownerId: TECH_UID,
      sourceProjectId: "proj_tg",
      lastSentDateKey: "2026-12-06",
      sentAtMillis: Date.now(),
      sentByEmail: TECH_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Invalid dateKey format rejected even for Platinum Admin
  await assertFails(
    aliceDb.collection("workspaceConfig").doc("telegramDaily").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_tg",
      lastSentDateKey: "06/12/2026",
      sentAtMillis: Date.now(),
      sentByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Platinum creates telegramDaily
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("telegramDaily").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_tg",
      lastSentDateKey: "2026-12-06",
      sentAtMillis: Date.now(),
      sentByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Gold Admin can update telegramDaily
  await assertSucceeds(
    goldDb.collection("workspaceConfig").doc("telegramDaily").update({
      sourceProjectId: "proj_tg",
      lastSentDateKey: "2026-12-07",
      sentAtMillis: Date.now(),
      sentByEmail: GOLD_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Corporate cannot update telegramDaily
  await assertFails(
    corpDb.collection("workspaceConfig").doc("telegramDaily").update({
      sourceProjectId: "proj_tg",
      lastSentDateKey: "2026-12-08",
      sentAtMillis: Date.now(),
      sentByEmail: CORP_EMAIL,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Project startDate/endDate, workerProfiles viewerEmails & contract/assignment bounds, and manualTime enforce Firestore rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const strangerDb = testEnv.authenticatedContext("stranger_2", { email: "stranger2@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, BOB_EMAIL, CAROL_EMAIL];
  const editors = [ALICE_EMAIL, BOB_EMAIL];
  const admins = [ALICE_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM" };

  // Project startDate/endDate validation
  await assertFails(
    aliceDb.collection("projects").doc("proj_dates_bad").set({
      ...validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers),
      startDate: "02/12/2026",
    })
  );
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_dates_ok").set({
      ...validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers),
      startDate: "2026-12-02",
      endDate: "2026-12-20",
    })
  );

  // WorkerProfile viewerEmails sharing + contractEndDate + projectAssignments schema
  const validWp = {
    ownerId: ALICE_UID,
    sourceProjectId: "proj_dates_ok",
    adminEmails: [ALICE_EMAIL],
    viewerEmails: [ALICE_EMAIL, BOB_EMAIL, CAROL_EMAIL],
    email: BOB_EMAIL,
    displayName: "Bob Técnico",
    photoUrl: "",
    role: "EDITOR",
    adminTier: "NORMAL",
    irataLevel: "L2",
    irataRenewalDate: "",
    gwoCert: "",
    gwoRenewalDate: "",
    driverLicense: "",
    contractEndDate: "2026-12-18",
    projectAssignments: [
      { projectId: "proj_dates_ok", startDate: "2026-12-03", endDate: "2026-12-15" },
    ],
    notes: "",
    createdAt: ts,
    updatedAt: ts,
  };
  await assertSucceeds(aliceDb.collection("workerProfiles").doc("wp_shared_bob").set(validWp));

  // Verified workspace users CAN get & list created fichas (so profile directory and crew roster have full data); unauthenticated CANNOT
  await assertSucceeds(carolDb.collection("workerProfiles").doc("wp_shared_bob").get());
  await assertSucceeds(carolDb.collection("workerProfiles").where("viewerEmails", "array-contains", CAROL_EMAIL).get());
  await assertSucceeds(strangerDb.collection("workerProfiles").doc("wp_shared_bob").get());
  await assertFails(testEnv.unauthenticatedContext().firestore().collection("workerProfiles").doc("wp_shared_bob").get());

  // Reject viewerEmails > 100
  const over100 = Array.from({ length: 101 }, (_, i) => `u${i}@example.com`);
  await assertFails(
    aliceDb.collection("workerProfiles").doc("wp_shared_bob").update({
      viewerEmails: over100,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject malformed contractEndDate or extra key in projectAssignments
  await assertFails(
    aliceDb.collection("workerProfiles").doc("wp_shared_bob").update({
      contractEndDate: "18/12/2026",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(
    aliceDb.collection("workerProfiles").doc("wp_shared_bob").update({
      projectAssignments: [
        { projectId: "proj_dates_ok", startDate: "2026-12-03", endDate: "2026-12-15", extraKey: "bad" },
      ],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // manualTime bool validation on attendance, standaloneAttendance, approvalRequests, standaloneApprovals
  const attRef = bobDb.collection("projects").doc("proj_dates_ok").collection("attendance").doc("bob_manual");
  await assertFails(
    attRef.set({
      ownerId: ALICE_UID,
      userId: BOB_UID,
      userEmail: BOB_EMAIL,
      userName: "Bob",
      markedByEmail: BOB_EMAIL,
      projectId: "proj_dates_ok",
      projectName: "San Pedro II - Reparación",
      workType: "PROYECTO",
      modality: "NORMAL",
      manualTime: "true",
      memberEmails: members,
      editorEmails: editors,
      adminEmails: admins,
      dateKey: "2026-12-05",
      displayDate: "05/12/2026",
      monthKey: "2026-12",
      entryTime: "08:15",
      exitTime: "",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    attRef.set({
      ownerId: ALICE_UID,
      userId: BOB_UID,
      userEmail: BOB_EMAIL,
      userName: "Bob",
      markedByEmail: BOB_EMAIL,
      projectId: "proj_dates_ok",
      projectName: "San Pedro II - Reparación",
      workType: "PROYECTO",
      modality: "NORMAL",
      manualTime: true,
      memberEmails: members,
      editorEmails: editors,
      adminEmails: admins,
      dateKey: "2026-12-05",
      displayDate: "05/12/2026",
      monthKey: "2026-12",
      entryTime: "08:15",
      exitTime: "",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertFails(
    bobDb.collection("standaloneAttendance").doc("sa_manual_bad").set({
      ownerId: BOB_UID,
      userId: BOB_UID,
      userEmail: BOB_EMAIL,
      userName: "Bob",
      projectId: "standalone_bodega",
      projectName: "Bodega",
      workType: "BODEGA",
      modality: "NORMAL",
      manualTime: 1,
      memberEmails: [BOB_EMAIL, ALICE_EMAIL],
      editorEmails: [BOB_EMAIL, ALICE_EMAIL],
      adminEmails: [ALICE_EMAIL],
      dateKey: "2026-12-05",
      displayDate: "05/12/2026",
      monthKey: "2026-12",
      entryTime: "08:15",
      exitTime: "",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("standaloneAttendance").doc("sa_manual_ok").set({
      ownerId: BOB_UID,
      userId: BOB_UID,
      userEmail: BOB_EMAIL,
      userName: "Bob",
      projectId: "standalone_bodega",
      projectName: "Bodega",
      workType: "BODEGA",
      modality: "NORMAL",
      manualTime: true,
      memberEmails: [BOB_EMAIL, ALICE_EMAIL],
      editorEmails: [BOB_EMAIL, ALICE_EMAIL],
      adminEmails: [ALICE_EMAIL],
      dateKey: "2026-12-05",
      displayDate: "05/12/2026",
      monthKey: "2026-12",
      entryTime: "08:15",
      exitTime: "",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const baseReq = {
    ownerId: ALICE_UID,
    projectId: "proj_dates_ok",
    projectName: "San Pedro II - Reparación",
    memberEmails: members,
    editorEmails: editors,
    adminEmails: admins,
    requestType: "MANUAL_ENTRY",
    status: "PENDING",
    requesterEmail: BOB_EMAIL,
    requesterName: "Bob",
    requesterRole: "EDITOR",
    targetRecordId: "",
    targetUserEmail: BOB_EMAIL,
    targetUserName: "Bob",
    workType: "PROYECTO",
    modality: "NORMAL",
    dateKey: "2026-12-05",
    displayDate: "05/12/2026",
    monthKey: "2026-12",
    entryTime: "08:15",
    lunchTime: "",
    exitTime: "",
    holiday: false,
    note: "",
    requestedAtMillis: Date.now(),
    resolvedAtMillis: 0,
    createdAt: ts,
    updatedAt: ts,
  };
  await assertFails(
    bobDb.collection("projects").doc("proj_dates_ok").collection("approvalRequests").doc("req_manual_bad").set({
      ...baseReq,
      manualTime: "yes",
    })
  );
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_dates_ok").collection("approvalRequests").doc("req_manual_ok").set({
      ...baseReq,
      manualTime: true,
    })
  );
  await assertSucceeds(
    bobDb.collection("standaloneApprovals").doc("sreq_manual_ok").set({
      ...baseReq,
      ownerId: BOB_UID,
      projectId: "standalone_bodega",
      projectName: "Bodega",
      workType: "BODEGA",
      memberEmails: [BOB_EMAIL, ALICE_EMAIL],
      editorEmails: [BOB_EMAIL, ALICE_EMAIL],
      manualTime: true,
    })
  );
});

test("workspaceConfig/appRelease allows verified read and restricts create/update strictly to Platinum Admin with valid HTTPS URL", async () => {
  const CORP_UID = "corp_rel_uid";
  const CORP_EMAIL = "corprel@example.com";

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const corpDb = testEnv.authenticatedContext(CORP_UID, { email: CORP_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, BOB_EMAIL, CORP_EMAIL, DAVE_EMAIL];
  const editors = [ALICE_EMAIL, BOB_EMAIL, CORP_EMAIL, DAVE_EMAIL];
  const admins = [ALICE_EMAIL, BOB_EMAIL, CORP_EMAIL];
  const adminTiers = {
    [ALICE_EMAIL]: "PLATINUM",
    [BOB_EMAIL]: "NORMAL",
    [CORP_EMAIL]: "CORPORATE",
  };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_rel_plat").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers)
    )
  );

  const validReleasePayload = (ownerUid, actorEmail) => ({
    ownerId: ownerUid,
    sourceProjectId: "proj_rel_plat",
    latestVersionCode: 2,
    latestVersionName: "1.1",
    apkDownloadUrl: "https://github.com/example/avance-wtg/releases/download/v1.1/AvanceWTG.apk",
    releaseNotes: "Mejoras en asistencia y notificaciones.",
    mandatory: false,
    publishedAtMillis: Date.now(),
    publishedByEmail: actorEmail,
    createdAt: ts,
    updatedAt: ts,
  });

  // Unauthenticated read fails
  await assertFails(unauthDb.collection("workspaceConfig").doc("appRelease").get());

  // Non-Platinum roles (Tech, Gold Admin, Corporate Admin) cannot create
  await assertFails(
    daveDb.collection("workspaceConfig").doc("appRelease").set(validReleasePayload(DAVE_UID, DAVE_EMAIL))
  );
  await assertFails(
    bobDb.collection("workspaceConfig").doc("appRelease").set(validReleasePayload(BOB_UID, BOB_EMAIL))
  );
  await assertFails(
    corpDb.collection("workspaceConfig").doc("appRelease").set(validReleasePayload(CORP_UID, CORP_EMAIL))
  );

  // Non-HTTPS URL fails even for Platinum
  await assertFails(
    aliceDb.collection("workspaceConfig").doc("appRelease").set({
      ...validReleasePayload(ALICE_UID, ALICE_EMAIL),
      apkDownloadUrl: "http://example.com/AvanceWTG.apk",
    })
  );

  // Platinum creates appRelease with valid HTTPS URL
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("appRelease").set(validReleasePayload(ALICE_UID, ALICE_EMAIL))
  );

  // Verified workspace user can read
  const readSnap = await assertSucceeds(daveDb.collection("workspaceConfig").doc("appRelease").get());
  if (readSnap.data().latestVersionName !== "1.1") {
    throw new Error("Expected appRelease versionName 1.1");
  }

  // Gold Admin cannot update existing appRelease
  await assertFails(
    bobDb.collection("workspaceConfig").doc("appRelease").update({
      latestVersionCode: 3,
      latestVersionName: "1.2",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Platinum Admin can update existing appRelease preserving ownerId & createdAt
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("appRelease").update({
      sourceProjectId: "proj_rel_plat",
      latestVersionCode: 3,
      latestVersionName: "1.2",
      apkDownloadUrl: "https://github.com/example/avance-wtg/releases/download/v1.2/AvanceWTG.apk",
      releaseNotes: "Nueva compilación",
      mandatory: true,
      publishedAtMillis: Date.now(),
      publishedByEmail: ALICE_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("workspaceConfig/admins empowers Platinum & Gold to inspect all Corporate standalone records even without project adminEmails", async () => {
  const CORP_UID = "corp_sa_uid";
  const CORP_EMAIL = "corpsa@example.com";

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const corpDb = testEnv.authenticatedContext(CORP_UID, { email: CORP_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_adm_sync").set(
      validSharedProjectPayload(
        ALICE_UID,
        ALICE_EMAIL,
        [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL],
        [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL],
        [ALICE_EMAIL, BOB_EMAIL],
        ts,
        [],
        { [ALICE_EMAIL]: "PLATINUM", [BOB_EMAIL]: "NORMAL" }
      )
    )
  );

  // Technician & Corporate cannot create workspaceConfig/admins
  await assertFails(
    daveDb.collection("workspaceConfig").doc("admins").set({
      ownerId: DAVE_UID,
      sourceProjectId: "proj_adm_sync",
      approverEmails: [DAVE_EMAIL],
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Gold Admin syncs workspaceConfig/admins with both Platinum & Gold emails
  await assertSucceeds(
    bobDb.collection("workspaceConfig").doc("admins").set({
      ownerId: BOB_UID,
      sourceProjectId: "proj_adm_sync",
      approverEmails: [ALICE_EMAIL, BOB_EMAIL],
      platinumEmails: [ALICE_EMAIL],
      updatedByEmail: BOB_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Corporate Admin submits standalone attendance & approval missing Gold/Platinum from its local adminEmails
  await assertSucceeds(
    corpDb.collection("standaloneAttendance").doc("corp_sa_1").set({
      ownerId: CORP_UID,
      userId: "member_corpsa",
      userEmail: CORP_EMAIL,
      userName: "Sofia Corp",
      markedByEmail: CORP_EMAIL,
      markedByName: "Sofia Corp",
      markedAtMillis: Date.now(),
      projectId: "standalone_oficina",
      projectName: "Oficina",
      projectCode: "005",
      workType: "OFICINA",
      modality: "NORMAL",
      memberEmails: [CORP_EMAIL],
      editorEmails: [CORP_EMAIL],
      adminEmails: [CORP_EMAIL],
      adminTiers: { [CORP_EMAIL]: "CORPORATE" },
      dateKey: "2026-12-08",
      displayDate: "08/12/2026",
      monthKey: "2026-12",
      entryTime: "08:30",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      manualTime: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  await assertSucceeds(
    corpDb.collection("standaloneApprovals").doc("corp_sreq_1").set({
      ownerId: CORP_UID,
      projectId: "standalone_oficina",
      projectName: "Oficina",
      projectCode: "005",
      memberEmails: [CORP_EMAIL],
      editorEmails: [CORP_EMAIL],
      adminEmails: [CORP_EMAIL],
      adminTiers: { [CORP_EMAIL]: "CORPORATE" },
      requestType: "ENTRY",
      status: "PENDING",
      requesterEmail: CORP_EMAIL,
      requesterName: "Sofia Corp",
      requesterRole: "ADMIN",
      targetUserEmail: CORP_EMAIL,
      targetUserName: "Sofia Corp",
      workType: "OFICINA",
      modality: "NORMAL",
      dateKey: "2026-12-08",
      displayDate: "08/12/2026",
      monthKey: "2026-12",
      entryTime: "08:30",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      manualTime: false,
      note: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Gold & Platinum can read & resolve Corporate standalone requests via isWorkspaceApproverAdmin()
  await assertSucceeds(bobDb.collection("standaloneAttendance").doc("corp_sa_1").get());
  await assertSucceeds(aliceDb.collection("standaloneApprovals").doc("corp_sreq_1").get());
  await assertSucceeds(
    bobDb.collection("standaloneApprovals").doc("corp_sreq_1").update({
      status: "APPROVED",
      resolvedByEmail: BOB_EMAIL,
      resolvedByName: "Bob Gold",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Normal technician Dave cannot list Corporate's unfiltered standalone attendance
  await assertFails(daveDb.collection("standaloneAttendance").get());
});

test("inventoryItems restricts Central Bodega management to Platinum/Bodeguero while letting Technicians/Gold update Consumables stock", async () => {
  const BOD_UID = "bod_inv_uid";
  const BOD_EMAIL = "bodinv@example.com";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bodDb = testEnv.authenticatedContext(BOD_UID, { email: BOD_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_inv_ref").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL, BOD_EMAIL], [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL], [ALICE_EMAIL, BOB_EMAIL], ts)
    )
  );
  await assertSucceeds(
    bobDb.collection("workspaceConfig").doc("admins").set({
      ownerId: BOB_UID,
      sourceProjectId: "proj_inv_ref",
      approverEmails: [ALICE_EMAIL, BOB_EMAIL],
      platinumEmails: [ALICE_EMAIL],
      bodegueroEmails: [BOD_EMAIL],
      updatedByEmail: BOB_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const validItem = (ownerUid, email) => ({
    ownerId: ownerUid,
    name: "Arnés Petzl Volt",
    code: "EPP-101",
    category: "EPP",
    quantity: 4,
    condition: "NUEVO",
    controlType: "CONTROLADO",
    controlReason: "BOTH",
    minStock: 2,
    expiryDate: "2027-06-30",
    expiryAlertDays: 30,
    photoUrl: "",
    notes: "Bodega central",
    createdByEmail: email,
    updatedByEmail: email,
    createdAt: ts,
    updatedAt: ts,
  });

  // Unauthenticated access denied
  await assertFails(unauthDb.collection("inventoryItems").get());

  // Invalid category or negative stock fails even for Platinum/Bodeguero
  await assertFails(
    aliceDb.collection("inventoryItems").doc("bad_cat").set({ ...validItem(ALICE_UID, ALICE_EMAIL), category: "OTRO_MALO" })
  );
  await assertFails(
    bodDb.collection("inventoryItems").doc("bad_qty").set({ ...validItem(BOD_UID, BOD_EMAIL), quantity: -2 })
  );

  // Technician (Dave) & Gold (Bob) cannot create non-warehouse catalog items once workspaceConfig/admins exists
  await assertFails(daveDb.collection("inventoryItems").doc("item_epp_dave").set(validItem(DAVE_UID, DAVE_EMAIL)));
  await assertFails(bobDb.collection("inventoryItems").doc("item_epp_bob").set(validItem(BOB_UID, BOB_EMAIL)));

  // Bodeguero (bodDb) and Platinum (aliceDb) can create, read, update, and delete Central Bodega items
  await assertSucceeds(bodDb.collection("inventoryItems").doc("item_epp_1").set(validItem(BOD_UID, BOD_EMAIL)));
  await assertSucceeds(daveDb.collection("inventoryItems").get());
  await assertSucceeds(
    aliceDb.collection("inventoryItems").doc("item_epp_1").update({
      quantity: 3,
      condition: "BUENO",
      updatedByEmail: ALICE_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Technician (Dave) & Gold (Bob) CANNOT edit EPP quantity directly; non-manager cannot delete
  await assertFails(
    daveDb.collection("inventoryItems").doc("item_epp_1").update({
      quantity: 1,
      updatedByEmail: DAVE_EMAIL,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertFails(bobDb.collection("inventoryItems").doc("item_epp_1").delete());

  // Bodeguero can delete Central Bodega items
  await assertSucceeds(bodDb.collection("inventoryItems").doc("item_epp_1").delete());
});

test("Inventory unit/brand/area, inventoryBrands, and project consumableLists enforce Firestore rules", async () => {
  const CORP_UID = "corp_cons_uid";
  const CORP_EMAIL = "corpcons@example.com";

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const corpDb = testEnv.authenticatedContext(CORP_UID, { email: CORP_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, BOB_EMAIL, CAROL_EMAIL, CORP_EMAIL];
  const editors = [ALICE_EMAIL, BOB_EMAIL, CORP_EMAIL];
  const admins = [ALICE_EMAIL, CORP_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [CORP_EMAIL]: "CORPORATE" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_cons_1").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers)
    )
  );

  // 1. Inventory item supports float quantities, unit (m2, lt, kg...), brand, and area ('Bodega'...)
  await assertSucceeds(
    bobDb.collection("inventoryItems").doc("inv_resina").set({
      ownerId: BOB_UID,
      name: "Resina Epóxica Estructural",
      code: "RES-01",
      category: "CONSUMIBLES",
      quantity: 25.5,
      unit: "lt",
      brand: "Sika",
      area: "Bodega",
      photoUrl: "",
      notes: "Tambor sellado",
      createdByEmail: BOB_EMAIL,
      updatedByEmail: BOB_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Invalid unit or invalid area is rejected
  await assertFails(
    bobDb.collection("inventoryItems").doc("inv_bad_unit").set({
      ownerId: BOB_UID,
      name: "Resina",
      code: "R-2",
      category: "CONSUMIBLES",
      quantity: 5,
      unit: "galon_invalido",
      brand: "Sika",
      area: "Bodega",
      photoUrl: "",
      notes: "",
      createdByEmail: BOB_EMAIL,
      updatedByEmail: BOB_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("inventoryItems").doc("inv_bad_area").set({
      ownerId: BOB_UID,
      name: "Resina",
      code: "R-3",
      category: "CONSUMIBLES",
      quantity: 5,
      unit: "lt",
      brand: "Sika",
      area: "Sucursal_Mala",
      photoUrl: "",
      notes: "",
      createdByEmail: BOB_EMAIL,
      updatedByEmail: BOB_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. inventoryBrands collection allows verified members to save reusable brands
  await assertSucceeds(
    bobDb.collection("inventoryBrands").doc("br_sika").set({
      ownerId: BOB_UID,
      name: "Sika",
      nameLower: "sika",
      createdByEmail: BOB_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(carolDb.collection("inventoryBrands").get());

  // 3. consumableLists subcollection allows assigned Editors/Technicians/Admins and blocks Invitado (Carol) and Corporate Admin
  const validList = (ownerUid, creatorEmail) => ({
    ownerId: ownerUid,
    projectId: "proj_cons_1",
    projectName: "San Pedro II - Reparación",
    projectCode: "PRJ-042",
    turbineNumber: "WTG-08",
    name: "Consumos Laminación Día 1",
    memberEmails: members,
    editorEmails: editors,
    bodegueroEmails: [],
    supervisorEmails: [],
    adminEmails: admins,
    items: [
      {
        id: "cli_1",
        seqOrder: 1,
        inventoryItemId: "inv_resina",
        name: "Resina Epóxica Estructural",
        code: "RES-01",
        brand: "Sika",
        photoUrl: "",
        unit: "lt",
        logs: [],
      },
    ],
    deleted: false,
    createdByEmail: creatorEmail,
    updatedByEmail: creatorEmail,
    createdAt: ts,
    updatedAt: ts,
  });

  // Invitado (Carol) cannot create a consumable list; Corporate Admin cannot create either
  await assertFails(
    carolDb.collection("projects").doc("proj_cons_1").collection("consumableLists").doc("cl_bad_carol").set(validList(ALICE_UID, CAROL_EMAIL))
  );
  await assertFails(
    corpDb.collection("projects").doc("proj_cons_1").collection("consumableLists").doc("cl_bad_corp").set(validList(ALICE_UID, CORP_EMAIL))
  );

  // Técnico Bob creates a consumable list and records daily usage with process + decimal quantity
  const listRef = bobDb.collection("projects").doc("proj_cons_1").collection("consumableLists").doc("cl_laminacion");
  await assertSucceeds(listRef.set(validList(ALICE_UID, BOB_EMAIL)));

  await assertSucceeds(
    listRef.update({
      items: [
        {
          id: "cli_1",
          seqOrder: 1,
          inventoryItemId: "inv_resina",
          name: "Resina Epóxica Estructural",
          code: "RES-01",
          brand: "Sika",
          photoUrl: "",
          unit: "kg",
          logs: [
            {
              id: "log_1",
              dateKey: "2026-12-08",
              displayDate: "08/12/2026",
              quantity: 2.5,
              unit: "kg",
              processName: "Laminación de Pala",
              recordedByEmail: BOB_EMAIL,
              recordedByName: "Bob",
              createdAtMillis: Date.now(),
            },
          ],
        },
      ],
      updatedByEmail: BOB_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Stock deducts from inventoryItems cleanly
  await assertSucceeds(
    bobDb.collection("inventoryItems").doc("inv_resina").update({
      quantity: 23.0,
      unit: "kg",
      updatedByEmail: BOB_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Corporate Admin cannot update consumableLists even though email is in adminEmails
  await assertFails(
    corpDb.collection("projects").doc("proj_cons_1").collection("consumableLists").doc("cl_laminacion").update({
      name: "Cambio no permitido",
      updatedByEmail: CORP_EMAIL,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Invitado (Carol) can read project consumableLists as member, cannot update or delete
  await assertSucceeds(carolDb.collection("projects").doc("proj_cons_1").collection("consumableLists").doc("cl_laminacion").get());
  await assertFails(carolDb.collection("projects").doc("proj_cons_1").collection("consumableLists").doc("cl_laminacion").delete());

  // Creator (Bob) or approver Admin (Alice) can delete consumable list
  await assertSucceeds(bobDb.collection("projects").doc("proj_cons_1").collection("consumableLists").doc("cl_laminacion").delete());
});

test("Differentiated warehouse movements, projectInventory, cart requests, and consumables condition exclusion enforce Firestore rules", async () => {
  const BOD_UID = "bod_diff_uid";
  const BOD_EMAIL = "boddiff@example.com";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bodDb = testEnv.authenticatedContext(BOD_UID, { email: BOD_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL, CAROL_EMAIL];
  const editors = [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL];
  const admins = [ALICE_EMAIL, BOB_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [BOB_EMAIL]: "NORMAL" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_wh_1").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers)
    )
  );
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("admins").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_wh_1",
      approverEmails: [ALICE_EMAIL, BOB_EMAIL],
      platinumEmails: [ALICE_EMAIL],
      bodegueroEmails: [BOD_EMAIL],
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 1. Consumables MUST reject non-empty condition in inventoryItems, projectInventory, and inventoryMovements
  await assertFails(
    bodDb.collection("inventoryItems").doc("bad_cons_cond").set({
      ownerId: BOD_UID,
      name: "Resina epóxica",
      code: "RES-99",
      category: "CONSUMIBLES",
      quantity: 10,
      unit: "lt",
      condition: "BUENO",
      photoUrl: "",
      notes: "",
      createdByEmail: BOD_EMAIL,
      updatedByEmail: BOD_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Valid consumable has condition == ""
  await assertSucceeds(
    bodDb.collection("inventoryItems").doc("inv_cons_ok").set({
      ownerId: BOD_UID,
      name: "Resina epóxica",
      code: "RES-99",
      category: "CONSUMIBLES",
      quantity: 20,
      unit: "lt",
      condition: "",
      controlType: "CONTROLADO",
      controlReason: "STOCK",
      minStock: 5,
      expiryDate: "2027-01-15",
      expiryAlertDays: 30,
      photoUrl: "",
      notes: "",
      createdByEmail: BOD_EMAIL,
      updatedByEmail: BOD_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Bodeguero logs INGRESO / EGRESO / DEVOLUCION movements (immutable ledger); Technician cannot create/delete movements
  const validMovement = (movType, extra = {}) => ({
    ownerId: BOD_UID,
    movementType: movType,
    inventoryItemId: "inv_taladro_1",
    itemName: "Taladro Bosch",
    itemCode: "HER-09",
    itemCategory: "HERRAMIENTAS",
    unit: "Unid",
    brand: "Bosch",
    quantity: 2,
    destinationType: "PROYECTO",
    projectId: "proj_wh_1",
    projectName: "Parque WTG Norte",
    projectCode: "PRJ-01",
    destinationDetail: "Parque WTG Norte",
    returnToTarget: "",
    previousCondition: "NUEVO",
    newCondition: "NUEVO",
    notes: "Despacho a obra",
    performedByEmail: BOD_EMAIL,
    performedByName: "Bodeguero",
    createdAtMillis: Date.now(),
    createdAt: ts,
    updatedAt: ts,
    ...extra,
  });

  await assertFails(
    daveDb.collection("inventoryMovements").doc("mov_bad_dave").set(
      validMovement("INGRESO", { ownerId: DAVE_UID, performedByEmail: DAVE_EMAIL, destinationType: "BODEGA" })
    )
  );
  await assertFails(
    bodDb.collection("inventoryMovements").doc("mov_bad_cons_cond").set(
      validMovement("INGRESO", { itemCategory: "CONSUMIBLES", newCondition: "DANADO", destinationType: "BODEGA" })
    )
  );
  await assertSucceeds(bodDb.collection("inventoryMovements").doc("mov_egr_1").set(validMovement("EGRESO")));
  await assertSucceeds(
    bodDb.collection("inventoryMovements").doc("mov_dev_1").set(
      validMovement("DEVOLUCION", { returnToTarget: "BODEGA", previousCondition: "BUENO", newCondition: "REGULAR" })
    )
  );
  // Ledger is immutable (no update or delete)
  await assertFails(bodDb.collection("inventoryMovements").doc("mov_egr_1").update({ quantity: 5 }));
  await assertFails(aliceDb.collection("inventoryMovements").doc("mov_egr_1").delete());

  // 3. projectInventory: Bodeguero can create even without direct project membership; Technician/Gold can read & update Consumables stock only
  const projInvRef = aliceDb.collection("projects").doc("proj_wh_1").collection("projectInventory").doc("inv_taladro_1");
  await assertSucceeds(
    bodDb.collection("projects").doc("proj_wh_1").collection("projectInventory").doc("inv_taladro_1").set({
      ownerId: ALICE_UID,
      projectId: "proj_wh_1",
      projectName: "Parque WTG Norte",
      projectCode: "PRJ-01",
      inventoryItemId: "inv_taladro_1",
      name: "Taladro Bosch",
      code: "HER-09",
      category: "HERRAMIENTAS",
      quantity: 2,
      unit: "Unid",
      brand: "Bosch",
      photoUrl: "",
      condition: "BUENO",
      controlType: "CONTROLADO",
      controlReason: "MAINTENANCE",
      notes: "",
      memberEmails: members,
      editorEmails: editors,
      bodegueroEmails: [],
      supervisorEmails: [],
      adminEmails: admins,
      lastMovementId: "mov_egr_1",
      updatedByEmail: BOD_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Bodeguero can read projectInventory across workspace
  await assertSucceeds(bodDb.collection("projects").doc("proj_wh_1").collection("projectInventory").get());
  // Technician can read assigned projectInventory, but cannot edit HERRAMIENTAS qty directly
  await assertSucceeds(projInvRef.get());
  await assertFails(
    daveDb.collection("projects").doc("proj_wh_1").collection("projectInventory").doc("inv_taladro_1").update({
      quantity: 10,
      updatedByEmail: DAVE_EMAIL,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Bodeguero CAN update non-consumable projectInventory items (qty + condition)
  await assertSucceeds(
    bodDb.collection("projects").doc("proj_wh_1").collection("projectInventory").doc("inv_taladro_1").update({
      quantity: 1,
      condition: "REGULAR",
      updatedByEmail: BOD_EMAIL,
      updatedAt: new Date(Date.now() - 400),
    })
  );
  // Reject non-empty condition on CONSUMIBLES in projectInventory
  await assertFails(
    bodDb.collection("projects").doc("proj_wh_1").collection("projectInventory").doc("inv_cons_ok").set({
      ownerId: ALICE_UID,
      projectId: "proj_wh_1",
      projectName: "Parque WTG Norte",
      inventoryItemId: "inv_cons_ok",
      name: "Resina epóxica",
      category: "CONSUMIBLES",
      quantity: 5,
      unit: "lt",
      condition: "NUEVO",
      memberEmails: members,
      editorEmails: editors,
      updatedByEmail: BOD_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Bodeguero creates valid CONSUMIBLES projectInventory (condition == ""), and Technician deducts stock cleanly
  await assertSucceeds(
    bodDb.collection("projects").doc("proj_wh_1").collection("projectInventory").doc("inv_cons_ok").set({
      ownerId: ALICE_UID,
      projectId: "proj_wh_1",
      projectName: "Parque WTG Norte",
      inventoryItemId: "inv_cons_ok",
      name: "Resina epóxica",
      category: "CONSUMIBLES",
      quantity: 5,
      unit: "lt",
      condition: "",
      memberEmails: members,
      editorEmails: editors,
      updatedByEmail: BOD_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    daveDb.collection("projects").doc("proj_wh_1").collection("projectInventory").doc("inv_cons_ok").update({
      quantity: 3.5,
      unit: "lt",
      updatedByEmail: DAVE_EMAIL,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // 4. inventoryRequests (cart): Technician/Gold creates PENDING & can cancel own; Guest blocked; Bodeguero resolves
  const reqPayload = (uid, email) => ({
    ownerId: uid,
    projectId: "proj_wh_1",
    projectName: "Parque WTG Norte",
    projectCode: "PRJ-01",
    turbineNumber: "WTG-04",
    memberEmails: members,
    editorEmails: editors,
    bodegueroEmails: [],
    supervisorEmails: [],
    adminEmails: admins,
    requesterEmail: email,
    requesterName: "Solicitante",
    requesterRole: "Técnico",
    status: "PENDING",
    lines: [{ id: "l1", isNewItemRequest: false, inventoryItemId: "inv_cons_ok", name: "Resina epóxica", unit: "lt", requestedQty: 4, approvedQty: 0 }],
    notes: "Urgente turno mañana",
    requestedAtMillis: Date.now(),
    resolvedAtMillis: 0,
    createdAt: ts,
    updatedAt: ts,
  });

  await assertFails(carolDb.collection("inventoryRequests").doc("req_carol").set(reqPayload(CAROL_UID, CAROL_EMAIL)));
  await assertSucceeds(daveDb.collection("inventoryRequests").doc("req_dave_1").set(reqPayload(DAVE_UID, DAVE_EMAIL)));
  await assertSucceeds(bobDb.collection("inventoryRequests").doc("req_bob_1").set(reqPayload(BOB_UID, BOB_EMAIL)));

  // Technician & Gold CANNOT approve/dispatch requests
  await assertFails(
    bobDb.collection("inventoryRequests").doc("req_dave_1").update({
      status: "APPROVED_DISPATCHED",
      resolvedByEmail: BOB_EMAIL,
      resolvedByName: "Gold",
      resolvedByRole: "Admin Gold",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bodeguero reads and approves/dispatches Technician's request
  await assertSucceeds(bodDb.collection("inventoryRequests").get());
  await assertSucceeds(
    bodDb.collection("inventoryRequests").doc("req_dave_1").update({
      status: "APPROVED_DISPATCHED",
      lines: [{ id: "l1", isNewItemRequest: false, inventoryItemId: "inv_cons_ok", name: "Resina epóxica", unit: "lt", requestedQty: 4, approvedQty: 4 }],
      resolvedByEmail: BOD_EMAIL,
      resolvedByName: "Bodeguero",
      resolvedByRole: "Bodeguero",
      resolutionNote: "Despachado",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Already resolved request cannot be deleted by requester, whereas requester's own PENDING request can be cancelled
  await assertFails(daveDb.collection("inventoryRequests").doc("req_dave_1").delete());
  await assertSucceeds(bobDb.collection("inventoryRequests").doc("req_bob_1").delete());
});

test("temporaryWarehouseKeeper grants Central Bodega & dispatch powers to Corporativo without granting admin approval rights", async () => {
  const CORP_TEMP_UID = "corp_temp_bod_uid";
  const CORP_TEMP_EMAIL = "corptemp@example.com";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const corpTempDb = testEnv.authenticatedContext(CORP_TEMP_UID, { email: CORP_TEMP_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, CORP_TEMP_EMAIL, DAVE_EMAIL];
  const editors = [ALICE_EMAIL, CORP_TEMP_EMAIL, DAVE_EMAIL];
  const admins = [ALICE_EMAIL, CORP_TEMP_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [CORP_TEMP_EMAIL]: "CORPORATE" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_temp_bod").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers)
    )
  );
  // bodegueroEmails contains the temporary Bodeguero synced by Platinum/Gold
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("admins").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_temp_bod",
      approverEmails: [ALICE_EMAIL],
      platinumEmails: [ALICE_EMAIL],
      bodegueroEmails: [CORP_TEMP_EMAIL],
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // WorkerProfile stores temporaryWarehouseKeeper = true and userCode
  await assertSucceeds(
    aliceDb.collection("workerProfiles").doc("wp_corp_temp").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_temp_bod",
      adminEmails: [ALICE_EMAIL],
      email: CORP_TEMP_EMAIL,
      displayName: "Sofia Bodega Temp",
      userCode: "CORP-TEMP-1",
      photoUrl: "",
      role: "ADMIN",
      adminTier: "CORPORATE",
      temporaryWarehouseKeeper: true,
      irataLevel: "",
      irataRenewalDate: "",
      gwoCert: "",
      gwoRenewalDate: "",
      driverLicense: "",
      notes: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Temporary Bodeguero CAN manage Central Bodega items & ledger movements
  await assertSucceeds(
    corpTempDb.collection("inventoryItems").doc("inv_temp_tool").set({
      ownerId: CORP_TEMP_UID,
      name: "Llave Dinamométrica",
      code: "HER-55",
      category: "HERRAMIENTAS",
      quantity: 3,
      unit: "Unid",
      condition: "NUEVO",
      controlType: "CONTROLADO",
      controlReason: "MAINTENANCE",
      minStock: 1,
      photoUrl: "",
      notes: "",
      createdByEmail: CORP_TEMP_EMAIL,
      updatedByEmail: CORP_TEMP_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    corpTempDb.collection("inventoryMovements").doc("mov_temp_1").set({
      ownerId: CORP_TEMP_UID,
      movementType: "EGRESO",
      inventoryItemId: "inv_temp_tool",
      itemName: "Llave Dinamométrica",
      itemCode: "HER-55",
      itemCategory: "HERRAMIENTAS",
      unit: "Unid",
      brand: "",
      quantity: 1,
      destinationType: "PROYECTO",
      projectId: "proj_temp_bod",
      projectName: "Parque Norte",
      projectCode: "PRJ-042",
      destinationDetail: "Parque Norte",
      returnToTarget: "",
      previousCondition: "NUEVO",
      newCondition: "NUEVO",
      notes: "",
      performedByEmail: CORP_TEMP_EMAIL,
      performedByName: "Sofia Bodega Temp",
      createdAtMillis: Date.now(),
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Technician creates cart request -> Temporary Bodeguero CAN approve/dispatch it
  await assertSucceeds(
    daveDb.collection("inventoryRequests").doc("req_dave_temp").set({
      ownerId: DAVE_UID,
      projectId: "proj_temp_bod",
      projectName: "Parque Norte",
      projectCode: "PRJ-042",
      turbineNumber: "WTG-01",
      memberEmails: members,
      editorEmails: editors,
      bodegueroEmails: [],
      supervisorEmails: [],
      adminEmails: admins,
      requesterEmail: DAVE_EMAIL,
      requesterName: "Dave",
      requesterRole: "Técnico",
      status: "PENDING",
      lines: [{ id: "l1", isNewItemRequest: false, inventoryItemId: "inv_temp_tool", name: "Llave Dinamométrica", unit: "Unid", requestedQty: 1, approvedQty: 0 }],
      notes: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    corpTempDb.collection("inventoryRequests").doc("req_dave_temp").update({
      status: "APPROVED_DISPATCHED",
      lines: [{ id: "l1", isNewItemRequest: false, inventoryItemId: "inv_temp_tool", name: "Llave Dinamométrica", unit: "Unid", requestedQty: 1, approvedQty: 1 }],
      resolvedByEmail: CORP_TEMP_EMAIL,
      resolvedByName: "Sofia Bodega Temp",
      resolvedByRole: "Corporativo · Bodeguero temp.",
      resolutionNote: "Entregado",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Corporativo + Bodeguero temporal STILL CANNOT approve/reject attendance approvalRequests
  await assertSucceeds(
    daveDb.collection("projects").doc("proj_temp_bod").collection("approvalRequests").doc("att_req_1").set({
      ownerId: ALICE_UID,
      projectId: "proj_temp_bod",
      projectName: "Parque Norte",
      projectCode: "PRJ-042",
      memberEmails: members,
      editorEmails: editors,
      bodegueroEmails: [],
      supervisorEmails: [],
      adminEmails: admins,
      requestType: "MANUAL_ENTRY",
      status: "PENDING",
      requesterEmail: DAVE_EMAIL,
      requesterName: "Dave",
      requesterRole: "EDITOR",
      targetRecordId: "",
      targetUserEmail: DAVE_EMAIL,
      targetUserName: "Dave",
      workType: "PROYECTO",
      modality: "NORMAL",
      dateKey: "2026-12-08",
      displayDate: "08/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "",
      originalSummary: "",
      holiday: false,
      note: "",
      resolvedByEmail: "",
      resolvedByName: "",
      resolvedByRole: "",
      resolutionNote: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    corpTempDb.collection("projects").doc("proj_temp_bod").collection("approvalRequests").doc("att_req_1").update({
      status: "APPROVED",
      resolvedByEmail: CORP_TEMP_EMAIL,
      resolvedByName: "Sofia",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Bodeguero is strictly read-only in consumableLists, Platinum/Gold/Tech edit only assigned projects, and Polipastos task voiceNotes preserve DB integrity", async () => {
  const BOD_UID = "bod_ro_uid";
  const BOD_EMAIL = "bodro@example.com";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bodDb = testEnv.authenticatedContext(BOD_UID, { email: BOD_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const outsiderDb = testEnv.authenticatedContext("outsider_uid", { email: "outsider@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, BOB_EMAIL, BOD_EMAIL, CAROL_EMAIL, DAVE_EMAIL];
  const editors = [ALICE_EMAIL, BOB_EMAIL, BOD_EMAIL, DAVE_EMAIL];
  const bodegueros = [BOD_EMAIL];
  const admins = [ALICE_EMAIL, BOB_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [BOB_EMAIL]: "NORMAL" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_hoist_vn").set({
      ...validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers, bodegueros),
      projectType: "POLIPASTO",
    })
  );
  // Secondary unassigned project where neither Alice (Platinum? No, Bob owns proj_unassigned) is member
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_other_owner").set(
      validSharedProjectPayload(BOB_UID, BOB_EMAIL, [BOB_EMAIL, DAVE_EMAIL], [BOB_EMAIL, DAVE_EMAIL], [BOB_EMAIL], ts, [], { [BOB_EMAIL]: "PLATINUM" })
    )
  );
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("admins").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_hoist_vn",
      approverEmails: [ALICE_EMAIL, BOB_EMAIL],
      platinumEmails: [ALICE_EMAIL],
      bodegueroEmails: [BOD_EMAIL],
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 1. Official Bodeguero CANNOT create, update, or delete consumableLists (even if listed in bodegueroEmails or workspaceConfig/admins),
  //    whereas assigned Technician (Dave) CAN create & log daily usage, and Bodeguero CAN view read-only.
  const makeListPayload = (creatorEmail, items = []) => ({
    ownerId: ALICE_UID,
    projectId: "proj_hoist_vn",
    projectName: "San Pedro II",
    projectCode: "PRJ-042",
    turbineNumber: "WTG-01",
    name: "Insumos Pala",
    memberEmails: members,
    editorEmails: editors,
    bodegueroEmails: bodegueros,
    supervisorEmails: [],
    adminEmails: admins,
    items,
    deleted: false,
    createdByEmail: creatorEmail,
    updatedByEmail: creatorEmail,
    createdAt: ts,
    updatedAt: ts,
  });

  await assertFails(
    bodDb.collection("projects").doc("proj_hoist_vn").collection("consumableLists").doc("cl_bod_denied").set(
      makeListPayload(BOD_EMAIL)
    )
  );
  const daveListRef = daveDb.collection("projects").doc("proj_hoist_vn").collection("consumableLists").doc("cl_dave_ok");
  await assertSucceeds(daveListRef.set(makeListPayload(DAVE_EMAIL)));

  // Bodeguero CAN read it, CANNOT log consumption or delete it
  await assertSucceeds(bodDb.collection("projects").doc("proj_hoist_vn").collection("consumableLists").doc("cl_dave_ok").get());
  await assertFails(
    bodDb.collection("projects").doc("proj_hoist_vn").collection("consumableLists").doc("cl_dave_ok").update({
      name: "Modificado por Bodeguero",
      updatedByEmail: BOD_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(bodDb.collection("projects").doc("proj_hoist_vn").collection("consumableLists").doc("cl_dave_ok").delete());

  // Unassigned user (Alice is Platinum globally, NOT assigned to proj_other_owner) CANNOT create consumableLists in proj_other_owner
  await assertFails(
    aliceDb.collection("projects").doc("proj_other_owner").collection("consumableLists").doc("cl_unassigned").set({
      ...makeListPayload(ALICE_EMAIL),
      ownerId: BOB_UID,
      projectId: "proj_other_owner",
      memberEmails: [BOB_EMAIL, DAVE_EMAIL],
      editorEmails: [BOB_EMAIL, DAVE_EMAIL],
      bodegueroEmails: [],
      adminEmails: [BOB_EMAIL],
    })
  );

  // 2. Polipastos task voiceNotes subcollection
  const taskRef = aliceDb.collection("projects").doc("proj_hoist_vn").collection("tasks").doc("wtg_01");
  await assertSucceeds(
    taskRef.set({
      ...validSharedTaskPayload(ALICE_UID, "proj_hoist_vn", members, editors, admins, ts),
      bodegueroEmails: bodegueros,
    })
  );

  const validVoiceNote = (email, name = "Dave") => ({
    ownerId: ALICE_UID,
    projectId: "proj_hoist_vn",
    taskId: "wtg_01",
    memberEmails: members,
    editorEmails: editors,
    bodegueroEmails: bodegueros,
    supervisorEmails: [],
    adminEmails: admins,
    authorEmail: email,
    authorName: name,
    mimeType: "audio/mp4",
    audioBase64: "AAAAIGZ0eXBtcDQyAAAAAGlzb21tcDQy",
    durationMs: 4200,
    createdAtMillis: Date.now(),
    deleted: false,
    deletedAtMillis: 0,
    deletedByEmail: "",
    createdAt: ts,
    updatedAt: ts,
  });

  // Viewer (Carol) & outsider CANNOT create voice note
  await assertFails(carolDb.collection("projects").doc("proj_hoist_vn").collection("tasks").doc("wtg_01").collection("voiceNotes").doc("vn_carol").set(validVoiceNote(CAROL_EMAIL, "Carol")));
  await assertFails(outsiderDb.collection("projects").doc("proj_hoist_vn").collection("tasks").doc("wtg_01").collection("voiceNotes").doc("vn_out").set(validVoiceNote("outsider@example.com", "Out")));

  // Assigned editor (Dave) creates voice note
  const daveVoiceRef = daveDb.collection("projects").doc("proj_hoist_vn").collection("tasks").doc("wtg_01").collection("voiceNotes").doc("vn_1");
  await assertSucceeds(daveVoiceRef.set(validVoiceNote(DAVE_EMAIL, "Dave")));

  // ALL assigned members (including Viewer Carol, Bodeguero, Gold Bob, Platinum Alice) CAN listen/read; outsider CANNOT
  await assertSucceeds(carolDb.collection("projects").doc("proj_hoist_vn").collection("tasks").doc("wtg_01").collection("voiceNotes").doc("vn_1").get());
  await assertSucceeds(carolDb.collection("projects").doc("proj_hoist_vn").collection("tasks").doc("wtg_01").collection("voiceNotes").where("memberEmails", "array-contains", CAROL_EMAIL).get());
  await assertSucceeds(bodDb.collection("projects").doc("proj_hoist_vn").collection("tasks").doc("wtg_01").collection("voiceNotes").doc("vn_1").get());
  await assertFails(outsiderDb.collection("projects").doc("proj_hoist_vn").collection("tasks").doc("wtg_01").collection("voiceNotes").doc("vn_1").get());

  // Task progress/observation update does NOT touch or destroy voiceNotes
  await assertSucceeds(
    daveDb.collection("projects").doc("proj_hoist_vn").collection("tasks").doc("wtg_01").update({
      firstPartDate: "2026-12-09",
      observation: "Revisado cableado",
      progressPercent: 50,
      updatedAt: new Date(Date.now() - 800),
    })
  );
  const persistedVn = await assertSucceeds(daveVoiceRef.get());
  if (!persistedVn.exists || persistedVn.data().audioBase64 !== "AAAAIGZ0eXBtcDQyAAAAAGlzb21tcDQy") {
    throw new Error("Voice note integrity failed after task update");
  }

  // Viewer (Carol) CANNOT soft-delete or hard-delete Dave's voice note; author Dave CAN soft-delete
  await assertFails(
    carolDb.collection("projects").doc("proj_hoist_vn").collection("tasks").doc("wtg_01").collection("voiceNotes").doc("vn_1").update({
      deleted: true,
      deletedAtMillis: Date.now(),
      deletedByEmail: CAROL_EMAIL,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    daveVoiceRef.update({
      deleted: true,
      deletedAtMillis: Date.now(),
      deletedByEmail: DAVE_EMAIL,
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("inventoryItems location & groupName and inventoryBackups chunks enforce Central Warehouse permissions", async () => {
  const BOD_UID = "bod_excel_uid";
  const BOD_EMAIL = "bodexcel@example.com";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bodDb = testEnv.authenticatedContext(BOD_UID, { email: BOD_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_wh_excel").set(
      validSharedProjectPayload(
        ALICE_UID,
        ALICE_EMAIL,
        [ALICE_EMAIL, BOD_EMAIL, DAVE_EMAIL],
        [ALICE_EMAIL, BOD_EMAIL, DAVE_EMAIL],
        [ALICE_EMAIL],
        ts,
        [],
        { [ALICE_EMAIL]: "PLATINUM" },
        [BOD_EMAIL]
      )
    )
  );
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("admins").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_wh_excel",
      approverEmails: [ALICE_EMAIL],
      platinumEmails: [ALICE_EMAIL],
      bodegueroEmails: [BOD_EMAIL],
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Valid location + groupName on inventoryItems
  const itemRef = bodDb.collection("inventoryItems").doc("inv_mosq_1");
  await assertSucceeds(
    itemRef.set({
      ownerId: BOD_UID,
      name: "Mosqueton Acero",
      code: "01249K01220925",
      category: "ACCESORIOS",
      quantity: 1,
      unit: "Unid",
      brand: "Singingrock",
      area: "Bodega",
      location: "2A",
      groupName: "Mosquetones",
      condition: "NUEVO",
      controlType: "CONTROLADO",
      controlReason: "STOCK",
      minStock: 0,
      manufacturingDate: "",
      expiryDate: "",
      expiryAlertDays: 30,
      photoUrl: "",
      notes: "",
      createdByEmail: BOD_EMAIL,
      updatedByEmail: BOD_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Oversized location (> 60) fails
  await assertFails(
    itemRef.update({
      location: "X".repeat(61),
      updatedByEmail: BOD_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Technician CANNOT group items or read/create warehouse backups
  await assertFails(
    daveDb.collection("inventoryItems").doc("inv_mosq_1").update({
      groupName: "OtroGrupo",
      updatedByEmail: DAVE_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertFails(daveDb.collection("inventoryBackups").get());
  await assertFails(
    daveDb.collection("inventoryBackups").doc("bkp_bad").set({
      ownerId: DAVE_UID,
      sourceFileName: "Inventario.xlsx",
      itemCount: 1,
      brandCount: 1,
      chunkCount: 1,
      replaceExisting: false,
      restoredAtMillis: 0,
      createdByEmail: DAVE_EMAIL,
      createdByName: "Dave",
      createdAtMillis: Date.now(),
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Bodeguero CAN create atomic backup header + chunk, read, stamp restore, and delete
  const backupRef = bodDb.collection("inventoryBackups").doc("bkp_wh_1");
  const chunkRef = backupRef.collection("chunks").doc("chunk_0");
  await assertSucceeds(
    backupRef.set({
      ownerId: BOD_UID,
      sourceFileName: "Control_Inventario_Aerogeneradores.xlsx",
      itemCount: 1,
      brandCount: 1,
      chunkCount: 1,
      replaceExisting: false,
      restoredAtMillis: 0,
      createdByEmail: BOD_EMAIL,
      createdByName: "Bodeguero",
      createdAtMillis: Date.now(),
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    chunkRef.set({
      ownerId: BOD_UID,
      backupId: "bkp_wh_1",
      chunkIndex: 0,
      items: [{ id: "inv_mosq_1", name: "Mosqueton Acero", location: "2A" }],
      brands: [{ name: "Singingrock", nameLower: "singingrock" }],
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(aliceDb.collection("inventoryBackups").get());
  await assertSucceeds(aliceDb.collection("inventoryBackups").doc("bkp_wh_1").collection("chunks").get());
  await assertSucceeds(
    aliceDb.collection("inventoryBackups").doc("bkp_wh_1").update({
      restoredAtMillis: Date.now(),
      restoredByEmail: ALICE_EMAIL,
      updatedAt: new Date(Date.now() - 800),
    })
  );
  await assertSucceeds(chunkRef.delete());
  await assertSucceeds(backupRef.delete());
});

test("Voice notes allow newly added project members to list, draft consumable lists promote to original, and pending ENTRY accepts exitTime", async () => {
  const NEW_MEMBER_UID = "new_mem_uid";
  const NEW_MEMBER_EMAIL = "newmember@example.com";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const newMemberDb = testEnv.authenticatedContext(NEW_MEMBER_UID, { email: NEW_MEMBER_EMAIL, email_verified: true }).firestore();
  const outsiderDb = testEnv.authenticatedContext("out_uid_2", { email: "outsider2@example.com", email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  // Project starts with Alice + Dave (not NEW_MEMBER yet)
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_vn_draft").set(
      validSharedProjectPayload(
        ALICE_UID,
        ALICE_EMAIL,
        [ALICE_EMAIL, DAVE_EMAIL],
        [ALICE_EMAIL, DAVE_EMAIL],
        [ALICE_EMAIL],
        ts
      )
    )
  );
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_vn_draft").collection("tasks").doc("wtg_01").set(
      validSharedTaskPayload(
        ALICE_UID,
        "proj_vn_draft",
        [ALICE_EMAIL, DAVE_EMAIL],
        [ALICE_EMAIL, DAVE_EMAIL],
        [ALICE_EMAIL],
        ts
      )
    )
  );

  // Dave creates a voice note when only Alice & Dave were members
  await assertSucceeds(
    daveDb.collection("projects").doc("proj_vn_draft").collection("tasks").doc("wtg_01").collection("voiceNotes").doc("vn_pre").set({
      ownerId: ALICE_UID,
      projectId: "proj_vn_draft",
      taskId: "wtg_01",
      memberEmails: [ALICE_EMAIL, DAVE_EMAIL],
      editorEmails: [ALICE_EMAIL, DAVE_EMAIL],
      bodegueroEmails: [],
      supervisorEmails: [],
      adminEmails: [ALICE_EMAIL],
      authorEmail: DAVE_EMAIL,
      authorName: "Dave",
      mimeType: "audio/mp4",
      audioBase64: "AAAAIGZ0eXBtcDQyAAAAAGlzb21tcDQy",
      durationMs: 3200,
      createdAtMillis: Date.now(),
      deleted: false,
      deletedAtMillis: 0,
      deletedByEmail: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Alice adds NEW_MEMBER to the project document (even before syncing subcollection voiceNotes)
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_vn_draft").update({
      memberEmails: [ALICE_EMAIL, DAVE_EMAIL, NEW_MEMBER_EMAIL],
      editorEmails: [ALICE_EMAIL, DAVE_EMAIL, NEW_MEMBER_EMAIL],
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Newly added member CAN list and read pre-existing voiceNotes directly; outsider CANNOT
  await assertSucceeds(
    newMemberDb.collection("projects").doc("proj_vn_draft").collection("tasks").doc("wtg_01").collection("voiceNotes").get()
  );
  await assertFails(
    outsiderDb.collection("projects").doc("proj_vn_draft").collection("tasks").doc("wtg_01").collection("voiceNotes").get()
  );

  // Dave creates a draft consumable list (draft: true) and promotes it to Original (draft: false)
  const draftListRef = daveDb.collection("projects").doc("proj_vn_draft").collection("consumableLists").doc("cl_draft_1");
  await assertSucceeds(
    draftListRef.set({
      ownerId: ALICE_UID,
      projectId: "proj_vn_draft",
      projectName: "Parque Norte",
      projectCode: "PRJ-042",
      turbineNumber: "WTG-03",
      name: "Borrador Pintura",
      draft: true,
      memberEmails: [ALICE_EMAIL, DAVE_EMAIL, NEW_MEMBER_EMAIL],
      editorEmails: [ALICE_EMAIL, DAVE_EMAIL, NEW_MEMBER_EMAIL],
      bodegueroEmails: [],
      supervisorEmails: [],
      adminEmails: [ALICE_EMAIL],
      items: [],
      deleted: false,
      createdByEmail: DAVE_EMAIL,
      updatedByEmail: DAVE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Promote draft -> original (updates draft: false + linked items)
  await assertSucceeds(
    draftListRef.update({
      draft: false,
      items: [
        {
          id: "cli_1",
          seqOrder: 1,
          inventoryItemId: "inv_item_1",
          name: "Pintura RAL 7035",
          code: "7035",
          brand: "Mankiewicz",
          photoUrl: "",
          unit: "Unid",
          logs: [],
        },
      ],
      updatedByEmail: DAVE_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Pending ENTRY approval request accepts attaching exitTime by requester/target, but NOT self-approving status
  const reqRef = daveDb.collection("projects").doc("proj_vn_draft").collection("approvalRequests").doc("req_entry_1");
  await assertSucceeds(
    reqRef.set({
      ownerId: ALICE_UID,
      projectId: "proj_vn_draft",
      projectName: "Parque Norte",
      projectCode: "PRJ-042",
      memberEmails: [ALICE_EMAIL, DAVE_EMAIL, NEW_MEMBER_EMAIL],
      editorEmails: [ALICE_EMAIL, DAVE_EMAIL, NEW_MEMBER_EMAIL],
      adminEmails: [ALICE_EMAIL],
      requestType: "ENTRY",
      status: "PENDING",
      requesterEmail: DAVE_EMAIL,
      requesterName: "Dave",
      targetUserEmail: DAVE_EMAIL,
      targetUserName: "Dave",
      targetUserCode: "COD-DAVE",
      workType: "PROYECTO",
      modality: "NORMAL",
      dateKey: "2026-12-09",
      displayDate: "09/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      note: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    reqRef.update({
      exitTime: "18:00",
      manualTime: false,
      updatedAt: new Date(Date.now() - 900),
    })
  );
  await assertFails(
    reqRef.update({
      status: "APPROVED",
      resolvedByEmail: DAVE_EMAIL,
      resolvedByName: "Dave",
      resolvedByRole: "EDITOR",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Standalone approval request with targetUserCode + attach exitTime
  const saReqRef = daveDb.collection("standaloneApprovals").doc("sa_req_entry_1");
  await assertSucceeds(
    saReqRef.set({
      ownerId: DAVE_UID,
      projectId: "standalone_bodega",
      projectName: "Bodega Central",
      projectCode: "",
      memberEmails: [DAVE_EMAIL],
      editorEmails: [DAVE_EMAIL],
      adminEmails: [ALICE_EMAIL],
      requestType: "ENTRY",
      status: "PENDING",
      requesterEmail: DAVE_EMAIL,
      requesterName: "Dave",
      targetUserEmail: DAVE_EMAIL,
      targetUserName: "Dave",
      targetUserCode: "COD-DAVE",
      workType: "BODEGA",
      modality: "NORMAL",
      dateKey: "2026-12-09",
      displayDate: "09/12/2026",
      monthKey: "2026-12",
      entryTime: "08:15",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      note: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    saReqRef.update({
      exitTime: "17:45",
      manualTime: false,
      updatedAt: new Date(Date.now() - 800),
    })
  );
});

test("Repair TaskStage rules allow plannedDate and calendar workDays while preserving technician progress updates", async () => {
  const adminDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const techDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 2000);
  const members = [ALICE_EMAIL, BOB_EMAIL];
  const editors = [ALICE_EMAIL, BOB_EMAIL];
  const admins = [ALICE_EMAIL];

  await adminDb.collection("projects").doc("proj_rep_cal").set(
    validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts)
  );
  const taskRef = adminDb.collection("projects").doc("proj_rep_cal").collection("tasks").doc("pala_1");
  await assertSucceeds(
    taskRef.set({
      ...validSharedTaskPayload(ALICE_UID, "proj_rep_cal", members, editors, admins, ts),
      title: "Pala A",
      stages: [
        {
          stageId: "st_1",
          name: "Lijado",
          completed: true,
          completedDate: "04/12/2026",
          workDays: [
            { date: "03/12/2026", note: "Inicio lijado borde ataque" },
            { date: "04/12/2026", note: "Terminación grano fino" },
          ],
        },
        {
          stageId: "st_2",
          name: "Gelcoat",
          completed: false,
          completedDate: "",
          plannedDate: "15/12/2026",
          workDays: [{ date: "05/12/2026", note: "Preparación ambiente" }],
        },
      ],
      progressPercent: 50,
    })
  );

  // Tech toggles completion while preserving existing plannedDate / workDays
  await assertSucceeds(
    techDb.collection("projects").doc("proj_rep_cal").collection("tasks").doc("pala_1").update({
      stages: [
        {
          stageId: "st_1",
          name: "Lijado",
          completed: true,
          completedDate: "04/12/2026",
          workDays: [
            { date: "03/12/2026", note: "Inicio lijado borde ataque" },
            { date: "04/12/2026", note: "Terminación grano fino" },
          ],
        },
        {
          stageId: "st_2",
          name: "Gelcoat",
          completed: true,
          completedDate: "09/12/2026",
          workDays: [{ date: "05/12/2026", note: "Preparación ambiente" }],
        },
      ],
      progressPercent: 100,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Invalid workDays entry missing required 'date' fails validation
  await assertFails(
    adminDb.collection("projects").doc("proj_rep_cal").collection("tasks").doc("pala_1").update({
      stages: [
        {
          stageId: "st_1",
          name: "Lijado",
          completed: true,
          completedDate: "04/12/2026",
          workDays: [{ note: "Sin fecha" }],
        },
      ],
      updatedAt: new Date(Date.now() - 400),
    })
  );
});

test("Approval inbox parity: VIEWER/Invitado submits project request matching parent memberEmails/editorEmails, and Gold/Platinum workspace approver reads & resolves standaloneApprovals", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const supDb = testEnv.authenticatedContext(SUP_UID, { email: SUP_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 2000);

  const members = [ALICE_EMAIL, DAVE_EMAIL, SUP_EMAIL, CAROL_EMAIL];
  const editors = [ALICE_EMAIL, DAVE_EMAIL, SUP_EMAIL]; // Carol is VIEWER (Invitado)
  const admins = [ALICE_EMAIL, DAVE_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [DAVE_EMAIL]: "NORMAL" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_inbox_par").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [SUP_EMAIL], adminTiers)
    )
  );

  const baseReq = {
    ownerId: ALICE_UID,
    projectId: "proj_inbox_par",
    projectName: "San Pedro II",
    projectCode: "PRJ-042",
    requestType: "ENTRY",
    status: "PENDING",
    requesterEmail: CAROL_EMAIL,
    requesterName: "Carol",
    requesterRole: "VIEWER",
    targetUserEmail: CAROL_EMAIL,
    targetUserName: "Carol",
    targetUserCode: "COD-CAROL",
    workType: "PROYECTO",
    modality: "NORMAL",
    dateKey: "2026-12-10",
    displayDate: "10/12/2026",
    monthKey: "2026-12",
    entryTime: "08:05",
    lunchTime: "",
    exitTime: "",
    holiday: false,
    note: "",
    requestedAtMillis: Date.now(),
    resolvedAtMillis: 0,
    createdAt: ts,
    updatedAt: ts,
  };

  // Mutating parent editorEmails to include VIEWER Carol fails matchesParentMember
  await assertFails(
    carolDb.collection("projects").doc("proj_inbox_par").collection("approvalRequests").doc("req_carol_bad").set({
      ...baseReq,
      memberEmails: members,
      editorEmails: [...editors, CAROL_EMAIL],
      adminEmails: admins,
    })
  );

  // Preserving exact parent memberEmails/editorEmails allows VIEWER Carol to create request
  const carolReqRef = carolDb.collection("projects").doc("proj_inbox_par").collection("approvalRequests").doc("req_carol_ok");
  await assertSucceeds(
    carolReqRef.set({
      ...baseReq,
      memberEmails: members,
      editorEmails: editors,
      supervisorEmails: [SUP_EMAIL],
      adminEmails: admins,
    })
  );

  // Supervisor CANNOT approve Carol's ENTRY (only Gold/Platinum Admin can authorize); Gold Admin Dave CAN approve it
  await assertFails(
    supDb.collection("projects").doc("proj_inbox_par").collection("approvalRequests").doc("req_carol_ok").update({
      status: "APPROVED",
      resolvedByEmail: SUP_EMAIL,
      resolvedByName: "Sup",
      resolvedByRole: "SUPERVISOR",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    daveDb.collection("projects").doc("proj_inbox_par").collection("approvalRequests").doc("req_carol_ok").update({
      status: "APPROVED",
      resolvedByEmail: DAVE_EMAIL,
      resolvedByName: "Dave",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Workspace admins doc grants Platinum (Alice) and Gold (Dave) workspace-wide approval rights
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("admins").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_inbox_par",
      approverEmails: [ALICE_EMAIL, DAVE_EMAIL],
      platinumEmails: [ALICE_EMAIL],
      bodegueroEmails: [BOB_EMAIL],
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Non-normalized entryTime ("8:05") fails regex validation
  await assertFails(
    bobDb.collection("standaloneApprovals").doc("sa_bob_bad_time").set({
      ...baseReq,
      ownerId: BOB_UID,
      projectId: "standalone_bodega",
      projectName: "Bodega Central",
      projectCode: "",
      requesterEmail: BOB_EMAIL,
      requesterName: "Bob",
      requesterRole: "BODEGUERO",
      targetUserEmail: BOB_EMAIL,
      targetUserName: "Bob",
      workType: "BODEGA",
      memberEmails: [BOB_EMAIL],
      editorEmails: [BOB_EMAIL],
      adminEmails: [ALICE_EMAIL],
      entryTime: "8:05",
    })
  );

  // Valid normalized standalone request submitted by Bodeguero Bob (even if adminEmails lacks Dave)
  await assertSucceeds(
    bobDb.collection("standaloneApprovals").doc("sa_bob_inbox").set({
      ...baseReq,
      ownerId: BOB_UID,
      projectId: "standalone_bodega",
      projectName: "Bodega Central",
      projectCode: "",
      requesterEmail: BOB_EMAIL,
      requesterName: "Bob",
      requesterRole: "BODEGUERO",
      targetUserEmail: BOB_EMAIL,
      targetUserName: "Bob",
      workType: "BODEGA",
      memberEmails: [BOB_EMAIL],
      editorEmails: [BOB_EMAIL],
      adminEmails: [ALICE_EMAIL],
      entryTime: "08:05",
    })
  );

  // Gold workspace approver Dave reads unfiltered pending standaloneApprovals and approves it
  await assertSucceeds(
    daveDb.collection("standaloneApprovals").where("status", "==", "PENDING").get()
  );
  await assertSucceeds(
    daveDb.collection("standaloneApprovals").doc("sa_bob_inbox").update({
      status: "APPROVED",
      resolvedByEmail: DAVE_EMAIL,
      resolvedByName: "Dave",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Regular VIEWER Carol cannot read Bob's standalone approval request
  await assertFails(
    carolDb.collection("standaloneApprovals").doc("sa_bob_inbox").get()
  );
});

test("Attendance hardening: userEmail list/exit visibility on stale memberEmails, approvalRequests requester/target read, and append-only attendanceEvents audit", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 2000);

  const initialMembers = [ALICE_EMAIL, BOB_EMAIL];
  const initialEditors = [ALICE_EMAIL, BOB_EMAIL];
  const admins = [ALICE_EMAIL];

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_att_hard").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, initialMembers, initialEditors, admins, ts)
    )
  );

  // Alice marks group ENTRY for Bob via normal client write (must match parent memberEmails)
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_att_hard").collection("attendance").doc("bob_norm_2026-12-09").set({
      ownerId: ALICE_UID,
      userId: "member_bob_at_example_com",
      userEmail: BOB_EMAIL,
      userName: "Bob",
      userCode: "TEC-02",
      markedByEmail: ALICE_EMAIL,
      markedByName: "Alice",
      markedAtMillis: Date.now(),
      projectId: "proj_att_hard",
      projectName: "San Pedro II - Reparación",
      projectCode: "PRJ-042",
      workType: "PROYECTO",
      modality: "NORMAL",
      memberEmails: initialMembers,
      editorEmails: initialEditors,
      adminEmails: admins,
      dateKey: "2026-12-09",
      displayDate: "09/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Simulate an attendance doc whose memberEmails fell out of sync (Bob missing from doc memberEmails).
  // Bob MUST still be able to list by userEmail, close his own open shift (Action 2), and store Action 4 telegramExitMessageId.
  const bobDocId = "bob_at_example_com_2026-12-10";
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("projects").doc("proj_att_hard").collection("attendance").doc(bobDocId).set({
      ownerId: ALICE_UID,
      userId: "member_bob_at_example_com",
      userEmail: BOB_EMAIL,
      userName: "Bob",
      userCode: "TEC-02",
      markedByEmail: ALICE_EMAIL,
      markedByName: "Alice",
      markedAtMillis: Date.now(),
      projectId: "proj_att_hard",
      projectName: "San Pedro II - Reparación",
      projectCode: "PRJ-042",
      workType: "PROYECTO",
      modality: "NORMAL",
      memberEmails: [ALICE_EMAIL], // Bob missing from doc memberEmails
      editorEmails: [ALICE_EMAIL],
      adminEmails: admins,
      dateKey: "2026-12-10",
      displayDate: "10/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // Bob lists his own attendance docs via secondary self-email query even when omitted from doc.memberEmails
  const selfAttSnap = await assertSucceeds(
    bobDb.collection("projects").doc("proj_att_hard").collection("attendance")
      .where("userEmail", "==", BOB_EMAIL)
      .get()
  );
  if (selfAttSnap.size < 1) throw new Error("Expected Bob to see his own attendance doc via userEmail query");
  const bobStaleVisible = selfAttSnap.docs.some((d) => d.id === bobDocId);
  if (!bobStaleVisible) throw new Error("Expected Bob to see stale-memberEmails attendance doc via userEmail query");

  // Bob closes his own open shift (Action 2) and writes telegramExitMessageId (Action 4)
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_att_hard").collection("attendance").doc(bobDocId).update({
      exitTime: "18:00",
      markedByEmail: BOB_EMAIL,
      markedByName: "Bob",
      markedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_att_hard").collection("attendance").doc(bobDocId).update({
      telegramExitMessageId: 4242,
      updatedAt: new Date(Date.now() - 400),
    })
  );

  // Once closed (exitTime != ''), non-approver Bob CANNOT overwrite entryTime or exitTime
  await assertFails(
    bobDb.collection("projects").doc("proj_att_hard").collection("attendance").doc(bobDocId).update({
      exitTime: "19:00",
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // Approval request with stale memberEmails remains readable via targetUserEmail or requesterEmail queries
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("projects").doc("proj_att_hard").collection("approvalRequests").doc("req_stale_target").set({
      ownerId: ALICE_UID,
      projectId: "proj_att_hard",
      projectName: "San Pedro II - Reparación",
      projectCode: "PRJ-042",
      memberEmails: [ALICE_EMAIL],
      editorEmails: [ALICE_EMAIL],
      adminEmails: admins,
      requestType: "ENTRY",
      status: "PENDING",
      requesterEmail: ALICE_EMAIL,
      requesterName: "Alice",
      requesterRole: "ADMIN",
      targetRecordId: "",
      targetUserEmail: BOB_EMAIL,
      targetUserName: "Bob",
      targetUserCode: "TEC-02",
      workType: "PROYECTO",
      modality: "NORMAL",
      dateKey: "2026-12-10",
      displayDate: "10/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      note: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  const targetReqSnap = await assertSucceeds(
    bobDb.collection("projects").doc("proj_att_hard").collection("approvalRequests")
      .where("targetUserEmail", "==", BOB_EMAIL)
      .get()
  );
  if (targetReqSnap.size !== 1) throw new Error("Expected Bob to query PENDING request by targetUserEmail");

  // Unrelated Carol cannot read Bob's request
  await assertFails(
    carolDb.collection("projects").doc("proj_att_hard").collection("approvalRequests").doc("req_stale_target").get()
  );

  // Append-only project attendanceEvents: verified project member can create, cannot forge actorEmail, cannot update or delete
  const eventPayload = {
    ownerId: ALICE_UID,
    projectId: "proj_att_hard",
    recordId: bobDocId,
    actorEmail: BOB_EMAIL,
    actorName: "Bob",
    targetUserEmail: BOB_EMAIL,
    targetUserCode: "TEC-02",
    targetUserName: "Bob",
    action: "EXIT",
    timeHhMm: "18:00",
    lunchTime: "",
    dateKey: "2026-12-10",
    displayDate: "10/12/2026",
    monthKey: "2026-12",
    workType: "PROYECTO",
    source: "DIRECT",
    holiday: false,
    manualTime: false,
    latitude: -33.45,
    longitude: -70.66,
    note: "",
    memberEmails: initialMembers,
    adminEmails: admins,
    createdAtMillis: Date.now(),
    createdAt: ts,
  };
  const evRef = bobDb.collection("projects").doc("proj_att_hard").collection("attendanceEvents").doc("ev_bob_exit_1");
  await assertSucceeds(evRef.set(eventPayload));
  await assertFails(
    bobDb.collection("projects").doc("proj_att_hard").collection("attendanceEvents").doc("ev_forged").set({
      ...eventPayload,
      actorEmail: ALICE_EMAIL,
    })
  );
  await assertFails(evRef.update({ timeHhMm: "20:00" }));
  await assertFails(evRef.delete());

  // Append-only standaloneAttendanceEvents: owner/target can create, cannot tamper or delete
  const saEvRef = bobDb.collection("standaloneAttendanceEvents").doc("sa_ev_bob_1");
  await assertSucceeds(
    saEvRef.set({
      ...eventPayload,
      ownerId: BOB_UID,
      projectId: "standalone_bodega",
      workType: "BODEGA",
      memberEmails: [BOB_EMAIL],
    })
  );
  await assertFails(saEvRef.update({ note: "Alterado" }));
  await assertFails(saEvRef.delete());
});

test("Project attendanceExemptEmails: Admin/Owner can exempt any member including owner; non-admin cannot", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);
  const members = [ALICE_EMAIL, BOB_EMAIL];
  const editors = [ALICE_EMAIL, BOB_EMAIL];
  const admins = [ALICE_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_exempt").set({
      ...validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers),
      attendanceExemptEmails: [],
    })
  );

  // Admin/Owner Alice can mark herself (Platinum/Owner) as attendance-exempt
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_exempt").update({
      attendanceExemptEmails: [ALICE_EMAIL],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Non-admin Bob cannot modify attendanceExemptEmails
  await assertFails(
    bobDb.collection("projects").doc("proj_exempt").update({
      attendanceExemptEmails: [],
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Repair calibration and preRepairWorkDays: Platinum/Gold can set pre-repair days & lower calibrated percents; invalid bounds & lower roles rejected", async () => {
  const GOLD_UID = "gold_cal_111";
  const GOLD_EMAIL = "gold@example.com";
  const TECH_UID = "tech_cal_222";
  const TECH_EMAIL = "tech@example.com";
  const SUP_UID = "sup_cal_333";
  const SUP_EMAIL = "sup@example.com";

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const goldDb = testEnv.authenticatedContext(GOLD_UID, { email: GOLD_EMAIL, email_verified: true }).firestore();
  const techDb = testEnv.authenticatedContext(TECH_UID, { email: TECH_EMAIL, email_verified: true }).firestore();
  const supDb = testEnv.authenticatedContext(SUP_UID, { email: SUP_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, GOLD_EMAIL, SUP_EMAIL, TECH_EMAIL];
  const editors = [ALICE_EMAIL, GOLD_EMAIL, SUP_EMAIL, TECH_EMAIL];
  const admins = [ALICE_EMAIL, GOLD_EMAIL];
  const adminTiers = {
    [ALICE_EMAIL]: "PLATINUM",
    [GOLD_EMAIL]: "GOLD",
  };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_cal").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [SUP_EMAIL], adminTiers)
    )
  );

  const taskRef = aliceDb.collection("projects").doc("proj_cal").collection("tasks").doc("task_cal_1");
  await assertSucceeds(
    taskRef.set({
      ...validSharedTaskPayload(ALICE_UID, "proj_cal", members, editors, admins, ts),
      supervisorEmails: [SUP_EMAIL],
      preRepairWorkDays: [
        { date: "01/12/2026", note: "Acceso y montaje previo", calibratedPercent: 5.5 },
      ],
      calibratedProgressPercent: 18.5,
    })
  );

  // Gold admin CAN update preRepairWorkDays, lower unit calibratedProgressPercent, and per-stage/day calibratedPercent
  await assertSucceeds(
    goldDb.collection("projects").doc("proj_cal").collection("tasks").doc("task_cal_1").update({
      preRepairWorkDays: [
        { date: "30/11/2026", note: "Movilización", calibratedPercent: 4.0 },
        { date: "01/12/2026", note: "Acceso previo", calibratedPercent: 8.5 },
      ],
      stages: [
        {
          stageId: "s1",
          name: "Lijado",
          completed: true,
          completedDate: "03/12/2026",
          calibratedPercent: 18.5,
          workDays: [
            { date: "02/12/2026", note: "Inicio", calibratedPercent: 12.0 },
            { date: "03/12/2026", note: "Cierre lijado", calibratedPercent: 18.5 },
          ],
        },
        { stageId: "s2", name: "Gelcoat", completed: false },
      ],
      progressPercent: 50,
      calibratedProgressPercent: 18.5,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Platinum admin CAN edit title and add a stage (Action 1) even with preRepairWorkDays & calibration present
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_cal").collection("tasks").doc("task_cal_1").update({
      title: "Pala Calibrada",
      stages: [
        {
          stageId: "s1",
          name: "Lijado",
          completed: true,
          completedDate: "03/12/2026",
          calibratedPercent: 18.5,
          workDays: [
            { date: "02/12/2026", note: "Inicio", calibratedPercent: 12.0 },
            { date: "03/12/2026", note: "Cierre lijado", calibratedPercent: 18.5 },
          ],
        },
        { stageId: "s2", name: "Gelcoat", completed: false },
        { stageId: "s3", name: "Acabado", completed: false, plannedDate: "20/12/2026" },
      ],
      updatedAt: new Date(Date.now() - 950),
    })
  );

  // Out-of-bounds calibratedProgressPercent (> 100 or < 0) rejected even for Platinum
  await assertFails(
    aliceDb.collection("projects").doc("proj_cal").collection("tasks").doc("task_cal_1").update({
      calibratedProgressPercent: 105,
      updatedAt: new Date(Date.now() - 900),
    })
  );
  await assertFails(
    aliceDb.collection("projects").doc("proj_cal").collection("tasks").doc("task_cal_1").update({
      calibratedProgressPercent: -1,
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // Supervisor and Technician CANNOT modify preRepairWorkDays or calibratedProgressPercent
  await assertFails(
    supDb.collection("projects").doc("proj_cal").collection("tasks").doc("task_cal_1").update({
      calibratedProgressPercent: 99,
      updatedAt: new Date(Date.now() - 800),
    })
  );
  await assertFails(
    techDb.collection("projects").doc("proj_cal").collection("tasks").doc("task_cal_1").update({
      preRepairWorkDays: [{ date: "29/11/2026", note: "No autorizado" }],
      updatedAt: new Date(Date.now() - 800),
    })
  );
});

test("workspaceConfig/attendanceSettings supports per-user userSettings map restricted to Platinum/Gold Admins", async () => {
  const CORP_UID = "corp_att_cfg";
  const CORP_EMAIL = "corp_cfg@example.com";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const goldDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const supDb = testEnv.authenticatedContext(SUP_UID, { email: SUP_EMAIL, email_verified: true }).firestore();
  const corpDb = testEnv.authenticatedContext(CORP_UID, { email: CORP_EMAIL, email_verified: true }).firestore();
  const techDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_att_cfg").set(
      validSharedProjectPayload(
        ALICE_UID,
        ALICE_EMAIL,
        [ALICE_EMAIL, BOB_EMAIL, SUP_EMAIL, CORP_EMAIL, CAROL_EMAIL],
        [ALICE_EMAIL, BOB_EMAIL, SUP_EMAIL, CAROL_EMAIL],
        [ALICE_EMAIL, BOB_EMAIL, CORP_EMAIL],
        ts,
        [SUP_EMAIL],
        { [ALICE_EMAIL]: "PLATINUM", [BOB_EMAIL]: "NORMAL", [CORP_EMAIL]: "CORPORATE" }
      )
    )
  );
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("admins").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_att_cfg",
      approverEmails: [ALICE_EMAIL, BOB_EMAIL],
      platinumEmails: [ALICE_EMAIL],
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const payload = {
    ownerId: ALICE_UID,
    sourceProjectId: "proj_att_cfg",
    showViaje: false,
    showCongreso: true,
    showCurso: false,
    showOficina: true,
    userSettings: {
      [CAROL_EMAIL]: { showViaje: false, showCongreso: false, showCurso: true, showOficina: false },
    },
    updatedByEmail: ALICE_EMAIL,
    createdAt: ts,
    updatedAt: ts,
  };

  await assertFails(corpDb.collection("workspaceConfig").doc("attendanceSettings").set(payload));
  await assertFails(supDb.collection("workspaceConfig").doc("attendanceSettings").set(payload));
  await assertFails(techDb.collection("workspaceConfig").doc("attendanceSettings").set(payload));

  await assertSucceeds(aliceDb.collection("workspaceConfig").doc("attendanceSettings").set(payload));
  await assertFails(
    aliceDb.collection("workspaceConfig").doc("attendanceSettings").update({
      showOficina: "invalid",
      updatedByEmail: ALICE_EMAIL,
      updatedAt: new Date(Date.now() - 1200),
    })
  );
  await assertSucceeds(
    goldDb.collection("workspaceConfig").doc("attendanceSettings").update({
      showOficina: false,
      userSettings: {
        [CAROL_EMAIL]: { showViaje: false, showCongreso: false, showCurso: false, showOficina: false },
      },
      updatedByEmail: BOB_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(techDb.collection("workspaceConfig").doc("attendanceSettings").get());
});

test("Exit-only attendance without GPS, teammate closing PENDING ENTRY request, and >30 member crew resilience", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  // Build a 35-member project (> old 30 cap)
  const extraEmails = Array.from({ length: 32 }, (_, i) => `crew${i + 1}@example.com`);
  const members = [ALICE_EMAIL, BOB_EMAIL, CAROL_EMAIL, ...extraEmails];
  const editors = [ALICE_EMAIL, BOB_EMAIL, CAROL_EMAIL, ...extraEmails];
  const admins = [ALICE_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_resilient").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, [], adminTiers)
    )
  );

  // 1. Exit-only attendance without prior entryTime and without GPS coordinates succeeds on 35-member project
  const exitOnlyRef = bobDb.collection("projects").doc("proj_resilient").collection("attendance").doc("bob_at_example_com_2026-12-11");
  await assertSucceeds(
    exitOnlyRef.set({
      ownerId: ALICE_UID,
      userId: BOB_UID,
      userEmail: BOB_EMAIL,
      userName: "Bob",
      userCode: "TEC-02",
      markedByEmail: BOB_EMAIL,
      markedByName: "Bob",
      markedAtMillis: Date.now(),
      projectId: "proj_resilient",
      projectName: "San Pedro II - Reparación",
      projectCode: "PRJ-042",
      workType: "PROYECTO",
      modality: "NORMAL",
      memberEmails: members,
      editorEmails: editors,
      adminEmails: admins,
      dateKey: "2026-12-11",
      displayDate: "11/12/2026",
      monthKey: "2026-12",
      entryTime: "",
      lunchTime: "",
      exitTime: "18:15",
      holiday: false,
      manualTime: false,
      note: "Sin ingreso visible y sin GPS",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Team leader Carol creates PENDING ENTRY request for Bob; Bob and/or teammate can attach exitTime cleanly without mutating entryTime
  const reqRef = carolDb.collection("projects").doc("proj_resilient").collection("approvalRequests").doc("req_team_open");
  await assertSucceeds(
    reqRef.set({
      ownerId: ALICE_UID,
      projectId: "proj_resilient",
      projectName: "San Pedro II - Reparación",
      projectCode: "PRJ-042",
      memberEmails: members,
      editorEmails: editors,
      adminEmails: admins,
      requestType: "ENTRY",
      status: "PENDING",
      requesterEmail: CAROL_EMAIL,
      requesterName: "Carol",
      requesterRole: "EDITOR",
      targetRecordId: "",
      targetUserEmail: BOB_EMAIL,
      targetUserName: "Bob",
      workType: "PROYECTO",
      modality: "NORMAL",
      dateKey: "2026-12-12",
      displayDate: "12/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "",
      originalSummary: "",
      holiday: false,
      manualTime: false,
      note: "",
      resolvedByEmail: "",
      resolvedByName: "",
      resolvedByRole: "",
      resolutionNote: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Non-member Dave CANNOT attach exit to Bob's request
  await assertFails(
    daveDb.collection("projects").doc("proj_resilient").collection("approvalRequests").doc("req_team_open").update({
      exitTime: "18:00",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Bob CAN attach his exitTime even when Carol created the request
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_resilient").collection("approvalRequests").doc("req_team_open").update({
      exitTime: "18:05",
      note: "Salida offline",
      updatedAt: new Date(Date.now() - 900),
    })
  );

  // Bob CANNOT alter entryTime on that PENDING request
  await assertFails(
    bobDb.collection("projects").doc("proj_resilient").collection("approvalRequests").doc("req_team_open").update({
      entryTime: "07:00",
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Non-approver Bob CANNOT approve the request
  await assertFails(
    bobDb.collection("projects").doc("proj_resilient").collection("approvalRequests").doc("req_team_open").update({
      status: "APPROVED",
      resolvedByEmail: BOB_EMAIL,
      resolvedByName: "Bob",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 700),
    })
  );

  // 3. Exit-only PENDING approvalRequest (entryTime: "", exitTime: "18:20") succeeds
  const exitOnlyReqRef = bobDb.collection("projects").doc("proj_resilient").collection("approvalRequests").doc("req_exit_only");
  await assertSucceeds(
    exitOnlyReqRef.set({
      ownerId: ALICE_UID,
      projectId: "proj_resilient",
      projectName: "San Pedro II - Reparación",
      projectCode: "PRJ-042",
      memberEmails: members,
      editorEmails: editors,
      adminEmails: admins,
      requestType: "ENTRY",
      status: "PENDING",
      requesterEmail: BOB_EMAIL,
      requesterName: "Bob",
      requesterRole: "EDITOR",
      targetRecordId: "",
      targetUserEmail: BOB_EMAIL,
      targetUserName: "Bob",
      workType: "PROYECTO",
      modality: "NORMAL",
      dateKey: "2026-12-13",
      displayDate: "13/12/2026",
      monthKey: "2026-12",
      entryTime: "",
      lunchTime: "",
      exitTime: "18:20",
      originalSummary: "",
      holiday: false,
      manualTime: false,
      note: "Salida offline sin ingreso local",
      resolvedByEmail: "",
      resolvedByName: "",
      resolvedByRole: "",
      resolutionNote: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
});

test("Direct project inventory entry, expanded movement variables, and consumableTemplates enforce Bodeguero/Platinum/Gold-only rules", async () => {
  const BOD_UID = "bod_direct_uid";
  const BOD_EMAIL = "boddirect@example.com";
  const CORP_UID = "corp_direct_uid";
  const CORP_EMAIL = "corpdirect@example.com";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const supDb = testEnv.authenticatedContext(SUP_UID, { email: SUP_EMAIL, email_verified: true }).firestore();
  const bodDb = testEnv.authenticatedContext(BOD_UID, { email: BOD_EMAIL, email_verified: true }).firestore();
  const corpDb = testEnv.authenticatedContext(CORP_UID, { email: CORP_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  // Alice = Platinum, Bob = Gold (NORMAL), Dave = Editor/Técnico, Sup = Supervisor, Corp = Corporate Admin, Carol = Viewer, Bod = Official Bodeguero
  const members = [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL, SUP_EMAIL, CORP_EMAIL, CAROL_EMAIL];
  const editors = [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL, SUP_EMAIL, CORP_EMAIL];
  const admins = [ALICE_EMAIL, BOB_EMAIL, CORP_EMAIL];
  const supervisors = [SUP_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [BOB_EMAIL]: "NORMAL", [CORP_EMAIL]: "CORPORATE" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_direct_inv").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, editors, admins, ts, supervisors, adminTiers)
    )
  );
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("admins").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_direct_inv",
      approverEmails: [ALICE_EMAIL, BOB_EMAIL],
      platinumEmails: [ALICE_EMAIL],
      bodegueroEmails: [BOD_EMAIL],
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  const directItemPayload = (uid, actorEmail, originType, docRef = "", supplier = "") => ({
    ownerId: ALICE_UID,
    projectId: "proj_direct_inv",
    projectName: "San Pedro II - Reparación",
    projectCode: "PRJ-042",
    inventoryItemId: `direct_${originType.toLowerCase()}_${uid}`,
    name: "Peel ply 450mm",
    code: "PL-450",
    category: "CONSUMIBLES",
    quantity: 50,
    unit: "m",
    brand: "Gurit",
    photoUrl: "",
    condition: "",
    controlType: "NORMAL",
    controlReason: "",
    notes: "Ingreso directo terreno",
    originType,
    documentRef: docRef,
    supplierName: supplier,
    reconciledWithWarehouse: originType === "COMPRA_DIRECTA",
    memberEmails: members,
    editorEmails: editors,
    bodegueroEmails: [],
    supervisorEmails: supervisors,
    adminEmails: admins,
    lastMovementId: "mov_dir_1",
    updatedByEmail: actorEmail,
    createdAt: ts,
    updatedAt: ts,
  });

  // 1. Gold Admin (Bob), Platinum (Alice), and Bodeguero (Bod) CAN perform Direct Project Inventory Entry
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_direct_inv").collection("projectInventory")
      .doc(`direct_compra_directa_${BOB_UID}`)
      .set(directItemPayload(BOB_UID, BOB_EMAIL, "COMPRA_DIRECTA", "FAC-1042", "Comercial Sur"))
  );
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_direct_inv").collection("projectInventory")
      .doc(`direct_bodega_sin_descuento_${ALICE_UID}`)
      .set(directItemPayload(ALICE_UID, ALICE_EMAIL, "BODEGA_SIN_DESCUENTO", "", "Bodega Central (s/desc)"))
  );
  await assertSucceeds(
    bodDb.collection("projects").doc("proj_direct_inv").collection("projectInventory")
      .doc(`direct_bodega_sin_descuento_${BOD_UID}`)
      .set(directItemPayload(BOD_UID, BOD_EMAIL, "BODEGA_SIN_DESCUENTO", "", "Bodega Central"))
  );

  // Gold Admin (Bob) CAN update direct projectInventory item (e.g. increment quantity or mark reconciledWithWarehouse)
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_direct_inv").collection("projectInventory")
      .doc(`direct_compra_directa_${BOB_UID}`)
      .update({
        quantity: 75,
        reconciledWithWarehouse: true,
        updatedByEmail: BOB_EMAIL,
        updatedAt: new Date(Date.now() - 1000),
      })
  );

  // 2. Technician (Dave), Supervisor (Sup), Corporate Admin (Corp), and Viewer (Carol) CANNOT create direct projectInventory items
  await assertFails(
    daveDb.collection("projects").doc("proj_direct_inv").collection("projectInventory")
      .doc(`direct_compra_directa_${DAVE_UID}`)
      .set(directItemPayload(DAVE_UID, DAVE_EMAIL, "COMPRA_DIRECTA"))
  );
  await assertFails(
    supDb.collection("projects").doc("proj_direct_inv").collection("projectInventory")
      .doc(`direct_compra_directa_${SUP_UID}`)
      .set(directItemPayload(SUP_UID, SUP_EMAIL, "COMPRA_DIRECTA"))
  );
  await assertFails(
    corpDb.collection("projects").doc("proj_direct_inv").collection("projectInventory")
      .doc(`direct_compra_directa_${CORP_UID}`)
      .set(directItemPayload(CORP_UID, CORP_EMAIL, "COMPRA_DIRECTA"))
  );
  await assertFails(
    carolDb.collection("projects").doc("proj_direct_inv").collection("projectInventory")
      .doc(`direct_compra_directa_${CAROL_UID}`)
      .set(directItemPayload(CAROL_UID, CAROL_EMAIL, "COMPRA_DIRECTA"))
  );

  // 3. Direct project entry audit movement: Gold Admin CAN log COMPRA_DIRECTA_PROYECTO / BODEGA_SIN_DESCUENTO with affectWarehouseStock: false
  const directMovementPayload = (uid, email, reason, extra = {}) => ({
    ownerId: uid,
    movementType: "INGRESO",
    inventoryItemId: `direct_compra_directa_${BOB_UID}`,
    itemName: "Peel ply 450mm",
    itemCode: "PL-450",
    itemCategory: "CONSUMIBLES",
    unit: "m",
    brand: "Gurit",
    quantity: 50,
    destinationType: "PROYECTO",
    movementReason: reason,
    originType: reason === "BODEGA_SIN_DESCUENTO" ? "BODEGA_SIN_DESCUENTO" : "COMPRA_DIRECTA",
    affectWarehouseStock: false,
    documentRef: "FAC-1042",
    counterparty: "Comercial Sur",
    projectId: "proj_direct_inv",
    projectName: "San Pedro II - Reparación",
    projectCode: "PRJ-042",
    destinationDetail: "Compra directa proyecto",
    returnToTarget: "",
    previousCondition: "",
    newCondition: "",
    notes: "Sin paso por Bodega Central",
    performedByEmail: email,
    performedByName: "Actor",
    createdAtMillis: Date.now(),
    createdAt: ts,
    updatedAt: ts,
    ...extra,
  });

  await assertSucceeds(
    bobDb.collection("inventoryMovements").doc("mov_direct_gold_ok")
      .set(directMovementPayload(BOB_UID, BOB_EMAIL, "COMPRA_DIRECTA_PROYECTO"))
  );
  await assertSucceeds(
    bobDb.collection("inventoryMovements").doc("mov_direct_gold_bodega_sdesc")
      .set(directMovementPayload(BOB_UID, BOB_EMAIL, "BODEGA_SIN_DESCUENTO"))
  );

  // Gold Admin CANNOT forge a central warehouse movement (affectWarehouseStock: true or destinationType: BODEGA or reason: VENTA)
  await assertFails(
    bobDb.collection("inventoryMovements").doc("mov_gold_bad_central")
      .set(directMovementPayload(BOB_UID, BOB_EMAIL, "COMPRA", { destinationType: "BODEGA", affectWarehouseStock: true }))
  );
  await assertFails(
    bobDb.collection("inventoryMovements").doc("mov_gold_bad_venta")
      .set(directMovementPayload(BOB_UID, BOB_EMAIL, "VENTA", { movementType: "EGRESO", destinationType: "OTRO", affectWarehouseStock: true }))
  );

  // Technician, Supervisor, Corporate Admin CANNOT log direct project entry movements
  await assertFails(
    daveDb.collection("inventoryMovements").doc("mov_direct_dave_denied")
      .set(directMovementPayload(DAVE_UID, DAVE_EMAIL, "COMPRA_DIRECTA_PROYECTO"))
  );
  await assertFails(
    supDb.collection("inventoryMovements").doc("mov_direct_sup_denied")
      .set(directMovementPayload(SUP_UID, SUP_EMAIL, "COMPRA_DIRECTA_PROYECTO"))
  );
  await assertFails(
    corpDb.collection("inventoryMovements").doc("mov_direct_corp_denied")
      .set(directMovementPayload(CORP_UID, CORP_EMAIL, "COMPRA_DIRECTA_PROYECTO"))
  );

  // Bodeguero CAN log expanded VENTA / DEVOLUCION_PROVEEDOR / BAJA_MERMA movements
  await assertSucceeds(
    bodDb.collection("inventoryMovements").doc("mov_bod_venta").set({
      ownerId: BOD_UID,
      movementType: "EGRESO",
      inventoryItemId: "inv_item_1",
      itemName: "Kit Top Coat 1kg",
      itemCode: "TC-1",
      itemCategory: "CONSUMIBLES",
      unit: "set",
      brand: "Gurit",
      quantity: 2,
      destinationType: "OTRO",
      movementReason: "VENTA",
      originType: "BODEGA_CENTRAL",
      affectWarehouseStock: true,
      documentRef: "BOL-9801",
      counterparty: "Cliente Eólico SpA",
      destinationDetail: "Venta directa",
      notes: "Venta autorizada",
      performedByEmail: BOD_EMAIL,
      performedByName: "Bodeguero",
      createdAtMillis: Date.now(),
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 4. consumableTemplates CRUD: Dave creates template, everyone reads, owner/admin updates, Dave deletes
  await assertSucceeds(
    daveDb.collection("consumableTemplates").doc("tpl_blade_std").set({
      ownerId: DAVE_UID,
      name: "Estándar Palas CORE-TEC",
      description: "Consumibles diarios reparación",
      categoryLabel: "Laminación",
      items: [
        { name: "Peel ply 450mm", unit: "m", code: "", brand: "" },
        { name: "Breather Fab 400mm 150g", unit: "m", code: "", brand: "" },
      ],
      createdByEmail: DAVE_EMAIL,
      updatedByEmail: DAVE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(bobDb.collection("consumableTemplates").doc("tpl_blade_std").get());
  await assertFails(
    carolDb.collection("consumableTemplates").doc("tpl_blade_std").update({
      name: "Cambio no autorizado",
      updatedByEmail: CAROL_EMAIL,
      updatedAt: new Date(Date.now() - 800),
    })
  );
  await assertSucceeds(
    daveDb.collection("consumableTemplates").doc("tpl_blade_std").update({
      name: "Estándar Palas v2",
      updatedByEmail: DAVE_EMAIL,
      updatedAt: new Date(Date.now() - 800),
    })
  );
  await assertSucceeds(daveDb.collection("consumableTemplates").doc("tpl_blade_std").delete());
});

test("Attendance approval hardening: 005 Oficina approval with approvedBy fields, empty adminEmails, parent project admin fallback, disabled->enabled approver toggle, and double-resolution block", async () => {
  const ts = new Date(Date.now() - 2000);
  const CORP_UID = "corp_eyubith_111";
  const CORP_EMAIL = "eyubith@example.com";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const corpDb = testEnv.authenticatedContext(CORP_UID, { email: CORP_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("projects").doc("proj_att_parent_fb").set({
      ownerId: ALICE_UID,
      ownerEmail: ALICE_EMAIL,
      name: "Parque Eólico Sur",
      code: "PRJ-777",
      projectType: "REPARACION",
      memberEmails: [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL],
      editorEmails: [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL],
      adminEmails: [ALICE_EMAIL, BOB_EMAIL],
      adminTiers: { [ALICE_EMAIL]: "PLATINUM", [BOB_EMAIL]: "NORMAL" },
      deleted: false,
      createdAt: ts,
      updatedAt: ts,
    });
    // Child approval request created BEFORE Bob was added to adminEmails on the child doc
    await db.collection("projects").doc("proj_att_parent_fb").collection("approvalRequests").doc("req_parent_fb").set({
      ownerId: ALICE_UID,
      projectId: "proj_att_parent_fb",
      projectName: "Parque Eólico Sur",
      projectCode: "PRJ-777",
      memberEmails: [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL],
      editorEmails: [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL],
      adminEmails: [],
      requestType: "ENTRY",
      status: "PENDING",
      requesterEmail: DAVE_EMAIL,
      requesterName: "Dave Técnico",
      requesterRole: "EDITOR",
      targetUserEmail: DAVE_EMAIL,
      targetUserName: "Dave Técnico",
      workType: "PROYECTO",
      modality: "NORMAL",
      dateKey: "2026-12-16",
      displayDate: "16/12/2026",
      monthKey: "2026-12",
      entryTime: "08:15",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      manualTime: false,
      note: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    });
    // Workspace config initially lists Alice in platinumEmails and Bob as disabled attendance approver
    await db.collection("workspaceConfig").doc("admins").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_att_parent_fb",
      approverEmails: [BOB_EMAIL],
      platinumEmails: [ALICE_EMAIL],
      bodegueroEmails: [],
      disabledAttendanceApproverEmails: [BOB_EMAIL],
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // 1. Corporate user sends standalone 005 Oficina request with empty adminEmails (stale local context)
  await assertSucceeds(
    corpDb.collection("standaloneApprovals").doc("sreq_oficina_005").set({
      ownerId: CORP_UID,
      projectId: "standalone_oficina",
      projectName: "Oficina",
      projectCode: "005",
      memberEmails: [CORP_EMAIL],
      editorEmails: [CORP_EMAIL],
      adminEmails: [],
      requestType: "ENTRY",
      status: "PENDING",
      requesterEmail: CORP_EMAIL,
      requesterName: "Eyubith Cristina Solano",
      requesterRole: "ADMIN",
      targetUserEmail: CORP_EMAIL,
      targetUserName: "Eyubith Cristina Solano",
      userCode: "ADM-01",
      targetUserCode: "ADM-01",
      workType: "OFICINA",
      modality: "NORMAL",
      dateKey: "2026-12-16",
      displayDate: "16/12/2026",
      monthKey: "2026-12",
      entryTime: "09:09",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      manualTime: false,
      latitude: -42.379061,
      longitude: -73.661123,
      note: "",
      resolvedByEmail: "",
      resolvedByName: "",
      resolvedByRole: "",
      resolutionNote: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 2. Disabled Gold approver (Bob) CANNOT approve standalone or project requests while in disabledAttendanceApproverEmails
  await assertFails(
    bobDb.collection("standaloneApprovals").doc("sreq_oficina_005").update({
      status: "APPROVED",
      resolvedByEmail: BOB_EMAIL,
      resolvedByName: "Bob Gold",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("projects").doc("proj_att_parent_fb").collection("approvalRequests").doc("req_parent_fb").update({
      status: "APPROVED",
      resolvedByEmail: BOB_EMAIL,
      resolvedByName: "Bob Gold",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: ts,
    })
  );

  // 3. Alice (listed only in platinumEmails) CAN approve standalone 005 Oficina request AND create standaloneAttendance with approvedByEmail/Name
  await assertSucceeds(
    aliceDb.collection("standaloneAttendance").doc("sa_eyubith_2026-12-16").set({
      ownerId: CORP_UID,
      userId: "member_corp_at_example_com",
      userEmail: CORP_EMAIL,
      userCode: "ADM-01",
      userName: "Eyubith Cristina Solano",
      markedByEmail: CORP_EMAIL,
      markedByName: "Eyubith Cristina Solano",
      markedAtMillis: Date.now(),
      approvedByEmail: ALICE_EMAIL,
      approvedByName: "Alice Platinum",
      projectId: "standalone_oficina",
      projectCode: "005",
      projectName: "Oficina",
      workType: "OFICINA",
      modality: "NORMAL",
      memberEmails: [CORP_EMAIL, ALICE_EMAIL],
      editorEmails: [CORP_EMAIL, ALICE_EMAIL],
      adminEmails: [],
      dateKey: "2026-12-16",
      displayDate: "16/12/2026",
      monthKey: "2026-12",
      entryTime: "09:09",
      lunchTime: "",
      exitTime: "",
      entryLat: -42.379061,
      entryLon: -73.661123,
      holiday: false,
      manualTime: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("standaloneApprovals").doc("sreq_oficina_005").update({
      status: "APPROVED",
      resolvedByEmail: ALICE_EMAIL,
      resolvedByName: "Alice Platinum",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: ts,
    })
  );

  // 4. Re-enable Bob in workspaceConfig/admins -> Bob CAN now approve parent project fallback request AND double-resolution on already APPROVED standalone is blocked
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("admins").update({
      disabledAttendanceApproverEmails: [],
      updatedByEmail: ALICE_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Collision guard: Bob CANNOT re-approve or reject an already APPROVED standalone request
  await assertFails(
    bobDb.collection("standaloneApprovals").doc("sreq_oficina_005").update({
      status: "REJECTED",
      resolvedByEmail: BOB_EMAIL,
      resolvedByName: "Bob Gold",
      resolvedByRole: "ADMIN",
      resolutionNote: "Offline stale reject",
      resolvedAtMillis: Date.now(),
      updatedAt: ts,
    })
  );

  // Bob CAN now read & approve req_parent_fb via parent project admin fallback & create attendance with approvedByEmail/Name
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_att_parent_fb").collection("approvalRequests").doc("req_parent_fb").get()
  );
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_att_parent_fb").collection("attendance").doc("att_dave_2026-12-16").set({
      ownerId: ALICE_UID,
      userId: DAVE_UID,
      userEmail: DAVE_EMAIL,
      userName: "Dave Técnico",
      markedByEmail: DAVE_EMAIL,
      markedByName: "Dave Técnico",
      markedAtMillis: Date.now(),
      approvedByEmail: BOB_EMAIL,
      approvedByName: "Bob Gold",
      projectId: "proj_att_parent_fb",
      projectCode: "PRJ-777",
      projectName: "Parque Eólico Sur",
      workType: "PROYECTO",
      modality: "NORMAL",
      memberEmails: [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL],
      editorEmails: [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL],
      adminEmails: [],
      dateKey: "2026-12-16",
      displayDate: "16/12/2026",
      monthKey: "2026-12",
      entryTime: "08:15",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      manualTime: false,
      note: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    bobDb.collection("projects").doc("proj_att_parent_fb").collection("approvalRequests").doc("req_parent_fb").update({
      status: "APPROVED",
      resolvedByEmail: BOB_EMAIL,
      resolvedByName: "Bob Gold",
      resolvedByRole: "ADMIN",
      resolutionNote: "",
      resolvedAtMillis: Date.now(),
      updatedAt: ts,
    })
  );

  // Dave (Technician) CANNOT overwrite another user's approvedBy fields
  await assertFails(
    daveDb.collection("projects").doc("proj_att_parent_fb").collection("attendance").doc("att_dave_2026-12-16").update({
      approvedByEmail: DAVE_EMAIL,
      approvedByName: "Dave",
      exitTime: "18:00",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Rendición de Gastos: Platinum-only workspaceConfig/expenseSettings and per-user expenseProfile & expenseReports", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const ts = new Date(Date.now() - 5000);

  // Alice = Platinum, Bob = Gold, Dave = Technician
  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_exp_ref").set(
      validSharedProjectPayload(
        ALICE_UID,
        ALICE_EMAIL,
        [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL],
        [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL],
        [ALICE_EMAIL, BOB_EMAIL],
        ts,
        [],
        { [ALICE_EMAIL]: "PLATINUM", [BOB_EMAIL]: "GOLD" }
      )
    )
  );

  // 1. workspaceConfig/expenseSettings: Gold (Bob) and Technician (Dave) CANNOT write
  const validExpenseCfg = (uid, email) => ({
    ownerId: uid,
    sourceProjectId: "proj_exp_ref",
    defaultRecipientEmail: "contabilidad@empresa.cl",
    defaultCcEmails: "finanzas@empresa.cl",
    defaultSubjectPrefix: "Rendición de Gastos",
    updatedByEmail: email,
    createdAt: ts,
    updatedAt: ts,
  });

  await assertFails(bobDb.collection("workspaceConfig").doc("expenseSettings").set(validExpenseCfg(BOB_UID, BOB_EMAIL)));
  await assertFails(daveDb.collection("workspaceConfig").doc("expenseSettings").set(validExpenseCfg(DAVE_UID, DAVE_EMAIL)));
  await assertFails(unauthDb.collection("workspaceConfig").doc("expenseSettings").get());

  // Platinum (Alice) CAN create & update default recipient email, and all verified users can read it
  await assertSucceeds(aliceDb.collection("workspaceConfig").doc("expenseSettings").set(validExpenseCfg(ALICE_UID, ALICE_EMAIL)));
  await assertSucceeds(daveDb.collection("workspaceConfig").doc("expenseSettings").get());
  await assertSucceeds(bobDb.collection("workspaceConfig").doc("expenseSettings").get());
  await assertFails(
    bobDb.collection("workspaceConfig").doc("expenseSettings").update({
      defaultRecipientEmail: "fake@empresa.cl",
      updatedByEmail: BOB_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("expenseSettings").update({
      defaultRecipientEmail: "rendiciones@empresa.cl",
      updatedByEmail: ALICE_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // 2. users/{uid}/expenseProfile/default (signature & worker defaults)
  const samplePng =
    "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";
  const daveProfilePayload = {
    userId: DAVE_UID,
    workerName: "Dave Técnico",
    workerRut: "12.345.678-9",
    workerRole: "Técnico",
    signatureDataUrl: samplePng,
    updatedAtMillis: Date.now(),
    createdAt: ts,
    updatedAt: ts,
  };

  await assertSucceeds(
    daveDb.collection("users").doc(DAVE_UID).collection("expenseProfile").doc("default").set(daveProfilePayload)
  );
  await assertSucceeds(
    daveDb.collection("users").doc(DAVE_UID).collection("expenseProfile").doc("default").get()
  );
  // Cross-user read/write denied even for Platinum
  await assertFails(
    aliceDb.collection("users").doc(DAVE_UID).collection("expenseProfile").doc("default").get()
  );
  await assertFails(
    bobDb.collection("users").doc(DAVE_UID).collection("expenseProfile").doc("default").update({ workerName: "Hacked" })
  );
  // Invalid signature URL rejected
  await assertFails(
    daveDb.collection("users").doc(DAVE_UID).collection("expenseProfile").doc("default").update({
      signatureDataUrl: "javascript:alert(1)",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // 3. users/{uid}/expenseReports/{reportId}
  const validReport = {
    userId: DAVE_UID,
    userEmail: DAVE_EMAIL,
    workerName: "Dave Técnico",
    workerRut: "12.345.678-9",
    workerRole: "Técnico",
    projectId: "proj_exp_ref",
    projectName: "Parque Norte",
    periodFrom: "2026-12-01",
    periodTo: "2026-12-19",
    submissionDate: "2026-12-19",
    advanceAmount: 30000,
    items: [
      {
        id: "it1",
        date: "2026-12-10",
        docType: "Boleta",
        docNumber: "10023",
        vendor: "Copec",
        category: "Combustible",
        description: "Combustible terreno",
        amount: 45000,
        hasReceipt: true,
      },
    ],
    includeSignature: true,
    totalAmount: 45000,
    itemCount: 1,
    status: "BORRADOR",
    sentToEmail: "",
    sentAtMillis: 0,
    createdAt: ts,
    updatedAt: ts,
  };

  await assertSucceeds(
    daveDb.collection("users").doc(DAVE_UID).collection("expenseReports").doc("rep_1").set(validReport)
  );
  await assertSucceeds(
    daveDb.collection("users").doc(DAVE_UID).collection("expenseReports").doc("rep_1").update({
      status: "ENVIADA",
      sentToEmail: "rendiciones@empresa.cl",
      sentAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 500),
    })
  );
  // Invalid status rejected
  await assertFails(
    daveDb.collection("users").doc(DAVE_UID).collection("expenseReports").doc("rep_bad").set({
      ...validReport,
      status: "APROBADA_INVALIDA",
    })
  );
  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(DAVE_UID).collection("expenseReports").doc("rep_1").get()
  );
  await assertFails(
    aliceDb.collection("users").doc(DAVE_UID).collection("expenseReports").doc("rep_1").delete()
  );
  // Owner can delete own report
  await assertSucceeds(
    daveDb.collection("users").doc(DAVE_UID).collection("expenseReports").doc("rep_1").delete()
  );

  // 4. Platinum toggle showDocNumberInForm on workspaceConfig/expenseSettings
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("expenseSettings").update({
      showDocNumberInForm: false,
      updatedByEmail: ALICE_EMAIL,
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(
    bobDb.collection("workspaceConfig").doc("expenseSettings").update({
      showDocNumberInForm: true,
      updatedByEmail: BOB_EMAIL,
      updatedAt: new Date(Date.now() - 300),
    })
  );

  // 5. Cross-user expenseAuthorizations (no self-selection, pending create, assigned approver resolution)
  const baseAuthPayload = {
    reportId: "rep_auth_1",
    requesterUid: DAVE_UID,
    requesterEmail: DAVE_EMAIL,
    requesterName: "Dave Técnico",
    requesterRole: "Técnico",
    projectId: "proj_exp_ref",
    projectName: "Parque Norte",
    periodFrom: "2026-12-01",
    periodTo: "2026-12-19",
    submissionDate: "2026-12-19",
    totalAmount: 45000,
    itemCount: 1,
    items: validReport.items,
    approverEmail: BOB_EMAIL,
    approverUid: "",
    approverName: "Bob Superior",
    approverRole: "Administrativo Gold",
    status: "PENDIENTE",
    approverSignatureDataUrl: "",
    resolvedDateIso: "",
    resolutionComment: "",
    requestedAtMillis: Date.now(),
    resolvedAtMillis: 0,
    createdAt: ts,
    updatedAt: ts,
  };

  // Self-authorization must be denied
  await assertFails(
    daveDb.collection("expenseAuthorizations").doc("auth_self").set({
      ...baseAuthPayload,
      approverEmail: DAVE_EMAIL,
    })
  );

  // Creating with pre-filled APROBADA or signature must be denied
  await assertFails(
    daveDb.collection("expenseAuthorizations").doc("auth_forged").set({
      ...baseAuthPayload,
      status: "APROBADA",
      approverSignatureDataUrl: samplePng,
      resolvedDateIso: "2026-12-19",
    })
  );

  // Valid pending request targeting Bob succeeds
  await assertSucceeds(
    daveDb.collection("expenseAuthorizations").doc("auth_valid_1").set(baseAuthPayload)
  );
  await assertSucceeds(
    bobDb.collection("expenseAuthorizations").doc("auth_valid_1").get()
  );

  // Unassigned user (Alice) cannot resolve Bob's authorization request
  await assertFails(
    aliceDb.collection("expenseAuthorizations").doc("auth_valid_1").update({
      status: "APROBADA",
      approverUid: ALICE_UID,
      approverName: "Alice",
      approverSignatureDataUrl: samplePng,
      resolvedDateIso: "2026-12-19",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Requester cannot resolve own request
  await assertFails(
    daveDb.collection("expenseAuthorizations").doc("auth_valid_1").update({
      status: "APROBADA",
      approverSignatureDataUrl: samplePng,
      resolvedDateIso: "2026-12-19",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Assigned approver (Bob) can resolve as OBSERVADA with PNG signature + YYYY-MM-DD date + comment
  await assertSucceeds(
    bobDb.collection("expenseAuthorizations").doc("auth_valid_1").update({
      status: "OBSERVADA",
      approverUid: BOB_UID,
      approverName: "Bob Superior",
      approverSignatureDataUrl: samplePng,
      resolvedDateIso: "2026-12-19",
      resolutionComment: "Adjuntar comprobante #1 más legible",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  // Requester can resend (reset OBSERVADA -> PENDIENTE) on the same authorization document (no duplicates)
  await assertSucceeds(
    daveDb.collection("expenseAuthorizations").doc("auth_valid_1").update({
      status: "PENDIENTE",
      approverEmail: ALICE_EMAIL,
      approverUid: "",
      approverName: "Alice Platinum",
      approverRole: "Administrativo Platinum",
      approverSignatureDataUrl: "",
      resolvedDateIso: "",
      resolutionComment: "",
      resolvedAtMillis: 0,
      requestedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 50),
    })
  );
  // Newly assigned approver (Alice) approves it -> APROBADA
  await assertSucceeds(
    aliceDb.collection("expenseAuthorizations").doc("auth_valid_1").update({
      status: "APROBADA",
      approverUid: ALICE_UID,
      approverName: "Alice Platinum",
      approverSignatureDataUrl: samplePng,
      resolvedDateIso: "2026-12-19",
      resolutionComment: "",
      resolvedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 20),
    })
  );
  // Once APROBADA, requester CANNOT reset back to PENDIENTE
  await assertFails(
    daveDb.collection("expenseAuthorizations").doc("auth_valid_1").update({
      status: "PENDIENTE",
      approverEmail: BOB_EMAIL,
      approverSignatureDataUrl: "",
      resolvedDateIso: "",
      resolutionComment: "",
      resolvedAtMillis: 0,
      requestedAtMillis: Date.now(),
      updatedAt: new Date(Date.now() - 10),
    })
  );
  await assertSucceeds(
    daveDb.collection("expenseAuthorizations").doc("auth_valid_1").get()
  );
  await assertSucceeds(
    daveDb.collection("expenseAuthorizations").doc("auth_valid_1").delete()
  );

  // 6. Permanent receipt photo subcollection under users/{uid}/expenseReports/{reportId}/photos/{photoId}
  await assertSucceeds(
    daveDb.collection("users").doc(DAVE_UID).collection("expenseReports").doc("rep_photos_1").set({
      ...validReport,
    })
  );
  const validPhotoPayload = {
    id: "ph_1",
    reportId: "rep_photos_1",
    itemNumber: 1,
    fileName: "Comprobante_N1_parque.jpg",
    imageBase64: "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==",
    capturedAtMillis: Date.now(),
    createdAt: ts,
    updatedAt: ts,
  };
  await assertSucceeds(
    daveDb
      .collection("users")
      .doc(DAVE_UID)
      .collection("expenseReports")
      .doc("rep_photos_1")
      .collection("photos")
      .doc("ph_1")
      .set(validPhotoPayload)
  );
  await assertSucceeds(
    daveDb
      .collection("users")
      .doc(DAVE_UID)
      .collection("expenseReports")
      .doc("rep_photos_1")
      .collection("photos")
      .doc("ph_1")
      .get()
  );
  // Cross-user read/write on photos denied
  await assertFails(
    aliceDb
      .collection("users")
      .doc(DAVE_UID)
      .collection("expenseReports")
      .doc("rep_photos_1")
      .collection("photos")
      .doc("ph_1")
      .get()
  );
  // ReportId mismatch denied
  await assertFails(
    daveDb
      .collection("users")
      .doc(DAVE_UID)
      .collection("expenseReports")
      .doc("rep_photos_1")
      .collection("photos")
      .doc("ph_bad")
      .set({ ...validPhotoPayload, id: "ph_bad", reportId: "other_report" })
  );
  await assertSucceeds(
    daveDb
      .collection("users")
      .doc(DAVE_UID)
      .collection("expenseReports")
      .doc("rep_photos_1")
      .collection("photos")
      .doc("ph_1")
      .delete()
  );
  await assertSucceeds(
    daveDb.collection("users").doc(DAVE_UID).collection("expenseReports").doc("rep_photos_1").delete()
  );
});

test("workspaceConfig/expenseSettings visibility controls & workspaceConfig/appRelease notificationsEnabled enforce Platinum-only rules", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, BOB_EMAIL, DAVE_EMAIL];
  const admins = [ALICE_EMAIL, BOB_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [BOB_EMAIL]: "NORMAL" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_plat_cfg").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, members, admins, ts, [], adminTiers)
    )
  );

  // Non-Platinum cannot create expenseSettings with visibility flags
  await assertFails(
    bobDb.collection("workspaceConfig").doc("expenseSettings").set({
      ownerId: BOB_UID,
      sourceProjectId: "proj_plat_cfg",
      defaultRecipientEmail: "finanzas@acme.cl",
      defaultCcEmails: "",
      defaultSubjectPrefix: "Rendición de Gastos",
      showDocNumberInForm: true,
      expenseSectionEnabled: false,
      expenseEnabledByUser: { [BOB_EMAIL]: true },
      updatedByEmail: BOB_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Invalid visibility map/bool rejected even for Platinum
  await assertFails(
    aliceDb.collection("workspaceConfig").doc("expenseSettings").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_plat_cfg",
      defaultRecipientEmail: "finanzas@acme.cl",
      defaultCcEmails: "",
      defaultSubjectPrefix: "Rendición de Gastos",
      showDocNumberInForm: true,
      expenseSectionEnabled: "no",
      expenseEnabledByUser: {},
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Platinum creates & updates global and per-user visibility on expenseSettings
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("expenseSettings").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_plat_cfg",
      defaultRecipientEmail: "finanzas@acme.cl",
      defaultCcEmails: "",
      defaultSubjectPrefix: "Rendición de Gastos",
      showDocNumberInForm: true,
      expenseSectionEnabled: false,
      expenseEnabledByUser: { [DAVE_EMAIL]: true },
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("expenseSettings").update({
      sourceProjectId: "proj_plat_cfg",
      expenseSectionEnabled: true,
      expenseEnabledByUser: { [BOB_EMAIL]: false },
      updatedByEmail: ALICE_EMAIL,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Gold / Tech cannot mutate appRelease notificationsEnabled
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("appRelease").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_plat_cfg",
      latestVersionCode: 12,
      latestVersionName: "2.2",
      apkDownloadUrl: "https://example.com/AvanceWTG.apk",
      releaseNotes: "Prueba de notificación",
      mandatory: true,
      notificationsEnabled: true,
      publishedAtMillis: Date.now(),
      publishedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bobDb.collection("workspaceConfig").doc("appRelease").update({
      sourceProjectId: "proj_plat_cfg",
      notificationsEnabled: false,
      updatedAt: new Date(Date.now() - 800),
    })
  );
  await assertFails(
    daveDb.collection("workspaceConfig").doc("appRelease").update({
      sourceProjectId: "proj_plat_cfg",
      notificationsEnabled: false,
      updatedAt: new Date(Date.now() - 800),
    })
  );

  // Platinum can disable and re-enable APK update notification without deleting release
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("appRelease").update({
      sourceProjectId: "proj_plat_cfg",
      notificationsEnabled: false,
      updatedAt: new Date(Date.now() - 500),
    })
  );
  await assertSucceeds(
    aliceDb.collection("workspaceConfig").doc("appRelease").update({
      sourceProjectId: "proj_plat_cfg",
      notificationsEnabled: true,
      updatedAt: new Date(Date.now() - 200),
    })
  );
});

test("attendanceBitacoras (Modo Avanzado CT-MAN-002): only Platinum Admin can create/update/delete; self can read own bitacora", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  const members = [ALICE_EMAIL, BOB_EMAIL, CAROL_EMAIL];
  const admins = [ALICE_EMAIL, BOB_EMAIL];
  const adminTiers = { [ALICE_EMAIL]: "PLATINUM", [BOB_EMAIL]: "NORMAL" };

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_bitacora").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, members, members, admins, ts, [], adminTiers)
    )
  );

  const validBitacora = (targetOwnerUid, targetEmail, targetName) => ({
    ownerId: targetOwnerUid,
    sourceProjectId: "proj_bitacora",
    userId: BOB_UID,
    userEmail: targetEmail,
    userName: targetName,
    userCode: "TEC-05",
    dateKey: "2026-12-15",
    displayDate: "15/12/2026",
    monthKey: "2026-12",
    primaryProjectId: "proj_bitacora",
    primaryProjectName: "Cururos Polipasto",
    primaryCostCenter: "103",
    entryTime: "08:00",
    lunchTime: "13:00",
    exitTime: "17:00",
    totalEffectiveMinutes: 480,
    deviationMinutes: 0,
    standbyMinutes: 0,
    overtime50Minutes: 0,
    overtime100Minutes: 0,
    isFullDayAbsence: false,
    absenceCode: "",
    syncedWorkType: "PROYECTO",
    syncedModality: "NORMAL",
    markedByEmail: ALICE_EMAIL,
    markedByName: "Alice Platinum",
    approvedByEmail: "",
    approvedByName: "",
    updatedAtMillis: Date.now(),
    entries: [
      {
        id: "seg_1000",
        activityCode: "1000",
        deviationCode: "",
        hourType: "Normal",
        projectId: "proj_bitacora",
        projectName: "Cururos Polipasto",
        costCenter: "103",
        wtg: "WTG 23",
        ot: "5166",
        startTime: "08:00",
        endTime: "08:30",
        isActive: false,
        description: "Charla y AST",
      },
    ],
    createdAt: ts,
    updatedAt: ts,
  });

  // Gold Admin (Bob) and Technician (Carol) CANNOT create a Bitacora
  await assertFails(
    bobDb.collection("attendanceBitacoras").doc("2026-12-15_bob_bit").set(
      validBitacora(BOB_UID, BOB_EMAIL, "Bob Gold")
    )
  );
  await assertFails(
    carolDb.collection("attendanceBitacoras").doc("2026-12-15_carol_bit").set(
      validBitacora(CAROL_UID, CAROL_EMAIL, "Carol Tec")
    )
  );

  // Dot-containing docId (legacy email format) MUST fail isValidId; sanitized underscore ID MUST succeed
  await assertFails(
    aliceDb.collection("attendanceBitacoras").doc("2026-12-15_bob_example.com").set(
      validBitacora(ALICE_UID, BOB_EMAIL, "Bob Gold")
    )
  );

  // Platinum Admin (Alice) CAN create & update Bob's Bitacora using sanitized docId (no dots)
  const bitRef = aliceDb.collection("attendanceBitacoras").doc("2026-12-15_bob_example_com");
  await assertSucceeds(bitRef.set(validBitacora(ALICE_UID, BOB_EMAIL, "Bob Gold")));
  await assertSucceeds(
    bitRef.update({
      exitTime: "18:00",
      totalEffectiveMinutes: 540,
      overtime50Minutes: 60,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Owner Platinum & subject user can read; unrelated Carol CANNOT read Bob's bitacora
  await assertSucceeds(aliceDb.collection("attendanceBitacoras").where("ownerId", "==", ALICE_UID).get());
  await assertSucceeds(bobDb.collection("attendanceBitacoras").where("userEmail", "==", BOB_EMAIL).get());
  await assertSucceeds(bobDb.collection("attendanceBitacoras").doc("2026-12-15_bob_example_com").get());
  await assertFails(carolDb.collection("attendanceBitacoras").doc("2026-12-15_bob_example_com").get());
  await assertFails(carolDb.collection("attendanceBitacoras").get());

  // Workspace Platinum admin can run unscoped list query on attendanceBitacoras
  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    await ctx.firestore().collection("workspaceConfig").doc("admins").set({
      platinumEmails: [ALICE_EMAIL],
      approverEmails: [ALICE_EMAIL],
      bodegueroEmails: [],
      sourceProjectId: "proj_bitacora",
      createdAt: ts,
      updatedAt: ts,
    });
  });
  await assertSucceeds(aliceDb.collection("attendanceBitacoras").get());

  // Non-Platinum cannot delete; Platinum CAN delete
  await assertFails(bobDb.collection("attendanceBitacoras").doc("2026-12-15_bob_example_com").delete());
  await assertSucceeds(bitRef.delete());
});

test("Expense Wallet & 4-stage Advance Request flow enforces role gates, chain rejection, and atomic ledger balances", async () => {
  const ts = new Date(Date.now() - 1000);
  const DUMMY_SIG = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==";
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const supDb = testEnv.authenticatedContext(SUP_UID, { email: SUP_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const carolDb = testEnv.authenticatedContext(CAROL_UID, { email: CAROL_EMAIL, email_verified: true }).firestore();
  const daveDb = testEnv.authenticatedContext(DAVE_UID, { email: DAVE_EMAIL, email_verified: true }).firestore();

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("projects").doc("proj_adv").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, [ALICE_EMAIL, SUP_EMAIL, BOB_EMAIL, CAROL_EMAIL, DAVE_EMAIL], [ALICE_EMAIL, BOB_EMAIL], [ALICE_EMAIL], ts, [SUP_EMAIL], { [ALICE_EMAIL]: "PLATINUM" })
    );
    await db.collection("workspaceConfig").doc("admins").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_adv",
      platinumEmails: [ALICE_EMAIL],
      approverEmails: [ALICE_EMAIL],
      bodegueroEmails: [],
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // 1. Platinum designates Carol = Jefa de Finanzas, Dave = Jefa de Contabilidad
  const settingsRef = aliceDb.collection("workspaceConfig").doc("expenseSettings");
  await assertSucceeds(
    settingsRef.set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_adv",
      defaultRecipientEmail: DAVE_EMAIL,
      defaultCcEmails: CAROL_EMAIL,
      defaultSubjectPrefix: "Rendición de Gastos",
      showDocNumberInForm: true,
      expenseSectionEnabled: true,
      expenseEnabledByUser: {},
      financeHeadEmail: CAROL_EMAIL,
      accountingHeadEmail: DAVE_EMAIL,
      ownerHeadEmail: ALICE_EMAIL,
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  // Non-platinum cannot reassign corporate finance/accounting roles
  await assertFails(
    bobDb.collection("workspaceConfig").doc("expenseSettings").update({
      financeHeadEmail: BOB_EMAIL,
      updatedAt: ts,
    })
  );

  // 2. Worker (Bob) initializes $0 wallet, cannot self-credit > $0
  const bobWalletRef = bobDb.collection("expenseWallets").doc(BOB_UID);
  await assertFails(
    bobWalletRef.set({
      userId: BOB_UID,
      userEmail: BOB_EMAIL,
      balanceClp: 500000,
      totalCreditedClp: 500000,
      totalDebitedClp: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    bobWalletRef.set({
      userId: BOB_UID,
      userEmail: BOB_EMAIL,
      balanceClp: 0,
      totalCreditedClp: 0,
      totalDebitedClp: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // 3. Bob submits an advance request (cannot pick himself)
  const baseAdvance = {
    requesterUid: BOB_UID,
    requesterEmail: BOB_EMAIL,
    requesterName: "Bob Técnico",
    requesterRut: "18.123.456-7",
    requesterRole: "Técnico",
    projectId: "proj_adv",
    projectName: "San Pedro II - Reparación",
    amount: 200000,
    reason: "Viáticos y combustible semanal",
    status: "PENDIENTE_SUPERVISOR",
    requesterSignatureDataUrl: DUMMY_SIG,
    approverEmail: SUP_EMAIL,
    approverName: "Sup Jefe",
    approverSignatureDataUrl: "",
    supervisorResolvedDateIso: "",
    supervisorComment: "",
    supervisorApprovedAtMillis: 0,
    sentToFinanceAtMillis: 0,
    sentToFinanceByEmail: "",
    financeHeadEmail: CAROL_EMAIL,
    financeHeadName: "Carol Finanzas",
    financeSignatureDataUrl: "",
    financeResolvedDateIso: "",
    financeComment: "",
    financeApprovedAtMillis: 0,
    sentToAccountingAtMillis: 0,
    sentToAccountingByEmail: "",
    accountingHeadEmail: DAVE_EMAIL,
    accountingHeadName: "Dave Contabilidad",
    accountingResolvedDateIso: "",
    accountingComment: "",
    accountingApprovedAtMillis: 0,
    rejectedByRole: "",
    rejectedByName: "",
    rejectionComment: "",
    chainEmails: [BOB_EMAIL, SUP_EMAIL, CAROL_EMAIL, DAVE_EMAIL],
    unreadRejectionForEmails: [],
    walletCredited: false,
    walletTransactionId: "",
    requestedAtMillis: Date.now() - 1000,
    createdAt: ts,
    updatedAt: ts,
  };

  await assertFails(
    bobDb.collection("expenseAdvances").doc("adv_self").set({
      ...baseAdvance,
      approverEmail: BOB_EMAIL,
    })
  );
  await assertSucceeds(bobDb.collection("expenseAdvances").doc("adv_01").set(baseAdvance));

  // Unrelated Carol cannot approve stage 1 before supervisor signs
  await assertFails(
    carolDb.collection("expenseAdvances").doc("adv_01").update({
      status: "APROBADA_FINANZAS_POR_ENVIAR",
      financeSignatureDataUrl: DUMMY_SIG,
      financeResolvedDateIso: "2026-12-20",
      updatedAt: ts,
    })
  );

  // Stage 2: Supervisor approves & signs (#2), then confirms email sent to Finanzas
  await assertSucceeds(
    supDb.collection("expenseAdvances").doc("adv_01").update({
      status: "APROBADA_SUPERVISOR_POR_ENVIAR",
      approverUid: SUP_UID,
      approverSignatureDataUrl: DUMMY_SIG,
      supervisorResolvedDateIso: "2026-12-20",
      supervisorApprovedAtMillis: Date.now(),
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    supDb.collection("expenseAdvances").doc("adv_01").update({
      status: "ENVIADA_A_FINANZAS",
      sentToFinanceAtMillis: Date.now(),
      sentToFinanceByEmail: SUP_EMAIL,
      updatedAt: ts,
    })
  );

  // Stage 3: Finanzas (Carol) rejects once (notifies entire chain), then Bob resubmits and approves through chain
  await assertSucceeds(
    carolDb.collection("expenseAdvances").doc("adv_01").update({
      status: "RECHAZADA_FINANZAS",
      financeComment: "Falta detalle de días en terreno",
      rejectedByRole: "FINANZAS",
      rejectedByName: "Carol Finanzas",
      rejectionComment: "Falta detalle de días en terreno",
      unreadRejectionForEmails: [BOB_EMAIL, SUP_EMAIL, CAROL_EMAIL, DAVE_EMAIL],
      updatedAt: ts,
    })
  );
  // Supervisor (chain participant) acknowledges rejection alert for himself only
  await assertSucceeds(
    supDb.collection("expenseAdvances").doc("adv_01").update({
      unreadRejectionForEmails: [BOB_EMAIL, CAROL_EMAIL, DAVE_EMAIL],
      updatedAt: ts,
    })
  );

  // Bob resubmits with clearer reason back to PENDIENTE_SUPERVISOR
  await assertSucceeds(
    bobDb.collection("expenseAdvances").doc("adv_01").update({
      status: "PENDIENTE_SUPERVISOR",
      reason: "Viáticos y combustible semanal (5 días parque)",
      approverSignatureDataUrl: "",
      supervisorResolvedDateIso: "",
      supervisorComment: "",
      supervisorApprovedAtMillis: 0,
      sentToFinanceAtMillis: 0,
      sentToFinanceByEmail: "",
      financeSignatureDataUrl: "",
      financeResolvedDateIso: "",
      financeComment: "",
      financeApprovedAtMillis: 0,
      rejectedByRole: "",
      rejectedByName: "",
      rejectionComment: "",
      unreadRejectionForEmails: [],
      updatedAt: ts,
    })
  );

  // Fast-forward approval through Supervisor -> Finanzas (Sig #3) -> Sent to Contabilidad
  await assertSucceeds(
    supDb.collection("expenseAdvances").doc("adv_01").update({
      status: "APROBADA_SUPERVISOR_POR_ENVIAR",
      approverSignatureDataUrl: DUMMY_SIG,
      supervisorResolvedDateIso: "2026-12-20",
      supervisorApprovedAtMillis: Date.now(),
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    supDb.collection("expenseAdvances").doc("adv_01").update({
      status: "ENVIADA_A_FINANZAS",
      sentToFinanceAtMillis: Date.now(),
      sentToFinanceByEmail: SUP_EMAIL,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    carolDb.collection("expenseAdvances").doc("adv_01").update({
      status: "APROBADA_FINANZAS_POR_ENVIAR",
      financeSignatureDataUrl: DUMMY_SIG,
      financeResolvedDateIso: "2026-12-20",
      financeApprovedAtMillis: Date.now(),
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    carolDb.collection("expenseAdvances").doc("adv_01").update({
      status: "ENVIADA_A_CONTABILIDAD",
      sentToAccountingAtMillis: Date.now(),
      sentToAccountingByEmail: CAROL_EMAIL,
      updatedAt: ts,
    })
  );

  // Stage 4: Dave (Jefa de Contabilidad) MUST attach transferReceiptDataUrl to credit wallet
  await assertFails(
    daveDb.collection("expenseAdvances").doc("adv_01").update({
      status: "CONTABILIZADA_APROBADA",
      accountingResolvedDateIso: "2026-12-20",
      accountingApprovedAtMillis: Date.now(),
      walletCredited: true,
      updatedAt: ts,
    })
  );
  await assertSucceeds(
    daveDb.runTransaction(async (tx) => {
      const advRef = daveDb.collection("expenseAdvances").doc("adv_01");
      const wRef = daveDb.collection("expenseWallets").doc(BOB_UID);
      const ledgerRef = wRef.collection("transactions").doc("cred_adv_01");
      const wSnap = await tx.get(wRef);
      const curBal = wSnap.exists ? (wSnap.data().balanceClp || 0) : 0;
      tx.update(advRef, {
        status: "CONTABILIZADA_APROBADA",
        accountingResolvedDateIso: "2026-12-20",
        accountingApprovedAtMillis: Date.now(),
        transferReceiptDataUrl: DUMMY_SIG,
        transferDateIso: "2026-12-20",
        transferNote: "Comprobante Banco Santander #991",
        walletCredited: true,
        walletTransactionId: "cred_adv_01",
        updatedAt: ts,
      });
      tx.update(wRef, {
        balanceClp: curBal + 200000,
        totalCreditedClp: 200000,
        lastAdvanceId: "adv_01",
        lastTxId: "cred_adv_01",
        lastMovementAtMillis: Date.now(),
        updatedAt: ts,
      });
      tx.set(ledgerRef, {
        id: "cred_adv_01",
        walletUid: BOB_UID,
        type: "ANTICIPO_APROBADO",
        amountClp: 200000,
        balanceAfterClp: curBal + 200000,
        referenceId: "adv_01",
        projectName: "San Pedro II - Reparación",
        note: "Viáticos y combustible semanal (5 días parque)",
        actorEmail: DAVE_EMAIL,
        createdAtMillis: Date.now(),
        createdAt: ts,
        updatedAt: ts,
      });
    })
  );

  // Ledger must be immutable
  await assertFails(
    daveDb.collection("expenseWallets").doc(BOB_UID).collection("transactions").doc("cred_adv_01").delete()
  );

  // 4. Bob sends Expense Report auth ($140,000) -> Supervisor gives V°B° (NO wallet debit!) -> Contabilidad (REN-2026-001) -> Finanzas approves, debits wallet ($60,000 left) & sets DEVOLUCION -> Bob signs & uploads proof -> Finanzas validates -> Contabilidad archives
  await assertSucceeds(
    bobDb.collection("expenseAuthorizations").doc("auth_01").set({
      reportId: "rep_01",
      requesterUid: BOB_UID,
      requesterEmail: BOB_EMAIL,
      requesterName: "Bob Técnico",
      projectId: "proj_adv",
      projectName: "San Pedro II - Reparación",
      totalAmount: 140000,
      advanceAmountSnapshot: 200000,
      itemCount: 2,
      items: [],
      approverEmail: SUP_EMAIL,
      status: "PENDIENTE",
      approverSignatureDataUrl: "",
      resolvedDateIso: "",
      resolutionComment: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      walletDebited: false,
      debitedAmount: 0,
      rendicionNumber: "",
      accountingStatus: "",
      financeStatus: "",
      settlementType: "",
      returnStatus: "",
      accountingArchiveStatus: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Supervisor CANNOT debit wallet on V°B°
  await assertFails(
    supDb.collection("expenseAuthorizations").doc("auth_01").update({
      status: "APROBADA",
      approverSignatureDataUrl: DUMMY_SIG,
      resolvedDateIso: "2026-12-20",
      resolvedAtMillis: Date.now(),
      walletDebited: true,
      debitedAmount: 140000,
      updatedAt: ts,
    })
  );

  // Supervisor gives clean V°B° without wallet debit
  await assertSucceeds(
    supDb.collection("expenseAuthorizations").doc("auth_01").update({
      status: "APROBADA",
      approverSignatureDataUrl: DUMMY_SIG,
      resolvedDateIso: "2026-12-20",
      resolvedAtMillis: Date.now(),
      accountingStatus: "PENDIENTE_CONTABILIDAD",
      walletDebited: false,
      debitedAmount: 0,
      updatedAt: ts,
    })
  );

  // Stage 5: Contabilidad validates & assigns REN-2026-001
  await assertSucceeds(
    daveDb.collection("expenseAuthorizations").doc("auth_01").update({
      accountingStatus: "CONFORME_CONTABILIDAD",
      rendicionNumber: "REN-2026-001",
      accountingHeadEmail: DAVE_EMAIL,
      accountingHeadName: "Dave Contabilidad",
      accountingResolvedDateIso: "2026-12-20",
      accountingApprovedAtMillis: Date.now(),
      financeStatus: "PENDIENTE_FINANZAS",
      updatedAt: ts,
    })
  );

  // Stage 6 & 7: Jefa de Finanzas (Carol) approves, debits wallet atomically & requests DEVOLUCION ($60,000)
  await assertSucceeds(
    carolDb.runTransaction(async (tx) => {
      const aRef = carolDb.collection("expenseAuthorizations").doc("auth_01");
      const wRef = carolDb.collection("expenseWallets").doc(BOB_UID);
      const ledgerRef = wRef.collection("transactions").doc("deb_auth_01");
      const wSnap = await tx.get(wRef);
      const curBal = wSnap.data().balanceClp;
      const debit = Math.min(curBal, 140000);
      tx.update(aRef, {
        financeStatus: "APROBADA_FINANZAS",
        financeHeadEmail: CAROL_EMAIL,
        financeHeadName: "Carol Finanzas",
        financeSignatureDataUrl: DUMMY_SIG,
        financeResolvedDateIso: "2026-12-20",
        financeApprovedAtMillis: Date.now(),
        walletDebited: true,
        debitedAmount: debit,
        settlementType: "DEVOLUCION",
        settlementAmount: 60000,
        returnStatus: "PENDIENTE_TRABAJADOR",
        updatedAt: ts,
      });
      tx.update(wRef, {
        balanceClp: curBal - debit,
        totalDebitedClp: (wSnap.data().totalDebitedClp || 0) + debit,
        lastAuthId: "auth_01",
        lastTxId: "deb_auth_01",
        lastMovementAtMillis: Date.now(),
        updatedAt: ts,
      });
      tx.set(ledgerRef, {
        id: "deb_auth_01",
        walletUid: BOB_UID,
        type: "RENDICION_APROBADA",
        amountClp: debit,
        balanceAfterClp: curBal - debit,
        referenceId: "auth_01",
        projectName: "San Pedro II - Reparación",
        note: "Descuento aprobado por Finanzas (ADM-PR-02)",
        actorEmail: CAROL_EMAIL,
        createdAtMillis: Date.now(),
        createdAt: ts,
        updatedAt: ts,
      });
    })
  );

  // Stage 7b: Worker (Bob) signs & uploads transfer receipt for Devolución
  await assertSucceeds(
    bobDb.collection("expenseAuthorizations").doc("auth_01").update({
      returnStatus: "DEVOLUCION_ENVIADA",
      returnWorkerSignatureDataUrl: DUMMY_SIG,
      returnReceiptDataUrl: DUMMY_SIG,
      returnSubmittedAtMillis: Date.now(),
      returnComment: "Transferencia realizada a cuenta CORE-TEC",
      updatedAt: ts,
    })
  );

  // Stage 7c: Finanzas validates Devolución
  await assertSucceeds(
    carolDb.collection("expenseAuthorizations").doc("auth_01").update({
      returnStatus: "DEVOLUCION_VALIDADA",
      updatedAt: ts,
    })
  );

  // Stage 8: Contabilidad archives & closes
  await assertSucceeds(
    daveDb.collection("expenseAuthorizations").doc("auth_01").update({
      accountingArchiveStatus: "ARCHIVADA_CERRADA",
      accountingArchivedAtMillis: Date.now(),
      accountingArchiveComment: "Archivado y cerrado con paquete PDF completo",
      updatedAt: ts,
    })
  );
});

test("Group Standby propagation: project member can upgrade pending PROYECTO approvalRequest from NORMAL to STANDBY but cannot downgrade or set STANDBY on non-PROYECTO", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("projects").doc("proj_sb_grp").set(
      validSharedProjectPayload(ALICE_UID, ALICE_EMAIL, [ALICE_EMAIL, BOB_EMAIL], [ALICE_EMAIL, BOB_EMAIL], [ALICE_EMAIL], ts)
    )
  );

  const reqRef = bobDb.collection("projects").doc("proj_sb_grp").collection("approvalRequests").doc("req_sb_1");
  await assertSucceeds(
    reqRef.set({
      ownerId: ALICE_UID,
      projectId: "proj_sb_grp",
      projectName: "Parque Standby",
      memberEmails: [ALICE_EMAIL, BOB_EMAIL],
      editorEmails: [ALICE_EMAIL, BOB_EMAIL],
      adminEmails: [ALICE_EMAIL],
      requestType: "ENTRY",
      status: "PENDING",
      requesterEmail: BOB_EMAIL,
      requesterName: "Bob",
      requesterRole: "EDITOR",
      targetRecordId: "",
      targetUserEmail: BOB_EMAIL,
      targetUserName: "Bob",
      workType: "PROYECTO",
      modality: "NORMAL",
      dateKey: "2026-12-12",
      displayDate: "12/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      note: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Project member Bob CAN upgrade existing pending PROYECTO request to STANDBY
  await assertSucceeds(
    reqRef.update({
      modality: "STANDBY",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Non-admin member Bob CANNOT downgrade STANDBY back to NORMAL on pending request
  await assertFails(
    reqRef.update({
      modality: "NORMAL",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Non-PROYECTO pending request (e.g., BODEGA) CANNOT be upgraded to STANDBY
  const bodReqRef = bobDb.collection("projects").doc("proj_sb_grp").collection("approvalRequests").doc("req_sb_bod");
  await assertSucceeds(
    bodReqRef.set({
      ownerId: ALICE_UID,
      projectId: "proj_sb_grp",
      projectName: "Parque Standby",
      memberEmails: [ALICE_EMAIL, BOB_EMAIL],
      editorEmails: [ALICE_EMAIL, BOB_EMAIL],
      adminEmails: [ALICE_EMAIL],
      requestType: "ENTRY",
      status: "PENDING",
      requesterEmail: BOB_EMAIL,
      requesterName: "Bob",
      requesterRole: "EDITOR",
      targetRecordId: "",
      targetUserEmail: BOB_EMAIL,
      targetUserName: "Bob",
      workType: "BODEGA",
      modality: "NORMAL",
      dateKey: "2026-12-13",
      displayDate: "13/12/2026",
      monthKey: "2026-12",
      entryTime: "08:00",
      lunchTime: "",
      exitTime: "",
      holiday: false,
      note: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      createdAt: ts,
      updatedAt: ts,
    })
  );
  await assertFails(
    bodReqRef.update({
      modality: "STANDBY",
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Correlative REN-AAAA-NNN counters: Contabilidad/Platinum atomic monotonic increments, annual rollover, and worker/supervisor blocking", async () => {
  const SUP_UID = "sup_ren_uid";
  const SUP_EMAIL = "sup.ren@example.com";
  const ACC_UID = "acc_ren_uid";
  const ACC_EMAIL = "jocelyn.nunez@core-tec.cl";
  const DUMMY_SIG = "data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==";

  const aliceDb = testEnv.authenticatedContext(ALICE_UID, { email: ALICE_EMAIL, email_verified: true }).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID, { email: BOB_EMAIL, email_verified: true }).firestore();
  const supDb = testEnv.authenticatedContext(SUP_UID, { email: SUP_EMAIL, email_verified: true }).firestore();
  const accDb = testEnv.authenticatedContext(ACC_UID, { email: ACC_EMAIL, email_verified: true }).firestore();
  const ts = new Date(Date.now() - 5000);

  await testEnv.withSecurityRulesDisabled(async (ctx) => {
    const db = ctx.firestore();
    await db.collection("workspaceConfig").doc("admins").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_ren",
      platinumEmails: [ALICE_EMAIL],
      approverEmails: [ALICE_EMAIL],
      bodegueroEmails: [],
      createdAt: ts,
      updatedAt: ts,
    });
    await db.collection("workspaceConfig").doc("expenseSettings").set({
      ownerId: ALICE_UID,
      sourceProjectId: "proj_ren",
      financeHeadEmail: "eyubith.solano@core-tec.cl",
      accountingHeadEmail: ACC_EMAIL,
      updatedByEmail: ALICE_EMAIL,
      createdAt: ts,
      updatedAt: ts,
    });
  });

  // Seed a supervisor-approved expense authorization ready for Contabilidad reception
  const auth1Ref = bobDb.collection("expenseAuthorizations").doc("auth_ren_01");
  await assertSucceeds(
    auth1Ref.set({
      reportId: "rep_ren_01",
      requesterUid: BOB_UID,
      requesterEmail: BOB_EMAIL,
      requesterName: "Bob Técnico",
      projectName: "Parque Cururos",
      totalAmount: 45000,
      itemCount: 1,
      items: [],
      approverEmail: SUP_EMAIL,
      status: "PENDIENTE",
      approverSignatureDataUrl: "",
      resolvedDateIso: "",
      resolutionComment: "",
      requestedAtMillis: Date.now(),
      resolvedAtMillis: 0,
      walletDebited: false,
      debitedAmount: 0,
      rendicionNumber: "",
      accountingStatus: "",
      createdAt: ts,
      updatedAt: ts,
    })
  );

  // Supervisor CANNOT assign rendicionNumber directly during supervisor approval
  await assertFails(
    supDb.collection("expenseAuthorizations").doc("auth_ren_01").update({
      status: "APROBADA",
      approverSignatureDataUrl: DUMMY_SIG,
      resolvedDateIso: "2026-12-24",
      resolvedAtMillis: Date.now(),
      rendicionNumber: "REN-2026-001",
      accountingStatus: "PENDIENTE_CONTABILIDAD",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Supervisor approves cleanly without assigning rendicionNumber
  await assertSucceeds(
    supDb.collection("expenseAuthorizations").doc("auth_ren_01").update({
      status: "APROBADA",
      approverSignatureDataUrl: DUMMY_SIG,
      resolvedDateIso: "2026-12-24",
      resolvedAtMillis: Date.now(),
      accountingStatus: "PENDIENTE_CONTABILIDAD",
      updatedAt: new Date(Date.now() - 2000),
    })
  );

  // Worker and Supervisor CANNOT create or read /expenseCounters/rendicion_2026
  const counter2026Bob = bobDb.collection("expenseCounters").doc("rendicion_2026");
  const counter2026Sup = supDb.collection("expenseCounters").doc("rendicion_2026");
  const counterPayload = (year, seq, ren, authId, byEmail) => ({
    year,
    lastSequence: seq,
    lastRendicionNumber: ren,
    lastAuthId: authId,
    updatedByEmail: byEmail,
    createdAt: ts,
    updatedAt: new Date(Date.now() - 1000),
  });
  await assertFails(counter2026Bob.set(counterPayload(2026, 1, "REN-2026-001", "auth_ren_01", BOB_EMAIL)));
  await assertFails(counter2026Sup.set(counterPayload(2026, 1, "REN-2026-001", "auth_ren_01", SUP_EMAIL)));

  // Contabilidad CAN atomically create rendicion_2026 (seq=1) & assign REN-2026-001
  const counter2026Acc = accDb.collection("expenseCounters").doc("rendicion_2026");
  await assertSucceeds(
    accDb.runTransaction(async (tx) => {
      tx.set(counter2026Acc, counterPayload(2026, 1, "REN-2026-001", "auth_ren_01", ACC_EMAIL));
      tx.update(accDb.collection("expenseAuthorizations").doc("auth_ren_01"), {
        accountingStatus: "APROBADA_CONTABILIDAD",
        rendicionNumber: "REN-2026-001",
        accountingHeadEmail: ACC_EMAIL,
        accountingHeadName: "Jocelyn Contabilidad",
        accountingResolvedDateIso: "2026-12-24",
        accountingApprovedAtMillis: Date.now(),
        accountingComment: "",
        updatedAt: new Date(Date.now() - 1000),
      });
    })
  );

  // Second approval increments 1 -> 2 (REN-2026-002)
  await assertSucceeds(
    counter2026Acc.update({
      lastSequence: 2,
      lastRendicionNumber: "REN-2026-002",
      lastAuthId: "auth_ren_02",
      updatedByEmail: ACC_EMAIL,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Skipping sequence (2 -> 4), decrementing (2 -> 1), invalid counter ID, or deleting MUST FAIL
  await assertFails(
    counter2026Acc.update({
      lastSequence: 4,
      lastRendicionNumber: "REN-2026-004",
      lastAuthId: "auth_ren_04",
      updatedByEmail: ACC_EMAIL,
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(
    counter2026Acc.update({
      lastSequence: 1,
      lastRendicionNumber: "REN-2026-001",
      lastAuthId: "auth_ren_01",
      updatedByEmail: ACC_EMAIL,
      updatedAt: new Date(Date.now() - 400),
    })
  );
  await assertFails(
    accDb.collection("expenseCounters").doc("rendicion_abc").set(counterPayload(2026, 1, "REN-2026-001", "auth_ren_01", ACC_EMAIL))
  );
  await assertFails(counter2026Acc.delete());

  // Annual rollover: rendicion_2027 begins fresh at lastSequence: 1 -> REN-2027-001
  await assertSucceeds(
    accDb.collection("expenseCounters").doc("rendicion_2027").set(
      counterPayload(2027, 1, "REN-2027-001", "auth_ren_2027_01", ACC_EMAIL)
    )
  );
});








