# SPOT and Firebase

Places live in Cloud Firestore, collection `establishments`, one document per place. **Users add them
in the app** (Add a place), and edit or remove the ones they added. Anyone signed in with a verified
email can rate a place 1–5 stars, once (they can change their rating). There are no photos.

Accounts use Firebase Authentication (email/password and Google). Each account has a profile
document `users/{uid}` (`displayName`, `createdAt`) and its saved spots in `users/{uid}/saved/{spotId}`
(`savedAt`, epoch millis). Only the signed-in owner can read or write them.

| File | What it is |
|---|---|
| `firestore.rules` | Firestore security rules (below). Publish them in the console: Firestore → Rules → paste → **Publish**. |
| `firebase.json` | Tells the Firebase CLI where the rules are, and sets up the local emulator. |

## Place documents: `establishments/{id}`

The app writes these; you normally don't type them by hand.

| Field | Type | Notes |
|---|---|---|
| `name` | string | 2–60 characters in the app. |
| `categories` | array of string | 1–3 of the app's chips, no repeats: Filipino, Karinderya, Café, Pizza, Milk Tea, Drinks, Grill, Bakery. Places added before multi-category have none; the app reads `category` as their only one. To add a category, change `FoodCategories.all` in the app **and** both lists in `firestore.rules`. |
| `category` | string | The first of `categories` (older app versions read only this). |
| `latitude`, `longitude` | number | Picked on the map. |
| `address`, `hours` | string | Optional, may be empty. Up to 120 and 60 characters. |
| `isActive` | boolean | `false` hides the place. "Remove" in the app sets it; nothing is ever deleted, so ratings never point at nothing. |
| `createdBy` | string | uid of the user who added it. Only they can edit or remove it. |
| `createdAt`, `updatedAt` | timestamp | Set by the server. |
| `ratingSum`, `ratingCount` | number | Totals of every user's stars. The average is `ratingSum / ratingCount`; 0 ratings shows "New". |

Ratings: `establishments/{id}/ratings/{uid}` = `{ stars: 1–5, updatedAt }`. The app writes a rating and
the new totals in one transaction, and the rules check that the totals changed by exactly that
rating. Each user can read only their own rating.

A document with a missing required field or a wrong type is skipped (never a crash) and logged
in Logcat under the tag `FirestoreSpots`, with the reason.

**To hide a place someone added** (spam, a closed restaurant): open it in the console and set
`isActive` to `false`. The console is not limited by the rules.

## What the rules allow

- **Anyone** reads places. Nobody deletes them.
- **A signed-in user with a verified email** adds a place as themselves, with no rating or with their
  own one rating. Only the fields above, within the limits, with a known category.
- **The person who added a place** edits its details or hides it; never `createdBy` or the rating totals.
- **Any verified user** rates a place, changing the totals by exactly their own rating.
- **Each user** reads and writes only their own `users/{uid}` and `saved` spots.

## Local emulator (optional, for development)

```
npm install -g firebase-tools
firebase emulators:start --only firestore,auth --project demo-spot     (in this firebase folder)
adb reverse tcp:8080 tcp:8080
adb reverse tcp:9099 tcp:9099
```
In the app, set `FirestoreEmulator.Enabled = true` (data/remote/FirestoreSetup.kt): Firestore and Auth
then both use the emulators (accounts and places you create there are fake and vanish when it stops).
Set it back to `false` before building for anyone else. Real Google sign-in does not work against the
Auth emulator. Accounts made on the Auth emulator are unverified: verify one with the emulator's link
(Logcat or the emulator's console output) before it can add places.
