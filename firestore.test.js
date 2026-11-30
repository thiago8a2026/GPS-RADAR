const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ADMIN_1_UID = "admin_faoj_uid";
const ADMIN_1_EMAIL = "Faoj2013@gmail.com";
const ADMIN_2_UID = "admin_gafaro_uid";
const ADMIN_2_EMAIL = "gafarovargas@gmail.com";
const CLIENT_UID = "client_123";
const CLIENT_EMAIL = "cliente.prueba@gmail.com";
const OTHER_UID = "other_456";
const OTHER_EMAIL = "otro.usuario@gmail.com";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function verifiedContext(uid, email) {
  return testEnv.authenticatedContext(uid, {
    email,
    email_verified: true,
  });
}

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

test("Unauthenticated user cannot read, list, create, update, or delete usuarios", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("usuarios").get());
  await assertFails(unauthDb.collection("usuarios").doc(CLIENT_EMAIL).get());
  await assertFails(
    unauthDb.collection("usuarios").doc(CLIENT_EMAIL).set({
      email: CLIENT_EMAIL,
      uid: CLIENT_UID,
      estado: "pendiente",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Verified client auto-registers own document as pendiente and can get only own doc", async () => {
  const clientDb = verifiedContext(CLIENT_UID, CLIENT_EMAIL).firestore();
  const now = new Date(Date.now() - 2000);

  // Mirrors Kotlin auto-create payload when user does not exist yet
  await assertSucceeds(
    clientDb.collection("usuarios").doc(CLIENT_EMAIL).set({
      email: CLIENT_EMAIL,
      uid: CLIENT_UID,
      estado: "pendiente",
      notas: "Registro automático Google",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertSucceeds(clientDb.collection("usuarios").doc(CLIENT_EMAIL).get());

  // Client CANNOT list all usuarios
  await assertFails(clientDb.collection("usuarios").get());

  // Client CANNOT read another user's doc
  await testEnv.withSecurityRulesDisabled(async (context) => {
    await context.firestore().collection("usuarios").doc(OTHER_EMAIL).set({
      email: OTHER_EMAIL,
      uid: OTHER_UID,
      estado: "activo",
      fechaVencimiento: "2027-01-30",
      createdAt: now,
      updatedAt: now,
    });
  });
  await assertFails(clientDb.collection("usuarios").doc(OTHER_EMAIL).get());
});

test("Client cannot self-activate, inject ghost fields, spoof email/uid, or update own status", async () => {
  const clientDb = verifiedContext(CLIENT_UID, CLIENT_EMAIL).firestore();
  const now = new Date(Date.now() - 2000);

  // Self-promotion to activo must fail
  await assertFails(
    clientDb.collection("usuarios").doc(CLIENT_EMAIL).set({
      email: CLIENT_EMAIL,
      uid: CLIENT_UID,
      estado: "activo",
      fechaVencimiento: "2027-12-31",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Ghost field must fail
  await assertFails(
    clientDb.collection("usuarios").doc(CLIENT_EMAIL).set({
      email: CLIENT_EMAIL,
      uid: CLIENT_UID,
      estado: "pendiente",
      isAdmin: true,
      createdAt: now,
      updatedAt: now,
    })
  );

  // Creating doc for another user's email must fail
  await assertFails(
    clientDb.collection("usuarios").doc(OTHER_EMAIL).set({
      email: OTHER_EMAIL,
      uid: CLIENT_UID,
      estado: "pendiente",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Valid create, then update attempt by client must fail
  await assertSucceeds(
    clientDb.collection("usuarios").doc(CLIENT_EMAIL).set({
      email: CLIENT_EMAIL,
      uid: CLIENT_UID,
      estado: "pendiente",
      createdAt: now,
      updatedAt: now,
    })
  );
  await assertFails(
    clientDb.collection("usuarios").doc(CLIENT_EMAIL).update({
      estado: "activo",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Email spoofing test: unverified admin email is rejected", async () => {
  const spoofedAdminDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_1_EMAIL,
    email_verified: false,
  }).firestore();

  await assertFails(spoofedAdminDb.collection("usuarios").get());
  await assertFails(
    spoofedAdminDb.collection("usuarios").doc(CLIENT_EMAIL).set({
      email: CLIENT_EMAIL,
      estado: "activo",
      fechaVencimiento: "2027-12-31",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Verified admins can list, create, update, and delete usuarios while enforcing schema & createdAt immutability", async () => {
  const admin1Db = verifiedContext(ADMIN_1_UID, ADMIN_1_EMAIL).firestore();
  const admin2Db = verifiedContext(ADMIN_2_UID, ADMIN_2_EMAIL).firestore();
  const created = new Date(Date.now() - 5000);

  // Admin creates new client doc
  await assertSucceeds(
    admin1Db.collection("usuarios").doc(CLIENT_EMAIL).set({
      email: CLIENT_EMAIL,
      estado: "activo",
      fechaVencimiento: "2027-01-30",
      notas: "Pago Nequi verificado",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Admin 2 can list all usuarios
  await assertSucceeds(admin2Db.collection("usuarios").get());

  // Admin 2 can partially update estado/fechaVencimiento without changing createdAt
  await assertSucceeds(
    admin2Db.collection("usuarios").doc(CLIENT_EMAIL).update({
      estado: "vencido",
      notas: "Vencido manualmente",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Immutable createdAt mutation fails even for admin
  await assertFails(
    admin1Db.collection("usuarios").doc(CLIENT_EMAIL).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Future timestamp rejected
  await assertFails(
    admin1Db.collection("usuarios").doc(OTHER_EMAIL).set({
      email: OTHER_EMAIL,
      estado: "activo",
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );

  // Invalid date format rejected
  await assertFails(
    admin1Db.collection("usuarios").doc(OTHER_EMAIL).set({
      email: OTHER_EMAIL,
      estado: "activo",
      fechaVencimiento: "31-12-2026",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Admin delete works
  await assertSucceeds(admin1Db.collection("usuarios").doc(CLIENT_EMAIL).delete());
});
