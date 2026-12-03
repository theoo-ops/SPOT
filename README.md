<div align="center">
<pre>
███████╗██████╗  ██████╗ ████████╗
██╔════╝██╔══██╗██╔═══██╗╚══██╔══╝
███████╗██████╔╝██║   ██║   ██║   
╚════██║██╔═══╝ ██║   ██║   ██║   
███████║██║     ╚██████╔╝   ██║   
╚══════╝╚═╝      ╚═════╝    ╚═╝   
</pre>

<b>Searching Places, Options, and Tastes</b>
</div>

An Android app for finding food spots around
Golden Country Homes and Batangas State University Alangilan Campus, Batangas City.

People browse spots on a list or a map, filter by category, rating and distance, see how far each
spot is from where they are now, rate and save places, and get walking or driving directions.
Signed-in users with a verified email add new spots, so the list grows with the people who eat there.

## Features

- **Home:** nearby food spots, nearest first, with category chips and a map preview. With location
  off and no pin, the list stays empty and asks to turn location on.
- **Search:** by name or category; ignores case and accents.
- **Explore Map:** every spot as a labelled pin inside the coverage outline, the BatStateU campus,
  filters for minimum rating and maximum distance, and a pin you can drop to measure distances from.
- **Details:** categories, hours, address, distance, your 1–5 star rating, save (heart) and directions.
- **Directions:** walking or driving route on the map, with road distance and time.
- **Add / Edit a place:** pick the spot on the map (it must be inside the coverage area), name,
  1–3 categories, address and hours. Warns about possible duplicates.
- **Saved** spots and **Profile** (display name, sign out, delete account).
- **Accounts:** email and password (with email verification) or Google sign-in.
- **Offline:** shows only your saved spots, with an offline banner, until the connection returns.

Categories: Filipino, Karinderya, Café, Pizza, Milk Tea, Drinks, Grill, Bakery.

## Tech stack

| Part | Choice |
|---|---|
| Language and UI | Kotlin 2.2.10, Jetpack Compose, Material 3 |
| Architecture | MVVM: Compose screens, ViewModels with StateFlow, repositories behind interfaces, manual dependency injection (`di/AppGraph.kt`) |
| Map | [MapLibre Android](https://maplibre.org/) with [OpenFreeMap](https://openfreemap.org/) tiles (OpenStreetMap data), custom style in `app/src/main/assets/map/spot-style.json`. No API key or billing. |
| Directions | [OSRM](https://project-osrm.org/) public server at `routing.openstreetmap.de` (foot and car) |
| Location | Google Play services Fused Location Provider |
| Backend | Firebase: Cloud Firestore (spots, ratings, profiles, saved spots) and Authentication |
| Local storage | DataStore (the user's pin) |
| Tests | JUnit 4 unit tests |

Android 8.0 (API 26) or newer. Target SDK 37.

## Project structure

```
app/src/main/java/com/example/spot/
  data/        repositories: places, Firestore mapping, auth, saved spots, profile, directions, pin
  location/    distance, live location, coverage area, where distances are measured from
  network/     online / offline monitor
  ui/          one folder per screen (Screen, ViewModel, Components, Previews), plus theme and navigation
  di/          AppGraph: creates every repository
app/src/main/assets/map/   the map style
app/src/test/              unit tests
firebase/                  Firestore security rules and data notes (see firebase/README.md)
```

## Getting started

1. Install [Android Studio](https://developer.android.com/studio) (a version that supports Android
   Gradle Plugin 9.5).
2. Clone the repository and open the folder in Android Studio. Gradle sync downloads everything else.
3. Run the `app` configuration on a phone or emulator with Google Play services.

`app/google-services.json` (the Firebase app config) is already in the repository. To use your own
Firebase project instead, replace it, then publish `firebase/firestore.rules` in the Firebase console
(Firestore → Rules → Publish).

Optional: set the address for Help → Contact support in `gradle.properties`:

```
SUPPORT_EMAIL=you@example.com
```

### Run the tests

```
./gradlew :app:testDebugUnitTest
```

### Try it without Firebase

Set `DebugData.Enabled = true` in `data/fake/DebugFoodSpots.kt` to skip sign-in and use made-up spots
(including worst cases and 1,000 extra spots). Set it back to `false` before building for anyone else.

## How it works

- **Distances** on cards are straight-line (haversine) distances from the user's precise live
  location, or from their pin when there is none. Directions use road distance from OSRM, so they are
  longer.
- **Coverage area:** the outline of Golden Country Village from OpenStreetMap, which contains the
  BatStateU Alangilan campus. New spots must be inside it (ray-casting point-in-polygon test).
- **Ratings:** each user rates a spot once (and can change it). The average is `ratingSum / ratingCount`,
  updated in a Firestore transaction and checked by the security rules.
- **Security rules** (`firebase/firestore.rules`): anyone reads spots; only verified users add them;
  only the person who added a spot edits or removes it; each user reads and writes only their own
  profile and saved spots.

## Limitations

- Covers only Golden Country Homes and BatStateU Alangilan.
- Android only.
- Relies on free public map and routing servers (OpenFreeMap, OSRM), which have no uptime guarantee.

## Credits

Map data © [OpenStreetMap contributors](https://www.openstreetmap.org/copyright). Fonts: Inter
(SIL Open Font License; see `FONTS.md`), and Google Sans Medium for the Google sign-in button.
