// Loads spots from a JSON file into the "establishments" collection.
//
// It uses the Firebase Admin SDK on YOUR computer. The Admin SDK is not limited by security rules,
// so the rules stay locked (nobody can write from the app) while you seed.
//
//   Real project:  set GOOGLE_APPLICATION_CREDENTIALS to your service-account key file, then
//                  node seed-firestore.mjs establishments.json --project <your-project-id>
//   Emulator:      set FIRESTORE_EMULATOR_HOST=127.0.0.1:8080, then
//                  node seed-firestore.mjs establishments.json --project demo-spot
//
// Options:  --dry-run      check the file and print what would be written, write nothing
//           --only <id>    write one document
//           --clear        (emulator only) delete every establishment first
//           --many <n>     (emulator only) also write n generated spots, for testing 1,000 spots
//
// Each document is written with set(): an existing document with the same id is replaced, others
// are left alone. Re-running is safe.

import { readFileSync } from 'node:fs';
import { initializeApp, cert } from 'firebase-admin/app';
import { getFirestore } from 'firebase-admin/firestore';

const COLLECTION = 'establishments';
const args = process.argv.slice(2);
const flag = (name) => args.includes(name);
const option = (name) => {
  const i = args.indexOf(name);
  return i >= 0 ? args[i + 1] : undefined;
};
const fail = (message) => {
  console.error(`\n  ${message}\n`);
  process.exit(1);
};

const file = args[0];
const projectId = option('--project');
if (!file || file.startsWith('--') || !projectId) {
  fail('Usage: node seed-firestore.mjs <file.json> --project <project-id> [--dry-run] [--only <id>] [--clear] [--many <n>]');
}

const emulatorHost = process.env.FIRESTORE_EMULATOR_HOST;
const onEmulator = Boolean(emulatorHost);
if (!onEmulator && (flag('--clear') || option('--many'))) {
  fail('--clear and --many only work with the emulator (they would cost reads and writes on a real project).');
}
if (!onEmulator && file.includes('debug')) {
  fail('Debug data is for the emulator only. Set FIRESTORE_EMULATOR_HOST to use it.');
}

// ---- Read and check the file ----
let docs;
try {
  docs = JSON.parse(readFileSync(file, 'utf8'));
} catch (e) {
  fail(`Could not read ${file}: ${e.message}`);
}
if (typeof docs !== 'object' || docs === null || Array.isArray(docs)) {
  fail(`${file} must be one JSON object: { "<document id>": { ...fields }, ... }`);
}
for (const [id, data] of Object.entries(docs)) {
  if (!/^[A-Za-z0-9_-]{1,100}$/.test(id)) fail(`"${id}" is not a safe document id (letters, digits, - and _ only).`);
  if (typeof data !== 'object' || data === null || Array.isArray(data)) fail(`"${id}" must be an object of fields.`);
}
const only = option('--only');
let entries = Object.entries(docs).filter(([id]) => !only || id === only);
if (only && entries.length === 0) fail(`No document "${only}" in ${file}.`);

const many = Number(option('--many') ?? 0);
for (let i = 0; i < many; i++) {
  entries.push([`generated-${String(i + 1).padStart(4, '0')}`, {
    name: `Food Spot #${i + 1}`,
    category: ['Filipino', 'Karinderya', 'Café', 'Pizza', 'Milk Tea', 'Grill'][i % 6],
    rating: i % 7 === 0 ? null : 3 + (i % 20) / 10,
    latitude: 13.784 + (100 + i * 25) / 110574,
    longitude: 121.074,
    address: 'Alangilan, Batangas City',
    hours: '8:00 AM – 9:00 PM',
    isActive: true,
  }]);
}
// Firestore stores null as a real value; drop it so "missing" means missing.
entries = entries.map(([id, data]) => [id, Object.fromEntries(Object.entries(data).filter(([, v]) => v !== null))]);

// ---- Connect ----
if (onEmulator) {
  initializeApp({ projectId });
  console.log(`Target: the EMULATOR at ${emulatorHost} (project ${projectId})`);
} else {
  const keyPath = process.env.GOOGLE_APPLICATION_CREDENTIALS;
  if (!keyPath) fail('Set GOOGLE_APPLICATION_CREDENTIALS to the path of your service-account key file first.');
  let key;
  try {
    key = JSON.parse(readFileSync(keyPath, 'utf8'));
  } catch (e) {
    fail(`Could not read the key file: ${e.message}`);
  }
  if (key.project_id !== projectId) {
    fail(`The key belongs to "${key.project_id}", but --project says "${projectId}". Nothing was written.`);
  }
  initializeApp({ credential: cert(key), projectId });
  console.log(`Target: the REAL project ${projectId}`);
}
const db = getFirestore();

// ---- Write ----
if (flag('--dry-run')) {
  for (const [id, data] of entries) console.log(`  would write ${COLLECTION}/${id}: ${data.name ?? '(no name)'}`);
  console.log(`Dry run: ${entries.length} document(s), nothing written.`);
  process.exit(0);
}

if (flag('--clear')) {
  const existing = await db.collection(COLLECTION).listDocuments();
  for (let i = 0; i < existing.length; i += 400) {
    const batch = db.batch();
    existing.slice(i, i + 400).forEach((ref) => batch.delete(ref));
    await batch.commit();
  }
  console.log(`Cleared ${existing.length} document(s).`);
}

for (let i = 0; i < entries.length; i += 400) { // a batch holds at most 500 writes
  const batch = db.batch();
  for (const [id, data] of entries.slice(i, i + 400)) batch.set(db.collection(COLLECTION).doc(id), data);
  await batch.commit();
}
console.log(`Wrote ${entries.length} document(s) to ${COLLECTION}.`);
