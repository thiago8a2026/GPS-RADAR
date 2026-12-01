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
const NON_ADMIN_EMAIL = "anthi.master3@gmail.com";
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

test("Unauthenticated user cannot list or write usuarios, codigos, or solicitudes_nequi", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("usuarios").get());
  await assertFails(unauthDb.collection("usuarios").doc(CLIENT_EMAIL).get());
  await assertFails(unauthDb.collection("codigos").get());
  await assertFails(unauthDb.collection("solicitudes_nequi").get());
  await assertFails(
    unauthDb.collection("codigos").doc("ANTHI-20261230-VIP1-ABCD").set({
      codigo: "ANTHI-20261230-VIP1-ABCD",
      estado: "activo",
      duracionLabel: "1 mes",
      duracionDias: 30,
      esPermanente: false,
      fechaVencimiento: "2026-12-30",
      createdAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );
});

test("Verified client auto-registers own usuario doc as pendiente and cannot self-activate", async () => {
  const clientDb = verifiedContext(CLIENT_UID, CLIENT_EMAIL).firestore();
  const now = new Date(Date.now() - 2000);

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
  await assertFails(clientDb.collection("usuarios").get());

  await assertFails(
    clientDb.collection("usuarios").doc(OTHER_EMAIL).set({
      email: OTHER_EMAIL,
      uid: CLIENT_UID,
      estado: "pendiente",
      createdAt: now,
      updatedAt: now,
    })
  );

  await assertFails(
    clientDb.collection("usuarios").doc(CLIENT_EMAIL).update({
      estado: "activo",
      codigoAcceso: "ANTHI-20261230-HACK-1234",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Both verified superadmins can sync master codes and manage usuarios/codigos while non-admins cannot", async () => {
  const admin1Db = verifiedContext(ADMIN_1_UID, ADMIN_1_EMAIL).firestore();
  const admin2Db = verifiedContext(ADMIN_2_UID, ADMIN_2_EMAIL).firestore();
  const nonAdminDb = verifiedContext("non_admin_uid", NON_ADMIN_EMAIL).firestore();
  const clientDb = verifiedContext(CLIENT_UID, CLIENT_EMAIL).firestore();
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const created = new Date(Date.now() - 5000);
  const codeId = "ANTHI-20270130-ABCD-WXYZ";

  // Both superadmins can sync fixed master codes and admin user records
  await assertSucceeds(
    admin1Db.collection("codigos").doc("ANTHI8A2026").set({
      codigo: "ANTHI8A2026",
      estado: "activo",
      duracionLabel: "Maestro Permanente",
      duracionDias: 0,
      esPermanente: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    admin2Db.collection("codigos").doc("GAFARO2026").set({
      codigo: "GAFARO2026",
      estado: "activo",
      duracionLabel: "Maestro Permanente",
      duracionDias: 0,
      esPermanente: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    admin1Db.collection("usuarios").doc("gafarovargas@gmail.com").set({
      email: "gafarovargas@gmail.com",
      codigoAcceso: "GAFARO2026",
      estado: "activo",
      esPermanente: true,
      notas: "Superadministrador maestro permanente",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    admin1Db.collection("codigos").doc(codeId).set({
      codigo: codeId,
      estado: "activo",
      duracionLabel: "2 meses",
      duracionDias: 60,
      esPermanente: false,
      fechaVencimiento: "2027-01-30",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Single-doc get works for APK (unauthenticated) and client without listing
  await assertSucceeds(unauthDb.collection("codigos").doc(codeId).get());
  await assertSucceeds(clientDb.collection("codigos").doc(codeId).get());
  await assertFails(clientDb.collection("codigos").get());
  await assertFails(nonAdminDb.collection("codigos").get());
  await assertFails(
    clientDb.collection("codigos").doc(codeId).update({
      estado: "revocado",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Admins can list, assign to usuario, and revoke codigo
  await assertSucceeds(admin2Db.collection("codigos").get());
  await assertSucceeds(
    admin1Db.collection("usuarios").doc(CLIENT_EMAIL).set({
      email: CLIENT_EMAIL,
      codigoAcceso: codeId,
      estado: "activo",
      fechaVencimiento: "2027-01-30",
      esPermanente: false,
      notas: "Aprobado por admin",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    admin2Db.collection("codigos").doc(codeId).update({
      estado: "revocado",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Future timestamp rejected even for admin
  await assertFails(
    admin1Db.collection("codigos").doc("ANTHI-PERM-TEST-9999").set({
      codigo: "ANTHI-PERM-TEST-9999",
      estado: "activo",
      duracionLabel: "Permanente",
      duracionDias: 0,
      esPermanente: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: new Date(Date.now() + 60000),
    })
  );
});

test("Verified client can submit Nequi payment proof with screenshot and query own requests; only admins approve", async () => {
  const clientDb = verifiedContext(CLIENT_UID, CLIENT_EMAIL).firestore();
  const otherDb = verifiedContext(OTHER_UID, OTHER_EMAIL).firestore();
  const adminDb = verifiedContext(ADMIN_1_UID, ADMIN_1_EMAIL).firestore();
  const now = new Date(Date.now() - 2000);

  await assertSucceeds(
    clientDb.collection("solicitudes_nequi").doc("sol_1234").set({
      uid: CLIENT_UID,
      email: CLIENT_EMAIL,
      nombre: "Cliente Prueba",
      planLabel: "1 mes",
      duracionDias: 30,
      monto: "$25.000 COP",
      referencia: "Nequi ref 998877",
      comprobanteDataUrl: "data:image/jpeg;base64,/9j/4AAQSkZJRg==",
      estado: "pendiente",
      createdAt: now,
      updatedAt: now,
    })
  );

  // Filtered own query succeeds; unfiltered or cross-user fails
  await assertSucceeds(
    clientDb
      .collection("solicitudes_nequi")
      .where("uid", "==", CLIENT_UID)
      .where("email", "==", CLIENT_EMAIL)
      .get()
  );
  await assertFails(clientDb.collection("solicitudes_nequi").get());
  await assertFails(otherDb.collection("solicitudes_nequi").doc("sol_1234").get());

  // Client cannot self-approve
  await assertFails(
    clientDb.collection("solicitudes_nequi").doc("sol_1234").update({
      estado: "aprobado",
      codigoAsignado: "ANTHI-20270130-ABCD-WXYZ",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Admin can list and approve
  await assertSucceeds(adminDb.collection("solicitudes_nequi").get());
  await assertSucceeds(
    adminDb.collection("solicitudes_nequi").doc("sol_1234").update({
      estado: "aprobado",
      codigoAsignado: "ANTHI-20270130-ABCD-WXYZ",
      adminNota: "Comprobante verificado",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Email spoofing test: unverified admin email is rejected", async () => {
  const spoofedAdminDb = testEnv.authenticatedContext("spoof_uid", {
    email: ADMIN_2_EMAIL,
    email_verified: false,
  }).firestore();

  await assertFails(spoofedAdminDb.collection("usuarios").get());
  await assertFails(spoofedAdminDb.collection("codigos").get());
  await assertFails(spoofedAdminDb.collection("solicitudes_nequi").get());
});
