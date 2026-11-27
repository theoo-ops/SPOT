# SPOT and Firebase

Spot data lives in Cloud Firestore, collection `establishments`, one document per spot.
You edit it in the Firebase console; the app only reads it.

Accounts use Firebase Authentication (email/password and Google). Each account has a profile
document `users/{uid}` (`displayName`, `createdAt`) and its saved spots in `users/{uid}/saved/{spotId}`
(`savedAt`, epoch millis). Only the signed-in owner can read or write them (see `firestore.rules`).

| File | What it is |
|---|---|
| `firestore.rules` | Firestore security rules: anyone reads `establishments`, nobody writes them from the app; each user reads and writes only their own `users/{uid}` and its `saved` spots. |
| `storage.rules` | Storage rules: anyone views files under `establishments/`, nobody uploads from the app. |
| `firebase.json` | Tells the Firebase CLI where the rules are, and sets up the local emulator. |
| `seed/establishments.json` | The 8 starting spots (same ids as the old fake data). |
| `seed/debug-establishments.json` | Worst cases (bad fields, a broken photo URL). **Emulator only.** |
| `seed/seed-firestore.mjs` | Loads a JSON file into Firestore with the Admin SDK. |

## Document fields

| Field | Type in the console | Required | Notes |
|---|---|---|---|
| `name` | string | yes | |
| `category` | string | yes | Use the app's chip names: Filipino, Karinderya, Café, Pizza, Milk Tea, Grill, Bakery. |
| `rating` | number | no | 0–5. Missing shows "New". |
| `reviewCount` | number | no | Whole number. Missing hides "(120 reviews)". |
| `latitude` | number | yes | -90 to 90 |
| `longitude` | number | yes | -180 to 180 |
| `address` | string | no | |
| `hours` | string | no | Free text, e.g. `8:00 AM – 9:00 PM`. |
| `photoUrl` | string | no | Must start with `https://`. |
| `isActive` | boolean | yes | `false` hides the spot. Must be the boolean `true`, not the text "true". |

A document with a missing required field or a wrong type is skipped (never a crash) and logged
in Logcat under the tag `FirestoreSpots`, with the reason.

## Load the seed data (real project)

1. Install Node.js (LTS) if you don't have it.
2. Firebase console → Project settings → Service accounts → **Generate new private key**.
   Save the file **outside** this repository (for example `C:\keys\spot-key.json`).
   It is a password to your whole project: never commit it, never share it.
3. In a terminal, in this `firebase/seed` folder:
   ```
   npm install
   $env:GOOGLE_APPLICATION_CREDENTIALS = "C:\keys\spot-key.json"
   node seed-firestore.mjs establishments.json --project YOUR-PROJECT-ID --dry-run
   node seed-firestore.mjs establishments.json --project YOUR-PROJECT-ID
   ```
4. When done, delete the key file, and in the console (Service accounts → Manage service account
   permissions → Keys) delete that key too.

## Local emulator (optional, for development)

```
npm install -g firebase-tools
firebase emulators:start --only firestore,auth --project demo-spot     (in this firebase folder)
adb reverse tcp:8080 tcp:8080
adb reverse tcp:9099 tcp:9099
```
Then in another terminal, in `firebase/seed`:
```
$env:FIRESTORE_EMULATOR_HOST = "127.0.0.1:8080"
node seed-firestore.mjs establishments.json --project demo-spot
node seed-firestore.mjs debug-establishments.json --project demo-spot
```
In the app, set `FirestoreEmulator.Enabled = true` (data/remote/FirestoreSetup.kt): Firestore and Auth
then both use the emulators (accounts you create there are fake and vanish when it stops). Set it back
to `false` before building for anyone else. Real Google sign-in does not work against the Auth emulator.
Emulator-only options: `--clear`, `--many 1000`.
